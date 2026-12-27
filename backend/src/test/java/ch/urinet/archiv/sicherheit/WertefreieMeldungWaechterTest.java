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
import com.sun.source.tree.StatementTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.TreeScanner;
import org.junit.jupiter.api.Test;

import javax.lang.model.element.Modifier;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * SR-B14-08: {@code Ursachen.ketteMitMeldung} gibt die Meldung von {@code FachFehler} und {@code WertefreieMeldung}
 * ins Log. Dieser Wächter belegt, dass sie nur aus festen Texten stammt: Konstruktoraufrufe dieser Typen
 * ({@code new}, {@code super}, {@code this}; auch über Unterklassen und durchgereichte Parameter) übergeben ein Literal,
 * eine {@code static final}-Konstante oder deren Verkettung; überschriebene {@code getMessage()}-Methoden fallen
 * ebenfalls auf.
 */
class WertefreieMeldungWaechterTest {

    private static final Path QUELLEN = Path.of("src/main/java");
    private static final String FACHFEHLER = "FachFehler";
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
        Map<String, String> quelltexte = new TreeMap<>();
        try (var dateien = Files.walk(QUELLEN)) {
            for (Path datei : dateien.filter(p -> p.toString().endsWith(".java")).toList()) {
                quelltexte.put(QUELLEN.relativize(datei).toString().replace('\\', '/'), Files.readString(datei));
            }
        }
        // Ein Compiler-Lauf für alle Dateien statt je einer: hält nur einen Kontext im Speicher
        Map<String, CompilationUnitTree> einheiten = new TreeMap<>(MeldungExportWaechterTest.parsenAlle(quelltexte));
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
                    final String NUR_FINAL = "nur final";
                    static String NUR_STATISCH = "nur statisch";
                    void werfen(String name, Exception fehler, int n) {
                        new Verweigert("fest");
                        new Verweigert(FEST + " und " + Beispiel.FEST);
                        new Verweigert(n > 0 ? "a" : FEST);
                        new Verweigert(NUR_FINAL);
                        new Verweigert(NUR_STATISCH);
                        new Verweigert("Benutzer " + name);
                        new Verweigert(name);
                        new FachFehler(Fehlercode.X, String.valueOf(fehler)) {
                        };
                        new Durchreicher(FEST);
                        new Durchreicher("Pfad " + name);
                        new UnmarkierteMeldung("Pfad " + name);
                        new FlexibleWeitergabe("Pfad " + name);
                        new EigeneMeldungBasis("Pfad " + name);
                        new MeldungUnterInterface("Pfad " + name);
                        new MeldungMitUeberschriebenemGetMessage();
                    }
                    void verschattet(String FEST) {
                        new Verweigert(FEST);
                    }
                }
                enum Fehlercode { X, MANDANT_FEHLT }
                class Verweigert extends FachFehler {
                    Verweigert(String meldung) {
                        super(Fehlercode.MANDANT_FEHLT, meldung);
                    }
                }
                class UnmarkierteMeldung extends RuntimeException {
                    UnmarkierteMeldung(String meldung) {
                        super(meldung);
                    }
                }
                class Durchreicher extends RuntimeException implements WertefreieMeldung {
                    Durchreicher(String meldung) {
                        this(meldung, 1);
                    }
                    Durchreicher(String meldung, int stufe) {
                        int prolog = stufe;
                        super(meldung, null, false, false);
                    }
                }
                class FlexibleWeitergabe extends FachFehler {
                    FlexibleWeitergabe(String meldung) {
                        int prolog = 1;
                        super(Fehlercode.MANDANT_FEHLT, meldung);
                    }
                }
                interface SichereMeldung extends WertefreieMeldung {}
                interface TiefereMeldung extends SichereMeldung {}
                class EigeneMeldungBasis extends RuntimeException {
                    EigeneMeldungBasis(String meldung) {
                        super(meldung);
                    }
                }
                class MeldungUnterInterface extends EigeneMeldungBasis implements TiefereMeldung {
                    MeldungUnterInterface(String meldung) {
                        super(meldung);
                    }
                }
                class MeldungMitUeberschriebenemGetMessage extends RuntimeException implements WertefreieMeldung {
                    MeldungMitUeberschriebenemGetMessage() {
                        super("fest");
                    }
                    @Override
                    public String getMessage() {
                        return System.getProperty("meldung");
                    }
                }
                class MitWeitergabeThis extends RuntimeException implements WertefreieMeldung {
                    MitWeitergabeThis(String meldung) {
                        super(meldung);
                    }
                    MitWeitergabeThis() {
                        int prolog = 1;
                        this("Pfad " + System.getProperty("meldung"));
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

        List<String> befunde = befunde(beispiel);
        assertThat(befunde).hasSize(14).allMatch(befund -> befund.startsWith("Beispiel.java "))
                .anyMatch(befund -> befund.contains("\"Benutzer \" + name"))
                .anyMatch(befund -> befund.contains("\"Pfad \" + name"))
                .anyMatch(befund -> befund.contains("super(ursache)"))
                .anyMatch(befund -> befund.contains("NUR_FINAL"))
                .anyMatch(befund -> befund.contains("NUR_STATISCH"))
                .anyMatch(befund -> befund.contains("FlexibleWeitergabe"))
                .anyMatch(befund -> befund.contains("EigeneMeldungBasis"))
                .anyMatch(befund -> befund.contains("MeldungUnterInterface"))
                .anyMatch(befund -> befund.contains("new Verweigert(FEST)"))
                .anyMatch(befund -> befund.contains("getMessage"))
                .anyMatch(befund -> befund.contains("this(\"Pfad \""))
                .noneMatch(befund -> befund.contains("new UnmarkierteMeldung"))
                .noneMatch(befund -> befund.contains("new Verweigert(FEST +"));
    }

    /** Ein Konstruktor eines Meldungstyps mit expliziter Weitergabe ({@code super(…)} oder {@code this(…)}). */
    private record Weitergabe(String pfad, String typ, MethodTree konstruktor, MethodInvocationTree aufruf,
                              Set<String> lokaleNamen) {
    }

    private record Erzeugung(String pfad, String typ, NewClassTree aufruf, Set<String> lokaleNamen) {
    }

    private record GetMessage(String pfad, String typ) {
    }

    private static List<String> befunde(Map<String, CompilationUnitTree> einheiten) {
        Map<String, String> oberklassen = new HashMap<>();
        Map<String, Set<String>> oberinterfaces = new HashMap<>();
        Map<String, Set<String>> statischeKonstanten = new HashMap<>();
        Set<String> meldungstypen = new HashSet<>(Set.of(FACHFEHLER));
        Set<String> klassen = new HashSet<>();
        List<Weitergabe> weitergaben = new ArrayList<>();
        List<Erzeugung> erzeugungen = new ArrayList<>();
        List<GetMessage> getMessages = new ArrayList<>();
        einheiten.forEach((pfad, einheit) -> sammeln(pfad, einheit, oberklassen, oberinterfaces,
                statischeKonstanten, klassen, weitergaben, erzeugungen, getMessages));
        Set<String> markerInterfaces = new HashSet<>(Set.of("WertefreieMeldung"));
        boolean neu = true;
        while (neu) {
            neu = false;
            for (Map.Entry<String, Set<String>> eintrag : oberinterfaces.entrySet()) {
                if (eintrag.getValue().stream().anyMatch(markerInterfaces::contains)) {
                    neu |= markerInterfaces.add(eintrag.getKey());
                }
            }
        }
        Set<String> markierteMeldungstypen = new HashSet<>(Set.of(FACHFEHLER));
        markerInterfaces.stream().filter(klassen::contains).forEach(markierteMeldungstypen::add);
        neu = true;
        while (neu) {
            neu = false;
            for (Map.Entry<String, String> eintrag : oberklassen.entrySet()) {
                if (markierteMeldungstypen.contains(eintrag.getValue())) {
                    neu |= markierteMeldungstypen.add(eintrag.getKey());
                }
            }
        }
        meldungstypen.addAll(markierteMeldungstypen);
        for (String typ : markierteMeldungstypen) {
            String oberklasse = oberklassen.get(typ);
            while (oberklasse != null && !oberklasse.equals("Object")) {
                meldungstypen.add(oberklasse);
                oberklasse = oberklassen.get(oberklasse);
            }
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
                Set<Integer> positionen = stellen.containsKey(ziel) || klassen.contains(ziel)
                        ? stellen.getOrDefault(ziel, Map.of()).getOrDefault(argumente.size(), Set.of())
                        : argumente.isEmpty() ? Set.of() : Set.of(0); // Konstruktor aus dem JDK: Meldung zuerst
                for (int position : positionen) {
                    ExpressionTree meldung = argumente.get(position);
                    List<? extends VariableTree> parameter = weitergabe.konstruktor().getParameters();
                    int index = parameterIndex(parameter, meldung, weitergabe.lokaleNamen());
                    if (fest(meldung, weitergabe.typ(), weitergabe.lokaleNamen(), statischeKonstanten,
                            oberklassen)) {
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
                    .filter(meldung -> !fest(meldung, erzeugung.typ(), erzeugung.lokaleNamen(),
                            statischeKonstanten, oberklassen))
                    .forEach(meldung -> befunde.put(erzeugung.pfad() + " " + erzeugung.aufruf(), ""));
        }
        getMessages.stream().filter(m -> meldungstypen.contains(m.typ()))
                .forEach(m -> befunde.put(m.pfad() + " " + m.typ() + ".getMessage()", ""));
        return List.copyOf(befunde.keySet());
    }

    private static void sammeln(String pfad, CompilationUnitTree einheit, Map<String, String> oberklassen,
                                Map<String, Set<String>> oberinterfaces, Map<String, Set<String>> statischeKonstanten,
                                Set<String> klassen, List<Weitergabe> weitergaben,
                                List<Erzeugung> erzeugungen, List<GetMessage> getMessages) {
        Deque<Set<String>> lokaleNamen = new ArrayDeque<>();
        new TreeScanner<Void, String>() {
            @Override
            public Void visitClass(ClassTree klasse, String ungenutzt) {
                String name = klasse.getSimpleName().toString();
                if (!name.isEmpty()) {
                    if (klasse.getKind() == Tree.Kind.CLASS || klasse.getKind() == Tree.Kind.ENUM
                            || klasse.getKind() == Tree.Kind.RECORD) {
                        klassen.add(name);
                    }
                    if (klasse.getExtendsClause() != null) {
                        if (klasse.getKind() == Tree.Kind.INTERFACE) {
                            oberinterfaces.computeIfAbsent(name, t -> new HashSet<>())
                                    .add(typname(klasse.getExtendsClause()));
                        } else {
                            oberklassen.put(name, typname(klasse.getExtendsClause()));
                        }
                    }
                    klasse.getImplementsClause().stream().map(WertefreieMeldungWaechterTest::typname)
                            .forEach(oberinterface -> oberinterfaces.computeIfAbsent(name, t -> new HashSet<>())
                                    .add(oberinterface));
                    klasse.getMembers().stream().filter(VariableTree.class::isInstance).map(VariableTree.class::cast)
                            .filter(feld -> klasse.getKind() == Tree.Kind.INTERFACE
                                    || feld.getModifiers().getFlags().contains(Modifier.STATIC)
                                    && feld.getModifiers().getFlags().contains(Modifier.FINAL))
                            .forEach(feld -> statischeKonstanten.computeIfAbsent(name, t -> new HashSet<>())
                                    .add(feld.getName().toString()));
                }
                return super.visitClass(klasse, name);
            }

            @Override
            public Void visitMethod(MethodTree methode, String klasse) {
                if (methode.getBody() != null) {
                    Set<String> namen = new HashSet<>();
                    methode.getParameters().forEach(parameter -> namen.add(parameter.getName().toString()));
                    new TreeScanner<Void, Void>() {
                        @Override
                        public Void visitVariable(VariableTree variable, Void ignoriert) {
                            namen.add(variable.getName().toString());
                            return super.visitVariable(variable, ignoriert);
                        }

                        @Override
                        public Void visitClass(ClassTree innereKlasse, Void ignoriert) {
                            return null;
                        }
                    }.scan(methode.getBody(), null);
                    lokaleNamen.push(Set.copyOf(namen));
                    if (methode.getName().contentEquals("<init>")) {
                        for (StatementTree anweisung : methode.getBody().getStatements()) {
                            if (anweisung instanceof ExpressionStatementTree ausdruck
                                    && ausdruck.getExpression() instanceof MethodInvocationTree aufruf
                                    && aufruf.getMethodSelect() instanceof IdentifierTree ziel
                                    && (ziel.getName().contentEquals("super") || ziel.getName().contentEquals("this"))) {
                                weitergaben.add(new Weitergabe(pfad, klasse, methode, aufruf, lokaleNamen.peek()));
                            }
                        }
                    }
                    if (methode.getName().contentEquals("getMessage") && methode.getParameters().isEmpty()
                            && !methode.getModifiers().getFlags().contains(Modifier.STATIC)) {
                        getMessages.add(new GetMessage(pfad, klasse));
                    }
                    Void ergebnis = super.visitMethod(methode, klasse);
                    lokaleNamen.pop();
                    return ergebnis;
                }
                return super.visitMethod(methode, klasse);
            }

            @Override
            public Void visitNewClass(NewClassTree aufruf, String klasse) {
                erzeugungen.add(new Erzeugung(pfad, klasse, aufruf,
                        lokaleNamen.isEmpty() ? Set.of() : lokaleNamen.peek()));
                return super.visitNewClass(aufruf, klasse);
            }
        }.scan(einheit, "");
    }

    /** Literal, statische Konstante oder deren Verkettung. */
    private static boolean fest(ExpressionTree ausdruck, String klasse, Set<String> lokaleNamen,
                                Map<String, Set<String>> statischeKonstanten, Map<String, String> oberklassen) {
        return switch (ausdruck) {
            case LiteralTree literal -> literal.getValue() == null || literal.getValue() instanceof String;
            case IdentifierTree name -> !lokaleNamen.contains(name.getName().toString())
                    && istStatischeKonstante(klasse, name.getName().toString(), statischeKonstanten, oberklassen);
            case MemberSelectTree auswahl -> (auswahl.getExpression().toString().equals("this")
                    ? istStatischeKonstante(klasse, auswahl.getIdentifier().toString(), statischeKonstanten,
                    oberklassen)
                    : !lokaleNamen.contains(wurzel(auswahl.getExpression()))
                    && istStatischeKonstante(typname(auswahl.getExpression()), auswahl.getIdentifier().toString(),
                    statischeKonstanten, oberklassen));
            case ParenthesizedTree klammer -> fest(klammer.getExpression(), klasse, lokaleNamen,
                    statischeKonstanten, oberklassen);
            case ConditionalExpressionTree wahl -> fest(wahl.getTrueExpression(), klasse, lokaleNamen,
                    statischeKonstanten, oberklassen)
                    && fest(wahl.getFalseExpression(), klasse, lokaleNamen, statischeKonstanten, oberklassen);
            case BinaryTree verkettung -> verkettung.getKind() == Tree.Kind.PLUS
                    && fest(verkettung.getLeftOperand(), klasse, lokaleNamen, statischeKonstanten, oberklassen)
                    && fest(verkettung.getRightOperand(), klasse, lokaleNamen, statischeKonstanten, oberklassen);
            case MethodInvocationTree aufruf -> aufruf.getArguments().isEmpty()
                    && aufruf.getMethodSelect() instanceof MemberSelectTree methode
                    && methode.getIdentifier().contentEquals("name")
                    && fest(methode.getExpression(), klasse, lokaleNamen, statischeKonstanten, oberklassen);
            default -> false;
        };
    }

    private static boolean istStatischeKonstante(String typ, String feld, Map<String, Set<String>> konstanten,
                                                  Map<String, String> oberklassen) {
        String aktuell = typ;
        while (aktuell != null) {
            if (konstanten.getOrDefault(aktuell, Set.of()).contains(feld)) {
                return true;
            }
            aktuell = oberklassen.get(aktuell);
        }
        return false;
    }

    private static String wurzel(Tree ausdruck) {
        return switch (ausdruck) {
            case MemberSelectTree auswahl -> wurzel(auswahl.getExpression());
            default -> ausdruck.toString();
        };
    }

    private static int parameterIndex(List<? extends VariableTree> parameter, ExpressionTree ausdruck,
                                      Set<String> lokaleNamen) {
        for (int i = 0; ausdruck instanceof IdentifierTree name && lokaleNamen.contains(name.getName().toString())
                && i < parameter.size(); i++) {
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
