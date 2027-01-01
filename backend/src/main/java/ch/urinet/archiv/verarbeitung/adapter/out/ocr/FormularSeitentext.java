package ch.urinet.archiv.verarbeitung.adapter.out.ocr;

import ch.urinet.archiv.gemeinsam.domain.Nfc;
import ch.urinet.archiv.gemeinsam.domain.Seitentext;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Ergänzt nur fehlende Werte auf der zugehörigen Seite. Abstände und Zeilenumbrüche zählen beim Vergleich nicht, weil
 * {@code pdftotext -layout} sie anders setzt als das Formular. Steht der Wert nur als Teil eines längeren Worts da
 * («Kunz» in «Kunzmann»), fehlt er: Die Volltextsuche fände ihn sonst nicht.
 */
final class FormularSeitentext {
    private static final Pattern ABSTAND = Pattern.compile("[\\s\\u00a0]+");

    static String ergaenzen(String volltext, List<PdfFormularwerte.Wert> werte) {
        return ergaenzen(volltext, werte, Instant.MAX, Clock.systemUTC());
    }

    static String ergaenzen(String volltext, List<PdfFormularwerte.Wert> werte, Instant frist, Clock uhr) {
        String normal = Nfc.text(volltext);
        var text = Seitentext.von(normal);
        if (text.isEmpty()) {
            return normal;
        }
        List<StringBuilder> seiten = new ArrayList<>();
        text.orElseThrow().seiten().forEach(seite -> seiten.add(new StringBuilder(seite)));
        List<String> vergleich = new ArrayList<>(seiten.stream().map(seite -> einzeilig(seite.toString())).toList());
        long laenge = normal.length();
        long formularZeichen = 0;
        for (var wert : werte) {
            if (Thread.currentThread().isInterrupted() || !uhr.instant().isBefore(frist)) {
                throw new IllegalStateException("Zeitgrenze der Formularprüfung erreicht");
            }
            if (wert.seite() < 1 || wert.seite() > seiten.size()) {
                continue;
            }
            if (wert.text().length() > PdfFormularwerte.MAX_FORMULARTEXT_ZEICHEN) {
                throw new FormulartextGrenzeException();
            }
            String inhalt = Nfc.text(wert.text()).replace('\f', ' ').replace('\u0000', ' ')
                    .replace("\r\n", "\n").replace('\r', '\n').strip();
            int index = wert.seite() - 1;
            String gesucht = einzeilig(inhalt);
            if (!gesucht.isEmpty() && !enthaelt(vergleich.get(index), gesucht)) {
                long hinzu = inhalt.length() + 2L;
                formularZeichen += hinzu;
                if (formularZeichen > PdfFormularwerte.MAX_FORMULARTEXT_ZEICHEN) {
                    throw new FormulartextGrenzeException();
                }
                laenge += hinzu;
                if (laenge > 100L * 1024 * 1024) {
                    throw new IllegalStateException("Volltext mit Formularwerten zu lang");
                }
                seiten.get(index).append('\n').append(inhalt).append('\n');
                vergleich.set(index, vergleich.get(index) + " " + gesucht);
            }
        }
        return String.join("\f", seiten) + "\f";
    }

    private static String einzeilig(String text) {
        return ABSTAND.matcher(text).replaceAll(" ").strip();
    }

    private static boolean enthaelt(String seite, String wert) {
        for (int von = seite.indexOf(wert); von >= 0; von = seite.indexOf(wert, von + 1)) {
            if (wortgrenze(seite, von - 1, -1) && wortgrenze(seite, von + wert.length(), 1)) {
                return true;
            }
        }
        return false;
    }

    /** Satzzeichen zwischen Buchstaben oder Ziffern («1250.00», «Meier-Kunz») gehören zum Wort. */
    private static boolean wortgrenze(String text, int stelle, int richtung) {
        if (!istWortzeichen(text, stelle)) {
            return stelle < 0 || stelle >= text.length() || Character.isWhitespace(text.charAt(stelle))
                    || !istWortzeichen(text, stelle + richtung);
        }
        return false;
    }

    private static boolean istWortzeichen(String text, int stelle) {
        return stelle >= 0 && stelle < text.length() && Character.isLetterOrDigit(text.charAt(stelle));
    }

    private FormularSeitentext() {
    }
}
