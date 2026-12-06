package ch.urinet.archiv.steuer.adapter.out.persistence;

import ch.urinet.archiv.steuer.application.SteuerDokumente;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;

import java.sql.Date;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@ApplicationScoped
@Transactional(Transactional.TxType.MANDATORY)
public class JdbcSteuerDokumente implements SteuerDokumente {

    private final Instance<EntityManager> entityManager;

    public JdbcSteuerDokumente(Instance<EntityManager> entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public Optional<Stand> laden(UUID dokumentId, boolean sperren) {
        @SuppressWarnings("unchecked")
        List<Object[]> zeilen = entityManager.get().createNativeQuery(
                        "select id, status, datum, geschaeftsjahr, "
                                + "(select betrag from dokument_finanz f where f.dokument_id = d.id), "
                                + "(select waehrung from dokument_finanz f where f.dokument_id = d.id), "
                                + "bestaetigt is not null "
                                + "from dokument d where id = :id"
                                + (sperren ? " for update" : ""))
                .setParameter("id", dokumentId).getResultList();
        if (zeilen.isEmpty()) {
            return Optional.empty();
        }
        Object[] zeile = zeilen.getFirst();
        LocalDate datum = zeile[2] instanceof Date sqlDatum ? sqlDatum.toLocalDate() : (LocalDate) zeile[2];
        Integer geschaeftsjahr = zeile[3] == null ? null : ((Number) zeile[3]).intValue();
        return Optional.of(new Stand((UUID) zeile[0], (String) zeile[1], datum, geschaeftsjahr,
                (BigDecimal) zeile[4], (String) zeile[5], (Boolean) zeile[6]));
    }
}
