package ch.urinet.archiv.vollstaendigkeit.application;

/** Liefert das stabile Geheimnis aus dem Schema des aktuellen Mandanten. */
public interface VollstaendigkeitIdentitaetsschluessel {

    byte[] lesenOderErstellen();
}
