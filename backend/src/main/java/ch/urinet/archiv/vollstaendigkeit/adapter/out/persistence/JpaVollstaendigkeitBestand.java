package ch.urinet.archiv.vollstaendigkeit.adapter.out.persistence;

import ch.urinet.archiv.ki.application.chat.WerkzeugAuswahl;
import ch.urinet.archiv.ki.application.chat.WerkzeugFehler;
import ch.urinet.archiv.sicherheit.application.SichtregelSql;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import ch.urinet.archiv.vollstaendigkeit.application.VollstaendigkeitBestand;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;

@ApplicationScoped
@Transactional(Transactional.TxType.MANDATORY)
public class JpaVollstaendigkeitBestand implements VollstaendigkeitBestand {

    private final Instance<EntityManager> em;

    public JpaVollstaendigkeitBestand(Instance<EntityManager> em) {
        this.em = em;
    }

    @Override
    public Stand lesen(Sichtregel sicht) {
        if (sicht.webseite() != null || !WerkzeugAuswahl.vollstaendigkeitErlaubt(sicht)) {
            throw new WerkzeugFehler(WerkzeugFehler.NICHT_VERFUEGBAR);
        }
        long quellen = zahl("select count(*) from quelle where status not in ('ABGESCHLOSSEN', 'LAUFEND')");
        long stapel = zahl("select count(*) from stapel where status = 'ANGEHALTEN'");
        SichtregelSql.Ausdruck filter = SichtregelSql.dokument(sicht, "d");
        String erfasser = sicht.eingangskorbNurErfasste() ? " and d.erstellt_von = :erfasser" : "";
        var abfrage = em.get().createNativeQuery("select count(*) from dokument d "
                + "where d.status in ('EINGANGSKORB', 'FEHLER', 'ARCHIVIERUNG_FEHLER') and "
                + filter.bedingung() + erfasser);
        filter.parameter().forEach(abfrage::setParameter);
        if (sicht.eingangskorbNurErfasste()) {
            abfrage.setParameter("erfasser", sicht.benutzer());
        }
        long eingang = ((Number) abfrage.getSingleResult()).longValue();
        return new Stand(quellen, eingang, sicht.uneingeschraenkt() && !sicht.eingangskorbNurErfasste(), stapel);
    }

    private long zahl(String sql) {
        return ((Number) em.get().createNativeQuery(sql).getSingleResult()).longValue();
    }
}
