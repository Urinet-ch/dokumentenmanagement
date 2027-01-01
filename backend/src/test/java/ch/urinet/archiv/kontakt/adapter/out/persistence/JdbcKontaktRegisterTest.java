package ch.urinet.archiv.kontakt.adapter.out.persistence;

import ch.urinet.archiv.gemeinsam.domain.Normalisierer;
import ch.urinet.archiv.kontakt.application.KontaktSuche;
import ch.urinet.archiv.kontakt.domain.Kontakt;
import ch.urinet.archiv.kontakt.domain.KontaktAngaben;
import ch.urinet.archiv.kontakt.domain.KontaktTyp;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Kurzangaben der Import-Oberfläche ({@link JdbcKontaktRegister#finden(java.util.Collection)}, Aufgabe 4.4): Jeder
 * Mandant findet nur Kontakte seines Schemas (tech.md, Mandantentrennung in jedem Repository-Test; Review PR #72, S4).
 */
@QuarkusTest
class JdbcKontaktRegisterTest {

    private static final MandantCode URINET = new MandantCode("urinet");
    private static final MandantCode ZWEITER = new MandantCode("vhf-gsk");

    @Inject
    JdbcKontaktRegister register;

    @Inject
    MandantKontext kontext;

    @Inject
    MandantProvisionierung provisionierung;

    @Inject
    Instance<AgroalDataSource> datenbank;

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final List<Angelegt> angelegt = new ArrayList<>();

    private record Angelegt(MandantCode mandant, UUID id) {
    }

    @AfterEach
    void aufraeumen() throws SQLException {
        worker.shutdown();
        try (Connection verbindung = datenbank.get().getConnection()) {
            for (Angelegt kontakt : angelegt) {
                try (PreparedStatement loeschen = verbindung.prepareStatement(
                        "delete from " + kontakt.mandant().schema() + ".kontakt where id = ?")) {
                    loeschen.setObject(1, kontakt.id());
                    loeschen.executeUpdate();
                }
            }
        }
    }

    @Test
    void findenLiefertNurKontakteDesEigenenMandanten() throws SQLException {
        for (MandantCode code : List.of(URINET, ZWEITER)) {
            if (!vorhanden(code)) {
                provisionierung.anlegen(code.wert(), null, null);
            }
        }
        UUID eigener = anlegen(URINET, "Muster Garage AG");
        UUID fremder = anlegen(ZWEITER, "Beispiel Verein");
        List<UUID> beide = List.of(eigener, fremder);

        assertThat(im(URINET, () -> register.finden(beide))).extracting(Kontakt::id).containsExactly(eigener);
        assertThat(im(ZWEITER, () -> register.finden(beide))).extracting(Kontakt::id).containsExactly(fremder);
        assertThat(im(ZWEITER, () -> register.finden(List.of(eigener)))).isEmpty();
    }

    /** Liste, Partnerauswahl, Generator-crmId und Sperren je nur im eigenen Mandanten; inaktive nur in der Liste. */
    @Test
    void listeSucheUndSperrenNurImEigenenMandanten() throws SQLException {
        mandantenAnlegen();
        UUID eigener = anlegen(URINET, "Seeblick Probe AG");
        UUID ruhend = anlegen(URINET, "Seeblick Ruhend AG");
        UUID fremder = anlegen(ZWEITER, "Seeblick Fremd AG");
        im(URINET, () -> register.statusSetzen(ruhend, false, null));
        KontaktSuche suche = new KontaktSuche("seeblick", "seeblick", "seeblick", "", "seeblick",
                new BigDecimal("0.6"), KontaktSuche.Status.ALLE, null, null, 0, 50);

        assertThat(im(URINET, () -> register.liste(suche)).eintraege()).extracting(Kontakt::id)
                .containsExactlyInAnyOrder(eigener, ruhend);
        assertThat(im(ZWEITER, () -> register.liste(suche)).gesamt()).isEqualTo(1);
        assertThat(im(URINET, () -> register.suchen("seeblick", 20))).extracting(Kontakt::id)
                .containsExactly(eigener);
        assertThat(im(URINET, () -> register.sperren(List.of(eigener, fremder)))).extracting(Kontakt::id)
                .containsExactly(eigener);
        assertThat(im(ZWEITER, () -> register.sperren(List.of(eigener, ruhend)))).isEmpty();
        Kontakt inaktiv = im(URINET, () -> register.finden(ruhend)).orElseThrow();
        assertThat(inaktiv.aktiv()).isFalse();
        assertThat(inaktiv.inaktivSeit()).isNotNull();
        assertThat(inaktiv.version()).isEqualTo(1);
    }

    @Test
    void plzSucheVergleichtAuslaendischeCodesVollstaendigUndBleibtMandantengetrennt() throws SQLException {
        mandantenAnlegen();
        String name = "Plz Suchprobe " + UUID.randomUUID().toString().substring(0, 8);
        UUID britisch = anlegen(URINET, name, "SW1A 1AA");
        UUID ziffernAltbestand = anlegen(URINET, name + " Altbestand", "11");
        UUID fremderMandant = anlegen(ZWEITER, name, "SW1A 1AA");
        String suchePlz = "sw1a1aa";
        KontaktSuche suche = new KontaktSuche(suchePlz, Normalisierer.name(suchePlz),
                Normalisierer.email(suchePlz), Normalisierer.plzVergleich(suchePlz), suchePlz,
                new BigDecimal("0.6"), KontaktSuche.Status.ALLE, null, null, 0, 50);

        assertThat(im(URINET, () -> register.liste(suche).eintraege())).extracting(Kontakt::id)
                .as("auch der auf Ziffern gekürzte Altwert bleibt auffindbar")
                .containsExactly(britisch, ziffernAltbestand);
        assertThat(im(ZWEITER, () -> register.liste(suche).eintraege())).extracting(Kontakt::id)
                .containsExactly(fremderMandant);
    }

    /** Der Vergleichsschlüssel entsteht in Java und in der Abfrage; beide müssen für jede Form gleich sein. */
    @ParameterizedTest
    @ValueSource(strings = {"6003", "CH-6003", "ch 6003", "CH - 6003", "00-950", "1234-567", "111 22", "SW1A 1AA",
            "1234 ab", "D-80331", "CHX 1", "AD500"})
    void plzVergleichsschluesselIstInJavaUndDatenbankGleich(String plz) throws SQLException {
        mandantenAnlegen();
        String name = "Plz Gleichheit " + UUID.randomUUID().toString().substring(0, 8);
        UUID id = anlegen(URINET, name, plz);

        assertThat(im(URINET, () -> register.mitSchluesseln(List.of(), List.of(), List.of(Normalisierer.name(name)),
                List.of(Normalisierer.plzVergleich(plz))))).extracting(t -> t.kontakt().id()).containsExactly(id);
    }

    @Test
    void mitCrmIdUndAbgleichNurAktive() throws SQLException {
        mandantenAnlegen();
        UUID ruhend = anlegen(URINET, "Seeblick Ruhend AG");
        try (Connection verbindung = datenbank.get().getConnection(); PreparedStatement aendern =
                verbindung.prepareStatement("update " + URINET.schema() + ".kontakt set crm_id = 'K-RUHEND-1' "
                        + "where id = ?")) {
            aendern.setObject(1, ruhend);
            aendern.executeUpdate();
        }
        assertThat(im(URINET, () -> register.mitCrmId("K-RUHEND-1"))).isPresent();
        assertThat(im(URINET, () -> register.mitEmail("info@beispiel.invalid"))).contains(ruhend);

        im(URINET, () -> register.statusSetzen(ruhend, false, null));

        assertThat(im(URINET, () -> register.mitCrmId("K-RUHEND-1"))).isEmpty();
        assertThat(im(URINET, () -> register.mitEmail("info@beispiel.invalid"))).doesNotContain(ruhend);
        assertThat(im(URINET, () -> register.aehnlichste("seeblick ruhend", new BigDecimal("0.5"), 5)))
                .noneMatch(k -> k.kontaktId().equals(ruhend));
        assertThat(im(URINET, () -> register.finden(ruhend))).isPresent();
    }

    @Test
    void exakterNameFindetNurAktiveKontakteImEigenenMandanten() throws SQLException {
        mandantenAnlegen();
        String name = "Exakter Partner " + UUID.randomUUID().toString().substring(0, 8);
        UUID eigener = anlegen(URINET, name);
        UUID ruhend = anlegen(URINET, name);
        anlegen(ZWEITER, name);
        im(URINET, () -> register.statusSetzen(ruhend, false, null));

        String normalisiert = Normalisierer.exakterName(" \t" + name.toUpperCase(Locale.ROOT) + "  ");
        assertThat(im(URINET, () -> register.mitExaktemNamen(normalisiert)))
                .extracting(Kontakt::id).containsExactly(eigener);
        assertThat(im(ZWEITER, () -> register.mitExaktemNamen(normalisiert))).hasSize(1);
    }

    /** Wortanfänge: Mitte ja/nein, Mehrwort, inaktiv, Wildcards als Literal, exakter Name zuerst, Limit, Mandantengrenze. */
    @Test
    void mitWortanfaengenFindetNurAktiveWortanfaengeImEigenenMandanten() throws SQLException {
        mandantenAnlegen();
        String marke = "wortanf" + UUID.randomUUID().toString().substring(0, 6);
        UUID lang = anlegen(URINET, "Confiseur " + marke + " Tribschen");
        UUID exakt = anlegen(URINET, marke);
        UUID prozent = anlegen(URINET, "Pr" + marke + "%x");
        UUID ruhend = anlegen(URINET, "Ruhend " + marke);
        UUID fremder = anlegen(ZWEITER, "Fremd " + marke);
        im(URINET, () -> register.statusSetzen(ruhend, false, null));

        assertThat(im(URINET, () -> register.mitWortanfaengen(marke, List.of(marke), 10))).extracting(Kontakt::id)
                .as("exakter Name zuerst, inaktiv und fremder Mandant fehlen, Wortmitte («Pr...») fehlt")
                .containsExactly(exakt, lang);
        assertThat(im(URINET, () -> register.mitWortanfaengen(marke, List.of(marke.substring(2)), 10)))
                .as("Wortmitte ist kein Wortanfang").isEmpty();
        assertThat(im(URINET, () -> register.mitWortanfaengen("tribsch " + marke, List.of("tribsch", marke), 10)))
                .extracting(Kontakt::id).as("Mehrwort in beliebiger Reihenfolge").containsExactly(lang);
        assertThat(im(URINET, () -> register.mitWortanfaengen(marke, List.of(marke), 1))).as("Limit").hasSize(1);
        assertThat(im(URINET, () -> register.mitWortanfaengen("%", List.of("%"), 10)))
                .as("% ist ein Literal, kein Platzhalter").extracting(Kontakt::id).doesNotContain(lang, exakt);
        assertThat(im(URINET, () -> register.mitWortanfaengen("_", List.of("_"), 10)))
                .as("_ ist ein Literal").extracting(Kontakt::id).doesNotContain(lang, exakt);
        assertThat(im(ZWEITER, () -> register.mitWortanfaengen(marke, List.of(marke), 10))).extracting(Kontakt::id)
                .containsExactly(fremder);
    }

    private void mandantenAnlegen() throws SQLException {
        for (MandantCode code : List.of(URINET, ZWEITER)) {
            if (!vorhanden(code)) {
                provisionierung.anlegen(code.wert(), null, null);
            }
        }
    }

    private UUID anlegen(MandantCode mandant, String name) {
        return anlegen(mandant, name, "6000");
    }

    private UUID anlegen(MandantCode mandant, String name, String plz) {
        KontaktAngaben angaben = new KontaktAngaben(KontaktTyp.ORGANISATION, name, null, null, plz, "Musterort",
                "info@beispiel.invalid", null, null, null, null);
        UUID id = im(mandant, () -> register.anlegen(angaben, Normalisierer.name(name), "TEST")).id();
        angelegt.add(new Angelegt(mandant, id));
        return id;
    }

    private <T> T im(MandantCode code, Supplier<T> arbeit) {
        try {
            return CompletableFuture.supplyAsync(() -> kontext.mit(code, () -> QuarkusTransaction.requiringNew()
                    .call(arbeit::get)), worker).get(1, TimeUnit.MINUTES);
        } catch (ExecutionException e) {
            throw e.getCause() instanceof RuntimeException laufzeit ? laufzeit : new IllegalStateException(e.getCause());
        } catch (InterruptedException | TimeoutException e) {
            throw new IllegalStateException(e);
        }
    }

    private boolean vorhanden(MandantCode code) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement("select 1 from public.mandant where code = ?")) {
            abfrage.setString(1, code.wert());
            try (ResultSet zeile = abfrage.executeQuery()) {
                return zeile.next();
            }
        }
    }
}
