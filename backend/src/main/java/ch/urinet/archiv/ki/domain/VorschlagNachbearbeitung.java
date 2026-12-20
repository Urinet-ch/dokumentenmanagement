package ch.urinet.archiv.ki.domain;

import ch.urinet.archiv.gemeinsam.domain.Normalisierer;
import ch.urinet.archiv.gemeinsam.domain.RegexZeitgrenze;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Nachbearbeitung des KI-Vorschlags (design.md «KI», Nachbearbeitung), Fassung {@value #FASSUNG} aus dem Golden-Lauf
 * ({@code spikes/golden-lauf}, {@code Nachbearbeitung}) mit R3, E1, E2, E3 und der Produkt-Regel A1:
 * Swiss QR Code vor KI (Req 7.11), Belegnummer-Muster nur bei eigenem Beleg (Req 7.5, 7.12), Vertraulichkeit mit dem
 * Standard der Art (Req 7.2), Sicherheiten zwischen 0 und 1 (Req 7.6). Abweichend vom Spike gilt die
 * Standard-Vertraulichkeit der End-Art immer (der Spike nahm den Wert des Modells, ausser bei Umstufung), und eine Art
 * ausserhalb der Liste des Mandanten wird verworfen; beide betreffen keine im Gate gemessenen Felder.
 */
public final class VorschlagNachbearbeitung {

    /** Fassung der Regeln wie im Gate-Lauf nach Aufgabe 3.8; A1 senkt nur Sicherheiten und zählt nicht dazu. */
    public static final String FASSUNG = "nb-2026-11-12";
    public static final String GRUND_QR = "QR";
    public static final String GRUND_E2 = "E2";
    /** A1 (Auflage Gate 0): unter der Schwelle (Startwert 0.8), also immer «bitte prüfen». */
    public static final BigDecimal BELEGNUMMER_HOECHSTENS = new BigDecimal("0.7");
    private static final BigDecimal ZAHLUNGSPFLICHTIGER_HOECHSTENS = new BigDecimal("0.7");

    static final int KOPF_FUSS_ZEILEN = 10;
    static final BigDecimal UMSTUFUNG_SICHERHEIT = new BigDecimal("0.5");
    /** {@code NUMERIC(12,2)} der Spalte {@code dokument_finanz.betrag}. */
    static final int BETRAG_STELLEN_VOR_KOMMA = 10;

    private VorschlagNachbearbeitung() {
    }

    /**
     * @param text    Volltext des Belegs, Seiten durch Seitenvorschub getrennt (für Kopf und Fuss)
     * @param arten   Dokumentarten des Mandanten mit Standard-Vertraulichkeit
     * @param eingang Eingangsdatum (Europe/Zurich), für R3
     */
    public static Vorschlag bearbeite(Rohvorschlag v, Optional<QrDaten> qr, String text, ErfassungMandant mandant,
                                      List<ArtEintrag> arten, LocalDate eingang) {
        return bearbeiteMitProtokoll(v, qr, text, mandant, arten, List.of(), eingang,
                Merkmale.Frist.cpu(Duration.ofMillis(100))).vorschlag();
    }

    public record Ergebnis(Vorschlag vorschlag, List<Integer> abgebrochen, boolean artAusRohvorschlag) {
        public Ergebnis {
            abgebrochen = List.copyOf(abgebrochen);
        }
    }

    public static Ergebnis bearbeiteMitProtokoll(Rohvorschlag v, Optional<QrDaten> qr, String text,
                                                  ErfassungMandant mandant, List<ArtEintrag> arten,
                                                  List<KiKlassifikation> klassifikationen, LocalDate eingang,
                                                  Merkmale.Frist frist) {
        return bearbeiteMitProtokoll(v, qr, text, mandant, arten, klassifikationen, eingang, frist, false);
    }

    public static Ergebnis bearbeiteMitProtokoll(Rohvorschlag v, Optional<QrDaten> qr, String text,
                                                  ErfassungMandant mandant, List<ArtEintrag> arten,
                                                  List<KiKlassifikation> klassifikationen, LocalDate eingang,
                                                  Merkmale.Frist frist, boolean lokalerVorschlag) {
        return bearbeiteMitProtokoll(v, qr, text, mandant, arten, klassifikationen, eingang, frist, lokalerVorschlag,
                arten.stream().anyMatch(a -> a.gruppen().contains("finanz")));
    }

    public static Ergebnis bearbeiteMitProtokoll(Rohvorschlag v, Optional<QrDaten> qr, String text,
                                                  ErfassungMandant mandant, List<ArtEintrag> arten,
                                                  List<KiKlassifikation> klassifikationen, LocalDate eingang,
                                                  Merkmale.Frist frist, boolean lokalerVorschlag,
                                                  boolean finanzartAktiv) {
        Map<Feld, BigDecimal> sicherheit = new EnumMap<>(Feld.class);
        for (Feld f : Feld.values()) {
            if (!f.mitSicherheit()) {
                continue;
            }
            sicherheit.put(f, sicherheitBegrenzen(v.sicherheit().get(f)));
        }

        String art = v.art();
        String artRoh = art;
        LocalDate datum = datum(v.datum());
        // R3: ein Beleg kann nicht nach seinem Eingang datiert sein; der gleiche Tag ist zulässig
        if (datum == null || datum.isAfter(eingang)) {
            sicherheit.put(Feld.DATUM, BigDecimal.ZERO);
        }
        BigDecimal betrag = betrag(v.betrag());
        if (v.betrag() != null && betrag == null) {
            sicherheit.put(Feld.BETRAG, BigDecimal.ZERO);
        }
        // E1: Betrag 0 des Modells heisst «kein Betrag»; ein QR-Betrag (auch 0.00) setzt ihn unten wieder (Req 7.11)
        if (betrag != null && betrag.signum() == 0) {
            betrag = null;
        }
        String waehrung = v.waehrung();
        String partner = v.partnerName();
        String partnerUid = v.partnerUid();
        String partnerIban = v.partnerIban();
        String qrReferenz = v.qrReferenz();
        // E3: eine Belegnummer nur aus Nullen («0», «000») ist keine Belegnummer
        String belegnummer = leer(v.belegnummer()) || v.belegnummer().strip().matches("0+") ? null
                : v.belegnummer().strip();
        LocalDate faelligkeit = datum(v.faelligkeit());
        if (faelligkeit == null) {
            sicherheit.put(Feld.FAELLIGKEIT, leer(v.faelligkeit()) ? sicherheit.get(Feld.FAELLIGKEIT) : BigDecimal.ZERO);
        }
        Map<String, String> herkunft = new LinkedHashMap<>();

        // Ungültiger Code (Spec 14, Req 1.3, 1.7): Zahlteil vorhanden, aber nichts davon gilt als sicher
        boolean qrUngueltig = qr.isPresent() && !qr.get().gueltig();
        Optional<QrDaten> qrGueltig = qr.filter(QrDaten::gueltig);
        QrHinweis qrHinweis = null;
        QrCodeWerte qrCode = null;
        if (qrUngueltig) {
            QrDaten q = qr.get();
            qrHinweis = new QrHinweis(false, q.pruefergebnis().grund(), q.anzahl());
            if (leer(waehrung) && ("CHF".equals(q.waehrung()) || "EUR".equals(q.waehrung()))) {
                waehrung = q.waehrung();
                if (lokalerVorschlag) {
                    herkunft.put("waehrung", "QR");
                }
            }
            if (!leer(q.waehrung())) {
                sicherheit.put(Feld.WAEHRUNG, BigDecimal.ZERO);
            }
            if (betrag == null && betrag(q.betrag()) != null) {
                betrag = betrag(q.betrag());
                if (lokalerVorschlag) {
                    herkunft.put("betrag", "QR");
                }
            }
            if (q.betrag() != null || q.betragUngueltig()) {
                sicherheit.put(Feld.BETRAG, BigDecimal.ZERO);
            }
            if (leer(qrReferenz) && !leer(q.referenz())) {
                qrReferenz = q.referenz();
                if (lokalerVorschlag) {
                    herkunft.put("qrReferenz", "QR");
                }
            }
            if (!leer(q.referenz())) {
                sicherheit.put(Feld.QR_REFERENZ, BigDecimal.ZERO);
            }
            // Das Konto des ungültigen Codes bleibt aussen vor; der Name gilt nur als Partner, wenn er nicht der eigene ist
            if (!leer(q.zahlungsempfaenger())) {
                if (leer(partner) && !kompakt(q.zahlungsempfaenger()).equals(kompakt(mandant.name()))) {
                    partner = q.zahlungsempfaenger();
                    if (lokalerVorschlag) {
                        herkunft.put("partnerName", "QR");
                        // Partnerangaben stammen zusammen aus einer Quelle (Spec 09, Req 17.5)
                        partnerIban = null;
                    }
                }
                sicherheit.put(Feld.PARTNER, BigDecimal.ZERO);
            }
            if (q.pruefergebnis().grund() == QrErgebnis.Grund.QR_LAENGE) {
                for (Feld feld : List.of(Feld.BETRAG, Feld.WAEHRUNG, Feld.QR_REFERENZ, Feld.PARTNER)) {
                    sicherheit.put(feld, BigDecimal.ZERO);
                }
            }
        }
        boolean qrVomMandant = qrGueltig.isPresent() && enthaeltIban(mandant, qrGueltig.get().iban());
        if (qrGueltig.isPresent()) {
            QrDaten q = qrGueltig.get();
            qrCode = new QrCodeWerte(q.iban(), q.referenztyp(), q.referenz(), q.betrag(), q.waehrung());
            waehrung = q.waehrung();
            sicherheit.put(Feld.WAEHRUNG, BigDecimal.ONE);
            herkunft.put(Feld.WAEHRUNG.schluessel(), "QR");
            if (betrag(q.betrag()) != null) {
                betrag = betrag(q.betrag());
                sicherheit.put(Feld.BETRAG, BigDecimal.ONE);
                herkunft.put(Feld.BETRAG.schluessel(), "QR");
            }
            if (q.referenz() != null) {
                qrReferenz = q.referenz();
                sicherheit.put(Feld.QR_REFERENZ, BigDecimal.ONE);
                herkunft.put(Feld.QR_REFERENZ.schluessel(), "QR");
            }
            // Zahlungsempfänger ist nur bei fremden Belegen die Gegenpartei
            if (!qrVomMandant && (!lokalerVorschlag || !leer(q.zahlungsempfaenger()))) {
                partner = q.zahlungsempfaenger();
                partnerIban = q.iban();
                sicherheit.put(Feld.PARTNER, BigDecimal.ONE);
                if (!leer(partner)) {
                    herkunft.put(Feld.PARTNER.schluessel(), "QR");
                }
                if (!leer(partnerIban)) {
                    herkunft.put("partnerIban", "QR");
                }
            }
            if (q.anzahl() > 1) {
                qrHinweis = new QrHinweis(true, QrErgebnis.Grund.QR_MEHRERE, q.anzahl());
                sicherheit.put(Feld.BETRAG, BigDecimal.ZERO);
                sicherheit.put(Feld.QR_REFERENZ, BigDecimal.ZERO);
            }
        }

        Rechnungsinformationen s1 = qrGueltig.map(QrDaten::pruefergebnis)
                .flatMap(e -> Rechnungsinformationen.parse(e.rechnungsinformationen())).orElse(null);
        if (s1 != null) {
            String textOhneS1 = text == null ? null : text.replaceAll("(?m)//S1/[^\\r\\n\\f]*", "");
            if (!leer(s1.belegnummer()) && !s1.belegnummer().matches("0+")) {
                belegnummer = s1.belegnummer();
                sicherheit.put(Feld.BELEGNUMMER, imText(textOhneS1, Pattern.quote(belegnummer))
                        ? BigDecimal.ONE : BELEGNUMMER_HOECHSTENS);
                herkunft.put(Feld.BELEGNUMMER.schluessel(), "QR_S1");
            }
            if (s1.belegdatum() != null) {
                datum = s1.belegdatum();
                BigDecimal datumSicherheit = datum.isAfter(eingang) ? BigDecimal.ZERO
                        : datumImText(textOhneS1, datum) ? BigDecimal.ONE : BELEGNUMMER_HOECHSTENS;
                sicherheit.put(Feld.DATUM, datumSicherheit);
                herkunft.put(Feld.DATUM.schluessel(), "QR_S1");
                if (s1.faelligkeit() != null && (qrGueltig.orElseThrow().betrag() == null
                        || qrGueltig.orElseThrow().betrag().signum() != 0)) {
                    faelligkeit = s1.faelligkeit();
                    sicherheit.put(Feld.FAELLIGKEIT, datumSicherheit);
                    herkunft.put(Feld.FAELLIGKEIT.schluessel(), "QR_S1");
                }
            }
        }

        // Vorrang: Ein QR-Code mit fremder IBAN schliesst den Mandanten als Aussteller aus, auch bei eigener UID im Kopf
        boolean qrFremd = qrGueltig.isPresent() && !qrVomMandant;
        boolean eigeneS1Uid = s1 != null && !leer(s1.uid()) && !leer(mandant.uid())
                && Normalisierer.uid(s1.uid()).equals(Normalisierer.uid(mandant.uid()));
        boolean aussteller = !qrFremd && (qrVomMandant || kopfOderFussEnthaeltKennung(text, mandant));
        if (aussteller && qrGueltig.isPresent() && qrGueltig.get().pruefergebnis() != null) {
            String zahlungspflichtiger = qrGueltig.get().pruefergebnis().zahlungspflichtiger();
            if (!leer(zahlungspflichtiger)) {
                partner = zahlungspflichtiger;
                if (lokalerVorschlag) {
                    partnerUid = null;
                    partnerIban = null;
                }
                if (!leer(partnerUid) && !leer(mandant.uid())
                        && !Normalisierer.uid(mandant.uid()).isEmpty()
                        && Normalisierer.uid(partnerUid).equals(Normalisierer.uid(mandant.uid()))) {
                    partnerUid = null;
                }
                if (!leer(partnerIban) && enthaeltIban(mandant, partnerIban)) {
                    partnerIban = null;
                }
                sicherheit.put(Feld.PARTNER, zahlungspflichtiger.length() == 70
                        ? ZAHLUNGSPFLICHTIGER_HOECHSTENS : BigDecimal.ONE);
                herkunft.put(Feld.PARTNER.schluessel(), "QR");
            }
        }
        if (qrFremd && s1 != null && s1.uid() != null && !eigeneS1Uid
                && (!lokalerVorschlag || "QR".equals(herkunft.get("partnerName")))) {
            partnerUid = s1.uid();
            herkunft.put("partnerUid", "QR_S1");
        }
        boolean musterGesetzt = false;
        List<Integer> abgebrochen = new ArrayList<>();
        if (aussteller && belegnummer != null
                && (!lokalerVorschlag || artRoh == null || aktiv(arten, artRoh))) {
            List<ArtMuster> muster = muster(arten);
            for (int i = 0; i < muster.size(); i++) {
                ArtMuster m = muster.get(i);
                if (!aktiv(arten, m.art())) {
                    continue;
                }
                Merkmale.MusterErgebnis ergebnis = Merkmale.musterTrifft(m.muster(), belegnummer, frist, frist.ende());
                if (ergebnis.abgebrochen()) {
                    abgebrochen.add(i + 1);
                    continue;
                }
                if (ergebnis.trifftZu()) {
                    art = m.art();
                    sicherheit.put(Feld.ART, BigDecimal.ONE);
                    musterGesetzt = true;
                }
            }
        }
        if (aussteller && qrGueltig.isPresent()) {
            QrDaten q = qrGueltig.orElseThrow();
            ArtEintrag artMitMuster = art(arten, art).orElse(null);
            if ("QRR".equals(q.referenztyp()) && q.referenz() != null && q.referenz().length() == 27
                    && artMitMuster != null && artMitMuster.selbstAusgestellt()
                    && artMitMuster.qrReferenzMuster() != null) {
                int qrMusterNr = muster(arten).size() + 1;
                RegexZeitgrenze.Ergebnis ergebnis = Merkmale.musterGruppen(artMitMuster.qrReferenzMuster(),
                        q.referenz().substring(0, 26), List.of("jahr", "nr"), frist, frist.ende());
                if (ergebnis.abgebrochen()) {
                    abgebrochen.add(qrMusterNr);
                } else if (ergebnis.trifft()) {
                    boolean passend = false;
                    boolean abbruch = false;
                    List<ArtMuster> alleMuster = muster(arten);
                    for (int i = 0; belegnummer != null && i < alleMuster.size(); i++) {
                        ArtMuster m = alleMuster.get(i);
                        if (!m.art().equals(artMitMuster.code())) {
                            continue;
                        }
                        RegexZeitgrenze.Ergebnis nummer = Merkmale.musterGruppen(m.muster(), belegnummer,
                                List.of("jahr", "nr"), frist, frist.ende());
                        if (nummer.abgebrochen()) {
                            abgebrochen.add(i + 1);
                            abbruch = true;
                        } else if (nummer.trifft() && nummer.gruppen().size() == 2
                                && nummer.gruppen().equals(ergebnis.gruppen())) {
                            passend = true;
                            break;
                        }
                    }
                    if (passend) {
                        sicherheit.put(Feld.BELEGNUMMER, BigDecimal.ONE);
                        musterGesetzt = true;
                    } else if (!abbruch) {
                        sicherheit.put(Feld.BELEGNUMMER,
                                sicherheit.get(Feld.BELEGNUMMER).min(BELEGNUMMER_HOECHSTENS));
                    }
                }
            }
        }
        // Eigene Art ohne Kennung des Mandanten: bei fremdem QR umstufen, sonst unverändert (Req 7.12) und prüfen lassen
        String umstufung = null;
        if (!aussteller && art != null && art(arten, art).map(ArtEintrag::selbstAusgestellt).orElse(false)) {
            String ziel = art(arten, art).map(ArtEintrag::fremdbelegArt).orElse(null);
            if (qrFremd && ziel != null && aktiv(arten, ziel)) {
                art = ziel;
                sicherheit.put(Feld.ART, UMSTUFUNG_SICHERHEIT);
                umstufung = GRUND_QR;
            } else {
                sicherheit.put(Feld.ART, BigDecimal.ZERO);
            }
        }
        // E2: Lieferantenbeleg ohne QR, ohne IBAN und ohne Fälligkeit ist meist ein bezahlter Beleg
        String ohneZahlungsdatenArt = art(arten, artRoh).map(ArtEintrag::ohneZahlungsdatenArt).orElse(null);
        if (!musterGesetzt && artRoh != null && artRoh.equals(art) && ohneZahlungsdatenArt != null
                && qr.isEmpty() && leer(partnerIban) && faelligkeit == null
                && aktiv(arten, ohneZahlungsdatenArt)) {
            art = ohneZahlungsdatenArt;
            sicherheit.put(Feld.ART, UMSTUFUNG_SICHERHEIT);
            umstufung = GRUND_E2;
        }
        if (qrUngueltig) {
            sicherheit.put(Feld.ART, BigDecimal.ZERO);
        }
        // A1: Belegnummern ohne Muster des ausstellenden Mandanten immer prüfen lassen
        if (!musterGesetzt && !"QR_S1".equals(herkunft.get(Feld.BELEGNUMMER.schluessel()))
                && sicherheit.get(Feld.BELEGNUMMER).compareTo(BELEGNUMMER_HOECHSTENS) > 0) {
            sicherheit.put(Feld.BELEGNUMMER, BELEGNUMMER_HOECHSTENS);
        }

        String endArt = art;
        Optional<String> standard = arten.stream().filter(a -> a.code().equals(endArt))
                .map(ArtEintrag::vertraulichkeit).findFirst();
        // Eine Art ausserhalb der Liste des Mandanten (z. B. inaktiv) ist kein Vorschlag
        if (art != null && standard.isEmpty()) {
            art = null;
            sicherheit.put(Feld.ART, BigDecimal.ZERO);
        }
        // Req 7.2: vorbelegt mit der Standard-Vertraulichkeit der vorgeschlagenen Art, nie mit dem Wert des Modells;
        // ohne Art keine Vorbelegung (das Dokument gilt bis zur Bestätigung als PERSONAL)
        String vertraulichkeit = standard.orElse(null);
        sicherheit.put(Feld.VERTRAULICHKEIT, sicherheit.get(Feld.ART));
        if (!finanzartAktiv) {
            finanzwerteEntfernen(sicherheit);
            partnerIban = null;
            belegnummer = null;
            qrReferenz = null;
            betrag = null;
            waehrung = null;
            faelligkeit = null;
            herkunft.remove(Feld.BELEGNUMMER.schluessel());
            herkunft.remove(Feld.FAELLIGKEIT.schluessel());
            herkunft.remove(Feld.BETRAG.schluessel());
            herkunft.remove(Feld.WAEHRUNG.schluessel());
            herkunft.remove(Feld.QR_REFERENZ.schluessel());
            herkunft.remove("partnerIban");
        }
        Map<String, Object> dynamischeWerte = dynamischeWerte(v, art(arten, art).orElse(null), klassifikationen);
        Map<String, BigDecimal> dynamischeSicherheit = new LinkedHashMap<>();
        dynamischeWerte.keySet().forEach(feld -> dynamischeSicherheit.put(feld,
                sicherheitBegrenzen(v.dynamischeSicherheit().get(feld))));
        Vorschlag vorschlag = new Vorschlag(art, leer(v.titel()) ? null : v.titel().strip(), datum, partner,
                partnerUid, partnerIban, v.partnerEmail(), belegnummer,
                lokalerVorschlag && !finanzartAktiv ? null : v.richtung(), betrag, waehrung,
                faelligkeit, qrReferenz, vertraulichkeit, v.tags(), sicherheit, aussteller, umstufung,
                dynamischeWerte, dynamischeSicherheit, herkunft, List.of(), v.steuerVorschlaege(), qrHinweis, qrCode);
        return new Ergebnis(vorschlag, abgebrochen, art != null && !musterGesetzt && umstufung == null);
    }

    private record ArtMuster(String muster, String art) {
    }

    private static List<ArtMuster> muster(List<ArtEintrag> arten) {
        List<ArtMuster> muster = new ArrayList<>();
        for (ArtEintrag art : arten) {
            for (String regex : art.belegnummerMuster()) {
                muster.add(new ArtMuster(regex, art.code()));
            }
        }
        return muster;
    }

    private static Optional<ArtEintrag> art(List<ArtEintrag> arten, String code) {
        return code == null ? Optional.empty() : arten.stream().filter(a -> a.code().equals(code)).findFirst();
    }

    private static void finanzwerteEntfernen(Map<Feld, BigDecimal> sicherheit) {
        for (Feld feld : List.of(Feld.BELEGNUMMER, Feld.RICHTUNG, Feld.BETRAG, Feld.WAEHRUNG, Feld.FAELLIGKEIT,
                Feld.QR_REFERENZ)) {
            sicherheit.remove(feld);
        }
    }

    private static Map<String, Object> dynamischeWerte(Rohvorschlag roh, ArtEintrag art,
                                                        List<KiKlassifikation> klassifikationen) {
        if (art == null) {
            return Map.of();
        }
        Map<String, Object> werte = new LinkedHashMap<>();
        for (Map.Entry<String, Object> eintrag : roh.dynamischeWerte().entrySet()) {
            String feld = eintrag.getKey();
            Object wert = eintrag.getValue();
            if (feld.startsWith("zusatz.")) {
                if (wert != null
                        && art.kiFelder().contains(feld.substring("zusatz.".length()))
                        && !feld.equals("zusatz.zugriff") && !feld.equals("zusatz.veroeffentlicht")
                        && typPasst(art.zusatzFeldTypen().get(feld.substring("zusatz.".length())), wert)) {
                    werte.put(feld, wert);
                }
                continue;
            }
            if (!feld.startsWith("klassifikationen.")) {
                continue;
            }
            String code = feld.substring("klassifikationen.".length());
            if (!art.klassifikationen().contains(code)) {
                continue;
            }
            KiKlassifikation klassifikation = klassifikationen.stream()
                    .filter(k -> k.code().equals(code)).findFirst().orElse(null);
            if (klassifikation != null && klassifikationWertGueltig(klassifikation, wert)) {
                werte.put(feld, wert);
            }
        }
        return Map.copyOf(werte);
    }

    private static boolean typPasst(String typ, Object wert) {
        return switch (typ == null ? "" : typ) {
            case "string", "date" -> wert instanceof String;
            case "integer" -> wert instanceof Number zahl
                    && new BigDecimal(zahl.toString()).stripTrailingZeros().scale() <= 0;
            case "number" -> wert instanceof Number;
            case "boolean" -> wert instanceof Boolean;
            case "array" -> wert instanceof Collection<?>;
            case "object" -> wert instanceof Map<?, ?>;
            default -> true;
        };
    }

    private static boolean klassifikationWertGueltig(KiKlassifikation klassifikation, Object wert) {
        List<String> erlaubt = klassifikation.werte().stream().filter(KiKlassifikation.Wert::aktiv)
                .map(KiKlassifikation.Wert::code).toList();
        if (klassifikation.mehrfach() && wert instanceof List<?> mehrere) {
            return !mehrere.isEmpty() && mehrere.stream().allMatch(v -> v instanceof String code && erlaubt.contains(code));
        }
        return !klassifikation.mehrfach() && wert instanceof String code && erlaubt.contains(code);
    }

    /** Eine Regel setzt nur eine Art, die beim Mandanten aktiv ist; sonst bleibt die bisherige Art. */
    private static boolean aktiv(List<ArtEintrag> arten, String code) {
        return arten.stream().anyMatch(a -> a.code().equals(code));
    }

    static String kompakt(String s) {
        return s == null ? "" : s.replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
    }

    static boolean enthaeltIban(ErfassungMandant m, String iban) {
        String gesucht = kompakt(iban);
        return m.ibans().stream().map(VorschlagNachbearbeitung::kompakt).anyMatch(gesucht::equals);
    }

    /**
     * Eigene UID oder IBAN im Kopf- oder Fussbereich einer Seite (Seiten durch Seitenvorschub getrennt): erste und
     * letzte 10 nicht leere Zeilen; Seiten mit bis zu 20 nicht leeren Zeilen zählen ganz.
     */
    static boolean kopfOderFussEnthaeltKennung(String text, ErfassungMandant m) {
        if (text == null) {
            return false;
        }
        for (String seite : text.split("\f")) {
            List<String> zeilen = seite.lines().filter(z -> !z.isBlank()).toList();
            List<String> bereich = zeilen.size() <= 2 * KOPF_FUSS_ZEILEN ? zeilen
                    : Stream.concat(zeilen.subList(0, KOPF_FUSS_ZEILEN).stream(),
                    zeilen.subList(zeilen.size() - KOPF_FUSS_ZEILEN, zeilen.size()).stream()).toList();
            if (enthaeltKennung(String.join("\n", bereich), m)) {
                return true;
            }
        }
        return false;
    }

    private static boolean enthaeltKennung(String text, ErfassungMandant m) {
        String kompakt = kompakt(text);
        boolean iban = m.ibans().stream().map(VorschlagNachbearbeitung::kompakt)
                .anyMatch(i -> !i.isEmpty() && kompakt.contains(i));
        boolean uid = m.uid() != null && !m.uid().isBlank() && kompakt.contains(kompakt(m.uid()));
        return iban || uid;
    }

    /**
     * Betrag auf zwei Stellen, nur innerhalb von {@code NUMERIC(12,2)}; sonst {@code null}. Geprüft wird über Stellenzahl
     * und Exponent, bevor {@code setScale} rechnet: {@code 1E300000000} oder {@code 1E-300000000} würden sonst riesige
     * Zahlen erzeugen (OutOfMemoryError). Ein Betrag unter einem halben Rappen ergibt 0 (E1 macht ihn leer).
     */
    static BigDecimal betrag(BigDecimal d) {
        if (d == null || d.signum() == 0) {
            return d == null ? null : d.setScale(2, RoundingMode.HALF_UP);
        }
        long stellenVorKomma = (long) d.precision() - d.scale();
        if (stellenVorKomma > BETRAG_STELLEN_VOR_KOMMA) {
            return null;
        }
        if (stellenVorKomma < -2) {
            return BigDecimal.ZERO.setScale(2);
        }
        BigDecimal b = d.setScale(2, RoundingMode.HALF_UP);
        return b.precision() - b.scale() > BETRAG_STELLEN_VOR_KOMMA ? null : b;
    }

    /** Sicherheit zwischen 0 und 1, auf 4 Stellen abgeschnitten (ändert keinen Vergleich mit den Schwellen). */
    public static BigDecimal sicherheitBegrenzen(BigDecimal d) {
        if (d == null || d.signum() < 0 || (d.signum() > 0 && (long) d.precision() - d.scale() < -4)) {
            return BigDecimal.ZERO;
        }
        if (d.compareTo(BigDecimal.ONE) > 0) {
            return BigDecimal.ONE;
        }
        return d.scale() > 4 ? d.setScale(4, RoundingMode.DOWN) : d;
    }

    private static boolean leer(String s) {
        return s == null || s.isBlank() || "null".equalsIgnoreCase(s.strip());
    }

    private static boolean imText(String text, String muster) {
        return text != null && Pattern.compile("(?<![\\p{L}\\p{N}])(?<![\\p{L}\\p{N}][./'\\-])"
                + muster + "(?![\\p{L}\\p{N}])(?![./'\\-][\\p{L}\\p{N}])",
                Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(text).find();
    }

    private static boolean datumImText(String text, LocalDate datum) {
        boolean numerisch = Stream.of("d.M.uuuu", "dd.M.uuuu", "d.MM.uuuu", "dd.MM.uuuu",
                        "d.M.uu", "dd.M.uu", "d.MM.uu", "dd.MM.uu",
                        "d/M/uuuu", "dd/MM/uuuu", "uuuu-MM-dd")
                .map(muster -> datum.format(DateTimeFormatter.ofPattern(muster, Locale.ROOT)))
                .map(wert -> Pattern.quote(wert).replace(".", "\\E\\.\\h*\\Q"))
                .anyMatch(muster -> imText(text, muster));
        if (numerisch) {
            return true;
        }
        return Stream.of(Locale.GERMAN, Locale.FRENCH, Locale.ITALIAN).anyMatch(sprache -> {
            String monat = datum.format(DateTimeFormatter.ofPattern("MMMM", sprache));
            String tag = Integer.toString(datum.getDayOfMonth());
            String zusatz = sprache.equals(Locale.GERMAN) ? "\\." : sprache.equals(Locale.FRENCH)
                    && datum.getDayOfMonth() == 1 ? "(?:er)?" : "";
            return imText(text, Pattern.quote(tag) + zusatz + "\\h+" + Pattern.quote(monat)
                    + "\\h+" + datum.getYear());
        });
    }

    private static LocalDate datum(String s) {
        if (leer(s)) {
            return null;
        }
        try {
            return LocalDate.parse(s.strip());
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
