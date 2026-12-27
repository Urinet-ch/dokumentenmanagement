package ch.urinet.archiv.mandant;

import org.eclipse.microprofile.config.Config;
import org.eclipse.microprofile.config.ConfigProvider;

import java.io.FileOutputStream;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.Statement;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.TimeUnit;

/**
 * Befund bei einem hängenden Test: Thread-Stacks dieser JVM und des Maven-Prozesses, Prozessliste sowie Sitzungen und
 * wartende Sperren der Test-Datenbank (eigene Verbindung, nicht aus dem Pool). Geschrieben zuerst in eine Datei unter
 * {@code target/surefire-reports} (die CI lädt {@code TEST-*.xml} hoch), dann direkt auf die Ausgabe des
 * Maven-Prozesses (vorbei am Surefire-Kanal, falls dieser blockiert) und auf {@code System.out}.
 */
final class HaengerBefund {

    private static final Path DATEI = Path.of("target", "surefire-reports", "TEST-HaengerBefund.xml");

    private HaengerBefund() {
    }

    static synchronized void ausgeben(String anlass) {
        StringBuilder text = new StringBuilder("=== HAENGER-BEFUND: ").append(anlass).append('\n');
        threads(text);
        schreiben(text);
        long maven = ProcessHandle.current().parent().map(ProcessHandle::pid).orElse(-1L);
        befehl(text, List.of("ps", "-eo", "pid,ppid,stat,wchan:32,etime,time,args", "--forest"));
        if (maven > 0) {
            befehl(text, List.of("jstack", Long.toString(maven)));
            // Fallback: Maven schreibt den Thread-Dump selbst in seine Ausgabe (CI-Log)
            befehl(text, List.of("kill", "-3", Long.toString(maven)));
        }
        schreiben(text);
        datenbank(text);
        schreiben(text);
        nebenbei(() -> {
            if (maven > 0) {
                try (FileOutputStream aus = new FileOutputStream("/proc/" + maven + "/fd/1")) {
                    aus.write(text.toString().getBytes(StandardCharsets.UTF_8));
                }
            }
            return null;
        });
        nebenbei(() -> {
            System.out.println(text);
            System.out.flush();
            return null;
        });
    }

    private static void threads(StringBuilder text) {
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
    }

    private static void befehl(StringBuilder text, List<String> befehl) {
        text.append("--- ").append(String.join(" ", befehl)).append('\n');
        try {
            Process prozess = new ProcessBuilder(befehl).redirectErrorStream(true).start();
            byte[] ausgabe = prozess.getInputStream().readAllBytes();
            prozess.waitFor(30, TimeUnit.SECONDS);
            text.append(new String(ausgabe, StandardCharsets.UTF_8)).append('\n');
        } catch (Exception e) {
            text.append("nicht ausführbar: ").append(e).append('\n');
        }
    }

    private static void datenbank(StringBuilder text) {
        Config config = ConfigProvider.getConfig();
        text.append("--- pg_stat_activity / pg_locks\n");
        Properties zugang = new Properties();
        zugang.setProperty("user", config.getValue("quarkus.datasource.username", String.class));
        zugang.setProperty("password", config.getValue("quarkus.datasource.password", String.class));
        zugang.setProperty("loginTimeout", "10");
        zugang.setProperty("socketTimeout", "20");
        try (Connection verbindung = DriverManager.getConnection(
                config.getValue("quarkus.datasource.jdbc.url", String.class), zugang);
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
    }

    private static void tabelle(Statement befehl, StringBuilder text, String sql) throws Exception {
        try (ResultSet zeilen = befehl.executeQuery(sql)) {
            ResultSetMetaData meta = zeilen.getMetaData();
            while (zeilen.next()) {
                for (int i = 1; i <= meta.getColumnCount(); i++) {
                    text.append(meta.getColumnLabel(i)).append('=').append(zeilen.getString(i))
                            .append(i < meta.getColumnCount() ? " | " : "\n");
                }
            }
        }
    }

    private static void schreiben(StringBuilder text) {
        try {
            Files.createDirectories(DATEI.getParent());
            Files.writeString(DATEI, "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<testsuite name=\"HaengerBefund\" "
                    + "tests=\"0\"><system-out><![CDATA[\n" + text.toString().replace("]]>", "]] >")
                    + "]]></system-out></testsuite>\n");
        } catch (Exception e) {
            text.append("Datei nicht geschrieben: ").append(e).append('\n');
        }
    }

    /** Führt eine Ausgabe in einem Daemon-Thread aus und wartet höchstens 10 s: Ein blockierter Kanal hält nicht auf. */
    private static void nebenbei(java.util.concurrent.Callable<Void> ausgabe) {
        Thread thread = Thread.ofPlatform().daemon().name("haenger-befund").start(() -> {
            try {
                ausgabe.call();
            } catch (Exception e) {
                // Befund steht in der Datei
            }
        });
        try {
            thread.join(10_000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
