package ch.urinet.archiv.benutzer;

import ch.urinet.archiv.benutzer.application.DienstkontoAlarm;
import ch.urinet.archiv.benutzer.adapter.out.persistence.JdbcDienstkontoAlarm;
import ch.urinet.archiv.gemeinsam.LogMitschnitt;
import ch.urinet.archiv.gemeinsam.adapter.in.job.TaktThread;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.AbgleichAlarmQuelle;
import ch.urinet.archiv.verarbeitung.application.AlarmSpeicher;
import ch.urinet.archiv.verarbeitung.domain.Befund;
import io.agroal.api.AgroalDataSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@QuarkusTest
class JdbcDienstkontoAlarmTest {
    private static final MandantCode URINET = new MandantCode("urinet");
    private static final MandantCode VHF = new MandantCode("vhf-gsk");

    @Inject MandantProvisionierung provisionierung;
    @Inject MandantKontext kontext;
    @Inject DienstkontoAlarm alarm;
    @Inject AbgleichAlarmQuelle quelle;
    @Inject AgroalDataSource datenquelle;
    @Inject AlarmSpeicher speicher;
    @Inject ch.urinet.archiv.mandant.application.MandantRegister register;

    @Test
    void wiederholteAblehnungenErgebenBisZurErledigungGenauEineMail() throws Exception {
        vorbereiten(URINET);
        vorbereiten(VHF);
        int mails = 0;
        for (int takt = 0; takt < 4; takt++) {
            TaktThread.ausfuehren("dienstkonto-takt", () -> alarm.vormerken(401));
            mails += zustellen(URINET);
        }
        assertThat(mails).as("vier Takte mit 401").isEqualTo(1);
        register.aktive().forEach(mandant -> zustellen(mandant.code())); // realmweit vorgemerkt

        assertThat(alarm.erledigen()).as("nichts wartet mehr auf den Versand").isFalse();
        TaktThread.ausfuehren("dienstkonto-takt", () -> alarm.vormerken(401));
        assertThat(zustellen(URINET)).as("innerhalb einer Stunde nach der Erledigung gedämpft").isZero();

        try (Connection verbindung = datenquelle.getConnection();
             PreparedStatement aendern = verbindung.prepareStatement("update " + URINET.schema() + ".alarm "
                     + "set erledigt = clock_timestamp() - interval '2 hours' where schluessel = ?")) {
            aendern.setString(1, "verwaltungsalarm:dienstkonto:DIENSTKONTO_UNAUTORISIERT");
            aendern.executeUpdate();
        }
        TaktThread.ausfuehren("dienstkonto-takt", () -> alarm.vormerken(401));
        assertThat(zustellen(URINET)).as("neue Ablehnung nach der Erledigung").isEqualTo(1);
    }

    @Test
    void erledigenWartetAufNochNichtVersandteAlarme() throws Exception {
        vorbereiten(URINET);
        vorbereiten(VHF);
        TaktThread.ausfuehren("dienstkonto-takt", () -> alarm.vormerken(403));
        assertThat(alarm.erledigen()).isTrue();
        assertThat(schluessel(URINET)).contains("verwaltungsalarm:dienstkonto:DIENSTKONTO_VERBOTEN");
        assertThat(zustellen(URINET)).isEqualTo(1);
        register.aktive().forEach(mandant -> zustellen(mandant.code()));
        assertThat(alarm.erledigen()).isFalse();
    }

    /** Ein Überwachungstakt für die Dienstkonto-Alarme: beanspruchen, «zustellen», bestätigen. */
    private int zustellen(MandantCode mandant) {
        int zugestellt = 0;
        for (Befund befund : quelle.offene(mandant)) {
            if (!Befund.DIENSTKONTO.equals(befund.gegenstand())) {
                continue;
            }
            var anspruch = speicher.beanspruchen(mandant, befund);
            if (anspruch.isPresent()) {
                speicher.bestaetigen(mandant, befund, anspruch.get());
                zugestellt++;
            }
        }
        return zugestellt;
    }

    @Test
    void mandantenalarmBleibtAuchBeiRollbackUndIstIsoliert() throws Exception {
        vorbereiten(URINET);
        vorbereiten(VHF);
        Set<String> vorherUrinet = schluessel(URINET);
        Set<String> vorherVhf = schluessel(VHF);

        assertThatThrownBy(() -> TaktThread.ausfuehren("dienstkonto-test", () -> kontext.mit(URINET,
                () -> QuarkusTransaction.requiringNew().run(() -> {
                    alarm.vormerken(401);
                    throw new IllegalStateException("synthetischer Rollback");
                })))).isInstanceOf(IllegalStateException.class);

        assertThat(schluessel(URINET)).filteredOn(s -> !vorherUrinet.contains(s))
                .singleElement().asString().endsWith(":DIENSTKONTO_UNAUTORISIERT");
        assertThat(schluessel(VHF)).isEqualTo(vorherVhf);
    }

    @Test
    void realmweiterFehlerWirdFuerAlleAktivenMandantenVorgemerkt() throws Exception {
        vorbereiten(URINET);
        vorbereiten(VHF);
        Set<String> vorherUrinet = schluessel(URINET);
        Set<String> vorherVhf = schluessel(VHF);

        TaktThread.ausfuehren("dienstkonto-realm-test", () -> alarm.vormerken(403));

        Set<String> neuUrinet = schluessel(URINET).stream().filter(s -> !vorherUrinet.contains(s))
                .collect(Collectors.toSet());
        Set<String> neuVhf = schluessel(VHF).stream().filter(s -> !vorherVhf.contains(s))
                .collect(Collectors.toSet());
        assertThat(neuUrinet).singleElement().asString().endsWith(":DIENSTKONTO_VERBOTEN");
        assertThat(neuVhf).isEqualTo(neuUrinet);
    }

    @Test
    void nurLesendesKommandoProtokolliertDienstkontoKategorieOhneWeitereDetails() throws Exception {
        JdbcDienstkontoAlarm kommando = new JdbcDienstkontoAlarm(null, null, null, true, "kommando");

        try (LogMitschnitt log = LogMitschnitt.starten()) {
            kommando.vormerken(401);
            kommando.vormerken(403);

            assertThat(log.eintraege()).filteredOn(e -> JdbcDienstkontoAlarm.class.getName()
                    .equals(e.getLoggerName())).map(log::nachricht).containsExactly(
                            "Dienstkonto-Alarm im Nur-Lesen-Kommando nicht vorgemerkt "
                                    + "(Kategorie: DIENSTKONTO_UNAUTORISIERT)",
                            "Dienstkonto-Alarm im Nur-Lesen-Kommando nicht vorgemerkt "
                                    + "(Kategorie: DIENSTKONTO_VERBOTEN)");
        }
    }

    private Set<String> schluessel(MandantCode mandant) {
        return quelle.offene(mandant).stream().map(Befund::schluessel).collect(Collectors.toSet());
    }

    private void vorbereiten(MandantCode code) throws Exception {
        try (Connection verbindung = datenquelle.getConnection();
             PreparedStatement pruefen = verbindung.prepareStatement("select 1 from public.mandant where code = ?")) {
            pruefen.setString(1, code.wert());
            try (ResultSet zeile = pruefen.executeQuery()) {
                if (zeile.next()) {
                    try (PreparedStatement loeschen = verbindung.prepareStatement("delete from " + code.schema()
                            + ".alarm where starts_with(schluessel, 'verwaltungsalarm:dienstkonto:')")) {
                        loeschen.executeUpdate();
                    }
                }
            }
        }
        try (Connection verbindung = datenquelle.getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement("select 1 from public.mandant where code = ?")) {
            abfrage.setString(1, code.wert());
            try (ResultSet zeile = abfrage.executeQuery()) {
                if (!zeile.next()) {
                    provisionierung.anlegen(code.wert(), null, null);
                }
            }
        }
    }

}
