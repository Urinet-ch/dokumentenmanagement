package ch.urinet.archiv.steuer.application;

import ch.urinet.archiv.dokumentart.domain.Vertraulichkeit;
import ch.urinet.archiv.steuer.domain.SteuerKategorie;

import java.util.List;
import java.util.Optional;

/** Liest nur aktive Kategorien aus der Konfiguration des aktuellen Mandanten. */
public interface SteuerkategorienAbfrage {

    boolean steuerfunktionAktiv();

    List<SteuerKategorie> aktiveKategorien();

    Optional<SteuerKategorie> aktiveKategorie(String code);

    /** Auch inaktive historische Kategorien, aber keine gesperrten Kategorien. */
    Optional<Vertraulichkeit> mindestVertraulichkeit(String code);
}
