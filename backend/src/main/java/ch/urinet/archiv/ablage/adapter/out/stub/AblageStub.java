package ch.urinet.archiv.ablage.adapter.out.stub;

import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.ablage.application.Exportziel;
import ch.urinet.archiv.ablage.domain.AbgelegteDatei;
import ch.urinet.archiv.ablage.domain.Ablageort;
import ch.urinet.archiv.ablage.domain.Ansicht;
import ch.urinet.archiv.ablage.domain.ArchiviertesDokument;
import ch.urinet.archiv.ablage.domain.ArchivierungAbgebrochen;
import ch.urinet.archiv.ablage.domain.DateiSchluessel;
import ch.urinet.archiv.ablage.domain.DateiStrom;
import ch.urinet.archiv.ablage.domain.Dateipruefung;
import ch.urinet.archiv.ablage.domain.Exportdatei;
import ch.urinet.archiv.ablage.domain.Kopie;
import ch.urinet.archiv.ablage.domain.ManifestDatei;
import ch.urinet.archiv.ablage.domain.ManifestTeil;
import ch.urinet.archiv.ablage.domain.MandantAblageAbbau;
import ch.urinet.archiv.ablage.domain.Objektversion;
import ch.urinet.archiv.ablage.domain.Pruefsumme;
import ch.urinet.archiv.ablage.domain.SperrAenderung;
import ch.urinet.archiv.ablage.domain.SicherungsSperre;
import ch.urinet.archiv.ablage.domain.SteuerMappeDatei;
import ch.urinet.archiv.ablage.domain.Sperrfrist;
import ch.urinet.archiv.ablage.domain.Sperrvorgabe;
import ch.urinet.archiv.ablage.domain.StapelSchluessel;
import ch.urinet.archiv.ablage.domain.Versionsseite;
import ch.urinet.archiv.ablage.domain.VorsignierteUrl;
import ch.urinet.archiv.ablage.domain.Importdatei;
import ch.urinet.archiv.ablage.domain.Vorschau;
import ch.urinet.archiv.ablage.domain.ZuArchivieren;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.mandant.domain.MandantCode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Typed;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Dev-Stub von {@link AblagePort}: Dateisystem statt Object Storage; aktiv mit {@code archiv.ablage.stub=true} (Profil
 * dev). Bildet Versionen und Sperren nach (gesperrte Versionen lassen sich weder löschen noch verkürzen), ohne Höchstfrist
 * und ohne Stufen; die vorsignierte URL ist eine {@code file:}-Adresse. Nie in prod (Startprüfung der Port-Auswahl).
 */
@ApplicationScoped
@Typed(AblageStub.class)
public class AblageStub implements AblagePort {

    private static final Duration URL_GUELTIGKEIT = Duration.ofMinutes(5);

    private final Map<String, List<Version>> versionen = new HashMap<>();
    private Path wurzel;
    private boolean ohneVersionsIdMarker;

    private record Version(String versionId, Path datei, String sha256, long groesse, Instant sperreBis,
                           Instant lastModified) {

        boolean gesperrt(Instant jetzt) {
            return sperreBis != null && sperreBis.isAfter(jetzt);
        }
    }

    @Override
    public synchronized AbgelegteDatei ablegenEingang(MandantCode mandant, DateiSchluessel schluessel,
                                                      InputStream inhalt, long laenge) {
        try {
            byte[] daten = inhalt.readAllBytes();
            if (laenge >= 0 && daten.length != laenge) {
                throw new IllegalArgumentException("Länge der Datei weicht ab: " + schluessel.pfad(Ablageort.EINGANG));
            }
            Version v = speichern(mandant, schluessel.pfad(Ablageort.EINGANG), daten, null);
            return datei(schluessel.pfad(Ablageort.EINGANG), v);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public synchronized ArchiviertesDokument archivieren(MandantCode mandant, List<ZuArchivieren> dateien,
                                                         Sperrvorgabe vorgabe) {
        Optional<Instant> bis = Sperrfrist.retainUntil(vorgabe, Instant.now(), Optional.empty());
        List<AbgelegteDatei> abgelegt = new ArrayList<>();
        for (ZuArchivieren d : dateien) {
            String quelle = d.schluessel().pfad(Ablageort.EINGANG);
            String ziel = d.schluessel().pfad(Ablageort.ARCHIV);
            Version v = liste(mandant, quelle).stream()
                    .filter(x -> d.eingangVersionId() == null || x.versionId().equals(d.eingangVersionId()))
                    .reduce((a, b) -> b).orElseThrow(() -> new IllegalStateException("Fehlt im Eingang: " + quelle));
            if (!v.sha256().equals(d.sha256())) {
                throw new ArchivierungAbgebrochen(ArchivierungAbgebrochen.Grund.PRUEFSUMME, ziel);
            }
            Version kopie = liste(mandant, ziel).stream().filter(x -> x.sha256().equals(d.sha256())).findFirst()
                    .orElseGet(() -> speichern(mandant, ziel, lesen(v), null));
            if (bis.isPresent() && (kopie.sperreBis() == null || kopie.sperreBis().isBefore(bis.get()))) {
                kopie = ersetzen(mandant, ziel, kopie, bis.get());
            }
            abgelegt.add(datei(ziel, kopie));
        }
        return ArchiviertesDokument.aus(abgelegt);
    }

    @Override
    public synchronized List<SperrAenderung> sperreVerlaengern(MandantCode mandant, List<AbgelegteDatei> dateien,
                                                               Sperrvorgabe vorgabe) {
        Instant jetzt = Instant.now();
        Optional<Instant> soll = Sperrfrist.retainUntil(vorgabe, jetzt, Optional.empty());
        List<SperrAenderung> aenderungen = new ArrayList<>();
        for (AbgelegteDatei datei : dateien) {
            Version v = liste(mandant, datei.schluessel()).stream()
                    .filter(x -> x.versionId().equals(datei.versionId())).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Version fehlt: " + datei.schluessel()));
            Optional<Instant> ist = Optional.ofNullable(v.sperreBis()).filter(b -> b.isAfter(jetzt));
            SperrAenderung.Ergebnis ergebnis;
            if (soll.isEmpty()) {
                ergebnis = ist.isPresent() ? SperrAenderung.Ergebnis.UNVERAENDERT : SperrAenderung.Ergebnis.KEINE_SPERRE;
            } else if (ist.isPresent() && ist.get().isAfter(soll.get())) {
                ergebnis = SperrAenderung.Ergebnis.KONFLIKT;
            } else if (ist.isPresent() && ist.get().equals(soll.get())) {
                ergebnis = SperrAenderung.Ergebnis.UNVERAENDERT;
            } else {
                ergebnis = ist.isPresent() ? SperrAenderung.Ergebnis.VERLAENGERT : SperrAenderung.Ergebnis.GESETZT;
                v = ersetzen(mandant, datei.schluessel(), v, soll.get());
                ist = soll;
            }
            aenderungen.add(new SperrAenderung(datei.schluessel(), v.versionId(), ergebnis, ist));
        }
        return aenderungen;
    }

    @Override
    public synchronized AbgelegteDatei ablegenStapelEingang(MandantCode mandant, UUID stapelId, Path datei) {
        String key = StapelSchluessel.eingang(stapelId);
        try {
            return datei(key, speichern(mandant, key, Files.readAllBytes(datei), null));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public synchronized AbgelegteDatei archivierenStapel(MandantCode mandant, StapelSchluessel schluessel,
                                                         String eingangVersionId, String sha256,
                                                         Sperrvorgabe vorgabe) {
        Optional<Instant> bis = Sperrfrist.retainUntil(vorgabe, Instant.now(), Optional.empty());
        String ziel = schluessel.archiv();
        Version kopie = liste(mandant, ziel).stream().filter(x -> x.sha256().equals(sha256)).findFirst()
                .orElseGet(() -> {
                    Version v = liste(mandant, schluessel.eingang()).stream()
                            .filter(x -> x.versionId().equals(eingangVersionId)).findFirst()
                            .orElseThrow(() -> new ArchivierungAbgebrochen(ArchivierungAbgebrochen.Grund.PRUEFSUMME,
                                    ziel));
                    if (!v.sha256().equals(sha256)) {
                        throw new ArchivierungAbgebrochen(ArchivierungAbgebrochen.Grund.PRUEFSUMME, ziel);
                    }
                    return speichern(mandant, ziel, lesen(v), null);
                });
        if (bis.isPresent() && (kopie.sperreBis() == null || kopie.sperreBis().isBefore(bis.get()))) {
            kopie = ersetzen(mandant, ziel, kopie, bis.get());
        }
        return datei(ziel, kopie);
    }

    @Override
    public synchronized void loeschenStapelEingang(MandantCode mandant, UUID stapelId) {
        List<Version> alt = versionen.remove(mandant.wert() + "/" + StapelSchluessel.eingang(stapelId));
        if (alt != null) {
            alt.forEach(v -> loeschen(v.datei()));
        }
    }

    @Override
    public synchronized void loeschenEingang(MandantCode mandant, int jahr, UUID docId) {
        String ordner = mandant.wert() + "/" + DateiSchluessel.ordner(Ablageort.EINGANG, jahr, docId);
        var eintraege = versionen.entrySet().iterator();
        while (eintraege.hasNext()) {
            var eintrag = eintraege.next();
            if (eintrag.getKey().startsWith(ordner)) {
                eintrag.getValue().forEach(v -> loeschen(v.datei()));
                eintraege.remove();
            }
        }
    }

    @Override
    public synchronized VorsignierteUrl vorsignierteUrl(MandantCode mandant, Ablageort ort, DateiSchluessel schluessel,
                                                        String versionId, Ansicht ansicht) {
        if (versionId == null || versionId.isBlank()) {
            throw new IllegalArgumentException("Vorsignierte URL nur mit Versions-ID");
        }
        Version v = liste(mandant, schluessel.pfad(ort)).stream().filter(x -> x.versionId().equals(versionId))
                .findFirst().orElseThrow(() -> new IllegalArgumentException("Version fehlt: " + schluessel.pfad(ort)));
        return new VorsignierteUrl(v.datei().toUri(), Instant.now().plus(URL_GUELTIGKEIT));
    }

    @Override
    public synchronized DateiStrom oeffnen(MandantCode mandant, Ablageort ort, DateiSchluessel schluessel,
                                           String versionId) {
        if (versionId == null || versionId.isBlank()) {
            throw new IllegalArgumentException("Öffnen nur mit Versions-ID");
        }
        Version v = liste(mandant, schluessel.pfad(ort)).stream().filter(x -> x.versionId().equals(versionId))
                .findFirst().orElseThrow(() -> new FachFehler(Fehlercode.NICHT_GEFUNDEN));
        try {
            return new DateiStrom(Files.newInputStream(v.datei()), Files.size(v.datei()));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public synchronized AbgelegteDatei ablegenManifest(MandantCode mandant, LocalDate datum, ManifestTeil teil,
                                                       byte[] inhalt, Optional<LocalDate> spaetestesAufbewahrenBis) {
        String key = teil.pfad(datum);
        String sha256 = Pruefsumme.von(inhalt);
        List<Version> bisher = liste(mandant, key);
        if (bisher.size() > 1) {
            throw new IllegalStateException("Unter " + key + " liegen weitere Versionen");
        }
        Optional<Version> vorhanden = bisher.stream().findFirst();
        if (vorhanden.isPresent()) {
            if (!vorhanden.get().sha256().equals(sha256)) {
                throw new IllegalStateException("Unter " + key + " liegt schon ein anderes Manifest");
            }
            return datei(key, vorhanden.get());
        }
        Instant bis = Sperrfrist.manifest(spaetestesAufbewahrenBis, Instant.now(), Optional.empty());
        return datei(key, speichern(mandant, key, inhalt, bis));
    }

    @Override
    public synchronized Optional<ManifestDatei> lesenManifest(MandantCode mandant, LocalDate datum, ManifestTeil teil) {
        String key = teil.pfad(datum);
        List<Version> vorhanden = liste(mandant, key);
        if (vorhanden.isEmpty()) {
            return Optional.empty();
        }
        Version v = vorhanden.getFirst();
        if (v.groesse() > MANIFEST_MAX_GROESSE) {
            throw new IllegalStateException("Manifest-Teil zu gross: " + key);
        }
        return Optional.of(new ManifestDatei(lesen(v), datei(key, v), vorhanden.size() - 1));
    }

    @Override
    public synchronized void lesenEingang(MandantCode mandant, DateiSchluessel schluessel, String versionId,
                                          String sha256, Path ziel) {
        String key = schluessel.pfad(Ablageort.EINGANG);
        Version v = liste(mandant, key).stream().filter(x -> x.versionId().equals(versionId)).findFirst()
                .orElseThrow(() -> new IllegalStateException("Version fehlt: " + key));
        if (!v.sha256().equals(sha256)) {
            throw new IllegalStateException("Prüfsumme weicht ab: " + key);
        }
        try {
            Files.copy(v.datei(), ziel);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public synchronized AbgelegteDatei ablegenVorschau(MandantCode mandant, UUID docId, int seite, Path datei) {
        String key = Vorschau.schluessel(docId, seite);
        try {
            return datei(key, speichern(mandant, key, Files.readAllBytes(datei), null));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public synchronized Optional<InputStream> lesenVorschau(MandantCode mandant, UUID docId, int seite) {
        List<Version> liste = liste(mandant, Vorschau.schluessel(docId, seite));
        return liste.isEmpty() ? Optional.empty() : Optional.of(new ByteArrayInputStream(lesen(liste.getLast())));
    }

    @Override
    public synchronized AbgelegteDatei ablegenImport(MandantCode mandant, UUID laufId, Path datei) {
        String key = Importdatei.schluessel(laufId);
        try {
            return datei(key, speichern(mandant, key, Files.readAllBytes(datei), null));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public synchronized int abgeleiteteBereinigen(MandantCode mandant, int jahr, UUID docId,
                                                  Collection<AbgelegteDatei> behalten, Runnable vorDemLoeschen) {
        String pdfa = mandant.wert() + "/" + DateiSchluessel.pdfa(jahr, docId).pfad(Ablageort.EINGANG);
        String vorschau = mandant.wert() + "/" + Vorschau.ordner(docId);
        int anzahl = 0;
        for (var eintrag : versionen.entrySet()) {
            String key = eintrag.getKey();
            if (!key.equals(pdfa) && !key.startsWith(vorschau)) {
                continue;
            }
            String schluessel = key.substring(mandant.wert().length() + 1);
            var iterator = eintrag.getValue().iterator();
            while (iterator.hasNext()) {
                Version v = iterator.next();
                boolean bleibt = behalten.stream().anyMatch(d -> d.schluessel().equals(schluessel)
                        && d.versionId().equals(v.versionId()));
                if (!bleibt) {
                    if (anzahl == 0) {
                        vorDemLoeschen.run();
                    }
                    loeschen(v.datei());
                    iterator.remove();
                    anzahl++;
                }
            }
        }
        return anzahl;
    }

    @Override
    public synchronized Optional<Dateipruefung> pruefen(MandantCode mandant, String schluessel, String versionId) {
        return liste(mandant, schluessel).stream().filter(v -> v.versionId().equals(versionId)).findFirst()
                .filter(v -> Files.exists(v.datei()))
                .map(v -> {
                    byte[] daten = lesen(v);
                    return new Dateipruefung(Pruefsumme.von(daten), daten.length, Optional.ofNullable(v.sperreBis()));
                });
    }

    @Override
    public synchronized Versionsseite versionen(MandantCode mandant, String praefix, Optional<Versionsseite.Marke> ab,
                                                int anzahl) {
        String vorsatz = mandant.wert() + "/";
        List<Objektversion> alle = new ArrayList<>();
        versionen.keySet().stream().filter(k -> k.startsWith(vorsatz + praefix)).sorted().forEach(k ->
                versionen.get(k).forEach(v -> alle.add(new Objektversion(k.substring(vorsatz.length()), v.versionId(),
                        false, v.lastModified(), v.groesse()))));
        alle.sort(java.util.Comparator.comparing(Objektversion::schluessel)
                .thenComparing(Objektversion::lastModified, java.util.Comparator.reverseOrder())
                .thenComparing(Objektversion::versionId));
        // wie S3 mit key-marker und version-id-marker: nach genau dieser Version; ohne Versions-ID kein Fortsetzen
        int start = ab.map(m -> {
            String versionId = m.versionIdZumFortsetzen(praefix);
            for (int i = 0; i < alle.size(); i++) {
                Objektversion o = alle.get(i);
                if (o.schluessel().equals(m.schluessel()) && o.versionId().equals(versionId)) {
                    return i + 1;
                }
            }
            return alle.size();
        }).orElse(0);
        int ende = Math.min(alle.size(), start + anzahl);
        List<Objektversion> seite = alle.subList(start, ende);
        boolean abgeschnitten = ende < alle.size() && !seite.isEmpty();
        return new Versionsseite(seite, Versionsseite.weiter(praefix, abgeschnitten,
                abgeschnitten ? seite.getLast().schluessel() : null,
                abgeschnitten && !ohneVersionsIdMarker ? seite.getLast().versionId() : null));
    }

    @Override
    public synchronized long speicherbedarf(MandantCode mandant) {
        String vorsatz = mandant.wert() + "/";
        return versionen.entrySet().stream()
                .filter(e -> e.getKey().startsWith(vorsatz))
                .flatMap(e -> e.getValue().stream())
                .mapToLong(Version::groesse)
                .reduce(0L, Math::addExact);
    }

    @Override
    public synchronized Optional<SicherungsSperre> sicherungsSperre(MandantCode mandant, Objektversion objekt) {
        if (objekt.loeschmarke() || objekt.schluessel().startsWith("eingang/")) {
            return Optional.empty();
        }
        Version version = liste(mandant, objekt.schluessel()).stream()
                .filter(v -> v.versionId().equals(objekt.versionId())).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Version fehlt: " + objekt.schluessel()));
        return Optional.ofNullable(version.sperreBis()).map(bis ->
                new SicherungsSperre(objekt.schluessel().startsWith("manifest/") ? "COMPLIANCE" : "GOVERNANCE", bis));
    }

    @Override
    public synchronized boolean loeschprobe(MandantCode mandant, String schluessel, String versionId) {
        List<Version> dateien = liste(mandant, schluessel);
        for (var iterator = dateien.iterator(); iterator.hasNext(); ) {
            Version version = iterator.next();
            if (!version.versionId().equals(versionId)) {
                continue;
            }
            if (version.gesperrt(Instant.now())) {
                return false;
            }
            loeschen(version.datei());
            iterator.remove();
            return true;
        }
        throw new IllegalArgumentException("Version fehlt: " + schluessel);
    }

    @Override
    public synchronized MandantAblageAbbau mandantAbbauen(MandantCode mandant, Instant jetzt) {
        return mandantAbbau(mandant, jetzt, true);
    }

    @Override
    public synchronized MandantAblageAbbau mandantAbbauPlanen(MandantCode mandant, Instant jetzt) {
        return mandantAbbau(mandant, jetzt, false);
    }

    private MandantAblageAbbau mandantAbbau(MandantCode mandant, Instant jetzt, boolean loeschen) {
        String vorsatz = mandant.wert() + "/";
        List<MandantAblageAbbau.GesperrtesObjekt> gesperrt = new ArrayList<>();
        int loeschbar = 0;
        int geloescht = 0;
        int gesperrtGesamt = 0;
        for (String schluessel : versionen.keySet().stream().filter(k -> k.startsWith(vorsatz)).toList()) {
            List<Version> dateien = versionen.get(schluessel);
            for (var iterator = dateien.iterator(); iterator.hasNext(); ) {
                Version version = iterator.next();
                if (version.gesperrt(jetzt)) {
                    gesperrtGesamt++;
                    if (gesperrt.size() < MandantAblageAbbau.MAX_AUFGELISTET) {
                        gesperrt.add(new MandantAblageAbbau.GesperrtesObjekt(schluessel.substring(vorsatz.length()),
                                version.versionId(), version.sperreBis()));
                    }
                    continue;
                }
                loeschbar++;
                if (loeschen) {
                    loeschen(version.datei());
                    iterator.remove();
                    geloescht++;
                }
            }
            if (loeschen && dateien.isEmpty()) {
                versionen.remove(schluessel);
            }
        }
        return new MandantAblageAbbau(geloescht, loeschbar, gesperrt, gesperrtGesamt);
    }

    /** Nur für Tests: abgeschnittene Seiten ohne {@code NextVersionIdMarker}, wie ihn ein Object Storage weglassen kann. */
    synchronized void ohneVersionsIdMarker(boolean ohne) {
        this.ohneVersionsIdMarker = ohne;
    }

    @Override
    public synchronized SperrAenderung sperreVerlaengernBis(MandantCode mandant, String schluessel, String versionId,
                                                            Instant bis) {
        Instant jetzt = Instant.now();
        Version v = liste(mandant, schluessel).stream().filter(x -> x.versionId().equals(versionId)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Version fehlt: " + schluessel));
        if (!v.gesperrt(jetzt)) {
            return new SperrAenderung(schluessel, versionId, SperrAenderung.Ergebnis.KEINE_SPERRE, Optional.empty());
        }
        if (!bis.isAfter(v.sperreBis())) {
            return new SperrAenderung(schluessel, versionId, SperrAenderung.Ergebnis.UNVERAENDERT,
                    Optional.of(v.sperreBis()));
        }
        ersetzen(mandant, schluessel, v, bis);
        return new SperrAenderung(schluessel, versionId, SperrAenderung.Ergebnis.VERLAENGERT, Optional.of(bis));
    }

    @Override
    public synchronized Kopie kopieren(MandantCode mandant, String schluessel, String versionId, OutputStream ziel) {
        return kopieSchreiben(mandant, schluessel, versionId, ziel);
    }

    @Override
    public synchronized long dateigroesse(MandantCode mandant, String schluessel, String versionId) {
        return liste(mandant, schluessel).stream().filter(v -> v.versionId().equals(versionId))
                .findFirst().orElseThrow(() -> new IllegalArgumentException("Version fehlt: " + schluessel))
                .groesse();
    }

    @Override
    public synchronized AbgelegteDatei steuerMappeAblegen(MandantCode mandant, UUID id, Path datei) {
        String schluessel = SteuerMappeDatei.schluessel(id);
        try {
            Version version = speichern(mandant, schluessel, Files.readAllBytes(datei), null);
            return datei(schluessel, version);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public synchronized Kopie steuerMappeKopieren(MandantCode mandant, String schluessel, String versionId,
                                                  OutputStream ziel) {
        if (!SteuerMappeDatei.erlaubt(schluessel)) {
            throw new IllegalArgumentException("Nur Versionen unter steuer-mappen/: " + schluessel);
        }
        return kopieSchreiben(mandant, schluessel, versionId, ziel);
    }

    @Override
    public synchronized Kopie sicherungsKopie(MandantCode mandant, String schluessel, String versionId,
                                               OutputStream ziel) {
        if (!(schluessel.startsWith("archiv/") || schluessel.startsWith("manifest/")
                || schluessel.startsWith("eingang/"))) {
            throw new IllegalArgumentException("Nur Versionen unter archiv/, manifest/ oder eingang/: " + schluessel);
        }
        return kopieSchreiben(mandant, schluessel, versionId, ziel);
    }

    @Override
    public synchronized Kopie sicherungsManifestKopie(MandantCode mandant, String schluessel, String sha256,
                                                        OutputStream ziel) {
        Objects.requireNonNull(ziel, "ziel");
        if (schluessel == null || sha256 == null || !schluessel.startsWith("manifest/")
                || !sha256.matches("[0-9a-fA-F]{64}")) {
            throw new IllegalArgumentException("Ungültige Manifest-Referenz");
        }
        // gleiche Reihenfolge und Meldungen wie S3Ablage; der Stub kennt keine Löschmarken, nur Versionen
        List<Version> vorhanden = liste(mandant, schluessel);
        if (vorhanden.isEmpty()) {
            throw new IllegalStateException("Manifest-Teil fehlt: " + schluessel);
        }
        if (vorhanden.size() > 1) {
            throw new IllegalStateException("Unter " + schluessel + " liegen weitere Versionen oder Löschmarken");
        }
        Version version = vorhanden.getFirst();
        byte[] daten = lesen(version);
        String tatsaechlich = Pruefsumme.von(daten);
        if (!tatsaechlich.equalsIgnoreCase(sha256)) {
            throw new IllegalStateException("Prüfsumme des Manifest-Teils weicht ab: " + schluessel);
        }
        try {
            ziel.write(daten);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return new Kopie(tatsaechlich, daten.length);
    }

    private Kopie kopieSchreiben(MandantCode mandant, String schluessel, String versionId, OutputStream ziel) {
        Version v = liste(mandant, schluessel).stream().filter(x -> x.versionId().equals(versionId)).findFirst()
                .filter(x -> Files.exists(x.datei()))
                .orElseThrow(() -> new IllegalArgumentException("Version fehlt: " + schluessel));
        byte[] daten = lesen(v);
        try {
            ziel.write(daten);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return new Kopie(Pruefsumme.von(daten), daten.length);
    }

    /** Im Stub über eine Datei im Stub-Verzeichnis; sie wird beim Abschluss als neue Version übernommen. */
    @Override
    public synchronized Exportziel exportSchreiben(MandantCode mandant, UUID exportId) {
        return exportSchreiben(mandant, Exportdatei.schluessel(exportId));
    }

    @Override
    public synchronized Exportziel wissensExportSchreiben(MandantCode mandant, UUID exportId) {
        return exportSchreiben(mandant, Exportdatei.wissensSchluessel(exportId));
    }

    private Exportziel exportSchreiben(MandantCode mandant, String key) {
        try {
            if (wurzel == null) {
                wurzel = Files.createTempDirectory("archiv-ablage-stub-");
            }
            String versionId = UUID.randomUUID().toString();
            Path datei = wurzel.resolve(versionId);
            OutputStream aus = Files.newOutputStream(datei);
            return new Exportziel() {
                private boolean fertig;

                @Override
                public OutputStream strom() {
                    return aus;
                }

                @Override
                public AbgelegteDatei abschliessen() throws IOException {
                    aus.close();
                    fertig = true;
                    byte[] daten = Files.readAllBytes(datei);
                    Version v = new Version(versionId, datei, Pruefsumme.von(daten), daten.length, null, Instant.now());
                    synchronized (AblageStub.this) {
                        versionen.computeIfAbsent(mandant.wert() + "/" + key, k -> new ArrayList<>()).add(v);
                    }
                    return datei(key, v);
                }

                @Override
                public void close() {
                    if (!fertig) {
                        try {
                            aus.close();
                        } catch (IOException e) {
                            // nur Stub
                        }
                        loeschen(datei);
                    }
                }
            };
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public synchronized VorsignierteUrl exportUrl(MandantCode mandant, String schluessel, String versionId,
                                                  Instant gueltigBis, String dateiname) {
        Version v = liste(mandant, schluessel).stream().filter(x -> x.versionId().equals(versionId)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Version fehlt: " + schluessel));
        return new VorsignierteUrl(v.datei().toUri(), gueltigBis);
    }

    @Override
    public synchronized Kopie exportKopieren(MandantCode mandant, String schluessel, String versionId,
                                             OutputStream ziel) {
        if (!schluessel.startsWith("exporte/")) {
            throw new IllegalArgumentException("Nur Versionen unter exporte/: " + schluessel);
        }
        return kopieSchreiben(mandant, schluessel, versionId, ziel);
    }

    @Override
    public synchronized boolean exportVorhanden(MandantCode mandant, String schluessel, String versionId,
                                                long groesse) {
        List<Version> dateien = liste(mandant, schluessel);
        if (dateien.isEmpty()) {
            return false;
        }
        Version aktuell = dateien.getLast();
        return aktuell.versionId().equals(versionId) && aktuell.groesse() == groesse;
    }

    @Override
    public void exportLebenszyklusSichern(MandantCode mandant) {
        // der Stub löscht beim Ende der JVM ohnehin alles
    }

    private Version speichern(MandantCode mandant, String key, byte[] daten, Instant sperreBis) {
        try {
            if (wurzel == null) {
                wurzel = Files.createTempDirectory("archiv-ablage-stub-");
            }
            String versionId = UUID.randomUUID().toString();
            Path datei = wurzel.resolve(versionId);
            Files.write(datei, daten);
            Version v = new Version(versionId, datei, Pruefsumme.von(daten), daten.length, sperreBis, Instant.now());
            versionen.computeIfAbsent(mandant.wert() + "/" + key, k -> new ArrayList<>()).add(v);
            return v;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Ersetzt die Sperre einer Version; nur verlängern, nie verkürzen. */
    private Version ersetzen(MandantCode mandant, String key, Version alt, Instant bis) {
        if (alt.sperreBis() != null && alt.sperreBis().isAfter(bis)) {
            throw new IllegalStateException("Sperre lässt sich nicht verkürzen: " + key);
        }
        Version neu = new Version(alt.versionId(), alt.datei(), alt.sha256(), alt.groesse(), bis, alt.lastModified());
        List<Version> liste = versionen.get(mandant.wert() + "/" + key);
        liste.set(liste.indexOf(alt), neu);
        return neu;
    }

    private List<Version> liste(MandantCode mandant, String key) {
        return versionen.getOrDefault(mandant.wert() + "/" + key, List.of());
    }

    private static byte[] lesen(Version v) {
        try {
            return Files.readAllBytes(v.datei());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void loeschen(Path datei) {
        try {
            Files.deleteIfExists(datei);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static AbgelegteDatei datei(String key, Version v) {
        return new AbgelegteDatei(key, v.versionId(), v.sha256(), v.groesse(), Optional.ofNullable(v.sperreBis()));
    }
}
