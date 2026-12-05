package ch.urinet.archiv.steuerunterlagen.application;

import ch.urinet.archiv.dokument.application.DokumentRepository;
import ch.urinet.archiv.dokument.domain.Dokument;
import ch.urinet.archiv.dokumentart.domain.Vertraulichkeit;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import ch.urinet.archiv.sicherheit.application.SichtregelAnwendung;
import ch.urinet.archiv.steuer.application.SteuerkategorienAbfrage;
import ch.urinet.archiv.steuerunterlagen.domain.SteuerAktion;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Gemeinsamer Berechtigungs- und Sichtfilter für spätere Steuerlisten, Summen, Quellen, Exporte und Downloads.
 * Prüft Dokumente über den bestehenden Sichtregel-Port; eine Steuermarkierung erweitert deren Rechte nie.
 */
@ApplicationScoped
public class SteuerSichtpruefung {

    private final JahresfreigabeRepository freigaben;
    private final DokumentRepository dokumente;
    private final Supplier<SteuerkategorienAbfrage> kategorien;
    private final Function<Benutzer, Sichtregel> sichtregeln;

    @Inject
    public SteuerSichtpruefung(JahresfreigabeRepository freigaben, DokumentRepository dokumente,
                             Instance<SteuerkategorienAbfrage> kategorien, SichtregelAnwendung sichtregeln) {
        this(freigaben, dokumente, kategorien::get, sichtregeln::fuer);
    }

    public SteuerSichtpruefung(JahresfreigabeRepository freigaben, DokumentRepository dokumente,
                              Instance<SteuerkategorienAbfrage> kategorien) {
        this(freigaben, dokumente, kategorien::get, Sichtregel::fuer);
    }

    SteuerSichtpruefung(JahresfreigabeRepository freigaben, DokumentRepository dokumente,
                      SteuerkategorienAbfrage kategorien) {
        this(freigaben, dokumente, () -> kategorien, Sichtregel::fuer);
    }

    private SteuerSichtpruefung(JahresfreigabeRepository freigaben, DokumentRepository dokumente,
                              Supplier<SteuerkategorienAbfrage> kategorien,
                              Function<Benutzer, Sichtregel> sichtregeln) {
        this.freigaben = Objects.requireNonNull(freigaben, "freigaben");
        this.dokumente = Objects.requireNonNull(dokumente, "dokumente");
        this.kategorien = Objects.requireNonNull(kategorien, "kategorien");
        this.sichtregeln = Objects.requireNonNull(sichtregeln, "sichtregeln");
    }

    /** Rechteprüfung vor jedem Lesen/Aggregieren; nur A32–A35 sind für Treuhänder freigabefähig. */
    @Transactional
    public void berechtigungPruefen(Benutzer benutzer, SteuerAktion aktion, int jahr) {
        parameterPruefen(benutzer, aktion, jahr);
        if (!steuerrechtErteilt(benutzer, aktion, jahr)) {
            throw new FachFehler(Fehlercode.NICHT_ERLAUBT);
        }
    }

    /** Eine einzelne Quelle ist nur sichtbar, wenn Steuerrecht, Dokumentrecht und Kategorienschutz alle gelten. */
    @Transactional
    public boolean sichtbar(Benutzer benutzer, SteuerAktion aktion, int jahr,
                            String kategorieCode, UUID dokumentId) {
        berechtigungPruefen(benutzer, aktion, jahr);
        return quellDokumentSichtbar(benutzer, kategorieCode, dokumentId);
    }

    /** Einzelne Markierungen dürfen bei fehlender Jahresfreigabe nicht von einem 403 auf ihre Existenz schliessen lassen. */
    @Transactional
    public boolean sichtbarWennFreigegeben(Benutzer benutzer, SteuerAktion aktion, int jahr,
                                           String kategorieCode, UUID dokumentId) {
        parameterPruefen(benutzer, aktion, jahr);
        return steuerrechtErteilt(benutzer, aktion, jahr)
                && quellDokumentSichtbar(benutzer, kategorieCode, dokumentId);
    }

    private boolean quellDokumentSichtbar(Benutzer benutzer, String kategorieCode, UUID dokumentId) {
        if (kategorieCode == null || kategorieCode.isBlank() || dokumentId == null) {
            return false;
        }
        Sichtregel regel = sichtregeln.apply(benutzer);
        Dokument dokument = dokumente.finden(dokumentId, regel).orElse(null);
        if (dokument == null || !dokument.bestaetigtesDokument()) {
            return false;
        }
        Vertraulichkeit mindestVertraulichkeit = kategorien.get().mindestVertraulichkeit(kategorieCode)
                .orElseThrow(() -> new FachFehler(Fehlercode.KONFIGURATION_UNGUELTIG));
        return Vertraulichkeit.aus(dokument.wirksameVertraulichkeit())
                .filter(stufe -> stufe.ordinal() >= mindestVertraulichkeit.ordinal())
                .isPresent();
    }

    private static void parameterPruefen(Benutzer benutzer, SteuerAktion aktion, int jahr) {
        if (benutzer == null || aktion == null || jahr < 1 || jahr > 9999) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
    }

    private boolean steuerrechtErteilt(Benutzer benutzer, SteuerAktion aktion, int jahr) {
        return benutzer.rolle() == Rolle.INHABER
                || benutzer.rolle() == Rolle.TREUHAENDER && aktion.jahresfreigabeErlaubt()
                && freigaben.letzterStand(jahr, benutzer.id()).filter(stand -> stand.aktiv()).isPresent();
    }

    /** Filtert Listen ohne Zähler oder Daten unsichtbarer Dokumente offenzulegen. */
    @Transactional
    public List<Kandidat> sichtbare(Benutzer benutzer, SteuerAktion aktion, int jahr,
                                    Collection<Kandidat> kandidaten) {
        berechtigungPruefen(benutzer, aktion, jahr);
        return kandidaten.stream().filter(k -> k.jahr() == jahr)
                .filter(k -> sichtbar(benutzer, aktion, jahr, k.kategorieCode(), k.dokumentId())).toList();
    }

    /**
     * Summen/Exports dürfen keine Teilergebnisse liefern: Wenn auch nur eine passende Markierung nicht sichtbar ist,
     * wird die ganze Anfrage verweigert, bevor ein Betrag oder eine Trefferzahl ausgegeben wird.
     */
    @Transactional
    public void vollstaendigSichtbar(Benutzer benutzer, SteuerAktion aktion, int jahr,
                                    Collection<Kandidat> kandidaten) {
        berechtigungPruefen(benutzer, aktion, jahr);
        List<Kandidat> passend = kandidaten.stream().filter(k -> k.jahr() == jahr).toList();
        if (passend.isEmpty()) {
            return;
        }
        SteuerkategorienAbfrage kategorienAbfrage = kategorien.get();
        Map<String, Vertraulichkeit> mindeststufen = passend.stream().map(Kandidat::kategorieCode).distinct()
                .collect(Collectors.toMap(Function.identity(), code -> kategorienAbfrage.mindestVertraulichkeit(code)
                        .orElseThrow(() -> new FachFehler(Fehlercode.KONFIGURATION_UNGUELTIG))));
        Set<UUID> dokumentIds = passend.stream().map(Kandidat::dokumentId).collect(Collectors.toSet());
        Map<UUID, Dokument> sichtbareDokumente = dokumente.finden(dokumentIds, Sichtregel.fuer(benutzer)).stream()
                .filter(Dokument::bestaetigtesDokument)
                .collect(Collectors.toMap(Dokument::id, Function.identity()));
        boolean vollstaendig = passend.stream().allMatch(kandidat -> {
            Dokument dokument = sichtbareDokumente.get(kandidat.dokumentId());
            return dokument != null && Vertraulichkeit.aus(dokument.wirksameVertraulichkeit())
                    .filter(stufe -> stufe.ordinal() >= mindeststufen.get(kandidat.kategorieCode()).ordinal())
                    .isPresent();
        });
        if (!vollstaendig) {
            throw new FachFehler(Fehlercode.NICHT_ERLAUBT);
        }
    }

    public record Kandidat(int jahr, String kategorieCode, UUID dokumentId) {
        public Kandidat {
            if (jahr < 1 || jahr > 9999 || kategorieCode == null || kategorieCode.isBlank() || dokumentId == null) {
                throw new IllegalArgumentException("Ungültiger Steuer-Sichtfilterkandidat");
            }
        }
    }
}
