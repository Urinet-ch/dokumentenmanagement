package ch.urinet.archiv.verarbeitung.application;

import ch.urinet.archiv.ki.application.KiPort;
import ch.urinet.archiv.ki.application.KiVerbrauchPort;
import ch.urinet.archiv.ki.application.SteuerNachlaufBudget;
import ch.urinet.archiv.ki.application.SteuerNachlaufPort;
import ch.urinet.archiv.ki.application.SteuerNachlaufSpeichern;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.domain.Nutzlast;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

class SteuerKiNachlaufHandlerTest {

    @Test
    @Tag("req-2.6")
    void erreichtesBudgetStopptDenAuftragVorDemLadenUndModellaufruf() throws Exception {
        UUID dokumentId = UUID.randomUUID();
        AtomicBoolean dokumenteGeladen = new AtomicBoolean();
        SteuerNachlaufPort nachlauf = new SteuerNachlaufPort() {
            @Override
            public List<ArchivierterBeleg> archivierteDokumenteLaden(Set<UUID> ids) {
                dokumenteGeladen.set(true);
                return List.of();
            }

        };
        KiVerbrauchPort verbrauch = new KiVerbrauchPort() {
            @Override
            public void erfassen(String zweck, KiPort.Verbrauch wert) {
            }

            @Override
            public long tokensSeit(String zweck, Instant seit) {
                return 100;
            }
        };
        SteuerNachlaufSpeichern speichern = null;
        SteuerKiNachlaufHandler handler = new SteuerKiNachlaufHandler(nachlauf, speichern,
                new SteuerNachlaufBudget(verbrauch, 100), null);
        Auftrag auftrag = new Auftrag(1, new MandantCode("test"), SteuerKiNachlaufHandler.TYP,
                new Nutzlast(Map.of("dokument1", dokumentId)), 1);

        handler.ausfuehren(auftrag);

        assertThat(dokumenteGeladen).isFalse();
    }
}
