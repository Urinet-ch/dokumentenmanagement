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
import java.util.Properties;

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

    /**
     * Startet einen Wächter ausserhalb dieser JVM: Steht sie selbst still (kein Java-Thread läuft mehr), hält er nach
     * {@code sekunden} die Kernel-Wartestellen aller Threads von Test-JVM und Maven sowie {@code jstack} fest, schreibt
     * das nach {@code TEST-HaengerExtern.xml} und beendet die Test-JVM. Existiert {@code fertig}, endet er still.
     */
    static void externerWaechter(Path fertig, long sekunden) {
        if (!System.getProperty("os.name", "").startsWith("Linux")) {
            return;
        }
        long fork = ProcessHandle.current().pid();
        long maven = ProcessHandle.current().parent().map(ProcessHandle::pid).orElse(-1L);
        String skript = """
                sleep "$4"; [ -e "$2" ] && exit 0; kill -0 "$1" 2>/dev/null || exit 0
                d=target/surefire-reports/TEST-HaengerExtern.xml
                { echo '<?xml version="1.0" encoding="UTF-8"?><testsuite name="HaengerExtern" tests="0"><system-out><![CDATA['
                  date -u; for p in "$1" "$3"; do echo "--- Threads $p"; ps -L -o pid,tid,stat,wchan:40,time,comm -p "$p"
                  for t in /proc/"$p"/task/*; do echo "$t $(cat "$t"/comm) $(cat "$t"/wchan) $(cut -d' ' -f3 "$t"/stat)"; done
                  echo "--- fd $p"; ls -l /proc/"$p"/fd 2>&1 | head -40; done
                  echo '--- Prozesse'; ps -eo pid,ppid,stat,wchan:40,etime,time,args --forest
                  echo '--- jstack Test-JVM'; timeout 40 jstack -l "$1"
                  echo '--- jstack Maven'; timeout 40 jstack "$3"
                  echo ']]></system-out></testsuite>'; } > "$d" 2>&1
                timeout 5 sh -c "echo '=== HAENGER-EXTERN: Befund in '$d; head -c 20000 '$d'" > /proc/"$3"/fd/1 2>/dev/null
                kill -9 "$1"
                """;
        try {
            new ProcessBuilder("sh", "-c", skript, "haenger", Long.toString(fork), fertig.toString(),
                    Long.toString(maven), Long.toString(sekunden))
                    .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        } catch (Exception e) {
            // ohne externen Wächter bleibt der Java-Wächter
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
