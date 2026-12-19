package ch.urinet.archiv.steuerunterlagen.application;

import ch.urinet.archiv.dokument.application.DokumentRepository;
import ch.urinet.archiv.dokument.domain.Dokument;
import ch.urinet.archiv.dokumentart.domain.Vertraulichkeit;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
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
import java.util.function.Function;
import java.util.stream.Collectors;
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

    @Inject
    public SteuerSichtpruefung(JahresfreigabeRepository freigaben, DokumentRepository dokumente,
                             Instance<SteuerkategorienAbfrage> kategorien) {
        this(freigaben, dokumente, kategorien::get);
    }

    SteuerSichtpruefung(JahresfreigabeRepository freigaben, DokumentRepository dokumente,
                      SteuerkategorienAbfrage kategorien) {
        this(freigaben, dokumente, () -> kategorien);
    }

    private SteuerSichtpruefung(JahresfreigabeRepository freigaben, DokumentRepository dokumente,
                              Supplier<SteuerkategorienAbfrage> kategorien) {
        this.freigaben = Objects.requireNonNull(freigaben, "freigaben");
        this.dokumente = Objects.requireNonNull(dokumente, "dokumente");
        this.kategorien = Objects.requireNonNull(kategorien, "kategorien");
    }

    /** Rechteprüfung vor jedem Lesen/Aggregieren; nur A32–A35 sind für Treuhänder freigabefähig. */
    @Transactional
    public void berechtigungPruefen(Benutzer benutzer, SteuerAktion aktion, int jahr) {
        if (benutzer == null || aktion == null || jahr < 1 || jahr > 9999) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        if (benutzer.rolle() == Rolle.INHABER) {
            return;
        }
        if (benutzer.rolle() != Rolle.TREUHAENDER || !aktion.jahresfreigabeErlaubt()
                || freigaben.letzterStand(jahr, benutzer.id()).filter(stand -> stand.aktiv()).isEmpty()) {
            throw new FachFehler(Fehlercode.NICHT_ERLAUBT);
        }
    }

    /** Jede gespeicherte Quelle muss im Moment der Anfrage nach der aktuellen Dokumentregel sichtbar sein. */
    @Transactional
    public void dokumenteSichtbar(Benutzer benutzer, Collection<UUID> dokumentIds) {
        if (benutzer == null || dokumentIds == null || dokumentIds.stream().anyMatch(Objects::isNull)) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        Set<UUID> erwartet = Set.copyOf(dokumentIds);
        if (erwartet.isEmpty()) {
            return;
        }
        Set<UUID> sichtbar = dokumente.finden(erwartet, Sichtregel.fuer(benutzer)).stream()
                .map(Dokument::id).collect(Collectors.toSet());
        if (!sichtbar.containsAll(erwartet)) {
            throw new FachFehler(Fehlercode.NICHT_ERLAUBT);
        }
    }

    /** Eine einzelne Quelle ist nur sichtbar, wenn Steuerrecht, Dokumentrecht und Kategorienschutz alle gelten. */
    @Transactional
    public boolean sichtbar(Benutzer benutzer, SteuerAktion aktion, int jahr,
                            String kategorieCode, UUID dokumentId) {
        berechtigungPruefen(benutzer, aktion, jahr);
        if (kategorieCode == null || kategorieCode.isBlank() || dokumentId == null) {
            return false;
        }
        Dokument dokument = dokumente.finden(dokumentId, Sichtregel.fuer(benutzer)).orElse(null);
        if (dokument == null || !dokument.bestaetigtesDokument()) {
            return false;
        }
        Vertraulichkeit mindestVertraulichkeit = kategorien.get().mindestVertraulichkeit(kategorieCode)
                .orElseThrow(() -> new FachFehler(Fehlercode.KONFIGURATION_UNGUELTIG));
        return Vertraulichkeit.aus(dokument.wirksameVertraulichkeit())
                .filter(stufe -> stufe.ordinal() >= mindestVertraulichkeit.ordinal())
                .isPresent();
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
