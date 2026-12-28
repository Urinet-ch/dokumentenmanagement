package ch.urinet.archiv.protokoll;

import ch.urinet.archiv.protokoll.application.ProtokollEinsicht;
import ch.urinet.archiv.protokoll.application.ProtokollAbfrage;
import ch.urinet.archiv.protokoll.domain.IpAdresse;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.protokoll.domain.ProtokollFilter;
import ch.urinet.archiv.protokoll.domain.ProtokollZeile;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProtokollEinsichtTest {

    @Test
    void haeltAuchLeereErgebnisseMitFilterartenFest() {
        var protokoll = new InMemoryZugriffProtokoll(e -> { });
        var service = new ProtokollEinsicht(abfrage(), null, protokoll);
        var filter = new ProtokollFilter(Optional.of(Instant.parse("2026-01-01T00:00:00Z")), Optional.empty(),
                Optional.of("synthetische-kennung"), Optional.of(UUID.randomUUID()),
                Optional.of(ProtokollAktion.VERWEIGERT), 4, 10);

        var ip = IpAdresse.aus("192.0.2.1");
        assertThat(service.suchen(filter, "synthetischer-akteur", Optional.of("TREUHAENDER"), ip).gesamt()).isZero();
        assertThat(protokoll.eintraege()).singleElement().satisfies(e -> {
            assertThat(e.eintrag().benutzer()).contains("synthetischer-akteur");
            assertThat(e.eintrag().rolle()).contains("TREUHAENDER");
            assertThat(e.eintrag().aktion()).isEqualTo(ProtokollAktion.PROTOKOLL_EINSICHT);
            assertThat(e.eintrag().dokumentId()).isEmpty();
            assertThat(e.eintrag().ip()).isEqualTo(ip);
            var details = e.eintrag().details().protokollEinsicht();
            assertThat(details.von()).isTrue();
            assertThat(details.bis()).isFalse();
            assertThat(details.benutzer()).isTrue();
            assertThat(details.dokument()).isTrue();
            assertThat(details.aktion()).isTrue();
            assertThat(details.seite()).isEqualTo(4);
            assertThat(details.treffer()).isZero();
        });
    }

    @Test
    void protokollfehlerVerhindertDieAntwort() {
        var protokoll = new InMemoryZugriffProtokoll(e -> { throw new IllegalStateException("Protokollfehler"); });
        var service = new ProtokollEinsicht(abfrage(), null, protokoll);
        var filter = new ProtokollFilter(Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), 0, 10);

        assertThatThrownBy(() -> service.suchen(filter, "synthetischer-akteur", Optional.empty(), Optional.empty()))
                .isInstanceOf(IllegalStateException.class).hasMessage("Protokollfehler");
    }

    private static ProtokollAbfrage abfrage() {
        return new ProtokollAbfrage() {
            @Override
            public ProtokollZeile.Seite suchen(ProtokollFilter filter) {
                return new ProtokollZeile.Seite(List.of(), 0);
            }

            @Override
            public List<ProtokollZeile> auskunft(String benutzer) {
                return List.of();
            }
        };
    }
}
