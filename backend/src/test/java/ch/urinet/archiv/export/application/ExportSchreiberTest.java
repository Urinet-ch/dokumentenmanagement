package ch.urinet.archiv.export.application;

import ch.urinet.archiv.ablage.domain.Kopie;
import ch.urinet.archiv.ablage.domain.Pruefsumme;
import ch.urinet.archiv.export.domain.Belegliste;
import ch.urinet.archiv.export.domain.Pruefsummen;
import ch.urinet.archiv.export.domain.Geschaeftsjahr;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.MonthDay;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** {@link ExportSchreiber} ohne Quarkus: Inhalt, Seiten, Manifest-Fenster und Abbruch bei falscher Prüfsumme. */
class ExportSchreiberTest {

    private static final Geschaeftsjahr JAHR = new Geschaeftsjahr(2026, MonthDay.of(12, 31));
    private static final ExportVollstaendigkeit.Dateien BERICHT = new ExportVollstaendigkeit.Dateien(
            out -> out.write("bericht-json".getBytes(StandardCharsets.UTF_8)),
            out -> out.write("bericht-pdf".getBytes(StandardCharsets.UTF_8)));

    private final Map<String, byte[]> objekte = new LinkedHashMap<>();
    private final List<LocalDate[]> manifestAbfragen = new ArrayList<>();
    private final List<String> manifestAufloesungen = new ArrayList<>();

    private ExportBelege.Datei datei(String schluessel, String text) {
        byte[] inhalt = text.getBytes(StandardCharsets.UTF_8);
        objekte.put(schluessel, inhalt);
        return new ExportBelege.Datei(schluessel, "v1", Pruefsumme.von(inhalt), "pdf");
    }

    private ExportSchreiber.Quelle quelle() {
        return new ExportSchreiber.Quelle() {
            @Override
            public Kopie kopieren(String schluessel, String version, OutputStream ziel) {
                return kopie(schluessel, ziel);
            }

            @Override
            public Kopie kopierenManifest(String schluessel, String sha256, OutputStream ziel) {
                manifestAufloesungen.add(schluessel + ":" + sha256);
                return kopie(schluessel, ziel);
            }
        };
    }

    private Kopie kopie(String schluessel, OutputStream ziel) {
        byte[] inhalt = objekte.get(schluessel);
        try {
            ziel.write(inhalt);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return new Kopie(Pruefsumme.von(inhalt), inhalt.length);
    }

    private ExportBelege belege(List<ExportBelege.Beleg> alle, List<ExportBelege.Manifestdatei> manifeste) {
        return belege(alle, manifeste, Optional.empty());
    }

    private ExportBelege belege(List<ExportBelege.Beleg> alle, List<ExportBelege.Manifestdatei> manifeste,
                                Optional<Sichtregel> erwarteteSicht) {
        return new ExportBelege() {
            @Override
            public List<Beleg> seite(int geschaeftsjahr, Optional<UUID> nach, int anzahl) {
                assertThat(geschaeftsjahr).isEqualTo(2026);
                int ab = nach.map(id -> alle.indexOf(alle.stream().filter(b -> b.id().equals(id)).findFirst()
                        .orElseThrow()) + 1).orElse(0);
                return alle.subList(Math.min(ab, alle.size()), Math.min(ab + anzahl, alle.size()));
            }

            @Override
            public List<Manifestdatei> manifeste(LocalDate von, LocalDate bis) {
                manifestAbfragen.add(new LocalDate[]{von, bis});
                return manifeste;
            }

            @Override
            public List<Beleg> seite(int geschaeftsjahr, Optional<UUID> nach, int anzahl,
                                     Optional<Sichtregel> sicht) {
                assertThat(sicht).isEqualTo(erwarteteSicht);
                return seite(geschaeftsjahr, nach, anzahl);
            }
        };
    }

    private static Map<String, byte[]> entpacken(byte[] zip) throws IOException {
        Map<String, byte[]> inhalt = new LinkedHashMap<>();
        try (ZipInputStream ein = new ZipInputStream(new ByteArrayInputStream(zip), StandardCharsets.UTF_8)) {
            for (ZipEntry e = ein.getNextEntry(); e != null; e = ein.getNextEntry()) {
                inhalt.put(e.getName(), ein.readAllBytes());
            }
        }
        return inhalt;
    }

    @Test
    void schreibtBelegeSeitenweiseUndManifesteBisZurLetztenArchivierung() throws Exception {
        List<ExportBelege.Beleg> alle = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            UUID id = new UUID(0, i + 1);
            alle.add(new ExportBelege.Beleg(id, "QUITTUNG", LocalDate.of(2026, 1, i + 1),
                    Instant.parse("2026-01-01T08:00:00Z"),
                    i == 4 ? Instant.parse("2027-02-03T10:00:00Z") : Instant.parse("2026-02-01T10:00:00Z"),
                    "Partner", "Q" + i, "AUSGABE", new BigDecimal("1.00"), "CHF",
                    List.of(datei("archiv/2026/" + id + "/pdfa.pdf", "PDF " + i))));
        }
        byte[] json = "manifest".getBytes(StandardCharsets.UTF_8);
        objekte.put("manifest/2026-02-01.json", json);
        String manifestSchluessel = "manifest/2026-02-01.json";
        String manifestSha256 = Pruefsumme.von(json);
        var manifest = new ExportBelege.Manifestdatei(LocalDate.of(2026, 2, 1), "json", manifestSchluessel,
                "versions-id-der-quelle", manifestSha256);
        ByteArrayOutputStream aus = new ByteArrayOutputStream();

        ExportSchreiber.Ergebnis ergebnis = new ExportSchreiber(belege(alle, List.of(manifest)), quelle(), 2)
                .schreiben(JAHR, aus, BERICHT);

        // 4 Belege am 2026-02-01 mit Manifest, einer am 2027-02-03 ohne
        assertThat(ergebnis).isEqualTo(new ExportSchreiber.Ergebnis(5, 5, 1, 1));
        assertThat(manifestAufloesungen).containsExactly(manifestSchluessel + ":" + manifestSha256);
        Map<String, byte[]> zip = entpacken(aus.toByteArray());
        assertThat(zip.keySet()).hasSize(10).contains("belege/2026-01-01_QUITTUNG_Q0_Partner.pdf",
                "manifeste/2026-02-01.json", "belegliste.csv", "pruefsummen.sha256",
                "vollstaendigkeit.json", "vollstaendigkeit.pdf");
        assertThat(new String(zip.get("belege/2026-01-05_QUITTUNG_Q4_Partner.pdf"), StandardCharsets.UTF_8))
                .isEqualTo("PDF 4");
        assertThat(manifestAbfragen).singleElement().satisfies(f -> {
            assertThat(f[0]).isEqualTo(LocalDate.of(2026, 1, 1));
            // spät archivierter Beleg: Manifeste bis zu seinem Archivierungstag
            assertThat(f[1]).isEqualTo(LocalDate.of(2027, 2, 3));
        });
        String liste = new String(zip.get("belegliste.csv"), StandardCharsets.UTF_8);
        assertThat(liste.lines().count()).isEqualTo(6);
        String summen = new String(zip.get("pruefsummen.sha256"), StandardCharsets.US_ASCII);
        assertThat(summen.lines().toList()).hasSize(9)
                .contains(Pruefsumme.von(zip.get("belegliste.csv")) + "  belegliste.csv",
                        Pruefsumme.von(zip.get("vollstaendigkeit.json")) + "  vollstaendigkeit.json",
                        Pruefsumme.von(zip.get("vollstaendigkeit.pdf")) + "  vollstaendigkeit.pdf");
        pruefsummenPassen(zip);
    }

    @Test
    void leereAuswahlErzeugtEinVollstaendigesZipOhneBelege() throws Exception {
        ByteArrayOutputStream aus = new ByteArrayOutputStream();

        ExportSchreiber.Ergebnis ergebnis = new ExportSchreiber(belege(List.of(), List.of()), quelle(), 10)
                .schreiben(JAHR, aus, BERICHT);

        Map<String, byte[]> zip = entpacken(aus.toByteArray());
        assertThat(ergebnis).isEqualTo(new ExportSchreiber.Ergebnis(0, 0, 0, 0));
        assertThat(zip.keySet()).containsExactlyInAnyOrder("belegliste.csv", "vollstaendigkeit.json",
                "vollstaendigkeit.pdf", "pruefsummen.sha256");
        pruefsummenPassen(zip);
    }

    @Test
    void beleglistePruefsummenUndZipVerwendenDieselbenNamenBeiGrossKleinschreibung() throws Exception {
        UUID ersteId = UUID.fromString("11111111-0000-4000-8000-000000000001");
        UUID zweiteId = UUID.fromString("22222222-0000-4000-8000-000000000002");
        UUID grossId = UUID.fromString("33333333-0000-4000-8000-000000000003");
        List<ExportBelege.Beleg> alle = List.of(
                beleg(ersteId, "Partner", "erste.pdf", "erste"),
                beleg(zweiteId, "Partner", "zweite.pdf", "zweite"),
                beleg(grossId, "pArTnEr", "gross.pdf", "gross"));
        ByteArrayOutputStream aus = new ByteArrayOutputStream();

        new ExportSchreiber(belege(alle, List.of()), quelle(), 10).schreiben(JAHR, aus, BERICHT);

        Map<String, byte[]> zip = entpacken(aus.toByteArray());
        String basis = "belege/2026-03-14_QUITTUNG_Q1_Partner.pdf";
        String kurz = "belege/2026-03-14_QUITTUNG_Q1_Partner-22222222.pdf";
        String lang = "belege/2026-03-14_QUITTUNG_Q1_pArTnEr-33333333.pdf";
        assertThat(zip.get(basis)).containsExactly("erste".getBytes(StandardCharsets.UTF_8));
        assertThat(zip.get(kurz)).containsExactly("zweite".getBytes(StandardCharsets.UTF_8));
        assertThat(zip.get(lang)).containsExactly("gross".getBytes(StandardCharsets.UTF_8));
        assertThat(zip.keySet().stream().filter(pfad -> pfad.startsWith(ExportSchreiber.BELEGE))).hasSize(3);
        String belegliste = new String(zip.get(Belegliste.DATEINAME), StandardCharsets.UTF_8);
        assertThat(belegliste).contains(basis, kurz, lang);
        String pruefsummen = new String(zip.get(Pruefsummen.DATEINAME), StandardCharsets.US_ASCII);
        assertThat(pruefsummen).contains(basis, kurz, lang);
        pruefsummenPassen(zip);
    }

    @Test
    void einzelnesDokumentOhneDatumUndPartnerVerwendetEingangsdatumUndPlatzhalter() throws Exception {
        UUID id = UUID.fromString("44444444-0000-4000-8000-000000000004");
        var dokument = new ExportBelege.Beleg(id, "QUITTUNG", null, Instant.parse("2026-03-14T23:30:00Z"),
                Instant.parse("2026-03-15T00:00:00Z"), null, "Q1", "AUSGABE", new BigDecimal("1.00"), "CHF",
                List.of(datei("archiv/2026/" + id + "/pdfa.pdf", "einzelnes Dokument")));
        ByteArrayOutputStream aus = new ByteArrayOutputStream();

        ExportSchreiber.Ergebnis ergebnis = new ExportSchreiber(belege(List.of(dokument), List.of()), quelle(), 10)
                .schreiben(JAHR, aus, BERICHT);

        Map<String, byte[]> zip = entpacken(aus.toByteArray());
        assertThat(ergebnis.belege()).isEqualTo(1);
        assertThat(zip).containsKey("belege/2026-03-15_QUITTUNG_Q1_ohne-partner.pdf");
        assertThat(new String(zip.get("belegliste.csv"), StandardCharsets.UTF_8)).contains(id.toString());
        pruefsummenPassen(zip);
    }

    @Test
    void archivierteVersionBleibtTrotzAenderungWaehrendDesExportsFest() throws Exception {
        UUID id = UUID.fromString("55555555-0000-4000-8000-000000000005");
        String schluessel = "archiv/2026/" + id + "/pdfa.pdf";
        byte[] alteVersion = "Version vor der Aenderung".getBytes(StandardCharsets.UTF_8);
        byte[] neueVersion = "Neue Version".getBytes(StandardCharsets.UTF_8);
        objekte.put(schluessel, alteVersion);
        var datei = new ExportBelege.Datei(schluessel, "version-alt", Pruefsumme.von(alteVersion), "pdf");
        var dokument = new ExportBelege.Beleg(id, "QUITTUNG", LocalDate.of(2026, 3, 14),
                Instant.parse("2026-03-14T10:00:00Z"), Instant.parse("2026-03-14T11:00:00Z"), "Partner", "Q1",
                "AUSGABE", new BigDecimal("1.00"), "CHF", List.of(datei));
        Map<String, byte[]> versionen = Map.of("version-alt", alteVersion, "version-neu", neueVersion);
        String[] aktuelleVersion = {"version-alt"};
        ExportSchreiber.Quelle versionierteQuelle = (key, version, ziel) -> {
            aktuelleVersion[0] = "version-neu";
            assertThat(key).isEqualTo(schluessel);
            assertThat(version).isEqualTo("version-alt");
            byte[] inhalt = versionen.get(version);
            try {
                ziel.write(inhalt);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            return new Kopie(Pruefsumme.von(inhalt), inhalt.length);
        };
        ByteArrayOutputStream aus = new ByteArrayOutputStream();

        new ExportSchreiber(belege(List.of(dokument), List.of()), versionierteQuelle, 10)
                .schreiben(JAHR, aus, BERICHT);

        Map<String, byte[]> zip = entpacken(aus.toByteArray());
        assertThat(aktuelleVersion[0]).isEqualTo("version-neu");
        assertThat(zip.get("belege/2026-03-14_QUITTUNG_Q1_Partner.pdf")).isEqualTo(alteVersion);
        pruefsummenPassen(zip);
    }

    /** Vor Beginn des Geschäftsjahres archiviert (GJ aus dem Belegdatum): Manifeste ab dem Archivierungstag. */
    @Test
    void manifesteAbDerFruehestenArchivierung() throws Exception {
        UUID id = new UUID(0, 11);
        var beleg = new ExportBelege.Beleg(id, "AUSGANGSRECHNUNG", LocalDate.of(2026, 1, 5),
                Instant.parse("2025-12-20T08:00:00Z"), Instant.parse("2025-12-20T09:00:00Z"), null, null, null, null,
                null, List.of(datei("archiv/2025/" + id + "/pdfa.pdf", "frueh")));

        ExportSchreiber.Ergebnis ergebnis = new ExportSchreiber(belege(List.of(beleg), List.of()), quelle(), 10)
                .schreiben(JAHR, OutputStream.nullOutputStream(), BERICHT);

        assertThat(manifestAbfragen).singleElement().satisfies(f -> {
            assertThat(f[0]).isEqualTo(LocalDate.of(2025, 12, 20));
            assertThat(f[1]).isEqualTo(LocalDate.of(2026, 12, 31));
        });
        assertThat(ergebnis.ohneManifest()).isEqualTo(1);
    }

    @Test
    void gefilterterPrivatTreuhanderExportEnthaeltKeineTagesmanifeste() throws Exception {
        UUID id = new UUID(0, 12);
        var beleg = new ExportBelege.Beleg(id, "QUITTUNG", LocalDate.of(2026, 1, 5),
                Instant.parse("2026-01-05T08:00:00Z"), Instant.parse("2026-01-05T09:00:00Z"), null, null, null, null,
                null, List.of(datei("archiv/2026/" + id + "/pdfa.pdf", "sichtbarer Beleg")));
        byte[] manifest = "Manifest mit nicht sichtbaren Dokumenten".getBytes(StandardCharsets.UTF_8);
        objekte.put("manifest/2026-01-05.json", manifest);
        var manifestdatei = new ExportBelege.Manifestdatei(LocalDate.of(2026, 1, 5), "json",
                "manifest/2026-01-05.json", "manifest-version", Pruefsumme.von(manifest));
        Optional<Sichtregel> sicht = Optional.of(Sichtregel.fuer(new Benutzer("synthetischer-treuhaender",
                Rolle.TREUHAENDER)));
        ByteArrayOutputStream aus = new ByteArrayOutputStream();

        ExportSchreiber.Ergebnis ergebnis = new ExportSchreiber(belege(List.of(beleg), List.of(manifestdatei), sicht),
                quelle(), 10, sicht).schreiben(JAHR, aus, BERICHT);

        assertThat(ergebnis).isEqualTo(new ExportSchreiber.Ergebnis(1, 1, 0, 0));
        assertThat(manifestAbfragen).isEmpty();
        assertThat(manifestAufloesungen).isEmpty();
        Map<String, byte[]> zip = entpacken(aus.toByteArray());
        assertThat(zip.keySet()).noneMatch(pfad -> pfad.startsWith(ExportSchreiber.MANIFESTE));
        assertThat(new String(zip.get(Pruefsummen.DATEINAME), StandardCharsets.US_ASCII))
                .doesNotContain("manifeste/", manifestdatei.sha256());
    }

    @Test
    void falschePruefsummeBrichtAb() {
        UUID id = new UUID(0, 9);
        ExportBelege.Datei falsch = new ExportBelege.Datei("archiv/2026/" + id + "/pdfa.pdf", "v1", "0".repeat(64),
                "pdf");
        objekte.put(falsch.schluessel(), "anders".getBytes(StandardCharsets.UTF_8));
        var beleg = new ExportBelege.Beleg(id, "QUITTUNG", null, Instant.parse("2026-05-01T08:00:00Z"), null, null,
                null, null, null, null, List.of(falsch));
        assertThatThrownBy(() -> new ExportSchreiber(belege(List.of(beleg), List.of()), quelle(), 10)
                .schreiben(JAHR, OutputStream.nullOutputStream(), BERICHT))
                .isInstanceOf(ExportSchreiber.PruefsummeWeichtAb.class).hasMessageContaining(id.toString())
                .hasMessageNotContaining("anders");
    }

    @Test
    void seitengroesseNullWirdAbgelehnt() {
        assertThatThrownBy(() -> new ExportSchreiber(belege(List.of(), List.of()), quelle(), 0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Seitengrösse");
    }

    @Test
    void fehlerBeimBerichtBrichtDenExportAb() {
        var fehler = new ExportVollstaendigkeit.Dateien(out -> {
            throw new IOException("synthetischer Fehler");
        }, out -> out.write(1));
        assertThatThrownBy(() -> new ExportSchreiber(belege(List.of(), List.of()), quelle(), 10)
                .schreiben(JAHR, OutputStream.nullOutputStream(), fehler))
                .isInstanceOf(IOException.class).hasMessage("synthetischer Fehler");
    }

    @Test
    void ohneBelegdatumDasEingangsdatumUndMehrereOriginale() throws Exception {
        UUID id = new UUID(0, 7);
        var beleg = new ExportBelege.Beleg(id, "LIEFERANTENBELEG", null, Instant.parse("2026-12-31T23:30:00Z"),
                Instant.parse("2027-01-01T08:00:00Z"), "Lieferant", null, null, null, null,
                List.of(datei("archiv/2026/" + id + "/1-original.pdf", "eins"),
                        datei("archiv/2026/" + id + "/2-original.pdf", "zwei")));
        ByteArrayOutputStream aus = new ByteArrayOutputStream();

        new ExportSchreiber(belege(List.of(beleg), List.of()), quelle(), 10).schreiben(JAHR, aus, BERICHT);

        // 23:30 UTC am 31.12. ist in Zürich schon der 1.1.
        assertThat(entpacken(aus.toByteArray()).keySet()).contains(
                "belege/2027-01-01_LIEFERANTENBELEG_" + id + "_Lieferant-1.pdf",
                "belege/2027-01-01_LIEFERANTENBELEG_" + id + "_Lieferant-2.pdf");
    }

    @Test
    void exportiertFassungenAlsBeilagenAberFuehrtNurDieHauptfassungInDerBelegliste() throws Exception {
        UUID hauptId = new UUID(0, 20);
        UUID fassungId = new UUID(0, 21);
        UUID anhangId = new UUID(0, 22);
        var haupt = new ExportBelege.Beleg(hauptId, "AUSGANGSRECHNUNG", LocalDate.of(2026, 2, 1),
                Instant.parse("2026-02-01T08:00:00Z"), Instant.parse("2026-02-01T09:00:00Z"), "Synthetischer Partner",
                "2076-001", "EINNAHME", new BigDecimal("100.00"), "CHF",
                List.of(datei("archiv/2026/" + hauptId + "/pdfa.pdf", "Hauptfassung")),
                List.of(new ExportBelege.Beilage(fassungId, Instant.parse("2027-01-02T09:00:00Z"),
                                List.of(datei("archiv/2026/" + fassungId + "/pdfa.pdf", "Fassung"))),
                        new ExportBelege.Beilage(anhangId, Instant.parse("2027-02-03T09:00:00Z"),
                                List.of(datei("archiv/2026/" + anhangId + "/pdfa.pdf", "Anhang")))));
        ByteArrayOutputStream aus = new ByteArrayOutputStream();

        ExportSchreiber.Ergebnis ergebnis = new ExportSchreiber(belege(List.of(haupt), List.of()), quelle(), 10)
                .schreiben(JAHR, aus, BERICHT);

        assertThat(ergebnis).isEqualTo(new ExportSchreiber.Ergebnis(1, 3, 0, 3));
        Map<String, byte[]> zip = entpacken(aus.toByteArray());
        assertThat(zip.keySet()).contains("belege/2026-02-01_AUSGANGSRECHNUNG_2076-001_Synthetischer-Partner.pdf",
                "beilagen/" + hauptId + "/" + fassungId + ".pdf",
                "beilagen/" + hauptId + "/" + anhangId + ".pdf");
        assertThat(zip.keySet().stream().filter(p -> p.startsWith(ExportSchreiber.BELEGE))).hasSize(1);
        assertThat(new String(zip.get("belegliste.csv"), StandardCharsets.UTF_8).lines().toList()).hasSize(2);
        assertThat(new String(zip.get("pruefsummen.sha256"), StandardCharsets.US_ASCII).lines().toList()).hasSize(6);
        assertThat(manifestAbfragen).singleElement().satisfies(f -> {
            assertThat(f[0]).isEqualTo(LocalDate.of(2026, 1, 1));
            assertThat(f[1]).isEqualTo(LocalDate.of(2027, 2, 3));
        });
    }

    @Test
    void exportiertArchivierteNebenfassungOhneSichtbareHauptfassungAlsBeilage() throws Exception {
        UUID id = new UUID(0, 23);
        var nebenfassung = new ExportBelege.Beleg(id, "QUITTUNG", LocalDate.of(2026, 2, 1),
                Instant.parse("2026-02-01T08:00:00Z"), Instant.parse("2026-02-01T09:00:00Z"), null,
                null, null, null, null, List.of(datei("archiv/2026/" + id + "/pdfa.pdf", "Fassung")),
                List.of(), false, null);
        ByteArrayOutputStream aus = new ByteArrayOutputStream();

        ExportSchreiber.Ergebnis ergebnis = new ExportSchreiber(belege(List.of(nebenfassung), List.of()), quelle(), 1)
                .schreiben(JAHR, aus, BERICHT);

        assertThat(ergebnis).isEqualTo(new ExportSchreiber.Ergebnis(0, 1, 0, 1));
        Map<String, byte[]> zip = entpacken(aus.toByteArray());
        assertThat(zip).containsKey("beilagen/zuordnung-offen/" + id + ".pdf");
        assertThat(new String(zip.get("belegliste.csv"), StandardCharsets.UTF_8)).doesNotContain(id.toString());
    }

    @Test
    void sichtbareBeilageNenntKeineNichtSichtbareHauptfassung() throws Exception {
        UUID hauptId = new UUID(0, 24);
        UUID beilageId = new UUID(0, 25);
        var beilage = new ExportBelege.Beleg(beilageId, "QUITTUNG", LocalDate.of(2026, 2, 1),
                Instant.parse("2026-02-01T08:00:00Z"), Instant.parse("2026-02-01T09:00:00Z"), null,
                null, null, null, null, List.of(datei("archiv/2026/" + beilageId + "/pdfa.pdf", "sichtbare Beilage")),
                List.of(), false, null);
        Optional<Sichtregel> sicht = Optional.of(Sichtregel.fuer(
                new Benutzer("synthetischer-treuhaender", Rolle.TREUHAENDER)));
        ByteArrayOutputStream aus = new ByteArrayOutputStream();

        ExportSchreiber.Ergebnis ergebnis = new ExportSchreiber(belege(List.of(beilage), List.of(), sicht),
                quelle(), 10, sicht).schreiben(JAHR, aus, BERICHT);

        assertThat(ergebnis).isEqualTo(new ExportSchreiber.Ergebnis(0, 1, 0, 0));
        Map<String, byte[]> zip = entpacken(aus.toByteArray());
        assertThat(zip).containsKey("beilagen/zuordnung-offen/" + beilageId + ".pdf")
                .doesNotContainKey("beilagen/" + hauptId + "/" + beilageId + ".pdf");
        assertThat(zip.keySet()).noneMatch(pfad -> pfad.contains(hauptId.toString()));
        assertThat(new String(zip.get("belegliste.csv"), StandardCharsets.UTF_8))
                .doesNotContain(hauptId.toString(), beilageId.toString());
        assertThat(new String(zip.get(Pruefsummen.DATEINAME), StandardCharsets.US_ASCII))
                .doesNotContain(hauptId.toString());
    }

    @Test
    void unterbrechungBrichtZwischenDateienAb() {
        UUID id = new UUID(0, 3);
        var beleg = new ExportBelege.Beleg(id, "QUITTUNG", LocalDate.of(2026, 3, 3), Instant.now(), Instant.now(),
                null, null, null, null, null, List.of(datei("archiv/2026/" + id + "/pdfa.pdf", "x")));
        Thread.currentThread().interrupt();
        try {
            assertThatThrownBy(() -> new ExportSchreiber(belege(List.of(beleg), List.of()), quelle(), 10)
                    .schreiben(JAHR, OutputStream.nullOutputStream(), BERICHT)).isInstanceOf(InterruptedException.class);
        } finally {
            Thread.interrupted();
        }
    }

    private ExportBelege.Beleg beleg(UUID id, String partner, String schluessel, String inhalt) {
        return new ExportBelege.Beleg(id, "QUITTUNG", LocalDate.of(2026, 3, 14),
                Instant.parse("2026-03-14T10:00:00Z"), Instant.parse("2026-03-14T11:00:00Z"), partner, "Q1",
                "AUSGABE", new BigDecimal("1.00"), "CHF",
                List.of(datei("archiv/2026/" + id + "/" + schluessel, inhalt)));
    }

    private static void pruefsummenPassen(Map<String, byte[]> zip) {
        List<String> zeilen = new String(zip.get(Pruefsummen.DATEINAME), StandardCharsets.US_ASCII)
                .lines().toList();
        assertThat(zeilen).hasSize(zip.size() - 1);
        List<String> dateinamen = new ArrayList<>();
        for (String zeile : zeilen) {
            String[] teile = zeile.split("  ", 2);
            assertThat(teile).hasSize(2);
            assertThat(zip).containsKey(teile[1]);
            assertThat(Pruefsumme.von(zip.get(teile[1]))).isEqualTo(teile[0]);
            dateinamen.add(teile[1]);
        }
        assertThat(dateinamen).doesNotHaveDuplicates()
                .containsExactlyInAnyOrderElementsOf(zip.keySet().stream()
                        .filter(name -> !Pruefsummen.DATEINAME.equals(name)).toList());
    }
}
