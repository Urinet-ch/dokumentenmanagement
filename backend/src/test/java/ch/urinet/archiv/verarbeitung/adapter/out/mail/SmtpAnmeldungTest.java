package ch.urinet.archiv.verarbeitung.adapter.out.mail;

import ch.urinet.archiv.gemeinsam.LogMitschnitt;
import ch.urinet.archiv.gemeinsam.adapter.out.mail.Ueberwacht;
import ch.urinet.archiv.verarbeitung.adapter.in.kennzahlen.MicrometerMailVersandKennzahl;
import ch.urinet.archiv.verarbeitung.application.SmtpAnmeldeProbe;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaConstructor;
import com.tngtech.archunit.core.domain.JavaField;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaParameter;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.quarkus.mailer.Mail;
import io.quarkus.mailer.Mailer;
import io.smallrye.config.SmallRyeConfigBuilder;
import jakarta.mail.AuthenticationFailedException;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.Config;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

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

        Mailer empfaengerAbgelehnt = mails -> {
            throw new IllegalStateException("550 Empfänger abgelehnt; AUTH im Text ist kein Anmeldefehler");
        };
        assertThatThrownBy(() -> new UeberwachterMailer(empfaengerAbgelehnt, kennzahl, config(true)).send(MAIL))
                .isInstanceOf(IllegalStateException.class);
        assertThat(wert()).isZero();
        assertThat(registry.get(MicrometerMailVersandKennzahl.LETZTER_ERFOLG).gauge().value())
                .isEqualTo(letzterErfolg);

        new UeberwachterMailer(erfolgreich, kennzahl, config(true)).send(MAIL);
        assertThat(wert()).isEqualTo(1);
    }

    @Test
    void nichtAuthFehlerLaesstDenLetztenErfolgsstatusStehen() {
        new UeberwachterMailer(mails -> { }, kennzahl, config(true)).send(MAIL);
        double letzterErfolg = registry.get(MicrometerMailVersandKennzahl.LETZTER_ERFOLG).gauge().value();

        assertThatThrownBy(() -> new UeberwachterMailer(
                mails -> { throw new IllegalStateException("550 5.1.1 Empfänger abgelehnt"); },
                kennzahl, config(true)).send(MAIL))
                .isInstanceOf(IllegalStateException.class);

        assertThat(wert()).isEqualTo(1);
        assertThat(registry.get(MicrometerMailVersandKennzahl.LETZTER_ERFOLG).gauge().value())
                .isEqualTo(letzterErfolg);
    }

    @Test
    void probeErfolgUndAnmeldefehlerOhneServerantwortImLog() throws InterruptedException {
        probeAbwarten(takt(() -> { }).starten(Duration.ofSeconds(1)));
        assertThat(wert()).isEqualTo(1);

        try (LogMitschnitt log = LogMitschnitt.starten()) {
            probeAbwarten(takt(() -> { throw new AuthenticationFailedException("535 vertrauliche-antwort"); })
                    .starten(Duration.ofSeconds(1)));
            assertThat(wert()).isZero();
            assertThat(log.volltext()).contains("ANMELDUNG").doesNotContain("535", "vertrauliche-antwort");
        }
    }

    @Test
    void zeitueberschreitungEntferntStatusUndBehaeltLetztenErfolg() throws InterruptedException {
        probeAbwarten(takt(() -> { }).starten(Duration.ofSeconds(1)));
        double letzterErfolg = registry.get(MicrometerMailVersandKennzahl.LETZTER_ERFOLG).gauge().value();
        CountDownLatch beendet = new CountDownLatch(1);
        probeAbwarten(takt(() -> {
            try {
                new CountDownLatch(1).await();
            } finally {
                beendet.countDown();
            }
        }).starten(Duration.ofMillis(50)));

        assertThat(beendet.await(1, TimeUnit.SECONDS)).isTrue();
        assertThat(registry.find(MicrometerMailVersandKennzahl.ANMELDUNG).gauge()).isNull();
        assertThat(registry.get(MicrometerMailVersandKennzahl.LETZTER_ERFOLG).gauge().value())
                .isEqualTo(letzterErfolg);
    }

    @Test
    void ohnePasswortWederProbeNochKennzahl() throws InterruptedException {
        CountDownLatch aufgerufen = new CountDownLatch(1);
        SmtpAnmeldeTakt takt = new SmtpAnmeldeTakt(() -> aufgerufen::countDown, kennzahl, config(false));
        assertThat(takt.starten(Duration.ofSeconds(1))).isNull();
        new UeberwachterMailer(mails -> { }, kennzahl, config(false)).send(MAIL);
        assertThat(aufgerufen.await(100, TimeUnit.MILLISECONDS)).isFalse();
        assertThat(registry.find(MicrometerMailVersandKennzahl.ANMELDUNG).gauge()).isNull();
        assertThat(registry.find(MicrometerMailVersandKennzahl.LETZTER_ERFOLG).gauge()).isNull();
    }

    @Test
    void probeIstBeiDeaktivierungUndInStufePAusgelassen() throws InterruptedException {
        pruefungUebersprungen(config(true, false, "B"));
        pruefungUebersprungen(config(true, true, " P "));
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
    void kommandoStartetWederBeimStartNochImTaktEineProbe() {
        SmtpAnmeldeTakt takt = new SmtpAnmeldeTakt(() -> {
            throw new AssertionError("Ein Kommando darf keine SMTP-Probe vorbereiten");
        }, kennzahl, config(true, true, "B", "kommando"));

        new SmtpAnmeldeStart(takt).beimStart(null);
        takt.starten();

        assertThat(registry.find(MicrometerMailVersandKennzahl.ANMELDUNG).gauge()).isNull();
    }

    @Test
    void stoppBrichtWartendeProbeOhneAusnahmeOderKennzahlwechselAb() throws InterruptedException {
        kennzahl.erfolg();
        double letzterErfolg = registry.get(MicrometerMailVersandKennzahl.LETZTER_ERFOLG).gauge().value();
        CountDownLatch begonnen = new CountDownLatch(1);
        CountDownLatch unterbrochen = new CountDownLatch(1);
        CountDownLatch freigabe = new CountDownLatch(1);
        SmtpAnmeldeTakt takt = takt(() -> {
            begonnen.countDown();
            try {
                freigabe.await();
            } catch (InterruptedException stopp) {
                unterbrochen.countDown();
                freigabe.await();
            }
            throw new AuthenticationFailedException("synthetisch");
        });
        Thread lauf = takt.starten(Duration.ofSeconds(10));
        assertThat(lauf).isNotNull();
        AtomicReference<Throwable> ausnahme = new AtomicReference<>();
        lauf.setUncaughtExceptionHandler((thread, fehler) -> ausnahme.set(fehler));

        try {
            assertThat(begonnen.await(1, TimeUnit.SECONDS)).isTrue();
            // Die Probe bleibt bis nach dem Stopp hängen, auch wenn sie den Interrupt empfängt.
            assertTimeoutPreemptively(Duration.ofSeconds(1), () -> takt.beimStopp(null));
            assertThat(unterbrochen.await(1, TimeUnit.SECONDS)).isTrue();
            probeAbwarten(lauf);
            assertThat(ausnahme.get()).isNull();
            assertThat(takt.starten(Duration.ofSeconds(1))).isNull();
        } finally {
            freigabe.countDown();
        }
        assertThat(wert()).isEqualTo(1);
        assertThat(registry.get(MicrometerMailVersandKennzahl.LETZTER_ERFOLG).gauge().value())
                .isEqualTo(letzterErfolg);
    }

    @Test
    void alleVersandstellenVerwendenDenUeberwachtenMailer() {
        JavaClasses klassen = new ClassFileImporter()
                .withImportOption(new ImportOption.DoNotIncludeTests())
                .importPackages("ch.urinet.archiv");
        int versandstellen = 0;
        for (JavaClass typ : klassen) {
            boolean dekorator = typ.isEquivalentTo(UeberwachterMailer.class);
            for (JavaConstructor konstruktor : typ.getConstructors()) {
                if (!dekorator) {
                    versandstellen += pruefeMailerParameter(konstruktor.getParameters(), typ.getName());
                }
            }
            if (!dekorator) {
                for (JavaField feld : typ.getAllFields()) {
                    if (feld.getRawType().isEquivalentTo(Mailer.class) && feld.isAnnotatedWith(Inject.class)) {
                        versandstellen++;
                        assertThat(feld.isAnnotatedWith(Ueberwacht.class))
                                .as("%s: Mailer-Feld muss @Ueberwacht tragen", feld.getFullName())
                                .isTrue();
                    }
                }
                for (JavaMethod methode : typ.getMethods()) {
                    // This producer intentionally receives the raw Quarkus Mailer so it can wrap it.
                    if (typ.isEquivalentTo(UeberwachterMailerProduzent.class)
                            && methode.isAnnotatedWith(Produces.class)) {
                        continue;
                    }
                    versandstellen += pruefeMailerParameter(methode.getParameters(), methode.getFullName());
                }
            }
        }
        assertThat(versandstellen).isPositive();

        Mailer mailer = new UeberwachterMailerProduzent().mailer(mails -> { }, kennzahl, config(true));
        mailer.send(MAIL);
        assertThat(wert()).isEqualTo(1);
    }

    private static int pruefeMailerParameter(Iterable<JavaParameter> parameter, String verwendung) {
        int anzahl = 0;
        for (JavaParameter eintrag : parameter) {
            if (eintrag.getRawType().isEquivalentTo(Mailer.class)) {
                anzahl++;
                assertThat(eintrag.isAnnotatedWith(Ueberwacht.class))
                        .as("%s: Mailer muss @Ueberwacht tragen", verwendung)
                        .isTrue();
            }
        }
        return anzahl;
    }

    private void pruefungUebersprungen(Config config) throws InterruptedException {
        CountDownLatch aufgerufen = new CountDownLatch(1);
        new SmtpAnmeldeTakt(() -> aufgerufen::countDown, kennzahl, config).starten();
        assertThat(aufgerufen.await(100, TimeUnit.MILLISECONDS)).isFalse();
    }

    private SmtpAnmeldeTakt takt(SmtpAnmeldeProbe.Pruefung probe) {
        return new SmtpAnmeldeTakt(() -> probe, kennzahl, config(true));
    }

    private static void probeAbwarten(Thread lauf) throws InterruptedException {
        assertThat(lauf).isNotNull();
        assertThat(lauf.join(Duration.ofSeconds(2))).isTrue();
    }

    private double wert() {
        return registry.get(MicrometerMailVersandKennzahl.ANMELDUNG).gauge().value();
    }

    private static Config config(boolean passwort) {
        return config(passwort, true, "B");
    }

    private static Config config(boolean passwort, boolean pruefungAktiv, String stufe) {
        return config(passwort, pruefungAktiv, stufe, "api,worker");
    }

    private static Config config(boolean passwort, boolean pruefungAktiv, String stufe, String rolle) {
        SmallRyeConfigBuilder builder = new SmallRyeConfigBuilder();
        if (passwort) {
            builder.withDefaultValue("quarkus.mailer.password", "synthetisch");
        }
        builder.withDefaultValue("archiv.mail.anmeldepruefung-aktiv", Boolean.toString(pruefungAktiv));
        builder.withDefaultValue("archiv.stufe", stufe);
        builder.withDefaultValue("archiv.rolle", rolle);
        return builder.build();
    }
}
