package ch.urinet.archiv.protokoll.adapter.out.persistence;

import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.mandant.application.MandantVollexportRepository;
import ch.urinet.archiv.protokoll.application.ManifestDaten.Blatt;
import ch.urinet.archiv.protokoll.application.ManifestSpeichern;
import ch.urinet.archiv.protokoll.application.ProtokollZeilenSerialisierung;
import ch.urinet.archiv.protokoll.domain.ManifestFenster;
import ch.urinet.archiv.protokoll.domain.ProtokollHash;
import ch.urinet.archiv.verarbeitung.application.ManifestVergleich;
import ch.urinet.archiv.verarbeitung.application.PrueflaufRegister.Art;
import ch.urinet.archiv.verarbeitung.application.ProtokollBlattVergleich.Abweichung;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import jakarta.transaction.UserTransaction;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

/** Rechnet Protokollblätter über den echten JDBC-Pfad gegen die Test-DB nach (Req 10.3, 15.5). */
@QuarkusTest
@Tag("spec-01")
class JdbcManifestProtokollAbgleichTest {

    private record Ergebnisse(long geaenderteZeile, long eingefuegteZeile, List<Abweichung> geaendert,
                              List<Abweichung> geloescht, List<Abweichung> eingefuegt) {
    }

    private static final MandantCode MANDANT = new MandantCode("urinet");
    private static final String SCHEMA = MANDANT.schema();
    private static final LocalDate DATUM = LocalDate.of(2001, 1, 1);
    private static final Instant VON = Instant.parse("2001-01-01T00:00:00Z");
    private static final Instant BIS = Instant.parse("2001-01-02T00:00:00Z");
    private static final String SHA = "a".repeat(64);
    private static final List<String> TABELLEN = List.of(ProtokollHash.ZUGRIFF_PROTOKOLL,
            ProtokollHash.DOKUMENT_VERSION, ProtokollHash.WISSENSSEITE_VERSION, ProtokollHash.WISSENS_LOG);

    @Inject
    JdbcManifestDaten daten;

    @Inject
    MandantKontext kontext;

    @Inject
    UserTransaction transaktion;

    @Inject
    Instance<AgroalDataSource> datenbank;

    @Inject
    ObjectMapper json;

    @Inject
    MandantProvisionierung provisionierung;

    @Inject
    MandantVollexportRepository vollexport;

    private final ExecutorService worker = Executors.newSingleThreadExecutor();

    @BeforeEach
    void mandant() throws SQLException {
        try (Connection v = datenbank.get().getConnection();
             PreparedStatement p = v.prepareStatement("select 1 from public.mandant where code = ?")) {
            p.setString(1, MANDANT.wert());
            try (ResultSet r = p.executeQuery()) {
                if (!r.next()) {
                    provisionierung.anlegen(MANDANT.wert(), null, null);
                }
            }
        }
    }

    @AfterEach
    void beenden() {
        worker.shutdown();
    }

    @Test
    @Tag("req-10.3")
    @Tag("req-15.5")
    void jdbcPrueftUnveraendertGeaendertGeloeschtUndNachtraeglichEingefuegt() {
        Ergebnisse ergebnisse = zurueckgerollt(() -> {
            long zeile = protokollzeile("ANZEIGEN");
            Map<String, ProtokollHash> wurzeln = wurzelnImFenster();
            manifestFesthalten(wurzeln);

            ManifestVergleich.Fenster fenster = daten.naechstes(Optional.empty()).orElseThrow();
            assertThat(fenster.datum()).isEqualTo(DATUM);
            assertThat(daten.pruefen(fenster, manifestWurzeln(wurzeln))).isEmpty();

            triggernAusschalten();
            aendern(zeile);
            triggernEinschalten();
            List<Abweichung> geaendert = daten.pruefen(fenster, manifestWurzeln(wurzeln));

            triggernAusschalten();
            loeschen(zeile);
            triggernEinschalten();
            List<Abweichung> geloescht = daten.pruefen(fenster, manifestWurzeln(wurzeln));

            long eingefuegteZeile = protokollzeile("ERFASSEN");
            List<Abweichung> eingefuegteAbweichungen = daten.pruefen(fenster, manifestWurzeln(wurzeln));
            return new Ergebnisse(zeile, eingefuegteZeile, geaendert, geloescht, eingefuegteAbweichungen);
        });

        pruefeAbweichungMitBlattUndWurzel(ergebnisse.geaendert(), ergebnisse.geaenderteZeile(),
                "MANIFEST_PRUEFSUMME");
        pruefeAbweichungMitBlattUndWurzel(ergebnisse.geloescht(), ergebnisse.geaenderteZeile(),
                "MANIFEST_EINTRAG_FEHLT");
        pruefeAbweichungMitBlattUndWurzel(ergebnisse.eingefuegt(), ergebnisse.eingefuegteZeile(),
                "MANIFEST_EINTRAG_FEHLT");
    }

    @Test
    @Tag("req-15.5")
    void altesManifestOhneNeueTabellenwurzelnBleibtPruefbar() {
        List<Abweichung> abweichungen = zurueckgerollt(() -> {
            benutzerverzeichniszeile(VON.plusSeconds(60));
            Map<String, ProtokollHash> alteWurzeln = wurzelnImFenster(
                    List.of(ProtokollHash.ZUGRIFF_PROTOKOLL, ProtokollHash.DOKUMENT_VERSION));
            manifestFesthalten(alteWurzeln);
            ManifestVergleich.Fenster fenster = daten.naechstes(Optional.empty()).orElseThrow();
            return daten.pruefen(fenster, manifestWurzeln(alteWurzeln));
        });

        assertThat(abweichungen).isEmpty();
    }

    @Test
    @Tag("req-15.5")
    void altesManifestOhneWissenswurzelnPrueftNachtraeglicheZeilen() {
        List<Abweichung> abweichungen = zurueckgerollt(() -> {
            wissenslogzeile(VON.plusSeconds(60));
            wissensseiteVersionszeile(VON.plusSeconds(60));
            Map<String, ProtokollHash> alteWurzeln = wurzelnImFenster(
                    List.of(ProtokollHash.ZUGRIFF_PROTOKOLL, ProtokollHash.DOKUMENT_VERSION));
            manifestFesthalten(alteWurzeln);
            ManifestVergleich.Fenster fenster = daten.naechstes(Optional.empty()).orElseThrow();
            return daten.pruefen(fenster, manifestWurzeln(alteWurzeln));
        });

        assertThat(abweichungen).extracting(Abweichung::schluessel)
                .contains("protokoll/wissens_log", "protokoll/wissensseite_version");
    }

    @Test
    @Tag("req-15.5")
    void neueNurEinfuegenTabellenWerdenImManifestGeprueft() {
        List<Abweichung> abweichungen = zurueckgerollt(() -> {
            benutzerverzeichniszeile(VON.plusSeconds(60));
            UUID dokument = dokumentzeile();
            steuerNachlaufVorschlag(1, dokument, VON.plusSeconds(60));
            Map<String, ProtokollHash> wurzeln = wurzelnImFenster(
                    List.copyOf(ProtokollZeilenSerialisierung.tabellen()));
            manifestFesthalten(wurzeln);
            ManifestVergleich.Fenster fenster = daten.naechstes(Optional.empty()).orElseThrow();
            assertThat(daten.pruefen(fenster, manifestWurzeln(wurzeln))).isEmpty();

            benutzerverzeichniszeile(VON.plusSeconds(120));
            steuerNachlaufVorschlag(2, dokument, VON.plusSeconds(120));
            return daten.pruefen(fenster, manifestWurzeln(wurzeln));
        });

        assertThat(abweichungen).extracting(Abweichung::schluessel)
                .contains("protokoll/benutzer_verzeichnis", "protokoll/steuer_nachlauf_vorschlag");
    }

    @Test
    @Tag("req-15.5")
    void uebergangUeberstehtImageRollbackUndFenstergrenze() {
        zurueckgerollt(() -> {
            ManifestSpeichern speichern = new ManifestSpeichern(daten, null, null);
            List<String> alt = List.copyOf(ProtokollHash.BESTEHENDE_TABELLEN);
            Instant erstesBis = ManifestFenster.bis(DATUM);
            Instant zweitesBis = erstesBis.plusSeconds(86_400);
            Instant drittesBis = zweitesBis.plusSeconds(86_400);
            Instant viertesBis = drittesBis.plusSeconds(86_400);
            benutzerverzeichniszeile(VON.minusSeconds(60));
            benutzerverzeichniszeile(zweitesBis);
            Map<String, ProtokollHash> erstes = manifestAusSammlung(speichern, DATUM, null, erstesBis, alt);
            Map<String, ProtokollHash> zweites = manifestAusSammlung(speichern, DATUM.plusDays(1), erstesBis,
                    zweitesBis, List.copyOf(ProtokollZeilenSerialisierung.tabellen()));
            assertThat(zweites.get("benutzer_verzeichnis").anzahl()).isEqualTo(1);
            benutzerverzeichniszeile(zweitesBis.plusSeconds(60));
            Map<String, ProtokollHash> drittes = manifestAusSammlung(speichern, DATUM.plusDays(2), zweitesBis,
                    drittesBis, alt);
            Map<String, ProtokollHash> viertes = manifestAusSammlung(speichern, DATUM.plusDays(3), drittesBis,
                    viertesBis, List.copyOf(ProtokollZeilenSerialisierung.tabellen()));
            assertThat(viertes.get("benutzer_verzeichnis").anzahl()).isEqualTo(2);
            List<Map<String, ProtokollHash>> wurzeln = List.of(erstes, zweites, drittes, viertes);
            for (int i = 0; i < wurzeln.size(); i++) {
                var fenster = daten.fenster(DATUM.plusDays(i)).orElseThrow();
                assertThat(daten.pruefen(fenster, manifestWurzeln(wurzeln.get(i)))).isEmpty();
            }
            benutzerverzeichniszeile(zweitesBis.plusSeconds(120));
            assertThat(daten.pruefen(daten.fenster(DATUM.plusDays(3)).orElseThrow(),
                    manifestWurzeln(viertes))).extracting(Abweichung::schluessel)
                    .contains("protokoll/benutzer_verzeichnis");
            return null;
        });
    }

    @Test
    @Tag("req-15.5")
    void untereGrenzeWirdFuerJedeTabelleGetrenntBestimmt() {
        zurueckgerollt(() -> {
            ManifestSpeichern speichern = new ManifestSpeichern(daten, null, null);
            Instant erstesBis = ManifestFenster.bis(DATUM);
            Instant zweitesBis = ManifestFenster.bis(DATUM.plusDays(1));
            manifestAusSammlung(speichern, DATUM, null, erstesBis, List.of("benutzer_verzeichnis"));
            manifestAusSammlung(speichern, DATUM.plusDays(1), erstesBis, zweitesBis,
                    List.of("konfiguration_version"));
            assertThat(daten.manifestierteTabellenBis(DATUM.plusDays(2)))
                    .containsEntry("benutzer_verzeichnis", erstesBis)
                    .containsEntry("konfiguration_version", zweitesBis);
            return null;
        });
    }

    private Map<String, ProtokollHash> manifestAusSammlung(ManifestSpeichern speichern, LocalDate datum,
            Instant von, Instant bis, List<String> tabellen) {
        var sammlung = speichern.sammeln(MANDANT, new ManifestFenster(datum, von, bis));
        Map<String, ProtokollHash> wurzeln = new LinkedHashMap<>();
        Map<String, Map<String, Object>> jsonWurzeln = new LinkedHashMap<>();
        for (String tabelle : tabellen) {
            List<Blatt> blaetter = sammlung.blaetter().get(tabelle);
            byte[] verbunden = new byte[blaetter.size() * 32];
            for (int i = 0; i < blaetter.size(); i++) {
                System.arraycopy(HexFormat.of().parseHex(blaetter.get(i).sha256()), 0, verbunden, i * 32, 32);
            }
            ProtokollHash wurzel = ProtokollHash.aus(verbunden);
            wurzeln.put(tabelle, wurzel);
            jsonWurzeln.put(tabelle, Map.of("anzahl", wurzel.anzahl(), "sha256", wurzel.sha256()));
        }
        String protokolle;
        try {
            protokolle = json.writeValueAsString(jsonWurzeln);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
        ausfuehren("insert into " + SCHEMA + ".manifest (datum, von, bis, sha256, vorher_sha256, anzahl, "
                + "protokolle, s3_schluessel, s3_version, sig_sha256, sig_s3_version) "
                + "values (?, ?, ?, ?, ?, 0, cast(? as jsonb), ?, 'v1', ?, 's1')", p -> {
            p.setObject(1, datum);
            p.setObject(2, von == null ? null : von.atOffset(ZoneOffset.UTC), Types.TIMESTAMP_WITH_TIMEZONE);
            p.setObject(3, bis.atOffset(ZoneOffset.UTC), Types.TIMESTAMP_WITH_TIMEZONE);
            p.setString(4, SHA);
            p.setString(5, von == null ? null : SHA);
            p.setString(6, protokolle);
            p.setString(7, "manifest/" + datum + ".json");
            p.setString(8, SHA);
        });
        for (String tabelle : tabellen) {
            for (Blatt blatt : sammlung.blaetter().get(tabelle)) {
                ausfuehren("insert into " + SCHEMA
                        + ".protokoll_blatt (tabelle, zeile_id, manifest_datum, sha256) values (?, ?, ?, ?)", p -> {
                    p.setString(1, tabelle);
                    p.setLong(2, blatt.zeileId());
                    p.setObject(3, datum);
                    p.setString(4, blatt.sha256());
                });
            }
        }
        return Map.copyOf(wurzeln);
    }

    @Test
    @Tag("req-15.5")
    void alleNurEinfuegenTabellenMitZeilenWerdenImVollexportUndManifestVerwendet() {
        boolean vollständig = zurueckgerollt(() -> {
            UUID dokument = dokumentzeile();
            UUID beziehungDokument = dokumentzeile();
            neueProtokollzeilen(dokument, beziehungDokument, VON.plusSeconds(60));
            assertThat(vollexport.protokollzeilenManifestiertBis(BIS)).isFalse();
            Map<String, ProtokollHash> wurzeln = wurzelnImFenster(List.copyOf(ProtokollZeilenSerialisierung.tabellen()));
            assertThat(wurzeln).containsOnlyKeys(ProtokollZeilenSerialisierung.tabellen().toArray(String[]::new));
            ProtokollZeilenSerialisierung.altbestandTabellen()
                    .forEach(tabelle -> assertThat(wurzeln.get(tabelle).anzahl()).as(tabelle).isPositive());
            assertThat(wurzeln.get(ProtokollHash.WISSENSSEITE_VERSION).anzahl()).isPositive();
            manifestFesthalten(wurzeln);
            return vollexport.protokollzeilenManifestiertBis(BIS);
        });

        assertThat(vollständig).isTrue();
    }

    @Test
    @Tag("req-15.5")
    void manifestketteVergleichtFensterUndHashverweis() {
        List<List<Abweichung>> ergebnisse = zurueckgerollt(() -> {
            LocalDate erstesDatum = LocalDate.of(2040, 6, 1);
            Instant ersterBis = Instant.parse("2040-06-02T00:00:00Z");
            Instant zweiterBis = Instant.parse("2040-06-03T00:00:00Z");
            String ersterHash = "b".repeat(64);
            String zweiterHash = "c".repeat(64);
            manifestzeile(erstesDatum, Optional.empty(), ersterBis, ersterHash, null);
            manifestzeile(erstesDatum.plusDays(1), Optional.of(ersterBis), zweiterBis, zweiterHash, ersterHash);
            var geschlossen = daten.pruefeKette(daten.fenster(erstesDatum.plusDays(1)).orElseThrow());

            LocalDate lueckenDatum = LocalDate.of(2041, 6, 1);
            Instant lueckenBis = Instant.parse("2041-06-02T00:00:00Z");
            manifestzeile(lueckenDatum, Optional.empty(), lueckenBis, ersterHash, null);
            manifestzeile(lueckenDatum.plusDays(1), Optional.of(lueckenBis.plusSeconds(1)),
                    lueckenBis.plusSeconds(86_400),
                    zweiterHash, ersterHash);
            var luecke = daten.pruefeKette(daten.fenster(lueckenDatum.plusDays(1)).orElseThrow());
            return List.of(geschlossen, luecke);
        });

        assertThat(ergebnisse.getFirst()).isEmpty();
        assertThat(ergebnisse.get(1)).containsExactly(new Abweichung(Art.MANIFEST_PRUEFSUMME,
                "protokoll/manifest-kette"));
    }

    private static void pruefeAbweichungMitBlattUndWurzel(List<Abweichung> abweichungen, long zeileId,
                                                           String blattArt) {
        assertThat(abweichungen).extracting(Abweichung::art)
                .contains(Art.valueOf(blattArt), Art.MANIFEST_PRUEFSUMME);
        assertThat(abweichungen).extracting(Abweichung::schluessel)
                .contains("protokoll/zugriff_protokoll/" + zeileId)
                .contains("protokoll/zugriff_protokoll");
    }

    private Map<String, ProtokollHash> wurzelnImFenster() {
        return wurzelnImFenster(TABELLEN);
    }

    private Map<String, ProtokollHash> wurzelnImFenster(List<String> tabellen) {
        Map<String, ProtokollHash> ergebnis = new LinkedHashMap<>();
        for (String tabelle : tabellen) {
            List<Blatt> blaetter = daten.blaetter(tabelle, VON, BIS);
            byte[] verbunden = new byte[blaetter.size() * 32];
            for (int i = 0; i < blaetter.size(); i++) {
                byte[] hash = HexFormat.of().parseHex(blaetter.get(i).sha256());
                System.arraycopy(hash, 0, verbunden, i * 32, hash.length);
            }
            ergebnis.put(tabelle, ProtokollHash.aus(verbunden));
        }
        return Map.copyOf(ergebnis);
    }

    private void benutzerverzeichniszeile(Instant zeit) {
        try (Connection v = datenbank.get().getConnection();
             PreparedStatement p = v.prepareStatement("insert into " + SCHEMA
                     + ".benutzer_verzeichnis (zeit, benutzer, rolle, gueltig_von, anlass) "
                     + "values (?, 'historischer-manifest-test', 'INHABER', ?, 'AKTION')")) {
            p.setObject(1, OffsetDateTime.ofInstant(zeit, ZoneOffset.UTC), Types.TIMESTAMP_WITH_TIMEZONE);
            p.setObject(2, OffsetDateTime.ofInstant(zeit, ZoneOffset.UTC), Types.TIMESTAMP_WITH_TIMEZONE);
            p.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Synthetischer Verzeichniseintrag nicht angelegt", e);
        }
    }

    private void wissenslogzeile(Instant zeit) {
        try (Connection v = datenbank.get().getConnection();
             PreparedStatement p = v.prepareStatement("insert into " + SCHEMA
                     + ".wissens_log (zeit, aktion, akteur, seiten, angaben) "
                     + "values (?, 'CREATION', 'human:probe', array[]::uuid[], '{}'::jsonb)")) {
            p.setObject(1, OffsetDateTime.ofInstant(zeit, ZoneOffset.UTC), Types.TIMESTAMP_WITH_TIMEZONE);
            p.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Synthetischer Wissenslogeintrag nicht angelegt", e);
        }
    }

    private void wissensseiteVersionszeile(Instant zeit) {
        UUID seite = UUID.randomUUID();
        try (Connection v = datenbank.get().getConnection();
             PreparedStatement seiteEinsetzen = v.prepareStatement("insert into " + SCHEMA
                     + ".wissensseite (id, pfad, typ, titel, beschreibung, vertraulichkeit, inhalt, version, "
                     + "erzeugt_von, erzeugt_am, freigegeben_von, freigegeben_am) "
                     + "values (?, ?, 'Konzept', 'Synthetische Seite', '', 'NORMAL', 'Text', 1, "
                     + "'human:probe', ?, 'human:probe', ?)");
             PreparedStatement versionEinsetzen = v.prepareStatement("insert into " + SCHEMA
                     + ".wissensseite_version (seite_id, version, daten, inhalt, erzeugt_von, freigegeben_von, zeit) "
                     + "values (?, 1, '{}'::jsonb, 'Text', 'human:probe', 'human:probe', ?)")) {
            OffsetDateTime zeitpunkt = OffsetDateTime.ofInstant(zeit, ZoneOffset.UTC);
            seiteEinsetzen.setObject(1, seite);
            seiteEinsetzen.setString(2, "synthetisch/" + seite);
            seiteEinsetzen.setObject(3, zeitpunkt, Types.TIMESTAMP_WITH_TIMEZONE);
            seiteEinsetzen.setObject(4, zeitpunkt, Types.TIMESTAMP_WITH_TIMEZONE);
            seiteEinsetzen.executeUpdate();
            versionEinsetzen.setObject(1, seite);
            versionEinsetzen.setObject(2, zeitpunkt, Types.TIMESTAMP_WITH_TIMEZONE);
            versionEinsetzen.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Synthetische Wissensseitenversion nicht angelegt", e);
        }
    }

    private UUID dokumentzeile() {
        UUID id = UUID.randomUUID();
        ausfuehren("insert into " + SCHEMA
                + ".dokument (id, quelle, erstellt_von, status) values (?, 'UPLOAD', 'synthetisch', 'NEU')",
                p -> p.setObject(1, id));
        return id;
    }

    private void neueProtokollzeilen(UUID dokument, UUID beziehungDokument, Instant zeit) {
        Instant zweiteZeit = zeit.plusSeconds(1);
        OffsetDateTime zeitpunkt = OffsetDateTime.ofInstant(zeit, ZoneOffset.UTC);
        UUID seite = UUID.randomUUID();
        UUID markierung = UUID.randomUUID();
        UUID prueflauf = UUID.randomUUID();
        ausfuehren("insert into " + SCHEMA
                + ".benutzer_verzeichnis (zeit, benutzer, rolle, gueltig_von, anlass) "
                + "values (?, 'manifest-test', 'INHABER', ?, 'AKTION')", p -> {
            p.setObject(1, zeitpunkt, Types.TIMESTAMP_WITH_TIMEZONE);
            p.setObject(2, zeitpunkt, Types.TIMESTAMP_WITH_TIMEZONE);
        });
        ausfuehren("insert into " + SCHEMA
                + ".konfiguration_version (version, zeit, wer, quelle, inhalt, sha256) "
                + "values (90001, ?, 'synthetisch', 'MIGRATION', '{}'::jsonb, ?)", p -> {
            p.setObject(1, zeitpunkt, Types.TIMESTAMP_WITH_TIMEZONE);
            p.setString(2, "a".repeat(64));
        });
        ausfuehren("insert into " + SCHEMA
                + ".wissensseite (id, pfad, typ, titel, beschreibung, vertraulichkeit, inhalt, version, "
                + "erzeugt_von, erzeugt_am, freigegeben_von, freigegeben_am) "
                + "values (?, ?, 'Konzept', 'Synthetische Seite', '', 'NORMAL', 'Text', 1, "
                + "'human:probe', ?, 'human:probe', ?)", p -> {
            p.setObject(1, seite);
            p.setString(2, "synthetisch/" + seite);
            p.setObject(3, zeitpunkt, Types.TIMESTAMP_WITH_TIMEZONE);
            p.setObject(4, zeitpunkt, Types.TIMESTAMP_WITH_TIMEZONE);
        });
        ausfuehren("insert into " + SCHEMA
                + ".wissensseite_version (seite_id, version, daten, inhalt, erzeugt_von, freigegeben_von, zeit) "
                + "values (?, 1, '{}'::jsonb, 'Text', 'human:probe', 'human:probe', ?)", p -> {
            p.setObject(1, seite);
            p.setObject(2, zeitpunkt, Types.TIMESTAMP_WITH_TIMEZONE);
        });
        ausfuehren("insert into " + SCHEMA
                + ".wissensseite_version_dokument (seite_id, version, dokument_id) values (?, 1, ?)", p -> {
            p.setObject(1, seite);
            p.setObject(2, dokument);
        });
        ausfuehren("insert into " + SCHEMA
                + ".steuer_nachlauf_vorschlag (auftrag_id, dokument_id, vorschlaege, erstellt_am) "
                + "values (81001, ?, '[]'::jsonb, ?)", p -> {
            p.setObject(1, dokument);
            p.setObject(2, zeitpunkt, Types.TIMESTAMP_WITH_TIMEZONE);
        });
        ausfuehren("insert into " + SCHEMA + ".steuer_markierung (id, dokument_id, erstellt_von, erstellt_am) "
                + "values (?, ?, 'synthetisch', ?)", p -> {
            p.setObject(1, markierung);
            p.setObject(2, dokument);
            p.setObject(3, zeitpunkt, Types.TIMESTAMP_WITH_TIMEZONE);
        });
        ausfuehren("insert into " + SCHEMA + ".steuer_nachlauf_korrektur "
                + "(auftrag_id, dokument_id, position, markierung_id, manifest_zeitpunkt) values (81001, ?, 0, ?, ?)",
                p -> {
                    p.setObject(1, dokument);
                    p.setObject(2, markierung);
                    p.setObject(3, zeitpunkt, Types.TIMESTAMP_WITH_TIMEZONE);
                });
        ausfuehren("insert into " + SCHEMA
                + ".dokument_beziehung (id, von_id, zu_id, typ, erstellt_von, zeit) "
                + "values (?, ?, ?, 'FASSUNG', 'synthetisch', ?)", p -> {
            p.setObject(1, UUID.randomUUID());
            p.setObject(2, dokument);
            p.setObject(3, beziehungDokument);
            p.setObject(4, zeitpunkt, Types.TIMESTAMP_WITH_TIMEZONE);
        });
        ausfuehren("insert into " + SCHEMA
                + ".ki_probelauf_annahme (lauf_id, wer, zeit, felder) values (?, 'synthetisch', ?, '[]'::jsonb)",
                p -> {
                    p.setObject(1, UUID.randomUUID());
                    p.setObject(2, zeitpunkt, Types.TIMESTAMP_WITH_TIMEZONE);
                });
        ausfuehren("insert into " + SCHEMA + ".prueflauf (id, stufe, gestartet) values (?, 'A', ?)", p -> {
            p.setObject(1, prueflauf);
            p.setObject(2, zeitpunkt, Types.TIMESTAMP_WITH_TIMEZONE);
        });
        ausfuehren("insert into " + SCHEMA
                + ".prueflauf_abweichung (lauf_id, art, s3_schluessel, festgestellt) "
                + "values (?, 'PRUEFSUMME', 'synthetisch/test', ?)", p -> {
            p.setObject(1, prueflauf);
            p.setObject(2, OffsetDateTime.ofInstant(zweiteZeit, ZoneOffset.UTC), Types.TIMESTAMP_WITH_TIMEZONE);
        });
    }

    private void steuerNachlaufVorschlag(long auftragId, UUID dokument, Instant zeit) {
        try (Connection v = datenbank.get().getConnection();
             PreparedStatement p = v.prepareStatement("insert into " + SCHEMA
                     + ".steuer_nachlauf_vorschlag (auftrag_id, dokument_id, vorschlaege, erstellt_am) "
                     + "values (?, ?, '[]'::jsonb, ?)")) {
            p.setLong(1, auftragId);
            p.setObject(2, dokument);
            p.setObject(3, OffsetDateTime.ofInstant(zeit, ZoneOffset.UTC), Types.TIMESTAMP_WITH_TIMEZONE);
            p.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Synthetischer Nachlaufvorschlag nicht angelegt", e);
        }
    }

    private Map<String, ManifestVergleich.ProtokollWurzel> manifestWurzeln(Map<String, ProtokollHash> wurzeln) {
        Map<String, ManifestVergleich.ProtokollWurzel> ergebnis = new LinkedHashMap<>();
        wurzeln.forEach((tabelle, wurzel) ->
                ergebnis.put(tabelle, new ManifestVergleich.ProtokollWurzel(wurzel.anzahl(), wurzel.sha256())));
        return Map.copyOf(ergebnis);
    }

    private void manifestFesthalten(Map<String, ProtokollHash> wurzeln) {
        Map<String, Map<String, Object>> gespeicherteWurzeln = new LinkedHashMap<>();
        wurzeln.forEach((tabelle, wurzel) ->
                gespeicherteWurzeln.put(tabelle, Map.of("anzahl", wurzel.anzahl(), "sha256", wurzel.sha256())));
        String protokolle;
        try {
            protokolle = json.writeValueAsString(gespeicherteWurzeln);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Synthetische Manifestwurzeln nicht serialisiert", e);
        }
        ausfuehren("insert into " + SCHEMA + ".manifest (datum, von, bis, sha256, vorher_sha256, anzahl, "
                + "protokolle, s3_schluessel, s3_version, sig_sha256, sig_s3_version) "
                + "values (?, ?, ?, ?, ?, 0, cast(? as jsonb), ?, 'v1', ?, 's1')", p -> {
            p.setObject(1, DATUM);
            p.setObject(2, VON.atOffset(ZoneOffset.UTC), Types.TIMESTAMP_WITH_TIMEZONE);
            p.setObject(3, BIS.atOffset(ZoneOffset.UTC), Types.TIMESTAMP_WITH_TIMEZONE);
            p.setString(4, SHA);
            p.setString(5, SHA);
            p.setString(6, protokolle);
            p.setString(7, "manifest/" + DATUM + ".json");
            p.setString(8, SHA);
        });

        for (String tabelle : wurzeln.keySet()) {
            for (Blatt blatt : daten.blaetter(tabelle, VON, BIS)) {
                ausfuehren("insert into " + SCHEMA
                        + ".protokoll_blatt (tabelle, zeile_id, manifest_datum, sha256) values (?, ?, ?, ?)", p -> {
                    p.setString(1, tabelle);
                    p.setLong(2, blatt.zeileId());
                    p.setObject(3, DATUM);
                    p.setString(4, blatt.sha256());
                });
            }
        }
    }

    private void manifestzeile(LocalDate datum, Optional<Instant> von, Instant bis, String sha256,
                               String vorherSha256) {
        ausfuehren("insert into " + SCHEMA + ".manifest (datum, von, bis, sha256, vorher_sha256, anzahl, "
                + "protokolle, s3_schluessel, s3_version, sig_sha256, sig_s3_version) "
                + "values (?, ?, ?, ?, ?, 0, '{}'::jsonb, ?, 'v1', ?, 's1')", p -> {
            p.setObject(1, datum);
            p.setObject(2, von.map(t -> t.atOffset(ZoneOffset.UTC)).orElse(null), Types.TIMESTAMP_WITH_TIMEZONE);
            p.setObject(3, bis.atOffset(ZoneOffset.UTC), Types.TIMESTAMP_WITH_TIMEZONE);
            p.setString(4, sha256);
            p.setString(5, vorherSha256);
            p.setString(6, "manifest/" + datum + ".json");
            p.setString(7, sha256);
        });
    }

    private long protokollzeile(String aktion) {
        try (Connection v = datenbank.get().getConnection();
             PreparedStatement p = v.prepareStatement("insert into " + SCHEMA
                     + ".zugriff_protokoll (zeit, benutzer, rolle, aktion, details) "
                     + "values (?, 'synthetic-probe', 'INHABER', ?, '{}'::jsonb) returning id")) {
            p.setObject(1, OffsetDateTime.ofInstant(VON.plusSeconds(60), ZoneOffset.UTC), Types.TIMESTAMP_WITH_TIMEZONE);
            p.setString(2, aktion);
            try (ResultSet r = p.executeQuery()) {
                if (!r.next()) {
                    throw new IllegalStateException("Synthetische Protokollzeile fehlt");
                }
                return r.getLong(1);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Synthetische Protokollzeile nicht angelegt", e);
        }
    }

    private void aendern(long id) {
        ausfuehren("update " + SCHEMA + ".zugriff_protokoll set aktion = 'AENDERN' where id = ?", p -> p.setLong(1, id));
    }

    private void loeschen(long id) {
        ausfuehren("delete from " + SCHEMA + ".zugriff_protokoll where id = ?", p -> p.setLong(1, id));
    }

    private void triggernAusschalten() {
        ddl("alter table " + SCHEMA + ".zugriff_protokoll disable trigger zugriff_protokoll_nur_einfuegen");
    }

    private void triggernEinschalten() {
        ddl("alter table " + SCHEMA + ".zugriff_protokoll enable trigger zugriff_protokoll_nur_einfuegen");
    }

    private void ddl(String sql) {
        try (Connection v = datenbank.get().getConnection(); PreparedStatement p = v.prepareStatement(sql)) {
            p.execute();
        } catch (SQLException e) {
            throw new IllegalStateException("Testfixture nicht angepasst", e);
        }
    }

    private interface Parameter {
        void setzen(PreparedStatement p) throws SQLException;
    }

    private void ausfuehren(String sql, Parameter parameter) {
        try (Connection v = datenbank.get().getConnection(); PreparedStatement p = v.prepareStatement(sql)) {
            parameter.setzen(p);
            p.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Testfixture nicht angelegt", e);
        }
    }

    private <T> T zurueckgerollt(Supplier<T> arbeit) {
        try {
            return CompletableFuture.supplyAsync(() -> kontext.mit(MANDANT, () -> {
                try {
                    transaktion.begin();
                    try {
                        return arbeit.get();
                    } finally {
                        transaktion.rollback();
                    }
                } catch (RuntimeException e) {
                    throw e;
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }), worker).get(1, TimeUnit.MINUTES);
        } catch (ExecutionException e) {
            throw e.getCause() instanceof RuntimeException laufzeit ? laufzeit : new IllegalStateException(e.getCause());
        } catch (InterruptedException | TimeoutException e) {
            throw new IllegalStateException(e);
        }
    }
}
