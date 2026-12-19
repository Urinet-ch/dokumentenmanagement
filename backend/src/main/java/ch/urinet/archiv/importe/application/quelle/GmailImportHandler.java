package ch.urinet.archiv.importe.application.quelle;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.integration.application.mail.MailErfassen;
import ch.urinet.archiv.integration.application.mail.PostfachNichtErreichbar;
import ch.urinet.archiv.integration.application.mail.PostfachPort;
import ch.urinet.archiv.integration.application.mail.PostfachPort.GmailFortschritt;
import ch.urinet.archiv.importe.domain.quelle.LaufArt;
import ch.urinet.archiv.importe.domain.quelle.QuellLauf;
import ch.urinet.archiv.importe.domain.quelle.Zaehler;
import ch.urinet.archiv.verarbeitung.application.Auftrag;
import ch.urinet.archiv.verarbeitung.application.AuftragHandler;
import ch.urinet.archiv.verarbeitung.domain.AuftragTyp;
import jakarta.enterprise.context.ApplicationScoped;
import org.jboss.logging.Logger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Führt einen Gmail-Quelllauf ausschliesslich lesend über IMAPS aus (Spec 09, Requirement 7). */
@ApplicationScoped
public class GmailImportHandler implements AuftragHandler {

    private static final Logger LOG = Logger.getLogger(GmailImportHandler.class);
    private static final AuftragTyp TYP = new AuftragTyp("QUELLLAUF_GMAIL");

    private final QuellenVerwaltung quellen;
    private final GmailNachrichtVerarbeiten nachrichten;
    private final PostfachPort postfach;

    public GmailImportHandler(QuellenVerwaltung quellen, GmailNachrichtVerarbeiten nachrichten,
                              PostfachPort postfach) {
        this.quellen = quellen;
        this.nachrichten = nachrichten;
        this.postfach = postfach;
    }

    @Override
    public AuftragTyp typ() {
        return TYP;
    }

    @Override
    public void ausfuehren(Auftrag auftrag) {
        UUID laufId = auftrag.nutzlast().uuid("laufId")
                .orElseThrow(() -> new IllegalArgumentException("Gmail-Auftrag ohne Quelllauf"));
        boolean trocken = auftrag.nutzlast().schalter("trocken").orElse(false);
        QuellenVerwaltung.GmailVerbindung verbindung;
        try {
            verbindung = quellen.gmailVerbindung(laufId);
        } catch (FachFehler e) {
            abschliessen(laufId, trocken, 0, "QUELLE_KONFIGURATION: Gmail-Quelle oder App-Passwort ist ungültig.",
                    true);
            return;
        }

        int[] uebersprungen = {0};
        int[] trockenNeu = {0};
        int[] trockenDubletten = {0};
        Map<Fehlercode, Integer> trockenFehler = new HashMap<>();
        Set<String> messageIds = new HashSet<>();
        Set<String> pruefsummen = new HashSet<>();
        PostfachPort.Abruf abruf;
        try {
            Optional<GmailFortschritt> fortschritt = quellen.gmailFortschritt(verbindung.code());
            abruf = postfach.abrufenNurLesend(verbindung.konfiguration().postfach(),
                    verbindung.appPasswort(), verbindung.konfiguration().label(),
                    verbindung.konfiguration().seit(), fortschritt, verbindung.konfiguration().maxJeLauf(),
                    new PostfachPort.Verarbeiter() {
                        @Override
                        public PostfachPort.Ziel verarbeiten(PostfachPort.Nachricht nachricht) {
                            if (verbindung.art() == LaufArt.TROCKEN) {
                                Set<String> naechsteIds = new HashSet<>(messageIds);
                                Set<String> naechstePruefsummen = new HashSet<>(pruefsummen);
                                MailErfassen.GmailTrockenErgebnis ergebnis = nachrichten.trockenPruefen(
                                        auftrag.mandant(), nachricht, verbindung.konfiguration().ohneAnhang(),
                                        naechsteIds, naechstePruefsummen);
                                messageIds.addAll(naechsteIds);
                                pruefsummen.addAll(naechstePruefsummen);
                                trockenNeu[0] += ergebnis.neu();
                                trockenDubletten[0] += ergebnis.dubletten();
                                uebersprungen[0] += ergebnis.uebersprungen();
                                ergebnis.fehler().forEach(code -> trockenFehler.merge(code, 1, Integer::sum));
                                return PostfachPort.Ziel.ARCHIVIERT;
                            }
                            uebersprungen[0] += nachrichten.verarbeiten(auftrag.mandant(), verbindung.code(), laufId,
                                    nachricht, verbindung.konfiguration().ohneAnhang());
                            return PostfachPort.Ziel.ARCHIVIERT;
                        }

                        @Override
                        public void zuGross(String messageId) {
                            if (verbindung.art() == LaufArt.TROCKEN) {
                                trockenAblehnen(messageId, Fehlercode.DATEI_ZU_GROSS);
                            } else {
                                uebersprungen[0] += nachrichten.zuGross(auftrag.mandant(), verbindung.code(), laufId,
                                        messageId);
                            }
                        }

                        @Override
                        public void zerlegungAbgelehnt(String messageId) {
                            if (verbindung.art() == LaufArt.TROCKEN) {
                                trockenAblehnen(messageId, Fehlercode.DATEI_UNGUELTIG);
                            } else {
                                uebersprungen[0] += nachrichten.zerlegungAbgelehnt(auftrag.mandant(),
                                        verbindung.code(), laufId, messageId);
                            }
                        }

                        private void trockenAblehnen(String messageId, Fehlercode grund) {
                            String id = MailErfassen.gmailMessageId(messageId);
                            if (messageIds.contains(id) || nachrichten.bekannt(auftrag.mandant(), id)) {
                                uebersprungen[0]++;
                            } else {
                                trockenFehler.merge(grund, 1, Integer::sum);
                                messageIds.add(id);
                            }
                        }
                    }, cursor -> {
                        if (verbindung.art() == LaufArt.ECHT) {
                            quellen.gmailFortschrittSetzen(verbindung.code(), laufId, cursor);
                        }
                    });
        } catch (PostfachNichtErreichbar e) {
            boolean anmeldung = "Anmeldung".equals(e.stelle());
            String meldung = anmeldung
                    ? "QUELLE_ANMELDUNG: Anmeldung bei Gmail fehlgeschlagen: App-Passwort ungültig oder "
                    + "Zwei-Faktor nicht aktiv."
                    : "QUELLE_IMAP_FEHLER: Gmail-Postfach nicht erreichbar. Verbindung und Label prüfen.";
            if (trocken) {
                trockenAbschliessen(laufId, trockenNeu[0], trockenDubletten[0], uebersprungen[0],
                        trockenFehler, 0, List.of(meldung), true);
            } else {
                abschliessen(laufId, false, uebersprungen[0], meldung, true);
            }
            LOG.warnf("Gmail-Import: Quelllauf abgebrochen, lauf=%s grund=%s", laufId,
                    anmeldung ? "QUELLE_ANMELDUNG" : "QUELLE_IMAP_FEHLER");
            return;
        } catch (UnsupportedOperationException e) {
            String meldung = "QUELLE_IMAP_FEHLER: Der konfigurierte Postfach-Adapter unterstützt den Gmail-Import nicht.";
            if (trocken) {
                trockenAbschliessen(laufId, trockenNeu[0], trockenDubletten[0], uebersprungen[0],
                        trockenFehler, 0, List.of(meldung), true);
            } else {
                abschliessen(laufId, false, uebersprungen[0], meldung, true);
            }
            return;
        }

        if (verbindung.art() == LaufArt.TROCKEN) {
            List<String> meldungen = abruf.gescheitert() == 0 ? List.of()
                    : List.of("GMAIL_NACHRICHT_FEHLER: Mindestens eine Nachricht konnte nicht gelesen werden.");
            trockenAbschliessen(laufId, trockenNeu[0], trockenDubletten[0], uebersprungen[0],
                    trockenFehler, abruf.gescheitert(), meldungen, abruf.gescheitert() > 0);
            return;
        }
        quellen.gmailFehlerVerbuchen(laufId, abruf.gescheitert());
        List<String> meldungen = abruf.gescheitert() == 0 ? List.of()
                : List.of("GMAIL_NACHRICHT_FEHLER: Mindestens eine Nachricht konnte nicht verarbeitet werden; "
                + "Lauf erneut starten.");
        abschliessen(laufId, false, uebersprungen[0], meldungen, abruf.gescheitert() > 0);
    }

    private void trockenAbschliessen(UUID laufId, int neu, int dubletten, int uebersprungen,
                                     Map<Fehlercode, Integer> fehler, int gescheitert,
                                     List<String> meldungen, boolean abgebrochen) {
        List<String> bericht = new ArrayList<>(meldungen);
        fehler.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(e ->
                bericht.add("Gmail: " + e.getValue() + " abgelehnt, Grund " + e.getKey().name()
                        + ". Bitte die Nachricht im Gmail-Label prüfen."));
        int fehlzahl = fehler.values().stream().mapToInt(Integer::intValue).sum() + gescheitert;
        Zaehler zaehler = new Zaehler(neu + dubletten + uebersprungen + fehlzahl, neu, dubletten, 0,
                uebersprungen, fehlzahl);
        quellen.laufAbschliessen(laufId, Optional.of(zaehler), 0, bericht, abgebrochen);
    }

    void abschliessen(UUID laufId, boolean trocken, int uebersprungen, String meldung, boolean abgebrochen) {
        abschliessen(laufId, trocken, uebersprungen, List.of(meldung), abgebrochen);
    }

    void abschliessen(UUID laufId, boolean trocken, int uebersprungen, List<String> meldungen,
                      boolean abgebrochen) {
        Optional<Zaehler> zaehler = trocken
                ? Optional.of(new Zaehler(uebersprungen, 0, 0, 0, uebersprungen, 0))
                : Optional.empty();
        QuellLauf lauf = quellen.laufAbschliessen(laufId, zaehler, trocken ? 0 : uebersprungen, meldungen,
                abgebrochen);
        LOG.infof("Gmail-Import: Quelllauf abgeschlossen, lauf=%s status=%s gefunden=%d neu=%d fehler=%d "
                        + "uebersprungen=%d", laufId, lauf.status(), lauf.zaehler().gefunden(), lauf.zaehler().neu(),
                lauf.zaehler().fehler(), lauf.zaehler().uebersprungen());
    }
}
