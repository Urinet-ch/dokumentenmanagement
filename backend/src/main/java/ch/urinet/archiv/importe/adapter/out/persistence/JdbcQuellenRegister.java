package ch.urinet.archiv.importe.adapter.out.persistence;

import ch.urinet.archiv.importe.application.quelle.QuellenRegister;
import ch.urinet.archiv.importe.domain.quelle.LaufArt;
import ch.urinet.archiv.importe.domain.quelle.QuellLauf;
import ch.urinet.archiv.importe.domain.quelle.QuellLaufStatus;
import ch.urinet.archiv.importe.domain.quelle.Quelle;
import ch.urinet.archiv.importe.domain.quelle.QuellenStatus;
import ch.urinet.archiv.importe.domain.quelle.QuellenTyp;
import ch.urinet.archiv.importe.domain.quelle.Zaehler;
import ch.urinet.archiv.integration.application.mail.PostfachPort.GmailFortschritt;
import ch.urinet.archiv.integration.application.mail.MailErfassen.GmailAblehnung;
import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.sicherheit.application.SichtregelSql;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.agroal.api.AgroalDataSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.persistence.EntityManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Tabellen {@code quelle} und {@code quelle_lauf} im Schema des aktuellen Mandanten (Spec 09, design.md «Data
 * Models»). Das Geheimnis wird nie gelesen, nur ob es gesetzt ist.
 */
@ApplicationScoped
public class JdbcQuellenRegister implements QuellenRegister {

    private static final Pattern SCHEMA = Pattern.compile("^m_[a-z0-9_]+$");
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final TypeReference<List<String>> MELDUNGEN = new TypeReference<>() { };

    private final Instance<AgroalDataSource> datenquelle;
    private final MandantAufloesung aufloesung;
    private final Instance<EntityManager> entityManager;

    public JdbcQuellenRegister(Instance<AgroalDataSource> datenquelle, MandantAufloesung aufloesung,
                               Instance<EntityManager> entityManager) {
        this.datenquelle = datenquelle;
        this.aufloesung = aufloesung;
        this.entityManager = entityManager;
    }

    @Override
    public List<Quelle> liste() {
        return quellen(quelleAbfrage(schema()) + " order by q.code", List.of());
    }

    @Override
    public Set<UUID> eindeutigSichtbareQuellen(Sichtregel sicht) {
        SichtregelSql.Ausdruck filter = SichtregelSql.dokument(sicht, "d");
        var abfrage = entityManager.get().createNativeQuery("""
                select q.id from quelle q
                where exists (select 1 from quelle_lauf l where l.quelle_id = q.id)
                  and not exists (
                      select 1 from quelle_lauf l
                      where l.quelle_id = q.id
                        and (l.art = 'TROCKEN' or l.status <> 'FERTIG'
                          or l.gefunden <> l.neu or l.neu = 0 or l.dublette_pruefsumme <> 0
                          or l.dublette_fachlich <> 0 or l.uebersprungen <> 0 or l.fehler <> 0
                          or l.meldungen <> cast('[]' as jsonb)
                          or exists (select 1 from gmail_anhang_ablehnung a where a.lauf_id = l.id)
                          or l.neu <> (select count(*) from dokument d where d.quelle_lauf_id = l.id)
                          or exists (select 1 from dokument d where d.quelle_lauf_id = l.id
                              and (d.status <> 'ARCHIVIERT' or not (
                """ + filter.bedingung() + """
                              )))
                        )
                  )
                """, UUID.class);
        filter.parameter().forEach(abfrage::setParameter);
        @SuppressWarnings("unchecked")
        List<UUID> ids = abfrage.getResultList();
        return Set.copyOf(ids);
    }

    @Override
    public Optional<Quelle> finde(String code, boolean sperren) {
        return quellen(quelleAbfrage(schema()) + " where q.code = ?" + (sperren ? " for update of q" : ""),
                List.of(code)).stream().findFirst();
    }

    @Override
    public boolean anlegen(UUID id, String code, String name, QuellenTyp typ, String konfiguration,
                           Optional<String> bemerkung) {
        String sql = "insert into " + schema() + ".quelle (id, code, name, typ, konfiguration, bemerkung, geaendert) "
                + "values (?, ?, ?, ?, ?::jsonb, ?, clock_timestamp()) on conflict (code) do nothing";
        try (Connection verbindung = verbindung(); PreparedStatement befehl = verbindung.prepareStatement(sql)) {
            befehl.setObject(1, id);
            befehl.setString(2, code);
            befehl.setString(3, name);
            befehl.setString(4, typ.name());
            befehl.setString(5, konfiguration);
            befehl.setString(6, bemerkung.orElse(null));
            return befehl.executeUpdate() == 1;
        } catch (SQLException e) {
            throw fehler("Quelle nicht angelegt", e);
        }
    }

    @Override
    public Optional<Quelle> aendern(String code, int version, QuellenStatus status, String bemerkung,
                                    String konfiguration, boolean geheimnisLoeschen) {
        String sql = "update " + schema() + ".quelle set status = coalesce(?, status), "
                + "bemerkung = case when ?::text is null then bemerkung else nullif(?, '') end, "
                + "konfiguration = coalesce(?::jsonb, konfiguration), "
                + "geheimnis = case when ? then null else geheimnis end, version = version + 1, "
                + "geaendert = clock_timestamp() where code = ? and version = ?";
        try (Connection verbindung = verbindung(); PreparedStatement befehl = verbindung.prepareStatement(sql)) {
            befehl.setString(1, status == null ? null : status.name());
            befehl.setString(2, bemerkung);
            befehl.setString(3, bemerkung);
            befehl.setString(4, konfiguration);
            befehl.setBoolean(5, geheimnisLoeschen);
            befehl.setString(6, code);
            befehl.setInt(7, version);
            if (befehl.executeUpdate() != 1) {
                return Optional.empty();
            }
        } catch (SQLException e) {
            throw fehler("Quelle nicht geändert", e);
        }
        return finde(code, false);
    }

    @Override
    public void geheimnisSetzen(String code, byte[] chiffrat) {
        ausfuehren("update " + schema() + ".quelle set geheimnis = ?, version = version + 1, "
                + "geaendert = clock_timestamp() where code = ?", List.of(chiffrat, code));
    }

    @Override
    public Optional<byte[]> geheimnisLaden(String code) {
        String sql = "select geheimnis from " + schema() + ".quelle where code = ?";
        try (Connection verbindung = verbindung(); PreparedStatement befehl = verbindung.prepareStatement(sql)) {
            befehl.setString(1, code);
            try (ResultSet ergebnis = befehl.executeQuery()) {
                if (!ergebnis.next()) {
                    return Optional.empty();
                }
                return Optional.ofNullable(ergebnis.getBytes(1));
            }
        } catch (SQLException e) {
            throw fehler("Geheimnis nicht geladen", e);
        }
    }

    @Override
    public void geheimnisLoeschen(String code) {
        ausfuehren("update " + schema() + ".quelle set geheimnis = null, version = version + 1, "
                + "geaendert = clock_timestamp() where code = ?", List.of(code));
    }

    @Override
    public Optional<GmailFortschritt> gmailFortschritt(String code) {
        String sql = "select f.label, f.uid_validity, f.letzte_uid from " + schema()
                + ".gmail_label_fortschritt f join " + schema()
                + ".quelle q on q.id = f.quelle_id where q.code = ?";
        try (Connection verbindung = verbindung(); PreparedStatement abfrage = verbindung.prepareStatement(sql)) {
            abfrage.setString(1, code);
            try (ResultSet ergebnis = abfrage.executeQuery()) {
                if (!ergebnis.next()) {
                    return Optional.empty();
                }
                return Optional.of(new GmailFortschritt(ergebnis.getString(1), ergebnis.getLong(2),
                        ergebnis.getLong(3)));
            }
        } catch (SQLException e) {
            throw fehler("Gmail-Fortschritt nicht gelesen", e);
        }
    }

    @Override
    public void gmailFortschrittSetzen(String code, GmailFortschritt fortschritt) {
        String schema = schema();
        String sql = "insert into " + schema + ".gmail_label_fortschritt as f "
                + "(quelle_id, label, uid_validity, letzte_uid, geaendert) "
                + "select id, ?, ?, ?, clock_timestamp() from " + schema + ".quelle where code = ? "
                + "on conflict (quelle_id) do update set "
                + "letzte_uid = case when f.label = excluded.label and f.uid_validity = excluded.uid_validity "
                + "then greatest(f.letzte_uid, excluded.letzte_uid) else excluded.letzte_uid end, "
                + "label = excluded.label, uid_validity = excluded.uid_validity, geaendert = clock_timestamp()";
        try (Connection verbindung = verbindung(); PreparedStatement befehl = verbindung.prepareStatement(sql)) {
            befehl.setString(1, fortschritt.label());
            befehl.setLong(2, fortschritt.uidValidity());
            befehl.setLong(3, fortschritt.uid());
            befehl.setString(4, code);
            if (befehl.executeUpdate() != 1) {
                throw new IllegalStateException("Gmail-Quelle nicht gefunden");
            }
        } catch (SQLException e) {
            throw fehler("Gmail-Fortschritt nicht gespeichert", e);
        }
    }

    @Override
    public void gmailFortschrittLoeschen(String code) {
        String s = schema();
        ausfuehren("delete from " + s + ".gmail_label_fortschritt where quelle_id = "
                + "(select id from " + s + ".quelle where code = ?)", List.of(code));
    }

    @Override
    public void gmailAblehnungenEintragen(UUID laufId, String messageId, List<GmailAblehnung> ablehnungen) {
        String sql = "insert into " + schema() + ".gmail_anhang_ablehnung "
                + "(lauf_id, message_id, position, grund) values (?, ?, ?, ?)";
        for (GmailAblehnung ablehnung : ablehnungen) {
            ausfuehren(sql, List.of(laufId, messageId, ablehnung.position(), ablehnung.grund().name()));
        }
    }

    @Override
    public Optional<QuellLauf> laufenderLauf(UUID quelleId) {
        return laeufe(laufAbfrage(schema()) +  " where l.quelle_id = ? and l.status = 'LAEUFT' for update of l",
                List.of(quelleId))
                .stream().findFirst();
    }

    @Override
    public QuellLauf laufAnlegen(UUID quelleId, LaufArt art, Optional<String> benutzer) {
        UUID id = UUID.randomUUID();
        String schema = schema();
        ausfuehren("insert into " + schema + ".quelle_lauf (id, quelle_id, art, status, benutzer, gestartet) "
                + "values (?, ?, ?, 'LAEUFT', ?, clock_timestamp())", List.of(id, quelleId, art.name(),
                benutzer.map(Object.class::cast).orElse(Leer.TEXT)));
        ausfuehren("update " + schema + ".quelle set letzter_lauf = ? where id = ?", List.of(id, quelleId));
        return lauf(id, false).orElseThrow();
    }

    @Override
    public Optional<QuellLauf> lauf(UUID id, boolean sperren) {
        return laeufe(laufAbfrage(schema()) + " where l.id = ?" + (sperren ? " for update of l" : ""), List.of(id))
                .stream().findFirst();
    }

    @Override
    public List<QuellLauf> laeufe(UUID quelleId, int hoechstens) {
        return laeufe(laufAbfrage(schema()) + " where l.quelle_id = ? order by l.gestartet desc, l.id limit ?",
                List.of(quelleId, hoechstens));
    }

    @Override
    public Optional<List<QuellLauf>> sichtbareLaeufe(String code, Sichtregel sicht, int hoechstens) {
        String schema = schema();
        SichtregelSql.Ausdruck filter = SichtregelSql.dokument(sicht, "d", schema);
        List<Object> werte = new ArrayList<>();
        StringBuilder bedingung = new StringBuilder();
        Matcher name = BENANNT.matcher(filter.bedingung());
        while (name.find()) {
            werte.add(Objects.requireNonNull(filter.parameter().get(name.group(1)), name.group(1)));
            name.appendReplacement(bedingung, "?");
        }
        name.appendTail(bedingung);
        werte.add(0, code);
        werte.add(hoechstens);
        String sql = laufAbfrage(schema) + " " + """
                where q.code = ?
                  and exists (select 1 from %1$s.quelle_lauf l where l.quelle_id = q.id)
                  and not exists (
                      select 1 from %1$s.quelle_lauf l
                      where l.quelle_id = q.id
                        and (l.art = 'TROCKEN' or l.status <> 'FERTIG'
                          or l.gefunden <> l.neu or l.neu = 0 or l.dublette_pruefsumme <> 0
                          or l.dublette_fachlich <> 0 or l.uebersprungen <> 0 or l.fehler <> 0
                          or l.meldungen <> cast('[]' as jsonb)
                          or exists (select 1 from %1$s.gmail_anhang_ablehnung a where a.lauf_id = l.id)
                          or l.neu <> (select count(*) from %1$s.dokument d where d.quelle_lauf_id = l.id)
                          or exists (select 1 from %1$s.dokument d where d.quelle_lauf_id = l.id
                              and (d.status <> 'ARCHIVIERT' or not (
                """ .formatted(schema) + bedingung + """
                              )))
                        )
                  )
                order by l.gestartet desc, l.id
                limit ?
                """;
        List<QuellLauf> laeufe = laeufe(sql, werte);
        return laeufe.isEmpty() ? Optional.empty() : Optional.of(laeufe);
    }

    @Override
    public QuellLauf laufBeenden(UUID id, QuellLaufStatus status, Optional<Zaehler> zaehler,
                                 int zusaetzlichUebersprungen, List<String> meldungen) {
        String setzen = zaehler.isPresent()
                ? "gefunden = ?, neu = ?, dublette_pruefsumme = ?, dublette_fachlich = ?, uebersprungen = ?, fehler = ?"
                : "gefunden = gefunden + ?, uebersprungen = uebersprungen + ?";
        List<Object> werte = new ArrayList<>();
        zaehler.ifPresentOrElse(z -> werte.addAll(List.of(z.gefunden(), z.neu(), z.dublettePruefsumme(),
                z.dubletteFachlich(), z.uebersprungen(), z.fehler())), () -> {
                    werte.add(zusaetzlichUebersprungen);
                    werte.add(zusaetzlichUebersprungen);
                });
        werte.add(status.name());
        werte.add(json(meldungen));
        werte.add(id);
        ausfuehren("update " + schema() + ".quelle_lauf set " + setzen + ", status = ?, "
                + "meldungen = meldungen || ?::jsonb, beendet = clock_timestamp() where id = ? and status = 'LAEUFT'",
                werte);
        return lauf(id, false).orElseThrow();
    }

    @Override
    public boolean verbuchen(UUID laufId, int neu, int dublettePruefsumme, int fehler) {
        return ausfuehren("update " + schema() + ".quelle_lauf set gefunden = gefunden + ?, neu = neu + ?, "
                + "dublette_pruefsumme = dublette_pruefsumme + ?, fehler = fehler + ? where id = ? "
                + "and status = 'LAEUFT'",
                List.of(neu + dublettePruefsumme + fehler, neu, dublettePruefsumme, fehler, laufId)) == 1;
    }

    @Override
    public void dokumentZuordnen(UUID dokumentId, UUID laufId, Optional<String> quelle) {
        ausfuehren("update " + schema() + ".dokument set quelle_lauf_id = ?, quelle = coalesce(?, quelle) "
                + "where id = ?", List.of(laufId, quelle.map(Object.class::cast).orElse(Leer.TEXT), dokumentId));
    }

    @Override
    public void dubletteFachlichEntschieden(UUID dokumentId, UUID dubletteId) {
        String schema = schema();
        UUID laufId;
        try (Connection verbindung = verbindung();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select quelle_lauf_id from " + schema + ".dokument where id = ? for update")) {
            abfrage.setObject(1, dokumentId);
            try (ResultSet zeile = abfrage.executeQuery()) {
                if (!zeile.next() || zeile.getObject(1, UUID.class) == null) {
                    return;
                }
                laufId = zeile.getObject(1, UUID.class);
            }
        } catch (SQLException e) {
            throw fehler("Quelllauf des Dublettendokuments nicht gelesen", e);
        }

        ausfuehren("update " + schema + ".quelle_lauf l set dublette_fachlich = dublette_fachlich + 1 "
                        + "where l.id = ? and l.art <> 'TROCKEN' "
                        + "and exists (select 1 from " + schema + ".dublette d where d.id = ? "
                        + "and d.dokument_id = ? and d.status = 'OFFEN') "
                        + "and not exists (select 1 from " + schema + ".dublette vorher "
                        + "where vorher.dokument_id = ? and vorher.id <> ? and vorher.status = 'ENTSCHIEDEN' "
                        + "and vorher.aktion <> 'KEIN_DUPLIKAT')",
                List.of(laufId, dubletteId, dokumentId, dokumentId, dubletteId));
    }

    @Override
    public Set<String> vorhandenePruefsummen(Collection<String> sha256, Optional<Sichtregel> sicht,
                                              boolean stapelEinsehbar) {
        // dasselbe Prädikat wie Suche und Listen (SichtregelSql), benannte Parameter als Platzhalter der Reihe nach
        String schema = schema();
        SichtregelSql.Ausdruck filter = sicht.map(r -> SichtregelSql.dokument(r, "d", schema))
                .orElseGet(() -> new SichtregelSql.Ausdruck("1 = 1", Map.of()));
        List<Object> werte = new ArrayList<>();
        Matcher name = BENANNT.matcher(filter.bedingung());
        StringBuilder bedingung = new StringBuilder();
        while (name.find()) {
            werte.add(Objects.requireNonNull(filter.parameter().get(name.group(1)), name.group(1)));
            name.appendReplacement(bedingung, "?");
        }
        name.appendTail(bedingung);
        String sql = "select distinct f.sha256 from " + schema + ".dokument_datei f join " + schema
                + ".dokument d on d.id = f.dokument_id where f.rolle = 'ORIGINAL' and f.status <> 'VERWORFEN' "
                + "and d.status <> 'VERWORFEN' and f.sha256 = any (?) and " + bedingung;
        if (stapelEinsehbar) {
            sql += " union select s.sha256 from " + schema
                    + ".stapel s where s.status <> 'VERWORFEN' and s.sha256 = any (?)";
        }
        Set<String> vorhanden = new HashSet<>();
        try (Connection verbindung = verbindung(); PreparedStatement abfrage = verbindung.prepareStatement(sql)) {
            abfrage.setArray(1, verbindung.createArrayOf("text", sha256.toArray()));
            for (int i = 0; i < werte.size(); i++) {
                abfrage.setObject(i + 2, werte.get(i));
            }
            if (stapelEinsehbar) {
                abfrage.setArray(werte.size() + 2, verbindung.createArrayOf("text", sha256.toArray()));
            }
            try (ResultSet zeile = abfrage.executeQuery()) {
                while (zeile.next()) {
                    vorhanden.add(zeile.getString(1));
                }
            }
        } catch (SQLException e) {
            throw fehler("Prüfsummen nicht gelesen", e);
        }
        return vorhanden;
    }

    /** Benannter Parameter im Prädikat von {@link SichtregelSql} (kein Cast {@code ::}). */
    private static final Pattern BENANNT = Pattern.compile("(?<!:):([a-zA-Z][a-zA-Z0-9_]*)");

    /** Platzhalter für einen SQL-Wert {@code null} vom Typ Text in einer Werteliste. */
    private enum Leer { TEXT }

    private static String quelleAbfrage(String schema) {
        return "select q.id, q.code, q.name, q.typ, q.konfiguration::text, q.status, q.bemerkung, "
                + "q.geheimnis is not null, q.version, q.geaendert, " + laufSpalten(schema)
                + " from " + schema + ".quelle q left join " + schema + ".quelle_lauf l on l.id = q.letzter_lauf";
    }

    private static String laufAbfrage(String schema) {
        return "select " + laufSpalten(schema) + " from " + schema + ".quelle_lauf l join " + schema
                + ".quelle q on q.id = l.quelle_id";
    }

    private static String laufSpalten(String schema) {
        return "l.id, l.quelle_id, q.code, l.art, l.status, l.gefunden, l.neu, "
                + "l.dublette_pruefsumme, l.dublette_fachlich, l.uebersprungen, l.fehler, "
                + "(l.meldungen || coalesce((select jsonb_agg('Gmail: ' || a.anzahl || "
                + "' abgelehnt, Grund ' || a.grund || '. Bitte die Nachricht im Gmail-Label prüfen.' "
                + "order by a.grund) from "
                + "(select grund, count(*) as anzahl from " + schema
                + ".gmail_anhang_ablehnung where lauf_id = l.id group by grund) a), '[]'::jsonb))::text, "
                + "l.benutzer, l.gestartet, l.beendet";
    }

    private List<Quelle> quellen(String sql, List<Object> werte) {
        List<Quelle> quellen = new ArrayList<>();
        try (Connection verbindung = verbindung(); PreparedStatement abfrage = verbindung.prepareStatement(sql)) {
            setzen(abfrage, werte);
            try (ResultSet z = abfrage.executeQuery()) {
                while (z.next()) {
                    Optional<QuellLauf> letzter = z.getObject(11) == null ? Optional.empty() : Optional.of(lauf(z, 11));
                    Timestamp geaendert = z.getTimestamp(10);
                    quellen.add(new Quelle(z.getObject(1, UUID.class), z.getString(2), z.getString(3),
                            QuellenTyp.valueOf(z.getString(4)), z.getString(5), QuellenStatus.valueOf(z.getString(6)),
                            Optional.ofNullable(z.getString(7)), z.getBoolean(8), letzter, z.getInt(9),
                            Optional.ofNullable(geaendert).map(Timestamp::toInstant)));
                }
            }
        } catch (SQLException e) {
            throw fehler("Quellen nicht gelesen", e);
        }
        return quellen;
    }

    private List<QuellLauf> laeufe(String sql, List<Object> werte) {
        List<QuellLauf> laeufe = new ArrayList<>();
        try (Connection verbindung = verbindung(); PreparedStatement abfrage = verbindung.prepareStatement(sql)) {
            setzen(abfrage, werte);
            try (ResultSet z = abfrage.executeQuery()) {
                while (z.next()) {
                    laeufe.add(lauf(z, 1));
                }
            }
        } catch (SQLException e) {
            throw fehler("Quellläufe nicht gelesen", e);
        }
        return laeufe;
    }

    private static QuellLauf lauf(ResultSet z, int ab) throws SQLException {
        Timestamp beendet = z.getTimestamp(ab + 14);
        return new QuellLauf(z.getObject(ab, UUID.class), z.getObject(ab + 1, UUID.class), z.getString(ab + 2),
                LaufArt.valueOf(z.getString(ab + 3)), QuellLaufStatus.valueOf(z.getString(ab + 4)),
                new Zaehler(z.getInt(ab + 5), z.getInt(ab + 6), z.getInt(ab + 7), z.getInt(ab + 8), z.getInt(ab + 9),
                        z.getInt(ab + 10)), meldungen(z.getString(ab + 11)), Optional.ofNullable(z.getString(ab + 12)),
                z.getTimestamp(ab + 13).toInstant(), Optional.ofNullable(beendet).map(Timestamp::toInstant));
    }

    private int ausfuehren(String sql, List<Object> werte) {
        try (Connection verbindung = verbindung(); PreparedStatement befehl = verbindung.prepareStatement(sql)) {
            setzen(befehl, werte);
            return befehl.executeUpdate();
        } catch (SQLException e) {
            throw fehler("Quellenregister nicht geschrieben", e);
        }
    }

    private static void setzen(PreparedStatement befehl, List<Object> werte) throws SQLException {
        for (int i = 0; i < werte.size(); i++) {
            Object wert = werte.get(i);
            if (wert == Leer.TEXT) {
                befehl.setNull(i + 1, Types.VARCHAR);
            } else if (wert instanceof byte[] bytes) {
                befehl.setBytes(i + 1, bytes);
            } else {
                befehl.setObject(i + 1, wert);
            }
        }
    }

    private static List<String> meldungen(String json) {
        try {
            return json == null ? List.of() : JSON.readValue(json, MELDUNGEN);
        } catch (JsonProcessingException e) {
            return List.of();
        }
    }

    private static String json(List<String> meldungen) {
        try {
            return JSON.writeValueAsString(meldungen);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Meldungen nicht als JSON", e);
        }
    }

    private Connection verbindung() throws SQLException {
        return datenquelle.get().getConnection();
    }

    private String schema() {
        if (!QuarkusTransaction.isActive()) {
            throw new IllegalStateException("Quellenregister nur in einer Transaktion");
        }
        String schema = aufloesung.schema();
        if (!SCHEMA.matcher(schema).matches()) {
            throw new IllegalStateException("Quellenregister ohne Mandanten-Schema");
        }
        return schema;
    }

    private static IllegalStateException fehler(String meldung, SQLException e) {
        return new IllegalStateException(meldung + " (SQLState " + e.getSQLState() + ")", e);
    }
}
