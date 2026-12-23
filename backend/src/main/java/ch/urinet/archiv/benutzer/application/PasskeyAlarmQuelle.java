package ch.urinet.archiv.benutzer.application;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.PasskeyUeberwachung;
import ch.urinet.archiv.verarbeitung.domain.Befund;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.List;
import java.util.Optional;

/**
 * Passkeys aus dem Identitätsdienst als Befunde der Überwachung (Entscheid Fabian 23.12.2026): Gegenstand ist
 * «<benutzer-id>-<kennung>», je Passkey genau eine Alarm-Mail an die Empfänger des Mandanten. Ein entfernter Passkey
 * erledigt seinen Alarm ohne Mail.
 */
@ApplicationScoped
public class PasskeyAlarmQuelle implements PasskeyUeberwachung {
    private final IdentitaetsDienst identitaet;

    public PasskeyAlarmQuelle(IdentitaetsDienst identitaet) {
        this.identitaet = identitaet;
    }

    @Override
    public Optional<List<Befund>> eingerichtet(MandantCode mandant) {
        return identitaet.passkeyKennungen(mandant.wert()).map(kennungen -> kennungen.stream()
                .map(passkey -> new Befund(Befund.Quelle.PASSKEY, passkey.benutzerId() + "-" + passkey.kennung(),
                        Befund.PASSKEY_EINGERICHTET, passkey.eingerichtet()))
                .toList());
    }
}
