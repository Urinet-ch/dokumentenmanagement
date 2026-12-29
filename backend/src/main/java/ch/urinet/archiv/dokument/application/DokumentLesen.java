package ch.urinet.archiv.dokument.application;

import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.dokument.domain.Dokument;
import ch.urinet.archiv.dokument.domain.DokumentStatus;
import ch.urinet.archiv.dokumentart.domain.Dokumentart;
import ch.urinet.archiv.konfiguration.application.RegelPruefung;
import ch.urinet.archiv.konfiguration.domain.Regel;
import ch.urinet.archiv.dokumentart.application.DokumentartVerwaltung;
import ch.urinet.archiv.dokumentart.domain.AufbewahrungAb;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.mandant.application.MandantEinstellungen;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.io.InputStream;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Dokument und Eingangskorb lesen (A2–A5, Req 2.3, 2.21, 2.24). Ein unsichtbares oder fremdes Dokument gilt als nicht
 * vorhanden (404, Req 1.4); die REST-Schicht prüft das Recht vorher, hier filtert die {@link Sichtregel} nochmals.
 */
@ApplicationScoped
@Transactional
public class DokumentLesen {

    static final int GROESSE_MAX = 100;

    private final DokumentRepository repository;
    private final DokumentStatusPort status;
    private final MandantAufloesung aufloesung;
    private final MandantEinstellungen einstellungen;
    private final AblagePort ablage;
    private final BigDecimal schwelle;
    private final DokumentartVerwaltung arten;
    private final DokumentKlassifikationenPort klassifikationen;
    private final RegelPruefung regelPruefung;

    public DokumentLesen(DokumentRepository repository, DokumentStatusPort status, MandantAufloesung aufloesung,
                         MandantEinstellungen einstellungen, AblagePort ablage,
                         @ConfigProperty(name = "archiv.ki.schwelle") BigDecimal schwelle,
                         DokumentartVerwaltung arten, DokumentKlassifikationenPort klassifikationen,
                         RegelPruefung regelPruefung) {
        this.repository = repository;
        this.status = status;
        this.aufloesung = aufloesung;
        this.einstellungen = einstellungen;
        this.ablage = ablage;
        this.schwelle = schwelle;
        this.arten = arten;
        this.klassifikationen = klassifikationen;
        this.regelPruefung = regelPruefung;
    }

    /** Sicherheit, unter der ein Feld des KI-Vorschlags «bitte prüfen» zeigt (Req 7.6). */
    public BigDecimal schwelle() {
        return schwelle;
    }

    public Dokument lesen(Benutzer benutzer, UUID id) {
        return lesen(Sichtregel.fuer(benutzer), id);
    }

    public Dokument lesen(Sichtregel sichtregel, UUID id) {
        return sichtbar(sichtregel, id)
                .orElseThrow(() -> new FachFehler(Fehlercode.NICHT_GEFUNDEN));
    }

    public Optional<Dokument> sichtbar(Benutzer benutzer, UUID id) {
        return sichtbar(Sichtregel.fuer(benutzer), id);
    }

    public Optional<Dokument> sichtbar(Sichtregel sichtregel, UUID id) {
        return repository.finden(id, sichtregel);
    }

    /**
     * Dokument, Warnungen und Fassungen in einer Transaktion. Unter READ COMMITTED (PostgreSQL-Standard) sieht jede
     * Abfrage einen eigenen Stand; dass Version und Versionsliste zueinander passen, sichert erst die Begrenzung der
     * Fassungen auf {@code version < dokument.version()} (Review #106).
     */
    public Ansicht ansicht(Benutzer benutzer, UUID id) {
        Dokument dokument = lesen(benutzer, id);
        return new Ansicht(dokument, warnungen(benutzer, dokument), fassungen(dokument));
    }

    public record Ansicht(Dokument dokument, List<Warnung> warnungen, List<Fassung> fassungen) {
    }

    /**
     * Versionsliste eines mit {@link #lesen} gelesenen, also sichtbaren Dokuments, neueste zuerst (Req 10.1), nur
     * Fassungen vor dessen Version: Eine nach dem Lesen gesicherte Fassung gehört zu einer neueren Version.
     */
    public List<Fassung> fassungen(Dokument dokument) {
        return repository.fassungen(dokument.id(), dokument.version());
    }

    /**
     * Vorschaubild (PNG) einer Seite eines sichtbaren Dokuments (Req 8.1, design.md «REST-API»). Seite unter 1 → 400;
     * unsichtbares Dokument, Seite über der Seitenzahl oder fehlendes Bild → 404. Der Aufrufer schliesst den Datenstrom.
     */
    public InputStream vorschau(Benutzer benutzer, UUID id, int seite) {
        if (seite < 1) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        Dokument dokument = lesen(benutzer, id);
        if (dokument.seiten() == null || seite > dokument.seiten()) {
            throw new FachFehler(Fehlercode.NICHT_GEFUNDEN);
        }
        return ablage.lesenVorschau(aufloesung.pruefen(), id, seite)
                .orElseThrow(() -> new FachFehler(Fehlercode.NICHT_GEFUNDEN));
    }

    /** Eingangskorb, neueste zuerst; {@code seite} ab 0, {@code groesse} 1–{@value #GROESSE_MAX}, sonst 400. */
    public Seite<Dokument> eingangskorb(Benutzer benutzer, int seite, int groesse) {
        return eingangskorb(Sichtregel.fuer(benutzer), seite, groesse);
    }

    public Seite<Dokument> eingangskorb(Sichtregel sichtregel, int seite, int groesse) {
        if (seite < 0 || groesse < 1 || groesse > GROESSE_MAX) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        return repository.eingangskorb(sichtregel, seite, groesse);
    }

    /**
     * Warnungen eines Dokuments im Eingangskorb (Req 8.10, design.md «Statusmodell»): {@code BELEGNUMMER_BEKANNT}, wenn
     * ein anderes, nicht verworfenes Dokument gleiche Art, Belegnummer und Partner hat und die Art keine eigene Art
     * des Mandanten ist (dort verhindert Req 8.9 die Bestätigung). Ein fehlendes Fristfeld wird auch in der Antwort
     * nach Bestätigung oder Artwechsel angezeigt (Spec 05, Req 4.4).
     */
    public List<Warnung> warnungen(Benutzer benutzer, Dokument dokument) {
        return warnungen(benutzer, dokument, dokument.art() == null ? Map.of() : klassifikationen.laden(dokument.id()));
    }

    /** Wie {@link #warnungen(Benutzer, Dokument)} mit schon geladenen Klassifikationen. */
    public List<Warnung> warnungen(Benutzer benutzer, Dokument dokument, Map<String, List<String>> klassifikationsWerte) {
        return warnungen(benutzer, dokument, klassifikationsWerte, dokument.art() == null ? List.of() : regeln());
    }

    /** Dokumentregeln der aktuellen Konfiguration, einmal je Seite des Eingangskorbs geladen. */
    public List<Regel> regeln() {
        return regelPruefung.regeln();
    }

    /**
     * Wie {@link #warnungen(Benutzer, Dokument, Map)} mit schon geladenen Regeln (Liste im Eingangskorb). Der Lesepfad
     * nimmt keine Sperre (Spec 05, Req 5.3).
     */
    public List<Warnung> warnungen(Benutzer benutzer, Dokument dokument, Map<String, List<String>> klassifikationsWerte,
                                   List<Regel> regeln) {
        List<Warnung> warnungen = new ArrayList<>();
        if (dokument.art() != null) {
            var regel = arten.finden(dokument.art()).aufbewahrung();
            if (regel.ab() == AufbewahrungAb.FELD && fristfeldLeer(dokument, regel.feld())) {
                warnungen.add(new Warnung(Warnung.FRISTBEZUG_FEHLT, null));
            }
            var werte = RegelMetadaten.aus(dokument, klassifikationsWerte,
                    regelPruefung.zusatzWerte(dokument.zusatz()));
            regelPruefung.warnungen(regeln, dokument.art(), werte, dokument.id()).forEach(w ->
                    warnungen.add(new Warnung(w.code(), null, w.meldung())));
        }
        if (!DokumentStatus.EINGANGSKORB_STATUS.contains(dokument.status()) || dokument.art() == null
                || einstellungen.lesen(aufloesung.pruefen()).eigeneArten().contains(dokument.art())) {
            return List.copyOf(warnungen);
        }
        Optional<UUID> vorhanden = status.gleicherBeleg(dokument.id());
        if (vorhanden.isEmpty()) {
            return List.copyOf(warnungen);
        }
        UUID sichtbar = repository.sichtbar(vorhanden.get(), Sichtregel.fuer(benutzer)) ? vorhanden.get() : null;
        warnungen.add(new Warnung(Warnung.BELEGNUMMER_BEKANNT, sichtbar));
        return List.copyOf(warnungen);
    }

    /** Warnungen einer Eingangskorbseite mit gebündelten Art- und Dublettenabfragen. */
    public Map<UUID, List<Warnung>> warnungen(Benutzer benutzer, List<Dokument> dokumente,
                                               Map<UUID, Map<String, List<String>>> klassifikationsWerte,
                                               List<Regel> regeln) {
        if (dokumente.isEmpty()) {
            return Map.of();
        }
        List<Dokumentart> dokumentarten = dokumente.stream().anyMatch(d -> d.art() != null)
                ? arten.alle() : List.of();
        Map<String, Dokumentart> artenNachCode = new HashMap<>();
        Set<String> eigeneArten = new HashSet<>();
        for (Dokumentart dokumentart : dokumentarten) {
            artenNachCode.put(dokumentart.code(), dokumentart);
            if (dokumentart.selbstAusgestellt()) {
                eigeneArten.add(dokumentart.code());
            }
        }

        Map<UUID, Map<String, Object>> regelWerte = new HashMap<>();
        List<RegelPruefung.DokumentWerte> regelDokumente = new ArrayList<>();
        for (Dokument dokument : dokumente) {
            if (dokument.art() == null) {
                continue;
            }
            Map<String, Object> werte = RegelMetadaten.aus(dokument,
                    klassifikationsWerte.getOrDefault(dokument.id(), Map.of()),
                    regelPruefung.zusatzWerte(dokument.zusatz()));
            regelWerte.put(dokument.id(), werte);
            regelDokumente.add(new RegelPruefung.DokumentWerte(dokument.id(), dokument.art(), werte));
        }
        Map<UUID, List<RegelPruefung.Warnung>> regelWarnungen =
                regelPruefung.warnungenJeSeite(regeln, regelDokumente);

        List<UUID> dublettenPruefen = dokumente.stream()
                .filter(d -> DokumentStatus.EINGANGSKORB_STATUS.contains(d.status()) && d.art() != null
                        && !eigeneArten.contains(d.art()))
                .map(Dokument::id).toList();
        Map<UUID, UUID> gleicheBelege = status.gleicheBelege(dublettenPruefen);
        Set<UUID> sichtbareDubletten = gleicheBelege.isEmpty() ? Set.of()
                : repository.sichtbareIds(gleicheBelege.values(), Sichtregel.fuer(benutzer));

        Map<UUID, List<Warnung>> ergebnis = new HashMap<>();
        for (Dokument dokument : dokumente) {
            List<Warnung> warnungen = new ArrayList<>();
            if (dokument.art() != null) {
                Dokumentart art = Optional.ofNullable(artenNachCode.get(dokument.art()))
                        .orElseThrow(() -> new FachFehler(Fehlercode.NICHT_GEFUNDEN));
                var aufbewahrung = art.aufbewahrung();
                if (aufbewahrung.ab() == AufbewahrungAb.FELD
                        && fristfeldLeer(dokument, aufbewahrung.feld())) {
                    warnungen.add(new Warnung(Warnung.FRISTBEZUG_FEHLT, null));
                }
                regelWarnungen.getOrDefault(dokument.id(), List.of()).forEach(w ->
                        warnungen.add(new Warnung(w.code(), null, w.meldung())));
            }
            if (DokumentStatus.EINGANGSKORB_STATUS.contains(dokument.status()) && dokument.art() != null
                    && !eigeneArten.contains(dokument.art())) {
                UUID vorhanden = gleicheBelege.get(dokument.id());
                if (vorhanden != null) {
                    UUID sichtbar = sichtbareDubletten.contains(vorhanden) ? vorhanden : null;
                    warnungen.add(new Warnung(Warnung.BELEGNUMMER_BEKANNT, sichtbar));
                }
            }
            ergebnis.put(dokument.id(), List.copyOf(warnungen));
        }
        return Map.copyOf(ergebnis);
    }

    /**
     * Beim Lesen gilt ein unlesbarer Altwert im Fristfeld wie ein fehlender (Spec 05, Req 4.4): Der Bestand bleibt
     * sichtbar, die Warnung erscheint. Die strenge Ablehnung ({@code ZUSATZ_UNGUELTIG}) bleibt auf den Schreibpfaden.
     */
    private boolean fristfeldLeer(Dokument dokument, String feld) {
        try {
            return arten.fristbezug(dokument.zusatz()).datum(feld) == null;
        } catch (FachFehler e) {
            if (e.code() == Fehlercode.ZUSATZ_UNGUELTIG) {
                return true;
            }
            throw e;
        }
    }
}
