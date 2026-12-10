package ch.urinet.archiv.steuer.adapter.out.persistence;

import ch.urinet.archiv.steuer.application.SteuerMarkierungRepository;
import ch.urinet.archiv.steuer.domain.SteuerBetragQuelle;
import ch.urinet.archiv.steuer.domain.SteuerBereich;
import ch.urinet.archiv.steuer.domain.SteuerKategorie;
import ch.urinet.archiv.steuer.domain.SteuerMarkierung;
import ch.urinet.archiv.steuer.domain.SteuerMarkierungStatus;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@ApplicationScoped
@Transactional(Transactional.TxType.MANDATORY)
public class JdbcSteuerMarkierungRepository implements SteuerMarkierungRepository {

    private static final String AKTUELLE_VERSION = """
            select m.id, m.dokument_id, v.version, v.steuerjahr, v.kategorie_code, v.kategorie_name,
                   v.kategorie_bereich, v.konfigurationsversion, v.status, v.status_vorher,
                   v.betrag_uebernommen, v.waehrung, v.betrag_quelle, v.teilbetrag, v.begruendung,
                   v.geaendert_von, v.zeit_utc
            from steuer_markierung m
            join lateral (
                select * from steuer_markierung_version
                where markierung_id = m.id order by version desc limit 1
            ) v on true
            """;

    private final Instance<EntityManager> entityManager;

    public JdbcSteuerMarkierungRepository(Instance<EntityManager> entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public void anlegen(SteuerMarkierung markierung) {
        entityManager.get().createNativeQuery("""
                        insert into steuer_markierung (id, dokument_id, erstellt_von, erstellt_am)
                        values (:id, :dokumentId, :benutzer, :zeit)
                        """)
                .setParameter("id", markierung.id())
                .setParameter("dokumentId", markierung.dokumentId())
                .setParameter("benutzer", markierung.geaendertVon())
                .setParameter("zeit", markierung.zeitUtc())
                .executeUpdate();
        versionEinfuegen(markierung);
    }

    @Override
    public List<SteuerMarkierung> fuerDokument(UUID dokumentId) {
        @SuppressWarnings("unchecked")
        List<Object[]> zeilen = entityManager.get().createNativeQuery(AKTUELLE_VERSION
                        + " where m.dokument_id = :dokumentId order by m.erstellt_am, m.id")
                .setParameter("dokumentId", dokumentId).getResultList();
        return zeilen.stream().map(JdbcSteuerMarkierungRepository::markierung).toList();
    }

    @Override
    public Optional<SteuerMarkierung> aktuelle(UUID id, boolean sperren) {
        if (sperren) {
            int gesperrt = entityManager.get().createNativeQuery("select id from steuer_markierung where id = :id for update")
                    .setParameter("id", id).getResultList().size();
            if (gesperrt == 0) {
                return Optional.empty();
            }
        }
        @SuppressWarnings("unchecked")
        List<Object[]> zeilen = entityManager.get().createNativeQuery(AKTUELLE_VERSION + " where m.id = :id")
                .setParameter("id", id).getResultList();
        return zeilen.stream().findFirst().map(JdbcSteuerMarkierungRepository::markierung);
    }

    @Override
    public List<SteuerMarkierung> historie(UUID id) {
        @SuppressWarnings("unchecked")
        List<Object[]> zeilen = entityManager.get().createNativeQuery("""
                        select m.id, m.dokument_id, v.version, v.steuerjahr, v.kategorie_code, v.kategorie_name,
                               v.kategorie_bereich, v.konfigurationsversion, v.status, v.status_vorher,
                               v.betrag_uebernommen, v.waehrung, v.betrag_quelle, v.teilbetrag, v.begruendung,
                               v.geaendert_von, v.zeit_utc
                        from steuer_markierung m
                        join steuer_markierung_version v on v.markierung_id = m.id
                        where m.id = :id order by v.version
                        """)
                .setParameter("id", id).getResultList();
        return zeilen.stream().map(JdbcSteuerMarkierungRepository::markierung).toList();
    }

    @Override
    public boolean versionAnhaengen(SteuerMarkierung markierung, int erwarteteVersion) {
        int aktuell = aktuelle(markierung.id(), false).map(SteuerMarkierung::version).orElse(-1);
        if (aktuell != erwarteteVersion) {
            return false;
        }
        versionEinfuegen(markierung);
        return true;
    }

    private void versionEinfuegen(SteuerMarkierung markierung) {
        entityManager.get().createNativeQuery("""
                        insert into steuer_markierung_version
                            (markierung_id, version, steuerjahr, kategorie_code, kategorie_name, kategorie_bereich,
                             status, status_vorher, betrag_uebernommen, waehrung, betrag_quelle, teilbetrag,
                             begruendung, konfigurationsversion, geaendert_von, zeit_utc)
                        values (:id, :version, :jahr, :code, :name, :bereich, :status, :statusVorher, :betrag,
                                :waehrung, :quelle, :teilbetrag, :begruendung, :konfigurationsversion, :benutzer,
                                :zeit)
                        """)
                .setParameter("id", markierung.id())
                .setParameter("version", markierung.version())
                .setParameter("jahr", markierung.steuerjahr())
                .setParameter("code", markierung.kategorie().code())
                .setParameter("name", markierung.kategorie().name())
                .setParameter("bereich", markierung.kategorie().bereich().name())
                .setParameter("status", markierung.status().name())
                .setParameter("statusVorher", markierung.statusVorher() == null
                        ? null : markierung.statusVorher().name())
                .setParameter("betrag", markierung.betrag())
                .setParameter("waehrung", markierung.waehrung())
                .setParameter("quelle", markierung.betragQuelle().name())
                .setParameter("teilbetrag", markierung.teilbetrag())
                .setParameter("begruendung", markierung.begruendung())
                .setParameter("konfigurationsversion", markierung.kategorie().konfigurationsversion())
                .setParameter("benutzer", markierung.geaendertVon())
                .setParameter("zeit", markierung.zeitUtc())
                .executeUpdate();
    }

    private static SteuerMarkierung markierung(Object[] zeile) {
        Object zeit = zeile[16];
        Instant instant = zeit instanceof Timestamp timestamp ? timestamp.toInstant() : ((Instant) zeit);
        SteuerKategorie kategorie = new SteuerKategorie((String) zeile[4], (String) zeile[5],
                SteuerBereich.valueOf((String) zeile[6]), (String) zeile[7]);
        return new SteuerMarkierung((UUID) zeile[0], (UUID) zeile[1], ((Number) zeile[2]).intValue(),
                ((Number) zeile[3]).intValue(), kategorie, SteuerMarkierungStatus.valueOf((String) zeile[8]),
                zeile[9] == null ? null : SteuerMarkierungStatus.valueOf((String) zeile[9]),
                (BigDecimal) zeile[10], ((String) zeile[11]).strip(),
                SteuerBetragQuelle.valueOf((String) zeile[12]), (Boolean) zeile[13], (String) zeile[14],
                (String) zeile[15], instant);
    }
}
