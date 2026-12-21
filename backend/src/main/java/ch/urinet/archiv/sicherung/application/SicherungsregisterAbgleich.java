package ch.urinet.archiv.sicherung.application;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherung.domain.SicherungsArt;

import java.io.IOException;
import java.io.Reader;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** Reiner Vergleichskern; die Prüfung und Herkunft der Nachweise liegen beim aufrufenden Adapter. */
public final class SicherungsregisterAbgleich {

    private SicherungsregisterAbgleich() {
    }

    public enum Status {
        UEBEREINSTIMMUNG(0), FEHLEND(10), MEHRDEUTIG(11), UNPASSEND(12), VERAENDERT(13), INDEX_UNGUELTIG(14);

        private final int exitCode;

        Status(int exitCode) {
            this.exitCode = exitCode;
        }

        public int exitCode() {
            return exitCode;
        }
    }

    public record Ergebnis(Status status, int geprueft) {
    }

    /** Ein aufgelöster Index-Hash und der tatsächlich gelesene Chiffrat-Hash. */
    public record Chiffrat(String erwartet, String gelesen) {
    }

    public record Registereintrag(SicherungsArt art, Optional<MandantCode> mandant, String sha256,
                                 Instant erstellt) {
    }

    /** Der Adapter darf nur unabhängig geprüfte Tagesmanifeste übergeben. */
    public record Manifestnachweis(MandantCode mandant, Instant von, Instant bis, List<String> sicherung) {
        public Manifestnachweis {
            Objects.requireNonNull(mandant);
            Objects.requireNonNull(bis);
            sicherung = List.copyOf(sicherung);
            if (von != null && !von.isBefore(bis)) {
                throw new IllegalArgumentException("Ungültiges Manifestfenster");
            }
        }
    }

    private record Artefakt(SicherungsArt art, Optional<MandantCode> mandant, String sha256) {
    }

    public static Ergebnis vergleichen(Reader index, List<Chiffrat> chiffrate, List<Registereintrag> register,
                                       List<Manifestnachweis> manifeste) throws IOException {
        RestoreIndex.Inhalt inhalt;
        try {
            inhalt = RestoreIndex.lesen(index);
        } catch (IllegalArgumentException e) {
            return new Ergebnis(Status.INDEX_UNGUELTIG, 0);
        }

        List<Artefakt> artefakte = new ArrayList<>();
        inhalt.allgemein().forEach((art, hash) -> artefakte.add(new Artefakt(art, Optional.empty(), hash)));
        inhalt.mandanten().forEach((mandant, daten) -> {
            artefakte.add(new Artefakt(SicherungsArt.INVENTAR, Optional.of(mandant), daten.inventar()));
            daten.bucket().forEach(hash -> artefakte.add(new Artefakt(SicherungsArt.BUCKET, Optional.of(mandant), hash)));
        });

        int geprueft = 0;
        for (Artefakt artefakt : artefakte) {
            List<Chiffrat> dateien = chiffrate.stream()
                    .filter(c -> artefakt.sha256().equals(c.erwartet())).toList();
            if (dateien.isEmpty()) {
                return new Ergebnis(Status.FEHLEND, geprueft);
            }
            if (dateien.size() != 1) {
                return new Ergebnis(Status.MEHRDEUTIG, geprueft);
            }
            if (!artefakt.sha256().equals(dateien.getFirst().gelesen())) {
                return new Ergebnis(Status.VERAENDERT, geprueft);
            }
            List<Registereintrag> eintraege = register.stream()
                    .filter(e -> artefakt.sha256().equals(e.sha256())).toList();
            if (eintraege.isEmpty()) {
                return new Ergebnis(Status.FEHLEND, geprueft);
            }
            if (eintraege.size() != 1) {
                return new Ergebnis(Status.MEHRDEUTIG, geprueft);
            }
            Registereintrag eintrag = eintraege.getFirst();
            if (eintrag.art() != artefakt.art() || !artefakt.mandant().equals(eintrag.mandant())
                    || eintrag.erstellt() == null) {
                return new Ergebnis(Status.UNPASSEND, geprueft);
            }
            List<Manifestnachweis> hashbelege = manifeste.stream()
                    .filter(m -> m.sicherung().contains(artefakt.sha256())).toList();
            if (hashbelege.isEmpty()) {
                return new Ergebnis(Status.FEHLEND, geprueft);
            }
            List<Manifestnachweis> belege = hashbelege.stream()
                    .filter(m -> artefakt.mandant().isEmpty() || artefakt.mandant().get().equals(m.mandant()))
                    .filter(m -> (m.von() == null || !eintrag.erstellt().isBefore(m.von()))
                            && eintrag.erstellt().isBefore(m.bis()))
                    .toList();
            if (belege.isEmpty()) {
                return new Ergebnis(Status.UNPASSEND, geprueft);
            }
            Set<MandantCode> gesehen = new HashSet<>();
            if (belege.stream().anyMatch(m -> !gesehen.add(m.mandant()))) {
                return new Ergebnis(Status.MEHRDEUTIG, geprueft);
            }
            geprueft++;
        }
        return new Ergebnis(Status.UEBEREINSTIMMUNG, geprueft);
    }
}
