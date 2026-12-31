package ch.urinet.archiv.suche;

import ch.urinet.archiv.dokument.Testdokumente;
import ch.urinet.archiv.dokument.application.DokumentStatusPort;
import ch.urinet.archiv.dokument.application.DokumentVerarbeitungPort;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import ch.urinet.archiv.suche.application.SuchePort;
import ch.urinet.archiv.suche.domain.AuszugTeil;
import ch.urinet.archiv.suche.domain.Suchanfrage;
import ch.urinet.archiv.suche.domain.Suchtreffer;
import io.agroal.api.AgroalDataSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Variante der Suche ohne Dateinamen (Req 3.13, design.md «Dateiname»): Werkzeuge anderer Sprachmodelle und
 * {@code /public/v1} erhalten weder das Feld {@code dateiname} noch den Namen im Auszug, und der Name wirkt dort
 * auch nicht über die Treffermenge; die PWA-Variante schon (Req 14.8, 14.9). Synthetische Daten.
 */
@QuarkusTest
class SucheOhneDateinameTest {

    private static final String MANDANT = "urinet";
    private static final String NAME = "Zebrafink_Abschluss-2026.pdf";

    @Inject
    SuchePort suche;

    @Inject
    DokumentStatusPort status;

    @Inject
    DokumentVerarbeitungPort verarbeitung;

    @Inject
    MandantKontext kontext;

    @Inject
    MandantProvisionierung provisionierung;

    @Inject
    Instance<AgroalDataSource> datenbank;

    private final String lauf = "lauf" + Long.toHexString(new Random().nextLong());
    private final UUID id = UUID.randomUUID();

    @BeforeEach
    void dokumentAnlegen() throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection()) {
            try (PreparedStatement abfrage = verbindung.prepareStatement("select 1 from public.mandant where code = ?")) {
                abfrage.setString(1, MANDANT);
                try (ResultSet zeile = abfrage.executeQuery()) {
                    if (!zeile.next()) {
                        provisionierung.anlegen(MANDANT, null, null);
                    }
                }
            }
            try (PreparedStatement einfuegen = verbindung.prepareStatement("insert into "
                    + new MandantCode(MANDANT).schema() + ".dokument (id, titel, quelle, tags, vertraulichkeit, "
                    + "erstellt_von, status, dateiname, volltext) values (?, null, 'UPLOAD', ?, 'NORMAL', 'probe', "
                    + "'EINGANGSKORB', ?, 'Synthetischer Text ohne den Suchbegriff')")) {
                einfuegen.setObject(1, id);
                einfuegen.setArray(2, verbindung.createArrayOf("text", new Object[] {lauf}));
                einfuegen.setString(3, NAME);
                einfuegen.executeUpdate();
            }
        }
    }

    @AfterEach
    void aufraeumen() throws SQLException {
        Testdokumente.loeschen(datenbank.get(), MANDANT, List.of(id));
    }

    @Test
    void ohneDateinameFehltErInTrefferUndAuszug() throws Exception {
        List<Suchtreffer> treffer = suchen("Synthetischer", false);
        assertThat(treffer).extracting(Suchtreffer::id).containsExactly(id);
        assertThat(treffer.getFirst().dateiname()).isNull();
        assertThat(treffer.getFirst().auszug()).extracting(AuszugTeil::text)
                .noneMatch(t -> t.contains("Zebrafink") || t.contains("Abschluss"));
    }

    @Test
    void ohneDateinameTrifftEinWortNurAusDemNamenNicht() throws Exception {
        assertThat(suchen("Zebrafink", false)).isEmpty();
        assertThat(suchen("Abschluss", false)).isEmpty();
    }

    @Test
    void ohneDateinameWirktAuchEineNegationNichtUeberDenNamen() throws Exception {
        assertThat(suchen("Synthetischer -Zebrafink", false)).extracting(Suchtreffer::id).containsExactly(id);
    }

    @Test
    void mitDateinameLiefertDiePwaVarianteNameUndHervorhebung() throws Exception {
        List<Suchtreffer> treffer = suchen("Zebrafink", true);
        assertThat(treffer).extracting(Suchtreffer::id).containsExactly(id);
        assertThat(treffer.getFirst().dateiname()).isEqualTo(NAME);
        assertThat(treffer.getFirst().auszug()).contains(new AuszugTeil("Zebrafink", true));
    }

    @Test
    void zerlegterUmlautImSuchbegriffFindetDenZusammengesetztGespeichertenDateinamen() throws Exception {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement aendern = verbindung.prepareStatement("update " + new MandantCode(MANDANT).schema()
                     + ".dokument set dateiname = ? where id = ?")) {
            aendern.setString(1, "Geb\u00fchrenliste_Z\u00fcrich.pdf");
            aendern.setObject(2, id);
            assertThat(aendern.executeUpdate()).isEqualTo(1);
        }

        assertThat(suchen("Geb\u00fchrenliste", true)).extracting(Suchtreffer::id).containsExactly(id);
        assertThat(suchen("Gebu\u0308hrenliste", true)).extracting(Suchtreffer::id).containsExactly(id);
    }

    @Test
    void zerlegteTexteImBestandSindNichtMitZusammengesetztemSuchbegriffAuffindbar() throws Exception {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement aendern = verbindung.prepareStatement("update " + new MandantCode(MANDANT).schema()
                     + ".dokument set titel = ?, partner_name = ?, tags = ?, volltext = ? where id = ?")) {
            aendern.setString(1, "Tu\u0308r");
            aendern.setString(2, "Mu\u0308ller");
            aendern.setArray(3, verbindung.createArrayOf("text", new Object[] {lauf, "Gru\u0308n"}));
            aendern.setString(4, "Gebu\u0308hrenliste\f");
            aendern.setObject(5, id);
            assertThat(aendern.executeUpdate()).isEqualTo(1);
        }
        for (String begriff : List.of("Tür", "Müller", "Grün", "Gebührenliste")) {
            assertThat(suchen(begriff, false)).as(begriff).isEmpty();
        }
    }

    @Test
    void bestaetigteMetadatenSindZusammengesetztSuchbar() throws Exception {
        ExecutorService worker = Executors.newSingleThreadExecutor();
        try {
            assertThat(worker.submit(() -> kontext.mit(new MandantCode(MANDANT),
                    () -> QuarkusTransaction.requiringNew().call(() -> status.bestaetigen(id, 0, metadaten()))))
                    .get(30, TimeUnit.SECONDS)).isTrue();
        } finally {
            worker.shutdown();
        }
        suchbareMetadatenPruefen();
    }

    @Test
    void generatorMetadatenSindZusammengesetztSuchbar() throws Exception {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement aendern = verbindung.prepareStatement("update " + new MandantCode(MANDANT).schema()
                     + ".dokument set status = 'NEU' where id = ?")) {
            aendern.setObject(1, id);
            assertThat(aendern.executeUpdate()).isEqualTo(1);
        }
        ExecutorService worker = Executors.newSingleThreadExecutor();
        try {
            assertThat(worker.submit(() -> kontext.mit(new MandantCode(MANDANT),
                    () -> QuarkusTransaction.requiringNew().call(() ->
                            status.generatorMetadaten(id, metadaten(), null))))
                    .get(30, TimeUnit.SECONDS)).isTrue();
        } finally {
            worker.shutdown();
        }
        suchbareMetadatenPruefen();
    }

    @Test
    void partnerAusDemKiAbgleichIstZusammengesetztSuchbar() throws Exception {
        ExecutorService worker = Executors.newSingleThreadExecutor();
        try {
            assertThat(worker.submit(() -> kontext.mit(new MandantCode(MANDANT),
                    () -> QuarkusTransaction.requiringNew().call(() -> verarbeitung.vorschlagSpeichern(id, 0,
                            Map.of(), Map.of(), UUID.randomUUID(), "Mu\u0308ller"))))
                    .get(30, TimeUnit.SECONDS)).isTrue();
        } finally {
            worker.shutdown();
        }
        assertThat(suchen("M\u00fcller", false)).extracting(Suchtreffer::id).containsExactly(id);
    }

    private DokumentStatusPort.Bestaetigt metadaten() {
        return new DokumentStatusPort.Bestaetigt("QUITTUNG", "Tu\u0308r", null, null, "Mu\u0308ller",
                null, List.of(lauf, "Gru\u0308n"), "NORMAL", null, "probe", 2026,
                LocalDate.of(2036, 12, 31), false, Optional.empty(), Optional.empty());
    }

    private void suchbareMetadatenPruefen() throws Exception {
        for (String begriff : List.of("Tür", "Müller", "Grün")) {
            assertThat(suchen(begriff, false)).as(begriff).extracting(Suchtreffer::id).containsExactly(id);
        }
    }

    /** Eigener Thread ohne Anfrage-Kontext, wie im {@link SucheLeistungTest}. */
    private List<Suchtreffer> suchen(String begriff, boolean mitDateiname) throws Exception {
        Suchanfrage anfrage = new Suchanfrage(begriff, null, null, null, null, null, null, null, List.of(lauf),
                null, null, null, null, 0, Suchanfrage.GROESSE_STANDARD);
        Sichtregel regel = Sichtregel.fuer(new Benutzer("fabian", Rolle.INHABER));
        ExecutorService worker = Executors.newSingleThreadExecutor();
        try {
            return worker.submit(() -> kontext.mit(new MandantCode(MANDANT),
                    () -> QuarkusTransaction.requiringNew().call(() -> suche.suchen(anfrage, regel, mitDateiname))))
                    .get(30, TimeUnit.SECONDS).treffer();
        } finally {
            worker.shutdown();
        }
    }
}
