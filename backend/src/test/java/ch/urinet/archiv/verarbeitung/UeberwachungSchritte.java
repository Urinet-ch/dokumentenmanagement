package ch.urinet.archiv.verarbeitung;

import ch.urinet.archiv.dokument.Testdokumente;
import ch.urinet.archiv.mandant.application.MandantRegister;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherung.application.SicherungExportSpeicher;
import ch.urinet.archiv.sicherung.domain.SicherungsArt;
import ch.urinet.archiv.stapel.application.StapelAlarmSpeicher;
import ch.urinet.archiv.verarbeitung.adapter.in.kennzahlen.MicrometerKennzahlen;
import ch.urinet.archiv.verarbeitung.adapter.out.persistence.JdbcAlarmSpeicher;
import ch.urinet.archiv.verarbeitung.application.AbgleichAlarmQuelle;
import ch.urinet.archiv.verarbeitung.application.DokumentUeberwachung;
import ch.urinet.archiv.verarbeitung.application.InhaberBenachrichtigung;
import ch.urinet.archiv.verarbeitung.application.Ueberwachung;
import ch.urinet.archiv.verarbeitung.application.VorgangUeberwachung;
import ch.urinet.archiv.verarbeitung.domain.Befund;
import io.agroal.api.AgroalDataSource;
import io.cucumber.java.After;
import io.cucumber.java.de.Angenommen;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Wenn;
import io.restassured.response.Response;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.junit.jupiter.api.function.Executable;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;

/**
 * Schritte zu Req 16.4, 16.5 und 16.7 (Aufgabe 5.6): Überwachung mit Alarm-Mail an Mailpit, Kennzahlen unter
 * {@code /q/metrics} und die Traefik-Router aus {@code deploy/infomaniak/compose.yml}. Nur synthetische Testdokumente.
 */
public class UeberwachungSchritte {

    private static final Befund LOKALE_KLASSIFIZIERUNG_AUSFALL = new Befund(
            Befund.Quelle.LOKALE_KLASSIFIZIERUNG, "lokale-klassifizierung",
            Befund.LOKALER_VORSCHLAG_AUSSTEHEND);
    private static final Path COMPOSE = Path.of("..").toAbsolutePath().normalize()
            .resolve("deploy/infomaniak/compose.yml");
    /** Positive Pfad-Bedingung einer Traefik-Regel (nicht mit «!» verneint). */
    private static final Pattern PFAD = Pattern.compile("(?<!!)\\b(Path|PathPrefix)\\(`([^`]*)`\\)");

    private record Ort(String mandant, UUID id) {
    }

    @Inject
    Instance<AgroalDataSource> datenbank;

    @Inject
    Ueberwachung ueberwachung;

    @Inject
    DokumentUeberwachung dokumentUeberwachung;

    @Inject
    JdbcAlarmSpeicher alarmSpeicher;

    @Inject
    StapelAlarmSpeicher stapelAlarmSpeicher;

    @Inject
    InhaberBenachrichtigung inhaberBenachrichtigung;

    @Inject
    AbgleichAlarmQuelle abgleichAlarmQuelle;

    @Inject
    VorgangUeberwachung vorgangUeberwachung;

    @Inject
    MicrometerKennzahlen kennzahlen;

    @Inject
    MandantRegister mandanten;

    @Inject
    SicherungExportSpeicher sicherungen;

    // nur über Compose Dev Services gesetzt; als Pflichtwert bräche er die Starttests ohne Dev Services (prod)
    @ConfigProperty(name = "archiv.entwicklung.mailpit-port")
    Optional<Integer> mailpitPort;

    @ConfigProperty(name = "archiv.ueberwachung.betrieb-mandant")
    String sicherungsMandant;

    @ConfigProperty(name = "archiv.ueberwachung.sicherung-aktiv")
    Boolean sicherungAktiv;

    @ConfigProperty(name = "archiv.benachrichtigung.empfaenger.urinet")
    Optional<String> sicherungsEmpfaenger;

    private final Map<String, Ort> dokumente = new LinkedHashMap<>();
    private final List<Long> kiVerbrauchEintraege = new ArrayList<>();
    private String metriken;
    private Map<String, Map<String, Double>> klassifizierungskennzahlenVorher = Map.of();
    private double gescheitertVorher;
    private Double gescheitertNachher;
    private Optional<Befund> alarmUrinet = Optional.empty();
    private Optional<Befund> alarmVhf = Optional.empty();
    private List<String> aktiveVorher;
    private boolean sicherungsSzenarioVorbereitet;
    private Ueberwachung lokaleAlarmUeberwachung;
    private boolean lokaleAbfrageFehler;
    private boolean lokaleAlarmSzenarioVorbereitet;
    private int lokaleMailsVorher;
    private int lokaleMailsNachher;

    private record AlarmZustand(boolean gemeldet, boolean erledigt) {
    }

    private record SicherungsMail(String betreff, String text) {
    }

    @After
    public void aufraeumen() {
        Map<String, List<UUID>> jeMandant = new HashMap<>();
        dokumente.values().forEach(ort ->
                jeMandant.computeIfAbsent(ort.mandant(), m -> new ArrayList<>()).add(ort.id()));
        assertAll("Überwachung zurücksetzen",
                () -> assertAll("Online-Aufträge entfernen", dokumente.values().stream().<Executable>map(ort -> () ->
                        ausfuehren("delete from public.auftrag where mandant = ? and nutzlast->>'dokumentId' = ?",
                                ort.mandant(), ort.id().toString()))),
                () -> assertAll("Dokumentalarme entfernen", dokumente.values().stream().<Executable>map(ort -> () ->
                        ausfuehren("delete from " + schema(ort) + ".alarm where starts_with(schluessel, ?)",
                                "dokument:" + ort.id() + ":"))),
                () -> assertAll("Klassifizierungssperren entfernen", dokumente.values().stream().<Executable>map(ort ->
                        () -> ausfuehren("delete from " + schema(ort)
                                + ".klassifizierung_sperre where dokument_id = ?", ort.id()))),
                () -> assertAll("Dokumente entfernen", jeMandant.entrySet().stream().<Executable>map(eintrag -> () ->
                        Testdokumente.loeschen(datenbank.get(), eintrag.getKey(), eintrag.getValue()))),
                () -> {
                    if (lokaleAlarmSzenarioVorbereitet) {
                        // Kandidaten zuerst entfernen, damit nachfolgende Läufe den Alarm nicht neu anlegen.
                        ausfuehren("delete from " + new MandantCode("urinet").schema()
                                        + ".alarm where schluessel = ?",
                                LOKALE_KLASSIFIZIERUNG_AUSFALL.schluessel());
                        assertThat(lokalerAlarmAnzahl()).isZero();
                    }
                },
                () -> kiVerbrauchEintraege.forEach(id -> assertAll("KI-Verbrauch entfernen",
                        () -> ausfuehren("delete from " + new MandantCode("urinet").schema()
                                + ".ki_verbrauch where id = ?", id))),
                kiVerbrauchEintraege::clear,
                dokumente::clear,
                () -> {
                    if (sicherungsSzenarioVorbereitet) {
                        ausfuehren("delete from " + new MandantCode(sicherungsMandant).schema()
                                + ".alarm where starts_with(schluessel, ?)", "sicherung:");
                    }
                },
                () -> {
                    if (sicherungsSzenarioVorbereitet) {
                        try (Connection verbindung = datenbank.get().getConnection();
                             PreparedStatement befehl = verbindung.prepareStatement(
                                     "update public.mandant set aktiv = (code = any (?))")) {
                            befehl.setArray(1, verbindung.createArrayOf("text", aktiveVorher.toArray()));
                            befehl.executeUpdate();
                        }
                        aktiveVorher = null;
                        sicherungsSzenarioVorbereitet = false;
                    }
                });
    }

    @Angenommen("im Mandanten «{word}» steht das Dokument «{word}» seit {int} Minuten im Status «{word}»")
    public void steht(String mandant, String name, int minuten, String status) throws SQLException {
        UUID id = Testdokumente.anlegen(datenbank.get(),
                new Testdokumente.Angaben(mandant, null, "NORMAL", false, "probe", null, status));
        dokumente.put(name, new Ort(mandant, id));
        zurueckdatieren(name, minuten);
    }

    @Angenommen("das Dokument «{word}» wechselt in den Status «{word}»")
    public void wechselt(String name, String status) throws SQLException {
        Ort ort = ort(name);
        ausfuehren("update " + schema(ort) + ".dokument set status = ? where id = ?", status, ort.id());
    }

    @Angenommen("das Dokument «{word}» steht seit {int} Minuten in diesem Status")
    public void zurueckdatieren(String name, int minuten) throws SQLException {
        Ort ort = ort(name);
        // ändert status nicht, der Trigger von Changeset 012 setzt status_seit darum nicht neu
        ausfuehren("update " + schema(ort) + ".dokument set status_seit = clock_timestamp() - ? * interval '1 minute' "
                + "where id = ?", minuten, ort.id());
    }

    @Wenn("die Überwachung läuft")
    public void laeuft() {
        ueberwachung.pruefen();
    }

    @Angenommen("synthetische Klassifizierungsdaten für «{word}» sind vorbereitet")
    public void klassifizierungsdatenVorbereiten(String mandant) throws SQLException {
        kennzahlen.aktualisieren();
        Response antwort = given().when().get("/q/metrics");
        assertThat(antwort.statusCode()).isEqualTo(200);
        metriken = antwort.asString();
        klassifizierungskennzahlenVorher = Map.of(mandant, klassifizierungskennzahlen(mandant),
                "vhf-gsk", klassifizierungskennzahlen("vhf-gsk"));

        erstelleKlassifizierungsDokument(mandant, "lokal");
        erstelleKlassifizierungsDokument(mandant, "online");
        erstelleKlassifizierungsDokument(mandant, "online-nach-lokal");
        erstelleKlassifizierungsDokument(mandant, "wartend");
        setzeKlassifizierungsstand("lokal", false, true);
        setzeKlassifizierungsstand("online", true, false);
        setzeKlassifizierungsstand("online-nach-lokal", true, true, true);
        setzeKlassifizierungsstand("wartend", false, false);
        for (int versuch = 0; versuch < 3; versuch++) {
            Ort ort = ort("wartend");
            ausfuehren("insert into " + schema(ort) + ".klassifizierung_sperre "
                    + "(id, dokument_id, token_id, dokument_version, erstellt, ablauf, status) "
                    + "values (?, ?, 'synthetisch', 0, clock_timestamp() - interval '2 hours', "
                    + "clock_timestamp() - interval '1 hour', 'OHNE_ERGEBNIS')", UUID.randomUUID(), ort.id());
        }
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement einfuegen = verbindung.prepareStatement(
                     "insert into " + new MandantCode(mandant).schema()
                             + ".ki_verbrauch (zweck, modell, tokens_ein, tokens_aus) "
                             + "values ('ERFASSUNG', 'synthetische-kennzahlen', 120, 30) returning id");
             var ergebnis = einfuegen.executeQuery()) {
            assertThat(ergebnis.next()).isTrue();
            kiVerbrauchEintraege.add(ergebnis.getLong(1));
        }
    }

    @Angenommen("synthetische lokale Alarmkandidaten sind vorbereitet")
    public void lokaleAlarmkandidatenVorbereiten() throws SQLException {
        kennzahlen.aktualisieren();
        metriken = given().when().get("/q/metrics").asString();
        gescheitertVorher = Optional.ofNullable(wert("archiv_klassifizierung_gescheitert", "urinet", null))
                .orElse(0.0);

        alarmDokument("alarm-kandidat", 48);
        alarmDokument("alarm-unter-24-stunden", 23);
        alarmDokument("alarm-vorschlag", 48);
        alarmDokument("alarm-bestaetigt", 48);
        alarmDokument("alarm-gescheitert", 48);
        alarmDokument("alarm-online-angefordert", 48);

        ausfuehren("update " + schema(ort("alarm-vorschlag"))
                + ".dokument set lokaler_vorschlag = '{\"titel\":\"synthetisch\"}'::jsonb, "
                + "lokales_modell = 'synthetisches-modell' where id = ?",
                ort("alarm-vorschlag").id());
        ausfuehren("update " + schema(ort("alarm-bestaetigt"))
                + ".dokument set bestaetigt = clock_timestamp(), bestaetigt_von = 'probe' where id = ?",
                ort("alarm-bestaetigt").id());
        for (int versuch = 0; versuch < 3; versuch++) {
            ausfuehren("insert into " + schema(ort("alarm-gescheitert"))
                    + ".klassifizierung_sperre (id, dokument_id, token_id, dokument_version, erstellt, ablauf, status)"
                    + " values (?, ?, 'synthetisch', 0, clock_timestamp() - interval '2 hours', "
                    + "clock_timestamp() - interval '1 hour', 'OHNE_ERGEBNIS')",
                    UUID.randomUUID(), ort("alarm-gescheitert").id());
        }
        ausfuehren("insert into public.auftrag (mandant, typ, nutzlast) values (?, 'KI_VORSCHLAG', "
                + "jsonb_build_object('dokumentId', ?, 'onlineVorschlagAnfordern', true))",
                "urinet", ort("alarm-online-angefordert").id().toString());
    }

    @Angenommen("synthetische lokale Alarm-Negativfälle sind vorbereitet")
    public void lokaleAlarmNegativfaelleVorbereiten() throws SQLException {
        alarmDokument("urinet", "negativ-unter-24-stunden", 23);
        alarmDokument("urinet", "negativ-lokaler-vorschlag", 48);
        alarmDokument("urinet", "negativ-online-vorschlag", 48);
        alarmDokument("urinet", "negativ-bestaetigt", 48);
        alarmDokument("urinet", "negativ-gescheitert", 48);
        alarmDokument("urinet", "negativ-online-angefordert", 48);
        alarmDokument("urinet", "negativ-laufend", 48);
        alarmDokument("urinet", "negativ-ohne-original", 48);
        alarmDokument("vhf-gsk", "negativ-anderer-mandant", 48);

        ausfuehren("insert into " + schema(ort("negativ-laufend"))
                + ".klassifizierung_sperre (id, dokument_id, token_id, dokument_version, erstellt, ablauf, status)"
                + " values (?, ?, 'synthetisch', 0, clock_timestamp() - interval '1 minute', "
                + "clock_timestamp() + interval '10 minutes', 'OFFEN')",
                UUID.randomUUID(), ort("negativ-laufend").id());
        ausfuehren("delete from " + schema(ort("negativ-ohne-original"))
                + ".dokument_datei where dokument_id = ? and rolle = 'ORIGINAL'",
                ort("negativ-ohne-original").id());
        ausfuehren("update " + schema(ort("negativ-lokaler-vorschlag"))
                + ".dokument set lokaler_vorschlag = '{\"titel\":\"synthetisch\"}'::jsonb, "
                + "lokales_modell = 'synthetisches-modell' where id = ?", ort("negativ-lokaler-vorschlag").id());
        ausfuehren("update " + schema(ort("negativ-online-vorschlag"))
                + ".dokument set ki_vorschlag = '{\"vorschlagHerkunft\":\"ONLINE\"}'::jsonb where id = ?",
                ort("negativ-online-vorschlag").id());
        ausfuehren("update " + schema(ort("negativ-bestaetigt"))
                + ".dokument set bestaetigt = clock_timestamp(), bestaetigt_von = 'probe' where id = ?",
                ort("negativ-bestaetigt").id());
        for (int versuch = 0; versuch < 3; versuch++) {
            ausfuehren("insert into " + schema(ort("negativ-gescheitert"))
                    + ".klassifizierung_sperre (id, dokument_id, token_id, dokument_version, erstellt, ablauf, status)"
                    + " values (?, ?, 'synthetisch', 0, clock_timestamp() - interval '2 hours', "
                    + "clock_timestamp() - interval '1 hour', 'OHNE_ERGEBNIS')",
                    UUID.randomUUID(), ort("negativ-gescheitert").id());
        }
        ausfuehren("insert into public.auftrag (mandant, typ, nutzlast) values (?, 'KI_VORSCHLAG', "
                + "jsonb_build_object('dokumentId', ?, 'onlineVorschlagAnfordern', true))",
                "urinet", ort("negativ-online-angefordert").id().toString());
    }

    @Angenommen("synthetische lokale Alarmdaten für den Wiederholungsfall sind vorbereitet")
    public void lokaleAlarmWiederholbarkeitVorbereiten() throws SQLException {
        lokaleAlarmSzenarioVorbereitet = true;
        lokaleAbfrageFehler = false;
        lokaleMailsVorher = lokaleKlassifizierungsMails();
        ausfuehren("delete from " + new MandantCode("urinet").schema()
                + ".alarm where schluessel = ?", LOKALE_KLASSIFIZIERUNG_AUSFALL.schluessel());
        alarmDokument("alarm-wiederholung", 48);
        lokaleAlarmUeberwachung = ueberwachungMitFehlerbarerLokalerAbfrage();
    }

    @Wenn("die lokale Ausfallüberwachung mit einem Abfragefehler geprüft wird")
    public void lokaleAusfallueberwachungMitAbfragefehler() throws SQLException {
        lokaleAlarmUeberwachung.pruefen();
        assertThat(lokaleKlassifizierungsMails()).isEqualTo(lokaleMailsVorher + 1);
        assertThat(lokalerAlarmZustand()).isEqualTo(new AlarmZustand(true, false));

        lokaleAbfrageFehler = true;
        lokaleAlarmUeberwachung.pruefen();
        assertThat(lokaleKlassifizierungsMails()).isEqualTo(lokaleMailsVorher + 1);
        assertThat(lokalerAlarmZustand()).isEqualTo(new AlarmZustand(true, false));

        lokaleAbfrageFehler = false;
        lokaleAlarmUeberwachung.pruefen();
        assertThat(lokaleKlassifizierungsMails()).isEqualTo(lokaleMailsVorher + 1);

        setzeKlassifizierungsstand("alarm-wiederholung", false, true);
        lokaleAlarmUeberwachung.pruefen();
        assertThat(lokalerAlarmZustand()).isEqualTo(new AlarmZustand(true, true));

        setzeKlassifizierungsstand("alarm-wiederholung", false, false);
        lokaleAlarmUeberwachung.pruefen();
        assertThat(lokaleKlassifizierungsMails()).isEqualTo(lokaleMailsVorher + 2);
        assertThat(lokalerAlarmZustand()).isEqualTo(new AlarmZustand(true, false));

        lokaleAlarmUeberwachung.pruefen();
        lokaleMailsNachher = lokaleKlassifizierungsMails();
    }

    @Wenn("der Datenbank-Ausfallalarm der lokalen Klassifizierung geprüft wird")
    public void lokalenAusfallalarmPruefen() {
        alarmUrinet = dokumentUeberwachung.lokaleKlassifizierungAusfall(new MandantCode("urinet"));
        alarmVhf = dokumentUeberwachung.lokaleKlassifizierungAusfall(new MandantCode("vhf-gsk"));
        kennzahlen.aktualisieren();
        metriken = given().when().get("/q/metrics").asString();
        gescheitertNachher = wert("archiv_klassifizierung_gescheitert", "urinet", null);
    }

    @Angenommen("die Sicherungsüberwachung ist aktiviert und es gibt keine Exporte für den Betriebsmandanten")
    public void sicherungsueberwachungVorbereiten() throws SQLException {
        assertThat(sicherungAktiv).isTrue();
        MandantCode code = new MandantCode(sicherungsMandant);
        aktiveVorher = aktiveMandanten();
        assertThat(mandanten.existiert(code)).isTrue();
        sicherungsSzenarioVorbereitet = true;
        ausfuehren("update public.mandant set aktiv = false");
        ausfuehren("update public.mandant set aktiv = true where code = ?", sicherungsMandant);
        ausfuehren("delete from " + code.schema() + ".alarm where starts_with(schluessel, ?)", "sicherung:");
    }

    @Wenn("ein globaler DB-Export festgehalten wird")
    public void globalerDatenbankExport() {
        sicherungen.festhalten(SicherungsArt.DB, Optional.empty(),
                UUID.randomUUID().toString().replace("-", "").repeat(2).substring(0, 64));
    }

    @Dann("hat der Inhaber genau sechs Sicherungs-Mails erhalten, nur Codes und Status")
    public void genauSechsSicherungsMails() {
        sicherungsMailsPruefen();
    }

    @Dann("hat der Inhaber weiterhin genau sechs Sicherungs-Mails erhalten")
    public void weiterhinSechsSicherungsMails() {
        sicherungsMailsPruefen();
    }

    @Dann("ist der fehlende DB-Sicherungsalarm erledigt")
    public void datenbankAlarmErledigt() throws SQLException {
        String sql = "select erledigt from " + new MandantCode(sicherungsMandant).schema()
                + ".alarm where schluessel = ?";
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(sql)) {
            abfrage.setString(1, "sicherung:db:FEHLT");
            try (var ergebnis = abfrage.executeQuery()) {
                assertThat(ergebnis.next()).isTrue();
                assertThat(ergebnis.getObject(1)).isNotNull();
            }
        }
    }

    @Wenn("die Kennzahlen erhoben werden")
    public void erheben() {
        kennzahlen.aktualisieren();
        Response antwort = given().when().get("/q/metrics");
        assertThat(antwort.statusCode()).isEqualTo(200);
        metriken = antwort.asString();
    }

    @Dann("hat der Inhaber zu «{word}» Alarm-Mails zu den Status «{word}» erhalten, die nur ID und Status nennen")
    public void alarmMails(String name, String status) {
        Ort ort = ort(name);
        List<String> ids = alarme(ort);
        String mailpit = "http://localhost:" + mailpitPort.orElseThrow();
        List<String> gemeldet = new ArrayList<>();
        for (String id : ids) {
            Response nachricht = given().baseUri(mailpit).when().get("/api/v1/message/" + id);
            assertThat(nachricht.jsonPath().<String>getList("To.Address")).containsExactly("inhaber@example.invalid");
            String betreff = nachricht.jsonPath().getString("Subject");
            String text = nachricht.jsonPath().getString("Text");
            gemeldet.add(betreff.substring(betreff.lastIndexOf(' ') + 1));
            assertThat(betreff + "\n" + text).contains(ort.id().toString()).contains("Mandant: " + ort.mandant())
                    .doesNotContain("Testdokument");
        }
        assertThat(gemeldet).containsExactlyInAnyOrder(status.split(","));
    }

    @Dann("hat der Inhaber zu «{word}» keine Alarm-Mail erhalten")
    public void keineAlarmMail(String name) {
        assertThat(alarme(ort(name))).isEmpty();
    }

    @Dann("nennen die Kennzahlen für «{word}» und «{word}» Aufträge, Dokumente je Status und den Eingangskorb")
    public void kennzahlenVorhanden(String a, String b) {
        for (String mandant : List.of(a, b)) {
            for (String status : List.of("OFFEN", "LAEUFT", "FEHLER")) {
                assertThat(wert("archiv_auftraege", mandant, status)).isNotNull();
            }
            for (String status : List.of("NEU", "VERARBEITUNG", "EINGANGSKORB", "ARCHIVIERUNG", "ARCHIVIERUNG_FEHLER",
                    "FEHLER")) {
                assertThat(wert("archiv_dokumente", mandant, status)).isNotNull();
            }
            assertThat(wert("archiv_eingangskorb", mandant, null)).isNotNull();
        }
    }

    @Dann("zeigen die Kennzahlen für «{word}» die lokalen Klassifizierungswerte")
    public void lokaleKennzahlenPruefen(String mandant) {
        Map<String, Double> erwartet = Map.of(
                "archiv_klassifizierung_lokal_vorschlaege", 2.0,
                "archiv_klassifizierung_online_vorschlaege", 2.0,
                "archiv_klassifizierung_online_nach_lokal", 1.0,
                "archiv_klassifizierung_wartend", 1.0,
                "archiv_klassifizierung_gescheitert", 1.0);
        erwartet.forEach((name, delta) -> assertThat(wert(name, mandant, null))
                .as("Kennzahl %s", name).isEqualTo(klassifizierungskennzahlenVorher.get(mandant).get(name) + delta));
        double lokalerNenner = klassifizierungskennzahlenVorher.get(mandant)
                .get("archiv_klassifizierung_lokal_vorschlaege") + 2.0;
        double onlineNachLokal = klassifizierungskennzahlenVorher.get(mandant)
                .get("archiv_klassifizierung_online_nach_lokal") + 1.0;
        assertThat(wert("archiv_klassifizierung_online_nach_lokal_anteil", mandant, null))
                .isEqualTo(onlineNachLokal / lokalerNenner);
        assertThat(wert("archiv_klassifizierung_aelteste_wartezeit_sekunden", mandant, null)).isGreaterThan(0.0);
        assertThat(wert("archiv_klassifizierung_dauer_millisekunden", mandant, null)).isGreaterThan(0.0);
        assertThat(wert("archiv_klassifizierung_tokens_eingespart", mandant, null)).isGreaterThan(0.0);
    }

    @Dann("bleiben die Klassifizierungskennzahlen für «{word}» unverändert")
    public void zweiterMandantUnveraendert(String mandant) {
        klassifizierungskennzahlenVorher.get(mandant).forEach((name, anzahl) ->
                assertThat(wert(name, mandant, null)).as("Kennzahl %s für %s", name, mandant).isEqualTo(anzahl));
    }

    @Dann("löst nur ein noch lokal klassifizierbares Dokument den Ausfallalarm aus")
    public void nurKandidatLoestAlarmAus() {
        assertThat(alarmUrinet).isPresent();
        assertThat(alarmVhf).isEmpty();
        assertThat(gescheitertNachher).isEqualTo(gescheitertVorher + 1);
    }

    @Dann("ist der lokale Klassifizierungs-Ausfallbefund für «{word}» leer")
    public void ausfallbefundLeer(String mandant) {
        Optional<Befund> befund = mandant.equals("urinet") ? alarmUrinet : alarmVhf;
        assertThat(befund).isEmpty();
    }

    @Dann("ist der lokale Klassifizierungs-Ausfallbefund für «{word}» vorhanden")
    public void ausfallbefundVorhanden(String mandant) {
        Optional<Befund> befund = mandant.equals("urinet") ? alarmUrinet : alarmVhf;
        assertThat(befund).hasValueSatisfying(aktuell ->
                assertThat(aktuell.quelle()).isEqualTo(Befund.Quelle.LOKALE_KLASSIFIZIERUNG));
    }

    @Dann("bleibt der Alarm bei Abfragefehler offen und ein neuer Ausfall meldet genau einmal erneut")
    public void alarmBleibtOffenUndMeldetNeuenAusfall() {
        assertThat(lokaleMailsNachher).isEqualTo(lokaleMailsVorher + 2);
    }

    @Dann("zählt der Eingangskorb von «{word}» mindestens {int} Dokument(e)")
    public void eingangskorb(String mandant, int mindestens) {
        assertThat(wert("archiv_eingangskorb", mandant, null)).isGreaterThanOrEqualTo(mindestens);
    }

    @Dann("leitet Traefik von aussen unter «\\/q\\/» nur «{word}» weiter")
    public void traefik(String oeffentlich) throws IOException {
        List<String> regeln = new ArrayList<>();
        Map<String, Object> dienste = karte(karte(new Yaml(new SafeConstructor(new LoaderOptions()))
                .load(Files.readString(COMPOSE, StandardCharsets.UTF_8))).get("services"));
        dienste.values().forEach(d -> {
            Object labels = karte(d).get("labels");
            if (labels instanceof Map<?, ?> karte) {
                karte.forEach((k, v) -> {
                    if (String.valueOf(k).matches("traefik\\.http\\.routers\\.[^.]+\\.rule")) {
                        regeln.add(String.valueOf(v));
                    }
                });
            }
        });
        assertThat(regeln).isNotEmpty();
        List<String> offen = new ArrayList<>();
        for (String regel : regeln) {
            Matcher pfad = PFAD.matcher(regel);
            boolean eingeschraenkt = false;
            while (pfad.find()) {
                eingeschraenkt = true;
                boolean unterQ = pfad.group(2).startsWith("/q");
                if (unterQ && !("Path".equals(pfad.group(1)) && oeffentlich.equals(pfad.group(2)))) {
                    offen.add(regel);
                }
            }
            if (!eingeschraenkt && !regel.contains("!PathPrefix(`/q/`)")) {
                offen.add(regel);
            }
        }
        assertThat(offen).as("Traefik-Regeln, die mehr als %s unter /q/ öffentlich machen", oeffentlich).isEmpty();
        assertThat(regeln).anyMatch(r -> r.contains("Path(`" + oeffentlich + "`)"));
    }

    private Double wert(String name, String mandant, String status) {
        String tags = "mandant=\"" + mandant + "\"" + (status == null ? "" : ",status=\"" + status + "\"");
        Matcher zeile = Pattern.compile("(?m)^" + name + "\\{" + Pattern.quote(tags) + ",?} (\\S+)$")
                .matcher(metriken);
        return zeile.find() ? Double.valueOf(zeile.group(1)) : null;
    }

    private List<String> alarme(Ort ort) {
        String mailpit = "http://localhost:" + mailpitPort.orElseThrow();
        Response nachrichten = given().baseUri(mailpit)
                .queryParam("query", "subject:\"" + ort.id() + "\"").when().get("/api/v1/search");
        assertThat(nachrichten.statusCode()).isEqualTo(200);
        List<Map<String, Object>> liste = nachrichten.jsonPath().getList("messages");
        return liste.stream().filter(m -> String.valueOf(m.get("Subject")).contains(" hängt in "))
                .map(m -> String.valueOf(m.get("ID"))).toList();
    }

    private void sicherungsMailsPruefen() {
        List<SicherungsMail> mails = sicherungsMails();
        assertThat(mails).hasSize(6);
        List<String> gegenstaende = List.of("db", "keycloak", "realm", "schluessel",
                "bucket-" + sicherungsMandant, "inventar-" + sicherungsMandant);
        assertThat(mails).extracting(SicherungsMail::betreff).containsExactlyInAnyOrderElementsOf(gegenstaende.stream()
                .map(gegenstand -> "UriNet Archiv: Sicherung " + gegenstand + " FEHLT").toList());
        for (SicherungsMail mail : mails) {
            assertThat(mail.text()).contains("Mandant: " + sicherungsMandant, "FEHLT")
                    .doesNotContain("SHA-256", "sha256", "archiv/", "/manifest/");
        }
    }

    private List<SicherungsMail> sicherungsMails() {
        String mailpit = "http://localhost:" + mailpitPort.orElseThrow();
        String empfaengerErwartet = sicherungsEmpfaenger.orElseThrow();
        Response suchergebnis = given().baseUri(mailpit)
                .queryParam("query", "subject:\"UriNet Archiv: Sicherung\"")
                .when().get("/api/v1/search");
        assertThat(suchergebnis.statusCode()).isEqualTo(200);
        List<Map<String, Object>> nachrichten = suchergebnis.jsonPath().getList("messages");
        List<SicherungsMail> mails = new ArrayList<>();
        for (Map<String, Object> nachricht : nachrichten) {
            if (!String.valueOf(nachricht.get("Subject")).startsWith("UriNet Archiv: Sicherung")) {
                continue;
            }
            Response detail = given().baseUri(mailpit).when().get("/api/v1/message/" + nachricht.get("ID"));
            assertThat(detail.statusCode()).isEqualTo(200);
            List<String> empfaenger = detail.jsonPath().getList("To.Address");
            if (!empfaenger.contains(empfaengerErwartet)) {
                continue;
            }
            String text = detail.jsonPath().getString("Text");
            if (text.contains("Mandant: " + sicherungsMandant)) {
                assertThat(empfaenger).containsExactly(empfaengerErwartet);
                mails.add(new SicherungsMail(detail.jsonPath().getString("Subject"), text));
            }
        }
        return mails;
    }

    private List<String> aktiveMandanten() throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select code from public.mandant where aktiv order by code");
             var ergebnis = abfrage.executeQuery()) {
            List<String> codes = new ArrayList<>();
            while (ergebnis.next()) {
                codes.add(ergebnis.getString(1));
            }
            return List.copyOf(codes);
        }
    }

    private Ort ort(String name) {
        return Optional.ofNullable(dokumente.get(name)).orElseThrow(() -> new IllegalStateException(name));
    }

    private void erstelleKlassifizierungsDokument(String mandant, String name) throws SQLException {
        UUID id = Testdokumente.anlegen(datenbank.get(),
                new Testdokumente.Angaben(mandant, null, "NORMAL", false, "synthetisch", null, "EINGANGSKORB"));
        dokumente.put(name, new Ort(mandant, id));
    }

    private void alarmDokument(String name, int stundenAlt) throws SQLException {
        alarmDokument("urinet", name, stundenAlt);
    }

    private void alarmDokument(String mandant, String name, int stundenAlt) throws SQLException {
        erstelleKlassifizierungsDokument(mandant, name);
        Ort ort = ort(name);
        ausfuehren("update " + schema(ort) + ".dokument set lokal_bereitgestellt_am = "
                + "clock_timestamp() - ? * interval '1 hour' where id = ?", stundenAlt, ort.id());
        String sha256 = UUID.randomUUID().toString().replace("-", "").repeat(2);
        ausfuehren("insert into " + schema(ort)
                + ".dokument_datei (dokument_id, nr, rolle, sha256, s3_schluessel, mime, groesse, status) "
                + "values (?, 1, 'ORIGINAL', ?, ?, 'application/pdf', 1, 'AKTIV')",
                ort.id(), sha256, "test/original/" + ort.id());
    }

    private Ueberwachung ueberwachungMitFehlerbarerLokalerAbfrage() {
        DokumentUeberwachung abfrage = new DokumentUeberwachung() {
            @Override
            public List<Befund> laengerAls(MandantCode mandant, Duration grenze) {
                return dokumentUeberwachung.laengerAls(mandant, grenze);
            }

            @Override
            public Map<String, Long> anzahlJeStatus(MandantCode mandant) {
                return dokumentUeberwachung.anzahlJeStatus(mandant);
            }

            @Override
            public Optional<Befund> lokaleKlassifizierungAusfall(MandantCode mandant) {
                if (lokaleAbfrageFehler) {
                    throw new IllegalStateException("Synthetischer Fehler der lokalen Klassifizierungsabfrage");
                }
                return dokumentUeberwachung.lokaleKlassifizierungAusfall(mandant);
            }
        };
        return new Ueberwachung(mandanten, abfrage, mandant -> Optional.empty(), Optional::empty,
                vorgangUeberwachung::ungeklaert, abgleichAlarmQuelle::offene, stapelAlarmSpeicher, alarmSpeicher,
                inhaberBenachrichtigung, Duration.ofMinutes(1), "urinet");
    }

    private AlarmZustand lokalerAlarmZustand() throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement("select gemeldet is not null, erledigt is not null "
                     + "from " + new MandantCode("urinet").schema() + ".alarm where schluessel = ?")) {
            abfrage.setString(1, LOKALE_KLASSIFIZIERUNG_AUSFALL.schluessel());
            try (var ergebnis = abfrage.executeQuery()) {
                assertThat(ergebnis.next()).isTrue();
                return new AlarmZustand(ergebnis.getBoolean(1), ergebnis.getBoolean(2));
            }
        }
    }

    private long lokalerAlarmAnzahl() throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select count(*) from " + new MandantCode("urinet").schema() + ".alarm where schluessel = ?")) {
            abfrage.setString(1, LOKALE_KLASSIFIZIERUNG_AUSFALL.schluessel());
            try (var ergebnis = abfrage.executeQuery()) {
                assertThat(ergebnis.next()).isTrue();
                return ergebnis.getLong(1);
            }
        }
    }

    private int lokaleKlassifizierungsMails() {
        String mailpit = "http://localhost:" + mailpitPort.orElseThrow();
        Response antwort = given().baseUri(mailpit)
                .queryParam("query", "subject:\"UriNet Archiv: Lokale Klassifizierung seit 24 Stunden ohne Rückschreibung\"")
                .when().get("/api/v1/search");
        assertThat(antwort.statusCode()).isEqualTo(200);
        List<Map<String, Object>> nachrichten = antwort.jsonPath().getList("messages");
        return (int) nachrichten.stream().filter(nachricht -> String.valueOf(nachricht.get("Subject"))
                .equals("UriNet Archiv: Lokale Klassifizierung seit 24 Stunden ohne Rückschreibung")).count();
    }

    private Map<String, Double> klassifizierungskennzahlen(String mandant) {
        Map<String, Double> werte = new LinkedHashMap<>();
        for (String name : List.of("archiv_klassifizierung_lokal_vorschlaege",
                "archiv_klassifizierung_online_nach_lokal", "archiv_klassifizierung_online_vorschlaege",
                "archiv_klassifizierung_wartend", "archiv_klassifizierung_gescheitert")) {
            werte.put(name, Optional.ofNullable(wert(name, mandant, null)).orElse(0.0));
        }
        return Map.copyOf(werte);
    }

    private void setzeKlassifizierungsstand(String name, boolean online, boolean lokal) throws SQLException {
        setzeKlassifizierungsstand(name, online, lokal, false);
    }

    private void setzeKlassifizierungsstand(String name, boolean online, boolean lokal, boolean neuesFormat)
            throws SQLException {
        Ort ort = ort(name);
        String sql = "update " + schema(ort) + ".dokument set lokal_bereitgestellt_am = "
                + "clock_timestamp() - interval '48 hours', lokaler_vorschlag = ?, "
                + "lokales_modell = case when ? then 'synthetisches-modell' else null end, "
                + "lokaler_vorschlag_am = case when ? then clock_timestamp() else null end, "
                + "ki_vorschlag = ?::jsonb where id = ?";
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement aktualisieren = verbindung.prepareStatement(sql)) {
            aktualisieren.setString(1, lokal ? "synthetischer-vorschlag" : null);
            aktualisieren.setBoolean(2, lokal);
            aktualisieren.setBoolean(3, lokal);
            aktualisieren.setString(4, online
                    ? neuesFormat ? "{\"vorschlagHerkunft\":\"ONLINE\"}"
                    : "{\"herkunft\":{\"vorschlag\":\"ONLINE\"}}" : null);
            aktualisieren.setObject(5, ort.id());
            aktualisieren.executeUpdate();
        }
    }

    private static String schema(Ort ort) {
        return new MandantCode(ort.mandant()).schema();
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

    @SuppressWarnings("unchecked")
    private static Map<String, Object> karte(Object wert) {
        assertThat(wert).isInstanceOf(Map.class);
        return (Map<String, Object>) wert;
    }
}
