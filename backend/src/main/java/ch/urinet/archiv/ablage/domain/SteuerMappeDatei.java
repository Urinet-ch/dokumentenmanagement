package ch.urinet.archiv.ablage.domain;

import java.util.UUID;

/** Schlüsselbereich für Steuer-Mappen im Mandanten-Bucket. */
public final class SteuerMappeDatei {
    public static final String PRAEFIX = "steuer-mappen/";

    private SteuerMappeDatei() {
    }

    public static String schluessel(UUID id) {
        return PRAEFIX + id + ".pdf";
    }

    public static boolean erlaubt(String schluessel) {
        return schluessel != null && schluessel.matches("^steuer-mappen/[0-9a-fA-F-]{36}\\.pdf$");
    }
}
