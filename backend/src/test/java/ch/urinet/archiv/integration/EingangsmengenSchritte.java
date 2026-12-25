package ch.urinet.archiv.integration;

import ch.urinet.archiv.integration.adapter.out.imap.ImapPostfach;
import ch.urinet.archiv.integration.application.mail.PostfachPort;
import ch.urinet.archiv.integration.application.mail.PostfachPort.Ziel;
import ch.urinet.archiv.integration.domain.mail.Postfach;
import ch.urinet.archiv.integration.domain.mail.Zulassungsliste;
import io.cucumber.java.de.Angenommen;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Wenn;
import jakarta.inject.Inject;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;

import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

public class EingangsmengenSchritte {

    private final ImapPostfach imapPostfach;
    private TestPostfach testPostfach;
    private Zulassungsliste zulassung;
    private List<String> quarantaneIds;
    private String zugelasseneId;
    private List<String> gelesen;

    @Inject
    public EingangsmengenSchritte(ImapPostfach imapPostfach) {
        this.imapPostfach = imapPostfach;
    }

    @Angenommen("ein synthetisches Postfach enthält {int} nicht zugelassene Nachrichten und danach eine zugelassene")
    public void postfachMitNachrichten(int anzahl) throws Exception {
        testPostfach = TestPostfach.neu();
        quarantaneIds = new ArrayList<>();
        zulassung = Zulassungsliste.aus(List.of("inhaber@example.invalid"));
        for (int i = 0; i < anzahl; i++) {
            quarantaneIds.add(zustellen("fremd@example.invalid"));
        }
        zugelasseneId = zustellen("inhaber@example.invalid");
    }

    @Wenn("der IMAP-Abruf zugelassene Nachrichten bevorzugt und Quarantäne separat begrenzt")
    public void imapAbrufen() {
        gelesen = new ArrayList<>();
        Postfach zugang = new Postfach(TestPostfach.HOST, TestPostfach.port(), testPostfach.login());
        PostfachPort.Verarbeiter verarbeiter = nachricht -> {
            gelesen.add(nachricht.messageId());
            return zulassung.zugelassen(nachricht.absender()) ? Ziel.ARCHIVIERT : Ziel.QUARANTAENE;
        };
        imapPostfach.abrufen(zugang, testPostfach.passwort(), 50, 10, zulassung, verarbeiter);
    }

    @Dann("wird die zugelassene Nachricht zuerst und höchstens die Quarantänegrenze verarbeitet")
    public void vorrangUndBegrenzungPruefen() throws Exception {
        assertThat(gelesen).containsExactly(zugelasseneId, quarantaneIds.get(0), quarantaneIds.get(1),
                quarantaneIds.get(2), quarantaneIds.get(3), quarantaneIds.get(4), quarantaneIds.get(5),
                quarantaneIds.get(6), quarantaneIds.get(7), quarantaneIds.get(8), quarantaneIds.get(9));
        assertThat(testPostfach.ordner("INBOX")).containsExactly(quarantaneIds.get(10));
        assertThat(testPostfach.ordner("Archiviert")).containsExactly(zugelasseneId);
        assertThat(testPostfach.ordner("Quarantaene")).containsExactlyElementsOf(quarantaneIds.subList(0, 10));
    }

    private String zustellen(String absender) throws Exception {
        MimeMessage nachricht = new MimeMessage(Session.getInstance(new Properties()));
        nachricht.setFrom(absender);
        nachricht.setText("Synthetische Nachricht");
        nachricht.saveChanges();
        String id = "<" + UUID.randomUUID() + "@test.example.invalid>";
        nachricht.setHeader("Message-ID", id);
        nachricht.setHeader("Authentication-Results",
                "mail-auth; dmarc=pass header.from=example.invalid");
        testPostfach.zustellen(nachricht);
        return id;
    }
}
