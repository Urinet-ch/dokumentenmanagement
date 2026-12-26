package ch.urinet.archiv.sicherheit.adapter.in.kommando;

import ch.urinet.archiv.protokoll.InMemoryZugriffProtokoll;
import ch.urinet.archiv.protokoll.application.BenutzerVerzeichnisPflege;
import ch.urinet.archiv.protokoll.application.BenutzerVerzeichnis;
import ch.urinet.archiv.protokoll.domain.VerzeichnisEintrag;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.application.ApiClientRegister;
import ch.urinet.archiv.sicherheit.application.ApiTokenVerwaltung;
import ch.urinet.archiv.sicherheit.application.GeheimnisHasher;
import ch.urinet.archiv.sicherheit.application.HashSperre;
import ch.urinet.archiv.sicherheit.application.SchluesselEreignisProtokollTesthelfer;
import ch.urinet.archiv.sicherheit.domain.ApiClient;
import ch.urinet.archiv.sicherheit.domain.ApiToken;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/** Exit-Codes und Ausgabe von {@code archiv token erstellen} ohne Quarkus (Req 2.5, 2.20). */
class TokenKommandoTest {

    private final List<ApiClient> angelegt = new ArrayList<>();
    private final List<BenutzerVerzeichnis.Neu> verzeichnis = new ArrayList<>();
    private final List<Optional<String>> alarmBenutzer = new ArrayList<>();
    private boolean speicherFehler;
    private final ByteArrayOutputStream aus = new ByteArrayOutputStream();
    private final ByteArrayOutputStream fehler = new ByteArrayOutputStream();

    private final TokenKommando kommando = new TokenKommando(new ApiTokenVerwaltung(new Register(), new Hasher(),
            code -> List.of("urinet", "privat").contains(code.wert()) ? Optional.of(code.schema()) : Optional.empty(),
            new HashSperre(1, Duration.ZERO), new BenutzerVerzeichnisPflege(new Verzeichnis()),
            SchluesselEreignisProtokollTesthelfer.mitProtokoll(new InMemoryZugriffProtokoll(eintrag -> { })),
            (client, benutzer, zeit) -> alarmBenutzer.add(benutzer)));

    @ParameterizedTest
    @ValueSource(strings = {"lesen", "generator", "import"})
    void kommandoNenntBeiJedemScopeDenAusstellerImAlarm(String scope) {
        int code = scope.equals("lesen")
                ? ausfuehren("erstellen", "urinet", "Probe", scope, "--gueltig-bis",
                LocalDate.now(ZoneId.of("Europe/Zurich")).plusDays(1).toString(), "--halter", "person-synthetisch")
                : ausfuehren("erstellen", "urinet", "Probe", scope);
        assertThat(code).isZero();
        assertThat(alarmBenutzer).containsExactly(Optional.of("system:kommando"));
    }

    @Test
    void erstelltUndGibtDasTokenNurAufStdoutAus() {
        int code = ausfuehren("erstellen", "urinet", "Rechnungsgenerator", "generator");

        assertThat(code).isZero();
        String token = aus.toString(StandardCharsets.UTF_8).strip();
        assertThat(ApiToken.lesen(token)).isPresent();
        assertThat(fehler.toString(StandardCharsets.UTF_8)).contains(angelegt.getFirst().id())
                .doesNotContain(ApiToken.lesen(token).orElseThrow().geheimnis());
    }

    @Test
    void ungueltigerScopeOderInaktiverMandantIstExit1() {
        assertThat(ausfuehren("erstellen", "urinet", "Probe", "admin")).isEqualTo(1);
        assertThat(ausfuehren("erstellen", "probe-inaktiv", "Probe", "import")).isEqualTo(1);
        assertThat(fehler.toString(StandardCharsets.UTF_8)).contains("ANFRAGE_UNGUELTIG", "MANDANT_FEHLT");
        assertThat(aus.size()).isZero();
        assertThat(angelegt).isEmpty();
    }

    @Test
    void klassifizierungsTokenKannNichtOhnePasskeyUeberDasBetreiberKommandoAusgestelltWerden() {
        assertThat(ausfuehren("erstellen", "urinet", "Probe", "klassifizieren", "--gueltig-bis",
                LocalDate.now(ZoneId.of("Europe/Zurich")).plusDays(1).toString())).isEqualTo(2);
        assertThat(angelegt).isEmpty();
        assertThat(aus.size()).isZero();
    }

    @Test
    void falscherAufrufIstExit2() {
        assertThat(ausfuehren("erstellen", "urinet", "Probe")).isEqualTo(2);
        assertThat(ausfuehren("anlegen", "urinet", "Probe", "import")).isEqualTo(2);
        assertThat(fehler.toString(StandardCharsets.UTF_8)).contains(TokenKommando.AUFRUF);
    }

    @Test
    void leseScopeWirdOhneVollstaendigeAusstellungNichtAngelegt() {
        assertThat(ausfuehren("erstellen", "urinet", "Probe", "lesen")).isEqualTo(1);
        assertThat(ausfuehren("erstellen", "urinet", "Probe", "lesen", "--halter", "person-synthetisch"))
                .isEqualTo(1);
        assertThat(ausfuehren("erstellen", "urinet", "Probe", "lesen", "--gueltig-bis", "kein-datum",
                "--halter", "person-synthetisch")).isEqualTo(1);
        assertThat(aus.size()).isZero();
        assertThat(angelegt).isEmpty();
    }

    @Test
    void leseTokenMitAblaufUndHalterAuchImPrivatmandanten() {
        LocalDate heute = LocalDate.now(ZoneId.of("Europe/Zurich"));
        assertThat(ausfuehren("erstellen", "privat", "Probe", "lesen", "--gueltig-bis",
                heute.plusYears(1).plusDays(1).toString(), "--halter", "person-synthetisch")).isEqualTo(1);
        assertThat(angelegt).isEmpty();

        assertThat(ausfuehren("erstellen", "privat", "Probe", "lesen", "--gueltig-bis",
                heute.plusYears(1).toString(), "--halter", "person-synthetisch")).isZero();
        ApiClient client = angelegt.getFirst();
        String token = aus.toString(StandardCharsets.UTF_8).strip();
        assertThat(client.halter()).contains("person-synthetisch");
        assertThat(client.gueltigBis()).isPresent();
        assertThat(ApiToken.lesen(token)).isPresent();
        assertThat(fehler.toString(StandardCharsets.UTF_8)).doesNotContain(ApiToken.lesen(token).orElseThrow().geheimnis());
        assertThat(verzeichnis).singleElement().satisfies(e -> {
            assertThat(e.benutzer()).isEqualTo(ApiToken.principal(client.id()));
            assertThat(e.name()).contains("person-synthetisch");
        });
    }

    @Test
    void technischerFehlerIstExit3() {
        speicherFehler = true;

        assertThat(ausfuehren("erstellen", "urinet", "Probe", "import")).isEqualTo(3);
        assertThat(aus.size()).isZero();
    }

    private int ausfuehren(String... argumente) {
        return kommando.ausfuehren(List.of(argumente), new PrintStream(aus, true, StandardCharsets.UTF_8),
                new PrintStream(fehler, true, StandardCharsets.UTF_8));
    }

    private final class Register implements ApiClientRegister {
        @Override
        public Optional<Zugang> finden(String id) {
            return Optional.empty();
        }

        @Override
        public Optional<Zugang> fuerAenderung(String id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void anlegen(ApiClient client, String hash) {
            if (speicherFehler) {
                throw new IllegalStateException("Datenbank weg");
            }
            angelegt.add(client);
        }

        @Override
        public boolean hashErsetzen(String id, String erwarteterHash, String neuerHash) {
            return false;
        }

        @Override
        public List<ApiClient> liste(String mandant) {
            return List.copyOf(angelegt);
        }

        @Override
        public boolean widerrufen(String mandant, String id) {
            return false;
        }

        @Override
        public boolean gueltigBisSetzen(String mandant, String id, Instant zeit) {
            return false;
        }

        @Override
        public boolean apiTokenGueltigkeitSetzen(String mandant, String id, Optional<Instant> zeit, Instant jetzt) {
            return false;
        }

        @Override
        public boolean apiTokenAbgelaufen(String mandant, String id, Instant jetzt) {
            return false;
        }

        @Override
        public void zuletztSetzen(String id, Instant zeit) {
            // nicht gebraucht
        }
    }

    private static final class Hasher implements GeheimnisHasher {
        @Override
        public String hashen(String geheimnis) {
            return "hash";
        }

        @Override
        public boolean pruefen(String geheimnis, String hash) {
            return false;
        }

    }

    private final class Verzeichnis implements BenutzerVerzeichnis {
        public Optional<VerzeichnisEintrag> letzter(Optional<MandantCode> mandant, String benutzer) {
            return Optional.empty();
        }

        public void einfuegen(Optional<MandantCode> mandant, Neu neu) {
            verzeichnis.add(neu);
        }

        public List<VerzeichnisEintrag> liste() {
            return List.of();
        }

        public void sperren(Optional<MandantCode> mandant, String benutzer, Sperre sperre) {
        }
    }
}
