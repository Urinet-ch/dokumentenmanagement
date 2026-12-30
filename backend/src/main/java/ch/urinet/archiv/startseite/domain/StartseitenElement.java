package ch.urinet.archiv.startseite.domain;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** Stabile Element-IDs der Schnellansicht; die Reihenfolge ist zugleich die Katalogreihenfolge. */
public enum StartseitenElement {
    EINGANGSKORB("eingangskorb", "archiv", "A5"),
    ERFASSEN("erfassen", "archiv", "A1"),
    SUCHE("suche", "archiv", "A2"),
    CHAT("chat", "archiv", "A2"),
    TRENNBLAETTER("trennblaetter", "archiv", "A1"),
    STAPEL("stapel", "archiv", "A25"),
    KONTAKTE("kontakte", "bestand", "A6"),
    WISSEN("wissen", "bestand", "A15"),
    WISSEN_ENTWUERFE("wissen-entwuerfe", "bestand", "A17"),
    IMPORTE("importe", "bestand", "A12"),
    STEUER("steuer", "bestand", "A32"),
    VOLLSTAENDIGKEIT("vollstaendigkeit", "bestand", null),
    JAHRESEXPORT("jahresexport", "bestand", null),
    VERWALTUNG_EINSTELLUNGEN("verwaltung-einstellungen", "verwaltung", "A20"),
    VERWALTUNG_BENUTZER("verwaltung-benutzer", "verwaltung", "A21"),
    VERWALTUNG_DOKUMENTARTEN("verwaltung-dokumentarten", "verwaltung", "A11"),
    VERWALTUNG_PROTOKOLL("verwaltung-protokoll", "verwaltung", "A13"),
    CHAT_AUSWERTUNG("chat-auswertung", "verwaltung", "A24"),
    VERWALTUNG_API_TOKENS("verwaltung-api-tokens", "verwaltung", "A14"),
    QUELLEN("quellen", "verwaltung", "A27");

    private final String id;
    private final String gruppe;
    private final String aktion;
    private final LocalDate eingefuehrt;
    private final boolean entfernt;

    StartseitenElement(String id, String gruppe, String aktion) {
        this(id, gruppe, aktion, Einfuehrungsdaten.BESTAND_EINGEFUEHRT, false);
    }

    StartseitenElement(String id, String gruppe, String aktion, LocalDate eingefuehrt) {
        this(id, gruppe, aktion, eingefuehrt, false);
    }

    StartseitenElement(String id, String gruppe, String aktion, boolean entfernt) {
        this(id, gruppe, aktion, Einfuehrungsdaten.BESTAND_EINGEFUEHRT, entfernt);
    }

    StartseitenElement(String id, String gruppe, String aktion, LocalDate eingefuehrt, boolean entfernt) {
        this.id = id;
        this.gruppe = gruppe;
        this.aktion = aktion;
        this.eingefuehrt = Objects.requireNonNull(eingefuehrt);
        this.entfernt = entfernt;
    }

    private static final class Einfuehrungsdaten {
        private static final LocalDate BESTAND_EINGEFUEHRT = LocalDate.of(2026, 12, 6);
    }

    public String id() {
        return id;
    }

    public String gruppe() {
        return gruppe;
    }

    public Optional<String> aktion() {
        return Optional.ofNullable(aktion);
    }

    public LocalDate eingefuehrt() {
        return eingefuehrt;
    }

    public boolean entfernt() {
        return entfernt;
    }

    public static Optional<StartseitenElement> ausId(String id) {
        return Arrays.stream(values()).filter(element -> element.id.equals(id)).findFirst();
    }

    public static List<StartseitenElement> katalog() {
        return Arrays.stream(values()).filter(element -> !element.entfernt()).toList();
    }
}
