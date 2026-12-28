package ch.urinet.archiv.sicherheit.adapter.in.start;

import ch.urinet.archiv.gemeinsam.application.WerkzeugBetriebsart;
import ch.urinet.archiv.gemeinsam.domain.WertefreieMeldung;
import io.quarkus.runtime.ExecutionMode;
import io.smallrye.config.ConfigSourceInterceptor;
import io.smallrye.config.ConfigSourceInterceptorContext;
import io.smallrye.config.ConfigValue;
import io.smallrye.config.Priorities;
import jakarta.annotation.Priority;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * Fail closed für Secret-Dateien (tech.md Regel 7, design.md «Secrets und Konfiguration»), schon in der
 * Konfigurationsphase: Liest Quarkus in RUNTIME_INIT einen Zugang aus {@link #ZIELE} (Agroal, Liquibase, S3, Manifest,
 * API-Token-Prüfung), prüft der Interceptor vorher alle Pflicht-Dateien. Jeder Schlüssel aus
 * {@code archiv.secrets.pflicht} muss aus einer Datei unter
 * {@code smallrye.config.source.file.locations} kommen und darf nicht leer sein; {@code archiv.secrets.pflicht-migration}
 * nur für die Migration und bei Bedarf für ein Admin-Kommando. Zusätzlich muss der Zugang selbst aus der
 * Datei stammen: Ein Wert aus Umgebungsvariable oder Systemproperty statt {@code ${<datei>}} zählt nicht. Sonst bricht
 * der Start ab, bevor Liquibase, Agroal oder der S3-Client etwas tun; die Meldung nennt nur Dateinamen, keine Werte.
 */
@Priority(Priorities.APPLICATION + 100)
public class SecretPruefung implements ConfigSourceInterceptor {

    static final String PFLICHT = "archiv.secrets.pflicht";
    static final String PFLICHT_MIGRATION = "archiv.secrets.pflicht-migration";
    static final String KOMMANDO_API_TOKEN_AKTIV = "archiv.kommando.api-token-aktiv";
    static final String MIGRIEREN = "quarkus.liquibase.migrate-at-start";
    static final String GETRENNTE_MIGRATION = "archiv.db.migration-separat";
    static final String ADMIN_URL = "archiv.verwaltung.keycloak.basis-url";
    /** Zugang → Secret-Datei, aus der er in {@code prod} kommen muss. */
    static final Map<String, String> ZIELE = Map.of(
            "quarkus.datasource.password", "archiv_db_app",
            "quarkus.liquibase.password", "archiv_db_owner",
            "quarkus.s3.aws.credentials.static-provider.access-key-id", "s3_app_zugang_id",
            "quarkus.s3.aws.credentials.static-provider.secret-access-key", "s3_app_zugang_geheimnis",
            "archiv.manifest.schluessel", "archiv_manifest_key",
            "archiv.api-token.pepper-datei", "archiv_api_token_pepper",
            "archiv.verwaltung.keycloak.client-secret", "keycloak_verwaltung_secret",
            "archiv.verwaltung.namenssperre-salz", "namenssperre_salz");
    private static final String DATEI_QUELLE = "FileSystemConfigSource[";
    private static final String FEHLT = "Secret-Datei fehlt, ist leer oder wird übersteuert: ";
    private static final String HINWEIS = ". Datei im Verzeichnis aus smallrye.config.source.file.locations ablegen,"
            + " Umgebungsvariablen und Systemproperties für den Zugang entfernen und neu starten.";
    /** SmallRye meldet die Ausnahme als {@code toString()}, also mit Klassennamen davor. */
    private static final Pattern MELDUNG = Pattern.compile("(" + Pattern.quote(SecretFehlt.class.getName() + ": ")
            + ")?" + Pattern.quote(FEHLT) + "[a-z0-9_]+(, [a-z0-9_]+)*" + Pattern.quote(HINWEIS));

    private final BooleanSupplier aktiv;

    public SecretPruefung() {
        this(SecretPruefung::laufzeit);
    }

    SecretPruefung(BooleanSupplier aktiv) {
        this.aktiv = aktiv;
    }

    @Override
    public ConfigValue getValue(ConfigSourceInterceptorContext context, String name) {
        if (ZIELE.containsKey(name) && aktiv.getAsBoolean()) {
            pruefen(context::proceed, name);
        }
        return context.proceed(name);
    }

    /** Nur zur Laufzeit; beim Build (Augmentation) gibt es {@code /run/secrets} nicht. */
    private static boolean laufzeit() {
        ExecutionMode modus = ExecutionMode.current();
        return modus == ExecutionMode.RUNTIME_INIT || modus == ExecutionMode.RUNNING;
    }

    private static void pruefen(Function<String, ConfigValue> lesen, String angefragt) {
        Set<String> pflicht = new LinkedHashSet<>(werte(lesen, PFLICHT));
        ConfigValue migrieren = lesen.apply(MIGRIEREN);
        ConfigValue getrennteMigration = lesen.apply(GETRENNTE_MIGRATION);
        boolean separat = getrennteMigration != null && Boolean.parseBoolean(getrennteMigration.getValue());
        List<String> rollen = werte(lesen, "archiv.rolle");
        ConfigValue profil = lesen.apply("quarkus.profile");
        boolean werkzeugKommando = WerkzeugBetriebsart.istWerkzeugKommando(
                WerkzeugBetriebsart.profile(profil == null ? null : profil.getValue()), rollen);
        if (werkzeugKommando) {
            pflicht.removeAll(List.of("s3_app_zugang_id", "s3_app_zugang_geheimnis", "archiv_api_token_pepper"));
        }
        ConfigValue ohneEigentuemer = lesen.apply("archiv.db.kommando-ohne-eigentuemer");
        boolean kommandoOhneEigentuemer = rollen.equals(List.of("kommando")) && ohneEigentuemer != null
                && Boolean.parseBoolean(ohneEigentuemer.getValue());
        boolean startetMigration = migrieren != null && Boolean.parseBoolean(migrieren.getValue())
                && (!separat || rollen.size() == 1 && rollen.contains("migration"));
        boolean brauchtEigentuemer = startetMigration
                || separat && "quarkus.liquibase.password".equals(angefragt)
                && rollen.size() == 1 && rollen.contains("kommando") && !kommandoOhneEigentuemer;
        if (brauchtEigentuemer) {
            pflicht.addAll(werte(lesen, PFLICHT_MIGRATION));
        }
        ConfigValue kommandoApiTokenAktiv = lesen.apply(KOMMANDO_API_TOKEN_AKTIV);
        boolean tokenRolle = !werkzeugKommando && (rollen.contains("api") || (rollen.contains("kommando")
                && (kommandoApiTokenAktiv == null || kommandoApiTokenAktiv.getValue() == null
                || !kommandoApiTokenAktiv.getValue().equalsIgnoreCase("false"))));
        if (tokenRolle && !pflicht.isEmpty()) {
            pflicht.add("archiv_db_app");
            pflicht.add("archiv_api_token_pepper");
        }
        // Pflicht erst, wenn die Admin-Adresse gesetzt ist (Spec 06, 19.3); ohne sie meldet der Adapter «nicht erreichbar».
        if (!pflicht.isEmpty() && !werte(lesen, ADMIN_URL).isEmpty()
                && rollen.stream().anyMatch(rolle -> rolle.equals("api") || rolle.equals("kommando"))) {
            pflicht.add("keycloak_verwaltung_secret");
        }
        if (pflicht.isEmpty()) {
            return;
        }
        Set<String> fehlend = new LinkedHashSet<>();
        pflicht.stream().filter(datei -> !ausDatei(lesen.apply(datei))).forEach(fehlend::add);
        ZIELE.forEach((ziel, datei) -> {
            if (pflicht.contains(datei) && !ausDatei(datei, lesen.apply(ziel))) {
                fehlend.add(datei);
            }
        });
        if (!fehlend.isEmpty()) {
            throw new SecretFehlt(fehlend.stream().sorted().toList());
        }
    }

    /**
     * {@code true}, wenn {@code meldung} die Form einer Meldung dieser Prüfung hat: fester Text und dazwischen nur
     * Dateinamen aus Kleinbuchstaben, Ziffern und Unterstrich. SmallRye gibt Fehler der Konfigurationsphase nur als Text
     * weiter; so erkennt {@code ArchivMain}, welcher davon auf stderr darf (SR-B14-08).
     */
    public static boolean eigeneMeldung(String meldung) {
        return meldung != null && MELDUNG.matcher(meldung).matches();
    }

    /**
     * Die Meldung nennt nur die Namen der Secret-Dateien, weder Werte noch das Verzeichnis, und geht so auch beim
     * Startfehler auf stderr (SR-B14-08).
     */
    static final class SecretFehlt extends IllegalStateException implements WertefreieMeldung {

        SecretFehlt(List<String> dateien) {
            super(FEHLT + String.join(", ", dateien) + HINWEIS);
        }
    }

    private static List<String> werte(Function<String, ConfigValue> lesen, String name) {
        ConfigValue wert = lesen.apply(name);
        if (wert == null || wert.getValue() == null) {
            return List.of();
        }
        return Arrays.stream(wert.getValue().split(",")).map(String::trim).filter(teil -> !teil.isEmpty()).toList();
    }

    private static boolean ausDatei(ConfigValue wert) {
        return wert != null && wert.getValue() != null && !wert.getValue().isBlank()
                && wert.getSourceName() != null && wert.getSourceName().startsWith(DATEI_QUELLE);
    }

    /** Der Zugang stammt aus der Datei: direkt oder genau als {@code ${<datei>}}, egal aus welcher Quelle der Verweis kommt. */
    private static boolean ausDatei(String datei, ConfigValue ziel) {
        if (ziel == null) {
            return false;
        }
        String roh = ziel.getRawValue() != null ? ziel.getRawValue() : ziel.getValue();
        String referenz = roh == null ? null : roh.trim();
        return ausDatei(ziel) || ("${" + datei + "}").equals(referenz)
                || ((datei.equals("keycloak_verwaltung_secret") || datei.equals("archiv_api_token_pepper")
                        || datei.equals("namenssperre_salz"))
                        && ("${" + datei + ":}").equals(referenz));
    }
}
