package ch.urinet.archiv.sicherung.application;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherung.application.SicherungsregisterAbgleich.Chiffrat;
import ch.urinet.archiv.sicherung.application.SicherungsregisterAbgleich.Manifestnachweis;
import ch.urinet.archiv.sicherung.application.SicherungsregisterAbgleich.Registereintrag;
import ch.urinet.archiv.sicherung.application.SicherungsregisterAbgleich.Status;
import ch.urinet.archiv.sicherung.application.SicherungsregisterAbgleich.Stopp;
import ch.urinet.archiv.sicherung.domain.SicherungsArt;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.StringReader;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class SicherungsregisterAbgleichTest {
    private static final Instant ZEIT = Instant.parse("2026-01-02T00:00:00Z");
    private static final MandantCode EINS = new MandantCode("test-eins");
    private static final MandantCode ZWEI = new MandantCode("test-zwei");
    private final StringBuilder index = new StringBuilder();
    private final List<Chiffrat> chiffrate = new ArrayList<>();
    private final List<Registereintrag> register = new ArrayList<>();
    private final List<Manifestnachweis> manifeste = new ArrayList<>();

    SicherungsregisterAbgleichTest() {
        hinzufuegen(SicherungsArt.DB, null, "-", 1);
        hinzufuegen(SicherungsArt.KEYCLOAK, null, "-", 2);
        hinzufuegen(SicherungsArt.REALM, null, "-", 3);
        hinzufuegen(SicherungsArt.SCHLUESSEL, null, "-", 4);
        hinzufuegen(SicherungsArt.INVENTAR, EINS, "-", 5);
        hinzufuegen(SicherungsArt.BUCKET, EINS, "0", 6);
        hinzufuegen(SicherungsArt.BUCKET, EINS, "1", 7);
        hinzufuegen(SicherungsArt.INVENTAR, ZWEI, "-", 8);
        hinzufuegen(SicherungsArt.BUCKET, ZWEI, "0", 9);
    }

    @Test
    void vergleichtVollstaendigenIndexMitZweiMandantenUndKette() throws IOException {
        var ergebnis = vergleichen();
        assertThat(ergebnis.status()).isEqualTo(Status.UEBEREINSTIMMUNG);
        assertThat(ergebnis.geprueft()).isEqualTo(9);
        assertThat(ergebnis.status().exitCode()).isZero();
        assertThat(ergebnis.stopp()).isEmpty();
    }

    @Test
    void fehlendeNachweiseStoppen() throws IOException {
        chiffrate.removeFirst();
        var fehler = vergleichen();
        assertThat(fehler.status()).isEqualTo(Status.FEHLEND);
        assertThat(fehler.stopp()).contains(new Stopp(SicherungsArt.DB, Optional.empty(), Optional.empty()));
        chiffrate.add(new Chiffrat(hash(1), hash(1)));
        register.removeFirst();
        assertThat(vergleichen().status()).isEqualTo(Status.FEHLEND);
        register.add(new Registereintrag(SicherungsArt.DB, Optional.empty(), hash(1), ZEIT));
        manifeste.clear();
        assertThat(vergleichen().status()).isEqualTo(Status.FEHLEND);
    }

    @Test
    void mehrdeutigeDateiRegisterzeileUndManifestStoppen() throws IOException {
        chiffrate.add(chiffrate.getFirst());
        assertThat(vergleichen().status()).isEqualTo(Status.MEHRDEUTIG);
        chiffrate.removeLast();
        register.add(register.getFirst());
        assertThat(vergleichen().status()).isEqualTo(Status.MEHRDEUTIG);
        register.removeLast();
        manifeste.add(manifeste.getFirst());
        assertThat(vergleichen().status()).isEqualTo(Status.MEHRDEUTIG);
    }

    @Test
    void globalerEintragDarfInManifestenMehrererMandantenStehen() throws IOException {
        manifeste.add(new Manifestnachweis(ZWEI, ZEIT.minusSeconds(1), ZEIT.plusSeconds(1), List.of(hash(1))));
        assertThat(vergleichen().status()).isEqualTo(Status.UEBEREINSTIMMUNG);
    }

    @Test
    void doppeltesManifestDesGleichenMandantenStoppt() throws IOException {
        manifeste.add(new Manifestnachweis(EINS, ZEIT.minusSeconds(1), ZEIT.plusSeconds(1), List.of(hash(5))));

        assertThat(vergleichen().status()).isEqualTo(Status.MEHRDEUTIG);
    }

    @Test
    void falscheArtOderMandantStoppt() throws IOException {
        assertThat(vergleichen().status()).isEqualTo(Status.UEBEREINSTIMMUNG);
        register.set(4, new Registereintrag(SicherungsArt.INVENTAR, Optional.of(ZWEI), hash(5), ZEIT));
        assertThat(vergleichen().status()).isEqualTo(Status.UNPASSEND);
        register.set(4, new Registereintrag(SicherungsArt.BUCKET, Optional.of(EINS), hash(5), ZEIT));
        assertThat(vergleichen().status()).isEqualTo(Status.UNPASSEND);
    }

    @Test
    void fehlendeRegisterzeitStoppt() throws IOException {
        assertThat(vergleichen().status()).isEqualTo(Status.UEBEREINSTIMMUNG);
        register.set(4, new Registereintrag(SicherungsArt.INVENTAR, Optional.of(EINS), hash(5), null));
        assertThat(vergleichen().status()).isEqualTo(Status.UNPASSEND);
    }

    @Test
    void manifestfensterIstUntenInklusivUndErstesManifestHatKeineUntergrenze() throws IOException {
        manifeste.set(4, new Manifestnachweis(EINS, ZEIT, ZEIT.plusSeconds(1), List.of(hash(5))));
        assertThat(vergleichen().status()).isEqualTo(Status.UEBEREINSTIMMUNG);
        manifeste.set(4, new Manifestnachweis(EINS, null, ZEIT.plusSeconds(1), List.of(hash(5))));
        assertThat(vergleichen().status()).isEqualTo(Status.UEBEREINSTIMMUNG);
    }

    @Test
    void falschesManifestfensterOderFalscherMandantStoppt() throws IOException {
        manifeste.set(4, new Manifestnachweis(EINS, ZEIT.minusSeconds(1), ZEIT, List.of(hash(5))));
        assertThat(vergleichen().status()).isEqualTo(Status.UNPASSEND);
        manifeste.set(4, new Manifestnachweis(ZWEI, ZEIT.minusSeconds(1), ZEIT.plusSeconds(1), List.of(hash(5))));
        assertThat(vergleichen().status()).isEqualTo(Status.UNPASSEND);
    }

    @Test
    void zusaetzlicheWiderspruechlicheHashbelegeStoppenTrotzPassendemManifest() throws IOException {
        manifeste.add(new Manifestnachweis(ZWEI, ZEIT.minusSeconds(1), ZEIT.plusSeconds(1), List.of(hash(5))));
        assertThat(vergleichen().status()).isEqualTo(Status.UNPASSEND);
        manifeste.removeLast();
        manifeste.add(new Manifestnachweis(EINS, ZEIT.plusSeconds(1), ZEIT.plusSeconds(2), List.of(hash(5))));
        assertThat(vergleichen().status()).isEqualTo(Status.UNPASSEND);
        manifeste.removeLast();
        manifeste.add(new Manifestnachweis(EINS, ZEIT.minusSeconds(1), ZEIT, List.of(hash(5))));
        assertThat(vergleichen().status()).isEqualTo(Status.UNPASSEND);
    }

    @Test
    void globalerWiderspruchImManifestfensterStoppt() throws IOException {
        manifeste.add(new Manifestnachweis(ZWEI, ZEIT.plusSeconds(1), ZEIT.plusSeconds(2), List.of(hash(1))));
        assertThat(vergleichen().status()).isEqualTo(Status.UNPASSEND);
    }

    @Test
    void veraendertesChiffratUndUnvollstaendigeKetteStoppen() throws IOException {
        chiffrate.set(6, new Chiffrat(hash(7), hash(10)));
        var fehler = vergleichen();
        assertThat(fehler.status()).isEqualTo(Status.VERAENDERT);
        assertThat(fehler.stopp()).contains(new Stopp(SicherungsArt.BUCKET, Optional.of(EINS), Optional.of(1)));
        assertThat(fehler.toString()).doesNotContain(hash(7), hash(10));
        chiffrate.set(6, new Chiffrat(hash(7), hash(7)));
        String kaputt = index.toString().replace("bucket\ttest-eins\t1\t", "bucket\ttest-eins\t2\t");
        var ungueltig = SicherungsregisterAbgleich.vergleichen(new StringReader(kaputt), chiffrate, register, manifeste);
        assertThat(ungueltig.status()).isEqualTo(Status.INDEX_UNGUELTIG);
        assertThat(ungueltig.stopp()).isEmpty();
    }

    private void hinzufuegen(SicherungsArt art, MandantCode mandant, String position, int nummer) {
        String hash = hash(nummer);
        index.append(art.code()).append('\t').append(mandant == null ? "-" : mandant.wert())
                .append('\t').append(position).append('\t').append(hash).append('\n');
        chiffrate.add(new Chiffrat(hash, hash));
        register.add(new Registereintrag(art, Optional.ofNullable(mandant), hash, ZEIT));
        manifeste.add(new Manifestnachweis(mandant == null ? EINS : mandant, ZEIT.minusSeconds(1),
                ZEIT.plusSeconds(1), List.of(hash)));
    }

    private SicherungsregisterAbgleich.Ergebnis vergleichen() throws IOException {
        return SicherungsregisterAbgleich.vergleichen(new StringReader(index.toString()), chiffrate, register, manifeste);
    }

    private static String hash(int nummer) {
        return "%064x".formatted(nummer);
    }
}
