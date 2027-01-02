package ch.urinet.archiv.verarbeitung.application;

import ch.urinet.archiv.verarbeitung.domain.AuftragTyp;
import jakarta.enterprise.inject.Instance;
import org.eclipse.microprofile.config.Config;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AuftragHandlerVerzeichnisTest {

    private static final AuftragTyp TYP_VERARBEITEN = new AuftragTyp("VERARBEITEN");
    private static final AuftragTyp TYP_ARCHIVIEREN = new AuftragTyp("ARCHIVIEREN");

    @Test
    void brichtAbWennZeitgrenzeFehlt() {
        assertThatThrownBy(() -> verzeichnis(List.of(handler(TYP_VERARBEITEN)), Map.of()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(AuftragHandlerVerzeichnis.ZEITGRENZE + TYP_VERARBEITEN.wert() + " fehlt");
    }

    @Test
    void brichtAbBeiZeitgrenzeNull() {
        assertThatThrownBy(() -> verzeichnis(List.of(handler(TYP_VERARBEITEN)),
                Map.of(TYP_VERARBEITEN, Duration.ZERO)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(AuftragHandlerVerzeichnis.ZEITGRENZE + TYP_VERARBEITEN.wert()
                        + " muss positiv sein");
    }

    @Test
    void brichtAbBeiNegativerZeitgrenze() {
        assertThatThrownBy(() -> verzeichnis(List.of(handler(TYP_VERARBEITEN)),
                Map.of(TYP_VERARBEITEN, Duration.ofSeconds(-1))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(AuftragHandlerVerzeichnis.ZEITGRENZE + TYP_VERARBEITEN.wert()
                        + " muss positiv sein");
    }

    @Test
    void brichtAbWennEinAuftragstypMehrereHandlerHat() {
        assertThatThrownBy(() -> verzeichnis(List.of(handler(TYP_VERARBEITEN), handler(TYP_VERARBEITEN)),
                Map.of(TYP_VERARBEITEN, Duration.ofSeconds(30))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Mehr als ein Handler")
                .hasMessageContaining(TYP_VERARBEITEN.wert());
    }

    @Test
    void ordnetVerschiedeneHandlerIhrePositivenZeitgrenzenZu() {
        AuftragHandler verarbeiten = handler(TYP_VERARBEITEN);
        AuftragHandler archivieren = handler(TYP_ARCHIVIEREN);
        Duration verarbeitenGrenze = Duration.ofSeconds(30);
        Duration archivierenGrenze = Duration.ofMinutes(2);
        AuftragHandlerVerzeichnis verzeichnis = verzeichnis(List.of(verarbeiten, archivieren),
                Map.of(TYP_VERARBEITEN, verarbeitenGrenze, TYP_ARCHIVIEREN, archivierenGrenze));

        assertThat(verzeichnis.typen()).containsExactlyInAnyOrder(TYP_VERARBEITEN, TYP_ARCHIVIEREN);
        assertThat(verzeichnis.handler(TYP_VERARBEITEN)).isSameAs(verarbeiten);
        assertThat(verzeichnis.handler(TYP_ARCHIVIEREN)).isSameAs(archivieren);
        assertThat(verzeichnis.zeitgrenzen())
                .containsExactlyInAnyOrderEntriesOf(Map.of(
                        TYP_VERARBEITEN, verarbeitenGrenze,
                        TYP_ARCHIVIEREN, archivierenGrenze));
        assertThat(verzeichnis.zeitgrenze(TYP_VERARBEITEN)).isEqualTo(verarbeitenGrenze);
        assertThat(verzeichnis.zeitgrenze(TYP_ARCHIVIEREN)).isEqualTo(archivierenGrenze);
    }

    @Test
    void wirftBeimAbrufEinesNichtRegistriertenTyps() {
        AuftragHandlerVerzeichnis verzeichnis = verzeichnis(List.of(handler(TYP_VERARBEITEN)),
                Map.of(TYP_VERARBEITEN, Duration.ofSeconds(30)));
        AuftragTyp unbekannt = new AuftragTyp("UNBEKANNT");

        assertThatThrownBy(() -> verzeichnis.handler(unbekannt))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Kein Handler")
                .hasMessageContaining(unbekannt.wert());
    }

    private static AuftragHandlerVerzeichnis verzeichnis(List<AuftragHandler> handler,
                                                          Map<AuftragTyp, Duration> zeitgrenzen) {
        @SuppressWarnings("unchecked")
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
                        String name = (String) argumente[0];
                        return zeitgrenzen.entrySet().stream()
                                .filter(eintrag -> (AuftragHandlerVerzeichnis.ZEITGRENZE
                                        + eintrag.getKey().wert()).equals(name))
                                .map(Map.Entry::getValue)
                                .findFirst();
                    }
                    throw new AssertionError("Unerwarteter Config-Aufruf: " + methode.getName());
                });
        return new AuftragHandlerVerzeichnis(alle, config);
    }

    private static AuftragHandler handler(AuftragTyp typ) {
        return new AuftragHandler() {
            @Override
            public AuftragTyp typ() {
                return typ;
            }

            @Override
            public void ausfuehren(Auftrag auftrag) {
                throw new AssertionError("Unerwarteter Auftrag");
            }
        };
    }
}
