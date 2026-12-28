package ch.urinet.archiv.integration.adapter.out.persistence;

import org.hibernate.resource.jdbc.spi.StatementInspector;

public class ListenAbfragenStatementInspector implements StatementInspector {

    @Override
    public String inspect(String sql) {
        ListenAbfragenMessung.zaehlenInAktiverAnfrage(sql);
        return sql;
    }
}
