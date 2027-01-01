package ch.urinet.archiv.dokument.application;

import org.junit.jupiter.api.Test;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class VolltextNfcNachberechnenTest {

    @Test
    void prueflaufAendertNichtsUndSchreiblaufIstWiederholbar() {
        Speicher speicher = new Speicher();
        speicher.metadatenAbweichungen = new VolltextNfcPort.MetadatenAbweichungen(1, 2, 3);
        String zerlegt = Normalizer.normalize("Überprüfung", Normalizer.Form.NFD);
        speicher.texte.put(id(1), zerlegt);
        speicher.texte.put(id(2), "Überprüfung");
        VolltextNfcNachberechnen lauf = new VolltextNfcNachberechnen(speicher);

        assertThat(lauf.ausfuehren(false))
                .isEqualTo(new VolltextNfcNachberechnen.Ergebnis(2, 1, 0,
                        new VolltextNfcPort.MetadatenAbweichungen(1, 2, 3)));
        assertThat(speicher.texte.get(id(1))).isEqualTo(zerlegt);

        assertThat(lauf.ausfuehren(true))
                .isEqualTo(new VolltextNfcNachberechnen.Ergebnis(2, 1, 1,
                        new VolltextNfcPort.MetadatenAbweichungen(1, 2, 3)));
        assertThat(speicher.texte.get(id(1))).isEqualTo("Überprüfung");
        assertThat(speicher.texte.get(id(2))).isEqualTo("Überprüfung");

        assertThat(lauf.ausfuehren(true))
                .isEqualTo(new VolltextNfcNachberechnen.Ergebnis(2, 0, 0,
                        new VolltextNfcPort.MetadatenAbweichungen(1, 2, 3)));
    }

    @Test
    void nachAbbruchKannDerLaufOhneDoppelteAenderungFortgesetztWerden() {
        Speicher speicher = new Speicher();
        for (int nummer = 1; nummer <= VolltextNfcNachberechnen.BATCH_GROESSE + 1; nummer++) {
            speicher.texte.put(id(nummer), Normalizer.normalize("Text ü " + nummer, Normalizer.Form.NFD));
        }
        speicher.beimZweitenBatchAbbrechen = true;
        VolltextNfcNachberechnen lauf = new VolltextNfcNachberechnen(speicher);

        assertThatThrownBy(() -> lauf.ausfuehren(true)).isInstanceOf(IllegalStateException.class);
        assertThat(speicher.normalisierteAnzahl()).isEqualTo(VolltextNfcNachberechnen.BATCH_GROESSE);

        speicher.beimZweitenBatchAbbrechen = false;
        assertThat(lauf.ausfuehren(true))
                .isEqualTo(new VolltextNfcNachberechnen.Ergebnis(101, 1, 1,
                        new VolltextNfcPort.MetadatenAbweichungen(0, 0, 0)));
        assertThat(speicher.normalisierteAnzahl()).isEqualTo(101);
    }

    private static UUID id(int nummer) {
        return new UUID(0, nummer);
    }

    private static final class Speicher implements VolltextNfcPort {
        private final Map<UUID, String> texte = new LinkedHashMap<>();
        private MetadatenAbweichungen metadatenAbweichungen = new MetadatenAbweichungen(0, 0, 0);
        private boolean beimZweitenBatchAbbrechen;
        private int batches;

        @Override
        public List<Kandidat> kandidaten(UUID nachId, int limit) {
            return texte.entrySet().stream()
                    .filter(e -> nachId == null || e.getKey().compareTo(nachId) > 0)
                    .sorted(Map.Entry.comparingByKey(Comparator.naturalOrder()))
                    .limit(limit)
                    .map(e -> new Kandidat(e.getKey(), e.getValue()))
                    .toList();
        }

        @Override
        public int normalisieren(List<Aenderung> aenderungen) {
            if (beimZweitenBatchAbbrechen && ++batches == 2) {
                throw new IllegalStateException("synthetischer Abbruch");
            }
            int anzahl = 0;
            for (Aenderung aenderung : aenderungen) {
                if (aenderung.vorher().equals(texte.get(aenderung.id()))) {
                    texte.put(aenderung.id(), aenderung.nachher());
                    anzahl++;
                }
            }
            return anzahl;
        }

        @Override
        public MetadatenAbweichungen metadatenAbweichungen() {
            return metadatenAbweichungen;
        }

        private long normalisierteAnzahl() {
            return texte.values().stream().filter(t -> Normalizer.isNormalized(t, Normalizer.Form.NFC)).count();
        }
    }
}
