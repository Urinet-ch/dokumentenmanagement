package ch.urinet.archiv.vollstaendigkeit.adapter.out.pdf;

import ch.urinet.archiv.integration.application.mail.TextPdfPort;
import ch.urinet.archiv.vollstaendigkeit.application.VollstaendigkeitBerichtDaten;
import ch.urinet.archiv.vollstaendigkeit.application.VollstaendigkeitPdfPort;
import jakarta.enterprise.context.ApplicationScoped;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

import java.io.IOException;
import java.nio.file.Path;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** PDF-Fassung des Vollständigkeitsberichts mit dem vorhandenen Text-PDF-Adapter. */
@ApplicationScoped
public class PdfBoxVollstaendigkeit implements VollstaendigkeitPdfPort {

    private static final int TEXT_MAX = 200_000;
    private static final DateTimeFormatter ZEIT = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm:ss")
            .withZone(ZoneId.of("Europe/Zurich"));
    private final TextPdfPort pdf;

    public PdfBoxVollstaendigkeit(TextPdfPort pdf) {
        this.pdf = pdf;
    }

    @Override
    public void schreiben(VollstaendigkeitBerichtDaten bericht, Path ziel) {
        StringBuilder text = new StringBuilder();
        text.append("Status: ").append(bericht.vollstaendig() ? "vollständig" : "nicht vollständig").append('\n');
        text.append("Quellen offen: ").append(bericht.bestand().quellenOffen()).append('\n');
        text.append("Eingangskorb sichtbar: ").append(bericht.bestand().eingangskorbSichtbar()).append('\n');
        text.append("Eingangskorb vollständig einsehbar: ")
                .append(jaNein(bericht.bestand().eingangskorbVollstaendigEinsehbar())).append('\n');
        text.append("Angehaltene Stapel: ").append(bericht.bestand().stapelAngehalten()).append('\n');
        text.append("Alle Lücken geprüft: ").append(jaNein(!bericht.nichtVollstaendigGeprueft())).append('\n');
        for (VollstaendigkeitBerichtDaten.Kategorie kategorie : bericht.kategorien()) {
            text.append("\nRegel: ").append(kategorie.regel()).append(" | Art: ").append(kategorie.art()).append('\n');
            if (kategorie.luecken().isEmpty()) {
                text.append("Keine aufgeführten Lücken.\n");
            }
            for (VollstaendigkeitBerichtDaten.Luecke luecke : kategorie.luecken()) {
                text.append("Lücke: ").append(luecke.wert());
                if (luecke.gruppe() != null) {
                    text.append(" | Gruppe: ").append(luecke.gruppe());
                }
                if (luecke.begruendung() == null) {
                    text.append(" | offen\n");
                } else {
                    var grund = luecke.begruendung();
                    text.append(" | begründet\nBegründung: ").append(grund.text())
                            .append("\nBenutzer: ").append(grund.benutzer())
                            .append(" | Zeit: ").append(ZEIT.format(grund.zeit())).append(" (Europe/Zurich)\n");
                }
            }
        }
        String kopf = "Vollständigkeitsbericht " + bericht.geschaeftsjahr();
        pruefen(kopf, text);
        pdf.erzeugen(List.of(kopf), text.toString(), ziel);
    }

    private static String jaNein(boolean wert) {
        return wert ? "ja" : "nein";
    }

    private static void pruefen(String kopf, StringBuilder text) {
        if (text.length() > TEXT_MAX) {
            throw new IllegalArgumentException("Vollständigkeitsbericht ist für die PDF-Ausgabe zu gross");
        }
        PDType1Font schrift = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
        String inhalt = kopf + text;
        for (int i = 0; i < inhalt.length(); ) {
            int zeichen = inhalt.codePointAt(i);
            i += Character.charCount(zeichen);
            if (zeichen == '\n' || zeichen == '\r' || zeichen == '\t') {
                continue;
            }
            if (Character.isISOControl(zeichen)) {
                throw new IllegalArgumentException("Vollständigkeitsbericht enthält nicht darstellbare Zeichen");
            }
            try {
                schrift.encode(Character.toString(zeichen));
            } catch (IOException | IllegalArgumentException e) {
                throw new IllegalArgumentException("Vollständigkeitsbericht enthält nicht darstellbare Zeichen", e);
            }
        }
    }
}
