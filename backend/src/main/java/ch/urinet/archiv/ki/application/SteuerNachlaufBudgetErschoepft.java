package ch.urinet.archiv.ki.application;

import ch.urinet.archiv.gemeinsam.domain.WertefreieMeldung;

/** Ende ohne weiteren Modellaufruf, wenn das Steuer-KI-Monatsbudget ausgeschöpft ist. */
public final class SteuerNachlaufBudgetErschoepft extends RuntimeException implements WertefreieMeldung {

    public SteuerNachlaufBudgetErschoepft() {
        super("Steuer-KI-Nachlaufbudget ausgeschöpft", null, false, false);
    }
}
