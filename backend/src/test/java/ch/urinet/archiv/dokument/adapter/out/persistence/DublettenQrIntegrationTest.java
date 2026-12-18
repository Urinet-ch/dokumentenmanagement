package ch.urinet.archiv.dokument.adapter.out.persistence;

import ch.urinet.archiv.dokument.Testdokumente;
import ch.urinet.archiv.dokument.application.DublettenPruefung;
import ch.urinet.archiv.dokument.application.DublettenRepository;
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

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class DublettenQrIntegrationTest {

    private static final String KONTO = "CH0000000000000000001";
    private static final String REFERENZ = "000000000000000000000000001";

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

    private final List<UUID> urinet = new ArrayList<>();
    private final List<UUID> fremd = new ArrayList<>();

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
    void gleicherCodeMitGleichemDatumUndBetragIstSicher() throws Exception {
        bereit();
        UUID a = einfuegen("urinet", "2026-03-01", "120.00", urinet);
        UUID b = einfuegen("urinet", "2026-03-01", "120.00", urinet);
        pruefen(a);
        assertThat(treffer(a)).singleElement().satisfies(t -> {
            assertThat(t.kandidatId()).isEqualTo(b);
            assertThat(t.stufe().name()).isEqualTo("SICHER");
            assertThat(t.regel()).isEqualTo("QR_KONTO_REFERENZ");
        });
    }

    @Test
    void gleicherCodeMitGleichemDatumOhneBetragIstWahrscheinlich() throws Exception {
        bereit();
        UUID a = einfuegen("urinet", "2026-03-01", null, urinet);
        UUID b = einfuegen("urinet", "2026-03-01", "120.00", urinet);
        pruefen(a);
        assertThat(treffer(a)).singleElement().satisfies(t -> {
            assertThat(t.kandidatId()).isEqualTo(b);
            assertThat(t.stufe().name()).isEqualTo("WAHRSCHEINLICH");
        });
    }

    @Test
    void zweiMonatsrechnungenMitGleicherReferenzUndGleichemBetragSindKeineDubletteUndLassenSichBestaetigen()
            throws Exception {
        bereit();
        UUID maerz = einfuegen("urinet", "2026-03-01", "120.00", urinet);
        UUID april = einfuegen("urinet", "2026-04-01", "120.00", urinet);
        pruefen(maerz);
        pruefen(april);
        assertThat(treffer(maerz)).isEmpty();
        assertThat(treffer(april)).isEmpty();
        assertThat(imMandanten("urinet", () -> QuarkusTransaction.requiringNew().call(
                () -> repository.sichereDubletteOffen(maerz) || repository.sichereDubletteOffen(april)))).isFalse();
    }

    @Test
    void codeEinesAnderenMandantenErzeugtKeineDubletteUndKeinenKandidaten() throws Exception {
        bereit();
        UUID eigen = einfuegen("urinet", "2026-03-01", "120.00", urinet);
        UUID fremdes = einfuegen("vhf-gsk", "2026-03-01", "120.00", fremd);
        pruefen(eigen);
        assertThat(treffer(eigen)).isEmpty();
        assertThat(imMandanten("urinet", () -> QuarkusTransaction.requiringNew().call(
                () -> repository.kandidaten(eigen)))).noneMatch(d -> d.id().equals(fremdes));
        assertThat(imMandanten("vhf-gsk", () -> QuarkusTransaction.requiringNew().call(
                () -> repository.dokument(fremdes).orElseThrow().qr()))).isNotNull();
    }

    @Test
    void archivierterBestaetigterKandidatBleibtBeruecksichtigt() throws Exception {
        bereit();
        UUID aktuell = einfuegen("urinet", "2026-03-01", "120.00", urinet);
        UUID archiviert = einfuegen("urinet", "2026-04-01", "120.00", urinet);
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement update = verbindung.prepareStatement("""
                     update m_urinet.dokument set status = 'ARCHIVIERT', bestaetigt = current_timestamp,
                         art = 'LIEFERANTENBELEG', datum = date '2026-03-01' where id = ?
                     """)) {
            update.setObject(1, archiviert);
            update.executeUpdate();
        }
        pruefen(aktuell);
        assertThat(treffer(aktuell)).singleElement().satisfies(t -> {
            assertThat(t.kandidatId()).isEqualTo(archiviert);
            assertThat(t.stufe().name()).isEqualTo("SICHER");
            assertThat(t.regel()).isEqualTo("QR_KONTO_REFERENZ");
        });
    }

    @Test
    void verworfenerKandidatWirdNichtBeruecksichtigt() throws Exception {
        bereit();
        UUID aktuell = einfuegen("urinet", "2026-03-01", "120.00", urinet);
        UUID verworfen = einfuegen("urinet", "2026-03-01", "120.00", urinet);
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement update = verbindung.prepareStatement(
                     "update m_urinet.dokument set status = 'VERWORFEN' where id = ?")) {
            update.setObject(1, verworfen);
            update.executeUpdate();
        }
        assertThat(imMandanten("urinet", () -> QuarkusTransaction.requiringNew().call(
                () -> repository.kandidaten(aktuell)))).noneMatch(d -> d.id().equals(verworfen));
        pruefen(aktuell);
        assertThat(treffer(aktuell)).isEmpty();
    }

    private void pruefen(UUID id) throws Exception {
        imMandanten("urinet", () -> {
            QuarkusTransaction.requiringNew().run(() -> pruefung.pruefen(id));
            return null;
        });
    }

    private List<DublettenRepository.Dublette> treffer(UUID id) throws Exception {
        return imMandanten("urinet", () -> QuarkusTransaction.requiringNew().call(
                () -> repository.offeneFuerDokument(id)));
    }

    private UUID einfuegen(String mandant, String datum, String betrag, List<UUID> liste) throws Exception {
        UUID id = UUID.randomUUID();
        liste.add(id);
        String schema = "m_" + mandant.replace('-', '_');
        String code = """
                {"art": "LIEFERANTENBELEG", "datum": "%s", "qrCode": {"konto": "%s", "referenztyp": "QRR",
                 "referenz": "%s", "waehrung": "CHF"%s}}
                """.formatted(datum, KONTO, REFERENZ, betrag == null ? "" : ", \"betrag\": \"" + betrag + "\"");
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement einfuegen = verbindung.prepareStatement("insert into " + schema + """
                     .dokument (id, titel, quelle, erstellt_von, status, ki_vorschlag)
                     values (?, 'Synthetischer Beleg', 'UPLOAD', 'probe', 'EINGANGSKORB', cast(? as jsonb))
                     """)) {
            einfuegen.setObject(1, id);
            einfuegen.setString(2, code);
            einfuegen.executeUpdate();
        }
        return id;
    }

    private void bereit() throws Exception {
        for (String code : List.of("urinet", "vhf-gsk")) {
            try (Connection verbindung = datenbank.get().getConnection();
                 PreparedStatement abfrage = verbindung.prepareStatement(
                         "select 1 from public.mandant where code = ?")) {
                abfrage.setString(1, code);
                try (ResultSet zeile = abfrage.executeQuery()) {
                    if (!zeile.next()) {
                        provisionierung.anlegen(code, null, null);
                    }
                }
            }
        }
    }

    private <T> T imMandanten(String code, Supplier<T> arbeit) throws Exception {
        try (var worker = Executors.newSingleThreadExecutor()) {
            return worker.submit(() -> kontext.mit(new MandantCode(code), arbeit)).get(90, TimeUnit.SECONDS);
        }
    }
}
