package ch.urinet.archiv.konfiguration.domain;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class KonfigurationTest {

    @Test
    void leerseitenSchwelleVerwendetStandardUndPrueftBeideGrenzen() {
        assertThat(new Konfiguration.StapelEinstellungen(null).leerSchwelle())
                .isEqualByComparingTo("0.005");
        for (String wert : List.of("0.1", "0.5", "3")) {
            var einstellungen = new Konfiguration.Einstellungen("12-31", null, null, null, null, null,
                    new Konfiguration.StapelEinstellungen(new BigDecimal(wert)));
            assertThat(new Konfiguration(1, einstellungen, List.of()).pruefen()).as(wert).isEmpty();
            assertThat(einstellungen.stapel().leerSchwelle())
                    .isEqualByComparingTo(new BigDecimal(wert).movePointLeft(2));
        }
        for (String wert : List.of("0.0999", "3.0001")) {
            var einstellungen = new Konfiguration.Einstellungen("12-31", null, null, null, null, null,
                    new Konfiguration.StapelEinstellungen(new BigDecimal(wert)));
            assertThat(new Konfiguration(1, einstellungen, List.of()).pruefen())
                    .as(wert).extracting(Konfiguration.Befund::pfad)
                    .contains("einstellungen.stapel.leerSchwelleProzent");
        }
    }

    @Test
    void pruefenLiefertAlleDerzeitMoeglichenBefunde() {
        var art = new Konfiguration.Art("RECHNUNG", "Rechnung", null, List.of("finanz"), List.of("titel"),
                "{\"type\":\"object\"}", "NORMAL", new Konfiguration.Aufbewahrung(null, null), false, true);

        var konfiguration = new Konfiguration(0,
                new Konfiguration.Einstellungen("12-31", new Konfiguration.Kennungen(null, List.of())),
                List.of(art, art));

        assertThat(konfiguration.pruefen()).containsExactly(
                new Konfiguration.Befund("version", "VERSION_UNGUELTIG",
                        "Die Konfigurationsversion muss positiv sein."),
                new Konfiguration.Befund("arten.RECHNUNG", "DOKUMENTART_DOPPELT",
                        "Der Dokumentart-Code kommt mehrfach vor."));
    }

    @Test
    void qrReferenzMusterBrauchtDieBeidenBenanntenGruppenUndGueltigeJdkSyntax() {
        for (String muster : List.of("^\\d+$", "(?<jahr>20\\d{2})(?<nr>\\d{3}", "x".repeat(1001))) {
            var art = artMitQrMuster(muster);
            assertThat(new Konfiguration(1, einstellungen(), List.of(art)).pruefen())
                    .extracting(Konfiguration.Befund::pfad)
                    .containsExactly("arten.RECHNUNG.qrReferenzMuster");
        }
        assertThat(new Konfiguration(1, einstellungen(), List.of(
                artMitQrMuster("^0{19}(?<jahr>20\\d{2})(?<nr>\\d{3})$"))).pruefen()).isEmpty();
    }

    @Test
    void geschaeftsjahrEndeMussEinTagDesMonatsSein() {
        for (String ungueltig : List.of("02-30", "04-31", "13-01", "00-10", "12-00", "1231", "12-31x")) {
            assertThat(new Konfiguration(1, new Konfiguration.Einstellungen(ungueltig, null), List.of()).pruefen())
                    .as(ungueltig).extracting(Konfiguration.Befund::pfad)
                    .containsExactly("einstellungen.geschaeftsjahrEnde");
        }
        for (String gueltig : List.of("02-29", "06-30", "12-31")) {
            assertThat(new Konfiguration(1, new Konfiguration.Einstellungen(gueltig, null), List.of()).pruefen())
                    .as(gueltig).isEmpty();
        }
    }

    @Test
    void nurAusdruecklichZugelasseneEinstellungenWerdenMitWertenProtokolliert() {
        Set<String> pfade = Einstellungskatalog.alle().stream()
                .map(einstellung -> "einstellungen." + einstellung.schluessel())
                .collect(java.util.stream.Collectors.toSet());
        assertThat(pfade).containsExactlyInAnyOrder(
                "einstellungen.geschaeftsjahrEnde", "einstellungen.kennungen.uid", "einstellungen.kennungen.ibans",
                "einstellungen.branding.name", "einstellungen.branding.primaerfarbe",
                "einstellungen.chat.aufbewahrungMonate", "einstellungen.webseitenChat.aufbewahrungTage",
                "einstellungen.wissen.budgetTokens", "einstellungen.wissen.lintBudgetTokens",
                "einstellungen.wissen.monatsbudgetTokens", "einstellungen.wissen.lintZeitplan.wochentag",
                "einstellungen.wissen.lintZeitplan.stunde", "einstellungen.stapel.leerSchwelleProzent",
                "einstellungen.erstklassifizierung.modus");

        assertThat(pfade.stream().filter(pfad -> !new Konfiguration.Aenderung(pfad, "alt", "neu").ohneWerte())
                .toList()).containsExactlyInAnyOrder(
                "einstellungen.geschaeftsjahrEnde", "einstellungen.branding.primaerfarbe",
                "einstellungen.chat.aufbewahrungMonate", "einstellungen.webseitenChat.aufbewahrungTage",
                "einstellungen.wissen.budgetTokens", "einstellungen.wissen.lintBudgetTokens",
                "einstellungen.wissen.monatsbudgetTokens", "einstellungen.wissen.lintZeitplan.wochentag",
                "einstellungen.wissen.lintZeitplan.stunde", "einstellungen.stapel.leerSchwelleProzent",
                "einstellungen.erstklassifizierung.modus");
        assertThat(pfade.stream().filter(pfad -> new Konfiguration.Aenderung(pfad, "alt", "neu").ohneWerte())
                .toList()).containsExactlyInAnyOrder(
                "einstellungen.kennungen.uid", "einstellungen.kennungen.ibans", "einstellungen.branding.name");
        assertThat(new Konfiguration.Aenderung("kiTexte.rolle", "alt", "neu").ohneWerte()).isTrue();
        assertThat(new Konfiguration.Aenderung("neuer.unbekannter.pfad", "alt", "neu").ohneWerte()).isTrue();
        assertThat(new Konfiguration.Aenderung(null, "alt", "neu").ohneWerte()).isTrue();
    }

    @Test
    void alleAenderungspfadeDerKonfigurationSindKlassifiziert() {
        Set<String> erwartetePfade = Set.of(
                "einstellungen.geschaeftsjahrEnde", "einstellungen.kennungen.uid", "einstellungen.kennungen.ibans",
                "einstellungen.branding.name", "einstellungen.branding.primaerfarbe",
                "einstellungen.chat.aufbewahrungMonate", "einstellungen.webseitenChat.aufbewahrungTage",
                "einstellungen.wissen.budgetTokens", "einstellungen.wissen.lintBudgetTokens",
                "einstellungen.wissen.monatsbudgetTokens", "einstellungen.wissen.lintZeitplan.wochentag",
                "einstellungen.wissen.lintZeitplan.stunde", "einstellungen.stapel.leerSchwelleProzent",
                "einstellungen.erstklassifizierung.modus",
                "kiTexte.rolle", "kiTexte.feldregeln", "kiTexte.kiFreigegeben", "dateinamenRegeln",
                "steuer.mandantenart", "steuer.funktionAktiv", "steuer.kategorien",
                "arten.*", "arten.*.name", "arten.*.beschreibung", "arten.*.gruppen", "arten.*.pflichtfelder",
                "arten.*.zusatzSchema", "arten.*.vertraulichkeit", "arten.*.aufbewahrung.jahre",
                "arten.*.aufbewahrung.ab", "arten.*.aufbewahrung.feld", "arten.*.gesetzlichePflicht",
                "arten.*.aktiv", "arten.*.selbstAusgestellt", "arten.*.belegnummerMuster",
                "arten.*.qrReferenzMuster", "arten.*.fremdbelegArt", "arten.*.ohneZahlungsdatenArt",
                "arten.*.kiVorschlag", "arten.*.kiFelder", "arten.*.kiHinweise", "arten.*.reihenfolge",
                "arten.*.klassifikationen.*", "arten.*.klassifikationen.*.pflicht",
                "arten.*.klassifikationen.*.standardWert", "klassifikationen.*", "klassifikationen.*.name",
                "klassifikationen.*.beschreibung", "klassifikationen.*.mehrfach",
                "klassifikationen.*.kiVorschlag", "klassifikationen.*.suchfilter",
                "klassifikationen.*.oeffentlichFilter", "klassifikationen.*.aktiv",
                "klassifikationen.*.werte.*", "klassifikationen.*.werte.*.name",
                "klassifikationen.*.werte.*.beschreibung", "klassifikationen.*.werte.*.reihenfolge",
                "klassifikationen.*.werte.*.aktiv", "regeln.*", "regeln.*.art", "regeln.*.typ",
                "regeln.*.parameter", "regeln.*.schwere", "regeln.*.meldung", "regeln.*.aktiv");
        Set<String> freigegebeneWerte = Set.of(
                "einstellungen.geschaeftsjahrEnde", "einstellungen.branding.primaerfarbe",
                "einstellungen.chat.aufbewahrungMonate", "einstellungen.webseitenChat.aufbewahrungTage",
                "einstellungen.wissen.budgetTokens", "einstellungen.wissen.lintBudgetTokens",
                "einstellungen.wissen.monatsbudgetTokens", "einstellungen.wissen.lintZeitplan.wochentag",
                "einstellungen.wissen.lintZeitplan.stunde", "einstellungen.stapel.leerSchwelleProzent",
                "einstellungen.erstklassifizierung.modus",
                "arten.*.name", "arten.*.beschreibung", "arten.*.aufbewahrung.jahre",
                "arten.*.gesetzlichePflicht", "klassifikationen.*.name", "klassifikationen.*.beschreibung");

        Set<String> gefundenePfade = vollstaendigeAenderung(false).aenderungen(vollstaendigeAenderung(true)).stream()
                .map(Konfiguration.Aenderung::pfad)
                .map(KonfigurationTest::normalisierterPfad)
                .collect(java.util.stream.Collectors.toSet());

        assertThat(gefundenePfade).containsExactlyInAnyOrderElementsOf(erwartetePfade);
        assertThat(freigegebeneWerte).isSubsetOf(erwartetePfade);
        assertThat(gefundenePfade.stream().filter(pfad -> !new Konfiguration.Aenderung(pfad, null, null).ohneWerte())
                .collect(java.util.stream.Collectors.toSet())).containsExactlyInAnyOrderElementsOf(freigegebeneWerte);
    }

    @Test
    void aenderungToStringGibtKennungenNichtAus() {
        var kennung = new Konfiguration.Aenderung("einstellungen.kennungen.uid", "PROBE-ALT", "PROBE-NEU");
        var vertraulicherText = new Konfiguration.Aenderung("einstellungen.branding.name", "PROBE-ALT", "PROBE-NEU");
        var andere = new Konfiguration.Aenderung("einstellungen.geschaeftsjahrEnde", "06-30", "12-31");
        var klassifikationswert = new Konfiguration.Aenderung(
                "klassifikationen.fachgebiet.werte.bau.name", "PROBE-ALT", "PROBE-NEU");
        var nichtFreigegeben = new Konfiguration.Aenderung("arten.PROBE_DA.kiHinweise", "PROBE-ALT", "PROBE-NEU");
        var ungueltigerCode = new Konfiguration.Aenderung("arten..name", "PROBE-ALT", "PROBE-NEU");

        assertThat(kennung.toString()).doesNotContain("PROBE-ALT").doesNotContain("PROBE-NEU");
        assertThat(vertraulicherText.toString()).doesNotContain("PROBE-ALT").doesNotContain("PROBE-NEU");
        assertThat(klassifikationswert.toString()).doesNotContain("PROBE-ALT").doesNotContain("PROBE-NEU");
        assertThat(nichtFreigegeben.toString()).doesNotContain("PROBE-ALT").doesNotContain("PROBE-NEU");
        assertThat(ungueltigerCode.toString()).doesNotContain("PROBE-ALT").doesNotContain("PROBE-NEU");
        assertThat(andere.toString()).contains("06-30").contains("12-31");
    }

    /** Kennungen und Anzeigenamen bleiben auch in Änderungen ohne Werte (Req 1.3). */
    @Test
    void geaenderteKennungenSindGenauDieAenderungenOhneWerte() {
        var vorher = new Konfiguration(1, new Konfiguration.Einstellungen("12-31",
                new Konfiguration.Kennungen("PROBE-UID-ALT", List.of("PROBE-IBAN-ALT"))), List.of());
        var nachher = new Konfiguration(2, new Konfiguration.Einstellungen("06-30",
                new Konfiguration.Kennungen("PROBE-UID-NEU", List.of("PROBE-IBAN-NEU"))), List.of());

        var aenderungen = vorher.aenderungen(nachher);

        assertThat(aenderungen).extracting(Konfiguration.Aenderung::pfad).containsExactly(
                "einstellungen.geschaeftsjahrEnde", "einstellungen.kennungen.uid", "einstellungen.kennungen.ibans");
        assertThat(aenderungen).extracting(Konfiguration.Aenderung::ohneWerte).containsExactly(false, true, true);
        assertThat(aenderungen.toString() + nachher).doesNotContain("PROBE-UID", "PROBE-IBAN");
    }

    @Test
    void kopiertListenUnveraenderlich() {
        var ibans = new java.util.ArrayList<>(List.of("TEST-IBAN-1"));
        var kennungen = new Konfiguration.Kennungen(null, ibans);
        ibans.add("TEST-IBAN-2");

        assertThat(kennungen.ibans()).containsExactly("TEST-IBAN-1");
        assertThatThrownBy(() -> kennungen.ibans().add("TEST-IBAN-2"))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void prueftArtReferenzenAufAktivitaetUndVertraulichkeit() {
        var ziel = art("ZIEL", "NORMAL", true, false);
        var quelle = new Konfiguration.Art("QUELLE", "Quelle", null, List.of("frei"), List.of("titel"),
                "{\"type\":\"object\"}", "INTERN", new Konfiguration.Aufbewahrung(null, null), false, true,
                false, List.of(), "ZIEL", null, true, List.of(), null, 0);

        assertThat(new Konfiguration(1, einstellungen(), List.of(quelle, ziel)).pruefen())
                .extracting(Konfiguration.Befund::code).containsExactly("ART_REFERENZ_UNGUELTIG");
    }

    @Test
    void lehntDieEntfalleneDokumentartWissensquelleAb() {
        var art = new Konfiguration.Art("WISSENSQUELLE", "Wissensquelle", null, List.of("frei"),
                List.of("titel", "datum"), "{\"type\":\"object\"}", "NORMAL",
                new Konfiguration.Aufbewahrung(null, null), false, true, false, List.of(), null, null, false,
                List.of(), null, 0);
        assertThat(new Konfiguration(1, einstellungen(), List.of(art)).pruefen())
                .extracting(Konfiguration.Befund::code).containsExactly("DOKUMENTART_ENTFALLEN");

        var ungueltig = new Konfiguration.Art("WISSENSQUELLE", "Wissensquelle", null, List.of("frei"),
                List.of("titel", "datum"), "{\"type\":\"object\"}", "NORMAL",
                new Konfiguration.Aufbewahrung(null, null), false, true, false, List.of(), null, null, true,
                List.of(), null, 0);
        assertThat(new Konfiguration(1, einstellungen(), List.of(ungueltig)).pruefen())
                .extracting(Konfiguration.Befund::code).containsExactly("DOKUMENTART_ENTFALLEN");
    }

    @Test
    void prueftKlassifikationsCodesReservierteParameterUndArtzuordnungen() {
        var klassifikation = new Klassifikation("seit", "Fachgebiet", null, List.of(
                new KlassifikationWert("bad", "Bau", null, 0, true)), true, true, true, true, true);
        var art = new Konfiguration.Art("MERKBLATT", "Merkblatt", null, List.of("frei"), List.of("titel"),
                "{\"type\":\"object\"}", "NORMAL", new Konfiguration.Aufbewahrung(null, null), false, true,
                false, List.of(), null, null, false, List.of(), null, 0,
                List.of(new ArtKlassifikation("unbekannt", true, null)));

        assertThat(new Konfiguration(1, einstellungen(), List.of(art), List.of(klassifikation)).pruefen())
                .extracting(Konfiguration.Befund::code)
                .containsExactly("PARAMETER_RESERVIERT", "KLASSIFIKATION_UNGUELTIG");
    }

    @Test
    void prueftAlleZusaetzlichenReserviertenPublicParameter() {
        for (String code : List.of("seit", "max", "referenz", "groesse", "status", "url", "dateiname")) {
            var klassifikation = new Klassifikation(code, "Fachgebiet", null, List.of(),
                    false, false, true, true, true);
            assertThat(new Konfiguration(1, einstellungen(), List.of(), List.of(klassifikation)).pruefen())
                    .as("Klassifikations-Code %s", code)
                    .extracting(Konfiguration.Befund::code).contains("PARAMETER_RESERVIERT");
        }
    }

    @Test
    void prueftDokumentKlassifikationenUndMeldetBetroffeneCodes() {
        var klassifikation = new Klassifikation("fachgebiet", "Fachgebiet", null, List.of(
                new KlassifikationWert("alt", "Alt", null, 0, false),
                new KlassifikationWert("neu", "Neu", null, 1, true)), false, false, true, false, true);
        var art = artMitKlassifikationen("MERKBLATT",
                List.of(new ArtKlassifikation("fachgebiet", true, null)));
        var konfiguration = new Konfiguration(1, einstellungen(), List.of(art), List.of(klassifikation));

        assertThat(konfiguration.ungueltigeDokumentKlassifikationen("MERKBLATT",
                Map.of("fachgebiet", List.of("alt", "neu"), "unbekannt", List.of("wert")), Map.of()))
                .containsExactly("fachgebiet", "unbekannt");
        assertThat(konfiguration.ungueltigeDokumentKlassifikationen("MERKBLATT", Map.of(), Map.of()))
                .containsExactly("fachgebiet");
        assertThat(konfiguration.ungueltigeDokumentKlassifikationen("FEHLT", Map.of(), Map.of())).isEmpty();
        assertThat(konfiguration.ungueltigeDokumentKlassifikationen("FEHLT",
                Map.of("fachgebiet", List.of("alt")), Map.of())).containsExactly("fachgebiet");
    }

    @Test
    void erlaubtUnveraenderteInaktiveWerteUndVorbelegungNurBeimArtwechsel() {
        var klassifikation = new Klassifikation("fachgebiet", "Fachgebiet", null, List.of(
                new KlassifikationWert("alt", "Alt", null, 0, false),
                new KlassifikationWert("bau", "Bau", null, 1, true)), false, false, true, false, true);
        var art = artMitKlassifikationen("MERKBLATT", List.of(
                new ArtKlassifikation("fachgebiet", false, "bau"),
                new ArtKlassifikation("zielgruppe", false, "alle")));
        var konfiguration = new Konfiguration(1, einstellungen(), List.of(art), List.of(klassifikation));
        Map<String, List<String>> alt = Map.of("fachgebiet", List.of("alt"));

        assertThat(konfiguration.ungueltigeDokumentKlassifikationen("MERKBLATT", alt, alt)).isEmpty();
        assertThat(konfiguration.ungueltigeDokumentKlassifikationen("MERKBLATT", alt, Map.of()))
                .containsExactly("fachgebiet");
        assertThat(konfiguration.beimArtwechselVorbelegen("MERKBLATT", Map.of(
                "fachgebiet", List.of("alt"), "zielgruppe", List.of(), "entfernt", List.of("wert"))))
                .containsExactlyInAnyOrderEntriesOf(Map.of("fachgebiet", List.of("alt"),
                        "zielgruppe", List.of("alle")));
    }

    @Test
    void protokolliertUmbenennungUndStandardwertMitAltemUndNeuemWert() {
        var alt = klassifikation("fachgebiet", "Altname", "Bau");
        var neu = klassifikation("fachgebiet", "Neuname", "Hochbau");
        var artVorher = artMitKlassifikationen("MERKBLATT",
                List.of(new ArtKlassifikation("fachgebiet", false, "bau")));
        var artNachher = artMitKlassifikationen("MERKBLATT",
                List.of(new ArtKlassifikation("fachgebiet", false, "elektro")));
        var vorher = new Konfiguration(1, einstellungen(), List.of(artVorher), List.of(alt));
        var nachher = new Konfiguration(2, einstellungen(), List.of(artNachher), List.of(neu));

        assertThat(vorher.gleicherInhalt(nachher)).isFalse();
        assertThat(vorher.aenderungen(nachher)).containsExactlyInAnyOrder(
                new Konfiguration.Aenderung("arten.MERKBLATT.klassifikationen.fachgebiet.standardWert",
                        "bau", "elektro"),
                new Konfiguration.Aenderung("klassifikationen.fachgebiet.name", "Altname", "Neuname"),
                new Konfiguration.Aenderung("klassifikationen.fachgebiet.werte.wert.name", "Bau", "Hochbau"));
    }

    @Test
    void prueftRegelparameterArtUndFeldbezug() {
        var gueltig = new Regel("pflicht", "MERKBLATT", "PFLICHT_WENN",
                Map.of("wenn", Map.of("feld", "titel", "gleich", "Test"), "dann", List.of("datum")),
                "FEHLER", "Datum ist erforderlich.", true);
        assertThat(new Konfiguration(1, einstellungen(), List.of(art("MERKBLATT", "NORMAL", true, false)),
                List.of(), List.of(gueltig)).pruefen()).isEmpty();

        var ungueltig = new Regel("pflicht", "FEHLT", "PFLICHT_WENN",
                Map.of("wenn", Map.of("feld", "unbekannt", "gleich", "Test"), "dann", List.of("datum")),
                "KRITISCH", "", true);
        assertThat(new Konfiguration(1, einstellungen(), List.of(art("MERKBLATT", "NORMAL", true, false)),
                List.of(), List.of(ungueltig)).pruefen())
                .extracting(Konfiguration.Befund::code)
                .containsExactly("TEXT_UNGUELTIG", "SCHWERE_UNGUELTIG", "REGEL_ART_UNGUELTIG");
    }

    @Test
    void prueftDateinamenMusterDokumentartUndBenannteGruppen() {
        var dokumentart = art("RECHNUNG", "NORMAL", true, false);
        var ungueltigesMuster = new Konfiguration.DateinamenRegel(1, "(", "RECHNUNG",
                Map.of("belegnummer", "nummer"));
        var fehlendeGruppe = new Konfiguration.DateinamenRegel(2, "^(?<nr>\\\\d+)$", "RECHNUNG",
                Map.of("belegnummer", "nummer"));
        var unbekannteArt = new Konfiguration.DateinamenRegel(3, "^(?<nummer>\\\\d+)$", "FEHLT",
                Map.of("belegnummer", "nummer"));
        var konfiguration = new Konfiguration(1, einstellungen(), List.of(dokumentart), List.of(), List.of(),
                Konfiguration.KiTexte.LEER, List.of(ungueltigesMuster, fehlendeGruppe, unbekannteArt));

        assertThat(konfiguration.pruefen()).extracting(Konfiguration.Befund::code)
                .containsExactly("MUSTER_UNGUELTIG", "FELDER_UNGUELTIG", "ART_UNGUELTIG");
    }

    @Test
    void zitiertemGruppenAusdruckFehltDieBenannteGruppe() {
        var regel = new Konfiguration.DateinamenRegel(1, "^\\Q(?<nr>\\E(?<x>.+)$", "RECHNUNG",
                Map.of("belegnummer", "nr"));
        var konfiguration = new Konfiguration(1, einstellungen(),
                List.of(art("RECHNUNG", "NORMAL", true, false)), List.of(), List.of(),
                Konfiguration.KiTexte.LEER, List.of(regel));

        assertThat(konfiguration.pruefen()).extracting(Konfiguration.Befund::code).contains("FELDER_UNGUELTIG");
    }

    @Test
    void nummeriertDateinamenRegelnInFesterReihenfolge() {
        var regelZwei = new Konfiguration.DateinamenRegel(2, "^zwei$", "RECHNUNG", Map.of("belegnummer", "nr"));
        var regelEins = new Konfiguration.DateinamenRegel(1, "^eins$", "RECHNUNG", Map.of("belegnummer", "nr"));

        var konfiguration = new Konfiguration(1, einstellungen(),
                List.of(art("RECHNUNG", "NORMAL", true, false)), List.of(), List.of(), Konfiguration.KiTexte.LEER,
                List.of(regelZwei, regelEins));

        assertThat(konfiguration.dateinamenRegeln()).containsExactly(regelEins, regelZwei);
    }

    @Test
    void validiertRegelfelderGegenZusatzschemaUndMustergruppe() {
        var art = new Konfiguration.Art("RECHNUNG", "Rechnung", null, List.of("finanz", "frei"),
                List.of("titel"), "{\"type\":\"object\"}", "NORMAL",
                new Konfiguration.Aufbewahrung(null, null), false, true, true,
                List.of("^R(?<nr>\\\\d+)$"), null, null, true, List.of(), null, 0, List.of(),
                Map.of("jahr", "integer", "periode", "date"));
        var folge = new Regel("folge", "RECHNUNG", "FOLGE",
                Map.of("feld", "zusatz.jahr", "zeitraum", Map.of("feld", "zusatz.jahr")),
                "WARNUNG", "Folge prüfen.", true);
        var erwartet = new Regel("erwartet", "RECHNUNG", "ERWARTET",
                Map.of("je", "MONAT", "datum", "zusatz.periode", "nurMonat", "zusatz.periode"),
                "WARNUNG", "Monat fehlt.", true);
        assertThat(new Konfiguration(1, einstellungen(), List.of(art), List.of(), List.of(folge, erwartet)).pruefen())
                .isEmpty();

        var falscheFolge = new Regel("folge", "RECHNUNG", "FOLGE",
                Map.of("feld", "zusatz.periode", "zeitraum", "GESAMT"),
                "WARNUNG", "Folge prüfen.", true);
        var falschesErwartet = new Regel("erwartet", "RECHNUNG", "ERWARTET",
                Map.of("je", "MONAT", "datum", "zusatz.jahr", "nurMonat", "zusatz.unbekannt"),
                "WARNUNG", "Monat fehlt.", true);
        assertThat(new Konfiguration(1, einstellungen(), List.of(art), List.of(),
                List.of(falscheFolge, falschesErwartet)).pruefen())
                .extracting(Konfiguration.Befund::code).contains("REGEL_FELD_UNGUELTIG");

        var ohneNr = new Konfiguration.Art("RECHNUNG", "Rechnung", null, List.of("finanz"),
                List.of("titel"), "{\"type\":\"object\"}", "NORMAL",
                new Konfiguration.Aufbewahrung(null, null), false, true, true,
                List.of("^R\\\\d+$"), null, null, true, List.of(), null, 0);
        var musterFolge = new Regel("folge", "RECHNUNG", "FOLGE",
                Map.of("muster", true, "zeitraum", "GESCHAEFTSJAHR"),
                "WARNUNG", "Folge prüfen.", true);
        assertThat(new Konfiguration(1, einstellungen(), List.of(ohneNr), List.of(), List.of(musterFolge)).pruefen())
                .extracting(Konfiguration.Befund::code).contains("REGEL_MUSTER_UNGUELTIG");
    }

    @Test
    void geschaeftsjahrNurAlsFeldEinerFolge() {
        var art = art("MERKBLATT", "NORMAL", true, false);
        var folge = new Regel("folge", "MERKBLATT", "FOLGE",
                Map.of("feld", "geschaeftsjahr", "zeitraum", Map.of("feld", "geschaeftsjahr")),
                "WARNUNG", "Folge prüfen.", true);
        assertThat(new Konfiguration(1, einstellungen(), List.of(art), List.of(), List.of(folge)).pruefen()).isEmpty();

        var eindeutig = new Regel("eindeutig", "MERKBLATT", "EINDEUTIG", Map.of("felder", List.of("geschaeftsjahr")),
                "WARNUNG", "Doppelt.", true);
        assertThat(new Konfiguration(1, einstellungen(), List.of(art), List.of(), List.of(eindeutig)).pruefen())
                .extracting(Konfiguration.Befund::code).contains("REGEL_FELD_UNGUELTIG");
    }

    @Test
    void beruecksichtigtRegelnBeimVersionsvergleichUndProtokolliertIhreAenderungen() {
        var art = art("MERKBLATT", "NORMAL", true, false);
        var vorherRegel = new Regel("pflicht", "MERKBLATT", "PFLICHT_WENN",
                Map.of("wenn", Map.of("feld", "titel", "gleich", "Test"), "dann", List.of("datum")),
                "WARNUNG", "Meldung.", true);
        var nachherRegel = new Regel("pflicht", "MERKBLATT", "PFLICHT_WENN",
                Map.of("wenn", Map.of("feld", "titel", "gleich", "Test"), "dann", List.of("datum")),
                "FEHLER", "Meldung.", true);
        var vorher = new Konfiguration(1, einstellungen(), List.of(art), List.of(), List.of(vorherRegel));
        var nachher = new Konfiguration(2, einstellungen(), List.of(art), List.of(), List.of(nachherRegel));

        assertThat(vorher.gleicherInhalt(nachher)).isFalse();
        assertThat(vorher.aenderungen(nachher))
                .contains(new Konfiguration.Aenderung("regeln.pflicht.schwere", "WARNUNG", "FEHLER"));
    }

    private static Konfiguration.Art art(String code, String vertraulichkeit, boolean aktiv, boolean selbstAusgestellt) {
        return new Konfiguration.Art(code, code, null, List.of("frei"), List.of("titel"), "{\"type\":\"object\"}",
                vertraulichkeit, new Konfiguration.Aufbewahrung(null, null), false, aktiv, selbstAusgestellt,
                List.of(), null, null, true, List.of(), null, 0);
    }

    private static Konfiguration vollstaendigeAenderung(boolean neu) {
        String suffix = neu ? "neu" : "alt";
        var einstellungen = new Konfiguration.Einstellungen(neu ? "06-30" : "12-31",
                new Konfiguration.Kennungen(suffix, List.of(suffix)),
                new Konfiguration.EinstellungenBranding(suffix, neu ? "#eeeeee" : "#aaaaaa"),
                new Konfiguration.ChatEinstellungen(neu ? 6 : 12),
                new Konfiguration.WebseitenChatEinstellungen(neu ? 30 : 60),
                new Konfiguration.WissenEinstellungen(neu ? 20_000 : 10_000, neu ? 20_000 : 10_000,
                        neu ? 200_000 : 100_000,
                        new Konfiguration.LintZeitplan(neu ? java.time.DayOfWeek.MONDAY : java.time.DayOfWeek.SUNDAY,
                                neu ? 6 : 5)),
                new Konfiguration.StapelEinstellungen(new BigDecimal(neu ? "1.0" : "0.5")),
                new Konfiguration.ErstklassifizierungEinstellungen(neu ? "lokal-zuerst" : "online"));
        var art = new Konfiguration.Art("RECHNUNG", suffix, suffix, List.of(suffix), List.of(suffix), suffix,
                neu ? "PERSONAL" : "NORMAL", new Konfiguration.Aufbewahrung(neu ? 11 : 10, suffix, suffix),
                neu, !neu, neu, List.of(suffix), suffix, suffix, neu, List.of(suffix), suffix, neu ? 2 : 1,
                List.of(new ArtKlassifikation("fach", neu, suffix),
                        new ArtKlassifikation(neu ? "neu" : "alt", true, null)), Map.of(), suffix);
        var klas = new Klassifikation("fach", suffix, suffix,
                List.of(new KlassifikationWert("wert", suffix, suffix, neu ? 2 : 1, neu),
                        new KlassifikationWert(neu ? "neu" : "alt", suffix, suffix, neu ? 2 : 1, neu)),
                neu, neu, !neu, neu, !neu);
        var regel = new Regel("pflicht", neu ? "NEU" : "ALT", neu ? "FOLGE" : "EINDEUTIG",
                Map.of("probe", suffix), neu ? "FEHLER" : "WARNUNG", suffix, neu);
        var dateinamenRegel = new Konfiguration.DateinamenRegel(1, suffix, "RECHNUNG", Map.of("person", suffix));
        var steuer = new SteuerKonfiguration(neu ? SteuerMandantenart.PRIVAT : SteuerMandantenart.FIRMA, neu,
                List.of(new SteuerkategorieEinstellung("KAT", suffix, suffix, SteuerAnwendungsbereich.FIRMA,
                        neu ? SteuerKategorieStatus.INAKTIV : SteuerKategorieStatus.AKTIV,
                        SteuerVertraulichkeit.NORMAL, neu, neu ? 2 : 1, List.of("RECHNUNG"))));
        List<Konfiguration.Art> arten = neu
                ? List.of(art, art("NEU", "NORMAL", true, false))
                : List.of(art, art("ALT", "NORMAL", true, false));
        List<Klassifikation> klassifikationen = neu
                ? List.of(klas, klassifikationMitCode("neu"))
                : List.of(klas, klassifikationMitCode("alt"));
        List<Regel> regeln = neu
                ? List.of(regel, regelMitCode("neu"))
                : List.of(regel, regelMitCode("alt"));
        return new Konfiguration(neu ? 2 : 1, einstellungen, arten, klassifikationen, regeln,
                new Konfiguration.KiTexte(suffix, suffix, neu), List.of(dateinamenRegel), steuer);
    }

    private static Klassifikation klassifikationMitCode(String code) {
        return new Klassifikation(code, code, null, List.of(), false, false, false, false, true);
    }

    private static Regel regelMitCode(String code) {
        return new Regel(code, null, "EINDEUTIG", Map.of("felder", List.of("titel")), "WARNUNG", "Meldung", true);
    }

    private static String normalisierterPfad(String pfad) {
        String[] teile = pfad.split("\\.");
        if (teile[0].equals("arten") || teile[0].equals("regeln")) {
            teile[1] = "*";
            if (teile[0].equals("arten") && teile.length > 3 && teile[2].equals("klassifikationen")) {
                teile[3] = "*";
            }
        } else if (teile[0].equals("klassifikationen")) {
            teile[1] = "*";
            if (teile.length > 3 && teile[2].equals("werte")) {
                teile[3] = "*";
            }
        }
        return String.join(".", teile);
    }

    private static Konfiguration.Art artMitKlassifikationen(String code, List<ArtKlassifikation> zuordnungen) {
        return new Konfiguration.Art(code, code, null, List.of("frei"), List.of("titel"),
                Konfiguration.OHNE_ZUSATZ, "NORMAL", new Konfiguration.Aufbewahrung(null, null), false, true,
                false, List.of(), null, null, true, List.of(), null, 0, zuordnungen);
    }

    @Test
    void fristfeldMussPflichtfeldDerArtSein() {
        var art = new Konfiguration.Art("PROBE", "Probe", null, List.of("frei"), List.of("titel"),
                "{\"type\":\"object\"}", "NORMAL", new Konfiguration.Aufbewahrung(10, "FELD", "sitzung"),
                false, true);
        assertThat(new Konfiguration(1, einstellungen(), List.of(art)).pruefen())
                .extracting(Konfiguration.Befund::code).containsExactly("FRISTFELD_UNGUELTIG");
    }

    @Test
    void erlaubtBeiMehrfachenKlassifikationenJedenBehaltenenInaktivenWert() {
        var klassifikation = new Klassifikation("fachgebiet", "Fachgebiet", null, List.of(
                new KlassifikationWert("bau", "Bau", null, 0, false),
                new KlassifikationWert("elektro", "Elektro", null, 1, true)), true, false, true, false, true);
        var art = artMitKlassifikationen("MERKBLATT", List.of(new ArtKlassifikation("fachgebiet", false, null)));
        var konfiguration = new Konfiguration(1, einstellungen(), List.of(art), List.of(klassifikation));
        Map<String, List<String>> alt = Map.of("fachgebiet", List.of("bau"));

        assertThat(konfiguration.ungueltigeDokumentKlassifikationen("MERKBLATT",
                Map.of("fachgebiet", List.of("bau", "elektro")), alt)).isEmpty();
        assertThat(konfiguration.ungueltigeDokumentKlassifikationen("MERKBLATT",
                Map.of("fachgebiet", List.of("bau", "elektro")), Map.of())).containsExactly("fachgebiet");
    }

    @Test
    void ohneArtIstJederGesetzteCodeUngueltig() {
        var konfiguration = new Konfiguration(1, einstellungen(), List.of(), List.of(
                klassifikation("fachgebiet", "Fachgebiet", "Bau")));

        assertThat(konfiguration.ungueltigeDokumentKlassifikationen(null,
                Map.of("fachgebiet", List.of("wert"), "leer", List.of()), Map.of()))
                .containsExactly("fachgebiet", "leer");
        assertThat(konfiguration.ungueltigeDokumentKlassifikationen(null, Map.of(), Map.of())).isEmpty();
    }

    @Test
    void veralteteWerteMeldenKeinePflichtLuecke() {
        var klassifikation = klassifikation("fachgebiet", "Fachgebiet", "Bau");
        var art = artMitKlassifikationen("MERKBLATT", List.of(new ArtKlassifikation("fachgebiet", true, null)));
        var konfiguration = new Konfiguration(1, einstellungen(), List.of(art), List.of(klassifikation));

        assertThat(konfiguration.veralteteDokumentKlassifikationen("MERKBLATT", Map.of(), Map.of())).isEmpty();
        assertThat(konfiguration.ungueltigeDokumentKlassifikationen("MERKBLATT", Map.of(), Map.of()))
                .containsExactly("fachgebiet");
    }

    @Test
    void inaktiveKlassifikationDarfWederPflichtNochStandardwertTragen() {
        var inaktiv = new Klassifikation("fachgebiet", "Fachgebiet", null,
                List.of(new KlassifikationWert("wert", "Wert", null, 0, true)), false, false, true, false, false);
        for (var zuordnung : List.of(new ArtKlassifikation("fachgebiet", true, null),
                new ArtKlassifikation("fachgebiet", false, "wert"))) {
            var konfiguration = new Konfiguration(1, einstellungen(),
                    List.of(artMitKlassifikationen("MERKBLATT", List.of(zuordnung))), List.of(inaktiv));
            assertThat(konfiguration.pruefen()).extracting(Konfiguration.Befund::code)
                    .contains("KLASSIFIKATION_UNGUELTIG");
        }
        var frei = new Konfiguration(1, einstellungen(), List.of(artMitKlassifikationen("MERKBLATT",
                List.of(new ArtKlassifikation("fachgebiet", false, null)))), List.of(inaktiv));
        assertThat(frei.pruefen()).isEmpty();
    }

    @Test
    void begrenztAnzahlUndZeichenVonKlassifikationenUndWerten() {
        var zuViele = java.util.stream.IntStream.range(0, 51)
                .mapToObj(i -> klassifikation("k" + i, "K" + i, "W")).toList();
        assertThat(new Konfiguration(1, einstellungen(), List.of(), zuViele).pruefen())
                .extracting(Konfiguration.Befund::code).contains("ANZAHL_UNGUELTIG");

        var werte = java.util.stream.IntStream.range(0, 501)
                .mapToObj(i -> new KlassifikationWert("w" + i, "W", null, i, true)).toList();
        var zuvielWerte = new Klassifikation("fachgebiet", "Fachgebiet", null, werte, false, false, true, false, true);
        assertThat(new Konfiguration(1, einstellungen(), List.of(), List.of(zuvielWerte)).pruefen())
                .extracting(Konfiguration.Befund::code).contains("ANZAHL_UNGUELTIG");

        for (String code : List.of("a".repeat(41), "Gross", "1abc", "mit-strich")) {
            assertThat(new Konfiguration(1, einstellungen(), List.of(),
                    List.of(klassifikation(code, "Name", "Wert"))).pruefen())
                    .extracting(Konfiguration.Befund::code).contains("CODE_UNGUELTIG");
        }
        assertThat(new Konfiguration(1, einstellungen(), List.of(),
                List.of(klassifikation("a".repeat(40), "Name", "Wert"))).pruefen()).isEmpty();
    }

    @Test
    void lehntSteuerzeichenInNamenAbUndErlaubtZeilenumbruchInBeschreibungen() {
        for (String name : List.of("Fach\ngebiet", "Fach\u0007gebiet", "Fach\u0085gebiet")) {
            assertThat(new Konfiguration(1, einstellungen(), List.of(),
                    List.of(klassifikation("fachgebiet", name, "Wert"))).pruefen())
                    .extracting(Konfiguration.Befund::code).contains("TEXT_UNGUELTIG");
            assertThat(new Konfiguration(1, einstellungen(), List.of(),
                    List.of(klassifikation("fachgebiet", "Fachgebiet", name))).pruefen())
                    .extracting(Konfiguration.Befund::code).contains("TEXT_UNGUELTIG");
        }
        var mitBeschreibung = new Klassifikation("fachgebiet", "Fachgebiet", "Zeile 1\r\n\tZeile 2",
                List.of(new KlassifikationWert("wert", "Wert", "Zeile 1\nZeile 2", 0, true)),
                false, false, true, false, true);
        assertThat(new Konfiguration(1, einstellungen(), List.of(), List.of(mitBeschreibung)).pruefen()).isEmpty();
        var steuerzeichen = new Klassifikation("fachgebiet", "Fachgebiet", "Text\u001b[0m",
                List.of(new KlassifikationWert("wert", "Wert", null, 0, true)), false, false, true, false, true);
        assertThat(new Konfiguration(1, einstellungen(), List.of(), List.of(steuerzeichen)).pruefen())
                .extracting(Konfiguration.Befund::code).contains("TEXT_UNGUELTIG");
    }

    /** design.md «Grenzen gegen zu lange Prompts»: Summe der Prompt-Texte höchstens 24'000 Zeichen (Req 6.6). */
    @Test
    void summeDerPromptTexteHoechstens24000Zeichen() {
        List<KlassifikationWert> werte = new java.util.ArrayList<>();
        for (int i = 0; i < 8; i++) {
            werte.add(new KlassifikationWert("w" + i, "W", "x".repeat(1000), i, true));
        }
        var kiKlasse = new Klassifikation("fachgebiet", "F", null, werte, false, true, true, false, true);
        var ohneKi = new Klassifikation("fachgebiet", "F", null, werte, false, false, true, false, true);
        var texte = new Konfiguration.KiTexte("r".repeat(8000), "f".repeat(8000), true);

        // 8'000 + 8'000 + 8 × (1 + 1'000) + 1 = 24'009
        assertThat(new Konfiguration(1, einstellungen(), List.of(), List.of(kiKlasse), List.of(), texte).pruefen())
                .containsExactly(new Konfiguration.Befund("kiTexte", "TEXTE_ZU_LANG",
                        "Die Texte im KI-Prompt überschreiten zusammen 24'000 Zeichen."));
        // Klassifikationen ohne KI-Vorschlag gelangen nicht in den Prompt
        assertThat(new Konfiguration(1, einstellungen(), List.of(), List.of(ohneKi), List.of(), texte).pruefen())
                .isEmpty();
        var knapp = new Konfiguration.KiTexte("r".repeat(8000), "f".repeat(7990), true);
        assertThat(new Konfiguration(1, einstellungen(), List.of(), List.of(kiKlasse), List.of(), knapp).pruefen())
                .isEmpty();
    }

    @Test
    void erkenntAbbildOhneKiTexte() {
        assertThat(new Konfiguration(1, einstellungen(), List.of()).ohneKiTexte()).isTrue();
        assertThat(new Konfiguration(1, einstellungen(), List.of(), List.of(), List.of(),
                new Konfiguration.KiTexte("", "", false)).ohneKiTexte()).isFalse();
    }

    private static Konfiguration.Einstellungen einstellungen() {
        return new Konfiguration.Einstellungen("12-31", new Konfiguration.Kennungen(null, List.of()));
    }

    private static Konfiguration.Art artMitQrMuster(String muster) {
        return new Konfiguration.Art("RECHNUNG", "Rechnung", null, List.of("finanz"), List.of("titel"),
                Konfiguration.OHNE_ZUSATZ, "NORMAL", new Konfiguration.Aufbewahrung(null, null), false, true,
                true, List.of(), null, null, true, List.of(), null, 0, List.of(), Map.of(), muster);
    }

    private static Klassifikation klassifikation(String code, String name, String wertName) {
        return new Klassifikation(code, name, null,
                List.of(new KlassifikationWert("wert", wertName, null, 0, true)),
                false, false, true, false, true);
    }
}
