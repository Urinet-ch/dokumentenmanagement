package ch.urinet.archiv.sftp;

import org.apache.sshd.common.AttributeRepository;
import org.apache.sshd.common.config.keys.KeyUtils;
import org.apache.sshd.common.file.virtualfs.VirtualFileSystemFactory;
import org.apache.sshd.common.keyprovider.FileKeyPairProvider;
import org.apache.sshd.common.keyprovider.KeyPairProvider;
import org.apache.sshd.common.session.Session;
import org.apache.sshd.common.session.SessionListener;
import org.apache.sshd.core.CoreModuleProperties;
import org.apache.sshd.server.SshServer;
import org.apache.sshd.server.auth.pubkey.UserAuthPublicKeyFactory;
import org.apache.sshd.server.forward.RejectAllForwardingFilter;
import org.apache.sshd.sftp.server.SftpSubsystemFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.PublicKey;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Semaphore;
import java.util.function.LongSupplier;

/**
 * Baut den SSH-Server des Scan-Eingangs (Spec 09, design.md Abschnitt 1, Requirements 1.2 und 1.3): nur das Subsystem
 * SFTP, keine Shell- und keine Command-Factory, Weiterleitungen abgelehnt, Anmeldung nur mit öffentlichem Schlüssel,
 * Host-Schlüssel nur aus der Datei, je Benutzer eine virtuelle Wurzel mit den Unterordnern des Scanners.
 */
public final class ScanServer {

    /** Unterordner je Scanprofil (Requirement 1.3); {@code fehler} schreibt nur der Worker. */
    public static final List<String> UNTERORDNER = List.of("stapel", "einzeln", "glas");
    private static final AttributeRepository.AttributeKey<Boolean> FEHLVERSUCH_VERBUCHT =
            new AttributeRepository.AttributeKey<>();
    private static final AttributeRepository.AttributeKey<String> ZAEHLER_BENUTZER =
            new AttributeRepository.AttributeKey<>();
    private static final AttributeRepository.AttributeKey<Boolean> SITZUNG_RESERVIERT =
            new AttributeRepository.AttributeKey<>();
    private static final AttributeRepository.AttributeKey<Boolean> SITZUNG_KONTINGENT_GEPRUEFT =
            new AttributeRepository.AttributeKey<>();

    private ScanServer() {
    }

    /** Der gebaute, noch nicht gestartete Server und seine Scan-Benutzer. */
    public record Eingang(SshServer server, List<String> benutzer) {
    }

    public static Eingang bauen(Konfiguration konfiguration, JsonLog log)
            throws IOException, GeneralSecurityException {
        return bauen(konfiguration, log, SftpDateisystemAccessor.KanalOeffner.dateisystem(), _ -> { });
    }

    static Eingang bauen(Konfiguration konfiguration, JsonLog log,
            SftpDateisystemAccessor.KanalOeffner kanalOeffner) throws IOException, GeneralSecurityException {
        return bauen(konfiguration, log, kanalOeffner, _ -> { });
    }

    static Eingang bauen(Konfiguration konfiguration, JsonLog log,
            SftpDateisystemAccessor.KanalOeffner kanalOeffner,
            SftpDateisystemAccessor.NachVeroeffentlichung nachVeroeffentlichung)
            throws IOException, GeneralSecurityException {
        return bauen(konfiguration, log, kanalOeffner, nachVeroeffentlichung, Clock.systemUTC());
    }

    static Eingang bauen(Konfiguration konfiguration, JsonLog log,
            SftpDateisystemAccessor.KanalOeffner kanalOeffner,
            SftpDateisystemAccessor.NachVeroeffentlichung nachVeroeffentlichung, Clock uhr)
            throws IOException, GeneralSecurityException {
        return bauen(konfiguration, log, kanalOeffner, nachVeroeffentlichung, uhr, System::nanoTime);
    }

    static Eingang bauen(Konfiguration konfiguration, JsonLog log,
            SftpDateisystemAccessor.KanalOeffner kanalOeffner,
            SftpDateisystemAccessor.NachVeroeffentlichung nachVeroeffentlichung, Clock uhr,
            LongSupplier monotoneZeit) throws IOException, GeneralSecurityException {
        Map<String, List<PublicKey>> schluessel = SchluesselDatei.lesen(konfiguration.schluesselDatei());
        List<KeyPair> hostSchluessel = hostSchluessel(konfiguration.hostSchluessel());

        SshServer server = SshServer.setUpDefaultServer();
        server.setPort(konfiguration.port());
        server.setKeyPairProvider(KeyPairProvider.wrap(hostSchluessel));
        CoreModuleProperties.IDLE_TIMEOUT.set(server, konfiguration.sitzungsLeerlauf());
        CoreModuleProperties.MAX_CONCURRENT_SESSIONS.set(server, konfiguration.maxSitzungen());
        CoreModuleProperties.WINDOW_SIZE.set(server, 512L * 1024);

        // Anmeldung nur mit Schlüssel: keine Passwort-, Keyboard-Interactive-, GSS- oder Host-basierte Anmeldung
        server.setUserAuthFactories(List.of(UserAuthPublicKeyFactory.INSTANCE));
        server.setPasswordAuthenticator(null);
        server.setKeyboardInteractiveAuthenticator(null);
        server.setGSSAuthenticator(null);
        server.setHostBasedAuthenticator(null);
        AnmeldeSperre anmeldeSperre = new AnmeldeSperre(konfiguration.maxFehlanmeldungen(),
                konfiguration.fehlanmeldeFenster(), konfiguration.fehlanmeldeSperre(), uhr, schluessel.keySet());
        SitzungsZeitkontingent zeitkontingent = new SitzungsZeitkontingent(
                konfiguration.maxSitzungenProStunde(), uhr, monotoneZeit);
        Semaphore sitzungsplaetze = new Semaphore(konfiguration.maxSitzungen());
        server.setPublickeyAuthenticator((benutzer, key, session) -> {
            session.setAttribute(Protokoll.BENUTZER, Protokoll.kuerzen(benutzer));
            session.setAttribute(ZAEHLER_BENUTZER, anmeldeSperre.zaehlerBenutzer(benutzer));
            var adresse = session.getIoSession().getRemoteAddress();
            if (anmeldeSperre.gesperrt(adresse, benutzer)) {
                session.setAttribute(Protokoll.ANMELDE_GESPERRT, true);
                session.setAttribute(FEHLVERSUCH_VERBUCHT, true);
                return false;
            }
            List<PublicKey> erlaubt = schluessel.get(benutzer);
            boolean bekannt = erlaubt != null && erlaubt.stream().anyMatch(k -> KeyUtils.compareKeys(k, key));
            if (bekannt) {
                session.setAttribute(Protokoll.SCHLUESSELTYP, KeyUtils.getKeyType(key));
                session.setAttribute(Protokoll.SCHLUESSEL_FINGERABDRUCK_KANDIDAT, KeyUtils.getFingerPrint(key));
            }
            return bekannt;
        });
        server.addSessionListener(new SessionListener() {
            @Override
            public void sessionCreated(Session session) {
                if (!sitzungsplaetze.tryAcquire()) {
                    session.close(true);
                    return;
                }
                session.setAttribute(SITZUNG_RESERVIERT, true);
            }

            @Override
            public void sessionEvent(Session session, Event event) {
                if (event == Event.Authenticated) {
                    session.setAttribute(FEHLVERSUCH_VERBUCHT, true);
                    anmeldeSperre.erfolgreich(session.getIoSession().getRemoteAddress(), session.getUsername());
                    if (!Boolean.TRUE.equals(session.getAttribute(SITZUNG_KONTINGENT_GEPRUEFT))) {
                        session.setAttribute(SITZUNG_KONTINGENT_GEPRUEFT, true);
                        SitzungsZeitkontingent.Entscheidung entscheidung =
                                zeitkontingent.reservieren(session.getUsername());
                        if (entscheidung.ergebnis() != SitzungsZeitkontingent.Ergebnis.RESERVIERT) {
                            session.setAttribute(Protokoll.SITZUNGS_KONTINGENT, true);
                            if (entscheidung.ergebnis() == SitzungsZeitkontingent.Ergebnis.ABGELEHNT_ALARM) {
                                log.ereignis("sitzungskontingent_alarm",
                                        "benutzer", Protokoll.kuerzen(session.getUsername()),
                                        "maxJeStunde", konfiguration.maxSitzungenProStunde());
                                try {
                                    SitzungskontingentMarkierung.speichern(konfiguration.wurzel(),
                                            session.getUsername(), entscheidung.alarmzeit().orElseThrow(),
                                            konfiguration.maxSitzungenProStunde());
                                } catch (IOException e) {
                                    log.ereignis("sitzungskontingent_markierung_fehlgeschlagen",
                                            "ursache", e.getClass().getName());
                                }
                            }
                            session.close(true);
                        }
                    }
                }
            }

            @Override
            public void sessionClosed(Session session) {
                if (Boolean.TRUE.equals(session.removeAttribute(SITZUNG_RESERVIERT))) {
                    sitzungsplaetze.release();
                }
                if (!session.isAuthenticated() && session.getAttribute(ZAEHLER_BENUTZER) != null
                        && session.getAttribute(FEHLVERSUCH_VERBUCHT) == null) {
                    anmeldeSperre.fehlgeschlagen(session.getIoSession().getRemoteAddress(),
                            session.getAttribute(ZAEHLER_BENUTZER));
                    session.setAttribute(FEHLVERSUCH_VERBUCHT, true);
                }
            }
        });
        server.addSessionListener(new SitzungsWaechter(konfiguration.sitzungsMaxDauer(), log));

        // Nur SFTP: ohne Shell- und Command-Factory lehnt MINA «shell» und «exec» ab; keine Weiterleitung, kein Agent
        server.setShellFactory(null);
        server.setCommandFactory(null);
        server.setForwardingFilter(RejectAllForwardingFilter.INSTANCE);
        server.setAgentFactory(null);

        Protokoll protokoll = new Protokoll(log);
        SftpDateisystemAccessor accessor = new SftpDateisystemAccessor(
                konfiguration.wurzel(), konfiguration.maxDateigroesseBytes(), konfiguration.maxDateienProSitzung(),
                konfiguration.maxGesamtgroesseProSitzungBytes(), log, kanalOeffner, nachVeroeffentlichung);
        SftpSubsystemFactory sftp = new SftpSubsystemFactory.Builder()
                .withFileSystemAccessor(accessor)
                .build();
        sftp.addSftpEventListener(protokoll);
        sftp.addSftpEventListener(accessor);
        server.setSubsystemFactories(List.of(sftp));
        server.addSessionListener(protokoll);
        server.addSessionListener(accessor);

        VirtualFileSystemFactory dateisystem = new VirtualFileSystemFactory();
        List<String> benutzerNamen = schluessel.keySet().stream().sorted().toList();
        for (String benutzer : benutzerNamen) {
            Path home = konfiguration.wurzel().resolve(benutzer);
            for (String unterordner : UNTERORDNER) {
                Files.createDirectories(home.resolve(unterordner));
            }
            dateisystem.setUserHomeDir(benutzer, home);
        }
        SitzungskontingentMarkierung.vorbereiten(konfiguration.wurzel(), benutzerNamen);
        accessor.vorbereiten(benutzerNamen);
        server.setFileSystemFactory(dateisystem);

        Verfahren.anwenden(server, konfiguration.aeltereVerfahren());
        return new Eingang(server, benutzerNamen);
    }

    /** Liest den Host-Schlüssel; fehlt er, startet der Dienst nicht (er erzeugt nie selbst einen). */
    private static List<KeyPair> hostSchluessel(Path datei) throws IOException, GeneralSecurityException {
        if (!Files.isRegularFile(datei)) {
            throw new IllegalArgumentException("Host-Schlüssel fehlt: " + datei);
        }
        List<KeyPair> paare = new ArrayList<>();
        for (KeyPair paar : new FileKeyPairProvider(datei).loadKeys(null)) {
            paare.add(paar);
        }
        if (paare.isEmpty()) {
            throw new IllegalArgumentException("Host-Schlüssel nicht lesbar: " + datei);
        }
        return paare;
    }
}
