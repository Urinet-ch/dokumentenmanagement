package ch.urinet.archiv.sicherheit.application;

import ch.urinet.archiv.gemeinsam.domain.ZuVieleAnfragen;
import ch.urinet.archiv.integration.application.webseite.WebseitenGrenzen;
import ch.urinet.archiv.integration.application.webseite.WebseitenGrenzenKennzahl;
import ch.urinet.archiv.integration.domain.webseite.Grenzklasse;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.time.Clock;

/** Separate Grenze für protokollierte Verweigerungen gültiger Lese-Tokens. */
@ApplicationScoped
public class LeseTokenVerweigerungsgrenze {
    private final WebseitenGrenzen grenzen;

    @Inject
    public LeseTokenVerweigerungsgrenze(
            @ConfigProperty(name = "archiv.api-token.lesen.verweigerungen-je-sekunde") double rate,
            @ConfigProperty(name = "archiv.api-token.lesen.verweigerungen-spitze") double spitze,
            @ConfigProperty(name = "archiv.api-token.lesen.max-tokens") int maxTokens,
            LeseTokenGrenzenKennzahl kennzahl) {
        this(rate, spitze, maxTokens, Clock.systemUTC(), kennzahl);
    }

    public LeseTokenVerweigerungsgrenze(double rate, double spitze, int maxTokens, Clock uhr,
                                        LeseTokenGrenzenKennzahl kennzahl) {
        grenzen = new WebseitenGrenzen(new WebseitenGrenzen.Einstellung(rate, spitze, rate, spitze,
                rate, spitze, 1, 1, 1, maxTokens), uhr, new WebseitenGrenzenKennzahl() {
                    @Override
                    public void abgelehnt(ZuVieleAnfragen.Grund grund) {
                        kennzahl.verweigerungAbgelehnt();
                    }

                    @Override
                    public void ausgefallen() {
                        kennzahl.ausgefallen();
                    }
                });
    }

    public void pruefen(String token) {
        grenzen.pruefen(token, Grenzklasse.LESEN);
    }

    /** Setzt die Bucket-Zustände für einen unabhängigen Test zurück. */
    public void zuruecksetzen() {
        grenzen.zuruecksetzen();
    }
}
