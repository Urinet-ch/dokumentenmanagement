package ch.urinet.archiv.benutzer;

import ch.urinet.archiv.benutzer.adapter.in.kommando.VerwaltungVorgangKommando;
import ch.urinet.archiv.benutzer.application.IdentitaetsDienst;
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

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.List;
import java.util.UUID;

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
    void verworfenWirdBeiNochVorhandenemZielAbgelehnt() throws Exception {
        vorbereiten(MANDANT);
        String ziel = benutzerAnlegen();
        UUID vorgang = vorgangAnlegen("UNKLAR", ziel);
        try {
            Ausgabe ausgabe = ausfuehren(klaeren(MANDANT, vorgang, "verworfen"));
            assertThat(ausgabe.exitCode()).isEqualTo(1);
            assertThat(ausgabe.stderr()).contains("existiert noch", "--entscheid abgeschlossen");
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
        } finally {
            anmeldungWiederherstellen();
            originalAnmeldung = null;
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
        String suffix = UUID.randomUUID().toString();
        username = "synthetic.user." + suffix;
        email = "synthetic+" + suffix + "@example.invalid";
        name = "Synthetic-" + suffix;
        return identitaet.anlegen(MANDANT.wert(),
                new IdentitaetsDienst.Neuanlage(username, email, name, "Person"),
                Rolle.MITARBEITER);
    }

    private void vorbereiten(MandantCode mandant) {
        if (!register.existiert(mandant)) {
            provisionierung.anlegen(mandant.wert(), null, null);
        }
    }

    private UUID vorgangAnlegen(String phase, String ziel) throws Exception {
        return vorgangAnlegen(MANDANT, phase, ziel);
    }

    private UUID vorgangAnlegen(MandantCode mandant, String phase, String ziel) throws Exception {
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
        try (Connection verbindung = datenquelle.getConnection();
             PreparedStatement einfuegen = verbindung.prepareStatement(
                     "insert into " + mandant.schema() + ".zugriff_protokoll (zeit, aktion, details) "
                             + "values (clock_timestamp(), 'BENUTZER_ANLEGEN', "
                             + "jsonb_build_object('vorgangId', ?, 'phase', 'UNKLAR', "
                             + "'vorgang', 'ANLEGEN', 'ziel', ?))")) {
            einfuegen.setString(1, id.toString());
            einfuegen.setString(2, ziel);
            einfuegen.executeUpdate();
        }
        return id;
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
