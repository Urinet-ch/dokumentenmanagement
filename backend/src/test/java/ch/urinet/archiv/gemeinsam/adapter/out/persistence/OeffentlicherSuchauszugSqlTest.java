package ch.urinet.archiv.gemeinsam.adapter.out.persistence;

import io.agroal.api.AgroalDataSource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;

import static org.assertj.core.api.Assertions.assertThat;

/** Der öffentliche Auszug gegen das echte {@code ts_headline} (Spec 13, SR-B7-12); alle Texte sind synthetisch. */
@QuarkusTest
class OeffentlicherSuchauszugSqlTest {

    @Inject
    AgroalDataSource datenbank;

    @Test
    void trenntZweiFragmenteSichtbar() throws SQLException {
        String text = "Seilbahn eins zwei drei vier fünf sechs sieben. " + "Füllwort ".repeat(80)
                + "acht neun zehn elf zwölf dreizehn vierzehn Seilbahn.";

        String auszug = suchauszug(text);

        assertThat(auszug.split(" … ", -1)).hasSize(2).allSatisfy(teil -> assertThat(teil).contains("Seilbahn"));
        assertThat(auszug).doesNotContain("\u0002", "\u0003", "\u001f");
    }

    @Test
    void haeltAbstandZwischenFragmentenAuchOhneTrennzeichenImQuelltext() throws SQLException {
        String text = "Seilbahn:" + "Füllwort ".repeat(80) + "Seilbahn";

        assertThat(suchauszug(text)).containsPattern("Füllwort\\s+…\\s+Füllwort");
    }

    @Test
    void einFragmentBleibtOhneTrenner() throws SQLException {
        assertThat(suchauszug("Die Seilbahn\nfährt.")).isEqualTo("Seilbahn fährt");
    }

    @Test
    void ohneVolltextBleibtDerAuszugLeer() throws SQLException {
        assertThat(suchauszug(null)).isEmpty();
    }

    @Test
    void trefferNachDemBegrenztenVolltextPraefixBleibenUnsichtbar() throws SQLException {
        String volltext = "Füllwort ".repeat(2_500) + "SpätTreffer";

        assertThat(suchauszug(volltext, "SpätTreffer")).doesNotContain("SpätTreffer");
    }

    @Test
    void trefferKnappVorDerVolltextgrenzeBleibtSichtbar() throws SQLException {
        String volltext = "Füllwort ".repeat(2_220) + "Grenztreffer ";

        assertThat(suchauszug(volltext, "Grenztreffer")).contains("Grenztreffer");
    }

    private String suchauszug(String volltext) throws SQLException {
        return suchauszug(volltext, "Seilbahn");
    }

    private String suchauszug(String volltext, String begriff) throws SQLException {
        String ausdruck = OeffentlicherSuchauszugSql.suchauszug("d", 20_000, 2, 20, 8)
                .replace(":begriff", "?");
        try (var verbindung = datenbank.getConnection();
             var abfrage = verbindung.prepareStatement(
                     "select " + ausdruck + " from (select cast(? as text) as volltext) d")) {
            abfrage.setString(1, begriff);
            abfrage.setString(2, volltext);
            try (var zeilen = abfrage.executeQuery()) {
                assertThat(zeilen.next()).isTrue();
                return zeilen.getString(1);
            }
        }
    }
}
