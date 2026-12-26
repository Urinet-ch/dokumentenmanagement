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
import java.nio.channels.Channels;
import java.nio.channels.SeekableByteChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.SecureDirectoryStream;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributeView;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.EnumMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/** Liest die vom SFTP-Dienst atomar bereitgestellten Alarme aus dem gemeinsamen Eingangs-Volume. */
final class SftpSitzungskontingentMarkierungen {
    private static final Logger LOG = Logger.getLogger(SftpSitzungskontingentMarkierungen.class);
    private static final ObjectMapper JSON = new ObjectMapper(JsonFactory.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .build()).enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    private static final int MAX_MARKIERUNG_BYTES = 1024;
    private static final int MAX_DATEIEN_PRO_TAKT = 20;
    private static final Duration MAX_ALTER = Duration.ofMinutes(65);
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
        try (DirectoryStream<Path> alarmVerzeichnis = Files.newDirectoryStream(alarme)) {
            SecureDirectoryStream<Path> sichererAlarmOrdner = sichererStream(alarmVerzeichnis);
            for (Map.Entry<String, MandantCode> eintrag : zuordnung.entrySet()) {
                Path benutzerOrdner = alarme.resolve(eintrag.getKey());
                if (!Files.exists(benutzerOrdner, LinkOption.NOFOLLOW_LINKS)) {
                    continue;
                }
                if (!Files.isDirectory(benutzerOrdner, LinkOption.NOFOLLOW_LINKS)) {
                    warnen(new IOException("SFTP-Kontingentmarkierungsverzeichnis fehlt oder ist ein Link"));
                    continue;
                }
                try (DirectoryStream<Path> benutzerVerzeichnis = sichererAlarmOrdner == null
                        ? Files.newDirectoryStream(benutzerOrdner)
                        : sichererAlarmOrdner.newDirectoryStream(Path.of(eintrag.getKey()),
                                LinkOption.NOFOLLOW_LINKS)) {
                    vorgemerkt += verarbeiten(eintrag, benutzerOrdner, benutzerVerzeichnis, jetzt);
                } catch (IOException e) {
                    warnen(e);
                }
            }
        }
        return vorgemerkt;
    }

    private int verarbeiten(Map.Entry<String, MandantCode> eintrag, Path benutzerOrdner,
                            DirectoryStream<Path> benutzerVerzeichnis, Instant jetzt) {
        SecureDirectoryStream<Path> sichererBenutzerOrdner = sichererStream(benutzerVerzeichnis);
        EnumMap<Grund, Integer> gruende = new EnumMap<>(Grund.class);
        Set<String> ursachen = new TreeSet<>();
        int geprueft = 0;
        int vorgemerkt = 0;
        Iterator<Path> dateien = benutzerVerzeichnis.iterator();
        while (dateien.hasNext() && geprueft < MAX_DATEIEN_PRO_TAKT) {
            Path dateiname = dateien.next().getFileName();
            Path relativ = Path.of(dateiname.toString());
            Path datei = benutzerOrdner.resolve(relativ);
            geprueft++;

            if (!dateiname.toString().endsWith(".json")) {
                try {
                    BasicFileAttributes attribute = attribute(relativ, datei, sichererBenutzerOrdner);
                    if (!attribute.isDirectory()) {
                        loeschen(relativ, datei, sichererBenutzerOrdner);
                        verwerfen(gruende, ursachen, Grund.ENDUNG, new IOException("SFTP-Markierung ohne JSON-Endung"));
                    }
                } catch (IOException e) {
                    verwerfen(gruende, ursachen, Grund.DATEIZUGRIFF, e);
                }
                continue;
            }

            UUID id;
            try {
                id = idAusDateiname(dateiname);
            } catch (IllegalArgumentException e) {
                verwerfen(relativ, datei, sichererBenutzerOrdner, gruende, ursachen, Grund.DATEINAME, e);
                continue;
            }

            Markierung markierung;
            try {
                markierung = lesen(relativ, datei, sichererBenutzerOrdner, eintrag.getKey());
                if (markierung.zeitpunkt().isBefore(jetzt.minus(MAX_ALTER))
                        || markierung.zeitpunkt().isAfter(jetzt.plus(MAX_ZUKUNFT))) {
                    throw new MarkierungsFehler(Grund.ZEITFENSTER);
                }
                UUID erwarteteId = id(eintrag.getKey(), markierung.zeitpunkt());
                if (!erwarteteId.equals(id)) {
                    throw new MarkierungsFehler(Grund.KENNUNG);
                }
            } catch (MarkierungsFehler e) {
                verwerfen(relativ, datei, sichererBenutzerOrdner, gruende, ursachen, e.grund, e);
                continue;
            }

            try {
                kontext.mit(eintrag.getValue(), () -> empfang.sftpSitzungskontingentAlarm(id));
                vorgemerkt++;
            } catch (RuntimeException e) {
                warnen("SFTP-Kontingentalarm konnte nicht vorgemerkt werden", e);
                break;
            }
            try {
                loeschen(relativ, datei, sichererBenutzerOrdner);
            } catch (IOException e) {
                warnen("SFTP-Kontingentmarkierung konnte nicht entfernt werden", e);
            }
            break;
        }

        boolean pruefgrenzeErreicht = geprueft == MAX_DATEIEN_PRO_TAKT && dateien.hasNext();
        if (!gruende.isEmpty() || pruefgrenzeErreicht) {
            warnenVerworfen(geprueft, gruende, ursachen, pruefgrenzeErreicht);
        }
        return vorgemerkt;
    }

    private static UUID idAusDateiname(Path datei) {
        String name = datei.toString();
        if (!name.endsWith(".json")) {
            throw new IllegalArgumentException("Ungültige JSON-Endung");
        }
        try {
            return UUID.fromString(name.substring(0, name.length() - ".json".length()));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Ungültige UUID", e);
        }
    }

    private static UUID id(String benutzer, Instant zeitpunkt) {
        String stundenschluessel = zeitpunkt.truncatedTo(ChronoUnit.HOURS).toString();
        return UUID.nameUUIDFromBytes(("sftp-sitzungskontingent:" + benutzer + ":" + stundenschluessel)
                .getBytes(StandardCharsets.UTF_8));
    }

    private static Markierung lesen(Path relativ, Path datei, SecureDirectoryStream<Path> ordner, String benutzer)
            throws MarkierungsFehler {
        byte[] inhalt;
        try {
            BasicFileAttributes attribute = attribute(relativ, datei, ordner);
            if (!attribute.isRegularFile()) {
                throw new MarkierungsFehler(Grund.DATEITYP);
            }
            if (attribute.size() > MAX_MARKIERUNG_BYTES) {
                throw new MarkierungsFehler(Grund.DATEIGROESSE);
            }
            Set<OpenOption> optionen = Set.of(StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS);
            try (SeekableByteChannel kanal = ordner == null
                    ? Files.newByteChannel(datei, optionen)
                    : ordner.newByteChannel(relativ, optionen);
                 InputStream eingabe = Channels.newInputStream(kanal)) {
                BasicFileAttributes geoeffnet = attribute(relativ, datei, ordner);
                if (!geoeffnet.isRegularFile()) {
                    throw new MarkierungsFehler(Grund.DATEITYP);
                }
                if (geoeffnet.size() > MAX_MARKIERUNG_BYTES) {
                    throw new MarkierungsFehler(Grund.DATEIGROESSE);
                }
                inhalt = eingabe.readNBytes(MAX_MARKIERUNG_BYTES + 1);
            }
        } catch (MarkierungsFehler e) {
            throw e;
        } catch (IOException e) {
            throw new MarkierungsFehler(Grund.DATEIZUGRIFF, e);
        }
        if (inhalt.length > MAX_MARKIERUNG_BYTES) {
            throw new MarkierungsFehler(Grund.DATEIGROESSE);
        }

        JsonNode json;
        try {
            json = JSON.readTree(inhalt);
        } catch (IOException e) {
            throw new MarkierungsFehler(Grund.JSON, e);
        }
        if (json == null || !json.isObject() || json.size() != 3
                || !json.path("benutzer").isTextual() || !json.path("zeitpunkt").isTextual()
                || !json.path("kontingent").isIntegralNumber()
                || !json.path("kontingent").canConvertToInt()
                || !benutzer.equals(json.path("benutzer").textValue())
                || json.path("kontingent").intValue() < 1) {
            throw new MarkierungsFehler(Grund.FELDER);
        }
        try {
            return new Markierung(Instant.parse(json.path("zeitpunkt").textValue()),
                    json.path("kontingent").intValue());
        } catch (DateTimeParseException e) {
            throw new MarkierungsFehler(Grund.ZEITPUNKT, e);
        }
    }

    private static BasicFileAttributes attribute(Path relativ, Path datei, SecureDirectoryStream<Path> ordner)
            throws IOException {
        if (ordner == null) {
            return Files.readAttributes(datei, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        }
        return ordner.getFileAttributeView(relativ, BasicFileAttributeView.class, LinkOption.NOFOLLOW_LINKS)
                .readAttributes();
    }

    private static void verwerfen(Path relativ, Path datei, SecureDirectoryStream<Path> ordner,
                                  EnumMap<Grund, Integer> gruende, Set<String> ursachen, Grund grund,
                                  Throwable ursache) {
        verwerfen(gruende, ursachen, grund, ursache);
        try {
            loeschen(relativ, datei, ordner);
        } catch (IOException e) {
            if (!(e instanceof java.nio.file.NoSuchFileException)) {
                verwerfen(gruende, ursachen, Grund.LOESCHEN, e);
            }
        }
    }

    private static void verwerfen(EnumMap<Grund, Integer> gruende, Set<String> ursachen, Grund grund,
                                  Throwable ursache) {
        gruende.merge(grund, 1, Integer::sum);
        ursachen.add(Ursachen.kette(ursache));
    }

    private static void loeschen(Path relativ, Path datei, SecureDirectoryStream<Path> ordner) throws IOException {
        if (ordner == null) {
            Files.deleteIfExists(datei);
        } else {
            ordner.deleteFile(relativ);
        }
    }

    private static void warnenVerworfen(int geprueft, EnumMap<Grund, Integer> gruende, Set<String> ursachen,
                                        boolean pruefgrenzeErreicht) {
        int verworfen = gruende.entrySet().stream()
                .filter(eintrag -> eintrag.getKey() != Grund.LOESCHEN)
                .mapToInt(Map.Entry::getValue)
                .sum();
        String grundText = gruende.entrySet().stream()
                .map(eintrag -> eintrag.getKey().name() + "=" + eintrag.getValue())
                .collect(java.util.stream.Collectors.joining(","));
        String ursachenText = ursachen.isEmpty() ? "-" : String.join(",", ursachen);
        LOG.warnf("SFTP-Kontingentmarkierungen geprüft=%d, verworfen=%d, gruende=%s, ursachen=%s, pruefgrenze=%s",
                geprueft, verworfen, grundText, ursachenText, pruefgrenzeErreicht);
    }

    private static SecureDirectoryStream<Path> sichererStream(DirectoryStream<Path> stream) {
        if (!(stream instanceof SecureDirectoryStream<?> sicher)) {
            return null;
        }
        @SuppressWarnings("unchecked")
        SecureDirectoryStream<Path> sichererStream = (SecureDirectoryStream<Path>) sicher;
        return sichererStream;
    }

    private static void warnen(Exception e) {
        warnen("SFTP-Kontingentalarm nicht übernommen", e);
    }

    private static void warnen(String meldung, Exception e) {
        LOG.warnf("%s, ursache=%s", meldung, Ursachen.ketteMitMeldung(e));
    }

    private enum Grund {
        DATEINAME,
        DATEITYP,
        DATEIGROESSE,
        DATEIZUGRIFF,
        ENDUNG,
        FELDER,
        JSON,
        KENNUNG,
        LOESCHEN,
        ZEITFENSTER,
        ZEITPUNKT
    }

    private static final class MarkierungsFehler extends IOException {
        private static final long serialVersionUID = 1L;
        private final Grund grund;

        private MarkierungsFehler(Grund grund) {
            super(grund.name());
            this.grund = grund;
        }

        private MarkierungsFehler(Grund grund, Throwable ursache) {
            super(grund.name(), ursache);
            this.grund = grund;
        }
    }

    private record Markierung(Instant zeitpunkt, int kontingent) {
    }
}
