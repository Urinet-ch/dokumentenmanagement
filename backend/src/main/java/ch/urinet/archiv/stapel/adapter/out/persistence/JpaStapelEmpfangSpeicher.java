package ch.urinet.archiv.stapel.adapter.out.persistence;

import ch.urinet.archiv.ablage.domain.AbgelegteDatei;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.application.ZugriffProtokoll;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.protokoll.domain.ProtokollDetails;
import ch.urinet.archiv.protokoll.domain.ZugriffEintrag;
import ch.urinet.archiv.stapel.application.ScanProfil;
import ch.urinet.archiv.stapel.application.StapelEmpfangSpeicher;
import ch.urinet.archiv.verarbeitung.application.AuftragService;
import ch.urinet.archiv.verarbeitung.application.StapelAuftragstypen;
import ch.urinet.archiv.verarbeitung.domain.Nutzlast;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@ApplicationScoped
public class JpaStapelEmpfangSpeicher implements StapelEmpfangSpeicher {
    private final Instance<EntityManager> entityManager;
    private final ZugriffProtokoll protokoll;
    private final AuftragService auftraege;

    public JpaStapelEmpfangSpeicher(Instance<EntityManager> entityManager, ZugriffProtokoll protokoll,
                                    AuftragService auftraege) {
        this.entityManager = entityManager;
        this.protokoll = protokoll;
        this.auftraege = auftraege;
    }

    @Override
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public void empfangen(UUID id, String sha256) {
        EntityManager em = entityManager.get();
        em.createNativeQuery("select pg_advisory_xact_lock(hashtextextended(:schluessel, 0))")
                .setParameter("schluessel", "scan:" + id).getSingleResult();
        boolean vorhanden = (Boolean) em.createNativeQuery("""
                select exists(select 1 from zugriff_protokoll
                  where aktion = 'STAPEL_EMPFANGEN' and details ->> 'grund' = :grund
                    and details ->> 'sha256' = :sha256)
                """).setParameter("grund", "Stapel " + id).setParameter("sha256", sha256).getSingleResult();
        if (!vorhanden) {
            eintrag(id, sha256, ProtokollAktion.STAPEL_EMPFANGEN);
        }
    }

    @Override
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public boolean vorhanden(String sha256) {
        return ((Number) entityManager.get().createNativeQuery("select count(*) from stapel where sha256 = :sha")
                .setParameter("sha", sha256).getSingleResult()).longValue() > 0;
    }

    @Override
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public void dublette(UUID id, String sha256) {
        eintrag(id, sha256, ProtokollAktion.STAPEL_DUBLETTE);
    }

    private void eintrag(UUID id, String sha256, ProtokollAktion aktion) {
        protokoll.schreiben(new ZugriffEintrag(Optional.empty(), Optional.empty(), aktion, Optional.empty(),
                Optional.empty(), new ProtokollDetails("Stapel " + id, sha256, null)));
    }

    @Override
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public void anlegen(MandantCode mandant, UUID id, ScanProfil profil, String sha256, int seiten,
                        String dateiname, AbgelegteDatei datei) {
        entityManager.get().createNativeQuery("""
                insert into stapel (id, profil, eingang, sha256, groesse, s3_schluessel, s3_version, seiten,
                                    status, empfangen, dateiname)
                values (:id, :profil, 'SFTP', :sha, :groesse, :schluessel, :version, :seiten,
                        'EMPFANGEN', clock_timestamp(), :dateiname)
                """).setParameter("id", id).setParameter("profil", profil.name()).setParameter("sha", sha256)
                .setParameter("groesse", datei.groesse()).setParameter("schluessel", datei.schluessel())
                .setParameter("version", datei.versionId()).setParameter("seiten", seiten)
                .setParameter("dateiname", dateiname).executeUpdate();
        auftraege.einreihen(StapelAuftragstypen.ANALYSE, new Nutzlast(Map.of("stapelId", id)));
    }

    @Override
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public void fehler(UUID id, String grund) {
        if (!java.util.Set.of("PDF", "GROESSE", "SEITENZAHL", "SCAN").contains(grund)) {
            throw new IllegalArgumentException("Unbekannter Scan-Fehler");
        }
        entityManager.get().createNativeQuery("""
                insert into alarm (schluessel) values (:schluessel)
                on conflict (schluessel) do update
                set erstmals = clock_timestamp(), gemeldet = null, erledigt = null, anspruch_bis = null
                where alarm.erledigt is not null
                """).setParameter("schluessel", "scan:" + id + ":SCAN_" + grund).executeUpdate();
    }

    @Override
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public void sftpSitzungskontingentAlarm(UUID id) {
        entityManager.get().createNativeQuery("""
                insert into alarm (schluessel) values (:schluessel)
                on conflict (schluessel) do nothing
                """).setParameter("schluessel", "scan:" + id + ":SFTP_SITZUNGSKONTINGENT_ERREICHT")
                .executeUpdate();
    }
}
