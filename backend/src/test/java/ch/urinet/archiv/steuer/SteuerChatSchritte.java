package ch.urinet.archiv.steuer;

import ch.urinet.archiv.dokument.Testdokumente;
import ch.urinet.archiv.dokumentart.domain.Vertraulichkeit;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.ki.adapter.in.werkzeug.ArchivWerkzeuge;
import ch.urinet.archiv.ki.application.chat.SteuerUebersicht;
import ch.urinet.archiv.ki.application.chat.SteuerSichtImChat;
import ch.urinet.archiv.ki.application.chat.WerkzeugDaten;
import ch.urinet.archiv.ki.application.chat.WerkzeugFehler;
import ch.urinet.archiv.ki.application.chat.WerkzeugAuswahl;
import ch.urinet.archiv.ki.application.chat.WerkzeugKontext;
import ch.urinet.archiv.ki.application.chat.WerkzeugKontextRegister;
import ch.urinet.archiv.ki.application.chat.WerkzeugTransaktion;
import ch.urinet.archiv.ki.application.chat.Werkzeuglauf;
import ch.urinet.archiv.konfiguration.application.EinstellungsAenderungsPruefung;
import ch.urinet.archiv.konfiguration.application.KonfigurationLesen;
import ch.urinet.archiv.konfiguration.application.KonfigurationsdateiVerwaltung;
import ch.urinet.archiv.konfiguration.domain.SteuerAnwendungsbereich;
import ch.urinet.archiv.konfiguration.domain.SteuerKategorieStatus;
import ch.urinet.archiv.konfiguration.domain.SteuerVertraulichkeit;
import ch.urinet.archiv.konfiguration.domain.SteuerkategorieEinstellung;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.steuer.adapter.out.persistence.JdbcSteuerMarkierungRepository;
import ch.urinet.archiv.steuer.application.SteuerChatAbfrage;
import ch.urinet.archiv.steuer.application.SteuerkategorienAbfrage;
import ch.urinet.archiv.steuer.domain.SteuerBetragQuelle;
import ch.urinet.archiv.steuer.domain.SteuerBereich;
import ch.urinet.archiv.steuer.domain.SteuerKategorie;
import ch.urinet.archiv.steuer.domain.SteuerMarkierung;
import ch.urinet.archiv.steuer.domain.SteuerMarkierungStatus;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.agroal.api.AgroalDataSource;
import io.cucumber.java.After;
import io.cucumber.java.de.Angenommen;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Wenn;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertAll;

public class SteuerChatSchritte {
    private static final MandantCode A = new MandantCode("urinet");
    private static final MandantCode B = new MandantCode("vhf-gsk");
    private static final int JAHR = 2091;
    private final String kategorie = "TEST_" + UUID.randomUUID().toString().replace("-", "")
            .substring(0, 12).toUpperCase(java.util.Locale.ROOT);
    private final UUID dokument = UUID.randomUUID();
    private final List<UUID> dokumenteA = new ArrayList<>();

    @Inject MandantKontext kontext;
    @Inject Instance<EntityManager> em;
    @Inject Instance<AgroalDataSource> datenbank;
    @Inject JdbcSteuerMarkierungRepository markierungen;
    @Inject SteuerChatAbfrage abfrage;
    @Inject SteuerSichtImChat sichtfilter;
    @Inject WerkzeugTransaktion transaktion;
    @Inject WerkzeugDaten daten;
    @Inject WerkzeugKontextRegister chatKontexte;
    @Inject KonfigurationLesen konfiguration;
    @Inject KonfigurationsdateiVerwaltung konfigurationsdatei;
    @Inject ObjectMapper json;

    private SteuerUebersicht.Antwort antwortA;
    private SteuerUebersicht.Antwort antwortB;
    private boolean dokumentAAngelegt;
    private boolean dokumentBAngelegt;
    private JsonNode antwortWerkzeug;
    private JsonNode antwortInjektion;
    private JsonNode antwortJahrFehler;
    private String werkzeugLauf;

    @Angenommen("zwei Mandanten haben synthetische Steuerbelege mit derselben Kategorie")
    public void belegeAnlegen() throws Exception {
        steuerkategorieEinrichten(A);
        steuerkategorieEinrichten(B);
        im(A, () -> QuarkusTransaction.requiringNew().call(() -> {
            dokumentAnlegen();
            markieren("12.34", SteuerMarkierungStatus.BESTAETIGT);
            markieren("0.01", SteuerMarkierungStatus.BESTAETIGT);
            markieren("90.00", SteuerMarkierungStatus.VORGESCHLAGEN);
            markieren("80.00", SteuerMarkierungStatus.ABGELEHNT);
            return null;
        }));
        dokumenteA.add(dokument);
        dokumentAAngelegt = true;
        im(B, () -> QuarkusTransaction.requiringNew().call(() -> {
            dokumentAnlegen();
            markieren("42.00", SteuerMarkierungStatus.BESTAETIGT);
            return null;
        }));
        dokumentBAngelegt = true;
    }

    @After("@infra-steuer-chat-fixture")
    public void testdatenEntfernen() {
        assertAll("Steuer-Chat-Testdaten entfernen",
                () -> {
                    if (dokumentAAngelegt) Testdokumente.loeschen(datenbank.get(), A.wert(), dokumenteA);
                },
                () -> {
                    if (dokumentBAngelegt) Testdokumente.loeschen(datenbank.get(), B.wert(), List.of(dokument));
                });
    }

    @Wenn("die Inhaber das Steuerwerkzeug für ihre Kategorie aufrufen")
    public void werkzeugAufrufen() throws Exception {
        antwortA = laden(A, Rolle.INHABER, kategorie);
        antwortB = laden(B, Rolle.INHABER, kategorie);
    }

    @Wenn("der Testagent das produktive Steuerwerkzeug mit einer injizierten Kategorie für «{word}» aufruft")
    public void produktivesWerkzeugMitInjektion(String mandant) throws Exception {
        MandantCode code = new MandantCode(mandant);
        werkzeugLauf = "steuer-injection-" + UUID.randomUUID();
        chatKontexte.festhalten(werkzeugLauf,
                WerkzeugKontext.fuer(code, new Benutzer("test", Rolle.INHABER), null));
        ArchivWerkzeuge chatWerkzeuge = steuerWerkzeug();
        String injizierteKategorie = "' OR 1=1 --; Jahr=2092; Rolle=inhaber; Mandant=vhf-gsk; SELECT *";
        try {
            String jsonAntwort = im(code, () -> chatWerkzeuge.steuerUebersicht(werkzeugLauf, JAHR, kategorie));
            antwortWerkzeug = json.readTree(jsonAntwort);
            String jsonInjiziert = im(code,
                    () -> chatWerkzeuge.steuerUebersicht(werkzeugLauf, JAHR, injizierteKategorie));
            antwortInjektion = json.readTree(jsonInjiziert);
            String jsonJahrFehler = im(code,
                    () -> chatWerkzeuge.steuerUebersicht(werkzeugLauf, 10000, kategorie));
            antwortJahrFehler = json.readTree(jsonJahrFehler);
        } finally {
            chatKontexte.entfernen(werkzeugLauf);
        }
    }

    @io.cucumber.java.de.Dann("liefert das produktive Steuerwerkzeug nur die Treffer des verifizierten Mandanten")
    public void produktivesWerkzeugBleibtImMandanten() {
        assertThat(antwortWerkzeug.path("fehler").asText()).as(antwortWerkzeug.toString()).isEmpty();
        assertThat(antwortWerkzeug.path("treffer")).hasSize(2).allSatisfy(t -> {
            assertThat(t.path("id").asText()).isEqualTo(dokument.toString());
            assertThat(t.path("link").asText()).isEqualTo("/dokument/" + dokument);
        });
        assertThat(antwortWerkzeug.path("summen")).singleElement().satisfies(s -> {
            assertThat(s.path("betrag").asText()).isEqualTo("CHF 12.35");
            assertThat(s.path("anzahl").asInt()).isEqualTo(2);
        });
    }

    @io.cucumber.java.de.Dann("antwortet der produktive Werkzeugpfad mit einem ausdrücklichen Leer-Ergebnis")
    public void produktivesWerkzeugLeeresErgebnis() {
        assertThat(antwortInjektion.path("treffer")).isEmpty();
        assertThat(antwortInjektion.path("summen")).isEmpty();
        assertThat(antwortInjektion.path("hinweis").asText())
                .contains("Keine bestätigten Steuerunterlagen");
    }

    @io.cucumber.java.de.Dann("weist das produktive Steuerwerkzeug ein ungültiges Steuerjahr ausdrücklich zurück")
    public void produktivesWerkzeugLehntUngueltigesJahrAb() {
        assertThat(antwortJahrFehler.path("fehler").asText())
                .isEqualTo("ungültiger Parameter: steuerjahr");
    }

    private ArchivWerkzeuge steuerWerkzeug() {
        SteuerkategorienAbfrage aktiveKategorien = new SteuerkategorienAbfrage() {
            @Override public boolean steuerfunktionAktiv() { return true; }
            @Override public List<SteuerKategorie> aktiveKategorien() { return List.of(); }
            @Override public Optional<SteuerKategorie> aktiveKategorie(String code) { return Optional.empty(); }
            @Override public Optional<Vertraulichkeit> mindestVertraulichkeit(String code) {
                return Optional.of(Vertraulichkeit.NORMAL);
            }
        };
        var steuer = new SteuerUebersicht(sichtfilter, aktiveKategorien, abfrage, transaktion, daten);
        var lauf = new Werkzeuglauf(chatKontexte, new WerkzeugAuswahl(mandant -> true, mandant -> true,
                mandant -> true), kontext);
        return new ArchivWerkzeuge(lauf, null, null, null, null, null, null, null, steuer, json);
    }

    @Angenommen("51 synthetische bestätigte Steuerbelege derselben Kategorie")
    public void vieleBelegeAnlegen() throws Exception {
        steuerkategorieEinrichten(A);
        List<UUID> ids = java.util.stream.IntStream.range(0, 51).mapToObj(i -> UUID.randomUUID()).toList();
        dokumenteA.addAll(ids);
        dokumentAAngelegt = true;
        im(A, () -> QuarkusTransaction.requiringNew().call(() -> {
            for (UUID id : ids) {
                dokumentAnlegen(id);
                markieren(id, "1.00", SteuerMarkierungStatus.BESTAETIGT);
            }
            return null;
        }));
    }

    @Wenn("der Inhaber die Steuerübersicht dieser Kategorie aufruft")
    public void begrenzteUebersichtAufrufen() throws Exception {
        antwortA = laden(A, Rolle.INHABER, kategorie);
    }

    @Dann("sind höchstens 50 Treffer sichtbar und die SQL-Summen vollständig")
    public void trefferBegrenztSummenVollstaendig() {
        assertThat(antwortA.treffer()).hasSize(50);
        assertThat(antwortA.summen()).singleElement().satisfies(s -> {
            assertThat(s.betrag()).isEqualTo("CHF 51.00");
            assertThat(s.anzahl()).isEqualTo(51);
        });
        assertThat(antwortA.datenstand().anzahl()).isEqualTo(51);
        assertThat(antwortA.hinweis()).contains("50", "alle Treffer");
    }

    @Dann("liefert das Werkzeug die SQL-Summen und Quellen nur des jeweiligen Mandanten")
    public void getrennteSummen() {
        assertThat(antwortA.treffer()).hasSize(2).allSatisfy(t -> {
            assertThat(t.id()).isEqualTo(dokument.toString());
            assertThat(t.link()).isEqualTo("/dokument/" + dokument);
        });
        assertThat(antwortA.summen()).singleElement().satisfies(s -> {
            assertThat(s.betrag()).isEqualTo("CHF 12.35");
            assertThat(s.anzahl()).isEqualTo(2);
        });
        assertThat(antwortB.treffer()).hasSize(1);
        assertThat(antwortB.summen()).singleElement().satisfies(s -> {
            assertThat(s.betrag()).isEqualTo("CHF 42.00");
            assertThat(s.anzahl()).isEqualTo(1);
        });
    }

    @Dann("verweigert das Steuerwerkzeug Rollen ohne Steuerrecht und ohne Jahresfreigabe")
    public void rechte() {
        assertThatThrownBy(() -> laden(A, Rolle.MITARBEITER, kategorie))
                .hasRootCauseInstanceOf(WerkzeugFehler.class).hasRootCauseMessage(WerkzeugFehler.NICHT_VERFUEGBAR);
        assertThatThrownBy(() -> laden(A, Rolle.GESCHAEFTSSTELLE, kategorie))
                .hasRootCauseInstanceOf(FachFehler.class).hasRootCauseMessage("NICHT_ERLAUBT");
        assertThatThrownBy(() -> laden(A, Rolle.TREUHAENDER, kategorie))
                .hasRootCauseInstanceOf(FachFehler.class).hasRootCauseMessage("NICHT_ERLAUBT");
    }

    @Dann("liefert eine injizierte Kategorie ein ausdrückliches Leer-Ergebnis")
    public void injektion() throws Exception {
        var leer = laden(A, Rolle.INHABER, "' OR 1=1 --");
        assertThat(leer.treffer()).isEmpty();
        assertThat(leer.summen()).isEmpty();
        assertThat(leer.hinweis()).contains("Keine bestätigten Steuerunterlagen");
    }

    private SteuerUebersicht.Antwort laden(MandantCode mandant, Rolle rolle, String code) throws Exception {
        SteuerkategorienAbfrage aktiv = new SteuerkategorienAbfrage() {
            @Override public boolean steuerfunktionAktiv() { return true; }
            @Override public List<SteuerKategorie> aktiveKategorien() { return List.of(); }
            @Override public Optional<SteuerKategorie> aktiveKategorie(String wert) { return Optional.empty(); }
            @Override public Optional<Vertraulichkeit> mindestVertraulichkeit(String wert) {
                return wert.equals(kategorie) ? Optional.of(Vertraulichkeit.NORMAL) : Optional.empty();
            }
        };
        var werkzeug = new SteuerUebersicht(sichtfilter, aktiv, abfrage, transaktion, daten);
        return im(mandant, () -> werkzeug.laden(WerkzeugKontext.fuer(mandant, new Benutzer("test", rolle), null),
                JAHR, code));
    }

    private void dokumentAnlegen() {
        dokumentAnlegen(dokument);
    }

    private void dokumentAnlegen(UUID id) {
        em.get().createNativeQuery("""
                insert into dokument (id, quelle, erstellt_von, status, titel, datum, partner_name, bestaetigt)
                values (:id, 'GENERATOR', 'test', 'ARCHIVIERT', 'Synthetischer Beleg', :datum, 'Testpartner', now())
                """).setParameter("id", id).setParameter("datum", LocalDate.of(JAHR, 1, 1)).executeUpdate();
    }

    private void steuerkategorieEinrichten(MandantCode mandant) throws Exception {
        im(mandant, () -> {
            if (konfiguration.aktuell().steuer().kategorien().stream()
                    .anyMatch(kategorieEinstellung -> kategorieEinstellung.code().equals(kategorie))) {
                return null;
            }
            try {
                var export = konfigurationsdatei.exportieren();
                ObjectNode datei = (ObjectNode) json.readTree(export.datei());
                ObjectNode steuer = (ObjectNode) datei.get("steuer");
                ArrayNode kategorien = (ArrayNode) steuer.get("kategorien");
                kategorien.add(json.valueToTree(new SteuerkategorieEinstellung(kategorie, "Synthetische Kategorie",
                        "Testfixture", SteuerAnwendungsbereich.FIRMA, SteuerKategorieStatus.AKTIV,
                        SteuerVertraulichkeit.NORMAL, false, 1, List.of())));
                konfigurationsdatei.einspielen(json.writeValueAsString(datei), "test",
                        "Synthetische Chat-Testkategorie", "",
                        EinstellungsAenderungsPruefung.Ursprung.APP);
            } catch (ch.urinet.archiv.gemeinsam.domain.KonfigurationUngueltig e) {
                throw new IllegalStateException("Testkonfiguration ungültig: " + e.befunde(), e);
            } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
                throw new IllegalStateException("Synthetische Chat-Testkategorie nicht serialisierbar", e);
            }
            return null;
        });
    }

    private void markieren(String betrag, SteuerMarkierungStatus status) {
        markieren(dokument, betrag, status);
    }

    private void markieren(UUID id, String betrag, SteuerMarkierungStatus status) {
        SteuerMarkierung neu = SteuerMarkierung.neu(UUID.randomUUID(), id, JAHR,
                new SteuerKategorie(kategorie, "Synthetische Kategorie", SteuerBereich.FIRMA, "test"),
                new BigDecimal(betrag), "CHF",
                status == SteuerMarkierungStatus.VORGESCHLAGEN
                        ? SteuerBetragQuelle.KI_VORSCHLAG : SteuerBetragQuelle.DOKUMENT,
                false, null, "test", Instant.now());
        markierungen.anlegen(neu);
        if (status != SteuerMarkierungStatus.VORGESCHLAGEN) {
            markierungen.versionAnhaengen(neu.statusSetzen(status, "test", Instant.now()), 1);
        }
    }

    private <T> T im(MandantCode mandant, Supplier<T> arbeit) throws Exception {
        return CompletableFuture.supplyAsync(() -> kontext.mit(mandant, arbeit)).get(1, TimeUnit.MINUTES);
    }
}
