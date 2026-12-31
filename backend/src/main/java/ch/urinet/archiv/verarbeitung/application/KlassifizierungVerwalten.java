package ch.urinet.archiv.verarbeitung.application;

import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.ki.application.VorschlagsdateiPort;
import ch.urinet.archiv.ki.domain.ErfassungPrompt;
import ch.urinet.archiv.ki.domain.Vorschlagsdatei;
import ch.urinet.archiv.konfiguration.application.KonfigurationLesen;
import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.application.ZugriffProtokoll;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.protokoll.domain.ProtokollDetails;
import ch.urinet.archiv.protokoll.domain.ZugriffEintrag;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.verarbeitung.application.KlassifizierungPort.Abholung;
import ch.urinet.archiv.verarbeitung.application.KlassifizierungPort.AbgelaufeneSperre;
import ch.urinet.archiv.verarbeitung.application.KlassifizierungPort.Grenze;
import ch.urinet.archiv.verarbeitung.application.KlassifizierungPort.Sperre;
import ch.urinet.archiv.verarbeitung.domain.Klassifizierungszustand;
import ch.urinet.archiv.verarbeitung.domain.Nutzlast;
import ch.urinet.archiv.verarbeitung.domain.Quelltyp;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Abläufe für Abholen, Sperren, Zurückschreiben und Freigeben (Spec 09, Req 18.3–18.7). */
@ApplicationScoped
public class KlassifizierungVerwalten {

    private static final int MAX_ABHOLUNG = 5;

    private final KlassifizierungPort klassifizierung;
    private final KonfigurationLesen konfiguration;
    private final MandantAufloesung mandant;
    private final AblagePort ablage;
    private final VorschlagsdateiPort vorschlagsdatei;
    private final AuftragService auftraege;
    private final ZugriffProtokoll protokoll;
    private final KlassifizierungGrenzeKennzahl grenzKennzahl;
    private final int maxAbholungenProMinute;
    private final int renderSeitenMax;

    @Inject
    public KlassifizierungVerwalten(KlassifizierungPort klassifizierung, KonfigurationLesen konfiguration,
                                    MandantAufloesung mandant, AblagePort ablage,
                                    VorschlagsdateiPort vorschlagsdatei, AuftragService auftraege,
                                    ZugriffProtokoll protokoll, KlassifizierungGrenzeKennzahl grenzKennzahl,
                                    @ConfigProperty(name = "archiv.klassifizierung.abholungen-pro-minute",
                                            defaultValue = "6") int maxAbholungenProMinute,
                                    @ConfigProperty(name = "archiv.ki.render-seiten-max") int renderSeitenMax) {
        if (maxAbholungenProMinute < 1) {
            throw new IllegalArgumentException("Abholungslimit muss positiv sein");
        }
        if (renderSeitenMax < 1) {
            throw new IllegalArgumentException("Render-Seitenlimit muss positiv sein");
        }
        this.klassifizierung = klassifizierung;
        this.konfiguration = konfiguration;
        this.mandant = mandant;
        this.ablage = ablage;
        this.vorschlagsdatei = vorschlagsdatei;
        this.auftraege = auftraege;
        this.protokoll = protokoll;
        this.grenzKennzahl = grenzKennzahl;
        this.maxAbholungenProMinute = maxAbholungenProMinute;
        this.renderSeitenMax = renderSeitenMax;
    }

    @Transactional
    public List<Abholung> abholen(String tokenId, String erwarteterMandant) {
        MandantCode tokenMandant = mandant.pruefen();
        MandantCode code;
        try {
            code = new MandantCode(erwarteterMandant);
        } catch (IllegalArgumentException | NullPointerException e) {
            verweigert(tokenId, Optional.empty(), Fehlercode.ANFRAGE_UNGUELTIG);
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        if (!tokenMandant.equals(code)) {
            verweigert(tokenId, Optional.empty(), Fehlercode.NICHT_ERLAUBT);
            throw new FachFehler(Fehlercode.NICHT_ERLAUBT);
        }
        klassifizierung.abgelaufeneSperrenAktualisieren().forEach(this::abgelaufeneSperreProtokollieren);
        if (!lokalZuerst()) {
            return List.of();
        }
        var ergebnis = klassifizierung.abholen(tokenId, MAX_ABHOLUNG, maxAbholungenProMinute);
        ergebnis.grenze().ifPresent(grenze -> grenzeErreicht(tokenId, grenze));
        List<Abholung> abholungen = ergebnis.abholungen();
        abholungen.forEach(a -> protokoll(tokenId, a.dokumentId(), ProtokollAktion.ANZEIGEN));
        return abholungen;
    }

    private void abgelaufeneSperreProtokollieren(AbgelaufeneSperre sperre) {
        protokoll.schreiben(new ZugriffEintrag(Optional.of("token:" + sperre.tokenId()), Optional.empty(),
                ProtokollAktion.AENDERN, Optional.of(sperre.dokumentId()), Optional.empty(),
                new ProtokollDetails("LOKALE_KLASSIFIZIERUNG", null, Fehlercode.SPERRE_UNGUELTIG.name())));
    }

    @Transactional
    public Map<UUID, Klassifizierungszustand> zustaende(List<UUID> dokumente) {
        mandant.pruefen();
        return lokalZuerst() ? klassifizierung.zustaende(dokumente) : Map.of();
    }

    @Transactional
    public InputStream seiteLaden(String tokenId, UUID sperreId, int nummer) {
        mandant.pruefen();
        Sperre sperre = sperreLaden(tokenId, sperreId, false);
        if (!istBildweg(sperre.mime()) || !seiteZulaessig(nummer, sperre.seiten())) {
            throw new FachFehler(Fehlercode.NICHT_GEFUNDEN);
        }
        return vorschauLaden(tokenId, sperre, nummer);
    }

    @Transactional
    public InputStream letzteSeiteLaden(String tokenId, UUID sperreId) {
        mandant.pruefen();
        Sperre sperre = sperreLaden(tokenId, sperreId, false);
        if (!istBildweg(sperre.mime()) || sperre.seiten() == null || sperre.seiten() <= renderSeitenMax) {
            throw new FachFehler(Fehlercode.NICHT_GEFUNDEN);
        }
        return vorschauLaden(tokenId, sperre, sperre.seiten());
    }

    private InputStream vorschauLaden(String tokenId, Sperre sperre, int nummer) {
        InputStream bild = ablage.lesenVorschau(mandant.pruefen(), sperre.dokumentId(), nummer)
                .orElseThrow(() -> new FachFehler(Fehlercode.NICHT_GEFUNDEN));
        protokoll(tokenId, sperre.dokumentId(), ProtokollAktion.ANZEIGEN);
        return bild;
    }

    private boolean seiteZulaessig(int nummer, Integer seiten) {
        return nummer > 0 && seiten != null && nummer <= Math.min(seiten, renderSeitenMax);
    }

    @Transactional
    public void vorschlagZurueckschreiben(String tokenId, UUID sperreId, String promptVersion,
                                          String schemaVersion, Integer konfigurationVersion, byte[] rohdatei) {
        mandant.pruefen();
        if (konfigurationVersion == null) {
            verweigert(tokenId, Optional.empty(), Fehlercode.ANFRAGE_UNGUELTIG);
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        if (!ErfassungPrompt.VERSION.equals(promptVersion) || !Vorschlagsdatei.FORMAT.equals(schemaVersion)) {
            verweigert(tokenId, Optional.empty(), Fehlercode.VERSION_ABWEICHEND);
            throw new FachFehler(Fehlercode.VERSION_ABWEICHEND);
        }
        Sperre sperre = sperreLaden(tokenId, sperreId, true);
        if (!dokumentUnveraendert(sperre)) {
            verweigert(tokenId, Optional.of(sperre.dokumentId()), Fehlercode.DOKUMENT_GEAENDERT);
            throw new FachFehler(Fehlercode.DOKUMENT_GEAENDERT);
        }

        Vorschlagsdatei datei;
        byte[] kanonisch;
        try {
            datei = vorschlagsdatei.lesen(rohdatei);
            if (sperre.sha256() == null || !sperre.sha256().equals(datei.sha256())) {
                throw new IllegalArgumentException("Prüfsumme abweichend");
            }
            kanonisch = vorschlagsdatei.schreiben(datei);
        } catch (IllegalArgumentException e) {
            verweigert(tokenId, Optional.of(sperre.dokumentId()), Fehlercode.VORSCHLAG_UNGUELTIG);
            throw new FachFehler(Fehlercode.VORSCHLAG_UNGUELTIG);
        }

        String json = new String(kanonisch, StandardCharsets.UTF_8);
        if (!klassifizierung.vorschlagSichern(tokenId, sperreId, sperre.dokumentVersion(), json, datei.modell())) {
            Optional<Sperre> aktuell = klassifizierung.sperreLaden(tokenId, sperreId, false);
            if (aktuell.filter(s -> s.gueltig() && "OFFEN".equals(s.status())).isEmpty()) {
                verweigert(tokenId, Optional.of(sperre.dokumentId()), Fehlercode.SPERRE_UNGUELTIG);
                throw new FachFehler(Fehlercode.SPERRE_UNGUELTIG);
            }
            verweigert(tokenId, Optional.of(sperre.dokumentId()), Fehlercode.DOKUMENT_GEAENDERT);
            throw new FachFehler(Fehlercode.DOKUMENT_GEAENDERT);
        }
        // Ohne DOKUMENT_VERSION: Ändert ein Mensch das Dokument vor der Abarbeitung, entsteht der Vorschlag trotzdem.
        // Der Partner und sein Name wechseln gemeinsam, wenn die bisherige Verknüpfung aus einem KI-Vorschlag stammt
        // oder Partnerkennung und -name noch leer sind; Importnamen und eigene Verknüpfungen bleiben unverändert.
        auftraege.einreihen(VerarbeitungSpeichern.KI_VORSCHLAG, new Nutzlast(Map.of(
                VerarbeitenHandler.DOKUMENT_ID, sperre.dokumentId())));
        protokoll(tokenId, sperre.dokumentId(), ProtokollAktion.AENDERN);
    }

    @Transactional
    public void freigeben(String tokenId, UUID sperreId, boolean ohneErgebnis) {
        mandant.pruefen();
        Optional<Sperre> gesperrt = klassifizierung.sperreLaden(tokenId, sperreId, false);
        if (gesperrt.isEmpty() || !gesperrt.get().gueltig() || !"OFFEN".equals(gesperrt.get().status())) {
            verweigert(tokenId, gesperrt.map(Sperre::dokumentId), Fehlercode.NICHT_GEFUNDEN);
            throw new FachFehler(Fehlercode.NICHT_GEFUNDEN);
        }
        if (!klassifizierung.freigeben(tokenId, sperreId, ohneErgebnis)) {
            verweigert(tokenId, Optional.of(gesperrt.get().dokumentId()), Fehlercode.NICHT_GEFUNDEN);
            throw new FachFehler(Fehlercode.NICHT_GEFUNDEN);
        }
        protokoll(tokenId, gesperrt.get().dokumentId(), ProtokollAktion.AENDERN);
    }

    @Transactional
    public void sperrenAufheben(UUID dokumentId, Benutzer benutzer) {
        mandant.pruefen();
        if (klassifizierung.sperrenAufheben(dokumentId)) {
            protokoll.schreiben(new ZugriffEintrag(Optional.of(benutzer.id()),
                    Optional.of(benutzer.rolle().name()), ProtokollAktion.AENDERN, Optional.of(dokumentId),
                    Optional.empty(), new ProtokollDetails("LOKALE_SPERRUNG_AUFGEHOBEN", null, null)));
        }
    }

    @Transactional
    public void gescheiterteZuruecksetzen(UUID dokumentId) {
        mandant.pruefen();
        if (!lokalZuerst() || !klassifizierung.gescheiterteZuruecksetzen(dokumentId)) {
            throw new FachFehler(Fehlercode.NICHT_GEFUNDEN);
        }
    }

    private Sperre sperreLaden(String tokenId, UUID sperreId, boolean sperren) {
        Optional<Sperre> gefunden = klassifizierung.sperreLaden(tokenId, sperreId, sperren);
        if (gefunden.isEmpty()) {
            verweigert(tokenId, Optional.empty(), Fehlercode.SPERRE_UNGUELTIG);
            throw new FachFehler(Fehlercode.SPERRE_UNGUELTIG);
        }
        Sperre sperre = gefunden.get();
        if (!sperre.gueltig() || !"OFFEN".equals(sperre.status())) {
            verweigert(tokenId, Optional.of(sperre.dokumentId()), Fehlercode.SPERRE_UNGUELTIG);
            throw new FachFehler(Fehlercode.SPERRE_UNGUELTIG);
        }
        return sperre;
    }

    private void verweigert(String tokenId, Optional<UUID> dokumentId, Fehlercode fehlercode) {
        protokoll.schreibenVerweigerung(new ZugriffEintrag(Optional.of("token:" + tokenId), Optional.empty(),
                ProtokollAktion.VERWEIGERT, dokumentId, Optional.empty(),
                new ProtokollDetails("LOKALE_KLASSIFIZIERUNG", null, fehlercode.name())));
    }

    private boolean lokalZuerst() {
        return "lokal-zuerst".equals(konfiguration.aktuell().einstellungen().erstklassifizierung()
                .wirksamerModus());
    }

    private static boolean dokumentUnveraendert(Sperre sperre) {
        return sperre.dokumentVersion() == sperre.aktuelleVersion()
                && "EINGANGSKORB".equals(sperre.dokumentStatus())
                && !sperre.bestaetigt() && !sperre.vorschlagVorhanden();
    }

    public static boolean istBildweg(String mime) {
        return Quelltyp.ausMedientyp(mime).map(Quelltyp::istBild).orElse(false);
    }

    private void protokoll(String tokenId, UUID dokumentId, ProtokollAktion aktion) {
        protokoll.schreiben(new ZugriffEintrag(Optional.of("token:" + tokenId), Optional.empty(), aktion,
                Optional.of(dokumentId), Optional.empty(), ProtokollDetails.KEINE));
    }

    private void grenzeErreicht(String tokenId, Grenze grenze) {
        String grund = "KLASSIFIZIERUNG_" + grenze.name();
        protokoll.schreiben(new ZugriffEintrag(Optional.of("token:" + tokenId), Optional.empty(),
                ProtokollAktion.ANZEIGEN, Optional.empty(), Optional.empty(),
                new ProtokollDetails(grund, null, null)));
        grenzKennzahl.erreicht(mandant.pruefen(), grenze);
    }
}
