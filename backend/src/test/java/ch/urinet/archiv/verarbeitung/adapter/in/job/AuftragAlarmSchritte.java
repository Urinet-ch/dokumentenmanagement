package ch.urinet.archiv.verarbeitung.adapter.in.job;

import ch.urinet.archiv.mandant.application.MandantRegister;
import ch.urinet.archiv.mandant.domain.Mandant;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.AuftragTestHilfe;
import ch.urinet.archiv.verarbeitung.adapter.out.mail.MailAuftragAlarm;
import ch.urinet.archiv.verarbeitung.adapter.in.kommando.AlarmTestKommando;
import ch.urinet.archiv.verarbeitung.application.AuftragAlarmSpeicher;
import ch.urinet.archiv.verarbeitung.application.AuftragAlarmUeberwachung;
import ch.urinet.archiv.verarbeitung.domain.AuftragFehler;
import ch.urinet.archiv.verarbeitung.domain.AuftragTyp;
import io.agroal.api.AgroalDataSource;
import io.cucumber.java.After;
import io.cucumber.java.de.Angenommen;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Wenn;
import io.quarkus.mailer.Mail;
import io.smallrye.config.SmallRyeConfigBuilder;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

public class AuftragAlarmSchritte {
    private static final List<String> MANDANTEN = List.of("urinet", "vhf-gsk");

    @Inject AuftragTestHilfe hilfe;
    @Inject AuftragAlarmSpeicher speicher;
    @Inject MandantRegister register;
    @Inject Instance<AgroalDataSource> datenbank;

    private final Map<String, List<Long>> ids = new LinkedHashMap<>();
    private final List<Long> alteIds = new ArrayList<>();
    private final Map<String, List<Mail>> mails = new LinkedHashMap<>();
    private final Map<String, Optional<OffsetDateTime>> alteTakte = new HashMap<>();
    private final List<Long> vorherOffen = new ArrayList<>();
    private String fehlerBei;
    private AuftragAlarmUeberwachung ueberwachung;
    private final AtomicInteger paralleleSendungen = new AtomicInteger();
    private AlarmTestKommando testKommando;
    private String testMandant;
    private int testErgebnis;
    private List<Long> testBestaende;
    private final List<Mail> testMails = new ArrayList<>();
    private final ByteArrayOutputStream testAusgabe = new ByteArrayOutputStream();
    private final ByteArrayOutputStream testFehler = new ByteArrayOutputStream();

    @Angenommen("^ein Testalarm ist für den Fall «(.+)» vorbereitet$")
    public void testalarmVorbereiten(String fall) throws Exception {
        hilfe.vorbereiten();
        testMandant = fall.equals("Mandant inaktiv") ? "unbekannt" : "urinet";
        SmallRyeConfigBuilder config = new SmallRyeConfigBuilder();
        if (!fall.equals("Empfänger fehlt")) {
            config.withDefaultValue("archiv.benachrichtigung.empfaenger." + testMandant, "test@example.invalid");
        }
        if (!fall.equals("Passwort fehlt")) {
            config.withDefaultValue("quarkus.mailer.password", "synthetisch");
        }
        var einstellungen = config.build();
        MailAuftragAlarm mail = new MailAuftragAlarm(nachrichten -> {
            if (fall.equals("Versandfehler")) {
                throw new IllegalStateException("test@example.invalid synthetisch");
            }
            testMails.addAll(List.of(nachrichten));
        }, einstellungen);
        testKommando = new AlarmTestKommando(register, mail, einstellungen);
        testBestaende = bestaende();
    }

    @Wenn("das Testalarm-Kommando ausgeführt wird")
    public void testalarmAusfuehren() {
        testErgebnis = testKommando.ausfuehren(List.of("testen", testMandant),
                new PrintStream(testAusgabe), new PrintStream(testFehler));
    }

    @Dann("endet das Testalarm-Kommando mit Code {int}")
    public void testalarmErgebnis(int code) {
        assertThat(testErgebnis).isEqualTo(code);
        assertThat(testAusgabe.toString() + testFehler).doesNotContain("test@example.invalid", "synthetisch");
        if (code == 0) {
            assertThat(testMails).singleElement().satisfies(mail -> {
                assertThat(mail.getSubject()).isEqualTo("Testalarm Auftragsüberwachung");
                assertThat(mail.getText()).contains("Zeitpunkt:", "Mandant: urinet").doesNotContain("Auftrag:");
                assertThat(mail.getTo()).containsExactly("test@example.invalid");
            });
        } else {
            assertThat(testMails).isEmpty();
        }
    }

    @Dann("Aufträge und Alarmspeicher sind unverändert")
    public void testalarmOhneNebenwirkungen() throws SQLException {
        assertThat(bestaende()).isEqualTo(testBestaende);
    }

    private List<Long> bestaende() throws SQLException {
        List<Long> zahlen = new ArrayList<>();
        try (Connection c = datenbank.get().getConnection()) {
            for (String tabelle : List.of("auftrag", "auftrag_alarm", "auftrag_alarm_takt")) {
                try (PreparedStatement q = c.prepareStatement("select count(*) from public." + tabelle);
                     ResultSet rs = q.executeQuery()) {
                    rs.next();
                    zahlen.add(rs.getLong(1));
                }
            }
        }
        return zahlen;
    }

    @Angenommen("die Auftragsalarme sind für beide Mandanten vorbereitet")
    public void vorbereiten() throws Exception {
        hilfe.vorbereiten();
        SmallRyeConfigBuilder config = new SmallRyeConfigBuilder();
        for (String code : MANDANTEN) {
            ids.put(code, new ArrayList<>());
            mails.put(code, new ArrayList<>());
            config.withDefaultValue("archiv.benachrichtigung.empfaenger." + code, code + "@example.invalid");
            try (Connection c = datenbank.get().getConnection();
                 PreparedStatement q = c.prepareStatement(
                         "select zuletzt_gemeldet from public.auftrag_alarm_takt where mandant = ?")) {
                q.setString(1, code);
                try (ResultSet rs = q.executeQuery()) {
                    if (rs.next()) {
                        alteTakte.put(code, Optional.ofNullable(rs.getObject(1, OffsetDateTime.class)));
                    }
                }
            }
            ausfuehren("delete from public.auftrag_alarm_takt where mandant = ?", code);
            try (Connection c = datenbank.get().getConnection();
                 PreparedStatement q = c.prepareStatement("update public.auftrag_alarm set gemeldet = clock_timestamp() "
                         + "where mandant = ? and gemeldet is null returning id")) {
                q.setString(1, code);
                try (ResultSet rs = q.executeQuery()) {
                    while (rs.next()) {
                        vorherOffen.add(rs.getLong(1));
                    }
                }
            }
        }
        MailAuftragAlarm versand = new MailAuftragAlarm(nachrichten -> {
            for (Mail mail : nachrichten) {
                String code = mail.getTo().getFirst().split("@")[0];
                if (code.equals(fehlerBei)) {
                    fehlerBei = null;
                    throw new IllegalStateException("Versand fehlgeschlagen");
                }
                mails.get(code).add(mail);
            }
        }, config.build());
        MandantRegister zwei = new MandantRegister() {
            @Override public boolean existiert(MandantCode code) { return register.existiert(code); }
            @Override public void eintragen(Mandant mandant) { register.eintragen(mandant); }
            @Override public List<Mandant> aktive() {
                return register.aktive().stream().filter(m -> MANDANTEN.contains(m.code().wert())).toList();
            }
            @Override public Optional<Instant> erstellt(MandantCode code) { return register.erstellt(code); }
        };
        ueberwachung = new AuftragAlarmUeberwachung(zwei, speicher, versand);
    }

    @Angenommen("in jedem Mandanten sind {int} neue Fehleraufträge")
    @Wenn("in jedem Mandanten {int} neuer Fehlerauftrag entsteht")
    public void fehlerauftraege(int anzahl) throws Exception {
        for (String code : MANDANTEN) {
            for (int i = 0; i < anzahl; i++) {
                fehlerauftrag(code, new AuftragTyp("TEST_ALARM"));
            }
        }
    }

    @Angenommen("in jedem Mandanten ist ein neuer Fehlerauftrag vom Typ «{word}»")
    public void fehlerauftragVomTyp(String typ) throws Exception {
        for (String code : MANDANTEN) {
            fehlerauftrag(code, new AuftragTyp(typ));
        }
    }

    @Wenn("der Auftragsalarm-Speicher nur für «{word}» läuft")
    public void speicherNurFuerMandant(String code) {
        speicher.melden(new MandantCode(code), buendel -> { });
    }

    private void fehlerauftrag(String code, AuftragTyp typ) throws Exception {
        long id = hilfe.rohEinreihen(code, typ, "{}");
        ids.get(code).add(id);
        try (Connection c = datenbank.get().getConnection();
             PreparedStatement q = c.prepareStatement(
                     "update public.auftrag set status = 'FEHLER', beendet = clock_timestamp(), fehler = ? where id = ?")) {
            q.setString(1, AuftragFehler.neu("fehlgeschlagen").text());
            q.setLong(2, id);
            q.executeUpdate();
        }
    }

    @Angenommen("in jedem Mandanten gibt es gemeldete und offene Ereignisse von vor 90 Tagen")
    public void alteAlarme() throws Exception {
        fehlerauftraege(2);
        for (String code : MANDANTEN) {
            List<Long> auftraege = ids.get(code);
            setzeAlarmzeit(auftraege.get(auftraege.size() - 2), true);
            setzeAlarmzeit(auftraege.getLast(), false);
        }
    }

    private void setzeAlarmzeit(long auftragId, boolean gemeldet) throws SQLException {
        String sql = "update public.auftrag_alarm set zeitpunkt = clock_timestamp() - interval '91 days'"
                + (gemeldet ? ", gemeldet = clock_timestamp() - interval '91 days'" : "")
                + " where auftrag_id = ?";
        try (Connection c = datenbank.get().getConnection();
             PreparedStatement q = c.prepareStatement(sql)) {
            q.setLong(1, auftragId);
            q.executeUpdate();
        }
    }

    @Dann("gemeldete Ereignisse nach 90 Tagen sind bereinigt, offene bleiben bestehen")
    public void alarmAufraeumen() throws SQLException {
        for (String code : MANDANTEN) {
            List<Long> auftraege = ids.get(code);
            assertThat(anzahlAlarme(auftraege.get(auftraege.size() - 2))).isZero();
            assertThat(anzahlAlarme(auftraege.getLast())).isEqualTo(1);
        }
    }

    @Dann("nur gemeldete Ereignisse von «{word}» sind bereinigt und offene bleiben bestehen")
    public void alarmMandantAufraeumen(String bereinigterMandant) throws SQLException {
        for (String code : MANDANTEN) {
            List<Long> auftraege = ids.get(code);
            assertThat(anzahlAlarme(auftraege.get(auftraege.size() - 2)))
                    .isEqualTo(code.equals(bereinigterMandant) ? 0 : 1);
            assertThat(anzahlAlarme(auftraege.getLast())).isEqualTo(1);
        }
    }

    private long anzahlAlarme(long auftragId) throws SQLException {
        try (Connection c = datenbank.get().getConnection();
             PreparedStatement q = c.prepareStatement(
                     "select count(*) from public.auftrag_alarm where auftrag_id = ?")) {
            q.setLong(1, auftragId);
            try (ResultSet rs = q.executeQuery()) {
                assertThat(rs.next()).isTrue();
                return rs.getLong(1);
            }
        }
    }

    @Angenommen("in jedem Mandanten ist ein alter Fehlerauftrag ohne Alarmereignis")
    public void alteFehler() throws Exception {
        fehlerauftraege(1);
        for (String code : MANDANTEN) {
            long id = ids.get(code).removeLast();
            alteIds.add(id);
            loescheAlarm(id);
        }
    }

    @Angenommen("die Fehleraufträge werden erneut gestartet")
    public void erneutStarten() throws SQLException {
        for (List<Long> auftraege : ids.values()) {
            for (long id : auftraege) {
                hilfe.aendern(id, "status = 'OFFEN', fehler = null");
            }
        }
    }

    @Dann("die alten Fehleraufträge sind in keiner Auftragsalarm-Mail")
    public void alteFehlerNichtGemeldet() {
        for (List<Mail> versandt : mails.values()) {
            for (Mail mail : versandt) {
                alteIds.forEach(id -> assertThat(mail.getText()).doesNotContain("Auftrag: " + id + ","));
            }
        }
    }

    @Angenommen("der Auftragsalarm für «{word}» scheitert beim nächsten Versand")
    public void scheitert(String mandant) {
        fehlerBei = mandant;
    }

    @Wenn("der Auftragsalarm in Stufe «{word}» läuft")
    public void takt(String stufe) {
        new AuftragAlarmTakt(ueberwachung, "worker", stufe).pruefen();
    }

    @Wenn("eine Stunde seit dem Auftragsalarm vergangen ist")
    public void stunde() throws SQLException {
        for (String code : MANDANTEN) {
            ausfuehren("update public.auftrag_alarm_takt set zuletzt_gemeldet = clock_timestamp() - interval '61 minutes' "
                    + "where mandant = ?", code);
        }
    }

    @Wenn("zwei Worker gleichzeitig Auftragsalarme für «{word}» melden")
    public void paralleleWorker(String code) throws Exception {
        ausfuehren("insert into public.auftrag_alarm_takt (mandant) values (?)", code);
        paralleleWorker(code, true);
    }

    @Wenn("zwei Worker gleichzeitig ohne Taktzeile Auftragsalarme für «{word}» melden")
    public void paralleleWorkerOhneTakt(String code) throws Exception {
        paralleleWorker(code, false);
    }

    private void paralleleWorker(String code, boolean taktVorhanden) throws Exception {
        CountDownLatch imVersand = new CountDownLatch(1);
        CountDownLatch freigabe = new CountDownLatch(1);
        CountDownLatch zweiterGestartet = new CountDownLatch(1);
        AtomicInteger ersterBackend = new AtomicInteger();
        try (var threads = Executors.newFixedThreadPool(2)) {
            var erster = threads.submit(() -> speicher.melden(new MandantCode(code), buendel -> {
                paralleleSendungen.incrementAndGet();
                if (!taktVorhanden) {
                    try (Connection c = datenbank.get().getConnection();
                         PreparedStatement q = c.prepareStatement("select pg_backend_pid()");
                         ResultSet rs = q.executeQuery()) {
                        if (!rs.next()) {
                            throw new IllegalStateException("Backend-ID fehlt");
                        }
                        ersterBackend.set(rs.getInt(1));
                    } catch (SQLException e) {
                        throw new IllegalStateException("Backend-ID nicht lesbar", e);
                    }
                }
                imVersand.countDown();
                try {
                    if (!freigabe.await(10, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Testfreigabe fehlt");
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(e);
                }
            }));
            try {
                assertThat(imVersand.await(10, TimeUnit.SECONDS)).isTrue();
                var zweiter = threads.submit(() -> {
                    zweiterGestartet.countDown();
                    speicher.melden(new MandantCode(code), buendel -> paralleleSendungen.incrementAndGet());
                });
                assertThat(zweiterGestartet.await(10, TimeUnit.SECONDS)).isTrue();
                if (taktVorhanden) {
                    zweiter.get(10, TimeUnit.SECONDS);
                } else {
                    assertThat(wartetAufBackend(ersterBackend.get())).isTrue();
                    freigabe.countDown();
                    zweiter.get(10, TimeUnit.SECONDS);
                }
            } finally {
                freigabe.countDown();
            }
            erster.get(10, TimeUnit.SECONDS);
        }
    }

    private boolean wartetAufBackend(int backend) throws SQLException, InterruptedException {
        long frist = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        try (Connection c = datenbank.get().getConnection();
             PreparedStatement q = c.prepareStatement("select exists (select 1 from pg_stat_activity "
                     + "where query like 'insert into public.auftrag_alarm_takt%' and ? = any(pg_blocking_pids(pid)))")) {
            q.setInt(1, backend);
            while (System.nanoTime() < frist) {
                try (ResultSet rs = q.executeQuery()) {
                    if (rs.next() && rs.getBoolean(1)) {
                        return true;
                    }
                }
                Thread.sleep(25);
            }
        }
        return false;
    }

    @Dann("die bereinigten Ereignisse werden nicht erneut gemeldet")
    public void bereinigteNichtErneutGemeldet() {
        for (String code : MANDANTEN) {
            long bereinigt = ids.get(code).getFirst();
            long offen = ids.get(code).getLast();
            assertThat(mails.get(code)).singleElement().satisfies(mail -> {
                assertThat(mail.getText()).doesNotContain("Auftrag: " + bereinigt + ",");
                assertThat(mail.getText()).contains("Auftrag: " + offen + ",");
            });
        }
    }

    @Dann("ist der Auftragsalarm für «{word}» genau einmal versandt und markiert")
    public void parallelGemeldet(String code) throws SQLException {
        assertThat(paralleleSendungen).hasValue(1);
        try (Connection c = datenbank.get().getConnection();
             PreparedStatement q = c.prepareStatement(
                     "select count(*) from public.auftrag_alarm where auftrag_id = ? and gemeldet is not null")) {
            q.setLong(1, ids.get(code).getFirst());
            try (ResultSet rs = q.executeQuery()) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getInt(1)).isEqualTo(1);
            }
        }
    }

    @Dann("jede Auftragsalarm-Mail nennt insgesamt {int} offene Ereignisse")
    public void gesamtzahl(int anzahl) {
        mails.values().forEach(liste -> assertThat(liste).singleElement()
                .satisfies(mail -> assertThat(mail.getText()).contains("Anzahl: " + anzahl + "\n")));
    }

    @Dann("hat jeder Mandant einen Auftragsalarm für «{word}» erhalten")
    public void alarmFuerTyp(String typ) {
        for (String code : MANDANTEN) {
            assertThat(mails.get(code)).singleElement().satisfies(mail -> {
                assertThat(mail.getText()).contains("Mandant: " + code, "Typ: " + typ);
                ids.get(code).forEach(id -> assertThat(mail.getText()).contains("Auftrag: " + id + ","));
            });
        }
    }

    @Dann("ist der Fehlerauftrag von «{word}» noch nicht gemeldet")
    public void offen(String code) throws SQLException {
        for (long id : ids.get(code)) {
            try (Connection c = datenbank.get().getConnection();
                 PreparedStatement q = c.prepareStatement(
                         "select gemeldet from public.auftrag_alarm where auftrag_id = ?")) {
                q.setLong(1, id);
                try (ResultSet rs = q.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getObject(1)).isNull();
                }
            }
        }
        assertThat(mails.get(code)).isEmpty();
    }

    @Dann("hat kein Mandant einen Auftragsalarm erhalten")
    public void keine() {
        MANDANTEN.forEach(code -> assertThat(mails.get(code)).isEmpty());
    }

    @Dann("hat jeder Mandant {int} Auftragsalarm mit {int} eigenen Aufträgen erhalten")
    @Dann("hat jeder Mandant {int} Auftragsalarme mit insgesamt {int} eigenen Aufträgen erhalten")
    public void pruefen(int anzahlMails, int anzahlAuftraege) {
        for (String code : MANDANTEN) {
            assertThat(mails.get(code)).hasSize(anzahlMails);
            String text = mails.get(code).stream().map(Mail::getText).reduce("", String::concat);
            assertThat(text.lines().filter(line -> line.startsWith("Auftrag: ")).count()).isEqualTo(anzahlAuftraege);
            ids.get(code).stream().limit(anzahlAuftraege).forEach(id -> assertThat(text).contains("Auftrag: " + id + ","));
            String anderer = code.equals("urinet") ? "vhf-gsk" : "urinet";
            ids.get(anderer).forEach(id -> assertThat(text).doesNotContain("Auftrag: " + id + ","));
            assertThat(text).contains("Mandant: " + code, "Typ: TEST_ALARM", "Zeitpunkt:", "Fehler-ID:", "Anzahl:");
        }
    }

    @After
    public void aufraeumen() throws SQLException {
        for (long id : alteIds) {
            loeschen(id);
        }
        for (List<Long> auftraege : ids.values()) {
            for (long id : auftraege) {
                loeschen(id);
            }
        }
        for (String code : ids.keySet()) {
            ausfuehren("delete from public.auftrag_alarm_takt where mandant = ?", code);
            if (alteTakte.containsKey(code)) {
                try (Connection c = datenbank.get().getConnection();
                     PreparedStatement q = c.prepareStatement(
                             "insert into public.auftrag_alarm_takt (mandant, zuletzt_gemeldet) values (?, ?)")) {
                    q.setString(1, code);
                    q.setObject(2, alteTakte.get(code).orElse(null));
                    q.executeUpdate();
                }
            }
        }
        for (long id : vorherOffen) {
            try (Connection c = datenbank.get().getConnection();
                 PreparedStatement q = c.prepareStatement("update public.auftrag_alarm set gemeldet = null where id = ?")) {
                q.setLong(1, id);
                q.executeUpdate();
            }
        }
    }

    private void loeschen(long id) throws SQLException {
        loescheAlarm(id);
        try (Connection c = datenbank.get().getConnection();
             PreparedStatement q = c.prepareStatement("delete from public.auftrag where id = ?")) {
            q.setLong(1, id);
            q.executeUpdate();
        }
    }

    private void loescheAlarm(long id) throws SQLException {
        try (Connection c = datenbank.get().getConnection();
             PreparedStatement q = c.prepareStatement("delete from public.auftrag_alarm where auftrag_id = ?")) {
            q.setLong(1, id);
            q.executeUpdate();
        }
    }

    private void ausfuehren(String sql, String code) throws SQLException {
        try (Connection c = datenbank.get().getConnection(); PreparedStatement q = c.prepareStatement(sql)) {
            q.setString(1, code);
            q.executeUpdate();
        }
    }
}
