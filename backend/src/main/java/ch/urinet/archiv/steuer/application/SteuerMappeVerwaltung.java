package ch.urinet.archiv.steuer.application;

import ch.urinet.archiv.ablage.domain.SteuerMappeDatei;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.konfiguration.application.Funktionen;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.steuer.domain.SteuerMappe;
import ch.urinet.archiv.steuer.domain.SteuerMappeStatus;
import ch.urinet.archiv.verarbeitung.application.AuftragService;
import ch.urinet.archiv.verarbeitung.domain.Nutzlast;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import java.time.Clock;
import java.util.Map;
import java.util.UUID;

@ApplicationScoped
public class SteuerMappeVerwaltung {
    private final SteuerMappeRepository repository;
    private final SteuerSichtfilter sichtfilter;
    private final Funktionen funktionen;
    private final AuftragService auftraege;
    private final Clock uhr;

    @Inject
    public SteuerMappeVerwaltung(SteuerMappeRepository repository, SteuerSichtfilter sichtfilter,
                                 Funktionen funktionen, AuftragService auftraege) {
        this(repository, sichtfilter, funktionen, auftraege, Clock.systemUTC());
    }

    SteuerMappeVerwaltung(SteuerMappeRepository repository, SteuerSichtfilter sichtfilter, Funktionen funktionen,
                          AuftragService auftraege, Clock uhr) {
        this.repository = repository;
        this.sichtfilter = sichtfilter;
        this.funktionen = funktionen;
        this.auftraege = auftraege;
        this.uhr = uhr;
    }

    @Transactional
    public SteuerMappe anfordern(Benutzer benutzer, int steuerjahr) {
        pruefen(benutzer, steuerjahr);
        UUID id = UUID.randomUUID();
        if (!repository.anlegen(id, steuerjahr, benutzer.id(), benutzer.rolle().name())) {
            throw new FachFehler(Fehlercode.STATUS_KONFLIKT);
        }
        auftraege.einreihen(SteuerMappeHandler.TYP, new Nutzlast(Map.of(SteuerMappeHandler.MAPPE_ID, id)));
        return repository.laden(id).orElseThrow();
    }

    public SteuerMappe status(Benutzer benutzer, int steuerjahr, UUID id) {
        pruefen(benutzer, steuerjahr);
        return repository.laden(id).filter(m -> m.steuerjahr() == steuerjahr)
                .orElseThrow(() -> new FachFehler(Fehlercode.NICHT_GEFUNDEN));
    }

    public Download download(Benutzer benutzer, int steuerjahr, UUID id) {
        SteuerMappe mappe = status(benutzer, steuerjahr, id);
        if (!mappe.herunterladbar(uhr.instant())) {
            throw new FachFehler(Fehlercode.NICHT_GEFUNDEN);
        }
        return new Download(mappe.schluessel().orElseThrow(), mappe.versionId().orElseThrow(),
                SteuerMappeDatei.schluessel(mappe.id()), mappe.sha256().orElseThrow(),
                mappe.groesse().orElseThrow());
    }

    private void pruefen(Benutzer benutzer, int steuerjahr) {
        sichtfilter.pruefen(steuerjahr);
        if (steuerjahr < 1 || steuerjahr > 9999) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        if (!funktionen.finanzVerfuegbar()) {
            throw new FachFehler(Fehlercode.NICHT_GEFUNDEN);
        }
    }

    public record Download(String schluessel, String versionId, String dateiname, String sha256, long groesse) {
    }
}
