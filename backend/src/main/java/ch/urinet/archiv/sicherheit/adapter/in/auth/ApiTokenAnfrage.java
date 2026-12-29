package ch.urinet.archiv.sicherheit.adapter.in.auth;

import ch.urinet.archiv.sicherheit.domain.ApiToken;
import io.quarkus.security.identity.request.BaseAuthenticationRequest;

import java.util.Optional;

/** Anmeldung mit einem gelesenen API-Token; nur {@link ApiTokenIdentityProvider} verarbeitet sie. */
public final class ApiTokenAnfrage extends BaseAuthenticationRequest {

    private final ApiToken token;
    private final Optional<String> absenderIp;
    private final boolean letzteVerwendungZurueckstellen;

    public ApiTokenAnfrage(ApiToken token) {
        this(token, Optional.empty(), false);
    }

    public ApiTokenAnfrage(ApiToken token, Optional<String> absenderIp) {
        this(token, absenderIp, false);
    }

    public ApiTokenAnfrage(ApiToken token, Optional<String> absenderIp, boolean letzteVerwendungZurueckstellen) {
        this.token = token;
        this.absenderIp = absenderIp;
        this.letzteVerwendungZurueckstellen = letzteVerwendungZurueckstellen;
    }

    public ApiToken token() {
        return token;
    }

    public Optional<String> absenderIp() {
        return absenderIp;
    }

    public boolean letzteVerwendungZurueckstellen() {
        return letzteVerwendungZurueckstellen;
    }

    @Override
    public String toString() {
        return "ApiTokenAnfrage[" + token + "]";
    }
}
