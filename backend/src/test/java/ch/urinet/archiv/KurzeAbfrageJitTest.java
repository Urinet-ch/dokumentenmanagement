package ch.urinet.archiv;

import ch.urinet.archiv.dokument.adapter.out.persistence.PanacheDokumentRepository;
import ch.urinet.archiv.dokument.adapter.out.persistence.PanacheDokumentSuche;
import ch.urinet.archiv.dokument.adapter.out.persistence.PanacheWerkzeugDaten;
import ch.urinet.archiv.export.adapter.out.persistence.JdbcExportBelege;
import ch.urinet.archiv.gemeinsam.adapter.out.persistence.KurzeAbfrage;
import ch.urinet.archiv.importe.adapter.out.persistence.JdbcQuellenRegister;
import ch.urinet.archiv.sicherheit.application.SichtregelSql;
import ch.urinet.archiv.vollstaendigkeit.adapter.out.persistence.JpaVollstaendigkeitBestand;
import ch.urinet.archiv.wissen.adapter.out.persistence.JdbcWissensquelleMarkierung;
import ch.urinet.archiv.wissen.adapter.out.persistence.PanacheWissenLesenRepository;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethodCall;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class KurzeAbfrageJitTest {

    private static final JavaClasses KLASSEN = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("ch.urinet.archiv");
    private static final Map<String, String> AUSNAHMEN = Map.of(
            JpaVollstaendigkeitBestand.class.getName(),
            "führt nur Status-Zählungen aus und materialisiert keine Dokumentliste",
            JdbcQuellenRegister.class.getName(),
            "liest Quellen und deren Importläufe statt einer allgemeinen Dokumentliste",
            SichtregelSql.class.getName(),
            "baut nur SQL-Prädikate für Vertraulichkeit und führt keine Datenbankabfrage aus",
            "ch.urinet.archiv.dokument.adapter.out.persistence.SuchFilter",
            "baut nur Filterprädikate; PanacheDokumentSuche führt die Abfrage mit JIT-Abschaltung aus",
            "ch.urinet.archiv.dokument.adapter.out.persistence.VertraulichkeitFilter",
            "baut nur das Sichtbarkeitsprädikat und führt keine Datenbankabfrage aus",
            "ch.urinet.archiv.dokument.adapter.out.persistence.KennzahlSql",
            "baut SQL-Zeichenketten; PanacheWerkzeugDaten führt die Abfragen mit JIT-Abschaltung aus",
            PanacheWissenLesenRepository.class.getName(),
            "liest die versionierten Wissensseiten seitenweise oder über konkrete Kennungen",
            "ch.urinet.archiv.wissen.adapter.out.persistence.WissenSichtbarkeitSql",
            "baut nur Sichtbarkeitsprädikate für Wissensseiten und führt keine Abfrage aus",
            JdbcWissensquelleMarkierung.class.getName(),
            "liest nur die kuratierte Liste aktiver Wissensquellen");
    private static final String VERTRAULICHKEIT_FILTER =
            "ch.urinet.archiv.dokument.adapter.out.persistence.VertraulichkeitFilter";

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

    @Test
    void jedeSichtfilterKlasseSchaltetJitAusOderIstBegruendetAusgenommen() {
        AUSNAHMEN.forEach((klasse, grund) ->
                assertThat(grund).as("Ausnahme für %s", klasse).isNotBlank());
        Set<String> sichtfilterOhneJit = KLASSEN.stream()
                .filter(KurzeAbfrageJitTest::verwendetSichtfilter)
                .filter(klasse -> !schaltetJitAus(klasse))
                .map(JavaClass::getName)
                .collect(Collectors.toSet());

        assertThat(sichtfilterOhneJit)
                .as("Sichtfilterklassen ohne JIT-Abschaltung; Ausnahmen mit Begründung: %s", AUSNAHMEN)
                .containsExactlyInAnyOrderElementsOf(AUSNAHMEN.keySet());
    }

    private static boolean verwendetSichtfilter(JavaClass klasse) {
        return klasse.getMethodCallsFromSelf().stream().anyMatch(KurzeAbfrageJitTest::istSichtfilterAufruf);
    }

    private static boolean istSichtfilterAufruf(JavaMethodCall aufruf) {
        String ziel = aufruf.getTargetOwner().getName();
        return ziel.equals(SichtregelSql.class.getName())
                || ziel.equals(VERTRAULICHKEIT_FILTER) && aufruf.getName().equals("sql");
    }

    private static boolean schaltetJitAus(JavaClass klasse) {
        return klasse.getMethodCallsFromSelf().stream()
                .anyMatch(aufruf -> aufruf.getTargetOwner().getName().equals(KurzeAbfrage.class.getName())
                        && aufruf.getName().equals("ohneJit"));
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
