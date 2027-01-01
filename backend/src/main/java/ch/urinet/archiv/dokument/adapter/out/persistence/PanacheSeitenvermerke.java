package ch.urinet.archiv.dokument.adapter.out.persistence;

import ch.urinet.archiv.dokument.application.Seitenvermerke;
import ch.urinet.archiv.dokument.domain.Scanqualitaet;
import io.quarkus.runtime.Startup;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@ApplicationScoped
@Startup
public class PanacheSeitenvermerke implements Seitenvermerke {
    private final Instance<EntityManager> entityManager;
    private final boolean aktiv;
    private final BigDecimal dpiSchwelle;
    private final int zeichenSchwelle;

    public PanacheSeitenvermerke(Instance<EntityManager> entityManager,
                                 @ConfigProperty(name = "archiv.qualitaet.aktiv") boolean aktiv,
                                 @ConfigProperty(name = "archiv.qualitaet.dpi-schwelle") String dpiSchwelle,
                                 @ConfigProperty(name = "archiv.qualitaet.zeichen-schwelle") String zeichenSchwelle) {
        this.entityManager = entityManager;
        this.aktiv = aktiv;
        if (!aktiv) {
            this.dpiSchwelle = BigDecimal.ZERO;
            this.zeichenSchwelle = 0;
            return;
        }
        try {
            this.dpiSchwelle = new BigDecimal(dpiSchwelle);
            this.zeichenSchwelle = Integer.parseInt(zeichenSchwelle);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Ungültige Qualitätsschwellen (archiv.qualitaet.*)", e);
        }
        if (this.dpiSchwelle.signum() <= 0 || this.zeichenSchwelle < 1) {
            throw new IllegalArgumentException("Qualitätsschwellen müssen positiv sein "
                    + "(archiv.qualitaet.dpi-schwelle, archiv.qualitaet.zeichen-schwelle)");
        }
    }

    @Override
    @Transactional(Transactional.TxType.MANDATORY)
    public void speichern(UUID dokumentId, String volltext) {
        if (!aktiv) {
            return;
        }
        EntityManager em = entityManager.get();
        List<Scanqualitaet.Seite> seiten = seitenLaden(em, dokumentId);
        for (Scanqualitaet.Vermerk vermerk : Scanqualitaet.pruefen(seiten, volltext, dpiSchwelle, zeichenSchwelle)) {
            vermerkSpeichern(em, dokumentId, vermerk);
        }
    }

    @Transactional(Transactional.TxType.MANDATORY)
    public void volltextAktualisiert(UUID dokumentId, String volltext) {
        if (!aktiv) {
            return;
        }
        EntityManager em = entityManager.get();
        em.createNativeQuery("""
                delete from dokument_seite_vermerk
                where dokument_id = :id and grund = 'WENIG_ZEICHEN'
                """).setParameter("id", dokumentId).executeUpdate();
        for (Scanqualitaet.Vermerk vermerk : Scanqualitaet.pruefen(seitenLaden(em, dokumentId), volltext,
                dpiSchwelle, zeichenSchwelle)) {
            if (vermerk.grund() == Scanqualitaet.Grund.WENIG_ZEICHEN) {
                vermerkSpeichern(em, dokumentId, vermerk);
            }
        }
    }

    @Override
    @Transactional
    public Map<UUID, List<Scanqualitaet.Vermerk>> laden(List<UUID> dokumentIds) {
        if (dokumentIds.isEmpty()) {
            return Map.of();
        }
        @SuppressWarnings("unchecked")
        List<Object[]> zeilen = entityManager.get().createNativeQuery("""
                select dokument_id, seite, grund, wert from dokument_seite_vermerk
                where dokument_id in (:ids) order by dokument_id, seite, grund
                """).setParameter("ids", dokumentIds).getResultList();
        return zeilen.stream().collect(Collectors.groupingBy(z -> (UUID) z[0], Collectors.mapping(
                z -> new Scanqualitaet.Vermerk(((Number) z[1]).intValue(),
                        Scanqualitaet.Grund.valueOf((String) z[2]), (BigDecimal) z[3]),
                Collectors.toList())));
    }

    private List<Scanqualitaet.Seite> seitenLaden(EntityManager em, UUID dokumentId) {
        @SuppressWarnings("unchecked")
        List<Object[]> zeilen = em.createNativeQuery("""
                select seite_im_dokument, typ, aufloesung_dpi
                from stapel_seite where dokument_id = :id order by seite_im_dokument
                """).setParameter("id", dokumentId).getResultList();
        return zeilen.stream().map(z ->
                new Scanqualitaet.Seite(((Number) z[0]).intValue(), !"LEER".equals(z[1]), (BigDecimal) z[2]))
                .toList();
    }

    private void vermerkSpeichern(EntityManager em, UUID dokumentId, Scanqualitaet.Vermerk vermerk) {
        em.createNativeQuery("""
                insert into dokument_seite_vermerk (dokument_id, seite, grund, wert)
                values (:id, :seite, :grund, :wert)
                """).setParameter("id", dokumentId)
                .setParameter("seite", vermerk.seite())
                .setParameter("grund", vermerk.grund().name())
                .setParameter("wert", vermerk.wert()).executeUpdate();
    }

}
