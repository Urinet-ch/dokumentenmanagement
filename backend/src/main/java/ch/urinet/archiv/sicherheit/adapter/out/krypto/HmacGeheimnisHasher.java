package ch.urinet.archiv.sicherheit.adapter.out.krypto;

import ch.urinet.archiv.sicherheit.application.GeheimnisHasher;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.bouncycastle.crypto.generators.Argon2BytesGenerator;
import org.bouncycastle.crypto.params.Argon2Parameters;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** HMAC-SHA-256-Prüfwerte mit eigenem Pepper; akzeptiert historische Prüfwerte nur zur sicheren Migration. */
@ApplicationScoped
public class HmacGeheimnisHasher implements GeheimnisHasher {

    private static final String ALGORITHMUS = "HmacSHA256";
    private static final String FORMAT = "hmac-sha256$v1$";
    private static final int HASH_ZEICHEN = 43;
    private static final byte[] KDF_KONTEXT = "urinet/archiv/api-token-hash/v1".getBytes(StandardCharsets.UTF_8);
    private static final int SCHLUESSEL_MIN_BYTES = 32;
    private static final int SCHLUESSEL_MAX_BYTES = 4096;
    private static final int HASH_BYTES = 32;
    private static final int ALTHASH_SPEICHER_KIB = 19 * 1024;
    private static final int ALTHASH_DURCHLAEUFE = 2;
    private static final int ALTHASH_PARALLEL = 1;
    private static final Pattern ALTHASH = Pattern.compile(
            "\\$argon2id\\$v=19\\$m=19456,t=2,p=1\\$([A-Za-z0-9+/]{22})\\$([A-Za-z0-9+/]{43})");

    private final byte[] schluessel;

    @Inject
    public HmacGeheimnisHasher(
            @ConfigProperty(name = "archiv.api-token.pepper-datei", defaultValue = "") Optional<String> schluessel) {
        this(schluessel.orElse(""));
    }

    public HmacGeheimnisHasher(String schluessel) {
        if (schluessel.isEmpty()) {
            this.schluessel = null;
            return;
        }
        byte[] bytes = schluessel.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < SCHLUESSEL_MIN_BYTES || bytes.length > SCHLUESSEL_MAX_BYTES) {
            throw new IllegalArgumentException("API-Token-Schlüssel muss zwischen 32 und 4096 Byte lang sein");
        }
        this.schluessel = ableiten(bytes);
    }

    @Override
    public String hashen(String geheimnis) {
        return FORMAT + Base64.getUrlEncoder().withoutPadding().encodeToString(berechnen(geheimnis));
    }

    @Override
    public boolean pruefen(String geheimnis, String gespeichert) {
        if (gespeichert == null) {
            return false;
        }
        if (!gespeichert.startsWith(FORMAT)) {
            // Bis zur Umschreibung sind Altwerte durch Argon2 langsamer als HMAC-Werte und die HMAC-Attrappe.
            return althashPruefen(geheimnis, gespeichert);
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

    @Override
    public boolean erneuerungNoetig(String hash) {
        return hash != null && !hash.startsWith(FORMAT);
    }

    @Override
    public boolean benoetigtSperre(String hash) {
        return hash == null || hash.length() != FORMAT.length() + HASH_ZEICHEN || !hash.startsWith(FORMAT);
    }

    private byte[] berechnen(String geheimnis) {
        if (schluessel == null) {
            throw new IllegalStateException("API-Token-Pepper fehlt");
        }
        try {
            Mac mac = Mac.getInstance(ALGORITHMUS);
            mac.init(new SecretKeySpec(schluessel, ALGORITHMUS));
            return mac.doFinal(geheimnis.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC-SHA-256 ist nicht verfügbar", e);
        }
    }

    private static boolean althashPruefen(String geheimnis, String gespeichert) {
        Matcher teile = ALTHASH.matcher(gespeichert);
        if (!teile.matches()) {
            return false;
        }
        try {
            byte[] salt = Base64.getDecoder().decode(teile.group(1));
            byte[] erwartet = Base64.getDecoder().decode(teile.group(2));
            if (salt.length != 16 || erwartet.length != HASH_BYTES
                    || !Base64.getEncoder().withoutPadding().encodeToString(salt).equals(teile.group(1))
                    || !Base64.getEncoder().withoutPadding().encodeToString(erwartet).equals(teile.group(2))) {
                return false;
            }
            Argon2BytesGenerator generator = new Argon2BytesGenerator();
            generator.init(new Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
                    .withVersion(Argon2Parameters.ARGON2_VERSION_13)
                    .withSalt(salt).withMemoryAsKB(ALTHASH_SPEICHER_KIB)
                    .withIterations(ALTHASH_DURCHLAEUFE).withParallelism(ALTHASH_PARALLEL).build());
            byte[] berechnet = new byte[HASH_BYTES];
            generator.generateBytes(geheimnis.getBytes(StandardCharsets.UTF_8), berechnet);
            return MessageDigest.isEqual(erwartet, berechnet);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static byte[] ableiten(byte[] geheimnis) {
        try {
            Mac mac = Mac.getInstance(ALGORITHMUS);
            mac.init(new SecretKeySpec(geheimnis, ALGORITHMUS));
            return mac.doFinal(KDF_KONTEXT);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC-SHA-256 ist nicht verfügbar", e);
        }
    }
}
