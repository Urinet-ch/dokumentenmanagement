package ch.urinet.archiv.mandant;

import org.junit.platform.launcher.LauncherSession;
import org.junit.platform.launcher.LauncherSessionListener;

/**
 * CI-Diagnose (Linux): tastet während des ganzen Testlaufs alle 10 s Speicher, Last und die grössten Prozesse ab,
 * damit ein Ausfall des Runners («lost communication») im Log einen Verlauf hinterlässt.
 */
public class HaengerAbtaster implements LauncherSessionListener {

    @Override
    public void launcherSessionOpened(LauncherSession session) {
        if (!System.getProperty("os.name", "").startsWith("Linux") || System.getenv("GITHUB_ACTIONS") == null) {
            return;
        }
        Thread.ofPlatform().daemon().name("haenger-abtaster-lauf").start(() -> {
            while (true) {
                System.out.println(HaengerBefund.tastZeile("=== LAUF "));
                try {
                    Thread.sleep(10_000);
                } catch (InterruptedException e) {
                    return;
                }
            }
        });
    }
}
