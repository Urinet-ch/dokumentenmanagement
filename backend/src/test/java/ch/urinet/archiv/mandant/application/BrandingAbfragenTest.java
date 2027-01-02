package ch.urinet.archiv.mandant.application;

import ch.urinet.archiv.mandant.domain.Branding;
import ch.urinet.archiv.mandant.domain.MandantCode;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class BrandingAbfragenTest {

    @Test
    void teilweiseEinstellungenErgaenzenJeMandantNurDieGesetztenWerte() {
        MandantCode urinet = new MandantCode("urinet");
        MandantCode vhfGsk = new MandantCode("vhf-gsk");
        Map<String, Branding> standards = Map.of(
                "urinet.test.invalid", Branding.ausKonfiguration("UriNet", "/logos/urinet.png", "#ffffff", "de-CH"),
                "vhf-gsk.test.invalid",
                Branding.ausKonfiguration("VHF/GSK", "/logos/vhf-gsk.webp", "#1a2b5c", "de-CH"));
        Map<String, MandantCode> mandanten = Map.of(
                "urinet.test.invalid", urinet,
                "vhf-gsk.test.invalid", vhfGsk);
        Map<MandantCode, MandantEinstellungen.BrandingWerte> einstellungen = Map.of(
                urinet, new MandantEinstellungen.BrandingWerte("UriNet angepasst", null),
                vhfGsk, new MandantEinstellungen.BrandingWerte(null, "#eeb111"));

        BrandingVerzeichnis verzeichnis = new BrandingVerzeichnis() {
            @Override
            public Optional<Branding> fuerDomain(String domain) {
                return Optional.ofNullable(standards.get(domain));
            }

            @Override
            public Optional<Branding> fuerMandant(MandantCode mandant) {
                return Optional.empty();
            }

            @Override
            public Optional<MandantCode> mandantFuerDomain(String domain) {
                return Optional.ofNullable(mandanten.get(domain));
            }
        };
        MandantEinstellungen mandantEinstellungen = new MandantEinstellungen() {
            @Override
            public Werte lesen(MandantCode mandant) {
                throw new UnsupportedOperationException("Nicht Teil dieser Abfrage");
            }

            @Override
            public Optional<BrandingWerte> oeffentlichesBranding(MandantCode mandant) {
                return Optional.ofNullable(einstellungen.get(mandant));
            }
        };
        BrandingAbfragen abfragen = new BrandingAbfragen(verzeichnis, mandantEinstellungen);

        assertThat(abfragen.fuerDomain("urinet.test.invalid"))
                .isEqualTo(Branding.ausKonfiguration(
                        "UriNet angepasst", "/logos/urinet.png", "#ffffff", "de-CH"));
        assertThat(abfragen.fuerDomain("vhf-gsk.test.invalid"))
                .isEqualTo(Branding.ausKonfiguration(
                        "VHF/GSK", "/logos/vhf-gsk.webp", "#eeb111", "de-CH"));
    }
}
