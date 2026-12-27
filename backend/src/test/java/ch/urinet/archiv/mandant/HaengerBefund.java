package ch.urinet.archiv.mandant;

import org.eclipse.microprofile.config.Config;
import org.eclipse.microprofile.config.ConfigProvider;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.Statement;

/**
 * Gibt bei einem hängenden Test alle Thread-Stacks und die Sitzungen und wartenden Sperren der Test-Datenbank aus
 * (eigene Verbindung, nicht aus dem Pool), damit ein Hänger in der CI einen Befund statt eines Job-Abbruchs liefert.
 */
final class HaengerBefund {

    private HaengerBefund() {
    }

    static void ausgeben(String anlass) {
        StringBuilder text = new StringBuilder("=== HAENGER-BEFUND: ").append(anlass).append('\n');
        for (ThreadInfo info : ManagementFactory.getThreadMXBean().dumpAllThreads(true, true)) {
            text.append('"').append(info.getThreadName()).append("\" ").append(info.getThreadState());
            if (info.getLockName() != null) {
                text.append(" auf ").append(info.getLockName());
            }
            if (info.getLockOwnerName() != null) {
                text.append(" gehalten von \"").append(info.getLockOwnerName()).append('"');
            }
            text.append('\n');
            for (StackTraceElement zeile : info.getStackTrace()) {
                text.append("    at ").append(zeile).append('\n');
            }
        }
        text.append(datenbank());
        System.out.println(text);
        System.out.flush();
    }

    private static String datenbank() {
        Config config = ConfigProvider.getConfig();
        StringBuilder text = new StringBuilder("--- pg_stat_activity / pg_locks\n");
        try (Connection verbindung = DriverManager.getConnection(
                config.getValue("quarkus.datasource.jdbc.url", String.class),
                config.getValue("quarkus.datasource.username", String.class),
                config.getValue("quarkus.datasource.password", String.class));
             Statement befehl = verbindung.createStatement()) {
            tabelle(befehl, text, "select pid, usename, state, wait_event_type, wait_event, backend_xid, "
                    + "now() - xact_start as tx_dauer, pg_blocking_pids(pid) as blockiert_von, left(query, 300) "
                    + "from pg_stat_activity where datname = current_database() and pid <> pg_backend_pid()");
            tabelle(befehl, text, "select l.pid, l.locktype, l.mode, l.granted, l.relation::regclass, l.objid "
                    + "from pg_locks l where not l.granted or l.pid in (select unnest(pg_blocking_pids(w.pid)) "
                    + "from pg_locks w where not w.granted)");
        } catch (Exception e) {
            text.append("Datenbank nicht abfragbar: ").append(e).append('\n');
        }
        return text.toString();
    }

    private static void tabelle(Statement befehl, StringBuilder text, String sql) throws Exception {
        try (ResultSet zeilen = befehl.executeQuery(sql)) {
            ResultSetMetaData meta = zeilen.getMetaData();
            while (zeilen.next()) {
                for (int i = 1; i <= meta.getColumnCount(); i++) {
                    text.append(meta.getColumnLabel(i)).append('=').append(zeilen.getString(i)).append(i < meta.getColumnCount() ? " | " : "\n");
                }
            }
        }
    }
}
