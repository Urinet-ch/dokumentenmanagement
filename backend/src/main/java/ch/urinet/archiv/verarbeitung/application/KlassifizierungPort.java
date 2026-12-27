package ch.urinet.archiv.verarbeitung.application;

import ch.urinet.archiv.verarbeitung.domain.Klassifizierungszustand;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Driven Port für Sperren der lokalen Erstklassifizierung (Spec 09, Req 18). */
public interface KlassifizierungPort {

    List<Abholung> abholen(String tokenId, int anzahl);

    List<UUID> gescheiterte(List<UUID> dokumente);

    Map<UUID, Klassifizierungszustand> zustaende(List<UUID> dokumente);

    Optional<Sperre> sperreLaden(String tokenId, UUID sperre, boolean sperren);

    boolean vorschlagSichern(String tokenId, UUID sperre, int erwarteteVersion, String json, String modell);

    boolean freigeben(String tokenId, UUID sperre, boolean ohneErgebnis);

    boolean sperrenAufheben(UUID dokumentId);

    record Abholung(UUID sperre, UUID dokumentId, int dokumentVersion, Instant ablauf, String sha256,
                    String volltext, String qrDaten, int konfigurationVersion, String mime, Integer seiten) {
    }

    record Sperre(UUID id, UUID dokumentId, String status, boolean gueltig, int dokumentVersion,
                  int aktuelleVersion, String dokumentStatus, boolean bestaetigt, boolean vorschlagVorhanden,
                  String sha256, String mime, Integer seiten) {
    }
}
