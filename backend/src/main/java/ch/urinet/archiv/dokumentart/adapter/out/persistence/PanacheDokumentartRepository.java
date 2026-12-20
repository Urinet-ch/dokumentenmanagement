package ch.urinet.archiv.dokumentart.adapter.out.persistence;

import ch.urinet.archiv.dokumentart.application.DokumentartRepository;
import ch.urinet.archiv.dokumentart.domain.AufbewahrungAb;
import ch.urinet.archiv.dokumentart.domain.Aufbewahrungsregel;
import ch.urinet.archiv.dokumentart.domain.Dokumentart;
import ch.urinet.archiv.dokumentart.domain.Vertraulichkeit;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import io.quarkus.panache.common.Sort;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.persistence.EntityManager;

import java.util.List;
import java.util.Optional;

/** {@link DokumentartRepository} über {@link DokumentartEintrag} im Schema des Mandanten der Anfrage (ADR-002). */
@ApplicationScoped
public class PanacheDokumentartRepository implements DokumentartRepository {

    private final Instance<EntityManager> em;

    public PanacheDokumentartRepository(Instance<EntityManager> em) {
        this.em = em;
    }

    @Override
    public List<Dokumentart> alle() {
        return DokumentartEintrag.<DokumentartEintrag>listAll(Sort.by("code")).stream()
                .map(PanacheDokumentartRepository::art).toList();
    }

    @Override
    public Optional<Dokumentart> finden(String code) {
        return DokumentartEintrag.<DokumentartEintrag>findByIdOptional(code).map(PanacheDokumentartRepository::art);
    }

    @Override
    public boolean existiert(String code) {
        return DokumentartEintrag.count("code", code) > 0;
    }

    @Override
    public boolean hatDateinamenRegelOderAlias(String code) {
        return (Boolean) em.get().createNativeQuery("""
                select exists (select 1 from dateinamen_regel where art = :code)
                    or exists (select 1 from belegnummer_alias where art = :code)
                """).setParameter("code", code).getSingleResult();
    }

    @Override
    public void anlegen(Dokumentart art) {
        DokumentartEintrag eintrag = new DokumentartEintrag();
        eintrag.code = art.code();
        uebernehmen(art, eintrag);
        eintrag.persist();
    }

    @Override
    public void speichern(Dokumentart art) {
        DokumentartEintrag eintrag = DokumentartEintrag.findById(art.code());
        uebernehmen(art, eintrag);
    }

    @Override
    public void loeschen(String code) {
        DokumentartEintrag eintrag = DokumentartEintrag.findById(code);
        if (eintrag == null) {
            return;
        }
        if (eintrag.fremdbelegArt != null || eintrag.ohneZahlungsdatenArt != null) {
            // Verweise zuerst lösen: Löschen zwei Arten, die aufeinander verweisen, scheitert sonst am Fremdschlüssel.
            eintrag.fremdbelegArt = null;
            eintrag.ohneZahlungsdatenArt = null;
            DokumentartEintrag.flush();
        }
        eintrag.delete();
    }

    private static void uebernehmen(Dokumentart art, DokumentartEintrag eintrag) {
        eintrag.name = art.name();
        eintrag.beschreibung = art.beschreibung();
        eintrag.gruppen = art.gruppen().toArray(String[]::new);
        eintrag.pflichtfelder = art.pflichtfelder().toArray(String[]::new);
        eintrag.zusatzSchema = art.zusatzSchema();
        eintrag.vertraulichkeit = art.vertraulichkeit().name();
        eintrag.aufbewahrungJahre = art.aufbewahrung().jahre();
        eintrag.aufbewahrungAb = art.aufbewahrung().ab() == null ? null : art.aufbewahrung().ab().name();
        eintrag.aufbewahrungFeld = art.aufbewahrung().feld();
        eintrag.gesetzlichePflicht = art.gesetzlichePflicht();
        eintrag.aktiv = art.aktiv();
        eintrag.selbstAusgestellt = art.selbstAusgestellt();
        eintrag.belegnummerMuster = art.belegnummerMuster().toArray(String[]::new);
        eintrag.qrReferenzMuster = art.qrReferenzMuster();
        eintrag.fremdbelegArt = art.fremdbelegArt();
        eintrag.ohneZahlungsdatenArt = art.ohneZahlungsdatenArt();
        eintrag.kiVorschlag = art.kiVorschlag();
        eintrag.kiFelder = art.kiFelder().toArray(String[]::new);
        eintrag.kiHinweise = art.kiHinweise();
        eintrag.reihenfolge = art.reihenfolge();
    }

    /** Eine gespeicherte Art, die die Regeln verletzt, ist ein Serverfehler (500), keine ungültige Anfrage. */
    private static Dokumentart art(DokumentartEintrag e) {
        try {
            return gelesen(e);
        } catch (FachFehler | IllegalArgumentException | NullPointerException fehler) {
            throw new IllegalStateException("Dokumentart " + e.code + " in der Datenbank ist ungültig", fehler);
        }
    }

    private static Dokumentart gelesen(DokumentartEintrag e) {
        return new Dokumentart(e.code, e.name, e.beschreibung, liste(e.gruppen), liste(e.pflichtfelder),
                e.zusatzSchema == null ? Dokumentart.OHNE_ZUSATZ : e.zusatzSchema,
                Vertraulichkeit.valueOf(e.vertraulichkeit),
                new Aufbewahrungsregel(e.aufbewahrungJahre,
                        e.aufbewahrungAb == null ? null : AufbewahrungAb.valueOf(e.aufbewahrungAb), e.aufbewahrungFeld),
                e.gesetzlichePflicht, e.aktiv, e.selbstAusgestellt, liste(e.belegnummerMuster),
                e.fremdbelegArt, e.ohneZahlungsdatenArt, e.kiVorschlag, liste(e.kiFelder), e.kiHinweise,
                e.reihenfolge, e.qrReferenzMuster);
    }

    private static List<String> liste(String[] werte) {
        return werte == null ? List.of() : List.of(werte);
    }
}
