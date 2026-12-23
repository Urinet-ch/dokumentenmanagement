package ch.urinet.archiv.importe.application.quelle;

import ch.urinet.archiv.importe.domain.quelle.Quelle;
import ch.urinet.archiv.protokoll.domain.ProtokollDetails;

import java.util.List;

public interface QuellenAenderungsProtokoll {
    void schreiben(Quelle quelle, List<ProtokollDetails.Aenderung> aenderungen);
}
