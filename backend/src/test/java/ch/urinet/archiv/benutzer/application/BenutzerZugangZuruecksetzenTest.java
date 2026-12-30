package ch.urinet.archiv.benutzer.application;

import ch.urinet.archiv.benutzer.adapter.out.stub.IdentitaetsDienstStub;
import ch.urinet.archiv.benutzer.domain.BenutzerStatus;
import ch.urinet.archiv.gemeinsam.LogMitschnitt;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.gemeinsam.domain.StepUpNoetig;
import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.application.ZugriffProtokoll;
import ch.urinet.archiv.protokoll.domain.ProtokollDetails;
import ch.urinet.archiv.protokoll.domain.ProtokollDetails.Verwaltungsgrund;
import ch.urinet.archiv.protokoll.domain.ProtokollDetails.Verwaltungsphase;
import ch.urinet.archiv.protokoll.domain.ZugriffEintrag;
import ch.urinet.archiv.sicherheit.application.Berechtigung;
import ch.urinet.archiv.sicherheit.application.TokenWiderruf;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Zugang zurücksetzen bei gesperrten Konten (Spec 06, Requirement 3.19), Reihenfolge und Fehlerfälle. */
@Tag("req-3.19")
class BenutzerZugangZuruecksetzenTest {
    private static final MandantCode MANDANT = new MandantCode("urinet");

    private static final BenutzerAktivitaet AKTIVITAET =
            id -> new BenutzerAktivitaet.Angaben(null, null, null);

    private final List<String> aufrufe = new ArrayList<>();
    private final List<ProtokollDetails.Verwaltung> protokoll = new ArrayList<>();
    private final Map<String, BenutzerStatusSpeicher.Eintrag> vermerke = new HashMap<>();
    private boolean versandFehler;
    private boolean speicherFehler;
    private boolean stepUpFehlt;
    private boolean widerrufFehlerNachVersand;
    private boolean widerrufFehlerBeimZweiten;
    private boolean sitzungsFehlerNachVersand;
    private boolean statusSpeicherFehler;
    private boolean einladungGespeichert;
    private int widerrufe;
    private String vorbereitungsFehler = "";
    private boolean aktivOhneVermerk;
    private String ziel;
    private IdentitaetsDienstStub identitaet;

    @BeforeEach
    void vorbereiten() {
        identitaet = new IdentitaetsDienstStub() {
            @Override
            public synchronized void aktivieren(String mandant, String id, boolean aktiv) {
                aufrufe.add("aktiv:" + aktiv);
                if (!aktiv && vorbereitungsFehler.equals("deaktivieren")) {
                    vorbereitungsFehler = "";
                    throw new IllegalStateException("synthetischer Vorbereitungsfehler");
                }
                aktivOhneVermerk |= aktiv && !vermerke.containsKey(id);
                super.aktivieren(mandant, id, aktiv);
            }

            @Override
            public synchronized void sperreAufheben(String mandant, String id) {
                aufrufe.add("fehlversuche");
                assertThat(benutzerLesen(mandant, id).aktiv()).isFalse();
                if (vorbereitungsFehler.equals("fehlversuche")) {
                    throw new IllegalStateException("synthetischer Vorbereitungsfehler");
                }
                super.sperreAufheben(mandant, id);
            }

            @Override
            public synchronized void sitzungenBeenden(String mandant, String id) {
                if (aufrufe.contains("versand")) {
                    aufrufe.add("sitzungen");
                    if (sitzungsFehlerNachVersand) {
                        throw new FachFehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
                    }
                }
                super.sitzungenBeenden(mandant, id);
            }

            @Override
            public synchronized int passkeysEntfernen(String mandant, String id) {
                aufrufe.add("zugangsdaten");
                return super.passkeysEntfernen(mandant, id);
            }

            @Override
            public synchronized void einladen(String mandant, String id, Set<ErforderlicheAktion> aktionen,
                                              Duration gueltigkeit) {
                aufrufe.add("versand");
                if (versandFehler) {
                    throw new IllegalStateException("synthetischer Versandfehler");
                }
                super.einladen(mandant, id, aktionen, gueltigkeit);
            }
        };
        ziel = konto("ziel", Rolle.MITARBEITER);
    }

    @Test
    void gesperrtesKontoWirdErstNachDemEntfernenDerZugangsdatenAktiviert() {
        sperren(ziel);

        zuruecksetzen(ziel);

        assertThat(aufrufe).containsExactly("widerruf:1", "aktiv:false", "fehlversuche", "aktiv:false",
                "zugangsdaten", "aktiv:true", "versand", "widerruf:2", "vermerk:entfernt");
        assertThat(status(ziel)).isEqualTo(BenutzerStatus.EINGELADEN);
        assertThat(protokoll).extracting(ProtokollDetails.Verwaltung::phase)
                .containsExactly(Verwaltungsphase.ANGEFRAGT, Verwaltungsphase.ABGESCHLOSSEN);
        assertThat(protokoll.getLast().vorherGesperrt()).isTrue();
        assertThat(aktivOhneVermerk).isFalse();
    }

    @Test
    void aktivesKontoBehaeltDenBisherigenAblaufOhneAngabeZurSperre() {
        zuruecksetzen(ziel);

        assertThat(aufrufe).containsExactly("widerruf:1", "aktiv:false", "zugangsdaten", "aktiv:true",
                "versand", "widerruf:2");
        assertThat(einladungGespeichert).isTrue();
        assertThat(protokoll.getLast().vorherGesperrt()).isNull();
    }

    @Test
    void versandfehlerLaesstDasKontoDeaktiviertUndGesperrt() {
        sperren(ziel);
        versandFehler = true;

        assertThatThrownBy(() -> zuruecksetzen(ziel)).hasMessage("synthetischer Versandfehler");

        bleibtGesperrt();
    }

    @Test
    void speicherfehlerNachDemVersandDeaktiviertDasKontoWieder() {
        sperren(ziel);
        speicherFehler = true;

        assertThatThrownBy(() -> zuruecksetzen(ziel)).isInstanceOf(FachFehler.class);

        assertThat(aufrufe).endsWith("versand", "widerruf:2", "aktiv:false", "sitzungen", "widerruf:3");
        bleibtGesperrt();
    }

    @Test
    void speicherfehlerNachDemVersandDeaktiviertAuchEinBisherAktivesKonto() {
        speicherFehler = true;

        assertThatThrownBy(() -> zuruecksetzen(ziel)).isInstanceOf(FachFehler.class);

        assertThat(aufrufe).endsWith("versand", "widerruf:2", "aktiv:false", "sitzungen", "widerruf:3");
        assertThat(identitaet.benutzerLesen(MANDANT.wert(), ziel).aktiv()).isFalse();
        assertThat(status(ziel)).isEqualTo(BenutzerStatus.GESPERRT);
    }

    @Test
    void weitererWiderrufGehoertZumAbschluss() {
        widerrufFehlerBeimZweiten = true;

        assertThatThrownBy(() -> zuruecksetzen(ziel))
                .isInstanceOf(FachFehler.class);

        assertThat(aufrufe).containsExactly("widerruf:1", "aktiv:false", "zugangsdaten", "aktiv:true",
                "versand", "widerruf:2", "aktiv:false", "sitzungen", "widerruf:3");
        assertThat(einladungGespeichert).isFalse();
        assertThat(identitaet.benutzerLesen(MANDANT.wert(), ziel).aktiv()).isFalse();
        assertThat(protokoll.getLast().phase()).isEqualTo(Verwaltungsphase.UNKLAR);
    }

    @Test
    void gescheiterterWiderrufVerhindertDasDeaktivierenNicht() {
        sperren(ziel);
        speicherFehler = true;
        widerrufFehlerNachVersand = true;

        try (var log = LogMitschnitt.starten()) {
            assertThatThrownBy(() -> zuruecksetzen(ziel)).isInstanceOfSatisfying(FachFehler.class,
                    f -> assertThat(f.getSuppressed()).isEmpty());

            String vorgangId = protokoll.getFirst().vorgangId().toString();
            assertThat(log.eintraege()).extracting(log::nachricht).containsExactly(
                    "Vorgang " + vorgangId + " (ZUGANG_ZURUECKSETZEN): Kompensationsschritt TOKEN_WIDERRUF "
                            + "fehlgeschlagen (FachFehler).");
            assertThat(log.volltext()).doesNotContain(ziel);
            assertThat(aufrufe).endsWith("versand", "widerruf:2", "aktiv:false", "sitzungen", "widerruf:3");
            bleibtGesperrt();
        }
    }

    @Test
    void gescheitertesSitzungsendeVerhindertDenWiderrufNicht() {
        sperren(ziel);
        speicherFehler = true;
        sitzungsFehlerNachVersand = true;
        widerrufFehlerNachVersand = true;

        try (var log = LogMitschnitt.starten()) {
            assertThatThrownBy(() -> zuruecksetzen(ziel)).isInstanceOfSatisfying(FachFehler.class,
                    f -> assertThat(f.getSuppressed()).isEmpty());

            String vorgangId = protokoll.getFirst().vorgangId().toString();
            assertThat(log.eintraege()).extracting(log::nachricht).containsExactly(
                    "Vorgang " + vorgangId + " (ZUGANG_ZURUECKSETZEN): Kompensationsschritt SITZUNGEN_BEENDEN "
                            + "fehlgeschlagen (FachFehler).",
                    "Vorgang " + vorgangId + " (ZUGANG_ZURUECKSETZEN): Kompensationsschritt TOKEN_WIDERRUF "
                            + "fehlgeschlagen (FachFehler).");
            assertThat(log.volltext()).doesNotContain(ziel);
            assertThat(aufrufe).endsWith("versand", "widerruf:2", "aktiv:false", "sitzungen", "widerruf:3");
            bleibtGesperrt();
        }
    }

    @Test
    void fehlerBeimVorbereitenLaesstDasKontoGesperrtOhneVersand() {
        for (String schritt : List.of("deaktivieren", "fehlversuche")) {
            sperren(ziel);
            vorbereitungsFehler = schritt;

            assertThatThrownBy(() -> zuruecksetzen(ziel)).hasMessage("synthetischer Vorbereitungsfehler");

            assertThat(aufrufe).doesNotContain("versand", "zugangsdaten", "aktiv:true");
            assertThat(aufrufe).endsWith("aktiv:false", "widerruf:2");
            bleibtGesperrt();
            vorbereitungsFehler = "";
        }
    }

    @Test
    void fehlerBeimSpeichernDesSperrvermerksVerhindertDasZuruecksetzen() {
        identitaet.aktivieren(MANDANT.wert(), ziel, false);
        aufrufe.clear();
        statusSpeicherFehler = true;

        assertThat(status(ziel)).isEqualTo(BenutzerStatus.GESPERRT);
        assertThatThrownBy(() -> zuruecksetzen(ziel)).hasMessage("synthetischer Vermerkfehler");

        assertThat(aufrufe).doesNotContain("fehlversuche", "zugangsdaten", "aktiv:true", "versand");
        assertThat(identitaet.benutzerLesen(MANDANT.wert(), ziel).aktiv()).isFalse();
        assertThat(status(ziel)).isEqualTo(BenutzerStatus.GESPERRT);
        assertThat(protokoll.getLast().phase()).isEqualTo(Verwaltungsphase.UNKLAR);
    }

    @Test
    void nurInKeycloakDeaktiviertesKontoErhaeltDenVermerkVorDerAktivierung() {
        identitaet.aktivieren(MANDANT.wert(), ziel, false);
        versandFehler = true;

        assertThatThrownBy(() -> zuruecksetzen(ziel)).hasMessage("synthetischer Versandfehler");
        bleibtGesperrt();
        assertThat(aktivOhneVermerk).isFalse();

        versandFehler = false;
        zuruecksetzen(ziel);
        assertThat(status(ziel)).isEqualTo(BenutzerStatus.EINGELADEN);
        assertThat(aktivOhneVermerk).isFalse();
    }

    @Test
    void nachDerAnsichtGesetzteSperreWirdNichtAufgehoben() {
        String veraltet = version(ziel);
        sperren(ziel);

        assertThatThrownBy(() -> zuruecksetzen(ziel, veraltet)).isInstanceOfSatisfying(FachFehler.class,
                f -> assertThat(f.code()).isEqualTo(Fehlercode.VERSION_KONFLIKT));
        assertThatThrownBy(() -> zuruecksetzen(ziel, null)).isInstanceOfSatisfying(FachFehler.class,
                f -> assertThat(f.code()).isEqualTo(Fehlercode.VERSION_FEHLT));

        assertThat(aufrufe).isEmpty();
        assertThat(protokoll).isEmpty();
        assertThat(status(ziel)).isEqualTo(BenutzerStatus.GESPERRT);
    }

    @Test
    void deaktiviertesKontoBleibtAbgelehnt() {
        identitaet.aktivieren(MANDANT.wert(), ziel, false);
        vermerke.put(ziel, eintrag(BenutzerStatus.DEAKTIVIERT));
        aufrufe.clear();

        fehler(ziel, Fehlercode.STATUS_KONFLIKT);

        assertThat(aufrufe).isEmpty();
        assertThat(status(ziel)).isEqualTo(BenutzerStatus.DEAKTIVIERT);
    }

    @Test
    void letzterAktiverInhaberUndEigenesKontoBleibenGeschuetzt() {
        String inhaber = konto("inhaber", Rolle.INHABER);
        fehler(inhaber, Fehlercode.LETZTER_INHABER);

        String eigenes = konto("akteur", Rolle.INHABER);
        sperren(eigenes);
        assertThatThrownBy(() -> dienst().ausfuehren(MANDANT, new Benutzer(eigenes, Rolle.INHABER), eigenes,
                version(eigenes), Optional.empty())).isInstanceOfSatisfying(FachFehler.class,
                        f -> assertThat(f.code()).isEqualTo(Fehlercode.ESKALATION_VERBOTEN));
        assertThat(status(eigenes)).isEqualTo(BenutzerStatus.GESPERRT);
        assertThat(aufrufe).isEmpty();
    }

    @Test
    void gesperrterInhaberZaehltNichtAlsLetzterAktiverInhaber() {
        konto("verbleibend", Rolle.INHABER);
        String inhaber = konto("inhaber", Rolle.INHABER);
        sperren(inhaber);

        zuruecksetzen(inhaber);

        assertThat(status(inhaber)).isEqualTo(BenutzerStatus.EINGELADEN);
        assertThat(identitaet.inhaberZaehlen(MANDANT.wert())).isEqualTo(1);
    }

    @Test
    void ohneStepUpOderRechtBleibtDieSperreBestehen() {
        sperren(ziel);
        stepUpFehlt = true;
        assertThatThrownBy(() -> zuruecksetzen(ziel)).isInstanceOf(StepUpNoetig.class);
        stepUpFehlt = false;
        assertThatThrownBy(() -> dienst().ausfuehren(MANDANT, new Benutzer("m", Rolle.MITARBEITER), ziel,
                version(ziel), Optional.empty())).isInstanceOf(FachFehler.class);

        assertThat(aufrufe).isEmpty();
        assertThat(status(ziel)).isEqualTo(BenutzerStatus.GESPERRT);
    }

    private void bleibtGesperrt() {
        assertThat(identitaet.benutzerLesen(MANDANT.wert(), ziel).aktiv()).isFalse();
        assertThat(vermerke.get(ziel).status()).isEqualTo(BenutzerStatus.GESPERRT);
        assertThat(protokoll.getLast().phase()).isEqualTo(Verwaltungsphase.UNKLAR);
    }

    private void fehler(String id, Fehlercode code) {
        assertThatThrownBy(() -> zuruecksetzen(id)).isInstanceOfSatisfying(FachFehler.class,
                f -> assertThat(f.code()).isEqualTo(code));
    }

    private String konto(String name, Rolle rolle) {
        String id = identitaet.anlegen(MANDANT.wert(), new IdentitaetsDienst.Neuanlage(name,
                name + "@example.invalid", "Test", "Person"), rolle);
        identitaet.einladen(MANDANT.wert(), id, Set.of(), Duration.ofHours(1));
        aufrufe.clear();
        return id;
    }

    private void sperren(String id) {
        identitaet.aktivieren(MANDANT.wert(), id, false);
        vermerke.put(id, eintrag(BenutzerStatus.GESPERRT));
        aufrufe.clear();
        widerrufe = 0;
        einladungGespeichert = false;
    }

    private static BenutzerStatusSpeicher.Eintrag eintrag(BenutzerStatus status) {
        return new BenutzerStatusSpeicher.Eintrag(status, Instant.now(), Verwaltungsgrund.SICHERHEIT, "akteur");
    }

    private BenutzerStatus status(String id) {
        return BenutzerLesen.status(identitaet.benutzerLesen(MANDANT.wert(), id), speicher());
    }

    private void zuruecksetzen(String id) {
        zuruecksetzen(id, version(id));
    }

    private void zuruecksetzen(String id, String ifMatch) {
        dienst().ausfuehren(MANDANT, new Benutzer(UUID.randomUUID().toString(), Rolle.INHABER), id, ifMatch,
                Optional.empty());
    }

    private String version(String id) {
        return "\"" + BenutzerLesen.etag(identitaet.benutzerLesen(MANDANT.wert(), id), status(id),
                AKTIVITAET.lesen(id)) + "\"";
    }

    private BenutzerZugangZuruecksetzen dienst() {
        VerwaltungTransaktionen transaktionen = new VerwaltungTransaktionen(null) {
            @Override
            public boolean aktiv() {
                return false;
            }

            @Override
            public void neu(Runnable arbeit) {
                var vorher = Map.copyOf(vermerke);
                try {
                    arbeit.run();
                } catch (RuntimeException e) {
                    vermerke.clear();
                    vermerke.putAll(vorher);
                    throw e;
                }
            }
        };
        MandantAufloesung aufloesung = new MandantAufloesung(null, null, null) {
            @Override
            public String schema() {
                return MANDANT.schema();
            }
        };
        VerwaltungVorgang vorgang = new VerwaltungVorgang(ersatz(Vorgangssperre.class), ersatz(VerwaltungGrenzen.class),
                ersatz(ZugriffProtokoll.class), aufloesung, code -> Optional.of(code.schema()), transaktionen);
        return new BenutzerZugangZuruecksetzen(identitaet, speicher(), (id, versendetAm, gueltigkeit) -> {
            if (speicherFehler) {
                throw new FachFehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
            }
            einladungGespeichert = true;
        }, AKTIVITAET, vorgang, transaktionen, new Berechtigung(null, (benutzer, rolle, aktion, dokument, grund) -> { }), () -> {
            if (stepUpFehlt) {
                throw new StepUpNoetig(300);
            }
        }, widerruf(), Duration.ofHours(24));
    }

    private TokenWiderruf widerruf() {
        return new TokenWiderruf() {
            @Override
            public boolean widerrufen(String benutzer, Instant ausgestellt) {
                return false;
            }

            @Override
            public void setzen(String benutzer, Instant ab) {
                int aufruf = ++widerrufe;
                aufrufe.add("widerruf:" + aufruf);
                if (aufruf == 2 && widerrufFehlerBeimZweiten) {
                    throw new FachFehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
                }
                if (aufrufe.contains("versand")) {
                    if (widerrufFehlerNachVersand) {
                        throw new FachFehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
                    }
                }
            }

            @Override
            public int aufraeumen(Instant vor) {
                return 0;
            }
        };
    }

    private BenutzerStatusSpeicher speicher() {
        return new BenutzerStatusSpeicher() {
            @Override
            public Optional<Eintrag> lesen(String benutzer) {
                return Optional.ofNullable(vermerke.get(benutzer));
            }

            @Override
            public void setzen(String benutzer, Eintrag eintrag) {
                if (statusSpeicherFehler) {
                    throw new IllegalStateException("synthetischer Vermerkfehler");
                }
                vermerke.put(benutzer, eintrag);
            }

            @Override
            public boolean entfernen(String benutzer) {
                aufrufe.add("vermerk:entfernt");
                return vermerke.remove(benutzer) != null;
            }
        };
    }

    /** Sperre gelingt immer, Protokolleinträge werden aufgezeichnet, alles Übrige bleibt ohne Wirkung. */
    private <T> T ersatz(Class<T> typ) {
        return typ.cast(Proxy.newProxyInstance(typ.getClassLoader(), new Class<?>[] {typ}, (proxy, methode, argumente) -> {
            if (argumente != null && argumente[0] instanceof ZugriffEintrag eintrag) {
                protokoll.add(eintrag.details().verwaltung());
            }
            return methode.getReturnType() == boolean.class ? true : null;
        }));
    }
}
