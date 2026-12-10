package ch.urinet.archiv.protokoll.application;

import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantRegister;
import ch.urinet.archiv.mandant.application.MandantVollexportRepository;
import ch.urinet.archiv.mandant.domain.Geschaeftsjahresende;
import ch.urinet.archiv.mandant.domain.Mandant;
import ch.urinet.archiv.mandant.domain.MandantCode;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class ManifestPlanenAbbauTest {

    @Test
    void schlusszeitBleibtMitMikrosekundenPraezise() {
        Instant zeit = Instant.parse("2026-12-09T17:00:00.123456Z");

        assertThat(ManifestErzeugen.epochMikrosekunden(zeit)).isEqualTo(
                Math.addExact(Math.multiplyExact(zeit.getEpochSecond(), 1_000_000L), 123_456L));
    }

    @Test
    void reihtNurBeiLueckenEinSchlussmanifestFuerDeaktiviertenMandantenEin() {
        MandantCode code = new MandantCode("vhf-gsk");
        Instant deaktiviertAm = Instant.parse("2026-12-09T17:00:00Z");
        Mandant mandant = new Mandant(code, "Test", code.schema(), code.bucket("test-"), Geschaeftsjahresende.STANDARD,
                false);
        MandantRegister register = new MandantRegister() {
            @Override
            public boolean existiert(MandantCode gesucht) {
                return true;
            }

            @Override
            public void eintragen(Mandant neuerMandant) {
                throw new UnsupportedOperationException();
            }

            @Override
            public List<Mandant> aktive() {
                return List.of();
            }

            @Override
            public List<ManifestMandant> fuerManifestplanung() {
                return List.of(new ManifestMandant(mandant, Optional.of(deaktiviertAm)));
            }

            @Override
            public Optional<Instant> erstellt(MandantCode gesucht) {
                return Optional.empty();
            }
        };
        MandantKontext kontext = new MandantKontext(null, null, null) {
            @Override
            public <T> T mit(MandantCode gesucht, java.util.function.Supplier<T> arbeit) {
                return arbeit.get();
            }

            @Override
            public <T> T zurAbbauManifest(MandantCode gesucht, java.util.function.Supplier<T> arbeit) {
                return arbeit.get();
            }
        };
        boolean[] manifestiert = {false};
        MandantVollexportRepository exporte = new MandantVollexportRepository() {
            @Override
            public Bestand bestand() {
                throw new UnsupportedOperationException();
            }

            @Override
            public boolean protokollzeilenManifestiertBis(Instant bis) {
                assertThat(bis).isEqualTo(deaktiviertAm);
                return manifestiert[0];
            }

            @Override
            public boolean anlegen(java.util.UUID id) {
                throw new UnsupportedOperationException();
            }

            @Override
            public Optional<Vollexport> laden(java.util.UUID id) {
                throw new UnsupportedOperationException();
            }

            @Override
            public boolean fertig(java.util.UUID id, Instant exportzeit,
                                  ch.urinet.archiv.ablage.domain.AbgelegteDatei zip, int anzahlDokumente) {
                throw new UnsupportedOperationException();
            }

            @Override
            public boolean fehler(java.util.UUID id, java.util.UUID fehlerId) {
                throw new UnsupportedOperationException();
            }

            @Override
            public boolean fehler(java.util.UUID id, java.util.UUID fehlerId, Fehlerart art) {
                throw new UnsupportedOperationException();
            }
        };
        List<Instant> eingereiht = new java.util.ArrayList<>();
        ManifestEinreihen einreihen = new ManifestEinreihen(null, null, null) {
            @Override
            public Optional<Long> schlussmanifestEinreihen(MandantCode gesucht, Instant bis) {
                eingereiht.add(bis);
                return Optional.of(1L);
            }
        };
        ManifestPlanen planen = new ManifestPlanen(register, kontext, einreihen, exporte);

        planen.planen(Instant.now());
        manifestiert[0] = true;
        planen.planen(Instant.now());

        assertThat(eingereiht).containsExactly(deaktiviertAm);
    }
}
