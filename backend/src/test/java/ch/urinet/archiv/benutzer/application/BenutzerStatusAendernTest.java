package ch.urinet.archiv.benutzer.application;

import ch.urinet.archiv.benutzer.adapter.out.stub.IdentitaetsDienstStub;
import ch.urinet.archiv.benutzer.domain.BenutzerStatus;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.domain.ProtokollDetails.Verwaltungsgrund;
import ch.urinet.archiv.protokoll.domain.ZugriffEintrag;
import ch.urinet.archiv.sicherheit.application.Berechtigung;
import ch.urinet.archiv.sicherheit.application.TokenWiderruf;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import org.junit.jupiter.api.Test;

import java.time.Duration;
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

class BenutzerStatusAendernTest {
    private static final MandantCode MANDANT = new MandantCode("urinet");

    @Test
    void reaktivierenSetztWiderrufVorUndNachDerWirkung() {
        var fixture = new Fixture();

        fixture.reaktivieren();

        assertThat(fixture.aufrufe).containsExactly("widerruf:1", "wirkung", "widerruf:2");
        assertThat(fixture.identitaet.benutzerLesen(MANDANT.wert(), fixture.ziel).aktiv()).isTrue();
    }

    @Test
    void weitererWiderrufGehoertZumReaktivierungsabschluss() {
        var fixture = new Fixture();
        fixture.widerrufNachWirkungFehlt = true;

        assertThatThrownBy(fixture::reaktivieren).isInstanceOf(IllegalStateException.class);

        assertThat(fixture.aufrufe).containsExactly("widerruf:1", "wirkung", "widerruf:2",
                "deaktivieren", "sitzungen", "widerruf:3");
        assertThat(fixture.identitaet.benutzerLesen(MANDANT.wert(), fixture.ziel).aktiv()).isFalse();
    }

    private static final class Fixture {
        private final List<String> aufrufe = new ArrayList<>();
        private final IdentitaetsDienstStub identitaet = new IdentitaetsDienstStub() {
            @Override
            public synchronized Zugangserneuerung zugangErneuern(String mandant, String id,
                                                                  Set<ErforderlicheAktion> aktionen,
                                                                  Duration gueltigkeit) {
                Zugangserneuerung erneuerung = super.zugangErneuern(mandant, id, aktionen, gueltigkeit);
                aufrufe.add("wirkung");
                return erneuerung;
            }

            @Override
            public synchronized void aktivieren(String mandant, String id, boolean aktiv) {
                if (!aktiv && aufrufe.contains("wirkung")) {
                    aufrufe.add("deaktivieren");
                }
                super.aktivieren(mandant, id, aktiv);
            }

            @Override
            public synchronized void sitzungenBeenden(String mandant, String id) {
                if (aufrufe.contains("wirkung")) {
                    aufrufe.add("sitzungen");
                }
                super.sitzungenBeenden(mandant, id);
            }
        };
        private final String ziel = identitaet.anlegen(MANDANT.wert(),
                new IdentitaetsDienst.Neuanlage("ziel", "ziel@example.invalid", "Test", "Person"), Rolle.MITARBEITER);
        private final BenutzerStatusSpeicher status = new BenutzerStatusSpeicher() {
            @Override
            public Optional<Eintrag> lesen(String benutzer) {
                return Optional.of(new Eintrag(BenutzerStatus.DEAKTIVIERT, Instant.now(),
                        Verwaltungsgrund.AUSTRITT, "akteur"));
            }

            @Override
            public void setzen(String benutzer, Eintrag eintrag) {
                throw new UnsupportedOperationException();
            }

            @Override
            public boolean entfernen(String benutzer) {
                return true;
            }
        };
        private boolean widerrufNachWirkungFehlt;

        private Fixture() {
            identitaet.aktivieren(MANDANT.wert(), ziel, false);
        }

        private void reaktivieren() {
            TokenWiderruf widerruf = new TokenWiderruf() {
                private int anzahl;

                @Override
                public boolean widerrufen(String benutzer, Instant ausgestellt) {
                    return false;
                }

                @Override
                public void setzen(String benutzer, Instant ab) {
                    int aufruf = ++anzahl;
                    aufrufe.add("widerruf:" + aufruf);
                    if (aufruf == 2 && widerrufNachWirkungFehlt) {
                        throw new IllegalStateException("synthetischer Widerrufsfehler");
                    }
                }

                @Override
                public int aufraeumen(Instant vor) {
                    return 0;
                }
            };
            new BenutzerStatusAendern(identitaet, status, null, vorgang(), new Berechtigung(null, null), () -> { },
                    widerruf, (benutzer, versendetAm, gueltigkeit) -> { }, Duration.ofHours(24))
                    .ausfuehren(MANDANT, new Benutzer(UUID.randomUUID().toString(), Rolle.INHABER), ziel,
                            BenutzerStatusAendern.Vorgang.REAKTIVIEREN, null, Optional.empty());
        }

        private static VerwaltungVorgang vorgang() {
            return new VerwaltungVorgang(null, null, null, null, null, null) {
                @Override
                public <T> T ausfuehren(MandantCode mandant, ZugriffEintrag absicht, Runnable pruefen,
                                        Supplier<T> arbeit, Function<RuntimeException, Kompensation> kompensieren,
                                        Consumer<T> speichern, Function<T, ZugriffEintrag> abschluss) {
                    pruefen.run();
                    try {
                        T ergebnis = arbeit.get();
                        speichern.accept(ergebnis);
                        return ergebnis;
                    } catch (RuntimeException fehler) {
                        kompensieren.apply(fehler);
                        throw fehler;
                    }
                }
            };
        }
    }
}
