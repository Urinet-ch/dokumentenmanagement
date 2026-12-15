package ch.urinet.archiv.verarbeitung.application;

@FunctionalInterface
public interface SmtpAnmeldeProbe {
    void pruefen() throws Exception;
}
