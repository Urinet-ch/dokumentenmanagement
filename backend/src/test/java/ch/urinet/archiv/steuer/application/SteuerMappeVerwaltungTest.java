package ch.urinet.archiv.steuer.application;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.dokumentart.domain.Vertraulichkeit;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.sicherheit.application.Berechtigung;
import ch.urinet.archiv.steuer.domain.SteuerMappe;
import ch.urinet.archiv.steuer.domain.SteuerMappeStatus;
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
    void abrufeMitSteuerjahrPruefenRolleUndSichtbarkeit() {
        UUID id = UUID.randomUUID();
        UUID unbekannt = UUID.randomUUID();
        AtomicInteger ladeAufrufe = new AtomicInteger();
        AtomicInteger verweigerungen = new AtomicInteger();
        SteuerMappeRepository repository = (SteuerMappeRepository) java.lang.reflect.Proxy.newProxyInstance(
                SteuerMappeRepository.class.getClassLoader(), new Class<?>[]{SteuerMappeRepository.class},
                (proxy, methode, argumente) -> {
                    if (methode.getName().equals("laden")) {
                        ladeAufrufe.incrementAndGet();
                        return Optional.empty();
                    }
                    throw new AssertionError(methode.getName());
                });
        SteuerSichtfilter filter = (aktion, jahr) -> {
            verweigerungen.incrementAndGet();
            throw new FachFehler(Fehlercode.NICHT_ERLAUBT);
        };
        Berechtigung berechtigung = new Berechtigung(null,
                (benutzerId, rolle, aktion, dokumentId, grund) -> verweigerungen.incrementAndGet());
        SteuerMappeVerwaltung verwaltung = new SteuerMappeVerwaltung(repository, filter, null, null,
                berechtigung, Clock.systemUTC());
        Benutzer mitarbeiter = new Benutzer("synthetisch", Rolle.MITARBEITER);
        Benutzer treuhaender = new Benutzer("synthetisch", Rolle.TREUHAENDER);

        for (UUID kennung : List.of(id, unbekannt)) {
            assertThatThrownBy(() -> verwaltung.status(mitarbeiter, 2025, kennung))
                    .isInstanceOf(FachFehler.class)
                    .extracting(fehler -> ((FachFehler) fehler).code()).isEqualTo(Fehlercode.NICHT_ERLAUBT);
            assertThatThrownBy(() -> verwaltung.download(mitarbeiter, 2025, kennung))
                    .isInstanceOf(FachFehler.class)
                    .extracting(fehler -> ((FachFehler) fehler).code()).isEqualTo(Fehlercode.NICHT_ERLAUBT);
            assertThatThrownBy(() -> verwaltung.status(treuhaender, 2025, kennung))
                    .isInstanceOf(FachFehler.class)
                    .extracting(fehler -> ((FachFehler) fehler).code()).isEqualTo(Fehlercode.NICHT_GEFUNDEN);
            assertThatThrownBy(() -> verwaltung.download(treuhaender, 2025, kennung))
                    .isInstanceOf(FachFehler.class)
                    .extracting(fehler -> ((FachFehler) fehler).code()).isEqualTo(Fehlercode.NICHT_GEFUNDEN);
        }
        assertThat(verweigerungen).hasValue(8);
        assertThat(ladeAufrufe).hasValue(0);
    }

    @Test
    void statusPrueftRolleVorDemLadenUndObjektzugriffDanach() {
        UUID id = UUID.randomUUID();
        SteuerMappe mappe = new SteuerMappe(id, 2025, SteuerMappeStatus.OFFEN, "synthetisch", "INHABER",
                0, 0, 0, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty());
        AtomicInteger ladeAufrufe = new AtomicInteger();
        AtomicInteger verweigerungen = new AtomicInteger();
        SteuerMappeRepository repository = (SteuerMappeRepository) java.lang.reflect.Proxy.newProxyInstance(
                SteuerMappeRepository.class.getClassLoader(), new Class<?>[]{SteuerMappeRepository.class},
                (proxy, methode, argumente) -> {
                    if (methode.getName().equals("laden")) {
                        ladeAufrufe.incrementAndGet();
                        return id.equals(argumente[0]) ? Optional.of(mappe) : Optional.empty();
                    }
                    throw new AssertionError(methode.getName());
                });
        SteuerkategorienAbfrage kategorien = (SteuerkategorienAbfrage) java.lang.reflect.Proxy.newProxyInstance(
                SteuerkategorienAbfrage.class.getClassLoader(), new Class<?>[]{SteuerkategorienAbfrage.class},
                (proxy, methode, argumente) -> {
                    if (methode.getName().equals("steuerfunktionAktiv")) {
                        return true;
                    }
                    throw new AssertionError(methode.getName());
                });
        AtomicBoolean zugang = new AtomicBoolean(false);
        SteuerSichtfilter filter = (aktion, jahr) -> {
            if (!zugang.get()) {
                verweigerungen.incrementAndGet();
                throw new FachFehler(Fehlercode.NICHT_ERLAUBT);
            }
        };
        Berechtigung berechtigung = new Berechtigung(null,
                (benutzerId, rolle, aktion, dokumentId, grund) -> verweigerungen.incrementAndGet());
        SteuerMappeVerwaltung verwaltung = new SteuerMappeVerwaltung(repository, filter, kategorien, null,
                berechtigung, Clock.systemUTC());
        Benutzer mitarbeiter = new Benutzer("synthetisch", Rolle.MITARBEITER);
        Benutzer treuhaender = new Benutzer("synthetisch", Rolle.TREUHAENDER);
        for (UUID kennung : List.of(id, UUID.randomUUID())) {
            assertThatThrownBy(() -> verwaltung.status(mitarbeiter, kennung))
                    .isInstanceOf(FachFehler.class)
                    .extracting(fehler -> ((FachFehler) fehler).code()).isEqualTo(Fehlercode.NICHT_ERLAUBT);
        }
        assertThat(ladeAufrufe).hasValue(0);
        for (UUID kennung : List.of(id, UUID.randomUUID())) {
            assertThatThrownBy(() -> verwaltung.status(treuhaender, kennung))
                    .isInstanceOf(FachFehler.class)
                    .extracting(fehler -> ((FachFehler) fehler).code()).isEqualTo(Fehlercode.NICHT_GEFUNDEN);
        }
        assertThat(verweigerungen).hasValue(3);
        zugang.set(true);
        assertThat(verwaltung.status(treuhaender, id)).isEqualTo(mappe);
    }

    @Test
    void statusMitSteuerjahrGibtKeineMappeEinesAnderenJahresFrei() {
        UUID id = UUID.randomUUID();
        SteuerMappe mappe = new SteuerMappe(id, 2025, SteuerMappeStatus.OFFEN, "synthetisch", "INHABER",
                0, 0, 0, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty());
        SteuerMappeRepository repository = (SteuerMappeRepository) java.lang.reflect.Proxy.newProxyInstance(
                SteuerMappeRepository.class.getClassLoader(), new Class<?>[]{SteuerMappeRepository.class},
                (proxy, methode, argumente) -> {
                    if (methode.getName().equals("laden")) {
                        return Optional.of(mappe);
                    }
                    throw new AssertionError(methode.getName());
                });
        SteuerkategorienAbfrage kategorien = (SteuerkategorienAbfrage) java.lang.reflect.Proxy.newProxyInstance(
                SteuerkategorienAbfrage.class.getClassLoader(), new Class<?>[]{SteuerkategorienAbfrage.class},
                (proxy, methode, argumente) -> {
                    if (methode.getName().equals("steuerfunktionAktiv")) {
                        return true;
                    }
                    throw new AssertionError(methode.getName());
                });
        SteuerMappeVerwaltung verwaltung = new SteuerMappeVerwaltung(repository, (aktion, jahr) -> { },
                kategorien, null, null, Clock.systemUTC());

        assertThatThrownBy(() -> verwaltung.status(new Benutzer("synthetisch", Rolle.INHABER), 2026, id))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.NICHT_GEFUNDEN));
    }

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
                new SteuerMappeVerwaltung(repository, (aktion, jahr) -> { }, kategorien, null, null, Clock.systemUTC());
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
        SteuerMappeVerwaltung verwaltung = new SteuerMappeVerwaltung(null, filter, null, null, null, Clock.systemUTC());
        Benutzer benutzer = new Benutzer("synthetisch", Rolle.INHABER);
        UUID id = UUID.randomUUID();

        assertThatThrownBy(() -> verwaltung.anfordern(benutzer, 2026)).isInstanceOf(FachFehler.class);
        assertThatThrownBy(() -> verwaltung.status(benutzer, 2026, id)).isInstanceOf(FachFehler.class);
        assertThatThrownBy(() -> verwaltung.download(benutzer, 2026, id)).isInstanceOf(FachFehler.class);
        assertThat(aufrufe).hasValue(3);
    }
}
