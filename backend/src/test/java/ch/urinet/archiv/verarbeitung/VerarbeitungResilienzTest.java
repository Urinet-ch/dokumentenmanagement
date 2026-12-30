package ch.urinet.archiv.verarbeitung;

import ch.urinet.archiv.ablage.TestAblage;
import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.ablage.domain.Ablageort;
import ch.urinet.archiv.ablage.domain.DateiRolle;
import ch.urinet.archiv.ablage.domain.DateiSchluessel;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.verarbeitung.VerarbeitungTestHilfe.Quelle;
import ch.urinet.archiv.verarbeitung.adapter.out.ocr.OcrTestdateien;
import ch.urinet.archiv.verarbeitung.adapter.out.ocr.WerkzeugImageTestRessource;
import ch.urinet.archiv.verarbeitung.application.Auftrag;
import ch.urinet.archiv.verarbeitung.application.ArchivierenHandler;
import ch.urinet.archiv.verarbeitung.application.AuftragArbeiter;
import ch.urinet.archiv.verarbeitung.application.AuftragHandler;
import ch.urinet.archiv.verarbeitung.application.AuftragHandlerVerzeichnis;
import ch.urinet.archiv.verarbeitung.application.AuftragSchlange;
import ch.urinet.archiv.verarbeitung.application.OcrPort;
import ch.urinet.archiv.verarbeitung.application.VerarbeitenHandler;
import ch.urinet.archiv.verarbeitung.application.VerarbeitungSpeichern;
import ch.urinet.archiv.verarbeitung.domain.AuftragTyp;
import ch.urinet.archiv.verarbeitung.domain.OcrEingabe;
import ch.urinet.archiv.verarbeitung.domain.OcrErgebnis;
import ch.urinet.archiv.verarbeitung.domain.OcrFehlgeschlagen;
import ch.urinet.archiv.verarbeitung.domain.WerkzeugNichtErreichbar;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.common.TestResourceScope;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.Config;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/** Fehlerpfade von VERARBEITEN mit synthetischen Dokumenten (Req 5.4, 5.6 und 5.7). */
@QuarkusTest
@Tag("start-5")
@WithTestResource(value = WerkzeugImageTestRessource.class, scope = TestResourceScope.MATCHING_RESOURCES)
class VerarbeitungResilienzTest {

    private static final String MANDANT = "urinet";
    private final List<AuftragArbeiter> arbeiter = new ArrayList<>();
    private final List<UUID> dokumentIds = new ArrayList<>();
    private Set<Long> auftraegeVorher = Set.of();

    @Inject VerarbeitungTestHilfe hilfe;
    @Inject AuftragTestHilfe auftraege;
    @Inject AuftragSchlange schlange;
    @Inject MandantKontext kontext;
    @Inject Instance<AuftragHandler> handler;
    @Inject Config config;
    @Inject VerarbeitungSpeichern speichern;
    @Inject AblagePort ablage;
    @Inject OcrPort ocr;
    @Inject ArchivierenHandler archivieren;
    @Inject Instance<AgroalDataSource> datenquelle;
    @ConfigProperty(name = "archiv.ocr.arbeitsverzeichnis") Path arbeitsverzeichnis;
    @TempDir Path temp;

    @BeforeEach
    void vorbereiten() throws Exception {
        hilfe.vorbereiten();
        auftraegeVorher = AuftragRestPruefung.bestand(datenquelle.get());
    }

    @AfterEach
    void aufraeumen() throws Exception {
        arbeiter.forEach(AuftragArbeiter::herunterfahren);
        try (Connection c = datenquelle.get().getConnection();
             PreparedStatement s = c.prepareStatement(
                     "delete from public.auftrag where mandant = ? and nutzlast->>'dokumentId' = ?")) {
            for (UUID id : dokumentIds) {
                s.setString(1, MANDANT);
                s.setString(2, id.toString());
                s.executeUpdate();
            }
        }
        try (Connection c = datenquelle.get().getConnection();
             PreparedStatement mail = c.prepareStatement(
                     "delete from m_urinet.mail_eingang where dokument_ids && ?")) {
            mail.setArray(1, c.createArrayOf("uuid", dokumentIds.toArray(UUID[]::new)));
            mail.executeUpdate();
        }
        AuftragRestPruefung.keineNeuen(datenquelle.get(), auftraegeVorher);
    }

    @Test
    void unterbrechungMittenImLaufErhaeltOriginalUndErlaubtWiederholung() throws Exception {
        UUID id = dokument();
        List<String> original = original(id);
        long auftrag = hilfe.einreihen(MANDANT, id);
        Halt halt = new Halt();
        AuftragArbeiter worker = worker(ablage, halt.ocr());
        CompletableFuture<Void> lauf = starten(worker);
        assertThat(halt.erreicht.await(30, TimeUnit.SECONDS)).isTrue();
        halt.thread.get().interrupt();
        lauf.get(30, TimeUnit.SECONDS);

        assertUnvollstaendig(id, original);
        assertThat(auftraege.zeile(auftrag).status()).isEqualTo("OFFEN");
        assertThat(auftraege.zeile(auftrag).versuche()).isEqualTo(1);
        auftraege.aendern(auftrag, "nicht_vor = now()");
        starten(worker(ablage, ocr)).get(5, TimeUnit.MINUTES);
        assertFertig(id, auftrag, original);
    }

    @Test
    void unterbrechungNachOcrRueckkehrVerhindertErgebnisCommit() throws Exception {
        UUID id = dokument();
        List<String> original = original(id);
        long auftrag = hilfe.einreihen(MANDANT, id);
        OcrPort abgeschlossenesOcr = schnellesOcr();
        OcrPort mitUnterbrechungNachRueckkehr = new OcrPort() {
            @Override
            public <T> T verarbeiten(OcrEingabe eingabe, Verwertung<T> verwertung) throws InterruptedException {
                T ergebnis = abgeschlossenesOcr.verarbeiten(eingabe, verwertung);
                Thread.currentThread().interrupt();
                return ergebnis;
            }

            @Override
            public String layoutText(Path pdf, Duration zeitgrenze) throws InterruptedException {
                return abgeschlossenesOcr.layoutText(pdf, zeitgrenze);
            }

            @Override
            public <T> T seitenbilder(Path pdf, Render render, Seitenverwertung<T> verwertung)
                    throws InterruptedException {
                return abgeschlossenesOcr.seitenbilder(pdf, render, verwertung);
            }
        };

        starten(worker(ablage, mitUnterbrechungNachRueckkehr)).get(30, TimeUnit.SECONDS);

        assertThat(hilfe.dokument(MANDANT, id)).containsEntry("status", "VERARBEITUNG")
                .containsEntry("s3_pdfa", null).containsEntry("volltext", null);
        assertThat(auftraege.zeile(auftrag).status()).isEqualTo("OFFEN");
        assertThat(auftraege.zeile(auftrag).versuche()).isEqualTo(1);
        assertThat(hilfe.versionen(MANDANT, VerarbeitungTestHilfe.pdfaSchluessel(id))).hasSize(1);

        auftraege.ausfuehren("update public.auftrag set nicht_vor = now() where id = " + auftrag);
        starten(worker(ablage, schnellesOcr())).get(30, TimeUnit.SECONDS);
        assertFertig(id, auftrag, original);
    }

    @Test
    @DisplayName("SR-B5-02: Wiederholungsverhalten")
    void ressourcengrenzeBeendetVerarbeitungOhneAutomatischeWiederholung() throws Exception {
        UUID id = dokument();
        long auftrag = hilfe.einreihen(MANDANT, id);
        OcrPort begrenzt = new OcrPort() {
            @Override
            public <T> T verarbeiten(OcrEingabe eingabe, Verwertung<T> verwertung) {
                throw new OcrFehlgeschlagen(OcrFehlgeschlagen.Art.RESSOURCEN_GRENZE,
                        "Synthetische Verarbeitungsgrenze");
            }

            @Override
            public String layoutText(Path pdf, Duration zeitgrenze) {
                throw new UnsupportedOperationException();
            }

            @Override
            public <T> T seitenbilder(Path pdf, Render render, Seitenverwertung<T> verwertung) {
                throw new UnsupportedOperationException();
            }
        };

        starten(worker(ablage, begrenzt)).get(30, TimeUnit.SECONDS);

        assertThat(auftraege.zeile(auftrag).status()).isEqualTo("FEHLER");
        assertThat(auftraege.zeile(auftrag).versuche()).isEqualTo(1);
        assertThat(hilfe.dokument(MANDANT, id)).containsEntry("status", "FEHLER");
        assertThat((String) hilfe.dokument(MANDANT, id).get("fehler"))
                .contains("Speicher- oder Ressourcengrenze")
                .doesNotContain("nach 3 Versuchen");
    }

    @Test
    void texterkennungsfehlerBeendetVerarbeitungOhneGrenzkontingent() throws Exception {
        AtomicInteger aufrufe = new AtomicInteger();
        OcrPort fehlerhaft = new OcrPort() {
            @Override
            public <T> T verarbeiten(OcrEingabe eingabe, Verwertung<T> verwertung) {
                aufrufe.incrementAndGet();
                throw new OcrFehlgeschlagen(OcrFehlgeschlagen.Art.TEXTERKENNUNG, "Synthetischer Fehler");
            }

            @Override
            public String layoutText(Path pdf, Duration zeitgrenze) {
                throw new UnsupportedOperationException();
            }

            @Override
            public <T> T seitenbilder(Path pdf, Render render, Seitenverwertung<T> verwertung) {
                throw new UnsupportedOperationException();
            }
        };
        for (int i = 0; i < 4; i++) {
            UUID id = dokument();
            long auftrag = hilfe.einreihen(MANDANT, id);
            starten(worker(ablage, fehlerhaft)).get(30, TimeUnit.SECONDS);
            assertThat(auftraege.zeile(auftrag).status()).isEqualTo("FEHLER");
            assertThat(auftraege.zeile(auftrag).versuche()).isEqualTo(1);
            assertThat(hilfe.dokument(MANDANT, id)).containsEntry("status", "FEHLER");
            assertThat((String) hilfe.dokument(MANDANT, id).get("fehler"))
                    .contains("Texterkennung", "Original ist unverändert",
                            "Eine andere Fassung des Dokuments verwenden", "das Dokument verwerfen")
                    .doesNotContain("Sie")
                    .doesNotContain("Pixelgrenze", "Ressourcengrenze", "3 Versuchen");
        }
        assertThat(aufrufe).hasValue(4);
    }

    @Test
    @DisplayName("SR-B5-02: Kontingent je Quelle und Absender")
    void nachDreiGrenzfehlernWirdWeitereDateiOhneUmwandlungInEingangskorbGelegt() throws Exception {
        AtomicInteger umwandlungen = new AtomicInteger();
        OcrPort begrenzt = new OcrPort() {
            @Override
            public <T> T verarbeiten(OcrEingabe eingabe, Verwertung<T> verwertung) {
                umwandlungen.incrementAndGet();
                throw new OcrFehlgeschlagen(OcrFehlgeschlagen.Art.RESSOURCEN_GRENZE,
                        "Synthetische Verarbeitungsgrenze");
            }

            @Override
            public String layoutText(Path pdf, Duration zeitgrenze) {
                throw new UnsupportedOperationException();
            }

            @Override
            public <T> T seitenbilder(Path pdf, Render render, Seitenverwertung<T> verwertung) {
                throw new UnsupportedOperationException();
            }
        };
        for (int versuch = 0; versuch < 3; versuch++) {
            UUID id = dokument();
            long auftrag = hilfe.einreihen(MANDANT, id);
            starten(worker(ablage, begrenzt)).get(30, TimeUnit.SECONDS);
            assertThat(auftraege.zeile(auftrag).status()).isEqualTo("FEHLER");
            assertThat(hilfe.dokument(MANDANT, id)).containsEntry("status", "FEHLER");
        }

        UUID ausgelassen = dokument();
        long auftrag = hilfe.einreihen(MANDANT, ausgelassen);
        starten(worker(ablage, begrenzt)).get(30, TimeUnit.SECONDS);

        assertThat(auftraege.zeile(auftrag).status()).isEqualTo("FERTIG");
        assertThat(umwandlungen).hasValue(3);
        assertThat(hilfe.dokument(MANDANT, ausgelassen))
                .containsEntry("status", "EINGANGSKORB")
                .containsEntry("pdfa_fehlt", true)
                .containsEntry("fehler", "Die Umwandlung wurde nicht gestartet. Das Original ist unverändert. "
                        + "Bitte später erneut versuchen.")
                .containsEntry("s3_pdfa", null);
        assertThat(original(ausgelassen)).hasSize(1);
        assertThat(hilfe.versionen(MANDANT, VerarbeitungTestHilfe.pdfaSchluessel(ausgelassen))).isEmpty();
    }

    @Test
    @DisplayName("SR-B5-02: Grenzfehler einer Quelle sperren andere Quellenart nicht")
    void grenzfehlerEinerQuelleBegrenzenAndereQuellenartNicht() throws Exception {
        AtomicInteger umwandlungen = new AtomicInteger();
        OcrPort begrenzt = grenzOcr(umwandlungen);
        for (int versuch = 0; versuch < 3; versuch++) {
            grenzfehler(dokument("SCAN", "scan-" + versuch + "@example.invalid"), begrenzt);
        }

        UUID andereQuelle = dokument("UPLOAD", "upload@example.invalid");
        long auftrag = hilfe.einreihen(MANDANT, andereQuelle);
        starten(worker(ablage, begrenzt)).get(30, TimeUnit.SECONDS);

        assertThat(auftraege.zeile(auftrag).status()).isEqualTo("FEHLER");
        assertThat(hilfe.dokument(MANDANT, andereQuelle)).containsEntry("status", "FEHLER");
        assertThat(umwandlungen).hasValue(4);
    }

    @Test
    @DisplayName("SR-B5-02: E-Mail-Absenderkontingent normalisiert Gross-/Kleinschreibung und Leerzeichen")
    void emailAbsenderkontingentNormalisiertGrossKleinschreibungUndLeerzeichen() throws Exception {
        AtomicInteger umwandlungen = new AtomicInteger();
        OcrPort begrenzt = grenzOcr(umwandlungen);
        List<String> quellenarten = List.of("SCAN", "UPLOAD", "GENERATOR");
        List<String> absender = List.of("Archiv-Test@example.invalid", "archiv-test@EXAMPLE.invalid",
                " ARCHIV-TEST@example.invalid ");
        for (int i = 0; i < quellenarten.size(); i++) {
            grenzfehler(dokument(quellenarten.get(i), absender.get(i)), begrenzt);
        }

        UUID andererAbsender = dokument("DRIVE", "anderer@example.invalid");
        long andererAuftrag = hilfe.einreihen(MANDANT, andererAbsender);
        starten(worker(ablage, begrenzt)).get(30, TimeUnit.SECONDS);
        assertThat(auftraege.zeile(andererAuftrag).status()).isEqualTo("FEHLER");
        assertThat(hilfe.dokument(MANDANT, andererAbsender)).containsEntry("status", "FEHLER");

        UUID gleicherAbsenderAndereSchreibung = dokument("WEBSEITE", "ARCHIV-TEST@example.invalid");
        long gleicherAuftrag = hilfe.einreihen(MANDANT, gleicherAbsenderAndereSchreibung);
        starten(worker(ablage, begrenzt)).get(30, TimeUnit.SECONDS);

        assertThat(auftraege.zeile(gleicherAuftrag).status()).isEqualTo("FERTIG");
        assertThat(hilfe.dokument(MANDANT, gleicherAbsenderAndereSchreibung))
                .containsEntry("status", "EINGANGSKORB")
                .containsEntry("pdfa_fehlt", true);
        assertThat(umwandlungen).hasValue(4);
    }

    @Test
    @DisplayName("SR-B5-02: Verarbeitungsprüfung")
    void beschaedigtesPdfEndetNachWiederholungenMitFehlerOhneDateiinhalt() throws Exception {
        String inhalt = "Synthetischer PDF-Inhalt der ungueltig ist";
        UUID id = anlegen(MANDANT, "SCAN", List.of(new Quelle(DateiRolle.ORIGINAL, 1, "pdf",
                "application/pdf", inhalt.getBytes(StandardCharsets.UTF_8))));
        long auftrag = hilfe.einreihen(MANDANT, id);

        for (int versuch = 1; versuch <= 3; versuch++) {
            starten(worker(ablage, ocr)).get(30, TimeUnit.SECONDS);
            if (versuch < 3) {
                assertThat(auftraege.zeile(auftrag).status()).isEqualTo("OFFEN");
                auftraege.aendern(auftrag, "nicht_vor = now()");
            }
        }

        assertThat(auftraege.zeile(auftrag).status()).isEqualTo("FEHLER");
        assertThat(auftraege.zeile(auftrag).versuche()).isEqualTo(3);
        Map<String, Object> dokument = hilfe.dokument(MANDANT, id);
        assertThat(dokument).containsEntry("status", "FEHLER").containsEntry("pdfa_fehlt", false)
                .containsEntry("s3_pdfa", null);
        assertThat((String) dokument.get("fehler")).contains("nach 3 Versuchen").doesNotContain(inhalt);
    }

    @Test
    void herunterfahrenUndNeuerWorkerSetzenDenAuftragFort() throws Exception {
        UUID id = dokument();
        List<String> original = original(id);
        long auftrag = hilfe.einreihen(MANDANT, id);
        Halt halt = new Halt();
        AuftragArbeiter alterWorker = worker(ablage, halt.ocr());
        CompletableFuture<Void> lauf = starten(alterWorker);
        assertThat(halt.erreicht.await(30, TimeUnit.SECONDS)).isTrue();
        alterWorker.herunterfahren();
        lauf.get(30, TimeUnit.SECONDS);

        assertUnvollstaendig(id, original);
        assertThat(auftraege.zeile(auftrag).status()).isEqualTo("OFFEN");
        assertThat(auftraege.zeile(auftrag).versuche()).isZero();
        starten(worker(ablage, ocr)).get(5, TimeUnit.MINUTES);
        assertFertig(id, auftrag, original);
    }

    @Test
    void doppelteZustellungVeraendertDasErgebnisNicht() throws Exception {
        UUID id = dokument();
        List<String> original = original(id);
        long erster = hilfe.einreihen(MANDANT, id);
        AuftragArbeiter worker = worker(ablage, ocr);
        starten(worker).get(5, TimeUnit.MINUTES);
        assertFertig(id, erster, original);
        Map<String, Object> stand = hilfe.dokument(MANDANT, id);
        List<String> pdfa = hilfe.versionen(MANDANT, VerarbeitungTestHilfe.pdfaSchluessel(id));
        List<String> vorschau = hilfe.versionen(MANDANT, VerarbeitungTestHilfe.vorschauOrdner(id));
        List<?> folgeauftraege = hilfe.auftraege("KI_VORSCHLAG", id);

        long zweiter = hilfe.einreihen(MANDANT, id);
        starten(worker).get(5, TimeUnit.MINUTES);
        assertThat(auftraege.zeile(zweiter).status()).isEqualTo("FERTIG");
        assertThat(hilfe.dokument(MANDANT, id)).isEqualTo(stand);
        assertThat(hilfe.versionen(MANDANT, VerarbeitungTestHilfe.pdfaSchluessel(id))).isEqualTo(pdfa);
        assertThat(hilfe.versionen(MANDANT, VerarbeitungTestHilfe.vorschauOrdner(id))).isEqualTo(vorschau);
        assertThat(hilfe.auftraege("KI_VORSCHLAG", id)).isEqualTo(folgeauftraege);
    }

    @Test
    void doppelteArchivierungVeraendertDasArchivNicht() throws Exception {
        UUID id = anlegen(MANDANT, "SCAN", "ARCHIVIERUNG",
                List.of(new Quelle(DateiRolle.ORIGINAL, 1, "pdf", "application/pdf",
                        OcrTestdateien.textPdf("Synthetische Archivierung"))));
        auftraege.ausfuehren("update m_urinet.dokument set pdfa_fehlt = true where id = '" + id + "'");
        String nutzlast = "{\"" + ArchivierenHandler.DOKUMENT_ID + "\":\"" + id + "\"}";
        long erster = auftraege.rohEinreihen(MANDANT, ArchivierenHandler.TYP, nutzlast);
        AuftragArbeiter worker = worker(archivieren);
        starten(worker).get(5, TimeUnit.MINUTES);
        assertThat(auftraege.zeile(erster).status()).isEqualTo("FERTIG");
        Map<String, Object> stand = hilfe.dokument(MANDANT, id);
        assertThat(stand).containsEntry("status", "ARCHIVIERT");
        String archivOrdner = DateiSchluessel.ordner(Ablageort.ARCHIV, VerarbeitungTestHilfe.JAHR, id);
        List<String> archiv = hilfe.versionen(MANDANT, archivOrdner);
        assertThat(archiv).hasSize(1);
        assertThat(hilfe.versionen(MANDANT, VerarbeitungTestHilfe.eingangOrdner(id))).isEmpty();

        long zweiter = auftraege.rohEinreihen(MANDANT, ArchivierenHandler.TYP, nutzlast);
        starten(worker).get(5, TimeUnit.MINUTES);
        assertThat(auftraege.zeile(zweiter).status()).isEqualTo("FERTIG");
        assertThat(hilfe.dokument(MANDANT, id)).isEqualTo(stand);
        assertThat(hilfe.versionen(MANDANT, archivOrdner)).isEqualTo(archiv);
    }

    @Test
    void vollerDatentraegerBeimSchreibenErhaeltOriginalUndErlaubtWiederholung() throws Exception {
        UUID id = dokument();
        List<String> original = original(id);
        long auftrag = hilfe.einreihen(MANDANT, id);
        AtomicReference<Path> teildatei = new AtomicReference<>();
        AblagePort fehlerhafteAblage = AblagePort.class.cast(Proxy.newProxyInstance(
                AblagePort.class.getClassLoader(), new Class<?>[]{AblagePort.class}, (proxy, methode, argumente) -> {
                    if (methode.getName().equals("lesenEingang")) {
                        Path ziel = (Path) argumente[4];
                        Files.write(ziel, new byte[]{1});
                        teildatei.set(ziel);
                        throw new UncheckedIOException(new FileSystemException("synthetische-quelle", null,
                                "No space left on device"));
                    }
                    try {
                        return methode.invoke(ablage, argumente);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
                }));
        starten(worker(fehlerhafteAblage, ocr)).get(30, TimeUnit.SECONDS);
        assertUnvollstaendig(id, original);
        assertThat(teildatei.get()).isNotNull().doesNotExist();
        assertThat(auftraege.zeile(auftrag).status()).isEqualTo("OFFEN");
        assertThat(auftraege.zeile(auftrag).versuche()).isEqualTo(1);

        auftraege.aendern(auftrag, "nicht_vor = now()");
        starten(worker(ablage, ocr)).get(5, TimeUnit.MINUTES);
        assertFertig(id, auftrag, original);
    }

    @Test
    void datenbankverbindungBeimSpeichernAbgebrochenRolltZurueckUndErlaubtWiederholung() throws Exception {
        UUID id = dokument();
        List<String> original = original(id);
        long auftrag = hilfe.einreihen(MANDANT, id);
        String suffix = UUID.randomUUID().toString().replace("-", "");
        String funktion = "resilienz_" + suffix;
        int schluessel1 = 1_000_000 + (id.hashCode() & 0x3fffffff);
        int schluessel2 = 1_000_000 + (suffix.hashCode() & 0x3fffffff);
        OcrPort schnell = schnellesOcr();
        try (Connection sperrVerbindung = datenquelle.get().getConnection();
             Connection steuerung = datenquelle.get().getConnection();
             Statement sql = steuerung.createStatement()) {
            sperrVerbindung.setAutoCommit(false);
            try (PreparedStatement sperren = sperrVerbindung.prepareStatement("select pg_advisory_xact_lock(?, ?)")) {
                sperren.setInt(1, schluessel1);
                sperren.setInt(2, schluessel2);
                sperren.execute();
            }
            sql.execute("create function public." + funktion + "() returns trigger language plpgsql as $$ "
                    + "begin if new.id = '" + id + "'::uuid and new.s3_pdfa is not null then "
                    + "perform pg_advisory_xact_lock(" + schluessel1 + ", " + schluessel2 + "); "
                    + "end if; return new; end $$");
            try {
                sql.execute("create trigger " + funktion + " after update of s3_pdfa on m_urinet.dokument "
                        + "for each row execute function public." + funktion + "()");
                try {
                    CompletableFuture<Void> lauf = starten(worker(ablage, schnell));
                    int pid = wartendeSitzung(steuerung, schluessel1, schluessel2, lauf);
                    try (PreparedStatement beenden = steuerung.prepareStatement("select pg_terminate_backend(?)")) {
                        beenden.setInt(1, pid);
                        try (ResultSet ergebnis = beenden.executeQuery()) {
                            assertThat(ergebnis.next() && ergebnis.getBoolean(1)).isTrue();
                        }
                    }
                    lauf.get(30, TimeUnit.SECONDS);
                } finally {
                    sperrVerbindung.rollback();
                    sql.execute("drop trigger " + funktion + " on m_urinet.dokument");
                }
            } finally {
                sql.execute("drop function public." + funktion + "()");
            }
        }
        assertThat(original(id)).isEqualTo(original);
        assertThat(hilfe.dokument(MANDANT, id)).containsEntry("status", "VERARBEITUNG")
                .containsEntry("s3_pdfa", null).containsEntry("seiten", null).containsEntry("volltext", null);
        assertThat(hilfe.auftraege("KI_VORSCHLAG", id)).isEmpty();
        assertThat(hilfe.versionen(MANDANT, VerarbeitungTestHilfe.pdfaSchluessel(id))).hasSize(1);
        assertThat(auftraege.zeile(auftrag).status()).isEqualTo("OFFEN");
        assertThat(auftraege.zeile(auftrag).versuche()).isEqualTo(1);
        auftraege.aendern(auftrag, "nicht_vor = now()");
        starten(worker(ablage, schnell)).get(30, TimeUnit.SECONDS);
        assertFertig(id, auftrag, original);
    }

    @Test
    void voruebergehenderSpeicherausfallLaesstAuftragOffenUndErlaubtWiederholung() throws Exception {
        UUID id = dokument();
        List<String> original = original(id);
        long auftrag = hilfe.einreihen(MANDANT, id);
        AtomicInteger lesungen = new AtomicInteger();
        AblagePort einmalGestoert = AblagePort.class.cast(Proxy.newProxyInstance(
                AblagePort.class.getClassLoader(), new Class<?>[]{AblagePort.class}, (proxy, methode, argumente) -> {
                    if (methode.getName().equals("lesenEingang") && lesungen.getAndIncrement() == 0) {
                        throw new FachFehler(Fehlercode.SPEICHER_NICHT_ERREICHBAR);
                    }
                    try {
                        return methode.invoke(ablage, argumente);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
                }));

        starten(worker(einmalGestoert, ocr)).get(30, TimeUnit.SECONDS);

        assertThat(lesungen).hasValue(1);
        assertUnvollstaendig(id, original);
        assertThat(auftraege.zeile(auftrag).status()).isEqualTo("OFFEN");
        assertThat(auftraege.zeile(auftrag).versuche()).isEqualTo(1);
        auftraege.aendern(auftrag, "nicht_vor = now()");
        starten(worker(ablage, ocr)).get(5, TimeUnit.MINUTES);

        assertFertig(id, auftrag, original);
        assertThat(lesungen).hasValue(1);
    }

    @Test
    void voruebergehenderWerkzeugausfallLaesstOriginalUndErlaubtWiederholung() throws Exception {
        UUID id = dokument();
        List<String> original = original(id);
        long auftrag = hilfe.einreihen(MANDANT, id);
        AtomicInteger aufrufe = new AtomicInteger();
        OcrPort einmalGestoert = werkzeugEinmalGestoert(aufrufe);

        starten(worker(ablage, einmalGestoert)).get(30, TimeUnit.SECONDS);

        assertThat(aufrufe).hasValue(1);
        assertUnvollstaendig(id, original);
        assertThat(auftraege.zeile(auftrag).status()).isEqualTo("OFFEN");
        assertThat(auftraege.zeile(auftrag).versuche()).isEqualTo(1);
        auftraege.aendern(auftrag, "nicht_vor = now()");
        starten(worker(ablage, einmalGestoert)).get(5, TimeUnit.MINUTES);

        assertFertig(id, auftrag, original);
        assertThat(aufrufe).hasValue(2);
    }

    @Test
    void mailNachAnnahmeBeiEinmaligemWerkzeugausfallWirdOhneDoppelVerarbeitet() throws Exception {
        UUID id = dokument("EMAIL", "inhaber@example.invalid");
        List<String> original = original(id);
        long auftrag = hilfe.einreihen(MANDANT, id);
        assertThat(mailDokumente(id)).isOne();
        assertThat(verarbeitenAuftraege(id)).isOne();

        AtomicInteger aufrufe = new AtomicInteger();
        OcrPort einmalGestoert = werkzeugEinmalGestoert(aufrufe);
        starten(worker(ablage, einmalGestoert)).get(30, TimeUnit.SECONDS);

        assertThat(aufrufe).hasValue(1);
        assertUnvollstaendig(id, original);
        assertThat(auftraege.zeile(auftrag).status()).isEqualTo("OFFEN");
        assertThat(auftraege.zeile(auftrag).versuche()).isEqualTo(1);
        assertThat(mailDokumente(id)).isOne();
        assertThat(verarbeitenAuftraege(id)).isOne();

        auftraege.aendern(auftrag, "nicht_vor = now()");
        starten(worker(ablage, einmalGestoert)).get(5, TimeUnit.MINUTES);

        assertFertig(id, auftrag, original);
        assertThat(mailDokumente(id)).isOne();
        assertThat(verarbeitenAuftraege(id)).isOne();
        assertThat(aufrufe).hasValue(2);

        UUID kontrolle = dokument("EMAIL", "inhaber@example.invalid");
        long kontrolleAuftrag = hilfe.einreihen(MANDANT, kontrolle);
        List<String> kontrollOriginal = original(kontrolle);
        starten(worker(ablage, ocr)).get(5, TimeUnit.MINUTES);
        assertFertig(kontrolle, kontrolleAuftrag, kontrollOriginal);
        assertThat(mailDokumente(kontrolle)).isOne();
        assertThat(verarbeitenAuftraege(kontrolle)).isOne();
    }

    @Test
    void datenbankfehlerNachGesperrterArchivkopieWirdOhneDoppeldateiWiederholt() throws Exception {
        UUID id = anlegen(MANDANT, "SCAN", "ARCHIVIERUNG", List.of(new Quelle(DateiRolle.ORIGINAL, 1, "pdf",
                "application/pdf", OcrTestdateien.textPdf("Synthetischer Archivierungsfehler"))));
        auftraege.ausfuehren("update m_urinet.dokument set art = 'LOHNABRECHNUNG', bestaetigt = now(), "
                + "bestaetigt_von = 'test', geschaeftsjahr = 2026, pdfa_fehlt = true where id = '" + id + "'");
        List<String> original = original(id);
        long auftrag = auftraege.rohEinreihen(MANDANT, ArchivierenHandler.TYP,
                "{\"" + ArchivierenHandler.DOKUMENT_ID + "\":\"" + id + "\"}");
        String archivSchluessel = DateiSchluessel.original(VerarbeitungTestHilfe.JAHR, id, 1, "pdf")
                .pfad(Ablageort.ARCHIV);
        String suffix = UUID.randomUUID().toString().replace("-", "");
        String funktion = "archivierung_dbfehler_" + suffix;
        String trigger = funktion + "_trigger";

        try (Connection steuerung = datenquelle.get().getConnection();
             Statement sql = steuerung.createStatement()) {
            sql.execute("create function public." + funktion + "() returns trigger language plpgsql as $$ begin "
                    + "if new.id = '" + id + "'::uuid and new.status = 'ARCHIVIERT' then "
                    + "raise exception 'synthetischer Datenbankfehler'; end if; return new; end $$");
            try {
                sql.execute("create trigger " + trigger + " before update of status on m_urinet.dokument "
                        + "for each row execute function public." + funktion + "()");
                starten(worker(archivieren)).get(30, TimeUnit.SECONDS);
            } finally {
                sql.execute("drop trigger if exists " + trigger + " on m_urinet.dokument");
                sql.execute("drop function if exists public." + funktion + "()");
            }
        }

        List<String> ersteArchivkopie = hilfe.versionen(MANDANT, archivSchluessel);
        assertThat(ersteArchivkopie).hasSize(1);
        String archivVersion = ersteArchivkopie.getFirst().substring(archivSchluessel.length() + 1);
        assertThat(TestAblage.gesperrt(MANDANT, archivSchluessel, archivVersion)).isTrue();
        assertThat(hilfe.dokument(MANDANT, id)).containsEntry("status", "ARCHIVIERUNG");
        assertThat(original(id)).isEqualTo(original);
        assertThat(auftraege.zeile(auftrag).status()).isEqualTo("OFFEN");
        assertThat(auftraege.zeile(auftrag).versuche()).isEqualTo(1);

        auftraege.aendern(auftrag, "nicht_vor = now()");
        starten(worker(archivieren)).get(30, TimeUnit.SECONDS);

        assertThat(auftraege.zeile(auftrag).status()).isEqualTo("FERTIG");
        assertThat(hilfe.dokument(MANDANT, id)).containsEntry("status", "ARCHIVIERT");
        assertThat(hilfe.versionen(MANDANT, archivSchluessel)).containsExactlyElementsOf(ersteArchivkopie);
        assertThat(hilfe.versionen(MANDANT, VerarbeitungTestHilfe.eingangOrdner(id))).isEmpty();
        assertThat(TestAblage.gesperrt(MANDANT, archivSchluessel, archivVersion)).isTrue();
    }

    private OcrPort werkzeugEinmalGestoert(AtomicInteger aufrufe) {
        return new OcrPort() {
            @Override
            public <T> T verarbeiten(OcrEingabe eingabe, Verwertung<T> verwertung)
                    throws InterruptedException {
                if (aufrufe.getAndIncrement() == 0) {
                    throw new WerkzeugNichtErreichbar("Werkzeugdienst nicht erreichbar",
                            new IOException("synthetische Störung"));
                }
                return ocr.verarbeiten(eingabe, verwertung);
            }

            @Override
            public String layoutText(Path pdf, Duration zeitgrenze) throws InterruptedException {
                return ocr.layoutText(pdf, zeitgrenze);
            }

            @Override
            public <T> T seitenbilder(Path pdf, Render render, Seitenverwertung<T> verwertung)
                    throws InterruptedException {
                return ocr.seitenbilder(pdf, render, verwertung);
            }
        };
    }

    private long mailDokumente(UUID id) throws SQLException {
        return ((Number) auftraege.wertAus("select count(*) from m_urinet.mail_eingang where '" + id
                + "'::uuid = any(dokument_ids)")).longValue();
    }

    private long verarbeitenAuftraege(UUID id) throws SQLException {
        return ((Number) auftraege.wertAus("select count(*) from public.auftrag where mandant = 'urinet' "
                + "and typ = 'VERARBEITEN' and nutzlast->>'dokumentId' = '" + id + "'")).longValue();
    }

    private int wartendeSitzung(Connection verbindung, int schluessel1, int schluessel2,
                                CompletableFuture<Void> lauf) throws Exception {
        long frist = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
        try (PreparedStatement abfrage = verbindung.prepareStatement(
                "select pid from pg_locks where locktype = 'advisory' and classid = ?::oid "
                        + "and objid = ?::oid and objsubid = 2 and not granted")) {
            abfrage.setInt(1, schluessel1);
            abfrage.setInt(2, schluessel2);
            while (System.nanoTime() < frist && !lauf.isDone()) {
                try (ResultSet zeile = abfrage.executeQuery()) {
                    if (zeile.next()) {
                        return zeile.getInt(1);
                    }
                }
                Thread.yield();
            }
        }
        throw new AssertionError("Speichern erreichte die Datenbanksperre nicht");
    }

    private OcrPort schnellesOcr() throws IOException {
        Path pdf = temp.resolve("synthetisch.pdf");
        Files.write(pdf, OcrTestdateien.textPdf("Synthetische PDF/A-Attrappe"));
        return new OcrPort() {
            @Override
            public <T> T verarbeiten(OcrEingabe eingabe, Verwertung<T> verwertung) throws InterruptedException {
                try {
                    return verwertung.verwerten(new OcrErgebnis(Optional.of(pdf), Optional.empty(), "synthetisch",
                            List.of(), false, false));
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }

            @Override
            public String layoutText(Path datei, Duration zeitgrenze) throws InterruptedException {
                return ocr.layoutText(datei, zeitgrenze);
            }

            @Override
            public <T> T seitenbilder(Path datei, Render render, Seitenverwertung<T> verwertung)
                    throws InterruptedException {
                return ocr.seitenbilder(datei, render, verwertung);
            }
        };
    }

    private UUID anlegen(String mandant, String quelle, List<Quelle> dateien) throws SQLException {
        return anlegen(mandant, quelle, "NEU", dateien);
    }

    private UUID anlegen(String mandant, String quelle, String status, List<Quelle> dateien) throws SQLException {
        UUID id = hilfe.anlegen(mandant, quelle, status, dateien);
        dokumentIds.add(id);
        return id;
    }

    private UUID dokument() throws Exception {
        return anlegen(MANDANT, "SCAN", List.of(new Quelle(DateiRolle.ORIGINAL, 1, "pdf",
                "application/pdf", OcrTestdateien.textPdf("Synthetischer Resilienztest"))));
    }

    private UUID dokument(String quelle, String absender) throws Exception {
        UUID id = anlegen(MANDANT, quelle, List.of(new Quelle(DateiRolle.ORIGINAL, 1, "pdf",
                "application/pdf", OcrTestdateien.textPdf("Synthetischer Resilienztest"))));
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement mail = verbindung.prepareStatement(
                     "insert into m_urinet.mail_eingang (message_id, absender, status, dokument_ids) "
                             + "values (?, ?, 'ERFASST', ?)")) {
            mail.setString(1, UUID.randomUUID() + "@example.invalid");
            mail.setString(2, absender);
            mail.setArray(3, verbindung.createArrayOf("uuid", new UUID[]{id}));
            mail.executeUpdate();
        }
        return id;
    }

    private void grenzfehler(UUID id, OcrPort begrenzt) throws Exception {
        long auftrag = hilfe.einreihen(MANDANT, id);
        starten(worker(ablage, begrenzt)).get(30, TimeUnit.SECONDS);
        assertThat(auftraege.zeile(auftrag).status()).isEqualTo("FEHLER");
        assertThat(hilfe.dokument(MANDANT, id)).containsEntry("status", "FEHLER");
    }

    private static OcrPort grenzOcr(AtomicInteger umwandlungen) {
        return new OcrPort() {
            @Override
            public <T> T verarbeiten(OcrEingabe eingabe, Verwertung<T> verwertung) {
                umwandlungen.incrementAndGet();
                throw new OcrFehlgeschlagen(OcrFehlgeschlagen.Art.RESSOURCEN_GRENZE,
                        "Synthetische Verarbeitungsgrenze");
            }

            @Override
            public String layoutText(Path pdf, Duration zeitgrenze) {
                throw new UnsupportedOperationException();
            }

            @Override
            public <T> T seitenbilder(Path pdf, Render render, Seitenverwertung<T> verwertung) {
                throw new UnsupportedOperationException();
            }
        };
    }

    private List<String> original(UUID id) {
        String schluessel = DateiSchluessel.original(VerarbeitungTestHilfe.JAHR, id, 1, "pdf")
                .pfad(Ablageort.EINGANG);
        return hilfe.versionen(MANDANT, schluessel);
    }

    private void assertUnvollstaendig(UUID id, List<String> original) throws Exception {
        assertThat(original).hasSize(1);
        assertThat(original(id)).isEqualTo(original);
        assertThat(hilfe.dokument(MANDANT, id)).containsEntry("status", "VERARBEITUNG")
                .containsEntry("s3_pdfa", null).containsEntry("seiten", null).containsEntry("volltext", null);
        assertThat(hilfe.versionen(MANDANT, VerarbeitungTestHilfe.pdfaSchluessel(id))).isEmpty();
        assertThat(hilfe.auftraege("KI_VORSCHLAG", id)).isEmpty();
    }

    private void assertFertig(UUID id, long auftrag, List<String> original) throws Exception {
        assertThat(auftraege.zeile(auftrag).status()).isEqualTo("FERTIG");
        assertThat(original(id)).isEqualTo(original);
        assertThat(hilfe.dokument(MANDANT, id).get("s3_version_pdfa")).isNotNull();
        assertThat(hilfe.versionen(MANDANT, VerarbeitungTestHilfe.pdfaSchluessel(id))).hasSize(1);
    }

    private AuftragArbeiter worker(AblagePort testAblage, OcrPort testOcr) {
        var verarbeiten = new VerarbeitenHandler(speichern, testAblage, testOcr, arbeitsverzeichnis);
        return worker(verarbeiten);
    }

    private AuftragArbeiter worker(AuftragHandler testHandler) {
        var verzeichnis = new AuftragHandlerVerzeichnis(handler, config) {
            @Override
            public Set<AuftragTyp> typen() {
                return Set.of(testHandler.typ());
            }

            @Override
            public AuftragHandler handler(AuftragTyp typ) {
                return testHandler;
            }
        };
        var worker = new AuftragArbeiter(schlange, verzeichnis, kontext, 1, Duration.ofSeconds(1),
                Duration.ofSeconds(5), "A");
        arbeiter.add(worker);
        return worker;
    }

    private AuftragArbeiter worker(AuftragHandler testHandler, Duration zeitgrenze) {
        var verzeichnis = new AuftragHandlerVerzeichnis(handler, config) {
            @Override
            public Set<AuftragTyp> typen() {
                return Set.of(testHandler.typ());
            }

            @Override
            public AuftragHandler handler(AuftragTyp typ) {
                return testHandler;
            }

            @Override
            public Duration zeitgrenze(AuftragTyp typ) {
                return zeitgrenze;
            }
        };
        var worker = new AuftragArbeiter(schlange, verzeichnis, kontext, 1, Duration.ofMillis(100),
                Duration.ofSeconds(1), "A");
        arbeiter.add(worker);
        return worker;
    }

    @Test
    void verarbeitungsZeitgrenzeSetztSofortFehlerOhneWiederholung() throws Exception {
        AuftragHandler haengend = new AuftragHandler() {
            @Override
            public AuftragTyp typ() {
                return VerarbeitenHandler.TYP;
            }

            @Override
            public void ausfuehren(Auftrag auftrag) throws InterruptedException {
                Thread.sleep(TimeUnit.SECONDS.toMillis(5));
            }
        };
        UUID id = dokument();
        long auftrag = hilfe.einreihen(MANDANT, id);

        starten(worker(haengend, Duration.ofMillis(200))).get(10, TimeUnit.SECONDS);

        assertThat(auftraege.zeile(auftrag).status()).isEqualTo("FEHLER");
        assertThat(auftraege.zeile(auftrag).versuche()).isEqualTo(1);
    }

    private CompletableFuture<Void> starten(AuftragArbeiter worker) {
        List<CompletableFuture<Void>> laeufe = worker.abholen();
        assertThat(laeufe).hasSize(1);
        return laeufe.getFirst();
    }

    private class Halt {
        private final CountDownLatch erreicht = new CountDownLatch(1);
        private final AtomicReference<Thread> thread = new AtomicReference<>();

        OcrPort ocr() {
            return new OcrPort() {
                @Override
                public <T> T verarbeiten(OcrEingabe eingabe, Verwertung<T> verwertung) throws InterruptedException {
                    thread.set(Thread.currentThread());
                    erreicht.countDown();
                    new CountDownLatch(1).await();
                    throw new AssertionError("Unterbrechung erwartet");
                }

                @Override
                public String layoutText(Path pdf, Duration zeitgrenze) throws InterruptedException {
                    return ocr.layoutText(pdf, zeitgrenze);
                }

                @Override
                public <T> T seitenbilder(Path pdf, Render render, Seitenverwertung<T> verwertung)
                        throws InterruptedException {
                    return ocr.seitenbilder(pdf, render, verwertung);
                }
            };
        }
    }
}
