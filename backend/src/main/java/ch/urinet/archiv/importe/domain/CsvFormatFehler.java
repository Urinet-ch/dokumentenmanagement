package ch.urinet.archiv.importe.domain;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;

/** Formatfehler, für den Commons CSV eine verlässliche physische Dateizeile geliefert hat. */
public final class CsvFormatFehler extends FachFehler {

    private final long zeile;

    public CsvFormatFehler(long zeile) {
        super(Fehlercode.CSV_UNGUELTIG);
        if (zeile < 1) {
            throw new IllegalArgumentException("Zeilennummer muss positiv sein");
        }
        this.zeile = zeile;
    }

    @Override
    public String problemDetail() {
        return Fehlercode.CSV_UNGUELTIG.detail() + " Fehler in Dateizeile " + zeile + ".";
    }
}
