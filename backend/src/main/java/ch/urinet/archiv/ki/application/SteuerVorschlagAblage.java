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

    /** Speichert vollständige Vorschläge und gibt die nicht als Markierung gespeicherten Positionen zurück. */
    List<SteuerVorschlag> vorschlaegeSpeichern(UUID dokumentId, List<SteuerVorschlag> vorschlaege);

    /**
     * Lehnt die noch unbestätigten, von der KI angelegten Markierungen des Dokuments ab, bevor ein Online-Vorschlag
     * den lokalen ersetzt; bestätigte und von Menschen gesetzte oder geänderte Markierungen bleiben.
     *
     * @return Anzahl abgelehnter Markierungen
     */
    int kiVorschlaegeVerwerfen(UUID dokumentId);

}
