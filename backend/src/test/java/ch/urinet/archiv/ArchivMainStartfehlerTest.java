package ch.urinet.archiv;

import io.smallrye.config.ConfigValidationException;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;

import static org.assertj.core.api.Assertions.assertThat;

/** Startfehler auf stderr (SR-B14-08): Klasse der Grundursache, Meldung nur als fester Text aus eigenem Code. */
class ArchivMainStartfehlerTest {

    @Test
    void festeMeldungEigenerAusnahmeBleibt() {
        var fehler = new RuntimeException("Hülle",
                new IllegalArgumentException("archiv.upload.grenzen.* muss positiv sein"));

        assertThat(ArchivMain.startfehler("mandant", fehler)).isEqualTo("Start fehlgeschlagen: "
                + "java.lang.IllegalArgumentException[meldung=\"archiv.upload.grenzen.* muss positiv sein\"]");
    }

    @Test
    void meldungMitLaufzeitwertenBleibtDraussen() {
        String benutzer = String.join("_", "kein", "eigentuemer");
        String pfad = String.join("/", "", "run", "secrets");
        var treiber = new RuntimeException(new SQLException("Anmeldung für Benutzer " + benutzer + " fehlgeschlagen",
                "28P01"));
        var eigene = new IllegalStateException("Secret-Datei fehlt unter " + pfad);

        assertThat(ArchivMain.startfehler("mandant", treiber))
                .isEqualTo("Start fehlgeschlagen: java.sql.SQLException[sqlstate=28P01]");
        assertThat(ArchivMain.startfehler("datenbank", eigene))
                .isEqualTo("Start fehlgeschlagen: java.lang.IllegalStateException");
    }

    @Test
    void alarmNenntNurDenEinfachenKlassennamen() {
        assertThat(ArchivMain.startfehler("alarm", new IllegalStateException("Kontext nicht aktiv")))
                .isEqualTo("Start fehlgeschlagen: IllegalStateException");
    }

    @Test
    void konfigurationsproblemeNurAusDerSecretPruefung() {
        String wert = String.join("-", "geheimer", "wert");
        var pruefung = new ConfigValidationException(new ConfigValidationException.Problem[] {
                new ConfigValidationException.Problem("Eigenschaft x hat den Wert " + wert)});

        assertThat(ArchivMain.startfehler("datenbank", new RuntimeException(pruefung)))
                .isEqualTo("Start fehlgeschlagen: io.smallrye.config.ConfigValidationException");
    }
}
