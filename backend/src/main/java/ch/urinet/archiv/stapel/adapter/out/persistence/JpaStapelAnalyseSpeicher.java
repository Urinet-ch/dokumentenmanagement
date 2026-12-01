package ch.urinet.archiv.stapel.adapter.out.persistence;

import ch.urinet.archiv.konfiguration.application.KonfigurationLesen;
import ch.urinet.archiv.stapel.application.SeitenAnalyseSpeicher;
import ch.urinet.archiv.stapel.application.StapelAnalyseSpeicher;
import ch.urinet.archiv.stapel.domain.AnalysierteSeite;
import ch.urinet.archiv.verarbeitung.application.Auftrag;
import ch.urinet.archiv.verarbeitung.application.AuftragService;
import ch.urinet.archiv.verarbeitung.application.StapelAuftragstypen;
import ch.urinet.archiv.verarbeitung.domain.Nutzlast;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@ApplicationScoped
public class JpaStapelAnalyseSpeicher implements StapelAnalyseSpeicher {
    private final Instance<EntityManager> entityManager;
    private final KonfigurationLesen konfiguration;
    private final SeitenAnalyseSpeicher seitenSpeicher;
    private final AuftragService auftraege;

    public JpaStapelAnalyseSpeicher(Instance<EntityManager> entityManager, KonfigurationLesen konfiguration,
                                    SeitenAnalyseSpeicher seitenSpeicher, AuftragService auftraege) {
        this.entityManager = entityManager;
        this.konfiguration = konfiguration;
        this.seitenSpeicher = seitenSpeicher;
        this.auftraege = auftraege;
    }

    @Override
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public Stand laden(UUID id) {
        Object[] zeile = (Object[]) entityManager.get().createNativeQuery("""
                select status, s3_schluessel, s3_version, sha256, groesse from stapel where id = :id
                """).setParameter("id", id).getSingleResult();
        return new Stand((String) zeile[0], (String) zeile[1], (String) zeile[2], (String) zeile[3],
                ((Number) zeile[4]).longValue(), konfiguration.aktuell().einstellungen().stapel().leerSchwelle());
    }

    @Override
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public void speichern(Auftrag auftrag, UUID id, List<AnalysierteSeite> seiten) {
        auftraege.anspruchSichern(auftrag);
        EntityManager em = entityManager.get();
        Object[] stapel = (Object[]) em.createNativeQuery("select status, seiten from stapel where id = :id for update")
                .setParameter("id", id).getSingleResult();
        String status = (String) stapel[0];
        if ("ANALYSIERT".equals(status)) {
            return;
        }
        if (stapel[1] == null || ((Number) stapel[1]).intValue() != seiten.size()) {
            throw new IllegalStateException("Seitenzahl des Stapels stimmt nicht");
        }
        seitenSpeicher.speichern(id, seiten);
        int inhalt = 0;
        int leer = 0;
        int trenn = 0;
        int ordner = 0;
        for (AnalysierteSeite seite : seiten) {
            switch (seite.typ()) {
                case INHALT -> inhalt++;
                case LEER -> leer++;
                case TRENN -> trenn++;
                case ORDNER -> ordner++;
            }
        }
        int aktualisiert = em.createNativeQuery("""
                update stapel set status = 'ANALYSIERT', seiten = :seiten, inhalt = :inhalt, leer = :leer,
                  trenn = :trenn, ordner = :ordner where id = :id and status in ('EMPFANGEN', 'ANGEHALTEN')
                """).setParameter("seiten", seiten.size()).setParameter("inhalt", inhalt)
                .setParameter("leer", leer).setParameter("trenn", trenn).setParameter("ordner", ordner)
                .setParameter("id", id).executeUpdate();
        if (aktualisiert != 1) {
            throw new IllegalStateException("Stapel kann nicht analysiert werden");
        }
        auftraege.einreihen(StapelAuftragstypen.TRENNEN, new Nutzlast(Map.of("stapelId", id)));
    }

    @Override
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public void fehlgeschlagen(UUID id, UUID fehlerId) {
        entityManager.get().createNativeQuery("""
                update stapel set status = 'ANGEHALTEN',
                  meldungen = meldungen || jsonb_build_array(cast(:meldung as text))
                where id = :id and status = 'EMPFANGEN'
                """).setParameter("meldung", "Analyse gescheitert (Fehler-ID " + fehlerId + ").")
                .setParameter("id", id).executeUpdate();
    }
}
