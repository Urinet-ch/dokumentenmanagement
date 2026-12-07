package ch.urinet.archiv.steuerunterlagen.application;

import ch.urinet.archiv.dokumentart.domain.Vertraulichkeit;
import ch.urinet.archiv.steuer.application.SteuerkategorienAbfrage;
import ch.urinet.archiv.steuer.domain.SteuerKategorie;

import java.util.List;
import java.util.Optional;
import java.util.function.Function;

record TestSteuerkategorienAbfrage(Function<String, Optional<Vertraulichkeit>> stufe)
        implements SteuerkategorienAbfrage {
    @Override
    public boolean steuerfunktionAktiv() {
        throw new UnsupportedOperationException();
    }

    @Override
    public List<SteuerKategorie> aktiveKategorien() {
        throw new UnsupportedOperationException();
    }

    @Override
    public Optional<SteuerKategorie> aktiveKategorie(String code) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Optional<Vertraulichkeit> mindestVertraulichkeit(String code) {
        return stufe.apply(code);
    }
}
