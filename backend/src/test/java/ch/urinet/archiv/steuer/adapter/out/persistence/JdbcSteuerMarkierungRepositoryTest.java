package ch.urinet.archiv.steuer.adapter.out.persistence;

import ch.urinet.archiv.dokument.Testdokumente;
import ch.urinet.archiv.dokumentart.domain.Vertraulichkeit;
import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.konfiguration.adapter.out.configuration.SteuerkategorienAbfrageKonfiguration;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.application.ZugriffProtokoll;
import ch.urinet.archiv.protokoll.adapter.out.persistence.JdbcZugriffProtokoll;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.protokoll.domain.ProtokollDetails;
import ch.urinet.archiv.protokoll.domain.ZugriffEintrag;
import ch.urinet.archiv.steuer.application.SteuerMarkierungen;
import ch.urinet.archiv.steuer.application.SteuerExport;
import ch.urinet.archiv.steuer.application.SteuerUebersicht;
import ch.urinet.archiv.steuer.application.SteuerkategorienAbfrage;
import ch.urinet.archiv.steuer.domain.SteuerBetragQuelle;
import ch.urinet.archiv.steuer.domain.SteuerBereich;
import ch.urinet.archiv.steuer.domain.SteuerKategorie;
import ch.urinet.archiv.steuer.domain.SteuerMarkierung;
import ch.urinet.archiv.steuer.domain.SteuerMarkierungStatus;
import io.agroal.api.AgroalDataSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.arc.ClientProxy;
import io.quarkus.test.junit.QuarkusMock;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static io.restassured.RestAssured.given;

@QuarkusTest
class JdbcSteuerMarkierungRepositoryTest {

    private static final MandantCode URINET = new MandantCode("urinet");
    private static final MandantCode ZWEITER = new MandantCode("vhf-gsk");
    private static final Instant ZEIT = Instant.parse("2026-12-04T09:00:00Z");
    private UUID dokumentId;
    private UUID markierungId;
    private final List<UUID> weitereDokumente = new ArrayList<>();

    @Inject
    JdbcSteuerMarkierungRepository repository;

    @Inject
    JdbcSteuerUebersicht uebersicht;

    @Inject
    JdbcSteuerDokumente dokumente;

    @Inject
    ZugriffProtokoll protokoll;

    @Inject
    JdbcZugriffProtokoll jdbcProtokoll;

    @Inject
    SteuerkategorienAbfrageKonfiguration kategorien;

    @Inject
    MandantKontext kontext;

    @Inject
    MandantProvisionierung provisionierung;

    @Inject
    Instance<AgroalDataSource> datenbank;

    @Inject
    EntityManager entityManager;

    private ExecutorService worker;

    @BeforeEach
    void mandantenBereitstellen() throws SQLException {
        dokumentId = UUID.randomUUID();
        markierungId = UUID.randomUUID();
        weitereDokumente.clear();
        worker = Executors.newSingleThreadExecutor();
        for (MandantCode code : List.of(URINET, ZWEITER)) {
            if (!vorhanden(code)) {
                provisionierung.anlegen(code.wert(), null, null);
            }
        }
        for (MandantCode code : List.of(URINET, ZWEITER)) {
            im(code, () -> {
                entityManager.createNativeQuery("""
                                insert into dokument (id, quelle, erstellt_von, status, datum, geschaeftsjahr, archiviert)
                                values (:id, 'GENERATOR', 'test', 'ARCHIVIERT', :datum, 2026, clock_timestamp())
                                """)
                        .setParameter("id", dokumentId)
                        .setParameter("datum", LocalDate.of(2026, 12, 4))
                        .executeUpdate();
                return null;
            });
        }
        im(URINET, () -> {
            repository.anlegen(markierung("Privat A"));
            return null;
        });
        im(ZWEITER, () -> {
            repository.anlegen(markierung("Privat B"));
            return null;
        });
    }

    @AfterEach
    void testdatenBereinigen() throws SQLException {
        try {
            Testdokumente.loeschen(datenbank.get(), URINET.wert(), List.of(dokumentId));
            Testdokumente.loeschen(datenbank.get(), ZWEITER.wert(), List.of(dokumentId));
            Testdokumente.loeschen(datenbank.get(), URINET.wert(), weitereDokumente);
        } finally {
            if (worker != null) worker.shutdown();
        }
    }

    @Test
    void aktuelleVersionUndAppendOnlyHistorieSindMandantengetrennt() {
        SteuerMarkierung bestaetigt = markierung("Privat A")
                .statusSetzen(SteuerMarkierungStatus.BESTAETIGT, "inhaber", ZEIT.plusSeconds(1));
        assertThat(im(URINET, () -> repository.versionAnhaengen(bestaetigt, 1))).isTrue();

        assertThat(im(URINET, () -> repository.aktuelle(markierungId, false))).contains(bestaetigt);
        assertThat(im(URINET, () -> repository.historie(markierungId)))
                .extracting(SteuerMarkierung::status)
                .containsExactly(SteuerMarkierungStatus.VORGESCHLAGEN, SteuerMarkierungStatus.BESTAETIGT);
        assertThat(im(URINET, () -> repository.fuerDokument(dokumentId)))
                .singleElement().extracting(SteuerMarkierung::kategorie).extracting(SteuerKategorie::name)
                .isEqualTo("Privat A");
        assertThat(im(ZWEITER, () -> repository.fuerDokument(dokumentId)))
                .singleElement().extracting(SteuerMarkierung::kategorie).extracting(SteuerKategorie::name)
                .isEqualTo("Privat B");
    }

    @Test
    void dokumentbestaetigungWirdImRichtigenMandantenUndInDerLaufendenTransaktionGelesen() {
        im(URINET, () -> {
            assertThat(dokumente.laden(dokumentId, true)).get()
                    .extracting(ch.urinet.archiv.steuer.application.SteuerDokumente.Stand::bestaetigt)
                    .isEqualTo(false);
            entityManager.createNativeQuery("update dokument set bestaetigt = now() where id = :id")
                    .setParameter("id", dokumentId).executeUpdate();
            assertThat(dokumente.laden(dokumentId, true)).get()
                    .extracting(ch.urinet.archiv.steuer.application.SteuerDokumente.Stand::bestaetigt)
                    .isEqualTo(true);
            return null;
        });
        assertThat(im(ZWEITER, () -> dokumente.laden(dokumentId, true))).get()
                .extracting(ch.urinet.archiv.steuer.application.SteuerDokumente.Stand::bestaetigt)
                .isEqualTo(false);
    }

    @Test
    void bereinigungEntferntMarkierungenUndHistorieInBeidenMandanten() throws SQLException {
        for (MandantCode code : List.of(URINET, ZWEITER)) {
            assertThat(im(code, () -> repository.aktuelle(markierungId, false))).isPresent();
            assertThat(im(code, () -> repository.historie(markierungId))).hasSize(1);
            assertThat(im(code, this::anzahlHistorieneintraege)).isEqualTo(1);

            Testdokumente.loeschen(datenbank.get(), code.wert(), List.of(dokumentId));

            assertThat(im(code, () -> repository.aktuelle(markierungId, false))).isEmpty();
            assertThat(im(code, () -> repository.historie(markierungId))).isEmpty();
            assertThat(im(code, this::anzahlHistorieneintraege)).isZero();
        }
    }

    private long anzahlHistorieneintraege() {
        return ((Number) entityManager.createNativeQuery(
                "select count(*) from steuer_markierung_version where markierung_id = :id")
                .setParameter("id", markierungId).getSingleResult()).longValue();
    }

    @Test
    void uebersichtSummiertNurAktuelleBestaetigteTeilbetraegeArchivierterDokumenteImMandanten() {
        im(URINET, () -> {
            SteuerMarkierung erste = SteuerMarkierung.neu(UUID.randomUUID(), dokumentId, 8531,
                    new SteuerKategorie("PRIVAT_A", "Privat A", SteuerBereich.PRIVAT, "v1"),
                    new BigDecimal("12.34"), "CHF", SteuerBetragQuelle.DOKUMENT, false, null, "inhaber", ZEIT);
            repository.anlegen(erste);
            repository.versionAnhaengen(erste.statusSetzen(SteuerMarkierungStatus.BESTAETIGT, "inhaber",
                    ZEIT.plusSeconds(1)), 1);
            SteuerMarkierung zweite = SteuerMarkierung.neu(UUID.randomUUID(), dokumentId, 8531,
                    erste.kategorie(), new BigDecimal("3.66"), "CHF", SteuerBetragQuelle.MANUELL, true,
                    "Teilbetrag", "inhaber", ZEIT);
            repository.anlegen(zweite);
            repository.versionAnhaengen(zweite.statusSetzen(SteuerMarkierungStatus.BESTAETIGT, "inhaber",
                    ZEIT.plusSeconds(1)), 1);
            SteuerMarkierung vorschlag = SteuerMarkierung.neu(UUID.randomUUID(), dokumentId, 8531,
                    erste.kategorie(), new BigDecimal("100.00"), "CHF", SteuerBetragQuelle.DOKUMENT, false,
                    null, "inhaber", ZEIT);
            repository.anlegen(vorschlag);
            SteuerMarkierung abgelehnt = SteuerMarkierung.neu(UUID.randomUUID(), dokumentId, 8531,
                    erste.kategorie(), new BigDecimal("200.00"), "CHF", SteuerBetragQuelle.DOKUMENT, false,
                    null, "inhaber", ZEIT);
            repository.anlegen(abgelehnt);
            repository.versionAnhaengen(abgelehnt.statusSetzen(SteuerMarkierungStatus.ABGELEHNT, "inhaber",
                    ZEIT.plusSeconds(1)), 1);
            SteuerMarkierung fremdwaehrung = SteuerMarkierung.neu(UUID.randomUUID(), dokumentId, 8531,
                    erste.kategorie(), new BigDecimal("2.50"), "USD", SteuerBetragQuelle.DOKUMENT, false,
                    null, "inhaber", ZEIT);
            repository.anlegen(fremdwaehrung);
            repository.versionAnhaengen(fremdwaehrung.statusSetzen(SteuerMarkierungStatus.BESTAETIGT, "inhaber",
                    ZEIT.plusSeconds(1)), 1);
            SteuerMarkierung andereKategorie = SteuerMarkierung.neu(UUID.randomUUID(), dokumentId, 8531,
                    new SteuerKategorie("PRIVAT_B", "Privat B", SteuerBereich.PRIVAT, "v1"),
                    new BigDecimal("7.00"), "CHF", SteuerBetragQuelle.DOKUMENT, false, null, "inhaber", ZEIT);
            repository.anlegen(andereKategorie);
            repository.versionAnhaengen(andereKategorie.statusSetzen(SteuerMarkierungStatus.BESTAETIGT, "inhaber",
                    ZEIT.plusSeconds(1)), 1);
            return null;
        });

        var zeilen = im(URINET, () -> uebersicht.laden(8531, null, 0, 100));
        assertThat(zeilen).hasSize(4);
        assertThat(zeilen).filteredOn(z -> z.waehrung().equals("CHF") && z.kategorieCode().equals("PRIVAT_A"))
                .hasSize(2).allSatisfy(z -> {
            assertThat(z.kategorieSumme()).isEqualByComparingTo("16.00");
            assertThat(z.jahresSumme()).isEqualByComparingTo("23.00");
        });
        assertThat(zeilen).filteredOn(z -> z.kategorieCode().equals("PRIVAT_B")).singleElement().satisfies(z -> {
            assertThat(z.kategorieSumme()).isEqualByComparingTo("7.00");
            assertThat(z.jahresSumme()).isEqualByComparingTo("23.00");
        });
        assertThat(zeilen).filteredOn(z -> z.waehrung().equals("USD")).singleElement().satisfies(z -> {
            assertThat(z.kategorieSumme()).isEqualByComparingTo("2.50");
            assertThat(z.jahresSumme()).isEqualByComparingTo("2.50");
        });
        var summen = im(URINET, () -> uebersicht.seite(8531, 0, 100).summen());
        assertThat(summen).hasSize(3);
        assertThat(summen).filteredOn(s -> s.waehrung().equals("CHF") && s.kategorieCode().equals("PRIVAT_A"))
                .singleElement().satisfies(s -> {
                    assertThat(s.kategorieSumme()).isEqualByComparingTo("16.00");
                    assertThat(s.jahresSumme()).isEqualByComparingTo("23.00");
                });
        assertThat(summen).filteredOn(s -> s.waehrung().equals("USD")).singleElement().satisfies(s -> {
            assertThat(s.kategorieSumme()).isEqualByComparingTo("2.50");
            assertThat(s.jahresSumme()).isEqualByComparingTo("2.50");
        });
        assertThat(im(ZWEITER, () -> uebersicht.laden(8531, null, 0, 100))).isEmpty();
        assertThat(im(URINET, () -> uebersicht.laden(2025, null, 0, 100))).isEmpty();
        im(URINET, () -> {
            entityManager.createNativeQuery("update dokument set status = 'ARCHIVIERUNG' where id = :id")
                    .setParameter("id", dokumentId).executeUpdate();
            return null;
        });
        assertThat(im(URINET, () -> uebersicht.laden(8531, null, 0, 100))).isEmpty();
    }

    @Test
    @Tag("req-3.10")
    void steuerjahrAbfrageNutztSteuerjahrStattBelegkalenderjahr() {
        UUID beleg = UUID.randomUUID();
        weitereDokumente.add(beleg);
        SteuerMarkierung markierung = SteuerMarkierung.neu(UUID.randomUUID(), beleg, 2026,
                new SteuerKategorie("FIRMA_A", "Firma A", SteuerBereich.FIRMA, "v1"),
                new BigDecimal("12.34"), "CHF", SteuerBetragQuelle.MANUELL, false,
                "Synthetische Zuordnung", "inhaber", ZEIT);

        im(URINET, () -> {
            entityManager.createNativeQuery("""
                            insert into dokument (id, quelle, erstellt_von, status, datum, geschaeftsjahr, archiviert,
                                bestaetigt, vertraulichkeit)
                            values (:id, 'GENERATOR', 'test', 'ARCHIVIERT', :datum, 2026, :zeit, :zeit, 'NORMAL')
                            """)
                    .setParameter("id", beleg)
                    .setParameter("datum", LocalDate.of(2025, 12, 31))
                    .setParameter("zeit", ZEIT)
                    .executeUpdate();
            repository.anlegen(markierung);
            repository.versionAnhaengen(markierung.statusSetzen(
                    SteuerMarkierungStatus.BESTAETIGT, "inhaber", ZEIT.plusSeconds(1)), 1);
            return null;
        });

        assertThat(im(URINET, () -> uebersicht.laden(2025, null, 0, 100))).isEmpty();
        assertThat(im(URINET, () -> uebersicht.laden(2026, null, 0, 100)))
                .singleElement()
                .satisfies(zeile -> {
                    assertThat(zeile.datum()).isEqualTo(LocalDate.of(2025, 12, 31));
                    assertThat(zeile.betrag()).isEqualByComparingTo("12.34");
                });
    }

    @Test
    void uebersichtBegrenztZeilenUndSetztStatementTimeout() {
        int steuerjahr = im(URINET, () -> ((Number) entityManager.createNativeQuery("""
                select g from generate_series(2477, 9999) g
                where not exists (select 1 from steuer_markierung_version v where v.steuerjahr = g)
                  and not exists (select 1 from m_vhf_gsk.steuer_markierung_version v where v.steuerjahr = g)
                order by g limit 1
                """).getSingleResult()).intValue());
        String partner = "K908-LIMIT-" + UUID.randomUUID();

        im(URINET, () -> {
            assertThat(uebersicht.laden(steuerjahr, null, 0, 100)).isEmpty();
            assertThat(entityManager.createNativeQuery("select current_setting('statement_timeout')")
                    .getSingleResult()).isEqualTo("30s");
            @SuppressWarnings("unchecked")
            List<String> dokumente = entityManager.createNativeQuery("""
                    insert into dokument (id, quelle, erstellt_von, status, datum, geschaeftsjahr, partner_name,
                        bestaetigt, vertraulichkeit)
                    select gen_random_uuid(), 'GENERATOR', 'test', 'ARCHIVIERT', :datum, :jahr, :partner,
                        :zeit, 'NORMAL'
                    from generate_series(1, :anzahl)
                    returning id::text
                    """).setParameter("datum", LocalDate.of(steuerjahr, 1, 1))
                    .setParameter("jahr", steuerjahr).setParameter("partner", partner)
                    .setParameter("zeit", ZEIT).setParameter("anzahl", SteuerUebersicht.EXPORTGRENZE + 1)
                    .getResultList();
            weitereDokumente.addAll(dokumente.stream().map(UUID::fromString).toList());
            entityManager.createNativeQuery("""
                    insert into steuer_markierung (id, dokument_id, erstellt_von, erstellt_am)
                    select gen_random_uuid(), d.id, 'test', :zeit from dokument d where d.partner_name = :partner
                    """).setParameter("zeit", ZEIT).setParameter("partner", partner).executeUpdate();
            entityManager.createNativeQuery("""
                    insert into steuer_markierung_version (markierung_id, version, steuerjahr, kategorie_code,
                        kategorie_name, kategorie_bereich, status, status_vorher, betrag_uebernommen, waehrung,
                        betrag_quelle, teilbetrag, begruendung, konfigurationsversion, geaendert_von, zeit_utc)
                    select m.id, 1, :jahr,
                        case when row_number() over (order by d.id) = 1 then 'Z_KLEIN' else 'K908_LIMIT' end,
                        case when row_number() over (order by d.id) = 1 then 'Klein' else 'Synthetische Grenze' end,
                        'FIRMA', 'BESTAETIGT', null, 1.00, 'CHF', 'MANUELL', false, 'Synthetisch', 'v1', 'test', :zeit
                    from steuer_markierung m join dokument d on d.id = m.dokument_id
                    where d.partner_name = :partner
                    """).setParameter("jahr", steuerjahr).setParameter("zeit", ZEIT)
                    .setParameter("partner", partner).executeUpdate();
            return null;
        });

        SteuerkategorienAbfrageKonfiguration kategorien = new SteuerkategorienAbfrageKonfiguration(null) {
            @Override
            public boolean steuerfunktionAktiv() {
                return true;
            }

            @Override
            public Optional<SteuerKategorie> aktiveKategorie(String code) {
                return Optional.of(new SteuerKategorie(code, "Synthetisch", SteuerBereich.FIRMA, "v1"));
            }

            @Override
            public Optional<Vertraulichkeit> mindestVertraulichkeit(String code) {
                return Optional.of(Vertraulichkeit.NORMAL);
            }
        };
        SteuerUebersicht service = new SteuerUebersicht((aktion, jahr) -> { }, kategorien, uebersicht,
                new SteuerMarkierungen(dokumente, repository, kategorien));
        var erste = im(URINET, () -> service.seite(steuerjahr, 0));
        assertThat(erste.zeilen()).hasSize(100);
        assertThat(erste.weitere()).isTrue();
        assertThat(erste.summen()).hasSize(2).allSatisfy(s -> {
            assertThat(s.jahresSumme()).isEqualByComparingTo("5001.00");
            assertThat(s.kategorieSumme()).isEqualByComparingTo(
                    s.kategorieCode().equals("Z_KLEIN") ? "1.00" : "5000.00");
        });
        var letzte = im(URINET, () -> service.seite(steuerjahr, 50));
        assertThat(letzte.zeilen()).hasSize(1);
        assertThat(letzte.weitere()).isFalse();
        SteuerkategorienAbfrageKonfiguration originalKategorien = ClientProxy.unwrap(this.kategorien);
        QuarkusMock.installMockForType(kategorien, SteuerkategorienAbfrageKonfiguration.class);
        try {
            String token = Testanmeldung.token("inhaber-urinet");
            String pfad = "/api/v1/steuer/uebersicht/" + steuerjahr;
            given().auth().oauth2(token).queryParam("seite", 0).get(pfad).then().statusCode(200)
                    .body("zeilen.size()", org.hamcrest.Matchers.equalTo(100))
                    .body("summen.size()", org.hamcrest.Matchers.equalTo(2))
                    .body("summen.jahresSumme", org.hamcrest.Matchers.everyItem(
                            org.hamcrest.Matchers.equalTo("5001.00")))
                    .body("weitere", org.hamcrest.Matchers.equalTo(true));
            given().auth().oauth2(token).queryParam("seite", 50).get(pfad).then().statusCode(200)
                    .body("zeilen.size()", org.hamcrest.Matchers.equalTo(1))
                    .body("zeilen[0].kategorieCode", org.hamcrest.Matchers.equalTo("Z_KLEIN"))
                    .body("weitere", org.hamcrest.Matchers.equalTo(false));
            given().auth().oauth2(token).queryParam("seite", -1).get(pfad).then().statusCode(400);
        } finally {
            QuarkusMock.installMockForType(originalKategorien, SteuerkategorienAbfrageKonfiguration.class);
        }
        SteuerExport export = new SteuerExport(service);
        assertThat(im(URINET, () -> export.laden(steuerjahr, "Z_KLEIN")))
                .singleElement().satisfies(z -> {
                    assertThat(z.kategorieSumme()).isEqualByComparingTo("1.00");
                    assertThat(z.jahresSumme()).isEqualByComparingTo("5001.00");
                });
        assertThat(im(URINET, () -> export.laden(steuerjahr, "K908_LIMIT"))).hasSize(5000);
        assertThat(im(URINET, () -> export.laden(steuerjahr, "KEINE_TREFFER"))).isEmpty();
        assertThatThrownBy(() -> im(URINET, () -> export.laden(steuerjahr, null)))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> {
                            assertThat(fehler.code()).isEqualTo(Fehlercode.STEUER_UEBERSICHT_ZU_GROSS);
                            assertThat(fehler.code().detail()).contains("Kategorie", "5'000");
                        });
        var ausgewaehlt = letzte.zeilen().getFirst();
        assertThatThrownBy(() -> im(URINET, () -> {
            service.gemeinsamAendern(steuerjahr, List.of(new SteuerUebersicht.Auswahl(
                    ausgewaehlt.dokumentId(), ausgewaehlt.markierungId(), ausgewaehlt.version() + 1)),
                    steuerjahr - 1, null, "Synthetische Korrektur", "test");
            return null;
        })).isInstanceOfSatisfying(FachFehler.class,
                fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.VERSION_KONFLIKT));
        im(URINET, () -> {
            service.gemeinsamAendern(steuerjahr, List.of(new SteuerUebersicht.Auswahl(
                    ausgewaehlt.dokumentId(), ausgewaehlt.markierungId(), ausgewaehlt.version())),
                    steuerjahr - 1, null, "Synthetische Korrektur", "test");
            return null;
        });
        assertThat(im(URINET, () -> repository.aktuelle(ausgewaehlt.markierungId(), false)))
                .get().extracting(SteuerMarkierung::status).isEqualTo(SteuerMarkierungStatus.VORGESCHLAGEN);
        im(URINET, () -> {
            UUID id = UUID.randomUUID();
            entityManager.createNativeQuery("""
                    insert into steuer_markierung (id, dokument_id, erstellt_von, erstellt_am)
                    values (:id, :dokument, 'test', :zeit)
                    """).setParameter("id", id).setParameter("dokument", ausgewaehlt.dokumentId())
                    .setParameter("zeit", ZEIT).executeUpdate();
            entityManager.createNativeQuery("""
                    insert into steuer_markierung_version (markierung_id, version, steuerjahr, kategorie_code,
                        kategorie_name, kategorie_bereich, status, status_vorher, betrag_uebernommen, waehrung,
                        betrag_quelle, teilbetrag, begruendung, konfigurationsversion, geaendert_von, zeit_utc)
                    values (:id, 1, :jahr, 'K908_LIMIT', 'Synthetische Grenze', 'FIRMA', 'BESTAETIGT', null,
                        1.00, 'CHF', 'MANUELL', false, 'Synthetisch', 'v1', 'test', :zeit)
                    """).setParameter("id", id).setParameter("jahr", steuerjahr).setParameter("zeit", ZEIT)
                    .executeUpdate();
            return null;
        });
        assertThatThrownBy(() -> im(URINET, () -> export.laden(steuerjahr, "K908_LIMIT")))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.STEUER_UEBERSICHT_ZU_GROSS));
    }

    @Test
    void mehrfachaenderungBeiEntfernterKategorieIstAtomar() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        UUID erstesDokument = a.compareTo(b) < 0 ? a : b;
        UUID zweitesDokument = a.compareTo(b) < 0 ? b : a;
        weitereDokumente.addAll(List.of(erstesDokument, zweitesDokument));
        UUID ersteId = UUID.randomUUID();
        UUID zweiteId = UUID.randomUUID();
        SteuerKategorie privat = new SteuerKategorie("MULTI_PRIVAT", "Privat", SteuerBereich.PRIVAT, "v1");
        SteuerKategorie firma = new SteuerKategorie("MULTI_FIRMA", "Firma", SteuerBereich.FIRMA, "v1");
        SteuerKategorie entfernt = new SteuerKategorie("MULTI_ENTFERNT", "Entfernt", SteuerBereich.PRIVAT, "v1");
        SteuerkategorienAbfrage kategorien = new SteuerkategorienAbfrage() {
            @Override
            public boolean steuerfunktionAktiv() {
                return true;
            }

            @Override
            public List<SteuerKategorie> aktiveKategorien() {
                return List.of(privat, firma);
            }

            @Override
            public Optional<SteuerKategorie> aktiveKategorie(String code) {
                if (code.equals(firma.code())) return Optional.of(firma);
                return code.equals(privat.code()) ? Optional.of(privat) : Optional.empty();
            }

            @Override
            public Optional<Vertraulichkeit> mindestVertraulichkeit(String code) {
                return Optional.empty();
            }
        };
        SteuerMarkierungen service = new SteuerMarkierungen(dokumente, repository, kategorien);
        SteuerUebersicht gemeinsam = new SteuerUebersicht((aktion, jahr) -> { }, kategorien, uebersicht, service);
        im(URINET, () -> {
            for (UUID id : List.of(erstesDokument, zweitesDokument)) {
                entityManager.createNativeQuery("""
                        insert into dokument (id, quelle, erstellt_von, status, datum, geschaeftsjahr)
                        values (:id, 'GENERATOR', 'test', 'ARCHIVIERT', :datum, 2026)
                        """).setParameter("id", id).setParameter("datum", LocalDate.of(2026, 12, 31))
                        .executeUpdate();
            }
            for (var eintrag : List.of(new SteuerUebersicht.Auswahl(erstesDokument, ersteId, 2),
                    new SteuerUebersicht.Auswahl(zweitesDokument, zweiteId, 2))) {
                SteuerMarkierung markierung = SteuerMarkierung.neu(eintrag.markierungId(), eintrag.dokumentId(),
                        2026, eintrag.dokumentId().equals(erstesDokument) ? privat : entfernt,
                        new BigDecimal("1.00"), "CHF", SteuerBetragQuelle.MANUELL, false,
                        "Synthetische Erfassung", "inhaber", ZEIT);
                repository.anlegen(markierung);
                repository.versionAnhaengen(markierung.statusSetzen(
                        SteuerMarkierungStatus.BESTAETIGT, "inhaber", ZEIT.plusSeconds(1)), 1);
            }
            return null;
        });
        var auswahl = List.of(new SteuerUebersicht.Auswahl(erstesDokument, ersteId, 2),
                new SteuerUebersicht.Auswahl(zweitesDokument, zweiteId, 2));
        assertThatThrownBy(() -> im(URINET, () -> {
            gemeinsam.gemeinsamAendern(2026, auswahl, 2025, null, "Korrektur", "inhaber");
            return null;
        })).isInstanceOfSatisfying(FachFehler.class,
                fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.KONFIGURATION_UNGUELTIG));
        assertThat(im(URINET, () -> repository.historie(ersteId))).hasSize(2);
        assertThat(im(URINET, () -> repository.historie(zweiteId))).hasSize(2);

        im(URINET, () -> {
            gemeinsam.gemeinsamAendern(2026, auswahl, null, firma.code(), "Korrektur", "inhaber");
            return null;
        });
        assertThat(im(URINET, () -> repository.aktuelle(ersteId, false))).get()
                .extracting(SteuerMarkierung::status).isEqualTo(SteuerMarkierungStatus.VORGESCHLAGEN);
        assertThat(im(URINET, () -> repository.aktuelle(zweiteId, false))).get()
                .extracting(SteuerMarkierung::status).isEqualTo(SteuerMarkierungStatus.VORGESCHLAGEN);
    }

    @Test
    void mehrfachaenderungUeberDokumenteIstBeiUngueltigemZweitenWertAtomar() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        UUID erstesDokument = a.compareTo(b) < 0 ? a : b;
        UUID zweitesDokument = a.compareTo(b) < 0 ? b : a;
        weitereDokumente.addAll(List.of(erstesDokument, zweitesDokument));
        UUID ersteId = UUID.randomUUID();
        UUID zweiteId = UUID.randomUUID();
        SteuerKategorie privat = new SteuerKategorie("MULTI_PRIVAT", "Privat", SteuerBereich.PRIVAT, "v1");
        SteuerKategorie firma = new SteuerKategorie("MULTI_FIRMA", "Firma", SteuerBereich.FIRMA, "v1");
        SteuerkategorienAbfrage kategorien = new SteuerkategorienAbfrage() {
            @Override
            public boolean steuerfunktionAktiv() {
                return true;
            }

            @Override
            public List<SteuerKategorie> aktiveKategorien() {
                return List.of(firma);
            }

            @Override
            public Optional<SteuerKategorie> aktiveKategorie(String code) {
                return code.equals(firma.code()) ? Optional.of(firma) : Optional.empty();
            }

            @Override
            public Optional<Vertraulichkeit> mindestVertraulichkeit(String code) {
                return Optional.empty();
            }
        };
        SteuerMarkierungen service = new SteuerMarkierungen(dokumente, repository, kategorien);
        SteuerUebersicht gemeinsam = new SteuerUebersicht((aktion, jahr) -> { }, kategorien, uebersicht, service);
        im(URINET, () -> {
            for (UUID id : List.of(erstesDokument, zweitesDokument)) {
                entityManager.createNativeQuery("""
                        insert into dokument (id, quelle, erstellt_von, status, datum, geschaeftsjahr)
                        values (:id, 'GENERATOR', 'test', 'ARCHIVIERT', :datum, :jahr)
                        """).setParameter("id", id).setParameter("datum", LocalDate.of(2026, 12, 31))
                        .setParameter("jahr", id.equals(erstesDokument) ? 2026 : 2027).executeUpdate();
                entityManager.createNativeQuery("""
                        insert into dokument_finanz (dokument_id, betrag, waehrung)
                        values (:id, 1.00, 'CHF')
                        """).setParameter("id", id).executeUpdate();
            }
            for (var eintrag : List.of(new SteuerUebersicht.Auswahl(erstesDokument, ersteId, 2),
                    new SteuerUebersicht.Auswahl(zweitesDokument, zweiteId, 2))) {
                SteuerMarkierung markierung = SteuerMarkierung.neu(eintrag.markierungId(), eintrag.dokumentId(),
                        2026, privat, new BigDecimal("1.00"), "CHF", SteuerBetragQuelle.DOKUMENT, false,
                        null, "inhaber", ZEIT);
                repository.anlegen(markierung);
                repository.versionAnhaengen(markierung.statusSetzen(
                        SteuerMarkierungStatus.BESTAETIGT, "inhaber", ZEIT.plusSeconds(1)), 1);
            }
            return null;
        });
        var auswahl = List.of(new SteuerUebersicht.Auswahl(erstesDokument, ersteId, 2),
                new SteuerUebersicht.Auswahl(zweitesDokument, zweiteId, 2));
        im(URINET, () -> {
            entityManager.createNativeQuery("update dokument_finanz set betrag = 2.00 where dokument_id = :id")
                    .setParameter("id", zweitesDokument).executeUpdate();
            return null;
        });
        assertThatThrownBy(() -> im(URINET, () -> {
            gemeinsam.gemeinsamAendern(2026, auswahl, null, firma.code(), "Jahreskorrektur", "inhaber");
            return null;
        })).isInstanceOf(ch.urinet.archiv.gemeinsam.domain.FachFehler.class);
        assertThat(im(URINET, () -> repository.historie(ersteId))).hasSize(2);
        assertThat(im(URINET, () -> repository.historie(zweiteId))).hasSize(2);

        im(URINET, () -> {
            entityManager.createNativeQuery("update dokument_finanz set betrag = 1.00 where dokument_id = :id")
                    .setParameter("id", zweitesDokument).executeUpdate();
            gemeinsam.gemeinsamAendern(2026, auswahl, null, firma.code(), "Jahreskorrektur", "inhaber");
            return null;
        });
        assertThat(im(URINET, () -> repository.aktuelle(ersteId, false))).get()
                .extracting(SteuerMarkierung::status).isEqualTo(SteuerMarkierungStatus.VORGESCHLAGEN);
        assertThat(im(URINET, () -> repository.aktuelle(zweiteId, false))).get()
                .extracting(SteuerMarkierung::status).isEqualTo(SteuerMarkierungStatus.VORGESCHLAGEN);
    }

    @Test
    @Tag("req-3.11")
    void finanzdatenWerdenMandantengetrenntUndOptionalGelesen() {
        im(URINET, () -> {
            entityManager.createNativeQuery("""
                    insert into dokument_finanz (dokument_id, betrag, waehrung)
                    values (:id, 12.34, 'CHF')
                    """).setParameter("id", dokumentId).executeUpdate();
            return null;
        });
        var mitFinanz = im(URINET, () -> dokumente.laden(dokumentId, true)).orElseThrow();
        var ohneFinanz = im(ZWEITER, () -> dokumente.laden(dokumentId, true)).orElseThrow();
        assertThat(mitFinanz.betrag()).isEqualByComparingTo("12.34");
        assertThat(mitFinanz.waehrung()).isEqualTo("CHF");
        assertThat(ohneFinanz.betrag()).isNull();
        assertThat(ohneFinanz.waehrung()).isNull();
    }

    @Test
    void dokumentUndAusgewaehlteKiUndManuelleMarkierungenWerdenAtomarBestaetigt() {
        UUID erste = UUID.randomUUID();
        UUID zweite = UUID.randomUUID();
        UUID korrektur = UUID.randomUUID();
        im(URINET, () -> {
            entityManager.createNativeQuery("""
                    update dokument set status = 'EINGANGSKORB', erstellt_von = 'inhaber-urinet',
                           bestaetigt = null, pdfa_fehlt = false where id = :id
                    """).setParameter("id", dokumentId).executeUpdate();
            for (UUID id : List.of(erste, zweite)) {
                repository.anlegen(SteuerMarkierung.neu(id, dokumentId, 2026,
                        new SteuerKategorie("TEST", "Synthetisch", SteuerBereich.FIRMA, "v1"),
                        new BigDecimal("12.34"), "CHF", SteuerBetragQuelle.KI_VORSCHLAG, false, null, "KI", ZEIT));
            }
            repository.anlegen(SteuerMarkierung.neu(korrektur, dokumentId, 2025,
                    new SteuerKategorie("TEST", "Synthetisch", SteuerBereich.FIRMA, "v1"),
                    new BigDecimal("12.34"), "CHF", SteuerBetragQuelle.MANUELL, false,
                    "Korrektur geprüft", "inhaber-urinet", ZEIT));
            return null;
        });
        SteuerkategorienAbfrageKonfiguration original = ClientProxy.unwrap(kategorien);
        QuarkusMock.installMockForType(new SteuerkategorienAbfrageKonfiguration(null) {
            @Override
            public boolean steuerfunktionAktiv() {
                return true;
            }

            @Override
            public Optional<SteuerKategorie> aktiveKategorie(String code) {
                return Optional.of(new SteuerKategorie(code, "Synthetisch", SteuerBereich.FIRMA, "v1"));
            }
        }, SteuerkategorienAbfrageKonfiguration.class);
        try {
            String pfad = "/api/v1/dokumente/" + dokumentId + "/bestaetigen";
            String grund = """
                    {"art":"QUITTUNG","titel":"Synthetisch","datum":"2026-03-10","richtung":"AUSGABE",
                     "betrag":12.34,"waehrung":"CHF","steuerMarkierungen":[%s]}
                    """;
            String ersteAuswahl = "{\"id\":\"" + erste + "\",\"version\":1}";
            String zweiteVeraltet = "{\"id\":\"" + zweite + "\",\"version\":2}";
            String korrekturAuswahl = "{\"id\":\"" + korrektur + "\",\"version\":1}";
            int version = im(URINET, () -> ((Number) entityManager.createNativeQuery(
                    "select version from dokument where id = :id").setParameter("id", dokumentId)
                    .getSingleResult()).intValue());
            given().auth().oauth2(Testanmeldung.token("inhaber-urinet")).header("If-Match", "\"" + version + "\"")
                    .contentType("application/json")
                    .body(grund.formatted(ersteAuswahl + "," + korrekturAuswahl + "," + zweiteVeraltet))
                    .post(pfad).then().statusCode(412);
            assertThat(im(URINET, () -> dokumente.laden(dokumentId, false)).orElseThrow().status())
                    .isEqualTo("EINGANGSKORB");
            assertThat(im(URINET, () -> repository.historie(erste))).hasSize(1);
            assertThat(im(URINET, () -> repository.historie(zweite))).hasSize(1);
            assertThat(im(URINET, () -> repository.historie(korrektur))).hasSize(1);

            JdbcZugriffProtokoll protokollOriginal = ClientProxy.unwrap(jdbcProtokoll);
            QuarkusMock.installMockForType(new JdbcZugriffProtokoll(null, null, null, null, null,
                    (fehlerId, benutzerId, dokumentId, aktion, ursache) -> { }) {
                @Override
                public void schreiben(ZugriffEintrag eintrag) {
                    if (eintrag.aktion() == ProtokollAktion.STEUER_MARKIERUNG_BESTAETIGEN) {
                        throw new IllegalStateException("Synthetischer Protokollfehler");
                    }
                    protokollOriginal.schreiben(eintrag);
                }
            }, JdbcZugriffProtokoll.class);
            try {
                given().auth().oauth2(Testanmeldung.token("inhaber-urinet")).header("If-Match", "\"" + version + "\"")
                        .contentType("application/json").body(grund.formatted(ersteAuswahl))
                        .post(pfad).then().statusCode(500);
            } finally {
                QuarkusMock.installMockForType(protokollOriginal, JdbcZugriffProtokoll.class);
            }
            assertThat(im(URINET, () -> dokumente.laden(dokumentId, false)).orElseThrow().status())
                    .isEqualTo("EINGANGSKORB");
            assertThat(im(URINET, () -> repository.historie(erste))).hasSize(1);

            given().auth().oauth2(Testanmeldung.token("inhaber-urinet")).header("If-Match", "\"" + version + "\"")
                    .contentType("application/json").body(grund.formatted(ersteAuswahl + "," + korrekturAuswahl))
                    .post(pfad).then().statusCode(202);
            assertThat(im(URINET, () -> dokumente.laden(dokumentId, false)).orElseThrow().status())
                    .isEqualTo("ARCHIVIERUNG");
            assertThat(im(URINET, () -> repository.historie(erste)))
                    .extracting(SteuerMarkierung::status)
                    .containsExactly(SteuerMarkierungStatus.VORGESCHLAGEN, SteuerMarkierungStatus.BESTAETIGT);
            assertThat(im(URINET, () -> repository.historie(zweite))).hasSize(1);
            assertThat(im(URINET, () -> repository.historie(korrektur)))
                    .extracting(SteuerMarkierung::status)
                    .containsExactly(SteuerMarkierungStatus.VORGESCHLAGEN, SteuerMarkierungStatus.BESTAETIGT);
            Number protokolliert = im(URINET, () -> (Number) entityManager.createNativeQuery("""
                    select count(*) from zugriff_protokoll
                    where dokument_id = :dokument and aktion = 'STEUER_MARKIERUNG_BESTAETIGEN'
                      and details ->> 'steuerMarkierungId' = :markierung
                    """).setParameter("dokument", dokumentId).setParameter("markierung", erste.toString())
                    .getSingleResult());
            assertThat(protokolliert.intValue()).isEqualTo(1);
            assertThat(im(ZWEITER, () -> repository.aktuelle(erste, false))).isEmpty();
        } finally {
            QuarkusMock.installMockForType(original, SteuerkategorienAbfrageKonfiguration.class);
            im(URINET, () -> {
                entityManager.createNativeQuery("""
                        delete from public.auftrag where typ = 'ARCHIVIEREN' and nutzlast ->> 'dokumentId' = :id
                        """).setParameter("id", dokumentId.toString()).executeUpdate();
                return null;
            });
        }
    }

    @Test
    @Tag("req-10.1")
    void steueraktionenSpeichernDokumentUndMarkierungsId() {
        im(URINET, () -> {
            for (ProtokollAktion aktion : List.of(ProtokollAktion.STEUER_MARKIERUNG_ANLEGEN,
                    ProtokollAktion.STEUER_MARKIERUNG_AENDERN, ProtokollAktion.STEUER_MARKIERUNG_BESTAETIGEN,
                    ProtokollAktion.STEUER_MARKIERUNG_ABLEHNEN)) {
                protokoll.schreiben(new ZugriffEintrag(Optional.of("inhaber"), Optional.of("INHABER"), aktion,
                        Optional.of(dokumentId), Optional.empty(), ProtokollDetails.steuerMarkierung(markierungId)));
            }
            return null;
        });
        Number anzahl = im(URINET, () -> (Number) entityManager.createNativeQuery("""
                select count(*) from zugriff_protokoll
                where dokument_id = :dokument and details ->> 'steuerMarkierungId' = :markierung
                  and aktion like 'STEUER_MARKIERUNG_%'
                """).setParameter("dokument", dokumentId).setParameter("markierung", markierungId.toString())
                .getSingleResult());
        assertThat(anzahl.intValue()).isEqualTo(4);
    }

    @Test
    @Tag("req-10.1")
    void restSchreibaktionenProtokollierenJedeMarkierung() {
        im(URINET, () -> {
            entityManager.createNativeQuery("update dokument set bestaetigt = now() where id = :id")
                    .setParameter("id", dokumentId).executeUpdate();
            return null;
        });
        SteuerkategorienAbfrageKonfiguration original = ClientProxy.unwrap(kategorien);
        QuarkusMock.installMockForType(new SteuerkategorienAbfrageKonfiguration(null) {
            @Override
            public boolean steuerfunktionAktiv() {
                return true;
            }

            @Override
            public Optional<SteuerKategorie> aktiveKategorie(String code) {
                return Optional.of(new SteuerKategorie(code, "Synthetisch", SteuerBereich.PRIVAT, "v1"));
            }
        }, SteuerkategorienAbfrageKonfiguration.class);
        try {
            String token = Testanmeldung.token("inhaber-urinet");
            String basis = "/api/v1/dokumente/" + dokumentId + "/steuer-markierungen";
            String angaben = """
                    {"steuerjahr":2025,"kategorieCode":"TEST","betrag":12.34,"waehrung":"CHF",
                     "betragQuelle":"MANUELL","teilbetrag":false,"begruendung":"Erfassung"}
                    """;
            String id = given().auth().oauth2(token).contentType("application/json").body(angaben)
                    .post(basis).then().statusCode(201).extract().path("id");
            given().auth().oauth2(token).header("If-Match", "\"1\"")
                    .post(basis + "/" + id + "/bestaetigen").then().statusCode(200);
            given().auth().oauth2(token).header("If-Match", "\"2\"").contentType("application/json")
                    .body(angaben).patch(basis + "/" + id).then().statusCode(200);
            given().auth().oauth2(token).header("If-Match", "\"3\"")
                    .post(basis + "/" + id + "/ablehnen").then().statusCode(200);
            @SuppressWarnings("unchecked")
            List<String> aktionen = im(URINET, () -> entityManager.createNativeQuery("""
                    select aktion from zugriff_protokoll
                    where dokument_id = :dokument and details ->> 'steuerMarkierungId' = :markierung
                    order by id
                    """).setParameter("dokument", dokumentId).setParameter("markierung", id).getResultList());
            assertThat(aktionen).containsExactly("STEUER_MARKIERUNG_ANLEGEN", "STEUER_MARKIERUNG_BESTAETIGEN",
                    "STEUER_MARKIERUNG_AENDERN", "STEUER_MARKIERUNG_ABLEHNEN");

            String zweiteId = given().auth().oauth2(token).contentType("application/json").body(angaben)
                    .post(basis).then().statusCode(201).extract().path("id");
            String mehrfach = """
                    {"markierungen":[{"markierungId":"%s","etag":"\\"4\\""},
                                     {"markierungId":"%s","etag":"\\"1\\""}],
                     "steuerjahr":2024,"begruendung":"Jahreskorrektur"}
                    """.formatted(id, zweiteId);
            given().auth().oauth2(token).contentType("application/json").body(mehrfach)
                    .patch(basis + "/mehrfach").then().statusCode(200);
            Number mehrfachEintraege = im(URINET, () -> (Number) entityManager.createNativeQuery("""
                    select count(*) from zugriff_protokoll
                    where dokument_id = :dokument and aktion = 'STEUER_MARKIERUNG_AENDERN'
                      and details ->> 'steuerMarkierungId' in (:erste, :zweite)
                    """).setParameter("dokument", dokumentId).setParameter("erste", id)
                    .setParameter("zweite", zweiteId).getSingleResult());
            assertThat(mehrfachEintraege.intValue()).isEqualTo(3);

            JdbcZugriffProtokoll protokollOriginal = ClientProxy.unwrap(jdbcProtokoll);
            QuarkusMock.installMockForType(new JdbcZugriffProtokoll(null, null, null, null, null,
                    (fehlerId, benutzerId, dokumentId, aktion, ursache) -> { }) {
                @Override
                public void schreiben(ZugriffEintrag eintrag) {
                    throw new IllegalStateException("Synthetischer Protokollfehler");
                }
            }, JdbcZugriffProtokoll.class);
            try {
                given().auth().oauth2(token).header("If-Match", "\"5\"")
                        .post(basis + "/" + id + "/bestaetigen").then().statusCode(500);
            } finally {
                QuarkusMock.installMockForType(protokollOriginal, JdbcZugriffProtokoll.class);
            }
            assertThat(im(URINET, () -> repository.aktuelle(UUID.fromString(id), false)))
                    .get().extracting(SteuerMarkierung::version).isEqualTo(5);
        } finally {
            QuarkusMock.installMockForType(original, SteuerkategorienAbfrageKonfiguration.class);
        }
    }

    @Test
    @Tag("req-10.2")
    @Tag("req-11.3")
    void updateDeleteUndTruncateWerdenDurchDatenbankAbgelehnt() throws SQLException {
        String schema = URINET.schema();
        try (Connection verbindung = datenbank.get().getConnection()) {
            assertThatThrownBy(() -> {
                try (PreparedStatement aendern = verbindung.prepareStatement(
                        "update " + schema + ".steuer_markierung set erstellt_von = 'test' where id = ?")) {
                    aendern.setObject(1, markierungId);
                    aendern.executeUpdate();
                }
            }).isInstanceOf(SQLException.class);
        }
        try (Connection verbindung = datenbank.get().getConnection()) {
            assertThatThrownBy(() -> {
                try (PreparedStatement loeschen = verbindung.prepareStatement(
                        "delete from " + schema + ".steuer_markierung_version where markierung_id = ?")) {
                    loeschen.setObject(1, markierungId);
                    loeschen.executeUpdate();
                }
            }).isInstanceOf(SQLException.class);
        }
        try (Connection verbindung = datenbank.get().getConnection()) {
            assertThatThrownBy(() -> verbindung.createStatement()
                    .execute("truncate " + schema + ".steuer_markierung_version"))
                    .isInstanceOf(SQLException.class);
        }
        assertThat(im(URINET, () -> repository.historie(markierungId))).hasSize(1);
    }

    private <T> T im(MandantCode code, Supplier<T> arbeit) {
        try {
            return CompletableFuture.supplyAsync(() -> kontext.mit(code,
                    () -> QuarkusTransaction.requiringNew().call(arbeit::get)), worker)
                    .get(1, TimeUnit.MINUTES);
        } catch (ExecutionException e) {
            throw e.getCause() instanceof RuntimeException laufzeit
                    ? laufzeit : new IllegalStateException(e.getCause());
        } catch (InterruptedException | TimeoutException e) {
            throw new IllegalStateException(e);
        }
    }

    private boolean vorhanden(MandantCode code) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement("select 1 from public.mandant where code = ?")) {
            abfrage.setString(1, code.wert());
            try (ResultSet ergebnis = abfrage.executeQuery()) {
                return ergebnis.next();
            }
        }
    }

    private SteuerMarkierung markierung(String name) {
        return SteuerMarkierung.neu(markierungId, dokumentId, 2026,
                new SteuerKategorie("PRIVAT_A", name, SteuerBereich.PRIVAT, "v1"),
                new BigDecimal("12.34"), "CHF", SteuerBetragQuelle.DOKUMENT, false, null, "inhaber", ZEIT);
    }
}
