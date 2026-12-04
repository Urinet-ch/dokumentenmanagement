package ch.urinet.archiv.ki.application.chat;

import ch.urinet.archiv.ki.domain.Werteformat;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import ch.urinet.archiv.steuer.application.SteuerChatAbfrage;
import ch.urinet.archiv.steuer.application.SteuerSichtfilter;
import ch.urinet.archiv.steuer.application.SteuerkategorienAbfrage;
import jakarta.enterprise.context.ApplicationScoped;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@ApplicationScoped
public class SteuerUebersicht {
    public record Treffer(String id, String titel, String link, String kategorie, String kategorieName,
                          String betrag, String datum, String partner) { }
    public record Summe(String kategorie, String waehrung, String betrag, long anzahl) { }
    public record Antwort(List<Treffer> treffer, List<Summe> summen, FristenAbfrage.Datenstand datenstand,
                          String hinweis) { }

    private final SteuerSichtfilter sichtfilter;
    private final SteuerkategorienAbfrage kategorien;
    private final SteuerChatAbfrage abfrage;
    private final WerkzeugTransaktion transaktion;
    private final WerkzeugDaten daten;

    public SteuerUebersicht(SteuerSichtfilter sichtfilter, SteuerkategorienAbfrage kategorien,
                           SteuerChatAbfrage abfrage, WerkzeugTransaktion transaktion, WerkzeugDaten daten) {
        this.sichtfilter = sichtfilter;
        this.kategorien = kategorien;
        this.abfrage = abfrage;
        this.transaktion = transaktion;
        this.daten = daten;
    }

    public Antwort laden(WerkzeugKontext kontext, Integer jahr, String kategorie) {
        if (jahr == null || jahr < 1 || jahr > 9999) {
            throw WerkzeugFehler.ungueltig("steuerjahr");
        }
        if (kategorie != null && (kategorie.isBlank() || kategorie.length() > 100
                || kategorie.codePoints().anyMatch(Character::isISOControl))) {
            throw WerkzeugFehler.ungueltig("kategorie");
        }
        if (!WerkzeugAuswahl.vollstaendigkeitErlaubt(kontext.sicht())) {
            throw new WerkzeugFehler(WerkzeugFehler.NICHT_VERFUEGBAR);
        }
        return transaktion.neu(() -> {
            daten.nurLesend();
            sichtfilter.pruefen(jahr, Set.of(kontext.rolle().code()));
            if (!kategorien.steuerfunktionAktiv()) {
                throw new WerkzeugFehler(WerkzeugFehler.NICHT_VERFUEGBAR);
            }
            List<SteuerChatAbfrage.Zeile> zeilen = abfrage.laden(jahr, kategorie,
                    kontext.sicht().unbestaetigt() == Sichtregel.Unbestaetigt.ALLE);
            Map<List<String>, Summe> summen = new LinkedHashMap<>();
            for (var z : zeilen) {
                summen.putIfAbsent(List.of(z.kategorie(), z.waehrung()), new Summe(z.kategorie(), z.waehrung(),
                        Werteformat.betrag(z.summe(), z.waehrung()), z.anzahl()));
            }
            List<Treffer> treffer = zeilen.stream().map(z -> new Treffer(z.id().toString(),
                    z.titel() == null ? "" : z.titel(), "/dokument/" + z.id(), z.kategorie(), z.kategorieName(),
                    Werteformat.betrag(z.betrag(), z.waehrung()), Werteformat.datum(z.datum()), z.partner())).toList();
            int belege = zeilen.isEmpty() ? 0 : Math.toIntExact(zeilen.getFirst().belege());
            return new Antwort(treffer, List.copyOf(summen.values()),
                    new FristenAbfrage.Datenstand(Werteformat.zeitpunkt(Instant.now()), belege),
                    zeilen.isEmpty() ? "Keine bestätigten Steuerunterlagen gefunden." : null);
        });
    }
}
