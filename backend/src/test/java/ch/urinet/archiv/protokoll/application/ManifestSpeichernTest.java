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
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("spec-01")
class ManifestSpeichernTest {

    @Test
    @Tag("req-15.5")
    void altbestandAusAltenManifestenWirdImErstenNeuenManifestEinmaligVerankert() {
        Set<String> bisherAbgedeckt = ProtokollHash.BESTEHENDE_TABELLEN;
        List<String> vollbestandGelesen = new ArrayList<>();
        List<String> fensterGelesen = new ArrayList<>();
        ManifestDaten daten = (ManifestDaten) Proxy.newProxyInstance(ManifestDaten.class.getClassLoader(),
                new Class<?>[]{ManifestDaten.class}, (proxy, methode, argumente) -> switch (methode.getName()) {
                    case "manifestierteTabellenBis" -> bisherAbgedeckt;
                    case "blaetterBis" -> {
                        String tabelle = (String) argumente[0];
                        vollbestandGelesen.add(tabelle);
                        yield List.of(new Blatt(1, "a".repeat(64)));
                    }
                    case "blaetter" -> {
                        fensterGelesen.add((String) argumente[0]);
                        yield List.of();
                    }
                    case "eintraege", "sicherungen" -> List.of();
                    case "fristen" -> new ManifestDaten.Fristen(0, false, Optional.empty());
                    default -> throw new UnsupportedOperationException(methode.getName());
                });
        ManifestSpeichern speichern = new ManifestSpeichern(daten, null, null);
        Instant bis = Instant.parse("2026-01-02T12:00:00Z");
        ManifestFenster erstesNeuesFenster = new ManifestFenster(LocalDate.of(2026, 1, 2),
                bis.minusSeconds(86_400), bis);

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
                ProtokollZeilenSerialisierung.tabellen());

        List<String> erwarteteFensterabfragen = java.util.stream.Stream.concat(
                ProtokollHash.BESTEHENDE_TABELLEN.stream()
                        .flatMap(tabelle -> java.util.stream.Stream.of(tabelle, tabelle, tabelle)),
                ProtokollZeilenSerialisierung.altbestandTabellen().stream()).toList();
        assertThat(fensterGelesen).containsExactlyInAnyOrderElementsOf(erwarteteFensterabfragen);
        assertThat(vollbestandGelesen).hasSize(2 * ProtokollZeilenSerialisierung.altbestandTabellen().size());
    }
}
