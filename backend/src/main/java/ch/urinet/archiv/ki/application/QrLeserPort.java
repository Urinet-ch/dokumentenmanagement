package ch.urinet.archiv.ki.application;

import ch.urinet.archiv.ki.domain.QrDaten;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Driven Port zum Lesen des Swiss QR Codes aus Seitenbildern (Req 7.11, design.md «SwissQrLeser»), vor dem KI-Aufruf.
 * Adapter mit ZXing; liest alle verschiedenen Codes ({@code SPC}) und liefert den massgebenden (der erste gültige, sonst
 * der erste) mit der Anzahl ({@link QrDaten#anzahl()}, Spec 14, Req 4). Ein unlesbares Bild ergibt keinen Code, keinen
 * Fehler; eine Seite über {@code archiv.ki.render-pixel-max} lässt der Adapter aus (Review PR #120).
 */
public interface QrLeserPort {

    /** @param dokument nur für das Log */
    Optional<QrDaten> lesen(UUID dokument, List<Path> seiten, Instant ende);
}
