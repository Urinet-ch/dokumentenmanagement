package ch.urinet.archiv.konfiguration.application;

import ch.urinet.archiv.gemeinsam.domain.RegexZeitgrenze;
import ch.urinet.archiv.konfiguration.domain.Konfiguration;
import ch.urinet.archiv.konfiguration.domain.Konfiguration.DateinamenRegel;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

@ApplicationScoped
public class DateinamenErkennung {

    private static final Logger LOG = Logger.getLogger(DateinamenErkennung.class);
    private static final int CACHE_GRENZE = 1000;
    private final KonfigurationLesen konfiguration;
    private final Duration zeitgrenze;
    private final Map<DateinamenRegel, Optional<KompiliertesMuster>> musterCache = new LinkedHashMap<>();

    public DateinamenErkennung(KonfigurationLesen konfiguration,
                               @ConfigProperty(name = "archiv.dokumentart.muster-zeitgrenze") Duration zeitgrenze) {
        this.konfiguration = konfiguration;
        this.zeitgrenze = zeitgrenze;
    }

    public Optional<DateinamenTreffer> erkennen(String dateiname) {
        if (dateiname == null || dateiname.isBlank()) {
            return Optional.empty();
        }
        Konfiguration aktuell = konfiguration.aktuell();
        List<DateinamenRegel> regeln = aktuell.dateinamenRegeln();
        for (DateinamenRegel regel : regeln) {
            if (aktuell.arten().stream().noneMatch(art -> art.aktiv() && art.code().equals(regel.art()))) {
                continue;
            }
            Optional<KompiliertesMuster> kompiliert;
            synchronized (musterCache) {
                kompiliert = musterCache.get(regel);
                if (kompiliert == null) {
                    if (musterCache.size() >= CACHE_GRENZE) {
                        musterCache.clear();
                    }
                    kompiliert = kompilieren(regel);
                    musterCache.put(regel, kompiliert);
                }
            }
            if (kompiliert.isEmpty()) {
                continue;
            }
            KompiliertesMuster muster = kompiliert.orElseThrow();
            RegexZeitgrenze.Ergebnis auswertung;
            try {
                auswertung = RegexZeitgrenze.pruefen(muster.pattern(), dateiname, zeitgrenze, muster.gruppen());
            } catch (IllegalArgumentException e) {
                LOG.warnf("Dateinamen-Regel %d wegen ungültiger Gruppe übersprungen", regel.nr());
                continue;
            }
            if (auswertung.abgebrochen()) {
                LOG.warnf("Dateinamen-Regel %d wegen Zeitgrenze übersprungen", regel.nr());
                continue;
            }
            if (!auswertung.trifft()) {
                continue;
            }
            Map<String, String> felder = new LinkedHashMap<>();
            regel.felder().forEach((feld, gruppe) -> Optional.ofNullable(auswertung.gruppen().get(gruppe))
                    .map(String::strip).filter(wert -> !wert.isEmpty()).ifPresent(wert ->
                            felder.put(feld, "partner".equals(feld) || "person".equals(feld)
                                    ? nameNormalisieren(wert) : wert)));
            return Optional.of(new DateinamenTreffer(regel.nr(), regel.art(), felder));
        }
        return Optional.empty();
    }

    int cacheGroesse() {
        synchronized (musterCache) {
            return musterCache.size();
        }
    }

    private static Optional<KompiliertesMuster> kompilieren(DateinamenRegel regel) {
        try {
            Pattern pattern = Pattern.compile(regel.muster(), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
            List<String> gruppen = regel.felder().values().stream().distinct().toList();
            return Optional.of(new KompiliertesMuster(pattern, gruppen));
        } catch (PatternSyntaxException e) {
            LOG.warnf("Dateinamen-Regel %d wegen ungültigem Muster übersprungen", regel.nr());
            return Optional.empty();
        }
    }

    private static String nameNormalisieren(String name) {
        return name.replace('_', ' ').replace('-', ' ').replaceAll("\\s+", " ").strip();
    }

    private record KompiliertesMuster(Pattern pattern, List<String> gruppen) {
    }
}
