package ch.urinet.archiv.mandant;

import ch.urinet.archiv.konfiguration.application.KonfigurationsdateiVerwaltung;
import ch.urinet.archiv.mandant.application.KonfigurationSeed;
import ch.urinet.archiv.mandant.application.MandantBucket;
import ch.urinet.archiv.mandant.application.MandantDatenbank;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.application.MandantRegister;
import ch.urinet.archiv.mandant.application.MandantSchemaPruefung;
import ch.urinet.archiv.mandant.application.MandantVerwaltungsrollenSeed;
import ch.urinet.archiv.mandant.application.SeedPruefung;
import ch.urinet.archiv.mandant.domain.Mandant;
import ch.urinet.archiv.mandant.domain.MandantVerwaltungsrollen;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.Dependent;
import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Provisionierung ist ein Admin-Kommando ohne Request-Kontext. Tests rufen den Dienst oft aus einem aktiven
 * Quarkus-Testkontext auf; der Adapter führt ihn deshalb wie das Kommando auf einem frischen Thread aus, und zwar wie
 * das Kommando ({@code ArchivMain}) auf einem Plattform-Thread: Die Seed-Prüfung misst ihre Frist
 * ({@code archiv.dokumentart.seed-zeitgrenze}) dort als CPU-Zeit, in einem virtuellen Thread nur mit der Wanduhr, die
 * auch Warten auf CPU, GC-Pausen und Sperren zählt (instabile CI, «Seed ungültig für Mandant urinet», 20.11.2026).
 */
@Alternative
@Priority(1)
@Dependent
public class MandantProvisionierungTestadapter extends MandantProvisionierung {

    /** Eine Provisionierung dauert in der CI Sekunden; danach gilt sie als Hänger und wird mit Befund abgebrochen. */
    static final Duration HAENGER_FRIST = Duration.ofSeconds(Long.getLong("archiv.test.haenger-frist-s", 90));

    @Inject
    public MandantProvisionierungTestadapter(MandantRegister register, MandantDatenbank datenbank,
                                             MandantBucket bucket, KonfigurationSeed seed,
                                             KonfigurationsdateiVerwaltung konfiguration, MandantKontext kontext,
                                             MandantSchemaPruefung schemaPruefung, SeedPruefung seedPruefung,
                                             MandantVerwaltungsrollenSeed verwaltungsrollenSeed,
                                             @ConfigProperty(name = "archiv.ablage.bucket-praefix") String bucketPraefix) {
        super(register, datenbank, bucket, seed, konfiguration, kontext, schemaPruefung, seedPruefung,
                verwaltungsrollenSeed, bucketPraefix);
    }

    @Override
    public Mandant anlegen(String code, String name, String geschaeftsjahresende) {
        return anlegen(code, name, geschaeftsjahresende, Optional.empty());
    }

    @Override
    public Mandant anlegen(String code, String name, String geschaeftsjahresende,
                           Optional<MandantVerwaltungsrollen> rollen) {
        return aufFrischemThread(() -> super.anlegen(code, name, geschaeftsjahresende, rollen));
    }

    /** Führt {@code aufgabe} auf einem frischen Plattform-Thread aus und gibt Fehler unverändert weiter. */
    public static <T> T aufFrischemThread(Callable<T> aufgabe) {
        HaengerBefund.speicherZeile("vor Provisionierung");
        Path fertig = Path.of("target", "haenger-" + System.nanoTime() + ".fertig").toAbsolutePath();
        HaengerBefund.externerWaechter(fertig, HAENGER_FRIST.toSeconds() - 30);
        FutureTask<T> lauf = new FutureTask<>(() -> {
            try {
                return aufgabe.call();
            } finally {
                try {
                    Files.createDirectories(fertig.getParent());
                    Files.createFile(fertig);
                } catch (IOException e) {
                    // Wächter bricht dann die JVM ab; der Befund zeigt den Lauf
                }
            }
        });
        Thread.ofPlatform().name("mandant-provisionierung-test").start(lauf);
        HaengerBefund.abtasten(lauf);
        // Unabhängig vom wartenden Test-Thread: Hängt die ganze Ausgabe, blockiert auch dessen Meldung
        Thread.ofPlatform().daemon().name("mandant-provisionierung-waechter").start(() -> {
            try {
                lauf.get(HAENGER_FRIST.toMillis() + 15_000, TimeUnit.MILLISECONDS);
            } catch (TimeoutException e) {
                HaengerBefund.ausgeben("Wächter: Mandanten-Provisionierung nach " + HAENGER_FRIST);
                Runtime.getRuntime().halt(97);
            } catch (Exception e) {
                // Ergebnis wertet der Test-Thread aus
            }
        });
        try {
            return lauf.get(HAENGER_FRIST.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            HaengerBefund.ausgeben("Mandanten-Provisionierung nach " + HAENGER_FRIST);
            lauf.cancel(true);
            throw new IllegalStateException("Mandanten-Provisionierung hängt (" + HAENGER_FRIST + ")", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Mandanten-Provisionierung wurde unterbrochen", e);
        } catch (ExecutionException e) {
            Throwable ursache = e.getCause();
            if (ursache instanceof RuntimeException runtime) {
                throw runtime;
            }
            if (ursache instanceof Error error) {
                throw error;
            }
            throw new IllegalStateException("Mandanten-Provisionierung fehlgeschlagen", ursache);
        }
    }
}
