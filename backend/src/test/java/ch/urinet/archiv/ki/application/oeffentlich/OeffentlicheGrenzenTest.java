package ch.urinet.archiv.ki.application.oeffentlich;

import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.gemeinsam.domain.ZuVieleAnfragen;
import ch.urinet.archiv.integration.domain.webseite.Lesezugriff;
import ch.urinet.archiv.integration.domain.webseite.Zugriffsstufe;
import ch.urinet.archiv.ki.application.oeffentlich.OeffentlicheGrenzen.Lage;
import ch.urinet.archiv.mandant.domain.MandantCode;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Spec 03, Req 6.4, 15.1: Stundenfenster und Gleichzeitigkeit. */
class OeffentlicheGrenzenTest {

    private static final MandantCode URINET = new MandantCode("urinet");

    /** Uhr, die der Test vorstellt. */
    private static final class Uhr extends Clock {
        private Instant jetzt = Instant.parse("2071-03-01T10:00:00Z");

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return jetzt;
        }

        void vor(Duration dauer) {
            jetzt = jetzt.plus(dauer);
        }
    }

    private static Lesezugriff zugriff(String webseite, String client) {
        return new Lesezugriff(webseite, Zugriffsstufe.OEFFENTLICH, Zugriffsstufe.OEFFENTLICH, Optional.ofNullable(client));
    }

    private static void frage(OeffentlicheGrenzen g, Lesezugriff z) {
        g.annehmen(URINET, z).freigeben();
    }

    @Test
    void zwanzigFragenJeClientUndStundeDieEinundzwanzigsteWirdAbgelehnt() {
        Uhr uhr = new Uhr();
        OeffentlicheGrenzen g = grenzen(20, 600, 1, 4, 4, uhr);
        Lesezugriff anna = zugriff("w", "a".repeat(64));
        for (int i = 0; i < 20; i++) {
            frage(g, anna);
            uhr.vor(Duration.ofMinutes(1));
        }
        assertThatThrownBy(() -> g.annehmen(URINET, anna)).isInstanceOfSatisfying(ZuVieleAnfragen.class, e -> {
            assertThat(e.code()).isEqualTo(Fehlercode.ZU_VIELE_ANFRAGEN);
            assertThat(e.grund()).isEqualTo(ZuVieleAnfragen.Grund.STUNDENLIMIT);
            // die älteste Frage liegt 20 Minuten zurück: noch rund 40 Minuten
            assertThat(e.wartezeitSekunden()).isBetween(39 * 60L, 41 * 60L);
        });
        assertThat(g.belegt()).as("abgelehnt belegt keinen Platz").isZero();
        // ein anderer Client derselben Webseite ist nicht betroffen
        frage(g, zugriff("w", "b".repeat(64)));
    }

    @Test
    void nachEinerStundeIstDieGrenzeFrei() {
        Uhr uhr = new Uhr();
        OeffentlicheGrenzen g = grenzen(2, 600, 1, 4, 4, uhr);
        Lesezugriff z = zugriff("w", "a".repeat(64));
        frage(g, z);
        frage(g, z);
        assertThatThrownBy(() -> g.annehmen(URINET, z)).isInstanceOf(ZuVieleAnfragen.class);
        uhr.vor(Duration.ofHours(1).plusSeconds(1));
        frage(g, z);
    }

    @Test
    void frageGenauEineStundeAltIstNichtMehrImFenster() {
        Uhr uhr = new Uhr();
        OeffentlicheGrenzen g = grenzen(1, 600, 1, 4, 4, uhr);
        Lesezugriff z = zugriff("w", "a".repeat(64));
        frage(g, z);

        uhr.vor(Duration.ofHours(1));

        frage(g, z);
    }

    @Test
    void einAbgelehnterVersuchVerlaengertDieSperreNicht() {
        Uhr uhr = new Uhr();
        OeffentlicheGrenzen g = grenzen(1, 600, 1, 4, 4, uhr);
        Lesezugriff z = zugriff("w", "a".repeat(64));
        frage(g, z);
        for (int i = 0; i < 10; i++) {
            uhr.vor(Duration.ofMinutes(5));
            assertThatThrownBy(() -> g.annehmen(URINET, z)).isInstanceOf(ZuVieleAnfragen.class);
        }
        uhr.vor(Duration.ofMinutes(11));
        frage(g, z);
    }

    @Test
    void einWechselDesHashsUmgehtDieGrenzeJeWebseiteNicht() {
        OeffentlicheGrenzen g = grenzen(20, 5, 1, 4, 4, new Uhr());
        for (int i = 0; i < 5; i++) {
            frage(g, zugriff("w", String.format("%064x", i)));
        }
        assertThatThrownBy(() -> g.annehmen(URINET, zugriff("w", String.format("%064x", 99))))
                .isInstanceOfSatisfying(ZuVieleAnfragen.class,
                        e -> assertThat(e.grund()).isEqualTo(ZuVieleAnfragen.Grund.STUNDENLIMIT));
        frage(g, zugriff("andere-webseite", "c".repeat(64)));
    }

    @Test
    void ohneHashZaehlenDieBesucherDerWebseiteZusammen() {
        OeffentlicheGrenzen g = grenzen(2, 600, 1, 4, 4, new Uhr());
        frage(g, zugriff("w", null));
        frage(g, zugriff("w", null));
        assertThatThrownBy(() -> g.annehmen(URINET, zugriff("w", null))).isInstanceOf(ZuVieleAnfragen.class);
        frage(g, zugriff("w", "d".repeat(64)));
    }

    @Test
    void jeClientEineLaufendeFrageUndGesamtHoechstensDieHoechstzahl() {
        OeffentlicheGrenzen g = grenzen(3, 4, 1, 2, 2, new Uhr());
        OeffentlicheGrenzen.Platz erster = g.annehmen(URINET, zugriff("w", "a".repeat(64)));
        assertThatThrownBy(() -> g.annehmen(URINET, zugriff("w", "a".repeat(64)))).isInstanceOfSatisfying(
                ZuVieleAnfragen.class, e -> {
                    assertThat(e.grund()).isEqualTo(ZuVieleAnfragen.Grund.LAEUFT);
                    assertThat(e.wartezeitSekunden()).isEqualTo(5);
                });
        OeffentlicheGrenzen.Platz zweiter = g.annehmen(URINET, zugriff("w", "b".repeat(64)));
        assertThatThrownBy(() -> g.annehmen(URINET, zugriff("w", "c".repeat(64)))).isInstanceOfSatisfying(
                ZuVieleAnfragen.class, e -> assertThat(e.grund()).isEqualTo(ZuVieleAnfragen.Grund.LAEUFT));
        erster.freigeben();
        erster.freigeben();
        assertThat(g.belegt()).isEqualTo(1);
        zweiter.freigeben();
        assertThat(g.belegt()).isZero();
        frage(g, zugriff("w", "a".repeat(64)));
        frage(g, zugriff("w", "c".repeat(64)));
    }

    @Test
    void mitLaeuftAbgelehnteVersucheZaehlenImStundenfensterDesClients() {
        Uhr uhr = new Uhr();
        OeffentlicheGrenzen g = grenzen(5, 600, 1, 3, 8, uhr);
        Lesezugriff anna = zugriff("w", "a".repeat(64));
        OeffentlicheGrenzen.Platz platz = g.annehmen(URINET, anna);
        for (int i = 0; i < 4; i++) {
            abgelehnt(g, URINET, anna, ZuVieleAnfragen.Grund.LAEUFT);
        }
        int eintraege = g.fensterEintraege();
        for (int i = 0; i < 50; i++) {
            abgelehnt(g, URINET, anna, ZuVieleAnfragen.Grund.STUNDENLIMIT);
        }
        assertThat(g.fensterEintraege()).as("begrenzt: 5 Einträge des Clients, 1 der Webseite")
                .isEqualTo(eintraege).isEqualTo(6);
        platz.freigeben();
        abgelehnt(g, URINET, anna, ZuVieleAnfragen.Grund.STUNDENLIMIT);
        // ein anderer Besucher derselben Webseite ist nicht betroffen
        frage(g, zugriff("w", "b".repeat(64)));
        uhr.vor(Duration.ofHours(1).plusSeconds(1));
        frage(g, anna);
    }

    @Test
    void ablehnungenAusDerReservierungZaehlenJeNachGrund() {
        OeffentlicheGrenzen g = grenzen(2, 1, 1, 3, 8, new Uhr());
        Lesezugriff anna = zugriff("w", "a".repeat(64));
        g.annehmen(URINET, anna).verwerfen();
        assertThat(g.fensterEintraege()).as("Budget erschöpft zählt nicht").isZero();
        OeffentlicheGrenzen.Platz platz = g.annehmen(URINET, anna);
        platz.verwerfenGezaehlt();
        platz.verwerfen();
        assertThat(g.belegt()).isZero();
        assertThat(g.fensterEintraege()).as("LAEUFT zählt nur beim Client, nicht bei der Webseite").isEqualTo(1);
        frage(g, anna);
        abgelehnt(g, URINET, anna, ZuVieleAnfragen.Grund.STUNDENLIMIT);
    }

    @Test
    void ablehnungenVielerClientsLassenDieZahlDerFensterNichtWachsen() {
        OeffentlicheGrenzen g = new OeffentlicheGrenzen(20, 600, 1, 1, 1, new Uhr(), 10);
        g.annehmen(URINET, zugriff("w", "a".repeat(64)));
        for (int i = 0; i < 100; i++) {
            abgelehnt(g, URINET, zugriff("w", String.format("%064x", i)), ZuVieleAnfragen.Grund.LAEUFT);
        }
        assertThat(g.fensterEintraege()).isEqualTo(11);
    }

    @Test
    void einBesucherBelegtNieAllePlaetzeSeinesMandanten() {
        OeffentlicheGrenzen g = grenzen(20, 600, 1, 3, 8, new Uhr());
        g.annehmen(URINET, zugriff("w", "a".repeat(64)));
        abgelehnt(g, URINET, zugriff("w", "a".repeat(64)), ZuVieleAnfragen.Grund.LAEUFT);
        g.annehmen(URINET, zugriff("w", "b".repeat(64)));
        g.annehmen(URINET, zugriff("w", "c".repeat(64)));
        abgelehnt(g, URINET, zugriff("w", "d".repeat(64)), ZuVieleAnfragen.Grund.LAEUFT);
        assertThat(g.belegt()).isEqualTo(3);
    }

    @Test
    void einMandantVerdraengtEinenGesichertenMandantenNie() {
        OeffentlicheGrenzen g = grenzen(20, 600, 1, 3, 8, new Uhr());
        MandantCode vhf = new MandantCode("vhf-gsk");
        g.aufteilen(Set.of(URINET, vhf));
        // zwei erst im Betrieb dazugekommene Mandanten teilen sich den Rest über den gesicherten Plätzen
        MandantCode neu = new MandantCode("probe-neu");
        MandantCode weiterer = new MandantCode("probe-weiterer");
        g.annehmen(neu, zugriff("w", "1".repeat(64)));
        g.annehmen(neu, zugriff("w", "2".repeat(64)));
        abgelehnt(g, neu, zugriff("w", "3".repeat(64)), ZuVieleAnfragen.Grund.LAEUFT);
        abgelehnt(g, weiterer, zugriff("w", "4".repeat(64)), ZuVieleAnfragen.Grund.LAEUFT);
        for (String client : new String[]{"a", "b", "c"}) {
            g.annehmen(URINET, zugriff("w", client.repeat(64)));
        }
        abgelehnt(g, URINET, zugriff("w", "d".repeat(64)), ZuVieleAnfragen.Grund.LAEUFT);
        for (String client : new String[]{"a", "b", "c"}) {
            g.annehmen(vhf, zugriff("w", client.repeat(64)));
        }
        assertThat(g.belegt()).isEqualTo(8);
    }

    @Test
    void plaetzeWerdenGekuerztDamitDieSummeUnterDerGesamtgrenzeBleibt() {
        for (int[] fall : new int[][]{{0, 3}, {1, 3}, {2, 3}, {3, 2}, {4, 1}, {7, 1}}) {
            OeffentlicheGrenzen g = grenzen(20, 600, 1, 3, 8, new Uhr());
            assertThat(g.aufteilen(mandanten(fall[0]))).as(fall[0] + " Mandanten")
                    .isEqualTo(fall[1] == 3 ? Lage.VOLL : Lage.GEKUERZT);
            // jeder Mandant findet seine Plätze, auch wenn alle anderen ihre schon belegen
            for (MandantCode mandant : mandanten(fall[0])) {
                assertThat(belegen(g, mandant)).as(fall[0] + " Mandanten").isEqualTo(fall[1]);
            }
            assertThat(g.belegt()).isEqualTo(fall[0] * fall[1]).isLessThan(8);
        }
    }

    @Test
    void aufteilungErhaeltDreiPlaetzeJeMandantBeiSiebenGesamtplaetzen() {
        OeffentlicheGrenzen g = grenzen(20, 600, 1, 3, 7, new Uhr());
        Set<MandantCode> mandanten = mandanten(2);

        assertThat(g.aufteilen(mandanten)).isEqualTo(Lage.VOLL);
        mandanten.forEach(mandant -> assertThat(belegen(g, mandant)).isEqualTo(3));
    }

    @Test
    void mehrMandantenAlsPlaetzeLaufenMitEinemPlatzWeiterBisZurGesamtgrenze() {
        OeffentlicheGrenzen g = grenzen(20, 600, 1, 3, 8, new Uhr());
        assertThat(g.aufteilen(mandanten(12))).isEqualTo(Lage.ZU_VIELE_MANDANTEN);
        assertThat(belegen(g, new MandantCode("probe-0"))).isEqualTo(1);
        assertThat(belegen(g, new MandantCode("probe-neu"))).as("auch ein neuer Mandant ist nicht ausgesperrt").isEqualTo(1);
        mandanten(12).forEach(mandant -> belegen(g, mandant));
        assertThat(g.belegt()).isEqualTo(8);
    }

    @Test
    void neueAufteilungImBetriebKuerztUndErhoehtOhneLaufendeFragenAbzubrechen() {
        OeffentlicheGrenzen g = grenzen(20, 600, 1, 3, 8, new Uhr());
        MandantCode erster = new MandantCode("probe-0");
        g.aufteilen(mandanten(2));
        OeffentlicheGrenzen.Platz a = g.annehmen(erster, zugriff("w", "a".repeat(64)));
        OeffentlicheGrenzen.Platz b = g.annehmen(erster, zugriff("w", "b".repeat(64)));
        OeffentlicheGrenzen.Platz c = g.annehmen(erster, zugriff("w", "c".repeat(64)));

        assertThat(g.aufteilen(mandanten(3))).isEqualTo(Lage.GEKUERZT);
        assertThat(g.belegt()).isEqualTo(3);
        a.freigeben();
        abgelehnt(g, erster, zugriff("w", "d".repeat(64)), ZuVieleAnfragen.Grund.LAEUFT);
        b.freigeben();
        g.annehmen(erster, zugriff("w", "d".repeat(64)));

        assertThat(g.aufteilen(mandanten(2))).isEqualTo(Lage.VOLL);
        g.annehmen(erster, zugriff("w", "e".repeat(64)));
        c.freigeben();
        assertThat(g.belegt()).isEqualTo(2);
    }

    private static Set<MandantCode> mandanten(int anzahl) {
        return IntStream.range(0, anzahl).mapToObj(i -> new MandantCode("probe-" + i)).collect(Collectors.toSet());
    }

    /** Belegt mit immer neuen Clients, bis der Mandant keinen Platz mehr findet; gibt die Zahl zurück. */
    private static int belegen(OeffentlicheGrenzen g, MandantCode mandant) {
        for (int i = 0; ; i++) {
            try {
                g.annehmen(mandant, zugriff("w", String.format("%064x", i)));
            } catch (ZuVieleAnfragen e) {
                assertThat(e.grund()).isEqualTo(ZuVieleAnfragen.Grund.LAEUFT);
                return i;
            }
        }
    }

    @Test
    void freigabeLaeuftGenauEinmalAuchWennDieBudgetfreigabeScheitert() {
        OeffentlicheGrenzen g = grenzen(20, 600, 1, 3, 8, new Uhr());
        OeffentlicheGrenzen.Platz platz = g.annehmen(URINET, zugriff("w", "a".repeat(64)));
        AtomicInteger freigaben = new AtomicInteger();
        assertThatThrownBy(() -> platz.freigebenNach(() -> {
            freigaben.incrementAndGet();
            throw new IllegalStateException("synthetisch");
        })).isInstanceOf(IllegalStateException.class);
        platz.freigebenNach(freigaben::incrementAndGet);
        platz.freigeben();
        assertThat(freigaben).hasValue(1);
        assertThat(g.belegt()).isZero();
    }

    @Test
    void mandantenSindGetrennt() {
        OeffentlicheGrenzen g = grenzen(1, 600, 1, 4, 4, new Uhr());
        Lesezugriff z = zugriff("w", "a".repeat(64));
        g.annehmen(URINET, z).freigeben();
        g.annehmen(new MandantCode("vhf-gsk"), z).freigeben();
    }

    @Test
    void ungueltigeGrenzenBrechenDenStartAb() {
        for (int[] werte : new int[][]{{0, 1, 1, 1, 1}, {1, 0, 1, 1, 1}, {1, 1, 0, 1, 1}, {1, 1, 1, 0, 1}, {1, 1, 1, 1, 0},
                {1, 1, 3, 3, 8}, {1, 1, 1, 9, 8}}) {
            assertThatThrownBy(() -> grenzen(werte[0], werte[1], werte[2], werte[3], werte[4], new Uhr()))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    private static OeffentlicheGrenzen grenzen(int jeStunde, int jeStundeWebseite, int jeClient, int jeMandant,
                                               int gesamt, Uhr uhr) {
        return new OeffentlicheGrenzen(jeStunde, jeStundeWebseite, jeClient, jeMandant, gesamt, uhr, 10_000);
    }

    private static void abgelehnt(OeffentlicheGrenzen g, MandantCode mandant, Lesezugriff z,
                                  ZuVieleAnfragen.Grund grund) {
        assertThatThrownBy(() -> g.annehmen(mandant, z)).isInstanceOfSatisfying(ZuVieleAnfragen.class,
                e -> assertThat(e.grund()).isEqualTo(grund));
    }
}
