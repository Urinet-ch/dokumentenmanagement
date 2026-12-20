package ch.urinet.archiv.ki.application;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.gemeinsam.domain.KonfigurationUngueltig;
import ch.urinet.archiv.ki.domain.KiProbelauf;
import ch.urinet.archiv.ki.domain.KiProbelauf.Auswertung;
import ch.urinet.archiv.ki.domain.KiProbelauf.Bereinigung;
import ch.urinet.archiv.ki.domain.Feld;
import ch.urinet.archiv.konfiguration.application.KonfigurationLesen;
import ch.urinet.archiv.mandant.domain.MandantCode;
import jakarta.enterprise.context.ApplicationScoped;

import java.time.Instant;
import java.util.UUID;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.List;

/** Fachliche Prüfungen für den nur über ein Admin-Kommando steuerbaren Probelauf. */
@ApplicationScoped
public class KiProbelaufVerwaltung {

    private final KiProbelaufPort proben;
    private final KonfigurationLesen konfiguration;

    public KiProbelaufVerwaltung(KiProbelaufPort proben, KonfigurationLesen konfiguration) {
        this.proben = proben;
        this.konfiguration = konfiguration;
    }

    public UUID starten(int maxDokumente, Instant ablauf, String wer, Instant jetzt) {
        if (maxDokumente < KiProbelauf.MIN_DOKUMENTE || maxDokumente > KiProbelauf.MAX_DOKUMENTE
                || ablauf == null || !ablauf.isAfter(jetzt) || wer == null || wer.isBlank()
                || wer.codePointCount(0, wer.length()) > 80 || wer.codePoints().anyMatch(Character::isISOControl)) {
            throw new FachFehler(Fehlercode.KONFIGURATION_UNGUELTIG);
        }
        var aktuell = konfiguration.aktuell();
        if (aktuell.kiTexte().kiFreigegeben()) {
            throw new FachFehler(Fehlercode.KONFIGURATION_UNGUELTIG);
        }
        Map<String, Set<String>> felderJeArt = new TreeMap<>();
        for (var art : aktuell.arten()) {
            if (!art.aktiv() || !art.kiVorschlag()) {
                continue;
            }
            Set<String> felder = new TreeSet<>();
            for (Feld feld : Feld.values()) {
                if (!art.gruppen().contains("finanz") && feld.finanzfeld()) {
                    continue;
                }
                felder.add(feld.schluessel());
            }
            art.kiFelder().forEach(feld -> felder.add("zusatz." + feld));
            art.klassifikationen().stream()
                    .map(k -> k.klassifikation())
                    .filter(code -> aktuell.klassifikationen().stream()
                            .anyMatch(k -> k.aktiv() && k.kiVorschlag() && k.code().equals(code)))
                    .forEach(code -> felder.add("klassifikationen." + code));
            felderJeArt.put(art.code(), Set.copyOf(felder));
        }
        return proben.starten(maxDokumente, ablauf, aktuell.version(), wer, Map.copyOf(felderJeArt));
    }

    public boolean beenden(UUID laufId, String wer) {
        if (laufId == null || wer == null || wer.isBlank() || wer.codePointCount(0, wer.length()) > 80
                || wer.codePoints().anyMatch(Character::isISOControl)) {
            throw new FachFehler(Fehlercode.KONFIGURATION_UNGUELTIG);
        }
        return proben.beenden(laufId, wer);
    }

    public Auswertung auswerten(UUID laufId) {
        if (laufId == null) {
            throw new FachFehler(Fehlercode.KONFIGURATION_UNGUELTIG);
        }
        return proben.auswerten(laufId, konfiguration.aktuell().version());
    }

    public Bereinigung probeVorschlaegeBereinigen(boolean ausfuehren) {
        return proben.probeVorschlaegeBereinigen(ausfuehren);
    }

    public boolean kiFreigegeben() {
        return konfiguration.aktuell().kiTexte().kiFreigegeben();
    }

    public void abnahmeVerifizieren(String verweis, List<String> angenommen, String wer) {
        UUID laufId;
        try {
            laufId = UUID.fromString(verweis);
        } catch (IllegalArgumentException e) {
            throw new FachFehler(Fehlercode.KONFIGURATION_UNGUELTIG);
        }
        Auswertung auswertung = auswerten(laufId);
        if (!auswertung.mitAnnahmeAbnahmeFaehig()) {
            throw new KonfigurationUngueltig(List.of(new KonfigurationUngueltig.Befund("abnahme",
                    "ABNAHME_UNGUELTIG", "Der Probelauf ist nicht abnahmefähig. Bitte prüfen Sie die Auswertung.")));
        }
        if (!auswertung.nichtBeurteilteFelder().equals(angenommen.stream().sorted().toList())) {
            throw new KonfigurationUngueltig(List.of(new KonfigurationUngueltig.Befund("angenommen",
                    "FELDLISTE_ABWEICHEND", "Die Feldliste weicht ab. Bitte werten Sie den Probelauf erneut aus.")));
        }
        if (!angenommen.isEmpty()) {
            proben.annahmeProtokollieren(laufId, wer, auswertung.nichtBeurteilteFelder());
        }
    }

    public boolean darfAufrufen(MandantCode mandant, UUID laufId, UUID dokumentId) {
        return proben.darfAufrufen(mandant, laufId, dokumentId, konfiguration.aktuell().version());
    }
}
