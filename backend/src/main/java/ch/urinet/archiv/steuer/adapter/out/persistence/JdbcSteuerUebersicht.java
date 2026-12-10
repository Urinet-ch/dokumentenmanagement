package ch.urinet.archiv.steuer.adapter.out.persistence;

import ch.urinet.archiv.steuer.application.SteuerUebersichtAbfrage;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import jakarta.transaction.Transactional;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@ApplicationScoped
@Transactional(Transactional.TxType.MANDATORY)
public class JdbcSteuerUebersicht implements SteuerUebersichtAbfrage {
    private static final String ZEITGRENZE = "select set_config('statement_timeout', '30s', true)";
    private static final String BASIS = """
            select m.id, d.id as dokument_id, d.datum, d.partner_name, v.kategorie_code, v.kategorie_name,
                   v.betrag_uebernommen, v.waehrung,
                   sum(v.betrag_uebernommen) over (partition by v.kategorie_code, v.waehrung) as kategorie_summe,
                   sum(v.betrag_uebernommen) over (partition by v.waehrung) as jahres_summe,
                   v.version, v.teilbetrag, v.begruendung
            from steuer_markierung m
            join dokument d on d.id = m.dokument_id
            join lateral (
                select * from steuer_markierung_version
                where markierung_id = m.id order by version desc limit 1
            ) v on true
            where v.steuerjahr = :jahr and v.status = 'BESTAETIGT' and d.status = 'ARCHIVIERT'
            """;

    private final Instance<EntityManager> entityManager;

    public JdbcSteuerUebersicht(Instance<EntityManager> entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public List<Zeile> laden(int steuerjahr, String kategorie, int offset, int limit) {
        return zeilen(steuerjahr, kategorie, null, offset, limit);
    }

    @Override
    public List<Zeile> auswahl(int steuerjahr, List<UUID> markierungen) {
        return zeilen(steuerjahr, null, markierungen, 0, markierungen.size());
    }

    private List<Zeile> zeilen(int steuerjahr, String kategorie, List<UUID> markierungen, int offset, int limit) {
        EntityManager em = entityManager.get();
        em.createNativeQuery(ZEITGRENZE).getSingleResult();
        String filter = kategorie != null ? " where kategorie_code = :kategorie"
                : markierungen != null ? " where id in (:markierungen)" : "";
        Query abfrage = em.createNativeQuery("select * from (" + BASIS + ") werte" + filter
                + " order by kategorie_code, waehrung, datum nulls last, dokument_id, id");
        abfrage.setParameter("jahr", steuerjahr);
        if (kategorie != null) abfrage.setParameter("kategorie", kategorie);
        if (markierungen != null) abfrage.setParameter("markierungen", markierungen);
        @SuppressWarnings("unchecked")
        List<Object[]> zeilen = abfrage.setFirstResult(offset).setMaxResults(limit).getResultList();
        return zeilen.stream().map(z -> zeile(z, 0)).toList();
    }

    @Override
    public Seite seite(int steuerjahr, int offset, int limit) {
        EntityManager em = entityManager.get();
        em.createNativeQuery(ZEITGRENZE).getSingleResult();
        @SuppressWarnings("unchecked")
        List<Object[]> ergebnis = em.createNativeQuery("""
                with werte as materialized (
                """ + BASIS + """
                ), seitenzeilen as (
                    select * from werte
                    order by kategorie_code, waehrung, datum nulls last, dokument_id, id
                    limit :limit offset :offset
                )
                select 0 as typ, s.* from seitenzeilen s
                union all
                select 1, null::uuid, null::uuid, null::date, null::text, kategorie_code, max(kategorie_name),
                       null::numeric, waehrung, max(kategorie_summe), max(jahres_summe),
                       null::integer, null::boolean, null::text
                from werte
                group by kategorie_code, waehrung
                order by typ, kategorie_code, waehrung, datum nulls last, dokument_id, id
                """).setParameter("jahr", steuerjahr).setParameter("limit", limit)
                .setParameter("offset", offset).getResultList();
        List<Zeile> zeilen = new ArrayList<>();
        List<Summe> summen = new ArrayList<>();
        for (Object[] z : ergebnis) {
            if (((Number) z[0]).intValue() == 0) {
                zeilen.add(zeile(z, 1));
            } else {
                summen.add(new Summe((String) z[5], (String) z[6], ((String) z[8]).strip(),
                        (BigDecimal) z[9], (BigDecimal) z[10]));
            }
        }
        return new Seite(zeilen, summen);
    }

    private static Zeile zeile(Object[] z, int o) {
        return new Zeile((UUID) z[o], (UUID) z[o + 1], ((Number) z[o + 10]).intValue(),
                z[o + 2] instanceof Date datum ? datum.toLocalDate() : (LocalDate) z[o + 2], (String) z[o + 3],
                (String) z[o + 4], (String) z[o + 5], (BigDecimal) z[o + 6], ((String) z[o + 7]).strip(),
                (BigDecimal) z[o + 8], (BigDecimal) z[o + 9], (Boolean) z[o + 11], (String) z[o + 12]);
    }
}
