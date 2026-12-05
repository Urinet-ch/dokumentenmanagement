package ch.urinet.archiv.stapel.application;

import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.konfiguration.application.KonfigurationLesen;
import ch.urinet.archiv.konfiguration.domain.SteuerMandantenart;
import ch.urinet.archiv.sicherheit.application.Sichtbarkeit;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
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

    public List<StapelWebSpeicher.Zusammenfassung> listen(Optional<String> status) {
        return speicher.listen(status);
    }

    public Optional<StapelWebSpeicher.Protokoll> lesen(UUID id, Benutzer benutzer) {
        return speicher.lesen(id).map(protokoll -> {
            List<StapelWebSpeicher.Dokument> sichtbar = protokoll.dokumente().stream()
                    .filter(dokument -> sichtbarkeit.sichtbar(benutzer, dokument.id())).toList();
            var sichtbareIds = sichtbar.stream().map(StapelWebSpeicher.Dokument::id)
                    .collect(java.util.stream.Collectors.toUnmodifiableSet());
            List<StapelWebSpeicher.Seite> seiten = protokoll.seiten().stream()
                    .map(seite -> seite.dokumentId() == null || sichtbareIds.contains(seite.dokumentId()) ? seite
                            : new StapelWebSpeicher.Seite(seite.nummer(), seite.typ(), seite.knappLeer(),
                                    null, null))
                    .toList();
            return new StapelWebSpeicher.Protokoll(protokoll.stapel(), seiten, sichtbar, protokoll.meldungen());
        });
    }

    public Optional<byte[]> vorschau(UUID id, int nummer, Benutzer benutzer) throws IOException, InterruptedException {
        var stapel = trennung.laden(id);
        if (stapel.isEmpty() || nummer < 1 || nummer > stapel.get().seiten().size()) {
            return Optional.empty();
        }
        if (benutzer.rolle() == Rolle.TREUHAENDER
                && konfiguration.aktuell().steuer().mandantenart() == SteuerMandantenart.PRIVAT) {
            var protokoll = speicher.lesen(id);
            if (protokoll.isEmpty() || protokoll.get().seiten().stream()
                    .filter(seite -> seite.nummer() == nummer)
                    .noneMatch(seite -> seite.dokumentId() != null
                            && sichtbarkeit.sichtbar(benutzer, seite.dokumentId()))) {
                return Optional.empty();
            }
        }
        Files.createDirectories(arbeitsverzeichnis);
        Path temporär = Files.createTempDirectory(arbeitsverzeichnis, "stapel-vorschau-");
        try {
            Path original = temporär.resolve("original.pdf");
            originalPort.nachArbeitsdateiKopieren(mandant.pruefen(), stapel.get(), original);
            return Optional.of(seitenbild.png(original, nummer));
        } finally {
            dateienLoeschen(temporär);
        }
    }

    public void aktion(UUID id, StapelWebSpeicher.AuftragAktion aktion) {
        speicher.aktion(id, aktion);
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
