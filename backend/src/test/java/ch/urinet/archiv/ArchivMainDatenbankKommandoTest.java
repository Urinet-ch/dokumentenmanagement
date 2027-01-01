package ch.urinet.archiv;

import ch.urinet.archiv.dokument.adapter.in.kommando.VolltextNfcKommando;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ArchivMainDatenbankKommandoTest {
    @Test
    void testalarmAufrufPruefen() {
        assertThat(ArchivMain.aufrufPruefen("alarm", "testen", "urinet")).isEmpty();
        assertThat(ArchivMain.aufrufPruefen("alarm", "testen", "../ungueltig")).isPresent();
        assertThat(ArchivMain.aufrufPruefen("alarm", "testen")).isPresent();
        assertThat(ArchivMain.brauchtEigentuemer("alarm", "testen", "urinet")).isFalse();
    }

    @Test
    void datenschluesselKommandoErfordertExpliziteAusfuehrung() {
        assertThat(ArchivMain.aufrufPruefen("datenschluessel", "neu-verschluesseln")).isEmpty();
        assertThat(ArchivMain.aufrufPruefen("datenschluessel", "neu-verschluesseln", "--ausfuehren")).isEmpty();
        assertThat(ArchivMain.aufrufPruefen("datenschluessel", "neu-verschluesseln", "--ausfuehren", "--dry-run"))
                .isPresent();
    }

    @Test
    void eigentuemerpflichtigerFolgeaufrufLoeschtVorherigeEigentuemerloseMarkierung() {
        String eigentuemerlos = "archiv.db.kommando-ohne-eigentuemer";
        String vorher = System.getProperty(eigentuemerlos);
        try {
            ArchivMain.eigentuemerZugangSetzen("manifest", "pruefen", "--mandant", "probe");
            assertThat(System.getProperty(eigentuemerlos)).isEqualTo("true");

            ArchivMain.eigentuemerZugangSetzen("datenbank", "migrieren");

            assertThat(System.getProperty(eigentuemerlos)).isNull();
        } finally {
            if (vorher == null) {
                System.clearProperty(eigentuemerlos);
            } else {
                System.setProperty(eigentuemerlos, vorher);
            }
        }
    }

    @Test
    void migrationCommandWirdVorDemStartGeprueft() {
        assertThat(ArchivMain.aufrufPruefen("datenbank", "migrieren")).isEmpty();
        assertThat(ArchivMain.aufrufPruefen("datenbank")).contains("Aufruf: archiv datenbank migrieren");
    }

    @Test
    void volltextNfcKommandoErfordertEinenGueltigenMandanten() {
        assertThat(ArchivMain.aufrufPruefen("volltext-nfc", "urinet")).isEmpty();
        assertThat(ArchivMain.aufrufPruefen("volltext-nfc", "urinet", "--schreiben")).isEmpty();
        assertThat(ArchivMain.aufrufPruefen("volltext-nfc", "../fremd")).contains(VolltextNfcKommando.AUFRUF);
    }

    @Test
    void betriebskommandosNutzenEigentuemerNurFuerMandantenanlageUndAbbau() {
        for (String[] kommando : new String[][]{
                {"token", "erstellen", "probe", "test", "import"},
                {"mail", "einrichten", "probe", "imap.example.invalid", "993", "test", "test@example.invalid"},
                {"mail", "abschalten", "probe"},
                {"embedding", "nachberechnen", "probe"},
                {"mandant", "wissen", "probe", "ein"},
                {"mandant", "inhaber-einladen", "probe", "--benutzer", "test", "--email", "test@example.invalid",
                        "--vorname", "Test", "--nachname", "Benutzer", "--wer", "betreiber"},
                {"mandant", "benutzer-sperren", "probe"},
                {"mandant", "export", "probe"},
                {"mandant", "konfiguration", "exportieren", "probe"},
                {"mandant", "konfiguration", "einspielen", "probe", "/tmp/konfiguration.json",
                        "--wer", "betreiber", "--grund", "Test"},
                {"benutzer", "abgleichen", "probe", "--pruefen"},
                {"benutzer", "inhaber-uebernehmen", "probe", "--benutzer", "11111111-1111-4111-8111-111111111111",
                        "--wer", "22222222-2222-4222-8222-222222222222"},
                {"webseite", "schluessel", "erstellen", "probe", "testseite", "erfassung"},
                {"alte-links", "importieren", "links.csv", "--mandant", "probe"},
                {"manifest", "pruefen", "2026-01-01", "--mandant", "probe"},
                {"manifest", "pruefen", "2026-01-01", "--mandant", "probe", "--ohne-datenbank"},
                {"sicherung", "inventar", "--mandant", "probe"},
                {"volltext-nfc", "probe"},
                {"volltext-nfc", "probe", "--schreiben"},
        }) {
            assertThat(ArchivMain.brauchtEigentuemer(kommando))
                    .as(String.join(" ", kommando)).isFalse();
        }

        assertThat(ArchivMain.brauchtEigentuemer("mandant", "anlegen", "probe")).isTrue();
        assertThat(ArchivMain.brauchtEigentuemer("mandant", "abbauen", "probe", "--dry-run")).isTrue();
        assertThat(ArchivMain.brauchtEigentuemer("datenbank", "migrieren")).isTrue();
    }
}
