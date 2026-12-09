package ch.urinet.archiv.sicherheit.application;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.application.ZugriffProtokoll;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.protokoll.domain.ProtokollDetails;
import ch.urinet.archiv.protokoll.domain.ZugriffEintrag;
import ch.urinet.archiv.sicherheit.domain.ApiClient;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import jakarta.transaction.Transactional.TxType;

import java.util.Optional;

/** Schreibt Schlüsselereignisse nur mit Kennung, nie mit Geheimnis oder Tokenwert. */
@ApplicationScoped
public class SchluesselEreignisProtokoll {

    private final ZugriffProtokoll protokoll;

    public SchluesselEreignisProtokoll(ZugriffProtokoll protokoll) {
        this.protokoll = protokoll;
    }

    @Transactional
    public void erfassen(ApiClient client, ProtokollAktion aktion, Optional<String> benutzer) {
        erfassen(new MandantCode(client.mandant()), client.id(), aktion, benutzer);
    }

    @Transactional
    public void erfassen(MandantCode mandant, String schluesselId, ProtokollAktion aktion,
                         Optional<String> benutzer) {
        schreiben(mandant, schluesselId, aktion, benutzer);
    }

    @Transactional(TxType.REQUIRES_NEW)
    public void pruefungFehlgeschlagen(ApiClient client) {
        schreiben(new MandantCode(client.mandant()), client.id(), ProtokollAktion.SCHLUESSEL_PRUEFUNG_FEHLGESCHLAGEN,
                Optional.empty());
    }

    private void schreiben(MandantCode mandant, String schluesselId, ProtokollAktion aktion,
                           Optional<String> benutzer) {
        ZugriffEintrag eintrag = new ZugriffEintrag(benutzer, benutzer.map(ignored -> "INHABER"), aktion,
                Optional.empty(), Optional.empty(), ProtokollDetails.token(schluesselId));
        protokoll.schreiben(mandant, eintrag);
    }
}
