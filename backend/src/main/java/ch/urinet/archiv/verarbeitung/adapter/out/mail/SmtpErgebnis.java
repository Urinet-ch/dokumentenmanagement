package ch.urinet.archiv.verarbeitung.adapter.out.mail;

import jakarta.mail.AuthenticationFailedException;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

enum SmtpErgebnis {
    ERFOLG, ANMELDUNG, VERBINDUNG, ZEITGRENZE;

    private static final Pattern SMTP_ANTWORT = Pattern.compile("^(535|534|530)(?:[ \\t-]|$)(.*)$");
    private static final Pattern AUTH_TEXT = Pattern.compile("\\bAUTH(?:ENTICATION)?\\b", Pattern.CASE_INSENSITIVE);

    static SmtpErgebnis aus(Throwable fehler) {
        for (Throwable ursache = fehler; ursache != null; ursache = ursache.getCause()) {
            if (ursache instanceof AuthenticationFailedException) {
                return ANMELDUNG;
            }
            String meldung = ursache.getMessage();
            if (meldung != null) {
                for (String zeile : meldung.split("\\R")) {
                    Matcher antwort = SMTP_ANTWORT.matcher(zeile.stripLeading());
                    if (antwort.matches()
                            && (antwort.group(1).equals("535") || AUTH_TEXT.matcher(antwort.group(2)).find())) {
                        return ANMELDUNG;
                    }
                }
            }
        }
        return VERBINDUNG;
    }
}
