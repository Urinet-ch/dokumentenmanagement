package ch.urinet.archiv.vollstaendigkeit;

import ch.urinet.archiv.ki.application.chat.VollstaendigkeitAbfrage;
import ch.urinet.archiv.ki.application.chat.WerkzeugKontext;
import ch.urinet.archiv.mandant.MandantProvisionierungTestadapter;
import ch.urinet.archiv.mandant.application.MandantDatenbank;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.Statement;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@QuarkusTest
class IdentitaetsschluesselMigrationTest {

    private static final MandantCode MANDANT = new MandantCode("schluessel-test");
    private static final String SCHEMA = MANDANT.schema();
    private static final String CHANGESET = "165-vollstaendigkeit-identitaetsschluessel";

    @Inject MandantProvisionierung provisionierung;
    @Inject MandantDatenbank mandantDatenbank;
    @Inject MandantKontext kontext;
    @Inject VollstaendigkeitAbfrage abfrage;
    @Inject AgroalDataSource datenbank;

    @Test
    void provisionierungMigrationUndChatSindGetrennt() throws Exception {
        if (wert("select count(*)::text from public.mandant where code = 'schluessel-test'").equals("0")) {
            provisionierung.anlegen(MANDANT.wert(), null, null);
        }
        String ursprung = geheimnis();
        assertThat(ursprung).hasSize(64);

        ausfuehren("create function " + SCHEMA + ".schreiben_verboten() returns trigger language plpgsql "
                + "as $$ begin raise exception 'Schreibzugriff verboten'; end $$");
        ausfuehren("create trigger schreibsperre before insert or update or delete or truncate on "
                + SCHEMA + ".vollstaendigkeit_identitaet_schluessel for each statement execute function "
                + SCHEMA + ".schreiben_verboten()");
        try {
            assertThatThrownBy(() -> ausfuehren("insert into " + SCHEMA
                    + ".vollstaendigkeit_identitaet_schluessel select * from " + SCHEMA
                    + ".vollstaendigkeit_identitaet_schluessel on conflict do nothing"))
                    .hasMessageContaining("Schreibzugriff verboten");
            assertThat(chat()).isNotNull();
            assertThat(geheimnis()).isEqualTo(ursprung);
        } finally {
            ausfuehren("drop trigger schreibsperre on " + SCHEMA + ".vollstaendigkeit_identitaet_schluessel");
            ausfuehren("drop function " + SCHEMA + ".schreiben_verboten()");
        }

        ausfuehren("delete from " + SCHEMA + ".vollstaendigkeit_identitaet_schluessel");
        assertThatThrownBy(this::chat).hasStackTraceContaining("Mandantengeheimnis für Vollständigkeitskennungen fehlt");
        assertThat(wert("select count(*)::text from " + SCHEMA + ".vollstaendigkeit_identitaet_schluessel")).isEqualTo("0");

        ausfuehren("delete from " + SCHEMA + ".databasechangelog where id = '" + CHANGESET + "'");
        migrieren(SCHEMA);
        String migriert = geheimnis();
        assertThat(migriert).hasSize(64).isNotEqualTo(ursprung);
        migrieren(SCHEMA);
        assertThat(geheimnis()).isEqualTo(migriert);
        ausfuehren("delete from " + SCHEMA + ".databasechangelog where id = '" + CHANGESET + "'");
        migrieren(SCHEMA);
        assertThat(geheimnis()).isEqualTo(migriert);
        assertThat(wert("select count(*)::text from " + SCHEMA + ".vollstaendigkeit_identitaet_schluessel")).isEqualTo("1");
    }

    @Test
    void migrationNachBereitsAusgefuehrtenChangesets158Und159() throws Exception {
        String schema = "m_migration_" + UUID.randomUUID().toString().replace("-", "");
        MandantProvisionierungTestadapter.aufFrischemThread(() -> {
            mandantDatenbank.schemaAnlegen(schema);
            return null;
        });
        try {
            ausfuehren("drop table " + schema + ".vollstaendigkeit_identitaet_schluessel");
            ausfuehren("drop table " + schema + ".luecke_begruendung");
            ausfuehren("delete from " + schema + ".databasechangelog where id in "
                    + "('157-luecke-begruendung', '165-vollstaendigkeit-identitaetsschluessel')");
            String vorher = wert("select string_agg(id || ':' || md5sum, ',' order by id) from "
                    + schema + ".databasechangelog where id in "
                    + "('158-stapel-seite-knapp-leer', '159-stapel-abschluss')");
            assertThat(vorher).contains("158-stapel-seite-knapp-leer:", "159-stapel-abschluss:");

            migrieren(schema);
            String nachher = wert("select string_agg(id || ':' || md5sum, ',' order by id) from "
                    + schema + ".databasechangelog where id in "
                    + "('158-stapel-seite-knapp-leer', '159-stapel-abschluss')");
            assertThat(nachher).isEqualTo(vorher);
            assertThat(wert("select count(*)::text from " + schema + ".databasechangelog where id in "
                    + "('157-luecke-begruendung', '165-vollstaendigkeit-identitaetsschluessel')")).isEqualTo("2");
            String schluessel = wert("select encode(geheimnis, 'hex') from " + schema
                    + ".vollstaendigkeit_identitaet_schluessel where id = 1");
            assertThat(schluessel).hasSize(64);
            migrieren(schema);
            assertThat(wert("select encode(geheimnis, 'hex') from " + schema
                    + ".vollstaendigkeit_identitaet_schluessel where id = 1")).isEqualTo(schluessel);
        } finally {
            ausfuehren("drop schema " + schema + " cascade");
        }
    }

    private VollstaendigkeitAbfrage.Antwort chat() {
        return CompletableFuture.supplyAsync(() -> kontext.mit(MANDANT, () -> abfrage.vollstaendigkeit(
                WerkzeugKontext.fuer(MANDANT, new Benutzer("test", Rolle.INHABER), null), 2003))).join();
    }

    private void migrieren(String schema) {
        MandantProvisionierungTestadapter.aufFrischemThread(() -> {
            mandantDatenbank.schemaMigrieren(schema);
            return null;
        });
    }

    private String geheimnis() throws Exception {
        return wert("select encode(geheimnis, 'hex') from " + SCHEMA
                + ".vollstaendigkeit_identitaet_schluessel where id = 1");
    }

    private String wert(String sql) throws Exception {
        try (Connection c = datenbank.getConnection(); Statement s = c.createStatement(); var r = s.executeQuery(sql)) {
            assertThat(r.next()).isTrue();
            return r.getString(1);
        }
    }

    private void ausfuehren(String sql) throws Exception {
        try (Connection c = datenbank.getConnection(); Statement s = c.createStatement()) {
            s.execute(sql);
        }
    }
}
