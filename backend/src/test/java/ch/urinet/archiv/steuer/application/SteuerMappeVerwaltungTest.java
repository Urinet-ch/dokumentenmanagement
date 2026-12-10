package ch.urinet.archiv.steuer.application;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.dokumentart.domain.Vertraulichkeit;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.steuer.domain.SteuerKategorie;
import ch.urinet.archiv.steuerunterlagen.domain.SteuerAktion;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.util.List;
import java.util.UUID;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SteuerMappeVerwaltungTest {
    @Test
    void steuerfunktionSchaltetAlleMappenoperationenUnabhaengigVonFinanzarten() {
        AtomicBoolean aktiv = new AtomicBoolean(false);
        AtomicBoolean abgefragt = new AtomicBoolean(false);
        SteuerkategorienAbfrage kategorien = new SteuerkategorienAbfrage() {
            @Override
            public boolean steuerfunktionAktiv() {
                return aktiv.get();
            }

            @Override
            public List<SteuerKategorie> aktiveKategorien() {
                throw new AssertionError("Unerwartete Kategorienabfrage");
            }

            @Override
            public Optional<SteuerKategorie> aktiveKategorie(String code) {
                return Optional.empty();
            }

            @Override
            public Optional<Vertraulichkeit> mindestVertraulichkeit(String code) {
                return Optional.empty();
            }
        };
        SteuerMappeRepository repository = (SteuerMappeRepository) java.lang.reflect.Proxy.newProxyInstance(
                SteuerMappeRepository.class.getClassLoader(), new Class<?>[]{SteuerMappeRepository.class},
                (proxy, methode, argumente) -> {
                    if (methode.getName().equals("laden")) {
                        abgefragt.set(true);
                        return Optional.empty();
                    }
                    throw new AssertionError("Unerwarteter Repositoryaufruf: " + methode.getName());
                });
        SteuerMappeVerwaltung verwaltung =
                new SteuerMappeVerwaltung(repository, (aktion, jahr) -> { }, kategorien, null, Clock.systemUTC());
        Benutzer benutzer = new Benutzer("synthetisch", Rolle.INHABER);
        UUID id = UUID.randomUUID();

        assertThatThrownBy(() -> verwaltung.anfordern(benutzer, 2026)).isInstanceOf(FachFehler.class);
        assertThatThrownBy(() -> verwaltung.status(benutzer, 2026, id)).isInstanceOf(FachFehler.class);
        assertThatThrownBy(() -> verwaltung.download(benutzer, 2026, id)).isInstanceOf(FachFehler.class);
        assertThat(abgefragt).isFalse();
        aktiv.set(true);
        assertThatThrownBy(() -> verwaltung.status(benutzer, 2026, id)).isInstanceOf(FachFehler.class);
        assertThat(abgefragt).isTrue();
    }

    @Test
    void jedeOperationPrueftDenKanonischenSichtfilterVorDemZugriff() {
        AtomicInteger aufrufe = new AtomicInteger();
        SteuerSichtfilter filter = (aktion, jahr) -> {
            assertThat(aktion).isEqualTo(SteuerAktion.A34);
            assertThat(jahr).isEqualTo(2026);
            aufrufe.incrementAndGet();
            throw new FachFehler(Fehlercode.NICHT_ERLAUBT);
        };
        SteuerMappeVerwaltung verwaltung = new SteuerMappeVerwaltung(null, filter, null, null, Clock.systemUTC());
        Benutzer benutzer = new Benutzer("synthetisch", Rolle.INHABER);
        UUID id = UUID.randomUUID();

        assertThatThrownBy(() -> verwaltung.anfordern(benutzer, 2026)).isInstanceOf(FachFehler.class);
        assertThatThrownBy(() -> verwaltung.status(benutzer, 2026, id)).isInstanceOf(FachFehler.class);
        assertThatThrownBy(() -> verwaltung.download(benutzer, 2026, id)).isInstanceOf(FachFehler.class);
        assertThat(aufrufe).hasValue(3);
    }
}
