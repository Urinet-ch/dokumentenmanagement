package ch.urinet.archiv.ablage.adapter.out.s3;

import ch.urinet.archiv.ablage.adapter.out.AblageEinstellungen;
import ch.urinet.archiv.ablage.domain.Sperrmodus;
import ch.urinet.archiv.ablage.domain.Stufenregel;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherung.application.RestoreBucketNochGesperrt;
import ch.urinet.archiv.sicherung.application.WiederherstellungsZielKeinZugriff;
import ch.urinet.archiv.sicherung.application.WiederherstellungsZielNichtGeeignet;
import com.github.tomakehurst.wiremock.WireMockServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

import java.net.InetAddress;
import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProbeBucketBereinigungTest {
    private static final MandantCode MANDANT = new MandantCode("probe");
    private static final String BUCKET = "/" + MANDANT.bucket(Stufenregel.PRAEFIX_STUFE_P);
    private WireMockServer server;
    private S3Client s3;

    @BeforeEach
    void starten() {
        server = new WireMockServer(options().dynamicPort().bindAddress(InetAddress.getLoopbackAddress().getHostAddress()));
        server.start();
        s3 = S3Client.builder().endpointOverride(URI.create(server.baseUrl())).region(Region.US_EAST_1)
                .forcePathStyle(true)
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("id", "test")))
                .httpClientBuilder(UrlConnectionHttpClient.builder())
                .overrideConfiguration(o -> o.addExecutionInterceptor(new BypassVerbot())
                        .retryStrategy(r -> r.maxAttempts(1))).build();
        versionen("<IsTruncated>false</IsTruncated>");
    }

    @AfterEach
    void stoppen() {
        s3.close();
        server.stop();
    }

    @Test
    void leerErfordertKeineLoeschung() {
        ziel("P", Stufenregel.PRAEFIX_STUFE_P).probeBereinigen(MANDANT);
        server.verify(0, deleteRequestedFor(urlMatching(".*")));
    }

    @Test
    void bereinigtSeitenweiseAbgelaufeneVersionenUndLoeschmarkenOhneBypass() {
        versionen("<IsTruncated>true</IsTruncated><NextKeyMarker>a</NextKeyMarker>"
                + "<NextVersionIdMarker>v1</NextVersionIdMarker>"
                + "<Version><Key>a</Key><VersionId>v1</VersionId></Version>"
                + "<DeleteMarker><Key>a</Key><VersionId>m1</VersionId></DeleteMarker>");
        server.stubFor(get(urlPathEqualTo(BUCKET)).withQueryParam("key-marker", equalTo("a"))
                .withQueryParam("version-id-marker", equalTo("v1"))
                .willReturn(xml("<ListVersionsResult><IsTruncated>false</IsTruncated>"
                        + "<Version><Key>b</Key><VersionId>v2</VersionId></Version></ListVersionsResult>")));
        objektSperre("a", "2000-01-01T00:00:00Z", "OFF");
        objektSperre("b", "2000-01-01T00:00:00Z", "OFF");
        server.stubFor(delete(urlPathMatching(BUCKET + "/.*")).willReturn(aResponse().withStatus(204)));
        S3Wiederherstellung ziel = ziel("P", Stufenregel.PRAEFIX_STUFE_P);

        ziel.probeBereinigen(MANDANT);

        for (String[] objekt : new String[][] {{"a", "v1"}, {"a", "m1"}, {"b", "v2"}}) {
            server.verify(1, deleteRequestedFor(urlPathEqualTo(BUCKET + "/" + objekt[0]))
                    .withQueryParam("versionId", equalTo(objekt[1])).withHeader(BypassVerbot.HEADER, absent()));
        }
        server.verify(3, deleteRequestedFor(urlMatching(".*")));
        versionen("<IsTruncated>false</IsTruncated>");
        server.stubFor(head(urlPathEqualTo(BUCKET)).willReturn(aResponse().withStatus(200)));
        server.stubFor(get(urlPathEqualTo(BUCKET)).withQueryParam("versioning", matching(".*"))
                .willReturn(xml("<VersioningConfiguration><Status>Enabled</Status></VersioningConfiguration>")));
        server.stubFor(get(urlPathEqualTo(BUCKET)).withQueryParam("object-lock", matching(".*"))
                .willReturn(xml("<ObjectLockConfiguration><ObjectLockEnabled>Enabled</ObjectLockEnabled>"
                        + "</ObjectLockConfiguration>")));
        assertThat(ziel.leer(MANDANT)).isTrue();
    }

    @Test
    void meldetAnzahlUndSpaetesteSperreOhneGesperrteVersionenZuLoeschen() {
        versionen("<IsTruncated>false</IsTruncated>"
                + "<Version><Key>a</Key><VersionId>v1</VersionId></Version>"
                + "<Version><Key>b</Key><VersionId>v2</VersionId></Version>");
        objektSperre("a", "2999-01-01T00:00:00Z", "OFF");
        objektSperre("b", "2999-01-02T00:00:00Z", "OFF");

        assertThatThrownBy(() -> ziel("P", Stufenregel.PRAEFIX_STUFE_P).probeBereinigen(MANDANT))
                .isInstanceOfSatisfying(RestoreBucketNochGesperrt.class, e -> {
                    assertThat(e.anzahl()).isEqualTo(2);
                    assertThat(e.bis()).isEqualTo(Instant.parse("2999-01-02T00:00:00Z"));
                });
        server.verify(0, deleteRequestedFor(urlMatching(".*")));
    }

    @Test
    void sicherheitsabstandHaeltBaldAuslaufendeSperreNochFest() {
        Instant bis = Instant.now().plus(Duration.ofMinutes(4)).truncatedTo(ChronoUnit.SECONDS);
        versionen("<IsTruncated>false</IsTruncated><Version><Key>a</Key><VersionId>v1</VersionId></Version>");
        objektSperre("a", bis.toString(), "OFF");

        assertThatThrownBy(() -> ziel("P", Stufenregel.PRAEFIX_STUFE_P).probeBereinigen(MANDANT))
                .isInstanceOfSatisfying(RestoreBucketNochGesperrt.class, e -> {
                    assertThat(e.anzahl()).isEqualTo(1);
                    assertThat(e.bis()).isEqualTo(bis);
                });
        server.verify(0, deleteRequestedFor(urlMatching(".*")));
    }

    @Test
    void bereinigtAbgelaufeneVersionUndBrichtBeiGesperrterVersionAb() {
        Instant gesperrtBis = Instant.parse("2999-01-02T00:00:00Z");
        versionen("<IsTruncated>false</IsTruncated>"
                + "<Version><Key>a</Key><VersionId>v1</VersionId></Version>"
                + "<Version><Key>b</Key><VersionId>v2</VersionId></Version>");
        objektSperre("a", "2000-01-01T00:00:00Z", "OFF");
        objektSperre("b", gesperrtBis.toString(), "OFF");
        server.stubFor(delete(urlPathEqualTo(BUCKET + "/a")).willReturn(aResponse().withStatus(204)));

        assertThatThrownBy(() -> ziel("P", Stufenregel.PRAEFIX_STUFE_P).probeBereinigen(MANDANT))
                .isInstanceOfSatisfying(RestoreBucketNochGesperrt.class, e -> {
                    assertThat(e.anzahl()).isEqualTo(1);
                    assertThat(e.bis()).isEqualTo(gesperrtBis);
                });
        server.verify(1, deleteRequestedFor(urlPathEqualTo(BUCKET + "/a"))
                .withQueryParam("versionId", equalTo("v1")).withHeader(BypassVerbot.HEADER, absent()));
        server.verify(0, deleteRequestedFor(urlPathEqualTo(BUCKET + "/b")));
    }

    @Test
    void legalHoldUndUnklareFortsetzungBrechenGeschlossenAb() {
        versionen("<IsTruncated>false</IsTruncated><Version><Key>a</Key><VersionId>v1</VersionId></Version>");
        objektSperre("a", "2000-01-01T00:00:00Z", "ON");
        assertThatThrownBy(() -> ziel("P", Stufenregel.PRAEFIX_STUFE_P).probeBereinigen(MANDANT))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("Legal Hold");
        server.verify(0, deleteRequestedFor(urlMatching(".*")));
        versionen("<IsTruncated>true</IsTruncated>");
        assertThatThrownBy(() -> ziel("P", Stufenregel.PRAEFIX_STUFE_P).probeBereinigen(MANDANT))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("Fortsetzung");
    }

    @Test
    void falscheStufeOderFalscherPraefixRufenS3NichtAuf() {
        assertThatThrownBy(() -> ziel("B", Stufenregel.PRAEFIX_STUFE_P).probeBereinigen(MANDANT))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> ziel("P", "test-").probeBereinigen(MANDANT))
                .isInstanceOf(IllegalStateException.class);
        assertThat(server.getAllServeEvents()).isEmpty();
    }

    @Test
    void fehlenderZugriffWirdBeiBereinigungUebersetzt() {
        server.stubFor(get(urlPathEqualTo(BUCKET)).withQueryParam("versions", matching(".*"))
                .willReturn(aResponse().withStatus(403)));
        assertThatThrownBy(() -> ziel("P", Stufenregel.PRAEFIX_STUFE_P).probeBereinigen(MANDANT))
                .isInstanceOf(WiederherstellungsZielKeinZugriff.class);
        server.verify(0, deleteRequestedFor(urlMatching(".*")));
    }

    @Test
    void fehlenderBucketIstAlsWiederherstellungszielNichtGeeignet() {
        server.stubFor(get(urlPathEqualTo(BUCKET)).withQueryParam("versions", matching(".*"))
                .willReturn(aResponse().withStatus(404).withHeader("Content-Type", "application/xml")
                        .withBody("<Error><Code>NoSuchBucket</Code></Error>")));

        assertThatThrownBy(() -> ziel("P", Stufenregel.PRAEFIX_STUFE_P).probeBereinigen(MANDANT))
                .isInstanceOf(WiederherstellungsZielNichtGeeignet.class)
                .hasMessageContaining(MANDANT.wert())
                .hasMessageNotContaining(MANDANT.bucket(Stufenregel.PRAEFIX_STUFE_P));
        server.verify(0, deleteRequestedFor(urlMatching(".*")));
    }

    @Test
    void fehlenderZugriffAufSperreOderLoeschungWirdUebersetzt() {
        versionen("<IsTruncated>false</IsTruncated><Version><Key>a</Key><VersionId>v1</VersionId></Version>");
        objektSperre("a", "2000-01-01T00:00:00Z", "OFF");
        server.stubFor(get(urlPathEqualTo(BUCKET + "/a")).withQueryParam("retention", matching(".*"))
                .willReturn(aResponse().withStatus(403)));
        assertThatThrownBy(() -> ziel("P", Stufenregel.PRAEFIX_STUFE_P).probeBereinigen(MANDANT))
                .isInstanceOf(WiederherstellungsZielKeinZugriff.class);
        server.verify(0, deleteRequestedFor(urlMatching(".*")));
        objektSperre("a", "2000-01-01T00:00:00Z", "OFF");
        server.stubFor(get(urlPathEqualTo(BUCKET + "/a")).withQueryParam("legal-hold", matching(".*"))
                .willReturn(aResponse().withStatus(403)));
        assertThatThrownBy(() -> ziel("P", Stufenregel.PRAEFIX_STUFE_P).probeBereinigen(MANDANT))
                .isInstanceOf(WiederherstellungsZielKeinZugriff.class);
        server.verify(0, deleteRequestedFor(urlMatching(".*")));
        objektSperre("a", "2000-01-01T00:00:00Z", "OFF");
        server.stubFor(delete(urlPathEqualTo(BUCKET + "/a")).willReturn(aResponse().withStatus(403)));
        assertThatThrownBy(() -> ziel("P", Stufenregel.PRAEFIX_STUFE_P).probeBereinigen(MANDANT))
                .isInstanceOf(WiederherstellungsZielKeinZugriff.class);
    }

    @Test
    void ungesperrteVersionOhneLockKonfigurationWirdGeloescht() {
        versionen("<IsTruncated>false</IsTruncated><Version><Key>a</Key><VersionId>v1</VersionId></Version>");
        server.stubFor(get(urlPathEqualTo(BUCKET + "/a"))
                .willReturn(aResponse().withStatus(404).withHeader("Content-Type", "application/xml")
                        .withBody("<Error><Code>ObjectLockConfigurationNotFoundError</Code></Error>")));
        server.stubFor(delete(urlPathEqualTo(BUCKET + "/a")).willReturn(aResponse().withStatus(204)));
        ziel("P", Stufenregel.PRAEFIX_STUFE_P).probeBereinigen(MANDANT);
        server.verify(1, deleteRequestedFor(urlPathEqualTo(BUCKET + "/a"))
                .withHeader(BypassVerbot.HEADER, absent()));
    }

    private S3Wiederherstellung ziel(String stufe, String praefix) {
        var einstellungen = new AblageEinstellungen(praefix, Optional.empty(), Sperrmodus.COMPLIANCE,
                Optional.empty(), Duration.ofMinutes(5), Path.of("target"));
        return new S3Wiederherstellung(s3, einstellungen, Optional.of(stufe));
    }

    private void versionen(String inhalt) {
        server.stubFor(get(urlPathEqualTo(BUCKET)).withQueryParam("versions", matching(".*"))
                .willReturn(xml("<ListVersionsResult>" + inhalt + "</ListVersionsResult>")));
    }

    private void objektSperre(String key, String bis, String legalHold) {
        server.stubFor(get(urlPathEqualTo(BUCKET + "/" + key)).withQueryParam("retention", matching(".*"))
                .willReturn(xml("<Retention><Mode>GOVERNANCE</Mode><RetainUntilDate>" + bis
                        + "</RetainUntilDate></Retention>")));
        server.stubFor(get(urlPathEqualTo(BUCKET + "/" + key)).withQueryParam("legal-hold", matching(".*"))
                .willReturn(xml("<LegalHold><Status>" + legalHold + "</Status></LegalHold>")));
    }

    private static com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder xml(String inhalt) {
        return aResponse().withStatus(200).withHeader("Content-Type", "application/xml").withBody(inhalt);
    }
}
