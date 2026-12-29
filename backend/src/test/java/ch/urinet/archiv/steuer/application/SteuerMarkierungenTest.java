package ch.urinet.archiv.steuer.application;

import ch.urinet.archiv.gemeinsam.LogMitschnitt;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.steuer.domain.SteuerBetragQuelle;
import ch.urinet.archiv.steuer.domain.SteuerBereich;
import ch.urinet.archiv.steuer.domain.SteuerKategorie;
import ch.urinet.archiv.steuer.domain.SteuerMarkierung;
import ch.urinet.archiv.steuer.domain.SteuerMarkierungStatus;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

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

class SteuerMarkierungenTest {

    private static final UUID DOKUMENT = UUID.randomUUID();
    private static final SteuerKategorie PRIVAT =
            new SteuerKategorie("P_A", "Privat A", SteuerBereich.PRIVAT, "c1");
    private static final SteuerKategorie FIRMA =
            new SteuerKategorie("F_A", "Firma A", SteuerBereich.FIRMA, "c1");

    @Test
    @Tag("req-3.1")
    @Tag("req-3.8")
    @Tag("req-3.11")
    void legtManuellAuchOhneFinanzdatenAnUndBestaetigtNieAutomatisch() {
        SteuerMarkierungenTestDaten daten = new SteuerMarkierungenTestDaten();

        SteuerMarkierung markierung = daten.service.anlegen(DOKUMENT, daten.manuell("P_A", 2026), "inhaber");

        assertThat(markierung.status()).isEqualTo(SteuerMarkierungStatus.VORGESCHLAGEN);
        assertThat(markierung.betrag()).isEqualByComparingTo("12.34");
        assertThat(daten.repository.history).containsExactly(markierung);
    }

    @Test
    @Tag("req-2.6")
    void internerKiEingangLegtNurVorschlaegeImEingangskorbOderArchivAn() {
        SteuerMarkierungenTestDaten daten = new SteuerMarkierungenTestDaten();
        SteuerMarkierungen.Angaben kiVorschlag = new SteuerMarkierungen.Angaben(2026, "P_A",
                new BigDecimal("12.34"), "CHF", SteuerBetragQuelle.KI_VORSCHLAG, false, null);
        daten.dokument = new SteuerDokumente.Stand(DOKUMENT, "EINGANGSKORB", LocalDate.of(2026, 6, 4), null, false);

        SteuerMarkierung eingangskorb = daten.service.vorschlagen(DOKUMENT, kiVorschlag, "ki-erfassung");
        daten.dokument = new SteuerDokumente.Stand(DOKUMENT, "ARCHIVIERT", LocalDate.of(2026, 6, 4), null, true);
        SteuerMarkierung nachlauf = daten.service.vorschlagen(DOKUMENT, kiVorschlag, "ki-nachlauf");

        assertThat(eingangskorb.status()).isEqualTo(SteuerMarkierungStatus.VORGESCHLAGEN);
        assertThat(nachlauf.status()).isEqualTo(SteuerMarkierungStatus.VORGESCHLAGEN);
        assertThat(nachlauf.betragQuelle()).isEqualTo(SteuerBetragQuelle.KI_VORSCHLAG);
        assertThat(daten.repository.history).containsExactly(eingangskorb, nachlauf);
    }

    @Test
    @Tag("req-18.14")
    void verwirftNurUnbestaetigteKiMarkierungenUndBehaeltMenschlicheUndBestaetigte() {
        SteuerMarkierungenTestDaten daten = new SteuerMarkierungenTestDaten();
        SteuerMarkierungen.Angaben kiVorschlag = new SteuerMarkierungen.Angaben(2026, "P_A",
                new BigDecimal("12.34"), "CHF", SteuerBetragQuelle.KI_VORSCHLAG, false, null);
        daten.dokument = new SteuerDokumente.Stand(DOKUMENT, "EINGANGSKORB", LocalDate.of(2026, 6, 4), null, false);
        SteuerMarkierung offen = daten.service.vorschlagen(DOKUMENT, kiVorschlag, "KI");
        SteuerMarkierung vomMenschenGeaendert = daten.service.vorschlagen(DOKUMENT, kiVorschlag, "KI");
        daten.repository.versionAnhaengen(vomMenschenGeaendert.gemeinsameFelderAendern(2025, PRIVAT,
                "Jahr korrigiert", "inhaber", java.time.Instant.now()), 1);
        SteuerMarkierung bestaetigt = daten.service.vorschlagen(DOKUMENT, kiVorschlag, "KI");
        daten.repository.versionAnhaengen(bestaetigt.statusSetzen(SteuerMarkierungStatus.BESTAETIGT, "KI",
                java.time.Instant.now()), 1);
        SteuerMarkierung manuell = daten.service.anlegen(DOKUMENT, daten.manuell("P_A", 2026), "inhaber");

        int verworfen = daten.service.kiVorschlaegeVerwerfen(DOKUMENT, "KI");

        assertThat(verworfen).isEqualTo(1);
        assertThat(daten.repository.aktuell.get(offen.id())).satisfies(m -> {
            assertThat(m.status()).isEqualTo(SteuerMarkierungStatus.ABGELEHNT);
            assertThat(m.statusVorher()).isEqualTo(SteuerMarkierungStatus.VORGESCHLAGEN);
            assertThat(m.version()).isEqualTo(2);
        });
        assertThat(daten.repository.aktuell.get(vomMenschenGeaendert.id()).status())
                .isEqualTo(SteuerMarkierungStatus.VORGESCHLAGEN);
        assertThat(daten.repository.aktuell.get(bestaetigt.id()).status())
                .isEqualTo(SteuerMarkierungStatus.BESTAETIGT);
        assertThat(daten.repository.aktuell.get(manuell.id())).isEqualTo(manuell);
        assertThat(daten.service.kiVorschlaegeVerwerfen(DOKUMENT, "KI")).isZero();
    }

    @Test
    @Tag("req-2.6")
    void korrigiertUnvollstaendigenVorschlagImEingangskorbAlsManuellenVorschlag() {
        SteuerMarkierungenTestDaten daten = new SteuerMarkierungenTestDaten();
        daten.dokument = new SteuerDokumente.Stand(DOKUMENT, "EINGANGSKORB", null, null, false);
        SteuerMarkierungen.Angaben korrektur = new SteuerMarkierungen.Angaben(2026, "P_A",
                new BigDecimal("12.34"), "CHF", SteuerBetragQuelle.MANUELL, false,
                "Unvollstaendiger KI-Vorschlag korrigiert");

        SteuerMarkierung markierung = daten.service.anlegen(DOKUMENT, korrektur, "inhaber");

        assertThat(markierung.status()).isEqualTo(SteuerMarkierungStatus.VORGESCHLAGEN);
        assertThat(markierung.betragQuelle()).isEqualTo(SteuerBetragQuelle.MANUELL);
        assertThat(markierung.steuerjahr()).isEqualTo(2026);
        assertThat(daten.repository.history).containsExactly(markierung);
    }

    @Test
    void bestaetigtVorschlaegeMitSteuerjahrAbweichendVomDokumentjahr() {
        SteuerMarkierungenTestDaten daten = new SteuerMarkierungenTestDaten();
        daten.dokument = new SteuerDokumente.Stand(DOKUMENT, "ARCHIVIERT", LocalDate.of(2025, 6, 4), null, true);
        SteuerMarkierungen.Angaben angaben = new SteuerMarkierungen.Angaben(2026, "P_A",
                new BigDecimal("12.34"), "CHF", SteuerBetragQuelle.KI_VORSCHLAG, false, null);

        SteuerMarkierung privat = daten.service.vorschlagen(DOKUMENT, angaben, "KI");
        assertThat(daten.service.bestaetigen(DOKUMENT, privat.id(), 1, "inhaber").status())
                .isEqualTo(SteuerMarkierungStatus.BESTAETIGT);

        SteuerMarkierungenTestDaten firmaDaten = new SteuerMarkierungenTestDaten();
        firmaDaten.kategorien.put("F_A", FIRMA);
        firmaDaten.dokument = new SteuerDokumente.Stand(DOKUMENT, "ARCHIVIERT",
                LocalDate.of(2025, 12, 31), 2025, true);
        SteuerMarkierungen.Angaben firmenAngaben = new SteuerMarkierungen.Angaben(2026, "F_A",
                new BigDecimal("12.34"), "CHF", SteuerBetragQuelle.KI_VORSCHLAG, false, null);

        SteuerMarkierung firma = firmaDaten.service.vorschlagen(DOKUMENT, firmenAngaben, "KI");
        assertThat(firmaDaten.service.bestaetigen(DOKUMENT, firma.id(), 1, "inhaber").status())
                .isEqualTo(SteuerMarkierungStatus.BESTAETIGT);
    }

    @Test
    void bestaetigungErfordertDokumentbestaetigungAuchBeiLaufenderOderGescheiterterArchivierung() {
        for (String status : List.of("ARCHIVIERUNG", "ARCHIVIERUNG_FEHLER", "ARCHIVIERT")) {
            SteuerMarkierungenTestDaten daten = new SteuerMarkierungenTestDaten();
            daten.dokument = new SteuerDokumente.Stand(DOKUMENT, "EINGANGSKORB",
                    LocalDate.of(2026, 6, 4), null, false);
            SteuerMarkierungen.Angaben angaben = new SteuerMarkierungen.Angaben(2026, "P_A",
                    new BigDecimal("12.34"), "CHF", SteuerBetragQuelle.KI_VORSCHLAG, false, null);
            SteuerMarkierung vorschlag = daten.service.vorschlagen(DOKUMENT, angaben, "KI");
            daten.dokument = new SteuerDokumente.Stand(DOKUMENT, status, LocalDate.of(2026, 6, 4), null, false);

            assertThatThrownBy(() -> daten.service.bestaetigen(DOKUMENT, vorschlag.id(), 1, "inhaber"))
                    .isInstanceOfSatisfying(FachFehler.class,
                            fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.STATUS_KONFLIKT));
            assertThat(daten.repository.history).containsExactly(vorschlag);

            daten.dokument = new SteuerDokumente.Stand(DOKUMENT, status, LocalDate.of(2026, 6, 4), null, true);
            SteuerMarkierung bestaetigt = daten.service.bestaetigen(DOKUMENT, vorschlag.id(), 1, "inhaber");
            assertThat(bestaetigt.status()).isEqualTo(SteuerMarkierungStatus.BESTAETIGT);
            assertThat(bestaetigt.zaehltAlsBestaetigt("ARCHIVIERT".equals(status)))
                    .isEqualTo("ARCHIVIERT".equals(status));
        }
    }

    @Test
    void KiQuelleKannNichtUeberDenManuellenRestSchreibwegEingereichtWerden() {
        SteuerMarkierungenTestDaten daten = new SteuerMarkierungenTestDaten();
        SteuerMarkierungen.Angaben kiVorschlag = new SteuerMarkierungen.Angaben(2026, "P_A",
                new BigDecimal("12.34"), "CHF", SteuerBetragQuelle.KI_VORSCHLAG, false, null);

        assertThatThrownBy(() -> daten.service.anlegen(DOKUMENT, kiVorschlag, "inhaber"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.ANFRAGE_UNGUELTIG));
        assertThat(daten.repository.history).isEmpty();
    }

    @Test
    @Tag("req-3.5")
    @Tag("req-3.8")
    void aendernBestaetigterWerteSetztVorschlagsstatusUndSchreibtVorherigenStatus() {
        SteuerMarkierungenTestDaten daten = new SteuerMarkierungenTestDaten();
        SteuerMarkierung angelegt = daten.service.anlegen(DOKUMENT, daten.dokumentBetrag("P_A", 2026), "inhaber");
        SteuerMarkierung bestaetigt = daten.service.bestaetigen(DOKUMENT, angelegt.id(), 1, "inhaber");

        SteuerMarkierung geaendert = daten.service.aendern(DOKUMENT, angelegt.id(), 2,
                daten.manuell("P_A", 2026), "inhaber");

        assertThat(geaendert.status()).isEqualTo(SteuerMarkierungStatus.VORGESCHLAGEN);
        assertThat(geaendert.statusVorher()).isEqualTo(SteuerMarkierungStatus.BESTAETIGT);
        assertThat(geaendert.version()).isEqualTo(3);
        assertThat(bestaetigt.status()).isEqualTo(SteuerMarkierungStatus.BESTAETIGT);
        assertThat(daten.repository.history).hasSize(3);
    }

    @Test
    @Tag("req-3.4")
    void jedeManuelleKorrekturErfordertEineBegruendung() {
        SteuerMarkierungenTestDaten daten = new SteuerMarkierungenTestDaten();
        SteuerMarkierung markierung = daten.service.anlegen(DOKUMENT, daten.dokumentBetrag("P_A", 2026), "inhaber");
        var korrekturOhneBegruendung = new SteuerMarkierungen.Angaben(2026, "P_A", new BigDecimal("13.00"), "CHF",
                SteuerBetragQuelle.DOKUMENT, false, null);

        assertThatThrownBy(() -> daten.service.aendern(DOKUMENT, markierung.id(), 1, korrekturOhneBegruendung,
                "inhaber"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.PFLICHTFELD_FEHLT));
        assertThat(daten.repository.history).containsExactly(markierung);
    }

    @Test
    @Tag("req-3.6")
    void veralteteAenderungMeldetVersionskonfliktVorDemDokumentstatus() {
        SteuerMarkierungenTestDaten daten = new SteuerMarkierungenTestDaten();
        SteuerMarkierung markierung = daten.service.anlegen(DOKUMENT, daten.dokumentBetrag("P_A", 2026), "inhaber");
        daten.dokument = new SteuerDokumente.Stand(DOKUMENT, "EINGANGSKORB", LocalDate.of(2026, 1, 1), null, false);

        assertThatThrownBy(() -> daten.service.aendern(DOKUMENT, markierung.id(), 7,
                daten.manuell("P_A", 2026), "inhaber"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.VERSION_KONFLIKT));
        assertThat(daten.repository.history).containsExactly(markierung);
    }

    @Test
    @Tag("req-3.6")
    void veralteteVersionUndNichtArchivierteDokumenteAendernNichts() {
        SteuerMarkierungenTestDaten daten = new SteuerMarkierungenTestDaten();
        SteuerMarkierung markierung = daten.service.anlegen(DOKUMENT, daten.dokumentBetrag("P_A", 2026), "inhaber");

        assertThatThrownBy(() -> daten.service.bestaetigen(DOKUMENT, markierung.id(), 7, "inhaber"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.VERSION_KONFLIKT));
        daten.dokument = new SteuerDokumente.Stand(DOKUMENT, "EINGANGSKORB", LocalDate.of(2026, 1, 1), null, false);
        assertThatThrownBy(() -> daten.service.bestaetigen(DOKUMENT, markierung.id(), 1, "inhaber"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.STATUS_KONFLIKT));
        daten.dokument = new SteuerDokumente.Stand(DOKUMENT, "EINGANGSKORB", LocalDate.of(2026, 1, 1), null, true);
        assertThatThrownBy(() -> daten.service.bestaetigen(DOKUMENT, markierung.id(), 1, "inhaber"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.STATUS_KONFLIKT));
        assertThatThrownBy(() -> daten.service.ablehnen(DOKUMENT, markierung.id(), 1, "inhaber"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.STATUS_KONFLIKT));
        assertThat(daten.repository.history).hasSize(1);
    }

    @Test
    void vorschlagImEingangskorbAuchBeiInaktiverKategorieAusdruecklichAblehnen() {
        SteuerMarkierungenTestDaten daten = new SteuerMarkierungenTestDaten();
        daten.dokument = new SteuerDokumente.Stand(DOKUMENT, "EINGANGSKORB", LocalDate.of(2026, 1, 1), null, false);
        SteuerMarkierungen.Angaben angaben = new SteuerMarkierungen.Angaben(2026, "P_A",
                new BigDecimal("12.34"), "CHF", SteuerBetragQuelle.KI_VORSCHLAG, false, null);
        SteuerMarkierung vorschlag = daten.service.vorschlagen(DOKUMENT, angaben, "KI");
        daten.kategorien.remove("P_A");

        assertThatThrownBy(() -> daten.service.ablehnen(DOKUMENT, vorschlag.id(), 2, "inhaber"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.VERSION_KONFLIKT));
        SteuerMarkierung abgelehnt = daten.service.ablehnen(DOKUMENT, vorschlag.id(), 1, "inhaber");

        assertThat(abgelehnt.status()).isEqualTo(SteuerMarkierungStatus.ABGELEHNT);
        assertThat(abgelehnt.statusVorher()).isEqualTo(SteuerMarkierungStatus.VORGESCHLAGEN);
        assertThat(abgelehnt.zaehltAlsBestaetigt(false)).isFalse();
        assertThat(daten.repository.history).containsExactly(vorschlag, abgelehnt);
    }

    @Test
    @Tag("req-3.10")
    void erlaubtVerschiedeneSteuerjahreUnabhaengigVomBelegdatum() {
        SteuerMarkierungenTestDaten daten = new SteuerMarkierungenTestDaten();
        assertThat(daten.service.anlegen(DOKUMENT, daten.manuell("P_A", 2025), "inhaber").steuerjahr())
                .isEqualTo(2025);

        daten.kategorien.put("F_A", FIRMA);
        daten.dokument = new SteuerDokumente.Stand(DOKUMENT, "ARCHIVIERT", LocalDate.of(2025, 12, 31), 2026, true);
        SteuerMarkierung firma = daten.service.anlegen(DOKUMENT, daten.manuell("F_A", 2026), "inhaber");

        assertThat(firma.steuerjahr()).isEqualTo(2026);
        assertThat(firma.kategorie().bereich()).isEqualTo(SteuerBereich.FIRMA);
    }

    @Test
    void fehlenderSchalterOderDeaktivierteKategorieWerdenNichtAkzeptiert() {
        SteuerMarkierungenTestDaten daten = new SteuerMarkierungenTestDaten();
        daten.aktiv = false;
        assertThatThrownBy(() -> daten.service.anlegen(DOKUMENT, daten.manuell("P_A", 2026), "inhaber"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.NICHT_ERLAUBT));

        daten.aktiv = true;
        daten.kategorien.clear();
        assertThatThrownBy(() -> daten.service.anlegen(DOKUMENT, daten.manuell("P_A", 2026), "inhaber"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.KONFIGURATION_UNGUELTIG));
    }

    @Test
    @Tag("req-3.11")
    void dokumentquelleErfordertUebereinstimmendeFinanzdatenAuchBeiKorrekturen() {
        SteuerMarkierungenTestDaten daten = new SteuerMarkierungenTestDaten();
        SteuerMarkierung markierung = daten.service.anlegen(DOKUMENT, daten.dokumentBetrag("P_A", 2026), "inhaber");
        daten.dokument = new SteuerDokumente.Stand(DOKUMENT, "ARCHIVIERT", null, null);
        assertThatThrownBy(() -> daten.service.anlegen(DOKUMENT, daten.dokumentBetrag("P_A", 2025), "inhaber"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.ANFRAGE_UNGUELTIG));
        daten.dokument = new SteuerDokumente.Stand(DOKUMENT, "ARCHIVIERT", null, null,
                new BigDecimal("12.35"), "CHF");
        assertThatThrownBy(() -> daten.service.aendern(DOKUMENT, markierung.id(), 1,
                new SteuerMarkierungen.Angaben(2026, "P_A", new BigDecimal("12.34"), "CHF",
                        SteuerBetragQuelle.DOKUMENT, false, "Korrektur"), "inhaber"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.ANFRAGE_UNGUELTIG));
        daten.dokument = new SteuerDokumente.Stand(DOKUMENT, "ARCHIVIERT", null, null,
                new BigDecimal("12.34"), "EUR");
        assertThatThrownBy(() -> daten.service.anlegen(DOKUMENT, daten.dokumentBetrag("P_A", 2026), "inhaber"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.ANFRAGE_UNGUELTIG));
        assertThat(daten.repository.history).containsExactly(markierung);
    }

    @Test
    @Tag("req-3.7")
    void gemeinsameAenderungPrueftDokumentbetragErneut() {
        SteuerMarkierungenTestDaten daten = new SteuerMarkierungenTestDaten();
        SteuerMarkierung markierung = daten.service.anlegen(DOKUMENT, daten.dokumentBetrag("P_A", 2026), "inhaber");
        daten.dokument = new SteuerDokumente.Stand(DOKUMENT, "ARCHIVIERT", LocalDate.of(2026, 6, 4), null,
                new BigDecimal("12.35"), "CHF");

        assertThatThrownBy(() -> daten.service.gemeinsamAendern(DOKUMENT,
                List.of(new SteuerMarkierungen.VersionierteMarkierung(markierung.id(), markierung.version())),
                2025, null, "Jahreskorrektur", "inhaber"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.ANFRAGE_UNGUELTIG));
        assertThat(daten.repository.history).containsExactly(markierung);
    }

    @Test
    void mehrfachkorrekturVerlangtNeueBegruendungUndAblehnenBrauchtKeineAktiveKategorie() {
        SteuerMarkierungenTestDaten daten = new SteuerMarkierungenTestDaten();
        SteuerMarkierung markierung = daten.service.anlegen(DOKUMENT, daten.manuell("P_A", 2026), "inhaber");
        var auswahl = List.of(new SteuerMarkierungen.VersionierteMarkierung(markierung.id(), 1));
        assertThatThrownBy(() -> daten.service.gemeinsamAendern(DOKUMENT, auswahl, 2025, null, null, "inhaber"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.PFLICHTFELD_FEHLT));
        SteuerMarkierung geaendert = daten.service.gemeinsamAendern(DOKUMENT, auswahl, 2025, null,
                "Jahreskorrektur", "inhaber").getFirst();
        assertThat(geaendert.begruendung()).isEqualTo("Jahreskorrektur");
        daten.kategorien.clear();
        assertThatThrownBy(() -> daten.service.bestaetigen(DOKUMENT, markierung.id(), 2, "inhaber"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.KONFIGURATION_UNGUELTIG));
        assertThat(daten.service.ablehnen(DOKUMENT, markierung.id(), 2, "inhaber").status())
                .isEqualTo(SteuerMarkierungStatus.ABGELEHNT);
    }

    @Test
    void deaktivierteSteuerfunktionGibtAuchKeineMarkierungenOderHistorieFrei() {
        SteuerMarkierungenTestDaten daten = new SteuerMarkierungenTestDaten();
        SteuerMarkierung markierung = daten.service.anlegen(DOKUMENT, daten.manuell("P_A", 2026), "inhaber");
        daten.aktiv = false;

        assertThatThrownBy(() -> daten.service.fuerDokument(DOKUMENT))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.NICHT_ERLAUBT));
        assertThatThrownBy(() -> daten.service.aktuell(DOKUMENT, markierung.id()))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.NICHT_ERLAUBT));
        assertThatThrownBy(() -> daten.service.historie(DOKUMENT, markierung.id()))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.NICHT_ERLAUBT));
    }

    @Test
    @Tag("req-10.3")
    void logsEnthaltenKeineBetraegeBegruendungenOderKategorienamen() {
        SteuerMarkierungenTestDaten daten = new SteuerMarkierungenTestDaten();
        String betrag = "987654321.09";
        String begruendung = "synthetische-Begruendung-42";
        String kategoriename = "synthetischer-Kategoriename-42";
        daten.kategorien.put("P_A", new SteuerKategorie("P_A", kategoriename, SteuerBereich.PRIVAT, "c1"));

        try (LogMitschnitt log = LogMitschnitt.starten()) {
            daten.service.anlegen(DOKUMENT, new SteuerMarkierungen.Angaben(2026, "P_A", new BigDecimal(betrag),
                    "CHF", SteuerBetragQuelle.MANUELL, false, begruendung), "inhaber");

            assertThat(log.volltext()).doesNotContain(betrag, begruendung, kategoriename);
        }
    }

    @Test
    @Tag("req-3.4")
    void fehlendeBegruendungWirdAlsPflichtfeldFehlerAbgelehnt() {
        SteuerMarkierungenTestDaten daten = new SteuerMarkierungenTestDaten();
        var ohneBegruendung = new SteuerMarkierungen.Angaben(2026, "P_A", new BigDecimal("12.34"), "CHF",
                SteuerBetragQuelle.MANUELL, false, null);

        assertThatThrownBy(() -> daten.service.anlegen(DOKUMENT, ohneBegruendung, "inhaber"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.PFLICHTFELD_FEHLT));
    }

    private static final class SteuerMarkierungenTestDaten {
        private final TestRepository repository = new TestRepository();
        private final Map<String, SteuerKategorie> kategorien = new HashMap<>(Map.of("P_A", PRIVAT));
        private boolean aktiv = true;
        private SteuerDokumente.Stand dokument =
                new SteuerDokumente.Stand(DOKUMENT, "ARCHIVIERT", LocalDate.of(2026, 6, 4), null,
                        new BigDecimal("12.34"), "CHF", true);
        private final SteuerMarkierungen service = new SteuerMarkierungen(
                (id, sperren) -> id.equals(DOKUMENT) ? Optional.of(dokument) : Optional.empty(),
                repository,
                new SteuerkategorienAbfrage() {
                    @Override
                    public boolean steuerfunktionAktiv() {
                        return aktiv;
                    }

                    @Override
                    public List<SteuerKategorie> aktiveKategorien() {
                        return List.copyOf(kategorien.values());
                    }

                    @Override
                    public Optional<SteuerKategorie> aktiveKategorie(String code) {
                        return Optional.ofNullable(kategorien.get(code));
                    }

                    @Override
                    public Optional<ch.urinet.archiv.dokumentart.domain.Vertraulichkeit> mindestVertraulichkeit(
                            String code) {
                        throw new UnsupportedOperationException();
                    }
                });

        private SteuerMarkierungen.Angaben manuell(String code, int jahr) {
            return new SteuerMarkierungen.Angaben(jahr, code, new BigDecimal("12.34"), "CHF",
                    SteuerBetragQuelle.MANUELL, false, "Manuell erfasst");
        }

        private SteuerMarkierungen.Angaben dokumentBetrag(String code, int jahr) {
            return new SteuerMarkierungen.Angaben(jahr, code, new BigDecimal("12.34"), "CHF",
                    SteuerBetragQuelle.DOKUMENT, false, null);
        }
    }

    private static final class TestRepository implements SteuerMarkierungRepository {
        private final Map<UUID, SteuerMarkierung> aktuell = new HashMap<>();
        private final List<SteuerMarkierung> history = new ArrayList<>();

        @Override
        public void anlegen(SteuerMarkierung markierung) {
            aktuell.put(markierung.id(), markierung);
            history.add(markierung);
        }

        @Override
        public List<SteuerMarkierung> fuerDokument(UUID dokumentId) {
            return aktuell.values().stream().filter(m -> m.dokumentId().equals(dokumentId)).toList();
        }

        @Override
        public Optional<SteuerMarkierung> aktuelle(UUID id, boolean sperren) {
            return Optional.ofNullable(aktuell.get(id));
        }

        @Override
        public List<SteuerMarkierung> historie(UUID id) {
            return history.stream().filter(m -> m.id().equals(id)).toList();
        }

        @Override
        public boolean versionAnhaengen(SteuerMarkierung markierung, int erwarteteVersion) {
            SteuerMarkierung bisher = aktuell.get(markierung.id());
            if (bisher == null || bisher.version() != erwarteteVersion) {
                return false;
            }
            aktuell.put(markierung.id(), markierung);
            history.add(markierung);
            return true;
        }
    }
}
