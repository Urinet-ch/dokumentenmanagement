package ch.urinet.archiv.sicherheit.adapter.out.persistence;

import ch.urinet.archiv.importe.application.quelle.QuellenBezug;
import ch.urinet.archiv.integration.application.mail.GmailLabelKonfigurationLeser;
import ch.urinet.archiv.integration.application.mail.MailEingang;
import ch.urinet.archiv.integration.application.mail.SammelpostfachEinrichten;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.adapter.in.kommando.DatenschluesselKommando;
import ch.urinet.archiv.sicherheit.adapter.out.krypto.Datenschluessel;
import ch.urinet.archiv.sicherheit.adapter.out.krypto.DatenschluesselVerschluesselung;
import ch.urinet.archiv.sicherheit.application.Verschluesselung;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.smallrye.config.PropertiesConfigSource;
import io.smallrye.config.SmallRyeConfigBuilder;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.Config;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@QuarkusTest
@TestProfile(DatenschluesselWechselTest.ZweiSchluessel.class)
@Tag("start-4")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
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
    @Inject DatenschluesselKommando kommando;
    @Inject Verschluesselung krypto;
    @Inject GmailLabelKonfigurationLeser gmail;
    @Inject Config config;

    @BeforeAll
    void mandantenAnlegen() {
        provisionierung.anlegen("rotation-a", null, null);
        provisionierung.anlegen("rotation-b", null, null);
    }

    @AfterEach
    void zugaengeEntfernen() throws Exception {
        try (Connection verbindung = datenquelle.getConnection()) {
            try (var loeschen = verbindung.createStatement()) {
                loeschen.executeUpdate("delete from public.sammelpostfach");
            }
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
        assertThat(wechsel.rotieren(a, false)).isEqualTo(ergebnis(1, 1, 3, 3));
        assertThat(mail(a)).isEqualTo(mailA);
        assertThat(wechsel.rotieren(a, true)).isEqualTo(ergebnis(1, 1, 3, 3));
        assertThat(mail(a)).isNotEqualTo(mailA);
        assertThat(mail(b)).isEqualTo(mailB);
        assertThat(wechsel.rotieren(a, true)).isEqualTo(ergebnis(1, 0, 3, 0));
        assertThat(wechsel.rotieren(b, true)).isEqualTo(ergebnis(1, 1, 3, 3));
        assertThat(krypto.entschluesseln(mail(a), MailEingang.bezug(a))).isEqualTo(KLARTEXT);
        assertThatThrownBy(() -> krypto.entschluesseln(mail(a), MailEingang.bezug(b)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(krypto.entschluesseln(quelle(a, "gmail-neu"),
                QuellenBezug.gmail(a.schema(), "gmail-neu", gmail.lesen(GMAIL)))).isEqualTo(KLARTEXT);
        assertThat(krypto.entschluesseln(quelle(a, "gmail-alt"),
                QuellenBezug.allgemein(a.schema(), "gmail-alt"))).isEqualTo(KLARTEXT);
        var nurNeu = nurAktuellerSchluessel();
        assertThat(nurNeu.entschluesseln(mail(a), MailEingang.bezug(a))).isEqualTo(KLARTEXT);
        assertThat(nurNeu.entschluesseln(quelle(a, "rotation-allgemein"),
                QuellenBezug.allgemein(a.schema(), "rotation-allgemein"))).isEqualTo(KLARTEXT);
        assertThat(nurNeu.entschluesseln(quelle(a, "gmail-alt"),
                QuellenBezug.allgemein(a.schema(), "gmail-alt"))).isEqualTo(KLARTEXT);
        assertThat(nurNeu.entschluesseln(quelle(a, "gmail-neu"),
                QuellenBezug.gmail(a.schema(), "gmail-neu", gmail.lesen(GMAIL)))).isEqualTo(KLARTEXT);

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
        assertThat(wechsel.rotieren(b, true)).isEqualTo(ergebnis(1, 0, 3, 0));
    }

    @Test
    void abgeschaltetesSammelpostfachWirdGeprueftUndNeuVerschluesselt() throws Exception {
        Datenschluessel alt = Datenschluessel.aus(config.getValue("archiv_data_key_vorher", String.class));
        byte[] vorher = alt.verschluesseln(KLARTEXT, SammelpostfachEinrichten.BEZUG);
        try (Connection verbindung = datenquelle.getConnection();
             PreparedStatement einfuegen = verbindung.prepareStatement(
                     "insert into public.sammelpostfach (id, host, port, benutzer, passwort_verschluesselt, aktiv)"
                             + " values (1, 'test.invalid', 1, 'synthetisch', ?, false)")) {
            einfuegen.setBytes(1, vorher);
            einfuegen.executeUpdate();
        }
        assertThat(wechsel.sammelpostfach(false)).isEqualTo(new DatenschluesselWechsel.Ergebnis(1, 1));
        assertThat(sammelpostfach()).isEqualTo(vorher);
        assertThat(wechsel.sammelpostfach(true)).isEqualTo(new DatenschluesselWechsel.Ergebnis(1, 1));
        assertThat(wechsel.sammelpostfach(true)).isEqualTo(new DatenschluesselWechsel.Ergebnis(1, 0));
        var nurNeu = nurAktuellerSchluessel();
        assertThat(nurNeu.entschluesseln(sammelpostfach(), SammelpostfachEinrichten.BEZUG)).isEqualTo(KLARTEXT);
    }

    @Test
    void datenbankfehlerRolltMandantenwechselZurueck() throws Exception {
        MandantCode mandant = new MandantCode("rotation-a");
        Datenschluessel alt = Datenschluessel.aus(config.getValue("archiv_data_key_vorher", String.class));
        vorbereiten(mandant, alt);
        try (Connection verbindung = datenquelle.getConnection();
             PreparedStatement einfuegen = verbindung.prepareStatement(
                     "insert into public.sammelpostfach (id, host, port, benutzer, passwort_verschluesselt, aktiv)"
                             + " values (1, 'test.invalid', 1, 'synthetisch', ?, false)")) {
            einfuegen.setBytes(1, alt.verschluesseln(KLARTEXT, SammelpostfachEinrichten.BEZUG));
            einfuegen.executeUpdate();
        }
        assertThat(wechsel.sammelpostfach(true)).isEqualTo(new DatenschluesselWechsel.Ergebnis(1, 1));
        byte[] mailVorher = mail(mandant);
        byte[] quelleVorher = quelle(mandant, "rotation-allgemein");
        try (Connection verbindung = datenquelle.getConnection(); var sql = verbindung.createStatement()) {
            sql.execute("create function " + mandant.schema() + ".rotation_test_fehler() returns trigger "
                    + "language plpgsql as $$ begin raise exception 'Test'; end $$");
            sql.execute("create trigger rotation_test_fehler before update on " + mandant.schema()
                    + ".quelle for each row execute function " + mandant.schema() + ".rotation_test_fehler()");
        }
        try {
            assertThatThrownBy(() -> wechsel.rotieren(mandant, true)).isInstanceOf(IllegalStateException.class);
            assertThat(mail(mandant)).isEqualTo(mailVorher);
            assertThat(quelle(mandant, "rotation-allgemein")).isEqualTo(quelleVorher);
            assertThat(krypto.entschluesseln(mail(mandant), MailEingang.bezug(mandant))).isEqualTo(KLARTEXT);
            assertThat(krypto.entschluesseln(quelle(mandant, "rotation-allgemein"),
                    QuellenBezug.allgemein(mandant.schema(), "rotation-allgemein"))).isEqualTo(KLARTEXT);
            assertThat(krypto.entschluesseln(quelle(mandant, "gmail-alt"),
                    QuellenBezug.allgemein(mandant.schema(), "gmail-alt"))).isEqualTo(KLARTEXT);
            assertThat(krypto.entschluesseln(quelle(mandant, "gmail-neu"),
                    QuellenBezug.gmail(mandant.schema(), "gmail-neu", gmail.lesen(GMAIL)))).isEqualTo(KLARTEXT);
            assertThat(nurAktuellerSchluessel().entschluesseln(sammelpostfach(),
                    SammelpostfachEinrichten.BEZUG)).isEqualTo(KLARTEXT);
        } finally {
            try (Connection verbindung = datenquelle.getConnection(); var sql = verbindung.createStatement()) {
                sql.execute("drop trigger rotation_test_fehler on " + mandant.schema() + ".quelle");
                sql.execute("drop function " + mandant.schema() + ".rotation_test_fehler()");
            }
        }
    }

    @Test
    void kommandoSetztNachAbbruchDasAbgeschlosseneSammelpostfachNichtZurueck() throws Exception {
        MandantCode mandant = new MandantCode("rotation-a");
        Datenschluessel alt = Datenschluessel.aus(config.getValue("archiv_data_key_vorher", String.class));
        vorbereiten(mandant, alt);
        byte[] mailVorher = mail(mandant);
        byte[] quelleVorher = quelle(mandant, "rotation-allgemein");
        try (Connection verbindung = datenquelle.getConnection();
             PreparedStatement einfuegen = verbindung.prepareStatement(
                     "insert into public.sammelpostfach (id, host, port, benutzer, passwort_verschluesselt, aktiv)"
                             + " values (1, 'test.invalid', 1, 'synthetisch', ?, false)");
             PreparedStatement aendern = verbindung.prepareStatement(
                     "update " + mandant.schema() + ".quelle set geheimnis = ? where code = 'rotation-allgemein'")) {
            einfuegen.setBytes(1, alt.verschluesseln(KLARTEXT, SammelpostfachEinrichten.BEZUG));
            einfuegen.executeUpdate();
            aendern.setBytes(1, new byte[32]);
            aendern.executeUpdate();
        }
        var ausgabe = new ByteArrayOutputStream();
        var fehler = new ByteArrayOutputStream();
        try (var aus = new PrintStream(ausgabe, true, StandardCharsets.UTF_8);
             var err = new PrintStream(fehler, true, StandardCharsets.UTF_8)) {
            assertThat(kommando.ausfuehren(List.of("neu-verschluesseln", "--ausfuehren"), aus, err))
                    .isEqualTo(3);
            assertThat(fehler.toString(StandardCharsets.UTF_8)).contains("Bereich Mandant");
            assertThat(nurAktuellerSchluessel().entschluesseln(sammelpostfach(),
                    SammelpostfachEinrichten.BEZUG)).isEqualTo(KLARTEXT);
            assertThat(mail(mandant)).isEqualTo(mailVorher);
            byte[] sammelpostfachNachAbbruch = sammelpostfach();
            try (Connection verbindung = datenquelle.getConnection();
                 PreparedStatement reparieren = verbindung.prepareStatement(
                         "update " + mandant.schema()
                                 + ".quelle set geheimnis = ? where code = 'rotation-allgemein'")) {
                reparieren.setBytes(1, quelleVorher);
                reparieren.executeUpdate();
            }
            assertThat(kommando.ausfuehren(List.of("neu-verschluesseln", "--ausfuehren"), aus, err))
                    .isZero();
            assertThat(sammelpostfach()).isEqualTo(sammelpostfachNachAbbruch);
            assertThat(nurAktuellerSchluessel().entschluesseln(mail(mandant), MailEingang.bezug(mandant)))
                    .isEqualTo(KLARTEXT);
        }
    }

    @Test
    void binaerspaltenSindVollstaendigInventarisiert() throws Exception {
        MandantCode mandant = new MandantCode("rotation-a");
        Set<String> spalten = new TreeSet<>();
        try (Connection verbindung = datenquelle.getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select case when table_schema = 'public' then 'public' else 'mandant' end"
                             + " || '.' || table_name || '.' || column_name from information_schema.columns"
                             + " where table_schema in ('public', ?) and data_type = 'bytea'")) {
            abfrage.setString(1, mandant.schema());
            try (ResultSet zeilen = abfrage.executeQuery()) {
                while (zeilen.next()) {
                    spalten.add(zeilen.getString(1));
                }
            }
        }
        assertThat(spalten).as("Neue Stellen auch in DatenschluesselWechsel aufnehmen")
                .containsExactlyInAnyOrderElementsOf(Set.of(
                "public.sammelpostfach.passwort_verschluesselt",
                "mandant.integration_mail.passwort_verschluesselt", "mandant.quelle.geheimnis",
                "public.benutzername_sperre.hash", "public.benutzername_sperre_status.pruefwert",
                "mandant.vollstaendigkeit_identitaet_schluessel.geheimnis"));
    }

    @Test
    void verschluesselndeSchreibstellenSindInventarisiert() throws Exception {
        var aufruf = Pattern.compile("(?:\\.\\s*verschluesseln\\s*\\(|::\\s*verschluesseln\\b)");
        Map<String, Integer> schreibstellen = new HashMap<>();
        try (var dateien = Files.walk(Path.of("src/main/java"))) {
            for (Path datei : dateien.filter(p -> p.toString().endsWith(".java")).toList()) {
                int anzahl = (int) aufruf.matcher(Files.readString(datei)).results().count();
                if (anzahl > 0) {
                    schreibstellen.merge(datei.getFileName().toString(), anzahl, Integer::sum);
                }
            }
        }
        assertThat(schreibstellen).as("Neue Stellen auch in DatenschluesselWechsel aufnehmen")
                .containsExactlyInAnyOrderEntriesOf(Map.of(
                "DatenschluesselVerschluesselung.java", 1,
                "MailEinrichten.java", 1,
                "SammelpostfachEinrichten.java", 1,
                "QuellenVerwaltung.java", 2));
    }

    private static DatenschluesselWechsel.MandantenErgebnis ergebnis(int mail, int mailNeu, int quelle, int quelleNeu) {
        return new DatenschluesselWechsel.MandantenErgebnis(
                new DatenschluesselWechsel.Ergebnis(mail, mailNeu),
                new DatenschluesselWechsel.Ergebnis(quelle, quelleNeu));
    }

    private DatenschluesselVerschluesselung nurAktuellerSchluessel() {
        return new DatenschluesselVerschluesselung(new SmallRyeConfigBuilder().withSources(
                new PropertiesConfigSource(Map.of("archiv_data_key", config.getValue("archiv_data_key", String.class)),
                        "Test", 300)).build(), false);
    }

    private byte[] sammelpostfach() throws Exception {
        return lesen("select passwort_verschluesselt from public.sammelpostfach where id = 1");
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
