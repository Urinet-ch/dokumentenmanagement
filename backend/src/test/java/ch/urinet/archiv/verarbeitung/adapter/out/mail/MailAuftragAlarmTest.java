package ch.urinet.archiv.verarbeitung.adapter.out.mail;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.AuftragAlarm;
import ch.urinet.archiv.verarbeitung.application.AuftragAlarmSpeicher.Buendel;
import ch.urinet.archiv.verarbeitung.domain.AuftragTyp;
import io.quarkus.mailer.Mail;
import io.quarkus.mailer.Mailer;
import io.smallrye.config.SmallRyeConfigBuilder;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MailAuftragAlarmTest {
    private static final MandantCode MANDANT = new MandantCode("urinet");
    private static final UUID FEHLER_ID = UUID.fromString("12345678-1234-1234-1234-123456789abc");
    private static final List<AuftragAlarm> AUFTRAEGE = List.of(
            new AuftragAlarm(42, new AuftragTyp("TEST_ALARM"), Instant.parse("2026-01-01T00:00:00Z"),
                    Optional.of(FEHLER_ID)));

    @Test
    void versandfehlerKommtBeimAufruferAn() {
        Mailer mailer = mails -> { throw new IllegalStateException("Fehler"); };
        MailAuftragAlarm alarm = new MailAuftragAlarm(mailer, new SmallRyeConfigBuilder()
                .withDefaultValue("archiv.benachrichtigung.empfaenger.urinet", "test@example.invalid").build());

        assertThatThrownBy(() -> alarm.senden(MANDANT, new Buendel(1, AUFTRAEGE))).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void fehlenderEmpfaengerUndMockSindKeinErfolg() {
        Mailer mailer = mails -> { throw new AssertionError("Kein Versand erwartet"); };
        MailAuftragAlarm ohneEmpfaenger = new MailAuftragAlarm(mailer, new SmallRyeConfigBuilder().build());
        MailAuftragAlarm mock = new MailAuftragAlarm(mailer, new SmallRyeConfigBuilder()
                .withDefaultValue("quarkus.mailer.mock", "true").build());

        assertThatThrownBy(() -> ohneEmpfaenger.senden(MANDANT, new Buendel(1, AUFTRAEGE))).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> mock.senden(MANDANT, new Buendel(1, AUFTRAEGE))).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void mailEnthaeltNurVorgeseheneAuftragsangaben() {
        List<Mail> gesendet = new ArrayList<>();
        MailAuftragAlarm alarm = new MailAuftragAlarm(mails -> gesendet.addAll(List.of(mails)),
                new SmallRyeConfigBuilder().withDefaultValue("archiv.benachrichtigung.empfaenger.urinet",
                        "test@example.invalid").build());

        alarm.senden(MANDANT, new Buendel(2, AUFTRAEGE));

        assertThat(gesendet).singleElement().satisfies(mail -> assertThat(mail.getText()).isEqualTo(
                "Mandant: urinet\nAnzahl: 2\nAuftrag: 42, Typ: TEST_ALARM, Zeitpunkt: 2026-01-01T00:00:00Z, Fehler-ID: "
                        + FEHLER_ID + "\n"));
    }

    @Test
    void unterbrochenerVersandBleibtEinFehler() throws Exception {
        CountDownLatch begonnen = new CountDownLatch(1);
        CountDownLatch abgebrochen = new CountDownLatch(1);
        Mailer mailer = mails -> {
            begonnen.countDown();
            try {
                new CountDownLatch(1).await();
            } catch (InterruptedException e) {
                abgebrochen.countDown();
                Thread.currentThread().interrupt();
            }
        };
        MailAuftragAlarm alarm = new MailAuftragAlarm(mailer, new SmallRyeConfigBuilder()
                .withDefaultValue("archiv.benachrichtigung.empfaenger.urinet", "test@example.invalid").build());
        AtomicReference<Throwable> fehler = new AtomicReference<>();
        AtomicBoolean unterbrochen = new AtomicBoolean();
        Thread aufrufer = Thread.ofVirtual().start(() -> {
            try {
                alarm.senden(MANDANT, new Buendel(1, AUFTRAEGE));
            } catch (Throwable e) {
                fehler.set(e);
                unterbrochen.set(Thread.currentThread().isInterrupted());
            }
        });
        try {
            assertThat(begonnen.await(5, TimeUnit.SECONDS)).isTrue();
        } finally {
            aufrufer.interrupt();
            aufrufer.join(5_000);
        }
        assertThat(aufrufer.isAlive()).isFalse();
        assertThat(fehler.get()).isInstanceOf(IllegalStateException.class);
        assertThat(unterbrochen).isTrue();
        assertThat(abgebrochen.await(5, TimeUnit.SECONDS)).isTrue();
    }
}
