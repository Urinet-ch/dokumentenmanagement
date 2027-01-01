package ch.urinet.archiv.gemeinsam.application;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.gemeinsam.domain.WiederholungsAnfrage;
import ch.urinet.archiv.gemeinsam.domain.WiederholungsEintrag;
import jakarta.enterprise.context.ApplicationScoped;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;

@ApplicationScoped
public class WiederholungsSchutz {

    public static final Duration AUFBEWAHRUNG = Duration.ofHours(24);

    public record Reservierung(UUID ergebnisId, boolean neu) {
    }

    private final WiederholungsRegister register;

    public WiederholungsSchutz(WiederholungsRegister register) {
        this.register = register;
    }

    public Reservierung starten(String person, String endpunkt, UUID schluessel, byte[] inhalt, UUID ergebnisId) {
        String checksum = sha256(inhalt);
        Instant abgelaufenVor = Instant.now().minus(AUFBEWAHRUNG);
        WiederholungsEintrag eintrag = register.reservieren(
                new WiederholungsAnfrage(person, endpunkt, schluessel, checksum, ergebnisId), abgelaufenVor);
        if (!checksum.equals(eintrag.inhaltSha256())) {
            throw new FachFehler(Fehlercode.STATUS_KONFLIKT);
        }
        return new Reservierung(eintrag.ergebnisId(), eintrag.neu());
    }

    public int abgelaufeneLoeschen(Instant grenze) {
        return register.abgelaufeneLoeschen(grenze);
    }

    private static String sha256(byte[] inhalt) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(inhalt));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 ist nicht verfügbar", e);
        }
    }
}
