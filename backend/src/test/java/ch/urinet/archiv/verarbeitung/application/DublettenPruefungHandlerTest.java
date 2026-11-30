package ch.urinet.archiv.verarbeitung.application;

import ch.urinet.archiv.dokument.application.DublettenPruefung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.domain.AuftragTyp;
import ch.urinet.archiv.verarbeitung.domain.Nutzlast;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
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
            public void nachFehlerEinreihen(Auftrag erhalten, UUID dokumentId, long runde) {
                assertThat(erhalten).isEqualTo(auftrag);
                assertThat(dokumentId).isEqualTo(id);
                assertThat(runde).isEqualTo(1);
                aufrufe.add("einreihen");
            }
        };
        var post = (InhaberBenachrichtigung) Proxy.newProxyInstance(InhaberBenachrichtigung.class.getClassLoader(),
                new Class<?>[]{InhaberBenachrichtigung.class}, (proxy, methode, args) -> {
                    assertThat(methode.getName()).isEqualTo("dublettenPruefungFehlgeschlagen");
                    assertThat(args[0]).isEqualTo(auftrag.mandant());
                    assertThat(args[1]).isEqualTo(id);
                    assertThat(args[2]).isEqualTo(false);
                    aufrufe.add("alarm");
                    return false;
                });
        var handler = new DublettenPruefungHandler(speichern, post);

        assertThatThrownBy(() -> handler.nachLetztemFehlversuch(auftrag, fehlerId))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining(fehlerId.toString());
        assertThat(aufrufe).containsExactly("einreihen", "alarm");
    }

    @Test
    void anObergrenzeKeineWeitereEinreihungUndKeinAlarm() {
        UUID id = UUID.randomUUID();
        Auftrag auftrag = new Auftrag(42, new MandantCode("urinet"), DublettenPruefung.TYP,
                new Nutzlast(Map.of("dokumentId", id, DublettenPruefungHandler.RUNDE,
                        DublettenPruefungHandler.MAX_NACHHOLRUNDE)), 3);
        List<String> aufrufe = new ArrayList<>();
        var speichern = new DublettenPruefungSpeichern(null, null) {
            @Override
            public void nachFehlerEinreihen(Auftrag erhalten, UUID dokumentId, long runde) {
                aufrufe.add("einreihen");
            }
        };
        var post = (InhaberBenachrichtigung) Proxy.newProxyInstance(InhaberBenachrichtigung.class.getClassLoader(),
                new Class<?>[]{InhaberBenachrichtigung.class}, (proxy, methode, args) -> {
                    aufrufe.add("alarm");
                    return true;
                });

        new DublettenPruefungHandler(speichern, post).nachLetztemFehlversuch(auftrag, UUID.randomUUID());

        assertThat(aufrufe).isEmpty();
    }

    @Test
    void letzteAutomatischeRundeWirdEingereihtUndAngekündigt() {
        UUID id = UUID.randomUUID();
        Auftrag auftrag = new Auftrag(42, new MandantCode("urinet"), DublettenPruefung.TYP,
                new Nutzlast(Map.of("dokumentId", id, DublettenPruefungHandler.RUNDE, 1)), 3);
        List<String> aufrufe = new ArrayList<>();
        var speichern = new DublettenPruefungSpeichern(null, null) {
            @Override
            public void nachFehlerEinreihen(Auftrag erhalten, UUID dokumentId, long runde) {
                assertThat(runde).isEqualTo(DublettenPruefungHandler.MAX_NACHHOLRUNDE);
                aufrufe.add("einreihen");
            }
        };
        var post = (InhaberBenachrichtigung) Proxy.newProxyInstance(InhaberBenachrichtigung.class.getClassLoader(),
                new Class<?>[]{InhaberBenachrichtigung.class}, (proxy, methode, args) -> {
                    assertThat(methode.getName()).isEqualTo("dublettenPruefungFehlgeschlagen");
                    assertThat(args[2]).isEqualTo(true);
                    aufrufe.add("alarm");
                    return true;
                });

        new DublettenPruefungHandler(speichern, post).nachLetztemFehlversuch(auftrag, UUID.randomUUID());

        assertThat(aufrufe).containsExactly("einreihen", "alarm");
    }

    @Test
    void folgeauftragTraegtRundeInDerNutzlast() {
        UUID id = UUID.randomUUID();
        Auftrag auftrag = new Auftrag(42, new MandantCode("urinet"), DublettenPruefung.TYP,
                new Nutzlast(Map.of("dokumentId", id)), 3);
        Nutzlast[] eingereiht = new Nutzlast[1];
        AuftragService auftraege = new AuftragService(null, null, null, null) {
            @Override
            public OptionalLong offen(AuftragTyp typ, Optional<String> schluessel, boolean sperren) {
                return OptionalLong.empty();
            }

            @Override
            public boolean nachfolgerVorhanden(Auftrag vorgaenger, String schluessel) {
                return false;
            }

            @Override
            public long einreihen(AuftragTyp typ, Nutzlast nutzlast) {
                eingereiht[0] = nutzlast;
                return 43;
            }
        };

        new DublettenPruefungSpeichern(auftraege, null).nachFehlerEinreihen(auftrag, id, 1);

        assertThat(eingereiht[0].uuid("dokumentId")).contains(id);
        assertThat(eingereiht[0].zahl(DublettenPruefungHandler.RUNDE).orElseThrow()).isEqualTo(1);
        assertThat(eingereiht[0].zahl("vorgaenger")).hasValue(42);
    }
}
