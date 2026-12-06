package ch.urinet.archiv.startseite.adapter.out.sicherheit;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.startseite.domain.StartseitenElement;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static ch.urinet.archiv.startseite.domain.StartseitenElement.*;
import static org.assertj.core.api.Assertions.assertThat;

class StartseitenElementSichtbarkeitTest {

    private static final MandantCode MANDANT = new MandantCode("urinet");
    private static final Map<Rolle, Set<StartseitenElement>> GRUNDLAGEN = Map.of(
            Rolle.INHABER, Set.of(EINGANGSKORB, ERFASSEN, SUCHE, CHAT, TRENNBLAETTER, STAPEL, KONTAKTE,
                    IMPORTE, VOLLSTAENDIGKEIT, JAHRESEXPORT, VERWALTUNG_EINSTELLUNGEN, VERWALTUNG_BENUTZER,
                    VERWALTUNG_DOKUMENTARTEN, VERWALTUNG_PROTOKOLL, CHAT_AUSWERTUNG, VERWALTUNG_API_TOKENS, QUELLEN),
            Rolle.MITARBEITER, Set.of(EINGANGSKORB, ERFASSEN, SUCHE, CHAT, TRENNBLAETTER),
            Rolle.TREUHAENDER, Set.of(EINGANGSKORB, SUCHE, CHAT, STAPEL, VOLLSTAENDIGKEIT, JAHRESEXPORT, QUELLEN),
            Rolle.GESCHAEFTSSTELLE, Set.of(EINGANGSKORB, ERFASSEN, SUCHE, CHAT, TRENNBLAETTER, STAPEL,
                    KONTAKTE, VOLLSTAENDIGKEIT, QUELLEN));
    private static final Map<Rolle, Set<StartseitenElement>> WISSEN_AKTIV = Map.of(
            Rolle.INHABER, Set.of(WISSEN, WISSEN_ENTWUERFE),
            Rolle.MITARBEITER, Set.of(WISSEN),
            Rolle.TREUHAENDER, Set.of(WISSEN),
            Rolle.GESCHAEFTSSTELLE, Set.of(WISSEN, WISSEN_ENTWUERFE));
    private static final Map<Rolle, Set<StartseitenElement>> STEUER_AKTIV = Map.of(
            Rolle.INHABER, Set.of(STEUER), Rolle.MITARBEITER, Set.of(),
            Rolle.TREUHAENDER, Set.of(), Rolle.GESCHAEFTSSTELLE, Set.of());

    @Test
    void sichtbarkeitFolgtFesterTabelleFuerAlleRollenUndSchalter() {
        for (Rolle rolle : Rolle.values()) {
            for (boolean wissen : new boolean[] {false, true}) {
                for (boolean steuer : new boolean[] {false, true}) {
                    Set<StartseitenElement> erwartet = new HashSet<>(GRUNDLAGEN.get(rolle));
                    if (wissen) {
                        erwartet.addAll(WISSEN_AKTIV.get(rolle));
                    }
                    if (steuer) {
                        erwartet.addAll(STEUER_AKTIV.get(rolle));
                    }
                    Set<StartseitenElement> sichtbar = new StartseitenElementSichtbarkeit(m -> steuer, m -> wissen)
                            .sichtbar(new Benutzer("test", rolle), MANDANT);
                    assertThat(sichtbar).as("%s, wissen=%s, steuer=%s", rolle, wissen, steuer)
                            .containsExactlyInAnyOrderElementsOf(erwartet);
                }
            }
        }
    }
}
