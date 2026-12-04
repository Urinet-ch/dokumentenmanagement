package ch.urinet.archiv.steuer.application;

import ch.urinet.archiv.steuer.domain.SteuerKategorie;

import java.util.Optional;

/** Liest nur aktive Kategorien aus der Konfiguration des aktuellen Mandanten. */
public interface SteuerkategorienAbfrage {

    boolean steuerfunktionAktiv();

    Optional<SteuerKategorie> aktiveKategorie(String code);
}
