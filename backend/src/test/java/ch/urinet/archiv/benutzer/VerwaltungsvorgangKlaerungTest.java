package ch.urinet.archiv.benutzer;

import ch.urinet.archiv.benutzer.adapter.in.kommando.VerwaltungVorgangKommando;
import ch.urinet.archiv.benutzer.application.IdentitaetsDienst;
import ch.urinet.archiv.benutzer.application.IdentitaetsDienst.Zielzustand;
import ch.urinet.archiv.benutzer.adapter.out.stub.IdentitaetsDienstStub;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.mandant.adapter.out.anmeldung.AnmeldungMandantAdapter;
import ch.urinet.archiv.mandant.application.MandantAusAnmeldung;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.application.MandantRegister;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.arc.ClientProxy;
import io.quarkus.test.junit.QuarkusMock;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class VerwaltungsvorgangKlaerungTest {

    private static final MandantCode MANDANT = new MandantCode("urinet");
    private String email;
    private String name;
    private String username;

    @Inject VerwaltungVorgangKommando kommando;
    @Inject IdentitaetsDienst identitaet;
    @Inject MandantProvisionierung provisionierung;
    @Inject MandantRegister register;
    @Inject AgroalDataSource datenquelle;
    @Inject AnmeldungMandantAdapter anmeldungAdapter;
    private AnmeldungMandantAdapter originalAnmeldung;

    private void mandantAnmelden() {
        originalAnmeldung = ClientProxy.unwrap(anmeldungAdapter);
        QuarkusMock.installMockForType(new AnmeldungMandantAdapter(null) {
            @Override
            public MandantAusAnmeldung.Ergebnis ermitteln() {
                return new MandantAusAnmeldung.Gueltig(VerwaltungsvorgangKlaerungTest.MANDANT);
            }
        }, AnmeldungMandantAdapter.class);
    }

    private void anmeldungWiederherstellen() {
        QuarkusMock.installMockForType(originalAnmeldung, AnmeldungMandantAdapter.class);
    }

    @Test
    void pruefenListetVorgangOhnePersonendatenUndAendertKeineSperre() throws Exception {
        vorbereiten(MANDANT);
        String ziel = benutzerAnlegen();
        UUID vorgang = vorgangAnlegen("UNKLAR", ziel);
        try {
            Ausgabe ausgabe = ausfuehren(List.of("vorgang", "pruefen", "--mandant", MANDANT.wert()));
            assertThat(ausgabe.exitCode()).isZero();
            assertThat(ausgabe.stdout()).contains(vorgang.toString(), ziel, "UNKLAR", "ANLEGEN", "alter=");
            assertThat(ausgabe.stdout()).doesNotContain(email, name, username);
            assertThat(ausgabe.stderr()).isEmpty();
            assertThat(phase(vorgang)).isEqualTo("UNKLAR");
        } finally {
            sperreEntfernen(MANDANT, vorgang);
        }
    }

    @Test
    void pruefenTrenntMandantenUndLaesstBeideSperrenUnveraendert() throws Exception {
        MandantCode anderer = new MandantCode("vhf-gsk");
        vorbereiten(MANDANT);
        vorbereiten(anderer);
        UUID erster = vorgangAnlegen(MANDANT, "UNKLAR", UUID.randomUUID().toString());
        UUID zweiter = null;
        try {
            zweiter = vorgangAnlegen(anderer, "UNKLAR", UUID.randomUUID().toString());
            Ausgabe urinet = ausfuehren(List.of("vorgang", "pruefen", "--mandant", MANDANT.wert()));
            Ausgabe vhf = ausfuehren(List.of("vorgang", "pruefen", "--mandant", anderer.wert()));
            assertThat(urinet.exitCode()).isZero();
            assertThat(vhf.exitCode()).isZero();
            assertThat(urinet.stdout()).contains(erster.toString()).doesNotContain(zweiter.toString());
            assertThat(vhf.stdout()).contains(zweiter.toString()).doesNotContain(erster.toString());
            assertThat(urinet.stderr()).isEmpty();
            assertThat(vhf.stderr()).isEmpty();
            assertThat(phase(MANDANT, erster)).isEqualTo("UNKLAR");
            assertThat(phase(anderer, zweiter)).isEqualTo("UNKLAR");
            assertThat(anzahlKlaerungen(erster)).isZero();
        } finally {
            sperreEntfernen(MANDANT, erster);
            if (zweiter != null) {
                sperreEntfernen(anderer, zweiter);
            }
        }
    }

    @Test
    void unbekannteRolleBlockiertDieListeOffenerVorgaengeNicht() throws Exception {
        vorbereiten(MANDANT);
        UUID mitUnbekannterRolle = vorgangAnlegen("UNKLAR", UUID.randomUUID().toString(),
                "ANLEGEN", "unbekannte-rolle");
        try {
            Ausgabe ausgabe = ausfuehren(List.of("vorgang", "pruefen", "--mandant", MANDANT.wert()));
            assertThat(ausgabe.exitCode()).isZero();
            assertThat(ausgabe.stdout()).contains("1 offene oder unklare Verwaltungsvorgänge.",
                    mitUnbekannterRolle.toString() + " UNKLAR", "rolle=UNBEKANNT");
            assertThat(phase(mitUnbekannterRolle)).isEqualTo("UNKLAR");
        } finally {
            sperreEntfernen(MANDANT, mitUnbekannterRolle);
        }
    }

    @Test
    void verworfenWirdBeiNochVorhandenemZielAbgelehnt() throws Exception {
        vorbereiten(MANDANT);
        String ziel = benutzerAnlegen();
        UUID vorgang = vorgangAnlegen("UNKLAR", ziel);
        try {
            Ausgabe ausgabe = ausfuehren(klaeren(MANDANT, vorgang, "verworfen"));
            assertThat(ausgabe.exitCode()).isEqualTo(1);
            assertThat(ausgabe.stderr()).contains("existiert noch", "--entscheid abgeschlossen");
            assertThat(ausgabe.stderr()).doesNotContain("Sie");
            assertThat(ausgabe.stderr()).doesNotContain(email, name, username);
            assertThat(phase(vorgang)).isEqualTo("UNKLAR");
            assertThat(anzahlKlaerungen(vorgang)).isZero();
        } finally {
            sperreEntfernen(MANDANT, vorgang);
        }
    }

    @Test
    void abgeschlossenProtokolliertUndEntferntSperreAtomarUndIdempotent() throws Exception {
        vorbereiten(MANDANT);
        String ziel = benutzerAnlegen();
        UUID vorgang = vorgangAnlegen("UNKLAR", ziel);
        try {
            mandantAnmelden();
            Ausgabe ausgabe = ausfuehren(klaeren(MANDANT, vorgang, "abgeschlossen"));
            assertThat(ausgabe.exitCode()).as("stderr: %s", ausgabe.stderr()).isZero();
            assertThat(ausgabe.stdout()).contains("geklärt; Sperre freigegeben");
            assertThat(ausgabe.stdout()).doesNotContain(email, name, username);
            assertThat(phase(vorgang)).isNull();
            assertThat(protokollPhase(vorgang)).isEqualTo("ABGESCHLOSSEN");
            assertThat(protokollGrund(vorgang)).isEqualTo("KORREKTUR");
            assertThat(protokollDetails(vorgang)).doesNotContain(email, name, username);
            assertThat(anzahlKlaerungen(vorgang)).isEqualTo(1);

            Ausgabe wiederholung = ausfuehren(klaeren(MANDANT, vorgang, "abgeschlossen"));
            assertThat(wiederholung.exitCode()).isZero();
            assertThat(wiederholung.stdout()).contains("war bereits geklärt");
            assertThat(anzahlKlaerungen(vorgang)).isEqualTo(1);

            Ausgabe gegenentscheid = ausfuehren(klaeren(MANDANT, vorgang, "verworfen"));
            assertThat(gegenentscheid.exitCode()).isEqualTo(1);
            assertThat(gegenentscheid.stderr()).contains("STATUS_KONFLIKT");
            assertThat(anzahlKlaerungen(vorgang)).isEqualTo(1);
        } finally {
            anmeldungWiederherstellen();
            originalAnmeldung = null;
            sperreEntfernen(MANDANT, vorgang);
        }
    }

    @Test
    void abgeschlossenWirdBeiFehlendemAnlagezielAbgelehnt() throws Exception {
        vorbereiten(MANDANT);
        UUID vorgang = vorgangAnlegen("UNKLAR", null);
        try {
            Ausgabe ausgabe = ausfuehren(klaeren(MANDANT, vorgang, "abgeschlossen"));
            assertThat(ausgabe.exitCode()).isEqualTo(1);
            assertThat(ausgabe.stderr()).contains("nicht eindeutig prüfbar", "manuell");
            assertThat(phase(vorgang)).isEqualTo("UNKLAR");
            assertThat(anzahlKlaerungen(vorgang)).isZero();
        } finally {
            sperreEntfernen(MANDANT, vorgang);
        }
    }

    @Test
    void fremderMandantGiltNichtAlsFehlendesAnlageziel() throws Exception {
        vorbereiten(MANDANT);
        MandantCode fremderMandant = new MandantCode("vhf-gsk");
        vorbereiten(fremderMandant);
        String ziel = benutzerAnlegen(fremderMandant);
        UUID vorgang = vorgangAnlegen("UNKLAR", ziel);
        try {
            Ausgabe ausgabe = ausfuehren(klaeren(MANDANT, vorgang, "verworfen"));
            assertThat(ausgabe.exitCode()).isEqualTo(1);
            assertThat(ausgabe.stderr()).contains("nicht eindeutig prüfbar", "manuell");
            assertThat(phase(vorgang)).isEqualTo("UNKLAR");
            assertThat(anzahlKlaerungen(vorgang)).isZero();
        } finally {
            sperreEntfernen(MANDANT, vorgang);
        }
    }

    @Test
    void nichtEindeutigeVorgangsartVerlangtManuellePruefung() throws Exception {
        vorbereiten(MANDANT);
        UUID vorgang = vorgangAnlegen("UNKLAR", UUID.randomUUID().toString(), "ANTRAG");
        try {
            Ausgabe ausgabe = ausfuehren(klaeren(MANDANT, vorgang, "abgeschlossen"));
            assertThat(ausgabe.exitCode()).isEqualTo(1);
            assertThat(ausgabe.stderr()).contains("nicht eindeutig prüfbar", "manuell");
            assertThat(phase(vorgang)).isEqualTo("UNKLAR");
            assertThat(anzahlKlaerungen(vorgang)).isZero();
        } finally {
            sperreEntfernen(MANDANT, vorgang);
        }
    }

    @Test
    void loeschenVerlangtFehlendesZielFuerAbschlussUndVorhandenesFuerVerwerfen() throws Exception {
        vorbereiten(MANDANT);
        String ziel = benutzerAnlegen();
        UUID mitZiel = vorgangAnlegen("UNKLAR", ziel, "LOESCHEN");
        UUID ohneZiel = null;
        UUID verworfenMitZiel = null;
        try {
            mandantAnmelden();
            Ausgabe abgeschlossenMitZiel = ausfuehren(klaeren(MANDANT, mitZiel, "abgeschlossen"));
            assertThat(abgeschlossenMitZiel.exitCode()).isEqualTo(1);
            assertThat(abgeschlossenMitZiel.stderr()).contains("nicht eindeutig prüfbar");
            assertThat(phase(mitZiel)).isEqualTo("UNKLAR");
            assertThat(anzahlKlaerungen(mitZiel)).isZero();
            sperreEntfernen(MANDANT, mitZiel);

            ohneZiel = vorgangAnlegen("UNKLAR", UUID.randomUUID().toString(), "LOESCHEN");
            Ausgabe abgeschlossenOhneZiel = ausfuehren(klaeren(MANDANT, ohneZiel, "abgeschlossen"));
            assertThat(abgeschlossenOhneZiel.exitCode()).isZero();
            assertThat(protokollPhase(ohneZiel)).isEqualTo("ABGESCHLOSSEN");
            assertThat(phase(ohneZiel)).isNull();

            verworfenMitZiel = vorgangAnlegen("UNKLAR", ziel, "LOESCHEN");
            Ausgabe verworfen = ausfuehren(klaeren(MANDANT, verworfenMitZiel, "verworfen"));
            assertThat(verworfen.exitCode()).isZero();
            assertThat(protokollPhase(verworfenMitZiel)).isEqualTo("FEHLGESCHLAGEN");
            assertThat(phase(verworfenMitZiel)).isNull();
            sperreEntfernen(MANDANT, ohneZiel);
            sperreEntfernen(MANDANT, verworfenMitZiel);
        } finally {
            anmeldungWiederherstellen();
            originalAnmeldung = null;
            sperreEntfernen(MANDANT, mitZiel);
            if (ohneZiel != null) {
                sperreEntfernen(MANDANT, ohneZiel);
            }
            if (verworfenMitZiel != null) {
                sperreEntfernen(MANDANT, verworfenMitZiel);
            }
        }
    }

    @Test
    void keycloakAusfallLaesstVorgangUndZielUnveraendert() throws Exception {
        vorbereiten(MANDANT);
        IdentitaetsDienst original = ClientProxy.unwrap(identitaet);
        var fehlerdienst = new IdentitaetsDienstStub() {
            @Override
            public Zielzustand zielzustandLesen(String mandant, String id) {
                throw new FachFehler(Fehlercode.IDENTITAETSDIENST_NICHT_ERREICHBAR);
            }
        };
        String ziel = fehlerdienst.anlegen(MANDANT.wert(),
                new IdentitaetsDienst.Neuanlage("synthetic.unreachable", "unreachable@example.invalid",
                        "Synthetic", "Person"), Rolle.MITARBEITER);
        UUID vorgang = vorgangAnlegen("UNKLAR", ziel);
        QuarkusMock.installMockForType(fehlerdienst, IdentitaetsDienst.class);
        try {
            mandantAnmelden();
            Ausgabe ausgabe = ausfuehren(klaeren(MANDANT, vorgang, "abgeschlossen"));
            assertThat(ausgabe.exitCode()).isEqualTo(3);
            assertThat(ausgabe.stderr()).contains("IDENTITAETSDIENST_NICHT_ERREICHBAR");
            assertThat(phase(vorgang)).isEqualTo("UNKLAR");
            assertThat(anzahlKlaerungen(vorgang)).isZero();
            assertThat(fehlerdienst.benutzerLesen(MANDANT.wert(), ziel).id()).isEqualTo(ziel);
        } finally {
            anmeldungWiederherstellen();
            originalAnmeldung = null;
            QuarkusMock.installMockForType(original, IdentitaetsDienst.class);
            sperreEntfernen(MANDANT, vorgang);
        }
    }

    @Test
    void anlegenAbgeschlossenPrueftDieErwarteteRolle() throws Exception {
        vorbereiten(MANDANT);
        String ziel = benutzerAnlegen();
        UUID vorgang = vorgangAnlegen("UNKLAR", ziel, "ANLEGEN", "treuhaender");
        try {
            mandantAnmelden();
            Ausgabe ausgabe = ausfuehren(klaeren(MANDANT, vorgang, "abgeschlossen"));
            assertThat(ausgabe.exitCode()).isEqualTo(1);
            assertThat(ausgabe.stderr()).contains("manuelle Prüfung erforderlich");
            assertThat(ausgabe.stderr()).doesNotContain("Sie");
            assertThat(phase(vorgang)).isEqualTo("UNKLAR");
            assertThat(anzahlKlaerungen(vorgang)).isZero();
        } finally {
            if (originalAnmeldung != null) {
                anmeldungWiederherstellen();
                originalAnmeldung = null;
            }
            sperreEntfernen(MANDANT, vorgang);
        }
    }

    @Test
    void passendeRolleErlaubtAbschluss() throws Exception {
        vorbereiten(MANDANT);
        String ziel = benutzerAnlegen();
        UUID vorgang = vorgangAnlegen("UNKLAR", ziel, "ANLEGEN", "mitarbeiter");
        try {
            mandantAnmelden();
            Ausgabe ausgabe = ausfuehren(klaeren(MANDANT, vorgang, "abgeschlossen"));
            assertThat(ausgabe.exitCode()).as("stderr: %s", ausgabe.stderr()).isZero();
            assertThat(ausgabe.stdout()).contains("geklärt; Sperre freigegeben");
            assertThat(phase(vorgang)).isNull();
            assertThat(protokollPhase(vorgang)).isEqualTo("ABGESCHLOSSEN");
        } finally {
            if (originalAnmeldung != null) {
                anmeldungWiederherstellen();
                originalAnmeldung = null;
            }
            sperreEntfernen(MANDANT, vorgang);
        }
    }

    @Test
    void vierAugenAnlageOhneAntragBleibtBeiManuellerPruefung() throws Exception {
        vorbereiten(MANDANT);
        String ziel = identitaet.anlegenOhneRolle(MANDANT.wert(),
                new IdentitaetsDienst.Neuanlage("synthetic.no-application",
                        "no-application@example.invalid", "Synthetic", "Person"));
        UUID vorgang = vorgangAnlegen("UNKLAR", ziel, "ANLEGEN", "inhaber");
        try {
            mandantAnmelden();
            Ausgabe ausgabe = ausfuehren(klaeren(MANDANT, vorgang, "abgeschlossen"));
            assertThat(ausgabe.exitCode()).isEqualTo(1);
            assertThat(ausgabe.stderr()).contains("manuelle Prüfung erforderlich");
            assertThat(identitaet.benutzerLesen(MANDANT.wert(), ziel).rollen()).isEmpty();
            assertThat(phase(vorgang)).isEqualTo("UNKLAR");
            assertThat(anzahlKlaerungen(vorgang)).isZero();
        } finally {
            if (originalAnmeldung != null) {
                anmeldungWiederherstellen();
                originalAnmeldung = null;
            }
            sperreEntfernen(MANDANT, vorgang);
        }
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "unbekannte-rolle")
    void anlegenOhneAntragMitFehlenderOderUnbekannterZielrolleBleibtGesperrt(String zielrolle) throws Exception {
        vorbereiten(MANDANT);
        String ziel = benutzerAnlegen();
        UUID vorgang = vorgangAnlegen("UNKLAR", ziel, "ANLEGEN", zielrolle);
        try {
            mandantAnmelden();
            Ausgabe ausgabe = ausfuehren(klaeren(MANDANT, vorgang, "abgeschlossen"));
            assertThat(ausgabe.exitCode()).isEqualTo(1);
            assertThat(ausgabe.stderr()).contains("manuelle Prüfung erforderlich");
            assertThat(phase(vorgang)).isEqualTo("UNKLAR");
            assertThat(anzahlKlaerungen(vorgang)).isZero();
        } finally {
            if (originalAnmeldung != null) {
                anmeldungWiederherstellen();
                originalAnmeldung = null;
            }
            sperreEntfernen(MANDANT, vorgang);
        }
    }

    @Test
    void vierAugenAnlageOhneRolleDarfNachAnlageAbgeschlossenWerden() throws Exception {
        vorbereiten(MANDANT);
        String ziel = identitaet.anlegenOhneRolle(MANDANT.wert(),
                new IdentitaetsDienst.Neuanlage("synthetic.no-role", "no-role@example.invalid", "Synthetic", "Person"));
        UUID vorgang = vorgangAnlegen("UNKLAR", ziel, "ANLEGEN", "inhaber");
        UUID antrag = vierAugenAntragAnlegen(ziel);
        try {
            mandantAnmelden();
            Ausgabe ausgabe = ausfuehren(klaeren(MANDANT, vorgang, "abgeschlossen"));
            assertThat(ausgabe.exitCode()).isZero();
            assertThat(identitaet.benutzerLesen(MANDANT.wert(), ziel).rollen()).isEmpty();
            assertThat(phase(vorgang)).isNull();
        } finally {
            if (originalAnmeldung != null) {
                anmeldungWiederherstellen();
                originalAnmeldung = null;
            }
            antragEntfernen(antrag);
            sperreEntfernen(MANDANT, vorgang);
        }
    }

    @Test
    void paralleleKlaerungLehntDenVerlierendenAufrufAb() throws Exception {
        vorbereiten(MANDANT);
        IdentitaetsDienst original = ClientProxy.unwrap(identitaet);
        CountDownLatch pruefungenGestartet = new CountDownLatch(2);
        CountDownLatch pruefungenFortsetzen = new CountDownLatch(1);
        var dienst = new IdentitaetsDienstStub() {
            @Override
            public Zielzustand zielzustandLesen(String mandant, String id) {
                pruefungenGestartet.countDown();
                try {
                    if (!pruefungenFortsetzen.await(10, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Parallele Zielprüfung nicht freigegeben");
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Parallele Zielprüfung unterbrochen", e);
                }
                return super.zielzustandLesen(mandant, id);
            }
        };
        String ziel = dienst.anlegen(MANDANT.wert(),
                new IdentitaetsDienst.Neuanlage("synthetic.parallel", "parallel@example.invalid",
                        "Synthetic", "Person"), Rolle.MITARBEITER);
        UUID vorgang = vorgangAnlegen("UNKLAR", ziel);
        QuarkusMock.installMockForType(dienst, IdentitaetsDienst.class);
        mandantAnmelden();
        var executor = Executors.newFixedThreadPool(2);
        try {
            Future<Ausgabe> erster = executor.submit(() -> ausfuehren(klaeren(MANDANT, vorgang, "abgeschlossen")));
            Future<Ausgabe> zweiter = executor.submit(() -> ausfuehren(klaeren(MANDANT, vorgang, "abgeschlossen")));
            assertThat(pruefungenGestartet.await(10, TimeUnit.SECONDS)).isTrue();
            pruefungenFortsetzen.countDown();
            Ausgabe ersterAusgabe = erster.get(15, TimeUnit.SECONDS);
            Ausgabe zweiteAusgabe = zweiter.get(15, TimeUnit.SECONDS);
            assertThat(List.of(ersterAusgabe.exitCode(), zweiteAusgabe.exitCode()))
                    .containsExactlyInAnyOrder(0, 1);
            Ausgabe fehlgeschlagen = ersterAusgabe.exitCode() == 1 ? ersterAusgabe : zweiteAusgabe;
            assertThat(fehlgeschlagen.stderr()).contains("STATUS_KONFLIKT");
            assertThat(anzahlKlaerungen(vorgang)).isEqualTo(1);
            assertThat(phase(vorgang)).isNull();
        } finally {
            pruefungenFortsetzen.countDown();
            executor.shutdownNow();
            anmeldungWiederherstellen();
            originalAnmeldung = null;
            QuarkusMock.installMockForType(original, IdentitaetsDienst.class);
            sperreEntfernen(MANDANT, vorgang);
        }
    }

    @Test
    void verworfenIstBeiFehlendemZielErlaubtUndFalscheMandantIdOderPhaseBleibenGesperrt() throws Exception {
        vorbereiten(MANDANT);
        MandantCode fremderMandant = new MandantCode("vhf-gsk");
        vorbereiten(fremderMandant);
        UUID ohneZiel = UUID.randomUUID();
        UUID vorgang = vorgangAnlegen("UNKLAR", ohneZiel.toString());
        UUID andererMandant = vorgangAnlegen(fremderMandant, "UNKLAR", UUID.randomUUID().toString());
        try {
            Ausgabe unbekannt = ausfuehren(klaeren(MANDANT, UUID.randomUUID(), "verworfen"));
            assertThat(unbekannt.exitCode()).isEqualTo(1);
            assertThat(unbekannt.stderr()).contains("STATUS_KONFLIKT");

            Ausgabe falscherMandant = ausfuehren(klaeren(fremderMandant, vorgang, "verworfen"));
            assertThat(falscherMandant.exitCode()).isEqualTo(1);
            assertThat(falscherMandant.stderr()).contains("STATUS_KONFLIKT");

            phaseSetzen(MANDANT, vorgang, "ANGEFRAGT");
            Ausgabe falschePhase = ausfuehren(klaeren(MANDANT, vorgang, "verworfen"));
            assertThat(falschePhase.exitCode()).isEqualTo(1);
            assertThat(falschePhase.stderr()).contains("STATUS_KONFLIKT");
            assertThat(phase(vorgang)).isEqualTo("ANGEFRAGT");

            phaseSetzen(MANDANT, vorgang, "UNKLAR");
            mandantAnmelden();
            Ausgabe verworfen = ausfuehren(klaeren(MANDANT, vorgang, "verworfen"));
            assertThat(verworfen.exitCode()).isZero();
            assertThat(protokollPhase(vorgang)).isEqualTo("FEHLGESCHLAGEN");
            assertThat(phase(vorgang)).isNull();
            assertThat(phase(fremderMandant, andererMandant)).isEqualTo("UNKLAR");
        } finally {
            if (originalAnmeldung != null) {
                anmeldungWiederherstellen();
                originalAnmeldung = null;
            }
            sperreEntfernen(MANDANT, vorgang);
            sperreEntfernen(fremderMandant, andererMandant);
        }
    }

    private String benutzerAnlegen() {
        return benutzerAnlegen(MANDANT);
    }

    private String benutzerAnlegen(MandantCode mandant) {
        String suffix = UUID.randomUUID().toString();
        username = "synthetic.user." + suffix;
        email = "synthetic+" + suffix + "@example.invalid";
        name = "Synthetic-" + suffix;
        return identitaet.anlegen(mandant.wert(),
                new IdentitaetsDienst.Neuanlage(username, email, name, "Person"),
                Rolle.MITARBEITER);
    }

    private void vorbereiten(MandantCode mandant) {
        if (!register.existiert(mandant)) {
            provisionierung.anlegen(mandant.wert(), null, null);
        }
    }

    private UUID vorgangAnlegen(String phase, String ziel) throws Exception {
        return vorgangAnlegen(MANDANT, phase, ziel, "ANLEGEN");
    }

    private UUID vorgangAnlegen(String phase, String ziel, String art) throws Exception {
        return vorgangAnlegen(MANDANT, phase, ziel, art);
    }

    private UUID vorgangAnlegen(MandantCode mandant, String phase, String ziel) throws Exception {
        return vorgangAnlegen(mandant, phase, ziel, "ANLEGEN");
    }

    private UUID vorgangAnlegen(MandantCode mandant, String phase, String ziel, String art) throws Exception {
        return vorgangAnlegen(mandant, phase, ziel, art, "mitarbeiter");
    }

    private UUID vorgangAnlegen(String phase, String ziel, String art, String rolleNeu) throws Exception {
        return vorgangAnlegen(MANDANT, phase, ziel, art, rolleNeu);
    }

    private UUID vorgangAnlegen(MandantCode mandant, String phase, String ziel, String art, String rolleNeu)
            throws Exception {
        UUID id = UUID.randomUUID();
        try (Connection verbindung = datenquelle.getConnection();
             PreparedStatement einfuegen = verbindung.prepareStatement(
                     "insert into public.verwaltung_vorgang (mandant, vorgang_id, bis, phase) "
                             + "values (?, ?, clock_timestamp() + interval '15 seconds', ?)")) {
            einfuegen.setString(1, mandant.wert());
            einfuegen.setObject(2, id);
            einfuegen.setString(3, phase);
            einfuegen.executeUpdate();
        }
        String aktion = switch (art) {
            case "ANTRAG" -> "BENUTZER_ANTRAG";
            case "LOESCHEN" -> "BENUTZER_LOESCHEN";
            default -> "BENUTZER_ANLEGEN";
        };
        try (Connection verbindung = datenquelle.getConnection();
             PreparedStatement einfuegen = verbindung.prepareStatement(
                     "insert into " + mandant.schema() + ".zugriff_protokoll (zeit, aktion, details) "
                             + "values (clock_timestamp(), ?, "
                             + "jsonb_build_object('vorgangId', ?, 'phase', 'UNKLAR', 'vorgang', ?, 'ziel', ?, "
                             + "'rolleNeu', ?))")) {
            einfuegen.setString(1, aktion);
            einfuegen.setString(2, id.toString());
            einfuegen.setString(3, art);
            einfuegen.setString(4, ziel);
            einfuegen.setString(5, rolleNeu);
            einfuegen.executeUpdate();
        }
        return id;
    }

    private UUID vierAugenAntragAnlegen(String ziel) throws Exception {
        UUID id = UUID.randomUUID();
        try (Connection verbindung = datenquelle.getConnection();
             PreparedStatement einfuegen = verbindung.prepareStatement(
                     "insert into " + MANDANT.schema() + ".verwaltung_antrag "
                             + "(id, art, ziel, rolle, beantragt_von, beantragt_am, gueltig_bis, status) "
                             + "values (?, 'INHABER_ROLLE', ?, 'inhaber', ?, clock_timestamp(), "
                             + "clock_timestamp() + interval '1 hour', 'OFFEN')")) {
            einfuegen.setObject(1, id);
            einfuegen.setString(2, ziel);
            einfuegen.setString(3, UUID.randomUUID().toString());
            einfuegen.executeUpdate();
        }
        return id;
    }

    private void antragEntfernen(UUID id) throws Exception {
        try (Connection verbindung = datenquelle.getConnection();
             PreparedStatement entfernen = verbindung.prepareStatement(
                     "delete from " + MANDANT.schema() + ".verwaltung_antrag where id = ?")) {
            entfernen.setObject(1, id);
            entfernen.executeUpdate();
        }
    }

    private List<String> klaeren(MandantCode mandant, UUID vorgang, String entscheid) {
        return List.of("vorgang", "klaeren", "--mandant", mandant.wert(), "--vorgang-id", vorgang.toString(),
                "--entscheid", entscheid, "--grund", "KORREKTUR");
    }

    private Ausgabe ausfuehren(List<String> argumente) {
        var stdout = new ByteArrayOutputStream();
        var stderr = new ByteArrayOutputStream();
        try (var aus = new PrintStream(stdout, true, StandardCharsets.UTF_8);
             var fehler = new PrintStream(stderr, true, StandardCharsets.UTF_8)) {
            int exit = kommando.ausfuehren(argumente, aus, fehler);
            return new Ausgabe(exit, stdout.toString(StandardCharsets.UTF_8), stderr.toString(StandardCharsets.UTF_8));
        }
    }

    private String phase(UUID vorgang) throws Exception {
        return phase(MANDANT, vorgang);
    }

    private String phase(MandantCode mandant, UUID vorgang) throws Exception {
        try (Connection verbindung = datenquelle.getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select phase from public.verwaltung_vorgang where mandant = ? and vorgang_id = ?")) {
            abfrage.setString(1, mandant.wert());
            abfrage.setObject(2, vorgang);
            try (ResultSet zeile = abfrage.executeQuery()) {
                return zeile.next() ? zeile.getString(1) : null;
            }
        }
    }

    private String protokollPhase(UUID vorgang) throws Exception {
        try (Connection verbindung = datenquelle.getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select details->>'phase' from " + MANDANT.schema()
                             + ".zugriff_protokoll where aktion = ? and details->>'vorgangId' = ?")) {
            abfrage.setString(1, ProtokollAktion.BENUTZER_VORGANG_GEKLAERT.name());
            abfrage.setString(2, vorgang.toString());
            try (ResultSet zeile = abfrage.executeQuery()) {
                return zeile.next() ? zeile.getString(1) : null;
            }
        }
    }

    private String protokollGrund(UUID vorgang) throws Exception {
        try (Connection verbindung = datenquelle.getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select details->>'grund' from " + MANDANT.schema()
                             + ".zugriff_protokoll where aktion = ? and details->>'vorgangId' = ?")) {
            abfrage.setString(1, ProtokollAktion.BENUTZER_VORGANG_GEKLAERT.name());
            abfrage.setString(2, vorgang.toString());
            try (ResultSet zeile = abfrage.executeQuery()) {
                return zeile.next() ? zeile.getString(1) : null;
            }
        }
    }

    private String protokollDetails(UUID vorgang) throws Exception {
        try (Connection verbindung = datenquelle.getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select details::text from " + MANDANT.schema()
                             + ".zugriff_protokoll where aktion = ? and details->>'vorgangId' = ?")) {
            abfrage.setString(1, ProtokollAktion.BENUTZER_VORGANG_GEKLAERT.name());
            abfrage.setString(2, vorgang.toString());
            try (ResultSet zeile = abfrage.executeQuery()) {
                return zeile.next() ? zeile.getString(1) : null;
            }
        }
    }

    private long anzahlKlaerungen(UUID vorgang) throws Exception {
        try (Connection verbindung = datenquelle.getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select count(*) from " + MANDANT.schema()
                             + ".zugriff_protokoll where aktion = ? and details->>'vorgangId' = ?")) {
            abfrage.setString(1, ProtokollAktion.BENUTZER_VORGANG_GEKLAERT.name());
            abfrage.setString(2, vorgang.toString());
            try (ResultSet zeile = abfrage.executeQuery()) {
                if (!zeile.next()) {
                    throw new IllegalStateException("Testprotokoll nicht lesbar");
                }
                return zeile.getLong(1);
            }
        }
    }

    private void sperreEntfernen(MandantCode mandant, UUID vorgang) throws Exception {
        try (Connection verbindung = datenquelle.getConnection();
             PreparedStatement entfernen = verbindung.prepareStatement(
                     "delete from public.verwaltung_vorgang where mandant = ? and vorgang_id = ?")) {
            entfernen.setString(1, mandant.wert());
            entfernen.setObject(2, vorgang);
            entfernen.executeUpdate();
        }
    }

    private void phaseSetzen(MandantCode mandant, UUID vorgang, String phase) throws Exception {
        try (Connection verbindung = datenquelle.getConnection();
             PreparedStatement aktualisieren = verbindung.prepareStatement(
                     "update public.verwaltung_vorgang set phase = ? where mandant = ? and vorgang_id = ?")) {
            aktualisieren.setString(1, phase);
            aktualisieren.setString(2, mandant.wert());
            aktualisieren.setObject(3, vorgang);
            assertThat(aktualisieren.executeUpdate()).isEqualTo(1);
        }
    }

    private record Ausgabe(int exitCode, String stdout, String stderr) {
    }
}
