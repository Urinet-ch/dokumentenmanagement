package ch.urinet.archiv.protokoll.application;

import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.ablage.domain.ManifestDatei;
import ch.urinet.archiv.ablage.domain.ManifestTeil;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantRegister;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.application.ManifestDaten.Blatt;
import ch.urinet.archiv.protokoll.application.ManifestDaten.ManifestStand;
import ch.urinet.archiv.protokoll.application.ManifestDaten.NeuesManifest;
import ch.urinet.archiv.protokoll.application.ManifestDaten.Pruefdatei;
import ch.urinet.archiv.protokoll.application.ManifestDaten.Zeitstempel;
import ch.urinet.archiv.protokoll.domain.Jcs;
import ch.urinet.archiv.protokoll.domain.ManifestEintrag;
import ch.urinet.archiv.protokoll.domain.ManifestFenster;
import ch.urinet.archiv.protokoll.domain.ManifestInhalt;
import ch.urinet.archiv.protokoll.domain.ManifestSignatur;
import ch.urinet.archiv.protokoll.domain.ProtokollHash;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.protokoll.domain.ProtokollFilter;
import ch.urinet.archiv.protokoll.domain.ProtokollZeile;
import ch.urinet.archiv.protokoll.domain.Pruefdaten;
import ch.urinet.archiv.protokoll.domain.Pruefbericht;
import ch.urinet.archiv.protokoll.domain.Vorher;
import ch.urinet.archiv.protokoll.domain.ZeitstempelVerweis;
import jakarta.enterprise.context.ApplicationScoped;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Übernimmt nach ausdrücklichem Auftrag nur fehlende DB-Einträge aus einer vollständig geprüften Manifestkette.
 * Objektspeicherdateien werden weder verändert noch neu geschrieben.
 */
@ApplicationScoped
public class ManifestWiederherstellen {

    private static final int MAX_TAGE = 7;
    private static final Pattern PROTOKOLL_STAND = Pattern.compile("^Wiederherstellung auf Stand (\\d{4}-\\d{2}-\\d{2}); ");
    private static final Pattern PROTOKOLL_TAG = Pattern.compile("(?:^|; )(\\d{4}-\\d{2}-\\d{2}): fehlende Dateieinträge ");

    private final ManifestDaten daten;
    private final ManifestSpeichern speichern;
    private final ManifestPruefen pruefen;
    private final AblagePort ablage;
    private final ZeitstempelPort zeitstempel;
    private final JsonLeser leser;
    private final ManifestSchluessel schluessel;
    private final MandantRegister register;
    private final MandantKontext kontext;
    private final ProtokollAbfrage protokoll;

    public ManifestWiederherstellen(ManifestDaten daten, ManifestSpeichern speichern, ManifestPruefen pruefen,
                                   AblagePort ablage, ZeitstempelPort zeitstempel, JsonLeser leser,
                                   ManifestSchluessel schluessel, MandantRegister register, MandantKontext kontext,
                                   ProtokollAbfrage protokoll) {
        this.daten = daten;
        this.speichern = speichern;
        this.pruefen = pruefen;
        this.ablage = ablage;
        this.zeitstempel = zeitstempel;
        this.leser = leser;
        this.schluessel = schluessel;
        this.register = register;
        this.kontext = kontext;
        this.protokoll = protokoll;
    }

    public Ergebnis ausfuehren(MandantCode mandant, LocalDate von, LocalDate bis, LocalDate stand, String wer,
                              boolean neueWiederherstellung, boolean uebernehmen) {
        if (bis.isBefore(von) || bis.toEpochDay() - von.toEpochDay() >= MAX_TAGE) {
            throw new Abgelehnt("Der Bereich muss ein bis sieben Tage umfassen");
        }
        if (wer.isBlank() || wer.codePointCount(0, wer.length()) > 80
                || wer.codePoints().anyMatch(Character::isISOControl)) {
            throw new Abgelehnt("Die ausführende Person ist ungültig");
        }
        return kontext.mit(mandant, () -> ausfuehrenImKontext(mandant, von, bis, stand, wer,
                neueWiederherstellung, uebernehmen));
    }

    private Ergebnis ausfuehrenImKontext(MandantCode mandant, LocalDate von, LocalDate bis, LocalDate stand,
                                        String wer, boolean neueWiederherstellung, boolean uebernehmen) {
        ManifestDaten.Sperre sperre = daten.sperren()
                .orElseThrow(() -> new Abgelehnt("Ein anderer Manifestlauf ist aktiv"));
        try (sperre) {
            Planung planung = planen(mandant, von, bis, stand, neueWiederherstellung);
            List<Plan> plaene = planung.plaene();
            List<Tag> tage = plaene.stream().map(Plan::tag).toList();
            if (uebernehmen && tage.stream().noneMatch(Tag::abweichung) && !planung.fruehereUebernahme()) {
                throw new Abgelehnt("Kein Datenverlust festgestellt; den normalen Manifestlauf verwenden");
            }
            Ergebnis ergebnis = new Ergebnis(von, bis, stand, tage, neueWiederherstellung, uebernehmen,
                    planung.fruehereUebernahme());
            if (uebernehmen) {
                speichern.wiederherstellen(mandant, plaene.stream().map(Plan::manifest).toList(), wer,
                        ergebnis.beschreibung());
            }
            return ergebnis;
        }
    }

    private Planung planen(MandantCode mandant, LocalDate von, LocalDate bis, LocalDate stand,
                           boolean neueWiederherstellung) {
        Optional<ManifestStand> letzter = speichern.letztes();
        if (!stand.isBefore(von)) {
            LocalDate ersterTag = ManifestErzeugen.naechstes(Optional.empty(), () -> register.erstellt(mandant));
            throw new Abgelehnt("--stand muss der letzte Datenbank-Manifesttag nach dem Restore sein "
                    + "(ohne Manifest: der Tag vor der Mandantenanlage) und vor dem ersten fehlenden Tag "
                    + von + " liegen" + standHinweis(letzter, ersterTag));
        }
        boolean fruehereUebernahme = standPruefen(mandant, stand, letzter, neueWiederherstellung);
        LocalDate erwartet = letzter.map(letzterStand -> letzterStand.datum().plusDays(1))
                .orElseGet(() -> ManifestErzeugen.naechstes(Optional.empty(), () -> register.erstellt(mandant)));
        if (!erwartet.equals(von)) {
            throw new Abgelehnt("Der Bereich muss beim nächsten fehlenden Datenbank-Manifest beginnen (" + erwartet + ")");
        }
        if (bis.isAfter(ManifestErzeugen.zielTag(ch.urinet.archiv.verarbeitung.domain.Nutzlast.leer(), Instant.now()))) {
            throw new Abgelehnt("Der Bereich enthält noch nicht fällige Manifeste");
        }
        letzter.ifPresent(letzterStand -> vorgaengerPruefen(mandant, letzterStand));
        Set<String> bereitsManifestiert = new HashSet<>(speichern.manifestierteTabellenBis(von));
        Pruefbericht bericht = pruefen.pruefen(mandant, von, bis, false);
        if (!bericht.ok() || bericht.anzahlGeprueft() != bis.toEpochDay() - von.toEpochDay() + 1) {
            String details = bericht.fehler().isEmpty() ? "" : ": " + String.join("; ", bericht.fehler());
            throw new Abgelehnt("Die Manifeste oder ihre Signaturen und Verkettung bestehen die Prüfung nicht"
                    + details);
        }
        List<Plan> manifeste = new ArrayList<>();
        for (LocalDate datum = von; !datum.isAfter(bis); datum = datum.plusDays(1)) {
            if (speichern.stand(datum).isPresent()) {
                throw new Abgelehnt("Ein Manifest im Bereich ist bereits in der Datenbank festgehalten");
            }
            AbgelegtesManifest abgelegt = manifest(mandant, datum);
            NeuesManifest manifest = abgelegt.manifest();
            ManifestInhalt inhalt = manifest.inhalt();
            Set<String> abgedecktBeimSammeln = new HashSet<>(bereitsManifestiert);
            if (java.util.Collections.disjoint(inhalt.protokolle().keySet(),
                    ProtokollZeilenSerialisierung.altbestandTabellen())) {
                abgedecktBeimSammeln.addAll(ProtokollZeilenSerialisierung.altbestandTabellen());
            }
            ManifestSpeichern.Sammlung sammlung = speichern.sammeln(mandant,
                    new ManifestFenster(datum, inhalt.von(), inhalt.bis()), abgedecktBeimSammeln);
            Map<String, ProtokollHash> aktuell = ManifestErzeugen.protokolle(sammlung.blaetter());
            if (!ManifestSpeichern.PROTOKOLLE.containsAll(inhalt.protokolle().keySet())) {
                throw new Abgelehnt("Unbekannte Protokolltabelle im Manifest " + datum);
            }
            Map<String, Anzahl> tabellen = new LinkedHashMap<>();
            Map<String, List<Blatt>> gesicherteBlaetter = new LinkedHashMap<>();
            tabellen.putAll(tabellenAbgleichen(datum, inhalt.protokolle(), aktuell));
            for (String tabelle : tabellen.keySet()) {
                if (tabellen.get(tabelle).gleich()) {
                    gesicherteBlaetter.put(tabelle, sammlung.blaetter().get(tabelle));
                }
            }
            bereitsManifestiert.addAll(inhalt.protokolle().keySet());
            Set<DateiIdentitaet> bestand = sammlung.eintraege().stream()
                    .map(DateiIdentitaet::aus).collect(Collectors.toSet());
            Set<DateiIdentitaet> manifestBestand = inhalt.eintraege().stream()
                    .map(DateiIdentitaet::aus).collect(Collectors.toSet());
            List<ManifestEintrag> fehlende = inhalt.eintraege().stream()
                    .filter(e -> !bestand.contains(DateiIdentitaet.aus(e))).toList();
            List<ManifestEintrag> ueberzaehlige = sammlung.eintraege().stream()
                    .filter(e -> !manifestBestand.contains(DateiIdentitaet.aus(e))).toList();
            List<DateiReferenz> dokumente = java.util.stream.Stream.concat(fehlende.stream(), ueberzaehlige.stream())
                    .map(e -> new DateiReferenz(e.dokument(), e.variante())).distinct()
                    .sorted(java.util.Comparator.comparing((DateiReferenz e) -> e.dokument().toString())
                            .thenComparing(DateiReferenz::variante)).toList();
            Tag tag = new Tag(datum, fehlende.size(), ueberzaehlige.size(), dokumente, tabellen,
                    abgelegt.fehlendeDienste());
            manifeste.add(new Plan(new NeuesManifest(inhalt, manifest.json(), manifest.sig(),
                    manifest.zeitstempel(), gesicherteBlaetter), tag));
        }
        return new Planung(List.copyOf(manifeste), fruehereUebernahme);
    }

    static Map<String, Anzahl> tabellenAbgleichen(LocalDate datum, Map<String, ProtokollHash> erwartet,
                                                   Map<String, ProtokollHash> aktuell) {
        Set<String> tabellenZuPruefen = new java.util.TreeSet<>(erwartet.keySet());
        tabellenZuPruefen.addAll(ProtokollHash.BESTEHENDE_TABELLEN);
        ProtokollHash leereWurzel = ProtokollHash.aus(new byte[0]);
        Map<String, Anzahl> ergebnis = new LinkedHashMap<>();
        for (String tabelle : tabellenZuPruefen) {
            ProtokollHash soll = erwartet.getOrDefault(tabelle, leereWurzel);
            ProtokollHash ist = aktuell.getOrDefault(tabelle, leereWurzel);
            long sollAnzahl = soll.anzahl();
            long istAnzahl = ist.anzahl();
            boolean gleich = soll.equals(ist);
            if (!gleich && istAnzahl >= sollAnzahl) {
                throw new Abgelehnt(datum + ": " + tabelle + " weicht ab (Soll " + sollAnzahl
                        + ", Ist " + istAnzahl + "); manuelle Klärung erforderlich");
            }
            ergebnis.put(tabelle, new Anzahl(sollAnzahl, istAnzahl, gleich));
        }
        return ergebnis;
    }

    private boolean standPruefen(MandantCode mandant, LocalDate stand, Optional<ManifestStand> letzter,
                                 boolean neueWiederherstellung) {
        LocalDate ersterTag = ManifestErzeugen.naechstes(Optional.empty(), () -> register.erstellt(mandant));
        if (stand.isBefore(ersterTag.minusDays(1))
                || (letzter.isEmpty() && !stand.equals(ersterTag.minusDays(1)))
                || (letzter.isPresent() && stand.isAfter(letzter.get().datum()))) {
            throw new Abgelehnt("--stand entspricht nicht dem letzten Datenbankmanifest nach dem Restore"
                    + standHinweis(letzter, ersterTag));
        }
        Set<LocalDate> belegt = new HashSet<>();
        boolean neuerVorgangBelegt = false;
        Optional<String> fruehererStand = Optional.empty();
        int seite = 0;
        ProtokollZeile.Seite ergebnis;
        do {
            ergebnis = protokoll.suchen(new ProtokollFilter(Optional.empty(), Optional.empty(), Optional.empty(),
                    Optional.empty(), Optional.of(ProtokollAktion.WIEDERHERSTELLUNG), seite++,
                    ProtokollFilter.MAX_GROESSE));
            for (ProtokollZeile zeile : ergebnis.eintraege()) {
                if (zeile.details().isEmpty()) {
                    continue;
                }
                Object grund = leser.objekt(zeile.details().get().getBytes(java.nio.charset.StandardCharsets.UTF_8))
                        .get("grund");
                if (!(grund instanceof String text)) {
                    continue;
                }
                Matcher ursprung = PROTOKOLL_STAND.matcher(text);
                if (!ursprung.find()) {
                    continue;
                }
                String protokollStand = ursprung.group(1);
                if (protokollStand.equals(stand.toString())
                        && text.startsWith("Wiederherstellung auf Stand " + stand + "; neue Wiederherstellung; ")) {
                    neuerVorgangBelegt = true;
                }
                Matcher tage = PROTOKOLL_TAG.matcher(text);
                while (tage.find()) {
                    LocalDate tag = LocalDate.parse(tage.group(1));
                    if (tag.equals(stand) && !protokollStand.equals(stand.toString())) {
                        fruehererStand = Optional.of(protokollStand);
                    }
                    if (protokollStand.equals(stand.toString())) {
                        belegt.add(tag);
                    }
                }
            }
        } while ((long) seite * ProtokollFilter.MAX_GROESSE < ergebnis.gesamt());
        if (fruehererStand.isPresent() && !neueWiederherstellung) {
            throw neueWiederherstellungNoetig(stand, fruehererStand.get(), letzter, ersterTag);
        }
        if (neueWiederherstellung && (letzter.isEmpty() || (!stand.equals(letzter.get().datum())
                && !neuerVorgangBelegt))) {
            throw new Abgelehnt("Eine neue Wiederherstellung muss mit dem letzten Datenbankmanifest beginnen"
                    + standHinweis(letzter, ersterTag));
        }
        if (letzter.isPresent()) {
            if (!stand.equals(ersterTag.minusDays(1)) && speichern.stand(stand).isEmpty()) {
                throw new Abgelehnt("--stand ist nicht in der Datenbank festgehalten"
                        + standHinweis(letzter, ersterTag));
            }
            for (LocalDate tag = stand.plusDays(1); !tag.isAfter(letzter.get().datum()); tag = tag.plusDays(1)) {
                if (!belegt.contains(tag) || speichern.stand(tag).isEmpty()) {
                    throw new Abgelehnt("--stand muss dem letzten Datenbankmanifest nach dem Restore entsprechen; "
                            + "frühere Übernahmen sind nicht lückenlos belegt" + standHinweis(letzter, ersterTag));
                }
            }
        }
        return belegt.stream().anyMatch(tag -> tag.isAfter(stand));
    }

    private Abgelehnt neueWiederherstellungNoetig(LocalDate stand, String bisherigerStand,
                                                   Optional<ManifestStand> letzter, LocalDate ersterTag) {
        return new Abgelehnt("--stand " + stand + " wurde bereits mit Stand " + bisherigerStand
                + " übernommen. Für Teilaufrufe denselben Stand wie beim ersten Aufruf verwenden; "
                + "--neue-wiederherstellung gilt nur nach einem neuen Restore."
                + standHinweis(letzter, ersterTag));
    }

    private static String standHinweis(Optional<ManifestStand> letzter, LocalDate ersterTag) {
        return letzter.map(s -> " (letztes Datenbankmanifest: " + s.datum() + ")")
                .orElse(" (kein Datenbankmanifest; Tag vor Mandantenanlage: " + ersterTag.minusDays(1) + ")");
    }

    private void vorgaengerPruefen(MandantCode mandant, ManifestStand stand) {
        ManifestDatei abgelegt = teil(mandant, stand.datum(), ManifestTeil.JSON);
        if (!abgelegt.datei().sha256().equals(stand.sha256())) {
            throw new Abgelehnt("Das gespeicherte Vorgänger-Manifest stimmt nicht mit der Ablage überein");
        }
        Pruefbericht bericht = pruefen.pruefen(mandant, stand.datum(), stand.datum(), true);
        if (!bericht.ok() || bericht.anzahlGeprueft() != 1) {
            throw new Abgelehnt("Der Vorgänger stimmt nicht mit seinen festgehaltenen Nachweisen überein");
        }
    }

    private AbgelegtesManifest manifest(MandantCode mandant, LocalDate datum) {
        ManifestDatei json = teil(mandant, datum, ManifestTeil.JSON);
        ManifestDatei sig = teil(mandant, datum, ManifestTeil.SIG);
        Map<String, Object> baum;
        ManifestInhalt inhalt;
        try {
            baum = leser.objekt(json.inhalt());
            if (!Arrays.equals(Jcs.utf8(baum), json.inhalt())) {
                throw new Abgelehnt("Das Manifest " + datum + " ist nicht kanonisch");
            }
            inhalt = ManifestInhalt.aus(baum);
        } catch (IllegalArgumentException e) {
            throw new Abgelehnt("Das Manifest " + datum + " ist ungültig");
        }
        if (!inhalt.mandant().equals(mandant.wert()) || !inhalt.datum().equals(datum)
                || !ManifestSignatur.pruefen(schluessel.oeffentlich(), json.inhalt(), sig.inhalt())) {
            throw new Abgelehnt("Mandant, Datum oder Signatur des Manifests " + datum + " ist ungültig");
        }
        Optional<Vorher> folge = folgemanifest(mandant, datum.plusDays(1), json.datei().sha256());
        List<String> dienste = folge.map(f -> f.zeitstempel().stream()
                .map(z -> z.dienst()).toList())
                .orElseGet(zeitstempel::dienste);
        List<Zeitstempel> stempel = stempel(mandant, datum, json.inhalt(), sig.inhalt(), dienste);
        if (stempel.isEmpty()) {
            throw new Abgelehnt("Das Manifest " + datum + " hat keinen gültigen Zeitstempel; fehlende Dienste: "
                    + String.join(", ", dienste));
        }
        if (folge.isPresent() && !folge.get().equals(ManifestErzeugen.verweis(sig.datei().sha256(), stempel))) {
            throw new Abgelehnt("Die Nachweise des Manifests " + datum + " stimmen nicht mit dem Folgemanifest überein");
        }
        List<String> erwarteteDienste = java.util.stream.Stream.concat(zeitstempel.dienste().stream(),
                dienste.stream()).distinct().toList();
        List<String> fehlendeDienste = erwarteteDienste.stream()
                .filter(dienst -> stempel.stream().noneMatch(s -> s.dienst().equals(dienst))).toList();
        return new AbgelegtesManifest(new NeuesManifest(inhalt, json.datei(), sig.datei(), stempel,
                Map.<String, List<Blatt>>of()), fehlendeDienste);
    }

    private Optional<Vorher> folgemanifest(MandantCode mandant, LocalDate datum, String vorgaengerSha256) {
        Optional<ManifestDatei> datei = ablage.lesenManifest(mandant, datum, ManifestTeil.JSON);
        if (datei.isEmpty()) {
            return Optional.empty();
        }
        ManifestDatei signatur = teil(mandant, datum, ManifestTeil.SIG);
        try {
            Map<String, Object> baum = leser.objekt(datei.get().inhalt());
            if (!Arrays.equals(Jcs.utf8(baum), datei.get().inhalt())) {
                throw new Abgelehnt("Das Folgemanifest " + datum + " ist nicht kanonisch");
            }
            if (!text(baum, "mandant").equals(mandant.wert())
                    || !LocalDate.parse(text(baum, "datum")).equals(datum)
                    || !ManifestSignatur.pruefen(schluessel.oeffentlich(), datei.get().inhalt(), signatur.inhalt())) {
                throw new Abgelehnt("Mandant, Datum oder Signatur des Folgemanifests " + datum + " ist ungültig");
            }
            if (!text(baum, "vorher_sha256").equals(vorgaengerSha256)) {
                throw new Abgelehnt("Der Vorgängerverweis des Folgemanifests " + datum + " stimmt nicht");
            }
            Map<String, Object> erneuerung = objekt(baum.get("vorher"), "vorher");
            List<ZeitstempelVerweis> stempel = liste(erneuerung, "zeitstempel").stream()
                    .map(eintrag -> objekt(eintrag, "zeitstempel[]"))
                    .map(eintrag -> new ZeitstempelVerweis(text(eintrag, "dienst"), text(eintrag, "tsr_sha256"),
                            texte(eintrag.get("pruefdaten_sha256"), "pruefdaten_sha256")))
                    .toList();
            return Optional.of(new Vorher(text(erneuerung, "sig_sha256"), stempel));
        } catch (IllegalArgumentException | java.time.format.DateTimeParseException e) {
            throw new Abgelehnt("Das Folgemanifest " + datum + " ist ungültig");
        }
    }

    private static String text(Map<String, Object> objekt, String feld) {
        if (!(objekt.get(feld) instanceof String text)) {
            throw new IllegalArgumentException("Feld " + feld + " fehlt oder ist ungültig");
        }
        return text;
    }

    private static Map<String, Object> objekt(Object wert, String feld) {
        if (!(wert instanceof Map<?, ?> map)) {
            throw new IllegalArgumentException("Feld " + feld + " fehlt oder ist ungültig");
        }
        Map<String, Object> objekt = new LinkedHashMap<>();
        map.forEach((schluessel, inhalt) -> {
            if (!(schluessel instanceof String text)) {
                throw new IllegalArgumentException("Feld " + feld + " enthält einen ungültigen Schlüssel");
            }
            objekt.put(text, inhalt);
        });
        return objekt;
    }

    private static List<?> liste(Map<String, Object> objekt, String feld) {
        if (!(objekt.get(feld) instanceof List<?> liste)) {
            throw new IllegalArgumentException("Feld " + feld + " fehlt oder ist ungültig");
        }
        return liste;
    }

    private static List<String> texte(Object wert, String feld) {
        if (!(wert instanceof List<?> liste)) {
            throw new IllegalArgumentException("Feld " + feld + " fehlt oder ist ungültig");
        }
        return liste.stream().map(eintrag -> {
            if (!(eintrag instanceof String text)) {
                throw new IllegalArgumentException("Feld " + feld + " enthält einen ungültigen Eintrag");
            }
            return text;
        }).toList();
    }

    private List<Zeitstempel> stempel(MandantCode mandant, LocalDate datum, byte[] json, byte[] sig,
                                     List<String> dienste) {
        List<Zeitstempel> stempel = new ArrayList<>();
        byte[] imprint = ManifestSignatur.imprint(json, sig);
        for (String dienst : dienste) {
            Optional<ManifestDatei> token = ablage.lesenManifest(mandant, datum, ManifestTeil.tsr(dienst));
            Optional<ManifestDatei> kette = ablage.lesenManifest(mandant, datum, ManifestTeil.kette(dienst));
            Optional<ManifestDatei> pruefdatei = pruefdatei(mandant, datum, dienst);
            if (token.isEmpty() || kette.isEmpty() || pruefdatei.isEmpty()) {
                continue;
            }
            Pruefdaten.Art art = pruefdatei.get().datei().schluessel().endsWith(".ocsp.der")
                    ? Pruefdaten.Art.OCSP : Pruefdaten.Art.CRL;
            Pruefdaten daten = new Pruefdaten(art, pruefdatei.get().inhalt());
            Instant genTime = zeitstempel.pruefenAbgelegt(dienst, token.get().inhalt(), imprint,
                    new String(kette.get().inhalt(), java.nio.charset.StandardCharsets.UTF_8), daten);
            List<Pruefdatei> pruefdaten = List.of(
                    new Pruefdatei("kette", kette.get().datei().sha256(), kette.get().datei().versionId()),
                    new Pruefdatei(art.name().toLowerCase(java.util.Locale.ROOT),
                            pruefdatei.get().datei().sha256(), pruefdatei.get().datei().versionId()));
            stempel.add(new Zeitstempel(dienst, genTime, token.get().datei(), pruefdaten));
        }
        return List.copyOf(stempel);
    }

    private Optional<ManifestDatei> pruefdatei(MandantCode mandant, LocalDate datum, String dienst) {
        return List.of(ManifestTeil.ocsp(dienst), ManifestTeil.crl(dienst)).stream()
                .map(teil -> ablage.lesenManifest(mandant, datum, teil)).flatMap(Optional::stream).findFirst();
    }

    private ManifestDatei teil(MandantCode mandant, LocalDate datum, ManifestTeil teil) {
        return ablage.lesenManifest(mandant, datum, teil)
                .orElseThrow(() -> new Abgelehnt("Manifestteil " + teil.pfad(datum) + " fehlt"));
    }

    private record DateiIdentitaet(UUID dokument, String variante, int nr, String sha256) {
        private static DateiIdentitaet aus(ManifestEintrag eintrag) {
            return new DateiIdentitaet(eintrag.dokument(), eintrag.variante(), eintrag.nr(), eintrag.sha256());
        }
    }

    private record Plan(NeuesManifest manifest, Tag tag) {
    }

    private record Planung(List<Plan> plaene, boolean fruehereUebernahme) {
    }

    private record AbgelegtesManifest(NeuesManifest manifest, List<String> fehlendeDienste) {
    }

    public record Anzahl(long soll, long ist, boolean gleich) {
    }

    public record DateiReferenz(UUID dokument, String variante) {
    }

    public record Tag(LocalDate datum, int fehlendeDateien, int ueberzaehligeDateien, List<DateiReferenz> dokumente,
                      Map<String, Anzahl> tabellen, List<String> fehlendeDienste) {
        public boolean abweichung() {
            return fehlendeDateien > 0 || ueberzaehligeDateien > 0
                    || tabellen.values().stream().anyMatch(a -> !a.gleich());
        }

        public boolean datenverlust() {
            return fehlendeDateien > 0 || tabellen.values().stream().anyMatch(a -> a.ist() < a.soll());
        }

        public String beschreibung() {
            StringBuilder text = new StringBuilder(datum + ": fehlende Dateieinträge " + fehlendeDateien
                    + "; überzählige Dateieinträge " + ueberzaehligeDateien);
            tabellen.forEach((name, anzahl) -> text.append("; ").append(name).append(" Soll ")
                    .append(anzahl.soll()).append(" Ist ").append(anzahl.ist())
                    .append(anzahl.gleich() ? "" : " (abweichend)"));
            if (!fehlendeDienste.isEmpty()) {
                text.append("; fehlende Zeitstempeldienste ").append(String.join(", ", fehlendeDienste));
            }
            return text.toString();
        }
    }

    public record Ergebnis(LocalDate von, LocalDate bis, LocalDate stand, List<Tag> tage,
                           boolean neueWiederherstellung, boolean uebernommen, boolean fruehereUebernahme) {
        // Frühere Teilaufrufe lesen Stand und Tagesangaben aus diesem Protokollformat.
        public String beschreibung() {
            Optional<Tag> ersteAbweichung = tage.stream().filter(Tag::abweichung).findFirst();
            Optional<Tag> ersterVerlust = tage.stream().filter(Tag::datenverlust).findFirst();
            String befund = ersterVerlust.map(tag -> "Datenverlust seit " + tag.datum())
                    .orElseGet(() -> ersteAbweichung.map(tag -> "Datenabweichung seit " + tag.datum())
                            .orElseGet(() -> fruehereUebernahme
                                    ? "Keine Abweichung festgestellt; Teilaufruf mit demselben Stand"
                                    : "Kein Datenverlust festgestellt; den normalen Manifestlauf verwenden"));
            return "Wiederherstellung auf Stand " + stand + "; "
                    + (neueWiederherstellung ? "neue Wiederherstellung; " : "") + befund + "; "
                    + String.join("; ", tage.stream().map(Tag::beschreibung).toList());
        }
    }

    public static final class Abgelehnt extends RuntimeException {
        public Abgelehnt(String meldung) {
            super(meldung);
        }
    }
}
