package ch.urinet.archiv.sicherheit.application;

import java.util.Optional;

public interface TokenQuellIp {
    Optional<String> aktuelleAdresse();
}
