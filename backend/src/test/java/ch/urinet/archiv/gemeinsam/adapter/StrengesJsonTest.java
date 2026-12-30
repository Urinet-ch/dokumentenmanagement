package ch.urinet.archiv.gemeinsam.adapter;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class StrengesJsonTest {

    @Test
    void liestGeldwerteOhneBinaerenRundungsverlust() throws Exception {
        var json = StrengesJson.lesenGenau("{\"betrag\":0.10000000000000001}");

        assertThat(json.get("betrag").decimalValue()).isEqualTo(new BigDecimal("0.10000000000000001"));
    }
}
