package ch.urinet.archiv.steuer.adapter.out.persistence;

import ch.urinet.archiv.steuer.application.SteuerUebersichtAbfrage;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import jakarta.transaction.Transactional;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@ApplicationScoped
@Transactional(Transactional.TxType.MANDATORY)
public class JdbcSteuerUebersicht implements SteuerUebersichtAbfrage {
    public static final int MAX_ZEILEN = 5_000;
    private static final String ZEITGRENZE = "select set_config('statement_timeout', '30s', true)";

    private final Instance<EntityManager> entityManager;

    public JdbcSteuerUebersicht(Instance<EntityManager> entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public List<Zeile> laden(int steuerjahr) {
        EntityManager em = entityManager.get();
        em.createNativeQuery(ZEITGRENZE).getSingleResult();
        Query abfrage = em.createNativeQuery("""
                select m.id, d.id, d.datum, d.partner_name, v.kategorie_code, v.kategorie_name,
                       v.betrag_uebernommen, v.waehrung,
                       sum(v.betrag_uebernommen) over (partition by v.kategorie_code, v.waehrung),
                       sum(v.betrag_uebernommen) over (partition by v.waehrung), v.version, v.teilbetrag,
                       v.begruendung
                from steuer_markierung m
                join dokument d on d.id = m.dokument_id
                join lateral (
                    select * from steuer_markierung_version
                    where markierung_id = m.id order by version desc limit 1
                ) v on true
                where v.steuerjahr = :jahr and v.status = 'BESTAETIGT' and d.status = 'ARCHIVIERT'
                order by v.kategorie_code, v.waehrung, d.datum nulls last, d.id, m.id
                """);
        abfrage.setParameter("jahr", steuerjahr);
        @SuppressWarnings("unchecked")
        List<Object[]> zeilen = abfrage.setMaxResults(MAX_ZEILEN + 1).getResultList();
        if (zeilen.size() > MAX_ZEILEN) {
            throw new FachFehler(Fehlercode.STEUER_UEBERSICHT_ZU_GROSS);
        }
        return zeilen.stream().map(z -> new Zeile((UUID) z[0], (UUID) z[1], ((Number) z[10]).intValue(),
                z[2] instanceof Date datum ? datum.toLocalDate() : (LocalDate) z[2], (String) z[3], (String) z[4],
                (String) z[5], (BigDecimal) z[6], ((String) z[7]).strip(),
                (BigDecimal) z[8], (BigDecimal) z[9], (Boolean) z[11], (String) z[12])).toList();
    }
}
