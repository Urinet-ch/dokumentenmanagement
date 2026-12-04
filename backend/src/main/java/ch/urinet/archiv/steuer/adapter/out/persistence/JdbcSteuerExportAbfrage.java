package ch.urinet.archiv.steuer.adapter.out.persistence;

import ch.urinet.archiv.steuer.application.SteuerExportAbfrage;
import ch.urinet.archiv.steuer.application.SteuerExportZeile;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@ApplicationScoped
@Transactional(Transactional.TxType.MANDATORY)
public class JdbcSteuerExportAbfrage implements SteuerExportAbfrage {
    private final EntityManager entityManager;

    public JdbcSteuerExportAbfrage(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public List<SteuerExportZeile> laden(int steuerjahr, String kategorie) {
        String sql = """
                select v.steuerjahr, v.kategorie_code, v.kategorie_name, d.datum, d.partner_name, v.betrag_uebernommen,
                       v.waehrung, v.status, d.id, v.teilbetrag, v.begruendung
                from steuer_markierung m
                join lateral (select * from steuer_markierung_version where markierung_id = m.id
                              order by version desc limit 1) v on true
                join dokument d on d.id = m.dokument_id
                where v.status = 'BESTAETIGT' and d.status = 'ARCHIVIERT' and v.steuerjahr = :jahr
                """ + (kategorie == null ? "" : " and v.kategorie_code = :kategorie")
                + " order by v.kategorie_code, d.datum nulls last, d.id, m.id";
        var abfrage = entityManager.createNativeQuery(sql).setParameter("jahr", steuerjahr);
        if (kategorie != null) {
            abfrage.setParameter("kategorie", kategorie);
        }
        @SuppressWarnings("unchecked")
        List<Object[]> resultate = abfrage.getResultList();
        return resultate.stream().map(z -> new SteuerExportZeile(((Number) z[0]).intValue(), (String) z[1],
                (String) z[2], z[3] == null ? null : z[3] instanceof LocalDate d ? d : ((Date) z[3]).toLocalDate(),
                (String) z[4], (BigDecimal) z[5], ((String) z[6]).strip(), (String) z[7], (UUID) z[8],
                (Boolean) z[9], (String) z[10])).toList();
    }
}
