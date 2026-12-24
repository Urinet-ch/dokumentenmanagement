package ch.urinet.archiv.sicherheit.application;

import jakarta.enterprise.context.ContextNotActiveException;
import jakarta.enterprise.inject.IllegalProductException;

import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;

public final class TailnetIdentitaet {

    public static final String ZUGANGSWEG = "X-Archiv-Zugangsweg";
    public static final String LOGIN = "Tailscale-User-Login";

    private TailnetIdentitaet() {
    }

    public static Optional<String> loginAusAnfrage(Supplier<Function<String, List<String>>> headers) {
        try {
            return login(headers.get());
        } catch (ContextNotActiveException | IllegalProductException e) {
            return Optional.empty();
        }
    }

    public static Optional<String> login(Function<String, List<String>> headers) {
        List<String> weg = headers.apply(ZUGANGSWEG);
        List<String> logins = headers.apply(LOGIN);
        if (weg == null || !weg.equals(List.of("tailnet")) || logins == null || logins.size() != 1) {
            return Optional.empty();
        }
        String login = logins.getFirst();
        if (login == null || login.isBlank() || login.length() > 254
                || !login.codePoints().allMatch(c -> !Character.isISOControl(c) && c != ',')) {
            return Optional.empty();
        }
        return Optional.of(login);
    }
}
