package ch.urinet.archiv.spike.golden;

import ch.urinet.archiv.ki.domain.ArtEintrag;
import ch.urinet.archiv.ki.domain.ErfassungMandant;
import ch.urinet.archiv.ki.domain.QrHinweis;
import ch.urinet.archiv.ki.domain.Rohvorschlag;
import ch.urinet.archiv.ki.domain.Vorschlag;
import ch.urinet.archiv.ki.domain.VorschlagNachbearbeitung;
import ch.urinet.archiv.spike.golden.Erwartung.Mandant;
import ch.urinet.archiv.spike.golden.MetadatenVorschlag.Sicherheit;
import ch.urinet.archiv.spike.golden.SwissQrLeser.QrDaten;
import ch.urinet.archiv.spike.golden.Vergleich.Feld;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public final class Nachbearbeitung {
    public record Ergebnis(String art, LocalDate datum, String partner, String partnerIban, BigDecimal betrag,
                           String waehrung, String belegnummer, String richtung, LocalDate faelligkeit,
                           String vertraulichkeit, boolean mandantIstAussteller, Map<Feld, Double> sicherheit,
                           String artRoh, double artRohSicherheit, boolean umgestuft, String umstufungGrund,
                           boolean datumNachEingang, String partnerUid, String qrReferenz,
                           Map<String, String> herkunft, QrHinweis qr, Vorschlag backendVorschlag) {
    }

    public static final String FASSUNG = "nb-2026-12-18";

    private Nachbearbeitung() {
    }

    public static Ergebnis bearbeite(MetadatenVorschlag v, Optional<QrDaten> qr, String text, Mandant mandant,
                                     List<Dokumentarten.Art> arten, List<String> eigeneArten, LocalDate eingang) {
        Sicherheit s = v.sicherheit();
        Map<ch.urinet.archiv.ki.domain.Feld, BigDecimal> sicherheit =
                new EnumMap<>(ch.urinet.archiv.ki.domain.Feld.class);
        if (s != null) {
            setze(sicherheit, ch.urinet.archiv.ki.domain.Feld.ART, s.art());
            setze(sicherheit, ch.urinet.archiv.ki.domain.Feld.TITEL, s.titel());
            setze(sicherheit, ch.urinet.archiv.ki.domain.Feld.DATUM, s.datum());
            setze(sicherheit, ch.urinet.archiv.ki.domain.Feld.PARTNER, s.partnerName());
            setze(sicherheit, ch.urinet.archiv.ki.domain.Feld.BELEGNUMMER, s.belegnummer());
            setze(sicherheit, ch.urinet.archiv.ki.domain.Feld.RICHTUNG, s.richtung());
            setze(sicherheit, ch.urinet.archiv.ki.domain.Feld.BETRAG, s.betrag());
            setze(sicherheit, ch.urinet.archiv.ki.domain.Feld.WAEHRUNG, s.waehrung());
            setze(sicherheit, ch.urinet.archiv.ki.domain.Feld.FAELLIGKEIT, s.faelligkeit());
            setze(sicherheit, ch.urinet.archiv.ki.domain.Feld.VERTRAULICHKEIT, s.vertraulichkeit());
        }
        String artRoh = v.art() == null ? null : v.art().name();
        Rohvorschlag roh = new Rohvorschlag(artRoh, v.titel(), v.datum(), v.partnerName(), v.partnerUid(),
                v.partnerIban(), v.partnerEmail(), v.belegnummer(), v.richtung() == null ? null : v.richtung().name(),
                v.betrag(), v.waehrung(), v.faelligkeit(), v.qrReferenz(),
                v.vertraulichkeit() == null ? null : v.vertraulichkeit().name(), v.tags(), sicherheit);
        ErfassungMandant m = new ErfassungMandant(mandant.name(), mandant.uid(), mandant.ibans(), Set.copyOf(eigeneArten));
        List<ArtEintrag> eintraege = arten.stream().map(a -> art(a, eigeneArten)).toList();
        Vorschlag ergebnis = VorschlagNachbearbeitung.bearbeite(roh, qr.map(QrDaten::backend), text, m, eintraege, eingang);
        Map<Feld, Double> vergleich = new EnumMap<>(Feld.class);
        vergleich.put(Feld.ART, ergebnis.sicherheit(ch.urinet.archiv.ki.domain.Feld.ART).doubleValue());
        vergleich.put(Feld.DATUM, ergebnis.sicherheit(ch.urinet.archiv.ki.domain.Feld.DATUM).doubleValue());
        vergleich.put(Feld.PARTNER, ergebnis.sicherheit(ch.urinet.archiv.ki.domain.Feld.PARTNER).doubleValue());
        vergleich.put(Feld.BETRAG, ergebnis.sicherheit(ch.urinet.archiv.ki.domain.Feld.BETRAG).doubleValue());
        vergleich.put(Feld.BELEGNUMMER, ergebnis.sicherheit(ch.urinet.archiv.ki.domain.Feld.BELEGNUMMER).doubleValue());
        return new Ergebnis(ergebnis.art(), ergebnis.datum(), ergebnis.partnerName(), ergebnis.partnerIban(),
                ergebnis.betrag(), ergebnis.waehrung(), ergebnis.belegnummer(), ergebnis.richtung(),
                ergebnis.faelligkeit(), ergebnis.vertraulichkeit(), ergebnis.mandantIstAussteller(), vergleich,
                artRoh, wert(s == null ? null : s.art()), ergebnis.umstufung() != null, ergebnis.umstufung(),
                ergebnis.datum() != null && ergebnis.datum().isAfter(eingang), ergebnis.partnerUid(),
                ergebnis.qrReferenz(), ergebnis.herkunft(), ergebnis.qr(), ergebnis);
    }

    private static ArtEintrag art(Dokumentarten.Art a, List<String> eigeneArten) {
        List<String> muster = switch (a.code()) {
            case "AUSGANGSRECHNUNG" -> List.of("^\\d{4}-\\d{3}$", "^R\\d{4}$");
            case "OFFERTE" -> List.of("^O-\\d{4}-\\d{3}$");
            case "LIEFERANTENBELEG" -> List.of("^F\\d{4}$");
            default -> List.of();
        };
        String fremd = switch (a.code()) {
            case "AUSGANGSRECHNUNG", "OFFERTE" -> "LIEFERANTENBELEG";
            default -> null;
        };
        return new ArtEintrag(a.code(), a.name(), null, a.vertraulichkeit(), List.of("finanz"),
                eigeneArten.contains(a.code()), true, muster, fremd,
                "LIEFERANTENBELEG".equals(a.code()) ? "QUITTUNG" : null, List.of(), null, 0,
                null, Map.of(), List.of());
    }

    private static void setze(Map<ch.urinet.archiv.ki.domain.Feld, BigDecimal> werte,
                              ch.urinet.archiv.ki.domain.Feld feld, Double wert) {
        if (wert != null && Double.isFinite(wert)) {
            werte.put(feld, BigDecimal.valueOf(wert));
        }
    }

    private static double wert(Double wert) {
        if (wert == null || !Double.isFinite(wert) || wert < 0) {
            return 0;
        }
        return Math.min(1, BigDecimal.valueOf(wert).setScale(4, java.math.RoundingMode.DOWN).doubleValue());
    }

}
