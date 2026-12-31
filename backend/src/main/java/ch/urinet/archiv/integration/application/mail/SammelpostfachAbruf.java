package ch.urinet.archiv.integration.application.mail;

import ch.urinet.archiv.gemeinsam.domain.Ursachen;
import ch.urinet.archiv.integration.application.mail.PostfachPort.Nachricht;
import ch.urinet.archiv.integration.application.mail.PostfachPort.Ziel;
import ch.urinet.archiv.integration.domain.mail.Absenderpruefung;
import ch.urinet.archiv.integration.domain.mail.BetreffZuordnung;
import ch.urinet.archiv.integration.domain.mail.Postfach;
import ch.urinet.archiv.integration.domain.mail.SammelpostfachQuarantaeneGrund;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantRegister;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.application.Verschluesselung;
import ch.urinet.archiv.verarbeitung.application.InhaberBenachrichtigung;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Arrays;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/** Pollt das globale Postfach und routet nur bestätigte Absender in ihren aktiven Zielmandanten. */
@ApplicationScoped
public class SammelpostfachAbruf {

    private static final int MAX_NACHRICHTEN_PRO_ABRUF = 50;
    private static final Logger LOG = Logger.getLogger(SammelpostfachAbruf.class);

    private final SammelpostfachRegister register;
    private final AbsenderZuordnung absenderZuordnung;
    private final MandantRegister mandanten;
    private final MandantKontext kontext;
    private final Verschluesselung verschluesselung;
    private final PostfachPort postfach;
    private final SammelpostfachNachricht nachricht;
    private final InhaberBenachrichtigung benachrichtigung;
    private final AtomicInteger abrufFehler = new AtomicInteger();
    private final AtomicBoolean abrufGestoert = new AtomicBoolean();
    private final AtomicBoolean nachrichtenGestoert = new AtomicBoolean();
    private Instant zuletztGeaendert;
    private final int maxJeAbruf;

    public SammelpostfachAbruf(SammelpostfachRegister register, AbsenderZuordnung absenderZuordnung,
                               MandantRegister mandanten, MandantKontext kontext, Verschluesselung verschluesselung,
                               PostfachPort postfach, SammelpostfachNachricht nachricht,
                               InhaberBenachrichtigung benachrichtigung,
                               @ConfigProperty(name = "archiv.mail.max-je-abruf") int maxJeAbruf) {
        if (maxJeAbruf < 1 || maxJeAbruf > MAX_NACHRICHTEN_PRO_ABRUF) {
            throw new IllegalArgumentException("archiv.mail.max-je-abruf muss zwischen 1 und "
                    + MAX_NACHRICHTEN_PRO_ABRUF + " liegen");
        }
        this.register = register;
        this.absenderZuordnung = absenderZuordnung;
        this.mandanten = mandanten;
        this.kontext = kontext;
        this.verschluesselung = verschluesselung;
        this.postfach = postfach;
        this.nachricht = nachricht;
        this.benachrichtigung = benachrichtigung;
        this.maxJeAbruf = maxJeAbruf;
    }

    public void abrufen() {
        try {
            Optional<SammelpostfachRegister.Einstellung> einstellung = register.laden()
                    .filter(SammelpostfachRegister.Einstellung::aktiv);
            if (einstellung.isEmpty()) {
                abrufFehler.set(0);
                abrufGestoert.set(false);
                nachrichtenGestoert.set(false);
                zuletztGeaendert = null;
                return;
            }
            Instant geaendert = einstellung.get().geaendert();
            if (!geaendert.equals(zuletztGeaendert)) {
                abrufFehler.set(0);
                abrufGestoert.set(false);
                nachrichtenGestoert.set(false);
                zuletztGeaendert = geaendert;
            }
            if (!verschluesselung.verfuegbar()) {
                LOG.info("Sammelpostfach ruht: Datenschlüssel archiv_data_key fehlt");
                return;
            }
            byte[] passwortKlar;
            try {
                passwortKlar = verschluesselung.entschluesseln(einstellung.get().passwortVerschluesselt(),
                        SammelpostfachEinrichten.BEZUG);
            } catch (IllegalArgumentException e) {
                abrufFehlgeschlagen(e);
                return;
            }
            String passwort = new String(passwortKlar, StandardCharsets.UTF_8);
            Arrays.fill(passwortKlar, (byte) 0);
            PostfachPort.Abruf abruf = postfach.abrufen(einstellung.get().postfach(), passwort, maxJeAbruf,
                    new PostfachPort.Verarbeiter() {
                        @Override
                        public Ziel verarbeiten(Nachricht mail) {
                            return weiterleiten(mail);
                        }

                        @Override
                        public void zerlegungAbgelehnt(String messageId, Absenderpruefung pruefung,
                                                       Optional<String> absender) {
                            Optional<MandantCode> ziel = pruefung.bestaetigt()
                                    ? absenderZuordnung.mandant(absender) : Optional.empty();
                            if (ziel.isPresent() && mandanten.aktive().stream()
                                    .anyMatch(m -> m.code().equals(ziel.get()))) {
                                kontext.mit(ziel.get(), () -> {
                                    nachricht.zerlegungAbgelehnt(ziel.get(), messageId, pruefung);
                                    return null;
                                });
                            } else {
                                nachricht.ablehnen(messageId, pruefung.bestaetigt()
                                        ? SammelpostfachQuarantaeneGrund.ABSENDER
                                        : SammelpostfachQuarantaeneGrund.NICHT_BESTAETIGT);
                            }
                        }
                    });
            abrufFehler.set(0);
            abrufGestoert.set(false);
            nachrichtenFehler(abruf);
            if (abruf.verarbeitet() + abruf.gescheitert() > 0) {
                LOG.infof("Sammelpostfach-Abruf: verarbeitet=%d gescheitert=%d",
                        abruf.verarbeitet(), abruf.gescheitert());
            }
        } catch (RuntimeException e) {
            abrufFehlgeschlagen(e);
        }
    }

    private void abrufFehlgeschlagen(RuntimeException ursache) {
        int folge = abrufFehler.incrementAndGet();
        LOG.warnf("Sammelpostfach-Abruf fehlgeschlagen (%d in Folge), ursache=%s",
                folge, Ursachen.ketteMitMeldung(ursache));
        if (folge >= MailEingang.MELDEN_NACH && !abrufGestoert.get()
                && benachrichtigung.sammelpostfachGestoert(folge)) {
            abrufGestoert.set(true);
        }
    }

    private void nachrichtenFehler(PostfachPort.Abruf abruf) {
        if (abruf.wiederholtGescheitert() > 0) {
            LOG.warn("Sammelpostfach hat erneut nicht verarbeitete Nachrichten");
            if (!nachrichtenGestoert.get()
                    && benachrichtigung.sammelpostfachNachrichtenGestoert(abruf.wiederholtGescheitert())) {
                nachrichtenGestoert.set(true);
            }
        } else if (abruf.gescheitert() == 0 && abruf.zurueckgestellt() == 0) {
            nachrichtenGestoert.set(false);
        }
    }

    private Ziel weiterleiten(Nachricht mail) {
        if (!mail.absenderBestaetigt()) {
            return nachricht.ablehnen(mail, SammelpostfachQuarantaeneGrund.NICHT_BESTAETIGT);
        }
        Optional<String> adresse = absenderZuordnung.normalisieren(mail.absender());
        if (adresse.isEmpty()) {
            return nachricht.ablehnen(mail, SammelpostfachQuarantaeneGrund.ABSENDER);
        }
        Optional<MandantCode> zugeordnet = absenderZuordnung.mandant(adresse);
        if (nachricht.abweichendeZuordnung(mail, adresse.get(), zugeordnet)) {
            return nachricht.ablehnen(mail, SammelpostfachQuarantaeneGrund.MESSAGE_ID_ABSENDER_ABWEICHEND);
        }
        if (zugeordnet.isEmpty()) {
            return nachricht.ablehnen(mail, SammelpostfachQuarantaeneGrund.ABSENDER);
        }
        MandantCode zielmandant = zugeordnet.get();
        Set<String> aktiveCodes = mandanten.aktive().stream().map(m -> m.code().wert())
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
        if (!aktiveCodes.contains(zielmandant.wert())) {
            return nachricht.ablehnen(mail, SammelpostfachQuarantaeneGrund.ABSENDER);
        }
        Optional<String> betreffcode = BetreffZuordnung.mandant(mail.betreff().orElse(null));
        if (betreffcode.filter(aktiveCodes::contains).filter(code -> !code.equals(zielmandant.wert())).isPresent()) {
            return nachricht.ablehnen(mail, SammelpostfachQuarantaeneGrund.BETREFF_ABWEICHEND);
        }
        String absender = adresse.get();
        return kontext.mit(zielmandant, () -> nachricht.erfassen(zielmandant, mail, absender));
    }
}
