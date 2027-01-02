package ch.urinet.archiv.dokument.application;

import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class DokumentSichtbarkeitTest {

    @Test
    void einzelSichtfrageGibtIdUndBenutzerregelAnRepositoryWeiterUndLiefertErgebnisZurueck() {
        List<EinzelAufruf> aufrufe = new ArrayList<>();
        AtomicInteger ergebnisIndex = new AtomicInteger();
        List<Boolean> ergebnisse = List.of(false, true);
        DokumentRepository repository = repository((proxy, methode, argumente) -> {
            assertThat(methode.getName()).isEqualTo("sichtbar");
            aufrufe.add(new EinzelAufruf((UUID) argumente[0], (Sichtregel) argumente[1]));
            return ergebnisse.get(ergebnisIndex.getAndIncrement());
        });
        DokumentSichtbarkeit sichtbarkeit = new DokumentSichtbarkeit(repository);
        Benutzer mitarbeiter = new Benutzer("benutzer-mitarbeiter", Rolle.MITARBEITER);
        Benutzer treuhaender = new Benutzer("benutzer-treuhänder", Rolle.TREUHAENDER);
        UUID mitarbeiterDokument = UUID.randomUUID();
        UUID treuhaenderDokument = UUID.randomUUID();

        assertThat(sichtbarkeit.sichtbar(mitarbeiter, mitarbeiterDokument)).isFalse();
        assertThat(sichtbarkeit.sichtbar(treuhaender, treuhaenderDokument)).isTrue();

        assertThat(aufrufe).containsExactly(
                new EinzelAufruf(mitarbeiterDokument, Sichtregel.fuer(mitarbeiter)),
                new EinzelAufruf(treuhaenderDokument, Sichtregel.fuer(treuhaender)));
        assertThat(aufrufe.get(0).sichtregel()).isNotEqualTo(aufrufe.get(1).sichtregel());
    }

    @Test
    void sichtbareIdMengeGibtIdMengenUndBenutzerregelnWeiterUndLiefertRepositoryErgebnisUnveraendert() {
        List<MengenAufruf> aufrufe = new ArrayList<>();
        Set<UUID> mitarbeiterErgebnis = Set.of(UUID.randomUUID());
        Set<UUID> treuhaenderErgebnis = Set.of(UUID.randomUUID(), UUID.randomUUID());
        List<Set<UUID>> ergebnisse = List.of(mitarbeiterErgebnis, treuhaenderErgebnis);
        AtomicInteger ergebnisIndex = new AtomicInteger();
        DokumentRepository repository = repository((proxy, methode, argumente) -> {
            assertThat(methode.getName()).isEqualTo("sichtbareIds");
            aufrufe.add(new MengenAufruf((Collection<?>) argumente[0], (Sichtregel) argumente[1]));
            return ergebnisse.get(ergebnisIndex.getAndIncrement());
        });
        DokumentSichtbarkeit sichtbarkeit = new DokumentSichtbarkeit(repository);
        Benutzer mitarbeiter = new Benutzer("benutzer-mitarbeiter", Rolle.MITARBEITER);
        Benutzer treuhaender = new Benutzer("benutzer-treuhänder", Rolle.TREUHAENDER);
        List<UUID> mitarbeiterIds = List.of(UUID.randomUUID(), UUID.randomUUID());
        List<UUID> treuhaenderIds = List.of(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());

        assertThat(sichtbarkeit.sichtbareDokumentIds(mitarbeiter, mitarbeiterIds)).isSameAs(mitarbeiterErgebnis);
        assertThat(sichtbarkeit.sichtbareDokumentIds(treuhaender, treuhaenderIds)).isSameAs(treuhaenderErgebnis);

        assertThat(aufrufe).containsExactly(
                new MengenAufruf(mitarbeiterIds, Sichtregel.fuer(mitarbeiter)),
                new MengenAufruf(treuhaenderIds, Sichtregel.fuer(treuhaender)));
        assertThat(aufrufe.get(0).dokumentIds()).isSameAs(mitarbeiterIds);
        assertThat(aufrufe.get(1).dokumentIds()).isSameAs(treuhaenderIds);
        assertThat(aufrufe.get(0).sichtregel()).isNotEqualTo(aufrufe.get(1).sichtregel());
    }

    private static DokumentRepository repository(InvocationHandler handler) {
        return (DokumentRepository) Proxy.newProxyInstance(DokumentRepository.class.getClassLoader(),
                new Class<?>[] {DokumentRepository.class}, handler);
    }

    private record EinzelAufruf(UUID dokumentId, Sichtregel sichtregel) {
    }

    private record MengenAufruf(Collection<?> dokumentIds, Sichtregel sichtregel) {
    }
}
