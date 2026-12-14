package ch.urinet.archiv.benutzer.application;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.domain.ProtokollDetails;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import jakarta.enterprise.context.ApplicationScoped;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@ApplicationScoped
public class VerwaltungsvorgangKlaerung {

    public enum Entscheid {
        ABGESCHLOSSEN, VERWORFEN
    }

    public record Vorgang(UUID id, String phase, Optional<ProtokollDetails.Verwaltungsvorgang> art,
                          Optional<UUID> ziel, Optional<Rolle> rolle, boolean vierAugenAntrag, Instant seit) {
        public Vorgang {
            Objects.requireNonNull(id);
            Objects.requireNonNull(phase);
            art = Objects.requireNonNull(art);
            ziel = Objects.requireNonNull(ziel);
            rolle = Objects.requireNonNull(rolle);
            Objects.requireNonNull(seit);
        }

        public Duration alter(Instant jetzt) {
            Duration alter = Duration.between(seit, jetzt);
            return alter.isNegative() ? Duration.ZERO : alter;
        }
    }

    public record Ergebnis(boolean bereitsGeklaert, Entscheid entscheid) {
    }

    public static final class ZielNochVorhanden extends RuntimeException {
        public ZielNochVorhanden() {
            super("ZIELBENUTZER_VORHANDEN", null, false, false);
        }
    }

    public static final class ManuellePruefungErforderlich extends RuntimeException {
        public ManuellePruefungErforderlich() {
            super("Vorgang ist nicht eindeutig prüfbar; manuelle Prüfung erforderlich. Die Sperre bleibt bestehen.",
                    null, false, false);
        }
    }

    public interface Speicher {
        List<Vorgang> offeneLesen(MandantCode mandant);

        Optional<Vorgang> lesen(MandantCode mandant, UUID vorgangId);

        Optional<Entscheid> entscheidLesen(MandantCode mandant, UUID vorgangId);

        /** Schreibt den Entscheid und entfernt die Sperre atomar. */
        void klaeren(MandantCode mandant, Vorgang vorgang, Entscheid entscheid,
                     ProtokollDetails.Verwaltungsgrund grund);
    }

    private final Speicher speicher;
    private final IdentitaetsDienst identitaet;

    public VerwaltungsvorgangKlaerung(Speicher speicher, IdentitaetsDienst identitaet) {
        this.speicher = speicher;
        this.identitaet = identitaet;
    }

    public List<Vorgang> offeneLesen(MandantCode mandant) {
        return speicher.offeneLesen(Objects.requireNonNull(mandant));
    }

    public Ergebnis klaeren(MandantCode mandant, UUID vorgangId, Entscheid entscheid,
                            ProtokollDetails.Verwaltungsgrund grund) {
        Objects.requireNonNull(mandant);
        Objects.requireNonNull(vorgangId);
        Objects.requireNonNull(entscheid);
        Objects.requireNonNull(grund);

        Optional<Entscheid> vorher = speicher.entscheidLesen(mandant, vorgangId);
        if (vorher.isPresent()) {
            if (vorher.get() == entscheid) {
                return new Ergebnis(true, entscheid);
            }
            throw new FachFehler(Fehlercode.STATUS_KONFLIKT);
        }

        Vorgang vorgang = speicher.lesen(mandant, vorgangId)
                .orElseThrow(() -> new FachFehler(Fehlercode.STATUS_KONFLIKT));
        if (!"UNKLAR".equals(vorgang.phase())) {
            throw new FachFehler(Fehlercode.STATUS_KONFLIKT);
        }
        ProtokollDetails.Verwaltungsvorgang art = vorgang.art()
                .orElseThrow(ManuellePruefungErforderlich::new);
        if (art != ProtokollDetails.Verwaltungsvorgang.ANLEGEN
                && art != ProtokollDetails.Verwaltungsvorgang.LOESCHEN) {
            throw new ManuellePruefungErforderlich();
        }
        String ziel = vorgang.ziel().map(UUID::toString).orElseThrow(ManuellePruefungErforderlich::new);

        IdentitaetsDienst.Zielzustand zielzustand = identitaet.zielzustandLesen(mandant.wert(), ziel);
        if (zielzustand == IdentitaetsDienst.Zielzustand.ANDERER_MANDANT
                || zielzustand == IdentitaetsDienst.Zielzustand.NICHT_EINDEUTIG) {
            throw new ManuellePruefungErforderlich();
        }
        boolean zielVorhanden = switch (zielzustand) {
            case VORHANDEN -> true;
            case NICHT_VORHANDEN -> false;
            default -> throw new ManuellePruefungErforderlich();
        };
        boolean zielErwartet = entscheid == Entscheid.ABGESCHLOSSEN
                ? art == ProtokollDetails.Verwaltungsvorgang.ANLEGEN
                : art == ProtokollDetails.Verwaltungsvorgang.LOESCHEN;
        if (zielVorhanden != zielErwartet) {
            if (art == ProtokollDetails.Verwaltungsvorgang.ANLEGEN
                    && entscheid == Entscheid.VERWORFEN && zielVorhanden) {
                throw new ZielNochVorhanden();
            }
            throw new ManuellePruefungErforderlich();
        }

        // Im Vier-Augen-Fall wird das Konto ohne Archiv-Rolle erstellt; ein offener Antrag belegt diese Ausnahme.
        if (art == ProtokollDetails.Verwaltungsvorgang.ANLEGEN
                && entscheid == Entscheid.ABGESCHLOSSEN && !vorgang.vierAugenAntrag()) {
            Rolle erwarteteRolle = vorgang.rolle().orElseThrow(ManuellePruefungErforderlich::new);
            if (!identitaet.rollenLesen(mandant.wert(), ziel).contains(erwarteteRolle)) {
                throw new ManuellePruefungErforderlich();
            }
        }

        speicher.klaeren(mandant, vorgang, entscheid, grund);
        return new Ergebnis(false, entscheid);
    }
}
