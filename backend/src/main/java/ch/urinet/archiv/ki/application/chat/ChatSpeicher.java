package ch.urinet.archiv.ki.application.chat;

import ch.urinet.archiv.ki.domain.chat.Aufgeraeumt;
import ch.urinet.archiv.ki.domain.chat.ChatAntwort;
import ch.urinet.archiv.ki.domain.chat.ChatBewertung;
import ch.urinet.archiv.ki.domain.chat.ChatSteuerBewertung;
import ch.urinet.archiv.ki.domain.chat.Chatmodus;
import ch.urinet.archiv.ki.domain.chat.Gespraech;
import ch.urinet.archiv.ki.domain.chat.GespraechKopf;
import ch.urinet.archiv.ki.domain.chat.ChatNachricht;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;

/**
 * Driven Port: {@code chat_gespraech} und {@code chat_nachricht} des Mandanten aus dem Kontext (Changeset 027).
 * {@code benutzer} ist die Benutzer-ID (Claim {@code sub}) wie im Zugriffsprotokoll.
 */
public interface ChatSpeicher {

    /** Sperrt die Fragen des Benutzers bis zum Ende der laufenden Transaktion (Zählen und Speichern ohne Wettlauf). */
    void benutzerSperren(String benutzer);

    /**
     * Modus des Gesprächs, wenn es dem Benutzer gehört (sonst leer). Sperrt es dann bis zum Ende der Transaktion gegen
     * den Aufräumer.
     */
    Optional<Chatmodus> gespraechSperren(UUID gespraech, String benutzer);

    /**
     * Zeit der {@code grenze}-neuesten Frage des Benutzers nach {@code seit}; leer, wenn es weniger als {@code grenze}
     * Fragen sind.
     */
    Optional<Instant> grenzFrage(String benutzer, Instant seit, int grenze);

    /** Zählt eine angenommene Frage ohne deren Inhalt zu speichern. */
    void frageRegistrieren(UUID lauf, UUID gespraech, String benutzer, Instant zeit);

    /** Sperrt Analyse-Vorschläge für das gesamte Gespräch vor der Ausführung eines Steuerwerkzeugs. */
    void steuerwerkzeugVormerken(UUID gespraech, UUID lauf);

    /** Sperrt einen nicht persistierten Steuerlauf nur, wenn er dem Benutzer gehört und als Steuerlauf markiert ist. */
    boolean steuerlaufBewertungSperren(UUID lauf, String benutzer);

    /** Legt eine Bewertung eines Steuerlaufs an oder ersetzt sie. */
    void steuerBewertungSpeichern(ChatSteuerBewertung bewertung);

    /**
     * Speichert einen nicht steuerlichen Durchgang atomar und ersetzt dessen Rate-Limit-Eintrag. {@code wiederholung} ist
     * die ID des Versuchs oder {@code null} ohne Idempotenzschlüssel.
     */
    long durchgangSpeichern(UUID lauf, UUID gespraech, String frage, Instant frageZeit, ChatAntwort antwort,
                            Instant antwortZeit, UUID wiederholung);

    /** Gespeicherte Antwort eines Versuchs, nur aus einem Gespräch des Benutzers. */
    Optional<WiederholteAntwort> wiederholteAntwort(UUID wiederholung, String benutzer);

    void gespraechAnlegen(UUID id, String benutzer, String titel, Chatmodus modus, Instant zeit);

    /** Gespräch im Modus {@link Chatmodus#ARCHIV}. */
    default void gespraechAnlegen(UUID id, String benutzer, String titel, Instant zeit) {
        gespraechAnlegen(id, benutzer, titel, Chatmodus.ARCHIV, zeit);
    }

    /**
     * ID des neuesten Gesprächs des Benutzers im Modus ohne jede Nachricht (angelegt über
     * {@code POST /chat/gespraeche}, noch nicht gefragt), sperrt es bis zum Ende der Transaktion.
     */
    Optional<UUID> leeresGespraechSperren(String benutzer, Chatmodus modus);

    /** Setzt den Titel eines Gesprächs ohne Nachrichten; ein Gespräch mit Nachrichten behält seinen Titel. */
    void titelSetzenWennLeer(UUID gespraech, String titel);

    /** Die letzten {@code anzahl} Nachrichten mit Quellen, älteste zuerst; Wissen wird bei Bedarf ausgeschlossen. */
    List<ChatNachricht> verlaufNachrichten(UUID gespraech, int anzahl, boolean wissen);

    /** Werkzeugname und Dokument-IDs aus gespeicherten Ergebnissen, in Gesprächsreihenfolge. */
    List<ChatWerkzeugDokument> werkzeugDokumente(UUID gespraech);

    /** Speichert die Frage und setzt {@code geaendert}. */
    void frageSpeichern(UUID gespraech, String frage, Instant zeit);

    /** Speichert die Antwort und liefert ihre ID, in einer eigenen Transaktion. */
    long antwortSpeichern(UUID gespraech, ChatAntwort antwort, Instant zeit);

    /** Die neuesten {@code anzahl} Gespräche des Benutzers nach {@code geaendert}. */
    List<GespraechKopf> gespraeche(String benutzer, int anzahl);

    /** Das Gespräch mit Nachrichten, nur wenn es dem Benutzer gehört. */
    Optional<Gespraech> gespraech(UUID id, String benutzer);

    /** Sperrt das eigene Gespräch und liest den Kontext bis zur Antwort in der laufenden Transaktion. */
    Optional<ChatAnalyseDaten> analyseDaten(long nachrichtId, String benutzer);

    /** Sperrt die Antwort nur, wenn sie im eigenen Gespräch liegt und den Status {@code OK} hat. */
    boolean bewertbareAntwortSperren(long nachrichtId, String benutzer);

    /** Bewertung einer eigenen, bewertbaren Antwort. */
    Optional<ChatBewertung> bewertung(long nachrichtId, String benutzer);

    /** Registriert einen Bewertungsversuch; leer bedeutet Erfolg, andernfalls die verbleibende Wartezeit in Sekunden. */
    OptionalLong bewertungVersuchRegistrieren(String benutzer, Instant jetzt, int grenze, Instant seit);

    /** Legt eine Bewertung an oder aktualisiert die bestehende, ohne {@code erstellt} zu ändern. */
    void bewertungSpeichern(ChatBewertung bewertung, String benutzer);

    /** Entfernt die Bewertung der eigenen Antwort. */
    boolean bewertungLoeschen(long nachrichtId, String benutzer);

    /** Löscht Nachrichten mit {@code zeit} vor {@code grenze}, danach Gespräche ohne Nachrichten (Requirement 5.4). */
    Aufgeraeumt aufraeumen(Instant grenze);

    /** Bereinigt abgelaufene Steuerlauf-Verknüpfungen und Bewertungsversuche sowie präzise alte Bewertungszeiten. */
    int steuerlaufLimitsAufraeumen(Instant grenze);
}
