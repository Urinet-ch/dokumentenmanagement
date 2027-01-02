package ch.urinet.archiv.dokument.application;

import ch.urinet.archiv.dokument.application.DokumentStatusPort.Stand;
import ch.urinet.archiv.dokument.application.DokumentVerarbeitungPort.KiStand;
import ch.urinet.archiv.dokument.domain.Dokument;
import ch.urinet.archiv.dokument.domain.DokumentStatus;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.konfiguration.domain.Konfiguration;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.verarbeitung.application.AuftragService;
import ch.urinet.archiv.verarbeitung.application.KlassifizierungVerwalten;
import ch.urinet.archiv.verarbeitung.application.VerarbeitenHandler;
import ch.urinet.archiv.verarbeitung.application.VerarbeitungSpeichern;
import ch.urinet.archiv.verarbeitung.domain.AuftragTyp;
import ch.urinet.archiv.verarbeitung.domain.Nutzlast;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class KiVorschlagNeuAnfordernTest {

    private static final UUID ID = UUID.fromString("12345678-1234-1234-1234-123456789abc");
    private static final int VERSION = 7;
    private static final Instant EINGANG = Instant.parse("2026-01-01T00:00:00Z");
    private static final Benutzer BENUTZER = new Benutzer("inhaber", Rolle.INHABER);

    @Test
    void lokalerVorschlagReihtOnlineAuftragMitDokumentUndVersionEin() {
        var umgebung = new Umgebung(false, true, false);

        umgebung.service.anfordern(BENUTZER, ID, VERSION);

        assertThat(umgebung.auftraege.nutzlasten).containsExactly(new Nutzlast(Map.of(
                VerarbeitenHandler.DOKUMENT_ID, ID,
                VerarbeitenHandler.DOKUMENT_VERSION, VERSION,
                VerarbeitungSpeichern.ONLINE_VORSCHLAG_ANFORDERN, true)));
        assertThat(umgebung.aufgehobeneSperren).containsExactly(ID);
    }

    @Test
    void vorhandenerOnlineVorschlagVerhindertNeuenAuftrag() {
        var umgebung = new Umgebung(true, true, false);

        umgebung.abgelehntOhneAuftrag();
    }

    @Test
    void fehlenderHandlerVerhindertNeuenAuftrag() {
        var umgebung = new Umgebung(false, false, false);

        umgebung.abgelehntOhneAuftrag();
    }

    @Test
    void laufenderAuftragVerhindertNeuenAuftrag() {
        var umgebung = new Umgebung(false, true, true);

        umgebung.abgelehntOhneAuftrag();
    }

    private static final class Umgebung {
        private final Auftraege auftraege;
        private final List<UUID> aufgehobeneSperren = new ArrayList<>();
        private final KiVorschlagNeuAnfordern service;

        private Umgebung(boolean onlineVorschlag, boolean handler, boolean laufend) {
            auftraege = new Auftraege(handler, laufend);
            Dokument dokument = new Dokument(ID, null, null, null, EINGANG, null, List.of(), "PERSONAL", null,
                    BENUTZER.id(), DokumentStatus.EINGANGSKORB, null, null, null, null, false, null, VERSION, null,
                    false, null, null, null, null, null, null, null, null, null, null, null, null, "lokales-modell");
            Stand stand = new Stand(ID, DokumentStatus.EINGANGSKORB, VERSION, EINGANG, false, Set.of(), List.of());
            KiStand kiStand = new KiStand(ID, DokumentStatus.EINGANGSKORB, false, VERSION, false, true, null,
                    EINGANG, Optional.empty(), null, Optional.empty(), onlineVorschlag);
            DokumentRepository repository = proxy(DokumentRepository.class, "finden", Optional.of(dokument));
            DokumentStatusPort status = proxy(DokumentStatusPort.class, "stand", Optional.of(stand));
            DokumentVerarbeitungPort verarbeitung = proxy(DokumentVerarbeitungPort.class, "kiStandLaden",
                    Optional.of(kiStand));
            DokumentEreignisse ereignisse = proxy(DokumentEreignisse.class, "vorAenderung", null);
            var konfiguration = new Konfiguration(1, null, List.of(), List.of(), List.of(),
                    new Konfiguration.KiTexte("", "", true));
            var klassifizierung = new KlassifizierungVerwalten(null, null, null, null, null, null, null, null, 1, 1) {
                @Override
                public void sperrenAufheben(UUID id, Benutzer benutzer) {
                    assertThat(benutzer).isEqualTo(BENUTZER);
                    aufgehobeneSperren.add(id);
                }
            };
            service = new KiVorschlagNeuAnfordern(repository, status, verarbeitung, auftraege,
                    () -> konfiguration, ereignisse, klassifizierung);
        }

        private void abgelehntOhneAuftrag() {
            assertThatThrownBy(() -> service.anfordern(BENUTZER, ID, VERSION))
                    .isInstanceOfSatisfying(FachFehler.class,
                            fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.STATUS_KONFLIKT));
            assertThat(auftraege.nutzlasten).isEmpty();
            assertThat(aufgehobeneSperren).isEmpty();
        }
    }

    private static final class Auftraege extends AuftragService {
        private final boolean handler;
        private final boolean laufend;
        private final List<Nutzlast> nutzlasten = new ArrayList<>();

        private Auftraege(boolean handler, boolean laufend) {
            super(null, null, null, null);
            this.handler = handler;
            this.laufend = laufend;
        }

        @Override
        public boolean hatHandler(AuftragTyp typ) {
            assertThat(typ).isEqualTo(VerarbeitungSpeichern.KI_VORSCHLAG);
            return handler;
        }

        @Override
        public boolean offenOderLaufendMit(AuftragTyp typ, String schluessel, Object wert) {
            assertThat(typ).isEqualTo(VerarbeitungSpeichern.KI_VORSCHLAG);
            assertThat(schluessel).isEqualTo(VerarbeitenHandler.DOKUMENT_ID);
            assertThat(wert).isEqualTo(ID);
            return laufend;
        }

        @Override
        public long einreihen(AuftragTyp typ, Nutzlast nutzlast) {
            assertThat(typ).isEqualTo(VerarbeitungSpeichern.KI_VORSCHLAG);
            nutzlasten.add(nutzlast);
            return 1;
        }
    }

    private static <T> T proxy(Class<T> typ, String methode, Object ergebnis) {
        return typ.cast(Proxy.newProxyInstance(typ.getClassLoader(), new Class<?>[]{typ},
                (objekt, aufruf, argumente) -> {
                    if (!aufruf.getName().equals(methode)) {
                        throw new AssertionError(aufruf.getName());
                    }
                    return ergebnis;
                }));
    }
}
