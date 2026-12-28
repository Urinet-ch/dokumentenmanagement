package ch.urinet.archiv.ki.application;

import ch.urinet.archiv.gemeinsam.domain.Ursachen;
import ch.urinet.archiv.konfiguration.application.KonfigurationLesen;
import ch.urinet.archiv.konfiguration.application.DateinamenTreffer;
import ch.urinet.archiv.konfiguration.domain.Klassifikation;
import ch.urinet.archiv.konfiguration.domain.KlassifikationWert;
import ch.urinet.archiv.konfiguration.domain.Konfiguration;
import ch.urinet.archiv.dokumentart.application.ZusatzSchemaPruefer;
import ch.urinet.archiv.ki.domain.ArtEintrag;
import ch.urinet.archiv.ki.domain.ErfassungMandant;
import ch.urinet.archiv.ki.domain.ErfassungPrompt;
import ch.urinet.archiv.ki.domain.Feld;
import ch.urinet.archiv.ki.domain.KiKlassifikation;
import ch.urinet.archiv.ki.domain.Merkmale;
import ch.urinet.archiv.ki.domain.QrDaten;
import ch.urinet.archiv.ki.domain.Rohvorschlag;
import ch.urinet.archiv.ki.domain.SteuerVorschlag;
import ch.urinet.archiv.ki.domain.Vorschlag;
import ch.urinet.archiv.ki.domain.VorschlagNachbearbeitung;
import ch.urinet.archiv.mandant.application.MandantEinstellungen;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.steuer.domain.SteuerKategorie;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Metadaten-Extraktor der Erfassung (Aufgabe 3.2; Req 7.1–7.3, 7.5, 7.6, 7.11, 7.12; design.md «KI»), Ablauf wie im
 * Golden-Lauf: Swiss QR Code vor dem KI-Aufruf lesen, Prompt v6 bauen (mit Korrekturbeispielen aus
 * {@link BeispielAuswahl}, Aufgabe 3.3, Req 7.9), grundsätzlich ein Aufruf über {@link KiPort}, bei einer
 * Antwort ausserhalb des Schemas genau eine Nachfrage und bei {@link KiPort.AusgabeAbgeschnitten} genau eine
 * Wiederholung mit doppelter Ausgabegrenze, danach {@link VorschlagNachbearbeitung}. Jeder Aufruf landet in
 * {@code ki_verbrauch}. Antwortet das Modell zweimal ungültig oder fehlt das Token, gibt es keinen Vorschlag (Req 7.3);
 * antwortet es nicht, wirft sie {@link KiAusfall} (Fehlversuch des Auftrags, Req 5.4). Das Log nennt nur die
 * Dokument-ID, die Kennung des Prompts und Klassennamen, nie Inhalte (Req 16.7).
 */
@ApplicationScoped
public class MetadatenExtraktion {

    private static final Logger LOG = Logger.getLogger(MetadatenExtraktion.class);
    static final String NACHFRAGE_GRUND = "Schemafehler";

    private final KiPort ki;
    private final QrLeserPort qrLeser;
    private final SeitenbildPort seitenbild;
    private final KiVerbrauchPort verbrauch;
    private final KonfigurationLesen konfiguration;
    private final ZusatzSchemaPruefer zusatzSchema;
    private final MandantEinstellungen einstellungen;
    private final BeispielAuswahl beispiele;
    private final SteuerVorschlagAblage steuerVorschlagAblage;
    private final SteuerNachlaufBudget steuerNachlaufBudget;
    private final KiProbelaufVerwaltung proben;
    private final Duration musterZeitgrenze;
    private final BigDecimal schwelle;

    @Inject
    public MetadatenExtraktion(KiPort ki, QrLeserPort qrLeser, SeitenbildPort seitenbild, KiVerbrauchPort verbrauch,
                               KonfigurationLesen konfiguration, ZusatzSchemaPruefer zusatzSchema,
                               MandantEinstellungen einstellungen, BeispielAuswahl beispiele,
                               SteuerVorschlagAblage steuerVorschlagAblage,
                               SteuerNachlaufBudget steuerNachlaufBudget,
                               KiProbelaufVerwaltung proben,
                               @ConfigProperty(name = "archiv.dokumentart.muster-zeitgrenze") Duration musterZeitgrenze,
                               @ConfigProperty(name = "archiv.ki.schwelle") BigDecimal schwelle) {
        this.ki = ki;
        this.qrLeser = qrLeser;
        this.seitenbild = seitenbild;
        this.verbrauch = verbrauch;
        this.konfiguration = konfiguration;
        this.zusatzSchema = zusatzSchema;
        this.einstellungen = einstellungen;
        this.beispiele = beispiele;
        this.steuerVorschlagAblage = steuerVorschlagAblage;
        this.steuerNachlaufBudget = steuerNachlaufBudget;
        this.proben = proben;
        this.musterZeitgrenze = musterZeitgrenze;
        this.schwelle = schwelle;
    }

    public MetadatenExtraktion(KiPort ki, QrLeserPort qrLeser, SeitenbildPort seitenbild, KiVerbrauchPort verbrauch,
                               KonfigurationLesen konfiguration, ZusatzSchemaPruefer zusatzSchema,
                               MandantEinstellungen einstellungen, BeispielAuswahl beispiele,
                               SteuerVorschlagAblage steuerVorschlagAblage, Duration musterZeitgrenze,
                               BigDecimal schwelle) {
        this(ki, qrLeser, seitenbild, verbrauch, konfiguration, zusatzSchema, einstellungen, beispiele,
                steuerVorschlagAblage, null, null, musterZeitgrenze, schwelle);
    }

    public MetadatenExtraktion(KiPort ki, QrLeserPort qrLeser, SeitenbildPort seitenbild, KiVerbrauchPort verbrauch,
                               KonfigurationLesen konfiguration, ZusatzSchemaPruefer zusatzSchema,
                               MandantEinstellungen einstellungen, BeispielAuswahl beispiele,
                               SteuerVorschlagAblage steuerVorschlagAblage, SteuerNachlaufBudget steuerNachlaufBudget,
                               Duration musterZeitgrenze, BigDecimal schwelle) {
        this(ki, qrLeser, seitenbild, verbrauch, konfiguration, zusatzSchema, einstellungen, beispiele,
                steuerVorschlagAblage, steuerNachlaufBudget, null, musterZeitgrenze, schwelle);
    }

    public MetadatenExtraktion(KiPort ki, QrLeserPort qrLeser, SeitenbildPort seitenbild, KiVerbrauchPort verbrauch,
                               KonfigurationLesen konfiguration, ZusatzSchemaPruefer zusatzSchema,
                               MandantEinstellungen einstellungen, BeispielAuswahl beispiele,
                               Duration musterZeitgrenze) {
        this(ki, qrLeser, seitenbild, verbrauch, konfiguration, zusatzSchema, einstellungen, beispiele, null,
                musterZeitgrenze, new BigDecimal("0.9"));
    }

    /**
     * @param text    Text für Modell, Nachbearbeitung und Kopf/Fuss-Erkennung wie im Golden-Lauf ({@code pdftotext
     *                -layout}), Seiten durch Seitenvorschub getrennt; bei {@code pdfa_fehlt} der Volltext
     * @param qr      Swiss QR Code aus {@link #qr(UUID, List)}; leer bei {@code pdfa_fehlt}
     * @param bild    Seitenbild des Bildwegs aus {@link #bild(UUID, List)}: Quelle ist ein Bild (Handy-Erfassung), das Bild
     *                geht statt des Texts an das Modell (Req 7.1); leer für den Textweg
     * @param eingang Eingangsdatum in Europe/Zurich (Regel R3)
     */
    public record Eingabe(UUID dokumentId, MandantCode mandant, String text, Optional<QrDaten> qr,
                          Optional<Seitenbild> bild, LocalDate eingang, Optional<DateinamenTreffer> dateinameRegel,
                          boolean steuerNachlauf, Optional<UUID> probeLauf) {
        public Eingabe(UUID dokumentId, MandantCode mandant, String text, Optional<QrDaten> qr,
                       Optional<byte[]> bild, LocalDate eingang) {
            this(dokumentId, mandant, text, qr, bild.map(bytes -> new Seitenbild(bytes, 1)), eingang,
                    Optional.empty(), false, Optional.empty());
        }

        public Eingabe(UUID dokumentId, MandantCode mandant, String text, Optional<QrDaten> qr,
                       Optional<Seitenbild> bild, LocalDate eingang, Optional<DateinamenTreffer> dateinameRegel) {
            this(dokumentId, mandant, text, qr, bild, eingang, dateinameRegel, false);
        }

        public Eingabe(UUID dokumentId, MandantCode mandant, String text, Optional<QrDaten> qr,
                       Optional<Seitenbild> bild, LocalDate eingang, Optional<DateinamenTreffer> dateinameRegel,
                       boolean steuerNachlauf) {
            this(dokumentId, mandant, text, qr, bild, eingang, dateinameRegel, steuerNachlauf, Optional.empty());
        }

        public Eingabe {
            Objects.requireNonNull(dokumentId, "dokumentId");
            Objects.requireNonNull(mandant, "mandant");
            text = text == null ? "" : text;
            Objects.requireNonNull(qr, "qr");
            Objects.requireNonNull(bild, "bild");
            Objects.requireNonNull(eingang, "eingang");
            Objects.requireNonNull(dateinameRegel, "dateinameRegel");
            Objects.requireNonNull(probeLauf, "probeLauf");
        }
    }

    public record Seitenbild(byte[] jpeg, int seiten) {
        public Seitenbild {
            Objects.requireNonNull(jpeg, "jpeg");
            if (seiten < 1) {
                throw new IllegalArgumentException("Ein Seitenbild braucht mindestens eine Seite");
            }
        }
    }

    /**
     * Erster Swiss QR Code auf den gerenderten Seiten (Req 7.11); ohne Seiten keiner. Eine Seite über
     * {@code archiv.ki.render-pixel-max} lässt der Leser aus (Review PR #120).
     */
    public Optional<QrDaten> qr(UUID dokumentId, List<Path> seiten, Instant ende) {
        return seiten.isEmpty() ? Optional.empty() : qrLeser.lesen(dokumentId, seiten, ende);
    }

    /**
     * Seitenbild des Bildwegs wie im Golden-Lauf (Req 7.1); ohne Seiten keines (dann geht der Text an das Modell).
     * Ebenso keines, wenn eine Seite einen ungültigen Kopf oder mehr als {@code archiv.ki.render-pixel-max} Pixel hat
     * ({@link SeiteUngeeignet}, Review PR #120): kein Fehlversuch, denn jeder Versuch brächte dasselbe; das Log warnt
     * mit der ID.
     *
     * @throws IOException wenn eine Seite sonst nicht lesbar ist (Fehlversuch des Auftrags)
     */
    public Optional<Seitenbild> bild(UUID dokumentId, List<Path> seiten) throws IOException {
        if (seiten.isEmpty()) {
            return Optional.empty();
        }
        try {
            return Optional.of(new Seitenbild(seitenbild.jpeg(seiten), seiten.size()));
        } catch (SeiteUngeeignet e) {
            LOG.warnf("Seitenbild für Dokument %s nicht erstellt (%s): weiter ohne Seitenbild", dokumentId,
                    Ursachen.ketteMitMeldung(e));
            return Optional.empty();
        }
    }

    /**
     * Vorschlag nach der Nachbearbeitung; leer, wenn das Modell zweimal ausserhalb des Schemas antwortete (Req 7.3).
     *
     * @throws KiAusfall wenn das Modell nicht antwortete (Timeout, HTTP-Fehler, Netz): Fehlversuch des Auftrags,
     *                   wiederholt nach Req 5.4; ohne Token dagegen leer und ohne Request
     */
    public Optional<Vorschlag> vorschlagen(Eingabe eingabe) {
        Konfiguration konfig = konfiguration.aktuell();
        Optional<Vorschlag> dateinameVorschlag = DateinamenAbgleich.anwenden(Optional.empty(),
                eingabe.dateinameRegel(), eingabe.text());
        Optional<Vorschlag> rueckfall = eingabe.probeLauf().isPresent() ? Optional.empty() : dateinameVorschlag;
        if (!konfig.kiTexte().kiFreigegeben() && eingabe.probeLauf().isEmpty()) {
            return dateinameVorschlag;
        }
        if (!darfAufrufen(eingabe)) {
            return rueckfall;
        }
        Aufbau aufbau = aufbau(konfig, eingabe.mandant());
        List<ArtEintrag> alleArten = aufbau.alleArten();
        List<ArtEintrag> arten = aufbau.arten();
        if (arten.isEmpty()) {
            return rueckfall;
        }
        ErfassungMandant mandant = aufbau.mandant();
        List<KiKlassifikation> klassifikationen = aufbau.klassifikationen();
        Set<String> eigeneArten = mandant.eigeneArten();
        List<SteuerKategorie> steuerKategorien = steuerVorschlagAblage.steuerfunktionAktiv()
                ? steuerVorschlagAblage.kategorien(eingabe.mandant()).stream()
                .filter(kategorie -> steuerVorschlagAblage.aktiveKategorie(kategorie.code())
                        .filter(kategorie::equals).isPresent())
                .toList()
                : List.of();
        Optional<QrDaten> qr = eingabe.qr();
        String auswahl = beispiele.fuer(eingabe.dokumentId(), eingabe.mandant(),
                ErfassungPrompt.gekuerzt(eingabe.text()), qr.filter(QrDaten::gueltig).map(QrDaten::iban), mandant);
        String systemPrompt = ErfassungPrompt.system(mandant.name(),
                ErfassungPrompt.artListe(arten, eigeneArten, mandant.name()),
                konfig.kiTexte().rolle(), konfig.kiTexte().feldregeln(), klassifikationen,
                steuerKategorien.stream().map(k -> new ErfassungPrompt.SteuerKategoriePrompt(k.code(), k.name()))
                        .toList(), !auswahl.isEmpty());
        Optional<Seitenbild> bild = eingabe.bild();
        String text = bild.isPresent() ? "" : ErfassungPrompt.gekuerzt(eingabe.text());
        KiPort.Anfrage anfrage = new KiPort.Anfrage(systemPrompt, ErfassungPrompt.qr(qr), text,
                bild.map(Seitenbild::jpeg), bild.map(Seitenbild::seiten).orElse(0), Optional.empty(), auswahl, arten,
                klassifikationen, steuerKategorien);
        String schemaKennung = ki.antwortschemaFuerKennung(anfrage);
        String kennung = ErfassungPrompt.hash(systemPrompt, schemaKennung, ki.artCodes(anfrage),
                ErfassungPrompt.BILDWEG);
        if (!ErfassungPrompt.GATE_KENNUNG.equals(kennung)) {
            LOG.warnf("KI-Vorschlag für Dokument %s mit Prompt %s statt %s aus dem Gate (Mandantenname oder Arten "
                    + "weichen ab)", eingabe.dokumentId(), kennung, ErfassungPrompt.GATE_KENNUNG);
        }
        String verbrauchszweck = eingabe.steuerNachlauf()
                ? KiVerbrauchPort.STEUER_NACHLAUF : KiVerbrauchPort.ERFASSUNG;
        if (!darfAufrufen(eingabe)) {
            return rueckfall;
        }
        KiPort.Antwort antwort = aufrufen(anfrage, verbrauchszweck, eingabe.steuerNachlauf());
        if (antwort instanceof KiPort.Schemafehler) {
            if (!darfAufrufen(eingabe)) {
                return rueckfall;
            }
            antwort = aufrufen(anfrage.nachfrage(NACHFRAGE_GRUND), verbrauchszweck, eingabe.steuerNachlauf());
        }
        boolean ausgabeWiederholt = antwort instanceof KiPort.AusgabeAbgeschnitten;
        if (ausgabeWiederholt) {
            if (!darfAufrufen(eingabe)) {
                return rueckfall;
            }
            antwort = aufrufen(anfrage, verbrauchszweck, eingabe.steuerNachlauf(), true);
        }
        return switch (antwort) {
            case KiPort.Gueltig g -> {
                VorschlagNachbearbeitung.Ergebnis bearbeitung = VorschlagNachbearbeitung.bearbeiteMitProtokoll(
                        g.vorschlag(), qr, eingabe.text(), mandant, alleArten, klassifikationen, eingabe.eingang(),
                        Merkmale.Frist.cpu(musterZeitgrenze));
                bearbeitung.abgebrochen().forEach(nr -> LOG.warnf(
                        "Dokumentart-Muster %d für Dokument %s nach %s abgebrochen, gilt als nicht zutreffend", nr,
                        eingabe.dokumentId(), musterZeitgrenze));
                Vorschlag vorschlag = bearbeitung.vorschlag();
                if (vorschlag.qr() != null) {
                    LOG.infof("Swiss QR Code von Dokument %s: Anzahl %d, Grund %s", eingabe.dokumentId(),
                            vorschlag.qr().anzahl(), vorschlag.qr().grund());
                }
                LOG.infof("KI-Vorschlag für Dokument %s (Prompt %s, Nachbearbeitung %s, QR %s, Bildweg %s)",
                        eingabe.dokumentId(), kennung, VorschlagNachbearbeitung.FASSUNG,
                        qr.isPresent(), bild.isPresent());
                yield DateinamenAbgleich.anwenden(Optional.of(vorschlag), eingabe.dateinameRegel(), eingabe.text())
                        .map(v -> steuerVorschlaege(v, g.vorschlag().steuerVorschlaege(), steuerKategorien));
            }
            case KiPort.Schemafehler s -> {
                LOG.warnf("KI-Vorschlag für Dokument %s ohne Ergebnis: %s ausserhalb des Schemas (%s)",
                        eingabe.dokumentId(), ausgabeWiederholt ? "Wiederholung" : "Nachfrage", s.grund());
                yield rueckfall;
            }
            case KiPort.AusgabeAbgeschnitten a -> throw new KiAusgabeUnvollstaendig();
            case KiPort.Ausfall a -> throw new KiAusfall(eingabe.dokumentId(), a.grund());
            case KiPort.OhneZugang o -> {
                LOG.warnf("KI-Vorschlag für Dokument %s ohne Ergebnis: kein Token für das Sprachmodell",
                        eingabe.dokumentId());
                yield rueckfall;
            }
        };
    }

    private boolean darfAufrufen(Eingabe eingabe) {
        return eingabe.probeLauf().map(lauf -> proben != null
                        && proben.darfAufrufen(eingabe.mandant(), lauf, eingabe.dokumentId()))
                .orElseGet(() -> konfiguration.aktuell().kiTexte().kiFreigegeben());
    }

    /** Bearbeitet den mitgelieferten Rohvorschlag ohne Modellaufruf und ohne KI-Freigabe nach. */
    public Optional<Vorschlag> lokalVorschlagen(Eingabe eingabe, Rohvorschlag roh) {
        Konfiguration konfig = konfiguration.aktuell();
        List<ArtEintrag> alleArten = arten(konfig, zusatzSchema);
        List<ArtEintrag> kiArten = alleArten.stream().filter(ArtEintrag::kiVorschlag).toList();
        Set<String> eigeneArten = alleArten.stream().filter(ArtEintrag::selbstAusgestellt)
                .map(ArtEintrag::code).collect(Collectors.toUnmodifiableSet());
        MandantEinstellungen.Werte werte = einstellungen.lesen(eingabe.mandant());
        ErfassungMandant mandant = new ErfassungMandant(werte.name(), konfig.einstellungen().kennungen().uid(),
                konfig.einstellungen().kennungen().ibans(), eigeneArten,
                alleArten.stream().flatMap(art -> art.belegnummerMuster().stream()).toList());
        List<KiKlassifikation> klassifikationen = klassifikationen(konfig, kiArten);
        VorschlagNachbearbeitung.Ergebnis ergebnis = VorschlagNachbearbeitung.bearbeiteMitProtokoll(
                roh, eingabe.qr(), eingabe.text(), mandant, kiArten, klassifikationen, eingabe.eingang(),
                Merkmale.Frist.cpu(musterZeitgrenze), true,
                alleArten.stream().anyMatch(a -> a.gruppen().contains("finanz")));
        ergebnis.abgebrochen().forEach(nr -> LOG.warnf(
                "Belegnummer-Muster %d für Dokument %s nach %s abgebrochen, gilt als nicht zutreffend", nr,
                eingabe.dokumentId(), musterZeitgrenze));
        Vorschlag v = ergebnis.vorschlag();
        boolean qrPartner = "QR".equals(v.herkunft().get("partnerName"));
        boolean dateinamePartner = eingabe.dateinameRegel().map(t -> t.felder().get("partner"))
                .isPresent();
        String partner = v.partnerName();
        boolean partnerVorhanden = partner != null && !partner.isBlank();
        Map<Feld, BigDecimal> sicherheit = new EnumMap<>(Feld.class);
        sicherheit.putAll(v.sicherheit());
        Map<String, String> herkunft = new LinkedHashMap<>(v.herkunft());
        if (ergebnis.artAusRohvorschlag()) {
            setzen(herkunft, "art", v.art());
        }
        setzen(herkunft, "titel", v.titel());
        setzen(herkunft, "datum", v.datum());
        setzen(herkunft, "partnerName", partner);
        setzen(herkunft, "belegnummer", v.belegnummer());
        setzen(herkunft, "richtung", v.richtung());
        setzen(herkunft, "betrag", v.betrag());
        setzen(herkunft, "waehrung", v.waehrung());
        setzen(herkunft, "faelligkeit", v.faelligkeit());
        setzen(herkunft, "qrReferenz", v.qrReferenz());
        if (dateinamePartner || !partnerVorhanden) {
            herkunft.remove("partnerUid");
            herkunft.remove("partnerIban");
            herkunft.remove("partnerEmail");
        } else if (!qrPartner) {
            setzen(herkunft, "partnerUid", v.partnerUid());
            setzen(herkunft, "partnerIban", v.partnerIban());
            setzen(herkunft, "partnerEmail", v.partnerEmail());
        }
        if (!v.tags().isEmpty()) {
            herkunft.put("tags", "LOKAL");
        }
        v.dynamischeWerte().keySet().forEach(feld -> herkunft.put(feld, "LOKAL"));
        Vorschlag lokal = new Vorschlag(v.art(), v.titel(), v.datum(), partner,
                dateinamePartner || !partnerVorhanden || qrPartner && !v.herkunft().containsKey("partnerUid")
                        ? null : v.partnerUid(),
                dateinamePartner || !partnerVorhanden ? null : v.partnerIban(),
                qrPartner || dateinamePartner || !partnerVorhanden ? null : v.partnerEmail(),
                v.belegnummer(), v.richtung(), v.betrag(), v.waehrung(), v.faelligkeit(), v.qrReferenz(),
                v.vertraulichkeit(), v.tags(), sicherheit, v.mandantIstAussteller(), v.umstufung(),
                v.dynamischeWerte(), v.dynamischeSicherheit(), herkunft, v.bittePruefen(), List.of(), v.qr(),
                v.qrCode());
        return DateinamenAbgleich.anwenden(Optional.of(lokal), eingabe.dateinameRegel(), eingabe.text());
    }

    private static void setzen(Map<String, String> herkunft, String name, Object wert) {
        if (wert != null) {
            herkunft.putIfAbsent(name, "LOKAL");
        }
    }

    private record Aufbau(List<ArtEintrag> alleArten, List<ArtEintrag> arten, ErfassungMandant mandant,
                          List<KiKlassifikation> klassifikationen) {
    }

    private Aufbau aufbau(Konfiguration konfig, MandantCode code) {
        MandantEinstellungen.Werte werte = einstellungen.lesen(code);
        List<ArtEintrag> alleArten = arten(konfig, zusatzSchema);
        Set<String> eigeneArten = alleArten.stream().filter(ArtEintrag::selbstAusgestellt)
                .map(ArtEintrag::code).collect(Collectors.toUnmodifiableSet());
        List<ArtEintrag> arten = ErfassungPrompt.schemaArten(
                alleArten.stream().filter(ArtEintrag::kiVorschlag).toList(), eigeneArten);
        ErfassungMandant mandant = new ErfassungMandant(werte.name(), konfig.einstellungen().kennungen().uid(),
                konfig.einstellungen().kennungen().ibans(), eigeneArten,
                alleArten.stream().flatMap(art -> art.belegnummerMuster().stream()).toList());
        return new Aufbau(alleArten, arten, mandant, klassifikationen(konfig, arten));
    }

    /** Ergebnis von {@link #rohvorschlag}: der Rohvorschlag nur bei {@link Status#GUELTIG}. */
    public record LokaleAntwort(Status status, Rohvorschlag roh, String modell) {
        public enum Status {
            GUELTIG, OHNE_ERGEBNIS, KEINE_ART, KEIN_ZUGANG
        }
    }

    /**
     * Rohvorschlag für die lokale Auswertung (Spec 09, Req 17.8): derselbe Prompt und dasselbe Antwortschema wie
     * {@link #vorschlagen}, unabhängig von der KI-Freigabe, ohne Korrekturbeispiele, ohne Steuerkategorien, ohne
     * Eintrag in {@code ki_verbrauch} und ohne Nachbearbeitung; ein Aufruf, bei ungültiger Antwort eine Nachfrage.
     *
     * @throws KiAusfall wenn das Modell nicht antwortete
     */
    public LokaleAntwort rohvorschlag(Eingabe eingabe) {
        return rohvorschlag(eingabe, () -> true);
    }

    /**
     * Wie {@link #rohvorschlag(Eingabe)}, prüft aber vor jedem einzelnen Modellaufruf die lokale Freigabe.
     */
    public LokaleAntwort rohvorschlag(Eingabe eingabe, BooleanSupplier modellPortZulaessig) {
        Aufbau aufbau = aufbau(konfiguration.aktuell(), eingabe.mandant());
        if (aufbau.arten().isEmpty()) {
            return new LokaleAntwort(LokaleAntwort.Status.KEINE_ART, null, null);
        }
        Optional<QrDaten> qr = eingabe.qr();
        String systemPrompt = ErfassungPrompt.system(aufbau.mandant().name(),
                ErfassungPrompt.artListe(aufbau.arten(), aufbau.mandant().eigeneArten(), aufbau.mandant().name()),
                konfiguration.aktuell().kiTexte().rolle(), konfiguration.aktuell().kiTexte().feldregeln(),
                aufbau.klassifikationen(), List.of(), false);
        Optional<Seitenbild> bild = eingabe.bild();
        String text = bild.isPresent() ? "" : ErfassungPrompt.gekuerzt(eingabe.text());
        KiPort.Anfrage anfrage = new KiPort.Anfrage(systemPrompt, ErfassungPrompt.qr(qr), text,
                bild.map(Seitenbild::jpeg), bild.map(Seitenbild::seiten).orElse(0), Optional.empty(), "",
                aufbau.arten(), aufbau.klassifikationen(), List.of());
        if (!modellPortZulaessig.getAsBoolean()) {
            return new LokaleAntwort(LokaleAntwort.Status.KEIN_ZUGANG, null, null);
        }
        KiPort.Antwort antwort = ki.metadaten(anfrage);
        if (antwort instanceof KiPort.Schemafehler) {
            if (!modellPortZulaessig.getAsBoolean()) {
                return new LokaleAntwort(LokaleAntwort.Status.KEIN_ZUGANG, null, null);
            }
            antwort = ki.metadaten(anfrage.nachfrage(NACHFRAGE_GRUND));
        }
        if (antwort instanceof KiPort.AusgabeAbgeschnitten) {
            if (!modellPortZulaessig.getAsBoolean()) {
                return new LokaleAntwort(LokaleAntwort.Status.KEIN_ZUGANG, null, null);
            }
            antwort = ki.metadatenWiederholen(anfrage);
        }
        return switch (antwort) {
            case KiPort.Gueltig g -> new LokaleAntwort(LokaleAntwort.Status.GUELTIG, g.vorschlag(),
                    g.verbrauch().modell());
            case KiPort.Schemafehler s -> new LokaleAntwort(LokaleAntwort.Status.OHNE_ERGEBNIS, null, null);
            case KiPort.AusgabeAbgeschnitten a -> new LokaleAntwort(LokaleAntwort.Status.OHNE_ERGEBNIS, null, null);
            case KiPort.Ausfall a -> throw new KiAusfall(eingabe.dokumentId(), a.grund());
            case KiPort.OhneZugang o -> new LokaleAntwort(LokaleAntwort.Status.KEIN_ZUGANG, null, null);
        };
    }

    private Vorschlag steuerVorschlaege(Vorschlag v, List<SteuerVorschlag> roh,
                                        List<SteuerKategorie> kategorien) {
        String waehrung = v.waehrung() != null && v.waehrung().matches("[A-Z]{3}") ? v.waehrung() : null;
        List<SteuerVorschlag> geprueft = roh.stream()
                .map(kandidat -> {
                    String jahr = kandidat.steuerjahr() != null && kandidat.steuerjahr().matches("[0-9]{4}")
                            && !kandidat.steuerjahr().equals("0000") ? kandidat.steuerjahr() : null;
                    String code = kategorien.stream().anyMatch(k -> k.code().equals(kandidat.kategorieCode())
                            && steuerVorschlagAblage.aktiveKategorie(k.code()).filter(k::equals).isPresent())
                            ? kandidat.kategorieCode() : null;
                    BigDecimal betrag = steuerbetrag(kandidat.betrag());
                    BigDecimal jahrSicherheit = sicherheit(kandidat.sicherheitSteuerjahr());
                    BigDecimal kategorieSicherheit = sicherheit(kandidat.sicherheitKategorie());
                    BigDecimal betragSicherheit = sicherheit(kandidat.sicherheitBetrag());
                    return new SteuerVorschlag(jahr, code, betrag,
                            jahrSicherheit, kategorieSicherheit, betragSicherheit,
                            jahr == null || code == null || betrag == null || waehrung == null
                                    || jahrSicherheit.compareTo(schwelle) < 0
                                    || kategorieSicherheit.compareTo(schwelle) < 0
                                    || betragSicherheit.compareTo(schwelle) < 0, waehrung);
                })
                .toList();
        return new Vorschlag(v.art(), v.titel(), v.datum(), v.partnerName(), v.partnerUid(), v.partnerIban(),
                v.partnerEmail(), v.belegnummer(), v.richtung(), v.betrag(), v.waehrung(), v.faelligkeit(),
                v.qrReferenz(), v.vertraulichkeit(), v.tags(), v.sicherheit(), v.mandantIstAussteller(),
                v.umstufung(), v.dynamischeWerte(), v.dynamischeSicherheit(), v.herkunft(), v.bittePruefen(), geprueft,
                v.qr(), v.qrCode());
    }

    private static BigDecimal steuerbetrag(BigDecimal wert) {
        if (wert == null) {
            return null;
        }
        try {
            BigDecimal betrag = wert.setScale(2, RoundingMode.UNNECESSARY);
            return betrag.precision() <= 12 ? betrag : null;
        } catch (ArithmeticException e) {
            return null;
        }
    }

    private static BigDecimal sicherheit(BigDecimal wert) {
        return wert != null && wert.compareTo(BigDecimal.ZERO) >= 0 && wert.compareTo(BigDecimal.ONE) <= 0
                ? wert : BigDecimal.ZERO;
    }

    private static List<ArtEintrag> arten(Konfiguration konfiguration, ZusatzSchemaPruefer zusatzSchema) {
        return konfiguration.arten().stream()
                .filter(Konfiguration.Art::aktiv)
                .sorted(java.util.Comparator.comparingInt(Konfiguration.Art::reihenfolge))
                .map(art -> new ArtEintrag(art.code(), art.name(), art.beschreibung(), art.vertraulichkeit(),
                        art.gruppen(), art.selbstAusgestellt(), art.kiVorschlag(), art.belegnummerMuster(),
                        art.fremdbelegArt(), art.ohneZahlungsdatenArt(), art.kiFelder(), art.kiHinweise(),
                        art.reihenfolge(), art.zusatzSchema(), art.zusatzFeldTypen(),
                        art.klassifikationen().stream().map(k -> k.klassifikation()).toList(),
                        zusatzSchema.feldBeschreibungen(art.zusatzSchema()), art.qrReferenzMuster()))
                .toList();
    }

    private static List<KiKlassifikation> klassifikationen(Konfiguration konfiguration, List<ArtEintrag> arten) {
        Set<String> zugeordnet = arten.stream().flatMap(art -> art.klassifikationen().stream())
                .collect(Collectors.toUnmodifiableSet());
        return konfiguration.klassifikationen().stream()
                .filter(Klassifikation::aktiv)
                .filter(Klassifikation::kiVorschlag)
                .filter(klassifikation -> zugeordnet.contains(klassifikation.code()))
                .map(klassifikation -> new KiKlassifikation(klassifikation.code(), klassifikation.name(),
                        klassifikation.beschreibung(), klassifikation.mehrfach(),
                        klassifikation.werte().stream().filter(KlassifikationWert::aktiv)
                                .map(wert -> new KiKlassifikation.Wert(wert.code(),
                                wert.name(), wert.beschreibung(), wert.aktiv())).toList()))
                .toList();
    }

    private KiPort.Antwort aufrufen(KiPort.Anfrage anfrage, String zweck, boolean steuerNachlauf) {
        return aufrufen(anfrage, zweck, steuerNachlauf, false);
    }

    private KiPort.Antwort aufrufen(KiPort.Anfrage anfrage, String zweck, boolean steuerNachlauf,
                                    boolean ausgabeWiederholen) {
        if (steuerNachlauf && (steuerVorschlagAblage == null || !steuerVorschlagAblage.steuerfunktionAktiv())) {
            throw new SteuerNachlaufDeaktiviert();
        }
        if (steuerNachlauf && (steuerNachlaufBudget == null || !steuerNachlaufBudget.darfFortsetzen())) {
            throw new SteuerNachlaufBudgetErschoepft();
        }
        KiPort.Antwort antwort = ausgabeWiederholen ? ki.metadatenWiederholen(anfrage) : ki.metadaten(anfrage);
        if (antwort instanceof KiPort.OhneZugang) {
            return antwort;
        }
        try {
            verbrauch.erfassen(zweck, antwort.verbrauch());
        } catch (RuntimeException e) {
            if (steuerNachlauf) {
                throw e;
            }
            LOG.warnf("KI-Verbrauch nicht gespeichert (%s)", e.getClass().getName());
        }
        return antwort;
    }
}
