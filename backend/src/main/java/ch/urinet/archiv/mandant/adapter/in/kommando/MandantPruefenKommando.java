package ch.urinet.archiv.mandant.adapter.in.kommando;

import ch.urinet.archiv.benutzer.application.IdentitaetsDienst;
import ch.urinet.archiv.dokument.application.GeschaeftsjahrRichtlinie;
import ch.urinet.archiv.mandant.application.KonfigurationSeed;
import ch.urinet.archiv.mandant.application.MandantFehler;
import ch.urinet.archiv.mandant.domain.MandantCode;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.agroal.api.AgroalDataSource;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.model.BucketVersioningStatus;

import java.io.IOException;
import java.io.PrintStream;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;

@ApplicationScoped
public class MandantPruefenKommando {
    public static final String AUFRUF = "Aufruf: archiv mandant pruefen <code> [--json]";
    private static final Logger LOG = Logger.getLogger(MandantPruefenKommando.class);
    private final Supplier<AgroalDataSource> datenquelle;
    private final S3Client s3;
    private final String praefix;
    private final ObjectMapper json;
    private final KonfigurationSeed seed;
    private final GeschaeftsjahrRichtlinie geschaeftsjahr;
    private final IdentitaetsDienst identitaet;
    private final Optional<String> keycloakUrl;
    private final Optional<String> keycloakSecret;
    private final boolean smtpPasswortNurDatei;
    private final MeterRegistry kennzahlen;
    private final Supplier<String> sicherungsliste;

    @Inject
    public MandantPruefenKommando(Instance<AgroalDataSource> datenquelle, S3Client s3,
            @ConfigProperty(name = "archiv.ablage.bucket-praefix") String praefix,
            ObjectMapper json, KonfigurationSeed seed, GeschaeftsjahrRichtlinie geschaeftsjahr,
            IdentitaetsDienst identitaet,
            @ConfigProperty(name = "archiv.verwaltung.keycloak.basis-url") Optional<String> keycloakUrl,
            @ConfigProperty(name = "archiv.verwaltung.keycloak.client-secret") Optional<String> keycloakSecret,
            @ConfigProperty(name = "archiv.secrets.smtp-passwort-nur-datei", defaultValue = "false")
            boolean smtpPasswortNurDatei,
            MeterRegistry kennzahlen, @ConfigProperty(name = "ARCHIV_MANDANTEN") Optional<String> liste) {
        this(datenquelle::get, s3, praefix, json, seed, geschaeftsjahr, identitaet, keycloakUrl, keycloakSecret,
                smtpPasswortNurDatei, kennzahlen, () -> liste.orElse(null));
    }

    MandantPruefenKommando(AgroalDataSource datenquelle, S3Client s3, String praefix,
            ObjectMapper json, KonfigurationSeed seed, GeschaeftsjahrRichtlinie geschaeftsjahr,
            IdentitaetsDienst identitaet, Optional<String> keycloakUrl, Optional<String> keycloakSecret,
            boolean smtpPasswortNurDatei, MeterRegistry kennzahlen, Supplier<String> sicherungsliste) {
        this(() -> datenquelle, s3, praefix, json, seed, geschaeftsjahr, identitaet, keycloakUrl, keycloakSecret,
                smtpPasswortNurDatei, kennzahlen, sicherungsliste);
    }

    private MandantPruefenKommando(Supplier<AgroalDataSource> datenquelle, S3Client s3, String praefix,
            ObjectMapper json, KonfigurationSeed seed, GeschaeftsjahrRichtlinie geschaeftsjahr,
            IdentitaetsDienst identitaet, Optional<String> keycloakUrl, Optional<String> keycloakSecret,
            boolean smtpPasswortNurDatei, MeterRegistry kennzahlen, Supplier<String> sicherungsliste) {
        this.datenquelle = datenquelle;
        this.s3 = s3;
        this.praefix = praefix;
        this.json = json;
        this.seed = seed;
        this.geschaeftsjahr = geschaeftsjahr;
        this.identitaet = identitaet;
        this.keycloakUrl = keycloakUrl;
        this.keycloakSecret = keycloakSecret;
        this.smtpPasswortNurDatei = smtpPasswortNurDatei;
        this.kennzahlen = kennzahlen;
        this.sicherungsliste = sicherungsliste;
    }

    record Aufruf(MandantCode code, boolean json) {}
    record Pruefpunkt(String name, String status, String begruendung) {}
    record Bericht(List<Pruefpunkt> pruefpunkte, int nichtPruefbar) {
        Bericht(List<Pruefpunkt> pruefpunkte) {
            this(pruefpunkte, (int) pruefpunkte.stream()
                    .filter(p -> p.status().equals("NICHT_PRUEFBAR")).count());
        }

        Bericht {
            pruefpunkte = List.copyOf(pruefpunkte);
        }

        boolean erfolgreich() {
            return pruefpunkte.stream().noneMatch(p -> p.status().equals("FEHLT"));
        }
    }

    public static Optional<Aufruf> lesen(List<String> args) {
        if ((args.size() != 2 && args.size() != 3) || !args.getFirst().equals("pruefen")
                || args.size() == 3 && !args.get(2).equals("--json")) {
            return Optional.empty();
        }
        try {
            return Optional.of(new Aufruf(new MandantCode(args.get(1)), args.size() == 3));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    public int ausfuehren(List<String> args, PrintStream aus, PrintStream fehler) {
        var aufruf = lesen(args);
        if (aufruf.isEmpty()) {
            fehler.println(AUFRUF);
            return 2;
        }
        try {
            Bericht bericht = pruefen(aufruf.get().code());
            if (aufruf.get().json()) {
                aus.println(json.writeValueAsString(bericht));
            } else {
                bericht.pruefpunkte().forEach(p -> aus.printf("%s: %s – %s%n",
                        p.status(), p.name(), p.begruendung()));
                if (bericht.erfolgreich() && bericht.nichtPruefbar() > 0) {
                    aus.printf("%d Punkte nicht prüfbar%n", bericht.nichtPruefbar());
                }
            }
            return bericht.erfolgreich() ? 0 : 1;
        } catch (IOException | SQLException | RuntimeException e) {
            LOG.errorf("Mandantenprüfung fehlgeschlagen: %s", e.getClass().getSimpleName());
            fehler.println("Mandantenprüfung fehlgeschlagen; technische Verbindung und Berechtigungen prüfen.");
            return 3;
        }
    }

    Bericht pruefen(MandantCode code) throws SQLException, IOException {
        List<Pruefpunkt> punkte = new ArrayList<>();
        JsonNode aktuelleKonfiguration = null;
        JsonNode erwarteterSeed;
        try {
            erwarteterSeed = json.valueToTree(seed.lesen(code));
        } catch (MandantFehler e) {
            erwarteterSeed = json.createObjectNode();
            punkt(punkte, "Seed-Datei", false, "Seed-Datei fehlt oder ist ungültig.");
        }
        try (Connection db = datenquelle.get().getConnection()) {
            db.setReadOnly(true);
            try (PreparedStatement register = db.prepareStatement(
                    "select aktiv, schema_name, bucket from public.mandant where code = ?")) {
                register.setString(1, code.wert());
                try (ResultSet row = register.executeQuery()) {
                    if (!row.next()) {
                        punkt(punkte, "Mandant", false, "Nicht im Register vorhanden.");
                        punkte.add(new Pruefpunkt("Registerzuordnung", "NICHT_PRUEFBAR",
                                "Mandant nicht im Register vorhanden."));
                    } else {
                        boolean aktiv = row.getBoolean(1);
                        punkt(punkte, "Mandant", aktiv, aktiv ? "Im Register aktiv." : "Im Register inaktiv.");
                        punkt(punkte, "Registerzuordnung", code.schema().equals(row.getString(2))
                                && code.bucket(praefix).equals(row.getString(3)), "Schema und Bucket-Zuordnung prüfen.");
                    }
                }
            }
            boolean schema;
            try (PreparedStatement abfrage = db.prepareStatement("select to_regnamespace(?) is not null")) {
                abfrage.setString(1, code.schema());
                try (ResultSet row = abfrage.executeQuery()) {
                    row.next();
                    schema = row.getBoolean(1);
                }
            }
            punkt(punkte, "Schema", schema, schema ? "Vorhanden." : "Schema fehlt.");
            if (schema) {
                if (tabelleVorhanden(db, code.schema() + ".dokument")) {
                    try (PreparedStatement dokumente = db.prepareStatement(
                            "select count(*) from " + code.schema() + ".dokument");
                         ResultSet row = dokumente.executeQuery()) {
                        row.next();
                        long anzahl = row.getLong(1);
                        punkt(punkte, "Dokumente", true,
                                "Anzahl: " + anzahl + (anzahl == 0 ? " (leer)." : " (nicht leer)."));
                    }
                } else {
                    punkt(punkte, "Dokumente", false, "Dokumenttabelle fehlt.");
                }
                if (tabelleVorhanden(db, code.schema() + ".konfiguration_version")) {
                    try (PreparedStatement abfrage = db.prepareStatement(
                            "select inhalt::text, exists(select 1 from " + code.schema()
                            + ".konfiguration_version where quelle = 'SEED') from " + code.schema()
                            + ".konfiguration_version order by version desc limit 1");
                         ResultSet row = abfrage.executeQuery()) {
                        if (row.next()) {
                            aktuelleKonfiguration = json.readTree(row.getString(1));
                            punkt(punkte, "Seed", row.getBoolean(2), "Seed-Version prüfen.");
                        } else {
                            punkt(punkte, "Seed", false, "Konfigurationsversion fehlt.");
                        }
                    }
                } else {
                    punkt(punkte, "Seed", false, "Konfigurationstabelle fehlt.");
                }
            } else {
                punkt(punkte, "Seed", false, "Mangels Schema nicht prüfbar.");
            }
        }
        if (aktuelleKonfiguration != null) {
            for (String feld : List.of("arten", "klassifikationen", "regeln")) {
                JsonNode erwartet = erwarteterSeed.path(feld);
                JsonNode aktuell = aktuelleKonfiguration.path(feld);
                boolean vorhanden = erwartet.isArray() && aktuell.isArray()
                        && codes(aktuell).containsAll(codes(erwartet));
                String name = switch (feld) {
                    case "arten" -> "Dokumentarten";
                    case "klassifikationen" -> "Klassifikationen";
                    case "regeln" -> "Regeln";
                    default -> throw new IllegalStateException("Unbekanntes Konfigurationsfeld");
                };
                punkt(punkte, name, vorhanden, "Einträge aus dem Seed prüfen.");
            }
            boolean erwartetPrivat = "PRIVAT".equals(erwarteterSeed.path("steuer").path("mandantenart").asText());
            boolean privat = "PRIVAT".equals(aktuelleKonfiguration.path("steuer").path("mandantenart").asText());
            punkt(punkte, "Mandantenart", privat == erwartetPrivat
                    && erwarteterSeed.path("steuer").path("mandantenart").isTextual(),
                    "Mandantenart gemäss Seed prüfen.");
            if (privat || erwartetPrivat) {
                try (var in = getClass().getClassLoader().getResourceAsStream("seed/vorlagen/steuer-privat.json")) {
                    if (in == null) {
                        throw new IOException("Vorlage fehlt");
                    }
                    JsonNode vorlage = json.readTree(in).path("steuer").path("kategorien");
                    JsonNode kategorien = aktuelleKonfiguration.path("steuer").path("kategorien");
                    Map<String, String> status = new HashMap<>();
                    kategorien.forEach(k -> status.put(k.path("code").asText(), k.path("status").asText()));
                    boolean vollstaendig = kategorien.isArray() && vorlage.isArray()
                            && codes(kategorien).containsAll(codes(vorlage));
                    boolean schutz = StreamSupport.stream(vorlage.spliterator(), false)
                            .filter(k -> "GESPERRT_SCHUTZ_33_3".equals(k.path("status").asText()))
                            .allMatch(k -> "GESPERRT_SCHUTZ_33_3".equals(status.get(k.path("code").asText())));
                    punkt(punkte, "Steuerkategorien", vollstaendig, "Private Vorlage prüfen.");
                    punkt(punkte, "Schutzkategorien", schutz, "Sperren der privaten Vorlage prüfen.");
                }
            }
            if (erwarteterSeed.path("kiTexte").path("kiFreigegeben").isBoolean()
                    && !erwarteterSeed.path("kiTexte").path("kiFreigegeben").asBoolean()) {
                punkt(punkte, "KI-Freigabe",
                        aktuelleKonfiguration.path("kiTexte").path("kiFreigegeben").isBoolean()
                        && !aktuelleKonfiguration.path("kiTexte").path("kiFreigegeben").asBoolean(),
                        "Freigabe gemäss Seed prüfen.");
            }
            boolean folgt = geschaeftsjahr.folgtBelegdatum(code);
            punkt(punkte, "Belegdatum", !(privat || erwartetPrivat) || folgt, folgt ? "Aktiv." : "Nicht aktiv.");
        } else {
            punkt(punkte, "Konfiguration", false, "Nicht prüfbar.");
        }
        bucketPruefen(code, punkte);
        String liste = sicherungsliste.get();
        if (liste == null) {
            punkte.add(new Pruefpunkt("Sicherung", "NICHT_PRUEFBAR",
                    "Sicherungsliste in der Sicherungsumgebung prüfen."));
        } else {
            punkt(punkte, "Sicherung", List.of(liste.strip().split("\\s+")).contains(code.wert()),
                    "Sicherungsliste in der Sicherungsumgebung bestätigen.");
        }
        if (keycloakUrl.filter(s -> !s.isBlank()).isEmpty() || keycloakSecret.filter(s -> !s.isBlank()).isEmpty()) {
            punkte.add(new Pruefpunkt("Inhaber", "NICHT_PRUEFBAR", "Identitätsdienst nicht konfiguriert."));
        } else {
            try {
                long anzahl = identitaet.inhaberZaehlen(code.wert());
                punkt(punkte, "Inhaber", anzahl > 0, "Aktive Inhaber: " + anzahl);
            } catch (RuntimeException e) {
                LOG.errorf("Inhaberprüfung fehlgeschlagen: %s", e.getClass().getSimpleName());
                punkte.add(new Pruefpunkt("Inhaber", "NICHT_PRUEFBAR", "Identitätsdienst nicht erreichbar."));
            }
        }
        if (smtpPasswortNurDatei) {
            kennzahl(punkte, "Mailversand", "mail_versand_konfiguriert");
        } else {
            punkte.add(new Pruefpunkt("Mailversand", "NICHT_PRUEFBAR",
                    "SMTP-Passwortprüfung im Kommando-Prozess nicht aktiviert."));
        }
        punkte.add(new Pruefpunkt("Mailanmeldung", "NICHT_PRUEFBAR",
                "SMTP-Anmeldung wird im Kommando-Prozess nicht geprüft."));
        return new Bericht(List.copyOf(punkte));
    }

    private void bucketPruefen(MandantCode code, List<Pruefpunkt> punkte) {
        try {
            var versionierung = s3.getBucketVersioning(r -> r.bucket(code.bucket(praefix))).status();
            punkt(punkte, "Bucket-Versionierung", versionierung == BucketVersioningStatus.ENABLED,
                    "Versionierung muss aktiviert sein.");
            long anzahl = 0;
            for (var seite : s3.listObjectVersionsPaginator(r -> r.bucket(code.bucket(praefix)))) {
                anzahl += (long) seite.versions().size() + seite.deleteMarkers().size();
            }
            punkt(punkte, "Bucket", true,
                    "Versionen und Löschmarker: " + anzahl + (anzahl == 0 ? " (leer)." : " (nicht leer)."));
        } catch (S3Exception e) {
            if (e.statusCode() == 404) {
                punkt(punkte, "Bucket", false, "Bucket fehlt.");
                punkte.add(new Pruefpunkt("Bucket-Versionierung", "NICHT_PRUEFBAR", "Bucket fehlt."));
            } else {
                LOG.errorf("Bucketprüfung fehlgeschlagen: Status %d", e.statusCode());
                punkte.add(new Pruefpunkt("Bucket", "NICHT_PRUEFBAR", "Zugriff auf Bucket prüfen."));
                punkte.add(new Pruefpunkt("Bucket-Versionierung", "NICHT_PRUEFBAR",
                        "Zugriff auf Bucket prüfen."));
            }
        } catch (SdkClientException e) {
            LOG.errorf("Bucketprüfung fehlgeschlagen: %s", e.getClass().getSimpleName());
            punkte.add(new Pruefpunkt("Bucket", "NICHT_PRUEFBAR", "Verbindung zur Ablage prüfen."));
            punkte.add(new Pruefpunkt("Bucket-Versionierung", "NICHT_PRUEFBAR",
                    "Verbindung zur Ablage prüfen."));
        }
    }

    private void kennzahl(List<Pruefpunkt> punkte, String name, String kennzahl) {
        var gauge = kennzahlen.find(kennzahl).gauge();
        if (gauge == null) {
            punkte.add(new Pruefpunkt(name, "NICHT_PRUEFBAR", "Kennzahl des laufenden Dienstes prüfen."));
        } else if (gauge.value() == 0) {
            punkte.add(new Pruefpunkt(name, "NICHT_PRUEFBAR",
                    "Mailversand im Kommando-Prozess nicht konfiguriert."));
        } else {
            punkt(punkte, name, gauge.value() == 1, "Kennzahl des laufenden Dienstes prüfen.");
        }
    }

    private static Set<String> codes(JsonNode knoten) {
        return StreamSupport.stream(knoten.spliterator(), false).map(n -> n.path("code").asText())
                .collect(Collectors.toUnmodifiableSet());
    }

    private static boolean tabelleVorhanden(Connection db, String name) throws SQLException {
        try (PreparedStatement abfrage = db.prepareStatement("select to_regclass(?) is not null")) {
            abfrage.setString(1, name);
            try (ResultSet row = abfrage.executeQuery()) {
                row.next();
                return row.getBoolean(1);
            }
        }
    }

    private static void punkt(List<Pruefpunkt> punkte, String name, boolean ok, String begruendung) {
        punkte.add(new Pruefpunkt(name, ok ? "OK" : "FEHLT", begruendung));
    }
}
