package ch.urinet.archiv.dokument.adapter.out.persistence;

import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import ch.urinet.archiv.suche.domain.Richtung;
import ch.urinet.archiv.suche.domain.Sortierung;
import ch.urinet.archiv.suche.domain.Suchanfrage;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class SuchFilterFinanzJoinTest {

    private static final Sichtregel SICHT = new Sichtregel("test", Sichtregel.Unbestaetigt.KEINE,
            true, true, Sichtregel.Personal.ALLE, false);

    @Test
    void finanzJoinFolgtNurDenFinanzfilternUndDieAbfragezahlBleibtMaterialisiert() {
        List<Suchanfrage> finanzfilter = List.of(
                anfrage(new BigDecimal("10.00"), null, null),
                anfrage(null, new BigDecimal("20.00"), null),
                anfrage(null, null, Richtung.AUSGABE),
                new Suchanfrage(null, null, null, null, null, null, null, null, List.of(), null, null,
                        "R-123", Sortierung.DATUM, 0, 20));

        for (Suchanfrage anfrage : finanzfilter) {
            Map<String, Object> parameter = new HashMap<>();
            String sql = PanacheDokumentSuche.sql(anfrage, SICHT, false, parameter);

            assertThat(SuchFilter.hatFinanzfilter(anfrage)).isTrue();
            assertThat(sql).contains("from dokument d left join dokument_finanz f on f.dokument_id = d.id",
                    "select count(*) as gesamt from treffer");
        }

        Suchanfrage nurText = new Suchanfrage("Synthetischer Begriff", null, null, null, null,
                null, null, null, List.of(), null, null, null, Sortierung.RELEVANZ, 0, 20);
        Map<String, Object> parameter = new HashMap<>();
        String sql = PanacheDokumentSuche.sql(nurText, SICHT, false, parameter);

        assertThat(SuchFilter.hatFinanzfilter(nurText)).isFalse();
        assertThat(sql).doesNotContain("from dokument d left join dokument_finanz f on f.dokument_id = d.id")
                .contains("select count(*) as gesamt from treffer");
    }

    @Test
    void datumStatusTagsSortierungUndSeitengrenzeWerdenGemeinsamAbgebildet() {
        LocalDate von = LocalDate.of(2026, 1, 1);
        LocalDate bis = LocalDate.of(2026, 12, 31);
        Suchanfrage anfrage = new Suchanfrage(null, null, null, von, bis, null, null, null,
                List.of("steuer", "synthetisch"), null, null, null, Sortierung.DATUM, 2, 10);
        Map<String, Object> parameter = new HashMap<>();

        String sql = PanacheDokumentSuche.sql(anfrage, SICHT, false, parameter);

        assertThat(parameter).containsEntry("datumVon", von)
                .containsEntry("datumBis", bis)
                .containsEntry("tag0", "steuer")
                .containsEntry("tag1", "synthetisch")
                .containsEntry("groesse", 10)
                .containsEntry("start", 20);
        assertThat(sql).contains("d.datum >= :datumVon", "d.datum <= :datumBis",
                "d.status <> 'VERWORFEN'", "d.tags @> cast(array[:tag0, :tag1] as text[])",
                "order by datum desc nulls last, eingang desc, id desc",
                "left join (", "select count(*) as gesamt from treffer");
    }

    private static Suchanfrage anfrage(BigDecimal betragVon, BigDecimal betragBis, Richtung richtung) {
        return new Suchanfrage(null, null, null, null, null, betragVon, betragBis, richtung, List.of(),
                null, null, null, Sortierung.DATUM, 0, 20);
    }
}
