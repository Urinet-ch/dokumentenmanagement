package ch.urinet.archiv.vollstaendigkeit.application;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;

/** Stabile Identität ohne Ausgabe der internen Gruppenschlüssel. */
final class VollstaendigkeitIdentitaet {

    static UUID gruppe(VollstaendigkeitAuswertung.Gruppe gruppe) {
        MessageDigest digest = sha256();
        teil(digest, gruppe.regel());
        teil(digest, gruppe.art());
        teil(digest, gruppe.schluessel());
        ByteBuffer bytes = ByteBuffer.wrap(digest.digest());
        return new UUID(bytes.getLong(), bytes.getLong());
    }

    static VollstaendigkeitBegruendungen.Schluessel luecke(VollstaendigkeitAuswertung.Schluessel schluessel) {
        MessageDigest digest = sha256();
        teil(digest, schluessel.regel());
        digest.update(ByteBuffer.allocate(Integer.BYTES).putInt(schluessel.geschaeftsjahr()).array());
        teil(digest, schluessel.art());
        teil(digest, schluessel.gruppe());
        teil(digest, schluessel.fehlend());
        return new VollstaendigkeitBegruendungen.Schluessel(schluessel.regel(), schluessel.geschaeftsjahr(),
                HexFormat.of().formatHex(digest.digest()));
    }

    private static void teil(MessageDigest digest, String wert) {
        byte[] bytes = wert.getBytes(StandardCharsets.UTF_8);
        digest.update(ByteBuffer.allocate(Integer.BYTES).putInt(bytes.length).array());
        digest.update(bytes);
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 ist nicht verfügbar", e);
        }
    }

    private VollstaendigkeitIdentitaet() {
    }
}
