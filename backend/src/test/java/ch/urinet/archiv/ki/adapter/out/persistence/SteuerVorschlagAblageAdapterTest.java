package ch.urinet.archiv.ki.adapter.out.persistence;

import ch.urinet.archiv.dokumentart.domain.Vertraulichkeit;
import ch.urinet.archiv.ki.domain.SteuerVorschlag;
import ch.urinet.archiv.konfiguration.adapter.out.configuration.SteuerkategorienAbfrageKonfiguration;
import ch.urinet.archiv.konfiguration.domain.Konfiguration;
import ch.urinet.archiv.konfiguration.domain.SteuerAnwendungsbereich;
import ch.urinet.archiv.konfiguration.domain.SteuerKategorieStatus;
import ch.urinet.archiv.konfiguration.domain.SteuerKonfiguration;
import ch.urinet.archiv.konfiguration.domain.SteuerMandantenart;
import ch.urinet.archiv.konfiguration.domain.SteuerVertraulichkeit;
import ch.urinet.archiv.konfiguration.domain.SteuerkategorieEinstellung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.mandant.application.MandantVerweigert;
import ch.urinet.archiv.steuer.application.SteuerDokumente;
import ch.urinet.archiv.steuer.application.SteuerkategorienAbfrage;
import ch.urinet.archiv.steuer.application.SteuerMarkierungRepository;
import ch.urinet.archiv.steuer.application.SteuerMarkierungen;
import ch.urinet.archiv.steuer.domain.SteuerBereich;
import ch.urinet.archiv.steuer.domain.SteuerKategorie;
import ch.urinet.archiv.steuer.domain.SteuerMarkierung;
import ch.urinet.archiv.steuer.domain.SteuerMarkierungStatus;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SteuerVorschlagAblageAdapterTest {

    @Test
    @Tag("req-2.1")
    void liefertAktiveFreigegebeneKategorienDesAktuellenMandanten() {
        var aktuelleKonfiguration = new AtomicReference<>(konfiguration(7, List.of(
                kategorie("AKTIV", SteuerKategorieStatus.AKTIV, false),
                kategorie("INAKTIV", SteuerKategorieStatus.INAKTIV, false),
                kategorie("GESPERRT", SteuerKategorieStatus.GESPERRT_SCHUTZ_33_3, true),
                kategorie("SCHUTZ", SteuerKategorieStatus.AKTIV, true))));
        var abfrage = new SteuerkategorienAbfrageKonfiguration(aktuelleKonfiguration::get);
        var schema = new AtomicReference<>("m_test");
        var aufloesung = new MandantAufloesung(null, null, null) {
            @Override
            public String schema() {
                return schema.get();
            }
        };
        var adapter = new SteuerVorschlagAblageAdapter(abfrage, null, null, aufloesung);

        assertThat(adapter.kategorien(new MandantCode("test")))
                .containsExactly(new SteuerKategorie("AKTIV", "AKTIV", SteuerBereich.FIRMA, "7"));
        assertThat(adapter.aktiveKategorie("AKTIV")).contains(
                new SteuerKategorie("AKTIV", "AKTIV", SteuerBereich.FIRMA, "7"));
        assertThat(adapter.aktiveKategorie("INAKTIV")).isEmpty();
        assertThat(adapter.aktiveKategorie("SCHUTZ")).isEmpty();

        aktuelleKonfiguration.set(konfiguration(2, List.of(
                kategorie("ANDERER_MANDANT", SteuerKategorieStatus.AKTIV, false))));
        assertThatThrownBy(() -> adapter.kategorien(new MandantCode("test-zwei")))
                .isInstanceOf(MandantVerweigert.class);
        schema.set("m_test_zwei");
        assertThat(adapter.kategorien(new MandantCode("test-zwei")))
                .containsExactly(new SteuerKategorie("ANDERER_MANDANT", "ANDERER_MANDANT", SteuerBereich.FIRMA, "2"));
        assertThatThrownBy(() -> adapter.kategorien(new MandantCode("test")))
                .isInstanceOf(MandantVerweigert.class);
    }

    @Test
    @Tag("req-2.4")
    void mapptNurGueltigeAktiveVorschlaegeAlsUnbestaetigteHistorisierteMarkierungen() {
        UUID dokumentId = UUID.randomUUID();
        SteuerKategorie kategorie = new SteuerKategorie("PRIVAT_A", "Privat A", SteuerBereich.PRIVAT, "v1");
        List<SteuerMarkierung> gespeichert = new ArrayList<>();
        SteuerkategorienAbfrage abfrage = new SteuerkategorienAbfrage() {
                    @Override
                    public boolean steuerfunktionAktiv() {
                        return true;
                    }

                    @Override
                    public List<SteuerKategorie> aktiveKategorien() {
                        return List.of(kategorie);
                    }

                    @Override
                    public Optional<SteuerKategorie> aktiveKategorie(String code) {
                        return code.equals(kategorie.code()) ? Optional.of(kategorie) : Optional.empty();
                    }

                    @Override
                    public Optional<Vertraulichkeit> mindestVertraulichkeit(String code) {
                        return Optional.empty();
                    }
                };
        SteuerDokumente dokumente = (id, sperren) -> Optional.of(new SteuerDokumente.Stand(id, "EINGANGSKORB",
                LocalDate.of(2026, 6, 4), null, false));
        SteuerVorschlagAblageAdapter adapter = new SteuerVorschlagAblageAdapter(abfrage, dokumente,
                new SteuerMarkierungen(dokumente, repository(gespeichert), abfrage), null);

        List<SteuerVorschlag> unvollstaendig = adapter.vorschlaegeSpeichern(dokumentId, List.of(
                vorschlag("2026", "PRIVAT_A", "12.34", "CHF"),
                vorschlag("2026", "NICHT_AKTIV", "5.00", "CHF"),
                vorschlag("2025", "PRIVAT_A", "5.00", "CHF"),
                vorschlagOhneWaehrung("2026", "PRIVAT_A", "5.00"),
                vorschlag("2026", "PRIVAT_A", "1.234", "CHF")));

        assertThat(unvollstaendig).hasSize(3)
                .extracting(SteuerVorschlag::kategorieCode)
                .containsExactly("NICHT_AKTIV", "PRIVAT_A", "PRIVAT_A");
        assertThat(gespeichert).hasSize(2);
        assertThat(gespeichert.getFirst()).satisfies(markierung -> {
            assertThat(markierung.dokumentId()).isEqualTo(dokumentId);
            assertThat(markierung.steuerjahr()).isEqualTo(2026);
            assertThat(markierung.kategorie()).isEqualTo(kategorie);
            assertThat(markierung.betrag()).isEqualByComparingTo("12.34");
            assertThat(markierung.waehrung()).isEqualTo("CHF");
            assertThat(markierung.betragQuelle().name()).isEqualTo("KI_VORSCHLAG");
            assertThat(markierung.status()).isEqualTo(SteuerMarkierungStatus.VORGESCHLAGEN);
            assertThat(markierung.statusVorher()).isNull();
        });
        assertThat(gespeichert.get(1).steuerjahr()).isEqualTo(2025);
    }

    @ParameterizedTest
    @CsvSource({"EINGANGSKORB, PRIVAT", "EINGANGSKORB, FIRMA", "ARCHIVIERT, PRIVAT", "ARCHIVIERT, FIRMA"})
    @Tag("req-3.10")
    void speichertAbweichendesSteuerjahrInEingangskorbUndNachlauf(String status, SteuerBereich bereich) {
        UUID id = UUID.randomUUID();
        SteuerKategorie kategorie = new SteuerKategorie("AKTIV", "Aktiv", bereich, "v1");
        List<SteuerMarkierung> gespeichert = new ArrayList<>();
        SteuerkategorienAbfrage kategorien = new SteuerkategorienAbfrage() {
            public boolean steuerfunktionAktiv() { return true; }
            public List<SteuerKategorie> aktiveKategorien() { return List.of(kategorie); }
            public Optional<SteuerKategorie> aktiveKategorie(String code) {
                return kategorie.code().equals(code) ? Optional.of(kategorie) : Optional.empty();
            }
            public Optional<Vertraulichkeit> mindestVertraulichkeit(String code) { return Optional.empty(); }
        };
        SteuerDokumente dokumente = (dokumentId, sperren) -> Optional.of(
                new SteuerDokumente.Stand(dokumentId, status, LocalDate.of(2026, 1, 1), 2026, false));
        SteuerVorschlagAblageAdapter adapter = new SteuerVorschlagAblageAdapter(kategorien, dokumente,
                new SteuerMarkierungen(dokumente, repository(gespeichert), kategorien), null);
        var ungueltig = List.of(vorschlag("0", "AKTIV", "1.00", "CHF"),
                vorschlag("10000", "AKTIV", "1.00", "CHF"));

        assertThat(adapter.vorschlaegeSpeichern(id, List.of(vorschlag("2025", "AKTIV", "1.00", "CHF"),
                ungueltig.get(0), ungueltig.get(1)))).containsExactlyElementsOf(ungueltig);
        assertThat(gespeichert).singleElement().satisfies(markierung -> {
            assertThat(markierung.steuerjahr()).isEqualTo(2025);
            assertThat(markierung.status()).isEqualTo(SteuerMarkierungStatus.VORGESCHLAGEN);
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
            public List<SteuerKategorie> aktiveKategorien() {
                return List.of();
            }

            @Override
            public Optional<SteuerKategorie> aktiveKategorie(String code) {
                return Optional.empty();
            }

            @Override
            public Optional<Vertraulichkeit> mindestVertraulichkeit(String code) {
                return Optional.empty();
            }
        };
        SteuerDokumente dokumente = (id, sperren) -> Optional.of(new SteuerDokumente.Stand(id, "VERARBEITUNG",
                LocalDate.of(2026, 6, 4), null, false));
        SteuerVorschlagAblageAdapter adapter = new SteuerVorschlagAblageAdapter(aus, dokumente,
                new SteuerMarkierungen(dokumente, repository(gespeichert), aus), null);

        adapter.vorschlaegeSpeichern(UUID.randomUUID(), List.of(vorschlag("2026", "PRIVAT_A", "12.34", "CHF")));

        assertThat(gespeichert).isEmpty();
    }

    @Test
    void speichertVollstaendigenVorschlagAuchWennDasEingangsdokumentNochKeinJahrHat() {
        UUID id = UUID.randomUUID();
        SteuerKategorie kategorie = new SteuerKategorie("PRIVAT_A", "Privat A", SteuerBereich.PRIVAT, "v1");
        List<SteuerMarkierung> gespeichert = new ArrayList<>();
        SteuerkategorienAbfrage kategorien = new SteuerkategorienAbfrage() {
            public boolean steuerfunktionAktiv() {
                return true;
            }
            public List<SteuerKategorie> aktiveKategorien() {
                return List.of(kategorie);
            }
            public Optional<SteuerKategorie> aktiveKategorie(String code) {
                return kategorie.code().equals(code) ? Optional.of(kategorie) : Optional.empty();
            }
            public Optional<Vertraulichkeit> mindestVertraulichkeit(String code) { return Optional.empty(); }
        };
        SteuerDokumente dokumente = (dokumentId, sperren) -> Optional.of(
                new SteuerDokumente.Stand(dokumentId, "EINGANGSKORB", null, null, false));
        SteuerVorschlagAblageAdapter adapter = new SteuerVorschlagAblageAdapter(kategorien, dokumente,
                new SteuerMarkierungen(dokumente, repository(gespeichert), kategorien), null);

        adapter.vorschlaegeSpeichern(id, List.of(vorschlag("2026", "PRIVAT_A", "12.34", "CHF")));

        assertThat(gespeichert).singleElement().satisfies(markierung -> {
            assertThat(markierung.steuerjahr()).isEqualTo(2026);
            assertThat(markierung.status()).isEqualTo(SteuerMarkierungStatus.VORGESCHLAGEN);
        });
    }

    private static SteuerVorschlag vorschlag(String jahr, String code, String betrag, String waehrung) {
        return new SteuerVorschlag(jahr, code, new BigDecimal(betrag), BigDecimal.ONE, BigDecimal.ONE,
                BigDecimal.ONE, false, waehrung);
    }

    private static Konfiguration konfiguration(int version, List<SteuerkategorieEinstellung> kategorien) {
        return new Konfiguration(version, new Konfiguration.Einstellungen("12-31", null), List.of(),
                List.of(), List.of(), Konfiguration.KiTexte.LEER, List.of(),
                new SteuerKonfiguration(SteuerMandantenart.FIRMA, true, kategorien));
    }

    private static SteuerkategorieEinstellung kategorie(String code, SteuerKategorieStatus status,
                                                        boolean schuetzenswert) {
        return new SteuerkategorieEinstellung(code, code, "", SteuerAnwendungsbereich.FIRMA, status,
                SteuerVertraulichkeit.NORMAL, schuetzenswert, 10, List.of());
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
