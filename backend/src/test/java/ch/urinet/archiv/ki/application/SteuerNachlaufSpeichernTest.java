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
            public List<SteuerKategorie> kategorien(MandantCode mandant) {
                return List.of();
            }

            @Override
            public void vorschlaegeSpeichern(UUID id, List<SteuerVorschlag> vorschlaege) {
                gespeichert.addAll(vorschlaege);
            }
        };
        AtomicBoolean fortschrittGesichert = new AtomicBoolean();
        SteuerNachlaufPort nachlauf = new SteuerNachlaufPort() {
            @Override
            public List<ArchivierterBeleg> archivierteDokumenteLaden(java.util.Set<UUID> ids) {
                return List.of();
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
}
