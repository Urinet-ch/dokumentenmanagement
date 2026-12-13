package ch.urinet.archiv.verarbeitung.adapter.out.mail;

import jakarta.mail.AuthenticationFailedException;

import java.util.Locale;

enum SmtpErgebnis {
    ERFOLG, ANMELDUNG, VERBINDUNG, ZEITGRENZE;

    static SmtpErgebnis aus(Throwable fehler) {
        for (Throwable ursache = fehler; ursache != null; ursache = ursache.getCause()) {
            if (ursache instanceof AuthenticationFailedException) {
                return ANMELDUNG;
            }
            String meldung = ursache.getMessage();
            if (meldung != null) {
                String text = meldung.toUpperCase(Locale.ROOT);
                if (text.contains("535") || text.contains("AUTH ")
                        || text.contains("AUTHENTICATION FAILED")) {
                    return ANMELDUNG;
                }
            }
        }
        return VERBINDUNG;
    }
}
