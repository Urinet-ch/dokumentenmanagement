package ch.urinet.archiv.verarbeitung.adapter.out.mail;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.gemeinsam.adapter.out.mail.Ueberwacht;
import ch.urinet.archiv.verarbeitung.application.InhaberBenachrichtigung;
import ch.urinet.archiv.verarbeitung.application.PrueflaufRegister;
import ch.urinet.archiv.verarbeitung.domain.Befund;
import io.quarkus.mailer.Mail;
import io.quarkus.mailer.Mailer;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.config.Config;
import org.jboss.logging.Logger;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Benachrichtigung per E-Mail an den Empfänger aus {@code archiv.benachrichtigung.empfaenger.<mandant>}. Ohne Empfänger
 * oder bei einem Fehler beim Versand bleibt nur ein Log-Eintrag mit der Dokument-ID (Req 16.7).
 */
@ApplicationScoped
public class MailInhaberBenachrichtigung implements InhaberBenachrichtigung {

    static final String EMPFAENGER = "archiv.benachrichtigung.empfaenger.";

    private static final Logger LOG = Logger.getLogger(MailInhaberBenachrichtigung.class);
    private static final Pattern CHAT_BUDGET_STATUS = Pattern.compile("CHAT_BUDGET_(50|80|100)_(\\d{4})(\\d{2})");
    private static final Pattern CHAT_TAGESBUDGET_STATUS = Pattern.compile("CHAT_BUDGET_TAG_(\\d{4})(\\d{2})(\\d{2})");

    private final Mailer mailer;
    private final Config config;
    private final MandantCode betrieb;

    public MailInhaberBenachrichtigung(@Ueberwacht Mailer mailer, Config config,
                                       @ConfigProperty(name = "archiv.ueberwachung.betrieb-mandant") String betrieb) {
        this.mailer = mailer;
        this.config = config;
        this.betrieb = new MandantCode(betrieb);
    }

    @Override
    public void archivierungGescheitert(MandantCode mandant, UUID dokumentId, UUID fehlerId) {
        senden(mandant, betreff(dokumentId), text(dokumentId, fehlerId), "Dokument " + dokumentId, fehlerId);
    }

    private void senden(MandantCode mandant, String betreff, String text, String bezug, UUID fehlerId) {
        Optional<String> empfaenger = empfaenger(mandant);
        if (empfaenger.isEmpty()) {
            LOG.warnf("%s: Benachrichtigung nötig (fehler-id=%s); kein Empfänger konfiguriert", bezug, fehlerId);
            return;
        }
        try {
            mailer.send(Mail.withText(empfaenger.get(), betreff, text));
            LOG.infof("Inhaber benachrichtigt: %s", bezug);
        } catch (RuntimeException e) {
            LOG.warnf("Benachrichtigung zu %s nicht versandt (%s)", bezug, e.getClass().getName());
        }
    }

    @Override
    public void prueflaufAbweichungen(MandantCode mandant, UUID laufId, PrueflaufRegister.Zaehler zaehler,
                                      List<PrueflaufRegister.Abweichung> erste) {
        Optional<String> empfaenger = empfaenger(mandant);
        if (empfaenger.isEmpty()) {
            LOG.warnf("Prüflauf %s mit %d Abweichungen; kein Empfänger für die Benachrichtigung konfiguriert", laufId,
                    zaehler.abweichungen());
            return;
        }
        try {
            mailer.send(Mail.withText(empfaenger.get(), prueflaufBetreff(laufId, zaehler),
                    prueflaufText(laufId, zaehler, erste)));
            LOG.infof("Inhaber über Abweichungen im Prüflauf %s benachrichtigt", laufId);
        } catch (RuntimeException e) {
            LOG.warnf("Benachrichtigung zum Prüflauf %s nicht versandt (%s)", laufId, e.getClass().getName());
        }
    }

    @Override
    public void prueflaufAbgebrochen(MandantCode mandant, UUID laufId, int teil, PrueflaufRegister.Fortsetzung stand,
                                     PrueflaufRegister.Zaehler bisher, List<PrueflaufRegister.Abweichung> erste,
                                     UUID fehlerId) {
        Optional<String> empfaenger = empfaenger(mandant);
        if (empfaenger.isEmpty()) {
            LOG.warnf("Prüflauf %s Teil %d endgültig gescheitert mit %d Abweichungen bis dahin (fehler-id=%s); kein "
                    + "Empfänger für die Benachrichtigung konfiguriert", laufId, teil, bisher.abweichungen(), fehlerId);
            return;
        }
        try {
            mailer.send(Mail.withText(empfaenger.get(), abbruchBetreff(laufId, bisher),
                    abbruchText(laufId, teil, stand, bisher, erste, fehlerId)));
            LOG.infof("Inhaber über den abgebrochenen Prüflauf %s benachrichtigt", laufId);
        } catch (RuntimeException e) {
            LOG.warnf("Benachrichtigung zum Prüflauf %s nicht versandt (%s)", laufId, e.getClass().getName());
        }
    }

    private Optional<String> empfaenger(MandantCode mandant) {
        return config.getOptionalValue(EMPFAENGER + mandant.wert(), String.class)
                .map(String::strip).filter(s -> !s.isEmpty());
    }

    static String prueflaufBetreff(UUID laufId, PrueflaufRegister.Zaehler zaehler) {
        return "UriNet Archiv: Prüflauf " + laufId + " mit " + zaehler.abweichungen() + " Abweichungen";
    }

    static String prueflaufText(UUID laufId, PrueflaufRegister.Zaehler zaehler,
                                List<PrueflaufRegister.Abweichung> erste) {
        StringBuilder text = new StringBuilder("Der Prüflauf ").append(laufId)
                .append(" hat Abweichungen festgestellt.\n\n");
        zaehlerUndAbweichungen(text, laufId, zaehler, erste);
        return text.append("\nÄndern oder löschen Sie die betroffenen Dateien nicht, und klären Sie die Abweichungen. "
                + "Details finden Sie im Log unter der Lauf-ID.\n").toString();
    }

    private static void zaehlerUndAbweichungen(StringBuilder text, UUID laufId, PrueflaufRegister.Zaehler zaehler,
                                               List<PrueflaufRegister.Abweichung> erste) {
        text.append("Geprüfte Dateien: ").append(zaehler.dateien()).append('\n')
                .append("Geprüfte Versionen unter archiv/: ").append(zaehler.versionen()).append('\n')
                .append("Geprüfte Manifeste: ").append(zaehler.manifeste()).append('\n')
                .append("Verlängerte Sperren: ").append(zaehler.verlaengert()).append('\n')
                .append("Abweichungen: ").append(zaehler.abweichungen()).append("\n\n");
        for (PrueflaufRegister.Abweichung a : erste) {
            text.append("- ").append(a.art()).append(" Dokument ")
                    .append(a.dokumentId().map(UUID::toString).orElse("-")).append(", ").append(a.schluessel())
                    .append(", Version ").append(a.versionId().orElse("-")).append('\n');
        }
        if (erste.size() < zaehler.abweichungen()) {
            text.append("- … weitere in der Tabelle prueflauf_abweichung (lauf_id ").append(laufId).append(")\n");
        }
    }

    static String abbruchBetreff(UUID laufId, PrueflaufRegister.Zaehler bisher) {
        return "UriNet Archiv: Prüflauf " + laufId + " abgebrochen"
                + (bisher.abweichungen() > 0 ? ", " + bisher.abweichungen() + " Abweichungen bis dahin" : "");
    }

    static String abbruchText(UUID laufId, int teil, PrueflaufRegister.Fortsetzung stand,
                              PrueflaufRegister.Zaehler bisher, List<PrueflaufRegister.Abweichung> erste,
                              UUID fehlerId) {
        StringBuilder text = new StringBuilder("Der monatliche Prüflauf ").append(laufId)
                .append(" ist nach mehreren Versuchen abgebrochen und wird in diesem Monat nicht fortgesetzt; der "
                        + "nächste Monatslauf beginnt von vorn.\n\n")
                .append("Teil: ").append(teil).append('\n')
                .append("Phase: ").append(stand.phase()).append('\n')
                .append("Nach Dokument: ").append(stand.nachDokument().map(UUID::toString).orElse("-")).append('\n')
                .append("Marke: ").append(stand.marke()
                        .map(m -> m.schluessel() + ", Version " + m.versionId().orElse("-")).orElse("-"))
                .append("\n\nBis zum Abbruch festgehalten:\n");
        zaehlerUndAbweichungen(text, laufId, bisher, erste);
        if (bisher.abweichungen() > 0) {
            text.append("\nÄndern oder löschen Sie die betroffenen Dateien nicht, und klären Sie die Abweichungen.\n\n");
        }
        return text.append(nichtGeprueft(stand.phase())).append('\n')
                .append("Prüfen Sie den Object Storage und suchen Sie im Log nach der Fehler-ID ").append(fehlerId)
                .append(" und der Lauf-ID.\n").toString();
    }

    /** Was der abgebrochene Lauf je Phase nicht mehr geprüft hat (Reihenfolge der Phasen wie im Prüflauf). */
    static String nichtGeprueft(PrueflaufRegister.Phase phase) {
        return switch (phase) {
            case DATEIEN -> "Bis zum nächsten vollständigen Lauf sind ab dieser Stelle Prüfsummen und Sperren der "
                    + "Dateien unter archiv/ nicht geprüft, ebenso alle Versionen und Löschmarken unter archiv/ und "
                    + "alle Manifeste mit ihren Sperren.";
            case ARCHIV_VERSIONEN -> "Prüfsummen und Sperren der Dateien unter archiv/ sind geprüft. Bis zum nächsten "
                    + "vollständigen Lauf sind ab dieser Stelle die Versionen und Löschmarken unter archiv/ nicht "
                    + "geprüft, ebenso alle Manifeste mit ihren Sperren und Löschmarken.";
            case MANIFEST_VERSIONEN -> "Prüfsummen und Sperren der Dateien sowie die Versionen unter archiv/ sind "
                    + "geprüft. Bis zum nächsten vollständigen Lauf sind ab dieser Stelle die Manifeste mit ihren "
                    + "Sperren und Löschmarken nicht geprüft.";
            case ABGESCHLOSSEN -> "Der Lauf war schon vollständig geprüft.";
        };
    }

    @Override
    public boolean alarm(MandantCode mandant, Befund befund) {
        return alarm(mandant, befund, false);
    }

    @Override
    public boolean dublettenPruefungFehlgeschlagen(MandantCode mandant, UUID dokumentId, boolean letzteRunde) {
        return alarm(mandant, new Befund(Befund.Quelle.DOKUMENT, dokumentId.toString(),
                Befund.DUBLETTENPRUEFUNG_FEHLER), letzteRunde);
    }

    private boolean alarm(MandantCode mandant, Befund befund, boolean letzteRunde) {
        Optional<String> empfaenger = empfaenger(mandant);
        if (empfaenger.isEmpty()) {
            LOG.warnf("Alarm %s (Mandant %s) nicht versandt: kein Empfänger konfiguriert", befund.schluessel(),
                    mandant.wert());
            return false;
        }
        try {
            mailer.send(Mail.withText(empfaenger.get(), betreff(mandant, befund), text(mandant, befund, letzteRunde)));
            LOG.infof("Alarm %s (Mandant %s) an den Inhaber versandt", befund.schluessel(), mandant.wert());
            return true;
        } catch (RuntimeException e) {
            LOG.warnf("Alarm %s (Mandant %s) nicht versandt (%s)", befund.schluessel(), mandant.wert(),
                    e.getClass().getName());
            return false;
        }
    }

    @Override
    public boolean mailAbrufGestoert(MandantCode mandant, int fehlschlaege) {
        Optional<String> empfaenger = empfaenger(mandant);
        if (empfaenger.isEmpty()) {
            LOG.warnf("Mail-Eingang von Mandant %s %d-mal gescheitert; kein Empfänger für die Benachrichtigung "
                    + "konfiguriert", mandant.wert(), fehlschlaege);
            return false;
        }
        try {
            mailer.send(Mail.withText(empfaenger.get(), mailAbrufBetreff(mandant), mailAbrufText(mandant,
                    fehlschlaege)));
            LOG.infof("Inhaber über den gestörten Mail-Eingang von Mandant %s benachrichtigt", mandant.wert());
            return true;
        } catch (RuntimeException e) {
            LOG.warnf("Benachrichtigung zum Mail-Eingang von Mandant %s nicht versandt (%s)", mandant.wert(),
                    e.getClass().getName());
            return false;
        }
    }

    @Override
    public boolean mailNachrichtenGestoert(MandantCode mandant, int fehlschlaege) {
        return mailStoerung(mandant, "E-Mail-Eingang für " + mandant.wert() + ": Nachrichtenverarbeitung gestört",
                "Im E-Mail-Eingang des Mandanten " + mandant.wert() + " konnten Nachrichten wiederholt "
                        + "nicht verarbeitet werden. Nicht verarbeitete Nachrichten bleiben im Postfach.\n",
                mandant.wert());
    }

    @Override
    public boolean mailQuarantaeneRate(MandantCode mandant, int quarantaene, int verarbeitet, int schwelleProzent) {
        return mailStoerung(mandant, "Quarantäne-Rate erreicht",
                "Mandant: " + mandant.wert() + "\n"
                        + "Im letzten E-Mail-Abruf wurden " + quarantaene + " von " + verarbeitet
                        + " Nachrichten in die Quarantäne gestellt.\n"
                        + "Schwelle: " + schwelleProzent + " %.\n",
                mandant.wert());
    }

    @Override
    public boolean sammelpostfachGestoert(int fehlschlaege) {
        return mailStoerung(betrieb, "Sammelpostfach gestört",
                "Das Sammelpostfach konnte wiederholt nicht abgerufen werden. Der Abruf wird fortgesetzt.\n",
                "Sammelpostfach");
    }

    @Override
    public boolean sammelpostfachNachrichtenGestoert(int fehlschlaege) {
        return mailStoerung(betrieb, "Sammelpostfach: Nachrichtenverarbeitung gestört",
                "Nachrichten des Sammelpostfachs konnten wiederholt nicht verarbeitet werden. "
                        + "Nicht verarbeitete Nachrichten bleiben im Postfach.\n",
                "Sammelpostfach");
    }

    private boolean mailStoerung(MandantCode alarmMandant, String betreff, String text, String bezug) {
        Optional<String> empfaenger = empfaenger(alarmMandant);
        if (empfaenger.isEmpty()) {
            LOG.warnf("%s: Benachrichtigung nötig; kein Empfänger konfiguriert", bezug);
            return false;
        }
        try {
            mailer.send(Mail.withText(empfaenger.get(), "UriNet Archiv: " + betreff, text));
            LOG.infof("Alarm für %s versandt", bezug);
            return true;
        } catch (RuntimeException e) {
            LOG.warnf("Benachrichtigung für %s nicht versandt (%s)", bezug, e.getClass().getName());
            return false;
        }
    }

    static String mailAbrufBetreff(MandantCode mandant) {
        return "UriNet Archiv: E-Mail-Eingang für " + mandant.wert() + " gestört";
    }

    static String mailAbrufText(MandantCode mandant, int fehlschlaege) {
        return "Das Archiv konnte das Postfach des E-Mail-Eingangs für den Mandanten " + mandant.wert() + " "
                + fehlschlaege + "-mal in Folge nicht abrufen. Es versucht es weiter alle 10 Minuten; neue E-Mails "
                + "bleiben bis dahin im Postfach.\n\nPrüfen Sie Zugang und Erreichbarkeit des Postfachs; das Log nennt "
                + "die Ursache unter «E-Mail-Eingang».\n";
    }

    static String betreff(MandantCode mandant, Befund befund) {
        return switch (befund.quelle()) {
            case DOKUMENT -> Befund.DUBLETTENPRUEFUNG_FEHLER.equals(befund.status())
                    ? "UriNet Archiv: Dublettenprüfung für Dokument " + befund.gegenstand() + " fehlgeschlagen"
                    : Befund.STAPEL_ENTSCHEID_UNGUELTIG.equals(befund.status())
                    ? "UriNet Archiv: Entscheid für Stapel " + befund.gegenstand() + " ungültig"
                    : Befund.STAPEL_ABSCHLUSS_OFFEN.equals(befund.status())
                    ? "UriNet Archiv: Stapel " + befund.gegenstand() + " nicht abgeschlossen"
                    : "UriNet Archiv: Dokument " + befund.gegenstand() + " hängt in " + befund.status();
            case LOKALE_KLASSIFIZIERUNG ->
                    "UriNet Archiv: Lokale Klassifizierung seit 24 Stunden ohne Rückschreibung";
            case MANIFEST -> "UriNet Archiv: Manifest " + befund.gegenstand() + " für " + mandant.wert() + " "
                    + befund.status();
            case SICHERUNG -> "UriNet Archiv: Sicherung " + befund.gegenstand() + " " + befund.status();
            case VERWALTUNG -> "UriNet Archiv: Verwaltungsvorgang " + befund.gegenstand() + " ungeklärt";
            case ABGLEICH -> "UriNet Archiv: Abweichung in der Benutzerverwaltung";
            case VERWALTUNGSALARM -> "UriNet Archiv: Alarm der Benutzerverwaltung";
            case SCAN -> Befund.SFTP_SITZUNGSKONTINGENT_ERREICHT.equals(befund.status())
                    ? "UriNet Archiv: SFTP-Sitzungskontingent erreicht"
                    : "UriNet Archiv: Scan-Eingang " + befund.gegenstand() + " fehlgeschlagen";
            case PASSKEY -> "UriNet Archiv: Neuer Passkey eingerichtet";
            case APITOKEN -> Befund.LESEABRUF_SCHWELLE_ERREICHT.equals(befund.status())
                    ? "UriNet Archiv: Lesezugriff prüfen"
                    : "UriNet Archiv: API-Token ausgestellt/geändert";
            case ZUGANG -> "UriNet Archiv: " + (Befund.ZUGANG_NOTFALL.equals(befund.status())
                    ? "Notfallzugang gesetzt" : "Zugangseinstellung geändert");
            case CHAT_BUDGET -> "UriNet Archiv: Budget des öffentlichen Chats";
        };
    }

    static String text(MandantCode mandant, Befund befund) {
        return text(mandant, befund, false);
    }

    static String text(MandantCode mandant, Befund befund, boolean letzteRunde) {
        String was = switch (befund.quelle()) {
            case DOKUMENT -> Befund.DUBLETTENPRUEFUNG_FEHLER.equals(befund.status())
                    ? letzteRunde
                        ? "Die Dublettenprüfung für Dokument " + befund.gegenstand() + " ist fehlgeschlagen. "
                            + "Die letzte automatische Runde wurde eingereiht. Schlägt sie fehl, bleibt das Dokument "
                            + "gesperrt. Benachrichtigen Sie den Betreiber."
                        : "Die Dublettenprüfung für Dokument " + befund.gegenstand() + " ist fehlgeschlagen und wird "
                            + "erneut eingereiht. Bis zur erfolgreichen Prüfung ist die Bestätigung gesperrt."
                    : Befund.STAPEL_ENTSCHEID_UNGUELTIG.equals(befund.status())
                    ? "Der Entscheid für den abgeschlossenen Stapel " + befund.gegenstand()
                        + " ist unerwartet. Die Stapelsperre wurde nicht nachgeführt. "
                        + "Suchen Sie im Log nach der Stapel-ID und benachrichtigen Sie den Betreiber."
                    : Befund.STAPEL_ABSCHLUSS_OFFEN.equals(befund.status())
                    ? "Alle Dokumente des Stapels " + befund.gegenstand() + " sind entschieden, aber das Stapel-Original "
                        + "ist länger als die eingestellte Grenze (archiv.ueberwachung.grenze) nicht abgeschlossen. Es "
                        + "liegt ungesperrt unter eingang/.\n\nSuchen Sie im Stapelprotokoll und im Log nach der Stapel-ID "
                        + "(Auftrag STAPEL_ABSCHLUSS) und benachrichtigen Sie den Betreiber."
                    : "Das Dokument " + befund.gegenstand() + " steht länger als die eingestellte Grenze (archiv.ueberwachung.grenze) im "
                        + "Status " + befund.status() + ".\n\nPrüfen Sie den Eingangskorb und wählen Sie «Wiederholen». "
                        + "Steht das Dokument in VERARBEITUNG, suchen Sie im Log nach der Dokument-ID.";
            case LOKALE_KLASSIFIZIERUNG ->
                    "Seit mindestens 24 Stunden wurde kein lokaler Klassifizierungsvorschlag zurückgeschrieben, "
                            + "obwohl bereitgestellte Dokumente warten.\n\nPrüfen Sie die lokale Klassifizierung am Mac "
                            + "und die Verbindung zum Archiv.";
            case MANIFEST -> "Das Tages-Manifest vom " + befund.gegenstand() + " fehlt (Befund " + befund.status()
                    + "). Bis es nachgeholt ist, fehlt der Nachweis für diesen und alle folgenden Tage.\n\n"
                    + "Prüfen Sie die Erreichbarkeit der Zeitstempeldienste und des Object Storage sowie den Auftrag "
                    + "MANIFEST. Suchen Sie im Log nach dem Datum. Der nächste tägliche Lauf holt fehlende Tage nach.";
            case SICHERUNG -> "Die Sicherung " + befund.gegenstand() + " hat den Befund " + befund.status()
                    + ".\n\nPrüfen Sie den Sicherungs-Export auf dem Server und den Sicherungs-Workflow.";
            case VERWALTUNG -> "Der Verwaltungsvorgang " + befund.gegenstand() + " ist ungeklärt. Weitere "
                    + "Verwaltungsvorgänge sind gesperrt.\n\nBenachrichtigen Sie den Betreiber zur Klärung.";
            case ABGLEICH -> "Aktion: BENUTZER_ABWEICHUNG\nAnzahl: 1\nZeit: "
                    + java.util.Objects.requireNonNull(befund.erstmals(), "Zeit des Abgleichbefunds fehlt")
                    + "\nKennung: " + befund.gegenstand() + "\nAbweichung: " + befund.status()
                    + ("VORGANG_OFFEN".equals(befund.status())
                    ? "\n\nPrüfen Sie den unklaren Vorgang: archiv verwaltung vorgang pruefen --mandant <code>. "
                        + "Klären Sie ihn danach mit archiv verwaltung vorgang klaeren --mandant <code> "
                        + "--vorgang-id <id> --entscheid <abgeschlossen|verworfen> --grund <Kategorie>."
                    : "\n\nBenachrichtigen Sie den Betreiber zur Klärung.");
            case VERWALTUNGSALARM -> "Aktion: " + befund.status() + "\nAnzahl: " + switch (befund.status()) {
                case "VERWALTUNG_AKTIONEN" -> 10;
                case "VERWALTUNG_VERWEIGERUNGEN" -> 5;
                default -> 1;
            } + "\nZeit: "
                    + java.util.Objects.requireNonNull(befund.erstmals(), "Zeit des Verwaltungsalarms fehlt")
                    + "\nVorgang: " + befund.gegenstand()
                    + "\n\nBenachrichtigen Sie den Betreiber zur Klärung.";
            case PASSKEY -> "Aktion: " + befund.status() + "\nBenutzer: " + benutzerKennung(befund.gegenstand())
                    + "\nPasskey: " + befund.gegenstand() + "\nEingerichtet: "
                    + (befund.erstmals() == null ? "unbekannt" : befund.erstmals().toString())
                    + "\n\nEin Benutzer dieses Mandanten hat einen neuen Passkey eingerichtet. Falls Sie dies nicht "
                    + "erwartet haben, entfernen Sie in der Verwaltung beim Benutzer die Passkeys oder setzen Sie "
                    + "den Zugang zurück und benachrichtigen Sie den Betreiber.";
            case APITOKEN -> Befund.LESEABRUF_SCHWELLE_ERREICHT.equals(befund.status())
                    ? "Token-ID: " + befund.token().id()
                    + "\nZeitpunkt: " + zuercherZeit(java.util.Objects.requireNonNull(befund.erstmals()))
                    + "\n\nFür ein Lese-Token wurde ein hoher Umfang an Abrufen festgestellt. Prüfen Sie die "
                    + "Einträge im Zugriffsprotokoll. Falls der Vorgang nicht erwartet war, widerrufen Sie das Token."
                    : "Token-ID: " + befund.token().id()
                    + "\nScope: " + befund.token().scope()
                    + "\nAblauf: " + befund.token().ablauf().map(MailInhaberBenachrichtigung::zuercherZeit).orElse("ohne")
                    + "\nZeitpunkt: " + zuercherZeit(java.util.Objects.requireNonNull(befund.erstmals()))
                    + "\nAusstellende Benutzer-ID: " + befund.token().benutzer()
                    + "\n\nFalls Sie dies nicht veranlasst haben, widerrufen Sie das Token in der Verwaltung "
                    + "und benachrichtigen Sie den Betreiber.";
            case SCAN -> Befund.SFTP_SITZUNGSKONTINGENT_ERREICHT.equals(befund.status())
                    ? "Das SFTP-Sitzungskontingent wurde erreicht. Bitte prüfen Sie den vorgesehenen Zugriff für den "
                        + "Scan-Eingang."
                    : "Der Scan " + befund.gegenstand() + " konnte nicht übernommen werden ("
                        + befund.status() + "). Prüfen Sie die Datei im Fehlerverzeichnis und scannen Sie sie erneut.";
            case ZUGANG -> "Aktion: " + befund.status() + "\nZeitpunkt: "
                    + java.util.Objects.requireNonNull(befund.erstmals(), "Zeit des Zugangalarms fehlt")
                    + "\n\n" + (Befund.ZUGANG_NOTFALL.equals(befund.status())
                    ? ("landsperre".equals(befund.gegenstand())
                        ? "Die Länder-Sperre ist beim Start ausgeschaltet. "
                        : "Der Notfallschalter ist beim Start aktiv; der Zugangsschalter ist übersteuert. ")
                            + "Falls Sie dies nicht erwartet haben, prüfen Sie die Deploy-Konfiguration."
                        : "Die Zugangseinstellung wurde geändert. Falls Sie dies nicht erwartet haben, "
                        + "prüfen Sie die Zugangseinstellung und das Zugriffsprotokoll.");
            case CHAT_BUDGET -> chatBudgetText(befund);
        };
        return "Mandant: " + mandant.wert() + "\n" + was
                + (Befund.DUBLETTENPRUEFUNG_FEHLER.equals(befund.status())
                || Befund.STAPEL_ENTSCHEID_UNGUELTIG.equals(befund.status())
                || befund.quelle() == Befund.Quelle.PASSKEY || befund.quelle() == Befund.Quelle.APITOKEN
                || befund.quelle() == Befund.Quelle.ZUGANG || befund.quelle() == Befund.Quelle.CHAT_BUDGET ? "\n"
                : "\n\nZu diesem Befund kommt keine weitere Mail, bis er behoben ist.\n");
    }

    private static String chatBudgetText(Befund befund) {
        Matcher tagesTreffer = CHAT_TAGESBUDGET_STATUS.matcher(befund.status());
        if (tagesTreffer.matches()) {
            return "Das Tageskontingent des öffentlichen Chats für den Mandanten " + befund.gegenstand()
                    + " ist am " + tagesTreffer.group(3) + "." + tagesTreffer.group(2) + "."
                    + tagesTreffer.group(1) + " erschöpft.\n\nBitte prüfen Sie die Budgetentwicklung.";
        }
        Matcher treffer = CHAT_BUDGET_STATUS.matcher(befund.status());
        if (!treffer.matches()) {
            return "Das Monatsbudget des öffentlichen Chats hat eine Schwelle erreicht. "
                        + "Bitte prüfen Sie die Budgetentwicklung.";
        }
        String monat = treffer.group(3) + "." + treffer.group(2);
        return "Das Monatsbudget des öffentlichen Chats für den Mandanten " + befund.gegenstand()
                + " hat im Monat " + monat + " die Schwelle " + treffer.group(1)
                + " % erreicht.\n\nBitte prüfen Sie die Budgetentwicklung.";
    }

    private static String zuercherZeit(java.time.Instant zeit) {
        return java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm:ss z", java.util.Locale.GERMAN)
                .withZone(java.time.ZoneId.of("Europe/Zurich")).format(zeit);
    }

    /** Benutzer-ID aus dem Gegenstand «<benutzer-id>-<kennung>» eines Passkey-Befunds. */
    static String benutzerKennung(String gegenstand) {
        int trenner = gegenstand.lastIndexOf('-');
        return trenner > 0 ? gegenstand.substring(0, trenner) : gegenstand;
    }

    static String betreff(UUID dokumentId) {
        return "UriNet Archiv: Archivierung von Dokument " + dokumentId + " gescheitert";
    }

    static String text(UUID dokumentId, UUID fehlerId) {
        return "Die Archivierung des Dokuments " + dokumentId + " ist gescheitert. Das Dokument steht im Eingangskorb "
                + "mit Status ARCHIVIERUNG_FEHLER; die bestätigten Metadaten sind erhalten.\n\n"
                + "Wählen Sie dort «Wiederholen». Bleibt der Fehler bestehen, suchen Sie im Log nach der Fehler-ID "
                + fehlerId
                + ".\n";
    }
}
