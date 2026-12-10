package ch.urinet.archiv.vollstaendigkeit.adapter.out.crypto;

import ch.urinet.archiv.vollstaendigkeit.application.VollstaendigkeitBegruendungen;
import ch.urinet.archiv.vollstaendigkeit.application.VollstaendigkeitIdentitaetPort;
import jakarta.enterprise.context.ApplicationScoped;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.HexFormat;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

@ApplicationScoped
public class HmacVollstaendigkeitIdentitaet implements VollstaendigkeitIdentitaetPort {

    private static final String ALGORITHMUS = "HmacSHA256";
    private static final String GRUPPE = "uri-net-vollstaendigkeit:gruppe:v1";
    private static final String LUECKE = "uri-net-vollstaendigkeit:luecke:v1";

    @Override
    public UUID gruppe(byte[] geheimnis, String regel, String art, String gruppenschluessel) {
        Mac mac = mac(geheimnis, GRUPPE);
        teil(mac, regel);
        teil(mac, art);
        teil(mac, gruppenschluessel);
        ByteBuffer bytes = ByteBuffer.wrap(mac.doFinal());
        return new UUID(bytes.getLong(), bytes.getLong());
    }

    @Override
    public VollstaendigkeitBegruendungen.Schluessel luecke(
            byte[] geheimnis, String regel, int geschaeftsjahr, String art, String gruppe, String fehlend) {
        Mac mac = mac(geheimnis, LUECKE);
        teil(mac, regel);
        mac.update(ByteBuffer.allocate(Integer.BYTES).putInt(geschaeftsjahr).array());
        teil(mac, art);
        teil(mac, gruppe);
        teil(mac, fehlend);
        return new VollstaendigkeitBegruendungen.Schluessel(regel, geschaeftsjahr,
                HexFormat.of().formatHex(mac.doFinal()));
    }

    private static Mac mac(byte[] geheimnis, String verwendung) {
        if (geheimnis == null || geheimnis.length != 32) {
            throw new IllegalArgumentException("Mandantengeheimnis für Vollständigkeitskennungen ist ungültig");
        }
        try {
            Mac mac = Mac.getInstance(ALGORITHMUS);
            mac.init(new SecretKeySpec(geheimnis, ALGORITHMUS));
            teil(mac, verwendung);
            return mac;
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC-SHA-256 ist nicht verfügbar", e);
        }
    }

    private static void teil(Mac mac, String wert) {
        byte[] bytes = wert.getBytes(StandardCharsets.UTF_8);
        mac.update(ByteBuffer.allocate(Integer.BYTES).putInt(bytes.length).array());
        mac.update(bytes);
    }
}
