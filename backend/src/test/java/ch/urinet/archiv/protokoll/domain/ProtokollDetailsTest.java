package ch.urinet.archiv.protokoll.domain;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** {@code details} enthält keine Dokument-, Kontakt- oder Konfigurationsinhalte (Req 9.10, 10.2, 17.2). */
class ProtokollDetailsTest {

    @Test
    void sha256WirdKleinGeschriebenUndGeprueft() {
        assertThat(new ProtokollDetails(null, "AB".repeat(32), null).sha256()).isEqualTo("ab".repeat(32));
        assertThatThrownBy(() -> new ProtokollDetails(null, "Beleg 2026-003", null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageNotContaining("2026-003");
    }

    @Test
    void fehlercodeNurAlsCode() {
        assertThat(ProtokollDetails.fehlercode("NICHT_ERLAUBT").fehlercode()).isEqualTo("NICHT_ERLAUBT");
        assertThatThrownBy(() -> ProtokollDetails.fehlercode("nicht erlaubt: Beleg"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageNotContaining("Beleg");
    }

    @Test
    void leererGrundGiltAlsFehlend() {
        assertThat(new ProtokollDetails(" ", null, null).leer()).isTrue();
        assertThat(ProtokollDetails.KEINE.leer()).isTrue();
        assertThat(new ProtokollDetails("A7", null, null).leer()).isFalse();
    }

    @Test
    void verwaltungsvorgangErfordertIdUndPhaseUndBleibtBeimKanalErhalten() {
        UUID id = UUID.randomUUID();
        var vorgang = new ProtokollDetails.Verwaltung(id, ProtokollDetails.Verwaltungsphase.ANGEFRAGT);
        var details = ProtokollDetails.verwaltung(vorgang);
        assertThat(details.leer()).isFalse();
        assertThat(details.mitKanal(ProtokollDetails.KANAL_CHAT).verwaltung()).isEqualTo(vorgang);
        assertThatThrownBy(() -> new ProtokollDetails.Verwaltung(null, ProtokollDetails.Verwaltungsphase.ANGEFRAGT))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new ProtokollDetails.Verwaltung(id, null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void verwaltungNimmtNurKennungUndVorgegebeneFeldnamen() {
        var felder = new java.util.ArrayList<>(java.util.List.of(ProtokollDetails.Verwaltungsfeld.EMAIL));
        var verwaltung = new ProtokollDetails.Verwaltung(UUID.randomUUID(),
                ProtokollDetails.Verwaltungsphase.ABGESCHLOSSEN, UUID.randomUUID(),
                ProtokollDetails.Verwaltungsvorgang.EMAIL_AENDERN, null, null, felder);
        felder.add(ProtokollDetails.Verwaltungsfeld.VORNAME);
        assertThat(verwaltung.felder()).containsExactly(ProtokollDetails.Verwaltungsfeld.EMAIL);
        assertThatThrownBy(() -> verwaltung.felder().add(ProtokollDetails.Verwaltungsfeld.NACHNAME))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void regelaenderungNurMitCodesUndBeidenRegeln() {
        var alt = new ProtokollDetails.Regel(10, "GESCHAEFTSJAHR", true);
        var neu = new ProtokollDetails.Regel(null, null, false);
        assertThat(ProtokollDetails.regelAenderung(new ProtokollDetails.RegelAenderung("BANK", alt, neu)).leer())
                .isFalse();
        assertThatThrownBy(() -> new ProtokollDetails.RegelAenderung("Beleg 2026-003", alt, neu))
                .isInstanceOf(IllegalArgumentException.class).hasMessageNotContaining("2026-003");
        assertThatThrownBy(() -> new ProtokollDetails.RegelAenderung("BANK", alt, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ProtokollDetails.Regel(10, "ab Beleg", true))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void kennungswerteWerdenSchonVorSerialisierungUndToStringEntfernt() {
        var aenderung = new ProtokollDetails.Aenderung("einstellungen.kennungen.uid",
                "synthetisch-alt", "synthetisch-neu", true);
        assertThat(aenderung.alt()).isNull();
        assertThat(aenderung.neu()).isNull();
        assertThat(aenderung.toString()).doesNotContain("synthetisch-alt", "synthetisch-neu");
        var anderesFeld = new ProtokollDetails.Aenderung("arten.PROBE.name", null, "geändert");
        assertThat(anderesFeld.ohneWerte()).isFalse();
        assertThat(anderesFeld.neu()).isEqualTo("geändert");
    }

    @Test
    void quellenregisterHatEineNullbasierteVersion() {
        assertThat(new ProtokollDetails.Konfiguration(0, "QUELLENREGISTER").version()).isZero();
        assertThatThrownBy(() -> new ProtokollDetails.Konfiguration(-1, "QUELLENREGISTER"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ProtokollDetails.Konfiguration(0, "APP"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void passkeyZahlGiltNurBeimZuruecksetzenDesZugangsUndIstBegrenzt() {
        var id = java.util.UUID.randomUUID();
        var ziel = java.util.UUID.randomUUID();
        var ok = new ProtokollDetails.Verwaltung(id, ProtokollDetails.Verwaltungsphase.ABGESCHLOSSEN, ziel,
                ProtokollDetails.Verwaltungsvorgang.ZUGANG_ZURUECKSETZEN, null, null, List.of(), null, null, 2);
        assertThat(ok.passkeys()).isEqualTo(2);
        var viele = new ProtokollDetails.Verwaltung(id, ProtokollDetails.Verwaltungsphase.ABGESCHLOSSEN, ziel,
                ProtokollDetails.Verwaltungsvorgang.ZUGANG_ZURUECKSETZEN, null, null, List.of(), null, null, 101);
        assertThat(viele.passkeys()).isEqualTo(100);
        assertThatThrownBy(() -> new ProtokollDetails.Verwaltung(id, ProtokollDetails.Verwaltungsphase.ABGESCHLOSSEN,
                ziel, ProtokollDetails.Verwaltungsvorgang.ZUGANG_ZURUECKSETZEN, null, null, List.of(), null, null,
                -1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ProtokollDetails.Verwaltung(id, ProtokollDetails.Verwaltungsphase.ABGESCHLOSSEN,
                ziel, ProtokollDetails.Verwaltungsvorgang.SPERREN, null, null, List.of(), null, null, 1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ProtokollDetails.Verwaltung(id, ProtokollDetails.Verwaltungsphase.ABGESCHLOSSEN,
                ziel, ProtokollDetails.Verwaltungsvorgang.ENTSPERREN, null, null, List.of(), null, null, null, null,
                true)).isInstanceOf(IllegalArgumentException.class);
    }
}
