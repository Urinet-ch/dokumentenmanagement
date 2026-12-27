package ch.urinet.archiv.sicherheit.application;

import ch.urinet.archiv.gemeinsam.domain.ZuVieleAnfragen;

/**
 * Messpunkt der Grenzen je Lese-Token (Spec 15, Req 7.1, 7.2): nur feste Gründe ({@code ANFRAGEN}, {@code SUCHE},
 * {@code LAEUFT}), nie Token-ID, Halter oder Mandant.
 */
public interface LeseTokenGrenzenKennzahl {

    void abgelehnt(ZuVieleAnfragen.Grund grund);

    void verweigerungAbgelehnt();

    /** Die Prüfung selbst ist ausgefallen; die Anfrage wurde durchgelassen. */
    void ausgefallen();
}
