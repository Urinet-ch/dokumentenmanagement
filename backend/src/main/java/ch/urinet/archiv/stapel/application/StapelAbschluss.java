package ch.urinet.archiv.stapel.application;

import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.ablage.domain.AbgelegteDatei;
import ch.urinet.archiv.ablage.domain.Sperrvorgabe;
import ch.urinet.archiv.ablage.domain.StapelSchluessel;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.stapel.domain.StapelEntscheid;
import ch.urinet.archiv.stapel.domain.StapelStatus;
import ch.urinet.archiv.verarbeitung.application.Auftrag;
import ch.urinet.archiv.verarbeitung.application.AuftragHandler;
import ch.urinet.archiv.verarbeitung.application.DokumentArchivierungSperre;
import ch.urinet.archiv.verarbeitung.application.StapelAuftragstypen;
import ch.urinet.archiv.verarbeitung.domain.AuftragTyp;
import jakarta.enterprise.context.ApplicationScoped;
import org.jboss.logging.Logger;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;

/**
 * Handler für {@code STAPEL_ABSCHLUSS} (Spec 09, Aufgabe 28.9, Req 5.3 bis 5.6 und 5.8; design.md «StapelAbschluss»).
 * Ausgelöst über {@link StapelAbschlussAusloesen}, sobald ein Dokument des Stapels entschieden ist oder der Stapel
 * {@code GETRENNT} erreicht. Nur ein Stapel in {@code GETRENNT} wird entschieden ({@link StapelEntscheid}):
 * <ul>
 *     <li>offen: nichts, das Original bleibt ohne Sperre unter {@code eingang/} (5.3);</li>
 *     <li>archivieren: Schlüssel unter {@code archiv/} vormerken, kopieren, SHA-256 vergleichen und bei gesetzlicher
 *     Pflicht sperren ({@link AblagePort#archivierenStapel}), danach Versions-ID, Sperre und Status
 *     {@code ABGESCHLOSSEN} festhalten und erst dann {@code eingang/} löschen (5.4). Ab dann nehmen Tages-Manifest und
 *     Prüflauf das Original auf (5.6). Das archivierte Original wird nie verändert, auch nicht um Seiten verworfener
 *     Dokumente (5.8);</li>
 *     <li>verwerfen: Status {@code VERWORFEN} mit Prüfsumme im Stapelprotokoll festhalten, danach das Original löschen
 *     (5.5).</li>
 * </ul>
 * Idempotent: Ist der Stapel schon {@code ABGESCHLOSSEN} oder {@code VERWORFEN}, räumt ein Lauf nur
 * {@code eingang/stapel/} auf; ein neuer Versuch übernimmt eine korrekte Kopie unter {@code archiv/}. Dieselbe
 * sitzungsgebundene Sperre wie beim Archivieren der Dokumente (mit der Stapel-ID) serialisiert Läufe desselben Stapels
 * über Worker-JVMs hinweg. Mandantentrennung: Datenbank (Schema) und Bucket folgen dem Mandanten des Auftrags; eine
 * Stapel-ID eines anderen Mandanten wird nicht gefunden. Zeitgrenzen je Ein- und Ausgabe: SQL {@code statement_timeout}
 * im Adapter, S3 {@code quarkus.s3.api-call-timeout}, die Sperre mit eigener Wartezeit.
 * <p>
 * Eine abweichende Prüfsumme oder nicht gesetzte Sperre bricht ab und wird nach der Auftragsregel wiederholt (die
 * fehlerhafte Kopie entfernt der Adapter); nach dem letzten Versuch steht eine Meldung mit Fehler-ID im Stapelprotokoll,
 * der Stapel bleibt {@code GETRENNT} und das Original unter {@code eingang/}.
 */
@ApplicationScoped
public class StapelAbschluss implements AuftragHandler {

    public static final AuftragTyp TYP = StapelAuftragstypen.ABSCHLUSS;
    public static final String STAPEL_ID = "stapelId";

    private static final Logger LOG = Logger.getLogger(StapelAbschluss.class);
    private static final ZoneId ZUERICH = ZoneId.of("Europe/Zurich");

    private final StapelAbschlussSpeichern speichern;
    private final AblagePort ablage;
    private final DokumentArchivierungSperre sperre;

    public StapelAbschluss(StapelAbschlussSpeichern speichern, AblagePort ablage, DokumentArchivierungSperre sperre) {
        this.speichern = speichern;
        this.ablage = ablage;
        this.sperre = sperre;
    }

    @Override
    public AuftragTyp typ() {
        return TYP;
    }

    @Override
    public void ausfuehren(Auftrag auftrag) throws Exception {
        UUID id = auftrag.nutzlast().uuid(STAPEL_ID)
                .orElseThrow(() -> new IllegalArgumentException("Nutzlast ohne " + STAPEL_ID));
        MandantCode mandant = auftrag.mandant();
        DokumentArchivierungSperre.Sperre gehalten = sperre.sperren(mandant, id);
        try (DokumentArchivierungSperre.Sperre ignoriert = () -> freigeben(gehalten)) {
            StapelAbschlussPort.Stand stand = speichern.laden(id)
                    .orElseThrow(() -> new IllegalStateException("Stapel fehlt im Mandanten: " + id));
            if (stand.status() == StapelStatus.ABGESCHLOSSEN || stand.status() == StapelStatus.VERWORFEN) {
                ablage.loeschenStapelEingang(mandant, id);
                LOG.infof("Stapel %s schon %s; eingang/ aufgeräumt", id, stand.status());
                return;
            }
            if (stand.status() != StapelStatus.GETRENNT) {
                LOG.infof("Abschluss übersprungen: Stapel %s ist %s", id, stand.status());
                return;
            }
            switch (StapelEntscheid.entscheiden(stand.dokumente())) {
                case StapelEntscheid.Offen offen -> LOG.infof("Stapel %s bleibt unter eingang/: %s", id, offen.grund());
                case StapelEntscheid.Verwerfen ignoriertesErgebnis -> verwerfen(auftrag, stand);
                case StapelEntscheid.Archivieren archivieren -> archivieren(auftrag, stand, archivieren);
            }
        }
    }

    /** Nach dem letzten Fehlversuch: Meldung mit Fehler-ID im Stapelprotokoll, nur IDs (Req 16.7). */
    @Override
    public void nachLetztemFehlversuch(Auftrag auftrag, UUID fehlerId) {
        Optional<UUID> id = auftrag.nutzlast().uuid(STAPEL_ID);
        if (id.isEmpty()) {
            return;
        }
        LOG.errorf("Abschluss von Stapel %s gescheitert, Original bleibt unter eingang/ (fehler-id=%s)", id.get(),
                fehlerId);
        speichern.melden(id.get(), fehlertext(fehlerId));
    }

    static String fehlertext(UUID fehlerId) {
        return "Abschluss des Stapel-Originals gescheitert; das Original bleibt unter eingang/ (Fehler-ID " + fehlerId
                + ").";
    }

    private void archivieren(Auftrag auftrag, StapelAbschlussPort.Stand stand, StapelEntscheid.Archivieren entscheid)
            throws InterruptedException {
        UUID id = stand.id();
        StapelSchluessel schluessel = new StapelSchluessel(stand.empfangen().atZone(ZUERICH).getYear(), id);
        String version = eingangPruefen(stand, schluessel);
        if (!speichern.archivierungBeginnen(auftrag, id, schluessel.archiv())) {
            throw new IllegalStateException("Stapel " + id + " nicht mehr GETRENNT");
        }
        unterbrochen();
        AbgelegteDatei kopie = ablage.archivierenStapel(auftrag.mandant(), schluessel, version, stand.sha256(),
                vorgabe(entscheid));
        if (!kopie.schluessel().equals(schluessel.archiv()) || !kopie.sha256().equals(stand.sha256())) {
            throw new IllegalStateException("Archivierung von Stapel " + id + " mit unerwarteter Datei");
        }
        unterbrochen();
        LocalDate sperreBis = sperreBis(kopie.sperreBis()).orElse(null);
        String meldung = "Stapel-Original archiviert (SHA-256 " + stand.sha256() + ", "
                + (sperreBis == null ? "ohne Sperre" : "gesperrt bis " + sperreBis) + ").";
        if (!speichern.festhalten(auftrag, id, schluessel.archiv(), kopie.versionId(), sperreBis,
                entscheid.gesetzlichePflicht(), entscheid.aufbewahrenBis(), meldung)) {
            // eingang/ bleibt, damit ein späterer Versuch das Original noch findet
            throw new IllegalStateException("Stapel " + id + " nicht mehr GETRENNT");
        }
        ablage.loeschenStapelEingang(auftrag.mandant(), id);
        LOG.infof("Stapel %s abgeschlossen: Original archiviert (%s)", id,
                sperreBis == null ? "ohne Sperre" : "gesperrt");
    }

    /** Protokoll zuerst (tech.md Regel 3), dann löschen; scheitert das Löschen, räumt der nächste Lauf auf. */
    private void verwerfen(Auftrag auftrag, StapelAbschlussPort.Stand stand) {
        String meldung = "Stapel-Original gelöscht, alle Dokumente verworfen (SHA-256 " + stand.sha256() + ").";
        if (!speichern.verwerfen(auftrag, stand.id(), meldung)) {
            throw new IllegalStateException("Stapel " + stand.id() + " nicht mehr GETRENNT");
        }
        ablage.loeschenStapelEingang(auftrag.mandant(), stand.id());
        LOG.infof("Stapel %s verworfen: alle Dokumente verworfen, Original gelöscht", stand.id());
    }

    /** Das Original muss genau unter dem erwarteten Schlüssel liegen und eine Versions-ID haben; sonst kein Kopieren. */
    private static String eingangPruefen(StapelAbschlussPort.Stand stand, StapelSchluessel schluessel) {
        if (!stand.eingangSchluessel().equals(schluessel.eingang()) || stand.eingangVersion().isEmpty()) {
            throw new IllegalStateException("Stapel " + stand.id() + " ohne Original unter " + schluessel.eingang());
        }
        if (stand.archivSchluessel().filter(k -> !k.equals(schluessel.archiv())).isPresent()) {
            throw new IllegalStateException("Stapel " + stand.id() + " mit anderem Archivschlüssel vorgemerkt");
        }
        return stand.eingangVersion().get();
    }

    static Sperrvorgabe vorgabe(StapelEntscheid.Archivieren entscheid) {
        if (!entscheid.gesetzlichePflicht()) {
            return Sperrvorgabe.ohnePflicht();
        }
        return entscheid.aufbewahrenBis() == null ? Sperrvorgabe.unbefristet()
                : Sperrvorgabe.bis(entscheid.aufbewahrenBis());
    }

    /** Letzter gesperrter Tag in Europe/Zurich: die Sperre läuft bis zum Beginn des Folgetags (wie bei Dokumenten). */
    static Optional<LocalDate> sperreBis(Optional<Instant> sperre) {
        return sperre.map(i -> i.minusNanos(1).atZone(ZUERICH).toLocalDate());
    }

    private static void freigeben(DokumentArchivierungSperre.Sperre gehalten) {
        try {
            gehalten.close();
        } catch (RuntimeException e) {
            LOG.errorf("Archivierungssperre des Stapels konnte nicht freigegeben werden (fehler-id=%s)",
                    UUID.randomUUID());
        }
    }

    private static void unterbrochen() throws InterruptedException {
        if (Thread.currentThread().isInterrupted()) {
            throw new InterruptedException("Abschluss des Stapels unterbrochen");
        }
    }
}
