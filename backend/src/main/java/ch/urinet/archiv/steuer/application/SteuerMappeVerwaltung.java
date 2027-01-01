package ch.urinet.archiv.steuer.application;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.gemeinsam.application.WiederholungsSchutz;
import ch.urinet.archiv.sicherheit.application.Berechtigung;
import ch.urinet.archiv.sicherheit.domain.Aktion;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Ergebnis;
import ch.urinet.archiv.sicherheit.domain.Rechtematrix;
import ch.urinet.archiv.steuer.domain.SteuerMappe;
import ch.urinet.archiv.steuer.domain.SteuerMappeStatus;
import ch.urinet.archiv.steuerunterlagen.domain.SteuerAktion;
import ch.urinet.archiv.verarbeitung.application.AuftragService;
import ch.urinet.archiv.verarbeitung.domain.Nutzlast;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import java.time.Clock;
import java.util.Map;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

@ApplicationScoped
public class SteuerMappeVerwaltung {
    private final SteuerMappeRepository repository;
    private final SteuerSichtfilter sichtfilter;
    private final SteuerkategorienAbfrage kategorien;
    private final AuftragService auftraege;
    private final Berechtigung berechtigung;
    private final WiederholungsSchutz wiederholungen;
    private final Clock uhr;

    @Inject
    public SteuerMappeVerwaltung(SteuerMappeRepository repository, SteuerSichtfilter sichtfilter,
                                 SteuerkategorienAbfrage kategorien, AuftragService auftraege,
                                 Berechtigung berechtigung, WiederholungsSchutz wiederholungen) {
        this(repository, sichtfilter, kategorien, auftraege, berechtigung, wiederholungen, Clock.systemUTC());
    }

    SteuerMappeVerwaltung(SteuerMappeRepository repository, SteuerSichtfilter sichtfilter, SteuerkategorienAbfrage kategorien,
                          AuftragService auftraege, Berechtigung berechtigung, Clock uhr) {
        this(repository, sichtfilter, kategorien, auftraege, berechtigung, null, uhr);
    }

    SteuerMappeVerwaltung(SteuerMappeRepository repository, SteuerSichtfilter sichtfilter,
                          SteuerkategorienAbfrage kategorien, AuftragService auftraege, Berechtigung berechtigung,
                          WiederholungsSchutz wiederholungen, Clock uhr) {
        this.repository = repository;
        this.sichtfilter = sichtfilter;
        this.kategorien = kategorien;
        this.auftraege = auftraege;
        this.berechtigung = berechtigung;
        this.wiederholungen = wiederholungen;
        this.uhr = uhr;
    }

    @Transactional
    public SteuerMappe anfordern(Benutzer benutzer, int steuerjahr) {
        pruefen(benutzer, steuerjahr);
        return anlegen(benutzer, steuerjahr, null, null);
    }

    @Transactional
    public SteuerMappe anfordern(Benutzer benutzer, int steuerjahr, UUID schluessel, byte[] anfrage) {
        pruefen(benutzer, steuerjahr);
        return anlegen(benutzer, steuerjahr, schluessel, anfrage);
    }

    private SteuerMappe anlegen(Benutzer benutzer, int steuerjahr, UUID schluessel, byte[] anfrage) {
        UUID id = UUID.randomUUID();
        if (schluessel != null) {
            WiederholungsSchutz.Reservierung reservierung = wiederholungen.starten(benutzer.id(),
                    "POST /api/v1/steuerjahre/{jahr}/mappen", schluessel, anfrage, id);
            if (!reservierung.neu()) {
                return repository.laden(reservierung.ergebnisId())
                        .filter(mappe -> mappe.steuerjahr() == steuerjahr)
                        .orElseThrow(() -> new IllegalStateException("Steuermappe der Wiederholungsanfrage fehlt"));
            }
            id = reservierung.ergebnisId();
        }
        if (!repository.anlegen(id, steuerjahr, benutzer.id(), benutzer.rolle().name())) {
            throw new FachFehler(Fehlercode.STATUS_KONFLIKT);
        }
        auftraege.einreihen(SteuerMappeHandler.TYP, new Nutzlast(Map.of(SteuerMappeHandler.MAPPE_ID, id)));
        return repository.laden(id).orElseThrow();
    }

    @Transactional
    public SteuerMappe status(Benutzer benutzer, int steuerjahr, UUID id) {
        rollePruefen(benutzer);
        return sichtbarerAbruf(() -> {
            pruefen(benutzer, steuerjahr);
            SteuerMappe mappe = repository.laden(id).filter(m -> m.steuerjahr() == steuerjahr)
                    .orElseThrow(() -> new FachFehler(Fehlercode.NICHT_GEFUNDEN));
            if (mappe.status() == SteuerMappeStatus.FERTIG) {
                quellenPruefen(mappe);
            }
            return mappe;
        });
    }

    @Transactional
    public SteuerMappe status(Benutzer benutzer, UUID id) {
        rollePruefen(benutzer);
        return sichtbarerAbruf(() -> {
            SteuerMappe mappe = repository.laden(id)
                    .orElseThrow(() -> new FachFehler(Fehlercode.NICHT_GEFUNDEN));
            pruefen(benutzer, mappe.steuerjahr());
            if (mappe.status() == SteuerMappeStatus.FERTIG) {
                quellenPruefen(mappe);
            }
            return mappe;
        });
    }

    private <T> T sichtbarerAbruf(Supplier<T> abruf) {
        try {
            return abruf.get();
        } catch (FachFehler fehler) {
            if (fehler.code() == Fehlercode.NICHT_ERLAUBT) {
                throw new FachFehler(Fehlercode.NICHT_GEFUNDEN);
            }
            throw fehler;
        }
    }

    public void rollePruefen(Benutzer benutzer) {
        Ergebnis recht = Rechtematrix.ergebnis(benutzer.rolle(), Aktion.A34);
        if (recht == Ergebnis.VERBOTEN || recht == Ergebnis.NICHT_SICHTBAR) {
            berechtigung.ohneZugang(Optional.of(benutzer.id()), Optional.of(benutzer.rolle()), Optional.of(Aktion.A34));
        }
    }

    @Transactional
    public Download download(Benutzer benutzer, int steuerjahr, UUID id) {
        rollePruefen(benutzer);
        return sichtbarerAbruf(() -> {
            pruefen(benutzer, steuerjahr);
            SteuerMappe mappe = repository.laden(id).filter(m -> m.steuerjahr() == steuerjahr)
                    .orElseThrow(() -> new FachFehler(Fehlercode.NICHT_GEFUNDEN));
            if (!mappe.herunterladbar(uhr.instant())) {
                throw new FachFehler(Fehlercode.NICHT_GEFUNDEN);
            }
            List<SteuerMappeRepository.Quelle> quellen = quellenPruefen(mappe);
            return new Download(mappe.schluessel().orElseThrow(), mappe.versionId().orElseThrow(),
                    mappe.sha256().orElseThrow(), mappe.groesse().orElseThrow(), quellen);
        });
    }

    private List<SteuerMappeRepository.Quelle> quellenPruefen(SteuerMappe mappe) {
        List<SteuerMappeRepository.Quelle> quellen = repository.quellen(mappe.id());
        if (quellen.stream().map(SteuerMappeRepository.Quelle::dokumentId).distinct().count()
                != mappe.anzahlDokumente()) {
            throw new IllegalStateException("Quellen der Steuer-Mappe sind unvollständig");
        }
        sichtfilter.dokumentePruefen(mappe.steuerjahr(),
                quellen.stream().map(SteuerMappeRepository.Quelle::dokumentId).distinct().toList());
        return quellen;
    }

    private void pruefen(Benutzer benutzer, int steuerjahr) {
        sichtfilter.pruefen(SteuerAktion.A34, steuerjahr);
        if (steuerjahr < 1 || steuerjahr > 9999) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        if (!kategorien.steuerfunktionAktiv()) {
            throw new FachFehler(Fehlercode.NICHT_GEFUNDEN);
        }
    }

    public record Download(String schluessel, String versionId, String sha256, long groesse,
                           List<SteuerMappeRepository.Quelle> quellen) {
    }
}
