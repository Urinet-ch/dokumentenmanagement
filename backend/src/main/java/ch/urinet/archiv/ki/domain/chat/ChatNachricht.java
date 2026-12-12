package ch.urinet.archiv.ki.domain.chat;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** Nachricht eines Gesprächs für den Verlauf (design.md «Vertrag Welle 7», Verlauf). */
public record ChatNachricht(long id, ChatRolle rolle, String inhalt, List<Quelle> quellen, Optional<ChatStatus> status,
                            Instant zeit, boolean analyseMoeglich, Optional<List<UUID>> kontextDokumente) {

    public ChatNachricht {
        Objects.requireNonNull(rolle, "rolle");
        Objects.requireNonNull(inhalt, "inhalt");
        quellen = List.copyOf(quellen);
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(zeit, "zeit");
        kontextDokumente = Objects.requireNonNull(kontextDokumente, "kontextDokumente").map(List::copyOf);
    }

    public ChatNachricht(long id, ChatRolle rolle, String inhalt, List<Quelle> quellen, Optional<ChatStatus> status,
                         Instant zeit, boolean analyseMoeglich) {
        this(id, rolle, inhalt, quellen, status, zeit, analyseMoeglich, Optional.of(List.of()));
    }

    public ChatNachricht(long id, ChatRolle rolle, String inhalt, List<Quelle> quellen, Optional<ChatStatus> status,
                         Instant zeit) {
        this(id, rolle, inhalt, quellen, status, zeit, false);
    }
}
