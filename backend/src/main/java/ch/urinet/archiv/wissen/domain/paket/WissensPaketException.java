package ch.urinet.archiv.wissen.domain.paket;

import java.util.List;

public final class WissensPaketException extends RuntimeException {
    public enum Code { DATEI_ZU_GROSS, DATEITYP_UNBEKANNT, ZIP_UNGUELTIG, GRENZE, PFAD,
        DUPLIKAT, SYMLINK, VERSCHLUESSELT, ZIP_BOMBE, YAML, FORMAT, CLOUD_STUFE, ZEIT }

    private final Code code;
    private final List<String> pfade;

    public WissensPaketException(Code code, String pfad) {
        this(code, List.of(pfad));
    }
    /** Mehrere betroffene Pfade, mindestens einer. */
    public WissensPaketException(Code code, List<String> pfade) {
        super(code.name());
        this.code = code;
        this.pfade = List.copyOf(pfade);
    }
    public Code code() { return code; }
    /** Erster betroffener Pfad. */
    public String pfad() { return pfade.getFirst(); }
    public List<String> pfade() { return pfade; }
}
