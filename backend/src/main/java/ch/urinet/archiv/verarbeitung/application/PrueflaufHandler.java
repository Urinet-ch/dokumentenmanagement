package ch.urinet.archiv.verarbeitung.application;

import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.ablage.domain.AblageGestoert;
import ch.urinet.archiv.ablage.domain.Dateipruefung;
import ch.urinet.archiv.ablage.domain.ManifestTeil;
import ch.urinet.archiv.ablage.domain.SperrAenderung;
import ch.urinet.archiv.ablage.domain.Sperrfrist;
import ch.urinet.archiv.ablage.domain.Sperrpflege;
import ch.urinet.archiv.ablage.domain.Sperrvorgabe;
import ch.urinet.archiv.ablage.domain.Stufe;
import ch.urinet.archiv.ablage.domain.Objektversion;
import ch.urinet.archiv.ablage.domain.Versionsseite;
import ch.urinet.archiv.dokument.application.DokumentPrueflaufPort.Bekannt;
import ch.urinet.archiv.dokument.application.DokumentPrueflaufPort.Datei;
import ch.urinet.archiv.dokument.application.DokumentPrueflaufPort.Pruefdokument;
import ch.urinet.archiv.dokument.domain.DokumentStatus;
import ch.urinet.archiv.gemeinsam.domain.Ursachen;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.ManifestVergleich.Eintraege;
import ch.urinet.archiv.verarbeitung.application.ManifestVergleich.Eintrag;
import ch.urinet.archiv.verarbeitung.application.ManifestVergleich.Fenster;
import ch.urinet.archiv.verarbeitung.application.ManifestVergleich.Manifest;
import ch.urinet.archiv.verarbeitung.application.ManifestVergleich.Unbrauchbar;
import ch.urinet.archiv.verarbeitung.application.PrueflaufRegister.Abweichung;
import ch.urinet.archiv.verarbeitung.application.PrueflaufRegister.Art;
import ch.urinet.archiv.verarbeitung.application.PrueflaufRegister.Fortsetzung;
import ch.urinet.archiv.verarbeitung.application.PrueflaufRegister.Lauf;
import ch.urinet.archiv.verarbeitung.application.PrueflaufRegister.Phase;
import ch.urinet.archiv.verarbeitung.application.PrueflaufRegister.Zaehler;
import ch.urinet.archiv.verarbeitung.domain.AuftragTyp;
import ch.urinet.archiv.verarbeitung.domain.Wiederholung;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;

/**
 * Handler für {@code PRUEFLAUF} (Aufgabe 5.3; Req 6.9, 15.5, 15.9, 15.10, 16.24; design.md «Prüflauf»). Ein Lauf
 * besteht aus Teilaufträgen, jeder prüft eine Seite und reiht den nächsten ein:
 * <ol>
 *     <li>{@code DATEIEN}: jede Datei unter {@code archiv/} über die gespeicherte Versions-ID stromweise lesen und die
 *     SHA-256 mit der Datenbank und dem Eintrag im zuständigen Tages-Manifest vergleichen ({@link ManifestVergleich});
 *     aktive Sperren unbefristeter Dokumente mit weniger als 12 Monaten Rest verlängern.</li>
 *     <li>{@code ARCHIV_VERSIONEN}: alle Versionen unter {@code archiv/} auflisten; Löschmarken und Versionen ohne Eintrag
 *     in der Datenbank sind Abweichungen.</li>
 *     <li>{@code MANIFEST_VERSIONEN}: Manifeste lesen und ihre Sperren wie oben pflegen; JSON-Fenster aus der Ablage
 *     gegen die Tabelle und ihre Protokollblätter prüfen; Löschmarken melden.</li>
 * </ol>
 * Massgeblich ist die Stufe der laufenden Konfiguration ({@code archiv.stufe}), nicht die beim Anlegen im Lauf
 * gespeicherte: Ein Lauf aus der Sicherung der Produktion (B) verlängert in der Restore-Probe (P) nichts.
 * In Stufe P wird keine Sperre verlängert, nur gezählt (Req 16.24), und keine E-Mail versandt. Eine fehlende verlangte
 * Sperre ist nur in Stufe B eine Abweichung; in den Stufen A und P laufen Sperren nach einem Tag ab (Req 6.11). Am Ende
 * Bericht im Log und in {@code prueflauf}; bei Abweichungen E-Mail an den Inhaber, nur mit IDs (Req 16.7).
 * <p>
 * Fehler beim Prüfen einer einzelnen Datei oder Manifest-Version (S3, Lesen, Verlängern): Ist der Object Storage
 * vorübergehend gestört ({@link AblageGestoert}) oder scheitern {@code archiv.prueflauf.abbruch-nach-fehlern} Prüfungen
 * in Folge, bricht der Teil ab, ohne Zähler und Abweichungen festzuhalten, und die Auftragsschlange wiederholt ihn.
 * Sperren, die der Teil bis dahin verlängert hat, bleiben verlängert; der Zähler {@code verlaengert} zählt nur den
 * erfolgreichen Versuch und ist nach Wiederholungen darum eine Untergrenze. Erst im letzten Versuch
 * ({@link Wiederholung#MAX_VERSUCHE}) hält der Lauf solche Fehler als {@code PRUEFFEHLER} fest und prüft weiter. Nur
 * wenn die Grenze in Folge aus vorübergehenden Fehlern besteht, meldet er den Rest des Teils ohne weiteren Aufruf als
 * {@code PRUEFFEHLER}, damit der Teil nicht an der Zeitgrenze scheitert; dauerhafte Fehler (z. B. eine einzelne
 * unlesbare Datei) hält er einzeln fest und prüft weiter, damit eine Folge solcher Dateien keine Abweichung danach
 * verdeckt. Eine Unterbrechung (Zeitgrenze, Herunterfahren) gilt nie als Prüffehler, auch wenn das SDK das
 * Interrupt-Flag gelöscht hat: Sie wird an der Ursache erkannt.
 * <p>
 * Endet ein Teil nach dem letzten Versuch in {@code FEHLER}, bleibt der Lauf an dieser Stelle stehen (der Monat ist
 * belegt) und der Inhaber erhält eine E-Mail nur mit IDs: Lauf-ID, Phase, Marke, die Zähler und die ersten der schon
 * festgehaltenen Abweichungen ({@link #nachLetztemFehlversuch}).
 * <p>
 * Idempotent: Ein Teil, den der Lauf schon festgehalten hat, endet ohne Wirkung; Verlängerungen sind ohnehin
 * wiederholbar (nie verkürzt).
 */
@ApplicationScoped
public class PrueflaufHandler implements AuftragHandler {

    public static final AuftragTyp TYP = new AuftragTyp("PRUEFLAUF");
    public static final String LAUF_ID = "laufId";
    public static final String TEIL = "teil";
    static final String ARCHIV = "archiv/";
    static final String MANIFEST = "manifest/";
    private static final String MANIFEST_BESTAND_FORTSETZUNG = "prueflauf-manifest-bestand:";
    private static final String PROTOKOLL_FORTSETZUNG = "prueflauf-protokoll:";
    static final int ABWEICHUNGEN_IN_MAIL = 50;

    private static final Logger LOG = Logger.getLogger(PrueflaufHandler.class);

    private final PrueflaufSpeichern speichern;
    private final AblagePort ablage;
    private final ManifestVergleich manifest;
    private final InhaberBenachrichtigung benachrichtigung;
    private final PrueflaufSperre sperre;
    private final Clock uhr;
    private final Stufe stufe;
    private final Optional<Duration> archivHoechstfrist;
    private final Optional<Duration> manifestHoechstfrist;
    private final int dokumenteJeTeil;
    private final int versionenJeTeil;
    private final int abbruchNachFehlern;

    @Inject
    public PrueflaufHandler(PrueflaufSpeichern speichern, AblagePort ablage, ManifestVergleich manifest,
                            InhaberBenachrichtigung benachrichtigung, PrueflaufSperre sperre,
                            @ConfigProperty(name = "archiv.stufe") Optional<String> stufe,
                            @ConfigProperty(name = "archiv.ablage.max-sperrfrist") Optional<Duration> archivHoechstfrist,
                            @ConfigProperty(name = "archiv.ablage.manifest-max-sperrfrist")
                            Optional<Duration> manifestHoechstfrist,
                            @ConfigProperty(name = "archiv.prueflauf.dokumente-je-teil", defaultValue = "100")
                            int dokumenteJeTeil,
                            @ConfigProperty(name = "archiv.prueflauf.versionen-je-teil", defaultValue = "500")
                            int versionenJeTeil,
                            @ConfigProperty(name = "archiv.prueflauf.abbruch-nach-fehlern", defaultValue = "5")
                            int abbruchNachFehlern) {
        this(speichern, ablage, manifest, benachrichtigung, sperre, Clock.systemUTC(), Stufe.aus(stufe), archivHoechstfrist,
                manifestHoechstfrist, dokumenteJeTeil, versionenJeTeil, abbruchNachFehlern);
    }

    PrueflaufHandler(PrueflaufSpeichern speichern, AblagePort ablage, ManifestVergleich manifest,
                     InhaberBenachrichtigung benachrichtigung, PrueflaufSperre sperre, Clock uhr, Stufe stufe,
                     Optional<Duration> archivHoechstfrist,
                     Optional<Duration> manifestHoechstfrist,
                     int dokumenteJeTeil, int versionenJeTeil, int abbruchNachFehlern) {
        if (dokumenteJeTeil < 1 || versionenJeTeil < 1 || versionenJeTeil > 1000 || abbruchNachFehlern < 1) {
            throw new IllegalStateException("archiv.prueflauf.dokumente-je-teil und "
                    + "archiv.prueflauf.abbruch-nach-fehlern müssen ≥ 1, "
                    + "archiv.prueflauf.versionen-je-teil zwischen 1 und 1000 liegen");
        }
        this.speichern = speichern;
        this.ablage = ablage;
        this.manifest = manifest;
        this.benachrichtigung = benachrichtigung;
        this.sperre = sperre;
        this.uhr = uhr;
        this.stufe = stufe;
        this.archivHoechstfrist = archivHoechstfrist;
        this.manifestHoechstfrist = manifestHoechstfrist;
        this.dokumenteJeTeil = dokumenteJeTeil;
        this.versionenJeTeil = versionenJeTeil;
        this.abbruchNachFehlern = abbruchNachFehlern;
    }

    @Override
    public AuftragTyp typ() {
        return TYP;
    }

    /** Führt dieselben Prüfungen ohne Auftragsschlange und ohne Sperrverlängerung in der Restore-Probe aus. */
    public ErgebnisProbe probe(MandantCode mandant) throws InterruptedException {
        if (stufe != Stufe.P) {
            throw new IllegalStateException("Der direkte Prüflauf ist nur in Stufe P zulässig.");
        }
        return direkt(mandant, false);
    }

    /** Direkter Produktivlauf; der Aufrufer hält die mandantenbezogene Sperre. */
    public ErgebnisProbe manuell(MandantCode mandant) throws InterruptedException {
        if (stufe == Stufe.P) {
            throw new IllegalStateException("In Stufe P ist der Probe-Prüflauf zu verwenden.");
        }
        return direkt(mandant, true);
    }

    private ErgebnisProbe direkt(MandantCode mandant, boolean festhalten) throws InterruptedException {
        UUID id = festhalten ? speichern.direktAnlegen(stufe) : UUID.randomUUID();
        if (festhalten) {
            LOG.infof("Manueller Prüflauf %s für Mandant %s gestartet", id, mandant.wert());
        }
        Fortsetzung stand = Fortsetzung.beginn(Phase.DATEIEN);
        Zaehler zaehler = Zaehler.NULL;
        boolean prueffehler = false;
        int teil = 0;
        while (stand.phase() != Phase.ABGESCHLOSSEN) {
            unterbrochen();
            Sammler sammler = new Sammler(id, ++teil, true, !festhalten);
            Lauf lauf = new Lauf(id, stufe, teil - 1, stand, zaehler);
            Ergebnis ergebnis = switch (stand.phase()) {
                case DATEIEN -> dateien(mandant, lauf, sammler);
                case ARCHIV_VERSIONEN -> archivVersionen(mandant, lauf, sammler);
                case MANIFEST_VERSIONEN -> manifeste(mandant, lauf, sammler);
                case ABGESCHLOSSEN -> throw new IllegalStateException("Prüflauf bereits abgeschlossen");
            };
            prueffehler |= ergebnis.abweichungen().stream().anyMatch(a -> a.art() == Art.PRUEFFEHLER);
            if (festhalten && !speichern.direktFortschreiben(id, teil, ergebnis.weiter(), ergebnis.zaehler(),
                    ergebnis.abweichungen())) {
                throw new IllegalStateException("Prüflauf nicht fortgeschrieben");
            }
            zaehler = zaehler.plus(ergebnis.zaehler());
            stand = ergebnis.weiter();
        }
        if (festhalten) {
            abschliessen(mandant, id, zaehler, zaehler.abweichungen() > 0
                    ? speichern.abweichungen(id, ABWEICHUNGEN_IN_MAIL) : List.of());
        }
        return new ErgebnisProbe(id, zaehler, prueffehler);
    }

    public record ErgebnisProbe(UUID laufId, Zaehler zaehler, boolean prueffehler) {
    }

    @Override
    public void ausfuehren(Auftrag auftrag) throws Exception {
        try (PrueflaufSperre.Sperre gehalten = sperre.versuchen(auftrag.mandant())
                .orElseThrow(PrueflaufSperre.Belegt::new)) {
            ausfuehrenGesperrt(auftrag);
        }
    }

    private void ausfuehrenGesperrt(Auftrag auftrag) throws Exception {
        UUID id = auftrag.nutzlast().uuid(LAUF_ID)
                .orElseThrow(() -> new IllegalArgumentException("Nutzlast ohne " + LAUF_ID));
        int teil = Math.toIntExact(auftrag.nutzlast().zahl(TEIL)
                .orElseThrow(() -> new IllegalArgumentException("Nutzlast ohne " + TEIL)));
        Lauf lauf = speichern.laden(id).orElseThrow(() -> new IllegalStateException("Prüflauf fehlt: " + id));
        if (lauf.teil() >= teil || lauf.stand().phase() == Phase.ABGESCHLOSSEN) {
            LOG.infof("Prüflauf %s Teil %d schon festgehalten", id, teil);
            return;
        }
        if (lauf.teil() != teil - 1) {
            throw new IllegalStateException("Prüflauf " + id + " steht auf Teil " + lauf.teil() + ", nicht " + (teil - 1));
        }
        if (lauf.stufe() != stufe) {
            LOG.warnf("Prüflauf %s angelegt in Stufe %s, läuft in Stufe %s: massgeblich ist %s", id, lauf.stufe(),
                    stufe, stufe);
        }
        Sammler s = new Sammler(id, teil, auftrag.versuche() + 1 >= Wiederholung.MAX_VERSUCHE);
        Ergebnis ergebnis = switch (lauf.stand().phase()) {
            case DATEIEN -> dateien(auftrag.mandant(), lauf, s);
            case ARCHIV_VERSIONEN -> archivVersionen(auftrag.mandant(), lauf, s);
            case MANIFEST_VERSIONEN -> manifeste(auftrag.mandant(), lauf, s);
            case ABGESCHLOSSEN -> throw new IllegalStateException("unerreichbar");
        };
        Zaehler gesamt = lauf.zaehler().plus(ergebnis.zaehler());
        List<Abweichung> erste = List.of();
        if (ergebnis.weiter().phase() == Phase.ABGESCHLOSSEN && gesamt.abweichungen() > 0 && stufe != Stufe.P) {
            List<Abweichung> abweichungen = new ArrayList<>(speichern.abweichungen(id, ABWEICHUNGEN_IN_MAIL));
            ergebnis.abweichungen().stream().limit(ABWEICHUNGEN_IN_MAIL - abweichungen.size())
                    .forEach(abweichungen::add);
            erste = List.copyOf(abweichungen);
        }
        if (!speichern.fortschreiben(auftrag, id, teil, ergebnis.weiter(), ergebnis.zaehler(),
                ergebnis.abweichungen())) {
            LOG.infof("Prüflauf %s Teil %d schon festgehalten", id, teil);
            return;
        }
        if (ergebnis.weiter().phase() == Phase.ABGESCHLOSSEN) {
            abschliessen(auftrag.mandant(), id, gesamt, erste);
        }
    }

    /**
     * Nach dem letzten Fehlversuch eines Teils (Auftrag in {@code FEHLER}): Der Lauf bleibt an seinem Stand stehen, der
     * Inhaber erhält eine E-Mail nur mit IDs (Req 15.5, 16.7) mit den Zählern und den ersten
     * {@value #ABWEICHUNGEN_IN_MAIL} Abweichungen der schon festgehaltenen Teile, weil {@link #abschliessen} für diesen
     * Lauf nie mehr läuft (Review PR #98); in Stufe P keine E-Mail. Hat ein anderer Lauf des Teils
     * ihn schon festgehalten oder ist der Lauf abgeschlossen, nichts. Idempotent bis auf eine zweite E-Mail, falls der
     * Aufräumer den Hook nach dem Versand wiederholt (Absturz zwischen Versand und Abschluss).
     */
    @Override
    public void nachLetztemFehlversuch(Auftrag auftrag, UUID fehlerId) {
        Optional<UUID> id = auftrag.nutzlast().uuid(LAUF_ID);
        OptionalLong teil = auftrag.nutzlast().zahl(TEIL);
        if (id.isEmpty() || teil.isEmpty()) {
            return;
        }
        Optional<Lauf> lauf = speichern.laden(id.get());
        if (lauf.isEmpty() || lauf.get().teil() >= teil.getAsLong()
                || lauf.get().stand().phase() == Phase.ABGESCHLOSSEN) {
            return;
        }
        LOG.errorf("Prüflauf %s Teil %d nach %d Versuchen gescheitert, Lauf bleibt in Phase %s stehen (fehler-id=%s)",
                id.get(), teil.getAsLong(), Wiederholung.MAX_VERSUCHE, lauf.get().stand().phase(), fehlerId);
        if (stufe != Stufe.P) {
            Zaehler bisher = lauf.get().zaehler();
            benachrichtigung.prueflaufAbgebrochen(auftrag.mandant(), id.get(), Math.toIntExact(teil.getAsLong()),
                    lauf.get().stand(), bisher, bisher.abweichungen() > 0
                            ? speichern.abweichungen(id.get(), ABWEICHUNGEN_IN_MAIL) : List.of(), fehlerId);
        }
    }

    private Ergebnis dateien(MandantCode mandant, Lauf lauf, Sammler s) throws InterruptedException {
        List<Pruefdokument> seite = speichern.archivierte(lauf.stand().nachDokument(), dokumenteJeTeil);
        for (Pruefdokument dokument : seite) {
            for (Datei datei : dokument.dateien()) {
                unterbrochen();
                s.dateien++;
                if (s.gestoert) {
                    s.abweichung(Art.PRUEFFEHLER, Optional.of(dokument.id()), datei.schluessel(), datei.versionId());
                    continue;
                }
                try {
                    pruefeDatei(mandant, dokument, datei, s);
                    s.geprueft();
                } catch (RuntimeException e) {
                    prueffehler(e, Optional.of(dokument.id()), datei.schluessel(), datei.versionId(), s);
                }
            }
        }
        LOG.infof("Prüflauf %s Teil %d: %d Datei(en) ohne zuständiges Manifest nicht mit einem Manifest verglichen",
                s.lauf, s.teil, s.ohneManifest);
        Fortsetzung weiter = seite.size() < dokumenteJeTeil
                ? Fortsetzung.beginn(Phase.ARCHIV_VERSIONEN)
                : new Fortsetzung(Phase.DATEIEN, Optional.of(seite.getLast().id()), Optional.empty());
        return s.ergebnis(weiter);
    }

    private void pruefeDatei(MandantCode mandant, Pruefdokument dokument, Datei datei, Sammler s) {
        if (datei.versionId().isEmpty()) {
            s.abweichung(Art.VERSION_FEHLT, Optional.of(dokument.id()), datei.schluessel(), Optional.empty());
            return;
        }
        String version = datei.versionId().get();
        Optional<Dateipruefung> pruefung = ablage.pruefen(mandant, datei.schluessel(), version);
        if (pruefung.isEmpty()) {
            s.abweichung(Art.VERSION_FEHLT, Optional.of(dokument.id()), datei.schluessel(), datei.versionId());
            return;
        }
        if (datei.sha256().filter(sha -> sha.equalsIgnoreCase(pruefung.get().sha256())).isEmpty()) {
            s.abweichung(Art.PRUEFSUMME, Optional.of(dokument.id()), datei.schluessel(), datei.versionId());
        }
        Instant jetzt = uhr.instant();
        Optional<Instant> bisher = pruefung.get().sperreBis();
        Sperrvorgabe vorgabe = dokument.vorgabe();
        if (stufe == Stufe.B && Sperrfrist.retainUntil(vorgabe, jetzt, Optional.empty()).isPresent()
                && bisher.filter(bis -> bis.isAfter(jetzt)).isEmpty()) {
            s.abweichung(Art.SPERRE_FEHLT, Optional.of(dokument.id()), datei.schluessel(), datei.versionId());
        }
        if (unbefristet(vorgabe)) {
            pflegen(mandant, datei.schluessel(), version, bisher, archivHoechstfrist, s);
        }
        mitManifestVergleichen(mandant, dokument, datei, pruefung.get(), s);
    }

    /**
     * Vergleich mit dem Tages-Manifest (Req 15.5; design.md «Umsetzung (Manifest-Vergleich, Req 15.5)»), nur für eine
     * gelesene Version eines archivierten Dokuments, die das Manifest nach seiner Regel enthält. Zuständig ist das
     * Manifest, in dessen Fenster {@code archiviert} liegt; ohne ein solches (vor dem Manifest des Tages) wird nicht
     * verglichen, weil die Überwachung fehlende Manifeste meldet (Req 15.8). Fehlt der Eintrag oder ist das Manifest
     * unbrauchbar, ist das {@code MANIFEST_EINTRAG_FEHLT}, eine andere SHA-256 {@code MANIFEST_PRUEFSUMME}; die
     * Versions-ID ist Zusatz und wird nicht verglichen, damit Manifeste nach einer Wiederherstellung gültig bleiben.
     * Jedes Manifest wird je Teil höchstens einmal gelesen; ein vorübergehender Fehler beim Lesen läuft wie beim Prüfen
     * der Datei über {@link #prueffehler}. Läuft in allen Stufen und liest nur.
     */
    private void mitManifestVergleichen(MandantCode mandant, Pruefdokument dokument, Datei datei,
                                        Dateipruefung pruefung, Sammler s) {
        if (dokument.archiviert().isEmpty() || !datei.imManifest()) {
            return;
        }
        Instant archiviert = dokument.archiviert().get();
        Optional<Fenster> fenster = s.fenster.stream().filter(f -> f.enthaelt(archiviert)).findFirst()
                .or(() -> manifest.zustaendig(mandant, archiviert));
        if (fenster.isEmpty()) {
            s.ohneManifest++;
            return;
        }
        Manifest gelesen = s.gelesen.get(fenster.get().datum());
        if (gelesen == null) {
            gelesen = manifest.lesen(mandant, fenster.get());
            s.fenster.add(fenster.get());
            s.gelesen.put(fenster.get().datum(), gelesen);
            if (gelesen instanceof Unbrauchbar u && !s.nurIds) {
                // nur Datum und Grund, keine Inhalte (Req 16.7)
                LOG.warnf("Prüflauf %s Teil %d: Manifest %s unbrauchbar (%s)", s.lauf, s.teil, u.datum(), u.grund());
            }
        }
        Optional<String> eintrag = gelesen instanceof Eintraege e
                ? Optional.ofNullable(e.sha256().get(new Eintrag(dokument.id(), datei.variante(), datei.nr())))
                : Optional.empty();
        if (eintrag.isEmpty()) {
            s.abweichung(Art.MANIFEST_EINTRAG_FEHLT, Optional.of(dokument.id()), datei.schluessel(), datei.versionId());
        } else if (!eintrag.get().equalsIgnoreCase(pruefung.sha256())) {
            s.abweichung(Art.MANIFEST_PRUEFSUMME, Optional.of(dokument.id()), datei.schluessel(), datei.versionId());
        }
    }

    /**
     * Reihenfolge gegen den Wettlauf mit {@code ARCHIVIEREN}: Das Archivieren setzt {@code ARCHIVIERUNG}, legt die
     * Versionen ab und hält danach Status {@code ARCHIVIERT} und Versions-IDs in einer Transaktion fest. Gelistet ist vor
     * beiden Lesungen; darum zuerst den Status, dann die bekannten Versionen lesen: Wer {@code ARCHIVIERUNG} sieht,
     * überspringt, wer {@code ARCHIVIERT} sieht, sieht danach auch die Versions-IDs (READ COMMITTED). Für Stapel-Originale
     * gilt dasselbe mit dem vorgemerkten Schlüssel ({@code inArchivierung}) statt des Status.
     */
    private Ergebnis archivVersionen(MandantCode mandant, Lauf lauf, Sammler s) {
        Versionsseite seite = ablage.versionen(mandant, ARCHIV, lauf.stand().marke(), versionenJeTeil);
        Set<String> schluessel = new HashSet<>();
        Set<UUID> ids = new HashSet<>();
        for (Objektversion v : seite.versionen()) {
            if (!v.loeschmarke()) {
                schluessel.add(v.schluessel());
                dokumentId(v.schluessel()).ifPresent(ids::add);
            }
        }
        Map<UUID, DokumentStatus> status = speichern.status(ids);
        Set<String> inArchivierung = speichern.inArchivierung(schluessel);
        Set<Bekannt> bekannt = speichern.bekannte(schluessel);
        for (Objektversion v : seite.versionen()) {
            s.versionen++;
            Optional<UUID> dokument = dokumentId(v.schluessel());
            if (v.loeschmarke()) {
                s.abweichung(Art.LOESCHMARKE, dokument, v.schluessel(), Optional.of(v.versionId()));
            } else if (!bekannt.contains(new Bekannt(v.schluessel(), v.versionId()))
                    // während ARCHIVIERUNG stehen die Versions-IDs noch nicht in der Datenbank (design.md «Ablage»)
                    && dokument.map(status::get).filter(st -> st == DokumentStatus.ARCHIVIERUNG).isEmpty()
                    // ebenso beim Abschluss eines Stapels, bis Versions-ID und Status festgehalten sind (Spec 09)
                    && !inArchivierung.contains(v.schluessel())) {
                s.abweichung(Art.FREMDE_VERSION, dokument, v.schluessel(), Optional.of(v.versionId()));
            }
        }
        Fortsetzung weiter = seite.weiter().isEmpty()
                ? Fortsetzung.beginn(Phase.MANIFEST_VERSIONEN)
                : new Fortsetzung(Phase.ARCHIV_VERSIONEN, Optional.empty(), seite.weiter());
        return s.ergebnis(weiter);
    }

    private Ergebnis manifeste(MandantCode mandant, Lauf lauf, Sammler s) throws InterruptedException {
        Optional<Versionsseite.Marke> marke = lauf.stand().marke();
        if (marke.filter(m -> m.schluessel().equals(PROTOKOLL_FORTSETZUNG)).isPresent()) {
            return protokollfenster(mandant, lauf, s);
        }
        if (marke.filter(m -> m.schluessel().equals(MANIFEST_BESTAND_FORTSETZUNG)).isPresent()) {
            return manifestBestand(mandant, lauf, s);
        }
        Versionsseite seite = ablage.versionen(mandant, MANIFEST, lauf.stand().marke(), versionenJeTeil);
        Instant jetzt = uhr.instant();
        for (Objektversion v : seite.versionen()) {
            unterbrochen();
            if (v.loeschmarke()) {
                s.abweichung(Art.LOESCHMARKE, Optional.empty(), v.schluessel(), Optional.of(v.versionId()));
                continue;
            }
            s.manifeste++;
            if (s.gestoert) {
                s.abweichung(Art.PRUEFFEHLER, Optional.empty(), v.schluessel(), Optional.of(v.versionId()));
                continue;
            }
            try {
                pruefeManifest(mandant, v, jetzt, s);
                s.geprueft();
            } catch (RuntimeException e) {
                prueffehler(e, Optional.empty(), v.schluessel(), Optional.of(v.versionId()), s);
            }
            Optional<LocalDate> manifestDatum = manifestDatum(v.schluessel());
            if (manifestDatum.isPresent()) {
                pruefeProtokollmanifest(mandant, v, manifestDatum.get(), s);
            }
        }
        Fortsetzung weiter = seite.weiter().isEmpty()
                ? new Fortsetzung(Phase.MANIFEST_VERSIONEN, Optional.empty(),
                Optional.of(new Versionsseite.Marke(MANIFEST_BESTAND_FORTSETZUNG, Optional.empty())))
                : new Fortsetzung(Phase.MANIFEST_VERSIONEN, Optional.empty(), seite.weiter());
        return s.ergebnis(weiter);
    }

    private Ergebnis manifestBestand(MandantCode mandant, Lauf lauf, Sammler s) throws InterruptedException {
        Optional<LocalDate> nach = lauf.stand().marke().flatMap(Versionsseite.Marke::versionId).map(LocalDate::parse);
        List<Fenster> fenster = manifest.fenster(mandant, nach, versionenJeTeil);
        for (Fenster aktuell : fenster) {
            unterbrochen();
            String schluessel = MANIFEST + aktuell.datum();
            if (s.gestoert) {
                s.abweichung(Art.PRUEFFEHLER, Optional.empty(), schluessel, Optional.empty());
                continue;
            }
            if (!aktuell.ketteIntakt()) {
                s.abweichung(Art.MANIFEST_FENSTER_UNVOLLSTAENDIG, Optional.empty(), schluessel,
                        Optional.empty());
            }
            try {
                Manifest gelesen = manifest.lesen(mandant, aktuell);
                Map<Eintrag, ManifestVergleich.Bestand> bestand = manifest.bestand(mandant, aktuell);
                if (gelesen instanceof Unbrauchbar) {
                    s.abweichung(Art.MANIFEST_FEHLT, Optional.empty(), schluessel, Optional.empty());
                } else {
                    Eintraege eintraege = (Eintraege) gelesen;
                    for (Map.Entry<Eintrag, String> eintrag : eintraege.sha256().entrySet()) {
                        ManifestVergleich.Bestand bestandsdatei = bestand.get(eintrag.getKey());
                        String bestandSha256 = bestandsdatei == null ? null : bestandsdatei.sha256();
                        if (bestandSha256 == null) {
                            s.abweichung(Art.MANIFEST_EINTRAG_OHNE_BESTAND,
                                    Optional.of(eintrag.getKey().dokument()),
                                    schluessel, Optional.empty());
                        } else if (!bestandSha256.equalsIgnoreCase(eintrag.getValue())) {
                            s.abweichung(Art.MANIFEST_BESTAND_PRUEFSUMME,
                                    Optional.of(eintrag.getKey().dokument()), schluessel, Optional.empty());
                        }
                    }
                }
                for (Map.Entry<Eintrag, ManifestVergleich.Bestand> eintrag : bestand.entrySet()) {
                    String ablageSchluessel = eintrag.getValue().s3Schluessel().filter(sch -> !sch.isBlank())
                            .orElse("(fehlt)");
                    if (!ablageSchluessel.startsWith(ARCHIV)) {
                        s.abweichung(Art.MANIFEST_ABLAGEORT_UNGUELTIG,
                                Optional.of(eintrag.getKey().dokument()), ablageSchluessel, Optional.empty());
                    }
                }
                s.geprueft();
            } catch (RuntimeException e) {
                prueffehler(e, Optional.empty(), schluessel, Optional.empty(), s);
            }
        }
        if (fenster.size() >= versionenJeTeil) {
            return s.ergebnis(new Fortsetzung(Phase.MANIFEST_VERSIONEN, Optional.empty(),
                    Optional.of(new Versionsseite.Marke(MANIFEST_BESTAND_FORTSETZUNG,
                            Optional.of(fenster.getLast().datum().toString())))));
        }
        // Stufe P erzeugt keine Manifeste; ein ausstehendes Tagesmanifest wird nur im normalen Archivbetrieb gemeldet.
        if (stufe != Stufe.P) {
            try {
                manifest.fehlendesNeuestes(mandant, uhr.instant()).ifPresent(datum ->
                        s.abweichung(Art.MANIFEST_FEHLT, Optional.empty(), MANIFEST + datum, Optional.empty()));
                s.geprueft();
            } catch (RuntimeException e) {
                prueffehler(e, Optional.empty(), MANIFEST, Optional.empty(), s);
            }
        }
        return s.ergebnis(new Fortsetzung(Phase.MANIFEST_VERSIONEN, Optional.empty(),
                Optional.of(new Versionsseite.Marke(PROTOKOLL_FORTSETZUNG, Optional.empty()))));
    }

    private Ergebnis protokollfenster(MandantCode mandant, Lauf lauf, Sammler s) throws InterruptedException {
        Optional<LocalDate> nach = lauf.stand().marke().flatMap(Versionsseite.Marke::versionId).map(LocalDate::parse);
        Optional<ManifestVergleich.Fenster> fenster = speichern.naechstesProtokollfenster(nach);
        if (fenster.isEmpty()) {
            return s.ergebnis(Fortsetzung.beginn(Phase.ABGESCHLOSSEN));
        }
        ManifestVergleich.Fenster aktuell = fenster.get();
        unterbrochen();
        String schluessel = "protokoll/" + aktuell.datum();
        if (s.gestoert) {
            s.abweichung(Art.PRUEFFEHLER, Optional.empty(), schluessel, Optional.empty());
        } else {
            try {
                Manifest gelesen = manifest.lesen(mandant, aktuell);
                if (gelesen instanceof Unbrauchbar) {
                    s.abweichung(Art.MANIFEST_EINTRAG_FEHLT, Optional.empty(), schluessel, Optional.empty());
                } else {
                    s.geprueft();
                }
                for (ProtokollBlattVergleich.Abweichung abweichung : speichern.pruefeProtokollkette(aktuell)) {
                    s.abweichung(abweichung.art(), Optional.empty(), abweichung.schluessel(), Optional.empty());
                }
            } catch (RuntimeException e) {
                prueffehler(e, Optional.empty(), schluessel, Optional.empty(), s);
            }
        }
        s.manifeste++;
        return s.ergebnis(new Fortsetzung(Phase.MANIFEST_VERSIONEN, Optional.empty(),
                Optional.of(new Versionsseite.Marke(PROTOKOLL_FORTSETZUNG,
                        Optional.of(aktuell.datum().toString())))));
    }

    private void pruefeProtokollmanifest(MandantCode mandant, Objektversion objekt, LocalDate datum, Sammler s)
            throws InterruptedException {
        String schluessel = "protokoll/" + datum;
        if (s.gestoert) {
            s.abweichung(Art.PRUEFFEHLER, Optional.empty(), schluessel, Optional.empty());
            return;
        }
        try {
            Optional<Fenster> fenster = speichern.protokollfenster(datum);
            if (fenster.isEmpty()) {
                s.abweichung(Art.MANIFEST_EINTRAG_FEHLT, Optional.empty(), schluessel, Optional.empty());
                return;
            }
            Manifest gelesen = manifest.lesen(mandant, fenster.get());
            if (gelesen instanceof Unbrauchbar) {
                s.abweichung(Art.MANIFEST_EINTRAG_FEHLT, Optional.empty(), schluessel, Optional.empty());
                return;
            }
            Eintraege eintraege = (Eintraege) gelesen;
            for (ProtokollBlattVergleich.Abweichung abweichung : speichern.pruefeProtokollfenster(
                    fenster.get(), eintraege.protokollWurzeln())) {
                s.abweichung(abweichung.art(), Optional.empty(), abweichung.schluessel(), Optional.empty());
            }
        } catch (RuntimeException e) {
            prueffehler(e, Optional.empty(), schluessel, Optional.empty(), s);
        }
    }

    private static Optional<LocalDate> manifestDatum(String schluessel) {
        if (!schluessel.startsWith(MANIFEST) || !schluessel.endsWith(".json")) {
            return Optional.empty();
        }
        String datum = schluessel.substring(MANIFEST.length(), schluessel.length() - ".json".length());
        try {
            LocalDate parsed = LocalDate.parse(datum);
            return ManifestTeil.JSON.pfad(parsed).equals(schluessel) ? Optional.of(parsed) : Optional.empty();
        } catch (DateTimeParseException e) {
            return Optional.empty();
        }
    }

    private void pruefeManifest(MandantCode mandant, Objektversion v, Instant jetzt, Sammler s) {
        Optional<Dateipruefung> pruefung = ablage.pruefen(mandant, v.schluessel(), v.versionId());
        if (pruefung.isEmpty()) {
            s.abweichung(Art.VERSION_FEHLT, Optional.empty(), v.schluessel(), Optional.of(v.versionId()));
            return;
        }
        Optional<Instant> bisher = pruefung.get().sperreBis();
        if (stufe == Stufe.B && bisher.filter(bis -> bis.isAfter(jetzt)).isEmpty()) {
            s.abweichung(Art.SPERRE_FEHLT, Optional.empty(), v.schluessel(), Optional.of(v.versionId()));
        }
        pflegen(mandant, v.schluessel(), v.versionId(), bisher, manifestHoechstfrist, s);
    }

    /**
     * Fehler bei einer Datei. Eine Unterbrechung reicht er weiter, auch wenn das SDK das Interrupt-Flag gelöscht hat (an
     * der Ursache erkannt; das Flag wird neu gesetzt). Ausser im letzten Versuch bricht ein vorübergehender Fehler oder
     * die Grenze in Folge den Teil ab, damit die Auftragsschlange ihn wiederholt; sonst festhalten und weiterprüfen. Im
     * letzten Versuch gilt der Rest des Teils nur nach vorübergehenden Fehlern in Folge als ungeprüft.
     * <p>
     * Ein dauerhafter Fehler setzt die Folge vorübergehender Fehler bewusst zurück (Review PR #98, Kann 3): Wechseln
     * sich beide Arten ab, greift das Überspringen nicht, und der Teil kann an der Zeitgrenze in {@code FEHLER} enden;
     * dann meldet {@link #nachLetztemFehlversuch} die schon festgehaltenen Abweichungen. Zählte ein dauerhafter Fehler
     * dagegen nur nicht mit, genügten wenige Störungen verstreut in einer Reihe unlesbarer Dateien, um eine lesbare Datei
     * danach (z. B. mit {@code PRUEFSUMME}) nur noch als {@code PRUEFFEHLER} zu melden.
     */
    private void prueffehler(RuntimeException e, Optional<UUID> dokument, String schluessel,
                             Optional<String> version, Sammler s) {
        if (Thread.currentThread().isInterrupted() || Ursachen.unterbrechung(e)) {
            Thread.currentThread().interrupt();
            throw e;
        }
        s.fehlerInFolge++;
        boolean voruebergehend = Ursachen.enthaelt(e, AblageGestoert.class);
        s.gestoertInFolge = voruebergehend ? s.gestoertInFolge + 1 : 0;
        boolean grenze = s.fehlerInFolge >= abbruchNachFehlern;
        if (!s.letzterVersuch && (voruebergehend || grenze)) {
            throw new IllegalStateException("Prüflauf " + s.lauf + " Teil " + s.teil + ": "
                    + (voruebergehend ? "Object Storage vorübergehend gestört" : s.fehlerInFolge + " Prüffehler in Folge")
                    + ", Teil wird wiederholt", e);
        }
        // nur Schlüssel und Klassennamen, keine Inhalte (Req 16.7)
        if (s.nurIds) {
            LOG.warnf("Prüflauf %s Teil %d: Prüfung fehlgeschlagen", s.lauf, s.teil);
        } else {
            LOG.warnf("Prüflauf %s Teil %d: %s nicht geprüft, ursache=%s", s.lauf, s.teil, schluessel, Ursachen.kette(e));
        }
        s.abweichung(Art.PRUEFFEHLER, dokument, schluessel, version);
        if (s.gestoertInFolge >= abbruchNachFehlern && !s.gestoert) {
            s.gestoert = true;
            LOG.warnf("Prüflauf %s Teil %d: %d vorübergehende Prüffehler in Folge im letzten Versuch, Rest des Teils "
                    + "als PRUEFFEHLER ohne weitere Prüfung", s.lauf, s.teil, s.gestoertInFolge);
        }
    }

    private void pflegen(MandantCode mandant, String schluessel, String version,
                         Optional<Instant> bisher, Optional<Duration> hoechstfrist, Sammler s) {
        Sperrpflege pflege = Sperrpflege.entscheiden(stufe, bisher, uhr.instant(), hoechstfrist);
        switch (pflege.art()) {
            case NUR_ZAEHLEN -> s.nurGezaehlt++;
            case VERLAENGERN -> {
                SperrAenderung aenderung = ablage.sperreVerlaengernBis(mandant, schluessel, version,
                        pflege.bis().orElseThrow());
                if (aenderung.ergebnis() == SperrAenderung.Ergebnis.VERLAENGERT) {
                    s.verlaengert++;
                }
            }
            case OHNE_SPERRE, AUSREICHEND, GEKAPPT -> {
                // nichts zu tun; eine fehlende Sperre meldet der Aufrufer in Stufe B
            }
        }
    }

    private void abschliessen(MandantCode mandant, UUID id, Zaehler zaehler, List<Abweichung> erste) {
        LOG.infof("Prüflauf %s abgeschlossen (Stufe %s): dateien=%d versionen=%d manifeste=%d verlaengert=%d "
                        + "nur_gezaehlt=%d abweichungen=%d", id, stufe, zaehler.dateien(), zaehler.versionen(),
                zaehler.manifeste(), zaehler.verlaengert(), zaehler.nurGezaehlt(), zaehler.abweichungen());
        if (zaehler.abweichungen() > 0 && stufe != Stufe.P) {
            benachrichtigung.prueflaufAbweichungen(mandant, id, zaehler, erste);
        }
    }

    private static boolean unbefristet(Sperrvorgabe vorgabe) {
        return vorgabe.gesetzlichePflicht() && vorgabe.aufbewahrenBis() == null && !vorgabe.fristAbgelaufen();
    }

    /** Dokument-ID aus {@code archiv/<jahr>/<dokument>/…}; leer, wenn der Schlüssel nicht so aufgebaut ist. */
    static Optional<UUID> dokumentId(String schluessel) {
        String[] teile = schluessel.split("/", 4);
        if (teile.length < 4 || !teile[0].equals("archiv")) {
            return Optional.empty();
        }
        try {
            UUID id = UUID.fromString(teile[2]);
            return id.toString().equals(teile[2]) ? Optional.of(id) : Optional.empty();
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    private static void unterbrochen() throws InterruptedException {
        if (Thread.currentThread().isInterrupted()) {
            throw new InterruptedException("Prüflauf unterbrochen");
        }
    }

    private record Ergebnis(Fortsetzung weiter, Zaehler zaehler, List<Abweichung> abweichungen) {
    }

    private static final class Sammler {
        private final UUID lauf;
        private final int teil;
        private final boolean letzterVersuch;
        private final boolean nurIds;
        private int fehlerInFolge;
        private int gestoertInFolge;
        private boolean gestoert;
        private int dateien;
        private int versionen;
        private int manifeste;
        private int verlaengert;
        private int nurGezaehlt;
        private int ohneManifest;
        /** Zwischenspeicher nur innerhalb des Teils: bekannte Fenster und je Datum das gelesene Manifest. */
        private final List<Fenster> fenster = new ArrayList<>();
        private final Map<LocalDate, Manifest> gelesen = new HashMap<>();
        private final List<Abweichung> abweichungen = new ArrayList<>();

        Sammler(UUID lauf, int teil, boolean letzterVersuch) {
            this(lauf, teil, letzterVersuch, false);
        }

        Sammler(UUID lauf, int teil, boolean letzterVersuch, boolean nurIds) {
            this.lauf = lauf;
            this.teil = teil;
            this.letzterVersuch = letzterVersuch;
            this.nurIds = nurIds;
        }

        void geprueft() {
            fehlerInFolge = 0;
            gestoertInFolge = 0;
        }

        void abweichung(Art art, Optional<UUID> dokument, String schluessel, Optional<String> version) {
            abweichungen.add(new Abweichung(art, dokument, schluessel, version));
        }

        Ergebnis ergebnis(Fortsetzung weiter) {
            return new Ergebnis(weiter, new Zaehler(dateien, versionen, manifeste, verlaengert, nurGezaehlt,
                    abweichungen.size()), List.copyOf(abweichungen));
        }
    }
}
