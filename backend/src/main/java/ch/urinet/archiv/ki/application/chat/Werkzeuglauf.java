package ch.urinet.archiv.ki.application.chat;

import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * Rahmen jedes Werkzeugaufrufs (Spec 02, Req 5.1): Kontext aus dem {@link WerkzeugKontextRegister} unter der Lauf-ID,
 * sonst {@link WerkzeugFehler#KEIN_KONTEXT} ohne Datenbankzugriff; Werkzeug nach der {@link WerkzeugAuswahl} angeboten,
 * sonst {@link WerkzeugFehler#NICHT_VERFUEGBAR}; dann die Arbeit unabhängig vom aufrufenden Thread im Mandanten des
 * Kontexts ({@link MandantKontext#mit}). Die Transaktion beginnt erst in der Arbeit (eigene, kurze Transaktion je
 * Aufruf), weil {@code MandantKontext} keine laufende übernimmt.
 */
@ApplicationScoped
public class Werkzeuglauf {

    private final WerkzeugKontextRegister register;
    private final WerkzeugAuswahl auswahl;
    private final MandantKontext mandanten;
    private final BiFunction<MandantCode, Benutzer, Sichtregel> sichtregeln;

    @Inject
    public Werkzeuglauf(WerkzeugKontextRegister register, WerkzeugAuswahl auswahl, MandantKontext mandanten,
                        SichtregelPort sichtregeln) {
        this(register, auswahl, mandanten, sichtregeln::fuer);
    }

    public Werkzeuglauf(WerkzeugKontextRegister register, WerkzeugAuswahl auswahl, MandantKontext mandanten) {
        this(register, auswahl, mandanten, (code, benutzer) -> Sichtregel.fuer(benutzer));
    }

    private Werkzeuglauf(WerkzeugKontextRegister register, WerkzeugAuswahl auswahl, MandantKontext mandanten,
                         BiFunction<MandantCode, Benutzer, Sichtregel> sichtregeln) {
        this.register = register;
        this.auswahl = auswahl;
        this.mandanten = mandanten;
        this.sichtregeln = sichtregeln;
    }

    public void gesehen(Object lauf, java.util.Collection<java.util.UUID> ids) {
        register.gesehen(lauf, ids);
    }

    public java.util.Set<java.util.UUID> gesehene(Object lauf) {
        return register.gesehene(lauf);
    }

    public Map<UUID, Integer> nummerieren(Object lauf, Collection<UUID> ids) {
        return register.nummerieren(lauf, ids);
    }

    public List<UUID> nummerierte(Object lauf) {
        return register.nummerierte(lauf);
    }

    public <T> T ausfuehren(Object lauf, String werkzeug, Function<WerkzeugKontext, T> arbeit) {
        WerkzeugKontext kontext = register.finden(lauf)
                .orElseThrow(() -> new WerkzeugFehler(WerkzeugFehler.KEIN_KONTEXT));
        if (!auswahl.erlaubt(kontext, werkzeug)) {
            throw new WerkzeugFehler(WerkzeugFehler.NICHT_VERFUEGBAR);
        }
        return mandanten.mit(kontext.mandant(), () -> {
            WerkzeugKontext aktuell = new WerkzeugKontext(kontext.mandant(), kontext.benutzer(), kontext.rolle(),
                    sichtregeln.apply(kontext.mandant(), kontext.benutzer()), kontext.ip(), kontext.modus());
            if (!auswahl.erlaubt(aktuell, werkzeug)) {
                throw new WerkzeugFehler(WerkzeugFehler.NICHT_VERFUEGBAR);
            }
            return arbeit.apply(aktuell);
        });
    }
}
