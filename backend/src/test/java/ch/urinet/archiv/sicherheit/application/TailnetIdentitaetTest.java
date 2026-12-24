package ch.urinet.archiv.sicherheit.application;

import jakarta.enterprise.context.ContextNotActiveException;
import jakarta.enterprise.inject.IllegalProductException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("spec-15")
@Tag("req-6.1")
class TailnetIdentitaetTest {

    @Test
    void nurEindeutigerLoginMitEindeutigemZugangsweg() {
        assertThat(login(List.of("tailnet"), List.of("probe@example.invalid"))).contains("probe@example.invalid");
        assertThat(login(List.of("tailnet"), List.of("=?utf-8?q?probe?="))).contains("=?utf-8?q?probe?=");
        assertThat(login(List.of("tailnet"), List.of("=?utf-8?q?teil?= =?utf-8?q?zwei?=")))
                .contains("=?utf-8?q?teil?= =?utf-8?q?zwei?=");
        assertThat(login(List.of(), List.of("probe@example.invalid"))).isEmpty();
        assertThat(login(List.of("oeffentlich"), List.of("probe@example.invalid"))).isEmpty();
        assertThat(login(List.of("tailnet", "tailnet"), List.of("probe@example.invalid"))).isEmpty();
        assertThat(login(List.of("tailnet"), List.of())).isEmpty();
        assertThat(login(List.of("tailnet"), List.of("a", "b"))).isEmpty();
        assertThat(login(List.of("tailnet"), List.of("a,b"))).isEmpty();
        assertThat(login(List.of("tailnet"), List.of("a\nb"))).isEmpty();
        assertThat(login(List.of("tailnet"), List.of(" "))).isEmpty();
        assertThat(login(List.of("tailnet"), List.of("a".repeat(255)))).isEmpty();
    }

    @Test
    void ohneHttpAnfrageGibtEsKeineZuordnung() {
        assertThat(TailnetIdentitaet.loginAusAnfrage(() -> {
            throw new ContextNotActiveException();
        })).isEmpty();
        assertThat(TailnetIdentitaet.loginAusAnfrage(() -> {
            throw new IllegalProductException();
        })).isEmpty();
    }

    private static java.util.Optional<String> login(List<String> weg, List<String> login) {
        Map<String, List<String>> headers = Map.of(TailnetIdentitaet.ZUGANGSWEG, weg, TailnetIdentitaet.LOGIN, login);
        return TailnetIdentitaet.login(headers::get);
    }
}
