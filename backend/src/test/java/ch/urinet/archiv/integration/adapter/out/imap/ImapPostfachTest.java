package ch.urinet.archiv.integration.adapter.out.imap;

import ch.urinet.archiv.integration.TestPostfach;
import ch.urinet.archiv.integration.application.mail.PostfachNichtErreichbar;
import ch.urinet.archiv.integration.application.mail.PostfachPort;
import ch.urinet.archiv.integration.application.mail.PostfachPort.Abruf;
import ch.urinet.archiv.integration.application.mail.PostfachPort.GmailFortschritt;
import ch.urinet.archiv.integration.application.mail.PostfachPort.Ziel;
import ch.urinet.archiv.integration.domain.mail.Absenderpruefung;
import ch.urinet.archiv.integration.domain.mail.Postfach;
import ch.urinet.archiv.integration.domain.mail.Zulassungsliste;
import ch.urinet.archiv.gemeinsam.LogMitschnitt;
import jakarta.mail.FolderClosedException;
import jakarta.mail.Session;
import jakarta.mail.Flags;
import jakarta.mail.Folder;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Store;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMultipart;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@link ImapPostfach} gegen GreenMail ohne Quarkus (Spec 02, Req 1.1, 1.5): Eine Nachricht, die immer scheitert,
 * blockiert das Fenster {@code max} nicht, sie wird zurückgestellt und nach der Wartezeit wieder versucht.
 */
class ImapPostfachTest {

    @TempDir
    Path verzeichnis;

    @Test
    void fehlendeMessageIdWirdDurchPruefsummeDerNachrichtErsetzt() throws Exception {
        byte[] inhalt = ("From: sender@example.invalid\r\n"
                + "Subject: Synthetische Nachricht\r\n"
                + "Content-Type: text/plain; charset=UTF-8\r\n\r\n"
                + "Synthetischer Text\r\n").getBytes(StandardCharsets.US_ASCII);
        Path eml = verzeichnis.resolve("ohne-message-id.eml");
        Files.write(eml, inhalt);
        MimeMessage nachricht = new MimeMessage(Session.getInstance(new Properties()),
                new ByteArrayInputStream(inhalt));

        String erwarteteId = "sha256:" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(inhalt));

        assertThat(nachricht.getMessageID()).isNull();
        assertThat(ImapPostfach.messageId(nachricht, eml)).isEqualTo(erwarteteId);
        Path identischesEml = verzeichnis.resolve("identische-nachricht.eml");
        Files.write(identischesEml, inhalt);
        assertThat(ImapPostfach.messageId(nachricht, identischesEml)).isEqualTo(erwarteteId);
        byte[] andererInhalt = (new String(inhalt, StandardCharsets.US_ASCII) + "Weitere Zeile\r\n")
                .getBytes(StandardCharsets.US_ASCII);
        Path anderesEml = verzeichnis.resolve("andere-nachricht.eml");
        Files.write(anderesEml, andererInhalt);
        assertThat(ImapPostfach.messageId(nachricht, anderesEml)).isNotEqualTo(erwarteteId);
    }

    @Test
    void zerlegungsgrenzeFuehrtInQuarantaeneUndNaechsteNachrichtWirdVerarbeitet() throws Exception {
        TestPostfach test = TestPostfach.neu();
        String erste = zustellenVerschachtelt(test, "INBOX",
                Optional.of("mail-auth; dmarc=pass header.from=example.invalid"));
        String zweite = zustellen(test, "Synthetische Nachricht");
        Postfach zugang = new Postfach(TestPostfach.HOST, TestPostfach.port(), test.login());
        List<String> gelesen = new ArrayList<>();

        List<String> abgelehnt = new ArrayList<>();
        List<Absenderpruefung> pruefungen = new ArrayList<>();
        PostfachPort.Verarbeiter verarbeiter = new PostfachPort.Verarbeiter() {
            @Override
            public Ziel verarbeiten(PostfachPort.Nachricht nachricht) {
                gelesen.add(nachricht.messageId());
                return Ziel.ARCHIVIERT;
            }

            @Override
            public void zerlegungAbgelehnt(String id, Absenderpruefung absenderpruefung) {
                abgelehnt.add(id);
                pruefungen.add(absenderpruefung);
            }
        };
        assertThat(postfachMitGrenze("mail-auth").abrufen(zugang, test.passwort(), 10, verarbeiter))
                .isEqualTo(new Abruf(2, 0, 0, 0, 1));
        assertThat(test.ordner("Quarantaene")).containsExactly(erste);
        assertThat(test.ordner("Archiviert")).containsExactly(zweite);
        assertThat(gelesen).containsExactly(zweite);
        assertThat(abgelehnt).containsExactly(erste);
        assertThat(pruefungen).containsExactly(new Absenderpruefung(true, Absenderpruefung.Grund.BESTAETIGT,
                Optional.of("mail-auth"), Absenderpruefung.DmarcErgebnis.PASS));
    }

    @Test
    void gmailVerbuchtZerlegungsgrenzeUndLiestDieNaechsteNachricht() throws Exception {
        TestPostfach test = TestPostfach.neu();
        String label = "Gmail";
        test.ordnerAnlegen(label);
        String erste = zustellenVerschachtelt(test, label);
        String zweite = zustellen(test, label, "Synthetische Nachricht");
        Postfach zugang = new Postfach(TestPostfach.HOST, TestPostfach.port(), test.login());
        List<String> abgelehnt = new ArrayList<>();
        List<String> gelesen = new ArrayList<>();
        AtomicReference<GmailFortschritt> fortschritt = new AtomicReference<>();
        PostfachPort.Verarbeiter verarbeiter = new PostfachPort.Verarbeiter() {
            @Override
            public Ziel verarbeiten(PostfachPort.Nachricht nachricht) {
                gelesen.add(nachricht.messageId());
                return Ziel.ARCHIVIERT;
            }

            @Override
            public void zerlegungAbgelehnt(String id, Absenderpruefung absenderpruefung) {
                abgelehnt.add(id);
            }
        };
        assertThat(postfachMitGrenze().abrufenNurLesend(zugang, test.passwort(), label, LocalDate.of(2020, 1, 1),
                Optional.empty(), 10, verarbeiter, fortschritt::set)).isEqualTo(new Abruf(2, 0));
        assertThat(abgelehnt).containsExactly(erste);
        assertThat(gelesen).containsExactly(zweite);
        assertThat(fortschritt.get().uid()).isPositive();
        assertThat(test.ordner(label)).containsExactly(erste, zweite);
    }

    @Test
    void fehlendeVerbuchungLaesstNachrichtImPosteingangUndVerarbeitetDieNaechste() throws Exception {
        TestPostfach test = TestPostfach.neu();
        String erste = zustellenVerschachtelt(test, "INBOX");
        String zweite = zustellen(test, "Synthetische Nachricht");
        String dritte = zustellen(test, "Weitere synthetische Nachricht");
        Postfach zugang = new Postfach(TestPostfach.HOST, TestPostfach.port(), test.login());
        PostfachPort.Verarbeiter verarbeiter = new PostfachPort.Verarbeiter() {
            @Override
            public Ziel verarbeiten(PostfachPort.Nachricht nachricht) {
                return Ziel.ARCHIVIERT;
            }

            @Override
            public void zerlegungAbgelehnt(String id, Absenderpruefung absenderpruefung) {
                throw new IllegalStateException("synthetischer Speicherfehler");
            }
        };
        assertThat(postfachMitGrenze().abrufen(zugang, test.passwort(), 10, verarbeiter))
                .isEqualTo(new Abruf(2, 1));
        assertThat(test.ordner("INBOX")).containsExactly(erste);
        assertThat(test.ordner("Archiviert")).containsExactly(zweite, dritte);
        assertThat(test.ordner("Quarantaene")).isEmpty();
    }

    @Test
    void fehlerBeimVerschiebenBeendetDenAbrufNicht() throws Exception {
        TestPostfach test = TestPostfach.neu();
        String erste = zustellen(test, "Erste synthetische Nachricht");
        String zweite = zustellen(test, "Zweite synthetische Nachricht");
        Postfach zugang = new Postfach(TestPostfach.HOST, TestPostfach.port(), test.login());
        ImapPostfach postfach = new ImapPostfach(Duration.ofSeconds(10), "Archiviert", "Quarantaene",
                Optional.of(Path.of(System.getProperty("user.dir"), "target", "greenmail", "ca.pem")), verzeichnis,
                60_000_000L, Duration.ofHours(1), 100 * 1024, Clock.systemUTC()) {
            private boolean ersterVerschiebeversuch = true;

            @Override
            void verschieben(Store store, Folder eingang, Message nachricht, Folder ziel) throws MessagingException {
                if (ersterVerschiebeversuch) {
                    ersterVerschiebeversuch = false;
                    throw new StackOverflowError();
                }
                super.verschieben(store, eingang, nachricht, ziel);
            }
        };

        assertThat(postfach.abrufen(zugang, test.passwort(), 10, nachricht -> Ziel.ARCHIVIERT))
                .isEqualTo(new Abruf(1, 1));
        assertThat(test.ordner("INBOX")).containsExactly(erste);
        assertThat(test.ordner("Archiviert")).containsExactly(zweite);
    }

    private String zustellenVerschachtelt(TestPostfach test, String ordner) throws Exception {
        return zustellenVerschachtelt(test, ordner, Optional.empty());
    }

    private String zustellenVerschachtelt(TestPostfach test, String ordner,
                                          Optional<String> authenticationResults) throws Exception {
        MimeBodyPart text = new MimeBodyPart();
        text.setText("Synthetischer Text");
        MimeMultipart innen = new MimeMultipart("mixed");
        innen.addBodyPart(text);
        MimeBodyPart teil = new MimeBodyPart();
        teil.setContent(innen);
        MimeMultipart aussen = new MimeMultipart("mixed");
        aussen.addBodyPart(teil);
        MimeMessage nachricht = new MimeMessage(Session.getInstance(new Properties()));
        nachricht.setFrom("inhaber@example.invalid");
        nachricht.setContent(aussen);
        nachricht.saveChanges();
        String id = "<" + UUID.randomUUID() + ">";
        nachricht.setHeader("Message-ID", id);
        if (authenticationResults.isPresent()) {
            nachricht.setHeader("Authentication-Results", authenticationResults.get());
        }
        test.zustellen(nachricht);
        if (!"INBOX".equals(ordner)) {
            test.kopieren("INBOX", ordner, id);
        }
        return id;
    }

    private ImapPostfach postfachMitGrenze() {
        return postfachMitGrenze("");
    }

    private ImapPostfach postfachMitGrenze(String authservId) {
        return new ImapPostfach(Duration.ofSeconds(10), "Archiviert", "Quarantaene",
                Optional.of(Path.of(System.getProperty("user.dir"), "target", "greenmail", "ca.pem")), verzeichnis,
                60_000_000L, Duration.ofHours(1), 100 * 1024, authservId, Clock.systemUTC(), 1,
                Duration.ofSeconds(5), Duration.ofMillis(500));
    }

    private ImapPostfach postfachMitUhr(MutableUhr uhr) {
        return new ImapPostfach(Duration.ofSeconds(10), "Archiviert", "Quarantaene",
                Optional.of(Path.of(System.getProperty("user.dir"), "target", "greenmail", "ca.pem")), verzeichnis,
                60_000_000L, Duration.ofHours(1), 100 * 1024, uhr);
    }

    @Test
    void vorgezogenesStartdatumLiestNachZurueckgesetztemCursorAuchAeltereNachrichten() throws Exception {
        TestPostfach test = TestPostfach.neu();
        String label = "Gmail";
        test.ordnerAnlegen(label);
        Properties eigenschaften = new Properties();
        eigenschaften.setProperty("mail.imaps.ssl.trust", TestPostfach.HOST);
        Session session = Session.getInstance(eigenschaften);
        String alt = "<" + UUID.randomUUID() + "@test.example.invalid>";
        String neu = "<" + UUID.randomUUID() + "@test.example.invalid>";
        try (Store store = session.getStore("imaps")) {
            store.connect(TestPostfach.HOST, TestPostfach.port(), test.login(), test.passwort());
            Folder ordner = store.getFolder(label);
            ordner.appendMessages(new Message[] {
                    nachrichtMitEmpfangsdatum(session, alt, Instant.parse("2020-01-02T12:00:00Z")),
                    nachrichtMitEmpfangsdatum(session, neu, Instant.parse("2020-06-02T12:00:00Z"))
            });
        }
        Postfach zugang = new Postfach(TestPostfach.HOST, TestPostfach.port(), test.login());
        AtomicReference<GmailFortschritt> fortschritt = new AtomicReference<>();
        Set<String> erfasst = new HashSet<>();
        List<String> neuErfasst = new ArrayList<>();
        var verarbeiter = (ch.urinet.archiv.integration.application.mail.PostfachPort.Verarbeiter) nachricht -> {
            if (erfasst.add(nachricht.messageId())) {
                neuErfasst.add(nachricht.messageId());
            }
            return Ziel.ARCHIVIERT;
        };
        assertThat(postfach().abrufenNurLesend(zugang, test.passwort(), label, LocalDate.of(2020, 3, 1),
                Optional.empty(), 10, verarbeiter, fortschritt::set)).isEqualTo(new Abruf(1, 0));
        assertThat(neuErfasst).containsExactly(neu);
        assertThat(fortschritt.get().uid()).isGreaterThan(1);
        assertThat(postfach().abrufenNurLesend(zugang, test.passwort(), label, LocalDate.of(2020, 1, 1),
                Optional.of(fortschritt.get()), 10, verarbeiter, fortschritt::set)).isEqualTo(new Abruf(0, 0));
        assertThat(postfach().abrufenNurLesend(zugang, test.passwort(), label, LocalDate.of(2020, 1, 1),
                Optional.empty(), 10, verarbeiter, fortschritt::set)).isEqualTo(new Abruf(2, 0));
        assertThat(neuErfasst).containsExactly(neu, alt);
    }

    private static MimeMessage nachrichtMitEmpfangsdatum(Session session, String id, Instant datum) throws Exception {
        MimeMessage nachricht = new MimeMessage(session) {
            @Override
            public Date getReceivedDate() {
                return Date.from(datum);
            }
        };
        nachricht.setFrom("inhaber@example.invalid");
        nachricht.setText("Synthetischer Text");
        nachricht.saveChanges();
        nachricht.setHeader("Message-ID", id);
        return nachricht;
    }

    @Test
    void gmailLabelBleibtUngelesenUndWirdWederVerschobenNochAbonniert() throws Exception {
        TestPostfach test = TestPostfach.neu();
        String label = "Gmail";
        test.ordnerAnlegen(label);
        String id = zustellen(test, label, "Gmail-Nachricht");
        Set<Flags.Flag> vorher = test.flags(label, id);
        assertThat(vorher).doesNotContain(Flags.Flag.SEEN);
        assertThat(test.ordnerAbonniert(label)).isFalse();
        ImapPostfach postfach = postfach();
        Postfach zugang = new Postfach(TestPostfach.HOST, TestPostfach.port(), test.login());
        List<String> gelesen = new ArrayList<>();

        assertThat(postfach.abrufenNurLesend(zugang, test.passwort(), label, LocalDate.of(2020, 1, 1), 10,
                n -> {
                    gelesen.add(n.messageId());
                    return Ziel.ARCHIVIERT;
                })).isEqualTo(new Abruf(1, 0));
        assertThat(postfach.abrufenNurLesend(zugang, test.passwort(), label, LocalDate.of(2020, 1, 1), 10,
                n -> {
                    gelesen.add(n.messageId());
                    return Ziel.ARCHIVIERT;
                })).isEqualTo(new Abruf(1, 0));

        assertThat(gelesen).containsExactly(id, id);
        assertThat(test.ordner(label)).containsExactly(id);
        assertThat(test.flags(label, id)).isEqualTo(vorher);
        assertThat(test.ordnerAbonniert(label)).isFalse();
    }

    @Test
    void falschesGmailPasswortWirdAlsAnmeldefehlerOhnePasswortWeitergereicht() throws Exception {
        TestPostfach test = TestPostfach.neu();
        Postfach zugang = new Postfach(TestPostfach.HOST, TestPostfach.port(), test.login());
        String falsch = "synthetisches-falsches-passwort";

        try (LogMitschnitt log = LogMitschnitt.starten()) {
            assertThatThrownBy(() -> postfach().abrufenNurLesend(zugang, falsch, "INBOX",
                    LocalDate.of(2020, 1, 1), 10, n -> Ziel.ARCHIVIERT))
                    .isInstanceOf(PostfachNichtErreichbar.class)
                    .hasMessage("Anmeldung")
                    .hasMessageNotContaining(falsch);
            assertThat(log.volltext()).doesNotContain(falsch);
        }
    }

    @Test
    void loggtFuerImapOrdnerNurDieKennung() throws Exception {
        TestPostfach test = TestPostfach.neu();
        Postfach zugang = new Postfach(TestPostfach.HOST, TestPostfach.port(), test.login());
        String archiviert = "SYNTHETISCHES_ORDNERLABEL_4711";
        String quarantaene = "SYNTHETISCHES_ORDNERLABEL_4712";

        try (LogMitschnitt log = LogMitschnitt.starten()) {
            postfach(archiviert, quarantaene).abrufen(zugang, test.passwort(), 10, n -> Ziel.ARCHIVIERT);

            String imapLog = log.eintraege().stream()
                    .filter(eintrag -> ImapPostfach.class.getName().equals(eintrag.getLoggerName()))
                    .map(log::nachricht)
                    .reduce("", (links, rechts) -> links + "\n" + rechts);
            assertThat(imapLog)
                    .contains("IMAP-Ordner archiviert angelegt", "IMAP-Ordner quarantaene angelegt")
                    .doesNotContain(archiviert, quarantaene);
        }
    }

    @Test
    void gmailAbrufBeachtetStartdatumUndMaxJeLauf() throws Exception {
        TestPostfach test = TestPostfach.neu();
        String label = "Gmail";
        test.ordnerAnlegen(label);
        String erste = zustellen(test, label, "Gmail-Nachricht 1");
        zustellen(test, label, "Gmail-Nachricht 2");
        Postfach zugang = new Postfach(TestPostfach.HOST, TestPostfach.port(), test.login());
        List<String> gelesen = new ArrayList<>();

        assertThat(postfach().abrufenNurLesend(zugang, test.passwort(), label, LocalDate.of(2020, 1, 1), 1,
                nachricht -> {
                    gelesen.add(nachricht.messageId());
                    return Ziel.ARCHIVIERT;
                })).isEqualTo(new Abruf(1, 0));
        assertThat(gelesen).hasSize(1);
        assertThat(gelesen).contains(erste);

        assertThat(postfach().abrufenNurLesend(zugang, test.passwort(), label,
                LocalDate.now(ZoneOffset.UTC).plusDays(2), 10, n -> Ziel.ARCHIVIERT))
                .isEqualTo(new Abruf(0, 0));
    }

    @Test
    void gmailStartdatumGiltInklusiveAbMitternachtUtcAuchMitCursorUndLaufgrenze() throws Exception {
        TestPostfach test = TestPostfach.neu();
        String label = "Gmail";
        test.ordnerAnlegen(label);
        Properties eigenschaften = new Properties();
        eigenschaften.setProperty("mail.imaps.ssl.trust", TestPostfach.HOST);
        Session session = Session.getInstance(eigenschaften);
        String davor = "<davor-" + UUID.randomUUID() + "@test.example.invalid>";
        String grenze = "<grenze-" + UUID.randomUUID() + "@test.example.invalid>";
        String danach = "<danach-" + UUID.randomUUID() + "@test.example.invalid>";
        try (Store store = session.getStore("imaps")) {
            store.connect(TestPostfach.HOST, TestPostfach.port(), test.login(), test.passwort());
            store.getFolder(label).appendMessages(new Message[] {
                    nachrichtMitEmpfangsdatum(session, davor, Instant.parse("2020-03-01T23:59:59Z")),
                    nachrichtMitEmpfangsdatum(session, grenze, Instant.parse("2020-03-02T00:00:00Z")),
                    nachrichtMitEmpfangsdatum(session, danach, Instant.parse("2020-03-02T00:00:01Z"))
            });
        }
        Postfach zugang = new Postfach(TestPostfach.HOST, TestPostfach.port(), test.login());
        AtomicReference<GmailFortschritt> fortschritt = new AtomicReference<>();
        List<String> gelesen = new ArrayList<>();
        PostfachPort.Verarbeiter verarbeiter = nachricht -> {
            gelesen.add(nachricht.messageId());
            return Ziel.ARCHIVIERT;
        };
        for (int lauf = 0; lauf < 2; lauf++) {
            assertThat(postfach().abrufenNurLesend(zugang, test.passwort(), label, LocalDate.of(2020, 3, 2),
                    Optional.ofNullable(fortschritt.get()), 1, verarbeiter, fortschritt::set))
                    .isEqualTo(new Abruf(1, 0));
        }
        assertThat(gelesen).containsExactly(grenze, danach);
    }

    @Test
    void gmailFortschrittLiestMehrAlsMaxJeLaufUeberMehrereLaeufeOhneDoppelte() throws Exception {
        TestPostfach test = TestPostfach.neu();
        String label = "Gmail";
        test.ordnerAnlegen(label);
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            ids.add(zustellen(test, label, "Synthetische Gmail-Nachricht " + i));
        }
        Postfach zugang = new Postfach(TestPostfach.HOST, TestPostfach.port(), test.login());
        AtomicReference<GmailFortschritt> fortschritt = new AtomicReference<>();
        List<String> empfangen = new ArrayList<>();
        Set<String> importiert = new HashSet<>();

        for (int lauf = 0; lauf < 3; lauf++) {
            Abruf abruf = postfach().abrufenNurLesend(zugang, test.passwort(), label, LocalDate.of(2020, 1, 1),
                    Optional.ofNullable(fortschritt.get()), 2, nachricht -> {
                        empfangen.add(nachricht.messageId());
                        assertThat(importiert.add(nachricht.messageId())).isTrue();
                        return Ziel.ARCHIVIERT;
                    }, fortschritt::set);

            assertThat(abruf).isEqualTo(new Abruf(lauf < 2 ? 2 : 1, 0));
        }

        assertThat(empfangen).containsExactlyElementsOf(ids);
        assertThat(importiert).containsExactlyInAnyOrderElementsOf(ids);
        assertThat(fortschritt.get()).isNotNull();
        assertThat(fortschritt.get().uid()).isPositive();
    }

    @Test
    void gmailAendertUidValidityUndStartetDannAbStartdatumNeu() throws Exception {
        TestPostfach test = TestPostfach.neu();
        String label = "Gmail";
        test.ordnerAnlegen(label);
        List<String> ids = List.of(zustellen(test, label, "Erste synthetische Nachricht"),
                zustellen(test, label, "Zweite synthetische Nachricht"));
        Postfach zugang = new Postfach(TestPostfach.HOST, TestPostfach.port(), test.login());
        GmailFortschritt veraltet = new GmailFortschritt(label, 9_000_000_000L, Long.MAX_VALUE);
        AtomicReference<GmailFortschritt> fortschritt = new AtomicReference<>(veraltet);
        List<String> erneutGelesen = new ArrayList<>();
        Set<String> bereitsImportiert = new HashSet<>(ids);
        List<String> neuImportiert = new ArrayList<>();

        Abruf abruf = postfach().abrufenNurLesend(zugang, test.passwort(), label, LocalDate.of(2020, 1, 1),
                Optional.of(veraltet), 10, nachricht -> {
                    erneutGelesen.add(nachricht.messageId());
                    if (bereitsImportiert.add(nachricht.messageId())) {
                        neuImportiert.add(nachricht.messageId());
                    }
                    return Ziel.ARCHIVIERT;
                }, fortschritt::set);

        assertThat(abruf).isEqualTo(new Abruf(2, 0));
        assertThat(erneutGelesen).containsExactlyElementsOf(ids);
        assertThat(neuImportiert).isEmpty();
        assertThat(fortschritt.get().uidValidity()).isNotEqualTo(veraltet.uidValidity());
        assertThat(fortschritt.get().uid()).isPositive();
    }

    @Test
    void geaendertesGmailLabelSetztSeinenCursorZurueck() throws Exception {
        TestPostfach test = TestPostfach.neu();
        String label = "Gmail";
        test.ordnerAnlegen(label);
        String id = zustellen(test, label, "Synthetische Gmail-Nachricht");
        Postfach zugang = new Postfach(TestPostfach.HOST, TestPostfach.port(), test.login());
        GmailFortschritt andererLabel = new GmailFortschritt("Anderes Label", 17L, Long.MAX_VALUE);
        AtomicReference<GmailFortschritt> fortschritt = new AtomicReference<>(andererLabel);
        List<String> gelesen = new ArrayList<>();

        Abruf abruf = postfach().abrufenNurLesend(zugang, test.passwort(), label, LocalDate.of(2020, 1, 1),
                Optional.of(andererLabel), 10, nachricht -> {
                    gelesen.add(nachricht.messageId());
                    return Ziel.ARCHIVIERT;
                }, fortschritt::set);

        assertThat(abruf).isEqualTo(new Abruf(1, 0));
        assertThat(gelesen).containsExactly(id);
        assertThat(fortschritt.get().label()).isEqualTo(label);
        assertThat(fortschritt.get().uid()).isPositive();
    }

    @Test
    void gmailVerarbeitungsfehlerSchiebtDenCursorNichtUeberDieFehlgeschlageneUid() throws Exception {
        TestPostfach test = TestPostfach.neu();
        String label = "Gmail";
        test.ordnerAnlegen(label);
        List<String> ids = List.of(zustellen(test, label, "Erste synthetische Nachricht"),
                zustellen(test, label, "Zweite synthetische Nachricht"),
                zustellen(test, label, "Dritte synthetische Nachricht"));
        Postfach zugang = new Postfach(TestPostfach.HOST, TestPostfach.port(), test.login());
        AtomicReference<GmailFortschritt> fortschritt = new AtomicReference<>();
        List<String> fehlgeschlagenerLauf = new ArrayList<>();

        Abruf ersterLauf = postfach().abrufenNurLesend(zugang, test.passwort(), label, LocalDate.of(2020, 1, 1),
                Optional.empty(), 3, nachricht -> {
                    fehlgeschlagenerLauf.add(nachricht.messageId());
                    if (nachricht.messageId().equals(ids.get(1))) {
                        throw new IllegalStateException("synthetischer Verarbeitungsfehler");
                    }
                    return Ziel.ARCHIVIERT;
                }, fortschritt::set);

        assertThat(ersterLauf).isEqualTo(new Abruf(1, 1));
        assertThat(fortschritt.get().uid()).isPositive();
        List<String> wiederholterLauf = new ArrayList<>();
        Abruf zweiterLauf = postfach().abrufenNurLesend(zugang, test.passwort(), label, LocalDate.of(2020, 1, 1),
                Optional.of(fortschritt.get()), 3, nachricht -> {
                    wiederholterLauf.add(nachricht.messageId());
                    return Ziel.ARCHIVIERT;
                }, fortschritt::set);

        assertThat(fehlgeschlagenerLauf).containsExactly(ids.get(0), ids.get(1));
        assertThat(wiederholterLauf).containsExactly(ids.get(1), ids.get(2));
        assertThat(zweiterLauf).isEqualTo(new Abruf(2, 0));
    }

    @Test
    void uebergrosseGmailNachrichtWirdAbgelehntUndDerNaechsteLaufLiestDieFolgende() throws Exception {
        TestPostfach test = TestPostfach.neu();
        String label = "Gmail";
        test.ordnerAnlegen(label);
        String gross = zustellen(test, label, "Synthetische Nachricht " + "x".repeat(2000));
        String klein = zustellen(test, label, "Kleine Nachricht");
        Postfach zugang = new Postfach(TestPostfach.HOST, TestPostfach.port(), test.login());
        ImapPostfach postfach = new ImapPostfach(Duration.ofSeconds(10), "Archiviert", "Quarantaene",
                Optional.of(Path.of(System.getProperty("user.dir"), "target", "greenmail", "ca.pem")), verzeichnis,
                1000, Duration.ofHours(1), 100 * 1024, Clock.systemUTC());
        AtomicReference<GmailFortschritt> fortschritt = new AtomicReference<>();
        List<String> abgelehnt = new ArrayList<>();
        List<String> gelesen = new ArrayList<>();
        PostfachPort.Verarbeiter verarbeiter = new PostfachPort.Verarbeiter() {
            @Override
            public Ziel verarbeiten(PostfachPort.Nachricht nachricht) {
                gelesen.add(nachricht.messageId());
                return Ziel.ARCHIVIERT;
            }

            @Override
            public void zuGross(String id) {
                abgelehnt.add(id);
            }
        };
        assertThat(postfach.abrufenNurLesend(zugang, test.passwort(), label, LocalDate.of(2020, 1, 1),
                Optional.empty(), 1, verarbeiter, fortschritt::set)).isEqualTo(new Abruf(1, 0));
        assertThat(abgelehnt).containsExactly(gross);
        assertThat(postfach.abrufenNurLesend(zugang, test.passwort(), label, LocalDate.of(2020, 1, 1),
                Optional.of(fortschritt.get()), 1, verarbeiter, fortschritt::set)).isEqualTo(new Abruf(1, 0));
        assertThat(gelesen).containsExactly(klein);
        assertThat(abgelehnt).containsExactly(gross);
    }

    @Test
    void fehlerBeimSpeichernDerAblehnungHaeltDenCursorBisZumErfolgreichenFolgelaufAn() throws Exception {
        TestPostfach test = TestPostfach.neu();
        String label = "Gmail";
        test.ordnerAnlegen(label);
        String gross = zustellen(test, label, "Synthetische Nachricht " + "x".repeat(2000));
        Postfach zugang = new Postfach(TestPostfach.HOST, TestPostfach.port(), test.login());
        ImapPostfach postfach = new ImapPostfach(Duration.ofSeconds(10), "Archiviert", "Quarantaene",
                Optional.of(Path.of(System.getProperty("user.dir"), "target", "greenmail", "ca.pem")), verzeichnis,
                1000, Duration.ofHours(1), 100 * 1024, Clock.systemUTC());
        AtomicReference<GmailFortschritt> fortschritt = new AtomicReference<>();
        List<String> gespeichert = new ArrayList<>();
        PostfachPort.Verarbeiter fehlerhaft = new PostfachPort.Verarbeiter() {
            @Override
            public Ziel verarbeiten(PostfachPort.Nachricht nachricht) {
                throw new AssertionError("Übergrosse Nachricht darf nicht heruntergeladen werden");
            }

            @Override
            public void zuGross(String id) {
                throw new IllegalStateException("vorübergehender Speicherfehler");
            }
        };
        assertThat(postfach.abrufenNurLesend(zugang, test.passwort(), label, LocalDate.of(2020, 1, 1),
                Optional.empty(), 1, fehlerhaft, fortschritt::set)).isEqualTo(new Abruf(0, 1));
        assertThat(fortschritt.get().uid()).isZero();
        PostfachPort.Verarbeiter wiederholung = new PostfachPort.Verarbeiter() {
            @Override
            public Ziel verarbeiten(PostfachPort.Nachricht nachricht) {
                throw new AssertionError("Übergrosse Nachricht darf nicht heruntergeladen werden");
            }

            @Override
            public void zuGross(String id) {
                gespeichert.add(id);
            }
        };
        assertThat(postfach.abrufenNurLesend(zugang, test.passwort(), label, LocalDate.of(2020, 1, 1),
                Optional.of(fortschritt.get()), 1, wiederholung, fortschritt::set)).isEqualTo(new Abruf(1, 0));
        assertThat(gespeichert).containsExactly(gross);
        assertThat(fortschritt.get().uid()).isPositive();
    }

    @Test
    void eineNachrichtDieScheitertWirdZurueckgestelltUndBlockiertDieUebrigenNicht() throws Exception {
        TestPostfach test = TestPostfach.neu();
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            ids.add(zustellen(test, "Nachricht " + i));
        }
        MutableUhr uhr = new MutableUhr(Instant.parse("2026-11-13T10:00:00Z"));
        ImapPostfach postfach = new ImapPostfach(Duration.ofSeconds(10), "Archiviert", "Quarantaene",
                Optional.of(Path.of(System.getProperty("user.dir"), "target", "greenmail", "ca.pem")), verzeichnis,
                60_000_000L, Duration.ofHours(1), 100 * 1024, uhr);
        Postfach zugang = new Postfach(TestPostfach.HOST, TestPostfach.port(), test.login());
        List<String> gesehen = new ArrayList<>();
        Abruf erster = postfach.abrufen(zugang, test.passwort(), 1, n -> {
            gesehen.add(n.messageId());
            if (n.messageId().equals(ids.getFirst())) {
                throw new IllegalStateException("immer kaputt");
            }
            return Ziel.ARCHIVIERT;
        });
        assertThat(erster).isEqualTo(new Abruf(0, 1));
        // der zweite Abruf überspringt die gescheiterte Nachricht und nimmt die nächste
        Abruf zweiter = postfach.abrufen(zugang, test.passwort(), 1, n -> {
            gesehen.add(n.messageId());
            return Ziel.ARCHIVIERT;
        });
        assertThat(zweiter).isEqualTo(new Abruf(1, 0, 1));
        assertThat(gesehen).containsExactly(ids.get(0), ids.get(1));
        assertThat(test.ordner("Archiviert")).containsExactly(ids.get(1));
        // nach der Wartezeit kommt die gescheiterte Nachricht wieder zuerst
        uhr.jetzt = uhr.jetzt.plus(Duration.ofHours(1));
        postfach.abrufen(zugang, test.passwort(), 1, n -> {
            gesehen.add(n.messageId());
            return Ziel.ARCHIVIERT;
        });
        assertThat(gesehen.getLast()).isEqualTo(ids.getFirst());
        assertThat(test.ordner("INBOX")).containsExactly(ids.get(2));
    }

    @Test
    void zurueckgestellteNachrichtBelegtKeinKontingentBeiDerVorauswahl() throws Exception {
        TestPostfach test = TestPostfach.neu();
        String erste = zustellenMitAbsender(test, "inhaber@example.invalid");
        String zweite = zustellenMitAbsender(test, "inhaber@example.invalid");
        Zulassungsliste zulassung = Zulassungsliste.aus(List.of("inhaber@example.invalid"));
        Postfach zugang = new Postfach(TestPostfach.HOST, TestPostfach.port(), test.login());
        ImapPostfach postfach = postfachMitGrenze("mail-auth");

        assertThat(postfach.abrufen(zugang, test.passwort(), 1, 0, zulassung, nachricht -> {
            if (nachricht.messageId().equals(erste)) {
                throw new IllegalStateException("synthetischer Fehler");
            }
            return Ziel.ARCHIVIERT;
        })).isEqualTo(new Abruf(0, 1));
        assertThat(postfach.abrufen(zugang, test.passwort(), 1, 0, zulassung, nachricht -> Ziel.ARCHIVIERT))
                .isEqualTo(new Abruf(1, 0, 1, 0, 0));

        assertThat(test.ordner("INBOX")).containsExactly(erste);
        assertThat(test.ordner("Archiviert")).containsExactly(zweite);
    }

    @Test
    void fehlerBeimGebundeltenKopfzeilenabrufMeldetDenAbrufAlsNichtErreichbar() throws Exception {
        TestPostfach test = TestPostfach.neu();
        String id = zustellen(test, "Synthetische Nachricht");
        Postfach zugang = new Postfach(TestPostfach.HOST, TestPostfach.port(), test.login());
        ImapPostfach postfach = new ImapPostfach(Duration.ofSeconds(10), "Archiviert", "Quarantaene",
                Optional.of(Path.of(System.getProperty("user.dir"), "target", "greenmail", "ca.pem")), verzeichnis,
                60_000_000L, Duration.ofHours(1), 100 * 1024, "mail-auth", Clock.systemUTC(), 1,
                Duration.ofSeconds(5), Duration.ofMillis(500)) {
            @Override
            void kopfzeilenLaden(Folder eingang, Message[] nachrichten) throws MessagingException {
                throw new MessagingException("synthetischer Abruffehler");
            }
        };

        assertThatThrownBy(() -> postfach.abrufen(zugang, test.passwort(), 10, nachricht -> Ziel.ARCHIVIERT))
                .isInstanceOf(PostfachNichtErreichbar.class);
        assertThat(test.ordner("INBOX")).containsExactly(id);
    }

    @Test
    void wartenZaehltNichtAlsWiederholterNachrichtenfehler() throws Exception {
        TestPostfach test = TestPostfach.neu();
        String id = zustellen(test, "Synthetische Nachricht");
        MutableUhr uhr = new MutableUhr(Instant.parse("2026-11-13T10:00:00Z"));
        ImapPostfach postfach = postfachMitUhr(uhr);
        Postfach zugang = new Postfach(TestPostfach.HOST, TestPostfach.port(), test.login());
        var fehler = (PostfachPort.Verarbeiter) nachricht -> {
            throw new IllegalStateException("synthetischer Fehler");
        };

        assertThat(postfach.abrufen(zugang, test.passwort(), 1, fehler))
                .isEqualTo(new Abruf(0, 1, 0, 0));
        assertThat(postfach.abrufen(zugang, test.passwort(), 1, nachricht -> Ziel.ARCHIVIERT))
                .isEqualTo(new Abruf(0, 0, 1, 0));

        uhr.jetzt = uhr.jetzt.plus(Duration.ofHours(1));
        assertThat(postfach.abrufen(zugang, test.passwort(), 1, nachricht -> Ziel.ARCHIVIERT))
                .isEqualTo(new Abruf(1, 0, 0, 0));
        assertThat(test.ordner("Archiviert")).containsExactly(id);
    }

    @Test
    void zweiteTatsaechlicheVerarbeitungZaehltUndErfolgBeendetDiePhase() throws Exception {
        TestPostfach test = TestPostfach.neu();
        String id = zustellen(test, "Synthetische Nachricht");
        MutableUhr uhr = new MutableUhr(Instant.parse("2026-11-13T10:00:00Z"));
        ImapPostfach postfach = postfachMitUhr(uhr);
        Postfach zugang = new Postfach(TestPostfach.HOST, TestPostfach.port(), test.login());
        var fehler = (PostfachPort.Verarbeiter) nachricht -> {
            throw new IllegalStateException("synthetischer Fehler");
        };

        assertThat(postfach.abrufen(zugang, test.passwort(), 1, fehler))
                .isEqualTo(new Abruf(0, 1, 0, 0));
        uhr.jetzt = uhr.jetzt.plus(Duration.ofHours(1));
        assertThat(postfach.abrufen(zugang, test.passwort(), 1, fehler))
                .isEqualTo(new Abruf(0, 1, 0, 1));
        uhr.jetzt = uhr.jetzt.plus(Duration.ofHours(1));
        assertThat(postfach.abrufen(zugang, test.passwort(), 1, nachricht -> Ziel.ARCHIVIERT))
                .isEqualTo(new Abruf(1, 0, 0, 0));
        String neueId = zustellen(test, "Neue synthetische Nachricht");
        uhr.jetzt = uhr.jetzt.plus(Duration.ofHours(1));
        assertThat(postfach.abrufen(zugang, test.passwort(), 1, fehler))
                .isEqualTo(new Abruf(0, 1, 0, 0));
        assertThat(test.ordner("INBOX")).containsExactly(neueId);
    }

    @Test
    void wiederholterFehlerVonAErreichtNachVerbindungsabbruchBeiBDieMeldung() throws Exception {
        TestPostfach test = TestPostfach.neu();
        String a = zustellen(test, "Nachricht A");
        String b = zustellen(test, "Nachricht B");
        MutableUhr uhr = new MutableUhr(Instant.parse("2026-11-13T10:00:00Z"));
        ImapPostfach postfach = postfachMitUhr(uhr);
        Postfach zugang = new Postfach(TestPostfach.HOST, TestPostfach.port(), test.login());
        var fehler = (PostfachPort.Verarbeiter) nachricht -> {
            throw new IllegalStateException("synthetischer Fehler");
        };

        assertThat(postfach.abrufen(zugang, test.passwort(), 10, fehler))
                .isEqualTo(new Abruf(0, 2, 0, 0));
        uhr.jetzt = uhr.jetzt.plus(Duration.ofHours(1));
        assertThatThrownBy(() -> postfach.abrufen(zugang, test.passwort(), 10, nachricht -> {
            if (nachricht.messageId().equals(b)) {
                throw new FolderClosedException(null, "synthetic connection closure");
            }
            throw new IllegalStateException("synthetischer Fehler");
        })).isInstanceOf(PostfachNichtErreichbar.class);
        assertThat(test.ordner("INBOX")).containsExactly(a, b);

        uhr.jetzt = uhr.jetzt.plus(Duration.ofHours(1));
        assertThat(postfach.abrufen(zugang, test.passwort(), 10, nachricht -> {
            if (nachricht.messageId().equals(a)) {
                throw new IllegalStateException("synthetischer Fehler");
            }
            return Ziel.ARCHIVIERT;
        })).isEqualTo(new Abruf(1, 1, 0, 1));
        uhr.jetzt = uhr.jetzt.plus(Duration.ofHours(1));
        assertThat(postfach.abrufen(zugang, test.passwort(), 10, fehler))
                .isEqualTo(new Abruf(0, 1, 0, 1));
    }

    @Test
    void zweiNachrichtenWerdenUnabhaengigImWechselGezählt() throws Exception {
        TestPostfach test = TestPostfach.neu();
        String a = zustellen(test, "Nachricht A");
        MutableUhr uhr = new MutableUhr(Instant.parse("2026-11-13T10:00:00Z"));
        ImapPostfach postfach = postfachMitUhr(uhr);
        Postfach zugang = new Postfach(TestPostfach.HOST, TestPostfach.port(), test.login());
        List<String> versuche = new ArrayList<>();
        var fehler = (PostfachPort.Verarbeiter) nachricht -> {
            versuche.add(nachricht.messageId());
            throw new IllegalStateException("synthetischer Fehler");
        };

        assertThat(postfach.abrufen(zugang, test.passwort(), 1, fehler))
                .isEqualTo(new Abruf(0, 1, 0, 0));
        uhr.jetzt = uhr.jetzt.plus(Duration.ofMinutes(30));
        String b = zustellen(test, "Nachricht B");
        assertThat(postfach.abrufen(zugang, test.passwort(), 1, fehler))
                .isEqualTo(new Abruf(0, 1, 1, 0));
        uhr.jetzt = uhr.jetzt.plus(Duration.ofMinutes(30));
        assertThat(postfach.abrufen(zugang, test.passwort(), 1, fehler))
                .isEqualTo(new Abruf(0, 1, 1, 1));
        uhr.jetzt = uhr.jetzt.plus(Duration.ofMinutes(30));
        assertThat(postfach.abrufen(zugang, test.passwort(), 1, fehler))
                .isEqualTo(new Abruf(0, 1, 1, 1));
        assertThat(versuche).containsExactly(a, b, a, b);
    }

    @Test
    void srA42601() throws Exception {
        TestPostfach erster = TestPostfach.neu();
        TestPostfach zweiter = TestPostfach.neu();
        TestPostfach sammel = TestPostfach.neu();
        String fehler = zustellen(erster, "Nachricht 1");
        String normal = zustellen(erster, "Nachricht 2");
        String spaeter = zustellen(zweiter, "Nachricht 3");
        String sammelFehler = zustellen(sammel, "Nachricht 4");
        String gemeinsam = zustellen(sammel, "Nachricht 4");
        ImapPostfach postfach = postfach();
        List<String> gelesen = new ArrayList<>();
        PostfachPort.Verarbeiter verarbeiter = n -> {
            if (n.messageId().equals(fehler) || n.messageId().equals(sammelFehler)) {
                throw new StackOverflowError();
            }
            gelesen.add(n.messageId());
            return Ziel.ARCHIVIERT;
        };
        assertThat(postfach.abrufen(new Postfach(TestPostfach.HOST, TestPostfach.port(), erster.login()),
                erster.passwort(), 10, verarbeiter)).isEqualTo(new Abruf(1, 1));
        assertThat(postfach.abrufen(new Postfach(TestPostfach.HOST, TestPostfach.port(), zweiter.login()),
                zweiter.passwort(), 10, verarbeiter)).isEqualTo(new Abruf(1, 0));
        assertThat(postfach.abrufen(new Postfach(TestPostfach.HOST, TestPostfach.port(), sammel.login()),
                sammel.passwort(), 10, verarbeiter)).isEqualTo(new Abruf(1, 1));
        assertThat(gelesen).containsExactly(normal, spaeter, gemeinsam);
        assertThat(erster.ordner("INBOX")).containsExactly(fehler);
        assertThat(erster.ordner("Archiviert")).containsExactly(normal);
        assertThat(zweiter.ordner("Archiviert")).containsExactly(spaeter);
        assertThat(sammel.ordner("INBOX")).containsExactly(sammelFehler);
        assertThat(sammel.ordner("Archiviert")).containsExactly(gemeinsam);
    }

    @Test
    void srA42601Quarantaene() throws Exception {
        TestPostfach mandant = TestPostfach.neu();
        TestPostfach sammel = TestPostfach.neu();
        for (TestPostfach test : List.of(mandant, sammel)) {
            MimeMessage nachricht = new MimeMessage(Session.getInstance(new Properties()));
            nachricht.setFrom("sender@example.invalid");
            nachricht.setText("Synthetischer Text");
            nachricht.saveChanges();
            String id = "<" + UUID.randomUUID() + "@test.example.invalid>";
            nachricht.setHeader("Message-ID", id);
            nachricht.setHeader("Authentication-Results",
                    "mail-auth; smtp=pass smtp.mailfrom=a=" + "a.".repeat(30000) + "a@example.invalid");
            test.zustellen(nachricht);
            String normal = zustellen(test, "Synthetische Nachricht");
            ImapPostfach postfach = postfachMitGrenze("mail-auth");
            assertThat(postfach.abrufen(new Postfach(TestPostfach.HOST, TestPostfach.port(), test.login()),
                    test.passwort(), 10, n -> n.absenderpruefung().grund() == Absenderpruefung.Grund.ERGEBNIS_UNGUELTIG
                            ? Ziel.QUARANTAENE : Ziel.ARCHIVIERT)).isEqualTo(new Abruf(2, 0, 0, 0, 1));
            assertThat(test.ordner("Quarantaene")).containsExactly(id);
            assertThat(test.ordner("Archiviert")).containsExactly(normal);
        }
    }

    @Test
    void zugelasseneNachrichtenHabenVorrangUndEineEigeneQuarantaenegrenze() throws Exception {
        TestPostfach test = TestPostfach.neu();
        List<String> quarantaneIds = new ArrayList<>();
        List<String> zugelasseneIds = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            quarantaneIds.add(zustellenMitAbsender(test, "fremd@example.invalid"));
        }
        for (int i = 0; i < 4; i++) {
            zugelasseneIds.add(zustellenMitAbsender(test, "inhaber@example.invalid"));
        }
        Postfach zugang = new Postfach(TestPostfach.HOST, TestPostfach.port(), test.login());
        Zulassungsliste zulassung = Zulassungsliste.aus(List.of("inhaber@example.invalid"));
        List<String> gelesen = new ArrayList<>();
        PostfachPort.Verarbeiter verarbeiter = nachricht -> {
            gelesen.add(nachricht.messageId());
            return zulassung.zugelassen(nachricht.absender()) ? Ziel.ARCHIVIERT : Ziel.QUARANTAENE;
        };
        ImapPostfach postfach = postfachMitGrenze("mail-auth");

        assertThat(postfach.abrufen(zugang, test.passwort(), 2, 3, zulassung, verarbeiter))
                .isEqualTo(new Abruf(5, 0, 0, 0, 3));
        assertThat(gelesen).containsExactly(zugelasseneIds.get(0), zugelasseneIds.get(1),
                quarantaneIds.get(0), quarantaneIds.get(1), quarantaneIds.get(2));
        assertThat(test.ordner("Quarantaene")).containsExactlyElementsOf(quarantaneIds.subList(0, 3));
        assertThat(test.ordner("Archiviert")).containsExactlyElementsOf(zugelasseneIds.subList(0, 2));

        gelesen.clear();
        assertThat(postfach.abrufen(zugang, test.passwort(), 2, 3, zulassung, verarbeiter))
                .isEqualTo(new Abruf(5, 0, 0, 0, 3));
        assertThat(gelesen).containsExactly(zugelasseneIds.get(2), zugelasseneIds.get(3),
                quarantaneIds.get(3), quarantaneIds.get(4), quarantaneIds.get(5));
        assertThat(test.ordner("INBOX")).containsExactly(quarantaneIds.getLast());
    }

    @Test
    void quarantaneKontingentErgaenztDenNichtVerbrauchtenVorzugsanteil() throws Exception {
        TestPostfach test = TestPostfach.neu();
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < 61; i++) {
            ids.add(zustellenMitAbsender(test, "fremd@example.invalid"));
        }
        Postfach zugang = new Postfach(TestPostfach.HOST, TestPostfach.port(), test.login());
        Zulassungsliste zulassung = Zulassungsliste.aus(List.of("inhaber@example.invalid"));
        ImapPostfach postfach = postfachMitGrenze("mail-auth");

        assertThat(postfach.abrufen(zugang, test.passwort(), 50, 10, zulassung,
                nachricht -> Ziel.QUARANTAENE)).isEqualTo(new Abruf(60, 0, 0, 0, 60));
        assertThat(test.ordner("Quarantaene")).containsExactlyElementsOf(ids.subList(0, 60));
        assertThat(test.ordner("INBOX")).containsExactly(ids.getLast());
    }

    @Test
    void kopfzeilenWerdenGebundeltUndVorauswahlStopptBeiVollenGruppen() throws Exception {
        TestPostfach test = TestPostfach.neu();
        List<String> quarantaneIds = new ArrayList<>();
        List<String> zugelasseneIds = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            quarantaneIds.add(zustellenMitAbsender(test, "fremd@example.invalid"));
        }
        for (int i = 0; i < 5; i++) {
            zugelasseneIds.add(zustellenMitAbsender(test, "inhaber@example.invalid"));
        }
        Zulassungsliste zulassung = Zulassungsliste.aus(List.of("inhaber@example.invalid"));
        AtomicInteger kopfzeilenAbrufe = new AtomicInteger();
        AtomicInteger klassifizierteNachrichten = new AtomicInteger();
        ImapPostfach postfach = new ImapPostfach(Duration.ofSeconds(10), "Archiviert", "Quarantaene",
                Optional.of(Path.of(System.getProperty("user.dir"), "target", "greenmail", "ca.pem")), verzeichnis,
                60_000_000L, Duration.ofHours(1), 100 * 1024, "mail-auth", Clock.systemUTC(), 1,
                Duration.ofSeconds(5), Duration.ofMillis(500)) {
            @Override
            void kopfzeilenLaden(Folder eingang, Message[] nachrichten) throws MessagingException {
                kopfzeilenAbrufe.incrementAndGet();
                super.kopfzeilenLaden(eingang, nachrichten);
            }

            @Override
            boolean absenderZugelassen(Message nachricht, Zulassungsliste liste) {
                klassifizierteNachrichten.incrementAndGet();
                return super.absenderZugelassen(nachricht, liste);
            }
        };

        assertThat(postfach.abrufen(new Postfach(TestPostfach.HOST, TestPostfach.port(), test.login()),
                test.passwort(), 2, 1, zulassung,
                nachricht -> zulassung.zugelassen(nachricht.absender()) ? Ziel.ARCHIVIERT : Ziel.QUARANTAENE))
                .isEqualTo(new Abruf(3, 0, 0, 0, 1));

        assertThat(kopfzeilenAbrufe).hasValue(1);
        assertThat(klassifizierteNachrichten).hasValue(7);
        assertThat(test.ordner("Quarantaene")).containsExactly(quarantaneIds.getFirst());
        assertThat(test.ordner("Archiviert")).containsExactlyElementsOf(zugelasseneIds.subList(0, 2));
    }

    @Test
    void srA42601Gmail() throws Exception {
        TestPostfach test = TestPostfach.neu();
        String label = "Gmail";
        test.ordnerAnlegen(label);
        String erste = zustellen(test, label, "Nachricht 1");
        String zweite = zustellen(test, label, "Nachricht 2");
        Postfach zugang = new Postfach(TestPostfach.HOST, TestPostfach.port(), test.login());
        AtomicReference<GmailFortschritt> fortschritt = new AtomicReference<>();
        ImapPostfach postfach = postfach();
        assertThat(postfach.abrufenNurLesend(zugang, test.passwort(), label, LocalDate.of(2020, 1, 1),
                Optional.empty(), 10, n -> { throw new StackOverflowError(); }, fortschritt::set))
                .isEqualTo(new Abruf(0, 1));
        assertThat(fortschritt.get().uid()).isZero();
        List<String> gelesen = new ArrayList<>();
        assertThat(postfach.abrufenNurLesend(zugang, test.passwort(), label, LocalDate.of(2020, 1, 1),
                Optional.of(fortschritt.get()), 10, n -> {
                    gelesen.add(n.messageId());
                    return Ziel.ARCHIVIERT;
                }, fortschritt::set)).isEqualTo(new Abruf(2, 0));
        assertThat(gelesen).containsExactly(erste, zweite);
    }

    private static String zustellen(TestPostfach test, String betreff) throws Exception {
        return zustellen(test, "INBOX", betreff);
    }

    private static String zustellen(TestPostfach test, String ordner, String betreff) throws Exception {
        MimeMessage nachricht = new MimeMessage(Session.getInstance(new Properties()));
        nachricht.setFrom("inhaber@example.invalid");
        nachricht.setSubject(betreff);
        nachricht.setText("Synthetischer Text");
        nachricht.saveChanges();
        String id = "<" + UUID.randomUUID() + "@test.example.invalid>";
        nachricht.setHeader("Message-ID", id);
        if ("INBOX".equals(ordner)) {
            test.zustellen(nachricht);
        } else {
            // GreenMail delivers to INBOX, then copies synthetically into the label under test.
            test.zustellen(nachricht);
            test.kopieren("INBOX", ordner, id);
        }
        return id;
    }

    private static String zustellenMitAbsender(TestPostfach test, String absender) throws Exception {
        MimeMessage nachricht = new MimeMessage(Session.getInstance(new Properties()));
        nachricht.setFrom(absender);
        nachricht.setText("Synthetischer Text");
        nachricht.saveChanges();
        String id = "<" + UUID.randomUUID() + "@test.example.invalid>";
        nachricht.setHeader("Message-ID", id);
        nachricht.setHeader("Authentication-Results", "mail-auth; dmarc=pass header.from=example.invalid");
        test.zustellen(nachricht);
        return id;
    }

    private ImapPostfach postfach() {
        return postfach("Archiviert", "Quarantaene");
    }

    private ImapPostfach postfach(String archiviert, String quarantaene) {
        return new ImapPostfach(Duration.ofSeconds(10), archiviert, quarantaene,
                Optional.of(Path.of(System.getProperty("user.dir"), "target", "greenmail", "ca.pem")), verzeichnis,
                60_000_000L, Duration.ofHours(1), 100 * 1024, Clock.systemUTC());
    }

    private static final class MutableUhr extends Clock {
        Instant jetzt;

        MutableUhr(Instant jetzt) {
            this.jetzt = jetzt;
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return jetzt;
        }
    }
}
