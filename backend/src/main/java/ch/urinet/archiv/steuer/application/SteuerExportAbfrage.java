package ch.urinet.archiv.steuer.application;

import java.util.List;

public interface SteuerExportAbfrage {
    List<SteuerExportZeile> laden(int steuerjahr, String kategorie);
}
