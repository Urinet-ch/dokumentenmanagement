package ch.urinet.archiv.dokument.adapter.out.persistence;

import ch.urinet.archiv.dokument.application.DokumentAenderungPort;
import ch.urinet.archiv.dokument.application.DublettenRepository;
import ch.urinet.archiv.dokument.application.DublettenRepository.Dokument;
import ch.urinet.archiv.dokument.application.DublettenRepository.Dublette;
import ch.urinet.archiv.dokument.application.DublettenRepository.BelegnummerAlias;
import ch.urinet.archiv.dokument.domain.DubletteAktion;
import ch.urinet.archiv.dokument.domain.DubletteStufe;
import ch.urinet.archiv.dokument.domain.DokumentStatus;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Dubletten im Mandantenschema; die Hauptfassung und Beziehungen werden atomar mit der Entscheidung geändert. */
@ApplicationScoped
@Transactional(Transactional.TxType.MANDATORY)
public class PanacheDublettenRepository implements DublettenRepository {

    private static final String DOKUMENT_SQL = """
            select d.id,
                   coalesce(d.art, case when d.bestaetigt is null and d.ki_vorschlag ->> 'probe' is distinct from 'true' then d.ki_vorschlag ->> 'art' end),
                   coalesce(f.belegnummer, case when d.bestaetigt is null and d.ki_vorschlag ->> 'probe' is distinct from 'true' then d.ki_vorschlag ->> 'belegnummer' end),
                   d.partner_id,
                   coalesce(d.datum, case when d.bestaetigt is null and d.ki_vorschlag ->> 'probe' is distinct from 'true' then (d.ki_vorschlag ->> 'datum')::date end),
                   coalesce(f.betrag, case when d.bestaetigt is null and d.ki_vorschlag ->> 'probe' is distinct from 'true' then (d.ki_vorschlag ->> 'betrag')::numeric end),
                   coalesce(f.waehrung, case when d.bestaetigt is null and d.ki_vorschlag ->> 'probe' is distinct from 'true' then d.ki_vorschlag ->> 'waehrung' end), d.quelle,
                   case when d.text_simhash is null then d.volltext end,
                   d.text_simhash, d.status, d.version, d.hauptfassung,
                   qr.code ->> 'konto',
                   qr.code ->> 'referenztyp',
                   qr.code ->> 'referenz',
                   qr.code ->> 'betrag',
                   qr.code ->> 'waehrung'
            from dokument d left join dokument_finanz f on f.dokument_id = d.id
            left join lateral (select d.ki_vorschlag -> 'qrCode' as code) qr on true
            """;

    static final String KANDIDATEN_SQL = DOKUMENT_SQL + """
            where d.id <> :id and d.status in ('EINGANGSKORB','ARCHIVIERUNG','ARCHIVIERUNG_FEHLER','ARCHIVIERT')
              and ((cast(:art as text) is not null
                    and coalesce(d.art, case when d.bestaetigt is null and d.ki_vorschlag ->> 'probe' is distinct from 'true' then d.ki_vorschlag ->> 'art' end) = cast(:art as text))
                or (cast(:partner as uuid) is not null and d.partner_id = cast(:partner as uuid)))
            """;

    private final DokumentAenderungPort aenderung;

    public PanacheDublettenRepository(DokumentAenderungPort aenderung) {
        this.aenderung = aenderung;
    }

    @Override
    public Optional<Dokument> dokument(UUID id) {
        @SuppressWarnings("unchecked")
        List<Object[]> zeilen = em().createNativeQuery(DOKUMENT_SQL + " where d.id = :id")
                .setParameter("id", id).getResultList();
        return zeilen.stream().findFirst().map(PanacheDublettenRepository::dokument);
    }

    @Override
    public Map<UUID, Dokument> dokumente(Collection<UUID> ids) {
        List<UUID> eindeutigeIds = ids.stream().distinct().toList();
        if (eindeutigeIds.isEmpty()) {
            return Map.of();
        }
        @SuppressWarnings("unchecked")
        List<Object[]> zeilen = em().createNativeQuery(DOKUMENT_SQL + " where d.id = any(:ids)")
                .setParameter("ids", eindeutigeIds.toArray(UUID[]::new)).getResultList();
        Map<UUID, Dokument> ergebnis = new HashMap<>();
        for (Object[] zeile : zeilen) {
            Dokument dokument = dokument(zeile);
            ergebnis.put(dokument.id(), dokument);
        }
        return Map.copyOf(ergebnis);
    }

    @Override
    public Optional<Dokument> hauptfassung(UUID id) {
        return dokument(hauptfassungId(id));
    }

    @Override
    public Map<UUID, UUID> hauptfassungsIds(Collection<UUID> ids) {
        List<UUID> eindeutigeIds = ids.stream().distinct().toList();
        if (eindeutigeIds.isEmpty()) {
            return Map.of();
        }
        @SuppressWarnings("unchecked")
        List<Object[]> zeilen = em().createNativeQuery("""
                with recursive familie(wurzel, id) as (
                    select wurzeln.id, wurzeln.id
                    from unnest(cast(:ids as uuid[])) as wurzeln(id)
                    union
                    select f.wurzel, case when b.von_id = f.id then b.zu_id else b.von_id end
                    from dokument_beziehung b join familie f on b.von_id = f.id or b.zu_id = f.id
                    where b.typ in ('FASSUNG', 'UNTERSCHRIEBEN', 'ANHANG')
                )
                select f.wurzel, d.id
                from familie f join dokument d on d.id = f.id
                where d.hauptfassung
                """).setParameter("ids", eindeutigeIds.toArray(UUID[]::new)).getResultList();
        Map<UUID, UUID> ergebnis = new HashMap<>();
        for (Object[] zeile : zeilen) {
            UUID wurzel = (UUID) zeile[0];
            UUID hauptfassung = (UUID) zeile[1];
            if (ergebnis.putIfAbsent(wurzel, hauptfassung) != null) {
                throw new IllegalStateException("Mehrere Hauptfassungen in einer Dokumentbeziehung");
            }
        }
        return Map.copyOf(ergebnis);
    }

    @Override
    public List<Dokument> kandidaten(UUID dokumentId) {
        Optional<Dokument> aktuell = dokument(dokumentId);
        if (aktuell.isEmpty()) {
            return List.of();
        }
        Dokument d = aktuell.get();
        @SuppressWarnings("unchecked")
        List<Object[]> zeilen = em().createNativeQuery(KANDIDATEN_SQL)
                .setParameter("id", dokumentId).setParameter("art", d.art()).setParameter("partner", d.partnerId())
                .getResultList();
        return zeilen.stream().map(PanacheDublettenRepository::dokument).toList();
    }

    @Override
    public String belegnummerAufloesen(String art, String belegnummer) {
        return (String) em().createNativeQuery("""
                        select coalesce((select a.belegnummer from belegnummer_alias a
                            where a.art = :art and a.alias = :nummer), :nummer)
                        """)
                .setParameter("art", art).setParameter("nummer", belegnummer).getSingleResult();
    }

    @Override
    public List<BelegnummerAlias> belegnummerAliasse(Optional<String> art) {
        String sql = """
                select art, alias, belegnummer, erstellt_von, zeit from belegnummer_alias
                """ + art.map(ignored -> " where art = :art").orElse("") + " order by art, alias";
        var query = em().createNativeQuery(sql);
        art.ifPresent(wert -> query.setParameter("art", wert));
        @SuppressWarnings("unchecked")
        List<Object[]> zeilen = query.getResultList();
        return zeilen.stream().map(z -> new BelegnummerAlias((String) z[0], (String) z[1], (String) z[2],
                (String) z[3], instant(z[4]))).toList();
    }

    @Override
    public void belegnummerAliasSetzen(String art, String alias, String belegnummer, String benutzer) {
        em().createNativeQuery("""
                        select 1 from pg_advisory_xact_lock(
                            hashtextextended(current_schema() || ':belegnummer-alias:' || :art, 0))
                        """).setParameter("art", art).getSingleResult();
        boolean bekannteArt = (boolean) em().createNativeQuery(
                        "select exists(select 1 from dokumentart where code = :art)")
                .setParameter("art", art).getSingleResult();
        boolean zielIstAlias = (boolean) em().createNativeQuery("""
                        select exists(select 1 from belegnummer_alias where art = :art and alias = :belegnummer)
                        """).setParameter("art", art).setParameter("belegnummer", belegnummer).getSingleResult();
        boolean aliasIstZiel = (boolean) em().createNativeQuery("""
                        select exists(select 1 from belegnummer_alias where art = :art and belegnummer = :alias)
                        """).setParameter("art", art).setParameter("alias", alias).getSingleResult();
        if (!bekannteArt || alias.equals(belegnummer) || zielIstAlias || aliasIstZiel) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        em().createNativeQuery("""
                        insert into belegnummer_alias (art, alias, belegnummer, erstellt_von, zeit)
                        values (:art, :alias, :belegnummer, :benutzer, clock_timestamp())
                        on conflict (art, alias) do update
                            set belegnummer = excluded.belegnummer, erstellt_von = excluded.erstellt_von,
                                zeit = excluded.zeit
                        """)
                .setParameter("art", art).setParameter("alias", alias).setParameter("belegnummer", belegnummer)
                .setParameter("benutzer", benutzer).executeUpdate();
    }

    @Override
    public void belegnummerAliasEntfernen(String art, String alias) {
        int geloescht = em().createNativeQuery("delete from belegnummer_alias where art = :art and alias = :alias")
                .setParameter("art", art).setParameter("alias", alias).executeUpdate();
        if (geloescht != 1) {
            throw new FachFehler(Fehlercode.NICHT_GEFUNDEN);
        }
    }

    @Override
    public void textSimhashSetzen(UUID id, long hash) {
        em().createNativeQuery("""
                        update dokument set text_simhash = :hash
                        where id = (
                            select id from dokument where id = :id and text_simhash is null
                            for no key update skip locked
                        ) and text_simhash is null
                        """)
                .setParameter("hash", hash).setParameter("id", id).executeUpdate();
    }

    @Override
    public void dubletteAnlegen(UUID dokumentId, UUID kandidatId, DubletteStufe stufe, String regel) {
        em().createNativeQuery("""
                        insert into dublette (id, dokument_id, kandidat_id, stufe, regel)
                        values (:id, :dokument, :kandidat, :stufe, :regel)
                        on conflict (least(dokument_id, kandidat_id), greatest(dokument_id, kandidat_id)) do update
                            set stufe = excluded.stufe, regel = excluded.regel
                            where dublette.status = 'OFFEN'
                        """)
                .setParameter("id", UUID.randomUUID()).setParameter("dokument", dokumentId)
                .setParameter("kandidat", kandidatId).setParameter("stufe", stufe.name())
                .setParameter("regel", regel).executeUpdate();
    }

    @Override
    public boolean sichereDubletteOffen(UUID dokumentId) {
        return ((Number) em().createNativeQuery("""
                        select count(*) from dublette where status = 'OFFEN' and stufe = 'SICHER'
                          and (dokument_id = :id or kandidat_id = :id)
                        """).setParameter("id", dokumentId).getSingleResult()).longValue() > 0;
    }

    @Override
    public boolean pruefungAusstehend(UUID dokumentId, String mandant) {
        return (boolean) em().createNativeQuery("""
                select exists(select 1 from public.auftrag a
                    where a.mandant = :mandant and a.typ = 'DUBLETTEN_PRUEFUNG'
                      and a.nutzlast ->> 'dokumentId' = :id and a.status <> 'FERTIG'
                      and (a.status <> 'FEHLER' or not exists (
                          select 1 from public.auftrag folge
                          where folge.mandant = a.mandant and folge.typ = a.typ
                            and folge.nutzlast ->> 'dokumentId' = :id
                            and folge.nutzlast ->> 'vorgaenger' = cast(a.id as text))))
                """).setParameter("mandant", mandant).setParameter("id", dokumentId.toString()).getSingleResult();
    }

    @Override
    public List<Dublette> offeneFuerDokument(UUID dokumentId) {
        @SuppressWarnings("unchecked")
        List<Object[]> zeilen = em().createNativeQuery("""
                        select id, dokument_id, kandidat_id, stufe, regel, status, entschieden_von, aktion, grund, zeit
                        from dublette where status = 'OFFEN'
                          and (dokument_id = :id or kandidat_id = :id)
                        order by case stufe when 'SICHER' then 1 when 'WAHRSCHEINLICH' then 2 else 3 end, id
                        """)
                .setParameter("id", dokumentId).getResultList();
        return zeilen.stream().map(PanacheDublettenRepository::dublette).toList();
    }

    @Override
    public List<Beziehung> beziehungen(UUID dokumentId) {
        @SuppressWarnings("unchecked")
        List<Object[]> zeilen = em().createNativeQuery("""
                with recursive familie(id) as (
                    select cast(:id as uuid)
                    union
                    select case when b.von_id = f.id then b.zu_id else b.von_id end
                    from dokument_beziehung b join familie f on b.von_id = f.id or b.zu_id = f.id
                    where b.typ in ('FASSUNG', 'UNTERSCHRIEBEN', 'ANHANG')
                )
                select b.von_id, b.zu_id, b.typ
                from dokument_beziehung b join familie f on b.von_id = f.id
                where b.typ in ('FASSUNG', 'UNTERSCHRIEBEN', 'ANHANG')
                order by b.zeit, b.id
                """).setParameter("id", dokumentId).getResultList();
        return zeilen.stream().map(z -> new Beziehung((UUID) z[0], (UUID) z[1], (String) z[2])).toList();
    }

    @Override
    public Optional<Dublette> dublette(UUID id) {
        @SuppressWarnings("unchecked")
        List<Object[]> zeilen = em().createNativeQuery("""
                        select id, dokument_id, kandidat_id, stufe, regel, status, entschieden_von, aktion, grund, zeit
                        from dublette where id = :id
                        """).setParameter("id", id).getResultList();
        return zeilen.stream().findFirst().map(PanacheDublettenRepository::dublette);
    }

    @Override
    public Optional<Dublette> dubletteSperren(UUID id) {
        @SuppressWarnings("unchecked")
        List<Object[]> zeilen = em().createNativeQuery("""
                        select id, dokument_id, kandidat_id, stufe, regel, status, entschieden_von, aktion, grund, zeit
                        from dublette where id = :id for update
                        """).setParameter("id", id).getResultList();
        return zeilen.stream().findFirst().map(PanacheDublettenRepository::dublette);
    }

    @Override
    public void entscheiden(UUID id, DubletteAktion aktion, String benutzer, String grund) {
        int geaendert = em().createNativeQuery("""
                        update dublette set status = 'ENTSCHIEDEN', entschieden_von = :benutzer,
                            aktion = :aktion, grund = :grund, zeit = clock_timestamp()
                        where id = :id and status = 'OFFEN'
                        """)
                .setParameter("benutzer", benutzer).setParameter("aktion", aktion.name())
                .setParameter("grund", grund).setParameter("id", id).executeUpdate();
        if (geaendert != 1) {
            throw new FachFehler(Fehlercode.DUBLETTE_STATUS);
        }
    }

    @Override
    public void verknuepfen(UUID id, DubletteAktion aktion, String benutzer, String grund) {
        Dublette dublette = dublette(id).orElseThrow(() -> new FachFehler(Fehlercode.NICHT_GEFUNDEN));
        if (!"OFFEN".equals(dublette.status())) {
            throw new FachFehler(Fehlercode.DUBLETTE_STATUS);
        }
        UUID haupt = hauptfassungId(dublette.kandidatId());
        UUID neben = dublette.dokumentId();
        UUID quelleHaupt = hauptfassungId(neben);
        if (neben.equals(haupt)) {
            throw new FachFehler(Fehlercode.STATUS_KONFLIKT);
        }
        if (!quelleHaupt.equals(haupt)) {
            em().createNativeQuery("""
                        insert into dokument_beziehung (id, von_id, zu_id, typ, erstellt_von, zeit)
                        values (:id, :von, :zu, :typ, :benutzer, clock_timestamp())
                        """)
                    .setParameter("id", UUID.randomUUID()).setParameter("von", quelleHaupt).setParameter("zu", haupt)
                    .setParameter("typ", beziehungstyp(aktion)).setParameter("benutzer", benutzer).executeUpdate();
            aenderung.hauptfassungSetzen(quelleHaupt, false, benutzer, grund);
        }
        entscheiden(id, aktion, benutzer, grund);
    }

    @Override
    public void verwerfen(UUID id, String benutzer, String grund) {
        Dublette dublette = dublette(id).orElseThrow(() -> new FachFehler(Fehlercode.NICHT_GEFUNDEN));
        if (!"OFFEN".equals(dublette.status())) {
            throw new FachFehler(Fehlercode.DUBLETTE_STATUS);
        }
        em().createNativeQuery("""
                        insert into dokument_beziehung (id, von_id, zu_id, typ, erstellt_von, zeit)
                        values (:id, :von, :zu, 'DUBLETTE_VERWORFEN', :benutzer, clock_timestamp())
                        """)
                .setParameter("id", UUID.randomUUID()).setParameter("von", dublette.dokumentId())
                .setParameter("zu", dublette.kandidatId()).setParameter("benutzer", benutzer).executeUpdate();
        entscheiden(id, DubletteAktion.VERWERFEN, benutzer, grund);
    }

    @Override
    public void hauptsacheWechseln(UUID id, String benutzer, String grund) {
        Dublette dublette = dublette(id).orElseThrow(() -> new FachFehler(Fehlercode.NICHT_GEFUNDEN));
        if (!"OFFEN".equals(dublette.status())) {
            throw new FachFehler(Fehlercode.DUBLETTE_STATUS);
        }
        UUID neu = dublette.dokumentId();
        UUID alt = hauptfassungId(dublette.kandidatId());
        Dokument neuDokument = dokument(neu).orElseThrow(() -> new FachFehler(Fehlercode.NICHT_GEFUNDEN));
        if (neu.equals(alt)) {
            throw new FachFehler(Fehlercode.STATUS_KONFLIKT);
        }
        em().createNativeQuery("""
                        insert into dokument_beziehung (id, von_id, zu_id, typ, erstellt_von, zeit)
                        values (:id, :von, :zu, 'FASSUNG', :benutzer, clock_timestamp())
                        """)
                .setParameter("id", UUID.randomUUID()).setParameter("von", alt).setParameter("zu", neu)
                .setParameter("benutzer", benutzer).executeUpdate();
        for (UUID mitglied : familie(neu)) {
            Dokument dokument = dokument(mitglied).orElseThrow(() -> new FachFehler(Fehlercode.NICHT_GEFUNDEN));
            if (mitglied.equals(neu) || dokument.hauptfassung() != mitglied.equals(neu)) {
                aenderung.hauptfassungSetzen(mitglied, mitglied.equals(neu), benutzer, grund);
            }
        }
        entscheiden(id, DubletteAktion.HAUPTFASSUNG_WECHSELN, benutzer, grund);
    }

    private UUID hauptfassungId(UUID id) {
        List<UUID> hauptfassungen = em().createNativeQuery("""
                        with recursive familie(id) as (
                            select cast(:id as uuid)
                            union
                            select case when b.von_id = f.id then b.zu_id else b.von_id end
                            from dokument_beziehung b join familie f on b.von_id = f.id or b.zu_id = f.id
                            where b.typ in ('FASSUNG', 'UNTERSCHRIEBEN', 'ANHANG')
                        )
                        select d.id from dokument d join familie f on f.id = d.id where d.hauptfassung
                        """, UUID.class).setParameter("id", id).getResultList();
        if (hauptfassungen.size() > 1) {
            throw new IllegalStateException("Mehrere Hauptfassungen in einer Dokumentbeziehung");
        }
        return hauptfassungen.isEmpty() ? id : hauptfassungen.getFirst();
    }

    private List<UUID> familie(UUID id) {
        return em().createNativeQuery("""
                        with recursive familie(id) as (
                            select cast(:id as uuid)
                            union
                            select case when b.von_id = f.id then b.zu_id else b.von_id end
                            from dokument_beziehung b join familie f on b.von_id = f.id or b.zu_id = f.id
                            where b.typ in ('FASSUNG', 'UNTERSCHRIEBEN', 'ANHANG')
                        )
                        select id from familie
                        """, UUID.class).setParameter("id", id).getResultList();
    }

    private static String beziehungstyp(DubletteAktion aktion) {
        return switch (aktion) {
            case FASSUNG -> "FASSUNG";
            case UNTERSCHRIEBEN -> "UNTERSCHRIEBEN";
            case ANHANG -> "ANHANG";
            default -> throw new IllegalArgumentException("Keine Verknüpfungsaktion: " + aktion);
        };
    }

    private static Dokument dokument(Object[] z) {
        return new Dokument((UUID) z[0], (String) z[1], (String) z[2], (UUID) z[3], (LocalDate) z[4],
                (java.math.BigDecimal) z[5], (String) z[6], (String) z[7], (String) z[8],
                z[9] == null ? null : ((Number) z[9]).longValue(), DokumentStatus.valueOf((String) z[10]),
                ((Number) z[11]).intValue(), (Boolean) z[12], qr(z));
    }

    private static DublettenRepository.QrCode qr(Object[] z) {
        if (z[13] == null) {
            return null;
        }
        return new DublettenRepository.QrCode((String) z[13], (String) z[14], (String) z[15],
                z[16] == null ? null : new java.math.BigDecimal((String) z[16]), (String) z[17]);
    }

    private static Dublette dublette(Object[] z) {
        return new Dublette((UUID) z[0], (UUID) z[1], (UUID) z[2], DubletteStufe.valueOf((String) z[3]),
                (String) z[4], (String) z[5], (String) z[6],
                z[7] == null ? null : DubletteAktion.valueOf((String) z[7]), (String) z[8],
                z[9] == null ? null : instant(z[9]));
    }

    private static Instant instant(Object wert) {
        if (wert instanceof OffsetDateTime zeit) {
            return zeit.toInstant();
        }
        if (wert instanceof Timestamp zeit) {
            return zeit.toInstant();
        }
        if (wert instanceof Instant zeit) {
            return zeit;
        }
        throw new IllegalStateException("Unerwarteter Ergebnistyp für Zeitstempel: " + wert.getClass().getName());
    }

    private static EntityManager em() {
        return DokumentEintrag.getEntityManager();
    }
}
