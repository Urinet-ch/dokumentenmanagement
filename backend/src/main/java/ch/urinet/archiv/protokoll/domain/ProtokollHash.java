package ch.urinet.archiv.protokoll.domain;

import java.util.Objects;
import java.util.Set;

/**
 * Hash der Protokollzeilen einer Tabelle im Fenster (Req 15.1; design.md «Manifest», Wahl «SHA-256 je Zeile»): Jede
 * Zeile ergibt ein Blatt {@code SHA-256(JCS(zeile))}, die Blätter stehen in {@code protokoll_blatt}; {@code sha256} ist
 * die SHA-256 der nach {@code id} aneinandergehängten 32-Byte-Blätter (ohne Zeile die SHA-256 der leeren Folge). Wird
 * eine abgelaufene Zeile später gelöscht (Req 9.9, 10.9), bleibt ihr Blatt und damit der Nachweis der übrigen Zeilen
 * erhalten.
 */
public record ProtokollHash(long anzahl, String sha256) {

    public static final String ZUGRIFF_PROTOKOLL = "zugriff_protokoll";
    public static final String DOKUMENT_VERSION = "dokument_version";
    public static final String WISSENSSEITE_VERSION = "wissensseite_version";
    public static final String WISSENS_LOG = "wissens_log";
    public static final String BENUTZER_VERZEICHNIS = "benutzer_verzeichnis";
    public static final String KONFIGURATION_VERSION = "konfiguration_version";
    public static final String WISSENSSEITE_VERSION_DOKUMENT = "wissensseite_version_dokument";
    public static final String STEUER_NACHLAUF_VORSCHLAG = "steuer_nachlauf_vorschlag";
    public static final String STEUER_NACHLAUF_KORREKTUR = "steuer_nachlauf_korrektur";
    public static final String DOKUMENT_BEZIEHUNG = "dokument_beziehung";
    public static final String KI_PROBELAUF_ANNAHME = "ki_probelauf_annahme";
    public static final String PRUEFLAUF_ABWEICHUNG = "prueflauf_abweichung";

    public static final Set<String> BESTEHENDE_TABELLEN = Set.of(
            ZUGRIFF_PROTOKOLL, DOKUMENT_VERSION, WISSENSSEITE_VERSION, WISSENS_LOG);

    public static final Set<String> TABELLEN = Set.of(ZUGRIFF_PROTOKOLL, DOKUMENT_VERSION, WISSENSSEITE_VERSION,
            WISSENS_LOG, BENUTZER_VERZEICHNIS, KONFIGURATION_VERSION, WISSENSSEITE_VERSION_DOKUMENT,
            STEUER_NACHLAUF_VORSCHLAG, STEUER_NACHLAUF_KORREKTUR, DOKUMENT_BEZIEHUNG, KI_PROBELAUF_ANNAHME,
            PRUEFLAUF_ABWEICHUNG);

    public ProtokollHash {
        if (anzahl < 0) {
            throw new IllegalArgumentException("anzahl ist negativ");
        }
        Objects.requireNonNull(sha256, "sha256");
        Sha256.gueltig(sha256, "sha256");
    }

    /** Wurzel aus den aneinandergehängten Blättern (je 32 Byte). */
    public static ProtokollHash aus(byte[] blaetter) {
        if (blaetter.length % 32 != 0) {
            throw new IllegalArgumentException("Blätter sind nicht je 32 Byte lang");
        }
        return new ProtokollHash(blaetter.length / 32, Sha256.hexVon(blaetter));
    }
}
