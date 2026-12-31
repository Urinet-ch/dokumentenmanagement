package ch.urinet.archiv.sicherheit;

import ch.urinet.archiv.sicherheit.domain.Aktion;
import ch.urinet.archiv.sicherheit.domain.Ergebnis;
import ch.urinet.archiv.sicherheit.domain.Rechtematrix;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.startseite.application.StandardFavoriten;
import ch.urinet.archiv.startseite.domain.StartseitenElement;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Die Rechtematrix der Domain stimmt Zelle für Zelle mit den Tabellen der Specs überein: Spec 01, Req 2.6 (A1–A14,
 * A24, A30–A37), Spec 04, Req 12.1 (A15–A19), Spec 06, Req 4.1 (A20–A23), Spec 09, Req 15.1 (A25–A29) und Spec 11,
 * design.md (A32–A33). Unbekannter Zellentext, eine fehlende oder eine zusätzliche Zeile, eine Zeile ohne Nummer
 * {@code A<n>} (z. B. {@code | B1 |} oder {@code |A15|}) und eine abweichende Aktion machen den Test rot.
 */
class RechtematrixSpecTest {

    @Test
    void startseitenStandardFavoritenEntsprechenDemDesign() throws IOException {
        String design = Files.readString(Path.of("../.kiro/specs/12-startseite-personalisierung/design.md"));
        String tabelle = design.split("### Standard-Favoriten", 2)[1].split("## Darstellung", 2)[0];
        for (Rolle rolle : Rolle.values()) {
            String favoriten = StandardFavoriten.fuer(rolle).stream()
                    .map(StartseitenElement::id).map(id -> "`" + id + "`")
                    .collect(java.util.stream.Collectors.joining(", "));
            assertThat(tabelle).contains("| `" + rolle.code() + "` | " + favoriten + " |");
        }
    }

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Path REQUIREMENTS = Path.of("../.kiro/specs/01-archiv-kern/requirements.md");
    private static final Path WISSEN_REQUIREMENTS = Path.of("../.kiro/specs/04-wissensbasis/requirements.md");
    private static final Path VERWALTUNG_REQUIREMENTS =
            Path.of("../.kiro/specs/06-verwaltung-einstellungen-benutzer/requirements.md");
    /** Spec 09, Requirement 15.1: A25 bis A29 (Stapel, Quellen, Begründungen von Lücken; Aufgabe 27.2). */
    private static final Path PRODUKTIVIMPORT_REQUIREMENTS =
            Path.of("../.kiro/specs/09-produktivimport/requirements.md");
    private static final Path STEUER_DESIGN = Path.of("../.kiro/specs/11-steuerunterlagen/design.md");
    private static final Path FRONTEND_RECHTE = Path.of("../frontend/src/app/gemeinsam/anmeldung/rechte.ts");
    private static final Path FRONTEND_NAVIGATION = Path.of("../frontend/src/app/gemeinsam/navigation.ts");
    private static final Path MASCHINENLESBARE_MATRIX = Path.of("src/test/resources/rechtematrix.json");
    private static final Pattern FRONTEND_AKTION_TYP =
            Pattern.compile("export type Aktion\\s*=\\s*(.*?);", Pattern.DOTALL);
    private static final Pattern FRONTEND_RECHTE_ZEILE =
            Pattern.compile("(?m)^[ \\t]+(A\\d+|EXPORT|VOLLSTAENDIGKEIT): \\[([^\\]]*)]");
    private static final Pattern FRONTEND_ROLLE = Pattern.compile("'([^']+)'");
    private static final Pattern FRONTEND_MENUE_AKTION =
            Pattern.compile("aktion: '(A\\d+|EXPORT|VOLLSTAENDIGKEIT)'");
    private static final Pattern ZEILE = Pattern.compile("^\\| (A\\d+) \\|.*");
    private static final Pattern TRENNZEILE = Pattern.compile("^\\|( --- \\|)+$");
    private static final List<String> KOPF = List.of("Nr.", "Aktion", "`inhaber`", "`mitarbeiter`", "`treuhaender`",
            "`geschaeftsstelle` ¹");

    @Test
    void domainEntsprichtDerSpec() throws IOException {
        Map<Aktion, Map<Rolle, Ergebnis>> spec = new java.util.LinkedHashMap<>(
                lesen(Files.readAllLines(REQUIREMENTS)));
        Map<Aktion, Map<Rolle, Ergebnis>> wissen = lesen(Files.readAllLines(WISSEN_REQUIREMENTS));
        Map<Aktion, Map<Rolle, Ergebnis>> verwaltung = lesen(Files.readAllLines(VERWALTUNG_REQUIREMENTS));
        Map<Aktion, Map<Rolle, Ergebnis>> produktivimport = lesen(Files.readAllLines(PRODUKTIVIMPORT_REQUIREMENTS));
        Map<Aktion, Map<Rolle, Ergebnis>> steuer = steueraktionen(Files.readString(STEUER_DESIGN));
        List<Map<Aktion, Map<Rolle, Ergebnis>>> quellen = List.of(spec, wissen, verwaltung, produktivimport);
        for (int i = 0; i < quellen.size(); i++) {
            for (int j = i + 1; j < quellen.size(); j++) {
                assertThat(quellen.get(i).keySet()).doesNotContainAnyElementsOf(quellen.get(j).keySet());
            }
        }
        assertThat(produktivimport.keySet()).containsExactly(Aktion.A25, Aktion.A26, Aktion.A27, Aktion.A28,
                Aktion.A29);
        spec.putAll(wissen);
        spec.putAll(verwaltung);
        spec.putAll(produktivimport);
        steuer.forEach((aktion, rollen) -> assertThat(spec.get(aktion)).as(aktion.toString()).isEqualTo(rollen));

        assertThat(spec.keySet()).containsExactlyInAnyOrder(Aktion.values());
        spec.forEach((aktion, zeile) -> zeile.forEach((rolle, ergebnis) ->
                assertThat(Rechtematrix.ergebnis(rolle, aktion)).as(aktion + " " + rolle.code()).isEqualTo(ergebnis)));
    }

    @Test
    void steueruebersichtUndExportEntsprechenDemDesign() throws IOException {
        String design = Files.readString(Path.of("../.kiro/specs/11-steuerunterlagen/design.md"));
        assertThat(design)
                .contains("| A32 | Steuerübersicht und Summen lesen; zusätzlich A2–A4 und volle Sicht nach 4.3 |")
                .contains("| A33 | CSV/XLSX anfordern und herunterladen; zusätzlich A32 |")
                .contains("`treuhaender` erhält A32–A35 ausschliesslich für ein freigegebenes,");
    }

    @Test
    void steuerrechteDesTreuhaendersBleibenOhneJahrespruefungGesperrt() {
        for (Aktion aktion : List.of(Aktion.A32, Aktion.A33, Aktion.A34, Aktion.A35)) {
            Ergebnis ergebnis = Rechtematrix.ergebnis(Rolle.TREUHAENDER, aktion);
            assertThat(ergebnis).isEqualTo(Ergebnis.NUR_MIT_JAHRESFREIGABE);
            assertThat(ergebnis.zugaenglich()).isFalse();
        }
    }

    @Test
    void maschinenlesbareMatrixEntsprichtSpecsUndHttpErgebnissen() throws IOException {
        JsonNode json = JSON.readTree(MASCHINENLESBARE_MATRIX.toFile());
        assertThat(json.path("nichtAngemeldet").asText()).isEqualTo("401");

        Map<Aktion, Map<Rolle, Ergebnis>> spec = new java.util.LinkedHashMap<>(
                lesen(Files.readAllLines(REQUIREMENTS)));
        spec.putAll(lesen(Files.readAllLines(WISSEN_REQUIREMENTS)));
        spec.putAll(lesen(Files.readAllLines(VERWALTUNG_REQUIREMENTS)));
        spec.putAll(lesen(Files.readAllLines(PRODUKTIVIMPORT_REQUIREMENTS)));
        steueraktionen(Files.readString(STEUER_DESIGN))
                .forEach((aktion, rollen) -> assertThat(spec.get(aktion)).as(aktion.toString()).isEqualTo(rollen));

        Map<Aktion, JsonNode> dateizeilen = new java.util.LinkedHashMap<>();
        json.path("aktionen").forEach(zeile -> {
            Aktion aktion = Aktion.valueOf(zeile.path("id").asText());
            assertThat(zeile.path("quelle").asText()).as(aktion.toString()).isEqualTo(quelle(aktion));
            assertThat(dateizeilen.put(aktion, zeile)).as("doppelte Zeile " + aktion).isNull();
        });
        assertThat(dateizeilen.keySet()).containsExactlyInAnyOrderElementsOf(spec.keySet());

        spec.forEach((aktion, rollen) -> rollen.forEach((rolle, ergebnis) -> {
            JsonNode zelle = dateizeilen.get(aktion).path("rollen").path(rolle.code());
            assertThat(RechtematrixZelle.ergebnis(zelle.path("ergebnis").asText()))
                    .as(aktion + " " + rolle.code()).isEqualTo(ergebnis);
            assertThat(zelle.path("http")).as(aktion + " " + rolle.code() + " HTTP")
                    .isEqualTo(JSON.valueToTree(httpErgebnisse(ergebnis)));
        }));
    }

    @Test
    void frontendAktionenUndRollenEntsprechenDerBackendRechtematrix() throws IOException {
        String rechteText = Files.readString(FRONTEND_RECHTE);
        Matcher typ = FRONTEND_AKTION_TYP.matcher(rechteText);
        assertThat(typ.find()).as("Frontend-Aktionstyp").isTrue();
        Set<String> typen = Arrays.stream(typ.group(1).split("\\s*\\|\\s*"))
                .map(aktion -> aktion.replace("'", ""))
                .filter(aktion -> !aktion.isBlank())
                .collect(Collectors.toCollection(LinkedHashSet::new));

        Map<String, Set<String>> rollenNachAktion = new LinkedHashMap<>();
        Matcher zeile = FRONTEND_RECHTE_ZEILE.matcher(rechteText);
        while (zeile.find()) {
            Set<String> rollen = new LinkedHashSet<>();
            Matcher rolle = FRONTEND_ROLLE.matcher(zeile.group(2));
            while (rolle.find()) {
                rollen.add(rolle.group(1));
            }
            assertThat(rollenNachAktion.put(zeile.group(1), rollen))
                    .as("Doppelte Frontend-Zuordnung für " + zeile.group(1)).isNull();
        }

        Set<String> erwarteteAktionen = Arrays.stream(Aktion.values()).map(Enum::name)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        erwarteteAktionen.addAll(List.of("EXPORT", "VOLLSTAENDIGKEIT"));
        assertThat(typen).containsExactlyInAnyOrderElementsOf(erwarteteAktionen);
        assertThat(rollenNachAktion.keySet()).containsExactlyInAnyOrderElementsOf(typen);

        for (Aktion aktion : Aktion.values()) {
            Set<String> erwarteteRollen = Arrays.stream(Rolle.values())
                    .filter(rolle -> {
                        Ergebnis ergebnis = Rechtematrix.ergebnis(rolle, aktion);
                        return ergebnis != Ergebnis.VERBOTEN && ergebnis != Ergebnis.NICHT_SICHTBAR;
                    })
                    .map(Rolle::code)
                    .collect(Collectors.toCollection(LinkedHashSet::new));
            assertThat(rollenNachAktion.get(aktion.name())).as(aktion.toString()).isEqualTo(erwarteteRollen);
        }
        assertThat(rollenNachAktion.get("EXPORT")).containsExactlyInAnyOrder("inhaber", "treuhaender");
        assertThat(rollenNachAktion.get("VOLLSTAENDIGKEIT"))
                .containsExactlyInAnyOrder("inhaber", "treuhaender", "geschaeftsstelle");

        Matcher menueAktion = FRONTEND_MENUE_AKTION.matcher(Files.readString(FRONTEND_NAVIGATION));
        while (menueAktion.find()) {
            assertThat(rollenNachAktion).as("Menüaktion ohne Rechtezuordnung")
                    .containsKey(menueAktion.group(1));
        }
    }

    @Test
    void unbekannterZellentextIstRot() {
        assertThatThrownBy(() -> lesen(List.of(
                "| Nr. | Aktion | `inhaber` | `mitarbeiter` | `treuhaender` | `geschaeftsstelle` ¹ |",
                "| A1 | Dokumente erfassen (Upload, Handy) | erlaubt | erlaubt | vielleicht | erlaubt |")))
                .hasMessageContaining("vielleicht");
    }

    @Test
    void zusaetzlicheZeileIstRot() {
        assertThatThrownBy(() -> lesen(List.of(
                "| Nr. | Aktion | `inhaber` | `mitarbeiter` | `treuhaender` | `geschaeftsstelle` ¹ |",
                "| A99 | Neu | erlaubt | erlaubt | erlaubt | erlaubt |")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void zeileOhneNummerIstRot() {
        for (String zeile : List.of("| B1 | Neu | erlaubt | erlaubt | erlaubt | erlaubt |",
                "|A15| Neu | erlaubt | erlaubt | erlaubt | erlaubt |")) {
            assertThatThrownBy(() -> lesen(List.of(
                    "| Nr. | Aktion | `inhaber` | `mitarbeiter` | `treuhaender` | `geschaeftsstelle` ¹ |",
                    "| --- | --- | --- | --- | --- | --- |", zeile)))
                    .as(zeile).hasMessageContaining("ohne Nummer");
        }
    }

    @Test
    void abweichendeAktionIstRot() {
        assertThatThrownBy(() -> lesen(List.of(
                "| Nr. | Aktion | `inhaber` | `mitarbeiter` | `treuhaender` | `geschaeftsstelle` ¹ |",
                "| A7 | Freigeben | erlaubt | 403 | 403 | erlaubt |")))
                .hasMessageContaining("Bestätigen");
    }

    /**
     * Liest die Zeilen der ersten Tabelle mit dem gemeinsamen Tabellenkopf der Berechtigungsquellen
     * ({@code | Nr. | Aktion |}
     * und die Rollen wie in Spec 01, Req 2.6) in einer {@code requirements.md}; spätere Tabellen derselben Datei nicht.
     * Jede der vier Quellen hat genau eine solche Tabelle.
     */
    static Map<Aktion, Map<Rolle, Ergebnis>> lesen(List<String> zeilen) {
        Map<Aktion, Map<Rolle, Ergebnis>> matrix = new java.util.LinkedHashMap<>();
        boolean inTabelle = false;
        for (String zeile : zeilen) {
            if (zeile.startsWith("| Nr. |")) {
                assertThat(zellen(zeile)).containsExactlyElementsOf(KOPF);
                inTabelle = matrix.isEmpty();
                continue;
            }
            if (!zeile.startsWith("|")) {
                inTabelle = false;
                continue;
            }
            if (!inTabelle || TRENNZEILE.matcher(zeile).matches()) {
                continue;
            }
            if (!ZEILE.matcher(zeile).matches()) {
                throw new IllegalArgumentException("Zeile der Rechtematrix ohne Nummer A<n>: " + zeile);
            }
            List<String> z = zellen(zeile);
            assertThat(z).as(zeile).hasSize(KOPF.size());
            Aktion aktion = Aktion.valueOf(z.getFirst());
            assertThat(z.get(1).replace("`", "")).as("Aktion " + aktion).isEqualTo(aktion.bezeichnung());
            Map<Rolle, Ergebnis> ergebnisse = new EnumMap<>(Rolle.class);
            Rolle[] rollen = Rolle.values();
            for (int i = 0; i < rollen.length; i++) {
                ergebnisse.put(rollen[i], RechtematrixZelle.ergebnis(z.get(2 + i)));
            }
            assertThat(matrix.put(aktion, ergebnisse)).as("doppelte Zeile " + aktion).isNull();
        }
        return matrix;
    }

    private static Map<Aktion, Map<Rolle, Ergebnis>> steueraktionen(String design) {
        assertThat(design).contains(
                "`treuhaender` erhält A32–A35 ausschliesslich für ein freigegebenes,",
                "`mitarbeiter` und `geschaeftsstelle` erhalten keine Steuerrechte.");
        assertThat(design).contains(
                "| A32 | Steuerübersicht und Summen lesen; zusätzlich A2–A4 und volle Sicht nach 4.3 |",
                "| A33 | CSV/XLSX anfordern und herunterladen; zusätzlich A32 |");
        Map<Rolle, Ergebnis> mitJahresfreigabe = Map.of(
                Rolle.INHABER, Ergebnis.ERLAUBT,
                Rolle.MITARBEITER, Ergebnis.VERBOTEN,
                Rolle.TREUHAENDER, Ergebnis.NUR_MIT_JAHRESFREIGABE,
                Rolle.GESCHAEFTSSTELLE, Ergebnis.VERBOTEN);
        Map<Aktion, Map<Rolle, Ergebnis>> steuer = new java.util.LinkedHashMap<>();
        for (Aktion aktion : List.of(Aktion.A32, Aktion.A33)) {
            steuer.put(aktion, mitJahresfreigabe);
        }
        return steuer;
    }

    private static List<String> zellen(String zeile) {
        String innen = zeile.strip().substring(1, zeile.strip().length() - 1);
        return Arrays.stream(innen.split("\\|")).map(String::strip).toList();
    }

    private static String quelle(Aktion aktion) {
        if (aktion.compareTo(Aktion.A15) >= 0 && aktion.compareTo(Aktion.A19) <= 0) {
            return "Spec 04, Req 12.1";
        }
        if (aktion.compareTo(Aktion.A20) >= 0 && aktion.compareTo(Aktion.A23) <= 0) {
            return "Spec 06, Req 4.1";
        }
        if (aktion == Aktion.A24) {
            return "Spec 02, Req 15.5";
        }
        if (aktion.compareTo(Aktion.A25) >= 0 && aktion.compareTo(Aktion.A29) <= 0) {
            return "Spec 09, Req 15.1";
        }
        return "Spec 01, Req 2.6";
    }

    static List<String> httpErgebnisse(Ergebnis ergebnis) {
        return switch (ergebnis) {
            case ERLAUBT, NUR_LESEND, NUR_SELBST_ERFASSTE -> List.of("2XX");
            case VERBOTEN -> List.of("403");
            case NICHT_SICHTBAR -> List.of("404");
            case NUR_EIGENE -> List.of("2XX", "404");
            case NUR_MIT_JAHRESFREIGABE -> List.of("2XX", "403");
        };
    }
}
