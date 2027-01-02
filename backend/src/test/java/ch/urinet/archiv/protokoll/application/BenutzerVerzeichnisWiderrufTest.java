package ch.urinet.archiv.protokoll.application;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.domain.VerzeichnisEintrag;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class BenutzerVerzeichnisWiderrufTest {

    private static final MandantCode MANDANT = new MandantCode("urinet");
    private static final MandantCode ANDERER_MANDANT = new MandantCode("vhf-gsk");
    private static final String KENNUNG = "token:synthetisch";
    private static final Instant ERSTELLT = Instant.parse("2026-01-01T00:00:00Z");
    private static final Instant GUELTIG_VON = Instant.parse("2026-02-01T00:00:00Z");
    private static final Instant ENDE = Instant.parse("2026-03-01T00:00:00Z");
    private static final Optional<String> ERFASST_VON = Optional.of("synthetisch-inhaber");

    @Test
    void bereitsBeendeterEintragErzeugtKeineWeitereZeile() {
        Verzeichnis verzeichnis = new Verzeichnis(Map.of(
                MANDANT, eintrag(Optional.of(ENDE)),
                ANDERER_MANDANT, eintrag(Optional.empty())));

        widerrufen(verzeichnis);

        assertThat(verzeichnis.aufrufe).containsExactly(
                new Sperren(MANDANT, KENNUNG), new Lesen(MANDANT, KENNUNG));
    }

    @Test
    void aktiverEintragBehaeltSeinenGueltigkeitsbeginn() {
        Verzeichnis verzeichnis = new Verzeichnis(Map.of(
                MANDANT, eintrag(Optional.empty()),
                ANDERER_MANDANT, eintrag(Optional.of(ENDE))));

        widerrufen(verzeichnis);

        assertThat(verzeichnis.aufrufe).containsExactly(
                new Sperren(MANDANT, KENNUNG), new Lesen(MANDANT, KENNUNG),
                new Einfuegen(MANDANT, neueZeile(GUELTIG_VON)));
    }

    @Test
    void fehlenderEintragBeginntMitDerErstellung() {
        Verzeichnis verzeichnis = new Verzeichnis(Map.of(ANDERER_MANDANT, eintrag(Optional.of(ENDE))));

        widerrufen(verzeichnis);

        assertThat(verzeichnis.aufrufe).containsExactly(
                new Sperren(MANDANT, KENNUNG), new Lesen(MANDANT, KENNUNG),
                new Einfuegen(MANDANT, neueZeile(ERSTELLT)));
    }

    private static void widerrufen(Verzeichnis verzeichnis) {
        new BenutzerVerzeichnisPflege(verzeichnis)
                .tokenWiderrufen(MANDANT, KENNUNG, "Synthetischer Name", ERSTELLT, ERFASST_VON);
    }

    private static VerzeichnisEintrag eintrag(Optional<Instant> ende) {
        return new VerzeichnisEintrag(1, GUELTIG_VON, KENNUNG, Optional.of("Synthetischer Name"),
                Optional.of(VerzeichnisEintrag.ROLLE_API_TOKEN), GUELTIG_VON, ende,
                VerzeichnisEintrag.Anlass.AKTION, Optional.empty());
    }

    private static BenutzerVerzeichnis.Neu neueZeile(Instant beginn) {
        return new BenutzerVerzeichnis.Neu(KENNUNG, Optional.of("Synthetischer Name"),
                Optional.of(VerzeichnisEintrag.ROLLE_API_TOKEN), Optional.of(beginn), true,
                VerzeichnisEintrag.Anlass.WIDERRUF, ERFASST_VON);
    }

    private record Sperren(MandantCode mandant, String benutzer) {
    }

    private record Lesen(MandantCode mandant, String benutzer) {
    }

    private record Einfuegen(MandantCode mandant, BenutzerVerzeichnis.Neu zeile) {
    }

    private static final class Verzeichnis implements BenutzerVerzeichnis {
        private final Map<MandantCode, VerzeichnisEintrag> eintraege;
        private final List<Object> aufrufe = new ArrayList<>();

        private Verzeichnis(Map<MandantCode, VerzeichnisEintrag> eintraege) {
            this.eintraege = eintraege;
        }

        @Override
        public Optional<VerzeichnisEintrag> letzter(Optional<MandantCode> mandant, String benutzer) {
            MandantCode code = mandant.orElseThrow();
            aufrufe.add(new Lesen(code, benutzer));
            return Optional.ofNullable(eintraege.get(code));
        }

        @Override
        public void einfuegen(Optional<MandantCode> mandant, Neu neu) {
            aufrufe.add(new Einfuegen(mandant.orElseThrow(), neu));
        }

        @Override
        public List<VerzeichnisEintrag> liste() {
            throw new UnsupportedOperationException();
        }

        @Override
        public void sperren(Optional<MandantCode> mandant, String benutzer, Sperre sperre) {
            assertThat(sperre).isEqualTo(Sperre.ABSCHLUSS);
            aufrufe.add(new Sperren(mandant.orElseThrow(), benutzer));
        }
    }
}
