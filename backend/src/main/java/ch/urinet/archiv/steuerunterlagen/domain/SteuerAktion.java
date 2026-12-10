package ch.urinet.archiv.steuerunterlagen.domain;

/** Steuerrechte der Spec 11, Requirement 8.5; unabhängig von den Dokumentrechten aus Spec 01. */
public enum SteuerAktion {
    A30(false),
    A31(false),
    A32(true),
    A33(true),
    A34(true),
    A35(true),
    A36(false),
    A37(false);

    private final boolean jahresfreigabeErlaubt;

    SteuerAktion(boolean jahresfreigabeErlaubt) {
        this.jahresfreigabeErlaubt = jahresfreigabeErlaubt;
    }

    public boolean jahresfreigabeErlaubt() {
        return jahresfreigabeErlaubt;
    }
}
