package ch.urinet.archiv.vollstaendigkeit.adapter.out.persistence;

import ch.urinet.archiv.vollstaendigkeit.application.VollstaendigkeitIdentitaetsschluessel;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.persistence.EntityManager;

@ApplicationScoped
public class JpaVollstaendigkeitIdentitaetsschluessel implements VollstaendigkeitIdentitaetsschluessel {

    private static final int SCHLUESSELLAENGE = 32;

    private final Instance<EntityManager> em;

    public JpaVollstaendigkeitIdentitaetsschluessel(Instance<EntityManager> em) {
        this.em = em;
    }

    @Override
    public byte[] lesen() {
        var werte = em.get().createNativeQuery("""
                select geheimnis from vollstaendigkeit_identitaet_schluessel where id = 1
                """).getResultList();
        if (werte.isEmpty()) {
            throw new IllegalStateException("Mandantengeheimnis für Vollständigkeitskennungen fehlt; Migration prüfen");
        }
        Object wert = werte.getFirst();
        if (!(wert instanceof byte[] geheimnis) || geheimnis.length != SCHLUESSELLAENGE) {
            throw new IllegalStateException("Gespeichertes Mandantengeheimnis für Vollständigkeitskennungen ist ungültig");
        }
        return geheimnis.clone();
    }
}
