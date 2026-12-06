package ch.urinet.archiv.ki.adapter.out.persistence;

import ch.urinet.archiv.dokument.application.DokumentVerarbeitungPort;
import ch.urinet.archiv.dokument.application.DokumentVerarbeitungPort.KiStand;
import ch.urinet.archiv.dokument.domain.DokumentStatus;
import ch.urinet.archiv.ki.application.SteuerNachlaufPort;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class PanacheSteuerNachlaufPortTest {

    @Test
    @Tag("req-2.6")
    void laedtNurAusdruecklichGewaehlteArchivierteDokumente() {
        UUID archiviert = UUID.randomUUID();
        UUID eingangskorb = UUID.randomUUID();
        Map<UUID, KiStand> staende = Map.of(
                archiviert, stand(archiviert, DokumentStatus.ARCHIVIERT),
                eingangskorb, stand(eingangskorb, DokumentStatus.EINGANGSKORB));
        DokumentVerarbeitungPort dokumente = (DokumentVerarbeitungPort) Proxy.newProxyInstance(
                DokumentVerarbeitungPort.class.getClassLoader(), new Class<?>[]{DokumentVerarbeitungPort.class},
                (proxy, methode, argumente) -> methode.getName().equals("kiStandLaden")
                        ? Optional.ofNullable(staende.get((UUID) argumente[0]))
                        : throwUnsupported());
        PanacheSteuerNachlaufPort port = new PanacheSteuerNachlaufPort(dokumente);

        var ergebnis = port.archivierteDokumenteLaden(Set.of(archiviert, eingangskorb, UUID.randomUUID()));

        assertThat(ergebnis).extracting(SteuerNachlaufPort.ArchivierterBeleg::id).containsExactly(archiviert);
        assertThat(ergebnis.getFirst().text()).isEqualTo("Synthetischer Archivtext");
    }

    private static KiStand stand(UUID id, DokumentStatus status) {
        return new KiStand(id, status, false, 1, false, false, "Synthetischer Archivtext",
                Instant.parse("2026-04-03T22:30:00Z"), Optional.empty(), "application/pdf", Optional.empty());
    }

    private static Object throwUnsupported() {
        throw new UnsupportedOperationException();
    }
}
