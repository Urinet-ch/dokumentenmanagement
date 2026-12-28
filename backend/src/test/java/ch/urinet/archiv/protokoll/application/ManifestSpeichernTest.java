package ch.urinet.archiv.protokoll.application;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.application.ManifestDaten.Blatt;
import ch.urinet.archiv.protokoll.domain.ManifestFenster;
import ch.urinet.archiv.protokoll.domain.ProtokollHash;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("spec-01")
class ManifestSpeichernTest {

    @Test
    @Tag("req-15.5")
    void altbestandAusAltenManifestenWirdImErstenNeuenManifestEinmaligVerankert() {
        Instant bis = Instant.parse("2026-01-02T12:00:00Z");
        Instant von = bis.minusSeconds(86_400);
        Map<String, Instant> bisherAbgedeckt = ProtokollHash.BESTEHENDE_TABELLEN.stream()
                .collect(java.util.stream.Collectors.toMap(tabelle -> tabelle, tabelle -> von));
        List<String> vollbestandGelesen = new ArrayList<>();
        List<String> fensterGelesen = new ArrayList<>();
        ManifestDaten daten = (ManifestDaten) Proxy.newProxyInstance(ManifestDaten.class.getClassLoader(),
                new Class<?>[]{ManifestDaten.class}, (proxy, methode, argumente) -> switch (methode.getName()) {
                    case "manifestierteTabellenBis" -> bisherAbgedeckt;
                    case "blaetter" -> {
                        String tabelle = (String) argumente[0];
                        if (argumente[1] == null) {
                            vollbestandGelesen.add(tabelle);
                            yield List.of(new Blatt(1, "a".repeat(64)));
                        }
                        fensterGelesen.add(tabelle);
                        yield List.of();
                    }
                    case "eintraege", "sicherungen" -> List.of();
                    case "fristen" -> new ManifestDaten.Fristen(0, false, Optional.empty());
                    default -> throw new UnsupportedOperationException(methode.getName());
                });
        ManifestSpeichern speichern = new ManifestSpeichern(daten, null, null);
        ManifestFenster erstesNeuesFenster = new ManifestFenster(LocalDate.of(2026, 1, 2),
                von, bis);

        ManifestSpeichern.Sammlung ersterVersuch = speichern.sammeln(
                new MandantCode("urinet"), erstesNeuesFenster);
        ManifestSpeichern.Sammlung wiederholung = speichern.sammeln(
                new MandantCode("urinet"), erstesNeuesFenster);

        List<String> einmaligerVollbestand = java.util.stream.Stream.concat(
                ProtokollZeilenSerialisierung.altbestandTabellen().stream(),
                ProtokollZeilenSerialisierung.altbestandTabellen().stream()).toList();
        assertThat(vollbestandGelesen).containsExactlyInAnyOrderElementsOf(einmaligerVollbestand);
        assertThat(ersterVersuch.blaetter()).containsAllEntriesOf(wiederholung.blaetter());
        assertThat(ProtokollZeilenSerialisierung.altbestandTabellen())
                .allSatisfy(tabelle -> assertThat(ersterVersuch.blaetter().get(tabelle))
                        .containsExactly(new Blatt(1, "a".repeat(64))));

        speichern.sammeln(new MandantCode("urinet"), erstesNeuesFenster,
                ProtokollZeilenSerialisierung.tabellen().stream()
                        .collect(java.util.stream.Collectors.toMap(tabelle -> tabelle, tabelle -> von)));

        List<String> erwarteteFensterabfragen = java.util.stream.Stream.concat(
                ProtokollHash.BESTEHENDE_TABELLEN.stream()
                        .flatMap(tabelle -> java.util.stream.Stream.of(tabelle, tabelle, tabelle)),
                ProtokollZeilenSerialisierung.altbestandTabellen().stream()).toList();
        assertThat(fensterGelesen).containsExactlyInAnyOrderElementsOf(erwarteteFensterabfragen);
        assertThat(vollbestandGelesen).hasSize(2 * ProtokollZeilenSerialisierung.altbestandTabellen().size());
    }
}
