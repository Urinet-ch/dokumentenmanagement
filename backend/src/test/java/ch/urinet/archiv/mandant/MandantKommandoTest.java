package ch.urinet.archiv.mandant;

import ch.urinet.archiv.ArchivMain;
import ch.urinet.archiv.benutzer.adapter.in.kommando.InhaberEinladenKommando;
import ch.urinet.archiv.mandant.adapter.in.kommando.MandantKommando;
import ch.urinet.archiv.verarbeitung.adapter.in.kommando.EmbeddingKommando;
import io.quarkus.test.junit.main.Launch;
import io.quarkus.test.junit.main.LaunchResult;
import io.quarkus.test.junit.main.QuarkusMainTest;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.util.List;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/** Admin-Kommando {@code archiv mandant anlegen <code>} (ADR-002) über denselben Einstieg wie der Dienst, ohne Server. */
@Tag("start-4")
@QuarkusMainTest
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class MandantKommandoTest {

    /** {@code ArchivMain.main} setzt sie als System-Properties; danach laufende Tests bräuchten den HTTP-Server. */
    @AfterAll
    static void kommandoEinstellungenEntfernen() {
        ArchivMain.KOMMANDO.keySet().forEach(System::clearProperty);
    }

    @Test
    @Order(1)
    @Launch(value = {"mandant", "anlegen", "probe-kommando", "--geschaeftsjahr-ende", "03-31"})
    void anlegen(LaunchResult ergebnis) {
        assertThat(ergebnis.exitCode()).isZero();
        assertThat(ergebnis.getOutput()).contains("Mandant probe-kommando angelegt", "Schema m_probe_kommando",
                "Bucket urinet-archiv-probe-kommando", "Geschäftsjahresende 03-31");
        assertThat(ergebnis.getOutput()).as("Quarkus gestartet").contains("Installed features");
        assertThat(ergebnis.getOutput()).as("kein HTTP-Server, keine Start-Migration")
                .doesNotContain("Listening on: http", "aktive Mandanten migriert");
    }

    @Test
    @Order(2)
    @Launch(value = {"mandant", "pruefen", "probe-kommando", "--json"}, exitCode = 1)
    void pruefenNachAnlageOhneMigration(LaunchResult ergebnis) {
        assertThat(ergebnis.getOutput()).contains("\"pruefpunkte\"", "\"NICHT_PRUEFBAR\"");
        var fehlendePunkte = Pattern.compile("\"name\":\"([^\"]+)\",\"status\":\"FEHLT\"")
                .matcher(ergebnis.getOutput()).results().map(treffer -> treffer.group(1)).toList();
        assertThat(fehlendePunkte).containsExactly("Alarmempfänger");
        assertThat(ergebnis.getOutput()).doesNotContain("Changelog-Protokoll erfolgreich gesperrt",
                "Update summary generated");
    }

    @Test
    @Launch(value = {"mandant", "anlegen", "Ungueltig"}, exitCode = 1)
    void fachlicherFehler(LaunchResult ergebnis) {
        assertThat(ergebnis.getErrorOutput()).contains("UNGUELTIG");
    }

    /** Falscher Aufruf: Exit 2, ohne Quarkus zu starten (keine Migration von {@code db/public}). */
    @Test
    @Launch(value = {"mandant", "foo"}, exitCode = 2)
    void falscherAufruf(LaunchResult ergebnis) {
        assertThat(ergebnis.getErrorOutput()).contains("Aufruf: archiv mandant anlegen");
        assertThat(ergebnis.getOutput()).as("ohne Start").doesNotContain("Installed features", "Liquibase");
    }

    @Test
    @Launch(value = {"mandant", "anlegen", "probe-x", "--name"}, exitCode = 2)
    void optionOhneWert(LaunchResult ergebnis) {
        assertThat(ergebnis.getErrorOutput()).contains("Aufruf: archiv mandant anlegen");
        assertThat(ergebnis.getOutput()).as("ohne Start").doesNotContain("Installed features");
    }

    @Test
    @Launch(value = {"mandant", "pruefen", "UNGUELTIG"}, exitCode = 2)
    void pruefenMitUngueltigemCodeStartetNicht(LaunchResult ergebnis) {
        assertThat(ergebnis.getErrorOutput()).contains("archiv mandant pruefen");
        assertThat(ergebnis.getOutput()).doesNotContain("Installed features");
    }

    @Test
    @Launch(value = {"mandant", "inhaber-einladen", "urinet", "--benutzer", "test.person"}, exitCode = 2)
    void inhaberEinladenOhneOptionenStartetQuarkusNicht(LaunchResult ergebnis) {
        assertThat(ergebnis.getErrorOutput()).contains(InhaberEinladenKommando.AUFRUF);
        assertThat(ergebnis.getOutput()).doesNotContain("Installed features");
    }

    @Test
    @Launch(value = {"unbekannt"}, exitCode = 2)
    void unbekanntesKommando(LaunchResult ergebnis) {
        assertThat(ergebnis.getErrorOutput()).contains("Unbekanntes Kommando")
                .contains("archiv embedding nachberechnen");
        assertThat(ergebnis.getOutput()).as("ohne Start").doesNotContain("Installed features");
    }

    /** Spec 02, Aufgabe 6.3: Ein falscher Aufruf von {@code embedding} endet mit Exit 2, bevor Quarkus startet. */
    @Test
    @Launch(value = {"embedding", "nachberechnen"}, exitCode = 2)
    void embeddingOhneMandant(LaunchResult ergebnis) {
        assertThat(ergebnis.getErrorOutput()).contains(EmbeddingKommando.AUFRUF);
        assertThat(ergebnis.getOutput()).as("ohne Start").doesNotContain("Installed features");
    }

    @Test
    @Launch(value = {"embedding", "nachberechnen", "urinet", "--falsch"}, exitCode = 2)
    void embeddingFalscheOption(LaunchResult ergebnis) {
        assertThat(ergebnis.getErrorOutput()).contains(EmbeddingKommando.AUFRUF);
        assertThat(ergebnis.getOutput()).as("ohne Start").doesNotContain("Installed features");
    }

    @Test
    void vollexportAufrufUndDownloadWerdenVorDemStartGeprueft() {
        assertThat(MandantKommando.gueltig(List.of("export", "vhf-gsk"))).isTrue();
        assertThat(MandantKommando.gueltig(List.of("export", "vhf-gsk", "--download",
                "bc9b7ac8-0ddd-4ab8-9850-27a7f598f0d7"))).isTrue();
        assertThat(MandantKommando.gueltig(List.of("export", ""))).isFalse();
        assertThat(MandantKommando.gueltig(List.of("export", "vhf-gsk", "--download", "ungueltig"))).isFalse();
    }

    @Test
    void abbauIstStandardmaessigTrockenlaufUndVerlangtExpliziteBestaetigung() {
        String exportId = "bc9b7ac8-0ddd-4ab8-9850-27a7f598f0d7";
        assertThat(MandantKommando.abbauLesen(List.of("abbauen", "vhf-gsk", "--nach-export", exportId)))
                .hasValueSatisfying(aufruf -> {
                    assertThat(aufruf.ausfuehren()).isFalse();
                    assertThat(aufruf.bestaetigtUrinet()).isFalse();
                });
        assertThat(MandantKommando.gueltig(List.of("abbauen", "urinet", "--nach-export", exportId,
                "--ausfuehren", "--wer", "fabian", "--grund", "Kundenende", "--bestaetigt-urinet"))).isTrue();
        assertThat(MandantKommando.gueltig(List.of("abbauen", "vhf-gsk", "--nach-export", exportId,
                "--ausfuehren"))).isFalse();
        assertThat(MandantKommando.gueltig(List.of("abbauen", "vhf-gsk", "--nach-export", exportId,
                "--ausfuehren", "--wer", "fabian"))).isFalse();
        assertThat(MandantKommando.gueltig(List.of("abbauen", "vhf-gsk", "--nach-export", exportId,
                "--ausfuehren", "--wer", "", "--grund", "x"))).isFalse();
        assertThat(MandantKommando.gueltig(List.of("abbauen", "vhf-gsk", "--nach-export", exportId,
                "--ausfuehren", "--wer", "a", "--wer", "b", "--grund", "x"))).isFalse();
        assertThat(MandantKommando.abbauLesen(List.of("abbauen", "vhf-gsk", "--nach-export", exportId,
                "--ausfuehren", "--wer", "fabian", "--grund", "Kundenende")))
                .hasValueSatisfying(a -> assertThat(a.anlass()).hasValueSatisfying(l -> {
                    assertThat(l.wer()).isEqualTo("fabian");
                    assertThat(l.grund()).isEqualTo("Kundenende");
                }));
        assertThat(MandantKommando.gueltig(List.of("abbauen", "vhf-gsk", "--nach-export", exportId,
                "--ausfuehren", "--dry-run", "--wer", "a", "--grund", "b"))).isFalse();
        assertThat(MandantKommando.gueltig(List.of("abbauen", "vhf-gsk", "--nach-export", ""))).isFalse();
        assertThat(MandantKommando.gueltig(List.of("abbauen", "vhf-gsk", "--nach-export", exportId,
                "--bestaetigt-urinet"))).isFalse();
    }
}
