package ch.urinet.archiv.konfiguration.domain;

import java.util.List;

public record SteuerkategorieEinstellung(String code, String name, String beschreibung,
                                         SteuerAnwendungsbereich bereich, SteuerKategorieStatus status,
                                         SteuerVertraulichkeit mindestVertraulichkeit,
                                         boolean besondersSchuetzenswert, int reihenfolge,
                                         List<String> dokumentarten) {
    public SteuerkategorieEinstellung {
        dokumentarten = dokumentarten == null ? List.of() : List.copyOf(dokumentarten);
    }

    public boolean aktiv() {
        return status == SteuerKategorieStatus.AKTIV;
    }

    public boolean gesperrt() {
        return status == SteuerKategorieStatus.GESPERRT_SCHUTZ_33_3;
    }
}
