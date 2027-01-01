package ch.urinet.archiv.dokument.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import ch.urinet.archiv.ki.domain.KiProbelauf.Bewertung;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;

/**
 * Bestätigte Metadaten aus {@code POST /dokumente/{id}/bestaetigen} (Req 8.2). Was fehlt, ist leer ({@code null});
 * gespeichert wird genau dieser Stand. {@code vertraulichkeit} ohne Wert übernimmt die Standard-Vertraulichkeit der
 * Art (Req 2.22), {@code geschaeftsjahr} ohne Wert den Vorschlag aus Belegdatum bzw. Eingang (Req 9.6).
 *
 * @param ohnePdfa                  bestätigt bei {@code pdfa_fehlt}, dass nur Original und Arbeitsfassung archiviert
 *                                  werden (Req 5.9)
 * @param fristAbgelaufenAkzeptiert Entscheid des Inhabers, ein Dokument mit Frist in der Vergangenheit ohne Sperre zu
 *                                  archivieren (Req 9.8)
 */
public record Bestaetigung(String art, String titel, LocalDate datum, UUID partnerId, String projekt,
                           List<String> tags, String vertraulichkeit, String personBenutzer, Integer geschaeftsjahr,
                           String belegnummer, String richtung, BigDecimal betrag, String waehrung,
                           LocalDate faelligkeit, String qrReferenz, String konto, LocalDate gueltigAb,
                           LocalDate gueltigBis, String kuendigungsfrist, LocalDate naechsteFrist, boolean ohnePdfa,
                           boolean fristAbgelaufenAkzeptiert, Map<String, List<String>> klassifikationen,
                           Map<String, Bewertung> probeBewertungen) {

    public static final int TITEL_MAX = 500;
    public static final int PARTNER_MAX = 200;
    public static final int TAG_MAX = 100;
    public static final int TAGS_MAX = 100;
    public static final String BETRAG_MIN = "-9999999999.99";
    public static final String BETRAG_MAX = "9999999999.99";

    public Bestaetigung(String art, String titel, LocalDate datum, UUID partnerId, String projekt,
                        List<String> tags, String vertraulichkeit, String personBenutzer, Integer geschaeftsjahr,
                        String belegnummer, String richtung, BigDecimal betrag, String waehrung,
                        LocalDate faelligkeit, String qrReferenz, String konto, LocalDate gueltigAb,
                        LocalDate gueltigBis, String kuendigungsfrist, LocalDate naechsteFrist, boolean ohnePdfa,
                        boolean fristAbgelaufenAkzeptiert) {
        this(art, titel, datum, partnerId, projekt, tags, vertraulichkeit, personBenutzer, geschaeftsjahr,
                belegnummer, richtung, betrag, waehrung, faelligkeit, qrReferenz, konto, gueltigAb, gueltigBis,
                kuendigungsfrist, naechsteFrist, ohnePdfa, fristAbgelaufenAkzeptiert, Map.of(), Map.of());
    }

    public Bestaetigung(String art, String titel, LocalDate datum, UUID partnerId, String projekt,
                        List<String> tags, String vertraulichkeit, String personBenutzer, Integer geschaeftsjahr,
                        String belegnummer, String richtung, BigDecimal betrag, String waehrung,
                        LocalDate faelligkeit, String qrReferenz, String konto, LocalDate gueltigAb,
                        LocalDate gueltigBis, String kuendigungsfrist, LocalDate naechsteFrist, boolean ohnePdfa,
                        boolean fristAbgelaufenAkzeptiert, Map<String, List<String>> klassifikationen) {
        this(art, titel, datum, partnerId, projekt, tags, vertraulichkeit, personBenutzer, geschaeftsjahr,
                belegnummer, richtung, betrag, waehrung, faelligkeit, qrReferenz, konto, gueltigAb, gueltigBis,
                kuendigungsfrist, naechsteFrist, ohnePdfa, fristAbgelaufenAkzeptiert, klassifikationen, Map.of());
    }

    public Bestaetigung {
        art = leer(art);
        titel = leer(titel);
        projekt = leer(projekt);
        if (tags != null && tags.stream().anyMatch(java.util.Objects::isNull)) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        tags = tags == null ? List.of() : tags.stream().map(Bestaetigung::leer).filter(t -> t != null).distinct()
                .toList();
        vertraulichkeit = leer(vertraulichkeit);
        personBenutzer = leer(personBenutzer);
        belegnummer = leer(belegnummer);
        richtung = leer(richtung);
        waehrung = leer(waehrung);
        qrReferenz = leer(qrReferenz);
        konto = leer(konto);
        kuendigungsfrist = leer(kuendigungsfrist);
        klassifikationen = kopieren(klassifikationen);
        if (probeBewertungen != null && (probeBewertungen.size() > 100 || probeBewertungen.keySet().stream()
                .anyMatch(feld -> feld == null || feld.isBlank() || feld.length() > 100)
                || probeBewertungen.values().stream().anyMatch(java.util.Objects::isNull))) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        probeBewertungen = probeBewertungen == null ? Map.of() : Map.copyOf(probeBewertungen);
    }

    private static Map<String, List<String>> kopieren(Map<String, List<String>> klassifikationen) {
        if (klassifikationen == null) {
            return Map.of();
        }
        return klassifikationen.entrySet().stream().collect(java.util.stream.Collectors.toUnmodifiableMap(
                Map.Entry::getKey, eintrag -> List.copyOf(eintrag.getValue())));
    }

    private static String leer(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }
}
