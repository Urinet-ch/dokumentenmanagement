package ch.urinet.archiv.integration.adapter.in.kommando;

import ch.urinet.archiv.integration.application.mail.MailEinrichten;
import ch.urinet.archiv.integration.application.mail.SammelpostfachEinrichten;
import ch.urinet.archiv.integration.domain.mail.Postfach;
import ch.urinet.archiv.mandant.application.MandantRegister;
import ch.urinet.archiv.mandant.domain.Mandant;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.InMemoryZugriffProtokoll;
import ch.urinet.archiv.protokoll.domain.Benutzerangaben;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MailKommandoTransaktionTest {
    @Test
    void postfachUndSammelpostfachWerdenMandantenbezogenOhneInhalteProtokolliert() {
        InMemoryZugriffProtokoll protokoll = new InMemoryZugriffProtokoll(e -> { });
        MailKommandoTransaktion transaktion = transaktion(protokoll);
        transaktion.einrichten("probe", "synthetisch", Postfach.STANDARD_PORT, "synthetisch",
                "synthetischer Wert", List.of());
        transaktion.sammelpostfachEinrichten("synthetisch", Postfach.STANDARD_PORT, "synthetisch",
                "synthetischer Wert");

        assertThat(protokoll.eintraege()).hasSize(3).allSatisfy(e -> {
            assertThat(e.eintrag().benutzer()).contains(Benutzerangaben.SYSTEM_KOMMANDO);
            assertThat(e.eintrag().aktion()).isEqualTo(ProtokollAktion.KONFIGURATION_AENDERN);
            assertThat(e.eintrag().details().toString()).doesNotContain("synthetisch");
        });
        assertThat(protokoll.eintraege()).extracting(e -> e.mandant().orElseThrow().wert())
                .containsExactly("probe", "probe", "zweiter");
    }

    @Test
    void protokollfehlerWirdWeitergegeben() {
        MailKommandoTransaktion transaktion = transaktion(new InMemoryZugriffProtokoll(e -> {
            throw new IllegalStateException("Protokoll nicht verfügbar");
        }));
        assertThatThrownBy(() -> transaktion.einrichten("probe", "synthetisch", Postfach.STANDARD_PORT,
                "synthetisch", "synthetisch", List.of())).isInstanceOf(IllegalStateException.class);
    }

    private MailKommandoTransaktion transaktion(InMemoryZugriffProtokoll protokoll) {
        MailEinrichten mail = new MailEinrichten(null, null, null) {
            @Override
            public void einrichten(String code, String host, int port, String benutzer, String passwort,
                                   List<String> absender) { }
        };
        SammelpostfachEinrichten sammel = new SammelpostfachEinrichten(null, null) {
            @Override
            public void einrichten(String host, int port, String benutzer, String passwort) { }
        };
        MandantRegister mandanten = (MandantRegister) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{MandantRegister.class}, (proxy, methode, args) -> {
                    if (methode.getName().equals("aktive")) {
                        return List.of(mandant("probe"), mandant("zweiter"));
                    }
                    throw new UnsupportedOperationException(methode.getName());
                });
        return new MailKommandoTransaktion(mail, sammel, mandanten, protokoll);
    }

    private Mandant mandant(String code) {
        return new Mandant(new MandantCode(code), "", "", "", null, true);
    }
}
