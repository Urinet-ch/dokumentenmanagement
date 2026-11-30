package ch.urinet.archiv.vollstaendigkeit.adapter.out.persistence;

import ch.urinet.archiv.vollstaendigkeit.application.VollstaendigkeitIdentitaetsschluessel;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;

import java.security.SecureRandom;

@ApplicationScoped
@Transactional(Transactional.TxType.REQUIRES_NEW)
public class JpaVollstaendigkeitIdentitaetsschluessel implements VollstaendigkeitIdentitaetsschluessel {

    private static final SecureRandom ZUFALL = new SecureRandom();
    private static final int SCHLUESSELLAENGE = 32;

    private final Instance<EntityManager> em;

    public JpaVollstaendigkeitIdentitaetsschluessel(Instance<EntityManager> em) {
        this.em = em;
    }

    /** Initialisierung muss auch aus dem schreibgeschützten Chatbericht heraus möglich sein. */
    @Override
    public byte[] lesenOderErstellen() {
        byte[] neuerSchluessel = new byte[SCHLUESSELLAENGE];
        ZUFALL.nextBytes(neuerSchluessel);
        em.get().createNativeQuery("""
                insert into vollstaendigkeit_identitaet_schluessel (id, geheimnis)
                values (1, :geheimnis)
                on conflict (id) do nothing
                """).setParameter("geheimnis", neuerSchluessel).executeUpdate();
        Object wert = em.get().createNativeQuery("""
                select geheimnis from vollstaendigkeit_identitaet_schluessel where id = 1
                """).getSingleResult();
        if (!(wert instanceof byte[] geheimnis) || geheimnis.length != SCHLUESSELLAENGE) {
            throw new IllegalStateException("Gespeichertes Mandantengeheimnis für Vollständigkeitskennungen ist ungültig");
        }
        return geheimnis.clone();
    }
}
