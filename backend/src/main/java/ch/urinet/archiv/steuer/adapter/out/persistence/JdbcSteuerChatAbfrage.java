package ch.urinet.archiv.steuer.adapter.out.persistence;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.steuer.application.SteuerChatAbfrage;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@ApplicationScoped
@Transactional(Transactional.TxType.MANDATORY)
public class JdbcSteuerChatAbfrage implements SteuerChatAbfrage {
    private static final Duration ABFRAGEZEITGRENZE = Duration.ofSeconds(30);
    private final Instance<EntityManager> datenbank;

    public JdbcSteuerChatAbfrage(Instance<EntityManager> datenbank) {
        this.datenbank = datenbank;
    }

    @Override
    public List<Zeile> laden(int jahr, String kategorie, boolean alleUnbestaetigtenSichtbar) {
        String sql = """
                with basis as (
                    select d.id, d.titel, d.bestaetigt, d.datum, d.partner_name, v.kategorie_code, v.kategorie_name,
                           v.betrag_uebernommen, v.waehrung, m.id markierung_id
                    from steuer_markierung m
                    join lateral (select * from steuer_markierung_version where markierung_id = m.id
                                  order by version desc limit 1) v on true
                    join dokument d on d.id = m.dokument_id
                    where v.status = 'BESTAETIGT' and d.status = 'ARCHIVIERT'
                      and v.steuerjahr = :jahr
                """ + (kategorie == null ? "" : " and v.kategorie_code = :kategorie") + """
                ), summen as (
                    select kategorie_code, waehrung, sum(betrag_uebernommen) summe, count(*) anzahl
                    from basis group by kategorie_code, waehrung
                ), stand as (select count(distinct id) belege,
                                    count(*) treffer,
                                    count(*) filter (where bestaetigt is null) verborgen from basis),
                treffer as (select * from basis order by kategorie_code, waehrung, id limit :maxTreffer)
                select b.id, b.titel, s.kategorie_code, b.kategorie_name, b.betrag_uebernommen, s.waehrung,
                       s.summe, s.anzahl, stand.belege, stand.treffer, false, b.datum, b.partner_name
                from summen s left join treffer b
                  on s.kategorie_code = b.kategorie_code and s.waehrung = b.waehrung
                cross join stand
                where :alle or stand.verborgen = 0
                union all
                select null, null, null, null, null, null, null, null, null, null, true, null, null
                from stand where not :alle and stand.verborgen > 0
                order by 3, 6, 1
                """;
        EntityManager em = datenbank.get();
        em.createNativeQuery("select set_config('statement_timeout', :ms, true)")
                .setParameter("ms", Long.toString(ABFRAGEZEITGRENZE.toMillis())).getSingleResult();
        var abfrage = em.createNativeQuery(sql).setParameter("jahr", jahr)
                .setParameter("maxTreffer", SteuerChatAbfrage.MAX_TREFFER)
                .setParameter("alle", alleUnbestaetigtenSichtbar);
        if (kategorie != null) {
            abfrage.setParameter("kategorie", kategorie);
        }
        @SuppressWarnings("unchecked")
        List<Object[]> zeilen = abfrage.getResultList();
        if (!zeilen.isEmpty() && Boolean.TRUE.equals(zeilen.getFirst()[10])) {
            throw new FachFehler(Fehlercode.NICHT_ERLAUBT);
        }
        return zeilen.stream().map(z -> new Zeile((UUID) z[0], (String) z[1], (String) z[2], (String) z[3],
                (BigDecimal) z[4], ((String) z[5]).strip(), (BigDecimal) z[6], ((Number) z[7]).longValue(),
                ((Number) z[8]).longValue(), ((Number) z[9]).longValue(), z[11] == null ? null
                : z[11] instanceof LocalDate datum ? datum : ((Date) z[11]).toLocalDate(), (String) z[12])).toList();
    }
}
