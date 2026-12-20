package ch.urinet.archiv.gemeinsam.adapter.in.rest;

import ch.urinet.archiv.gemeinsam.domain.ZuVieleAnfragen;
import ch.urinet.archiv.sicherheit.domain.ApiToken;
import io.micrometer.core.instrument.MeterRegistry;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.security.SecureRandom;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
@Tag("start-2")
@TestProfile(AnfragelimitHttpTest.Grenzen.class)
class AnfragelimitHttpTest {

    public static class Grenzen implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("archiv.api-token.grenzen.pro-sekunde", "0.001",
                    "archiv.api-token.grenzen.spitze", "1");
        }
    }

    @Inject
    MeterRegistry registry;

    @Test
    void startreihenUndSchluesselpruefung() {
        var reihen = registry.find("archiv.anfragelimit.abgelehnt").counters();
        Set<String> gruende = Stream.concat(Stream.of(ZuVieleAnfragen.Grund.values()).map(Enum::name),
                Stream.of("UEBERLASTET", "PLATZMANGEL", "BUDGET")).collect(Collectors.toSet());
        assertThat(reihen).hasSize(gruende.size());
        assertThat(reihen).allSatisfy(zaehler -> {
            assertThat(zaehler.count()).isZero();
            assertThat(zaehler.getId().getTags()).hasSize(1);
            assertThat(zaehler.getId().getTag("grund")).isIn(gruende);
        });
        assertThat(registry.get("archiv.verweigerung.nicht.protokolliert").counter().count()).isZero();
        assertThat(registry.get("archiv.schluessel.pruefung.unbekannt").counter().count()).isZero();
        assertThat(registry.get("archiv.oeffentlicher_chat.nutzung_schreibfehler").counter().count()).isZero();
        var webseite = registry.get("archiv.webseite.grenze.abgelehnt").counters();
        assertThat(webseite).hasSize(3).allSatisfy(zaehler -> {
            assertThat(zaehler.count()).isZero();
            assertThat(zaehler.getId().getTags()).hasSize(1);
            assertThat(zaehler.getId().getTag("grund")).isIn("ANFRAGEN", "SUCHE", "UPLOADS");
        });
        String metriken = given().when().get("/q/metrics").then().statusCode(200).extract().asString();
        assertThat(metriken).contains("archiv_anfragelimit_abgelehnt_total",
                "archiv_verweigerung_nicht_protokolliert_total", "archiv_webseite_grenze_abgelehnt_total",
                "archiv_schluessel_pruefung_unbekannt_total",
                "archiv_oeffentlicher_chat_nutzung_schreibfehler_total");

        SecureRandom zufall = new SecureRandom();
        given().auth().oauth2(ApiToken.neu(zufall).text())
                .when().get("/api/v1/dokumente").then().statusCode(401);
        var zaehler = registry.get("archiv.anfragelimit.abgelehnt").tag("grund", "SCHLUESSELPRUEFUNG").counter();
        double vorher = zaehler.count();
        var antwort = given().auth().oauth2(ApiToken.neu(zufall).text())
                .when().get("/api/v1/dokumente");
        assertThat(antwort.statusCode()).isEqualTo(429);
        assertThat(antwort.jsonPath().getString("grund")).isEqualTo("SCHLUESSELPRUEFUNG");
        assertThat(zaehler.count()).isEqualTo(vorher + 1);
    }
}
