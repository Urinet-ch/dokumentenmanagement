package ch.urinet.archiv.ki.adapter.out.persistence;

import ch.urinet.archiv.ki.application.chat.SteuerfreigabenImChat;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;

@ApplicationScoped
@Transactional(Transactional.TxType.MANDATORY)
public class JdbcSteuerfreigabenImChat implements SteuerfreigabenImChat {
    private final Instance<EntityManager> datenbank;

    public JdbcSteuerfreigabenImChat(Instance<EntityManager> datenbank) {
        this.datenbank = datenbank;
    }

    @Override
    public boolean hatAktiveFreigabe(String benutzerId) {
        return (Boolean) datenbank.get().createNativeQuery("""
                select exists (
                    select 1 from steuer_jahresfreigabe f
                    where f.treuhaender_id = :benutzer and f.widerrufen_am is null
                      and not exists (
                          select 1 from steuer_jahresfreigabe neuer
                          where neuer.treuhaender_id = f.treuhaender_id
                            and neuer.jahr = f.jahr and neuer.id > f.id
                      )
                )
                """).setParameter("benutzer", benutzerId).getSingleResult();
    }
}
