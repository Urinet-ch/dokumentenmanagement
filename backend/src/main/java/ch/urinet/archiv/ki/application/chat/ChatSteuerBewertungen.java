package ch.urinet.archiv.ki.application.chat;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.gemeinsam.domain.ZuVieleAnfragen;
import ch.urinet.archiv.ki.domain.chat.ChatBewertung;
import ch.urinet.archiv.ki.domain.chat.ChatSteuerBewertung;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.UUID;

/** Speichert Bewertungen von Steuerantworten ohne Inhalte des Chat-Durchgangs. */
@ApplicationScoped
public class ChatSteuerBewertungen {

    static final int MAX_JE_STUNDE = 200;
    private static final Duration FENSTER = Duration.ofHours(1);
    private static final ZoneId ZUERICH = ZoneId.of("Europe/Zurich");

    private final ChatSpeicher speicher;

    public ChatSteuerBewertungen(ChatSpeicher speicher) {
        this.speicher = speicher;
    }

    @Transactional
    public void speichern(UUID laufId, Benutzer benutzer, int sterne, ChatBewertung.Grund grund, String freitext) {
        if (!speicher.steuerlaufBewertungSperren(laufId, benutzer.id())) {
            throw new FachFehler(Fehlercode.NICHT_GEFUNDEN);
        }
        Instant jetzt = Instant.now();
        ChatSteuerBewertung bewertung;
        try {
            bewertung = new ChatSteuerBewertung(laufId, benutzer.rolle().name(), sterne, grund, freitext,
                    jetzt.atZone(ZUERICH).toLocalDate().atStartOfDay(ZUERICH).toInstant());
        } catch (IllegalArgumentException e) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        speicher.bewertungVersuchRegistrieren(benutzer.id(), jetzt, MAX_JE_STUNDE, jetzt.minus(FENSTER))
                .ifPresent(wartezeit -> {
                    throw new ZuVieleAnfragen(ZuVieleAnfragen.Grund.CHAT_BEWERTUNGEN, wartezeit);
                });
        speicher.steuerBewertungSpeichern(bewertung);
    }
}
