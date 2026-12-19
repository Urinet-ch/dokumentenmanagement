package ch.urinet.archiv.protokoll;

import ch.urinet.archiv.ablage.TestAblage;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.MandantProvisionierungTestadapter;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.adapter.in.kommando.ManifestKommando;
import ch.urinet.archiv.protokoll.adapter.in.kommando.ManifestWiederherstellenKommando;
import ch.urinet.archiv.protokoll.application.ManifestErzeugen;
import ch.urinet.archiv.verarbeitung.AuftragTestHilfe;
import ch.urinet.archiv.verarbeitung.application.PrueflaufStarten;
import ch.urinet.archiv.verarbeitung.application.Ueberwachung;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.common.QuarkusTestResource;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Restore-Zustand mit PostgreSQL und MinIO aus Quarkus Dev Services (Testcontainers), nur synthetische Protokollzeilen.
 */
@QuarkusTest
@Tag("start-2")
@QuarkusTestResource(TsaTestRessource.class)
@TestProfile(ManifestWiederherstellungTest.MitAlarmempfaenger.class)
class ManifestWiederherstellungTest {

    public static class MitAlarmempfaenger implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("archiv.benachrichtigung.empfaenger.mf-restore-a", "inhaber@example.invalid",
                    "archiv.benachrichtigung.empfaenger.mf-restore-b", "inhaber@example.invalid");
        }
    }

    @Inject
    AgroalDataSource datenbank;

    @Inject
    MandantProvisionierung provisionierung;

    @Inject
    AuftragTestHilfe auftraege;

    @Inject
    ManifestKommando manifestKommando;

    @Inject
    ManifestWiederherstellenKommando manifestWiederherstellenKommando;

    @Inject
    PrueflaufStarten prueflaufStarten;

    @Inject
    Ueberwachung ueberwachung;

    private final Map<MandantCode, MandantStand> mandanten = new LinkedHashMap<>();

    @AfterEach
    void aufraeumen() throws Exception {
        for (var eintrag : mandanten.entrySet()) {
            MandantCode mandant = eintrag.getKey();
            try (Connection verbindung = datenbank.getConnection()) {
                verbindung.setAutoCommit(false);
                try (Statement sql = verbindung.createStatement()) {
                    for (String tabelle : List.of("protokoll_blatt", "manifest_zeitstempel", "manifest",
                            "zugriff_protokoll")) {
                        sql.execute("alter table " + mandant.schema() + "." + tabelle + " disable trigger user");
                    }
                    for (String tabelle : List.of("protokoll_blatt", "manifest_zeitstempel", "manifest",
                            "zugriff_protokoll")) {
                        sql.execute("delete from " + mandant.schema() + "." + tabelle);
                    }
                    sql.execute("delete from " + mandant.schema() + ".alarm");
                    for (String tabelle : List.of("protokoll_blatt", "manifest_zeitstempel", "manifest",
                            "zugriff_protokoll")) {
                        sql.execute("alter table " + mandant.schema() + "." + tabelle + " enable trigger user");
                    }
                }
                try (PreparedStatement p = verbindung.prepareStatement(
                        "update public.mandant set erstellt = ?, aktiv = ? where code = ?")) {
                    p.setTimestamp(1, eintrag.getValue().erstellt());
                    p.setBoolean(2, eintrag.getValue().aktiv());
                    p.setString(3, mandant.wert());
                    p.executeUpdate();
                }
                verbindung.commit();
            }
        }
        mandanten.clear();
    }

    @Test
    void restoreAufStandNLaesstDieKetteAnVorhandenemManifestNPlusEinsStehen() throws Exception {
        LocalDate tagN = LocalDate.now(ZoneId.of("Europe/Zurich")).minusDays(5);
        LocalDate tagNPlusEins = tagN.plusDays(1);
        MandantCode wiederhergestellt = mandant("mf-restore-a", tagN);
        MandantCode unveraendert = mandant("mf-restore-b", tagN);

        manifestieren(wiederhergestellt, tagN);
        manifestieren(unveraendert, tagN);
        protokollzeile(wiederhergestellt, tagNPlusEins);
        protokollzeile(unveraendert, tagNPlusEins);
        manifestieren(wiederhergestellt, tagNPlusEins);
        manifestieren(unveraendert, tagNPlusEins);
        List<String> objekteVorher = TestAblage.versionen(wiederhergestellt.wert(), "manifest/");
        List<String> andererMandantVorher = TestAblage.versionen(unveraendert.wert(), "manifest/");

        dumpStandWiederherstellen(wiederhergestellt, tagN);

        assertThat(manifestdaten(wiederhergestellt)).containsExactly(tagN);
        assertThat(manifestdaten(unveraendert)).containsExactly(tagN, tagNPlusEins);
        assertThat(TestAblage.versionen(wiederhergestellt.wert(), "manifest/")).containsExactlyInAnyOrderElementsOf(
                objekteVorher);

        Pruefung datenbankPruefung = manifestPruefen(wiederhergestellt, tagN, tagNPlusEins, false);
        assertThat(datenbankPruefung.exitCode()).as(datenbankPruefung.stdout() + datenbankPruefung.stderr()).isZero();
        assertThat(datenbankPruefung.stdout()).contains("Ergebnis: gültig")
                .contains("Manifest ist in der Datenbank nicht festgehalten");
        assertThat(datenbankPruefung.stderr()).isEmpty();

        Pruefung ablagePruefung = manifestPruefen(wiederhergestellt, tagN, tagNPlusEins, true);
        assertThat(ablagePruefung.exitCode()).as(ablagePruefung.stdout() + ablagePruefung.stderr()).isZero();
        assertThat(ablagePruefung.stdout()).contains("Ergebnis: gültig")
                .contains("festgehaltene Zeitstempel ohne Datenbank nicht bestimmbar (kein Folgemanifest)");
        assertThat(ablagePruefung.stderr()).isEmpty();

        long fehlgeschlagenerAuftrag = manifestAuftrag(wiederhergestellt, tagNPlusEins);
        assertThat(auftraege.zeile(fehlgeschlagenerAuftrag).status()).isEqualTo("FEHLER");
        assertThat(protokollzeilen(wiederhergestellt, tagNPlusEins)).isZero();
        assertThat(TestAblage.versionen(wiederhergestellt.wert(), "manifest/")).containsExactlyInAnyOrderElementsOf(
                objekteVorher);

        UUID laufId = MandantProvisionierungTestadapter.aufFrischemThread(
                () -> prueflaufStarten.starten(wiederhergestellt, Optional.empty()).orElseThrow());
        auftraege.abarbeiten();
        assertThat(prueflaufPhase(wiederhergestellt, laufId)).isEqualTo("ABGESCHLOSSEN");
        assertThat(prueflaufAbweichungen(wiederhergestellt, laufId)).contains("MANIFEST_EINTRAG_FEHLT");

        assertThat(MandantProvisionierungTestadapter.aufFrischemThread(ueberwachung::pruefen)).isPositive();
        assertThat(alarmOffen(wiederhergestellt, tagNPlusEins)).isTrue();

        List<String> objekteVorTrockenlauf = TestAblage.versionen(wiederhergestellt.wert(), "manifest/");
        Pruefung trockenlauf = manifestWiederherstellen(wiederhergestellt, tagNPlusEins, false);
        assertThat(trockenlauf.exitCode()).as(trockenlauf.stdout() + trockenlauf.stderr()).isZero();
        assertThat(trockenlauf.stdout()).contains("Trockenlauf gültig").contains("keine Änderung");
        assertThat(manifestdaten(wiederhergestellt)).containsExactly(tagN);
        assertThat(TestAblage.versionen(wiederhergestellt.wert(), "manifest/"))
                .containsExactlyInAnyOrderElementsOf(objekteVorTrockenlauf);
        assertThat(wiederherstellungsprotokoll(wiederhergestellt))
                .isEmpty();

        Pruefung uebernahme = manifestWiederherstellen(wiederhergestellt, tagNPlusEins, true);
        assertThat(uebernahme.exitCode()).as(uebernahme.stdout() + uebernahme.stderr()).isZero();
        assertThat(uebernahme.stdout()).contains("Wiederherstellung auf Stand " + tagN);
        assertThat(manifestdaten(wiederhergestellt)).containsExactly(tagN, tagNPlusEins);
        assertThat(TestAblage.versionen(wiederhergestellt.wert(), "manifest/"))
                .containsExactlyInAnyOrderElementsOf(objekteVorTrockenlauf);
        assertThat(wiederherstellungsprotokoll(wiederhergestellt))
                .containsExactly("Wiederherstellung auf Stand " + tagN + "; Manifeste bis " + tagNPlusEins
                        + " aus der Ablage übernommen");
        Pruefung nachUebernahme = manifestPruefen(wiederhergestellt, tagN, tagNPlusEins, false);
        assertThat(nachUebernahme.exitCode()).as(nachUebernahme.stdout() + nachUebernahme.stderr()).isZero();
        assertThat(nachUebernahme.stdout()).contains("Ergebnis: gültig")
                .doesNotContain("Manifest ist in der Datenbank nicht festgehalten");

        protokollzeile(wiederhergestellt, tagNPlusEins.plusDays(1));
        manifestieren(wiederhergestellt, tagNPlusEins.plusDays(1));
        assertThat(manifestdaten(wiederhergestellt)).containsExactly(tagN, tagNPlusEins, tagNPlusEins.plusDays(1));
        assertThat(prueflaufAbweichungen(wiederhergestellt, laufId)).contains("MANIFEST_EINTRAG_FEHLT");
        assertThat(alarmOffen(wiederhergestellt, tagNPlusEins)).isTrue();

        assertThat(manifestdaten(unveraendert)).containsExactly(tagN, tagNPlusEins);
        assertThat(TestAblage.versionen(unveraendert.wert(), "manifest/"))
                .containsExactlyInAnyOrderElementsOf(andererMandantVorher);
    }

    private MandantCode mandant(String code, LocalDate tagN) throws Exception {
        MandantCode mandant = new MandantCode(code);
        Timestamp erstellt;
        boolean aktiv;
        try (Connection verbindung = datenbank.getConnection(); PreparedStatement p = verbindung.prepareStatement(
                "select erstellt, aktiv from public.mandant where code = ?")) {
            p.setString(1, mandant.wert());
            try (ResultSet r = p.executeQuery()) {
                if (!r.next()) {
                    provisionierung.anlegen(mandant.wert(), "synthetischer Testmandant", null);
                    try (PreparedStatement neu = verbindung.prepareStatement(
                            "select erstellt, aktiv from public.mandant where code = ?")) {
                        neu.setString(1, mandant.wert());
                        try (ResultSet zeile = neu.executeQuery()) {
                            assertThat(zeile.next()).isTrue();
                            erstellt = zeile.getTimestamp(1);
                            aktiv = zeile.getBoolean(2);
                        }
                    }
                } else {
                    erstellt = r.getTimestamp(1);
                    aktiv = r.getBoolean(2);
                }
            }
        }
        mandanten.put(mandant, new MandantStand(erstellt, aktiv));
        try (Connection verbindung = datenbank.getConnection(); PreparedStatement p = verbindung.prepareStatement(
                "update public.mandant set erstellt = ?, aktiv = true where code = ?")) {
            p.setTimestamp(1, Timestamp.from(tagN.atTime(8, 0).atZone(ZoneId.of("Europe/Zurich")).toInstant()));
            p.setString(2, mandant.wert());
            assertThat(p.executeUpdate()).isEqualTo(1);
        }
        return mandant;
    }

    private void manifestieren(MandantCode mandant, LocalDate bis) throws Exception {
        long id = auftraege.rohEinreihen(mandant.wert(), ManifestErzeugen.TYP,
                "{\"" + ManifestErzeugen.BIS_TAG + "\": " + bis.toEpochDay() + "}");
        auftraege.abarbeiten();
        assertThat(auftraege.zeile(id).status()).isEqualTo("FERTIG");
    }

    private long manifestAuftrag(MandantCode mandant, LocalDate bis) throws Exception {
        long id = auftraege.rohEinreihen(mandant.wert(), ManifestErzeugen.TYP,
                "{\"" + ManifestErzeugen.BIS_TAG + "\": " + bis.toEpochDay() + "}");
        for (int versuch = 0; versuch < 5; versuch++) {
            auftraege.abarbeiten();
            AuftragTestHilfe.Zeile zeile = auftraege.zeile(id);
            if (!zeile.status().equals("OFFEN")) {
                return id;
            }
            auftraege.aendern(id, "nicht_vor = now()");
        }
        return id;
    }

    private void protokollzeile(MandantCode mandant, LocalDate datum) throws Exception {
        try (Connection verbindung = datenbank.getConnection(); PreparedStatement p = verbindung.prepareStatement(
                "insert into " + mandant.schema()
                        + ".zugriff_protokoll (zeit, benutzer, rolle, aktion) values (?, 'synthetisch', 'INHABER', "
                        + "'ANZEIGEN')")) {
            p.setTimestamp(1, Timestamp.from(datum.atTime(12, 0).atZone(ZoneId.of("Europe/Zurich")).toInstant()));
            assertThat(p.executeUpdate()).isEqualTo(1);
        }
    }

    private void dumpStandWiederherstellen(MandantCode mandant, LocalDate stand) throws Exception {
        String schema = mandant.schema();
        try (Connection verbindung = datenbank.getConnection()) {
            verbindung.setAutoCommit(false);
            try (Statement sql = verbindung.createStatement()) {
                for (String tabelle : List.of("protokoll_blatt", "manifest_zeitstempel", "manifest",
                        "zugriff_protokoll")) {
                    sql.execute("alter table " + schema + "." + tabelle + " disable trigger user");
                }
                try (PreparedStatement p = verbindung.prepareStatement(
                        "delete from " + schema + ".protokoll_blatt where manifest_datum > ?")) {
                    p.setObject(1, stand);
                    p.executeUpdate();
                }
                try (PreparedStatement p = verbindung.prepareStatement(
                        "delete from " + schema + ".manifest_zeitstempel where datum > ?")) {
                    p.setObject(1, stand);
                    p.executeUpdate();
                }
                try (PreparedStatement p = verbindung.prepareStatement(
                        "delete from " + schema + ".manifest where datum > ?")) {
                    p.setObject(1, stand);
                    p.executeUpdate();
                }
                try (PreparedStatement p = verbindung.prepareStatement(
                        "delete from " + schema + ".zugriff_protokoll where zeit >= ?")) {
                    p.setTimestamp(1, Timestamp.from(stand.plusDays(1).atStartOfDay(ZoneId.of("Europe/Zurich"))
                            .toInstant()));
                    p.executeUpdate();
                }
                for (String tabelle : List.of("protokoll_blatt", "manifest_zeitstempel", "manifest",
                        "zugriff_protokoll")) {
                    sql.execute("alter table " + schema + "." + tabelle + " enable trigger user");
                }
                verbindung.commit();
            } catch (Exception e) {
                verbindung.rollback();
                throw e;
            } finally {
                verbindung.setAutoCommit(true);
            }
        }
    }

    private List<LocalDate> manifestdaten(MandantCode mandant) throws Exception {
        try (Connection verbindung = datenbank.getConnection(); PreparedStatement p = verbindung.prepareStatement(
                "select datum from " + mandant.schema() + ".manifest order by datum"); ResultSet ergebnis = p.executeQuery()) {
            List<LocalDate> daten = new ArrayList<>();
            while (ergebnis.next()) {
                daten.add(ergebnis.getObject(1, LocalDate.class));
            }
            return daten;
        }
    }

    private int protokollzeilen(MandantCode mandant, LocalDate datum) throws Exception {
        try (Connection verbindung = datenbank.getConnection(); PreparedStatement p = verbindung.prepareStatement(
                "select count(*) from " + mandant.schema() + ".zugriff_protokoll where zeit >= ? and zeit < ?")) {
            p.setTimestamp(1, Timestamp.from(datum.atStartOfDay(ZoneId.of("Europe/Zurich")).toInstant()));
            p.setTimestamp(2, Timestamp.from(datum.plusDays(1).atStartOfDay(ZoneId.of("Europe/Zurich")).toInstant()));
            try (ResultSet ergebnis = p.executeQuery()) {
                ergebnis.next();
                return ergebnis.getInt(1);
            }
        }
    }

    private String prueflaufPhase(MandantCode mandant, UUID id) throws Exception {
        try (Connection verbindung = datenbank.getConnection(); PreparedStatement p = verbindung.prepareStatement(
                "select phase from " + mandant.schema() + ".prueflauf where id = ?")) {
            p.setObject(1, id);
            try (ResultSet ergebnis = p.executeQuery()) {
                assertThat(ergebnis.next()).isTrue();
                return ergebnis.getString(1);
            }
        }
    }

    private List<String> prueflaufAbweichungen(MandantCode mandant, UUID id) throws Exception {
        try (Connection verbindung = datenbank.getConnection(); PreparedStatement p = verbindung.prepareStatement(
                "select art from " + mandant.schema() + ".prueflauf_abweichung where lauf_id = ?")) {
            p.setObject(1, id);
            try (ResultSet ergebnis = p.executeQuery()) {
                List<String> abweichungen = new ArrayList<>();
                while (ergebnis.next()) {
                    abweichungen.add(ergebnis.getString(1));
                }
                return abweichungen;
            }
        }
    }

    private Pruefung manifestPruefen(MandantCode mandant, LocalDate von, LocalDate bis, boolean ohneDatenbank)
            throws Exception {
        ByteArrayOutputStream ausgabe = new ByteArrayOutputStream();
        ByteArrayOutputStream fehler = new ByteArrayOutputStream();
        List<String> argumente = new ArrayList<>(List.of("pruefen", von.toString(), bis.toString(), "--mandant",
                mandant.wert()));
        if (ohneDatenbank) {
            argumente.add(ManifestKommando.OHNE_DATENBANK);
        }
        ExecutorService thread = Executors.newSingleThreadExecutor();
        int exitCode;
        try {
            exitCode = thread.submit(() -> manifestKommando.ausfuehren(argumente,
                    new PrintStream(ausgabe, true, StandardCharsets.UTF_8),
                    new PrintStream(fehler, true, StandardCharsets.UTF_8))).get(120, TimeUnit.SECONDS);
        } finally {
            thread.shutdownNow();
        }
        return new Pruefung(exitCode, ausgabe.toString(StandardCharsets.UTF_8), fehler.toString(StandardCharsets.UTF_8));
    }

    private Pruefung manifestWiederherstellen(MandantCode mandant, LocalDate datum, boolean uebernehmen)
            throws Exception {
        ByteArrayOutputStream ausgabe = new ByteArrayOutputStream();
        ByteArrayOutputStream fehler = new ByteArrayOutputStream();
        List<String> argumente = List.of("wiederherstellen", datum.toString(), "--mandant", mandant.wert(),
                uebernehmen ? "--uebernehmen" : "--trockenlauf");
        ExecutorService thread = Executors.newSingleThreadExecutor();
        int exitCode;
        try {
            exitCode = thread.submit(() -> manifestWiederherstellenKommando.ausfuehren(argumente,
                    new PrintStream(ausgabe, true, StandardCharsets.UTF_8),
                    new PrintStream(fehler, true, StandardCharsets.UTF_8))).get(120, TimeUnit.SECONDS);
        } finally {
            thread.shutdownNow();
        }
        return new Pruefung(exitCode, ausgabe.toString(StandardCharsets.UTF_8), fehler.toString(StandardCharsets.UTF_8));
    }

    private List<String> wiederherstellungsprotokoll(MandantCode mandant) throws Exception {
        try (Connection verbindung = datenbank.getConnection(); PreparedStatement p = verbindung.prepareStatement(
                "select details->>'grund' from " + mandant.schema()
                        + ".zugriff_protokoll where aktion = 'WIEDERHERSTELLUNG' order by id");
                ResultSet ergebnis = p.executeQuery()) {
            List<String> gruende = new ArrayList<>();
            while (ergebnis.next()) {
                gruende.add(ergebnis.getString(1));
            }
            return gruende;
        }
    }

    private boolean alarmOffen(MandantCode mandant, LocalDate datum) throws Exception {
        try (Connection verbindung = datenbank.getConnection(); PreparedStatement p = verbindung.prepareStatement(
                "select gemeldet is not null and erledigt is null from " + mandant.schema()
                        + ".alarm where schluessel = ?")) {
            p.setString(1, "manifest:" + datum + ":FEHLT");
            try (ResultSet ergebnis = p.executeQuery()) {
                return ergebnis.next() && ergebnis.getBoolean(1);
            }
        }
    }

    private record Pruefung(int exitCode, String stdout, String stderr) {
    }

    private record MandantStand(Timestamp erstellt, boolean aktiv) {
    }
}
