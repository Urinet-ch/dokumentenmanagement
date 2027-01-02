package ch.urinet.archiv.suche.domain;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AuszugFragmenteTest {

    @Test
    void benachbarteTrefferWerdenZusammengefasst() {
        assertThat(Auszug.zerlegen("vor \u0002alpha\u0003\u0002beta\u0003 nach")).containsExactly(
                new AuszugTeil("vor ", false),
                new AuszugTeil("alphabeta", true),
                new AuszugTeil(" nach", false));
    }

    @Test
    void fragmenttrennerBeendetOffeneTreffermarkierung() {
        assertThat(Auszug.zerlegen("vor \u0002alpha\u001fbeta\u0003 nach")).containsExactly(
                new AuszugTeil("vor ", false),
                new AuszugTeil("alpha", true),
                new AuszugTeil(" … beta nach", false));
    }

    @Test
    void fragmenttrennerZwischenTreffernBleibtUnmarkiert() {
        assertThat(Auszug.zerlegen("vor \u0002alpha\u0003\u001f\u0002beta\u0003 nach")).containsExactly(
                new AuszugTeil("vor ", false),
                new AuszugTeil("alpha", true),
                new AuszugTeil(" … ", false),
                new AuszugTeil("beta", true),
                new AuszugTeil(" nach", false));
    }
}
