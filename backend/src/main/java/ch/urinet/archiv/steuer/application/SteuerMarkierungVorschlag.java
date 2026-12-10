package ch.urinet.archiv.steuer.application;

import ch.urinet.archiv.steuer.domain.SteuerMarkierung;

import java.util.UUID;

/** Interner Eingang für geprüfte KI-Steuervorschläge; keine REST-Schreiboperation. */
public interface SteuerMarkierungVorschlag {

    SteuerMarkierung vorschlagen(UUID dokumentId, SteuerMarkierungen.Angaben angaben, String erzeuger);
}
