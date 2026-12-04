package ch.urinet.archiv.konfiguration.domain;

import java.util.Comparator;
import java.util.List;

public record SteuerKonfiguration(SteuerMandantenart mandantenart, boolean funktionAktiv,
                                 List<SteuerkategorieEinstellung> kategorien) {
    public static final SteuerKonfiguration LEER = new SteuerKonfiguration(SteuerMandantenart.FIRMA, false, List.of());

    public SteuerKonfiguration {
        mandantenart = mandantenart == null ? SteuerMandantenart.FIRMA : mandantenart;
        kategorien = kategorien == null ? List.of() : kategorien.stream()
                .sorted(Comparator.comparingInt(SteuerkategorieEinstellung::reihenfolge)
                        .thenComparing(SteuerkategorieEinstellung::code,
                                Comparator.nullsFirst(String::compareTo)))
                .toList();
    }

    public boolean funktionVerfuegbar() {
        return funktionAktiv && kategorien.stream()
                .anyMatch(kategorie -> kategorie.aktiv() && !kategorie.besondersSchuetzenswert());
    }
}
