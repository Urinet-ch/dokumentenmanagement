package ch.urinet.archiv.ki.domain.chat;

import ch.urinet.archiv.sicherheit.domain.Rolle;

import java.time.Instant;
import java.util.UUID;

/** Inhaltsfreie Bewertung einer nicht persistierten Steuerantwort (Spec 02, Requirement 15.3 und 15.6). */
public record ChatSteuerBewertung(UUID laufId, Rolle rolle, int sterne, ChatBewertung.Grund grund,
                                 String freitext, Instant zeit) {

    public static final String KENNZEICHEN = "STEUERANTWORT";

    public ChatSteuerBewertung {
        if (laufId == null || rolle == null || zeit == null) {
            throw new IllegalArgumentException("Steuerantwort-Bewertung ungültig");
        }
        freitext = ChatBewertung.freitextBereinigen(sterne, freitext);
    }
}
