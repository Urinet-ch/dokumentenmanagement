package ch.urinet.archiv.stapel.adapter.out.persistence;

import ch.urinet.archiv.stapel.application.SeitenAnalyseSpeicher;
import ch.urinet.archiv.stapel.domain.AnalysierteSeite;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

@ApplicationScoped
public class PanacheSeitenAnalyseSpeicher implements SeitenAnalyseSpeicher {
    private final Instance<EntityManager> entityManager;

    public PanacheSeitenAnalyseSpeicher(Instance<EntityManager> entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    @Transactional
    public void speichern(UUID stapel, List<AnalysierteSeite> seiten) {
        Objects.requireNonNull(stapel, "stapel");
        List<AnalysierteSeite> geprueft = List.copyOf(seiten);
        if (geprueft.isEmpty() || geprueft.size() > 300) {
            throw new IllegalArgumentException("Die Seitenzahl muss zwischen 1 und 300 liegen");
        }
        for (int i = 0; i < geprueft.size(); i++) {
            if (geprueft.get(i).nummer() != i + 1) {
                throw new IllegalArgumentException("Die Seiten müssen vollständig und geordnet sein");
            }
        }

        EntityManager em = entityManager.get();
        List<?> status = em.createNativeQuery("select status from stapel where id = :id for update")
                .setParameter("id", stapel).getResultList();
        if (status.size() != 1 || !List.of("EMPFANGEN", "ANGEHALTEN").contains(status.getFirst())) {
            throw new IllegalStateException("Stapel fehlt oder kann nicht analysiert werden");
        }
        Number verweise = (Number) em.createNativeQuery("""
                select (select count(*) from dokument where stapel_id = :id)
                     + (select count(*) from stapel_seite where stapel_id = :id and dokument_id is not null)
                """).setParameter("id", stapel).getSingleResult();
        if (verweise.longValue() != 0) {
            throw new IllegalStateException("Stapel hat bereits Dokumentverweise");
        }
        em.createNativeQuery("delete from stapel_seite where stapel_id = :id")
                .setParameter("id", stapel).executeUpdate();
        for (AnalysierteSeite seite : geprueft) {
            em.createNativeQuery("""
                    insert into stapel_seite (stapel_id, nr, typ, qr_inhalt, tinte_anteil, tinte_anteil_genau,
                        knapp_leer, aufloesung_dpi)
                    values (:id, :nr, :typ, :qr, :tinte, :tinte, :knappLeer, :aufloesung)
                    """).setParameter("id", stapel)
                    .setParameter("nr", seite.nummer())
                    .setParameter("typ", seite.typ().name())
                    .setParameter("qr", seite.code() == null ? null : seite.code().inhalt())
                    .setParameter("tinte", seite.tintenanteil())
                    .setParameter("knappLeer", seite.knappLeer())
                    .setParameter("aufloesung", seite.aufloesungDpi())
                    .executeUpdate();
        }
        int aktualisiert = em.createNativeQuery("""
                update stapel set status = 'ANALYSIERT', seiten = :seiten, inhalt = null, trenn = null,
                    ordner = null, leer = null, dokumente = null, bilanz_ok = null
                where id = :id and status in ('EMPFANGEN', 'ANGEHALTEN')
                """).setParameter("seiten", geprueft.size()).setParameter("id", stapel).executeUpdate();
        if (aktualisiert != 1) {
            throw new IllegalStateException("Stapel kann nicht als analysiert gespeichert werden");
        }
    }
}
