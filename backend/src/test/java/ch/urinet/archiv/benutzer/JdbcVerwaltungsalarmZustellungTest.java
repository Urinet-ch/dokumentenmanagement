package ch.urinet.archiv.benutzer;

import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.application.MandantRegister;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.application.ZugriffProtokoll;
import ch.urinet.archiv.sicherheit.adapter.in.start.ZugangStartTesthilfe;
import ch.urinet.archiv.sicherheit.application.ZugangEinstellungPort;
import ch.urinet.archiv.sicherheit.application.ZugangZustandCache;
import ch.urinet.archiv.verarbeitung.application.AbgleichAlarmQuelle;
import ch.urinet.archiv.verarbeitung.application.AlarmSpeicher;
import ch.urinet.archiv.verarbeitung.application.InhaberBenachrichtigung;
import ch.urinet.archiv.verarbeitung.domain.Befund;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@QuarkusTest
class JdbcVerwaltungsalarmZustellungTest {
    private static final MandantCode URINET = new MandantCode("urinet");
    private static final MandantCode VHF = new MandantCode("vhf-gsk");

    @Inject MandantProvisionierung provisionierung;
    @Inject AlarmSpeicher speicher;
    @Inject AbgleichAlarmQuelle quelle;
    @Inject AgroalDataSource datenquelle;
    @Inject ZugangEinstellungPort zugangEinstellungen;
    @Inject ZugangZustandCache zugangZustand;
    @Inject ZugriffProtokoll zugriffProtokoll;
    @Inject InhaberBenachrichtigung benachrichtigung;
    @Inject MandantRegister mandantRegister;

    @Test
    void verschwundenerBefundBleibtBisZurZustellungUndAbgelaufenerAnspruchIstErneuerbar() throws Exception {
        vorbereiten(URINET);
        Befund befund = new Befund(Befund.Quelle.ABGLEICH, UUID.randomUUID().toString(), "MEHRERE_ROLLEN");
        speicher.abgleichen(URINET, Befund.Quelle.ABGLEICH, List.of(befund));
        Instant alterAnspruch = speicher.beanspruchen(URINET, befund).orElseThrow();

        speicher.abgleichen(URINET, Befund.Quelle.ABGLEICH, List.of());
        assertThat(quelle.offene(URINET)).extracting(Befund::schluessel).contains(befund.schluessel());
        assertThat(speicher.beanspruchen(URINET, befund)).isEmpty();
        anspruchAblaufenLassen(befund);
        Instant neuerAnspruch = speicher.beanspruchen(URINET, befund).orElseThrow();
        speicher.freigeben(URINET, befund, alterAnspruch);
        assertThat(speicher.beanspruchen(URINET, befund)).isEmpty();
        assertThatThrownBy(() -> speicher.bestaetigen(URINET, befund, alterAnspruch))
                .isInstanceOf(IllegalStateException.class);
        speicher.bestaetigen(URINET, befund, neuerAnspruch);
        speicher.abgleichen(URINET, Befund.Quelle.ABGLEICH, List.of());
        assertThat(quelle.offene(URINET)).extracting(Befund::schluessel).doesNotContain(befund.schluessel());
    }

    @Test
    void konkurrierendeWorkerBeanspruchenJeMandantNurEinmal() throws Exception {
        vorbereiten(URINET);
        vorbereiten(VHF);
        Befund befund = new Befund(Befund.Quelle.VERWALTUNGSALARM, UUID.randomUUID().toString(),
                "INHABER_VERGEBEN");
        speicher.abgleichen(URINET, Befund.Quelle.VERWALTUNGSALARM, List.of(befund));
        speicher.abgleichen(VHF, Befund.Quelle.VERWALTUNGSALARM, List.of(befund));
        CountDownLatch start = new CountDownLatch(1);
        CompletableFuture<Optional<Instant>> eins = CompletableFuture.supplyAsync(() -> beanspruchen(start, befund));
        CompletableFuture<Optional<Instant>> zwei = CompletableFuture.supplyAsync(() -> beanspruchen(start, befund));
        start.countDown();
        List<Optional<Instant>> ansprueche = List.of(eins.get(30, TimeUnit.SECONDS), zwei.get(30, TimeUnit.SECONDS));
        assertThat(ansprueche)
                .filteredOn(Optional::isPresent).hasSize(1);
        assertThat(speicher.beanspruchen(VHF, befund)).isPresent();
        Instant anspruch = ansprueche.stream().flatMap(Optional::stream).findFirst().orElseThrow();
        speicher.bestaetigen(URINET, befund, anspruch);
        assertThat(quelle.offene(URINET)).extracting(Befund::schluessel).doesNotContain(befund.schluessel());
        assertThat(quelle.offene(VHF)).extracting(Befund::schluessel).contains(befund.schluessel());
    }

    @Test
    void zugangsaenderungIstJeVersionVorgemerktUndNachFehlversandWiederholbar() throws Exception {
        vorbereiten(URINET);
        String testVersion = UUID.randomUUID().toString();
        Befund ersteVersion = new Befund(Befund.Quelle.ZUGANG, "version-" + testVersion + "-31",
                Befund.ZUGANG_GEAENDERT);
        Befund zweiteVersion = new Befund(Befund.Quelle.ZUGANG, "version-" + testVersion + "-32",
                Befund.ZUGANG_GEAENDERT);
        speicher.vormerken(URINET, ersteVersion);
        speicher.vormerken(URINET, zweiteVersion);

        assertThat(quelle.offene(URINET)).extracting(Befund::schluessel)
                .contains(ersteVersion.schluessel(), zweiteVersion.schluessel());
        Instant ersteZustellung = speicher.beanspruchen(URINET, ersteVersion).orElseThrow();
        speicher.bestaetigen(URINET, ersteVersion, ersteZustellung);
        Instant fehlgeschlagenerVersand = speicher.beanspruchen(URINET, zweiteVersion).orElseThrow();
        speicher.freigeben(URINET, zweiteVersion, fehlgeschlagenerVersand);
        Instant wiederholung = speicher.beanspruchen(URINET, zweiteVersion).orElseThrow();
        speicher.bestaetigen(URINET, zweiteVersion, wiederholung);

        assertThat(quelle.offene(URINET)).extracting(Befund::schluessel)
                .doesNotContain(ersteVersion.schluessel(), zweiteVersion.schluessel());
    }

    @Test
    void jederAlarmtypKannNachAbbruchErneutVersandtUndJeMandantEinmalBestaetigtWerden() throws Exception {
        List<MandantCode> mandanten = List.of(URINET, VHF);
        for (MandantCode mandant : mandanten) {
            vorbereiten(mandant);
        }
        List<Befund> befunde = Arrays.stream(Befund.Quelle.values()).map(this::befund).toList();
        try {
            for (Befund befund : befunde) {
                for (MandantCode mandant : mandanten) {
                    speicher.vormerken(mandant, befund);
                    Instant alterAnspruch = speicher.beanspruchen(mandant, befund).orElseThrow();

                    anspruchAblaufenLassen(mandant, befund);
                    Instant neuerAnspruch = speicher.beanspruchen(mandant, befund).orElseThrow();
                    speicher.freigeben(mandant, befund, alterAnspruch);
                    assertThat(speicher.beanspruchen(mandant, befund)).isEmpty();

                    speicher.bestaetigen(mandant, befund, neuerAnspruch);
                    anspruchAblaufenLassen(mandant, befund);
                    assertThat(speicher.beanspruchen(mandant, befund)).isEmpty();
                }
            }
        } finally {
            for (MandantCode mandant : mandanten) {
                for (Befund befund : befunde) {
                    alarmEntfernen(mandant, befund);
                }
            }
        }
    }

    @Test
    void erledigenWaehrendDesVersandsLaesstDieBestaetigungZuUndLoestKeineZweiteMailAus() throws Exception {
        vorbereiten(URINET);
        Befund befund = new Befund(Befund.Quelle.ZUGANG, "alarm-" + UUID.randomUUID(), Befund.ZUGANG_NOTFALL);
        speicher.vormerken(URINET, befund);
        try {
            Instant anspruch = speicher.beanspruchen(URINET, befund).orElseThrow();
            speicher.abgleichen(URINET, Befund.Quelle.ZUGANG, List.of());
            assertThat(speicher.beanspruchen(URINET, befund)).as("Versand läuft noch").isEmpty();
            speicher.bestaetigen(URINET, befund, anspruch);
            assertThat(speicher.beanspruchen(URINET, befund)).isEmpty();
        } finally {
            alarmEntfernen(URINET, befund);
        }
    }

    @Test
    void nachMehrerenFehlversuchenBleibtEinAlarmWiederholbar() throws Exception {
        vorbereiten(URINET);
        Befund befund = befund(Befund.Quelle.DOKUMENT);
        speicher.vormerken(URINET, befund);
        try {
            for (int versuch = 0; versuch < 3; versuch++) {
                Instant anspruch = speicher.beanspruchen(URINET, befund).orElseThrow();
                speicher.freigeben(URINET, befund, anspruch);
            }
            assertThat(speicher.beanspruchen(URINET, befund)).isPresent();
        } finally {
            alarmEntfernen(URINET, befund);
        }
    }

    @Test
    void apiStartMitOffenemZugangGeaendertLaesstAlarmMeldbar() throws Exception {
        vorbereiten(URINET);
        Befund befund = new Befund(Befund.Quelle.ZUGANG, "version-" + UUID.randomUUID(),
                Befund.ZUGANG_GEAENDERT);
        speicher.vormerken(URINET, befund);
        zugangZustand.veroeffentlichen(zugangEinstellungen.lesen());

        ZugangStartTesthilfe.apiStart(zugangZustand, zugriffProtokoll, benachrichtigung, speicher, mandantRegister);

        assertThat(quelle.offene(URINET)).extracting(Befund::schluessel).contains(befund.schluessel());
        Instant anspruch = speicher.beanspruchen(URINET, befund).orElseThrow();
        speicher.bestaetigen(URINET, befund, anspruch);
    }

    private Optional<Instant> beanspruchen(CountDownLatch start, Befund befund) {
        try {
            if (!start.await(30, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Start der Test-Worker überschritten");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Test-Worker unterbrochen", e);
        }
        return speicher.beanspruchen(URINET, befund);
    }

    private Befund befund(Befund.Quelle quelle) {
        String id = "alarm-" + UUID.randomUUID();
        if (quelle == Befund.Quelle.APITOKEN) {
            return new Befund(quelle, id, "TEST", null,
                    new Befund.TokenDetails(UUID.randomUUID().toString(), "lesen", Optional.empty(), "test"));
        }
        return new Befund(quelle, id, "TEST");
    }

    private void anspruchAblaufenLassen(Befund befund) throws Exception {
        anspruchAblaufenLassen(URINET, befund);
    }

    private void anspruchAblaufenLassen(MandantCode mandant, Befund befund) throws Exception {
        try (Connection verbindung = datenquelle.getConnection();
             PreparedStatement aendern = verbindung.prepareStatement(
                     "update " + mandant.schema() + ".alarm "
                             + "set anspruch_bis = clock_timestamp() - interval '1 second' "
                             + "where schluessel = ?")) {
            aendern.setString(1, befund.schluessel());
            assertThat(aendern.executeUpdate()).isEqualTo(1);
        }
    }

    private void alarmEntfernen(MandantCode mandant, Befund befund) throws Exception {
        try (Connection verbindung = datenquelle.getConnection();
             PreparedStatement loeschen = verbindung.prepareStatement(
                     "delete from " + mandant.schema() + ".alarm where schluessel = ?")) {
            loeschen.setString(1, befund.schluessel());
            loeschen.executeUpdate();
        }
    }

    private void vorbereiten(MandantCode code) throws Exception {
        try (Connection verbindung = datenquelle.getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement("select 1 from public.mandant where code = ?")) {
            abfrage.setString(1, code.wert());
            try (ResultSet zeile = abfrage.executeQuery()) {
                if (!zeile.next()) {
                    provisionierung.anlegen(code.wert(), null, null);
                }
            }
        }
    }
}
