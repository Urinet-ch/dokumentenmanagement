package ch.urinet.archiv.verarbeitung.adapter.in.kommando;

import ch.urinet.archiv.ki.KiWireMock;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantRegister;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.LokaleVorschlagAuswertung;
import com.github.tomakehurst.wiremock.client.WireMock;
import io.cucumber.java.After;
import io.cucumber.java.de.Angenommen;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Wenn;
import jakarta.inject.Inject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;

public class VorschlagKommandoSchritte {

    @Inject
    LokaleVorschlagAuswertung auswertung;

    @Inject
    MandantRegister register;

    @Inject
    MandantKontext kontext;

    private Path ordner;
    private Path original;
    private byte[] originalInhalt;
    private int exitCode;
    private String ausgabe;
    private String fehler;

    @Angenommen("ein lokales Vorschlagskommando und ein synthetisches Original")
    public void vorbereiten() throws IOException {
        ordner = Files.createTempDirectory("lokaler-vorschlag-test-");
        original = ordner.resolve("beleg.pdf");
        originalInhalt = "%PDF-1.7\nsynthetisch\n%%EOF\n".getBytes(StandardCharsets.US_ASCII);
        Files.write(original, originalInhalt);
    }

    @Wenn("das Vorschlagskommando ohne lokale Modelladresse ausgeführt wird")
    public void ausfuehren() {
        VorschlagKommando kommando = new VorschlagKommando(auswertung, register, kontext, null,
                new ModellPortPruefungAttrappe(), "synthetisch");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        try (PrintStream ausgabeStream = new PrintStream(out);
             PrintStream fehlerStream = new PrintStream(err)) {
            exitCode = kommando.ausfuehren(new VorschlagKommando.Aufruf(
                            new MandantCode("urinet"), ordner, "synthetisches-modell"),
                    List.of("lokal"), ausgabeStream, fehlerStream);
        }
        ausgabe = out.toString(StandardCharsets.UTF_8);
        fehler = err.toString(StandardCharsets.UTF_8);
    }

    @Dann("wird die lokale Auswertung abgelehnt, bevor das Original verändert oder das Modell aufgerufen wird")
    public void abgelehnt() throws IOException {
        assertThat(exitCode).isEqualTo(1);
        assertThat(fehler).contains("nichts ausgewertet");
        assertThat(ausgabe).isEmpty();
        assertThat(Files.readAllBytes(original)).isEqualTo(originalInhalt);
        try (var dateien = Files.list(ordner)) {
            assertThat(dateien.map(Path::getFileName).map(Path::toString)).containsExactly("beleg.pdf");
        }
        WireMock modell = KiWireMock.client();
        assertThat(modell.find(postRequestedFor(urlPathEqualTo("/v1/chat/completions")))).isEmpty();
    }

    @After
    public void aufraeumen() throws IOException {
        if (ordner != null) {
            Files.deleteIfExists(original);
            Files.deleteIfExists(ordner);
        }
    }
}
