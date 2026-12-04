package ch.urinet.archiv.ki.adapter.out.persistence;

import ch.urinet.archiv.ki.domain.SteuerVorschlag;
import ch.urinet.archiv.steuer.application.SteuerDokumente;
import ch.urinet.archiv.steuer.application.SteuerkategorienAbfrage;
import ch.urinet.archiv.steuer.application.SteuerMarkierungRepository;
import ch.urinet.archiv.steuer.domain.SteuerBereich;
import ch.urinet.archiv.steuer.domain.SteuerKategorie;
import ch.urinet.archiv.steuer.domain.SteuerMarkierung;
import ch.urinet.archiv.steuer.domain.SteuerMarkierungStatus;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class SteuerVorschlagAblageAdapterTest {

    @Test
    @Tag("req-2.4")
    void mapptNurGueltigeAktiveVorschlaegeAlsUnbestaetigteHistorisierteMarkierungen() {
        UUID dokumentId = UUID.randomUUID();
        SteuerKategorie kategorie = new SteuerKategorie("PRIVAT_A", "Privat A", SteuerBereich.PRIVAT, "v1");
        List<SteuerMarkierung> gespeichert = new ArrayList<>();
        SteuerVorschlagAblageAdapter adapter = new SteuerVorschlagAblageAdapter(
                new SteuerkategorienAbfrage() {
                    @Override
                    public boolean steuerfunktionAktiv() {
                        return true;
                    }

                    @Override
                    public Optional<SteuerKategorie> aktiveKategorie(String code) {
                        return code.equals(kategorie.code()) ? Optional.of(kategorie) : Optional.empty();
                    }
                },
                (id, sperren) -> Optional.of(new SteuerDokumente.Stand(id, "EINGANGSKORB",
                        LocalDate.of(2026, 6, 4), null)),
                repository(gespeichert));

        adapter.vorschlaegeSpeichern(dokumentId, List.of(
                vorschlag("2026", "PRIVAT_A", "12.34", "CHF"),
                vorschlag("2026", "NICHT_AKTIV", "5.00", "CHF"),
                vorschlag("2025", "PRIVAT_A", "5.00", "CHF"),
                vorschlagOhneWaehrung("2026", "PRIVAT_A", "5.00"),
                vorschlag("2026", "PRIVAT_A", "1.234", "CHF")));

        assertThat(gespeichert).singleElement().satisfies(markierung -> {
            assertThat(markierung.dokumentId()).isEqualTo(dokumentId);
            assertThat(markierung.steuerjahr()).isEqualTo(2026);
            assertThat(markierung.kategorie()).isEqualTo(kategorie);
            assertThat(markierung.betrag()).isEqualByComparingTo("12.34");
            assertThat(markierung.waehrung()).isEqualTo("CHF");
            assertThat(markierung.betragQuelle().name()).isEqualTo("KI_VORSCHLAG");
            assertThat(markierung.status()).isEqualTo(SteuerMarkierungStatus.VORGESCHLAGEN);
            assertThat(markierung.statusVorher()).isNull();
        });
    }

    @Test
    @Tag("req-2.4")
    void schreibtWederBeiDeaktivierterFunktionNochBeiUnarchiviertemFremdstatus() {
        List<SteuerMarkierung> gespeichert = new ArrayList<>();
        SteuerkategorienAbfrage aus = new SteuerkategorienAbfrage() {
            @Override
            public boolean steuerfunktionAktiv() {
                return false;
            }

            @Override
            public Optional<SteuerKategorie> aktiveKategorie(String code) {
                return Optional.empty();
            }
        };
        SteuerVorschlagAblageAdapter adapter = new SteuerVorschlagAblageAdapter(aus,
                (id, sperren) -> Optional.of(new SteuerDokumente.Stand(id, "VERARBEITUNG",
                        LocalDate.of(2026, 6, 4), null)),
                repository(gespeichert));

        adapter.vorschlaegeSpeichern(UUID.randomUUID(), List.of(vorschlag("2026", "PRIVAT_A", "12.34", "CHF")));

        assertThat(gespeichert).isEmpty();
    }

    private static SteuerVorschlag vorschlag(String jahr, String code, String betrag, String waehrung) {
        return new SteuerVorschlag(jahr, code, new BigDecimal(betrag), BigDecimal.ONE, BigDecimal.ONE,
                BigDecimal.ONE, false, waehrung);
    }

    private static SteuerVorschlag vorschlagOhneWaehrung(String jahr, String code, String betrag) {
        return new SteuerVorschlag(jahr, code, new BigDecimal(betrag), BigDecimal.ONE, BigDecimal.ONE,
                BigDecimal.ONE, false, null);
    }

    private static SteuerMarkierungRepository repository(List<SteuerMarkierung> gespeichert) {
        return new SteuerMarkierungRepository() {
            @Override
            public void anlegen(SteuerMarkierung markierung) {
                gespeichert.add(markierung);
            }

            @Override
            public List<SteuerMarkierung> fuerDokument(UUID dokumentId) {
                return List.of();
            }

            @Override
            public Optional<SteuerMarkierung> aktuelle(UUID id, boolean sperren) {
                return Optional.empty();
            }

            @Override
            public List<SteuerMarkierung> historie(UUID id) {
                return List.of();
            }

            @Override
            public boolean versionAnhaengen(SteuerMarkierung markierung, int erwarteteVersion) {
                return false;
            }
        };
    }
}
