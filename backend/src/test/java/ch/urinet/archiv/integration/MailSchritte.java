package ch.urinet.archiv.integration;

import ch.urinet.archiv.dokument.Testdateien;
import ch.urinet.archiv.dokument.Testdokumente;
import ch.urinet.archiv.ablage.S3Stoerung;
import ch.urinet.archiv.ablage.TestAblage;
import ch.urinet.archiv.gemeinsam.LogMitschnitt;
import ch.urinet.archiv.gemeinsam.SchedulerTakt;
import ch.urinet.archiv.integration.adapter.in.job.MailTakt;
import ch.urinet.archiv.integration.adapter.in.job.MailTaktAusloesen;
import ch.urinet.archiv.integration.application.mail.MailEingang;
import ch.urinet.archiv.integration.application.mail.MailEinrichten;
import ch.urinet.archiv.integration.application.mail.SammelpostfachAbruf;
import ch.urinet.archiv.integration.application.mail.SammelpostfachEinrichten;
import ch.urinet.archiv.integration.application.mail.SammelpostfachRegister;
import ch.urinet.archiv.integration.domain.mail.MailKopf;
import ch.urinet.archiv.integration.domain.mail.Zulassungsliste;
import ch.urinet.archiv.mandant.application.MandantAusAnmeldung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.VerarbeitungTestHilfe;
import io.agroal.api.AgroalDataSource;
import io.cucumber.datatable.DataTable;
import io.cucumber.java.After;
import io.cucumber.java.de.Angenommen;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Und;
import io.cucumber.java.de.Wenn;
import io.quarkus.scheduler.Scheduler;
import jakarta.activation.DataHandler;
import jakarta.inject.Inject;
import org.junit.jupiter.api.function.Executable;
import jakarta.enterprise.inject.Instance;
import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import jakarta.mail.util.ByteArrayDataSource;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Array;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.LogRecord;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;

/**
 * Schritte zu Spec 02, Req 1.1–1.6 (Aufgabe 6.1): Postfach in GreenMail ({@link TestPostfach}), Abruf über
 * {@link MailEingang} in einem eigenen Thread oder über den {@link MailTakt} im Scheduler wie im Betrieb, eingerichtet
 * über {@link MailEinrichten} wie mit dem Kommando {@code mail einrichten}. Nur synthetische Nachrichten und Dateien
 * (Req 16.15).
 */
public class MailSchritte {

    private static final DateTimeFormatter DATUM = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm");
    private static final ZoneId ZUERICH = ZoneId.of("Europe/Zurich");

    @Inject
    MailEinrichten einrichten;

    @Inject
    MailEingang eingang;

    @Inject
    SammelpostfachAbruf sammelpostfachAbruf;

    @Inject
    SammelpostfachEinrichten sammelpostfachEinrichten;

    @Inject
    SammelpostfachRegister sammelpostfachRegister;

    @Inject
    MailTakt takt;

    @Inject
    Scheduler scheduler;

    @Inject
    MandantAusAnmeldung anmeldung;

    @Inject
    VerarbeitungTestHilfe verarbeitung;

    @Inject
    Instance<AgroalDataSource> datenbank;

    private final Map<String, TestPostfach> postfaecher = new HashMap<>();
    private final Map<String, List<String>> absender = new HashMap<>();
    /** Message-IDs der zugestellten Nachrichten in der Reihenfolge der Zustellung. */
    private final List<String> nachrichten = new ArrayList<>();
    /** Anzahl Dokumente mit Quelle EMAIL je Mandant vor dem Szenario. */
    private final Map<String, Long> vorher = new HashMap<>();
    private final Map<String, Set<UUID>> vorhandeneDokumente = new HashMap<>();
    private final Map<String, String> sammelpostfachErwartung = new HashMap<>();
    private final Set<String> sammelpostfachWeitereQuarantaene = new HashSet<>();
    private final Map<String, List<String>> vorherigeGlobaleAbsender = new HashMap<>();
    private final List<String> sammelpostfachMessageIds = new ArrayList<>();
    private final List<String> sammelpostfachAbsender = new ArrayList<>();
    private final List<String> deaktivierteTestMandanten = new ArrayList<>();
    private List<String> eingangVersionenVorher = List.of();
    private TestPostfach sammelpostfach;
    private byte[] letztesPdf;
    private byte[] logo;
    private MimeMessage letzteNachricht;
    private LogMitschnitt log;

    @After("@infra-export-mail-testaufraeumen")
    public void aufraeumen() {
        assertAll("Mail-Eingang zurücksetzen",
                S3Stoerung::aus,
                () -> {
                    if (log != null) {
                        log.close();
                        log = null;
                    }
                },
                () -> {
                    try (Connection verbindung = datenbank.get().getConnection();
                         PreparedStatement loeschen = verbindung.prepareStatement(
                                 "delete from public.mail_message_id where message_id_sha256 = ?")) {
                        for (String id : nachrichten) {
                            loeschen.setString(1, MailKopf.sha256(gespeichert(id)));
                            loeschen.addBatch();
                        }
                        loeschen.executeBatch();
                    }
                },
                () -> assertAll("Mandanten zurücksetzen", vorhandeneDokumente.entrySet().stream()
                        .<Executable>map(eintrag -> () -> {
                            String mandant = eintrag.getKey();
                            Set<UUID> neueDokumente = emailDokumentIds(mandant);
                            neueDokumente.removeAll(eintrag.getValue());
                            assertAll("Mail-Testdaten entfernen",
                                    () -> {
                                        try (Connection verbindung = datenbank.get().getConnection();
                                             PreparedStatement auftraege = verbindung.prepareStatement(
                                                     "delete from public.auftrag where mandant = ? "
                                                             + "and nutzlast->>'dokumentId' = any (?)")) {
                                            auftraege.setString(1, mandant);
                                            auftraege.setArray(2, verbindung.createArrayOf("text",
                                                    neueDokumente.stream().map(UUID::toString).toArray()));
                                            auftraege.executeUpdate();
                                        }
                                    },
                                    () -> {
                                        try (Connection verbindung = datenbank.get().getConnection();
                                             PreparedStatement maileingang = verbindung.prepareStatement(
                                                     "delete from " + schema(mandant)
                                                             + ".mail_eingang where dokument_ids && ?")) {
                                            maileingang.setArray(1, verbindung.createArrayOf("uuid",
                                                    neueDokumente.toArray()));
                                            maileingang.executeUpdate();
                                        }
                                    },
                                    () -> Testdokumente.loeschen(datenbank.get(), mandant, neueDokumente),
                                    () -> {
                                        if (!neueDokumente.isEmpty()) {
                                            assertAll("Dateien entfernen", List.of("eingang/", "vorschau/").stream()
                                                    .<Executable>map(praefix -> () ->
                                                            TestAblage.loeschen(mandant, praefix, schluessel ->
                                                                    neueDokumente.stream().anyMatch(id ->
                                                                            schluessel.contains("/" + id + "/")))));
                                        }
                                    });
                        })),
                vorhandeneDokumente::clear);
    }

    @After("@infra-sammelpostfach-testaufraeumen")
    public void sammelpostfachAufraeumen() throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection()) {
            try (PreparedStatement loeschen = verbindung.prepareStatement(
                    "delete from public.mail_message_id where message_id_sha256 = ?")) {
                for (String id : sammelpostfachMessageIds) {
                    loeschen.setString(1, MailKopf.sha256(MailKopf.messageId(id).orElseThrow()));
                    loeschen.addBatch();
                }
                loeschen.executeBatch();
            }
            try (PreparedStatement loeschen = verbindung.prepareStatement(
                    "delete from public.mail_absender where adresse = ?")) {
                for (String adresse : sammelpostfachAbsender) {
                    loeschen.setString(1, adresse);
                    loeschen.addBatch();
                }
                loeschen.executeBatch();
            }
            try (PreparedStatement einfuegen = verbindung.prepareStatement(
                    "insert into public.mail_absender (adresse, mandant_code) values (?, ?)")) {
                for (Map.Entry<String, List<String>> eintrag : vorherigeGlobaleAbsender.entrySet()) {
                    for (String adresse : eintrag.getValue()) {
                        einfuegen.setString(1, adresse);
                        einfuegen.setString(2, eintrag.getKey());
                        einfuegen.addBatch();
                    }
                }
                einfuegen.executeBatch();
            }
            if (sammelpostfach != null) {
                try (PreparedStatement loeschen = verbindung.prepareStatement(
                        "delete from public.sammelpostfach where benutzer = ?")) {
                    loeschen.setString(1, sammelpostfach.login());
                    loeschen.executeUpdate();
                }
            }
        } finally {
            for (String mandant : deaktivierteTestMandanten) {
                try (Connection verbindung = datenbank.get().getConnection();
                     PreparedStatement aktivieren = verbindung.prepareStatement(
                             "update public.mandant set aktiv = true where code = ?")) {
                    aktivieren.setString(1, mandant);
                    aktivieren.executeUpdate();
                }
            }
            sammelpostfachErwartung.clear();
            sammelpostfachWeitereQuarantaene.clear();
            vorherigeGlobaleAbsender.clear();
            sammelpostfachMessageIds.clear();
            sammelpostfachAbsender.clear();
            deaktivierteTestMandanten.clear();
            sammelpostfach = null;
        }
    }

    @Angenommen("das Sammelpostfach ist für beide Mandanten eingerichtet")
    public void sammelpostfachEinrichten() throws Exception {
        dokumenteMerken("urinet");
        dokumenteMerken("vhf-gsk");
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select adresse from public.mail_absender where mandant_code = ?")) {
            for (String code : List.of("urinet", "vhf-gsk")) {
                List<String> bisherigeAbsender = new ArrayList<>();
                abfrage.setString(1, code);
                try (ResultSet zeilen = abfrage.executeQuery()) {
                    while (zeilen.next()) {
                        bisherigeAbsender.add(zeilen.getString(1));
                    }
                }
                vorherigeGlobaleAbsender.put(code, List.copyOf(bisherigeAbsender));
            }
        }
        sammelpostfach = TestPostfach.neu();
        sammelpostfachEinrichten.einrichten(TestPostfach.HOST, TestPostfach.port(), sammelpostfach.login(),
                sammelpostfach.passwort());
        sammelpostfachAbsender.addAll(List.of("privat-sammel@example.invalid", "firma-sammel@example.invalid"));
        assertThat(sammelpostfachRegister.absenderSpeichern(new MandantCode("urinet"),
                Zulassungsliste.aus(List.of(sammelpostfachAbsender.get(0))))).isTrue();
        assertThat(sammelpostfachRegister.absenderSpeichern(new MandantCode("vhf-gsk"),
                Zulassungsliste.aus(List.of(sammelpostfachAbsender.get(1))))).isTrue();
    }

    @Angenommen("das Sammelpostfach-Log wird mitgeschnitten")
    public void sammelpostfachLogMitschneiden() {
        logMitschneiden();
    }

    @Angenommen("die globale Absenderzuordnung bleibt eindeutig")
    public void globaleAbsenderzuordnungEindeutig() {
        String adresse = sammelpostfachAbsender.getFirst();
        assertThat(sammelpostfachRegister.absenderSpeichern(new MandantCode("urinet"),
                Zulassungsliste.aus(List.of(adresse)))).isTrue();
        assertThat(sammelpostfachRegister.absenderSpeichern(new MandantCode("vhf-gsk"),
                Zulassungsliste.aus(List.of(adresse)))).isFalse();
    }

    @Angenommen("Mandant «{word}» ist für den Sammelpostfachtest inaktiv")
    public void sammelpostfachMandantInaktiv(String mandant) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement deaktivieren = verbindung.prepareStatement(
                     "update public.mandant set aktiv = false where code = ? and aktiv")) {
            deaktivieren.setString(1, mandant);
            assertThat(deaktivieren.executeUpdate()).isEqualTo(1);
            deaktivierteTestMandanten.add(mandant);
        }
    }

    @Angenommen("im Sammelpostfach liegen diese synthetischen Nachrichten:")
    public void sammelpostfachNachrichten(DataTable tabelle) throws Exception {
        Map<String, String> gruppenIds = new HashMap<>();
        for (Map<String, String> zeile : tabelle.asMaps()) {
            String gruppe = Optional.ofNullable(zeile.get("gruppe")).orElse("");
            String id = gruppe.isBlank() ? neueId() : gruppenIds.computeIfAbsent(gruppe, nichtVerwendet -> neueId());
            String absender = zeile.get("absender");
            String betreff = zeile.get("betreff");
            boolean bestaetigt = Boolean.parseBoolean(zeile.get("bestaetigt"));
            String ziel = zeile.get("ziel");
            MimeMessage mail = nachricht(absender, betreff, null, "Synthetischer Beleg.",
                    List.of(new Teil("sammelpostfach.pdf", Testdateien.pdf(), "application/pdf")));
            zustellenSammelpostfach(mail, id, bestaetigt);
            String vorher = sammelpostfachErwartung.putIfAbsent(id, ziel);
            if (vorher != null && !vorher.equals(ziel) && ziel.equals("QUARANTAENE")) {
                sammelpostfachWeitereQuarantaene.add(id);
            }
        }
    }

    @Wenn("das Sammelpostfach abgerufen wird")
    public void sammelpostfachAbrufen() throws Exception {
        CompletableFuture.runAsync(sammelpostfachAbruf::abrufen).get(2, TimeUnit.MINUTES);
    }

    @Wenn("beide Postfächer dieselben Message-IDs in wechselnder Reihenfolge empfangen")
    public void postfaecherKanaluebergreifend() throws Exception {
        absender.put("urinet", List.of("privat-sammel@example.invalid"));
        postfachEinrichten("urinet", true);
        String ersteId = neueId();
        zustellen(nachricht("privat-sammel@example.invalid", "Erste Nachricht", null, "Erste Nachricht", List.of()),
                ersteId);
        abrufen("urinet");
        assertThat(statusOptional("urinet", ersteId)).contains("ERFASST");
        assertThat(dokumentIds("urinet", ersteId)).hasSize(1);
        zustellenSammelpostfach(nachricht("firma-sammel@example.invalid", "Erste Nachricht", null,
                "Erste Nachricht", List.of()), ersteId, true);
        sammelpostfachAbrufen();
        assertThat(sammelpostfach.ordner("Quarantaene")).contains(ersteId);
        assertThat(statusOptional("vhf-gsk", ersteId)).isEmpty();

        String zweiteId = neueId();
        zustellenSammelpostfach(nachricht("firma-sammel@example.invalid", "Zweite Nachricht", null,
                "Zweite Nachricht", List.of()), zweiteId, true);
        sammelpostfachAbrufen();
        assertThat(statusOptional("vhf-gsk", zweiteId)).contains("ERFASST");
        assertThat(dokumentIds("vhf-gsk", zweiteId)).hasSize(1);
        zustellen(nachricht("privat-sammel@example.invalid", "Zweite Nachricht", null,
                "Zweite Nachricht", List.of()), zweiteId);
        abrufen("urinet");
        assertThat(postfaecher.get("urinet").ordner("Quarantaene")).contains(zweiteId);
        assertThat(statusOptional("urinet", zweiteId)).isEmpty();
        for (String id : List.of(ersteId, zweiteId)) {
            assertThat(wert("select count(*) from public.mail_message_id where message_id_sha256 = ?",
                    MailKopf.sha256(gespeichert(id)))).isEqualTo(1);
        }
    }

    @Dann("werden die Sammelpostfach-Nachrichten in Absender-Mandanten verarbeitet oder neutral quarantänisiert")
    public void sammelpostfachErgebnis() throws Exception {
        for (Map.Entry<String, String> fall : sammelpostfachErwartung.entrySet()) {
            String id = fall.getKey();
            String ziel = fall.getValue();
            assertThat(wert("select count(*) from public.mail_message_id where message_id_sha256 = ?",
                    MailKopf.sha256(MailKopf.messageId(id).orElseThrow())))
                    .isEqualTo(ziel.equals("QUARANTAENE") ? 0 : 1);
            if (ziel.equals("QUARANTAENE")) {
                assertThat(sammelpostfach.ordner("Quarantaene")).contains(id);
                assertThat(dokumentIds("urinet", id)).isEmpty();
                assertThat(dokumentIds("vhf-gsk", id)).isEmpty();
                assertThat(statusOptional("urinet", id)).isEmpty();
                assertThat(statusOptional("vhf-gsk", id)).isEmpty();
            } else {
                String andererMandant = ziel.equals("urinet") ? "vhf-gsk" : "urinet";
                assertThat(sammelpostfach.ordner("Archiviert")).contains(id);
                assertThat(statusOptional(ziel, id)).contains("ERFASST");
                assertThat(dokumentIds(ziel, id)).hasSize(1);
                assertThat(statusOptional(andererMandant, id)).isEmpty();
                assertThat(dokumentIds(andererMandant, id)).isEmpty();
            }
        }
        assertThat(sammelpostfach.ordner("Quarantaene")).containsAll(sammelpostfachWeitereQuarantaene);
        assertThat(sammelpostfach.ordner("INBOX")).isEmpty();
        List<String> quaranteneProtokolle = mailEintraege().stream()
                .filter(e -> e.getLoggerName().endsWith("SammelpostfachNachricht"))
                .map(log::nachricht).toList();
        assertThat(quaranteneProtokolle).isNotEmpty()
                .allSatisfy(eintrag -> assertThat(eintrag)
                        .contains("Sammelpostfach in Quarantäne", "grund=")
                        .doesNotContain("urinet", "vhf-gsk"));
    }

    @Dann("räumt die Mail-Testhilfe nur neue E-Mail-Dokumente auf")
    public void testIsolation() throws SQLException {
        UUID neu = dokument("urinet");
        assertThat(wert("select count(*) from public.auftrag where mandant = ? "
                + "and nutzlast->>'dokumentId' = ?", "urinet", neu.toString())).isPositive();
        assertThat(TestAblage.versionen("urinet", "eingang/"))
                .anyMatch(schluessel -> schluessel.contains("/" + neu + "/"));
        UUID vorhanden = Testdokumente.anlegen(datenbank.get(), new Testdokumente.Angaben(
                "urinet", null, "PERSONAL", false, "mail-test", null, "EINGANGSKORB"));
        try {
            try (Connection verbindung = datenbank.get().getConnection();
                 PreparedStatement setzen = verbindung.prepareStatement(
                         "update " + schema("urinet") + ".dokument set quelle = 'EMAIL' where id = ?")) {
                setzen.setObject(1, vorhanden);
                setzen.executeUpdate();
            }
            // Der Hintergrund hat den Ausgangsstand bereits erfasst.
            vorhandeneDokumente.get("urinet").add(vorhanden);
            Set<UUID> erwartet = Set.copyOf(vorhandeneDokumente.get("urinet"));
            aufraeumen();
            assertThat(emailDokumentIds("urinet")).containsExactlyInAnyOrderElementsOf(erwartet)
                    .doesNotContain(neu);
            assertThat(wert("select count(*) from public.auftrag where mandant = ? "
                    + "and nutzlast->>'dokumentId' = ?", "urinet", neu.toString())).isZero();
            assertThat(wert("select count(*) from " + schema("urinet")
                    + ".mail_eingang where message_id = ?", gespeichert(nachrichten.getLast()))).isZero();
            assertThat(TestAblage.versionen("urinet", "eingang/"))
                    .noneMatch(schluessel -> schluessel.contains("/" + neu + "/"));
        } finally {
            Testdokumente.loeschen(datenbank.get(), "urinet", List.of(vorhanden));
        }
    }

    @Angenommen("für «{word}» ist ein Postfach mit den zugelassenen Absendern «{}» und «{}» eingerichtet")
    public void eingerichtet(String mandant, String a, String b) throws Exception {
        absender.put(mandant, List.of(a, b));
        postfachEinrichten(mandant, true);
    }

    @Angenommen("für «{word}» ist kein Postfach eingerichtet")
    public void keinPostfach(String mandant) throws SQLException {
        dokumenteMerken(mandant);
        ausfuehren("delete from " + schema(mandant) + ".integration_mail");
        vorher.put(mandant, emailDokumente(mandant));
    }

    @Angenommen("das Postfach von «{word}» hat weder «Archiviert» noch «Quarantaene»")
    public void ohneOrdner(String mandant) throws Exception {
        postfachEinrichten(mandant, false);
    }

    @Angenommen("das Abonnieren von «{word}» schlägt fehl")
    public void abonnierenSchlaegtFehl(String ordner) {
        postfaecher.get("urinet").abonnierenFehlschlagen(ordner);
    }

    @Angenommen("der vorhandene Ordner «{word}» ist nicht abonniert")
    public void nichtAbonniert(String ordner) throws Exception {
        postfaecher.get("urinet").abbestellen(ordner);
        assertThat(postfaecher.get("urinet").ordnerAbonniert(ordner)).isFalse();
    }

    @Angenommen("das Passwort des Postfachs von «{word}» ist falsch eingerichtet")
    public void falschesPasswort(String mandant) {
        TestPostfach postfach = postfaecher.get(mandant);
        einrichten.einrichten(mandant, TestPostfach.HOST, TestPostfach.port(), postfach.login(),
                postfach.passwort() + "-falsch", absender.get(mandant));
    }

    @Angenommen("das Log des Mail-Eingangs wird mitgeschnitten")
    public void logMitschneiden() {
        log = LogMitschnitt.starten();
    }

    @Angenommen("im Postfach liegt eine Mail von «{}» mit dem Betreff «{}» und einem PDF «{}»")
    public void mailMitPdf(String von, String betreff, String name) throws Exception {
        letztesPdf = Testdateien.pdf();
        zustellen(nachricht(von, betreff, null, "Siehe Anhang.", List.of(new Teil(name, letztesPdf, "application/pdf"))),
                neueId());
    }

    @Angenommen("im Postfach liegt eine Mail von «{}» ohne bestätigte Absenderprüfung")
    public void mailOhneBestaetigung(String von) throws Exception {
        letztesPdf = Testdateien.pdf();
        zustellen(nachricht(von, "Synthetische Nachricht", null, "Siehe Anhang.",
                List.of(new Teil("synthetisch.pdf", letztesPdf, "application/pdf"))), neueId(), false);
    }

    @Angenommen("im Postfach liegt eine Mail von «{}» mit negativem Prüfergebnis")
    public void mailMitNegativemPruefergebnis(String von) throws Exception {
        letztesPdf = Testdateien.pdf();
        zustellen(nachricht(von, "Synthetische Nachricht", null, "Siehe Anhang.",
                List.of(new Teil("synthetisch.pdf", letztesPdf, "application/pdf"))), neueId(),
                "mail-auth; dmarc=fail header.from=example.invalid");
    }

    @Angenommen("im Postfach liegt eine Mail von «{}» mit DMARC-pass für «{}»")
    public void mailMitAbweichendemHeaderFrom(String von, String headerFrom) throws Exception {
        letztesPdf = Testdateien.pdf();
        zustellen(nachricht(von, "Synthetische Nachricht", null, "Siehe Anhang.",
                List.of(new Teil("synthetisch.pdf", letztesPdf, "application/pdf"))), neueId(),
                "mail-auth; dmarc=pass header.from=" + headerFrom);
    }

    @Angenommen("im Postfach liegt eine Mail von «{}» mit Prüfergebnissen in mehreren Köpfen")
    public void mailMitMehrerenPruefergebnissen(String von) throws Exception {
        letztesPdf = Testdateien.pdf();
        zustellen(nachricht(von, "Synthetische Nachricht", null, "Siehe Anhang.",
                List.of(new Teil("synthetisch.pdf", letztesPdf, "application/pdf"))), neueId(),
                "mail-auth; spf=pass smtp.mailfrom=example.invalid",
                "mail-auth; dmarc=pass header.from=example.invalid");
    }

    @Angenommen("im Postfach liegt eine Mail von «{}» vom «{}» mit dem Betreff «{}» und diesen Anhängen:")
    public void mailMitAnhaengen(String von, String datum, String betreff, DataTable tabelle) throws Exception {
        List<Teil> teile = new ArrayList<>();
        for (Map<String, String> zeile : tabelle.asMaps()) {
            String typ = zeile.get("typ");
            String mime = switch (typ) {
                case "pdf" -> "application/pdf";
                case "png" -> "image/png";
                default -> "text/plain";
            };
            teile.add(new Teil(zeile.get("name"), Testdateien.erzeugen(typ), mime));
        }
        Date gesendet = Date.from(LocalDateTime.parse(datum, DATUM).atZone(ZUERICH).toInstant());
        zustellen(nachricht(von, betreff, gesendet, "Belege im Anhang.", teile), neueId());
    }

    @Angenommen("im Postfach liegt eine Mail von «{}» mit dem Betreff «{}» und dem Text «{}» ohne Anhang")
    public void mailOhneAnhang(String von, String betreff, String text) throws Exception {
        zustellen(nachricht(von, betreff, null, "Guten Tag\n\n" + text + "\n\nFreundliche Grüsse", List.of()),
                neueId());
    }

    @Angenommen("dieselbe Mail liegt mit derselben Message-ID und einem anderen PDF noch einmal im Posteingang")
    public void dieselbeMessageId() throws Exception {
        zustellen(nachricht("inhaber@example.invalid", "Zweimal gesendet", null, "Noch einmal.",
                List.of(new Teil("beleg.pdf", Testdateien.pdf(), "application/pdf"))), nachrichten.getLast());
    }

    @Angenommen("im Postfach liegt eine zweite Mail von «{}» mit demselben PDF")
    public void zweiteMitDemselbenPdf(String von) throws Exception {
        zustellen(nachricht(von, "Kopie", null, "Noch einmal derselbe Beleg.",
                List.of(new Teil("beleg-kopie.pdf", letztesPdf, "application/pdf"))), neueId());
    }

    @Angenommen("der Mail-Eingang hat das Postfach von «{word}» abgerufen")
    @Wenn("der Mail-Eingang das Postfach von «{word}» abruft")
    public void abrufen(String mandant) throws Exception {
        // eigener Thread ohne Request-Kontext und Anmeldung, wie ihn der Takt über TaktThread öffnet; den Weg über
        // den Scheduler selbst (mit Request-Kontext) prüft der Schritt «der Takt des Workers ruft … im Scheduler ab»
        CompletableFuture.runAsync(() -> eingang.abrufen(new MandantCode(mandant))).get(2, TimeUnit.MINUTES);
    }

    /**
     * Wie im Betrieb: Ein Job des Quarkus-Schedulers ruft einmal {@link MailTakt} auf, im Thread des Schedulers mit dem
     * Request-Kontext und ohne Anmeldung ({@link SchedulerTakt}; Befund prod 13.11.2026). Der Takt in
     * der Konfiguration ist im Profil {@code test} aus ({@code archiv.mail.intervall=off}).
     */
    @Wenn("der Takt des Workers das Postfach im Scheduler abruft")
    public void imTakt() throws Exception {
        SchedulerTakt.ausloesen(scheduler, anmeldung, "mail-eingang", () -> MailTaktAusloesen.abrufen(takt));
    }

    @Angenommen("im Postfach liegt eine Mail aus Gmail von «{}» mit einem PDF «{}»")
    public void mailAusGmail(String von, String name) throws Exception {
        letztesPdf = Testdateien.pdf();
        String messageId = "<CAH" + UUID.randomUUID().toString().replace("-", "") + "@mail.gmail.com>";
        String vorlage;
        try (InputStream ein = MailSchritte.class.getResourceAsStream("/mail/gmail-mit-pdf.eml")) {
            vorlage = new String(ein.readAllBytes(), StandardCharsets.UTF_8);
        }
        String roh = vorlage.replace("{{absender}}", von).replace("{{message-id}}", messageId)
                .replace("{{dateiname}}", name)
                .replace("{{pdf}}", Base64.getMimeEncoder(76, new byte[]{'\n'}).encodeToString(letztesPdf))
                .replace("\r\n", "\n").replace("\n", "\r\n");
        // unverändert zustellen (ohne saveChanges), damit Kopf und Aufbau wie von Gmail bleiben
        MimeMessage nachricht = new MimeMessage(Session.getInstance(new Properties()),
                new ByteArrayInputStream(roh.getBytes(StandardCharsets.UTF_8)));
        nachricht.setHeader("Authentication-Results", "mail-auth; dmarc=pass header.from=example.invalid");
        postfaecher.get("urinet").zustellen(nachricht);
        nachrichten.add(messageId);
        letzteNachricht = nachricht;
    }

    @Dann("das Dokument der Mail ist das PDF «{}» aus dem Anhang")
    public void istPdfAusAnhang(String name) throws SQLException {
        UUID id = dokument("urinet");
        Map<String, Object> dok = zeile("select art, dateiname from " + schema("urinet") + ".dokument where id = ?", id);
        assertThat(dok.get("art")).isNull();
        assertThat(dok).containsEntry("dateiname", name);
        assertThat(zeile("select mime from " + schema("urinet") + ".dokument_datei where dokument_id = ? and nr = 1",
                id)).containsEntry("mime", "application/pdf");
    }

    @Wenn("der Mail-Eingang das Postfach von «{word}» zweimal abruft")
    public void zweimalAbrufen(String mandant) throws Exception {
        abrufen(mandant);
        abrufen(mandant);
    }

    @Dann("liegt die Mail im Ordner «{word}» und der Posteingang ist leer")
    public void imOrdner(String ordner) throws Exception {
        TestPostfach postfach = postfaecher.get("urinet");
        assertThat(postfach.ordner(ordner)).contains(nachrichten.getLast());
        assertThat(postfach.ordner("INBOX")).isEmpty();
    }

    @Dann("liegen beide Nachrichten im Ordner «{word}» und der Posteingang ist leer")
    public void beideImOrdner(String ordner) throws Exception {
        TestPostfach postfach = postfaecher.get("urinet");
        assertThat(postfach.ordner(ordner)).hasSize(2).containsOnly(nachrichten.getLast());
        assertThat(postfach.ordner("INBOX")).isEmpty();
    }

    @Dann("gibt es im Postfach die Ordner «{word}» und «{word}» mit je einer Mail")
    public void ordnerAngelegt(String a, String b) throws Exception {
        TestPostfach postfach = postfaecher.get("urinet");
        assertThat(postfach.ordner(a)).containsExactly(nachrichten.get(0));
        assertThat(postfach.ordner(b)).containsExactly(nachrichten.get(1));
        assertThat(postfach.ordner("INBOX")).isEmpty();
    }

    @Dann("die Ordner «{word}» und «{word}» sind abonniert")
    public void ordnerAbonniert(String a, String b) throws Exception {
        TestPostfach postfach = postfaecher.get("urinet");
        assertThat(postfach.ordnerAbonniert(a)).isTrue();
        assertThat(postfach.ordnerAbonniert(b)).isTrue();
    }

    @Dann("der Ordner «{word}» ist abonniert")
    public void einzelnerOrdnerAbonniert(String name) throws Exception {
        assertThat(postfaecher.get("urinet").ordnerAbonniert(name)).isTrue();
    }

    @Dann("das Abonnieren von «{word}» wird nur als Warnung protokolliert")
    public void abonnierenWarnung(String name) {
        List<LogRecord> warnungen = mailEintraege().stream()
                .filter(e -> log.nachricht(e).contains("IMAP-Ordner " + name.toLowerCase(Locale.ROOT)
                        + " konnte nicht abonniert werden"))
                .toList();
        assertThat(warnungen).hasSize(1);
        assertThat(warnungen.getFirst().getLevel()).isEqualTo(Level.WARNING);
        assertThat(log.nachricht(warnungen.getFirst())).contains("ursache=");
        assertThat(mailEintraege()).noneMatch(e -> e.getLevel().intValue() >= Level.SEVERE.intValue());
    }

    @Dann("das Passwort steht in «integration_mail» von «{word}» nur verschlüsselt")
    public void nurVerschluesselt(String mandant) throws SQLException {
        byte[] gespeichert;
        try (Connection verbindung = datenbank.get().getConnection(); PreparedStatement abfrage =
                verbindung.prepareStatement("select passwort_verschluesselt from " + schema(mandant)
                        + ".integration_mail")) {
            try (ResultSet zeile = abfrage.executeQuery()) {
                assertThat(zeile.next()).isTrue();
                gespeichert = zeile.getBytes(1);
            }
        }
        String passwort = postfaecher.get(mandant).passwort();
        assertThat(gespeichert.length).isGreaterThan(passwort.length());
        assertThat(new String(gespeichert, StandardCharsets.ISO_8859_1)).doesNotContain(passwort);
    }

    @Dann("enthält das Log weder Benutzer noch Passwort des Postfachs")
    public void logOhneZugang() {
        TestPostfach postfach = postfaecher.get("urinet");
        String text = log.volltext();
        assertThat(text).contains("Mail-Eingang").doesNotContain(postfach.passwort())
                .doesNotContain(postfach.login());
    }

    @Dann("zählt «integration_mail» von «{word}» {int} gescheiterten Abruf in Folge")
    public void fehlschlaege(String mandant, int anzahl) throws SQLException {
        assertThat(wert("select fehler_in_folge from " + schema(mandant) + ".integration_mail")).isEqualTo(anzahl);
        assertThat(log.volltext()).contains("Abruf für Mandant " + mandant + " gescheitert (" + anzahl
                + " in Folge), stelle=Anmeldung, ursache=jakarta.mail.AuthenticationFailedException");
    }

    @Dann("meldet das Log genau einmal, dass der Mail-Eingang für «{word}» ruht")
    public void einmalRuht(String mandant) {
        assertThat(mailEintraege().stream().map(log::nachricht)
                .filter(n -> n.startsWith("Mail-Eingang für Mandant " + mandant + " ruht"))).hasSize(1);
    }

    @Dann("das Log enthält zum Mail-Eingang keine Warnung und keinen Fehler")
    public void keineWarnung() {
        assertThat(mailEintraege()).noneMatch(e -> e.getLevel().intValue() >= Level.WARNING.intValue());
    }

    @Dann("hat das Archiv im Mandanten «{word}» zur Mail diese Dokumente mit Quelle «{word}» angelegt:")
    public void dokumente(String mandant, String quelle, DataTable tabelle) throws SQLException {
        List<UUID> ids = dokumentIds(mandant, nachrichten.getLast());
        List<Map<String, String>> ist = new ArrayList<>();
        for (UUID id : ids) {
            Map<String, Object> dok = zeile("select quelle, dateiname, hinweis from " + schema(mandant)
                    + ".dokument where id = ?", id);
            assertThat(dok.get("quelle")).isEqualTo(quelle);
            ist.add(Map.of("dateiname", String.valueOf(dok.get("dateiname")), "hinweis",
                    String.valueOf(dok.get("hinweis"))));
        }
        assertThat(ist).containsExactlyInAnyOrderElementsOf(tabelle.asMaps());
        assertThat(emailDokumente(mandant) - vorher.get(mandant)).isEqualTo(ids.size());
    }

    @Dann("jedes dieser Dokumente steht unbestätigt als «{word}» in «{word}» mit einem Auftrag «{word}»")
    public void unbestaetigt(String vertraulichkeit, String status, String auftrag) throws SQLException {
        for (UUID id : dokumentIds("urinet", nachrichten.getLast())) {
            Map<String, Object> dok = zeile("select vertraulichkeit, status, bestaetigt, erstellt_von from "
                    + schema("urinet") + ".dokument where id = ?", id);
            assertThat(dok).containsEntry("vertraulichkeit", vertraulichkeit).containsEntry("status", status)
                    .containsEntry("erstellt_von", "mail-eingang");
            assertThat(dok.get("bestaetigt")).isNull();
            assertThat(verarbeitung.auftragStatus(auftrag, id)).containsExactly("OFFEN");
        }
    }

    @Dann("«mail_eingang» von «{word}» führt die Mail als «{word}» mit diesen Dokumenten")
    public void eingangMitDokumenten(String mandant, String status) throws SQLException {
        assertThat(status(mandant, nachrichten.getLast())).isEqualTo(status);
        assertThat(dokumentIds(mandant, nachrichten.getLast())).hasSize(2);
    }

    @Dann("«mail_eingang» von «{word}» führt die Mail als «{word}» ohne Dokument")
    public void eingangOhneDokument(String mandant, String status) throws SQLException {
        assertThat(status(mandant, nachrichten.getLast())).isEqualTo(status);
        assertThat(dokumentIds(mandant, nachrichten.getLast())).isEmpty();
    }

    @Dann("«mail_eingang» von «{}» speichert den Herkunftsnachweis «{}» mit authserv-id «{}» und DMARC «{}»")
    public void herkunftsnachweis(String mandant, String grund, String authservId, String dmarc) throws SQLException {
        Map<String, Object> nachweis = zeile("select absender_bestaetigt, absender_pruefung_grund, authserv_id, "
                + "dmarc_ergebnis from " + schema(mandant) + ".mail_eingang where message_id = ?",
                gespeichert(nachrichten.getLast()));
        assertThat(nachweis).containsEntry("absender_bestaetigt", grund.equals("BESTAETIGT"))
                .containsEntry("absender_pruefung_grund", grund)
                .containsEntry("authserv_id", authservId)
                .containsEntry("dmarc_ergebnis", dmarc);
    }

    @Dann("«mail_eingang» von «{}» speichert den Herkunftsnachweis «{}» ohne authserv-id und DMARC «{}»")
    public void herkunftsnachweisOhneAuthservId(String mandant, String grund, String dmarc) throws SQLException {
        Map<String, Object> nachweis = zeile("select absender_bestaetigt, absender_pruefung_grund, authserv_id, "
                + "dmarc_ergebnis from " + schema(mandant) + ".mail_eingang where message_id = ?",
                gespeichert(nachrichten.getLast()));
        assertThat(nachweis).containsEntry("absender_bestaetigt", false)
                .containsEntry("absender_pruefung_grund", grund)
                .containsEntry("authserv_id", null)
                .containsEntry("dmarc_ergebnis", dmarc);
    }

    @Dann("«mail_eingang» von «{word}» führt die zweite Mail als «{word}» ohne Dokument")
    public void zweiteOhneDokument(String mandant, String status) throws SQLException {
        eingangOhneDokument(mandant, status);
    }

    @Dann("im Mandanten «{word}» ist zur Mail nichts entstanden")
    public void nichtsImMandanten(String mandant) throws SQLException {
        assertThat(emailDokumente(mandant)).isEqualTo(vorher.get(mandant));
        assertThat(wert("select count(*) from " + schema(mandant) + ".mail_eingang where message_id = ?",
                gespeichert(nachrichten.getLast()))).isZero();
    }

    @Dann("hat das Archiv im Mandanten «{word}» zur Mail kein Dokument angelegt")
    public void keinDokument(String mandant) throws SQLException {
        assertThat(emailDokumente(mandant)).isEqualTo(vorher.get(mandant));
    }

    @Dann("hat das Archiv im Mandanten «{word}» zur zweiten Mail kein Dokument angelegt, auch keine Korrespondenz")
    public void zweiteOhneDokumentAngelegt(String mandant) throws SQLException {
        assertThat(emailDokumente(mandant)).isEqualTo(vorher.get(mandant) + 1);
    }

    @Dann("hat das Archiv im Mandanten «{word}» zur Mail genau ein Dokument angelegt")
    public void genauEines(String mandant) throws SQLException {
        String messageId = nachrichten.getLast();
        List<UUID> ids = dokumentIds(mandant, messageId);
        long gesamt = emailDokumente(mandant);
        long erwartet = vorher.get(mandant) + 1;
        String diagnose = ids.size() == 1 && gesamt == erwartet ? "" : mailDiagnose(mandant, messageId);
        assertThat(ids).as("Mail-Eingang: %s", diagnose).hasSize(1);
        assertThat(gesamt).as("Mail-Eingang: %s", diagnose).isEqualTo(erwartet);
        // Stand für die nächste Mail desselben Szenarios
        vorher.put(mandant, vorher.get(mandant) + 1);
    }

    @Dann("hat das Archiv im Mandanten «{word}» zur Mail genau ein Dokument der Art «{word}» mit Quelle «{word}» angelegt")
    public void korrespondenz(String mandant, String art, String quelle) throws SQLException {
        genauEines(mandant);
        assertThat(zeile("select mime from " + schema(mandant) + ".dokument_datei where dokument_id = ? and nr = 1",
                dokument(mandant))).containsEntry("mime", "message/rfc822");
        Map<String, Object> dok = zeile("select art, quelle, dateiname from " + schema(mandant)
                + ".dokument where id = ?", dokument(mandant));
        assertThat(dok).containsEntry("art", art).containsEntry("quelle", quelle);
        assertThat(dok.get("dateiname")).isNull();
    }

    @Dann("das Dokument hat die Nachricht als Original {int} «{}» und ihren Text als Original {int} «{}»")
    public void originale(int nrEml, String mimeEml, int nrPdf, String mimePdf) throws SQLException {
        UUID id = dokument("urinet");
        Map<String, String[]> dateien = verarbeitung.dateien("urinet", id);
        assertThat(dateien.keySet()).containsExactlyInAnyOrder("ORIGINAL-" + nrEml, "ORIGINAL-" + nrPdf);
        assertThat(zeile("select mime, s3_schluessel from " + schema("urinet") + ".dokument_datei where "
                + "dokument_id = ? and nr = " + nrEml, id)).containsEntry("mime", mimeEml)
                .hasEntrySatisfying("s3_schluessel", s -> assertThat((String) s).endsWith(nrEml + "-original.eml"));
        assertThat(zeile("select mime from " + schema("urinet") + ".dokument_datei where dokument_id = ? and nr = "
                + nrPdf, id)).containsEntry("mime", mimePdf);
    }

    @Dann("steht das Dokument der Mail unbestätigt im «{word}» mit PDF\\/A und dem Text «{}» im Volltext")
    public void imEingangskorb(String status, String text) throws SQLException, InterruptedException {
        UUID id = dokument("urinet");
        Map<String, Object> dok = aufVerarbeitungWarten("urinet", id);
        assertThat(dok).containsEntry("status", status).containsEntry("pdfa_fehlt", false);
        assertThat(dok.get("sha256_pdfa")).isNotNull();
        assertThat((String) dok.get("volltext")).contains(text);
        assertThat(zeile("select bestaetigt from " + schema("urinet") + ".dokument where id = ?", id)
                .get("bestaetigt")).isNull();
    }

    private Map<String, Object> aufVerarbeitungWarten(String mandant, UUID id)
            throws SQLException, InterruptedException {
        long ende = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
        Map<String, Object> dokument;
        do {
            dokument = verarbeitung.dokument(mandant, id);
            Object status = dokument.get("status");
            if (!"NEU".equals(status) && !"VERARBEITUNG".equals(status)) {
                return dokument;
            }
            TimeUnit.MILLISECONDS.sleep(100);
        } while (System.nanoTime() < ende);
        throw new AssertionError("Verarbeitung von Dokument " + id + " nach 30 s nicht abgeschlossen, Status="
                + dokument.get("status"));
    }

    @Angenommen("im Postfach liegt eine HTML-Mail von «{}» mit dem Betreff «{}» und einem eingebetteten Logo")
    public void mailMitLogo(String von, String betreff) throws Exception {
        logo = Testdateien.png();
        zustellen(htmlMitLogo(von, betreff), neueId());
    }

    @Angenommen("im Postfach liegt eine zweite HTML-Mail von «{}» mit demselben eingebetteten Logo")
    public void zweiteHtmlMitLogo(String von) throws Exception {
        zustellen(htmlMitLogo(von, "Nachfrage"), neueId());
    }

    @Angenommen("im Postfach liegt eine Mail von «{}» mit dem Betreff «{}» und einem in den Text eingefügten Foto «{}» von {int} KiB")
    public void mitEingefuegtemFoto(String von, String betreff, String name, int kib) throws Exception {
        MimeMultipart inhalt = new MimeMultipart("mixed");
        MimeBodyPart text = new MimeBodyPart();
        text.setText("Quittung von heute.", "UTF-8");
        inhalt.addBodyPart(text);
        MimeBodyPart foto = new MimeBodyPart();
        foto.setDataHandler(new DataHandler(new ByteArrayDataSource(jpeg(kib * 1024), "image/jpeg")));
        foto.setFileName(name);
        foto.setDisposition(jakarta.mail.Part.INLINE);
        foto.setContentID("<" + UUID.randomUUID() + "@apple.example.invalid>");
        inhalt.addBodyPart(foto);
        MimeMessage nachricht = nachricht(von, betreff, null, "", List.of());
        nachricht.setContent(inhalt);
        zustellen(nachricht, neueId());
    }

    @Dann("das Dokument der Mail ist das Foto «{}» als «{}», nicht Korrespondenz")
    public void istFoto(String name, String mime) throws SQLException {
        UUID id = dokument("urinet");
        Map<String, Object> dok = zeile("select art, dateiname from " + schema("urinet") + ".dokument where id = ?", id);
        assertThat(dok.get("art")).isNull();
        assertThat(dok).containsEntry("dateiname", name);
        assertThat(zeile("select mime from " + schema("urinet") + ".dokument_datei where dokument_id = ? and nr = 1",
                id)).containsEntry("mime", mime);
    }

    @Angenommen("im Postfach liegt eine Mail von «{}» mit dem Betreff «{}» und einem abgeschnittenen PDF «{}»")
    public void mitDefektemPdf(String von, String betreff, String name) throws Exception {
        zustellen(nachricht(von, betreff, null, "Siehe Anhang.", List.of(new Teil(name, Testdateien.abgeschnitten(),
                "application/pdf"))), neueId());
    }

    @Angenommen("im Postfach liegt eine Mail von «{}» mit Steuerzeichen im Betreff und einer Message-ID aus {int} Zeichen")
    public void kopfMitSteuerzeichen(String von, int laenge) throws Exception {
        MimeMessage nachricht = nachricht(von, "Platzhalter", null, "Text", List.of());
        nachricht.setHeader("Subject", "=?UTF-8?Q?Rechnung=00X=07Y?=");
        String domain = "@example.invalid>";
        zustellen(nachricht, "<" + "x".repeat(laenge - domain.length() - 1) + domain);
    }

    @Angenommen("für «{word}» ist «{}» zusätzlich zugelassen")
    public void zusaetzlichZugelassen(String mandant, String adresse) {
        List<String> liste = new ArrayList<>(absender.get(mandant));
        liste.add(adresse);
        absender.put(mandant, liste);
        TestPostfach postfach = postfaecher.get(mandant);
        einrichten.einrichten(mandant, TestPostfach.HOST, TestPostfach.port(), postfach.login(), postfach.passwort(),
                liste);
    }

    @Angenommen("die Mail liegt wieder im Posteingang")
    public void wiederImPosteingang() {
        postfaecher.get("urinet").zustellen(letzteNachricht);
    }

    @Angenommen("der Object Storage nimmt keine Datei mehr an")
    public void ablageFaelltAus() {
        S3Stoerung.ab(0, S3Stoerung.Art.NETZ);
    }

    @Angenommen("der Object Storage fällt nach dem ersten erfolgreich abgelegten Anhang aus")
    public void ablageFaelltNachErstemAnhangAus() {
        eingangVersionenVorher = TestAblage.versionen("urinet", "eingang/");
        S3Stoerung.ab(1, S3Stoerung.Art.NETZ);
    }

    @Angenommen("der Object Storage ist wieder erreichbar")
    public void ablageWieder() {
        S3Stoerung.aus();
    }

    @Dann("hat der fehlgeschlagene Mail-Eingang keine Teilablage zurückgelassen")
    public void keineTeilablage() {
        assertThat(TestAblage.versionen("urinet", "eingang/"))
                .containsExactlyInAnyOrderElementsOf(eingangVersionenVorher);
    }

    @Dann("führt «mail_eingang» von «{word}» die Mail nicht, zur Mail gibt es kein Dokument, und sie liegt noch im Posteingang")
    public void nichtsEingetragen(String mandant) throws Exception {
        assertThat(wert("select count(*) from " + schema(mandant) + ".mail_eingang where message_id = ?",
                gespeichert(nachrichten.getLast()))).isZero();
        assertThat(emailDokumente(mandant)).isEqualTo(vorher.get(mandant));
        assertThat(postfaecher.get(mandant).ordner("INBOX")).containsExactly(nachrichten.getLast());
    }

    @Dann("«mail_eingang» von «{word}» führt die Mail als «{word}» mit diesem Dokument")
    public void eingangMitEinemDokument(String mandant, String status) throws SQLException {
        assertThat(status(mandant, nachrichten.getLast())).isEqualTo(status);
        assertThat(dokumentIds(mandant, nachrichten.getLast())).hasSize(1);
    }

    @Dann("«mail_eingang» von «{word}» führt die Mail unter dem Hash ihrer Message-ID als «{word}» mit bereinigtem Betreff")
    public void bereinigtGespeichert(String mandant, String status) throws SQLException {
        String id = gespeichert(nachrichten.getLast());
        assertThat(id).startsWith(MailKopf.PRAEFIX_HASH);
        Map<String, Object> zeile = zeile("select status, betreff from " + schema(mandant)
                + ".mail_eingang where message_id = ?", id);
        assertThat(zeile).containsEntry("status", status).containsEntry("betreff", "Rechnung X Y");
    }

    @Dann("das Log meldet keine Nachricht als nicht verarbeitet")
    public void keineNichtVerarbeitet() {
        assertThat(mailEintraege().stream().map(log::nachricht))
                .noneMatch(n -> n.startsWith("Mail-Eingang: Nachricht nicht verarbeitet"))
                .noneMatch(n -> n.startsWith("Mail-Eingang fehlgeschlagen"));
    }

    @Dann("das Log meldet zur Mail kein neues Dokument")
    public void logOhneNeuesDokument() {
        assertThat(mailEintraege().stream().map(log::nachricht))
                .anyMatch(n -> n.startsWith("Mail ohne neues Dokument: mandant=urinet"));
    }

    /** Synthetisches JPEG der Grösse {@code groesse}: Kopf, Kommentarsegmente mit Zufall, Ende. */
    private static byte[] jpeg(int groesse) {
        byte[] kopf = Arrays.copyOf(Testdateien.jpeg(), 20);
        java.io.ByteArrayOutputStream aus = new java.io.ByteArrayOutputStream();
        aus.writeBytes(kopf);
        java.util.Random zufall = new java.util.Random();
        while (aus.size() < groesse - 2) {
            int laenge = Math.min(60_000, Math.max(16, groesse - 2 - aus.size() - 4));
            byte[] daten = new byte[laenge];
            zufall.nextBytes(daten);
            aus.writeBytes(new byte[]{(byte) 0xFF, (byte) 0xFE, (byte) ((laenge + 2) >> 8), (byte) (laenge + 2)});
            aus.writeBytes(daten);
        }
        aus.writeBytes(new byte[]{(byte) 0xFF, (byte) 0xD9});
        return aus.toByteArray();
    }

    private MimeMessage htmlMitLogo(String von, String betreff) throws Exception {
        MimeMessage nachricht = new MimeMessage(Session.getInstance(new Properties()));
        nachricht.setFrom(new InternetAddress(von));
        nachricht.setRecipients(jakarta.mail.Message.RecipientType.TO, "archiv@example.invalid");
        nachricht.setSubject(betreff, "UTF-8");
        nachricht.setSentDate(new Date());
        MimeMultipart alternativ = new MimeMultipart("alternative");
        MimeBodyPart text = new MimeBodyPart();
        text.setText("Guten Tag, bitte um eine Offerte.", "UTF-8");
        MimeBodyPart html = new MimeBodyPart();
        html.setText("<p>Guten Tag, bitte um eine Offerte.</p><img src=\"cid:logo\">", "UTF-8", "html");
        alternativ.addBodyPart(text);
        alternativ.addBodyPart(html);
        MimeBodyPart huelle = new MimeBodyPart();
        huelle.setContent(alternativ);
        MimeBodyPart bild = new MimeBodyPart();
        bild.setDataHandler(new DataHandler(new ByteArrayDataSource(logo, "image/png")));
        bild.setFileName("image001.png");
        bild.setDisposition(jakarta.mail.Part.INLINE);
        bild.setContentID("<logo>");
        MimeMultipart related = new MimeMultipart("related");
        related.addBodyPart(huelle);
        related.addBodyPart(bild);
        nachricht.setContent(related);
        return nachricht;
    }

    private void postfachEinrichten(String mandant, boolean mitOrdnern) throws Exception {
        dokumenteMerken(mandant);
        TestPostfach postfach = TestPostfach.neu();
        if (mitOrdnern) {
            postfach.ordnerAnlegen("Archiviert");
            postfach.ordnerAnlegen("Quarantaene");
        }
        postfaecher.put(mandant, postfach);
        einrichten.einrichten(mandant, TestPostfach.HOST, TestPostfach.port(), postfach.login(), postfach.passwort(),
                absender.get(mandant));
        vorher.put(mandant, emailDokumente(mandant));
    }

    private void zustellen(MimeMessage nachricht, String messageId) throws Exception {
        zustellen(nachricht, messageId, true);
    }

    private void zustellen(MimeMessage nachricht, String messageId, boolean bestaetigt) throws Exception {
        zustellen(nachricht, messageId, bestaetigt
                ? new String[]{"mail-auth (synthetic receiver); dmarc=pass (aligned) "
                        + "reason=\"synthetic; marker\" header.from=example.invalid"}
                : new String[0]);
    }

    private void zustellen(MimeMessage nachricht, String messageId, String... authenticationResults) throws Exception {
        nachricht.saveChanges();
        nachricht.removeHeader("Authentication-Results");
        for (int i = 0; i < authenticationResults.length; i++) {
            if (i == 0) {
                nachricht.setHeader("Authentication-Results", authenticationResults[i]);
            } else {
                nachricht.addHeader("Authentication-Results", authenticationResults[i]);
            }
        }
        nachricht.setHeader("Message-ID", messageId);
        postfaecher.get("urinet").zustellen(nachricht);
        nachrichten.add(messageId);
        letzteNachricht = nachricht;
    }

    private void zustellenSammelpostfach(MimeMessage nachricht, String messageId, boolean bestaetigt)
            throws Exception {
        nachricht.saveChanges();
        nachricht.removeHeader("Authentication-Results");
        if (bestaetigt) {
            nachricht.setHeader("Authentication-Results",
                    "mail-auth (synthetic receiver); dmarc=pass header.from=example.invalid");
        }
        nachricht.setHeader("Message-ID", messageId);
        sammelpostfach.zustellen(nachricht);
        sammelpostfachMessageIds.add(messageId);
    }

    /** So, wie das Archiv die Message-ID in {@code mail_eingang} speichert. */
    private static String gespeichert(String messageId) {
        return MailKopf.messageId(messageId).orElseThrow();
    }

    private static String neueId() {
        return "<" + UUID.randomUUID() + "@test.example.invalid>";
    }

    private static MimeMessage nachricht(String von, String betreff, Date gesendet, String text, List<Teil> teile)
            throws Exception {
        MimeMessage nachricht = new MimeMessage(Session.getInstance(new Properties()));
        nachricht.setFrom(new InternetAddress(von));
        nachricht.setRecipients(jakarta.mail.Message.RecipientType.TO, "archiv@example.invalid");
        nachricht.setSubject(betreff, "UTF-8");
        nachricht.setSentDate(gesendet != null ? gesendet : new Date());
        if (teile.isEmpty()) {
            nachricht.setText(text, "UTF-8");
            return nachricht;
        }
        MimeMultipart inhalt = new MimeMultipart();
        MimeBodyPart textteil = new MimeBodyPart();
        textteil.setText(text, "UTF-8");
        inhalt.addBodyPart(textteil);
        for (Teil teil : teile) {
            MimeBodyPart anhang = new MimeBodyPart();
            anhang.setDataHandler(new DataHandler(new ByteArrayDataSource(teil.inhalt(), teil.mime())));
            anhang.setFileName(teil.name());
            anhang.setDisposition(jakarta.mail.Part.ATTACHMENT);
            inhalt.addBodyPart(anhang);
        }
        nachricht.setContent(inhalt);
        return nachricht;
    }

    private List<LogRecord> mailEintraege() {
        return log.eintraege().stream()
                .filter(e -> e.getLoggerName() != null && e.getLoggerName().startsWith("ch.urinet.archiv.integration"))
                .toList();
    }

    private UUID dokument(String mandant) throws SQLException {
        List<UUID> ids = dokumentIds(mandant, nachrichten.getLast());
        assertThat(ids).hasSize(1);
        return ids.getFirst();
    }

    private List<UUID> dokumentIds(String mandant, String messageId) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection(); PreparedStatement abfrage =
                verbindung.prepareStatement("select dokument_ids from " + schema(mandant)
                        + ".mail_eingang where message_id = ?")) {
            abfrage.setString(1, gespeichert(messageId));
            try (ResultSet zeile = abfrage.executeQuery()) {
                if (!zeile.next()) {
                    return List.of();
                }
                Array ids = zeile.getArray(1);
                return Arrays.asList((UUID[]) ids.getArray());
            }
        }
    }

    private String mailDiagnose(String mandant, String messageId) throws SQLException {
        String status = "kein Eintrag";
        String dokumente = "kein Eintrag";
        try (Connection verbindung = datenbank.get().getConnection(); PreparedStatement abfrage =
                verbindung.prepareStatement("select status, dokument_ids from " + schema(mandant)
                        + ".mail_eingang where message_id = ?")) {
            abfrage.setString(1, gespeichert(messageId));
            try (ResultSet zeile = abfrage.executeQuery()) {
                if (zeile.next()) {
                    status = zeile.getString(1);
                    Array ids = zeile.getArray(2);
                    dokumente = ids == null ? "null" : Arrays.asList((UUID[]) ids.getArray()).toString();
                }
            }
        }
        return "message_id=" + gespeichert(messageId) + ", status=" + status + ", dokument_ids=" + dokumente
                + ", dokumente_email=" + emailDokumente(mandant);
    }

    private String status(String mandant, String messageId) throws SQLException {
        return (String) zeile("select status from " + schema(mandant) + ".mail_eingang where message_id = ?",
                gespeichert(messageId)).get("status");
    }

    private Optional<String> statusOptional(String mandant, String messageId) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection(); PreparedStatement abfrage =
                verbindung.prepareStatement("select status from " + schema(mandant)
                        + ".mail_eingang where message_id = ?")) {
            abfrage.setString(1, gespeichert(messageId));
            try (ResultSet zeile = abfrage.executeQuery()) {
                return zeile.next() ? Optional.of(zeile.getString(1)) : Optional.empty();
            }
        }
    }

    private long emailDokumente(String mandant) throws SQLException {
        return wert("select count(*) from " + schema(mandant) + ".dokument where quelle = 'EMAIL'");
    }

    private void dokumenteMerken(String mandant) throws SQLException {
        if (!vorhandeneDokumente.containsKey(mandant)) {
            vorhandeneDokumente.put(mandant, emailDokumentIds(mandant));
        }
    }

    private Set<UUID> emailDokumentIds(String mandant) throws SQLException {
        Set<UUID> ids = new HashSet<>();
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select id from " + schema(mandant) + ".dokument where quelle = 'EMAIL'");
             ResultSet zeilen = abfrage.executeQuery()) {
            while (zeilen.next()) {
                ids.add(zeilen.getObject(1, UUID.class));
            }
        }
        return ids;
    }

    private long wert(String sql, Object... parameter) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(sql)) {
            for (int i = 0; i < parameter.length; i++) {
                abfrage.setObject(i + 1, parameter[i]);
            }
            try (ResultSet zeile = abfrage.executeQuery()) {
                assertThat(zeile.next()).isTrue();
                return zeile.getLong(1);
            }
        }
    }

    private Map<String, Object> zeile(String sql, Object parameter) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(sql)) {
            abfrage.setObject(1, parameter);
            try (ResultSet zeile = abfrage.executeQuery()) {
                assertThat(zeile.next()).isTrue();
                Map<String, Object> werte = new HashMap<>();
                for (int i = 1; i <= zeile.getMetaData().getColumnCount(); i++) {
                    werte.put(zeile.getMetaData().getColumnLabel(i), zeile.getObject(i));
                }
                return werte;
            }
        }
    }

    private void ausfuehren(String sql) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement befehl = verbindung.prepareStatement(sql)) {
            befehl.executeUpdate();
        }
    }

    private static String schema(String mandant) {
        return new MandantCode(mandant).schema();
    }

    private record Teil(String name, byte[] inhalt, String mime) {
    }
}
