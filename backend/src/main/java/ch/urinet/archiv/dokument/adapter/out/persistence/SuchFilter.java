package ch.urinet.archiv.dokument.adapter.out.persistence;

import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import ch.urinet.archiv.suche.domain.Suchanfrage;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Sicht und Filter einer Suche (Spec 01, Req 2.3, 14.2) als SQL-Bedingungen auf {@code dokument d} und
 * {@code dokument_finanz f} (left join), ohne Suchbegriff: gemeinsam für die Volltextsuche ({@link PanacheDokumentSuche})
 * und die Datenbankteile der Hybridsuche ({@link PanacheVektorSuche}, Spec 02, Req 2.5). Ohne {@code status} keine
 * verworfenen Dokumente. Nur feste Stücke, jeder Wert gebunden.
 */
final class SuchFilter {

    private SuchFilter() {
    }

    static boolean hatFinanzfilter(Suchanfrage anfrage) {
        return anfrage.betragVon() != null || anfrage.betragBis() != null || anfrage.richtung() != null
                || anfrage.belegnummer() != null;
    }

    /** Erste Bedingung ist die Sicht; die Werte landen in {@code parameter}. */
    static List<String> bedingungen(Suchanfrage a, Sichtregel regel, Map<String, Object> parameter) {
        return bedingungen(a, regel, parameter, false);
    }

    /** Mit {@code klassifikationenAuslassen} bleiben die Klassifikationsfilter für die Facettenabfrage separat. */
    static List<String> bedingungen(Suchanfrage a, Sichtregel regel, Map<String, Object> parameter,
                                   boolean klassifikationenAuslassen) {
        VertraulichkeitFilter sicht = VertraulichkeitFilter.sql(regel, "d");
        parameter.putAll(sicht.parameter());
        List<String> bedingungen = new ArrayList<>();
        bedingungen.add(sicht.bedingung());
        filter(bedingungen, parameter, "d.art = :art", "art", a.art());
        filter(bedingungen, parameter, "d.partner_id = :partner", "partner", a.partner());
        filter(bedingungen, parameter, "d.datum >= :datumVon", "datumVon", a.datumVon());
        filter(bedingungen, parameter, "d.datum <= :datumBis", "datumBis", a.datumBis());
        filter(bedingungen, parameter, "f.betrag >= :betragVon", "betragVon", a.betragVon());
        filter(bedingungen, parameter, "f.betrag <= :betragBis", "betragBis", a.betragBis());
        filter(bedingungen, parameter, "f.richtung = :richtung", "richtung",
                a.richtung() == null ? null : a.richtung().name());
        filter(bedingungen, parameter, "d.geschaeftsjahr = :geschaeftsjahr", "geschaeftsjahr", a.geschaeftsjahr());
        filter(bedingungen, parameter, "d.zusatz ->> 'jahr' = :jahr", "jahr",
                a.jahr() == null ? null : a.jahr().toString());
        if (a.veroeffentlicht() != null) {
            bedingungen.add("d.zusatz -> 'veroeffentlicht' = cast(:veroeffentlicht as jsonb)");
            parameter.put("veroeffentlicht", a.veroeffentlicht().toString());
        }
        filter(bedingungen, parameter, "f.belegnummer = :belegnummer", "belegnummer", a.belegnummer());
        if (a.status() == null) {
            bedingungen.add("d.status <> 'VERWORFEN'");
        } else {
            filter(bedingungen, parameter, "d.status = :status", "status", a.status());
        }
        if (!a.tags().isEmpty()) {
            List<String> namen = new ArrayList<>();
            for (int i = 0; i < a.tags().size(); i++) {
                namen.add(":tag" + i);
                parameter.put("tag" + i, a.tags().get(i));
            }
            bedingungen.add("d.tags @> cast(array[" + String.join(", ", namen) + "] as text[])");
        }
        if (!klassifikationenAuslassen) {
            int index = 0;
            for (Map.Entry<String, List<String>> eintrag : a.klassifikationen().entrySet()) {
                String parameterKlasse = "klassifikation" + index;
                List<String> parameterWerte = new ArrayList<>();
                parameter.put(parameterKlasse, eintrag.getKey());
                for (int i = 0; i < eintrag.getValue().size(); i++) {
                    String parameterWert = parameterKlasse + "Wert" + i;
                    parameter.put(parameterWert, eintrag.getValue().get(i));
                    parameterWerte.add(":" + parameterWert);
                }
                bedingungen.add("exists (select 1 from dokument_klassifikation k where k.dokument_id = d.id "
                        + "and k.klassifikation = :" + parameterKlasse + " and k.wert in ("
                        + String.join(", ", parameterWerte) + "))");
                index++;
            }
        }
        return bedingungen;
    }

    static String familie(Sichtregel regel) {
        String sicht = VertraulichkeitFilter.sql(regel, "n").bedingung();
        return """
                case when d.hauptfassung then d.id else coalesce((
                    with recursive familie(id) as (
                        select d.id
                        union
                        select n.id
                        from familie x
                        join dokument_beziehung b on b.von_id = x.id or b.zu_id = x.id
                        join dokument n on n.id = case when b.von_id = x.id then b.zu_id else b.von_id end
                        where b.typ in ('FASSUNG', 'UNTERSCHRIEBEN', 'ANHANG') and %s
                    )
                    select n.id from familie x join dokument n on n.id = x.id
                    order by n.hauptfassung desc, n.id limit 1
                ), d.id) end
                """.formatted(sicht);
    }

    private static void filter(List<String> bedingungen, Map<String, Object> parameter, String bedingung, String name,
                               Object wert) {
        if (wert != null) {
            bedingungen.add(bedingung);
            parameter.put(name, wert);
        }
    }
}
