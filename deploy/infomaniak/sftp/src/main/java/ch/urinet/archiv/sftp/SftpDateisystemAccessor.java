package ch.urinet.archiv.sftp;

import org.apache.sshd.common.session.Session;
import org.apache.sshd.common.session.SessionListener;
import org.apache.sshd.server.session.ServerSession;
import org.apache.sshd.sftp.server.FileHandle;
import org.apache.sshd.sftp.server.Handle;
import org.apache.sshd.sftp.server.SftpEventListener;
import org.apache.sshd.sftp.server.SftpFileSystemAccessor;
import org.apache.sshd.sftp.server.SftpSubsystemProxy;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.Channel;
import java.nio.file.OpenOption;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.AccessDeniedException;
import java.nio.file.CopyOption;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.UserPrincipal;
import java.nio.file.DirectoryStream;
import java.nio.file.InvalidPathException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collection;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/** Begrenzter SFTP-Zugriff mit atomarem Sichtbarwerden fertig geschriebener Dateien. */
final class SftpDateisystemAccessor implements SftpFileSystemAccessor, SftpEventListener, SessionListener {

    private static final Set<String> PROFILE = Set.copyOf(ScanServer.UNTERORDNER);

    private final Path wurzel;
    private final long maxDateigroesse;
    private final int maxDateienProSitzung;
    private final long maxGesamtgroesseProSitzung;
    private final KanalOeffner kanalOeffner;
    private final NachVeroeffentlichung nachVeroeffentlichung;
    private final JsonLog log;
    private final ConcurrentMap<FileHandle, Upload> uploads = new ConcurrentHashMap<>();
    private final ConcurrentMap<Session, Sitzungskontingent> sitzungskontingente = new ConcurrentHashMap<>();
    private final Set<Path> reservierteZiele = ConcurrentHashMap.newKeySet();

    SftpDateisystemAccessor(Path wurzel, long maxDateigroesse, int maxDateienProSitzung,
            long maxGesamtgroesseProSitzung, JsonLog log, KanalOeffner kanalOeffner) {
        this(wurzel, maxDateigroesse, maxDateienProSitzung, maxGesamtgroesseProSitzung, log, kanalOeffner,
                _ -> { });
    }

    SftpDateisystemAccessor(Path wurzel, long maxDateigroesse, int maxDateienProSitzung,
            long maxGesamtgroesseProSitzung, JsonLog log, KanalOeffner kanalOeffner,
            NachVeroeffentlichung nachVeroeffentlichung) {
        this.wurzel = wurzel;
        this.maxDateigroesse = maxDateigroesse;
        this.maxDateienProSitzung = maxDateienProSitzung;
        this.maxGesamtgroesseProSitzung = maxGesamtgroesseProSitzung;
        this.log = log;
        this.kanalOeffner = kanalOeffner;
        this.nachVeroeffentlichung = nachVeroeffentlichung;
    }

    void vorbereiten(List<String> benutzer) throws IOException {
        for (String name : benutzer) {
            Path verzeichnis = wurzel.resolve(name).resolve(".sftp-staging");
            if (Files.exists(verzeichnis, LinkOption.NOFOLLOW_LINKS) && Files.isSymbolicLink(verzeichnis)) {
                throw new IOException("SFTP-Staging-Verzeichnis darf kein Link sein");
            }
            Files.createDirectories(verzeichnis);
            try (DirectoryStream<Path> alteDateien = Files.newDirectoryStream(verzeichnis)) {
                for (Path datei : alteDateien) {
                    if (Files.isDirectory(datei, LinkOption.NOFOLLOW_LINKS) && !Files.isSymbolicLink(datei)) {
                        throw new IOException("Unerwartetes Verzeichnis im SFTP-Staging");
                    }
                    Files.delete(datei);
                    log.ereignis("datei", "ergebnis", "unvollstaendig", "grund", "dienstneustart");
                }
            }
        }
    }

    @Override
    public Path resolveLocalFilePath(SftpSubsystemProxy subsystem, Path root, String remotePath)
            throws IOException, InvalidPathException {
        if (remotePath == null || remotePath.indexOf('\0') >= 0 || remotePath.indexOf('\\') >= 0
                || List.of(remotePath.split("/", -1)).contains("..")) {
            throw verweigert(remotePath);
        }
        Path basis = root.toAbsolutePath().normalize();
        Path ziel = SftpFileSystemAccessor.super.resolveLocalFilePath(subsystem, root, remotePath)
                .toAbsolutePath().normalize();
        if (!ziel.startsWith(basis)) {
            throw verweigert(remotePath);
        }
        Path relativ = basis.relativize(ziel);
        if (relativ.toString().isEmpty()) {
            return ziel;
        }
        String profil = relativ.getName(0).toString();
        if (!PROFILE.contains(profil) || relativ.getNameCount() > 2
                || (relativ.getNameCount() == 2 && !gueltigerDateiname(relativ.getName(1).toString()))) {
            throw verweigert(remotePath);
        }
        Path profilPfad = basis.resolve(profil);
        if (Files.isSymbolicLink(profilPfad) || (relativ.getNameCount() == 2 && Files.isSymbolicLink(ziel))) {
            throw verweigert(remotePath);
        }
        return ziel;
    }

    @Override
    public SeekableByteChannel openFile(SftpSubsystemProxy subsystem, FileHandle fileHandle, Path file,
            String handle, Set<? extends OpenOption> options, FileAttribute<?>... attrs) throws IOException {
        if (!options.contains(StandardOpenOption.WRITE) || options.contains(StandardOpenOption.READ)
                || options.contains(StandardOpenOption.APPEND) || options.contains(StandardOpenOption.DELETE_ON_CLOSE)
                || file.getParent() == null || !PROFILE.contains(file.getParent().getFileName().toString())) {
            throw verweigert(file.toString());
        }
        if (Files.exists(file, LinkOption.NOFOLLOW_LINKS) || !reservierteZiele.add(file)) {
            throw verweigert(file.toString());
        }
        Session sitzung = subsystem.getSession();
        Sitzungskontingent kontingent = sitzungskontingente.computeIfAbsent(sitzung,
                _ -> new Sitzungskontingent());
        if (!kontingent.dateiReservieren(maxDateienProSitzung)) {
            reservierteZiele.remove(file);
            throw verweigert(file.toString());
        }
        String benutzer = sitzung.getUsername();
        Path stagingVerzeichnis = file.getParent().getParent().resolve(".sftp-staging");
        if (Files.isSymbolicLink(stagingVerzeichnis)) {
            reservierteZiele.remove(file);
            throw verweigert(file.toString());
        }
        Path staging = stagingVerzeichnis.resolve(java.util.UUID.randomUUID() + ".part");
        SeekableByteChannel kanal;
        try {
            Files.createDirectories(stagingVerzeichnis);
            kanal = kanalOeffner.oeffnen(staging);
        } catch (IOException e) {
            reservierteZiele.remove(file);
            throw e;
        }
        Upload upload = new Upload(sitzung, kontingent, file, staging, kanal, benutzer);
        uploads.put(fileHandle, upload);
        return new BegrenzterKanal(kanal, upload);
    }

    @Override
    public DirectoryStream<Path> openDirectory(SftpSubsystemProxy subsystem,
            org.apache.sshd.sftp.server.DirectoryHandle directoryHandle, Path dir, String handle,
            LinkOption... options) throws IOException {
        return Files.newDirectoryStream(dir, path -> !path.getFileName().toString().startsWith("."));
    }

    @Override
    public void closeFile(SftpSubsystemProxy subsystem, FileHandle fileHandle, Path file, String handle,
            Channel channel, Set<? extends OpenOption> options) throws IOException {
        Upload upload = uploads.remove(fileHandle);
        if (upload == null) {
            channel.close();
            return;
        }
        boolean zielVeroeffentlicht = false;
        try {
            channel.close();
            if (upload.abgebrochen.get() || upload.sitzung.isClosing() || upload.sitzung.isClosed()) {
                if (!upload.abgebrochen.get()) {
                    upload.verwerfen("sitzungsabbruch");
                }
                protokolliereAbbruch(upload, upload.abbruchGrund);
                return;
            }
            long groesse = Files.size(upload.staging);
            upload.groesse = groesse;
            upload.groesseVorerfasst = true;
            upload.sha256 = sha256(upload.staging);
            Files.createLink(upload.ziel, upload.staging);
            zielVeroeffentlicht = true;
            nachVeroeffentlichung.ausfuehren(upload.ziel);
            try {
                Files.delete(upload.staging);
            } catch (IOException e) {
                try {
                    Files.deleteIfExists(upload.ziel);
                } catch (IOException aufraeumFehler) {
                    e.addSuppressed(aufraeumFehler);
                }
                throw e;
            }
            log.ereignis("datei", "benutzer", upload.benutzer, "unterordner",
                    upload.ziel.getParent().getFileName().toString(), "dateiname", upload.ziel.getFileName().toString(),
                    "groesse", groesse, "sha256", upload.sha256,
                    "schluesselFingerabdruck", upload.sitzung.getAttribute(Protokoll.SCHLUESSEL_FINGERABDRUCK),
                    "ergebnis", "ok");
        } catch (IOException e) {
            if (zielVeroeffentlicht) {
                try {
                    Files.deleteIfExists(upload.ziel);
                } catch (IOException aufraeumFehler) {
                    e.addSuppressed(aufraeumFehler);
                }
            }
            upload.verwerfen("schreibfehler");
            protokolliereAbbruch(upload, upload.abbruchGrund);
            throw e;
        } finally {
            reservierteZiele.remove(upload.ziel);
        }
    }

    @Override
    public void createDirectory(SftpSubsystemProxy subsystem, Path path) throws IOException {
        throw verweigert(path.toString());
    }

    @Override
    public void createLink(SftpSubsystemProxy subsystem, Path link, Path existing, boolean symbolic)
            throws IOException {
        throw verweigert(link.toString());
    }

    @Override
    public void renameFile(SftpSubsystemProxy subsystem, Path oldPath, Path newPath, Collection<CopyOption> options)
            throws IOException {
        throw verweigert(oldPath.toString());
    }

    @Override
    public void copyFile(SftpSubsystemProxy subsystem, Path source, Path target, Collection<CopyOption> options)
            throws IOException {
        throw verweigert(source.toString());
    }

    @Override
    public void removeFile(SftpSubsystemProxy subsystem, Path file, boolean directory) throws IOException {
        throw verweigert(file.toString());
    }

    @Override
    public void setFileAttribute(SftpSubsystemProxy subsystem, Path file, String view, String attribute,
            Object value, LinkOption... options) throws IOException {
        throw verweigert(file.toString());
    }

    @Override
    public void setFileOwner(SftpSubsystemProxy subsystem, Path file, java.security.Principal owner,
            LinkOption... options) throws IOException {
        throw verweigert(file.toString());
    }

    @Override
    public void setGroupOwner(SftpSubsystemProxy subsystem, Path file, java.security.Principal group,
            LinkOption... options) throws IOException {
        throw verweigert(file.toString());
    }

    @Override
    public void setFilePermissions(SftpSubsystemProxy subsystem, Path file, Set<PosixFilePermission> perms,
            LinkOption... options) throws IOException {
        throw verweigert(file.toString());
    }

    @Override
    public void setFileAccessControl(SftpSubsystemProxy subsystem, Path file,
            List<java.nio.file.attribute.AclEntry> acl, LinkOption... options) throws IOException {
        throw verweigert(file.toString());
    }

    @Override
    public void applyExtensionFileAttributes(SftpSubsystemProxy subsystem, Path file,
            Map<String, byte[]> extensions, LinkOption... options) throws IOException {
        throw verweigert(file.toString());
    }

    @Override
    public void sessionClosed(Session session) {
        for (Map.Entry<FileHandle, Upload> eintrag : uploads.entrySet()) {
            Upload upload = eintrag.getValue();
            if (upload.sitzung == session && uploads.remove(eintrag.getKey(), upload)) {
                upload.verwerfen("sitzungsabbruch");
                protokolliereAbbruch(upload, upload.abbruchGrund);
            }
        }
        sitzungskontingente.remove(session);
    }

    @Override
    public void exiting(ServerSession session, Handle handle) {
        if (handle instanceof FileHandle datei) {
            Upload upload = uploads.get(datei);
            if (upload != null) {
                upload.verwerfen("kanalabbruch");
            }
        }
    }

    @Override
    public void writing(ServerSession session, String remotePath, FileHandle fileHandle, long offset,
            byte[] data, int dataOffset, int dataLen) throws IOException {
        Upload upload = uploads.get(fileHandle);
        if (upload == null) {
            throw verweigert(remotePath);
        }
        if (upload.abgebrochen.get()) {
            throw new IOException("Schreibvorgang wurde abgebrochen");
        }
        long ende;
        try {
            ende = Math.addExact(offset, dataLen);
        } catch (ArithmeticException e) {
            upload.verwerfen("dateigroesse");
            throw new IOException("Dateigrenze überschritten", e);
        }
        if (offset < 0 || dataLen < 0 || ende > maxDateigroesse) {
            upload.verwerfen("dateigroesse");
            throw new IOException("Dateigrenze überschritten");
        }
        if (!upload.kontingent.groesseReservieren(dataLen, maxGesamtgroesseProSitzung)) {
            upload.verwerfen("sitzungsgroesse");
            throw new IOException("Sitzungsgrenze überschritten");
        }
    }

    @Override
    public void written(ServerSession session, String remotePath, FileHandle fileHandle, long offset,
            byte[] data, int dataOffset, int dataLen, Throwable thrown) {
        Upload upload = uploads.get(fileHandle);
        if (upload == null) {
            return;
        }
        if (thrown != null) {
            upload.verwerfen("schreibfehler");
        } else {
            try {
                upload.groesse = Files.size(upload.staging);
            } catch (IOException e) {
                upload.verwerfen("schreibfehler");
            }
        }
    }

    private void protokolliereAbbruch(Upload upload, String grund) {
        log.ereignis("datei", "benutzer", upload.benutzer, "unterordner",
                upload.ziel.getParent().getFileName().toString(), "dateiname", upload.ziel.getFileName().toString(),
                "groesse", upload.groesse, "sha256", upload.sha256,
                "schluesselFingerabdruck", upload.sitzung.getAttribute(Protokoll.SCHLUESSEL_FINGERABDRUCK),
                "ergebnis", "unvollstaendig", "grund", grund);
    }

    private static String sha256(Path datei) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 ist nicht verfügbar", e);
        }
        try (InputStream eingabe = Files.newInputStream(datei)) {
            byte[] puffer = new byte[8192];
            int gelesen;
            while ((gelesen = eingabe.read(puffer)) != -1) {
                digest.update(puffer, 0, gelesen);
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static boolean gueltigerDateiname(String name) {
        return !name.isBlank() && !name.equals(".") && !name.equals("..") && !name.startsWith(".");
    }

    private static AccessDeniedException verweigert(String pfad) {
        return new AccessDeniedException(pfad);
    }

    @FunctionalInterface
    interface KanalOeffner {
        SeekableByteChannel oeffnen(Path staging) throws IOException;

        static KanalOeffner dateisystem() {
            return staging -> Files.newByteChannel(staging,
                    Set.of(StandardOpenOption.WRITE, StandardOpenOption.CREATE_NEW));
        }
    }

    @FunctionalInterface
    interface NachVeroeffentlichung {
        void ausfuehren(Path ziel) throws IOException;
    }

    private static final class Sitzungskontingent {
        private final AtomicInteger dateien = new AtomicInteger();
        private final AtomicLong groesse = new AtomicLong();

        private boolean dateiReservieren(int maximum) {
            return dateien.getAndUpdate(aktuell -> aktuell < maximum ? aktuell + 1 : aktuell) < maximum;
        }

        private boolean groesseReservieren(long betrag, long maximum) {
            while (true) {
                long aktuell = groesse.get();
                long neu;
                try {
                    neu = Math.addExact(aktuell, betrag);
                } catch (ArithmeticException e) {
                    return false;
                }
                if (neu > maximum) {
                    return false;
                }
                if (groesse.compareAndSet(aktuell, neu)) {
                    return true;
                }
            }
        }
    }

    private final class Upload {
        private final Session sitzung;
        private final Sitzungskontingent kontingent;
        private final Path ziel;
        private final Path staging;
        private final SeekableByteChannel kanal;
        private final String benutzer;
        private final AtomicBoolean abgebrochen = new AtomicBoolean();
        private volatile long groesse;
        private volatile boolean groesseVorerfasst;
        private volatile String sha256;
        private volatile String abbruchGrund;

        private Upload(Session sitzung, Sitzungskontingent kontingent, Path ziel, Path staging,
                SeekableByteChannel kanal, String benutzer) {
            this.sitzung = sitzung;
            this.kontingent = kontingent;
            this.ziel = ziel;
            this.staging = staging;
            this.kanal = kanal;
            this.benutzer = benutzer;
        }

        private void verwerfen(String grund) {
            abgebrochen.set(true);
            abbruchGrund = grund;
            try {
                kanal.close();
            } catch (IOException ignored) {
                // Die Teildatei wird unabhängig vom Schliessen des Kanals entfernt.
            }
            try {
                if (!groesseVorerfasst) {
                    groesse = Files.exists(staging) ? Files.size(staging) : groesse;
                }
                Files.deleteIfExists(staging);
            } catch (IOException e) {
                log.ereignis("datei", "benutzer", benutzer, "ergebnis", "aufraeumen-fehler");
            } finally {
                reservierteZiele.remove(ziel);
            }
        }
    }

    private final class BegrenzterKanal implements SeekableByteChannel {
        private final SeekableByteChannel kanal;
        private final Upload upload;

        private BegrenzterKanal(SeekableByteChannel kanal, Upload upload) {
            this.kanal = kanal;
            this.upload = upload;
        }

        @Override
        public int read(ByteBuffer dst) throws IOException {
            throw verweigert(upload.ziel.toString());
        }

        @Override
        public int write(ByteBuffer src) throws IOException {
            long ende;
            try {
                ende = Math.addExact(kanal.position(), src.remaining());
            } catch (ArithmeticException e) {
                upload.verwerfen("dateigroesse");
                throw new IOException("Dateigrenze überschritten", e);
            }
            if (ende > maxDateigroesse) {
                upload.verwerfen("dateigroesse");
                throw new IOException("Dateigrenze überschritten");
            }
            int geschrieben = kanal.write(src);
            upload.groesse = kanal.size();
            return geschrieben;
        }

        @Override
        public long position() throws IOException {
            return kanal.position();
        }

        @Override
        public SeekableByteChannel position(long position) throws IOException {
            if (position < 0 || position > maxDateigroesse) {
                upload.verwerfen("dateigroesse");
                throw new IOException("Dateigrenze überschritten");
            }
            kanal.position(position);
            return this;
        }

        @Override
        public long size() throws IOException {
            return kanal.size();
        }

        @Override
        public SeekableByteChannel truncate(long size) throws IOException {
            if (size < 0 || size > maxDateigroesse) {
                upload.verwerfen("dateigroesse");
                throw new IOException("Dateigrenze überschritten");
            }
            kanal.truncate(size);
            upload.groesse = kanal.size();
            return this;
        }

        @Override
        public boolean isOpen() {
            return kanal.isOpen();
        }

        @Override
        public void close() throws IOException {
            kanal.close();
        }
    }
}
