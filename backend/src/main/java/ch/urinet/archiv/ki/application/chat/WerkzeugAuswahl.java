package ch.urinet.archiv.ki.application.chat;

import ch.urinet.archiv.ki.application.WissenschatZugang;
import ch.urinet.archiv.ki.domain.chat.Chatmodus;
import ch.urinet.archiv.konfiguration.application.Funktionen;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.domain.Aktion;
import ch.urinet.archiv.sicherheit.domain.Ergebnis;
import ch.urinet.archiv.sicherheit.domain.Rechtematrix;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import ch.urinet.archiv.steuer.application.SteuerkategorienAbfrage;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Welche Werkzeuge der Agent für eine Chat-Anfrage angeboten bekommt (Spec 02, Req 3.1, 4.2, 5.2; design.md «Chat-Agent»,
 * {@code ToolProvider} in Aufgabe 7.2). Immer {@value #DOKUMENTE_SUCHEN}, {@value #DOKUMENT_ZEIGEN} und
 * {@value #FRISTEN}; dazu {@value #KENNZAHL} und {@value #OFFENE_POSTEN} nur mit
 * {@link Funktionen#finanzVerfuegbar()} des Mandanten (Aufgabe 7.1, Teil b, Spec 05, Req 8.8); {@code vollstaendigkeit} nur für Rollen, die A3 und A4
 * uneingeschränkt sehen (Aufgabe 7.1, Teil c, {@link #vollstaendigkeitErlaubt}; für andere fehlt es in der Liste, Spec 05,
 * Req 5.4). Im Modus {@link Chatmodus#WISSEN} nur {@value #WISSEN_INDEX} und {@value #WISSEN_SEITE_ZEIGEN}
 * (Spec 04, Requirement 21.2). Beide Wissenswerkzeuge nur, wenn Wissen für den Mandanten freigeschaltet ist (Spec 04,
 * Requirement 22.7); sonst bietet sie weder der Archivchat noch der Wissenschat an. Jede
 * Werkzeugmethode prüft die Auswahl beim Aufruf nochmals, ein nicht angebotenes Werkzeug antwortet nicht (fail closed).
 */
@ApplicationScoped
public class WerkzeugAuswahl {

    public static final String DOKUMENTE_SUCHEN = "dokumente_suchen";
    public static final String DOKUMENT_ZEIGEN = "dokument_zeigen";
    public static final String FRISTEN = "fristen";
    public static final String VOLLSTAENDIGKEIT = "vollstaendigkeit";
    public static final String KENNZAHL = "kennzahl";
    public static final String OFFENE_POSTEN = "offene_posten";
    public static final String STEUER_UEBERSICHT = "steuer_uebersicht";
    public static final String WISSEN_INDEX = "wissen_index";
    public static final String WISSEN_SEITE_ZEIGEN = "wissen_seite_zeigen";

    private static final Logger LOG = Logger.getLogger(WerkzeugAuswahl.class);

    private final Predicate<MandantCode> finanzVerfuegbar;
    private final Predicate<MandantCode> wissenVerfuegbar;
    private final Predicate<MandantCode> steuerVerfuegbar;
    private final Predicate<WerkzeugKontext> steuerfreigabe;

    /**
     * Die Frage nach den Finanzfunktionen läuft im Mandanten des Kontexts in einer eigenen, kurzen Transaktion, weil
     * die Auswahl auch vor der Arbeit des Werkzeugs gefragt wird ({@link Werkzeuglauf}).
     */
    @Inject
    public WerkzeugAuswahl(Funktionen funktionen, MandantKontext mandanten, WerkzeugTransaktion transaktion,
                           WissenschatZugang wissenschat, SteuerkategorienAbfrage steuer,
                           SteuerfreigabenImChat freigaben) {
        this(mandant -> mandanten.mit(mandant, () -> transaktion.neu(funktionen::finanzVerfuegbar)),
                wissenschat::freigeschaltet,
                mandant -> mandanten.mit(mandant, () -> transaktion.neu(steuer::steuerfunktionAktiv)),
                kontext -> mandanten.mit(kontext.mandant(),
                        () -> transaktion.neu(() -> freigaben.hatAktiveFreigabe(kontext.benutzer().id()))));
    }

    /** Mit eigenen Antworten auf «Finanzfunktionen im Mandanten?» und «Wissen freigeschaltet?» (Tests). */
    public WerkzeugAuswahl(Predicate<MandantCode> finanzVerfuegbar, Predicate<MandantCode> wissenVerfuegbar) {
        this(finanzVerfuegbar, wissenVerfuegbar, mandant -> false);
    }

    public WerkzeugAuswahl(Predicate<MandantCode> finanzVerfuegbar, Predicate<MandantCode> wissenVerfuegbar,
                           Predicate<MandantCode> steuerVerfuegbar) {
        this(finanzVerfuegbar, wissenVerfuegbar, steuerVerfuegbar, kontext -> false);
    }

    public WerkzeugAuswahl(Predicate<MandantCode> finanzVerfuegbar, Predicate<MandantCode> wissenVerfuegbar,
                           Predicate<MandantCode> steuerVerfuegbar, Predicate<WerkzeugKontext> steuerfreigabe) {
        this.finanzVerfuegbar = finanzVerfuegbar;
        this.wissenVerfuegbar = wissenVerfuegbar;
        this.steuerVerfuegbar = steuerVerfuegbar;
        this.steuerfreigabe = steuerfreigabe;
    }

    /** Gehört das Werkzeug zur Wissensbasis ({@value #WISSEN_INDEX}, {@value #WISSEN_SEITE_ZEIGEN})? */
    public static boolean wissenswerkzeug(String name) {
        return WISSEN_INDEX.equals(name) || WISSEN_SEITE_ZEIGEN.equals(name);
    }

    /** Namen der angebotenen Werkzeuge in fester Reihenfolge. */
    public List<String> angeboten(WerkzeugKontext kontext) {
        boolean wissen = wissen(kontext.mandant());
        if (kontext.modus() == Chatmodus.WISSEN) {
            // Wissenschat (Spec 04, Requirement 21.2): nur die beiden Wissenswerkzeuge, kein Archivwerkzeug
            return wissen ? List.of(WISSEN_INDEX, WISSEN_SEITE_ZEIGEN) : List.of();
        }
        List<String> namen = new ArrayList<>(List.of(DOKUMENTE_SUCHEN, DOKUMENT_ZEIGEN, FRISTEN));
        if (finanz(kontext.mandant())) {
            namen.add(KENNZAHL);
            namen.add(OFFENE_POSTEN);
        }
        if (vollstaendigkeitErlaubt(kontext.sicht())) {
            namen.add(VOLLSTAENDIGKEIT);
        }
        if (steuerUebersichtErlaubt(kontext) && steuer(kontext.mandant())) {
            namen.add(STEUER_UEBERSICHT);
        }
        if (wissen) {
            namen.add(WISSEN_INDEX);
            namen.add(WISSEN_SEITE_ZEIGEN);
        }
        return List.copyOf(namen);
    }

    /** Wird {@code werkzeug} für diesen Kontext angeboten? */
    public boolean erlaubt(WerkzeugKontext kontext, String werkzeug) {
        return angeboten(kontext).contains(werkzeug);
    }

    /**
     * Sieht die Rolle A3 und A4 uneingeschränkt ({@code inhaber}, {@code treuhaender}, {@code geschaeftsstelle})?
     * Nur dann gibt es {@code vollstaendigkeit}, damit gefilterte Lücken keine falschen Lücken zeigen (Req 4.2, 5.2).
     */
    public static boolean vollstaendigkeitErlaubt(Sichtregel sicht) {
        return sicht.normal() && sicht.intern() && sicht.personal() == Sichtregel.Personal.ALLE;
    }

    private boolean steuerUebersichtErlaubt(WerkzeugKontext kontext) {
        if (kontext.rolle() == Rolle.TREUHAENDER) {
            try {
                return vollstaendigkeitErlaubt(kontext.sicht()) && steuerfreigabe.test(kontext);
            } catch (RuntimeException e) {
                LOG.errorf("Steuerfreigabe nicht ermittelbar: %s", e.getClass().getName());
                return false;
            }
        }
        return Rechtematrix.ergebnis(kontext.rolle(), Aktion.A32) == Ergebnis.ERLAUBT
                && Rechtematrix.ergebnis(kontext.rolle(), Aktion.A35) == Ergebnis.ERLAUBT
                && vollstaendigkeitErlaubt(kontext.sicht());
    }

    /** Fail closed: Scheitert die Frage, gibt es die Wissenswerkzeuge nicht (Spec 04, Requirement 22.7). */
    private boolean wissen(MandantCode mandant) {
        try {
            return wissenVerfuegbar.test(mandant);
        } catch (RuntimeException e) {
            LOG.errorf("Freischaltung der Wissensbasis nicht ermittelbar: %s", e.getClass().getName());
            return false;
        }
    }

    /** Fail closed: Scheitert die Frage, gibt es die Finanzwerkzeuge nicht (kein Wert im Log). */
    private boolean finanz(MandantCode mandant) {
        try {
            return finanzVerfuegbar.test(mandant);
        } catch (RuntimeException e) {
            LOG.errorf("Finanzfunktionen nicht ermittelbar: %s", e.getClass().getName());
            return false;
        }
    }

    private boolean steuer(MandantCode mandant) {
        try {
            return steuerVerfuegbar.test(mandant);
        } catch (RuntimeException e) {
            LOG.errorf("Steuerfunktionen nicht ermittelbar: %s", e.getClass().getName());
            return false;
        }
    }
}
