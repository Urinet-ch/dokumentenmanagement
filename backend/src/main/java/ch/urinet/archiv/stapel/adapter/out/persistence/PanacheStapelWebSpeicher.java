package ch.urinet.archiv.stapel.adapter.out.persistence;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.stapel.application.StapelWebSpeicher;
import ch.urinet.archiv.verarbeitung.application.AuftragService;
import ch.urinet.archiv.verarbeitung.application.StapelAuftragstypen;
import ch.urinet.archiv.verarbeitung.domain.Nutzlast;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** Persistenzadapter für die Stapel-Web-App; alle Abfragen laufen im aktuellen Mandantenschema. */
@ApplicationScoped
public class PanacheStapelWebSpeicher implements StapelWebSpeicher {

    private static final String STAPEL_FELDER = """
            id, profil, status, empfangen, sha256, groesse, seiten, inhalt, trenn, ordner, leer, dokumente, bilanz_ok
            """;

    private final Instance<EntityManager> entityManager;
    private final AuftragService auftraege;
    private final ObjectMapper json;

    public PanacheStapelWebSpeicher(Instance<EntityManager> entityManager, AuftragService auftraege,
                                    ObjectMapper json) {
        this.entityManager = entityManager;
        this.auftraege = auftraege;
        this.json = json;
    }

    @Override
    @Transactional
    public List<Zusammenfassung> listen(Optional<String> status) {
        EntityManager em = entityManager.get();
        String abfrage = "select " + STAPEL_FELDER + " from stapel"
                + status.map(ignored -> " where status = :status").orElse("")
                + " order by empfangen desc, id";
        var query = em.createNativeQuery(abfrage);
        status.ifPresent(wert -> query.setParameter("status", wert));
        @SuppressWarnings("unchecked")
        List<Object[]> zeilen = query.getResultList();
        return zeilen.stream().map(PanacheStapelWebSpeicher::zusammenfassung).toList();
    }

    @Override
    @Transactional
    public Optional<Protokoll> lesen(UUID id) {
        return lesenAlle(List.of(id)).stream().findFirst();
    }

    @Override
    @Transactional
    public List<Protokoll> lesenAlle(Collection<UUID> ids) {
        List<UUID> stapelIds = ids.stream().distinct().toList();
        if (stapelIds.isEmpty()) {
            return List.of();
        }
        EntityManager em = entityManager.get();
        @SuppressWarnings("unchecked")
        List<Object[]> kopfZeilen = em.createNativeQuery(
                        "select " + STAPEL_FELDER + ", meldungen from stapel where id = any(:ids)")
                .setParameter("ids", stapelIds.toArray(UUID[]::new)).getResultList();
        Map<UUID, Object[]> koepfe = new HashMap<>();
        Map<UUID, List<Seite>> seiten = new HashMap<>();
        Map<UUID, List<Dokument>> dokumente = new HashMap<>();
        for (Object[] kopf : kopfZeilen) {
            UUID stapelId = (UUID) kopf[0];
            koepfe.put(stapelId, kopf);
            seiten.put(stapelId, new ArrayList<>());
            dokumente.put(stapelId, new ArrayList<>());
        }
        @SuppressWarnings("unchecked")
        List<Object[]> seitenZeilen = em.createNativeQuery("""
                select stapel_id, nr, typ, knapp_leer, dokument_id, seite_im_dokument
                from stapel_seite where stapel_id = any(:ids) order by stapel_id, nr
                """).setParameter("ids", stapelIds.toArray(UUID[]::new)).getResultList();
        for (Object[] seite : seitenZeilen) {
            List<Seite> stapelSeiten = seiten.get((UUID) seite[0]);
            if (stapelSeiten != null) {
                stapelSeiten.add(new Seite(((Number) seite[1]).intValue(), (String) seite[2],
                        (Boolean) seite[3], (UUID) seite[4],
                        seite[5] == null ? null : ((Number) seite[5]).intValue()));
            }
        }
        @SuppressWarnings("unchecked")
        List<Object[]> dokumentZeilen = em.createNativeQuery("""
                select stapel_id, id, stapel_von, stapel_bis from dokument
                where stapel_id = any(:ids) order by stapel_id, stapel_von, id
                """).setParameter("ids", stapelIds.toArray(UUID[]::new)).getResultList();
        for (Object[] dokument : dokumentZeilen) {
            List<Dokument> stapelDokumente = dokumente.get((UUID) dokument[0]);
            if (stapelDokumente != null) {
                stapelDokumente.add(new Dokument((UUID) dokument[1], ((Number) dokument[2]).intValue(),
                        ((Number) dokument[3]).intValue()));
            }
        }
        return stapelIds.stream()
                .map(koepfe::get)
                .filter(Objects::nonNull)
                .map(kopf -> {
                    UUID stapelId = (UUID) kopf[0];
                    return new Protokoll(zusammenfassung(kopf), seiten.get(stapelId), dokumente.get(stapelId),
                            meldungen(kopf[13]));
                })
                .toList();
    }

    @Override
    @Transactional
    public void aktion(UUID id, AuftragAktion aktion) {
        EntityManager em = entityManager.get();
        @SuppressWarnings("unchecked")
        List<String> statuses = em.createNativeQuery("select status from stapel where id = :id for update")
                .setParameter("id", id).getResultList();
        if (statuses.isEmpty()) {
            throw new FachFehler(Fehlercode.NICHT_GEFUNDEN);
        }
        if (!"ANGEHALTEN".equals(statuses.getFirst())) {
            throw new FachFehler(Fehlercode.STAPEL_STATUS);
        }
        // Der Typ-Lock serialisiert die Prüfung mit dem Einreihen; auch bereits geholte Stapelaufträge zählen.
        auftraege.offen(StapelAuftragstypen.TRENNEN, Optional.empty(), true);
        if (auftraege.offenOderLaufendMit(StapelAuftragstypen.TRENNEN, "stapelId", id)) {
            throw new FachFehler(Fehlercode.STAPEL_STATUS);
        }
        Map<String, Object> nutzlast = switch (aktion) {
            case NEU_ANALYSIEREN -> Map.of("stapelId", id, "neuAnalysieren", true);
            case ALS_EIN_DOKUMENT -> Map.of("stapelId", id, "alsEinDokument", true);
        };
        auftraege.einreihen(StapelAuftragstypen.TRENNEN, new Nutzlast(nutzlast));
    }

    private List<Meldung> meldungen(Object jsonWert) {
        try {
            JsonNode werte = json.readTree(String.valueOf(jsonWert));
            if (!werte.isArray()) {
                throw new IllegalStateException("Stapelprotokoll ist kein Array");
            }
            List<Meldung> meldungen = new ArrayList<>(werte.size());
            for (JsonNode wert : werte) {
                String code = wert.path("code").asText(null);
                Integer seite = wert.hasNonNull("seite") ? wert.path("seite").intValue() : null;
                if (code == null) {
                    throw new IllegalStateException("Stapelprotokoll enthält keine Meldungskennung");
                }
                meldungen.add(new Meldung(code, seite));
            }
            return List.copyOf(meldungen);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Stapelprotokoll ist ungültig", e);
        }
    }

    private static Zusammenfassung zusammenfassung(Object[] zeile) {
        return new Zusammenfassung((UUID) zeile[0], (String) zeile[1], (String) zeile[2],
                zeitpunkt(zeile[3]), (String) zeile[4], ((Number) zeile[5]).longValue(),
                integer(zeile[6]), integer(zeile[7]), integer(zeile[8]), integer(zeile[9]), integer(zeile[10]),
                integer(zeile[11]), (Boolean) zeile[12]);
    }

    private static Instant zeitpunkt(Object wert) {
        return switch (wert) {
            case Instant instant -> instant;
            case OffsetDateTime offset -> offset.toInstant();
            case Timestamp timestamp -> timestamp.toInstant();
            default -> throw new IllegalStateException("Unerwarteter Typ für einen Zeitpunkt: "
                    + wert.getClass().getName());
        };
    }

    private static Integer integer(Object wert) {
        return wert == null ? null : ((Number) wert).intValue();
    }
}
