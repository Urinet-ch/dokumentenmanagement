package ch.urinet.archiv.steuer.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Nur innerhalb einer Transaktion und nach Prüfung des Steuer-Sichtfilters aufrufen. */
public interface SteuerChatAbfrage {
    int MAX_TREFFER = 50;

    record Zeile(UUID id, String titel, String kategorie, String kategorieName, BigDecimal betrag, String waehrung,
                 BigDecimal summe, long anzahl, long belege, long trefferGesamt, LocalDate datum, String partner) { }

    List<Zeile> laden(int jahr, String kategorie, boolean alleUnbestaetigtenSichtbar);
}
