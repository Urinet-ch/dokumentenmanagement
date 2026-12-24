package ch.urinet.archiv.protokoll.application;

import ch.urinet.archiv.protokoll.domain.IpAdresse;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.protokoll.domain.ProtokollDetails;
import ch.urinet.archiv.protokoll.domain.ZugriffEintrag;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import java.util.Optional;

/**
 * Eintrag {@code SUCHEN} für eine Suche über ein Lese-Token (Spec 15, Req 6.2, OD-7): Benutzer {@code token:<id>}, ohne
 * Rolle und ohne Dokument, mit IP wie beim {@code ZugriffProtokollInterceptor}, Modus, Seite, Zahl der gelieferten
 * Treffer und optionalem Tailnet-Login. Suchbegriff und Filterwerte kann der Aufruf gar nicht übergeben.
 * <p>
 * Synchron in einer eigenen Transaktion, nachdem die Suche gelaufen ist (die Trefferzahl steht erst dann fest) und bevor
 * die Antwort geht: Scheitert der Eintrag oder sein Commit, wirft er, und die Suche antwortet mit 500 statt mit Treffern
 * (Spec 01, Req 10.8).
 */
@ApplicationScoped
public class SuchProtokoll {

    private final ZugriffProtokoll protokoll;

    public SuchProtokoll(ZugriffProtokoll protokoll) {
        this.protokoll = protokoll;
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public void suchen(String benutzer, Optional<IpAdresse> ip, ProtokollDetails.Suche suche,
                       Optional<String> tailnetLogin) {
        ProtokollDetails details = ProtokollDetails.suche(suche);
        protokoll.schreiben(new ZugriffEintrag(Optional.of(benutzer), Optional.empty(), ProtokollAktion.SUCHEN,
                Optional.empty(), ip, tailnetLogin.map(details::mitTailnetLogin).orElse(details)));
    }
}
