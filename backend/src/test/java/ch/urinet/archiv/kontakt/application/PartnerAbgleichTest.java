package ch.urinet.archiv.kontakt.application;

import ch.urinet.archiv.kontakt.domain.AbgleichErgebnis;
import ch.urinet.archiv.kontakt.domain.Merkmal;
import ch.urinet.archiv.kontakt.domain.PartnerAngaben;
import ch.urinet.archiv.kontakt.domain.PartnerKandidat;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class PartnerAbgleichTest {

    private static final BigDecimal SCHWELLE = new BigDecimal("0.6");
    private static final UUID KONTAKT_ID = UUID.fromString("00000000-0000-0000-0000-00000000000a");

    @Test
    void uebergibtNormalisierteMerkmaleAnRegister() {
        RegisterAttrappe register = new RegisterAttrappe();

        AbgleichErgebnis ergebnis = abgleich(register).abgleichen(new PartnerAngaben(
                "\u00a0Alpen   & Garage AG\u00a0", " \tSekretariat@SC.test \u00a0",
                "che-100.200.300 MWST", " ch93 0076 2011 6238 5295 7 "));

        assertThat(ergebnis).isEqualTo(new AbgleichErgebnis.NeuerPartner());
        assertThat(register.exakteAbfragen).containsExactly(
                new Abfrage(Merkmal.EMAIL, "sekretariat@sc.test"),
                new Abfrage(Merkmal.UID, "CHE100200300"),
                new Abfrage(Merkmal.IBAN, "CH9300762011623852957"));
        assertThat(register.name).isEqualTo("alpen und garage");
    }

    @Test
    void leereMerkmaleWerdenNichtAnRegisterUebergeben() {
        RegisterAttrappe register = new RegisterAttrappe();

        AbgleichErgebnis ergebnis = abgleich(register).abgleichen(new PartnerAngaben(" \t\u00a0 ", null, "", " "));

        assertThat(ergebnis).isEqualTo(new AbgleichErgebnis.NeuerPartner());
        assertThat(register.exakteAbfragen).isEmpty();
        assertThat(register.aehnlichkeitAufgerufen).isFalse();
    }

    @Test
    void exakterTrefferVerknuepftKontaktOhneAehnlichkeitssuche() {
        RegisterAttrappe register = new RegisterAttrappe();
        register.treffer.put(Merkmal.EMAIL, Set.of(KONTAKT_ID));

        AbgleichErgebnis ergebnis = abgleich(register).abgleichen(
                new PartnerAngaben("anderer Name", "probe@beispiel.test", null, null));

        assertThat(ergebnis).isEqualTo(new AbgleichErgebnis.Verknuepft(KONTAKT_ID, Merkmal.EMAIL));
        assertThat(register.aehnlichkeitAufgerufen).isFalse();
    }

    @Test
    void ohneExaktenTrefferWirdAehnlichkeitssucheVerwendet() {
        RegisterAttrappe register = new RegisterAttrappe();
        register.kandidaten = List.of(new PartnerKandidat(KONTAKT_ID, new BigDecimal("0.8")));

        AbgleichErgebnis ergebnis = abgleich(register).abgleichen(
                new PartnerAngaben("  Alpen Garage GmbH ", null, null, null));

        assertThat(ergebnis).isEqualTo(new AbgleichErgebnis.Verknuepft(KONTAKT_ID, Merkmal.NAME));
        assertThat(register.aehnlichkeitAufgerufen).isTrue();
        assertThat(register.name).isEqualTo("alpen garage");
        assertThat(register.untergrenze).isEqualByComparingTo("0.5");
        assertThat(register.anzahl).isEqualTo(2);
    }

    private static PartnerAbgleich abgleich(RegisterAttrappe register) {
        return new PartnerAbgleich(register.port(), SCHWELLE);
    }

    private record Abfrage(Merkmal merkmal, String wert) {
    }

    private static final class RegisterAttrappe implements InvocationHandler {

        private final List<Abfrage> exakteAbfragen = new ArrayList<>();
        private final Map<Merkmal, Set<UUID>> treffer = new EnumMap<>(Merkmal.class);
        private List<PartnerKandidat> kandidaten = List.of();
        private String name;
        private BigDecimal untergrenze;
        private int anzahl;
        private boolean aehnlichkeitAufgerufen;

        private KontaktRegister port() {
            return (KontaktRegister) Proxy.newProxyInstance(KontaktRegister.class.getClassLoader(),
                    new Class<?>[]{KontaktRegister.class}, this);
        }

        @Override
        public Object invoke(Object proxy, Method methode, Object[] argumente) {
            return switch (methode.getName()) {
                case "mitEmail" -> exakt(Merkmal.EMAIL, argumente);
                case "mitUid" -> exakt(Merkmal.UID, argumente);
                case "mitIban" -> exakt(Merkmal.IBAN, argumente);
                case "aehnlichste" -> aehnliche(argumente);
                default -> throw new AssertionError("Unerwarteter Registeraufruf: " + methode.getName());
            };
        }

        private Set<UUID> exakt(Merkmal merkmal, Object[] argumente) {
            String wert = (String) argumente[0];
            exakteAbfragen.add(new Abfrage(merkmal, wert));
            return treffer.getOrDefault(merkmal, Set.of());
        }

        private List<PartnerKandidat> aehnliche(Object[] argumente) {
            aehnlichkeitAufgerufen = true;
            name = (String) argumente[0];
            untergrenze = (BigDecimal) argumente[1];
            anzahl = (int) argumente[2];
            return kandidaten;
        }
    }
}
