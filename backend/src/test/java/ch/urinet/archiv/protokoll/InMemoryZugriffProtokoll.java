package ch.urinet.archiv.protokoll;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.application.ZugriffProtokoll;
import ch.urinet.archiv.protokoll.domain.ZugriffEintrag;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;
import java.util.UUID;

/** Testadapter für Zugriffsprotokolle, die Einträge im Arbeitsspeicher sammeln oder ablehnen. */
public final class InMemoryZugriffProtokoll implements ZugriffProtokoll {

    private final Consumer<ZugriffEintrag> schreiber;
    private final ConcurrentLinkedQueue<ProtokollierterEintrag> eintraege = new ConcurrentLinkedQueue<>();
    private final ConcurrentLinkedQueue<Fehlermeldung> fehlermeldungen = new ConcurrentLinkedQueue<>();

    public InMemoryZugriffProtokoll(Consumer<ZugriffEintrag> schreiber) {
        this.schreiber = schreiber;
    }

    @Override
    public void schreiben(ZugriffEintrag eintrag) {
        eintraege.add(new ProtokollierterEintrag(Optional.empty(), eintrag));
        schreiber.accept(eintrag);
    }

    @Override
    public void schreiben(MandantCode mandant, ZugriffEintrag eintrag) {
        eintraege.add(new ProtokollierterEintrag(Optional.of(Objects.requireNonNull(mandant)), eintrag));
        schreiber.accept(eintrag);
    }

    @Override
    public void nichtProtokolliert(UUID fehlerId, Optional<String> benutzerId, Optional<UUID> dokumentId,
                                   Optional<String> aktion, RuntimeException ursache) {
        fehlermeldungen.add(new Fehlermeldung(fehlerId, benutzerId, dokumentId, aktion, ursache));
    }

    public List<ProtokollierterEintrag> eintraege() {
        return List.copyOf(eintraege);
    }

    public List<Fehlermeldung> fehlermeldungen() {
        return List.copyOf(fehlermeldungen);
    }

    public record ProtokollierterEintrag(Optional<MandantCode> mandant, ZugriffEintrag eintrag) {
    }

    public record Fehlermeldung(UUID fehlerId, Optional<String> benutzerId, Optional<UUID> dokumentId,
                                Optional<String> aktion, RuntimeException ursache) {
    }
}
