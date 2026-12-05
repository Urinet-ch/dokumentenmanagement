package ch.urinet.archiv.ablage.adapter.out.s3;

import ch.urinet.archiv.ablage.adapter.out.AblageEinstellungen;
import ch.urinet.archiv.ablage.domain.Sperrmodus;
import ch.urinet.archiv.mandant.domain.MandantCode;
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
import software.amazon.awssdk.services.s3.model.S3Exception;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.head;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class S3WiederherstellungAntwortTest {
    private static final MandantCode MANDANT = new MandantCode("probe");
    private static final String BUCKET = "/archiv-test-probe";
    private WireMockServer server;
    private S3Client s3;
    private S3Wiederherstellung ziel;

    @BeforeEach
    void starten() {
        server = new WireMockServer(options().dynamicPort().bindAddress("127.0.0.1"));
        server.start();
        s3 = S3Client.builder().endpointOverride(URI.create(server.baseUrl())).region(Region.US_EAST_1)
                .forcePathStyle(true)
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("id", "test")))
                .httpClientBuilder(UrlConnectionHttpClient.builder())
                .overrideConfiguration(o -> o.addExecutionInterceptor(new BypassVerbot())
                        .retryStrategy(r -> r.maxAttempts(1)))
                .build();
        ziel = new S3Wiederherstellung(s3, new AblageEinstellungen("archiv-test-", Optional.empty(),
                Sperrmodus.GOVERNANCE, Optional.empty(), Duration.ofMinutes(5), Path.of("target")));
        server.stubFor(head(urlPathEqualTo(BUCKET)).willReturn(aResponse().withStatus(200)));
        versionierung("<Status>Enabled</Status>");
        sperre("<ObjectLockEnabled>Enabled</ObjectLockEnabled>");
        versionen("<IsTruncated>false</IsTruncated>");
    }

    @AfterEach
    void stoppen() {
        s3.close();
        server.stop();
    }

    @Test
    void akzeptiertAntwortOhneRegelUndLeereSdkListenAuchOhneRegionImHead() {
        var antwort = s3.listObjectVersions(b -> b.bucket("archiv-test-probe").maxKeys(1));
        assertThat(antwort.versions()).isNotNull().isEmpty();
        assertThat(antwort.deleteMarkers()).isNotNull().isEmpty();
        assertThat(antwort.hasVersions()).isFalse();
        assertThat(antwort.hasDeleteMarkers()).isFalse();
        assertThat(ziel.leer(MANDANT)).isTrue();
    }

    @Test
    void headOhneBerechtigungVerwirftZustandUndErhaeltS3Ursache() {
        assertThat(ziel.leer(MANDANT)).isTrue();
        server.stubFor(head(urlPathEqualTo(BUCKET)).willReturn(aResponse().withStatus(403)));
        assertThatThrownBy(() -> ziel.leer(MANDANT))
                .isInstanceOf(WiederherstellungsZielKeinZugriff.class)
                .hasCauseInstanceOf(S3Exception.class)
                .satisfies(e -> assertThat(((S3Exception) e.getCause()).statusCode()).isEqualTo(403));
        assertThatThrownBy(() -> ziel.schreiben("a", "v", Instant.now(), new ByteArrayInputStream(new byte[0]), 0))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void versionierungsabfrage403OhneBodyIstKeinZugriff() {
        verweigern("versioning");
    }

    @Test
    void objectLockAbfrage403OhneBodyIstKeinZugriff() {
        verweigern("object-lock");
    }

    @Test
    void versionsliste403OhneBodyIstKeinZugriff() {
        verweigern("versions");
    }

    @Test
    void unklareOderUnvollstaendigeAntwortVerwirftGeprueftenZustand() {
        assertThat(ziel.leer(MANDANT)).isTrue();
        versionen("");
        assertThatThrownBy(() -> ziel.leer(MANDANT)).isInstanceOf(WiederherstellungsZielNichtGeeignet.class);
        assertThatThrownBy(() -> ziel.schreiben("a", "v", Instant.now(), new ByteArrayInputStream(new byte[0]), 0))
                .isInstanceOf(IllegalStateException.class);
        versionen("<IsTruncated>true</IsTruncated>");
        assertThatThrownBy(() -> ziel.leer(MANDANT)).isInstanceOf(WiederherstellungsZielNichtGeeignet.class);
        versionen("<IsTruncated>false</IsTruncated>");
        assertThat(ziel.leer(MANDANT)).isTrue();
        versionierung("");
        assertThatThrownBy(() -> ziel.leer(MANDANT)).isInstanceOf(WiederherstellungsZielNichtGeeignet.class);
        assertThatThrownBy(() -> ziel.schreiben("a", "v", Instant.now(), new ByteArrayInputStream(new byte[0]), 0))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void fehlendeVersionierungOderObjectLockIstNichtGeeignet() {
        versionierung("");
        assertThatThrownBy(() -> ziel.leer(MANDANT)).isInstanceOf(WiederherstellungsZielNichtGeeignet.class);
        versionierung("<Status>Enabled</Status>");
        sperre("");
        assertThatThrownBy(() -> ziel.leer(MANDANT)).isInstanceOf(WiederherstellungsZielNichtGeeignet.class);
    }

    @Test
    void versionOderLoeschmarkeMachtDasZielNichtLeer() {
        versionen("<IsTruncated>true</IsTruncated><Version><Key>a</Key><VersionId>v</VersionId></Version>");
        assertThat(ziel.leer(MANDANT)).isFalse();
        versionen("<IsTruncated>false</IsTruncated><DeleteMarker><Key>a</Key><VersionId>v</VersionId></DeleteMarker>");
        assertThat(ziel.leer(MANDANT)).isFalse();
    }

    private void versionierung(String inhalt) {
        antwort("versioning", "<VersioningConfiguration>" + inhalt + "</VersioningConfiguration>");
    }

    private void sperre(String inhalt) {
        antwort("object-lock", "<ObjectLockConfiguration>" + inhalt + "</ObjectLockConfiguration>");
    }

    private void versionen(String inhalt) {
        antwort("versions", "<ListVersionsResult>" + inhalt + "</ListVersionsResult>");
    }

    private void antwort(String parameter, String xml) {
        server.stubFor(get(urlPathEqualTo(BUCKET)).withQueryParam(parameter,
                        com.github.tomakehurst.wiremock.client.WireMock.matching(".*"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/xml").withBody(xml)));
    }

    private void verweigern(String parameter) {
        assertThat(ziel.leer(MANDANT)).isTrue();
        server.stubFor(get(urlPathEqualTo(BUCKET)).withQueryParam(parameter,
                        com.github.tomakehurst.wiremock.client.WireMock.matching(".*"))
                .willReturn(aResponse().withStatus(403)));
        assertThatThrownBy(() -> ziel.leer(MANDANT))
                .isInstanceOf(WiederherstellungsZielKeinZugriff.class)
                .hasCauseInstanceOf(S3Exception.class)
                .satisfies(e -> assertThat(((S3Exception) e.getCause()).statusCode()).isEqualTo(403));
        assertThatThrownBy(() -> ziel.schreiben("a", "v", Instant.now(), new ByteArrayInputStream(new byte[0]), 0))
                .isInstanceOf(IllegalStateException.class);
    }
}
