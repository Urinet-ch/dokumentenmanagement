package ch.urinet.archiv.dokument.adapter.out.persistence;

import ch.urinet.archiv.ablage.domain.Ablageort;
import ch.urinet.archiv.ablage.domain.DateiSchluessel;
import ch.urinet.archiv.dokument.Testdokumente;
import ch.urinet.archiv.dokument.application.DokumentQrEmpfaengerPort;
import ch.urinet.archiv.dokument.application.DokumentQrEmpfaengerPort.Kandidat;
import ch.urinet.archiv.dokument.application.DokumentVerarbeitungPort.SwissQrCode;
import ch.urinet.archiv.dokument.application.DokumentVerarbeitungPort.SwissQrDaten;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

/** Review PR #1805, Soll 2: Auswahl und jsonb-Ergänzung der QR-Empfänger gegen PostgreSQL im Mandantenschema. */
@QuarkusTest
class PanacheDokumentQrEmpfaengerTest {

    private static final SwissQrDaten QR = new SwissQrDaten(true, null, 1, new SwissQrCode(
            "CH0000000000000000000", "NON", null, new BigDecimal("10.00"), "CHF", "Synthetische Zahlung"));

    @Inject
    Instance<AgroalDataSource> datenbank;
    @Inject
    MandantProvisionierung provisionierung;
    @Inject
    MandantKontext kontext;
    @Inject
    DokumentQrEmpfaengerPort port;

    private final List<UUID> urinet = new ArrayList<>();
    private final List<UUID> fremd = new ArrayList<>();
    private final List<Long> auftraege = new ArrayList<>();

    @AfterEach
    void aufraeumen() throws Exception {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement loeschen = verbindung.prepareStatement(
                     "delete from public.auftrag where id = any (?)")) {
            loeschen.setArray(1, verbindung.createArrayOf("bigint", auftraege.toArray()));
            loeschen.executeUpdate();
        }
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement loeschen = verbindung.prepareStatement(
                     "delete from m_urinet.klassifizierung_sperre where dokument_id = any (?)")) {
            loeschen.setArray(1, verbindung.createArrayOf("uuid", urinet.toArray()));
            loeschen.executeUpdate();
        }
        Testdokumente.loeschen(datenbank.get(), "urinet", urinet);
        Testdokumente.loeschen(datenbank.get(), "vhf-gsk", fremd);
    }

    @Test
    void ergaenztOhneBestehendeQrDaten() throws Exception {
        bereit();
        UUID id = einfuegen("urinet", "EINGANGSKORB", false, null, urinet);
        Kandidat kandidat = kandidat("urinet", id).orElseThrow();

        assertThat(imMandanten("urinet", () -> port.qrDatenErgaenzen(kandidat, QR))).isTrue();
        assertThat(text("urinet", id, "qr_daten #>> '{qrCode,zahlungsempfaenger}'")).isEqualTo("Synthetische Zahlung");
        assertThat(text("urinet", id, "qr_daten #>> '{qr,gueltig}'")).isEqualTo("true");
        assertThat(text("urinet", id, "version::text")).isEqualTo("1");
    }

    @Test
    void ergaenztBestehendeQrDatenUndBehaeltUebrigeSchluessel() throws Exception {
        bereit();
        UUID id = einfuegen("urinet", "EINGANGSKORB", false, """
                {"qr": {"gueltig": true, "anzahl": 1}, "qrCode": {"konto": "CH0000000000000000000"},
                 "zusatz": "bleibt"}""", urinet);
        Kandidat kandidat = kandidat("urinet", id).orElseThrow();

        assertThat(imMandanten("urinet", () -> port.qrDatenErgaenzen(kandidat, QR))).isTrue();
        assertThat(text("urinet", id, "qr_daten #>> '{qrCode,zahlungsempfaenger}'")).isEqualTo("Synthetische Zahlung");
        assertThat(text("urinet", id, "qr_daten ->> 'zusatz'")).isEqualTo("bleibt");
    }

    @Test
    void zweiterLaufErgaenztNichts() throws Exception {
        bereit();
        UUID id = einfuegen("urinet", "EINGANGSKORB", false, null, urinet);
        Kandidat kandidat = kandidat("urinet", id).orElseThrow();
        assertThat(imMandanten("urinet", () -> port.qrDatenErgaenzen(kandidat, QR))).isTrue();

        assertThat(kandidat("urinet", id)).isEmpty();
        assertThat(imMandanten("urinet", () -> port.qrDatenErgaenzen(kandidat, QR))).isFalse();
        assertThat(text("urinet", id, "version::text")).isEqualTo("1");
    }

    @Test
    void verworfeneUndPdfaFehltSindAusgeschlossen() throws Exception {
        bereit();
        UUID verworfen = einfuegen("urinet", "VERWORFEN", false, null, urinet);
        UUID ohnePdfa = einfuegen("urinet", "EINGANGSKORB", true, null, urinet);

        assertThat(kandidat("urinet", verworfen)).isEmpty();
        assertThat(kandidat("urinet", ohnePdfa)).isEmpty();
        assertThat(imMandanten("urinet", () -> port.qrDatenErgaenzen(kandidatFuer(verworfen, "v1"), QR))).isFalse();
    }

    @Test
    void waechterVerweigernAbweichendeVersionUndPruefsumme() throws Exception {
        bereit();
        UUID id = einfuegen("urinet", "EINGANGSKORB", false, null, urinet);
        Kandidat echt = kandidat("urinet", id).orElseThrow();
        Kandidat andereVersion = new Kandidat(id, echt.jahr(), echt.ort(), echt.s3Schluessel(), "v2", echt.sha256());
        Kandidat anderePruefsumme = new Kandidat(id, echt.jahr(), echt.ort(), echt.s3Schluessel(), echt.s3Version(),
                "f".repeat(64));
        Kandidat andererSchluessel = new Kandidat(id, echt.jahr(), echt.ort(),
                DateiSchluessel.pdfa(echt.jahr(), id).pfad(Ablageort.ARCHIV), echt.s3Version(), echt.sha256());

        assertThat(imMandanten("urinet", () -> port.qrDatenErgaenzen(andereVersion, QR))).isFalse();
        assertThat(imMandanten("urinet", () -> port.qrDatenErgaenzen(anderePruefsumme, QR))).isFalse();
        assertThat(imMandanten("urinet", () -> port.qrDatenErgaenzen(andererSchluessel, QR))).isFalse();
        assertThat(text("urinet", id, "qr_daten::text")).isNull();
    }

    @Test
    void offenerKiVorschlagSchliesstDasDokumentAus() throws Exception {
        bereit();
        UUID id = einfuegen("urinet", "EINGANGSKORB", false, null, urinet);
        Kandidat kandidat = kandidat("urinet", id).orElseThrow();
        auftrag("urinet", id);

        assertThat(kandidat("urinet", id)).isEmpty();
        assertThat(imMandanten("urinet", () -> port.qrDatenErgaenzen(kandidat, QR))).isFalse();
    }

    /** Review PR #1805, Soll 3: sonst scheitert das Zurückschreiben vom Mac an der Version (409). */
    @Test
    void offeneSperreSchliesstDasDokumentAusAbgelaufeneNicht() throws Exception {
        bereit();
        UUID gesperrt = einfuegen("urinet", "EINGANGSKORB", false, null, urinet);
        UUID abgelaufen = einfuegen("urinet", "EINGANGSKORB", false, null, urinet);
        Kandidat kandidat = kandidat("urinet", gesperrt).orElseThrow();
        sperre(gesperrt, "interval '10 minutes'");
        sperre(abgelaufen, "interval '-1 minute'");

        assertThat(kandidat("urinet", gesperrt)).isEmpty();
        assertThat(imMandanten("urinet", () -> port.qrDatenErgaenzen(kandidat, QR))).isFalse();
        assertThat(kandidat("urinet", abgelaufen)).isPresent();
    }

    /** Review PR #1805, Soll 2: Ein unbekannter Präfix bricht die Seite nicht ab, der Lauf zählt ihn als nicht lesbar. */
    @Test
    void unbekannterSchluesselpraefixLiefertKandidatOhneAblageort() throws Exception {
        bereit();
        UUID id = einfuegen("urinet", "EINGANGSKORB", false, null, urinet);
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement update = verbindung.prepareStatement(
                     "update m_urinet.dokument set s3_pdfa = 'fremd/' || id::text where id = ?")) {
            update.setObject(1, id);
            update.executeUpdate();
        }

        assertThat(kandidat("urinet", id)).hasValueSatisfying(k -> assertThat(k.ort()).isNull());
    }

    @Test
    void laeuftNurImSchemaDesMandanten() throws Exception {
        bereit();
        UUID fremdes = einfuegen("vhf-gsk", "EINGANGSKORB", false, null, fremd);
        Kandidat imFremdmandanten = kandidat("vhf-gsk", fremdes).orElseThrow();

        assertThat(kandidat("urinet", fremdes)).isEmpty();
        assertThat(imMandanten("urinet", () -> port.qrDatenErgaenzen(imFremdmandanten, QR))).isFalse();
        assertThat(text("vhf-gsk", fremdes, "qr_daten::text")).isNull();
        assertThat(imMandanten("vhf-gsk", () -> port.qrDatenErgaenzen(imFremdmandanten, QR))).isTrue();
    }

    private Optional<Kandidat> kandidat(String mandant, UUID id) throws Exception {
        return imMandanten(mandant, () -> {
            UUID nach = new UUID(0, 0);
            while (true) {
                List<Kandidat> seite = port.kandidaten(nach, 500);
                if (seite.isEmpty()) {
                    return Optional.<Kandidat>empty();
                }
                Optional<Kandidat> treffer = seite.stream().filter(k -> k.id().equals(id)).findFirst();
                if (treffer.isPresent()) {
                    return treffer;
                }
                nach = seite.getLast().id();
            }
        });
    }

    private static Kandidat kandidatFuer(UUID id, String version) {
        return new Kandidat(id, 2026, Ablageort.EINGANG, DateiSchluessel.pdfa(2026, id).pfad(Ablageort.EINGANG),
                version, "0".repeat(64));
    }

    private UUID einfuegen(String mandant, String status, boolean pdfaFehlt, String qrDaten, List<UUID> liste)
            throws Exception {
        UUID id = UUID.randomUUID();
        liste.add(id);
        Kandidat k = kandidatFuer(id, "v1");
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement einfuegen = verbindung.prepareStatement("insert into "
                     + new MandantCode(mandant).schema() + """
                     .dokument (id, titel, quelle, erstellt_von, status, eingang, s3_pdfa, s3_version_pdfa,
                         sha256_pdfa, pdfa_fehlt, qr_daten)
                     values (?, 'Synthetischer Beleg', 'UPLOAD', 'probe', ?, timestamptz '2026-06-01 12:00+02',
                         ?, ?, ?, ?, cast(? as jsonb))
                     """)) {
            einfuegen.setObject(1, id);
            einfuegen.setString(2, status);
            einfuegen.setString(3, k.s3Schluessel());
            einfuegen.setString(4, k.s3Version());
            einfuegen.setString(5, k.sha256());
            einfuegen.setBoolean(6, pdfaFehlt);
            einfuegen.setString(7, qrDaten);
            einfuegen.executeUpdate();
        }
        return id;
    }

    private void auftrag(String mandant, UUID dokument) throws Exception {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement einfuegen = verbindung.prepareStatement(
                     "insert into public.auftrag (mandant, typ, nutzlast) values (?, 'KI_VORSCHLAG', "
                             + "cast(? as jsonb)) returning id")) {
            einfuegen.setString(1, mandant);
            einfuegen.setString(2, "{\"dokumentId\":\"" + dokument + "\"}");
            try (ResultSet zeile = einfuegen.executeQuery()) {
                zeile.next();
                auftraege.add(zeile.getLong(1));
            }
        }
    }

    private void sperre(UUID dokument, String ablaufIn) throws Exception {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement einfuegen = verbindung.prepareStatement("""
                     insert into m_urinet.klassifizierung_sperre
                         (id, dokument_id, token_id, dokument_version, erstellt, ablauf, status)
                     values (?, ?, 'probe', 0, clock_timestamp() - interval '1 hour',
                         clock_timestamp() + """ + ablaufIn + ", 'OFFEN')")) {
            einfuegen.setObject(1, UUID.randomUUID());
            einfuegen.setObject(2, dokument);
            einfuegen.executeUpdate();
        }
    }

    private String text(String mandant, UUID id, String ausdruck) throws Exception {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement("select " + ausdruck + " from "
                     + new MandantCode(mandant).schema() + ".dokument where id = ?")) {
            abfrage.setObject(1, id);
            try (ResultSet zeile = abfrage.executeQuery()) {
                assertThat(zeile.next()).isTrue();
                return zeile.getString(1);
            }
        }
    }

    private void bereit() throws Exception {
        for (String code : List.of("urinet", "vhf-gsk")) {
            try (Connection verbindung = datenbank.get().getConnection();
                 PreparedStatement abfrage = verbindung.prepareStatement(
                         "select 1 from public.mandant where code = ?")) {
                abfrage.setString(1, code);
                try (ResultSet zeile = abfrage.executeQuery()) {
                    if (!zeile.next()) {
                        provisionierung.anlegen(code, null, null);
                    }
                }
            }
        }
    }

    private <T> T imMandanten(String code, Supplier<T> arbeit) throws Exception {
        try (var worker = Executors.newSingleThreadExecutor()) {
            return worker.submit(() -> kontext.mit(new MandantCode(code), arbeit)).get(90, TimeUnit.SECONDS);
        }
    }
}
