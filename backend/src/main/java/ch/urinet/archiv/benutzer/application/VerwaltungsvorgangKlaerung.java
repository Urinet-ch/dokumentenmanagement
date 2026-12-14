package ch.urinet.archiv.benutzer.application;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.domain.ProtokollDetails;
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
                          Optional<UUID> ziel, Instant seit) {
        public Vorgang {
            Objects.requireNonNull(id);
            Objects.requireNonNull(phase);
            art = Objects.requireNonNull(art);
            ziel = Objects.requireNonNull(ziel);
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

    public interface Speicher {
        List<Vorgang> offeneLesen(MandantCode mandant);

        Optional<Vorgang> lesen(MandantCode mandant, UUID vorgangId);

        Optional<Entscheid> entscheidLesen(MandantCode mandant, UUID vorgangId);

        /** Schreibt den Entscheid und entfernt die Sperre atomar; false bedeutet idempotent bereits erledigt. */
        boolean klaeren(MandantCode mandant, Vorgang vorgang, Entscheid entscheid,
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
        if (!"UNKLAR".equals(vorgang.phase()) || vorgang.ziel().isEmpty()) {
            throw new FachFehler(Fehlercode.STATUS_KONFLIKT);
        }

        boolean zielVorhanden;
        try {
            identitaet.benutzerLesen(mandant.wert(), vorgang.ziel().orElseThrow().toString());
            zielVorhanden = true;
        } catch (FachFehler fehler) {
            if (fehler.code() != Fehlercode.NICHT_GEFUNDEN) {
                throw fehler;
            }
            zielVorhanden = false;
        }
        if (zielVorhanden && entscheid == Entscheid.VERWORFEN) {
            throw new ZielNochVorhanden();
        }

        boolean bereits = !speicher.klaeren(mandant, vorgang, entscheid, grund);
        return new Ergebnis(bereits, entscheid);
    }
}
