package ch.urinet.archiv.sicherheit.adapter.out.krypto;

import ch.urinet.archiv.sicherheit.application.GeheimnisHasher;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.Optional;

@ApplicationScoped
public class HmacGeheimnisHasher implements GeheimnisHasher {

    private static final String ALGORITHMUS = "HmacSHA256";
    private static final String FORMAT = "hmac-sha256$v1$";
    private static final int SCHLUESSEL_MIN_BYTES = 32;
    private static final int SCHLUESSEL_MAX_BYTES = 4096;
    private static final int HASH_BYTES = 32;

    private final byte[] schluessel;

    @Inject
    public HmacGeheimnisHasher(
            @ConfigProperty(name = "archiv.api-token.hash-schluessel") Optional<String> schluessel) {
        this(schluessel.orElse(""));
    }

    public HmacGeheimnisHasher(String schluessel) {
        byte[] bytes = schluessel.getBytes(StandardCharsets.UTF_8);
        if (bytes.length != 0 && (bytes.length < SCHLUESSEL_MIN_BYTES || bytes.length > SCHLUESSEL_MAX_BYTES)) {
            throw new IllegalArgumentException("API-Token-Schlüssel muss zwischen 32 und 4096 Byte lang sein");
        }
        this.schluessel = bytes.clone();
    }

    @Override
    public String hashen(String geheimnis) {
        return FORMAT + Base64.getUrlEncoder().withoutPadding().encodeToString(berechnen(geheimnis));
    }

    @Override
    public boolean pruefen(String geheimnis, String gespeichert) {
        if (gespeichert == null || !gespeichert.startsWith(FORMAT)) {
            return false;
        }
        try {
            String kodiert = gespeichert.substring(FORMAT.length());
            byte[] erwartet = Base64.getUrlDecoder().decode(kodiert);
            return erwartet.length == HASH_BYTES
                    && Base64.getUrlEncoder().withoutPadding().encodeToString(erwartet).equals(kodiert)
                    && MessageDigest.isEqual(erwartet, berechnen(geheimnis));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private byte[] berechnen(String geheimnis) {
        if (schluessel.length == 0) {
            throw new IllegalStateException("API-Token-Schlüssel ist nicht konfiguriert");
        }
        try {
            Mac mac = Mac.getInstance(ALGORITHMUS);
            mac.init(new SecretKeySpec(schluessel, ALGORITHMUS));
            return mac.doFinal(geheimnis.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC-SHA-256 ist nicht verfügbar", e);
        }
    }
}
