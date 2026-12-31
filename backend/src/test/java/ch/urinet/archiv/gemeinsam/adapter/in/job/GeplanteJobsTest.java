package ch.urinet.archiv.gemeinsam.adapter.in.job;

import com.cronutils.model.Cron;
import com.cronutils.model.CronType;
import com.cronutils.model.definition.CronDefinitionBuilder;
import com.cronutils.model.time.ExecutionTime;
import com.cronutils.parser.CronParser;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.AccessTarget.CodeUnitAccessTarget;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaCodeUnit;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import ch.urinet.archiv.mandant.application.MandantKontext;
import io.quarkus.runtime.StartupEvent;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.event.Observes;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Geplante Jobs greifen erst nach der Migration der Mandanten-Schemas auf Mandanten-Daten zu (design.md «Mandant»,
 * «Start und Migration»): Jeder {@code @Scheduled}-Takt überspringt sich bis dahin über {@link VorMigrationUeberspringen},
 * und keine Klasse mit geplantem Job holt beim Start über {@link StartupEvent} etwas nach. Ausgenommen ist nur, wer
 * keine Mandanten-Daten liest. Ein Takt, der (auch über Dritte) {@link MandantKontext} erreicht, arbeitet in einem
 * eigenen Thread ohne den Request-Kontext des Schedulers ({@link TaktThread}; Befund prod 13.11.2026, Spec 02
 * design.md «Umsetzung (Aufgabe 6.1)»).
 */
@AnalyzeClasses(packages = "ch.urinet.archiv", importOptions = ImportOption.DoNotIncludeTests.class)
class GeplanteJobsTest {

    private static final Pattern CRON_EINSTELLUNG = Pattern.compile("^\\$\\{([^}]+)}$");

    /** Wächter der Keycloak-Bereitschaft: liest keine Mandanten-Daten und soll die Selbstheilung nicht verzögern. */
    private static final String OIDC_WAECHTER = "ch.urinet.archiv.gemeinsam.adapter.in.health.OidcBereitschaftWaechter";

    /** Start-Beobachter in Klassen mit geplantem Job, die keine Mandanten-Daten lesen. */
    private static final Set<String> START_OHNE_MANDANTEN_DATEN =
            Set.of("ch.urinet.archiv.verarbeitung.adapter.in.job.AuftragPoller.beimStart");

    /**
     * Takte, deren Mandanten-Arbeit der {@code AuftragArbeiter} selbst in eigenen Threads ohne Request-Kontext startet
     * (Handler und Hooks nach dem letzten Fehlversuch).
     */
    private static final Set<String> EIGENE_THREADS = Set.of(
            "ch.urinet.archiv.verarbeitung.adapter.in.job.AuftragPoller",
            "ch.urinet.archiv.verarbeitung.adapter.in.job.AuftragAufraeumer");

    /** Nur Implementierungen eigener Typen zählen; die fremder ({@code Runnable}, {@code Supplier}) nicht. */
    private static final String EIGENE_PAKETE = "ch.urinet.archiv.";

    private static final DescribedPredicate<JavaMethod> GEPLANT =
            DescribedPredicate.describe("@Scheduled", m -> m.isAnnotatedWith(Scheduled.class));

    @ArchTest
    static final ArchRule jobsWartenAufMigration = methods().that().areAnnotatedWith(Scheduled.class)
            .and().areDeclaredInClassesThat().doNotHaveFullyQualifiedName(OIDC_WAECHTER)
            .should(new ArchCondition<>("bis zur Migration übersprungen werden (skipExecutionIf = VorMigrationUeberspringen)") {
                @Override
                public void check(JavaMethod methode, ConditionEvents events) {
                    Class<?> praedikat = methode.reflect().getAnnotation(Scheduled.class).skipExecutionIf();
                    events.add(new SimpleConditionEvent(methode, praedikat == VorMigrationUeberspringen.class,
                            methode.getFullName() + " hat skipExecutionIf=" + praedikat.getSimpleName()));
                }
            });

    @ArchTest
    static final ArchRule jobsHolenNichtBeimStartNach = methods()
            .that().areDeclaredInClassesThat().containAnyMethodsThat(GEPLANT)
            .and().areDeclaredInClassesThat().doNotHaveFullyQualifiedName(OIDC_WAECHTER)
            .should(new ArchCondition<>("nicht StartupEvent beobachten (Nachholen über SchemasBereit)") {
                @Override
                public void check(JavaMethod methode, ConditionEvents events) {
                    boolean startBeobachter = methode.getParameters().stream()
                            .anyMatch(p -> p.getRawType().isEquivalentTo(StartupEvent.class)
                                    && p.isAnnotatedWith(Observes.class));
                    String name = methode.getOwner().getName() + "." + methode.getName();
                    events.add(new SimpleConditionEvent(methode,
                            !startBeobachter || START_OHNE_MANDANTEN_DATEN.contains(name),
                            methode.getFullName() + " beobachtet StartupEvent"));
                }
            });

    @ArchTest
    static final ArchRule mandantenTakteImEigenenThread = methods().that().areAnnotatedWith(Scheduled.class)
            .should(arbeitMitMandantKontextUeberTaktThread());

    /**
     * Ein Takt erreicht {@link MandantKontext}, wenn ein Aufruf oder eine Methodenreferenz aus der {@code @Scheduled}-
     * Methode, auch über weitere Aufrufe, eine Methode von {@code MandantKontext} trifft. Ein Aufruf über ein eigenes
     * Interface (Port) oder eine überschreibbare Methode führt auch zu den Implementierungen in Unterklassen, denn zur
     * Laufzeit läuft der Adapter (Review PR #130, z. B. {@code DbFestgehalteneManifeste implements
     * FestgehalteneManifeste}). Gefolgt wird Aufrufen, nicht Klassenabhängigkeiten: Eine Konstante oder statische
     * Hilfsmethode einer Klasse macht deren Kollaborateure nicht erreichbar (sonst träfe es {@code UeberwachungsTakt}
     * über {@code ManifestErzeugen.TYP}).
     */
    static ArchCondition<JavaMethod> arbeitMitMandantKontextUeberTaktThread() {
        return new ArchCondition<>("Arbeit mit MandantKontext (auch über Ports) über TaktThread ausführen") {
            @Override
            public void check(JavaMethod methode, ConditionEvents events) {
                boolean taktThread = methode.getMethodCallsFromSelf().stream()
                        .anyMatch(aufruf -> aufruf.getTargetOwner().isEquivalentTo(TaktThread.class));
                events.add(new SimpleConditionEvent(methode,
                        !erreichtMandantKontext(methode) || taktThread
                                || EIGENE_THREADS.contains(methode.getOwner().getName()),
                        methode.getFullName() + " erreicht MandantKontext im Scheduler-Thread"));
            }
        };
    }

    private static boolean erreichtMandantKontext(JavaCodeUnit start) {
        Set<JavaCodeUnit> gesehen = new HashSet<>(Set.of(start));
        Deque<JavaCodeUnit> offen = new ArrayDeque<>(gesehen);
        while (!offen.isEmpty()) {
            JavaCodeUnit einheit = offen.pop();
            List<CodeUnitAccessTarget> ziele = Stream.concat(einheit.getCallsFromSelf().stream(),
                    einheit.getCodeUnitReferencesFromSelf().stream()).<CodeUnitAccessTarget>map(z -> z.getTarget())
                    .toList();
            for (CodeUnitAccessTarget ziel : ziele) {
                if (ziel.getOwner().isEquivalentTo(MandantKontext.class)) {
                    return true;
                }
                Stream.concat(ziel.resolveMember().stream(), implementierungen(ziel))
                        .filter(gesehen::add).forEach(offen::push);
            }
        }
        return false;
    }

    /** Überschreibungen in Unterklassen bzw. Implementierungen; nur eigene Typen, nicht {@code Runnable} & Co. */
    private static Stream<JavaCodeUnit> implementierungen(CodeUnitAccessTarget ziel) {
        if (!ziel.getOwner().getPackageName().startsWith(EIGENE_PAKETE)) {
            return Stream.empty();
        }
        List<String> parameter = ziel.getRawParameterTypes().stream().map(JavaClass::getName).toList();
        return ziel.getOwner().getAllSubclasses().stream()
                .flatMap(unterklasse -> unterklasse.tryGetCodeUnitWithParameterTypeNames(ziel.getName(), parameter)
                        .stream());
    }

    /** Gegenprobe: Ein Takt, der Mandanten-Arbeit nur über einen Port erreicht, fällt ohne TaktThread durch. */
    @Test
    void gegenprobeUeberPort() {
        JavaClasses klassen = new ClassFileImporter().importClasses(Port.class, PortAdapter.class, TaktUeberPort.class,
                TaktUeberPortImEigenenThread.class, MandantKontext.class, TaktThread.class);

        // die Proben tragen kein @Scheduled, sonst würde Quarkus sie in den Szenarien als Takte einplanen
        assertThat(methods().that().haveName("takt").should(arbeitMitMandantKontextUeberTaktThread())
                .evaluate(klassen).getFailureReport().getDetails())
                .singleElement().asString().contains(TaktUeberPort.class.getName() + ".takt()");
    }

    @Test
    void cronJobsNutzenZuercherZeitUndMandantentakteUeberspringenUeberlappungen() {
        JavaClasses klassen = new ClassFileImporter()
                .withImportOption(new ImportOption.DoNotIncludeTests())
                .importPackages("ch.urinet.archiv");
        List<JavaMethod> methoden = klassen.stream()
                .flatMap(klasse -> klasse.getMethods().stream())
                .filter(methode -> methode.isAnnotatedWith(Scheduled.class))
                .toList();
        List<Scheduled> cronZeitplaene = methoden.stream()
                .map(methode -> methode.reflect().getAnnotation(Scheduled.class))
                .filter(zeitplan -> !zeitplan.cron().isBlank())
                .toList();

        assertThat(cronZeitplaene).isNotEmpty()
                .allSatisfy(zeitplan -> assertThat(zeitplan.timeZone()).isEqualTo("Europe/Zurich"));
        List<JavaMethod> mandantenZeitplaene = methoden.stream()
                .filter(GeplanteJobsTest::erreichtMandantKontext)
                .toList();
        assertThat(mandantenZeitplaene).isNotEmpty();
        for (JavaMethod methode : mandantenZeitplaene) {
            assertThat(methode.reflect().getAnnotation(Scheduled.class).concurrentExecution())
                    .as(methode.getFullName()).isEqualTo(Scheduled.ConcurrentExecution.SKIP);
        }
    }

    @Test
    void taeglicheCronJobsLaufenAnDenZeitumstellungstagenEinmalZurOrtszeit() throws IOException {
        Properties einstellungen = new Properties();
        try (var stream = GeplanteJobsTest.class.getResourceAsStream("/application.properties")) {
            assertThat(stream).isNotNull();
            einstellungen.load(stream);
        }

        JavaClasses klassen = new ClassFileImporter()
                .withImportOption(new ImportOption.DoNotIncludeTests())
                .importPackages("ch.urinet.archiv");
        List<JavaMethod> cronJobs = klassen.stream()
                .flatMap(klasse -> klasse.getMethods().stream())
                .filter(methode -> methode.isAnnotatedWith(Scheduled.class))
                .filter(methode -> !methode.reflect().getAnnotation(Scheduled.class).cron().isBlank())
                .toList();
        int geprueftePlaene = 0;

        for (JavaMethod methode : cronJobs) {
            Scheduled zeitplan = methode.reflect().getAnnotation(Scheduled.class);
            Matcher referenz = CRON_EINSTELLUNG.matcher(zeitplan.cron());
            assertThat(referenz.matches()).as(methode.getFullName()).isTrue();
            String ausdruck = einstellungen.getProperty(referenz.group(1));
            assertThat(ausdruck).as(methode.getFullName()).isNotBlank();
            if (!istTaeglicherCron(ausdruck)) {
                continue;
            }
            geprueftePlaene++;
            assertThat(zeitplan.timeZone()).as(methode.getFullName()).isEqualTo("Europe/Zurich");
            Cron cron = new CronParser(CronDefinitionBuilder.instanceDefinitionFor(CronType.QUARTZ))
                    .parse(ausdruck);
            cron.validate();
            ZoneId zone = ZoneId.of(zeitplan.timeZone());

            for (LocalDate tag : List.of(LocalDate.of(2027, 3, 28), LocalDate.of(2027, 10, 31))) {
                Instant von = tag.atStartOfDay(zone).toInstant();
                Instant bis = tag.plusDays(1).atStartOfDay(zone).toInstant();
                List<Instant> termine = termine(cron, von, bis, zone);

                assertThat(termine).as("%s am %s".formatted(methode.getFullName(), tag)).hasSize(1);
                ZonedDateTime lokalerTermin = termine.getFirst().atZone(zone);
                String[] felder = ausdruck.split("\\s+");
                assertThat(lokalerTermin.getHour()).isEqualTo(Integer.parseInt(felder[2]));
                assertThat(lokalerTermin.getMinute()).isEqualTo(Integer.parseInt(felder[1]));
            }
        }
        assertThat(geprueftePlaene).isPositive();
    }

    private static boolean istTaeglicherCron(String ausdruck) {
        String[] felder = ausdruck.split("\\s+");
        return felder.length >= 6 && felder[3].equals("*") && felder[5].equals("?");
    }

    private static List<Instant> termine(Cron cron, Instant von, Instant bis, ZoneId zone) {
        ExecutionTime ausfuehrung = ExecutionTime.forCron(cron);
        List<Instant> termine = new ArrayList<>();
        ZonedDateTime cursor = von.minusNanos(1).atZone(zone);
        while (true) {
            var naechster = ausfuehrung.nextExecution(cursor);
            if (naechster.isEmpty()) {
                return termine;
            }
            Instant termin = naechster.get().toInstant();
            if (!termin.isBefore(bis)) {
                return termine;
            }
            if (!termin.isBefore(von)) {
                termine.add(termin);
            }
            cursor = naechster.get().plusNanos(1);
        }
    }

    interface Port {
        void arbeiten();
    }

    static class PortAdapter implements Port {
        MandantKontext kontext;

        @Override
        public void arbeiten() {
            kontext.mit(null, () -> null);
        }
    }

    static class TaktUeberPort {
        Port port;

        void takt() {
            port.arbeiten();
        }
    }

    static class TaktUeberPortImEigenenThread {
        Port port;

        void takt() {
            TaktThread.ausfuehren("probe", port::arbeiten);
        }
    }
}
