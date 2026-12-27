package ch.urinet.archiv.ki.adapter.in.job;

import ch.urinet.archiv.gemeinsam.application.SchemasBereit;
import ch.urinet.archiv.ki.adapter.out.kennzahlen.MicrometerOeffentlicheChatPlaetze;
import ch.urinet.archiv.ki.application.oeffentlich.OeffentlicheGrenzen;
import ch.urinet.archiv.ki.application.oeffentlich.OeffentlicheGrenzen.Lage;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.application.WebseitenMandanten;
import io.agroal.api.AgroalDataSource;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.quarkus.arc.InjectableInstance;
import io.quarkus.test.TestTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/** Aufteilung der Plätze (SR-B1-Z7) gegen das echte Register; alle Zeilen fallen mit der Transaktion weg. */
@QuarkusTest
class OeffentlicheChatPlaetzeTaktTest {

    private static final Instant JETZT = Instant.parse("2071-03-01T10:00:00Z");

    @Inject InjectableInstance<AgroalDataSource> datenquelle;
    @Inject Instance<WebseitenMandanten> mandanten;

    @Test
    @TestTransaction
    void zaehltNurAktiveMandantenMitGueltigemLeseSchluessel() throws SQLException {
        mandant("probe-platz-a", true);
        schluessel("a1", "probe-platz-a", "webseite-lesen", true, null);
        schluessel("a2", "probe-platz-a", "webseite-lesen", true, "2071-04-01T00:00:00Z");
        mandant("probe-platz-b", true);
        schluessel("b1", "probe-platz-b", "webseite-erfassung", true, null);
        schluessel("b2", "probe-platz-b", "webseite-lesen", false, null);
        schluessel("b3", "probe-platz-b", "webseite-lesen", true, "2071-03-01T10:00:00Z");
        mandant("probe-platz-c", false);
        schluessel("c1", "probe-platz-c", "webseite-lesen", true, null);

        assertThat(mandanten.get().mitLeseSchluessel(JETZT)).contains(new MandantCode("probe-platz-a"))
                .doesNotContain(new MandantCode("probe-platz-b"), new MandantCode("probe-platz-c"));
    }

    @Test
    void ausgelieferteWerteReichenFuerZweiMandantenUndKuerzenAbDemDritten() throws IOException {
        var werte = new Properties();
        try (var eingabe = Files.newBufferedReader(Path.of("src/main/resources/application.properties"))) {
            werte.load(eingabe);
        }
        var grenzen = grenzen(zahl(werte, "gleichzeitig-je-mandant"), zahl(werte, "gleichzeitig-gesamt"));

        assertThat(grenzen.aufteilen(codes(2))).isEqualTo(Lage.VOLL);
        assertThat(grenzen.aufteilen(codes(3))).isEqualTo(Lage.GEKUERZT);
    }

    @Test
    @TestTransaction
    void startGelingtMitJederZahlMandantenUndDerTaktUebernimmtNeue() throws SQLException {
        int vorhanden = mandanten.get().mitLeseSchluessel(Instant.now()).size();
        var grenzen = grenzen(3, 3 * (vorhanden + 1));
        var takt = new OeffentlicheChatPlaetzeTakt(grenzen, mandanten, datenquelle, "api,worker");

        takt.start(new SchemasBereit());
        assertThat(grenzen.lage()).isEqualTo(Lage.VOLL);

        mandant("probe-platz-a", true);
        schluessel("a1", "probe-platz-a", "webseite-lesen", true, null);
        takt.takt();
        assertThat(grenzen.lage()).as("im Betrieb dazugekommen").isEqualTo(Lage.GEKUERZT);

        var zuKlein = grenzen(1, 1);
        assertThatCode(() -> new OeffentlicheChatPlaetzeTakt(zuKlein, mandanten, datenquelle, "api")
                .start(new SchemasBereit())).doesNotThrowAnyException();
        assertThat(zuKlein.lage()).isEqualTo(Lage.ZU_VIELE_MANDANTEN);

        var worker = grenzen(1, 1);
        new OeffentlicheChatPlaetzeTakt(worker, mandanten, datenquelle, "worker").start(new SchemasBereit());
        assertThat(worker.lage()).as("der Worker beantwortet keine öffentlichen Fragen").isEqualTo(Lage.VOLL);
    }

    @Test
    void einLesefehlerLaesstDieLetzteAufteilungStehenUndBrichtDenStartNichtAb() {
        var grenzen = grenzen(3, 8);
        grenzen.aufteilen(codes(3));

        assertThatCode(() -> new OeffentlicheChatPlaetzeTakt(grenzen, null, datenquelle, "api")
                .start(new SchemasBereit())).doesNotThrowAnyException();

        assertThat(grenzen.lage()).isEqualTo(Lage.GEKUERZT);
    }

    @Test
    void kennzahlZeigtDieLage() {
        var registry = new SimpleMeterRegistry();
        var grenzen = grenzen(3, 8);
        new MicrometerOeffentlicheChatPlaetze(registry, grenzen);
        var gauge = registry.get("archiv.oeffentlicher_chat.plaetze_lage").gauge();

        assertThat(gauge.value()).isZero();
        grenzen.aufteilen(codes(3));
        assertThat(gauge.value()).isEqualTo(1);
        grenzen.aufteilen(codes(8));
        assertThat(gauge.value()).isEqualTo(2);
    }

    private static OeffentlicheGrenzen grenzen(int jeMandant, int gesamt) {
        return new OeffentlicheGrenzen(20, 600, 1, jeMandant, gesamt);
    }

    private static int zahl(Properties werte, String name) {
        return Integer.parseInt(werte.getProperty("archiv.webseite.chat." + name));
    }

    private static Set<MandantCode> codes(int anzahl) {
        return IntStream.range(0, anzahl).mapToObj(i -> new MandantCode("probe-" + i)).collect(Collectors.toSet());
    }

    private void mandant(String code, boolean aktiv) throws SQLException {
        ausfuehren("insert into public.mandant (code, name, schema_name, bucket, aktiv) values ('" + code + "', 'Probe', 'm_"
                + code.replace('-', '_') + "', '" + code + "', " + aktiv + ")");
    }

    private void schluessel(String id, String mandant, String scope, boolean aktiv, String gueltigBis) throws SQLException {
        ausfuehren("insert into public.api_client (id, mandant, name, scope, geheimnis_hash, aktiv, erstellt, webseite, "
                + "hoechste_stufe, gueltig_bis) values ('probeplatz" + id + "', '" + mandant + "', 'probe', '" + scope
                + "', 'x', " + aktiv + ", now(), 'probe', '" + ("webseite-lesen".equals(scope) ? "oeffentlich" : "vorstand")
                + "', " + (gueltigBis == null ? "null" : "'" + gueltigBis + "'") + ")");
    }

    private void ausfuehren(String sql) throws SQLException {
        try (Connection verbindung = datenquelle.get().getConnection(); Statement befehl = verbindung.createStatement()) {
            befehl.execute(sql);
        }
    }
}
