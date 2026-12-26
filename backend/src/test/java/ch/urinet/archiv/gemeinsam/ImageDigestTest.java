package ch.urinet.archiv.gemeinsam;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

class ImageDigestTest {
    private static final Pattern IMAGE = Pattern.compile(
            "(?<![a-zA-Z0-9_./-])([a-z0-9][a-z0-9._/-]*(?::[0-9]+)?:[a-zA-Z0-9_][a-zA-Z0-9_.-]*)"
                    + "@(sha256:[0-9a-f]{64})(?![a-zA-Z0-9])");
    private static final Pattern FROM = Pattern.compile(
            "(?i)^\\s*FROM\\s+(?:--platform=\\S+\\s+)?(\\S+)(?:\\s+AS\\s+(\\S+))?\\s*(?:#.*)?$");
    private static final Pattern GEPINNT = Pattern.compile("[^\\s@]+@sha256:[0-9a-f]{64}");
    private static final Pattern COPY_FROM = Pattern.compile("(?i)^\\s*COPY\\s+.*?--from(?:=|\\s+)([^\\s]+)");
    private static final Pattern MOUNT_FROM = Pattern.compile("(?i)--mount=\\S*?\\bfrom=([^,\\s]+)");
    private static final Set<String> AUSGESCHLOSSENE_VERZEICHNISSE =
            Set.of(".git", "target", "node_modules", ".angular");
    // Diese Images entstehen lokal aus dem jeweiligen Projekt und werden nicht aus einer Registry bezogen.
    private static final Set<String> LOKALE_BASIS_IMAGES = Set.of("archiv:current");

    @Test
    @Tag("spec-13")
    @Tag("req-5.2")
    @Tag("mf-39")
    void gleicheImagesHabenGleicheDigests() throws IOException {
        assertThat(abweichungen(GemeinsamSchritte.REPO)).isEmpty();
    }

    @Test
    @Tag("spec-13")
    @Tag("req-5.2")
    @Tag("mf-39")
    void dockerfilesHabenGepinnteBasisImages() throws IOException {
        assertThat(dockerfileFehler(GemeinsamSchritte.REPO)).isEmpty();
    }

    @Test
    @Tag("spec-13")
    @Tag("req-5.2")
    @Tag("mf-39")
    void findetAlleFundstellenEinerAbweichung(@TempDir Path repo) throws IOException {
        String image = "beispiel/test:1";
        String ersterDigest = "sha256:" + "a".repeat(64);
        String zweiterDigest = "sha256:" + "b".repeat(64);
        Files.writeString(repo.resolve("Dockerfile"), "FROM " + image + "@" + ersterDigest + "\n");
        Files.writeString(repo.resolve("compose.yml"), "image: " + image + "@" + zweiterDigest + "\n");
        Files.writeString(repo.resolve("start.sh"), "docker run " + image + "@" + ersterDigest + "\n");
        Files.writeString(repo.resolve("start.py"), "image = '" + image + "@" + zweiterDigest + "'\n");

        assertThat(abweichungen(repo)).singleElement().asString()
                .contains(image, "Dockerfile:1", "compose.yml:1", "start.sh:1", "start.py:1",
                        ersterDigest, zweiterDigest);
    }

    @Test
    @Tag("spec-13")
    @Tag("req-5.2")
    @Tag("mf-39")
    void prueftAlleDockerfilesUndErlaubtNurBekannteStufen(@TempDir Path repo) throws IOException {
        Path deploy = Files.createDirectories(repo.resolve("deploy/neu"));
        Path backend = Files.createDirectories(repo.resolve("backend/neu"));
        Files.writeString(deploy.resolve("Dockerfile"),
                "FROM beispiel:1\nFROM basis AS weitere\nFROM docker://beispiel:1\n");
        Files.writeString(backend.resolve("Dockerfile.test"),
                "FROM archiv:current AS basis\nFROM basis AS weitere\nFROM scratch\n"
                        + "COPY --from=0 /a /b\nCOPY --from=extern:1 /a /b\n"
                        + "RUN --mount=type=bind,from=extern:2,target=/a true\n"
                        + "COPY \\\n  --from=extern:3 /a /b\n");

        assertThat(dockerfileFehler(repo)).hasSize(6)
                .anySatisfy(fehler -> assertThat(fehler).contains("deploy/neu/Dockerfile:1"))
                .anySatisfy(fehler -> assertThat(fehler).contains("deploy/neu/Dockerfile:2"))
                .anySatisfy(fehler -> assertThat(fehler).contains("deploy/neu/Dockerfile:3"))
                .anySatisfy(fehler -> assertThat(fehler).contains("backend/neu/Dockerfile.test:5"))
                .anySatisfy(fehler -> assertThat(fehler).contains("backend/neu/Dockerfile.test:6"))
                .anySatisfy(fehler -> assertThat(fehler).contains("backend/neu/Dockerfile.test:7"));
    }

    private static List<String> abweichungen(Path repo) throws IOException {
        Map<String, Map<String, List<String>>> fundstellen = new TreeMap<>();
        for (Path datei : dateien(repo)) {
            if (!istQuelldatei(datei)) {
                continue;
            }
            List<String> zeilen = Files.readAllLines(datei, StandardCharsets.UTF_8);
            for (int i = 0; i < zeilen.size(); i++) {
                String zeile = zeilen.get(i);
                if (zeile.stripLeading().startsWith("#") || zeile.stripLeading().startsWith("//")) {
                    continue;
                }
                Matcher matcher = IMAGE.matcher(zeile);
                while (matcher.find()) {
                    fundstellen.computeIfAbsent(matcher.group(1), ignoriert -> new TreeMap<>())
                            .computeIfAbsent(matcher.group(2), ignoriert -> new ArrayList<>())
                            .add(repo.relativize(datei) + ":" + (i + 1));
                }
            }
        }
        List<String> fehler = new ArrayList<>();
        fundstellen.forEach((image, digests) -> {
            if (digests.size() > 1) {
                fehler.add(image + ": " + digests);
            }
        });
        return fehler;
    }

    private static List<String> dockerfileFehler(Path repo) throws IOException {
        List<String> fehler = new ArrayList<>();
        for (Path datei : dateien(repo)) {
            Path relativ = repo.relativize(datei);
            if (relativ.getNameCount() < 2
                    || !(relativ.getName(0).toString().equals("deploy")
                    || relativ.getName(0).toString().equals("backend"))
                    || !datei.getFileName().toString().startsWith("Dockerfile")) {
                continue;
            }
            Set<String> stufen = new HashSet<>();
            int anzahlStufen = 0;
            List<String> zeilen = Files.readAllLines(datei, StandardCharsets.UTF_8);
            for (int i = 0; i < zeilen.size(); i++) {
                String zeile = zeilen.get(i);
                int zeilennummer = i + 1;
                while (zeile.stripTrailing().endsWith("\\") && i + 1 < zeilen.size()) {
                    zeile = zeile.stripTrailing();
                    zeile = zeile.substring(0, zeile.length() - 1) + " " + zeilen.get(++i).stripLeading();
                }
                if (!zeile.stripLeading().toUpperCase(Locale.ROOT).matches("FROM(?:\\s.*|$)")) {
                    Matcher copy = COPY_FROM.matcher(zeile);
                    if (copy.find() && !bekannteBasis(copy.group(1), stufen, anzahlStufen)) {
                        fehler.add(relativ + ":" + zeilennummer + " Quelle ohne Digest: " + copy.group(1));
                    }
                    if (zeile.stripLeading().toUpperCase(Locale.ROOT).startsWith("RUN ")) {
                        Matcher mount = MOUNT_FROM.matcher(zeile);
                        while (mount.find()) {
                            if (!bekannteBasis(mount.group(1), stufen, anzahlStufen)) {
                                fehler.add(relativ + ":" + zeilennummer + " Quelle ohne Digest: " + mount.group(1));
                            }
                        }
                    }
                    continue;
                }
                Matcher from = FROM.matcher(zeile);
                if (!from.matches()) {
                    fehler.add(relativ + ":" + zeilennummer + " Ungültige FROM-Anweisung");
                    continue;
                }
                String basis = from.group(1);
                if (!basis.equals("scratch") && !bekannteBasis(basis, stufen, anzahlStufen)) {
                    fehler.add(relativ + ":" + zeilennummer + " Basis ohne Digest: " + basis);
                }
                if (from.group(2) != null) {
                    stufen.add(from.group(2).toLowerCase(Locale.ROOT));
                }
                anzahlStufen++;
            }
        }
        return fehler;
    }

    private static boolean bekannteBasis(String basis, Set<String> stufen, int anzahlStufen) {
        return GEPINNT.matcher(basis).matches() || stufen.contains(basis.toLowerCase(Locale.ROOT))
                || LOKALE_BASIS_IMAGES.contains(basis)
                || java.util.stream.IntStream.range(0, anzahlStufen).anyMatch(i -> basis.equals(Integer.toString(i)));
    }

    private static boolean istQuelldatei(Path datei) {
        String name = datei.getFileName().toString();
        return name.startsWith("Dockerfile") || name.endsWith(".yml") || name.endsWith(".yaml")
                || name.endsWith(".sh") || name.endsWith(".bash") || name.endsWith(".py") || name.endsWith(".java");
    }

    private static List<Path> dateien(Path repo) throws IOException {
        List<Path> dateien = new ArrayList<>();
        Files.walkFileTree(repo, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path verzeichnis, BasicFileAttributes attribute) {
                return AUSGESCHLOSSENE_VERZEICHNISSE.contains(verzeichnis.getFileName().toString())
                        ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path datei, BasicFileAttributes attribute) {
                if (attribute.isRegularFile()) {
                    dateien.add(datei);
                }
                return FileVisitResult.CONTINUE;
            }
        });
        return dateien;
    }
}
