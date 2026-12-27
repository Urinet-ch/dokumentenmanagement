package ch.urinet.archiv.ki.adapter.in.start;

import ch.urinet.archiv.ki.application.oeffentlich.OeffentlicheGrenzen;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.application.WebseitenMandanten;
import io.agroal.api.AgroalDataSource;
import io.quarkus.arc.InjectableInstance;
import io.quarkus.runtime.StartupEvent;
import io.quarkus.test.TestTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Startprüfung der Plätze (SR-B1-Z7) gegen das echte Register; alle Zeilen fallen mit der Transaktion weg. */
@QuarkusTest
class OeffentlicheChatPlaetzePruefungTest {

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
    @TestTransaction
    void zuVieleMandantenBrechenDenStartDerApiAb() throws SQLException {
        mandant("probe-platz-a", true);
        schluessel("a1", "probe-platz-a", "webseite-lesen", true, null);
        int anzahl = mandanten.get().mitLeseSchluessel(Instant.now()).size();
        var pruefung = new OeffentlicheChatPlaetzePruefung();
        var knapp = new OeffentlicheGrenzen(20, 600, 1, 3, Math.max(3, anzahl * 3));
        var genug = new OeffentlicheGrenzen(20, 600, 1, 3, anzahl * 3 + 1);

        assertThatThrownBy(() -> pruefung.beimStart(new StartupEvent(), "api,worker", datenquelle, mandanten, knapp))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("gleichzeitig-gesamt")
                .hasMessageNotContaining("probe-platz-a");
        assertThatCode(() -> pruefung.beimStart(new StartupEvent(), "api", datenquelle, mandanten, genug))
                .doesNotThrowAnyException();
        assertThatCode(() -> pruefung.beimStart(new StartupEvent(), "worker", datenquelle, mandanten, knapp))
                .as("der Worker beantwortet keine öffentlichen Fragen").doesNotThrowAnyException();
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
