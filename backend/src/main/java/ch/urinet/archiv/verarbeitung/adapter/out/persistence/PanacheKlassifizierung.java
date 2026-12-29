package ch.urinet.archiv.verarbeitung.adapter.out.persistence;

import ch.urinet.archiv.ki.domain.ErfassungPrompt;
import ch.urinet.archiv.verarbeitung.application.KlassifizierungPort;
import ch.urinet.archiv.verarbeitung.application.KlassifizierungPort.AbgelaufeneSperre;
import ch.urinet.archiv.verarbeitung.domain.Klassifizierungszustand;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static ch.urinet.archiv.verarbeitung.application.KlassifizierungPort.Grenze.DROSSEL;
import static ch.urinet.archiv.verarbeitung.application.KlassifizierungPort.Grenze.SPERRGRENZE;

/** Mandantenschema für lokale Klassifizierungssperren (Changeset 253). */
@ApplicationScoped
@Transactional(Transactional.TxType.MANDATORY)
public class PanacheKlassifizierung implements KlassifizierungPort {

    private static final int MAX_OFFENE_SPERREN_PRO_TOKEN = 5;

    private static final String BEREITSTELLBEDINGUNG = """
            d.status = 'EINGANGSKORB'
                and d.lokal_bereitgestellt_am is not null
                and d.bestaetigt is null
                and d.ki_vorschlag is null
                and d.lokaler_vorschlag is null
                and not exists (select 1 from public.auftrag a
                    join public.mandant m on m.code = a.mandant
                    where m.schema_name = current_schema()
                        and a.typ = 'KI_VORSCHLAG' and a.status in ('OFFEN', 'LAEUFT')
                        and a.nutzlast->>'dokumentId' = d.id::text
                        and a.nutzlast->>'onlineVorschlagAnfordern' = 'true')
                and exists (select 1 from dokument_datei f
                    where f.dokument_id = d.id and f.rolle = 'ORIGINAL'
                        and f.status = 'AKTIV' and f.sha256 is not null)
            """;

    private static final String ABHOLBEDINGUNG = BEREITSTELLBEDINGUNG + """
                and not exists (select 1 from klassifizierung_sperre s
                    where s.dokument_id = d.id and s.status = 'OFFEN')
                and coalesce(v.gescheiterte_versuche, 0) < 3
            """;

    private static final String WARTENBEDINGUNG = BEREITSTELLBEDINGUNG + """
                and coalesce(v.gescheiterte_versuche, 0) < 3
            """;

    private final Instance<EntityManager> em;

    public PanacheKlassifizierung(Instance<EntityManager> em) {
        this.em = em;
    }

    /**
     * Sperrt bis zu {@code anzahl} bereitgestellte Dokumente. Hat eine gleichzeitige Abholung ein Dokument nach dem
     * Schnappschuss dieser Abfrage gesperrt, überspringt {@code on conflict … do nothing} es am Teilindex
     * {@code klassifizierung_sperre_offen_ux}; geliefert werden nur die übrigen, im Grenzfall keines.
     */
    @Override
    public AbholErgebnis abholen(String tokenId, int anzahl, int maxAbholungenProMinute) {
        if (anzahl < 1 || anzahl > MAX_OFFENE_SPERREN_PRO_TOKEN || maxAbholungenProMinute < 1) {
            throw new IllegalArgumentException("Abholungsgrenze ausserhalb 1 bis 5");
        }
        em.get().createNativeQuery("select pg_advisory_xact_lock(hashtextextended(:tokenId, 0))")
                .setParameter("tokenId", tokenId)
                .getSingleResult();
        em.get().createNativeQuery("""
                        delete from klassifizierung_abholung
                        where abgeholt_am <= clock_timestamp() - interval '1 minute'
                        """).executeUpdate();
        Number abholungenImZeitfenster = (Number) em.get().createNativeQuery("""
                        select count(*) from klassifizierung_abholung
                        where token_id = :tokenId
                            and abgeholt_am > clock_timestamp() - interval '1 minute'
                        """)
                .setParameter("tokenId", tokenId)
                .getSingleResult();
        if (abholungenImZeitfenster.intValue() >= maxAbholungenProMinute) {
            return new AbholErgebnis(List.of(), Optional.of(DROSSEL));
        }
        em.get().createNativeQuery("""
                        insert into klassifizierung_abholung (token_id) values (:tokenId)
                        """)
                .setParameter("tokenId", tokenId)
                .executeUpdate();
        Number offeneSperren = (Number) em.get().createNativeQuery("""
                        select count(*) from klassifizierung_sperre
                        where token_id = :tokenId and status = 'OFFEN' and ablauf > clock_timestamp()
                        """)
                .setParameter("tokenId", tokenId)
                .getSingleResult();
        int verbleibend = MAX_OFFENE_SPERREN_PRO_TOKEN - offeneSperren.intValue();
        if (verbleibend <= 0) {
            return new AbholErgebnis(List.of(), Optional.of(SPERRGRENZE));
        }
        int lieferlimit = Math.min(anzahl, verbleibend);
        @SuppressWarnings("unchecked")
        List<Object[]> zeilen = em.get().createNativeQuery("""
                        with kandidaten as (
                            select d.id, d.version
                            from dokument d
                            left join klassifizierung_versuchsstand v on v.dokument_id = d.id
                            where %s
                            order by (select count(*) from klassifizierung_sperre bisher
                                    where bisher.dokument_id = d.id),
                                d.lokal_bereitgestellt_am, d.id
                            limit :anzahl
                            for update of d skip locked
                        ), neue_sperren as (
                            insert into klassifizierung_sperre
                                (id, dokument_id, token_id, dokument_version, ablauf)
                            select gen_random_uuid(), id, :tokenId, version,
                                clock_timestamp() + interval '10 minutes'
                            from kandidaten
                            on conflict (dokument_id) where status = 'OFFEN' do nothing
                            returning id, dokument_id, token_id, dokument_version, erstellt, ablauf, status
                        )
                        select s.id, s.dokument_id, s.dokument_version, s.ablauf, f.sha256, d.volltext,
                            d.qr_daten::text, d.konfiguration_version, f.mime, d.seiten
                        from neue_sperren s
                        join dokument d on d.id = s.dokument_id
                        join lateral (select sha256, mime from dokument_datei
                            where dokument_id = d.id and rolle = 'ORIGINAL' and status = 'AKTIV'
                            order by nr limit 1) f on true
                        order by s.erstellt, s.dokument_id
                        """.formatted(ABHOLBEDINGUNG))
                .setParameter("anzahl", lieferlimit)
                .setParameter("tokenId", tokenId)
                .getResultList();
        return new AbholErgebnis(zeilen.stream().map(PanacheKlassifizierung::abholung).toList(), Optional.empty());
    }

    @Override
    public List<AbgelaufeneSperre> abgelaufeneSperrenAktualisieren() {
        @SuppressWarnings("unchecked")
        List<Object[]> zeilen = em.get().createNativeQuery("""
                        with abgelaufene as (
                            update klassifizierung_sperre set status = 'ABGELAUFEN'
                            where status = 'OFFEN' and ablauf <= clock_timestamp()
                            returning token_id, dokument_id
                        )
                        select token_id, dokument_id from abgelaufene
                        """).getResultList();
        return zeilen.stream().map(z -> new AbgelaufeneSperre((String) z[0], (UUID) z[1])).toList();
    }

    @Override
    public Map<UUID, Klassifizierungszustand> zustaende(List<UUID> dokumente) {
        if (dokumente.isEmpty()) {
            return Map.of();
        }
        @SuppressWarnings("unchecked")
        List<Object[]> zeilen = em.get().createNativeQuery("""
                        select d.id, case
                            when exists (select 1 from public.auftrag a
                                join public.mandant m on m.code = a.mandant
                                where m.schema_name = current_schema()
                                    and a.typ = 'KI_VORSCHLAG' and a.status in ('OFFEN', 'LAEUFT')
                                    and a.nutzlast->>'dokumentId' = d.id::text
                                    and a.nutzlast->>'onlineVorschlagAnfordern' = 'true')
                                then 'ONLINE_ANGEFORDERT'
                            when d.lokaler_vorschlag is not null
                                and d.ki_vorschlag->>'vorschlagHerkunft' is distinct from 'ONLINE'
                                and d.ki_vorschlag->'herkunft'->>'vorschlag' is distinct from 'ONLINE'
                                then 'LOKAL_VORBEREITET'
                            when coalesce(v.gescheiterte_versuche, 0) >= 3 and d.ki_vorschlag is null
                                then 'OHNE_ERGEBNIS'
                            when %s then 'WARTET'
                            else null
                        end
                        from dokument d
                        left join klassifizierung_versuchsstand v on v.dokument_id = d.id
                        where d.id in (:ids)
                            and d.status = 'EINGANGSKORB'
                            and d.lokal_bereitgestellt_am is not null
                            and d.bestaetigt is null
                        """.formatted(WARTENBEDINGUNG))
                .setParameter("ids", dokumente)
                .getResultList();
        Map<UUID, Klassifizierungszustand> ergebnis = new HashMap<>();
        for (Object[] zeile : zeilen) {
            if (zeile[1] != null) {
                ergebnis.put((UUID) zeile[0], Klassifizierungszustand.valueOf((String) zeile[1]));
            }
        }
        return Map.copyOf(ergebnis);
    }

    @Override
    public Optional<Sperre> sperreLaden(String tokenId, UUID sperre, boolean sperren) {
        if (sperren) {
            // Dieselbe Reihenfolge wie bei der Online-Anforderung: erst Dokument, dann Sperre.
            em.get().createNativeQuery("""
                            select d.id from dokument d
                            join klassifizierung_sperre s on s.dokument_id = d.id
                            where s.id = :sperre and s.token_id = :tokenId
                            for update of d
                            """)
                    .setParameter("sperre", sperre)
                    .setParameter("tokenId", tokenId)
                    .getResultList();
        }
        String sql = """
                select s.id, s.dokument_id, s.status, s.ablauf > clock_timestamp(), s.dokument_version,
                    d.version, d.status, d.bestaetigt is not null, d.ki_vorschlag is not null,
                    original.sha256, original.mime, d.seiten
                from klassifizierung_sperre s
                join dokument d on d.id = s.dokument_id
                left join lateral (select sha256, mime from dokument_datei
                    where dokument_id = d.id and rolle = 'ORIGINAL' and status = 'AKTIV'
                    order by nr limit 1) original on true
                where s.id = :sperre and s.token_id = :tokenId
                """ + (sperren ? " for update of s" : "");
        @SuppressWarnings("unchecked")
        List<Object[]> zeilen = em.get().createNativeQuery(sql)
                .setParameter("sperre", sperre)
                .setParameter("tokenId", tokenId)
                .getResultList();
        return zeilen.stream().findFirst().map(PanacheKlassifizierung::sperre);
    }

    @Override
    public boolean vorschlagSichern(String tokenId, UUID sperre, int erwarteteVersion, String json, String modell) {
        int dokumentAktualisiert = em.get().createNativeQuery("""
                        update dokument d set lokaler_vorschlag = cast(:json as jsonb), lokales_modell = :modell,
                            lokaler_vorschlag_am = clock_timestamp()
                        where d.id = (select s.dokument_id from klassifizierung_sperre s
                            where s.id = :sperre and s.token_id = :tokenId and s.status = 'OFFEN'
                                and s.ablauf > clock_timestamp() and s.dokument_version = :version)
                            and d.status = 'EINGANGSKORB' and d.version = :version and d.bestaetigt is null
                            and d.ki_vorschlag is null and d.lokaler_vorschlag is null
                            and d.lokal_bereitgestellt_am is not null
                        """)
                .setParameter("json", json)
                .setParameter("modell", modell)
                .setParameter("sperre", sperre)
                .setParameter("tokenId", tokenId)
                .setParameter("version", erwarteteVersion)
                .executeUpdate();
        if (dokumentAktualisiert != 1) {
            return false;
        }
        return em.get().createNativeQuery("""
                        update klassifizierung_sperre set status = 'ZURUECKGESCHRIEBEN'
                        where id = :sperre and token_id = :tokenId and status = 'OFFEN'
                            and ablauf > clock_timestamp() and dokument_version = :version
                        """)
                .setParameter("sperre", sperre)
                .setParameter("tokenId", tokenId)
                .setParameter("version", erwarteteVersion)
                .executeUpdate() == 1;
    }

    @Override
    public boolean freigeben(String tokenId, UUID sperre, boolean ohneErgebnis) {
        if (ohneErgebnis) {
            em.get().createNativeQuery("select pg_advisory_xact_lock(hashtextextended(:tokenId, 0))")
                    .setParameter("tokenId", tokenId)
                    .getSingleResult();
            em.get().createNativeQuery("""
                            delete from klassifizierung_abholung
                            where abgeholt_am <= clock_timestamp() - interval '1 minute'
                            """).executeUpdate();
        }
        boolean freigegeben = em.get().createNativeQuery("""
                        update klassifizierung_sperre set status = :status
                        where id = :sperre and token_id = :tokenId and status = 'OFFEN'
                            and ablauf > clock_timestamp()
                        """)
                .setParameter("status", ohneErgebnis ? "OHNE_ERGEBNIS" : "FREIGEGEBEN")
                .setParameter("sperre", sperre)
                .setParameter("tokenId", tokenId)
                .executeUpdate() == 1;
        if (freigegeben && ohneErgebnis) {
            em.get().createNativeQuery("""
                            insert into klassifizierung_abholung (token_id) values (:tokenId)
                            """)
                    .setParameter("tokenId", tokenId)
                    .executeUpdate();
        }
        return freigegeben;
    }

    @Override
    public boolean sperrenAufheben(UUID dokumentId) {
        return em.get().createNativeQuery("""
                        update klassifizierung_sperre set status = 'FREIGEGEBEN'
                        where dokument_id = :dokumentId
                            and status = 'OFFEN'
                        """)
                .setParameter("dokumentId", dokumentId)
                .executeUpdate() > 0;
    }

    @Override
    public boolean gescheiterteZuruecksetzen(UUID dokumentId) {
        List<?> ids = em.get().createNativeQuery("""
                        select d.id
                        from dokument d
                        join klassifizierung_versuchsstand v on v.dokument_id = d.id
                        where d.id = :dokumentId
                            and d.status = 'EINGANGSKORB'
                            and d.lokal_bereitgestellt_am is not null
                            and d.bestaetigt is null
                            and d.ki_vorschlag is null
                            and d.lokaler_vorschlag is null
                            and v.gescheiterte_versuche >= 3
                            and not exists (select 1 from public.auftrag a
                                join public.mandant m on m.code = a.mandant
                                where m.schema_name = current_schema()
                                    and a.typ = 'KI_VORSCHLAG' and a.status in ('OFFEN', 'LAEUFT')
                                    and a.nutzlast->>'dokumentId' = d.id::text
                                    and a.nutzlast->>'onlineVorschlagAnfordern' = 'true')
                        for update of d
                        """)
                .setParameter("dokumentId", dokumentId)
                .getResultList();
        if (ids.isEmpty()) {
            return false;
        }
        return em.get().createNativeQuery("""
                        update klassifizierung_sperre set status = 'FREIGEGEBEN'
                        where dokument_id = :dokumentId
                            and (status in ('ABGELAUFEN', 'OHNE_ERGEBNIS')
                                or (status = 'OFFEN' and ablauf <= clock_timestamp()))
                        """)
                .setParameter("dokumentId", dokumentId)
                .executeUpdate() > 0;
    }

    private static Abholung abholung(Object[] z) {
        return new Abholung((UUID) z[0], (UUID) z[1], ((Number) z[2]).intValue(), instant(z[3]),
                (String) z[4], ErfassungPrompt.gekuerzt((String) z[5]), (String) z[6],
                ((Number) z[7]).intValue(), (String) z[8],
                z[9] == null ? null : ((Number) z[9]).intValue());
    }

    private static Sperre sperre(Object[] z) {
        return new Sperre((UUID) z[0], (UUID) z[1], (String) z[2], (Boolean) z[3],
                ((Number) z[4]).intValue(), ((Number) z[5]).intValue(), (String) z[6], (Boolean) z[7],
                (Boolean) z[8], (String) z[9], (String) z[10],
                z[11] == null ? null : ((Number) z[11]).intValue());
    }

    private static Instant instant(Object wert) {
        return switch (wert) {
            case Instant i -> i;
            case OffsetDateTime d -> d.toInstant();
            case Timestamp t -> t.toInstant();
            default -> throw new IllegalStateException("Unbekannter SQL-Zeitstempeltyp");
        };
    }
}
