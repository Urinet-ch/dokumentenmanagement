package ch.urinet.archiv.stapel.application;

import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.konfiguration.application.KonfigurationLesen;
import ch.urinet.archiv.konfiguration.domain.SteuerMandantenart;
import ch.urinet.archiv.sicherheit.application.Sichtbarkeit;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/** Lese- und Aktionsfälle der Stapel-Web-App. */
@ApplicationScoped
public class StapelWeb {

    private final StapelWebSpeicher speicher;
    private final StapelTrennungSpeicher trennung;
    private final StapelOriginalPort originalPort;
    private final StapelSeitenbildPort seitenbild;
    private final Sichtbarkeit sichtbarkeit;
    private final MandantAufloesung mandant;
    private final KonfigurationLesen konfiguration;
    private final Path arbeitsverzeichnis;

    public StapelWeb(StapelWebSpeicher speicher, StapelTrennungSpeicher trennung,
                     StapelOriginalPort originalPort, StapelSeitenbildPort seitenbild, Sichtbarkeit sichtbarkeit,
                     MandantAufloesung mandant, KonfigurationLesen konfiguration,
                     @ConfigProperty(name = "archiv.arbeit.verzeichnis") Path arbeitsverzeichnis) {
        this.speicher = speicher;
        this.trennung = trennung;
        this.originalPort = originalPort;
        this.seitenbild = seitenbild;
        this.sichtbarkeit = sichtbarkeit;
        this.mandant = mandant;
        this.konfiguration = konfiguration;
        this.arbeitsverzeichnis = arbeitsverzeichnis;
    }

    public List<StapelWebSpeicher.Zusammenfassung> listen(Optional<String> status, Benutzer benutzer) {
        List<StapelWebSpeicher.Zusammenfassung> stapel = speicher.listen(status);
        if (!jahresfreigabeDokumente(benutzer)) {
            return stapel;
        }
        Map<UUID, StapelWebSpeicher.Protokoll> protokolle = speicher.lesenAlle(
                        stapel.stream().map(StapelWebSpeicher.Zusammenfassung::id).toList()).stream()
                .collect(java.util.stream.Collectors.toMap(protokoll -> protokoll.stapel().id(),
                        protokoll -> protokoll));
        List<GepruefterStapel> gepruefteStapel = stapel.stream()
                .map(zusammenfassung -> protokolle.get(zusammenfassung.id()))
                .filter(java.util.Objects::nonNull)
                .map(this::stapelPruefen)
                .flatMap(Optional::stream)
                .toList();
        Set<UUID> dokumentIds = gepruefteStapel.stream()
                .flatMap(geprueft -> geprueft.dokumentIds().stream())
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
        Set<UUID> sichtbareIds = dokumentIds.isEmpty()
                ? Set.of()
                : sichtbarkeit.sichtbareDokumentIds(benutzer, dokumentIds);
        return gepruefteStapel.stream()
                .filter(geprueft -> sichtbareIds.containsAll(geprueft.dokumentIds()))
                .map(geprueft -> geprueft.protokoll().stapel())
                .toList();
    }

    public Optional<StapelWebSpeicher.Protokoll> lesen(UUID id, Benutzer benutzer) {
        Optional<StapelWebSpeicher.Protokoll> gelesen = speicher.lesen(id);
        if (gelesen.isEmpty()) {
            return Optional.empty();
        }
        StapelWebSpeicher.Protokoll protokoll = gelesen.get();
        boolean jahresfreigabe = jahresfreigabeDokumente(benutzer);
        if (jahresfreigabe) {
            return stapelVollstaendigSichtbar(protokoll, benutzer) ? Optional.of(protokoll) : Optional.empty();
        }
        List<StapelWebSpeicher.Dokument> sichtbar = sichtbareDokumente(protokoll, benutzer);
        return Optional.of(protokollFiltern(protokoll, sichtbar));
    }

    public Optional<Seitenvorschau> vorschau(UUID id, int nummer, Benutzer benutzer)
            throws IOException, InterruptedException {
        var vorbereitet = vorschauVorbereiten(id, nummer, benutzer);
        if (vorbereitet.isEmpty()) {
            return Optional.empty();
        }
        var daten = vorbereitet.get();
        Files.createDirectories(arbeitsverzeichnis);
        Path temporär = Files.createTempDirectory(arbeitsverzeichnis, "stapel-vorschau-");
        try {
            byte[] bild = seitenbild.png(() -> {
                Path original = temporär.resolve("original.pdf");
                originalPort.nachArbeitsdateiKopieren(daten.mandant(), daten.stapel(), original);
                return original;
            }, nummer);
            return Optional.of(new Seitenvorschau(bild, daten.dokumentId()));
        } finally {
            dateienLoeschen(temporär);
        }
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public Optional<VorschauDaten> vorschauVorbereiten(UUID id, int nummer, Benutzer benutzer) {
        var protokoll = speicher.lesen(id);
        var seite = protokoll.flatMap(wert -> wert.seiten().stream()
                .filter(eintrag -> eintrag.nummer() == nummer)
                .findFirst());
        boolean uneingeschraenkt = Sichtregel.fuer(benutzer).uneingeschraenkt();
        if (jahresfreigabeDokumente(benutzer)
                && (protokoll.isEmpty() || !stapelVollstaendigSichtbar(protokoll.get(), benutzer)
                || seite.isEmpty())) {
            return Optional.empty();
        }
        if (!uneingeschraenkt
                && (protokoll.isEmpty() || seite.isEmpty()
                || !vorschauseiteSichtbar(protokoll.get(), seite.get(), benutzer))) {
            return Optional.empty();
        }
        var stapel = trennung.laden(id);
        if (stapel.isEmpty() || nummer < 1 || nummer > stapel.get().seiten().size()) {
            return Optional.empty();
        }
        return Optional.of(new VorschauDaten(stapel.get(), mandant.pruefen(),
                seite.map(StapelWebSpeicher.Seite::dokumentId).orElse(null)));
    }

    private record VorschauDaten(StapelTrennungSpeicher.Stapel stapel,
                                 ch.urinet.archiv.mandant.domain.MandantCode mandant, UUID dokumentId) {
    }

    public record Seitenvorschau(byte[] bild, UUID dokumentId) {
    }

    public void aktion(UUID id, StapelWebSpeicher.AuftragAktion aktion) {
        speicher.aktion(id, aktion);
    }

    private StapelWebSpeicher.Protokoll protokollFiltern(StapelWebSpeicher.Protokoll protokoll,
                                                          List<StapelWebSpeicher.Dokument> dokumente) {
        Set<UUID> ids = dokumente.stream().map(StapelWebSpeicher.Dokument::id)
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
        List<StapelWebSpeicher.Seite> seiten = protokoll.seiten().stream()
                .map(seite -> seite.dokumentId() == null || ids.contains(seite.dokumentId()) ? seite
                        : new StapelWebSpeicher.Seite(seite.nummer(), seite.typ(), seite.knappLeer(), null, null))
                .toList();
        return new StapelWebSpeicher.Protokoll(protokoll.stapel(), seiten, dokumente, protokoll.meldungen());
    }

    private List<StapelWebSpeicher.Dokument> sichtbareDokumente(StapelWebSpeicher.Protokoll protokoll,
                                                                 Benutzer benutzer) {
        Set<UUID> sichtbareIds = sichtbarkeit.sichtbareDokumentIds(benutzer,
                protokoll.dokumente().stream().map(StapelWebSpeicher.Dokument::id).toList());
        return protokoll.dokumente().stream()
                .filter(dokument -> sichtbareIds.contains(dokument.id()))
                .toList();
    }

    private boolean stapelVollstaendigSichtbar(StapelWebSpeicher.Protokoll protokoll, Benutzer benutzer) {
        return stapelPruefen(protokoll)
                .filter(geprueft -> sichtbarkeit.sichtbareDokumentIds(benutzer, geprueft.dokumentIds())
                        .containsAll(geprueft.dokumentIds()))
                .isPresent();
    }

    private boolean vorschauseiteSichtbar(StapelWebSpeicher.Protokoll protokoll, StapelWebSpeicher.Seite seite,
                                           Benutzer benutzer) {
        if (seite.dokumentId() != null) {
            return sichtbarkeit.sichtbareDokumentIds(benutzer, List.of(seite.dokumentId()))
                    .contains(seite.dokumentId());
        }
        return stapelVollstaendigSichtbar(protokoll, benutzer);
    }

    private Optional<GepruefterStapel> stapelPruefen(StapelWebSpeicher.Protokoll protokoll) {
        StapelWebSpeicher.Zusammenfassung stapel = protokoll.stapel();
        List<StapelWebSpeicher.Dokument> dokumente = protokoll.dokumente();
        if (dokumente.isEmpty() || stapel.dokumente() == null || stapel.dokumente() != dokumente.size()
                || stapel.seiten() == null || stapel.seiten() != protokoll.seiten().size()) {
            return Optional.empty();
        }
        Set<UUID> dokumentIds = dokumente.stream().map(StapelWebSpeicher.Dokument::id)
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
        if (dokumentIds.size() != dokumente.size()
                || protokoll.seiten().stream().anyMatch(seite -> seite.dokumentId() != null
                        && !dokumentIds.contains(seite.dokumentId()))
                || protokoll.seiten().stream().anyMatch(seite -> switch (seite.typ()) {
                    case "INHALT", "LEER" -> seite.dokumentId() == null;
                    case "TRENN", "ORDNER" -> seite.dokumentId() != null;
                    default -> true;
                })
                || dokumente.stream().anyMatch(dokument -> protokoll.seiten().stream()
                        .noneMatch(seite -> dokument.id().equals(seite.dokumentId())))) {
            return Optional.empty();
        }
        return Optional.of(new GepruefterStapel(protokoll, dokumentIds));
    }

    private boolean jahresfreigabeDokumente(Benutzer benutzer) {
        return benutzer.rolle() == Rolle.TREUHAENDER
                && konfiguration.aktuell().steuer().mandantenart() == SteuerMandantenart.PRIVAT;
    }

    private record GepruefterStapel(StapelWebSpeicher.Protokoll protokoll, Set<UUID> dokumentIds) {
    }

    private static void dateienLoeschen(Path verzeichnis) throws IOException {
        if (!Files.exists(verzeichnis)) {
            return;
        }
        try (Stream<Path> pfade = Files.walk(verzeichnis)) {
            for (Path pfad : pfade.sorted(java.util.Comparator.reverseOrder()).toList()) {
                Files.delete(pfad);
            }
        }
    }
}
