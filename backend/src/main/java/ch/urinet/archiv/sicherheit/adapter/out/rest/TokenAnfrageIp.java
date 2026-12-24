package ch.urinet.archiv.sicherheit.adapter.out.rest;

import ch.urinet.archiv.protokoll.domain.IpAdresse;
import ch.urinet.archiv.sicherheit.application.TokenQuellIp;
import io.vertx.core.http.HttpServerRequest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.ContextNotActiveException;
import jakarta.enterprise.inject.Instance;
import jakarta.enterprise.inject.IllegalProductException;

import java.util.Optional;

@ApplicationScoped
public class TokenAnfrageIp implements TokenQuellIp {
    private final Instance<HttpServerRequest> anfrage;

    public TokenAnfrageIp(Instance<HttpServerRequest> anfrage) {
        this.anfrage = anfrage;
    }

    @Override
    public Optional<String> aktuelleAdresse() {
        try {
            return anfrage.isResolvable()
                    ? IpAdresse.aus(anfrage.get().getHeader("X-Real-Ip")).map(IpAdresse::text)
                    : Optional.empty();
        } catch (ContextNotActiveException | IllegalProductException e) {
            return Optional.empty();
        }
    }
}
