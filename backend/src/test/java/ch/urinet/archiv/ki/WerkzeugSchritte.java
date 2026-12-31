package ch.urinet.archiv.ki;

import ch.urinet.archiv.dokument.Testdokumente;
import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.gemeinsam.domain.Normalisierer;
import ch.urinet.archiv.ki.adapter.in.werkzeug.ArchivWerkzeuge;
import ch.urinet.archiv.ki.application.chat.WerkzeugAuswahl;
import ch.urinet.archiv.ki.application.chat.WerkzeugKontext;
import ch.urinet.archiv.ki.application.chat.WerkzeugKontextRegister;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.agroal.api.AgroalDataSource;
import io.cucumber.datatable.DataTable;
import io.cucumber.java.After;
import io.cucumber.java.de.Angenommen;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Wenn;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.junit.jupiter.api.function.Executable;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;

/**
 * Schritte zu Spec 02, Aufgabe 7.1, Teil a (Req 3.5, 5.1, 5.2): synthetische Dokumente per JDBC, die Werkzeuge direkt über CDI,
 * jeder Aufruf in einem eigenen Thread ohne Request-Kontext und Anmeldung. Der Kontext steht wie zu Beginn einer
 * Chat-Anfrage im {@link WerkzeugKontextRegister}; Rolle und Mandant folgen aus dem Namen des Testbenutzers
 * ({@code <rolle>-<mandant>}), die Benutzer-ID aus seiner Anmeldung.
 */
public class WerkzeugSchritte {

    private record Ort(String mandant, UUID id) {
    }

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Pattern PLATZHALTER = Pattern.compile("\\{([A-Z_]+)}");
    private static final Set<String> DETAILS = Set.of("grund", "fehlercode", "kanal");

    @Inject
    Instance<AgroalDataSource> datenbank;

    @Inject
    ArchivWerkzeuge werkzeuge;

    @Inject
    WerkzeugKontextRegister register;

    @Inject
    WerkzeugAuswahl auswahl;

    private final String lauf = "chat-" + UUID.randomUUID();
    private final UUID unbekannt = UUID.randomUUID();
    private final Map<String, Ort> dokumente = new LinkedHashMap<>();
    private final Map<UUID, String> namen = new HashMap<>();
    private final Map<String, Ort> kontakte = new HashMap<>();
    private final Set<String> laeufe = new HashSet<>();
    private final Map<String, Long> stand = new HashMap<>();
    private final Map<String, List<String>> deaktivierteArten = new HashMap<>();
    private final Map<String, List<String>> angelegteArten = new HashMap<>();
    private JsonNode antwort;
    private String antwortText;
    private String letzteMessgroesse;
    private String letztesVon;
    private String letztesBis;

    @After
    public void aufraeumen() {
        Map<String, List<UUID>> jeMandant = new HashMap<>();
        dokumente.values().forEach(o -> jeMandant.computeIfAbsent(o.mandant(), m -> new ArrayList<>()).add(o.id()));
        assertAll("Chat-Werkzeuge zurücksetzen",
                this::artenWiederAktivieren,
                () -> assertAll("Läufe entfernen", laeufe.stream().<Executable>map(id -> () -> register.entfernen(id))),
                () -> assertAll("Beziehungen entfernen", jeMandant.entrySet().stream().<Executable>map(eintrag -> () ->
                        beziehungenLoeschen(eintrag.getKey(), eintrag.getValue()))),
                () -> assertAll("Dokumente entfernen", jeMandant.entrySet().stream().<Executable>map(eintrag -> () ->
                        Testdokumente.loeschen(datenbank.get(), eintrag.getKey(), eintrag.getValue()))),
                () -> assertAll("Dokumentarten entfernen", angelegteArten.entrySet().stream().<Executable>map(e -> () -> {
                    try (Connection verbindung = datenbank.get().getConnection()) {
                        ausfuehren(verbindung, "delete from " + schema(e.getKey()) + ".dokumentart where code = any(?)",
                                (Object) verbindung.createArrayOf("text", e.getValue().toArray()));
                    }
                })),
                () -> assertAll("Kontakte entfernen", kontakte.values().stream().<Executable>map(kontakt -> () -> {
                    try (Connection verbindung = datenbank.get().getConnection();
                         PreparedStatement loeschen = verbindung.prepareStatement(
                                 "delete from " + schema(kontakt.mandant()) + ".kontakt where id = ?")) {
                        loeschen.setObject(1, kontakt.id());
                        loeschen.executeUpdate();
                    }
                })));
        laeufe.clear();
        angelegteArten.clear();
        dokumente.clear();
        namen.clear();
        kontakte.clear();
    }

    // --- Daten ------------------------------------------------------------------------------------------------------

    @Angenommen("im Mandanten «{word}» gibt es die Kontakte «{}» und «{}»")
    public void kontakteAnlegen(String mandant, String erster, String zweiter) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection()) {
            for (String name : List.of(erster, zweiter)) {
                UUID id = UUID.randomUUID();
                try (PreparedStatement befehl = verbindung.prepareStatement("insert into " + schema(mandant)
                        + ".kontakt (id, typ, name, name_normalisiert, quelle) values (?, 'ORGANISATION', ?, ?, 'TEST')")) {
                    befehl.setObject(1, id);
                    befehl.setString(2, name);
                    befehl.setString(3, Normalisierer.name(name));
                    befehl.executeUpdate();
                }
                kontakte.put(name, new Ort(mandant, id));
            }
        }
    }

    @Angenommen("im Mandanten «{word}» liegen diese Chat-Dokumente:")
    public void dokumenteAnlegen(String mandant, DataTable tabelle) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection()) {
            for (Map<String, String> zeile : tabelle.asMaps()) {
                dokumentEinfuegen(verbindung, mandant, zeile);
            }
        }
    }

    @Angenommen("die Chat-Dokumente «{}» sind Fassungen von «{word}»")
    public void fassungenVerknuepfen(String fassungen, String hauptfassung) throws SQLException {
        Ort haupt = dokumente.get(hauptfassung);
        try (Connection verbindung = datenbank.get().getConnection()) {
            for (String name : liste(fassungen)) {
                Ort fassung = dokumente.get(name);
                ausfuehren(verbindung, "update " + schema(fassung.mandant())
                        + ".dokument set hauptfassung = false where id = ?", fassung.id());
                ausfuehren(verbindung, "insert into " + schema(haupt.mandant())
                        + ".dokument_beziehung (id, von_id, zu_id, typ, erstellt_von) "
                        + "values (?, ?, ?, 'FASSUNG', 'synthetischer-test')",
                        UUID.randomUUID(), haupt.id(), fassung.id());
            }
        }
    }

    @Angenommen("die Chat-Dokumente haben diese Fristen:")
    public void fristenAnlegen(DataTable tabelle) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection()) {
            for (Map<String, String> z : tabelle.asMaps()) {
                Ort ort = dokumente.get(z.get("name"));
                String schema = schema(ort.mandant());
                if (z.get("faelligkeit") != null) {
                    ausfuehren(verbindung, "insert into " + schema + ".dokument_finanz (dokument_id, faelligkeit) "
                            + "values (?, ?) on conflict (dokument_id) do update set faelligkeit = excluded.faelligkeit",
                            ort.id(), LocalDate.parse(z.get("faelligkeit")));
                }
                if (z.get("naechste_frist") != null || z.get("gueltig_bis") != null) {
                    ausfuehren(verbindung, "insert into " + schema + ".dokument_vertrag (dokument_id, naechste_frist, "
                            + "gueltig_bis, kuendigungsfrist) values (?, ?, ?, ?)", ort.id(),
                            datum(z.get("naechste_frist")), datum(z.get("gueltig_bis")), z.get("kuendigungsfrist"));
                }
                if (z.get("angebot_gueltig_bis") != null) {
                    ausfuehren(verbindung, "update " + schema + ".dokument set zusatz = cast(? as jsonb) where id = ?",
                            JSON.createObjectNode().put("angebot_gueltig_bis", z.get("angebot_gueltig_bis")).toString(),
                            ort.id());
                }
            }
        }
    }

    @Angenommen("im Mandanten «{word}» liegen {int} weitere Rechnungen mit Fälligkeit am «{word}»")
    public void rechnungenAnlegen(String mandant, int anzahl, String faelligkeit) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection()) {
            for (int i = 0; i < anzahl; i++) {
                String name = "R_" + i;
                dokumentEinfuegen(verbindung, mandant, Map.of("name", name, "titel", "Rechnung Gondelwartung " + i,
                        "art", "AUSGANGSRECHNUNG", "datum", "2070-07-01", "betrag", "100.00", "vertraulichkeit",
                        "NORMAL", "bestaetigt", "ja", "erfasser", "inhaber-" + mandant, "status", "ARCHIVIERT"));
                ausfuehren(verbindung, "update " + schema(mandant) + ".dokument_finanz set faelligkeit = ? "
                        + "where dokument_id = ?", LocalDate.parse(faelligkeit), dokumente.get(name).id());
            }
        }
    }

    @Angenommen("im Mandanten «{word}» liegt das Chat-Dokument «{word}» mit {int} Zeichen Text")
    public void langesDokument(String mandant, String name, int zeichen) throws SQLException {
        StringBuilder text = new StringBuilder();
        while (text.length() < zeichen) {
            text.append("Gondelrevision Seil Rolle Bremse ");
        }
        try (Connection verbindung = datenbank.get().getConnection()) {
            dokumentEinfuegen(verbindung, mandant, Map.of("name", name, "titel", "Langer Bericht", "art",
                    "KORRESPONDENZ", "datum", "2071-01-02", "vertraulichkeit", "NORMAL", "bestaetigt", "ja", "erfasser",
                    "inhaber-" + mandant, "status", "ARCHIVIERT", "text", text.substring(0, zeichen)));
        }
    }

    @Angenommen("im Mandanten «{word}» liegt das Chat-Dokument «{word}» ohne Text")
    public void dokumentOhneText(String mandant, String name) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection()) {
            dokumentEinfuegen(verbindung, mandant, Map.of("name", name, "titel", "Rechnung ohne Text", "art",
                    "LIEFERANTENBELEG", "vertraulichkeit", "NORMAL", "bestaetigt", "nein", "erfasser",
                    "inhaber-" + mandant, "status", "EINGANGSKORB"));
        }
    }

    private void dokumentEinfuegen(Connection verbindung, String mandant, Map<String, String> z) throws SQLException {
        UUID id = UUID.randomUUID();
        String schema = schema(mandant);
        boolean bestaetigt = "ja".equals(z.get("bestaetigt"));
        LocalDate datum = datum(z.get("datum"));
        String partner = z.get("partner");
        Ort kontakt = partner == null ? null : kontakte.get(partner);
        ausfuehren(verbindung, "insert into " + schema + ".dokument (id, art, titel, datum, quelle, partner_id, "
                        + "partner_name, tags, vertraulichkeit, person_benutzer, erstellt_von, status, bestaetigt, "
                        + "bestaetigt_von, geschaeftsjahr, volltext, dateiname) values (?, ?, ?, ?, ?, ?, ?, "
                        + "cast('{}' as text[]), ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                id, z.get("art"), z.get("titel"), datum, z.getOrDefault("quelle", "UPLOAD"),
                kontakt == null ? null : kontakt.id(), partner,
                z.get("vertraulichkeit"), z.get("person") == null ? null : Testanmeldung.sub(z.get("person")),
                Testanmeldung.sub(z.get("erfasser")), z.get("status"), bestaetigt ? OffsetDateTime.now() : null,
                bestaetigt ? "probe" : null, datum == null ? null : datum.getYear(), z.get("text"), z.get("dateiname"));
        if (z.get("betrag") != null || z.get("belegnummer") != null) {
            ausfuehren(verbindung, "insert into " + schema + ".dokument_finanz (dokument_id, belegnummer, richtung, "
                    + "betrag, waehrung, faelligkeit, zahlstatus, bezahlt_am) values (?, ?, ?, ?, ?, ?, ?, ?)", id,
                    z.get("belegnummer"), z.getOrDefault("richtung", "EINNAHME"),
                    z.get("betrag") == null ? null : new BigDecimal(z.get("betrag")), z.getOrDefault("waehrung", "CHF"),
                    datum(z.get("faelligkeit")), z.get("zahlstatus"), datum(z.get("bezahlt_am")));
        }
        if (z.get("periode") != null) {
            ausfuehren(verbindung, "update " + schema + ".dokument set zusatz = cast(? as jsonb) where id = ?",
                    JSON.createObjectNode().put("periode", z.get("periode")).toString(), id);
        }
        dokumente.put(z.get("name"), new Ort(mandant, id));
        namen.put(id, z.get("name"));
    }

    // --- Kontext und Aufrufe ------------------------------------------------------------------------------------------

    @Angenommen("«{word}» fragt im Chat über die IP «{}»")
    public void fragtUeberIp(String benutzer, String ip) {
        kontext(benutzer, ip);
    }

    /** Lauf-ID des Benutzers; hält beim ersten Aufruf den Kontext fest wie der Beginn einer Chat-Anfrage. */
    private String kontext(String benutzer) {
        String id = lauf + ":" + benutzer;
        return laeufe.contains(id) ? id : kontext(benutzer, null);
    }

    private String kontext(String benutzer, String ip) {
        String id = lauf + ":" + benutzer;
        int trenner = benutzer.indexOf('-');
        Rolle rolle = Rolle.valueOf(benutzer.substring(0, trenner).toUpperCase(Locale.ROOT));
        MandantCode mandant = new MandantCode(benutzer.substring(trenner + 1));
        register.festhalten(id, WerkzeugKontext.fuer(mandant, new Benutzer(Testanmeldung.sub(benutzer), rolle), ip));
        laeufe.add(id);
        return id;
    }

    private JsonNode suchen(String benutzer, String frage, String art, String partner, Boolean neueste) {
        String id = kontext(benutzer);
        return lesen(imFremdenThread(() -> werkzeuge.dokumenteSuchen(id, frage, art, partner, null, null, neueste, 10)));
    }

    private JsonNode zeigen(String benutzer, String dokument) {
        String id = kontext(benutzer);
        return lesen(imFremdenThread(() -> werkzeuge.dokumentZeigen(id, dokumentId(dokument))));
    }

    private JsonNode fristen(String benutzer, String von, String bis) {
        String id = kontext(benutzer);
        return lesen(imFremdenThread(() -> werkzeuge.fristen(id, von, bis)));
    }

    /** Jeder Aufruf in einem neuen Thread ohne Request-Kontext, wie ein Callback beim Streaming. */
    private static String imFremdenThread(Callable<String> aufruf) {
        ExecutorService thread = Executors.newSingleThreadExecutor();
        try {
            return thread.submit(aufruf).get(60, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new IllegalStateException("Werkzeugaufruf gescheitert", e);
        } finally {
            thread.shutdownNow();
        }
    }

    private JsonNode lesen(String text) {
        antwortText = text;
        try {
            antwort = JSON.readTree(text);
        } catch (Exception e) {
            throw new IllegalStateException("Antwort ist kein JSON", e);
        }
        return antwort;
    }

    // --- Prüfungen ----------------------------------------------------------------------------------------------------

    @Dann("liefern die Werkzeuge mit der Suche «{}» und den Fristen von «{word}» bis «{word}» diese Ergebnisse:")
    public void ergebnisse(String frage, String von, String bis, DataTable tabelle) {
        for (Map<String, String> zeile : tabelle.asMaps()) {
            String benutzer = zeile.get("benutzer");
            JsonNode suche = suchen(benutzer, frage, null, null, null);
            assertThat(suche.has("fehler")).as(benutzer + ": " + suche).isFalse();
            assertThat(trefferNamen(suche)).as(benutzer + " Treffer")
                    .containsExactlyInAnyOrderElementsOf(liste(zeile.get("treffer")));
            assertThat(suche.path("gesamt").asLong()).as(benutzer + " Gesamtzahl")
                    .isEqualTo(liste(zeile.get("treffer")).size());
            for (String name : liste(zeile.get("sichtbar"))) {
                JsonNode dokument = zeigen(benutzer, name);
                assertThat(dokument.path("id").asText()).as(benutzer + " zeigt " + name + ": " + dokument)
                        .isEqualTo(dokumente.get(name).id().toString());
            }
            for (String name : liste(zeile.get("unsichtbar"))) {
                zeigen(benutzer, name);
                assertThat(antwortText).as(benutzer + " zeigt " + name).isEqualTo("{\"fehler\":\"nicht gefunden: ID unbekannt, zuerst dokumente_suchen verwenden\"}");
            }
            JsonNode frist = fristen(benutzer, von, bis);
            assertThat(frist.path("gesamt").asLong()).as(benutzer + " Gesamtzahl der Fristen: " + frist)
                    .isEqualTo(Long.parseLong(zeile.get("fristen")));
            assertThat(frist.path("fristen").size()).as(benutzer + " Fristen").isEqualTo(
                    Integer.parseInt(zeile.get("fristen")));
            assertThat(frist.path("datenstand").path("anzahl").asLong()).as(benutzer + " Belege im Datenstand")
                    .isEqualTo(Long.parseLong(zeile.get("belege")));
            assertThat(frist.path("datenstand").path("zeitpunkt").asText()).matches("\\d{2}\\.\\d{2}\\.\\d{4} \\d{2}:\\d{2}");
            if ("ja".equals(zeile.get("hinweis"))) {
                assertThat(frist.path("hinweis").asText()).as(benutzer).isEqualTo("nur Belege, die du sehen darfst");
            } else {
                assertThat(frist.has("hinweis")).as(benutzer + " ohne Hinweis").isFalse();
            }
            for (JsonNode f : frist.path("fristen")) {
                assertThat(namen.get(UUID.fromString(f.path("dokument").path("id").asText()))).as(benutzer)
                        .isNotNull();
            }
        }
    }

    @Dann("antwortet jedes Werkzeug ohne Kontext mit «{}»")
    public void ohneKontext(String erwartet) {
        for (String id : Arrays.asList(lauf + ":niemand", null)) {
            assertAlleWerkzeuge(id, erwartet);
        }
    }

    @Dann("nach dem Ende der Chat-Anfrage von «{word}» antwortet jedes Werkzeug mit «{}»")
    public void nachDemEnde(String benutzer, String erwartet) {
        String id = kontext(benutzer);
        assertThat(imFremdenThread(() -> werkzeuge.fristen(id, "2071-01-01", "2071-12-31"))).doesNotContain("fehler");
        register.entfernen(id);
        laeufe.remove(id);
        assertAlleWerkzeuge(id, erwartet);
    }

    private void assertAlleWerkzeuge(String id, String erwartet) {
        String dokument = dokumente.get("U_NORMAL").id().toString();
        assertThat(imFremdenThread(() -> werkzeuge.dokumenteSuchen(id, "Gondelrevision", null, null, null, null, null,
                null))).isEqualTo(erwartet);
        assertThat(imFremdenThread(() -> werkzeuge.dokumentZeigen(id, dokument))).isEqualTo(erwartet);
        assertThat(imFremdenThread(() -> werkzeuge.fristen(id, "2071-01-01", "2071-12-31"))).isEqualTo(erwartet);
    }

    @Dann("sind in den Treffern von «{word}» zu «{}» genau «{}» unbestätigt")
    public void unbestaetigt(String benutzer, String frage, String erwartet) {
        JsonNode suche = suchen(benutzer, frage, null, null, null);
        List<String> offen = new ArrayList<>();
        for (JsonNode t : suche.path("treffer")) {
            assertThat(t.has("bestaetigt")).isTrue();
            if (!t.path("bestaetigt").asBoolean()) {
                offen.add(namen.get(UUID.fromString(t.path("id").asText())));
            }
        }
        assertThat(offen).as(benutzer).containsExactlyInAnyOrderElementsOf(liste(erwartet));
    }

    @Dann("zeigt dokument_zeigen «{word}» für «{word}» mit «{word}» «{word}»")
    public void zeigtFeld(String dokument, String benutzer, String feld, String wert) {
        assertThat(zeigen(benutzer, dokument).path(feld).asText()).as(antwortText).isEqualTo(wert);
    }

    @Wenn("«{word}» im Chat die Fristen von «{word}» bis «{word}» abfragt")
    public void fristenAbfragen(String benutzer, String von, String bis) {
        fristen(benutzer, von, bis);
    }

    @Dann("lauten die Fristen der Reihe nach:")
    public void fristenReihenfolge(DataTable tabelle) {
        List<Map<String, String>> erwartet = tabelle.asMaps();
        JsonNode liste = antwort.path("fristen");
        assertThat(liste.size()).as(antwortText).isEqualTo(erwartet.size());
        for (int i = 0; i < erwartet.size(); i++) {
            Map<String, String> e = erwartet.get(i);
            JsonNode f = liste.get(i);
            String fall = "Frist " + (i + 1) + ": " + f;
            assertThat(f.path("datum").asText()).as(fall).isEqualTo(e.get("datum"));
            assertThat(f.path("frist").asText()).as(fall).isEqualTo(e.get("frist"));
            assertThat(f.path("dokumentart").asText()).as(fall).isEqualTo(e.get("dokumentart"));
            String id = dokumente.get(e.get("dokument")).id().toString();
            assertThat(f.path("dokument").path("id").asText()).as(fall).isEqualTo(id);
            assertThat(f.path("dokument").path("link").asText()).as(fall).isEqualTo("/dokument/" + id);
            assertThat(f.path("dokument").path("titel").asText()).as(fall).isNotEmpty();
            assertThat(f.path("beschreibung").isMissingNode() ? null : f.path("beschreibung").asText()).as(fall)
                    .isEqualTo(e.get("beschreibung"));
        }
    }

    @Dann("die Fristen haben die Gesamtzahl {int}, den Datenstand mit {int} Belegen und keinen Hinweis")
    public void fristenZahlen(int gesamt, int belege) {
        assertThat(antwort.path("gesamt").asInt()).isEqualTo(gesamt);
        assertThat(antwort.path("datenstand").path("anzahl").asInt()).isEqualTo(belege);
        assertThat(antwort.has("hinweis")).isFalse();
    }

    @Dann("enthält die Antwort {int} Fristen bei der Gesamtzahl {int} und den Datenstand mit {int} Belegen")
    public void fristenBegrenzt(int anzahl, int gesamt, int belege) {
        assertThat(antwort.path("fristen").size()).isEqualTo(anzahl);
        assertThat(antwort.path("gesamt").asInt()).isEqualTo(gesamt);
        assertThat(antwort.path("datenstand").path("anzahl").asInt()).isEqualTo(belege);
    }

    @Dann("findet «{word}» mit dokumente_suchen zu «{}» keine Treffer")
    public void keineTreffer(String benutzer, String frage) {
        JsonNode suche = suchen(benutzer, frage, null, null, null);
        assertThat(suche.path("treffer").size()).as(antwortText).isZero();
        assertThat(suche.path("gesamt").asLong()).isZero();
    }

    @Dann("findet «{word}» mit dokumente_suchen zu «{}» die Treffer «{}»")
    public void treffer(String benutzer, String frage, String erwartet) {
        assertThat(trefferNamen(suchen(benutzer, frage, null, null, null))).as(antwortText)
                .containsExactlyInAnyOrderElementsOf(liste(erwartet));
    }

    @Dann("findet «{word}» im Volltext zu «{}» genau den Treffer «{word}»")
    public void fassungTreffer(String benutzer, String frage, String erwartet) {
        JsonNode suche = suchen(benutzer, frage, null, null, true);
        assertThat(trefferNamen(suche)).as(antwortText).containsExactly(erwartet);
        assertThat(suche.path("gesamt").asLong()).as(antwortText).isEqualTo(1);
    }

    @Dann("findet «{word}» im Volltext zu «{}» keine Treffer")
    public void keineVolltextTreffer(String benutzer, String frage) {
        JsonNode suche = suchen(benutzer, frage, null, null, true);
        assertThat(suche.path("treffer").size()).as(antwortText).isZero();
        assertThat(suche.path("gesamt").asLong()).as(antwortText).isZero();
    }

    @Dann("keine Antwort von dokumente_suchen zu «{}» oder von dokument_zeigen für «{word}» und «{word}» enthält den Dateinamen")
    public void ohneDateiname(String frage, String erstes, String zweites) {
        List<String> antworten = new ArrayList<>();
        JsonNode suche = suchen("inhaber-urinet", frage, null, null, null);
        assertThat(suche.path("treffer").size()).isPositive();
        antworten.add(antwortText);
        for (String name : List.of(erstes, zweites)) {
            assertThat(zeigen("inhaber-urinet", name).has("id")).as(antwortText).isTrue();
            antworten.add(antwortText);
        }
        for (String text : antworten) {
            assertThat(text).doesNotContain("dateiname", "Zahnradbahn", "Gondelrevision_Scan", "Scan", ".pdf");
        }
    }

    @Dann("findet «{word}» mit dokumente_suchen diese Treffer:")
    public void trefferMitFiltern(String benutzer, DataTable tabelle) {
        for (Map<String, String> zeile : tabelle.asMaps()) {
            JsonNode suche = suchen(benutzer, zeile.get("frage"), zeile.get("art"), zeile.get("partner"),
                    zeile.get("neueste") == null ? null : Boolean.valueOf(zeile.get("neueste")));
            String fall = zeile + ": " + antwortText;
            assertThat(suche.has("fehler")).as(fall).isFalse();
            if ("true".equals(zeile.get("neueste"))) {
                assertThat(trefferNamen(suche)).as(fall).containsExactlyElementsOf(liste(zeile.get("treffer")));
            } else {
                assertThat(trefferNamen(suche)).as(fall).containsExactlyInAnyOrderElementsOf(liste(zeile.get("treffer")));
            }
            if (zeile.get("hinweis") == null) {
                assertThat(suche.has("hinweis")).as(fall).isFalse();
            } else {
                assertThat(suche.path("hinweis").asText()).as(fall).isEqualTo(zeile.get("hinweis"));
                if (liste(zeile.get("treffer")).isEmpty()) {
                    assertThat(suche.path("gesamt").asLong()).as(fall).isZero();
                }
            }
        }
    }

    @Dann("antwortet dokumente_suchen für «{word}» mit der Art «{word}» mit dem Fehler «{}» und den aktiven Codes, darunter «{word}»")
    public void unbekannteArt(String benutzer, String art, String fehler, String code) {
        JsonNode suche = suchen(benutzer, "Gondelrevision", art, null, null);
        assertThat(suche.path("fehler").asText()).as(antwortText).isEqualTo(fehler);
        List<String> arten = new ArrayList<>();
        suche.path("arten").forEach(a -> arten.add(a.asText()));
        assertThat(arten).contains(code).doesNotContain(art);
    }

    @Dann("antwortet dokument_zeigen für «{word}» bei diesen IDs gleich mit «{}»:")
    public void gleichNichtGefunden(String benutzer, String erwartet, DataTable tabelle) {
        for (Map<String, String> zeile : tabelle.asMaps()) {
            zeigen(benutzer, zeile.get("id"));
            assertThat(antwortText).as(zeile.get("grund")).isEqualTo(erwartet);
        }
    }

    @Wenn("«{word}» im Chat das Dokument «{word}» zeigen lässt")
    public void zeigenLassen(String benutzer, String dokument) {
        zeigen(benutzer, dokument);
    }

    @Dann("zeigt die Antwort diese Werte:")
    public void werte(DataTable tabelle) {
        for (Map<String, String> zeile : tabelle.asMaps()) {
            JsonNode knoten = antwort;
            for (String teil : zeile.get("feld").split("\\.")) {
                knoten = knoten.path(teil);
            }
            assertThat(knoten.asText()).as(zeile.get("feld") + ": " + antwortText).isEqualTo(ersetzen(zeile.get("wert")));
        }
        assertThat(antwortText).doesNotContain("dateiname");
    }

    @Dann("stehen die bestätigten Metadaten von «{word}» vor dem OCR-Text")
    public void metadatenVorOcr(String dokument) {
        String metadaten = antwort.path("metadaten").asText();
        assertThat(metadaten).startsWith("Metadaten (bestätigt)")
                .contains("Belegnummer: 1100745", "Betrag: CHF 123.45", "Datum: 10.03.2071",
                        "Fälligkeit: 20.03.2071", "Partner: Bergbahn Quellwald AG");
        assertThat(antwortText.indexOf("\"metadaten\"")).isLessThan(antwortText.indexOf("\"inhalt\""));
        assertThat(antwort.path("inhalt").asText()).as(dokument).contains("1190745").doesNotContain("1100745");
    }

    @Dann("ist der Inhalt der Antwort {int} Zeichen lang")
    public void inhaltLaenge(int zeichen) {
        assertThat(antwort.path("inhalt").asText()).hasSize(zeichen);
    }

    @Dann("meldet die Antwort den Inhalt als gekürzt auf {int} Zeichen")
    public void inhaltGekuerzt(int zeichen) {
        assertThat(antwort.path("inhaltGekuerzt").asBoolean()).as(antwortText).isTrue();
        assertThat(antwort.path("inhaltZeichen").asInt()).isEqualTo(zeichen);
        assertThat(antwort.path("inhaltHinweis").asText()).contains("Dokumentinhalt gekürzt: nur der Anfang (" + zeichen
                + " Zeichen)", "Suche");
        // der Hinweis ist Systemtext: er steht ausserhalb des gerahmten Dokumentinhalts
        assertThat(antwort.path("inhalt").asText()).doesNotContain("Dokumentinhalt gekürzt");
    }

    @Dann("meldet die Antwort keine Kürzung des Inhalts")
    public void keineKuerzung() {
        assertThat(antwort.has("inhalt")).as(antwortText).isTrue();
        assertThat(antwortText).doesNotContain("inhaltGekuerzt", "inhaltZeichen", "inhaltHinweis");
    }

    @Dann("enthält die Antwort keinen Inhalt")
    public void keinInhalt() {
        assertThat(antwort.has("fehler")).as(antwortText).isFalse();
        assertThat(antwort.has("inhalt")).as(antwortText).isFalse();
    }

    @Dann("ist die Antwort ein Fehler ohne Inhalt")
    public void fehlerOhneInhalt() {
        assertThat(antwort.has("fehler")).as(antwortText).isTrue();
        assertThat(antwortText).doesNotContain("inhalt", "Nordbahn", "Revision Gondel");
    }

    // --- Zugriffsprotokoll --------------------------------------------------------------------------------------------

    @Angenommen("der Stand des Chat-Protokolls von «{word}» ist gemerkt")
    public void protokollMerken(String mandant) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement("select coalesce(max(id), 0) from "
                     + schema(mandant) + ".zugriff_protokoll");
             ResultSet zeile = abfrage.executeQuery()) {
            zeile.next();
            stand.put(mandant, zeile.getLong(1));
        }
    }

    @Dann("das Chat-Protokoll von «{word}» hat diese neuen Einträge:")
    public void protokoll(String mandant, DataTable tabelle) throws Exception {
        List<Map<String, String>> neu = new ArrayList<>();
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement("select benutzer, rolle, aktion, "
                     + "cast(dokument_id as text) as dokument, host(ip) as ip, cast(details as text) as details from "
                     + schema(mandant) + ".zugriff_protokoll where id > ? order by id")) {
            abfrage.setLong(1, stand.get(mandant));
            try (ResultSet zeile = abfrage.executeQuery()) {
                while (zeile.next()) {
                    Map<String, String> eintrag = new HashMap<>();
                    for (String spalte : List.of("benutzer", "rolle", "aktion", "dokument", "ip", "details")) {
                        eintrag.put(spalte, zeile.getString(spalte));
                    }
                    neu.add(eintrag);
                }
            }
        }
        List<Map<String, String>> erwartet = tabelle.asMaps();
        assertThat(neu).hasSize(erwartet.size());
        for (int i = 0; i < erwartet.size(); i++) {
            Map<String, String> e = erwartet.get(i);
            Map<String, String> ist = neu.get(i);
            String fall = "Eintrag " + (i + 1) + ": " + ist;
            assertThat(ist.get("benutzer")).as(fall).isEqualTo(Testanmeldung.sub(e.get("benutzer")));
            assertThat(ist.get("rolle")).as(fall).isEqualTo(e.get("rolle"));
            assertThat(ist.get("aktion")).as(fall).isEqualTo(e.get("aktion"));
            assertThat(ist.get("dokument")).as(fall).isEqualTo(e.get("dokument") == null ? null
                    : dokumentId(e.get("dokument")));
            if (e.containsKey("ip")) {
                assertThat(ist.get("ip")).as(fall).isEqualTo(e.get("ip"));
            }
            JsonNode details = JSON.readTree(ist.get("details"));
            details.fieldNames().forEachRemaining(n -> assertThat(DETAILS).as(fall).contains(n));
            for (String feld : DETAILS) {
                String wert = details.has(feld) ? details.get(feld).asText() : null;
                assertThat(wert).as(fall + " " + feld).isEqualTo(e.get(feld));
            }
        }
    }

    // --- Finanzwerkzeuge (Aufgabe 7.1, Teil b) -------------------------------------------------------------------------------

    @Angenommen("im Mandanten «{word}» liegen diese Finanzbelege:")
    public void finanzbelegeAnlegen(String mandant, DataTable tabelle) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection()) {
            // Der Test-Seed von vhf-gsk kennt keine Finanzarten; fehlende Arten samt Gruppe finanz nachlegen.
            for (Map<String, String> zeile : tabelle.asMaps()) {
                String art = zeile.get("art");
                if (art != null && !art.isBlank()) {
                    try (PreparedStatement neu = verbindung.prepareStatement("insert into " + schema(mandant)
                            + ".dokumentart (code, name, vertraulichkeit, gesetzliche_pflicht, aktiv, gruppen) "
                            + "values (?, ?, 'NORMAL', false, true, array['finanz']) on conflict do nothing")) {
                        neu.setString(1, art);
                        neu.setString(2, art);
                        if (neu.executeUpdate() > 0) {
                            angelegteArten.computeIfAbsent(mandant, m -> new ArrayList<>()).add(art);
                        }
                    }
                }
            }
            for (Map<String, String> zeile : tabelle.asMaps()) {
                Map<String, String> werte = new HashMap<>();
                zeile.forEach((k, v) -> {
                    if (v != null) {
                        werte.put(k, v);
                    }
                });
                werte.putIfAbsent("titel", "Beleg " + werte.get("name"));
                werte.putIfAbsent("erfasser", "inhaber-" + mandant);
                dokumentEinfuegen(verbindung, mandant, werte);
            }
        }
    }

    @Angenommen("im Mandanten «{word}» sind alle Arten der Gruppe finanz inaktiv")
    public void finanzartenInaktiv(String mandant) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement lesen = verbindung.prepareStatement("select code from " + schema(mandant)
                     + ".dokumentart where aktiv and 'finanz' = any(gruppen)")) {
            List<String> codes = new ArrayList<>();
            try (ResultSet zeilen = lesen.executeQuery()) {
                while (zeilen.next()) {
                    codes.add(zeilen.getString(1));
                }
            }
            deaktivierteArten.put(mandant, codes);
            ausfuehren(verbindung, "update " + schema(mandant) + ".dokumentart set aktiv = false where code = any(?)",
                    (Object) verbindung.createArrayOf("text", codes.toArray()));
        }
    }

    private void artenWiederAktivieren() {
        assertAll("Dokumentarten aktivieren", deaktivierteArten.entrySet().stream().<Executable>map(e -> () -> {
            try (Connection verbindung = datenbank.get().getConnection()) {
                ausfuehren(verbindung, "update " + schema(e.getKey()) + ".dokumentart set aktiv = true "
                        + "where code = any(?)", (Object) verbindung.createArrayOf("text", e.getValue().toArray()));
            }
        }));
        deaktivierteArten.clear();
    }

    @Wenn("«{word}» im Chat die Kennzahl «{word}» von «{word}» bis «{word}» nach «{word}» auf Basis «{word}» abfragt")
    public void kennzahlAbfragen(String benutzer, String messgroesse, String von, String bis, String gruppierung,
                                 String basis) {
        String id = kontext(benutzer);
        letzteMessgroesse = messgroesse;
        letztesVon = von;
        letztesBis = bis;
        lesen(imFremdenThread(() -> werkzeuge.kennzahl(id, messgroesse, von, bis, gruppierung, basis)));
    }

    @Wenn("«{word}» im Chat die offenen Posten zum Stichtag «{word}» für «{word}» abfragt")
    public void offenePostenAbfragen(String benutzer, String stichtag, String richtung) {
        String id = kontext(benutzer);
        lesen(imFremdenThread(() -> werkzeuge.offenePosten(id, stichtag, richtung)));
    }

    @Dann("lauten die Zeilen der Kennzahl der Reihe nach:")
    public void kennzahlZeilen(DataTable tabelle) {
        List<Map<String, String>> erwartet = tabelle.asMaps();
        JsonNode zeilen = antwort.path("zeilen");
        assertThat(zeilen.size()).as(antwortText).isEqualTo(erwartet.size());
        for (int i = 0; i < erwartet.size(); i++) {
            String fall = "Zeile " + (i + 1) + ": " + zeilen.get(i);
            assertThat(zeilen.get(i).path("gruppe").asText()).as(fall).isEqualTo(erwartet.get(i).get("gruppe"));
            assertThat(zeilen.get(i).path("betrag").asText()).as(fall).isEqualTo(erwartet.get(i).get("betrag"));
            assertThat(zeilen.get(i).path("anzahl").asInt()).as(fall)
                    .isEqualTo(Integer.parseInt(erwartet.get(i).get("anzahl")));
        }
    }

    @Dann("ist die Summe der Kennzahl «{}» bei {int} Belegen und der Datenstand lautet «{}»")
    public void kennzahlSumme(String summe, int belege, String basis) {
        assertThat(antwort.path("summe").asText()).as(antwortText).isEqualTo(summe);
        assertThat(antwort.path("datenstand").path("anzahl").asInt()).as(antwortText).isEqualTo(belege);
        assertThat(antwort.path("datenstand").path("basis").asText()).as(antwortText).isEqualTo(basis);
        assertThat(antwort.path("datenstand").path("zeitpunkt").asText()).matches("\\d{2}\\.\\d{2}\\.\\d{4} \\d{2}:\\d{2}");
    }

    @Dann("die Kennzahl nennt {int} ausgeschlossene Fremdwährungsbelege und die Belege «{}»")
    public void kennzahlBelege(int fremd, String namenText) {
        assertThat(antwort.path("fremdwaehrungAusgeschlossen").asInt()).as(antwortText).isEqualTo(fremd);
        Set<String> ids = new HashSet<>();
        antwort.path("belegIds").forEach(n -> ids.add(n.asText()));
        Set<String> erwartet = new HashSet<>();
        liste(namenText).forEach(n -> erwartet.add(dokumente.get(n).id().toString()));
        assertThat(ids).as(antwortText).isEqualTo(erwartet);
    }

    @Dann("hat die Antwort den Hinweis «{}»")
    public void antwortHinweis(String hinweis) {
        List<String> hinweise = new ArrayList<>();
        antwort.path("hinweise").forEach(n -> hinweise.add(n.asText()));
        assertThat(hinweise).as(antwortText).contains(hinweis);
    }

    @Dann("hat die Antwort den Hinweis «{}» nicht")
    public void antwortOhneHinweis(String hinweis) {
        List<String> hinweise = new ArrayList<>();
        antwort.path("hinweise").forEach(n -> hinweise.add(n.asText()));
        assertThat(hinweise).as(antwortText).doesNotContain(hinweis);
    }

    @Dann("hat die Antwort keine Summe, keine Zeilen und keine Belege")
    public void antwortOhneZahlen() {
        assertThat(antwort.has("summe")).as(antwortText).isFalse();
        assertThat(antwort.path("zeilen").size()).as(antwortText).isZero();
        assertThat(antwort.path("belegIds").size()).as(antwortText).isZero();
        assertThat(antwort.has("datenstand")).as(antwortText).isFalse();
    }

    @Dann("entspricht die Summe der Kennzahl der direkt in SQL gerechneten Summe der Arten «{}» im Mandanten «{word}»")
    public void kennzahlGegenSql(String arten, String mandant) throws SQLException {
        String richtung = "EINNAHMEN".equals(letzteMessgroesse) ? "EINNAHME" : "AUSGABE";
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement("select coalesce(sum(f.betrag), 0), count(*) from "
                     + schema(mandant) + ".dokument_finanz f, " + schema(mandant) + ".dokument d where d.id = f.dokument_id "
                     + "and d.art = any(?) and f.richtung = ? and f.waehrung = 'CHF' and d.status = 'ARCHIVIERT' "
                     + "and d.bestaetigt is not null and d.datum between ? and ?")) {
            abfrage.setArray(1, verbindung.createArrayOf("text", liste(arten).toArray()));
            abfrage.setString(2, richtung);
            abfrage.setObject(3, LocalDate.parse(letztesVon), Types.DATE);
            abfrage.setObject(4, LocalDate.parse(letztesBis), Types.DATE);
            try (ResultSet zeile = abfrage.executeQuery()) {
                zeile.next();
                String erwartet = ch.urinet.archiv.ki.domain.Werteformat.chf(zeile.getBigDecimal(1));
                assertThat(antwort.path("summe").asText()).as(antwortText).isEqualTo(erwartet);
                assertThat(antwort.path("datenstand").path("anzahl").asLong()).as(antwortText).isEqualTo(zeile.getLong(2));
            }
        }
    }

    @Dann("lauten die offenen Posten der Reihe nach:")
    public void offenePostenReihenfolge(DataTable tabelle) {
        List<Map<String, String>> erwartet = tabelle.asMaps();
        JsonNode liste = antwort.path("posten");
        assertThat(liste.size()).as(antwortText).isEqualTo(erwartet.size());
        for (int i = 0; i < erwartet.size(); i++) {
            Map<String, String> e = erwartet.get(i);
            JsonNode p = liste.get(i);
            String fall = "Posten " + (i + 1) + ": " + p;
            assertThat(p.path("id").asText()).as(fall).isEqualTo(dokumente.get(e.get("dokument")).id().toString());
            assertThat(p.path("belegnummer").asText()).as(fall).isEqualTo(e.get("belegnummer"));
            assertThat(p.path("partner").asText()).as(fall).isEqualTo(e.get("partner"));
            assertThat(p.path("betrag").asText()).as(fall).isEqualTo(e.get("betrag"));
            assertThat(p.path("faelligkeit").asText()).as(fall).isEqualTo(e.get("faelligkeit"));
            assertThat(p.path("ueberfaellig").asBoolean()).as(fall).isEqualTo("ja".equals(e.get("ueberfaellig")));
            assertThat(p.path("zahlstatus").asText()).as(fall).isEqualTo(e.get("zahlstatus"));
        }
    }

    @Dann("die offenen Posten haben die Gesamtzahl {int} und das Fenster von «{}» bis «{}»")
    public void offenePostenGesamt(int gesamt, String von, String bis) {
        assertThat(antwort.path("gesamt").asInt()).as(antwortText).isEqualTo(gesamt);
        assertThat(antwort.path("datenstand").path("anzahl").asInt()).as(antwortText).isEqualTo(gesamt);
        assertThat(antwort.path("fenster").path("von").asText()).as(antwortText).isEqualTo(von);
        assertThat(antwort.path("fenster").path("bis").asText()).as(antwortText).isEqualTo(bis);
    }

    @Dann("enthält die Antwort {int} offene Posten bei der Gesamtzahl {int}")
    public void offenePostenBegrenzt(int anzahl, int gesamt) {
        assertThat(antwort.path("posten").size()).as(antwortText).isEqualTo(anzahl);
        assertThat(antwort.path("gesamt").asInt()).as(antwortText).isEqualTo(gesamt);
    }

    @Dann("bietet das Archiv «{word}» diese Werkzeuge an: «{}»")
    public void werkzeugeAngeboten(String benutzer, String namen) {
        String id = kontext(benutzer);
        WerkzeugKontext kontext = register.finden(id).orElseThrow();
        assertThat(imFremdenThread(() -> String.join(",", auswahl.angeboten(kontext))))
                .isEqualTo(namen + ",wissen_index,wissen_seite_zeigen");
    }

    @Dann("antwortet kennzahl und offene_posten für «{word}» mit «{}»")
    public void finanzwerkzeugeAbgelehnt(String benutzer, String erwartet) {
        String id = kontext(benutzer);
        assertThat(imFremdenThread(() -> werkzeuge.kennzahl(id, "EINNAHMEN", "2075-01-01", "2075-12-31", null, null)))
                .isEqualTo(erwartet);
        assertThat(imFremdenThread(() -> werkzeuge.offenePosten(id, "2075-07-01", null))).isEqualTo(erwartet);
    }

    // --- Hilfen -------------------------------------------------------------------------------------------------------

    private String dokumentId(String name) {
        return switch (name) {
            case "{unbekannt}" -> unbekannt.toString();
            case "{ungültig}" -> "keine-uuid";
            default -> dokumente.get(name).id().toString();
        };
    }

    private String ersetzen(String wert) {
        Matcher m = PLATZHALTER.matcher(wert);
        StringBuilder text = new StringBuilder();
        while (m.find()) {
            m.appendReplacement(text, dokumente.get(m.group(1)).id().toString());
        }
        m.appendTail(text);
        return text.toString();
    }

    private List<String> trefferNamen(JsonNode suche) {
        List<String> liste = new ArrayList<>();
        for (JsonNode t : suche.path("treffer")) {
            assertThat(t.path("link").asText()).isEqualTo("/dokument/" + t.path("id").asText());
            liste.add(namen.getOrDefault(UUID.fromString(t.path("id").asText()), "fremd:" + t.path("id").asText()));
        }
        return liste;
    }

    private static List<String> liste(String text) {
        return text == null || text.isBlank() ? List.of()
                : Arrays.stream(text.split(",")).map(String::strip).toList();
    }

    private static LocalDate datum(String text) {
        return text == null ? null : LocalDate.parse(text);
    }

    private static String schema(String mandant) {
        return new MandantCode(mandant).schema();
    }

    private static void ausfuehren(Connection verbindung, String sql, Object... werte) throws SQLException {
        try (PreparedStatement befehl = verbindung.prepareStatement(sql)) {
            for (int i = 0; i < werte.length; i++) {
                Object wert = werte[i];
                switch (wert) {
                    case null -> befehl.setNull(i + 1, Types.NULL);
                    case LocalDate d -> befehl.setObject(i + 1, d, Types.DATE);
                    case OffsetDateTime o -> befehl.setObject(i + 1, o, Types.TIMESTAMP_WITH_TIMEZONE);
                    case UUID u -> befehl.setObject(i + 1, u, Types.OTHER);
                    default -> befehl.setObject(i + 1, wert);
                }
            }
            befehl.executeUpdate();
        }
    }

    private void beziehungenLoeschen(String mandant, List<UUID> ids) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection()) {
            verbindung.setAutoCommit(false);
            try (var befehl = verbindung.createStatement()) {
                befehl.execute("set local session_replication_role = replica");
                try (PreparedStatement loeschen = verbindung.prepareStatement("delete from " + schema(mandant)
                        + ".dokument_beziehung where von_id = any (?) or zu_id = any (?)")) {
                    loeschen.setArray(1, verbindung.createArrayOf("uuid", ids.toArray()));
                    loeschen.setArray(2, verbindung.createArrayOf("uuid", ids.toArray()));
                    loeschen.executeUpdate();
                }
                verbindung.commit();
            } catch (SQLException e) {
                verbindung.rollback();
                throw e;
            } finally {
                verbindung.setAutoCommit(true);
            }
        }
    }
}
