package ch.urinet.archiv.stapel.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Trennt analysierte Seiten ohne I/O; die Bilanz muss zum Original passen. */
public final class StapelTrenner {
    public enum Profil { STAPEL, EINZELN, GLAS }
    public enum Meldungsart { TRENNBLATT_IM_EINZELPROFIL, SEITENINHALT_MIT_CODE, ART_INAKTIV, NUR_LEERSEITEN }

    public record Meldung(Meldungsart art, int seite) {
    }

    public record Dokument(List<Integer> seiten, String artHinweis, String ordnerHinweis, boolean ohneTrennblatt) {
        public Dokument {
            seiten = List.copyOf(seiten);
            if (seiten.isEmpty()) {
                throw new IllegalArgumentException("Dokument ohne Inhaltsseiten");
            }
        }
    }

    public record Bilanz(int gesamt, int inhalt, int trenn, int ordner, int leer) {
        public Bilanz {
            if (gesamt < 0 || inhalt < 0 || trenn < 0 || ordner < 0 || leer < 0
                    || (long) inhalt + trenn + ordner + leer != gesamt) {
                throw new IllegalArgumentException("Seitenbilanz stimmt nicht");
            }
        }
    }

    public record Ergebnis(List<Dokument> dokumente, Bilanz bilanz, List<Meldung> meldungen) {
        public Ergebnis {
            dokumente = List.copyOf(dokumente);
            meldungen = List.copyOf(meldungen);
        }
    }

    private StapelTrenner() {
    }

    public static Ergebnis trennen(Profil profil, int seitenGesamt, List<AnalysierteSeite> seiten,
                                   Set<String> aktiveArten) {
        Objects.requireNonNull(profil, "profil");
        Objects.requireNonNull(seiten, "seiten");
        Objects.requireNonNull(aktiveArten, "aktiveArten");
        if (seitenGesamt < 0 || seiten.size() != seitenGesamt) {
            throw new IllegalArgumentException("Seitenbilanz stimmt nicht");
        }
        List<Dokument> dokumente = new ArrayList<>();
        List<Meldung> meldungen = new ArrayList<>();
        List<Integer> aktuell = new ArrayList<>();
        String art = null;
        String ordner = null;
        boolean ohneTrennblatt = profil == Profil.STAPEL;
        int inhalt = 0, trenn = 0, deckblatt = 0, leer = 0;
        int ersterLeer = 0;
        for (int i = 0; i < seiten.size(); i++) {
            AnalysierteSeite seite = Objects.requireNonNull(seiten.get(i), "seite");
            if (seite.nummer() != i + 1) {
                throw new IllegalArgumentException("Seiten fehlen, sind doppelt oder nicht in Reihenfolge");
            }
            AnalysierteSeite.Typ typ = seite.typ();
            boolean inhaltMitCode = typ == AnalysierteSeite.Typ.INHALT && seite.code() != null;
            if (profil != Profil.STAPEL && (typ == AnalysierteSeite.Typ.TRENN || typ == AnalysierteSeite.Typ.ORDNER)) {
                meldungen.add(new Meldung(Meldungsart.TRENNBLATT_IM_EINZELPROFIL, seite.nummer()));
                typ = AnalysierteSeite.Typ.INHALT;
            }
            switch (typ) {
                case INHALT -> {
                    if (inhaltMitCode) {
                        meldungen.add(new Meldung(Meldungsart.SEITENINHALT_MIT_CODE, seite.nummer()));
                    }
                    aktuell.add(seite.nummer());
                    inhalt++;
                }
                case LEER -> {
                    leer++;
                    if (ersterLeer == 0) {
                        ersterLeer = seite.nummer();
                    }
                }
                case TRENN, ORDNER -> {
                    abschliessen(dokumente, meldungen, aktuell, art, ordner, ohneTrennblatt, ersterLeer);
                    aktuell = new ArrayList<>();
                    ersterLeer = 0;
                    if (typ == AnalysierteSeite.Typ.TRENN) {
                        trenn++;
                        art = seite.code().art();
                        if (art != null && !aktiveArten.contains(art)) {
                            meldungen.add(new Meldung(Meldungsart.ART_INAKTIV, seite.nummer()));
                            art = null;
                        }
                    } else {
                        deckblatt++;
                        ordner = seite.code().titel();
                        art = null;
                    }
                    ohneTrennblatt = false;
                }
            }
        }
        abschliessen(dokumente, meldungen, aktuell, art, ordner, ohneTrennblatt, ersterLeer);
        return new Ergebnis(dokumente, new Bilanz(seitenGesamt, inhalt, trenn, deckblatt, leer), meldungen);
    }

    public static Ergebnis alsEinDokument(int seitenGesamt, List<AnalysierteSeite> seiten) {
        Objects.requireNonNull(seiten, "seiten");
        if (seitenGesamt < 1 || seiten.size() != seitenGesamt) {
            throw new IllegalArgumentException("Seitenbilanz stimmt nicht");
        }
        List<Integer> alleSeiten = new ArrayList<>(seitenGesamt);
        int inhalt = 0, trenn = 0, ordner = 0, leer = 0;
        for (int i = 0; i < seiten.size(); i++) {
            AnalysierteSeite seite = Objects.requireNonNull(seiten.get(i), "seite");
            if (seite.nummer() != i + 1) {
                throw new IllegalArgumentException("Seiten fehlen, sind doppelt oder nicht in Reihenfolge");
            }
            alleSeiten.add(seite.nummer());
            switch (seite.typ()) {
                case INHALT -> inhalt++;
                case LEER -> leer++;
                case TRENN -> trenn++;
                case ORDNER -> ordner++;
            }
        }
        return new Ergebnis(List.of(new Dokument(alleSeiten, null, null, false)),
                new Bilanz(seitenGesamt, inhalt, trenn, ordner, leer), List.of());
    }

    private static void abschliessen(List<Dokument> dokumente, List<Meldung> meldungen, List<Integer> seiten,
                                    String art, String ordner, boolean ohneTrennblatt, int ersterLeer) {
        if (!seiten.isEmpty()) {
            dokumente.add(new Dokument(seiten, art, ordner, ohneTrennblatt));
        } else if (ersterLeer != 0) {
            meldungen.add(new Meldung(Meldungsart.NUR_LEERSEITEN, ersterLeer));
        }
    }
}
