package ch.urinet.archiv.steuerunterlagen.application;

import ch.urinet.archiv.dokument.application.DokumentRepository;
import ch.urinet.archiv.dokument.domain.Dokument;
import ch.urinet.archiv.dokument.domain.DokumentStatus;
import ch.urinet.archiv.dokumentart.domain.Vertraulichkeit;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.application.Berechtigung;
import ch.urinet.archiv.sicherheit.domain.Aktion;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.steuer.adapter.out.sicherheit.SteuerSichtfilterJahresfreigabe;
import ch.urinet.archiv.steuerunterlagen.domain.Jahresfreigabe;
import ch.urinet.archiv.steuerunterlagen.domain.SteuerAktion;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.enterprise.inject.Instance;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.security.Principal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SteuerSichtfilterIntegrationTest {
    private static final UUID DOKUMENT_ID = UUID.randomUUID();
    private final List<String> sql = new ArrayList<>();
    private final List<Aktion> verweigerungen = new ArrayList<>();
    private boolean freigabe = true;
    private boolean dokumentSichtbar = true;
    private boolean dokumentBestaetigt = true;
    private Set<UUID> unsichtbareDokumente = Set.of();
    private Vertraulichkeit mindeststufe = Vertraulichkeit.NORMAL;
    private String dokumentstufe = "NORMAL";
    private int batchFindenAufrufe;
    private int kategorienAbfragen;
    private SteuerSichtpruefung sichtpruefung;

    @Test
    void jahresvertragPrueftFreigabeUndAlleQuelldokumente() {
        var filter = filter(Set.of("treuhaender"));
        assertThatCode(() -> filter.pruefen(SteuerAktion.A32, 2025)).doesNotThrowAnyException();
        assertThat(sql).hasSize(5);
        assertThat(sql.getFirst()).contains("current_setting");
        assertThat(sql.get(1)).contains("statement_timeout");
        assertThat(sql.get(2)).containsIgnoringCase("lock table")
                .contains("steuer_jahresfreigabe", "steuer_markierung", "steuer_markierung_version")
                .doesNotContain("dokument", "konfiguration_version");
        assertThat(sql.get(3)).contains("steuer_markierung_version", "BESTAETIGT", "ARCHIVIERT");
        assertThat(sql.getLast()).contains("set_config", "statement_timeout");

        dokumentSichtbar = false;
        assertThatThrownBy(() -> filter.pruefen(SteuerAktion.A32, 2025)).isInstanceOf(FachFehler.class);
        dokumentSichtbar = true;
        dokumentBestaetigt = false;
        assertThatThrownBy(() -> filter.pruefen(SteuerAktion.A32, 2025)).isInstanceOf(FachFehler.class);
        dokumentBestaetigt = true;
        mindeststufe = Vertraulichkeit.PERSONAL;
        assertThatThrownBy(() -> filter.pruefen(SteuerAktion.A32, 2025)).isInstanceOf(FachFehler.class);
        dokumentstufe = "PERSONAL";
        assertThatCode(() -> filter.pruefen(SteuerAktion.A32, 2025)).doesNotThrowAnyException();
        freigabe = false;
        assertThatThrownBy(() -> filter.pruefen(SteuerAktion.A32, 2025)).isInstanceOf(FachFehler.class);
    }

    @Test
    void staerksteRolleUndFreigegebenesJahrSindMassgeblich() {
        assertThatThrownBy(() -> filter(Set.of("treuhaender")).pruefen(SteuerAktion.A32, 2026))
                .isInstanceOf(FachFehler.class);
        assertThatThrownBy(() -> filter(Set.of("treuhaender", "mitarbeiter")).pruefen(SteuerAktion.A32, 2025))
                .isInstanceOf(FachFehler.class);
        assertThatThrownBy(() -> filter(Set.of()).pruefen(SteuerAktion.A32, 2025)).isInstanceOf(FachFehler.class);
        assertThatCode(() -> filter(Set.of("inhaber")).pruefen(SteuerAktion.A32, 2025))
                .doesNotThrowAnyException();
    }

    @Test
    void vollstaendigkeitLaedtDokumenteUndKategorienGebundelt() {
        filter(Set.of("treuhaender"));
        UUID zweitesDokument = UUID.randomUUID();

        assertThatCode(() -> sichtpruefung.vollstaendigSichtbar(new Benutzer("synthetisch", Rolle.TREUHAENDER),
                SteuerAktion.A32, 2025,
                List.of(new SteuerSichtpruefung.Kandidat(2025, "SYNTHETISCH", DOKUMENT_ID),
                        new SteuerSichtpruefung.Kandidat(2025, "SYNTHETISCH", zweitesDokument),
                        new SteuerSichtpruefung.Kandidat(2025, "ANDERE", UUID.randomUUID()))))
                .doesNotThrowAnyException();
        assertThat(batchFindenAufrufe).isEqualTo(1);
        assertThat(kategorienAbfragen).isEqualTo(2);
    }

    @Test
    @Tag("req-4.3")
    @Tag("req-8.4")
    void unsichtbareQuelleVerhindertTeilweiseSichtbareSteuerauswertung() {
        filter(Set.of("inhaber"));
        UUID sichtbaresDokument = UUID.randomUUID();
        UUID unsichtbaresDokument = UUID.randomUUID();
        unsichtbareDokumente = Set.of(unsichtbaresDokument);

        assertThatThrownBy(() -> sichtpruefung.vollstaendigSichtbar(
                new Benutzer("synthetisch", Rolle.INHABER), SteuerAktion.A32, 2025,
                List.of(new SteuerSichtpruefung.Kandidat(2025, "SYNTHETISCH", sichtbaresDokument),
                        new SteuerSichtpruefung.Kandidat(2025, "SYNTHETISCH", unsichtbaresDokument))))
                .isInstanceOf(FachFehler.class);
        assertThat(batchFindenAufrufe).isEqualTo(1);
    }

    @Test
    void gespeicherteMappenquellenWerdenNachAktuellerDokumentsichtGeprueft() {
        var filter = filter(Set.of("treuhaender"));
        assertThatCode(() -> filter.dokumentePruefen(2025, List.of(DOKUMENT_ID))).doesNotThrowAnyException();

        dokumentSichtbar = false;
        assertThatThrownBy(() -> filter.dokumentePruefen(2025, List.of(DOKUMENT_ID)))
                .isInstanceOf(FachFehler.class);
        assertThat(verweigerungen).contains(Aktion.A34);
    }

    @Test
    void verweigerungenWerdenMitDerJeweiligenAktionGemeldet() {
        freigabe = false;
        for (SteuerAktion aktion : List.of(SteuerAktion.A32, SteuerAktion.A33, SteuerAktion.A35)) {
            assertThatThrownBy(() -> filter(Set.of("treuhaender")).pruefen(aktion, 2025))
                    .isInstanceOf(FachFehler.class);
        }
        assertThat(verweigerungen).containsExactly(Aktion.A32, Aktion.A33, Aktion.A35);
    }

    private SteuerSichtfilterJahresfreigabe filter(Set<String> rollen) {
        JahresfreigabeRepository freigaben = new JahresfreigabeRepository() {
            @Override
            public Optional<Jahresfreigabe> letzterStand(int jahr, String treuhaenderId) {
                return freigabe && jahr == 2025
                        ? Optional.of(new Jahresfreigabe("urinet", jahr, treuhaenderId, "inhaber",
                                Instant.EPOCH, null, null))
                        : Optional.empty();
            }

            @Override
            public List<Jahresfreigabe> aktiveFreigaben(MandantCode mandant) {
                return List.of();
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
        DokumentRepository dokumente = proxy(DokumentRepository.class, (methode, args) -> {
            if (!methode.equals("finden")) throw new UnsupportedOperationException(methode);
            if (args[0] instanceof Collection<?>) {
                batchFindenAufrufe++;
                return dokumentSichtbar ? ((Collection<?>) args[0]).stream()
                        .filter(id -> !unsichtbareDokumente.contains(id))
                        .map(id -> dokument((UUID) id)).toList() : List.of();
            }
            return dokumentSichtbar ? Optional.of(dokument()) : Optional.empty();
        });
        sichtpruefung = new SteuerSichtpruefung(freigaben, dokumente,
                new TestSteuerkategorienAbfrage(code -> {
                    kategorienAbfragen++;
                    return Optional.of(mindeststufe);
                }));
        SecurityIdentity identitaet = proxy(SecurityIdentity.class, (methode, args) -> switch (methode) {
            case "getRoles" -> rollen;
            case "getPrincipal" -> (Principal) () -> "synthetisch";
            default -> throw new UnsupportedOperationException(methode);
        });
        Query query = proxy(Query.class, (methode, args) -> switch (methode) {
            case "executeUpdate" -> 0;
            case "getSingleResult" -> sql.getLast().contains("current_setting") ? "0" : 0;
            case "setParameter" -> args[2];
            case "getResultList" -> List.<Object[]>of(new Object[]{DOKUMENT_ID, "SYNTHETISCH"});
            default -> throw new UnsupportedOperationException(methode);
        });
        EntityManager em = proxy(EntityManager.class, (methode, args) -> {
            if (!methode.equals("createNativeQuery")) throw new UnsupportedOperationException(methode);
            sql.add((String) args[0]);
            return query;
        });
        Instance<EntityManager> entityManager = proxy(Instance.class, (methode, args) -> {
            if (!methode.equals("get")) throw new UnsupportedOperationException(methode);
            return em;
        });
        var berechtigung = new Berechtigung((benutzer, id) -> true,
                (benutzer, rolle, aktion, id, grund) -> verweigerungen.add(aktion.orElseThrow()));
        return new SteuerSichtfilterJahresfreigabe((aktion, jahr) -> { }, identitaet, sichtpruefung,
                entityManager, berechtigung);
    }

    private Dokument dokument() {
        return dokument(DOKUMENT_ID);
    }

    private Dokument dokument(UUID id) {
        return new Dokument(id, "SYNTHETISCH", null, null, null, null, List.of(),
                dokumentstufe, null, "synthetisch", DokumentStatus.ARCHIVIERT,
                dokumentBestaetigt ? Instant.EPOCH : null, null, null, null, false, null, 1, null,
                false, null, null, null, null, null, null, null, null, null, null, null, null);
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> typ, Aufruf aufruf) {
        return (T) Proxy.newProxyInstance(typ.getClassLoader(), new Class<?>[]{typ},
                (proxy, methode, args) -> aufruf.ausfuehren(methode.getName(),
                        methode.getName().equals("setParameter") ? new Object[]{args[0], args[1], proxy} : args));
    }

    private interface Aufruf {
        Object ausfuehren(String methode, Object[] args);
    }
}
