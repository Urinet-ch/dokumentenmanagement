package ch.urinet.archiv.steuer.application;

import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.steuer.domain.SteuerMappe;
import ch.urinet.archiv.steuer.domain.SteuerMappeGrenzen;
import ch.urinet.archiv.steuer.domain.SteuerMappeStatus;
import ch.urinet.archiv.verarbeitung.application.Auftrag;
import ch.urinet.archiv.verarbeitung.domain.Nutzlast;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SteuerMappeHandlerGrenzenTest {
    @Test
    void dokumentgrenzeBrichtDenAuftragKontrolliertAb() throws Exception {
        pruefen(belege(201, 1), Map.of(), SteuerMappeGrenzen.Grund.DOKUMENTE);
    }

    @Test
    void seitengrenzeBrichtDenAuftragKontrolliertAb() throws Exception {
        pruefen(belege(1, 2_001), Map.of(), SteuerMappeGrenzen.Grund.SEITEN);
    }

    @Test
    void grenzeJeEingabedateiBrichtDenAuftragKontrolliertAb() throws Exception {
        List<SteuerMappeInhalt.Beleg> belege = belege(1, 1);
        pruefen(belege, Map.of(belege.getFirst().schluessel(),
                        SteuerMappeGrenzen.STANDARD.maxEingabedatei() + 1),
                SteuerMappeGrenzen.Grund.EINGABEDATEI);
    }

    @Test
    void grenzeDerEingabenZusammenBrichtDenAuftragKontrolliertAb() throws Exception {
        List<SteuerMappeInhalt.Beleg> belege = belege(6, 1);
        Map<String, Long> groessen = new HashMap<>();
        for (int i = 0; i < belege.size(); i++) {
            groessen.put(belege.get(i).schluessel(), i < 5
                    ? SteuerMappeGrenzen.STANDARD.maxEingabedatei() : 1L);
        }
        pruefen(belege, groessen, SteuerMappeGrenzen.Grund.EINGABEN);
    }

    @Test
    void ausgabegrenzeBrichtDenAuftragKontrolliertAb(@TempDir Path temp) throws Exception {
        UUID id = UUID.randomUUID();
        Speicher speichern = new Speicher(mappe(id));
        SteuerMappePdf pdf = (jahr, inhalt, dateien, ziel, scratch, grenzen) -> {
            throw new SteuerMappeGrenzen.Ueberschritten(SteuerMappeGrenzen.Grund.AUSGABE,
                    SteuerMappeGrenzen.STANDARD.maxAusgabe());
        };
        AblagePort ablage = (AblagePort) java.lang.reflect.Proxy.newProxyInstance(
                AblagePort.class.getClassLoader(), new Class<?>[]{AblagePort.class},
                (proxy, methode, argumente) -> {
                    throw new AssertionError("Bei überschrittener Ausgabegrenze darf nichts abgelegt werden");
                });
        SteuerMappeHandler handler = new SteuerMappeHandler(speichern, jahr -> new SteuerMappeInhalt(List.of()), pdf,
                ablage, (mandant, jahr, mappeId) -> {
                    throw new AssertionError("Bei überschrittener Ausgabegrenze darf keine Meldung versandt werden");
                }, SteuerMappeGrenzen.STANDARD, temp, Optional.empty());
        Auftrag auftrag = new Auftrag(1, new MandantCode("urinet"), SteuerMappeHandler.TYP,
                new Nutzlast(Map.of(SteuerMappeHandler.MAPPE_ID, id)), 1);

        handler.ausfuehren(auftrag);

        assertThat(speichern.status).isEqualTo(SteuerMappeStatus.FEHLER);
        assertThat(speichern.fehler).isEqualTo(new SteuerMappeGrenzen.Ueberschritten(
                SteuerMappeGrenzen.Grund.AUSGABE, SteuerMappeGrenzen.STANDARD.maxAusgabe()).getMessage());
    }

    @Test
    void dokumentgrenzePrueftDarunterGenauUndDarueber() throws Exception {
        var grenzen = new SteuerMappeGrenzen(2, 10, 10, 10, 10);
        pruefenKleineGrenze(belege(1, 1), new long[]{1}, grenzen,
                SteuerMappeGrenzen.Grund.DOKUMENTE, true);
        pruefenKleineGrenze(belege(2, 1), new long[]{1, 1}, grenzen,
                SteuerMappeGrenzen.Grund.DOKUMENTE, true);
        pruefenKleineGrenze(belege(3, 1), new long[]{1, 1, 1}, grenzen,
                SteuerMappeGrenzen.Grund.DOKUMENTE, false);
    }

    @Test
    void seitengrenzePrueftDarunterGenauUndDarueber() throws Exception {
        var grenzen = new SteuerMappeGrenzen(10, 3, 10, 10, 10);
        pruefenKleineGrenze(belege(1, 2), new long[]{1}, grenzen,
                SteuerMappeGrenzen.Grund.SEITEN, true);
        pruefenKleineGrenze(belege(1, 3), new long[]{1}, grenzen,
                SteuerMappeGrenzen.Grund.SEITEN, true);
        pruefenKleineGrenze(belege(1, 4), new long[]{1}, grenzen,
                SteuerMappeGrenzen.Grund.SEITEN, false);
    }

    @Test
    void eingabedateigrenzePrueftDarunterGenauUndDarueber() throws Exception {
        var grenzen = new SteuerMappeGrenzen(10, 10, 3, 10, 10);
        pruefenKleineGrenze(belege(1, 1), new long[]{2}, grenzen,
                SteuerMappeGrenzen.Grund.EINGABEDATEI, true);
        pruefenKleineGrenze(belege(1, 1), new long[]{3}, grenzen,
                SteuerMappeGrenzen.Grund.EINGABEDATEI, true);
        pruefenKleineGrenze(belege(1, 1), new long[]{4}, grenzen,
                SteuerMappeGrenzen.Grund.EINGABEDATEI, false);
    }

    @Test
    void gesamtgrenzePrueftDarunterGenauUndDarueber() throws Exception {
        var grenzen = new SteuerMappeGrenzen(10, 10, 10, 4, 10);
        pruefenKleineGrenze(belege(2, 1), new long[]{1, 2}, grenzen,
                SteuerMappeGrenzen.Grund.EINGABEN, true);
        pruefenKleineGrenze(belege(2, 1), new long[]{1, 3}, grenzen,
                SteuerMappeGrenzen.Grund.EINGABEN, true);
        pruefenKleineGrenze(belege(2, 1), new long[]{2, 3}, grenzen,
                SteuerMappeGrenzen.Grund.EINGABEN, false);
    }

    private static void pruefen(List<SteuerMappeInhalt.Beleg> belege, Map<String, Long> groessen,
                                SteuerMappeGrenzen.Grund erwartet) throws Exception {
        UUID id = UUID.randomUUID();
        Speicher speichern = new Speicher(mappe(id));
        SteuerMappeQuelle quelle = jahr -> new SteuerMappeInhalt(belege);
        AblagePort ablage = (AblagePort) java.lang.reflect.Proxy.newProxyInstance(
                AblagePort.class.getClassLoader(), new Class<?>[]{AblagePort.class},
                (proxy, methode, argumente) -> {
                    if ("dateigroesse".equals(methode.getName())) {
                        return groessen.get((String) argumente[1]);
                    }
                    throw new UnsupportedOperationException("Unerwarteter Ablageaufruf: " + methode.getName());
                });
        SteuerMappePdf pdf = (jahr, inhalt, dateien, ziel, scratch, grenzen) -> {
            throw new AssertionError("PDF darf bei überschrittener Eingabegrenze nicht erstellt werden");
        };
        SteuerMappeHandler handler = new SteuerMappeHandler(speichern, quelle, pdf, ablage, (mandant, jahr, mappeId) ->
                { }, SteuerMappeGrenzen.STANDARD, java.nio.file.Path.of(System.getProperty("java.io.tmpdir")),
                Optional.empty());
        Auftrag auftrag = new Auftrag(1, new MandantCode("urinet"), SteuerMappeHandler.TYP,
                new Nutzlast(Map.of(SteuerMappeHandler.MAPPE_ID, id)), 1);

        handler.ausfuehren(auftrag);

        assertThat(speichern.status).isEqualTo(SteuerMappeStatus.FEHLER);
        assertThat(speichern.fehler).isEqualTo(new SteuerMappeGrenzen.Ueberschritten(erwartet,
                grenze(SteuerMappeGrenzen.STANDARD, erwartet)).getMessage());
    }

    private static void pruefenKleineGrenze(List<SteuerMappeInhalt.Beleg> belege, long[] groessen,
                                            SteuerMappeGrenzen grenzen, SteuerMappeGrenzen.Grund erwartet,
                                            boolean grenzwertZulaessig) throws Exception {
        UUID id = UUID.randomUUID();
        Speicher speichern = new Speicher(mappe(id));
        Map<String, byte[]> dateiInhalte = new HashMap<>();
        List<SteuerMappeInhalt.Beleg> belegeMitPruefsummen = new ArrayList<>();
        for (int i = 0; i < belege.size(); i++) {
            SteuerMappeInhalt.Beleg beleg = belege.get(i);
            byte[] inhalt = new byte[Math.toIntExact(groessen[i])];
            inhalt[0] = 1;
            dateiInhalte.put(beleg.schluessel(), inhalt);
            belegeMitPruefsummen.add(new SteuerMappeInhalt.Beleg(beleg.dokumentId(), beleg.datum(), beleg.partner(),
                    beleg.seiten(), beleg.schluessel(), beleg.versionId(), sha256(inhalt), beleg.markierungen()));
        }
        AblagePort ablage = (AblagePort) java.lang.reflect.Proxy.newProxyInstance(
                AblagePort.class.getClassLoader(), new Class<?>[]{AblagePort.class},
                (proxy, methode, argumente) -> {
                    String schluessel = (String) argumente[1];
                    byte[] dateiInhalt = dateiInhalte.get(schluessel);
                    if ("dateigroesse".equals(methode.getName())) {
                        return (long) dateiInhalt.length;
                    }
                    if ("kopieren".equals(methode.getName())) {
                        ((java.io.OutputStream) argumente[3]).write(dateiInhalt);
                        return new ch.urinet.archiv.ablage.domain.Kopie(sha256(dateiInhalt), dateiInhalt.length);
                    }
                    throw new UnsupportedOperationException("Unerwarteter Ablageaufruf: " + methode.getName());
                });
        AtomicBoolean pdfAufgerufen = new AtomicBoolean();
        SteuerMappePdf pdf = (jahr, inhalt, dateiPfade, ziel, scratch, konfigurierteGrenzen) -> {
            pdfAufgerufen.set(true);
            throw new java.io.IOException("Grenzwert erreicht");
        };
        SteuerMappeHandler handler = new SteuerMappeHandler(speichern,
                jahr -> new SteuerMappeInhalt(belegeMitPruefsummen), pdf, ablage, (mandant, jahr, mappeId) -> { },
                grenzen, java.nio.file.Path.of(System.getProperty("java.io.tmpdir")), Optional.empty());
        Auftrag auftrag = new Auftrag(1, new MandantCode("urinet"), SteuerMappeHandler.TYP,
                new Nutzlast(Map.of(SteuerMappeHandler.MAPPE_ID, id)), 1);

        if (grenzwertZulaessig) {
            assertThatThrownBy(() -> handler.ausfuehren(auftrag))
                    .isInstanceOf(java.io.IOException.class).hasMessage("Grenzwert erreicht");
            assertThat(pdfAufgerufen).isTrue();
            assertThat(speichern.status).isEqualTo(SteuerMappeStatus.OFFEN);
            assertThat(speichern.fehler).isNull();
        } else {
            handler.ausfuehren(auftrag);
            assertThat(pdfAufgerufen).isFalse();
            assertThat(speichern.status).isEqualTo(SteuerMappeStatus.FEHLER);
            assertThat(speichern.fehler).isEqualTo(new SteuerMappeGrenzen.Ueberschritten(
                    erwartet, grenze(grenzen, erwartet)).getMessage());
        }
    }

    private static long grenze(SteuerMappeGrenzen grenzen, SteuerMappeGrenzen.Grund grund) {
        return switch (grund) {
            case DOKUMENTE -> grenzen.maxDokumente();
            case SEITEN -> grenzen.maxSeiten();
            case EINGABEDATEI -> grenzen.maxEingabedatei();
            case EINGABEN -> grenzen.maxEingaben();
            case AUSGABE -> grenzen.maxAusgabe();
            case PDF_A_FEHLT -> throw new IllegalArgumentException("Keine Betriebsgrenze für fehlende PDF/A");
        };
    }

    private static List<SteuerMappeInhalt.Beleg> belege(int anzahl, int seiten) {
        List<SteuerMappeInhalt.Beleg> belege = new ArrayList<>();
        for (int i = 0; i < anzahl; i++) {
            UUID id = UUID.randomUUID();
            belege.add(new SteuerMappeInhalt.Beleg(id, LocalDate.of(2026, 1, 1), "Synthetischer Partner", seiten,
                    "archiv/2026/" + id + "/pdfa.pdf", "version", sha256(new byte[]{1}),
                    List.of(new SteuerMappeInhalt.Markierung(UUID.randomUUID(), "A", "Synthetische Kategorie",
                            java.math.BigDecimal.ONE, "CHF"))));
        }
        return belege;
    }

    private static String sha256(byte[] inhalt) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(inhalt));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static SteuerMappe mappe(UUID id) {
        return new SteuerMappe(id, 2026, SteuerMappeStatus.OFFEN, "inhaber-urinet", "INHABER", 0, 0, 0,
                Optional.of(Instant.now()), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty());
    }

    private static final class Speicher extends SteuerMappeSpeichern {
        private final SteuerMappe mappe;
        private SteuerMappeStatus status = SteuerMappeStatus.OFFEN;
        private String fehler;

        private Speicher(SteuerMappe mappe) {
            super(null, null, null);
            this.mappe = mappe;
        }

        @Override
        public Optional<SteuerMappe> laden(UUID id) {
            return Optional.of(mappe);
        }

        @Override
        public boolean fortschritt(Auftrag auftrag, UUID id, int fortschritt, int anzahl) {
            return true;
        }

        @Override
        public boolean abbrechen(Auftrag auftrag, UUID id, String meldung) {
            status = SteuerMappeStatus.FEHLER;
            fehler = meldung;
            return true;
        }
    }
}
