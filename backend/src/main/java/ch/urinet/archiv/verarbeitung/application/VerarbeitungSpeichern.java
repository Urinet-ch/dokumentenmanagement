package ch.urinet.archiv.verarbeitung.application;

import ch.urinet.archiv.dokument.application.DokumentVerarbeitungPort;
import ch.urinet.archiv.dokument.application.DokumentVerarbeitungPort.Verarbeitungsergebnis;
import ch.urinet.archiv.dokument.application.DokumentVerarbeitungPort.Verarbeitungsstand;
import ch.urinet.archiv.dokument.application.DublettenPruefung;
import ch.urinet.archiv.dokument.domain.DokumentStatus;
import ch.urinet.archiv.konfiguration.application.KonfigurationLesen;
import ch.urinet.archiv.ki.application.KiProbelaufPort;
import ch.urinet.archiv.ki.application.LokalerVorschlagPort;
import ch.urinet.archiv.verarbeitung.domain.AuftragTyp;
import ch.urinet.archiv.verarbeitung.domain.Nutzlast;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

/**
 * Kurze Transaktionen des {@link VerarbeitenHandler} (design.md «Pflichten der Handler», (2)): Jede schreibende Methode
 * sichert zuerst den Anspruch auf den Auftrag und hält dessen Zeilensperre bis zum Commit; ohne Anspruch schreibt sie
 * nichts ({@link AuftragService.AnspruchVerloren}). Eigene Klasse, weil {@code @Transactional} nur über den Proxy wirkt.
 */
@ApplicationScoped
public class VerarbeitungSpeichern {

    public static final AuftragTyp KI_VORSCHLAG = new AuftragTyp("KI_VORSCHLAG");
    public static final String PROBE_LAUF = "probeLauf";
    public static final String ONLINE_VORSCHLAG_ANFORDERN = "onlineVorschlagAnfordern";

    private final DokumentVerarbeitungPort dokumente;
    private final AuftragService auftraege;
    private final KonfigurationLesen konfiguration;
    private final LokalerVorschlagPort lokaleVorschlaege;
    private final KiProbelaufPort proben;
    private final int kontingentSchwelle;
    private final Duration kontingentZeitfenster;

    @Inject
    public VerarbeitungSpeichern(DokumentVerarbeitungPort dokumente, AuftragService auftraege,
                                 KonfigurationLesen konfiguration, LokalerVorschlagPort lokaleVorschlaege,
                                 KiProbelaufPort proben,
                                 @ConfigProperty(name = "archiv.ocr.kontingent.schwelle", defaultValue = "3")
                                 int kontingentSchwelle,
                                 @ConfigProperty(name = "archiv.ocr.kontingent.zeitfenster", defaultValue = "PT15M")
                                 Duration kontingentZeitfenster) {
        if (kontingentSchwelle < 1 || kontingentSchwelle > 1000
                || kontingentZeitfenster.compareTo(Duration.ofSeconds(1)) < 0
                || kontingentZeitfenster.compareTo(Duration.ofDays(1)) > 0) {
            throw new IllegalArgumentException("Ungültige OCR-Kontingentgrenze");
        }
        this.dokumente = dokumente;
        this.auftraege = auftraege;
        this.konfiguration = konfiguration;
        this.lokaleVorschlaege = lokaleVorschlaege;
        this.proben = proben;
        this.kontingentSchwelle = kontingentSchwelle;
        this.kontingentZeitfenster = kontingentZeitfenster;
    }

    VerarbeitungSpeichern(DokumentVerarbeitungPort dokumente, AuftragService auftraege,
                          KonfigurationLesen konfiguration, LokalerVorschlagPort lokaleVorschlaege,
                          int kontingentSchwelle, Duration kontingentZeitfenster) {
        this(dokumente, auftraege, konfiguration, lokaleVorschlaege, null, kontingentSchwelle,
                kontingentZeitfenster);
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public Optional<Verarbeitungsstand> laden(UUID id) {
        return dokumente.laden(id);
    }

    /**
     * Sichert den Anspruch und setzt {@code VERARBEITUNG}. Die Transaktion enthält keinen Aufruf an den Object Storage:
     * Abgeleitete Dateien früherer, abgebrochener Läufe löscht der Handler erst nach dem Commit, ohne Sperre, und prüft
     * vor dem Löschen den Anspruch mit {@link #anspruchPruefen} (Review PR #54, S2).
     *
     * @return {@code false}, wenn das Dokument nicht mehr zu verarbeiten ist (nichts geändert)
     */
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public boolean beginnen(Auftrag auftrag, UUID id) {
        auftraege.anspruchSichern(auftrag);
        return dokumente.verarbeitungBeginnen(id);
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public Start starten(Auftrag auftrag, UUID id) {
        auftraege.anspruchSichern(auftrag);
        if (dokumente.verarbeitungskontingentErreicht(id, kontingentSchwelle, kontingentZeitfenster)) {
            return dokumente.verarbeitungskontingentUeberspringen(id, kontingentText())
                    ? Start.KONTINGENT : Start.NICHT_GESTARTET;
        }
        return dokumente.verarbeitungBeginnen(id) ? Start.GESTARTET : Start.NICHT_GESTARTET;
    }

    /**
     * Prüft den Anspruch in einer eigenen, kurzen Transaktion; wirft {@link AuftragService.AnspruchVerloren}, wenn er
     * nicht mehr hält. Hält er, kann seit dem Auflisten der abgeleiteten Dateien kein späterer Lauf welche abgelegt
     * haben, weil ein späterer Lauf erst nach dem Verlust dieses Anspruchs beginnt.
     */
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public void anspruchPruefen(Auftrag auftrag) {
        auftraege.anspruchSichern(auftrag);
    }

    /** Ob die Verarbeitung ohne mitgelieferten lokalen Vorschlag den modellfreien QR-Lesepfad braucht. */
    public boolean qrLokalErfassen(UUID id) {
        return lokalZuerst() && !lokaleVorschlaege.vorhanden(id);
    }

    private boolean lokalZuerst() {
        return "lokal-zuerst".equals(konfiguration.aktuell().einstellungen().erstklassifizierung().wirksamerModus());
    }

    /**
     * Speichert das Ergebnis und reiht {@code KI_VORSCHLAG} in derselben Transaktion ein (kein doppelter Folgeauftrag).
     * Status: {@code EINGANGSKORB} bei {@code pdfa_fehlt} (Req 5.9) und ohne freigegebene KI oder Handler ohne Vorschlag;
     * sonst bleibt {@code VERARBEITUNG}, bis der
     * {@link KiVorschlagHandler} fertig ist (Aufgabe 3.2). Die Nutzlast von {@code KI_VORSCHLAG} trägt die
     * {@code version} nach dem Speichern ({@link VerarbeitenHandler#DOKUMENT_VERSION}).
     * <p>
     * {@code ohneKi} (Generator, Req 11.2): die Metadaten sind schon bestätigt, darum {@code ARCHIVIERUNG} und Auftrag
     * {@code ARCHIVIEREN} statt {@code KI_VORSCHLAG}; bei {@code pdfa_fehlt} {@code EINGANGSKORB} ohne Folgeauftrag, der
     * Inhaber bestätigt dort mit {@code ohnePdfa} (Req 5.9).
     *
     * @return {@code false}, wenn das Dokument nicht mehr in {@code VERARBEITUNG} ist (nichts geschrieben)
     */
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public boolean ergebnisSpeichern(Auftrag auftrag, UUID id, Verarbeitungsergebnis ergebnis, boolean ohneKi) {
        return ergebnisSpeichern(auftrag, id, ergebnis, ohneKi, !ohneKi && lokalZuerst());
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public boolean ergebnisSpeichern(Auftrag auftrag, UUID id, Verarbeitungsergebnis ergebnis, boolean ohneKi,
                                     boolean lokalZuerst) {
        auftraege.anspruchSichern(auftrag);
        if (ohneKi) {
            DokumentStatus status = ergebnis.pdfaFehlt() ? DokumentStatus.EINGANGSKORB : DokumentStatus.ARCHIVIERUNG;
            if (dokumente.ergebnisSpeichern(id, ergebnis, status).isEmpty()) {
                return false;
            }
            if (status == DokumentStatus.ARCHIVIERUNG) {
                if (auftraege.hatHandler(DublettenPruefung.TYP)) {
                    auftraege.einreihen(DublettenPruefung.TYP,
                            new Nutzlast(Map.of(VerarbeitenHandler.DOKUMENT_ID, id)));
                }
                auftraege.einreihen(ArchivierenHandler.TYP,
                        new Nutzlast(Map.of(VerarbeitenHandler.DOKUMENT_ID, id)));
            }
            return true;
        }
        Optional<UUID> probeLauf = Optional.empty();
        boolean lokalerVorschlag = lokaleVorschlaege.vorhanden(id);
        var aktuelleKonfiguration = konfiguration.aktuell();
        boolean lokalBereitstellen = lokalZuerst && !lokalerVorschlag;
        boolean kiFreigegeben = aktuelleKonfiguration.kiTexte().kiFreigegeben();
        boolean ki = !lokalBereitstellen && auftraege.hatHandler(KI_VORSCHLAG)
                && (lokalerVorschlag || kiFreigegeben);
        if (!ki && !lokalBereitstellen && auftraege.hatHandler(KI_VORSCHLAG) && proben != null) {
            probeLauf = proben.reservieren(id, aktuelleKonfiguration.version());
            ki = probeLauf.isPresent();
        }
        DokumentStatus status = ergebnis.pdfaFehlt() || !ki ? DokumentStatus.EINGANGSKORB : DokumentStatus.VERARBEITUNG;
        OptionalInt version = dokumente.ergebnisSpeichern(id, ergebnis, status, lokalBereitstellen);
        if (version.isEmpty()) {
            return false;
        }
        if (ki) {
            Map<String, Object> nutzlast = new java.util.LinkedHashMap<>();
            nutzlast.put(VerarbeitenHandler.DOKUMENT_ID, id);
            nutzlast.put(VerarbeitenHandler.DOKUMENT_VERSION, version.getAsInt());
            probeLauf.ifPresent(lauf -> nutzlast.put(PROBE_LAUF, lauf));
            auftraege.einreihen(KI_VORSCHLAG, new Nutzlast(nutzlast));
        }
        return true;
    }

    /** Für den Hook nach dem letzten Fehlversuch: der Auftrag ist schon {@code FEHLER}, darum ohne Anspruch. */
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public boolean fehlerSetzen(UUID id, String fehlertext) {
        return dokumente.fehlerSetzen(id, fehlertext);
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public boolean grenzfehlerSetzen(long auftragId, UUID id, String fehlertext) {
        dokumente.verarbeitungsgrenzeFesthalten(auftragId, id, kontingentZeitfenster);
        return dokumente.fehlerSetzen(id, fehlertext);
    }

    private static String kontingentText() {
        return "Die Umwandlung wurde nicht gestartet. Das Original ist unverändert. Bitte später erneut versuchen.";
    }

    public enum Start {
        GESTARTET,
        KONTINGENT,
        NICHT_GESTARTET
    }
}
