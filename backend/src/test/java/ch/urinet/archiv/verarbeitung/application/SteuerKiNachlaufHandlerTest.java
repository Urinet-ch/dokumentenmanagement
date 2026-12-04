package ch.urinet.archiv.verarbeitung.application;

import ch.urinet.archiv.ki.application.KiPort;
import ch.urinet.archiv.ki.application.KiVerbrauchPort;
import ch.urinet.archiv.ki.application.MetadatenExtraktion;
import ch.urinet.archiv.ki.application.SteuerNachlaufBudget;
import ch.urinet.archiv.ki.application.SteuerNachlaufBudgetErschoepft;
import ch.urinet.archiv.ki.application.SteuerNachlaufPort;
import ch.urinet.archiv.ki.application.SteuerNachlaufSpeichern;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.domain.Nutzlast;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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

        assertThatThrownBy(() -> handler.ausfuehren(auftrag))
                .isInstanceOf(SteuerNachlaufBudgetErschoepft.class);

        assertThat(dokumenteGeladen).isFalse();
    }

    @Test
    void erreichtesBudgetZwischenDokumentenStopptVorDemNaechstenModellaufruf() {
        UUID erstes = UUID.randomUUID();
        UUID zweites = UUID.randomUUID();
        AtomicLong token = new AtomicLong();
        List<UUID> verarbeitet = new ArrayList<>();
        SteuerNachlaufPort nachlauf = ids -> ids.stream()
                .map(id -> new SteuerNachlaufPort.ArchivierterBeleg(id, "synthetisch", LocalDate.of(2026, 1, 1)))
                .toList();
        KiVerbrauchPort verbrauch = new KiVerbrauchPort() {
            public void erfassen(String zweck, KiPort.Verbrauch wert) {
            }

            public long tokensSeit(String zweck, Instant seit) {
                return token.get();
            }
        };
        MetadatenExtraktion extraktion = new MetadatenExtraktion(null, null, null, null, null, null, null, null,
                Duration.ofSeconds(1)) {
            @Override
            public java.util.Optional<ch.urinet.archiv.ki.domain.Vorschlag> vorschlagen(Eingabe eingabe) {
                verarbeitet.add(eingabe.dokumentId());
                token.set(100);
                return java.util.Optional.empty();
            }
        };
        SteuerKiNachlaufHandler handler = new SteuerKiNachlaufHandler(nachlauf, null,
                new SteuerNachlaufBudget(verbrauch, 100), extraktion);
        Auftrag auftrag = new Auftrag(1, new MandantCode("test"), SteuerKiNachlaufHandler.TYP,
                new Nutzlast(Map.of("dokument1", erstes, "dokument2", zweites)), 1);

        assertThatThrownBy(() -> handler.ausfuehren(auftrag))
                .isInstanceOf(SteuerNachlaufBudgetErschoepft.class);
        assertThat(verarbeitet).containsExactly(erstes);
    }
}
