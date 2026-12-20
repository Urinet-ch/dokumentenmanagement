package ch.urinet.archiv.verarbeitung.application;

@FunctionalInterface
public interface SmtpAnmeldeProbe {
    Pruefung vorbereiten();

    @FunctionalInterface
    interface Pruefung {
        void pruefen() throws Exception;
    }
}
