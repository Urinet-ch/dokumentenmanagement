package ch.urinet.archiv.stapel.adapter.in.job;

import ch.urinet.archiv.gemeinsam.domain.Ursachen;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.stapel.application.StapelEmpfang;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.jboss.logging.Logger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Map;
import java.util.UUID;

/** Liest die vom SFTP-Dienst atomar bereitgestellten Alarme aus dem gemeinsamen Eingangs-Volume. */
final class SftpSitzungskontingentMarkierungen {
    private static final Logger LOG = Logger.getLogger(SftpSitzungskontingentMarkierungen.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int MAX_MARKIERUNG_BYTES = 1024;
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
                    try {
                        UUID id = idAusDateiname(datei);
                        Markierung markierung = lesen(datei, eintrag.getKey());
                        UUID erwarteteId = UUID.nameUUIDFromBytes(("sftp-sitzungskontingent:" + eintrag.getKey()
                                + ":" + markierung.zeitpunkt() + ":" + markierung.kontingent())
                                .getBytes(StandardCharsets.UTF_8));
                        if (!erwarteteId.equals(id)) {
                            throw new IOException("SFTP-Kontingentmarkierung stimmt nicht mit ihrer Kennung überein");
                        }
                        kontext.mit(eintrag.getValue(),
                                () -> empfang.sftpSitzungskontingentAlarm(id));
                        Files.delete(datei);
                        vorgemerkt++;
                    } catch (IOException | RuntimeException e) {
                        warnen(e);
                    }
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

    private static Markierung lesen(Path datei, String benutzer) throws IOException {
        BasicFileAttributes attribute = Files.readAttributes(datei, BasicFileAttributes.class,
                LinkOption.NOFOLLOW_LINKS);
        if (!attribute.isRegularFile() || attribute.size() > MAX_MARKIERUNG_BYTES) {
            throw new IOException("SFTP-Kontingentmarkierung ist keine kleine reguläre Datei");
        }
        JsonNode json;
        try (var eingabe = Files.newInputStream(datei, LinkOption.NOFOLLOW_LINKS)) {
            json = JSON.readTree(eingabe);
        }
        if (json == null || !json.isObject() || json.size() != 3
                || !json.path("benutzer").isTextual() || !json.path("zeitpunkt").isTextual()
                || !json.path("kontingent").isIntegralNumber()
                || !json.path("kontingent").canConvertToInt()
                || !benutzer.equals(json.path("benutzer").textValue())
                || !benutzer.matches("scan-[a-z0-9][a-z0-9-]{0,62}")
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

    private static void warnen(Exception e) {
        LOG.warnf("SFTP-Kontingentalarm nicht übernommen, ursache=%s", Ursachen.kette(e));
    }

    private record Markierung(Instant zeitpunkt, int kontingent) {
    }
}
