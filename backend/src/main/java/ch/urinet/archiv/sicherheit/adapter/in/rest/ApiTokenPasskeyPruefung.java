package ch.urinet.archiv.sicherheit.adapter.in.rest;

import ch.urinet.archiv.sicherheit.application.Verweigerung;
import ch.urinet.archiv.sicherheit.application.VerweigerungMelder;
import ch.urinet.archiv.sicherheit.domain.Aktion;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import io.quarkus.runtime.Startup;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.jwt.JsonWebToken;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

@ApplicationScoped
@Startup
public class ApiTokenPasskeyPruefung {
    private final SecurityIdentity identitaet;
    private final VerweigerungMelder melder;
    private final Duration gueltigkeit;
    private final Clock uhr;

    @Inject
    public ApiTokenPasskeyPruefung(SecurityIdentity identitaet, VerweigerungMelder melder,
            @ConfigProperty(name = "archiv.api-token.passkey-gueltigkeit") Duration gueltigkeit) {
        this(identitaet, melder, gueltigkeit, Clock.systemUTC());
    }

    ApiTokenPasskeyPruefung(SecurityIdentity identitaet, VerweigerungMelder melder, Duration gueltigkeit, Clock uhr) {
        if (gueltigkeit == null || gueltigkeit.isNegative() || gueltigkeit.isZero()
                || gueltigkeit.getNano() != 0 || gueltigkeit.compareTo(Duration.ofMinutes(15)) > 0) {
            throw new IllegalArgumentException("archiv.api-token.passkey-gueltigkeit muss eine positive ganze "
                    + "Sekundenzahl und höchstens 15 Minuten sein");
        }
        this.identitaet = identitaet;
        this.melder = melder;
        this.gueltigkeit = gueltigkeit;
        this.uhr = uhr;
    }

    public void pruefen() {
        if (identitaet.getPrincipal() instanceof JsonWebToken jwt
                && gueltig(jwt.getClaim("acr"), jwt.getClaim("auth_time"), uhr.instant(), gueltigkeit)) {
            return;
        }
        var grund = Verweigerung.Grund.ZWEITER_FAKTOR_NOETIG;
        melder.verweigert(Optional.ofNullable(identitaet.getPrincipal()).map(java.security.Principal::getName),
                Rolle.ausRealmRollen(identitaet.getRoles()), Optional.of(Aktion.A14), Optional.empty(), grund);
        throw new Verweigerung(grund);
    }

    static boolean gueltig(Object acr, Object authTime, Instant jetzt, Duration gueltigkeit) {
        if (!"2".equals(acr) || !(authTime instanceof Number number)) {
            return false;
        }
        try {
            long sekunden = new BigDecimal(number.toString()).longValueExact();
            return sekunden >= 0 && sekunden <= jetzt.getEpochSecond()
                    && !Instant.ofEpochSecond(sekunden).plus(gueltigkeit).isBefore(jetzt);
        } catch (NumberFormatException | ArithmeticException | java.time.DateTimeException e) {
            return false;
        }
    }
}
