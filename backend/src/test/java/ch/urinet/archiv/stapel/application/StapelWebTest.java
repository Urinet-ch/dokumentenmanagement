package ch.urinet.archiv.stapel.application;

import ch.urinet.archiv.konfiguration.application.KonfigurationLesen;
import ch.urinet.archiv.konfiguration.domain.Konfiguration;
import ch.urinet.archiv.konfiguration.domain.SteuerKonfiguration;
import ch.urinet.archiv.konfiguration.domain.SteuerMandantenart;
import ch.urinet.archiv.sicherheit.application.Sichtbarkeit;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class StapelWebTest {

    @Test
    void prueftAlleDokumenteDerStapelSeiteGemeinsamUndVerbirgtGesperrteStapel() {
        UUID sichtbar1 = UUID.randomUUID();
        UUID sichtbar2 = UUID.randomUUID();
        UUID sichtbar3 = UUID.randomUUID();
        UUID gesperrt = UUID.randomUUID();
        StapelWebSpeicher.Protokoll vollstaendigSichtbar = protokoll(
                UUID.randomUUID(), sichtbar1, sichtbar2);
        StapelWebSpeicher.Protokoll teilweiseGesperrt = protokoll(
                UUID.randomUUID(), sichtbar3, gesperrt);
        List<Set<UUID>> gepruefteMengen = new ArrayList<>();
        Sichtbarkeit sichtbarkeit = new Sichtbarkeit() {
            @Override
            public boolean sichtbar(Benutzer benutzer, UUID dokumentId) {
                throw new AssertionError("Die Einzelprüfung darf nicht verwendet werden");
            }

            @Override
            public Set<UUID> sichtbareDokumentIds(Benutzer benutzer, java.util.Collection<UUID> dokumentIds) {
                gepruefteMengen.add(Set.copyOf(dokumentIds));
                return Set.of(sichtbar1, sichtbar2, sichtbar3);
            }
        };
        Map<UUID, StapelWebSpeicher.Protokoll> protokolle = Map.of(
                vollstaendigSichtbar.stapel().id(), vollstaendigSichtbar,
                teilweiseGesperrt.stapel().id(), teilweiseGesperrt);
        StapelWebSpeicher speicher = new StapelWebSpeicher() {
            @Override
            public List<Zusammenfassung> listen(Optional<String> status) {
                return List.of(vollstaendigSichtbar.stapel(), teilweiseGesperrt.stapel());
            }

            @Override
            public Optional<Protokoll> lesen(UUID id) {
                return Optional.ofNullable(protokolle.get(id));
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

        assertThat(ergebnis).containsExactly(vollstaendigSichtbar.stapel());
        assertThat(gepruefteMengen).containsExactly(Set.of(sichtbar1, sichtbar2, sichtbar3, gesperrt));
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
