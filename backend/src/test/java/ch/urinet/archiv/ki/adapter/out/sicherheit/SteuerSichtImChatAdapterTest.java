package ch.urinet.archiv.ki.adapter.out.sicherheit;

import ch.urinet.archiv.benutzer.application.IdentitaetsDienst;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.dokumentart.domain.Vertraulichkeit;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.ki.application.chat.SteuerfreigabenImChat;
import ch.urinet.archiv.ki.application.chat.SteuerUebersicht;
import ch.urinet.archiv.ki.application.chat.WerkzeugKontext;
import ch.urinet.archiv.ki.application.chat.WerkzeugDaten;
import ch.urinet.archiv.ki.application.chat.WerkzeugTransaktion;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.steuerunterlagen.application.JahresfreigabeVerwaltung;
import ch.urinet.archiv.steuer.application.SteuerChatAbfrage;
import ch.urinet.archiv.steuer.application.SteuerkategorienAbfrage;
import ch.urinet.archiv.steuer.domain.SteuerKategorie;
import io.agroal.api.AgroalDataSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.enterprise.context.control.ActivateRequestContext;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.UUID;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@QuarkusTest
class SteuerSichtImChatAdapterTest {
    @Inject SteuerSichtImChatAdapter adapter;
    @Inject CurrentIdentityAssociation identitaeten;
    @Inject MandantProvisionierung provisionierung;
    @Inject AgroalDataSource datenbank;
    @Inject MandantKontext kontext;
    @Inject JahresfreigabeVerwaltung freigaben;
    @Inject SteuerfreigabenImChat angebot;
    @Inject SteuerChatAbfrage abfrage;
    @Inject WerkzeugTransaktion transaktion;
    @Inject WerkzeugDaten daten;
    @Inject IdentitaetsDienst identitaet;

    @Test
    @ActivateRequestContext
    void stelltBisherigeIdentitaetAuchNachVerweigerungWiederHer() throws Exception {
        try (Connection c = datenbank.getConnection();
             PreparedStatement s = c.prepareStatement("select 1 from public.mandant where code = 'urinet'");
             var r = s.executeQuery()) {
            if (!r.next()) provisionierung.anlegen("urinet", null, null);
        }
        SecurityIdentity vorher = QuarkusSecurityIdentity.builder()
                .setPrincipal(() -> "inhaber")
                .addRole("inhaber")
                .addAttribute("mandant", "urinet")
                .build();
        identitaeten.setIdentity(vorher);

        QuarkusTransaction.requiringNew().run(() -> adapter.pruefen(2026, new Benutzer("inhaber", Rolle.INHABER)));
        assertThat(identitaeten.getIdentity()).isSameAs(vorher);

        assertThatThrownBy(() -> QuarkusTransaction.requiringNew()
                .run(() -> adapter.pruefen(2026, new Benutzer("anderer-benutzer", Rolle.INHABER))))
                .isInstanceOf(IllegalStateException.class);
        assertThat(identitaeten.getIdentity()).isSameAs(vorher);

        SecurityIdentity treuhand = QuarkusSecurityIdentity.builder().setPrincipal(() -> "treuhand")
                .addRole("treuhaender").addAttribute("mandant", "urinet").build();
        identitaeten.setIdentity(treuhand);
        assertThatThrownBy(() -> QuarkusTransaction.requiringNew()
                .run(() -> adapter.pruefen(2026, new Benutzer("treuhand", Rolle.TREUHAENDER))))
                .isInstanceOf(FachFehler.class);
        assertThat(identitaeten.getIdentity()).isSameAs(treuhand);
    }

    @Test
    void chatThreadVerwendetMandantUndAktuelleFreigabe() throws Exception {
        MandantCode mandant = new MandantCode("urinet");
        try (Connection c = datenbank.getConnection();
             PreparedStatement s = c.prepareStatement("select 1 from public.mandant where code = 'urinet'");
             var r = s.executeQuery()) {
            if (!r.next()) provisionierung.anlegen("urinet", null, null);
        }
        String suffix = UUID.randomUUID().toString();
        String id = identitaet.anlegen("urinet",
                new IdentitaetsDienst.Neuanlage("test-" + suffix, "test-" + suffix + "@example.invalid",
                        "Test", "Treuhänder"), Rolle.TREUHAENDER);
        Benutzer treuhand = new Benutzer(id, Rolle.TREUHAENDER);
        Benutzer inhaber = new Benutzer("synthetischer-inhaber", Rolle.INHABER);
        try {
            CompletableFuture.runAsync(() -> kontext.mit(mandant, () -> {
                assertThat(QuarkusTransaction.requiringNew().call(() -> angebot.hatAktiveFreigabe(id))).isFalse();
                assertThatThrownBy(() -> QuarkusTransaction.requiringNew().run(() -> adapter.pruefen(9998, treuhand)))
                        .isInstanceOf(FachFehler.class);
                freigaben.freigeben(inhaber, mandant, 9998, id);
                assertThat(QuarkusTransaction.requiringNew().call(() -> angebot.hatAktiveFreigabe(id))).isTrue();
                QuarkusTransaction.requiringNew().run(() -> adapter.pruefen(9998, treuhand));
                SteuerkategorienAbfrage kategorien = new SteuerkategorienAbfrage() {
                    @Override public boolean steuerfunktionAktiv() { return true; }
                    @Override public java.util.List<SteuerKategorie> aktiveKategorien() { return java.util.List.of(); }
                    @Override public Optional<SteuerKategorie> aktiveKategorie(String code) { return Optional.empty(); }
                    @Override public Optional<Vertraulichkeit> mindestVertraulichkeit(String code) {
                        return Optional.empty();
                    }
                };
                var werkzeug = new SteuerUebersicht(adapter, kategorien, abfrage, transaktion, daten);
                assertThat(werkzeug.laden(WerkzeugKontext.fuer(mandant, treuhand, null), 9998, null).treffer())
                        .isEmpty();
                assertThatThrownBy(() -> QuarkusTransaction.requiringNew().run(() -> adapter.pruefen(9997, treuhand)))
                        .isInstanceOf(FachFehler.class);
                freigaben.widerrufen(inhaber, mandant, 9998, id);
                assertThat(QuarkusTransaction.requiringNew().call(() -> angebot.hatAktiveFreigabe(id))).isFalse();
                assertThatThrownBy(() -> QuarkusTransaction.requiringNew().run(() -> adapter.pruefen(9998, treuhand)))
                        .isInstanceOf(FachFehler.class);
            })).get(1, TimeUnit.MINUTES);
        } finally {
            identitaet.loeschen("urinet", id);
            try (Connection c = datenbank.getConnection()) {
                c.setAutoCommit(false);
                try (var s = c.createStatement()) {
                    s.execute("set local session_replication_role = replica");
                    try (PreparedStatement p = c.prepareStatement(
                            "delete from m_urinet.steuer_jahresfreigabe where treuhaender_id = ?")) {
                        p.setString(1, id);
                        p.executeUpdate();
                    }
                    c.commit();
                } catch (Exception e) {
                    c.rollback();
                    throw e;
                }
            }
        }
    }
}
