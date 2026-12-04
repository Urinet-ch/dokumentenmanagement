package ch.urinet.archiv.steuerunterlagen.application;

import ch.urinet.archiv.dokument.application.DokumentRepository;
import ch.urinet.archiv.dokumentart.domain.Vertraulichkeit;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.steuer.adapter.out.sicherheit.SteuerSichtfilterJahresfreigabe;
import ch.urinet.archiv.steuer.application.SteuerSichtfilter;
import ch.urinet.archiv.steuerunterlagen.domain.Jahresfreigabe;
import io.quarkus.arc.Arc;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.security.Principal;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@QuarkusTest
class SteuerSichtfilterDatenbankTest {
    @Inject
    Instance<EntityManager> entityManager;

    @Inject
    SteuerSichtfilter eingesteckterFilter;

    @Test
    void cdiWaehltDenEchtenAdapter() {
        assertThat(Arc.container().beanManager().getBeans(SteuerSichtfilter.class))
                .anyMatch(bean -> bean.getBeanClass().equals(Platzhalter.class));
        assertThat(eingesteckterFilter).isInstanceOf(SteuerSichtfilterJahresfreigabe.class);
    }

    @ApplicationScoped
    public static class Platzhalter implements SteuerSichtfilter {
        @Override
        public void pruefen(int steuerjahr) {
            throw new IllegalStateException("Der Platzhalter darf nicht gewählt werden");
        }
    }

    @Test
    void aktuelleBestaetigteMarkierungWirdVorDerAggregationGeprueft() {
        QuarkusTransaction.requiringNew().run(() -> {
            EntityManager em = entityManager.get();
            em.createNativeQuery("create temporary table dokument (id uuid, status text) on commit drop").executeUpdate();
            em.createNativeQuery("create temporary table konfiguration_version (version int) on commit drop")
                    .executeUpdate();
            em.createNativeQuery("create temporary table steuer_jahresfreigabe (id int) on commit drop")
                    .executeUpdate();
            em.createNativeQuery("create temporary table steuer_markierung (id uuid, dokument_id uuid) on commit drop")
                    .executeUpdate();
            em.createNativeQuery("""
                    create temporary table steuer_markierung_version
                        (markierung_id uuid, version int, steuerjahr int, status text, kategorie_code text)
                        on commit drop
                    """).executeUpdate();

            UUID dokument = UUID.randomUUID();
            UUID markierung = UUID.randomUUID();
            em.createNativeQuery("insert into dokument values (:id, 'ARCHIVIERT')")
                    .setParameter("id", dokument).executeUpdate();
            em.createNativeQuery("insert into steuer_markierung values (:id, :dokument)")
                    .setParameter("id", markierung).setParameter("dokument", dokument).executeUpdate();
            em.createNativeQuery("""
                    insert into steuer_markierung_version values
                        (:id, 1, 2025, 'BESTAETIGT', 'SYNTHETISCH'),
                        (:id, 2, 2025, 'ABGELEHNT', 'SYNTHETISCH')
                    """).setParameter("id", markierung).executeUpdate();
            var filter = filter();
            assertThatCode(() -> filter.pruefen(2025)).doesNotThrowAnyException();
            em.createNativeQuery("""
                    insert into steuer_markierung_version values (:id, 3, 2025, 'BESTAETIGT', 'SYNTHETISCH')
                    """).setParameter("id", markierung).executeUpdate();
            assertThatThrownBy(() -> filter.pruefen(2025)).isInstanceOf(FachFehler.class);
        });
    }

    private SteuerSichtfilterJahresfreigabe filter() {
        JahresfreigabeRepository freigaben = new JahresfreigabeRepository() {
            @Override
            public Optional<Jahresfreigabe> letzterStand(int jahr, String treuhaenderId) {
                return Optional.empty();
            }

            @Override
            public void freigeben(MandantCode mandant, int jahr, String treuhaenderId, String akteur, Instant zeit) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void widerrufen(MandantCode mandant, int jahr, String treuhaenderId, String akteur, Instant zeit) {
                throw new UnsupportedOperationException();
            }
        };
        DokumentRepository dokumente = (DokumentRepository) Proxy.newProxyInstance(
                DokumentRepository.class.getClassLoader(), new Class<?>[]{DokumentRepository.class},
                (proxy, methode, args) -> {
                    if (methode.getName().equals("finden")) return Optional.empty();
                    throw new UnsupportedOperationException(methode.getName());
                });
        var sichtpruefung = new SteuerSichtpruefung(freigaben, dokumente,
                code -> Optional.of(new SteuerkategorienAbfrage.Kategorie(code, Vertraulichkeit.NORMAL)));
        SecurityIdentity identitaet = (SecurityIdentity) Proxy.newProxyInstance(
                SecurityIdentity.class.getClassLoader(), new Class<?>[]{SecurityIdentity.class},
                (proxy, methode, args) -> switch (methode.getName()) {
                    case "getRoles" -> Set.of("inhaber");
                    case "getPrincipal" -> (Principal) () -> "synthetisch";
                    default -> throw new UnsupportedOperationException(methode.getName());
                });
        return new SteuerSichtfilterJahresfreigabe(identitaet, sichtpruefung, entityManager);
    }
}
