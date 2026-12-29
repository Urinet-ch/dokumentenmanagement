package ch.urinet.archiv.verarbeitung.adapter.out.persistence;

import ch.urinet.archiv.ablage.domain.Stufe;
import ch.urinet.archiv.ablage.domain.Versionsseite;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.PrueflaufRegister.Abweichung;
import ch.urinet.archiv.verarbeitung.application.PrueflaufRegister.Art;
import ch.urinet.archiv.verarbeitung.application.PrueflaufRegister.Fortsetzung;
import ch.urinet.archiv.verarbeitung.application.PrueflaufRegister.Lauf;
import ch.urinet.archiv.verarbeitung.application.PrueflaufRegister.Phase;
import ch.urinet.archiv.verarbeitung.application.PrueflaufRegister.Zaehler;
import ch.urinet.archiv.verarbeitung.application.PrueflaufManuell;
import ch.urinet.archiv.verarbeitung.application.PrueflaufStarten;
import ch.urinet.archiv.verarbeitung.AuftragTestHilfe;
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
import java.sql.SQLException;
import java.time.YearMonth;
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

/**
 * Marke des Prüflaufs im Register (Review PR #97): Eine Marke ohne Versions-ID (ältere Zeile, {@code marke_version}
 * leer) kommt ohne Versions-ID zurück, eine mit Versions-ID unverändert; jeder Mandant sieht nur seine Läufe.
 */
@QuarkusTest
class JdbcPrueflaufRegisterTest {

    private static final MandantCode URINET = new MandantCode("urinet");
    private static final MandantCode ZWEITER = new MandantCode("vhf-gsk");
    private static final String SCHLUESSEL = "archiv/2026/" + UUID.randomUUID() + "/1-original.pdf";

    @Inject
    JdbcPrueflaufRegister register;

    @Inject
    PrueflaufManuell manuell;

    @Inject
    PrueflaufStarten starten;

    @Inject
    AuftragTestHilfe hilfe;

    @Inject
    MandantKontext kontext;

    @Inject
    MandantProvisionierung provisionierung;

    @Inject
    Instance<AgroalDataSource> datenbank;

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    @AfterEach
    void workerSchliessen() {
        worker.shutdown();
    }

    @Test
    void markeOhneUndMitVersionsIdHinUndZurueck() throws SQLException {
        mandantenSicherstellen();
        UUID id = im(URINET, () -> register.anlegen(Optional.empty(), Stufe.A)).orElseThrow();

        Versionsseite.Marke ohne = new Versionsseite.Marke(SCHLUESSEL, Optional.empty());
        assertThat(im(URINET, () -> register.fortschreiben(id, 1, new Fortsetzung(Phase.ARCHIV_VERSIONEN,
                Optional.empty(), Optional.of(ohne)), Zaehler.NULL, List.of()))).isTrue();
        assertThat(im(URINET, () -> register.laden(id)).map(Lauf::stand).flatMap(Fortsetzung::marke)).contains(ohne);

        Versionsseite.Marke mit = new Versionsseite.Marke(SCHLUESSEL, "v1");
        assertThat(im(URINET, () -> register.fortschreiben(id, 2, new Fortsetzung(Phase.ARCHIV_VERSIONEN,
                Optional.empty(), Optional.of(mit)), Zaehler.NULL, List.of()))).isTrue();
        assertThat(im(URINET, () -> register.laden(id)).map(Lauf::stand).flatMap(Fortsetzung::marke)).contains(mit);

        assertThat(im(ZWEITER, () -> register.laden(id))).isEmpty();
    }

    @Test
    @org.junit.jupiter.api.Tag("req-15.5")
    void speichertNeueManifestabweichungen() throws SQLException {
        if (!vorhanden(URINET)) {
            provisionierung.anlegen(URINET.wert(), null, null);
        }
        UUID id = im(URINET, () -> register.anlegen(Optional.empty(), Stufe.A)).orElseThrow();
        List<Abweichung> abweichungen = List.of(
                new Abweichung(Art.MANIFEST_EINTRAG_OHNE_BESTAND, Optional.empty(),
                        "manifest/2001-01-01", Optional.empty()),
                new Abweichung(Art.MANIFEST_BESTAND_PRUEFSUMME, Optional.empty(),
                        "manifest/2001-01-02", Optional.empty()),
                new Abweichung(Art.MANIFEST_ABLAGEORT_UNGUELTIG, Optional.empty(),
                        "eingang/2001/datei.pdf", Optional.empty()),
                new Abweichung(Art.MANIFEST_FENSTER_UNVOLLSTAENDIG, Optional.empty(),
                        "manifest/2001-01-03", Optional.empty()),
                new Abweichung(Art.MANIFEST_FEHLT, Optional.empty(), "manifest/2001-01-04", Optional.empty()));

        assertThat(im(URINET, () -> register.fortschreiben(id, 1,
                Fortsetzung.beginn(Phase.MANIFEST_VERSIONEN),
                new Zaehler(0, 0, 0, 0, 0, abweichungen.size()), abweichungen))).isTrue();
        assertThat(im(URINET, () -> register.abweichungen(id, abweichungen.size())))
                .containsExactlyElementsOf(abweichungen);
    }

    @Test
    void speichertNachLaufabschlussKeineWeiterenAbweichungen() throws SQLException {
        if (!vorhanden(URINET)) {
            provisionierung.anlegen(URINET.wert(), null, null);
        }
        UUID id = im(URINET, () -> register.anlegen(Optional.empty(), Stufe.A)).orElseThrow();
        Abweichung erste = new Abweichung(Art.PRUEFSUMME, Optional.empty(), SCHLUESSEL, Optional.empty());
        Abweichung nachAbschluss = new Abweichung(Art.VERSION_FEHLT, Optional.empty(), SCHLUESSEL,
                Optional.empty());

        assertThat(im(URINET, () -> register.fortschreiben(id, 1, Fortsetzung.beginn(Phase.ABGESCHLOSSEN),
                new Zaehler(0, 0, 0, 0, 0, 1), List.of(erste)))).isTrue();
        assertThat(im(URINET, () -> register.fortschreiben(id, 2, Fortsetzung.beginn(Phase.ABGESCHLOSSEN),
                new Zaehler(0, 0, 0, 0, 0, 1), List.of(nachAbschluss)))).isFalse();
        assertThat(im(URINET, () -> register.laden(id)).orElseThrow().zaehler().abweichungen()).isEqualTo(1);
        assertThat(im(URINET, () -> register.abweichungen(id, 10))).containsExactly(erste);
    }

    @Test
    void manuellerLaufAendertDenZweitenMandantenNicht() throws Exception {
        mandantenSicherstellen();
        String vorher = prueflaufStand(ZWEITER);
        var ergebnis = worker.submit(() -> manuell.ausfuehren(URINET)).get(1, TimeUnit.MINUTES);

        assertThat(im(URINET, () -> register.laden(ergebnis.laufId())))
                .get().extracting(lauf -> lauf.stand().phase()).isEqualTo(Phase.ABGESCHLOSSEN);
        assertThat(im(ZWEITER, () -> register.laden(ergebnis.laufId()))).isEmpty();
        assertThat(prueflaufStand(ZWEITER)).isEqualTo(vorher);
    }

    @Test
    void manuellerPrueflaufKannMitVorhandenenLaufdatenWiederholtWerden() throws Exception {
        mandantenSicherstellen();
        String zweiterMandantVorher = prueflaufStand(ZWEITER);

        var erster = worker.submit(() -> manuell.ausfuehren(URINET)).get(1, TimeUnit.MINUTES);
        String ersterStand = prueflaufStand(URINET);
        var zweiter = worker.submit(() -> manuell.ausfuehren(URINET)).get(1, TimeUnit.MINUTES);

        assertThat(zweiter.laufId()).isNotEqualTo(erster.laufId());
        assertThat(im(URINET, () -> register.laden(erster.laufId())))
                .get().extracting(lauf -> lauf.stand().phase()).isEqualTo(Phase.ABGESCHLOSSEN);
        assertThat(im(URINET, () -> register.laden(zweiter.laufId())))
                .get().extracting(lauf -> lauf.stand().phase()).isEqualTo(Phase.ABGESCHLOSSEN);
        assertThat(prueflaufStand(URINET)).isNotEqualTo(ersterStand);
        assertThat(prueflaufStand(ZWEITER)).isEqualTo(zweiterMandantVorher);
    }

    @Test
    void liegengebliebenerHandlaufBlockiertWederHandlaufNochGeplantenLauf() throws Exception {
        hilfe.vorbereiten();
        UUID alt = im(URINET, () -> register.anlegen(Optional.empty(), Stufe.A)).orElseThrow();
        Lauf stand = im(URINET, () -> register.laden(alt)).orElseThrow();

        var manuellesErgebnis = worker.submit(() -> manuell.ausfuehren(URINET)).get(1, TimeUnit.MINUTES);
        assertThat(im(URINET, () -> register.laden(manuellesErgebnis.laufId())))
                .get().extracting(lauf -> lauf.stand().phase()).isEqualTo(Phase.ABGESCHLOSSEN);

        UUID geplant = worker.submit(() -> starten.starten(URINET, Optional.of(YearMonth.of(2098, 1))))
                .get(1, TimeUnit.MINUTES).orElseThrow();
        try {
            hilfe.abarbeiten();
            assertThat(im(URINET, () -> register.laden(geplant)))
                    .get().extracting(lauf -> lauf.stand().phase()).isEqualTo(Phase.ABGESCHLOSSEN);
            assertThat(im(URINET, () -> register.laden(alt))).contains(stand);
        } finally {
            try (Connection verbindung = datenbank.get().getConnection();
                 PreparedStatement loeschen = verbindung.prepareStatement(
                         "delete from public.auftrag where typ = 'PRUEFLAUF' and nutzlast->>'laufId' = ?")) {
                loeschen.setString(1, geplant.toString());
                loeschen.executeUpdate();
            }
        }
    }

    private String prueflaufStand(MandantCode code) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement("select "
                     + "(select coalesce(json_agg(p order by p.id)::text, '[]') from " + code.schema()
                     + ".prueflauf p), (select coalesce(json_agg(a order by a.id)::text, '[]') from "
                     + code.schema() + ".prueflauf_abweichung a)"); ResultSet zeile = abfrage.executeQuery()) {
            zeile.next();
            return zeile.getString(1) + zeile.getString(2);
        }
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

    private void mandantenSicherstellen() throws SQLException {
        for (MandantCode code : List.of(URINET, ZWEITER)) {
            if (!vorhanden(code)) {
                provisionierung.anlegen(code.wert(), null, null);
            }
        }
    }
}
