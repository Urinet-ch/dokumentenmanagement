package ch.urinet.archiv.sicherheit.application;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.application.ZugriffProtokoll;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.protokoll.domain.ProtokollDetails;
import ch.urinet.archiv.protokoll.domain.ZugriffEintrag;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.sicherheit.domain.ZugangEinstellung;
import ch.urinet.archiv.verarbeitung.application.AlarmSpeicher;
import ch.urinet.archiv.verarbeitung.domain.Befund;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Status;
import jakarta.transaction.Synchronization;
import jakarta.transaction.TransactionSynchronizationRegistry;
import jakarta.transaction.Transactional;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.util.Optional;

@ApplicationScoped
public class ZugangEinstellungVerwaltung {

    private final ZugangEinstellungPort einstellungen;
    private final ZugangZustandCache zustand;
    private final ZugriffProtokoll protokoll;
    private final AlarmSpeicher alarme;
    private final MandantCode betreiberMandant;
    private final TransactionSynchronizationRegistry transaktionen;

    public ZugangEinstellungVerwaltung(ZugangEinstellungPort einstellungen, ZugangZustandCache zustand,
                                       ZugriffProtokoll protokoll, AlarmSpeicher alarme,
                                       TransactionSynchronizationRegistry transaktionen,
                                       @ConfigProperty(name = "archiv.zugang.betreiber-mandant", defaultValue = "urinet")
                                       String betreiberMandant) {
        this.einstellungen = einstellungen;
        this.zustand = zustand;
        this.protokoll = protokoll;
        this.alarme = alarme;
        this.betreiberMandant = new MandantCode(betreiberMandant);
        this.transaktionen = transaktionen;
    }

    public ZugangEinstellung lesen() {
        try {
            return einstellungen.lesen();
        } catch (ZugangSpeicherfehler e) {
            throw new FachFehler(Fehlercode.SPEICHER_NICHT_ERREICHBAR);
        }
    }

    @Transactional
    public ZugangEinstellung aendern(int version, boolean nurTailnet, boolean ausnahmeWebseiten,
                                      boolean bestaetigt, boolean tailnetWeg, String benutzer) {
        if (nurTailnet && !bestaetigt) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        if (nurTailnet && !tailnetWeg) {
            throw new FachFehler(Fehlercode.ZUGANG_NICHT_TAILNET);
        }
        try {
            ZugangEinstellungPort.Aenderung aenderung =
                    einstellungen.aendern(version, nurTailnet, ausnahmeWebseiten, benutzer);
            ZugangEinstellung vorher = aenderung.vorher();
            ZugangEinstellung aktualisiert = aenderung.aktuell();
            if (aktualisiert.version() != vorher.version()) {
                protokoll.schreiben(betreiberMandant, new ZugriffEintrag(Optional.of(benutzer),
                        Optional.of(Rolle.INHABER.name()),
                        ProtokollAktion.ZUGANG_GEAENDERT, Optional.empty(), Optional.empty(),
                        ProtokollDetails.zugangAenderung(vorher.nurTailnet(), vorher.ausnahmeWebseiten(),
                                aktualisiert.nurTailnet(), aktualisiert.ausnahmeWebseiten())));
                alarme.vormerken(betreiberMandant, new Befund(Befund.Quelle.ZUGANG,
                        "version-" + aktualisiert.version(), Befund.ZUGANG_GEAENDERT));
                transaktionen.registerInterposedSynchronization(new Synchronization() {
                    @Override
                    public void beforeCompletion() {
                    }

                    @Override
                    public void afterCompletion(int status) {
                        if (status == Status.STATUS_COMMITTED) {
                            zustand.veroeffentlichen(aktualisiert);
                        }
                    }
                });
            }
            return aktualisiert;
        } catch (ZugangVersionKonflikt e) {
            throw new FachFehler(Fehlercode.VERSION_KONFLIKT);
        } catch (ZugangSpeicherfehler e) {
            throw new FachFehler(Fehlercode.SPEICHER_NICHT_ERREICHBAR);
        }
    }
}
