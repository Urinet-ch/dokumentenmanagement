package ch.urinet.archiv.ki.adapter.out.persistence;

import ch.urinet.archiv.dokument.application.DokumentVerarbeitungPort;
import ch.urinet.archiv.dokument.domain.DokumentStatus;
import ch.urinet.archiv.ki.application.SteuerNachlaufPort;
import ch.urinet.archiv.ki.domain.SteuerVorschlag;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.Auftrag;
import ch.urinet.archiv.verarbeitung.application.SteuerKiNachlaufHandler;
import ch.urinet.archiv.verarbeitung.domain.AuftragFehler;
import io.agroal.api.AgroalDataSource;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Liest ausdrücklich gewählte archivierte Belege im aktuellen Mandantenschema, einschliesslich Bestandsimporten. */
@ApplicationScoped
public class PanacheSteuerNachlaufPort implements SteuerNachlaufPort {

    private final DokumentVerarbeitungPort dokumente;
    private final Instance<AgroalDataSource> datenquelle;
    private final Instance<EntityManager> entityManager;
    private final ObjectMapper json;

    @Inject
    public PanacheSteuerNachlaufPort(DokumentVerarbeitungPort dokumente, Instance<AgroalDataSource> datenquelle,
                                     Instance<EntityManager> entityManager, ObjectMapper json) {
        this.dokumente = dokumente;
        this.datenquelle = datenquelle;
        this.entityManager = entityManager;
        this.json = json;
    }

    PanacheSteuerNachlaufPort(DokumentVerarbeitungPort dokumente) {
        this(dokumente, null, null, null);
    }

    @Override
    @Transactional(Transactional.TxType.MANDATORY)
    public void unvollstaendigeSpeichern(Auftrag auftrag, UUID dokumentId, List<SteuerVorschlag> vorschlaege) {
        var em = entityManager.get();
        if (em.createNativeQuery("select id from dokument where id = :id and status = 'ARCHIVIERT' for update")
                .setParameter("id", dokumentId).getResultList().isEmpty()) {
            throw new IllegalStateException("Nachlaufdokument nicht mehr archiviert");
        }
        if (vorschlaege.isEmpty()) {
            return;
        }
        try {
            em.createNativeQuery("""
                    insert into steuer_nachlauf_vorschlag (auftrag_id, dokument_id, vorschlaege)
                    values (:auftrag, :dokument, cast(:vorschlaege as jsonb))
                    """)
                    .setParameter("auftrag", auftrag.id())
                    .setParameter("dokument", dokumentId)
                    .setParameter("vorschlaege", json.writeValueAsString(vorschlaege))
                    .executeUpdate();
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Nachlaufvorschläge nicht serialisierbar", e);
        }
    }

    @Override
    public List<UnvollstaendigesErgebnis> unvollstaendigeLaden(UUID dokumentId) {
        @SuppressWarnings("unchecked")
        List<Object[]> zeilen = entityManager.get().createNativeQuery("""
                select auftrag_id, cast(vorschlaege as text) from steuer_nachlauf_vorschlag
                where dokument_id = :dokument order by erstellt_am, auftrag_id
                """).setParameter("dokument", dokumentId).getResultList();
        @SuppressWarnings("unchecked")
        List<Object[]> korrekturen = entityManager.get().createNativeQuery("""
                select auftrag_id, position, markierung_id from steuer_nachlauf_korrektur
                where dokument_id = :dokument
                """).setParameter("dokument", dokumentId).getResultList();
        Map<Long, Map<Integer, UUID>> zuordnung = new java.util.HashMap<>();
        for (Object[] korrektur : korrekturen) {
            long auftragId = ((Number) korrektur[0]).longValue();
            int position = ((Number) korrektur[1]).intValue();
            zuordnung.computeIfAbsent(auftragId, ignored -> new java.util.HashMap<>())
                    .put(position, (UUID) korrektur[2]);
        }
        return zeilen.stream().map(zeile -> {
            try {
                List<SteuerVorschlag> vorschlaege = json.readValue((String) zeile[1], new TypeReference<>() { });
                long auftragId = ((Number) zeile[0]).longValue();
                var markierungen = zuordnung.getOrDefault(auftragId, Map.of());
                List<VorschlagStand> staende = java.util.stream.IntStream.range(0, vorschlaege.size())
                        .mapToObj(position -> new VorschlagStand(position, vorschlaege.get(position),
                                markierungen.get(position)))
                        .toList();
                return new UnvollstaendigesErgebnis(auftragId, staende);
            } catch (JsonProcessingException e) {
                throw new IllegalStateException("Nachlaufvorschläge nicht lesbar", e);
            }
        }).toList();
    }

    @Override
    @Transactional(Transactional.TxType.MANDATORY)
    public VorschlagZustand vorschlagVerriegeln(long auftragId, UUID dokumentId, int position) {
        if (position < 0 || entityManager.get().createNativeQuery("""
                select v.auftrag_id from steuer_nachlauf_vorschlag v
                join dokument d on d.id = v.dokument_id
                where v.auftrag_id = :auftrag and v.dokument_id = :dokument
                  and d.status = 'ARCHIVIERT' and jsonb_array_length(v.vorschlaege) > :position
                for update of d
                """).setParameter("auftrag", auftragId).setParameter("dokument", dokumentId)
                .setParameter("position", position).getResultList().isEmpty()) {
            return VorschlagZustand.FEHLT;
        }
        return entityManager.get().createNativeQuery("""
                select 1 from steuer_nachlauf_korrektur
                where auftrag_id = :auftrag and dokument_id = :dokument and position = :position
                """).setParameter("auftrag", auftragId).setParameter("dokument", dokumentId)
                .setParameter("position", position).getResultList().isEmpty()
                ? VorschlagZustand.OFFEN : VorschlagZustand.BEARBEITET;
    }

    @Override
    @Transactional(Transactional.TxType.MANDATORY)
    public void korrekturSpeichern(long auftragId, UUID dokumentId, int position, UUID markierungId) {
        entityManager.get().createNativeQuery("""
                insert into steuer_nachlauf_korrektur (auftrag_id, dokument_id, position, markierung_id)
                values (:auftrag, :dokument, :position, :markierung)
                """).setParameter("auftrag", auftragId).setParameter("dokument", dokumentId)
                .setParameter("position", position).setParameter("markierung", markierungId).executeUpdate();
    }

    @Override
    @Transactional
    public List<ArchivierterBeleg> archivierteDokumenteLaden(Set<UUID> ids) {
        return ids.stream()
                .map(dokumente::kiStandLaden)
                .flatMap(java.util.Optional::stream)
                .filter(stand -> stand.status() == DokumentStatus.ARCHIVIERT)
                .map(stand -> new ArchivierterBeleg(stand.id(), stand.volltext(),
                        stand.eingang().atZone(java.time.ZoneId.of("Europe/Zurich")).toLocalDate()))
                .toList();
    }

    @Override
    public void fortschrittSichern(Auftrag auftrag, long maske) {
        String sql = """
                update public.auftrag
                set nutzlast = jsonb_set(coalesce(nutzlast, '{}'::jsonb), '{fertigMaske}', to_jsonb(?::bigint), true)
                where id = ? and mandant = ? and typ = ? and status = 'LAEUFT' and versuche = ?
                """;
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement update = verbindung.prepareStatement(sql)) {
            update.setLong(1, maske);
            update.setLong(2, auftrag.id());
            update.setString(3, auftrag.mandant().wert());
            update.setString(4, SteuerKiNachlaufHandler.TYP.wert());
            update.setInt(5, auftrag.versuche());
            if (update.executeUpdate() != 1) {
                throw new IllegalStateException("Nachlauf-Fortschritt nicht gespeichert");
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Nachlauf-Fortschritt nicht gespeichert (SQLState " + e.getSQLState() + ")");
        }
    }

    @Override
    public Optional<Fortschritt> fortschritt(long auftragId, MandantCode mandant) {
        if (auftragId < 1) {
            return Optional.empty();
        }
        String sql = """
                select status, fehler, coalesce((nutzlast ->> 'fertigMaske')::bigint, 0) as maske,
                       (select count(*) from generate_series(1, 19) as nummer(nr)
                        where jsonb_exists(nutzlast, 'dokument' || nr::text)) as gesamt
                from public.auftrag where id = ? and mandant = ? and typ = ?
                """;
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(sql)) {
            abfrage.setLong(1, auftragId);
            abfrage.setString(2, mandant.wert());
            abfrage.setString(3, SteuerKiNachlaufHandler.TYP.wert());
            try (ResultSet zeile = abfrage.executeQuery()) {
                if (!zeile.next()) {
                    return Optional.empty();
                }
                long maske = zeile.getLong("maske");
                int gesamt = zeile.getInt("gesamt");
                int erledigt = Long.bitCount(maske & ((1L << gesamt) - 1));
                String art = AuftragFehler.lesen(zeile.getString("fehler"))
                        .map(AuftragFehler::art).orElse("");
                boolean budget = art.equals("budget_erschoepft");
                String status = budget ? "BUDGET_ERSCHOEPFT"
                        : art.equals("steuer_deaktiviert") ? "DEAKTIVIERT" : zeile.getString("status");
                return Optional.of(new Fortschritt(status, erledigt, gesamt,
                        budget && zeile.getString("status").equals("FEHLER")));
            }
        } catch (SQLException | IllegalArgumentException e) {
            throw new IllegalStateException("Nachlauf-Fortschritt nicht lesbar", e);
        }
    }

    @Override
    public boolean wiederaufnehmen(long auftragId, MandantCode mandant) {
        if (auftragId < 1) {
            return false;
        }
        String sql = """
                update public.auftrag
                set status = 'OFFEN', versuche = versuche + 1, fehler = null, nicht_vor = null,
                    gestartet = null, lebenszeichen = null, beendet = null, nachbearbeitet = null,
                    nachbearbeitung_versuche = 0, nachbearbeitung_nicht_vor = null
                where id = ? and mandant = ? and typ = ? and status = 'FEHLER'
                  and fehler like 'budget_erschoepft fehler-id=%'
                """;
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement update = verbindung.prepareStatement(sql)) {
            update.setLong(1, auftragId);
            update.setString(2, mandant.wert());
            update.setString(3, SteuerKiNachlaufHandler.TYP.wert());
            return update.executeUpdate() == 1;
        } catch (SQLException e) {
            throw new IllegalStateException("Steuer-Nachlauf nicht fortgesetzt (SQLState " + e.getSQLState() + ")");
        }
    }
}
