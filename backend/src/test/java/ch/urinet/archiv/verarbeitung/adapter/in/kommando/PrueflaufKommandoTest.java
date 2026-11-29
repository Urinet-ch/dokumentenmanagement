package ch.urinet.archiv.verarbeitung.adapter.in.kommando;

import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantRegister;
import ch.urinet.archiv.mandant.domain.Mandant;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.PrueflaufHandler;
import ch.urinet.archiv.verarbeitung.application.PrueflaufRegister.Zaehler;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

class PrueflaufKommandoTest {

    private static final MandantCode CODE = new MandantCode("probe");
    private static final UUID ID = UUID.fromString("0b6f0a52-6d1e-4f43-9a8e-3a2d5c0e7f11");
    private static final List<String> AUFRUF = List.of("prueflauf", "--mandant", "probe");
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void parstNurVollstaendigenAufruf() {
        assertThat(PrueflaufKommando.lesen(AUFRUF)).contains(CODE);
        assertThat(PrueflaufKommando.lesen(List.of("prueflauf", "--mandant"))).isEmpty();
        assertThat(PrueflaufKommando.lesen(List.of("prueflauf", "--mandant", "../"))).isEmpty();
    }

    @Test
    void ausgabeUndExitUnterscheidenAbweichungUndTechnischenFehler() throws Exception {
        for (int exit : List.of(0, 1, 3)) {
            Zaehler zaehler = new Zaehler(2, 2, 1, 0, 1, exit == 0 ? 0 : 1);
            var ergebnis = new PrueflaufHandler.ErgebnisProbe(ID, zaehler, exit == 3);
            var kommando = kommando("P", ergebnis);
            ByteArrayOutputStream aus = new ByteArrayOutputStream();
            ByteArrayOutputStream fehler = new ByteArrayOutputStream();
            assertThat(kommando.ausfuehren(AUFRUF, stream(aus), stream(fehler))).isEqualTo(exit);
            var antwort = json.readTree(aus.toString(StandardCharsets.UTF_8));
            assertThat(antwort.size()).isEqualTo(2);
            assertThat(antwort.get("laufId").asText()).isEqualTo(ID.toString());
            assertThat(antwort.get("zaehler").get("abweichungen").asInt()).isEqualTo(zaehler.abweichungen());
            assertThat(fehler.toString(StandardCharsets.UTF_8)).isEmpty();
        }
    }

    @Test
    void andereStufeBrichtVorRegisterzugriffAb() {
        var kommando = kommando("B", null);
        ByteArrayOutputStream fehler = new ByteArrayOutputStream();
        assertThat(kommando.ausfuehren(AUFRUF, stream(new ByteArrayOutputStream()), stream(fehler))).isEqualTo(3);
        assertThat(fehler.toString(StandardCharsets.UTF_8)).contains("Stufe P");
    }

    private PrueflaufKommando kommando(String stufe, PrueflaufHandler.ErgebnisProbe ergebnis) {
        PrueflaufHandler handler = new PrueflaufHandler(null, null, null, null, Optional.of("P"),
                Optional.empty(), Optional.empty(), 100, 500, 5) {
            @Override
            public ErgebnisProbe probe(MandantCode mandant) {
                assertThat(mandant).isEqualTo(CODE);
                return ergebnis;
            }
        };
        MandantKontext kontext = new MandantKontext(null, null, null) {
            @Override
            public <T> T mit(MandantCode code, Supplier<T> arbeit) {
                assertThat(code).isEqualTo(CODE);
                return arbeit.get();
            }
        };
        MandantRegister register = (MandantRegister) Proxy.newProxyInstance(MandantRegister.class.getClassLoader(),
                new Class<?>[]{MandantRegister.class}, (proxy, methode, args) -> {
                    if (methode.getName().equals("aktive")) {
                        return List.of(new Mandant(CODE, "Probe", "probe", "probe", null, true));
                    }
                    throw new AssertionError("Unerwarteter Registerzugriff");
                });
        return new PrueflaufKommando(handler, kontext, register, json, Optional.of(stufe));
    }

    private static PrintStream stream(ByteArrayOutputStream aus) {
        return new PrintStream(aus, true, StandardCharsets.UTF_8);
    }
}
