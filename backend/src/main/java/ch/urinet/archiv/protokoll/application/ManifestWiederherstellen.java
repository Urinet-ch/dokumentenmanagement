package ch.urinet.archiv.protokoll.application;

import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.ablage.domain.AbgelegteDatei;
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
import ch.urinet.archiv.protokoll.domain.ManifestInhalt;
import ch.urinet.archiv.protokoll.domain.ManifestSignatur;
import ch.urinet.archiv.protokoll.domain.Pruefdaten;
import ch.urinet.archiv.protokoll.domain.Pruefbericht;
import jakarta.enterprise.context.ApplicationScoped;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Übernimmt nach ausdrücklichem Auftrag nur fehlende DB-Einträge aus einer vollständig geprüften Manifestkette.
 * Objektspeicherdateien werden weder verändert noch neu geschrieben.
 */
@ApplicationScoped
public class ManifestWiederherstellen {

    private static final int MAX_TAGE = 7;

    private final ManifestDaten daten;
    private final ManifestSpeichern speichern;
    private final ManifestPruefen pruefen;
    private final AblagePort ablage;
    private final ZeitstempelPort zeitstempel;
    private final JsonLeser leser;
    private final ManifestSchluessel schluessel;
    private final MandantRegister register;
    private final MandantKontext kontext;

    public ManifestWiederherstellen(ManifestDaten daten, ManifestSpeichern speichern, ManifestPruefen pruefen,
                                   AblagePort ablage, ZeitstempelPort zeitstempel, JsonLeser leser,
                                   ManifestSchluessel schluessel, MandantRegister register, MandantKontext kontext) {
        this.daten = daten;
        this.speichern = speichern;
        this.pruefen = pruefen;
        this.ablage = ablage;
        this.zeitstempel = zeitstempel;
        this.leser = leser;
        this.schluessel = schluessel;
        this.register = register;
        this.kontext = kontext;
    }

    public Ergebnis ausfuehren(MandantCode mandant, LocalDate von, LocalDate bis, boolean uebernehmen) {
        if (bis.isBefore(von) || bis.toEpochDay() - von.toEpochDay() >= MAX_TAGE) {
            throw new Abgelehnt("Der Bereich muss ein bis sieben Tage umfassen");
        }
        return kontext.mit(mandant, () -> ausfuehrenImKontext(mandant, von, bis, uebernehmen));
    }

    private Ergebnis ausfuehrenImKontext(MandantCode mandant, LocalDate von, LocalDate bis, boolean uebernehmen) {
        ManifestDaten.Sperre sperre = daten.sperren()
                .orElseThrow(() -> new Abgelehnt("Ein anderer Manifestlauf ist aktiv"));
        try (sperre) {
            List<NeuesManifest> manifeste = planen(mandant, von, bis);
            if (uebernehmen) {
                speichern.wiederherstellen(mandant, manifeste, von.minusDays(1), bis);
            }
            return new Ergebnis(von, bis, manifeste.size(), uebernehmen);
        }
    }

    private List<NeuesManifest> planen(MandantCode mandant, LocalDate von, LocalDate bis) {
        Optional<ManifestStand> letzter = speichern.letztes();
        LocalDate erwartet = letzter.map(stand -> stand.datum().plusDays(1))
                .orElseGet(() -> ManifestErzeugen.naechstes(Optional.empty(), () -> register.erstellt(mandant)));
        if (!erwartet.equals(von)) {
            throw new Abgelehnt("Der Bereich muss beim nächsten fehlenden Datenbank-Manifest beginnen (" + erwartet + ")");
        }
        if (bis.isAfter(ManifestErzeugen.zielTag(ch.urinet.archiv.verarbeitung.domain.Nutzlast.leer(), Instant.now()))) {
            throw new Abgelehnt("Der Bereich enthält noch nicht fällige Manifeste");
        }
        letzter.ifPresent(stand -> vorgaengerPruefen(mandant, stand));
        Pruefbericht bericht = pruefen.pruefen(mandant, von, bis, false);
        if (!bericht.ok() || bericht.anzahlGeprueft() != bis.toEpochDay() - von.toEpochDay() + 1) {
            throw new Abgelehnt("Die Manifeste oder ihre Signaturen und Verkettung bestehen die Prüfung nicht");
        }
        List<NeuesManifest> manifeste = new ArrayList<>();
        for (LocalDate datum = von; !datum.isAfter(bis); datum = datum.plusDays(1)) {
            if (speichern.stand(datum).isPresent()) {
                throw new Abgelehnt("Ein Manifest im Bereich ist bereits in der Datenbank festgehalten");
            }
            manifeste.add(manifest(mandant, datum));
        }
        return List.copyOf(manifeste);
    }

    private void vorgaengerPruefen(MandantCode mandant, ManifestStand stand) {
        ManifestDatei abgelegt = teil(mandant, stand.datum(), ManifestTeil.JSON);
        if (!abgelegt.datei().sha256().equals(stand.sha256())) {
            throw new Abgelehnt("Das gespeicherte Vorgänger-Manifest stimmt nicht mit der Ablage überein");
        }
    }

    private NeuesManifest manifest(MandantCode mandant, LocalDate datum) {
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
        List<Zeitstempel> stempel = stempel(mandant, datum, json.inhalt(), sig.inhalt());
        if (stempel.isEmpty()) {
            throw new Abgelehnt("Das Manifest " + datum + " hat keinen übernehmbaren Zeitstempel");
        }
        return new NeuesManifest(inhalt, json.datei(), sig.datei(), stempel, Map.<String, List<Blatt>>of());
    }

    private List<Zeitstempel> stempel(MandantCode mandant, LocalDate datum, byte[] json, byte[] sig) {
        List<Zeitstempel> stempel = new ArrayList<>();
        byte[] imprint = ManifestSignatur.imprint(json, sig);
        for (String dienst : zeitstempel.dienste()) {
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

    public record Ergebnis(LocalDate von, LocalDate bis, int manifeste, boolean uebernommen) {
    }

    public static final class Abgelehnt extends RuntimeException {
        public Abgelehnt(String meldung) {
            super(meldung);
        }
    }
}
