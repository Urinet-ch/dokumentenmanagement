package ch.urinet.archiv.export.adapter.out.bericht;

import ch.urinet.archiv.export.application.ExportVollstaendigkeit;
import ch.urinet.archiv.export.application.Exportrecht;
import ch.urinet.archiv.export.domain.Export;
import ch.urinet.archiv.ki.application.chat.WerkzeugDaten;
import ch.urinet.archiv.ki.application.chat.WerkzeugTransaktion;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import ch.urinet.archiv.vollstaendigkeit.application.VollstaendigkeitBericht;
import ch.urinet.archiv.vollstaendigkeit.application.VollstaendigkeitPdfPort;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.nio.file.Files;
import java.nio.file.Path;

@ApplicationScoped
public class VollstaendigkeitExportAdapter implements ExportVollstaendigkeit {

    private final VollstaendigkeitBericht bericht;
    private final VollstaendigkeitPdfPort pdf;
    private final ObjectMapper json;
    private final WerkzeugDaten daten;
    private final WerkzeugTransaktion transaktion;
    private final Path arbeit;

    public VollstaendigkeitExportAdapter(VollstaendigkeitBericht bericht, VollstaendigkeitPdfPort pdf, ObjectMapper json,
                                        WerkzeugDaten daten, WerkzeugTransaktion transaktion,
                                        @ConfigProperty(name = "archiv.arbeit.verzeichnis") Path arbeit) {
        this.bericht = bericht;
        this.pdf = pdf;
        this.json = json;
        this.daten = daten;
        this.transaktion = transaktion;
        this.arbeit = arbeit;
    }

    @Override
    public Dateien erstellen(MandantCode mandant, Export export) {
        Rolle rolle = Rolle.valueOf(export.rolle());
        if (!Exportrecht.erlaubt(rolle)) {
            throw new IllegalStateException("Rolle darf keinen Jahresexport erstellen");
        }
        Sichtregel sicht = Sichtregel.fuer(new Benutzer(export.benutzer(), rolle));
        var datenstand = transaktion.neu(() -> {
            daten.nurLesend();
            return bericht.erstellen(mandant, export.geschaeftsjahr(), sicht);
        });
        return new Dateien(ziel -> {
            try (JsonGenerator generator = json.getFactory().createGenerator(ziel)) {
                generator.disable(JsonGenerator.Feature.AUTO_CLOSE_TARGET);
                json.writeValue(generator, datenstand);
            }
        }, ziel -> {
            Path datei = Files.createTempFile(arbeit, "vollstaendigkeit-", ".pdf");
            try {
                pdf.schreiben(datenstand, datei);
                Files.copy(datei, ziel);
            } finally {
                Files.deleteIfExists(datei);
            }
        });
    }
}
