package ch.urinet.archiv.sicherung.adapter.in.kommando;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherung.application.Wissenszaehler;
import jakarta.enterprise.context.ApplicationScoped;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;

@ApplicationScoped
public class Wissenszaehlvergleich {

    private static final int MAX_BYTES = 65536;
    private final Wissenszaehler wissenszaehler;

    public Wissenszaehlvergleich(Wissenszaehler wissenszaehler) {
        this.wissenszaehler = wissenszaehler;
    }

    Map<MandantCode, Wissenszaehler.Anzahl> soll(Path realm, Set<MandantCode> mandanten) throws IOException {
        return lesen(tarInhalt(realm), mandanten);
    }

    String ausTar(Path realm, Set<MandantCode> mandanten) throws IOException {
        return schreiben(soll(realm, mandanten));
    }

    Map<MandantCode, Wissenszaehler.Anzahl> sollAusDatei(Path datei, Set<MandantCode> mandanten)
            throws IOException {
        if (Files.isSymbolicLink(datei) || !Files.isRegularFile(datei, LinkOption.NOFOLLOW_LINKS)
                || Files.size(datei) > MAX_BYTES) {
            throw new IOException("Wissenszähler fehlen oder sind ungültig");
        }
        return lesen(Files.readString(datei, StandardCharsets.UTF_8), mandanten);
    }

    private static String schreiben(Map<MandantCode, Wissenszaehler.Anzahl> zaehler) {
        boolean mitDokumenten = zaehler.values().stream().allMatch(anzahl -> anzahl.dokumente().isPresent());
        StringBuilder inhalt = new StringBuilder(mitDokumenten
                ? "urinet-wissenszaehler-v2\n" : "urinet-wissenszaehler-v1\n");
        zaehler.entrySet().stream().sorted(Map.Entry.comparingByKey(
                java.util.Comparator.comparing(MandantCode::wert))).forEach(eintrag -> {
                    inhalt.append(eintrag.getKey().wert()).append('\t').append(eintrag.getValue().seiten())
                            .append('\t').append(eintrag.getValue().versionen());
                    if (mitDokumenten) {
                        inhalt.append('\t').append(eintrag.getValue().dokumente().orElseThrow());
                    }
                    inhalt.append('\n');
                });
        return inhalt.toString();
    }

    private static String tarInhalt(Path realm) throws IOException {
        Process prozess = new ProcessBuilder("tar", "-xOf", realm.toString(), "wissenszaehler.tsv")
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        try {
            byte[] daten = prozess.getInputStream().readNBytes(MAX_BYTES + 1);
            if (daten.length > MAX_BYTES || prozess.waitFor() != 0) {
                throw new IOException("Wissenszähler fehlen oder sind ungültig");
            }
            return new String(daten, StandardCharsets.UTF_8);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Wissenszähler nicht lesbar", e);
        } finally {
            prozess.destroyForcibly();
        }
    }

    static Map<MandantCode, Wissenszaehler.Anzahl> lesen(String inhalt, Set<MandantCode> mandanten) throws IOException {
        String[] zeilen = inhalt.split("\n", -1);
        boolean alteVersion = zeilen.length > 0 && zeilen[0].equals("urinet-wissenszaehler-v1");
        boolean neueVersion = zeilen.length > 0 && zeilen[0].equals("urinet-wissenszaehler-v2");
        if (zeilen.length < 3 || (!alteVersion && !neueVersion)
                || !zeilen[zeilen.length - 1].isEmpty()) {
            throw new IOException("Wissenszähler fehlen oder sind ungültig");
        }
        Map<MandantCode, Wissenszaehler.Anzahl> result = new HashMap<>();
        try {
            for (int i = 1; i < zeilen.length - 1; i++) {
                String[] felder = zeilen[i].split("\t", -1);
                if (felder.length != (neueVersion ? 4 : 3)
                        || !felder[1].matches("0|[1-9][0-9]*")
                        || !felder[2].matches("0|[1-9][0-9]*")
                        || neueVersion && !felder[3].matches("0|[1-9][0-9]*")) {
                    throw new IllegalArgumentException();
                }
                MandantCode code = new MandantCode(felder[0]);
                Wissenszaehler.Anzahl zaehler =
                        new Wissenszaehler.Anzahl(Long.parseLong(felder[1]), Long.parseLong(felder[2]),
                                neueVersion ? OptionalLong.of(Long.parseLong(felder[3])) : OptionalLong.empty());
                if (result.putIfAbsent(code, zaehler) != null) {
                    throw new IllegalArgumentException();
                }
            }
        } catch (IllegalArgumentException e) {
            throw new IOException("Wissenszähler fehlen oder sind ungültig", e);
        }
        if (!result.keySet().equals(mandanten)) {
            throw new IOException("Wissenszähler sind unvollständig");
        }
        return Map.copyOf(result);
    }

    boolean stimmt(MandantCode mandant, Wissenszaehler.Anzahl soll) {
        Wissenszaehler.Anzahl ist = wissenszaehler.zaehlen(mandant);
        return soll.seiten() == ist.seiten() && soll.versionen() == ist.versionen()
                && (soll.dokumente().isEmpty() || soll.dokumente().equals(ist.dokumente()));
    }
}
