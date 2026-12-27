package ch.urinet.archiv.dokument.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Metadaten eines Dokuments, wie sie ein Benutzer lesen darf, der es sieht (Req 2.3). {@code vertraulichkeit} ist die
 * gespeicherte Vertraulichkeit; ohne bestätigte Art wirkt {@code PERSONAL} ({@link #wirksameVertraulichkeit()},
 * Req 2.21). {@code zusatz} sind die freien Zusatzfelder als JSON-Objekt (Req 9.5). Für den Eingangskorb (Req 8.1,
 * 8.7) kommen Fehlertext, PDF/A-Kennzeichen, Seitenzahl, Partner sowie Vorschlag und Sicherheiten der KI als JSON
 * hinzu (Aufgabe 3.6). {@code finanz} und {@code vertrag} sind die gespeicherten Angaben der Gruppen, {@code null} ohne
 * Zeile; die Bestätigung ersetzt sie ganz, darum muss die Oberfläche sie kennen. {@code dateiname} ist der Name der
 * empfangenen Datei, eine Herkunftsangabe und kein Titel, {@code null} ohne Namen (Req 3.9, 3.11).
 */
public record Dokument(UUID id, String art, String titel, LocalDate datum, Instant eingang, String quelle,
                       List<String> tags, String vertraulichkeit, String personBenutzer, String erstelltVon,
                       DokumentStatus status, Instant bestaetigt, Integer geschaeftsjahr, LocalDate aufbewahrenBis,
                       LocalDate sperreBis, boolean fristAbgelaufen, String zusatz, int version, String fehler,
                       boolean pdfaFehlt, Integer seiten, UUID partnerId, String partnerName, String kiVorschlag,
                       String kiSicherheit, String projekt, String dateiname, DokumentFinanz finanz,
                       DokumentVertrag vertrag, UUID stapelId, Integer stapelVon, Integer stapelBis,
                       String lokalesModell, Instant lokalBereitgestelltAm) {

    public static final String PERSONAL = "PERSONAL";

    public Dokument(UUID id, String art, String titel, LocalDate datum, Instant eingang, String quelle,
                    List<String> tags, String vertraulichkeit, String personBenutzer, String erstelltVon,
                    DokumentStatus status, Instant bestaetigt, Integer geschaeftsjahr, LocalDate aufbewahrenBis,
                    LocalDate sperreBis, boolean fristAbgelaufen, String zusatz, int version, String fehler,
                    boolean pdfaFehlt, Integer seiten, UUID partnerId, String partnerName, String kiVorschlag,
                    String kiSicherheit, String projekt, String dateiname, DokumentFinanz finanz,
                    DokumentVertrag vertrag, UUID stapelId, Integer stapelVon, Integer stapelBis) {
        this(id, art, titel, datum, eingang, quelle, tags, vertraulichkeit, personBenutzer, erstelltVon, status,
                bestaetigt, geschaeftsjahr, aufbewahrenBis, sperreBis, fristAbgelaufen, zusatz, version, fehler,
                pdfaFehlt, seiten, partnerId, partnerName, kiVorschlag, kiSicherheit, projekt, dateiname, finanz,
                vertrag, stapelId, stapelVon, stapelBis, null, null);
    }

    public Dokument(UUID id, String art, String titel, LocalDate datum, Instant eingang, String quelle,
                    List<String> tags, String vertraulichkeit, String personBenutzer, String erstelltVon,
                    DokumentStatus status, Instant bestaetigt, Integer geschaeftsjahr, LocalDate aufbewahrenBis,
                    LocalDate sperreBis, boolean fristAbgelaufen, String zusatz, int version, String fehler,
                    boolean pdfaFehlt, Integer seiten, UUID partnerId, String partnerName, String kiVorschlag,
                    String kiSicherheit, String projekt, String dateiname, DokumentFinanz finanz,
                    DokumentVertrag vertrag, UUID stapelId, Integer stapelVon, Integer stapelBis,
                    String lokalesModell) {
        this(id, art, titel, datum, eingang, quelle, tags, vertraulichkeit, personBenutzer, erstelltVon, status,
                bestaetigt, geschaeftsjahr, aufbewahrenBis, sperreBis, fristAbgelaufen, zusatz, version, fehler,
                pdfaFehlt, seiten, partnerId, partnerName, kiVorschlag, kiSicherheit, projekt, dateiname, finanz,
                vertrag, stapelId, stapelVon, stapelBis, lokalesModell, null);
    }

    public Dokument {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(status, "status");
        tags = tags == null ? List.of() : List.copyOf(tags);
    }

    public boolean bestaetigtesDokument() {
        return bestaetigt != null;
    }

    public String wirksameVertraulichkeit() {
        return bestaetigtesDokument() ? vertraulichkeit : PERSONAL;
    }
}
