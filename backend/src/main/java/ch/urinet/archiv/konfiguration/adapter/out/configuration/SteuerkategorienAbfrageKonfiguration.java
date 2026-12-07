package ch.urinet.archiv.konfiguration.adapter.out.configuration;

import ch.urinet.archiv.dokumentart.domain.Vertraulichkeit;
import ch.urinet.archiv.konfiguration.application.KonfigurationLesen;
import ch.urinet.archiv.konfiguration.domain.SteuerAnwendungsbereich;
import ch.urinet.archiv.konfiguration.domain.SteuerKategorieStatus;
import ch.urinet.archiv.steuer.application.SteuerkategorienAbfrage;
import ch.urinet.archiv.steuer.domain.SteuerBereich;
import ch.urinet.archiv.steuer.domain.SteuerKategorie;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;

import java.util.List;
import java.util.Optional;

@Alternative
@Priority(1)
@ApplicationScoped
public class SteuerkategorienAbfrageKonfiguration implements SteuerkategorienAbfrage {

    private final KonfigurationLesen konfiguration;

    public SteuerkategorienAbfrageKonfiguration(KonfigurationLesen konfiguration) {
        this.konfiguration = konfiguration;
    }

    @Override
    public boolean steuerfunktionAktiv() {
        return konfiguration.aktuell().steuer().funktionVerfuegbar();
    }

    @Override
    public List<SteuerKategorie> aktiveKategorien() {
        var aktuell = konfiguration.aktuell();
        return aktuell.steuer().kategorien().stream()
                .filter(kategorie -> kategorie.status() == SteuerKategorieStatus.AKTIV
                        && !kategorie.besondersSchuetzenswert())
                .map(kategorie -> new SteuerKategorie(kategorie.code(), kategorie.name(),
                        bereich(kategorie.bereich()), Integer.toString(aktuell.version())))
                .toList();
    }

    @Override
    public Optional<SteuerKategorie> aktiveKategorie(String code) {
        if (code == null) {
            return Optional.empty();
        }
        return aktiveKategorien().stream().filter(kategorie -> kategorie.code().equals(code)).findFirst();
    }

    @Override
    public Optional<Vertraulichkeit> mindestVertraulichkeit(String code) {
        return konfiguration.aktuell().steuer().kategorien().stream()
                .filter(k -> k.code().equals(code) && !k.gesperrt())
                .map(k -> Vertraulichkeit.valueOf(k.mindestVertraulichkeit().name()))
                .findFirst();
    }

    private static SteuerBereich bereich(SteuerAnwendungsbereich bereich) {
        return SteuerBereich.valueOf(bereich.name());
    }
}
