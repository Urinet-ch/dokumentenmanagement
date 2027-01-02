package ch.urinet.archiv.verarbeitung.application;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.domain.AuftragTyp;
import ch.urinet.archiv.verarbeitung.domain.Nutzlast;
import jakarta.enterprise.inject.Instance;
import org.eclipse.microprofile.config.Config;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

import static org.assertj.core.api.Assertions.assertThat;

class AuftragAufraeumenTest {

    private static final AuftragTyp TYP = new AuftragTyp("TEST");
    private static final Duration ZEITGRENZE = Duration.ofMinutes(1);

    @Test
    void freigabeMitFalseZaehltNichtUndWeitereAuftraegeWerdenBearbeitet() {
        Auftrag erster = auftrag(1);
        Auftrag zweiter = auftrag(2);
        List<Long> versuchteFreigaben = new ArrayList<>();
        AuftragSchlange schlange = schlange(List.of(new Verwaist(erster, true), new Verwaist(zweiter, true)),
                versuchteFreigaben, auftrag -> auftrag.id() != erster.id());

        assertThat(aufraeumer(schlange).aufraeumen()).isEqualTo(1);
        assertThat(versuchteFreigaben).containsExactly(erster.id(), zweiter.id());
    }

    @Test
    void ausnahmeBeiFreigabeZaehltNichtUndWeitereAuftraegeWerdenBearbeitet() {
        Auftrag erster = auftrag(1);
        Auftrag zweiter = auftrag(2);
        List<Long> versuchteFreigaben = new ArrayList<>();
        AuftragSchlange schlange = schlange(List.of(new Verwaist(erster, true), new Verwaist(zweiter, true)),
                versuchteFreigaben, auftrag -> {
                    if (auftrag.id() == erster.id()) {
                        throw new IllegalStateException("synthetische Freigabeausnahme");
                    }
                    return true;
                });

        assertThat(aufraeumer(schlange).aufraeumen()).isEqualTo(1);
        assertThat(versuchteFreigaben).containsExactly(erster.id(), zweiter.id());
    }

    private static Auftrag auftrag(long id) {
        return new Auftrag(id, new MandantCode("urinet"), TYP, Nutzlast.leer(), 0);
    }

    private static AuftragAufraeumen aufraeumer(AuftragSchlange schlange) {
        return new AuftragAufraeumen(schlange, verzeichnis(), null);
    }

    private static AuftragHandlerVerzeichnis verzeichnis() {
        AuftragHandler handler = new AuftragHandler() {
            @Override
            public AuftragTyp typ() {
                return TYP;
            }

            @Override
            public void ausfuehren(Auftrag auftrag) {
            }
        };
        Instance<AuftragHandler> handlerInstanz = proxy(Instance.class, (proxy, methode, argumente) -> {
            if (methode.getName().equals("iterator")) {
                return List.of(handler).iterator();
            }
            throw new UnsupportedOperationException(methode.getName());
        });
        Config config = proxy(Config.class, (proxy, methode, argumente) -> {
            if (methode.getName().equals("getOptionalValue")) {
                return Optional.of(ZEITGRENZE);
            }
            throw new UnsupportedOperationException(methode.getName());
        });
        return new AuftragHandlerVerzeichnis(handlerInstanz, config);
    }

    private static AuftragSchlange schlange(List<Verwaist> verwaiste, List<Long> versuchteFreigaben,
                                            Predicate<Auftrag> freigabe) {
        return proxy(AuftragSchlange.class, (proxy, methode, argumente) -> switch (methode.getName()) {
            case "verwaiste" -> verwaiste;
            case "verwaistFreigeben" -> {
                Auftrag auftrag = (Auftrag) argumente[0];
                versuchteFreigaben.add(auftrag.id());
                yield freigabe.test(auftrag);
            }
            case "ohneNachbearbeitung" -> List.of();
            default -> throw new UnsupportedOperationException(methode.getName());
        });
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<?> typ, InvocationHandler aufruf) {
        return (T) Proxy.newProxyInstance(typ.getClassLoader(), new Class<?>[]{typ}, aufruf);
    }
}
