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

    /** Eine Zeile Speicherstand (Linux): Rechner, Test-JVM, Heap, Metaspace, Docker-Container. */
    static void speicherZeile(String anlass) {
        if (!System.getProperty("os.name", "").startsWith("Linux")) {
            return;
        }
        StringBuilder z = new StringBuilder("=== SPEICHER ").append(anlass).append(':');
        try {
            for (String zeile : Files.readAllLines(Path.of("/proc/meminfo"))) {
                if (zeile.startsWith("MemTotal") || zeile.startsWith("MemAvailable") || zeile.startsWith("SwapTotal")
                        || zeile.startsWith("SwapFree")) {
                    z.append(' ').append(zeile.replaceAll("\\s+", ""));
                }
            }
            for (String zeile : Files.readAllLines(Path.of("/proc/self/status"))) {
                if (zeile.startsWith("VmRSS") || zeile.startsWith("VmHWM") || zeile.startsWith("Threads")) {
                    z.append(" jvm.").append(zeile.replaceAll("\\s+", ""));
                }
            }
            for (var pool : ManagementFactory.getMemoryPoolMXBeans()) {
                if (pool.getName().contains("Metaspace") || pool.getName().contains("Class")) {
                    z.append(' ').append(pool.getName().replace(' ', '_')).append('=')
                            .append(pool.getUsage().getCommitted() >> 20).append("MB");
                }
            }
            for (String ort : new String[] {"/", "/tmp", "/var/lib/docker", "/mnt", "."}) {
                try {
                    var speicher = Files.getFileStore(Path.of(ort));
                    z.append(" frei[").append(ort).append("]=").append(speicher.getUsableSpace() >> 20).append("MB");
                } catch (Exception e) {
                    // Ort fehlt oder nicht lesbar
                }
            }
            var heap = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage();
            z.append(" heap=").append(heap.getUsed() >> 20).append('/').append(heap.getCommitted() >> 20)
                    .append('/').append(heap.getMax() >> 20).append("MB");
            Process docker = new ProcessBuilder("docker", "stats", "--no-stream", "--format", "{{.Name}}={{.MemUsage}}")
                    .redirectErrorStream(true).start();
            if (docker.waitFor(15, java.util.concurrent.TimeUnit.SECONDS)) {
                z.append(" docker[").append(new String(docker.getInputStream().readAllBytes(), StandardCharsets.UTF_8)
                        .replaceAll("\\s*/\\s*[0-9.]+[A-Za-z]+", "").replace('\n', ' ').trim()).append(']');
            } else {
                docker.destroyForcibly();
            }
        } catch (Exception e) {
            z.append(" Fehler ").append(e);
        }
        System.out.println(z);
    }

    /** Tastet bis {@code fertig} alle 500 ms Speicher, Last und die grössten Prozesse ab (Linux, CI-Diagnose). */
    static void abtasten(java.util.concurrent.Future<?> fertig) {
        if (!System.getProperty("os.name", "").startsWith("Linux")) {
            return;
        }
        Thread.ofPlatform().daemon().name("haenger-abtaster").start(() -> {
            long ende = Long.MAX_VALUE;
            while (System.nanoTime() < ende) {
                if (fertig.isDone() && ende == Long.MAX_VALUE) {
                    ende = System.nanoTime() + 2_000_000_000L;
                }
                StringBuilder z = new StringBuilder("=== TAST ");
                try {
                    for (String zeile : Files.readAllLines(Path.of("/proc/meminfo"))) {
                        if (zeile.startsWith("MemAvailable") || zeile.startsWith("SwapFree")
                                || zeile.startsWith("Dirty")) {
                            z.append(zeile.replaceAll("\\s+", "")).append(' ');
                        }
                    }
                    z.append("load=").append(Files.readString(Path.of("/proc/loadavg")).trim());
                    Process ps = new ProcessBuilder("ps", "-eo", "pid,rss,pcpu,nlwp,comm", "--sort=-rss", "--no-headers")
                            .redirectErrorStream(true).start();
                    String[] zeilen = new String(ps.getInputStream().readAllBytes(), StandardCharsets.UTF_8).split("\n");
                    z.append(" prozesse=").append(zeilen.length).append(" top:");
                    for (int i = 0; i < Math.min(6, zeilen.length); i++) {
                        z.append(" [").append(zeilen[i].trim().replaceAll("\\s+", " ")).append(']');
                    }
                } catch (Exception e) {
                    z.append(" Fehler ").append(e);
                }
                System.out.println(z);
                try {
                    Thread.sleep(500);
                } catch (InterruptedException e) {
                    return;
                }
            }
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
                sleep "$4"; [ -e "$2" ] && exit 0
                d=target/surefire-reports/TEST-HaengerExtern.xml
                { echo '<?xml version="1.0" encoding="UTF-8"?><testsuite name="HaengerExtern" tests="0"><system-out><![CDATA['
                  echo "=== HAENGER-EXTERN $(date -u +%T) Test-JVM $1 Maven $3"
                  for p in "$1" "$3"; do echo "--- Threads $p"
                  for t in /proc/"$p"/task/*; do echo "$t $(cat "$t"/comm) $(cat "$t"/wchan) $(cut -d' ' -f3 "$t"/stat)"; done
                  echo "--- fd $p"; ls -l /proc/"$p"/fd 2>&1 | head -12; done
                  echo '--- Prozesse'; ps -eo pid,ppid,stat,wchan:40,etime,time,args --forest | cut -c1-220
                  echo '--- jstack Maven'; timeout 40 jstack "$3"
                  echo '--- jstack Test-JVM'; timeout 40 jstack -l "$1"
                  echo ']]></system-out></testsuite>'; } > "$d" 2>&1
                timeout 10 sh -c "cat '$d' > /proc/$3/fd/1" 2>/dev/null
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
