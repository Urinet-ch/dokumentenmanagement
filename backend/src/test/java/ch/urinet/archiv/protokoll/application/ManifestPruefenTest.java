package ch.urinet.archiv.protokoll.application;

import ch.urinet.archiv.ablage.adapter.out.stub.AblageStub;
import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.ablage.domain.AbgelegteDatei;
import ch.urinet.archiv.ablage.domain.ManifestDatei;
import ch.urinet.archiv.ablage.domain.ManifestTeil;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.adapter.out.json.JacksonJsonLeser;
import ch.urinet.archiv.protokoll.domain.ManifestEintrag;
import ch.urinet.archiv.protokoll.domain.ManifestFenster;
import ch.urinet.archiv.protokoll.domain.ManifestInhalt;
import ch.urinet.archiv.protokoll.domain.ManifestSignatur;
import ch.urinet.archiv.protokoll.domain.Pruefbericht;
import ch.urinet.archiv.protokoll.domain.Pruefdaten;
import ch.urinet.archiv.protokoll.domain.Sha256;
import ch.urinet.archiv.protokoll.domain.Stempel;
import ch.urinet.archiv.protokoll.domain.Vorher;
import ch.urinet.archiv.protokoll.domain.ZeitstempelVerweis;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.UnaryOperator;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Prüfwerkzeug {@code archiv manifest pruefen} (Spec 01, Req 15.12, Nachweis: JUnit): Signatur, Hash-Kette, Zeitstempel,
 * Erneuerung nach 15.2, Lücke, fehlender Zeitstempel und Verspätung, mit und ohne Datenbank. Ablage im Speicher ({@link AblageStub}),
 * Zeitstempel als Attrappe; die echte RFC-3161-Prüfung deckt {@code BcZeitstempelAdapterTest}.
 */
class ManifestPruefenTest {

    private static final MandantCode MANDANT = new MandantCode("probe");
    private static final LocalDate TAG1 = LocalDate.of(2026, 1, 10);
    private static final LocalDate TAG2 = TAG1.plusDays(1);
    private static final LocalDate TAG3 = TAG1.plusDays(2);
    private static final List<String> BEIDE = List.of("haupt", "zweit");
    private static final Optional<LocalDate> SPERRE = Optional.of(LocalDate.of(2040, 1, 1));

    private final KeyPair paar = ed25519();
    private final AblageStub stub = new AblageStub();
    private final Map<String, byte[]> ersetzt = new HashMap<>();
    private final Set<String> entfernt = new HashSet<>();
    private final Map<String, Integer> weitere = new HashMap<>();
    private final Set<String> ungesperrt = new HashSet<>();
    private final AblagePort ablage = manipulierbar();
    private List<String> konfiguriert = BEIDE;
    private final Map<LocalDate, ManifestDaten.ManifestStand> datenbank = new HashMap<>();

    private record Stand(LocalDate datum, Instant bis, String sha256, Vorher verweis) {
    }

    @Test
    void eineVollstaendigeKetteIstGueltig() {
        kette(3, BEIDE, Duration.ofMinutes(20));

        Pruefbericht bericht = pruefen(TAG1, TAG3);

        assertThat(bericht.fehler()).isEmpty();
        assertThat(bericht.meldungen()).isEmpty();
        assertThat(bericht.anzahlGeprueft()).isEqualTo(3);
    }

    @Test
    void eineLueckeInDerKetteIstEinFehler() {
        kette(3, BEIDE, Duration.ofMinutes(20));
        entfernt.add(ManifestTeil.JSON.pfad(TAG2));

        Pruefbericht bericht = pruefen(TAG1, TAG3);

        assertThat(bericht.ok()).isFalse();
        assertThat(bericht.fehler()).contains("2026-01-11: Manifest fehlt (Lücke in der Kette)",
                "2026-01-12: Lücke in der Kette, Manifest 2026-01-11 fehlt");
    }

    @Test
    void eineNeuBegonneneKetteTrotzVortagIstEinFehler() {
        ablegen(TAG1, null, BEIDE, Duration.ofMinutes(20), List.of());
        ablegen(TAG2, null, BEIDE, Duration.ofMinutes(20), List.of());

        assertThat(pruefen(TAG1, TAG2).fehler())
                .contains("2026-01-11: Kette neu begonnen, obwohl das Manifest 2026-01-10 vorliegt");
    }

    @Test
    @Tag("spec-01")
    @Tag("teilnachweis-15.12")
    @Tag("spec-13")
    @Tag("req-5.2")
    @Tag("mf-33")
    void eineUngueltigeSignaturIstEinFehlerUndBrichtDieErneuerung() {
        kette(2, BEIDE, Duration.ofMinutes(20));
        ersetzt.put(ManifestTeil.SIG.pfad(TAG1), ManifestSignatur.signieren(ed25519().getPrivate(),
                ablage.lesenManifest(MANDANT, TAG1, ManifestTeil.JSON).orElseThrow().inhalt()));

        Pruefbericht bericht = pruefen(TAG1, TAG2);

        assertThat(bericht.fehler()).contains("2026-01-10: Signatur ungültig",
                "2026-01-11: Erneuerung: Signatur von 2026-01-10 passt nicht");
    }

    @Test
    @Tag("spec-01")
    @Tag("teilnachweis-15.12")
    void eineUngueltigeSignaturIstAuchOhneDatenbankEinFehler() {
        kette(1, BEIDE, Duration.ofMinutes(20));
        ersetzt.put(ManifestTeil.SIG.pfad(TAG1), ManifestSignatur.signieren(ed25519().getPrivate(),
                ablage.lesenManifest(MANDANT, TAG1, ManifestTeil.JSON).orElseThrow().inhalt()));

        Pruefbericht bericht = ohneDatenbank(TAG1, TAG1);

        assertThat(bericht.ok()).isFalse();
        assertThat(bericht.fehler()).contains("2026-01-10: Signatur ungültig");
    }

    @Test
    @Tag("spec-01")
    @Tag("teilnachweis-15.12")
    void fehlendeSignaturIstMitDatenbankEinFehler() {
        kette(1, BEIDE, Duration.ofMinutes(20));
        entfernt.add(ManifestTeil.SIG.pfad(TAG1));
        Pruefbericht bericht = pruefen(TAG1, TAG1);
        assertThat(bericht.ok()).isFalse();
        assertThat(bericht.fehler()).contains("2026-01-10: Signatur fehlt");
    }

    @Test
    @Tag("spec-01")
    @Tag("teilnachweis-15.12")
    void fehlendeSignaturIstOhneDatenbankEinFehler() {
        kette(1, BEIDE, Duration.ofMinutes(20));
        entfernt.add(ManifestTeil.SIG.pfad(TAG1));
        Pruefbericht bericht = ohneDatenbank(TAG1, TAG1);
        assertThat(bericht.ok()).isFalse();
        assertThat(bericht.fehler()).contains("2026-01-10: Signatur fehlt");
    }

    @Test
    void einGeaendertesManifestBrichtDieKetteAuchMitGueltigerSignatur() {
        kette(2, BEIDE, Duration.ofMinutes(20));
        ManifestFenster fenster = ManifestFenster.fuer(TAG1, null);
        byte[] anders = new ManifestInhalt(MANDANT.wert(), TAG1, null, fenster.bis(), null, null,
                List.of(new ManifestEintrag(UUID.randomUUID(), "original", 1, "a".repeat(64), "v1")), new TreeMap<>(),
                List.of()).kanonisch();
        ersetzt.put(ManifestTeil.JSON.pfad(TAG1), anders);
        ersetzt.put(ManifestTeil.SIG.pfad(TAG1), ManifestSignatur.signieren(paar.getPrivate(), anders));

        Pruefbericht bericht = pruefen(TAG1, TAG2);

        assertThat(bericht.fehler()).contains("2026-01-11: vorher_sha256 passt nicht zum Manifest 2026-01-10");
        assertThat(bericht.fehler()).noneMatch(f -> f.startsWith("2026-01-10: Signatur"));
    }

    @Test
    void einNichtKanonischesManifestIstEinFehler() {
        kette(1, BEIDE, Duration.ofMinutes(20));
        byte[] json = ablage.lesenManifest(MANDANT, TAG1, ManifestTeil.JSON).orElseThrow().inhalt();
        byte[] mitLeerzeichen = (" " + new String(json, StandardCharsets.UTF_8)).getBytes(StandardCharsets.UTF_8);
        ersetzt.put(ManifestTeil.JSON.pfad(TAG1), mitLeerzeichen);

        assertThat(pruefen(TAG1, TAG1).fehler())
                .containsExactly("2026-01-10: Manifest ist nicht in kanonischer Form (RFC 8785)");
    }

    @Test
    void geaendertePruefdatenDesVortagsBrechenDieErneuerung() {
        kette(2, BEIDE, Duration.ofMinutes(20));
        ersetzt.put(ManifestTeil.crl("zweit").pfad(TAG1), "andere Sperrliste".getBytes(StandardCharsets.UTF_8));

        assertThat(pruefen(TAG1, TAG2).fehler())
                .contains("2026-01-11: Erneuerung: Prüfdaten von zweit vom 2026-01-10 passen nicht");
    }

    @Test
    void einFehlenderZeitstempelEinesDienstesWirdGenanntIstAberKeinFehler() {
        ablegen(TAG1, null, List.of("haupt"), Duration.ofMinutes(20), List.of());

        Pruefbericht bericht = pruefen(TAG1, TAG1);

        assertThat(bericht.fehler()).isEmpty();
        assertThat(bericht.meldungen()).containsExactly("2026-01-10: Zeitstempel von zweit fehlt");
    }

    @Test
    void ohneJedenGueltigenZeitstempelIstDasManifestFehlerhaft() {
        ablegen(TAG1, null, List.of(), Duration.ofMinutes(20), List.of());

        Pruefbericht bericht = pruefen(TAG1, TAG1);

        assertThat(bericht.fehler()).containsExactly("2026-01-10: kein gültiger Zeitstempel");
        assertThat(bericht.meldungen()).containsExactly("2026-01-10: Zeitstempel von haupt fehlt",
                "2026-01-10: Zeitstempel von zweit fehlt");
    }

    @Test
    @Tag("spec-01")
    @Tag("teilnachweis-15.12")
    @Tag("spec-13")
    @Tag("req-5.2")
    @Tag("mf-33")
    void einZeitstempelMitFalschemImprintIstUngueltig() {
        kette(1, BEIDE, Duration.ofMinutes(20));
        ersetzt.put(ManifestTeil.tsr("haupt").pfad(TAG1), tsr(new byte[32], TAG1, Duration.ofMinutes(20)));

        Pruefbericht bericht = pruefen(TAG1, TAG1);

        assertThat(bericht.fehler()).containsExactly("2026-01-10: Zeitstempel von haupt passt nicht zur Datenbank",
                "2026-01-10: Zeitstempel von haupt ungültig: Imprint passt nicht");
    }

    @Test
    @Tag("spec-01")
    @Tag("teilnachweis-15.12")
    void einUngueltigerZeitstempelIstAuchOhneDatenbankEinFehler() {
        kette(1, BEIDE, Duration.ofMinutes(20));
        ersetzt.put(ManifestTeil.tsr("haupt").pfad(TAG1), tsr(new byte[32], TAG1, Duration.ofMinutes(20)));

        Pruefbericht bericht = ohneDatenbank(TAG1, TAG1);

        assertThat(bericht.ok()).isFalse();
        assertThat(bericht.fehler()).contains("2026-01-10: Zeitstempel von haupt ungültig: Imprint passt nicht");
    }

    @Test
    void fehlendePruefdatenEinesNichtFestgehaltenenZeitstempelsWerdenNurGemeldet() {
        kette(1, BEIDE, Duration.ofMinutes(20));
        nurFestgehalten(TAG1, List.of("haupt"));
        entfernt.add(ManifestTeil.crl("zweit").pfad(TAG1));

        Pruefbericht bericht = pruefen(TAG1, TAG1);

        assertThat(bericht.fehler()).isEmpty();
        assertThat(bericht.meldungen())
                .containsExactly("2026-01-10: Zeitstempel von zweit unvollständig (Prüfdaten fehlen), nicht festgehalten");
    }

    @Test
    void fehlendePruefdatenEinesImFolgetagVerwiesenenZeitstempelsSindEinFehler() {
        kette(2, BEIDE, Duration.ofMinutes(20));
        entfernt.add(ManifestTeil.kette("zweit").pfad(TAG1));

        assertThat(pruefen(TAG1, TAG1).fehler())
                .containsExactly("2026-01-10: Prüfdaten des Zeitstempels von zweit fehlen");
    }

    @Test
    void einUnvollstaendigerZeitstempelOhneGueltigenAnderenIstKeinGueltigerZeitstempel() {
        kette(1, List.of("zweit"), Duration.ofMinutes(20));
        nurFestgehalten(TAG1, List.of());
        entfernt.add(ManifestTeil.crl("zweit").pfad(TAG1));

        Pruefbericht bericht = pruefen(TAG1, TAG1);

        assertThat(bericht.fehler()).containsExactly("2026-01-10: kein gültiger Zeitstempel");
        assertThat(bericht.meldungen()).containsExactly("2026-01-10: Zeitstempel von haupt fehlt");
    }

    @Test
    void eineWeitereVersionUnterEinemManifestSchluesselIstEinFehler() {
        kette(1, BEIDE, Duration.ofMinutes(20));
        weitere.put(ManifestTeil.JSON.pfad(TAG1), 1);
        weitere.put(ManifestTeil.tsr("haupt").pfad(TAG1), 2);

        Pruefbericht bericht = pruefen(TAG1, TAG1);

        assertThat(bericht.ok()).isFalse();
        assertThat(bericht.fehler()).containsExactly(
                "2026-01-10: unter " + ManifestTeil.JSON.pfad(TAG1)
                        + " liegen 1 weitere Version(en) oder Löschmarke(n); geprüft wird die älteste",
                "2026-01-10: unter " + ManifestTeil.tsr("haupt").pfad(TAG1)
                        + " liegen 2 weitere Version(en) oder Löschmarke(n); geprüft wird die älteste");
    }

    @Test
    void fehlendePruefdatenEinesFestgehaltenenZeitstempelsSindAuchAmJuengstenTagEinFehler() {
        kette(1, BEIDE, Duration.ofMinutes(20));
        entfernt.add(ManifestTeil.crl("zweit").pfad(TAG1));

        Pruefbericht bericht = pruefen(TAG1, TAG1);

        assertThat(bericht.fehler()).containsExactly("2026-01-10: Prüfdaten des Zeitstempels von zweit fehlen");
        assertThat(bericht.meldungen()).isEmpty();
    }

    @Test
    void folgemanifestUndDatenbankMitVerschiedenenZeitstempelnSindEinFehler() {
        kette(2, BEIDE, Duration.ofMinutes(20));
        nurFestgehalten(TAG1, List.of("haupt"));

        assertThat(pruefen(TAG1, TAG1).fehler())
                .containsExactly("2026-01-10: Folgemanifest und Datenbank nennen verschiedene Zeitstempel");
    }

    @Test
    void einManifestOhneEintragInDerDatenbankWirdGemeldetMitFolgemanifestIstEsEinFehler() {
        kette(2, BEIDE, Duration.ofMinutes(20));
        datenbank.remove(TAG1);
        datenbank.remove(TAG2);

        Pruefbericht bericht = pruefen(TAG1, TAG2);

        assertThat(bericht.fehler()).containsExactly("2026-01-10: Manifest ist in der Datenbank nicht festgehalten, "
                + "das Folgemanifest verweist aber darauf");
        assertThat(bericht.meldungen()).containsExactly("2026-01-11: Manifest ist in der Datenbank nicht festgehalten");
    }

    @Test
    void einVerspaeteterZeitstempelWirdAlsVerspaetungGemeldet() {
        ablegen(TAG1, null, BEIDE, Duration.ofHours(30), List.of());

        Pruefbericht bericht = pruefen(TAG1, TAG1);

        assertThat(bericht.fehler()).isEmpty();
        assertThat(bericht.meldungen()).hasSize(2).allMatch(m -> m.contains("verspätet") && m.contains("30 h"));
    }

    @Test
    void verspaetungsschwelleBleibtAnBeidenUmstellungstagenEine24StundenDauer() {
        LocalDate fruehling = LocalDate.of(2027, 3, 28);
        ablegen(fruehling, null, BEIDE, Duration.ofHours(24), List.of());
        assertThat(pruefen(fruehling, fruehling).meldungen())
                .as("genau 24 Stunden nach %s".formatted(fruehling)).isEmpty();

        LocalDate herbst = LocalDate.of(2027, 10, 31);
        ablegen(herbst, null, BEIDE, Duration.ofHours(24).plusSeconds(1), List.of());
        assertThat(pruefen(herbst, herbst).meldungen())
                .as("24 Stunden und eine Sekunde nach %s".formatted(herbst))
                .hasSize(2).allMatch(m -> m.contains("verspätet"));
    }

    @Test
    void einAusDerListeAusgetragenerDienstWirdUeberDenVerweisDesFolgetagsWeiterGeprueft() {
        kette(2, BEIDE, Duration.ofMinutes(20));
        konfiguriert = List.of("haupt");
        ersetzt.put(ManifestTeil.tsr("zweit").pfad(TAG1), tsr(new byte[32], TAG1, Duration.ofMinutes(20)));

        assertThat(pruefen(TAG1, TAG1).fehler())
                .containsExactly("2026-01-10: Zeitstempel von zweit ungültig: Imprint passt nicht");
    }

    @Test
    void einUngesperrterManifestTeilIstEinFehler() {
        kette(1, BEIDE, Duration.ofMinutes(20));
        ungesperrt.add(ManifestTeil.SIG.pfad(TAG1));

        assertThat(pruefen(TAG1, TAG1).fehler())
                .containsExactly("2026-01-10: " + ManifestTeil.SIG.pfad(TAG1) + " ist nicht gesperrt");
    }

    @Test
    void ohneDatenbankIstEineVollstaendigeKetteGueltigNurDerJuengsteTagIstNichtBestimmbar() {
        kette(3, BEIDE, Duration.ofMinutes(20));

        Pruefbericht bericht = ohneDatenbank(TAG1, TAG3);

        assertThat(bericht.fehler()).isEmpty();
        assertThat(bericht.meldungen()).containsExactly(
                "2026-01-12: festgehaltene Zeitstempel ohne Datenbank nicht bestimmbar (kein Folgemanifest)");
        assertThat(bericht.anzahlGeprueft()).isEqualTo(3);
    }

    @Test
    void ohneDatenbankSindFehlendePruefdatenAmJuengstenTagNurEineMeldung() {
        kette(1, BEIDE, Duration.ofMinutes(20));
        entfernt.add(ManifestTeil.crl("zweit").pfad(TAG1));

        Pruefbericht bericht = ohneDatenbank(TAG1, TAG1);

        assertThat(bericht.fehler()).isEmpty();
        assertThat(bericht.meldungen()).containsExactly(
                "2026-01-10: festgehaltene Zeitstempel ohne Datenbank nicht bestimmbar (kein Folgemanifest)",
                "2026-01-10: Zeitstempel von zweit unvollständig (Prüfdaten fehlen)");
    }

    @Test
    void ohneDatenbankBestimmtDasFolgemanifestWasFestgehaltenIst() {
        kette(2, BEIDE, Duration.ofMinutes(20));
        entfernt.add(ManifestTeil.kette("zweit").pfad(TAG1));

        assertThat(ohneDatenbank(TAG1, TAG1).fehler())
                .containsExactly("2026-01-10: Prüfdaten des Zeitstempels von zweit fehlen");
    }

    @Test
    void einFehlendesTsrEinesInDerDatenbankFestgehaltenenZeitstempelsIstEinFehler() {
        kette(1, BEIDE, Duration.ofMinutes(20));
        entfernt.add(ManifestTeil.tsr("zweit").pfad(TAG1));

        Pruefbericht bericht = pruefen(TAG1, TAG1);

        assertThat(bericht.fehler()).containsExactly("2026-01-10: Zeitstempel von zweit fehlt, ist aber festgehalten");
        assertThat(bericht.meldungen()).isEmpty();
    }

    @Test
    void ohneDatenbankIstEinFehlendesTsrEinesImFolgetagVerwiesenenZeitstempelsEinFehler() {
        kette(2, BEIDE, Duration.ofMinutes(20));
        entfernt.add(ManifestTeil.tsr("zweit").pfad(TAG1));

        assertThat(ohneDatenbank(TAG1, TAG1).fehler())
                .containsExactly("2026-01-10: Zeitstempel von zweit fehlt, ist aber festgehalten");
    }

    @Test
    void amJuengstenTagIstEinAbweichenderManifestHashInDerDatenbankEinFehler() {
        kette(1, BEIDE, Duration.ofMinutes(20));
        ManifestDaten.ManifestStand stand = datenbank.get(TAG1);
        datenbank.put(TAG1, new ManifestDaten.ManifestStand(TAG1, stand.bis(), "0".repeat(64), stand.verweis()));

        assertThat(pruefen(TAG1, TAG1).fehler())
                .containsExactly("2026-01-10: Manifest passt nicht zum SHA-256 in der Datenbank");
    }

    @Test
    void amJuengstenTagIstEineAbweichendeSignaturInDerDatenbankEinFehler() {
        kette(1, BEIDE, Duration.ofMinutes(20));
        verweisAendern(TAG1, v -> new Vorher("0".repeat(64), v.zeitstempel()));

        assertThat(pruefen(TAG1, TAG1).fehler()).containsExactly("2026-01-10: Signatur passt nicht zur Datenbank");
    }

    @Test
    void amJuengstenTagIstEinAbweichendesTsrInDerDatenbankEinFehler() {
        kette(1, BEIDE, Duration.ofMinutes(20));
        verweisAendern(TAG1, v -> new Vorher(v.sigSha256(), v.zeitstempel().stream()
                .map(z -> z.dienst().equals("haupt")
                        ? new ZeitstempelVerweis(z.dienst(), "0".repeat(64), z.pruefdatenSha256()) : z)
                .toList()));

        assertThat(pruefen(TAG1, TAG1).fehler())
                .containsExactly("2026-01-10: Zeitstempel von haupt passt nicht zur Datenbank");
    }

    @Test
    void amJuengstenTagSindAbweichendePruefdatenInDerDatenbankEinFehler() {
        kette(1, BEIDE, Duration.ofMinutes(20));
        verweisAendern(TAG1, v -> new Vorher(v.sigSha256(), v.zeitstempel().stream()
                .map(z -> z.dienst().equals("zweit")
                        ? new ZeitstempelVerweis(z.dienst(), z.tsrSha256(), List.of(z.pruefdatenSha256().getFirst(),
                        "0".repeat(64))) : z)
                .toList()));

        assertThat(pruefen(TAG1, TAG1).fehler())
                .containsExactly("2026-01-10: Prüfdaten von zweit passen nicht zur Datenbank");
    }

    private Pruefbericht pruefen(LocalDate von, LocalDate bis) {
        return pruefwerkzeug((mandant, datum) -> Optional.ofNullable(datenbank.get(datum))).pruefen(MANDANT, von, bis, true);
    }

    /** Nur aus der Ablage; die Datenbank darf dabei nicht gelesen werden. */
    private Pruefbericht ohneDatenbank(LocalDate von, LocalDate bis) {
        return pruefwerkzeug((mandant, datum) -> {
            throw new AssertionError("ohne Datenbank gelesen");
        }).pruefen(MANDANT, von, bis, false);
    }

    private ManifestPruefen pruefwerkzeug(FestgehalteneManifeste festgehalten) {
        return new ManifestPruefen(ablage, new JacksonJsonLeser(), schluessel(), new TsaAttrappe(), festgehalten,
                Duration.ofHours(24));
    }

    private void verweisAendern(LocalDate datum, UnaryOperator<Vorher> aendern) {
        ManifestDaten.ManifestStand stand = datenbank.get(datum);
        datenbank.put(datum, new ManifestDaten.ManifestStand(datum, stand.bis(), stand.sha256(),
                aendern.apply(stand.verweis())));
    }

    private void kette(int tage, List<String> dienste, Duration nachEnde) {
        Stand stand = null;
        for (int i = 0; i < tage; i++) {
            stand = ablegen(TAG1.plusDays(i), stand, dienste, nachEnde, List.of());
        }
    }

    private Stand ablegen(LocalDate datum, Stand vorher, List<String> dienste, Duration nachEnde,
                          List<ManifestEintrag> eintraege) {
        ManifestFenster fenster = ManifestFenster.fuer(datum, vorher == null ? null : vorher.bis());
        byte[] json = new ManifestInhalt(MANDANT.wert(), datum, fenster.von(), fenster.bis(),
                vorher == null ? null : vorher.sha256(), vorher == null ? null : vorher.verweis(), eintraege,
                new TreeMap<>(), List.of()).kanonisch();
        byte[] sig = ManifestSignatur.signieren(paar.getPrivate(), json);
        stub.ablegenManifest(MANDANT, datum, ManifestTeil.JSON, json, SPERRE);
        stub.ablegenManifest(MANDANT, datum, ManifestTeil.SIG, sig, SPERRE);
        byte[] imprint = ManifestSignatur.imprint(json, sig);
        List<ZeitstempelVerweis> verweise = new ArrayList<>();
        for (String dienst : dienste) {
            byte[] tsr = tsr(imprint, datum, nachEnde);
            byte[] kette = ("kette " + dienst).getBytes(StandardCharsets.UTF_8);
            byte[] crl = ("crl " + dienst + " " + datum).getBytes(StandardCharsets.UTF_8);
            stub.ablegenManifest(MANDANT, datum, ManifestTeil.tsr(dienst), tsr, SPERRE);
            stub.ablegenManifest(MANDANT, datum, ManifestTeil.kette(dienst), kette, SPERRE);
            stub.ablegenManifest(MANDANT, datum, ManifestTeil.crl(dienst), crl, SPERRE);
            verweise.add(new ZeitstempelVerweis(dienst, Sha256.hexVon(tsr),
                    List.of(Sha256.hexVon(kette), Sha256.hexVon(crl))));
        }
        Stand stand = new Stand(datum, fenster.bis(), Sha256.hexVon(json), new Vorher(Sha256.hexVon(sig), verweise));
        datenbank.put(datum, new ManifestDaten.ManifestStand(datum, stand.bis(), stand.sha256(), stand.verweis()));
        return stand;
    }

    /** Hält in der Datenbank nur die Zeitstempel {@code dienste} fest (Erzeugung nach dem letzten Versuch, 15.11). */
    private void nurFestgehalten(LocalDate datum, List<String> dienste) {
        ManifestDaten.ManifestStand stand = datenbank.get(datum);
        Vorher verweis = new Vorher(stand.verweis().sigSha256(), stand.verweis().zeitstempel().stream()
                .filter(z -> dienste.contains(z.dienst())).toList());
        datenbank.put(datum, new ManifestDaten.ManifestStand(datum, stand.bis(), stand.sha256(), verweis));
    }

    /** Attrappe eines Tokens: Imprint (32 Byte) und {@code genTime} in Sekunden. */
    private static byte[] tsr(byte[] imprint, LocalDate datum, Duration nachEnde) {
        return ByteBuffer.allocate(40).put(imprint)
                .putLong(ManifestFenster.bis(datum).plus(nachEnde).getEpochSecond()).array();
    }

    private final class TsaAttrappe implements ZeitstempelPort {

        @Override
        public List<String> dienste() {
            return konfiguriert;
        }

        @Override
        public Stempel stempeln(String dienst, byte[] imprint) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Stempel pruefen(String dienst, byte[] tsr, byte[] imprint) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Pruefdaten pruefdaten(String dienst, Stempel stempel) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Instant pruefenAbgelegt(String dienst, byte[] tsr, byte[] imprint, String kettePem,
                                       Pruefdaten pruefdaten) {
            if (!kettePem.equals("kette " + dienst) || pruefdaten.art() != Pruefdaten.Art.CRL) {
                throw new ZeitstempelFehler("Kette passt nicht");
            }
            if (!Arrays.equals(Arrays.copyOf(tsr, 32), imprint)) {
                throw new ZeitstempelFehler("Imprint passt nicht");
            }
            return Instant.ofEpochSecond(ByteBuffer.wrap(tsr, 32, 8).getLong());
        }
    }

    private ManifestSchluessel schluessel() {
        return new ManifestSchluessel() {
            @Override
            public PrivateKey privat() {
                return paar.getPrivate();
            }

            @Override
            public PublicKey oeffentlich() {
                return paar.getPublic();
            }
        };
    }

    /**
     * Ablage im Speicher, deren Manifest-Teile sich ersetzen oder entfernen lassen (gesperrt geht das in S3 nicht) oder
     * weitere Versionen melden.
     */
    private AblagePort manipulierbar() {
        return (AblagePort) Proxy.newProxyInstance(AblagePort.class.getClassLoader(), new Class<?>[] {AblagePort.class},
                (proxy, methode, argumente) -> {
                    if (methode.getName().equals("lesenManifest")) {
                        String pfad = ((ManifestTeil) argumente[2]).pfad((LocalDate) argumente[1]);
                        if (entfernt.contains(pfad)) {
                            return Optional.empty();
                        }
                        if (ersetzt.containsKey(pfad) || weitere.containsKey(pfad) || ungesperrt.contains(pfad)) {
                            ManifestDatei echt = stub.lesenManifest(MANDANT, (LocalDate) argumente[1],
                                    (ManifestTeil) argumente[2]).orElseThrow();
                            AbgelegteDatei datei = ungesperrt.contains(pfad)
                                    ? new AbgelegteDatei(echt.datei().schluessel(), echt.datei().versionId(),
                                    echt.datei().sha256(), echt.datei().groesse(), Optional.empty())
                                    : echt.datei();
                            return Optional.of(new ManifestDatei(ersetzt.getOrDefault(pfad, echt.inhalt()), datei,
                                    weitere.getOrDefault(pfad, 0)));
                        }
                    }
                    try {
                        return methode.invoke(stub, argumente);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
                });
    }

    private static KeyPair ed25519() {
        try {
            return KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
