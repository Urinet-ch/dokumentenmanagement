package ch.urinet.archiv.sicherung.adapter.in.kommando;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherung.application.Wissenszaehler;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@ApplicationScoped
public class Wissenszaehlvergleich {

    private static final int MAX_BYTES = 65536;
    private static final Duration FRIST = Duration.ofSeconds(30);

    @FunctionalInterface
    interface ProzessStarter {
        Process starten(List<String> argumente) throws IOException;
    }

    private final Wissenszaehler wissenszaehler;
    private final ProzessStarter prozessStarter;

    @Inject
    public Wissenszaehlvergleich(Wissenszaehler wissenszaehler) {
        this(wissenszaehler, argumente -> new ProcessBuilder(argumente)
                .redirectError(ProcessBuilder.Redirect.DISCARD).start());
    }

    Wissenszaehlvergleich(Wissenszaehler wissenszaehler, ProzessStarter prozessStarter) {
        this.wissenszaehler = wissenszaehler;
        this.prozessStarter = prozessStarter;
    }

    Map<MandantCode, Wissenszaehler.Anzahl> soll(Path realm, Set<MandantCode> mandanten) throws IOException {
        return lesen(tarInhalt(realm), mandanten);
    }

    String ausTar(Path realm, Set<MandantCode> mandanten) throws IOException {
        return schreiben(soll(realm, mandanten));
    }

    Map<MandantCode, Wissenszaehler.Anzahl> sollAusDatei(Path datei, Set<MandantCode> mandanten)
            throws IOException {
        if (Files.isSymbolicLink(datei) || !Files.isRegularFile(datei, LinkOption.NOFOLLOW_LINKS)
                || Files.size(datei) > MAX_BYTES) {
            throw new IOException("Wissenszähler fehlen oder sind ungültig");
        }
        return lesen(Files.readString(datei, StandardCharsets.UTF_8), mandanten);
    }

    private static String schreiben(Map<MandantCode, Wissenszaehler.Anzahl> zaehler) {
        boolean mitDokumenten = zaehler.values().stream().allMatch(anzahl -> anzahl.dokumente().isPresent());
        StringBuilder inhalt = new StringBuilder(mitDokumenten
                ? "urinet-wissenszaehler-v2\n" : "urinet-wissenszaehler-v1\n");
        zaehler.entrySet().stream().sorted(Map.Entry.comparingByKey(
                java.util.Comparator.comparing(MandantCode::wert))).forEach(eintrag -> {
                    inhalt.append(eintrag.getKey().wert()).append('\t').append(eintrag.getValue().seiten())
                            .append('\t').append(eintrag.getValue().versionen());
                    if (mitDokumenten) {
                        inhalt.append('\t').append(eintrag.getValue().dokumente().orElseThrow());
                    }
                    inhalt.append('\n');
                });
        return inhalt.toString();
    }

    private String tarInhalt(Path realm) throws IOException {
        Process prozess = prozessStarter.starten(List.of("tar", "-xOf", realm.toString(), "wissenszaehler.tsv"));
        try (InputStream ausgabe = prozess.getInputStream();
             OutputStream eingabe = prozess.getOutputStream();
             InputStream fehler = prozess.getErrorStream()) {
            CompletableFuture<Ausgabe> geleseneAusgabe = new CompletableFuture<>();
            Thread leser = Thread.ofVirtual().start(() -> {
                try {
                    geleseneAusgabe.complete(ausgabeLesen(ausgabe));
                } catch (IOException e) {
                    geleseneAusgabe.completeExceptionally(e);
                }
            });
            try {
                eingabe.close();
                if (!prozess.waitFor(FRIST.toMillis(), TimeUnit.MILLISECONDS)) {
                    throw new IOException("Wissenszähler nicht lesbar: Zeitgrenze überschritten");
                }
                Ausgabe inhalt = geleseneAusgabe.get(1, TimeUnit.SECONDS);
                if (inhalt.zuGross() || prozess.exitValue() != 0) {
                    throw new IOException("Wissenszähler fehlen oder sind ungültig");
                }
                return new String(inhalt.daten(), StandardCharsets.UTF_8);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("Wissenszähler nicht lesbar", e);
            } catch (ExecutionException | TimeoutException e) {
                Throwable ursache = e instanceof ExecutionException ? e.getCause() : e;
                if (ursache instanceof IOException io) {
                    throw io;
                }
                throw new IOException("Wissenszähler nicht lesbar", ursache);
            } finally {
                if (prozess.isAlive()) {
                    beenden(prozess);
                }
                if (leser.isAlive()) {
                    leser.interrupt();
                }
            }
        }
    }

    private static Ausgabe ausgabeLesen(InputStream ausgabe) throws IOException {
        ByteArrayOutputStream inhalt = new ByteArrayOutputStream();
        byte[] puffer = new byte[8192];
        boolean zuGross = false;
        int gelesen;
        while ((gelesen = ausgabe.read(puffer)) != -1) {
            int verbleibend = MAX_BYTES + 1 - inhalt.size();
            if (verbleibend > 0) {
                inhalt.write(puffer, 0, Math.min(gelesen, verbleibend));
            }
            if (gelesen > verbleibend) {
                zuGross = true;
            }
        }
        return new Ausgabe(inhalt.toByteArray(), zuGross || inhalt.size() > MAX_BYTES);
    }

    private static void beenden(Process prozess) throws IOException {
        prozess.destroyForcibly();
        long ende = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        boolean unterbrochen = false;
        try {
            while (prozess.isAlive()) {
                long rest = ende - System.nanoTime();
                if (rest <= 0) {
                    throw new IOException("Tar-Prozess konnte nicht beendet werden");
                }
                try {
                    prozess.waitFor(rest, TimeUnit.NANOSECONDS);
                } catch (InterruptedException e) {
                    unterbrochen = true;
                }
            }
        } finally {
            if (unterbrochen) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private record Ausgabe(byte[] daten, boolean zuGross) {
    }

    static Map<MandantCode, Wissenszaehler.Anzahl> lesen(String inhalt, Set<MandantCode> mandanten) throws IOException {
        String[] zeilen = inhalt.split("\n", -1);
        boolean alteVersion = zeilen.length > 0 && zeilen[0].equals("urinet-wissenszaehler-v1");
        boolean neueVersion = zeilen.length > 0 && zeilen[0].equals("urinet-wissenszaehler-v2");
        if (zeilen.length < 3 || (!alteVersion && !neueVersion)
                || !zeilen[zeilen.length - 1].isEmpty()) {
            throw new IOException("Wissenszähler fehlen oder sind ungültig");
        }
        Map<MandantCode, Wissenszaehler.Anzahl> result = new HashMap<>();
        try {
            for (int i = 1; i < zeilen.length - 1; i++) {
                String[] felder = zeilen[i].split("\t", -1);
                if (felder.length != (neueVersion ? 4 : 3)
                        || !felder[1].matches("0|[1-9][0-9]*")
                        || !felder[2].matches("0|[1-9][0-9]*")
                        || neueVersion && !felder[3].matches("0|[1-9][0-9]*")) {
                    throw new IllegalArgumentException();
                }
                MandantCode code = new MandantCode(felder[0]);
                Wissenszaehler.Anzahl zaehler =
                        new Wissenszaehler.Anzahl(Long.parseLong(felder[1]), Long.parseLong(felder[2]),
                                neueVersion ? OptionalLong.of(Long.parseLong(felder[3])) : OptionalLong.empty());
                if (result.putIfAbsent(code, zaehler) != null) {
                    throw new IllegalArgumentException();
                }
            }
        } catch (IllegalArgumentException e) {
            throw new IOException("Wissenszähler fehlen oder sind ungültig", e);
        }
        if (!result.keySet().equals(mandanten)) {
            throw new IOException("Wissenszähler sind unvollständig");
        }
        return Map.copyOf(result);
    }

    boolean stimmt(MandantCode mandant, Wissenszaehler.Anzahl soll) {
        Wissenszaehler.Anzahl ist = wissenszaehler.zaehlen(mandant);
        return soll.seiten() == ist.seiten() && soll.versionen() == ist.versionen()
                && (soll.dokumente().isEmpty() || soll.dokumente().equals(ist.dokumente()));
    }
}
