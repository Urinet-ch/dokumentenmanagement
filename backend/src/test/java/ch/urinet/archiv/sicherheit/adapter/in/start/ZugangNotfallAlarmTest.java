package ch.urinet.archiv.sicherheit.adapter.in.start;

import ch.urinet.archiv.mandant.application.MandantDatenbank;
import ch.urinet.archiv.mandant.application.MandantRegister;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.InMemoryZugriffProtokoll;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.sicherheit.application.ZugangZustandCache;
import ch.urinet.archiv.verarbeitung.application.AbgleichAlarmQuelle;
import ch.urinet.archiv.verarbeitung.application.AlarmSpeicher;
import ch.urinet.archiv.verarbeitung.domain.Befund;
import io.agroal.api.AgroalDataSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import jakarta.transaction.TransactionSynchronizationRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class ZugangNotfallAlarmTest {
    @Inject AgroalDataSource datenbank;
    @Inject MandantDatenbank mandantDatenbank;
    @Inject MandantRegister register;
    @Inject ZugangZustandCache zustand;
    @Inject AlarmSpeicher speicher;
    @Inject AbgleichAlarmQuelle offeneAlarme;
    @Inject TransactionSynchronizationRegistry transaktionen;
    private final List<MandantCode> angelegteMandanten = new ArrayList<>();

    @AfterEach
    void mandantenDeaktivieren() throws Exception {
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement deaktivieren = verbindung.prepareStatement(
                     "update public.mandant set aktiv = false where code = ?")) {
            for (MandantCode code : angelegteMandanten) {
                deaktivieren.setString(1, code.wert());
                deaktivieren.executeUpdate();
            }
        }
    }

    @Test
    @Tag("spec-16")
    @Tag("req-10.1")
    void startalarmWirdJeMandantGespeichertGedrosseltUndNachRueckstellungErneutAusgeloest() throws Exception {
        MandantCode erster = mandant();
        MandantCode zweiter = mandant();
        List<Befund> mails = new ArrayList<>();
        var protokoll = new InMemoryZugriffProtokoll(e -> { });
        var fehler = new ZugangZustandStart(zustand, protokoll,
                ZugangStartTesthilfe.benachrichtigung(new ArrayList<>(), false),
                speicher, register, transaktionen, erster.wert(), "aus", "api", true);
        var aus = start(erster, "aus", mails, protokoll);
        var ausZweiter = start(zweiter, "aus", mails, protokoll);
        var ein = start(erster, "ein", mails, protokoll);

        QuarkusTransaction.requiringNew().run(() -> fehler.beimStart(null));
        QuarkusTransaction.requiringNew().run(() -> ein.beimStart(null));
        assertThat(offeneAlarme.offene(erster)).anySatisfy(b -> {
            assertThat(b.quelle()).isEqualTo(Befund.Quelle.ZUGANG);
            assertThat(b.gegenstand()).isEqualTo("landsperre");
        });
        Befund offen = offeneAlarme.offene(erster).stream()
                .filter(b -> b.quelle() == Befund.Quelle.ZUGANG).findFirst().orElseThrow();
        var anspruch = speicher.beanspruchen(erster, offen).orElseThrow();
        speicher.bestaetigen(erster, offen, anspruch);
        assertThat(offeneAlarme.offene(erster)).noneMatch(b -> b.quelle() == Befund.Quelle.ZUGANG);
        QuarkusTransaction.requiringNew().run(() -> aus.beimStart(null));
        QuarkusTransaction.requiringNew().run(() -> aus.beimStart(null));
        QuarkusTransaction.requiringNew().run(() -> ausZweiter.beimStart(null));
        assertThat(mails).hasSize(2).allSatisfy(b -> assertThat(b.gegenstand()).isEqualTo("landsperre"));
        assertThat(protokoll.eintraege()).hasSize(4);
        assertThat(offeneAlarme.offene(erster)).noneMatch(b -> b.quelle() == Befund.Quelle.ZUGANG);

        QuarkusTransaction.requiringNew().run(() -> ein.beimStart(null));
        QuarkusTransaction.requiringNew().run(() -> aus.beimStart(null));
        assertThat(mails).hasSize(3);
    }

    @Test
    void migrationsstartLaesstOffenenZugangsalarmUndProtokollUnberuehrt() throws Exception {
        MandantCode betreiber = mandant();
        Befund offen = new Befund(Befund.Quelle.ZUGANG, "version-" + UUID.randomUUID().toString().replace("-", ""),
                Befund.ZUGANG_GEAENDERT);
        speicher.vormerken(betreiber, offen);
        var protokoll = new InMemoryZugriffProtokoll(e -> { });
        var start = new ZugangZustandStart(zustand, protokoll,
                ZugangStartTesthilfe.benachrichtigung(new ArrayList<>()), speicher, register, transaktionen,
                betreiber.wert(), "aus", "migration", true);

        start.beimStart(null);

        assertThat(offeneAlarme.offene(betreiber)).extracting(Befund::schluessel)
                .contains(offen.schluessel());
        var anspruch = speicher.beanspruchen(betreiber, offen).orElseThrow();
        speicher.bestaetigen(betreiber, offen, anspruch);
        assertThat(protokoll.eintraege()).noneMatch(e -> e.eintrag().aktion() == ProtokollAktion.ZUGANG_NOTFALL);
    }

    private ZugangZustandStart start(MandantCode code, String landsperre, List<Befund> mails,
                                     InMemoryZugriffProtokoll protokoll) {
        return new ZugangZustandStart(zustand, protokoll, ZugangStartTesthilfe.benachrichtigung(mails),
                speicher, register, transaktionen, code.wert(), landsperre, "api", true);
    }

    private MandantCode mandant() throws Exception {
        MandantCode code = new MandantCode("zugangtest-" + UUID.randomUUID().toString().substring(0, 8));
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement einfuegen = verbindung.prepareStatement(
                     "insert into public.mandant (code, name, schema_name, bucket, aktiv) values (?, ?, ?, ?, true)")) {
            einfuegen.setString(1, code.wert());
            einfuegen.setString(2, "Test");
            einfuegen.setString(3, code.schema());
            einfuegen.setString(4, code.wert());
            einfuegen.executeUpdate();
        }
        angelegteMandanten.add(code);
        mandantDatenbank.schemaAnlegen(code.schema());
        return code;
    }
}
