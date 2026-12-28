package ch.urinet.archiv.dokument;

import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.ablage.domain.AbgelegteDatei;
import ch.urinet.archiv.ablage.domain.Ablageort;
import ch.urinet.archiv.ablage.domain.DateiRolle;
import ch.urinet.archiv.ablage.domain.DateiSchluessel;
import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.mandant.application.MandantBucket;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.ProblemDetails;
import ch.urinet.archiv.verarbeitung.AuftragTestHilfe;
import ch.urinet.archiv.verarbeitung.VerarbeitungTestHilfe;
import ch.urinet.archiv.verarbeitung.VerarbeitungTestHilfe.Quelle;
import ch.urinet.archiv.verarbeitung.application.EmbeddingSpeichern;
import io.agroal.api.AgroalDataSource;
import io.cucumber.java.After;
import io.cucumber.java.de.Angenommen;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Wenn;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.junit.jupiter.api.function.Executable;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.ObjectLockRetentionMode;
import software.amazon.awssdk.services.s3.model.ObjectVersion;
import software.amazon.awssdk.services.s3.model.S3Exception;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertAll;

/**
 * Schritte zu Aufgabe 3.4 (Req 2.13, 2.15, 2.16, 2.22, 5.9, 6.3, 6.4, 6.6–6.8, 6.13, 8.2, 8.3, 8.5, 8.8–8.10, 9.8)
 * und 3.5 (Req 2.12, 2.14, 2.23, 9.7, 10.1, 10.4, 10.6): Bestätigen, Verwerfen, Wiederholen und Ändern über die
 * REST-Schnittstelle und {@code ARCHIVIEREN} über den Worker. Dokumente
 * liegen wie nach der Verarbeitung mit Original und PDF/A unter {@code eingang/}; nur synthetische Inhalte (Req 16.15).
 */
public class BestaetigenSchritte {

    private static final ZoneId ZUERICH = ZoneId.of("Europe/Zurich");
    private static final String PDF = "application/pdf";

    private record Ort(String mandant, UUID id) {
    }

    @Inject
    Instance<AgroalDataSource> datenbank;

    @Inject
    AuftragTestHilfe auftraege;

    @Inject
    VerarbeitungTestHilfe verarbeitung;

    @Inject
    AblagePort ablage;

    @Inject
    MandantBucket buckets;

    @Inject
    S3Client s3;

    @ConfigProperty(name = "archiv.ablage.bucket-praefix")
    String bucketPraefix;

    // nur über Compose Dev Services gesetzt; als Pflichtwert bräche er die Starttests ohne Dev Services (prod)
    @ConfigProperty(name = "archiv.entwicklung.mailpit-port")
    Optional<Integer> mailpitPort;

    private final Map<String, Ort> dokumente = new LinkedHashMap<>();
    private final Map<String, Ort> kontakte = new LinkedHashMap<>();
    private final Map<UUID, String> echtePruefsumme = new HashMap<>();
    private final Map<String, Instant> gemerkteSperren = new HashMap<>();
    private final Map<String, String> urspruenglicheGeschaeftsjahresenden = new HashMap<>();
    private final Map<UUID, byte[]> vorschauen = new HashMap<>();
    private final Map<UUID, Integer> geaenderteEingangsjahre = new HashMap<>();
    private Response antwort;
    private long laufenderEmbeddingAuftrag;

    @After
    public void aufraeumen() {
        Map<String, List<UUID>> jeMandant = new HashMap<>();
        dokumente.values().forEach(o -> jeMandant.computeIfAbsent(o.mandant(), m -> new ArrayList<>()).add(o.id()));
        assertAll("Bestätigung zurücksetzen",
                () -> assertAll("Geschäftsjahresenden zurücksetzen",
                        urspruenglicheGeschaeftsjahresenden.entrySet().stream().<Executable>map(e -> () ->
                                ausfuehren("update public.mandant set geschaeftsjahr_ende = ? where code = ?",
                                        e.getValue(), e.getKey()))),
                () -> assertAll("Aufträge und Eingänge entfernen", dokumente.values().stream().<Executable>map(ort -> () ->
                        assertAll("Dokument zurücksetzen",
                                () -> auftraege.ausfuehren(
                                        "delete from public.auftrag where nutzlast ->> 'dokumentId' = '" + ort.id() + "'"),
                                () -> {
                                    if (!"ARCHIVIERT".equals(spalte(ort, "status"))) {
                                        ablage.loeschenEingang(new MandantCode(ort.mandant()),
                                                VerarbeitungTestHilfe.JAHR, ort.id());
                                    }
                                }))),
                () -> assertAll("Dokumente entfernen", jeMandant.entrySet().stream().<Executable>map(eintrag -> () ->
                        assertAll("Mandant zurücksetzen",
                                () -> assertAll("Seitenvermerke entfernen",
                                        eintrag.getValue().stream().<Executable>map(id -> () ->
                                                ausfuehren("delete from " + schema(eintrag.getKey())
                                                        + ".dokument_seite_vermerk where dokument_id = ?", id))),
                                () -> Testdokumente.loeschen(datenbank.get(), eintrag.getKey(), eintrag.getValue())))),
                () -> assertAll("Vorschauen entfernen", dokumente.values().stream().<Executable>map(ort -> () -> {
                    if (vorschauen.containsKey(ort.id())) {
                        ablage.abgeleiteteBereinigen(new MandantCode(ort.mandant()), VerarbeitungTestHilfe.JAHR,
                                ort.id(), List.of());
                    }
                })),
                () -> assertAll("Umgelegte Eingänge entfernen", dokumente.values().stream()
                        .filter(ort -> geaenderteEingangsjahre.containsKey(ort.id())).<Executable>map(ort -> () -> {
                            ablage.loeschenEingang(new MandantCode(ort.mandant()), VerarbeitungTestHilfe.JAHR, ort.id());
                            ablage.loeschenEingang(new MandantCode(ort.mandant()),
                                    geaenderteEingangsjahre.get(ort.id()), ort.id());
                        })),
                () -> assertAll("Kontakte entfernen", kontakte.values().stream().<Executable>map(kontakt -> () ->
                        auftraege.ausfuehren("delete from " + schema(kontakt.mandant())
                                + ".kontakt where id = '" + kontakt.id() + "'"))));
        dokumente.clear();
        kontakte.clear();
        echtePruefsumme.clear();
        gemerkteSperren.clear();
        vorschauen.clear();
        geaenderteEingangsjahre.clear();
        urspruenglicheGeschaeftsjahresenden.clear();
    }

    @Angenommen("die Archivierung ist bereit")
    public void bereit() throws SQLException {
        auftraege.vorbereiten();
        auftraege.ausfuehren("delete from public.auftrag where typ in ('ARCHIVIEREN', 'VERARBEITEN', 'KI_VORSCHLAG', "
                + "'EMBEDDING', 'EMBEDDING_ALLE')");
        for (String mandant : List.of("urinet", "vhf-gsk")) {
            buckets.einrichten(bucket(mandant));
        }
    }

    @Angenommen("im Mandanten «{word}» liegt das Dokument «{word}» im Status «{word}», erfasst von «{word}»")
    public void dokument(String mandant, String name, String status, String erfasser) throws Exception {
        UUID id = mitOriginal(mandant, name, status, erfasser);
        AbgelegteDatei pdfa = ablage.ablegenEingang(new MandantCode(mandant),
                DateiSchluessel.pdfa(VerarbeitungTestHilfe.JAHR, id), new ByteArrayInputStream(inhalt("PDF/A")),
                inhalt("PDF/A").length);
        ausfuehren("update " + schema(mandant) + ".dokument set sha256_pdfa = ?, s3_pdfa = ?, s3_version_pdfa = ?, "
                + "seiten = 1 where id = ?", pdfa.sha256(), VerarbeitungTestHilfe.pdfaSchluessel(id), pdfa.versionId(), id);
    }

    @Angenommen("das Dokument «{word}» ging am {string} ein")
    public void eingangSetzen(String name, String zeitpunkt) throws SQLException {
        Ort ort = ort(name);
        ausfuehren("update " + schema(ort.mandant()) + ".dokument set eingang = ? where id = ?",
                Timestamp.from(Instant.parse(zeitpunkt)), ort.id());
    }

    @Angenommen("die Eingangsdateien von «{word}» liegen im Eingangsjahr {int}")
    public void eingangsdateienUmlegen(String name, int jahr) throws SQLException {
        Ort ort = ort(name);
        MandantCode mandant = new MandantCode(ort.mandant());
        geaenderteEingangsjahre.put(ort.id(), jahr);
        Map<String, Object> original = zeile("select s3_schluessel, s3_version from " + schema(ort.mandant())
                + ".dokument_datei where dokument_id = ? and rolle = 'ORIGINAL' and nr = 1", ort.id());
        Map<String, Object> pdfa = zeile("select s3_pdfa, s3_version_pdfa from " + schema(ort.mandant())
                + ".dokument where id = ?", ort.id());
        AbgelegteDatei neuesOriginal = kopieren(mandant, (String) original.get("s3_schluessel"),
                (String) original.get("s3_version"), DateiSchluessel.original(jahr, ort.id(), 1, "pdf"));
        AbgelegteDatei neuesPdfa = kopieren(mandant, (String) pdfa.get("s3_pdfa"),
                (String) pdfa.get("s3_version_pdfa"), DateiSchluessel.pdfa(jahr, ort.id()));
        ausfuehren("update " + schema(ort.mandant())
                        + ".dokument_datei set s3_schluessel = ?, s3_version = ? "
                        + "where dokument_id = ? and rolle = 'ORIGINAL' and nr = 1",
                DateiSchluessel.original(jahr, ort.id(), 1, "pdf").pfad(Ablageort.EINGANG),
                neuesOriginal.versionId(), ort.id());
        ausfuehren("update " + schema(ort.mandant()) + ".dokument set s3_pdfa = ?, s3_version_pdfa = ? where id = ?",
                DateiSchluessel.pdfa(jahr, ort.id()).pfad(Ablageort.EINGANG), neuesPdfa.versionId(), ort.id());
    }

    private AbgelegteDatei kopieren(MandantCode mandant, String schluessel, String version,
                                    DateiSchluessel ziel) {
        byte[] daten = s3.getObjectAsBytes(b -> b.bucket(bucket(mandant.wert())).key(schluessel).versionId(version))
                .asByteArray();
        return ablage.ablegenEingang(mandant, ziel, new ByteArrayInputStream(daten), daten.length);
    }

    @Angenommen("das Geschäftsjahresende von «{word}» ist für das Szenario {string}")
    public void geschaeftsjahresendeSetzen(String mandant, String ende) throws SQLException {
        if (!urspruenglicheGeschaeftsjahresenden.containsKey(mandant)) {
            urspruenglicheGeschaeftsjahresenden.put(mandant,
                    (String) zeile("select geschaeftsjahr_ende from public.mandant where code = ?", mandant)
                            .get("geschaeftsjahr_ende"));
        }
        ausfuehren("update public.mandant set geschaeftsjahr_ende = ? where code = ?", ende, mandant);
    }

    @Angenommen("das Geschäftsjahresende von «{word}» ist {string}")
    public void geschaeftsjahresendePruefen(String mandant, String ende) throws SQLException {
        assertThat(zeile("select geschaeftsjahr_ende from public.mandant where code = ?", mandant)
                .get("geschaeftsjahr_ende")).isEqualTo(ende);
    }

    @Angenommen("das Dokument «{word}» hat eine bestätigte synthetische Steuermarkierung für {int}")
    public void steuermarkierungAnlegen(String name, int jahr) throws SQLException {
        Ort ort = ort(name);
        UUID id = UUID.randomUUID();
        String schema = schema(ort.mandant());
        ausfuehren("insert into " + schema + ".steuer_markierung (id, dokument_id, erstellt_von, erstellt_am) "
                + "values (?, ?, 'probe', clock_timestamp())", id, ort.id());
        ausfuehren("insert into " + schema + ".steuer_markierung_version "
                + "(markierung_id, version, steuerjahr, kategorie_code, kategorie_name, kategorie_bereich, "
                + "status, betrag_uebernommen, waehrung, betrag_quelle, teilbetrag, konfigurationsversion, "
                + "geaendert_von, zeit_utc) values (?, 1, ?, 'PROBE', 'Probe', 'PRIVAT', 'BESTAETIGT', "
                + "12.00, 'CHF', 'DOKUMENT', false, 'synthetic-v1', 'probe', clock_timestamp())", id, jahr);
    }

    @Dann("bleibt die bestätigte Steuermarkierung von «{word}» unverändert im Jahr {int}")
    public void steuermarkierungPruefen(String name, int jahr) throws SQLException {
        Ort ort = ort(name);
        Map<String, Object> zeile = zeile("select count(*) as anzahl, min(v.steuerjahr) as jahr, "
                + "min(v.status) as status from " + schema(ort.mandant()) + ".steuer_markierung m join "
                + schema(ort.mandant()) + ".steuer_markierung_version v on v.markierung_id = m.id "
                + "where m.dokument_id = ?", ort.id());
        assertThat(((Number) zeile.get("anzahl")).intValue()).isEqualTo(1);
        assertThat(((Number) zeile.get("jahr")).intValue()).isEqualTo(jahr);
        assertThat(zeile.get("status")).isEqualTo("BESTAETIGT");
    }

    @Angenommen("das Belegdatum von «{word}» ist nachträglich auf {string} gesetzt")
    public void belegdatumSetzen(String name, String datum) throws SQLException {
        Ort ort = ort(name);
        ausfuehren("update " + schema(ort.mandant()) + ".dokument set datum = ? where id = ?",
                Date.valueOf(datum), ort.id());
    }

    @Angenommen("im Mandanten «{word}» liegt das Dokument «{word}» ohne PDF\\/A im Eingangskorb, erfasst von «{word}»")
    public void ohnePdfa(String mandant, String name, String erfasser) throws Exception {
        UUID id = mitOriginal(mandant, name, "EINGANGSKORB", erfasser);
        ausfuehren("update " + schema(mandant) + ".dokument set pdfa_fehlt = true, "
                + "fehler = 'Keine PDF/A-Fassung möglich' where id = ?", id);
    }

    /** Bestätigte Art mit Vertraulichkeit NORMAL: sichtbar für jede Rolle des Mandanten (A2), auch im Eingangskorb. */
    @Angenommen("das Dokument «{word}» ist für alle Rollen sichtbar")
    public void sichtbar(String name) throws SQLException {
        Ort ort = ort(name);
        ausfuehren("update " + schema(ort.mandant()) + ".dokument set art = 'KORRESPONDENZ', vertraulichkeit = 'NORMAL', "
                + "bestaetigt = now(), bestaetigt_von = 'probe' where id = ?", ort.id());
    }

    @Angenommen("das Dokument «{word}» hat die bestätigte Vertraulichkeit «{word}» für «{word}»")
    public void vertraulichkeitFuer(String name, String vertraulichkeit, String person) throws SQLException {
        assertThat(vertraulichkeit).isIn("INTERN", "PERSONAL");
        Ort ort = ort(name);
        ausfuehren("update " + schema(ort.mandant()) + ".dokument set art = 'KORRESPONDENZ', vertraulichkeit = ?, "
                        + "bestaetigt = now(), bestaetigt_von = 'probe', person_benutzer = ? where id = ?",
                vertraulichkeit, person.equals("niemand") ? null : Testanmeldung.sub(person), ort.id());
    }

    @Angenommen("im Mandanten «{word}» gibt es den Kontakt «{word}»")
    public void kontakt(String mandant, String name) throws SQLException {
        UUID id = UUID.randomUUID();
        ausfuehren("insert into " + schema(mandant) + ".kontakt (id, typ, name, name_normalisiert, quelle) "
                + "values (?, 'ORGANISATION', ?, ?, 'TEST')", id, name, name.toLowerCase());
        kontakte.put(name, new Ort(mandant, id));
    }

    @Angenommen("im Mandanten «{word}» gibt es den Kontakt «{word}» mit einem Namen von {int} Zeichen")
    public void kontaktMitLangemNamen(String mandant, String name, int laenge) throws SQLException {
        kontakt(mandant, name);
        String langerName = "x".repeat(laenge);
        ausfuehren("update " + schema(mandant) + ".kontakt set name = ?, name_normalisiert = ? where id = ?",
                langerName, langerName, kontakte.get(name).id());
    }

    @Dann("hat das Dokument «{word}» den Kontakt «{word}» mit einem Namen von {int} Zeichen")
    public void dokumentHatKontaktMitLangemNamen(String name, String kontakt, int laenge) throws SQLException {
        Ort ort = ort(name);
        assertThat(spalte(ort, "partner_id")).isEqualTo(kontakte.get(kontakt).id());
        assertThat(spalte(ort, "partner_name")).isEqualTo("x".repeat(laenge));
    }

    @Angenommen("das Dokument «{word}» hat die Art «{word}», die Belegnummer «{word}» und den Partner «{word}»")
    public void beleg(String name, String art, String belegnummer, String partner) throws SQLException {
        Ort ort = ort(name);
        String schema = schema(ort.mandant());
        ausfuehren("update " + schema + ".dokument set art = ?, partner_id = ?, partner_name = ? where id = ?", art,
                kontakte.get(partner).id(), partner, ort.id());
        ausfuehren("insert into " + schema + ".dokument_finanz (dokument_id, belegnummer) values (?, ?)", ort.id(),
                belegnummer);
    }

    @Angenommen("die Belegnummer «{word}» der Art «{word}» gehört dem Dokument «{word}»")
    public void belegnummerEigen(String belegnummer, String art, String name) throws SQLException {
        Ort ort = ort(name);
        ausfuehren("insert into " + schema(ort.mandant()) + ".belegnummer_eigen (art, belegnummer, dokument_id) "
                + "values (?, ?, ?)", art, belegnummer, ort.id());
    }

    @Angenommen("das Dokument «{word}» hat den KI-Vorschlag {string} mit den Sicherheiten {string}")
    public void vorschlag(String name, String vorschlag, String sicherheit) throws SQLException {
        Ort ort = ort(name);
        ausfuehren("update " + schema(ort.mandant()) + ".dokument set ki_vorschlag = cast(? as jsonb), "
                + "ki_sicherheit = cast(? as jsonb) where id = ?", vorschlag, sicherheit, ort.id());
    }

    @Angenommen("das Dokument «{word}» hat den Fehlertext {string}")
    public void fehlertext(String name, String fehler) throws SQLException {
        Ort ort = ort(name);
        ausfuehren("update " + schema(ort.mandant()) + ".dokument set fehler = ? where id = ?", fehler, ort.id());
    }

    @Angenommen("das Dokument «{word}» hat den Dateinamen «{}»")
    public void dateiname(String name, String dateiname) throws SQLException {
        Ort ort = ort(name);
        ausfuehren("update " + schema(ort.mandant()) + ".dokument set dateiname = ? where id = ?",
                UploadSchritte.name(dateiname), ort.id());
    }

    /** Zeile in {@code dokument_finanz} bzw. {@code dokument_vertrag}; Spaltennamen wie in der Tabelle. */
    @Angenommen("das Dokument «{word}» hat in {word} gespeichert:")
    public void gespeichert(String name, String tabelle, Map<String, String> werte) throws SQLException {
        assertThat(tabelle).isIn("dokument_finanz", "dokument_vertrag");
        Ort ort = ort(name);
        List<String> spalten = new ArrayList<>(List.of("dokument_id"));
        List<Object> parameter = new ArrayList<>(List.of(ort.id()));
        werte.forEach((spalte, wert) -> {
            spalten.add(spalte);
            parameter.add(spalte.equals("betrag") ? new BigDecimal(wert)
                    : wert.matches("\\d{4}-\\d{2}-\\d{2}") ? Date.valueOf(LocalDate.parse(wert)) : wert);
        });
        ausfuehren("insert into " + schema(ort.mandant()) + "." + tabelle + " (" + String.join(", ", spalten)
                + ") values (" + String.join(", ", Collections.nCopies(spalten.size(), "?")) + ")",
                parameter.toArray());
    }

    @Angenommen("für das Dokument «{word}» liegt ein Vorschaubild der Seite {int}")
    public void vorschaubild(String name, int seite) throws Exception {
        Ort ort = ort(name);
        byte[] bild = ("\u0089PNG synthetisch " + UUID.randomUUID()).getBytes(StandardCharsets.ISO_8859_1);
        Path datei = Files.createTempFile("vorschau-", ".png");
        try {
            Files.write(datei, bild);
            ablage.ablegenVorschau(new MandantCode(ort.mandant()), ort.id(), seite, datei);
        } finally {
            Files.deleteIfExists(datei);
        }
        vorschauen.put(ort.id(), bild);
    }

    @Angenommen("für das Dokument «{word}» ist Seite {int} wegen geringer Auflösung markiert")
    public void scanvermerk(String name, int seite) throws SQLException {
        Ort ort = ort(name);
        ausfuehren("insert into " + schema(ort.mandant())
                + ".dokument_seite_vermerk (dokument_id, seite, grund, wert) values (?, ?, 'AUFLOESUNG', 150)",
                ort.id(), seite);
    }

    @Dann("zeigt der Eingangskorb beim Dokument «{word}» den Scanvermerk für Seite {int}")
    public void scanvermerkImEingangskorb(String name, int seite) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        String pfad = "eintraege.find { it.id == '" + ort(name).id() + "' }.seitenvermerke";
        assertThat(antwort.jsonPath().<Integer>getList(pfad + ".seite")).containsExactly(seite);
        assertThat(antwort.jsonPath().<String>getList(pfad + ".grund")).containsExactly("AUFLOESUNG");
    }

    @Angenommen("die gespeicherte Prüfsumme des Originals von «{word}» ist verfälscht")
    public void verfaelschen(String name) throws Exception {
        Ort ort = ort(name);
        echtePruefsumme.put(ort.id(), (String) zeile("select sha256 from " + schema(ort.mandant())
                + ".dokument_datei where dokument_id = ? and rolle = 'ORIGINAL'", ort.id()).get("sha256"));
        ausfuehren("update " + schema(ort.mandant()) + ".dokument_datei set sha256 = ? where dokument_id = ? "
                + "and rolle = 'ORIGINAL'", VerarbeitungTestHilfe.sha256(inhalt("falsch")), ort.id());
    }

    @Angenommen("die gespeicherte Prüfsumme des Originals von «{word}» ist wieder richtig")
    public void berichtigen(String name) throws SQLException {
        Ort ort = ort(name);
        ausfuehren("update " + schema(ort.mandant()) + ".dokument_datei set sha256 = ? where dokument_id = ? "
                + "and rolle = 'ORIGINAL'", echtePruefsumme.get(ort.id()), ort.id());
    }

    @Wenn("«{word}» das Dokument «{word}» so bestätigt:")
    public void bestaetigen(String benutzer, String name, Map<String, String> felder) throws SQLException {
        antwort = mitVersion(benutzer, name).contentType(ContentType.JSON).body(body(felder))
                .when().post("/api/v1/dokumente/" + ort(name).id() + "/bestaetigen");
    }

    @Wenn("«{word}» das Dokument «{word}» mit dem Körper {string} bestätigt")
    public void bestaetigenRoh(String benutzer, String name, String koerper) throws SQLException {
        antwort = mitVersion(benutzer, name).contentType(ContentType.JSON).body(koerper)
                .when().post("/api/v1/dokumente/" + ort(name).id() + "/bestaetigen");
    }

    @Wenn("«{word}» das Dokument «{word}» ohne If-Match bestätigt")
    public void ohneIfMatch(String benutzer, String name) {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).contentType(ContentType.JSON)
                .body(Map.of("art", "QUITTUNG")).when().post("/api/v1/dokumente/" + ort(name).id() + "/bestaetigen");
    }

    @Wenn("«{word}» das Dokument «{word}» mit einer veralteten Version bestätigt")
    public void veraltet(String benutzer, String name) throws SQLException {
        antwort = mitVeralteterVersion(benutzer, name).contentType(ContentType.JSON).body(Map.of("art", "QUITTUNG"))
                .when().post("/api/v1/dokumente/" + ort(name).id() + "/bestaetigen");
    }

    @Wenn("«{word}» das Dokument «{word}» mit dem Grund {string} verwirft")
    public void verwerfen(String benutzer, String name, String grund) throws SQLException {
        antwort = mitVersion(benutzer, name).contentType(ContentType.JSON).body(Map.of("grund", grund))
                .when().post("/api/v1/dokumente/" + ort(name).id() + "/verwerfen");
    }

    @Wenn("«{word}» für das Dokument «{word}» «wiederholen» wählt")
    public void wiederholen(String benutzer, String name) throws SQLException {
        antwort = mitVersion(benutzer, name).when().post("/api/v1/dokumente/" + ort(name).id() + "/wiederholen");
    }

    @Wenn("«{word}» für das Dokument «{word}» «Online-Vorschlag anfordern» wählt")
    public void kiVorschlagNeuAnfordern(String benutzer, String name) throws SQLException {
        antwort = mitVersion(benutzer, name).when()
                .post("/api/v1/dokumente/" + ort(name).id() + "/ki-vorschlag");
    }

    @Wenn("«{word}» für das Dokument «{word}» einen Online-Vorschlag anfordert")
    public void onlineVorschlagAnfordern(String benutzer, String name) throws SQLException {
        kiVorschlagNeuAnfordern(benutzer, name);
    }

    @Wenn("«{word}» für das Dokument «{word}» ohne If-Match «Online-Vorschlag anfordern» wählt")
    public void kiVorschlagNeuAnfordernOhneIfMatch(String benutzer, String name) {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer))
                .when().post("/api/v1/dokumente/" + ort(name).id() + "/ki-vorschlag");
    }

    @Wenn("«{word}» für das Dokument «{word}» mit einer veralteten Version «Online-Vorschlag anfordern» wählt")
    public void kiVorschlagNeuAnfordernVeraltet(String benutzer, String name) throws SQLException {
        antwort = mitVeralteterVersion(benutzer, name)
                .when().post("/api/v1/dokumente/" + ort(name).id() + "/ki-vorschlag");
    }

    @Wenn("«{word}» das Dokument «{word}» ohne If-Match verwirft")
    public void verwerfenOhneIfMatch(String benutzer, String name) {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).contentType(ContentType.JSON)
                .body(Map.of("grund", "Versehen")).when().post("/api/v1/dokumente/" + ort(name).id() + "/verwerfen");
    }

    @Wenn("«{word}» das Dokument «{word}» mit einer veralteten Version verwirft")
    public void verwerfenVeraltet(String benutzer, String name) throws SQLException {
        antwort = mitVeralteterVersion(benutzer, name).contentType(ContentType.JSON).body(Map.of("grund", "Versehen"))
                .when().post("/api/v1/dokumente/" + ort(name).id() + "/verwerfen");
    }

    @Wenn("«{word}» für das Dokument «{word}» ohne If-Match «wiederholen» wählt")
    public void wiederholenOhneIfMatch(String benutzer, String name) {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer))
                .when().post("/api/v1/dokumente/" + ort(name).id() + "/wiederholen");
    }

    @Wenn("«{word}» für das Dokument «{word}» mit einer veralteten Version «wiederholen» wählt")
    public void wiederholenVeraltet(String benutzer, String name) throws SQLException {
        antwort = mitVeralteterVersion(benutzer, name)
                .when().post("/api/v1/dokumente/" + ort(name).id() + "/wiederholen");
    }

    @Wenn("«{word}» das Dokument «{word}» so ändert:")
    public void aendern(String benutzer, String name, Map<String, String> felder) throws SQLException {
        antwort = mitVersion(benutzer, name).contentType(ContentType.JSON).body(body(felder))
                .when().patch("/api/v1/dokumente/" + ort(name).id());
    }

    @Wenn("«{word}» das Dokument «{word}» ohne If-Match ändert")
    public void aendernOhneIfMatch(String benutzer, String name) {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).contentType(ContentType.JSON)
                .body(Map.of("titel", "Neu")).when().patch("/api/v1/dokumente/" + ort(name).id());
    }

    @Wenn("«{word}» das Dokument «{word}» mit einer veralteten Version ändert")
    public void aendernVeraltet(String benutzer, String name) throws SQLException {
        antwort = mitVeralteterVersion(benutzer, name).contentType(ContentType.JSON).body(Map.of("titel", "Neu"))
                .when().patch("/api/v1/dokumente/" + ort(name).id());
    }

    @Wenn("«{word}» das Dokument «{word}» ohne If-Match mit dem Körper {string} ändert")
    public void aendernRohOhneIfMatch(String benutzer, String name, String koerper) {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).contentType(ContentType.JSON).body(koerper)
                .when().patch("/api/v1/dokumente/" + ort(name).id());
    }

    @Wenn("«{word}» das Dokument «{word}» mit einer veralteten Version und dem Körper {string} ändert")
    public void aendernRohVeraltet(String benutzer, String name, String koerper) throws SQLException {
        antwort = mitVeralteterVersion(benutzer, name).contentType(ContentType.JSON).body(koerper)
                .when().patch("/api/v1/dokumente/" + ort(name).id());
    }

    @Wenn("«{word}» das Dokument «{word}» mit dem Körper {string} ändert")
    public void aendernRoh(String benutzer, String name, String koerper) throws SQLException {
        antwort = mitVersion(benutzer, name).contentType(ContentType.JSON).body(koerper)
                .when().patch("/api/v1/dokumente/" + ort(name).id());
    }

    /**
     * Merkt die Sperren unter {@code archiv/} und wartet bis in die nächste Sekunde: S3 speichert Sekunden, und mit
     * der Höchstfrist der Tests (P1D) ist eine Verlängerung nur so von der bisherigen Sperre zu unterscheiden.
     */
    @Angenommen("die Sperren der Dateien von «{word}» sind gemerkt")
    public void sperrenMerken(String name) throws Exception {
        Ort ort = ort(name);
        for (String[] datei : archivDateien(ort)) {
            gemerkteSperren.put(datei[0], sperre(ort, datei));
        }
        assertThat(gemerkteSperren).isNotEmpty();
        Thread.sleep(1100);
    }

    @Dann("sind die Sperren der Dateien von «{word}» verlängert")
    public void sperrenVerlaengert(String name) throws SQLException {
        Ort ort = ort(name);
        for (String[] datei : archivDateien(ort)) {
            assertThat(sperre(ort, datei)).as(datei[0]).isAfter(gemerkteSperren.get(datei[0]));
        }
    }

    /** Req 4.4: unbefristet nach 6.9, Sperre nur bei gesetzlicher Pflicht (6.12); im Test ist die Dauer gekappt. */
    @Dann("haben die Archivdateien von «{word}» {word} Sperre")
    public void sperreGesetzt(String name, String sperre) throws SQLException {
        Ort ort = ort(name);
        List<String[]> dateien = archivDateien(ort);
        assertThat(dateien).isNotEmpty();
        for (String[] datei : dateien) {
            Instant bis = sperreOderNull(ort, datei);
            if ("eine".equals(sperre)) {
                assertThat(bis).as(datei[0]).isAfter(Instant.now());
            } else {
                assertThat(sperre).isEqualTo("keine");
                assertThat(bis).as(datei[0]).isNull();
            }
        }
    }

    @Dann("sind die Sperren der Dateien von «{word}» unverändert")
    public void sperrenUnveraendert(String name) throws SQLException {
        Ort ort = ort(name);
        for (String[] datei : archivDateien(ort)) {
            assertThat(sperre(ort, datei)).as(datei[0]).isEqualTo(gemerkteSperren.get(datei[0]));
        }
    }

    @Dann("hat das Dokument «{word}» {int} Fassung(en) mit Grund")
    public void fassungen(String name, int anzahl) throws SQLException {
        Ort ort = ort(name);
        assertThat(((Number) zeile("select count(*) as anzahl from " + schema(ort.mandant())
                + ".dokument_version where dokument_id = ? and grund is not null", ort.id()).get("anzahl")).intValue())
                .isEqualTo(anzahl);
    }

    @Dann("hält die letzte Fassung von «{word}» den Titel {string} mit dem Grund {string} von «{word}» fest")
    public void letzteFassung(String name, String titel, String grund, String benutzer) throws SQLException {
        Ort ort = ort(name);
        Map<String, Object> fassung = zeile("select daten -> 'dokument' ->> 'titel' as titel, grund, geaendert_von, "
                + "version from " + schema(ort.mandant()) + ".dokument_version where dokument_id = ? "
                + "order by version desc limit 1", ort.id());
        assertThat(fassung.get("titel")).isEqualTo(titel);
        assertThat(fassung.get("grund")).isEqualTo(grund);
        assertThat(fassung.get("geaendert_von")).isEqualTo(Testanmeldung.sub(benutzer));
        assertThat(((Number) fassung.get("version")).intValue())
                .isLessThan(((Number) spalte(ort, "version")).intValue());
    }

    @Dann("hat das Dokument «{word}» die angewandte Konfigurationsversion im Dokument und in der letzten Fassung")
    public void dokumentKonfigurationsversion(String name) throws SQLException {
        Ort ort = ort(name);
        Map<String, Object> version = zeile("select d.konfiguration_version as dokument, "
                + "v.konfiguration_version as fassung, (select max(version) from "
                + schema(ort.mandant()) + ".konfiguration_version) as aktuell "
                + "from " + schema(ort.mandant()) + ".dokument d join " + schema(ort.mandant())
                + ".dokument_version v on v.dokument_id = d.id where d.id = ? order by v.version desc limit 1",
                ort.id());
        int dokument = ((Number) version.get("dokument")).intValue();
        assertThat(dokument).isPositive();
        assertThat(((Number) version.get("fassung")).intValue()).isEqualTo(dokument);
        assertThat(((Number) version.get("aktuell")).intValue()).isEqualTo(dokument);
    }

    /** Req 10.1: Versionsliste im DokumentDto, neueste zuerst, inklusive angewandter Konfigurationsversion. */
    @Dann("nennt die Antwort {int} Version(en), zuletzt mit dem Grund {string} von «{word}»")
    public void versionen(int anzahl, String grund, String benutzer) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        assertThat(antwort.jsonPath().getList("versionen")).hasSize(anzahl);
        assertThat(antwort.jsonPath().getString("versionen[0].grund")).isEqualTo(grund);
        assertThat(antwort.jsonPath().getString("versionen[0].geaendertVon")).isEqualTo(Testanmeldung.sub(benutzer));
        assertThat(antwort.jsonPath().getString("versionen[0].zeit")).isNotBlank();
        assertThat(antwort.jsonPath().getInt("versionen[0].version")).isLessThan(antwort.jsonPath().getInt("version"));
        assertThat(antwort.jsonPath().getMap("versionen[0]").keySet())
                .containsExactlyInAnyOrder("version", "konfigurationVersion", "zeit", "geaendertVon", "grund");
    }

    @Dann("nennt die Antwort keine Versionen")
    public void keineVersionen() {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        assertThat(antwort.jsonPath().getList("versionen")).isEmpty();
    }

    @Dann("zeigt die Antwort die Warnung «FRISTBEZUG_FEHLT» ohne Dokumentverweis")
    public void fristwarnung() {
        List<Map<String, Object>> warnungen = antwort.jsonPath().getList("warnungen");
        assertThat(warnungen).anySatisfy(warnung -> {
            assertThat(warnung.get("code")).isEqualTo("FRISTBEZUG_FEHLT");
            assertThat(warnung.get("vorhandenId")).isNull();
        });
    }

    @Dann("steht im Zugriffsprotokoll für «{word}» {int} Mal «{word}» von «{word}»")
    public void protokolliert(String name, int anzahl, String aktion, String benutzer) throws SQLException {
        Ort ort = ort(name);
        assertThat(((Number) zeile("select count(*) as anzahl from " + schema(ort.mandant())
                + ".zugriff_protokoll where dokument_id = ? and aktion = ? and benutzer = ?", ort.id(), aktion,
                Testanmeldung.sub(benutzer)).get("anzahl")).intValue()).isEqualTo(anzahl);
    }

    @Dann("steht im Zugriffsprotokoll für «{word}» 1 Mal «VERWEIGERT» mit Grund «{word}» von «{word}»")
    public void verweigerungMitGrund(String name, String grund, String benutzer) throws SQLException {
        Ort ort = ort(name);
        assertThat(((Number) zeile("select count(*) as anzahl from " + schema(ort.mandant())
                + ".zugriff_protokoll where dokument_id = ? and aktion = 'VERWEIGERT' and benutzer = ? "
                + "and details ->> 'grund' = ? and details ->> 'fehlercode' = 'NICHT_ERLAUBT'",
                ort.id(), Testanmeldung.sub(benutzer), grund).get("anzahl")).intValue()).isEqualTo(1);
    }

    /** Letzter Eintrag des Änderungs-Feeds (Spec 04, 11.9); «-» steht für keine Stufe (NULL). */
    @Dann("steht im Änderungs-Feed für «{word}» zuletzt die Stufe vorher «{word}» und nachher «{word}»")
    public void feedStufen(String name, String vorher, String nachher) throws SQLException {
        Ort ort = ort(name);
        Map<String, Object> eintrag = zeile("select stufe_vorher, stufe_nachher from " + schema(ort.mandant())
                + ".webseite_aenderung where dokument_id = ? order by id desc limit 1", ort.id());
        assertThat(eintrag.get("stufe_vorher")).isEqualTo("-".equals(vorher) ? null : vorher);
        assertThat(eintrag.get("stufe_nachher")).isEqualTo("-".equals(nachher) ? null : nachher);
    }

    /** Req 9.7: nur die beiden Fristen, keine Werte des Dokuments (Req 10.2). */
    @Dann("hält das Zugriffsprotokoll für «{word}» «SPERRE_KONFLIKT» von «{word}» mit der Frist bisher «{word}» und neu «{word}» fest")
    public void sperrKonflikt(String name, String benutzer, String bisher, String neu) throws SQLException {
        Ort ort = ort(name);
        Map<String, Object> eintrag = zeile("select count(*) over () as anzahl, benutzer, "
                + "details -> 'frist' ->> 'bisher' as bisher, details -> 'frist' ->> 'neu' as neu, "
                + "(select string_agg(k, ',' order by k) from jsonb_object_keys(details) k) as schluessel from "
                + schema(ort.mandant()) + ".zugriff_protokoll where dokument_id = ? and aktion = 'SPERRE_KONFLIKT'",
                ort.id());
        assertThat(((Number) eintrag.get("anzahl")).intValue()).isEqualTo(1);
        assertThat(eintrag.get("benutzer")).isEqualTo(Testanmeldung.sub(benutzer));
        assertThat(eintrag.get("bisher")).isEqualTo(bisher);
        assertThat(eintrag.get("neu")).isEqualTo(neu);
        assertThat(eintrag.get("schluessel")).isEqualTo("frist");
    }

    @Dann("hält das Zugriffsprotokoll für «{word}» kein «SPERRE_KONFLIKT» fest")
    public void keinSperrKonflikt(String name) throws SQLException {
        Ort ort = ort(name);
        assertThat(((Number) zeile("select count(*) as anzahl from " + schema(ort.mandant())
                + ".zugriff_protokoll where dokument_id = ? and aktion = 'SPERRE_KONFLIKT'", ort.id())
                .get("anzahl")).intValue()).isZero();
    }

    @Wenn("der Worker die Archivierung ausführt")
    public void worker() throws Exception {
        auftraege.abarbeiten();
    }

    @Wenn("«{word}» das Dokument «{word}» mit Warnungen liest")
    public void lesen(String benutzer, String name) {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).when()
                .get("/api/v1/dokumente/" + ort(name).id());
    }

    @Wenn("«{word}» den Eingangskorb mit Warnungen abruft")
    public void eingangskorb(String benutzer) {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).queryParam("groesse", 100)
                .when().get("/api/v1/eingangskorb");
    }

    @Dann("hat der Eingangskorb die Gesamtzahl {int}")
    public void eingangskorbGesamtzahl(int gesamt) {
        assertThat(antwort.jsonPath().getLong("gesamt")).isEqualTo(gesamt);
    }

    @Wenn("«{word}» die Vorschau der Seite {int} von «{word}» abruft")
    public void vorschau(String benutzer, int seite, String name) {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).queryParam("seite", seite)
                .when().get("/api/v1/dokumente/" + ort(name).id() + "/vorschau");
    }

    @Wenn("«{word}» die Vorschau der Seite {string} von «{word}» abruft")
    public void vorschauText(String benutzer, String seite, String name) {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).queryParam("seite", seite)
                .when().get("/api/v1/dokumente/" + ort(name).id() + "/vorschau");
    }

    /** Pfade wie {@code finanz.konto} im Dokument der Antwort; ohne Eintrag im Eingangskorb das Dokument selbst. */
    @Dann("liefert das Archiv beim Dokument «{word}» diese Angaben:")
    public void angaben(String name, Map<String, String> erwartet) {
        angaben(200, name, erwartet);
    }

    /** Wie {@link #angaben(String, Map)} für die Antwort mit 202 vom Bestätigen (Req 14.9). */
    @Dann("liefert die Bestätigung beim Dokument «{word}» diese Angaben:")
    public void bestaetigungsAngaben(String name, Map<String, String> erwartet) {
        angaben(202, name, erwartet);
        assertThat(antwort.header("ETag")).isEqualTo("\"" + antwort.<Integer>path("version") + "\"");
    }

    private void angaben(int status, String name, Map<String, String> erwartet) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(status);
        String basis = antwort.jsonPath().get("eintraege") != null
                ? "eintraege.find { it.id == '" + ort(name).id() + "' }." : "";
        if (basis.isEmpty()) {
            assertThat(antwort.<String>path("id")).isEqualTo(ort(name).id().toString());
        }
        erwartet.forEach((pfad, wert) -> assertThat(String.valueOf(antwort.jsonPath().getString(basis + pfad)))
                .as(pfad).isEqualTo(wert == null ? "null" : wert));
    }

    @Dann("meldet das Archiv Status {int}")
    public void status(int status) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(status);
    }

    @Dann("meldet das Archiv Status {int} mit Fehlercode «{word}»")
    public void fehlercode(int status, String code) {
        assertThat(ProblemDetails.pruefen(antwort, status, "felder")).as(antwort.asString()).isEqualTo(code);
    }

    @Dann("nennt die Antwort die fehlenden Felder {string}")
    public void felder(String felder) {
        assertThat(antwort.jsonPath().<String>getList("felder"))
                .containsExactlyInAnyOrderElementsOf(Arrays.asList(felder.split(",\\s*")));
    }

    @Dann("trägt die Antwort das ETag der aktuellen Version von «{word}»")
    @Dann("trägt die Antwort das ETag der neuen Version von «{word}»")
    public void etag(String name) throws SQLException {
        assertThat(antwort.header("ETag")).isEqualTo("\"" + spalte(ort(name), "version") + "\"");
    }

    @Dann("ist das Dokument «{word}» im Status «{word}»")
    public void dokumentStatus(String name, String status) throws SQLException {
        assertThat(spalte(ort(name), "status")).isEqualTo(status);
    }

    /** Spec 04, Req 5.1: Die Archivierung legt den Ingest-Entwurf in ihrer Transaktion an. */
    @Dann("hat das Dokument «{word}» einen Ingest-Entwurf im Status «{word}» mit dem Hinweis {string}")
    public void ingestEntwurf(String name, String status, String hinweis) throws SQLException {
        Ort ort = ort(name);
        Map<String, Object> entwurf = zeile("select count(*) as anzahl, max(status) as status, max(hinweis) as hinweis, "
                + "max(erstellt_von) as von from " + schema(ort.mandant()) + ".wissens_entwurf where dokument_id = ? "
                + "and anlass = 'INGEST'", ort.id());
        assertThat(((Number) entwurf.get("anzahl")).intValue()).as("Ingest-Entwürfe").isEqualTo(1);
        assertThat(entwurf.get("status")).isEqualTo(status);
        assertThat(entwurf.get("hinweis")).isEqualTo(hinweis);
        assertThat(entwurf.get("von")).isEqualTo("process:wissen-ingest");
        assertThat(spalte(ort, "hinweis")).as("dokument.hinweis (Req 1.4)").isNull();
    }

    @Dann("hat das Dokument «{word}» keinen Ingest-Entwurf")
    public void keinIngestEntwurf(String name) throws SQLException {
        Ort ort = ort(name);
        assertThat(((Number) zeile("select count(*) as anzahl from " + schema(ort.mandant())
                + ".wissens_entwurf where dokument_id = ?", ort.id()).get("anzahl")).intValue()).isZero();
    }

    /** Spec 02, Req 2.1: Nach der Archivierung hat das Dokument Abschnitte, alle mit Embedding (Aufgabe 6.3). */
    @Dann("hat das archivierte Dokument «{word}» Abschnitte mit Embedding")
    public void abschnitteMitEmbedding(String name) throws SQLException {
        Ort ort = ort(name);
        try (Connection verbindung = datenbank.get().getConnection(); PreparedStatement abfrage = verbindung
                .prepareStatement("select count(*), count(embedding) from " + new MandantCode(ort.mandant()).schema()
                        + ".chunk where dokument_id = ?")) {
            abfrage.setObject(1, ort.id());
            try (ResultSet z = abfrage.executeQuery()) {
                z.next();
                assertThat(z.getInt(1)).as("Abschnitte").isPositive();
                assertThat(z.getInt(2)).as("Abschnitte mit Embedding").isEqualTo(z.getInt(1));
            }
        }
    }

    /** Spec 02, Aufgabe 6.3: Die Kopfzeile «Titel – Art – Partner» jedes Abschnitts trägt die geänderten Angaben. */
    @Dann("beginnt jeder Abschnitt des archivierten Dokuments «{word}» mit dem Titel {string} und endet seine Kopfzeile mit dem Partner {string}")
    public void kopfzeile(String name, String titel, String partner) throws SQLException {
        Ort ort = ort(name);
        List<String> kopfzeilen = new ArrayList<>();
        try (Connection verbindung = datenbank.get().getConnection(); PreparedStatement abfrage = verbindung
                .prepareStatement("select split_part(text, E'\\n\\n', 1) from "
                        + new MandantCode(ort.mandant()).schema() + ".chunk where dokument_id = ? order by nr")) {
            abfrage.setObject(1, ort.id());
            try (ResultSet z = abfrage.executeQuery()) {
                while (z.next()) {
                    kopfzeilen.add(z.getString(1));
                }
            }
        }
        assertThat(kopfzeilen).isNotEmpty()
                .allSatisfy(k -> assertThat(k).startsWith(titel + " – ").endsWith(" – " + partner));
    }

    /** Spalten von {@code dokument} als Text; {@code null} heisst leer. */
    @Dann("hat das Dokument «{word}» diese Werte:")
    public void werte(String name, Map<String, String> erwartet) throws SQLException {
        for (Map.Entry<String, String> e : erwartet.entrySet()) {
            assertThat(String.valueOf(spalte(ort(name), e.getKey()))).as(e.getKey())
                    .isEqualTo(e.getValue() == null ? "null" : e.getValue());
        }
    }

    @Dann("hat das Dokument «{word}» im Zusatzfeld «{word}» die Zahl {word}")
    public void zusatzZahl(String name, String feld, String zahl) throws SQLException {
        Ort ort = ort(name);
        Testdokumente.zusatzZahlPruefen(datenbank.get(), ort.mandant(), ort.id(), feld, zahl);
    }

    @Dann("hat das Dokument «{word}» die Belegnummer «{word}» mit Betrag {word} {word}")
    public void finanz(String name, String belegnummer, String betrag, String waehrung) throws SQLException {
        Ort ort = ort(name);
        Map<String, Object> f = zeile("select belegnummer, betrag, waehrung from " + schema(ort.mandant())
                + ".dokument_finanz where dokument_id = ?", ort.id());
        assertThat(f.get("belegnummer")).isEqualTo("null".equals(belegnummer) ? null : belegnummer);
        assertThat((BigDecimal) f.get("betrag")).isEqualByComparingTo(new BigDecimal(betrag));
        assertThat(f.get("waehrung")).isEqualTo(waehrung);
    }

    @Dann("ist für das Dokument «{word}» ein Auftrag «{word}» eingereiht")
    public void eingereiht(String name, String typ) throws SQLException {
        assertThat(offeneAuftraege(name, typ)).isEqualTo(1);
    }

    @Dann("ist für das Dokument «{word}» kein Auftrag «{word}» eingereiht")
    public void nichtEingereiht(String name, String typ) throws SQLException {
        assertThat(offeneAuftraege(name, typ)).isZero();
    }

    @Angenommen("für das Dokument «{word}» läuft bereits ein synthetischer Auftrag «EMBEDDING»")
    public void embeddingLaeuft(String name) throws SQLException {
        Ort ort = ort(name);
        laufenderEmbeddingAuftrag = auftraege.rohEinreihen(ort.mandant(), EmbeddingSpeichern.EMBEDDING,
                "{\"dokumentId\":\"" + ort.id() + "\"}");
        auftraege.aendern(laufenderEmbeddingAuftrag, "status = 'LAEUFT', gestartet = now(), lebenszeichen = now()");
    }

    @Dann("läuft der bestehende Embedding-Auftrag für «{word}» weiter")
    public void laufenderEmbeddingBleibt(String name) throws SQLException {
        assertThat(auftraege.zeile(laufenderEmbeddingAuftrag).status()).isEqualTo("LAEUFT");
        assertThat(auftraege.wert(laufenderEmbeddingAuftrag, "nutzlast ->> 'dokumentId'"))
                .isEqualTo(ort(name).id().toString());
    }

    private long offeneAuftraege(String name, String typ) throws SQLException {
        return ((Number) zeile("select count(*) as anzahl from public.auftrag where typ = ? and status = 'OFFEN' "
                + "and nutzlast ->> 'dokumentId' = ?", typ, ort(name).id().toString()).get("anzahl")).longValue();
    }

    @Dann("liegen alle Dateien von «{word}» unter archiv\\/ mit Versions-ID und Sperre bis mindestens heute")
    public void archiviert(String name) throws SQLException {
        Ort ort = ort(name);
        List<String[]> dateien = archivDateien(ort);
        assertThat(dateien).hasSize(2);
        LocalDate heute = LocalDate.now(ZUERICH);
        for (String[] datei : dateien) {
            assertThat(datei[0]).startsWith("archiv/" + VerarbeitungTestHilfe.JAHR + "/" + ort.id() + "/");
            assertThat(datei[1]).isNotBlank();
            var sperre = s3.getObjectRetention(b -> b.bucket(bucket(ort.mandant())).key(datei[0]).versionId(datei[1]))
                    .retention();
            assertThat(sperre.mode()).isEqualTo(ObjectLockRetentionMode.GOVERNANCE);
            assertThat(sperre.retainUntilDate().atZone(ZUERICH).toLocalDate()).isAfterOrEqualTo(heute);
        }
        Object sperreBis = spalte(ort, "sperre_bis");
        assertThat(sperreBis).isNotNull();
        assertThat(((Date) sperreBis).toLocalDate()).isAfterOrEqualTo(heute);
        assertThat(spalte(ort, "archiviert")).isNotNull();
    }

    @Dann("liegt nur das Original von «{word}» unter archiv\\/")
    public void nurOriginal(String name) throws SQLException {
        Ort ort = ort(name);
        List<ObjectVersion> versionen = verarbeitung.objektversionen(ort.mandant(), archivOrdner(ort.id()));
        assertThat(versionen).singleElement().satisfies(v -> assertThat(v.key()).endsWith("/1-original.pdf"));
        assertThat(spalte(ort, "s3_pdfa")).isNull();
    }

    @Dann("liegen die Dateien von «{word}» unter archiv\\/ ohne Sperre")
    public void ohneSperre(String name) throws SQLException {
        Ort ort = ort(name);
        List<String[]> dateien = archivDateien(ort);
        assertThat(dateien).hasSize(2);
        for (String[] datei : dateien) {
            assertThat(datei[0]).startsWith(archivOrdner(ort.id()));
            assertThatThrownBy(() -> s3.getObjectRetention(b -> b.bucket(bucket(ort.mandant())).key(datei[0])
                    .versionId(datei[1]))).isInstanceOf(S3Exception.class);
        }
        assertThat(spalte(ort, "sperre_bis")).isNull();
    }

    @Dann("liegt unter archiv\\/ nichts von «{word}»")
    public void nichtsImArchiv(String name) {
        Ort ort = ort(name);
        assertThat(verarbeitung.objektversionen(ort.mandant(), archivOrdner(ort.id()))).isEmpty();
    }

    @Dann("ist der Eingang von «{word}» leer")
    public void eingangLeer(String name) {
        Ort ort = ort(name);
        assertThat(verarbeitung.versionen(ort.mandant(), VerarbeitungTestHilfe.eingangOrdner(ort.id()))).isEmpty();
    }

    @Dann("liegen die Dateien von «{word}» unverändert im Eingang")
    public void eingangUnveraendert(String name) throws SQLException {
        Ort ort = ort(name);
        List<String> erwartet = new ArrayList<>();
        for (String[] datei : verarbeitung.dateien(ort.mandant(), ort.id()).values()) {
            erwartet.add(datei[1] + "@" + datei[2]);
        }
        Object pdfa = spalte(ort, "s3_pdfa");
        if (pdfa != null) {
            erwartet.add(pdfa + "@" + spalte(ort, "s3_version_pdfa"));
        }
        assertThat(erwartet).allSatisfy(e -> assertThat(e).startsWith(VerarbeitungTestHilfe.eingangOrdner(ort.id())));
        assertThat(verarbeitung.versionen(ort.mandant(), VerarbeitungTestHilfe.eingangOrdner(ort.id())))
                .containsExactlyInAnyOrderElementsOf(erwartet);
    }

    @Dann("enthält das Zugriffsprotokoll für «{word}» je Datei «VERWERFEN» mit Prüfsumme und dem Grund {string}")
    public void protokoll(String name, String grund) throws SQLException {
        Ort ort = ort(name);
        List<String> pruefsummen = new ArrayList<>();
        for (String[] datei : verarbeitung.dateien(ort.mandant(), ort.id()).values()) {
            pruefsummen.add(datei[0]);
        }
        pruefsummen.add((String) spalte(ort, "sha256_pdfa"));
        List<String> protokolliert = new ArrayList<>();
        try (Connection verbindung = datenbank.get().getConnection(); PreparedStatement abfrage = verbindung.prepareStatement(
                "select details ->> 'sha256', details ->> 'grund', benutzer from " + schema(ort.mandant())
                        + ".zugriff_protokoll where dokument_id = ? and aktion = 'VERWERFEN' "
                        + "and details ->> 'sha256' is not null")) {
            abfrage.setObject(1, ort.id());
            try (ResultSet z = abfrage.executeQuery()) {
                while (z.next()) {
                    assertThat(z.getString(2)).isEqualTo(grund);
                    assertThat(z.getString(3)).isNotBlank();
                    protokolliert.add(z.getString(1));
                }
            }
        }
        assertThat(protokolliert).containsExactlyInAnyOrderElementsOf(pruefsummen);
    }

    @Dann("hat der Inhaber eine Mail zur gescheiterten Archivierung von «{word}» erhalten, die nur IDs nennt")
    public void mail(String name) throws SQLException {
        Ort ort = ort(name);
        String mailpit = "http://localhost:" + mailpitPort.orElseThrow();
        Response nachrichten = given().baseUri(mailpit)
                .queryParam("query", "subject:\"" + ort.id() + "\"").when().get("/api/v1/search");
        assertThat(nachrichten.statusCode()).isEqualTo(200);
        List<String> ids = nachrichten.jsonPath().getList("messages.ID");
        assertThat(ids).as(nachrichten.asString()).hasSize(1);
        Response nachricht = given().baseUri(mailpit).when()
                .get("/api/v1/message/" + ids.getFirst());
        assertThat(nachricht.jsonPath().<String>getList("To.Address")).containsExactly("inhaber@example.invalid");
        String text = nachricht.jsonPath().getString("Text");
        assertThat(text).contains(ort.id().toString()).contains(fehlerId((String) spalte(ort, "fehler")));
        assertThat(text).doesNotContain((String) spalte(ort, "titel"));
        // Req 3.12: auch der gespeicherte Dateiname nie, weder im Betreff noch im Text
        if (spalte(ort, "dateiname") instanceof String dateiname) {
            assertThat(text).doesNotContain(dateiname);
            assertThat(nachricht.jsonPath().getString("Subject")).doesNotContain(dateiname);
        }
    }

    @Dann("zeigt das Dokument «{word}» die Warnung «{word}» mit Verweis auf «{word}»")
    public void warnung(String name, String code, String vorhanden) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        assertThat(antwort.<String>path("id")).isEqualTo(ort(name).id().toString());
        assertThat(antwort.jsonPath().<String>getList("warnungen.code")).containsExactly(code);
        assertThat(antwort.jsonPath().<String>getList("warnungen.vorhandenId"))
                .containsExactly(ort(vorhanden).id().toString());
    }

    @Dann("zeigt das Dokument «{word}» keine Warnung")
    public void keineWarnung(String name) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        assertThat(antwort.jsonPath().<String>getList("warnungen")).isEmpty();
    }

    @Dann("zeigt der Eingangskorb beim Dokument «{word}» die Warnung «{word}» mit Verweis auf «{word}»")
    public void warnungImEingangskorb(String name, String code, String vorhanden) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        String pfad = "eintraege.find { it.id == '" + ort(name).id() + "' }.warnungen";
        assertThat(antwort.jsonPath().<String>getList(pfad + ".code")).containsExactly(code);
        assertThat(antwort.jsonPath().<String>getList(pfad + ".vorhandenId"))
                .containsExactly(ort(vorhanden).id().toString());
    }

    @Dann("zeigt der Eingangskorb beim Dokument «{word}» die Warnung «{word}» ohne Verweis")
    public void warnungImEingangskorbOhneVerweis(String name, String code) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        String pfad = "eintraege.find { it.id == '" + ort(name).id() + "' }.warnungen";
        List<Map<String, Object>> warnungen = antwort.jsonPath().getList(pfad);
        assertThat(warnungen).singleElement().satisfies(warnung -> {
            assertThat(warnung.get("code")).isEqualTo(code);
            assertThat(warnung.get("vorhandenId")).isNull();
        });
    }

    @Dann("liefert das Archiv das Vorschaubild von «{word}» als PNG, nicht im Cache gespeichert")
    public void vorschaubildGeliefert(String name) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        assertThat(antwort.contentType()).startsWith("image/png");
        assertThat(antwort.header("Cache-Control")).contains("private").contains("no-store");
        assertThat(antwort.headers().getList("X-Content-Type-Options"))
                .extracting(io.restassured.http.Header::getValue).containsExactly("nosniff");
        assertThat(antwort.headers().getList("Cross-Origin-Resource-Policy"))
                .extracting(io.restassured.http.Header::getValue).containsExactly("same-origin");
        assertThat(antwort.asByteArray()).isEqualTo(vorschauen.get(ort(name).id()));
    }

    @Dann("enthält das Zugriffsprotokoll für «{word}» einen Eintrag «{word}» von «{word}»")
    public void protokolliert(String name, String aktion, String benutzer) throws SQLException {
        Ort ort = ort(name);
        Object anzahl = zeile("select count(*) as anzahl from " + schema(ort.mandant()) + ".zugriff_protokoll "
                + "where dokument_id = ? and aktion = ? and benutzer = ?", ort.id(), aktion,
                Testanmeldung.sub(benutzer)).get("anzahl");
        assertThat(((Number) anzahl).longValue()).isPositive();
    }

    @Dann("zeigt der Eingangskorb beim Dokument «{word}» den Vorschlag der Art «{word}» und «bitte prüfen» bei {string}")
    public void vorschlagImEingangskorb(String name, String art, String unsicher) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        String pfad = "eintraege.find { it.id == '" + ort(name).id() + "' }";
        assertThat(antwort.<String>path(pfad + ".vorschlag.art")).isEqualTo(art);
        assertThat(antwort.jsonPath().<String>getList(pfad + ".unsicher"))
                .containsExactlyElementsOf(Arrays.asList(unsicher.split(",\\s*")));
    }

    @Dann("zeigt das Dokument «{word}» den Vorschlag der Art «{word}» und «bitte prüfen» bei {string}")
    public void vorschlagImDokument(String name, String art, String unsicher) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        assertThat(antwort.<String>path("id")).isEqualTo(ort(name).id().toString());
        assertThat(antwort.<String>path("vorschlag.art")).isEqualTo(art);
        assertThat(antwort.jsonPath().<String>getList("unsicher"))
                .containsExactlyElementsOf(Arrays.asList(unsicher.split(",\\s*")));
    }

    @Dann("zeigt das Dokument «{word}» weder Vorschlag noch «bitte prüfen»")
    public void ohneVorschlag(String name) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        assertThat(antwort.<String>path("id")).isEqualTo(ort(name).id().toString());
        assertThat(antwort.<Object>path("vorschlag")).isNull();
        assertThat(antwort.jsonPath().<String>getList("unsicher")).isEmpty();
    }

    @Dann("zeigt der Eingangskorb beim Dokument «{word}» den Fehlertext {string}, ohne PDF\\/A {word}")
    public void fehlerImEingangskorb(String name, String fehler, String ohnePdfa) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        String pfad = "eintraege.find { it.id == '" + ort(name).id() + "' }";
        assertThat(antwort.<String>path(pfad + ".fehler")).isEqualTo(fehler);
        assertThat(antwort.<Boolean>path(pfad + ".pdfaFehlt")).isEqualTo("ja".equals(ohnePdfa));
    }

    private UUID mitOriginal(String mandant, String name, String status, String erfasser) throws Exception {
        UUID id = verarbeitung.anlegen(mandant, "UPLOAD", status,
                List.of(new Quelle(DateiRolle.ORIGINAL, 1, "pdf", PDF, inhalt("Original"))));
        dokumente.put(name, new Ort(mandant, id));
        ausfuehren("update " + schema(mandant) + ".dokument set erstellt_von = ? where id = ?",
                Testanmeldung.sub(erfasser), id);
        return id;
    }

    private RequestSpecification mitVersion(String benutzer, String name) throws SQLException {
        return given().auth().oauth2(Testanmeldung.token(benutzer))
                .header("If-Match", "\"" + spalte(ort(name), "version") + "\"");
    }

    /**
     * Ein anderer hat das Dokument inzwischen geändert: die Version steigt in der Datenbank, die Anfrage nennt die
     * bisherige. So erreicht der Konflikt den Anwendungsfall und nicht schon die ETag-Prüfung der Resource.
     */
    private RequestSpecification mitVeralteterVersion(String benutzer, String name) throws SQLException {
        Ort ort = ort(name);
        int version = ((Number) spalte(ort, "version")).intValue();
        ausfuehren("update " + schema(ort.mandant()) + ".dokument set version = version + 1 where id = ?", ort.id());
        return given().auth().oauth2(Testanmeldung.token(benutzer)).header("If-Match", "\"" + version + "\"");
    }

    private Map<String, Object> body(Map<String, String> felder) {
        Map<String, Object> body = new LinkedHashMap<>();
        felder.forEach((feld, wert) -> body.put(feld.equals("partner") ? "partnerId" : feld, wert == null ? null
                : switch (feld) {
            case "partner" -> kontakte.get(wert).id();
            case "tags" -> Arrays.asList(wert.split(",\\s*"));
            case "betrag" -> new BigDecimal(wert);
            case "geschaeftsjahr" -> Integer.valueOf(wert);
            case "ohnePdfa", "fristAbgelaufenAkzeptiert" -> "ja".equals(wert);
            default -> wert;
        }));
        return body;
    }

    /** Dateien unter {@code archiv/}: Schlüssel und Versions-ID aus {@code dokument_datei} und der PDF/A-Spalte. */
    private List<String[]> archivDateien(Ort ort) throws SQLException {
        List<String[]> dateien = new ArrayList<>();
        for (String[] datei : verarbeitung.dateien(ort.mandant(), ort.id()).values()) {
            dateien.add(new String[]{datei[1], datei[2]});
        }
        if (spalte(ort, "s3_pdfa") != null) {
            dateien.add(new String[]{(String) spalte(ort, "s3_pdfa"), (String) spalte(ort, "s3_version_pdfa")});
        }
        return dateien;
    }

    private Instant sperre(Ort ort, String[] datei) {
        return s3.getObjectRetention(b -> b.bucket(bucket(ort.mandant())).key(datei[0]).versionId(datei[1]))
                .retention().retainUntilDate();
    }

    private Instant sperreOderNull(Ort ort, String[] datei) {
        try {
            return sperre(ort, datei);
        } catch (S3Exception e) {
            if (e.statusCode() == 404 || e.statusCode() == 400) {
                return null;
            }
            throw e;
        }
    }

    private static String fehlerId(String fehlertext) {
        assertThat(fehlertext).contains("Fehler-ID ");
        return fehlertext.substring(fehlertext.indexOf("Fehler-ID ") + 10, fehlertext.indexOf("Fehler-ID ") + 46);
    }

    private static byte[] inhalt(String art) {
        return ("%PDF-1.4 synthetisch " + art + " " + UUID.randomUUID()).getBytes(StandardCharsets.US_ASCII);
    }

    private Ort ort(String name) {
        Ort ort = dokumente.get(name);
        if (ort == null) {
            throw new IllegalArgumentException("Unbekanntes Testdokument: " + name);
        }
        return ort;
    }

    private Object spalte(Ort ort, String spalte) throws SQLException {
        return zeile("select " + spalte + " from " + schema(ort.mandant()) + ".dokument where id = ?", ort.id())
                .get(spalte);
    }

    private Map<String, Object> zeile(String sql, Object... werte) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(sql)) {
            for (int i = 0; i < werte.length; i++) {
                abfrage.setObject(i + 1, werte[i]);
            }
            try (ResultSet z = abfrage.executeQuery()) {
                Map<String, Object> zeile = new HashMap<>();
                if (z.next()) {
                    for (int i = 1; i <= z.getMetaData().getColumnCount(); i++) {
                        zeile.put(z.getMetaData().getColumnLabel(i), z.getObject(i));
                    }
                }
                return zeile;
            }
        }
    }

    private void ausfuehren(String sql, Object... werte) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement befehl = verbindung.prepareStatement(sql)) {
            for (int i = 0; i < werte.length; i++) {
                befehl.setObject(i + 1, werte[i]);
            }
            befehl.executeUpdate();
        }
    }

    private String bucket(String mandant) {
        return new MandantCode(mandant).bucket(bucketPraefix);
    }

    private static String archivOrdner(UUID id) {
        return DateiSchluessel.ordner(Ablageort.ARCHIV, VerarbeitungTestHilfe.JAHR, id);
    }

    private static String schema(String mandant) {
        return new MandantCode(mandant).schema();
    }
}
