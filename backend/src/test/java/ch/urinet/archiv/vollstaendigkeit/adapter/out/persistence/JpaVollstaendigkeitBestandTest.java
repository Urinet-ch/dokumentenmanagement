package ch.urinet.archiv.vollstaendigkeit.adapter.out.persistence;

import ch.urinet.archiv.ki.application.chat.WerkzeugFehler;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import ch.urinet.archiv.vollstaendigkeit.application.VollstaendigkeitBegruendungen;
import ch.urinet.archiv.vollstaendigkeit.application.VollstaendigkeitBestand;
import io.agroal.api.AgroalDataSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@QuarkusTest
class JpaVollstaendigkeitBestandTest {

    @Inject VollstaendigkeitBestand bestand;
    @Inject VollstaendigkeitBegruendungen begruendungen;
    @Inject MandantKontext kontext;
    @Inject MandantProvisionierung provisionierung;
    @Inject AgroalDataSource datenbank;

    @Test
    void begruendungenAnlegenUndZurueckziehenBleibtMandantengetrennt() throws Exception {
        for (String code : new String[] {"urinet", "vhf-gsk"}) {
            if (!imRegister(code)) {
                provisionierung.anlegen(code, null, null);
            }
        }
        var schluessel = new VollstaendigkeitBegruendungen.Schluessel("testregel", 2026,
                UUID.randomUUID().toString());
        try (ExecutorService thread = Executors.newSingleThreadExecutor()) {
            try {
                assertThat(in(thread, "urinet", () -> begruendungen.anlegen(schluessel, "Testgrund", "testbenutzer")))
                        .isTrue();
                assertThat(in(thread, "urinet", () -> begruendungen.anlegen(schluessel, "Anderer Grund", "testbenutzer")))
                        .isFalse();
                assertThat(in(thread, "vhf-gsk", () -> begruendungen.aktive(2026)))
                        .noneMatch(e -> e.schluessel().equals(schluessel));
                assertThat(in(thread, "vhf-gsk", () -> begruendungen.anlegen(schluessel, "Zweiter Grund", "testbenutzer")))
                        .isTrue();
                assertThat(in(thread, "urinet", () -> begruendungen.aktive(2026)))
                        .filteredOn(e -> e.schluessel().equals(schluessel))
                        .singleElement().satisfies(e -> {
                            assertThat(e.text()).isEqualTo("Testgrund");
                            assertThat(e.benutzer()).isEqualTo("testbenutzer");
                            assertThat(e.zeit()).isNotNull();
                        });
                assertThat(in(thread, "urinet", () -> begruendungen.zurueckziehen(schluessel))).isTrue();
                assertThat(in(thread, "urinet", () -> begruendungen.zurueckziehen(schluessel))).isFalse();
                assertThat(in(thread, "urinet", () -> begruendungen.aktive(2026)))
                        .noneMatch(e -> e.schluessel().equals(schluessel));
                assertThat(in(thread, "vhf-gsk", () -> begruendungen.aktive(2026)))
                        .anyMatch(e -> e.schluessel().equals(schluessel) && e.text().equals("Zweiter Grund"));
                assertThat(in(thread, "urinet", () -> begruendungen.anlegen(schluessel, "Neuer Grund", "testbenutzer")))
                        .isTrue();
            } finally {
                try (Connection verbindung = datenbank.getConnection()) {
                    for (String schema : new String[] {"m_urinet", "m_vhf_gsk"}) {
                        try (PreparedStatement p = verbindung.prepareStatement(
                                "delete from " + schema + ".luecke_begruendung where schluessel = ?")) {
                            p.setString(1, schluessel.luecke());
                            p.executeUpdate();
                        }
                    }
                }
            }
        }
    }

    @Test
    void begruendungenSindJeMandantGetrenntUndNurEinmalAktiv() throws Exception {
        for (String code : new String[] {"urinet", "vhf-gsk"}) {
            if (!imRegister(code)) {
                provisionierung.anlegen(code, null, null);
            }
        }
        String schluessel = UUID.randomUUID().toString();
        try (Connection verbindung = datenbank.getConnection()) {
            try {
                for (String schema : new String[] {"m_urinet", "m_vhf_gsk"}) {
                    try (PreparedStatement p = verbindung.prepareStatement(
                            "insert into " + schema + ".luecke_begruendung "
                                    + "(regel_code, geschaeftsjahr, schluessel, text, benutzer, zeit) "
                                    + "values ('testregel', 2026, ?, 'Testgrund', 'testbenutzer', "
                                    + "'2026-01-01 00:00:00+00')")) {
                        p.setString(1, schluessel);
                        p.executeUpdate();
                    }
                }
                try (PreparedStatement p = verbindung.prepareStatement(
                        "insert into m_urinet.luecke_begruendung "
                                + "(regel_code, geschaeftsjahr, schluessel, text, benutzer, zeit) "
                                + "values ('testregel', 2026, ?, 'Weiterer Grund', 'testbenutzer', "
                                + "'2026-01-02 00:00:00+00')")) {
                    p.setString(1, schluessel);
                    assertThatThrownBy(p::executeUpdate).isInstanceOf(SQLException.class);
                }
                try (PreparedStatement p = verbindung.prepareStatement(
                        "update m_urinet.luecke_begruendung set zurueckgezogen = '2026-01-03 00:00:00+00' "
                                + "where schluessel = ?")) {
                    p.setString(1, schluessel);
                    assertThat(p.executeUpdate()).isEqualTo(1);
                }
                try (PreparedStatement p = verbindung.prepareStatement(
                        "insert into m_urinet.luecke_begruendung "
                                + "(regel_code, geschaeftsjahr, schluessel, text, benutzer, zeit) "
                                + "values ('testregel', 2026, ?, 'Neuer Grund', 'testbenutzer', "
                                + "'2026-01-04 00:00:00+00')")) {
                    p.setString(1, schluessel);
                    assertThat(p.executeUpdate()).isEqualTo(1);
                }
                try (PreparedStatement p = verbindung.prepareStatement(
                        "select zurueckgezogen from m_vhf_gsk.luecke_begruendung where schluessel = ?")) {
                    p.setString(1, schluessel);
                    try (ResultSet zeile = p.executeQuery()) {
                        assertThat(zeile.next()).isTrue();
                        assertThat(zeile.getObject(1)).isNull();
                    }
                }
            } finally {
                for (String schema : new String[] {"m_urinet", "m_vhf_gsk"}) {
                    try (PreparedStatement p = verbindung.prepareStatement(
                            "delete from " + schema + ".luecke_begruendung where schluessel = ?")) {
                        p.setString(1, schluessel);
                        p.executeUpdate();
                    }
                }
            }
        }
    }

    @Test
    void zaehltBestandJeMandantUndBeruecksichtigtSicht() throws Exception {
        for (String code : new String[] {"urinet", "vhf-gsk"}) {
            if (!imRegister(code)) {
                provisionierung.anlegen(code, null, null);
            }
        }
        UUID quelle = UUID.randomUUID();
        UUID dokument = UUID.randomUUID();
        UUID stapel = UUID.randomUUID();
        String code = "test-" + quelle.toString().substring(0, 8);
        Sichtregel inhaber = Sichtregel.fuer(new Benutzer("test-inhaber", Rolle.INHABER));
        Sichtregel treuhaender = Sichtregel.fuer(new Benutzer("test-treuhand", Rolle.TREUHAENDER));
        Sichtregel mitarbeiter = Sichtregel.fuer(new Benutzer("test-mitarbeiter", Rolle.MITARBEITER));
        try (ExecutorService thread = Executors.newSingleThreadExecutor()) {
            var vorher = in(thread, "urinet", () -> bestand.lesen(inhaber));
            var vorherTreuhaender = in(thread, "urinet", () -> bestand.lesen(treuhaender));
            var andererMandant = in(thread, "vhf-gsk", () -> bestand.lesen(inhaber));
            try {
                try (Connection verbindung = datenbank.getConnection()) {
                    try (PreparedStatement p = verbindung.prepareStatement(
                            "insert into m_urinet.quelle (id, code, name, typ) values (?, ?, 'Test', 'ORDNER')")) {
                        p.setObject(1, quelle);
                        p.setString(2, code);
                        p.executeUpdate();
                    }
                    try (PreparedStatement p = verbindung.prepareStatement(
                            "insert into m_urinet.dokument (id, quelle, erstellt_von, status) "
                                    + "values (?, 'UPLOAD', 'test-erfasser', 'EINGANGSKORB')")) {
                        p.setObject(1, dokument);
                        p.executeUpdate();
                    }
                    try (PreparedStatement p = verbindung.prepareStatement(
                            "insert into m_urinet.stapel (id, profil, eingang, sha256, groesse, s3_schluessel, "
                                    + "status, empfangen) values (?, 'STAPEL', 'SFTP', ?, 1, 'test', "
                                    + "'ANGEHALTEN', now())")) {
                        p.setObject(1, stapel);
                        p.setString(2, stapel.toString().replace("-", "") + "0".repeat(32));
                        p.executeUpdate();
                    }
                }
                var nachher = in(thread, "urinet", () -> bestand.lesen(inhaber));
                assertThat(nachher.quellenOffen()).isEqualTo(vorher.quellenOffen() + 1);
                assertThat(nachher.eingangskorbSichtbar()).isEqualTo(vorher.eingangskorbSichtbar() + 1);
                assertThat(nachher.stapelAngehalten()).isEqualTo(vorher.stapelAngehalten() + 1);
                assertThat(nachher.geprueftUndErfuellt()).isFalse();
                assertThat(in(thread, "vhf-gsk", () -> bestand.lesen(inhaber))).isEqualTo(andererMandant);

                var eingeschraenkt = in(thread, "urinet", () -> bestand.lesen(treuhaender));
                assertThat(eingeschraenkt.eingangskorbSichtbar()).isEqualTo(vorherTreuhaender.eingangskorbSichtbar());
                assertThat(eingeschraenkt.eingangskorbVollstaendigEinsehbar()).isFalse();
                assertThat(eingeschraenkt.geprueftUndErfuellt()).isFalse();
                assertThatThrownBy(() -> in(thread, "urinet", () -> bestand.lesen(mitarbeiter)))
                        .hasRootCauseInstanceOf(WerkzeugFehler.class);

                for (String status : new String[] {"LAEUFT", "ABGESCHLOSSEN", "LAUFEND"}) {
                    statusSetzen("quelle", quelle, status);
                    long erwartet = vorher.quellenOffen() + ("LAEUFT".equals(status) ? 1 : 0);
                    assertThat(in(thread, "urinet", () -> bestand.lesen(inhaber)).quellenOffen())
                            .as("Quellenstatus %s", status).isEqualTo(erwartet);
                }
                for (String status : new String[] {"FEHLER", "ARCHIVIERUNG_FEHLER", "VERWORFEN"}) {
                    statusSetzen("dokument", dokument, status);
                    long erwartet = vorher.eingangskorbSichtbar() + ("VERWORFEN".equals(status) ? 0 : 1);
                    assertThat(in(thread, "urinet", () -> bestand.lesen(inhaber)).eingangskorbSichtbar())
                            .as("Dokumentstatus %s", status).isEqualTo(erwartet);
                }
                statusSetzen("stapel", stapel, "ABGESCHLOSSEN");
                assertThat(in(thread, "urinet", () -> bestand.lesen(inhaber)).stapelAngehalten())
                        .isEqualTo(vorher.stapelAngehalten());
            } finally {
                try (Connection verbindung = datenbank.getConnection()) {
                    for (String tabelle : new String[] {"stapel", "dokument", "quelle"}) {
                        UUID id = switch (tabelle) {
                            case "stapel" -> stapel;
                            case "dokument" -> dokument;
                            default -> quelle;
                        };
                        try (PreparedStatement p = verbindung.prepareStatement(
                                "delete from m_urinet." + tabelle + " where id = ?")) {
                            p.setObject(1, id);
                            p.executeUpdate();
                        }
                    }
                }
            }
        }
    }

    private <T> T in(ExecutorService thread, String mandant, Callable<T> arbeit) throws Exception {
        return thread.submit(() -> kontext.mit(new MandantCode(mandant),
                () -> QuarkusTransaction.requiringNew().call(arbeit))).get(30, TimeUnit.SECONDS);
    }

    private boolean imRegister(String code) throws Exception {
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement("select 1 from public.mandant where code = ?")) {
            abfrage.setString(1, code);
            try (ResultSet zeile = abfrage.executeQuery()) {
                return zeile.next();
            }
        }
    }

    private void statusSetzen(String tabelle, UUID id, String status) throws Exception {
        String zusatz = tabelle.equals("stapel") && status.equals("ABGESCHLOSSEN")
                ? ", archiv_schluessel = 'archiv/test', archiv_version = 'test', "
                        + "abgeschlossen = now(), gesetzliche_pflicht = false"
                : "";
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement update = verbindung.prepareStatement(
                     "update m_urinet." + tabelle + " set status = ?" + zusatz + " where id = ?")) {
            update.setString(1, status);
            update.setObject(2, id);
            assertThat(update.executeUpdate()).isEqualTo(1);
        }
    }
}
