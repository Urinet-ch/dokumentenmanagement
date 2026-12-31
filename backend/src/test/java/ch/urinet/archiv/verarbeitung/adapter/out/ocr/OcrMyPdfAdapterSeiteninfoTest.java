package ch.urinet.archiv.verarbeitung.adapter.out.ocr;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class OcrMyPdfAdapterSeiteninfoTest {

    @Test
    void liestSeitengroessenJeSeiteAuchBeiGedrehtenUndGemischtenFormaten() {
        var seiten = OcrMyPdfAdapter.Seiteninfo.lesen("""
                Pages: 2
                Page 1 size: 595.28 x 841.89 pts
                Page 1 MediaBox: 0.00 0.00 595.28 841.89
                Page 2 size: 841.89 x 595.28 pts
                Page 2 MediaBox: 0.00 0.00 595.28 841.89
                """);

        assertThat(seiten.seiten()).isEqualTo(2);
        assertThat(seiten.formate()).containsOnlyKeys(1, 2);
        assertThat(seiten.formate().get(1)).containsExactly(595.28, 841.89);
        assertThat(seiten.formate().get(2)).containsExactly(841.89, 841.89);
    }
}
