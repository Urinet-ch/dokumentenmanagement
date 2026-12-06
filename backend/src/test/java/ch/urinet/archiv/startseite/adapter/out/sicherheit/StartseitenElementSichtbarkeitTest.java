package ch.urinet.archiv.startseite.adapter.out.sicherheit;

import ch.urinet.archiv.export.application.Exportrecht;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.domain.Aktion;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rechtematrix;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.startseite.domain.StartseitenElement;
import ch.urinet.archiv.vollstaendigkeit.application.VollstaendigkeitRecht;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class StartseitenElementSichtbarkeitTest {

    private static final MandantCode MANDANT = new MandantCode("urinet");

    @Test
    void sichtbarkeitFolgtRollenUndFunktionsschaltern() {
        for (Rolle rolle : Rolle.values()) {
            Benutzer benutzer = new Benutzer("sub", rolle);
            for (boolean wissen : new boolean[] {false, true}) {
                for (boolean steuer : new boolean[] {false, true}) {
                    Set<StartseitenElement> sichtbar =
                            new StartseitenElementSichtbarkeit(m -> steuer, m -> wissen).sichtbar(benutzer, MANDANT);
                    for (StartseitenElement element : StartseitenElement.katalog()) {
                        assertThat(sichtbar.contains(element))
                                .as("%s, wissen=%s, steuer=%s", element.id(), wissen, steuer)
                                .isEqualTo(erwartet(element, rolle, wissen, steuer));
                    }
                    assertThat(sichtbar).containsAll(
                            ch.urinet.archiv.startseite.domain.StandardFavoriten.fuer(rolle.name()));
                }
            }
        }
    }

    private static boolean erwartet(StartseitenElement element, Rolle rolle, boolean wissen, boolean steuer) {
        return switch (element) {
            case WISSEN -> wissen && erlaubt(rolle, Aktion.A15);
            case WISSEN_ENTWUERFE -> wissen && erlaubt(rolle, Aktion.A17);
            case STEUER -> steuer && erlaubt(rolle, Aktion.A32) && erlaubt(rolle, Aktion.A2);
            case VOLLSTAENDIGKEIT -> VollstaendigkeitRecht.erlaubt(rolle);
            case JAHRESEXPORT -> Exportrecht.erlaubt(rolle);
            default -> element.aktion().map(Aktion::valueOf).map(aktion -> erlaubt(rolle, aktion)).orElse(false);
        };
    }

    private static boolean erlaubt(Rolle rolle, Aktion aktion) {
        return Rechtematrix.ergebnis(rolle, aktion).zugaenglich();
    }
}
