package ch.urinet.archiv.stapel.application;

import ch.urinet.archiv.dokument.application.DokumentErfassen;
import ch.urinet.archiv.dokument.application.UploadAnfrage;
import ch.urinet.archiv.dokument.domain.UploadErgebnis;
import ch.urinet.archiv.konfiguration.application.KonfigurationLesen;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.stapel.domain.AnalysierteSeite;
import ch.urinet.archiv.stapel.domain.StapelTrenner;
import ch.urinet.archiv.verarbeitung.application.Auftrag;
import ch.urinet.archiv.verarbeitung.application.AuftragHandler;
import ch.urinet.archiv.verarbeitung.application.AuftragService;
import ch.urinet.archiv.verarbeitung.application.StapelAuftragstypen;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;

/** Trennt einen analysierten Stapel und erfasst je Abschnitt ein neues Dokument. */
@ApplicationScoped
public class StapelDokumentErzeuger implements AuftragHandler {
    static final long MAX_AUSZUG_GROESSE = 50L * 1024 * 1024;
    private static final String HEX = "0123456789abcdef";
    private static final Logger LOG = Logger.getLogger(StapelDokumentErzeuger.class);
    private static final String NUTZLAST_STAPEL = "stapelId";
    private static final String QUELLE_SCAN = "SCAN";

    private final AuftragService auftragService;
    private final StapelTrennungSpeicher speicher;
    private final StapelOriginalPort originalPort;
    private final SeitenAnalysePort seitenAnalyse;
    private final SeitenAnalyseSpeicher seitenSpeicher;
    private final KonfigurationLesen konfiguration;
    private final StapelPdfAuszug pdfAuszug;
    private final StapelAbschlussAusloesen abschluss;
    private final DokumentErfassen dokumente;
    private final Path arbeitsverzeichnis;

    public StapelDokumentErzeuger(AuftragService auftragService, StapelTrennungSpeicher speicher,
                                  StapelOriginalPort originalPort, SeitenAnalysePort seitenAnalyse,
                                  SeitenAnalyseSpeicher seitenSpeicher, KonfigurationLesen konfiguration,
                                  StapelPdfAuszug pdfAuszug,
                                  StapelAbschlussAusloesen abschluss, DokumentErfassen dokumente,
                                  @ConfigProperty(name = "archiv.arbeit.verzeichnis") Path arbeitsverzeichnis) {
        this.auftragService = auftragService;
        this.speicher = speicher;
        this.originalPort = originalPort;
        this.seitenAnalyse = seitenAnalyse;
        this.seitenSpeicher = seitenSpeicher;
        this.konfiguration = konfiguration;
        this.pdfAuszug = pdfAuszug;
        this.abschluss = abschluss;
        this.dokumente = dokumente;
        this.arbeitsverzeichnis = arbeitsverzeichnis;
    }

    @Override
    public ch.urinet.archiv.verarbeitung.domain.AuftragTyp typ() {
        return StapelAuftragstypen.TRENNEN;
    }

    @Override
    @Transactional(rollbackOn = Exception.class)
    public void ausfuehren(Auftrag auftrag) throws Exception {
        auftragService.anspruchSichern(auftrag);
        UUID stapelId = stapelId(auftrag);
        StapelTrennungSpeicher.Stapel stapel = speicher.laden(stapelId)
                .orElseThrow(() -> new IllegalStateException("Stapel nicht gefunden"));
        if ("GETRENNT".equals(stapel.status()) || "ANGEHALTEN".equals(stapel.status())
                || "ABGESCHLOSSEN".equals(stapel.status()) || "VERWORFEN".equals(stapel.status())) {
            if (!"ANGEHALTEN".equals(stapel.status())) {
                return;
            }
        }
        boolean neuAnalysieren = auftrag.nutzlast().schalter("neuAnalysieren").orElse(false);
        boolean alsEinDokument = auftrag.nutzlast().schalter("alsEinDokument").orElse(false);
        if (!"ANALYSIERT".equals(stapel.status())
                && !List.of("EMPFANGEN", "ANGEHALTEN").contains(stapel.status())) {
            throw new IllegalStateException("Stapel ist noch nicht analysiert");
        }

        Files.createDirectories(arbeitsverzeichnis);
        Path temporär = Files.createTempDirectory(arbeitsverzeichnis, "stapel-trennung-");
        try {
            Path original = temporär.resolve("original.pdf");
            originalPort.nachArbeitsdateiKopieren(auftrag.mandant(), stapel, original);
            if (neuAnalysieren || stapel.seiten().isEmpty()) {
                List<AnalysierteSeite> analysiert = seitenAnalyse.analysieren(original,
                        konfiguration.aktuell().einstellungen().stapel().leerSchwelle());
                seitenSpeicher.speichern(stapelId, analysiert);
                stapel = speicher.laden(stapelId)
                        .orElseThrow(() -> new IllegalStateException("Stapel nicht gefunden"));
            }
            if (stapel.seiten().isEmpty()) {
                speicher.anhalten(stapelId, new StapelTrennungSpeicher.Meldung("SEITENANALYSE_FEHLT", null));
                return;
            }
            StapelTrenner.Ergebnis ergebnis;
            try {
                ergebnis = alsEinDokument
                        ? StapelTrenner.alsEinDokument(stapel.seiten().size(), stapel.seiten())
                        : StapelTrenner.trennen(stapel.profil(), stapel.seiten().size(), stapel.seiten(),
                                speicher.aktiveArten());
            } catch (IllegalArgumentException e) {
                speicher.anhalten(stapelId,
                        new StapelTrennungSpeicher.Meldung("SEITENBILANZ_UNGUELTIG", null));
                return;
            }

            List<ErzeugterAuszug> auszüge = new ArrayList<>();
            for (int i = 0; i < ergebnis.dokumente().size(); i++) {
                if (Thread.currentThread().isInterrupted()) {
                    throw new InterruptedException("Stapeltrennung abgebrochen");
                }
                StapelTrenner.Dokument abschnitt = ergebnis.dokumente().get(i);
                Path pdf = temporär.resolve("auszug-" + i + ".pdf");
                pdfAuszug.erzeugen(original, abschnitt.seiten(), pdf);
                long groesse = Files.size(pdf);
                if (auszugZuGross(groesse)) {
                    speicher.anhalten(stapelId,
                            new StapelTrennungSpeicher.Meldung("AUSZUG_UEBER_50_MB",
                                    abschnitt.seiten().getFirst()));
                    return;
                }
                if (groesse == 0) {
                    throw new IOException("PDF-Auszug ist leer");
                }
                auszüge.add(new ErzeugterAuszug(abschnitt, pdf));
            }

            List<StapelTrennungSpeicher.Zuordnung> zuordnungen = new ArrayList<>();
            List<StapelTrennungSpeicher.Meldung> meldungen = protokoll(ergebnis, stapel.seiten());
            for (ErzeugterAuszug auszug : auszüge) {
                UploadAnfrage anfrage = new UploadAnfrage(
                        List.of(new UploadAnfrage.Seite(auszug.pfad(), null, java.util.Optional.empty())),
                        false, java.util.Optional.of(hinweis(stapelId, stapel.profil(), auszug.dokument())),
                        new UploadAnfrage.Erfasser("scan-" + auftrag.mandant().wert(),
                                java.util.Optional.empty(), QUELLE_SCAN),
                        auszug.dokument().artHinweis(), Map.of(), false);
                List<UploadErgebnis> ergebnisse = dokumente.imKontextErfassen(anfrage);
                if (ergebnisse.size() != 1 || !(ergebnisse.getFirst() instanceof UploadErgebnis.Angenommen angenommen)) {
                    throw new IllegalStateException("Stapel-Auszug wurde nicht als neues Dokument erfasst");
                }
                zuordnungen.add(new StapelTrennungSpeicher.Zuordnung(angenommen.id(), auszug.dokument().seiten()));
            }
            speicher.getrennt(stapelId, ergebnis, zuordnungen, meldungen);
            abschluss.stapelGetrennt(stapelId);
        } finally {
            dateienLoeschen(temporär);
        }
    }

    @Override
    @Transactional(rollbackOn = Exception.class)
    public void nachLetztemFehlversuch(Auftrag auftrag, UUID fehlerId) {
        UUID stapelId = stapelId(auftrag);
        speicher.anhalten(stapelId,
                new StapelTrennungSpeicher.Meldung("TRENNUNG_FEHLGESCHLAGEN", null));
        LOG.warnf("Stapeltrennung angehalten: stapel=%s fehler=%s", stapelId, fehlerId);
    }

    static boolean auszugZuGross(long groesse) {
        return groesse > MAX_AUSZUG_GROESSE;
    }

    private static String hinweis(UUID stapelId, StapelTrenner.Profil profil, StapelTrenner.Dokument dokument) {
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

    private record ErzeugterAuszug(StapelTrenner.Dokument dokument, Path pfad) {
        private ErzeugterAuszug {
            Objects.requireNonNull(dokument, "dokument");
            Objects.requireNonNull(pfad, "pfad");
        }
    }
}
