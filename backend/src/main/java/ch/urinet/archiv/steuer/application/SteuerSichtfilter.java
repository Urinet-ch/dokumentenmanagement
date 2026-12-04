package ch.urinet.archiv.steuer.application;

import java.util.Set;

public interface SteuerSichtfilter {
    void pruefen(int steuerjahr, Set<String> rollen);
}
