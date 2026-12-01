package ch.urinet.archiv.dokument.adapter.out.persistence;

import ch.urinet.archiv.dokument.application.Seitenvermerke;
import ch.urinet.archiv.dokument.domain.Scanqualitaet;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@ApplicationScoped
public class PanacheSeitenvermerke implements Seitenvermerke {
    private final Instance<EntityManager> entityManager;
    private final boolean aktiv;
    private final BigDecimal dpiSchwelle;
    private final int zeichenSchwelle;

    public PanacheSeitenvermerke(Instance<EntityManager> entityManager,
                                 @ConfigProperty(name = "archiv.qualitaet.aktiv") boolean aktiv,
                                 @ConfigProperty(name = "archiv.qualitaet.dpi-schwelle") BigDecimal dpiSchwelle,
                                 @ConfigProperty(name = "archiv.qualitaet.zeichen-schwelle") int zeichenSchwelle) {
        if (dpiSchwelle.signum() <= 0 || zeichenSchwelle < 1) {
            throw new IllegalArgumentException("Ungültige Qualitätsschwellen");
        }
        this.entityManager = entityManager;
        this.aktiv = aktiv;
        this.dpiSchwelle = dpiSchwelle;
        this.zeichenSchwelle = zeichenSchwelle;
    }

    @Override
    @Transactional(Transactional.TxType.MANDATORY)
    public void speichern(UUID dokumentId, String volltext) {
        if (!aktiv) {
            return;
        }
        EntityManager em = entityManager.get();
        @SuppressWarnings("unchecked")
        List<Object[]> zeilen = em.createNativeQuery("""
                select seite_im_dokument, typ, aufloesung_dpi
                from stapel_seite where dokument_id = :id order by seite_im_dokument
                """).setParameter("id", dokumentId).getResultList();
        List<Scanqualitaet.Seite> seiten = zeilen.stream().map(z ->
                new Scanqualitaet.Seite(((Number) z[0]).intValue(), "INHALT".equals(z[1]), (BigDecimal) z[2]))
                .toList();
        for (Scanqualitaet.Vermerk vermerk : Scanqualitaet.pruefen(seiten, volltext, dpiSchwelle, zeichenSchwelle)) {
            em.createNativeQuery("""
                    insert into dokument_seite_vermerk (dokument_id, seite, grund, wert)
                    values (:id, :seite, :grund, :wert)
                    """).setParameter("id", dokumentId)
                    .setParameter("seite", vermerk.seite())
                    .setParameter("grund", vermerk.grund().name())
                    .setParameter("wert", vermerk.wert()).executeUpdate();
        }
    }

    @Override
    @Transactional
    public List<Scanqualitaet.Vermerk> laden(UUID dokumentId) {
        @SuppressWarnings("unchecked")
        List<Object[]> zeilen = entityManager.get().createNativeQuery("""
                select seite, grund, wert from dokument_seite_vermerk
                where dokument_id = :id order by seite, grund
                """).setParameter("id", dokumentId).getResultList();
        return zeilen.stream().map(z -> new Scanqualitaet.Vermerk(((Number) z[0]).intValue(),
                Scanqualitaet.Grund.valueOf((String) z[1]), (BigDecimal) z[2])).toList();
    }
}
