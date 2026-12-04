package ch.urinet.archiv.konfiguration.adapter.out.configuration;

import ch.urinet.archiv.dokumentart.domain.Vertraulichkeit;
import ch.urinet.archiv.konfiguration.application.KonfigurationLesen;
import ch.urinet.archiv.steuerunterlagen.application.SteuerkategorienAbfrage;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.Optional;

@ApplicationScoped
public class SteuerSichtkategorienKonfiguration implements SteuerkategorienAbfrage {
    private final KonfigurationLesen konfiguration;

    public SteuerSichtkategorienKonfiguration(KonfigurationLesen konfiguration) {
        this.konfiguration = konfiguration;
    }

    @Override
    public Optional<Kategorie> finden(String code) {
        return konfiguration.aktuell().steuer().kategorien().stream()
                .filter(k -> k.code().equals(code) && !k.gesperrt())
                .map(k -> new Kategorie(k.code(), Vertraulichkeit.valueOf(k.mindestVertraulichkeit().name())))
                .findFirst();
    }
}
