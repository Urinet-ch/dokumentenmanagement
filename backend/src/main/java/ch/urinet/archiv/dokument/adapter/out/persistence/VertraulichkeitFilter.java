package ch.urinet.archiv.dokument.adapter.out.persistence;

import ch.urinet.archiv.integration.application.webseite.FesterFilter;
import ch.urinet.archiv.sicherheit.application.SichtregelSql;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;

import java.util.HashMap;
import java.util.Map;

/**
 * Übersetzt die {@link Sichtregel} in ein HQL-Prädikat auf {@link DokumentEintrag} (ohne Alias, für Panache) oder in
 * ein SQL-Prädikat auf {@code dokument} mit Alias (Suche, Aufgabe 4.5) mit genau den benutzten Parametern (Req 2.3,
 * 2.21, 2.24; design.md «Sicherheit»). Jede Abfrage für einen Benutzer – Direktzugriff, Liste, Suche, Zähler, Paging –
 * hängt das Prädikat an; ein unsichtbares Dokument fehlt so überall. Beide Varianten entstehen aus
 * {@link SichtregelSql#praedikat}, derselben Quelle wie die Sicht der Wissensbasis.
 *
 * @param bedingung HQL-Bedingung, {@code "1 = 1"} bei uneingeschränkter Sicht
 * @param parameter benannte Parameter der Bedingung
 */
record VertraulichkeitFilter(String bedingung, Map<String, Object> parameter) {

    VertraulichkeitFilter {
        parameter = Map.copyOf(parameter);
    }

    private static final SichtregelSql.Spalten HQL =
            new SichtregelSql.Spalten("bestaetigt", "erstelltVon", "vertraulichkeit", "personBenutzer");

    /** HQL-Prädikat auf {@link DokumentEintrag} ohne Alias. */
    static VertraulichkeitFilter fuer(Sichtregel regel) {
        if (regel.webseite() != null) {
            // der feste Filter der Webseiten-Schnittstelle ist nur als SQL gebaut: lieber Fehler als eine zu weite Sicht
            throw new IllegalStateException("Sichtregel der Webseite nur für SQL-Abfragen");
        }
        SichtregelSql.Ausdruck ausdruck = SichtregelSql.praedikat(regel, HQL);
        return new VertraulichkeitFilter(ausdruck.bedingung(), ausdruck.parameter());
    }

    /** SQL-Prädikat auf {@code dokument} unter dem Alias {@code alias} (fester Bezeichner, nie Benutzereingabe). */
    static VertraulichkeitFilter sql(Sichtregel regel, String alias) {
        SichtregelSql.Ausdruck ausdruck = SichtregelSql.dokument(regel, alias);
        VertraulichkeitFilter sicht = new VertraulichkeitFilter(ausdruck.bedingung(), ausdruck.parameter());
        if (regel.webseite() != null) {
            sicht = webseite(sicht, regel.webseite(), alias);
        }
        return regel.jahresfreigabeDokumente() ? jahresfreigabe(sicht, regel, alias) : sicht;
    }

    /**
     * Im Privatmandanten ordnet nur eine aktuelle, bestätigte Steuermarkierung ein Dokument einem Steuerjahr zu.
     * Jedes aktuelle Jahr des Dokuments muss freigegeben sein; fehlende oder nicht bestätigte Zuordnungen bleiben
     * unsichtbar. Ein Belegdatum wird nicht als Steuerjahr ausgelegt (Req 2.32).
     */
    private static VertraulichkeitFilter jahresfreigabe(VertraulichkeitFilter sicht, Sichtregel regel, String alias) {
        String bedingung = """
                (
                    coalesce((select inhalt #>> '{steuer,mandantenart}'
                              from konfiguration_version order by version desc limit 1), '') = 'FIRMA'
                    or (
                        (select inhalt #>> '{steuer,mandantenart}'
                         from konfiguration_version order by version desc limit 1) = 'PRIVAT'
                        and exists (
                            select 1 from steuer_markierung m
                            where m.dokument_id = %1$s.id
                        )
                        and not exists (
                            select 1
                            from steuer_markierung m
                            left join lateral (
                                select v.steuerjahr, v.status
                                from steuer_markierung_version v
                                where v.markierung_id = m.id
                                order by v.version desc
                                limit 1
                            ) stand on true
                            where m.dokument_id = %1$s.id
                              and (
                                  stand.status is distinct from 'BESTAETIGT'
                                  or not exists (
                                      select 1
                                      from steuer_jahresfreigabe f
                                      where f.jahr = stand.steuerjahr
                                        and f.treuhaender_id = :jahresfreigabeBenutzer
                                        and f.widerrufen_am is null
                                        and not exists (
                                            select 1
                                            from steuer_jahresfreigabe neuer
                                            where neuer.jahr = f.jahr
                                              and neuer.treuhaender_id = f.treuhaender_id
                                              and neuer.id > f.id
                                        )
                                  )
                              )
                        )
                    )
                )
                """.formatted(alias);
        return sicht.und(bedingung, Map.of("jahresfreigabeBenutzer", regel.benutzer()));
    }

    /**
     * Webseiten-Schnittstelle: die Sicht der Regel und dazu der feste Filter ({@link FesterFilter}) samt Parameter
     * {@code stufen}; Jahr und Ausgabe als gebundene Werte.
     */
    private static VertraulichkeitFilter webseite(VertraulichkeitFilter sicht, Sichtregel.Webseite w, String alias) {
        Map<String, Object> parameter = new HashMap<>(sicht.parameter());
        StringBuilder bedingung = new StringBuilder(sicht.bedingung()).append(" and ")
                .append(FesterFilter.bedingung(alias));
        parameter.put(FesterFilter.PARAMETER, w.stufen().toArray(String[]::new));
        if (w.jahr() != null) {
            bedingung.append(" and ").append(alias).append(".zusatz ->> 'jahr' = :webJahr");
            parameter.put("webJahr", w.jahr());
        }
        if (w.ausgabe() != null) {
            bedingung.append(" and ").append(alias).append(".zusatz ->> 'ausgabe' = :webAusgabe");
            parameter.put("webAusgabe", w.ausgabe());
        }
        return new VertraulichkeitFilter("(" + bedingung + ")", parameter);
    }

    /** Verknüpft das Prädikat mit einer weiteren Bedingung und deren Parametern. */
    VertraulichkeitFilter und(String weitere, Map<String, Object> weitereParameter) {
        Map<String, Object> alle = new HashMap<>(parameter);
        alle.putAll(weitereParameter);
        return new VertraulichkeitFilter(bedingung + " and " + weitere, alle);
    }
}
