package ch.urinet.archiv.stapel.application;

import ch.urinet.archiv.stapel.domain.StapelEntscheid;
import ch.urinet.archiv.stapel.domain.StapelStatus;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Driven Port des Abschlusses eines Stapels (Spec 09, Aufgabe 28.9): Tabellen {@code stapel} und {@code dokument} im
 * Schema des Mandanten aus dem Kontext, nur in der Transaktion des Aufrufers, jede Abfrage mit eigener Zeitgrenze.
 * Schreibende Methoden ändern nur einen Stapel in {@code GETRENNT} und liefern sonst {@code false}.
 */
public interface StapelAbschlussPort {

    /** Stapel mit seinen Dokumenten (alle Status); leer, wenn er im Mandanten nicht besteht. */
    Optional<Stand> laden(UUID stapelId);

    /** Wie {@link #laden(UUID)}, aber mit Zeilensperre für eine Änderung der Aufbewahrung. */
    Optional<Stand> ladenUndSperren(UUID stapelId);

    /** Stapel, aus dem das Dokument stammt; leer ohne Stapel. */
    Optional<UUID> stapelVon(UUID dokumentId);

    /**
     * Merkt den Schlüssel unter {@code archiv/} vor, bevor kopiert wird; der Prüflauf meldet eine Version unter diesem
     * Schlüssel dann nicht als fremd, solange sie noch nicht festgehalten ist (wie {@code ARCHIVIERUNG} bei Dokumenten).
     */
    boolean archivierungBeginnen(UUID stapelId, String archivSchluessel);

    /** Status {@code ABGESCHLOSSEN} mit Versions-ID, Sperre, Vorgabe der Aufbewahrung und Meldung im Stapelprotokoll. */
    boolean festhalten(UUID stapelId, String archivSchluessel, String archivVersion, LocalDate sperreBis,
                       boolean gesetzlichePflicht, LocalDate aufbewahrenBis, String meldung);

    /** Führt die Aufbewahrungsvorgabe eines abgeschlossenen Stapels monoton nach. */
    boolean aufbewahrungNachfuehren(UUID stapelId, LocalDate sperreBis, boolean gesetzlichePflicht,
                                    LocalDate aufbewahrenBis);

    /** Status {@code VERWORFEN} mit Meldung im Stapelprotokoll (Req 5.5), bevor das Original gelöscht wird. */
    boolean verwerfen(UUID stapelId, String meldung);

    /**
     * Hängt eine Meldung an das Stapelprotokoll, wenn sie dort noch nicht steht (idempotent), nur solange der Stapel
     * {@code GETRENNT} ist: Ein gescheiterter doppelter Auftrag meldet nach dem Abschluss durch einen anderen nichts.
     */
    void melden(UUID stapelId, String meldung);

    /**
     * Stand eines Stapels: Prüfsumme und Version des Originals unter {@code eingang/} (aus dem Empfang, Aufgabe 28.5),
     * der vorgemerkte Schlüssel unter {@code archiv/} und die Dokumente des Stapels.
     */
    record Stand(UUID id, StapelStatus status, String sha256, long groesse, String eingangSchluessel,
                 Optional<String> eingangVersion, Instant empfangen, Optional<String> archivSchluessel,
                 Optional<String> archivVersion, LocalDate sperreBis, boolean gesetzlichePflicht,
                 LocalDate aufbewahrenBis, List<StapelEntscheid.Dokument> dokumente) {
        public Stand {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(status, "status");
            Objects.requireNonNull(sha256, "sha256");
            Objects.requireNonNull(eingangSchluessel, "eingangSchluessel");
            Objects.requireNonNull(eingangVersion, "eingangVersion");
            Objects.requireNonNull(empfangen, "empfangen");
            Objects.requireNonNull(archivSchluessel, "archivSchluessel");
            Objects.requireNonNull(archivVersion, "archivVersion");
            dokumente = List.copyOf(dokumente);
        }
    }
}
