package ch.urinet.archiv.protokoll;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.application.ZugriffProtokoll;
import ch.urinet.archiv.protokoll.domain.ZugriffEintrag;

import java.util.Objects;
import java.util.function.Consumer;

/** Testadapter für Zugriffsprotokolle, die Einträge im Arbeitsspeicher sammeln oder ablehnen. */
public final class InMemoryZugriffProtokoll implements ZugriffProtokoll {

    private final Consumer<ZugriffEintrag> schreiber;

    public InMemoryZugriffProtokoll(Consumer<ZugriffEintrag> schreiber) {
        this.schreiber = schreiber;
    }

    @Override
    public void schreiben(ZugriffEintrag eintrag) {
        schreiber.accept(eintrag);
    }

    @Override
    public void schreiben(MandantCode mandant, ZugriffEintrag eintrag) {
        Objects.requireNonNull(mandant);
        schreiber.accept(eintrag);
    }
}
