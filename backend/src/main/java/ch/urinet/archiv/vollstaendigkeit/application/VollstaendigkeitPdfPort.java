package ch.urinet.archiv.vollstaendigkeit.application;

import java.nio.file.Path;

/** Schreibt die PDF-Fassung desselben zur Ausgabe bestimmten Berichts wie JSON und Chat. */
public interface VollstaendigkeitPdfPort {

    void schreiben(VollstaendigkeitBerichtDaten bericht, Path ziel);
}
