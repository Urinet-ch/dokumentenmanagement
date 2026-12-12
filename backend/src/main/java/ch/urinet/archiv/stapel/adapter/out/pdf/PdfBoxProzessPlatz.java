package ch.urinet.archiv.stapel.adapter.out.pdf;

import java.util.concurrent.Semaphore;

final class PdfBoxProzessPlatz {
    static final Semaphore PLATZ = new Semaphore(1);

    private PdfBoxProzessPlatz() {
    }
}
