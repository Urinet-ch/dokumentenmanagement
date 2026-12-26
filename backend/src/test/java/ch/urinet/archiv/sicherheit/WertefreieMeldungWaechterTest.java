package ch.urinet.archiv.sicherheit;

import com.sun.source.tree.BinaryTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.ConditionalExpressionTree;
import com.sun.source.tree.ExpressionStatementTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.LiteralTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.NewClassTree;
import com.sun.source.tree.ParameterizedTypeTree;
import com.sun.source.tree.ParenthesizedTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.TreeScanner;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * SR-B14-08: {@code Ursachen.ketteMitMeldung} gibt die Meldung von {@code FachFehler} und {@code WertefreieMeldung}
 * ins Log. Dieser Wächter belegt, dass sie nur aus festen Texten stammt: Jeder Konstruktoraufruf dieser Typen
 * ({@code new}, {@code super}, {@code this}, auch über Unterklassen und durchgereichte Parameter) übergibt als Meldung
 * ein Literal, eine Konstante oder deren Verkettung. Laufzeitwerte (Variablen, Methodenaufrufe, Ausnahmen) fallen auf.
 */
class WertefreieMeldungWaechterTest {

    private static final Path QUELLEN = Path.of("src/main/java");
    private static final String FACHFEHLER = "FachFehler";
    private static final Pattern KONSTANTE = Pattern.compile("[A-Z][A-Z0-9_]*");
    /** Geprüfte Ausnahmen (Befunde je Datei): nur technische Zahlen, IDs oder feste Namen, nie Inhalte oder Personen. */
    private static final Map<String, Integer> AUSNAHMEN = Map.of(
            // Dokument-ID und Fehlerkategorie aus KiFehler.grund (HTTP-Status, Klassennamen)
            "ch/urinet/archiv/ki/application/KiAusfall.java", 1,
            // Pixelzahl der Seite
            "ch/urinet/archiv/ki/adapter/out/bild/PpmLeser.java", 1,
            "ch/urinet/archiv/ki/adapter/out/bild/AwtSeitenbild.java", 1,
            // fester Parametername aus dem Werkzeugschema, nie sein Wert
            "ch/urinet/archiv/ki/application/chat/WerkzeugFehler.java", 1,
            // Namen der Secret-Dateien, ohne Werte und Verzeichnis
            "ch/urinet/archiv/sicherheit/adapter/in/start/SecretPruefung.java", 1,
            // Portnamen aus dem Code
            "ch/urinet/archiv/gemeinsam/adapter/in/start/PortAuswahlPruefung.java", 1,
            // Konfigurationsschlüssel und Sollwerte der Stufenprüfung aus dem Code
            "ch/urinet/archiv/ablage/domain/Stufenregel.java", 2);

    @Test
    void meldungenStammenNurAusFestenTexten() throws IOException {
        Map<String, CompilationUnitTree> einheiten = new TreeMap<>();
        try (var dateien = Files.walk(QUELLEN)) {
            for (Path datei : dateien.filter(p -> p.toString().endsWith(".java")).toList()) {
                einheiten.put(QUELLEN.relativize(datei).toString().replace('\\', '/'),
                        MeldungExportWaechterTest.parsen(Files.readString(datei)));
            }
        }
        List<String> befunde = befunde(einheiten);
        Map<String, Integer> jeDatei = new TreeMap<>();
        befunde.forEach(befund -> jeDatei.merge(befund.substring(0, befund.indexOf(' ')), 1, Integer::sum));

        assertThat(jeDatei).as("Meldung nur als fester Text: %s", befunde).isEqualTo(AUSNAHMEN);
    }

    @Test
    void waechterErkenntLaufzeitwerteAuchUeberUnterklassenUndDurchreicher() {
        Map<String, CompilationUnitTree> beispiel = Map.of("Beispiel.java", MeldungExportWaechterTest.parsen("""
                class Beispiel {
                    static final String FEST = "fest";
                    void werfen(String name, Exception fehler, int n) {
                        new Verweigert("fest");
                        new Verweigert(FEST + " und " + Beispiel.FEST);
                        new Verweigert(n > 0 ? "a" : FEST);
                        new Verweigert("Benutzer " + name);
                        new Verweigert(name);
                        new FachFehler(Fehlercode.X, String.valueOf(fehler)) {
                        };
                        new Durchreicher(FEST);
                        new Durchreicher("Pfad " + name);
                    }
                }
                class Verweigert extends FachFehler {
                    Verweigert(String meldung) {
                        super(Fehlercode.MANDANT_FEHLT, meldung);
                    }
                }
                class Durchreicher extends RuntimeException implements WertefreieMeldung {
                    Durchreicher(String meldung) {
                        this(meldung, 1);
                    }
                    Durchreicher(String meldung, int stufe) {
                        super(meldung, null, false, false);
                    }
                }
                class MitUrsache extends java.io.IOException implements WertefreieMeldung {
                    MitUrsache(Exception ursache) {
                        super(ursache);
                    }
                    MitUrsache(int seite) {
                        super("Seite " + seite);
                    }
                    MitUrsache() {
                        super(Fehlercode.X.name());
                    }
                }
                """));

        assertThat(befunde(beispiel)).hasSize(6).allMatch(befund -> befund.startsWith("Beispiel.java "))
                .anyMatch(befund -> befund.contains("\"Benutzer \" + name"))
                .anyMatch(befund -> befund.contains("\"Pfad \" + name"))
                .anyMatch(befund -> befund.contains("super(ursache)"));
    }

    /** Ein Konstruktor eines Meldungstyps mit expliziter Weitergabe ({@code super(…)} oder {@code this(…)}). */
    private record Weitergabe(String pfad, String typ, MethodTree konstruktor, MethodInvocationTree aufruf) {
    }

    private record Erzeugung(String pfad, NewClassTree aufruf) {
    }

    private static List<String> befunde(Map<String, CompilationUnitTree> einheiten) {
        Map<String, String> oberklassen = new HashMap<>();
        Set<String> meldungstypen = new HashSet<>(Set.of(FACHFEHLER));
        List<Weitergabe> weitergaben = new ArrayList<>();
        List<Erzeugung> erzeugungen = new ArrayList<>();
        einheiten.forEach((pfad, einheit) -> sammeln(pfad, einheit, oberklassen, meldungstypen, weitergaben,
                erzeugungen));
        boolean neu = true;
        while (neu) {
            neu = oberklassen.entrySet().stream().filter(e -> meldungstypen.contains(e.getValue()))
                    .map(Map.Entry::getKey).toList().stream().map(meldungstypen::add).reduce(false, Boolean::logicalOr);
        }
        // Typ → Anzahl Argumente → Position der Meldung; FachFehler(code, meldung) ist der Ursprung
        Map<String, Map<Integer, Set<Integer>>> stellen = new HashMap<>();
        stellen.computeIfAbsent(FACHFEHLER, t -> new HashMap<>()).put(2, Set.of(1));
        Map<String, String> befunde = new LinkedHashMap<>();
        neu = true;
        while (neu) {
            neu = false;
            for (Weitergabe weitergabe : weitergaben) {
                if (!meldungstypen.contains(weitergabe.typ()) || weitergabe.typ().equals(FACHFEHLER)) {
                    continue;
                }
                String ziel = ((IdentifierTree) weitergabe.aufruf().getMethodSelect()).getName().contentEquals("this")
                        ? weitergabe.typ() : oberklassen.get(weitergabe.typ());
                List<? extends ExpressionTree> argumente = weitergabe.aufruf().getArguments();
                Set<Integer> positionen = meldungstypen.contains(ziel)
                        ? stellen.getOrDefault(ziel, Map.of()).getOrDefault(argumente.size(), Set.of())
                        : argumente.isEmpty() ? Set.of() : Set.of(0); // Konstruktor aus dem JDK: Meldung zuerst
                for (int position : positionen) {
                    ExpressionTree meldung = argumente.get(position);
                    List<? extends VariableTree> parameter = weitergabe.konstruktor().getParameters();
                    int index = parameterIndex(parameter, meldung);
                    if (fest(meldung)) {
                        continue;
                    }
                    if (index >= 0 && parameter.get(index).getType().toString().equals("String")) {
                        neu |= stellen.computeIfAbsent(weitergabe.typ(), t -> new HashMap<>())
                                .computeIfAbsent(parameter.size(), n -> new HashSet<>()).add(index);
                    } else {
                        befunde.put(weitergabe.pfad() + " " + weitergabe.aufruf(), "");
                    }
                }
            }
        }
        for (Erzeugung erzeugung : erzeugungen) {
            List<? extends ExpressionTree> argumente = erzeugung.aufruf().getArguments();
            stellen.getOrDefault(typname(erzeugung.aufruf().getIdentifier()), Map.of())
                    .getOrDefault(argumente.size(), Set.of()).stream().map(argumente::get)
                    .filter(meldung -> !fest(meldung))
                    .forEach(meldung -> befunde.put(erzeugung.pfad() + " " + erzeugung.aufruf(), ""));
        }
        return List.copyOf(befunde.keySet());
    }

    private static void sammeln(String pfad, CompilationUnitTree einheit, Map<String, String> oberklassen,
                                Set<String> meldungstypen, List<Weitergabe> weitergaben, List<Erzeugung> erzeugungen) {
        new TreeScanner<Void, String>() {
            @Override
            public Void visitClass(ClassTree klasse, String ungenutzt) {
                String name = klasse.getSimpleName().toString();
                if (!name.isEmpty()) {
                    if (klasse.getExtendsClause() != null) {
                        oberklassen.put(name, typname(klasse.getExtendsClause()));
                    }
                    if (klasse.getImplementsClause().stream().map(WertefreieMeldungWaechterTest::typname)
                            .anyMatch("WertefreieMeldung"::equals)) {
                        meldungstypen.add(name);
                    }
                }
                return super.visitClass(klasse, name);
            }

            @Override
            public Void visitMethod(MethodTree methode, String klasse) {
                if (methode.getName().contentEquals("<init>") && methode.getBody() != null
                        && !methode.getBody().getStatements().isEmpty()
                        && methode.getBody().getStatements().getFirst() instanceof ExpressionStatementTree anweisung
                        && anweisung.getExpression() instanceof MethodInvocationTree aufruf
                        && aufruf.getMethodSelect() instanceof IdentifierTree ziel
                        && (ziel.getName().contentEquals("super") || ziel.getName().contentEquals("this"))) {
                    weitergaben.add(new Weitergabe(pfad, klasse, methode, aufruf));
                }
                return super.visitMethod(methode, klasse);
            }

            @Override
            public Void visitNewClass(NewClassTree aufruf, String klasse) {
                erzeugungen.add(new Erzeugung(pfad, aufruf));
                return super.visitNewClass(aufruf, klasse);
            }
        }.scan(einheit, "");
    }

    /** Literal, Konstante ({@code FEST}, {@code Typ.FEST}, {@code Enum.WERT.name()}) oder deren Verkettung. */
    private static boolean fest(ExpressionTree ausdruck) {
        return switch (ausdruck) {
            case LiteralTree literal -> literal.getValue() == null || literal.getValue() instanceof String;
            case IdentifierTree name -> KONSTANTE.matcher(name.getName()).matches();
            case MemberSelectTree auswahl -> KONSTANTE.matcher(auswahl.getIdentifier()).matches();
            case ParenthesizedTree klammer -> fest(klammer.getExpression());
            case ConditionalExpressionTree wahl -> fest(wahl.getTrueExpression()) && fest(wahl.getFalseExpression());
            case BinaryTree verkettung -> verkettung.getKind() == Tree.Kind.PLUS
                    && fest(verkettung.getLeftOperand()) && fest(verkettung.getRightOperand());
            case MethodInvocationTree aufruf -> aufruf.getArguments().isEmpty()
                    && aufruf.getMethodSelect() instanceof MemberSelectTree methode
                    && methode.getIdentifier().contentEquals("name") && fest(methode.getExpression());
            default -> false;
        };
    }

    private static int parameterIndex(List<? extends VariableTree> parameter, ExpressionTree ausdruck) {
        for (int i = 0; ausdruck instanceof IdentifierTree name && i < parameter.size(); i++) {
            if (parameter.get(i).getName().contentEquals(name.getName())) {
                return i;
            }
        }
        return -1;
    }

    private static String typname(Tree typ) {
        return switch (typ) {
            case ParameterizedTypeTree generisch -> typname(generisch.getType());
            case MemberSelectTree qualifiziert -> qualifiziert.getIdentifier().toString();
            default -> typ.toString();
        };
    }
}
