package ch.urinet.archiv.export.application;

import ch.urinet.archiv.ablage.domain.AbgelegteDatei;
import ch.urinet.archiv.export.domain.Export;
import ch.urinet.archiv.export.domain.ExportFehlerart;
import ch.urinet.archiv.export.domain.ExportStatus;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.Auftrag;
import ch.urinet.archiv.verarbeitung.application.AuftragService;
import ch.urinet.archiv.verarbeitung.domain.Nutzlast;
import ch.urinet.archiv.verarbeitung.domain.AuftragTyp;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ExportSpeichernTest {

    private static final UUID EXPORT_ID = UUID.fromString("6a62ca5a-f5ec-4e16-9423-e5fd19080de1");
    private static final String SHA256 = "a".repeat(64);
    private static final Export EXPORT = new Export(EXPORT_ID, 2025, ExportStatus.OFFEN, Optional.empty(),
            Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), "synthetischer-benutzer",
            "INHABER", Instant.parse("2025-01-01T00:00:00Z"), Optional.empty(), Optional.empty(), Optional.empty());
    private static final Auftrag AUFTRAG = new Auftrag(17, new MandantCode("urinet"),
            new AuftragTyp("EXPORT_JAHR"), new Nutzlast(java.util.Map.of()), 0);
    private static final AbgelegteDatei ZIP = new AbgelegteDatei("exporte/probe.zip", "version-1", SHA256, 42,
            Optional.empty());

    @Test
    void anspruchWirdVorAbschlussGesichertUndProtokollErstNachErfolgreichemSpeichernGeschrieben() {
        List<String> aufrufe = new ArrayList<>();
        ExportRepository repository = new RepositoryStub(aufrufe, true);
        ExportProtokoll protokoll = protokollStub(aufrufe);
        ExportSpeichern speichern = new ExportSpeichern(repository, protokoll, auftragService(aufrufe));

        assertThat(speichern.fertig(AUFTRAG, EXPORT, ZIP, 3)).isTrue();

        assertThat(aufrufe).containsExactly("anspruch", "fertig:" + EXPORT_ID + ":3",
                "protokoll:" + EXPORT_ID + ":synthetischer-benutzer:INHABER:" + SHA256);
    }

    @Test
    void bereitsAbgeschlossenerExportErzeugtKeinenProtokolleintrag() {
        List<String> aufrufe = new ArrayList<>();
        ExportSpeichern speichern = new ExportSpeichern(new RepositoryStub(aufrufe, false),
                protokollStub(aufrufe), auftragService(aufrufe));

        assertThat(speichern.fertig(AUFTRAG, EXPORT, ZIP, 3)).isFalse();

        assertThat(aufrufe).containsExactly("anspruch", "fertig:" + EXPORT_ID + ":3");
    }

    @Test
    void verlorenerAnspruchVerhindertStatusaenderungUndProtokoll() {
        List<String> aufrufe = new ArrayList<>();
        AuftragService auftragService = new AuftragService(null, null, null, null) {
            @Override
            public void anspruchSichern(Auftrag auftrag) {
                aufrufe.add("anspruch");
                throw new IllegalStateException("Anspruch verloren");
            }
        };
        ExportSpeichern speichern = new ExportSpeichern(new RepositoryStub(aufrufe, true),
                protokollStub(aufrufe), auftragService);

        assertThatThrownBy(() -> speichern.fertig(AUFTRAG, EXPORT, ZIP, 3))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Anspruch verloren");

        assertThat(aufrufe).containsExactly("anspruch");
    }

    private static AuftragService auftragService(List<String> aufrufe) {
        return new AuftragService(null, null, null, null) {
            @Override
            public void anspruchSichern(Auftrag auftrag) {
                assertThat(auftrag).isSameAs(AUFTRAG);
                aufrufe.add("anspruch");
            }
        };
    }

    private static ExportProtokoll protokollStub(List<String> aufrufe) {
        return new ExportProtokoll() {
            @Override
            public void angefordert(UUID exportId) {
                throw new AssertionError("Unerwartete Anforderung");
            }

            @Override
            public void abgeschlossen(UUID exportId, String benutzer, String rolle, String sha256) {
                aufrufe.add("protokoll:" + exportId + ":" + benutzer + ":" + rolle + ":" + sha256);
            }

            @Override
            public void heruntergeladen(UUID exportId, String sha256) {
                throw new AssertionError("Unerwarteter Download");
            }
        };
    }

    private static final class RepositoryStub implements ExportRepository {
        private final List<String> aufrufe;
        private final boolean fertig;

        private RepositoryStub(List<String> aufrufe, boolean fertig) {
            this.aufrufe = aufrufe;
            this.fertig = fertig;
        }

        @Override
        public boolean anlegen(UUID id, int geschaeftsjahr, String benutzer, String rolle) {
            throw new AssertionError("Unerwartetes Anlegen");
        }

        @Override
        public Optional<Export> laden(UUID id) {
            throw new AssertionError("Unerwartetes Laden");
        }

        @Override
        public List<Export> neueste(int anzahl) {
            throw new AssertionError("Unerwartete Liste");
        }

        @Override
        public List<Export> neuesteEigeneFreigegebene(int anzahl, String benutzer, String rolle) {
            throw new AssertionError("Unerwartete freigegebene Liste");
        }

        @Override
        public boolean fertig(UUID id, AbgelegteDatei zip, int anzahl) {
            aufrufe.add("fertig:" + id + ":" + anzahl);
            assertThat(zip).isSameAs(ZIP);
            return fertig;
        }

        @Override
        public boolean fehler(UUID id, UUID fehlerId, ExportFehlerart art) {
            throw new AssertionError("Unerwartete Fehlerbehandlung");
        }
    }
}
