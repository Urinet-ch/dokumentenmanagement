package ch.urinet.archiv.stapel.application;

import ch.urinet.archiv.dokument.application.UploadGrenzen;
import ch.urinet.archiv.konfiguration.application.KonfigurationLesen;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.stapel.domain.AnalysierteSeite;
import ch.urinet.archiv.stapel.domain.StapelTrenner;
import ch.urinet.archiv.verarbeitung.application.Auftrag;
import ch.urinet.archiv.verarbeitung.application.AuftragHandler;
import ch.urinet.archiv.verarbeitung.application.StapelAuftragstypen;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

/** Trennt einen analysierten Stapel und erfasst je Abschnitt ein neues Dokument. */
@ApplicationScoped
public class StapelDokumentErzeuger implements AuftragHandler {
    public static final String NUTZLAST_STAPEL = "stapelId";
    private static final String HEX = "0123456789abcdef";
    private static final Logger LOG = Logger.getLogger(StapelDokumentErzeuger.class);

    private final StapelTrennungSpeicher speicher;
    private final StapelOriginalPort originalPort;
    private final SeitenAnalysePort seitenAnalyse;
    private final SeitenAnalyseSpeicher seitenSpeicher;
    private final KonfigurationLesen konfiguration;
    private final StapelPdfSeitenzahl seitenzahl;
    private final StapelPdfAuszug pdfAuszug;
    private final StapelTrennungSpeichern speichern;
    private final UploadGrenzen uploadGrenzen;
    private final Path arbeitsverzeichnis;

    public StapelDokumentErzeuger(StapelTrennungSpeicher speicher, StapelOriginalPort originalPort,
                                  SeitenAnalysePort seitenAnalyse, SeitenAnalyseSpeicher seitenSpeicher,
                                  KonfigurationLesen konfiguration,
                                  StapelPdfSeitenzahl seitenzahl, StapelPdfAuszug pdfAuszug,
                                  StapelTrennungSpeichern speichern, UploadGrenzen uploadGrenzen,
                                  @ConfigProperty(name = "archiv.arbeit.verzeichnis") Path arbeitsverzeichnis) {
        this.speicher = speicher;
        this.originalPort = originalPort;
        this.seitenAnalyse = seitenAnalyse;
        this.seitenSpeicher = seitenSpeicher;
        this.konfiguration = konfiguration;
        this.seitenzahl = seitenzahl;
        this.pdfAuszug = pdfAuszug;
        this.speichern = speichern;
        this.uploadGrenzen = uploadGrenzen;
        this.arbeitsverzeichnis = arbeitsverzeichnis;
    }

    @Override
    public ch.urinet.archiv.verarbeitung.domain.AuftragTyp typ() {
        return StapelAuftragstypen.TRENNEN;
    }

    @Override
    public void ausfuehren(Auftrag auftrag) throws Exception {
        UUID stapelId = stapelId(auftrag);
        boolean neuAnalysieren = auftrag.nutzlast().schalter("neuAnalysieren").orElse(false);
        boolean alsEinDokument = auftrag.nutzlast().schalter("alsEinDokument").orElse(false);
        StapelTrennungSpeicher.Stapel stapel = speicher.laden(stapelId)
                .orElseThrow(() -> new IllegalStateException("Stapel nicht gefunden"));
        boolean angehalten = "ANGEHALTEN".equals(stapel.status());
        boolean angehalteneAktion = neuAnalysieren || alsEinDokument;
        if ("GETRENNT".equals(stapel.status()) || (angehalten && !angehalteneAktion)
                || "ABGESCHLOSSEN".equals(stapel.status()) || "VERWORFEN".equals(stapel.status())) {
            return;
        }
        if (!"ANALYSIERT".equals(stapel.status())
                && !(angehalten && angehalteneAktion)) {
            throw new IllegalStateException("Stapel ist noch nicht analysiert");
        }

        Files.createDirectories(arbeitsverzeichnis);
        Path temporär = Files.createTempDirectory(arbeitsverzeichnis, "stapel-trennung-");
        try {
            Path original = temporär.resolve("original.pdf");
            originalPort.nachArbeitsdateiKopieren(auftrag.mandant(), stapel, original);
            if ((neuAnalysieren && !"ANALYSIERT".equals(stapel.status()))
                    || (angehalten && alsEinDokument) || stapel.seiten().isEmpty()) {
                seitenSpeicher.speichern(stapelId,
                        seitenAnalyse.analysieren(original, konfiguration.aktuell().einstellungen().stapel()
                                .leerSchwelle()));
                stapel = speicher.laden(stapelId)
                        .orElseThrow(() -> new IllegalStateException("Stapel nicht gefunden"));
            }
            if (stapel.seiten().isEmpty()) {
                speicher.anhalten(stapelId, new StapelTrennungSpeicher.Meldung("SEITENANALYSE_FEHLT", null));
                return;
            }
            StapelTrenner.Ergebnis ergebnis;
            try {
                int seitenGesamt = seitenzahl.lesen(original);
                ergebnis = alsEinDokument
                        ? StapelTrenner.alsEinDokument(seitenGesamt, stapel.seiten())
                        : StapelTrenner.trennen(stapel.profil(), seitenGesamt, stapel.seiten(),
                                speicher.aktiveArten());
            } catch (IllegalArgumentException e) {
                speicher.anhalten(stapelId,
                        new StapelTrennungSpeicher.Meldung("SEITENBILANZ_UNGUELTIG", null));
                return;
            }

            List<StapelTrennungSpeichern.Auszug> auszüge = new ArrayList<>();
            for (int i = 0; i < ergebnis.dokumente().size(); i++) {
                if (Thread.currentThread().isInterrupted()) {
                    throw new InterruptedException("Stapeltrennung abgebrochen");
                }
                StapelTrenner.Dokument abschnitt = ergebnis.dokumente().get(i);
                Path pdf = temporär.resolve("auszug-" + i + ".pdf");
                pdfAuszug.erzeugen(original, abschnitt.seiten(), pdf);
                long groesse = Files.size(pdf);
                if (auszugZuGross(groesse, uploadGrenzen.maxDatei())) {
                    speicher.anhalten(stapelId,
                            new StapelTrennungSpeicher.Meldung("AUSZUG_UEBER_50_MB",
                                    abschnitt.seiten().getFirst()));
                    return;
                }
                if (groesse == 0) {
                    throw new IOException("PDF-Auszug ist leer");
                }
                auszüge.add(new StapelTrennungSpeichern.Auszug(abschnitt, pdf));
            }

            List<StapelTrennungSpeicher.Meldung> meldungen = protokoll(ergebnis, stapel.seiten());
            try {
                speichern.erfassenUndTrennen(auftrag, stapelId, ergebnis, auszüge, meldungen);
            } catch (StapelTrennungSpeichern.StapelAuszugAbgelehnt abgelehnt) {
                speicher.anhalten(stapelId,
                        new StapelTrennungSpeicher.Meldung("AUSZUG_ABGELEHNT", abgelehnt.seite()));
            }
        } finally {
            dateienLoeschen(temporär);
        }
    }

    @Override
    public void nachLetztemFehlversuch(Auftrag auftrag, UUID fehlerId) {
        UUID stapelId = stapelId(auftrag);
        if (speicher.laden(stapelId).filter(stapel -> "ANALYSIERT".equals(stapel.status())).isPresent()) {
            speicher.anhalten(stapelId,
                    new StapelTrennungSpeicher.Meldung("TRENNUNG_FEHLGESCHLAGEN", null));
        }
        LOG.warnf("Stapeltrennung angehalten: stapel=%s fehler=%s", stapelId, fehlerId);
    }

    static boolean auszugZuGross(long groesse, long maxDatei) {
        return groesse > maxDatei;
    }

    static String hinweis(UUID stapelId, StapelTrenner.Profil profil, StapelTrenner.Dokument dokument) {
        return "{\"profil\":" + jsonString(profil.name())
                + ",\"artVorbelegt\":" + jsonNullableString(dokument.artHinweis())
                + ",\"ordner\":" + jsonNullableString(dokument.ordnerHinweis())
                + ",\"stapel\":" + jsonString(stapelId.toString())
                + ",\"seiten\":{\"von\":" + dokument.seiten().getFirst()
                + ",\"bis\":" + dokument.seiten().getLast() + "}"
                + ",\"ohneTrennblatt\":" + dokument.ohneTrennblatt() + "}";
    }

    private static String jsonNullableString(String wert) {
        return wert == null ? "null" : jsonString(wert);
    }

    private static String jsonString(String wert) {
        StringBuilder json = new StringBuilder(wert.length() + 2).append('"');
        for (int i = 0; i < wert.length(); i++) {
            char zeichen = wert.charAt(i);
            if (zeichen == '"' || zeichen == '\\') {
                json.append('\\').append(zeichen);
            } else if (zeichen < 0x20) {
                json.append("\\u00").append(HEX.charAt(zeichen >>> 4)).append(HEX.charAt(zeichen & 0x0f));
            } else {
                json.append(zeichen);
            }
        }
        return json.append('"').toString();
    }

    private static List<StapelTrennungSpeicher.Meldung> protokoll(StapelTrenner.Ergebnis ergebnis,
                                                                  List<AnalysierteSeite> seiten) {
        List<StapelTrennungSpeicher.Meldung> meldungen = new ArrayList<>();
        for (StapelTrenner.Meldung meldung : ergebnis.meldungen()) {
            meldungen.add(new StapelTrennungSpeicher.Meldung(meldung.art().name(), meldung.seite()));
        }
        for (AnalysierteSeite seite : seiten) {
            if (seite.knappLeer()) {
                meldungen.add(new StapelTrennungSpeicher.Meldung("SEITE_KNAPP_LEER", seite.nummer()));
            }
        }
        return List.copyOf(meldungen);
    }

    private static UUID stapelId(Auftrag auftrag) {
        return auftrag.nutzlast().uuid(NUTZLAST_STAPEL)
                .orElseThrow(() -> new IllegalArgumentException("Stapel-ID fehlt im Auftrag"));
    }

    private static void dateienLoeschen(Path verzeichnis) throws IOException {
        if (!Files.exists(verzeichnis)) {
            return;
        }
        try (Stream<Path> pfade = Files.walk(verzeichnis)) {
            for (Path pfad : pfade.sorted(java.util.Comparator.reverseOrder()).toList()) {
                Files.delete(pfad);
            }
        }
    }

}
