package ch.urinet.archiv.steuer.adapter.out.sicherheit;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.sicherheit.application.Berechtigung;
import ch.urinet.archiv.sicherheit.application.Verweigerung;
import ch.urinet.archiv.sicherheit.domain.Aktion;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.steuer.application.SteuerSichtfilter;
import ch.urinet.archiv.steuerunterlagen.application.SteuerSichtpruefung;
import ch.urinet.archiv.steuerunterlagen.domain.SteuerAktion;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.annotation.Priority;
import jakarta.decorator.Decorator;
import jakarta.decorator.Delegate;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Ergänzt den kanonischen Sichtfilter um die vollständige Jahresfreigabe-Prüfung. */
@Decorator
@Priority(1)
public class SteuerSichtfilterJahresfreigabe implements SteuerSichtfilter {
    private static final String AKTUELLE_ZEITGRENZE = "select current_setting('statement_timeout')";
    private static final String ZEITGRENZE = "select set_config('statement_timeout', '30s', true)";
    private static final String ZEITGRENZE_WIEDERHERSTELLEN =
            "select set_config('statement_timeout', :zeitgrenze, true)";

    private final SteuerSichtfilter basisfilter;
    private final SecurityIdentity identitaet;
    private final SteuerSichtpruefung sichtpruefung;
    private final Instance<EntityManager> entityManager;
    private final Berechtigung berechtigung;

    @Inject
    public SteuerSichtfilterJahresfreigabe(@Delegate SteuerSichtfilter basisfilter, SecurityIdentity identitaet,
                                          SteuerSichtpruefung sichtpruefung,
                                          Instance<EntityManager> entityManager, Berechtigung berechtigung) {
        this.basisfilter = basisfilter;
        this.identitaet = identitaet;
        this.sichtpruefung = sichtpruefung;
        this.entityManager = entityManager;
        this.berechtigung = berechtigung;
    }

    @Override
    @Transactional
    public void pruefen(SteuerAktion aktion, int steuerjahr) {
        try {
            sichtPruefen(aktion, steuerjahr);
        } catch (FachFehler fehler) {
            verweigerungProtokollieren(fehler, aktion);
            throw fehler;
        }
    }

    @Override
    @Transactional
    public void dokumentePruefen(int steuerjahr, Collection<UUID> dokumentIds) {
        try {
            Rolle rolle = Rolle.ausRealmRollen(identitaet.getRoles())
                    .orElseThrow(() -> new FachFehler(Fehlercode.NICHT_ERLAUBT));
            Benutzer benutzer = new Benutzer(identitaet.getPrincipal().getName(), rolle);
            sichtpruefung.berechtigungPruefen(benutzer, SteuerAktion.A34, steuerjahr);
            sichtpruefung.dokumenteSichtbar(benutzer, dokumentIds);
        } catch (FachFehler fehler) {
            verweigerungProtokollieren(fehler, SteuerAktion.A34);
            throw fehler;
        }
    }

    private void verweigerungProtokollieren(FachFehler fehler, SteuerAktion aktion) {
        if (!(fehler instanceof Verweigerung) && fehler.code() == Fehlercode.NICHT_ERLAUBT) {
            berechtigung.ohneZugang(Optional.ofNullable(identitaet.getPrincipal().getName()),
                    Rolle.ausRealmRollen(identitaet.getRoles()), Optional.of(Aktion.valueOf(aktion.name())));
        }
    }

    private void sichtPruefen(SteuerAktion aktion, int steuerjahr) {
        Rolle rolle = Rolle.ausRealmRollen(identitaet.getRoles())
                .orElseThrow(() -> new FachFehler(Fehlercode.NICHT_ERLAUBT));
        Benutzer benutzer = new Benutzer(identitaet.getPrincipal().getName(), rolle);
        if (rolle == Rolle.INHABER) {
            // Der Basis-Platzhalter lässt nur Inhaber durch; Treuhänder prüft diese Dekoration vollständig.
            basisfilter.pruefen(aktion, steuerjahr);
        }
        sichtpruefung.berechtigungPruefen(benutzer, aktion, steuerjahr);

        String vorherigeZeitgrenze = (String) entityManager.get().createNativeQuery(AKTUELLE_ZEITGRENZE)
                .getSingleResult();
        entityManager.get().createNativeQuery(ZEITGRENZE).getSingleResult();
        entityManager.get().createNativeQuery("""
                lock table steuer_jahresfreigabe, steuer_markierung, steuer_markierung_version
                    in share row exclusive mode
                """).executeUpdate();
        @SuppressWarnings("unchecked")
        List<Object[]> zeilen = entityManager.get().createNativeQuery("""
                select d.id, v.kategorie_code
                from steuer_markierung m
                join dokument d on d.id = m.dokument_id
                join lateral (
                    select * from steuer_markierung_version
                    where markierung_id = m.id order by version desc limit 1
                ) v on true
                where v.steuerjahr = :jahr and v.status = 'BESTAETIGT' and d.status = 'ARCHIVIERT'
                """).setParameter("jahr", steuerjahr).getResultList();
        var kandidaten = zeilen.stream()
                .map(z -> new SteuerSichtpruefung.Kandidat(steuerjahr, (String) z[1], (UUID) z[0]))
                .toList();
        sichtpruefung.vollstaendigSichtbar(benutzer, aktion, steuerjahr, kandidaten);
        entityManager.get().createNativeQuery(ZEITGRENZE_WIEDERHERSTELLEN)
                .setParameter("zeitgrenze", vorherigeZeitgrenze).getSingleResult();
    }
}
