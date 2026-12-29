package ch.urinet.archiv.protokoll;

import ch.urinet.archiv.ablage.TestAblage;
import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.ablage.domain.AbgelegteDatei;
import ch.urinet.archiv.ablage.domain.ManifestDatei;
import ch.urinet.archiv.ablage.domain.ManifestTeil;
import ch.urinet.archiv.mandant.MandantProvisionierungTestadapter;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.application.MandantRegister;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.adapter.in.kommando.ManifestKommando;
import ch.urinet.archiv.protokoll.adapter.in.kommando.ManifestWiederherstellenKommando;
import ch.urinet.archiv.protokoll.application.JsonLeser;
import ch.urinet.archiv.protokoll.application.ManifestDaten;
import ch.urinet.archiv.protokoll.application.ManifestErzeugen;
import ch.urinet.archiv.protokoll.application.ManifestPruefen;
import ch.urinet.archiv.protokoll.application.ManifestSchluessel;
import ch.urinet.archiv.protokoll.application.ManifestSpeichern;
import ch.urinet.archiv.protokoll.application.ManifestWiederherstellen;
import ch.urinet.archiv.protokoll.application.ProtokollAbfrage;
import ch.urinet.archiv.protokoll.application.ZeitstempelPort;
import ch.urinet.archiv.protokoll.domain.ManifestEintrag;
import ch.urinet.archiv.protokoll.domain.ManifestFenster;
import ch.urinet.archiv.protokoll.domain.ManifestInhalt;
import ch.urinet.archiv.protokoll.domain.Jcs;
import ch.urinet.archiv.protokoll.domain.ManifestSignatur;
import ch.urinet.archiv.protokoll.domain.ProtokollHash;
import ch.urinet.archiv.protokoll.domain.Pruefdaten;
import ch.urinet.archiv.protokoll.domain.Sha256;
import ch.urinet.archiv.protokoll.domain.Stempel;
import ch.urinet.archiv.verarbeitung.AuftragTestHilfe;
import ch.urinet.archiv.verarbeitung.application.PrueflaufStarten;
import ch.urinet.archiv.verarbeitung.application.Ueberwachung;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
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

    private static final LocalDate TEST_STAND_BASIS = LocalDate.now(ZoneId.of("Europe/Zurich"))
            .minusDays(100L + Math.floorMod(UUID.randomUUID().hashCode(), 300));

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

    @Inject
    AblagePort ablage;

    @Inject
    ManifestSchluessel schluessel;

    @Inject
    ManifestSpeichern speichern;

    @Inject
    ManifestDaten manifestDaten;

    @Inject
    MandantRegister register;

    @Inject
    JsonLeser leser;

    @Inject
    ProtokollAbfrage protokoll;

    @Inject
    MandantKontext kontext;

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
        UUID dokument = archiviertesDokument(wiederhergestellt, tagNPlusEins);
        manifestieren(wiederhergestellt, tagNPlusEins);
        manifestieren(unveraendert, tagNPlusEins);
        TsaTestRessource.alleDiensteStoeren();
        try {
            assertThat(auftraege.zeile(manifestAuftrag(wiederhergestellt, tagNPlusEins.plusDays(1))).status())
                    .isEqualTo("FEHLER");
        } finally {
            TsaTestRessource.alleDiensteWiederherstellen();
        }
        assertThat(TestAblage.versionen(wiederhergestellt.wert(), "manifest/" + tagNPlusEins.plusDays(1) + "."))
                .hasSize(2).anyMatch(key -> key.contains(".json@")).anyMatch(key -> key.contains(".sig@"));
        List<String> objekteVorher = TestAblage.versionen(wiederhergestellt.wert(), "manifest/");
        List<String> andererMandantVorher = TestAblage.versionen(unveraendert.wert(), "manifest/");

        dumpStandWiederherstellen(wiederhergestellt, tagN, false);
        Pruefung ohneVerlustTrocken = manifestWiederherstellen(wiederhergestellt, tagNPlusEins,
                tagNPlusEins, tagN, false);
        assertThat(ohneVerlustTrocken.exitCode()).as(ohneVerlustTrocken.stderr()).isZero();
        assertThat(ohneVerlustTrocken.stdout()).contains("Kein Datenverlust", "normalen Manifestlauf",
                tagNPlusEins + ": fehlende Dateieinträge 0", "zugriff_protokoll Soll 1 Ist 1")
                .doesNotContain("Datenverlust seit");
        Pruefung ohneVerlust = manifestWiederherstellen(wiederhergestellt, tagNPlusEins,
                tagNPlusEins, tagN, true);
        assertThat(ohneVerlust.exitCode()).isEqualTo(1);
        assertThat(ohneVerlust.stderr()).contains("Kein Datenverlust", "normalen Manifestlauf");
        assertThat(manifestdaten(wiederhergestellt)).containsExactly(tagN);
        assertThat(wiederherstellungsprotokoll(wiederhergestellt)).isEmpty();
        dumpStandWiederherstellen(wiederhergestellt, tagN, true);
        Pruefung ablagePruefung = manifestPruefen(wiederhergestellt, tagN, tagNPlusEins, true);
        assertThat(ablagePruefung.exitCode()).as(ablagePruefung.stdout() + ablagePruefung.stderr()).isZero();
        assertThat(ablagePruefung.stdout()).contains("Ergebnis: gültig");
        assertThat(ablagePruefung.stderr()).isEmpty();
        dokumentEntfernen(wiederhergestellt, dokument);

        assertThat(manifestdaten(wiederhergestellt)).containsExactly(tagN);
        assertThat(manifestdaten(unveraendert)).containsExactly(tagN, tagNPlusEins);
        assertThat(TestAblage.versionen(wiederhergestellt.wert(), "manifest/")).containsExactlyInAnyOrderElementsOf(
                objekteVorher);

        Pruefung datenbankPruefung = manifestPruefen(wiederhergestellt, tagN, tagNPlusEins, false);
        assertThat(datenbankPruefung.exitCode()).as(datenbankPruefung.stdout() + datenbankPruefung.stderr()).isEqualTo(1);
        assertThat(datenbankPruefung.stdout()).contains("Ergebnis: Fehler gefunden")
                .contains("Manifest ist in der Datenbank nicht festgehalten");
        assertThat(datenbankPruefung.stderr()).isEmpty();

        long fehlgeschlagenerAuftrag = manifestAuftrag(wiederhergestellt, tagNPlusEins.plusDays(1));
        assertThat(auftraege.zeile(fehlgeschlagenerAuftrag).status()).isEqualTo("FEHLER");
        assertThat(auftraege.zeile(fehlgeschlagenerAuftrag).fehler()).contains("fehler-id=");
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

        assertThat(wiederherstellenKommando(List.of("wiederherstellen", "kein-datum", "--mandant",
                wiederhergestellt.wert(), "--stand", tagN.toString(), "--wer", "Probe", "--trockenlauf")).exitCode())
                .isEqualTo(2);
        assertThat(wiederherstellenKommando(List.of("wiederherstellen", tagNPlusEins.toString(), "--mandant",
                wiederhergestellt.wert(), "--stand", tagN.toString(), "--trockenlauf")).exitCode()).isEqualTo(2);
        Pruefung falscherStand = wiederherstellenKommando(List.of("wiederherstellen", tagNPlusEins.toString(),
                "--mandant", wiederhergestellt.wert(), "--stand", tagNPlusEins.toString(), "--wer", "Probe",
                "--trockenlauf"));
        assertThat(falscherStand.exitCode()).isEqualTo(1);
        assertThat(falscherStand.stderr()).contains("--stand muss der letzte", "vor dem ersten fehlenden Tag",
                "der Tag vor der Mandantenanlage", "letztes Datenbankmanifest: " + tagN);
        Pruefung nichtLetzterStand = manifestWiederherstellen(wiederhergestellt, tagNPlusEins, tagNPlusEins,
                tagN.minusDays(1), false);
        assertThat(nichtLetzterStand.exitCode()).isEqualTo(1);
        assertThat(nichtLetzterStand.stderr()).contains("frühere Übernahmen sind nicht lückenlos belegt",
                "letztes Datenbankmanifest: " + tagN);
        assertThat(manifestWiederherstellen(wiederhergestellt, tagNPlusEins, tagNPlusEins.plusDays(7), tagN, false)
                .stderr()).contains("ein bis sieben Tage");
        try (Connection verbindung = datenbank.getConnection();
                PreparedStatement sperre = verbindung.prepareStatement(
                        "select pg_advisory_xact_lock(hashtextextended(?, 0))")) {
            verbindung.setAutoCommit(false);
            sperre.setString(1, "manifest:" + wiederhergestellt.schema());
            sperre.execute();
            Pruefung belegt = manifestWiederherstellen(wiederhergestellt, tagNPlusEins, tagNPlusEins, tagN, true);
            assertThat(belegt.exitCode()).isEqualTo(1);
            assertThat(belegt.stderr()).contains("anderer Manifestlauf ist aktiv");
            verbindung.rollback();
        }

        List<String> objekteVorTrockenlauf = TestAblage.versionen(wiederhergestellt.wert(), "manifest/");
        Pruefung trockenlauf = manifestWiederherstellen(wiederhergestellt, tagNPlusEins,
                tagNPlusEins, tagN, false);
        assertThat(trockenlauf.exitCode()).as(trockenlauf.stdout() + trockenlauf.stderr()).isZero();
        assertThat(trockenlauf.stdout()).contains("Trockenlauf", "keine Änderung", "Datenverlust seit " + tagNPlusEins,
                tagNPlusEins + ": fehlende Dateieinträge 1", "überzählige Dateieinträge 0",
                "zugriff_protokoll Soll 1 Ist 0", dokument.toString(), "Variante: original");
        assertThat(manifestdaten(wiederhergestellt)).containsExactly(tagN);
        assertThat(TestAblage.versionen(wiederhergestellt.wert(), "manifest/"))
                .containsExactlyInAnyOrderElementsOf(objekteVorTrockenlauf);
        assertThat(wiederherstellungsprotokoll(wiederhergestellt))
                .isEmpty();

        Pruefung uebernahme = manifestWiederherstellen(wiederhergestellt, tagNPlusEins, tagNPlusEins, tagN, true);
        assertThat(uebernahme.exitCode()).as(uebernahme.stdout() + uebernahme.stderr()).isZero();
        assertThat(uebernahme.stdout()).contains("Wiederherstellung auf Stand " + tagN);
        Pruefung unvollstaendigerTag = manifestWiederherstellen(wiederhergestellt, tagNPlusEins.plusDays(1),
                tagNPlusEins.plusDays(1), tagN, true);
        assertThat(unvollstaendigerTag.exitCode()).isEqualTo(1);
        assertThat(unvollstaendigerTag.stderr()).contains("kein gültiger Zeitstempel");
        assertThat(manifestdaten(wiederhergestellt)).containsExactly(tagN, tagNPlusEins);
        assertThat(TestAblage.versionen(wiederhergestellt.wert(), "manifest/"))
                .containsExactlyInAnyOrderElementsOf(objekteVorTrockenlauf);
        List<String> protokoll = wiederherstellungsprotokoll(wiederhergestellt);
        assertThat(protokoll).hasSize(1).allSatisfy(eintrag -> assertThat(eintrag)
                .contains("Wiederherstellung auf Stand " + tagN, "Datenverlust seit " + tagNPlusEins,
                        "zugriff_protokoll Soll 1 Ist 0", "dokument_version Soll 0 Ist 0",
                        "wissensseite_version Soll 0 Ist 0", "wissens_log Soll 0 Ist 0"));
        assertThat(protokoll.getFirst()).contains(tagNPlusEins + ": fehlende Dateieinträge 1");
        assertThat(wiederherstellungWer(wiederhergestellt)).containsExactly("betreiber:Probe");
        Pruefung nachUebernahme = manifestPruefen(wiederhergestellt, tagN, tagNPlusEins, false);
        assertThat(nachUebernahme.exitCode()).as(nachUebernahme.stdout() + nachUebernahme.stderr()).isZero();
        assertThat(nachUebernahme.stdout()).contains("Ergebnis: gültig")
                .doesNotContain("Manifest ist in der Datenbank nicht festgehalten");

        assertThat(manifestWiederherstellen(wiederhergestellt, tagNPlusEins, tagNPlusEins, tagN, true)
                .exitCode()).isEqualTo(1);
        UUID neuerLauf = MandantProvisionierungTestadapter.aufFrischemThread(
                () -> prueflaufStarten.starten(wiederhergestellt, Optional.empty()).orElseThrow());
        auftraege.abarbeiten();
        assertThat(neuerLauf).isNotEqualTo(laufId);
        assertThat(prueflaufPhase(wiederhergestellt, neuerLauf)).isEqualTo("ABGESCHLOSSEN");
        assertThat(prueflaufAbweichungen(wiederhergestellt, neuerLauf))
                .contains("MANIFEST_PRUEFSUMME", "MANIFEST_EINTRAG_OHNE_BESTAND");
        MandantProvisionierungTestadapter.aufFrischemThread(ueberwachung::pruefen);
        assertThat(alarmOffen(wiederhergestellt, tagNPlusEins)).isFalse();
        manifestieren(wiederhergestellt, tagNPlusEins.plusDays(2));
        Pruefung ganzeKette = manifestPruefen(wiederhergestellt, tagN, tagNPlusEins.plusDays(2), false);
        assertThat(ganzeKette.exitCode()).as(ganzeKette.stdout() + ganzeKette.stderr()).isZero();
        Pruefung nichtBelegterFolgetag = manifestWiederherstellen(wiederhergestellt, tagNPlusEins.plusDays(3),
                tagNPlusEins.plusDays(3), tagN, false);
        assertThat(nichtBelegterFolgetag.exitCode()).isEqualTo(1);
        assertThat(nichtBelegterFolgetag.stderr()).contains("frühere Übernahmen sind nicht lückenlos belegt");
        assertThat(manifestdaten(unveraendert)).containsExactly(tagN, tagNPlusEins);
        assertThat(TestAblage.versionen(unveraendert.wert(), "manifest/"))
                .containsExactlyInAnyOrderElementsOf(andererMandantVorher);
        protokollzeile(unveraendert, tagNPlusEins.plusDays(1));
        TsaTestRessource.zweitDienstStoeren();
        try {
            long unvollstaendigerAuftrag = manifestAuftrag(unveraendert, tagNPlusEins.plusDays(1));
            assertThat(auftraege.zeile(unvollstaendigerAuftrag).status()).isEqualTo("FERTIG");
        } finally {
            TsaTestRessource.zweitDienstWiederherstellen();
        }
        UUID ueberzaehlig = archiviertesDokument(unveraendert, tagNPlusEins.plusDays(1));
        dumpStandWiederherstellen(unveraendert, tagN, true);
        Pruefung mehrtaegigerTrockenlauf = manifestWiederherstellen(unveraendert, tagNPlusEins,
                tagNPlusEins.plusDays(1), tagN, false);
        assertThat(mehrtaegigerTrockenlauf.exitCode()).as(mehrtaegigerTrockenlauf.stdout()
                + mehrtaegigerTrockenlauf.stderr()).isZero();
        assertThat(mehrtaegigerTrockenlauf.stdout()).contains(tagNPlusEins.plusDays(1)
                        + ": fehlende Dateieinträge 0; überzählige Dateieinträge 1",
                "fehlende Zeitstempeldienste zweit", ueberzaehlig.toString(), "Variante: original");
        Pruefung ersterTeil = manifestWiederherstellen(unveraendert, tagNPlusEins, tagNPlusEins, tagN, true);
        assertThat(ersterTeil.exitCode()).as(ersterTeil.stdout() + ersterTeil.stderr()).isZero();
        Pruefung falscherFolgeStand = manifestWiederherstellen(unveraendert, tagNPlusEins.plusDays(1),
                tagNPlusEins.plusDays(1), tagNPlusEins, false);
        assertThat(falscherFolgeStand.exitCode()).isEqualTo(1);
        Pruefung zweiterTeil = manifestWiederherstellen(unveraendert, tagNPlusEins.plusDays(1),
                tagNPlusEins.plusDays(1), tagN, true);
        assertThat(zweiterTeil.exitCode()).as(zweiterTeil.stdout() + zweiterTeil.stderr()).isZero();
        assertThat(manifestdaten(unveraendert)).containsExactly(tagN, tagNPlusEins, tagNPlusEins.plusDays(1));
        assertThat(wiederherstellungsprotokoll(unveraendert)).hasSize(2)
                .allSatisfy(text -> assertThat(text).contains("Wiederherstellung auf Stand " + tagN));
        assertThat(wiederherstellungsprotokoll(unveraendert).getLast())
                .contains(tagNPlusEins.plusDays(1) + ": fehlende Dateieinträge 0; überzählige Dateieinträge 1");
        dokumentEntfernen(unveraendert, ueberzaehlig);
    }

    @Test
    void einmaligerTsaAusfallWirdMitFolgeauftragOhneDoppeldateienErholt() throws Exception {
        LocalDate ersterTag = LocalDate.now(ZoneId.of("Europe/Zurich")).minusDays(1000);
        LocalDate folgetag = ersterTag.plusDays(1);
        LocalDate dritterTag = folgetag.plusDays(1);
        MandantCode mandant = mandant("mf-restore-a", ersterTag);
        manifestieren(mandant, ersterTag);
        protokollzeile(mandant, folgetag);
        protokollzeile(mandant, dritterTag);

        auftraege.abarbeiten();
        long ausfaelleVorher = TsaTestRessource.zweitDienst503Anfragen();
        TsaTestRessource.zweitDienstEinmalStoeren();
        long ersterAuftrag = auftraege.rohEinreihen(mandant.wert(), ManifestErzeugen.TYP,
                "{\"" + ManifestErzeugen.BIS_TAG + "\": " + dritterTag.toEpochDay() + "}");
        // Der einmalige Ausfall trifft den letzten Versuch, der den gültigen Hauptstempel genügen lässt.
        auftraege.aendern(ersterAuftrag, "versuche = 2");
        try {
            auftraege.einenStarten().get(30, TimeUnit.SECONDS);
        } finally {
            TsaTestRessource.zweitDienstEinmalWiederherstellen();
        }

        assertThat(auftraege.zeile(ersterAuftrag).status()).as(auftraege.zeile(ersterAuftrag).fehler())
                .isEqualTo("FERTIG");
        assertThat(auftraege.zeile(ersterAuftrag).versuche()).isEqualTo(2);
        assertThat(TsaTestRessource.zweitDienst503Anfragen() - ausfaelleVorher).isEqualTo(1);
        assertThat(manifestdaten(mandant)).containsExactly(ersterTag, folgetag);
        assertThat(manifestZeitstempel(mandant, folgetag, "haupt")).isEqualTo(1);
        assertThat(manifestZeitstempel(mandant, folgetag, "zweit")).isZero();
        long folgeauftrag = folgeManifestAuftrag(mandant, ersterAuftrag, dritterTag);

        auftraege.abarbeiten();
        assertThat(auftraege.zeile(folgeauftrag).status()).isEqualTo("FERTIG");
        assertThat(manifestdaten(mandant)).containsExactly(ersterTag, folgetag, dritterTag);
        assertThat(manifestZeitstempel(mandant, dritterTag, "zweit")).isEqualTo(1);
        assertThat(TsaTestRessource.zweitDienst503Anfragen() - ausfaelleVorher).isEqualTo(1);
        List<String> objektpfade = TestAblage.versionen(mandant.wert(), "manifest/").stream()
                .map(version -> version.substring(0, version.lastIndexOf('@'))).toList();
        assertThat(objektpfade).isNotEmpty().doesNotHaveDuplicates();
    }

    @Test
    void restoreVorErstemManifestUndFortsetzungMitGleichemStand() throws Exception {
        LocalDate ersterTag = LocalDate.now(ZoneId.of("Europe/Zurich")).minusDays(14);
        LocalDate stand = ersterTag.minusDays(1);
        MandantCode mandant = mandant("mf-restore-a", ersterTag);
        protokollzeile(mandant, ersterTag);
        manifestieren(mandant, ersterTag);
        protokollzeile(mandant, ersterTag.plusDays(1));
        manifestieren(mandant, ersterTag.plusDays(1));
        dumpStandWiederherstellen(mandant, stand, true);
        assertThat(manifestdaten(mandant)).isEmpty();
        Pruefung falsch = manifestWiederherstellen(mandant, ersterTag, ersterTag, stand.minusDays(1), false);
        assertThat(falsch.exitCode()).isEqualTo(1);
        Pruefung erster = manifestWiederherstellen(mandant, ersterTag, ersterTag, stand, true);
        assertThat(erster.exitCode()).as(erster.stderr()).isZero();
        Pruefung zweiter = manifestWiederherstellen(mandant, ersterTag.plusDays(1), ersterTag.plusDays(1),
                stand, true);
        assertThat(zweiter.exitCode()).as(zweiter.stderr()).isZero();
        assertThat(manifestdaten(mandant)).containsExactly(ersterTag, ersterTag.plusDays(1));
        assertThat(wiederherstellungsprotokoll(mandant)).hasSize(2)
                .allSatisfy(text -> assertThat(text).contains("Wiederherstellung auf Stand " + stand));
    }

    @Test
    void mehrAlsSiebenTageMitUrspruenglichemStandFortsetzen() throws Exception {
        LocalDate stand = LocalDate.now(ZoneId.of("Europe/Zurich")).minusDays(40);
        MandantCode mandant = mandant("mf-restore-a", stand);
        manifestieren(mandant, stand);
        for (int tag = 1; tag <= 8; tag++) {
            protokollzeile(mandant, stand.plusDays(tag));
            manifestieren(mandant, stand.plusDays(tag));
        }
        dumpStandWiederherstellen(mandant, stand, true);
        Pruefung zuLang = manifestWiederherstellen(mandant, stand.plusDays(1), stand.plusDays(8), stand, false);
        assertThat(zuLang.exitCode()).isEqualTo(1);
        assertThat(zuLang.stderr()).contains("ein bis sieben Tage");
        Pruefung erster = manifestWiederherstellen(mandant, stand.plusDays(1), stand.plusDays(7), stand, true);
        assertThat(erster.exitCode()).as(erster.stderr()).isZero();
        Pruefung zweiter = manifestWiederherstellen(mandant, stand.plusDays(8), stand.plusDays(8), stand, true);
        assertThat(zweiter.exitCode()).as(zweiter.stderr()).isZero();
        assertThat(wiederherstellungsprotokoll(mandant)).hasSize(2)
                .allSatisfy(text -> assertThat(text).contains("Wiederherstellung auf Stand " + stand));
        assertThat(manifestdaten(mandant)).hasSize(9).last().isEqualTo(stand.plusDays(8));
    }

    @Test
    void zweiteWiederherstellungAusDumpNachFruehererUebernahme() throws Exception {
        LocalDate ersterStand = LocalDate.now(ZoneId.of("Europe/Zurich")).minusDays(20);
        LocalDate zweiterStand = ersterStand.plusDays(1);
        MandantCode mandant = mandant("mf-restore-a", ersterStand);
        manifestieren(mandant, ersterStand);
        protokollzeile(mandant, zweiterStand);
        manifestieren(mandant, zweiterStand);
        dumpStandWiederherstellen(mandant, ersterStand, true);
        Pruefung erste = manifestWiederherstellen(mandant, zweiterStand, zweiterStand, ersterStand, true);
        assertThat(erste.exitCode()).as(erste.stderr()).isZero();

        protokollzeile(mandant, zweiterStand.plusDays(1));
        manifestieren(mandant, zweiterStand.plusDays(1));
        protokollzeile(mandant, zweiterStand.plusDays(2));
        manifestieren(mandant, zweiterStand.plusDays(2));
        dumpStandWiederherstellen(mandant, zweiterStand, false);
        protokollzeilenEntfernen(mandant, zweiterStand.plusDays(1));
        Pruefung ohneSchalter = manifestWiederherstellen(mandant, zweiterStand.plusDays(1),
                zweiterStand.plusDays(1), zweiterStand, true);
        assertThat(ohneSchalter.exitCode()).isEqualTo(1);
        Pruefung falscherNeustart = wiederherstellenKommando(List.of("wiederherstellen",
                zweiterStand.plusDays(1).toString(), "--mandant", mandant.wert(), "--stand", ersterStand.toString(),
                "--wer", "Probe", "--neue-wiederherstellung", "--trockenlauf"));
        assertThat(falscherNeustart.exitCode()).isEqualTo(1);
        assertThat(falscherNeustart.stderr()).contains("letztes Datenbankmanifest: " + zweiterStand);
        Pruefung trockenlauf = wiederherstellenKommando(List.of("wiederherstellen",
                zweiterStand.plusDays(1).toString(), "--mandant", mandant.wert(), "--stand", zweiterStand.toString(),
                "--wer", "Probe", "--neue-wiederherstellung", "--trockenlauf"));
        assertThat(trockenlauf.exitCode()).as(trockenlauf.stderr()).isZero();
        assertThat(trockenlauf.stdout()).contains("Wiederherstellung auf Stand " + zweiterStand,
                "neue Wiederherstellung");
        assertThat(wiederherstellungsprotokoll(mandant)).hasSize(1);
        Pruefung zweite = wiederherstellenKommando(List.of("wiederherstellen", zweiterStand.plusDays(1).toString(),
                "--mandant", mandant.wert(), "--stand", zweiterStand.toString(), "--wer", "Probe",
                "--neue-wiederherstellung", "--uebernehmen"));
        assertThat(zweite.exitCode()).as(zweite.stderr()).isZero();
        Pruefung folgeOhneSchalter = manifestWiederherstellen(mandant, zweiterStand.plusDays(2),
                zweiterStand.plusDays(2), zweiterStand, true);
        assertThat(folgeOhneSchalter.exitCode()).isEqualTo(1);
        Pruefung fortsetzung = wiederherstellenKommando(List.of("wiederherstellen",
                zweiterStand.plusDays(2).toString(), "--mandant", mandant.wert(), "--stand", zweiterStand.toString(),
                "--wer", "Probe", "--neue-wiederherstellung", "--uebernehmen"));
        assertThat(fortsetzung.exitCode()).as(fortsetzung.stderr()).isZero();
        assertThat(wiederherstellungsprotokoll(mandant)).hasSize(3);
        assertThat(wiederherstellungsprotokoll(mandant).subList(1, 3))
                .allSatisfy(text -> assertThat(text).contains("Wiederherstellung auf Stand " + zweiterStand,
                        "neue Wiederherstellung"));
    }

    @Test
    void normalFestgehaltenerTagZwischenTeilaufrufen() throws Exception {
        LocalDate stand = testStand(100);
        MandantCode mandant = mandant("mf-restore-b", stand);
        manifestieren(mandant, stand);
        protokollzeile(mandant, stand.plusDays(1));
        manifestieren(mandant, stand.plusDays(1));
        manifestieren(mandant, stand.plusDays(2));
        protokollzeile(mandant, stand.plusDays(3));
        manifestieren(mandant, stand.plusDays(3));
        dumpStandWiederherstellen(mandant, stand, true);
        Pruefung erster = manifestWiederherstellen(mandant, stand.plusDays(1), stand.plusDays(1), stand, true);
        assertThat(erster.exitCode()).as(erster.stderr()).isZero();
        Pruefung falscherFolgeStand = wiederherstellenKommando(List.of("wiederherstellen",
                stand.plusDays(2).toString(), "--mandant", mandant.wert(), "--stand", stand.plusDays(1).toString(),
                "--wer", "Probe", "--trockenlauf"));
        assertThat(falscherFolgeStand.exitCode()).isEqualTo(1);
        assertThat(falscherFolgeStand.stderr()).contains("bereits mit Stand " + stand + " übernommen",
                "Teilaufrufe denselben Stand", "nur nach einem neuen Restore");
        manifestieren(mandant, stand.plusDays(2));
        Pruefung folge = manifestWiederherstellen(mandant, stand.plusDays(3), stand.plusDays(3), stand, true);
        assertThat(folge.exitCode()).isEqualTo(1);
        assertThat(folge.stderr()).contains("frühere Übernahmen sind nicht lückenlos belegt");
        assertThat(wiederherstellungsprotokoll(mandant)).singleElement()
                .asString().contains("Wiederherstellung auf Stand " + stand);
        assertThat(manifestdaten(mandant)).containsExactly(stand, stand.plusDays(1), stand.plusDays(2));
    }

    @Test
    void normalFestgehaltenerTagVorErsterUebernahme() throws Exception {
        LocalDate stand = testStand(130);
        MandantCode mandant = mandant("mf-restore-a", stand);
        manifestieren(mandant, stand);
        manifestieren(mandant, stand.plusDays(1));
        protokollzeile(mandant, stand.plusDays(2));
        manifestieren(mandant, stand.plusDays(2));
        dumpStandWiederherstellen(mandant, stand, true);
        manifestieren(mandant, stand.plusDays(1));
        Pruefung uebernahme = manifestWiederherstellen(mandant, stand.plusDays(2), stand.plusDays(2),
                stand.plusDays(1), true);
        assertThat(uebernahme.exitCode()).as(uebernahme.stderr()).isZero();
        assertThat(wiederherstellungsprotokoll(mandant)).singleElement()
                .asString().contains("Wiederherstellung auf Stand " + stand.plusDays(1));
    }

    @Test
    void ersterVorfallLehntAelterenStandInnerhalbDerMandantenlaufzeitAb() throws Exception {
        LocalDate stand = testStand(160);
        LocalDate falscherStand = stand.minusDays(4);
        MandantCode mandant = mandant("mf-restore-a", falscherStand.minusDays(5));
        manifestieren(mandant, falscherStand);
        for (LocalDate tag = falscherStand.plusDays(1); !tag.isAfter(stand); tag = tag.plusDays(1)) {
            manifestieren(mandant, tag);
        }
        protokollzeile(mandant, stand.plusDays(1));
        manifestieren(mandant, stand.plusDays(1));
        dumpStandWiederherstellen(mandant, stand, true);
        Pruefung falsch = manifestWiederherstellen(mandant, stand.plusDays(1), stand.plusDays(1), falscherStand,
                true);
        assertThat(falsch.exitCode()).isEqualTo(1);
        assertThat(falsch.stderr()).contains("frühere Übernahmen sind nicht lückenlos belegt");
        assertThat(wiederherstellungsprotokoll(mandant)).isEmpty();
    }

    @Test
    void standVorMandantenanlageWirdAbgelehntWennManifesteVorhandenSind() throws Exception {
        LocalDate ersterTag = testStand(190);
        LocalDate stand = ersterTag.minusDays(1);
        MandantCode mandant = mandant("mf-restore-b", ersterTag);
        manifestieren(mandant, ersterTag);
        protokollzeile(mandant, ersterTag.plusDays(1));
        manifestieren(mandant, ersterTag.plusDays(1));
        dumpStandWiederherstellen(mandant, ersterTag, true);
        Pruefung falsch = manifestWiederherstellen(mandant, ersterTag.plusDays(1), ersterTag.plusDays(1), stand,
                true);
        assertThat(falsch.exitCode()).isEqualTo(1);
        assertThat(falsch.stderr()).contains("frühere Übernahmen sind nicht lückenlos belegt");
        assertThat(wiederherstellungsprotokoll(mandant)).isEmpty();
    }

    @Test
    void zweiterVorfallLehntStandDesErstenNachNormalenManifestlaeufenAb() throws Exception {
        LocalDate stand = testStand(220);
        MandantCode mandant = mandant("mf-restore-a", stand);
        manifestieren(mandant, stand);
        protokollzeile(mandant, stand.plusDays(1));
        manifestieren(mandant, stand.plusDays(1));
        dumpStandWiederherstellen(mandant, stand, true);
        assertThat(manifestWiederherstellen(mandant, stand.plusDays(1), stand.plusDays(1), stand, true).exitCode())
                .isZero();
        protokollzeile(mandant, stand.plusDays(2));
        manifestieren(mandant, stand.plusDays(2));
        protokollzeile(mandant, stand.plusDays(3));
        manifestieren(mandant, stand.plusDays(3));
        dumpStandWiederherstellen(mandant, stand.plusDays(2), false);
        Pruefung falsch = manifestWiederherstellen(mandant, stand.plusDays(3), stand.plusDays(3), stand, true);
        assertThat(falsch.exitCode()).isEqualTo(1);
        assertThat(falsch.stderr()).contains("frühere Übernahmen sind nicht lückenlos belegt");
        assertThat(wiederherstellungsprotokoll(mandant)).hasSize(1);
    }

    @Test
    void dritterVorfallLehntAltenStandAusFruehererNeuerWiederherstellungAb() throws Exception {
        LocalDate stand = testStand(250);
        MandantCode mandant = mandant("mf-restore-b", stand);
        manifestieren(mandant, stand);
        protokollzeile(mandant, stand.plusDays(1));
        manifestieren(mandant, stand.plusDays(1));
        dumpStandWiederherstellen(mandant, stand, true);
        assertThat(manifestWiederherstellen(mandant, stand.plusDays(1), stand.plusDays(1), stand, true).exitCode())
                .isZero();

        protokollzeile(mandant, stand.plusDays(2));
        manifestieren(mandant, stand.plusDays(2));
        protokollzeilenEntfernen(mandant, stand.plusDays(2));
        dumpStandWiederherstellen(mandant, stand.plusDays(1), false);
        assertThat(wiederherstellenKommando(List.of("wiederherstellen", stand.plusDays(2).toString(),
                "--mandant", mandant.wert(), "--stand", stand.plusDays(1).toString(), "--wer", "Probe",
                "--neue-wiederherstellung", "--uebernehmen")).exitCode()).isZero();

        protokollzeile(mandant, stand.plusDays(3));
        protokollzeile(mandant, stand.plusDays(4));
        manifestieren(mandant, stand.plusDays(4));
        protokollzeile(mandant, stand.plusDays(5));
        manifestieren(mandant, stand.plusDays(5));
        dumpStandWiederherstellen(mandant, stand.plusDays(4), false);
        Pruefung falsch = wiederherstellenKommando(List.of("wiederherstellen", stand.plusDays(5).toString(),
                "--mandant", mandant.wert(), "--stand", stand.plusDays(1).toString(), "--wer", "Probe",
                "--neue-wiederherstellung", "--uebernehmen"));
        assertThat(falsch.exitCode()).isEqualTo(1);
        assertThat(falsch.stderr()).contains("frühere Übernahmen sind nicht lückenlos belegt");
        assertThat(wiederherstellungsprotokoll(mandant)).hasSize(2);
    }

    @Test
    void ruhigeTageZwischenTeilaufrufenMitUrspruenglichemStandUebernehmen() throws Exception {
        LocalDate stand = testStand(280);
        MandantCode mandant = mandant("mf-restore-a", stand);
        manifestieren(mandant, stand);
        protokollzeile(mandant, stand.plusDays(1));
        manifestieren(mandant, stand.plusDays(1));
        for (int tag = 2; tag <= 8; tag++) {
            manifestieren(mandant, stand.plusDays(tag));
        }
        protokollzeile(mandant, stand.plusDays(9));
        manifestieren(mandant, stand.plusDays(9));
        dumpStandWiederherstellen(mandant, stand, true);

        Pruefung ersterTag = manifestWiederherstellen(mandant, stand.plusDays(1), stand.plusDays(1), stand, true);
        assertThat(ersterTag.exitCode()).as(ersterTag.stdout() + ersterTag.stderr()).isZero();
        Pruefung ruhigeTage = manifestWiederherstellen(mandant, stand.plusDays(2), stand.plusDays(8), stand, true);
        assertThat(ruhigeTage.exitCode()).as(ruhigeTage.stdout() + ruhigeTage.stderr()).isZero();
        assertThat(ruhigeTage.stdout()).contains("Keine Abweichung festgestellt",
                "Teilaufruf mit demselben Stand", "Wiederherstellung auf Stand " + stand);
        Pruefung letzterVerlust = manifestWiederherstellen(mandant, stand.plusDays(9), stand.plusDays(9), stand, true);
        assertThat(letzterVerlust.exitCode()).as(letzterVerlust.stdout() + letzterVerlust.stderr()).isZero();
        assertThat(letzterVerlust.stdout()).contains("Datenverlust seit " + stand.plusDays(9),
                "Wiederherstellung auf Stand " + stand);
        assertThat(manifestdaten(mandant)).containsExactly(stand, stand.plusDays(1), stand.plusDays(2),
                stand.plusDays(3), stand.plusDays(4), stand.plusDays(5), stand.plusDays(6), stand.plusDays(7),
                stand.plusDays(8), stand.plusDays(9));
        assertThat(wiederherstellungsprotokoll(mandant)).hasSize(3)
                .allSatisfy(text -> assertThat(text).contains("Wiederherstellung auf Stand " + stand));
        assertThat(wiederherstellungsprotokoll(mandant).get(1))
                .contains(stand.plusDays(2) + ":", stand.plusDays(8) + ":",
                        "Keine Abweichung festgestellt; Teilaufruf mit demselben Stand");
        Pruefung ganzeKette = manifestPruefen(mandant, stand, stand.plusDays(9), false);
        assertThat(ganzeKette.exitCode()).as(ganzeKette.stdout() + ganzeKette.stderr()).isZero();
    }

    @Test
    void folgemanifestMitFalschemVorgaengerhashWirdAbgelehnt() throws Exception {
        LocalDate stand = LocalDate.now(ZoneId.of("Europe/Zurich")).minusDays(25);
        LocalDate uebernehmen = stand.plusDays(1);
        LocalDate folgetag = stand.plusDays(2);
        MandantCode mandant = mandant("mf-restore-b", stand);
        manifestieren(mandant, stand);
        protokollzeile(mandant, uebernehmen);
        manifestieren(mandant, uebernehmen);
        var letzter = MandantProvisionierungTestadapter.aufFrischemThread(
                () -> kontext.mit(mandant, () -> speichern.letztes().orElseThrow()));
        ManifestInhalt folge = new ManifestInhalt(mandant.wert(), folgetag, letzter.bis(),
                ManifestFenster.bis(folgetag), "ab".repeat(32), letzter.verweis(), List.of(), new TreeMap<>(), List.of());
        byte[] json = folge.kanonisch();
        ablage.ablegenManifest(mandant, folgetag, ManifestTeil.JSON, json, Optional.empty());
        ablage.ablegenManifest(mandant, folgetag, ManifestTeil.SIG, ManifestSignatur.signieren(schluessel.privat(), json),
                Optional.empty());
        dumpStandWiederherstellen(mandant, stand, true);
        Pruefung pruefung = manifestWiederherstellen(mandant, uebernehmen, uebernehmen, stand, true);
        assertThat(pruefung.exitCode()).as(pruefung.stderr()).isEqualTo(1);
        assertThat(pruefung.stderr()).contains("Vorgängerverweis des Folgemanifests");
        assertThat(manifestdaten(mandant)).containsExactly(stand);
    }

    @Test
    void folgemanifestMitUngueltigemDatumWirdVerstaendlichAbgelehnt() throws Exception {
        LocalDate stand = LocalDate.now(ZoneId.of("Europe/Zurich")).minusDays(30);
        LocalDate uebernehmen = stand.plusDays(1);
        LocalDate folgetag = stand.plusDays(2);
        MandantCode mandant = mandant("mf-restore-b", stand);
        manifestieren(mandant, stand);
        protokollzeile(mandant, uebernehmen);
        manifestieren(mandant, uebernehmen);
        var letzter = MandantProvisionierungTestadapter.aufFrischemThread(
                () -> kontext.mit(mandant, () -> speichern.letztes().orElseThrow()));
        ManifestInhalt folge = new ManifestInhalt(mandant.wert(), folgetag, letzter.bis(),
                ManifestFenster.bis(folgetag), letzter.sha256(), letzter.verweis(), List.of(), new TreeMap<>(), List.of());
        Map<String, Object> baum = folge.alsBaum();
        baum.put("datum", "kein-datum");
        byte[] json = Jcs.utf8(baum);
        ablage.ablegenManifest(mandant, folgetag, ManifestTeil.JSON, json, Optional.empty());
        ablage.ablegenManifest(mandant, folgetag, ManifestTeil.SIG, ManifestSignatur.signieren(schluessel.privat(), json),
                Optional.empty());
        dumpStandWiederherstellen(mandant, stand, true);
        Pruefung pruefung = manifestWiederherstellen(mandant, uebernehmen, uebernehmen, stand, true);
        assertThat(pruefung.exitCode()).as(pruefung.stderr()).isEqualTo(1);
        assertThat(pruefung.stderr()).contains("Folgemanifest", "ungültig");
    }

    @Test
    @Tag("req-15.5")
    void wiederherstellungUeberAltformatTageErgaenztNeueTabellenblaetterNurEinmal() throws Exception {
        LocalDate ersterTag = LocalDate.now(ZoneId.of("Europe/Zurich")).minusDays(6);
        LocalDate letzterTag = ersterTag.plusDays(2);
        MandantCode mandant = mandant("mf-restore-a", ersterTag);
        UUID fehlendesDokument = archiviertesDokument(mandant, ersterTag);
        long ersteZeile = benutzerVerzeichniszeile(mandant, ersterTag);
        long altformatZeile = benutzerVerzeichniszeile(mandant, ersterTag.plusDays(1));
        long letzteZeile = benutzerVerzeichniszeile(mandant, letzterTag);

        ManifestSpeichern.Sammlung ersteSammlung = sammeln(mandant, ManifestFenster.fuer(ersterTag, null), Map.of());
        Map<String, ProtokollHash> ersteWurzeln = wurzeln(ersteSammlung.blaetter());
        ManifestSpeichern.Sammlung altformatSammlung = sammeln(mandant,
                ManifestFenster.fuer(ersterTag.plusDays(1), ManifestFenster.bis(ersterTag)),
                manifestierteBis(ManifestFenster.bis(ersterTag)));
        Map<String, ProtokollHash> altformatWurzeln = nurBestehendeWurzeln(wurzeln(altformatSammlung.blaetter()));
        ManifestSpeichern.Sammlung letzteSammlung = sammeln(mandant,
                ManifestFenster.fuer(letzterTag, ManifestFenster.bis(ersterTag.plusDays(1))),
                manifestierteBis(ManifestFenster.bis(ersterTag.plusDays(1)),
                        ProtokollHash.BENUTZER_VERZEICHNIS, ManifestFenster.bis(ersterTag)));

        TestManifest ersterManifest = testManifest(mandant, ManifestFenster.fuer(ersterTag, null), null,
                ersteSammlung.eintraege(), ersteWurzeln);
        TestManifest altformatManifest = testManifest(mandant,
                ManifestFenster.fuer(ersterTag.plusDays(1), ManifestFenster.bis(ersterTag)), ersterManifest,
                altformatSammlung.eintraege(), altformatWurzeln);
        TestManifest letzterManifest = testManifest(mandant,
                ManifestFenster.fuer(letzterTag, ManifestFenster.bis(ersterTag.plusDays(1))), altformatManifest,
                letzteSammlung.eintraege(), wurzeln(letzteSammlung.blaetter()));
        Map<ManifestDateiSchluessel, ManifestDatei> manifeste = new LinkedHashMap<>();
        ersterManifest.dateien().forEach(manifeste::put);
        altformatManifest.dateien().forEach(manifeste::put);
        letzterManifest.dateien().forEach(manifeste::put);

        dokumentEntfernen(mandant, fehlendesDokument);
        ManifestWiederherstellen wiederherstellen = wiederhersteller(manifeste);
        ManifestWiederherstellen.Ergebnis ergebnis = MandantProvisionierungTestadapter.aufFrischemThread(
                () -> wiederherstellen.ausfuehren(mandant, ersterTag, letzterTag,
                        ersterTag.minusDays(1), "Probe", false, true));

        assertThat(ergebnis.tage()).hasSize(3);
        assertThat(ergebnis.tage().getFirst().fehlendeDateien()).isEqualTo(1);
        assertThat(ergebnis.tage().get(1).tabellen().keySet())
                .containsExactlyInAnyOrderElementsOf(ProtokollHash.BESTEHENDE_TABELLEN);
        assertThat(manifestdaten(mandant)).containsExactly(ersterTag, ersterTag.plusDays(1), letzterTag);
        assertThat(letzteSammlung.blaetter().get(ProtokollHash.BENUTZER_VERZEICHNIS))
                .extracting(ManifestDaten.Blatt::zeileId).contains(altformatZeile);
        assertThat(protokollBlattZeilen(mandant, ersteZeile, altformatZeile, letzteZeile))
                .containsExactlyInAnyOrderEntriesOf(Map.of(ersteZeile, 1, altformatZeile, 1, letzteZeile, 1));
    }

    private ManifestSpeichern.Sammlung sammeln(MandantCode mandant, ManifestFenster fenster,
                                               Map<String, Instant> bereitsManifestiert) {
        return MandantProvisionierungTestadapter.aufFrischemThread(
                () -> kontext.mit(mandant, () -> speichern.sammeln(mandant, fenster, bereitsManifestiert)));
    }

    private static Map<String, Instant> manifestierteBis(Instant bis) {
        Map<String, Instant> manifestierte = new LinkedHashMap<>();
        ProtokollHash.BESTEHENDE_TABELLEN.forEach(tabelle -> manifestierte.put(tabelle, bis));
        return manifestierte;
    }

    private static Map<String, Instant> manifestierteBis(Instant bis, String tabelle, Instant tabellenBis) {
        Map<String, Instant> manifestierte = manifestierteBis(bis);
        manifestierte.put(tabelle, tabellenBis);
        return manifestierte;
    }

    private static Map<String, ProtokollHash> nurBestehendeWurzeln(Map<String, ProtokollHash> wurzeln) {
        Map<String, ProtokollHash> ergebnis = new TreeMap<>();
        ProtokollHash.BESTEHENDE_TABELLEN.forEach(tabelle -> ergebnis.put(tabelle, wurzeln.get(tabelle)));
        return ergebnis;
    }

    private static Map<String, ProtokollHash> wurzeln(Map<String, List<ManifestDaten.Blatt>> blaetter) {
        Map<String, ProtokollHash> wurzeln = new TreeMap<>();
        blaetter.forEach((tabelle, zeilen) -> {
            byte[] gehaengt = new byte[zeilen.size() * 32];
            for (int i = 0; i < zeilen.size(); i++) {
                System.arraycopy(HexFormat.of().parseHex(zeilen.get(i).sha256()), 0, gehaengt, i * 32, 32);
            }
            wurzeln.put(tabelle, ProtokollHash.aus(gehaengt));
        });
        return wurzeln;
    }

    private TestManifest testManifest(MandantCode mandant, ManifestFenster fenster, TestManifest vorgaenger,
                                      List<ManifestEintrag> eintraege, Map<String, ProtokollHash> wurzeln) {
        ManifestDateiSchluessel jsonSchluessel = new ManifestDateiSchluessel(fenster.datum(), ManifestTeil.JSON);
        ManifestDateiSchluessel sigSchluessel = new ManifestDateiSchluessel(fenster.datum(), ManifestTeil.SIG);
        byte[] tsrInhalt = ("tsr-" + fenster.datum()).getBytes(StandardCharsets.UTF_8);
        byte[] ketteInhalt = ("kette-" + fenster.datum()).getBytes(StandardCharsets.UTF_8);
        byte[] crlInhalt = ("crl-" + fenster.datum()).getBytes(StandardCharsets.UTF_8);
        ManifestTeil tsrTeil = ManifestTeil.tsr("haupt");
        ManifestTeil ketteTeil = ManifestTeil.kette("haupt");
        ManifestTeil crlTeil = ManifestTeil.crl("haupt");
        AbgelegteDatei tsr = abgelegteDatei(fenster.datum(), tsrTeil, tsrInhalt);
        AbgelegteDatei kette = abgelegteDatei(fenster.datum(), ketteTeil, ketteInhalt);
        AbgelegteDatei crl = abgelegteDatei(fenster.datum(), crlTeil, crlInhalt);
        ManifestDaten.Zeitstempel zeitstempel = new ManifestDaten.Zeitstempel("haupt", Instant.now(), tsr,
                List.of(new ManifestDaten.Pruefdatei("kette", kette.sha256(), kette.versionId()),
                        new ManifestDaten.Pruefdatei("crl", crl.sha256(), crl.versionId())));
        String vorherSha256 = vorgaenger == null ? null : vorgaenger.json().sha256();
        var vorher = vorgaenger == null ? null
                : ManifestErzeugen.verweis(vorgaenger.sig().sha256(), List.of(vorgaenger.zeitstempel()));
        ManifestInhalt inhalt = new ManifestInhalt(mandant.wert(), fenster.datum(), fenster.von(), fenster.bis(),
                vorherSha256, vorher, eintraege, new TreeMap<>(wurzeln), List.of());
        byte[] jsonInhalt = inhalt.kanonisch();
        byte[] sigInhalt = ManifestSignatur.signieren(schluessel.privat(), jsonInhalt);
        AbgelegteDatei json = abgelegteDatei(fenster.datum(), ManifestTeil.JSON, jsonInhalt);
        AbgelegteDatei sig = abgelegteDatei(fenster.datum(), ManifestTeil.SIG, sigInhalt);
        Map<ManifestDateiSchluessel, ManifestDatei> dateien = new LinkedHashMap<>();
        dateien.put(jsonSchluessel, new ManifestDatei(jsonInhalt, json));
        dateien.put(sigSchluessel, new ManifestDatei(sigInhalt, sig));
        dateien.put(new ManifestDateiSchluessel(fenster.datum(), tsrTeil),
                new ManifestDatei(tsrInhalt, tsr));
        dateien.put(new ManifestDateiSchluessel(fenster.datum(), ketteTeil),
                new ManifestDatei(ketteInhalt, kette));
        dateien.put(new ManifestDateiSchluessel(fenster.datum(), crlTeil),
                new ManifestDatei(crlInhalt, crl));
        return new TestManifest(json, sig, zeitstempel, dateien);
    }

    private static AbgelegteDatei abgelegteDatei(LocalDate datum, ManifestTeil teil, byte[] inhalt) {
        return new AbgelegteDatei(teil.pfad(datum), "test-" + datum + "-" + teil.endung(),
                Sha256.hexVon(inhalt), inhalt.length,
                Optional.of(Instant.now().plus(Duration.ofDays(30))));
    }

    private ManifestWiederherstellen wiederhersteller(Map<ManifestDateiSchluessel, ManifestDatei> dateien) {
        AblagePort fakeAblage = (AblagePort) Proxy.newProxyInstance(AblagePort.class.getClassLoader(),
                new Class<?>[]{AblagePort.class}, (proxy, methode, argumente) -> {
                    if (methode.getName().equals("lesenManifest")) {
                        return Optional.ofNullable(dateien.get(new ManifestDateiSchluessel(
                                (LocalDate) argumente[1], (ManifestTeil) argumente[2])));
                    }
                    throw new UnsupportedOperationException(methode.getName());
                });
        ZeitstempelPort fakeZeitstempel = new ZeitstempelPort() {
            @Override
            public List<String> dienste() {
                return List.of("haupt");
            }

            @Override
            public Stempel stempeln(String dienst, byte[] imprint) {
                throw new UnsupportedOperationException();
            }

            @Override
            public Stempel pruefen(String dienst, byte[] tsr, byte[] imprint) {
                throw new UnsupportedOperationException();
            }

            @Override
            public Pruefdaten pruefdaten(String dienst, Stempel stempel) {
                throw new UnsupportedOperationException();
            }

            @Override
            public Instant pruefenAbgelegt(String dienst, byte[] tsr, byte[] imprint, String kettePem,
                                           Pruefdaten pruefdaten) {
                return Instant.now();
            }
        };
        ManifestPruefen pruefen = new ManifestPruefen(fakeAblage, leser, schluessel, fakeZeitstempel, null,
                Duration.ofDays(1));
        return new ManifestWiederherstellen(manifestDaten, speichern, pruefen, fakeAblage, fakeZeitstempel, leser,
                schluessel, register, kontext, protokoll);
    }

    private long benutzerVerzeichniszeile(MandantCode mandant, LocalDate datum) throws Exception {
        try (Connection verbindung = datenbank.getConnection();
                PreparedStatement p = verbindung.prepareStatement("insert into " + mandant.schema()
                        + ".benutzer_verzeichnis (zeit, benutzer, rolle, gueltig_von, anlass) "
                        + "values (?, 'synthetisch', 'INHABER', ?, 'AKTION') returning id")) {
            Timestamp zeit = Timestamp.from(datum.atTime(12, 0).atZone(ZoneId.of("Europe/Zurich")).toInstant());
            p.setTimestamp(1, zeit);
            p.setTimestamp(2, zeit);
            try (ResultSet r = p.executeQuery()) {
                assertThat(r.next()).isTrue();
                return r.getLong(1);
            }
        }
    }

    private Map<Long, Integer> protokollBlattZeilen(MandantCode mandant, long... zeilen) throws Exception {
        Map<Long, Integer> anzahl = new LinkedHashMap<>();
        String parameter = String.join(", ", java.util.Collections.nCopies(zeilen.length, "?"));
        try (Connection verbindung = datenbank.getConnection();
                PreparedStatement p = verbindung.prepareStatement("select zeile_id, count(*) from " + mandant.schema()
                        + ".protokoll_blatt where tabelle = 'benutzer_verzeichnis' and zeile_id in (" + parameter + ") "
                        + "group by zeile_id")) {
            for (int i = 0; i < zeilen.length; i++) {
                p.setLong(i + 1, zeilen[i]);
            }
            try (ResultSet r = p.executeQuery()) {
                while (r.next()) {
                    anzahl.put(r.getLong(1), r.getInt(2));
                }
            }
        }
        return anzahl;
    }

    private record ManifestDateiSchluessel(LocalDate datum, ManifestTeil teil) {
    }

    private record TestManifest(AbgelegteDatei json, AbgelegteDatei sig, ManifestDaten.Zeitstempel zeitstempel,
                                Map<ManifestDateiSchluessel, ManifestDatei> dateien) {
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

    private LocalDate testStand(long tageZurueck) {
        return TEST_STAND_BASIS.minusDays(tageZurueck);
    }

    private void manifestieren(MandantCode mandant, LocalDate bis) throws Exception {
        long id = manifestAuftrag(mandant, bis);
        assertThat(auftraege.zeile(id).status()).as(auftraege.zeile(id).fehler()).isEqualTo("FERTIG");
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

    private long folgeManifestAuftrag(MandantCode mandant, long nachAuftrag, LocalDate bis) throws Exception {
        try (Connection verbindung = datenbank.getConnection(); PreparedStatement abfrage =
                verbindung.prepareStatement("select id, status, versuche from public.auftrag where mandant = ? "
                        + "and typ = ? and id > ? and (nutzlast ->> ?)::bigint = ?")) {
            abfrage.setString(1, mandant.wert());
            abfrage.setString(2, ManifestErzeugen.TYP.wert());
            abfrage.setLong(3, nachAuftrag);
            abfrage.setString(4, ManifestErzeugen.BIS_TAG);
            abfrage.setLong(5, bis.toEpochDay());
            try (ResultSet zeile = abfrage.executeQuery()) {
                assertThat(zeile.next()).as("Folgeauftrag").isTrue();
                long id = zeile.getLong("id");
                assertThat(zeile.getString("status")).isEqualTo("OFFEN");
                assertThat(zeile.getInt("versuche")).isZero();
                assertThat(zeile.next()).as("nur ein Folgeauftrag").isFalse();
                return id;
            }
        }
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

    private UUID archiviertesDokument(MandantCode mandant, LocalDate datum) throws Exception {
        UUID id = UUID.randomUUID();
        try (Connection v = datenbank.getConnection();
                PreparedStatement p = v.prepareStatement("insert into " + mandant.schema()
                        + ".dokument (id, quelle, erstellt_von, status, archiviert) "
                        + "values (?, 'UPLOAD', 'synthetisch', 'ARCHIVIERT', ?)");
                PreparedStatement d = v.prepareStatement("insert into " + mandant.schema()
                        + ".dokument_datei (dokument_id, nr, rolle, sha256, s3_schluessel, s3_version) "
                        + "values (?, 1, 'ORIGINAL', ?, ?, 'v1')")) {
            p.setObject(1, id);
            p.setTimestamp(2, Timestamp.from(datum.atTime(12, 0).atZone(ZoneId.of("Europe/Zurich")).toInstant()));
            p.executeUpdate();
            d.setObject(1, id);
            d.setString(2, "ab".repeat(32));
            d.setString(3, "archiv/probe/" + id);
            d.executeUpdate();
        }
        return id;
    }

    private void dokumentEntfernen(MandantCode mandant, UUID dokument) throws Exception {
        try (Connection v = datenbank.getConnection()) {
            v.setAutoCommit(false);
            try (Statement s = v.createStatement()) {
                s.execute("alter table " + mandant.schema() + ".dokument disable trigger user");
                s.execute("alter table " + mandant.schema() + ".dokument_datei disable trigger user");
                try (PreparedStatement p = v.prepareStatement(
                        "delete from " + mandant.schema() + ".dokument_datei where dokument_id = ?")) {
                    p.setObject(1, dokument);
                    p.executeUpdate();
                }
                try (PreparedStatement p = v.prepareStatement(
                        "delete from " + mandant.schema() + ".dokument where id = ?")) {
                    p.setObject(1, dokument);
                    p.executeUpdate();
                }
                s.execute("alter table " + mandant.schema() + ".dokument enable trigger user");
                s.execute("alter table " + mandant.schema() + ".dokument_datei enable trigger user");
                v.commit();
            } catch (Exception e) {
                v.rollback();
                throw e;
            }
        }
    }

    private void dumpStandWiederherstellen(MandantCode mandant, LocalDate stand, boolean protokollEntfernen)
            throws Exception {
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
                if (protokollEntfernen) {
                    try (PreparedStatement p = verbindung.prepareStatement(
                            "delete from " + schema + ".zugriff_protokoll where zeit >= ?")) {
                        p.setTimestamp(1, Timestamp.from(stand.plusDays(1).atStartOfDay(ZoneId.of("Europe/Zurich"))
                                .toInstant()));
                        p.executeUpdate();
                    }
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

    private int manifestZeitstempel(MandantCode mandant, LocalDate datum) throws Exception {
        try (Connection verbindung = datenbank.getConnection(); PreparedStatement p = verbindung.prepareStatement(
                "select count(*) from " + mandant.schema() + ".manifest_zeitstempel where datum = ?")) {
            p.setObject(1, datum);
            try (ResultSet ergebnis = p.executeQuery()) {
                ergebnis.next();
                return ergebnis.getInt(1);
            }
        }
    }

    private int manifestZeitstempel(MandantCode mandant, LocalDate datum, String dienst) throws Exception {
        try (Connection verbindung = datenbank.getConnection(); PreparedStatement p = verbindung.prepareStatement(
                "select count(*) from " + mandant.schema() + ".manifest_zeitstempel where datum = ? and dienst = ?")) {
            p.setObject(1, datum);
            p.setString(2, dienst);
            try (ResultSet ergebnis = p.executeQuery()) {
                ergebnis.next();
                return ergebnis.getInt(1);
            }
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

    private void protokollzeilenEntfernen(MandantCode mandant, LocalDate von) throws Exception {
        try (Connection verbindung = datenbank.getConnection(); Statement sql = verbindung.createStatement()) {
            verbindung.setAutoCommit(false);
            try {
                sql.execute("alter table " + mandant.schema() + ".zugriff_protokoll disable trigger user");
                try (PreparedStatement p = verbindung.prepareStatement(
                        "delete from " + mandant.schema() + ".zugriff_protokoll where aktion = 'ANZEIGEN' and zeit >= ?")) {
                    p.setTimestamp(1, Timestamp.from(von.atStartOfDay(ZoneId.of("Europe/Zurich")).toInstant()));
                    p.executeUpdate();
                }
                sql.execute("alter table " + mandant.schema() + ".zugriff_protokoll enable trigger user");
                verbindung.commit();
            } catch (Exception e) {
                verbindung.rollback();
                throw e;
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

    private Pruefung manifestWiederherstellen(MandantCode mandant, LocalDate von, LocalDate bis, LocalDate stand,
                                             boolean uebernehmen)
            throws Exception {
        return wiederherstellenKommando(List.of("wiederherstellen", von.toString(), bis.toString(), "--mandant",
                mandant.wert(), "--stand", stand.toString(), "--wer", "Probe",
                uebernehmen ? "--uebernehmen" : "--trockenlauf"));
    }

    private Pruefung wiederherstellenKommando(List<String> argumente) throws Exception {
        ByteArrayOutputStream ausgabe = new ByteArrayOutputStream();
        ByteArrayOutputStream fehler = new ByteArrayOutputStream();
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

    private List<String> wiederherstellungWer(MandantCode mandant) throws Exception {
        try (Connection v = datenbank.getConnection(); Statement s = v.createStatement();
                ResultSet r = s.executeQuery("select benutzer from " + mandant.schema()
                        + ".zugriff_protokoll where aktion = 'WIEDERHERSTELLUNG' order by id")) {
            List<String> personen = new ArrayList<>();
            while (r.next()) {
                personen.add(r.getString(1));
            }
            return personen;
        }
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
