package ch.urinet.archiv.sicherheit;

import com.sun.source.tree.CatchTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.BinaryTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.LiteralTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.NewClassTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.TreeScanner;
import org.junit.jupiter.api.Test;

import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;

class MeldungExportWaechterTest {
    private static final Path QUELLEN = Path.of("src/main/java");
    private static final Set<String> TABELLENSCHREIBER = Set.of(
            "ch/urinet/archiv/export/domain/Belegliste.java",
            "ch/urinet/archiv/mandant/application/MandantVollexportSchreiber.java",
            "ch/urinet/archiv/steuer/adapter/in/rest/SteuerTabellen.java");
    private static final Map<String, Integer> TABELLEN_AUSNAHMEN = Map.of(
            "ch/urinet/archiv/ablage/domain/Importdatei.java|.csv", 1,
            "ch/urinet/archiv/steuer/adapter/in/rest/SteuerExportResource.java|text/csv", 2,
            "ch/urinet/archiv/steuer/adapter/in/rest/SteuerExportResource.java|spreadsheetml", 2);
    private static final Set<String> SCHREIBERTYPEN = Set.of("CSVPrinter", "CSVWriter", "StatefulBeanToCsv",
            "CsvMapper", "CsvGenerator", "XSSFWorkbook", "SXSSFWorkbook");
    private static final Map<String, Boolean> AUSNAHME_KLASSEN = new ConcurrentHashMap<>();

    @Test
    void produktionscodeBeachtetMeldungenUndTabellenexporte() throws IOException {
        List<String> logBefunde = new ArrayList<>();
        List<String> tabellenBefunde = new ArrayList<>();
        Map<String, Integer> ausnahmen = new HashMap<>();
        for (Path datei : javaDateien()) {
            String pfad = QUELLEN.relativize(datei).toString().replace('\\', '/');
            CompilationUnitTree einheit = parsen(Files.readString(datei));
            logBefunde.addAll(logBefunde(pfad, einheit));
            if (!TABELLENSCHREIBER.contains(pfad)) {
                tabellenMerkmale(pfad, einheit, ausnahmen, tabellenBefunde);
            }
        }
        assertThat(logBefunde).as("Ausnahmen im Log über Ursachen ausgeben").isEmpty();
        assertThat(tabellenBefunde).as("Neuer Tabellenexport: Formelschutz prüfen").isEmpty();
        assertThat(ausnahmen).isEqualTo(TABELLEN_AUSNAHMEN);
    }

    @Test
    void waechterErkenntMeldungUndAusnahmeAuchInZusammengesetztenArgumenten() {
        String quelltext = """
                class Beispiel {
                    Logger log;
                    Throwable feld;
                    void pruefen(Exception fehler) {
                        log.warn("a", fehler);
                        log.warnf("%s", fehler.getMessage());
                        log.error("b " + fehler);
                        var andere = new IllegalStateException();
                        log.atError().log("c", andere);
                        ch.urinet.archiv.ki.application.SeiteUngeeignet seite = null;
                        log.error("d", seite);
                        log.error("e", this.feld);
                        Logger.getLogger("test").error("f", fehler);
                        log.warnf("%s", Ursachen.kette(fehler));
                        log.warnf("%s", fehler.getClass().getName());
                    }
                }
                """;
        assertThat(logBefunde("Beispiel.java", quelltext)).hasSize(7);
    }

    @Test
    void waechterErkenntTabellenformateUndSchreiber() {
        Map<String, Integer> ausnahmen = new HashMap<>();
        List<String> befunde = new ArrayList<>();
        tabellenMerkmale("Neu.java", parsen("""
                class Neu {
                    String csv = "liste.csv";
                    String typ = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
                    void schreiben() {
                        new CSVPrinter(null, null); new XSSFWorkbook(); CSVFormat.DEFAULT.print(null);
                    }
                }
                """), ausnahmen, befunde);
        assertThat(befunde).hasSize(5);
        assertThat(ausnahmen).isEmpty();
    }

    @Test
    void parsenAlleLiefertEinErgebnisProQuelldatei() {
        Map<String, String> quelltexte = Map.of(
                "Erste.java", "class Erste {}",
                "Zweite.java", "class Zweite {}");

        assertThat(parsenAlle(quelltexte).keySet())
                .containsExactlyInAnyOrderElementsOf(quelltexte.keySet());
    }

    @Test
    void parserfehlerWerdenVorFehlendenErgebnissenGemeldet() {
        AssertionError fehler = null;
        try {
            parsenAlle(Map.of("Fehler.java", "class Fehler {", "Gueltig.java", "class Gueltig {}"));
        } catch (AssertionError e) {
            fehler = e;
        }

        assertThat(fehler).isNotNull().hasMessageContaining("Java-Quelltext muss lesbar sein");
    }

    private static List<Path> javaDateien() throws IOException {
        assertThat(QUELLEN).isDirectory();
        try (var dateien = Files.walk(QUELLEN)) {
            return dateien.filter(p -> p.toString().endsWith(".java")).sorted().toList();
        }
    }

    private static List<String> logBefunde(String pfad, String quelltext) {
        return logBefunde(pfad, parsen(quelltext));
    }

    private static List<String> logBefunde(String pfad, CompilationUnitTree einheit) {
        List<String> befunde = new ArrayList<>();
        Set<String> logger = new HashSet<>();
        Map<String, String> felder = new HashMap<>();
        new TreeScanner<Void, Void>() {
            @Override
            public Void visitClass(ClassTree klasse, Void ungenutzt) {
                klasse.getMembers().stream().filter(VariableTree.class::isInstance).map(VariableTree.class::cast)
                        .filter(v -> v.getType() != null)
                        .forEach(v -> felder.put(v.getName().toString(), v.getType().toString()));
                return super.visitClass(klasse, ungenutzt);
            }

            @Override
            public Void visitVariable(VariableTree variable, Void ungenutzt) {
                if (variable.getType() != null && variable.getType().toString().endsWith("Logger")) {
                    logger.add(variable.getName().toString());
                }
                return super.visitVariable(variable, ungenutzt);
            }
        }.scan(einheit, null);
        new TreeScanner<Void, Void>() {
            @Override
            public Void visitMethod(MethodTree methode, Void ungenutzt) {
                Set<String> ausnahmen = new HashSet<>();
                Map<String, String> variablen = new HashMap<>(felder);
                new TreeScanner<Void, Void>() {
                    @Override
                    public Void visitCatch(CatchTree fang, Void ignoriert) {
                        ausnahmen.add(fang.getParameter().getName().toString());
                        return super.visitCatch(fang, ignoriert);
                    }

                    @Override
                    public Void visitVariable(VariableTree variable, Void ignoriert) {
                        if (variable.getType() != null) {
                            variablen.put(variable.getName().toString(), variable.getType().toString());
                        }
                        if (variable.getType() != null && ausnahmeTyp(variable.getType().toString())
                                || variable.getInitializer() instanceof NewClassTree neu
                                && ausnahmeTyp(neu.getIdentifier().toString())) {
                            ausnahmen.add(variable.getName().toString());
                        }
                        return super.visitVariable(variable, ignoriert);
                    }
                }.scan(methode, null);
                new TreeScanner<Void, Void>() {
                    @Override
                    public Void visitMethodInvocation(MethodInvocationTree aufruf, Void ignoriert) {
                        if (aufruf.getMethodSelect() instanceof MemberSelectTree auswahl
                                && loggerEmpfaenger(auswahl.getExpression(), logger)) {
                            for (Tree argument : aufruf.getArguments()) {
                                new TreeScanner<Void, Void>() {
                                    @Override
                                    public Void visitMethodInvocation(MethodInvocationTree innen, Void keinWert) {
                                        if (innen.getMethodSelect() instanceof MemberSelectTree teil) {
                                            String name = teil.getIdentifier().toString();
                                            if (name.equals("getMessage") || name.equals("getLocalizedMessage")) {
                                                befunde.add(pfad + ":" + methode.getName() + ": Meldung");
                                                return null;
                                            }
                                            if (name.equals("getClass") || (teil.getExpression().toString().equals("Ursachen")
                                                    || teil.getExpression().toString().endsWith(".Ursachen"))
                                                    && (name.equals("kette") || name.equals("ketteMitMeldung"))) {
                                                return null;
                                            }
                                            if (teil.getExpression() instanceof IdentifierTree empfaenger
                                                    && istAusnahme(empfaenger.getName().toString(), ausnahmen,
                                                    variablen, einheit)) {
                                                if (name.equals("toString") || name.equals("getCause")) {
                                                    befunde.add(pfad + ":" + methode.getName() + ": Ausnahme");
                                                }
                                                innen.getArguments().forEach(a -> scan(a, keinWert));
                                                return null;
                                            }
                                        }
                                        return super.visitMethodInvocation(innen, keinWert);
                                    }

                                    @Override
                                    public Void visitBinary(BinaryTree vergleich, Void keinWert) {
                                        if ((vergleich.getKind() == Tree.Kind.EQUAL_TO
                                                || vergleich.getKind() == Tree.Kind.NOT_EQUAL_TO)
                                                && (vergleich.getLeftOperand().getKind() == Tree.Kind.NULL_LITERAL
                                                || vergleich.getRightOperand().getKind() == Tree.Kind.NULL_LITERAL)) {
                                            return null;
                                        }
                                        return super.visitBinary(vergleich, keinWert);
                                    }

                                    @Override
                                    public Void visitIdentifier(IdentifierTree name, Void keinWert) {
                                        if (istAusnahme(name.getName().toString(), ausnahmen, variablen, einheit)) {
                                            befunde.add(pfad + ":" + methode.getName() + ": Ausnahme");
                                        }
                                        return null;
                                    }

                                    @Override
                                    public Void visitMemberSelect(MemberSelectTree auswahl, Void keinWert) {
                                        if (auswahl.getExpression().toString().equals("this")
                                                && istAusnahme(auswahl.getIdentifier().toString(), ausnahmen,
                                                variablen, einheit)) {
                                            befunde.add(pfad + ":" + methode.getName() + ": Ausnahme");
                                            return null;
                                        }
                                        return super.visitMemberSelect(auswahl, keinWert);
                                    }

                                    @Override
                                    public Void visitNewClass(NewClassTree neu, Void keinWert) {
                                        if (ausnahmeTyp(neu.getIdentifier().toString())) {
                                            befunde.add(pfad + ":" + methode.getName() + ": Ausnahme");
                                        }
                                        return super.visitNewClass(neu, keinWert);
                                    }
                                }.scan(argument, null);
                            }
                        }
                        return super.visitMethodInvocation(aufruf, ignoriert);
                    }
                }.scan(methode.getBody(), null);
                return null;
            }
        }.scan(einheit, null);
        return befunde;
    }

    private static boolean ausnahmeTyp(String typ) {
        return typ.endsWith("Exception") || typ.endsWith("Throwable") || typ.endsWith("Error")
                || typ.endsWith("Fehler") || typ.endsWith("Ausnahme");
    }

    private static boolean istAusnahme(String name, Set<String> ausnahmen, Map<String, String> variablen,
                                       CompilationUnitTree einheit) {
        if (ausnahmen.contains(name)) {
            return true;
        }
        String typ = variablen.get(name);
        if (typ == null || !typ.matches("[\\w.$]+")) {
            return false;
        }
        List<String> namen = new ArrayList<>();
        namen.add(typ);
        if (!typ.contains(".")) {
            einheit.getImports().stream().filter(i -> !i.isStatic()).map(i -> i.getQualifiedIdentifier().toString())
                    .filter(i -> i.endsWith("." + typ)).forEach(namen::add);
            if (einheit.getPackageName() != null) {
                namen.add(einheit.getPackageName() + "." + typ);
            }
            namen.add("java.lang." + typ);
        }
        return namen.stream().anyMatch(n -> AUSNAHME_KLASSEN.computeIfAbsent(n, MeldungExportWaechterTest::istThrowable));
    }

    private static boolean istThrowable(String name) {
        try {
            return Throwable.class.isAssignableFrom(Class.forName(name, false,
                    Thread.currentThread().getContextClassLoader()));
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    private static boolean loggerEmpfaenger(Tree empfaenger, Set<String> logger) {
        if (empfaenger instanceof IdentifierTree name) {
            return logger.contains(name.getName().toString());
        }
        if (empfaenger instanceof MethodInvocationTree aufruf
                && aufruf.getMethodSelect() instanceof MemberSelectTree auswahl) {
            if (auswahl.getIdentifier().contentEquals("getLogger")
                    && (auswahl.getExpression().toString().equals("Logger")
                    || auswahl.getExpression().toString().equals("System"))) {
                return true;
            }
            return loggerEmpfaenger(auswahl.getExpression(), logger);
        }
        return false;
    }

    private static void tabellenMerkmale(String pfad, CompilationUnitTree einheit, Map<String, Integer> ausnahmen,
                                         List<String> befunde) {
        new TreeScanner<Void, Void>() {
            private void merkmal(String wert) {
                String schluessel = pfad + "|" + wert;
                if (TABELLEN_AUSNAHMEN.containsKey(schluessel)) {
                    ausnahmen.merge(schluessel, 1, Integer::sum);
                } else {
                    befunde.add(schluessel);
                }
            }

            @Override
            public Void visitLiteral(LiteralTree literal, Void ungenutzt) {
                if (literal.getValue() instanceof String text) {
                    String klein = text.toLowerCase(java.util.Locale.ROOT);
                    for (String merkmal : List.of(".csv", ".xlsx", "text/csv", "application/csv", "spreadsheetml")) {
                        if (klein.contains(merkmal)) {
                            merkmal(merkmal);
                        }
                    }
                }
                return null;
            }

            @Override
            public Void visitNewClass(NewClassTree neu, Void ungenutzt) {
                String name = neu.getIdentifier().toString();
                if (SCHREIBERTYPEN.stream().anyMatch(t -> name.equals(t) || name.endsWith("." + t))) {
                    merkmal(name);
                }
                return super.visitNewClass(neu, ungenutzt);
            }

            @Override
            public Void visitMethodInvocation(MethodInvocationTree aufruf, Void ungenutzt) {
                if (aufruf.getMethodSelect() instanceof MemberSelectTree auswahl
                        && auswahl.getExpression().toString().contains("CSVFormat")
                        && auswahl.getIdentifier().contentEquals("print")) {
                    merkmal("CSVFormat.print");
                }
                return super.visitMethodInvocation(aufruf, ungenutzt);
            }
        }.scan(einheit, null);
    }

    /**
     * Ein Dateimanager für alle Parser-Läufe: Jeder {@code getTask} ohne eigenen Dateimanager legt einen neuen an, und
     * jeder bleibt mit seinem Compiler-Kontext so lange erhalten wie die geparsten Bäume. Bei rund 1500 Quelldateien
     * wuchs die Test-JVM so um rund 10 GB nativen Speicher, bis dem CI-Runner der Speicher ausging.
     */
    private static final StandardJavaFileManager DATEIMANAGER =
            ToolProvider.getSystemJavaCompiler().getStandardFileManager(null, null, null);

    static CompilationUnitTree parsen(String quelltext) {
        return parsenAlle(Map.of("Quelle.java", quelltext)).get("Quelle.java");
    }

    /** Parst alle Quelltexte (Name → Inhalt) in einem einzigen Compiler-Lauf; Ergebnis nach Namen. */
    static Map<String, CompilationUnitTree> parsenAlle(Map<String, String> quelltexte) {
        Map<URI, String> namen = new HashMap<>();
        List<JavaFileObject> quellen = new ArrayList<>();
        quelltexte.forEach((name, quelltext) -> {
            URI adresse = URI.create("string:///" + name);
            namen.put(adresse, name);
            quellen.add(new SimpleJavaFileObject(adresse, JavaFileObject.Kind.SOURCE) {
                @Override
                public CharSequence getCharContent(boolean ignoreEncodingErrors) {
                    return quelltext;
                }
            });
        });
        DiagnosticCollector<JavaFileObject> diagnosen = new DiagnosticCollector<>();
        JavacTask aufgabe = (JavacTask) ToolProvider.getSystemJavaCompiler().getTask(null, DATEIMANAGER, diagnosen,
                List.of("-proc:none"), null, quellen);
        try {
            Map<String, CompilationUnitTree> einheiten = new HashMap<>();
            for (CompilationUnitTree einheit : aufgabe.parse()) {
                einheiten.put(namen.get(einheit.getSourceFile().toUri()), einheit);
            }
            assertThat(diagnosen.getDiagnostics().stream().filter(d -> d.getKind() == Diagnostic.Kind.ERROR).toList())
                    .as("Java-Quelltext muss lesbar sein").isEmpty();
            Set<String> fehlendeNamen = new HashSet<>(quelltexte.keySet());
            fehlendeNamen.removeAll(einheiten.keySet());
            assertThat(einheiten.keySet())
                    .as("Fehlende Quelltexte: %s", fehlendeNamen)
                    .containsExactlyInAnyOrderElementsOf(quelltexte.keySet());
            return einheiten;
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }
}
