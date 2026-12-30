package ch.urinet.archiv.sicherung.application;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherung.domain.SicherungsArt;
import org.junit.jupiter.api.Test;

import java.io.StringReader;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RestoreIndexTest {

    private static String hash(char zeichen) {
        return String.valueOf(zeichen).repeat(64);
    }

    private static String gueltig() {
        return "db\t-\t-\t" + hash('a') + "\n"
                + "keycloak\t-\t-\t" + hash('b') + "\n"
                + "realm\t-\t-\t" + hash('c') + "\n"
                + "schluessel\t-\t-\t" + hash('d') + "\n"
                + "inventar\tprobe\t-\t" + hash('e') + "\n"
                + "bucket\tprobe\t1\t" + hash('f') + "\n"
                + "bucket\tprobe\t0\t" + hash('0') + "\n";
    }

    @Test
    void liestArtefakteUndSortiertDieLueckenloseKette() throws Exception {
        var index = RestoreIndex.lesen(new StringReader(gueltig()
                + "inventar\tzweiter\t-\t" + hash('1') + "\n"
                + "bucket\tzweiter\t0\t" + hash('2') + "\n"));

        assertThat(index.allgemein()).containsEntry(SicherungsArt.DB, hash('a'));
        assertThat(index.mandanten().get(new MandantCode("probe")))
                .isEqualTo(new RestoreIndex.MandantArtefakte(hash('e'), List.of(hash('0'), hash('f'))));
        assertThat(index.mandanten().get(new MandantCode("zweiter")))
                .isEqualTo(new RestoreIndex.MandantArtefakte(hash('1'), List.of(hash('2'))));
    }

    @Test
    void lehntFehlendeDoppelteOderUngueltigeArtefakteAb() {
        List<String> ungueltig = List.of(
                gueltig().replace("realm\t-\t-\t" + hash('c') + "\n", ""),
                gueltig().replace("bucket\tprobe\t1\t", "bucket\tprobe\t2\t"),
                gueltig().replace("inventar\tprobe\t-\t", "inventar\t../probe\t-\t"),
                gueltig().replace(hash('f'), "../datei"),
                gueltig().replace(hash('f'), hash('e')),
                gueltig() + "db\t-\t-\t" + hash('1') + "\n",
                gueltig() + "bucket\tprobe\t0\t" + hash('1') + "\n",
                gueltig().replace("bucket\tprobe\t1\t", "bucket\tprobe\t01\t"),
                gueltig().replace("keycloak\t-\t-\t", "keycloak\tprobe\t-\t"),
                gueltig() + "\n");
        for (String index : ungueltig) {
            assertThatThrownBy(() -> RestoreIndex.lesen(new StringReader(index)))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Der Restore-Index ist unvollständig oder ungültig");
        }
        assertThatThrownBy(() -> RestoreIndex.lesen(new StringReader(gueltig() + "\n")))
                .hasMessageContaining("(Zeile 8).");
    }

    @Test
    void liestBucketAuswahlOhneAllgemeineArtefakte() throws Exception {
        var index = RestoreIndex.lesenBucket(new StringReader(
                "inventar\tprobe\t-\t" + hash('e') + "\n"
                        + "bucket\tprobe\t0\t" + hash('f') + "\n"));

        assertThat(index).containsOnlyKeys(new MandantCode("probe"));
        assertThat(index.get(new MandantCode("probe")))
                .isEqualTo(new RestoreIndex.MandantArtefakte(hash('e'), List.of(hash('f'))));
    }

    @Test
    void bucketAuswahlLehntAndereArtefakteUndLueckenAb() {
        for (String quelle : List.of(
                "db\t-\t-\t" + hash('a') + "\n",
                "inventar\tprobe\t-\t" + hash('e') + "\n",
                "inventar\tprobe\t-\t" + hash('e') + "\nbucket\tprobe\t1\t" + hash('f') + "\n",
                "inventar\tprobe\t-\t" + hash('e') + "\nbucket\tprobe\t0\t" + hash('e') + "\n")) {
            assertThatThrownBy(() -> RestoreIndex.lesenBucket(new StringReader(quelle)))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Der Restore-Index ist unvollständig oder ungültig");
        }
    }

    @Test
    void vollstaendigerIndexOhneMandantenWirdAbgelehnt() {
        String nurAllgemein = "db\t-\t-\t" + hash('a') + "\n"
                + "keycloak\t-\t-\t" + hash('b') + "\n"
                + "realm\t-\t-\t" + hash('c') + "\n"
                + "schluessel\t-\t-\t" + hash('d') + "\n";

        assertThatThrownBy(() -> RestoreIndex.lesen(new StringReader(nurAllgemein)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RestoreIndex.lesenBucket(new StringReader("")))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
