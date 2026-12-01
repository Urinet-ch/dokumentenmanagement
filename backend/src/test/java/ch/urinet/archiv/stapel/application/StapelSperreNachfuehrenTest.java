package ch.urinet.archiv.stapel.application;

import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.ablage.domain.AbgelegteDatei;
import ch.urinet.archiv.ablage.domain.SperrAenderung;
import ch.urinet.archiv.ablage.domain.Sperrfrist;
import ch.urinet.archiv.ablage.domain.Sperrvorgabe;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.stapel.domain.StapelEntscheid;
import ch.urinet.archiv.stapel.domain.StapelStatus;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class StapelSperreNachfuehrenTest {

    private static final MandantCode MANDANT = new MandantCode("urinet");
    private static final UUID STAPEL_ID = UUID.fromString("0f1e2d3c-4b5a-4968-8776-655443322110");
    private static final UUID DOKUMENT_ID = UUID.fromString("1f1e2d3c-4b5a-4968-8776-655443322110");
    private static final String SCHLUESSEL = "archiv/2026/stapel/" + STAPEL_ID + ".pdf";
    private static final String VERSION = "v-archiv";

    @Test
    void verlaengertObjektsperreUndAktualisiertStapelvorgabe() {
        Aufruf aufruf = new Aufruf(stand(true, LocalDate.of(2037, 12, 31),
                LocalDate.of(2037, 12, 31), true));

        aufruf.service.nachfuehren(MANDANT, DOKUMENT_ID, true, LocalDate.of(2038, 12, 31));

        assertThat(aufruf.vorgaben).containsExactly(new Sperrvorgabe(true, LocalDate.of(2038, 12, 31), false));
        assertThat(aufruf.dateien).singleElement().satisfies(datei -> {
            assertThat(datei.schluessel()).isEqualTo(SCHLUESSEL);
            assertThat(datei.versionId()).isEqualTo(VERSION);
        });
        assertThat(aufruf.aktuell.get().sperreBis()).isEqualTo(LocalDate.of(2038, 12, 31));
        assertThat(aufruf.aktuell.get().gesetzlichePflicht()).isTrue();
        assertThat(aufruf.aktuell.get().aufbewahrenBis()).isEqualTo(LocalDate.of(2038, 12, 31));
    }

    @Test
    void eineFruehereVorgabeVerkuerztSperreUndAufbewahrungNicht() {
        Aufruf aufruf = new Aufruf(stand(true, LocalDate.of(2037, 12, 31),
                LocalDate.of(2037, 12, 31), true));

        aufruf.service.nachfuehren(MANDANT, DOKUMENT_ID, true, LocalDate.of(2036, 12, 31));

        assertThat(aufruf.vorgaben).isEmpty();
        assertThat(aufruf.updates).isEmpty();
        assertThat(aufruf.aktuell.get().sperreBis()).isEqualTo(LocalDate.of(2037, 12, 31));
        assertThat(aufruf.aktuell.get().aufbewahrenBis()).isEqualTo(LocalDate.of(2037, 12, 31));
    }

    @Test
    void neuEntstehendePflichtSetztDieSperre() {
        Aufruf aufruf = new Aufruf(stand(false, null, LocalDate.of(2037, 12, 31), false));

        aufruf.service.nachfuehren(MANDANT, DOKUMENT_ID, true, LocalDate.of(2037, 12, 31));

        assertThat(aufruf.vorgaben).containsExactly(new Sperrvorgabe(true, LocalDate.of(2037, 12, 31), false));
        assertThat(aufruf.aktuell.get().sperreBis()).isEqualTo(LocalDate.of(2037, 12, 31));
        assertThat(aufruf.aktuell.get().gesetzlichePflicht()).isTrue();
    }

    @Test
    void unbefristeteVorgabeVerlaengertDieSperreUndBleibtUnbefristet() {
        Aufruf aufruf = new Aufruf(stand(true, LocalDate.of(2037, 12, 31),
                LocalDate.of(2037, 12, 31), true));

        aufruf.service.nachfuehren(MANDANT, DOKUMENT_ID, true, null);

        assertThat(aufruf.vorgaben).containsExactly(new Sperrvorgabe(true, null, false));
        assertThat(aufruf.aktuell.get().aufbewahrenBis()).isNull();
        assertThat(aufruf.aktuell.get().sperreBis()).isEqualTo(LocalDate.of(2037, 12, 31));
    }

    @Test
    void wiederholungIstIdempotent() {
        Aufruf aufruf = new Aufruf(stand(true, LocalDate.of(2037, 12, 31),
                LocalDate.of(2037, 12, 31), false));

        aufruf.service.nachfuehren(MANDANT, DOKUMENT_ID, true, LocalDate.of(2038, 12, 31));
        aufruf.service.nachfuehren(MANDANT, DOKUMENT_ID, true, LocalDate.of(2038, 12, 31));

        assertThat(aufruf.vorgaben).hasSize(1);
        assertThat(aufruf.updates).hasSize(1);
    }

    private static StapelAbschlussPort.Stand stand(boolean pflicht, LocalDate sperreBis, LocalDate aufbewahrenBis,
                                                    boolean dokumentPflicht) {
        return new StapelAbschlussPort.Stand(STAPEL_ID, StapelStatus.ABGESCHLOSSEN, "a".repeat(64), 100,
                "eingang/stapel/" + STAPEL_ID + ".pdf", Optional.of("v-eingang"), Instant.parse("2026-01-01T10:00:00Z"),
                Optional.of(SCHLUESSEL), Optional.of(VERSION), sperreBis, pflicht, aufbewahrenBis,
                List.of(new StapelEntscheid.Dokument(DOKUMENT_ID, StapelEntscheid.Stand.ARCHIVIERT,
                        dokumentPflicht, LocalDate.of(2037, 12, 31))));
    }

    private static final class Aufruf {
        private final AtomicReference<StapelAbschlussPort.Stand> aktuell;
        private final List<Sperrvorgabe> vorgaben = new ArrayList<>();
        private final List<AbgelegteDatei> dateien = new ArrayList<>();
        private final List<List<Object>> updates = new ArrayList<>();
        private final StapelSperreNachfuehren service;

        private Aufruf(StapelAbschlussPort.Stand stand) {
            aktuell = new AtomicReference<>(stand);
            StapelAbschlussPort port = (StapelAbschlussPort) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[]{StapelAbschlussPort.class}, (proxy, methode, argumente) -> switch (methode.getName()) {
                        case "stapelVon" -> Optional.of(STAPEL_ID);
                        case "ladenUndSperren" -> Optional.of(aktuell.get());
                        case "aufbewahrungNachfuehren" -> {
                            updates.add(java.util.Arrays.asList(argumente[1], argumente[2], argumente[3]));
                            StapelAbschlussPort.Stand alt = aktuell.get();
                            aktuell.set(new StapelAbschlussPort.Stand(alt.id(), alt.status(), alt.sha256(), alt.groesse(),
                                    alt.eingangSchluessel(), alt.eingangVersion(), alt.empfangen(), alt.archivSchluessel(),
                                    alt.archivVersion(), (LocalDate) argumente[1], (boolean) argumente[2],
                                    (LocalDate) argumente[3], alt.dokumente()));
                            yield true;
                        }
                        default -> throw new UnsupportedOperationException(methode.getName());
                    });
            AblagePort objectStorage = (AblagePort) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[]{AblagePort.class}, (proxy, methode, argumente) -> {
                        if (!methode.getName().equals("sperreVerlaengern")) {
                            throw new UnsupportedOperationException(methode.getName());
                        }
                        dateien.add((AbgelegteDatei) ((List<?>) argumente[1]).getFirst());
                        Sperrvorgabe vorgabe = (Sperrvorgabe) argumente[2];
                        vorgaben.add(vorgabe);
                        Instant bis = vorgabe.aufbewahrenBis() == null
                                ? Instant.now().plusSeconds(10L * 365 * 24 * 60 * 60)
                                : Sperrfrist.tagesende(vorgabe.aufbewahrenBis());
                        return List.of(new SperrAenderung(SCHLUESSEL, VERSION, SperrAenderung.Ergebnis.VERLAENGERT,
                                Optional.of(bis)));
                    });
            service = new StapelSperreNachfuehren(port, objectStorage);
        }
    }
}
