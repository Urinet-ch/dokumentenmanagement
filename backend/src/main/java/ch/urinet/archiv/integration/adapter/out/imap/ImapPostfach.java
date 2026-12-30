package ch.urinet.archiv.integration.adapter.out.imap;

import ch.urinet.archiv.gemeinsam.domain.Ursachen;
import ch.urinet.archiv.integration.application.mail.PostfachNichtErreichbar;
import ch.urinet.archiv.integration.application.mail.PostfachPort;
import ch.urinet.archiv.integration.domain.mail.MailKopf;
import ch.urinet.archiv.integration.domain.mail.Postfach;
import ch.urinet.archiv.integration.domain.mail.Zulassungsliste;
import io.quarkus.runtime.configuration.MemorySize;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Typed;
import jakarta.inject.Inject;
import jakarta.mail.AuthenticationFailedException;
import jakarta.mail.FetchProfile;
import jakarta.mail.Flags;
import jakarta.mail.Folder;
import jakarta.mail.FolderClosedException;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.Store;
import jakarta.mail.StoreClosedException;
import jakarta.mail.UIDFolder;
import jakarta.mail.search.ComparisonTerm;
import jakarta.mail.search.ReceivedDateTerm;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.util.SharedFileInputStream;
import org.eclipse.angus.mail.imap.IMAPFolder;
import org.eclipse.angus.mail.imap.IMAPStore;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManagerFactory;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.DigestInputStream;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * {@link PostfachPort} über IMAP mit TLS (Angus Mail, Store {@code imaps}; Spec 02, Req 1.1, 1.4, 1.5). Das Zertifikat
 * des Servers wird mit Hostname geprüft, gegen die Zertifizierungsstellen des JDK oder, nur wenn
 * {@code archiv.mail.ca-datei} gesetzt ist, gegen die Zertifikate dieser PEM-Datei (Tests mit GreenMail). Die Ordner
 * {@code archiv.mail.ordner-archiviert} und {@code archiv.mail.ordner-quarantaene} legt das Archiv an, wenn sie fehlen
 * (bei Servern mit Präfix des persönlichen Namensraums, z. B. {@code INBOX.}, darunter) und abonniert sie, wenn sie
 * noch nicht abonniert sind. Eine Ablehnung oder fehlende Bestätigung wird nur als Warnung protokolliert.
 * Verschoben wird mit
 * {@code MOVE} (RFC 6851), sonst mit Kopie, Löschmarke und {@code EXPUNGE} beim Schliessen. Je Abruf versucht das
 * Archiv höchstens {@code max} Nachrichten; eine Nachricht, die scheitert, bleibt im Posteingang und wird für
 * {@code archiv.mail.zurueckstellen} übersprungen, damit Nachrichten, die immer scheitern (zu gross, unlesbar), die
 * übrigen nicht blockieren.
 * <p>
 * Jede Nachricht liegt während der Verarbeitung als {@code .eml} mit ihren Anhängen in einem eigenen Verzeichnis unter
 * {@code archiv.mail.arbeitsverzeichnis} (Rechte 700) und wird danach gelöscht; ganz im Heap liegt sie nie. Das Log
 * nennt weder Host, Benutzer noch Passwort, von Fehlern nur die Klassen (Req 16.7).
 */
@ApplicationScoped
@Typed(ImapPostfach.class)
public class ImapPostfach implements PostfachPort {

    private static final Logger LOG = Logger.getLogger(ImapPostfach.class);

    private final Duration zeitgrenze;
    private final String archiviert;
    private final String quarantaene;
    private final Optional<Path> caDatei;
    private final Path arbeitsverzeichnis;
    private final long maxGroesse;
    private final Duration zurueckstellen;
    private final long eingebettetAb;
    private final String authservId;
    private final int mimeTiefe;
    private final Duration zerlegungZeitgrenze;
    private final Duration htmlZeitgrenze;
    private final Clock uhr;
    /** Gescheiterte Nachrichten (Postfach, UIDVALIDITY, UID) → frühester nächster Versuch. */
    private final Map<String, Instant> zurueckgestellt = new ConcurrentHashMap<>();
    /** Tatsächliche Verarbeitungsfehler je Nachricht; Wartetakte ändern diesen Stand nicht. */
    private final Map<String, Integer> nachrichtenFehler = new ConcurrentHashMap<>();

    @Inject
    public ImapPostfach(@ConfigProperty(name = "archiv.mail.zeitgrenze") Duration zeitgrenze,
                        @ConfigProperty(name = "archiv.mail.ordner-archiviert") String archiviert,
                        @ConfigProperty(name = "archiv.mail.ordner-quarantaene") String quarantaene,
                        @ConfigProperty(name = "archiv.mail.ca-datei") Optional<Path> caDatei,
                        @ConfigProperty(name = "archiv.mail.arbeitsverzeichnis") Path arbeitsverzeichnis,
                        @ConfigProperty(name = "archiv.mail.max-groesse") MemorySize maxGroesse,
                        @ConfigProperty(name = "archiv.mail.zurueckstellen") Duration zurueckstellen,
                        @ConfigProperty(name = "archiv.mail.eingebettet-ab") MemorySize eingebettetAb,
                        @ConfigProperty(name = "archiv.mail.authserv-id") Optional<String> authservId,
                        @ConfigProperty(name = "archiv.mail.mime-max-tiefe") int mimeTiefe,
                        @ConfigProperty(name = "archiv.mail.zerlegung-zeitgrenze") Duration zerlegungZeitgrenze,
                        @ConfigProperty(name = "archiv.mail.html-zeitgrenze") Duration htmlZeitgrenze) {
        this(zeitgrenze, archiviert, quarantaene, caDatei, arbeitsverzeichnis, maxGroesse.asLongValue(), zurueckstellen,
                eingebettetAb.asLongValue(), authservId.orElse(""), Clock.systemUTC(), mimeTiefe,
                zerlegungZeitgrenze, htmlZeitgrenze);
    }

    ImapPostfach(Duration zeitgrenze, String archiviert, String quarantaene, Optional<Path> caDatei,
                 Path arbeitsverzeichnis, long maxGroesse, Duration zurueckstellen, long eingebettetAb, Clock uhr) {
        this(zeitgrenze, archiviert, quarantaene, caDatei, arbeitsverzeichnis, maxGroesse, zurueckstellen,
                eingebettetAb, "", uhr, MailTeile.STANDARD_MIME_TIEFE, MailTeile.STANDARD_ZEITGRENZE,
                MailTeile.STANDARD_HTML_ZEITGRENZE);
    }

    ImapPostfach(Duration zeitgrenze, String archiviert, String quarantaene, Optional<Path> caDatei,
                 Path arbeitsverzeichnis, long maxGroesse, Duration zurueckstellen, long eingebettetAb, Clock uhr,
                 int mimeTiefe, Duration zerlegungZeitgrenze, Duration htmlZeitgrenze) {
        this(zeitgrenze, archiviert, quarantaene, caDatei, arbeitsverzeichnis, maxGroesse, zurueckstellen,
                eingebettetAb, "", uhr, mimeTiefe, zerlegungZeitgrenze, htmlZeitgrenze);
    }

    ImapPostfach(Duration zeitgrenze, String archiviert, String quarantaene, Optional<Path> caDatei,
                 Path arbeitsverzeichnis, long maxGroesse, Duration zurueckstellen, long eingebettetAb,
                 String authservId, Clock uhr, int mimeTiefe, Duration zerlegungZeitgrenze,
                 Duration htmlZeitgrenze) {
        if (mimeTiefe < 1 || mimeTiefe > 64 || zerlegungZeitgrenze.isZero() || zerlegungZeitgrenze.isNegative()
                || htmlZeitgrenze.isZero() || htmlZeitgrenze.isNegative()) {
            throw new IllegalArgumentException("Ungültige Grenzen für die Mail-Zerlegung");
        }
        zerlegungZeitgrenze.toNanos();
        htmlZeitgrenze.toNanos();
        this.zeitgrenze = zeitgrenze;
        this.archiviert = archiviert;
        this.quarantaene = quarantaene;
        this.caDatei = caDatei;
        this.arbeitsverzeichnis = arbeitsverzeichnis;
        this.maxGroesse = maxGroesse;
        this.zurueckstellen = zurueckstellen;
        this.eingebettetAb = eingebettetAb;
        this.authservId = authservId;
        this.mimeTiefe = mimeTiefe;
        this.zerlegungZeitgrenze = zerlegungZeitgrenze;
        this.htmlZeitgrenze = htmlZeitgrenze;
        this.uhr = uhr;
    }

    @Override
    public Abruf abrufen(Postfach postfach, String passwort, int max, Verarbeiter verarbeiter) {
        return abrufenIntern(postfach, passwort, max, 0, null, verarbeiter);
    }

    @Override
    public Abruf abrufen(Postfach postfach, String passwort, int maxZugelassen, int maxQuarantaene,
                          Zulassungsliste zulassung, Verarbeiter verarbeiter) {
        if (maxZugelassen < 1 || maxQuarantaene < 0 || zulassung == null) {
            throw new IllegalArgumentException("Ungültige Mail-Abrufgrenzen");
        }
        return abrufenIntern(postfach, passwort, maxZugelassen, maxQuarantaene, zulassung, verarbeiter);
    }

    private Abruf abrufenIntern(Postfach postfach, String passwort, int maxZugelassen, int maxQuarantaene,
                                Zulassungsliste zulassung, Verarbeiter verarbeiter) {
        Session session;
        try {
            session = Session.getInstance(eigenschaften());
        } catch (RuntimeException e) {
            throw new PostfachNichtErreichbar("TLS-Einstellungen", e);
        }

        Store store;
        try {
            store = session.getStore("imaps");
            store.connect(postfach.host(), postfach.port(), postfach.benutzer(), passwort);
        } catch (MessagingException | RuntimeException | StackOverflowError e) {
            throw new PostfachNichtErreichbar("Anmeldung", e);
        }
        try {
            Folder eingang = store.getFolder("INBOX");
            eingang.open(Folder.READ_WRITE);
            Folder zielArchiviert = ordner(store, archiviert, "archiviert");
            Folder zielQuarantaene = ordner(store, quarantaene, "quarantaene");
            Message[] nachrichten = eingang.getMessages();
            if (nachrichten.length == 0) {
                eingang.close(false);
                return new Abruf(0, 0);
            }
            kopfzeilenLaden(eingang, nachrichten);
            String ort = postfach.host() + "|" + postfach.port() + "|" + postfach.benutzer() + "|"
                    + ((UIDFolder) eingang).getUIDValidity() + "|";
            Instant jetzt = uhr.instant();
            int verarbeitet = 0;
            int gescheitert = 0;
            int quarantaene = 0;
            Set<String> vorhanden = new HashSet<>();
            for (Message nachricht : nachrichten) {
                vorhanden.add(ort + ((UIDFolder) eingang).getUID(nachricht));
            }
            // Einträge zu Nachrichten, die nicht mehr im Posteingang liegen, fallen weg
            zurueckgestellt.keySet().removeIf(k -> k.startsWith(ort) && !vorhanden.contains(k));
            nachrichtenFehler.keySet().removeIf(k -> k.startsWith(ort) && !vorhanden.contains(k));
            int wartend = (int) vorhanden.stream().map(zurueckgestellt::get)
                    .filter(naechster -> naechster != null && jetzt.isBefore(naechster)).count();
            int wiederholtGescheitert = 0;
            List<Message> bevorzugt = new ArrayList<>(Math.min(maxZugelassen, nachrichten.length));
            List<Message> quaranteneNachrichten = new ArrayList<>(Math.min(maxQuarantaene, nachrichten.length));
            for (Message nachricht : nachrichten) {
                if (bevorzugt.size() >= maxZugelassen && quaranteneNachrichten.size() >= maxQuarantaene) {
                    break;
                }
                boolean zugelassen = zulassung == null || absenderZugelassen(nachricht, zulassung);
                String schluessel = ort + ((UIDFolder) eingang).getUID(nachricht);
                Instant naechster = zurueckgestellt.get(schluessel);
                if (naechster != null && jetzt.isBefore(naechster)) {
                    continue;
                }
                if (zugelassen) {
                    if (bevorzugt.size() < maxZugelassen) {
                        bevorzugt.add(nachricht);
                        int quarantaeneKontingent = maxQuarantaene + maxZugelassen - bevorzugt.size();
                        while (quaranteneNachrichten.size() > quarantaeneKontingent) {
                            quaranteneNachrichten.removeLast();
                        }
                    }
                } else {
                    int quarantaeneKontingent = maxQuarantaene + maxZugelassen - bevorzugt.size();
                    if (quaranteneNachrichten.size() < quarantaeneKontingent) {
                        quaranteneNachrichten.add(nachricht);
                    }
                }
            }
            List<List<Message>> gruppen = List.of(bevorzugt, quaranteneNachrichten);
            int[] grenzen = {maxZugelassen, maxQuarantaene + maxZugelassen - bevorzugt.size()};
            for (int gruppe = 0; gruppe < gruppen.size(); gruppe++) {
                int versucht = 0;
                for (Message nachricht : gruppen.get(gruppe)) {
                    if (versucht >= grenzen[gruppe]) {
                        break;
                    }
                    String schluessel = ort + ((UIDFolder) eingang).getUID(nachricht);
                    Instant naechster = zurueckgestellt.get(schluessel);
                    if (naechster != null && jetzt.isBefore(naechster)) {
                        continue;
                    }
                    versucht++;
                    Ziel ziel;
                    try {
                        ziel = verarbeiten(session, nachricht, verarbeiter, false);
                        zurueckgestellt.remove(schluessel);
                    } catch (FolderClosedException | StoreClosedException e) {
                        throw new PostfachNichtErreichbar("Verbindung", e);
                    } catch (Exception | StackOverflowError e) {
                        if (nachrichtenFehler.merge(schluessel, 1, Integer::sum) >= 2) {
                            wiederholtGescheitert++;
                        }
                        gescheitert++;
                        zurueckgestellt.put(schluessel, jetzt.plus(zurueckstellen));
                        LOG.warnf("Mail-Eingang: Nachricht nicht verarbeitet, bleibt im Posteingang und wird "
                                + "zurückgestellt, ursache=%s", Ursachen.ketteMitMeldung(e));
                        continue;
                    }
                    try {
                        verschieben(store, eingang, nachricht,
                                ziel == Ziel.QUARANTAENE ? zielQuarantaene : zielArchiviert);
                        nachrichtenFehler.remove(schluessel);
                        verarbeitet++;
                        if (ziel == Ziel.QUARANTAENE) {
                            quarantaene++;
                        }
                    } catch (FolderClosedException | StoreClosedException e) {
                        throw new PostfachNichtErreichbar("Verbindung", e);
                    } catch (MessagingException | RuntimeException | StackOverflowError e) {
                        if (nachrichtenFehler.merge(schluessel, 1, Integer::sum) >= 2) {
                            wiederholtGescheitert++;
                        }
                        gescheitert++;
                        LOG.warnf("Mail-Eingang: Nachricht erfasst, aber nicht verschoben, der nächste Takt holt es "
                                + "nach, ursache=%s", Ursachen.ketteMitMeldung(e));
                    }
                }
            }
            if (wartend > 0) {
                LOG.infof("Mail-Eingang: %d zurückgestellte Nachricht(en) im Posteingang", wartend);
            }
            eingang.close(true);
            return new Abruf(verarbeitet, gescheitert, wartend, wiederholtGescheitert, quarantaene);
        } catch (MessagingException e) {
            throw new PostfachNichtErreichbar("Ordner", e);
        } finally {
            schliessen(store);
        }
    }

    void kopfzeilenLaden(Folder eingang, Message[] nachrichten) throws MessagingException {
        FetchProfile profil = new FetchProfile();
        profil.add(FetchProfile.Item.SIZE);
        profil.add(UIDFolder.FetchProfileItem.UID);
        profil.add("From");
        profil.add("Authentication-Results");
        eingang.fetch(nachrichten, profil);
    }

    boolean absenderZugelassen(Message nachricht, Zulassungsliste zulassung) {
        if (zulassung == null || !(nachricht instanceof MimeMessage mime)) {
            return false;
        }
        try {
            return MailTeile.absenderBestaetigt(mime, authservId) && zulassung.zugelassen(MailTeile.absender(mime));
        } catch (RuntimeException e) {
            LOG.warnf("Mail-Eingang: Absender konnte nicht vorab eingestuft werden (%s)", e.getClass().getName());
            return false;
        }
    }

    /**
     * Liest ein Gmail-Label nur lesend (Spec 09, Req 7.2). Der Ordner wird weder angelegt noch abonniert, wird
     * ausschliesslich mit {@code READ_ONLY} geöffnet und beim Schliessen nie expunged.
     */
    @Override
    public Abruf abrufenNurLesend(Postfach postfach, String passwort, String label, LocalDate seit, int max,
                                  Verarbeiter verarbeiter) {
        return abrufenNurLesend(postfach, passwort, label, seit, Optional.empty(), max, verarbeiter, ignoriert -> { });
    }

    @Override
    public Abruf abrufenNurLesend(Postfach postfach, String passwort, String label, LocalDate seit,
                                  Optional<GmailFortschritt> fortschritt, int max, Verarbeiter verarbeiter,
                                  Consumer<GmailFortschritt> fortschrittSpeichern) {
        if (max < 1) {
            throw new IllegalArgumentException("max muss mindestens 1 sein");
        }
        Session session;
        try {
            session = Session.getInstance(eigenschaften(true));
        } catch (RuntimeException e) {
            throw new PostfachNichtErreichbar("TLS-Einstellungen", e);
        }
        Store store;
        try {
            store = session.getStore("imaps");
            store.connect(postfach.host(), postfach.port(), postfach.benutzer(), passwort);
        } catch (AuthenticationFailedException e) {
            throw new PostfachNichtErreichbar("Anmeldung", e);
        } catch (MessagingException e) {
            throw new PostfachNichtErreichbar("Verbindung", e);
        }
        Folder ordner = null;
        boolean geoeffnet = false;
        try {
            ordner = store.getFolder(label);
            if (!ordner.exists()) {
                throw new MessagingException("IMAP-Label nicht gefunden");
            }
            ordner.open(Folder.READ_ONLY);
            geoeffnet = true;
            UIDFolder uidOrdner = (UIDFolder) ordner;
            long uidValidity = uidOrdner.getUIDValidity();
            long letzteUid = fortschritt.filter(f -> f.label().equals(label) && f.uidValidity() == uidValidity)
                    .map(GmailFortschritt::uid).orElse(0L);
            if (fortschritt.isEmpty() || !fortschritt.get().label().equals(label)
                    || fortschritt.get().uidValidity() != uidValidity) {
                fortschrittSpeichern.accept(new GmailFortschritt(label, uidValidity, 0));
            }
            Instant ab = seit.atStartOfDay(ZoneOffset.UTC).toInstant();
            // SINCE vergleicht Kalendertage in der Server-Zeitzone, nicht den UTC-Zeitpunkt.
            Date suchbeginn = Date.from(seit.minusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant());
            Message[] nachrichten = ordner.search(new ReceivedDateTerm(ComparisonTerm.GE, suchbeginn));
            FetchProfile profil = new FetchProfile();
            profil.add(FetchProfile.Item.SIZE);
            profil.add(UIDFolder.FetchProfileItem.UID);
            ordner.fetch(nachrichten, profil);
            List<NachrichtMitUid> neueNachrichten = new ArrayList<>();
            for (Message nachricht : nachrichten) {
                long uid = uidOrdner.getUID(nachricht);
                if (uid > letzteUid) {
                    Date empfangen = nachricht.getReceivedDate();
                    if (empfangen == null) {
                        throw new MessagingException("IMAP-Empfangsdatum fehlt");
                    }
                    if (empfangen.toInstant().isBefore(ab)) {
                        continue;
                    }
                    neueNachrichten.add(new NachrichtMitUid(uid, nachricht));
                }
            }
            neueNachrichten.sort(Comparator.comparingLong(NachrichtMitUid::uid));
            int verarbeitet = 0;
            int gescheitert = 0;
            for (NachrichtMitUid eintrag : neueNachrichten) {
                if (verarbeitet + gescheitert >= max) {
                    break;
                }
                try {
                    try {
                        verarbeiten(session, eintrag.nachricht(), verarbeiter, true);
                    } catch (NachrichtZuGross e) {
                        String[] header = eintrag.nachricht().getHeader("Message-ID");
                        String ersatz = MailKopf.PRAEFIX_HASH + MailKopf.sha256("gmail-uid:"
                                + postfach.host() + "|" + postfach.port() + "|" + postfach.benutzer() + "|"
                                + label + "|" + uidValidity + "|" + eintrag.uid());
                        String id = MailKopf.messageId(header == null || header.length == 0 ? null : header[0])
                                .orElse(ersatz);
                        verarbeiter.zuGross(id);
                    }
                    fortschrittSpeichern.accept(new GmailFortschritt(label, uidValidity, eintrag.uid()));
                    verarbeitet++;
                } catch (FolderClosedException | StoreClosedException e) {
                    throw new PostfachNichtErreichbar("Verbindung", e);
                } catch (Exception | StackOverflowError e) {
                    gescheitert++;
                    LOG.warnf("Gmail-Import: Nachricht nicht verarbeitet, ursache=%s", e.getClass().getName());
                    break;
                }
            }
            return new Abruf(verarbeitet, gescheitert);
        } catch (PostfachNichtErreichbar e) {
            throw e;
        } catch (MessagingException e) {
            throw new PostfachNichtErreichbar("Ordner", e);
        } finally {
            if (geoeffnet && ordner != null) {
                try {
                    ordner.close(false);
                } catch (MessagingException e) {
                    LOG.debugf("Gmail-Import: Label nicht sauber geschlossen (%s)", e.getClass().getName());
                }
            }
            schliessen(store);
        }
    }

    private record NachrichtMitUid(long uid, Message nachricht) {
    }

    private static void schliessen(Store store) {
        try {
            store.close();
        } catch (MessagingException e) {
            LOG.debugf("Mail-Eingang: Verbindung nicht sauber geschlossen (%s)", e.getClass().getName());
        }
    }

    private Ziel verarbeiten(Session session, Message nachricht, Verarbeiter verarbeiter, boolean strikt)
            throws Exception {
        if (nachricht.getSize() > maxGroesse) {
            throw new NachrichtZuGross();
        }
        Path verzeichnis = verzeichnisAnlegen();
        try {
            Path eml = verzeichnis.resolve("nachricht.eml");
            try (OutputStream aus = new GroessenbegrenzterStream(Files.newOutputStream(eml), maxGroesse)) {
                nachricht.writeTo(aus);
            }

            try (SharedFileInputStream ein = new SharedFileInputStream(eml.toFile())) {
                MimeMessage kopie = new MimeMessage(session, ein);
                MailTeile teile;
                try {
                    teile = MailTeile.lesen(kopie, verzeichnis, eingebettetAb, strikt, mimeTiefe,
                            zerlegungZeitgrenze, htmlZeitgrenze, System::nanoTime);
                } catch (MailTeile.GrenzeUeberschritten e) {
                    LOG.warn("Mail-Eingang: Nachricht wegen Grenze der Zerlegung abgelehnt");
                    verarbeiter.zerlegungAbgelehnt(messageId(kopie, eml),
                            MailTeile.absenderpruefung(kopie, authservId), MailTeile.absender(kopie));
                    return Ziel.QUARANTAENE;
                }
                Optional<Date> datum = Optional.ofNullable(kopie.getSentDate())
                        .or(() -> Optional.ofNullable(empfangen(nachricht)));
                return verarbeiter.verarbeiten(new Nachricht(messageId(kopie, eml), MailTeile.absender(kopie),
                        Optional.ofNullable(MailTeile.betreff(kopie)), datum.map(Date::toInstant), eml,
                        teile.anhaenge(), teile.text(), MailTeile.absenderpruefung(kopie, authservId)));
            }
        } finally {
            loeschen(verzeichnis);
        }
    }

    private static final class NachrichtZuGross extends IOException {
        private NachrichtZuGross() {
            super("Nachricht grösser als archiv.mail.max-groesse");
        }
    }

    private static final class GroessenbegrenzterStream extends OutputStream {
        private final OutputStream ziel;
        private final long maximum;
        private long geschrieben;

        private GroessenbegrenzterStream(OutputStream ziel, long maximum) {
            this.ziel = ziel;
            this.maximum = maximum;
        }

        @Override
        public void write(int wert) throws IOException {
            if (geschrieben >= maximum) {
                throw new NachrichtZuGross();
            }
            ziel.write(wert);
            geschrieben++;
        }

        @Override
        public void write(byte[] daten, int offset, int laenge) throws IOException {
            if (laenge > maximum - geschrieben) {
                throw new NachrichtZuGross();
            }
            ziel.write(daten, offset, laenge);
            geschrieben += laenge;
        }

        @Override
        public void close() throws IOException {
            ziel.close();
        }
    }

    private static Date empfangen(Message nachricht) {
        try {
            return nachricht.getReceivedDate();
        } catch (MessagingException e) {
            return null;
        }
    }

    /**
     * Message-ID aus dem Kopf, bereinigt ({@link MailKopf#messageId}); ohne sie {@code sha256:<Prüfsumme der Nachricht>}
     * (Req 1.5).
     */
    static String messageId(MimeMessage nachricht, Path eml) throws MessagingException, IOException {
        Optional<String> id = MailKopf.messageId(nachricht.getMessageID());
        if (id.isPresent()) {
            return id.get();
        }
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
        try (InputStream ein = new DigestInputStream(Files.newInputStream(eml), digest)) {
            ein.transferTo(OutputStream.nullOutputStream());
        }
        return MailKopf.PRAEFIX_HASH + HexFormat.of().formatHex(digest.digest());
    }

    void verschieben(Store store, Folder eingang, Message nachricht, Folder ziel) throws MessagingException {
        Message[] eine = {nachricht};
        if (eingang instanceof IMAPFolder imap && store instanceof IMAPStore imapStore
                && imapStore.hasCapability("MOVE")) {
            imap.moveMessages(eine, ziel);
        } else {
            eingang.copyMessages(eine, ziel);
            nachricht.setFlag(Flags.Flag.DELETED, true);
        }
    }

    /** Ordner {@code name}, sonst unter dem persönlichen Namensraum; fehlt er, legt das Archiv ihn an. */
    private static Folder ordner(Store store, String name, String kennung) throws MessagingException {
        Folder ordner = store.getFolder(name);
        if (ordner.exists()) {
            return abonnieren(ordner, kennung);
        }
        Folder[] namensraum = store.getPersonalNamespaces();
        if (namensraum.length > 0 && !namensraum[0].getFullName().isEmpty()) {
            Folder darunter = store.getFolder(namensraum[0].getFullName() + namensraum[0].getSeparator() + name);
            if (darunter.exists()) {
                return abonnieren(darunter, kennung);
            }
            ordner = darunter;
        }
        if (!ordner.create(Folder.HOLDS_MESSAGES)) {
            throw new MessagingException("Ordner nicht angelegt");
        }
        LOG.infof("Mail-Eingang: IMAP-Ordner %s angelegt", kennung);
        return abonnieren(ordner, kennung);
    }

    private static Folder abonnieren(Folder ordner, String name) {
        try {
            if (!ordner.isSubscribed()) {
                ordner.setSubscribed(true);
                if (!ordner.isSubscribed()) {
                    throw new MessagingException("IMAP-Abonnement nicht bestätigt");
                }
            }
        } catch (MessagingException e) {
            LOG.warnf("Mail-Eingang: IMAP-Ordner %s konnte nicht abonniert werden, ursache=%s", name,
                    Ursachen.ketteMitMeldung(e));
        }
        return ordner;
    }

    private Properties eigenschaften() {
        return eigenschaften(false);
    }

    private Properties eigenschaften(boolean nurLesend) {
        String ms = Long.toString(zeitgrenze.toMillis());
        Properties p = new Properties();
        p.put("mail.store.protocol", "imaps");
        p.put("mail.imaps.ssl.checkserveridentity", "true");
        p.put("mail.imaps.ssl.protocols", "TLSv1.3 TLSv1.2");
        p.put("mail.imaps.connectiontimeout", ms);
        p.put("mail.imaps.timeout", ms);
        p.put("mail.imaps.writetimeout", ms);
        if (nurLesend) {
            p.put("mail.imaps.peek", "true");
        }
        caDatei.ifPresent(datei -> p.put("mail.imaps.ssl.socketFactory", socketFactory(datei)));
        return p;
    }

    /** TLS nur gegen die Zertifikate der PEM-Datei (statt der Zertifizierungsstellen des JDK). */
    static SSLSocketFactory socketFactory(Path pem) {
        try (InputStream ein = Files.newInputStream(pem)) {
            KeyStore vertrauen = KeyStore.getInstance(KeyStore.getDefaultType());
            vertrauen.load(null, null);
            int nr = 0;
            for (Certificate zertifikat : CertificateFactory.getInstance("X.509").generateCertificates(ein)) {
                vertrauen.setCertificateEntry("ca-" + nr++, zertifikat);
            }
            if (nr == 0) {
                throw new IllegalStateException("archiv.mail.ca-datei enthält kein Zertifikat");
            }
            TrustManagerFactory pruefung = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            pruefung.init(vertrauen);
            SSLContext tls = SSLContext.getInstance("TLS");
            tls.init(null, pruefung.getTrustManagers(), null);
            return tls.getSocketFactory();
        } catch (IOException e) {
            throw new UncheckedIOException("archiv.mail.ca-datei nicht lesbar", e);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("archiv.mail.ca-datei ungültig", e);
        }
    }

    private Path verzeichnisAnlegen() throws IOException {
        Files.createDirectories(arbeitsverzeichnis);
        try {
            return Files.createTempDirectory(arbeitsverzeichnis, "mail-",
                    PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")));
        } catch (UnsupportedOperationException e) {
            return Files.createTempDirectory(arbeitsverzeichnis, "mail-");
        }
    }

    private static void loeschen(Path verzeichnis) {
        try {
            Files.walkFileTree(verzeichnis, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path datei, BasicFileAttributes attribute) throws IOException {
                    Files.deleteIfExists(datei);
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult postVisitDirectory(Path ordner, IOException fehler) throws IOException {
                    Files.deleteIfExists(ordner);
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException | UncheckedIOException e) {
            LOG.warnf("Arbeitsverzeichnis des Mail-Eingangs nicht gelöscht: %s (%s)", verzeichnis.getFileName(),
                    e.getClass().getName());
        }
    }
}
