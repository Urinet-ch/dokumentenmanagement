package ch.urinet.archiv.verarbeitung.adapter.in.kommando;

import ch.urinet.archiv.gemeinsam.LogMitschnitt;
import ch.urinet.archiv.mandant.application.MandantRegister;
import ch.urinet.archiv.mandant.domain.Mandant;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.PrueflaufHandler;
import ch.urinet.archiv.verarbeitung.application.PrueflaufManuell;
import ch.urinet.archiv.verarbeitung.application.PrueflaufProbe;
import ch.urinet.archiv.verarbeitung.application.PrueflaufSperre;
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
            for (String stufe : List.of("P", "B")) {
                Zaehler zaehler = new Zaehler(2, 2, 1, 0, 1, exit == 0 ? 0 : 1);
                var ergebnis = new PrueflaufHandler.ErgebnisProbe(ID, zaehler, exit == 3);
                var kommando = kommando(stufe, ergebnis);
                ByteArrayOutputStream aus = new ByteArrayOutputStream();
                ByteArrayOutputStream fehler = new ByteArrayOutputStream();
                assertThat(kommando.ausfuehren(AUFRUF, stream(aus), stream(fehler))).isEqualTo(exit);
                var antwort = json.readTree(aus.toString(StandardCharsets.UTF_8));
                assertThat(antwort.size()).isEqualTo(2);
                assertThat(antwort.get("laufId").asText()).isEqualTo(ID.toString());
                assertThat(antwort.get("zaehler").get("abweichungen").asInt()).isEqualTo(zaehler.abweichungen());
                if (exit == 3 && stufe.equals("B")) {
                    assertThat(fehler.toString(StandardCharsets.UTF_8)).contains("Bericht");
                } else {
                    assertThat(fehler.toString(StandardCharsets.UTF_8)).isEmpty();
                }
            }
        }
    }

    @Test
    void belegteSperreWirdVerstaendlichGemeldet() {
        var kommando = kommando("B", null);
        ByteArrayOutputStream fehler = new ByteArrayOutputStream();
        assertThat(kommando.ausfuehren(AUFRUF, stream(new ByteArrayOutputStream()), stream(fehler))).isEqualTo(3);
        assertThat(fehler.toString(StandardCharsets.UTF_8)).contains("Prüflauf").contains("bereits");
    }

    @Test
    void abbruchProtokolliertDieUrsachenketteOhneMeldungen() {
        var kommando = kommando("B", null,
                new IllegalStateException("Testwert", new IllegalArgumentException("weiterer Testwert")));
        try (LogMitschnitt log = LogMitschnitt.starten()) {
            assertThat(kommando.ausfuehren(AUFRUF, stream(new ByteArrayOutputStream()),
                    stream(new ByteArrayOutputStream()))).isEqualTo(3);
            assertThat(log.volltext()).contains("java.lang.IllegalStateException <- java.lang.IllegalArgumentException")
                    .doesNotContain("Testwert");
        }
    }

    private PrueflaufKommando kommando(String stufe, PrueflaufHandler.ErgebnisProbe ergebnis) {
        return kommando(stufe, ergebnis, null);
    }

    private PrueflaufKommando kommando(String stufe, PrueflaufHandler.ErgebnisProbe ergebnis,
                                       RuntimeException fehler) {
        PrueflaufProbe prueflauf = new PrueflaufProbe(null, null) {
            @Override
            public PrueflaufHandler.ErgebnisProbe ausfuehren(MandantCode mandant) {
                assertThat(mandant).isEqualTo(CODE);
                return ergebnis;
            }
        };
        PrueflaufManuell manuell = new PrueflaufManuell(null, null, null, null) {
            @Override
            public PrueflaufHandler.ErgebnisProbe ausfuehren(MandantCode mandant) {
                assertThat(mandant).isEqualTo(CODE);
                if (fehler != null) {
                    throw fehler;
                }
                if (ergebnis == null) {
                    throw new PrueflaufSperre.Belegt();
                }
                return ergebnis;
            }
        };
        MandantRegister register = (MandantRegister) Proxy.newProxyInstance(MandantRegister.class.getClassLoader(),
                new Class<?>[]{MandantRegister.class}, (proxy, methode, args) -> {
                    if (methode.getName().equals("aktive")) {
                        return List.of(new Mandant(CODE, "Probe", "probe", "probe", null, true));
                    }
                    throw new AssertionError("Unerwarteter Registerzugriff");
                });
        return new PrueflaufKommando(prueflauf, manuell, register, json, Optional.of(stufe));
    }

    private static PrintStream stream(ByteArrayOutputStream aus) {
        return new PrintStream(aus, true, StandardCharsets.UTF_8);
    }
}
