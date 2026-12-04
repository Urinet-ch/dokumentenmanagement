package ch.urinet.archiv.steuer.adapter.out.configuration;

import ch.urinet.archiv.steuer.application.SteuerkategorienAbfrage;
import ch.urinet.archiv.steuer.domain.SteuerKategorie;
import io.quarkus.arc.DefaultBean;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.Optional;

/**
 * Fail-closed-Naht zu Spec 05, Aufgabe 33.1; ersetzt, sobald Katalog und Schalter mandantenbezogen verfügbar sind.
 */
@ApplicationScoped
@DefaultBean
public class SteuerkategorienAbfragePlatzhalter implements SteuerkategorienAbfrage {

    @Override
    public boolean steuerfunktionAktiv() {
        return false;
    }

    @Override
    public Optional<SteuerKategorie> aktiveKategorie(String code) {
        return Optional.empty();
    }
}
