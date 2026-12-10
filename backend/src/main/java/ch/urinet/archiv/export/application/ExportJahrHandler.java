package ch.urinet.archiv.export.application;

import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.ablage.application.Exportziel;
import ch.urinet.archiv.ablage.domain.AbgelegteDatei;
import ch.urinet.archiv.ablage.domain.Kopie;
import ch.urinet.archiv.ablage.domain.Stufe;
import ch.urinet.archiv.export.domain.Export;
import ch.urinet.archiv.export.domain.ExportFehlerart;
import ch.urinet.archiv.export.domain.ExportStatus;
import ch.urinet.archiv.verarbeitung.domain.AuftragFehler;
import ch.urinet.archiv.export.domain.Geschaeftsjahr;
import ch.urinet.archiv.konfiguration.application.KonfigurationLesen;
import ch.urinet.archiv.konfiguration.domain.SteuerMandantenart;
import ch.urinet.archiv.mandant.application.MandantEinstellungen;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import ch.urinet.archiv.verarbeitung.application.Auftrag;
import ch.urinet.archiv.verarbeitung.application.AuftragHandler;
import ch.urinet.archiv.verarbeitung.domain.AuftragTyp;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.io.OutputStream;
import java.time.MonthDay;
import java.util.Optional;
import java.util.UUID;

/**
 * Handler für {@code EXPORT_JAHR} (Spec 02, Aufgabe 6.5; Req 7.1–7.3, 7.6; design.md «Jahresexport»): schreibt das ZIP
 * stromweise ({@link ExportSchreiber}) nach {@code exporte/<id>.zip}, hält es mit SHA-256, Grösse und Zahl der Belege
 * fest, protokolliert den Abschluss und meldet ihn per E-Mail (nicht in Stufe P). Vorher stellt er den Lebenszyklus
 * des Buckets für {@code exporte/} sicher (7 Tage). Nur Treuhänder-Exporte im Privatmandanten verwenden die
 * {@link Sichtregel}; Firmenmandanten und Inhaber behalten den bisherigen Inhalt.
 * <p>
 * Idempotent: Ein Export, der nicht mehr {@code OFFEN} ist, endet ohne Wirkung. Ein neuer Versuch schreibt das ZIP neu
 * (neue Version unter demselben Schlüssel); ein abgebrochener Upload hinterlässt nichts. Nach dem letzten Fehlversuch
 * steht der Export auf {@code FEHLER} (nur die Fehler-ID, Req 16.7).
 */
@ApplicationScoped
public class ExportJahrHandler implements AuftragHandler {

    public static final AuftragTyp TYP = new AuftragTyp("EXPORT_JAHR");
    public static final String EXPORT_ID = "exportId";
    static final int SEITE = 200;

    private static final Logger LOG = Logger.getLogger(ExportJahrHandler.class);

    private final ExportSpeichern speichern;
    private final ExportBelege belege;
    private final AblagePort ablage;
    private final MandantEinstellungen einstellungen;
    private final KonfigurationLesen konfiguration;
    private final ExportBenachrichtigung benachrichtigung;
    private final ExportVollstaendigkeit vollstaendigkeit;
    private final Stufe stufe;

    @Inject
    public ExportJahrHandler(ExportSpeichern speichern, ExportBelege belege, AblagePort ablage,
                             MandantEinstellungen einstellungen, KonfigurationLesen konfiguration,
                             ExportBenachrichtigung benachrichtigung,
                             ExportVollstaendigkeit vollstaendigkeit,
                             @ConfigProperty(name = "archiv.stufe") Optional<String> stufe) {
        this.speichern = speichern;
        this.belege = belege;
        this.ablage = ablage;
        this.einstellungen = einstellungen;
        this.konfiguration = konfiguration;
        this.benachrichtigung = benachrichtigung;
        this.vollstaendigkeit = vollstaendigkeit;
        this.stufe = Stufe.aus(stufe);
    }

    @Override
    public AuftragTyp typ() {
        return TYP;
    }

    @Override
    public void ausfuehren(Auftrag auftrag) throws Exception {
        UUID id = auftrag.nutzlast().uuid(EXPORT_ID)
                .orElseThrow(() -> new IllegalArgumentException("Nutzlast ohne " + EXPORT_ID));
        Export export = speichern.laden(id).orElseThrow(() -> new IllegalStateException("Export fehlt: " + id));
        if (export.status() != ExportStatus.OFFEN) {
            LOG.infof("Export %s schon %s", id, export.status());
            return;
        }
        MandantCode mandant = auftrag.mandant();
        Rolle rolle = Rolle.valueOf(export.rolle());
        Optional<Sichtregel> sicht = rolle == Rolle.TREUHAENDER
                && konfiguration.aktuell().steuer().mandantenart() == SteuerMandantenart.PRIVAT
                ? Optional.of(Sichtregel.fuer(new Benutzer(export.benutzer(), rolle)))
                : Optional.empty();
        Geschaeftsjahr jahr = exportjahr(export, mandant, sicht.isPresent());
        ablage.exportLebenszyklusSichern(mandant);
        ExportSchreiber.Quelle quelle = new ExportSchreiber.Quelle() {
            @Override
            public Kopie kopieren(String schluessel, String version, OutputStream ziel) {
                return ablage.kopieren(mandant, schluessel, version, ziel);
            }

            @Override
            public Kopie kopierenManifest(String schluessel, String sha256, OutputStream ziel) {
                return ablage.sicherungsManifestKopie(mandant, schluessel, sha256, ziel);
            }
        };
        ExportSchreiber schreiber = new ExportSchreiber(belege, quelle, SEITE, sicht);
        ExportSchreiber.Ergebnis ergebnis;
        AbgelegteDatei zip;
        try (Exportziel ziel = ablage.exportSchreiben(mandant, id)) {
            ergebnis = schreiber.schreiben(jahr, ziel.strom(), vollstaendigkeit.erstellen(mandant, export));
            zip = ziel.abschliessen();
        }
        if (!speichern.fertig(auftrag, export, zip, ergebnis.belege())) {
            LOG.infof("Export %s schon abgeschlossen", id);
            return;
        }
        // nur IDs und Zahlen (Req 16.7)
        LOG.infof("Export %s fertig: geschaeftsjahr=%d belege=%d dateien=%d manifestdateien=%d groesse=%d",
                id, export.geschaeftsjahr(), ergebnis.belege(), ergebnis.belegdateien(),
                ergebnis.manifestdateien(), zip.groesse());
        if (ergebnis.ohneManifest() > 0) {
            LOG.infof("Export %s: %d Dokumente ohne Tages-Manifest ihres Archivierungstags (Manifest folgt nach "
                    + "Tagesende)", id, ergebnis.ohneManifest());
        }
        if (stufe != Stufe.P) {
            benachrichtigung.fertig(mandant, id);
        }
    }

    Geschaeftsjahr exportjahr(Export export, MandantCode mandant, boolean steuerjahr) {
        return new Geschaeftsjahr(export.geschaeftsjahr(), steuerjahr
                ? MonthDay.of(12, 31) : einstellungen.lesen(mandant).geschaeftsjahresende().monatTag());
    }

    @Override
    public void nachLetztemFehlversuch(Auftrag auftrag, UUID fehlerId) {
        nachLetztemFehlversuch(auftrag, new AuftragFehler("fehlgeschlagen", fehlerId, null));
    }

    @Override
    public void nachLetztemFehlversuch(Auftrag auftrag, AuftragFehler fehler) {
        ExportFehlerart art = ExportFehlerart.aus(fehler.art());
        auftrag.nutzlast().uuid(EXPORT_ID).ifPresent(id -> {
            if (speichern.fehler(id, fehler.fehlerId(), art)) {
                LOG.errorf("Export %s gescheitert (fehler-id=%s, art=%s)", id, fehler.fehlerId(), art);
            }
        });
    }
}
