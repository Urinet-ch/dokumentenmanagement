package ch.urinet.archiv.dokument.application;

import ch.urinet.archiv.gemeinsam.domain.Nfc;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Bringt gespeicherte Volltexte in kleinen, wiederholbaren Schritten auf NFC. */
@ApplicationScoped
public class VolltextNfcNachberechnen {

    public static final int BATCH_GROESSE = 100;

    private final VolltextNfcPort port;

    public VolltextNfcNachberechnen(VolltextNfcPort port) {
        this.port = port;
    }

    public Ergebnis ausfuehren(boolean schreiben) {
        UUID nachId = null;
        long geprueft = 0;
        long abweichend = 0;
        long normalisiert = 0;
        VolltextNfcPort.MetadatenAbweichungen metadatenAbweichungen = port.metadatenAbweichungen();
        while (true) {
            List<VolltextNfcPort.Kandidat> kandidaten = port.kandidaten(nachId, BATCH_GROESSE);
            if (kandidaten.isEmpty()) {
                return new Ergebnis(geprueft, abweichend, normalisiert, metadatenAbweichungen);
            }
            nachId = kandidaten.getLast().id();
            geprueft += kandidaten.size();
            List<VolltextNfcPort.Aenderung> aenderungen = kandidaten.stream()
                    .map(k -> new VolltextNfcPort.Aenderung(k.id(), k.volltext(), Nfc.text(k.volltext())))
                    .filter(a -> !Objects.equals(a.vorher(), a.nachher()))
                    .toList();
            abweichend += aenderungen.size();
            if (schreiben && !aenderungen.isEmpty()) {
                normalisiert += port.normalisieren(aenderungen);
            }
        }
    }

    public record Ergebnis(long geprueft, long abweichend, long normalisiert,
            VolltextNfcPort.MetadatenAbweichungen metadatenAbweichungen) {
    }
}
