package ch.urinet.archiv.ki.application.chat;

import ch.urinet.archiv.ki.domain.chat.ChatEreignis;

import java.util.Optional;
import java.util.UUID;

/** Fundstelle der gespeicherten Antwort zu einem wiederholten Versuch (Spec 01, Req 17.18), ohne Inhalt. */
public record WiederholteAntwort(UUID gespraechId, long nachrichtId, Optional<ChatEreignis.Ende> tokens) {
}
