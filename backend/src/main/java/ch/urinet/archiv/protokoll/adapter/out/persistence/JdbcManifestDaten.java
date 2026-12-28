package ch.urinet.archiv.protokoll.adapter.out.persistence;

import ch.urinet.archiv.gemeinsam.adapter.out.persistence.KurzeAbfrage;
import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.application.ManifestDaten;
import ch.urinet.archiv.protokoll.application.ManifestDaten.Bestandsdatei;
import ch.urinet.archiv.protokoll.application.ManifestErzeugen;
import ch.urinet.archiv.protokoll.application.ProtokollZeilenSerialisierung;
import ch.urinet.archiv.protokoll.application.ProtokollZeilenSerialisierung.Spalte;
import ch.urinet.archiv.protokoll.application.ProtokollZeilenSerialisierung.Wertart;
import ch.urinet.archiv.protokoll.domain.ManifestEintrag;
import ch.urinet.archiv.protokoll.domain.ManifestInhalt;
import ch.urinet.archiv.protokoll.domain.ProtokollBlattAbgleich;
import ch.urinet.archiv.protokoll.domain.ProtokollHash;
import ch.urinet.archiv.protokoll.domain.Sha256;
import ch.urinet.archiv.protokoll.domain.Vorher;
import ch.urinet.archiv.verarbeitung.application.ManifestVergleich;
import ch.urinet.archiv.verarbeitung.application.PrueflaufRegister;
import ch.urinet.archiv.verarbeitung.application.ProtokollBlattVergleich;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.agroal.api.AgroalDataSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Manifest-Daten per JDBC im Schema des Mandanten aus dem Kontext (Schema immer qualifiziert, design.md «Mandant»).
 * Lesen und Schreiben nur in der JTA-Transaktion des Aufrufers, jede Transaktion mit {@code statement_timeout}.
 * <p>
 * Blatt je Protokollzeile (design.md «Manifest», Wahl «SHA-256 je Zeile»): {@code SHA-256(JCS(zeile))} über alle
 * Spalten der Zeile mit ihren Spaltennamen; {@code zeit} als UTC-Instant, UUID und {@code inet} als Text, JSONB als
 * Baum.
 */
@ApplicationScoped
public class JdbcManifestDaten implements ManifestDaten, ProtokollBlattVergleich {

    private static final Pattern SCHEMA = Pattern.compile("^m_[a-z0-9_]+$");
    private static final String ZEITGRENZE = "select set_config('statement_timeout', '60s', true)";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final TypeReference<List<Map<String, String>>> PRUEFDATEN = new TypeReference<>() {
    };

    private final Instance<AgroalDataSource> datenquelle;
    private final MandantAufloesung aufloesung;

    public JdbcManifestDaten(Instance<AgroalDataSource> datenquelle, MandantAufloesung aufloesung) {
        this.datenquelle = datenquelle;
        this.aufloesung = aufloesung;
    }

    @Override
    public Optional<ManifestStand> letztes() {
        return lesenStand("order by datum desc limit 1", null);
    }

    @Override
    public Optional<ManifestStand> stand(LocalDate tag) {
        return lesenStand("where datum = ?", java.util.Objects.requireNonNull(tag, "datum"));
    }

    @Override
    public List<Zustaendig> prueflaufFenster(Optional<LocalDate> nach, int anzahl) {
        if (anzahl < 1) {
            throw new IllegalArgumentException("Die Seitengrösse muss positiv sein");
        }
        String s = schema();
        String sql = "select m.datum, m.von, m.bis, m.sha256, m.vorher_sha256, "
                + "case when p.datum is null then m.von is null and m.vorher_sha256 is null "
                + "else coalesce(m.von = p.bis and m.vorher_sha256 = p.sha256, false) end as kette_intakt "
                + "from " + s + ".manifest m left join lateral (select datum, bis, sha256 from " + s
                + ".manifest v where v.datum < m.datum order by v.datum desc limit 1) p on true"
                + (nach.isPresent() ? " where m.datum > ?" : "") + " order by m.datum limit ?";
        try (Connection v = verbindung(); PreparedStatement p = v.prepareStatement(sql)) {
            int parameter = 1;
            if (nach.isPresent()) {
                p.setObject(parameter++, nach.get());
            }
            p.setInt(parameter, anzahl);
            try (ResultSet r = p.executeQuery()) {
                List<Zustaendig> ergebnis = new ArrayList<>();
                while (r.next()) {
                    OffsetDateTime von = r.getObject(2, OffsetDateTime.class);
                    ergebnis.add(new Zustaendig(r.getObject(1, LocalDate.class),
                            Optional.ofNullable(von).map(OffsetDateTime::toInstant),
                            r.getObject(3, OffsetDateTime.class).toInstant(), r.getString(4),
                            Optional.ofNullable(r.getString(5)), r.getBoolean(6)));
                }
                return ergebnis;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Manifestfenster für den Prüflauf nicht gelesen (SQLState "
                    + e.getSQLState() + ")", new SQLException((String) null, e.getSQLState()));
        }
    }

    @Override
    public List<Sperrpruefstand> sperrpruefstaende(Optional<LocalDate> nach, int anzahl) {
        if (anzahl < 1) {
            throw new IllegalArgumentException("Die Seitengrösse muss positiv sein");
        }
        String sql = "select datum, von, bis, sperre_bis from " + schema()
                + ".manifest" + (nach.isPresent() ? " where datum > ?" : "") + " order by datum limit ?";
        try (Connection v = verbindung(); PreparedStatement p = v.prepareStatement(sql)) {
            int parameter = 1;
            if (nach.isPresent()) {
                p.setObject(parameter++, nach.get());
            }
            p.setInt(parameter, anzahl);
            try (ResultSet r = p.executeQuery()) {
                List<Sperrpruefstand> ergebnis = new ArrayList<>();
                while (r.next()) {
                    OffsetDateTime von = r.getObject(2, OffsetDateTime.class);
                    ergebnis.add(new Sperrpruefstand(r.getObject(1, LocalDate.class),
                            Optional.ofNullable(von).map(OffsetDateTime::toInstant),
                            r.getObject(3, OffsetDateTime.class).toInstant(),
                            Optional.ofNullable(r.getObject(4, OffsetDateTime.class))
                                    .map(OffsetDateTime::toInstant)));
                }
                return List.copyOf(ergebnis);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Manifeste nicht gelesen", e);
        }
    }

    private Optional<ManifestStand> lesenStand(String auswahl, LocalDate tag) {
        String s = schema();
        try (Connection v = verbindung()) {
            LocalDate datum;
            Instant bis;
            String sha256;
            String sig;
            try (PreparedStatement p = v.prepareStatement("select datum, bis, sha256, sig_sha256 from " + s
                    + ".manifest " + auswahl)) {
                if (tag != null) {
                    p.setObject(1, tag);
                }
                try (ResultSet r = p.executeQuery()) {
                    if (!r.next()) {
                        return Optional.empty();
                    }
                    datum = r.getObject(1, LocalDate.class);
                    bis = r.getObject(2, OffsetDateTime.class).toInstant();
                    sha256 = r.getString(3);
                    sig = r.getString(4);
                }
            }
            List<Zeitstempel> stempel = new ArrayList<>();
            try (PreparedStatement p = v.prepareStatement("select dienst, gen_time, tsr_sha256, s3_schluessel, "
                    + "s3_version, pruefdaten::text from " + s + ".manifest_zeitstempel where datum = ? order by dienst")) {
                p.setObject(1, datum);
                try (ResultSet r = p.executeQuery()) {
                    while (r.next()) {
                        List<Pruefdatei> pruefdaten = JSON.readValue(r.getString(6), PRUEFDATEN).stream()
                                .map(m -> new Pruefdatei(m.get("art"), m.get("sha256"), m.get("s3_version")))
                                .toList();
                        stempel.add(new Zeitstempel(r.getString(1), r.getObject(2, OffsetDateTime.class).toInstant(),
                                new ch.urinet.archiv.ablage.domain.AbgelegteDatei(r.getString(4), r.getString(5),
                                        r.getString(3), 0, Optional.empty()),
                                pruefdaten));
                    }
                }
            }
            Vorher verweis = ManifestErzeugen.verweis(sig, stempel);
            return Optional.of(new ManifestStand(datum, bis, sha256, verweis));
        } catch (SQLException | JsonProcessingException e) {
            throw new IllegalStateException("Manifest nicht gelesen", e);
        }
    }

    @Override
    public Optional<Zustaendig> zustaendig(Instant zeitpunkt) {
        java.util.Objects.requireNonNull(zeitpunkt, "zeitpunkt");
        String sql = "select datum, von, bis, sha256, vorher_sha256 from " + schema()
                + ".manifest where (von is null or von <= ?) "
                + "and bis > ? order by datum limit 1";
        try (Connection v = verbindung(); PreparedStatement p = v.prepareStatement(sql)) {
            p.setObject(1, zeit(zeitpunkt), Types.TIMESTAMP_WITH_TIMEZONE);
            p.setObject(2, zeit(zeitpunkt), Types.TIMESTAMP_WITH_TIMEZONE);
            try (ResultSet r = p.executeQuery()) {
                if (!r.next()) {
                    return Optional.empty();
                }
                return Optional.of(new Zustaendig(r.getObject(1, LocalDate.class),
                        Optional.ofNullable(r.getObject(2, OffsetDateTime.class)).map(OffsetDateTime::toInstant),
                        r.getObject(3, OffsetDateTime.class).toInstant(), r.getString(4),
                        Optional.ofNullable(r.getString(5))));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Zuständiges Manifest nicht gelesen", e);
        }
    }

    @Override
    public List<ManifestEintrag> eintraege(Instant von, Instant bis) {
        return bestandsdateien(von, bis).stream().map(Bestandsdatei::eintrag).toList();
    }

    @Override
    public List<Bestandsdatei> bestandsdateien(Instant von, Instant bis) {
        String s = schema();
        String sql = "select d.id, lower(f.rolle), f.nr, f.sha256, f.s3_version, f.s3_schluessel from "
                + s + ".dokument d join " + s
                + ".dokument_datei f on f.dokument_id = d.id and f.status = 'AKTIV' where " + fenster("d.archiviert")
                + " union all select d.id, 'pdfa', 1, d.sha256_pdfa, d.s3_version_pdfa, d.s3_pdfa from "
                + s + ".dokument d "
                + "where d.sha256_pdfa is not null and " + fenster("d.archiviert")
                // archivierte Stapel-Originale wie andere archivierte Dateien (Spec 09, Req 5.6)
                + " union all select t.id, 'stapel', 1, t.sha256, t.archiv_version, t.archiv_schluessel from "
                + s + ".stapel t "
                + "where t.status = 'ABGESCHLOSSEN' and " + fenster("t.abgeschlossen");
        try (Connection v = verbindung(); PreparedStatement p = v.prepareStatement(sql)) {
            int i = fensterSetzen(p, 1, von, bis);
            i = fensterSetzen(p, i, von, bis);
            fensterSetzen(p, i, von, bis);
            List<Bestandsdatei> liste = new ArrayList<>();
            try (ResultSet r = p.executeQuery()) {
                while (r.next()) {
                    liste.add(new Bestandsdatei(new ManifestEintrag(r.getObject(1, UUID.class), r.getString(2),
                            r.getInt(3), r.getString(4), r.getString(5)), Optional.ofNullable(r.getString(6))));
                }
            }
            return liste;
        } catch (SQLException e) {
            throw new IllegalStateException("Einträge des Manifests nicht gelesen", e);
        }
    }

    @Override
    public Fristen fristen(Instant von, Instant bis) {
        String s = schema();
        String sql = "select count(*), bool_or(aufbewahren_bis is null), max(aufbewahren_bis) from (select "
                + "aufbewahren_bis from " + s + ".dokument where " + fenster("archiviert")
                + " union all select aufbewahren_bis from " + s + ".stapel where status = 'ABGESCHLOSSEN' and "
                + fenster("abgeschlossen") + ") f";
        try (Connection v = verbindung(); PreparedStatement p = v.prepareStatement(sql)) {
            fensterSetzen(p, fensterSetzen(p, 1, von, bis), von, bis);
            try (ResultSet r = p.executeQuery()) {
                r.next();
                long anzahl = r.getLong(1);
                boolean unbefristet = r.getBoolean(2);
                Date spaetestens = r.getDate(3);
                return new Fristen(anzahl, unbefristet,
                        Optional.ofNullable(spaetestens).map(Date::toLocalDate));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Fristen des Manifests nicht gelesen", e);
        }
    }

    @Override
    public List<Blatt> blaetter(String tabelle, Instant von, Instant bis) {
        return blaetter(tabelle, von, bis, false);
    }

    @Override
    public List<Blatt> blaetterBis(String tabelle, Instant bis) {
        return blaetter(tabelle, null, bis, false, true);
    }

    private List<Blatt> blaetter(String tabelle, Instant von, Instant bis, boolean ohneJit) {
        return blaetter(tabelle, von, bis, ohneJit, false);
    }

    private List<Blatt> blaetter(String tabelle, Instant von, Instant bis, boolean ohneJit, boolean nurBis) {
        List<Spalte> spalten = ProtokollZeilenSerialisierung.spalten(tabelle);
        String zeit = ProtokollZeilenSerialisierung.zeit(tabelle);
        String sql = "select " + ProtokollZeilenSerialisierung.auswahl(tabelle) + " from "
                + ProtokollZeilenSerialisierung.quelle(schema(), tabelle) + " where "
                + (nurBis ? zeit + " <= ?" : fenster(zeit))
                + " order by " + ProtokollZeilenSerialisierung.id(tabelle);
        try (Connection v = verbindung(); PreparedStatement p = v.prepareStatement(sql)) {
            if (ohneJit) {
                KurzeAbfrage.ohneJit(v);
            }
            if (nurBis) {
                p.setObject(1, bis.atOffset(ZoneOffset.UTC), Types.TIMESTAMP_WITH_TIMEZONE);
            } else {
                fensterSetzen(p, 1, von, bis);
            }
            List<Blatt> liste = new ArrayList<>();
            try (ResultSet r = p.executeQuery()) {
                while (r.next()) {
                    Map<String, Object> zeile = new java.util.LinkedHashMap<>();
                    for (int i = 0; i < spalten.size(); i++) {
                        Spalte spalte = spalten.get(i);
                        zeile.put(spalte.name(), wert(spalte, r, i + 1));
                    }
                    liste.add(new Blatt(r.getLong("id"), ProtokollZeilenSerialisierung.sha256(tabelle, zeile)));
                }
            }

            return liste;
        } catch (SQLException | JsonProcessingException e) {
            throw new IllegalStateException("Protokollzeilen nicht gelesen", e);
        }
    }

    @Override
    public Set<String> manifestierteTabellenBis(LocalDate datum) {
        String s = schema();
        String sql = "select protokolle::text from " + s
                + ".manifest where datum < ? order by datum desc limit 1";
        try (Connection v = verbindung(); PreparedStatement p = v.prepareStatement(sql)) {
            KurzeAbfrage.ohneJit(v);
            p.setObject(1, datum);
            try (ResultSet r = p.executeQuery()) {
                return r.next() ? wurzeln(r.getString(1)).keySet() : Set.of();
            }
        } catch (SQLException | JsonProcessingException e) {
            throw new IllegalStateException("Manifestierte Protokolltabellen nicht gelesen", e);
        }
    }

    @Override
    public Optional<ManifestVergleich.Fenster> naechstes(Optional<LocalDate> nach) {
        String sql = "select datum, von, bis, sha256, vorher_sha256 from " + schema()
                + ".manifest where (cast(? as date) is null or datum > ?) order by datum limit 1";
        try (Connection v = verbindung(); PreparedStatement p = v.prepareStatement(sql)) {
            KurzeAbfrage.ohneJit(v);
            p.setObject(1, nach.orElse(null), Types.DATE);
            p.setObject(2, nach.orElse(null), Types.DATE);
            try (ResultSet r = p.executeQuery()) {
                if (!r.next()) {
                    return Optional.empty();
                }
                return Optional.of(new ManifestVergleich.Fenster(r.getObject(1, LocalDate.class),
                        Optional.ofNullable(r.getObject(2, OffsetDateTime.class)).map(OffsetDateTime::toInstant),
                        r.getObject(3, OffsetDateTime.class).toInstant(), r.getString(4),
                        Optional.ofNullable(r.getString(5))));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Protokollfenster nicht gelesen", e);
        }
    }

    @Override
    public Optional<ManifestVergleich.Fenster> fenster(LocalDate datum) {
        String sql = "select datum, von, bis, sha256, vorher_sha256 from " + schema() + ".manifest where datum = ?";
        try (Connection v = verbindung(); PreparedStatement p = v.prepareStatement(sql)) {
            KurzeAbfrage.ohneJit(v);
            p.setObject(1, datum);
            try (ResultSet r = p.executeQuery()) {
                if (!r.next()) {
                    return Optional.empty();
                }
                return Optional.of(new ManifestVergleich.Fenster(r.getObject(1, LocalDate.class),
                        Optional.ofNullable(r.getObject(2, OffsetDateTime.class)).map(OffsetDateTime::toInstant),
                        r.getObject(3, OffsetDateTime.class).toInstant(), r.getString(4),
                        Optional.ofNullable(r.getString(5))));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Protokollfenster nicht gelesen", e);
        }
    }

    @Override
    public List<ProtokollBlattVergleich.Abweichung> pruefeKette(ManifestVergleich.Fenster fenster) {
        String s = schema();
        try (Connection v = verbindung()) {
            KurzeAbfrage.ohneJit(v);
            OffsetDateTime von;
            String vorherSha256;
            try (PreparedStatement p = v.prepareStatement(
                    "select von, vorher_sha256 from " + s + ".manifest where datum = ?")) {
                p.setObject(1, fenster.datum());
                try (ResultSet r = p.executeQuery()) {
                    if (!r.next()) {
                        throw new IllegalStateException("Protokollfenster fehlt");
                    }
                    von = r.getObject(1, OffsetDateTime.class);
                    vorherSha256 = r.getString(2);
                }
            }
            try (PreparedStatement p = v.prepareStatement("select bis, sha256 from " + s
                    + ".manifest where datum < ? order by datum desc limit 1")) {
                p.setObject(1, fenster.datum());
                try (ResultSet r = p.executeQuery()) {
                    if (r.next()) {
                        Instant bis = r.getObject(1, OffsetDateTime.class).toInstant();
                        String sha256 = r.getString(2);
                        if (von != null && von.toInstant().equals(bis) && sha256.equals(vorherSha256)) {
                            return List.of();
                        }
                    } else if (von == null && vorherSha256 == null) {
                        return List.of();
                    }
                }
            }
            return List.of(new ProtokollBlattVergleich.Abweichung(PrueflaufRegister.Art.MANIFEST_PRUEFSUMME,
                    "protokoll/manifest-kette"));
        } catch (SQLException e) {
            throw new IllegalStateException("Manifestkette nicht gelesen", e);
        }
    }

    @Override
    public List<ProtokollBlattVergleich.Abweichung> pruefen(ManifestVergleich.Fenster fenster,
            Map<String, ManifestVergleich.ProtokollWurzel> erwarteteWurzeln) {
        String s = schema();
        Map<String, ProtokollHash> wurzeln = new LinkedHashMap<>();
        erwarteteWurzeln.forEach((tabelle, wurzel) ->
                wurzeln.put(tabelle, new ProtokollHash(wurzel.anzahl(), wurzel.sha256())));
        Map<String, Map<Long, String>> festgehalten = new LinkedHashMap<>();
        Map<String, Map<Long, String>> neuBerechnet = new LinkedHashMap<>();
        Set<String> tabellen = new java.util.TreeSet<>(erwarteteWurzeln.keySet());
        tabellen.addAll(ProtokollHash.BESTEHENDE_TABELLEN);
        Set<String> vorherManifestiert = manifestierteTabellenBis(fenster.datum());
        for (String tabelle : tabellen) {
            if (!ProtokollZeilenSerialisierung.tabellen().contains(tabelle)) {
                continue;
            }
            festgehalten.put(tabelle, blattHashwerte(festgehalteneBlaetter(s, fenster.datum(), tabelle)));
            List<Blatt> neu = ProtokollZeilenSerialisierung.altbestandTabellen().contains(tabelle)
                    && erwarteteWurzeln.containsKey(tabelle) && !vorherManifestiert.contains(tabelle)
                    ? blaetter(tabelle, null, fenster.bis(), true, true)
                    : blaetter(tabelle, fenster.von().orElse(null), fenster.bis(), true);
            neuBerechnet.put(tabelle, blattHashwerte(neu));
        }
        List<ProtokollBlattVergleich.Abweichung> ergebnis = new ArrayList<>();
        // Req 9.9 ist noch nicht umgesetzt: Bis die Löschfunktion explizite Vermerke liefert, wird keine Löschung erlaubt.
        for (ProtokollBlattAbgleich.Abweichung abweichung : ProtokollBlattAbgleich.pruefen(
                wurzeln, festgehalten, neuBerechnet, java.util.Set.of())) {
            String schluessel = "protokoll/" + abweichung.tabelle()
                    + (abweichung.zeileId() == null ? "" : "/" + abweichung.zeileId());
            PrueflaufRegister.Art art = abweichung.art() == ProtokollBlattAbgleich.Art.BLATT_FEHLT
                    ? PrueflaufRegister.Art.MANIFEST_EINTRAG_FEHLT : PrueflaufRegister.Art.MANIFEST_PRUEFSUMME;
            ergebnis.add(new ProtokollBlattVergleich.Abweichung(art, schluessel));
        }
        Map<String, ProtokollHash> festgehalteneWurzeln = wurzeln(s, fenster.datum());
        if (!festgehalteneWurzeln.equals(wurzeln)) {
            ergebnis.add(new ProtokollBlattVergleich.Abweichung(PrueflaufRegister.Art.MANIFEST_PRUEFSUMME,
                    "protokoll/manifest"));
        }
        return List.copyOf(ergebnis);
    }

    private static Map<Long, String> blattHashwerte(List<Blatt> blaetter) {
        Map<Long, String> hashwerte = new LinkedHashMap<>();
        for (Blatt blatt : blaetter) {
            if (hashwerte.put(blatt.zeileId(), blatt.sha256()) != null) {
                throw new IllegalStateException("Doppeltes Protokollblatt");
            }
        }
        return Map.copyOf(hashwerte);
    }

    private Map<String, ProtokollHash> wurzeln(String s, LocalDate datum) {
        String sql = "select protokolle::text from " + s + ".manifest where datum = ?";
        try (Connection v = verbindung(); PreparedStatement p = v.prepareStatement(sql)) {
            KurzeAbfrage.ohneJit(v);
            p.setObject(1, datum);
            try (ResultSet r = p.executeQuery()) {
                if (!r.next()) {
                    throw new IllegalStateException("Festgehaltenes Protokollmanifest fehlt");
                }
                return wurzeln(r.getString(1));
            }
        } catch (SQLException | JsonProcessingException e) {
            throw new IllegalStateException("Protokollwurzeln nicht gelesen", e);
        }
    }

    private static Map<String, ProtokollHash> wurzeln(String text) throws JsonProcessingException {
        Map<String, Map<String, Object>> gespeicherte = JSON.readValue(text,
                new TypeReference<Map<String, Map<String, Object>>>() { });
        Map<String, ProtokollHash> wurzeln = new LinkedHashMap<>();
        gespeicherte.forEach((tabelle, wert) -> {
            Object anzahl = wert.get("anzahl");
            Object sha256 = wert.get("sha256");
            if (!(anzahl instanceof Number n) || !(sha256 instanceof String hash)) {
                throw new IllegalStateException("Protokollwurzel ungültig");
            }
            wurzeln.put(tabelle, new ProtokollHash(n.longValue(), hash));
        });
        return Map.copyOf(wurzeln);
    }

    private List<Blatt> festgehalteneBlaetter(String s, LocalDate datum, String tabelle) {
        String sql = "select zeile_id, sha256 from " + s
                + ".protokoll_blatt where manifest_datum = ? and tabelle = ? order by zeile_id";
        try (Connection v = verbindung(); PreparedStatement p = v.prepareStatement(sql)) {
            KurzeAbfrage.ohneJit(v);
            p.setObject(1, datum);
            p.setString(2, tabelle);
            List<Blatt> blaetter = new ArrayList<>();
            try (ResultSet r = p.executeQuery()) {
                while (r.next()) {
                    blaetter.add(new Blatt(r.getLong(1), r.getString(2)));
                }
            }
            return List.copyOf(blaetter);
        } catch (SQLException e) {
            throw new IllegalStateException("Festgehaltene Protokollblätter nicht gelesen", e);
        }
    }

    @Override
    public List<String> sicherungen(MandantCode mandant, Instant von, Instant bis) {
        String sql = "select distinct sha256 from public.sicherung_export where (mandant is null or mandant = ?) "
                + "and " + fenster("erstellt") + " order by sha256";
        try (Connection v = verbindung(); PreparedStatement p = v.prepareStatement(sql)) {
            p.setString(1, mandant.wert());
            fensterSetzen(p, 2, von, bis);
            List<String> liste = new ArrayList<>();
            try (ResultSet r = p.executeQuery()) {
                while (r.next()) {
                    liste.add(r.getString(1));
                }
            }
            return liste;
        } catch (SQLException e) {
            throw new IllegalStateException("Sicherungsexporte des Manifests nicht gelesen", e);
        }
    }

    private static Object wert(Spalte spalte, ResultSet r, int i) throws SQLException, JsonProcessingException {
        if (spalte.wertart() == Wertart.ZEIT) {
            return r.getObject(i, OffsetDateTime.class);
        }
        if (spalte.wertart() == Wertart.GANZZAHL) {
            long zahl = r.getLong(i);
            return r.wasNull() ? null : zahl;
        }
        String text = r.getString(i);
        if (text != null && spalte.wertart() == Wertart.JSON) {
            return JSON.readValue(text, Object.class);
        }
        return text;
    }

    @Override
    public void festhalten(NeuesManifest manifest) {
        String s = schema();
        ManifestInhalt inhalt = manifest.inhalt();
        try (Connection v = verbindung()) {
            Map<String, Object> protokolle = new LinkedHashMap<>();
            inhalt.protokolle().forEach((t, h) -> protokolle.put(t, Map.of("anzahl", h.anzahl(), "sha256", h.sha256())));
            try (PreparedStatement p = v.prepareStatement("insert into " + s + ".manifest (datum, von, bis, sha256, "
                    + "vorher_sha256, anzahl, protokolle, s3_schluessel, s3_version, sig_sha256, sig_s3_version, "
                    + "sperre_bis) values (?, ?, ?, ?, ?, ?, cast(? as jsonb), ?, ?, ?, ?, ?)")) {
                p.setObject(1, inhalt.datum());
                p.setObject(2, zeit(inhalt.von()), Types.TIMESTAMP_WITH_TIMEZONE);
                p.setObject(3, zeit(inhalt.bis()), Types.TIMESTAMP_WITH_TIMEZONE);
                p.setString(4, manifest.json().sha256());
                p.setString(5, inhalt.vorherSha256());
                p.setInt(6, inhalt.eintraege().size());
                p.setString(7, JSON.writeValueAsString(protokolle));
                p.setString(8, manifest.json().schluessel());
                p.setString(9, manifest.json().versionId());
                p.setString(10, manifest.sig().sha256());
                p.setString(11, manifest.sig().versionId());
                p.setObject(12, manifest.json().sperreBis().map(JdbcManifestDaten::zeit).orElse(null),
                        Types.TIMESTAMP_WITH_TIMEZONE);
                p.executeUpdate();
            }
            try (PreparedStatement p = v.prepareStatement("insert into " + s + ".manifest_zeitstempel (datum, dienst, "
                    + "gen_time, tsr_sha256, s3_schluessel, s3_version, pruefdaten) values (?, ?, ?, ?, ?, ?, "
                    + "cast(? as jsonb))")) {
                for (Zeitstempel z : manifest.zeitstempel()) {
                    List<Map<String, String>> pruefdaten = new ArrayList<>();
                    for (Pruefdatei d : z.pruefdaten()) {
                        Map<String, String> eintrag = new LinkedHashMap<>();
                        eintrag.put("art", d.art());
                        eintrag.put("sha256", d.sha256());
                        eintrag.put("s3_version", d.s3Version());
                        pruefdaten.add(eintrag);
                    }
                    p.setObject(1, inhalt.datum());
                    p.setString(2, z.dienst());
                    p.setObject(3, zeit(z.genTime()), Types.TIMESTAMP_WITH_TIMEZONE);
                    p.setString(4, z.tsr().sha256());
                    p.setString(5, z.tsr().schluessel());
                    p.setString(6, z.tsr().versionId());
                    p.setString(7, JSON.writeValueAsString(pruefdaten));
                    p.addBatch();
                }
                p.executeBatch();
            }
            try (PreparedStatement p = v.prepareStatement("insert into " + s + ".protokoll_blatt (tabelle, zeile_id, "
                    + "manifest_datum, sha256) values (?, ?, ?, ?)")) {
                int offen = 0;
                for (Map.Entry<String, List<Blatt>> tabelle : manifest.blaetter().entrySet()) {
                    for (Blatt b : tabelle.getValue()) {
                        p.setString(1, tabelle.getKey());
                        p.setLong(2, b.zeileId());
                        p.setObject(3, inhalt.datum());
                        p.setString(4, b.sha256());
                        p.addBatch();
                        if (++offen == 1000) {
                            p.executeBatch();
                            offen = 0;
                        }
                    }
                }
                if (offen > 0) {
                    p.executeBatch();
                }
            }
        } catch (SQLException | JsonProcessingException e) {
            throw new IllegalStateException("Manifest nicht festgehalten", e);
        }
    }

    @Override
    public Optional<Sperre> sperren() {
        String schluessel = "manifest:" + schema();
        Connection v = null;
        try {
            v = datenquelle.get().getConnection();
            boolean erhalten;
            try (PreparedStatement p = v.prepareStatement("select pg_try_advisory_lock(hashtextextended(?, 0))")) {
                p.setString(1, schluessel);
                try (ResultSet r = p.executeQuery()) {
                    r.next();
                    erhalten = r.getBoolean(1);
                }
            }
            if (!erhalten) {
                v.close();
                return Optional.empty();
            }
            Connection gehalten = v;
            return Optional.of(() -> freigeben(gehalten, schluessel));
        } catch (SQLException e) {
            schliessen(v);
            throw new IllegalStateException("Sperre der Manifest-Erzeugung nicht gesetzt", e);
        }
    }

    private static void freigeben(Connection v, String schluessel) {
        try (v; PreparedStatement p = v.prepareStatement("select pg_advisory_unlock(hashtextextended(?, 0))")) {
            p.setString(1, schluessel);
            p.execute();
        } catch (SQLException e) {
            // die Sperre endet spätestens mit der Verbindung
            throw new IllegalStateException("Sperre der Manifest-Erzeugung nicht freigegeben", e);
        }
    }

    private static void schliessen(Connection v) {
        if (v != null) {
            try {
                v.close();
            } catch (SQLException ignoriert) {
                // schon im Fehlerfall
            }
        }
    }

    private Connection verbindung() throws SQLException {
        if (!QuarkusTransaction.isActive()) {
            throw new IllegalStateException("Manifest-Daten nur in einer Transaktion");
        }
        Connection v = datenquelle.get().getConnection();
        try (PreparedStatement p = v.prepareStatement(ZEITGRENZE)) {
            p.execute();
        } catch (SQLException e) {
            v.close();
            throw e;
        }
        return v;
    }

    private String schema() {
        String schema = aufloesung.schema();
        if (!SCHEMA.matcher(schema).matches()) {
            throw new IllegalStateException("Manifest ohne Mandanten-Schema");
        }
        return schema;
    }

    private static String fenster(String spalte) {
        return "(cast(? as timestamptz) is null or " + spalte + " >= ?) and " + spalte + " < ?";
    }

    private static int fensterSetzen(PreparedStatement p, int start, Instant von, Instant bis) throws SQLException {
        p.setObject(start, zeit(von), Types.TIMESTAMP_WITH_TIMEZONE);
        p.setObject(start + 1, zeit(von), Types.TIMESTAMP_WITH_TIMEZONE);
        p.setObject(start + 2, zeit(bis), Types.TIMESTAMP_WITH_TIMEZONE);
        return start + 3;
    }

    private static OffsetDateTime zeit(Instant zeitpunkt) {
        return zeitpunkt == null ? null : zeitpunkt.atOffset(ZoneOffset.UTC);
    }
}
