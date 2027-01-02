package ch.urinet.archiv.sicherung.application;

import ch.urinet.archiv.mandant.application.MandantRegister;
import ch.urinet.archiv.mandant.domain.Geschaeftsjahresende;
import ch.urinet.archiv.mandant.domain.Mandant;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherung.domain.SicherungsArt;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SicherungExportVerwaltungTest {

    private static final MandantCode AKTIV = new MandantCode("urinet");
    private static final Mandant MANDANT_AKTIV = new Mandant(AKTIV, "Aktiv", "m_urinet", "bucket",
            Geschaeftsjahresende.STANDARD, true);

    @Test
    void speichertAlleExportartenMitPassendemMandantenbezug() {
        List<GespeicherterExport> gespeichert = new ArrayList<>();
        SicherungExportVerwaltung verwaltung = verwaltung(List.of(MANDANT_AKTIV), gespeichert);
        List<GespeicherterExport> erwartet = new ArrayList<>();

        for (SicherungsArt art : SicherungsArt.values()) {
            Optional<MandantCode> mandant = art.mandantPflicht() ? Optional.of(AKTIV) : Optional.empty();
            String sha256 = "a".repeat(64);
            verwaltung.festhalten(art, mandant, sha256);
            erwartet.add(new GespeicherterExport(art, mandant, sha256));
        }

        assertThat(gespeichert).containsExactlyElementsOf(erwartet);
    }

    @Test
    void lehntFehlendenOderUnerwartetenMandantenOhneSpeichernAb() {
        List<GespeicherterExport> gespeichert = new ArrayList<>();
        SicherungExportVerwaltung verwaltung = verwaltung(List.of(MANDANT_AKTIV), gespeichert);

        for (SicherungsArt art : SicherungsArt.values()) {
            Optional<MandantCode> mandant = art.mandantPflicht() ? Optional.empty() : Optional.of(AKTIV);

            assertThatThrownBy(() -> verwaltung.festhalten(art, mandant, "a".repeat(64)))
                    .isInstanceOf(SicherungExportFehler.class)
                    .hasMessage("Mandant passt nicht zur Exportart");
        }

        assertThat(gespeichert).isEmpty();
    }

    @Test
    void lehntInaktiveUndUnbekannteMandantenOhneSpeichernAb() {
        List<GespeicherterExport> gespeichert = new ArrayList<>();
        SicherungExportVerwaltung verwaltung = verwaltung(List.of(MANDANT_AKTIV), gespeichert);

        for (SicherungsArt art : SicherungsArt.values()) {
            if (art.mandantPflicht()) {
                for (MandantCode code : List.of(new MandantCode("inaktiv"), new MandantCode("unbekannt"))) {
                    assertThatThrownBy(() -> verwaltung.festhalten(art, Optional.of(code), "b".repeat(64)))
                            .isInstanceOf(SicherungExportFehler.class)
                            .hasMessage("Unbekannter oder inaktiver Mandant");
                }
            }
        }

        assertThat(gespeichert).isEmpty();
    }

    private static SicherungExportVerwaltung verwaltung(List<Mandant> aktive,
                                                        List<GespeicherterExport> gespeichert) {
        SicherungExportSpeicher speicher = new SicherungExportSpeicher() {
            @Override
            public void festhalten(SicherungsArt art, Optional<MandantCode> mandant, String sha256) {
                gespeichert.add(new GespeicherterExport(art, mandant, sha256));
            }

            @Override
            public Optional<Instant> juengsterEintrag(SicherungsArt art, Optional<MandantCode> mandant) {
                return Optional.empty();
            }
        };
        MandantRegister register = new MandantRegister() {
            @Override
            public boolean existiert(MandantCode code) {
                return aktive.stream().anyMatch(mandant -> mandant.code().equals(code));
            }

            @Override
            public void eintragen(Mandant mandant) {
                throw new UnsupportedOperationException();
            }

            @Override
            public List<Mandant> aktive() {
                return aktive;
            }

            @Override
            public Optional<Instant> erstellt(MandantCode code) {
                return Optional.empty();
            }
        };
        return new SicherungExportVerwaltung(speicher, register);
    }

    private record GespeicherterExport(SicherungsArt art, Optional<MandantCode> mandant, String sha256) {
    }
}
