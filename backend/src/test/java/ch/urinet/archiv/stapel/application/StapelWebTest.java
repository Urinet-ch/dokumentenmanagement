package ch.urinet.archiv.stapel.application;

import ch.urinet.archiv.konfiguration.application.KonfigurationLesen;
import ch.urinet.archiv.konfiguration.domain.Konfiguration;
import ch.urinet.archiv.konfiguration.domain.SteuerKonfiguration;
import ch.urinet.archiv.konfiguration.domain.SteuerMandantenart;
import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.mandant.application.MandantAusAnmeldung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.stapel.adapter.out.pdf.PdfBoxStapelSeitenbild;
import ch.urinet.archiv.stapel.adapter.out.persistence.PanacheStapelTrennungSpeicher;
import ch.urinet.archiv.stapel.adapter.out.persistence.PanacheStapelWebSpeicher;
import ch.urinet.archiv.stapel.adapter.out.s3.AblageStapelOriginalPort;
import ch.urinet.archiv.stapel.domain.AnalysierteSeite;
import ch.urinet.archiv.stapel.domain.StapelTrenner;
import ch.urinet.archiv.sicherheit.application.Sichtbarkeit;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusMock;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.nio.file.Files;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class StapelWebTest {

    @Inject StapelWeb web;

    @Test
    void rendertDieVorschauAusserhalbDerDatenbanktransaktion() throws Exception {
        UUID stapelId = UUID.randomUUID();
        UUID dokumentId = UUID.randomUUID();
        StapelWebSpeicher.Protokoll protokoll = new StapelWebSpeicher.Protokoll(
                new StapelWebSpeicher.Zusammenfassung(stapelId, "STAPEL", "ANGEHALTEN", Instant.EPOCH,
                        "a".repeat(64), 100, 1, 1, 0, 0, 0, 1, true),
                List.of(new StapelWebSpeicher.Seite(1, "INHALT", false, dokumentId, 1)),
                List.of(new StapelWebSpeicher.Dokument(dokumentId, 1, 1)), List.of());
        StapelWebSpeicher speicher = new PanacheStapelWebSpeicher(null, null, null) {
            @Override public Optional<Protokoll> lesen(UUID id) {
                assertThat(QuarkusTransaction.isActive()).isTrue();
                return Optional.of(protokoll);
            }
        };
        StapelTrennungSpeicher trennung = new PanacheStapelTrennungSpeicher(
                null, Duration.ofSeconds(1), Duration.ofSeconds(1)) {
            @Override public Optional<Stapel> laden(UUID id) {
                return Optional.of(new Stapel(id, StapelTrenner.Profil.STAPEL, "ANGEHALTEN", "key", "version",
                        "a".repeat(64), 100,
                        List.of(new AnalysierteSeite(1, AnalysierteSeite.Typ.INHALT, null, BigDecimal.ZERO))));
            }
        };
        MandantCode code = new MandantCode("urinet");
        MandantAufloesung mandant = new MandantAufloesung(null,
                () -> new MandantAusAnmeldung.Gueltig(code), aktiv -> Optional.of(aktiv.schema()));
        StapelOriginalPort originalPort = new AblageStapelOriginalPort(null) {
            @Override public void nachArbeitsdateiKopieren(MandantCode mandantCode,
                                                           StapelTrennungSpeicher.Stapel stapel, Path ziel)
                    throws java.io.IOException {
                Files.writeString(ziel, "original");
            }
        };
        StapelSeitenbildPort seitenbild = new PdfBoxStapelSeitenbild() {
            @Override public byte[] png(Original original, int nummer) throws java.io.IOException {
                assertThat(QuarkusTransaction.isActive()).isFalse();
                assertThat(Files.readString(original.laden())).isEqualTo("original");
                return new byte[]{1, 2, 3};
            }
        };
        QuarkusMock.installMockForType(speicher, StapelWebSpeicher.class);
        QuarkusMock.installMockForType(trennung, StapelTrennungSpeicher.class);
        QuarkusMock.installMockForType(originalPort, StapelOriginalPort.class);
        QuarkusMock.installMockForType(seitenbild, StapelSeitenbildPort.class);
        QuarkusMock.installMockForType(mandant, MandantAufloesung.class);

        assertThat(web.vorschau(stapelId, 1, new Benutzer("probe", Rolle.INHABER)))
                .hasValueSatisfying(vorschau -> assertThat(vorschau.bild()).containsExactly(1, 2, 3));
    }

    @Test
    void prueftAlleDokumenteDerStapelSeiteGemeinsamUndVerbirgtGesperrteStapel() {
        UUID sichtbar1 = UUID.randomUUID();
        UUID sichtbar2 = UUID.randomUUID();
        UUID sichtbar3 = UUID.randomUUID();
        UUID gesperrt = UUID.randomUUID();
        StapelWebSpeicher.Protokoll vollstaendigSichtbar = protokoll(UUID.randomUUID(), sichtbar1, sichtbar2);
        StapelWebSpeicher.Protokoll teilweiseGesperrt = protokoll(
                UUID.randomUUID(), sichtbar3, gesperrt);
        StapelWebSpeicher.Protokoll unvollstaendig = unvollstaendig(protokoll(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID()));
        StapelWebSpeicher.Protokoll spaeterSichtbar = protokoll(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        List<Set<UUID>> gepruefteMengen = new ArrayList<>();
        Sichtbarkeit sichtbarkeit = new Sichtbarkeit() {
            @Override
            public boolean sichtbar(Benutzer benutzer, UUID dokumentId) {
                throw new AssertionError("Die Einzelprüfung darf nicht verwendet werden");
            }

            @Override
            public Set<UUID> sichtbareDokumentIds(Benutzer benutzer, java.util.Collection<UUID> dokumentIds) {
                gepruefteMengen.add(Set.copyOf(dokumentIds));
                return dokumentIds.stream().filter(id -> !gesperrt.equals(id))
                        .collect(java.util.stream.Collectors.toUnmodifiableSet());
            }
        };
        Map<UUID, StapelWebSpeicher.Protokoll> protokolle = Map.of(
                vollstaendigSichtbar.stapel().id(), vollstaendigSichtbar,
                teilweiseGesperrt.stapel().id(), teilweiseGesperrt,
                unvollstaendig.stapel().id(), unvollstaendig,
                spaeterSichtbar.stapel().id(), spaeterSichtbar);
        List<UUID> geleseneIds = new ArrayList<>();
        StapelWebSpeicher speicher = new StapelWebSpeicher() {
            @Override
            public List<Zusammenfassung> listen(Optional<String> status) {
                return List.of(vollstaendigSichtbar.stapel(), teilweiseGesperrt.stapel(),
                        unvollstaendig.stapel(), spaeterSichtbar.stapel());
            }

            @Override
            public Optional<Protokoll> lesen(UUID id) {
                throw new AssertionError("Die Protokolle müssen gebündelt gelesen werden");
            }

            @Override
            public List<Protokoll> lesenAlle(Collection<UUID> ids) {
                geleseneIds.addAll(ids);
                return ids.stream().map(protokolle::get).filter(java.util.Objects::nonNull).toList();
            }

            @Override
            public void aktion(UUID id, AuftragAktion aktion) {
                throw new AssertionError("Unerwartete Aktion");
            }
        };
        Konfiguration privat = new Konfiguration(1, null, List.of(), List.of(), List.of(),
                Konfiguration.KiTexte.LEER, List.of(),
                new SteuerKonfiguration(SteuerMandantenart.PRIVAT, false, List.of()));
        KonfigurationLesen konfiguration = () -> privat;
        StapelWeb stapelWeb = new StapelWeb(speicher, null, null, null, sichtbarkeit, null, konfiguration,
                Path.of("."));

        List<StapelWebSpeicher.Zusammenfassung> ergebnis = stapelWeb.listen(Optional.empty(),
                new Benutzer("synthetischer-treuhaender", Rolle.TREUHAENDER));

        assertThat(ergebnis).containsExactly(vollstaendigSichtbar.stapel(), spaeterSichtbar.stapel());
        assertThat(geleseneIds).containsExactly(vollstaendigSichtbar.stapel().id(),
                teilweiseGesperrt.stapel().id(), unvollstaendig.stapel().id(), spaeterSichtbar.stapel().id());
        assertThat(gepruefteMengen).containsExactly(Set.of(sichtbar1, sichtbar2, sichtbar3, gesperrt,
                spaeterSichtbar.dokumente().getFirst().id(), spaeterSichtbar.dokumente().getLast().id()));
    }

    @Test
    void treuhaenderLiestEinenStapelNurBeiVollstaendigSichtbarenDokumenten() {
        UUID stapelId = UUID.randomUUID();
        UUID sichtbar = UUID.randomUUID();
        UUID gesperrt = UUID.randomUUID();
        StapelWebSpeicher.Protokoll protokoll = protokoll(stapelId, sichtbar, gesperrt);
        java.util.concurrent.atomic.AtomicBoolean alleSichtbar = new java.util.concurrent.atomic.AtomicBoolean(true);
        Sichtbarkeit sichtbarkeit = new Sichtbarkeit() {
            @Override
            public boolean sichtbar(Benutzer benutzer, UUID dokumentId) {
                throw new AssertionError("Die Sammelprüfung muss verwendet werden");
            }

            @Override
            public Set<UUID> sichtbareDokumentIds(Benutzer benutzer, Collection<UUID> dokumentIds) {
                return dokumentIds.stream()
                        .filter(id -> alleSichtbar.get() || id.equals(sichtbar))
                        .collect(java.util.stream.Collectors.toUnmodifiableSet());
            }
        };
        StapelWebSpeicher speicher = new StapelWebSpeicher() {
            @Override
            public List<Zusammenfassung> listen(Optional<String> status) {
                return List.of();
            }

            @Override
            public Optional<Protokoll> lesen(UUID id) {
                return id.equals(stapelId) ? Optional.of(protokoll) : Optional.empty();
            }

            @Override
            public List<Protokoll> lesenAlle(Collection<UUID> ids) {
                throw new AssertionError("Unerwartete Sammelabfrage");
            }

            @Override
            public void aktion(UUID id, AuftragAktion aktion) {
                throw new AssertionError("Unerwartete Aktion");
            }
        };
        Konfiguration privat = new Konfiguration(1, null, List.of(), List.of(), List.of(),
                Konfiguration.KiTexte.LEER, List.of(),
                new SteuerKonfiguration(SteuerMandantenart.PRIVAT, false, List.of()));
        StapelWeb stapelWeb = new StapelWeb(speicher, null, null, null, sichtbarkeit, null, () -> privat,
                Path.of("."));
        Benutzer treuhaender = new Benutzer("synthetischer-treuhaender", Rolle.TREUHAENDER);

        assertThat(stapelWeb.lesen(stapelId, treuhaender)).contains(protokoll);
        alleSichtbar.set(false);
        assertThat(stapelWeb.lesen(stapelId, treuhaender)).isEmpty();
    }

    private static StapelWebSpeicher.Protokoll unvollstaendig(StapelWebSpeicher.Protokoll protokoll) {
        StapelWebSpeicher.Zusammenfassung stapel = protokoll.stapel();
        StapelWebSpeicher.Zusammenfassung unvollstaendig = new StapelWebSpeicher.Zusammenfassung(stapel.id(),
                stapel.profil(), stapel.status(), stapel.empfangen(), stapel.sha256(), stapel.groesse(), stapel.seiten(),
                stapel.inhalt(), stapel.trenn(), stapel.ordner(), stapel.leer(), stapel.dokumente() + 1,
                stapel.bilanzOk());
        return new StapelWebSpeicher.Protokoll(unvollstaendig, protokoll.seiten(),
                protokoll.dokumente(), protokoll.meldungen());
    }

    private static StapelWebSpeicher.Protokoll protokoll(UUID stapelId, UUID dokument1, UUID dokument2) {
        StapelWebSpeicher.Zusammenfassung stapel = new StapelWebSpeicher.Zusammenfassung(
                stapelId, "STAPEL", "ANGEHALTEN", Instant.EPOCH, "a".repeat(64), 100, 2,
                2, 0, 0, 0, 2, true);
        return new StapelWebSpeicher.Protokoll(stapel,
                List.of(new StapelWebSpeicher.Seite(1, "INHALT", false, dokument1, 1),
                        new StapelWebSpeicher.Seite(2, "INHALT", false, dokument2, 1)),
                List.of(new StapelWebSpeicher.Dokument(dokument1, 1, 1),
                        new StapelWebSpeicher.Dokument(dokument2, 2, 2)),
                List.of());
    }
}
