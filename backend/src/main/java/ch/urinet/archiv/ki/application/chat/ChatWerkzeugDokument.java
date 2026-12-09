package ch.urinet.archiv.ki.application.chat;

import java.util.Objects;
import java.util.UUID;

/** Nachricht, Werkzeugname und Dokument-ID eines gespeicherten Gesprächsergebnisses, ohne Parameter oder Inhalte. */
public record ChatWerkzeugDokument(long nachrichtId, String werkzeug, UUID dokumentId, boolean sichtUnvollstaendig) {

    public ChatWerkzeugDokument {
        Objects.requireNonNull(werkzeug, "werkzeug");
        if (dokumentId == null && !sichtUnvollstaendig) {
            throw new IllegalArgumentException("Dokument-ID fehlt");
        }
    }

    public ChatWerkzeugDokument(long nachrichtId, String werkzeug, UUID dokumentId) {
        this(nachrichtId, werkzeug, dokumentId, false);
    }
}
