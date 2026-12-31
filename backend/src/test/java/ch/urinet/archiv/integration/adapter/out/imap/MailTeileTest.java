package ch.urinet.archiv.integration.adapter.out.imap;

import ch.urinet.archiv.integration.application.mail.PostfachPort.Anhang;
import ch.urinet.archiv.integration.domain.mail.Absenderpruefung;
import jakarta.activation.DataHandler;
import jakarta.mail.Part;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import jakarta.mail.internet.MimeUtility;
import jakarta.mail.util.ByteArrayDataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

/**
 * Auswahl der Anhänge und des Textes (Spec 02, Req 1.2, 1.3): eingebettete Bilder sind kein Anhang, angehängte
 * Nachrichten werden bis zur Tiefe {@value MailTeile#MAX_TIEFE} gelesen. Die Nachrichten werden wie vom Server
 * geschrieben und wieder gelesen; nur synthetische Inhalte.
 */
class MailTeileTest {

    private static final Session SITZUNG = Session.getInstance(new Properties());
    private static final byte[] PDF = "%PDF-1.4\n% Test\n%%EOF\n".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 0, 0};
    /** wie {@code archiv.mail.eingebettet-ab} */
    private static final long SCHWELLE = 100 * 1024;

    @TempDir
    Path verzeichnis;

    @Test
    void gmailBrichtBeiNichtLesbaremAnhangAbStattIhnZuUeberspringen() throws Exception {
        MimeMultipart gemischt = new MimeMultipart("mixed");
        gemischt.addBodyPart(datei(PDF, "application/pdf", "synthetisch.pdf", Part.ATTACHMENT, null));
        MimeMessage nachricht = neuGelesen(nachricht(gemischt));
        Path fehlendesVerzeichnis = verzeichnis.resolve("fehlt");

        assertThatThrownBy(() -> MailTeile.lesen(nachricht, fehlendesVerzeichnis, SCHWELLE, true))
                .isInstanceOf(IllegalStateException.class);
        assertThat(MailTeile.lesen(nachricht, fehlendesVerzeichnis, SCHWELLE).anhaenge()).isEmpty();
    }

    @Test
    void htmlOhneMarkupSkripteUndStile() {
        assertThat(MailTeile.ohneMarkup("<html><head><style>p{}</style></head><body><p>Guten Tag</p>"
                + "<script>alert(1)</script>Rechnung&nbsp;&amp;&nbsp;Offerte<br>Gruss</body></html>"))
                .isEqualTo("Guten Tag\nRechnung & Offerte\nGruss");
    }

    @Test
    void absenderbestaetigungVerlangtErgebnisDesKonfiguriertenEmpfangsservers() throws Exception {
        MimeMessage nachricht = nachrichtFuerAbsenderpruefung();
        nachricht.setHeader("Authentication-Results", "mail-auth; dmarc=pass header.from=example.invalid");
        MimeMessage bestaetigt = neuGelesen(nachricht);

        assertThat(MailTeile.absenderBestaetigt(bestaetigt, "mail-auth")).isTrue();
        assertThat(MailTeile.absenderBestaetigt(bestaetigt, "")).isFalse();

        bestaetigt.setHeader("Authentication-Results",
                "\"mail-auth\" 1; dmarc=pass header.from=example.invalid");
        assertThat(MailTeile.absenderBestaetigt(neuGelesen(bestaetigt), "mail-auth")).isTrue();

        bestaetigt.setHeader("Authentication-Results", "anderer-auth; dmarc=pass header.from=example.invalid");
        assertThat(MailTeile.absenderBestaetigt(bestaetigt, "mail-auth")).isFalse();
    }

    @Test
    void absenderpruefungGibtNurBegrenzteProtokolldatenZurueck() throws Exception {
        MimeMessage nachricht = nachrichtFuerAbsenderpruefung();
        nachricht.setHeader("Authentication-Results", "mail-auth; dmarc=pass header.from=example.invalid");

        assertThat(MailTeile.absenderpruefung(neuGelesen(nachricht), "mail-auth"))
                .isEqualTo(new Absenderpruefung(true, Absenderpruefung.Grund.BESTAETIGT,
                        Optional.of("mail-auth"), Absenderpruefung.DmarcErgebnis.PASS));

        nachricht.setHeader("Authentication-Results", "fremd-auth; dmarc=pass header.from=example.invalid");
        assertThat(MailTeile.absenderpruefung(neuGelesen(nachricht), "mail-auth"))
                .isEqualTo(new Absenderpruefung(false, Absenderpruefung.Grund.AUTHSERV_ID_ABWEICHEND,
                        Optional.of("fremd-auth"), Absenderpruefung.DmarcErgebnis.PASS));
    }

    @Test
    void absenderbestaetigungBeachtetKommentareUndQuotedStrings() throws Exception {
        MimeMessage nachricht = nachrichtFuerAbsenderpruefung();
        nachricht.setHeader("Authentication-Results",
                "mail-auth (synthetic receiver); dmarc / 1 = pass (aligned) reason=\"synthetic; marker\" "
                        + "header (synthetic) . from=example.invalid");
        assertThat(MailTeile.absenderBestaetigt(neuGelesen(nachricht), "mail-auth")).isTrue();

        nachricht.setHeader("Authentication-Results",
                "mail-auth; dmarc=pass reason=\"synthetic header\" header.from=another.invalid");
        assertThat(MailTeile.absenderBestaetigt(neuGelesen(nachricht), "mail-auth")).isFalse();
    }

    @Test
    void absenderbestaetigungAkzeptiertNurPassendenDmarcTrefferImOberstenKopf() throws Exception {
        MimeMessage nachricht = nachrichtFuerAbsenderpruefung();
        nachricht.setHeader("Authentication-Results", "mail-auth; dmarc=fail header.from=example.invalid");
        assertThat(MailTeile.absenderBestaetigt(neuGelesen(nachricht), "mail-auth")).isFalse();

        nachricht.setHeader("Authentication-Results", "mail-auth; dkim=pass header.d=example.invalid");
        assertThat(MailTeile.absenderBestaetigt(neuGelesen(nachricht), "mail-auth")).isFalse();

        nachricht.addHeader("Authentication-Results", "mail-auth; dmarc=pass header.from=example.invalid");
        assertThat(MailTeile.absenderBestaetigt(neuGelesen(nachricht), "mail-auth")).isFalse();
    }

    @Test
    void absenderbestaetigungLehntUnvollstaendigeErgebnisseAb() throws Exception {
        MimeMessage nachricht = nachrichtFuerAbsenderpruefung();
        nachricht.setHeader("Authentication-Results", "mail-auth; dmarc=pass (synthetic");
        assertThat(MailTeile.absenderBestaetigt(neuGelesen(nachricht), "mail-auth")).isFalse();

        nachricht.setHeader("Authentication-Results", "mail-auth; dmarc=pass header=example.invalid");
        assertThat(MailTeile.absenderBestaetigt(neuGelesen(nachricht), "mail-auth")).isFalse();
    }

    @Test
    void absenderbestaetigungLehntMehrereDmarcErgebnisseAb() throws Exception {
        MimeMessage nachricht = nachrichtFuerAbsenderpruefung();
        nachricht.setHeader("Authentication-Results",
                "mail-auth; dmarc=pass header.from=example.invalid; dmarc=pass header.from=example.invalid");
        assertThat(MailTeile.absenderBestaetigt(neuGelesen(nachricht), "mail-auth")).isFalse();

        nachricht.setHeader("Authentication-Results",
                "mail-auth; dmarc=pass header.from=example.invalid; dmarc=fail header.from=example.invalid");
        assertThat(MailTeile.absenderBestaetigt(neuGelesen(nachricht), "mail-auth")).isFalse();
    }

    @Test
    void absenderbestaetigungPrueftAuchDenRestDesKopfs() throws Exception {
        MimeMessage nachricht = nachrichtFuerAbsenderpruefung();
        nachricht.setHeader("Authentication-Results",
                "mail-auth; dmarc=pass header.from=example.invalid; note (synthetic) remainder");
        assertThat(MailTeile.absenderBestaetigt(neuGelesen(nachricht), "mail-auth")).isFalse();

        nachricht.setHeader("Authentication-Results",
                "mail-auth; dmarc=pass header.from=example.invalid; note=\"synthetic");
        assertThat(MailTeile.absenderBestaetigt(neuGelesen(nachricht), "mail-auth")).isFalse();
    }

    @Test
    void absenderbestaetigungWertetKeineErgebnisseAusKommentarenOderZitaten() throws Exception {
        MimeMessage nachricht = nachrichtFuerAbsenderpruefung();
        nachricht.setHeader("Authentication-Results",
                "mail-auth; spf=pass (synthetic dmarc=pass header.from=example.invalid)");
        assertThat(MailTeile.absenderBestaetigt(neuGelesen(nachricht), "mail-auth")).isFalse();

        nachricht.setHeader("Authentication-Results",
                "mail-auth; spf=pass reason=\"synthetic dmarc=pass header.from=example.invalid\"");
        assertThat(MailTeile.absenderBestaetigt(neuGelesen(nachricht), "mail-auth")).isFalse();
    }

    @Test
    void absenderbestaetigungErkenntGleichheitszeichenImWert() throws Exception {
        MimeMessage nachricht = nachrichtFuerAbsenderpruefung();
        nachricht.setHeader("Authentication-Results",
                "mail-auth; smtp=pass smtp.mailfrom=SRS0=TOKEN=sender@example.invalid; "
                        + "dmarc=pass header.from=example.invalid");

        assertThat(MailTeile.absenderBestaetigt(neuGelesen(nachricht), "mail-auth")).isTrue();

        nachricht.setHeader("Authentication-Results",
                "mail-auth; smtp=pass smtp.mailfrom=synthetic=value; dmarc=pass header.from=example.invalid");
        assertThat(MailTeile.absenderBestaetigt(neuGelesen(nachricht), "mail-auth")).isFalse();
    }

    @Test
    void srA42601() throws Exception {
        AtomicReference<Throwable> fehler = new AtomicReference<>();
        Thread analyse = Thread.ofPlatform().stackSize(128 * 1024).start(() -> {
            try {
                pruefeSrA42601();
            } catch (Throwable e) {
                fehler.set(e);
            }
        });
        analyse.join();
        assertThat(fehler.get()).isNull();
    }

    private void pruefeSrA42601() throws Exception {
        MimeMessage nachricht = nachrichtFuerAbsenderpruefung();
        String beginn = "mail-auth; smtp=pass smtp.mailfrom=a=";
        String ende = "@example.invalid; dmarc=pass header.from=example.invalid";
        String normal = beginn + "a.".repeat(3000) + "a" + ende;
        nachricht.setHeader("Authentication-Results", normal);
        assertThat(MailTeile.absenderBestaetigt(nachricht, "mail-auth")).isTrue();
        nachricht.setHeader("Authentication-Results", beginn + "a.".repeat(30000) + "a" + ende);
        assertThat(MailTeile.absenderpruefung(nachricht, "mail-auth").grund())
                .isEqualTo(Absenderpruefung.Grund.ERGEBNIS_UNGUELTIG);
        String prefix = "mail-auth; dmarc=pass header.from=example.invalid (";
        String suffix = ")";
        nachricht.setHeader("Authentication-Results",
                prefix + "x".repeat(MailTeile.MAX_AUTH_RESULTS - prefix.length() - suffix.length()) + suffix);
        assertThat(MailTeile.absenderBestaetigt(nachricht, "mail-auth")).isTrue();
        nachricht.setHeader("Authentication-Results",
                prefix + "x".repeat(MailTeile.MAX_AUTH_RESULTS - prefix.length() - suffix.length() + 1) + suffix);
        assertThat(MailTeile.absenderpruefung(nachricht, "mail-auth").grund())
                .isEqualTo(Absenderpruefung.Grund.ERGEBNIS_UNGUELTIG);
    }

    @Test
    void mimeTiefeAnDerGrenzeUndDarueber() throws Exception {
        MimeMessage nachricht = neuGelesen(nachricht(verschachtelt(3)));
        assertThat(MailTeile.lesen(nachricht, verzeichnis, SCHWELLE, false, 3, Duration.ofSeconds(5)).text())
                .isEqualTo("Synthetischer Text");
        assertThatThrownBy(() -> MailTeile.lesen(neuGelesen(nachricht(verschachtelt(4))), verzeichnis,
                SCHWELLE, false, 3, Duration.ofSeconds(5)))
                .isInstanceOf(MailTeile.GrenzeUeberschritten.class);
        assertThatThrownBy(() -> MailTeile.lesen(neuGelesen(nachricht(verschachtelt(4))), verzeichnis,
                SCHWELLE, true, 3, Duration.ofSeconds(5)))
                .isInstanceOf(MailTeile.GrenzeUeberschritten.class);
    }

    @Test
    void mimeTiefeLaeuftMitBegrenztemStack() throws Exception {
        AtomicReference<Throwable> fehler = new AtomicReference<>();
        Thread analyse = Thread.ofPlatform().stackSize(256 * 1024).start(() -> {
            try {
                MimeMessage nachricht = neuGelesen(nachricht(verschachtelt(MailTeile.MAX_TIEFE)));
                assertThat(MailTeile.lesen(nachricht, verzeichnis, SCHWELLE, false).text())
                        .isEqualTo("Synthetischer Text");
            } catch (Throwable e) {
                fehler.set(e);
            }
        });
        analyse.join();
        assertThat(fehler.get()).isNull();
    }

    @Test
    void zeitgrenzeUndGrosserHtmlText() throws Exception {
        MimeMultipart inhalt = new MimeMultipart("mixed");
        inhalt.addBodyPart(text("<p>" + "x".repeat(MailTeile.MAX_TEXT) + "</p>", "html"));
        MimeMessage nachricht = neuGelesen(nachricht(inhalt));
        assertThatThrownBy(() -> MailTeile.lesen(nachricht, verzeichnis, SCHWELLE, false, 32, Duration.ofNanos(1)))
                .isInstanceOf(MailTeile.GrenzeUeberschritten.class);
        assertTimeoutPreemptively(Duration.ofSeconds(3), () ->
                assertThat(MailTeile.lesen(nachricht, verzeichnis, SCHWELLE).text()).isNotEmpty());
    }

    @Test
    void zeitgrenzeGiltAuchBeiDerHtmlBereinigung() throws Exception {
        MimeMultipart inhalt = new MimeMultipart("mixed");
        inhalt.addBodyPart(text("<p>" + "x".repeat(20_000) + "</p>", "html"));
        MimeMessage nachricht = neuGelesen(nachricht(inhalt));
        AtomicLong uhr = new AtomicLong();
        assertThatThrownBy(() -> MailTeile.lesen(nachricht, verzeichnis, SCHWELLE, false, 32,
                Duration.ofNanos(500), Duration.ofNanos(20), uhr::getAndIncrement))
                .isInstanceOf(MailTeile.GrenzeUeberschritten.class);
        uhr.set(0);
        assertThat(MailTeile.lesen(nachricht, verzeichnis, SCHWELLE, false, 32, Duration.ofNanos(500),
                Duration.ofNanos(500), uhr::getAndIncrement).text()).hasSize(20_000);
    }

    @Test
    void normaleNachrichtMitAnhangBleibtUnveraendert() throws Exception {
        MimeMultipart inhalt = new MimeMultipart("mixed");
        inhalt.addBodyPart(text("Synthetischer Text", "plain"));
        inhalt.addBodyPart(datei(PDF, "application/pdf", "beilage.pdf", Part.ATTACHMENT, null));
        MailTeile teile = lesen(inhalt);
        assertThat(teile.text()).isEqualTo("Synthetischer Text");
        assertThat(namen(teile)).containsExactly("beilage.pdf");
        assertThat(Files.readAllBytes(teile.anhaenge().getFirst().datei())).isEqualTo(PDF);
    }

    @Test
    void gleicheDateinamenLeereAnhaengeUndVieleKleineWerdenGetrennt() throws Exception {
        MimeMultipart inhalt = new MimeMultipart("mixed");
        inhalt.addBodyPart(datei(PDF, "application/pdf", "gleich.pdf", Part.ATTACHMENT, null));
        inhalt.addBodyPart(datei(PDF, "application/pdf", "gleich.pdf", Part.ATTACHMENT, null));
        inhalt.addBodyPart(datei(new byte[0], "application/pdf", "leer.pdf", Part.ATTACHMENT, null));
        for (int i = 0; i < 128; i++) {
            inhalt.addBodyPart(datei(new byte[] {(byte) i}, "application/pdf", "klein-" + i + ".pdf",
                    Part.ATTACHMENT, null));
        }

        MailTeile teile = lesen(inhalt);

        assertThat(teile.anhaenge()).hasSize(131);
        assertThat(teile.anhaenge().subList(0, 3)).extracting(Anhang::name)
                .containsExactly(Optional.of("gleich.pdf"), Optional.of("gleich.pdf"), Optional.of("leer.pdf"));
        assertThat(Files.readAllBytes(teile.anhaenge().get(0).datei())).isEqualTo(PDF);
        assertThat(Files.readAllBytes(teile.anhaenge().get(1).datei())).isEqualTo(PDF);
        assertThat(Files.size(teile.anhaenge().get(2).datei())).isZero();
        assertThat(teile.anhaenge().subList(3, 131)).allSatisfy(anhang ->
                assertThat(Files.size(anhang.datei())).isEqualTo(1));
    }

    @Test
    void kalendereinladungWirdIgnoriertUndWinmailBleibtAlsNichtUnterstuetzterAnhangErhalten() throws Exception {
        MimeBodyPart kalender = new MimeBodyPart();
        kalender.setDataHandler(new DataHandler(new ByteArrayDataSource(
                "BEGIN:VCALENDAR\r\nMETHOD:REQUEST\r\nEND:VCALENDAR\r\n",
                "text/calendar; method=REQUEST; charset=UTF-8")));
        MimeMultipart nurKalender = new MimeMultipart("mixed");
        nurKalender.addBodyPart(kalender);

        MailTeile kalenderTeile = lesen(nurKalender);

        assertThat(kalenderTeile.anhaenge()).isEmpty();
        assertThat(kalenderTeile.text()).isEmpty();

        byte[] tnef = "synthetic winmail payload".getBytes(StandardCharsets.US_ASCII);
        MimeMultipart gemischt = new MimeMultipart("mixed");
        gemischt.addBodyPart(text("Synthetische Nachricht", "plain"));
        gemischt.addBodyPart(datei(tnef, "application/ms-tnef", "winmail.dat", Part.ATTACHMENT, null));

        MailTeile winmailTeile = lesen(gemischt);

        assertThat(winmailTeile.text()).isEqualTo("Synthetische Nachricht");
        assertThat(namen(winmailTeile)).containsExactly("winmail.dat");
        assertThat(Files.readAllBytes(winmailTeile.anhaenge().getFirst().datei())).isEqualTo(tnef);
    }

    @Test
    void fehlerhafterZeichensatzWirdIsoliertUndKodierterBetreffDekodiert() throws Exception {
        String eml = """
                From: sender@example.invalid
                Subject: =?UTF-8?Q?Gr=C3=BCsse_f=C3=BCr_Z=C3=BCrich?=
                MIME-Version: 1.0
                Content-Type: multipart/mixed; boundary="synthetic-boundary"

                --synthetic-boundary
                Content-Type: text/plain; charset=x-no-such-charset
                Content-Transfer-Encoding: 7bit

                Grüsse aus Zürich
                --synthetic-boundary
                Content-Type: application/pdf
                Content-Disposition: attachment; filename="synthetisch.pdf"
                Content-Transfer-Encoding: base64

                JVBERi0xLjQKJVRlc3QKJSVFT0YK
                --synthetic-boundary--
                """;
        MimeMessage nachricht = new MimeMessage(SITZUNG,
                        new ByteArrayInputStream(eml.getBytes(StandardCharsets.UTF_8)));

        MailTeile teile = MailTeile.lesen(nachricht, Files.createTempDirectory(verzeichnis, "charset"),
                SCHWELLE);

        assertThat(MailTeile.betreff(nachricht)).isEqualTo("Grüsse für Zürich");
        assertThat(teile.text()).isEqualTo("Grüsse aus Zürich");
        assertThat(namen(teile)).containsExactly("synthetisch.pdf");
    }

    private static MimeMultipart verschachtelt(int tiefe) throws Exception {
        MimeMultipart inhalt = new MimeMultipart("mixed");
        inhalt.addBodyPart(text("Synthetischer Text", "plain"));
        for (int i = 1; i < tiefe; i++) {
            MimeBodyPart teil = new MimeBodyPart();
            teil.setContent(inhalt);
            MimeMultipart aussen = new MimeMultipart("mixed");
            aussen.addBodyPart(teil);
            inhalt = aussen;
        }
        return inhalt;
    }

    @Test
    void eingebettetesLogoInMultipartRelatedIstKeinAnhangAuchMitDateinamenUndInline() throws Exception {
        MimeMultipart alternativ = new MimeMultipart("alternative");
        alternativ.addBodyPart(text("Bitte offerieren Sie", "plain"));
        alternativ.addBodyPart(text("<p>Bitte offerieren Sie</p><img src=\"cid:logo\">", "html"));
        MimeBodyPart huelle = new MimeBodyPart();
        huelle.setContent(alternativ);
        MimeMultipart related = new MimeMultipart("related");
        related.addBodyPart(huelle);
        related.addBodyPart(datei(PNG, "image/png", "image001.png", Part.INLINE, "<logo>"));
        related.addBodyPart(datei(PNG, "image/png", null, null, "<logo2>"));
        MailTeile teile = lesen(related);
        assertThat(teile.anhaenge()).isEmpty();
        assertThat(teile.text()).isEqualTo("Bitte offerieren Sie");
    }

    @Test
    void kleinesInlineBildMitContentIdIstAuchAusserhalbVonRelatedKeinAnhangInlineOhneContentIdSchon() throws Exception {
        MimeMultipart gemischt = new MimeMultipart("mixed");
        gemischt.addBodyPart(text("Hallo", "plain"));
        gemischt.addBodyPart(datei(PNG, "image/png", "logo.png", Part.INLINE, "<logo>"));
        // so hängt z. B. Apple Mail ein PDF an: inline, mit Dateiname, ohne Content-ID
        gemischt.addBodyPart(datei(PDF, "application/pdf", "rechnung.pdf", Part.INLINE, null));
        assertThat(namen(lesen(gemischt))).containsExactly("rechnung.pdf");
    }

    @Test
    void eingebetteteBilderAbDerSchwelleSindAnhaengeKleinereNicht() throws Exception {
        // Logo der Signatur, 8 KiB, in multipart/related
        MimeMultipart related = new MimeMultipart("related");
        related.addBodyPart(text("<p>Gruss</p><img src=\"cid:logo\">", "html"));
        related.addBodyPart(datei(bild(8 * 1024), "image/png", "image001.png", Part.INLINE, "<logo>"));
        assertThat(lesen(related).anhaenge()).isEmpty();
        // Foto aus Apple Mail: 300 KiB, inline mit Content-ID in multipart/mixed
        MimeMultipart apple = new MimeMultipart("mixed");
        apple.addBodyPart(text("Quittung", "plain"));
        apple.addBodyPart(datei(bild(300 * 1024), "image/jpeg", "IMG_0042.jpg", Part.INLINE, "<foto@apple>"));
        assertThat(namen(lesen(apple))).containsExactly("IMG_0042.jpg");
        // Foto aus Gmail: in multipart/related mit cid, ohne Disposition und ohne Namen
        MimeMultipart gmail = new MimeMultipart("related");
        gmail.addBodyPart(text("<p>Quittung</p><img src=\"cid:ii_abc\">", "html"));
        gmail.addBodyPart(datei(bild(300 * 1024), "image/jpeg", null, null, "<ii_abc>"));
        MailTeile teile = lesen(gmail);
        assertThat(teile.anhaenge()).hasSize(1);
        assertThat(teile.anhaenge().getFirst().name()).isEmpty();
        assertThat(Files.size(teile.anhaenge().getFirst().datei())).isEqualTo(300 * 1024);
        assertThat(teile.text()).isEqualTo("Quittung");
    }

    @Test
    void ohneDateinameNurMitAttachmentEinAnhangKodierteNamenDecodiert() throws Exception {
        MimeMultipart gemischt = new MimeMultipart("mixed");
        gemischt.addBodyPart(text("Hallo", "plain"));
        gemischt.addBodyPart(datei(PDF, "application/pdf", null, null, null));
        gemischt.addBodyPart(datei(PDF, "application/pdf", null, Part.ATTACHMENT, null));
        gemischt.addBodyPart(datei(PDF, "application/pdf", MimeUtility.encodeText("Grüsse für Zürich.pdf", "UTF-8",
                "Q"), Part.ATTACHMENT, null));
        MailTeile teile = lesen(gemischt);
        assertThat(teile.anhaenge()).hasSize(2);
        assertThat(teile.anhaenge().get(0).name()).isEmpty();
        assertThat(teile.anhaenge().get(1).name()).contains("Grüsse für Zürich.pdf");
        assertThat(Files.readAllBytes(teile.anhaenge().get(1).datei())).isEqualTo(PDF);
    }

    @Test
    void eineAlsNachrichtWeitergeleiteteRechnungLiefertIhrPdfBisZurGrenzeDerTiefe() throws Exception {
        MimeMultipart innen = new MimeMultipart("mixed");
        innen.addBodyPart(text("Rechnung anbei", "plain"));
        innen.addBodyPart(datei(PDF, "application/pdf", "tief-0.pdf", Part.ATTACHMENT, null));
        MimeMessage nachricht = nachricht(innen);
        for (int tiefe = 1; tiefe <= MailTeile.MAX_TIEFE + 1; tiefe++) {
            MimeMultipart aussen = new MimeMultipart("mixed");
            aussen.addBodyPart(text("Weitergeleitet " + tiefe, "plain"));
            MimeBodyPart weitergeleitet = new MimeBodyPart();
            weitergeleitet.setContent(nachricht, "message/rfc822");
            weitergeleitet.setDisposition(Part.ATTACHMENT);
            aussen.addBodyPart(weitergeleitet);
            nachricht = nachricht(aussen);
            if (tiefe == 1 || tiefe == MailTeile.MAX_TIEFE) {
                Path ziel = Files.createDirectory(verzeichnis.resolve("t" + tiefe));
                assertThat(namen(MailTeile.lesen(neuGelesen(nachricht), ziel, SCHWELLE))).containsExactly("tief-0.pdf");
            }
        }
        // eine Ebene über der Grenze bleibt die innerste Nachricht ungelesen: ihr PDF erscheint nicht
        Path ziel = Files.createDirectory(verzeichnis.resolve("tiefer"));
        assertThat(namen(MailTeile.lesen(neuGelesen(nachricht), ziel, SCHWELLE))).doesNotContain("tief-0.pdf");
    }

    private MailTeile lesen(MimeMultipart inhalt) throws Exception {
        return MailTeile.lesen(neuGelesen(nachricht(inhalt)), Files.createTempDirectory(verzeichnis, "m"), SCHWELLE);
    }

    private static List<String> namen(MailTeile teile) {
        return teile.anhaenge().stream().map(Anhang::name).flatMap(Optional::stream).toList();
    }

    private static MimeMessage nachricht(MimeMultipart inhalt) throws Exception {
        MimeMessage nachricht = new MimeMessage(SITZUNG);
        nachricht.setFrom("inhaber@example.invalid");
        nachricht.setSubject("Test");
        nachricht.setContent(inhalt);
        nachricht.saveChanges();
        return nachricht;
    }

    private static MimeMessage nachrichtFuerAbsenderpruefung() throws Exception {
        MimeMessage nachricht = new MimeMessage(SITZUNG);
        nachricht.setFrom("sender@example.invalid");
        nachricht.setText("synthetisch");
        return nachricht;
    }

    /** Wie vom Server: geschrieben und neu geparst. */
    private static MimeMessage neuGelesen(MimeMessage nachricht) throws Exception {
        ByteArrayOutputStream aus = new ByteArrayOutputStream();
        nachricht.writeTo(aus);
        return new MimeMessage(SITZUNG, new ByteArrayInputStream(aus.toByteArray()));
    }

    private static byte[] bild(int groesse) {
        byte[] inhalt = new byte[groesse];
        new java.util.Random(groesse).nextBytes(inhalt);
        return inhalt;
    }

    private static MimeBodyPart text(String inhalt, String art) throws Exception {
        MimeBodyPart teil = new MimeBodyPart();
        teil.setText(inhalt, "UTF-8", art);
        return teil;
    }

    private static MimeBodyPart datei(byte[] inhalt, String typ, String name, String disposition, String contentId)
            throws Exception {
        MimeBodyPart teil = new MimeBodyPart();
        teil.setDataHandler(new DataHandler(new ByteArrayDataSource(inhalt, typ)));
        if (name != null) {
            teil.setFileName(name);
        }
        if (disposition != null) {
            teil.setDisposition(disposition);
        }
        if (contentId != null) {
            teil.setContentID(contentId);
        }
        return teil;
    }
}
