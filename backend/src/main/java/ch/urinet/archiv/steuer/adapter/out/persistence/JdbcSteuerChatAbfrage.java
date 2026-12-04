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
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@ApplicationScoped
@Transactional(Transactional.TxType.MANDATORY)
public class JdbcSteuerChatAbfrage implements SteuerChatAbfrage {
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
                                    count(*) filter (where bestaetigt is null) verborgen from basis)
                select b.id, b.titel, b.kategorie_code, b.kategorie_name, b.betrag_uebernommen, b.waehrung,
                       s.summe, s.anzahl, stand.belege, false, b.datum, b.partner_name
                from basis b join summen s on s.kategorie_code = b.kategorie_code and s.waehrung = b.waehrung
                cross join stand
                where :alle or stand.verborgen = 0
                union all
                select null, null, null, null, null, null, null, null, null, true, null, null
                from stand where not :alle and stand.verborgen > 0
                order by 3, 6, 1
                """;
        var abfrage = datenbank.get().createNativeQuery(sql).setParameter("jahr", jahr)
                .setParameter("alle", alleUnbestaetigtenSichtbar);
        if (kategorie != null) {
            abfrage.setParameter("kategorie", kategorie);
        }
        @SuppressWarnings("unchecked")
        List<Object[]> zeilen = abfrage.getResultList();
        if (!zeilen.isEmpty() && Boolean.TRUE.equals(zeilen.getFirst()[9])) {
            throw new FachFehler(Fehlercode.NICHT_ERLAUBT);
        }
        return zeilen.stream().map(z -> new Zeile((UUID) z[0], (String) z[1], (String) z[2], (String) z[3],
                (BigDecimal) z[4], ((String) z[5]).strip(), (BigDecimal) z[6], ((Number) z[7]).longValue(),
                ((Number) z[8]).longValue(), z[10] == null ? null
                : z[10] instanceof LocalDate datum ? datum : ((Date) z[10]).toLocalDate(), (String) z[11])).toList();
    }
}
