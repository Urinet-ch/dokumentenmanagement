package ch.urinet.archiv.benutzer.application;

import ch.urinet.archiv.benutzer.domain.BenutzerStatus;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.domain.IpAdresse;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.protokoll.domain.ProtokollDetails;
import ch.urinet.archiv.protokoll.domain.ZugriffEintrag;
import ch.urinet.archiv.sicherheit.application.Berechtigung;
import ch.urinet.archiv.sicherheit.application.TokenWiderruf;
import ch.urinet.archiv.sicherheit.domain.Aktion;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.sicherheit.domain.Vergaberegeln;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

@ApplicationScoped
public class BenutzerZugangZuruecksetzen {
    private static final Logger LOG = Logger.getLogger(BenutzerZugangZuruecksetzen.class);
    private static final String VORGANG = "ZUGANG_ZURUECKSETZEN";
    private static final Set<IdentitaetsDienst.ErforderlicheAktion> AKTIONEN = Set.of(
            IdentitaetsDienst.ErforderlicheAktion.UPDATE_PASSWORD, IdentitaetsDienst.ErforderlicheAktion.CONFIGURE_TOTP);

    private final IdentitaetsDienst identitaet;
    private final BenutzerStatusSpeicher status;
    private final BenutzerEinladungSpeicher einladungen;
    private final BenutzerAktivitaet aktivitaet;
    private final VerwaltungVorgang vorgang;
    private final VerwaltungTransaktionen transaktionen;
    private final Berechtigung berechtigung;
    private final StepUp stepUp;
    private final TokenWiderruf tokenWiderruf;
    private final Duration gueltigkeit;

    public BenutzerZugangZuruecksetzen(IdentitaetsDienst identitaet, BenutzerStatusSpeicher status,
                                      BenutzerEinladungSpeicher einladungen, BenutzerAktivitaet aktivitaet,
                                      VerwaltungVorgang vorgang,
                                      VerwaltungTransaktionen transaktionen, Berechtigung berechtigung,
                                      StepUp stepUp, TokenWiderruf tokenWiderruf,
                                      @ConfigProperty(name = "archiv.verwaltung.einladung-gueltigkeit",
                                              defaultValue = "PT24H") Duration gueltigkeit) {
        if (gueltigkeit.isZero() || gueltigkeit.isNegative() || gueltigkeit.compareTo(Duration.ofDays(7)) > 0) {
            throw new IllegalArgumentException("Ungültige Einladungsgültigkeit");
        }
        this.identitaet = identitaet;
        this.status = status;
        this.einladungen = einladungen;
        this.aktivitaet = aktivitaet;
        this.vorgang = vorgang;
        this.transaktionen = transaktionen;
        this.berechtigung = berechtigung;
        this.stepUp = stepUp;
        this.tokenWiderruf = tokenWiderruf;
        this.gueltigkeit = gueltigkeit;
    }

    /**
     * Auch für gesperrte Konten (Requirement 3.19): Die Sperre fällt erst mit dem Abschluss des Vorgangs. Bis dahin und
     * bei jedem Fehler bleiben das Konto in Keycloak deaktiviert und der Sperrvermerk im Archiv bestehen.
     * {@code ifMatch} ist der ETag der Ansicht, auf der die Bestätigung beruht; er enthält den Status.
     */
    public void ausfuehren(MandantCode mandant, Benutzer akteur, String id, String ifMatch, Optional<IpAdresse> ip) {
        berechtigung.aktion(akteur, Aktion.A22);
        stepUp.pruefen();
        BenutzerAendern.ifMatchPruefen(ifMatch);
        UUID ziel;
        try {
            ziel = UUID.fromString(id);
            if (!ziel.toString().equalsIgnoreCase(id)) {
                throw new IllegalArgumentException("Ungültige Kennung");
            }
        } catch (IllegalArgumentException e) {
            throw new FachFehler(Fehlercode.NICHT_GEFUNDEN);
        }
        UUID vorgangId = UUID.randomUUID();
        AtomicReference<IdentitaetsDienst.Benutzer> gefunden = new AtomicReference<>();
        AtomicReference<BenutzerStatus> bisher = new AtomicReference<>();
        AtomicReference<IdentitaetsDienst.Zugangserneuerung> erneuerung = new AtomicReference<>();
        vorgang.ausfuehren(mandant,
                eintrag(akteur, ip, vorgangId, ziel, ProtokollDetails.Verwaltungsphase.ANGEFRAGT, null, null),
                () -> {
                    var benutzer = identitaet.benutzerLesen(mandant.wert(), id);
                    BenutzerStatus zustand = BenutzerLesen.status(benutzer, status);
                    if (!ifMatch.equals("\"" + BenutzerLesen.etag(benutzer, zustand, aktivitaet.lesen(id)) + "\"")) {
                        throw new FachFehler(Fehlercode.VERSION_KONFLIKT);
                    }
                    if (benutzer.rollen().size() > 1) {
                        throw new FachFehler(Fehlercode.STATUS_KONFLIKT);
                    }
                    Rolle rolle = benutzer.rollen().stream().findFirst().orElse(null);
                    if (Vergaberegeln.pruefeSelbstzugriff(akteur, id,
                            Vergaberegeln.Selbstaktion.ZUGANG_ZURUECKSETZEN)
                            != Vergaberegeln.Pruefung.ERLAUBT) {
                        berechtigung.eskalationVerweigern(akteur, Aktion.A22);
                    }
                    if (zustand != BenutzerStatus.AKTIV && zustand != BenutzerStatus.EINGELADEN
                            && zustand != BenutzerStatus.GESPERRT) {
                        throw new FachFehler(Fehlercode.STATUS_KONFLIKT);
                    }
                    if (rolle == Rolle.INHABER && benutzer.aktiv() && benutzer.aktionen().isEmpty()
                            && identitaet.inhaberZaehlen(mandant.wert()) <= 1) {
                        throw new FachFehler(Fehlercode.LETZTER_INHABER);
                    }
                    gefunden.set(benutzer);
                    bisher.set(zustand);
                }, () -> {
                    var aktionen = EnumSet.noneOf(IdentitaetsDienst.ErforderlicheAktion.class);
                    aktionen.addAll(gefunden.get().aktionen());
                    aktionen.addAll(AKTIONEN);
                    tokenWiderruf.setzen(id, Instant.now());
                    if (bisher.get() == BenutzerStatus.GESPERRT) {
                        sperreVorbereiten(mandant, akteur, id);
                    }
                    var erledigt = identitaet.zugangErneuern(mandant.wert(), id, aktionen, gueltigkeit);
                    tokenWiderruf.setzen(id, Instant.now());
                    erneuerung.set(erledigt);
                    return erledigt;
                }, fehler -> {
                    // Requirement 3.13 verlangt das erneute Sperren auch nach einem fehlgeschlagenen Reset aktiver Konten.
                    trotzFehler(fehler, vorgangId, "KONTO_DEAKTIVIEREN",
                            () -> identitaet.aktivieren(mandant.wert(), id, false));
                    trotzFehler(fehler, vorgangId, "SITZUNGEN_BEENDEN",
                            () -> identitaet.sitzungenBeenden(mandant.wert(), id));
                    trotzFehler(fehler, vorgangId, "TOKEN_WIDERRUF", () -> tokenWiderruf.setzen(id, Instant.now()));
                    return VerwaltungVorgang.Kompensation.UNKLAR;
                }, ignoriert -> {
                    einladungen.speichern(id, erneuerung.get().einladungSeit(), gueltigkeit);
                    if (bisher.get() == BenutzerStatus.GESPERRT) {
                        status.entfernen(id);
                    }
                },
                erledigt -> eintrag(akteur, ip, vorgangId, ziel, ProtokollDetails.Verwaltungsphase.ABGESCHLOSSEN,
                        erledigt.entferntePasskeys(), bisher.get() == BenutzerStatus.GESPERRT ? true : null));
    }

    /** Ein Schritt der Kompensation darf die folgenden nicht verhindern (z. B. Datenbank aus, Keycloak erreichbar). */
    private static void trotzFehler(RuntimeException ursache, UUID vorgangId, String schrittName, Runnable schritt) {
        try {
            schritt.run();
        } catch (RuntimeException e) {
            LOG.warnf("Vorgang %s (%s): Kompensationsschritt %s fehlgeschlagen (%s).", vorgangId, VORGANG,
                    schrittName, e.getClass().getSimpleName());
            if (e != ursache) {
                ursache.addSuppressed(e);
            }
        }
    }

    private void sperreVorbereiten(MandantCode mandant, Benutzer akteur, String id) {
        if (status.lesen(id).isEmpty()) {
            // nur in Keycloak deaktiviert, z. B. nach einem gescheiterten Zurücksetzen: Vermerk vor jeder Aktivierung
            transaktionen.neu(() -> status.setzen(id, new BenutzerStatusSpeicher.Eintrag(BenutzerStatus.GESPERRT,
                    Instant.now(), ProtokollDetails.Verwaltungsgrund.SONSTIGES, akteur.id())));
        }
        identitaet.aktivieren(mandant.wert(), id, false);
        identitaet.sperreAufheben(mandant.wert(), id);
    }

    private static ZugriffEintrag eintrag(Benutzer akteur, Optional<IpAdresse> ip, UUID vorgangId, UUID ziel,
                                          ProtokollDetails.Verwaltungsphase phase, Integer passkeys,
                                          Boolean vorherGesperrt) {
        var details = new ProtokollDetails.Verwaltung(vorgangId, phase, ziel,
                ProtokollDetails.Verwaltungsvorgang.ZUGANG_ZURUECKSETZEN, null, null, List.of(), null, null, null, passkeys,
                vorherGesperrt);
        return new ZugriffEintrag(Optional.of(akteur.id()), Optional.of(akteur.rolle().name()),
                ProtokollAktion.BENUTZER_AENDERN, Optional.empty(), ip, ProtokollDetails.verwaltung(details));
    }
}
