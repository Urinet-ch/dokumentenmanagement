package ch.urinet.archiv.stapel.application;

import ch.urinet.archiv.stapel.domain.AnalysierteSeite;
import ch.urinet.archiv.stapel.domain.StapelTrenner;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Stapeldaten und Dokument-/Seitenverweise im aktuellen Mandanten. */
public interface StapelTrennungSpeicher {

    Optional<Stapel> laden(UUID id);

    Set<String> aktiveArten();

    void zeitgrenzenSetzen();

    void anhalten(UUID id, Meldung meldung);

    void getrennt(UUID id, StapelTrenner.Ergebnis ergebnis, List<Zuordnung> zuordnungen,
                  List<Meldung> meldungen);

    record Stapel(UUID id, StapelTrenner.Profil profil, String status, String schluessel, String version,
                  String sha256, long groesse, List<AnalysierteSeite> seiten) {
        public Stapel {
            seiten = List.copyOf(seiten);
        }
    }

    record Zuordnung(UUID dokumentId, List<Integer> seiten) {
        public Zuordnung {
            seiten = List.copyOf(seiten);
            if (seiten.isEmpty()) {
                throw new IllegalArgumentException("Dokumentzuordnung ohne Inhaltsseiten");
            }
        }
    }

    record Meldung(String code, Integer seite) {
    }
}
