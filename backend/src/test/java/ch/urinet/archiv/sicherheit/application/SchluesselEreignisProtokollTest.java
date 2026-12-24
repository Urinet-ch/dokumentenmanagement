package ch.urinet.archiv.sicherheit.application;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.InMemoryZugriffProtokoll;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.protokoll.domain.ZugriffEintrag;
import ch.urinet.archiv.sicherheit.domain.ApiClient;
import ch.urinet.archiv.sicherheit.domain.ApiTokenScope;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class SchluesselEreignisProtokollTest {

    private static final ApiClient CLIENT = new ApiClient("abcdefgh1234", "urinet", "Probe", ApiTokenScope.IMPORT, true,
            Instant.parse("2026-12-01T00:00:00Z"), Optional.empty());
    private static final ApiClient ANDERER_CLIENT = new ApiClient("klmnopqrstuv", "anderer", "Andere Probe",
            ApiTokenScope.IMPORT, true, Instant.parse("2026-12-01T00:00:00Z"), Optional.empty());

    @Test
    void fehlpruefungenWerdenJeSchluesselUndGrundGedrosselt() {
        StellbareUhr uhr = new StellbareUhr();
        List<ZugriffEintrag> eintraege = new ArrayList<>();
        InMemoryZugriffProtokoll protokollAdapter = new InMemoryZugriffProtokoll(eintraege::add);
        SchluesselEreignisProtokoll protokoll = new SchluesselEreignisProtokoll(
                protokollAdapter, new SchluesselEreignisSchreiber(protokollAdapter),
                SchluesselEreignisProtokollTesthelfer.benutzerVerzeichnis(null, null), uhr);

        protokoll.pruefungFehlgeschlagen(CLIENT, SchluesselEreignisProtokoll.Pruefgrund.GEHEIMNIS_UNGUELTIG);
        protokoll.pruefungFehlgeschlagen(CLIENT, SchluesselEreignisProtokoll.Pruefgrund.GEHEIMNIS_UNGUELTIG);
        protokoll.pruefungFehlgeschlagen(CLIENT, SchluesselEreignisProtokoll.Pruefgrund.ABGELAUFEN);
        protokoll.pruefungFehlgeschlagen(ANDERER_CLIENT,
                SchluesselEreignisProtokoll.Pruefgrund.GEHEIMNIS_UNGUELTIG);

        assertThat(eintraege).hasSize(3).allSatisfy(e -> {
            assertThat(e.aktion()).isEqualTo(ProtokollAktion.SCHLUESSEL_PRUEFUNG_FEHLGESCHLAGEN);
        });
        assertThat(eintraege).extracting(e -> e.details().grund())
                .containsExactly("GEHEIMNIS_UNGUELTIG", "ABGELAUFEN", "GEHEIMNIS_UNGUELTIG");
        assertThat(eintraege).extracting(e -> e.details().tokenId())
                .containsExactly(CLIENT.id(), CLIENT.id(), ANDERER_CLIENT.id());
        assertThat(protokollAdapter.eintraege()).extracting(e -> e.mandant())
                .containsExactly(Optional.of(new MandantCode(CLIENT.mandant())),
                        Optional.of(new MandantCode(CLIENT.mandant())),
                        Optional.of(new MandantCode(ANDERER_CLIENT.mandant())));

        uhr.vorruecken(SchluesselEreignisProtokoll.DROSSEL);
        protokoll.pruefungFehlgeschlagen(CLIENT, SchluesselEreignisProtokoll.Pruefgrund.GEHEIMNIS_UNGUELTIG);

        assertThat(eintraege).hasSize(4);
    }

    @Test
    void fehlerBeimProtokollierenLaesstDieAblehnungUnberuehrt() {
        InMemoryZugriffProtokoll nichtVerfuegbar = new InMemoryZugriffProtokoll(eintrag -> {
            throw new IllegalStateException("Fehlerinhalt darf nicht nach aussen gelangen");
        });
        SchluesselEreignisProtokoll protokoll = new SchluesselEreignisProtokoll(nichtVerfuegbar,
                new SchluesselEreignisSchreiber(nichtVerfuegbar),
                SchluesselEreignisProtokollTesthelfer.benutzerVerzeichnis(null, null), new StellbareUhr());

        assertThatCode(() -> protokoll.pruefungFehlgeschlagen(CLIENT,
                SchluesselEreignisProtokoll.Pruefgrund.GEHEIMNIS_UNGUELTIG)).doesNotThrowAnyException();
    }

    @Test
    void leseTokenEreignisEnthaeltHalterAblaufUndAusstellendenBenutzer() {
        Instant ablauf = Instant.parse("2027-01-01T00:00:00Z");
        ApiClient client = new ApiClient("abcdefgh1234", "urinet", "Probe", ApiTokenScope.LESEN, true,
                Instant.parse("2026-12-01T00:00:00Z"), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.of(ablauf), false, Optional.of("123e4567-e89b-12d3-a456-426614174000"));
        InMemoryZugriffProtokoll adapter = new InMemoryZugriffProtokoll(eintrag -> { });
        SchluesselEreignisProtokoll protokoll = new SchluesselEreignisProtokoll(
                adapter, new SchluesselEreignisSchreiber(adapter),
                SchluesselEreignisProtokollTesthelfer.benutzerVerzeichnis(
                        "123e4567-e89b-12d3-a456-426614174000", "Inhaber Beispiel"), new StellbareUhr());
        protokoll.erfassen(client, ProtokollAktion.SCHLUESSEL_ANLEGEN, Optional.of("system:kommando"));
        assertThat(adapter.eintraege()).singleElement().satisfies(e -> {
            assertThat(e.mandant()).contains(new MandantCode("urinet"));
            assertThat(e.eintrag().benutzer()).contains("system:kommando");
            assertThat(e.eintrag().details().tokenId()).isEqualTo(client.id());
            assertThat(e.eintrag().details().tokenAusstellung().halter()).isEqualTo("Inhaber Beispiel");
            assertThat(e.eintrag().details().tokenAusstellung().gueltigBis()).isEqualTo(ablauf);
        });
    }

    @Test
    void anlegenAendernUndWiderrufErfassenDieQuelladresse() {
        InMemoryZugriffProtokoll adapter = new InMemoryZugriffProtokoll(eintrag -> { });
        SchluesselEreignisProtokoll protokoll = new SchluesselEreignisProtokoll(
                adapter, new SchluesselEreignisSchreiber(adapter),
                SchluesselEreignisProtokollTesthelfer.benutzerVerzeichnis(null, null), new StellbareUhr(),
                () -> Optional.of("192.0.2.1"));
        protokoll.erfassen(CLIENT, ProtokollAktion.SCHLUESSEL_ANLEGEN, Optional.of("benutzer-synthetisch"));
        protokoll.erfassen(new MandantCode("urinet"), CLIENT.id(), ProtokollAktion.SCHLUESSEL_AENDERN,
                Optional.of("benutzer-synthetisch"));
        protokoll.erfassen(new MandantCode("urinet"), CLIENT.id(), ProtokollAktion.SCHLUESSEL_WIDERRUF,
                Optional.of("benutzer-synthetisch"));
        assertThat(adapter.eintraege()).hasSize(3).allSatisfy(e ->
                assertThat(e.eintrag().ip()).get().extracting("text").isEqualTo("192.0.2.1"));
    }

    private static final class StellbareUhr extends Clock {
        private Instant jetzt = Instant.parse("2026-12-09T12:00:00Z");

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Instant instant() {
            return jetzt;
        }

        void vorruecken(Duration dauer) {
            jetzt = jetzt.plus(dauer);
        }
    }
}
