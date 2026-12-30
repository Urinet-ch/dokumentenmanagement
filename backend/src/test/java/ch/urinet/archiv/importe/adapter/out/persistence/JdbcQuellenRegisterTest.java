package ch.urinet.archiv.importe.adapter.out.persistence;

import ch.urinet.archiv.importe.application.quelle.QuellenRegister;
import ch.urinet.archiv.importe.application.quelle.QuellenVerwaltung;
import ch.urinet.archiv.importe.application.quelle.GmailNachrichtVerarbeiten;
import ch.urinet.archiv.importe.application.quelle.GmailImportHandler;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.importe.domain.quelle.LaufArt;
import ch.urinet.archiv.importe.domain.quelle.QuellLauf;
import ch.urinet.archiv.importe.domain.quelle.QuellLaufStatus;
import ch.urinet.archiv.importe.domain.quelle.Quelle;
import ch.urinet.archiv.importe.domain.quelle.QuellenTyp;
import ch.urinet.archiv.importe.domain.quelle.Zaehler;
import ch.urinet.archiv.integration.application.mail.PostfachPort.GmailFortschritt;
import ch.urinet.archiv.integration.application.mail.PostfachPort;
import ch.urinet.archiv.integration.application.mail.MailEingangRegister;
import ch.urinet.archiv.integration.application.mail.MailErfassen;
import ch.urinet.archiv.integration.domain.mail.Absenderpruefung;
import ch.urinet.archiv.integration.domain.mail.Absenderpruefung.DmarcErgebnis;
import ch.urinet.archiv.integration.domain.mail.Absenderpruefung.Grund;
import ch.urinet.archiv.integration.domain.mail.MailHerkunft;
import ch.urinet.archiv.integration.domain.mail.Postfach;
import ch.urinet.archiv.integration.domain.mail.MailStatus;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.application.Verschluesselung;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import ch.urinet.archiv.verarbeitung.application.Auftrag;
import ch.urinet.archiv.verarbeitung.domain.AuftragTyp;
import ch.urinet.archiv.verarbeitung.domain.Nutzlast;
import io.agroal.api.AgroalDataSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Quellenregister und Quellläufe je Mandant (Spec 09, 10.1 bis 10.3; tech.md: Repository-Tests mit zwei Mandanten).
 * Der Seed der allgemeinen Quellen gilt nur für {@code urinet} (10.2).
 */
@QuarkusTest
class JdbcQuellenRegisterTest {

    @Inject QuellenRegister register;
    @Inject QuellenVerwaltung verwaltung;
    @Inject MandantKontext kontext;
    @Inject MandantProvisionierung provisionierung;
    @Inject AgroalDataSource datenbank;
    @Inject MailErfassen mailErfassen;
    @Inject MailEingangRegister mailRegister;
    @Inject GmailNachrichtVerarbeiten gmail;
    @Inject Verschluesselung verschluesselung;

    @Test
    void fachlicheDubletteZaehltJeDokumentEinmalImAbgeschlossenenLaufUndNurImMandanten() throws Exception {
        UUID laufId = UUID.randomUUID();
        UUID dokumentId = UUID.randomUUID();
        UUID kandidatEins = UUID.randomUUID();
        UUID kandidatZwei = UUID.randomUUID();
        UUID dubletteEins = UUID.randomUUID();
        UUID dubletteZwei = UUID.randomUUID();
        UUID trockenLauf = UUID.randomUUID();
        UUID trockenDokument = UUID.randomUUID();
        UUID trockenKandidat = UUID.randomUUID();
        UUID trockenDublette = UUID.randomUUID();
        UUID ohneLaufDokument = UUID.randomUUID();
        UUID ohneLaufKandidat = UUID.randomUUID();
        UUID ohneLaufDublette = UUID.randomUUID();
        String code = "dublette-" + UUID.randomUUID().toString().substring(0, 8);

        for (String mandant : List.of("urinet", "vhf-gsk")) {
            if (!imRegister(mandant)) {
                provisionierung.anlegen(mandant, null, null);
            }
        }
        try (ExecutorService thread = Executors.newSingleThreadExecutor()) {
            thread.submit(() -> kontext.mit(new MandantCode("urinet"), () -> {
                QuarkusTransaction.begin();
                try {
                    for (String mandant : List.of("urinet", "vhf-gsk")) {
                        fixtureFachlicheDublette(mandant, code, laufId, dokumentId, kandidatEins, kandidatZwei,
                                dubletteEins, dubletteZwei, "ECHT");
                    }
                    fixtureFachlicheDublette("urinet", code + "-trocken", trockenLauf, trockenDokument,
                            trockenKandidat, null, trockenDublette, null, "TROCKEN");
                    fixtureFachlicheDubletteOhneLauf("urinet", ohneLaufDokument, ohneLaufKandidat, ohneLaufDublette);

                    entscheideFixtureDubletteAktuell("urinet", dubletteEins, dokumentId);
                    entscheideFixtureDubletteAktuell("urinet", dubletteZwei, dokumentId);
                    entscheideFixtureDubletteAktuell("urinet", trockenDublette, trockenDokument);
                    entscheideFixtureDubletteAktuell("urinet", ohneLaufDublette, ohneLaufDokument);
                    assertThat(zaehler("urinet", laufId).dubletteFachlich()).isEqualTo(1);
                    assertThat(zaehler("urinet", laufId).gehtAuf()).isTrue();
                    assertThat(zaehler("vhf-gsk", laufId).dubletteFachlich()).isZero();
                    assertThat(zaehler("urinet", trockenLauf).dubletteFachlich()).isZero();
                    assertThat(zaehler("urinet", trockenLauf).gehtAuf()).isTrue();
                    UUID quellId = quelleId("urinet", code);
                    assertThat(register.eindeutigSichtbareQuellen(sichtregel())).doesNotContain(quellId);
                    assertThat(register.sichtbareLaeufe(code, sichtregel(), 10)).isEmpty();
                    return null;
                } catch (Exception e) {
                    throw new IllegalStateException("Fachliche Dublettenzähler konnten nicht geprüft werden", e);
                } finally {
                    QuarkusTransaction.rollback();
                }
            })).get(30, TimeUnit.SECONDS);
        }
    }

    @Test
    void fachlicheDubletteZaehltAuchNachEinemKeinDuplikatEntscheidDesselbenDokuments() throws Exception {
        UUID laufId = UUID.randomUUID();
        UUID dokumentId = UUID.randomUUID();
        UUID dubletteEins = UUID.randomUUID();
        UUID dubletteZwei = UUID.randomUUID();
        String code = "kein-duplikat-" + UUID.randomUUID().toString().substring(0, 8);
        try (ExecutorService thread = Executors.newSingleThreadExecutor()) {
            thread.submit(() -> kontext.mit(new MandantCode("urinet"), () -> {
                QuarkusTransaction.begin();
                try {
                    fixtureFachlicheDublette("urinet", code, laufId, dokumentId, UUID.randomUUID(), UUID.randomUUID(),
                            dubletteEins, dubletteZwei, "ECHT");
                    try (Connection connection = datenbank.getConnection();
                         PreparedStatement update = connection.prepareStatement("update m_urinet.dublette "
                                 + "set status = 'ENTSCHIEDEN', aktion = 'KEIN_DUPLIKAT' where id = ?")) {
                        update.setObject(1, dubletteEins);
                        update.executeUpdate();
                    }
                    entscheideFixtureDubletteAktuell("urinet", dubletteZwei, dokumentId);
                    assertThat(zaehler("urinet", laufId).dubletteFachlich()).isEqualTo(1);
                    return null;
                } catch (Exception e) {
                    throw new IllegalStateException("Zähler nach «kein Duplikat» konnte nicht geprüft werden", e);
                } finally {
                    QuarkusTransaction.rollback();
                }
            })).get(30, TimeUnit.SECONDS);
        }
    }

    @Test
    void gleichzeitigeDublettenentscheideZaehlenEinDokumentNurEinmal() throws Exception {
        UUID laufId = UUID.randomUUID();
        UUID dokumentId = UUID.randomUUID();
        UUID kandidatEins = UUID.randomUUID();
        UUID kandidatZwei = UUID.randomUUID();
        UUID dubletteEins = UUID.randomUUID();
        UUID dubletteZwei = UUID.randomUUID();
        String code = "parallel-" + UUID.randomUUID().toString().substring(0, 8);
        fixtureFachlicheDublette("urinet", code, laufId, dokumentId, kandidatEins, kandidatZwei,
                dubletteEins, dubletteZwei, "ECHT", "OFFEN", false);
        CountDownLatch ersterGezaehlt = new CountDownLatch(1);
        try (ExecutorService threads = Executors.newFixedThreadPool(2)) {
            CompletableFuture<Void> erster = CompletableFuture.runAsync(() -> parallelEntscheiden(
                    dubletteEins, dokumentId, ersterGezaehlt, true), threads);
            CompletableFuture<Void> zweiter = CompletableFuture.runAsync(() -> parallelEntscheiden(
                    dubletteZwei, dokumentId, ersterGezaehlt, false), threads);
            CompletableFuture.allOf(erster, zweiter).get(30, TimeUnit.SECONDS);
            assertThat(zaehler("urinet", laufId).dubletteFachlich()).isEqualTo(1);
        } finally {
            bereinigeFachlicheDublette(code, laufId, dokumentId, kandidatEins, kandidatZwei,
                    dubletteEins, dubletteZwei);
        }
    }

    @Test
    void quellenAenderungIstMandantengetrenntUndMitProtokollAtomar() throws Exception {
        for (String mandant : List.of("urinet", "vhf-gsk")) {
            if (!imRegister(mandant)) {
                provisionierung.anlegen(mandant, null, null);
            }
        }
        String code = "probe-" + UUID.randomUUID().toString().substring(0, 8);
        try (ExecutorService thread = Executors.newSingleThreadExecutor()) {
            try {
                for (String mandant : List.of("urinet", "vhf-gsk")) {
                    in(thread, mandant, () -> verwaltung.anlegen(code, "Probe", "ORDNER", "{}", null));
                }
                Quelle quelle = in(thread, "urinet", () -> register.finde(code, false)).orElseThrow();
                in(thread, "urinet", () -> verwaltung.aendern(code, quelle.version(), "LAUFEND", null,
                        "{\"notiz\":\"synthetischer Inhalt\"}"));
                assertThat(in(thread, "vhf-gsk", () -> register.finde(code, false))
                        .orElseThrow().status().name()).isEqualTo("OFFEN");
                try (Connection c = datenbank.getConnection();
                     PreparedStatement abfrage = c.prepareStatement(
                             "select details::text from m_urinet.zugriff_protokoll "
                                     + "where aktion = 'KONFIGURATION_AENDERN' and details::text like ? "
                                     + "order by id desc limit 1")) {
                    abfrage.setString(1, "%" + quelle.id() + "%");
                    try (ResultSet zeile = abfrage.executeQuery()) {
                        assertThat(zeile.next()).isTrue();
                        assertThat(zeile.getString(1)).contains("status", "OFFEN", "LAUFEND", "konfiguration")
                                .doesNotContain("synthetischer Inhalt");
                    }
                }
                Quelle aktuell = in(thread, "urinet", () -> register.finde(code, false)).orElseThrow();
                QuellenVerwaltung ausfall = new QuellenVerwaltung(register, null, null, null, null, (q, a) -> {
                    throw new IllegalStateException("Protokoll nicht verfügbar");
                });
                assertThatThrownBy(() -> in(thread, "urinet",
                        () -> ausfall.aendern(code, aktuell.version(), "ABGESCHLOSSEN", null, null)))
                        .hasRootCauseInstanceOf(IllegalStateException.class);
                assertThat(in(thread, "urinet", () -> register.finde(code, false)).orElseThrow().status().name())
                        .isEqualTo("LAUFEND");
            } finally {
                try (Connection c = datenbank.getConnection()) {
                    for (String schema : List.of("m_urinet", "m_vhf_gsk")) {
                        try (PreparedStatement loeschen = c.prepareStatement(
                                "delete from " + schema + ".quelle where code = ?")) {
                            loeschen.setString(1, code);
                            loeschen.executeUpdate();
                        }
                    }
                }
            }
        }
    }

    @Test
    void gmailGeheimnisIstAnServerangabenGebundenUndAenderungenVerwerfenEs() throws Exception {
        if (!imRegister("urinet")) {
            provisionierung.anlegen("urinet", null, null);
        }
        String code = "gmail-" + UUID.randomUUID().toString().substring(0, 8);
        String nichtZuordenbar = "gmail-" + UUID.randomUUID().toString().substring(0, 8);
        String konfiguration = gmailKonfiguration("imap.gmail.com", 993, "test@example.invalid",
                "2020-01-01");
        String geaenderteKonfiguration = gmailKonfiguration("imap.gmail.com", 993,
                "synthetisch-neu@example.invalid", "2020-01-01");
        AtomicInteger abrufe = new AtomicInteger();
        PostfachPort postfach = new PostfachPort() {
            @Override
            public Abruf abrufen(Postfach ziel, String passwort, int max, Verarbeiter verarbeiter) {
                return new Abruf(0, 0);
            }

            @Override
            public Abruf abrufenNurLesend(Postfach ziel, String passwort, String label, LocalDate seit, int max,
                                          Verarbeiter verarbeiter) {
                assertThat(ziel).isEqualTo(new Postfach("imap.gmail.com", 993, "test@example.invalid"));
                assertThat(passwort).isEqualTo("synthetisches-app-passwort");
                abrufe.incrementAndGet();
                return new Abruf(0, 0);
            }
        };
        GmailImportHandler handler = new GmailImportHandler(verwaltung, gmail, postfach);

        try (ExecutorService thread = Executors.newSingleThreadExecutor()) {
            try {
                UUID quelleId = UUID.randomUUID();
                QuellLauf laufVorhandenesGeheimnis = in(thread, "urinet", () -> {
                    register.anlegen(quelleId, code, "Synthetische Quelle", QuellenTyp.GMAIL_LABEL,
                            konfiguration, Optional.empty());
                    register.geheimnisSetzen(code, verschluesselung.verschluesseln(
                            "synthetisches-app-passwort".getBytes(java.nio.charset.StandardCharsets.UTF_8),
                            "quelle:m_urinet:" + code));
                    return verwaltung.laufStarten(code, "ECHT", Optional.empty());
                });
                thread.submit(() -> kontext.mit(new MandantCode("urinet"), () -> {
                    handler.ausfuehren(gmailAuftrag(laufVorhandenesGeheimnis.id()));
                    return null;
                })).get(30, TimeUnit.SECONDS);
                assertThat(in(thread, "urinet", () -> register.lauf(laufVorhandenesGeheimnis.id(), false))
                        .orElseThrow().status()).isEqualTo(QuellLaufStatus.FERTIG);
                assertThat(in(thread, "urinet", () -> register.finde(code, false)).orElseThrow().geheimnisGesetzt())
                        .isTrue();
                assertThat(abrufe).hasValue(1);

                QuellLauf unveraenderterLauf = in(thread, "urinet",
                        () -> verwaltung.laufStarten(code, "ECHT", Optional.empty()));
                thread.submit(() -> kontext.mit(new MandantCode("urinet"), () -> {
                    handler.ausfuehren(gmailAuftrag(unveraenderterLauf.id()));
                    return null;
                })).get(30, TimeUnit.SECONDS);
                assertThat(in(thread, "urinet", () -> register.lauf(unveraenderterLauf.id(), false))
                        .orElseThrow().status()).isEqualTo(QuellLaufStatus.FERTIG);
                assertThat(abrufe).hasValue(2);

                in(thread, "urinet", () -> {
                    Quelle quelle = register.finde(code, false).orElseThrow();
                    verwaltung.aendern(code, quelle.version(), null, null, geaenderteKonfiguration);
                    return null;
                });
                assertThat(in(thread, "urinet", () -> register.finde(code, false)).orElseThrow().geheimnisGesetzt())
                        .isFalse();
                QuellLauf geaenderterLauf = in(thread, "urinet",
                        () -> verwaltung.laufStarten(code, "ECHT", Optional.empty()));
                thread.submit(() -> kontext.mit(new MandantCode("urinet"), () -> {
                    handler.ausfuehren(gmailAuftrag(geaenderterLauf.id()));
                    return null;
                })).get(30, TimeUnit.SECONDS);
                assertThat(in(thread, "urinet", () -> register.lauf(geaenderterLauf.id(), false))
                        .orElseThrow().status()).isEqualTo(QuellLaufStatus.ABGEBROCHEN);
                assertThat(abrufe).hasValue(2);

                QuellLauf laufNichtZuordenbar = in(thread, "urinet", () -> {
                    register.anlegen(UUID.randomUUID(), nichtZuordenbar, "Synthetische Quelle",
                            QuellenTyp.GMAIL_LABEL, konfiguration, Optional.empty());
                    register.geheimnisSetzen(nichtZuordenbar, verschluesselung.verschluesseln(
                            "nicht-zuordenbares-synthetisches-geheimnis"
                                    .getBytes(java.nio.charset.StandardCharsets.UTF_8),
                            "quelle:m_vhf_gsk:" + nichtZuordenbar));
                    return verwaltung.laufStarten(nichtZuordenbar, "ECHT", Optional.empty());
                });
                thread.submit(() -> kontext.mit(new MandantCode("urinet"), () -> {
                    handler.ausfuehren(gmailAuftrag(laufNichtZuordenbar.id()));
                    return null;
                })).get(30, TimeUnit.SECONDS);
                assertThat(in(thread, "urinet", () -> register.lauf(laufNichtZuordenbar.id(), false))
                        .orElseThrow().status()).isEqualTo(QuellLaufStatus.ABGEBROCHEN);
                assertThat(in(thread, "urinet", () -> register.geheimnisLaden(nichtZuordenbar))).isEmpty();
                assertThat(abrufe).hasValue(2);
            } finally {
                try (Connection verbindung = datenbank.getConnection()) {
                    for (String quelle : List.of(code, nichtZuordenbar)) {
                        for (String sql : List.of(
                                "delete from m_urinet.gmail_label_fortschritt where quelle_id "
                                        + "in (select id from m_urinet.quelle where code = ?)",
                                "update m_urinet.quelle set letzter_lauf = null where code = ?",
                                "delete from m_urinet.quelle_lauf where quelle_id "
                                        + "in (select id from m_urinet.quelle where code = ?)",
                                "delete from m_urinet.quelle where code = ?")) {
                            try (PreparedStatement befehl = verbindung.prepareStatement(sql)) {
                                befehl.setString(1, quelle);
                                befehl.executeUpdate();
                            }
                        }
                    }
                }
            }
        }
    }

    private static Auftrag gmailAuftrag(UUID laufId) {
        return new Auftrag(1, new MandantCode("urinet"), new AuftragTyp("QUELLLAUF_GMAIL"),
                new Nutzlast(Map.of("laufId", laufId, "trocken", false)), 0);
    }

    @Test
    void gmailQuelleLehntNichtZugelassenenServerBeimAnlegenUndAendernAb() throws Exception {
        if (!imRegister("urinet")) {
            provisionierung.anlegen("urinet", null, null);
        }
        String code = "gmail-" + UUID.randomUUID().toString().substring(0, 8);
        String gueltig = gmailKonfiguration("2026-01-01");
        String ungueltig = gmailKonfiguration("mail.example.invalid", 993, "test@example.invalid", "2026-01-01");
        try (ExecutorService thread = Executors.newSingleThreadExecutor()) {
            assertThatThrownBy(() -> in(thread, "urinet", () ->
                    verwaltung.anlegen(code, "Synthetische Quelle", "GMAIL_LABEL", ungueltig, null)))
                    .hasRootCauseInstanceOf(FachFehler.class);
            assertThat(in(thread, "urinet", () -> register.finde(code, false))).isEmpty();

            in(thread, "urinet", () ->
                    verwaltung.anlegen(code, "Synthetische Quelle", "GMAIL_LABEL", gueltig, null));
            in(thread, "urinet", () -> {
                verwaltung.geheimnisSetzen(code, UUID.randomUUID().toString());
                return null;
            });
            Quelle quelle = in(thread, "urinet", () -> register.finde(code, false)).orElseThrow();
            byte[] vorher = in(thread, "urinet", () -> register.geheimnisLaden(code)).orElseThrow();
            assertThatThrownBy(() -> in(thread, "urinet", () ->
                    verwaltung.aendern(code, quelle.version(), null, null, ungueltig)))
                    .hasRootCauseInstanceOf(FachFehler.class);
            Quelle unveraendert = in(thread, "urinet", () -> register.finde(code, false)).orElseThrow();
            assertThat(unveraendert.konfiguration()).contains("imap.gmail.com").doesNotContain("mail.example.invalid");
            assertThat(unveraendert.version()).isEqualTo(quelle.version());
            assertThat(in(thread, "urinet", () -> register.geheimnisLaden(code))).hasValueSatisfying(
                    nachher -> assertThat(nachher).containsExactly(vorher));
        } finally {
            quelleLoeschen(code);
        }
    }

    @Test
    void vorhandeneQuelleMitNichtZugelassenemServerVerbindetSichNicht() throws Exception {
        if (!imRegister("urinet")) {
            provisionierung.anlegen("urinet", null, null);
        }
        String code = "gmail-" + UUID.randomUUID().toString().substring(0, 8);
        AtomicInteger abrufe = new AtomicInteger();
        PostfachPort postfach = new PostfachPort() {
            @Override
            public Abruf abrufen(Postfach ziel, String passwort, int max, Verarbeiter verarbeiter) {
                return new Abruf(0, 0);
            }

            @Override
            public Abruf abrufenNurLesend(Postfach ziel, String passwort, String label, LocalDate seit, int max,
                                          Verarbeiter verarbeiter) {
                abrufe.incrementAndGet();
                return new Abruf(0, 0);
            }
        };
        GmailImportHandler handler = new GmailImportHandler(verwaltung, gmail, postfach);

        try (ExecutorService thread = Executors.newSingleThreadExecutor()) {
            QuellLauf lauf = in(thread, "urinet", () -> {
                register.anlegen(UUID.randomUUID(), code, "Synthetische Quelle", QuellenTyp.GMAIL_LABEL,
                        gmailKonfiguration("mail.example.invalid", 993, "test@example.invalid", "2026-01-01"),
                        Optional.empty());
                register.geheimnisSetzen(code, verschluesselung.verschluesseln(
                        "synthetisches-app-passwort".getBytes(java.nio.charset.StandardCharsets.UTF_8),
                        "quelle:m_urinet:" + code));
                return verwaltung.laufStarten(code, "ECHT", Optional.empty());
            });
            thread.submit(() -> kontext.mit(new MandantCode("urinet"), () -> {
                handler.ausfuehren(gmailAuftrag(lauf.id()));
                return null;
            })).get(30, TimeUnit.SECONDS);

            QuellLauf beendet = in(thread, "urinet", () -> register.lauf(lauf.id(), false)).orElseThrow();
            assertThat(beendet.status()).isEqualTo(QuellLaufStatus.ABGEBROCHEN);
            assertThat(beendet.meldungen()).anySatisfy(meldung -> assertThat(meldung)
                    .contains("QUELLE_KONFIGURATION").doesNotContain("mail.example.invalid"));
            assertThat(abrufe).hasValue(0);
            assertThat(in(thread, "urinet", () -> register.geheimnisLaden(code))).isEmpty();
        } finally {
            quelleLoeschen(code);
        }
    }

    @Test
    void uebergrosseNachrichtBleibtMitGrundUndZaehlerUeberZweiLaeufeErhalten() throws Exception {
        if (!imRegister("urinet")) {
            provisionierung.anlegen("urinet", null, null);
        }
        String code = "gmail-" + UUID.randomUUID().toString().substring(0, 8);
        String id = "<" + UUID.randomUUID() + "@example.invalid>";
        MandantCode mandant = new MandantCode("urinet");
        UUID quelle = UUID.randomUUID();
        try (ExecutorService thread = Executors.newSingleThreadExecutor()) {
            UUID erster = in(thread, "urinet", () -> {
                register.anlegen(quelle, code, "Test", QuellenTyp.GMAIL_LABEL,
                        gmailKonfiguration("2026-01-01"), Optional.empty());
                return register.laufAnlegen(quelle, LaufArt.ECHT, Optional.empty()).id();
            });
            assertThat(in(thread, "urinet", () -> gmail.zuGross(mandant, code, erster, id))).isZero();
            QuellLauf bericht = in(thread, "urinet", () -> register.laufBeenden(erster, QuellLaufStatus.FERTIG,
                    Optional.empty(), 0, List.of()));
            assertThat(bericht.zaehler()).isEqualTo(new Zaehler(1, 0, 0, 0, 0, 1));
            assertThat(bericht.meldungen()).contains("Gmail: 1 abgelehnt, Grund DATEI_ZU_GROSS. "
                    + "Bitte die Nachricht im Gmail-Label prüfen.");
            UUID zweiter = in(thread, "urinet", () -> register.laufAnlegen(quelle, LaufArt.ECHT,
                    Optional.empty()).id());
            assertThat(in(thread, "urinet", () -> gmail.zuGross(mandant, code, zweiter, id))).isEqualTo(1);
            assertThat(in(thread, "urinet", () -> register.lauf(erster, false)).orElseThrow().meldungen())
                    .contains("Gmail: 1 abgelehnt, Grund DATEI_ZU_GROSS. "
                            + "Bitte die Nachricht im Gmail-Label prüfen.");
        } finally {
            try (Connection verbindung = datenbank.getConnection()) {
                for (String sql : List.of("delete from m_urinet.gmail_anhang_ablehnung where message_id = ?",
                        "delete from m_urinet.mail_eingang where message_id = ?")) {
                    try (PreparedStatement befehl = verbindung.prepareStatement(sql)) {
                        befehl.setString(1, id);
                        befehl.executeUpdate();
                    }
                }
                for (String sql : List.of("update m_urinet.quelle set letzter_lauf = null where code = ?",
                        "delete from m_urinet.quelle_lauf where quelle_id in "
                                + "(select id from m_urinet.quelle where code = ?)",
                        "delete from m_urinet.quelle where code = ?")) {
                    try (PreparedStatement befehl = verbindung.prepareStatement(sql)) {
                        befehl.setString(1, code);
                        befehl.executeUpdate();
                    }
                }
            }
        }
    }

    @Test
    void gmailTrockenlaufPrueftJedenAnhangWieDerEchteLauf(@TempDir Path temp) throws Exception {
        if (!imRegister("urinet")) {
            provisionierung.anlegen("urinet", null, null);
        }
        String code = "gmail-" + UUID.randomUUID().toString().substring(0, 8);
        String id = "<" + UUID.randomUUID() + "@example.invalid>";
        Path pdf = temp.resolve("synthetisch.pdf");
        Path ungueltig = temp.resolve("synthetisch.bin");
        Files.writeString(pdf, "%PDF-1.4\n% " + UUID.randomUUID() + "\n%%EOF\n");
        Files.writeString(ungueltig, "synthetisch");
        PostfachPort.Nachricht nachricht = new PostfachPort.Nachricht(id, Optional.empty(), Optional.empty(),
                Optional.empty(), temp.resolve("nachricht.eml"),
                List.of(new PostfachPort.Anhang(pdf, Optional.empty()),
                        new PostfachPort.Anhang(pdf, Optional.empty()),
                        new PostfachPort.Anhang(ungueltig, Optional.empty())), "");
        MandantCode mandant = new MandantCode("urinet");
        try (ExecutorService thread = Executors.newSingleThreadExecutor()) {
            assertThatThrownBy(() -> in(thread, "urinet", () -> {
                UUID quelle = UUID.randomUUID();
                register.anlegen(quelle, code, "Test", QuellenTyp.GMAIL_LABEL,
                        gmailKonfiguration("2026-01-01"), Optional.empty());
                var ids = new HashSet<String>();
                var hashes = new HashSet<String>();
                MailErfassen.GmailTrockenErgebnis trocken = gmail.trockenPruefen(mandant, nachricht, false,
                        ids, hashes);
                assertThat(trocken.neu()).isEqualTo(1);
                assertThat(trocken.dubletten()).isEqualTo(1);
                assertThat(trocken.uebersprungen()).isZero();
                assertThat(trocken.fehler()).containsExactly(Fehlercode.DATEITYP_UNBEKANNT);
                assertThat(mailRegister.status(mandant, id)).isEmpty();
                assertThat(register.gmailFortschritt(code)).isEmpty();
                assertThat(gmail.trockenPruefen(mandant, nachricht, false, ids, hashes).uebersprungen()).isEqualTo(3);

                QuellLauf lauf = register.laufAnlegen(quelle, LaufArt.ECHT, Optional.empty());
                int uebersprungen = gmail.verarbeiten(mandant, code, lauf.id(), nachricht, false);
                QuellLauf beendet = register.laufBeenden(lauf.id(), QuellLaufStatus.FERTIG, Optional.empty(),
                        uebersprungen, List.of());
                assertThat(beendet.zaehler()).isEqualTo(new Zaehler(3, trocken.neu(), trocken.dubletten(), 0,
                        trocken.uebersprungen(), trocken.fehler().size()));
                MailErfassen.GmailTrockenErgebnis bekannt = gmail.trockenPruefen(mandant, nachricht, false,
                        new HashSet<>(), new HashSet<>());
                assertThat(bekannt.uebersprungen()).isEqualTo(3);
                PostfachPort.Nachricht andere = new PostfachPort.Nachricht("<" + UUID.randomUUID()
                        + "@example.invalid>", Optional.empty(), Optional.empty(), Optional.empty(),
                        nachricht.eml(), List.of(new PostfachPort.Anhang(pdf, Optional.empty())), "");
                assertThat(gmail.trockenPruefen(mandant, andere, false, new HashSet<>(), new HashSet<>())
                        .dubletten()).isEqualTo(1);
                throw new IllegalStateException("Synthetischen Testlauf zurückrollen");
            })).hasRootCauseMessage("Synthetischen Testlauf zurückrollen");
        }
    }

    @Test
    void gmailVerarbeitetTeilweiseAbgelehnteNachrichtAuchBeiZweitemLaufNurEinmal(@TempDir Path temp)
            throws Exception {
        if (!imRegister("urinet")) {
            provisionierung.anlegen("urinet", null, null);
        }
        String code = "gmail-" + UUID.randomUUID().toString().substring(0, 8);
        String id = "<" + UUID.randomUUID() + "@example.invalid>";
        Path pdf = temp.resolve("synthetisch.pdf");
        Path ungueltig = temp.resolve("synthetisch.bin");
        Files.writeString(pdf, "%PDF-1.4\n% " + UUID.randomUUID() + "\n%%EOF\n");
        Files.writeString(ungueltig, "synthetisch");
        PostfachPort.Nachricht nachricht = new PostfachPort.Nachricht(id, Optional.empty(), Optional.empty(),
                Optional.empty(), temp.resolve("nachricht.eml"),
                List.of(new PostfachPort.Anhang(pdf, Optional.empty()),
                        new PostfachPort.Anhang(ungueltig, Optional.empty())), "");
        MandantCode mandant = new MandantCode("urinet");
        try (ExecutorService thread = Executors.newSingleThreadExecutor()) {
            assertThatThrownBy(() -> in(thread, "urinet", () -> {
                UUID quelleId = UUID.randomUUID();
                register.anlegen(quelleId, code, "Test", QuellenTyp.GMAIL_LABEL,
                        gmailKonfiguration("2026-01-01"), Optional.empty());
                QuellLauf erster = register.laufAnlegen(quelleId, LaufArt.ECHT, Optional.empty());
                int uebersprungen = gmail.verarbeiten(mandant, code, erster.id(), nachricht, false);
                QuellLauf beendet = register.laufBeenden(erster.id(), QuellLaufStatus.FERTIG, Optional.empty(),
                        uebersprungen, List.of());
                assertThat(beendet.zaehler()).isEqualTo(new Zaehler(2, 1, 0, 0, 0, 1));
                assertThat(beendet.meldungen()).contains("Gmail: 1 abgelehnt, Grund DATEITYP_UNBEKANNT. "
                        + "Bitte die Nachricht im Gmail-Label prüfen.");
                QuellLauf zweiter = register.laufAnlegen(quelleId, LaufArt.ECHT, Optional.empty());
                int nochmal = gmail.verarbeiten(mandant, code, zweiter.id(), nachricht, false);
                assertThat(nochmal).isEqualTo(2);
                assertThat(register.lauf(zweiter.id(), false).orElseThrow().zaehler().neu()).isZero();
                throw new IllegalStateException("Synthetischen Testlauf zurückrollen");
            })).hasRootCauseMessage("Synthetischen Testlauf zurückrollen");
        }
    }

    @Test
    void abgelehnterAnhangBleibtUeberZweiGetrennteLaeufeNachvollziehbar(@TempDir Path temp) throws Exception {
        if (!imRegister("urinet")) {
            provisionierung.anlegen("urinet", null, null);
        }
        String code = "gmail-" + UUID.randomUUID().toString().substring(0, 8);
        String id = "<" + UUID.randomUUID() + "@example.invalid>";
        Path datei = temp.resolve("unbekannt.bin");
        Files.writeString(datei, "synthetisch");
        MandantCode mandant = new MandantCode("urinet");
        PostfachPort.Nachricht nachricht = new PostfachPort.Nachricht(id, Optional.empty(), Optional.empty(),
                Optional.empty(), temp.resolve("nachricht.eml"),
                List.of(new PostfachPort.Anhang(datei, Optional.empty())), "");
        try (ExecutorService thread = Executors.newSingleThreadExecutor()) {
            UUID quelle = UUID.randomUUID();
            UUID erster = in(thread, "urinet", () -> {
                register.anlegen(quelle, code, "Test", QuellenTyp.GMAIL_LABEL,
                        gmailKonfiguration("2026-01-01"), Optional.empty());
                return register.laufAnlegen(quelle, LaufArt.ECHT, Optional.empty()).id();
            });
            assertThat(in(thread, "urinet", () -> gmail.verarbeiten(mandant, code, erster, nachricht, false)))
                    .isZero();
            QuellLauf bericht = in(thread, "urinet", () -> register.laufBeenden(erster, QuellLaufStatus.FERTIG,
                    Optional.empty(), 0, List.of()));
            assertThat(bericht.zaehler().fehler()).isEqualTo(1);
            assertThat(bericht.meldungen()).contains("Gmail: 1 abgelehnt, Grund DATEITYP_UNBEKANNT. "
                    + "Bitte die Nachricht im Gmail-Label prüfen.");
            UUID zweiter = in(thread, "urinet", () -> register.laufAnlegen(quelle, LaufArt.ECHT,
                    Optional.empty()).id());
            assertThat(in(thread, "urinet", () -> gmail.verarbeiten(mandant, code, zweiter, nachricht, false)))
                    .isEqualTo(1);
            assertThat(in(thread, "urinet", () -> register.lauf(zweiter, false)).orElseThrow().zaehler().neu())
                    .isZero();
        } finally {
            try (Connection verbindung = datenbank.getConnection()) {
                for (String sql : List.of("delete from m_urinet.gmail_anhang_ablehnung where message_id = ?",
                        "delete from m_urinet.mail_eingang where message_id = ?")) {
                    try (PreparedStatement befehl = verbindung.prepareStatement(sql)) {
                        befehl.setString(1, id);
                        befehl.executeUpdate();
                    }
                }
                for (String sql : List.of("update m_urinet.quelle set letzter_lauf = null where code = ?",
                        "delete from m_urinet.quelle_lauf where quelle_id in "
                                + "(select id from m_urinet.quelle where code = ?)",
                        "delete from m_urinet.quelle where code = ?")) {
                    try (PreparedStatement befehl = verbindung.prepareStatement(sql)) {
                        befehl.setString(1, code);
                        befehl.executeUpdate();
                    }
                }
            }
        }
    }

    @Test
    void gmailAblehnungenWerdenJeAnhangUndLaufGezähltUndImBerichtAusgewiesen() throws Exception {
        for (String mandant : List.of("urinet", "vhf-gsk")) {
            if (!imRegister(mandant)) {
                provisionierung.anlegen(mandant, null, null);
            }
        }
        String code = "gmail-" + UUID.randomUUID().toString().substring(0, 8);
        String id = "<" + UUID.randomUUID() + "@example.invalid>";
        MandantCode urinet = new MandantCode("urinet");
        try (ExecutorService thread = Executors.newSingleThreadExecutor()) {
            UUID laufId = in(thread, "urinet", () -> {
                UUID quelleId = UUID.randomUUID();
                register.anlegen(quelleId, code, "Test", QuellenTyp.GMAIL_LABEL,
                        gmailKonfiguration("2026-01-01"), Optional.empty());
                QuellLauf lauf = register.laufAnlegen(quelleId, LaufArt.ECHT, Optional.empty());
                mailRegister.eintragen(urinet, id, Optional.empty(), Optional.empty(), MailStatus.ERFASST,
                        ch.urinet.archiv.integration.domain.mail.MailHerkunft.GMAIL_LABEL);
                register.gmailAblehnungenEintragen(lauf.id(), id,
                        List.of(new MailErfassen.GmailAblehnung(2, Fehlercode.DATEI_UNGUELTIG)));
                register.verbuchen(lauf.id(), 1, 0, 1);
                return lauf.id();
            });
            QuellLauf lauf = in(thread, "urinet", () -> register.lauf(laufId, false)).orElseThrow();
            assertThat(lauf.zaehler()).isEqualTo(new Zaehler(2, 1, 0, 0, 0, 1));
            assertThat(lauf.meldungen()).contains("Gmail: 1 abgelehnt, Grund DATEI_UNGUELTIG. "
                    + "Bitte die Nachricht im Gmail-Label prüfen.");
            assertThat(in(thread, "vhf-gsk", () -> register.lauf(laufId, false))).isEmpty();
        } finally {
            try (Connection verbindung = datenbank.getConnection()) {
                for (String sql : List.of("delete from m_urinet.gmail_anhang_ablehnung where message_id = ?",
                        "delete from m_urinet.mail_eingang where message_id = ?")) {
                    try (PreparedStatement befehl = verbindung.prepareStatement(sql)) {
                        befehl.setString(1, id);
                        befehl.executeUpdate();
                    }
                }
                for (String sql : List.of("update m_urinet.quelle set letzter_lauf = null where code = ?",
                        "delete from m_urinet.quelle_lauf where quelle_id in "
                                + "(select id from m_urinet.quelle where code = ?)",
                        "delete from m_urinet.quelle where code = ?")) {
                    try (PreparedStatement befehl = verbindung.prepareStatement(sql)) {
                        befehl.setString(1, code);
                        befehl.executeUpdate();
                    }
                }
            }
        }
    }

    @Test
    void gmailUebernahmeAusQuarantaeneBleibtMandantenspezifisch() throws Exception {
        List<String> mandanten = List.of("urinet", "vhf-gsk");
        for (String mandant : mandanten) {
            if (!imRegister(mandant)) {
                provisionierung.anlegen(mandant, null, null);
            }
        }
        String quarantaeneId = "<" + UUID.randomUUID() + "@example.invalid>";
        String bekannteId = "<" + UUID.randomUUID() + "@example.invalid>";
        Absenderpruefung nachweis = new Absenderpruefung(false, Grund.DMARC_NICHT_PASS,
                Optional.of("mail-auth"), DmarcErgebnis.FAIL);
        PostfachPort.Nachricht quarantaeneNachricht = new PostfachPort.Nachricht(quarantaeneId,
                Optional.of("gmail@example.invalid"), Optional.of("Gmail-Betreff"), Optional.empty(),
                Path.of("synthetische-nachricht.eml"), List.of(), "");
        PostfachPort.Nachricht bekannteNachricht = new PostfachPort.Nachricht(bekannteId,
                Optional.of("gmail@example.invalid"), Optional.of("Gmail-Betreff"), Optional.empty(),
                Path.of("synthetische-nachricht.eml"), List.of(), "");

        try (ExecutorService thread = Executors.newSingleThreadExecutor()) {
            for (String mandant : mandanten) {
                MandantCode code = new MandantCode(mandant);
                in(thread, mandant, () -> {
                    mailRegister.eintragen(code, quarantaeneId, Optional.of("postfach@example.invalid"),
                            Optional.of("Postfach-Betreff"), MailStatus.QUARANTAENE, MailHerkunft.POSTFACH, nachweis);
                    mailRegister.eintragen(code, bekannteId, Optional.of("bekannt@example.invalid"),
                            Optional.of("Bekannter Betreff"), MailStatus.ERFASST, MailHerkunft.POSTFACH, nachweis);
                    return null;
                });
            }

            MandantCode urinet = new MandantCode("urinet");
            MailErfassen.GmailErgebnis uebernommen = in(thread, "urinet",
                    () -> mailErfassen.erfassenGmail(urinet, quarantaeneNachricht, false));
            assertThat(uebernommen.uebersprungen()).isEqualTo(1);
            assertMailEingang("urinet", quarantaeneId, MailStatus.ERFASST, MailHerkunft.GMAIL_LABEL,
                    "gmail@example.invalid", "Gmail-Betreff", nachweis);
            assertMailEingang("vhf-gsk", quarantaeneId, MailStatus.QUARANTAENE, MailHerkunft.POSTFACH,
                    "postfach@example.invalid", "Postfach-Betreff", nachweis);

            for (String mandant : mandanten) {
                MandantCode code = new MandantCode(mandant);
                MailErfassen.GmailErgebnis bereitsBekannt = in(thread, mandant,
                        () -> mailErfassen.erfassenGmail(code, bekannteNachricht, false));
                assertThat(bereitsBekannt.uebersprungen()).isEqualTo(1);
                assertMailEingang(mandant, bekannteId, MailStatus.ERFASST, MailHerkunft.POSTFACH,
                        "bekannt@example.invalid", "Bekannter Betreff", nachweis);
            }
        } finally {
            for (String mandant : mandanten) {
                try (Connection verbindung = datenbank.getConnection();
                     PreparedStatement befehl = verbindung.prepareStatement(
                             "delete from " + new MandantCode(mandant).schema()
                                     + ".mail_eingang where message_id in (?, ?)")) {
                    befehl.setString(1, quarantaeneId);
                    befehl.setString(2, bekannteId);
                    befehl.executeUpdate();
                }
            }
        }
    }

    private void assertMailEingang(String mandant, String messageId, MailStatus status, MailHerkunft herkunft,
                                   String absender, String betreff, Absenderpruefung nachweis) throws Exception {
        String schema = new MandantCode(mandant).schema();
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement("select status, herkunft, absender, betreff, "
                     + "absender_bestaetigt, absender_pruefung_grund, authserv_id, dmarc_ergebnis from "
                     + schema + ".mail_eingang where message_id = ?")) {
            abfrage.setString(1, messageId);
            try (ResultSet zeile = abfrage.executeQuery()) {
                assertThat(zeile.next()).isTrue();
                assertThat(zeile.getString("status")).isEqualTo(status.name());
                assertThat(zeile.getString("herkunft")).isEqualTo(herkunft.name());
                assertThat(zeile.getString("absender")).isEqualTo(absender);
                assertThat(zeile.getString("betreff")).isEqualTo(betreff);
                assertThat(zeile.getBoolean("absender_bestaetigt")).isEqualTo(nachweis.bestaetigt());
                assertThat(zeile.getString("absender_pruefung_grund")).isEqualTo(nachweis.grund().name());
                assertThat(zeile.getString("authserv_id")).isEqualTo(nachweis.authservId().orElseThrow());
                assertThat(zeile.getString("dmarc_ergebnis")).isEqualTo(nachweis.dmarcErgebnis().name());
                assertThat(zeile.next()).isFalse();
            }
        }
    }

    @Test
    void lesefehlerRolltMessageIdZurueckUndDerNaechsteLaufKannSieErfassen(@TempDir Path temp) throws Exception {
        if (!imRegister("urinet")) {
            provisionierung.anlegen("urinet", null, null);
        }
        String id = "<" + UUID.randomUUID() + "@example.invalid>";
        Path datei = temp.resolve("anhang.png");
        MandantCode mandant = new MandantCode("urinet");
        PostfachPort.Nachricht nachricht = new PostfachPort.Nachricht(id, Optional.empty(), Optional.empty(),
                Optional.empty(), temp.resolve("nachricht.eml"),
                List.of(new PostfachPort.Anhang(datei, Optional.empty())), "");
        try (ExecutorService thread = Executors.newSingleThreadExecutor()) {
            assertThatThrownBy(() -> in(thread, "urinet",
                    () -> mailErfassen.erfassenGmail(mandant, nachricht, false)))
                    .hasRootCauseInstanceOf(java.nio.file.NoSuchFileException.class);
            assertThat(in(thread, "urinet", () -> mailRegister.status(mandant, id))).isEmpty();
            Files.write(datei, new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n'});
            MailErfassen.GmailErgebnis zweiter = in(thread, "urinet",
                    () -> mailErfassen.erfassenGmail(mandant, nachricht, false));
            assertThat(zweiter.uebersprungen()).isEqualTo(1);
            assertThat(in(thread, "urinet", () -> mailRegister.status(mandant, id))).contains(MailStatus.ERFASST);
        } finally {
            try (Connection verbindung = datenbank.getConnection();
                 PreparedStatement befehl = verbindung.prepareStatement(
                         "delete from m_urinet.mail_eingang where message_id = ?")) {
                befehl.setString(1, id);
                befehl.executeUpdate();
            }
        }
    }

    @Test
    void vorgezogenesStartdatumSetztNurEigenenCursorZurueckUndNichtBeiLauf() throws Exception {
        for (String mandant : List.of("urinet", "vhf-gsk")) {
            if (!imRegister(mandant)) {
                provisionierung.anlegen(mandant, null, null);
            }
        }
        String code = "gmail-" + UUID.randomUUID().toString().substring(0, 8);
        String alt = gmailKonfiguration("2026-06-01");
        String neu = gmailKonfiguration("2026-01-01");
        GmailFortschritt fortschritt = new GmailFortschritt("Testlabel", 42, 100);
        try (ExecutorService thread = Executors.newSingleThreadExecutor()) {
            for (String mandant : List.of("urinet", "vhf-gsk")) {
                in(thread, mandant, () -> {
                    register.anlegen(UUID.randomUUID(), code, "Test", QuellenTyp.GMAIL_LABEL, alt, Optional.empty());
                    register.gmailFortschrittSetzen(code, fortschritt);
                    return null;
                });
            }
            Quelle quelle = in(thread, "urinet", () -> register.finde(code, false)).orElseThrow();
            assertThatThrownBy(() -> in(thread, "urinet",
                    () -> verwaltung.aendern(code, quelle.version() + 1, null, null, neu)))
                    .hasRootCauseInstanceOf(FachFehler.class);
            assertThat(in(thread, "urinet", () -> register.gmailFortschritt(code))).contains(fortschritt);
            in(thread, "urinet", () -> verwaltung.aendern(code, quelle.version(), null, null, neu));
            assertThat(in(thread, "urinet", () -> register.gmailFortschritt(code))).isEmpty();
            assertThat(in(thread, "vhf-gsk", () -> register.gmailFortschritt(code))).contains(fortschritt);
            QuellLauf aktiverLauf = in(thread, "urinet", () -> {
                register.gmailFortschrittSetzen(code, fortschritt);
                return verwaltung.laufStarten(code, "ECHT", Optional.empty());
            });
            Quelle laufend = in(thread, "urinet", () -> register.finde(code, false)).orElseThrow();
            assertThatThrownBy(() -> in(thread, "urinet",
                    () -> verwaltung.aendern(code, laufend.version(), null, null, alt)))
                    .hasRootCauseInstanceOf(FachFehler.class);
            assertThat(in(thread, "urinet", () -> register.gmailFortschritt(code))).contains(fortschritt);
            in(thread, "urinet", () -> verwaltung.laufAbschliessen(aktiverLauf.id(), Optional.empty(), 0,
                    List.of(), true));
            in(thread, "urinet", () -> verwaltung.aendern(code, laufend.version(), null, null,
                    gmailKonfiguration("2025-01-01")));
            assertThatThrownBy(() -> in(thread, "urinet", () -> {
                verwaltung.gmailFortschrittSetzen(code, aktiverLauf.id(), fortschritt);
                return null;
            })).hasRootCauseInstanceOf(FachFehler.class);
            assertThat(in(thread, "urinet", () -> register.gmailFortschritt(code))).isEmpty();
        } finally {
            try (Connection verbindung = datenbank.getConnection()) {
                for (String schema : List.of("m_urinet", "m_vhf_gsk")) {
                    for (String sql : List.of("delete from " + schema + ".gmail_label_fortschritt where quelle_id "
                                    + "in (select id from " + schema + ".quelle where code = ?)",
                            "update " + schema + ".quelle set letzter_lauf = null where code = ?",
                            "delete from " + schema + ".quelle_lauf where quelle_id in (select id from " + schema
                                    + ".quelle where code = ?)",
                            "delete from " + schema + ".quelle where code = ?")) {
                        try (PreparedStatement befehl = verbindung.prepareStatement(sql)) {
                            befehl.setString(1, code);
                            befehl.executeUpdate();
                        }
                    }
                }
            }
        }
    }

    private static String gmailKonfiguration(String seit) {
        return gmailKonfiguration("imap.gmail.com", seit);
    }

    private static String gmailKonfiguration(String host, String seit) {
        return gmailKonfiguration(host, 993, "test@example.invalid", seit);
    }

    private static String gmailKonfiguration(String host, int port, String benutzer, String seit) {
        return "{\"host\":\"" + host + "\",\"port\":" + port + ",\"benutzer\":\"" + benutzer + "\","
                + "\"label\":\"Testlabel\",\"seit\":\"" + seit + "\",\"ohneAnhang\":false,\"maxJeLauf\":10}";
    }

    private void quelleLoeschen(String code) throws Exception {
        try (Connection verbindung = datenbank.getConnection()) {
            for (String sql : List.of(
                    "delete from m_urinet.gmail_label_fortschritt where quelle_id "
                            + "in (select id from m_urinet.quelle where code = ?)",
                    "update m_urinet.quelle set letzter_lauf = null where code = ?",
                    "delete from m_urinet.quelle_lauf where quelle_id "
                            + "in (select id from m_urinet.quelle where code = ?)",
                    "delete from m_urinet.quelle where code = ?")) {
                try (PreparedStatement befehl = verbindung.prepareStatement(sql)) {
                    befehl.setString(1, code);
                    befehl.executeUpdate();
                }
            }
        }
    }

    @Test
    void vorhandenePruefsummenFuehrenJahresfreigabeSichtImMandantenschemaAus() throws Exception {
        if (!imRegister("vhf-gsk")) {
            provisionierung.anlegen("vhf-gsk", null, null);
        }
        Sichtregel sicht = new Sichtregel("synthetische-treuhand", Sichtregel.Unbestaetigt.KEINE,
                true, true, Sichtregel.Personal.ALLE, false, null, true);
        List<UUID> dokumentIds = List.of(UUID.randomUUID(), UUID.randomUUID());
        List<String> sha256 = dokumentIds.stream().map(id -> id.toString().replace("-", "").repeat(2)).toList();

        try {
            try (Connection verbindung = datenbank.getConnection();
                 PreparedStatement dokument = verbindung.prepareStatement(
                         "insert into m_vhf_gsk.dokument (id, quelle, vertraulichkeit, erstellt_von, status, "
                                 + "bestaetigt, bestaetigt_von) values (?, 'UPLOAD', 'NORMAL', 'test', "
                                 + "'EINGANGSKORB', now(), 'test')");
                 PreparedStatement unbestaetigtesDokument = verbindung.prepareStatement(
                         "insert into m_vhf_gsk.dokument (id, quelle, vertraulichkeit, erstellt_von, status, "
                                 + "bestaetigt, bestaetigt_von) values (?, 'UPLOAD', 'NORMAL', 'test', "
                                 + "'EINGANGSKORB', null, null)");
                 PreparedStatement datei = verbindung.prepareStatement(
                         "insert into m_vhf_gsk.dokument_datei (dokument_id, nr, rolle, sha256, status) "
                                 + "values (?, 1, 'ORIGINAL', ?, 'AKTIV')")) {
                dokument.setObject(1, dokumentIds.get(0));
                dokument.executeUpdate();
                datei.setObject(1, dokumentIds.get(0));
                datei.setString(2, sha256.get(0));
                datei.executeUpdate();
                unbestaetigtesDokument.setObject(1, dokumentIds.get(1));
                unbestaetigtesDokument.executeUpdate();
                datei.setObject(1, dokumentIds.get(1));
                datei.setString(2, sha256.get(1));
                datei.executeUpdate();
            }

            try (ExecutorService thread = Executors.newSingleThreadExecutor()) {
                Set<String> vorhanden = in(thread, "vhf-gsk", () -> register.vorhandenePruefsummen(
                        List.of(sha256.get(0), sha256.get(1), "0".repeat(64)), Optional.of(sicht), false));

                assertThat(vorhanden).containsExactly(sha256.get(0));
            }
        } finally {
            try (Connection verbindung = datenbank.getConnection();
                 PreparedStatement datei = verbindung.prepareStatement(
                         "delete from m_vhf_gsk.dokument_datei where dokument_id = ?");
                 PreparedStatement dokument = verbindung.prepareStatement(
                         "delete from m_vhf_gsk.dokument where id = ?")) {
                for (UUID dokumentId : dokumentIds) {
                    datei.setObject(1, dokumentId);
                    datei.executeUpdate();
                    dokument.setObject(1, dokumentId);
                    dokument.executeUpdate();
                }
            }
        }
    }

    @Test
    void seedNurFuerUrinetUndRegisterJeMandant() throws Exception {
        for (String code : new String[] {"urinet", "vhf-gsk"}) {
            if (!imRegister(code)) {
                provisionierung.anlegen(code, null, null);
            }
        }
        String code = "probe-" + UUID.randomUUID().toString().substring(0, 8);
        try (ExecutorService thread = Executors.newSingleThreadExecutor()) {
            List<String> urinet = in(thread, "urinet", () -> register.liste().stream().map(Quelle::code).toList());
            assertThat(urinet).contains("generatoren", "drive", "mac-ordner", "gmail", "crm-csv", "papier");
            assertThat(in(thread, "vhf-gsk", () -> register.liste().stream().map(Quelle::code).toList()))
                    .doesNotContain("generatoren", "drive", "mac-ordner", "gmail", "crm-csv", "papier");
            Quelle gmail = in(thread, "urinet", () -> register.finde("gmail", false)).orElseThrow();
            assertThat(gmail.typ()).isEqualTo(QuellenTyp.GMAIL_LABEL);
            assertThat(gmail.geheimnisGesetzt()).isFalse();
            assertThat(gmail.konfiguration()).isEqualTo("{}");
            GmailFortschritt fortschritt = new GmailFortschritt("Synthetisches Label", 4_200_001L, 83L);
            in(thread, "urinet", () -> {
                register.gmailFortschrittSetzen("gmail", fortschritt);
                return null;
            });
            assertThat(in(thread, "urinet", () -> register.gmailFortschritt("gmail"))).contains(fortschritt);
            assertThat(in(thread, "vhf-gsk", () -> register.gmailFortschritt("gmail"))).isEmpty();

            assertThat(in(thread, "vhf-gsk", () -> register.anlegen(UUID.randomUUID(), code, "Probe", QuellenTyp.ORDNER,
                    "{}", Optional.empty()))).isTrue();
            byte[] chiffrat = {11, 22, 33};
            in(thread, "vhf-gsk", () -> {
                register.geheimnisSetzen(code, chiffrat);
                return null;
            });
            assertThat(in(thread, "vhf-gsk", () -> register.geheimnisLaden(code)).orElseThrow())
                    .containsExactly(chiffrat);
            assertThat(in(thread, "urinet", () -> register.geheimnisLaden(code))).isEmpty();
            assertThat(in(thread, "urinet", () -> register.finde(code, false))).isEmpty();
            assertThat(in(thread, "vhf-gsk", () -> register.anlegen(UUID.randomUUID(), code, "Doppelt",
                    QuellenTyp.ORDNER, "{}", Optional.empty()))).isFalse();

            Quelle vhf = in(thread, "vhf-gsk", () -> register.finde(code, false)).orElseThrow();
            QuellLauf lauf = in(thread, "vhf-gsk", () -> register.laufAnlegen(vhf.id(), LaufArt.ECHT,
                    Optional.of("synthetisch")));
            in(thread, "vhf-gsk", () -> {
                register.verbuchen(lauf.id(), 2, 1, 1);
                return null;
            });
            assertThat(in(thread, "urinet", () -> register.lauf(lauf.id(), false))).isEmpty();
            QuellLauf gezaehlt = in(thread, "vhf-gsk", () -> register.lauf(lauf.id(), false)).orElseThrow();
            assertThat(gezaehlt.zaehler()).isEqualTo(new Zaehler(4, 2, 1, 0, 0, 1));
            assertThat(gezaehlt.zaehler().gehtAuf()).isTrue();
            assertThat(in(thread, "vhf-gsk", () -> register.finde(code, false)).orElseThrow().letzterLauf()
                    .map(QuellLauf::id)).contains(lauf.id());

            QuellLauf beendet = in(thread, "vhf-gsk", () -> register.laufBeenden(lauf.id(), QuellLaufStatus.FERTIG,
                    Optional.empty(), 3, List.of("drei übersprungen")));
            assertThat(beendet.zaehler()).isEqualTo(new Zaehler(7, 2, 1, 0, 3, 1));
            assertThat(beendet.meldungen()).containsExactly("drei übersprungen");
            assertThat(beendet.beendet()).isPresent();
            assertThat(in(thread, "vhf-gsk", () -> register.laufenderLauf(vhf.id()))).isEmpty();

            assertThat(in(thread, "vhf-gsk", () -> register.aendern(code, vhf.version() + 5, null, "x", null)))
                    .isEmpty();
            assertThat(in(thread, "vhf-gsk", () -> register.aendern(code, vhf.version(), null, "Bemerkung", null))
                    .orElseThrow().bemerkung()).contains("Bemerkung");
        } finally {
            try (Connection verbindung = datenbank.getConnection()) {
                try (PreparedStatement befehl = verbindung.prepareStatement(
                        "delete from m_urinet.gmail_label_fortschritt where quelle_id = "
                                + "(select id from m_urinet.quelle where code = 'gmail')")) {
                    befehl.executeUpdate();
                }
                for (String sql : List.of("update m_vhf_gsk.quelle set letzter_lauf = null where code = ?",
                        "delete from m_vhf_gsk.quelle_lauf where quelle_id in (select id from m_vhf_gsk.quelle "
                                + "where code = ?)", "delete from m_vhf_gsk.quelle where code = ?")) {
                    try (PreparedStatement befehl = verbindung.prepareStatement(sql)) {
                        befehl.setString(1, code);
                        befehl.executeUpdate();
                    }
                }
            }
        }
    }

    private <T> T in(ExecutorService thread, String mandant, Callable<T> arbeit) throws Exception {
        return thread.submit(() -> kontext.mit(new MandantCode(mandant),
                () -> QuarkusTransaction.requiringNew().call(arbeit))).get(30, TimeUnit.SECONDS);
    }

    private void fixtureFachlicheDublette(String mandant, String code, UUID laufId, UUID dokumentId,
                                          UUID kandidatEins, UUID kandidatZwei, UUID dubletteEins, UUID dubletteZwei,
                                          String art) throws Exception {
        fixtureFachlicheDublette(mandant, code, laufId, dokumentId, kandidatEins, kandidatZwei,
                dubletteEins, dubletteZwei, art, "OFFEN", true);
    }

    private void fixtureFachlicheDublette(String mandant, String code, UUID laufId, UUID dokumentId,
                                          UUID kandidatEins, UUID kandidatZwei, UUID dubletteEins, UUID dubletteZwei,
                                          String art, String status) throws Exception {
        fixtureFachlicheDublette(mandant, code, laufId, dokumentId, kandidatEins, kandidatZwei, dubletteEins,
                dubletteZwei, art, status, true);
    }

    private void fixtureFachlicheDublette(String mandant, String code, UUID laufId, UUID dokumentId,
                                          UUID kandidatEins, UUID kandidatZwei, UUID dubletteEins, UUID dubletteZwei,
                                          String art, String status, boolean archiviert) throws Exception {
        String schema = new MandantCode(mandant).schema();
        try (Connection connection = datenbank.getConnection()) {
            try (PreparedStatement quelle = connection.prepareStatement(
                    "insert into " + schema + ".quelle (id, code, name, typ, geaendert) "
                            + "values (?, ?, 'Synthetische Probe', 'GENERATOR', now())");
                 PreparedStatement lauf = connection.prepareStatement(
                         "insert into " + schema + ".quelle_lauf (id, quelle_id, art, status, gefunden, neu, "
                                 + "gestartet, beendet) values (?, ?, ?, 'FERTIG', ?, ?, now(), now())");
                 PreparedStatement dokument = connection.prepareStatement(
                         "insert into " + schema + ".dokument (id, quelle, vertraulichkeit, erstellt_von, status, "
                                 + "bestaetigt, bestaetigt_von, quelle_lauf_id) values (?, 'UPLOAD', 'NORMAL', "
                                 + "'test', case when ? then 'ARCHIVIERT' else 'EINGANGSKORB' end, "
                                 + "case when ? then now() else null end, case when ? then 'test' else null end, ?)");
                 PreparedStatement dublette = connection.prepareStatement(
                         "insert into " + schema + ".dublette (id, dokument_id, kandidat_id, stufe, regel, status) "
                                 + "values (?, ?, ?, 'SICHER', 'TEST', ?)")) {
                quelle.setObject(1, UUID.nameUUIDFromBytes((schema + code).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
                quelle.setString(2, code);
                quelle.executeUpdate();

                lauf.setObject(1, laufId);
                lauf.setObject(2, UUID.nameUUIDFromBytes((schema + code).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
                lauf.setString(3, art);
                lauf.setInt(4, "TROCKEN".equals(art) ? 0 : 1);
                lauf.setInt(5, "TROCKEN".equals(art) ? 0 : 1);
                lauf.executeUpdate();

                dokument.setObject(1, dokumentId);
                dokument.setBoolean(2, archiviert);
                dokument.setBoolean(3, archiviert);
                dokument.setBoolean(4, archiviert);
                dokument.setObject(5, laufId);
                dokument.executeUpdate();
                for (UUID kandidat : new HashSet<>(List.of(kandidatEins,
                        kandidatZwei == null ? kandidatEins : kandidatZwei))) {
                    dokument.setObject(1, kandidat);
                    dokument.setBoolean(2, false);
                    dokument.setBoolean(3, false);
                    dokument.setBoolean(4, false);
                    dokument.setNull(5, java.sql.Types.OTHER);
                    dokument.executeUpdate();
                }

                dublette.setObject(1, dubletteEins);
                dublette.setObject(2, dokumentId);
                dublette.setObject(3, kandidatEins);
                dublette.setString(4, status);
                dublette.executeUpdate();
                if (dubletteZwei != null) {
                    dublette.setObject(1, dubletteZwei);
                    dublette.setObject(2, dokumentId);
                    dublette.setObject(3, kandidatZwei);
                    dublette.setString(4, status);
                    dublette.executeUpdate();
                }
            }
        }
    }

    private void fixtureFachlicheDubletteOhneLauf(String mandant, UUID dokumentId, UUID kandidatId, UUID dubletteId)
            throws Exception {
        String schema = new MandantCode(mandant).schema();
        try (Connection connection = datenbank.getConnection();
             PreparedStatement dokument = connection.prepareStatement(
                     "insert into " + schema + ".dokument (id, quelle, erstellt_von, status) "
                             + "values (?, 'UPLOAD', 'test', 'EINGANGSKORB')");
             PreparedStatement dublette = connection.prepareStatement(
                     "insert into " + schema + ".dublette (id, dokument_id, kandidat_id, stufe, regel, status) "
                             + "values (?, ?, ?, 'SICHER', 'TEST', 'OFFEN')")) {
            for (UUID id : List.of(dokumentId, kandidatId)) {
                dokument.setObject(1, id);
                dokument.executeUpdate();
            }
            dublette.setObject(1, dubletteId);
            dublette.setObject(2, dokumentId);
            dublette.setObject(3, kandidatId);
            dublette.executeUpdate();
        }
    }

    private void entscheideFixtureDubletteAktuell(String mandant, UUID dubletteId, UUID dokumentId) throws Exception {
        register.dubletteFachlichEntschieden(dokumentId, dubletteId);
        try (Connection connection = datenbank.getConnection();
             PreparedStatement update = connection.prepareStatement(
                     "update " + new MandantCode(mandant).schema()
                             + ".dublette set status = 'ENTSCHIEDEN', aktion = 'FASSUNG' where id = ?")) {
            update.setObject(1, dubletteId);
            update.executeUpdate();
        }
        register.dubletteFachlichEntschieden(dokumentId, dubletteId);
    }

    private void entscheideFixtureDubletteParallel(UUID dubletteId, UUID dokumentId, CountDownLatch ersterGezaehlt,
                                                   boolean erster) throws Exception {
        kontext.mit(new MandantCode("urinet"), () -> QuarkusTransaction.requiringNew().run(() -> {
            try {
                if (erster) {
                    register.dubletteFachlichEntschieden(dokumentId, dubletteId);
                    ersterGezaehlt.countDown();
                    // Der zweite Entscheid trifft auf die noch offene Transaktion des ersten.
                    TimeUnit.SECONDS.sleep(1);
                } else {
                    if (!ersterGezaehlt.await(10, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Erster Dublettenentscheid nicht gezählt");
                    }
                    register.dubletteFachlichEntschieden(dokumentId, dubletteId);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Gleichzeitiger Dublettenentscheid unterbrochen", e);
            }
            try (Connection connection = datenbank.getConnection();
                 PreparedStatement update = connection.prepareStatement(
                         "update m_urinet.dublette set status = 'ENTSCHIEDEN', aktion = 'FASSUNG' where id = ?")) {
                update.setObject(1, dubletteId);
                update.executeUpdate();
            } catch (java.sql.SQLException e) {
                throw new IllegalStateException("Dublettenentscheid nicht gespeichert", e);
            }
        }));
    }

    private void parallelEntscheiden(UUID dubletteId, UUID dokumentId, CountDownLatch ersterGezaehlt, boolean erster) {
        try {
            entscheideFixtureDubletteParallel(dubletteId, dokumentId, ersterGezaehlt, erster);
        } catch (Exception e) {
            throw new java.util.concurrent.CompletionException(e);
        }
    }

    private Zaehler zaehler(String mandant, UUID laufId) throws Exception {
        String sql = "select gefunden, neu, dublette_pruefsumme, dublette_fachlich, uebersprungen, fehler "
                + "from " + new MandantCode(mandant).schema() + ".quelle_lauf where id = ?";
        try (Connection connection = datenbank.getConnection(); PreparedStatement select = connection.prepareStatement(sql)) {
            select.setObject(1, laufId);
            try (ResultSet row = select.executeQuery()) {
                assertThat(row.next()).isTrue();
                return new Zaehler(row.getInt(1), row.getInt(2), row.getInt(3), row.getInt(4), row.getInt(5),
                        row.getInt(6));
            }
        }
    }

    private UUID quelleId(String mandant, String code) throws Exception {
        try (Connection connection = datenbank.getConnection();
             PreparedStatement select = connection.prepareStatement(
                     "select id from " + new MandantCode(mandant).schema() + ".quelle where code = ?")) {
            select.setString(1, code);
            try (ResultSet row = select.executeQuery()) {
                assertThat(row.next()).isTrue();
                return row.getObject(1, UUID.class);
            }
        }
    }

    private static Sichtregel sichtregel() {
        return new Sichtregel("synthetische-treuhand", Sichtregel.Unbestaetigt.KEINE,
                true, true, Sichtregel.Personal.ALLE, false, null, true);
    }

    private void bereinigeFachlicheDublette(String code, UUID laufId, UUID dokumentId, UUID kandidatEins,
                                            UUID kandidatZwei, UUID dubletteEins, UUID dubletteZwei) throws Exception {
        bereinigeFachlicheDublette(code, laufId, dokumentId, kandidatEins, kandidatZwei, dubletteEins, dubletteZwei,
                "m_urinet");
    }

    private void bereinigeFachlicheDublette(String code, UUID laufId, UUID dokumentId, UUID kandidatEins,
                                            UUID kandidatZwei, UUID dubletteEins, UUID dubletteZwei, String schema)
            throws Exception {
        try (Connection connection = datenbank.getConnection()) {
            for (UUID id : List.of(dubletteEins, dubletteZwei == null ? dubletteEins : dubletteZwei)) {
                try (PreparedStatement delete = connection.prepareStatement(
                        "delete from " + schema + ".dublette where id = ?")) {
                    delete.setObject(1, id);
                    delete.executeUpdate();
                }
            }
            for (UUID id : List.of(dokumentId, kandidatEins, kandidatZwei == null ? kandidatEins : kandidatZwei)) {
                try (PreparedStatement delete = connection.prepareStatement(
                        "delete from " + schema + ".dokument where id = ?")) {
                    delete.setObject(1, id);
                    delete.executeUpdate();
                }
            }
            try (PreparedStatement delete = connection.prepareStatement(
                    "delete from " + schema + ".quelle_lauf where id = ?")) {
                delete.setObject(1, laufId);
                delete.executeUpdate();
            }
            try (PreparedStatement delete = connection.prepareStatement(
                    "delete from " + schema + ".quelle where code = ?")) {
                delete.setString(1, code);
                delete.executeUpdate();
            }
        }
    }

    private boolean imRegister(String code) throws Exception {
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement("select 1 from public.mandant where code = ?")) {
            abfrage.setString(1, code);
            try (ResultSet zeile = abfrage.executeQuery()) {
                return zeile.next();
            }
        }
    }
}
