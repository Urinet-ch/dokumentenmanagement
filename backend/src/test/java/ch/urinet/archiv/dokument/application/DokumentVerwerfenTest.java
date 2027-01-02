package ch.urinet.archiv.dokument.application;

import ch.urinet.archiv.dokument.application.DokumentStatusPort.Stand;
import ch.urinet.archiv.dokument.domain.Dokument;
import ch.urinet.archiv.dokument.domain.DokumentStatus;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.gemeinsam.domain.PflichtfelderFehlen;
import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.stapel.application.StapelAbschlussAusloesen;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DokumentVerwerfenTest {

    private static final UUID DOKUMENT_ID = UUID.randomUUID();
    private static final Benutzer INHABER = new Benutzer("synthetischer-inhaber", Rolle.INHABER);
    private static final int VERSION = 7;

    @Test
    void leererGrundWirdAbgelehntOhneStatuswechselOderAuftrag() {
        Fixture fixture = fixture(DokumentStatus.EINGANGSKORB, VERSION, stand(DokumentStatus.EINGANGSKORB, VERSION));

        assertThatThrownBy(() -> fixture.verwerfen(" \t "))
                .isInstanceOfSatisfying(PflichtfelderFehlen.class, fehler -> {
                    assertThat(fehler.code()).isEqualTo(Fehlercode.PFLICHTFELD_FEHLT);
                    assertThat(fehler.felder()).containsExactly("grund");
                });

        assertKeineAenderung(fixture);
    }

    @Test
    void zuLangerGrundWirdAbgelehntOhneStatuswechselOderAuftrag() {
        Fixture fixture = fixture(DokumentStatus.EINGANGSKORB, VERSION, stand(DokumentStatus.EINGANGSKORB, VERSION));

        assertThatThrownBy(() -> fixture.verwerfen("x".repeat(DokumentVerwerfen.GRUND_MAX + 1)))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.ANFRAGE_UNGUELTIG));

        assertKeineAenderung(fixture);
    }

    @Test
    void inzwischenGeaenderteVersionWirdAbgelehntOhneStatuswechselOderAuftrag() {
        Fixture fixture = fixture(DokumentStatus.EINGANGSKORB, VERSION,
                stand(DokumentStatus.EINGANGSKORB, VERSION + 1));

        assertThatThrownBy(() -> fixture.verwerfen("Versehen"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.VERSION_KONFLIKT));

        assertThat(fixture.statusAenderungen()).hasValue(0);
        assertThat(fixture.stapelAuftraege()).hasValue(0);
    }

    @Test
    void ungueltigerStatusWirdAbgelehntOhneStatuswechselOderAuftrag() {
        Fixture fixture = fixture(DokumentStatus.EINGANGSKORB, VERSION, stand(DokumentStatus.ARCHIVIERT, VERSION));

        assertThatThrownBy(() -> fixture.verwerfen("Versehen"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.STATUS_KONFLIKT));

        assertKeineAenderung(fixture);
    }

    private static void assertKeineAenderung(Fixture fixture) {
        assertThat(fixture.statusAenderungen()).hasValue(0);
        assertThat(fixture.stapelAuftraege()).hasValue(0);
    }

    private static Fixture fixture(DokumentStatus status, int version, Stand gesperrterStand) {
        AtomicInteger statusAenderungen = new AtomicInteger();
        AtomicInteger stapelAuftraege = new AtomicInteger();
        Dokument dokument = new Dokument(DOKUMENT_ID, null, null, null, Instant.EPOCH, null, List.of(), "PERSONAL",
                null, INHABER.id(), status, null, null, null, null, false, null, version, null, false, null, null,
                null, null, null, null, null, null, null, null, null, null);
        DokumentRepository repository = proxy(DokumentRepository.class, (proxy, methode, args) -> {
            if (methode.getName().equals("finden")) {
                return Optional.of(dokument);
            }
            throw new AssertionError(methode.getName());
        });
        DokumentStatusPort statusPort = proxy(DokumentStatusPort.class, (proxy, methode, args) -> switch (methode.getName()) {
            case "stand" -> Optional.of(gesperrterStand);
            case "verwerfen" -> {
                statusAenderungen.incrementAndGet();
                yield true;
            }
            default -> throw new AssertionError(methode.getName());
        });
        MandantAufloesung mandant = new MandantAufloesung(null, null, null) {
            @Override
            public MandantCode pruefen() {
                return new MandantCode("urinet");
            }
        };
        DokumentEreignisse ereignisse = proxy(DokumentEreignisse.class,
                (proxy, methode, args) -> null);
        StapelAbschlussAusloesen abschluss = new StapelAbschlussAusloesen(null, null) {
            @Override
            public void dokumentEntschieden(UUID dokumentId) {
                stapelAuftraege.incrementAndGet();
            }
        };
        DokumentVerwerfen verwerfen = new DokumentVerwerfen(repository, statusPort, null, null, mandant, ereignisse,
                abschluss);
        return new Fixture(verwerfen, statusAenderungen, stapelAuftraege);
    }

    private static Stand stand(DokumentStatus status, int version) {
        return new Stand(DOKUMENT_ID, status, version, Instant.EPOCH, false, Set.of(), List.of());
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> typ, java.lang.reflect.InvocationHandler handler) {
        return (T) Proxy.newProxyInstance(typ.getClassLoader(), new Class<?>[]{typ}, handler);
    }

    private record Fixture(DokumentVerwerfen service, AtomicInteger statusAenderungen, AtomicInteger stapelAuftraege) {
        void verwerfen(String grund) {
            service.verwerfen(INHABER, DOKUMENT_ID, VERSION, grund);
        }
    }
}
