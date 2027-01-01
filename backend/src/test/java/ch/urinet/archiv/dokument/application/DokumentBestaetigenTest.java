package ch.urinet.archiv.dokument.application;

import ch.urinet.archiv.dokument.application.DokumentStatusPort.Stand;
import ch.urinet.archiv.dokument.domain.DokumentStatus;
import ch.urinet.archiv.dokumentart.domain.AufbewahrungAb;
import ch.urinet.archiv.dokumentart.domain.Aufbewahrungsregel;
import ch.urinet.archiv.dokumentart.domain.Dokumentart;
import ch.urinet.archiv.dokumentart.domain.Vertraulichkeit;
import ch.urinet.archiv.gemeinsam.domain.PflichtfelderFehlen;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/** Pflichtfelder beim Bestätigen (Req 8.3, 2.22), ohne Quarkus. */
class DokumentBestaetigenTest {

    private static final Dokumentart ART = new Dokumentart("SPENDE", "Spende", null, List.of("finanz", "frei"),
            List.of("titel", "datum", "vertraulichkeit", "betrag", "waehrung", "zusatz.zweck"), Dokumentart.OHNE_ZUSATZ,
            Vertraulichkeit.INTERN, new Aufbewahrungsregel(10, AufbewahrungAb.GESCHAEFTSJAHR), true, true);

    @Test
    void prueftErstDenAuftragUndDanachDenInzwischenGespeichertenTreffer() {
        List<String> aufrufe = new ArrayList<>();
        DublettenRepository dubletten = (DublettenRepository) Proxy.newProxyInstance(
                DublettenRepository.class.getClassLoader(), new Class<?>[]{DublettenRepository.class},
                (proxy, methode, args) -> {
                    aufrufe.add(methode.getName());
                    return switch (methode.getName()) {
                        case "pruefungAusstehend" -> false;
                        case "sichereDubletteOffen" -> true;
                        default -> throw new AssertionError(methode.getName());
                    };
                });
        var service = new DokumentBestaetigen(null, dubletten, null, null, null, null, null, null, null, null,
                null, null, null, null);
        FachFehler fehler = catchThrowableOfType(FachFehler.class,
                () -> service.dublettenPruefen(UUID.randomUUID(), "urinet"));
        assertThat(fehler.code()).isEqualTo(Fehlercode.DUBLETTE_OFFEN);
        assertThat(aufrufe).containsExactly("pruefungAusstehend", "sichereDubletteOffen");
    }

    @Test
    void nenntAlleFehlendenFelderInDerReihenfolgeDerArt() {
        PflichtfelderFehlen fehler = catchThrowableOfType(PflichtfelderFehlen.class,
                () -> DokumentBestaetigen.pflichtfelderPruefen(ART, bestaetigung("  ", null), stand(Set.of())));
        assertThat(fehler.felder()).containsExactly("titel", "betrag", "zusatz.zweck");
    }

    @Test
    void vollstaendigOhneVertraulichkeitIstGueltig() {
        assertThatCode(() -> DokumentBestaetigen.pflichtfelderPruefen(ART,
                bestaetigung("Spende Probe", new BigDecimal("10.00")), stand(Set.of("zweck"))))
                .doesNotThrowAnyException();
    }

    @Test
    void prueftTextlaengenVorDerBestaetigung() {
        assertThatCode(() -> DokumentBestaetigen.textlaengenPruefen(
                "x".repeat(Bestaetigung.TITEL_MAX), "x".repeat(Bestaetigung.PARTNER_MAX),
                List.of("x".repeat(Bestaetigung.TAG_MAX))))
                .doesNotThrowAnyException();
        assertThatCode(() -> DokumentBestaetigen.textlaengenPruefen("Titel", null,
                java.util.Collections.nCopies(Bestaetigung.TAGS_MAX, "tag")))
                .doesNotThrowAnyException();

        assertThat(catchThrowableOfType(FachFehler.class,
                () -> DokumentBestaetigen.textlaengenPruefen(
                        "x".repeat(Bestaetigung.TITEL_MAX + 1), null, List.of())).code())
                .isEqualTo(Fehlercode.METADATEN_ZU_LANG);
        assertThat(catchThrowableOfType(FachFehler.class,
                () -> DokumentBestaetigen.textlaengenPruefen("Titel",
                        "x".repeat(Bestaetigung.PARTNER_MAX + 1), List.of())).code())
                .isEqualTo(Fehlercode.METADATEN_ZU_LANG);
        assertThat(catchThrowableOfType(FachFehler.class,
                () -> DokumentBestaetigen.textlaengenPruefen("Titel", null,
                        java.util.Collections.nCopies(Bestaetigung.TAGS_MAX + 1, "x"))).code())
                .isEqualTo(Fehlercode.METADATEN_ZU_LANG);
        assertThatThrownBy(() -> DokumentBestaetigen.textlaengenPruefen("Titel", null,
                List.of("x".repeat(Bestaetigung.TAG_MAX + 1))))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.METADATEN_ZU_LANG));
    }

    private static Bestaetigung bestaetigung(String titel, BigDecimal betrag) {
        return new Bestaetigung("SPENDE", titel, LocalDate.of(2026, 3, 10), null, null, null, null, null, null, null,
                null, betrag, "CHF", null, null, null, null, null, null, null, false, false);
    }

    @Test
    void bestandOhneFristfeldWirdBestaetigtAberGeneratorVerlangtEsWeiterhin() {
        var art = new Dokumentart("PROBE_FRIST", "Probe", null, List.of("frei"), List.of("titel", "zusatz.sitzung"),
                Dokumentart.OHNE_ZUSATZ, Vertraulichkeit.NORMAL,
                new Aufbewahrungsregel(10, AufbewahrungAb.FELD, "sitzung"), true, true);
        assertThatCode(() -> DokumentBestaetigen.pflichtfelderPruefen(art,
                bestaetigung("Probe", null), stand(Set.of()))).doesNotThrowAnyException();
        assertThat(DokumentBestaetigen.fehlendePflichtfelder(art, bestaetigung("Probe", null), Set.of()))
                .containsExactly("zusatz.sitzung");
    }

    @Test
    void ungueltigeRichtungWirdAbgelehnt() {
        assertUngueltig(bestaetigungMitWerten(null, "UNBEKANNT", null, null));
    }

    @Test
    void ungueltigeWaehrungWirdAbgelehnt() {
        assertUngueltig(bestaetigungMitWerten(null, null, null, "CH1"));
    }

    @Test
    void geschaeftsjahrMussInnerhalbDerGrenzenLiegen() {
        assertUngueltig(bestaetigungMitWerten(1899, null, null, null));
        assertUngueltig(bestaetigungMitWerten(3000, null, null, null));
        assertThatCode(() -> DokumentBestaetigen.werte(bestaetigungMitWerten(1900, null, null, null)))
                .doesNotThrowAnyException();
        assertThatCode(() -> DokumentBestaetigen.werte(bestaetigungMitWerten(2999, null, null, null)))
                .doesNotThrowAnyException();
    }

    @Test
    void betragEntsprichtNumeric12_2() {
        assertThatCode(() -> DokumentBestaetigen.werte(bestaetigungMitWerten(null, null,
                new BigDecimal(Bestaetigung.BETRAG_MIN), null))).doesNotThrowAnyException();
        assertThatCode(() -> DokumentBestaetigen.werte(bestaetigungMitWerten(null, null,
                new BigDecimal(Bestaetigung.BETRAG_MAX), null))).doesNotThrowAnyException();
        assertUngueltig(bestaetigungMitWerten(null, null, new BigDecimal("-10000000000.00"), null));
        assertUngueltig(bestaetigungMitWerten(null, null, new BigDecimal("10000000000.00"), null));
        assertUngueltig(bestaetigungMitWerten(null, null, new BigDecimal("0.001"), null));
    }

    private static void assertUngueltig(Bestaetigung eingabe) {
        assertThatThrownBy(() -> DokumentBestaetigen.werte(eingabe))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.ANFRAGE_UNGUELTIG));
    }

    private static Bestaetigung bestaetigungMitWerten(Integer geschaeftsjahr, String richtung, BigDecimal betrag,
                                                       String waehrung) {
        return new Bestaetigung("SPENDE", "Probe", LocalDate.of(2026, 3, 10), null, null, List.of(), "NORMAL",
                null, geschaeftsjahr, null, richtung, betrag, waehrung, null, null, null, null, null, null, null,
                false, false);
    }

    private static Stand stand(Set<String> zusatz) {
        return new Stand(UUID.randomUUID(), DokumentStatus.EINGANGSKORB, 1, Instant.now(), false, zusatz, List.of());
    }
}
