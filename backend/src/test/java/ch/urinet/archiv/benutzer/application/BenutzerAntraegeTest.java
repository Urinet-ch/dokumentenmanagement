package ch.urinet.archiv.benutzer.application;

import ch.urinet.archiv.benutzer.adapter.out.stub.IdentitaetsDienstStub;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.domain.ZugriffEintrag;
import ch.urinet.archiv.sicherheit.application.Berechtigung;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BenutzerAntraegeTest {
    private static final MandantCode MANDANT = new MandantCode("urinet");
    private static final String AKTEUR = "synthetischer-akteur";
    private static final UUID ANTRAG_ID = UUID.fromString("71b798e4-d25f-42c6-ae70-dd59f686370c");
    private static final String ZIEL = "4fe4db4d-57ed-4869-94cf-ff1a532fd93f";

    @Test
    void ungueltigeZielkennungVerwirftVorIdentitaetsdienst() {
        var fixture = new Fixture("keine-uuid");

        assertFehler(fixture, Fehlercode.STATUS_KONFLIKT);

        assertThat(fixture.identitaetsaufrufe).isEmpty();
        assertThat(fixture.identitaetsaenderungen).isEmpty();
    }

    @Test
    void nichtKanonischeZielkennungVerwirftVorIdentitaetsdienst() {
        var fixture = new Fixture("1-1-1-1-1");

        assertFehler(fixture, Fehlercode.STATUS_KONFLIKT);

        assertThat(fixture.identitaetsaufrufe).isEmpty();
        assertThat(fixture.identitaetsaenderungen).isEmpty();
    }

    @Test
    void fehlenderAntragMeldetNichtGefundenOhneIdentitaetsdienst() {
        var fixture = new Fixture(ZIEL);
        fixture.antragVorhanden = false;

        assertFehler(fixture, Fehlercode.NICHT_GEFUNDEN);

        assertThat(fixture.identitaetsaufrufe).isEmpty();
        assertThat(fixture.identitaetsaenderungen).isEmpty();
    }

    @Test
    void kanonischeZielkennungErreichtIdentitaetsdienstAlsKontrolle() {
        var fixture = new Fixture(ZIEL);

        fixture.service.entscheiden(MANDANT, new Benutzer(AKTEUR, Rolle.INHABER), ANTRAG_ID,
                VerwaltungAntragSpeicher.Status.ABGELEHNT, Optional.empty());

        assertThat(fixture.identitaetsaufrufe).containsExactly(AKTEUR, ZIEL);
        assertThat(fixture.identitaetsaenderungen).isEmpty();
    }

    private static void assertFehler(Fixture fixture, Fehlercode erwartet) {
        assertThatThrownBy(() -> fixture.service.entscheiden(MANDANT, new Benutzer(AKTEUR, Rolle.INHABER),
                ANTRAG_ID, VerwaltungAntragSpeicher.Status.ABGELEHNT, Optional.empty()))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(erwartet));
    }

    private static final class Fixture {
        private boolean antragVorhanden = true;
        private final String ziel;
        private final List<String> identitaetsaufrufe = new ArrayList<>();
        private final List<String> identitaetsaenderungen = new ArrayList<>();
        private final IdentitaetsDienstStub identitaet = new IdentitaetsDienstStub() {
            @Override
            public synchronized Benutzer benutzerLesen(String mandant, String id) {
                identitaetsaufrufe.add(id);
                return super.benutzerLesen(mandant, id);
            }

            @Override
            public synchronized void rolleSetzen(String mandant, String id, Rolle rolle) {
                identitaetsaenderungen.add("rolle:" + id);
                super.rolleSetzen(mandant, id, rolle);
            }

            @Override
            public synchronized void loeschen(String mandant, String id) {
                identitaetsaenderungen.add("loeschen:" + id);
                super.loeschen(mandant, id);
            }
        };
        private final VerwaltungAntragSpeicher antraege = new VerwaltungAntragSpeicher() {
            private final Instant beantragtAm = Instant.now();

            @Override
            public void anlegen(Antrag antrag) {
                throw new UnsupportedOperationException();
            }

            @Override
            public Optional<Antrag> lesen(UUID id) {
                if (!Fixture.this.antragVorhanden || !ANTRAG_ID.equals(id)) {
                    return Optional.empty();
                }
                return Optional.of(new Antrag(ANTRAG_ID, Art.INHABER_ROLLE, Fixture.this.ziel, Rolle.INHABER, null,
                        "synthetischer-antragsteller", beantragtAm, beantragtAm.plusSeconds(3600), Status.OFFEN,
                        null, null));
            }

            @Override
            public List<Antrag> offene(Instant zeit) {
                throw new UnsupportedOperationException();
            }

            @Override
            public boolean entscheiden(UUID id, Status status, String akteur, Instant zeit) {
                throw new UnsupportedOperationException();
            }
        };
        private final BenutzerAntraege service;
        private final BenutzerStatusSpeicher status = new BenutzerStatusSpeicher() {
            @Override
            public Optional<Eintrag> lesen(String benutzer) {
                return Optional.empty();
            }

            @Override
            public void setzen(String benutzer, Eintrag eintrag) {
                throw new UnsupportedOperationException();
            }

            @Override
            public boolean entfernen(String benutzer) {
                return false;
            }
        };

        private Fixture(String ziel) {
            this.ziel = ziel;
            identitaet.testBenutzerSetzen(MANDANT.wert(), new IdentitaetsDienst.Benutzer(AKTEUR, "akteur",
                    "akteur@example.invalid", "Test", "Akteur", true, Set.of(Rolle.INHABER), Set.of(), true, false));
            if (ZIEL.equals(ziel)) {
                identitaet.testBenutzerSetzen(MANDANT.wert(), new IdentitaetsDienst.Benutzer(ZIEL, "ziel",
                        "ziel@example.invalid", "Test", "Ziel", true, Set.of(Rolle.MITARBEITER), Set.of(),
                        true, false));
            }
            service = new BenutzerAntraege(antraege, identitaet, status,
                    () -> Set.of(Rolle.INHABER), vorgang(), new Berechtigung(null, null), () -> { },
                    null, null, null);
        }

        private VerwaltungVorgang vorgang() {
            return new VerwaltungVorgang(null, null, null, null, null, null) {
                @Override
                public <T> T ausfuehren(MandantCode mandant, ZugriffEintrag absicht, Runnable pruefen,
                                        Supplier<T> arbeit, Function<RuntimeException, Kompensation> kompensieren,
                                        Consumer<T> speichern, Function<T, ZugriffEintrag> abschluss) {
                    pruefen.run();
                    return null;
                }
            };
        }
    }
}
