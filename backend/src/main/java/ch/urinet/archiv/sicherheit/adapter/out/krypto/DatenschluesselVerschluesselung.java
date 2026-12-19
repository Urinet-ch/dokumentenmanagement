package ch.urinet.archiv.sicherheit.adapter.out.krypto;

import ch.urinet.archiv.sicherheit.application.Verschluesselung;
import io.quarkus.runtime.Startup;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.Config;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Optional;

/**
 * {@link Verschluesselung} mit dem Datenschlüssel aus der Secret-Datei {@code archiv_data_key} (tech.md Regel 7; in
 * {@code prod} über {@code smallrye.config.source.file.locations=/run/secrets}). Fehlt die Datei oder ist sie leer, ist
 * der Port nicht verfügbar. Ist sie da, aber kein Base64 von 32 Byte, oder kommt der Wert mit
 * {@code archiv.secrets.datenschluessel-nur-datei} (prod) nicht aus einer Datei, bricht der Start ab; die Meldung nennt
 * nie den Inhalt.
 */
@Startup
@ApplicationScoped
public class DatenschluesselVerschluesselung implements Verschluesselung {

    static final String SCHLUESSEL = "archiv_data_key";
    static final String VORHER = "archiv_data_key_vorher";
    private static final String DATEI_QUELLE = "FileSystemConfigSource[";
    private static final byte[] KENNUNG = "URINETDK".getBytes(StandardCharsets.US_ASCII);
    private static final int KOPF_BYTES = KENNUNG.length + Integer.BYTES;

    private record VersionierterSchluessel(int version, Datenschluessel schluessel) { }
    private record Geoeffnet(byte[] klartext, boolean aktuell) { }

    private final Optional<VersionierterSchluessel> aktuell;
    private final Optional<VersionierterSchluessel> vorher;

    public DatenschluesselVerschluesselung(Config config,
                                           @ConfigProperty(name = "archiv.secrets.datenschluessel-nur-datei",
                                                   defaultValue = "false") boolean nurDatei) {
        this.aktuell = lesen(config, SCHLUESSEL, nurDatei);
        this.vorher = lesen(config, VORHER, nurDatei);
        if (vorher.isPresent() && (aktuell.isEmpty() || vorher.get().version() == aktuell.get().version())) {
            throw new IllegalStateException("Datenschlüssel benötigen unterschiedliche Versionen und einen aktuellen Schlüssel");
        }
    }

    private static Optional<VersionierterSchluessel> lesen(Config config, String name, boolean nurDatei) {
        var wert = config.getConfigValue(name);
        Optional<String> inhalt = Optional.ofNullable(wert.getValue()).filter(s -> !s.isBlank());
        if (inhalt.isPresent() && nurDatei
                && (wert.getSourceName() == null || !wert.getSourceName().startsWith(DATEI_QUELLE))) {
            throw new IllegalStateException(name + " muss aus der Secret-Datei kommen (tech.md Regel 7)");
        }
        try {
            return inhalt.map(DatenschluesselVerschluesselung::versionierterSchluessel);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(name + " ungültig: " + e.getMessage());
        }
    }

    private static VersionierterSchluessel versionierterSchluessel(String inhalt) {
        String text = inhalt.strip();
        int trennzeichen = text.indexOf(':');
        int version = 1;
        if (trennzeichen >= 0) {
            try {
                version = Integer.parseInt(text.substring(0, trennzeichen));
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Schlüsselversion ungültig");
            }
            text = text.substring(trennzeichen + 1);
        }
        if (version < 1) {
            throw new IllegalArgumentException("Schlüsselversion ungültig");
        }
        return new VersionierterSchluessel(version, Datenschluessel.aus(text));
    }

    @Override
    public boolean verfuegbar() {
        return aktuell.isPresent();
    }

    @Override
    public byte[] verschluesseln(byte[] klartext, String bezug) {
        VersionierterSchluessel schluessel = schluessel();
        byte[] kopf = ByteBuffer.allocate(KOPF_BYTES).put(KENNUNG).putInt(schluessel.version()).array();
        byte[] chiffrat = schluessel.schluessel().verschluesseln(klartext, bezug, kopf);
        byte[] ergebnis = Arrays.copyOf(kopf, kopf.length + chiffrat.length);
        System.arraycopy(chiffrat, 0, ergebnis, kopf.length, chiffrat.length);
        return ergebnis;
    }

    @Override
    public byte[] entschluesseln(byte[] chiffrat, String bezug) {
        return oeffnen(chiffrat, bezug).klartext();
    }

    /** Prüft auch aktuelle Chiffrate authentisch und liefert nur bei Bedarf ein Ersatzchiffrat. */
    public Optional<byte[]> neuVerschluesseln(byte[] chiffrat, String bezug) {
        Geoeffnet geoeffnet = oeffnen(chiffrat, bezug);
        try {
            return geoeffnet.aktuell() ? Optional.empty()
                    : Optional.of(verschluesseln(geoeffnet.klartext(), bezug));
        } finally {
            Arrays.fill(geoeffnet.klartext(), (byte) 0);
        }
    }

    private Geoeffnet oeffnen(byte[] chiffrat, String bezug) {
        VersionierterSchluessel jetziger = schluessel();
        if (chiffrat.length >= KOPF_BYTES && Arrays.equals(chiffrat, 0, KENNUNG.length,
                KENNUNG, 0, KENNUNG.length)) {
            int version = ByteBuffer.wrap(chiffrat, KENNUNG.length, Integer.BYTES).getInt();
            Optional<VersionierterSchluessel> passend = version == jetziger.version() ? Optional.of(jetziger)
                    : vorher.filter(s -> s.version() == version);
            if (passend.isPresent()) {
                byte[] kopf = Arrays.copyOf(chiffrat, KOPF_BYTES);
                try {
                    return new Geoeffnet(passend.get().schluessel().entschluesseln(
                            Arrays.copyOfRange(chiffrat, KOPF_BYTES, chiffrat.length), bezug, kopf),
                            version == jetziger.version());
                } catch (IllegalArgumentException e) {
                    // Ein zufälliger IV eines Altbestands kann mit der Kennung beginnen.
                }
            }
        }
        VersionierterSchluessel alt = jetziger.version() == 1 ? jetziger
                : vorher.filter(s -> s.version() == 1).orElseThrow(
                        () -> new IllegalArgumentException("Chiffrat passt nicht zu Schlüssel und Bezug"));
        return new Geoeffnet(alt.schluessel().entschluesseln(chiffrat, bezug), false);
    }

    private VersionierterSchluessel schluessel() {
        return aktuell.orElseThrow(() -> new IllegalStateException(SCHLUESSEL + " fehlt"));
    }
}
