package ch.urinet.archiv.sicherung.application;

import ch.urinet.archiv.mandant.domain.MandantCode;

import java.util.List;
import java.util.stream.Collectors;

/** Das Wiederherstellungsziel eines Mandanten erfüllt die nötigen S3-Voraussetzungen nicht. */
public final class WiederherstellungsZielNichtGeeignet extends RuntimeException {

    private final List<MandantCode> mandanten;

    public WiederherstellungsZielNichtGeeignet(MandantCode mandant) {
        this(List.of(mandant));
    }

    public WiederherstellungsZielNichtGeeignet(List<MandantCode> mandanten) {
        super("Wiederherstellungsziel für Mandant " + mandanten.stream().map(MandantCode::wert)
                .collect(Collectors.joining(", "))
                + " fehlt oder hat keine aktivierte Versionierung und Object Lock.");
        if (mandanten.isEmpty()) {
            throw new IllegalArgumentException("Mindestens ein Mandant ist erforderlich.");
        }
        this.mandanten = List.copyOf(mandanten);
    }

    public List<MandantCode> mandanten() {
        return mandanten;
    }
}
