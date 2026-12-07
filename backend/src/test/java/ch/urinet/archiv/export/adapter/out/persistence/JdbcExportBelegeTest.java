package ch.urinet.archiv.export.adapter.out.persistence;

import ch.urinet.archiv.dokument.Testdokumente;
import ch.urinet.archiv.export.application.ExportBelege;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class JdbcExportBelegeTest {
    private static final int JAHR = 8491;

    @Inject JdbcExportBelege belege;
    @Inject MandantKontext kontext;
    @Inject MandantProvisionierung provisionierung;
    @Inject AgroalDataSource datenbank;

    @Test
    void hauptfassungUndZwischenfassungMuessenSichtbarSein() throws Exception {
        for (String code : List.of("urinet", "vhf-gsk")) {
            MandantCode mandant = new MandantCode(code);
            try (Connection c = datenbank.getConnection();
                 PreparedStatement p = c.prepareStatement("select 1 from public.mandant where code = ?")) {
                p.setString(1, code);
                try (var r = p.executeQuery()) {
                    if (!r.next()) provisionierung.anlegen(code, null, null);
                }
            }
            List<UUID> ids = new ArrayList<>();
            try {
                UUID beilage = dokument(code, "NORMAL", false, ids);
                UUID zwischen = dokument(code, "PERSONAL", false, ids);
                UUID haupt = dokument(code, "NORMAL", true, ids);
                beziehung(mandant, beilage, zwischen);
                beziehung(mandant, zwischen, haupt);

                Sichtregel sicht = Sichtregel.fuer(new Benutzer("test-person", Rolle.MITARBEITER));
                try (var thread = Executors.newSingleThreadExecutor()) {
                    var gefiltert = thread.submit(() -> kontext.mit(mandant,
                            () -> belege.seite(JAHR, Optional.empty(), 100, Optional.of(sicht))))
                            .get(30, TimeUnit.SECONDS);
                    assertThat(gefiltert).filteredOn(b -> b.id().equals(beilage))
                            .singleElement().extracting(ExportBelege.Beleg::beilageZu).isNull();
                    var inhaber = thread.submit(() -> kontext.mit(mandant,
                            () -> belege.seite(JAHR, Optional.empty(), 100)))
                            .get(30, TimeUnit.SECONDS);
                    assertThat(inhaber).filteredOn(b -> b.id().equals(beilage))
                            .singleElement().extracting(ExportBelege.Beleg::beilageZu).isEqualTo(haupt);

                    vertraulichkeit(mandant, zwischen, "NORMAL");
                    vertraulichkeit(mandant, haupt, "PERSONAL");
                    gefiltert = thread.submit(() -> kontext.mit(mandant,
                            () -> belege.seite(JAHR, Optional.empty(), 100, Optional.of(sicht))))
                            .get(30, TimeUnit.SECONDS);
                    assertThat(gefiltert).filteredOn(b -> b.id().equals(beilage))
                            .singleElement().extracting(ExportBelege.Beleg::beilageZu).isNull();

                    vertraulichkeit(mandant, haupt, "NORMAL");
                    gefiltert = thread.submit(() -> kontext.mit(mandant,
                            () -> belege.seite(JAHR, Optional.empty(), 100, Optional.of(sicht))))
                            .get(30, TimeUnit.SECONDS);
                    assertThat(gefiltert).filteredOn(b -> b.id().equals(beilage))
                            .singleElement().extracting(ExportBelege.Beleg::beilageZu).isEqualTo(haupt);

                    UUID zweiteHauptfassung = dokument(code, "NORMAL", true, ids);
                    beziehung(mandant, beilage, zweiteHauptfassung);
                    UUID ersteHauptfassung = haupt.toString().compareTo(zweiteHauptfassung.toString()) < 0
                            ? haupt : zweiteHauptfassung;
                    gefiltert = thread.submit(() -> kontext.mit(mandant,
                            () -> belege.seite(JAHR, Optional.empty(), 100, Optional.of(sicht))))
                            .get(30, TimeUnit.SECONDS);
                    assertThat(gefiltert).filteredOn(b -> b.id().equals(beilage))
                            .singleElement().extracting(ExportBelege.Beleg::beilageZu).isEqualTo(ersteHauptfassung);
                }
            } finally {
                try (Connection c = datenbank.getConnection()) {
                    c.setAutoCommit(false);
                    try (var s = c.createStatement()) {
                        s.execute("set local session_replication_role = replica");
                        try (PreparedStatement p = c.prepareStatement("delete from " + mandant.schema()
                                + ".dokument_beziehung where von_id = any (?) or zu_id = any (?)")) {
                            p.setArray(1, c.createArrayOf("uuid", ids.toArray()));
                            p.setArray(2, c.createArrayOf("uuid", ids.toArray()));
                            p.executeUpdate();
                        }
                        c.commit();
                    } catch (Exception e) {
                        c.rollback();
                        throw e;
                    }
                }
                Testdokumente.loeschen(datenbank, code, ids);
            }
        }
    }

    private UUID dokument(String code, String vertraulichkeit, boolean hauptfassung, List<UUID> ids) throws Exception {
        UUID id = Testdokumente.anlegen(datenbank,
                new Testdokumente.Angaben(code, null, vertraulichkeit, true, "test-person", null, "ARCHIVIERT"));
        ids.add(id);
        try (Connection c = datenbank.getConnection();
             PreparedStatement p = c.prepareStatement("update " + new MandantCode(code).schema()
                     + ".dokument set geschaeftsjahr = ?, hauptfassung = ? where id = ?")) {
            p.setInt(1, JAHR);
            p.setBoolean(2, hauptfassung);
            p.setObject(3, id);
            p.executeUpdate();
        }
        return id;
    }

    private void beziehung(MandantCode mandant, UUID von, UUID zu) throws Exception {
        try (Connection c = datenbank.getConnection();
             PreparedStatement p = c.prepareStatement("insert into " + mandant.schema()
                     + ".dokument_beziehung (id, von_id, zu_id, typ, erstellt_von) values (?, ?, ?, 'FASSUNG', ?)")) {
            p.setObject(1, UUID.randomUUID());
            p.setObject(2, von);
            p.setObject(3, zu);
            p.setString(4, "synthetischer-test");
            p.executeUpdate();
        }
    }

    private void vertraulichkeit(MandantCode mandant, UUID id, String stufe) throws Exception {
        try (Connection c = datenbank.getConnection();
             PreparedStatement p = c.prepareStatement("update " + mandant.schema()
                     + ".dokument set vertraulichkeit = ? where id = ?")) {
            p.setString(1, stufe);
            p.setObject(2, id);
            p.executeUpdate();
        }
    }
}
