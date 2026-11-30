package ch.urinet.archiv.dokument.application;

import ch.urinet.archiv.dokument.application.DublettenRepository.BelegnummerAlias;
import ch.urinet.archiv.dokument.application.DublettenRepository.Dokument;
import ch.urinet.archiv.dokument.application.DublettenRepository.Dublette;
import ch.urinet.archiv.dokument.domain.DubletteAktion;
import ch.urinet.archiv.dokument.domain.DubletteStufe;
import ch.urinet.archiv.dokument.domain.DublettenVorschlag;
import ch.urinet.archiv.dokument.domain.DokumentStatus;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class DublettenPruefungTest {

    @Test
    void gleicheArtBelegnummerUndAliasErgebenSichereDublette() {
        FakeRepository repository = new FakeRepository(
                dokument("AUSGANGSRECHNUNG", "ALT-003", null, null, null, null),
                dokument("AUSGANGSRECHNUNG", "R2026-003", null, null, null, null));
        repository.aliasse.put("ALT-003", "R2026-003");

        new DublettenPruefung(repository).pruefen(repository.aktuell.id());

        assertThat(repository.treffer).singleElement().satisfies(t ->
                assertThat(t.stufe()).isEqualTo(DubletteStufe.SICHER));
    }

    @Test
    void gleicherPartnerDatumBetragUndWaehrungErgebenWahrscheinlicheDublette() {
        UUID partner = UUID.randomUUID();
        FakeRepository repository = new FakeRepository(
                dokument(null, null, partner, LocalDate.parse("2026-03-10"), new BigDecimal("100.00"), "CHF"),
                dokument(null, null, partner, LocalDate.parse("2026-03-10"), new BigDecimal("100"), "CHF"));

        new DublettenPruefung(repository).pruefen(repository.aktuell.id());

        assertThat(repository.treffer).singleElement().satisfies(t ->
                assertThat(t.stufe()).isEqualTo(DubletteStufe.WAHRSCHEINLICH));
    }

    @Test
    void aehnlicherVolltextDerselbenArtErgibtMoeglicheDublette() {
        String text = ("synthetischer beleg mit ausreichend vielen worten für den ähnlichkeitstest ").repeat(8);
        FakeRepository repository = new FakeRepository(
                dokument("LIEFERANTENBELEG", null, null, null, null, null, text),
                dokument("LIEFERANTENBELEG", null, null, null, null, null, text));

        new DublettenPruefung(repository).pruefen(repository.aktuell.id());

        assertThat(repository.treffer).singleElement().satisfies(t ->
                assertThat(t.stufe()).isEqualTo(DubletteStufe.MOEGLICH));
    }

    @Test
    void fehlendeBetraegeSindKeineWahrscheinlicheDublette() {
        UUID partner = UUID.randomUUID();
        FakeRepository repository = new FakeRepository(
                dokument(null, null, partner, LocalDate.parse("2026-03-10"), null, "CHF"),
                dokument(null, null, partner, LocalDate.parse("2026-03-10"), null, "CHF"));

        new DublettenPruefung(repository).pruefen(repository.aktuell.id());

        assertThat(repository.treffer).isEmpty();
    }

    @Test
    void quelleMitBesseremRangSchlaegtHauptfassungswechselVor() {
        assertThat(DublettenVorschlag.ausQuellen("GENERATOR", "SCAN"))
                .isEqualTo(DubletteAktion.HAUPTFASSUNG_WECHSELN);
        assertThat(DublettenVorschlag.ausQuellen("EMAIL", "GENERATOR")).isEqualTo(DubletteAktion.FASSUNG);
        assertThat(DublettenVorschlag.ausQuellen("DRIVE", "UPLOAD")).isEqualTo(DubletteAktion.FASSUNG);
        assertThat(DublettenVorschlag.ausQuellen("UNBEKANNT", "SCAN")).isEqualTo(DubletteAktion.FASSUNG);
    }

    private static Dokument dokument(String art, String belegnummer, UUID partner, LocalDate datum,
                                     BigDecimal betrag, String waehrung) {
        return dokument(art, belegnummer, partner, datum, betrag, waehrung, null);
    }

    private static Dokument dokument(String art, String belegnummer, UUID partner, LocalDate datum,
                                     BigDecimal betrag, String waehrung, String volltext) {
        return new Dokument(UUID.randomUUID(), art, belegnummer, partner, datum, betrag, waehrung, "UPLOAD",
                volltext, null, DokumentStatus.EINGANGSKORB, 1, true);
    }

    private static final class FakeRepository implements DublettenRepository {

        private final Dokument aktuell;
        private final Dokument kandidat;
        private final List<Dublette> treffer = new ArrayList<>();
        private final java.util.Map<String, String> aliasse = new java.util.HashMap<>();

        private FakeRepository(Dokument aktuell, Dokument kandidat) {
            this.aktuell = aktuell;
            this.kandidat = kandidat;
        }

        @Override
        public Optional<Dokument> dokument(UUID id) {
            return aktuell.id().equals(id) ? Optional.of(aktuell) : Optional.of(kandidat);
        }

        @Override
        public Optional<Dokument> hauptfassung(UUID id) {
            return Optional.of(kandidat);
        }

        @Override
        public List<Dokument> kandidaten(UUID dokumentId) {
            return List.of(kandidat);
        }

        @Override
        public String belegnummerAufloesen(String art, String belegnummer) {
            return aliasse.getOrDefault(belegnummer, belegnummer);
        }

        @Override
        public List<BelegnummerAlias> belegnummerAliasse(Optional<String> art) {
            return List.of();
        }

        @Override
        public void belegnummerAliasSetzen(String art, String alias, String belegnummer, String benutzer) {
        }

        @Override
        public void belegnummerAliasEntfernen(String art, String alias) {
        }

        @Override
        public void textSimhashSetzen(UUID id, long hash) {
        }

        @Override
        public void dubletteAnlegen(UUID dokumentId, UUID kandidatId, DubletteStufe stufe, String regel) {
            treffer.add(new Dublette(UUID.randomUUID(), dokumentId, kandidatId, stufe, regel, "OFFEN", null,
                    null, null, null));
        }

        @Override
        public boolean sichereDubletteOffen(UUID dokumentId) {
            return false;
        }

        @Override
        public boolean pruefungAusstehend(UUID dokumentId, String mandant) {
            return false;
        }

        @Override
        public List<Dublette> offeneFuerDokument(UUID dokumentId) {
            return List.of();
        }

        @Override
        public List<Beziehung> beziehungen(UUID dokumentId) {
            return List.of();
        }

        @Override
        public Optional<Dublette> dublette(UUID id) {
            return Optional.empty();
        }

        @Override
        public Optional<Dublette> dubletteSperren(UUID id) {
            return Optional.empty();
        }

        @Override
        public void entscheiden(UUID id, DubletteAktion aktion, String benutzer, String grund) {
        }

        @Override
        public void verwerfen(UUID id, String benutzer, String grund) {
        }

        @Override
        public void verknuepfen(UUID id, DubletteAktion aktion, String benutzer, String grund) {
        }

        @Override
        public void hauptsacheWechseln(UUID id, String benutzer, String grund) {
        }
    }
}
