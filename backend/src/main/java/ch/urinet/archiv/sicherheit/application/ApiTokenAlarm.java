package ch.urinet.archiv.sicherheit.application;

import ch.urinet.archiv.sicherheit.domain.ApiClient;

import java.time.Instant;
import java.util.Optional;

public interface ApiTokenAlarm {
    void vormerken(ApiClient client, Optional<String> benutzer, Instant zeit);
}
