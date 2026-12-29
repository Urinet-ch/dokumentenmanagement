package ch.urinet.archiv.dokument.adapter.out.persistence;

import ch.urinet.archiv.gemeinsam.adapter.out.persistence.OeffentlicherSuchauszugSql;
import ch.urinet.archiv.integration.application.webseite.FesterFilter;
import ch.urinet.archiv.integration.domain.webseite.Lesezugriff;
import ch.urinet.archiv.ki.application.oeffentlich.OeffentlicheDokumente;
import ch.urinet.archiv.ki.application.oeffentlich.OeffentlichesDokument;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Dokumente für den öffentlichen Chatbot (Spec 03, Aufgabe 11.3): jede Abfrage mit dem festen Filter
 * ({@link FesterFilter}) und den Stufen aus dem {@link Lesezugriff}, nie mit der Sicht der App. Das SQL entsteht aus
 * festen Stücken, jeder Wert wird gebunden. Ausgegeben werden Titel, Reihe, Ausgabe, Jahr, Seitenzahl und beim Suchen
 * ein Auszug ausschliesslich aus den ersten 20'000 Zeichen des Volltexts. Treffer dahinter bleiben unsichtbar; innerhalb
 * dieses Präfixes liefert PostgreSQL höchstens zwei Fragmente mit je 8 bis 20 Wörtern. {@code zusatz.jahr} zählt nur
 * als ganze Zahl.
 */
@ApplicationScoped
@Transactional(Transactional.TxType.MANDATORY)
public class PanacheOeffentlicheDokumente implements OeffentlicheDokumente {

    private static final String FEST = FesterFilter.bedingung("d") + " and d.bestaetigt is not null";

    @Override
    public List<OeffentlichesDokument> sichtbare(Collection<UUID> ids, Lesezugriff zugriff) {
        return abfragen(ids, zugriff, "cast(null as text)", null);
    }

    @Override
    public List<OeffentlichesDokument> treffer(Collection<UUID> ids, Lesezugriff zugriff, String begriff) {
        if (begriff == null || begriff.isBlank()) {
            throw new IllegalArgumentException("Suchbegriff fehlt");
        }
        return abfragen(ids, zugriff, OeffentlicherSuchauszugSql.suchauszug("d", 20_000, 2, 20, 8), begriff);
    }

    private List<OeffentlichesDokument> abfragen(Collection<UUID> ids, Lesezugriff zugriff, String auszug,
                                                  String begriff) {
        if (ids.isEmpty()) {
            return List.of();
        }
        var abfrage = em().createNativeQuery("select d.id, d.titel, d.art, a.name, "
                        + "d.zusatz ->> 'ausgabe', case when jsonb_typeof(d.zusatz -> 'jahr') = 'number' "
                        + "then d.zusatz ->> 'jahr' end, d.seiten, " + auszug
                        + " from dokument d left join dokumentart a on a.code = d.art "
                        + "where d.id in (:ids) and " + FEST)
                .setParameter("ids", List.copyOf(ids))
                .setParameter(FesterFilter.PARAMETER, FesterFilter.stufen(zugriff));
        if (begriff != null) {
            abfrage.setParameter("begriff", begriff);
        }
        @SuppressWarnings("unchecked")
        List<Object[]> zeilen = abfrage.getResultList();
        List<OeffentlichesDokument> ergebnis = new ArrayList<>(zeilen.size());
        for (Object[] z : zeilen) {
            ergebnis.add(new OeffentlichesDokument((UUID) z[0], (String) z[1], (String) z[2], (String) z[3],
                    (String) z[4], jahr((String) z[5]), z[6] == null ? null : ((Number) z[6]).intValue(),
                    (String) z[7]));
        }
        return List.copyOf(ergebnis);
    }

    @Override
    public Optional<String> inhalt(UUID id, Lesezugriff zugriff, int zeichen) {
        @SuppressWarnings("unchecked")
        List<String> zeilen = em().createNativeQuery("select left(d.volltext, :zeichen) from dokument d "
                        + "where d.id = :id and " + FEST)
                .setParameter("id", id).setParameter("zeichen", zeichen)
                .setParameter(FesterFilter.PARAMETER, FesterFilter.stufen(zugriff)).getResultList();
        // ein Dokument ohne Volltext liefert eine Zeile mit null
        return zeilen.stream().filter(java.util.Objects::nonNull).findFirst().filter(t -> !t.isBlank());
    }

    private static Integer jahr(String text) {
        if (text == null) {
            return null;
        }
        try {
            return Integer.valueOf(text.strip());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static EntityManager em() {
        return DokumentEintrag.getEntityManager();
    }
}
