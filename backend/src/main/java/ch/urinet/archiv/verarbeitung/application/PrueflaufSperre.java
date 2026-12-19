package ch.urinet.archiv.verarbeitung.application;

import ch.urinet.archiv.mandant.domain.MandantCode;

import java.util.Optional;

public interface PrueflaufSperre {

    Optional<Sperre> versuchen(MandantCode mandant);

    interface Sperre extends AutoCloseable {
        @Override
        void close();
    }

    final class Belegt extends RuntimeException {
        public Belegt() {
            super("Ein Prüflauf für diesen Mandanten läuft bereits oder ist vorgemerkt.");
        }
    }
}
