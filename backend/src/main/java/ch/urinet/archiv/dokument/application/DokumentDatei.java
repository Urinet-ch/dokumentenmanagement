package ch.urinet.archiv.dokument.application;

import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.ablage.domain.AblagePfad;
import ch.urinet.archiv.ablage.domain.Ablageort;
import ch.urinet.archiv.ablage.domain.Ansicht;
import ch.urinet.archiv.ablage.domain.DateiRolle;
import ch.urinet.archiv.ablage.domain.DateiSchluessel;
import ch.urinet.archiv.ablage.domain.DateiStrom;
import ch.urinet.archiv.ablage.domain.VorsignierteUrl;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.application.SichtregelAnwendung;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import java.util.UUID;
import java.util.function.Function;

/**
 * Datei eines Dokuments herunterladen (A2, Req 14.6): für normale Rollen eine vorsignierte URL für genau die
 * gespeicherte Versions-ID, höchstens {@code archiv.ablage.url-gueltigkeit} gültig; Treuhänder werden über den API-
 * Stream bedient, damit ein Widerruf vor jedem Abruf geprüft wird. Unsichtbare, fremde und verworfene Dokumente sowie
 * Dateien ohne Versions-ID ergeben 404 {@code NICHT_GEFUNDEN} (Req 1.4, 2.3). Das Protokoll
 * ({@code HERUNTERLADEN}) schreibt die REST-Schicht.
 */
@ApplicationScoped
@Transactional
public class DokumentDatei {

    private final DokumentRepository repository;
    private final AblagePort ablage;
    private final Function<Benutzer, Sichtregel> sichtregeln;

    @Inject
    public DokumentDatei(DokumentRepository repository, AblagePort ablage, SichtregelAnwendung sichtregeln) {
        this(repository, ablage, sichtregeln::fuer);
    }

    public DokumentDatei(DokumentRepository repository, AblagePort ablage) {
        this(repository, ablage, Sichtregel::fuer);
    }

    private DokumentDatei(DokumentRepository repository, AblagePort ablage,
                          Function<Benutzer, Sichtregel> sichtregeln) {
        this.repository = repository;
        this.ablage = ablage;
        this.sichtregeln = sichtregeln;
    }

    /** {@code nr} gilt für Original und Arbeitsfassung (ab 1); für PDF/A ist sie 0. */
    public VorsignierteUrl herunterladen(Benutzer benutzer, MandantCode mandant, UUID id, DateiRolle rolle, int nr,
                                         Ansicht ansicht) {
        return herunterladen(sichtregel(benutzer), mandant, id, rolle, nr, ansicht);
    }

    public Sichtregel sichtregel(Benutzer benutzer) {
        return sichtregeln.apply(benutzer);
    }

    /**
     * Öffnet für den Treuhänder die gespeicherte Version erst nach erneuter Sichtprüfung. Ein direkter Object-Storage-
     * Link könnte nach einem Widerruf weiterverwendet werden und wird darum für diese Rolle nicht ausgestellt.
     */
    public DateiDownload streamen(Benutzer benutzer, MandantCode mandant, UUID id, DateiRolle rolle, int nr,
                                  Ansicht ansicht) {
        Dateiort ort = finden(Sichtregel.fuer(benutzer), id, rolle, nr);
        return new DateiDownload(ablage.oeffnen(mandant, ort.ort(), ort.schluessel(), ort.versionId()),
                ort.schluessel(), ansicht);
    }

    /** Wie oben für eine beliebige Sicht, z. B. die der Webseiten-Schnittstelle (Spec 03, Aufgabe 11.2). */
    public VorsignierteUrl herunterladen(Sichtregel sicht, MandantCode mandant, UUID id, DateiRolle rolle, int nr,
                                         Ansicht ansicht) {
        Dateiort ort = finden(sicht, id, rolle, nr);
        return ablage.vorsignierteUrl(mandant, ort.ort(), ort.schluessel(), ort.versionId(), ansicht);
    }

    /**
     * Wo die gespeicherte Version einer Datei liegt (für den Stream der Webseiten-Schnittstelle, Spec 03, Aufgabe
     * 11.8): dieselbe Prüfung wie beim Link, unsichtbar oder fehlend ergibt 404 {@code NICHT_GEFUNDEN}.
     */
    public Dateiort finden(Sichtregel sicht, UUID id, DateiRolle rolle, int nr) {
        DateiFundstelle fundstelle = repository.dateiFinden(id, sicht, rolle, nr)
                .orElseThrow(() -> new FachFehler(Fehlercode.NICHT_GEFUNDEN));
        AblagePfad pfad = AblagePfad.lesen(fundstelle.pfad());
        if (!pfad.schluessel().docId().equals(id) || pfad.schluessel().rolle() != rolle) {
            throw new IllegalStateException("Gespeicherter Pfad passt nicht zum Dokument " + id);
        }
        return new Dateiort(pfad.ort(), pfad.schluessel(), fundstelle.versionId());
    }

    /** Öffnet eine durch die aktuelle Dokumentensicht erlaubte Datei für einen widerrufbar geschützten Stream. */
    public DateiDownload oeffnen(Benutzer benutzer, MandantCode mandant, UUID id, DateiRolle rolle, int nr) {
        return oeffnen(sichtregel(benutzer), mandant, id, rolle, nr);
    }

    public DateiDownload oeffnen(Sichtregel sicht, MandantCode mandant, UUID id, DateiRolle rolle, int nr) {
        Dateiort ort = finden(sicht, id, rolle, nr);
        return new DateiDownload(ablage.oeffnen(mandant, ort.ort(), ort.schluessel(), ort.versionId()),
                ort.schluessel());
    }

    /** Ort einer Version im Object Storage: Bereich, Schlüssel und S3-Versions-ID. */
    public record Dateiort(Ablageort ort, DateiSchluessel schluessel, String versionId) {
    }

    public record DateiDownload(DateiStrom strom, DateiSchluessel schluessel) {
    }
}
