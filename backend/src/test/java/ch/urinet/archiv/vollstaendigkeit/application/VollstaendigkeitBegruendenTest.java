package ch.urinet.archiv.vollstaendigkeit.application;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import ch.urinet.archiv.vollstaendigkeit.adapter.out.crypto.HmacVollstaendigkeitIdentitaet;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class VollstaendigkeitBegruendenTest {
    private static final MandantCode MANDANT = new MandantCode("urinet");
    private static final Sichtregel SICHT = Sichtregel.fuer(new Benutzer("testbenutzer", Rolle.INHABER));

    @Test
    void nurVorhandeneLueckenMitTextBegruendenUndZurueckziehen() {
        var speicher = new Speicher();
        var bericht = new VollstaendigkeitBericht(null, null, null, null,
                new HmacVollstaendigkeitIdentitaet()) {
            @Override
            public VollstaendigkeitBerichtDaten erstellen(MandantCode mandant, int jahr, Sichtregel sicht) {
                return new VollstaendigkeitBerichtDaten(jahr, new VollstaendigkeitBestand.Stand(0, 0, true, 0),
                        false, false, List.of(new VollstaendigkeitBerichtDaten.Kategorie("regel", "ART",
                        List.of(new VollstaendigkeitBerichtDaten.Luecke("schluessel", null, "01", null)))));
            }
        };
        var dienst = new VollstaendigkeitBegruenden(bericht, speicher);

        assertThatThrownBy(() -> dienst.anlegen(MANDANT, SICHT, "regel", 2026, "schluessel", " "))
                .isInstanceOf(FachFehler.class).hasMessage(Fehlercode.ANFRAGE_UNGUELTIG.name());
        assertThatThrownBy(() -> dienst.anlegen(MANDANT, SICHT, "andere", 2026, "schluessel", "Grund"))
                .isInstanceOf(FachFehler.class).hasMessage(Fehlercode.NICHT_GEFUNDEN.name());
        assertThatThrownBy(() -> dienst.anlegen(MANDANT, SICHT, "regel", 2026, "andere", "Grund"))
                .isInstanceOf(FachFehler.class).hasMessage(Fehlercode.NICHT_GEFUNDEN.name());
        assertThat(speicher.aktiv).isNull();
        dienst.anlegen(MANDANT, SICHT, "regel", 2026, "schluessel", "Grund");
        assertThat(speicher.aktiv).isEqualTo(new VollstaendigkeitBegruendungen.Schluessel("regel", 2026, "schluessel"));
        assertThat(speicher.benutzer).isEqualTo("testbenutzer");
        assertThatThrownBy(() -> dienst.anlegen(MANDANT, SICHT, "regel", 2026, "schluessel", "Grund"))
                .isInstanceOf(FachFehler.class).hasMessage(Fehlercode.STATUS_KONFLIKT.name());
        dienst.zurueckziehen("regel", 2026, "schluessel");
        assertThat(speicher.aktiv).isNull();
        assertThatThrownBy(() -> dienst.zurueckziehen("regel", 2026, "schluessel"))
                .isInstanceOf(FachFehler.class).hasMessage(Fehlercode.NICHT_GEFUNDEN.name());
    }

    private static class Speicher implements VollstaendigkeitBegruendungen {
        private Schluessel aktiv;
        private String benutzer;

        @Override
        public List<Eintrag> aktive(int jahr) {
            return List.of();
        }

        @Override
        public boolean anlegen(Schluessel schluessel, String text, String wer) {
            if (aktiv != null) {
                return false;
            }
            aktiv = schluessel;
            benutzer = wer;
            return true;
        }

        @Override
        public boolean zurueckziehen(Schluessel schluessel) {
            if (!schluessel.equals(aktiv)) {
                return false;
            }
            aktiv = null;
            return true;
        }
    }
}
