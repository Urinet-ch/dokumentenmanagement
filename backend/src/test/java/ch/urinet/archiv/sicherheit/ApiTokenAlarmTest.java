package ch.urinet.archiv.sicherheit;

import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.application.MandantDatenbank;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.gemeinsam.LogMitschnitt;
import ch.urinet.archiv.protokoll.adapter.out.persistence.JdbcZugriffProtokoll;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.protokoll.domain.ProtokollDetails;
import ch.urinet.archiv.protokoll.domain.ZugriffEintrag;
import ch.urinet.archiv.sicherheit.application.ApiTokenAlarm;
import ch.urinet.archiv.sicherheit.application.ApiClientRegister;
import ch.urinet.archiv.sicherheit.application.ApiTokenVerwaltung;
import ch.urinet.archiv.sicherheit.adapter.out.persistence.JdbcApiTokenAlarm;
import ch.urinet.archiv.sicherheit.domain.ApiClient;
import ch.urinet.archiv.sicherheit.domain.ApiTokenScope;
import ch.urinet.archiv.verarbeitung.application.AbgleichAlarmQuelle;
import ch.urinet.archiv.verarbeitung.application.AlarmSpeicher;
import ch.urinet.archiv.verarbeitung.application.Ueberwachung;
import ch.urinet.archiv.verarbeitung.domain.Befund;
import io.agroal.api.AgroalDataSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import jakarta.enterprise.inject.Instance;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@QuarkusTest
class ApiTokenAlarmTest {
    private static final MandantCode URINET = new MandantCode("urinet");
    private static final MandantCode VHF = new MandantCode("vhf-gsk");
    private static final MandantCode OHNE_EMPFAENGER = new MandantCode("tokenalarm-probe");
    private static final Instant ZEIT = Instant.parse("2026-06-10T12:00:00Z");

    @Inject MandantProvisionierung provisionierung;
    @Inject MandantDatenbank mandantDatenbank;
    @Inject MandantKontext kontext;
    @Inject ApiTokenAlarm alarm;
    @Inject ApiTokenVerwaltung verwaltung;
    @Inject ApiClientRegister register;
    @Inject JdbcZugriffProtokoll protokoll;
    @Inject AbgleichAlarmQuelle quelle;
    @Inject AlarmSpeicher speicher;
    @Inject Ueberwachung ueberwachung;
    @Inject AgroalDataSource datenquelle;
    @Inject Instance<AgroalDataSource> datenquellen;

    @Test
    void nachCommitImTaktZustellenUndWiederholungenEntprellen() throws Exception {
        vorbereiten(URINET);
        vorbereiten(VHF);
        String id = UUID.randomUUID().toString();
        try {
            QuarkusTransaction.requiringNew().run(() -> alarm.vormerken(client(URINET, id),
                    Optional.of("benutzer-synthetisch"), ZEIT));
            assertThat(gemeldet(URINET, id)).isEmpty();
            assertThat(anzahl(VHF, id)).isZero();
            Befund befund = quelle.offene(URINET).stream()
                    .filter(b -> b.quelle() == Befund.Quelle.APITOKEN && b.token().id().equals(id))
                    .findFirst().orElseThrow();
            assertThat(befund.token().benutzer()).isEqualTo("benutzer-synthetisch");
            ueberwachung.pruefen();
            Instant gemeldet = gemeldet(URINET, id).orElseThrow();
            ueberwachung.pruefen();
            assertThat(gemeldet(URINET, id)).contains(gemeldet);
            assertThat(speicher.beanspruchen(URINET, befund)).isEmpty();
        } finally {
            entfernen(URINET, id);
        }
    }

    @Test
    void fehlendeTokenDetailsBlockierenWeitereAlarmeNicht() throws Exception {
        vorbereiten(URINET);
        String id = UUID.randomUUID().toString();
        String fehlerhaft = "apitoken:" + UUID.randomUUID() + ":TOKEN_AUSGESTELLT_GEAENDERT";
        try {
            try (Connection c = datenquelle.getConnection();
                 PreparedStatement p = c.prepareStatement("insert into " + URINET.schema()
                         + ".alarm (schluessel, erstmals) values (?, ?)")) {
                p.setString(1, fehlerhaft);
                p.setObject(2, ZEIT.atOffset(java.time.ZoneOffset.UTC));
                p.executeUpdate();
            }

            QuarkusTransaction.requiringNew().run(() -> alarm.vormerken(client(URINET, id),
                    Optional.of("benutzer-synthetisch"), ZEIT));
            try (LogMitschnitt log = LogMitschnitt.starten()) {
                var ersteAbfrage = quelle.offene(URINET);
                assertThat(ersteAbfrage).anySatisfy(b -> {
                    assertThat(b.quelle()).isEqualTo(Befund.Quelle.APITOKEN);
                    assertThat(b.token().id()).isEqualTo(id);
                }).noneMatch(b -> b.schluessel().equals(fehlerhaft));
                assertThat(erledigt(URINET, fehlerhaft)).isPresent();
                assertThat(log.volltext()).contains("API-Token-Alarm ohne Detailzeile");

                var zweiteAbfrage = quelle.offene(URINET);
                assertThat(zweiteAbfrage).anySatisfy(b -> {
                    assertThat(b.quelle()).isEqualTo(Befund.Quelle.APITOKEN);
                    assertThat(b.token().id()).isEqualTo(id);
                }).noneMatch(b -> b.schluessel().equals(fehlerhaft));
                assertThat(log.volltext().indexOf("API-Token-Alarm ohne Detailzeile"))
                        .isEqualTo(log.volltext().lastIndexOf("API-Token-Alarm ohne Detailzeile"));
            }
        } finally {
            entfernen(URINET, id);
            try (Connection c = datenquelle.getConnection();
                 PreparedStatement p = c.prepareStatement("delete from " + URINET.schema()
                         + ".alarm where schluessel = ?")) {
                p.setString(1, fehlerhaft);
                p.executeUpdate();
            }
        }
    }

    @Test
    void leseabrufSchwelleFunktioniertAuchOhneBisherigeAlarmzeile() throws Exception {
        vorbereiten(URINET);
        ApiTokenVerwaltung.Erstellt erstellt = verwaltung.erstellen(URINET.wert(), "Probe", "lesen",
                Optional.of(LocalDate.now(ZoneId.of("Europe/Zurich")).plusDays(1)), Optional.empty(),
                Optional.of("benutzer-synthetisch"));
        String id = erstellt.client().id();
        try {
            entfernen(URINET, id);
            assertThat(anzahl(URINET, id)).isZero();
            assertThat(apiClientAlarmDetails(id)).isZero();

            CompletableFuture.runAsync(() -> kontext.mit(URINET, () -> {
                for (int i = 0; i < 5; i++) {
                    ZugriffEintrag eintrag = new ZugriffEintrag(Optional.of("token:" + id), Optional.empty(),
                            ProtokollAktion.HERUNTERLADEN, Optional.of(UUID.randomUUID()), Optional.empty(),
                            ProtokollDetails.KEINE);
                    QuarkusTransaction.requiringNew().run(() -> protokoll.schreiben(URINET, eintrag));
                }
            })).join();

            assertThat(apiClientAlarmDetails(id)).isEqualTo(1);
            assertThat(quelle.offene(URINET)).anySatisfy(befund -> {
                assertThat(befund.quelle()).isEqualTo(Befund.Quelle.APITOKEN);
                assertThat(befund.status()).isEqualTo(Befund.LESEABRUF_SCHWELLE_ERREICHT);
                assertThat(befund.token().id()).isEqualTo(id);
                assertThat(befund.token().benutzer()).isEmpty();
                assertThat(befund.token().ip()).isEmpty();
            });

            assertThat(ueberwachung.pruefen()).isPositive();
            assertThat(abrufhinweisGemeldet(URINET, id)).isTrue();
        } finally {
            entfernen(URINET, id);
            try (Connection c = datenquelle.getConnection();
                 PreparedStatement p = c.prepareStatement("delete from public.api_client where id = ?")) {
                p.setString(1, id);
                p.executeUpdate();
            }
        }
    }

    @Test
    void quelladresseBleibtFuerDieSpaetereZustellungErhalten() throws Exception {
        vorbereiten(URINET);
        String id = UUID.randomUUID().toString();
        try {
            ApiTokenAlarm vormerkung = new JdbcApiTokenAlarm(datenquellen, () -> Optional.of("192.0.2.1"));
            QuarkusTransaction.requiringNew().run(() -> vormerkung.vormerken(client(URINET, id),
                    Optional.of("benutzer-synthetisch"), ZEIT));
            assertThat(quelle.offene(URINET)).filteredOn(b ->
                    b.quelle() == Befund.Quelle.APITOKEN && b.token().id().equals(id))
                    .singleElement().satisfies(b -> assertThat(b.token().ip()).contains("192.0.2.1"));
        } finally {
            entfernen(URINET, id);
        }
    }

    @Test
    void rollbackVerwirftAlarmUndFehlgeschlagenerVersandBleibtWiederholbar() throws Exception {
        mandantDatenbank.schemaAnlegen(OHNE_EMPFAENGER.schema());
        String id = UUID.randomUUID().toString();
        try {
            assertThatThrownBy(() -> QuarkusTransaction.requiringNew().run(() -> {
                alarm.vormerken(client(OHNE_EMPFAENGER, id), Optional.of("benutzer-synthetisch"), ZEIT);
                throw new IllegalStateException("synthetischer Rollback");
            })).isInstanceOf(IllegalStateException.class);
            assertThat(anzahl(OHNE_EMPFAENGER, id)).isZero();
            QuarkusTransaction.requiringNew().run(() -> alarm.vormerken(client(OHNE_EMPFAENGER, id),
                    Optional.of("benutzer-synthetisch"), ZEIT));
            Befund offen = quelle.offene(OHNE_EMPFAENGER).stream()
                    .filter(b -> b.quelle() == Befund.Quelle.APITOKEN && b.token().id().equals(id))
                    .findFirst().orElseThrow();
            Instant anspruch = speicher.beanspruchen(OHNE_EMPFAENGER, offen).orElseThrow();
            assertThat(speicher.beanspruchen(OHNE_EMPFAENGER, offen)).isEmpty();
            speicher.freigeben(OHNE_EMPFAENGER, offen, anspruch);
            assertThat(speicher.beanspruchen(OHNE_EMPFAENGER, offen)).isPresent();
        } finally {
            entfernen(OHNE_EMPFAENGER, id);
        }
    }

    @Test
    void rollbackDerAusstellungVerwirftTokenUndAlarm() throws Exception {
        vorbereiten(URINET);
        AtomicReference<String> id = new AtomicReference<>();
        assertThatThrownBy(() -> QuarkusTransaction.requiringNew().run(() -> {
            id.set(verwaltung.erstellen(URINET.wert(), "Probe", "import").client().id());
            throw new IllegalStateException("synthetischer Rollback");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(register.finden(id.get())).isEmpty();
        assertThat(anzahl(URINET, id.get())).isZero();
    }

    @Test
    void gleichzeitigeGleicheAblaufaenderungenErzeugenNurEinenAlarm() throws Exception {
        vorbereiten(URINET);
        String id = verwaltung.erstellen(URINET.wert(), "Probe", "import").client().id();
        LocalDate ablauf = LocalDate.now(ZoneId.of("Europe/Zurich")).plusDays(1);
        CountDownLatch start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var erste = pool.submit(() -> {
                start.await();
                kontext.mit(URINET, () ->
                        verwaltung.gueltigBisSetzen(URINET, id, ablauf, Optional.of("benutzer-synthetisch")));
                return null;
            });
            var zweite = pool.submit(() -> {
                start.await();
                kontext.mit(URINET, () ->
                        verwaltung.gueltigBisSetzen(URINET, id, ablauf, Optional.of("benutzer-synthetisch")));
                return null;
            });
            start.countDown();
            erste.get(30, TimeUnit.SECONDS);
            zweite.get(30, TimeUnit.SECONDS);
            assertThat(anzahl(URINET, id)).isEqualTo(2);
        } finally {
            entfernen(URINET, id);
            try (Connection c = datenquelle.getConnection();
                 PreparedStatement p = c.prepareStatement("delete from public.api_client where id = ?")) {
                p.setString(1, id);
                p.executeUpdate();
            }
        }
    }

    private static ApiClient client(MandantCode mandant, String id) {
        return new ApiClient(id, mandant.wert(), "Probe", ApiTokenScope.IMPORT, true, ZEIT, Optional.empty());
    }

    private void vorbereiten(MandantCode mandant) throws Exception {
        try (Connection c = datenquelle.getConnection();
             PreparedStatement p = c.prepareStatement("select 1 from public.mandant where code = ?")) {
            p.setString(1, mandant.wert());
            try (ResultSet r = p.executeQuery()) {
                if (!r.next()) {
                    provisionierung.anlegen(mandant.wert(), null, null);
                }
            }
        }
    }

    private int anzahl(MandantCode mandant, String id) throws Exception {
        try (Connection c = datenquelle.getConnection();
             PreparedStatement p = c.prepareStatement("select count(*) from " + mandant.schema()
                     + ".api_token_alarm where token_id = ?")) {
            p.setString(1, id);
            try (ResultSet r = p.executeQuery()) {
                r.next();
                return r.getInt(1);
            }
        }
    }

    private int apiClientAlarmDetails(String id) throws Exception {
        try (Connection c = datenquelle.getConnection();
             PreparedStatement p = c.prepareStatement("select count(*) from " + URINET.schema()
                     + ".api_token_alarm where token_id = ?")) {
            p.setString(1, id);
            try (ResultSet r = p.executeQuery()) {
                r.next();
                return r.getInt(1);
            }
        }
    }

    private boolean abrufhinweisGemeldet(MandantCode mandant, String id) throws Exception {
        try (Connection c = datenquelle.getConnection();
             PreparedStatement p = c.prepareStatement("select exists (select 1 from " + mandant.schema()
                     + ".alarm a join " + mandant.schema()
                     + ".api_token_alarm t on t.schluessel = a.schluessel "
                     + "where t.token_id = ? and a.schluessel like 'apitoken:%:LESEABRUF_SCHWELLE_ERREICHT' "
                     + "and a.gemeldet is not null)")) {
            p.setString(1, id);
            try (ResultSet r = p.executeQuery()) {
                r.next();
                return r.getBoolean(1);
            }
        }
    }

    private Optional<Instant> gemeldet(MandantCode mandant, String id) throws Exception {
        try (Connection c = datenquelle.getConnection();
             PreparedStatement p = c.prepareStatement("select a.gemeldet from " + mandant.schema()
                     + ".alarm a join " + mandant.schema()
                     + ".api_token_alarm t on t.schluessel = a.schluessel where t.token_id = ?")) {
            p.setString(1, id);
            try (ResultSet r = p.executeQuery()) {
                return r.next() ? Optional.ofNullable(r.getObject(1, java.time.OffsetDateTime.class))
                        .map(java.time.OffsetDateTime::toInstant) : Optional.empty();
            }
        }
    }

    private Optional<Instant> erledigt(MandantCode mandant, String schluessel) throws Exception {
        try (Connection c = datenquelle.getConnection();
             PreparedStatement p = c.prepareStatement("select erledigt from " + mandant.schema()
                     + ".alarm where schluessel = ?")) {
            p.setString(1, schluessel);
            try (ResultSet r = p.executeQuery()) {
                return r.next() ? Optional.ofNullable(r.getObject(1, java.time.OffsetDateTime.class))
                        .map(java.time.OffsetDateTime::toInstant) : Optional.empty();
            }
        }
    }

    private void entfernen(MandantCode mandant, String id) throws Exception {
        try (Connection c = datenquelle.getConnection();
             PreparedStatement p = c.prepareStatement("delete from " + mandant.schema()
                     + ".alarm where schluessel in (select schluessel from " + mandant.schema()
                     + ".api_token_alarm where token_id = ?)")) {
            p.setString(1, id);
            p.executeUpdate();
        }
    }
}
