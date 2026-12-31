package ch.urinet.archiv.ki.domain;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Nachbearbeitung des KI-Vorschlags (design.md «KI»; Req 7.2, 7.5, 7.6, 7.11, 7.12) mit Auflage A1 aus Gate 0.
 * Nur synthetische Werte (Testmandant mit Test-UID und Test-IBAN).
 */
class VorschlagNachbearbeitungTest {

    static final String UID = "CHE-000.000.001";
    static final String IBAN = "CH93 0076 2011 6238 5295 7";
    static final String FREMDE_IBAN = "CH44 3199 9123 0008 8901 2";
    static final ErfassungMandant MANDANT = new ErfassungMandant("Testfirma AG", UID, List.of(IBAN),
            Set.of("AUSGANGSRECHNUNG", "OFFERTE", "LOHNABRECHNUNG"));
    static final List<ArtEintrag> ARTEN = List.of(
            art("AUSGANGSRECHNUNG", "Ausgangsrechnung", "INTERN", List.of("finanz"), true,
                    List.of("^(?<jahr>\\d{4})-(?<nr>\\d{3})$", "^R\\d{4}$"), "LIEFERANTENBELEG", null),
            art("OFFERTE", "Offerte", "NORMAL", List.of("finanz"), true,
                    List.of("^O-\\d{4}-\\d{3}$"), "LIEFERANTENBELEG", null),
            art("LIEFERANTENBELEG", "Lieferantenbeleg", "INTERN", List.of("finanz"), false,
                    List.of("^F\\d{4}$"), null, "QUITTUNG"),
            art("QUITTUNG", "Quittung / Spesen", "INTERN", List.of(), false, List.of(), null, null),
            art("LOHNABRECHNUNG", "Lohnabrechnung", "PERSONAL", List.of(), true, List.of(), null, null),
            art("VERTRAG", "Vertrag", "PERSONAL", List.of(), false, List.of(), null, null),
            art("PROJEKTDOKUMENT", "Projektdokument", "NORMAL", List.of(), false, List.of(), null, null));
    private static final String QR_REFERENZ_MUSTER = "^0{19}(?<jahr>20\\d{2})(?<nr>\\d{3})$";
    static final List<ArtEintrag> ARTEN_MIT_QR_REFERENZ = ARTEN.stream()
            .map(a -> a.code().equals("AUSGANGSRECHNUNG")
                    ? new ArtEintrag(a.code(), a.name(), a.beschreibung(), a.vertraulichkeit(), a.gruppen(),
                    a.selbstAusgestellt(), a.kiVorschlag(), a.belegnummerMuster(), a.fremdbelegArt(),
                    a.ohneZahlungsdatenArt(), a.kiFelder(), a.kiHinweise(), a.reihenfolge(), a.zusatzSchema(),
                    a.zusatzFeldTypen(), a.klassifikationen(), a.zusatzFeldBeschreibungen(), QR_REFERENZ_MUSTER)
                    : a)
            .toList();
    static final LocalDate EINGANG = LocalDate.of(2026, 11, 12);
    static final String EIGENER_KOPF = "Testfirma AG\nMWST " + UID + "\nRechnung";
    static final String FREMDER_KOPF = "Lieferant GmbH\nRechnung an Testfirma AG";

    private static ArtEintrag art(String code, String name, String vertraulichkeit, List<String> gruppen,
                                  boolean selbstAusgestellt, List<String> muster, String fremdbelegArt,
                                  String ohneZahlungsdatenArt) {
        return new ArtEintrag(code, name, null, vertraulichkeit, gruppen, selbstAusgestellt, true, muster,
                fremdbelegArt, ohneZahlungsdatenArt, List.of(), null, 0,
                "{\"type\":\"object\",\"properties\":{},\"additionalProperties\":false}", Map.of(), List.of());
    }

    static Rohvorschlag roh(String art, String belegnummer, BigDecimal sicherheitBelegnummer, String vertraulichkeit) {
        Map<Feld, BigDecimal> s = new EnumMap<>(Feld.class);
        s.put(Feld.ART, new BigDecimal("0.9"));
        s.put(Feld.BELEGNUMMER, sicherheitBelegnummer);
        s.put(Feld.BETRAG, new BigDecimal("0.9"));
        s.put(Feld.PARTNER, new BigDecimal("0.9"));
        return new Rohvorschlag(art, "Titel", "2026-11-01", "Kunde AG", null, null, null, belegnummer, "EINNAHME",
                new BigDecimal("100.00"), "CHF", "2026-12-01", null, vertraulichkeit, List.of("test"), s);
    }

    static Vorschlag bearbeite(Rohvorschlag v, Optional<QrDaten> qr, String text) {
        return VorschlagNachbearbeitung.bearbeite(v, qr, text, MANDANT, ARTEN, EINGANG);
    }

    @Test
    void a1EigenerBelegImMusterBleibtUnbegrenzt() {
        Vorschlag v = bearbeite(roh("PROJEKTDOKUMENT", "2026-003", new BigDecimal("0.95"), "NORMAL"), Optional.empty(),
                EIGENER_KOPF);

        assertThat(v.mandantIstAussteller()).isTrue();
        assertThat(v.art()).isEqualTo("AUSGANGSRECHNUNG");
        assertThat(v.sicherheit().get(Feld.ART)).isEqualByComparingTo("1");
        assertThat(v.sicherheit().get(Feld.BELEGNUMMER)).isEqualByComparingTo("0.95");
    }

    @Test
    void a1FremdbelegOhneMusterWirdBegrenzt() {
        Vorschlag v = bearbeite(roh("LIEFERANTENBELEG", "LF-4711", new BigDecimal("0.95"), "INTERN"),
                Optional.empty(), FREMDER_KOPF);

        assertThat(v.mandantIstAussteller()).isFalse();
        assertThat(v.belegnummer()).isEqualTo("LF-4711");
        assertThat(v.sicherheit().get(Feld.BELEGNUMMER)).isEqualByComparingTo(VorschlagNachbearbeitung.BELEGNUMMER_HOECHSTENS);
    }

    /** Req 7.12, Testfall Lieferantenrechnung {@code 2026-123}: Muster ändert die Art nicht, A1 begrenzt. */
    @Test
    void lieferantenrechnungImMusterDesMandantenBleibtLieferantenbeleg() {
        Vorschlag v = bearbeite(roh("LIEFERANTENBELEG", "2026-123", new BigDecimal("0.95"), "INTERN"),
                Optional.empty(), FREMDER_KOPF);

        assertThat(v.art()).isEqualTo("LIEFERANTENBELEG");
        assertThat(v.umstufung()).isNull();
        assertThat(v.sicherheit().get(Feld.ART)).isEqualByComparingTo("0.9");
        assertThat(v.sicherheit().get(Feld.BELEGNUMMER)).isEqualByComparingTo(VorschlagNachbearbeitung.BELEGNUMMER_HOECHSTENS);
    }

    @Test
    void a1SenktKeineNiedrigereSicherheit() {
        Vorschlag v = bearbeite(roh("LIEFERANTENBELEG", "LF-4711", new BigDecimal("0.4"), "INTERN"), Optional.empty(),
                FREMDER_KOPF);

        assertThat(v.sicherheit().get(Feld.BELEGNUMMER)).isEqualByComparingTo("0.4");
    }

    /** Req 7.12: Das Modell hält den Fremdbeleg im Muster für eine Ausgangsrechnung; der fremde QR stuft um. */
    @Test
    void eigeneArtMitFremdemQrWirdLieferantenbeleg() {
        QrDaten qr = new QrDaten(FREMDE_IBAN, new BigDecimal("250.5"), "CHF", "NON", null, "Lieferant GmbH");

        Vorschlag v = bearbeite(roh("AUSGANGSRECHNUNG", "2026-123", new BigDecimal("0.95"), "INTERN"), Optional.of(qr),
                FREMDER_KOPF + "\n" + UID);

        assertThat(v.mandantIstAussteller()).isFalse();
        assertThat(v.art()).isEqualTo("LIEFERANTENBELEG");
        assertThat(v.umstufung()).isEqualTo(VorschlagNachbearbeitung.GRUND_QR);
        assertThat(v.sicherheit().get(Feld.ART)).isEqualByComparingTo("0.5");
        assertThat(v.sicherheit().get(Feld.BELEGNUMMER)).isEqualByComparingTo(VorschlagNachbearbeitung.BELEGNUMMER_HOECHSTENS);
    }

    /** Req 7.11: Werte des Swiss QR Code vor den Werten der KI. */
    @Test
    void qrWerteHabenVorrang() {
        QrDaten qr = new QrDaten(FREMDE_IBAN, new BigDecimal("250.5"), "EUR", "QRR",
                "210000000003139471430009017", "Lieferant GmbH");

        Vorschlag v = bearbeite(roh("LIEFERANTENBELEG", null, BigDecimal.ZERO, "INTERN"), Optional.of(qr),
                FREMDER_KOPF);

        assertThat(v.betrag()).isEqualByComparingTo("250.50");
        assertThat(v.waehrung()).isEqualTo("EUR");
        assertThat(v.partnerName()).isEqualTo("Lieferant GmbH");
        assertThat(v.partnerIban()).isEqualTo(FREMDE_IBAN);
        assertThat(v.qrReferenz()).isEqualTo("210000000003139471430009017");
        assertThat(v.sicherheit()).containsEntry(Feld.BETRAG, BigDecimal.ONE).containsEntry(Feld.WAEHRUNG, BigDecimal.ONE)
                .containsEntry(Feld.PARTNER, BigDecimal.ONE).containsEntry(Feld.QR_REFERENZ, BigDecimal.ONE);
        assertThat(v.herkunft()).containsEntry("betrag", "QR").containsEntry("waehrung", "QR")
                .containsEntry("partnerName", "QR").containsEntry("partnerIban", "QR")
                .containsEntry("qrReferenz", "QR");
    }

    @Test
    @Tag("spec-14")
    @Tag("req-1.3")
    void ungueltigeReferenzBehaeltBetragUndSetztSicherheitenHerab() {
        String[] zeilen = QrDatenTest.payload("250.50").split("\n", -1);
        zeilen[27] = "QRR";
        zeilen[28] = "210000000003139471430009018";
        QrDaten qr = QrDaten.parse(String.join("\n", zeilen)).orElseThrow();
        Vorschlag v = bearbeite(mitBetrag("LIEFERANTENBELEG", null, new BigDecimal("99.00"), null, null),
                Optional.of(qr), FREMDER_KOPF);

        assertThat(qr.gueltig()).isFalse();
        assertThat(v.betrag()).isEqualByComparingTo("99.00");
        assertThat(v.sicherheit()).containsEntry(Feld.BETRAG, BigDecimal.ZERO)
                .containsEntry(Feld.QR_REFERENZ, BigDecimal.ZERO);
        assertThat(v.qrCode()).isNull();
        assertThat(v.herkunft()).doesNotContainKeys("betrag", "qrReferenz");
    }

    @Test
    @Tag("spec-14")
    @Tag("req-1.3")
    void ungueltigerBetragBehaeltModellwertUndKeineQrWerte() {
        QrDaten qr = QrDaten.parse(QrDatenTest.gueltigerPayload("1e3")).orElseThrow();
        Vorschlag v = bearbeite(mitBetrag("LIEFERANTENBELEG", null, new BigDecimal("99.00"), null, null),
                Optional.of(qr), FREMDER_KOPF);

        assertThat(qr.gueltig()).isFalse();
        assertThat(v.betrag()).isEqualByComparingTo("99.00");
        assertThat(v.sicherheit().get(Feld.BETRAG)).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(v.qrCode()).isNull();
        assertThat(v.herkunft()).doesNotContainKey("betrag");
    }

    @Test
    @Tag("spec-13")
    @Tag("req-5.2")
    @Tag("mf-45")
    void ungueltigerQrMitEigenerIbanBestimmtAusstellerUndArtNicht() {
        String gueltig = QrDatenTest.gueltigerPayload("250.50");
        QrDaten ungueltigerQr = QrDaten.parse(gueltig.replace("\nCHF\n", "\nUSD\n")).orElseThrow();
        QrDaten gueltigerQr = QrDaten.parse(gueltig).orElseThrow();
        Rohvorschlag roh = roh("PROJEKTDOKUMENT", "2026-003", new BigDecimal("0.9"), "NORMAL");

        assertThat(ungueltigerQr.gueltig()).isFalse();
        assertThat(ungueltigerQr.pruefergebnis().grund()).isEqualTo(QrErgebnis.Grund.QR_WAEHRUNG);
        Vorschlag ungueltig = bearbeite(roh, Optional.of(ungueltigerQr), "ohne Kennung");
        assertThat(ungueltig.mandantIstAussteller()).isFalse();
        assertThat(ungueltig.art()).isEqualTo("PROJEKTDOKUMENT");
        assertThat(ungueltig.betrag()).isEqualByComparingTo("100.00");
        assertThat(ungueltig.sicherheit().get(Feld.BETRAG)).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(ungueltig.partnerIban()).isNull();
        assertThat(ungueltig.qrCode()).isNull();

        assertThat(gueltigerQr.gueltig()).isTrue();
        Vorschlag gueltigerVorschlag = bearbeite(roh, Optional.of(gueltigerQr), "ohne Kennung");
        assertThat(gueltigerVorschlag.mandantIstAussteller()).isTrue();
        assertThat(gueltigerVorschlag.art()).isEqualTo("AUSGANGSRECHNUNG");
        assertThat(gueltigerVorschlag.betrag()).isEqualByComparingTo("250.50");
    }

    /** Ein QR mit der IBAN des Mandanten macht ihn zum Aussteller; der Partner bleibt der des Modells. */
    @Test
    void eigenerQrBehaeltPartner() {
        QrDaten qr = new QrDaten(IBAN.replace(" ", ""), new BigDecimal("80"), "CHF", "NON", null, "Testfirma AG");

        Vorschlag v = bearbeite(roh("AUSGANGSRECHNUNG", "2026-004", new BigDecimal("0.9"), "INTERN"), Optional.of(qr),
                "ohne Kennung");

        assertThat(v.mandantIstAussteller()).isTrue();
        assertThat(v.partnerName()).isEqualTo("Kunde AG");
        assertThat(v.betrag()).isEqualByComparingTo("80.00");
    }

    @Test
    void qrrBestaetigtVorgeschlageneRechnungsnummer() {
        Vorschlag v = VorschlagNachbearbeitung.bearbeite(
                roh("AUSGANGSRECHNUNG", "2026-003", new BigDecimal("0.8"), "INTERN"),
                Optional.of(qrMitReferenz(qrr("2026", "003", '0'), null)), EIGENER_KOPF,
                eigenerQrMandant(), ARTEN_MIT_QR_REFERENZ, EINGANG);

        assertThat(v.belegnummer()).isEqualTo("2026-003");
        assertThat(v.sicherheit().get(Feld.BELEGNUMMER)).isEqualByComparingTo("1");
    }

    @ParameterizedTest
    @CsvSource({
            "RE-2026/003, 1",
            "RE-2026/004, 0.7",
            "2026-003, 0.7"
    })
    void qrrVergleichtGruppenImFormatDerDokumentart(String nummer, String erwartet) {
        List<ArtEintrag> arten = ARTEN_MIT_QR_REFERENZ.stream().map(a -> a.code().equals("AUSGANGSRECHNUNG")
                ? new ArtEintrag(a.code(), a.name(), a.beschreibung(), a.vertraulichkeit(), a.gruppen(),
                a.selbstAusgestellt(), a.kiVorschlag(), List.of("^R\\d{4}$", "^RE-(?<jahr>\\d{4})/(?<nr>\\d{3})$"),
                a.fremdbelegArt(), a.ohneZahlungsdatenArt(), a.kiFelder(), a.kiHinweise(), a.reihenfolge(),
                a.zusatzSchema(), a.zusatzFeldTypen(), a.klassifikationen(), a.zusatzFeldBeschreibungen(),
                a.qrReferenzMuster()) : a).toList();
        Vorschlag v = VorschlagNachbearbeitung.bearbeite(
                roh("AUSGANGSRECHNUNG", nummer, new BigDecimal("0.8"), "INTERN"),
                Optional.of(qrMitReferenz(qrr("2026", "003", '0'), null)), EIGENER_KOPF,
                eigenerQrMandant(), arten, EINGANG);

        assertThat(v.belegnummer()).isEqualTo(nummer);
        assertThat(v.sicherheit().get(Feld.BELEGNUMMER)).isEqualByComparingTo(erwartet);
    }

    @Test
    void widerspruchZwischenQrrUndS1SenktSicherheitUndErsetztKeineNummer() {
        String s1 = "//S1/10/2026-004/11/261101";
        Vorschlag v = VorschlagNachbearbeitung.bearbeite(
                roh("AUSGANGSRECHNUNG", "2026-004", BigDecimal.ONE, "INTERN"),
                Optional.of(qrMitReferenz(qrr("2026", "003", '0'), s1)), EIGENER_KOPF + "\n2026-004",
                eigenerQrMandant(), ARTEN_MIT_QR_REFERENZ, EINGANG);

        assertThat(v.belegnummer()).isEqualTo("2026-004");
        assertThat(v.herkunft()).containsEntry("belegnummer", "QR_S1");
        assertThat(v.sicherheit().get(Feld.BELEGNUMMER)).isEqualByComparingTo("0.7");
    }

    @Test
    void unpassendeLaengeUndNichtNullPraefixErsetzenKeineVorgeschlageneNummer() {
        QrDaten falscheLaenge = qrMitReferenz("0".repeat(26), null);
        QrDaten nichtNullPraefix = qrMitReferenz(qrr("2026", "003", '1'), null);
        assertThat(falscheLaenge.gueltig()).isFalse();
        assertThat(falscheLaenge.referenz()).hasSize(26);
        assertThat(nichtNullPraefix.gueltig()).isTrue();

        Vorschlag laenge = VorschlagNachbearbeitung.bearbeite(
                roh("AUSGANGSRECHNUNG", "2026-004", new BigDecimal("0.8"), "INTERN"),
                Optional.of(falscheLaenge), EIGENER_KOPF, eigenerQrMandant(), ARTEN_MIT_QR_REFERENZ, EINGANG);
        Vorschlag praefix = VorschlagNachbearbeitung.bearbeite(
                roh("AUSGANGSRECHNUNG", "2026-004", new BigDecimal("0.8"), "INTERN"),
                Optional.of(nichtNullPraefix), EIGENER_KOPF, eigenerQrMandant(), ARTEN_MIT_QR_REFERENZ, EINGANG);

        assertThat(laenge.belegnummer()).isEqualTo("2026-004");
        assertThat(praefix.belegnummer()).isEqualTo("2026-004");
        assertThat(praefix.sicherheit().get(Feld.BELEGNUMMER)).isEqualByComparingTo("0.8");
    }

    @Test
    void falschePruefzifferUndFremdbelegBestaetigenDieRechnungsnummerNicht() {
        String gueltig = qrr("2026", "003", '0');
        char falschePruefziffer = gueltig.charAt(26) == '9' ? '0' : (char) (gueltig.charAt(26) + 1);
        QrDaten ungueltig = qrMitReferenz(gueltig.substring(0, 26) + falschePruefziffer, null);
        Vorschlag ungueltigerVorschlag = VorschlagNachbearbeitung.bearbeite(
                roh("AUSGANGSRECHNUNG", "2026-004", new BigDecimal("0.8"), "INTERN"),
                Optional.of(ungueltig), EIGENER_KOPF, eigenerQrMandant(), ARTEN_MIT_QR_REFERENZ, EINGANG);
        Vorschlag fremderVorschlag = VorschlagNachbearbeitung.bearbeite(
                roh("AUSGANGSRECHNUNG", "2026-004", new BigDecimal("0.8"), "INTERN"),
                Optional.of(qrMitReferenz(gueltig, null)), FREMDER_KOPF, MANDANT, ARTEN_MIT_QR_REFERENZ, EINGANG);

        assertThat(ungueltig.gueltig()).isFalse();
        assertThat(ungueltigerVorschlag.belegnummer()).isEqualTo("2026-004");
        assertThat(fremderVorschlag.mandantIstAussteller()).isFalse();
        assertThat(fremderVorschlag.belegnummer()).isEqualTo("2026-004");
        assertThat(fremderVorschlag.sicherheit().get(Feld.BELEGNUMMER))
                .isEqualByComparingTo(VorschlagNachbearbeitung.BELEGNUMMER_HOECHSTENS);
    }

    @Test
    void zeitgrenzeUndFehlendesMusterLassenNummerUnveraendert() {
        AtomicLong uhr = new AtomicLong();
        Merkmale.Frist frist = new Merkmale.Frist(Duration.ofNanos(1), () -> uhr.addAndGet(100));
        VorschlagNachbearbeitung.Ergebnis mitZeitgrenze = VorschlagNachbearbeitung.bearbeiteMitProtokoll(
                roh("AUSGANGSRECHNUNG", "2026-003", BigDecimal.ONE, "INTERN"),
                Optional.of(qrMitReferenz(qrr("2026", "003", '0'), null)), EIGENER_KOPF,
                eigenerQrMandant(), ARTEN_MIT_QR_REFERENZ, List.of(), EINGANG, frist);
        String s1 = "//S1/10/2026-004/11/261101";
        Vorschlag ohneMuster = VorschlagNachbearbeitung.bearbeite(
                roh("AUSGANGSRECHNUNG", "2026-004", BigDecimal.ONE, "INTERN"),
                Optional.of(qrMitReferenz(qrr("2026", "003", '0'), s1)), EIGENER_KOPF + "\n2026-004",
                eigenerQrMandant(), ARTEN, EINGANG);

        int qrMusterNr = ARTEN_MIT_QR_REFERENZ.stream().mapToInt(a -> a.belegnummerMuster().size()).sum() + 1;
        assertThat(mitZeitgrenze.abgebrochen()).contains(qrMusterNr);
        assertThat(mitZeitgrenze.vorschlag().belegnummer()).isEqualTo("2026-003");
        assertThat(ohneMuster.belegnummer()).isEqualTo("2026-004");
        assertThat(ohneMuster.sicherheit().get(Feld.BELEGNUMMER))
                .isEqualByComparingTo("1");
    }

    private static ErfassungMandant eigenerQrMandant() {
        return new ErfassungMandant("Testfirma AG", UID, List.of(FREMDE_IBAN), MANDANT.eigeneArten());
    }

    private static QrDaten qrMitReferenz(String referenz, String informationen) {
        String[] zeilen = QrDatenTest.gueltigerPayload("80.00").split("\n", -1);
        zeilen[3] = QR_IBAN_FREMD;
        zeilen[27] = "QRR";
        zeilen[28] = referenz;
        return QrDaten.parse(String.join("\n", zeilen) + (informationen == null ? "" : "\n" + informationen))
                .orElseThrow();
    }

    private static String qrr(String jahr, String nummer, char ersteStelle) {
        String praefix = ersteStelle + "0".repeat(18) + jahr + nummer;
        int[] tabelle = {0, 9, 4, 6, 8, 2, 7, 1, 3, 5};
        int uebertrag = 0;
        for (int i = 0; i < praefix.length(); i++) {
            uebertrag = tabelle[(uebertrag + praefix.charAt(i) - '0') % 10];
        }
        return praefix + (10 - uebertrag) % 10;
    }

    private static QrDaten qrMitZahlungspflichtigem(String name, boolean eigenerBeleg, boolean gueltig) {
        String[] zeilen = QrDatenTest.gueltigerPayload("80.00").split("\n", -1);
        zeilen[20] = "S";
        zeilen[21] = name;
        if (!eigenerBeleg) {
            zeilen[3] = "CH4431999123000889012";
            zeilen[27] = "QRR";
            zeilen[28] = "210000000003139471430009017";
        }
        if (!gueltig) {
            zeilen[1] = "0100";
        }
        return QrDaten.parse(String.join("\n", zeilen)).orElseThrow();
    }

    @Test
    void eigenerGueltigerQrUebernimmtZahlungspflichtigenMitPassenderSicherheit() {
        for (String name : List.of("Synthetischer Kunde", "X".repeat(69), "X".repeat(70))) {
            Vorschlag v = bearbeite(roh("AUSGANGSRECHNUNG", "2026-004", BigDecimal.ONE, "INTERN"),
                    Optional.of(qrMitZahlungspflichtigem(name, true, true)), "ohne Kennung");
            assertThat(v.partnerName()).isEqualTo(name);
            assertThat(v.sicherheit().get(Feld.PARTNER)).isEqualByComparingTo(name.length() == 70 ? "0.7" : "1");
            assertThat(v.herkunft()).containsEntry("partnerName", "QR");
        }
    }

    @Test
    void fremderOderUngueltigerQrUebernimmtDenZahlungspflichtigenNicht() {
        Vorschlag fremd = bearbeite(roh("LIEFERANTENBELEG", null, BigDecimal.ONE, "INTERN"),
                Optional.of(qrMitZahlungspflichtigem("Anderer Kunde", false, true)), EIGENER_KOPF);
        assertThat(fremd.partnerName()).isEqualTo("Lieferant GmbH");
        assertThat(fremd.herkunft()).containsEntry("partnerName", "QR");

        Vorschlag ungueltig = bearbeite(roh("AUSGANGSRECHNUNG", null, BigDecimal.ONE, "INTERN"),
                Optional.of(qrMitZahlungspflichtigem("Anderer Kunde", true, false)), EIGENER_KOPF);
        assertThat(ungueltig.partnerName()).isEqualTo("Kunde AG");
        assertThat(ungueltig.herkunft()).doesNotContainKey("partnerName");
    }

    @Test
    void fehlenderZahlungspflichtigerLaesstDenModellpartnerUnveraendert() {
        Vorschlag v = bearbeite(roh("AUSGANGSRECHNUNG", null, BigDecimal.ONE, "INTERN"),
                Optional.of(qrMitZahlungspflichtigem(" ", true, true)), EIGENER_KOPF);
        assertThat(v.partnerName()).isEqualTo("Kunde AG");
        assertThat(v.sicherheit().get(Feld.PARTNER)).isEqualByComparingTo("0.9");
        assertThat(v.herkunft()).doesNotContainKey("partnerName");
    }

    @Test
    void eigenerZahlungspflichtigerEntferntNurKennungenDesMandanten() {
        Rohvorschlag basis = roh("AUSGANGSRECHNUNG", null, BigDecimal.ONE, "INTERN");
        for (String uid : List.of("CHE000000001 MWST", "CHE-000.000.017")) {
            Rohvorschlag mitKennungen = new Rohvorschlag(basis.art(), basis.titel(), basis.datum(), basis.partnerName(),
                    uid, IBAN.replace(" ", ""), "kunde@example.org", basis.belegnummer(), basis.richtung(),
                    basis.betrag(), basis.waehrung(), basis.faelligkeit(), basis.qrReferenz(), basis.vertraulichkeit(),
                    basis.tags(), basis.sicherheit());
            Vorschlag v = bearbeite(mitKennungen,
                    Optional.of(qrMitZahlungspflichtigem("Synthetischer Kunde", true, true)), EIGENER_KOPF);
            assertThat(v.partnerName()).isEqualTo("Synthetischer Kunde");
            assertThat(v.partnerUid()).isEqualTo(uid.startsWith("CHE000") ? null : uid);
            assertThat(v.partnerIban()).isNull();
            assertThat(v.partnerEmail()).isEqualTo("kunde@example.org");
        }
        Rohvorschlag fremdeIban = new Rohvorschlag(basis.art(), basis.titel(), basis.datum(), basis.partnerName(),
                null, FREMDE_IBAN, null, basis.belegnummer(), basis.richtung(), basis.betrag(), basis.waehrung(),
                basis.faelligkeit(), basis.qrReferenz(), basis.vertraulichkeit(), basis.tags(), basis.sicherheit());
        assertThat(bearbeite(fremdeIban, Optional.of(qrMitZahlungspflichtigem("Synthetischer Kunde", true, true)),
                EIGENER_KOPF).partnerIban()).isEqualTo(FREMDE_IBAN);
    }

    @Test
    void eigenerKopfOhneQrBehaeltDenModellpartner() {
        Vorschlag v = bearbeite(roh("AUSGANGSRECHNUNG", null, BigDecimal.ONE, "INTERN"), Optional.empty(),
                EIGENER_KOPF);
        assertThat(v.mandantIstAussteller()).isTrue();
        assertThat(v.partnerName()).isEqualTo("Kunde AG");
        assertThat(v.herkunft()).doesNotContainKey("partnerName");
    }

    /** Req 7.2: Vertraulichkeit mit dem Standard der Art, nicht mit dem Wert des Modells. */
    @Test
    void vertraulichkeitAusDerArt() {
        Vorschlag v = bearbeite(roh("VERTRAG", null, BigDecimal.ZERO, "NORMAL"), Optional.empty(), FREMDER_KOPF);

        assertThat(v.vertraulichkeit()).isEqualTo("PERSONAL");
        assertThat(v.sicherheit().get(Feld.VERTRAULICHKEIT)).isEqualByComparingTo(v.sicherheit().get(Feld.ART));
    }

    @Test
    void artAusserhalbDerListeIstKeinVorschlag() {
        Vorschlag v = bearbeite(roh("BANK", null, BigDecimal.ZERO, "INTERN"), Optional.empty(), FREMDER_KOPF);

        assertThat(v.art()).isNull();
        assertThat(v.vertraulichkeit()).isNull();
        assertThat(v.sicherheit().get(Feld.ART)).isEqualByComparingTo("0");
    }

    @ParameterizedTest
    @ValueSource(strings = {"NORMAL", "INTERN", "PERSONAL"})
    void vertraulichkeitDesModellsAendertDenStandardDerArtNicht(String modellwert) {
        Vorschlag v = bearbeite(roh("VERTRAG", null, BigDecimal.ZERO, modellwert), Optional.empty(), FREMDER_KOPF);
        assertThat(v.vertraulichkeit()).isEqualTo("PERSONAL");
    }

    @Test
    void betragAusQrBleibtBeiAbweichendemModellbetragMassgebend() {
        QrDaten qr = new QrDaten(FREMDE_IBAN, new BigDecimal("250.50"), "CHF", "NON", null, "Lieferant");
        Vorschlag v = bearbeite(roh("LIEFERANTENBELEG", null, BigDecimal.ZERO, "NORMAL"),
                Optional.of(qr), FREMDER_KOPF);
        assertThat(v.betrag()).isEqualByComparingTo("250.50");
        assertThat(v.herkunft()).containsEntry("betrag", "QR");
        assertThat(v.vertraulichkeit()).isEqualTo("INTERN");
    }

    /** Req 7.6: Sicherheiten bleiben zwischen 0 und 1; ein Datum nach dem Eingang ist unsicher (R3). */
    @Test
    void sicherheitenZwischenNullUndEins() {
        Map<Feld, BigDecimal> s = new EnumMap<>(Feld.class);
        s.put(Feld.TITEL, new BigDecimal("1.4"));
        s.put(Feld.RICHTUNG, new BigDecimal("-0.2"));
        s.put(Feld.DATUM, new BigDecimal("0.9"));
        Rohvorschlag r = new Rohvorschlag("PROJEKTDOKUMENT", "Titel", "2026-11-30", null, null, null, null, null,
                null, null, null, null, null, null, null, s);

        Vorschlag v = bearbeite(r, Optional.empty(), FREMDER_KOPF);

        assertThat(v.sicherheit().get(Feld.TITEL)).isEqualByComparingTo("1");
        assertThat(v.sicherheit().get(Feld.RICHTUNG)).isEqualByComparingTo("0");
        assertThat(v.sicherheit().get(Feld.DATUM)).isEqualByComparingTo("0");
        assertThat(v.sicherheit().values()).allSatisfy(w -> assertThat(w).isBetween(BigDecimal.ZERO, BigDecimal.ONE));
    }

    static Rohvorschlag mitBetrag(String art, String belegnummer, BigDecimal betrag, String iban, String faelligkeit) {
        Map<Feld, BigDecimal> s = new EnumMap<>(Feld.class);
        s.put(Feld.ART, new BigDecimal("0.9"));
        s.put(Feld.BETRAG, new BigDecimal("0.8"));
        s.put(Feld.DATUM, new BigDecimal("0.9"));
        return new Rohvorschlag(art, "Titel", "2026-11-01", "Lieferant GmbH", null, iban, null, belegnummer, "AUSGABE",
                betrag, "CHF", faelligkeit, null, null, List.of(), s);
    }

    /** E1: Betrag 0 des Modells heisst «kein Betrag»; ein QR-Betrag 0.00 setzt ihn wieder. */
    @Test
    void e1BetragNullDesModellsWirdLeer() {
        for (String nullBetrag : List.of("0", "0.0", "0.00")) {
            Vorschlag v = bearbeite(mitBetrag("LIEFERANTENBELEG", null, new BigDecimal(nullBetrag), null, "2026-12-01"),
                    Optional.empty(), FREMDER_KOPF);
            assertThat(v.betrag()).isNull();
            assertThat(v.sicherheit().get(Feld.BETRAG)).isEqualByComparingTo("0.8");
        }
        QrDaten nullBetrag = new QrDaten(FREMDE_IBAN, new BigDecimal("0.00"), "CHF", "NON", null, "Lieferant GmbH");
        Vorschlag v = bearbeite(mitBetrag("LIEFERANTENBELEG", null, BigDecimal.ZERO, null, null), Optional.of(nullBetrag),
                FREMDER_KOPF);
        assertThat(v.betrag()).isEqualByComparingTo("0.00");
    }

    /** E3: Eine Belegnummer nur aus Nullen ist keine Belegnummer. */
    @Test
    void e3BelegnummerNurAusNullenWirdLeer() {
        for (String nullen : List.of("0", "000", " 0 ")) {
            assertThat(bearbeite(roh("PROJEKTDOKUMENT", nullen, new BigDecimal("0.9"), null), Optional.empty(),
                    FREMDER_KOPF).belegnummer()).isNull();
        }
        for (String nummer : List.of("0815", "10", "M-2026-0")) {
            assertThat(bearbeite(roh("PROJEKTDOKUMENT", nummer, new BigDecimal("0.9"), null), Optional.empty(),
                    FREMDER_KOPF).belegnummer()).isEqualTo(nummer);
        }
    }

    /** E2: Lieferantenbeleg ohne QR, ohne IBAN und ohne Fälligkeit wird Quittung. */
    @Test
    void e2LieferantenbelegOhneQrIbanFaelligkeitWirdQuittung() {
        Vorschlag v = bearbeite(mitBetrag("LIEFERANTENBELEG", null, BigDecimal.TEN, null, null), Optional.empty(), "Bon");

        assertThat(v.art()).isEqualTo("QUITTUNG");
        assertThat(v.umstufung()).isEqualTo(VorschlagNachbearbeitung.GRUND_E2);
        assertThat(v.sicherheit().get(Feld.ART)).isEqualByComparingTo("0.5");
        assertThat(bearbeite(mitBetrag("LIEFERANTENBELEG", null, BigDecimal.TEN, "null", "2026-13-40"),
                Optional.empty(), "Bon").art()).isEqualTo("QUITTUNG");
    }

    @Test
    void e2GreiftNichtJeBedingung() {
        QrDaten qr = new QrDaten(FREMDE_IBAN, null, "CHF", "NON", null, "Lieferant GmbH");
        for (Vorschlag v : List.of(
                bearbeite(mitBetrag("LIEFERANTENBELEG", null, BigDecimal.TEN, null, null), Optional.of(qr), "Bon"),
                bearbeite(mitBetrag("LIEFERANTENBELEG", null, BigDecimal.TEN, FREMDE_IBAN, null), Optional.empty(), "Bon"),
                bearbeite(mitBetrag("LIEFERANTENBELEG", null, BigDecimal.TEN, null, "2026-12-31"), Optional.empty(),
                        "Bon"))) {
            assertThat(v.art()).isEqualTo("LIEFERANTENBELEG");
            assertThat(v.umstufung()).isNull();
        }
    }

    /** E2 greift nicht, wenn das Belegnummer-Muster des ausstellenden Mandanten die Art gesetzt hat. */
    @Test
    void e2GreiftNichtWennMusterDieArtGesetztHat() {
        Vorschlag v = bearbeite(mitBetrag("LIEFERANTENBELEG", "F2026", BigDecimal.TEN, null, null), Optional.empty(),
                "IBAN " + IBAN);

        assertThat(v.mandantIstAussteller()).isTrue();
        assertThat(v.art()).isEqualTo("LIEFERANTENBELEG");
        assertThat(v.sicherheit().get(Feld.ART)).isEqualByComparingTo("1");
        assertThat(v.umstufung()).isNull();
    }

    /** Belegnummer-Muster (Req 7.5): Offerte und Altbestand nur beim eigenen Beleg. */
    @Test
    void musterSetzenDieArtNurBeimEigenenBeleg() {
        assertThat(bearbeite(roh("PROJEKTDOKUMENT", "O-2026-005", new BigDecimal("0.9"), null), Optional.empty(),
                EIGENER_KOPF).art()).isEqualTo("OFFERTE");
        assertThat(bearbeite(roh("PROJEKTDOKUMENT", "R0001", new BigDecimal("0.9"), null), Optional.empty(),
                EIGENER_KOPF).art()).isEqualTo("AUSGANGSRECHNUNG");
        assertThat(bearbeite(roh("PROJEKTDOKUMENT", "O-2026-005", new BigDecimal("0.9"), null), Optional.empty(),
                FREMDER_KOPF).art()).isEqualTo("PROJEKTDOKUMENT");
    }

    @Test
    void musterSetzenDieArtNurBeiVollstaendigerNummer() {
        for (String nummer : List.of("x2026-003", "2026-003x", "2026-003/1")) {
            Vorschlag v = bearbeite(roh("PROJEKTDOKUMENT", nummer, new BigDecimal("0.9"), null), Optional.empty(),
                    EIGENER_KOPF);

            assertThat(v.art()).as(nummer).isEqualTo("PROJEKTDOKUMENT");
        }
    }

    @Test
    @org.junit.jupiter.api.Timeout(5)
    void zeitintensivesKonfigurationsmusterTrifftNichtUndWirdProtokolliert() {
        List<ArtEintrag> arten = List.of(
                art("PROJEKTDOKUMENT", "Projektdokument", "NORMAL", List.of(), false, List.of(), null, null),
                art("EIGENE_TESTART", "Eigene Testart", "NORMAL", List.of(), true, List.of("(a+)+$"), null, null));
        ErfassungMandant mandant = new ErfassungMandant("Testfirma AG", UID, List.of(IBAN),
                Set.of("EIGENE_TESTART"));
        java.util.concurrent.atomic.AtomicInteger uhr = new java.util.concurrent.atomic.AtomicInteger();
        Merkmale.Frist frist = new Merkmale.Frist(java.time.Duration.ofMillis(1),
                () -> uhr.getAndIncrement() < 2 ? 0 : 2_000_000);
        String nummer = "a".repeat(50_000) + "!";
        Rohvorschlag roh = roh("PROJEKTDOKUMENT", nummer, new BigDecimal("0.95"), "NORMAL");

        VorschlagNachbearbeitung.Ergebnis ergebnis = VorschlagNachbearbeitung.bearbeiteMitProtokoll(roh,
                Optional.empty(), EIGENER_KOPF, mandant, arten, List.of(), EINGANG, frist);

        assertThat(ergebnis.vorschlag().art()).isEqualTo("PROJEKTDOKUMENT");
        assertThat(ergebnis.abgebrochen()).isNotEmpty();
        assertThat(uhr.get()).isGreaterThanOrEqualTo(3);
    }

    @Test
    @org.junit.jupiter.api.Timeout(10)
    void abgebrochenesMusterBeendetDieWeiterenMusterNicht() {
        List<ArtEintrag> arten = List.of(
                art("EIGENE_TESTART", "Eigene Testart", "NORMAL", List.of(), true, List.of("^(.*a){20}$"), null, null),
                art("ZWEITE_TESTART", "Zweite Testart", "NORMAL", List.of(), true, List.of("^a+!$"), null, null));
        ErfassungMandant mandant = new ErfassungMandant("Testfirma AG", UID, List.of(IBAN),
                Set.of("EIGENE_TESTART", "ZWEITE_TESTART"));
        Merkmale.Frist frist = Merkmale.Frist.cpu(java.time.Duration.ofMillis(100));
        Rohvorschlag roh = roh("EIGENE_TESTART", "a".repeat(28) + "!", new BigDecimal("0.95"), "NORMAL");

        VorschlagNachbearbeitung.Ergebnis ergebnis = VorschlagNachbearbeitung.bearbeiteMitProtokoll(roh,
                Optional.empty(), EIGENER_KOPF, mandant, arten, List.of(), EINGANG, frist);

        assertThat(ergebnis.abgebrochen()).containsExactly(1);
        assertThat(ergebnis.vorschlag().art()).isEqualTo("ZWEITE_TESTART");
    }

    @Test
    void lohnabrechnungWirdBeiFremdemQrNichtUmgestuft() {
        QrDaten qr = new QrDaten(FREMDE_IBAN, new BigDecimal("250.5"), "CHF", "NON", null, "Lieferant GmbH");

        Vorschlag v = bearbeite(roh("LOHNABRECHNUNG", null, new BigDecimal("0.9"), "PERSONAL"), Optional.of(qr),
                FREMDER_KOPF + "\n" + UID);

        assertThat(v.art()).isEqualTo("LOHNABRECHNUNG");
        assertThat(v.umstufung()).isNull();
        assertThat(v.vertraulichkeit()).isEqualTo("PERSONAL");
    }

    /** Eine Regel setzt keine Art, die beim Mandanten nicht aktiv ist; die Art des Modells bleibt. */
    @Test
    void zielArtNurWennBeimMandantenAktiv() {
        List<ArtEintrag> ohneZiele = ARTEN.stream()
                .filter(a -> !Set.of("QUITTUNG", "OFFERTE").contains(a.code())).toList();

        Vorschlag e2 = VorschlagNachbearbeitung.bearbeite(mitBetrag("LIEFERANTENBELEG", null, BigDecimal.TEN, null,
                null), Optional.empty(), "Bon", MANDANT, ohneZiele, EINGANG);
        Vorschlag muster = VorschlagNachbearbeitung.bearbeite(roh("PROJEKTDOKUMENT", "O-2026-005",
                new BigDecimal("0.9"), null), Optional.empty(), EIGENER_KOPF, MANDANT, ohneZiele, EINGANG);

        assertThat(e2.art()).isEqualTo("LIEFERANTENBELEG");
        assertThat(e2.umstufung()).isNull();
        assertThat(muster.art()).isEqualTo("PROJEKTDOKUMENT");
    }

    /** R3: ein Datum nach dem Eingang ist unsicher, der gleiche Tag nicht. */
    @Test
    void r3GleicherTagBleibtSicher() {
        Rohvorschlag r = mitBetrag("LIEFERANTENBELEG", null, BigDecimal.TEN, null, "2026-12-01");
        Rohvorschlag gleicherTag = new Rohvorschlag(r.art(), r.titel(), EINGANG.toString(), r.partnerName(),
                r.partnerUid(), r.partnerIban(), r.partnerEmail(), r.belegnummer(), r.richtung(), r.betrag(),
                r.waehrung(), r.faelligkeit(), r.qrReferenz(), r.vertraulichkeit(), r.tags(), r.sicherheit());

        assertThat(bearbeite(gleicherTag, Optional.empty(), FREMDER_KOPF).sicherheit().get(Feld.DATUM))
                .isEqualByComparingTo("0.9");
    }

    /** Betrag des Modells ausserhalb von NUMERIC(12,2) oder mit riesigem Exponenten: leer und unsicher, ohne Ausnahme. */
    @Test
    void betragDesModellsAusserhalbDesBereichsWirdLeer() {
        for (String ungueltig : List.of("1E300000000", "-1E300000000", "10000000000", "1E+10")) {
            Vorschlag v = bearbeite(mitBetrag("LIEFERANTENBELEG", null, new BigDecimal(ungueltig), null, "2026-12-01"),
                    Optional.empty(), FREMDER_KOPF);
            assertThat(v.betrag()).as(ungueltig).isNull();
            assertThat(v.sicherheit().get(Feld.BETRAG)).as(ungueltig).isEqualByComparingTo("0");
        }
        Vorschlag winzig = bearbeite(mitBetrag("LIEFERANTENBELEG", null, new BigDecimal("1E-300000000"), null,
                "2026-12-01"), Optional.empty(), FREMDER_KOPF);
        assertThat(winzig.betrag()).isNull();
        Vorschlag gutschrift = bearbeite(mitBetrag("LIEFERANTENBELEG", null, new BigDecimal("-9999999999.994"), null,
                "2026-12-01"), Optional.empty(), FREMDER_KOPF);
        assertThat(gutschrift.betrag()).isEqualByComparingTo("-9999999999.99");
        assertThat(gutschrift.sicherheit().get(Feld.BETRAG)).isEqualByComparingTo("0.8");
    }

    /** Sicherheiten mit riesigem Exponenten werden ohne Ausnahme auf 0 bis 1 gebracht. */
    @Test
    void sicherheitMitRiesigemExponenten() {
        Map<Feld, BigDecimal> s = new EnumMap<>(Feld.class);
        s.put(Feld.TITEL, new BigDecimal("1E-300000000"));
        s.put(Feld.RICHTUNG, new BigDecimal("1E300000000"));
        s.put(Feld.DATUM, new BigDecimal("0.899999"));
        Rohvorschlag r = new Rohvorschlag("PROJEKTDOKUMENT", "Titel", "2026-11-01", null, null, null, null, null,
                null, null, null, null, null, null, null, s);

        Vorschlag v = bearbeite(r, Optional.empty(), FREMDER_KOPF);

        assertThat(v.sicherheit().get(Feld.TITEL)).isEqualByComparingTo("0");
        assertThat(v.sicherheit().get(Feld.RICHTUNG)).isEqualByComparingTo("1");
        assertThat(v.sicherheit().get(Feld.DATUM)).isEqualByComparingTo("0.8999");
    }

    /** E-QR1 = A: Ein Betrag ausserhalb des Formats macht den ganzen Code unsicher; der Wert der KI geht vor. */
    @Test
    void ungueltigerQrBetragLaesstDenWertDerKiStehenUndIstUnsicher() {
        QrDaten qr = QrDaten.parse(QrDatenTest.gueltigerPayload("1E300000000")).orElseThrow();

        Vorschlag v = bearbeite(mitBetrag("LIEFERANTENBELEG", null, new BigDecimal("12.50"), null, null),
                Optional.of(qr), FREMDER_KOPF);

        assertThat(v.betrag()).isEqualByComparingTo("12.50");
        assertThat(v.sicherheit().get(Feld.BETRAG)).isEqualByComparingTo("0");
        assertThat(v.partnerIban()).isNull();
        assertThat(v.sicherheit().get(Feld.PARTNER)).isEqualByComparingTo("0");
        assertThat(v.qr().grund()).isEqualTo(QrErgebnis.Grund.QR_BETRAG);
    }

    private static final String QR_IBAN_FREMD = "CH4431999123000889012";

    /** Req 1.3: Ungültige Prüfziffer der Referenz; Werte der KI bleiben, fehlende füllt der Code mit Sicherheit 0. */
    @Test
    void ungueltigeReferenzPruefzifferMachtDenGanzenCodeUnsicher() {
        String[] zeilen = QrDatenTest.payload("250.50").split("\n", -1);
        zeilen[27] = "QRR";
        zeilen[28] = "210000000003139471430009018";
        QrDaten qr = QrDaten.parse(String.join("\n", zeilen)).orElseThrow();
        assertThat(qr.pruefergebnis().grund()).isEqualTo(QrErgebnis.Grund.QR_REFERENZ);

        Vorschlag v = bearbeite(mitBetrag("LIEFERANTENBELEG", null, new BigDecimal("99.00"), null, null),
                Optional.of(qr), FREMDER_KOPF);

        assertThat(v.betrag()).isEqualByComparingTo("99.00");
        assertThat(v.qrReferenz()).isEqualTo("210000000003139471430009018");
        assertThat(v.waehrung()).isEqualTo("CHF");
        assertThat(v.partnerIban()).isNull();
        assertThat(v.sicherheit()).containsEntry(Feld.BETRAG, BigDecimal.ZERO)
                .containsEntry(Feld.QR_REFERENZ, BigDecimal.ZERO).containsEntry(Feld.WAEHRUNG, BigDecimal.ZERO)
                .containsEntry(Feld.PARTNER, BigDecimal.ZERO);
        assertThat(v.qr()).isEqualTo(new QrHinweis(false, QrErgebnis.Grund.QR_REFERENZ, 1));
    }

    @Test
    @Tag("spec-14")
    @Tag("req-1.3")
    void ungueltigerCodeFuelltLeereKiFelderNurMitSicherheitNull() {
        String[] zeilen = QrDatenTest.payload("250.50").split("\n", -1);
        zeilen[27] = "QRR";
        zeilen[28] = "210000000003139471430009018";
        QrDaten qr = QrDaten.parse(String.join("\n", zeilen)).orElseThrow();
        Map<Feld, BigDecimal> sicherheit = new EnumMap<>(Feld.class);
        for (Feld feld : List.of(Feld.BETRAG, Feld.WAEHRUNG, Feld.QR_REFERENZ, Feld.PARTNER)) {
            sicherheit.put(feld, new BigDecimal("0.9"));
        }
        Rohvorschlag leererKiVorschlag = new Rohvorschlag("LIEFERANTENBELEG", "Titel", "2026-11-01", null,
                null, null, null, null, "AUSGABE", null, null, null, null, "INTERN", List.of(), sicherheit);

        Vorschlag v = bearbeite(leererKiVorschlag, Optional.of(qr), FREMDER_KOPF);

        assertThat(qr.gueltig()).isFalse();
        assertThat(v.betrag()).isEqualByComparingTo("250.50");
        assertThat(v.waehrung()).isEqualTo("CHF");
        assertThat(v.qrReferenz()).isEqualTo("210000000003139471430009018");
        assertThat(v.partnerName()).isEqualTo("Lieferant GmbH");
        assertThat(v.partnerIban()).isNull();
        assertThat(v.sicherheit()).containsEntry(Feld.BETRAG, BigDecimal.ZERO)
                .containsEntry(Feld.WAEHRUNG, BigDecimal.ZERO)
                .containsEntry(Feld.QR_REFERENZ, BigDecimal.ZERO)
                .containsEntry(Feld.PARTNER, BigDecimal.ZERO);
        assertThat(v.qr()).isEqualTo(new QrHinweis(false, QrErgebnis.Grund.QR_REFERENZ, 1));
        assertThat(v.qrCode()).isNull();
    }

    @Test
    void laengenueberschreitungBehaeltModellwerteUndMarkiertSieAlsUnsicher() {
        Map<Feld, BigDecimal> sicherheit = new EnumMap<>(Feld.class);
        for (Feld feld : List.of(Feld.BETRAG, Feld.WAEHRUNG, Feld.QR_REFERENZ, Feld.PARTNER, Feld.TITEL)) {
            sicherheit.put(feld, new BigDecimal("0.9"));
        }
        Rohvorschlag roh = new Rohvorschlag("LIEFERANTENBELEG", "Titel", "2026-11-01", "Kunde AG", null, null,
                null, null, "AUSGABE", new BigDecimal("99.00"), "CHF", null, "Referenz", null, List.of(),
                sicherheit);
        String payload = QrDatenTest.gueltigerPayload("250.50");

        for (String zuLang : List.of(payload.replace("Lieferant GmbH", "x".repeat(71)),
                payload + "\n" + "x".repeat(998))) {
            QrDaten qr = QrDaten.parse(zuLang).orElseThrow();
            assertThat(qr.pruefergebnis().grund()).isEqualTo(QrErgebnis.Grund.QR_LAENGE);

            Vorschlag v = bearbeite(roh, Optional.of(qr), FREMDER_KOPF);

            assertThat(v.betrag()).isEqualByComparingTo("99.00");
            assertThat(v.waehrung()).isEqualTo("CHF");
            assertThat(v.qrReferenz()).isEqualTo("Referenz");
            assertThat(v.partnerName()).isEqualTo("Kunde AG");
            assertThat(v.sicherheit()).containsEntry(Feld.BETRAG, BigDecimal.ZERO)
                    .containsEntry(Feld.WAEHRUNG, BigDecimal.ZERO).containsEntry(Feld.QR_REFERENZ, BigDecimal.ZERO)
                    .containsEntry(Feld.PARTNER, BigDecimal.ZERO).containsEntry(Feld.TITEL, new BigDecimal("0.9"));
            assertThat(v.qr()).isEqualTo(new QrHinweis(false, QrErgebnis.Grund.QR_LAENGE, 1));
        }
    }

    /** Req 1.3: IBAN mit falscher Prüfziffer; das Konto des Codes bestimmt weder Aussteller noch Partner. */
    @Test
    void ungueltigeIbanBestimmtWederAusstellerNochPartnerIban() {
        QrDaten qr = QrDaten.parse(QrDatenTest.payload("80.00").replace(QR_IBAN_FREMD, IBAN.replace(" ", "")
                .replace("57", "58"))).orElseThrow();
        assertThat(qr.pruefergebnis().grund()).isEqualTo(QrErgebnis.Grund.QR_KONTO);

        Vorschlag v = bearbeite(roh("AUSGANGSRECHNUNG", "2026-123", new BigDecimal("0.95"), "INTERN"),
                Optional.of(qr), FREMDER_KOPF);

        assertThat(v.mandantIstAussteller()).isFalse();
        assertThat(v.partnerIban()).isNull();
        assertThat(v.umstufung()).isNull();
    }

    /** Req 1.7: Nur ungültige Codes; E2 und Umstufung wegen fremden Kontos unterbleiben, die Art ist «bitte prüfen». */
    @Test
    void lieferantenbelegMitUngueltigemCodeOhneIbanUndFaelligkeitBleibtLieferantenbeleg() {
        QrDaten qr = QrDaten.parse(QrDatenTest.payload("10.00")).orElseThrow();
        assertThat(qr.gueltig()).isFalse();

        Vorschlag v = bearbeite(mitBetrag("LIEFERANTENBELEG", null, BigDecimal.TEN, null, null), Optional.of(qr),
                "Bon");

        assertThat(v.art()).isEqualTo("LIEFERANTENBELEG");
        assertThat(v.umstufung()).isNull();
        assertThat(v.sicherheit().get(Feld.ART)).isEqualByComparingTo("0");
        assertThat(v.sicherheit().get(Feld.VERTRAULICHKEIT)).isEqualByComparingTo("0");
    }

    @Test
    void ungueltigerCodeStuftEineEigeneArtNichtUm() {
        QrDaten qr = QrDaten.parse(QrDatenTest.payload("10.00")).orElseThrow();

        Vorschlag v = bearbeite(roh("AUSGANGSRECHNUNG", "2026-123", new BigDecimal("0.95"), "INTERN"),
                Optional.of(qr), FREMDER_KOPF + "\n" + UID);

        assertThat(v.umstufung()).isNull();
        assertThat(v.sicherheit().get(Feld.ART)).isEqualByComparingTo("0");
    }

    /** Req 1.2: Ein gültiger Code hinterlässt keinen Hinweis im Vorschlag. */
    @Test
    void gueltigerCodeHinterlaesstKeinenQrHinweis() {
        QrDaten qr = QrDaten.parse(QrDatenTest.gueltigerPayload("250.50")).orElseThrow();

        Vorschlag v = bearbeite(roh("LIEFERANTENBELEG", null, BigDecimal.ZERO, "INTERN"), Optional.of(qr),
                FREMDER_KOPF);

        assertThat(v.qr()).isNull();
        assertThat(v.betrag()).isEqualByComparingTo("250.50");
        assertThat(v.sicherheit().get(Feld.BETRAG)).isEqualByComparingTo("1");
    }

    private static QrDaten s1Qr(String betrag, String informationen, boolean gueltig, boolean eigenerBeleg) {
        String payload = QrDatenTest.gueltigerPayload(betrag);
        if (!eigenerBeleg) {
            payload = payload.replace("CH9300762011623852957", QR_IBAN_FREMD)
                    .replace("\nNON\n\n", "\nQRR\n210000000003139471430009017\n");
        }
        if (!gueltig) {
            payload = payload.replace("0200", "0100");
        }
        return QrDaten.parse(payload + "\n" + informationen).orElseThrow();
    }

    @Test
    void s1FremdbelegImEigenenMusterUebernimmtWerteUndVolltextSicherheit() {
        QrDaten qr = s1Qr("100.00", "//S1/10/2026-123/11/261101/30/000000017/40/0:30", true, false);
        Vorschlag v = bearbeite(roh("LIEFERANTENBELEG", "ALT", BigDecimal.ONE, "INTERN"), Optional.of(qr),
                "Lieferant\n2026-123\n01.11.2026");

        assertThat(v.art()).isEqualTo("LIEFERANTENBELEG");
        assertThat(v.mandantIstAussteller()).isFalse();
        assertThat(v.belegnummer()).isEqualTo("2026-123");
        assertThat(v.datum()).isEqualTo(LocalDate.of(2026, 11, 1));
        assertThat(v.faelligkeit()).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(v.partnerUid()).isEqualTo("CHE-000.000.017");
        assertThat(v.sicherheit()).containsEntry(Feld.BELEGNUMMER, BigDecimal.ONE)
                .containsEntry(Feld.DATUM, BigDecimal.ONE).containsEntry(Feld.FAELLIGKEIT, BigDecimal.ONE);
        assertThat(v.herkunft()).containsEntry("belegnummer", "QR_S1").containsEntry("datum", "QR_S1")
                .containsEntry("faelligkeit", "QR_S1").containsEntry("partnerUid", "QR_S1");
    }

    @Test
    void s1WerteOhneFundstelleSindHoechstensNullKommaSieben() {
        QrDaten qr = s1Qr("", "//S1/10/2026-123/11/261101/40/0:30", true, false);
        Vorschlag v = bearbeite(roh("LIEFERANTENBELEG", "ALT", BigDecimal.ONE, "INTERN"), Optional.of(qr),
                "2026-1234 2026-11-01x");

        assertThat(v.sicherheit().get(Feld.BELEGNUMMER)).isEqualByComparingTo("0.7");
        assertThat(v.sicherheit().get(Feld.DATUM)).isEqualByComparingTo("0.7");
        assertThat(v.sicherheit().get(Feld.FAELLIGKEIT)).isEqualByComparingTo("0.7");
    }

    @Test
    void s1NummerWirdVorMusterregelnBeimEigenenBelegAusgewertet() {
        QrDaten qr = s1Qr("10.00", "//S1/10/O-2026-005/11/261101/40/0:30", true, true);
        Vorschlag v = bearbeite(roh("PROJEKTDOKUMENT", "ALT", BigDecimal.ONE, "NORMAL"), Optional.of(qr),
                "O-2026-005 1.11.2026");

        assertThat(v.art()).isEqualTo("OFFERTE");
        assertThat(v.mandantIstAussteller()).isTrue();
        assertThat(v.partnerUid()).isNull();
        assertThat(v.sicherheit().get(Feld.BELEGNUMMER)).isEqualByComparingTo("1");
        assertThat(v.sicherheit().get(Feld.DATUM)).isEqualByComparingTo("1");
    }

    @Test
    void eigeneS1UidZaehltZumAusstellerUndWirdNichtPartnerUid() {
        ErfassungMandant mandant = new ErfassungMandant("Testfirma AG", "CHE-000.000.017", List.of(IBAN),
                MANDANT.eigeneArten());
        QrDaten qr = s1Qr("10.00", "//S1/10/2026-123/30/000000017", true, true);
        Vorschlag v = VorschlagNachbearbeitung.bearbeite(
                roh("PROJEKTDOKUMENT", "ALT", BigDecimal.ONE, "NORMAL"), Optional.of(qr), "ohne Kennung",
                mandant, ARTEN, EINGANG);

        assertThat(v.mandantIstAussteller()).isTrue();
        assertThat(v.art()).isEqualTo("AUSGANGSRECHNUNG");
        assertThat(v.partnerUid()).isNull();
        assertThat(v.herkunft()).doesNotContainKey("partnerUid");
    }

    @Test
    void ungueltigerCodeUndUnbekannterBlockUebernehmenKeineS1Werte() {
        for (QrDaten qr : List.of(s1Qr("10.00", "//S1/10/NEU/11/261101/30/000000017/40/0:30", false, false),
                s1Qr("10.00", "//S2/10/NEU/11/261101/30/000000017/40/0:30", true, false))) {
            Vorschlag v = bearbeite(roh("LIEFERANTENBELEG", "ALT", BigDecimal.ONE, "INTERN"), Optional.of(qr),
                    FREMDER_KOPF);
            assertThat(v.belegnummer()).isEqualTo("ALT");
            assertThat(v.datum()).isEqualTo(LocalDate.of(2026, 11, 1));
            assertThat(v.partnerUid()).isNull();
            assertThat(v.faelligkeit()).isEqualTo(LocalDate.of(2026, 12, 1));
            assertThat(v.herkunft()).doesNotContainKeys("belegnummer", "datum", "faelligkeit", "partnerUid");
            if (!qr.gueltig()) {
                assertThat(v.herkunft()).isEmpty();
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"1. November 2026", "1.  NOVEMBER  2026", "1er novembre 2026",
            "1 novembre 2026", "1 NOVEMBRE 2026", "1.11.26", "01.11.26",
            "01. 11. 2026", "2026-11-01"})
    void s1DatumInUeblichenSchreibweisen(String text) {
        QrDaten qr = s1Qr("10.00", "//S1/11/261101/40/0:30", true, false);
        Vorschlag v = bearbeite(roh("LIEFERANTENBELEG", null, BigDecimal.ZERO, "INTERN"),
                Optional.of(qr), text);
        assertThat(v.sicherheit().get(Feld.DATUM)).as(text).isEqualByComparingTo("1");
        assertThat(v.sicherheit().get(Feld.FAELLIGKEIT)).as(text).isEqualByComparingTo("1");
    }

    @ParameterizedTest
    @ValueSource(strings = {"1.2.26", "01.2.26", "1.02.26", "01.02.26", "01. 02. 2026",
            "1. Februar 2026", "1er février 2026", "1 febbraio 2026"})
    void s1DatumMitEinstelligemMonat(String text) {
        QrDaten qr = s1Qr("10.00", "//S1/11/260201/40/0:30", true, false);
        Vorschlag v = bearbeite(roh("LIEFERANTENBELEG", null, BigDecimal.ZERO, "INTERN"),
                Optional.of(qr), text);
        assertThat(v.sicherheit().get(Feld.DATUM)).as(text).isEqualByComparingTo("1");
        assertThat(v.sicherheit().get(Feld.FAELLIGKEIT)).as(text).isEqualByComparingTo("1");
    }

    @Test
    void s1ZeileBestaetigtDatumNichtSelbst() {
        QrDaten qr = s1Qr("10.00", "//S1/10/123/11/261101/40/0:30", true, false);
        Vorschlag v = bearbeite(roh("LIEFERANTENBELEG", null, BigDecimal.ZERO, "INTERN"),
                Optional.of(qr), "//S1/10/123/11/261101/40/0:30");
        assertThat(v.sicherheit().get(Feld.DATUM)).isEqualByComparingTo("0.7");
        assertThat(v.sicherheit().get(Feld.FAELLIGKEIT)).isEqualByComparingTo("0.7");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "5 | 5.00", "123 | 2026-123", "2026-12 | 2026-12-01",
            "123 | 123/4", "123 | 1'123", "123 | AB-123",
            "2026-123 | //S1/10/2026-123/11/261101"
    })
    void s1NummerVerlangtEigenstaendigeFundstelle(String nummer, String text) {
        QrDaten qr = s1Qr("10.00", "//S1/10/" + nummer + "/11/261101", true, false);
        Vorschlag v = bearbeite(roh("LIEFERANTENBELEG", null, BigDecimal.ZERO, "INTERN"),
                Optional.of(qr), text);
        assertThat(v.sicherheit().get(Feld.BELEGNUMMER)).isEqualByComparingTo("0.7");
    }

    @Test
    void s1ZeileUndEigenstaendigeFundstelle() {
        QrDaten qr = s1Qr("10.00", "//S1/10/2026-123/11/261101", true, false);
        Vorschlag v = bearbeite(roh("LIEFERANTENBELEG", null, BigDecimal.ZERO, "INTERN"), Optional.of(qr),
                "//S1/10/2026-123/11/261101\nRechnung 2026-123");
        assertThat(v.sicherheit().get(Feld.BELEGNUMMER)).isEqualByComparingTo("1");
    }

    @ParameterizedTest
    @ValueSource(strings = {"CHE-000.000.017 MWST", "CHE000000017", "che 000 000 017 TVA"})
    void fremdesKontoUebernimmtEigeneUidNichtAlsPartner(String eigeneUid) {
        ErfassungMandant mandant = new ErfassungMandant("Testfirma AG", eigeneUid, List.of(IBAN),
                MANDANT.eigeneArten());
        Rohvorschlag basis = roh("LIEFERANTENBELEG", null, BigDecimal.ZERO, "INTERN");
        Rohvorschlag mitPartnerUid = new Rohvorschlag(basis.art(), basis.titel(), basis.datum(), basis.partnerName(),
                "CHE-000.000.001", basis.partnerIban(), basis.partnerEmail(), basis.belegnummer(), basis.richtung(),
                basis.betrag(), basis.waehrung(), basis.faelligkeit(), basis.qrReferenz(), basis.vertraulichkeit(),
                basis.tags(), basis.sicherheit());
        Vorschlag v = VorschlagNachbearbeitung.bearbeite(mitPartnerUid,
                Optional.of(s1Qr("10.00", "//S1/30/000000017", true, false)), FREMDER_KOPF,
                mandant, ARTEN, EINGANG);
        assertThat(v.mandantIstAussteller()).isFalse();
        assertThat(v.partnerUid()).isEqualTo("CHE-000.000.001");
        assertThat(v.herkunft()).doesNotContainKey("partnerUid");
    }

    @Test
    void s1OhneFinanzartenEntferntNurFinanzherkunft() {
        Vorschlag v = VorschlagNachbearbeitung.bearbeite(
                roh("PROJEKTDOKUMENT", null, BigDecimal.ZERO, "NORMAL"),
                Optional.of(s1Qr("10.00", "//S1/10/123/11/261101/40/0:30", true, false)),
                "123 1.11.2026", MANDANT, List.of(ARTEN.getLast()), EINGANG);
        assertThat(v.belegnummer()).isNull();
        assertThat(v.faelligkeit()).isNull();
        assertThat(v.herkunft()).doesNotContainKeys("belegnummer", "faelligkeit", "betrag", "waehrung",
                "qrReferenz", "partnerIban").containsEntry("datum", "QR_S1");
    }

    @Test
    void faelligkeitBleibtBeiNullbetragUndFehlendenKonditionenOderDatumBeiDerKi() {
        for (String[] fall : List.of(
                new String[]{"0.00", "//S1/11/261101/40/0:10"},
                new String[]{"10.00", "//S1/11/261101/40/2:10"},
                new String[]{"10.00", "//S1/11/261332/40/0:10"},
                new String[]{"10.00", "//S1/40/0:10"})) {
            Vorschlag v = bearbeite(roh("LIEFERANTENBELEG", "ALT", BigDecimal.ONE, "INTERN"),
                    Optional.of(s1Qr(fall[0], fall[1], true, false)), FREMDER_KOPF);
            assertThat(v.faelligkeit()).isEqualTo(LocalDate.of(2026, 12, 1));
            assertThat(v.herkunft()).doesNotContainKey("faelligkeit");
        }
    }

    @Test
    void zukuenftigesS1DatumBleibtWieR3Unsicher() {
        QrDaten qr = s1Qr("10.00", "//S1/11/261130/40/0:30", true, false);
        Vorschlag v = bearbeite(roh("LIEFERANTENBELEG", "ALT", BigDecimal.ONE, "INTERN"), Optional.of(qr),
                "30.11.2026");
        assertThat(v.sicherheit().get(Feld.DATUM)).isEqualByComparingTo("0");
        assertThat(v.sicherheit().get(Feld.FAELLIGKEIT)).isEqualByComparingTo("0");
    }

    /** Spec 14, Req 4.2 (E-QR6 = A): Werte des massgebenden Codes, Betrag und Referenz unsicher, Anzahl im Hinweis. */
    @Test
    void mehrereCodesSchlagenDieWerteDesMassgebendenVorUndMarkierenBetragUndReferenz() {
        QrDaten qr = QrDaten.parse(QrDatenTest.gueltigerPayload("250.50")).orElseThrow().mitAnzahl(2);

        Vorschlag v = bearbeite(roh("LIEFERANTENBELEG", null, BigDecimal.ZERO, "INTERN"), Optional.of(qr),
                FREMDER_KOPF);

        assertThat(v.betrag()).isEqualByComparingTo("250.50");
        assertThat(v.sicherheit()).containsEntry(Feld.BETRAG, BigDecimal.ZERO)
                .containsEntry(Feld.QR_REFERENZ, BigDecimal.ZERO).containsEntry(Feld.WAEHRUNG, BigDecimal.ONE);
        assertThat(v.qr()).isEqualTo(new QrHinweis(true, QrErgebnis.Grund.QR_MEHRERE, 2));
    }

    @Test
    void ungueltigerMassgebenderCodeNenntDieAnzahlDerCodes() {
        QrDaten qr = QrDaten.parse(QrDatenTest.gueltigerPayload("1E300000000")).orElseThrow().mitAnzahl(3);

        Vorschlag v = bearbeite(mitBetrag("LIEFERANTENBELEG", null, new BigDecimal("12.50"), null, null),
                Optional.of(qr), FREMDER_KOPF);

        assertThat(v.qr()).isEqualTo(new QrHinweis(false, QrErgebnis.Grund.QR_BETRAG, 3));
    }

    @Test
    void dynamischeWerteMuessenZurAktivenArtUndZumSchemaDerKlassifikationPassen() {
        ArtEintrag art = new ArtEintrag("TESTART", "Testart", null, "NORMAL", List.of(), false, true, List.of(),
                null, null, List.of("titel", "anzahl", "zugriff"), null, 0, "{}", Map.of(
                        "titel", "string", "anzahl", "integer", "zugriff", "string"),
                List.of("status", "themen"));
        KiKlassifikation status = new KiKlassifikation("status", "Status", null, false,
                List.of(new KiKlassifikation.Wert("offen", "Offen", null, true)));
        KiKlassifikation themen = new KiKlassifikation("themen", "Themen", null, true,
                List.of(new KiKlassifikation.Wert("archiv", "Archiv", null, true),
                        new KiKlassifikation.Wert("intern", "Intern", null, false)));
        Rohvorschlag basis = roh("TESTART", null, BigDecimal.ONE, "NORMAL");
        Rohvorschlag roh = new Rohvorschlag(basis.art(), basis.titel(), basis.datum(), basis.partnerName(),
                basis.partnerUid(), basis.partnerIban(), basis.partnerEmail(), basis.belegnummer(), basis.richtung(),
                basis.betrag(), basis.waehrung(), basis.faelligkeit(), basis.qrReferenz(), basis.vertraulichkeit(),
                basis.tags(), basis.sicherheit(), Map.of(
                        "zusatz.titel", "Hinweis",
                        "zusatz.anzahl", new BigDecimal("1.5"),
                        "zusatz.zugriff", "INTERN",
                        "zusatz.unbekannt", "ignorieren",
                        "klassifikationen.status", "offen",
                        "klassifikationen.themen", List.of("archiv", "intern")),
                Map.of("zusatz.titel", new BigDecimal("0.8"), "zusatz.anzahl", new BigDecimal("0.9"),
                        "klassifikationen.status", new BigDecimal("0.7")));

        Vorschlag vorschlag = VorschlagNachbearbeitung.bearbeiteMitProtokoll(roh, Optional.empty(), FREMDER_KOPF,
                MANDANT, List.of(art), List.of(status, themen), EINGANG,
                Merkmale.Frist.cpu(java.time.Duration.ofMillis(100))).vorschlag();

        assertThat(vorschlag.dynamischeWerte()).containsOnlyKeys("zusatz.titel", "klassifikationen.status")
                .containsEntry("zusatz.titel", "Hinweis")
                .containsEntry("klassifikationen.status", "offen");
        assertThat(vorschlag.dynamischeSicherheit()).containsOnlyKeys("zusatz.titel", "klassifikationen.status")
                .containsEntry("zusatz.titel", new BigDecimal("0.8"))
                .containsEntry("klassifikationen.status", new BigDecimal("0.7"));
    }
}
