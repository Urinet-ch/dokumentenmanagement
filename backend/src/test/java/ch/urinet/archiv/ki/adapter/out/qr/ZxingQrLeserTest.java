package ch.urinet.archiv.ki.adapter.out.qr;

import ch.urinet.archiv.gemeinsam.LogMitschnitt;
import ch.urinet.archiv.ki.domain.QrDaten;
import ch.urinet.archiv.ki.domain.ArtEintrag;
import ch.urinet.archiv.ki.domain.ErfassungMandant;
import ch.urinet.archiv.ki.domain.Feld;
import ch.urinet.archiv.ki.domain.Rohvorschlag;
import ch.urinet.archiv.ki.domain.Vorschlag;
import ch.urinet.archiv.ki.domain.VorschlagNachbearbeitung;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Req 7.11: Swiss QR Code deterministisch aus den gerenderten Seiten lesen; nur synthetische Zahlteile. */
class ZxingQrLeserTest {

    private static final UUID DOKUMENT = UUID.randomUUID();
    private static final ZxingQrLeser LESER = new ZxingQrLeser(8_750_000);

    /** Swiss Payments Code 2.0 mit 31 Zeilen, Testwerte. */
    static String spc(String betrag, String referenztyp, String referenz) {
        return String.join("\n", "SPC", "0200", "1", "CH4431999123000889012", "S", "Lieferant GmbH", "Teststrasse",
                "1", "6000", "Luzern", "CH", "", "", "", "", "", "", "", betrag, "CHF", "S", "Testfirma AG",
                "Testweg", "2", "6460", "Altdorf", "CH", referenztyp, referenz, "Rechnung", "EPD");
    }

    static Path seite(Path ordner, String name, String payload) throws Exception {
        BufferedImage bild = new BufferedImage(2480, 3508, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = bild.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, bild.getWidth(), bild.getHeight());
        if (payload != null) {
            g.drawImage(qr(payload), 800, 2700, null);
        }
        g.dispose();
        Path datei = ordner.resolve(name);
        ImageIO.write(bild, "png", datei.toFile());
        return datei;
    }

    private static Path seiteMitCodes(Path ordner, String name, String... payloads) throws Exception {
        BufferedImage bild = new BufferedImage(2480, 3508, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = bild.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, bild.getWidth(), bild.getHeight());
        for (int i = 0; i < payloads.length; i++) {
            g.drawImage(qr(payloads[i]), 200 + i * 650, 2700, null);
        }
        g.dispose();
        Path datei = ordner.resolve(name);
        ImageIO.write(bild, "png", datei.toFile());
        return datei;
    }

    private static BufferedImage qr(String payload) throws Exception {
        BitMatrix m = new QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, 540, 540,
                Map.of(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M, EncodeHintType.CHARACTER_SET,
                        "UTF-8"));
        return MatrixToImageWriter.toBufferedImage(m);
    }

    private static Path seiteMitGedrehtemCode(Path ordner, String name, String payload) throws Exception {
        BufferedImage bild = new BufferedImage(2480, 3508, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = bild.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, bild.getWidth(), bild.getHeight());
        g.rotate(Math.PI / 2, 1070, 2970);
        g.drawImage(qr(payload), 800, 2700, null);
        g.dispose();
        Path datei = ordner.resolve(name);
        ImageIO.write(bild, "png", datei.toFile());
        return datei;
    }

    private static Path seiteMitSchwachemCode(Path ordner, String name, String payload) throws Exception {
        BufferedImage bild = new BufferedImage(2480, 3508, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = bild.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, bild.getWidth(), bild.getHeight());
        BufferedImage code = qr(payload);
        for (int y = 0; y < code.getHeight(); y++) {
            for (int x = 0; x < code.getWidth(); x++) {
                boolean dunkel = (code.getRGB(x, y) & 0xFF) < 128;
                code.setRGB(x, y, dunkel ? 0xFF777777 : 0xFFDDDDDD);
            }
        }
        g.drawImage(code, 800, 2700, null);
        g.dispose();
        Path datei = ordner.resolve(name);
        ImageIO.write(bild, "png", datei.toFile());
        return datei;
    }

    @Test
    void abgelaufeneFristVorErsterSeiteLiefertKeinenCode(@TempDir Path ordner) throws Exception {
        Instant ende = Instant.parse("2026-03-15T09:00:00Z");
        ZxingQrLeser leser = new ZxingQrLeser(8_750_000, Clock.fixed(ende, ZoneOffset.UTC));

        assertThat(leser.lesen(DOKUMENT, List.of(seite(ordner, "s.png", spc("1.00", "NON", ""))), ende)).isEmpty();
        assertThat(leser.lesenMitFrist(DOKUMENT, List.of(seite(ordner, "s.png", spc("1.00", "NON", ""))), ende))
                .satisfies(ergebnis -> {
                    assertThat(ergebnis.daten()).isEmpty();
                    assertThat(ergebnis.fristAbgelaufen()).isTrue();
                });
    }

    @Test
    void liestDenCodeAufDerZweitenSeite(@TempDir Path ordner) throws Exception {
        List<Path> seiten = List.of(seite(ordner, "s1.png", null),
                seite(ordner, "s2.png", spc("250.50", "QRR", "210000000003139471430009017")));

        Optional<QrDaten> qr = LESER.lesen(DOKUMENT, seiten, Instant.MAX);

        assertThat(qr).hasValueSatisfying(q -> {
            assertThat(q.iban()).isEqualTo("CH4431999123000889012");
            assertThat(q.betrag()).isEqualByComparingTo("250.50");
            assertThat(q.waehrung()).isEqualTo("CHF");
            assertThat(q.referenz()).isEqualTo("210000000003139471430009017");
            assertThat(q.zahlungsempfaenger()).isEqualTo("Lieferant GmbH");
        });
    }

    @Test
    void liestZweiCodesAufDerselbenSeite(@TempDir Path ordner) throws Exception {
        Path seite = seiteMitCodes(ordner, "s.png", spc("250.50", "QRR", "210000000003139471430009017"),
                spc("125.25", "NON", ""));

        assertThat(LESER.lesen(DOKUMENT, List.of(seite), Instant.MAX)).hasValueSatisfying(q -> {
            assertThat(q.anzahl()).isEqualTo(2);
            assertThat(q.betrag()).isEqualByComparingTo("250.50");
        });
    }

    @Test
    void liestGedrehtenCode(@TempDir Path ordner) throws Exception {
        Path seite = seiteMitGedrehtemCode(ordner, "gedreht.png", spc("250.50", "QRR",
                "210000000003139471430009017"));

        assertThat(LESER.lesen(DOKUMENT, List.of(seite), Instant.MAX)).hasValueSatisfying(q -> {
            assertThat(q.gueltig()).isTrue();
            assertThat(q.betrag()).isEqualByComparingTo("250.50");
        });
    }

    @Test
    void liestCodeMitSchwachemKontrast(@TempDir Path ordner) throws Exception {
        Path seite = seiteMitSchwachemCode(ordner, "schwach.png", spc("250.50", "QRR",
                "210000000003139471430009017"));

        assertThat(LESER.lesen(DOKUMENT, List.of(seite), Instant.MAX)).hasValueSatisfying(q -> {
            assertThat(q.gueltig()).isTrue();
            assertThat(q.betrag()).isEqualByComparingTo("250.50");
        });
    }

    /** Spec 14, Req 4.1: gleiche Inhalte zählen einmal, verschiedene in Seitenreihenfolge. */
    @Test
    void zaehltVerschiedeneCodesEinmalUndNimmtDenErstenGueltigen(@TempDir Path ordner) throws Exception {
        String ungueltig = spc("10.00", "QRR", "210000000003139471430009018");
        String erster = spc("250.50", "QRR", "210000000003139471430009017");
        List<Path> seiten = List.of(seite(ordner, "s1.png", ungueltig), seite(ordner, "s2.png", erster),
                seite(ordner, "s3.png", erster), seite(ordner, "s4.png", spc("7.00", "NON", "")));

        Optional<QrDaten> qr = LESER.lesen(DOKUMENT, seiten, Instant.MAX);

        assertThat(qr).hasValueSatisfying(q -> {
            assertThat(q.anzahl()).isEqualTo(3);
            assertThat(q.gueltig()).isTrue();
            assertThat(q.betrag()).isEqualByComparingTo("250.50");
        });
    }

    @Test
    void ohneGueltigenCodeIstDerErsteMassgebend(@TempDir Path ordner) throws Exception {
        List<Path> seiten = List.of(
                seite(ordner, "s1.png", spc("10.00", "QRR", "210000000003139471430009018")),
                seite(ordner, "s2.png", spc("20.00", "QRR", "210000000003139471430009018")));

        assertThat(LESER.lesen(DOKUMENT, seiten, Instant.MAX)).hasValueSatisfying(q -> {
            assertThat(q.anzahl()).isEqualTo(2);
            assertThat(q.gueltig()).isFalse();
            assertThat(q.betrag()).isEqualByComparingTo("10.00");
        });
    }

    @Test
    void zahlungspflichtigerStammtVomMassgebendenCode(@TempDir Path ordner) throws Exception {
        String erster = spc("10.00", "NON", "").replace("CH4431999123000889012", "CH9300762011623852957")
                .replace("Testfirma AG", "Kunde A");
        String zweiter = erster.replace("10.00", "20.00").replace("Kunde A", "Kunde B");
        Vorschlag v = nachbearbeiten(lesen(ordner, erster, zweiter));
        assertThat(v.partnerName()).isEqualTo("Kunde A");
        assertThat(v.herkunft()).containsEntry("partnerName", "QR");
        assertThat(v.qr().anzahl()).isEqualTo(2);
    }

    @Test
    void s1StammtVomMassgebendenCode(@TempDir Path ordner) throws Exception {
        String erster = spc("10.00", "QRR", "210000000003139471430009017") + "\n//S1/10/RECHNUNG-A";
        String zweiter = erster.replace("10.00", "20.00").replace("RECHNUNG-A", "RECHNUNG-B");
        Vorschlag v = nachbearbeiten(lesen(ordner, erster, zweiter));
        assertThat(v.belegnummer()).isEqualTo("RECHNUNG-A");
        assertThat(v.herkunft()).containsEntry("belegnummer", "QR_S1");
        assertThat(v.sicherheit().get(Feld.BETRAG)).isEqualByComparingTo("0");
    }

    @Test
    void dublettenwerteStammenVomMassgebendenCode(@TempDir Path ordner) throws Exception {
        String erster = spc("10.00", "QRR", "210000000003139471430009017");
        String zweiter = erster.replace("10.00", "20.00")
                .replace("CH4431999123000889012", "CH9300762011623852957")
                .replace("\nQRR\n210000000003139471430009017\n", "\nNON\n\n");
        Vorschlag v = nachbearbeiten(lesen(ordner, erster, zweiter));
        assertThat(v.qrCode().konto()).isEqualTo("CH4431999123000889012");
        assertThat(v.qrCode().referenz()).isEqualTo("210000000003139471430009017");
        assertThat(v.qrCode().betrag()).isEqualByComparingTo("10.00");
    }

    private QrDaten lesen(Path ordner, String erster, String zweiter) throws Exception {
        return LESER.lesen(DOKUMENT, List.of(seite(ordner, "eins.png", erster),
                seite(ordner, "zwei.png", zweiter)), Instant.MAX).orElseThrow();
    }

    private Vorschlag nachbearbeiten(QrDaten qr) {
        ErfassungMandant mandant = new ErfassungMandant("Testfirma AG", null, List.of("CH9300762011623852957"),
                Set.of("RECHNUNG"));
        ArtEintrag art = new ArtEintrag("RECHNUNG", "Rechnung", null, "INTERN", List.of("finanz"), true, true,
                List.of(), null, null, List.of(), null, 0,
                "{\"type\":\"object\",\"properties\":{},\"additionalProperties\":false}", Map.of(), List.of());
        Rohvorschlag roh = new Rohvorschlag("RECHNUNG", "Titel", "2026-01-01", "Modellpartner",
                null, null, null, null, "EINNAHME", null, "CHF", null, null, "INTERN", List.of(), Map.of());
        return VorschlagNachbearbeitung.bearbeite(roh, Optional.of(qr), "RECHNUNG-A", mandant, List.of(art),
                LocalDate.of(2026, 11, 12));
    }

    @Test
    void gleicherCodeAufZweiSeitenIstEinCode(@TempDir Path ordner) throws Exception {
        String code = spc("250.50", "QRR", "210000000003139471430009017");

        assertThat(LESER.lesen(DOKUMENT, List.of(seite(ordner, "s1.png", code), seite(ordner, "s2.png", code)), Instant.MAX))
                .hasValueSatisfying(q -> assertThat(q.anzahl()).isEqualTo(1));
    }

    @Test
    void ohneBetragUndReferenz(@TempDir Path ordner) throws Exception {
        Optional<QrDaten> qr = LESER.lesen(DOKUMENT, List.of(seite(ordner, "s.png", spc("", "NON", ""))), Instant.MAX);

        assertThat(qr).hasValueSatisfying(q -> {
            assertThat(q.betrag()).isNull();
            assertThat(q.referenz()).isNull();
        });
    }

    @Test
    void andereQrCodesZaehlenNicht(@TempDir Path ordner) throws Exception {
        assertThat(LESER.lesen(DOKUMENT, List.of(seite(ordner, "s.png", "https://example.org/beleg")), Instant.MAX)).isEmpty();
    }

    @Test
    void unlesbareSeiteVerhindertNichts(@TempDir Path ordner) throws Exception {
        Path kaputt = Files.writeString(ordner.resolve("kaputt.png"), "kein Bild");

        assertThat(LESER.lesen(DOKUMENT, List.of(kaputt, seite(ordner, "s.png", spc("1.00", "NON", ""))), Instant.MAX))
                .isPresent();
    }

    @Test
    void seiteUeberDerPixelgrenzeWirdAusgelassen(@TempDir Path ordner) throws Exception {
        Path seite = seite(ordner, "s.png", spc("1.00", "NON", ""));

        assertThat(new ZxingQrLeser(2480L * 3508 - 1).lesen(DOKUMENT, List.of(seite), Instant.MAX)).isEmpty();
        assertThat(new ZxingQrLeser(2480L * 3508).lesen(DOKUMENT, List.of(seite), Instant.MAX)).isPresent();
    }

    @Test
    void uebergrosseSeiteLoggtKeinenDateinamen(@TempDir Path ordner) throws Exception {
        String dateiname = "SYNTHETISCHER_DATEINAME_4711.png";
        Path seite = ordner.resolve(dateiname);
        ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_BYTE_GRAY), "png", seite.toFile());
        UUID dokument = UUID.randomUUID();

        try (LogMitschnitt log = LogMitschnitt.starten()) {
            new ZxingQrLeser(1).lesenMitFrist(dokument, List.of(seite), Instant.MAX);

            String qrLog = log.eintraege().stream()
                    .filter(eintrag -> ZxingQrLeser.class.getName().equals(eintrag.getLoggerName()))
                    .map(log::nachricht)
                    .reduce("", (links, rechts) -> links + "\n" + rechts);
            assertThat(qrLog)
                    .contains("gerenderte Seite 1 von 1", "Dokument " + dokument, "über 1 Pixeln")
                    .doesNotContain(dateiname);
        }
    }

    @Test
    void seitenangabeNenntStelleOhneDateinamen() {
        List<Path> seiten = List.of(Path.of("/arbeit/lauf-1/seite-01.ppm"), Path.of("/arbeit/lauf-1/seite-12.ppm"));

        assertThat(ZxingQrLeser.seitenangabe(seiten, 1)).contains("2 von 2").doesNotContain("seite-12.ppm", "/arbeit");
    }
}
