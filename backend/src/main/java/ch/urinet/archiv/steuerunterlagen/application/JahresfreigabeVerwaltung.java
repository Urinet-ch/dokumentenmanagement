package ch.urinet.archiv.steuerunterlagen.application;

import ch.urinet.archiv.benutzer.application.IdentitaetsDienst;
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
    private final IdentitaetsDienst identitaet;
    private final Clock uhr;

    @Inject
    public JahresfreigabeVerwaltung(JahresfreigabeRepository repository, IdentitaetsDienst identitaet) {
        this(repository, identitaet, Clock.systemUTC());
    }

    JahresfreigabeVerwaltung(JahresfreigabeRepository repository, IdentitaetsDienst identitaet, Clock uhr) {
        this.repository = Objects.requireNonNull(repository, "repository");
        this.identitaet = Objects.requireNonNull(identitaet, "identitaet");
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

    private void pruefen(Benutzer akteur, MandantCode mandant, int jahr, String treuhaenderId) {
        if (akteur == null || akteur.rolle() != Rolle.INHABER) {
            throw new FachFehler(Fehlercode.NICHT_ERLAUBT);
        }
        if (mandant == null || jahr < 1 || jahr > 9999 || treuhaenderId == null || treuhaenderId.isBlank()
                || treuhaenderId.length() > 255) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        IdentitaetsDienst.Benutzer treuhaender = identitaet.benutzerLesen(mandant.wert(), treuhaenderId.strip());
        if (!treuhaender.rollen().contains(Rolle.TREUHAENDER)) {
            throw new FachFehler(Fehlercode.NICHT_GEFUNDEN);
        }
    }
}
