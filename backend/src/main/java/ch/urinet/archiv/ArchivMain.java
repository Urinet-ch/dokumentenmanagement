package ch.urinet.archiv;

import ch.urinet.archiv.benutzer.adapter.in.kommando.InhaberEinladenKommando;
import ch.urinet.archiv.benutzer.adapter.in.kommando.BestehendenInhaberKommando;
import ch.urinet.archiv.benutzer.adapter.in.kommando.BenutzerAbgleichenKommando;
import ch.urinet.archiv.benutzer.adapter.in.kommando.BenutzerMandantSperrenKommando;
import ch.urinet.archiv.benutzer.adapter.in.kommando.VerwaltungVorgangKommando;
import ch.urinet.archiv.gemeinsam.domain.Ursachen;
import ch.urinet.archiv.integration.adapter.in.kommando.AlteLinksKommando;
import ch.urinet.archiv.integration.adapter.in.kommando.MailKommando;
import ch.urinet.archiv.integration.adapter.in.kommando.MailPasswortEingabe;
import ch.urinet.archiv.konfiguration.adapter.in.kommando.KonfigurationKommando;
import ch.urinet.archiv.ki.adapter.in.kommando.KiProbelaufKommando;
import ch.urinet.archiv.mandant.adapter.in.kommando.MandantKommando;
import ch.urinet.archiv.mandant.adapter.in.kommando.MandantPruefenKommando;
import ch.urinet.archiv.protokoll.adapter.in.kommando.ManifestKommando;
import ch.urinet.archiv.protokoll.adapter.in.kommando.ManifestWiederherstellenKommando;
import ch.urinet.archiv.sicherheit.adapter.in.kommando.DatenschluesselKommando;
import ch.urinet.archiv.sicherheit.adapter.in.kommando.TokenKommando;
import ch.urinet.archiv.sicherheit.adapter.in.kommando.WebseitenSchluesselKommando;
import ch.urinet.archiv.sicherheit.adapter.in.start.SecretPruefung;
import ch.urinet.archiv.sicherung.adapter.in.kommando.SicherungKommando;
import ch.urinet.archiv.sicherung.adapter.in.kommando.SicherungsregisterAbgleichKommando;
import ch.urinet.archiv.sicherung.adapter.in.kommando.RestoreProbeKommando;
import ch.urinet.archiv.sicherung.adapter.in.kommando.RestoreAnmeldungKommando;
import ch.urinet.archiv.sicherung.adapter.in.kommando.SperrpruefungKommando;
import ch.urinet.archiv.verarbeitung.adapter.in.kommando.EmbeddingKommando;
import ch.urinet.archiv.verarbeitung.adapter.in.kommando.VorschlagKommando;
import ch.urinet.archiv.verarbeitung.adapter.in.kommando.KlassifizierungKommando;
import ch.urinet.archiv.verarbeitung.adapter.in.kommando.PrueflaufKommando;
import ch.urinet.archiv.verarbeitung.adapter.in.kommando.AlarmTestKommando;
import ch.urinet.archiv.verarbeitung.adapter.in.kommando.QrEmpfaengerNachberechnenKommando;
import ch.urinet.archiv.dokument.adapter.in.kommando.VolltextNfcKommando;
import ch.urinet.archiv.wissen.adapter.in.kommando.WissenFreischaltungKommando;
import io.quarkus.runtime.ApplicationLifecycleManager;
import io.quarkus.runtime.Quarkus;
import io.quarkus.runtime.QuarkusApplication;
import io.quarkus.runtime.annotations.QuarkusMain;
import io.smallrye.config.ConfigValidationException;
import jakarta.inject.Inject;
import liquibase.Scope;
import liquibase.ui.LoggerUIService;

import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiConsumer;

/**
 * Ohne Argumente läuft der Dienst; mit Argumenten ein Admin-Kommando wie {@code archiv mandant anlegen urinet},
 * {@code archiv token erstellen urinet Rechnungsgenerator generator} oder
 * {@code archiv alte-links importieren links.csv --mandant urinet} oder
 * {@code archiv embedding nachberechnen urinet} oder {@code archiv mandant wissen urinet ein}.
 * Exit-Codes des Kommandos: 0 ok, 1 fachlicher Fehler, 2 falscher Aufruf (geprüft, bevor Quarkus startet),
 * 3 technischer Fehler, auch wenn schon der Start der Anwendung scheitert (z. B. falscher Zugang für {@code archiv_owner}),
 * 4 nur bei {@code mandant abbauen}: Abbau unvollständig (gesperrte Objekte, Schema oder Bucket bleiben; erneut aufrufen).
 */
@QuarkusMain
public class ArchivMain implements QuarkusApplication {

    static {
        System.setProperty("liquibase.analytics.enabled", "false");
    }

    /**
     * Kommandos laufen neben dem Dienst im selben Container: kein HTTP-Server, kein OIDC, keine Rollen-Funktion. Logs
     * gehen auf stderr, damit {@code archiv token erstellen … > token} nur das Token in die Datei schreibt; die
     * Zusammenfassung jeder Liquibase-Migration (public und Mandanten) nur ins Log, nicht in den Ausgabestrom.
     */
    public static final Map<String, String> KOMMANDO = Map.of(
            "archiv.rolle", "kommando",
            "quarkus.http.host-enabled", "false",
            "quarkus.oidc.tenant-enabled", "false",
            "quarkus.log.console.stderr", "true",
            "liquibase.command.showSummaryOutput", "log");
    /** Einmaliger Lauf für öffentliche und bestehende Mandanten-Schemas, ohne Zugang zum Objektspeicher. */
    public static final Map<String, String> MIGRATION = Map.of(
            "archiv.rolle", "migration",
            "quarkus.http.host-enabled", "false",
            "quarkus.oidc.tenant-enabled", "false",
            "quarkus.s3.aws.credentials.type", "anonymous",
            "quarkus.log.console.stderr", "true",
            "liquibase.command.showSummaryOutput", "log");

    /**
     * {@code archiv manifest pruefen … --ohne-datenbank} (Req 15.12): Das Prüfwerkzeug braucht nur Ablage und öffentlichen
     * Schlüssel. Ohne Datasource entfallen Migration (Liquibase) und Hibernate, die Pflicht zur Adresse der Datenbank
     * ({@code DatenbankAdressePruefung}) gilt dann nicht.
     */
    public static final Map<String, String> OHNE_DATENBANK = Map.of(
            "quarkus.datasource.active", "false",
            "quarkus.hibernate-orm.active", "false",
            "quarkus.liquibase.migrate-at-start", "false",
            "archiv.db.url-pflicht", "false");
    /** Der Registerabgleich verarbeitet nur lokale Prüfnachweise, ohne Datenbank, Scheduler oder Ablagezugang. */
    public static final Map<String, String> ISOLIERTER_REGISTERABGLEICH = Map.of(
            "quarkus.datasource.active", "false",
            "quarkus.hibernate-orm.active", "false",
            "quarkus.liquibase.migrate-at-start", "false",
            "quarkus.scheduler.enabled", "false",
            "quarkus.s3.aws.credentials.type", "anonymous",
            "archiv.db.url-pflicht", "false",
            "archiv.kommando.nur-lesen", "true",
            "archiv.sicherung.registerabgleich.isoliert", "true");

    static final int FACHLICHER_FEHLER = 1;
    static final int FALSCHER_AUFRUF = 2;
    static final int TECHNISCHER_FEHLER = 3;

    /** stdout gehört im Kommando-Modus nur dem Ergebnis des Kommandos. */
    private static PrintStream ergebnis = System.out;

    @Inject
    MandantKommando mandant;

    @Inject
    MandantPruefenKommando mandantPruefen;

    @Inject
    InhaberEinladenKommando inhaberEinladen;

    @Inject
    BenutzerAbgleichenKommando benutzerAbgleichen;

    @Inject
    BestehendenInhaberKommando bestehendenInhaber;

    @Inject
    BenutzerMandantSperrenKommando benutzerMandantSperren;

    @Inject
    VerwaltungVorgangKommando verwaltungVorgang;

    @Inject
    KonfigurationKommando konfiguration;

    @Inject
    KiProbelaufKommando kiProbelauf;

    @Inject
    TokenKommando token;

    @Inject
    DatenschluesselKommando datenschluessel;

    @Inject
    WebseitenSchluesselKommando webseitenSchluessel;

    @Inject
    ManifestKommando manifest;

    @Inject
    ManifestWiederherstellenKommando manifestWiederherstellen;

    @Inject
    SicherungKommando sicherung;

    @Inject
    SicherungsregisterAbgleichKommando sicherungsregisterAbgleich;

    @Inject
    RestoreProbeKommando restoreProbe;

    @Inject
    RestoreAnmeldungKommando restoreAnmeldung;

    @Inject
    SperrpruefungKommando sperrpruefung;

    @Inject
    PrueflaufKommando probePrueflauf;

    @Inject
    AlarmTestKommando alarmTest;

    @Inject
    MailKommando mail;

    @Inject
    AlteLinksKommando alteLinks;

    @Inject
    EmbeddingKommando embedding;

    @Inject
    VorschlagKommando vorschlag;

    @Inject
    KlassifizierungKommando klassifizierung;

    @Inject
    QrEmpfaengerNachberechnenKommando qrEmpfaengerNachberechnen;

    @Inject
    VolltextNfcKommando volltextNfc;

    @Inject
    WissenFreischaltungKommando wissen;

    public static void main(String... argumente) {
        if (argumente.length == 0) {
            // auch im Dienst geht die Liquibase-Ausgabe der public-Migration ins Log statt roh auf stdout
            liquibaseInsLog();
            Quarkus.run(ArchivMain.class, argumente);
            return;
        }
        // in prod System.exit, in @QuarkusMainTest der Ergebnis-Handler des Tests
        BiConsumer<Integer, Throwable> beenden = ApplicationLifecycleManager.getDefaultExitCodeHandler();
        Optional<String> fehler = aufrufPruefen(argumente);
        if (fehler.isPresent()) {
            System.err.println(fehler.get());
            beenden.accept(FALSCHER_AUFRUF, null);
            return;
        }
        if (argumente[0].equals("mail") && (argumente[1].equals("einrichten")
                || argumente[1].equals("sammelpostfach") && argumente[2].equals("einrichten"))) {
            int code = mailPasswortVorabLesen(System.in);
            if (code != 0) {
                beenden.accept(code, null);
                return;
            }
        }
        (argumente[0].equals("datenbank") ? MIGRATION : KOMMANDO).forEach(System::setProperty);
        eigentuemerZugangSetzen(argumente);
        Map<String, String> vorher = new HashMap<>();
        if (argumente[0].equals("sicherung") && argumente.length > 1
                && argumente[1].equals("register-abgleichen")) {
            ISOLIERTER_REGISTERABGLEICH.forEach((name, wert) -> {
                vorher.put(name, System.getProperty(name));
                System.setProperty(name, wert);
            });
        }
        if (argumente[0].equals("alarm") || argumente[0].equals("mandant") && argumente[1].equals("pruefen")) {
            Map.of("quarkus.liquibase.migrate-at-start", "false",
                    "quarkus.scheduler.enabled", "false",
                    "archiv.kommando.nur-lesen", "true",
                    "archiv.mail.anmeldepruefung-aktiv", "false").forEach((name, wert) -> {
                        vorher.put(name, System.getProperty(name));
                        System.setProperty(name, wert);
                    });
        }
        // Sicherung und Restore laufen mit dem Zugang der Anwendung: ohne Eigentümer-Secret und ohne Migration.
        if (argumente[0].equals("restore") || argumente[0].equals("sicherung")) {
            System.setProperty("quarkus.liquibase.migrate-at-start", "false");
        }
        if (argumente[0].equals("manifest") && List.of(argumente).contains(ManifestKommando.OHNE_DATENBANK)) {
            OHNE_DATENBANK.forEach(System::setProperty);
        }
        String liquibaseScope = liquibaseInsLog();
        // Zweite Sicherung: Was eine Bibliothek trotzdem auf System.out schreibt, geht auf stderr, nicht ins Ergebnis.
        ergebnis = System.out;
        System.setOut(System.err);
        Quarkus.run(ArchivMain.class, (code, ursache) -> {
            System.setOut(ergebnis);
            liquibaseScopeVerlassen(liquibaseScope);
            vorher.forEach((name, wert) -> {
                if (wert == null) {
                    System.clearProperty(name);
                } else {
                    System.setProperty(name, wert);
                }
            });
            if (ursache != null) {
                // mit eigenem Handler meldet Quarkus den Startfehler nicht selbst; kein Stacktrace
                System.err.println(startfehler(argumente[0], ursache));
            }
            beenden.accept(ursache != null ? TECHNISCHER_FEHLER : code, ursache);
        }, argumente);
    }

    /** Nur Migration, Provisionierung und Abbau benötigen Eigentümerrechte; alle anderen Kommandos nutzen die App-Rolle. */
    static boolean brauchtEigentuemer(String... argumente) {
        return argumente[0].equals("datenbank")
                || argumente[0].equals("mandant") && argumente.length > 1
                && List.of("anlegen", "abbauen").contains(argumente[1]);
    }

    static void eigentuemerZugangSetzen(String... argumente) {
        String eigentuemerlos = "archiv.db.kommando-ohne-eigentuemer";
        if (brauchtEigentuemer(argumente)) {
            System.clearProperty(eigentuemerlos);
        } else {
            System.setProperty(eigentuemerlos, "true");
        }
    }

    /**
     * Liquibase 4.33 schreibt als Bibliothek über seinen Standard-{@code ConsoleUIService} fest auf System.out
     * ({@code liquibase.uiService} gilt nur in seiner CLI). Der Wurzel-Scope gilt für alle Liquibase-Aufrufe des
     * Prozesses, auch für die public-Migration beim Start; mit {@link LoggerUIService} landet die Ausgabe im Log wie bei
     * der Mandanten-Migration ({@code LiquibaseMandantDatenbank}). Gilt für Kommando und Dienst; der Dienst verlässt
     * den Scope nicht, er gilt bis zum Ende des Prozesses.
     */
    static String liquibaseInsLog() {
        try {
            return Scope.enter(Map.of(Scope.Attr.ui.name(), new LoggerUIService()));
        } catch (Exception e) {
            throw new IllegalStateException("Liquibase-Ausgabe nicht ins Log umgeleitet", e);
        }
    }

    private static void liquibaseScopeVerlassen(String id) {
        try {
            Scope.exit(id);
        } catch (Exception e) {
            // nur nach dem Kommando: der Prozess endet ohnehin
            System.err.println("Liquibase-Scope nicht verlassen: " + e.getClass().getName());
        }
    }

    /** Leer, wenn der Aufruf gültig ist, sonst die Aufrufhilfe. */
    static Optional<String> aufrufPruefen(String... argumente) {
        List<String> liste = List.of(argumente);
        List<String> rest = liste.subList(1, liste.size());
        return switch (liste.getFirst()) {
            case "datenbank" -> rest.equals(List.of("migrieren")) ? Optional.empty()
                    : Optional.of("Aufruf: archiv datenbank migrieren");
            case "benutzer" -> !rest.isEmpty() && rest.getFirst().equals("inhaber-uebernehmen")
                    ? BestehendenInhaberKommando.lesen(rest).isPresent()
                        ? Optional.empty() : Optional.of(BestehendenInhaberKommando.AUFRUF)
                    : BenutzerAbgleichenKommando.lesen(rest).isPresent()
                        ? Optional.empty() : Optional.of(BenutzerAbgleichenKommando.AUFRUF);
            case "verwaltung" -> !rest.isEmpty() && rest.getFirst().equals("vorgang")
                    && VerwaltungVorgangKommando.lesen(rest).isPresent() ? Optional.empty()
                    : Optional.of(VerwaltungVorgangKommando.AUFRUF);
            case "mandant" -> !rest.isEmpty() && rest.getFirst().equals("ki-probelauf")
                    ? KiProbelaufKommando.gueltig(rest.subList(1, rest.size())) ? Optional.empty()
                            : Optional.of(KiProbelaufKommando.AUFRUF)
                    : !rest.isEmpty() && rest.getFirst().equals("benutzer-sperren")
                    ? BenutzerMandantSperrenKommando.lesen(rest).isPresent()
                            ? Optional.empty() : Optional.of(BenutzerMandantSperrenKommando.AUFRUF)
                    : !rest.isEmpty() && rest.getFirst().equals("konfiguration")
                    ? KonfigurationKommando.gueltig(rest.subList(1, rest.size())) ? Optional.empty()
                            : Optional.of(KonfigurationKommando.AUFRUF)
                    : !rest.isEmpty() && rest.getFirst().equals("inhaber-einladen")
                            ? InhaberEinladenKommando.lesen(rest).isPresent() ? Optional.empty()
                                    : Optional.of(InhaberEinladenKommando.AUFRUF)
                    : !rest.isEmpty() && rest.getFirst().equals("wissen")
                            ? WissenFreischaltungKommando.lesen(rest).isPresent() ? Optional.empty()
                                    : Optional.of(WissenFreischaltungKommando.AUFRUF)
                    : !rest.isEmpty() && rest.getFirst().equals("pruefen")
                            ? MandantPruefenKommando.lesen(rest).isPresent() ? Optional.empty()
                                    : Optional.of(MandantPruefenKommando.AUFRUF)
                    : MandantKommando.gueltig(rest) ? Optional.empty() : Optional.of(MandantKommando.AUFRUF);
            case "token" -> TokenKommando.lesen(rest).isPresent() ? Optional.empty()
                    : Optional.of(TokenKommando.AUFRUF);
            case "datenschluessel" -> DatenschluesselKommando.lesen(rest).isPresent() ? Optional.empty()
                    : Optional.of(DatenschluesselKommando.AUFRUF);
            case "webseite" -> rest.size() >= 1 && rest.getFirst().equals("schluessel")
                    && WebseitenSchluesselKommando.lesen(rest.subList(1, rest.size())).isPresent()
                            ? Optional.empty() : Optional.of(WebseitenSchluesselKommando.AUFRUF);
            case "manifest" -> ManifestKommando.lesen(rest).isPresent()
                    || ManifestWiederherstellenKommando.lesen(rest).isPresent() ? Optional.empty()
                    : Optional.of(ManifestKommando.AUFRUF + System.lineSeparator()
                            + ManifestWiederherstellenKommando.AUFRUF);
            case "restore" -> rest.isEmpty() || rest.equals(List.of("anmeldung"))
                    || rest.equals(List.of("anmeldung", "datei"))
                    || rest.equals(List.of("vorbereiten")) ? Optional.empty()
                    : Optional.of(rest.getFirst().equals("anmeldung")
                            ? RestoreAnmeldungKommando.AUFRUF : RestoreProbeKommando.AUFRUF);
            case "sicherung" -> !rest.isEmpty() && rest.getFirst().equals("register-abgleichen")
                    ? SicherungsregisterAbgleichKommando.lesen(rest).isPresent() ? Optional.empty()
                            : Optional.of(SicherungsregisterAbgleichKommando.AUFRUF)
                    : SicherungsregisterAbgleichKommando.lesen(rest).isPresent()
                    || SicherungKommando.lesen(rest).isPresent()
                    || SperrpruefungKommando.lesen(rest).isPresent()
                    || PrueflaufKommando.lesen(rest).isPresent() ? Optional.empty()
                    : Optional.of(SicherungKommando.AUFRUF + System.lineSeparator() + PrueflaufKommando.AUFRUF);
            case "mail" -> MailKommando.lesen(rest).isPresent() ? Optional.empty()
                    : Optional.of(MailKommando.AUFRUF);
            case "alarm" -> AlarmTestKommando.lesen(rest).isPresent() ? Optional.empty()
                    : Optional.of(AlarmTestKommando.AUFRUF);
            case "alte-links" -> AlteLinksKommando.lesen(rest).isPresent() ? Optional.empty()
                    : Optional.of(AlteLinksKommando.AUFRUF);
            case "embedding" -> EmbeddingKommando.lesen(rest).isPresent() ? Optional.empty()
                    : Optional.of(EmbeddingKommando.AUFRUF);
            case "vorschlag" -> VorschlagKommando.lesen(rest).isPresent() ? Optional.empty()
                    : Optional.of(VorschlagKommando.AUFRUF);
            case "klassifizierung" -> KlassifizierungKommando.lesen(rest).isPresent() ? Optional.empty()
                    : Optional.of(KlassifizierungKommando.AUFRUF);
            case "qr-empfaenger" -> QrEmpfaengerNachberechnenKommando.lesen(rest).isPresent() ? Optional.empty()
                    : Optional.of(QrEmpfaengerNachberechnenKommando.AUFRUF);
            case "volltext-nfc" -> VolltextNfcKommando.lesen(rest).isPresent() ? Optional.empty()
                    : Optional.of(VolltextNfcKommando.AUFRUF);
            default -> Optional.of("Unbekanntes Kommando. " + MandantKommando.AUFRUF + System.lineSeparator()
                    + TokenKommando.AUFRUF + System.lineSeparator() + WebseitenSchluesselKommando.AUFRUF
                    + System.lineSeparator() + DatenschluesselKommando.AUFRUF
                    + System.lineSeparator() + ManifestKommando.AUFRUF
                    + System.lineSeparator() + ManifestWiederherstellenKommando.AUFRUF
                    + System.lineSeparator() + SicherungKommando.AUFRUF
                    + System.lineSeparator() + RestoreProbeKommando.AUFRUF
                    + System.lineSeparator() + MailKommando.AUFRUF
                    + System.lineSeparator() + AlteLinksKommando.AUFRUF + System.lineSeparator()
                    + EmbeddingKommando.AUFRUF + System.lineSeparator()
                    + VorschlagKommando.AUFRUF + System.lineSeparator()
                    + KlassifizierungKommando.AUFRUF + System.lineSeparator()
                    + QrEmpfaengerNachberechnenKommando.AUFRUF + System.lineSeparator()
                    + VolltextNfcKommando.AUFRUF + System.lineSeparator()
                    + "archiv datenbank migrieren" + System.lineSeparator()
                    + BenutzerAbgleichenKommando.AUFRUF + System.lineSeparator()
                    + BestehendenInhaberKommando.AUFRUF + System.lineSeparator()
                    + BenutzerMandantSperrenKommando.AUFRUF + System.lineSeparator()
                    + WissenFreischaltungKommando.AUFRUF);
        };
    }

    /**
     * {@code mail einrichten}: das Passwort (erste Zeile der Standardeingabe) lesen, bevor Quarkus startet. Im Befund
     * von Stufe A (13.11.2026) kam die Eingabe im Wegwerf-Container nicht mehr an, wenn sie erst nach dem Start (rund
     * 50 s) gelesen wurde (Spec 02, design.md «Umsetzung (Aufgabe 6.1)»). Ohne oder mit zu langem Passwort endet das
     * Kommando sofort mit 1, ist die Standardeingabe nicht lesbar mit 3 (nur die Klasse des Fehlers, nie seine Meldung).
     */
    static int mailPasswortVorabLesen(InputStream ein) {
        try {
            Optional<String> fehler = MailPasswortEingabe.vorabLesen(ein);
            fehler.ifPresent(System.err::println);
            return fehler.isPresent() ? FACHLICHER_FEHLER : 0;
        } catch (IOException e) {
            System.err.println("Technischer Fehler: Standardeingabe nicht lesbar (" + e.getClass().getSimpleName() + ")");
            return TECHNISCHER_FEHLER;
        }
    }

    /**
     * Zeile für stderr bei einem Startfehler (SR-B14-08): Klasse der Grundursache und ihre Meldung nur, wenn sie ein
     * fester Text aus eigenem Code ist ({@link Ursachen#ketteMitMeldung}). So gelangen Benutzernamen, Pfade oder Inhalte
     * aus Meldungen von Treibern und Bibliotheken nicht auf stderr. Beim Alarm-Kommando nur der einfache Klassenname.
     */
    static String startfehler(String kommando, Throwable ursache) {
        Throwable grund = grundursache(ursache);
        if (kommando.equals("alarm")) {
            return "Start fehlgeschlagen: " + grund.getClass().getSimpleName();
        }
        StringBuilder zeile = new StringBuilder("Start fehlgeschlagen: ").append(Ursachen.ketteMitMeldung(grund));
        if (grund instanceof ConfigValidationException pruefung) {
            // SmallRye reicht Fehler der Konfigurationsphase nur als Text weiter; nur die eigene Secret-Prüfung zählt
            for (int i = 0; i < pruefung.getProblemCount(); i++) {
                String meldung = pruefung.getProblem(i).getMessage();
                if (SecretPruefung.eigeneMeldung(meldung)) {
                    zeile.append(" | ").append(meldung);
                }
            }
        }
        return zeile.toString();
    }

    private static Throwable grundursache(Throwable fehler) {
        Throwable ursache = fehler;
        while (ursache.getCause() != null && ursache.getCause() != ursache) {
            ursache = ursache.getCause();
        }
        return ursache;
    }

    @Override
    public int run(String... argumente) {
        if (argumente.length == 0) {
            Quarkus.waitForExit();
            return 0;
        }
        List<String> liste = List.of(argumente);
        List<String> rest = liste.subList(1, liste.size());
        return switch (liste.getFirst()) {
            case "datenbank" -> 0;
            case "token" -> token.ausfuehren(rest, ergebnis, System.err);
            case "datenschluessel" -> datenschluessel.ausfuehren(rest, ergebnis, System.err);
            case "webseite" -> webseitenSchluessel.ausfuehren(rest.subList(1, rest.size()), ergebnis, System.err);
            case "manifest" -> !rest.isEmpty() && rest.getFirst().equals("wiederherstellen")
                    ? manifestWiederherstellen.ausfuehren(rest, ergebnis, System.err)
                    : manifest.ausfuehren(rest, ergebnis, System.err);
            case "restore" -> rest.isEmpty() || rest.getFirst().equals("vorbereiten")
                    ? restoreProbe.ausfuehren(rest, ergebnis, System.err)
                    : restoreAnmeldung.ausfuehren(rest.subList(1, rest.size()), ergebnis, System.err);
            case "sicherung" -> SperrpruefungKommando.lesen(rest).isPresent()
                    ? sperrpruefung.ausfuehren(rest, ergebnis, System.err)
                    : SicherungsregisterAbgleichKommando.lesen(rest).isPresent()
                    ? sicherungsregisterAbgleich.ausfuehren(rest, ergebnis, System.err)
                    : PrueflaufKommando.lesen(rest).isPresent()
                    ? probePrueflauf.ausfuehren(rest, ergebnis, System.err)
                    : sicherung.ausfuehren(rest, ergebnis, System.err);
            case "mail" -> mail.ausfuehren(rest, MailPasswortEingabe::nehmen, System.err);
            case "alarm" -> alarmTest.ausfuehren(rest, ergebnis, System.err);
            case "alte-links" -> alteLinks.ausfuehren(rest, ergebnis, System.err);
            case "embedding" -> embedding.ausfuehren(rest, ergebnis, System.err);
            case "vorschlag" -> vorschlag.ausfuehren(rest, ergebnis, System.err);
            case "klassifizierung" -> klassifizierung.ausfuehren(rest, ergebnis, System.err);
            case "qr-empfaenger" -> qrEmpfaengerNachberechnen.ausfuehren(rest, ergebnis, System.err);
            case "volltext-nfc" -> volltextNfc.ausfuehren(rest, ergebnis, System.err);
            case "mandant" -> !rest.isEmpty() && rest.getFirst().equals("ki-probelauf")
                    ? kiProbelauf.ausfuehren(rest.subList(1, rest.size()), ergebnis, System.err)
                    : !rest.isEmpty() && rest.getFirst().equals("konfiguration")
                    ? konfiguration.ausfuehren(rest.subList(1, rest.size()), ergebnis, System.err)
                    : !rest.isEmpty() && rest.getFirst().equals("pruefen")
                            ? mandantPruefen.ausfuehren(rest, ergebnis, System.err)
                    : !rest.isEmpty() && rest.getFirst().equals("benutzer-sperren")
                            ? benutzerMandantSperren.ausfuehren(rest, ergebnis, System.err)
                    : !rest.isEmpty() && rest.getFirst().equals("inhaber-einladen")
                            ? inhaberEinladen.ausfuehren(rest, ergebnis, System.err)
                    : !rest.isEmpty() && rest.getFirst().equals("wissen")
                            ? wissen.ausfuehren(rest, ergebnis, System.err)
                    : mandant.ausfuehren(rest, ergebnis, System.err);
            case "benutzer" -> !rest.isEmpty() && rest.getFirst().equals("inhaber-uebernehmen")
                    ? bestehendenInhaber.ausfuehren(rest, ergebnis, System.err)
                    : benutzerAbgleichen.ausfuehren(rest, ergebnis, System.err);
            case "verwaltung" -> verwaltungVorgang.ausfuehren(rest, ergebnis, System.err);
            default -> mandant.ausfuehren(rest, ergebnis, System.err);
        };
    }
}
