package ch.urinet.archiv.startseite.adapter.out.sicherheit;

import ch.urinet.archiv.export.application.Exportrecht;
import ch.urinet.archiv.konfiguration.application.Funktionen;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.domain.Aktion;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rechtematrix;
import ch.urinet.archiv.startseite.application.ElementSichtbarkeit;
import ch.urinet.archiv.startseite.domain.StartseitenElement;
import ch.urinet.archiv.vollstaendigkeit.application.VollstaendigkeitRecht;
import ch.urinet.archiv.wissen.application.Wissensfreischaltung;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.Arrays;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

@ApplicationScoped
public class StartseitenElementSichtbarkeit implements ElementSichtbarkeit {

    private final Predicate<MandantCode> steuerVerfuegbar;
    private final Predicate<MandantCode> wissenVerfuegbar;

    @Inject
    public StartseitenElementSichtbarkeit(Funktionen funktionen, Wissensfreischaltung wissen) {
        this(mandant -> funktionen.steuerVerfuegbar(), wissen::freigeschaltet);
    }

    StartseitenElementSichtbarkeit(Predicate<MandantCode> steuerVerfuegbar,
                                  Predicate<MandantCode> wissenVerfuegbar) {
        this.steuerVerfuegbar = steuerVerfuegbar;
        this.wissenVerfuegbar = wissenVerfuegbar;
    }

    @Override
    public Set<StartseitenElement> sichtbar(Benutzer benutzer, MandantCode mandant) {
        return Arrays.stream(StartseitenElement.values()).filter(element -> !element.entfernt())
                .filter(element -> sichtbar(element, benutzer, mandant))
                .collect(Collectors.toUnmodifiableSet());
    }

    private boolean sichtbar(StartseitenElement element, Benutzer benutzer, MandantCode mandant) {
        return switch (element) {
            case WISSEN -> erlaubt(benutzer, Aktion.A15) && wissenVerfuegbar.test(mandant);
            case WISSEN_ENTWUERFE -> erlaubt(benutzer, Aktion.A17) && wissenVerfuegbar.test(mandant);
            case STEUER -> erlaubt(benutzer, Aktion.A32) && erlaubt(benutzer, Aktion.A2)
                    && steuerVerfuegbar.test(mandant);
            case VOLLSTAENDIGKEIT -> VollstaendigkeitRecht.erlaubt(benutzer.rolle());
            case JAHRESEXPORT -> Exportrecht.erlaubt(benutzer.rolle());
            default -> element.aktion().map(Aktion::valueOf).map(aktion -> erlaubt(benutzer, aktion)).orElse(false);
        };
    }

    private static boolean erlaubt(Benutzer benutzer, Aktion aktion) {
        return Rechtematrix.ergebnis(benutzer.rolle(), aktion).zugaenglich();
    }
}
