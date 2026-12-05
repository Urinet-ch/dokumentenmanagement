package ch.urinet.archiv.ki.application;

import ch.urinet.archiv.ki.domain.SteuerVorschlag;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.steuer.application.SteuerkategorienAbfrage;
import ch.urinet.archiv.steuer.domain.SteuerKategorie;

import java.util.List;
import java.util.UUID;

/** Naht zur Steuerkonfiguration und zum Vorschlagsspeicher aus Aufgabe 33.2. */
public interface SteuerVorschlagAblage extends SteuerkategorienAbfrage {

    List<SteuerKategorie> kategorien(MandantCode mandant);

    /** Speichert ausschliesslich Vorschläge; eine Bestätigung gehört zu einer separaten Benutzeraktion. */
    void vorschlaegeSpeichern(UUID dokumentId, List<SteuerVorschlag> vorschlaege);

}
