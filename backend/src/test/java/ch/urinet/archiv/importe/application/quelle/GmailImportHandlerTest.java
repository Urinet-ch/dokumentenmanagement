package ch.urinet.archiv.importe.application.quelle;

import ch.urinet.archiv.gemeinsam.LogMitschnitt;
import ch.urinet.archiv.integration.application.mail.GmailLabelKonfiguration;
import ch.urinet.archiv.integration.application.mail.PostfachNichtErreichbar;
import ch.urinet.archiv.integration.application.mail.MailErfassen;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.integration.application.mail.PostfachPort;
import ch.urinet.archiv.integration.application.mail.PostfachPort.GmailFortschritt;
import ch.urinet.archiv.integration.domain.mail.Postfach;
import ch.urinet.archiv.importe.domain.quelle.LaufArt;
import ch.urinet.archiv.importe.domain.quelle.QuellLauf;
import ch.urinet.archiv.importe.domain.quelle.QuellLaufStatus;
import ch.urinet.archiv.importe.domain.quelle.Zaehler;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.Auftrag;
import ch.urinet.archiv.verarbeitung.domain.AuftragTyp;
import ch.urinet.archiv.verarbeitung.domain.Nutzlast;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class GmailImportHandlerTest {

    private static final String PASSWORT = "synthetisches-app-passwort";
    private static final UUID LAUF_ID = UUID.fromString("98052255-3836-45dc-9707-fd8805bbfb5c");

    @Test
    void falschesPasswortMeldetDenVorgesehenenQuelllaufcodeOhneGeheimnisImLog() {
        TestQuellen quellen = new TestQuellen(LaufArt.ECHT);
        PostfachPort postfach = new PostfachStub((zugang, passwort, label, seit, max, verarbeiter) -> {
            throw new PostfachNichtErreichbar("Anmeldung", new IllegalArgumentException(PASSWORT));
        });
        GmailImportHandler handler = new GmailImportHandler(quellen, trockenNachrichten(),
                postfach);

        try (LogMitschnitt log = LogMitschnitt.starten()) {
            handler.ausfuehren(auftrag(false));

            assertThat(quellen.meldungen).containsExactly("QUELLE_ANMELDUNG: Anmeldung bei Gmail fehlgeschlagen: "
                    + "App-Passwort ungültig oder Zwei-Faktor nicht aktiv.");
            assertThat(log.volltext()).doesNotContain(PASSWORT);
        }
    }

    @Test
    void abgebrochenerTrockenlaufMitGelesenenNachrichtenSchliesstMitAufgehendenZaehlernAb() {
        TestQuellen quellen = new TestQuellen(LaufArt.TROCKEN);
        PostfachPort postfach = new PostfachStub((zugang, passwort, label, seit, max, verarbeiter) -> {
            try {
                verarbeiter.verarbeiten(new PostfachPort.Nachricht("<synthetic@example.invalid>", Optional.empty(),
                        Optional.empty(), Optional.empty(), Path.of("synthetisch.eml"), List.of(), ""));
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            throw new PostfachNichtErreichbar("Verbindung", new IllegalStateException("unterbrochen"));
        });
        GmailImportHandler handler = new GmailImportHandler(quellen, trockenNachrichten(),
                postfach);

        handler.ausfuehren(auftrag(true));

        assertThat(quellen.zaehler).contains(new Zaehler(1, 0, 0, 0, 1, 0));
        assertThat(quellen.uebersprungen).isZero();
        assertThat(quellen.zaehler.orElseThrow().gehtAuf()).isTrue();
        assertThat(quellen.abgebrochen).isTrue();
    }

    @Test
    void trockenlaufSpeichertKeinenGmailFortschritt() {
        TestQuellen quellen = new TestQuellen(LaufArt.TROCKEN);
        PostfachPort postfach = new PostfachStub((zugang, passwort, label, seit, max, verarbeiter) ->
                new PostfachPort.Abruf(1, 0));
        GmailImportHandler handler = new GmailImportHandler(quellen, new GmailNachrichtVerarbeiten(null, null),
                postfach);

        handler.ausfuehren(auftrag(true));

        assertThat(quellen.fortschritt).isEmpty();
    }

    @Test
    void trockenlaufZaehltUebergrosseNachrichtMitGrundOhneFortschritt() {
        TestQuellen quellen = new TestQuellen(LaufArt.TROCKEN);
        PostfachPort postfach = new PostfachStub((zugang, passwort, label, seit, max, verarbeiter) -> {
            try {
                verarbeiter.zuGross("<synthetic@example.invalid>");
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }

            return new PostfachPort.Abruf(1, 0);
        });
        GmailImportHandler handler = new GmailImportHandler(quellen, trockenNachrichten(),
                postfach);

        handler.ausfuehren(auftrag(true));

        assertThat(quellen.zaehler).contains(new Zaehler(1, 0, 0, 0, 0, 1));
        assertThat(quellen.meldungen).contains("Gmail: 1 abgelehnt, Grund DATEI_ZU_GROSS. "
                + "Bitte die Nachricht im Gmail-Label prüfen.");
        assertThat(quellen.fortschritt).isEmpty();
        assertThat(quellen.abgebrochen).isFalse();
    }

    @Test
    void trockenlaufZaehltAbgelehnteZerlegungOhneFortschritt() {
        TestQuellen quellen = new TestQuellen(LaufArt.TROCKEN);
        PostfachPort postfach = new PostfachStub((zugang, passwort, label, seit, max, verarbeiter) -> {
            try {
                verarbeiter.zerlegungAbgelehnt("<synthetisch>");
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            return new PostfachPort.Abruf(1, 0);
        });
        new GmailImportHandler(quellen, trockenNachrichten(), postfach).ausfuehren(auftrag(true));

        assertThat(quellen.zaehler).contains(new Zaehler(1, 0, 0, 0, 0, 1));
        assertThat(quellen.meldungen).anyMatch(m -> m.contains("DATEI_UNGUELTIG"));
        assertThat(quellen.fortschritt).isEmpty();
        assertThat(quellen.abgebrochen).isFalse();
    }

    @Test
    void trockenlaufZaehltAlleErgebnisseProAnhangAuchBeiAbbruch() {
        TestQuellen quellen = new TestQuellen(LaufArt.TROCKEN);
        PostfachPort postfach = new PostfachStub((zugang, passwort, label, seit, max, verarbeiter) -> {
            try {
                verarbeiter.verarbeiten(new PostfachPort.Nachricht("<synthetic@example.invalid>", Optional.empty(),
                        Optional.empty(), Optional.empty(), Path.of("synthetisch.eml"),
                        List.of(new PostfachPort.Anhang(Path.of("a.pdf"), Optional.empty()),
                                new PostfachPort.Anhang(Path.of("b.pdf"), Optional.empty()),
                                new PostfachPort.Anhang(Path.of("c.bin"), Optional.empty())), ""));
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            throw new PostfachNichtErreichbar("Verbindung", new IllegalStateException("unterbrochen"));
        });
        GmailNachrichtVerarbeiten pruefung = new GmailNachrichtVerarbeiten(null, null) {
            @Override
            public MailErfassen.GmailTrockenErgebnis trockenPruefen(MandantCode mandant,
                    PostfachPort.Nachricht nachricht, boolean ohneAnhang, Set<String> ids, Set<String> hashes) {
                return new MailErfassen.GmailTrockenErgebnis(1, 1, 0, List.of(Fehlercode.DATEITYP_UNBEKANNT));
            }
        };
        new GmailImportHandler(quellen, pruefung, postfach).ausfuehren(auftrag(true));

        assertThat(quellen.zaehler).contains(new Zaehler(3, 1, 1, 0, 0, 1));
        assertThat(quellen.meldungen).anyMatch(m -> m.contains("DATEITYP_UNBEKANNT"));
        assertThat(quellen.abgebrochen).isTrue();
        assertThat(quellen.fortschritt).isEmpty();
    }

    private static GmailNachrichtVerarbeiten trockenNachrichten() {
        return new GmailNachrichtVerarbeiten(null, null) {
            @Override
            public MailErfassen.GmailTrockenErgebnis trockenPruefen(MandantCode mandant,
                    PostfachPort.Nachricht nachricht, boolean ohneAnhang, Set<String> ids, Set<String> hashes) {
                return new MailErfassen.GmailTrockenErgebnis(0, 0, 1, List.of());
            }

            @Override
            public boolean bekannt(MandantCode mandant, String messageId) {
                return false;
            }
        };
    }

    private static Auftrag auftrag(boolean trocken) {
        return new Auftrag(1, new MandantCode("urinet"), new AuftragTyp("QUELLLAUF_GMAIL"),
                new Nutzlast(Map.of("laufId", LAUF_ID, "trocken", trocken)), 0);
    }

    private static final class PostfachStub implements PostfachPort {
        private final LesenderAbruf lesenderAbruf;

        PostfachStub(LesenderAbruf lesenderAbruf) {
            this.lesenderAbruf = lesenderAbruf;
        }

        @Override
        public Abruf abrufen(Postfach postfach, String passwort, int max, Verarbeiter verarbeiter) {
            return new Abruf(0, 0);
        }

        @Override
        public Abruf abrufenNurLesend(Postfach postfach, String passwort, String label, LocalDate seit, int max,
                                      Verarbeiter verarbeiter) {
            return lesenderAbruf.abrufen(postfach, passwort, label, seit, max, verarbeiter);
        }

        @Override
        public Abruf abrufenNurLesend(Postfach postfach, String passwort, String label, LocalDate seit,
                                      Optional<GmailFortschritt> fortschritt, int max, Verarbeiter verarbeiter,
                                      java.util.function.Consumer<GmailFortschritt> fortschrittSpeichern) {
            Abruf abruf = lesenderAbruf.abrufen(postfach, passwort, label, seit, max, verarbeiter);
            if (abruf.verarbeitet() > 0) {
                fortschrittSpeichern.accept(new GmailFortschritt(label, 1, 1));
            }
            return abruf;
        }
    }

    @FunctionalInterface
    private interface LesenderAbruf {
        PostfachPort.Abruf abrufen(Postfach postfach, String passwort, String label, LocalDate seit, int max,
                                  PostfachPort.Verarbeiter verarbeiter);
    }

    private static final class TestQuellen extends QuellenVerwaltung {
        private final GmailVerbindung verbindung;
        private Optional<GmailFortschritt> fortschritt = Optional.empty();
        private Optional<Zaehler> zaehler;
        private List<String> meldungen = List.of();
        private int uebersprungen;
        private boolean abgebrochen;

        TestQuellen(LaufArt art) {
            super(null, null, null, json -> {
                throw new UnsupportedOperationException("Konfigurationsleser wird in diesem Test nicht verwendet");
            }, null, null, null);
            GmailLabelKonfiguration konfiguration = new GmailLabelKonfiguration(
                    new Postfach("imap.gmail.com", 993, "synthetisch@example.invalid"), "Synthetisches Label",
                    LocalDate.of(2026, 1, 1), false, 500);
            verbindung = new GmailVerbindung("gmail", konfiguration, PASSWORT, art);
        }

        @Override
        public GmailVerbindung gmailVerbindung(UUID laufId) {
            return verbindung;
        }

        @Override
        public Optional<GmailFortschritt> gmailFortschritt(String code) {
            return fortschritt;
        }

        @Override
        public void gmailFortschrittSetzen(String code, UUID laufId, GmailFortschritt fortschritt) {
            this.fortschritt = Optional.of(fortschritt);
        }

        @Override
        public QuellLauf laufAbschliessen(UUID laufId, Optional<Zaehler> zaehler, int uebersprungen,
                                          List<String> meldungen, boolean abgebrochen) {
            this.zaehler = zaehler;
            this.uebersprungen = uebersprungen;
            this.meldungen = List.copyOf(meldungen);
            this.abgebrochen = abgebrochen;
            Zaehler stand = zaehler.orElse(Zaehler.NULL);
            QuellLaufStatus status = abgebrochen ? QuellLaufStatus.ABGEBROCHEN : QuellLaufStatus.FERTIG;
            return new QuellLauf(LAUF_ID, UUID.randomUUID(), "gmail", verbindung.art(), status, stand, meldungen,
                    Optional.empty(), Instant.EPOCH, Optional.of(Instant.EPOCH));
        }
    }
}
