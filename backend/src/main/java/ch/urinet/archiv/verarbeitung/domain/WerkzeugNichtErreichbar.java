package ch.urinet.archiv.verarbeitung.domain;

/**
 * Der Werkzeugdienst ist nicht erreichbar oder das Werkzeug liess sich nicht starten. Die Art bleibt
 * {@link Art#WERKZEUG}, damit bestehende Aufrufer unverändert reagieren; wer zwischen einem defekten Dokument und einer
 * Störung der Instanz unterscheiden muss (Kommando {@code qr-empfaenger nachtragen}, Review PR #1805), prüft den Typ.
 */
public class WerkzeugNichtErreichbar extends OcrFehlgeschlagen {

    public WerkzeugNichtErreichbar(String meldung, Throwable ursache) {
        super(Art.WERKZEUG, meldung, ursache);
    }
}
