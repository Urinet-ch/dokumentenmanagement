package ch.urinet.archiv.suche.application;

import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class DokumentSucheTest {

    @Test
    void pwaSucheEnthaeltDenDateinamenUndReichtDieBenutzersichtWeiter() {
        Benutzer benutzer = new Benutzer("synthetisch", Rolle.INHABER);
        AtomicBoolean mitDateiname = new AtomicBoolean();
        AtomicReference<Sichtregel> sichtregel = new AtomicReference<>();
        DokumentSuche suche = new DokumentSuche((anfrage, regel, dateiname) -> {
            sichtregel.set(regel);
            mitDateiname.set(dateiname);
            return null;
        });

        suche.suchen(benutzer, null);

        assertThat(mitDateiname).isTrue();
        assertThat(sichtregel.get()).isEqualTo(Sichtregel.fuer(benutzer));
    }
}
