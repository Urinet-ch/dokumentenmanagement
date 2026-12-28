package ch.urinet.archiv.verarbeitung.adapter.out.mail;

import ch.urinet.archiv.ablage.domain.Versionsseite;
import ch.urinet.archiv.gemeinsam.LogMitschnitt;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.PrueflaufRegister.Abweichung;
import ch.urinet.archiv.verarbeitung.domain.Befund;
import ch.urinet.archiv.verarbeitung.application.PrueflaufRegister.Art;
import ch.urinet.archiv.verarbeitung.application.PrueflaufRegister.Fortsetzung;
import ch.urinet.archiv.verarbeitung.application.PrueflaufRegister.Phase;
import ch.urinet.archiv.verarbeitung.application.PrueflaufRegister.Zaehler;
import io.quarkus.mailer.Mail;
import io.quarkus.mailer.Mailer;
import io.smallrye.config.SmallRyeConfigBuilder;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * Meldung zum abgebrochenen Prüflauf (Req 15.5): Lauf-ID, Teil, Phase, Marke, Zähler, die ersten Abweichungen und
 * Fehler-ID, sonst nichts (Req 16.7).
 */
class MailInhaberBenachrichtigungTest {

    private static final MandantCode MANDANT = new MandantCode("urinet");
    private static final UUID LAUF = UUID.fromString("5d0c8f3e-1a2b-4c3d-9e8f-7a6b5c4d3e2f");
    private static final UUID FEHLER = UUID.fromString("9f8e7d6c-5b4a-4321-8fed-cba987654321");
    private static final UUID DOKUMENT = UUID.fromString("0b6f0a52-6d1e-4f43-9a8e-3a2d5c0e7f11");
    private static final String SCHLUESSEL = "archiv/2026/" + DOKUMENT + "/1-original.pdf";
    private static final Fortsetzung STAND = new Fortsetzung(Phase.ARCHIV_VERSIONEN, Optional.empty(),
            Optional.of(new Versionsseite.Marke(SCHLUESSEL, "v7")));
    private static final Zaehler BISHER = new Zaehler(3, 0, 0, 1, 0, 2);
    private static final List<Abweichung> ERSTE = List.of(
            new Abweichung(Art.PRUEFSUMME, Optional.of(DOKUMENT), SCHLUESSEL, Optional.of("v1")));

    private final List<Mail> gesendet = new ArrayList<>();

    @Test
    void mailAbrufTextNenntBezeichnungDesLogeintrags() {
        assertThat(MailInhaberBenachrichtigung.mailAbrufText(MANDANT, 2))
                .contains("«Mail-Eingang»")
                .doesNotContain("«E-Mail-Eingang»");
    }

    @Test
    void apiTokenAlarmNenntNurDieVorgesehenenAngaben() {
        var details = new Befund.TokenDetails("abc123", "lesen",
                Optional.of(Instant.parse("2026-12-31T23:00:00Z")), "benutzer-synthetisch");
        var befund = new Befund(Befund.Quelle.APITOKEN, "ereignis-1", "TOKEN_AUSGESTELLT_GEAENDERT",
                Instant.parse("2026-12-24T08:00:00Z"), details);
        assertThat(MailInhaberBenachrichtigung.betreff(MANDANT, befund))
                .isEqualTo("UriNet Archiv: API-Token ausgestellt/geändert");
        assertThat(MailInhaberBenachrichtigung.text(MANDANT, befund)).isEqualTo("""
                Mandant: urinet
                Token-ID: abc123
                Scope: lesen
                Ablauf: 01.01.2027 00:00:00 MEZ
                Zeitpunkt: 24.12.2026 09:00:00 MEZ
                Ausstellende Benutzer-ID: benutzer-synthetisch

                Falls Sie dies nicht veranlasst haben, widerrufen Sie das Token in der Verwaltung und benachrichtigen Sie den Betreiber.
                """);
        assertThat(MailInhaberBenachrichtigung.text(MANDANT, befund))
                .doesNotContainPattern("(?i)\\bdu\\b");
    }

    @Test
    void apiTokenAlarmZeigtSommerzeitUndFehlendenAblauf() {
        var details = new Befund.TokenDetails("abc123", "import", Optional.empty(), "benutzer-synthetisch");
        var befund = new Befund(Befund.Quelle.APITOKEN, "ereignis-2", "TOKEN_AUSGESTELLT_GEAENDERT",
                Instant.parse("2026-07-24T08:00:00Z"), details);
        assertThat(MailInhaberBenachrichtigung.text(MANDANT, befund))
                .contains("Ablauf: ohne", "Zeitpunkt: 24.07.2026 10:00:00 MESZ", "widerrufen Sie das Token");
    }

    @Test
    void abrufhinweisEnthaeltNurTokenkennungUndZeitpunkt() {
        var details = new Befund.TokenDetails("abc123", "lesen", Optional.empty(), "benutzer-synthetisch");
        var befund = new Befund(Befund.Quelle.APITOKEN, "abc123-20261224",
                Befund.LESEABRUF_SCHWELLE_ERREICHT, Instant.parse("2026-12-24T08:00:00Z"), details);
        assertThat(MailInhaberBenachrichtigung.betreff(MANDANT, befund))
                .isEqualTo("UriNet Archiv: Lesezugriff prüfen");
        assertThat(MailInhaberBenachrichtigung.text(MANDANT, befund)).isEqualTo("""
                Mandant: urinet
                Token-ID: abc123
                Zeitpunkt: 24.12.2026 09:00:00 MEZ

                Für ein Lese-Token wurde ein hoher Umfang an Abrufen festgestellt. Prüfen Sie die Einträge im Zugriffsprotokoll. Falls der Vorgang nicht erwartet war, widerrufen Sie das Token.
                """);
    }

    @Test
    void fehlgeschlageneArchivierungNenntNaechstenSchrittUndFehlerId() {
        assertThat(MailInhaberBenachrichtigung.text(DOKUMENT, FEHLER)).isEqualTo(
                "Die Archivierung des Dokuments " + DOKUMENT + " ist gescheitert. Das Dokument steht im Eingangskorb "
                        + "mit Status ARCHIVIERUNG_FEHLER; die bestätigten Metadaten sind erhalten.\n\n"
                        + "Wählen Sie dort «Wiederholen». Bleibt der Fehler bestehen, suchen Sie im Log nach der "
                        + "Fehler-ID " + FEHLER + ".\n");
    }

    @Test
    void lokalerKlassifizierungsausfallAlarmEnthaeltKeineDokumentangaben() {
        var befund = new Befund(Befund.Quelle.LOKALE_KLASSIFIZIERUNG, "lokale-klassifizierung",
                Befund.LOKALER_VORSCHLAG_AUSSTEHEND);

        assertThat(MailInhaberBenachrichtigung.betreff(MANDANT, befund))
                .isEqualTo("UriNet Archiv: Lokale Klassifizierung seit 24 Stunden ohne Rückschreibung");
        assertThat(MailInhaberBenachrichtigung.text(MANDANT, befund)).isEqualTo("""
                Mandant: urinet
                Seit mindestens 24 Stunden wurde kein lokaler Klassifizierungsvorschlag zurückgeschrieben, obwohl \
                bereitgestellte Dokumente warten.

                Prüfen Sie die lokale Klassifizierung am Mac und die Verbindung zum Archiv.

                Zu diesem Befund kommt keine weitere Mail, bis er behoben ist.
                """).doesNotContain("dokument_id", "Dateiname", "Titel");
    }

    @Test
    void abbruchNenntNurIdsZaehlerUndAbweichungen() {
        assertThat(MailInhaberBenachrichtigung.abbruchBetreff(LAUF, BISHER))
                .isEqualTo("UriNet Archiv: Prüflauf " + LAUF + " abgebrochen, 2 Abweichungen bis dahin");
        assertThat(MailInhaberBenachrichtigung.abbruchText(LAUF, 4, STAND, BISHER, ERSTE, FEHLER)).isEqualTo("""
                Der monatliche Prüflauf %1$s ist nach mehreren Versuchen abgebrochen und wird in diesem Monat nicht \
                fortgesetzt; der nächste Monatslauf beginnt von vorn.

                Teil: 4
                Phase: ARCHIV_VERSIONEN
                Nach Dokument: -
                Marke: %2$s, Version v7

                Bis zum Abbruch festgehalten:
                Geprüfte Dateien: 3
                Geprüfte Versionen unter archiv/: 0
                Geprüfte Manifeste: 0
                Verlängerte Sperren: 1
                Abweichungen: 2

                - PRUEFSUMME Dokument %3$s, %2$s, Version v1
                - … weitere in der Tabelle prueflauf_abweichung (lauf_id %1$s)

                Ändern oder löschen Sie die betroffenen Dateien nicht, und klären Sie die Abweichungen.

                Prüfsummen und Sperren der Dateien unter archiv/ sind geprüft. Bis zum nächsten vollständigen Lauf \
                sind ab dieser Stelle die Versionen und Löschmarken unter archiv/ nicht geprüft, ebenso alle \
                Manifeste mit ihren Sperren und Löschmarken.
                Prüfen Sie den Object Storage und suchen Sie im Log nach der Fehler-ID %4$s und der Lauf-ID.
                """.formatted(LAUF, SCHLUESSEL, DOKUMENT, FEHLER));
    }

    /** Abweichungen aus dem Manifest-Vergleich (Req 15.5): Art, Dokument-ID, Schlüssel und Version, nie Prüfsummen. */
    @Test
    void berichtMitManifestAbweichungenNenntNurIds() {
        Zaehler zaehler = new Zaehler(2, 1, 1, 0, 0, 2);
        String text = MailInhaberBenachrichtigung.prueflaufText(LAUF, zaehler, List.of(
                new Abweichung(Art.MANIFEST_EINTRAG_FEHLT, Optional.of(DOKUMENT), SCHLUESSEL, Optional.of("v1")),
                new Abweichung(Art.MANIFEST_PRUEFSUMME, Optional.of(DOKUMENT), SCHLUESSEL, Optional.of("v1"))));

        assertThat(text).isEqualTo("""
                Der Prüflauf %1$s hat Abweichungen festgestellt.

                Geprüfte Dateien: 2
                Geprüfte Versionen unter archiv/: 1
                Geprüfte Manifeste: 1
                Verlängerte Sperren: 0
                Abweichungen: 2

                - MANIFEST_EINTRAG_FEHLT Dokument %3$s, %2$s, Version v1
                - MANIFEST_PRUEFSUMME Dokument %3$s, %2$s, Version v1

                Ändern oder löschen Sie die betroffenen Dateien nicht, und klären Sie die Abweichungen. Details \
                finden Sie im Log unter der Lauf-ID.
                """.formatted(LAUF, SCHLUESSEL, DOKUMENT));
        assertThat(text).doesNotContainPattern("[0-9a-f]{64}");
        assertThat(MailInhaberBenachrichtigung.prueflaufBetreff(LAUF, zaehler))
                .isEqualTo("UriNet Archiv: Prüflauf " + LAUF + " mit 2 Abweichungen");
    }

    @Test
    void abbruchOhneAbweichungenNenntKeineUndBittetNichtUmKlaerung() {
        Fortsetzung stand = new Fortsetzung(Phase.DATEIEN, Optional.of(DOKUMENT), Optional.empty());
        String text = MailInhaberBenachrichtigung.abbruchText(LAUF, 1, stand, Zaehler.NULL, List.of(), FEHLER);

        assertThat(MailInhaberBenachrichtigung.abbruchBetreff(LAUF, Zaehler.NULL))
                .isEqualTo("UriNet Archiv: Prüflauf " + LAUF + " abgebrochen");
        assertThat(text).contains("Nach Dokument: " + DOKUMENT,
                "Abweichungen: 0\n\n" + MailInhaberBenachrichtigung.nichtGeprueft(Phase.DATEIEN) + "\n")
                .doesNotContain("\n- ", "klären");
    }

    @Test
    void nichtGeprueftJePhase() {
        assertThat(MailInhaberBenachrichtigung.nichtGeprueft(Phase.DATEIEN))
                .startsWith("Bis zum nächsten vollständigen Lauf sind ab dieser Stelle Prüfsummen und Sperren");
        assertThat(MailInhaberBenachrichtigung.nichtGeprueft(Phase.ARCHIV_VERSIONEN))
                .startsWith("Prüfsummen und Sperren der Dateien unter archiv/ sind geprüft.");
        assertThat(MailInhaberBenachrichtigung.nichtGeprueft(Phase.MANIFEST_VERSIONEN))
                .contains("die Versionen unter archiv/ sind geprüft",
                        "Manifeste mit ihren Sperren und Löschmarken nicht");
    }

    @Test
    void abbruchGehtAnDenKonfiguriertenEmpfaenger() {
        benachrichtigung("inhaber@example.ch", mails -> gesendet.addAll(List.of(mails)))
                .prueflaufAbgebrochen(MANDANT, LAUF, 4, STAND, BISHER, ERSTE, FEHLER);

        assertThat(gesendet).singleElement().satisfies(mail -> {
            assertThat(mail.getTo()).containsExactly("inhaber@example.ch");
            assertThat(mail.getSubject()).isEqualTo(MailInhaberBenachrichtigung.abbruchBetreff(LAUF, BISHER));
            assertThat(mail.getText())
                    .isEqualTo(MailInhaberBenachrichtigung.abbruchText(LAUF, 4, STAND, BISHER, ERSTE, FEHLER));
        });
    }

    @Test
    void sammelpostfachStoerungenNutzenDieBestehendeMandantenAlarmroute() {
        MandantCode betrieb = new MandantCode("vhf-gsk");
        SmallRyeConfigBuilder config = new SmallRyeConfigBuilder()
                .withDefaultValue(MailInhaberBenachrichtigung.EMPFAENGER + MANDANT.wert(), "anderer@example.invalid")
                .withDefaultValue(MailInhaberBenachrichtigung.EMPFAENGER + betrieb.wert(), "inhaber@example.invalid");
        MailInhaberBenachrichtigung benachrichtigung = new MailInhaberBenachrichtigung(
                mails -> gesendet.addAll(List.of(mails)), config.build(), betrieb.wert());

        assertThat(benachrichtigung.sammelpostfachGestoert(6)).isTrue();
        assertThat(benachrichtigung.sammelpostfachNachrichtenGestoert(6)).isTrue();

        assertThat(gesendet).hasSize(2).allSatisfy(mail -> {
            assertThat(mail.getTo()).containsExactly("inhaber@example.invalid");
            assertThat(mail.getSubject()).contains("Sammelpostfach");
            assertThat(mail.getText()).contains("Sammelpostfach")
                    .doesNotContain("example.invalid", "Betreff", "Host", "Benutzer", "Absender");
        });
    }

    @Test
    void quarantaneAlarmNenntNurMandantMengeUndSchwelle() {
        var benachrichtigung = benachrichtigung("inhaber@example.invalid", mails -> gesendet.addAll(List.of(mails)));

        assertThat(benachrichtigung.mailQuarantaeneRate(MANDANT, 5, 8, 50)).isTrue();

        assertThat(gesendet).singleElement().satisfies(mail -> {
            assertThat(mail.getSubject()).isEqualTo("UriNet Archiv: Quarantäne-Rate erreicht");
            assertThat(mail.getText()).contains("Mandant: urinet", "5 von 8", "Schwelle: 50 %")
                    .doesNotContain("@", "://");
        });
    }

    @Test
    void sammelpostfachOhneEmpfaengerWirdNurProtokolliert() {
        MailInhaberBenachrichtigung benachrichtigung =
                benachrichtigung(null, mails -> gesendet.addAll(List.of(mails)));

        assertThat(benachrichtigung.sammelpostfachGestoert(6)).isFalse();
        assertThat(benachrichtigung.sammelpostfachNachrichtenGestoert(6)).isFalse();
        assertThat(gesendet).isEmpty();
    }

    @Test
    void ohneEmpfaengerKeineMailUndEinFehlerBeimVersandBrichtNichtAb() {
        benachrichtigung(null, mails -> gesendet.addAll(List.of(mails)))
                .prueflaufAbgebrochen(MANDANT, LAUF, 4, STAND, BISHER, ERSTE, FEHLER);
        assertThat(gesendet).isEmpty();

        MailInhaberBenachrichtigung scheitert = benachrichtigung("inhaber@example.ch", mails -> {
            throw new IllegalStateException("SMTP nicht erreichbar");
        });
        assertThatCode(() -> scheitert.prueflaufAbgebrochen(MANDANT, LAUF, 4, STAND, BISHER, ERSTE, FEHLER))
                .doesNotThrowAnyException();
    }

    @Test
    void berichtBeiVersandfehlerProtokolliertDieLaufIdUndWiederholtNicht() {
        List<Mail> versuche = new ArrayList<>();
        MailInhaberBenachrichtigung benachrichtigung = benachrichtigung("inhaber@example.invalid", mails -> {
            versuche.addAll(List.of(mails));
            throw new IllegalStateException("synthetischer Fehler");
        });

        try (LogMitschnitt log = LogMitschnitt.starten()) {
            assertThatCode(() -> benachrichtigung.prueflaufAbweichungen(MANDANT, LAUF, BISHER, ERSTE))
                    .doesNotThrowAnyException();
            assertThat(versuche).hasSize(1);
            assertThat(log.eintraege())
                    .filteredOn(e -> MailInhaberBenachrichtigung.class.getName().equals(e.getLoggerName()))
                    .singleElement().satisfies(e -> assertThat(log.nachricht(e)).isEqualTo(
                            "Benachrichtigung zum Prüflauf " + LAUF + " nicht versandt ("
                                    + IllegalStateException.class.getName() + ")"));
            assertThat(log.volltext()).doesNotContain("synthetischer Fehler");
        }
    }

    private static MailInhaberBenachrichtigung benachrichtigung(String empfaenger, Mailer mailer) {
        SmallRyeConfigBuilder config = new SmallRyeConfigBuilder();
        if (empfaenger != null) {
            config.withDefaultValue(MailInhaberBenachrichtigung.EMPFAENGER + MANDANT.wert(), empfaenger);
        }
        return new MailInhaberBenachrichtigung(mailer, config.build(), MANDANT.wert());
    }

    @Test
    void dokumentMailNenntKeinenFestenStundenWertSondernDieEinstellung() {
        String text = MailInhaberBenachrichtigung.text(MANDANT,
                new Befund(Befund.Quelle.DOKUMENT, UUID.randomUUID().toString(), "VERARBEITUNG"));

        assertThat(text).doesNotContain("Standard 1 Stunde").contains("archiv.ueberwachung.grenze");
    }

    @Test
    void sftpKontingentalarmHatNeutralenBetreffUndMailtext() {
        Befund befund = new Befund(Befund.Quelle.SCAN, UUID.randomUUID().toString(),
                Befund.SFTP_SITZUNGSKONTINGENT_ERREICHT, Instant.parse("2026-12-26T07:00:00Z"));

        assertThat(MailInhaberBenachrichtigung.betreff(MANDANT, befund))
                .isEqualTo("UriNet Archiv: SFTP-Sitzungskontingent erreicht");
        assertThat(MailInhaberBenachrichtigung.text(MANDANT, befund))
                .contains("SFTP-Sitzungskontingent wurde erreicht", "Scan-Eingang")
                .doesNotContain(befund.gegenstand(), "adresse", "pfad", "Quelle");
    }

    @Test
    void offenerStapelAbschlussNenntStapelUndEingangOhneDokumentText() {
        String stapel = UUID.randomUUID().toString();
        Befund befund = new Befund(Befund.Quelle.DOKUMENT, stapel, Befund.STAPEL_ABSCHLUSS_OFFEN);

        assertThat(MailInhaberBenachrichtigung.betreff(MANDANT, befund)).contains("Stapel " + stapel, "nicht abgeschlossen");
        assertThat(MailInhaberBenachrichtigung.text(MANDANT, befund)).contains("Stapels " + stapel, "eingang/",
                "archiv.ueberwachung.grenze", "STAPEL_ABSCHLUSS").doesNotContain("Eingangskorb");
    }

    @Test
    void ungueltigerStapelEntscheidNenntDieNichtNachgefuehrteSperre() {
        String stapel = UUID.randomUUID().toString();
        Befund befund = new Befund(Befund.Quelle.DOKUMENT, stapel, Befund.STAPEL_ENTSCHEID_UNGUELTIG);

        assertThat(MailInhaberBenachrichtigung.betreff(MANDANT, befund)).contains(stapel, "ungültig");
        assertThat(MailInhaberBenachrichtigung.text(MANDANT, befund))
                .contains(stapel, "Stapelsperre wurde nicht nachgeführt", "Betreiber")
                .doesNotContain("keine weitere Mail");
    }

    @Test
    void fehlgeschlageneDublettenpruefungMeldetWiederholungUndSperre() {
        var post = benachrichtigung("inhaber@example.ch", mails -> gesendet.addAll(List.of(mails)));
        assertThat(post.dublettenPruefungFehlgeschlagen(MANDANT, DOKUMENT, false)).isTrue();
        assertThat(gesendet).singleElement().satisfies(mail -> {
            assertThat(mail.getSubject()).contains("Dublettenprüfung", DOKUMENT.toString(), "fehlgeschlagen");
            assertThat(mail.getText()).contains(DOKUMENT.toString(), "erneut eingereiht", "Bestätigung gesperrt")
                    .doesNotContain("keine weitere Mail", "Wiederholen» wählen");
        });
    }

    @Test
    void letzteAutomatischeRundeWeistAufBleibendeSperreHin() {
        var post = benachrichtigung("inhaber@example.ch", mails -> gesendet.addAll(List.of(mails)));

        assertThat(post.dublettenPruefungFehlgeschlagen(MANDANT, DOKUMENT, true)).isTrue();

        assertThat(gesendet).singleElement().satisfies(mail -> assertThat(mail.getText())
                .contains("letzte automatische Runde wurde eingereiht", "bleibt das Dokument gesperrt",
                        "Benachrichtigen Sie den Betreiber"));
    }

    @Test
    @Tag("req-16.5")
    @Tag("req-16.7")
    void sicherungsalarmNenntNurMandantSicherungscodeUndBefund() {
        var befund = new Befund(Befund.Quelle.SICHERUNG, "db", "ZU_ALT");
        var benachrichtigung = benachrichtigung("inhaber@example.ch", mails -> gesendet.addAll(List.of(mails)));

        assertThat(benachrichtigung.alarm(MANDANT, befund)).isTrue();
        assertThat(gesendet).singleElement().satisfies(mail -> {
            assertThat(mail.getSubject()).isEqualTo("UriNet Archiv: Sicherung db ZU_ALT");
            assertThat(mail.getText()).contains("Mandant: urinet", "Sicherung db", "Befund ZU_ALT")
                    .doesNotContain("@", "://", "Dokument");
        });
    }

    @Test
    void chatBudgetAlarmNenntSchwelleMonatUndMandant() {
        var befund = new Befund(Befund.Quelle.CHAT_BUDGET, "vhf-gsk", "CHAT_BUDGET_80_202612");

        assertThat(MailInhaberBenachrichtigung.betreff(MANDANT, befund))
                .isEqualTo("UriNet Archiv: Budget des öffentlichen Chats");
        assertThat(MailInhaberBenachrichtigung.text(MANDANT, befund))
                .contains("Mandant: urinet", "Mandanten vhf-gsk", "Monat 12.2026", "Schwelle 80 %")
                .doesNotContain("keine weitere Mail");
    }

    @Test
    void chatTagesbudgetAlarmNenntDatumUndMandant() {
        var befund = new Befund(Befund.Quelle.CHAT_BUDGET, "vhf-gsk", "CHAT_BUDGET_TAG_20261227");

        assertThat(MailInhaberBenachrichtigung.betreff(MANDANT, befund))
                .isEqualTo("UriNet Archiv: Budget des öffentlichen Chats");
        assertThat(MailInhaberBenachrichtigung.text(MANDANT, befund))
                .contains("Mandant: urinet", "Mandanten vhf-gsk", "27.12.2026", "Tageskontingent")
                .doesNotContain("keine weitere Mail");
    }

    @Test
    @Tag("req-6.7")
    void zugangsaenderungLoestAlarmMitEreignisUndZeitpunktAus() {
        Befund befund = new Befund(Befund.Quelle.ZUGANG, "global", Befund.ZUGANG_GEAENDERT,
                Instant.parse("2026-12-24T08:00:00Z"));
        var benachrichtigung = benachrichtigung("inhaber@example.ch", mails -> gesendet.addAll(List.of(mails)));

        assertThat(benachrichtigung.alarm(MANDANT, befund)).isTrue();

        assertThat(gesendet).singleElement().satisfies(mail -> {
            assertThat(mail.getSubject()).isEqualTo("UriNet Archiv: Zugangseinstellung geändert");
            assertThat(mail.getText()).contains("Aktion: ZUGANG_GEAENDERT", "Zeitpunkt: 2026-12-24T08:00:00Z")
                    .doesNotContain("@", "://");
        });
    }

    @Test
    @Tag("req-10.3")
    void notausLoestAlarmMitEreignisUndZeitpunktAus() {
        Befund befund = new Befund(Befund.Quelle.ZUGANG, "global", Befund.ZUGANG_NOTFALL,
                Instant.parse("2026-12-24T08:00:00Z"));
        var benachrichtigung = benachrichtigung("inhaber@example.ch", mails -> gesendet.addAll(List.of(mails)));

        assertThat(benachrichtigung.alarm(MANDANT, befund)).isTrue();

        assertThat(gesendet).singleElement().satisfies(mail -> {
            assertThat(mail.getSubject()).isEqualTo("UriNet Archiv: Notfallzugang gesetzt");
            assertThat(mail.getText()).contains("Aktion: ZUGANG_NOTFALL", "Zeitpunkt: 2026-12-24T08:00:00Z");
        });
    }

    @Test
    @Tag("req-10.1")
    void landsperreNotfallWirdInDerAlarmmailRichtigBenannt() {
        Befund befund = new Befund(Befund.Quelle.ZUGANG, "landsperre", Befund.ZUGANG_NOTFALL,
                Instant.parse("2026-12-24T08:00:00Z"));
        var benachrichtigung = benachrichtigung("inhaber@example.ch", mails -> gesendet.addAll(List.of(mails)));

        assertThat(benachrichtigung.alarm(MANDANT, befund)).isTrue();
        assertThat(gesendet).singleElement().satisfies(mail -> assertThat(mail.getText())
                .contains("ZUGANG_NOTFALL", "Länder-Sperre")
                .doesNotContain("Zugangsschalter ist übersteuert"));
    }

    @Test
    void sicherungsalarmGehtAnDenEmpfaengerDesJeweiligenMandanten() {
        MandantCode privat = new MandantCode("fabian-aschwanden");
        SmallRyeConfigBuilder config = new SmallRyeConfigBuilder()
                .withDefaultValue(MailInhaberBenachrichtigung.EMPFAENGER + MANDANT.wert(), "urinet@example.invalid")
                .withDefaultValue(MailInhaberBenachrichtigung.EMPFAENGER + privat.wert(), "privat@example.invalid");
        var benachrichtigung = new MailInhaberBenachrichtigung(mails -> gesendet.addAll(List.of(mails)),
                config.build(), MANDANT.wert());
        var befund = new Befund(Befund.Quelle.SICHERUNG, "db", "ZU_ALT");

        assertThat(benachrichtigung.alarm(MANDANT, befund)).isTrue();
        assertThat(benachrichtigung.alarm(privat, befund)).isTrue();

        assertThat(gesendet).extracting(Mail::getTo)
                .containsExactly(List.of("urinet@example.invalid"), List.of("privat@example.invalid"));

        assertThat(benachrichtigung("urinet@example.invalid", mails -> gesendet.addAll(List.of(mails)))
                .alarm(privat, befund)).isFalse();
        assertThat(gesendet).hasSize(2);
    }

    @Test
    void abgleichalarmNenntZeitArtUndKennungOhnePersonenangaben() {
        var befund = new Befund(Befund.Quelle.ABGLEICH, DOKUMENT.toString(), "MEHRERE_ROLLEN",
                Instant.parse("2026-11-22T22:00:00Z"));
        var benachrichtigung = benachrichtigung("inhaber@example.ch", mails -> gesendet.addAll(List.of(mails)));

        assertThat(benachrichtigung.alarm(MANDANT, befund)).isTrue();
        assertThat(gesendet).singleElement().satisfies(mail -> {
            assertThat(mail.getSubject()).isEqualTo("UriNet Archiv: Abweichung in der Benutzerverwaltung");
            assertThat(mail.getText()).contains("Aktion: BENUTZER_ABWEICHUNG", "Anzahl: 1",
                    "Zeit: 2026-11-22T22:00:00Z", "Kennung: " + DOKUMENT, "MEHRERE_ROLLEN");
            assertThat(mail.getText()).doesNotContain("@", "://");
        });
    }

    @Test
    void neuerPasskeyNenntBenutzerKennungUndZeitOhneGeraetedaten() {
        Befund befund = new Befund(Befund.Quelle.PASSKEY, "1b2c3d4e-0000-4000-8000-000000000001-0123456789ab",
                Befund.PASSKEY_EINGERICHTET, Instant.parse("2026-12-23T08:00:00Z"));
        assertThat(MailInhaberBenachrichtigung.betreff(MANDANT, befund)).isEqualTo("UriNet Archiv: Neuer Passkey eingerichtet");
        assertThat(MailInhaberBenachrichtigung.text(MANDANT, befund))
                .contains("Aktion: PASSKEY_EINGERICHTET", "Benutzer: 1b2c3d4e-0000-4000-8000-000000000001\n",
                        "Passkey: 1b2c3d4e-0000-4000-8000-000000000001-0123456789ab", "2026-12-23T08:00:00Z",
                        "entfernen Sie in der Verwaltung")
                .doesNotContain("keine weitere Mail");
    }

}
