package ch.urinet.archiv.ki.adapter.out.persistence;

import ch.urinet.archiv.ki.application.SteuerVorschlagAblage;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.application.MandantVerzeichnis;
import ch.urinet.archiv.mandant.domain.MandantCode;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import jakarta.transaction.TransactionalException;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@QuarkusTest
class SteuerVorschlagAblageTransaktionTest {

    @Inject SteuerVorschlagAblage ablage;
    @Inject MandantKontext kontext;
    @Inject MandantProvisionierung provisionierung;
    @Inject MandantVerzeichnis verzeichnis;

    @Test
    void konfigurationIstOhneTransaktionLesbarAberSpeichernNicht() {
        for (MandantCode mandant : List.of(new MandantCode("urinet"), new MandantCode("vhf-gsk"))) {
            if (verzeichnis.aktivesSchema(mandant).isEmpty()) {
                provisionierung.anlegen(mandant.wert(), null, null);
            }
            CompletableFuture.runAsync(() -> kontext.mit(mandant, () -> {
                ablage.steuerfunktionAktiv();
                var kategorien = ablage.kategorien(mandant);
                assertThat(ablage.aktiveKategorien()).isEqualTo(kategorien);
                kategorien.forEach(kategorie -> assertThat(ablage.aktiveKategorie(kategorie.code()))
                        .contains(kategorie));
                assertThatThrownBy(() -> ablage.vorschlaegeSpeichern(UUID.randomUUID(), List.of()))
                        .isInstanceOf(TransactionalException.class);
            })).join();
        }
    }
}
