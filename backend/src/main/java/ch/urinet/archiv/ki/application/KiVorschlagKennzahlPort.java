package ch.urinet.archiv.ki.application;

/** Zählt unvollständige Erfassungsvorschläge, ohne Dokument- oder Mandantenmerkmale als Tags zu erfassen. */
public interface KiVorschlagKennzahlPort {

    void unvollstaendig();
}
