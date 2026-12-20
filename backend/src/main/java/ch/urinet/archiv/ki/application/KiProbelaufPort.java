package ch.urinet.archiv.ki.application;

import ch.urinet.archiv.ki.domain.KiProbelauf.Auswertung;
import ch.urinet.archiv.ki.domain.KiProbelauf.Bewertung;
import ch.urinet.archiv.ki.domain.KiProbelauf.Bereinigung;
import ch.urinet.archiv.mandant.domain.MandantCode;

import java.time.Instant;
import java.util.Map;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Laufgrenzen, Dokumentreservierung und dauerhafte Feldbewertungen je Mandant. */
public interface KiProbelaufPort {

    UUID starten(int maxDokumente, Instant ablauf, int konfigurationVersion, String wer,
                 Map<String, Set<String>> felderJeArt);

    boolean beenden(UUID laufId, String wer);

    Optional<UUID> reservieren(UUID dokumentId, int konfigurationVersion);

    boolean darfAufrufen(MandantCode mandant, UUID laufId, UUID dokumentId, int konfigurationVersion);

    List<String> bewertbareFelder(MandantCode mandant, UUID dokumentId);

    boolean bewerten(MandantCode mandant, UUID dokumentId, Map<String, Bewertung> bewertungen);

    Auswertung auswerten(UUID laufId, int aktuelleKonfigurationVersion);

    Bereinigung probeVorschlaegeBereinigen(boolean ausfuehren);

    void annahmeProtokollieren(UUID laufId, String wer, List<String> felder);
}
