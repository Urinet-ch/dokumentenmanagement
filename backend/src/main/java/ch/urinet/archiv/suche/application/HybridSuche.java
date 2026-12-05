package ch.urinet.archiv.suche.application;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.ki.application.EmbeddingPort;
import ch.urinet.archiv.ki.application.KiPort;
import ch.urinet.archiv.ki.application.KiVerbrauchPort;
import ch.urinet.archiv.ki.application.RerankerPort;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import ch.urinet.archiv.sicherheit.application.SichtregelAnwendung;
import ch.urinet.archiv.suche.domain.Abschnitttreffer;
import ch.urinet.archiv.suche.domain.Aktualitaetsranking;
import ch.urinet.archiv.suche.domain.Aktualitaetsregel;
import ch.urinet.archiv.suche.domain.Hybridergebnis;
import ch.urinet.archiv.suche.domain.Hybridtreffer;
import ch.urinet.archiv.suche.domain.Rrf;
import ch.urinet.archiv.suche.domain.Sortierung;
import ch.urinet.archiv.suche.domain.Suchanfrage;
import ch.urinet.archiv.suche.domain.Suchtreffer;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import org.jboss.logging.Logger;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Hybridsuche (Spec 02, Req 2.2, 2.3, 2.5, 2.7, 2.8; design.md «Embeddings und Hybridsuche», Schritte 1–5): die besten
 * {@value #VOLLTEXT} Volltexttreffer über {@link SuchePort} (Rang wie in der Volltextsuche, exakte Belegnummer zuerst),
 * die {@value #VEKTOR} nächsten Abschnitte zur eingebetteten Frage ({@link VektorSuchePort}), Zusammenführung mit
 * {@link Rrf}, die besten {@value #RERANKER} an den Reranker, zurück die besten {@code k} in seiner Reihenfolge. Exakte
 * Belegnummern bleiben zuerst stehen und gehen nicht an den Reranker.
 * <p>
 * Rückfall (Req 2.3): Liefern Embedding oder Reranker nichts Brauchbares (Ausfall, Zeitüberschreitung, kein Token,
 * Dev-Stub), sind es die besten {@code k} Volltexttreffer ohne Fundstelle mit {@code degradiert}. Fehler in den
 * Datenbankteilen bleiben Fehler und werden nicht als erfolgreiche Suche verborgen. Jeder Rückfall ist ein Log-Eintrag
 * mit Teil und Klassennamen, nie mit Suchbegriff oder Texten (Req 16.7).
 * <p>
 * Die Modelle laufen ausserhalb jeder Transaktion ({@code NEVER}), die Datenbankteile in kurzen eigenen
 * ({@link SucheTransaktion}). Jeder Aufruf eines Modells mit Antwort ist eine Zeile {@code ki_verbrauch} mit Zweck
 * {@link KiVerbrauchPort#SUCHE}, ohne Limit (Req 2.8, entschieden von Fabian am 14.11.2026). Die Suche wird nicht
 * protokolliert. Wiederverwendbar für Chat (Welle 7) und {@code /public/v1} (Spec 03, Aufgabe 11.13) mit
 * {@code mitDateiname = false}.
 */
@ApplicationScoped
@Transactional(Transactional.TxType.NEVER)
public class HybridSuche {

    public static final int VOLLTEXT = 50;
    public static final int VEKTOR = 50;
    public static final int RERANKER = 30;
    /** Treffer in der PWA (Req 2.7). */
    public static final int PWA = 30;
    /** Zeichen des Volltexts im Text für den Reranker bei Treffern nur aus dem Volltext. */
    public static final int TEXT_ZEICHEN = 3000;

    private static final Logger LOG = Logger.getLogger(HybridSuche.class);

    private final SuchePort volltext;
    private final VektorSuchePort vektor;
    private final EmbeddingPort embedding;
    private final RerankerPort reranker;
    private final KiVerbrauchPort verbrauch;
    private final SucheTransaktion transaktion;
    private final Clock uhr;
    private final Function<Benutzer, Sichtregel> sichtregeln;

    @Inject
    public HybridSuche(SuchePort volltext, VektorSuchePort vektor, EmbeddingPort embedding, RerankerPort reranker,
                       KiVerbrauchPort verbrauch, SucheTransaktion transaktion, SichtregelAnwendung sichtregeln) {
        this(volltext, vektor, embedding, reranker, verbrauch, transaktion, Clock.systemUTC(), sichtregeln::fuer);
    }

    public HybridSuche(SuchePort volltext, VektorSuchePort vektor, EmbeddingPort embedding, RerankerPort reranker,
                       KiVerbrauchPort verbrauch, SucheTransaktion transaktion) {
        this(volltext, vektor, embedding, reranker, verbrauch, transaktion, Clock.systemUTC(), Sichtregel::fuer);
    }

    /** {@code uhr} bestimmt «heute» der Aktualitätsgewichtung (Spec 03, Req 5.12); in Tests eine feste Uhr. */
    HybridSuche(SuchePort volltext, VektorSuchePort vektor, EmbeddingPort embedding, RerankerPort reranker,
                KiVerbrauchPort verbrauch, SucheTransaktion transaktion, Clock uhr) {
        this(volltext, vektor, embedding, reranker, verbrauch, transaktion, uhr, Sichtregel::fuer);
    }

    private HybridSuche(SuchePort volltext, VektorSuchePort vektor, EmbeddingPort embedding, RerankerPort reranker,
                        KiVerbrauchPort verbrauch, SucheTransaktion transaktion, Clock uhr,
                        Function<Benutzer, Sichtregel> sichtregeln) {
        this.volltext = volltext;
        this.vektor = vektor;
        this.embedding = embedding;
        this.reranker = reranker;
        this.verbrauch = verbrauch;
        this.transaktion = transaktion;
        this.uhr = uhr;
        this.sichtregeln = sichtregeln;
    }

    /** Suche der PWA: mit Dateinamen in Auszug und Treffer (Req 14.8, 14.9), höchstens {@value #PWA} Treffer. */
    public Hybridergebnis suchen(Benutzer benutzer, Suchanfrage anfrage) {
        return suchen(anfrage, sichtregeln.apply(benutzer), true, PWA);
    }

    /**
     * @param anfrage      Suchbegriff (Pflicht) und Filter; Sortierung, Seite und Grösse gelten nicht
     * @param mitDateiname wie {@link SuchePort}; der Reranker erhält den Dateinamen nie (Spec 01, Req 3.13)
     * @param k            1 bis {@value #RERANKER}
     */
    public Hybridergebnis suchen(Suchanfrage anfrage, Sichtregel regel, boolean mitDateiname, int k) {
        return suchen(anfrage, regel, mitDateiname, k, Aktualitaetsregel.AUS);
    }

    /** Wie {@link #suchen(Suchanfrage, Sichtregel, boolean, int)}, mit optionaler mandantenspezifischer Gewichtung. */
    public Hybridergebnis suchen(Suchanfrage anfrage, Sichtregel regel, boolean mitDateiname, int k,
                                 Aktualitaetsregel aktualitaetsregel) {
        if (anfrage.begriff() == null) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        if (k < 1 || k > RERANKER) {
            throw new IllegalArgumentException("k von 1 bis " + RERANKER);
        }
        Suchanfrage besteVolltext = new Suchanfrage(anfrage.begriff(), anfrage.art(), anfrage.partner(),
                anfrage.datumVon(), anfrage.datumBis(), anfrage.betragVon(), anfrage.betragBis(), anfrage.richtung(),
                anfrage.tags(), anfrage.status(), anfrage.geschaeftsjahr(), anfrage.belegnummer(), Sortierung.RELEVANZ,
                0, VOLLTEXT, anfrage.jahr(), anfrage.veroeffentlicht(), anfrage.klassifikationen());
        List<Suchtreffer> treffer = transaktion.ausfuehren(
                () -> volltext.suchen(besteVolltext, regel, mitDateiname)).treffer();
        return hybrid(anfrage, regel, mitDateiname, k, treffer, aktualitaetsregel)
                .map(t -> new Hybridergebnis(t, false))
                .orElseGet(() -> new Hybridergebnis(treffer.stream().limit(k).map(t -> new Hybridtreffer(t, null))
                        .toList(), true));
    }

    /** Schritte 2–4; leer heisst Rückfall auf den Volltext (schon geloggt). */
    private Optional<List<Hybridtreffer>> hybrid(Suchanfrage anfrage, Sichtregel regel, boolean mitDateiname, int k,
                                                 List<Suchtreffer> volltextTreffer,
                                                 Aktualitaetsregel aktualitaetsregel) {
        Optional<float[]> frage = frageEinbetten(anfrage.begriff());
        if (frage.isEmpty()) {
            return Optional.empty();
        }
        List<Abschnitttreffer> abschnitte = transaktion.ausfuehren(
                () -> vektor.naechste(frage.get(), anfrage, regel, VEKTOR));
        Map<UUID, Suchtreffer> ausVolltext = volltextTreffer.stream()
                .collect(Collectors.toMap(Suchtreffer::familie, Function.identity(), (a, b) -> a, LinkedHashMap::new));
        Map<UUID, Abschnitttreffer> ausVektor = abschnitte.stream()
                .collect(Collectors.toMap(Abschnitttreffer::familie, Function.identity(), (a, b) -> a,
                        LinkedHashMap::new));
        // exakte Belegnummer (Req 14.7) zuerst wie im Volltext, ohne Reranker
        Set<UUID> belegnummern = volltextTreffer.stream()
                .filter(t -> anfrage.begriff().equals(t.belegnummer())).map(Suchtreffer::familie)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        List<UUID> kandidaten = Rrf.auswahl(Rrf.ordnen(List.copyOf(ausVolltext.keySet()),
                List.copyOf(ausVektor.keySet())), belegnummern, RERANKER);

        List<UUID> nurVolltext = kandidaten.stream().filter(ausVolltext::containsKey)
                .filter(id -> !ausVektor.containsKey(id)
                        || !ausVektor.get(id).dokumentId().equals(ausVolltext.get(id).id()))
                .map(id -> ausVolltext.get(id).id()).toList();
        Map<UUID, String> volltextTexte = nurVolltext.isEmpty() ? Map.of()
                : transaktion.ausfuehren(() -> vektor.texte(nurVolltext, anfrage, regel, TEXT_ZEICHEN));
        List<UUID> gesendet = new ArrayList<>();
        List<String> texte = new ArrayList<>();
        for (UUID id : kandidaten) {
            Suchtreffer dokument = ausVolltext.get(id);
            Abschnitttreffer abschnitt = ausVektor.get(id);
            String text = abschnitt != null && (dokument == null || abschnitt.dokumentId().equals(dokument.id()))
                    ? abschnitt.text() : volltextTexte.get(dokument.id());
            if (text != null) {
                gesendet.add(id);
                texte.add(text);
            }
        }
        List<UUID> reihenfolge = new ArrayList<>(belegnummern);
        Map<UUID, Suchtreffer> details = new HashMap<>();
        Map<UUID, Double> relevanzen = new HashMap<>();
        if (!gesendet.isEmpty()) {
            Optional<RerankerPort.Sortiert> sortiert = texteSortieren(anfrage.begriff(), texte);
            if (sortiert.isEmpty()) {
                return Optional.empty();
            }
            List<UUID> rerankerIds = new ArrayList<>();
            List<Double> scores = new ArrayList<>();
            for (int i = 0; i < sortiert.get().indizes().size(); i++) {
                UUID id = gesendet.get(sortiert.get().indizes().get(i));
                rerankerIds.add(id);
                scores.add(sortiert.get().werte().get(i));
                relevanzen.put(id, sortiert.get().werte().get(i));
            }
            if (aktualitaetsregel.aktiviert()) {
                List<Abschnitttreffer> nachladen = rerankerIds.stream().filter(id -> !ausVolltext.containsKey(id))
                        .map(ausVektor::get).toList();
                if (!nachladen.isEmpty()) {
                    transaktion.ausfuehren(() -> vektor.details(nachladen, anfrage, regel, mitDateiname))
                            .forEach(t -> details.put(t.familie(), t));
                }
                Map<UUID, LocalDate> daten = new HashMap<>();
                rerankerIds.forEach(id -> {
                    Suchtreffer dokument = ausVolltext.containsKey(id) ? ausVolltext.get(id) : details.get(id);
                    if (dokument != null) {
                        daten.put(id, dokument.datum());
                    }
                });
                rerankerIds = Aktualitaetsranking.ordnen(rerankerIds, scores, daten, aktualitaetsregel, uhr);
            }
            reihenfolge.addAll(rerankerIds);
        }
        List<UUID> beste = reihenfolge.stream().limit(k).toList();

        List<Abschnitttreffer> nachladen = beste.stream()
                .filter(id -> !ausVolltext.containsKey(id) && !details.containsKey(id))
                .map(ausVektor::get).toList();
        if (!nachladen.isEmpty()) {
            transaktion.ausfuehren(() -> vektor.details(nachladen, anfrage, regel, mitDateiname))
                    .forEach(t -> details.put(t.familie(), t));
        }
        List<Hybridtreffer> ergebnis = new ArrayList<>();
        for (UUID id : beste) {
            Suchtreffer t = ausVolltext.containsKey(id) ? ausVolltext.get(id) : details.get(id);
            if (t != null) {
                Abschnitttreffer abschnitt = ausVektor.get(id);
                ergebnis.add(new Hybridtreffer(t, abschnitt == null || !abschnitt.dokumentId().equals(t.id())
                        ? null : abschnitt.fundstelle(),
                        relevanzen.get(id)));
            }
        }
        return Optional.of(List.copyOf(ergebnis));
    }

    /** Schritt 2a: die Frage einbetten; leer heisst Rückfall. */
    public Optional<float[]> frageEinbetten(String begriff) {
        return frageEinbetten(begriff, KiVerbrauchPort.SUCHE);
    }

    public Optional<float[]> frageEinbetten(String begriff, String zweck) {
        return switch (embedding.einbettenFrage(begriff)) {
            case EmbeddingPort.Vektoren v -> {
                erfassen(v.verbrauch(), zweck);
                yield v.vektoren().size() == 1 ? Optional.of(v.vektoren().getFirst())
                        : rueckfall("Embedding", "falsche Anzahl Vektoren");
            }
            case EmbeddingPort.Ausfall a -> {
                erfassenMitTokens(a.verbrauch(), zweck);
                yield rueckfall("Embedding", a.grund());
            }
            case EmbeddingPort.OhneVektoren o -> ohne("Embedding", "Dev-Stub");
            case EmbeddingPort.OhneZugang o -> ohne("Embedding", "kein Token");
        };
    }

    /** Schritt 4: Indizes in {@code texte} in der Reihenfolge des Rerankers; leer heisst Rückfall. */
    public Optional<RerankerPort.Sortiert> texteSortieren(String begriff, List<String> texte) {
        return texteSortieren(begriff, texte, KiVerbrauchPort.SUCHE);
    }

    public Optional<RerankerPort.Sortiert> texteSortieren(String begriff, List<String> texte, String zweck) {
        return switch (reranker.sortieren(begriff, texte, texte.size())) {
            case RerankerPort.Sortiert s -> {
                erfassen(s.verbrauch(), zweck);
                yield Optional.of(s);
            }
            case RerankerPort.Ausfall a -> {
                erfassenMitTokens(a.verbrauch(), zweck);
                yield rueckfall("Reranker", a.grund());
            }
            case RerankerPort.OhneSortierung o -> ohne("Reranker", "Dev-Stub");
            case RerankerPort.OhneZugang o -> ohne("Reranker", "kein Token");
        };
    }

    private static <T> Optional<T> rueckfall(String teil, String grund) {
        LOG.warnf("Hybridsuche nur im Volltext (degradiert): %s ohne Ergebnis (%s)", teil, grund);
        return Optional.empty();
    }

    /** Rückfall ohne Störung (Dev-Stub, kein Token): erwartet, darum nur INFO. */
    private static <T> Optional<T> ohne(String teil, String grund) {
        LOG.infof("Hybridsuche nur im Volltext (degradiert): %s ohne Ergebnis (%s)", teil, grund);
        return Optional.empty();
    }

    /** Ungültige Antwort mit Tokens: eine Zeile; ohne Antwort (Zeitüberschreitung, Verbindung) keine. */
    private void erfassenMitTokens(KiPort.Verbrauch eintrag, String zweck) {
        if (eintrag != null && (eintrag.tokensEin() > 0 || eintrag.tokensAus() > 0)) {
            erfassen(eintrag, zweck);
        }
    }

    private void erfassen(KiPort.Verbrauch eintrag, String zweck) {
        if (!KiVerbrauchPort.SUCHE.equals(zweck)) {
            verbrauch.erfassen(zweck, eintrag);
            return;
        }
        try {
            verbrauch.erfassen(KiVerbrauchPort.SUCHE, eintrag);
        } catch (RuntimeException e) {
            LOG.warnf("KI-Verbrauch der Suche nicht gespeichert (%s)", e.getClass().getName());
        }
    }
}
