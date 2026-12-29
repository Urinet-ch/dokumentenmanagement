package ch.urinet.archiv.benutzer;

import ch.urinet.archiv.benutzer.application.BenutzerAktivitaet;
import ch.urinet.archiv.benutzer.application.BenutzerEinladungSpeicher;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/** Die Sammelabfrage der Benutzerliste liefert dieselben Werte wie die Einzelabfrage. */
@QuarkusTest
class JdbcBenutzerAktivitaetTest {

    private static final MandantCode URINET = new MandantCode("urinet");
    private static final Instant EINLADUNG = Instant.parse("2026-01-01T10:00:00Z");

    @Inject BenutzerAktivitaet aktivitaet;
    @Inject BenutzerEinladungSpeicher einladungen;
    @Inject MandantKontext kontext;
    @Inject MandantProvisionierung provisionierung;
    @Inject AgroalDataSource datenquelle;

    @Test
    void sammelabfrageLiefertDieselbenWerteWieDieEinzelabfrage() throws Exception {
        try (Connection verbindung = datenquelle.getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select 1 from public.mandant where code = 'urinet'");
             var zeile = abfrage.executeQuery()) {
            if (!zeile.next()) {
                provisionierung.anlegen(URINET.wert(), null, null);
            }
        }
        String eingeladen = UUID.randomUUID().toString();
        String aktiv = UUID.randomUUID().toString();
        String unbekannt = UUID.randomUUID().toString();
        try (var thread = Executors.newSingleThreadExecutor()) {
            thread.submit(() -> kontext.mit(URINET, () -> {
                // Das Protokoll lässt kein Löschen zu; die Testzeilen verschwinden mit dem Zurückrollen
                QuarkusTransaction.begin();
                try {
                    einladungen.speichern(eingeladen, EINLADUNG, Duration.ofDays(2));
                    protokollieren(EINLADUNG, aktiv, "BENUTZER_AENDERN", eingeladen, "ANLEGEN");
                    protokollieren(EINLADUNG.plusSeconds(60), aktiv, "ANZEIGEN", null, null);

                    var gemeinsam = aktivitaet.lesen(List.of(eingeladen, aktiv, unbekannt, aktiv));

                    assertThat(gemeinsam).isEqualTo(Map.of(
                            eingeladen, new BenutzerAktivitaet.Angaben(EINLADUNG, EINLADUNG.plus(Duration.ofDays(2)),
                                    null),
                            aktiv, new BenutzerAktivitaet.Angaben(null, null,
                                    new BenutzerAktivitaet.LetzteAktion(EINLADUNG.plusSeconds(60), "ANZEIGEN")),
                            unbekannt, new BenutzerAktivitaet.Angaben(null, null, null)));
                    gemeinsam.forEach((id, angaben) -> assertThat(angaben).isEqualTo(aktivitaet.lesen(id)));
                } finally {
                    QuarkusTransaction.rollback();
                }
            })).get(30, TimeUnit.SECONDS);
        }
    }

    private void protokollieren(Instant zeit, String benutzer, String aktion, String ziel, String vorgang) {
        try (Connection verbindung = datenquelle.getConnection();
             PreparedStatement einfuegen = verbindung.prepareStatement("insert into " + URINET.schema()
                     + ".zugriff_protokoll (zeit, benutzer, aktion, details) values (?, ?, ?, "
                     + "case when cast(? as text) is null then null else jsonb_build_object("
                     + "'phase', 'ABGESCHLOSSEN', 'ziel', cast(? as text), 'vorgang', cast(? as text)) end)")) {
            einfuegen.setObject(1, zeit.atOffset(ZoneOffset.UTC));
            einfuegen.setString(2, benutzer);
            einfuegen.setString(3, aktion);
            einfuegen.setString(4, ziel);
            einfuegen.setString(5, ziel);
            einfuegen.setString(6, vorgang);
            einfuegen.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Testzeile nicht geschrieben", e);
        }
    }
}
