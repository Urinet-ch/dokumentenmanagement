package ch.urinet.archiv.benutzer.adapter.in.kommando;

import ch.urinet.archiv.benutzer.application.VerwaltungsvorgangKlaerung;
import ch.urinet.archiv.benutzer.application.VerwaltungsvorgangKlaerung.Entscheid;
import ch.urinet.archiv.benutzer.application.VerwaltungsvorgangKlaerung.ManuellePruefungErforderlich;
import ch.urinet.archiv.benutzer.application.VerwaltungsvorgangKlaerung.Vorgang;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.domain.ProtokollDetails;
import jakarta.enterprise.context.ApplicationScoped;

import java.io.PrintStream;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** {@code archiv verwaltung vorgang pruefen|klaeren --mandant <code> ...}. */
@ApplicationScoped
public class VerwaltungVorgangKommando {

    public static final String AUFRUF = "Aufruf: archiv verwaltung vorgang pruefen --mandant <code>\n"
            + "       archiv verwaltung vorgang klaeren --mandant <code> --vorgang-id <id> "
            + "--entscheid <abgeschlossen|verworfen> "
            + "--grund <SICHERHEIT|AUSTRITT|RECHTEAENDERUNG|KORREKTUR|SONSTIGES>";
    private static final String ZIEL_EXISTIERT =
            "Der Zielbenutzer existiert noch; «verworfen» ist nicht möglich. Für «abgeschlossen» den Vorgang mit "
                    + "--entscheid abgeschlossen klären.";
    private static final Set<String> PRUEFEN_OPTIONEN = Set.of("--mandant");
    private static final Set<String> KLAEREN_OPTIONEN =
            Set.of("--mandant", "--vorgang-id", "--entscheid", "--grund");

    public record Aufruf(String aktion, MandantCode mandant, Optional<UUID> vorgangId,
                         Optional<Entscheid> entscheid, Optional<ProtokollDetails.Verwaltungsgrund> grund) {
    }

    private final VerwaltungsvorgangKlaerung klaerung;

    public VerwaltungVorgangKommando(VerwaltungsvorgangKlaerung klaerung) {
        this.klaerung = klaerung;
    }

    /** {@code argumente} beginnt mit {@code vorgang}. */
    public static Optional<Aufruf> lesen(List<String> argumente) {
        if (argumente.size() < 2 || !argumente.getFirst().equals("vorgang")) {
            return Optional.empty();
        }
        String aktion = argumente.get(1);
        Set<String> erwartet = switch (aktion) {
            case "pruefen" -> PRUEFEN_OPTIONEN;
            case "klaeren" -> KLAEREN_OPTIONEN;
            default -> Set.of();
        };
        if (erwartet.isEmpty() || (argumente.size() - 2) % 2 != 0) {
            return Optional.empty();
        }
        Map<String, String> optionen = new HashMap<>();
        for (int i = 2; i < argumente.size(); i += 2) {
            String name = argumente.get(i);
            if (!erwartet.contains(name) || optionen.putIfAbsent(name, argumente.get(i + 1)) != null) {
                return Optional.empty();
            }
        }
        if (!optionen.keySet().equals(erwartet)) {
            return Optional.empty();
        }
        try {
            MandantCode mandant = new MandantCode(optionen.get("--mandant"));
            if (aktion.equals("pruefen")) {
                return Optional.of(new Aufruf(aktion, mandant, Optional.empty(), Optional.empty(), Optional.empty()));
            }
            String idText = optionen.get("--vorgang-id");
            UUID id = UUID.fromString(idText);
            if (!id.toString().equalsIgnoreCase(idText)) {
                return Optional.empty();
            }
            Entscheid entscheid = switch (optionen.get("--entscheid")) {
                case "abgeschlossen" -> Entscheid.ABGESCHLOSSEN;
                case "verworfen" -> Entscheid.VERWORFEN;
                default -> throw new IllegalArgumentException("Ungültiger Entscheid");
            };
            ProtokollDetails.Verwaltungsgrund grund =
                    ProtokollDetails.Verwaltungsgrund.valueOf(optionen.get("--grund"));
            return Optional.of(new Aufruf(aktion, mandant, Optional.of(id), Optional.of(entscheid),
                    Optional.of(grund)));
        } catch (IllegalArgumentException | NullPointerException e) {
            return Optional.empty();
        }
    }

    public int ausfuehren(List<String> argumente, PrintStream aus, PrintStream fehler) {
        Optional<Aufruf> eingabe = lesen(argumente);
        if (eingabe.isEmpty()) {
            fehler.println(AUFRUF);
            return 2;
        }
        Aufruf aufruf = eingabe.orElseThrow();
        try {
            if (aufruf.aktion().equals("pruefen")) {
                List<Vorgang> offene = klaerung.offeneLesen(aufruf.mandant());
                aus.printf("Mandant %s: %d offene oder unklare Verwaltungsvorgänge.%n",
                        aufruf.mandant().wert(), offene.size());
                Instant jetzt = Instant.now();
                offene.forEach(vorgang -> aus.printf("%s %s art=%s ziel=%s rolle=%s alter=%s%n",
                        vorgang.id(), vorgang.phase(), vorgang.art().map(Enum::name).orElse("UNBEKANNT"),
                        vorgang.ziel().map(UUID::toString).orElse("UNBEKANNT"),
                        vorgang.rolle().map(Enum::name).orElse("UNBEKANNT"),
                        alter(vorgang.alter(jetzt))));
                return 0;
            }
            var ergebnis = klaerung.klaeren(aufruf.mandant(), aufruf.vorgangId().orElseThrow(),
                    aufruf.entscheid().orElseThrow(), aufruf.grund().orElseThrow());
            aus.printf("Mandant %s: Vorgang %s %s.%n", aufruf.mandant().wert(),
                    aufruf.vorgangId().orElseThrow(),
                    ergebnis.bereitsGeklaert() ? "war bereits geklärt" : "geklärt; Sperre freigegeben");
            return 0;
        } catch (VerwaltungsvorgangKlaerung.ZielNochVorhanden e) {
            fehler.println(ZIEL_EXISTIERT);
            return 1;
        } catch (ManuellePruefungErforderlich e) {
            fehler.println(e.getMessage());
            return 1;
        } catch (FachFehler e) {
            fehler.println(e.code().name());
            return e.code() == Fehlercode.IDENTITAETSDIENST_NICHT_ERREICHBAR
                    || e.code() == Fehlercode.IDENTITAETSDIENST_FEHLER ? 3 : 1;
        } catch (RuntimeException e) {
            fehler.println("Technischer Fehler: " + e.getClass().getSimpleName());
            return 3;
        }
    }

    private static String alter(Duration alter) {
        long sekunden = alter.toSeconds();
        long tage = sekunden / 86_400;
        long stunden = sekunden % 86_400 / 3_600;
        long minuten = sekunden % 3_600 / 60;
        if (tage > 0) {
            return tage + "d " + stunden + "h";
        }
        if (stunden > 0) {
            return stunden + "h " + minuten + "m";
        }
        return minuten + "m";
    }
}
