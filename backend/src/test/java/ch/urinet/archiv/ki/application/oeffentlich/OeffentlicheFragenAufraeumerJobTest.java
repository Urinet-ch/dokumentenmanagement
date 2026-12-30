package ch.urinet.archiv.ki.application.oeffentlich;

import ch.urinet.archiv.ki.domain.oeffentlich.OeffentlicheQuelle;
import ch.urinet.archiv.mandant.application.MandantEinstellungen;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantRegister;
import ch.urinet.archiv.mandant.domain.Mandant;
import ch.urinet.archiv.mandant.domain.MandantCode;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

class OeffentlicheFragenAufraeumerJobTest {

    @Test
    void fehlerEinesMandantenVerhindertNichtDasAufraeumenDerUebrigen() {
        MandantCode urinet = new MandantCode("urinet");
        MandantCode vhf = new MandantCode("vhf-gsk");
        List<MandantCode> aufgeraeumt = new java.util.ArrayList<>();
        ThreadLocal<MandantCode> aktuell = new ThreadLocal<>();
        MandantKontext kontext = new MandantKontext(null, null, null) {
            @Override
            public <T> T mit(MandantCode code, Supplier<T> arbeit) {
                aktuell.set(code);
                try {
                    return arbeit.get();
                } finally {
                    aktuell.remove();
                }
            }
        };
        MandantRegister register = new MandantRegister() {
            @Override public boolean existiert(MandantCode code) { return true; }
            @Override public void eintragen(Mandant mandant) { throw new UnsupportedOperationException(); }
            @Override public List<Mandant> aktive() { return List.of(mandant(urinet), mandant(vhf)); }
            @Override public Optional<Instant> erstellt(MandantCode code) { return Optional.empty(); }
        };
        OeffentlicheFragenSpeicher speicher = new OeffentlicheFragenSpeicher() {
            @Override
            public void speichern(String frage, List<OeffentlicheQuelle> quellen, int tokens, Instant zeit) {
                throw new UnsupportedOperationException();
            }

            @Override
            public int loeschenVor(Instant grenze) {
                MandantCode code = aktuell.get();
                aufgeraeumt.add(code);
                if (urinet.equals(code)) {
                    throw new IllegalStateException("synthetischer Fehler");
                }
                return 1;
            }
        };
        MandantEinstellungen einstellungen = new MandantEinstellungen() {
            @Override public Werte lesen(MandantCode code) { throw new UnsupportedOperationException(); }
            @Override public Aufbewahrung aufbewahrung() { return new Aufbewahrung(null, null); }
        };
        var aufraeumen = new OeffentlicheFragenAufraeumen(kontext, speicher, einstellungen, "90", List.of(),
                name -> Optional.empty());
        var job = new ch.urinet.archiv.ki.adapter.in.job.OeffentlicheFragenAufraeumer(register, aufraeumen, "worker");

        job.alleAufraeumen();

        assertThat(aufgeraeumt).containsExactly(urinet, vhf);
        assertThat(aktuell.get()).isNull();
    }

    private static Mandant mandant(MandantCode code) {
        return new Mandant(code, code.wert(), code.schema(), code.bucket("urinet-archiv-"), null, true);
    }
}
