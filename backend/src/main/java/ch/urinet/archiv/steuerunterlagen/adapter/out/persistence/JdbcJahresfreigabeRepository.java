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
import java.util.Set;
import java.util.stream.Collectors;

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
    public Set<Integer> freigegebeneJahre(MandantCode mandant, String treuhaenderId) {
        @SuppressWarnings("unchecked")
        List<Integer> jahre = em.get().createNativeQuery("""
                select jahr from (
                    select distinct on (jahr) jahr, widerrufen_am
                    from steuer_jahresfreigabe
                    where mandant = :mandant and treuhaender_id = :treuhaender
                    order by jahr, id desc
                ) letzte_freigabe
                where widerrufen_am is null
                """).setParameter("mandant", mandant.wert()).setParameter("treuhaender", treuhaenderId)
                .getResultList();
        return jahre.stream().collect(Collectors.toUnmodifiableSet());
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
        Optional<Jahresfreigabe> stand = letzterStand(jahr, treuhaenderId).filter(Jahresfreigabe::aktiv);
        if (stand.isEmpty()) {
            return;
        }
        Jahresfreigabe freigabe = stand.get();
        em.get().createNativeQuery("""
                insert into steuer_jahresfreigabe
                    (mandant, jahr, treuhaender_id, freigegeben_von, freigegeben_am, widerrufen_von, widerrufen_am)
                values (:mandant, :jahr, :treuhaender, :freigegebenVon, :freigegebenAm, :akteur, :zeit)
                """).setParameter("mandant", mandant.wert()).setParameter("jahr", jahr)
                .setParameter("treuhaender", treuhaenderId).setParameter("freigegebenVon", freigabe.freigegebenVon())
                .setParameter("freigegebenAm", freigabe.freigegebenAm()).setParameter("akteur", akteur)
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
