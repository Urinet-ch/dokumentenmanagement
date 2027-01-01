package ch.urinet.archiv.steuerunterlagen.adapter.out.persistence;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.steuerunterlagen.application.JahresfreigabeRepository;
import ch.urinet.archiv.steuerunterlagen.domain.Jahresfreigabe;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import jakarta.transaction.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

/** Persisteert jaarfreigaven append-only in het schema van de huidige, uit het token afgeleide Mandant. */
@ApplicationScoped
@Transactional(Transactional.TxType.MANDATORY)
public class JdbcJahresfreigabeRepository implements JahresfreigabeRepository {

    private final Instance<EntityManager> em;

    public JdbcJahresfreigabeRepository(Instance<EntityManager> em) {
        this.em = em;
    }

    @Override
    public Optional<Jahresfreigabe> letzterStand(int jahr, String treuhaenderId) {
        @SuppressWarnings("unchecked")
        List<Object[]> zeilen = em.get().createNativeQuery("""
                select mandant, freigegeben_von, freigegeben_am, widerrufen_von, widerrufen_am
                from steuer_jahresfreigabe
                where jahr = :jahr and treuhaender_id = :treuhaender
                order by id desc
                limit 1
                """).setParameter("jahr", jahr).setParameter("treuhaender", treuhaenderId).getResultList();
        return zeilen.stream().findFirst().map(z -> new Jahresfreigabe(
                (String) z[0], jahr, treuhaenderId, (String) z[1], zeit(z[2]),
                (String) z[3], z[4] == null ? null : zeit(z[4])));
    }

    @Override
    public List<Jahresfreigabe> aktiveFreigaben(MandantCode mandant) {
        @SuppressWarnings("unchecked")
        List<Object[]> zeilen = em.get().createNativeQuery("""
                with letzte as (
                    select distinct on (treuhaender_id, jahr)
                        mandant, jahr, treuhaender_id, freigegeben_von, freigegeben_am,
                        widerrufen_von, widerrufen_am
                    from steuer_jahresfreigabe
                    where mandant = :mandant
                    order by treuhaender_id, jahr, id desc
                )
                select mandant, jahr, treuhaender_id, freigegeben_von, freigegeben_am,
                       widerrufen_von, widerrufen_am
                from letzte
                where widerrufen_am is null
                order by jahr desc, treuhaender_id
                """).setParameter("mandant", mandant.wert()).getResultList();
        return zeilen.stream().map(z -> new Jahresfreigabe(
                (String) z[0], ((Number) z[1]).intValue(), (String) z[2], (String) z[3], zeit(z[4]),
                (String) z[5], z[6] == null ? null : zeit(z[6]))).toList();
    }

    @Override
    public void freigeben(MandantCode mandant, int jahr, String treuhaenderId, String akteur, Instant zeit) {
        sperren(jahr, treuhaenderId);
        if (letzterStand(jahr, treuhaenderId).filter(Jahresfreigabe::aktiv).isPresent()) {
            return;
        }
        em.get().createNativeQuery("""
                insert into steuer_jahresfreigabe
                    (mandant, jahr, treuhaender_id, freigegeben_von, freigegeben_am)
                values (:mandant, :jahr, :treuhaender, :akteur, :zeit)
                """).setParameter("mandant", mandant.wert()).setParameter("jahr", jahr)
                .setParameter("treuhaender", treuhaenderId).setParameter("akteur", akteur)
                .setParameter("zeit", zeit).executeUpdate();
    }

    @Override
    public void widerrufen(MandantCode mandant, int jahr, String treuhaenderId, String akteur, Instant zeit) {
        sperren(jahr, treuhaenderId);
        Optional<Jahresfreigabe> stand = letzterStand(jahr, treuhaenderId);
        em.get().createNativeQuery("""
                insert into steuer_jahresfreigabe
                    (mandant, jahr, treuhaender_id, freigegeben_von, freigegeben_am, widerrufen_von, widerrufen_am)
                values (:mandant, :jahr, :treuhaender, :freigegebenVon, :freigegebenAm, :akteur, :zeit)
                """).setParameter("mandant", mandant.wert()).setParameter("jahr", jahr)
                .setParameter("treuhaender", treuhaenderId)
                .setParameter("freigegebenVon", stand.map(Jahresfreigabe::freigegebenVon).orElse(akteur))
                .setParameter("freigegebenAm", stand.map(Jahresfreigabe::freigegebenAm).orElse(zeit))
                .setParameter("akteur", akteur)
                .setParameter("zeit", zeit).executeUpdate();
    }

    private void sperren(int jahr, String treuhaenderId) {
        em.get().createNativeQuery("""
                select pg_advisory_xact_lock(hashtextextended(
                    current_schema() || ':steuer-jahresfreigabe:' || :jahr || ':' || :treuhaender, 0))
                """).setParameter("jahr", jahr).setParameter("treuhaender", treuhaenderId).getSingleResult();
    }

    private static Instant zeit(Object wert) {
        if (wert instanceof Instant instant) {
            return instant;
        }
        if (wert instanceof OffsetDateTime offsetDateTime) {
            return offsetDateTime.toInstant();
        }
        if (wert instanceof Timestamp timestamp) {
            return timestamp.toInstant();
        }
        throw new IllegalStateException("Zeitpunkt der Jahresfreigabe hat ein unerwartetes Datenbankformat");
    }
}
