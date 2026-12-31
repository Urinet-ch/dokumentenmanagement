package ch.urinet.archiv.importe.application.quelle;

import ch.urinet.archiv.importe.domain.quelle.LaufArt;
import ch.urinet.archiv.importe.domain.quelle.QuellLauf;
import ch.urinet.archiv.importe.domain.quelle.QuellLaufStatus;
import ch.urinet.archiv.importe.domain.quelle.Quelle;
import ch.urinet.archiv.importe.domain.quelle.QuellenStatus;
import ch.urinet.archiv.importe.domain.quelle.QuellenTyp;
import ch.urinet.archiv.importe.domain.quelle.Zaehler;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class QuellLaufZuordnungJahreswechselTest {

    @Test
    void automatischerLaufWechseltBeimZuercherTageswechsel() {
        UUID quelleId = UUID.randomUUID();
        UUID alterLaufId = UUID.randomUUID();
        Quelle quelle = new Quelle(quelleId, "probe", "Probe", QuellenTyp.ORDNER, "{}", QuellenStatus.LAUFEND,
                Optional.empty(), false, Optional.empty(), 1, Optional.empty());
        QuellLauf alterLauf = new QuellLauf(alterLaufId, quelleId, quelle.code(), LaufArt.AUTOMATISCH,
                QuellLaufStatus.LAEUFT, new Zaehler(0, 0, 0, 0, 0, 0), List.of(), Optional.empty(),
                Instant.parse("2026-12-31T22:00:00Z"), Optional.empty());
        Instant neuerTagBeginn = Instant.parse("2027-01-01T03:30:00Z");
        QuellLauf neuerLauf = new QuellLauf(UUID.randomUUID(), quelleId, quelle.code(), LaufArt.AUTOMATISCH,
                QuellLaufStatus.LAEUFT, new Zaehler(0, 0, 0, 0, 0, 0), List.of(), Optional.empty(),
                neuerTagBeginn, Optional.empty());

        for (String jetzt : new String[]{
                "2026-12-31T22:30:00Z", "2026-12-31T22:59:00Z", "2026-12-31T23:00:00Z",
                "2026-12-31T23:30:00Z",
                "2026-12-31T23:59:00Z", "2027-01-01T00:00:00Z", "2027-01-01T00:30:00Z"}) {
            boolean neuerTag = !jetzt.startsWith("2026-12-31T22:");
            AtomicInteger beendet = new AtomicInteger();
            AtomicInteger angelegt = new AtomicInteger();
            QuellenRegister register = register((proxy, methode, args) -> switch (methode.getName()) {
                case "finde" -> Optional.of(quelle);
                case "laufenderLauf" -> Optional.of(alterLauf);
                case "laufBeenden" -> {
                    beendet.incrementAndGet();
                    yield alterLauf;
                }
                case "laufAnlegen" -> {
                    angelegt.incrementAndGet();
                    yield neuerLauf;
                }
                default -> throw new AssertionError(methode.getName());
            });
            QuellLaufZuordnung zuordnung = new QuellLaufZuordnung(register,
                    Clock.fixed(Instant.parse(jetzt), ZoneOffset.UTC));

            assertThat(zuordnung.bestimmen(quelle.code(), null))
                    .as(jetzt)
                    .contains(new QuellLaufZuordnung.Ziel(neuerTag ? neuerLauf.id() : alterLauf.id(),
                            quelle.typ().dokumentQuelle()));
            assertThat(beendet.get()).as(jetzt).isEqualTo(neuerTag ? 1 : 0);
            assertThat(angelegt.get()).as(jetzt).isEqualTo(neuerTag ? 1 : 0);
        }
    }

    private static QuellenRegister register(InvocationHandler handler) {
        return QuellenRegister.class.cast(Proxy.newProxyInstance(QuellenRegister.class.getClassLoader(),
                new Class<?>[]{QuellenRegister.class}, handler));
    }
}
