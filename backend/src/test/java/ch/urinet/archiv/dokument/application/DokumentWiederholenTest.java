package ch.urinet.archiv.dokument.application;

import ch.urinet.archiv.dokument.application.DokumentStatusPort.Stand;
import ch.urinet.archiv.dokument.domain.Dokument;
import ch.urinet.archiv.dokument.domain.DokumentStatus;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import ch.urinet.archiv.verarbeitung.application.AuftragService;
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

class DokumentWiederholenTest {

    private static final Benutzer INHABER = new Benutzer("probe-inhaber", Rolle.INHABER);
    private static final int VERSION = 7;

    @Test
    void reihtJeNachFehlerstatusDenPassendenAuftragMitDerUebergebenenSichtEin() {
        Sichtregel inhaberSicht = Sichtregel.fuer(INHABER);
        Fall verarbeitung = new Fall(DokumentStatus.FEHLER, VERSION, VERSION, true);

        assertThat(verarbeitung.dienst.wiederholen(INHABER, verarbeitung.id, VERSION)).isEqualTo(VERSION + 1);
        assertThat(verarbeitung.sichten).containsExactly(inhaberSicht);
        assertThat(verarbeitung.statusAufrufe).containsExactly("stand", "verarbeitungWiederholen");
        assertThat(verarbeitung.auftraege).containsExactly(new Eingereihter(DokumentErfassen.VERARBEITEN,
                new Nutzlast(Map.of(DokumentErfassen.NUTZLAST_DOKUMENT, verarbeitung.id))));
        assertThat(verarbeitung.ereignisse).containsExactly("vorAenderung", "geaendert");

        Sichtregel websitenErfassung = Sichtregel.fuerWebseitenErfassung("bulletin");
        Fall archivierung = new Fall(DokumentStatus.ARCHIVIERUNG_FEHLER, VERSION, VERSION, true);

        assertThat(archivierung.dienst.wiederholen(INHABER, websitenErfassung, archivierung.id, VERSION))
                .isEqualTo(VERSION + 1);
        assertThat(archivierung.sichten).containsExactly(websitenErfassung);
        assertThat(archivierung.statusAufrufe).containsExactly("stand", "archivierungWiederholen");
        assertThat(archivierung.auftraege).containsExactly(new Eingereihter(DokumentBestaetigen.ARCHIVIEREN,
                new Nutzlast(Map.of(DokumentBestaetigen.NUTZLAST_DOKUMENT, archivierung.id))));
        assertThat(archivierung.ereignisse).containsExactly("vorAenderung", "geaendert");
    }

    @Test
    void beideVersionspruefungenLehnenAbOhneStatuswechselOderAuftrag() {
        Fall dokumentVeraltet = new Fall(DokumentStatus.FEHLER, VERSION - 1, VERSION, true);
        Fall standVeraltet = new Fall(DokumentStatus.ARCHIVIERUNG_FEHLER, VERSION, VERSION + 1, true);

        assertThatThrownBy(() -> dokumentVeraltet.dienst.wiederholen(INHABER, dokumentVeraltet.id, VERSION))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.VERSION_KONFLIKT));
        assertThat(dokumentVeraltet.statusAufrufe).isEmpty();
        assertThat(dokumentVeraltet.ereignisse).isEmpty();
        assertThat(dokumentVeraltet.auftraege).isEmpty();

        assertThatThrownBy(() -> standVeraltet.dienst.wiederholen(INHABER, standVeraltet.id, VERSION))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.VERSION_KONFLIKT));
        assertThat(standVeraltet.statusAufrufe).containsExactly("stand");
        assertThat(standVeraltet.ereignisse).containsExactly("vorAenderung");
        assertThat(standVeraltet.auftraege).isEmpty();
    }

    @Test
    void abgewieseneStatuswechselReihenKeinenAuftragEin() {
        Fall verarbeitungAbgewiesen = new Fall(DokumentStatus.FEHLER, VERSION, VERSION, false);
        Fall archivierungAbgewiesen = new Fall(DokumentStatus.ARCHIVIERUNG_FEHLER, VERSION, VERSION, false);

        assertThatThrownBy(() -> verarbeitungAbgewiesen.dienst.wiederholen(
                INHABER, verarbeitungAbgewiesen.id, VERSION))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.STATUS_KONFLIKT));
        assertThat(verarbeitungAbgewiesen.statusAufrufe).containsExactly("stand", "verarbeitungWiederholen");
        assertThat(verarbeitungAbgewiesen.ereignisse).containsExactly("vorAenderung");
        assertThat(verarbeitungAbgewiesen.auftraege).isEmpty();

        assertThatThrownBy(() -> archivierungAbgewiesen.dienst.wiederholen(
                INHABER, archivierungAbgewiesen.id, VERSION))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.STATUS_KONFLIKT));
        assertThat(archivierungAbgewiesen.statusAufrufe).containsExactly("stand", "archivierungWiederholen");
        assertThat(archivierungAbgewiesen.ereignisse).containsExactly("vorAenderung");
        assertThat(archivierungAbgewiesen.auftraege).isEmpty();
    }

    private record Eingereihter(AuftragTyp typ, Nutzlast nutzlast) {
    }

    private static final class Fall {
        private final UUID id = UUID.randomUUID();
        private final List<Sichtregel> sichten = new ArrayList<>();
        private final List<String> statusAufrufe = new ArrayList<>();
        private final List<String> ereignisse = new ArrayList<>();
        private final List<Eingereihter> auftraege = new ArrayList<>();
        private final DokumentWiederholen dienst;

        private Fall(DokumentStatus status, int dokumentVersion, int standVersion, boolean wechselAkzeptiert) {
            DokumentRepository repository = proxy(DokumentRepository.class, (p, methode, args) -> {
                if (!methode.getName().equals("finden")) {
                    throw new AssertionError(methode.getName());
                }
                sichten.add((Sichtregel) args[1]);
                return Optional.of(dokument(status, dokumentVersion));
            });
            DokumentStatusPort statusPort = proxy(DokumentStatusPort.class, (p, methode, args) -> switch (
                    methode.getName()) {
                case "stand" -> {
                    statusAufrufe.add("stand");
                    yield Optional.of(new Stand(id, status, standVersion, Instant.EPOCH, false, Set.of(), List.of()));
                }
                case "verarbeitungWiederholen", "archivierungWiederholen" -> {
                    statusAufrufe.add(methode.getName());
                    yield wechselAkzeptiert;
                }
                default -> throw new AssertionError(methode.getName());
            });
            AuftragService auftragService = new AuftragService(null, null, null, null) {
                @Override
                public long einreihen(AuftragTyp typ, Nutzlast nutzlast) {
                    auftraege.add(new Eingereihter(typ, nutzlast));
                    return auftraege.size();
                }
            };
            DokumentEreignisse dokumentEreignisse = proxy(DokumentEreignisse.class, (p, methode, args) -> {
                if (!methode.getName().equals("vorAenderung") && !methode.getName().equals("geaendert")) {
                    throw new AssertionError(methode.getName());
                }
                ereignisse.add(methode.getName());
                return null;
            });
            dienst = new DokumentWiederholen(repository, statusPort, auftragService, dokumentEreignisse);
        }

        private Dokument dokument(DokumentStatus status, int version) {
            return new Dokument(id, null, null, null, Instant.EPOCH, "UPLOAD", List.of(), null, null, INHABER.id(),
                    status, null, null, null, null, false, "{}", version, null, false, null, null, null, null, null,
                    null, null, null, null, null, null, null);
        }
    }

    private static <T> T proxy(Class<T> typ, java.lang.reflect.InvocationHandler handler) {
        return typ.cast(Proxy.newProxyInstance(typ.getClassLoader(), new Class<?>[]{typ}, handler));
    }
}
