package ch.urinet.archiv.konfiguration.domain;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;

/** Unveränderliches Abbild der fachlichen Konfiguration eines Mandanten. */
public record Konfiguration(int version, Einstellungen einstellungen, List<Art> arten,
                            List<Klassifikation> klassifikationen, List<Regel> regeln, KiTexte kiTexte,
                            List<DateinamenRegel> dateinamenRegeln, SteuerKonfiguration steuer) {

    /** Schema einer Art ohne Zusatzfelder. */
    public static final String OHNE_ZUSATZ = "{\"additionalProperties\":false,\"properties\":{},\"type\":\"object\"}";
    private static final Set<String> EINSTELLUNGEN_MIT_WERTEN = Set.of(
            "geschaeftsjahrEnde", "branding.primaerfarbe", "chat.aufbewahrungMonate",
            "webseitenChat.aufbewahrungTage", "wissen.budgetTokens", "wissen.lintBudgetTokens",
            "wissen.monatsbudgetTokens", "wissen.lintZeitplan.wochentag", "wissen.lintZeitplan.stunde",
            "stapel.leerSchwelleProzent", "erstklassifizierung.modus");
    private static final Set<String> AENDERUNGEN_MIT_WERTEN = java.util.stream.Stream.concat(
            Einstellungskatalog.alle().stream()
                    .map(Einstellungskatalog.Einstellung::schluessel)
                    .filter(EINSTELLUNGEN_MIT_WERTEN::contains)
                    .map(schluessel -> "einstellungen." + schluessel),
            Set.of("arten.*.name", "arten.*.beschreibung", "arten.*.aufbewahrung.jahre",
                    "arten.*.gesetzlichePflicht", "klassifikationen.*.name", "klassifikationen.*.beschreibung")
                    .stream()).collect(java.util.stream.Collectors.toUnmodifiableSet());
    private static final long PROMPT_ZEICHEN_MAX = 24_000;
    private static final Pattern GESCHAEFTSJAHR_ENDE = Pattern.compile("^\\d{2}-\\d{2}$");
    private static final Pattern ARTCODE = Pattern.compile("^[A-Z][A-Z0-9_]{1,39}$");
    private static final Pattern KLASSIFIKATIONSCODE = Pattern.compile("^[a-z][a-z0-9_]{0,39}$");
    private static final Set<String> RESERVIERTE_PUBLIC_PARAMETER = Set.of("q", "reihe", "jahr", "ausgabe", "seite",
            "pro_seite", "dateiname", "id", "sortierung", "gespraech_id", "zugriff", "veroeffentlicht", "seit", "max",
            "referenz", "groesse", "status", "url");

    public Konfiguration(int version, Einstellungen einstellungen, List<Art> arten) {
        this(version, einstellungen, arten, List.of(), List.of(), KiTexte.LEER);
    }

    public Konfiguration(int version, Einstellungen einstellungen, List<Art> arten,
                         List<Klassifikation> klassifikationen) {
        this(version, einstellungen, arten, klassifikationen, List.of(), KiTexte.LEER);
    }

    public Konfiguration(int version, Einstellungen einstellungen, List<Art> arten,
                         List<Klassifikation> klassifikationen, List<Regel> regeln) {
        this(version, einstellungen, arten, klassifikationen, regeln, KiTexte.LEER, List.of());
    }

    public Konfiguration(int version, Einstellungen einstellungen, List<Art> arten,
                         List<Klassifikation> klassifikationen, List<Regel> regeln, KiTexte kiTexte) {
        this(version, einstellungen, arten, klassifikationen, regeln, kiTexte, List.of(), SteuerKonfiguration.LEER);
    }

    public Konfiguration(int version, Einstellungen einstellungen, List<Art> arten,
                         List<Klassifikation> klassifikationen, List<Regel> regeln, KiTexte kiTexte,
                         List<DateinamenRegel> dateinamenRegeln) {
        this(version, einstellungen, arten, klassifikationen, regeln, kiTexte, dateinamenRegeln,
                SteuerKonfiguration.LEER);
    }

    /** Die Arten stehen nach Code sortiert, damit Abbilder aus Migration und App gleich aufgebaut sind. */
    public Konfiguration {
        arten = arten == null ? List.of() : arten.stream().sorted(Comparator.comparing(Art::code)).toList();
        klassifikationen = klassifikationen == null ? List.of()
                : klassifikationen.stream()
                        .sorted(Comparator.comparing(Klassifikation::code, Comparator.nullsFirst(String::compareTo)))
                        .toList();
        regeln = regeln == null ? List.of()
                : regeln.stream().sorted(Comparator.comparing(Regel::code, Comparator.nullsFirst(String::compareTo)))
                        .toList();
        kiTexte = kiTexte == null ? KiTexte.LEER : kiTexte;
        dateinamenRegeln = dateinamenRegeln == null ? List.of()
                : dateinamenRegeln.stream().sorted(Comparator.comparingInt(DateinamenRegel::nr)).toList();
        steuer = steuer == null ? SteuerKonfiguration.LEER : steuer;
    }

    /**
     * {@code true}, wenn das Abbild keine KI-Texte enthielt (gespeichert vor Changeset 048): Der Konstruktor ersetzt
     * {@code null} durch genau die Instanz {@link KiTexte#LEER}, gelesene oder gebaute KI-Texte sind eigene Instanzen.
     */
    public boolean ohneKiTexte() {
        return kiTexte == KiTexte.LEER;
    }

    /** Liefert alle Prüfungen, die ohne die späteren Konfigurationsattribute möglich sind. */
    public List<Befund> pruefen() {
        List<Befund> befunde = new ArrayList<>();
        if (version < 1) {
            befunde.add(new Befund("version", "VERSION_UNGUELTIG", "Die Konfigurationsversion muss positiv sein."));
        }
        if (codepunkte(kiTexte.rolle()) > 8000 || codepunkte(kiTexte.feldregeln()) > 8000) {
            befunde.add(new Befund("kiTexte", "TEXT_ZU_LANG", "Ein KI-Text überschreitet 8'000 Zeichen."));
        }
        if (promptZeichen() > PROMPT_ZEICHEN_MAX) {
            befunde.add(new Befund("kiTexte", "TEXTE_ZU_LANG",
                    "Die Texte im KI-Prompt überschreiten zusammen 24'000 Zeichen."));
        }
        if (arten.size() > 200) {
            befunde.add(new Befund("arten", "ANZAHL_UNGUELTIG", "Die Konfiguration enthält zu viele Dokumentarten."));
        }
        if (einstellungen != null && !geschaeftsjahrEndeGueltig(einstellungen.geschaeftsjahrEnde())) {
            befunde.add(new Befund("einstellungen.geschaeftsjahrEnde", "DATUM_UNGUELTIG",
                    "Das Geschäftsjahresende ist kein gültiger Tag im Format MM-TT."));
        }
        if (einstellungen != null) {
            if (!Einstellungskatalog.uidGueltig(einstellungen.kennungen().uid())) {
                befunde.add(new Befund("einstellungen.kennungen.uid", "WERT_UNGUELTIG",
                        "Die UID hat nicht das erwartete Format."));
            }
            if (!Einstellungskatalog.ibansGueltig(einstellungen.kennungen().ibans())) {
                befunde.add(new Befund("einstellungen.kennungen.ibans", "WERT_UNGUELTIG",
                        "Die Liste darf höchstens 20 nicht leere Einträge mit höchstens 34 Zeichen und ohne Steuerzeichen enthalten."));
            }
            if (!Einstellungskatalog.brandingNameGueltig(einstellungen.branding().name())) {
                befunde.add(new Befund("einstellungen.branding.name", "WERT_UNGUELTIG",
                        "Der Name muss 1 bis 60 Zeichen lang sein und darf keine Steuerzeichen oder Markup enthalten."));
            }
            if (!Einstellungskatalog.primaerfarbeGueltig(einstellungen.branding().primaerfarbe())) {
                befunde.add(new Befund("einstellungen.branding.primaerfarbe", "WERT_UNGUELTIG",
                        "Die Farbe muss ein gültiger RGB-Wert mit genügend Kontrast sein."));
            }
            zahlPruefen(befunde, Einstellungskatalog.Zahl.CHAT_AUFBEWAHRUNG,
                    einstellungen.chat().aufbewahrungMonate());
            zahlPruefen(befunde, Einstellungskatalog.Zahl.WEBSEITEN_CHAT_AUFBEWAHRUNG,
                    einstellungen.webseitenChat().aufbewahrungTage());
            zahlPruefen(befunde, Einstellungskatalog.Zahl.WISSEN_BUDGET, einstellungen.wissen().budgetTokens());
            zahlPruefen(befunde, Einstellungskatalog.Zahl.WISSEN_LINT_BUDGET,
                    einstellungen.wissen().lintBudgetTokens());
            zahlPruefen(befunde, Einstellungskatalog.Zahl.WISSEN_MONATSBUDGET,
                    einstellungen.wissen().monatsbudgetTokens());
            zahlPruefen(befunde, Einstellungskatalog.Zahl.WISSEN_LINT_STUNDE,
                    einstellungen.wissen().lintZeitplan().stunde());
            BigDecimal schwelle = einstellungen.stapel().leerSchwelleProzent();
            if (schwelle != null && (schwelle.compareTo(Einstellungskatalog.STAPEL_LEER_MIN) < 0
                    || schwelle.compareTo(Einstellungskatalog.STAPEL_LEER_MAX) > 0)) {
                befunde.add(new Befund("einstellungen.stapel.leerSchwelleProzent", "WERT_UNGUELTIG",
                        "Die Leerseiten-Schwelle muss zwischen 0.1 und 3 Prozent liegen."));
            }
            if (!Einstellungskatalog.ERSTKLASSIFIZIERUNG_MODI
                    .contains(einstellungen.erstklassifizierung().wirksamerModus())) {
                befunde.add(new Befund("einstellungen.erstklassifizierung.modus", "WERT_UNGUELTIG",
                        "Wählen Sie einen unterstützten Modus der Erstklassifizierung."));
            }
        }
        Set<String> codes = new HashSet<>();
        Map<String, Art> nachCode = nachCode(arten);
        steuerPruefen(befunde, nachCode);
        for (Art art : arten) {
            if (!codes.add(art.code())) {
                befunde.add(new Befund("arten." + art.code(), "DOKUMENTART_DOPPELT",
                        "Der Dokumentart-Code kommt mehrfach vor."));
            }
            if (art.belegnummerMuster().size() > 20 || art.belegnummerMuster().stream()
                    .anyMatch(muster -> !BelegnummerMuster.gueltig(muster))) {
                befunde.add(new Befund("arten." + art.code() + ".belegnummerMuster", "MUSTER_UNGUELTIG",
                        "Ein Belegnummer-Muster ist ungültig."));
            }
            if (art.qrReferenzMuster() != null && !QrReferenzMuster.gueltig(art.qrReferenzMuster())) {
                befunde.add(new Befund("arten." + art.code() + ".qrReferenzMuster", "MUSTER_UNGUELTIG",
                        "Das Muster für die QR-Referenz ist ungültig."));
            }
            artReferenzPruefen(befunde, nachCode, art, art.fremdbelegArt(), "fremdbelegArt");
            artReferenzPruefen(befunde, nachCode, art, art.ohneZahlungsdatenArt(), "ohneZahlungsdatenArt");
            if ("FELD".equals(art.aufbewahrung().ab())
                    ? art.aufbewahrung().feld() == null
                        || !art.pflichtfelder().contains("zusatz." + art.aufbewahrung().feld())
                    : art.aufbewahrung().feld() != null) {
                befunde.add(new Befund("arten." + art.code() + ".aufbewahrung.feld", "FRISTFELD_UNGUELTIG",
                        "Der Fristbezug FELD benötigt ein pflichtiges Zusatzfeld."));
            }
            if ("WISSENSQUELLE".equals(art.code())) {
                befunde.add(new Befund("arten.WISSENSQUELLE", "DOKUMENTART_ENTFALLEN",
                        "Die Dokumentart WISSENSQUELLE ist entfallen. Bitte exportieren Sie die aktuelle Konfiguration."));
            }
        }
        Map<String, Klassifikation> klassifikationenNachCode = new TreeMap<>();
        if (klassifikationen.size() > 50) {
            befunde.add(new Befund("klassifikationen", "ANZAHL_UNGUELTIG",
                    "Die Konfiguration enthält zu viele Klassifikationen."));
        }
        for (Klassifikation klassifikation : klassifikationen) {
            String code = klassifikation.code();
            if (code == null || !KLASSIFIKATIONSCODE.matcher(code).matches()) {
                befunde.add(new Befund("klassifikationen", "CODE_UNGUELTIG",
                        "Ein Klassifikations-Code ist ungültig."));
            } else if (klassifikationenNachCode.putIfAbsent(code, klassifikation) != null) {
                befunde.add(new Befund("klassifikationen." + code, "CODE_DOPPELT",
                        "Der Klassifikations-Code kommt mehrfach vor."));
            }
            if (!text(klassifikation.name(), 100) || !optionalerText(klassifikation.beschreibung(), 1000)) {
                befunde.add(new Befund("klassifikationen." + code, "TEXT_UNGUELTIG",
                        "Name oder Beschreibung der Klassifikation ist ungültig."));
            }
            if ("zugriff".equals(code) || "veroeffentlicht".equals(code)
                    || klassifikation.oeffentlichFilter() && RESERVIERTE_PUBLIC_PARAMETER.contains(code)) {
                befunde.add(new Befund("klassifikationen." + code, "PARAMETER_RESERVIERT",
                        "Der Klassifikations-Code ist für ein reserviertes Feld oder einen reservierten Parameter belegt."));
            }
            if (klassifikation.werte().size() > 500) {
                befunde.add(new Befund("klassifikationen." + code + ".werte", "ANZAHL_UNGUELTIG",
                        "Die Klassifikation enthält zu viele Werte."));
            }
            Set<String> wertCodes = new HashSet<>();
            for (KlassifikationWert wert : klassifikation.werte()) {
                String wertCode = wert.code();
                if (wertCode == null || !KLASSIFIKATIONSCODE.matcher(wertCode).matches()) {
                    befunde.add(new Befund("klassifikationen." + code + ".werte", "CODE_UNGUELTIG",
                            "Ein Wert-Code ist ungültig."));
                } else if (!wertCodes.add(wertCode)) {
                    befunde.add(new Befund("klassifikationen." + code + ".werte." + wertCode, "CODE_DOPPELT",
                            "Der Wert-Code kommt mehrfach vor."));
                }
                if (!text(wert.name(), 100) || !optionalerText(wert.beschreibung(), 1000)) {
                    befunde.add(new Befund("klassifikationen." + code + ".werte." + wertCode, "TEXT_UNGUELTIG",
                            "Name oder Beschreibung des Werts ist ungültig."));
                }
            }
        }
        for (Art art : arten) {
            Set<String> zugeordnete = new HashSet<>();
            for (ArtKlassifikation zuordnung : art.klassifikationen()) {
                Klassifikation klassifikation = klassifikationenNachCode.get(zuordnung.klassifikation());
                if (!zugeordnete.add(zuordnung.klassifikation()) || klassifikation == null) {
                    befunde.add(new Befund("arten." + art.code() + ".klassifikationen",
                            "KLASSIFIKATION_UNGUELTIG", "Eine Klassifikation der Art fehlt oder ist doppelt zugeordnet."));
                    continue;
                }
                if (!klassifikation.aktiv() && (zuordnung.pflicht() || zuordnung.standardWert() != null)) {
                    befunde.add(new Befund("arten." + art.code() + ".klassifikationen."
                            + zuordnung.klassifikation(), "KLASSIFIKATION_UNGUELTIG",
                            "Eine inaktive Klassifikation darf in der Art weder Pflicht sein noch einen Standardwert tragen."));
                }
                if (zuordnung.standardWert() != null && klassifikation.werte().stream()
                        .noneMatch(wert -> wert.code().equals(zuordnung.standardWert()) && wert.aktiv())) {
                    befunde.add(new Befund("arten." + art.code() + ".klassifikationen."
                            + zuordnung.klassifikation(), "STANDARDWERT_UNGUELTIG",
                            "Der Standardwert fehlt oder ist inaktiv."));
                }
            }
        }
        regelnPruefen(befunde, nachCode);
        dateinamenRegelnPruefen(befunde, nachCode);
        return List.copyOf(befunde);
    }

    private void steuerPruefen(List<Befund> befunde, Map<String, Art> artenNachCode) {
        if (steuer.kategorien().size() > 200) {
            befunde.add(new Befund("steuer.kategorien", "ANZAHL_UNGUELTIG",
                    "Die Konfiguration enthält zu viele Steuerkategorien."));
        }
        if (steuer.funktionAktiv() && steuer.kategorien().stream()
                .noneMatch(kategorie -> kategorie.aktiv() && !kategorie.gesperrt())) {
            befunde.add(new Befund("steuer.funktionAktiv", "STEUERKATEGORIE_FEHLT",
                    "Die Steuerfunktion benötigt mindestens eine freigegebene aktive Kategorie."));
        }
        Set<String> codes = new HashSet<>();
        for (SteuerkategorieEinstellung kategorie : steuer.kategorien()) {
            String code = kategorie.code();
            String pfad = "steuer.kategorien." + (code == null ? "unbekannt" : code);
            if (code == null || !Pattern.matches("^[A-Z][A-Z0-9_]{1,39}$", code)) {
                befunde.add(new Befund("steuer.kategorien", "CODE_UNGUELTIG",
                        "Ein Steuerkategorie-Code ist ungültig."));
            } else if (!codes.add(code)) {
                befunde.add(new Befund(pfad, "CODE_DOPPELT",
                        "Der Steuerkategorie-Code kommt mehrfach vor."));
            }
            if (!text(kategorie.name(), 100) || !optionalerText(kategorie.beschreibung(), 1000)) {
                befunde.add(new Befund(pfad, "TEXT_UNGUELTIG",
                        "Name oder Beschreibung der Steuerkategorie ist ungültig."));
            }
            if (kategorie.bereich() == null) {
                befunde.add(new Befund(pfad + ".bereich", "WERT_UNGUELTIG",
                        "Der Geltungsbereich der Steuerkategorie fehlt."));
            } else if (steuer.mandantenart() == SteuerMandantenart.FIRMA
                    && kategorie.bereich() == SteuerAnwendungsbereich.PRIVAT) {
                befunde.add(new Befund(pfad + ".bereich", "PRIVATE_KATEGORIE_UNZULAESSIG",
                        "Ein Firmenmandant darf keine privaten Steuerkategorien führen."));
            }
            if (kategorie.status() == null) {
                befunde.add(new Befund(pfad + ".status", "WERT_UNGUELTIG",
                        "Der Status der Steuerkategorie fehlt."));
            }
            if (kategorie.mindestVertraulichkeit() == null) {
                befunde.add(new Befund(pfad + ".mindestVertraulichkeit", "WERT_UNGUELTIG",
                        "Die Mindest-Vertraulichkeit der Steuerkategorie fehlt."));
            }
            if (kategorie.besondersSchuetzenswert() && !kategorie.gesperrt()) {
                befunde.add(new Befund(pfad + ".status", "STEUERKATEGORIE_GESPERRT",
                        "Besonders schützenswerte Kategorien bleiben bis zur Umsetzung von Spec 11, Aufgabe 33.3, gesperrt."));
            }
            if (kategorie.gesperrt() && !kategorie.besondersSchuetzenswert()) {
                befunde.add(new Befund(pfad + ".besondersSchuetzenswert", "WERT_UNGUELTIG",
                        "Nur besonders schützenswerte Kategorien können bis zur Umsetzung von Spec 11, Aufgabe 33.3, gesperrt sein."));
            }
            Set<String> arten = new HashSet<>();
            for (String artCode : kategorie.dokumentarten()) {
                Art art = artenNachCode.get(artCode);
                if (!arten.add(artCode) || art == null || !art.aktiv()) {
                    befunde.add(new Befund(pfad + ".dokumentarten", "DOKUMENTART_UNGUELTIG",
                            "Eine eingeschränkte Dokumentart fehlt, ist inaktiv oder doppelt."));
                    break;
                }
            }
        }
    }

    private void dateinamenRegelnPruefen(List<Befund> befunde, Map<String, Art> artenNachCode) {
        if (dateinamenRegeln.size() > 100) {
            befunde.add(new Befund("dateinamenRegeln", "ANZAHL_UNGUELTIG",
                    "Die Konfiguration enthält zu viele Dateinamen-Regeln."));
        }
        Set<Integer> nummern = new HashSet<>();
        for (int i = 0; i < dateinamenRegeln.size(); i++) {
            DateinamenRegel regel = dateinamenRegeln.get(i);
            String pfad = "dateinamenRegeln[" + i + "]";
            if (regel == null || regel.nr() < 1 || !nummern.add(regel.nr())) {
                befunde.add(new Befund(pfad + ".nr", "WERT_UNGUELTIG",
                        "Die Nummer einer Dateinamen-Regel muss positiv und eindeutig sein."));
                continue;
            }
            if (regel.muster() == null || regel.muster().isBlank() || regel.muster().length() > 1000) {
                befunde.add(new Befund(pfad + ".muster", "MUSTER_UNGUELTIG",
                        "Das Muster der Dateinamen-Regel ist ungültig."));
                continue;
            }
            Set<String> gruppen;
            try {
                gruppen = Pattern.compile(regel.muster(), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE)
                        .namedGroups().keySet();
            } catch (java.util.regex.PatternSyntaxException e) {
                befunde.add(new Befund(pfad + ".muster", "MUSTER_UNGUELTIG",
                        "Das Muster der Dateinamen-Regel ist ungültig."));
                continue;
            }
            Art art = regel.art() == null ? null : artenNachCode.get(regel.art());
            if (art == null) {
                befunde.add(new Befund(pfad + ".art", "ART_UNGUELTIG",
                        "Die Dokumentart der Dateinamen-Regel fehlt."));
            }
            if (regel.felder().isEmpty() || regel.felder().entrySet().stream().anyMatch(e ->
                    !Set.of("belegnummer", "periode", "partner", "person").contains(e.getKey())
                            || e.getValue() == null || !gruppen.contains(e.getValue()))) {
                befunde.add(new Befund(pfad + ".felder", "FELDER_UNGUELTIG",
                        "Jedes Dateinamen-Feld muss auf eine benannte Gruppe des Musters verweisen."));
            }
        }
    }

    private void regelnPruefen(List<Befund> befunde, Map<String, Art> artenNachCode) {
        if (regeln.size() > 200) {
            befunde.add(new Befund("regeln", "ANZAHL_UNGUELTIG", "Die Konfiguration enthält zu viele Regeln."));
        }
        Set<String> codes = new HashSet<>();
        for (Regel regel : regeln) {
            String pfad = regel.code() != null && KLASSIFIKATIONSCODE.matcher(regel.code()).matches()
                    ? "regeln." + regel.code() : "regeln";
            if (regel.code() == null || !KLASSIFIKATIONSCODE.matcher(regel.code()).matches()) {
                befunde.add(new Befund(pfad, "CODE_UNGUELTIG", "Ein Regel-Code ist ungültig."));
            } else if (!codes.add(regel.code())) {
                befunde.add(new Befund(pfad, "CODE_DOPPELT", "Der Regel-Code kommt mehrfach vor."));
            }
            if (!text(regel.meldung(), 300)) {
                befunde.add(new Befund(pfad + ".meldung", "TEXT_UNGUELTIG", "Die Regelmeldung ist ungültig."));
            }
            if (!"FEHLER".equals(regel.schwere()) && !"WARNUNG".equals(regel.schwere())) {
                befunde.add(new Befund(pfad + ".schwere", "SCHWERE_UNGUELTIG",
                        "Die Regelschwere muss FEHLER oder WARNUNG sein."));
            }
            if (regel.art() != null && !artenNachCode.containsKey(regel.art())) {
                befunde.add(new Befund(pfad + ".art", "REGEL_ART_UNGUELTIG",
                        "Die Dokumentart der Regel fehlt."));
                continue;
            }
            Regel.Parameter parameter;
            try {
                parameter = regel.typisierteParameter();
            } catch (IllegalArgumentException e) {
                befunde.add(new Befund(pfad + ".parameter", "REGEL_PARAMETER_UNGUELTIG",
                        "Die Regelparameter passen nicht zum Regeltyp."));
                continue;
            }
            if (parameter.felder().stream().anyMatch(feld -> !Regel.feldGueltig(feld))) {
                befunde.add(new Befund(pfad + ".parameter", "REGEL_FELD_UNGUELTIG",
                        "Ein Feldname der Regel ist ungültig."));
                continue;
            }
            List<Art> betroffeneArten = regel.art() == null
                    ? arten : List.of(artenNachCode.get(regel.art()));
            // geschaeftsjahr ist nur als Folge- oder Zeitraumfeld einer FOLGE lesbar, nicht in den übrigen Regeltypen.
            if (parameter.felder().stream().anyMatch(feld ->
                    !(parameter instanceof Regel.Folge && "geschaeftsjahr".equals(feld))
                    && betroffeneArten.stream().anyMatch(art -> !regelFeldVorhanden(art, feld)))) {
                befunde.add(new Befund(pfad + ".parameter", "REGEL_FELD_UNGUELTIG",
                        "Ein Feld der Regel ist in der Dokumentart nicht verfügbar."));
            }
            if (parameter instanceof Regel.Folge folge
                    && (!folge.muster() && betroffeneArten.stream().anyMatch(art ->
                    !regelGanzzahlFeld(art, folge.feld()))
                    || folge.zeitraum() == Regel.Zeitraum.FELD && betroffeneArten.stream().anyMatch(art ->
                    !regelGanzzahlFeld(art, folge.zeitraumFeld())))) {
                befunde.add(new Befund(pfad + ".parameter", "REGEL_FELD_UNGUELTIG",
                        "Ein Folgefeld muss ganzzahlig sein."));
            }
            if (parameter instanceof Regel.Erwartet erwartet
                    && !expectedDatum(erwartet.datum(), betroffeneArten)) {
                befunde.add(new Befund(pfad + ".parameter.datum", "REGEL_FELD_UNGUELTIG",
                        "Das Bezugsfeld der erwarteten Regel muss ein Datumsfeld sein."));
            }
            if (parameter instanceof Regel.Folge folge && folge.muster()
                    && betroffeneArten.stream().anyMatch(art -> art.belegnummerMuster().stream()
                    .noneMatch(Konfiguration::nummernMusterMitNr))) {
                befunde.add(new Befund(pfad + ".parameter.muster", "REGEL_MUSTER_UNGUELTIG",
                        "Die Dokumentart hat kein Belegnummer-Muster mit einer Gruppe nr."));
            }
        }
    }

    private static boolean regelFeldVorhanden(Art art, String feld) {
        if (feld.startsWith("zusatz.")) {
            return art.zusatzFeldTypen().containsKey(feld.substring("zusatz.".length()));
        }
        if (feld.startsWith("klassifikation.")) {
            String code = feld.substring("klassifikation.".length());
            return art.klassifikationen().stream().anyMatch(zuordnung -> code.equals(zuordnung.klassifikation()));
        }
        if (art.pflichtfelder().contains(feld)) {
            return true;
        }
        return switch (feld) {
            case "belegnummer", "richtung", "betrag", "waehrung", "faelligkeit", "qr_referenz", "konto" ->
                    art.gruppen().contains("finanz");
            case "gueltig_ab", "gueltig_bis", "kuendigungsfrist", "naechste_frist" ->
                    art.gruppen().contains("vertrag");
            case "partner", "projekt" -> true;
            case "titel", "datum", "vertraulichkeit", "person_benutzer", "tags" -> true;
            default -> false;
        };
    }

    private static boolean regelGanzzahlFeld(Art art, String feld) {
        if ("geschaeftsjahr".equals(feld)) {
            return true;
        }
        return feld.startsWith("zusatz.")
                && "integer".equals(art.zusatzFeldTypen().get(feld.substring("zusatz.".length())));
    }

    private static boolean expectedDatum(String feld, List<Art> arten) {
        if ("BELEGDATUM".equals(feld)) {
            return true;
        }
        return feld.startsWith("zusatz.") && arten.stream().allMatch(art ->
                "date".equals(art.zusatzFeldTypen().get(feld.substring("zusatz.".length()))));
    }

    private static boolean nummernMusterMitNr(String muster) {
        try {
            java.util.regex.Pattern.compile(muster);
            boolean escape = false;
            boolean klasse = false;
            for (int i = 0; i < muster.length(); i++) {
                char zeichen = muster.charAt(i);
                if (escape) {
                    escape = false;
                } else if (zeichen == '\\') {
                    escape = true;
                } else if (zeichen == '[') {
                    klasse = true;
                } else if (zeichen == ']') {
                    klasse = false;
                } else if (!klasse && muster.startsWith("(?<nr>", i)) {
                    return true;
                }
            }
            return false;
        } catch (java.util.regex.PatternSyntaxException e) {
            return false;
        }
    }

    public List<String> ungueltigeDokumentKlassifikationen(String artCode, Map<String, List<String>> werte,
                                                           Map<String, List<String>> vorher) {
        return dokumentKlassifikationenPruefen(artCode, werte, vorher, true);
    }

    /** Wie {@link #ungueltigeDokumentKlassifikationen}, aber ohne fehlende Pflicht-Klassifikationen (Req 1.7). */
    public List<String> veralteteDokumentKlassifikationen(String artCode, Map<String, List<String>> werte,
                                                          Map<String, List<String>> vorher) {
        return dokumentKlassifikationenPruefen(artCode, werte, vorher, false);
    }

    private List<String> dokumentKlassifikationenPruefen(String artCode, Map<String, List<String>> werte,
                                                         Map<String, List<String>> vorher, boolean pflichtPruefen) {
        // Ohne Art oder mit einer Art, die der Stand nicht kennt, ist nichts zugeordnet: jeder gesetzte Code ist
        // ungültig (Req 3.5). Ob die Art existiert, prüfen die Aufrufer selbst.
        Art art = artCode == null ? null
                : arten.stream().filter(eintrag -> artCode.equals(eintrag.code())).findFirst().orElse(null);
        Map<String, Klassifikation> klassifikationenNachCode = new TreeMap<>();
        klassifikationen.forEach(klassifikation ->
                klassifikationenNachCode.put(klassifikation.code(), klassifikation));
        Map<String, ArtKlassifikation> zuordnungen = new TreeMap<>();
        if (art != null) {
            art.klassifikationen().forEach(zuordnung -> zuordnungen.put(zuordnung.klassifikation(), zuordnung));
        }
        Map<String, List<String>> gesetzt = werte == null ? Map.of() : werte;
        Map<String, List<String>> alt = vorher == null ? Map.of() : vorher;
        Set<String> ungueltig = new TreeSet<>();

        for (Map.Entry<String, List<String>> eintrag : gesetzt.entrySet()) {
            String code = eintrag.getKey();
            String sichererCode = code != null && KLASSIFIKATIONSCODE.matcher(code).matches()
                    ? code : "klassifikation";
            Klassifikation klassifikation = klassifikationenNachCode.get(code);
            ArtKlassifikation zuordnung = zuordnungen.get(code);
            List<String> liste = eintrag.getValue();
            if (zuordnung == null || klassifikation == null || liste == null || liste.size() > 500) {
                ungueltig.add(sichererCode);
                continue;
            }
            Set<String> neueWerte = new HashSet<>(liste);
            Set<String> alteWerte = new HashSet<>(alt.getOrDefault(code, List.of()));
            if (!klassifikation.aktiv() && !alteWerte.containsAll(neueWerte)
                    || !klassifikation.mehrfach() && liste.size() > 1
                    || zuordnung.pflicht() && liste.isEmpty()
                    || neueWerte.size() != liste.size()) {
                ungueltig.add(sichererCode);
                continue;
            }
            Set<String> aktiveWerte = new HashSet<>();
            klassifikation.werte().stream().filter(KlassifikationWert::aktiv)
                    .map(KlassifikationWert::code).forEach(aktiveWerte::add);
            for (String wert : liste) {
                if (!aktiveWerte.contains(wert) && !alteWerte.contains(wert)) {
                    ungueltig.add(sichererCode);
                    break;
                }
            }
        }

        for (ArtKlassifikation zuordnung : zuordnungen.values()) {
            if (pflichtPruefen && zuordnung.pflicht() && gesetzt.getOrDefault(zuordnung.klassifikation(), List.of()).isEmpty()) {
                ungueltig.add(zuordnung.klassifikation());
            }
        }
        return List.copyOf(ungueltig);
    }

    public Map<String, List<String>> beimArtwechselVorbelegen(String artCode, Map<String, List<String>> bisher) {
        Art art = arten.stream().filter(eintrag -> artCode != null && artCode.equals(eintrag.code()))
                .findFirst().orElse(null);
        if (art == null) {
            return Map.of();
        }
        Map<String, List<String>> vorhanden = bisher == null ? Map.of() : bisher;
        Map<String, List<String>> erlaubt = new TreeMap<>();
        for (ArtKlassifikation zuordnung : art.klassifikationen()) {
            List<String> werte = vorhanden.getOrDefault(zuordnung.klassifikation(), List.of());
            if (werte.isEmpty() && zuordnung.standardWert() != null) {
                werte = List.of(zuordnung.standardWert());
            }
            if (!werte.isEmpty()) {
                erlaubt.put(zuordnung.klassifikation(), List.copyOf(werte));
            }
        }
        return Map.copyOf(erlaubt);
    }

    private static boolean text(String wert, int max) {
        return wert != null && !wert.isBlank() && wert.length() <= max
                && wert.codePoints().noneMatch(c -> Character.getType(c) == Character.CONTROL);
    }

    /** Beschreibungen dürfen Zeilenumbrüche und Tabulatoren enthalten, sonst keine Steuerzeichen. */
    private static boolean optionalerText(String wert, int max) {
        return wert == null || wert.length() <= max && wert.codePoints().noneMatch(c ->
                Character.getType(c) == Character.CONTROL && c != '\n' && c != '\r' && c != '\t');
    }

    private static void artReferenzPruefen(List<Befund> befunde, Map<String, Art> arten, Art quelle, String zielCode,
                                           String feld) {
        if (zielCode == null) {
            return;
        }
        Art ziel = arten.get(zielCode);
        if (ziel == null || !ziel.aktiv() || rang(ziel.vertraulichkeit()) < rang(quelle.vertraulichkeit())) {
            befunde.add(new Befund("arten." + quelle.code() + "." + feld, "ART_REFERENZ_UNGUELTIG",
                    "Die referenzierte Art fehlt, ist inaktiv oder weniger vertraulich."));
        }
    }

    private static int rang(String vertraulichkeit) {
        if (vertraulichkeit == null) {
            return -1;
        }
        return switch (vertraulichkeit) {
            case "NORMAL" -> 0;
            case "INTERN" -> 1;
            case "PERSONAL" -> 2;
            default -> -1;
        };
    }

    public boolean gleicherInhalt(Konfiguration andere) {
        return andere != null && einstellungen.equals(andere.einstellungen) && arten.equals(andere.arten)
                && klassifikationen.equals(andere.klassifikationen) && regeln.equals(andere.regeln)
                && kiTexte.equals(andere.kiTexte) && dateinamenRegeln.equals(andere.dateinamenRegeln)
                && steuer.equals(andere.steuer);
    }

    public List<Aenderung> aenderungen(Konfiguration neu) {
        List<Aenderung> aenderungen = new ArrayList<>();
        feld(aenderungen, "einstellungen.geschaeftsjahrEnde", einstellungen.geschaeftsjahrEnde(),
                neu.einstellungen.geschaeftsjahrEnde());
        feld(aenderungen, "einstellungen.kennungen.uid", einstellungen.kennungen().uid(),
                neu.einstellungen.kennungen().uid());
        feld(aenderungen, "einstellungen.kennungen.ibans", einstellungen.kennungen().ibans(),
                neu.einstellungen.kennungen().ibans());
        feld(aenderungen, "einstellungen.branding.name", einstellungen.branding().name(),
                neu.einstellungen.branding().name());
        feld(aenderungen, "einstellungen.branding.primaerfarbe", einstellungen.branding().primaerfarbe(),
                neu.einstellungen.branding().primaerfarbe());
        feld(aenderungen, "einstellungen.chat.aufbewahrungMonate", einstellungen.chat().aufbewahrungMonate(),
                neu.einstellungen.chat().aufbewahrungMonate());
        feld(aenderungen, "einstellungen.webseitenChat.aufbewahrungTage",
                einstellungen.webseitenChat().aufbewahrungTage(), neu.einstellungen.webseitenChat().aufbewahrungTage());
        feld(aenderungen, "einstellungen.wissen.budgetTokens", einstellungen.wissen().budgetTokens(),
                neu.einstellungen.wissen().budgetTokens());
        feld(aenderungen, "einstellungen.wissen.lintBudgetTokens", einstellungen.wissen().lintBudgetTokens(),
                neu.einstellungen.wissen().lintBudgetTokens());
        feld(aenderungen, "einstellungen.wissen.monatsbudgetTokens", einstellungen.wissen().monatsbudgetTokens(),
                neu.einstellungen.wissen().monatsbudgetTokens());
        feld(aenderungen, "einstellungen.wissen.lintZeitplan.wochentag",
                einstellungen.wissen().lintZeitplan().wochentag(), neu.einstellungen.wissen().lintZeitplan().wochentag());
        feld(aenderungen, "einstellungen.wissen.lintZeitplan.stunde",
                einstellungen.wissen().lintZeitplan().stunde(), neu.einstellungen.wissen().lintZeitplan().stunde());
        feld(aenderungen, "einstellungen.stapel.leerSchwelleProzent",
                einstellungen.stapel().leerSchwelleProzent(), neu.einstellungen.stapel().leerSchwelleProzent());
        feld(aenderungen, "einstellungen.erstklassifizierung.modus",
                einstellungen.erstklassifizierung().modus(), neu.einstellungen.erstklassifizierung().modus());
        feld(aenderungen, "kiTexte.rolle", kiTexte.rolle(), neu.kiTexte.rolle());
        feld(aenderungen, "kiTexte.feldregeln", kiTexte.feldregeln(), neu.kiTexte.feldregeln());
        feld(aenderungen, "kiTexte.kiFreigegeben", kiTexte.kiFreigegeben(), neu.kiTexte.kiFreigegeben());
        feld(aenderungen, "dateinamenRegeln", dateinamenRegeln, neu.dateinamenRegeln);
        feld(aenderungen, "steuer.mandantenart", steuer.mandantenart(), neu.steuer.mandantenart());
        feld(aenderungen, "steuer.funktionAktiv", steuer.funktionAktiv(), neu.steuer.funktionAktiv());
        if (!steuer.kategorien().equals(neu.steuer.kategorien())) {
            aenderungen.add(new Aenderung("steuer.kategorien", null, null));
        }

        Map<String, Art> vorher = nachCode(arten);
        Map<String, Art> nachher = nachCode(neu.arten);
        Set<String> codes = new java.util.TreeSet<>(vorher.keySet());
        codes.addAll(nachher.keySet());
        for (String code : codes) {
            Art alt = vorher.get(code);
            Art aktuell = nachher.get(code);
            if (alt == null || aktuell == null) {
                feld(aenderungen, "arten." + code, alt, aktuell);
                continue;
            }
            String pfad = "arten." + code + ".";
            feld(aenderungen, pfad + "name", alt.name(), aktuell.name());
            feld(aenderungen, pfad + "beschreibung", alt.beschreibung(), aktuell.beschreibung());
            feld(aenderungen, pfad + "gruppen", alt.gruppen(), aktuell.gruppen());
            feld(aenderungen, pfad + "pflichtfelder", alt.pflichtfelder(), aktuell.pflichtfelder());
            feld(aenderungen, pfad + "zusatzSchema", alt.zusatzSchema(), aktuell.zusatzSchema());
            feld(aenderungen, pfad + "vertraulichkeit", alt.vertraulichkeit(), aktuell.vertraulichkeit());
            feld(aenderungen, pfad + "aufbewahrung.jahre", alt.aufbewahrung().jahre(),
                    aktuell.aufbewahrung().jahre());
            feld(aenderungen, pfad + "aufbewahrung.ab", alt.aufbewahrung().ab(), aktuell.aufbewahrung().ab());
            feld(aenderungen, pfad + "aufbewahrung.feld", alt.aufbewahrung().feld(), aktuell.aufbewahrung().feld());
            feld(aenderungen, pfad + "gesetzlichePflicht", alt.gesetzlichePflicht(), aktuell.gesetzlichePflicht());
            feld(aenderungen, pfad + "aktiv", alt.aktiv(), aktuell.aktiv());
            feld(aenderungen, pfad + "selbstAusgestellt", alt.selbstAusgestellt(), aktuell.selbstAusgestellt());
            feld(aenderungen, pfad + "belegnummerMuster", alt.belegnummerMuster(), aktuell.belegnummerMuster());
            feld(aenderungen, pfad + "qrReferenzMuster", alt.qrReferenzMuster(), aktuell.qrReferenzMuster());
            feld(aenderungen, pfad + "fremdbelegArt", alt.fremdbelegArt(), aktuell.fremdbelegArt());
            feld(aenderungen, pfad + "ohneZahlungsdatenArt", alt.ohneZahlungsdatenArt(),
                    aktuell.ohneZahlungsdatenArt());
            feld(aenderungen, pfad + "kiVorschlag", alt.kiVorschlag(), aktuell.kiVorschlag());
            feld(aenderungen, pfad + "kiFelder", alt.kiFelder(), aktuell.kiFelder());
            feld(aenderungen, pfad + "kiHinweise", alt.kiHinweise(), aktuell.kiHinweise());
            feld(aenderungen, pfad + "reihenfolge", alt.reihenfolge(), aktuell.reihenfolge());
            Map<String, ArtKlassifikation> alteZuordnungen = artZuordnungen(alt.klassifikationen());
            Map<String, ArtKlassifikation> neueZuordnungen = artZuordnungen(aktuell.klassifikationen());
            Set<String> klassen = new java.util.TreeSet<>(alteZuordnungen.keySet());
            klassen.addAll(neueZuordnungen.keySet());
            for (String klassifikation : klassen) {
                ArtKlassifikation vorherige = alteZuordnungen.get(klassifikation);
                ArtKlassifikation neue = neueZuordnungen.get(klassifikation);
                String zuordnungspfad = pfad + "klassifikationen." + klassifikation;
                feld(aenderungen, zuordnungspfad, vorhanden(vorherige), vorhanden(neue));
                if (vorherige != null && neue != null) {
                    feld(aenderungen, zuordnungspfad + ".pflicht", vorherige.pflicht(), neue.pflicht());
                    feld(aenderungen, zuordnungspfad + ".standardWert", vorherige.standardWert(),
                            neue.standardWert());
                }
            }
        }
        klassifikationAenderungen(aenderungen, klassifikationen, neu.klassifikationen);
        regelAenderungen(aenderungen, regeln, neu.regeln);
        return List.copyOf(aenderungen);
    }

    private static void regelAenderungen(List<Aenderung> aenderungen, List<Regel> alt, List<Regel> neu) {
        Map<String, Regel> vorher = new TreeMap<>();
        alt.forEach(regel -> vorher.put(regel.code(), regel));
        Map<String, Regel> nachher = new TreeMap<>();
        neu.forEach(regel -> nachher.put(regel.code(), regel));
        Set<String> codes = new java.util.TreeSet<>(vorher.keySet());
        codes.addAll(nachher.keySet());
        for (String code : codes) {
            Regel a = vorher.get(code);
            Regel n = nachher.get(code);
            String pfad = "regeln." + code;
            feld(aenderungen, pfad, vorhanden(a), vorhanden(n));
            if (a == null || n == null) {
                continue;
            }
            feld(aenderungen, pfad + ".art", a.art(), n.art());
            feld(aenderungen, pfad + ".typ", a.typ(), n.typ());
            feld(aenderungen, pfad + ".parameter", a.parameter(), n.parameter());
            feld(aenderungen, pfad + ".schwere", a.schwere(), n.schwere());
            feld(aenderungen, pfad + ".meldung", a.meldung(), n.meldung());
            feld(aenderungen, pfad + ".aktiv", a.aktiv(), n.aktiv());
        }
    }

    private static Map<String, ArtKlassifikation> artZuordnungen(List<ArtKlassifikation> zuordnungen) {
        Map<String, ArtKlassifikation> ergebnis = new TreeMap<>();
        zuordnungen.forEach(zuordnung -> ergebnis.put(zuordnung.klassifikation(), zuordnung));
        return ergebnis;
    }

    private static void klassifikationAenderungen(List<Aenderung> aenderungen, List<Klassifikation> alt,
                                                  List<Klassifikation> neu) {
        Map<String, Klassifikation> vorher = new TreeMap<>();
        alt.forEach(k -> vorher.put(k.code(), k));
        Map<String, Klassifikation> nachher = new TreeMap<>();
        neu.forEach(k -> nachher.put(k.code(), k));
        Set<String> codes = new java.util.TreeSet<>(vorher.keySet());
        codes.addAll(nachher.keySet());
        for (String code : codes) {
            Klassifikation a = vorher.get(code);
            Klassifikation n = nachher.get(code);
            String pfad = "klassifikationen." + code;
            feld(aenderungen, pfad, vorhanden(a), vorhanden(n));
            if (a == null || n == null) {
                continue;
            }
            feld(aenderungen, pfad + ".name", a.name(), n.name());
            feld(aenderungen, pfad + ".beschreibung", a.beschreibung(), n.beschreibung());
            feld(aenderungen, pfad + ".mehrfach", a.mehrfach(), n.mehrfach());
            feld(aenderungen, pfad + ".kiVorschlag", a.kiVorschlag(), n.kiVorschlag());
            feld(aenderungen, pfad + ".suchfilter", a.suchfilter(), n.suchfilter());
            feld(aenderungen, pfad + ".oeffentlichFilter", a.oeffentlichFilter(), n.oeffentlichFilter());
            feld(aenderungen, pfad + ".aktiv", a.aktiv(), n.aktiv());
            Map<String, KlassifikationWert> alteWerte = werteNachCode(a.werte());
            Map<String, KlassifikationWert> neueWerte = werteNachCode(n.werte());
            Set<String> wertCodes = new java.util.TreeSet<>(alteWerte.keySet());
            wertCodes.addAll(neueWerte.keySet());
            for (String wertCode : wertCodes) {
                KlassifikationWert alterWert = alteWerte.get(wertCode);
                KlassifikationWert neuerWert = neueWerte.get(wertCode);
                String wertpfad = pfad + ".werte." + wertCode;
                feld(aenderungen, wertpfad, vorhanden(alterWert), vorhanden(neuerWert));
                if (alterWert != null && neuerWert != null) {
                    feld(aenderungen, wertpfad + ".name", alterWert.name(), neuerWert.name());
                    feld(aenderungen, wertpfad + ".beschreibung", alterWert.beschreibung(),
                            neuerWert.beschreibung());
                    feld(aenderungen, wertpfad + ".reihenfolge", alterWert.reihenfolge(), neuerWert.reihenfolge());
                    feld(aenderungen, wertpfad + ".aktiv", alterWert.aktiv(), neuerWert.aktiv());
                }
            }
        }
    }

    private static Map<String, KlassifikationWert> werteNachCode(List<KlassifikationWert> werte) {
        Map<String, KlassifikationWert> ergebnis = new TreeMap<>();
        werte.forEach(wert -> ergebnis.put(wert.code(), wert));
        return ergebnis;
    }

    private static String vorhanden(Object wert) {
        return wert == null ? null : "<vorhanden>";
    }

    private static Map<String, Art> nachCode(List<Art> arten) {
        Map<String, Art> ergebnis = new TreeMap<>();
        arten.forEach(art -> ergebnis.put(art.code(), art));
        return ergebnis;
    }

    private static void feld(List<Aenderung> aenderungen, String pfad, Object alt, Object neu) {
        if (!Objects.equals(alt, neu)) {
            aenderungen.add(new Aenderung(pfad, Objects.toString(alt, null), Objects.toString(neu, null)));
        }
    }

    private static String pfadVorlage(String pfad) {
        if (pfad == null) {
            return null;
        }
        String[] teile = pfad.split("\\.", -1);
        boolean art = teile.length > 2 && "arten".equals(teile[0]) && ARTCODE.matcher(teile[1]).matches();
        boolean klassifikation = teile.length > 2 && "klassifikationen".equals(teile[0])
                && KLASSIFIKATIONSCODE.matcher(teile[1]).matches();
        if (art || klassifikation) {
            teile[1] = "*";
        }
        return String.join(".", teile);
    }

    /** {@code MM-dd} mit einem Tag, den der Monat hat (29.02. zählt, wie in der Datenbankprüfung). */
    private static boolean geschaeftsjahrEndeGueltig(String wert) {
        if (wert == null || !GESCHAEFTSJAHR_ENDE.matcher(wert).matches()) {
            return false;
        }
        try {
            java.time.MonthDay.of(Integer.parseInt(wert.substring(0, 2)), Integer.parseInt(wert.substring(3)));
            return true;
        } catch (java.time.DateTimeException e) {
            return false;
        }
    }

    private static int codepunkte(String wert) {
        return wert.codePointCount(0, wert.length());
    }

    /**
     * Alle Texte, die in den KI-Prompt gelangen (design.md, «Grenzen gegen zu lange Prompts»): KI-Texte sowie Namen,
     * Beschreibungen und Hinweise der Arten und Klassifikationen (mit Werten), die die KI vorschlagen darf.
     */
    private long promptZeichen() {
        long summe = (long) codepunkte(kiTexte.rolle()) + codepunkte(kiTexte.feldregeln());
        for (Art art : arten) {
            if (art.kiVorschlag()) {
                summe += codepunkteOderNull(art.name()) + codepunkteOderNull(art.beschreibung())
                        + codepunkteOderNull(art.kiHinweise());
            }
        }
        for (Klassifikation klasse : klassifikationen) {
            if (klasse.kiVorschlag()) {
                summe += codepunkteOderNull(klasse.name()) + codepunkteOderNull(klasse.beschreibung());
                for (KlassifikationWert wert : klasse.werte()) {
                    summe += codepunkteOderNull(wert.name()) + codepunkteOderNull(wert.beschreibung());
                }
            }
        }
        return summe;
    }

    private static int codepunkteOderNull(String wert) {
        return wert == null ? 0 : codepunkte(wert);
    }

    private static void zahlPruefen(List<Befund> befunde, Einstellungskatalog.Zahl einstellung, Integer wert) {
        if (!einstellung.gueltig(wert)) {
            befunde.add(new Befund("einstellungen." + einstellung.schluessel(), "WERT_UNGUELTIG",
                    "Der Wert muss zwischen " + einstellung.minimum() + " und " + einstellung.maximum() + " liegen."));
        }
    }

    public record Einstellungen(String geschaeftsjahrEnde, Kennungen kennungen, EinstellungenBranding branding,
                                ChatEinstellungen chat, WebseitenChatEinstellungen webseitenChat,
                                WissenEinstellungen wissen, StapelEinstellungen stapel,
                                ErstklassifizierungEinstellungen erstklassifizierung) {
        public Einstellungen(String geschaeftsjahrEnde, Kennungen kennungen) {
            this(geschaeftsjahrEnde, kennungen, null, null, null, null, null, null);
        }

        public Einstellungen(String geschaeftsjahrEnde, Kennungen kennungen, EinstellungenBranding branding,
                             ChatEinstellungen chat, WebseitenChatEinstellungen webseitenChat,
                             WissenEinstellungen wissen) {
            this(geschaeftsjahrEnde, kennungen, branding, chat, webseitenChat, wissen, null, null);
        }

        public Einstellungen(String geschaeftsjahrEnde, Kennungen kennungen, EinstellungenBranding branding,
                             ChatEinstellungen chat, WebseitenChatEinstellungen webseitenChat,
                             WissenEinstellungen wissen, StapelEinstellungen stapel) {
            this(geschaeftsjahrEnde, kennungen, branding, chat, webseitenChat, wissen, stapel, null);
        }

        public Einstellungen {
            kennungen = kennungen == null ? new Kennungen(null, List.of()) : kennungen;
            branding = branding == null ? new EinstellungenBranding(null, null) : branding;
            chat = chat == null ? new ChatEinstellungen(null) : chat;
            webseitenChat = webseitenChat == null ? new WebseitenChatEinstellungen(null) : webseitenChat;
            wissen = wissen == null ? new WissenEinstellungen(null, null, null, null) : wissen;
            stapel = stapel == null ? new StapelEinstellungen(null) : stapel;
            erstklassifizierung = erstklassifizierung == null
                    ? new ErstklassifizierungEinstellungen(null) : erstklassifizierung;
        }

        /** Dieselben Einstellungen mit anderen Einstellungen der Wissensbasis. */
        public Einstellungen mitWissen(WissenEinstellungen andere) {
            return new Einstellungen(geschaeftsjahrEnde, kennungen, branding, chat, webseitenChat, andere, stapel,
                    erstklassifizierung);
        }

        /** Dieselben Einstellungen mit einem anderen Geschäftsjahresende. */
        public Einstellungen mitGeschaeftsjahrEnde(String anderes) {
            return new Einstellungen(anderes, kennungen, branding, chat, webseitenChat, wissen, stapel,
                    erstklassifizierung);
        }
    }

    public record ErstklassifizierungEinstellungen(String modus) {
        public String wirksamerModus() {
            return modus == null ? "online" : modus;
        }
    }

    public record EinstellungenBranding(String name, String primaerfarbe) {
    }

    public record ChatEinstellungen(Integer aufbewahrungMonate) {
    }

    public record WebseitenChatEinstellungen(Integer aufbewahrungTage) {
    }

    public record StapelEinstellungen(BigDecimal leerSchwelleProzent) {
        public BigDecimal leerSchwelle() {
            return (leerSchwelleProzent == null ? Einstellungskatalog.STAPEL_LEER_STANDARD : leerSchwelleProzent)
                    .movePointLeft(2);
        }
    }

    public record WissenEinstellungen(Integer budgetTokens, Integer lintBudgetTokens, Integer monatsbudgetTokens,
                                     LintZeitplan lintZeitplan) {
        public WissenEinstellungen {
            lintZeitplan = lintZeitplan == null ? new LintZeitplan(null, null) : lintZeitplan;
        }
    }

    public record LintZeitplan(DayOfWeek wochentag, Integer stunde) {
    }

    public record KiTexte(String rolle, String feldregeln, boolean kiFreigegeben) {
        public static final KiTexte LEER = new KiTexte("", "", false);

        public KiTexte {
            rolle = rolle == null ? "" : rolle;
            feldregeln = feldregeln == null ? "" : feldregeln;
        }

    }

    public record DateinamenRegel(int nr, String muster, String art, Map<String, String> felder) {
        public DateinamenRegel {
            felder = felder == null ? Map.of() : Map.copyOf(felder);
        }
    }

    public record Art(String code, String name, String beschreibung, List<String> gruppen,
                      List<String> pflichtfelder, String zusatzSchema, String vertraulichkeit,
                      Aufbewahrung aufbewahrung, boolean gesetzlichePflicht, boolean aktiv,
                      boolean selbstAusgestellt, List<String> belegnummerMuster, String fremdbelegArt,
                      String ohneZahlungsdatenArt, boolean kiVorschlag, List<String> kiFelder,
                      String kiHinweise, int reihenfolge, List<ArtKlassifikation> klassifikationen,
                      Map<String, String> zusatzFeldTypen, String qrReferenzMuster) {
        public Art(String code, String name, String beschreibung, List<String> gruppen,
                   List<String> pflichtfelder, String zusatzSchema, String vertraulichkeit,
                   Aufbewahrung aufbewahrung, boolean gesetzlichePflicht, boolean aktiv,
                   boolean selbstAusgestellt, List<String> belegnummerMuster, String fremdbelegArt,
                   String ohneZahlungsdatenArt, boolean kiVorschlag, List<String> kiFelder,
                   String kiHinweise, int reihenfolge, List<ArtKlassifikation> klassifikationen,
                   Map<String, String> zusatzFeldTypen) {
            this(code, name, beschreibung, gruppen, pflichtfelder, zusatzSchema, vertraulichkeit, aufbewahrung,
                    gesetzlichePflicht, aktiv, selbstAusgestellt, belegnummerMuster, fremdbelegArt,
                    ohneZahlungsdatenArt, kiVorschlag, kiFelder, kiHinweise, reihenfolge, klassifikationen,
                    zusatzFeldTypen, null);
        }

        public Art(String code, String name, String beschreibung, List<String> gruppen,
                   List<String> pflichtfelder, String zusatzSchema, String vertraulichkeit,
                   Aufbewahrung aufbewahrung, boolean gesetzlichePflicht, boolean aktiv,
                   boolean selbstAusgestellt, List<String> belegnummerMuster, String fremdbelegArt,
                   String ohneZahlungsdatenArt, boolean kiVorschlag, List<String> kiFelder,
                   String kiHinweise, int reihenfolge, List<ArtKlassifikation> klassifikationen) {
            this(code, name, beschreibung, gruppen, pflichtfelder, zusatzSchema, vertraulichkeit, aufbewahrung,
                    gesetzlichePflicht, aktiv, selbstAusgestellt, belegnummerMuster, fremdbelegArt,
                    ohneZahlungsdatenArt, kiVorschlag, kiFelder, kiHinweise, reihenfolge, klassifikationen, Map.of());
        }

        public Art(String code, String name, String beschreibung, List<String> gruppen,
                   List<String> pflichtfelder, String zusatzSchema, String vertraulichkeit,
                   Aufbewahrung aufbewahrung, boolean gesetzlichePflicht, boolean aktiv) {
            this(code, name, beschreibung, gruppen, pflichtfelder, zusatzSchema, vertraulichkeit, aufbewahrung,
                    gesetzlichePflicht, aktiv, false, List.of(), null, null, true, List.of(), null, 0, List.of(),
                    Map.of());
        }

        public Art(String code, String name, String beschreibung, List<String> gruppen,
                   List<String> pflichtfelder, String zusatzSchema, String vertraulichkeit,
                   Aufbewahrung aufbewahrung, boolean gesetzlichePflicht, boolean aktiv,
                   boolean selbstAusgestellt, List<String> belegnummerMuster, String fremdbelegArt,
                   String ohneZahlungsdatenArt, boolean kiVorschlag, List<String> kiFelder,
                   String kiHinweise, int reihenfolge) {
            this(code, name, beschreibung, gruppen, pflichtfelder, zusatzSchema, vertraulichkeit, aufbewahrung,
                    gesetzlichePflicht, aktiv, selbstAusgestellt, belegnummerMuster, fremdbelegArt,
                    ohneZahlungsdatenArt, kiVorschlag, kiFelder, kiHinweise, reihenfolge, List.of(), Map.of());
        }

        public Art {
            gruppen = gruppen == null ? List.of() : List.copyOf(gruppen);
            pflichtfelder = pflichtfelder == null ? List.of() : List.copyOf(pflichtfelder);
            zusatzSchema = zusatzSchema == null || zusatzSchema.isBlank() ? OHNE_ZUSATZ : zusatzSchema;
            belegnummerMuster = belegnummerMuster == null ? List.of() : List.copyOf(belegnummerMuster);
            kiFelder = kiFelder == null ? List.of() : List.copyOf(kiFelder);
            klassifikationen = klassifikationen == null ? List.of() : List.copyOf(klassifikationen);
            zusatzFeldTypen = zusatzFeldTypen == null ? Map.of() : Map.copyOf(zusatzFeldTypen);
        }

        /** Typen der Zusatzfelder aus dem Schema; abgeleitet, nicht Teil des gespeicherten Abbilds. */
        public Art mitZusatzFeldTypen(Map<String, String> typen) {
            return new Art(code, name, beschreibung, gruppen, pflichtfelder, zusatzSchema, vertraulichkeit,
                    aufbewahrung, gesetzlichePflicht, aktiv, selbstAusgestellt, belegnummerMuster, fremdbelegArt,
                    ohneZahlungsdatenArt, kiVorschlag, kiFelder, kiHinweise, reihenfolge, klassifikationen, typen,
                    qrReferenzMuster);
        }
    }

    public record Aufbewahrung(Integer jahre, String ab, String feld) {
        public Aufbewahrung(Integer jahre, String ab) {
            this(jahre, ab, null);
        }
    }

    public record Kennungen(String uid, List<String> ibans) {
        public Kennungen {
            ibans = ibans == null ? List.of() : List.copyOf(ibans);
        }

        /** UID und IBANs nie im Klartext ausgeben (Datensparsamkeit, Spec 05, Req 1.3). */
        @Override
        public String toString() {
            return "Kennungen[uid=" + (uid == null ? "keine" : "verdeckt") + ", ibans=" + ibans.size() + "]";
        }
    }

    /** Ein geändertes Element: Pfad, alter und neuer Wert als Text ({@code null} = nicht vorhanden). */
    public record Aenderung(String pfad, String alt, String neu) {
        public boolean ohneWerte() {
            return pfad == null || !AENDERUNGEN_MIT_WERTEN.contains(pfadVorlage(pfad));
        }

        @Override
        public String toString() {
            return ohneWerte() ? "Aenderung[pfad=" + pfad + ", geändert]"
                    : "Aenderung[pfad=" + pfad + ", alt=" + alt + ", neu=" + neu + "]";
        }
    }

    public record Befund(String pfad, String code, String meldung) {
    }
}
