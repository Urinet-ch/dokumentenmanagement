package ch.urinet.archiv.protokoll.application;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.AuftragService;
import ch.urinet.archiv.verarbeitung.application.AuftragStand;
import ch.urinet.archiv.verarbeitung.domain.AuftragTyp;
import ch.urinet.archiv.verarbeitung.domain.Nutzlast;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.OptionalLong;

import static org.assertj.core.api.Assertions.assertThat;

class ManifestEinreihenTest {

    private static final MandantCode MANDANT = new MandantCode("test");
    private static final long NEUE_AUFTRAG_ID = 42L;

    @Test
    void startKarenzGiltBisZurExaktenGrenze() {
        Instant fehlerEnde = Instant.parse("2026-12-31T22:00:00Z");
        Instant knappVorGrenze = fehlerEnde.plus(Duration.ofHours(1)).minusNanos(1_000);
        Instant grenze = fehlerEnde.plus(Duration.ofHours(1));
        LocalDate bisTag = LocalDate.of(2026, 12, 31);
        AuftragEinreihenDoppel auftraege = new AuftragEinreihenDoppel();
        ManifestEinreihen einreihen = new ManifestEinreihen(auftraege,
                stand(Optional.of(new AuftragStand.Juengster("FEHLER", Optional.of(fehlerEnde)))),
                Duration.ofHours(1));

        assertThat(einreihen.einreihen(MANDANT, bisTag, knappVorGrenze, true)).isEmpty();
        assertThat(auftraege.nutzlast).isNull();

        assertThat(einreihen.einreihen(MANDANT, bisTag, grenze, true)).contains(NEUE_AUFTRAG_ID);
        assertThat(auftraege.typ).isEqualTo(ManifestErzeugen.TYP);
        assertThat(auftraege.nutzlast.zahl(ManifestErzeugen.BIS_TAG)).hasValue(bisTag.toEpochDay());
    }

    @Test
    void schlussmanifestWartetAufOffenenAuftragUndEnthaeltDenDeaktivierungszeitpunkt() {
        Instant deaktiviertAm = Instant.parse("2026-12-31T22:00:00.123456Z");
        AuftragEinreihenDoppel auftraege = new AuftragEinreihenDoppel();
        auftraege.offen = OptionalLong.of(17L);
        ManifestEinreihen einreihen = new ManifestEinreihen(auftraege, stand(Optional.empty()), Duration.ofHours(1));

        assertThat(einreihen.schlussmanifestEinreihen(MANDANT, deaktiviertAm)).isEmpty();
        assertThat(auftraege.nutzlast).isNull();

        auftraege.offen = OptionalLong.empty();
        assertThat(einreihen.schlussmanifestEinreihen(MANDANT, deaktiviertAm)).contains(NEUE_AUFTRAG_ID);
        assertThat(auftraege.typ).isEqualTo(ManifestErzeugen.TYP);
        assertThat(auftraege.nutzlast.zahl(ManifestErzeugen.SCHLUSS_BIS))
                .hasValue(ManifestErzeugen.epochMikrosekunden(deaktiviertAm));
        assertThat(auftraege.nutzlast.zahl(ManifestErzeugen.BIS_TAG)).isEmpty();
    }

    private static AuftragStand stand(Optional<AuftragStand.Juengster> juengster) {
        return new AuftragStand() {
            @Override
            public Optional<Instant> letzterFehler(MandantCode mandant, AuftragTyp typ) {
                return Optional.empty();
            }

            @Override
            public Optional<Juengster> juengster(MandantCode mandant, AuftragTyp typ) {
                return juengster;
            }
        };
    }

    private static final class AuftragEinreihenDoppel extends AuftragService {

        private OptionalLong offen = OptionalLong.empty();
        private AuftragTyp typ;
        private Nutzlast nutzlast;

        private AuftragEinreihenDoppel() {
            super(null, null, null, null);
        }

        @Override
        public OptionalLong offen(AuftragTyp typ, Optional<String> schluessel, boolean sperren) {
            return offen;
        }

        @Override
        public long einreihen(AuftragTyp typ, Nutzlast nutzlast) {
            this.typ = typ;
            this.nutzlast = nutzlast;
            return NEUE_AUFTRAG_ID;
        }
    }
}
