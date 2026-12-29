package ch.urinet.archiv.protokoll;

import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.application.BenutzerVerzeichnis;
import ch.urinet.archiv.protokoll.domain.VerzeichnisEintrag.Anlass;
import io.agroal.api.AgroalDataSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Die Sammelabfrage der Anzeigenamen liefert dieselben Werte wie die Einzelabfrage. */
@QuarkusTest
class JdbcBenutzerVerzeichnisTest {

    private static final MandantCode URINET = new MandantCode("urinet");
    private static final MandantCode VHF_GSK = new MandantCode("vhf-gsk");

    @Inject BenutzerVerzeichnis verzeichnis;
    @Inject MandantProvisionierung provisionierung;
    @Inject AgroalDataSource datenquelle;

    @Test
    void sammelabfrageLiefertDieselbenNamenWieDieEinzelabfrage() throws Exception {
        for (MandantCode mandant : List.of(URINET, VHF_GSK)) {
            try (Connection verbindung = datenquelle.getConnection();
                 PreparedStatement abfrage = verbindung.prepareStatement(
                         "select 1 from public.mandant where code = ?")) {
                abfrage.setString(1, mandant.wert());
                try (var zeile = abfrage.executeQuery()) {
                    if (!zeile.next()) {
                        provisionierung.anlegen(mandant.wert(), null, null);
                    }
                }
            }
        }
        String umbenannt = UUID.randomUUID().toString();
        String zweite = UUID.randomUUID().toString();
        String zuletztOhneNamen = UUID.randomUUID().toString();
        String nurImAnderen = UUID.randomUUID().toString();
        String unbekannt = UUID.randomUUID().toString();
        Set<String> alle = Set.of(umbenannt, zweite, zuletztOhneNamen, nurImAnderen, unbekannt);
        // Das Verzeichnis lässt kein Löschen zu; die Testzeilen verschwinden mit dem Zurückrollen
        QuarkusTransaction.begin();
        try {
            einfuegen(URINET, umbenannt, "Alter Name");
            einfuegen(URINET, zweite, "Zweite Person");
            einfuegen(URINET, umbenannt, "Neuer Name");
            einfuegen(URINET, zuletztOhneNamen, "Früherer Name");
            einfuegen(URINET, zuletztOhneNamen, null);
            einfuegen(VHF_GSK, umbenannt, "Name im anderen Mandanten");
            einfuegen(VHF_GSK, nurImAnderen, "Fremde Person");

            assertThat(verzeichnis.anzeigenamen(Optional.of(URINET), alle))
                    .isEqualTo(Map.of(umbenannt, "Neuer Name", zweite, "Zweite Person"));
            assertThat(verzeichnis.anzeigenamen(Optional.of(VHF_GSK), alle))
                    .isEqualTo(Map.of(umbenannt, "Name im anderen Mandanten", nurImAnderen, "Fremde Person"));
            for (MandantCode mandant : List.of(URINET, VHF_GSK)) {
                var gemeinsam = verzeichnis.anzeigenamen(Optional.of(mandant), alle);
                alle.forEach(kennung -> assertThat(Optional.ofNullable(gemeinsam.get(kennung)))
                        .isEqualTo(verzeichnis.anzeigename(Optional.of(mandant), kennung)));
            }
            assertThat(verzeichnis.anzeigenamen(Optional.of(URINET), Set.of())).isEmpty();
        } finally {
            QuarkusTransaction.rollback();
        }
    }

    private void einfuegen(MandantCode mandant, String benutzer, String name) {
        verzeichnis.einfuegen(Optional.of(mandant), new BenutzerVerzeichnis.Neu(benutzer, Optional.ofNullable(name),
                Optional.empty(), Optional.empty(), false, Anlass.AKTION, Optional.empty()));
    }
}
