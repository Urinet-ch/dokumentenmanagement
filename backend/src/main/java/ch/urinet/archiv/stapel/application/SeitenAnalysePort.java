package ch.urinet.archiv.stapel.application;

import ch.urinet.archiv.stapel.domain.AnalysierteSeite;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.List;

/** Anschluss für die spätere Verarbeitung des Stapel-Originals im Auftrag. */
public interface SeitenAnalysePort {
    List<AnalysierteSeite> analysieren(Path pdf, BigDecimal leerseitenSchwelle)
            throws IOException, InterruptedException;
}
