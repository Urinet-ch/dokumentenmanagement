package ch.urinet.archiv.wissen.application;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.Auftrag;
import ch.urinet.archiv.verarbeitung.domain.Nutzlast;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class WissenIngestHandlerFehlversuchTest {

    private static final UUID ENTWURF_ID = UUID.fromString("eeeeeeee-eeee-eeee-eeee-eeeeeeeeeeee");
    private static final UUID FEHLER_ID = UUID.fromString("ffffffff-ffff-ffff-ffff-ffffffffffff");

    @Test
    void beendetIngestEntwurfOhneAenderungsnummer() {
        var verarbeiten = new Verarbeiten();
        var ingestSpeichern = new IngestSpeichern();
        var manuellSpeichern = new ManuellSpeichern();
        Auftrag auftrag = auftrag(Map.of(WissenIngestStarten.NUTZLAST_ENTWURF_ID, ENTWURF_ID));

        handler(verarbeiten, ingestSpeichern, manuellSpeichern).nachLetztemFehlversuch(auftrag, FEHLER_ID);

        assertThat(verarbeiten.verworfen).containsExactly(ENTWURF_ID);
        assertThat(ingestSpeichern.entwuerfe).containsExactly(ENTWURF_ID);
        assertThat(manuellSpeichern.aufrufe).isEmpty();
    }

    @Test
    void beendetManuelleAenderungMitAuftragEntwurfUndAenderungsnummer() {
        var verarbeiten = new Verarbeiten();
        var ingestSpeichern = new IngestSpeichern();
        var manuellSpeichern = new ManuellSpeichern();
        Auftrag auftrag = auftrag(Map.of(
                WissenIngestStarten.NUTZLAST_ENTWURF_ID, ENTWURF_ID,
                "aenderungNr", 7));

        handler(verarbeiten, ingestSpeichern, manuellSpeichern).nachLetztemFehlversuch(auftrag, FEHLER_ID);

        assertThat(verarbeiten.verworfen).containsExactly(ENTWURF_ID);
        assertThat(ingestSpeichern.entwuerfe).isEmpty();
        assertThat(manuellSpeichern.aufrufe).containsExactly(new ManuellerAufruf(auftrag, ENTWURF_ID, 7));
    }

    @Test
    void fehlendeEntwurfIdFuehrtZuKeinerNachbearbeitung() {
        var verarbeiten = new Verarbeiten();
        var ingestSpeichern = new IngestSpeichern();
        var manuellSpeichern = new ManuellSpeichern();

        handler(verarbeiten, ingestSpeichern, manuellSpeichern).nachLetztemFehlversuch(
                auftrag(Map.of()), FEHLER_ID);

        assertThat(verarbeiten.verworfen).isEmpty();
        assertThat(ingestSpeichern.entwuerfe).isEmpty();
        assertThat(manuellSpeichern.aufrufe).isEmpty();
    }

    private static Auftrag auftrag(Map<String, Object> nutzlast) {
        return new Auftrag(42, new MandantCode("urinet"), WissenIngestStarten.TYP, new Nutzlast(nutzlast), 3);
    }

    private static WissenIngestHandler handler(Verarbeiten verarbeiten, IngestSpeichern ingestSpeichern,
                                                ManuellSpeichern manuellSpeichern) {
        return new WissenIngestHandler(verarbeiten, ingestSpeichern, null, manuellSpeichern);
    }

    private static final class Verarbeiten extends WissenIngestVerarbeiten {
        private final List<UUID> verworfen = new ArrayList<>();

        private Verarbeiten() {
            super(null, null, null, null, null, null, null);
        }

        @Override
        synchronized void auszugPrueferVerwerfen(UUID entwurfId) {
            verworfen.add(entwurfId);
        }
    }

    private static final class IngestSpeichern extends WissenIngestSpeichern {
        private final List<UUID> entwuerfe = new ArrayList<>();

        private IngestSpeichern() {
            super(null, null, null, null);
        }

        @Override
        public void nachFehlversuch(UUID entwurfId) {
            entwuerfe.add(entwurfId);
        }
    }

    private static final class ManuellSpeichern extends ManuelleNeuerzeugungSpeichern {
        private final List<ManuellerAufruf> aufrufe = new ArrayList<>();

        private ManuellSpeichern() {
            super(null, null, null, null, null, null, null, null);
        }

        @Override
        public void nachFehlversuch(Auftrag auftrag, UUID entwurfId, int nummer) {
            aufrufe.add(new ManuellerAufruf(auftrag, entwurfId, nummer));
        }
    }

    private record ManuellerAufruf(Auftrag auftrag, UUID entwurfId, int nummer) {
    }
}
