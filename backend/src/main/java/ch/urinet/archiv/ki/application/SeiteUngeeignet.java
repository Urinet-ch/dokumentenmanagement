package ch.urinet.archiv.ki.application;

import ch.urinet.archiv.gemeinsam.domain.WertefreieMeldung;

import java.io.IOException;

/**
 * Eine gerenderte Seite hat einen ungültigen Kopf oder mehr Pixel als {@code archiv.ki.render-pixel-max} (Review PR
 * #120). Eine Eigenschaft der Seite, kein vorübergehender Fehler: Ein Fehlversuch brächte bei jedem Versuch dasselbe.
 * Der Bildweg geht darum ohne Seitenbild weiter, der QR-Weg lässt die Seite aus (design.md «Speicher»).
 * Meldungen enthalten nur feste Texte und technische Zahlen.
 */
public class SeiteUngeeignet extends IOException implements WertefreieMeldung {

    public SeiteUngeeignet(String meldung) {
        super(meldung);
    }
}
