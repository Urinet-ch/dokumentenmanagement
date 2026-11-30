package ch.urinet.archiv.verarbeitung.application;

import ch.urinet.archiv.dokument.application.DublettenPruefung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.domain.Befund;
import ch.urinet.archiv.verarbeitung.domain.Nutzlast;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DublettenPruefungHandlerTest {

    @Test
    void reihtVorAlarmEinUndMeldetFehlgeschlageneZustellungDemAufraeumer() {
        UUID id = UUID.randomUUID();
        UUID fehlerId = UUID.randomUUID();
        Auftrag auftrag = new Auftrag(42, new MandantCode("urinet"), DublettenPruefung.TYP,
                new Nutzlast(Map.of("dokumentId", id)), 3);
        List<String> aufrufe = new ArrayList<>();
        var speichern = new DublettenPruefungSpeichern(null, null) {
            @Override
            public void nachFehlerEinreihen(Auftrag erhalten, UUID dokumentId) {
                assertThat(erhalten).isEqualTo(auftrag);
                assertThat(dokumentId).isEqualTo(id);
                aufrufe.add("einreihen");
            }
        };
        var post = (InhaberBenachrichtigung) Proxy.newProxyInstance(InhaberBenachrichtigung.class.getClassLoader(),
                new Class<?>[]{InhaberBenachrichtigung.class}, (proxy, methode, args) -> {
                    assertThat(methode.getName()).isEqualTo("alarm");
                    assertThat(args[0]).isEqualTo(auftrag.mandant());
                    assertThat(args[1]).isEqualTo(new Befund(Befund.Quelle.DOKUMENT, id.toString(),
                            "DUBLETTENPRUEFUNG_FEHLER"));
                    aufrufe.add("alarm");
                    return false;
                });
        var handler = new DublettenPruefungHandler(speichern, post);

        assertThatThrownBy(() -> handler.nachLetztemFehlversuch(auftrag, fehlerId))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining(fehlerId.toString());
        assertThat(aufrufe).containsExactly("einreihen", "alarm");
    }
}
