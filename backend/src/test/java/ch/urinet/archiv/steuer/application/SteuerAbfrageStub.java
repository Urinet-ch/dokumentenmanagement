package ch.urinet.archiv.steuer.application;

import java.util.List;
import java.util.UUID;
import java.util.function.IntFunction;

final class SteuerAbfrageStub implements SteuerUebersichtAbfrage {
    private final IntFunction<List<Zeile>> abfrage;

    SteuerAbfrageStub(IntFunction<List<Zeile>> abfrage) {
        this.abfrage = abfrage;
    }

    @Override
    public List<Zeile> laden(int jahr, String kategorie, int offset, int limit) {
        return abfrage.apply(jahr).stream()
                .filter(z -> kategorie == null || kategorie.equals(z.kategorieCode()))
                .skip(offset).limit(limit).toList();
    }

    @Override
    public List<Zeile> auswahl(int jahr, List<UUID> markierungen) {
        return abfrage.apply(jahr).stream().filter(z -> markierungen.contains(z.markierungId())).toList();
    }

    @Override
    public Seite seite(int jahr, int offset, int limit) {
        return new Seite(laden(jahr, null, offset, limit), List.of());
    }
}
