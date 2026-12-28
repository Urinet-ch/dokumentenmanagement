package ch.urinet.archiv.protokoll.domain;

import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

/** Vergleicht neu berechnete Protokollblätter mit Festhaltung und Manifestwurzel. */
public final class ProtokollBlattAbgleich {

    private ProtokollBlattAbgleich() {
    }

    public static List<Abweichung> pruefen(Map<String, ProtokollHash> wurzeln,
                                           Map<String, Map<Long, String>> festgehalten,
                                           Map<String, Map<Long, String>> neuBerechnet,
                                           Set<Zeile> geloeschtMitVermerk) {
        Objects.requireNonNull(wurzeln, "wurzeln");
        Objects.requireNonNull(festgehalten, "festgehalten");
        Objects.requireNonNull(neuBerechnet, "neuBerechnet");
        Objects.requireNonNull(geloeschtMitVermerk, "geloeschtMitVermerk");
        List<Abweichung> abweichungen = new ArrayList<>();
        for (String tabelle : wurzeln.keySet().stream().sorted().toList()) {
            if (!ProtokollHash.TABELLEN.contains(tabelle)) {
                abweichungen.add(new Abweichung(Art.WURZEL_ABWEICHEND, tabelle, null));
                continue;
            }
            Map<Long, String> gespeichert = festgehalten.getOrDefault(tabelle, Map.of());
            Map<Long, String> aktuell = neuBerechnet.getOrDefault(tabelle, Map.of());
            TreeMap<Long, String> wurzelblaetter = new TreeMap<>();

            aktuell.forEach((id, hash) -> {
                String blatt = gespeichert.get(id);
                if (blatt == null) {
                    abweichungen.add(new Abweichung(Art.BLATT_FEHLT, tabelle, id));
                } else if (!blatt.equals(hash)) {
                    abweichungen.add(new Abweichung(Art.BLATT_ABWEICHEND, tabelle, id));
                }
                wurzelblaetter.put(id, hash);
            });

            gespeichert.forEach((id, hash) -> {
                if (!aktuell.containsKey(id)) {
                    if (geloeschtMitVermerk.contains(new Zeile(tabelle, id))) {
                        wurzelblaetter.put(id, hash);
                    } else {
                        abweichungen.add(new Abweichung(Art.BLATT_FEHLT, tabelle, id));
                    }
                }
            });

            ProtokollHash erwartet = wurzeln.get(tabelle);
            if (erwartet != null) {
                ProtokollHash berechnet = wurzel(wurzelblaetter);
                if (!erwartet.equals(berechnet)) {
                    abweichungen.add(new Abweichung(Art.WURZEL_ABWEICHEND, tabelle, null));
                }
            }
        }
        for (String erforderlich : List.of(ProtokollHash.ZUGRIFF_PROTOKOLL, ProtokollHash.DOKUMENT_VERSION)) {
            if (!wurzeln.containsKey(erforderlich)) {
                abweichungen.add(new Abweichung(Art.WURZEL_ABWEICHEND, erforderlich, null));
            }
        }
        return List.copyOf(abweichungen);
    }

    private static ProtokollHash wurzel(Map<Long, String> blaetter) {
        MessageDigest sha256 = Sha256.neu();
        blaetter.values().forEach(hash -> sha256.update(HexFormat.of().parseHex(hash)));
        return new ProtokollHash(blaetter.size(), Sha256.hex(sha256.digest()));
    }

    public record Zeile(String tabelle, long id) {
        public Zeile {
            Objects.requireNonNull(tabelle, "tabelle");
            if (id < 1) {
                throw new IllegalArgumentException("id ist nicht positiv");
            }
        }
    }

    public enum Art {
        BLATT_FEHLT, BLATT_ABWEICHEND, WURZEL_ABWEICHEND
    }

    public record Abweichung(Art art, String tabelle, Long zeileId) {
        public Abweichung {
            Objects.requireNonNull(art, "art");
            Objects.requireNonNull(tabelle, "tabelle");
        }
    }
}
