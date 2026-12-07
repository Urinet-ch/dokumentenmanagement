package ch.urinet.archiv.dokument.application;

import ch.urinet.archiv.ablage.domain.DateiRolle;
import ch.urinet.archiv.dokument.domain.Dokument;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Driven Port: Dokumente im Schema des Mandanten der laufenden Anfrage (ADR-002). Jede Abfrage für einen Benutzer
 * filtert nach der {@link Sichtregel}, damit Treffer, Zähler und Paging unsichtbare Dokumente nie verraten (Req 2.3).
 */
public interface DokumentRepository {

    Optional<Dokument> finden(UUID id, Sichtregel regel);

    List<Dokument> finden(Collection<UUID> ids, Sichtregel regel);

    boolean sichtbar(UUID id, Sichtregel regel);

    Set<UUID> sichtbareIds(Collection<UUID> ids, Sichtregel regel);

    List<UUID> wissensquellenNachSha256(String sha256, Sichtregel regel);

    /**
     * Gesicherte Fassungen eines Dokuments (Req 10.1) mit {@code version < bisVersion}, neueste zuerst, ohne
     * Sichtregel: Der Aufrufer hat das Dokument vorher mit {@link #finden} für den Benutzer gelesen und übergibt
     * dessen Version, damit eine danach gesicherte Fassung nicht in der Liste erscheint.
     */
    List<Fassung> fassungen(UUID id, int bisVersion);

    /**
     * Pfad und Versions-ID einer Datei des sichtbaren, nicht verworfenen Dokuments (Req 14.6): {@code PDFA} aus dem
     * Dokument ({@code nr} 0), sonst die aktive Zeile in {@code dokument_datei}. Leer, wenn das Dokument unsichtbar
     * oder verworfen ist oder die Datei (noch) keine Versions-ID hat.
     */
    Optional<DateiFundstelle> dateiFinden(UUID id, Sichtregel regel, DateiRolle rolle, int nr);

    /** Eingangskorb nach A5, neueste zuerst; {@code seite} beginnt bei 0. */
    Seite<Dokument> eingangskorb(Sichtregel regel, int seite, int groesse);

    /** Alle Dokumente der Art, verworfene eingeschlossen, ohne Sichtregel (Req 9.4). */
    long anzahlMitArt(String art);

    /**
     * Sperrt die Prüfsumme bis zum Ende der Transaktion (gleichzeitige Uploads derselben Datei warten aufeinander) und
     * liefert das nicht verworfene Dokument, zu dem sie schon als Original gehört (Req 3.4), ohne Sichtregel.
     */
    Optional<UUID> dubletteSperren(String sha256);

    /** Legt ein Dokument im Status {@code NEU} an, Vertraulichkeit {@code PERSONAL} bis zur Bestätigung (Req 2.21). */
    void anlegen(NeuesDokument dokument);

    /**
     * Belegt die Art eines eben angelegten, unbestätigten Dokuments vor (Spec 02, Req 1.3: Mail ohne Anhang als
     * «Korrespondenz»), nur wenn der Mandant die Art kennt; die Sichtbarkeit bleibt bis zur Bestätigung die eines
     * unbestätigten Dokuments (Req 2.21).
     *
     * @return {@code true}, wenn die Art gesetzt wurde
     */
    boolean artVorbelegen(UUID id, String art);

    /** Schreibt die Zeile in {@code dokument_datei} sofort (vor der Ablage, Regel 3); die Versions-ID folgt danach. */
    void dateiAnlegen(NeueDatei datei);

    void dateiAbgelegt(UUID dokumentId, DateiRolle rolle, int nr, String s3Version);
}
