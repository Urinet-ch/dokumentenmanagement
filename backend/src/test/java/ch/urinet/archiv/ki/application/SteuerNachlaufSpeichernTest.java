package ch.urinet.archiv.ki.application;

import ch.urinet.archiv.ki.domain.SteuerVorschlag;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.steuer.domain.SteuerKategorie;
import ch.urinet.archiv.verarbeitung.application.Auftrag;
import ch.urinet.archiv.verarbeitung.application.AuftragService;
import ch.urinet.archiv.verarbeitung.application.SteuerKiNachlaufHandler;
import ch.urinet.archiv.verarbeitung.domain.Nutzlast;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SteuerNachlaufSpeichernTest {

    @Test
    @Tag("req-2.4")
    void speichertAusschliesslichUnbestaetigteVorschlaegeUnterAuftragsanspruch() {
        UUID dokumentId = UUID.randomUUID();
        AtomicBoolean anspruchGesichert = new AtomicBoolean();
        List<SteuerVorschlag> gespeichert = new ArrayList<>();
        AuftragService auftraege = new AuftragService(null, null, null, null) {
            @Override
            public void anspruchSichern(Auftrag auftrag) {
                anspruchGesichert.set(true);
            }
        };
        SteuerVorschlagAblage ablage = new SteuerVorschlagAblage() {
            @Override
            public boolean steuerfunktionAktiv() {
                return true;
            }

            @Override
            public List<SteuerKategorie> aktiveKategorien() {
                return List.of();
            }

            @Override
            public java.util.Optional<SteuerKategorie> aktiveKategorie(String code) {
                return java.util.Optional.empty();
            }

            @Override
            public java.util.Optional<ch.urinet.archiv.dokumentart.domain.Vertraulichkeit>
                    mindestVertraulichkeit(String code) {
                return java.util.Optional.empty();
            }

            @Override
            public List<SteuerKategorie> kategorien(MandantCode mandant) {
                return List.of();
            }

            @Override
            public List<SteuerVorschlag> vorschlaegeSpeichern(UUID id, List<SteuerVorschlag> vorschlaege) {
                gespeichert.addAll(vorschlaege);
                return List.of();
            }
            public int kiVorschlaegeVerwerfen(UUID id) { return 0; }
        };
        AtomicBoolean fortschrittGesichert = new AtomicBoolean();
        SteuerNachlaufPort nachlauf = new SteuerNachlaufPort() {
            @Override
            public List<ArchivierterBeleg> archivierteDokumenteLaden(java.util.Set<UUID> ids) {
                return List.of();
            }

            @Override
            public void unvollstaendigeSpeichern(Auftrag auftrag, UUID id, List<SteuerVorschlag> vorschlaege) {
                assertThat(vorschlaege).isEmpty();
            }

            @Override
            public void fortschrittSichern(Auftrag auftrag, long maske) {
                fortschrittGesichert.set(maske == 1);
            }
        };
        SteuerNachlaufSpeichern service = new SteuerNachlaufSpeichern(auftraege, ablage, nachlauf);
        Auftrag auftrag = new Auftrag(1, new MandantCode("test"), SteuerKiNachlaufHandler.TYP,
                new Nutzlast(Map.of("dokument1", dokumentId)), 1);
        SteuerVorschlag vorschlag = new SteuerVorschlag("2026", "BANKZINS", new BigDecimal("12.34"),
                BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE);

        service.speichern(auftrag, dokumentId, List.of(vorschlag), 1);

        assertThat(anspruchGesichert).isTrue();
        assertThat(fortschrittGesichert).isTrue();
        assertThat(gespeichert).containsExactly(vorschlag);
    }

    @Test
    void fehlendeWerteWerdenVorDemFortschrittGesichertUndEinSpeicherfehlerStopptDenFortschritt() {
        UUID dokumentId = UUID.randomUUID();
        SteuerVorschlag unvollstaendig = new SteuerVorschlag("2026", null, null,
                BigDecimal.ONE, BigDecimal.ZERO, BigDecimal.ZERO);
        List<String> schritte = new ArrayList<>();
        AuftragService auftraege = new AuftragService(null, null, null, null) {
            @Override
            public void anspruchSichern(Auftrag auftrag) {
                schritte.add("anspruch");
            }
        };
        SteuerVorschlagAblage ablage = new SteuerVorschlagAblage() {
            public boolean steuerfunktionAktiv() { return true; }
            public List<SteuerKategorie> aktiveKategorien() { return List.of(); }
            public java.util.Optional<SteuerKategorie> aktiveKategorie(String code) { return java.util.Optional.empty(); }
            public java.util.Optional<ch.urinet.archiv.dokumentart.domain.Vertraulichkeit>
                    mindestVertraulichkeit(String code) { return java.util.Optional.empty(); }
            public List<SteuerKategorie> kategorien(MandantCode mandant) { return List.of(); }
            public List<SteuerVorschlag> vorschlaegeSpeichern(UUID id, List<SteuerVorschlag> vorschlaege) {
                schritte.add("markierungen");
                return vorschlaege;
            }
            public int kiVorschlaegeVerwerfen(UUID id) { return 0; }
        };
        SteuerNachlaufPort nachlauf = new SteuerNachlaufPort() {
            public List<ArchivierterBeleg> archivierteDokumenteLaden(java.util.Set<UUID> ids) { return List.of(); }
            public void unvollstaendigeSpeichern(Auftrag auftrag, UUID id, List<SteuerVorschlag> vorschlaege) {
                assertThat(vorschlaege).containsExactly(unvollstaendig);
                schritte.add("unvollstaendig");
                throw new IllegalStateException("Speicherfehler");
            }
            public void fortschrittSichern(Auftrag auftrag, long maske) { schritte.add("fortschritt"); }
        };
        Auftrag auftrag = new Auftrag(1, new MandantCode("test"), SteuerKiNachlaufHandler.TYP,
                new Nutzlast(Map.of("dokument1", dokumentId)), 1);
        var service = new SteuerNachlaufSpeichern(auftraege, ablage, nachlauf);

        assertThatThrownBy(() -> service.speichern(auftrag, dokumentId, List.of(unvollstaendig), 1))
                .isInstanceOf(IllegalStateException.class);
        assertThat(schritte).containsExactly("anspruch", "markierungen", "unvollstaendig");
    }

    @Test
    void deaktivierungNachModellantwortVerhindertSpeichernUndFortschritt() {
        UUID dokumentId = UUID.randomUUID();
        AuftragService auftraege = new AuftragService(null, null, null, null) {
            @Override
            public void anspruchSichern(Auftrag auftrag) { }
        };
        SteuerVorschlagAblage ablage = new SteuerVorschlagAblage() {
            public boolean steuerfunktionAktiv() { return false; }
            public List<SteuerKategorie> aktiveKategorien() { throw new AssertionError(); }
            public java.util.Optional<SteuerKategorie> aktiveKategorie(String code) { throw new AssertionError(); }
            public java.util.Optional<ch.urinet.archiv.dokumentart.domain.Vertraulichkeit>
                    mindestVertraulichkeit(String code) { throw new AssertionError(); }
            public List<SteuerKategorie> kategorien(MandantCode mandant) { throw new AssertionError(); }
            public List<SteuerVorschlag> vorschlaegeSpeichern(UUID id, List<SteuerVorschlag> vorschlaege) {
                throw new AssertionError();
            }
            public int kiVorschlaegeVerwerfen(UUID id) { return 0; }
        };
        Auftrag auftrag = new Auftrag(1, new MandantCode("test"), SteuerKiNachlaufHandler.TYP,
                new Nutzlast(Map.of("dokument1", dokumentId)), 1);
        var service = new SteuerNachlaufSpeichern(auftraege, ablage, null);

        assertThatThrownBy(() -> service.speichern(auftrag, dokumentId, List.of(), 1))
                .isInstanceOf(SteuerNachlaufDeaktiviert.class);
    }
}
