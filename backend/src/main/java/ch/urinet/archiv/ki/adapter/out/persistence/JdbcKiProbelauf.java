package ch.urinet.archiv.ki.adapter.out.persistence;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.ki.application.KiProbelaufPort;
import ch.urinet.archiv.ki.domain.KiProbelauf;
import ch.urinet.archiv.ki.domain.KiProbelauf.Auswertung;
import ch.urinet.archiv.ki.domain.KiProbelauf.Bewertung;
import ch.urinet.archiv.ki.domain.KiProbelauf.Bereinigung;
import ch.urinet.archiv.ki.domain.KiProbelauf.FeldAuswertung;
import ch.urinet.archiv.ki.domain.KiProbelauf.Status;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.domain.MandantCode;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.agroal.api.AgroalDataSource;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.transaction.Transactional;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** SQL-Adapter für Laufgrenzen, idempotente Reservierungen und Feldbewertungen im Mandantenschema. */
@ApplicationScoped
public class JdbcKiProbelauf implements KiProbelaufPort {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final List<String> TECHNISCHE_FELDER = List.of(
            "herkunft", "vorschlagHerkunft", "qr", "qrCode", "partnerUid", "partnerIban", "partnerEmail",
            "bittePruefen",
            "steuerVorschlaege", "probe", "probeLauf");

    private final Instance<AgroalDataSource> datenquelle;
    private final MandantKontext kontext;

    public JdbcKiProbelauf(Instance<AgroalDataSource> datenquelle, MandantKontext kontext) {
        this.datenquelle = datenquelle;
        this.kontext = kontext;
    }

    @Override
    @Transactional
    public UUID starten(int maxDokumente, Instant ablauf, int konfigurationVersion, String wer,
                        Map<String, Set<String>> felderJeArt) {
        String schema = schema();
        String sql = "insert into " + schema + ".ki_probelauf (status, max_dokumente, ablauf_zeitpunkt, "
                + "konfiguration_version, gestartet_von, gestartet_am) values ('OFFEN', ?, ?, ?, ?, clock_timestamp()) returning id";
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement einfuegen = verbindung.prepareStatement(sql)) {
            sperreStartUndBereinigung(verbindung, schema);
            abschliessen(verbindung, schema, "ABGELAUFEN",
                    "status in ('OFFEN', 'GRENZE_ERREICHT') and ablauf_zeitpunkt <= now()");
            abschliessen(verbindung, schema, "ABGESCHLOSSEN",
                    "status = 'GRENZE_ERREICHT' and ablauf_zeitpunkt > now()");
            einfuegen.setInt(1, maxDokumente);
            einfuegen.setObject(2, OffsetDateTime.ofInstant(ablauf, ZoneOffset.UTC));
            einfuegen.setInt(3, konfigurationVersion);
            einfuegen.setString(4, wer);
            try (ResultSet zeile = einfuegen.executeQuery()) {
                if (!zeile.next()) {
                    throw new IllegalStateException("Probelauf nicht angelegt");
                }
                UUID id = zeile.getObject(1, UUID.class);
                try (PreparedStatement feldEinfuegen = verbindung.prepareStatement("insert into " + schema
                        + ".ki_probelauf_feld (lauf_id, art, feld) values (?, ?, ?)")) {
                    for (Map.Entry<String, Set<String>> art : felderJeArt.entrySet()) {
                        for (String feld : art.getValue()) {
                            feldEinfuegen.setObject(1, id);
                            feldEinfuegen.setString(2, art.getKey());
                            feldEinfuegen.setString(3, feld);
                            feldEinfuegen.addBatch();
                        }
                    }
                    feldEinfuegen.executeBatch();
                }
                ereignis(verbindung, schema, id, "GESTARTET", wer);
                return id;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Probelauf nicht angelegt", e);
        }
    }

    @Override
    @Transactional
    public boolean beenden(UUID laufId, String wer) {
        String schema = schema();
        String sql = "update " + schema + ".ki_probelauf set status = 'ABGEBROCHEN', beendet_am = now() "
                + "where id = ? and status in ('OFFEN', 'GRENZE_ERREICHT')";
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement aendern = verbindung.prepareStatement(sql)) {
            aendern.setObject(1, laufId);
            if (aendern.executeUpdate() == 0) {
                return false;
            }
            ereignis(verbindung, schema, laufId, "ABGEBROCHEN", wer);
            return true;
        } catch (SQLException e) {
            throw new IllegalStateException("Probelauf nicht beendet", e);
        }
    }

    @Override
    @Transactional
    public Optional<UUID> reservieren(UUID dokumentId, int konfigurationVersion) {
        String schema = schema();
        String wiederholungSql = "select l.id, l.status, l.ablauf_zeitpunkt, l.konfiguration_version from "
                + schema + ".ki_probelauf l join " + schema
                + ".ki_probelauf_dokument d on d.lauf_id = l.id where d.dokument_id = ? "
                + "and l.status in ('OFFEN', 'GRENZE_ERREICHT') order by l.gestartet_am desc limit 1 for update of l";
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement wiederholung = verbindung.prepareStatement(wiederholungSql)) {
            wiederholung.setObject(1, dokumentId);
            try (ResultSet lauf = wiederholung.executeQuery()) {
                if (lauf.next()) {
                    UUID laufId = lauf.getObject(1, UUID.class);
                    Instant ablauf = lauf.getObject(3, java.time.OffsetDateTime.class).toInstant();
                    if (lauf.getInt(4) == konfigurationVersion && ablauf.isAfter(Instant.now())) {
                        return Optional.of(laufId);
                    }
                    if (!ablauf.isAfter(Instant.now())) {
                        schliessen(verbindung, schema, laufId, "ABGELAUFEN");
                    }
                    return Optional.empty();
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Probedokument nicht reserviert", e);
        }
        String laufSql = "select id, max_dokumente, status, ablauf_zeitpunkt, konfiguration_version "
                + "from " + schema + ".ki_probelauf where status = 'OFFEN' for update";
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement laufAbfrage = verbindung.prepareStatement(laufSql);
             ResultSet lauf = laufAbfrage.executeQuery()) {
            if (!lauf.next()) {
                return Optional.empty();
            }
            UUID laufId = lauf.getObject(1, UUID.class);
            int max = lauf.getInt(2);
            Instant ablauf = lauf.getObject(4, java.time.OffsetDateTime.class).toInstant();
            if (!lauf.getString(3).equals("OFFEN") || lauf.getInt(5) != konfigurationVersion
                    || !ablauf.isAfter(Instant.now())) {
                if (!ablauf.isAfter(Instant.now())) {
                    schliessen(verbindung, schema, laufId, "ABGELAUFEN");
                }
                return Optional.empty();
            }
            String bestehendSql = "select exists (select 1 from " + schema
                    + ".ki_probelauf_dokument where lauf_id = ? and dokument_id = ?)";
            try (PreparedStatement bestehendAbfrage = verbindung.prepareStatement(bestehendSql)) {
                bestehendAbfrage.setObject(1, laufId);
                bestehendAbfrage.setObject(2, dokumentId);
                try (ResultSet bestehend = bestehendAbfrage.executeQuery()) {
                    if (bestehend.next() && bestehend.getBoolean(1)) {
                        return Optional.of(laufId);
                    }
                }
            }
            int reserviert = anzahl(verbindung, schema, laufId);
            if (reserviert >= max) {
                schliessen(verbindung, schema, laufId, "GRENZE_ERREICHT");
                return Optional.empty();
            }
            try (PreparedStatement einfuegen = verbindung.prepareStatement("insert into " + schema
                    + ".ki_probelauf_dokument (lauf_id, dokument_id) values (?, ?)")) {
                einfuegen.setObject(1, laufId);
                einfuegen.setObject(2, dokumentId);
                einfuegen.executeUpdate();
            }
            if (reserviert + 1 == max) {
                schliessen(verbindung, schema, laufId, "GRENZE_ERREICHT");
            }
            return Optional.of(laufId);
        } catch (SQLException e) {
            throw new IllegalStateException("Probedokument nicht reserviert", e);
        }
    }

    @Override
    @Transactional
    public boolean darfAufrufen(MandantCode mandant, UUID laufId, UUID dokumentId, int konfigurationVersion) {
        String schema = mandant.schema();
        String sql = "select l.status, l.ablauf_zeitpunkt, l.konfiguration_version, exists (select 1 from "
                + schema + ".ki_probelauf_dokument d where d.lauf_id = l.id and d.dokument_id = ?) "
                + "from " + schema + ".ki_probelauf l where l.id = ? for update";
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(sql)) {
            abfrage.setObject(1, dokumentId);
            abfrage.setObject(2, laufId);
            try (ResultSet zeile = abfrage.executeQuery()) {
                if (!zeile.next()) {
                    return false;
                }
                String status = zeile.getString(1);
                Instant ablauf = zeile.getObject(2, java.time.OffsetDateTime.class).toInstant();
                boolean reserviert = zeile.getBoolean(4);
                if (!ablauf.isAfter(Instant.now())
                        && (status.equals("OFFEN") || status.equals("GRENZE_ERREICHT"))) {
                    schliessen(verbindung, schema, laufId, "ABGELAUFEN");
                }
                return reserviert && zeile.getInt(3) == konfigurationVersion && ablauf.isAfter(Instant.now())
                        && (status.equals("OFFEN") || status.equals("GRENZE_ERREICHT"));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Probelauf nicht geprüft", e);
        }
    }

    @Override
    @Transactional
    public List<String> bewertbareFelder(MandantCode mandant, UUID dokumentId) {
        String schema = mandant.schema();
        String sql = "select d.ki_vorschlag::text, p.lauf_id from " + schema
                + ".dokument d join " + schema + ".ki_probelauf_dokument p on p.dokument_id = d.id "
                + "where d.id = ? and d.ki_vorschlag->>'probeLauf' = p.lauf_id::text";
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(sql)) {
            abfrage.setObject(1, dokumentId);
            try (ResultSet zeile = abfrage.executeQuery()) {
                if (!zeile.next()) {
                    throw new IllegalStateException("Probelaufvorschlag nicht gefunden");
                }
                return bewertbareFelder(verbindung, schema, zeile.getObject(2, UUID.class),
                        JSON.readTree(zeile.getString(1))).stream().sorted().toList();
            }
        } catch (SQLException | JsonProcessingException e) {
            throw new IllegalStateException("Probelauffelder nicht gelesen", e);
        }
    }

    @Override
    @Transactional
    public boolean bewerten(MandantCode mandant, UUID dokumentId, Map<String, Bewertung> bewertungen) {
        if (bewertungen == null || bewertungen.values().stream().anyMatch(java.util.Objects::isNull)) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        String schema = mandant.schema();
        String lesenSql = "select d.ki_vorschlag::text, p.lauf_id from " + schema
                + ".dokument d join " + schema + ".ki_probelauf_dokument p on p.dokument_id = d.id "
                + "where d.id = ? and d.ki_vorschlag->>'probeLauf' = p.lauf_id::text for update of d";
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement lesen = verbindung.prepareStatement(lesenSql)) {
            lesen.setObject(1, dokumentId);
            try (ResultSet zeile = lesen.executeQuery()) {
                if (!zeile.next()) {
                    if (bewertungen.isEmpty()) {
                        return false;
                    }
                    throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
                }
                JsonNode vorschlag = JSON.readTree(zeile.getString(1));
                UUID laufId = zeile.getObject(2, UUID.class);
                Set<String> felder = bewertbareFelder(verbindung, schema, laufId, vorschlag);
                if (!bewertungen.keySet().equals(felder)) {
                    throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
                }
                for (Map.Entry<String, Bewertung> bewertung : bewertungen.entrySet()) {
                    String feld = bewertung.getKey();
                    if (!istKIFeld(vorschlag, feld)
                            || bewertung.getValue() != Bewertung.NICHT_ANWENDBAR
                            && !kiFeldVorhanden(vorschlag, feld)) {
                        throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
                    }
                }
                for (Map.Entry<String, Bewertung> bewertung : bewertungen.entrySet()) {
                    try (PreparedStatement speichern = verbindung.prepareStatement("insert into " + schema
                            + ".ki_probelauf_bewertung (lauf_id, dokument_id, feld, bewertung) values (?, ?, ?, ?)")) {
                        speichern.setObject(1, laufId);
                        speichern.setObject(2, dokumentId);
                        speichern.setString(3, bewertung.getKey());
                        speichern.setString(4, bewertung.getValue().name());
                        speichern.executeUpdate();
                    }
                }
                return true;
            }
        } catch (SQLException | JsonProcessingException e) {
            throw new IllegalStateException("Probelaufbewertung nicht gespeichert", e);
        }
    }

    @Override
    @Transactional
    public Auswertung auswerten(UUID laufId, int aktuelleKonfigurationVersion) {
        String schema = schema();
        String laufSql = "select status, max_dokumente, konfiguration_version from " + schema
                + ".ki_probelauf where id = ? for update";
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement laufAbfrage = verbindung.prepareStatement(laufSql)) {
            sperreStartUndBereinigung(verbindung, schema);
            laufAbfrage.setObject(1, laufId);
            try (ResultSet lauf = laufAbfrage.executeQuery()) {
                if (!lauf.next()) {
                    throw new FachFehler(Fehlercode.NICHT_GEFUNDEN);
                }
                Status status = Status.valueOf(lauf.getString(1));
                int max = lauf.getInt(2);
                int configVersion = lauf.getInt(3);
                dokumenteSperren(verbindung, schema, laufId);
                int reserviert = anzahl(verbindung, schema, laufId);
                Map<String, Set<String>> erwarteteFelder = erwarteteFelder(verbindung, schema, laufId);
                int ohneErgebnis = ohneErgebnis(verbindung, schema, laufId, erwarteteFelder);
                Map<String, int[]> feldZaehler = feldZaehler(verbindung, schema, laufId, erwarteteFelder);
                List<FeldAuswertung> felder = new ArrayList<>();
                for (Map.Entry<String, int[]> eintrag : feldZaehler.entrySet()) {
                    int[] werte = eintrag.getValue();
                    felder.add(FeldAuswertung.auswerten(eintrag.getKey(), werte[0], werte[1], werte[2], werte[3],
                            werte[4]));
                }
                boolean neuesterLauf = neuesterLauf(verbindung, schema, laufId);
                boolean konfigurationUnveraendert = configVersion == aktuelleKonfigurationVersion;
                boolean vollstaendig = ohneErgebnis == 0 && !felder.isEmpty()
                        && felder.stream().allMatch(FeldAuswertung::bestanden);
                boolean abgeschlossen = status != Status.OFFEN && status != Status.GRENZE_ERREICHT
                        || status == Status.GRENZE_ERREICHT && reserviert == max;
                return new Auswertung(laufId, status, max, reserviert, ohneErgebnis, configVersion,
                        konfigurationUnveraendert, vollstaendig,
                        abgeschlossen && neuesterLauf && konfigurationUnveraendert && vollstaendig, neuesterLauf, felder);
            }
        } catch (SQLException | JsonProcessingException e) {
            throw new IllegalStateException("Probelauf nicht ausgewertet", e);
        }
    }

    private Map<String, int[]> feldZaehler(Connection verbindung, String schema, UUID laufId,
                                           Map<String, Set<String>> erwarteteFelder)
            throws SQLException, JsonProcessingException {
        Map<String, int[]> werte = new LinkedHashMap<>();
        erwarteteFelder.values().forEach(felder ->
                felder.forEach(feld -> werte.putIfAbsent(feld, new int[5])));
        String vorschlaege = "select d.ki_vorschlag::text, p.lauf_id from " + schema + ".ki_probelauf_dokument p join "
                + schema + ".dokument d on d.id = p.dokument_id where p.lauf_id = ? "
                + "and d.ki_vorschlag->>'probeLauf' = p.lauf_id::text";
        try (PreparedStatement abfrage = verbindung.prepareStatement(vorschlaege)) {
            abfrage.setObject(1, laufId);
            try (ResultSet zeilen = abfrage.executeQuery()) {
                while (zeilen.next()) {
                    JsonNode vorschlag = JSON.readTree(zeilen.getString(1));
                    Set<String> felder = erwarteteFelder.get(vorschlag.path("art").asText());
                    if (felder != null) {
                        for (String feld : felder) {
                            if (istKIFeld(vorschlag, feld)) {
                                werte.computeIfAbsent(feld, ignoriert -> new int[5])[3]++;
                            }
                        }
                    }
                }
            }
        }
        String bewertungen = "select feld, bewertung, count(*) from " + schema
                + ".ki_probelauf_bewertung where lauf_id = ? group by feld, bewertung";
        try (PreparedStatement abfrage = verbindung.prepareStatement(bewertungen)) {
            abfrage.setObject(1, laufId);
            try (ResultSet zeilen = abfrage.executeQuery()) {
                while (zeilen.next()) {
                    int[] zaehler = werte.computeIfAbsent(zeilen.getString(1), ignoriert -> new int[5]);
                    int anzahl = Math.toIntExact(zeilen.getLong(3));
                    switch (Bewertung.valueOf(zeilen.getString(2))) {
                        case UNVERAENDERT -> zaehler[0] = anzahl;
                        case KORRIGIERT -> zaehler[1] = anzahl;
                        case NICHT_ANWENDBAR -> zaehler[2] = anzahl;
                    }
                }
            }
        }
        String nichtAnwendbar = "select b.feld, d.ki_vorschlag::text from " + schema
                + ".ki_probelauf_bewertung b join " + schema + ".dokument d on d.id = b.dokument_id "
                + "where b.lauf_id = ? and b.bewertung = 'NICHT_ANWENDBAR'";
        try (PreparedStatement abfrage = verbindung.prepareStatement(nichtAnwendbar)) {
            abfrage.setObject(1, laufId);
            try (ResultSet zeilen = abfrage.executeQuery()) {
                while (zeilen.next()) {
                    String feld = zeilen.getString(1);
                    String json = zeilen.getString(2);
                    if (json != null && kiFeldVorhanden(JSON.readTree(json), feld)) {
                        werte.computeIfAbsent(feld, ignoriert -> new int[5])[4]++;
                    }
                }
            }
        }
        for (int[] zaehler : werte.values()) {
            zaehler[3] = Math.max(0, zaehler[3] - zaehler[0] - zaehler[1] - zaehler[2]);
        }
        return werte;
    }

    @Override
    @Transactional
    public Bereinigung probeVorschlaegeBereinigen(boolean ausfuehren) {
        try (Connection verbindung = datenquelle.get().getConnection()) {
            sperreStartUndBereinigung(verbindung, schema());
            return probeVorschlaegeBereinigen(verbindung, schema(), ausfuehren);
        } catch (SQLException e) {
            throw new IllegalStateException("Probevorschläge nicht bereinigt", e);
        }
    }

    static Bereinigung probeVorschlaegeBereinigen(Connection verbindung, String schema, boolean ausfuehren)
            throws SQLException {
        int offeneLaeufe = 0;
        try (PreparedStatement sperren = verbindung.prepareStatement(
                "select status from " + schema + ".ki_probelauf for update");
             ResultSet laeufe = sperren.executeQuery()) {
            while (laeufe.next()) {
                if (List.of("OFFEN", "GRENZE_ERREICHT").contains(laeufe.getString(1))) {
                    offeneLaeufe++;
                }
            }
        }
        if (ausfuehren && offeneLaeufe > 0) {
            throw new FachFehler(Fehlercode.KONFIGURATION_UNGUELTIG);
        }
        String sql = ausfuehren ? "update " + schema + ".dokument set ki_vorschlag = null"
                : "select count(*) from " + schema + ".dokument";
        sql += " where jsonb_exists(ki_vorschlag, 'probeLauf')";
        try (PreparedStatement abfrage = verbindung.prepareStatement(sql)) {
            if (ausfuehren) {
                return new Bereinigung(abfrage.executeUpdate(), offeneLaeufe);
            }
            try (ResultSet zeile = abfrage.executeQuery()) {
                if (!zeile.next()) {
                    throw new IllegalStateException("Probevorschläge nicht gezählt");
                }
                return new Bereinigung(Math.toIntExact(zeile.getLong(1)), offeneLaeufe);
            }
        }
    }

    @Override
    @Transactional(Transactional.TxType.MANDATORY)
    public void annahmeProtokollieren(UUID laufId, String wer, List<String> felder) {
        String sql = "insert into " + schema()
                + ".ki_probelauf_annahme (lauf_id, wer, felder) "
                + "select id, ?, cast(? as jsonb) from " + schema() + ".ki_probelauf where id = ?";
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement speichern = verbindung.prepareStatement(sql)) {
            speichern.setString(1, wer);
            speichern.setString(2, JSON.writeValueAsString(felder));
            speichern.setObject(3, laufId);
            if (speichern.executeUpdate() != 1) {
                throw new FachFehler(Fehlercode.NICHT_GEFUNDEN);
            }
        } catch (SQLException | JsonProcessingException e) {
            throw new IllegalStateException("Annahme nicht protokolliert", e);
        }
    }

    private static void sperreStartUndBereinigung(Connection verbindung, String schema) throws SQLException {
        try (PreparedStatement sperre = verbindung.prepareStatement(
                "select pg_advisory_xact_lock(hashtext('ki_probelauf'), hashtext(?))")) {
            sperre.setString(1, schema);
            sperre.execute();
        }
    }

    private static boolean neuesterLauf(Connection verbindung, String schema, UUID laufId) throws SQLException {
        try (PreparedStatement abfrage = verbindung.prepareStatement(
                "select id, count(*) over (partition by gestartet_am) from " + schema
                        + ".ki_probelauf order by gestartet_am desc, id desc limit 1");
             ResultSet zeile = abfrage.executeQuery()) {
            return zeile.next() && zeile.getLong(2) == 1 && laufId.equals(zeile.getObject(1, UUID.class));
        }
    }

    private static void dokumenteSperren(Connection verbindung, String schema, UUID laufId) throws SQLException {
        try (PreparedStatement sperre = verbindung.prepareStatement(
                "select d.id from " + schema + ".dokument d join " + schema
                        + ".ki_probelauf_dokument p on p.dokument_id = d.id "
                        + "where p.lauf_id = ? order by d.id for update of d")) {
            sperre.setObject(1, laufId);
            sperre.execute();
        }
    }

    private static boolean kiFeldVorhanden(JsonNode vorschlag, String feld) {
        JsonNode wert = vorschlag.get(feld);
        return istKIFeld(vorschlag, feld)
                && wert != null && !wert.isNull() && !(wert.isTextual() && wert.asText().isBlank())
                && !(wert.isArray() && wert.isEmpty());
    }

    private static boolean istKIFeld(JsonNode vorschlag, String feld) {
        String herkunft = vorschlag.path("herkunft").path(feld).asText();
        return !TECHNISCHE_FELDER.contains(feld)
                && !List.of("DATEINAME", "QR", "QR_S1", "LOKAL").contains(herkunft);
    }

    private Set<String> bewertbareFelder(Connection verbindung, String schema, UUID laufId, JsonNode vorschlag)
            throws SQLException {
        return erwarteteFelder(verbindung, schema, laufId)
                .getOrDefault(vorschlag.path("art").asText(), Set.of()).stream()
                .filter(feld -> istKIFeld(vorschlag, feld))
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    private Map<String, Set<String>> erwarteteFelder(Connection verbindung, String schema, UUID laufId)
            throws SQLException {
        Map<String, Set<String>> felder = new LinkedHashMap<>();
        String sql = "select art, feld from " + schema + ".ki_probelauf_feld where lauf_id = ? order by art, feld";
        try (PreparedStatement abfrage = verbindung.prepareStatement(sql)) {
            abfrage.setObject(1, laufId);
            try (ResultSet zeilen = abfrage.executeQuery()) {
                while (zeilen.next()) {
                    felder.computeIfAbsent(zeilen.getString(1), ignoriert -> new java.util.LinkedHashSet<>())
                            .add(zeilen.getString(2));
                }
            }
        }
        return felder;
    }

    private int ohneErgebnis(Connection verbindung, String schema, UUID laufId,
                             Map<String, Set<String>> erwarteteFelder) throws SQLException {
        String sql = "select d.ki_vorschlag::text, p.lauf_id from " + schema + ".ki_probelauf_dokument p join "
                + schema + ".dokument d on d.id = p.dokument_id where p.lauf_id = ?";
        try (PreparedStatement abfrage = verbindung.prepareStatement(sql)) {
            abfrage.setObject(1, laufId);
            try (ResultSet zeile = abfrage.executeQuery()) {
                int ohne = 0;
                while (zeile.next()) {
                    String json = zeile.getString(1);
                    UUID dokumentLauf = zeile.getObject(2, UUID.class);
                    if (json == null) {
                        ohne++;
                        continue;
                    }
                    JsonNode vorschlag = JSON.readTree(json);
                    Set<String> felder = erwarteteFelder.get(vorschlag.path("art").asText());
                    if (!dokumentLauf.toString().equals(vorschlag.path("probeLauf").asText())
                            || felder == null || !hatKIFeld(vorschlag, felder)) {
                        ohne++;
                    }
                }
                return ohne;
            }
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Fehlende Probelaufergebnisse nicht ausgewertet", e);
        }
    }

    private static boolean hatKIFeld(JsonNode vorschlag, Set<String> felder) {
        for (String feld : felder) {
            if (kiFeldVorhanden(vorschlag, feld)) {
                return true;
            }
        }
        return false;
    }

    private int anzahl(Connection verbindung, String schema, UUID laufId) throws SQLException {
        try (PreparedStatement abfrage = verbindung.prepareStatement("select count(*) from " + schema
                + ".ki_probelauf_dokument where lauf_id = ?")) {
            abfrage.setObject(1, laufId);
            try (ResultSet zeile = abfrage.executeQuery()) {
                if (!zeile.next()) {
                    throw new IllegalStateException("Probedokumente nicht gezählt");
                }
                return Math.toIntExact(zeile.getLong(1));
            }
        }
    }

    private void schliessen(Connection verbindung, String schema, UUID laufId, String status) throws SQLException {
        try (PreparedStatement aendern = verbindung.prepareStatement("update " + schema
                + ".ki_probelauf set status = ?, beendet_am = now() where id = ? "
                + "and status in ('OFFEN', 'GRENZE_ERREICHT')")) {
            aendern.setString(1, status);
            aendern.setObject(2, laufId);
            if (aendern.executeUpdate() > 0) {
                ereignis(verbindung, schema, laufId, status, "system");
            }
        }
    }

    private void abschliessen(Connection verbindung, String schema, String status, String bedingung)
            throws SQLException {
        try (PreparedStatement aendern = verbindung.prepareStatement("update " + schema
                + ".ki_probelauf set status = ?, beendet_am = now() where " + bedingung + " returning id")) {
            aendern.setString(1, status);
            try (ResultSet zeilen = aendern.executeQuery()) {
                while (zeilen.next()) {
                    ereignis(verbindung, schema, zeilen.getObject(1, UUID.class), status, "system");
                }
            }
        }
    }

    private void ereignis(Connection verbindung, String schema, UUID laufId, String aktion, String wer)
            throws SQLException {
        try (PreparedStatement speichern = verbindung.prepareStatement("insert into " + schema
                + ".ki_probelauf_ereignis (lauf_id, aktion, wer) values (?, ?, ?)")) {
            speichern.setObject(1, laufId);
            speichern.setString(2, aktion);
            speichern.setString(3, wer);
            speichern.executeUpdate();
        }
    }

    private String schema() {
        return kontext.aktuell().orElseThrow(() -> new IllegalStateException("Mandantenkontext fehlt")).schema();
    }
}
