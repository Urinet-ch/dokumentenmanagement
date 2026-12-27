package ch.urinet.archiv.dokument.adapter.out.persistence;

import ch.urinet.archiv.ablage.domain.DateiRolle;
import ch.urinet.archiv.dokument.application.DateiFundstelle;
import ch.urinet.archiv.dokument.application.DokumentRepository;
import ch.urinet.archiv.dokument.application.Fassung;
import ch.urinet.archiv.dokument.application.NeueDatei;
import ch.urinet.archiv.dokument.application.NeuesDokument;
import ch.urinet.archiv.dokument.application.Seite;
import ch.urinet.archiv.konfiguration.application.KonfigurationVersionsPort;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import ch.urinet.archiv.dokument.domain.Dokument;
import ch.urinet.archiv.dokument.domain.DokumentFinanz;
import ch.urinet.archiv.dokument.domain.DokumentStatus;
import ch.urinet.archiv.dokument.domain.DokumentVertrag;
import ch.urinet.archiv.gemeinsam.adapter.out.persistence.KurzeAbfrage;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import io.quarkus.panache.common.Page;
import io.quarkus.panache.common.Sort;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.Query;
import jakarta.transaction.Transactional;

import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * {@link DokumentRepository} über {@link DokumentEintrag} im Schema des Mandanten der Anfrage (ADR-002); jede Abfrage
 * für einen Benutzer hängt den {@link VertraulichkeitFilter} an.
 */
@ApplicationScoped
public class PanacheDokumentRepository implements DokumentRepository {

    private static final ObjectMapper JSON = new ObjectMapper();
    /**
     * Sperrt die Prüfsumme im Schema des Mandanten bis zum Ende der Transaktion; zwei gleichzeitige Uploads derselben
     * Datei laufen so nacheinander, der zweite sieht die erste als Dublette (Req 3.4).
     */
    private static final String DUBLETTE_SPERREN =
            "select 1 from pg_advisory_xact_lock(hashtextextended(current_schema() || ':' || :sha, 0))";

    private static final String DUBLETTE = """
            select dokument_id from dokument_datei
            where sha256 = :sha and rolle = 'ORIGINAL' and status <> 'VERWORFEN'
            limit 1""";

    private static final String DOKUMENT_ANLEGEN = """
            insert into dokument (id, eingang, quelle, vertraulichkeit, erstellt_von, status, hinweis, dateiname,
                dateiname_regel, konfiguration_version)
            values (:id, :eingang, :quelle, 'PERSONAL', :erstelltVon, 'NEU', :hinweis, :dateiname,
                cast(:dateinameRegel as jsonb),
                :konfigurationVersion)""";

    private static final String ART_VORBELEGEN = """
            update dokument set art = :art
            where id = :id and status = 'NEU' and bestaetigt is null and art is null
              and exists (select 1 from dokumentart where code = :art and aktiv)""";

    private static final String DATEI_ANLEGEN = """
            insert into dokument_datei (dokument_id, rolle, nr, sha256, s3_schluessel, mime, groesse, empfangen)
            values (:id, :rolle, :nr, :sha, :schluessel, :mime, :groesse, :empfangen)""";

    private static final String DATEI_ABGELEGT = """
            update dokument_datei set s3_version = :version
            where dokument_id = :id and rolle = :rolle and nr = :nr""";

    private static final List<String> EINGANGSKORB = DokumentStatus.EINGANGSKORB_STATUS.stream()
            .map(Enum::name).sorted().toList();

    private final KonfigurationVersionsPort konfiguration;

    public PanacheDokumentRepository(KonfigurationVersionsPort konfiguration) {
        this.konfiguration = konfiguration;
    }

    @Override
    public Optional<Dokument> finden(UUID id, Sichtregel regel) {
        if (regel.jahresfreigabeDokumente() || regel.erfassung() != null) {
            VertraulichkeitFilter sicht = VertraulichkeitFilter.sql(regel, "d")
                    .und("d.id = :id", Map.of("id", id));
            Query abfrage = DokumentEintrag.getEntityManager().createNativeQuery(
                    "select d.* from dokument d where " + sicht.bedingung(), DokumentEintrag.class);
            sicht.parameter().forEach(abfrage::setParameter);
            @SuppressWarnings("unchecked")
            List<DokumentEintrag> zeilen = abfrage.getResultList();
            return zeilen.stream().findFirst()
                    .map(e -> dokument(e, DokumentFinanzEintrag.findById(e.id), DokumentVertragEintrag.findById(e.id)));
        }
        VertraulichkeitFilter filter = VertraulichkeitFilter.fuer(regel).und("id = :id", Map.of("id", id));
        return DokumentEintrag.<DokumentEintrag>find(filter.bedingung(), filter.parameter()).firstResultOptional()
                .map(e -> dokument(e, DokumentFinanzEintrag.findById(e.id), DokumentVertragEintrag.findById(e.id)));
    }

    @Override
    // REQUIRED stellt sicher, dass set_config und die Sichtabfrage dieselbe Transaktion verwenden.
    @Transactional(Transactional.TxType.REQUIRED)
    public List<Dokument> finden(Collection<UUID> ids, Sichtregel regel) {
        List<UUID> eindeutigeIds = ids.stream().distinct().toList();
        if (eindeutigeIds.isEmpty()) {
            return List.of();
        }
        VertraulichkeitFilter sicht = VertraulichkeitFilter.sql(regel, "d")
                .und("d.id in (:ids)", Map.of("ids", eindeutigeIds));
        var entityManager = DokumentEintrag.getEntityManager();
        KurzeAbfrage.ohneJit(entityManager);
        Query abfrage = entityManager.createNativeQuery(
                "select d.* from dokument d where " + sicht.bedingung(), DokumentEintrag.class);
        sicht.parameter().forEach(abfrage::setParameter);
        @SuppressWarnings("unchecked")
        List<DokumentEintrag> zeilen = abfrage.getResultList();
        List<UUID> sichtbareIds = zeilen.stream().map(e -> e.id).toList();
        Map<UUID, DokumentFinanzEintrag> finanz = new HashMap<>();
        Map<UUID, DokumentVertragEintrag> vertrag = new HashMap<>();
        if (!sichtbareIds.isEmpty()) {
            DokumentFinanzEintrag.<DokumentFinanzEintrag>list("dokumentId in ?1", sichtbareIds)
                    .forEach(f -> finanz.put(f.dokumentId, f));
            DokumentVertragEintrag.<DokumentVertragEintrag>list("dokumentId in ?1", sichtbareIds)
                    .forEach(v -> vertrag.put(v.dokumentId, v));
        }
        return zeilen.stream().map(e -> dokument(e, finanz.get(e.id), vertrag.get(e.id))).toList();
    }

    @Override
    public boolean sichtbar(UUID id, Sichtregel regel) {
        if (regel.jahresfreigabeDokumente() || regel.erfassung() != null) {
            VertraulichkeitFilter sicht = VertraulichkeitFilter.sql(regel, "d")
                    .und("d.id = :id", Map.of("id", id));
            Query abfrage = DokumentEintrag.getEntityManager().createNativeQuery(
                    "select count(*) from dokument d where " + sicht.bedingung());
            sicht.parameter().forEach(abfrage::setParameter);
            return ((Number) abfrage.getSingleResult()).longValue() > 0;
        }
        VertraulichkeitFilter filter = VertraulichkeitFilter.fuer(regel).und("id = :id", Map.of("id", id));
        return DokumentEintrag.count(filter.bedingung(), filter.parameter()) > 0;
    }

    @Override
    // REQUIRED stellt sicher, dass set_config und die Sichtabfrage dieselbe Transaktion verwenden.
    @Transactional(Transactional.TxType.REQUIRED)
    public Set<UUID> sichtbareIds(Collection<UUID> ids, Sichtregel regel) {
        List<UUID> eindeutigeIds = ids.stream().distinct().toList();
        if (eindeutigeIds.isEmpty()) {
            return Set.of();
        }
        Map<String, Object> parameter = new HashMap<>();
        List<String> platzhalter = new ArrayList<>();
        for (int i = 0; i < eindeutigeIds.size(); i++) {
            String name = "sichtbareId" + i;
            platzhalter.add(":" + name);
            parameter.put(name, eindeutigeIds.get(i));
        }
        VertraulichkeitFilter sicht = VertraulichkeitFilter.sql(regel, "d")
                .und("d.id in (" + String.join(", ", platzhalter) + ")", parameter);
        var entityManager = DokumentEintrag.getEntityManager();
        KurzeAbfrage.ohneJit(entityManager);
        Query abfrage = entityManager.createNativeQuery(
                "select d.id from dokument d where " + sicht.bedingung());
        sicht.parameter().forEach(abfrage::setParameter);
        @SuppressWarnings("unchecked")
        List<UUID> sichtbare = abfrage.getResultList();
        return Set.copyOf(sichtbare);
    }

    @Override
    public List<UUID> wissensquellenNachSha256(String sha256, Sichtregel regel) {
        VertraulichkeitFilter sicht = VertraulichkeitFilter.sql(regel, "d");
        var abfrage = DokumentEintrag.getEntityManager().createNativeQuery("""
                select distinct d.id from dokument d join dokument_datei f on f.dokument_id = d.id
                where f.sha256 = :sha and f.rolle = 'ORIGINAL' and f.status = 'AKTIV'
                  and d.status = 'ARCHIVIERT'
                  and exists (select 1 from wissensquelle_markierung m
                      where m.dokument_id = d.id and m.beendet_am is null) and
                """ + sicht.bedingung(), UUID.class).setParameter("sha", sha256);
        sicht.parameter().forEach(abfrage::setParameter);
        @SuppressWarnings("unchecked")
        List<UUID> treffer = abfrage.getResultList();
        return List.copyOf(treffer);
    }

    @Override
    public List<Fassung> fassungen(UUID id, int bisVersion) {
        return DokumentVersionEintrag.<DokumentVersionEintrag>find("dokumentId = ?1 and version < ?2",
                        Sort.descending("version", "id"), id, bisVersion)
                .stream().map(v -> new Fassung(v.version, java.util.Objects.requireNonNull(v.konfigurationVersion),
                        v.zeit.toInstant(), v.geaendertVon, v.grund)).toList();
    }

    @Override
    public Optional<DateiFundstelle> dateiFinden(UUID id, Sichtregel regel, DateiRolle rolle, int nr) {
        VertraulichkeitFilter sicht = VertraulichkeitFilter.sql(regel, "d");
        String sql = rolle == DateiRolle.PDFA
                ? "select d.s3_pdfa, d.s3_version_pdfa, 'application/pdf' from dokument d "
                + "where d.id = :id and d.status <> 'VERWORFEN' "
                + "and d.s3_pdfa is not null and d.s3_version_pdfa is not null and " + sicht.bedingung()
                : "select f.s3_schluessel, f.s3_version, f.mime from dokument d "
                + "join dokument_datei f on f.dokument_id = d.id "
                + "where d.id = :id and d.status <> 'VERWORFEN' and f.rolle = :rolle and f.nr = :nr "
                + "and f.status = 'AKTIV' and f.s3_version is not null and " + sicht.bedingung();
        var abfrage = DokumentEintrag.getEntityManager().createNativeQuery(sql).setParameter("id", id);
        sicht.parameter().forEach(abfrage::setParameter);
        if (rolle != DateiRolle.PDFA) {
            abfrage.setParameter("rolle", rolle.name()).setParameter("nr", nr);
        }
        @SuppressWarnings("unchecked")
        List<Object[]> zeilen = abfrage.getResultList();
        return zeilen.stream().findFirst().map(z -> new DateiFundstelle((String) z[0], (String) z[1], (String) z[2]));
    }

    @Override
    public Seite<Dokument> eingangskorb(Sichtregel regel, int seite, int groesse) {
        if (regel.jahresfreigabeDokumente() || regel.erfassung() != null) {
            return eingangskorbMitSqlSicht(regel, seite, groesse);
        }
        Map<String, Object> parameter = new HashMap<>();
        parameter.put("status", EINGANGSKORB);
        String bedingung = "status in :status";
        if (regel.eingangskorbNurErfasste()) {
            bedingung += " and erstelltVon = :erfasser";
            parameter.put("erfasser", regel.benutzer());
        }
        VertraulichkeitFilter filter = VertraulichkeitFilter.fuer(regel).und(bedingung, parameter);
        long gesamt = DokumentEintrag.count(filter.bedingung(), filter.parameter());
        List<DokumentEintrag> zeilen = DokumentEintrag.<DokumentEintrag>find(filter.bedingung(),
                Sort.descending("eingang", "id"), filter.parameter()).page(Page.of(seite, groesse)).list();
        List<UUID> ids = zeilen.stream().map(e -> e.id).toList();
        Map<UUID, DokumentFinanzEintrag> finanz = new HashMap<>();
        Map<UUID, DokumentVertragEintrag> vertrag = new HashMap<>();
        if (!ids.isEmpty()) {
            DokumentFinanzEintrag.<DokumentFinanzEintrag>list("dokumentId in ?1", ids)
                    .forEach(f -> finanz.put(f.dokumentId, f));
            DokumentVertragEintrag.<DokumentVertragEintrag>list("dokumentId in ?1", ids)
                    .forEach(v -> vertrag.put(v.dokumentId, v));
        }
        List<Dokument> eintraege = zeilen.stream()
                .map(e -> dokument(e, finanz.get(e.id), vertrag.get(e.id))).toList();
        return new Seite<>(eintraege, gesamt);
    }

    private Seite<Dokument> eingangskorbMitSqlSicht(Sichtregel regel, int seite, int groesse) {
        VertraulichkeitFilter sicht = VertraulichkeitFilter.sql(regel, "d");
        String statussen = EINGANGSKORB.stream().map(s -> "'" + s + "'").collect(java.util.stream.Collectors.joining(", "));
        VertraulichkeitFilter filter = sicht.und("d.status in (" + statussen + ")", Map.of());
        var em = DokumentEintrag.getEntityManager();
        Query zaehlung = em.createNativeQuery("select count(*) from dokument d where " + filter.bedingung());
        filter.parameter().forEach(zaehlung::setParameter);
        long gesamt = ((Number) zaehlung.getSingleResult()).longValue();
        Query abfrage = em.createNativeQuery("""
                select d.* from dokument d
                where %s
                order by d.eingang desc, d.id desc
                limit :groesse offset :start
                """.formatted(filter.bedingung()), DokumentEintrag.class);
        filter.parameter().forEach(abfrage::setParameter);
        abfrage.setParameter("groesse", groesse).setParameter("start", seite * groesse);
        @SuppressWarnings("unchecked")
        List<DokumentEintrag> zeilen = abfrage.getResultList();
        List<UUID> ids = zeilen.stream().map(e -> e.id).toList();
        Map<UUID, DokumentFinanzEintrag> finanz = new HashMap<>();
        Map<UUID, DokumentVertragEintrag> vertrag = new HashMap<>();
        if (!ids.isEmpty()) {
            DokumentFinanzEintrag.<DokumentFinanzEintrag>list("dokumentId in ?1", ids)
                    .forEach(f -> finanz.put(f.dokumentId, f));
            DokumentVertragEintrag.<DokumentVertragEintrag>list("dokumentId in ?1", ids)
                    .forEach(v -> vertrag.put(v.dokumentId, v));
        }
        List<Dokument> dokumente = zeilen.stream()
                .map(e -> dokument(e, finanz.get(e.id), vertrag.get(e.id))).toList();
        return new Seite<>(dokumente, gesamt);
    }

    @Override
    public long anzahlMitArt(String art) {
        return DokumentEintrag.count("art", art);
    }

    @Override
    public Optional<UUID> dubletteSperren(String sha256) {
        var em = DokumentEintrag.getEntityManager();
        em.createNativeQuery(DUBLETTE_SPERREN).setParameter("sha", sha256).getSingleResult();
        @SuppressWarnings("unchecked")
        List<UUID> treffer = em.createNativeQuery(DUBLETTE, UUID.class).setParameter("sha", sha256).getResultList();
        return treffer.stream().findFirst();
    }

    @Override
    public void anlegen(NeuesDokument dokument) {
        DokumentEintrag.getEntityManager().createNativeQuery(DOKUMENT_ANLEGEN)
                .setParameter("id", dokument.id())
                .setParameter("eingang", dokument.eingang().atOffset(ZoneOffset.UTC))
                .setParameter("quelle", dokument.quelle())
                .setParameter("erstelltVon", dokument.erstelltVon())
                .setParameter("hinweis", dokument.hinweis().orElse(null))
                .setParameter("dateiname", dokument.dateiname().orElse(null))
                .setParameter("dateinameRegel", dokument.dateinameRegel().map(treffer -> json(treffer.alsMap()))
                        .orElse(null))
                .setParameter("konfigurationVersion", konfiguration.aktuelleVersion())
                .executeUpdate();
    }

    private static String json(Object wert) {
        try {
            return JSON.writeValueAsString(wert);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Dateinamen-Regel nicht serialisierbar", e);
        }
    }

    @Override
    public boolean artVorbelegen(UUID id, String art) {
        return DokumentEintrag.getEntityManager().createNativeQuery(ART_VORBELEGEN)
                .setParameter("id", id)
                .setParameter("art", art)
                .executeUpdate() == 1;
    }

    @Override
    public void dateiAnlegen(NeueDatei datei) {
        DokumentEintrag.getEntityManager().createNativeQuery(DATEI_ANLEGEN)
                .setParameter("id", datei.dokumentId())
                .setParameter("rolle", datei.rolle().name())
                .setParameter("nr", datei.nr())
                .setParameter("sha", datei.sha256())
                .setParameter("schluessel", datei.s3Schluessel())
                .setParameter("mime", datei.mime())
                .setParameter("groesse", datei.groesse())
                .setParameter("empfangen", datei.empfangen().atOffset(ZoneOffset.UTC))
                .executeUpdate();
    }

    @Override
    public void dateiAbgelegt(UUID dokumentId, DateiRolle rolle, int nr, String s3Version) {
        DokumentEintrag.getEntityManager().createNativeQuery(DATEI_ABGELEGT)
                .setParameter("version", s3Version).setParameter("id", dokumentId)
                .setParameter("rolle", rolle.name()).setParameter("nr", nr)
                .executeUpdate();
    }

    private static Dokument dokument(DokumentEintrag e, DokumentFinanzEintrag f, DokumentVertragEintrag v) {
        return new Dokument(e.id, e.art, e.titel, e.datum, e.eingang.toInstant(), e.quelle,
                e.tags == null ? List.of() : List.of(e.tags), e.vertraulichkeit, e.personBenutzer, e.erstelltVon,
                DokumentStatus.valueOf(e.status), e.bestaetigt == null ? null : e.bestaetigt.toInstant(),
                e.geschaeftsjahr, e.aufbewahrenBis, e.sperreBis, e.fristAbgelaufen, e.zusatz, e.version, e.fehler,
                e.pdfaFehlt, e.seiten, e.partnerId, e.partnerName, e.kiVorschlag, e.kiSicherheit, e.projekt,
                e.dateiname,
                f == null ? null : new DokumentFinanz(f.belegnummer, f.richtung, f.betrag, f.waehrung, f.faelligkeit,
                        f.qrReferenz, f.konto),
                v == null ? null : new DokumentVertrag(v.gueltigAb, v.gueltigBis, v.kuendigungsfrist,
                        v.naechsteFrist), e.stapelId, e.stapelVon, e.stapelBis, e.lokalesModell,
                e.lokalBereitgestelltAm == null ? null : e.lokalBereitgestelltAm.toInstant());
    }
}
