package ch.urinet.archiv.steuerunterlagen.application;

import ch.urinet.archiv.dokument.application.DokumentRepository;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.steuerunterlagen.domain.Jahresfreigabe;
import ch.urinet.archiv.steuerunterlagen.domain.SteuerAktion;
import org.assertj.core.api.ThrowableAssert;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SteuerSichtpruefungEingabenTest {
    private final AufzeichnendesFreigabeRepository freigaben = new AufzeichnendesFreigabeRepository();
    private final AufzeichnendesDokumentRepository dokumente = new AufzeichnendesDokumentRepository();
    private final SteuerSichtpruefung pruefung = new SteuerSichtpruefung(freigaben, dokumente.port(),
            new TestSteuerkategorienAbfrage(ignored -> Optional.empty()));

    @Test
    void jahreAusserhalbDesGueltigenBereichsVerwerfenVorDerFreigabeabfrage() {
        for (int jahr : List.of(0, 10_000)) {
            assertFehler(Fehlercode.ANFRAGE_UNGUELTIG,
                    () -> pruefung.berechtigungPruefen(inhaber(), SteuerAktion.A32, jahr));
        }

        assertThat(freigaben.abfragen).isZero();
    }

    @Test
    void fehlenderBenutzerOderSteueraktionVerwirftVorDerFreigabeabfrage() {
        assertFehler(Fehlercode.ANFRAGE_UNGUELTIG,
                () -> pruefung.berechtigungPruefen(null, SteuerAktion.A32, 2025));
        assertFehler(Fehlercode.ANFRAGE_UNGUELTIG,
                () -> pruefung.berechtigungPruefen(inhaber(), null, 2025));

        assertThat(freigaben.abfragen).isZero();
    }

    @Test
    void inhaberBrauchtKeineJahresfreigabeUndTreuhanderNurFuerLesendeAktionen() {
        pruefung.berechtigungPruefen(inhaber(), SteuerAktion.A30, 2025);
        assertThat(freigaben.abfragen).isZero();

        freigaben.aktiv = true;
        pruefung.berechtigungPruefen(treuhaender(), SteuerAktion.A35, 2025);
        assertThat(freigaben.abfragen).isEqualTo(1);

        assertFehler(Fehlercode.NICHT_ERLAUBT,
                () -> pruefung.berechtigungPruefen(new Benutzer("synthetischer-mitarbeiter", Rolle.MITARBEITER),
                        SteuerAktion.A32, 2025));
        assertFehler(Fehlercode.NICHT_ERLAUBT,
                () -> pruefung.berechtigungPruefen(treuhaender(), SteuerAktion.A30, 2025));
        assertThat(freigaben.abfragen).isEqualTo(1);
    }

    @Test
    void treuhaenderOhneAktiveJahresfreigabeWirdNachDerFreigabeabfrageAbgewiesen() {
        assertFehler(Fehlercode.NICHT_ERLAUBT,
                () -> pruefung.berechtigungPruefen(treuhaender(), SteuerAktion.A32, 2025));

        assertThat(freigaben.abfragen).isEqualTo(1);
        assertThat(dokumente.abfragen).isZero();
    }

    @Test
    void leereDokumentenlisteIstGueltigUndRuftDasDokumentenportNichtAuf() {
        pruefung.dokumenteSichtbar(inhaber(), List.of());

        assertThat(dokumente.abfragen).isZero();
    }

    @Test
    void nullDokumentenlisteUndNullEintraegeWerdenVorDemPortabgriffAbgewiesen() {
        assertFehler(Fehlercode.ANFRAGE_UNGUELTIG, () -> pruefung.dokumenteSichtbar(null, List.of()));
        assertFehler(Fehlercode.ANFRAGE_UNGUELTIG, () -> pruefung.dokumenteSichtbar(inhaber(), null));

        List<UUID> mitNullEintrag = new ArrayList<>();
        mitNullEintrag.add(UUID.randomUUID());
        mitNullEintrag.add(null);
        assertFehler(Fehlercode.ANFRAGE_UNGUELTIG,
                () -> pruefung.dokumenteSichtbar(inhaber(), mitNullEintrag));

        assertThat(dokumente.abfragen).isZero();
    }

    private static Benutzer inhaber() {
        return new Benutzer("synthetischer-inhaber", Rolle.INHABER);
    }

    private static Benutzer treuhaender() {
        return new Benutzer("synthetischer-treuhaender", Rolle.TREUHAENDER);
    }

    private static void assertFehler(Fehlercode code, ThrowableAssert.ThrowingCallable aufruf) {
        assertThatThrownBy(aufruf).isInstanceOf(FachFehler.class)
                .extracting(fehler -> ((FachFehler) fehler).code())
                .isEqualTo(code);
    }

    private static final class AufzeichnendesFreigabeRepository implements JahresfreigabeRepository {
        private boolean aktiv;
        private int abfragen;

        @Override
        public Optional<Jahresfreigabe> letzterStand(int jahr, String treuhaenderId) {
            abfragen++;
            return aktiv
                    ? Optional.of(new Jahresfreigabe("urinet", jahr, treuhaenderId, "synthetischer-inhaber",
                            Instant.EPOCH, null, null))
                    : Optional.empty();
        }

        @Override
        public void freigeben(MandantCode mandant, int jahr, String treuhaenderId, String akteur, Instant zeit) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void widerrufen(MandantCode mandant, int jahr, String treuhaenderId, String akteur, Instant zeit) {
            throw new UnsupportedOperationException();
        }
    }

    private static final class AufzeichnendesDokumentRepository {
        private final DokumentRepository port = proxy();
        private int abfragen;

        private DokumentRepository port() {
            return port;
        }

        private DokumentRepository proxy() {
            return (DokumentRepository) Proxy.newProxyInstance(DokumentRepository.class.getClassLoader(),
                    new Class<?>[]{DokumentRepository.class}, (proxy, methode, args) -> {
                        if (!methode.getName().equals("finden")) {
                            throw new UnsupportedOperationException(methode.getName());
                        }
                        abfragen++;
                        return List.of();
                    });
        }
    }
}
