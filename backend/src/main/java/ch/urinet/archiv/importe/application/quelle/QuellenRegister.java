package ch.urinet.archiv.importe.application.quelle;

import ch.urinet.archiv.importe.domain.quelle.LaufArt;
import ch.urinet.archiv.importe.domain.quelle.QuellLauf;
import ch.urinet.archiv.importe.domain.quelle.QuellLaufStatus;
import ch.urinet.archiv.importe.domain.quelle.Quelle;
import ch.urinet.archiv.importe.domain.quelle.QuellenStatus;
import ch.urinet.archiv.importe.domain.quelle.QuellenTyp;
import ch.urinet.archiv.importe.domain.quelle.Zaehler;
import ch.urinet.archiv.integration.application.mail.PostfachPort.GmailFortschritt;
import ch.urinet.archiv.integration.application.mail.MailErfassen.GmailAblehnung;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Driven Port für Quellenregister und Quellläufe (Spec 09, Requirement 10) im Schema des aktuellen Mandanten; alle
 * Aufrufe laufen in einer Transaktion.
 */
public interface QuellenRegister {

    List<Quelle> liste();

    Set<UUID> eindeutigSichtbareQuellen(Sichtregel sicht);

    /** Mit {@code sperren} gesperrt bis zum Ende der Transaktion (Start eines Laufs). */
    Optional<Quelle> finde(String code, boolean sperren);

    /** @return {@code false}, wenn der Code schon vergeben ist */
    boolean anlegen(UUID id, String code, String name, QuellenTyp typ, String konfiguration,
                    Optional<String> bemerkung);

    /**
     * Felder, die {@code null} sind, bleiben; {@code bemerkung} leer löscht sie. Leer bei veralteter Version.
     * {@code geheimnisLoeschen} verwirft es atomar mit der Änderung.
     */
    Optional<Quelle> aendern(String code, int version, QuellenStatus status, String bemerkung, String konfiguration,
                             boolean geheimnisLoeschen);

    default Optional<Quelle> aendern(String code, int version, QuellenStatus status, String bemerkung,
                                     String konfiguration) {
        return aendern(code, version, status, bemerkung, konfiguration, false);
    }

    void geheimnisSetzen(String code, byte[] chiffrat);

    /** Liefert das verschlüsselte Geheimnis nur intern an den Worker; leere Antwort, wenn keines gesetzt ist. */
    Optional<byte[]> geheimnisLaden(String code);

    /** Verwirft das gespeicherte Geheimnis und erhöht die Quellenversion. */
    void geheimnisLoeschen(String code);

    /** Gmail-Fortschritt einer Quelle; die Quelle dient als Label-Identität. */
    Optional<GmailFortschritt> gmailFortschritt(String code);

    /** Speichert UIDVALIDITY und höchste erfolgreich verarbeitete UID der Gmail-Quelle. */
    void gmailFortschrittSetzen(String code, GmailFortschritt fortschritt);

    /** Löscht den Fortschritt nach einer Änderung des Suchbereichs. */
    void gmailFortschrittLoeschen(String code);

    /** Hält abgelehnte Gmail-Anhänge mit Grund in derselben Transaktion wie Nachricht und Quelllauf fest. */
    void gmailAblehnungenEintragen(UUID laufId, String messageId, List<GmailAblehnung> ablehnungen);

    /** Der laufende Lauf der Quelle, gesperrt bis zum Ende der Transaktion (Abschluss und Uploads nacheinander). */
    Optional<QuellLauf> laufenderLauf(UUID quelleId);

    /** Legt einen laufenden Lauf an und vermerkt ihn als letzten Lauf der Quelle. */
    QuellLauf laufAnlegen(UUID quelleId, LaufArt art, Optional<String> benutzer);

    Optional<QuellLauf> lauf(UUID id, boolean sperren);

    List<QuellLauf> laeufe(UUID quelleId, int hoechstens);

    /** Quelle und ihre sichtbaren Läufe aus demselben SQL-Stand, leer wenn die Quelle nicht vollständig sichtbar ist. */
    Optional<List<QuellLauf>> sichtbareLaeufe(String code, Sichtregel sicht, int hoechstens);

    /** Beendet einen laufenden Lauf; {@code zaehler} ersetzt die Zähler, sonst bleiben sie. */
    QuellLauf laufBeenden(UUID id, QuellLaufStatus status, Optional<Zaehler> zaehler, int zusaetzlichUebersprungen,
                          List<String> meldungen);

    /**
     * Zählt Uploads eines laufenden Laufs hoch: gefunden um die Summe, dazu neu, Dublette nach Prüfsumme und Fehler.
     *
     * @return {@code false}, wenn der Lauf nicht mehr läuft (dann bleiben die Zähler)
     */
    boolean verbuchen(UUID laufId, int neu, int dublettePruefsumme, int fehler);

    /** Verweist ein Dokument auf seinen Quelllauf (10.4), mit {@code quelle} auch die Quelle des Dokuments. */
    void dokumentZuordnen(UUID dokumentId, UUID laufId, Optional<String> quelle);

    /** Zählt den ersten abgeschlossenen fachlichen Dublettenentscheid eines Dokuments im zugehörigen echten Lauf. */
    void dubletteFachlichEntschieden(UUID dokumentId, UUID dubletteId);

    /**
     * Prüfsummen, die im Mandanten zu einem nicht verworfenen Dokument gehören (10.6), das nach {@code sicht} sichtbar
     * ist (Spec 01, 2.3, 2.21); leer nur für das Import-Token, das ohne Sichtfilter fragt.
     */
    Set<String> vorhandenePruefsummen(Collection<String> sha256, Optional<Sichtregel> sicht,
                                      boolean stapelEinsehbar);
}
