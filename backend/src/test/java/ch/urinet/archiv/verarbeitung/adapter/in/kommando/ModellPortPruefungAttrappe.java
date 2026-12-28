package ch.urinet.archiv.verarbeitung.adapter.in.kommando;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Queue;

@Alternative
@Priority(1)
@ApplicationScoped
public class ModellPortPruefungAttrappe extends ModellPortPruefung {

    private final Queue<Boolean> ergebnisse = new ArrayDeque<>();
    private int pruefungen;

    public ModellPortPruefungAttrappe() {
    }

    ModellPortPruefungAttrappe(Boolean... ergebnisse) {
        this.ergebnisse.addAll(Arrays.asList(ergebnisse));
    }

    @Override
    public synchronized boolean gehoertDemBenutzer(String modellAdresse) {
        pruefungen++;
        return ergebnisse.isEmpty() || ergebnisse.remove();
    }

    synchronized int pruefungen() {
        return pruefungen;
    }

    synchronized void zuruecksetzen(Boolean... ergebnisse) {
        this.ergebnisse.clear();
        this.ergebnisse.addAll(Arrays.asList(ergebnisse));
        pruefungen = 0;
    }
}
