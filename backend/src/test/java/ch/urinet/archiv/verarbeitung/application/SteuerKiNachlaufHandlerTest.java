package ch.urinet.archiv.verarbeitung.application;

import ch.urinet.archiv.ki.application.KiPort;
import ch.urinet.archiv.ki.application.KiVerbrauchPort;
import ch.urinet.archiv.ki.application.MetadatenExtraktion;
import ch.urinet.archiv.ki.application.SteuerNachlaufBudget;
import ch.urinet.archiv.ki.application.SteuerNachlaufBudgetErschoepft;
import ch.urinet.archiv.ki.application.SteuerNachlaufDeaktiviert;
import ch.urinet.archiv.ki.application.SteuerNachlaufPort;
import ch.urinet.archiv.ki.application.SteuerNachlaufSpeichern;
import ch.urinet.archiv.ki.application.SteuerVorschlagAblage;
import ch.urinet.archiv.steuer.domain.SteuerKategorie;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.domain.Nutzlast;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SteuerKiNachlaufHandlerTest {

    @Test
    @Tag("req-2.6")
    void erreichtesBudgetStopptDenAuftragVorDemLadenUndModellaufruf() throws Exception {
        UUID dokumentId = UUID.randomUUID();
        AtomicBoolean dokumenteGeladen = new AtomicBoolean();
        SteuerNachlaufPort nachlauf = new SteuerNachlaufPort() {
            @Override
            public List<ArchivierterBeleg> archivierteDokumenteLaden(Set<UUID> ids) {
                dokumenteGeladen.set(true);
                return List.of();
            }

        };
        KiVerbrauchPort verbrauch = new KiVerbrauchPort() {
            @Override
            public void erfassen(String zweck, KiPort.Verbrauch wert) {
            }

            @Override
            public long tokensSeit(String zweck, Instant seit) {
                return 100;
            }
        };
        SteuerNachlaufSpeichern speichern = null;
        SteuerKiNachlaufHandler handler = new SteuerKiNachlaufHandler(nachlauf, speichern,
                new SteuerNachlaufBudget(verbrauch, 100), null, ablage(new AtomicBoolean(true)));
        Auftrag auftrag = new Auftrag(1, new MandantCode("test"), SteuerKiNachlaufHandler.TYP,
                new Nutzlast(Map.of("dokument1", dokumentId)), 1);

        assertThatThrownBy(() -> handler.ausfuehren(auftrag))
                .isInstanceOf(SteuerNachlaufBudgetErschoepft.class);

        assertThat(dokumenteGeladen).isFalse();
    }

    @Test
    void erreichtesBudgetZwischenDokumentenStopptVorDemNaechstenModellaufruf() {
        UUID erstes = UUID.randomUUID();
        UUID zweites = UUID.randomUUID();
        AtomicLong token = new AtomicLong();
        List<UUID> verarbeitet = new ArrayList<>();
        SteuerNachlaufPort nachlauf = ids -> ids.stream()
                .map(id -> new SteuerNachlaufPort.ArchivierterBeleg(id, "synthetisch", LocalDate.of(2026, 1, 1)))
                .toList();
        KiVerbrauchPort verbrauch = new KiVerbrauchPort() {
            public void erfassen(String zweck, KiPort.Verbrauch wert) {
            }

            public long tokensSeit(String zweck, Instant seit) {
                return token.get();
            }
        };
        MetadatenExtraktion extraktion = new MetadatenExtraktion(null, null, null, null, null, null, null, null,
                Duration.ofSeconds(1)) {
            @Override
            public java.util.Optional<ch.urinet.archiv.ki.domain.Vorschlag> vorschlagen(Eingabe eingabe) {
                verarbeitet.add(eingabe.dokumentId());
                token.set(100);
                return java.util.Optional.of(leererVorschlag());
            }
        };
        List<UUID> gespeichert = new ArrayList<>();
        SteuerNachlaufSpeichern speichern = new SteuerNachlaufSpeichern(null, null, null) {
            @Override
            public void speichern(Auftrag auftrag, UUID dokumentId,
                                  List<ch.urinet.archiv.ki.domain.SteuerVorschlag> vorschlaege,
                                  long fertigMaske) {
                gespeichert.add(dokumentId);
            }
        };
        SteuerKiNachlaufHandler handler = new SteuerKiNachlaufHandler(nachlauf, speichern,
                new SteuerNachlaufBudget(verbrauch, 100), extraktion, ablage(new AtomicBoolean(true)));
        Auftrag auftrag = new Auftrag(1, new MandantCode("test"), SteuerKiNachlaufHandler.TYP,
                new Nutzlast(Map.of("dokument1", erstes, "dokument2", zweites)), 1);

        assertThatThrownBy(() -> handler.ausfuehren(auftrag))
                .isInstanceOf(SteuerNachlaufBudgetErschoepft.class);
        assertThat(verarbeitet).containsExactly(erstes);
        assertThat(gespeichert).containsExactly(erstes);
    }

    @Test
    void setztNachBudgetfehlerNurNochNichtGespeicherteDokumenteFort() throws Exception {
        UUID erstes = UUID.randomUUID();
        UUID zweites = UUID.randomUUID();
        List<UUID> verarbeitet = new ArrayList<>();
        List<Long> masken = new ArrayList<>();
        SteuerNachlaufPort nachlauf = ids -> ids.stream()
                .map(id -> new SteuerNachlaufPort.ArchivierterBeleg(id, "synthetisch", LocalDate.of(2026, 1, 1)))
                .toList();
        MetadatenExtraktion extraktion = new MetadatenExtraktion(null, null, null, null, null, null, null, null,
                Duration.ofSeconds(1)) {
            @Override
            public java.util.Optional<ch.urinet.archiv.ki.domain.Vorschlag> vorschlagen(Eingabe eingabe) {
                verarbeitet.add(eingabe.dokumentId());
                return java.util.Optional.of(leererVorschlag());
            }
        };
        SteuerNachlaufSpeichern speichern = new SteuerNachlaufSpeichern(null, null, null) {
            @Override
            public void speichern(Auftrag auftrag, UUID dokumentId,
                                  List<ch.urinet.archiv.ki.domain.SteuerVorschlag> vorschlaege,
                                  long fertigMaske) {
                masken.add(fertigMaske);
            }
        };
        Auftrag auftrag = new Auftrag(1, new MandantCode("test"), SteuerKiNachlaufHandler.TYP,
                new Nutzlast(Map.of("dokument1", erstes, "dokument2", zweites, "fertigMaske", 1L)), 2);
        SteuerKiNachlaufHandler handler = new SteuerKiNachlaufHandler(nachlauf, speichern,
                new SteuerNachlaufBudget(new ch.urinet.archiv.ki.application.KiVerbrauchPort() {
                    @Override
                    public void erfassen(String zweck, ch.urinet.archiv.ki.application.KiPort.Verbrauch verbrauch) {
                    }

                    @Override
                    public long tokensSeit(String zweck, java.time.Instant seit) {
                        return 0;
                    }
                }, 100), extraktion, ablage(new AtomicBoolean(true)));

        handler.ausfuehren(auftrag);

        assertThat(verarbeitet).containsExactly(zweites);
        assertThat(masken).containsExactly(3L);
    }

    @Test
    void fehlendeModellantwortMarkiertDasDokumentNichtAlsErledigt() {
        UUID id = UUID.randomUUID();
        SteuerNachlaufPort nachlauf = ids -> List.of(new SteuerNachlaufPort.ArchivierterBeleg(
                id, "synthetisch", LocalDate.of(2026, 1, 1)));
        MetadatenExtraktion extraktion = new MetadatenExtraktion(null, null, null, null, null, null, null, null,
                Duration.ofSeconds(1)) {
            @Override
            public java.util.Optional<ch.urinet.archiv.ki.domain.Vorschlag> vorschlagen(Eingabe eingabe) {
                return java.util.Optional.empty();
            }
        };
        KiVerbrauchPort verbrauch = new KiVerbrauchPort() {
            public void erfassen(String zweck, KiPort.Verbrauch wert) { }
            public long tokensSeit(String zweck, Instant seit) { return 0; }
        };
        var handler = new SteuerKiNachlaufHandler(nachlauf, null, new SteuerNachlaufBudget(verbrauch, 100),
                extraktion, ablage(new AtomicBoolean(true)));
        var auftrag = new Auftrag(1, new MandantCode("test"), SteuerKiNachlaufHandler.TYP,
                new Nutzlast(Map.of("dokument1", id)), 1);
        assertThatThrownBy(() -> handler.ausfuehren(auftrag))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ohne verwertbare Modellantwort");
    }

    @Test
    void deaktivierungStopptVorJedemWeiterenKiAufruf() throws Exception {
        UUID erstes = UUID.randomUUID();
        UUID zweites = UUID.randomUUID();
        AtomicBoolean aktiv = new AtomicBoolean(false);
        List<UUID> aufrufe = new ArrayList<>();
        List<Long> masken = new ArrayList<>();
        AtomicInteger kiAufrufe = new AtomicInteger();
        SteuerNachlaufPort nachlauf = ids -> ids.stream()
                .map(id -> new SteuerNachlaufPort.ArchivierterBeleg(id, "synthetisch", LocalDate.of(2026, 1, 1)))
                .toList();
        KiPort ki = new KiPort() {
            public Antwort metadaten(Anfrage anfrage) { kiAufrufe.incrementAndGet(); return null; }
            public WissensAntwort wissensIngest(WissensAnfrage anfrage) { throw new AssertionError(); }
            public String antwortschema() { throw new AssertionError(); }
            public List<String> artCodes() { throw new AssertionError(); }
        };
        MetadatenExtraktion extraktion = new MetadatenExtraktion(ki, null, null, null, null, null, null, null,
                Duration.ofSeconds(1)) {
            @Override
            public java.util.Optional<ch.urinet.archiv.ki.domain.Vorschlag> vorschlagen(Eingabe eingabe) {
                aufrufe.add(eingabe.dokumentId());
                ki.metadaten(null);
                aktiv.set(false);
                return java.util.Optional.of(leererVorschlag());
            }
        };
        SteuerNachlaufSpeichern speichern = new SteuerNachlaufSpeichern(null, null, null) {
            @Override
            public void speichern(Auftrag auftrag, UUID dokumentId,
                                  List<ch.urinet.archiv.ki.domain.SteuerVorschlag> vorschlaege, long maske) {
                masken.add(maske);
            }
        };
        KiVerbrauchPort verbrauch = new KiVerbrauchPort() {
            public void erfassen(String zweck, KiPort.Verbrauch wert) { }
            public long tokensSeit(String zweck, Instant seit) { return 0; }
        };
        var handler = new SteuerKiNachlaufHandler(nachlauf, speichern, new SteuerNachlaufBudget(verbrauch, 100),
                extraktion, ablage(aktiv));
        var auftrag = new Auftrag(1, new MandantCode("test"), SteuerKiNachlaufHandler.TYP,
                new Nutzlast(Map.of("dokument1", erstes, "dokument2", zweites)), 1);

        assertThatThrownBy(() -> handler.ausfuehren(auftrag)).isInstanceOf(SteuerNachlaufDeaktiviert.class);
        assertThat(aufrufe).isEmpty();
        assertThat(kiAufrufe).hasValue(0);
        assertThat(masken).isEmpty();
        aktiv.set(true);
        assertThatThrownBy(() -> handler.ausfuehren(auftrag)).isInstanceOf(SteuerNachlaufDeaktiviert.class);
        assertThat(aufrufe).containsExactly(erstes);
        assertThat(kiAufrufe).hasValue(1);
        assertThat(masken).containsExactly(1L);
    }

    private static SteuerVorschlagAblage ablage(AtomicBoolean aktiv) {
        return new SteuerVorschlagAblage() {
            public boolean steuerfunktionAktiv() { return aktiv.get(); }
            public List<SteuerKategorie> aktiveKategorien() { return List.of(); }
            public java.util.Optional<SteuerKategorie> aktiveKategorie(String code) { return java.util.Optional.empty(); }
            public java.util.Optional<ch.urinet.archiv.dokumentart.domain.Vertraulichkeit>
                    mindestVertraulichkeit(String code) { return java.util.Optional.empty(); }
            public List<SteuerKategorie> kategorien(MandantCode mandant) { return List.of(); }
            public List<ch.urinet.archiv.ki.domain.SteuerVorschlag> vorschlaegeSpeichern(UUID id,
                    List<ch.urinet.archiv.ki.domain.SteuerVorschlag> vorschlaege) { throw new AssertionError(); }
            public int kiVorschlaegeVerwerfen(UUID id) { return 0; }
        };
    }

    private static ch.urinet.archiv.ki.domain.Vorschlag leererVorschlag() {
        return new ch.urinet.archiv.ki.domain.Vorschlag(null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, List.of(), Map.of(), false, null);
    }
}
