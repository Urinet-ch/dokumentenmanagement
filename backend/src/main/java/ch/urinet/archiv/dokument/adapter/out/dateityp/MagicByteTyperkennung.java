package ch.urinet.archiv.dokument.adapter.out.dateityp;

import ch.urinet.archiv.dokument.application.Typerkennung;
import ch.urinet.archiv.dokument.domain.Dateipruefung;
import ch.urinet.archiv.dokument.domain.Dateityp;
import jakarta.enterprise.context.ApplicationScoped;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/** Erkennt unterstützte Upload-Typen anhand der festen Dateisignatur, ohne den Inhalt zu dekodieren. */
@ApplicationScoped
public class MagicByteTyperkennung implements Typerkennung {

    @Override
    public Optional<Dateityp> erkennen(Path datei) {
        try {
            long groesse = Files.size(datei);
            try (InputStream ein = Files.newInputStream(datei)) {
                return Dateipruefung.ausKopf(ein.readNBytes(Dateipruefung.KOPF), groesse);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Upload-Datei nicht lesbar", e);
        }
    }
}
