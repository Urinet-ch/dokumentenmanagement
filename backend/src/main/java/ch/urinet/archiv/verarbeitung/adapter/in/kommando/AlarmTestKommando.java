package ch.urinet.archiv.verarbeitung.adapter.in.kommando;

import ch.urinet.archiv.mandant.application.MandantRegister;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.adapter.out.mail.MailAuftragAlarm;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.Config;
import org.jboss.logging.Logger;

import java.io.PrintStream;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

@ApplicationScoped
public class AlarmTestKommando {
    public static final String AUFRUF = "Aufruf: archiv alarm testen <mandant>";
    private static final Logger LOG = Logger.getLogger(AlarmTestKommando.class);
    private final MandantRegister register;
    private final MailAuftragAlarm versand;
    private final Config config;

    public AlarmTestKommando(MandantRegister register, MailAuftragAlarm versand, Config config) {
        this.register = register;
        this.versand = versand;
        this.config = config;
    }

    public static Optional<MandantCode> lesen(List<String> args) {
        if (args.size() != 2 || !args.getFirst().equals("testen")) {
            return Optional.empty();
        }
        try {
            return Optional.of(new MandantCode(args.get(1)));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    public int ausfuehren(List<String> args, PrintStream aus, PrintStream fehler) {
        Optional<MandantCode> code = lesen(args);
        if (code.isEmpty()) {
            fehler.println(AUFRUF);
            return 2;
        }
        MandantCode mandant = code.orElseThrow();
        int ergebnis;
        try {
            if (register.aktive().stream().noneMatch(m -> m.code().equals(mandant))
                    || !gesetzt("archiv.benachrichtigung.empfaenger." + mandant.wert())
                    || !gesetzt("quarkus.mailer.password")) {
                fehler.println("Testalarm nicht versandt: Mandant, Empfänger oder SMTP-Passwort prüfen.");
                ergebnis = 1;
            } else {
                versand.testSenden(mandant, Instant.now());
                aus.println("Testalarm vom SMTP-Server angenommen.");
                ergebnis = 0;
            }
        } catch (RuntimeException e) {
            Throwable ursache = e;
            while (ursache.getCause() != null && ursache.getCause() != ursache) {
                ursache = ursache.getCause();
            }
            fehler.println("Testalarm fehlgeschlagen: " + ursache.getClass().getSimpleName());
            ergebnis = 3;
        }
        LOG.infof("Kommando=alarm testen Mandant=%s Ergebnis=%d", mandant.wert(), ergebnis);
        return ergebnis;
    }

    private boolean gesetzt(String name) {
        return config.getOptionalValue(name, String.class).filter(wert -> !wert.isBlank()).isPresent();
    }
}
