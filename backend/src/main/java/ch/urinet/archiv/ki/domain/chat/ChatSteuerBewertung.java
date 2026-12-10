package ch.urinet.archiv.ki.domain.chat;

import java.time.Instant;
import java.util.UUID;

/** Inhaltsfreie Bewertung einer nicht persistierten Steuerantwort (Spec 02, Requirement 15.3 und 15.6). */
public record ChatSteuerBewertung(UUID laufId, String rolle, int sterne, ChatBewertung.Grund grund,
                                 Instant zeit) {

    public static final String KENNZEICHEN = "STEUERANTWORT";

    public ChatSteuerBewertung {
        if (laufId == null || rolle == null || zeit == null || sterne < 1 || sterne > 5) {
            throw new IllegalArgumentException("Steuerantwort-Bewertung ungültig");
        }
    }
}
