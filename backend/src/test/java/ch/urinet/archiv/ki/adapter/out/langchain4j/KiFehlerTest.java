package ch.urinet.archiv.ki.adapter.out.langchain4j;

import com.fasterxml.jackson.core.JsonProcessingException;
import dev.langchain4j.exception.HttpException;
import org.junit.jupiter.api.Test;

import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;

import static org.assertj.core.api.Assertions.assertThat;

class KiFehlerTest {

    @Test
    void ordnetVerbindungsAntwortHttpUndParsefehlerSicherenKategorienZu() {
        assertThat(KiFehler.grund(new HttpConnectTimeoutException("geheimer Text")))
                .isEqualTo("Zeitüberschreitung Verbindung");
        assertThat(KiFehler.grund(new HttpTimeoutException("geheimer Text")))
                .isEqualTo("Zeitüberschreitung Antwort");
        assertThat(KiFehler.grund(new HttpException(429, "geheimer Text"))).isEqualTo("HTTP-Status 429");
        assertThat(KiFehler.grund(new JsonProcessingException("geheimer Text") { })).isEqualTo("Parsefehler");
    }
}
