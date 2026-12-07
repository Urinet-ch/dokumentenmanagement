package ch.urinet.archiv.steuer;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.steuer.application.SteuerDokumente;
import ch.urinet.archiv.steuer.application.SteuerMarkierungRepository;
import ch.urinet.archiv.steuer.application.SteuerMarkierungen;
import ch.urinet.archiv.steuer.application.SteuerMarkierungen.Angaben;
import ch.urinet.archiv.steuer.application.SteuerMarkierungen.VersionierteMarkierung;
import ch.urinet.archiv.steuer.application.SteuerkategorienAbfrage;
import ch.urinet.archiv.steuer.domain.SteuerBetragQuelle;
import ch.urinet.archiv.steuer.domain.SteuerBereich;
import ch.urinet.archiv.steuer.domain.SteuerKategorie;
import ch.urinet.archiv.steuer.domain.SteuerMarkierung;
import io.cucumber.java.Before;
import io.cucumber.java.de.Angenommen;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Und;
import io.cucumber.java.de.Wenn;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Spec-Szenarien mit isolierten Test-Doubles; Persistenz und Transaktionen werden separat integriert getestet. */
public class SteuerMarkierungenSchritte {

    private static final String BENUTZER = "inhaber";
    private static final String CODE = "PRIVAT_A";
    private static final SteuerKategorie PRIVAT =
            new SteuerKategorie(CODE, "Privat A", SteuerBereich.PRIVAT, "test-v1");

    private UUID dokumentId;
    private LocalDate datum;
    private String dokumentStatus;
    private BigDecimal finanzBetrag;
    private String finanzWaehrung;
    private SteuerMarkierungen service;
    private Repository repository;
    private final List<SteuerMarkierung> angelegt = new ArrayList<>();
    private FachFehler fehler;
    private List<SteuerMarkierung> geaenderte;

    @Before
    public void vorbereiten() {
        dokumentId = UUID.randomUUID();
        datum = LocalDate.of(2026, 6, 15);
        dokumentStatus = "ARCHIVIERT";
        finanzBetrag = null;
        finanzWaehrung = null;
        repository = new Repository();
        angelegt.clear();
        fehler = null;
        geaenderte = List.of();
        service = new SteuerMarkierungen(
                (id, sperren) -> id.equals(dokumentId)
                        ? Optional.of(new SteuerDokumente.Stand(id, dokumentStatus, datum, null,
                                finanzBetrag, finanzWaehrung, !"EINGANGSKORB".equals(dokumentStatus)))
                        : Optional.empty(),
                repository,
                new Kategorien());
    }

    @Angenommen("ein archiviertes Privatdokument mit Belegjahr {int}")
    public void archiviertesPrivatdokument(int jahr) {
        datum = LocalDate.of(jahr, 6, 15);
    }

    @Wenn("ich zwei begründete manuelle Markierungen mit den Beträgen {string} und {string} im Jahr {int} anlege")
    public void zweiManuelleMarkierungen(String erster, String zweiter, int jahr) {
        angelegt.add(service.anlegen(dokumentId, manuell(erster, jahr, "Erste Einzelposition"), BENUTZER));
        angelegt.add(service.anlegen(dokumentId, manuell(zweiter, jahr, "Zweite Einzelposition"), BENUTZER));
    }

    @Dann("sind beide Werte getrennte Vorschläge für dasselbe Dokument")
    public void getrennteVorschlaege() {
        assertThat(angelegt).hasSize(2).extracting(SteuerMarkierung::status)
                .containsOnly(ch.urinet.archiv.steuer.domain.SteuerMarkierungStatus.VORGESCHLAGEN);
        assertThat(angelegt).extracting(SteuerMarkierung::id).doesNotHaveDuplicates();
        assertThat(angelegt).extracting(SteuerMarkierung::dokumentId).containsOnly(dokumentId);
        assertThat(angelegt).extracting(SteuerMarkierung::betrag)
                .containsExactly(new BigDecimal("12.34"), new BigDecimal("45.67"));
        assertThat(angelegt).allSatisfy(m -> assertThat(m.zaehltAlsBestaetigt(true)).isFalse());
    }

    @Und("eine manuelle Markierung ohne Begründung wird abgelehnt")
    public void fehlendeBegruendung() {
        try {
            service.anlegen(dokumentId, new Angaben(2026, CODE, new BigDecimal("1.00"), "CHF",
                    SteuerBetragQuelle.MANUELL, false, null), BENUTZER);
        } catch (FachFehler e) {
            fehler = e;
        }
        assertThat(fehler).isNotNull().extracting(FachFehler::code).isEqualTo(Fehlercode.PFLICHTFELD_FEHLT);
        fehler = null;
    }

    @Und("eine Markierung für ein anderes Privatjahr ist möglich")
    public void anderesSteuerjahr() {
        assertThat(service.anlegen(dokumentId, manuell("1.00", 2025, "Jahreszuordnung"), BENUTZER).steuerjahr())
                .isEqualTo(2025);
    }

    @Wenn("ich eine Markierung ausdrücklich bestätige und danach ändere")
    public void bestaetigenUndAendern() {
        SteuerMarkierung neu = service.anlegen(dokumentId, manuell("12.34", 2026, "Erfassung"), BENUTZER);
        SteuerMarkierung bestaetigt = service.bestaetigen(dokumentId, neu.id(), neu.version(), BENUTZER);
        geaenderte = List.of(service.aendern(dokumentId, neu.id(), bestaetigt.version(),
                manuell("13.00", 2026, "Korrektur"), BENUTZER));
    }

    @Dann("steht die Änderung als neuer Vorschlag mit beiden Statusständen in der Historie")
    public void historisierteAenderung() {
        SteuerMarkierung neu = geaenderte.getFirst();
        assertThat(neu.status().name()).isEqualTo("VORGESCHLAGEN");
        assertThat(neu.statusVorher().name()).isEqualTo("BESTAETIGT");
        assertThat(neu.geaendertVon()).isEqualTo(BENUTZER);
        assertThat(neu.zeitUtc()).isNotNull();
        assertThat(repository.historie(neu.id())).hasSize(3);
    }

    @Und("ein veralteter Stand wird mit VERSION_KONFLIKT abgewiesen")
    public void veralteterStand() {
        SteuerMarkierung neu = geaenderte.getFirst();
        try {
            service.bestaetigen(dokumentId, neu.id(), 1, BENUTZER);
        } catch (FachFehler e) {
            fehler = e;
        }
        assertThat(fehler).isNotNull().extracting(FachFehler::code).isEqualTo(Fehlercode.VERSION_KONFLIKT);
    }

    @Angenommen("ein archiviertes Privatdokument mit zwei Markierungen")
    public void dokumentMitZweiMarkierungen() {
        angelegt.add(service.anlegen(dokumentId, manuell("10.00", 2026, "Erfassung"), BENUTZER));
        angelegt.add(service.anlegen(dokumentId, manuell("20.00", 2026, "Erfassung"), BENUTZER));
    }

    @Wenn("ich beide gemeinsam ändere und die zweite Version veraltet ist")
    public void gemeinsamAendernMitKonflikt() {
        try {
            geaenderte = service.gemeinsamAendern(dokumentId, List.of(
                    new VersionierteMarkierung(angelegt.get(0).id(), 1),
                    new VersionierteMarkierung(angelegt.get(1).id(), 0)), 2026, "PRIVAT_A", "Korrektur", BENUTZER);
        } catch (FachFehler e) {
            fehler = e;
        }
    }

    @Dann("bleiben beide Markierungshistorien unverändert")
    public void historienUnveraendert() {
        assertThat(fehler).isNotNull().extracting(FachFehler::code).isEqualTo(Fehlercode.VERSION_KONFLIKT);
        assertThat(angelegt).allSatisfy(m -> {
            assertThat(repository.aktuelle(m.id(), false)).get().extracting(SteuerMarkierung::version).isEqualTo(1);
            assertThat(repository.historie(m.id())).hasSize(1);
        });
    }

    @Angenommen("ein unbestätigtes Privatdokument mit einem KI-Steuervorschlag")
    public void eingangskorbMitKiVorschlag() {
        dokumentStatus = "EINGANGSKORB";
        datum = null;
        angelegt.add(service.vorschlagen(dokumentId,
                new Angaben(2026, CODE, new BigDecimal("12.34"), "CHF",
                        SteuerBetragQuelle.KI_VORSCHLAG, false, null), "KI"));
    }

    @Dann("bleibt der KI-Steuervorschlag unbestätigt")
    public void kiVorschlagBleibtUnbestaetigt() {
        SteuerMarkierung vorschlag = angelegt.getFirst();
        assertThat(vorschlag.status().name()).isEqualTo("VORGESCHLAGEN");
        assertThat(vorschlag.betragQuelle()).isEqualTo(SteuerBetragQuelle.KI_VORSCHLAG);
        assertThat(vorschlag.zaehltAlsBestaetigt(false)).isFalse();
        assertThat(repository.historie(vorschlag.id())).containsExactly(vorschlag);
        assertThat(dokumentStatus).isEqualTo("EINGANGSKORB");
    }

    @Wenn("ich eine begründete manuelle Korrektur für diesen Vorschlag anlege")
    public void steuerVorschlagKorrigieren() {
        geaenderte = List.of(service.anlegen(dokumentId,
                new Angaben(2026, CODE, new BigDecimal("12.35"), "CHF",
                        SteuerBetragQuelle.MANUELL, false, "Unvollstaendiger Vorschlag korrigiert"), BENUTZER));
    }

    @Dann("bleibt die Korrektur ein unbestätigter Vorschlag und der Beleg unbestätigt")
    public void korrigierterVorschlagBleibtUnbestaetigt() {
        assertThat(geaenderte).singleElement().satisfies(markierung -> {
            assertThat(markierung.status().name()).isEqualTo("VORGESCHLAGEN");
            assertThat(markierung.betragQuelle()).isEqualTo(SteuerBetragQuelle.MANUELL);
            assertThat(markierung.begruendung()).isEqualTo("Unvollstaendiger Vorschlag korrigiert");
            assertThat(markierung.zaehltAlsBestaetigt(false)).isFalse();
        });
        assertThat(dokumentStatus).isEqualTo("EINGANGSKORB");
    }

    @Wenn("ich den Steuervorschlag ausdrücklich ablehne")
    public void steuerVorschlagAblehnen() {
        SteuerMarkierung vorschlag = angelegt.getFirst();
        geaenderte = List.of(service.ablehnen(dokumentId, vorschlag.id(), vorschlag.version(), BENUTZER));
    }

    @Dann("ist die Ablehnung historisiert und das Dokument bleibt unbestätigt")
    public void ablehnungHistorisiert() {
        SteuerMarkierung abgelehnt = geaenderte.getFirst();
        assertThat(abgelehnt.status().name()).isEqualTo("ABGELEHNT");
        assertThat(abgelehnt.statusVorher().name()).isEqualTo("VORGESCHLAGEN");
        assertThat(abgelehnt.zaehltAlsBestaetigt(false)).isFalse();
        assertThat(repository.historie(abgelehnt.id())).containsExactly(angelegt.getFirst(), abgelehnt);
        assertThat(dokumentStatus).isEqualTo("EINGANGSKORB");
    }

    @Wenn("das Dokument bestätigt ist und ich den Steuervorschlag bestätige")
    public void steuerVorschlagBestaetigen() {
        dokumentStatus = "ARCHIVIERUNG";
        datum = LocalDate.of(2026, 6, 15);
        SteuerMarkierung vorschlag = angelegt.getFirst();
        geaenderte = List.of(service.bestaetigen(dokumentId, vorschlag.id(), vorschlag.version(), BENUTZER));
    }

    @Dann("zählt die Markierung erst nach erfolgreicher Archivierung")
    public void erstArchiviertBeruecksichtigen() {
        SteuerMarkierung bestaetigt = geaenderte.getFirst();
        assertThat(bestaetigt.status().name()).isEqualTo("BESTAETIGT");
        assertThat(bestaetigt.zaehltAlsBestaetigt(false)).isFalse();
        dokumentStatus = "ARCHIVIERT";
        assertThat(bestaetigt.zaehltAlsBestaetigt(true)).isTrue();
    }

    @Angenommen("ein archiviertes Dokument mit Finanzbetrag {string} in {string}")
    public void finanzdaten(String betrag, String waehrung) {
        finanzBetrag = new BigDecimal(betrag);
        finanzWaehrung = waehrung;
    }

    @Dann("ist die Übernahme von {string} in {string} erlaubt")
    public void uebernahmeErlaubt(String betrag, String waehrung) {
        assertThat(service.anlegen(dokumentId, new Angaben(2025, CODE, new BigDecimal(betrag), waehrung,
                SteuerBetragQuelle.DOKUMENT, false, null), BENUTZER).betragQuelle())
                .isEqualTo(SteuerBetragQuelle.DOKUMENT);
    }

    @Und("eine Übernahme von {string} in {string} oder {string} in {string} wird abgelehnt")
    public void uebernahmeAbgelehnt(String betrag1, String waehrung1, String betrag2, String waehrung2) {
        for (Angaben angaben : List.of(
                new Angaben(2025, CODE, new BigDecimal(betrag1), waehrung1, SteuerBetragQuelle.DOKUMENT, false, null),
                new Angaben(2025, CODE, new BigDecimal(betrag2), waehrung2, SteuerBetragQuelle.DOKUMENT, false, null))) {
            assertThatThrownBy(() -> service.anlegen(dokumentId, angaben, BENUTZER))
                    .isInstanceOfSatisfying(FachFehler.class,
                            e -> assertThat(e.code()).isEqualTo(Fehlercode.ANFRAGE_UNGUELTIG));
        }
    }

    @Und("ohne Finanzdaten wird eine Übernahme abgelehnt, aber eine begründete manuelle Erfassung erlaubt")
    public void ohneFinanzdaten() {
        finanzBetrag = null;
        finanzWaehrung = null;
        assertThatThrownBy(() -> service.anlegen(dokumentId, dokumentBetrag("12.34", 2025), BENUTZER))
                .isInstanceOfSatisfying(FachFehler.class,
                        e -> assertThat(e.code()).isEqualTo(Fehlercode.ANFRAGE_UNGUELTIG));
        assertThat(service.anlegen(dokumentId, manuell("12.34", 2025, "Manuell"), BENUTZER).betragQuelle())
                .isEqualTo(SteuerBetragQuelle.MANUELL);
    }

    private Angaben manuell(String betrag, int jahr, String begruendung) {
        return new Angaben(jahr, CODE, new BigDecimal(betrag), "CHF", SteuerBetragQuelle.MANUELL, false,
                begruendung);
    }

    private Angaben dokumentBetrag(String betrag, int jahr) {
        return new Angaben(jahr, CODE, new BigDecimal(betrag), "CHF", SteuerBetragQuelle.DOKUMENT, false, null);
    }

    private static final class Kategorien implements SteuerkategorienAbfrage {
        @Override
        public boolean steuerfunktionAktiv() {
            return true;
        }

        @Override
        public List<SteuerKategorie> aktiveKategorien() {
            return List.of(PRIVAT);
        }

        @Override
        public Optional<SteuerKategorie> aktiveKategorie(String code) {
            return CODE.equals(code) ? Optional.of(PRIVAT) : Optional.empty();
        }

        @Override
        public Optional<ch.urinet.archiv.dokumentart.domain.Vertraulichkeit> mindestVertraulichkeit(String code) {
            throw new UnsupportedOperationException();
        }
    }

    private static final class Repository implements SteuerMarkierungRepository {
        private final Map<UUID, SteuerMarkierung> aktuelle = new HashMap<>();
        private final Map<UUID, List<SteuerMarkierung>> versionen = new HashMap<>();

        @Override
        public void anlegen(SteuerMarkierung markierung) {
            aktuelle.put(markierung.id(), markierung);
            versionen.put(markierung.id(), new ArrayList<>(List.of(markierung)));
        }

        @Override
        public List<SteuerMarkierung> fuerDokument(UUID id) {
            return aktuelle.values().stream().filter(m -> m.dokumentId().equals(id)).toList();
        }

        @Override
        public Optional<SteuerMarkierung> aktuelle(UUID id, boolean sperren) {
            return Optional.ofNullable(aktuelle.get(id));
        }

        @Override
        public List<SteuerMarkierung> historie(UUID id) {
            return List.copyOf(versionen.getOrDefault(id, List.of()));
        }

        @Override
        public boolean versionAnhaengen(SteuerMarkierung neu, int version) {
            SteuerMarkierung aktuell = aktuelle.get(neu.id());
            if (aktuell == null || aktuell.version() != version) {
                return false;
            }
            aktuelle.put(neu.id(), neu);
            versionen.get(neu.id()).add(neu);
            return true;
        }
    }
}
