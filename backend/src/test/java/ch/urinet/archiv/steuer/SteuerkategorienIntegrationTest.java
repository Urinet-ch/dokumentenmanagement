package ch.urinet.archiv.steuer;

import ch.urinet.archiv.dokumentart.domain.Vertraulichkeit;
import ch.urinet.archiv.steuer.application.SteuerkategorienAbfrage;
import ch.urinet.archiv.steuer.domain.SteuerKategorie;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
@TestProfile(SteuerkategorienIntegrationTest.MitKatalog.class)
@Tag("start-1")
class SteuerkategorienIntegrationTest {
    public static class MitKatalog implements QuarkusTestProfile {
        @Produces
        @ApplicationScoped
        @Alternative
        @Priority(2)
        SteuerkategorienAbfrage katalog() {
            return new SteuerkategorienAbfrage() {
                @Override
                public boolean steuerfunktionAktiv() {
                    return true;
                }

                @Override
                public List<SteuerKategorie> aktiveKategorien() {
                    return List.of();
                }

                @Override
                public Optional<SteuerKategorie> aktiveKategorie(String code) {
                    return Optional.empty();
                }

                @Override
                public Optional<Vertraulichkeit> mindestVertraulichkeit(String code) {
                    return Optional.empty();
                }
            };
        }
    }

    @Inject SteuerkategorienAbfrage kategorien;

    @Test
    void echterKatalogHatVorrangVorFailClosedPlatzhalter() {
        assertThat(kategorien.steuerfunktionAktiv()).isTrue();
    }
}
