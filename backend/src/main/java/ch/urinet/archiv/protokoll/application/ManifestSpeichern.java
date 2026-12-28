package ch.urinet.archiv.protokoll.application;

import ch.urinet.archiv.protokoll.application.ManifestDaten.Blatt;
import ch.urinet.archiv.protokoll.application.ManifestDaten.Bestandsdatei;
import ch.urinet.archiv.protokoll.application.ManifestDaten.Fristen;
import ch.urinet.archiv.protokoll.application.ManifestDaten.ManifestStand;
import ch.urinet.archiv.protokoll.application.ManifestDaten.NeuesManifest;
import ch.urinet.archiv.protokoll.application.ZugriffProtokoll;
import ch.urinet.archiv.protokoll.domain.ManifestEintrag;
import ch.urinet.archiv.protokoll.domain.ManifestFenster;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.protokoll.domain.ProtokollDetails;
import ch.urinet.archiv.protokoll.domain.ZugriffEintrag;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.Auftrag;
import ch.urinet.archiv.verarbeitung.application.AuftragService;
import ch.urinet.archiv.verarbeitung.domain.Nutzlast;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Kurze Transaktionen von {@link ManifestErzeugen} (design.md «Pflichten der Handler», (2)): Lesen ohne, Schreiben mit
 * gesichertem Anspruch auf den Auftrag. Eigene Klasse, weil {@code @Transactional} nur über den Proxy wirkt.
 */
@ApplicationScoped
public class ManifestSpeichern {

    static final List<String> PROTOKOLLE = List.copyOf(ProtokollZeilenSerialisierung.tabellen());

    private final ManifestDaten daten;
    private final AuftragService auftraege;
    private final ZugriffProtokoll protokoll;

    public ManifestSpeichern(ManifestDaten daten, AuftragService auftraege, ZugriffProtokoll protokoll) {
        this.daten = daten;
        this.auftraege = auftraege;
        this.protokoll = protokoll;
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public Optional<ManifestStand> letztes() {
        return daten.letztes();
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public Optional<ManifestStand> stand(LocalDate datum) {
        return daten.stand(datum);
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public Set<String> manifestierteTabellenBis(LocalDate datum) {
        return daten.manifestierteTabellenBis(datum);
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public List<ManifestDaten.Zustaendig> prueflaufFenster(Optional<LocalDate> nach, int anzahl) {
        return daten.prueflaufFenster(nach, anzahl);
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public List<ManifestEintrag> eintraege(Instant von, Instant bis) {
        return daten.eintraege(von, bis);
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public List<Bestandsdatei> bestandsdateien(Instant von, Instant bis) {
        return daten.bestandsdateien(von, bis);
    }

    /** Das für den Zeitpunkt zuständige Manifest (Prüflauf, Req 15.5). */
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public Optional<ManifestDaten.Zustaendig> zustaendig(Instant zeitpunkt) {
        return daten.zustaendig(zeitpunkt);
    }

    /** Einträge, Fristen, Blätter und Sicherungsnachweise des Fensters. */
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public Sammlung sammeln(MandantCode mandant, ManifestFenster fenster) {
        return sammeln(mandant, fenster, daten.manifestierteTabellenBis(fenster.datum()));
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public Sammlung sammeln(MandantCode mandant, ManifestFenster fenster, Set<String> bereitsManifestiert) {
        Map<String, List<Blatt>> blaetter = new LinkedHashMap<>();
        for (String tabelle : PROTOKOLLE) {
            List<Blatt> zeilen = ProtokollZeilenSerialisierung.altbestandTabellen().contains(tabelle)
                    && !bereitsManifestiert.contains(tabelle)
                    ? daten.blaetterBis(tabelle, fenster.bis())
                    : daten.blaetter(tabelle, fenster.von(), fenster.bis());
            blaetter.put(tabelle, zeilen);
        }
        return new Sammlung(daten.eintraege(fenster.von(), fenster.bis()), daten.fristen(fenster.von(), fenster.bis()),
                blaetter, daten.sicherungen(mandant, fenster.von(), fenster.bis()));
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public void festhalten(Auftrag auftrag, NeuesManifest manifest) {
        auftraege.anspruchSichern(auftrag);
        daten.festhalten(manifest);
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public void wiederherstellen(MandantCode mandant, List<NeuesManifest> manifeste, String wer, String beschreibung) {
        manifeste.forEach(daten::festhalten);
        protokoll.schreiben(mandant, new ZugriffEintrag(Optional.of("betreiber:" + wer), Optional.empty(),
                ProtokollAktion.WIEDERHERSTELLUNG, Optional.empty(), Optional.empty(),
                new ProtokollDetails(beschreibung, null, null)));
    }

    /** Reiht die übrigen Tage als neuen Auftrag ein, wenn ein Lauf seine Höchstzahl erreicht hat. */
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public long folgeauftrag(Auftrag auftrag, LocalDate bisTag) {
        auftraege.anspruchSichern(auftrag);
        return auftraege.einreihen(ManifestErzeugen.TYP, new Nutzlast(Map.of(ManifestErzeugen.BIS_TAG,
                bisTag.toEpochDay())));
    }

    public record Sammlung(List<ManifestEintrag> eintraege, Fristen fristen, Map<String, List<Blatt>> blaetter,
                           List<String> sicherungen) {
        public Sammlung {
            eintraege = List.copyOf(eintraege);
            blaetter = Map.copyOf(blaetter);
            sicherungen = List.copyOf(sicherungen);
        }
    }
}
