package ch.urinet.archiv.sicherheit.domain;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Sichtregel je Rolle aus der Rechtematrix (A2–A5, A7; Req 2.3, 2.8–2.10, 2.21, 2.24). */
class SichtregelTest {

    @Test
    void inhaberUndGeschaeftsstelleSehenAlles() {
        for (Rolle rolle : new Rolle[] {Rolle.INHABER, Rolle.GESCHAEFTSSTELLE}) {
            Sichtregel regel = Sichtregel.fuer(new Benutzer("b", rolle));
            assertThat(regel.unbestaetigt()).as(rolle.name()).isEqualTo(Sichtregel.Unbestaetigt.ALLE);
            assertThat(regel.uneingeschraenkt()).as(rolle.name()).isTrue();
            assertThat(regel.eingangskorbNurErfasste()).as(rolle.name()).isFalse();
        }
    }

    @Test
    void mitarbeiterSiehtNormalEigenePersonalUndUnbestaetigtNurSelbstErfasste() {
        Sichtregel regel = Sichtregel.fuer(new Benutzer("joel", Rolle.MITARBEITER));
        assertThat(regel).isEqualTo(new Sichtregel("joel", Sichtregel.Unbestaetigt.ERFASSTE, true, false,
                Sichtregel.Personal.NUR_EIGENE, true));
        assertThat(regel.uneingeschraenkt()).isFalse();
    }

    @Test
    void treuhaenderLiestAlleBestaetigtenAberKeineUnbestaetigten() {
        Sichtregel regel = Sichtregel.fuer(new Benutzer("t", Rolle.TREUHAENDER));
        assertThat(regel).isEqualTo(new Sichtregel("t", Sichtregel.Unbestaetigt.KEINE, true, true,
                Sichtregel.Personal.ALLE, false, null, true));
        assertThat(regel.uneingeschraenkt()).isFalse();
        assertThat(regel.jahresfreigabeDokumente()).isTrue();
    }

    @Test
    void jahresfreigabeSchraenktAuchSonstUmfassendeSichtEin() {
        Sichtregel regel = new Sichtregel("t", Sichtregel.Unbestaetigt.ALLE, true, true,
                Sichtregel.Personal.ALLE, false, null, true);

        assertThat(regel.uneingeschraenkt()).isFalse();
    }

    @Test
    void webseitenSichtSiehtNurNormalBestaetigtMitDenStufenOhneEingangskorb() {
        Sichtregel regel = Sichtregel.fuerWebseite(
                new Sichtregel.Webseite(List.of("oeffentlich", "mitglieder"), null, null));
        assertThat(regel.webseite().stufen()).containsExactly("oeffentlich", "mitglieder");
        assertThat(regel.normal()).isTrue();
        assertThat(regel.intern()).isFalse();
        assertThat(regel.personal()).isEqualTo(Sichtregel.Personal.KEINE);
        assertThat(regel.unbestaetigt()).isEqualTo(Sichtregel.Unbestaetigt.KEINE);
        assertThat(regel.uneingeschraenkt()).isFalse();
    }

    @Test
    void webseitenStufenSindEineUnveraenderlicheKopie() {
        List<String> stufen = new ArrayList<>(List.of("oeffentlich", "mitglieder"));
        Sichtregel.Webseite webseite = new Sichtregel.Webseite(stufen, null, null);

        stufen.add("vorstand");

        assertThat(webseite.stufen()).containsExactly("oeffentlich", "mitglieder");
        assertThatThrownBy(() -> webseite.stufen().add("vorstand"))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void leseUndErfassungssichtSindGetrennt() {
        Sichtregel lesen = Sichtregel.fuerWebseite(
                new Sichtregel.Webseite(List.of("oeffentlich"), null, null));
        Sichtregel erfassen = Sichtregel.fuerWebseitenErfassung("web-a");

        assertThat(lesen.webseite()).isNotNull();
        assertThat(lesen.erfassung()).isNull();
        assertThat(lesen.unbestaetigt()).isEqualTo(Sichtregel.Unbestaetigt.KEINE);
        assertThat(erfassen.webseite()).isNull();
        assertThat(erfassen.erfassung()).isEqualTo(new Sichtregel.Erfassung("web-a"));
        assertThat(erfassen.unbestaetigt()).isEqualTo(Sichtregel.Unbestaetigt.ALLE);
        assertThatThrownBy(() -> new Sichtregel("webseite", Sichtregel.Unbestaetigt.KEINE, true, false,
                Sichtregel.Personal.KEINE, false, lesen.webseite(), false, erfassen.erfassung()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void webseitenSichtenMitLeerenEingabenSindVerboten() {
        assertThatThrownBy(() -> new Sichtregel.Webseite(List.of(), null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Sichtregel.fuerWebseitenErfassung(""))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void appSichtHatKeinenFestenFilter() {
        assertThat(new Sichtregel("t", Sichtregel.Unbestaetigt.ALLE, true, true, Sichtregel.Personal.ALLE, false)
                .webseite()).isNull();
    }

    @Test
    void erfassungssichtTraegtDieVerifizierteWebseite() {
        Sichtregel regel = Sichtregel.fuerWebseitenErfassung("web-a");

        assertThat(regel.erfassung().webseite()).isEqualTo("web-a");
        assertThat(regel.webseite()).isNull();
        assertThat(regel.uneingeschraenkt()).isFalse();
    }
}
