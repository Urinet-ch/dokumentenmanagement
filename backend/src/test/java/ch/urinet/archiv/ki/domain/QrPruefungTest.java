package ch.urinet.archiv.ki.domain;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static ch.urinet.archiv.ki.domain.QrErgebnis.Grund.*;
import static org.assertj.core.api.Assertions.assertThat;

class QrPruefungTest {
    private static final String QR_IBAN = "CH4431999123000889012";
    private static final String IBAN = "CH9300762011623852957";
    private static final String QRR = "210000000003139471430009017";
    private static final String SCOR = "RF18539007547034";

    private static List<String> zeilen(String konto, String typ, String referenz) {
        List<String> z = new ArrayList<>(Arrays.asList(QrDatenTest.payload("123.45").split("\n", -1)));
        z.set(3, konto);
        z.set(27, typ);
        z.set(28, referenz);
        return z;
    }

    private static String payload(List<String> z) {
        return String.join("\n", z);
    }

    @Test
    void gueltigeReferenzartenUndZeilenenden() {
        for (List<String> z : List.of(zeilen(QR_IBAN, "QRR", QRR), zeilen(IBAN, "SCOR", SCOR),
                zeilen(IBAN, "NON", ""))) {
            for (String trennung : List.of("\n", "\r\n")) {
                String text = String.join(trennung, z);
                QrErgebnis ergebnis = QrPruefung.pruefen(text);
                assertThat(ergebnis.gueltig()).isTrue();
                assertThat(ergebnis.grund()).isNull();
                assertThat(ergebnis.konto()).isEqualTo(z.get(3));
                assertThat(ergebnis.referenztyp()).isEqualTo(z.get(27));
                assertThat(ergebnis.betrag()).isEqualByComparingTo("123.45");
                assertThat(QrDaten.parse(text).orElseThrow().pruefergebnis()).isEqualTo(ergebnis);
            }
        }
    }

    @Test
    void kombinierteAdresseUndOptionaleFelder() {
        List<String> z = zeilen(IBAN, "NON", "");
        z.set(4, "K");
        z.set(20, "K");
        z.set(21, "Erfundener Kunde");
        z.set(18, "");
        z.add("//S1/10/42");
        QrErgebnis ergebnis = QrPruefung.pruefen(payload(z));
        assertThat(ergebnis.gueltig()).isTrue();
        assertThat(ergebnis.betrag()).isNull();
        assertThat(ergebnis.zahlungspflichtiger()).isEqualTo("Erfundener Kunde");
        assertThat(ergebnis.rechnungsinformationen()).isEqualTo("//S1/10/42");
    }

    @Test
    void strukturierteAdresseEuroUndFehlenderZahlungspflichtigerSindGueltig() {
        List<String> z = zeilen(IBAN, "NON", "");
        z.set(19, "EUR");
        z.set(4, "S");
        z.set(20, "");
        z.set(21, "");

        QrErgebnis ergebnis = QrPruefung.pruefen(payload(z));

        assertThat(ergebnis.gueltig()).isTrue();
        assertThat(ergebnis.waehrung()).isEqualTo("EUR");
        assertThat(ergebnis.zahlungsempfaenger()).isEqualTo("Lieferant GmbH");
        assertThat(ergebnis.zahlungspflichtiger()).isEmpty();
    }

    @Test
    void optionaleZahlverfahrenMachenDenCodeNichtUngueltig() {
        List<String> z = zeilen(IBAN, "NON", "");
        z.add("//S1/10/42");
        z.add("VerfahrenA:synthetisch");
        z.add("VerfahrenB:synthetisch");

        QrErgebnis ergebnis = QrPruefung.pruefen(payload(z));

        assertThat(ergebnis.gueltig()).isTrue();
        assertThat(ergebnis.rechnungsinformationen()).isEqualTo("//S1/10/42");
        assertThat(ergebnis.zahlungspflichtiger()).isEmpty();
    }

    @Test
    void adresseDesZahlungspflichtigenVerlaesstDenLesevorgangNicht() {
        List<String> z = zeilen(IBAN, "NON", "");
        z.set(20, "S");
        z.set(21, "Synthetischer Kunde");
        for (int i = 22; i <= 26; i++) {
            z.set(i, "SynthetischeAdresse" + i);
        }
        QrErgebnis ergebnis = QrPruefung.pruefen(payload(z));
        assertThat(ergebnis.gueltig()).isTrue();
        assertThat(ergebnis.zahlungspflichtiger()).isEqualTo("Synthetischer Kunde");
        assertThat(Arrays.stream(QrErgebnis.class.getRecordComponents())
                .map(komponente -> {
                    try {
                        return komponente.getAccessor().invoke(ergebnis);
                    } catch (ReflectiveOperationException e) {
                        throw new AssertionError(e);
                    }
                })).noneMatch(wert -> wert instanceof String text && text.contains("SynthetischeAdresse"));
        assertThat(ergebnis.toString()).doesNotContain("Synthetischer Kunde", "SynthetischeAdresse");
    }

    @Test
    void kontoInVierergruppen() {
        List<String> z = zeilen("CH93 0076 2011 6238 5295 7", "NON", "");
        assertThat(QrPruefung.pruefen(payload(z)).konto()).isEqualTo(IBAN);
        assertThat(QrPruefung.pruefen(payload(z)).gueltig()).isTrue();
        z.set(3, "CH93 0076 2011 6238 5295 70");
        assertThat(QrPruefung.pruefen(payload(z)).grund()).isEqualTo(QR_LAENGE);
    }

    @Test
    void verwendeteFelderMitLeerraum() {
        List<String> z = zeilen(IBAN, "SCOR", SCOR);
        for (int i : List.of(0, 1, 2, 4, 5, 18, 19, 20, 21, 27, 28, 29, 30)) {
            z.set(i, " " + z.get(i) + " ");
        }
        z.add(" //S1/10/42 ");
        QrErgebnis ergebnis = QrPruefung.pruefen(payload(z));
        assertThat(ergebnis.gueltig()).isTrue();
        assertThat(ergebnis.waehrung()).isEqualTo("CHF");
        assertThat(ergebnis.referenztyp()).isEqualTo("SCOR");
        assertThat(ergebnis.zahlungsempfaenger()).isEqualTo("Lieferant GmbH");
        assertThat(ergebnis.rechnungsinformationen()).isEqualTo("//S1/10/42");
    }

    @Test
    void abschliessendesCr() {
        assertThat(QrPruefung.pruefen(payload(zeilen(IBAN, "NON", "")) + "\r").gueltig()).isTrue();
    }

    @Test
    void textausgabeEnthaeltNurPruefstatus() {
        QrDaten gueltig = QrDaten.parse(payload(zeilen(IBAN, "SCOR", SCOR))).orElseThrow();
        assertThat(gueltig.pruefergebnis().toString()).isEqualTo("QrErgebnis[gueltig=true, grund=null]");
        assertThat(gueltig.toString()).isEqualTo("QrDaten[gueltig=true, grund=null]");
        QrDaten ungueltig = QrDaten.parse(payload(zeilen(IBAN, "NON", "123"))).orElseThrow();
        assertThat(ungueltig.pruefergebnis().toString())
                .isEqualTo("QrErgebnis[gueltig=false, grund=QR_REFERENZ]");
        assertThat(ungueltig.toString()).isEqualTo("QrDaten[gueltig=false, grund=QR_REFERENZ]");
        QrDaten ungeprueft = new QrDaten(IBAN, null, "CHF", "SCOR", SCOR, "Lieferant GmbH");
        assertThat(ungeprueft.toString()).isEqualTo("QrDaten[gueltig=null, grund=null]");
    }

    @Test
    void fehlergruende() {
        assertThat(QrPruefung.pruefen(null).grund()).isEqualTo(QR_KOPF);
        assertThat(QrPruefung.pruefen("SPC\n0200").grund()).isEqualTo(QR_KOPF);
        pruefeFeld(0, "XXX", QR_KOPF);
        pruefeFeld(1, "0300", QR_KOPF);
        pruefeFeld(1, "02ab", QR_KOPF);
        pruefeFeld(2, "2", QR_KOPF);
        pruefeFeld(4, "X", QR_KOPF);
        pruefeFeld(20, "X", QR_KOPF);
        pruefeFeld(30, "XXX", QR_KOPF);
        pruefeFeld(3, "CH0031999123000889012", QR_KONTO);
        pruefeFeld(3, "DE4431999123000889012", QR_KONTO);
        pruefeFeld(19, "USD", QR_WAEHRUNG);
        pruefeFeld(27, "QRR", QR_REFERENZTYP);
        pruefeFeld(28, "123", QR_REFERENZ);
        pruefeFeld(18, "1E3", QR_BETRAG);

        List<String> qr = zeilen(QR_IBAN, "QRR", QRR);
        qr.set(27, "NON");
        qr.set(28, "");
        assertThat(QrPruefung.pruefen(payload(qr)).grund()).isEqualTo(QR_REFERENZTYP);
        qr.set(27, "QRR");
        qr.set(28, QRR.substring(0, 26) + "8");
        assertThat(QrPruefung.pruefen(payload(qr)).grund()).isEqualTo(QR_REFERENZ);
        List<String> scor = zeilen(IBAN, "SCOR", "RF00539007547034");
        assertThat(QrPruefung.pruefen(payload(scor)).grund()).isEqualTo(QR_REFERENZ);
    }

    private static void pruefeFeld(int feld, String wert, QrErgebnis.Grund erwartet) {
        List<String> z = zeilen(IBAN, "NON", "");
        z.set(feld, wert);
        assertThat(QrPruefung.pruefen(payload(z)).grund()).as("Feld %s", feld).isEqualTo(erwartet);
    }

    @Test
    void grenzenVorDemZerlegen() {
        List<String> z = zeilen(IBAN, "NON", "");
        int fehlend = 997 - payload(z).length();
        z.set(6, z.get(6) + "x".repeat(fehlend));
        String text = payload(z);
        assertThat(text).hasSize(997);
        assertThat(QrPruefung.pruefen(text).gueltig()).isTrue();
        QrErgebnis zuLang = QrPruefung.pruefen(text + "x");
        assertThat(zuLang.grund()).isEqualTo(QR_LAENGE);
        assertThat(zuLang.konto()).isNull();
        pruefeFeld(5, "x".repeat(71), QR_LAENGE);
        pruefeFeld(18, "1".repeat(13), QR_LAENGE);
        List<String> zahlungspflichtiger = zeilen(IBAN, "NON", "");
        zahlungspflichtiger.set(21, "x".repeat(71));
        assertThat(QrPruefung.pruefen(payload(zahlungspflichtiger)).grund()).isEqualTo(QR_LAENGE);
        List<String> referenz = zeilen(QR_IBAN, "QRR", QRR);
        referenz.set(28, "0".repeat(28));
        assertThat(QrPruefung.pruefen(payload(referenz)).grund()).isEqualTo(QR_LAENGE);
        z = zeilen(IBAN, "NON", "");
        z.set(29, "x".repeat(71));
        z.add("x".repeat(70));
        assertThat(QrPruefung.pruefen(payload(z)).grund()).isEqualTo(QR_LAENGE);
    }

    @Test
    void pruefergebnisIstAuchBeiUngueltigemCodeBereit() {
        List<String> z = zeilen(IBAN, "NON", "123");
        QrDaten daten = QrDaten.parse(payload(z)).orElseThrow();
        assertThat(daten.pruefergebnis().grund()).isEqualTo(QR_REFERENZ);
        assertThat(daten.iban()).isEqualTo(IBAN);
        assertThat(daten.referenz()).isEqualTo("123");
        assertThat(daten.betrag()).isEqualByComparingTo("123.45");
    }
}
