package ch.urinet.archiv.sicherheit.adapter.out.persistence;

import ch.urinet.archiv.importe.application.quelle.QuellenBezug;
import ch.urinet.archiv.integration.application.mail.GmailLabelKonfigurationLeser;
import ch.urinet.archiv.integration.application.mail.MailEingang;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.adapter.out.krypto.Datenschluessel;
import ch.urinet.archiv.sicherheit.application.Verschluesselung;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.Config;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@QuarkusTest
@TestProfile(DatenschluesselWechselTest.ZweiSchluessel.class)
@Tag("start-4")
class DatenschluesselWechselTest {

    public static class ZweiSchluessel implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            byte[] vorher = new byte[32];
            byte[] aktuell = new byte[32];
            aktuell[0] = 1;
            return Map.of(
                    "archiv_data_key", "2:" + Base64.getEncoder().encodeToString(aktuell),
                    "archiv_data_key_vorher", Base64.getEncoder().encodeToString(vorher));
        }
    }

    private static final String GMAIL = """
            {"benutzer":"synthetisch","label":"Test","seit":"2020-01-01"}""";
    private static final byte[] KLARTEXT = "synthetisch".getBytes(StandardCharsets.UTF_8);

    @Inject MandantProvisionierung provisionierung;
    @Inject AgroalDataSource datenquelle;
    @Inject DatenschluesselWechsel wechsel;
    @Inject Verschluesselung krypto;
    @Inject GmailLabelKonfigurationLeser gmail;
    @Inject Config config;

    @AfterEach
    void zugaengeEntfernen() throws Exception {
        try (Connection verbindung = datenquelle.getConnection()) {
            for (String schema : new String[] {"m_rotation_a", "m_rotation_b"}) {
                try (PreparedStatement pruefen = verbindung.prepareStatement("select to_regclass(?)")) {
                    pruefen.setString(1, schema + ".quelle");
                    try (ResultSet zeile = pruefen.executeQuery()) {
                        zeile.next();
                        if (zeile.getObject(1) == null) {
                            continue;
                        }
                    }
                }
                try (var loeschen = verbindung.createStatement()) {
                    loeschen.executeUpdate("delete from " + schema + ".integration_mail where id = 1");
                    loeschen.executeUpdate("delete from " + schema
                            + ".quelle where code in ('rotation-allgemein', 'gmail-alt', 'gmail-neu')");
                }
            }
        }
    }

    @Test
    void trockenlaufRotationUndRollbackBleibenJeMandantGetrennt() throws Exception {
        MandantCode a = new MandantCode("rotation-a");
        MandantCode b = new MandantCode("rotation-b");
        provisionierung.anlegen(a.wert(), null, null);
        provisionierung.anlegen(b.wert(), null, null);
        try (Connection verbindung = datenquelle.getConnection();
             PreparedStatement deaktivieren = verbindung.prepareStatement(
                     "update public.mandant set aktiv = false where code = ?")) {
            deaktivieren.setString(1, b.wert());
            assertThat(deaktivieren.executeUpdate()).isEqualTo(1);
        }
        Datenschluessel alt = Datenschluessel.aus(config.getValue("archiv_data_key_vorher", String.class));
        vorbereiten(a, alt);
        vorbereiten(b, alt);

        assertThat(wechsel.mandanten()).contains(a, b);
        byte[] mailA = mail(a);
        byte[] mailB = mail(b);
        assertThat(wechsel.rotieren(a, false)).isEqualTo(new DatenschluesselWechsel.Ergebnis(4, 4));
        assertThat(mail(a)).isEqualTo(mailA);
        assertThat(wechsel.rotieren(a, true)).isEqualTo(new DatenschluesselWechsel.Ergebnis(4, 4));
        assertThat(mail(a)).isNotEqualTo(mailA);
        assertThat(mail(b)).isEqualTo(mailB);
        assertThat(wechsel.rotieren(a, true)).isEqualTo(new DatenschluesselWechsel.Ergebnis(4, 0));
        assertThat(wechsel.rotieren(b, true)).isEqualTo(new DatenschluesselWechsel.Ergebnis(4, 4));
        assertThat(krypto.entschluesseln(mail(a), MailEingang.bezug(a))).isEqualTo(KLARTEXT);
        assertThatThrownBy(() -> krypto.entschluesseln(mail(a), MailEingang.bezug(b)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(krypto.entschluesseln(quelle(a, "gmail-neu"),
                QuellenBezug.gmail(a.schema(), "gmail-neu", gmail.lesen(GMAIL)))).isEqualTo(KLARTEXT);
        assertThat(krypto.entschluesseln(quelle(a, "gmail-alt"),
                QuellenBezug.allgemein(a.schema(), "gmail-alt"))).isEqualTo(KLARTEXT);

        try (Connection verbindung = datenquelle.getConnection()) {
            try (PreparedStatement befehl = verbindung.prepareStatement(
                    "update " + a.schema() + ".integration_mail set passwort_verschluesselt = ? where id = 1")) {
                befehl.setBytes(1, mailA);
                befehl.executeUpdate();
            }
            try (PreparedStatement befehl = verbindung.prepareStatement(
                    "update " + a.schema() + ".quelle set geheimnis = ? where code = 'rotation-allgemein'")) {
                befehl.setBytes(1, new byte[32]);
                befehl.executeUpdate();
            }
        }
        assertThatThrownBy(() -> wechsel.rotieren(a, true)).isInstanceOf(IllegalArgumentException.class);
        assertThat(mail(a)).isEqualTo(mailA);
        assertThat(wechsel.rotieren(b, true)).isEqualTo(new DatenschluesselWechsel.Ergebnis(4, 0));
    }

    private void vorbereiten(MandantCode mandant, Datenschluessel alt) throws Exception {
        try (Connection verbindung = datenquelle.getConnection()) {
            try (PreparedStatement befehl = verbindung.prepareStatement("insert into " + mandant.schema()
                    + ".integration_mail (id, host, port, benutzer, passwort_verschluesselt) values (1, ?, ?, ?, ?)")) {
                befehl.setString(1, "test.invalid");
                befehl.setInt(2, 1);
                befehl.setString(3, "synthetisch");
                befehl.setBytes(4, alt.verschluesseln(KLARTEXT, MailEingang.bezug(mandant)));
                befehl.executeUpdate();
            }
            quelleAnlegen(verbindung, mandant, "rotation-allgemein", "ORDNER", "{}",
                    alt.verschluesseln(KLARTEXT, QuellenBezug.allgemein(mandant.schema(), "rotation-allgemein")));
            quelleAnlegen(verbindung, mandant, "gmail-alt", "GMAIL_LABEL", GMAIL,
                    alt.verschluesseln(KLARTEXT, QuellenBezug.allgemein(mandant.schema(), "gmail-alt")));
            quelleAnlegen(verbindung, mandant, "gmail-neu", "GMAIL_LABEL", GMAIL,
                    alt.verschluesseln(KLARTEXT,
                            QuellenBezug.gmail(mandant.schema(), "gmail-neu", gmail.lesen(GMAIL))));
        }
    }

    private static void quelleAnlegen(Connection verbindung, MandantCode mandant, String code, String typ,
                                      String json, byte[] chiffrat) throws Exception {
        try (PreparedStatement befehl = verbindung.prepareStatement("insert into " + mandant.schema()
                + ".quelle (id, code, name, typ, konfiguration, geheimnis) values (?, ?, ?, ?, ?::jsonb, ?)")) {
            befehl.setObject(1, UUID.randomUUID());
            befehl.setString(2, code);
            befehl.setString(3, "Synthetische Quelle");
            befehl.setString(4, typ);
            befehl.setString(5, json);
            befehl.setBytes(6, chiffrat);
            befehl.executeUpdate();
        }
    }

    private byte[] mail(MandantCode mandant) throws Exception {
        return lesen("select passwort_verschluesselt from " + mandant.schema() + ".integration_mail where id = 1");
    }

    private byte[] quelle(MandantCode mandant, String code) throws Exception {
        try (Connection verbindung = datenquelle.getConnection();
             PreparedStatement befehl = verbindung.prepareStatement(
                     "select geheimnis from " + mandant.schema() + ".quelle where code = ?")) {
            befehl.setString(1, code);
            try (ResultSet zeile = befehl.executeQuery()) {
                assertThat(zeile.next()).isTrue();
                return zeile.getBytes(1);
            }
        }
    }

    private byte[] lesen(String sql) throws Exception {
        try (Connection verbindung = datenquelle.getConnection();
             PreparedStatement befehl = verbindung.prepareStatement(sql);
             ResultSet zeile = befehl.executeQuery()) {
            assertThat(zeile.next()).isTrue();
            return zeile.getBytes(1);
        }
    }
}
