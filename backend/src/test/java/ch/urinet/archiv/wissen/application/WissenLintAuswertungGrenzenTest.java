package ch.urinet.archiv.wissen.application;

import ch.urinet.archiv.ki.application.KiPort;
import ch.urinet.archiv.wissen.domain.Quelleneintrag;
import ch.urinet.archiv.wissen.domain.Seitentyp;
import ch.urinet.archiv.wissen.domain.WissensLint;
import ch.urinet.archiv.wissen.domain.WissensStufe;
import ch.urinet.archiv.wissen.domain.Wissensseite;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WissenLintAuswertungGrenzenTest {
    private static final UUID A = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID B = UUID.fromString("00000000-0000-0000-0000-000000000002");

    @Test
    void begrenztDieGesamttrefferAufHundert() {
        var genauHundert = WissenLintAuswertung.auswerten(paar(), kontext(),
                new KiPort.LintPaar(List.of(), List.of(), links(100, "Verwandt")));
        assertThat(genauHundert.befunde()).hasSize(100);
        assertThat(genauHundert.auftraege()).hasSize(100);

        assertThatThrownBy(() -> WissenLintAuswertung.auswerten(paar(), kontext(),
                new KiPort.LintPaar(List.of(), List.of(), links(101, "Verwandt"))))
                .isInstanceOf(IllegalArgumentException.class);

        var antwortUeberListenHinweg = new KiPort.LintPaar(widersprueche(50), List.of(),
                links(51, "Verwandt"));
        assertThatThrownBy(() -> WissenLintAuswertung.auswerten(paar(), kontext(), antwortUeberListenHinweg))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void begrenztAntworttexteAufZweitausendZeichenUndVerwirftLeereTexte() {
        var genauZweitausend = WissenLintAuswertung.auswerten(paar(), kontext(),
                new KiPort.LintPaar(List.of(), List.of(), List.of(link("x".repeat(2_000)))));
        assertThat(genauZweitausend.befunde()).hasSize(1);

        assertThatThrownBy(() -> WissenLintAuswertung.auswerten(paar(), kontext(),
                new KiPort.LintPaar(List.of(), List.of(), List.of(link("x".repeat(2_001))))))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WissenLintAuswertung.auswerten(paar(), kontext(),
                new KiPort.LintPaar(List.of(), List.of(), List.of(link("")))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void verwirftAntwortWennDerKontextNichtZumPaarPasst() {
        var vertauschterKontext = new WissenLintSpeichern.PaarKontext(
                seite(B, "b", "qb"), seite(A, "a", "qa"), WissensStufe.NORMAL, WissensStufe.NORMAL,
                WissensStufe.NORMAL);
        assertThatThrownBy(() -> WissenLintAuswertung.auswerten(paar(), vertauschterKontext,
                new KiPort.LintPaar(List.of(), List.of(), List.of())))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static WissensLint.Paar paar() {
        return new WissensLint.Paar(new WissensLint.PaarId(A, B), true, List.of(), null);
    }

    private static WissenLintSpeichern.PaarKontext kontext() {
        return new WissenLintSpeichern.PaarKontext(
                seite(A, "a", "qa"), seite(B, "b", "qb"), WissensStufe.NORMAL, WissensStufe.NORMAL,
                WissensStufe.NORMAL);
    }

    private static List<KiPort.LintLink> links(int anzahl, String text) {
        return IntStream.range(0, anzahl).mapToObj(ignored -> link(text)).toList();
    }

    private static List<KiPort.LintWiderspruch> widersprueche(int anzahl) {
        return IntStream.range(0, anzahl)
                .mapToObj(ignored -> new KiPort.LintWiderspruch(A.toString(), "qa", B.toString(), "qb", "Probe"))
                .toList();
    }

    private static KiPort.LintLink link(String text) {
        return new KiPort.LintLink(A.toString(), B.toString(), text);
    }

    private static Wissensseite seite(UUID id, String name, String schluessel) {
        return new Wissensseite(id, "konzepte/" + name, Seitentyp.KONZEPT, name, name, List.of(),
                Wissensseite.Status.AKTIV, null,
                List.of(new Quelleneintrag(schluessel, UUID.randomUUID(), 1, null, null, null)),
                Wissensseite.Vertraulichkeit.NORMAL, "Text [^" + schluessel + "]", 1, "probe", Instant.EPOCH,
                "probe", Instant.EPOCH, false, false, null);
    }
}
