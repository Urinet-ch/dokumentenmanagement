package ch.urinet.archiv.sftp;

import org.apache.sshd.common.session.Session;
import org.apache.sshd.common.session.SessionListener;

import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/** Schliesst angemeldete Sitzungen nach ihrer konfigurierten Gesamtdauer. */
final class SitzungsWaechter implements SessionListener {

    private static final ScheduledExecutorService TIMER = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread thread = new Thread(r, "sftp-sitzungszeitlimit");
        thread.setDaemon(true);
        return thread;
    });

    private final Duration maxDauer;
    private final JsonLog log;
    private final ConcurrentMap<Session, ScheduledFuture<?>> laufende = new ConcurrentHashMap<>();

    SitzungsWaechter(Duration maxDauer, JsonLog log) {
        this.maxDauer = maxDauer;
        this.log = log;
    }

    @Override
    public void sessionEvent(Session session, Event event) {
        if (event == Event.Authenticated) {
            ScheduledFuture<?> timer = TIMER.schedule(() -> {
                log.ereignis("sitzung", "benutzer", session.getUsername(), "ergebnis", "zeitlimit");
                session.close(true);
            }, maxDauer.toMillis(), TimeUnit.MILLISECONDS);
            ScheduledFuture<?> vorher = laufende.putIfAbsent(session, timer);
            if (vorher != null) {
                timer.cancel(false);
            }
        }
    }

    @Override
    public void sessionClosed(Session session) {
        ScheduledFuture<?> timer = laufende.remove(session);
        if (timer != null) {
            timer.cancel(false);
        }
    }
}
