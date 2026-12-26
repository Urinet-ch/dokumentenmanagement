package ch.urinet.archiv.stapel.adapter.in.job;

import ch.urinet.archiv.gemeinsam.domain.Ursachen;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.stapel.application.StapelEmpfang;
import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.jboss.logging.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;

/** Liest die vom SFTP-Dienst atomar bereitgestellten Alarme aus dem gemeinsamen Eingangs-Volume. */
final class SftpSitzungskontingentMarkierungen {
    private static final Logger LOG = Logger.getLogger(SftpSitzungskontingentMarkierungen.class);
    private static final ObjectMapper JSON = new ObjectMapper(JsonFactory.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .build()).enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    private static final int MAX_MARKIERUNG_BYTES = 1024;
    private static final Duration MAX_ALTER = Duration.ofHours(24);
    private static final Duration MAX_ZUKUNFT = Duration.ofMinutes(5);
    private static final String VERZEICHNIS = ".sftp-alarme";

    private final Path wurzel;
    private final Map<String, MandantCode> zuordnung;
    private final StapelEmpfang empfang;
    private final MandantKontext kontext;

    SftpSitzungskontingentMarkierungen(Path wurzel, Map<String, MandantCode> zuordnung, StapelEmpfang empfang,
                                       MandantKontext kontext) {
        this.wurzel = wurzel.toAbsolutePath().normalize();
        this.zuordnung = Map.copyOf(zuordnung);
        this.empfang = empfang;
        this.kontext = kontext;
    }

    int verarbeiten() throws IOException {
        return verarbeiten(Instant.now());
    }

    int verarbeiten(Instant jetzt) throws IOException {
        Path alarme = wurzel.resolve(VERZEICHNIS);
        if (!Files.exists(alarme, LinkOption.NOFOLLOW_LINKS)) {
            return 0;
        }
        if (!Files.isDirectory(alarme, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("SFTP-Kontingentalarmverzeichnis fehlt oder ist ein Link");
        }
        int vorgemerkt = 0;
        for (Map.Entry<String, MandantCode> eintrag : zuordnung.entrySet()) {
            Path benutzerOrdner = alarme.resolve(eintrag.getKey());
            if (!Files.exists(benutzerOrdner, LinkOption.NOFOLLOW_LINKS)) {
                continue;
            }
            if (!Files.isDirectory(benutzerOrdner, LinkOption.NOFOLLOW_LINKS)) {
                warnen(new IOException("SFTP-Kontingentmarkierungsverzeichnis fehlt oder ist ein Link"));
                continue;
            }
            try (var markierungen = Files.newDirectoryStream(benutzerOrdner, "*.json")) {
                for (Path datei : markierungen) {
                    UUID id;
                    Markierung markierung;
                    try {
                        id = idAusDateiname(datei);
                        markierung = lesen(datei, eintrag.getKey());
                        if (markierung.zeitpunkt().isBefore(jetzt.minus(MAX_ALTER))
                                || markierung.zeitpunkt().isAfter(jetzt.plus(MAX_ZUKUNFT))) {
                            throw new IOException("SFTP-Kontingentmarkierung liegt ausserhalb des Zeitfensters");
                        }
                        UUID erwarteteId = id(eintrag.getKey(), markierung.zeitpunkt());
                        if (!erwarteteId.equals(id)) {
                            throw new IOException("SFTP-Kontingentmarkierung stimmt nicht mit ihrer Kennung überein");
                        }
                    } catch (IOException | RuntimeException e) {
                        verwerfen(datei, e);
                        continue;
                    }
                    try {
                        kontext.mit(eintrag.getValue(),
                                () -> empfang.sftpSitzungskontingentAlarm(id));
                        vorgemerkt++;
                    } catch (RuntimeException e) {
                        warnen(e);
                        break;
                    }
                    try {
                        Files.deleteIfExists(datei);
                    } catch (IOException e) {
                        warnen(e);
                    }
                    break;
                }
            }
        }
        return vorgemerkt;
    }

    private static UUID idAusDateiname(Path datei) {
        String name = datei.getFileName().toString();
        if (!name.endsWith(".json")) {
            throw new IllegalArgumentException("Ungültiger Dateiname der SFTP-Kontingentmarkierung");
        }
        return UUID.fromString(name.substring(0, name.length() - ".json".length()));
    }

    private static UUID id(String benutzer, Instant zeitpunkt) {
        String stundenschluessel = zeitpunkt.truncatedTo(ChronoUnit.HOURS).toString();
        return UUID.nameUUIDFromBytes(("sftp-sitzungskontingent:" + benutzer + ":" + stundenschluessel)
                .getBytes(StandardCharsets.UTF_8));
    }

    private static Markierung lesen(Path datei, String benutzer) throws IOException {
        BasicFileAttributes attribute = Files.readAttributes(datei, BasicFileAttributes.class,
                LinkOption.NOFOLLOW_LINKS);
        if (!attribute.isRegularFile()) {
            throw new IOException("SFTP-Kontingentmarkierung ist keine reguläre Datei");
        }
        byte[] inhalt;
        try (InputStream eingabe = Files.newInputStream(datei, LinkOption.NOFOLLOW_LINKS)) {
            inhalt = eingabe.readNBytes(MAX_MARKIERUNG_BYTES + 1);
        }
        if (inhalt.length > MAX_MARKIERUNG_BYTES) {
            throw new IOException("SFTP-Kontingentmarkierung ist zu gross");
        }
        JsonNode json = JSON.readTree(inhalt);
        if (json == null || !json.isObject() || json.size() != 3
                || !json.path("benutzer").isTextual() || !json.path("zeitpunkt").isTextual()
                || !json.path("kontingent").isIntegralNumber()
                || !json.path("kontingent").canConvertToInt()
                || !benutzer.equals(json.path("benutzer").textValue())
                || json.path("kontingent").intValue() < 1) {
            throw new IOException("SFTP-Kontingentmarkierung hat ungültige Felder");
        }
        try {
            return new Markierung(Instant.parse(json.path("zeitpunkt").textValue()),
                    json.path("kontingent").intValue());
        } catch (DateTimeParseException e) {
            throw new IOException("SFTP-Kontingentmarkierung hat einen ungültigen Zeitpunkt", e);
        }
    }

    private static void verwerfen(Path datei, Exception ursache) {
        warnen(ursache);
        try {
            Files.deleteIfExists(datei);
        } catch (IOException e) {
            warnen(e);
        }
    }

    private static void warnen(Exception e) {
        LOG.warnf("SFTP-Kontingentalarm nicht übernommen, ursache=%s", Ursachen.kette(e));
    }

    private record Markierung(Instant zeitpunkt, int kontingent) {
    }
}
