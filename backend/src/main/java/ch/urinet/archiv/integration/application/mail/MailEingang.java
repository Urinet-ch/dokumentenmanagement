package ch.urinet.archiv.integration.application.mail;

import ch.urinet.archiv.gemeinsam.domain.Ursachen;
import ch.urinet.archiv.integration.application.mail.MailKonfigurationPort.Einstellung;
import ch.urinet.archiv.integration.domain.mail.Absenderpruefung;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantRegister;
import ch.urinet.archiv.mandant.domain.Mandant;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.application.Verschluesselung;
import ch.urinet.archiv.verarbeitung.application.InhaberBenachrichtigung;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Abruf der Postfächer aller aktiven Mandanten (Spec 02, Req 1.1; design.md «E-Mail-Eingang», «Error Handling»).
 * Ohne eingerichtetes, aktives Postfach oder ohne Datenschlüssel ruft das Archiv für den Mandanten nichts ab und sagt
 * das einmal im Log (INFO, kein Fehler, kein Alarm), bis sich der Grund ändert. Scheitert der Abruf (Verbindung, TLS,
 * Anmeldung, ein Passwort, das nicht zum Datenschlüssel passt), zählt das Archiv die Fehlschläge in Folge; ab
 * {@value #MELDEN_NACH} Fehlschlägen benachrichtigt es den Inhaber. Einen Auftrag zum Wiederholen gibt es nicht: Der
 * nächste Takt versucht es wieder. Das Passwort entschlüsselt das Archiv erst für den Abruf; es gelangt nie ins Log
 * (Req 16.7).
 */
@ApplicationScoped
public class MailEingang {

    static final int MELDEN_NACH = 6;
    private static final int MAX_NACHRICHTEN_PRO_ABRUF = 50;
    private static final int MAX_QUARANTAENE_ALARM_MENGE = 100;

    private static final Logger LOG = Logger.getLogger(MailEingang.class);

    private final MandantRegister register;
    private final MandantKontext kontext;
    private final MailKonfigurationPort konfiguration;
    private final Verschluesselung verschluesselung;
    private final PostfachPort postfach;
    private final MailErfassen erfassen;
    private final SammelpostfachNachricht gemeinsameNachricht;
    private final SammelpostfachAbruf sammelpostfach;
    private final InhaberBenachrichtigung benachrichtigung;
    private final int maxJeAbruf;
    private final int maxQuarantaeneJeAbruf;
    private final int quarantaeneAlarmSchwelleProzent;
    private final int quarantaeneAlarmMindestmenge;
    /** Je Mandant der zuletzt gemeldete Grund, warum nichts abgerufen wird. */
    private final Map<MandantCode, String> gemeldet = new ConcurrentHashMap<>();
    private final Set<MandantCode> abrufGestoert = ConcurrentHashMap.newKeySet();
    private final Set<MandantCode> nachrichtenGestoert = ConcurrentHashMap.newKeySet();
    private final Set<MandantCode> quarantaeneAlarmAktiv = ConcurrentHashMap.newKeySet();

    @Inject
    public MailEingang(MandantRegister register, MandantKontext kontext, MailKonfigurationPort konfiguration,
                       Verschluesselung verschluesselung, PostfachPort postfach, MailErfassen erfassen,
                       SammelpostfachNachricht gemeinsameNachricht, SammelpostfachAbruf sammelpostfach,
                       InhaberBenachrichtigung benachrichtigung,
                       @ConfigProperty(name = "archiv.mail.max-je-abruf") int maxJeAbruf,
                       @ConfigProperty(name = "archiv.mail.quarantaene.max-je-abruf") int maxQuarantaeneJeAbruf,
                       @ConfigProperty(name = "archiv.mail.quarantaene.alarm-schwelle-prozent")
                       int quarantaeneAlarmSchwelleProzent,
                       @ConfigProperty(name = "archiv.mail.quarantaene.alarm-mindestmenge")
                       int quarantaeneAlarmMindestmenge) {
        if (maxJeAbruf < 1 || maxJeAbruf > MAX_NACHRICHTEN_PRO_ABRUF) {
            throw new IllegalArgumentException("archiv.mail.max-je-abruf muss zwischen 1 und "
                    + MAX_NACHRICHTEN_PRO_ABRUF + " liegen");
        }
        if (maxQuarantaeneJeAbruf < 1 || maxQuarantaeneJeAbruf > MAX_NACHRICHTEN_PRO_ABRUF) {
            throw new IllegalArgumentException("archiv.mail.quarantaene.max-je-abruf muss zwischen 1 und "
                    + MAX_NACHRICHTEN_PRO_ABRUF + " liegen");
        }
        if (quarantaeneAlarmSchwelleProzent < 1 || quarantaeneAlarmSchwelleProzent > 100) {
            throw new IllegalArgumentException("archiv.mail.quarantaene.alarm-schwelle-prozent muss zwischen 1 und "
                    + "100 liegen");
        }
        if (quarantaeneAlarmMindestmenge < 1 || quarantaeneAlarmMindestmenge > MAX_QUARANTAENE_ALARM_MENGE) {
            throw new IllegalArgumentException("archiv.mail.quarantaene.alarm-mindestmenge muss zwischen 1 und "
                    + MAX_QUARANTAENE_ALARM_MENGE + " liegen");
        }
        this.register = register;
        this.kontext = kontext;
        this.konfiguration = konfiguration;
        this.verschluesselung = verschluesselung;
        this.postfach = postfach;
        this.erfassen = erfassen;
        this.gemeinsameNachricht = gemeinsameNachricht;
        this.sammelpostfach = sammelpostfach;
        this.benachrichtigung = benachrichtigung;
        this.maxJeAbruf = maxJeAbruf;
        this.maxQuarantaeneJeAbruf = maxQuarantaeneJeAbruf;
        this.quarantaeneAlarmSchwelleProzent = quarantaeneAlarmSchwelleProzent;
        this.quarantaeneAlarmMindestmenge = quarantaeneAlarmMindestmenge;
    }

    public MailEingang(MandantRegister register, MandantKontext kontext, MailKonfigurationPort konfiguration,
                       Verschluesselung verschluesselung, PostfachPort postfach, MailErfassen erfassen,
                       SammelpostfachNachricht gemeinsameNachricht, SammelpostfachAbruf sammelpostfach,
                       InhaberBenachrichtigung benachrichtigung, int maxJeAbruf) {
        this(register, kontext, konfiguration, verschluesselung, postfach, erfassen, gemeinsameNachricht,
                sammelpostfach, benachrichtigung, maxJeAbruf, 10, 50, 5);
    }

    public MailEingang(MandantRegister register, MandantKontext kontext, MailKonfigurationPort konfiguration,
                       Verschluesselung verschluesselung, PostfachPort postfach, MailErfassen erfassen,
                       SammelpostfachNachricht gemeinsameNachricht, SammelpostfachAbruf sammelpostfach,
                       InhaberBenachrichtigung benachrichtigung, int maxJeAbruf, int maxQuarantaeneJeAbruf,
                       int quarantaeneAlarmSchwelleProzent) {
        this(register, kontext, konfiguration, verschluesselung, postfach, erfassen, gemeinsameNachricht,
                sammelpostfach, benachrichtigung, maxJeAbruf, maxQuarantaeneJeAbruf,
                quarantaeneAlarmSchwelleProzent, 5);
    }

    public MailEingang(MandantRegister register, MandantKontext kontext, MailKonfigurationPort konfiguration,
                       Verschluesselung verschluesselung, PostfachPort postfach, MailErfassen erfassen,
                       InhaberBenachrichtigung benachrichtigung, int maxJeAbruf) {
        this(register, kontext, konfiguration, verschluesselung, postfach, erfassen, null, null, benachrichtigung,
                maxJeAbruf);
    }

    /** Bezug des Chiffrats in {@code integration_mail.passwort_verschluesselt} (bindet es an den Mandanten). */
    public static String bezug(MandantCode mandant) {
        return "integration_mail.passwort:" + mandant.wert();
    }

    /** Ein Takt über alle aktiven Mandanten; ein Fehler bei einem Mandanten hält die anderen nicht auf. */
    public void abrufen() {
        for (Mandant mandant : register.aktive()) {
            try {
                abrufen(mandant.code());
            } catch (RuntimeException e) {
                LOG.warnf("Mail-Eingang für Mandant %s fehlgeschlagen, ursache=%s", mandant.code().wert(),
                        Ursachen.ketteMitMeldung(e));
            }
        }
        if (sammelpostfach != null) {
            sammelpostfach.abrufen();
        }
    }

    /** @return verarbeitete und gescheiterte Nachrichten; leer, wenn nichts abgerufen wurde */
    public Optional<PostfachPort.Abruf> abrufen(MandantCode mandant) {
        Optional<Einstellung> einstellung = konfiguration.laden(mandant).filter(Einstellung::aktiv);
        if (einstellung.isEmpty()) {
            abrufGestoert.remove(mandant);
            nachrichtenGestoert.remove(mandant);
            einmalMelden(mandant, "kein aktives Postfach eingerichtet");
            quarantaeneAlarmAktiv.remove(mandant);
            return Optional.empty();
        }
        if (!verschluesselung.verfuegbar()) {
            einmalMelden(mandant, "Datenschlüssel archiv_data_key fehlt");
            return Optional.empty();
        }
        String passwort;
        try {
            passwort = new String(verschluesselung.entschluesseln(einstellung.get().passwortVerschluesselt(),
                    bezug(mandant)), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            // Schlüssel gewechselt oder Chiffrat beschädigt: ein Ausfall wie eine gescheiterte Anmeldung
            fehlschlag(mandant, "Passwort passt nicht zum Datenschlüssel, Postfach neu einrichten", e);
            return Optional.empty();
        }
        gemeldet.remove(mandant);
        try {
            PostfachPort.Abruf abruf = postfach.abrufen(einstellung.get().postfach(), passwort, maxJeAbruf,
                    maxQuarantaeneJeAbruf, einstellung.get().zulassung(),
                    new PostfachPort.Verarbeiter() {
                        @Override
                        public PostfachPort.Ziel verarbeiten(PostfachPort.Nachricht nachricht) {
                            return kontext.mit(mandant, () -> gemeinsameNachricht.mandantenpostfachErfassen(mandant, nachricht,
                                    einstellung.get().zulassung()));
                        }

                        @Override
                        public void zerlegungAbgelehnt(String messageId, Absenderpruefung absenderpruefung) {
                            kontext.mit(mandant, () -> {
                                erfassen.zerlegungAbgelehnt(mandant, messageId, absenderpruefung);
                                return null;
                            });
                        }
                    });
            konfiguration.erfolgreich(mandant);
                    abrufGestoert.remove(mandant);
            nachrichtenFehler(mandant, abruf);
            quarantaeneAlarmPruefen(mandant, abruf);
            if (abruf.verarbeitet() + abruf.gescheitert() > 0) {
                LOG.infof("Mail-Eingang: mandant=%s verarbeitet=%d gescheitert=%d quarantäne=%d",
                        mandant.wert(), abruf.verarbeitet(), abruf.gescheitert(), abruf.quarantaene());
            }
            return Optional.of(abruf);
        } catch (PostfachNichtErreichbar e) {
            fehlschlag(mandant, e.getMessage(), e.getCause());
            return Optional.empty();
        }
    }

    private void quarantaeneAlarmPruefen(MandantCode mandant, PostfachPort.Abruf abruf) {
        if (abruf.verarbeitet() < quarantaeneAlarmMindestmenge) {
            return;
        }
        boolean schwelleErreicht = (long) abruf.quarantaene() * 100
                >= (long) quarantaeneAlarmSchwelleProzent * abruf.verarbeitet();
        if (schwelleErreicht) {
            if (!quarantaeneAlarmAktiv.contains(mandant)
                    && benachrichtigung.mailQuarantaeneRate(mandant, abruf.quarantaene(), abruf.verarbeitet(),
                    quarantaeneAlarmSchwelleProzent)) {
                quarantaeneAlarmAktiv.add(mandant);
            }
        } else {
            quarantaeneAlarmAktiv.remove(mandant);
        }
    }

    private void fehlschlag(MandantCode mandant, String stelle, Throwable ursache) {
        int folge = konfiguration.fehlschlagZaehlen(mandant);
        LOG.warnf("Mail-Eingang: Abruf für Mandant %s gescheitert (%d in Folge), stelle=%s, ursache=%s",
                mandant.wert(), folge, stelle, Ursachen.ketteMitMeldung(ursache));
        if (folge >= MELDEN_NACH && !abrufGestoert.contains(mandant)
                && benachrichtigung.mailAbrufGestoert(mandant, folge)) {
            abrufGestoert.add(mandant);
        }
    }

    private void nachrichtenFehler(MandantCode mandant, PostfachPort.Abruf abruf) {
        if (abruf.wiederholtGescheitert() > 0) {
            LOG.warnf("Mail-Eingang: Mandant %s hat erneut nicht verarbeitete Nachrichten", mandant.wert());
            if (!nachrichtenGestoert.contains(mandant)
                    && benachrichtigung.mailNachrichtenGestoert(mandant, abruf.wiederholtGescheitert())) {
                nachrichtenGestoert.add(mandant);
            }
        } else if (abruf.gescheitert() == 0 && abruf.zurueckgestellt() == 0) {
            nachrichtenGestoert.remove(mandant);
        }
    }

    private void einmalMelden(MandantCode mandant, String grund) {
        if (!grund.equals(gemeldet.put(mandant, grund))) {
            LOG.infof("Mail-Eingang für Mandant %s ruht: %s", mandant.wert(), grund);
        }
    }
}
