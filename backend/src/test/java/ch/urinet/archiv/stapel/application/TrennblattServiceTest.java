package ch.urinet.archiv.stapel.application;

import ch.urinet.archiv.dokumentart.application.DokumentartVerwaltung;
import ch.urinet.archiv.dokumentart.domain.Aufbewahrungsregel;
import ch.urinet.archiv.dokumentart.domain.Dokumentart;
import ch.urinet.archiv.dokumentart.domain.Vertraulichkeit;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.stapel.domain.TrennblattCode;
import ch.urinet.archiv.stapel.domain.TrennblattSatz;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TrennblattServiceTest {

    private static final byte[] PDF = {1, 2, 3};

    @Test
    void fehlendeWuenscheWerdenAbgelehntOhnePdfZuErzeugen() {
        Pruefstand pruefstand = pruefstand(List.of());

        assertAnfrageUngueltig(pruefstand, null);
        assertAnfrageUngueltig(pruefstand, List.of());
    }

    @Test
    void einzelUndGesamtanzahlUeberGrenzenWerdenAbgelehntOhnePdfZuErzeugen() {
        Pruefstand pruefstand = pruefstand(List.of());

        assertAnfrageUngueltig(pruefstand, List.of(new TrennblattService.Wunsch(
                TrennblattCode.Typ.TRENN, null, null, 0)));
        assertAnfrageUngueltig(pruefstand, List.of(new TrennblattService.Wunsch(
                TrennblattCode.Typ.TRENN, null, null, TrennblattService.MAX_BLAETTER + 1)));
        assertAnfrageUngueltig(pruefstand, List.of(
                new TrennblattService.Wunsch(TrennblattCode.Typ.TRENN, null, null, 60),
                new TrennblattService.Wunsch(TrennblattCode.Typ.TRENN, null, null, 41)));
    }

    @Test
    void genauHundertWuenscheGehenInReihenfolgeUndMitMengenAnDenPdfPort() {
        Dokumentart quittung = dokumentart("QUITTUNG", "Quittung / Spesen", true);
        Pruefstand pruefstand = pruefstand(List.of(quittung));
        List<TrennblattService.Wunsch> wuensche = List.of(
                new TrennblattService.Wunsch(TrennblattCode.Typ.ORDNER, null, "Ablage 2026", 40),
                new TrennblattService.Wunsch(TrennblattCode.Typ.TRENN, "QUITTUNG", null, 60));

        assertThat(pruefstand.service().erzeugen(wuensche)).isSameAs(PDF);

        assertThat(pruefstand.pdf().aufgerufen).isEqualTo(1);
        assertThat(pruefstand.pdf().saetze).containsExactly(
                new TrennblattSatz(TrennblattCode.ordner("Ablage 2026"), "Ablage 2026", 40),
                new TrennblattSatz(TrennblattCode.trenn("QUITTUNG"), "Quittung / Spesen", 60));
    }

    @Test
    void titelAmTrennblattWirdAbgelehntOhnePdfZuErzeugen() {
        Pruefstand pruefstand = pruefstand(List.of(dokumentart("QUITTUNG", "Quittung", true)));

        assertAnfrageUngueltig(pruefstand, List.of(new TrennblattService.Wunsch(
                TrennblattCode.Typ.TRENN, null, "Ablage", 1)));
    }

    @Test
    void artAmOrdnerdeckblattWirdAbgelehntOhnePdfZuErzeugen() {
        Pruefstand pruefstand = pruefstand(List.of(dokumentart("QUITTUNG", "Quittung", true)));

        assertAnfrageUngueltig(pruefstand, List.of(new TrennblattService.Wunsch(
                TrennblattCode.Typ.ORDNER, "QUITTUNG", "Ablage", 1)));
    }

    @Test
    void inaktiveDokumentartWirdAbgelehntOhnePdfZuErzeugen() {
        Pruefstand pruefstand = pruefstand(List.of(dokumentart("QUITTUNG", "Quittung", false)));

        assertAnfrageUngueltig(pruefstand, List.of(new TrennblattService.Wunsch(
                TrennblattCode.Typ.TRENN, "QUITTUNG", null, 1)));
    }

    private static void assertAnfrageUngueltig(Pruefstand pruefstand,
                                                List<TrennblattService.Wunsch> wuensche) {
        assertThatThrownBy(() -> pruefstand.service().erzeugen(wuensche))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.ANFRAGE_UNGUELTIG));
        assertThat(pruefstand.pdf().aufgerufen).isZero();
    }

    private static Pruefstand pruefstand(List<Dokumentart> arten) {
        PdfAufnahme pdf = new PdfAufnahme();
        return new Pruefstand(new TrennblattService(new DokumentartVerwaltungFake(arten), pdf), pdf);
    }

    private static Dokumentart dokumentart(String code, String name, boolean aktiv) {
        return new Dokumentart(code, name, null, List.of(), List.of(), Dokumentart.OHNE_ZUSATZ,
                Vertraulichkeit.NORMAL, Aufbewahrungsregel.UNBEFRISTET, false, aktiv);
    }

    private record Pruefstand(TrennblattService service, PdfAufnahme pdf) {
    }

    private static final class DokumentartVerwaltungFake extends DokumentartVerwaltung {
        private final List<Dokumentart> arten;

        private DokumentartVerwaltungFake(List<Dokumentart> arten) {
            super(null, null, null, null, null, null);
            this.arten = List.copyOf(arten);
        }

        @Override
        public List<Dokumentart> alle() {
            return arten;
        }
    }

    private static final class PdfAufnahme implements TrennblattPdfPort {
        private int aufgerufen;
        private List<TrennblattSatz> saetze = List.of();

        @Override
        public byte[] erzeugen(List<TrennblattSatz> saetze) {
            aufgerufen++;
            this.saetze = List.copyOf(saetze);
            return PDF;
        }

        @Override
        public boolean darstellbar(String text) {
            return true;
        }
    }
}
