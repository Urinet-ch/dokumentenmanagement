package ch.urinet.archiv.stapel.application;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Stapelliste, Protokoll und Aktionen im aktuellen Mandantenschema. */
public interface StapelWebSpeicher {

    List<Zusammenfassung> listen(Optional<String> status);

    Optional<Protokoll> lesen(UUID id);

    List<Protokoll> lesenAlle(Collection<UUID> ids);

    void aktion(UUID id, AuftragAktion aktion);

    enum AuftragAktion {
        NEU_ANALYSIEREN,
        ALS_EIN_DOKUMENT
    }

    record Zusammenfassung(UUID id, String profil, String status, Instant empfangen, String sha256,
                           long groesse, Integer seiten, Integer inhalt, Integer trenn, Integer ordner, Integer leer,
                           Integer dokumente, Boolean bilanzOk) {
    }

    record Protokoll(Zusammenfassung stapel, List<Seite> seiten, List<Dokument> dokumente,
                     List<Meldung> meldungen) {
        public Protokoll {
            seiten = List.copyOf(seiten);
            dokumente = List.copyOf(dokumente);
            meldungen = List.copyOf(meldungen);
        }
    }

    record Seite(int nummer, String typ, boolean knappLeer, UUID dokumentId, Integer seiteImDokument) {
    }

    record Dokument(UUID id, int von, int bis) {
    }

    record Meldung(String code, Integer seite) {
    }
}
