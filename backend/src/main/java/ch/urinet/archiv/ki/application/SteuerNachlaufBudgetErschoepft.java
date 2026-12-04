package ch.urinet.archiv.ki.application;

/** Ende ohne weiteren Modellaufruf, wenn das Steuer-KI-Monatsbudget ausgeschöpft ist. */
public final class SteuerNachlaufBudgetErschoepft extends RuntimeException {

    public SteuerNachlaufBudgetErschoepft() {
        super("Steuer-KI-Nachlaufbudget ausgeschöpft", null, false, false);
    }
}
