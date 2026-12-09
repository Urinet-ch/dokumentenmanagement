package ch.urinet.archiv.export.application;

import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.ablage.domain.VorsignierteUrl;
import ch.urinet.archiv.export.domain.Export;
import ch.urinet.archiv.export.domain.Geschaeftsjahr;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.konfiguration.application.KonfigurationLesen;
import ch.urinet.archiv.konfiguration.application.Funktionen;
import ch.urinet.archiv.konfiguration.domain.SteuerMandantenart;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.application.Berechtigung;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.steuerunterlagen.application.JahresfreigabeRepository;
import ch.urinet.archiv.steuerunterlagen.domain.Jahresfreigabe;
import ch.urinet.archiv.verarbeitung.application.AuftragService;
import ch.urinet.archiv.verarbeitung.domain.Nutzlast;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Anwendungsfälle des Jahresexports über die API (Spec 02, Req 7.1–7.3, 7.5; design.md «Jahresexport»). Zuerst das
 * Recht ({@link Exportrecht}): {@code mitarbeiter} und {@code geschaeftsstelle} erhalten 403 {@code NICHT_ERLAUBT} mit
 * Eintrag {@code VERWEIGERT} (Req 10.7), bevor etwas gelesen oder eingereiht wird. Anfordern legt den Export an,
 * protokolliert {@code EXPORTIEREN} und reiht {@code EXPORT_JAHR} ein, alles in einer Transaktion. Je Mandant ist
 * höchstens ein Export zugleich offen (sonst 409 {@code STATUS_KONFLIKT}), weil ein Export alle Belege eines Jahres
 * liest und Stufe A nur einen Worker hat.
 */
@ApplicationScoped
public class ExportVerwaltung {

    public static final int LISTE = 20;

    private final ExportRepository repository;
    private final ExportProtokoll protokoll;
    private final AuftragService auftraege;
    private final AblagePort ablage;
    private final Berechtigung berechtigung;
    private final Clock uhr;
    private final Funktionen funktionen;
    private final KonfigurationLesen konfiguration;
    private final JahresfreigabeRepository jahresfreigaben;

    @Inject
    public ExportVerwaltung(ExportRepository repository, ExportProtokoll protokoll, AuftragService auftraege,
                            AblagePort ablage, Berechtigung berechtigung, Funktionen funktionen,
                            KonfigurationLesen konfiguration, JahresfreigabeRepository jahresfreigaben) {
        this(repository, protokoll, auftraege, ablage, berechtigung, funktionen, konfiguration, jahresfreigaben,
                Clock.systemUTC());
    }

    ExportVerwaltung(ExportRepository repository, ExportProtokoll protokoll, AuftragService auftraege,
                     AblagePort ablage, Berechtigung berechtigung, Funktionen funktionen,
                     KonfigurationLesen konfiguration, JahresfreigabeRepository jahresfreigaben, Clock uhr) {
        this.repository = repository;
        this.protokoll = protokoll;
        this.auftraege = auftraege;
        this.ablage = ablage;
        this.berechtigung = berechtigung;
        this.funktionen = funktionen;
        this.konfiguration = konfiguration;
        this.jahresfreigaben = jahresfreigaben;
        this.uhr = uhr;
    }

    /** Ein Export mit der Download-Adresse, falls er fertig und nicht abgelaufen ist. */
    public record Abruf(Export export, Optional<VorsignierteUrl> adresse, boolean apiDownload) {
    }

    @Transactional
    public Export anfordern(Benutzer benutzer, Integer geschaeftsjahr) {
        pruefen(benutzer);
        if (geschaeftsjahr == null || !Geschaeftsjahr.gueltig(geschaeftsjahr)) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        jahresfreigabePruefen(benutzer, geschaeftsjahr);
        UUID id = UUID.randomUUID();
        if (!repository.anlegen(id, geschaeftsjahr, benutzer.id(), benutzer.rolle().name())) {
            throw new FachFehler(Fehlercode.STATUS_KONFLIKT);
        }
        protokoll.angefordert(id);
        auftraege.einreihen(ExportJahrHandler.TYP, new Nutzlast(Map.of(ExportJahrHandler.EXPORT_ID, id)));
        return repository.laden(id).orElseThrow();
    }

    @Transactional
    public List<Export> liste(Benutzer benutzer) {
        pruefen(benutzer);
        if (!privaterTreuhender(benutzer)) {
            return repository.neueste(LISTE);
        }
        return repository.neuesteEigeneFreigegebene(LISTE, benutzer.id(), Rolle.TREUHAENDER.name());
    }

    /**
     * Export mit Adresse (Req 7.2): nur für einen fertigen, nicht abgelaufenen Export, gültig bis 24 Stunden nach der
     * Fertigstellung; jede ausgegebene Adresse protokolliert {@code HERUNTERLADEN} mit der SHA-256 des ZIP. Ein
     * unbekannter Export ergibt 404.
     */
    @Transactional
    public Abruf abrufen(Benutzer benutzer, MandantCode mandant, UUID id) {
        pruefen(benutzer);
        Export export = repository.laden(id).orElseThrow(() -> new FachFehler(Fehlercode.NICHT_GEFUNDEN));
        eigenenExportPruefen(benutzer, export);
        jahresfreigabePruefen(benutzer, export.geschaeftsjahr());
        if (!export.herunterladbar(uhr.instant())) {
            return new Abruf(export, Optional.empty(), false);
        }
        if (apiDownload(benutzer)) {
            return new Abruf(export, Optional.empty(), true);
        }
        VorsignierteUrl adresse = ablage.exportUrl(mandant, export.schluessel().orElseThrow(),
                export.versionId().orElseThrow(), export.gueltigBis().orElseThrow(),
                "jahresexport-" + mandant.wert() + "-" + export.geschaeftsjahr() + ".zip");
        protokoll.heruntergeladen(id, export.sha256().orElseThrow());
        return new Abruf(export, Optional.of(adresse), false);
    }

    /** Prüft die Berechtigung unmittelbar vor dem geschützten API-Stream. */
    @Transactional
    public Export dateiAbrufen(Benutzer benutzer, MandantCode mandant, UUID id) {
        pruefen(benutzer);
        Export export = repository.laden(id).orElseThrow(() -> new FachFehler(Fehlercode.NICHT_GEFUNDEN));
        eigenenExportPruefen(benutzer, export);
        jahresfreigabePruefen(benutzer, export.geschaeftsjahr());
        if (!export.herunterladbar(uhr.instant())
                || !ablage.exportVorhanden(mandant, export.schluessel().orElseThrow(),
                        export.versionId().orElseThrow(), export.groesse().orElseThrow())) {
            throw new FachFehler(Fehlercode.NICHT_GEFUNDEN);
        }
        protokoll.heruntergeladen(id, export.sha256().orElseThrow());
        return export;
    }

    /**
     * Exportrecht (Req 7.5): sonst 403 mit Eintrag {@code VERWEIGERT}. Die REST-Schicht ruft es vor jeder Prüfung der
     * Eingabe auf (ID, Body), damit Benutzer ohne Recht immer 403 erhalten, nie 400 oder 404 (Req 10.7).
     */
    public void pruefen(Benutzer benutzer) {
        if (!Exportrecht.erlaubt(benutzer.rolle())) {
            berechtigung.ohneZugang(Optional.of(benutzer.id()), Optional.of(benutzer.rolle()), Optional.empty());
        }
        if (!funktionen.finanzVerfuegbar()) {
            throw new FachFehler(Fehlercode.NICHT_GEFUNDEN);
        }
    }

    private void jahresfreigabePruefen(Benutzer benutzer, int jahr) {
        if (privaterTreuhender(benutzer) && !jahresfreigabeAktiv(benutzer, jahr)) {
            zugriffVerbergen(benutzer);
        }
    }

    private boolean jahresfreigabeAktiv(Benutzer benutzer, int jahr) {
        return jahresfreigaben.letzterStand(jahr, benutzer.id()).filter(Jahresfreigabe::aktiv).isPresent();
    }

    private void eigenenExportPruefen(Benutzer benutzer, Export export) {
        if (privaterTreuhender(benutzer)
                && (!export.benutzer().equals(benutzer.id()) || !export.rolle().equals(Rolle.TREUHAENDER.name()))) {
            zugriffVerbergen(benutzer);
        }
    }

    private void zugriffVerbergen(Benutzer benutzer) {
        try {
            berechtigung.ohneZugang(Optional.of(benutzer.id()), Optional.of(benutzer.rolle()), Optional.empty());
        } catch (FachFehler fehler) {
            if (fehler.code() != Fehlercode.NICHT_ERLAUBT) {
                throw fehler;
            }
        }
        throw new FachFehler(Fehlercode.NICHT_GEFUNDEN);
    }

    private boolean privaterTreuhender(Benutzer benutzer) {
        return benutzer.rolle() == Rolle.TREUHAENDER
                && konfiguration.aktuell().steuer().mandantenart() == SteuerMandantenart.PRIVAT;
    }

    private boolean apiDownload(Benutzer benutzer) {
        return benutzer.rolle() == Rolle.TREUHAENDER
                && konfiguration.aktuell().steuer().mandantenart() == SteuerMandantenart.PRIVAT;
    }
}
