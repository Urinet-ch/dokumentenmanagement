package ch.urinet.archiv.mandant.application;

import ch.urinet.archiv.mandant.domain.MandantCode;
import jakarta.enterprise.context.control.RequestContextController;
import jakarta.enterprise.inject.Instance;
import jakarta.transaction.Status;
import jakarta.transaction.TransactionManager;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Mandant nur aus der Anmeldung, Schema nur aus dem Register (Req 1.2, 1.3). */
class MandantAufloesungTest {

    private static final MandantVerzeichnis REGISTER =
            code -> Optional.ofNullable(Map.of("urinet", "m_urinet").get(code.wert()));

    private static MandantAufloesung mit(MandantAusAnmeldung.Ergebnis ergebnis) {
        MandantAusAnmeldung anmeldung = () -> ergebnis;
        return new MandantAufloesung(new MandantKontext(null, anmeldung, null), anmeldung, REGISTER);
    }

    @Test
    void abweichendesRegisterSchemaWirdVerweigert() {
        MandantVerzeichnis anderesSchema = code -> Optional.of("abweichend");
        MandantAusAnmeldung anmeldung = () -> new MandantAusAnmeldung.Gueltig(new MandantCode("urinet"));
        MandantAufloesung aufloesung =
                new MandantAufloesung(new MandantKontext(null, anmeldung, null), anmeldung, anderesSchema);

        assertThatThrownBy(aufloesung::schema)
                .isInstanceOf(MandantVerweigert.class)
                .hasMessage("Mandant unbekannt oder inaktiv");
        assertThatThrownBy(aufloesung::pruefen)
                .isInstanceOf(MandantVerweigert.class)
                .hasMessage("Mandant unbekannt oder inaktiv");
    }

    @Test
    void korrektesRegisterSchemaWirdAkzeptiert() {
        MandantAusAnmeldung anmeldung = () -> new MandantAusAnmeldung.Gueltig(new MandantCode("urinet"));
        MandantAufloesung aufloesung = new MandantAufloesung(new MandantKontext(null, anmeldung, null), anmeldung,
                code -> Optional.of(code.schema()));

        assertThat(aufloesung.schema()).isEqualTo("m_urinet");
        assertThat(aufloesung.pruefen()).isEqualTo(new MandantCode("urinet"));
    }

    @Test
    @Tag("spec-01")
    @Tag("teilnachweis-1.3")
    void fremdesRegistriertesSchemaWirdInBeidenRichtungenVerweigert() {
        MandantCode urinet = new MandantCode("urinet");
        MandantCode vhf = new MandantCode("vhf-gsk");
        for (MandantCode[] paar : new MandantCode[][] {{urinet, vhf}, {vhf, urinet}}) {
            MandantAusAnmeldung anmeldung = () -> new MandantAusAnmeldung.Gueltig(paar[0]);
            MandantAufloesung aufloesung = new MandantAufloesung(new MandantKontext(null, anmeldung, null),
                    anmeldung, code -> Optional.of(paar[1].schema()));

            assertThatThrownBy(aufloesung::schema).isInstanceOf(MandantVerweigert.class);
            assertThatThrownBy(aufloesung::pruefen).isInstanceOf(MandantVerweigert.class);
        }
    }

    @Test
    void abweichendesProvisionierungsschemaWirdVerweigert() {
        MandantAusAnmeldung anmeldung = () -> new MandantAusAnmeldung.Anonym();
        MandantKontext kontext = kontext(anmeldung);
        MandantVerzeichnis verzeichnis = new MandantVerzeichnis() {
            @Override
            public Optional<String> aktivesSchema(MandantCode code) {
                return Optional.empty();
            }

            @Override
            public Optional<String> schemaInProvisionierung(MandantCode code) {
                return Optional.of("abweichend");
            }
        };
        MandantAufloesung aufloesung = new MandantAufloesung(kontext, anmeldung, verzeichnis);

        assertThatThrownBy(() -> kontext.zurProvisionierung(new MandantCode("urinet"), aufloesung::schema))
                .isInstanceOf(MandantVerweigert.class)
                .hasMessage("Mandant unbekannt oder inaktiv");
    }

    @Test
    void korrektesProvisionierungsschemaWirdAkzeptiert() {
        MandantAusAnmeldung anmeldung = () -> new MandantAusAnmeldung.Anonym();
        MandantKontext kontext = kontext(anmeldung);
        MandantAufloesung aufloesung = new MandantAufloesung(kontext, anmeldung, new MandantVerzeichnis() {
            @Override
            public Optional<String> aktivesSchema(MandantCode code) {
                return Optional.empty();
            }

            @Override
            public Optional<String> schemaInProvisionierung(MandantCode code) {
                return Optional.of(code.schema());
            }
        });

        kontext.zurProvisionierung(new MandantCode("urinet"),
                () -> assertThat(aufloesung.schema()).isEqualTo("m_urinet"));
    }

    @Test
    void abweichendesKontextSchemaWirdVerweigert() {
        MandantAusAnmeldung anmeldung = () -> new MandantAusAnmeldung.Anonym();
        MandantKontext kontext = kontext(anmeldung);
        MandantAufloesung aufloesung = new MandantAufloesung(kontext, anmeldung,
                code -> Optional.of("abweichend"));

        assertThatThrownBy(() -> kontext.mit(new MandantCode("urinet"), aufloesung::ausKontext))
                .isInstanceOf(MandantVerweigert.class)
                .hasMessage("Mandant unbekannt oder inaktiv");
    }

    @Test
    void korrektesKontextSchemaWirdAkzeptiert() {
        MandantAusAnmeldung anmeldung = () -> new MandantAusAnmeldung.Anonym();
        MandantKontext kontext = kontext(anmeldung);
        MandantAufloesung aufloesung = new MandantAufloesung(kontext, anmeldung,
                code -> Optional.of(code.schema()));

        kontext.mit(new MandantCode("urinet"), () ->
                assertThat(aufloesung.ausKontext()).isEqualTo(new MandantCode("urinet")));
    }

    @Test
    @Tag("spec-01")
    @Tag("teilnachweis-1.6")
    void kontextUndAnmeldungMuessenBeiJedemMandantenUebereinstimmen() {
        MandantCode urinet = new MandantCode("urinet");
        MandantCode vhf = new MandantCode("vhf-gsk");
        AtomicReference<MandantAusAnmeldung.Ergebnis> ergebnis =
                new AtomicReference<>(new MandantAusAnmeldung.Anonym());
        MandantAusAnmeldung anmeldung = ergebnis::get;
        MandantKontext kontext = kontext(anmeldung);
        MandantAufloesung aufloesung = new MandantAufloesung(kontext, anmeldung,
                code -> Optional.of(code.schema()));

        for (MandantCode[] paar : new MandantCode[][] {{urinet, vhf}, {vhf, urinet}}) {
            kontext.mit(paar[0], () -> {
                assertThat(aufloesung.schema()).isEqualTo(paar[0].schema());
                ergebnis.set(new MandantAusAnmeldung.Gueltig(paar[1]));
                assertThatThrownBy(aufloesung::schema).isInstanceOf(MandantVerweigert.class);
                assertThatThrownBy(aufloesung::ausKontext).isInstanceOf(MandantVerweigert.class);
                ergebnis.set(new MandantAusAnmeldung.Anonym());
                assertThat(aufloesung.ausKontext()).isEqualTo(paar[0]);
            });
            assertThat(kontext.aktuell()).isEmpty();
        }
    }

    @Test
    void ohneAnmeldungKeinMandantenSchema() {
        assertThat(mit(new MandantAusAnmeldung.Anonym()).schema()).isEqualTo(MandantAufloesung.OHNE_MANDANT);
        assertThatThrownBy(() -> mit(new MandantAusAnmeldung.Anonym()).pruefen()).isInstanceOf(MandantVerweigert.class);
    }

    @Test
    void ungueltigUnbekanntOderInaktivWirdVerweigert() {
        assertThatThrownBy(() -> mit(new MandantAusAnmeldung.Ungueltig()).schema()).isInstanceOf(MandantVerweigert.class);
        // inaktive Mandanten liefert das Register nicht (select … where aktiv)
        assertThatThrownBy(() -> mit(new MandantAusAnmeldung.Gueltig(new MandantCode("vhf-gsk"))).schema())
                .isInstanceOf(MandantVerweigert.class);
        assertThatThrownBy(() -> mit(new MandantAusAnmeldung.Gueltig(new MandantCode("vhf-gsk"))).pruefen())
                .isInstanceOf(MandantVerweigert.class);
    }

    private static MandantKontext kontext(MandantAusAnmeldung anmeldung) {
        RequestContextController kontroll = proxy(RequestContextController.class, (ziel, methode, argumente) ->
                methode.getName().equals("activate"));
        @SuppressWarnings("unchecked")
        Instance<RequestContextController> kontrollen = proxy(Instance.class, (ziel, methode, argumente) ->
                methode.getName().equals("get") ? kontroll : null);
        TransactionManager transaktionen = proxy(TransactionManager.class, (ziel, methode, argumente) ->
                methode.getName().equals("getStatus") ? Status.STATUS_NO_TRANSACTION : null);
        return new MandantKontext(kontrollen, anmeldung, transaktionen);
    }

    private static <T> T proxy(Class<T> typ, java.lang.reflect.InvocationHandler handler) {
        return typ.cast(Proxy.newProxyInstance(typ.getClassLoader(), new Class<?>[]{typ}, handler));
    }
}
