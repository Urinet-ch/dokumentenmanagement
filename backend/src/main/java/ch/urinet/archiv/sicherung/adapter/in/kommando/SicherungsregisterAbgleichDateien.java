package ch.urinet.archiv.sicherung.adapter.in.kommando;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.application.ManifestSchluessel;
import ch.urinet.archiv.protokoll.application.ZeitstempelPort;
import ch.urinet.archiv.protokoll.domain.ManifestInhalt;
import ch.urinet.archiv.protokoll.domain.ManifestSignatur;
import ch.urinet.archiv.protokoll.domain.Pruefdaten;
import ch.urinet.archiv.protokoll.domain.Sha256;
import ch.urinet.archiv.sicherung.application.RestoreIndex;
import ch.urinet.archiv.sicherung.application.SicherungsregisterAbgleich;
import ch.urinet.archiv.sicherung.application.SicherungsregisterAbgleich.Chiffrat;
import ch.urinet.archiv.sicherung.application.SicherungsregisterAbgleich.Manifestnachweis;
import ch.urinet.archiv.sicherung.application.SicherungsregisterAbgleich.Registereintrag;
import ch.urinet.archiv.sicherung.application.SicherungsregisterAbgleich.Stopp;
import ch.urinet.archiv.sicherung.application.SicherungsregisterAbgleich.Status;
import ch.urinet.archiv.sicherung.domain.SicherungsArt;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.channels.Channels;
import java.nio.channels.SeekableByteChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/** Liest ausschliesslich lokale Prüfdateien; dieser Adapter öffnet weder Datenbank noch Objektspeicher. */
@ApplicationScoped
public class SicherungsregisterAbgleichDateien {

    static final String INDEX = "index";
    static final String REGISTER = "register.tsv";
    static final String LAEUFE = "laeufe";
    static final String MANIFESTE = "manifeste";
    static final String SUMMEN = "SHA256SUMS";
    static final String LAUF_MANIFEST = "LAUF-MANIFEST";
    static final String FERTIG = "FERTIG";
    static final String REGISTER_KOPF = "art\tmandant\tsha256\terstellt";
    private static final String MANIFEST_JSON = "json";
    private static final String MANIFEST_SIG = "sig";
    private static final int MAX_INDEX = 16 * 1024 * 1024;
    private static final int MAX_REGISTER = 64 * 1024 * 1024;
    private static final int MAX_SUMMEN = 16 * 1024 * 1024;
    private static final int MAX_SEITENTEIL = 8 * 1024 * 1024;
    private static final int MAX_ZEILEN = 200_000;
    // Zehn Jahre mit 366 Tagen und acht Teilen pro Tag (zwei Zeitstempeldienste).
    static final int MAX_MANIFESTTEILE_PRO_MANDANT = 10 * 366 * 8;
    static final long MAX_MANIFEST_BYTES = 128L * 1024 * 1024;
    private static final Pattern LAUF_ID = Pattern.compile("lauf-[A-Za-z0-9][A-Za-z0-9._-]{0,80}");
    private static final Pattern SUMMEN_ZEILE = Pattern.compile("([0-9a-f]{64})  ([A-Za-z0-9][A-Za-z0-9._-]*\\.age)");
    private static final Pattern MANIFEST_DATEI = Pattern.compile("([0-9]{4}-[0-9]{2}-[0-9]{2})\\.(.+)");

    private final ManifestSchluessel schluessel;
    private final ObjectMapper json;
    private final ZeitstempelPort zeitstempel;
    private final int maxManifestteileProMandant;
    private final long maxManifestBytes;

    @Inject
    public SicherungsregisterAbgleichDateien(ManifestSchluessel schluessel, ObjectMapper json,
                                             ZeitstempelPort zeitstempel) {
        this(schluessel, json, zeitstempel, MAX_MANIFESTTEILE_PRO_MANDANT, MAX_MANIFEST_BYTES);
    }

    SicherungsregisterAbgleichDateien(ManifestSchluessel schluessel, ObjectMapper json,
                                      ZeitstempelPort zeitstempel, int maxManifestteileProMandant,
                                      long maxManifestBytes) {
        this.schluessel = schluessel;
        this.json = json;
        this.zeitstempel = zeitstempel;
        this.maxManifestteileProMandant = maxManifestteileProMandant;
        this.maxManifestBytes = maxManifestBytes;
    }

    public record Eingaben(String index, List<Chiffrat> chiffrate, List<Registereintrag> register,
                           List<Manifestnachweis> manifeste, int laeufe, int chiffrateAnzahl,
                           int registerAnzahl, int manifesteAnzahl) {
    }

    public static final class Fehler extends RuntimeException {
        private final Status status;
        private final Optional<Stopp> stopp;

        public Fehler(Status status) {
            this(status, Optional.empty());
        }

        public Fehler(Status status, Stopp stopp) {
            this(status, Optional.of(stopp));
        }

        private Fehler(Status status, Optional<Stopp> stopp) {
            this.status = status;
            this.stopp = stopp;
        }

        public Status status() {
            return status;
        }

        public Optional<Stopp> stopp() {
            return stopp;
        }
    }

    public Eingaben lesen(Path verzeichnis, String ausgewaehlterLauf, String prueflauf) throws IOException {
        if (!LAUF_ID.matcher(ausgewaehlterLauf).matches() || !LAUF_ID.matcher(prueflauf).matches()
                || ausgewaehlterLauf.equals(prueflauf)) {
            throw new Fehler(Status.NACHWEIS_UNGUELTIG);
        }
        Path wurzel = verzeichnis.toAbsolutePath().normalize();
        pruefeVerzeichnis(wurzel);
        erlaubeEintraege(wurzel, Set.of(INDEX, REGISTER, LAEUFE, MANIFESTE));
        Path indexPfad = wurzel.resolve(INDEX);
        Path registerPfad = wurzel.resolve(REGISTER);
        Path laeufePfad = wurzel.resolve(LAEUFE);
        Path manifestePfad = wurzel.resolve(MANIFESTE);
        pruefeDatei(indexPfad, MAX_INDEX);
        pruefeDatei(registerPfad, MAX_REGISTER);
        pruefeVerzeichnis(laeufePfad);
        pruefeVerzeichnis(manifestePfad);

        String index = new String(lies(indexPfad, MAX_INDEX), StandardCharsets.UTF_8);
        RestoreIndex.Inhalt ausgewaehlterIndex = restoreIndex(index);
        List<Registereintrag> register = registerLesen(registerPfad);
        List<Manifestnachweis> manifeste = manifesteLesen(manifestePfad);
        Lauf lauf = laufLesen(laeufePfad.resolve(ausgewaehlterLauf), ausgewaehlterLauf);
        Lauf quelle = laufLesen(laeufePfad.resolve(prueflauf), prueflauf);
        if (!lauf.inhalt().equals(ausgewaehlterIndex)) {
            throw new Fehler(Status.UNPASSEND);
        }
        pruefeUnabhaengigeQuelle(ausgewaehlterIndex, lauf, quelle, register, manifeste);

        List<Chiffrat> chiffrate = lauf.chiffrate();
        return new Eingaben(index, chiffrate, register, manifeste, 2, chiffrate.size(),
                register.size(), manifeste.size());
    }

    private void pruefeUnabhaengigeQuelle(RestoreIndex.Inhalt ausgewahlterIndex, Lauf ausgewaehlt, Lauf quelle,
                                           List<Registereintrag> register, List<Manifestnachweis> manifeste) {
        String hash = quelle.inhalt().allgemein().get(SicherungsArt.DB);
        if (hash == null) {
            throw new Fehler(Status.NACHWEIS_UNGUELTIG);
        }
        String ausgewaehlterDump = ausgewahlterIndex.allgemein().get(SicherungsArt.DB);
        Registereintrag vorher = dbEintrag(register, ausgewaehlterDump);
        Registereintrag spaeter = dbEintrag(register, hash);
        if (vorher.erstellt() == null || spaeter.erstellt() == null
                || !spaeter.erstellt().isAfter(vorher.erstellt())) {
            throw new Fehler(Status.UNPASSEND);
        }
        Set<MandantCode> mandanten = ausgewahlterIndex.mandanten().keySet();
        List<Manifestnachweis> belege = manifeste.stream().filter(m -> m.sicherung().contains(hash)).toList();
        if (belege.stream().anyMatch(m -> (m.von() != null && spaeter.erstellt().isBefore(m.von()))
                || !spaeter.erstellt().isBefore(m.bis()))) {
            throw new Fehler(Status.UNPASSEND);
        }
        for (MandantCode mandant : mandanten) {
            long bestaetigt = belege.stream().filter(m -> m.mandant().equals(mandant)).count();
            if (bestaetigt == 0) {
                throw new Fehler(Status.MANIFEST_UNGUELTIG);
            }
            if (bestaetigt > 1) {
                throw new Fehler(Status.MEHRDEUTIG);
            }
        }
    }

    private static Registereintrag dbEintrag(List<Registereintrag> register, String hash) {
        List<Registereintrag> eintraege = register.stream()
                .filter(e -> e.art() == SicherungsArt.DB && e.mandant().isEmpty() && e.sha256().equals(hash))
                .toList();
        if (eintraege.isEmpty()) {
            throw new Fehler(Status.FEHLEND);
        }
        if (eintraege.size() > 1) {
            throw new Fehler(Status.MEHRDEUTIG);
        }
        return eintraege.getFirst();
    }

    private List<Registereintrag> registerLesen(Path datei) throws IOException {
        List<Registereintrag> eintraege = new ArrayList<>();
        try (BufferedReader leser = new BufferedReader(new StringReader(
                new String(lies(datei, MAX_REGISTER), StandardCharsets.UTF_8)))) {
            if (!REGISTER_KOPF.equals(leser.readLine())) {
                throw new Fehler(Status.NACHWEIS_UNGUELTIG);
            }
            String zeile;
            while ((zeile = leser.readLine()) != null) {
                if (eintraege.size() >= MAX_ZEILEN) {
                    throw new Fehler(Status.NACHWEIS_UNGUELTIG);
                }
                String[] feld = zeile.split("\t", -1);
                if (feld.length != 4 || !Sha256.HEX.matcher(feld[2]).matches()) {
                    throw new Fehler(Status.NACHWEIS_UNGUELTIG);
                }
                try {
                    SicherungsArt art = SicherungsArt.aus(feld[0]).orElseThrow(IllegalArgumentException::new);
                    Optional<MandantCode> mandant = feld[1].equals("-")
                            ? Optional.empty() : Optional.of(new MandantCode(feld[1]));
                    Instant erstellt = feld[3].isEmpty() ? null : Instant.parse(feld[3]);
                    if (art.mandantPflicht() != mandant.isPresent()) {
                        throw new IllegalArgumentException();
                    }
                    eintraege.add(new Registereintrag(art, mandant, feld[2], erstellt));
                } catch (IllegalArgumentException e) {
                    throw new Fehler(Status.NACHWEIS_UNGUELTIG);
                }
            }
        }
        if (eintraege.isEmpty()) {
            throw new Fehler(Status.FEHLEND);
        }
        return List.copyOf(eintraege);
    }

    private Lauf laufLesen(Path verzeichnis, String id) throws IOException {
        pruefeVerzeichnis(verzeichnis);
        Set<String> erlaubte = new HashSet<>(Set.of(FERTIG, SUMMEN, LAUF_MANIFEST));
        Map<String, String> summen = summenLesen(verzeichnis.resolve(SUMMEN));
        byte[] fertig = lies(verzeichnis.resolve(FERTIG), 4096);
        if (fertig.length == 0) {
            throw new Fehler(Status.NACHWEIS_UNGUELTIG);
        }
        String manifest = new String(lies(verzeichnis.resolve(LAUF_MANIFEST), MAX_INDEX), StandardCharsets.UTF_8);
        String[] zeilen = manifest.split("\n", -1);
        String[] kopf = zeilen.length > 1 ? zeilen[0].split("\t", -1) : new String[0];
        if (kopf.length != 2 || !kopf[0].equals("urinet-probe-lauf-v1") || !kopf[1].equals(id)
                || !zeilen[zeilen.length - 1].isEmpty()) {
            throw new Fehler(Status.NACHWEIS_UNGUELTIG);
        }
        StringBuilder index = new StringBuilder();
        Set<String> manifestHashes = new HashSet<>();
        for (int i = 1; i < zeilen.length - 1; i++) {
            String[] feld = zeilen[i].split("\t", -1);
            if (feld.length != 4 || !Sha256.HEX.matcher(feld[3]).matches() || !manifestHashes.add(feld[3])) {
                throw new Fehler(Status.NACHWEIS_UNGUELTIG);
            }
            index.append(zeilen[i]).append('\n');
        }
        Set<String> summenHashes = new HashSet<>(summen.values());
        if (!summenHashes.containsAll(manifestHashes)) {
            throw new Fehler(Status.FEHLEND);
        }
        if (!manifestHashes.containsAll(summenHashes)) {
            throw new Fehler(Status.UEBERZAEHLIG);
        }
        RestoreIndex.Inhalt inhalt = restoreIndex(index.toString());

        List<Chiffrat> chiffrate = new ArrayList<>();
        Set<String> gefundeneDateien = new HashSet<>();
        try (DirectoryStream<Path> dateien = Files.newDirectoryStream(verzeichnis)) {
            for (Path pfad : dateien) {
                String name = pfad.getFileName().toString();
                if (Set.of(FERTIG, SUMMEN, LAUF_MANIFEST).contains(name)) {
                    continue;
                }
                pruefeDatei(pfad, Long.MAX_VALUE);
                if (!name.endsWith(".age") || !gefundeneDateien.add(name)) {
                    throw new Fehler(Status.NACHWEIS_UNGUELTIG);
                }
                erlaubte.add(name);
                String erwartet = summen.get(name);
                if (erwartet == null) {
                    throw new Fehler(Status.UEBERZAEHLIG);
                }
                if (!manifestHashes.contains(erwartet)) {
                    throw new Fehler(Status.UEBERZAEHLIG);
                }
                String gelesen = sha256(pfad);
                if (!erwartet.equals(gelesen)) {
                    throw new Fehler(Status.VERAENDERT);
                }
                chiffrate.add(new Chiffrat(erwartet, gelesen));
            }
        }
        if (!gefundeneDateien.equals(summen.keySet())) {
            throw new Fehler(Status.FEHLEND);
        }
        erlaubeEintraege(verzeichnis, erlaubte);
        return new Lauf(inhalt, List.copyOf(chiffrate));
    }

    private Map<String, String> summenLesen(Path datei) throws IOException {
        pruefeDatei(datei, MAX_SUMMEN);
        Map<String, String> summen = new LinkedHashMap<>();
        Set<String> hashes = new HashSet<>();
        try (BufferedReader leser = new BufferedReader(new StringReader(
                new String(lies(datei, MAX_SUMMEN), StandardCharsets.UTF_8)))) {
            String zeile;
            while ((zeile = leser.readLine()) != null) {
                if (summen.size() >= MAX_ZEILEN) {
                    throw new Fehler(Status.NACHWEIS_UNGUELTIG);
                }
                var match = SUMMEN_ZEILE.matcher(zeile);
                if (!match.matches() || summen.putIfAbsent(match.group(2), match.group(1)) != null
                        || !hashes.add(match.group(1))) {
                    throw new Fehler(Status.NACHWEIS_UNGUELTIG);
                }
            }
        }
        if (summen.isEmpty()) {
            throw new Fehler(Status.FEHLEND);
        }
        return Map.copyOf(summen);
    }

    private List<Manifestnachweis> manifesteLesen(Path wurzel) throws IOException {
        List<Manifestnachweis> ergebnis = new ArrayList<>();
        Map<MandantCode, List<GelesenesManifest>> nachMandant = new HashMap<>();
        long verbleibendeBytes = maxManifestBytes;
        List<String> dienste = zeitstempel.dienste();
        if (dienste.isEmpty()) {
            throw new Fehler(Status.MANIFEST_UNGUELTIG);
        }
        try (DirectoryStream<Path> ordner = Files.newDirectoryStream(wurzel)) {
            for (Path mandantPfad : ordner) {
                pruefeVerzeichnis(mandantPfad);
                MandantCode mandant;
                try {
                    mandant = new MandantCode(mandantPfad.getFileName().toString());
                } catch (IllegalArgumentException e) {
                    throw new Fehler(Status.MANIFEST_UNGUELTIG);
                }
                List<GelesenesManifest> liste = new ArrayList<>();
                try (DirectoryStream<Path> teile = Files.newDirectoryStream(mandantPfad)) {
                    for (Path teil : teile) {
                        var match = MANIFEST_DATEI.matcher(teil.getFileName().toString());
                        if (!match.matches()) {
                            throw new Fehler(Status.MANIFEST_UNGUELTIG);
                        }
                        LocalDate datum;
                        try {
                            datum = LocalDate.parse(match.group(1));
                        } catch (DateTimeParseException e) {
                            throw new Fehler(Status.MANIFEST_UNGUELTIG);
                        }
                        String endung = match.group(2);
                        if (!endung.matches("json|sig|[a-z0-9][a-z0-9-]{0,31}\\.(tsr|kette\\.pem|ocsp\\.der|crl\\.der)")) {
                            throw new Fehler(Status.MANIFEST_UNGUELTIG);
                        }
                        if (liste.size() >= maxManifestteileProMandant) {
                            throw new Fehler(Status.MANIFEST_UNGUELTIG);
                        }
                        byte[] bytes = lies(teil, Math.min(MAX_SEITENTEIL, verbleibendeBytes),
                                Status.MANIFEST_UNGUELTIG);
                        verbleibendeBytes -= bytes.length;
                        liste.add(new GelesenesManifest(datum, endung, bytes));
                    }
                }
                List<GelesenesManifest> jsonDateien = liste.stream()
                        .filter(m -> m.teil().equals(MANIFEST_JSON)).toList();
                for (GelesenesManifest jsonDatei : jsonDateien) {
                    byte[] signature = suche(liste, jsonDatei.datum(), MANIFEST_SIG)
                            .orElseThrow(() -> new Fehler(Status.MANIFEST_UNGUELTIG));
                    Map<String, Object> baum;
                    ManifestInhalt inhalt;
                    try {
                        baum = json.readValue(jsonDatei.bytes(), new TypeReference<>() { });
                        inhalt = ManifestInhalt.aus(baum);
                    } catch (IOException | RuntimeException e) {
                        throw new Fehler(Status.MANIFEST_UNGUELTIG);
                    }
                    if (!java.util.Arrays.equals(inhalt.kanonisch(), jsonDatei.bytes())
                            || !inhalt.mandant().equals(mandant.wert()) || !inhalt.datum().equals(jsonDatei.datum())
                            || !ManifestSignatur.pruefen(schluessel.oeffentlich(), jsonDatei.bytes(), signature)) {
                        throw new Fehler(Status.MANIFEST_UNGUELTIG);
                    }
                    Map<String, byte[]> nachweise = new HashMap<>();
                    for (String dienst : dienste) {
                        String tsrTeil = dienst + ".tsr";
                        String ketteTeil = dienst + ".kette.pem";
                        byte[] tsr = suche(liste, jsonDatei.datum(), tsrTeil)
                                .orElseThrow(() -> new Fehler(Status.MANIFEST_UNGUELTIG));
                        byte[] kette = suche(liste, jsonDatei.datum(), ketteTeil)
                                .orElseThrow(() -> new Fehler(Status.MANIFEST_UNGUELTIG));
                        Optional<byte[]> ocsp = suche(liste, jsonDatei.datum(), dienst + ".ocsp.der");
                        Optional<byte[]> crl = suche(liste, jsonDatei.datum(), dienst + ".crl.der");
                        if (ocsp.isPresent() == crl.isPresent()) {
                            throw new Fehler(Status.MANIFEST_UNGUELTIG);
                        }
                        byte[] widerruf = ocsp.orElseGet(crl::orElseThrow);
                        Pruefdaten.Art art = ocsp.isPresent() ? Pruefdaten.Art.OCSP : Pruefdaten.Art.CRL;
                        try {
                            Instant zeit = zeitstempel.pruefenAbgelegt(dienst, tsr,
                                    ManifestSignatur.imprint(jsonDatei.bytes(), signature),
                                    new String(kette, StandardCharsets.US_ASCII), new Pruefdaten(art, widerruf));
                            if (zeit.isBefore(inhalt.bis())) {
                                throw new Fehler(Status.MANIFEST_UNGUELTIG);
                            }
                        } catch (RuntimeException e) {
                            throw new Fehler(Status.MANIFEST_UNGUELTIG);
                        }
                        nachweise.put(dienst + ".tsr", tsr);
                        nachweise.put(dienst + ".kette.pem", kette);
                        nachweise.put(dienst + (ocsp.isPresent() ? ".ocsp.der" : ".crl.der"), widerruf);
                    }
                    Set<String> erwartet = new HashSet<>(Set.of(jsonDatei.datum() + "." + MANIFEST_JSON,
                            jsonDatei.datum() + "." + MANIFEST_SIG));
                    nachweise.keySet().forEach(n -> erwartet.add(jsonDatei.datum() + "." + n));
                    Set<String> vorhanden = liste.stream().filter(t -> t.datum().equals(jsonDatei.datum()))
                            .map(t -> t.datum() + "." + t.teil())
                            .collect(java.util.stream.Collectors.toSet());
                    if (!erwartet.equals(vorhanden)) {
                        throw new Fehler(Status.MANIFEST_UNGUELTIG);
                    }
                    liste.add(new GelesenesManifest(jsonDatei.datum(), MANIFEST_JSON, jsonDatei.bytes(),
                            signature, inhalt, nachweise));
                }
                if (jsonDateien.isEmpty()) {
                    throw new Fehler(Status.MANIFEST_UNGUELTIG);
                }
                nachMandant.put(mandant, liste.stream().filter(m -> m.inhalt() != null)
                        .sorted(Comparator.comparing(GelesenesManifest::datum)).toList());
            }
        }
        for (var eintrag : nachMandant.entrySet()) {
            List<GelesenesManifest> liste = eintrag.getValue();
            GelesenesManifest vorher = null;
            for (GelesenesManifest aktuell : liste) {
                ManifestInhalt inhalt = aktuell.inhalt();
                if (vorher == null) {
                    if (inhalt.von() != null || inhalt.vorherSha256() != null) {
                        throw new Fehler(Status.MANIFEST_UNGUELTIG);
                    }
                } else {
                    if (!aktuell.datum().equals(vorher.datum().plusDays(1))
                            || !java.util.Objects.equals(inhalt.von(), vorher.inhalt().bis())
                            || !Sha256.hexVon(vorher.bytes()).equals(inhalt.vorherSha256())
                            || inhalt.vorher() == null
                            || !Sha256.hexVon(vorher.signature()).equals(inhalt.vorher().sigSha256())
                            || !zeitstempelVerweiseStimmen(vorher, inhalt)) {
                        throw new Fehler(Status.MANIFEST_UNGUELTIG);
                    }
                }
                ergebnis.add(new Manifestnachweis(eintrag.getKey(), inhalt.von(), inhalt.bis(), inhalt.sicherung()));
                vorher = aktuell;
            }
        }
        if (ergebnis.isEmpty()) {
            throw new Fehler(Status.FEHLEND);
        }
        return List.copyOf(ergebnis);
    }

    private boolean zeitstempelVerweiseStimmen(GelesenesManifest vorher, ManifestInhalt folge) {
        Map<String, String> erhalten = new HashMap<>();
        vorher.nachweise().forEach((endung, daten) -> erhalten.put(endung, Sha256.hexVon(daten)));
        Map<String, String> referenziert = new HashMap<>();
        folge.vorher().zeitstempel().forEach(z -> {
            referenziert.put(z.dienst() + ".tsr", z.tsrSha256());
            if (z.pruefdatenSha256().size() == 2) {
                referenziert.put(z.dienst() + ".kette.pem", z.pruefdatenSha256().getFirst());
                String widerrufendung = erhalten.containsKey(z.dienst() + ".ocsp.der")
                        ? z.dienst() + ".ocsp.der" : z.dienst() + ".crl.der";
                referenziert.put(widerrufendung, z.pruefdatenSha256().getLast());
            }
        });
        return erhalten.equals(referenziert);
    }

    private static Optional<byte[]> suche(List<GelesenesManifest> manifeste, LocalDate datum, String teil) {
        return manifeste.stream().filter(m -> m.datum().equals(datum) && m.teil().equals(teil))
                .map(GelesenesManifest::bytes).findFirst();
    }

    private static String sha256(Path datei) throws IOException {
        MessageDigest digest = Sha256.neu();
        try (InputStream stream = Files.newInputStream(datei, LinkOption.NOFOLLOW_LINKS)) {
            byte[] puffer = new byte[64 * 1024];
            int gelesen;
            while ((gelesen = stream.read(puffer)) != -1) {
                digest.update(puffer, 0, gelesen);
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static RestoreIndex.Inhalt restoreIndex(String index) {
        try {
            return RestoreIndex.lesen(new StringReader(index));
        } catch (IOException | IllegalArgumentException e) {
            throw new Fehler(Status.INDEX_UNGUELTIG);
        }
    }

    private static byte[] lies(Path datei, long maximum) throws IOException {
        return lies(datei, maximum, Status.NACHWEIS_UNGUELTIG);
    }

    private static byte[] lies(Path datei, long maximum, Status groessenfehler) throws IOException {
        pruefeDatei(datei, maximum, groessenfehler);
        try (SeekableByteChannel kanal = Files.newByteChannel(datei,
                Set.<OpenOption>of(StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS))) {
            if (kanal.size() > maximum) {
                throw new Fehler(groessenfehler);
            }
            try (InputStream stream = Channels.newInputStream(kanal)) {
                byte[] inhalt = stream.readNBytes(Math.toIntExact(maximum) + 1);
                if (inhalt.length > maximum) {
                    throw new Fehler(groessenfehler);
                }
                return inhalt;
            }
        }
    }

    private static void pruefeVerzeichnis(Path verzeichnis) throws IOException {
        if (Files.isSymbolicLink(verzeichnis)
                || !Files.isDirectory(verzeichnis, LinkOption.NOFOLLOW_LINKS)) {
            throw new Fehler(Status.NACHWEIS_UNGUELTIG);
        }
    }

    private static void pruefeDatei(Path datei, long maximum) throws IOException {
        pruefeDatei(datei, maximum, Status.NACHWEIS_UNGUELTIG);
    }

    private static void pruefeDatei(Path datei, long maximum, Status groessenfehler) throws IOException {
        if (Files.isSymbolicLink(datei) || !Files.isRegularFile(datei, LinkOption.NOFOLLOW_LINKS)) {
            throw new Fehler(Status.NACHWEIS_UNGUELTIG);
        }
        if (Files.size(datei) > maximum) {
            throw new Fehler(groessenfehler);
        }
    }

    private static void erlaubeEintraege(Path verzeichnis, Set<String> erlaubte) throws IOException {
        Set<String> vorhanden = new HashSet<>();
        try (DirectoryStream<Path> eintraege = Files.newDirectoryStream(verzeichnis)) {
            for (Path eintrag : eintraege) {
                if (!erlaubte.contains(eintrag.getFileName().toString())) {
                    throw new Fehler(Status.NACHWEIS_UNGUELTIG);
                }
                vorhanden.add(eintrag.getFileName().toString());
            }
        }
        if (!vorhanden.equals(erlaubte)) {
            throw new Fehler(Status.FEHLEND);
        }
    }

    private record Lauf(RestoreIndex.Inhalt inhalt, List<Chiffrat> chiffrate) {
    }

    private static final class GelesenesManifest {
        private final LocalDate datum;
        private final String teil;
        private final byte[] bytes;
        private final byte[] signature;
        private final ManifestInhalt manifest;
        private final Map<String, byte[]> nachweise;

        private GelesenesManifest(LocalDate datum, String teil, byte[] bytes) {
            this(datum, teil, bytes, null, null, Map.of());
        }

        private GelesenesManifest(LocalDate datum, String teil, byte[] bytes, byte[] signature,
                                  ManifestInhalt manifest, Map<String, byte[]> nachweise) {
            this.datum = datum;
            this.teil = teil;
            this.bytes = bytes;
            this.signature = signature;
            this.manifest = manifest;
            this.nachweise = Map.copyOf(nachweise);
        }

        private LocalDate datum() {
            return datum;
        }

        private String teil() {
            return teil;
        }

        private byte[] bytes() {
            return bytes;
        }

        private byte[] signature() {
            return signature;
        }

        private ManifestInhalt inhalt() {
            return manifest;
        }

        private Map<String, byte[]> nachweise() {
            return nachweise;
        }
    }
}
