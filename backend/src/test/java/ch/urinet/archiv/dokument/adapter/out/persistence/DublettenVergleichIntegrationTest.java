package ch.urinet.archiv.dokument.adapter.out.persistence;

import ch.urinet.archiv.dokument.Testdokumente;
import ch.urinet.archiv.dokument.application.DublettenPruefung;
import ch.urinet.archiv.dokument.application.DublettenRepository;
import ch.urinet.archiv.dokument.domain.SimHash64;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class DublettenVergleichIntegrationTest {

    private static final String TEXT = "synthetischer beleg mit ausreichend vielen worten für diesen vergleich ".repeat(120);
    private static final int KANDIDATEN = 2_000;

    @Inject
    Instance<AgroalDataSource> datenbank;
    @Inject
    MandantProvisionierung provisionierung;
    @Inject
    MandantKontext kontext;
    @Inject
    DublettenRepository repository;
    @Inject
    DublettenPruefung pruefung;
    @Inject
    EntityManager entityManager;
    @ConfigProperty(name = "archiv.auftrag.zeitgrenze.DUBLETTEN_PRUEFUNG")
    Duration grenze;

    private final List<UUID> urinet = new ArrayList<>();
    private final List<UUID> fremd = new ArrayList<>();

    @Test
    void probeVorschlagswerteWerdenNichtFuerDublettenVerwendet() throws Exception {
        UUID probe = UUID.randomUUID();
        UUID regulaer = UUID.randomUUID();
        for (String mandant : List.of("urinet", "vhf-gsk")) {
            mandantBereit(mandant);
            List<UUID> ids = mandant.equals("urinet") ? urinet : fremd;
            ids.add(probe);
            ids.add(regulaer);
            String schema = new MandantCode(mandant).schema();
            try (Connection verbindung = datenbank.get().getConnection();
                 PreparedStatement einfuegen = verbindung.prepareStatement("insert into " + schema
                         + ".dokument (id, quelle, erstellt_von, status, ki_vorschlag) "
                         + "values (?, 'UPLOAD', 'probe', 'EINGANGSKORB', cast(? as jsonb))")) {
                einfuegen.setObject(1, probe);
                einfuegen.setString(2, """
                        {"probe":true,"art":"OFFERTE","belegnummer":"SYN-1","datum":"2026-01-01",
                         "betrag":12.34,"waehrung":"CHF"}""");
                einfuegen.executeUpdate();
                einfuegen.setObject(1, regulaer);
                einfuegen.setString(2, """
                        {"art":"OFFERTE","belegnummer":"SYN-1","datum":"2026-01-01",
                         "betrag":12.34,"waehrung":"CHF"}""");
                einfuegen.executeUpdate();
            }
            imMandanten(mandant, () -> QuarkusTransaction.requiringNew().call(() -> {
                var p = repository.dokument(probe).orElseThrow();
                assertThat(p.art()).isNull();
                assertThat(p.belegnummer()).isNull();
                assertThat(p.datum()).isNull();
                assertThat(p.betrag()).isNull();
                assertThat(p.waehrung()).isNull();
                assertThat(repository.dokument(regulaer).orElseThrow().art()).isEqualTo("OFFERTE");
                assertThat(repository.kandidaten(regulaer)).noneMatch(d -> d.id().equals(probe));
                return null;
            }));
        }
    }

    @Test
    void paralleleVergleicheMitGesperrtenDokumentenErzeugenKeinenDeadlock() throws Exception {
        mandantBereit("urinet");
        UUID erstes = UUID.randomUUID();
        UUID zweites = UUID.randomUUID();
        urinet.add(erstes);
        urinet.add(zweites);
        String art = "SYN-" + UUID.randomUUID();
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement einfuegen = verbindung.prepareStatement("""
                     insert into m_urinet.dokument
                     (id, titel, quelle, erstellt_von, status, volltext, ki_vorschlag)
                     values (?, 'Synthetischer Vergleich', 'UPLOAD', 'probe',
                             'EINGANGSKORB', ?, jsonb_build_object('art', cast(? as text)))
                     """)) {
            for (UUID id : urinet) {
                einfuegen.setObject(1, id);
                einfuegen.setString(2, TEXT);
                einfuegen.setString(3, art);
                einfuegen.addBatch();
            }
            einfuegen.executeBatch();
        }

        CyclicBarrier beideGesperrt = new CyclicBarrier(2);
        try (var worker = Executors.newFixedThreadPool(2)) {
            var erster = worker.submit(() -> parallelerVergleich(erstes, beideGesperrt));
            var zweiter = worker.submit(() -> parallelerVergleich(zweites, beideGesperrt));
            erster.get(30, TimeUnit.SECONDS);
            zweiter.get(30, TimeUnit.SECONDS);
        }

        imMandanten("urinet", () -> QuarkusTransaction.requiringNew().call(() -> {
            assertThat(repository.offeneFuerDokument(erstes)).singleElement().satisfies(t -> {
                assertThat(t.kandidatId()).isIn(erstes, zweites);
                assertThat(t.stufe().name()).isEqualTo("MOEGLICH");
            });
            assertThat(repository.dokument(erstes).orElseThrow().textSimhash()).isNotNull();
            assertThat(repository.dokument(zweites).orElseThrow().textSimhash()).isNotNull();
            return null;
        }));
    }

    private void parallelerVergleich(UUID id, CyclicBarrier beideGesperrt) {
        kontext.mit(new MandantCode("urinet"), () -> QuarkusTransaction.requiringNew().run(() -> {
            entityManager.createNativeQuery("select id from dokument where id = :id for no key update")
                    .setParameter("id", id).getSingleResult();
            try {
                beideGesperrt.await(10, TimeUnit.SECONDS);
            } catch (Exception e) {
                throw new IllegalStateException("Parallele Vergleiche konnten nicht synchronisiert werden", e);
            }
            pruefung.pruefen(id);
        }));
    }

    @AfterEach
    void aufraeumen() throws Exception {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement loeschen = verbindung.prepareStatement(
                     "delete from m_urinet.dublette where dokument_id = any (?) or kandidat_id = any (?)")) {
            var ids = verbindung.createArrayOf("uuid", urinet.toArray());
            loeschen.setArray(1, ids);
            loeschen.setArray(2, ids);
            loeschen.executeUpdate();
        }
        Testdokumente.loeschen(datenbank.get(), "urinet", urinet);
        Testdokumente.loeschen(datenbank.get(), "vhf-gsk", fremd);
    }

    @Test
    void gespeicherteHashesSparenVolltexteUndVergleichBleibtUnterZeitgrenze() throws Exception {
        mandantBereit("urinet");
        mandantBereit("vhf-gsk");
        UUID aktuell = UUID.randomUUID();
        UUID ohneHash = UUID.randomUUID();
        long textHash = SimHash64.berechnen(TEXT).orElseThrow();
        urinet.add(aktuell);
        urinet.add(ohneHash);
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement einfuegen = verbindung.prepareStatement("""
                     insert into m_urinet.dokument
                     (id, art, titel, quelle, erstellt_von, status, volltext, text_simhash)
                     values (?, 'OFFERTE', 'Synthetischer Vergleich', 'UPLOAD', 'probe',
                             'EINGANGSKORB', ?, ?)
                     """)) {
            hinzufuegen(einfuegen, aktuell, ~textHash);
            hinzufuegen(einfuegen, ohneHash, null);
            for (int i = 1; i < KANDIDATEN; i++) {
                UUID id = UUID.randomUUID();
                urinet.add(id);
                hinzufuegen(einfuegen, id, textHash);
            }
            einfuegen.executeBatch();
        }
        fremd.add(aktuell);
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement einfuegen = verbindung.prepareStatement("""
                     insert into m_vhf_gsk.dokument
                     (id, art, titel, quelle, erstellt_von, status, volltext, text_simhash)
                     values (?, null, 'Synthetischer Vergleich', 'UPLOAD', 'probe',
                             'EINGANGSKORB', ?, ?)
                     """)) {
            hinzufuegen(einfuegen, aktuell, -1L);
            einfuegen.executeBatch();
        }

        List<DublettenRepository.Dokument> kandidaten = imMandanten("urinet",
                () -> QuarkusTransaction.requiringNew().call(() -> repository.kandidaten(aktuell)));
        assertThat(kandidaten).hasSizeGreaterThanOrEqualTo(KANDIDATEN);
        assertThat(kandidaten.stream().filter(d -> urinet.contains(d.id())).toList()).hasSize(KANDIDATEN)
                .allSatisfy(d -> {
                    if (d.id().equals(ohneHash)) {
                        assertThat(d.volltext()).isEqualTo(TEXT);
                    } else {
                        assertThat(d.volltext()).isNull();
                    }
                });
        assertThat(imMandanten("vhf-gsk",
                () -> QuarkusTransaction.requiringNew().call(() -> repository.kandidaten(aktuell))))
                .noneMatch(d -> urinet.contains(d.id()));

        long start = System.nanoTime();
        imMandanten("urinet", () -> {
            pruefung.pruefen(aktuell);
            return null;
        });
        Duration dauer = Duration.ofNanos(System.nanoTime() - start);
        assertThat(dauer).as("Vergleich von %d Kandidaten", KANDIDATEN).isLessThan(grenze.dividedBy(3));
        System.out.printf("Dublettenvergleich mit %d Kandidaten: %d ms (Auftragsgrenze %d ms)%n",
                KANDIDATEN, dauer.toMillis(), grenze.toMillis());

        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select text_simhash from m_urinet.dokument where id = ?")) {
            abfrage.setObject(1, ohneHash);
            try (ResultSet zeile = abfrage.executeQuery()) {
                assertThat(zeile.next()).isTrue();
                assertThat(zeile.getObject(1)).isNotNull();
            }
        }

        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement zuruecksetzen = verbindung.prepareStatement(
                     "update m_urinet.dokument set text_simhash = null where id = any (?) and id <> ?")) {
            zuruecksetzen.setArray(1, verbindung.createArrayOf("uuid", urinet.toArray()));
            zuruecksetzen.setObject(2, aktuell);
            assertThat(zuruecksetzen.executeUpdate()).isEqualTo(KANDIDATEN);
        }
        start = System.nanoTime();
        imMandanten("urinet", () -> {
            pruefung.pruefen(aktuell);
            return null;
        });
        dauer = Duration.ofNanos(System.nanoTime() - start);
        assertThat(dauer).as("Nachrüstung und Vergleich von %d Kandidaten", KANDIDATEN)
                .isLessThan(grenze.dividedBy(3));
        System.out.printf("Dublettenvergleich mit Nachrüstung von %d Kandidaten: %d ms%n",
                KANDIDATEN, dauer.toMillis());
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select count(*) from m_urinet.dokument where id = any (?) and text_simhash is null")) {
            abfrage.setArray(1, verbindung.createArrayOf("uuid", urinet.toArray()));
            try (ResultSet zeile = abfrage.executeQuery()) {
                assertThat(zeile.next()).isTrue();
                assertThat(zeile.getInt(1)).isZero();
            }
        }
    }

    private void mandantBereit(String code) throws Exception {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement("select 1 from public.mandant where code = ?")) {
            abfrage.setString(1, code);
            try (ResultSet zeile = abfrage.executeQuery()) {
                if (!zeile.next()) {
                    provisionierung.anlegen(code, null, null);
                }
            }
        }
    }

    private static void hinzufuegen(PreparedStatement befehl, UUID id, Long hash) throws Exception {
        befehl.setObject(1, id);
        befehl.setString(2, TEXT);
        befehl.setObject(3, hash);
        befehl.addBatch();
    }

    private <T> T imMandanten(String code, Supplier<T> arbeit) throws Exception {
        try (var worker = Executors.newSingleThreadExecutor()) {
            return worker.submit(() -> kontext.mit(new MandantCode(code), arbeit)).get(90, TimeUnit.SECONDS);
        }
    }
}
