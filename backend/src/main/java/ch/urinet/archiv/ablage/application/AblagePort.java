package ch.urinet.archiv.ablage.application;

import ch.urinet.archiv.ablage.domain.AbgelegteDatei;
import ch.urinet.archiv.ablage.domain.Ablageort;
import ch.urinet.archiv.ablage.domain.Ansicht;
import ch.urinet.archiv.ablage.domain.ArchiviertesDokument;
import ch.urinet.archiv.ablage.domain.Dateipruefung;
import ch.urinet.archiv.ablage.domain.DateiSchluessel;
import ch.urinet.archiv.ablage.domain.DateiStrom;
import ch.urinet.archiv.ablage.domain.Kopie;
import ch.urinet.archiv.ablage.domain.ManifestDatei;
import ch.urinet.archiv.ablage.domain.ManifestTeil;
import ch.urinet.archiv.ablage.domain.MandantAblageAbbau;
import ch.urinet.archiv.ablage.domain.Objektversion;
import ch.urinet.archiv.ablage.domain.SperrAenderung;
import ch.urinet.archiv.ablage.domain.SicherungsSperre;
import ch.urinet.archiv.ablage.domain.SteuerMappeDatei;
import ch.urinet.archiv.ablage.domain.StapelSchluessel;
import ch.urinet.archiv.ablage.domain.Versionsseite;
import ch.urinet.archiv.ablage.domain.Sperrvorgabe;
import ch.urinet.archiv.ablage.domain.VorsignierteUrl;
import ch.urinet.archiv.ablage.domain.ZuArchivieren;
import ch.urinet.archiv.mandant.domain.MandantCode;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Driven Port der Ablage im Object Storage (design.md «Ablage»; ADR-011, Req 16.13): Adapter {@code S3Ablage}, Dev-Stub
 * im Dateisystem über {@code archiv.ablage.stub}. Der Bucket folgt aus dem Mandanten ({@code <präfix><code>}).
 * Kein Aufruf setzt den Bypass-Header, verkürzt eine Sperre oder überschreibt eine archivierte Datei. Beim expliziten
 * Mandanten-Abbau werden nur Versionen ohne aktive Object-Lock-Sperre gelöscht.
 */
public interface AblagePort {

    /** Obergrenze eines Manifest-Teils beim Lesen (8 MiB). */
    int MANIFEST_MAX_GROESSE = 8 * 1024 * 1024;


    /** Legt eine Datei unter {@code eingang/} ohne Sperre ab (Req 6.2) und liefert Versions-ID und SHA-256. */
    AbgelegteDatei ablegenEingang(MandantCode mandant, DateiSchluessel schluessel, InputStream inhalt, long laenge);

    /**
     * Wie {@link #ablegenEingang(MandantCode, DateiSchluessel, InputStream, long)} für eine Datei, die schon auf der
     * Platte liegt (Upload, Aufgabe 2.4); der S3-Adapter lädt sie ohne weitere Kopie hoch.
     *
     * @throws ch.urinet.archiv.gemeinsam.domain.FachFehler {@code SPEICHER_NICHT_ERREICHBAR}, wenn der Object Storage
     *                                                      nicht antwortet oder mit 5xx ablehnt
     */
    default AbgelegteDatei ablegenEingang(MandantCode mandant, DateiSchluessel schluessel, Path datei) {
        try (InputStream inhalt = Files.newInputStream(datei)) {
            return ablegenEingang(mandant, schluessel, inhalt, Files.size(datei));
        } catch (IOException e) {
            throw new UncheckedIOException("Datei konnte nicht gelesen werden: " + schluessel.pfad(Ablageort.EINGANG), e);
        }
    }

    /**
     * Kopiert die Dateien eines Dokuments nach {@code archiv/}, vergleicht je Kopie die SHA-256 und sperrt sie nur bei
     * gesetzlicher Pflicht in GOVERNANCE (Req 6.3, 6.9, 6.12). Übernimmt eine vorhandene, korrekte Kopie; löscht eine
     * fehlerhafte, ungesperrte Kopie über ihre Versions-ID. Löscht {@code eingang/} nicht (das macht
     * {@link AblageService} erst nach dem Festhalten).
     *
     * @throws ch.urinet.archiv.ablage.domain.ArchivierungAbgebrochen bei abweichender Prüfsumme oder nicht gesetzter
     *                                                              Sperre (Req 6.4)
     */
    ArchiviertesDokument archivieren(MandantCode mandant, List<ZuArchivieren> dateien, Sperrvorgabe vorgabe);

    /**
     * Setzt oder verlängert die Sperre der angegebenen Versionen unter {@code archiv/} nach der Vorgabe (Req 9.7); ein
     * früheres Datum verkürzt nie, sondern ergibt {@code KONFLIKT}.
     */
    List<SperrAenderung> sperreVerlaengern(MandantCode mandant, List<AbgelegteDatei> dateien, Sperrvorgabe vorgabe);

    /** Löscht alle Versionen und Löschmarken unter {@code eingang/<jahr>/<docId>/}; nichts ausserhalb von {@code eingang/}. */
    void loeschenEingang(MandantCode mandant, int jahr, UUID docId);

    /**
     * Legt ein Stapel-Original unter {@code eingang/stapel/<stapelId>.pdf} ohne Sperre ab (Spec 09, Req 5.3) und liefert
     * Versions-ID und SHA-256.
     */
    AbgelegteDatei ablegenStapelEingang(MandantCode mandant, UUID stapelId, Path datei);

    /**
     * Stapel-Original nach {@code archiv/} (Spec 09, Req 5.4, 5.8): kopiert genau die Version {@code eingangVersionId}
     * von {@link StapelSchluessel#eingang()} nach {@link StapelSchluessel#archiv()}, vergleicht die SHA-256 und sperrt
     * nur bei gesetzlicher Pflicht in GOVERNANCE, mit denselben Regeln wie {@link #archivieren} (Übernahme einer
     * korrekten Kopie bei einem neuen Versuch, keine Änderung einer gesperrten Version). Löscht {@code eingang/} nicht.
     *
     * @throws ch.urinet.archiv.ablage.domain.ArchivierungAbgebrochen bei abweichender Prüfsumme oder nicht gesetzter
     *                                                              Sperre
     */
    AbgelegteDatei archivierenStapel(MandantCode mandant, StapelSchluessel schluessel, String eingangVersionId,
                                     String sha256, Sperrvorgabe vorgabe);

    /** Löscht alle Versionen und Löschmarken genau unter {@code eingang/stapel/<stapelId>.pdf}; sonst nichts. */
    void loeschenStapelEingang(MandantCode mandant, UUID stapelId);

    /**
     * Adresse nur für GET auf genau diese Versions-ID, höchstens 5 Minuten gültig (Req 14.6). {@code VORSCHAU} setzt
     * Content-Type (aus der Endung) und {@code inline}, damit der Browser die Datei anzeigt; {@code DOWNLOAD} setzt
     * {@code attachment} mit sicherem Dateinamen.
     */
    VorsignierteUrl vorsignierteUrl(MandantCode mandant, Ablageort ort, DateiSchluessel schluessel, String versionId,
                                    Ansicht ansicht);

    /**
     * Öffnet genau diese Version zum Streamen durch die API (Spec 03, Aufgabe 11.8, Req 13.2): Datenstrom und Länge aus
     * den Objektdaten; nichts wird in den Speicher geladen, der Aufrufer liest in Blöcken und schliesst den Strom.
     * Ist der Object Storage nicht erreichbar oder antwortet mit 5xx, kommt {@code SPEICHER_NICHT_ERREICHBAR}; fehlt die
     * Version, {@code NICHT_GEFUNDEN}.
     */
    DateiStrom oeffnen(MandantCode mandant, Ablageort ort, DateiSchluessel schluessel, String versionId);

    /** Wie {@link #vorsignierteUrl(MandantCode, Ablageort, DateiSchluessel, String, Ansicht)} als Download. */
    default VorsignierteUrl vorsignierteUrl(MandantCode mandant, Ablageort ort, DateiSchluessel schluessel,
                                            String versionId) {
        return vorsignierteUrl(mandant, ort, schluessel, versionId, Ansicht.DOWNLOAD);
    }

    /**
     * Legt einen Teil des Tages-Manifests unter {@code manifest/} ab, gesperrt im konfigurierten Modus (Standard und ab
     * Stufe B fest COMPLIANCE, Req 6.11) bis zum spätesten {@code aufbewahren_bis}, ohne Frist 10 Jahre (Req 15.4).
     * Liegt dort schon derselbe Inhalt, gilt er als abgelegt; ein anderer Inhalt, eine weitere Version oder eine
     * Löschmarke bricht ab (ein Manifest je Datum, jeder Schlüssel nur einmal geschrieben).
     */
    AbgelegteDatei ablegenManifest(MandantCode mandant, LocalDate datum, ManifestTeil teil, byte[] inhalt,
                                   Optional<LocalDate> spaetestesAufbewahrenBis);

    /**
     * Liest den Manifest-Teil über seinen Schlüssel, leer, wenn er fehlt (auch wenn unter dem Schlüssel nur
     * Löschmarken liegen). Die zurückgegebene Versions-ID ist nur Zusatzinformation: Nach einer Wiederherstellung ist
     * sie neu vergeben; Prüflauf und Export vergleichen die gelesene SHA-256 mit dem festgehaltenen Hash. {@link
     * ManifestDatei#weitere()} zählt weitere Versionen und Löschmarken. Teile über {@link #MANIFEST_MAX_GROESSE}
     * brechen ab, damit der Heap begrenzt bleibt (Req 16.18). Ist die älteste Version nicht eindeutig, bricht der
     * Aufruf mit {@code MehrdeutigeVersion} ab; ist der Object Storage vorübergehend gestört, mit {@code AblageGestoert}
     * (Prüflauf, Aufgabe 5.3).
     */
    Optional<ManifestDatei> lesenManifest(MandantCode mandant, LocalDate datum, ManifestTeil teil);

    /**
     * Lädt genau diese Version einer Datei aus {@code eingang/} nach {@code ziel} (darf noch nicht bestehen) und prüft
     * ihre SHA-256 gegen die bei Eingang festgehaltene (Regel 3, Aufgabe 2.6); weicht sie ab, löscht der Aufruf
     * {@code ziel} und bricht ab. Die Datei im Object Storage bleibt unverändert.
     */
    void lesenEingang(MandantCode mandant, DateiSchluessel schluessel, String versionId, String sha256, Path ziel);

    /** Legt das Vorschaubild einer Seite unter {@code vorschau/<docId>/<seite>.png} ohne Sperre ab (Aufgabe 2.6). */
    AbgelegteDatei ablegenVorschau(MandantCode mandant, UUID docId, int seite, Path datei);

    /**
     * Liest das Vorschaubild einer Seite (neueste Version unter {@code vorschau/<docId>/<seite>.png}, Aufgabe 3.6);
     * fehlt es, leer. Die Vorschau ist regenerierbar und darum ohne Prüfsumme in der Datenbank. Der Aufrufer schliesst
     * den Datenstrom.
     */
    Optional<InputStream> lesenVorschau(MandantCode mandant, UUID docId, int seite);

    /**
     * Legt die Originaldatei eines CSV-Imports unter {@code importe/<laufId>.csv} ohne Sperre ab (Req 13.8,
     * Aufgabe 4.3); die SHA-256 der abgelegten Datei steht in {@link AbgelegteDatei#sha256()}.
     */
    AbgelegteDatei ablegenImport(MandantCode mandant, UUID laufId, Path datei);

    /**
     * Löscht alle Versionen und Löschmarken der abgeleiteten Dateien eines Dokuments, also von
     * {@code eingang/<jahr>/<docId>/pdfa.pdf} und unter {@code vorschau/<docId>/}, ausser den Versionen in
     * {@code behalten} (Schlüssel und Versions-ID). Originale und Arbeitsfassungen berührt der Aufruf nie. So bleiben
     * nach einem erneuten Versuch der Verarbeitung keine doppelten Dateien (Aufgabe 2.6).
     *
     * @return Anzahl gelöschter Versionen und Löschmarken
     */
    default int abgeleiteteBereinigen(MandantCode mandant, int jahr, UUID docId, Collection<AbgelegteDatei> behalten) {
        return abgeleiteteBereinigen(mandant, jahr, docId, behalten, () -> { });
    }

    /**
     * Wie {@link #abgeleiteteBereinigen(MandantCode, int, UUID, Collection)}, aber {@code vorDemLoeschen} läuft nach dem
     * Auflisten und vor dem ersten Löschen, nur wenn es etwas zu löschen gibt. Wirft er, löscht der Aufruf nichts und
     * gibt die Ausnahme weiter. So prüft ein Handler seinen Anspruch, ohne die Sperre über die Aufrufe an den Object
     * Storage zu halten: Was beim Auflisten schon da war, stammt nicht von einem späteren Lauf mit gültigem Anspruch.
     */
    int abgeleiteteBereinigen(MandantCode mandant, int jahr, UUID docId, Collection<AbgelegteDatei> behalten,
                              Runnable vorDemLoeschen);

    /**
     * Prüflauf (Req 15.5): liest genau diese Version unter {@code archiv/} oder {@code manifest/} stromweise und
     * liefert SHA-256, Grösse und {@code retainUntil}. Leer, wenn die Version fehlt oder eine Löschmarke ist.
     */
    Optional<Dateipruefung> pruefen(MandantCode mandant, String schluessel, String versionId);

    /**
     * Eine Seite aller Versionen und Löschmarken unter {@code praefix} ({@code archiv/}, {@code manifest/} oder
     * {@code eingang/}), höchstens {@code anzahl}, fortgesetzt nach {@code ab}.
     */
    Versionsseite versionen(MandantCode mandant, String praefix, Optional<Versionsseite.Marke> ab, int anzahl);

    /** Summe der Grössen aller gespeicherten Objektversionen im Bucket des Mandanten. */
    long speicherbedarf(MandantCode mandant);

    /** Object-Lock-Angaben einer Version für das Sicherungsinventar; {@code eingang/} hat keine Sperre. */
    Optional<SicherungsSperre> sicherungsSperre(MandantCode mandant, Objektversion version);

    /**
     * Restore-Probe (Req 16.27): versucht genau diese Version unter {@code archiv/} oder {@code manifest/} ohne
     * Bypass-Header zu löschen. {@code false} bedeutet, dass der Object Storage den Löschversuch wegen Object Lock
     * verweigert hat; andere Fehler werden weitergegeben.
     */
    boolean loeschprobe(MandantCode mandant, String schluessel, String versionId);

    /**
     * Prüflauf (Req 15.9): verlängert die aktive Sperre dieser Version unter {@code archiv/} oder {@code manifest/} bis
     * {@code bis}, im bisherigen Modus und gekappt auf die Höchstfrist des Bereichs. Ohne aktive Sperre setzt der
     * Aufruf keine neue ({@code KEINE_SPERRE}); eine längere Sperre bleibt ({@code UNVERAENDERT}), nie verkürzt.
     */
    SperrAenderung sperreVerlaengernBis(MandantCode mandant, String schluessel, String versionId, Instant bis);

    /**
     * Jahresexport (Spec 02, Req 7.1): kopiert genau diese Version unter {@code archiv/} oder {@code manifest/}
     * stromweise nach {@code ziel} (bleibt offen) und liefert SHA-256 und Grösse der kopierten Bytes. Das Lesen läuft
     * innerhalb des Aufrufs, damit die Zeitgrenze des Object Storage auch den Inhalt begrenzt; ein zweiter Versuch
     * innerhalb des Aufrufs schreibt nie ein zweites Mal nach {@code ziel}, sondern bricht ab.
     */
    Kopie kopieren(MandantCode mandant, String schluessel, String versionId, OutputStream ziel);

    /** Grösse einer bestimmten archivierten Version, ohne deren Inhalt zu lesen. */
    long dateigroesse(MandantCode mandant, String schluessel, String versionId);

    /** Legt eine PDF-Mappe unter {@code steuer-mappen/<id>.pdf} ab, ohne sie zu sperren oder zu löschen. */
    AbgelegteDatei steuerMappeAblegen(MandantCode mandant, UUID id, Path datei);

    /** Streamt genau eine Version aus {@code steuer-mappen/} in die API-Antwort. */
    Kopie steuerMappeKopieren(MandantCode mandant, String schluessel, String versionId, OutputStream ziel);

    /**
     * Sicherungsexport: liest eine Version unter {@code archiv/}, {@code manifest/} oder {@code eingang/} stromweise.
     */
    Kopie sicherungsKopie(MandantCode mandant, String schluessel, String versionId, OutputStream ziel);

    /**
     * Liest einen Manifest-Teil nach Schlüssel und erwarteter SHA-256. Die Versions-ID aus der Datenbank wird bewusst
     * nicht verwendet, weil sie nach einer Wiederherstellung auf die Quelle statt auf den Ziel-Bucket zeigt.
     */
    Kopie sicherungsManifestKopie(MandantCode mandant, String schluessel, String sha256, OutputStream ziel);

    /**
     * Jahresexport (Spec 02, Req 7.1): öffnet {@code exporte/<exportId>.zip} zum stromweisen Schreiben, ohne Sperre.
     */
    Exportziel exportSchreiben(MandantCode mandant, UUID exportId);

    /** OKF-Export der Wissensbasis unter {@code exporte/wissen-<id>.zip}, mit demselben Lebenszyklus. */
    Exportziel wissensExportSchreiben(MandantCode mandant, UUID exportId);

    /**
     * Jahresexport (Spec 02, Req 7.2): Download-Adresse nur für GET auf genau diese Version unter {@code exporte/},
     * gültig bis {@code gueltigBis} (höchstens 7 Tage, Grenze von SigV4), mit {@code dateiname} als Name beim Speichern.
     */
    VorsignierteUrl exportUrl(MandantCode mandant, String schluessel, String versionId, Instant gueltigBis,
                              String dateiname);

    /** Streamt genau diese ZIP-Version aus {@code exporte/} in die API-Antwort. */
    Kopie exportKopieren(MandantCode mandant, String schluessel, String versionId, OutputStream ziel);

    /**
     * Prüft, dass {@code schluessel} unter {@code exporte/} im Bucket noch die aktuelle Version {@code versionId} mit
     * genau {@code groesse} Bytes ist (nicht abgelaufen, keine Löschmarke); ändert nichts.
     */
    boolean exportVorhanden(MandantCode mandant, String schluessel, String versionId, long groesse);

    /**
     * Jahresexport (design.md «Jahresexport»): stellt sicher, dass der Bucket alles unter {@code exporte/} nach
     * {@link ch.urinet.archiv.ablage.domain.Exportdatei#LEBENSZYKLUS_TAGE} Tagen entfernt (auch ältere Versionen und
     * unvollständige Uploads); andere Regeln des Buckets bleiben unverändert. Idempotent.
     */
    void exportLebenszyklusSichern(MandantCode mandant);

    /**
     * Entfernt alle nicht gesperrten Versionen und Löschmarken aus dem Bucket dieses Mandanten. Aktive Object-Lock-
     * Sperren unter {@code archiv/} und {@code manifest/} bleiben erhalten; ein Bypass wird nie verwendet.
     */
    MandantAblageAbbau mandantAbbauen(MandantCode mandant, Instant jetzt);

    /** Vorschau des Mandanten-Abbaus ohne Veränderungen: zählt löschbare Versionen und listet aktive Sperren. */
    MandantAblageAbbau mandantAbbauPlanen(MandantCode mandant, Instant jetzt);
}
