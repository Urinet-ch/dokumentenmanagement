package ch.urinet.archiv.stapel.application;

import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.ablage.domain.AbgelegteDatei;
import ch.urinet.archiv.ablage.domain.ArchivierungAbgebrochen;
import ch.urinet.archiv.ablage.domain.Sperrvorgabe;
import ch.urinet.archiv.ablage.domain.StapelSchluessel;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.stapel.domain.StapelEntscheid;
import ch.urinet.archiv.stapel.domain.StapelStatus;
import ch.urinet.archiv.verarbeitung.application.Auftrag;
import ch.urinet.archiv.verarbeitung.application.AuftragService;
import ch.urinet.archiv.verarbeitung.domain.AuftragTyp;
import ch.urinet.archiv.verarbeitung.domain.Nutzlast;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Ablauf des Abschlusses (Spec 09, Aufgabe 28.9) mit Attrappen für Datenbank, Ablage und Sperre: Reihenfolge der
 * Schritte, Idempotenz und Abbrüche. Die Wirkung im Object Storage (Sperre, Manifest, Prüflauf) belegt
 * {@code stapel-abschluss.feature}. Nur synthetische Daten.
 */
class StapelAbschlussTest {

    private static final MandantCode MANDANT = new MandantCode("urinet");
    private static final UUID STAPEL = UUID.fromString("0f1e2d3c-4b5a-4968-8776-655443322110");
    private static final String SHA = "a".repeat(64);
    /** 31.12.2025 23:30 UTC ist in Zürich schon 2026: das Jahr des Archivschlüssels. */
    private static final Instant EMPFANGEN = Instant.parse("2025-12-31T23:30:00Z");
    private static final String ARCHIV = "archiv/2026/stapel/" + STAPEL + ".pdf";
    /** Beginn des 01.01.2038 in Zürich: letzter gesperrter Tag ist der 31.12.2037. */
    private static final Instant SPERRE = Instant.parse("2037-12-31T23:00:00Z");

    private final List<String> schritte = new ArrayList<>();
    private Speicher speicher = new Speicher(stand(StapelStatus.GETRENNT,
            dok(StapelEntscheid.Stand.ARCHIVIERT, true, LocalDate.of(2037, 12, 31)), dok(StapelEntscheid.Stand.VERWORFEN, true, null)));
    private RuntimeException ablageFehler;
    private Sperrvorgabe vorgabe;
    private String kopieSha = SHA;
    private boolean nachKopieUnterbrechen;

    @Test
    void stapelOriginalLiegtUnterDemEingangsschluessel() {
        assertThat(StapelSchluessel.eingang(STAPEL)).isEqualTo("eingang/stapel/" + STAPEL + ".pdf");
    }

    @Test
    void archiviertKopiertHaeltFestUndLoeschtDenEingangErstDanach() throws Exception {
        handler().ausfuehren(auftrag());

        assertThat(schritte).containsExactly("sperren", "laden", "beginnen " + ARCHIV, "archivieren " + ARCHIV,
                "festhalten " + ARCHIV + " v-archiv 2037-12-31 true 2037-12-31", "loeschen", "freigeben");
        assertThat(vorgabe).isEqualTo(Sperrvorgabe.bis(LocalDate.of(2037, 12, 31)));
        assertThat(speicher.meldungen).singleElement().asString().contains(SHA).contains("gesperrt bis 2037-12-31");
    }

    @Test
    void alleVerworfenProtokolliertZuerstUndLoeschtDann() throws Exception {
        speicher = new Speicher(stand(StapelStatus.GETRENNT, dok(StapelEntscheid.Stand.VERWORFEN, true, null),
                dok(StapelEntscheid.Stand.VERWORFEN, false, null)));
        handler().ausfuehren(auftrag());

        assertThat(schritte).containsExactly("sperren", "laden", "verwerfen", "loeschen", "freigeben");
        assertThat(speicher.meldungen).singleElement().asString().contains(SHA).contains("alle Dokumente verworfen");
    }

    @Test
    void nichtAlleEntschiedenLaesstDasOriginalImEingang() throws Exception {
        speicher = new Speicher(stand(StapelStatus.GETRENNT, dok(StapelEntscheid.Stand.ARCHIVIERT, true, null),
                dok(StapelEntscheid.Stand.OFFEN, true, null)));
        handler().ausfuehren(auftrag());

        assertThat(schritte).containsExactly("sperren", "laden", "freigeben");
    }

    @Test
    void schonAbgeschlossenOderVerworfenRaeumtNurDenEingangAuf() throws Exception {
        for (StapelStatus status : List.of(StapelStatus.ABGESCHLOSSEN, StapelStatus.VERWORFEN)) {
            schritte.clear();
            speicher = new Speicher(stand(status, dok(StapelEntscheid.Stand.ARCHIVIERT, true, null)));
            handler().ausfuehren(auftrag());

            assertThat(schritte).as(status.name()).containsExactly("sperren", "laden", "loeschen", "freigeben");
        }
    }

    @Test
    void vorDerTrennungGeschiehtNichts() throws Exception {
        for (StapelStatus status : List.of(StapelStatus.EMPFANGEN, StapelStatus.ANALYSIERT, StapelStatus.ANGEHALTEN)) {
            schritte.clear();
            speicher = new Speicher(stand(status, dok(StapelEntscheid.Stand.VERWORFEN, true, null)));
            handler().ausfuehren(auftrag());

            assertThat(schritte).as(status.name()).containsExactly("sperren", "laden", "freigeben");
        }
    }

    @Test
    void stapelEinesAnderenMandantenWirdNichtGefunden() {
        speicher = new Speicher(null);

        assertThatThrownBy(() -> handler().ausfuehren(auftrag())).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("fehlt im Mandanten");
        assertThat(schritte).containsExactly("sperren", "laden", "freigeben");
    }

    @Test
    void originalUnterAnderemSchluesselWirdNichtKopiert() {
        speicher = new Speicher(new StapelAbschlussPort.Stand(STAPEL, StapelStatus.GETRENNT, SHA, 10,
                "eingang/stapel/anders.pdf", Optional.of("v-eingang"), EMPFANGEN, Optional.empty(), Optional.empty(),
                null, false, null, List.of(dok(StapelEntscheid.Stand.ARCHIVIERT, true, null))));

        assertThatThrownBy(() -> handler().ausfuehren(auftrag())).isInstanceOf(IllegalStateException.class);
        assertThat(schritte).containsExactly("sperren", "laden", "freigeben");
    }

    @Test
    void abgebrocheneArchivierungLaesstDenEingangStehen() {
        ablageFehler = new ArchivierungAbgebrochen(ArchivierungAbgebrochen.Grund.PRUEFSUMME, ARCHIV);

        assertThatThrownBy(() -> handler().ausfuehren(auftrag())).isSameAs(ablageFehler);
        assertThat(schritte).containsExactly("sperren", "laden", "beginnen " + ARCHIV, "archivieren " + ARCHIV,
                "freigeben");
    }

    @Test
    void unterbrechungVorDerKopieBleibtSichtbarUndVerhindertDenAbschluss() {
        boolean vorherUnterbrochen = Thread.interrupted();
        try {
            Thread.currentThread().interrupt();

            assertThatThrownBy(() -> handler().ausfuehren(auftrag())).isInstanceOf(InterruptedException.class);

            assertThat(Thread.currentThread().isInterrupted()).isTrue();
            assertThat(schritte).containsExactly("sperren", "laden", "beginnen " + ARCHIV, "freigeben");
        } finally {
            Thread.interrupted();
            if (vorherUnterbrochen) {
                Thread.currentThread().interrupt();
            }
        }
    }

    @Test
    void unterbrechungNachDerKopieBleibtSichtbarUndVerhindertFesthaltenUndLoeschen() {
        nachKopieUnterbrechen = true;
        boolean vorherUnterbrochen = Thread.interrupted();
        try {
            assertThatThrownBy(() -> handler().ausfuehren(auftrag())).isInstanceOf(InterruptedException.class);

            assertThat(Thread.currentThread().isInterrupted()).isTrue();
            assertThat(schritte).containsExactly("sperren", "laden", "beginnen " + ARCHIV, "archivieren " + ARCHIV,
                    "freigeben");
        } finally {
            Thread.interrupted();
            if (vorherUnterbrochen) {
                Thread.currentThread().interrupt();
            }
        }
    }

    @Test
    void falschePruefsummeDerArchivkopieVerhindertAbschlussUndLoeschen() {
        kopieSha = "b".repeat(64);

        assertThatThrownBy(() -> handler().ausfuehren(auftrag()))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("unerwarteter Datei");
        assertThat(schritte).containsExactly("sperren", "laden", "beginnen " + ARCHIV, "archivieren " + ARCHIV,
                "freigeben");
    }

    @Test
    void fehlendeEingangsversionWirdVorDerArchivierungAbgelehnt() {
        speicher = new Speicher(new StapelAbschlussPort.Stand(STAPEL, StapelStatus.GETRENNT, SHA, 10,
                StapelSchluessel.eingang(STAPEL), Optional.empty(), EMPFANGEN, Optional.empty(), Optional.empty(),
                null, false, null, List.of(dok(StapelEntscheid.Stand.ARCHIVIERT, true, null))));

        assertThatThrownBy(() -> handler().ausfuehren(auftrag()))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("ohne Original");
        assertThat(schritte).containsExactly("sperren", "laden", "freigeben");
    }

    @Test
    void festhaltenOhneGetrenntLaesstDenEingangStehen() {
        speicher.festhaltenGelingt = false;

        assertThatThrownBy(() -> handler().ausfuehren(auftrag())).isInstanceOf(IllegalStateException.class);
        assertThat(schritte).doesNotContain("loeschen");
    }

    @Test
    void festhaltenPrueftDenAktuellenEntscheidUnterStapelZeilensperreUndErlaubtWiederholung() {
        List<String> aufrufe = new ArrayList<>();
        LocalDate alt = LocalDate.of(2037, 12, 31);
        LocalDate neu = LocalDate.of(2038, 12, 31);
        StapelAbschlussPort.Stand aktuellerStand = stand(StapelStatus.GETRENNT,
                dok(StapelEntscheid.Stand.ARCHIVIERT, true, neu));
        StapelAbschlussPort port = (StapelAbschlussPort) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{StapelAbschlussPort.class}, (p, m, a) -> switch (m.getName()) {
                    case "ladenUndSperren" -> {
                        aufrufe.add("sperren");
                        yield Optional.of(aktuellerStand);
                    }
                    case "festhalten" -> {
                        aufrufe.add("festhalten");
                        yield true;
                    }
                    default -> throw new UnsupportedOperationException(m.getName());
                });
        AuftragService auftraege = new AuftragService(null, null, null, null) {
            @Override
            public void anspruchSichern(Auftrag auftrag) {
                aufrufe.add("anspruch");
            }
        };
        StapelAbschlussSpeichern speichern = new StapelAbschlussSpeichern(port, auftraege);

        assertThatThrownBy(() -> speichern.festhalten(auftrag(), STAPEL, ARCHIV, "v-archiv", alt, true, alt, ""))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("während des Abschlusses geändert");
        assertThat(aufrufe).containsExactly("anspruch", "sperren");

        aufrufe.clear();
        assertThat(speichern.festhalten(auftrag(), STAPEL, ARCHIV, "v-archiv", neu, true, neu, "")).isTrue();
        assertThat(aufrufe).containsExactly("anspruch", "sperren", "festhalten");
    }

    @Test
    void nachDemLetztenFehlversuchStehtDieFehlerIdImStapelprotokoll() {
        UUID fehlerId = UUID.randomUUID();
        handler().nachLetztemFehlversuch(auftrag(), fehlerId);

        assertThat(speicher.meldungen).containsExactly(StapelAbschluss.fehlertext(fehlerId));
        assertThat(StapelAbschluss.fehlertext(fehlerId)).doesNotContainPattern("[0-9a-f]{64}");
    }

    @Test
    void vorgabeDerSperreFolgtDemEntscheid() {
        assertThat(StapelAbschluss.vorgabe(new StapelEntscheid.Archivieren(true, LocalDate.of(2037, 12, 31))))
                .isEqualTo(Sperrvorgabe.bis(LocalDate.of(2037, 12, 31)));
        assertThat(StapelAbschluss.vorgabe(new StapelEntscheid.Archivieren(true, null)))
                .isEqualTo(Sperrvorgabe.unbefristet());
        assertThat(StapelAbschluss.vorgabe(new StapelEntscheid.Archivieren(false, LocalDate.of(2037, 12, 31))))
                .isEqualTo(Sperrvorgabe.ohnePflicht());
    }

    @Test
    void sperreBisIstDerLetzteGesperrteTagInZuerich() {
        assertThat(StapelAbschluss.sperreBis(Optional.of(Instant.parse("2037-12-31T23:00:00Z"))))
                .contains(LocalDate.of(2037, 12, 31));
        assertThat(StapelAbschluss.sperreBis(Optional.empty())).isEmpty();
    }

    @Test
    void ausloeserReihtNurFuerDokumenteAusEinemStapelEinUndJedesMal() {
        UUID ausStapel = UUID.randomUUID();
        List<String> eingereiht = new ArrayList<>();
        StapelAbschlussPort port = (StapelAbschlussPort) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{StapelAbschlussPort.class}, (p, m, a) -> switch (m.getName()) {
                    case "stapelVon" -> ausStapel.equals(a[0]) ? Optional.of(STAPEL) : Optional.empty();
                    default -> throw new UnsupportedOperationException(m.getName());
                });
        AuftragService auftraege = new AuftragService(null, null, null, null) {
            @Override
            public long einreihen(AuftragTyp typ, Nutzlast nutzlast) {
                eingereiht.add(typ.wert() + " " + nutzlast.uuid(StapelAbschluss.STAPEL_ID).orElseThrow());
                return eingereiht.size();
            }
        };
        StapelAbschlussAusloesen ausloesen = new StapelAbschlussAusloesen(port, auftraege);

        ausloesen.dokumentEntschieden(UUID.randomUUID());
        ausloesen.dokumentEntschieden(ausStapel);
        ausloesen.dokumentEntschieden(ausStapel);
        ausloesen.stapelGetrennt(STAPEL);

        assertThat(eingereiht).containsExactly("STAPEL_ABSCHLUSS " + STAPEL, "STAPEL_ABSCHLUSS " + STAPEL,
                "STAPEL_ABSCHLUSS " + STAPEL);
    }

    private StapelAbschluss handler() {
        AblagePort ablage = (AblagePort) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{AblagePort.class}, (proxy, methode, argumente) -> switch (methode.getName()) {
                    case "archivierenStapel" -> {
                        assertThat(argumente[0]).isEqualTo(MANDANT);
                        StapelSchluessel schluessel = (StapelSchluessel) argumente[1];
                        schritte.add("archivieren " + schluessel.archiv());
                        assertThat(argumente[2]).isEqualTo("v-eingang");
                        assertThat(argumente[3]).isEqualTo(SHA);
                        vorgabe = (Sperrvorgabe) argumente[4];
                        if (ablageFehler != null) {
                            throw ablageFehler;
                        }
                        if (nachKopieUnterbrechen) {
                            Thread.currentThread().interrupt();
                        }
                        yield new AbgelegteDatei(schluessel.archiv(), "v-archiv", kopieSha, 10, Optional.of(SPERRE));
                    }
                    case "loeschenStapelEingang" -> {
                        assertThat(argumente[0]).isEqualTo(MANDANT);
                        assertThat(argumente[1]).isEqualTo(STAPEL);
                        schritte.add("loeschen");
                        yield null;
                    }
                    default -> throw new UnsupportedOperationException(methode.getName());
                });
        return new StapelAbschluss(speicher, ablage, (mandant, id) -> {
            assertThat(mandant).isEqualTo(MANDANT);
            assertThat(id).isEqualTo(STAPEL);
            schritte.add("sperren");
            return () -> schritte.add("freigeben");
        });
    }

    private static Auftrag auftrag() {
        return new Auftrag(1, MANDANT, StapelAbschluss.TYP, StapelAbschlussAusloesen.nutzlast(STAPEL), 0);
    }

    private static StapelAbschlussPort.Stand stand(StapelStatus status, StapelEntscheid.Dokument... dokumente) {
        return new StapelAbschlussPort.Stand(STAPEL, status, SHA, 10, StapelSchluessel.eingang(STAPEL),
                Optional.of("v-eingang"), EMPFANGEN, Optional.empty(), Optional.empty(), null, false, null,
                List.of(dokumente));
    }

    private static StapelEntscheid.Dokument dok(StapelEntscheid.Stand status, boolean pflicht, LocalDate bis) {
        return new StapelEntscheid.Dokument(UUID.randomUUID(), status, pflicht, bis);
    }

    private final class Speicher extends StapelAbschlussSpeichern {

        private final StapelAbschlussPort.Stand stand;
        private final List<String> meldungen = new ArrayList<>();
        private boolean festhaltenGelingt = true;

        Speicher(StapelAbschlussPort.Stand stand) {
            super(null, null);
            this.stand = stand;
        }

        @Override
        public Optional<StapelAbschlussPort.Stand> laden(UUID id) {
            schritte.add("laden");
            return Optional.ofNullable(stand);
        }

        @Override
        public boolean archivierungBeginnen(Auftrag auftrag, UUID id, String archivSchluessel) {
            schritte.add("beginnen " + archivSchluessel);
            return true;
        }

        @Override
        public boolean festhalten(Auftrag auftrag, UUID id, String archivSchluessel, String archivVersion,
                                  LocalDate sperreBis, boolean gesetzlichePflicht, LocalDate aufbewahrenBis,
                                  String meldung) {
            schritte.add("festhalten " + archivSchluessel + " " + archivVersion + " " + sperreBis + " "
                    + gesetzlichePflicht + " " + aufbewahrenBis);
            meldungen.add(meldung);
            return festhaltenGelingt;
        }

        @Override
        public boolean verwerfen(Auftrag auftrag, UUID id, String meldung) {
            schritte.add("verwerfen");
            meldungen.add(meldung);
            return true;
        }

        @Override
        public void melden(UUID id, String meldung) {
            meldungen.add(meldung);
        }
    }
}
