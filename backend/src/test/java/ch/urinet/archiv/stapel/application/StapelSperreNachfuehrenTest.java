package ch.urinet.archiv.stapel.application;

import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.ablage.domain.AbgelegteDatei;
import ch.urinet.archiv.ablage.domain.SperrAenderung;
import ch.urinet.archiv.ablage.domain.Sperrfrist;
import ch.urinet.archiv.ablage.domain.Sperrvorgabe;
import ch.urinet.archiv.gemeinsam.LogMitschnitt;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.stapel.domain.StapelEntscheid;
import ch.urinet.archiv.stapel.domain.StapelStatus;
import ch.urinet.archiv.verarbeitung.application.InhaberBenachrichtigung;
import ch.urinet.archiv.verarbeitung.domain.Befund;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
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
    void neuEntstehendePflichtSperrtNurBisZurPflichtfristUndVerlaengertSpaeter() {
        Aufruf aufruf = new Aufruf(mitDokumenten(stand(false, null, LocalDate.of(2045, 12, 31), false),
                dokument(DOKUMENT_ID, StapelEntscheid.Stand.ARCHIVIERT, false, 2036),
                dokument(UUID.randomUUID(), StapelEntscheid.Stand.ARCHIVIERT, false, 2045)));

        aufruf.service.nachfuehren(MANDANT, DOKUMENT_ID, true, LocalDate.of(2037, 12, 31));
        assertThat(aufruf.vorgaben).containsExactly(Sperrvorgabe.bis(LocalDate.of(2037, 12, 31)));
        assertThat(aufruf.aktuell.get().aufbewahrenBis()).isEqualTo(LocalDate.of(2045, 12, 31));

        aufruf.service.nachfuehren(MANDANT, DOKUMENT_ID, true, LocalDate.of(2038, 12, 31));
        assertThat(aufruf.vorgaben).containsExactly(Sperrvorgabe.bis(LocalDate.of(2037, 12, 31)),
                Sperrvorgabe.bis(LocalDate.of(2038, 12, 31)));
        assertThat(aufruf.aktuell.get().aufbewahrenBis()).isEqualTo(LocalDate.of(2045, 12, 31));
    }

    @Test
    void unerwarteterEntscheidWirdProtokolliertUndGemeldet() {
        Aufruf aufruf = new Aufruf(mitDokumenten(stand(true, LocalDate.of(2037, 12, 31),
                LocalDate.of(2037, 12, 31), true),
                dokument(DOKUMENT_ID, StapelEntscheid.Stand.ARCHIVIERT, true, 2037),
                dokument(UUID.randomUUID(), StapelEntscheid.Stand.OFFEN, false, 2045)));

        try (LogMitschnitt log = LogMitschnitt.starten()) {
            aufruf.service.nachfuehren(MANDANT, DOKUMENT_ID, true, LocalDate.of(2038, 12, 31));
            assertThat(log.volltext()).contains("Unerwarteter Entscheid", STAPEL_ID.toString());
        }
        assertThat(aufruf.befunde).containsExactly(new Befund(Befund.Quelle.DOKUMENT, STAPEL_ID.toString(),
                Befund.STAPEL_ENTSCHEID_UNGUELTIG));
        assertThat(aufruf.vorgaben).isEmpty();
        assertThat(aufruf.updates).isEmpty();
    }

    @Test
    void wiederholterUngueltigerEntscheidWirdJeStapelEinmalGemeldetUndJedesMalProtokolliert() {
        Set<Befund> ansprueche = new HashSet<>();
        StapelAbschlussPort.Stand erster = mitDokumenten(stand(true, LocalDate.of(2037, 12, 31),
                LocalDate.of(2037, 12, 31), true),
                dokument(DOKUMENT_ID, StapelEntscheid.Stand.ARCHIVIERT, true, 2037),
                dokument(UUID.randomUUID(), StapelEntscheid.Stand.OFFEN, false, 2045));
        UUID zweiteId = UUID.randomUUID();
        StapelAbschlussPort.Stand zweiter = new StapelAbschlussPort.Stand(zweiteId, erster.status(), erster.sha256(),
                erster.groesse(), erster.eingangSchluessel(), erster.eingangVersion(), erster.empfangen(),
                erster.archivSchluessel(), erster.archivVersion(), erster.sperreBis(), erster.gesetzlichePflicht(),
                erster.aufbewahrenBis(), erster.dokumente());
        Aufruf eins = new Aufruf(erster, ansprueche);
        Aufruf zwei = new Aufruf(zweiter, ansprueche);
        eins.alarmGelingt = true;
        zwei.alarmGelingt = true;

        try (LogMitschnitt log = LogMitschnitt.starten()) {
            eins.service.nachfuehren(MANDANT, DOKUMENT_ID, true, LocalDate.of(2038, 12, 31));
            eins.service.nachfuehren(MANDANT, DOKUMENT_ID, true, LocalDate.of(2038, 12, 31));
            zwei.service.nachfuehren(MANDANT, DOKUMENT_ID, true, LocalDate.of(2038, 12, 31));
            assertThat(log.volltext().split("Unerwarteter Entscheid", -1)).hasSize(4);
        }
        assertThat(eins.befunde).containsExactly(new Befund(Befund.Quelle.DOKUMENT, STAPEL_ID.toString(),
                Befund.STAPEL_ENTSCHEID_UNGUELTIG));
        assertThat(zwei.befunde).containsExactly(new Befund(Befund.Quelle.DOKUMENT, zweiteId.toString(),
                Befund.STAPEL_ENTSCHEID_UNGUELTIG));
    }

    @Test
    void gescheiterteAlarmmailGibtDenAnspruchFuerDenWiederkehrendenLaufFrei() {
        Aufruf aufruf = new Aufruf(mitDokumenten(stand(true, LocalDate.of(2037, 12, 31),
                LocalDate.of(2037, 12, 31), true),
                dokument(DOKUMENT_ID, StapelEntscheid.Stand.ARCHIVIERT, true, 2037),
                dokument(UUID.randomUUID(), StapelEntscheid.Stand.OFFEN, false, 2045)));

        aufruf.service.nachfuehren(MANDANT, DOKUMENT_ID, true, LocalDate.of(2038, 12, 31));

        assertThat(aufruf.befunde).containsExactly(new Befund(Befund.Quelle.DOKUMENT, STAPEL_ID.toString(),
                Befund.STAPEL_ENTSCHEID_UNGUELTIG));
        assertThat(aufruf.ansprueche).isEmpty();
        assertThat(aufruf.freigegeben).containsExactly(new Befund(Befund.Quelle.DOKUMENT, STAPEL_ID.toString(),
                Befund.STAPEL_ENTSCHEID_UNGUELTIG));
    }

    @Test
    void gescheiterteFreigabeDesAlarmsBrichtDieDokumentaenderungNichtAb() {
        Aufruf aufruf = new Aufruf(mitDokumenten(stand(true, LocalDate.of(2037, 12, 31),
                LocalDate.of(2037, 12, 31), true),
                dokument(DOKUMENT_ID, StapelEntscheid.Stand.ARCHIVIERT, true, 2037),
                dokument(UUID.randomUUID(), StapelEntscheid.Stand.OFFEN, false, 2045)));
        aufruf.freigabeScheitert = true;

        aufruf.service.nachfuehren(MANDANT, DOKUMENT_ID, true, LocalDate.of(2038, 12, 31));

        assertThat(aufruf.befunde).hasSize(1);
        assertThat(aufruf.freigegeben).isEmpty();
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

    @Test
    void verworfenesDokumentBegruendetKeinePflichtUndBestimmtKeineFrist() {
        Aufruf aufruf = new Aufruf(mitDokumenten(stand(false, null, LocalDate.of(2037, 12, 31), false),
                dokument(DOKUMENT_ID, StapelEntscheid.Stand.ARCHIVIERT, false, 2037),
                dokument(UUID.randomUUID(), StapelEntscheid.Stand.VERWORFEN, true, null)));

        aufruf.service.nachfuehren(MANDANT, DOKUMENT_ID, false, LocalDate.of(2038, 12, 31));

        assertThat(aufruf.vorgaben).isEmpty();
        assertThat(aufruf.aktuell.get().gesetzlichePflicht()).isFalse();
        assertThat(aufruf.aktuell.get().aufbewahrenBis()).isEqualTo(LocalDate.of(2038, 12, 31));
    }

    @Test
    void beiPflichtZaehltNurDieSpaetesteFristArchivierterPflichtDokumente() {
        Aufruf aufruf = new Aufruf(mitDokumenten(stand(true, LocalDate.of(2037, 12, 31),
                LocalDate.of(2037, 12, 31), true),
                dokument(DOKUMENT_ID, StapelEntscheid.Stand.ARCHIVIERT, true, 2037),
                dokument(UUID.randomUUID(), StapelEntscheid.Stand.ARCHIVIERT, true, 2039),
                dokument(UUID.randomUUID(), StapelEntscheid.Stand.ARCHIVIERT, false, 2045),
                dokument(UUID.randomUUID(), StapelEntscheid.Stand.VERWORFEN, true, null)));

        aufruf.service.nachfuehren(MANDANT, DOKUMENT_ID, true, LocalDate.of(2038, 12, 31));

        assertThat(aufruf.vorgaben).containsExactly(Sperrvorgabe.bis(LocalDate.of(2039, 12, 31)));
        assertThat(aufruf.aktuell.get().aufbewahrenBis()).isEqualTo(LocalDate.of(2039, 12, 31));
    }

    @Test
    void anderesUnbefristetesPflichtDokumentMachtDenStapelUnbefristet() {
        Aufruf aufruf = new Aufruf(mitDokumenten(stand(true, LocalDate.of(2037, 12, 31),
                LocalDate.of(2037, 12, 31), true),
                dokument(DOKUMENT_ID, StapelEntscheid.Stand.ARCHIVIERT, true, 2037),
                dokument(UUID.randomUUID(), StapelEntscheid.Stand.ARCHIVIERT, true, null)));

        aufruf.service.nachfuehren(MANDANT, DOKUMENT_ID, true, LocalDate.of(2038, 12, 31));

        assertThat(aufruf.vorgaben).containsExactly(Sperrvorgabe.unbefristet());
        assertThat(aufruf.aktuell.get().aufbewahrenBis()).isNull();
    }

    @Test
    void artwechselOhnePflichtVerkuerztNichtUndBeruecksichtigtKeineFristOhnePflicht() {
        Aufruf aufruf = new Aufruf(mitDokumenten(stand(true, LocalDate.of(2037, 12, 31),
                LocalDate.of(2037, 12, 31), true),
                dokument(DOKUMENT_ID, StapelEntscheid.Stand.ARCHIVIERT, true, 2037),
                dokument(UUID.randomUUID(), StapelEntscheid.Stand.ARCHIVIERT, false, 2045)));

        aufruf.service.nachfuehren(MANDANT, DOKUMENT_ID, false, LocalDate.of(2038, 12, 31));

        assertThat(aufruf.vorgaben).isEmpty();
        assertThat(aufruf.updates).isEmpty();
        assertThat(aufruf.aktuell.get().gesetzlichePflicht()).isTrue();
        assertThat(aufruf.aktuell.get().aufbewahrenBis()).isEqualTo(LocalDate.of(2037, 12, 31));
    }

    private static StapelEntscheid.Dokument dokument(UUID id, StapelEntscheid.Stand stand, boolean pflicht,
                                                      Integer jahr) {
        return new StapelEntscheid.Dokument(id, stand, pflicht, jahr == null ? null : LocalDate.of(jahr, 12, 31));
    }

    private static StapelAbschlussPort.Stand mitDokumenten(StapelAbschlussPort.Stand stand,
                                                           StapelEntscheid.Dokument... dokumente) {
        return new StapelAbschlussPort.Stand(stand.id(), stand.status(), stand.sha256(), stand.groesse(),
                stand.eingangSchluessel(), stand.eingangVersion(), stand.empfangen(), stand.archivSchluessel(),
                stand.archivVersion(), stand.sperreBis(), stand.gesetzlichePflicht(), stand.aufbewahrenBis(),
                List.of(dokumente));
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
        private final List<Befund> befunde = new ArrayList<>();
        private final List<Befund> freigegeben = new ArrayList<>();
        private final Set<Befund> ansprueche;
        private boolean alarmGelingt;
        private boolean freigabeScheitert;
        private final StapelSperreNachfuehren service;

        private Aufruf(StapelAbschlussPort.Stand stand) {
            this(stand, new HashSet<>());
        }

        private Aufruf(StapelAbschlussPort.Stand stand, Set<Befund> ansprueche) {
            this.ansprueche = ansprueche;
            aktuell = new AtomicReference<>(stand);
            StapelAbschlussPort port = (StapelAbschlussPort) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[]{StapelAbschlussPort.class}, (proxy, methode, argumente) -> switch (methode.getName()) {
                        case "stapelVon" -> Optional.of(stand.id());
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
            InhaberBenachrichtigung benachrichtigung = (InhaberBenachrichtigung) Proxy.newProxyInstance(
                    getClass().getClassLoader(), new Class<?>[]{InhaberBenachrichtigung.class},
                    (proxy, methode, argumente) -> {
                        if (!methode.getName().equals("alarm")) {
                            throw new UnsupportedOperationException(methode.getName());
                        }
                        assertThat(argumente[0]).isEqualTo(MANDANT);
                        befunde.add((Befund) argumente[1]);
                        return alarmGelingt;
                    });
            StapelAlarmSpeicher alarmSpeicher = (StapelAlarmSpeicher) Proxy.newProxyInstance(
                    getClass().getClassLoader(), new Class<?>[]{StapelAlarmSpeicher.class},
                    (proxy, methode, argumente) -> switch (methode.getName()) {
                        case "beanspruchen" -> ansprueche.add((Befund) argumente[1])
                                ? Optional.of(Instant.parse("2026-01-01T00:00:00Z")) : Optional.empty();
                        case "bestaetigen" -> null;
                        case "freigeben" -> {
                            if (freigabeScheitert) {
                                throw new IllegalStateException("Datenbank nicht erreichbar");
                            }
                            Befund befund = (Befund) argumente[1];
                            ansprueche.remove(befund);
                            freigegeben.add(befund);
                            yield null;
                        }
                        default -> throw new UnsupportedOperationException(methode.getName());
                    });
            service = new StapelSperreNachfuehren(port, objectStorage, benachrichtigung,
                    alarmSpeicher,
                    Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC));
        }
    }
}
