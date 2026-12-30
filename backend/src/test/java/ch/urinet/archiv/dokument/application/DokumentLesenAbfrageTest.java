package ch.urinet.archiv.dokument.application;

import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class DokumentLesenAbfrageTest {

    @Test
    void eingangskorbLaesstGueltigeSeitengrenzenZu() {
        AtomicReference<Object[]> argumente = new AtomicReference<>();
        DokumentRepository repository = (DokumentRepository) Proxy.newProxyInstance(
                DokumentRepository.class.getClassLoader(), new Class<?>[]{DokumentRepository.class},
                (proxy, methode, args) -> {
                    if (methode.getName().equals("eingangskorb")) {
                        argumente.set(args);
                    }
                    return null;
                });
        DokumentLesen lesen = new DokumentLesen(repository, null, null, null, null, BigDecimal.ONE,
                null, null, null);

        lesen.eingangskorb(new Benutzer("synthetisch", Rolle.INHABER), 0, 1);

        assertThat(argumente.get()).isNotNull();
        assertThat(argumente.get()[1]).isEqualTo(0);
        assertThat(argumente.get()[2]).isEqualTo(1);

        lesen.eingangskorb(new Benutzer("synthetisch", Rolle.INHABER), 0, DokumentLesen.GROESSE_MAX);
        assertThat(argumente.get()[2]).isEqualTo(DokumentLesen.GROESSE_MAX);
    }

    @Test
    void eingangskorbLaesstGroessteNichtUeberlaufendeSeiteZu() {
        AtomicReference<Object[]> argumente = new AtomicReference<>();
        DokumentRepository repository = (DokumentRepository) Proxy.newProxyInstance(
                DokumentRepository.class.getClassLoader(), new Class<?>[]{DokumentRepository.class},
                (proxy, methode, args) -> {
                    if (methode.getName().equals("eingangskorb")) {
                        argumente.set(args);
                    }
                    return null;
                });
        DokumentLesen lesen = new DokumentLesen(repository, null, null, null, null, BigDecimal.ONE,
                null, null, null);
        int seite = (Integer.MAX_VALUE - DokumentLesen.GROESSE_MAX) / DokumentLesen.GROESSE_MAX;

        lesen.eingangskorb(new Benutzer("synthetisch", Rolle.INHABER), seite, DokumentLesen.GROESSE_MAX);

        assertThat(argumente.get()[1]).isEqualTo(seite);
    }
}
