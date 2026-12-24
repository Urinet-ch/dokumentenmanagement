package ch.urinet.archiv.protokoll.adapter.out.persistence;

import ch.urinet.archiv.protokoll.domain.ProtokollDetails;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PruefsummenProtokollTest {

    @Test
    void detailsEnthaltenNurDieZahlen() throws Exception {
        var details = ProtokollDetails.pruefsummenAbfrage(3, 1);
        var json = new ObjectMapper().readTree(JdbcZugriffProtokoll.json(details));
        List<String> felder = new ArrayList<>();
        json.fieldNames().forEachRemaining(felder::add);
        assertThat(felder).containsExactlyInAnyOrder("angefragt", "treffer");
        assertThat(json.path("angefragt").asInt()).isEqualTo(3);
        assertThat(json.path("treffer").asInt()).isEqualTo(1);
        assertThat(details.leer()).isFalse();
        assertThat(details.mitKanal(ProtokollDetails.KANAL_CHAT).pruefsummenAbfrage())
                .isEqualTo(details.pruefsummenAbfrage());
    }

    @Test
    void zahlenMuessenGueltigSein() {
        assertThatThrownBy(() -> ProtokollDetails.pruefsummenAbfrage(-1, 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ProtokollDetails.pruefsummenAbfrage(1, -1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ProtokollDetails.pruefsummenAbfrage(1, 2))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
