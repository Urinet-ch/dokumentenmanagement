package ch.urinet.archiv;

import ch.urinet.archiv.dokument.adapter.out.persistence.PanacheDokumentRepository;
import ch.urinet.archiv.dokument.adapter.out.persistence.PanacheDokumentSuche;
import ch.urinet.archiv.dokument.adapter.out.persistence.PanacheWerkzeugDaten;
import ch.urinet.archiv.export.adapter.out.persistence.JdbcExportBelege;
import ch.urinet.archiv.gemeinsam.adapter.out.persistence.KurzeAbfrage;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethodCall;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class KurzeAbfrageJitTest {

    private static final JavaClasses KLASSEN = new ClassFileImporter().importClasses(
            KurzeAbfrage.class,
            PanacheDokumentSuche.class,
            PanacheWerkzeugDaten.class,
            PanacheDokumentRepository.class,
            JdbcExportBelege.class);

    @Test
    void volltextsucheSchaltetJitInDerSichtfilterAbfrageAus() {
        assertAufruf(PanacheDokumentSuche.class, KurzeAbfrage.class, "ohneJit", "suchen");
    }

    @Test
    void chatWerkzeugeSchaltenJitFuerSichtfilterAbfragenAus() {
        JavaClass werkzeuge = KLASSEN.get(PanacheWerkzeugDaten.class);
        assertAufrufe(werkzeuge, PanacheWerkzeugDaten.class, "ohneJitFuerSichtfilter",
                "kennzahl", "offenePosten");
        assertAufruf(werkzeuge, PanacheWerkzeugDaten.class, "ohneJitFuerSichtfilter", "sicht");
        assertAufruf(werkzeuge, KurzeAbfrage.class, "ohneJit", "ohneJitFuerSichtfilter");
        assertAufrufe(werkzeuge, PanacheWerkzeugDaten.class, "sicht",
                "inhalt", "belegnummern", "folgewerte", "monate", "jahre", "belege", "fristen");
    }

    @Test
    void mehrfachSichtpruefungSchaltetJitAus() {
        JavaClass repository = KLASSEN.get(PanacheDokumentRepository.class);
        assertAufrufe(repository, KurzeAbfrage.class, "ohneJit", "finden", "sichtbareIds");
    }

    @Test
    void exportauswahlSchaltetJitInDerSichtfilterAbfrageAus() {
        assertAufruf(JdbcExportBelege.class, KurzeAbfrage.class, "ohneJit", "seite");
    }

    private static void assertAufruf(Class<?> aufrufer, Class<?> ziel, String zielMethode, String ursprungsMethode) {
        assertThat(aufrufe(KLASSEN.get(aufrufer), ziel, zielMethode)).contains(ursprungsMethode);
    }

    private static void assertAufruf(JavaClass aufrufer, Class<?> ziel, String zielMethode, String ursprungsMethode) {
        assertThat(aufrufe(aufrufer, ziel, zielMethode)).contains(ursprungsMethode);
    }

    private static void assertAufrufe(JavaClass aufrufer, Class<?> ziel, String zielMethode, String... ursprungsMethoden) {
        assertThat(aufrufe(aufrufer, ziel, zielMethode)).contains(ursprungsMethoden);
    }

    private static Set<String> aufrufe(JavaClass aufrufer, Class<?> ziel, String zielMethode) {
        return aufrufer.getMethodCallsFromSelf().stream()
                .filter(aufruf -> aufruf.getTargetOwner().getName().equals(ziel.getName()))
                .filter(aufruf -> aufruf.getName().equals(zielMethode))
                .map(JavaMethodCall::getOrigin)
                .map(methode -> methode.getName())
                .collect(Collectors.toSet());
    }
}
