package ch.urinet.archiv.ki.application;

import ch.urinet.archiv.ki.domain.Rohvorschlag;
import ch.urinet.archiv.ki.domain.ArtEintrag;
import ch.urinet.archiv.ki.domain.KiKlassifikation;
import ch.urinet.archiv.steuer.domain.SteuerKategorie;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Driven Port zum Sprachmodell der Erfassung (ADR-011, Req 7.1, 7.3, 7.13, 16.13; design.md «KI»): genau ein Aufruf je
 * Methode; {@link #metadatenWiederholen} ist ausschliesslich die explizite Wiederholung nach Ausgabegrenze.
 * Adapter {@code LangChain4jKiAdapter} gegen Infomaniak AI Services, Dev-Stub über {@code archiv.ki.stub}, in Tests
 * WireMock. Der Adapter loggt nie Inhalte, nur Klassennamen (Req 16.7).
 */
public interface KiPort {

    /** Ein Aufruf; eine Ausnahme gibt es nicht, jeder Fehler ist eine {@link Antwort}. */
    Antwort metadaten(Anfrage anfrage);

    /**
     * Einmalige Wiederholung einer Antwort, die an der Ausgabegrenze endete. Adapter dürfen dafür die konfigurierte
     * Ausgabegrenze verdoppeln; der Aufruf bleibt separat im Verbrauch sichtbar.
     */
    default Antwort metadatenWiederholen(Anfrage anfrage) {
        return metadaten(anfrage);
    }

    /** Ein strukturierter Einzelaufruf für einen Ingest-Schritt der Wissensbasis. */
    WissensAntwort wissensIngest(WissensAnfrage anfrage);

    /** Antwortschema als Text, so wie es das Modell erhält; Teil der Kennung der Prompt-Fassung. */
    String antwortschema();

    /** Codes der Dokumentarten im Antwortschema, in seiner Reihenfolge. */
    List<String> artCodes();

    /** Mandantenspezifisches Antwortschema; Implementierungen dürfen es aus {@code arten} und Klassifikationen bauen. */
    default String antwortschema(Anfrage anfrage) {
        return antwortschema();
    }

    /** Stabile Darstellung des Antwortschemas für die Prompt-Kennung. */
    default String antwortschemaFuerKennung(Anfrage anfrage) {
        return antwortschema(anfrage);
    }

    /** Mandantenspezifische Art-Codes in der Reihenfolge des Antwortschemas. */
    default List<String> artCodes(Anfrage anfrage) {
        return anfrage.arten().stream().map(ArtEintrag::code).toList();
    }

    /**
     * @param systemPrompt fertig gerenderter System-Prompt ({@code ErfassungPrompt.system})
     * @param qr           Zeile zum Swiss QR Code ({@code ErfassungPrompt.qr})
     * @param text         gekürzter Volltext; leer auf dem Bildweg
     * @param bildJpeg     Seitenbild als JPEG auf dem Bildweg (Req 7.1), sonst leer
     * @param bildSeiten   Anzahl gerenderter Seiten im zusammengesetzten Bild, sonst 0
     * @param fehler       bei der Nachfrage der Grund der ungültigen ersten Antwort (Req 7.3)
     * @param beispiele    Korrekturbeispiele ({@code ErfassungPrompt.beispiele}, Req 7.9); leer heisst ohne, dann
     *                     bleibt die Nachricht die des Gate-Laufs
     */
    record Anfrage(String systemPrompt, String qr, String text, Optional<byte[]> bildJpeg, int bildSeiten,
                   Optional<String> fehler, String beispiele, List<ArtEintrag> arten,
                   List<KiKlassifikation> klassifikationen, List<SteuerKategorie> steuerKategorien) {
        public Anfrage {
            Objects.requireNonNull(systemPrompt, "systemPrompt");
            Objects.requireNonNull(qr, "qr");
            Objects.requireNonNull(text, "text");
            Objects.requireNonNull(bildJpeg, "bildJpeg");
            Objects.requireNonNull(fehler, "fehler");
            Objects.requireNonNull(beispiele, "beispiele");
            arten = List.copyOf(arten);
            klassifikationen = List.copyOf(klassifikationen);
            steuerKategorien = List.copyOf(steuerKategorien);
            if (bildSeiten < 0 || bildJpeg.isEmpty() && bildSeiten != 0) {
                throw new IllegalArgumentException("Ungültige Bildseitenzahl");
            }
        }

        public Anfrage(String systemPrompt, String qr, String text, Optional<byte[]> bildJpeg,
                       Optional<String> fehler, String beispiele, List<ArtEintrag> arten,
                       List<KiKlassifikation> klassifikationen) {
            this(systemPrompt, qr, text, bildJpeg, bildJpeg.isPresent() ? 1 : 0, fehler, beispiele, arten,
                    klassifikationen, List.of());
        }

        public Anfrage(String systemPrompt, String qr, String text, Optional<byte[]> bildJpeg, int bildSeiten,
                       Optional<String> fehler, String beispiele, List<ArtEintrag> arten,
                       List<KiKlassifikation> klassifikationen) {
            this(systemPrompt, qr, text, bildJpeg, bildSeiten, fehler, beispiele, arten, klassifikationen, List.of());
        }

        public Anfrage(String systemPrompt, String qr, String text, Optional<byte[]> bildJpeg,
                       Optional<String> fehler, String beispiele, List<ArtEintrag> arten,
                       List<KiKlassifikation> klassifikationen, List<SteuerKategorie> steuerKategorien) {
            this(systemPrompt, qr, text, bildJpeg, bildJpeg.isPresent() ? 1 : 0, fehler, beispiele, arten,
                    klassifikationen, steuerKategorien);
        }

        public Anfrage(String systemPrompt, String qr, String text, Optional<byte[]> bildJpeg,
                       Optional<String> fehler, String beispiele) {
            this(systemPrompt, qr, text, bildJpeg, bildJpeg.isPresent() ? 1 : 0, fehler, beispiele, List.of(),
                    List.of(), List.of());
        }

        public Anfrage(String systemPrompt, String qr, String text, Optional<byte[]> bildJpeg,
                       Optional<String> fehler) {
            this(systemPrompt, qr, text, bildJpeg, bildJpeg.isPresent() ? 1 : 0, fehler, "", List.of(), List.of(),
                    List.of());
        }

        public Anfrage nachfrage(String grund) {
            return new Anfrage(systemPrompt, qr, text, bildJpeg, bildSeiten, Optional.of(grund), beispiele, arten,
                    klassifikationen, steuerKategorien);
        }
    }

    /** Ergebnis eines Aufrufs; {@link Verbrauch} auch bei Fehlern, soweit das Modell Tokens meldete. */
    sealed interface Antwort permits Gueltig, Schemafehler, AusgabeAbgeschnitten, Ausfall, OhneZugang {
        Verbrauch verbrauch();
    }

    /** Antwort nach dem Schema. */
    record Gueltig(Rohvorschlag vorschlag, Verbrauch verbrauch) implements Antwort {
    }

    /** Antwort, die nicht dem Schema entspricht; {@code grund} ist eine sichere Kategorie, nie Inhalt. */
    record Schemafehler(String grund, Verbrauch verbrauch) implements Antwort {
    }

    /** Das Modell hat die Ausgabegrenze erreicht, unabhängig davon, ob der Teilauszug parsebar wäre. */
    record AusgabeAbgeschnitten(Verbrauch verbrauch) implements Antwort {
    }

    /**
     * Keine Antwort (Zeitüberschreitung, Verbindung, HTTP-Fehler); {@code grund} ist eine sichere Kategorie, nie Inhalt.
     * Zählt als Fehlversuch des Auftrags (Req 5.4).
     */
    record Ausfall(String grund, Verbrauch verbrauch) implements Antwort {
    }

    /**
     * Kein Aufruf, weil das Token fehlt (Secret-Datei {@code infomaniak_ai_token}): Es ging kein Request hinaus, es gibt
     * keinen Verbrauch, und eine Wiederholung hilft nicht.
     */
    record OhneZugang(Verbrauch verbrauch) implements Antwort {
    }

    /** Tokens eines Aufrufs für {@code ki_verbrauch} (design.md «KI»). */
    record Verbrauch(String modell, long tokensEin, long tokensAus) {
    }

    enum WissensSchritt {
        KERNAUSSAGEN,
        PLANUNG,
        SEITE,
        QUELLE,
        LINT_PAAR
    }

    record WissensAnfrage(WissensSchritt schritt, String modell, String systemPrompt, String nachricht,
                          int maxAusgabeTokens) {
        public WissensAnfrage {
            Objects.requireNonNull(schritt, "schritt");
            Objects.requireNonNull(modell, "modell");
            Objects.requireNonNull(systemPrompt, "systemPrompt");
            Objects.requireNonNull(nachricht, "nachricht");
            if (modell.isBlank() || maxAusgabeTokens < 1) {
                throw new IllegalArgumentException("Ungültige Anfrage für den Wissens-Ingest");
            }
        }
    }

    sealed interface WissensAntwort permits WissensGueltig, WissensSchemafehler, WissensAusfall,
            WissensOhneZugang {
        Verbrauch verbrauch();
    }

    record WissensGueltig(WissensInhalt inhalt, Verbrauch verbrauch) implements WissensAntwort {
    }

    record WissensSchemafehler(String grund, Verbrauch verbrauch) implements WissensAntwort {
    }

    record WissensAusfall(String grund, Verbrauch verbrauch) implements WissensAntwort {
    }

    record WissensOhneZugang(Verbrauch verbrauch) implements WissensAntwort {
    }

    sealed interface WissensInhalt permits Kernaussagen, Planung, Seite, Quelle, LintPaar {
    }

    record Kernaussagen(List<Aussage> aussagen) implements WissensInhalt {
        public Kernaussagen {
            aussagen = aussagen == null ? List.of() : List.copyOf(aussagen);
        }
    }

    record Aussage(Integer nr, String text, List<Integer> seiten, String auszug) {
    }

    record Planung(List<Plan> seiten) implements WissensInhalt {
        public Planung {
            seiten = seiten == null ? List.of() : List.copyOf(seiten);
        }
    }

    record Plan(String pfad, String aktion, String typ, String grund, List<Integer> aussagen) {
    }

    record Seite(String titel, String beschreibung, List<String> tags, String inhalt,
                 List<Widerspruch> widersprueche, List<EntfernteAussage> entfernteAussagen, String begruendung)
            implements WissensInhalt {
        public Seite {
            tags = tags == null ? List.of() : List.copyOf(tags);
            widersprueche = widersprueche == null ? List.of() : List.copyOf(widersprueche);
            entfernteAussagen = entfernteAussagen == null ? List.of() : List.copyOf(entfernteAussagen);
        }
    }

    record Widerspruch(String bestehend, String neu, String text) {
    }

    record EntfernteAussage(String schluessel, String begruendung) {
    }

    record Quelle(String titel, String beschreibung, List<String> tags, List<Zusammenfassung> zusammenfassung)
            implements WissensInhalt {
        public Quelle {
            tags = tags == null ? List.of() : List.copyOf(tags);
            zusammenfassung = zusammenfassung == null ? List.of() : List.copyOf(zusammenfassung);
        }
    }

    record Zusammenfassung(String text, List<Integer> aussagen) {
    }

    record LintPaar(List<LintWiderspruch> widersprueche, List<LintVeraltet> veraltet, List<LintLink> links)
            implements WissensInhalt {
        public LintPaar {
            widersprueche = widersprueche == null ? List.of() : List.copyOf(widersprueche);
            veraltet = veraltet == null ? List.of() : List.copyOf(veraltet);
            links = links == null ? List.of() : List.copyOf(links);
        }
    }

    record LintWiderspruch(String seite, String schluessel, String gegenseite, String gegenschluessel,
                           String text) {
    }

    record LintVeraltet(String seite, String schluessel, String neuereQuelle, String text) {
    }

    record LintLink(String seite, String ziel, String text) {
    }
}
