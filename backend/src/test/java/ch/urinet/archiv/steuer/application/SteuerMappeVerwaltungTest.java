package ch.urinet.archiv.steuer.application;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.dokumentart.domain.Vertraulichkeit;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.steuer.domain.SteuerKategorie;
import ch.urinet.archiv.steuer.domain.SteuerMappe;
import ch.urinet.archiv.steuer.domain.SteuerMappeStatus;
import ch.urinet.archiv.steuerunterlagen.domain.SteuerAktion;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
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

    @Test
    void statusUndDownloadVerbergenMappenAndererBenutzerUndRollen() {
        Benutzer anforderer = new Benutzer("synthetischer-inhaber", Rolle.INHABER);
        Benutzer andererBenutzer = new Benutzer("anderer-inhaber", Rolle.INHABER);
        Benutzer andereRolle = new Benutzer(anforderer.id(), Rolle.TREUHAENDER);
        UUID id = UUID.randomUUID();
        SteuerMappe mappe = new SteuerMappe(id, 2026, SteuerMappeStatus.OFFEN, anforderer.id(),
                anforderer.rolle().name(), 0, 0, 0, Optional.of(Instant.EPOCH), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty());
        SteuerMappeRepository repository = (SteuerMappeRepository) java.lang.reflect.Proxy.newProxyInstance(
                SteuerMappeRepository.class.getClassLoader(), new Class<?>[]{SteuerMappeRepository.class},
                (proxy, methode, argumente) -> {
                    if (methode.getName().equals("laden")) {
                        return ((UUID) argumente[0]).equals(id) ? Optional.of(mappe) : Optional.empty();
                    }
                    throw new AssertionError("Unerwarteter Repositoryaufruf: " + methode.getName());
                });
        SteuerMappeVerwaltung verwaltung = new SteuerMappeVerwaltung(repository, (aktion, jahr) -> { },
                aktiveKategorien(), null, Clock.systemUTC());

        assertThat(verwaltung.status(anforderer, id)).isSameAs(mappe);
        assertThatThrownBy(() -> verwaltung.status(andererBenutzer, id))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.NICHT_GEFUNDEN));
        assertThatThrownBy(() -> verwaltung.status(anforderer, UUID.randomUUID()))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.NICHT_GEFUNDEN));
        assertThatThrownBy(() -> verwaltung.status(andereRolle, 2026, id))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.NICHT_GEFUNDEN));
        assertThatThrownBy(() -> verwaltung.download(andererBenutzer, 2026, id))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.NICHT_GEFUNDEN));
    }

    @Test
    void legacyStatusVerbirgtNichtBerechtigteUndUnbekannteMappenGleich() {
        Benutzer anforderer = new Benutzer("synthetischer-inhaber", Rolle.INHABER);
        UUID id = UUID.randomUUID();
        SteuerMappe mappe = new SteuerMappe(id, 2026, SteuerMappeStatus.OFFEN, anforderer.id(),
                anforderer.rolle().name(), 0, 0, 0, Optional.of(Instant.EPOCH), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty());
        SteuerMappeRepository repository = (SteuerMappeRepository) java.lang.reflect.Proxy.newProxyInstance(
                SteuerMappeRepository.class.getClassLoader(), new Class<?>[]{SteuerMappeRepository.class},
                (proxy, methode, argumente) -> {
                    if (methode.getName().equals("laden")) {
                        return ((UUID) argumente[0]).equals(id) ? Optional.of(mappe) : Optional.empty();
                    }
                    throw new AssertionError("Unerwarteter Repositoryaufruf: " + methode.getName());
                });
        SteuerMappeVerwaltung verwaltung = new SteuerMappeVerwaltung(repository,
                (aktion, jahr) -> { throw new FachFehler(Fehlercode.NICHT_ERLAUBT); },
                aktiveKategorien(), null, Clock.systemUTC());

        assertThatThrownBy(() -> verwaltung.status(anforderer, id))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.NICHT_GEFUNDEN));
        assertThatThrownBy(() -> verwaltung.status(anforderer, UUID.randomUUID()))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.NICHT_GEFUNDEN));
    }

    @Test
    void statusVerbirgtNichtSichtbareQuellenWieUnbekannteMappen() {
        Benutzer anforderer = new Benutzer("synthetischer-inhaber", Rolle.INHABER);
        UUID id = UUID.randomUUID();
        UUID dokumentId = UUID.randomUUID();
        SteuerMappe mappe = new SteuerMappe(id, 2026, SteuerMappeStatus.FERTIG, anforderer.id(),
                anforderer.rolle().name(), 1, 1, 1, Optional.of(Instant.EPOCH), Optional.of(Instant.EPOCH),
                Optional.of(Instant.MAX), Optional.of("steuer-mappen/" + id + ".pdf"),
                Optional.of("synthetische-version"), Optional.of("a".repeat(64)), Optional.of(1L),
                Optional.empty());
        SteuerMappeRepository repository = (SteuerMappeRepository) java.lang.reflect.Proxy.newProxyInstance(
                SteuerMappeRepository.class.getClassLoader(), new Class<?>[]{SteuerMappeRepository.class},
                (proxy, methode, argumente) -> {
                    if (methode.getName().equals("laden")) return Optional.of(mappe);
                    if (methode.getName().equals("quellen")) {
                        return List.of(new SteuerMappeRepository.Quelle(dokumentId, UUID.randomUUID()));
                    }
                    throw new AssertionError("Unerwarteter Repositoryaufruf: " + methode.getName());
                });
        SteuerSichtfilter sichtfilter = new SteuerSichtfilter() {
            @Override
            public void pruefen(SteuerAktion aktion, int jahr) {
            }

            @Override
            public void dokumentePruefen(int jahr, java.util.Collection<UUID> dokumentIds) {
                throw new FachFehler(Fehlercode.NICHT_ERLAUBT);
            }
        };
        SteuerMappeVerwaltung verwaltung = new SteuerMappeVerwaltung(repository, sichtfilter,
                aktiveKategorien(), null, Clock.systemUTC());

        assertThatThrownBy(() -> verwaltung.status(anforderer, 2026, id))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.NICHT_GEFUNDEN));
        assertThatThrownBy(() -> verwaltung.status(anforderer, 2026, UUID.randomUUID()))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.NICHT_GEFUNDEN));
    }

    private static SteuerkategorienAbfrage aktiveKategorien() {
        return new SteuerkategorienAbfrage() {
            @Override
            public boolean steuerfunktionAktiv() {
                return true;
            }

            @Override
            public List<SteuerKategorie> aktiveKategorien() {
                return List.of();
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
    }
}
