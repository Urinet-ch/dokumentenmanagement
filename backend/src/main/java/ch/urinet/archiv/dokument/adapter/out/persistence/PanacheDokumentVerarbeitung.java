package ch.urinet.archiv.dokument.adapter.out.persistence;

import ch.urinet.archiv.ablage.domain.DateiRolle;
import ch.urinet.archiv.dokument.application.DokumentVerarbeitungPort;
import ch.urinet.archiv.dokument.application.Seitenvermerke;
import ch.urinet.archiv.konfiguration.application.DateinamenTreffer;
import ch.urinet.archiv.dokument.domain.DokumentStatus;
import ch.urinet.archiv.gemeinsam.domain.Nfc;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;
import org.hibernate.query.NativeQuery;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

/**
 * {@link DokumentVerarbeitungPort} mit nativem SQL im Schema des Mandanten aus dem Kontext (ADR-002). Jede Methode
 * läuft in der Transaktion des Aufrufers und setzt zuerst {@code statement_timeout} für diese Transaktion (Pflicht (1)
 * der Handler, design.md «Verarbeitung»). Jede Änderung erhöht {@code version}, damit ein gleichzeitiges
 * {@code PATCH} mit altem ETag scheitert.
 */
@ApplicationScoped
@Transactional(Transactional.TxType.MANDATORY)
public class PanacheDokumentVerarbeitung implements DokumentVerarbeitungPort {

    static final String ZEITGRENZE = "30s";

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final TypeReference<Map<String, Object>> DATEINAMEN_REGEL_TYP = new TypeReference<>() {
    };
    private static final TypeReference<Map<String, String>> DATEINAMEN_FELDER_TYP = new TypeReference<>() {
    };

    private static final String OFFEN = "status in ('NEU', 'VERARBEITUNG')";
    private static final String KONTINGENT_HERKUNFT = """
            select case when q.id is null then 'typ:' || d.quelle else 'id:' || q.id::text end as quelle_schluessel,
                encode(sha256(convert_to(lower(btrim(coalesce(nullif(m.absender, ''), d.erstellt_von))), 'UTF8')),
                    'hex') as absender_hash
            from dokument d
            left join quelle_lauf l on l.id = d.quelle_lauf_id
            left join quelle q on q.id = l.quelle_id
            left join lateral (
                select absender from mail_eingang where d.id = any(dokument_ids) limit 1
            ) m on true
            where d.id = :id
            """;

    private final Seitenvermerke seitenvermerke;

    public PanacheDokumentVerarbeitung(Seitenvermerke seitenvermerke) {
        this.seitenvermerke = seitenvermerke;
    }

    @Override
    public Optional<Verarbeitungsstand> laden(UUID id) {
        zeitgrenze();
        @SuppressWarnings("unchecked")
        List<Object[]> zeilen = em().createNativeQuery("""
                        select status, eingang, quelle, (s3_version_pdfa is not null or pdfa_fehlt)
                        from dokument where id = :id""")
                .setParameter("id", id).getResultList();
        if (zeilen.isEmpty()) {
            return Optional.empty();
        }
        Object[] d = zeilen.getFirst();
        @SuppressWarnings("unchecked")
        List<Object[]> dateiZeilen = em().createNativeQuery("""
                        select rolle, nr, mime, s3_schluessel, s3_version, sha256 from dokument_datei
                        where dokument_id = :id and status = 'AKTIV' order by rolle, nr""")
                .setParameter("id", id).getResultList();
        List<Datei> dateien = dateiZeilen.stream()
                .map(z -> new Datei(DateiRolle.valueOf((String) z[0]), ((Number) z[1]).intValue(), (String) z[2],
                        (String) z[3], (String) z[4], (String) z[5]))
                .toList();
        return Optional.of(new Verarbeitungsstand(id, DokumentStatus.valueOf((String) d[0]), zeitpunkt(d[1]),
                (String) d[2], (Boolean) d[3], dateien));
    }

    @Override
    public boolean verarbeitungBeginnen(UUID id) {
        zeitgrenze();
        return em().createNativeQuery("update dokument set status = 'VERARBEITUNG', version = version + 1, "
                        + "geaendert = clock_timestamp() where id = :id and " + OFFEN
                        + " and s3_version_pdfa is null and not pdfa_fehlt")
                .setParameter("id", id).executeUpdate() == 1;
    }

    @Override
    public OptionalInt ergebnisSpeichern(UUID id, Verarbeitungsergebnis ergebnis, DokumentStatus neuerStatus) {
        return ergebnisSpeichern(id, ergebnis, neuerStatus, false);
    }

    @Override
    public OptionalInt ergebnisSpeichern(UUID id, Verarbeitungsergebnis ergebnis, DokumentStatus neuerStatus,
                                         boolean lokalBereitstellen) {
        zeitgrenze();
        // PostgreSQL nimmt kein NUL in text an; pdftotext kann es aus kaputten Schriften liefern. Zuerst entfernen, sonst
        // trennt es einen Buchstaben von seinem Zeichen darüber und die Normalisierung greift nicht
        String volltext = Nfc.text(ergebnis.volltext().replace("\u0000", ""));
        List<?> zeilen = em().createNativeQuery("""
                        update dokument set sha256_pdfa = :sha256, s3_pdfa = :s3, s3_version_pdfa = :version,
                            pdfa_fehlt = :fehlt, fehler = :fehler, seiten = :seiten, volltext = :volltext,
                            qr_daten = cast(:qrDaten as jsonb), status = :status,
                            lokal_bereitgestellt_am = case when :bereitstellen
                                then coalesce(lokal_bereitgestellt_am, clock_timestamp())
                                else lokal_bereitgestellt_am end,
                            version = version + 1, geaendert = clock_timestamp()
                        where id = :id and status = 'VERARBEITUNG' and s3_version_pdfa is null and not pdfa_fehlt
                        returning version""")
                .unwrap(NativeQuery.class)
                // mit Typ, weil ein leerer Wert sonst ohne Typ gebunden würde
                .setParameter("sha256", ergebnis.sha256Pdfa(), String.class)
                .setParameter("s3", ergebnis.s3Pdfa(), String.class)
                .setParameter("version", ergebnis.s3VersionPdfa(), String.class)
                .setParameter("fehlt", ergebnis.pdfaFehlt())
                .setParameter("fehler", ergebnis.pdfaFehlt() ? ergebnis.fehlertext() : null, String.class)
                .setParameter("seiten", ergebnis.seiten(), Integer.class)
                .setParameter("volltext", volltext)
                .setParameter("qrDaten", ergebnis.qrDaten().map(PanacheDokumentVerarbeitung::qrJson)
                        .orElse(null), String.class)
                .setParameter("status", neuerStatus.name())
                .setParameter("bereitstellen", lokalBereitstellen)
                .setParameter("id", id)
                .getResultList();
        if (zeilen.isEmpty()) {
            return OptionalInt.empty();
        }
        seitenvermerke.speichern(id, volltext);
        return OptionalInt.of(((Number) zeilen.getFirst()).intValue());
    }

    static String qrJson(DokumentVerarbeitungPort.SwissQrDaten qr) {
        Map<String, Object> pruefung = new java.util.LinkedHashMap<>();
        pruefung.put("gueltig", qr.gueltig());
        pruefung.put("grund", qr.grund());
        pruefung.put("anzahl", qr.anzahl());
        Map<String, Object> werte = new java.util.LinkedHashMap<>();
        werte.put("qr", pruefung);
        if (qr.qrCode() != null) {
            Map<String, Object> code = new java.util.LinkedHashMap<>();
            code.put("konto", qr.qrCode().konto());
            code.put("referenztyp", qr.qrCode().referenztyp());
            if (qr.qrCode().referenz() != null) {
                code.put("referenz", qr.qrCode().referenz());
            }
            if (qr.qrCode().betrag() != null) {
                code.put("betrag", qr.qrCode().betrag().toPlainString());
            }
            code.put("waehrung", qr.qrCode().waehrung());
            if (qr.qrCode().zahlungsempfaenger() != null) {
                code.put("zahlungsempfaenger", qr.qrCode().zahlungsempfaenger());
            }
            werte.put("qrCode", code);
        }
        return json(werte);
    }

    @Override
    public boolean fehlerSetzen(UUID id, String fehlertext) {
        zeitgrenze();
        return em().createNativeQuery("update dokument set status = 'FEHLER', fehler = :fehler, "
                        + "version = version + 1, geaendert = clock_timestamp() where id = :id and " + OFFEN)
                .setParameter("fehler", fehlertext).setParameter("id", id).executeUpdate() == 1;
    }

    @Override
    public boolean verarbeitungskontingentErreicht(UUID id, int schwelle, Duration zeitfenster) {
        zeitgrenze();
        @SuppressWarnings("unchecked")
        List<Boolean> zeilen = em().createNativeQuery("""
                        with herkunft as (%s)
                        select exists (
                            select 1 from verarbeitung_grenzereignis e, herkunft h
                            where e.quelle_schluessel = h.quelle_schluessel
                                and e.ereignet >= clock_timestamp() - make_interval(secs => cast(:sekunden as double precision))
                            group by e.quelle_schluessel having count(*) >= :schwelle
                        ) or exists (
                            select 1 from verarbeitung_grenzereignis e, herkunft h
                            where e.absender_hash = h.absender_hash
                                and e.ereignet >= clock_timestamp() - make_interval(secs => cast(:sekunden as double precision))
                            group by e.absender_hash having count(*) >= :schwelle
                        )
                        from herkunft
                        """.formatted(KONTINGENT_HERKUNFT))
                .setParameter("id", id)
                .setParameter("sekunden", zeitfenster.toMillis() / 1000.0)
                .setParameter("schwelle", schwelle)
                .getResultList();
        return !zeilen.isEmpty() && zeilen.getFirst();
    }

    @Override
    public boolean verarbeitungskontingentUeberspringen(UUID id, String fehlertext) {
        zeitgrenze();
        return em().createNativeQuery("update dokument set status = 'EINGANGSKORB', pdfa_fehlt = true, "
                        + "fehler = :fehler, volltext = '', version = version + 1, geaendert = clock_timestamp() "
                        + "where id = :id and " + OFFEN + " and s3_version_pdfa is null and not pdfa_fehlt")
                .setParameter("fehler", fehlertext)
                .setParameter("id", id)
                .executeUpdate() == 1;
    }

    @Override
    public void verarbeitungsgrenzeFesthalten(long auftragId, UUID dokumentId, Duration zeitfenster) {
        zeitgrenze();
        double sekunden = zeitfenster.toMillis() / 1000.0;
        em().createNativeQuery("""
                        delete from verarbeitung_grenzereignis
                        where ereignet < clock_timestamp() - make_interval(secs => cast(:sekunden as double precision))
                        """)
                .setParameter("sekunden", sekunden)
                .executeUpdate();
        em().createNativeQuery("""
                        with herkunft as (%s)
                        insert into verarbeitung_grenzereignis (auftrag_id, dokument_id, quelle_schluessel,
                            absender_hash)
                        select :auftragId, :id, quelle_schluessel, absender_hash from herkunft
                        on conflict (auftrag_id) do nothing
                        """.formatted(KONTINGENT_HERKUNFT))
                .setParameter("auftragId", auftragId)
                .setParameter("id", dokumentId)
                .executeUpdate();
    }

    @Override
    public Optional<KiStand> kiStandLaden(UUID id) {
        zeitgrenze();
        @SuppressWarnings("unchecked")
        List<Object[]> zeilen = em().createNativeQuery("""
                        select status, bestaetigt is not null, version, pdfa_fehlt, ki_vorschlag is not null, volltext,
                            eingang, s3_pdfa, s3_version_pdfa, sha256_pdfa,
                            (select mime from dokument_datei where dokument_id = d.id and rolle = 'ORIGINAL'
                                and status = 'AKTIV' order by nr limit 1), dateiname_regel::text,
                            coalesce(ki_vorschlag->>'vorschlagHerkunft' = 'ONLINE'
                                or ki_vorschlag->'herkunft'->>'vorschlag' = 'ONLINE', false)
                        from dokument d where id = :id""")
                .setParameter("id", id).getResultList();
        if (zeilen.isEmpty()) {
            return Optional.empty();
        }
        Object[] d = zeilen.getFirst();
        Optional<Datei> pdfa = d[8] == null ? Optional.empty()
                : Optional.of(new Datei(DateiRolle.PDFA, 1, "application/pdf", (String) d[7], (String) d[8],
                        (String) d[9]));
        return Optional.of(new KiStand(id, DokumentStatus.valueOf((String) d[0]), (Boolean) d[1],
                ((Number) d[2]).intValue(), (Boolean) d[3], (Boolean) d[4], (String) d[5], zeitpunkt(d[6]), pdfa,
                (String) d[10], dateinamenRegel((String) d[11]), (Boolean) d[12]));
    }

    private static Optional<DateinamenTreffer> dateinamenRegel(String json) {
        if (json == null) {
            return Optional.empty();
        }
        try {
            Map<String, Object> werte = JSON.readValue(json, DATEINAMEN_REGEL_TYP);
            return Optional.of(new DateinamenTreffer(((Number) werte.get("nr")).intValue(),
                    (String) werte.get("art"), JSON.convertValue(werte.get("felder"), DATEINAMEN_FELDER_TYP)));
        } catch (JsonProcessingException | ClassCastException e) {
            throw new IllegalStateException("Dateinamen-Regel am Dokument nicht lesbar", e);
        }
    }

    @Override
    public boolean vorschlagSpeichern(UUID id, int erwarteteVersion, Map<String, Object> vorschlag,
                                      Map<String, BigDecimal> sicherheit, UUID partnerId, String partnerName) {
        return vorschlagSpeichern(id, erwarteteVersion, vorschlag, sicherheit, partnerId, partnerName, false);
    }

    @Override
    public boolean onlineVorschlagErsetzen(UUID id, int erwarteteVersion, Map<String, Object> vorschlag,
                                           Map<String, BigDecimal> sicherheit, UUID partnerId, String partnerName) {
        return vorschlagSpeichern(id, erwarteteVersion, vorschlag, sicherheit, partnerId, partnerName, true);
    }

    /**
     * Ein Vorschlag ersetzt den Partner nur, wenn er aus dem KI-Vorschlag stammt oder noch leer ist; ein Partnername
     * aus Import oder Anlegen ohne Kontakt ({@code ki_partner_id} und {@code partner_id} leer) bleibt.
     */
    private static final String PARTNER_AUS_KI = "(ki_partner_id is not null and partner_id = ki_partner_id "
            + "or ki_partner_id is null and partner_id is null and partner_name is null)";
    /**
     * Kontakt des Abgleichs (Req 7.7). Ist genau dieser Kontakt schon von Hand gesetzt, bleibt die Spalte unverändert:
     * Sonst gälte die Handeingabe als KI-Partner und der nächste Vorschlag ersetzte sie.
     */
    private static final String KI_PARTNER = "case when partner_id = :partner then ki_partner_id else :partner end";

    private boolean vorschlagSpeichern(UUID id, int erwarteteVersion, Map<String, Object> vorschlag,
                                       Map<String, BigDecimal> sicherheit, UUID partnerId, String partnerName,
                                       boolean onlineErsetzen) {
        zeitgrenze();
        String sql = "update dokument set ki_vorschlag = cast(:vorschlag as jsonb), "
                + "ki_sicherheit = cast(:sicherheit as jsonb), status = 'EINGANGSKORB', version = version + 1, "
                + "fehler = case when fehler = 'KI_VORSCHLAG_UNVOLLSTAENDIG' then null else fehler end, "
                + "geaendert = clock_timestamp()"
                + (onlineErsetzen
                        ? ", partner_id = case when " + PARTNER_AUS_KI + " then :partner else partner_id end, "
                                + "partner_name = case when " + PARTNER_AUS_KI + " then :partnerName "
                                + "else partner_name end, ki_partner_id = " + KI_PARTNER
                        : partnerId == null ? "" : ", partner_name = case when " + PARTNER_AUS_KI
                                + " then :partnerName else partner_name end, partner_id = case when "
                                + PARTNER_AUS_KI + " then :partner else partner_id end, "
                                + "ki_partner_id = " + KI_PARTNER)
                + " where id = :id and status in ('VERARBEITUNG', 'EINGANGSKORB') and bestaetigt is null "
                + (onlineErsetzen
                        ? "and (ki_vorschlag is null or (lokaler_vorschlag is not null and lokales_modell is not null "
                                + "and ki_vorschlag->>'vorschlagHerkunft' is distinct from 'ONLINE' "
                                + "and ki_vorschlag->'herkunft'->>'vorschlag' is distinct from 'ONLINE')) "
                        : "and ki_vorschlag is null ")
                + "and version = :erwartet";
        var abfrage = em().createNativeQuery(sql)
                .setParameter("vorschlag", json(vorschlag))
                .setParameter("sicherheit", json(sicherheit))
                .setParameter("id", id)
                .setParameter("erwartet", erwarteteVersion);
        if (onlineErsetzen || partnerId != null) {
            abfrage.setParameter("partner", partnerId).setParameter("partnerName", Nfc.text(partnerName));
        }
        return abfrage.executeUpdate() == 1;
    }

    @Override
    public boolean kiVorschlagUnvollstaendig(UUID id, int erwarteteVersion) {
        zeitgrenze();
        return em().createNativeQuery("""
                        update dokument set fehler = 'KI_VORSCHLAG_UNVOLLSTAENDIG',
                            status = 'EINGANGSKORB', version = version + 1, geaendert = clock_timestamp()
                        where id = :id and status in ('VERARBEITUNG', 'EINGANGSKORB')
                            and bestaetigt is null and ki_vorschlag is null and version = :erwartet
                        """)
                .setParameter("id", id)
                .setParameter("erwartet", erwarteteVersion)
                .executeUpdate() == 1;
    }

    @Override
    public boolean ohneVorschlagWeiter(UUID id) {
        zeitgrenze();
        return em().createNativeQuery("update dokument set status = 'EINGANGSKORB', version = version + 1, "
                        + "geaendert = clock_timestamp() where id = :id and status = 'VERARBEITUNG'")
                .setParameter("id", id).executeUpdate() == 1;
    }

    private static String json(Object wert) {
        try {
            return JSON.writeValueAsString(wert);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("KI-Vorschlag nicht serialisierbar", e);
        }
    }

    private void zeitgrenze() {
        em().createNativeQuery("select set_config('statement_timeout', '" + ZEITGRENZE + "', true)").getSingleResult();
    }

    private static Instant zeitpunkt(Object wert) {
        return switch (wert) {
            case Instant i -> i;
            case OffsetDateTime o -> o.toInstant();
            case Timestamp t -> t.toInstant();
            default -> throw new IllegalStateException("Unerwarteter Typ für eingang: " + wert.getClass().getName());
        };
    }

    private static EntityManager em() {
        return DokumentEintrag.getEntityManager();
    }
}
