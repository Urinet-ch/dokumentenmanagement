package ch.urinet.archiv.export.application;

import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.ablage.application.Exportziel;
import ch.urinet.archiv.ablage.domain.AbgelegteDatei;
import ch.urinet.archiv.ablage.domain.Kopie;
import ch.urinet.archiv.ablage.domain.Pruefsumme;
import ch.urinet.archiv.ablage.domain.Stufe;
import ch.urinet.archiv.export.domain.Export;
import ch.urinet.archiv.export.domain.ExportFehlerart;
import ch.urinet.archiv.export.domain.ExportStatus;
import ch.urinet.archiv.verarbeitung.domain.AuftragFehler;
import ch.urinet.archiv.gemeinsam.LogMitschnitt;
import ch.urinet.archiv.konfiguration.domain.Konfiguration;
import ch.urinet.archiv.konfiguration.domain.SteuerKonfiguration;
import ch.urinet.archiv.konfiguration.domain.SteuerMandantenart;
import ch.urinet.archiv.mandant.application.MandantEinstellungen;
import ch.urinet.archiv.mandant.domain.Geschaeftsjahresende;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import ch.urinet.archiv.verarbeitung.application.Auftrag;
import ch.urinet.archiv.verarbeitung.domain.Nutzlast;
import jakarta.persistence.PersistenceException;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ExportJahrHandlerTest {

    private static final MandantCode MANDANT = new MandantCode("urinet");
    private static final UUID EXPORT_ID = UUID.fromString("6a62ca5a-f5ec-4e16-9423-e5fd19080de1");
    private static final UUID FEHLER_ID = UUID.fromString("a8a2c891-89a6-4dca-9fe5-2fa5c9e191d8");

    @Test
    void fehlendeExportIdUndUnbekannterExportBrechenAb() {
        SpeichernStub speichern = new SpeichernStub(Optional.empty());
        ExportJahrHandler handler = handler(speichern, ziel(new ExportzielStub(false)).port, Stufe.B,
                new AtomicInteger());

        assertThatThrownBy(() -> handler.ausfuehren(auftrag(Nutzlast.leer())))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(ExportJahrHandler.EXPORT_ID);
        assertThatThrownBy(() -> handler.ausfuehren(auftrag(nutzlast(EXPORT_ID))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(EXPORT_ID.toString());
    }

    @Test
    void exportDerNichtMehrOffenIstSchreibtUndMeldetNicht() throws Exception {
        for (ExportStatus status : List.of(ExportStatus.FERTIG, ExportStatus.FEHLER)) {
            SpeichernStub speichern = new SpeichernStub(Optional.of(export(status)));
            ExportzielStub ziel = new ExportzielStub(false);
            AtomicInteger mails = new AtomicInteger();
            AblageAufruf ablage = ziel(ziel);

            handler(speichern, ablage.port, Stufe.B, mails).ausfuehren(auftrag(nutzlast(EXPORT_ID)));

            assertThat(ablage.lebenszyklusAufrufe).as("Lebenszyklus bei %s", status).hasValue(0);
            assertThat(ziel.abgeschlossen).as("abgeschlossen bei %s", status).isFalse();
            assertThat(ziel.geschlossen).as("geschlossen bei %s", status).isFalse();
            assertThat(speichern.fertigAufrufe).as("fertig bei %s", status).isZero();
            assertThat(mails).as("Mails bei %s", status).hasValue(0);
        }
    }

    @Test
    void bereitsAbgeschlossenerExportWirdNichtGemeldet() throws Exception {
        SpeichernStub speichern = new SpeichernStub(Optional.of(export(ExportStatus.OFFEN)));
        speichern.fertigErgebnis = false;
        ExportzielStub ziel = new ExportzielStub(false);
        AtomicInteger mails = new AtomicInteger();

        handler(speichern, ziel(ziel).port, Stufe.B, mails).ausfuehren(auftrag(nutzlast(EXPORT_ID)));

        assertThat(speichern.fertigAufrufe).isEqualTo(1);
        assertThat(ziel.abgeschlossen).isTrue();
        assertThat(ziel.geschlossen).isTrue();
        assertThat(mails).hasValue(0);
    }

    @Test
    void stufePSchliesstExportAbAberVersendetKeineMail() throws Exception {
        SpeichernStub speichern = new SpeichernStub(Optional.of(export(ExportStatus.OFFEN)));
        ExportzielStub ziel = new ExportzielStub(false);
        AtomicInteger mails = new AtomicInteger();

        handler(speichern, ziel(ziel).port, Stufe.P, mails).ausfuehren(auftrag(nutzlast(EXPORT_ID)));

        assertThat(speichern.fertigAufrufe).isEqualTo(1);
        assertThat(mails).hasValue(0);
    }

    @Test
    void andereStufenMeldenDenAbgeschlossenenExportGenauEinmal() throws Exception {
        for (Stufe stufe : List.of(Stufe.A, Stufe.B)) {
            SpeichernStub speichern = new SpeichernStub(Optional.of(export(ExportStatus.OFFEN)));
            AtomicInteger mails = new AtomicInteger();

            handler(speichern, ziel(new ExportzielStub(false)).port, stufe, mails)
                    .ausfuehren(auftrag(nutzlast(EXPORT_ID)));

            assertThat(speichern.fertigAufrufe).isEqualTo(1);
            assertThat(mails).as("Mail für Stufe %s", stufe).hasValue(1);
        }
    }

    @Test
    void schreibfehlerSchliesstExportzielOhneAbschlussDerDatenbankzeile() {
        SpeichernStub speichern = new SpeichernStub(Optional.of(export(ExportStatus.OFFEN)));
        ExportzielStub ziel = new ExportzielStub(true);

        assertThatThrownBy(() -> handler(speichern, ziel(ziel).port, Stufe.B, new AtomicInteger())
                .ausfuehren(auftrag(nutzlast(EXPORT_ID))))
                .isInstanceOf(IOException.class)
                .hasMessage("synthetischer Schreibfehler");

        assertThat(ziel.geschlossen).isTrue();
        assertThat(ziel.strom.geschlossen).isTrue();
        assertThat(ziel.abgeschlossen).isFalse();
        assertThat(speichern.fertigAufrufe).isZero();
    }

    @Test
    void ablageausfallNachTeiluebertragungLaesstExportOffen() {
        SpeichernStub speichern = new SpeichernStub(Optional.of(export(ExportStatus.OFFEN)));
        ExportzielStub ziel = new ExportzielStub(80);
        AtomicInteger mails = new AtomicInteger();

        assertThatThrownBy(() -> handler(speichern, ziel(ziel).port, Stufe.B, mails)
                .ausfuehren(auftrag(nutzlast(EXPORT_ID))))
                .isInstanceOf(IOException.class)
                .hasMessage("synthetischer Schreibfehler");

        assertThat(ziel.strom.bytes.size()).isEqualTo(80);
        assertThat(ziel.abgeschlossen).isFalse();
        assertThat(ziel.geschlossen).isTrue();
        assertThat(speichern.fertigAufrufe).isZero();
        assertThat(speichern.fertigeDateien).isEmpty();
        assertThat(mails).hasValue(0);
    }

    @Test
    void exportNachVoruebergehendemSpeicherfehlerErneutAusfuehrbar() throws Exception {
        SpeichernStub speichern = new SpeichernStub(Optional.of(export(ExportStatus.OFFEN)));
        ExportzielStub fehlgeschlagen = new ExportzielStub(true);
        ExportzielStub erfolgreich = new ExportzielStub(false);
        AblageAufruf ablage = zielFolge(fehlgeschlagen, erfolgreich);
        AtomicInteger mails = new AtomicInteger();
        ExportJahrHandler handler = handler(speichern, ablage.port, Stufe.B, mails);

        assertThatThrownBy(() -> handler.ausfuehren(auftrag(nutzlast(EXPORT_ID))))
                .isInstanceOf(IOException.class);
        assertThat(fehlgeschlagen.geschlossen).isTrue();
        assertThat(fehlgeschlagen.abgeschlossen).isFalse();
        assertThat(speichern.fertigAufrufe).isZero();
        assertThat(mails).hasValue(0);

        handler.ausfuehren(auftrag(nutzlast(EXPORT_ID)));

        assertThat(erfolgreich.abgeschlossen).isTrue();
        assertThat(erfolgreich.geschlossen).isTrue();
        assertThat(speichern.fertigAufrufe).isEqualTo(1);
        assertThat(ablage.lebenszyklusAufrufe).hasValue(2);
        assertThat(mails).hasValue(1);
    }

    @Test
    void datenbankfehlerNachDateiabschlussErneutAusfuehrbar() throws Exception {
        SpeichernStub speichern = new SpeichernStub(Optional.of(export(ExportStatus.OFFEN)));
        speichern.fertigEinmalFehler = true;
        ExportzielStub ersteDatei = new ExportzielStub(false, "v1");
        ExportzielStub zweiteDatei = new ExportzielStub(false, "v2");
        AblageAufruf ablage = zielFolge(ersteDatei, zweiteDatei);
        AtomicInteger mails = new AtomicInteger();
        ExportJahrHandler handler = handler(speichern, ablage.port, Stufe.B, mails);

        assertThatThrownBy(() -> handler.ausfuehren(auftrag(nutzlast(EXPORT_ID))))
                .isInstanceOf(PersistenceException.class)
                .hasMessage("synthetischer Datenbankfehler");
        assertThat(ersteDatei.abgeschlossen).isTrue();
        assertThat(ersteDatei.geschlossen).isTrue();
        assertThat(speichern.fertigeDateien).isEmpty();
        assertThat(mails).hasValue(0);

        handler.ausfuehren(auftrag(nutzlast(EXPORT_ID)));

        assertThat(speichern.fertigAufrufe).isEqualTo(2);
        assertThat(ersteDatei.datei.schluessel()).isEqualTo(zweiteDatei.datei.schluessel());
        assertThat(ersteDatei.datei.versionId()).isNotEqualTo(zweiteDatei.datei.versionId());
        assertThat(speichern.fertigeDateien).containsExactly(zweiteDatei.datei);
        assertThat(mails).hasValue(1);
    }

    @Test
    void letzterFehlversuchSpeichertFehlerIdUndLoggtNurDieMeldung() {
        SpeichernStub speichern = new SpeichernStub(Optional.empty());
        Auftrag auftrag = auftrag(nutzlast(EXPORT_ID));
        try (LogMitschnitt log = LogMitschnitt.starten()) {
            assertThatCode(() -> handler(speichern, ziel(new ExportzielStub(false)).port, Stufe.B,
                    new AtomicInteger()).nachLetztemFehlversuch(auftrag, new AuftragFehler("verwaist", FEHLER_ID, null)))
                    .doesNotThrowAnyException();

            assertThat(speichern.fehlerExportId).isEqualTo(EXPORT_ID);
            assertThat(speichern.fehlerId).isEqualTo(FEHLER_ID);
            assertThat(speichern.fehlerart).isEqualTo(ExportFehlerart.VERWAIST);
            List<String> meldungen = log.eintraege().stream()
                    .filter(e -> ExportJahrHandler.class.getName().equals(e.getLoggerName()))
                    .map(log::nachricht)
                    .toList();
            assertThat(meldungen).as("Logmeldungen von ExportJahrHandler")
                    .containsExactly("Export " + EXPORT_ID + " gescheitert (fehler-id=" + FEHLER_ID + ", art=VERWAIST)");
        }
    }

    @Test
    void ohneArtGiltDerFehlerAlsGescheitertUndEineUnbekannteArtAuchNicht() {
        SpeichernStub speichern = new SpeichernStub(Optional.empty());
        ExportJahrHandler handler = handler(speichern, ziel(new ExportzielStub(false)).port, Stufe.B,
                new AtomicInteger());

        handler.nachLetztemFehlversuch(auftrag(nutzlast(EXPORT_ID)), FEHLER_ID);
        assertThat(speichern.fehlerart).isEqualTo(ExportFehlerart.FEHLGESCHLAGEN);

        handler.nachLetztemFehlversuch(auftrag(nutzlast(EXPORT_ID)), new AuftragFehler("zeitgrenze", FEHLER_ID, null));
        assertThat(speichern.fehlerart).isEqualTo(ExportFehlerart.ZEITGRENZE);

        handler.nachLetztemFehlversuch(auftrag(nutzlast(EXPORT_ID)), new AuftragFehler("unbekannt", FEHLER_ID, null));
        assertThat(speichern.fehlerart).isEqualTo(ExportFehlerart.FEHLGESCHLAGEN);
    }

    @Test
    void ohneSchreibenDerFehlerzeileGibtEsKeinLog() {
        SpeichernStub speichern = new SpeichernStub(Optional.empty());
        speichern.fehlerErgebnis = false;
        try (LogMitschnitt log = LogMitschnitt.starten()) {
            handler(speichern, ziel(new ExportzielStub(false)).port, Stufe.B, new AtomicInteger())
                    .nachLetztemFehlversuch(auftrag(nutzlast(EXPORT_ID)), FEHLER_ID);

            assertThat(speichern.fehlerExportId).isEqualTo(EXPORT_ID);
            assertThat(log.eintraege())
                    .filteredOn(e -> ExportJahrHandler.class.getName().equals(e.getLoggerName())).isEmpty();
        }
    }

    @Test
    void belegOhneTagesmanifestBleibtFertigWirdProtokolliertUndJeStufeGemeldet() throws Exception {
        for (Stufe stufe : List.of(Stufe.A, Stufe.B, Stufe.P)) {
            ExportFixture fixture = exportFixture(false);
            SpeichernStub speichern = new SpeichernStub(Optional.of(export(ExportStatus.OFFEN)));
            ExportzielStub ziel = new ExportzielStub(false);
            AtomicInteger mails = new AtomicInteger();

            try (LogMitschnitt log = LogMitschnitt.starten()) {
                handler(speichern, fixture.belege(), zielMitDaten(ziel, fixture), stufe, mails)
                        .ausfuehren(auftrag(nutzlast(EXPORT_ID)));

                List<String> meldungen = log.eintraege().stream()
                        .filter(e -> ExportJahrHandler.class.getName().equals(e.getLoggerName()))
                        .map(log::nachricht)
                        .toList();
                assertThat(meldungen).filteredOn(m -> m.contains("ohne Tages-Manifest"))
                        .containsExactly("Export " + EXPORT_ID + ": 1 Dokumente ohne Tages-Manifest ihres "
                                + "Archivierungstags (Manifest folgt nach Tagesende)");
            }

            assertThat(ziel.abgeschlossen).as("ZIP bei Stufe %s", stufe).isTrue();
            assertThat(ziel.geschlossen).as("Ziel bei Stufe %s", stufe).isTrue();
            assertThat(speichern.fertigAufrufe).as("Abschluss bei Stufe %s", stufe).isEqualTo(1);
            assertThat(mails).as("Benachrichtigung bei Stufe %s", stufe)
                    .hasValue(stufe == Stufe.P ? 0 : 1);
        }
    }

    @Test
    void vorhandenesTagesmanifestWirdExportiertOhneMeldungZuFehlendenManifesten() throws Exception {
        ExportFixture fixture = exportFixture(true);
        SpeichernStub speichern = new SpeichernStub(Optional.of(export(ExportStatus.OFFEN)));
        ExportzielStub ziel = new ExportzielStub(false);
        AtomicInteger mails = new AtomicInteger();

        try (LogMitschnitt log = LogMitschnitt.starten()) {
            handler(speichern, fixture.belege(), zielMitDaten(ziel, fixture), Stufe.B, mails)
                    .ausfuehren(auftrag(nutzlast(EXPORT_ID)));

            List<String> meldungen = log.eintraege().stream()
                    .filter(e -> ExportJahrHandler.class.getName().equals(e.getLoggerName()))
                    .map(log::nachricht)
                    .toList();
            assertThat(meldungen).noneMatch(m -> m.contains("ohne Tages-Manifest"));
            assertThat(meldungen).anyMatch(m -> m.contains("manifestdateien=1"));
        }

        assertThat(ziel.abgeschlossen).isTrue();
        assertThat(ziel.geschlossen).isTrue();
        assertThat(speichern.fertigAufrufe).isEqualTo(1);
        assertThat(mails).hasValue(1);
    }

    @Test
    void filtertNurTreuhanderExporteImPrivatmandantenNachSichtregel() throws Exception {
        for (Rolle rolle : List.of(Rolle.INHABER, Rolle.TREUHAENDER)) {
            for (SteuerMandantenart art : List.of(SteuerMandantenart.FIRMA, SteuerMandantenart.PRIVAT)) {
                AtomicReference<Optional<Sichtregel>> sicht = new AtomicReference<>();
                ExportBelege belege = new ExportBelege() {
                    @Override
                    public List<Beleg> seite(int geschaeftsjahr, Optional<UUID> nach, int anzahl) {
                        return List.of();
                    }

                    @Override
                    public List<Beleg> seite(int geschaeftsjahr, Optional<UUID> nach, int anzahl,
                                             Optional<Sichtregel> filter) {
                        sicht.set(filter);
                        return List.of();
                    }

                    @Override
                    public List<Manifestdatei> manifeste(java.time.LocalDate von, java.time.LocalDate bis) {
                        return List.of();
                    }
                };
                Konfiguration steuerKonfiguration = new Konfiguration(1, null, List.of(), List.of(), List.of(),
                        Konfiguration.KiTexte.LEER, List.of(), new SteuerKonfiguration(art, false, List.of()));
                ExportJahrHandler handler = new ExportJahrHandler(new SpeichernStub(Optional.of(export(
                        ExportStatus.OFFEN, rolle))), belege, ziel(new ExportzielStub(false)).port,
                        mandant -> new MandantEinstellungen.Werte(Geschaeftsjahresende.STANDARD, Set.of()),
                        () -> steuerKonfiguration,
                        (mandant, id) -> { },
                        (mandant, export) -> new ExportVollstaendigkeit.Dateien(out -> out.write(1),
                                out -> out.write(2)),
                        Optional.of(Stufe.B.name()));

                handler.ausfuehren(auftrag(nutzlast(EXPORT_ID)));

                assertThat(sicht.get()).isEqualTo(rolle == Rolle.TREUHAENDER
                        && art == SteuerMandantenart.PRIVAT
                        ? Optional.of(Sichtregel.fuer(new Benutzer("SYNTHETISCHER_BENUTZER", rolle)))
                        : Optional.empty());
            }
        }
    }

    @Test
    void steuerjahrIstKalenderjahrAndereExporteFolgenGeschaeftsjahresende() {
        ExportJahrHandler handler = new ExportJahrHandler(new SpeichernStub(Optional.empty()), leereBelege(),
                ziel(new ExportzielStub(false)).port,
                mandant -> new MandantEinstellungen.Werte(new Geschaeftsjahresende("06-30"), Set.of()),
                () -> new Konfiguration(1, null, List.of()), (mandant, id) -> { },
                (mandant, export) -> new ExportVollstaendigkeit.Dateien(out -> out.write(1), out -> out.write(2)),
                Optional.of(Stufe.B.name()));

        var steuerjahr = handler.exportjahr(export(ExportStatus.OFFEN), MANDANT, true);
        assertThat(steuerjahr.ersterTag()).isEqualTo(LocalDate.of(2025, 1, 1));
        assertThat(steuerjahr.letzterTag()).isEqualTo(LocalDate.of(2025, 12, 31));
        var geschaeftsjahr = handler.exportjahr(export(ExportStatus.OFFEN), MANDANT, false);
        assertThat(geschaeftsjahr.ersterTag()).isEqualTo(LocalDate.of(2024, 7, 1));
        assertThat(geschaeftsjahr.letzterTag()).isEqualTo(LocalDate.of(2025, 6, 30));
    }

    private static ExportJahrHandler handler(SpeichernStub speichern, AblagePort ablage, Stufe stufe,
                                               AtomicInteger mails) {
        return handler(speichern, leereBelege(), ablage, stufe, mails);
    }

    private static ExportJahrHandler handler(SpeichernStub speichern, ExportBelege belege, AblagePort ablage,
                                               Stufe stufe, AtomicInteger mails) {
        String konfigurierteStufe = stufe == Stufe.P ? Stufe.B.name() : stufe.name();
        ExportJahrHandler handler = new ExportJahrHandler(speichern, belege, ablage,
                mandant -> new MandantEinstellungen.Werte(Geschaeftsjahresende.STANDARD, Set.of()),
                () -> new Konfiguration(1, null, List.of()),
                (mandant, id) -> mails.incrementAndGet(),
                (mandant, export) -> new ExportVollstaendigkeit.Dateien(out -> out.write(1), out -> out.write(2)),
                Optional.of(konfigurierteStufe));
        if (stufe == Stufe.P) {
            // Stufe P wird bis zur separaten Freigabe durch die Startkonfiguration abgewiesen.
            try {
                Field feld = ExportJahrHandler.class.getDeclaredField("stufe");
                feld.setAccessible(true);
                feld.set(handler, Stufe.P);
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(e);
            }
        }
        return handler;
    }

    private static ExportFixture exportFixture(boolean mitManifest) {
        byte[] belegInhalt = "synthetischer exportbeleg".getBytes(StandardCharsets.UTF_8);
        byte[] manifestInhalt = "synthetisches tagesmanifest".getBytes(StandardCharsets.UTF_8);
        LocalDate archiviertAm = LocalDate.of(2025, 3, 14);
        Instant archiviert = Instant.parse("2025-03-14T11:00:00Z");
        var dokument = new ExportBelege.Beleg(new UUID(0, 25), "QUITTUNG", archiviertAm,
                Instant.parse("2025-03-14T10:00:00Z"), archiviert, null, null, null, null, null,
                List.of(new ExportBelege.Datei("archiv/synthetisch/pdfa.pdf", "version-1",
                        Pruefsumme.von(belegInhalt), "pdf")));
        List<ExportBelege.Manifestdatei> manifeste = mitManifest
                ? List.of(new ExportBelege.Manifestdatei(archiviertAm, "json",
                "manifest/2025-03-14.json", "manifest-version-1", Pruefsumme.von(manifestInhalt)))
                : List.of();
        ExportBelege belege = new ExportBelege() {
            @Override
            public List<Beleg> seite(int geschaeftsjahr, Optional<UUID> nach, int anzahl) {
                return nach.isEmpty() ? List.of(dokument) : List.of();
            }

            @Override
            public List<Manifestdatei> manifeste(LocalDate von, LocalDate bis) {
                return manifeste;
            }
        };
        return new ExportFixture(belege, belegInhalt, manifestInhalt);
    }

    private static AblagePort zielMitDaten(ExportzielStub ziel, ExportFixture fixture) {
        return (AblagePort) Proxy.newProxyInstance(AblagePort.class.getClassLoader(),
                new Class<?>[]{AblagePort.class}, (proxy, methode, args) -> switch (methode.getName()) {
                    case "exportSchreiben" -> ziel;
                    case "exportLebenszyklusSichern" -> null;
                    case "kopieren" -> kopieren(fixture.belegInhalt(), args);
                    case "sicherungsManifestKopie" -> kopieren(fixture.manifestInhalt(), args);
                    case "toString" -> "AblageTest";
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default -> throw new AssertionError("Unerwarteter Ablage-Aufruf: " + methode.getName());
                });
    }

    private static Kopie kopieren(byte[] inhalt, Object[] args) throws IOException {
        ((OutputStream) args[3]).write(inhalt);
        return new Kopie(Pruefsumme.von(inhalt), inhalt.length);
    }

    private record ExportFixture(ExportBelege belege, byte[] belegInhalt, byte[] manifestInhalt) {
    }

    private static ExportBelege leereBelege() {
        return new ExportBelege() {
            @Override
            public List<Beleg> seite(int geschaeftsjahr, Optional<UUID> nach, int anzahl) {
                return List.of();
            }

            @Override
            public List<Manifestdatei> manifeste(java.time.LocalDate von, java.time.LocalDate bis) {
                return List.of();
            }
        };
    }

    private static AblageAufruf ziel(ExportzielStub ziel) {
        return zielFolge(ziel);
    }

    private static AblageAufruf zielFolge(ExportzielStub... ziele) {
        AtomicInteger lebenszyklusAufrufe = new AtomicInteger();
        AtomicInteger zielAufrufe = new AtomicInteger();
        AblagePort port = (AblagePort) Proxy.newProxyInstance(AblagePort.class.getClassLoader(),
                new Class<?>[]{AblagePort.class}, (proxy, methode, args) -> switch (methode.getName()) {
                    case "exportSchreiben" -> ziele[zielAufrufe.getAndIncrement()];
                    case "exportLebenszyklusSichern" -> {
                        lebenszyklusAufrufe.incrementAndGet();
                        yield null;
                    }
                    case "kopieren" -> throw new AssertionError("Leerer Export darf keine Datei kopieren");
                    case "toString" -> "AblageTest";
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default -> throw new AssertionError("Unerwarteter Ablage-Aufruf: " + methode.getName());
                });
        return new AblageAufruf(port, lebenszyklusAufrufe);
    }

    private static Auftrag auftrag(Nutzlast nutzlast) {
        return new Auftrag(17, MANDANT, ExportJahrHandler.TYP, nutzlast, 0);
    }

    private static Nutzlast nutzlast(UUID exportId) {
        return new Nutzlast(Map.of(ExportJahrHandler.EXPORT_ID, exportId));
    }

    private static Export export(ExportStatus status) {
        return export(status, Rolle.INHABER);
    }

    private static Export export(ExportStatus status, Rolle rolle) {
        return new Export(EXPORT_ID, 2025, status, Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), "SYNTHETISCHER_BENUTZER", rolle.name(),
                Instant.parse("2025-01-01T00:00:00Z"), Optional.empty(), Optional.empty(), Optional.empty());
    }

    private record AblageAufruf(AblagePort port, AtomicInteger lebenszyklusAufrufe) {
    }

    private static final class SpeichernStub extends ExportSpeichern {
        private final Optional<Export> export;
        private int fertigAufrufe;
        private final List<AbgelegteDatei> fertigeDateien = new ArrayList<>();
        private boolean fertigEinmalFehler;
        private boolean fertigErgebnis = true;
        private UUID fehlerExportId;
        private UUID fehlerId;
        private ExportFehlerart fehlerart;
        private boolean fehlerErgebnis = true;

        private SpeichernStub(Optional<Export> export) {
            super(null, null, null);
            this.export = export;
        }

        @Override
        public Optional<Export> laden(UUID id) {
            return export.filter(e -> e.id().equals(id));
        }

        @Override
        public boolean fertig(Auftrag auftrag, Export export, AbgelegteDatei zip, int anzahl) {
            fertigAufrufe++;
            if (fertigEinmalFehler) {
                fertigEinmalFehler = false;
                throw new PersistenceException("synthetischer Datenbankfehler");
            }
            fertigeDateien.add(zip);
            return fertigErgebnis;
        }

        @Override
        public boolean fehler(UUID id, UUID fehlerId, ExportFehlerart art) {
            fehlerart = art;
            fehlerExportId = id;
            this.fehlerId = fehlerId;
            return fehlerErgebnis;
        }
    }

    private static final class ExportzielStub implements Exportziel {
        private final TestStrom strom;
        private final String versionId;
        private AbgelegteDatei datei;
        private boolean abgeschlossen;
        private boolean geschlossen;

        private ExportzielStub(boolean schreibfehler) {
            this(schreibfehler ? 0 : -1, "v1");
        }

        private ExportzielStub(int schreibfehlerNach) {
            this(schreibfehlerNach, "v1");
        }

        private ExportzielStub(boolean schreibfehler, String versionId) {
            this(schreibfehler ? 0 : -1, versionId);
        }

        private ExportzielStub(int schreibfehlerNach, String versionId) {
            strom = new TestStrom(schreibfehlerNach);
            this.versionId = versionId;
        }

        @Override
        public OutputStream strom() {
            return strom;
        }

        @Override
        public AbgelegteDatei abschliessen() {
            abgeschlossen = true;
            datei = new AbgelegteDatei("exporte/" + EXPORT_ID + ".zip", versionId, "a".repeat(64), 100,
                    Optional.empty());
            return datei;
        }

        @Override
        public void close() {
            geschlossen = true;
            strom.close();
        }
    }

    private static final class TestStrom extends OutputStream {
        private final int schreibfehlerNach;
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        private boolean geschlossen;

        private TestStrom(int schreibfehlerNach) {
            this.schreibfehlerNach = schreibfehlerNach;
        }

        @Override
        public void write(int b) throws IOException {
            if (schreibfehlerNach >= 0 && bytes.size() >= schreibfehlerNach) {
                throw new IOException("synthetischer Schreibfehler");
            }
            bytes.write(b);
        }

        @Override
        public void write(byte[] b, int off, int len) throws IOException {
            int verbleibend = schreibfehlerNach < 0 ? len : schreibfehlerNach - bytes.size();
            if (verbleibend <= 0) {
                throw new IOException("synthetischer Schreibfehler");
            }
            int geschrieben = Math.min(len, verbleibend);
            bytes.write(b, off, geschrieben);
            if (geschrieben < len) {
                throw new IOException("synthetischer Schreibfehler");
            }
        }

        @Override
        public void close() {
            geschlossen = true;
        }
    }
}
