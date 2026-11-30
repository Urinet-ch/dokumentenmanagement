package ch.urinet.archiv.vollstaendigkeit.adapter.out.persistence;

import ch.urinet.archiv.vollstaendigkeit.application.VollstaendigkeitBegruendungen;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import jakarta.transaction.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;

@ApplicationScoped
@Transactional(Transactional.TxType.MANDATORY)
public class JpaVollstaendigkeitBegruendungen implements VollstaendigkeitBegruendungen {

    private final Instance<EntityManager> em;

    public JpaVollstaendigkeitBegruendungen(Instance<EntityManager> em) {
        this.em = em;
    }

    @Override
    public List<Eintrag> aktive(int geschaeftsjahr) {
        @SuppressWarnings("unchecked")
        List<Object[]> zeilen = em.get().createNativeQuery("""
                select regel_code, schluessel, text, benutzer, zeit
                from luecke_begruendung
                where geschaeftsjahr = :jahr and zurueckgezogen is null
                """).setParameter("jahr", geschaeftsjahr).getResultList();
        return zeilen.stream().map(z -> new Eintrag(
                new Schluessel((String) z[0], geschaeftsjahr, (String) z[1]), (String) z[2], (String) z[3],
                zeit(z[4]))).toList();
    }

    @Override
    public boolean anlegen(Schluessel schluessel, String text, String benutzer) {
        Query abfrage = em.get().createNativeQuery("""
                insert into luecke_begruendung (regel_code, geschaeftsjahr, schluessel, text, benutzer, zeit)
                values (:regel, :jahr, :luecke, :text, :benutzer,
                    greatest(clock_timestamp(), coalesce(
                        (select max(zeit) + interval '1 microsecond' from luecke_begruendung
                         where regel_code = :regel and geschaeftsjahr = :jahr and schluessel = :luecke),
                        clock_timestamp())))
                on conflict do nothing
                """).setParameter("text", text).setParameter("benutzer", benutzer);
        return schluessel(abfrage, schluessel).executeUpdate() == 1;
    }

    @Override
    public boolean zurueckziehen(Schluessel schluessel) {
        Query abfrage = em.get().createNativeQuery("""
                update luecke_begruendung set zurueckgezogen = greatest(clock_timestamp(), zeit)
                where regel_code = :regel and geschaeftsjahr = :jahr and schluessel = :luecke
                  and zurueckgezogen is null
                """);
        return schluessel(abfrage, schluessel).executeUpdate() == 1;
    }

    private static Query schluessel(Query abfrage, Schluessel schluessel) {
        return abfrage.setParameter("regel", schluessel.regel()).setParameter("jahr", schluessel.geschaeftsjahr())
                .setParameter("luecke", schluessel.luecke());
    }

    private static Instant zeit(Object wert) {
        if (wert instanceof OffsetDateTime zeit) {
            return zeit.toInstant();
        }
        if (wert instanceof Timestamp zeit) {
            return zeit.toInstant();
        }
        if (wert instanceof Instant zeit) {
            return zeit;
        }
        throw new IllegalStateException("Unerwarteter Ergebnistyp für Zeitstempel: " + wert.getClass().getName());
    }
}
