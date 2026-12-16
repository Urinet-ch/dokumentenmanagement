package ch.urinet.archiv.verarbeitung.application;

import ch.urinet.archiv.verarbeitung.domain.AuftragTyp;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public record AuftragAlarm(long id, AuftragTyp typ, Instant zeitpunkt, Optional<UUID> fehlerId) {
}
