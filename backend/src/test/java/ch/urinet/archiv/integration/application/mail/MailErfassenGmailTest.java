package ch.urinet.archiv.integration.application.mail;

import ch.urinet.archiv.dokument.application.DokumentErfassen;
import ch.urinet.archiv.dokument.application.Typerkennung;
import ch.urinet.archiv.dokument.application.UploadAnfrage;
import ch.urinet.archiv.dokument.domain.Dateityp;
import ch.urinet.archiv.dokument.domain.UploadErgebnis;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.integration.domain.mail.Absenderpruefung;
import ch.urinet.archiv.integration.domain.mail.MailHerkunft;
import ch.urinet.archiv.integration.domain.mail.MailStatus;
import ch.urinet.archiv.integration.domain.mail.Absenderpruefung.DmarcErgebnis;
import ch.urinet.archiv.integration.domain.mail.Absenderpruefung.Grund;
import ch.urinet.archiv.integration.domain.mail.Zulassungsliste;
import ch.urinet.archiv.mandant.domain.MandantCode;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.nio.file.Files;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MailErfassenGmailTest {

    private static final MandantCode MANDANT = new MandantCode("urinet");
    private static final String MESSAGE_ID = "<synthetic@example.invalid>";

    @TempDir
    Path verzeichnis;

    @Test
    void abgelehnteZerlegungSpeichertDenHerkunftsnachweisEinmalInQuarantaene() {
        TestRegister register = new TestRegister();
        MailErfassen erfassen = new MailErfassen(register, null, null, null);
        Absenderpruefung nachweis = new Absenderpruefung(false, Grund.DMARC_NICHT_PASS,
                Optional.of("mail-auth"), DmarcErgebnis.FAIL);
        erfassen.zerlegungAbgelehnt(MANDANT, MESSAGE_ID, nachweis);
        erfassen.zerlegungAbgelehnt(MANDANT, MESSAGE_ID, nachweis);
        assertThat(register.eintraege).containsExactlyEntriesOf(Map.of(MESSAGE_ID, MailStatus.QUARANTAENE));
        assertThat(register.herkunft).containsExactly(MailHerkunft.POSTFACH);
        assertThat(register.pruefungen).containsExactly(nachweis);
    }

    @Test
    void postfachOhneBestaetigungErfasstKeineDokumente() {
        TestRegister register = new TestRegister();
        TestDokumente dokumente = new TestDokumente();
        var nachricht = new PostfachPort.Nachricht(MESSAGE_ID, Optional.of("a@example.invalid"), Optional.empty(),
                Optional.empty(), Path.of("synthetisch.eml"), List.of(), "", false);

        assertThat(new MailErfassen(register, dokumente, null, null).erfassen(MANDANT, nachricht,
                Zulassungsliste.aus(List.of("a@example.invalid")))).isEqualTo(PostfachPort.Ziel.QUARANTAENE);
        assertThat(register.eintraege).containsEntry(MESSAGE_ID, MailStatus.QUARANTAENE);
        assertThat(register.herkunftJeId).containsEntry(MESSAGE_ID, MailHerkunft.POSTFACH);
        assertThat(dokumente.ids).isEmpty();
    }

    @Test
    void postfachOhneZulassungErfasstKeineDokumente() {
        TestRegister register = new TestRegister();
        TestDokumente dokumente = new TestDokumente();
        var nachricht = new PostfachPort.Nachricht(MESSAGE_ID, Optional.of("b@example.invalid"), Optional.empty(),
                Optional.empty(), Path.of("synthetisch.eml"), List.of(), "", true);

        assertThat(new MailErfassen(register, dokumente, null, null).erfassen(MANDANT, nachricht,
                Zulassungsliste.aus(List.of("a@example.invalid")))).isEqualTo(PostfachPort.Ziel.QUARANTAENE);
        assertThat(register.eintraege).containsEntry(MESSAGE_ID, MailStatus.QUARANTAENE);
        assertThat(register.herkunftJeId).containsEntry(MESSAGE_ID, MailHerkunft.POSTFACH);
        assertThat(dokumente.ids).isEmpty();
    }

    @Test
    @Tag("spec-13")
    @Tag("req-5.2")
    @Tag("mf-22")
    void postfachPrueftBestaetigungUndZulassungAuchBeiVorhandenemAnhang() throws IOException {
        TestRegister register = new TestRegister();
        TestDokumente dokumente = new TestDokumente();
        Path anhang = datei("synthetisch.pdf", 500);
        var anhaenge = List.of(new PostfachPort.Anhang(anhang, Optional.empty()));
        var zulassung = Zulassungsliste.aus(List.of("a@example.invalid"));
        MailErfassen erfassen = new MailErfassen(register, dokumente, pfad -> Optional.of(Dateityp.PDF), null);

        for (var nachricht : List.of(
                new PostfachPort.Nachricht(MESSAGE_ID, Optional.of("a@example.invalid"), Optional.empty(),
                        Optional.empty(), anhang, anhaenge, "", false),
                new PostfachPort.Nachricht(MESSAGE_ID, Optional.of("b@example.invalid"), Optional.empty(),
                        Optional.empty(), anhang, anhaenge, "", true))) {
            assertThat(erfassen.erfassen(MANDANT, nachricht, zulassung)).isEqualTo(PostfachPort.Ziel.QUARANTAENE);
            assertThat(register.eintraege).containsEntry(MESSAGE_ID, MailStatus.QUARANTAENE);
            assertThat(register.herkunftJeId).containsEntry(MESSAGE_ID, MailHerkunft.POSTFACH);
            assertThat(register.dokumente).isEmpty();
            assertThat(dokumente.uploads).isEmpty();
        }

        var zugelassen = new PostfachPort.Nachricht(MESSAGE_ID, Optional.of("a@example.invalid"), Optional.empty(),
                Optional.empty(), anhang, anhaenge, "", true);
        assertThat(erfassen.erfassen(MANDANT, zugelassen, zulassung)).isEqualTo(PostfachPort.Ziel.ARCHIVIERT);
        assertThat(register.eintraege).containsEntry(MESSAGE_ID, MailStatus.ERFASST);
        assertThat(dokumente.uploads).hasSize(1);
        assertThat(register.dokumente.get(MESSAGE_ID)).containsExactlyElementsOf(dokumente.ids);
    }

    @Test
    void nichtUnterstuetzterAnhangUndKalenderMailWerdenAlsKorrespondenzErfasst() throws IOException {
        TestRegister register = new TestRegister();
        TestDokumente dokumente = new TestDokumente();
        Path winmail = datei("winmail.dat", 32);
        PostfachPort.Nachricht nachricht = new PostfachPort.Nachricht(MESSAGE_ID,
                Optional.of("sender@example.invalid"), Optional.of("Synthetischer Betreff"), Optional.empty(),
                Path.of("synthetische-nachricht.eml"),
                List.of(new PostfachPort.Anhang(winmail, Optional.of("winmail.dat"))), "Synthetischer Text", true);
        MailErfassen erfassen = new MailErfassen(register, dokumente, pfad -> Optional.empty(), textPdf());

        assertThat(erfassen.erfassen(MANDANT, nachricht, Zulassungsliste.aus(List.of("sender@example.invalid"))))
                .isEqualTo(PostfachPort.Ziel.ARCHIVIERT);
        String kalenderId = "<calendar@example.invalid>";
        PostfachPort.Nachricht kalender = new PostfachPort.Nachricht(kalenderId,
                Optional.of("sender@example.invalid"), Optional.of("Synthetische Einladung"), Optional.empty(),
                Path.of("synthetische-kalendernachricht.eml"), List.of(), "", true);
        assertThat(erfassen.erfassen(MANDANT, kalender, Zulassungsliste.aus(List.of("sender@example.invalid"))))
                .isEqualTo(PostfachPort.Ziel.ARCHIVIERT);

        assertThat(dokumente.uploads).isEmpty();
        assertThat(dokumente.korrespondenzQuellen).containsExactly(DokumentErfassen.QUELLE_EMAIL,
                DokumentErfassen.QUELLE_EMAIL);
        assertThat(register.dokumente.get(MESSAGE_ID)).containsExactly(dokumente.ids.getFirst());
        assertThat(register.dokumente.get(kalenderId)).containsExactly(dokumente.ids.getLast());
    }

    @Test
    void abgelehnterAnhangHatEigenePositionUndGrundNebenAngenommenemAnhang() throws IOException {
        TestDokumente dokumente = new TestDokumente();
        dokumente.letztenAblehnen = true;
        Path erste = datei("erste.pdf", 500);
        Path zweite = datei("zweite.pdf", 500);
        PostfachPort.Nachricht nachricht = new PostfachPort.Nachricht(MESSAGE_ID, Optional.empty(), Optional.empty(),
                Optional.empty(), Path.of("synthetische-nachricht.eml"),
                List.of(new PostfachPort.Anhang(erste, Optional.empty()),
                        new PostfachPort.Anhang(zweite, Optional.empty())), "");
        MailErfassen erfassen = new MailErfassen(new TestRegister(), dokumente,
                pfad -> Optional.of(Dateityp.PDF), null);

        MailErfassen.GmailErgebnis ergebnis = erfassen.erfassenGmail(MANDANT, nachricht, false);

        assertThat(ergebnis.ablehnungen()).containsExactly(new MailErfassen.GmailAblehnung(2,
                Fehlercode.DATEI_UNGUELTIG));
        assertThat(ergebnis.fehler()).isEqualTo(1);
        assertThat(dokumente.ids).hasSize(1);
        MailErfassen.GmailErgebnis zweiterLauf = erfassen.erfassenGmail(MANDANT, nachricht, false);
        assertThat(zweiterLauf.neu()).isZero();
        assertThat(zweiterLauf.uebersprungen()).isEqualTo(2);
        assertThat(dokumente.ids).hasSize(1);
    }

    @Test
    void fehlerBeimLesenDerAnhangsgroesseBrichtDieVerarbeitungAb() {
        Path datei = verzeichnis.resolve("nicht-vorhanden.jpg");
        PostfachPort.Nachricht nachricht = new PostfachPort.Nachricht(MESSAGE_ID, Optional.empty(), Optional.empty(),
                Optional.empty(), Path.of("synthetische-nachricht.eml"),
                List.of(new PostfachPort.Anhang(datei, Optional.empty())), "");
        MailErfassen erfassen = new MailErfassen(new TestRegister(), null,
                pfad -> Optional.of(Dateityp.JPEG), null);

        assertThatThrownBy(() -> erfassen.erfassenGmail(MANDANT, nachricht, false))
                .isInstanceOf(UncheckedIOException.class);
    }

    @Test
    void gmailImportBleibtVonDerPostfachbestaetigungUnberuehrt() {
        TestRegister register = new TestRegister();
        MailErfassen erfassen = new MailErfassen(register, null, null, null);
        PostfachPort.Nachricht gmailNachricht = nachricht();

        assertThat(gmailNachricht.absenderBestaetigt()).isFalse();
        MailErfassen.GmailErgebnis erster = erfassen.erfassenGmail(MANDANT, gmailNachricht, false);
        MailErfassen.GmailErgebnis zweiter = erfassen.erfassenGmail(MANDANT, gmailNachricht, false);

        assertThat(erster).isEqualTo(new MailErfassen.GmailErgebnis(1, 0, 0, 1, 0, List.of()));
        assertThat(zweiter).isEqualTo(new MailErfassen.GmailErgebnis(1, 0, 0, 1, 0, List.of()));
        assertThat(register.eintraege).hasSize(1);
        assertThat(register.herkunft).containsExactly(MailHerkunft.GMAIL_LABEL);
        assertThat(register.dokumente).containsEntry(MESSAGE_ID, List.of());
    }

    @Test
    void messageIdAusPostfacheingangVerhindertAuchGmailDubletten() {
        TestRegister register = new TestRegister();
        register.eintraege.put(MESSAGE_ID, MailStatus.ERFASST);
        register.absenderJeId.put(MESSAGE_ID, Optional.of("postfach@example.invalid"));
        register.betreffJeId.put(MESSAGE_ID, Optional.of("Postfach-Betreff"));
        register.herkunftJeId.put(MESSAGE_ID, MailHerkunft.POSTFACH);
        MailErfassen erfassen = new MailErfassen(register, null, null, null);

        MailErfassen.GmailErgebnis ergebnis = erfassen.erfassenGmail(MANDANT, nachricht(), false);

        assertThat(ergebnis).isEqualTo(new MailErfassen.GmailErgebnis(1, 0, 0, 1, 0, List.of()));
        assertThat(register.herkunft).isEmpty();
        assertThat(register.eintraege).containsEntry(MESSAGE_ID, MailStatus.ERFASST);
        assertThat(register.absenderJeId).containsEntry(MESSAGE_ID, Optional.of("postfach@example.invalid"));
        assertThat(register.betreffJeId).containsEntry(MESSAGE_ID, Optional.of("Postfach-Betreff"));
        assertThat(register.herkunftJeId).containsEntry(MESSAGE_ID, MailHerkunft.POSTFACH);
    }

    @Test
    void quarantainierteNachrichtWirdBeimGmailImportErfasst() throws IOException {
        TestRegister register = new TestRegister();
        TestDokumente dokumente = new TestDokumente();
        MailErfassen erfassen = new MailErfassen(register, dokumente, pfad -> Optional.of(Dateityp.PDF), null);
        Path anhang = datei("gmail-quarantaene.pdf", 500);
        PostfachPort.Nachricht nachricht = new PostfachPort.Nachricht(MESSAGE_ID,
                Optional.of("gmail@example.invalid"), Optional.of("Gmail-Betreff"), Optional.empty(),
                Path.of("synthetische-nachricht.eml"),
                List.of(new PostfachPort.Anhang(anhang, Optional.empty())), "");

        erfassen.zerlegungAbgelehnt(MANDANT, MESSAGE_ID);
        MailErfassen.GmailErgebnis ergebnis = erfassen.erfassenGmail(MANDANT, nachricht, false);

        assertThat(ergebnis.neu()).isEqualTo(1);
        assertThat(ergebnis.uebersprungen()).isZero();
        assertThat(register.eintraege).containsEntry(MESSAGE_ID, MailStatus.ERFASST);
        assertThat(register.dokumente.get(MESSAGE_ID)).hasSize(1);
        assertThat(register.herkunftJeId).containsEntry(MESSAGE_ID, MailHerkunft.GMAIL_LABEL);
        assertThat(register.absenderJeId).containsEntry(MESSAGE_ID, Optional.of("gmail@example.invalid"));
        assertThat(register.betreffJeId).containsEntry(MESSAGE_ID, Optional.of("Gmail-Betreff"));
    }

    @Test
    void gmailAblehnungUebernimmtVorhandenenQuarantaeneEintrag() {
        TestRegister register = new TestRegister();
        Absenderpruefung nachweis = new Absenderpruefung(false, Grund.DMARC_NICHT_PASS,
                Optional.of("mail-auth"), DmarcErgebnis.FAIL);
        register.eintragen(MANDANT, MESSAGE_ID, Optional.of("postfach@example.invalid"),
                Optional.of("Postfach-Betreff"), MailStatus.QUARANTAENE, MailHerkunft.POSTFACH, nachweis);
        MailErfassen erfassen = new MailErfassen(register, null, null, null);

        assertThat(erfassen.gmailAblehnungEintragen(MANDANT, MESSAGE_ID)).isTrue();

        assertThat(register.eintraege).containsEntry(MESSAGE_ID, MailStatus.ERFASST);
        assertThat(register.herkunftJeId).containsEntry(MESSAGE_ID, MailHerkunft.POSTFACH);
        assertThat(register.absenderJeId).containsEntry(MESSAGE_ID, Optional.of("postfach@example.invalid"));
        assertThat(register.betreffJeId).containsEntry(MESSAGE_ID, Optional.of("Postfach-Betreff"));
        assertThat(register.pruefungen).containsExactly(nachweis);
    }

    @Test
    void quarantainierteNachrichtWirdImGmailTrockenlaufGeprueft() throws IOException {
        TestRegister register = new TestRegister();
        TestDokumente dokumente = new TestDokumente();
        MailErfassen erfassen = new MailErfassen(register, dokumente, pfad -> Optional.of(Dateityp.PDF), null);
        Path anhang = datei("gmail-quarantaene-trocken.pdf", 500);
        PostfachPort.Nachricht nachricht = new PostfachPort.Nachricht(MESSAGE_ID, Optional.empty(), Optional.empty(),
                Optional.empty(), Path.of("synthetische-nachricht.eml"),
                List.of(new PostfachPort.Anhang(anhang, Optional.empty())), "");
        var messageIds = new java.util.HashSet<String>();
        var pruefsummen = new java.util.HashSet<String>();

        erfassen.zerlegungAbgelehnt(MANDANT, MESSAGE_ID);
        MailErfassen.GmailTrockenErgebnis ergebnis = erfassen.gmailTrockenPruefen(MANDANT, nachricht, false,
                messageIds, pruefsummen);

        assertThat(ergebnis.neu()).isEqualTo(1);
        assertThat(dokumente.trockenPruefungen).containsExactly(anhang);
        assertThat(messageIds).containsExactly(MESSAGE_ID);
        assertThat(pruefsummen).containsExactly("synthetic-sha256");
        assertThat(erfassen.gmailBekannt(MANDANT, MESSAGE_ID)).isFalse();
    }

    @Test
    void messageIdAusGmailImportVerhindertAuchDoppelteErfassungImPostfach() {
        TestRegister register = new TestRegister();
        MailErfassen erfassen = new MailErfassen(register, null, null, null);

        erfassen.erfassenGmail(MANDANT, nachricht(), false);
        PostfachPort.Ziel ziel = erfassen.erfassen(MANDANT, nachricht(), Zulassungsliste.aus(List.of()));

        assertThat(ziel).isEqualTo(PostfachPort.Ziel.ARCHIVIERT);
        assertThat(register.herkunft).containsExactly(MailHerkunft.GMAIL_LABEL);
        assertThat(register.dokumente).containsEntry(MESSAGE_ID, List.of());
        assertThat(register.eintraege).containsOnlyKeys(MESSAGE_ID);

        PostfachPort.Ziel anderesZiel = erfassen.erfassen(MANDANT, nachricht("<other@example.invalid>"),
                Zulassungsliste.aus(List.of()));

        assertThat(anderesZiel).isEqualTo(PostfachPort.Ziel.QUARANTAENE);
        assertThat(register.eintraege).containsOnlyKeys(MESSAGE_ID, "<other@example.invalid>");
    }

    @Test
    void unterstuetzteAnhaengeWerdenGetrenntErfasstUndKleineBilderUebersprungen() throws IOException {
        TestRegister register = new TestRegister();
        TestDokumente dokumente = new TestDokumente();
        Path pdf = datei("synthetisch.pdf", 500);
        Path kleinesBild = datei("klein.jpg", 20 * 1024 - 1);
        Path bild = datei("bild.jpg", 20 * 1024);
        Path png = datei("bild.png", 20 * 1024);
        Path heic = datei("bild.heic", 20 * 1024);
        Path tiff = datei("bild.tif", 20 * 1024);
        Path unbekannt = datei("unbekannt.bin", 500);
        dokumente.unbekannt = unbekannt;
        Map<Path, Dateityp> erkannteTypen = Map.of(pdf, Dateityp.PDF, kleinesBild, Dateityp.JPEG,
                bild, Dateityp.JPEG, png, Dateityp.PNG, heic, Dateityp.HEIC, tiff, Dateityp.TIFF);
        Typerkennung typen = pfad -> Optional.ofNullable(erkannteTypen.get(pfad));
        MailErfassen erfassen = new MailErfassen(register, dokumente, typen, textPdf());
        PostfachPort.Nachricht nachricht = new PostfachPort.Nachricht(MESSAGE_ID, Optional.of("from@example.invalid"),
                Optional.of("Synthetic"), Optional.of(Instant.parse("2026-01-02T03:04:00Z")),
                Path.of("synthetische-nachricht.eml"),
                List.of(new PostfachPort.Anhang(pdf, Optional.empty()),
                        new PostfachPort.Anhang(kleinesBild, Optional.empty()),
                        new PostfachPort.Anhang(bild, Optional.empty()),
                        new PostfachPort.Anhang(png, Optional.empty()),
                        new PostfachPort.Anhang(heic, Optional.empty()),
                        new PostfachPort.Anhang(tiff, Optional.empty()),
                        new PostfachPort.Anhang(unbekannt, Optional.empty())), "synthetic");

        MailErfassen.GmailErgebnis ergebnis = erfassen.erfassenGmail(MANDANT, nachricht, true);

        assertThat(ergebnis).isEqualTo(new MailErfassen.GmailErgebnis(7, 5, 0, 1, 1, dokumente.ids,
                List.of(new MailErfassen.GmailAblehnung(7, Fehlercode.DATEITYP_UNBEKANNT))));
        assertThat(dokumente.uploads).hasSize(1);
        UploadAnfrage upload = dokumente.uploads.getFirst();
        assertThat(upload.seiten()).extracting(UploadAnfrage.Seite::original)
                .containsExactly(pdf, bild, png, heic, tiff, unbekannt);
        assertThat(upload.zusammenfassen()).isFalse();
        assertThat(upload.erfasser().quelle()).isEqualTo(DokumentErfassen.QUELLE_GMAIL);
        assertThat(upload.hinweis()).hasValueSatisfying(hinweis -> assertThat(hinweis)
                .contains("from@example.invalid").contains("Datum: 02.01.2026 04:04").contains("Synthetic"));
        assertThat(dokumente.korrespondenzQuellen).isEmpty();
    }

    @Test
    void nachrichtenOhneAnhangWerdenNurBeiAktivierterOptionAlsKorrespondenzErfasst() {
        TestRegister register = new TestRegister();
        TestDokumente dokumente = new TestDokumente();
        MailErfassen erfassen = new MailErfassen(register, dokumente, pfad -> Optional.empty(), textPdf());

        MailErfassen.GmailErgebnis ignoriert = erfassen.erfassenGmail(MANDANT, nachricht(), false);
        TestRegister zweiterRegister = new TestRegister();
        TestDokumente zweitesDokumente = new TestDokumente();
        MailErfassen.GmailErgebnis erfasst = new MailErfassen(zweiterRegister, zweitesDokumente,
                pfad -> Optional.empty(), textPdf()).erfassenGmail(MANDANT, nachricht(), true);

        assertThat(ignoriert).isEqualTo(new MailErfassen.GmailErgebnis(1, 0, 0, 1, 0, List.of()));
        assertThat(dokumente.korrespondenzQuellen).isEmpty();
        assertThat(erfasst.neu()).isEqualTo(1);
        assertThat(zweitesDokumente.korrespondenzQuellen).containsExactly(DokumentErfassen.QUELLE_GMAIL);
    }

    private static PostfachPort.Nachricht nachricht() {
        return nachricht(MESSAGE_ID);
    }

    private static PostfachPort.Nachricht nachricht(String messageId) {
        return new PostfachPort.Nachricht(messageId, Optional.empty(), Optional.empty(), Optional.empty(),
                Path.of("synthetische-nachricht.eml"), List.of(), "");
    }

    private Path datei(String name, int bytes) throws IOException {
        Path datei = verzeichnis.resolve(name);
        Files.write(datei, new byte[bytes]);
        return datei;
    }

    private static TextPdfPort textPdf() {
        return new TextPdfPort() {
            @Override
            public void erzeugen(List<String> kopf, String text, Path ziel) {
                try {
                    Files.write(ziel, new byte[] {1});
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }

            @Override
            public void erzeugenMitZeichenhinweis(List<String> kopf, String text, Path ziel) {
                throw new AssertionError("Für Mails wird kein PDF mit Zeichenhinweis erwartet");
            }
        };
    }

    private static final class TestDokumente extends DokumentErfassen {
        private final List<UploadAnfrage> uploads = new ArrayList<>();
        private final List<String> korrespondenzQuellen = new ArrayList<>();
        private final List<UUID> ids = new ArrayList<>();
        private final List<Path> trockenPruefungen = new ArrayList<>();
        private boolean letztenAblehnen;
        private Path unbekannt;

        TestDokumente() {
            super(null, null, null, null, null, null, null);
        }

        @Override
        public List<UploadErgebnis> imKontextErfassen(UploadAnfrage anfrage) {
            uploads.add(anfrage);
            return anfrage.seiten().stream().map(seite -> {
                if (seite.original().equals(unbekannt)) {
                    return (UploadErgebnis) new UploadErgebnis.Abgelehnt("synthetisch", Fehlercode.DATEITYP_UNBEKANNT);
                }
                if (letztenAblehnen && seite.equals(anfrage.seiten().getLast())) {
                    return (UploadErgebnis) new UploadErgebnis.Abgelehnt("synthetisch", Fehlercode.DATEI_UNGUELTIG);
                }
                UUID id = UUID.randomUUID();
                ids.add(id);
                return (UploadErgebnis) new UploadErgebnis.Angenommen(seite.name() == null ? "synthetisch" : seite.name(),
                        id);
            }).toList();
        }

        @Override
        public TrockenErgebnis trockenPruefen(Path datei, java.util.Set<String> neuePruefsummen) {
            trockenPruefungen.add(datei);
            return new TrockenErgebnis("synthetic-sha256", Optional.empty(), false);
        }

        @Override
        public UploadErgebnis korrespondenzErfassen(Path eml, Path textPdf, Optional<String> hinweis,
                                                    String erstelltVon, String quelle) {
            korrespondenzQuellen.add(quelle);
            UUID id = UUID.randomUUID();
            ids.add(id);
            return new UploadErgebnis.Angenommen("nachricht.eml", id);
        }
    }

    private static final class TestRegister implements MailEingangRegister {
        private final Map<String, MailStatus> eintraege = new HashMap<>();
        private final Map<String, List<UUID>> dokumente = new HashMap<>();
        private final List<MailHerkunft> herkunft = new java.util.ArrayList<>();
        private final List<Absenderpruefung> pruefungen = new ArrayList<>();
        private final Map<String, Optional<String>> absenderJeId = new HashMap<>();
        private final Map<String, Optional<String>> betreffJeId = new HashMap<>();
        private final Map<String, MailHerkunft> herkunftJeId = new HashMap<>();

        @Override
        public Optional<MailStatus> status(MandantCode mandant, String messageId) {
            return Optional.ofNullable(eintraege.get(messageId));
        }

        @Override
        public boolean eintragen(MandantCode mandant, String messageId, Optional<String> absender,
                                 Optional<String> betreff, MailStatus status, MailHerkunft quelle,
                                 Absenderpruefung absenderpruefung) {
            herkunft.add(quelle);
            pruefungen.add(absenderpruefung);
            if (eintraege.putIfAbsent(messageId, status) != null) {
                return false;
            }
            absenderJeId.put(messageId, absender);
            betreffJeId.put(messageId, betreff);
            herkunftJeId.put(messageId, quelle);
            return true;
        }

        @Override
        public boolean ausQuarantaene(MandantCode mandant, String messageId) {
            if (eintraege.get(messageId) != MailStatus.QUARANTAENE) {
                return false;
            }
            eintraege.put(messageId, MailStatus.ERFASST);
            return true;
        }

        @Override
        public boolean ausQuarantaeneGmail(MandantCode mandant, String messageId, Optional<String> absender,
                                           Optional<String> betreff) {
            if (!ausQuarantaene(mandant, messageId)) {
                return false;
            }
            herkunft.add(MailHerkunft.GMAIL_LABEL);
            herkunftJeId.put(messageId, MailHerkunft.GMAIL_LABEL);
            absenderJeId.put(messageId, absender);
            betreffJeId.put(messageId, betreff);
            return true;
        }

        @Override
        public void dokumenteSetzen(MandantCode mandant, String messageId, List<UUID> dokumente) {
            this.dokumente.put(messageId, List.copyOf(dokumente));
        }
    }
}
