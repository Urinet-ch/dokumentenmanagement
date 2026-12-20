package ch.urinet.archiv.ki.application;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.konfiguration.application.KonfigurationLesen;
import ch.urinet.archiv.konfiguration.domain.ArtKlassifikation;
import ch.urinet.archiv.konfiguration.domain.Klassifikation;
import ch.urinet.archiv.konfiguration.domain.Konfiguration;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class KiProbelaufVerwaltungTest {

    @Test
    void erlaubtNurDieDokumentgrenzenUndEineZukuenftigeFristWennKiNichtFreigegebenIst() {
        Instant jetzt = Instant.parse("2026-12-18T12:00:00Z");
        UUID laufId = UUID.randomUUID();
        List<Object[]> gespeichert = new ArrayList<>();
        KiProbelaufPort port = (KiProbelaufPort) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{KiProbelaufPort.class}, (proxy, methode, args) -> {
                    if (methode.getName().equals("starten")) {
                        gespeichert.add(args);
                        return laufId;
                    }
                    throw new AssertionError("Unerwarteter Aufruf: " + methode.getName());
                });
        KiProbelaufVerwaltung verwaltung = new KiProbelaufVerwaltung(port, konfiguration(false));

        assertThat(verwaltung.starten(20, jetzt.plusSeconds(60), "test", jetzt)).isEqualTo(laufId);
        assertThat(verwaltung.starten(30, jetzt.plusSeconds(60), "test", jetzt)).isEqualTo(laufId);
        assertThat(gespeichert).hasSize(2);
        assertThat(gespeichert.get(0)[0]).isEqualTo(20);
        assertThat(gespeichert.get(1)[0]).isEqualTo(30);

        assertThatThrownBy(() -> verwaltung.starten(19, jetzt.plusSeconds(60), "test", jetzt))
                .isInstanceOf(FachFehler.class);
        assertThatThrownBy(() -> verwaltung.starten(31, jetzt.plusSeconds(60), "test", jetzt))
                .isInstanceOf(FachFehler.class);
        assertThatThrownBy(() -> verwaltung.starten(20, jetzt, "test", jetzt))
                .isInstanceOf(FachFehler.class);
        assertThatThrownBy(() -> new KiProbelaufVerwaltung(port, konfiguration(true))
                .starten(20, jetzt.plusSeconds(60), "test", jetzt)).isInstanceOf(FachFehler.class);
    }

    @Test
    void haeltDynamischeKIZusatzfelderUndKlassifikationenImLaufFest() {
        List<Object[]> gespeichert = new ArrayList<>();
        KiProbelaufPort port = (KiProbelaufPort) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{KiProbelaufPort.class}, (proxy, methode, args) -> {
                    if (methode.getName().equals("starten")) {
                        gespeichert.add(args);
                        return UUID.randomUUID();
                    }
                    throw new AssertionError("Unerwarteter Aufruf: " + methode.getName());
                });
        var art = new Konfiguration.Art("RECHNUNG", "Rechnung", null, List.of("finanz"), List.of(),
                null, "INTERN", null, false, true, false, List.of(), null, null, true,
                List.of("referenz"), null, 1, List.of(new ArtKlassifikation("fachgebiet", false, null),
                new ArtKlassifikation("intern", false, null),
                new ArtKlassifikation("inaktiv", false, null)));
        var fachgebiet = new Klassifikation("fachgebiet", "Fachgebiet", null, List.of(), false,
                true, false, false, true);
        var intern = new Klassifikation("intern", "Intern", null, List.of(), false,
                false, false, false, true);
        var inaktiv = new Klassifikation("inaktiv", "Inaktiv", null, List.of(), false,
                true, false, false, false);
        Konfiguration abbild = new Konfiguration(1, null, List.of(art), List.of(fachgebiet, intern, inaktiv), List.of(),
                new Konfiguration.KiTexte("", "", false));

        new KiProbelaufVerwaltung(port, () -> abbild)
                .starten(20, Instant.parse("2026-12-18T12:30:00Z"), "test", Instant.parse("2026-12-18T12:00:00Z"));

        @SuppressWarnings("unchecked")
        var felderJeArt = (java.util.Map<String, java.util.Set<String>>) gespeichert.getFirst()[4];
        assertThat(felderJeArt.get("RECHNUNG")).contains("zusatz.referenz", "klassifikationen.fachgebiet")
                .contains("belegnummer", "richtung", "betrag", "waehrung", "faelligkeit", "qrReferenz")
                .doesNotContain("klassifikationen.intern", "klassifikationen.inaktiv");
    }

    @Test
    void privaterMandantOhneFinanzartenKannMitNichtFinanzfeldernAbgenommenWerden() {
        List<Object[]> gespeichert = new ArrayList<>();
        KiProbelaufPort port = (KiProbelaufPort) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{KiProbelaufPort.class}, (proxy, methode, args) -> {
                    if (methode.getName().equals("starten")) {
                        gespeichert.add(args);
                        return UUID.randomUUID();
                    }
                    throw new AssertionError("Unerwarteter Aufruf: " + methode.getName());
                });
        var art = new Konfiguration.Art("VERTRAG", "Vertrag", null, List.of("frei"), List.of("titel"),
                null, "PERSONAL", null, false, true, false, List.of(), null, null, true, List.of(), null, 1,
                List.of());
        Konfiguration abbild = new Konfiguration(1, null, List.of(art), List.of(), List.of(),
                new Konfiguration.KiTexte("", "", false));

        new KiProbelaufVerwaltung(port, () -> abbild)
                .starten(20, Instant.parse("2026-12-18T12:30:00Z"), "test", Instant.parse("2026-12-18T12:00:00Z"));

        @SuppressWarnings("unchecked")
        var felderJeArt = (java.util.Map<String, java.util.Set<String>>) gespeichert.getFirst()[4];
        assertThat(felderJeArt.get("VERTRAG")).contains("art", "titel", "datum", "vertraulichkeit")
                .doesNotContain("belegnummer", "richtung", "betrag", "waehrung", "faelligkeit", "qrReferenz");
    }

    @Test
    void verlangtGenauDieAktuelleListeUndAkzeptiertKeineFehlendenBewertungen() {
        UUID lauf = UUID.randomUUID();
        var bestanden = ch.urinet.archiv.ki.domain.KiProbelauf.FeldAuswertung.auswerten("titel", 20, 0, 0, 0);
        var nichtBeurteilt = ch.urinet.archiv.ki.domain.KiProbelauf.FeldAuswertung.auswerten("zusatz.feld", 0, 0, 0, 0);
        var fehlend = ch.urinet.archiv.ki.domain.KiProbelauf.FeldAuswertung.auswerten("zusatz.feld", 0, 0, 0, 20);
        var felder = new ArrayList<>(List.of(bestanden, nichtBeurteilt));
        var protokoll = new ArrayList<Object[]>();
        KiProbelaufPort port = (KiProbelaufPort) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{KiProbelaufPort.class}, (proxy, methode, args) -> switch (methode.getName()) {
                    case "auswerten" -> new ch.urinet.archiv.ki.domain.KiProbelauf.Auswertung(lauf,
                            ch.urinet.archiv.ki.domain.KiProbelauf.Status.ABGEBROCHEN,
                            20, 20, 0, 1, true, false, false, true, felder);
                    case "annahmeProtokollieren" -> {
                        protokoll.add(args);
                        yield null;
                    }
                    default -> throw new AssertionError(methode.getName());
                });
        var verwaltung = new KiProbelaufVerwaltung(port, konfiguration(false));
        assertThatThrownBy(() -> verwaltung.abnahmeVerifizieren(lauf.toString(), List.of(), "test"))
                .isInstanceOf(FachFehler.class);
        assertThatThrownBy(() -> verwaltung.abnahmeVerifizieren(lauf.toString(), List.of("falsch"), "test"))
                .isInstanceOf(FachFehler.class);
        assertThatThrownBy(() -> verwaltung.abnahmeVerifizieren(lauf.toString(),
                List.of("zusatz.feld", "zusatz.feld"), "test")).isInstanceOf(FachFehler.class);
        verwaltung.abnahmeVerifizieren(lauf.toString(), List.of("zusatz.feld"), "test");
        assertThat(protokoll).hasSize(1);
        assertThat(protokoll.getFirst()[2]).isEqualTo(List.of("zusatz.feld"));
        felder.set(1, fehlend);
        assertThatThrownBy(() -> verwaltung.abnahmeVerifizieren(lauf.toString(), List.of("zusatz.feld"), "test"))
                .isInstanceOf(FachFehler.class);
        assertThat(protokoll).hasSize(1);
        felder.set(1, ch.urinet.archiv.ki.domain.KiProbelauf.FeldAuswertung
                .auswerten("zusatz.feld", 0, 0, 20, 0));
        verwaltung.abnahmeVerifizieren(lauf.toString(), List.of("zusatz.feld"), "test");
        assertThat(protokoll).hasSize(2);
        felder.set(1, ch.urinet.archiv.ki.domain.KiProbelauf.FeldAuswertung
                .auswerten("zusatz.feld", 0, 0, 20, 0, 20));
        assertThatThrownBy(() -> verwaltung.abnahmeVerifizieren(lauf.toString(), List.of("zusatz.feld"), "test"))
                .isInstanceOf(FachFehler.class);
        felder.removeFirst();
        felder.set(0, nichtBeurteilt);
        assertThatThrownBy(() -> verwaltung.abnahmeVerifizieren(lauf.toString(), List.of("zusatz.feld"), "test"))
                .isInstanceOf(FachFehler.class);
        assertThat(protokoll).hasSize(2);
    }

    private static KonfigurationLesen konfiguration(boolean kiFreigegeben) {
        Konfiguration abbild = new Konfiguration(1, null, List.of(), List.of(), List.of(),
                new Konfiguration.KiTexte("", "", kiFreigegeben));
        return () -> abbild;
    }
}
