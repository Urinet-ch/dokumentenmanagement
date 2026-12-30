package ch.urinet.archiv.vollstaendigkeit.application;

import ch.urinet.archiv.ki.application.chat.Lueckenbericht;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import ch.urinet.archiv.vollstaendigkeit.adapter.out.crypto.HmacVollstaendigkeitIdentitaet;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class VollstaendigkeitBerichtTest {

    @Test
    void fuehrtBestandUndPassendeBegruendungZusammen() {
        var kategorie = new Lueckenbericht.Kategorie(Lueckenbericht.Regel.ERWARTET, "ART", "MONAT",
                null, 0, null, 1, List.of(new Lueckenbericht.Reihe(null, null, null, 0, 1, List.of("2026-01"))));
        var quelle = new Lueckenbericht.BerichtIntern(2026,
                List.of(new Lueckenbericht.KategorieIntern(kategorie, "regel", List.of("gruppe"))), 0);
        Lueckenbericht.Intern luecken = new Lueckenbericht.Intern() {
            @Override
            public Bericht erstellen(MandantCode mandant, int jahr, Sichtregel sicht) {
                return quelle.extern();
            }

            @Override
            public BerichtIntern erstellenIntern(MandantCode mandant, int jahr, Sichtregel sicht) {
                return quelle;
            }
        };
        byte[] geheimnis = new byte[32];
        var identitaet = new HmacVollstaendigkeitIdentitaet();
        var schluessel = identitaet.luecke(geheimnis, "regel", 2026, "ART", "gruppe", "2026-01");
        VollstaendigkeitBegruendungen begruendungen = new VollstaendigkeitBegruendungen() {
            @Override
            public List<Eintrag> aktive(int jahr) {
                return List.of(new Eintrag(schluessel, "Nicht angefallen", "testbenutzer", Instant.EPOCH));
            }

            @Override
            public boolean anlegen(Schluessel key, String text, String benutzer) {
                throw new UnsupportedOperationException();
            }

            @Override
            public boolean zurueckziehen(Schluessel key) {
                throw new UnsupportedOperationException();
            }
        };
        var stand = new VollstaendigkeitBestand.Stand(0, 0, true, 0);
        var dienst = new VollstaendigkeitBericht(luecken, sicht -> stand, begruendungen,
                () -> geheimnis.clone(), identitaet);
        var sicht = Sichtregel.fuer(new Benutzer("testbenutzer", Rolle.INHABER));

        var bericht = dienst.erstellen(new MandantCode("urinet"), 2026, sicht);
        var gesamt = dienst.mitLueckenbericht(new MandantCode("urinet"), 2026, sicht);

        assertThat(gesamt.bericht()).isEqualTo(bericht);
        assertThat(gesamt.lueckenbericht().kategorien().getFirst().reihen().getFirst().gruppe())
                .isEqualTo(bericht.kategorien().getFirst().luecken().getFirst().gruppe().toString())
                .isNotEqualTo("gruppe");
        assertThat(bericht.vollstaendig()).isTrue();
        assertThat(bericht.bestand()).isEqualTo(stand);
        assertThat(bericht.kategorien()).singleElement().satisfies(k ->
                assertThat(k.luecken()).singleElement().satisfies(l -> {
                    assertThat(l.wert()).isEqualTo("2026-01");
                    assertThat(l.gruppe()).isEqualTo(identitaet.gruppe(geheimnis, "regel", "ART", "gruppe"));
                    assertThat(l.begruendung().text()).isEqualTo("Nicht angefallen");
                }));
    }

    @Test
    void verwendetDasAngeforderteGeschaeftsjahr() {
        int[] abgefragtesJahr = {0};
        Lueckenbericht.Intern luecken = new Lueckenbericht.Intern() {
            @Override
            public Bericht erstellen(MandantCode mandant, int jahr, Sichtregel sicht) {
                return new Bericht(jahr, List.of(), 0);
            }

            @Override
            public BerichtIntern erstellenIntern(MandantCode mandant, int jahr, Sichtregel sicht) {
                abgefragtesJahr[0] = jahr;
                return new BerichtIntern(jahr, List.of(), 0);
            }
        };
        VollstaendigkeitBegruendungen begruendungen = new VollstaendigkeitBegruendungen() {
            @Override
            public List<Eintrag> aktive(int jahr) {
                return List.of();
            }

            @Override
            public boolean anlegen(Schluessel schluessel, String text, String benutzer) {
                throw new UnsupportedOperationException();
            }

            @Override
            public boolean zurueckziehen(Schluessel schluessel) {
                throw new UnsupportedOperationException();
            }
        };
        var dienst = new VollstaendigkeitBericht(luecken, sicht -> new VollstaendigkeitBestand.Stand(0, 0, true, 0),
                begruendungen, () -> new byte[32], new HmacVollstaendigkeitIdentitaet());

        var bericht = dienst.erstellen(new MandantCode("urinet"), 2026,
                Sichtregel.fuer(new Benutzer("testbenutzer", Rolle.INHABER)));

        assertThat(abgefragtesJahr).containsExactly(2026);
        assertThat(bericht.geschaeftsjahr()).isEqualTo(2026);
    }
}
