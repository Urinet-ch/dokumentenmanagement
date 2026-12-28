package ch.urinet.archiv.protokoll.application;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.protokoll.domain.IpAdresse;
import ch.urinet.archiv.protokoll.domain.ProtokollFilter;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.protokoll.domain.ProtokollDetails;
import ch.urinet.archiv.protokoll.domain.ProtokollZeile;
import ch.urinet.archiv.protokoll.domain.VerzeichnisEintrag;
import ch.urinet.archiv.protokoll.domain.ZugriffEintrag;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import java.util.List;
import java.util.Optional;

/**
 * Einsicht ins Zugriffsprotokoll und Benutzerverzeichnis des eigenen Mandanten (A13, nur Inhaber; Req 2.19, 10.5,
 * 10.10). Den Austritt einer Person erfasst ebenfalls der Inhaber: Er beendet die Zuordnung mit einer neuen Zeile.
 */
@ApplicationScoped
public class ProtokollEinsicht {

    private final ProtokollAbfrage abfrage;
    private final BenutzerVerzeichnis verzeichnis;
    private final ZugriffProtokoll protokoll;

    public ProtokollEinsicht(ProtokollAbfrage abfrage, BenutzerVerzeichnis verzeichnis, ZugriffProtokoll protokoll) {
        this.abfrage = abfrage;
        this.verzeichnis = verzeichnis;
        this.protokoll = protokoll;
    }

    @Transactional
    public ProtokollZeile.Seite suchen(ProtokollFilter filter, String benutzer, Optional<String> rolle,
                                       Optional<IpAdresse> ip) {
        ProtokollZeile.Seite seite = abfrage.suchen(filter);
        var details = new ProtokollDetails.ProtokollEinsicht(filter.von().isPresent(), filter.bis().isPresent(),
                filter.benutzer().isPresent(), filter.dokumentId().isPresent(), filter.aktion().isPresent(),
                filter.seite(), seite.gesamt(), false);
        protokoll.schreiben(new ZugriffEintrag(Optional.of(benutzer), rolle, ProtokollAktion.PROTOKOLL_EINSICHT,
                Optional.empty(), ip, ProtokollDetails.protokollEinsicht(details)));
        return seite;
    }

    @Transactional
    public List<VerzeichnisEintrag> verzeichnis(String benutzer, Optional<String> rolle, Optional<IpAdresse> ip) {
        List<VerzeichnisEintrag> zeilen = verzeichnis.liste();
        protokoll.schreiben(new ZugriffEintrag(Optional.of(benutzer), rolle, ProtokollAktion.PROTOKOLL_EINSICHT,
                Optional.empty(), ip, ProtokollDetails.KEINE));
        return zeilen;
    }

    @Transactional
    public List<ProtokollZeile> auskunft(String betroffenePerson, String akteur, Optional<String> rolle,
                                         Optional<IpAdresse> ip) {
        if (betroffenePerson == null || betroffenePerson.isBlank()
                || betroffenePerson.length() > ProtokollFilter.MAX_BENUTZER_LAENGE
                || verzeichnis.letzter(Optional.empty(), betroffenePerson).isEmpty()) {
            throw new FachFehler(Fehlercode.NICHT_GEFUNDEN);
        }
        List<ProtokollZeile> zeilen = abfrage.auskunft(betroffenePerson);
        var details = new ProtokollDetails.ProtokollEinsicht(false, false, true, false, false, 0, zeilen.size(), true);
        protokoll.schreiben(new ZugriffEintrag(Optional.of(akteur), rolle, ProtokollAktion.PROTOKOLL_EINSICHT,
                Optional.empty(), ip, ProtokollDetails.protokollEinsicht(details)));
        return zeilen;
    }

    /**
     * Austritt einer Person: neue Zeile mit Name und Rolle der letzten, gültig ab deren Beginn bis «jetzt». Unbekannte
     * Kennung → {@code NICHT_GEFUNDEN}; schon beendet oder ein API-Token (endet mit dem Widerruf, A14) →
     * {@code STATUS_KONFLIKT}.
     */
    @Transactional
    public void austritt(String benutzer, Optional<String> erfasstVon) {
        if (benutzer == null || benutzer.isBlank() || benutzer.length() > ProtokollFilter.MAX_BENUTZER_LAENGE) {
            throw new FachFehler(Fehlercode.NICHT_GEFUNDEN);
        }
        // vor dem Lesen: zwei Austritte nacheinander, eine laufende Aktion der Person zuerst festgeschrieben
        verzeichnis.sperren(Optional.empty(), benutzer, BenutzerVerzeichnis.Sperre.ABSCHLUSS);
        VerzeichnisEintrag letzter = verzeichnis.letzter(Optional.empty(), benutzer)
                .orElseThrow(() -> new FachFehler(Fehlercode.NICHT_GEFUNDEN));
        if (letzter.beendet() || VerzeichnisEintrag.istToken(benutzer)) {
            throw new FachFehler(Fehlercode.STATUS_KONFLIKT);
        }
        verzeichnis.einfuegen(Optional.empty(), new BenutzerVerzeichnis.Neu(benutzer, letzter.name(), letzter.rolle(),
                Optional.of(letzter.gueltigVon()), true, VerzeichnisEintrag.Anlass.AUSTRITT, erfasstVon));
    }
}
