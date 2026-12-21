package ch.urinet.archiv;

import ch.urinet.archiv.sicherung.adapter.in.kommando.SicherungsregisterAbgleichKommando;
import ch.urinet.archiv.sicherung.application.SicherungsregisterAbgleich.Status;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ArchivMainSicherungsregisterAbgleichTest {

    @Test
    void registriertAufrufUndIsolierteStartkonfiguration() {
        assertThat(ArchivMain.aufrufPruefen("sicherung", "register-abgleichen", "/synthetisch",
                "lauf-auswahl", "lauf-spaeter")).isEmpty();
        assertThat(ArchivMain.aufrufPruefen("sicherung", "register-abgleichen")).isPresent();
        assertThat(ArchivMain.ISOLIERTER_REGISTERABGLEICH)
                .containsEntry("quarkus.datasource.active", "false")
                .containsEntry("quarkus.hibernate-orm.active", "false")
                .containsEntry("quarkus.liquibase.migrate-at-start", "false")
                .containsEntry("quarkus.scheduler.enabled", "false")
                .containsEntry("quarkus.s3.aws.credentials.type", "anonymous")
                .containsEntry("archiv.kommando.nur-lesen", "true")
                .containsEntry("archiv.sicherung.registerabgleich.isoliert", "true");
        assertThat(SicherungsregisterAbgleichKommando.lesen(
                java.util.List.of("register-abgleichen", "/synthetisch", "lauf-auswahl", "lauf-spaeter")))
                .isPresent();
    }

    @Test
    void fachlicheExitcodesKollidierenNichtMitArchivMain() {
        Set<Integer> allgemeineCodes = Set.of(0, 1, 2, 3, 4);
        assertThat(Set.of(Status.FEHLEND, Status.MEHRDEUTIG, Status.UNPASSEND, Status.VERAENDERT,
                Status.INDEX_UNGUELTIG, Status.UEBERZAEHLIG, Status.PRUEFUMGEBUNG_NICHT_ISOLIERT,
                Status.MANIFEST_UNGUELTIG, Status.NACHWEIS_UNGUELTIG)
                .stream().map(Status::exitCode)).doesNotContainAnyElementsOf(allgemeineCodes);
    }

    @Test
    void falscheArgumentzahlZeigtSpezifischeAufrufhilfe() {
        assertThat(ArchivMain.aufrufPruefen("sicherung", "register-abgleichen"))
                .contains(SicherungsregisterAbgleichKommando.AUFRUF);
    }
}
