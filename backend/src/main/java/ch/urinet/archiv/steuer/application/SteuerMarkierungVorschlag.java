package ch.urinet.archiv.steuer.application;

import ch.urinet.archiv.steuer.domain.SteuerMarkierung;

import java.util.UUID;

/** Interner Eingang für geprüfte KI-Steuervorschläge; keine REST-Schreiboperation. */
public interface SteuerMarkierungVorschlag {

    SteuerMarkierung vorschlagen(UUID dokumentId, SteuerMarkierungen.Angaben angaben, String erzeuger);

    /**
     * Lehnt die Markierungen des Dokuments ab, die noch {@code VORGESCHLAGEN} sind, die Quelle {@code KI_VORSCHLAG}
     * haben und zuletzt von {@code erzeuger} geschrieben wurden; die Historie bleibt (append-only).
     *
     * @return Anzahl abgelehnter Markierungen
     */
    int kiVorschlaegeVerwerfen(UUID dokumentId, String erzeuger);
}
