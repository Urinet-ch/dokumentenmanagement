package ch.urinet.archiv.verarbeitung.adapter.out.mail;

import ch.urinet.archiv.gemeinsam.LogMitschnitt;
import ch.urinet.archiv.gemeinsam.adapter.out.mail.Ueberwacht;
import ch.urinet.archiv.benutzer.adapter.out.mail.MailBenutzerMitteilung;
import ch.urinet.archiv.export.adapter.out.mail.MailExportBenachrichtigung;
import ch.urinet.archiv.mandant.adapter.out.mail.MailMandantBericht;
import ch.urinet.archiv.steuer.adapter.out.mail.MailSteuerMappeBenachrichtigung;
import ch.urinet.archiv.verarbeitung.adapter.in.kennzahlen.MicrometerMailVersandKennzahl;
import ch.urinet.archiv.verarbeitung.application.SmtpAnmeldeProbe;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.quarkus.mailer.Mail;
import io.quarkus.mailer.Mailer;
import io.smallrye.config.SmallRyeConfigBuilder;
import jakarta.mail.AuthenticationFailedException;
import org.eclipse.microprofile.config.Config;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SmtpAnmeldungTest {
    private static final Mail MAIL = Mail.withText("synthetisch", "Test", "Test");
    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private final MicrometerMailVersandKennzahl kennzahl = new MicrometerMailVersandKennzahl(registry);

    @Test
    void erfolgreicherVersandUndAnmeldefehler() {
        Mailer erfolgreich = mails -> { };
        new UeberwachterMailer(erfolgreich, kennzahl, config(true)).send(MAIL);

        assertThat(wert()).isEqualTo(1);
        double letzterErfolg = registry.get(MicrometerMailVersandKennzahl.LETZTER_ERFOLG).gauge().value();
        assertThat(letzterErfolg).isPositive();

        Mailer fehlerhaft = mails -> { throw new IllegalStateException("535 AUTH LOGIN abgelehnt"); };
        assertThatThrownBy(() -> new UeberwachterMailer(fehlerhaft, kennzahl, config(true)).send(MAIL))
                .isInstanceOf(IllegalStateException.class);
        assertThat(wert()).isZero();
        assertThat(registry.get(MicrometerMailVersandKennzahl.LETZTER_ERFOLG).gauge().value())
                .isEqualTo(letzterErfolg);

        new UeberwachterMailer(erfolgreich, kennzahl, config(true)).send(MAIL);
        assertThat(wert()).isEqualTo(1);
    }

    @Test
    void probeErfolgUndAnmeldefehlerOhneServerantwortImLog() {
        takt(() -> { }).pruefen(Duration.ofSeconds(1));
        assertThat(wert()).isEqualTo(1);

        try (LogMitschnitt log = LogMitschnitt.starten()) {
            takt(() -> { throw new AuthenticationFailedException("535 vertrauliche-antwort"); })
                    .pruefen(Duration.ofSeconds(1));
            assertThat(wert()).isZero();
            assertThat(log.volltext()).contains("ANMELDUNG").doesNotContain("535", "vertrauliche-antwort");
        }
    }

    @Test
    void zeitueberschreitungEntferntStatusUndBehaeltLetztenErfolg() throws InterruptedException {
        takt(() -> { }).pruefen(Duration.ofSeconds(1));
        double letzterErfolg = registry.get(MicrometerMailVersandKennzahl.LETZTER_ERFOLG).gauge().value();
        CountDownLatch beendet = new CountDownLatch(1);
        takt(() -> {
            try {
                new CountDownLatch(1).await();
            } finally {
                beendet.countDown();
            }
        }).pruefen(Duration.ofMillis(50));

        assertThat(beendet.await(1, TimeUnit.SECONDS)).isTrue();
        assertThat(registry.find(MicrometerMailVersandKennzahl.ANMELDUNG).gauge()).isNull();
        assertThat(registry.get(MicrometerMailVersandKennzahl.LETZTER_ERFOLG).gauge().value())
                .isEqualTo(letzterErfolg);
    }

    @Test
    void ohnePasswortWederProbeNochKennzahl() {
        AtomicBoolean aufgerufen = new AtomicBoolean();
        SmtpAnmeldeTakt takt = new SmtpAnmeldeTakt(() -> aufgerufen.set(true), kennzahl, config(false));
        takt.starten();
        new UeberwachterMailer(mails -> { }, kennzahl, config(false)).send(MAIL);
        assertThat(aufgerufen).isFalse();
        assertThat(registry.find(MicrometerMailVersandKennzahl.ANMELDUNG).gauge()).isNull();
        assertThat(registry.find(MicrometerMailVersandKennzahl.LETZTER_ERFOLG).gauge()).isNull();
    }

    @Test
    void startIstNichtBlockierendUndStartetKeineZweiteProbe() throws InterruptedException {
        CountDownLatch begonnen = new CountDownLatch(1);
        CountDownLatch freigabe = new CountDownLatch(1);
        CountDownLatch beendet = new CountDownLatch(1);
        SmtpAnmeldeTakt takt = takt(() -> {
            begonnen.countDown();
            try {
                freigabe.await();
            } finally {
                beendet.countDown();
            }
        });
        try {
            new SmtpAnmeldeStart(takt).beimStart(null);
            assertThat(begonnen.await(1, TimeUnit.SECONDS)).isTrue();
            takt.starten();
            assertThat(registry.find(MicrometerMailVersandKennzahl.ANMELDUNG).gauge()).isNull();
        } finally {
            freigabe.countDown();
        }
        assertThat(beendet.await(1, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    void alleVersandstellenVerwendenDenUeberwachtenMailer() {
        for (Class<?> typ : new Class<?>[]{MailBenutzerMitteilung.class, MailExportBenachrichtigung.class,
                MailMandantBericht.class, MailSteuerMappeBenachrichtigung.class, MailSpeicherAlarm.class,
                MailInhaberBenachrichtigung.class}) {
            assertThat(Arrays.stream(typ.getDeclaredConstructors())
                    .flatMap(konstruktor -> Arrays.stream(konstruktor.getParameters()))
                    .filter(parameter -> parameter.getType() == Mailer.class))
                    .as(typ.getSimpleName()).singleElement()
                    .satisfies(parameter -> assertThat(parameter.isAnnotationPresent(Ueberwacht.class)).isTrue());
        }
        Mailer mailer = new UeberwachterMailerProduzent().mailer(mails -> { }, kennzahl, config(true));
        mailer.send(MAIL);
        assertThat(wert()).isEqualTo(1);
    }

    private SmtpAnmeldeTakt takt(SmtpAnmeldeProbe probe) {
        return new SmtpAnmeldeTakt(probe, kennzahl, config(true));
    }

    private double wert() {
        return registry.get(MicrometerMailVersandKennzahl.ANMELDUNG).gauge().value();
    }

    private static Config config(boolean passwort) {
        SmallRyeConfigBuilder builder = new SmallRyeConfigBuilder();
        if (passwort) {
            builder.withDefaultValue("quarkus.mailer.password", "synthetisch");
        }
        return builder.build();
    }
}
