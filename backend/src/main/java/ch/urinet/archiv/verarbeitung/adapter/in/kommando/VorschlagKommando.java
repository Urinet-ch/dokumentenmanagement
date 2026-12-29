package ch.urinet.archiv.verarbeitung.adapter.in.kommando;

import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantRegister;
import ch.urinet.archiv.mandant.domain.Mandant;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.LokaleVorschlagAuswertung;
import io.quarkus.runtime.LaunchMode;
import jakarta.inject.Inject;
import jakarta.enterprise.context.ApplicationScoped;
import io.smallrye.config.SmallRyeConfig;
import org.eclipse.microprofile.config.ConfigProvider;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.io.IOException;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * {@code archiv vorschlag auswerten <mandant> <ordner>}: wertet die Originale eines Ordners lokal aus und legt neben
 * jedes Original eine Vorschlagsdatei (Spec 09, Req 17.8–17.11). Echte Belege verarbeitet es ausschliesslich im
 * gepackten Profil {@code werkzeug}; Dev- und Teststarts verlangen die ausdrückliche Kennzeichnung
 * {@code archiv.vorschlag.datenbestand=synthetisch}. Es läuft unabhängig von der KI-Freigabe des Mandanten und setzt
 * sie nie.
 * <p>
 * Die Ausgabe nennt nur laufende Nummern und Status, nie Dateinamen oder Werte. Exit-Code 0 = alle Originale
 * ausgewertet oder übersprungen, 1 = fachlicher Fehler oder Originale ohne Ergebnis, 2 = falscher Aufruf, 3 = technischer
 * Fehler.
 */
@ApplicationScoped
public class VorschlagKommando {

    public static final String AUFRUF = "Aufruf: archiv vorschlag auswerten <code> <ordner> --modell <modellname>";
    static final String MODELLNAME_FEHLER = "Der Modellname muss 1 bis 100 ASCII-Zeichen enthalten "
            + "(Buchstaben, Ziffern, Punkt, Unterstrich, Bindestrich oder Schrägstrich).";
    static final String SYNTHETISCH = "synthetisch";
    private static final Pattern MODELLNAME = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._/-]{0,99}");

    private final LokaleVorschlagAuswertung auswertung;
    private final MandantRegister register;
    private final MandantKontext kontext;
    private final String basisUrl;
    private final ModellPortPruefung modellPortPruefung;
    private final String datenbestand;

    @Inject
    public VorschlagKommando(LokaleVorschlagAuswertung auswertung, MandantRegister register, MandantKontext kontext,
                             @ConfigProperty(name = "archiv.ki.basis-url") String basisUrl,
                             ModellPortPruefung modellPortPruefung,
                             @ConfigProperty(name = "archiv.vorschlag.datenbestand", defaultValue = "unbekannt")
                             String datenbestand) {
        this.auswertung = auswertung;
        this.register = register;
        this.kontext = kontext;
        this.basisUrl = basisUrl;
        this.modellPortPruefung = modellPortPruefung;
        this.datenbestand = datenbestand;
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
        return modell != null && MODELLNAME.matcher(modell).matches();
    }

    /** Nur das Profil {@code lokal} im Dev-Modus oder {@code werkzeug} im gepackten JAR. */
    static boolean profilErlaubt(List<String> profile) {
        return profilErlaubt(profile, LaunchMode.current());
    }

    static boolean profilErlaubt(List<String> profile, LaunchMode modus) {
        return KlassifizierungKommando.profilErlaubt(profile, modus);
    }

    static boolean startErlaubt(List<String> profile, LaunchMode modus, String datenbestand) {
        return profilErlaubt(profile, modus) && (modus == LaunchMode.NORMAL || SYNTHETISCH.equals(datenbestand));
    }

    /** Nur {@code http://127.0.0.1:<port>…}. */
    static boolean adresseLokal(String url) {
        return KlassifizierungKommando.modellAdresseLokal(url);
    }

    public int ausfuehren(List<String> argumente, PrintStream aus, PrintStream fehler) {
        if (argumente.size() == 5 && "auswerten".equals(argumente.getFirst())
                && "--modell".equals(argumente.get(3)) && !modellErlaubt(argumente.get(4))) {
            fehler.println(MODELLNAME_FEHLER);
            return 2;
        }
        Optional<Aufruf> aufruf = lesen(argumente);
        if (aufruf.isEmpty()) {
            fehler.println(AUFRUF);
            return 2;
        }
        List<String> profile = ConfigProvider.getConfig().unwrap(SmallRyeConfig.class).getProfiles();
        return ausfuehren(aufruf.get(), profile, LaunchMode.current(),
                KlassifizierungKommando.laufendeJvmArgumente(), aus, fehler);
    }

    int ausfuehren(Aufruf aufruf, List<String> profile, PrintStream aus, PrintStream fehler) {
        return ausfuehren(aufruf, profile, LaunchMode.current(),
                KlassifizierungKommando.laufendeJvmArgumente(), aus, fehler);
    }

    int ausfuehren(Aufruf aufruf, List<String> profile, LaunchMode modus, List<String> jvmArgumente,
                   PrintStream aus, PrintStream fehler) {
        if (KlassifizierungKommando.fremdeJVMSteuerungAktiv(jvmArgumente)) {
            fehler.println("Die lokale Auswertung ist mit externen JVM-Steueroptionen gesperrt.");
            return 1;
        }
        if (!startErlaubt(profile, modus, datenbestand)) {
            fehler.println(modus == LaunchMode.NORMAL
                    ? "Dieses Kommando braucht das gepackte JAR im Profil «werkzeug»."
                    : "Dev- und Teststarts sind nur für ausdrücklich als synthetisch gekennzeichnete Bestände erlaubt.");
            return 1;
        }
        if (!adresseLokal(basisUrl)) {
            fehler.println("Die Modelladresse muss «127.0.0.1» mit einem festgelegten Port verwenden; "
                    + "es wurde nichts ausgewertet.");
            return 1;
        }
        if (!modellPortPruefung.gehoertDemBenutzer(basisUrl)) {
            fehler.println("Modellport gehört nicht zum eigenen Benutzerkonto; es wurde nichts ausgewertet.");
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
                            (nummer, status) -> aus.printf("Nr. %d: %s%n", nummer, status.text()), () -> {
                                if (modellPortPruefung.gehoertDemBenutzer(basisUrl)) {
                                    return true;
                                }
                                fehler.println("Modellport gehört nicht zum eigenen Benutzerkonto; "
                                        + "die Auswertung wird beendet.");
                                return false;
                            });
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
