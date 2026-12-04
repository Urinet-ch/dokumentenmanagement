package ch.urinet.archiv.konfiguration.adapter.out.persistence;

import ch.urinet.archiv.konfiguration.application.SteuerMarkierungsAbfrage;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;

import java.util.List;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.stream.Collectors;

@ApplicationScoped
@Transactional(Transactional.TxType.MANDATORY)
public class JdbcSteuerMarkierungsAbfrage implements SteuerMarkierungsAbfrage {

    private final Instance<EntityManager> entityManager;

    public JdbcSteuerMarkierungsAbfrage(Instance<EntityManager> entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public Set<String> kategorienMitMarkierungen() {
        List<?> codes = entityManager.get().createNativeQuery("""
                select distinct kategorie_code from steuer_markierung_version
                """).getResultList();
        return codes.stream().map(String.class::cast)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }
}
