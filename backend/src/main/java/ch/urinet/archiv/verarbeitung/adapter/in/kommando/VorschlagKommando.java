package ch.urinet.archiv.verarbeitung.adapter.in.kommando;

import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantRegister;
import ch.urinet.archiv.mandant.domain.Mandant;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.LokaleVorschlagAuswertung;
import io.quarkus.runtime.LaunchMode;
import io.smallrye.config.SmallRyeConfig;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.ConfigProvider;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.io.IOException;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * {@code archiv vorschlag auswerten <mandant> <ordner>}: wertet die Originale eines Ordners lokal aus und legt neben
 * jedes Original eine Vorschlagsdatei (Spec 09, Req 17.8–17.11). Das Kommando gibt es nur im Profil {@code lokal},
 * läuft unabhängig von der KI-Freigabe des Mandanten, setzt sie nie und bricht ab, wenn die Modelladresse nicht auf
 * {@code localhost} oder {@code 127.0.0.1} zeigt.
 * <p>
 * Die Ausgabe nennt nur laufende Nummern und Status, nie Dateinamen oder Werte. Exit-Code 0 = alle Originale
 * ausgewertet oder übersprungen, 1 = fachlicher Fehler oder Originale ohne Ergebnis, 2 = falscher Aufruf, 3 = technischer
 * Fehler.
 */
@ApplicationScoped
public class VorschlagKommando {

    public static final String AUFRUF = "Aufruf: archiv vorschlag auswerten <code> <ordner> --modell <modellname>";
    static final Set<String> LOKALE_HOSTS = Set.of("localhost", "127.0.0.1");

    private final LokaleVorschlagAuswertung auswertung;
    private final MandantRegister register;
    private final MandantKontext kontext;
    private final String basisUrl;

    public VorschlagKommando(LokaleVorschlagAuswertung auswertung, MandantRegister register, MandantKontext kontext,
                             @ConfigProperty(name = "archiv.ki.basis-url") String basisUrl) {
        this.auswertung = auswertung;
        this.register = register;
        this.kontext = kontext;
        this.basisUrl = basisUrl;
    }

    public record Aufruf(MandantCode mandant, Path ordner, String modell) {
    }

    /** Prüft die Argumente nach {@code vorschlag}; leer bei falschem Aufruf. */
    public static Optional<Aufruf> lesen(List<String> argumente) {
        if (argumente.size() != 5 || !argumente.getFirst().equals("auswerten") || argumente.get(2).isBlank()
                || !argumente.get(3).equals("--modell") || !modellErlaubt(argumente.get(4))) {
            return Optional.empty();
        }
        try {
            return Optional.of(new Aufruf(new MandantCode(argumente.get(1)), Path.of(argumente.get(2)),
                    argumente.get(4).strip()));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    static boolean modellErlaubt(String modell) {
        String name = modell.strip();
        return !name.isEmpty() && name.codePointCount(0, name.length()) <= 100
                && name.codePoints().noneMatch(cp -> Character.isISOControl(cp)
                || cp >= Character.MIN_SURROGATE && cp <= Character.MAX_SURROGATE);
    }

    /** Nur das Profil {@code lokal}, nie zusammen mit {@code prod}. */
    static boolean profilErlaubt(List<String> profile) {
        return profile.contains("lokal") && !profile.contains("prod") && LaunchMode.current() != LaunchMode.NORMAL;
    }

    /** Nur {@code http://localhost…} oder {@code http://127.0.0.1…}. */
    static boolean adresseLokal(String url) {
        try {
            URI uri = URI.create(url == null ? "" : url.strip());
            String schema = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            return schema.equals("http") && uri.getUserInfo() == null && uri.getHost() != null
                    && LOKALE_HOSTS.contains(uri.getHost().toLowerCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    public int ausfuehren(List<String> argumente, PrintStream aus, PrintStream fehler) {
        Optional<Aufruf> aufruf = lesen(argumente);
        if (aufruf.isEmpty()) {
            fehler.println(AUFRUF);
            return 2;
        }
        List<String> profile = ConfigProvider.getConfig().unwrap(SmallRyeConfig.class).getProfiles();
        return ausfuehren(aufruf.get(), profile, aus, fehler);
    }

    int ausfuehren(Aufruf aufruf, List<String> profile, PrintStream aus, PrintStream fehler) {
        if (!profilErlaubt(profile)) {
            fehler.println("Dieses Kommando gibt es nur im Profil «lokal».");
            return 1;
        }
        if (!adresseLokal(basisUrl)) {
            fehler.println("Die Modelladresse zeigt nicht auf «localhost» oder «127.0.0.1»; es wurde nichts ausgewertet.");
            return 1;
        }
        MandantCode mandant = aufruf.mandant();
        try {
            if (register.aktive().stream().map(Mandant::code).noneMatch(mandant::equals)) {
                fehler.println("Mandant «" + mandant.wert() + "» ist nicht angelegt oder nicht aktiv.");
                return 1;
            }
            if (!Files.isDirectory(aufruf.ordner())) {
                fehler.println("Der Ordner existiert nicht oder ist kein Ordner.");
                return 1;
            }
            LokaleVorschlagAuswertung.Ergebnis ergebnis = kontext.mit(mandant, () -> {
                try {
                    return auswertung.auswerten(mandant, aufruf.ordner(), aufruf.modell(),
                            (nummer, status) -> aus.printf("Nr. %d: %s%n", nummer, status.text()));
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("unterbrochen");
                }
            });
            aus.printf("Fertig: %d geschrieben, %d übersprungen, %d ohne Ergebnis, %d Fehler, "
                            + "%d nicht unterstützt%n", ergebnis.geschrieben(), ergebnis.uebersprungen(),
                    ergebnis.ohneErgebnis(), ergebnis.fehler(), ergebnis.nichtUnterstuetzt());
            return ergebnis.vollstaendig() ? 0 : 1;
        } catch (RuntimeException e) {
            fehler.println("Technischer Fehler: " + e.getClass().getSimpleName());
            return 3;
        }
    }
}
