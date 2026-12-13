package ch.urinet.archiv.sicherung.adapter.in.kommando;

import ch.urinet.archiv.mandant.application.MandantRegister;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.application.ManifestSchluessel;
import ch.urinet.archiv.protokoll.domain.ManifestSignatur;
import ch.urinet.archiv.sicherung.application.RestoreIndex;
import ch.urinet.archiv.sicherung.application.RestoreBucketNochGesperrt;
import ch.urinet.archiv.sicherung.application.OriginalSperren;
import ch.urinet.archiv.sicherung.application.Wissenszaehler;
import ch.urinet.archiv.sicherung.domain.SicherungsArt;
import ch.urinet.archiv.verarbeitung.application.PrueflaufHandler;
import ch.urinet.archiv.verarbeitung.application.PrueflaufProbe;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import software.amazon.awssdk.awscore.exception.AwsServiceException;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/** Führt den S3-Teil der Restore-Probe über den vom Gate bereitgestellten, vollständigen Artefaktindex aus. */
@ApplicationScoped
public class RestoreProbeKommando {

    public static final String INDEX_DATEI = "index";
    public static final String AUFRUF = "Aufruf: archiv restore";
    // Marker aus infomaniak-vps/bin/probe-gate.sh; hält den Beginn der Artefaktsammlung fest.
    private static final String SAMMELBEGINN_MARKER = ".beginn";
    private static final byte[] SCHLUESSEL_PROBE = "manifest-schluessel".getBytes(StandardCharsets.US_ASCII);
    private static final Pattern SICHERER_S3_CODE = Pattern.compile("[A-Za-z]{1,64}");

    private final SicherungKommando sicherung;
    private final SperrpruefungKommando sperrpruefung;
    private final PrueflaufProbe prueflauf;
    private final MandantRegister mandanten;
    private final ObjectMapper json;
    private final ManifestSchluessel manifestSchluessel;
    private final Wissenszaehlvergleich wissenszaehlvergleich;
    private final Path verzeichnis;
    private final boolean stufeP;
    private final Optional<String> quellstufe;

    @Inject
    public RestoreProbeKommando(SicherungKommando sicherung, SperrpruefungKommando sperrpruefung,
                                PrueflaufProbe prueflauf, MandantRegister mandanten, ObjectMapper json,
                                ManifestSchluessel manifestSchluessel, Wissenszaehlvergleich wissenszaehlvergleich,
                                @ConfigProperty(name = "archiv.restore.verzeichnis", defaultValue = "/run/restore")
                                Path verzeichnis,
                                @ConfigProperty(name = "archiv.stufe") Optional<String> stufe,
                                @ConfigProperty(name = "archiv.restore.quellstufe") Optional<String> quellstufe) {
        this.sicherung = sicherung;
        this.sperrpruefung = sperrpruefung;
        this.prueflauf = prueflauf;
        this.mandanten = mandanten;
        this.json = json;
        this.manifestSchluessel = manifestSchluessel;
        this.wissenszaehlvergleich = wissenszaehlvergleich;
        this.verzeichnis = verzeichnis;
        this.stufeP = stufe.filter("P"::equals).isPresent();
        this.quellstufe = quellstufe;
    }

    public int ausfuehren(List<String> argumente, PrintStream aus, PrintStream fehler) {
        if (!argumente.isEmpty()) {
            fehler.println(AUFRUF);
            return 2;
        }
        if (!stufeP) {
            fehler.println("Restore ist nur in Stufe P zulässig.");
            return 3;
        }
        if (quellstufe.filter(stufe -> stufe.equals("A") || stufe.equals("B")).isEmpty()) {
            fehler.println("Restore-Probe fehlgeschlagen: Phase «Quellstufe prüfen», Exit-Code 3.");
            return 3;
        }
        boolean stufeA = quellstufe.filter("A"::equals).isPresent();
        String phase = "Artefakte prüfen";
        try {
            Path wurzel = verzeichnis.toAbsolutePath().normalize();
            Path indexPfad = wurzel.resolve(INDEX_DATEI);
            phase = "Restore-Verzeichnis prüfen";
            pruefeDateien(wurzel, indexPfad);
            RestoreIndex.Inhalt index;
            phase = "Restore-Index lesen";
            try (var leser = Files.newBufferedReader(indexPfad, StandardCharsets.UTF_8)) {
                index = RestoreIndex.lesen(leser);
            }
            phase = "Artefaktliste prüfen";
            Set<String> erwarteteDateien = dateinamen(index);
            pruefeDateien(wurzel, indexPfad, erwarteteDateien);
            phase = "Manifest-Schlüssel prüfen";
            pruefeManifestSchluessel(pfad(wurzel, index.allgemein().get(SicherungsArt.SCHLUESSEL)));
            phase = "Aktive Mandanten prüfen";
            if (!index.mandanten().keySet().containsAll(
                    mandanten.aktive().stream().map(mandant -> mandant.code()).toList())) {
                fehler.println("Restore-Probe fehlgeschlagen: Sicherungsindex enthält nicht alle aktiven Mandanten.");
                return 3;
            }

            List<Map.Entry<MandantCode, RestoreIndex.MandantArtefakte>> mandanten =
                    index.mandanten().entrySet().stream()
                            .sorted(Map.Entry.comparingByKey(Comparator.comparing(MandantCode::wert)))
                            .toList();
            phase = "Wissenszähler lesen";
            Map<MandantCode, Wissenszaehler.Anzahl> soll;
            try {
                soll = wissenszaehlvergleich.soll(pfad(wurzel, index.allgemein().get(SicherungsArt.REALM)),
                        index.mandanten().keySet());
            } catch (IOException e) {
                fehler.println("Restore-Probe fehlgeschlagen: Wissenszähler fehlen, sind ungültig oder nicht lesbar.");
                return 3;
            }
            phase = "Probe-Bucket bereinigen";
            sicherung.probeZieleBereinigen(mandanten.stream().map(Map.Entry::getKey).toList());
            phase = "Probe-Bucket prüfen";
            sicherung.probeZieleLeer(mandanten.stream().map(Map.Entry::getKey).toList());

            phase = "Bucket-Kette wiederherstellen";
            Map<MandantCode, OriginalSperren> originalSperren = new HashMap<>();
            for (var eintrag : mandanten) {
                OriginalSperren sperren = new OriginalSperren();
                originalSperren.put(eintrag.getKey(), sperren);
                int exit = wiederherstellen(wurzel, eintrag.getKey(), eintrag.getValue(), sperren, phase, aus, fehler);
                if (exit != 0) {
                    return exit;
                }
            }
            phase = "Sperren prüfen";
            for (var eintrag : mandanten) {
                // In Quellstufe A sind die Versionen ungesperrt; die Löschprobe würde sie wirklich löschen und
                // den folgenden Prüflauf verfälschen. Darum dort ohne Stichprobe (nur zählen, Entscheid 06.12.2026).
                List<String> pruefArgumente = stufeA
                        ? List.of("sperren-pruefen", "--mandant", eintrag.getKey().wert(), "--stichprobe", "0")
                        : List.of("sperren-pruefen", "--mandant", eintrag.getKey().wert());
                int exit = aufrufen((args, stdout, stderr) -> sperrpruefung.ausfuehren(args, stdout, stderr,
                                Optional.of(originalSperren.get(eintrag.getKey()))),
                        pruefArgumente, phase, aus, fehler, !stufeA);
                if (exit != 0 && !(stufeA && exit == 1)) {
                    return exit;
                }
            }
            phase = "Prüflauf ausführen";
            for (var eintrag : mandanten) {
                int exit = prueflauf(eintrag.getKey(), aus, fehler);
                if (exit != 0) {
                    return exit;
                }
                if (!wissenszaehlvergleich.stimmt(eintrag.getKey(), soll.get(eintrag.getKey()))) {
                    fehler.println("Restore-Probe fehlgeschlagen: Wissenszählvergleich abweichend.");
                    return 1;
                }
            }
            if (aus.checkError()) {
                fehler.printf("Restore-Probe fehlgeschlagen: Phase «%s», Ausgabe nicht schreibbar.%n", phase);
                return 3;
            }
            return 0;
        } catch (IOException | RuntimeException e) {
            if (e instanceof ArtefaktlisteAbweichung abweichung) {
                fehler.printf("Restore-Probe fehlgeschlagen: Phase «%s», Artefaktliste abweichend "
                                + "(fehlend %d, überzählig %d).%n",
                        phase, abweichung.fehlend(), abweichung.ueberzaehlig());
            } else {
                fehler.printf("Restore-Probe fehlgeschlagen: Phase «%s», Fehlerklasse «%s».%n",
                        phase, e.getClass().getSimpleName());
                if (e instanceof RestoreBucketNochGesperrt gesperrt) {
                    fehler.printf("Restore-Probe Bereinigung: %d Versionen gesperrt bis %s%n",
                            gesperrt.anzahl(), gesperrt.bis());
                }
                for (Throwable ursache = e; ursache != null; ursache = ursache.getCause()) {
                    if (ursache instanceof AwsServiceException s3Fehler) {
                        String code = s3Fehler.awsErrorDetails() == null ? null
                                : s3Fehler.awsErrorDetails().errorCode();
                        String sichererCode = code == null ? "ohne"
                                : SICHERER_S3_CODE.matcher(code).matches() ? code : "unbekannt";
                        fehler.printf("Restore-Probe S3: HTTP %d, Code «%s»%n",
                                s3Fehler.statusCode(), sichererCode);
                        break;
                    }
                }
                if (e instanceof RuntimeException) {
                    for (StackTraceElement ort : e.getStackTrace()) {
                        if (ort.getClassName().startsWith("ch.urinet.")) {
                            String klasse = ort.getClassName();
                            fehler.printf("Restore-Probe Ort: %s.%s:%d%n",
                                    klasse.substring(klasse.lastIndexOf('.') + 1), ort.getMethodName(),
                                    ort.getLineNumber());
                            break;
                        }
                    }
                }
            }
            return 3;
        }
    }

    private int prueflauf(MandantCode mandant, PrintStream aus, PrintStream fehler) {
        try {
            if (mandanten.aktive().stream().noneMatch(m -> m.code().equals(mandant))) {
                fehler.println("Unbekannter oder inaktiver Mandant.");
                return 3;
            }
            PrueflaufHandler.ErgebnisProbe ergebnis = prueflauf.ausfuehren(mandant);
            aus.println(json.writeValueAsString(Map.of("laufId", ergebnis.laufId(), "zaehler", ergebnis.zaehler())));
            if (aus.checkError()) {
                fehler.println("Prüflaufstatus nicht schreibbar.");
                return 3;
            }
            if (ergebnis.prueffehler()) {
                fehler.println("Restore-Probe fehlgeschlagen: Phase «Prüflauf ausführen», Prüffehler.");
                return 3;
            }
            int abweichungen = ergebnis.zaehler().abweichungen();
            if (abweichungen != 0) {
                fehler.printf("Restore-Probe fehlgeschlagen: Phase «Prüflauf ausführen», Abweichungen %d.%n",
                        abweichungen);
                return 1;
            }
            return 0;
        } catch (JsonProcessingException | RuntimeException e) {
            fehler.println("Prüflauf fehlgeschlagen.");
            return 3;
        }
    }

    private int wiederherstellen(Path wurzel, MandantCode mandant, RestoreIndex.MandantArtefakte artefakte,
                                 OriginalSperren originalSperren, String phase, PrintStream aus, PrintStream fehler) {
        List<String> argumente = new ArrayList<>(List.of("wiederherstellen", "--mandant", mandant.wert(),
                "--inventar", pfad(wurzel, artefakte.inventar()).toString()));
        for (String hash : artefakte.bucket()) {
            argumente.add("--strom");
            argumente.add(pfad(wurzel, hash).toString());
        }
        argumente.add("--kappen");
        return aufrufen((args, stdout, stderr) -> sicherung.ausfuehren(args, stdout, stderr,
                Optional.of(originalSperren)), argumente, phase, aus, fehler);
    }

    private static int aufrufen(Kommando kommando, List<String> argumente, String phase,
                                PrintStream aus, PrintStream fehler) {
        return aufrufen(kommando, argumente, phase, aus, fehler, true);
    }

    private static int aufrufen(Kommando kommando, List<String> argumente, String phase,
                                PrintStream aus, PrintStream fehler, boolean exitEinsMelden) {
        ByteArrayOutputStream ausgabe = new ByteArrayOutputStream();
        ByteArrayOutputStream fehlermeldung = new ByteArrayOutputStream();
        int exit = kommando.ausfuehren(argumente, new PrintStream(ausgabe, true, StandardCharsets.UTF_8),
                new PrintStream(fehlermeldung, true, StandardCharsets.UTF_8));
        if (ausgabe.size() > 0) {
            aus.print(ausgabe.toString(StandardCharsets.UTF_8));
        }
        if (fehlermeldung.size() > 0) {
            fehler.print(fehlermeldung.toString(StandardCharsets.UTF_8));
        } else if (exit != 0 && (exit != 1 || exitEinsMelden)) {
            fehler.printf("Restore-Probe fehlgeschlagen: Phase «%s», Exit-Code %d.%n", phase, exit);
        }
        if (aus.checkError()) {
            fehler.printf("Restore-Probe fehlgeschlagen: Phase «%s», Ausgabe nicht schreibbar.%n", phase);
            return 3;
        }
        if (fehler.checkError()) {
            return 3;
        }
        return exit;
    }

    private void pruefeManifestSchluessel(Path schluesselDatei) throws IOException {
        String pem = Files.readString(schluesselDatei, StandardCharsets.US_ASCII);
        String anfang = "-----BEGIN PRIVATE KEY-----";
        String ende = "-----END PRIVATE KEY-----";
        int start = pem.indexOf(anfang);
        int stop = pem.indexOf(ende);
        if (start < 0 || stop < start) {
            throw new IllegalArgumentException("Ungültiger Manifest-Schlüssel.");
        }
        byte[] kodiert = Base64.getMimeDecoder().decode(pem.substring(start + anfang.length(), stop));
        try {
            var privat = KeyFactory.getInstance("Ed25519").generatePrivate(new PKCS8EncodedKeySpec(kodiert));
            if (!ManifestSignatur.pruefen(manifestSchluessel.oeffentlich(), SCHLUESSEL_PROBE,
                    ManifestSignatur.signieren(privat, SCHLUESSEL_PROBE))) {
                throw new IllegalArgumentException("Manifest-Schlüssel passt nicht zum öffentlichen Schlüssel.");
            }
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalArgumentException("Ungültiger Manifest-Schlüssel.", e);
        }
    }

    private static Set<String> dateinamen(RestoreIndex.Inhalt index) {
        Set<String> dateinamen = new HashSet<>(index.allgemein().values());
        for (RestoreIndex.MandantArtefakte mandant : index.mandanten().values()) {
            dateinamen.add(mandant.inventar());
            dateinamen.addAll(mandant.bucket());
        }
        return dateinamen;
    }

    private static void pruefeDateien(Path wurzel, Path indexPfad) throws IOException {
        if (Files.isSymbolicLink(wurzel) || !Files.isDirectory(wurzel, LinkOption.NOFOLLOW_LINKS)
                || Files.isSymbolicLink(indexPfad) || !Files.isRegularFile(indexPfad, LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalArgumentException("Restore-Artefakte fehlen.");
        }
    }

    private static void pruefeDateien(Path wurzel, Path indexPfad, Set<String> dateinamen) throws IOException {
        Set<String> erwartet = new HashSet<>(dateinamen);
        erwartet.add(INDEX_DATEI);
        try (var eintraege = Files.list(wurzel)) {
            Set<String> vorhanden = new HashSet<>();
            for (Path eintrag : eintraege.toList()) {
                String name = eintrag.getFileName().toString();
                if (Files.isSymbolicLink(eintrag) || !Files.isRegularFile(eintrag, LinkOption.NOFOLLOW_LINKS)) {
                    throw new IllegalArgumentException("Restore-Artefakte sind ungültig.");
                }
                if (!SAMMELBEGINN_MARKER.equals(name)) {
                    vorhanden.add(name);
                }
            }
            if (!vorhanden.equals(erwartet) || !erwartet.contains(indexPfad.getFileName().toString())) {
                int fehlend = (int) erwartet.stream().filter(name -> !vorhanden.contains(name)).count();
                int ueberzaehlig = (int) vorhanden.stream().filter(name -> !erwartet.contains(name)).count();
                throw new ArtefaktlisteAbweichung(fehlend, ueberzaehlig);
            }
        }
        for (String name : dateinamen) {
            if (!Files.isRegularFile(pfad(wurzel, name), LinkOption.NOFOLLOW_LINKS)) {
                throw new IllegalArgumentException("Restore-Artefakt fehlt.");
            }
        }
    }

    private static Path pfad(Path wurzel, String name) {
        Path pfad = wurzel.resolve(name).normalize();
        if (!pfad.getParent().equals(wurzel) || !name.matches("[0-9a-f]{64}")) {
            throw new IllegalArgumentException("Ungültiger Restore-Artefaktname.");
        }
        return pfad;
    }

    private static final class ArtefaktlisteAbweichung extends IllegalArgumentException {
        private final int fehlend;
        private final int ueberzaehlig;

        private ArtefaktlisteAbweichung(int fehlend, int ueberzaehlig) {
            this.fehlend = fehlend;
            this.ueberzaehlig = ueberzaehlig;
        }

        private int fehlend() {
            return fehlend;
        }

        private int ueberzaehlig() {
            return ueberzaehlig;
        }
    }

    @FunctionalInterface
    private interface Kommando {
        int ausfuehren(List<String> argumente, PrintStream aus, PrintStream fehler);
    }
}
