package ch.urinet.archiv.steuer.application;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.gemeinsam.application.WiederholungsSchutz;
import ch.urinet.archiv.steuer.domain.SteuerBetragQuelle;
import ch.urinet.archiv.steuer.domain.SteuerKategorie;
import ch.urinet.archiv.steuer.domain.SteuerMarkierung;
import ch.urinet.archiv.steuer.domain.SteuerMarkierungStatus;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import org.jboss.logging.Logger;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.HashSet;
import java.util.UUID;

@ApplicationScoped
public class SteuerMarkierungen implements SteuerMarkierungVorschlag {

    private static final Logger LOG = Logger.getLogger(SteuerMarkierungen.class);

    private final SteuerDokumente dokumente;
    private final SteuerMarkierungRepository markierungen;
    private final SteuerkategorienAbfrage kategorien;
    private final WiederholungsSchutz wiederholungen;

    public SteuerMarkierungen(SteuerDokumente dokumente, SteuerMarkierungRepository markierungen,
                              SteuerkategorienAbfrage kategorien) {
        this(dokumente, markierungen, kategorien, null);
    }

    @Inject
    public SteuerMarkierungen(SteuerDokumente dokumente, SteuerMarkierungRepository markierungen,
                              SteuerkategorienAbfrage kategorien, WiederholungsSchutz wiederholungen) {
        this.dokumente = dokumente;
        this.markierungen = markierungen;
        this.kategorien = kategorien;
        this.wiederholungen = wiederholungen;
    }

    @Transactional
    public SteuerMarkierung anlegen(UUID dokumentId, Angaben angaben, String benutzer) {
        return anlegen(dokumentId, angaben, benutzer, null, null);
    }

    @Transactional
    public SteuerMarkierung anlegen(UUID dokumentId, Angaben angaben, String benutzer,
                                    UUID schluessel, byte[] anfrage) {
        funktionPruefen();
        angabenPruefen(angaben);
        SteuerDokumente.Stand dokument = dokumentLaden(dokumentId, true);
        UUID markierungId = UUID.randomUUID();
        if (schluessel != null) {
            WiederholungsSchutz.Reservierung reservierung = wiederholungen.starten(benutzer,
                    "POST /api/v1/dokumente/{id}/steuer-markierungen", schluessel, anfrage, markierungId);
            if (!reservierung.neu()) {
                return markierungDesDokuments(dokumentId, reservierung.ergebnisId(), false);
            }
            markierungId = reservierung.ergebnisId();
        }
        if (!List.of("EINGANGSKORB", "ARCHIVIERT").contains(dokument.status())) {
            throw new FachFehler(Fehlercode.STATUS_KONFLIKT);
        }
        SteuerKategorie kategorie = kategorieLaden(angaben.kategorieCode());
        dokumentBetragPruefen(angaben, dokument);
        if (angaben.betragQuelle() == SteuerBetragQuelle.KI_VORSCHLAG) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        UUID neueMarkierungId = markierungId;
        SteuerMarkierung markierung = erzeuge(() -> SteuerMarkierung.neu(neueMarkierungId, dokumentId,
                angaben.steuerjahr(), kategorie, angaben.betrag(), angaben.waehrung(), angaben.betragQuelle(),
                angaben.teilbetrag(), angaben.begruendung(), benutzer, Instant.now()));
        markierungen.anlegen(markierung);
        LOG.infof("Steuermarkierung %s für Dokument %s angelegt", markierung.id(), dokumentId);
        return markierung;
    }

    @Override
    @Transactional
    public SteuerMarkierung vorschlagen(UUID dokumentId, Angaben angaben, String erzeuger) {
        funktionPruefen();
        angabenPruefen(angaben);
        if (angaben.betragQuelle() != SteuerBetragQuelle.KI_VORSCHLAG) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        SteuerDokumente.Stand dokument = dokumentLaden(dokumentId, true);
        if (!"EINGANGSKORB".equals(dokument.status()) && !"ARCHIVIERT".equals(dokument.status())) {
            throw new FachFehler(Fehlercode.STATUS_KONFLIKT);
        }
        SteuerKategorie kategorie = kategorieLaden(angaben.kategorieCode());
        SteuerMarkierung markierung = erzeuge(() -> SteuerMarkierung.neu(UUID.randomUUID(), dokumentId,
                angaben.steuerjahr(), kategorie, angaben.betrag(), angaben.waehrung(), angaben.betragQuelle(),
                angaben.teilbetrag(), angaben.begruendung(), erzeuger, Instant.now()));
        markierungen.anlegen(markierung);
        LOG.infof("KI-Steuervorschlag %s für Dokument %s angelegt", markierung.id(), dokumentId);
        return markierung;
    }

    @Override
    @Transactional
    public int kiVorschlaegeVerwerfen(UUID dokumentId, String erzeuger) {
        funktionPruefen();
        dokumentLaden(dokumentId, true);
        int verworfen = 0;
        for (SteuerMarkierung bisher : markierungen.fuerDokument(dokumentId)) {
            if (bisher.status() == SteuerMarkierungStatus.VORGESCHLAGEN
                    && bisher.betragQuelle() == SteuerBetragQuelle.KI_VORSCHLAG
                    && erzeuger.equals(bisher.geaendertVon())) {
                versionAnhaengen(bisher.statusSetzen(SteuerMarkierungStatus.ABGELEHNT, erzeuger, Instant.now()),
                        bisher.version());
                verworfen++;
            }
        }
        if (verworfen > 0) {
            LOG.infof("%d KI-Steuervorschläge für Dokument %s verworfen", verworfen, dokumentId);
        }
        return verworfen;
    }

    @Transactional
    public List<SteuerMarkierung> fuerDokument(UUID dokumentId) {
        funktionPruefen();
        dokumentLaden(dokumentId, false);
        return markierungen.fuerDokument(dokumentId);
    }

    @Transactional
    public SteuerMarkierung aktuell(UUID dokumentId, UUID id) {
        funktionPruefen();
        return markierungDesDokuments(dokumentId, id, false);
    }

    @Transactional
    public List<SteuerMarkierung> historie(UUID dokumentId, UUID id) {
        funktionPruefen();
        markierungDesDokuments(dokumentId, id, false);
        return markierungen.historie(id);
    }

    @Transactional
    public SteuerMarkierung aendern(UUID dokumentId, UUID id, int erwarteteVersion, Angaben angaben,
                                    String benutzer) {
        funktionPruefen();
        angabenPruefen(angaben);
        SteuerMarkierung bisher = markierungDesDokuments(dokumentId, id, true);
        versionPruefen(bisher, erwarteteVersion);
        if (angaben.begruendung() == null || angaben.begruendung().isBlank()) {
            throw new FachFehler(Fehlercode.PFLICHTFELD_FEHLT);
        }
        SteuerDokumente.Stand dokument = dokumentLaden(bisher.dokumentId(), true);
        archiviertPruefen(dokument);
        SteuerKategorie kategorie = kategorieLaden(angaben.kategorieCode());
        dokumentBetragPruefen(angaben, dokument);
        if (angaben.betragQuelle() == SteuerBetragQuelle.KI_VORSCHLAG) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        SteuerMarkierung neu = erzeuge(() -> bisher.aendern(angaben.steuerjahr(), kategorie, angaben.betrag(),
                angaben.waehrung(), angaben.betragQuelle(), angaben.teilbetrag(), angaben.begruendung(),
                benutzer, Instant.now()));
        versionAnhaengen(neu, erwarteteVersion);
        LOG.infof("Steuermarkierung %s auf Version %d geändert", id, neu.version());
        return neu;
    }

    @Transactional
    public List<SteuerMarkierung> gemeinsamAendern(UUID dokumentId, List<VersionierteMarkierung> ausgewaehlt,
                                                    Integer steuerjahr, String kategorieCode, String begruendung,
                                                    String benutzer) {
        funktionPruefen();
        if (ausgewaehlt == null || ausgewaehlt.isEmpty() || ausgewaehlt.size() > 100
                || ausgewaehlt.stream().anyMatch(Objects::isNull)
                || ausgewaehlt.stream().anyMatch(eintrag -> eintrag.id() == null)
                || new HashSet<>(ausgewaehlt.stream().map(VersionierteMarkierung::id).toList()).size()
                != ausgewaehlt.size()
                || steuerjahr == null && (kategorieCode == null || kategorieCode.isBlank())) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        if (begruendung == null || begruendung.isBlank()) {
            throw new FachFehler(Fehlercode.PFLICHTFELD_FEHLT);
        }
        SteuerDokumente.Stand dokument = dokumentLaden(dokumentId, true);
        archiviertPruefen(dokument);
        SteuerKategorie gemeinsameKategorie = kategorieCode == null
                ? null : kategorieLaden(kategorieCode);
        List<SteuerMarkierung> neueStaende = ausgewaehlt.stream().map(eintrag -> {
            SteuerMarkierung bisher = markierungDesDokuments(dokumentId, eintrag.id(), true);
            versionPruefen(bisher, eintrag.version());
            if (bisher.betragQuelle() == SteuerBetragQuelle.DOKUMENT) {
                dokumentBetragPruefen(new Angaben(bisher.steuerjahr(), bisher.kategorie().code(), bisher.betrag(),
                        bisher.waehrung(), bisher.betragQuelle(), bisher.teilbetrag(), begruendung), dokument);
            }
            SteuerKategorie kategorie = gemeinsameKategorie == null
                    ? kategorieLaden(bisher.kategorie().code()) : gemeinsameKategorie;
            int jahr = steuerjahr == null ? bisher.steuerjahr() : steuerjahr;
            return erzeuge(() -> bisher.gemeinsameFelderAendern(jahr, kategorie, begruendung, benutzer, Instant.now()));
        }).toList();
        for (int i = 0; i < neueStaende.size(); i++) {
            versionAnhaengen(neueStaende.get(i), ausgewaehlt.get(i).version());
        }
        LOG.infof("Mehrere Steuermarkierungen für Dokument %s geändert (Anzahl %d)",
                dokumentId, neueStaende.size());
        return neueStaende;
    }

    @Transactional
    public SteuerMarkierung bestaetigen(UUID dokumentId, UUID id, int erwarteteVersion, String benutzer) {
        return statusSetzen(dokumentId, id, erwarteteVersion, benutzer, SteuerMarkierungStatus.BESTAETIGT);
    }

    @Transactional
    public SteuerMarkierung ablehnen(UUID dokumentId, UUID id, int erwarteteVersion, String benutzer) {
        return statusSetzen(dokumentId, id, erwarteteVersion, benutzer, SteuerMarkierungStatus.ABGELEHNT);
    }

    private SteuerMarkierung statusSetzen(UUID dokumentId, UUID id, int erwarteteVersion, String benutzer,
                                          SteuerMarkierungStatus status) {
        funktionPruefen();
        SteuerMarkierung bisher = markierungDesDokuments(dokumentId, id, true);
        versionPruefen(bisher, erwarteteVersion);
        SteuerDokumente.Stand dokument = dokumentLaden(bisher.dokumentId(), true);
        if (status == SteuerMarkierungStatus.BESTAETIGT) {
            if (!dokument.bestaetigt() || !List.of("ARCHIVIERUNG", "ARCHIVIERUNG_FEHLER", "ARCHIVIERT")
                    .contains(dokument.status())) {
                throw new FachFehler(Fehlercode.STATUS_KONFLIKT);
            }
            kategorieLaden(bisher.kategorie().code());
        } else if (!"EINGANGSKORB".equals(dokument.status())
                || bisher.betragQuelle() != SteuerBetragQuelle.KI_VORSCHLAG) {
            archiviertPruefen(dokument);
        }
        SteuerMarkierung neu;
        try {
            neu = bisher.statusSetzen(status, benutzer, Instant.now());
        } catch (IllegalArgumentException e) {
            throw new FachFehler(Fehlercode.STATUS_KONFLIKT);
        }
        versionAnhaengen(neu, erwarteteVersion);
        LOG.infof("Steuermarkierung %s auf Version %d gesetzt", id, neu.version());
        return neu;
    }

    private SteuerDokumente.Stand dokumentLaden(UUID id, boolean sperren) {
        return dokumente.laden(id, sperren)
                .orElseThrow(() -> new FachFehler(Fehlercode.NICHT_GEFUNDEN));
    }

    private SteuerMarkierung markierungLaden(UUID id, boolean sperren) {
        return markierungen.aktuelle(id, sperren)
                .orElseThrow(() -> new FachFehler(Fehlercode.NICHT_GEFUNDEN));
    }

    private SteuerMarkierung markierungDesDokuments(UUID dokumentId, UUID id, boolean sperren) {
        dokumentLaden(dokumentId, sperren);
        SteuerMarkierung markierung = markierungLaden(id, sperren);
        if (!markierung.dokumentId().equals(dokumentId)) {
            throw new FachFehler(Fehlercode.NICHT_GEFUNDEN);
        }
        return markierung;
    }

    private SteuerKategorie kategorieLaden(String code) {
        return kategorien.aktiveKategorie(code)
                .orElseThrow(() -> new FachFehler(Fehlercode.KONFIGURATION_UNGUELTIG));
    }

    private void funktionPruefen() {
        if (!kategorien.steuerfunktionAktiv()) {
            throw new FachFehler(Fehlercode.NICHT_ERLAUBT);
        }
    }

    private static void archiviertPruefen(SteuerDokumente.Stand dokument) {
        if (!"ARCHIVIERT".equals(dokument.status())) {
            throw new FachFehler(Fehlercode.STATUS_KONFLIKT);
        }
    }

    private static void dokumentBetragPruefen(Angaben angaben, SteuerDokumente.Stand dokument) {
        if (angaben.betragQuelle() == SteuerBetragQuelle.DOKUMENT
                && (dokument.betrag() == null || angaben.betrag() == null
                || dokument.betrag().compareTo(angaben.betrag()) != 0
                || !Objects.equals(dokument.waehrung(), angaben.waehrung()))) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
    }

    private static void versionPruefen(SteuerMarkierung markierung, int erwarteteVersion) {
        if (markierung.version() != erwarteteVersion) {
            throw new FachFehler(Fehlercode.VERSION_KONFLIKT);
        }
    }

    private static void angabenPruefen(Angaben angaben) {
        Objects.requireNonNull(angaben, "angaben");
        if ((angaben.betragQuelle() == SteuerBetragQuelle.MANUELL || angaben.teilbetrag())
                && (angaben.begruendung() == null || angaben.begruendung().isBlank())) {
            throw new FachFehler(Fehlercode.PFLICHTFELD_FEHLT);
        }
    }

    private void versionAnhaengen(SteuerMarkierung neu, int erwarteteVersion) {
        if (!markierungen.versionAnhaengen(neu, erwarteteVersion)) {
            throw new FachFehler(Fehlercode.VERSION_KONFLIKT);
        }
    }

    private static SteuerMarkierung erzeuge(Erzeugung erzeugung) {
        try {
            return erzeugung.erzeugen();
        } catch (IllegalArgumentException e) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
    }

    @FunctionalInterface
    private interface Erzeugung {
        SteuerMarkierung erzeugen();
    }

    public record Angaben(int steuerjahr, String kategorieCode, BigDecimal betrag, String waehrung,
                          SteuerBetragQuelle betragQuelle, boolean teilbetrag, String begruendung) {
    }

    public record VersionierteMarkierung(UUID id, int version) {
    }
}
