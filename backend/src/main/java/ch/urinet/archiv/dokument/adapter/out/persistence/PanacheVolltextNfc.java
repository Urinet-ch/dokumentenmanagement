package ch.urinet.archiv.dokument.adapter.out.persistence;

import ch.urinet.archiv.dokument.application.VolltextNfcPort;
import ch.urinet.archiv.dokument.application.VolltextNfcNachberechnen;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;

import java.util.List;
import java.util.UUID;

/** Greift nur auf das Dokumentenschema des aktuellen Mandanten zu. */
@ApplicationScoped
@Transactional(Transactional.TxType.REQUIRES_NEW)
public class PanacheVolltextNfc implements VolltextNfcPort {

    private final Instance<EntityManager> entityManager;

    public PanacheVolltextNfc(Instance<EntityManager> entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public List<Kandidat> kandidaten(UUID nachId, int limit) {
        if (limit < 1 || limit > VolltextNfcNachberechnen.BATCH_GROESSE) {
            throw new IllegalArgumentException("Ungültige Seitengrösse");
        }
        String abId = nachId == null ? "" : "and id > :nachId ";
        var abfrage = em().createNativeQuery("select id, volltext from dokument where volltext is not null "
                        + abId + "order by id limit :limit")
                .setParameter("limit", limit);
        if (nachId != null) {
            abfrage.setParameter("nachId", nachId);
        }
        @SuppressWarnings("unchecked")
        List<Object[]> zeilen = abfrage.getResultList();
        return zeilen.stream().map(z -> new Kandidat((UUID) z[0], (String) z[1])).toList();
    }

    @Override
    public int normalisieren(List<Aenderung> aenderungen) {
        if (aenderungen.size() > VolltextNfcNachberechnen.BATCH_GROESSE) {
            throw new IllegalArgumentException("Ungültige Seitengrösse");
        }
        int anzahl = 0;
        for (Aenderung aenderung : aenderungen) {
            anzahl += em().createNativeQuery("""
                            update dokument set volltext = :nachher
                            where id = :id and volltext = :vorher
                            """)
                    .setParameter("nachher", aenderung.nachher())
                    .setParameter("id", aenderung.id())
                    .setParameter("vorher", aenderung.vorher())
                    .executeUpdate();
        }
        return anzahl;
    }

    private EntityManager em() {
        return entityManager.get();
    }
}
