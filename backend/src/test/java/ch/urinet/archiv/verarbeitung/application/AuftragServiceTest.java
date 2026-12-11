package ch.urinet.archiv.verarbeitung.application;

import ch.urinet.archiv.mandant.application.MandantAusAnmeldung;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.domain.AuftragTyp;
import ch.urinet.archiv.verarbeitung.domain.Nutzlast;
import jakarta.enterprise.inject.Instance;
import org.eclipse.microprofile.config.Config;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AuftragServiceTest {

    private static final MandantCode URINET = new MandantCode("urinet");
    private static final MandantCode VHF_GSK = new MandantCode("vhf-gsk");
    private static final AuftragTyp TYP = new AuftragTyp("VERARBEITEN");
    private static final Nutzlast NUTZLAST = new Nutzlast(Map.of("probe", 1));

    @Test
    void reihtNurTypenMitHandlerImMandantenkontextEin() {
        List<Object[]> eingefuegt = new java.util.ArrayList<>();
        AuftragSchlange schlange = schlange(eingefuegt);
        AuftragService service = service(schlange, Set.of(TYP), Optional.of(URINET),
                new MandantAusAnmeldung.Anonym());

        assertThat(service.hatHandler(TYP)).isTrue();
        assertThat(service.einreihen(TYP, NUTZLAST)).isEqualTo(42L);
        assertThat(eingefuegt).hasSize(1);
        assertThat(eingefuegt.getFirst()).containsExactly(URINET, TYP, NUTZLAST);

        assertThatThrownBy(() -> service.einreihen(new AuftragTyp("UNBEKANNT"), NUTZLAST))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Kein Handler");
        assertThat(eingefuegt).hasSize(1);
    }

    @Test
    void lehntFehlendenOderWiderspruechlichenMandantenAbBevorEinAuftragEingefuegtWird() {
        List<Object[]> eingefuegt = new java.util.ArrayList<>();
        AuftragService ohneMandant = service(schlange(eingefuegt), Set.of(TYP), Optional.empty(),
                new MandantAusAnmeldung.Anonym());
        AuftragService widerspruch = service(schlange(eingefuegt), Set.of(TYP), Optional.of(URINET),
                new MandantAusAnmeldung.Gueltig(VHF_GSK));

        assertThatThrownBy(() -> ohneMandant.einreihen(TYP, NUTZLAST))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ohne Mandant");
        assertThatThrownBy(() -> widerspruch.einreihen(TYP, NUTZLAST))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("widerspricht");

        assertThat(eingefuegt).isEmpty();
    }

    private static AuftragService service(AuftragSchlange schlange, Set<AuftragTyp> typen,
                                          Optional<MandantCode> kontext, MandantAusAnmeldung.Ergebnis anmeldung) {
        MandantKontext mandantKontext = new MandantKontext(null, null, null) {
            @Override
            public Optional<MandantCode> aktuell() {
                return kontext;
            }
        };
        MandantAusAnmeldung mandantAusAnmeldung = () -> anmeldung;
        return new AuftragService(schlange, verzeichnis(typen), mandantKontext, mandantAusAnmeldung);
    }

    private static AuftragSchlange schlange(List<Object[]> eingefuegt) {
        return (AuftragSchlange) Proxy.newProxyInstance(AuftragSchlange.class.getClassLoader(),
                new Class<?>[]{AuftragSchlange.class}, (proxy, methode, argumente) -> {
                    if (methode.getName().equals("einfuegen")) {
                        eingefuegt.add(argumente);
                        return 42L;
                    }
                    throw new AssertionError("Unerwarteter Aufruf: " + methode.getName());
                });
    }

    @SuppressWarnings("unchecked")
    private static AuftragHandlerVerzeichnis verzeichnis(Set<AuftragTyp> typen) {
        List<AuftragHandler> handler = typen.stream().<AuftragHandler>map(typ -> new AuftragHandler() {
            @Override
            public AuftragTyp typ() {
                return typ;
            }

            @Override
            public void ausfuehren(Auftrag auftrag) {
                throw new AssertionError("Unerwarteter Auftrag");
            }
        }).toList();
        Instance<AuftragHandler> alle = (Instance<AuftragHandler>) Proxy.newProxyInstance(
                Instance.class.getClassLoader(), new Class<?>[]{Instance.class}, (proxy, methode, argumente) -> {
                    if (methode.getName().equals("iterator")) {
                        return handler.iterator();
                    }
                    throw new AssertionError("Unerwarteter Instance-Aufruf: " + methode.getName());
                });
        Config config = (Config) Proxy.newProxyInstance(Config.class.getClassLoader(), new Class<?>[]{Config.class},
                (proxy, methode, argumente) -> {
                    if (methode.getName().equals("getOptionalValue")) {
                        return Optional.of(Duration.ofSeconds(30));
                    }
                    throw new AssertionError("Unerwarteter Config-Aufruf: " + methode.getName());
                });
        return new AuftragHandlerVerzeichnis(alle, config);
    }
}
