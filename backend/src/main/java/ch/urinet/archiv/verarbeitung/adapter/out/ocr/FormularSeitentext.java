package ch.urinet.archiv.verarbeitung.adapter.out.ocr;

import ch.urinet.archiv.gemeinsam.domain.Nfc;
import ch.urinet.archiv.gemeinsam.domain.Seitentext;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Ergänzt nur fehlende Werte auf der zugehörigen Seite. */
final class FormularSeitentext {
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
        long laenge = normal.length();
        for (var wert : werte) {
            if (Thread.currentThread().isInterrupted() || !uhr.instant().isBefore(frist)) {
                throw new IllegalStateException("Zeitgrenze der Formularprüfung erreicht");
            }
            if (wert.seite() < 1 || wert.seite() > seiten.size()) {
                continue;
            }
            String inhalt = Nfc.text(wert.text()).replace('\f', ' ').replace('\u0000', ' ').strip();
            int index = wert.seite() - 1;
            if (!inhalt.isEmpty() && seiten.get(index).indexOf(inhalt) < 0) {
                laenge += inhalt.length() + 2L;
                if (laenge > 100L * 1024 * 1024) {
                    throw new IllegalStateException("Volltext mit Formularwerten zu lang");
                }
                seiten.get(index).append('\n').append(inhalt).append('\n');
            }
        }
        return String.join("\f", seiten) + "\f";
    }

    private FormularSeitentext() {
    }
}
