package ch.urinet.archiv.integration.adapter.out.persistence;

import ch.urinet.archiv.integration.application.mail.SammelpostfachEinrichten;
import ch.urinet.archiv.integration.domain.mail.Postfach;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.application.Verschluesselung;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.TestTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@QuarkusTest
class SammelpostfachRegisterTest {

    @Inject AgroalDataSource datenbank;
    @Inject JdbcSammelpostfachRegister register;
    @Inject JdbcMailKonfiguration konfiguration;

    @Test
    @TestTransaction
    void abgeschaltetesMandantenpostfachKannAlsSammelpostfachEingerichtetWerden() throws Exception {
        vorbereiten();
        Postfach postfach = new Postfach("mail.example.invalid", Postfach.STANDARD_PORT, "probe@example.invalid");
        SammelpostfachEinrichten einrichten = new SammelpostfachEinrichten(register, new Verschluesselung() {
            public boolean verfuegbar() { return true; }
            public byte[] verschluesseln(byte[] klartext, String bezug) { return klartext; }
            public byte[] entschluesseln(byte[] chiffrat, String bezug) { return chiffrat; }
        });

        assertThat(register.alsMandantenpostfachEingerichtet(postfach)).isTrue();
        assertThatThrownBy(() -> einrichten.einrichten(postfach.host(), postfach.port(), postfach.benutzer(), "test"))
                .isInstanceOf(RuntimeException.class);
        try (Connection c = datenbank.getConnection(); Statement sql = c.createStatement()) {
            sql.execute("update m_probe_mail.integration_mail set aktiv = false");
        }
        assertThat(register.alsMandantenpostfachEingerichtet(postfach)).isFalse();
        einrichten.einrichten(postfach.host(), postfach.port(), postfach.benutzer(), "test");
        assertThat(register.laden()).isPresent();
    }

    @Test
    @TestTransaction
    void mandantenpostfachLiestAusschliesslichGlobaleZulassung() throws Exception {
        vorbereiten();
        try (Connection c = datenbank.getConnection(); Statement sql = c.createStatement()) {
            sql.execute("insert into public.mail_absender (adresse, mandant_code)"
                    + " values ('neu@example.invalid', 'probe-mail')");
        }
        var zulassung = konfiguration.laden(new MandantCode("probe-mail")).orElseThrow().zulassung();
        assertThat(zulassung.adressen()).containsExactly("neu@example.invalid");
    }

    private void vorbereiten() throws Exception {
        try (Connection c = datenbank.getConnection(); Statement sql = c.createStatement()) {
            sql.execute("insert into public.mandant (code, name, schema_name, bucket) "
                    + "values ('probe-mail', 'Probe', 'm_probe_mail', 'probe-mail')");
            sql.execute("create schema m_probe_mail");
            sql.execute("create table m_probe_mail.integration_mail (id integer primary key, host text, port integer,"
                    + " benutzer text, passwort_verschluesselt bytea, zugelassene_absender text[], aktiv boolean)");
            try (PreparedStatement insert = c.prepareStatement(
                    "insert into m_probe_mail.integration_mail values (1, ?, ?, ?, ?, array['alt@example.invalid'], true)")) {
                insert.setString(1, "mail.example.invalid");
                insert.setInt(2, Postfach.STANDARD_PORT);
                insert.setString(3, "probe@example.invalid");
                insert.setBytes(4, new byte[] {1});
                insert.executeUpdate();
            }
        }
    }
}
