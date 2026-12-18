package ch.urinet.archiv.verarbeitung.adapter.in.kommando;

import ch.urinet.archiv.mandant.application.MandantRegister;
import ch.urinet.archiv.mandant.domain.Mandant;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.adapter.out.mail.MailAuftragAlarm;
import io.quarkus.mailer.Mail;
import io.quarkus.mailer.Mailer;
import io.smallrye.config.SmallRyeConfigBuilder;
import org.eclipse.microprofile.config.Config;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class AlarmTestKommandoTest {
    private static final MandantCode CODE = new MandantCode("urinet");
    private final List<Mail> mails = new ArrayList<>();
    private final ByteArrayOutputStream aus = new ByteArrayOutputStream();
    private final ByteArrayOutputStream fehler = new ByteArrayOutputStream();

    @Test
    void testmailGehtAnMandantenempfaengerOhneAuftragsdaten() {
        assertThat(ausfuehren(true, config(true, true, false), nachrichten -> mails.addAll(List.of(nachrichten))))
                .isZero();
        assertThat(mails).singleElement().satisfies(mail -> {
            assertThat(mail.getTo()).containsExactly("test@example.invalid");
            assertThat(mail.getSubject()).isEqualTo("Testalarm Auftragsüberwachung");
            assertThat(mail.getText()).contains("Zeitpunkt:", "Mandant: urinet").doesNotContain("Auftrag:");
        });
    }

    @Test
    void fehlendeVoraussetzungenVerhindernDenVersand() {
        Mailer unerwartet = nachrichten -> { throw new AssertionError("Kein Versand erwartet"); };
        assertThat(ausfuehren(false, config(true, true, false), unerwartet)).isEqualTo(1);
        assertThat(ausfuehren(true, config(false, true, false), unerwartet)).isEqualTo(1);
        assertThat(ausfuehren(true, config(true, false, false), unerwartet)).isEqualTo(1);
    }

    @Test
    void versandfehlerNenntNurDieFehlerklasseUndMockIstKeinErfolg() {
        Mailer kaputt = nachrichten -> { throw new IllegalArgumentException("test@example.invalid synthetisch"); };
        assertThat(ausfuehren(true, config(true, true, false), kaputt)).isEqualTo(3);
        assertThat(fehler.toString()).contains("IllegalArgumentException")
                .doesNotContain("test@example.invalid", "synthetisch");
        assertThat(ausfuehren(true, config(true, true, true), kaputt)).isEqualTo(3);
    }

    private int ausfuehren(boolean aktiv, Config config, Mailer mailer) {
        MandantRegister register = new MandantRegister() {
            @Override public boolean existiert(MandantCode code) { return aktiv; }
            @Override public void eintragen(Mandant mandant) { throw new AssertionError("Kein Schreiben erwartet"); }
            @Override public List<Mandant> aktive() {
                return aktiv ? List.of(new Mandant(CODE, "Test", "m_urinet", "bucket", null, true)) : List.of();
            }
            @Override public Optional<Instant> erstellt(MandantCode code) { return Optional.empty(); }
        };
        var kommando = new AlarmTestKommando(register, new MailAuftragAlarm(mailer, config), config);
        return kommando.ausfuehren(List.of("testen", "urinet"), new PrintStream(aus), new PrintStream(fehler));
    }

    private Config config(boolean empfaenger, boolean passwort, boolean mock) {
        var builder = new SmallRyeConfigBuilder();
        if (empfaenger) {
            builder.withDefaultValue("archiv.benachrichtigung.empfaenger.urinet", "test@example.invalid");
        }
        if (passwort) {
            builder.withDefaultValue("quarkus.mailer.password", "synthetisch");
        }
        if (mock) {
            builder.withDefaultValue("quarkus.mailer.mock", "true");
        }
        return builder.build();
    }
}
