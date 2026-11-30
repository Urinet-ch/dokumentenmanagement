package ch.urinet.archiv.stapel.domain;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static ch.urinet.archiv.stapel.domain.StapelEntscheid.Stand.ARCHIVIERT;
import static ch.urinet.archiv.stapel.domain.StapelEntscheid.Stand.OFFEN;
import static ch.urinet.archiv.stapel.domain.StapelEntscheid.Stand.VERWORFEN;
import static org.assertj.core.api.Assertions.assertThat;

/** Entscheid über das Stapel-Original (Spec 09, Req 5.3 bis 5.5). Nur synthetische Daten. */
class StapelEntscheidTest {

    private static final LocalDate FRUEH = LocalDate.of(2036, 12, 31);
    private static final LocalDate SPAET = LocalDate.of(2037, 12, 31);

    @Test
    void ohneDokumentBleibtOffen() {
        assertThat(StapelEntscheid.entscheiden(List.of())).isInstanceOf(StapelEntscheid.Offen.class);
    }

    @Test
    void einNichtEntschiedenesDokumentHaeltDasOriginalImEingang() {
        assertThat(StapelEntscheid.entscheiden(List.of(dok(ARCHIVIERT, true, SPAET), dok(OFFEN, true, null))))
                .isInstanceOf(StapelEntscheid.Offen.class);
        assertThat(StapelEntscheid.entscheiden(List.of(dok(VERWORFEN, true, SPAET), dok(OFFEN, true, null))))
                .isInstanceOf(StapelEntscheid.Offen.class);
    }

    @Test
    void alleVerworfenLoeschtDasOriginal() {
        assertThat(StapelEntscheid.entscheiden(List.of(dok(VERWORFEN, true, null), dok(VERWORFEN, false, null))))
                .isInstanceOf(StapelEntscheid.Verwerfen.class);
    }

    @Test
    void sperreBisZumSpaetestenDatumDerDokumenteMitGesetzlicherPflicht() {
        var ergebnis = StapelEntscheid.entscheiden(List.of(dok(ARCHIVIERT, true, FRUEH), dok(ARCHIVIERT, true, SPAET),
                dok(ARCHIVIERT, false, LocalDate.of(2099, 1, 1)), dok(VERWORFEN, true, null)));

        assertThat(ergebnis).isEqualTo(new StapelEntscheid.Archivieren(true, SPAET));
    }

    @Test
    void einUnbefristetesDokumentMitPflichtSperrtUnbefristet() {
        var ergebnis = StapelEntscheid.entscheiden(List.of(dok(ARCHIVIERT, true, SPAET), dok(ARCHIVIERT, true, null)));

        assertThat(ergebnis).isEqualTo(new StapelEntscheid.Archivieren(true, null));
    }

    @Test
    void ohneGesetzlichePflichtKeineSperre() {
        var ergebnis = StapelEntscheid.entscheiden(List.of(dok(ARCHIVIERT, false, FRUEH), dok(ARCHIVIERT, false, SPAET),
                dok(VERWORFEN, true, null)));

        assertThat(ergebnis).isEqualTo(new StapelEntscheid.Archivieren(false, SPAET));
    }

    @Test
    void verworfeneDokumenteMitPflichtZaehlenNichtFuerDieSperre() {
        var ergebnis = StapelEntscheid.entscheiden(List.of(dok(ARCHIVIERT, false, FRUEH), dok(VERWORFEN, true, SPAET)));

        assertThat(ergebnis).isEqualTo(new StapelEntscheid.Archivieren(false, FRUEH));
    }

    private static StapelEntscheid.Dokument dok(StapelEntscheid.Stand status, boolean pflicht, LocalDate bis) {
        return new StapelEntscheid.Dokument(UUID.randomUUID(), status, pflicht, bis);
    }
}
