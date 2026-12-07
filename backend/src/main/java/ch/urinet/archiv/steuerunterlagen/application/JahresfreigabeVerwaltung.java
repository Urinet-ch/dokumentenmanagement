package ch.urinet.archiv.steuerunterlagen.application;

import ch.urinet.archiv.benutzer.application.BenutzerLesen;
import ch.urinet.archiv.benutzer.domain.BenutzerStatus;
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
import java.util.regex.Pattern;

/** Erteilen und Widerrufen einer Jahresfreigabe; Dokument- und Schreibrechte bleiben unberührt. */
@ApplicationScoped
public class JahresfreigabeVerwaltung {

    private static final Pattern BENUTZER_ID = Pattern.compile("(?!\\.+$)[A-Za-z0-9._~-]{1,200}");
    private final JahresfreigabeRepository repository;
    private final BenutzerLesen benutzerLesen;
    private final Clock uhr;

    @Inject
    public JahresfreigabeVerwaltung(JahresfreigabeRepository repository, BenutzerLesen benutzerLesen) {
        this(repository, benutzerLesen, Clock.systemUTC());
    }

    JahresfreigabeVerwaltung(JahresfreigabeRepository repository, BenutzerLesen benutzerLesen, Clock uhr) {
        this.repository = Objects.requireNonNull(repository, "repository");
        this.benutzerLesen = Objects.requireNonNull(benutzerLesen, "benutzerLesen");
        this.uhr = Objects.requireNonNull(uhr, "uhr");
    }

    @Transactional
    public void freigeben(Benutzer akteur, MandantCode mandant, int jahr, String treuhaenderId) {
        String id = pruefen(akteur, mandant, jahr, treuhaenderId);
        repository.freigeben(mandant, jahr, id, akteur.id(), Instant.now(uhr));
    }

    @Transactional
    public void widerrufen(Benutzer akteur, MandantCode mandant, int jahr, String treuhaenderId) {
        String id = pruefen(akteur, mandant, jahr, treuhaenderId);
        repository.widerrufen(mandant, jahr, id, akteur.id(), Instant.now(uhr));
    }

    private String pruefen(Benutzer akteur, MandantCode mandant, int jahr, String treuhaenderId) {
        if (akteur == null || akteur.rolle() != Rolle.INHABER) {
            throw new FachFehler(Fehlercode.NICHT_ERLAUBT);
        }
        String id = treuhaenderId == null ? "" : treuhaenderId.strip();
        if (mandant == null || jahr < 1 || jahr > 9999 || !BENUTZER_ID.matcher(id).matches()) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        try {
            BenutzerLesen.BenutzerAnsicht ziel = benutzerLesen.lesen(id);
            if (!id.equals(ziel.id()) || ziel.status() != BenutzerStatus.AKTIV || ziel.rollenkonflikt()
                    || !ziel.rollen().contains(Rolle.TREUHAENDER)) {
                throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
            }
        } catch (FachFehler fehler) {
            if (fehler.code() == Fehlercode.NICHT_GEFUNDEN) {
                throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
            }
            throw fehler;
        }
        return id;
    }
}
