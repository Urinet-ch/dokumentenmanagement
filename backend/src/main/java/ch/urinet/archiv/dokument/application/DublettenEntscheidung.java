package ch.urinet.archiv.dokument.application;

import ch.urinet.archiv.dokument.application.DublettenRepository.Dublette;
import ch.urinet.archiv.dokument.domain.DubletteAktion;
import ch.urinet.archiv.dokument.domain.Dokument;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.gemeinsam.domain.PflichtfelderFehlen;
import ch.urinet.archiv.importe.application.quelle.QuellenRegister;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Führt einen menschlichen Entscheid über einen offenen Dublettentreffer aus. */
@ApplicationScoped
@Transactional
public class DublettenEntscheidung {

    private static final int GRUND_MAX = 1000;

    private final DublettenRepository dubletten;
    private final DokumentRepository dokumente;
    private final DokumentVerwerfen verwerfen;
    private final QuellenRegister quellen;

    public DublettenEntscheidung(DublettenRepository dubletten, DokumentRepository dokumente,
                                 DokumentVerwerfen verwerfen, QuellenRegister quellen) {
        this.dubletten = dubletten;
        this.dokumente = dokumente;
        this.verwerfen = verwerfen;
        this.quellen = quellen;
    }

    public List<Dublette> offeneFuerDokument(UUID dokumentId) {
        return dubletten.offeneFuerDokument(dokumentId);
    }

    public boolean sichtbar(UUID dokumentId, Benutzer benutzer) {
        return dokumente.finden(dokumentId, Sichtregel.fuer(benutzer)).isPresent();
    }

    public Set<UUID> sichtbareIds(Collection<UUID> dokumentIds, Benutzer benutzer) {
        return dokumente.sichtbareIds(dokumentIds, Sichtregel.fuer(benutzer));
    }

    public void entscheiden(Benutzer benutzer, UUID dubletteId, DubletteAktion aktion, String grund) {
        Dublette dublette = dubletten.dubletteSperren(dubletteId)
                .orElseThrow(() -> new FachFehler(Fehlercode.NICHT_GEFUNDEN));
        if (!"OFFEN".equals(dublette.status())) {
            throw new FachFehler(Fehlercode.DUBLETTE_STATUS);
        }
        String text = grund == null ? null : grund.strip();
        if (aktion != DubletteAktion.KEIN_DUPLIKAT && (text == null || text.isEmpty())) {
            throw new PflichtfelderFehlen(List.of("grund"));
        }
        if (text != null && text.length() > GRUND_MAX) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        Dokument dokument = dokumente.finden(dublette.dokumentId(), Sichtregel.fuer(benutzer))
                .orElseThrow(() -> new FachFehler(Fehlercode.NICHT_GEFUNDEN));

        if (aktion != DubletteAktion.KEIN_DUPLIKAT) {
            quellen.dubletteFachlichEntschieden(dokument.id(), dubletteId);
        }
        switch (aktion) {
            case KEIN_DUPLIKAT -> dubletten.entscheiden(dubletteId, aktion, benutzer.id(), text);
            case FASSUNG, UNTERSCHRIEBEN, ANHANG -> {
                sichtbarkeitPruefen(dublette.kandidatId(), benutzer);
                dubletten.verknuepfen(dubletteId, aktion, benutzer.id(), text);
            }
            case HAUPTFASSUNG_WECHSELN -> {
                sichtbarkeitPruefen(dublette.kandidatId(), benutzer);
                dubletten.hauptsacheWechseln(dubletteId, benutzer.id(), text);
            }
            case VERWERFEN -> {
                verwerfen.verwerfen(benutzer, dokument.id(), dokument.version(), text);
                dubletten.verwerfen(dubletteId, benutzer.id(), text);
            }
        }
    }

    private void sichtbarkeitPruefen(UUID dokumentId, Benutzer benutzer) {
        if (!sichtbar(dokumentId, benutzer)) {
            throw new FachFehler(Fehlercode.NICHT_GEFUNDEN);
        }
    }
}
