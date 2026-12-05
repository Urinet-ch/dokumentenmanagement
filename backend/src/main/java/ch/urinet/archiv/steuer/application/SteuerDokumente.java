package ch.urinet.archiv.steuer.application;

import java.time.LocalDate;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

public interface SteuerDokumente {

    Optional<Stand> laden(UUID dokumentId, boolean sperren);

    record Stand(UUID id, String status, LocalDate datum, Integer geschaeftsjahr, BigDecimal betrag, String waehrung) {
        public Stand(UUID id, String status, LocalDate datum, Integer geschaeftsjahr) {
            this(id, status, datum, geschaeftsjahr, null, null);
        }
    }
}
