package ch.urinet.archiv.integration.application.mail;

import ch.urinet.archiv.integration.domain.mail.Postfach;
import ch.urinet.archiv.sicherheit.application.Verschluesselung;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import java.nio.charset.StandardCharsets;

/** Richtet das eine globale Sammelpostfach ein oder schaltet es ab. */
@ApplicationScoped
public class SammelpostfachEinrichten {

    private static final String BEZUG = "sammelpostfach.passwort:global";

    private final SammelpostfachRegister register;
    private final Verschluesselung verschluesselung;

    public SammelpostfachEinrichten(SammelpostfachRegister register, Verschluesselung verschluesselung) {
        this.register = register;
        this.verschluesselung = verschluesselung;
    }

    @Transactional
    public void einrichten(String host, int port, String benutzer, String passwort) {
        if (!verschluesselung.verfuegbar()) {
            throw new MailEinrichten.Fehler(
                    "Datenschlüssel archiv_data_key fehlt; das Passwort wird nur verschlüsselt gespeichert");
        }
        if (passwort == null || passwort.isEmpty()) {
            throw new MailEinrichten.Fehler("Passwort fehlt (erste Zeile der Standardeingabe)");
        }
        Postfach postfach;
        try {
            postfach = new Postfach(host, port, benutzer);
        } catch (IllegalArgumentException e) {
            throw new MailEinrichten.Fehler(e.getMessage());
        }
        register.kontoSperren(postfach);
        if (register.alsMandantenpostfachEingerichtet(postfach)) {
            throw new MailEinrichten.Fehler("Das IMAP-Konto ist bereits als Mandantenpostfach eingerichtet");
        }
        register.speichern(postfach, verschluesselung.verschluesseln(
                passwort.getBytes(StandardCharsets.UTF_8), BEZUG));
    }

    @Transactional
    public boolean abschalten() {
        return register.abschalten();
    }
}
