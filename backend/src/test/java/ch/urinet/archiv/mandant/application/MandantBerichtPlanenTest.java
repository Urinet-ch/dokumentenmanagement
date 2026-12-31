package ch.urinet.archiv.mandant.application;

import ch.urinet.archiv.mandant.domain.Mandant;
import ch.urinet.archiv.mandant.domain.MandantBerichtFenster;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.AuftragService;
import ch.urinet.archiv.verarbeitung.domain.AuftragTyp;
import ch.urinet.archiv.verarbeitung.domain.Nutzlast;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

class MandantBerichtPlanenTest {

    private static final MandantCode URINET = new MandantCode("urinet");
    private static final MandantCode VHF = new MandantCode("vhf-gsk");
    private static final List<Mandant> MANDANTEN = List.of(mandant(URINET), mandant(VHF));

    @Test
    void fehlerEinesMandantenVerhindertNichtDiePlanungDerUebrigen() {
        MandantKontext kontext = kontext();
        List<MandantCode> versucht = new java.util.ArrayList<>();
        MandantBerichtEinreihen einreihen = new MandantBerichtEinreihen(null, null, null) {
            @Override
            public OptionalLong einreihen(MandantCode code, MandantBerichtFenster fenster) {
                versucht.add(code);
                if (URINET.equals(code)) {
                    throw new IllegalStateException("synthetischer Fehler");
                }
                return OptionalLong.empty();
            }
        };
        MandantBerichtPlanen planen = new MandantBerichtPlanen(register(), kontext, einreihen);

        planen.planen(Instant.parse("2026-12-10T12:00:00Z"));

        assertThat(versucht).containsExactly(URINET, VHF);
        assertThat(kontext.aktuell()).isEmpty();
    }

    @Test
    void wiederholtePlanungReihtProMandantNurEinenAuftragEin() {
        MandantKontext kontext = kontext();
        Map<MandantCode, Long> offeneAuftraege = new HashMap<>();
        List<MandantCode> eingereiht = new java.util.ArrayList<>();
        AuftragService auftraege = new AuftragService(null, null, kontext, null) {
            @Override
            public OptionalLong offen(AuftragTyp typ, Optional<String> schluessel, boolean sperren) {
                Long id = offeneAuftraege.get(kontext.aktuell().orElseThrow());
                return id == null ? OptionalLong.empty() : OptionalLong.of(id);
            }

            @Override
            public long einreihen(AuftragTyp typ, Nutzlast nutzlast) {
                MandantCode code = kontext.aktuell().orElseThrow();
                eingereiht.add(code);
                long id = eingereiht.size();
                offeneAuftraege.put(code, id);
                return id;
            }
        };
        MandantVerzeichnis verzeichnis = code -> Optional.of(code.schema());
        MandantBerichtSpeicher speicher = new MandantBerichtSpeicher() {
            @Override
            public Optional<Eintrag> lesen(YearMonth monat) {
                return Optional.empty();
            }

            @Override
            public Eintrag speichernFallsFehlt(ch.urinet.archiv.mandant.domain.MandantBericht bericht) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void mailVersandt(YearMonth monat) {
                throw new UnsupportedOperationException();
            }
        };
        MandantBerichtEinreihen einreihen = new MandantBerichtEinreihen(auftraege, verzeichnis, speicher);
        MandantBerichtPlanen planen = new MandantBerichtPlanen(register(), kontext, einreihen);
        Instant jetzt = Instant.parse("2026-12-10T12:00:00Z");

        planen.planen(jetzt);
        planen.planen(jetzt);

        assertThat(eingereiht).containsExactly(URINET, VHF);
        assertThat(kontext.aktuell()).isEmpty();
    }

    private static MandantRegister register() {
        return new MandantRegister() {
            @Override
            public boolean existiert(MandantCode code) {
                return true;
            }

            @Override
            public void eintragen(Mandant mandant) {
                throw new UnsupportedOperationException();
            }

            @Override
            public List<Mandant> aktive() {
                return MANDANTEN;
            }

            @Override
            public Optional<Instant> erstellt(MandantCode code) {
                return Optional.empty();
            }
        };
    }

    private static MandantKontext kontext() {
        ThreadLocal<MandantCode> aktuell = new ThreadLocal<>();
        return new MandantKontext(null, null, null) {
            @Override
            public <T> T mit(MandantCode code, Supplier<T> arbeit) {
                aktuell.set(code);
                try {
                    return arbeit.get();
                } finally {
                    aktuell.remove();
                }
            }

            @Override
            public Optional<MandantCode> aktuell() {
                return Optional.ofNullable(aktuell.get());
            }
        };
    }

    private static Mandant mandant(MandantCode code) {
        return new Mandant(code, code.wert(), code.schema(), code.bucket("test-"), null, true);
    }
}
