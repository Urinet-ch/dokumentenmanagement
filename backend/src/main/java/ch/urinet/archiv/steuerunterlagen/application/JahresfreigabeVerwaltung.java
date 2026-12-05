package ch.urinet.archiv.steuerunterlagen.application;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;

/** Erteilen und Widerrufen einer Jahresfreigabe; Dokument- und Schreibrechte bleiben unberührt. */
@ApplicationScoped
public class JahresfreigabeVerwaltung {

    private final JahresfreigabeRepository repository;
    private final Clock uhr;

    @Inject
    public JahresfreigabeVerwaltung(JahresfreigabeRepository repository) {
        this(repository, Clock.systemUTC());
    }

    JahresfreigabeVerwaltung(JahresfreigabeRepository repository, Clock uhr) {
        this.repository = Objects.requireNonNull(repository, "repository");
        this.uhr = Objects.requireNonNull(uhr, "uhr");
    }

    @Transactional
    public void freigeben(Benutzer akteur, MandantCode mandant, int jahr, String treuhaenderId) {
        pruefen(akteur, mandant, jahr, treuhaenderId);
        repository.freigeben(mandant, jahr, treuhaenderId.strip(), akteur.id(), Instant.now(uhr));
    }

    @Transactional
    public void widerrufen(Benutzer akteur, MandantCode mandant, int jahr, String treuhaenderId) {
        pruefen(akteur, mandant, jahr, treuhaenderId);
        repository.widerrufen(mandant, jahr, treuhaenderId.strip(), akteur.id(), Instant.now(uhr));
    }

    private static void pruefen(Benutzer akteur, MandantCode mandant, int jahr, String treuhaenderId) {
        if (akteur == null || akteur.rolle() != Rolle.INHABER) {
            throw new FachFehler(Fehlercode.NICHT_ERLAUBT);
        }
        if (mandant == null || jahr < 1 || jahr > 9999 || treuhaenderId == null || treuhaenderId.isBlank()
                || treuhaenderId.length() > 255) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
    }
}
