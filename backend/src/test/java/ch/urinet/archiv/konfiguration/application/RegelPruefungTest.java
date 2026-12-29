package ch.urinet.archiv.konfiguration.application;

import ch.urinet.archiv.dokumentart.application.ZusatzSchemaPruefer;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.gemeinsam.domain.RegelVerletzt;
import ch.urinet.archiv.konfiguration.domain.Konfiguration;
import ch.urinet.archiv.konfiguration.domain.Regel;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.ArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RegelPruefungTest {

    @Test
    void pflichtWennLehntBeiFehlerSchwereAbUndWarntBeiUnveraendertemBestand() {
        Regel regel = new Regel("datum_pflicht", "RECHNUNG", "PFLICHT_WENN",
                Map.of("wenn", Map.of("feld", "belegnummer", "gleich", "R1"), "dann", List.of("datum")),
                "FEHLER", "Belegdatum fehlt.", true);
        RegelPruefung pruefung = pruefung(List.of(regel), (art, alle, felder, werte, id, sperren) -> false);
        Map<String, Object> werte = Map.of("belegnummer", "R1");

        assertThatThrownBy(() -> pruefung.pruefen("RECHNUNG", werte, null, UUID.randomUUID()))
                .isInstanceOfSatisfying(RegelVerletzt.class, fehler -> {
                    assertThat(fehler.code()).isEqualTo(Fehlercode.REGEL_VERLETZT);
                    assertThat(fehler.regeln()).containsExactly(
                            new RegelVerletzt.Befund("datum_pflicht", "Belegdatum fehlt."));
                });
        assertThat(pruefung.pruefen("RECHNUNG", werte, werte, UUID.randomUUID()))
                .containsExactly(new RegelPruefung.Warnung("datum_pflicht", "Belegdatum fehlt."));
    }

    @Test
    void eindeutigIgnoriertLeereFelderUndLehntGefundeneDubletteAb() {
        Regel regel = new Regel("einmalig", "RECHNUNG", "EINDEUTIG",
                Map.of("felder", List.of("belegnummer")), "FEHLER", "Nummer bereits erfasst.", true);
        RegelPruefung pruefung = pruefung(List.of(regel), (art, alle, felder, werte, id, sperren) -> true);

        assertThat(pruefung.pruefen("RECHNUNG", Map.of("belegnummer", ""), null, null)).isEmpty();
        assertThatThrownBy(() -> pruefung.pruefen("RECHNUNG", Map.of("belegnummer", "R1"), null, null))
                .isInstanceOf(RegelVerletzt.class);
    }

    @Test
    void eindeutigIgnoriertKombinationenMitMindestensEinemLeerenFeld() {
        Regel regel = new Regel("einmalig", "RECHNUNG", "EINDEUTIG",
                Map.of("felder", List.of("belegnummer", "partner")), "FEHLER", "Nummer bereits erfasst.", true);
        List<Boolean> abgefragt = new ArrayList<>();
        RegelPruefung pruefung = pruefung(List.of(regel), (art, alle, felder, werte, id, sperren) -> {
            abgefragt.add(true);
            return true;
        });

        assertThat(pruefung.pruefen("RECHNUNG", Map.of("belegnummer", "R1", "partner", ""), null, null)).isEmpty();
        assertThat(abgefragt).isEmpty();
    }

    @Test
    void artwechselGiltAlsAenderungDerRegelfelder() {
        Regel regel = new Regel("einmalig", "RECHNUNG", "EINDEUTIG",
                Map.of("felder", List.of("belegnummer")), "FEHLER", "Nummer bereits erfasst.", true);
        RegelPruefung pruefung = pruefung(List.of(regel), (art, alle, felder, werte, id, sperren) -> true);
        Map<String, Object> vorher = Map.of("art", "QUITTUNG", "belegnummer", "R1");
        Map<String, Object> nachher = Map.of("art", "RECHNUNG", "belegnummer", "R1");

        assertThatThrownBy(() -> pruefung.pruefen("RECHNUNG", nachher, vorher, UUID.randomUUID()))
                .isInstanceOf(RegelVerletzt.class);
        assertThat(pruefung.pruefen("RECHNUNG", nachher, nachher, UUID.randomUUID()))
                .containsExactly(new RegelPruefung.Warnung("einmalig", "Nummer bereits erfasst."));
    }

    @Test
    void mehrfachwerteWerdenSortiertUndOhneDuplikateVerglichen() {
        Regel regel = new Regel("einmalig", "RECHNUNG", "EINDEUTIG",
                Map.of("felder", List.of("klassifikation.fachgebiet", "tags")), "FEHLER", "Doppelt.", true);
        List<List<Object>> gepruefteWerte = new java.util.ArrayList<>();
        RegelPruefung pruefung = pruefung(List.of(regel), (art, alle, felder, werte, id, sperren) -> {
            gepruefteWerte.add(werte);
            return false;
        });
        Map<String, Object> vorher = Map.of("art", "RECHNUNG", "klassifikation.fachgebiet", List.of("a", "b"),
                "tags", List.of("x"));
        Map<String, Object> nachher = Map.of("art", "RECHNUNG", "klassifikation.fachgebiet",
                List.of("b", "a", "b"), "tags", List.of("x"));

        assertThat(pruefung.pruefen("RECHNUNG", nachher, vorher, UUID.randomUUID())).isEmpty();
        assertThat(gepruefteWerte).containsExactly(List.of(List.of("a", "b"), List.of("x")));

        RegelPruefung verletzt = pruefung(List.of(regel), (art, alle, felder, werte, id, sperren) -> true);
        assertThat(verletzt.pruefen("RECHNUNG", nachher, vorher, UUID.randomUUID()))
                .as("gleiche Menge in anderer Reihenfolge ist keine Änderung")
                .containsExactly(new RegelPruefung.Warnung("einmalig", "Doppelt."));
    }

    @Test
    void nurSchreibpfadeSperrenUndDerLesepfadNutztDieUebergebenenRegeln() {
        Regel regel = new Regel("einmalig", "RECHNUNG", "EINDEUTIG",
                Map.of("felder", List.of("belegnummer")), "FEHLER", "Nummer bereits erfasst.", true);
        List<Boolean> sperren = new java.util.ArrayList<>();
        RegelPruefung pruefung = pruefung(List.of(), (art, alle, felder, werte, id, sperre) -> {
            sperren.add(sperre);
            return true;
        });
        Map<String, Object> werte = Map.of("art", "RECHNUNG", "belegnummer", "R1");

        assertThat(pruefung.warnungen(List.of(regel), "RECHNUNG", werte, UUID.randomUUID()))
                .containsExactly(new RegelPruefung.Warnung("einmalig", "Nummer bereits erfasst."));
        assertThat(pruefung.pruefen("RECHNUNG", werte, werte, UUID.randomUUID()))
                .as("Konfiguration ohne Regel").isEmpty();
        RegelPruefung schreiben = pruefung(List.of(regel), (art, alle, felder, w, id, sperre) -> {
            sperren.add(sperre);
            return false;
        });
        assertThat(schreiben.pruefen("RECHNUNG", werte, null, null)).isEmpty();
        assertThat(sperren).containsExactly(false, true);
    }

    @Test
    void pflichtWennVergleichtZahlenNachWert() {
        Regel regel = new Regel("betrag_pflicht", "RECHNUNG", "PFLICHT_WENN",
                Map.of("wenn", Map.of("feld", "zusatz.stufe", "gleich", 1), "dann", List.of("datum")),
                "FEHLER", "Belegdatum fehlt.", true);
        RegelPruefung pruefung = pruefung(List.of(regel), (art, alle, felder, werte, id, sperren) -> false);

        assertThatThrownBy(() -> pruefung.pruefen("RECHNUNG",
                Map.of("zusatz.stufe", new java.math.BigDecimal("1.00")), null, null))
                .isInstanceOf(RegelVerletzt.class);
        assertThatThrownBy(() -> pruefung.pruefen("RECHNUNG", Map.of("zusatz.stufe", 1.0), null, null))
                .isInstanceOf(RegelVerletzt.class);
        assertThat(pruefung.pruefen("RECHNUNG", Map.of("zusatz.stufe", 2), null, null)).isEmpty();
        assertThat(pruefung.pruefen("RECHNUNG", Map.of("zusatz.stufe", "1"), null, null))
                .as("Text bleibt Text").isEmpty();
    }

    @Test
    void mehrfachwerteFolgenDerCodepointReihenfolgeDerDatenbank() {
        // U+1F600 (Surrogatpaar) liegt nach Codepoint hinter U+FF5E, in UTF-16-Einheiten davor
        assertThat(RegelPruefung.normalisiert("tags", List.of("\uFF5E", "\uD83D\uDE00", "a")))
                .isEqualTo(List.of("a", "\uFF5E", "\uD83D\uDE00"));
    }

    @Test
    void seitenspruefungBuendeltMehrereEindeutigRegelnUndIgnoriertLeereFelder() {
        UUID erstes = UUID.randomUUID();
        UUID zweites = UUID.randomUUID();
        UUID leer = UUID.randomUUID();
        Regel titelEindeutig = new Regel("titel_eindeutig", null, "EINDEUTIG",
                Map.of("felder", List.of("titel")), "FEHLER", "Titel ist bereits erfasst.", true);
        Regel pflicht = new Regel("datum_pflicht", "ART_A", "PFLICHT_WENN",
                Map.of("wenn", Map.of("feld", "titel", "gleich", "Duplikat"), "dann", List.of("datum")),
                "FEHLER", "Datum fehlt.", true);
        Regel tagsEindeutig = new Regel("tags_eindeutig", "ART_A", "EINDEUTIG",
                Map.of("felder", List.of("tags")), "WARNUNG", "Tags sind bereits erfasst.", true);
        Regel inaktiv = new Regel("inaktiv", null, "EINDEUTIG",
                Map.of("felder", List.of("titel")), "WARNUNG", "Nicht anzeigen.", false);
        List<Map<String, Object>> abfragen = new ArrayList<>();
        RegelDatenPort daten = new RegelDatenPort() {
            @Override
            public boolean dubletteVorhanden(String art, boolean alle, List<String> felder, List<Object> werte,
                                             UUID dokumentId, boolean sperren) {
                throw new AssertionError("Die Listenseite muss die gebündelte Schnittstelle verwenden");
            }

            @Override
            public Set<UUID> dublettenVorhanden(String art, boolean alle, List<String> felder,
                                                Map<UUID, List<Object>> werteJeDokument) {
                abfragen.add(Map.of("art", art == null ? "" : art, "alle", alle, "felder", felder,
                        "werte", werteJeDokument));
                return Set.of(erstes);
            }
        };
        RegelPruefung pruefung = pruefung(List.of(), daten);
        List<RegelPruefung.DokumentWerte> dokumente = List.of(
                new RegelPruefung.DokumentWerte(erstes, "ART_A",
                        Map.of("titel", "Duplikat", "tags", List.of("x", "x"))),
                new RegelPruefung.DokumentWerte(zweites, "ART_B",
                        Map.of("titel", "Duplikat", "tags", List.of("x"))),
                new RegelPruefung.DokumentWerte(leer, "ART_A", Map.of("titel", " ", "tags", List.of())));

        Map<UUID, List<RegelPruefung.Warnung>> warnungen =
                pruefung.warnungenJeSeite(List.of(titelEindeutig, pflicht, tagsEindeutig, inaktiv), dokumente);

        assertThat(abfragen).hasSize(2);
        assertThat(abfragen.get(0)).containsEntry("alle", true)
                .containsEntry("felder", List.of("titel"))
                .containsEntry("werte", Map.of(erstes, List.of("Duplikat"), zweites, List.of("Duplikat")));
        assertThat(abfragen.get(1)).containsEntry("art", "ART_A")
                .containsEntry("felder", List.of("tags"))
                .containsEntry("werte", Map.of(erstes, List.of(List.of("x"))));
        assertThat(warnungen.get(erstes)).containsExactly(
                new RegelPruefung.Warnung("titel_eindeutig", "Titel ist bereits erfasst."),
                new RegelPruefung.Warnung("datum_pflicht", "Datum fehlt."),
                new RegelPruefung.Warnung("tags_eindeutig", "Tags sind bereits erfasst."));
        assertThat(warnungen.get(zweites)).isEmpty();
        assertThat(warnungen.get(leer)).isEmpty();
    }

    private static RegelPruefung pruefung(List<Regel> regeln, RegelDatenPort daten) {
        Konfiguration abbild = new Konfiguration(1, new Konfiguration.Einstellungen("12-31", null),
                List.of(), List.of(), regeln);
        KonfigurationVerwaltung konfiguration = new KonfigurationVerwaltung(null, null, null, null, null, null,
                null, null, null, null, null) {
            @Override
            public Konfiguration aktuell() {
                return abbild;
            }
        };
        return new RegelPruefung(konfiguration, daten, new ZusatzSchemaPruefer() {
            @Override
            public Set<String> schemaPruefen(String schemaJson) {
                return Set.of();
            }

            @Override
            public Map<String, String> feldTypen(String schemaJson) {
                return Map.of();
            }

            @Override
            public Set<String> seedSchemaPruefen(String schemaJson) {
                return Set.of();
            }

            @Override
            public void wertePruefen(String schemaJson, String werteJson) {
            }

            @Override
            public List<Verletzung> konfigurationPruefen(String schemaJson, String dateiJson) {
                throw new UnsupportedOperationException();
            }

            @Override
            public Map<String, Object> werteLesen(String werteJson) {
                return Map.of();
            }

            @Override
            public boolean reservierteFelderGueltig(String schemaJson) {
                return true;
            }

            @Override
            public boolean seedReservierteFelderGueltig(String schemaJson) {
                return true;
            }

            @Override
            public boolean datumsfeldGueltig(String schemaJson, String feld) {
                return false;
            }

            @Override
            public LocalDate datumswert(String werteJson, String feld) {
                return null;
            }
        });
    }
}
