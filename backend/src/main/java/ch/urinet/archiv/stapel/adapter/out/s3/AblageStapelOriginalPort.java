package ch.urinet.archiv.stapel.adapter.out.s3;

import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.ablage.domain.Kopie;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.stapel.application.StapelOriginalPort;
import ch.urinet.archiv.stapel.application.StapelTrennungSpeicher;
import jakarta.enterprise.context.ApplicationScoped;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Objects;

/** Liest die festgehaltene Version des Stapel-Originals und verifiziert sie beim Kopieren. */
@ApplicationScoped
public class AblageStapelOriginalPort implements StapelOriginalPort {
    private final AblagePort ablage;

    public AblageStapelOriginalPort(AblagePort ablage) {
        this.ablage = ablage;
    }

    @Override
    public void nachArbeitsdateiKopieren(MandantCode mandant, StapelTrennungSpeicher.Stapel stapel, Path ziel)
            throws IOException {
        Objects.requireNonNull(mandant, "mandant");
        Objects.requireNonNull(stapel, "stapel");
        Objects.requireNonNull(ziel, "ziel");
        if (stapel.version() == null || stapel.version().isBlank()
                || stapel.schluessel() == null
                || !(stapel.schluessel().startsWith("eingang/") || stapel.schluessel().startsWith("archiv/"))) {
            throw new IOException("Stapel-Original ist unvollständig referenziert");
        }
        try {
            Kopie kopie;
            try (var ausgabe = new BufferedOutputStream(Files.newOutputStream(ziel,
                    StandardOpenOption.WRITE, StandardOpenOption.CREATE_NEW))) {
                kopie = ablage.sicherungsKopie(mandant, stapel.schluessel(), stapel.version(), ausgabe);
            }
            if (!stapel.sha256().equals(kopie.sha256()) || stapel.groesse() != kopie.groesse()
                    || stapel.groesse() != Files.size(ziel)) {
                throw new IOException("Prüfsumme oder Grösse des Stapel-Originals stimmt nicht");
            }
        } catch (IOException | RuntimeException e) {
            Files.deleteIfExists(ziel);
            throw e;
        }
    }
}
