package ch.urinet.archiv.stapel.application;

import ch.urinet.archiv.dokument.application.DokumentErfassen;
import ch.urinet.archiv.dokument.application.UploadAnfrage;
import ch.urinet.archiv.dokument.application.UploadGrenzen;
import ch.urinet.archiv.dokument.domain.UploadErgebnis;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.konfiguration.application.KonfigurationLesen;
import ch.urinet.archiv.konfiguration.domain.Konfiguration;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.stapel.StapelRundlaufPdf;
import ch.urinet.archiv.stapel.adapter.out.pdf.PdfBoxSeitenAnalyse;
import ch.urinet.archiv.stapel.adapter.out.pdf.PdfBoxStapelPdfAuszug;
import ch.urinet.archiv.stapel.domain.AnalysierteSeite;
import ch.urinet.archiv.stapel.domain.StapelTrenner;
import ch.urinet.archiv.verarbeitung.application.Auftrag;
import ch.urinet.archiv.verarbeitung.application.AuftragService;
import ch.urinet.archiv.verarbeitung.application.StapelAuftragstypen;
import ch.urinet.archiv.verarbeitung.domain.AuftragTyp;
import ch.urinet.archiv.verarbeitung.domain.Nutzlast;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.cucumber.java.After;
import io.cucumber.java.de.Angenommen;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Wenn;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import jakarta.transaction.TransactionManager;
import org.junit.jupiter.api.function.Executable;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.time.Duration;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;

public class StapelTrennungSchritte {
    private static final UUID STAPEL_ID = UUID.fromString("93cb042d-93b0-4b6c-9b67-a0d0489434f7");
    private static final long MAX_AUSZUG_GROESSE = 50L * 1024 * 1024;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final List<UploadAnfrage> uploads = new ArrayList<>();

    private Path arbeitsverzeichnis;
    private Path original;
    private byte[] originalVorher;
    private StapelSpeicher speicher;
    private UUID abschlussId;
    private int abschlussAuftraege;
    private int seitenAnalysen;
    private boolean grenzeExaktZulaessig;
    private boolean grenzePlusByteAngehalten;
    private StapelTrenner.Ergebnis leerseitenErgebnis;
    private int fehlerBeiErfassung;
    private int abgelehntBeiErfassung;
    private Exception auftragFehler;

    @Angenommen("ein synthetischer Stapel ist analysiert")
    public void stapelAnalysieren() throws Exception {
        arbeitsverzeichnis = Files.createTempDirectory("stapel-trennung-test-");
        original = arbeitsverzeichnis.resolve("original.pdf");
        Files.write(original, StapelRundlaufPdf.erzeugen());
        originalVorher = Files.readAllBytes(original);
        List<AnalysierteSeite> seiten = new PdfBoxSeitenAnalyse()
                .analysieren(original, new java.math.BigDecimal("0.005"));
        speicher = new StapelSpeicher(new StapelTrennungSpeicher.Stapel(STAPEL_ID,
                StapelTrenner.Profil.STAPEL, "ANALYSIERT", "eingang/stapel/test.pdf", "synthetisch-v1",
                "0".repeat(64), Files.size(original), seiten));
    }

    @Wenn("der Auftrag STAPEL_TRENNEN ausgeführt wird")
    public void trennAuftragAusfuehren() throws Exception {
        auftragFehler = null;
        try {
            handler(speicher, new ErfassungStub(), new PdfBoxStapelPdfAuszug()).ausfuehren(auftrag(STAPEL_ID));
        } catch (Exception e) {
            auftragFehler = e;
        }
    }

    public void alsEinDokumentAuftragAusfuehren() throws Exception {
        Auftrag auftrag = new Auftrag(1, new MandantCode("urinet"), StapelAuftragstypen.TRENNEN,
                new Nutzlast(Map.of("stapelId", STAPEL_ID, "alsEinDokument", true)), 0);
        handler(speicher, new ErfassungStub(), new PdfBoxStapelPdfAuszug()).ausfuehren(auftrag);
    }

    public void angehalteneAktionAusfuehren(boolean alsEinDokument) throws Exception {
        stapelAnalysieren();
        speicher.anhalten(STAPEL_ID, new StapelTrennungSpeicher.Meldung("PROBE", null));
        Auftrag auftrag = new Auftrag(1, new MandantCode("urinet"), StapelAuftragstypen.TRENNEN,
                new Nutzlast(alsEinDokument
                        ? Map.of("stapelId", STAPEL_ID, "alsEinDokument", true)
                        : Map.of("stapelId", STAPEL_ID, "neuAnalysieren", true)), 0);
        handler(speicher, new ErfassungStub(), new PdfBoxStapelPdfAuszug()).ausfuehren(auftrag);
        assertThat(speicher.stapel.status()).isEqualTo("GETRENNT");
        assertThat(seitenAnalysen).isEqualTo(1);
        if (alsEinDokument) {
            alleOriginalseitenSindEinDokument();
        } else {
            assertThat(speicher.zuordnungen).extracting(StapelTrennungSpeicher.Zuordnung::seiten)
                    .containsExactly(List.of(1), List.of(4), List.of(6));
        }
    }

    public void wiederholungNachFehlerAnalysiertNichtErneut() throws Exception {
        stapelAnalysieren();
        speicher.anhalten(STAPEL_ID, new StapelTrennungSpeicher.Meldung("PROBE", null));
        fehlerBeiErfassung = 1;
        Auftrag auftrag = new Auftrag(1, new MandantCode("urinet"), StapelAuftragstypen.TRENNEN,
                new Nutzlast(Map.of("stapelId", STAPEL_ID, "neuAnalysieren", true)), 0);
        StapelDokumentErzeuger handler = handler(speicher, new ErfassungStub(), new PdfBoxStapelPdfAuszug());
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> handler.ausfuehren(auftrag))
                .isInstanceOf(IllegalStateException.class);
        assertThat(speicher.stapel.status()).isEqualTo("ANALYSIERT");
        assertThat(seitenAnalysen).isEqualTo(1);

        fehlerBeiErfassung = 0;
        handler.ausfuehren(auftrag);
        assertThat(speicher.stapel.status()).isEqualTo("GETRENNT");
        assertThat(seitenAnalysen).isEqualTo(1);
    }

    public void alleOriginalseitenSindEinDokument() {
        assertThat(speicher.zuordnungen).extracting(StapelTrennungSpeicher.Zuordnung::seiten)
                .containsExactly(List.of(1, 2, 3, 4, 5, 6, 7));
        assertThat(speicher.ergebnis.bilanz().gesamt()).isEqualTo(7);
        assertThat(speicher.stapel.status()).isEqualTo("GETRENNT");
    }

    @Dann("werden Dokumente quellengetreu ohne Dateinamen erfasst und der Stapel samt Seitenprotokoll getrennt")
    public void trennungPruefen() throws Exception {
        assertThat(speicher.stapel.status()).isEqualTo("GETRENNT");
        assertThat(speicher.ergebnis.bilanz().gesamt()).isEqualTo(7);
        assertThat(speicher.zuordnungen).extracting(StapelTrennungSpeicher.Zuordnung::seiten)
                .containsExactly(List.of(1), List.of(4), List.of(6));
        assertThat(uploads).hasSize(3);
        assertThat(uploads).extracting(UploadAnfrage::art).containsExactly(null, "QUITTUNG", null);
        assertThat(uploads).allSatisfy(anfrage -> {
            assertThat(anfrage.erfasser().quelle()).isEqualTo("SCAN");
            assertThat(anfrage.erfasser().id()).isEqualTo("scan-urinet");
            assertThat(anfrage.seiten()).singleElement().satisfies(seite -> assertThat(seite.name()).isNull());
        });
        assertThat(auftragFehler).isNull();

        var ersterHinweis = objectMapper.readTree(uploads.get(0).hinweis().orElseThrow());
        var zweiterHinweis = objectMapper.readTree(uploads.get(1).hinweis().orElseThrow());
        var dritterHinweis = objectMapper.readTree(uploads.get(2).hinweis().orElseThrow());
        assertThat(ersterHinweis.path("profil").asText()).isEqualTo("STAPEL");
        assertThat(ersterHinweis.path("stapel").asText()).isEqualTo(STAPEL_ID.toString());
        assertThat(ersterHinweis.path("ohneTrennblatt").asBoolean()).isTrue();
        assertThat(ersterHinweis.path("seiten").path("von").asInt()).isEqualTo(1);
        assertThat(zweiterHinweis.path("artVorbelegt").asText()).isEqualTo("QUITTUNG");
        assertThat(dritterHinweis.path("ordner").asText()).isEqualTo("Versicherungen \"alt\"");
        assertThat(speicher.meldungen).anySatisfy(meldung -> {
            assertThat(meldung.code()).isEqualTo("SEITE_KNAPP_LEER");
            assertThat(meldung.seite()).isEqualTo(7);
        });
        assertThat(speicher.stapel.seiten().get(6).tintenanteil()).isPositive();
        assertThat(speicher.stapel.seiten().get(6).knappLeer()).isTrue();
        assertThat(abschlussId).isEqualTo(STAPEL_ID);
        assertThat(abschlussAuftraege).isEqualTo(1);

        try (PDDocument pdf = Loader.loadPDF(original.toFile())) {
            assertThat(pdf.getNumberOfPages()).isEqualTo(7);
            assertThat(pdf.getPage(0).getRotation()).isEqualTo(90);
        }
        Path gedrehterAuszug = arbeitsverzeichnis.resolve("gedreht.pdf");
        new PdfBoxStapelPdfAuszug().erzeugen(original, List.of(1), gedrehterAuszug);
        try (PDDocument pdf = Loader.loadPDF(gedrehterAuszug.toFile())) {
            assertThat(pdf.getNumberOfPages()).isEqualTo(1);
            assertThat(pdf.getPage(0).getRotation()).isEqualTo(90);
        }
        Path qrAuszug = arbeitsverzeichnis.resolve("auszug-1.pdf");
        new PdfBoxStapelPdfAuszug().erzeugen(original, List.of(4), qrAuszug);
        assertThat(new PdfBoxSeitenAnalyse().analysieren(qrAuszug, new java.math.BigDecimal("0.005")))
                .singleElement().extracting(AnalysierteSeite::typ).isEqualTo(AnalysierteSeite.Typ.INHALT);
        // Der Trennauftrag arbeitet mit einer Kopie; hier lesen die Auszüge direkt aus dem Original
        assertThat(Files.readAllBytes(original)).isEqualTo(originalVorher);
    }

    @Angenommen("die zweite Dokumenterfassung schlägt fehl")
    public void zweiteErfassungFehlschlaegt() {
        fehlerBeiErfassung = 2;
    }

    @Angenommen("der zweite Auszug wird bei der Erfassung abgelehnt")
    public void zweiterAuszugAbgelehnt() {
        abgelehntBeiErfassung = 2;
    }

    @Dann("wird der Stapel mit der Seite des abgelehnten Auszugs angehalten und der Auftrag endet ohne Fehler")
    public void ablehnungPruefen() {
        assertThat(auftragFehler).isNull();
        assertThat(speicher.stapel.status()).isEqualTo("ANGEHALTEN");
        assertThat(speicher.meldungen).containsExactly(new StapelTrennungSpeicher.Meldung("AUSZUG_ABGELEHNT", 4));
        assertThat(abschlussAuftraege).isZero();
    }

    @Angenommen("die Seitenanalyse lässt eine Originalseite aus")
    public void analyseLaesstOriginalseiteAus() {
        List<AnalysierteSeite> seiten = speicher.stapel.seiten().subList(0, speicher.stapel.seiten().size() - 1);
        speicher.stapel = new StapelTrennungSpeicher.Stapel(speicher.stapel.id(), speicher.stapel.profil(),
                speicher.stapel.status(), speicher.stapel.schluessel(), speicher.stapel.version(),
                speicher.stapel.sha256(), speicher.stapel.groesse(), seiten);
    }

    @Dann("wird die Trennung wegen der fehlenden Analyse-Seite angehalten")
    public void fehlendeAnalyseSeitePruefen() {
        assertThat(speicher.stapel.status()).isEqualTo("ANGEHALTEN");
        assertThat(uploads).isEmpty();
        assertThat(speicher.meldungen).singleElement().satisfies(meldung -> {
            assertThat(meldung.code()).isEqualTo("SEITENBILANZ_UNGUELTIG");
            assertThat(meldung.seite()).isNull();
        });
        assertThat(abschlussAuftraege).isZero();
    }

    @Dann("bleibt der Stapel ungetrennt und der Auftrag schlägt fehl")
    public void trennungsfehlerPruefen() {
        assertThat(auftragFehler).isInstanceOf(IllegalStateException.class);
        assertThat(uploads).hasSize(1);
        assertThat(speicher.stapel.status()).isEqualTo("ANALYSIERT");
        assertThat(speicher.ergebnis).isNull();
        assertThat(speicher.zuordnungen).isEmpty();
        assertThat(abschlussId).isNull();
        assertThat(abschlussAuftraege).isZero();
    }

    @Angenommen("ein PDF-Auszug ist genau 50 MiB gross")
    public void auszugGrenzeVorbereiten() throws Exception {
        arbeitsverzeichnis = Files.createTempDirectory("stapel-auszug-grenze-");
        original = arbeitsverzeichnis.resolve("original.pdf");
        try (PDDocument pdf = new PDDocument()) {
            pdf.addPage(new org.apache.pdfbox.pdmodel.PDPage());
            pdf.save(original.toFile());
        }
    }

    @Wenn("die Auszugsgrenze geprüft wird")
    public void auszugGrenzePruefen() throws Exception {
        List<AnalysierteSeite> eineSeite = List.of(new AnalysierteSeite(1, AnalysierteSeite.Typ.INHALT, null,
                new java.math.BigDecimal("0.02")));
        StapelSpeicher exakt = new StapelSpeicher(stapelDaten(UUID.randomUUID(), eineSeite));
        StapelDokumentErzeuger exaktHandler = handler(exakt, new ErfassungStub(),
                (quelle, seiten, ziel) -> dateiMitGroesse(ziel, MAX_AUSZUG_GROESSE));
        exaktHandler.ausfuehren(auftrag(exakt.stapel.id()));
        grenzeExaktZulaessig = "GETRENNT".equals(exakt.stapel.status());

        int uploadsVorUebergrenze = uploads.size();
        StapelSpeicher zuGross = new StapelSpeicher(stapelDaten(UUID.randomUUID(), eineSeite));
        StapelDokumentErzeuger zuGrossHandler = handler(zuGross, new ErfassungStub(),
                (quelle, seiten, ziel) -> dateiMitGroesse(ziel, MAX_AUSZUG_GROESSE + 1));
        zuGrossHandler.ausfuehren(auftrag(zuGross.stapel.id()));
        grenzePlusByteAngehalten = "ANGEHALTEN".equals(zuGross.stapel.status())
                && uploads.size() == uploadsVorUebergrenze;
    }

    @Dann("wird erst ein Auszug über 50 MiB angehalten")
    public void auszugGrenzeAssertions() {
        assertThat(grenzeExaktZulaessig).isTrue();
        assertThat(grenzePlusByteAngehalten).isTrue();
    }

    @Angenommen("ein Stapel enthält nur eine knapp leere Seite")
    public void nurLeerseiteVorbereiten() {
        AnalysierteSeite seite = new AnalysierteSeite(1, AnalysierteSeite.Typ.LEER, null,
                new java.math.BigDecimal("0.000001"));
        leerseitenErgebnis = StapelTrenner.trennen(StapelTrenner.Profil.STAPEL, 1, List.of(seite), Set.of());
    }

    @Wenn("der Trenner das Einzelblatt auswertet")
    public void einzelblattAuswerten() {
    }

    @Dann("entsteht kein Dokument und die leere Seite wird protokolliert")
    public void nurLeerseiteAssertions() {
        assertThat(leerseitenErgebnis.dokumente()).isEmpty();
        assertThat(leerseitenErgebnis.meldungen()).anySatisfy(meldung -> {
            assertThat(meldung.art()).isEqualTo(StapelTrenner.Meldungsart.NUR_LEERSEITEN);
            assertThat(meldung.seite()).isEqualTo(1);
        });
    }

    @After
    public void aufraeumen() throws IOException {
        if (arbeitsverzeichnis != null && Files.exists(arbeitsverzeichnis)) {
            try (Stream<Path> pfade = Files.walk(arbeitsverzeichnis)) {
                assertAll("Arbeitsverzeichnis entfernen", pfade.sorted(java.util.Comparator.reverseOrder())
                        .<Executable>map(pfad -> () -> Files.delete(pfad)));
            }
        }
    }

    private static final class StapelSpeicher implements StapelTrennungSpeicher {
        private Stapel stapel;
        private StapelTrenner.Ergebnis ergebnis;
        private List<Zuordnung> zuordnungen = List.of();
        private List<Meldung> meldungen = List.of();

        private StapelSpeicher(Stapel stapel) {
            this.stapel = stapel;
        }

        @Override
        public Optional<Stapel> laden(UUID id) {
            return id.equals(stapel.id()) ? Optional.of(stapel) : Optional.empty();
        }

        @Override
        public Set<String> aktiveArten() {
            return Set.of("QUITTUNG");
        }

        @Override
        public void zeitgrenzenSetzen() {
        }

        @Override
        public void anhalten(UUID id, Meldung meldung) {
            stapel = new Stapel(stapel.id(), stapel.profil(), "ANGEHALTEN", stapel.schluessel(), stapel.version(),
                    stapel.sha256(), stapel.groesse(), stapel.seiten());
            meldungen = List.of(meldung);
        }

        private void analysiert(List<AnalysierteSeite> seiten) {
            stapel = new Stapel(stapel.id(), stapel.profil(), "ANALYSIERT", stapel.schluessel(), stapel.version(),
                    stapel.sha256(), stapel.groesse(), seiten);
        }

        @Override
        public void getrennt(UUID id, StapelTrenner.Ergebnis trennung, List<Zuordnung> dokumente,
                             List<Meldung> protokoll) {
            ergebnis = trennung;
            zuordnungen = List.copyOf(dokumente);
            meldungen = List.copyOf(protokoll);
            stapel = new Stapel(stapel.id(), stapel.profil(), "GETRENNT", stapel.schluessel(), stapel.version(),
                    stapel.sha256(), stapel.groesse(), stapel.seiten());
        }
    }

    private Auftrag auftrag(UUID stapelId) {
        return new Auftrag(1, new MandantCode("urinet"), StapelAuftragstypen.TRENNEN,
                new Nutzlast(Map.of("stapelId", stapelId)), 0);
    }

    private StapelTrennungSpeicher.Stapel stapelDaten(UUID id, List<AnalysierteSeite> seiten) throws IOException {
        return new StapelTrennungSpeicher.Stapel(id, StapelTrenner.Profil.STAPEL, "ANALYSIERT",
                "eingang/stapel/test.pdf", "synthetisch-v1", "0".repeat(64), Files.size(original), seiten);
    }

    private StapelDokumentErzeuger handler(StapelSpeicher stapelSpeicher, ErfassungStub dokumente,
                                           StapelPdfAuszug pdfAuszug) {
        AuftragService auftragService = new AuftragService(null, null, null, null) {
            @Override
            public void anspruchSichern(Auftrag auftrag) {
            }
        };
        StapelOriginalPort originalPort = (mandant, stapel, ziel) -> Files.copy(original, ziel);
        StapelAbschlussAusloesen abschluss = new StapelAbschlussAusloesen(null, auftragService) {
            @Override
            public void stapelGetrennt(UUID id) {
                assertThat(stapelSpeicher.stapel.status()).isEqualTo("GETRENNT");
                abschlussId = id;
                abschlussAuftraege++;
            }
        };
        TransactionManager transaktionen = (TransactionManager) Proxy.newProxyInstance(
                TransactionManager.class.getClassLoader(), new Class<?>[]{TransactionManager.class},
                (proxy, methode, argumente) -> {
                    if ("setTransactionTimeout".equals(methode.getName())) {
                        return null;
                    }
                    throw new UnsupportedOperationException(methode.getName());
                });
        StapelTrennungSpeichern speichern = new StapelTrennungSpeichern(
                new StapelTrennungTransaktion(auftragService, stapelSpeicher, abschluss, dokumente),
                transaktionen, Duration.ofSeconds(540), Duration.ofMinutes(15),
                Duration.ofSeconds(30), Duration.ofSeconds(5));
        SeitenAnalyseSpeicher seitenSpeicher = (id, seiten) -> {
            seitenAnalysen++;
            stapelSpeicher.analysiert(seiten);
        };
        StapelPdfSeitenzahl seitenzahl = new PdfBoxStapelPdfAuszug();
        KonfigurationLesen konfigurieren = () -> new Konfiguration(1, new Konfiguration.Einstellungen("12-31",
                null, null, null, null, null, new Konfiguration.StapelEinstellungen(null)), List.of());
        return new StapelDokumentErzeuger(stapelSpeicher, originalPort, new PdfBoxSeitenAnalyse(), seitenSpeicher,
                konfigurieren, seitenzahl, pdfAuszug, speichern, () -> MAX_AUSZUG_GROESSE, arbeitsverzeichnis);
    }

    private static void dateiMitGroesse(Path ziel, long groesse) throws IOException {
        try (FileChannel kanal = FileChannel.open(ziel, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            kanal.position(groesse - 1);
            kanal.write(ByteBuffer.wrap(new byte[]{0}));
        }
    }

    private final class ErfassungStub extends DokumentErfassen {
        private int naechsteId;
        private int aufrufe;

        private ErfassungStub() {
            super(null, null, null, null, null, null, null);
        }

        @Override
        public List<UploadErgebnis> imKontextErfassen(UploadAnfrage anfrage) {
            if (++aufrufe == fehlerBeiErfassung) {
                throw new IllegalStateException("Synthetischer Fehler der Dokumenterfassung");
            }
            if (aufrufe == abgelehntBeiErfassung) {
                return List.of(new UploadErgebnis.Abgelehnt("datei", Fehlercode.DATEI_ZU_GROSS));
            }
            uploads.add(anfrage);
            return List.of(new UploadErgebnis.Angenommen("datei", UUID.nameUUIDFromBytes(
                    ("dokument-" + naechsteId++).getBytes(java.nio.charset.StandardCharsets.UTF_8))));
        }
    }
}
