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
import java.util.List;
import java.util.Map;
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
        EntityManager em = entityManager.get();
        @SuppressWarnings("unchecked")
        List<Object[]> kopf = em.createNativeQuery("select " + STAPEL_FELDER + ", meldungen from stapel where id = :id")
                .setParameter("id", id).getResultList();
        if (kopf.isEmpty()) {
            return Optional.empty();
        }
        Object[] zeile = kopf.getFirst();
        Zusammenfassung zusammenfassung = zusammenfassung(zeile);
        @SuppressWarnings("unchecked")
        List<Object[]> seitenZeilen = em.createNativeQuery("""
                select nr, typ, knapp_leer, dokument_id, seite_im_dokument
                from stapel_seite where stapel_id = :id order by nr
                """).setParameter("id", id).getResultList();
        List<Seite> seiten = new ArrayList<>(seitenZeilen.size());
        for (Object[] seite : seitenZeilen) {
            seiten.add(new Seite(((Number) seite[0]).intValue(), (String) seite[1], (Boolean) seite[2],
                    (UUID) seite[3], seite[4] == null ? null : ((Number) seite[4]).intValue()));
        }
        @SuppressWarnings("unchecked")
        List<Object[]> dokumentZeilen = em.createNativeQuery("""
                select id, stapel_von, stapel_bis from dokument
                where stapel_id = :id order by stapel_von, id
                """).setParameter("id", id).getResultList();
        List<Dokument> dokumente = dokumentZeilen.stream()
                .map(dokument -> new Dokument((UUID) dokument[0], ((Number) dokument[1]).intValue(),
                        ((Number) dokument[2]).intValue()))
                .toList();
        return Optional.of(new Protokoll(zusammenfassung, seiten, dokumente, meldungen(zeile[13])));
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
