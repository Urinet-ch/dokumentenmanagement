package ch.urinet.archiv.konfiguration.application;

import ch.urinet.archiv.konfiguration.domain.Konfiguration;
import ch.urinet.archiv.konfiguration.domain.KonfigurationQuelle;
import ch.urinet.archiv.konfiguration.domain.KonfigurationsVersion;
import ch.urinet.archiv.konfiguration.domain.SteuerkategorieEinstellung;

import java.util.List;
import java.util.Optional;

public interface KonfigurationVersionsRepository {

    record SteuerkategorieHistorie(int version, SteuerkategorieEinstellung kategorie) {
    }

    void sperren();

    Optional<KonfigurationsVersion> aktuell();

    Optional<KonfigurationsVersion> version(int nummer);

    List<KonfigurationsVersion> alle();

    List<SteuerkategorieHistorie> steuerkategorienHistorisch();

    KonfigurationsVersion anlegen(int nummer, String wer, String grund, KonfigurationQuelle quelle,
                                  Konfiguration inhalt);

    /**
     * Kanonische Form eines JSON-Texts (Schlüssel sortiert, kompakt): jsonb und Client schreiben dasselbe Schema
     * verschieden, der Vergleich der Abbilder braucht eine Form.
     */
    String kanonisch(String json);
}
