package ch.urinet.archiv.sicherung.application;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherung.domain.SicherungsArt;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;

/** Prüft den Artefaktindex vor dem Wiederherstellen; Dateinamen sind ausschliesslich Chiffrat-Hashes. */
public final class RestoreIndex {

    private static final Pattern HASH = Pattern.compile("[0-9a-f]{64}");
    private static final Pattern POSITION = Pattern.compile("0|[1-9][0-9]*");

    private RestoreIndex() {
    }

    public record MandantArtefakte(String inventar, List<String> bucket) {
        public MandantArtefakte {
            bucket = List.copyOf(bucket);
        }
    }

    public record Inhalt(Map<SicherungsArt, String> allgemein, Map<MandantCode, MandantArtefakte> mandanten) {
        public Inhalt {
            allgemein = Map.copyOf(allgemein);
            mandanten = Map.copyOf(mandanten);
        }
    }

    public static Inhalt lesen(Reader quelle) throws IOException {
        return lesen(quelle, false);
    }

    public static Map<MandantCode, MandantArtefakte> lesenBucket(Reader quelle) throws IOException {
        return lesen(quelle, true).mandanten();
    }

    private static Inhalt lesen(Reader quelle, boolean nurBucket) throws IOException {
        Map<SicherungsArt, String> allgemein = new EnumMap<>(SicherungsArt.class);
        Map<MandantCode, String> inventare = new LinkedHashMap<>();
        Map<MandantCode, TreeMap<Integer, String>> ketten = new LinkedHashMap<>();
        Set<String> dateinamen = new HashSet<>();
        int zeilennummer = 0;
        try (BufferedReader zeilen = new BufferedReader(quelle)) {
            String zeile;
            while ((zeile = zeilen.readLine()) != null) {
                int aktuelleZeile = ++zeilennummer;
                String[] felder = zeile.split("\t", -1);
                if (felder.length != 4 || !HASH.matcher(felder[3]).matches() || !dateinamen.add(felder[3])) {
                    throw ungueltig(aktuelleZeile);
                }
                SicherungsArt art = SicherungsArt.aus(felder[0]).orElseThrow(() -> ungueltig(aktuelleZeile));
                if (!art.mandantPflicht()) {
                    if (nurBucket || !felder[1].equals("-") || !felder[2].equals("-")
                            || allgemein.putIfAbsent(art, felder[3]) != null) {
                        throw ungueltig(aktuelleZeile);
                    }
                    continue;
                }
                MandantCode mandant;
                try {
                    mandant = new MandantCode(felder[1]);
                } catch (IllegalArgumentException e) {
                    throw ungueltig(aktuelleZeile);
                }
                if (art == SicherungsArt.INVENTAR) {
                    if (!felder[2].equals("-") || inventare.putIfAbsent(mandant, felder[3]) != null) {
                        throw ungueltig(aktuelleZeile);
                    }
                } else {
                    if (!POSITION.matcher(felder[2]).matches()) {
                        throw ungueltig(aktuelleZeile);
                    }
                    int position;
                    try {
                        position = Integer.parseInt(felder[2]);
                    } catch (NumberFormatException e) {
                        throw ungueltig(aktuelleZeile);
                    }
                    if (ketten.computeIfAbsent(mandant, ignoriert -> new TreeMap<>())
                            .putIfAbsent(position, felder[3]) != null) {
                        throw ungueltig(aktuelleZeile);
                    }
                }
            }
        }
        boolean unvollstaendigeAllgemeine = !nurBucket
                && !allgemein.keySet().containsAll(List.of(SicherungsArt.DB, SicherungsArt.KEYCLOAK,
                SicherungsArt.REALM, SicherungsArt.SCHLUESSEL));
        if (unvollstaendigeAllgemeine || inventare.isEmpty() || !inventare.keySet().equals(ketten.keySet())) {
            throw ungueltig();
        }
        Map<MandantCode, MandantArtefakte> mandanten = new LinkedHashMap<>();
        for (var eintrag : inventare.entrySet()) {
            TreeMap<Integer, String> kette = ketten.get(eintrag.getKey());
            List<String> bucket = new ArrayList<>();
            for (var teil : kette.entrySet()) {
                if (teil.getKey() != bucket.size()) {
                    throw ungueltig();
                }
                bucket.add(teil.getValue());
            }
            if (bucket.isEmpty()) {
                throw ungueltig();
            }
            mandanten.put(eintrag.getKey(), new MandantArtefakte(eintrag.getValue(), bucket));
        }
        return new Inhalt(allgemein, mandanten);
    }

    private static IllegalArgumentException ungueltig(int zeilennummer) {
        return new IllegalArgumentException("Der Restore-Index ist unvollständig oder ungültig (Zeile "
                + zeilennummer + ").");
    }

    private static IllegalArgumentException ungueltig() {
        return new IllegalArgumentException("Der Restore-Index ist unvollständig oder ungültig.");
    }
}
