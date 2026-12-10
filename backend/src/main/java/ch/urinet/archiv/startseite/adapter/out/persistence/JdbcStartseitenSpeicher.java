package ch.urinet.archiv.startseite.adapter.out.persistence;

import ch.urinet.archiv.benutzer.application.PersoenlicheDatenEntfernen;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.startseite.application.StartseitenSpeicher;
import ch.urinet.archiv.startseite.domain.ElementZustand;
import ch.urinet.archiv.startseite.domain.Startseitenanpassung;
import ch.urinet.archiv.startseite.domain.StartseitenElement;
import io.agroal.api.AgroalDataSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

@ApplicationScoped
public class JdbcStartseitenSpeicher implements StartseitenSpeicher, PersoenlicheDatenEntfernen {

    private static final Pattern SCHEMA = Pattern.compile("^m_[a-z0-9_]+$");
    private final Instance<AgroalDataSource> datenquelle;
    private final MandantAufloesung aufloesung;

    public JdbcStartseitenSpeicher(Instance<AgroalDataSource> datenquelle, MandantAufloesung aufloesung) {
        this.datenquelle = datenquelle;
        this.aufloesung = aufloesung;
    }

    @Override
    public Eintrag lesen(String benutzer) {
        benutzerPruefen(benutzer);
        String schema = schema();
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select version, geaendert_am from " + schema + ".startseite_anpassung where benutzer = ?")) {
            abfrage.setString(1, benutzer);
            try (ResultSet zeile = abfrage.executeQuery()) {
                if (!zeile.next()) {
                    return new Eintrag(false, 0, null, List.of());
                }
                int version = zeile.getInt("version");
                Instant geaendertAm = zeile.getObject("geaendert_am", OffsetDateTime.class).toInstant();
                return new Eintrag(true, version, geaendertAm, elemente(verbindung, schema, benutzer));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Startseitenanpassung nicht lesbar", e);
        }
    }

    @Override
    public Eintrag ersetzen(String benutzer, int erwarteteVersion, Startseitenanpassung anpassung,
                            Set<StartseitenElement> sichtbar) {
        benutzerPruefen(benutzer);
        Objects.requireNonNull(anpassung);
        Objects.requireNonNull(sichtbar);
        transaktionPruefen();
        String schema = schema();
        try (Connection verbindung = datenquelle.get().getConnection()) {
            List<Startseitenanpassung.ElementStatus> vorher = elemente(verbindung, schema, benutzer);
            if (!versionErhoehen(verbindung, schema, benutzer, erwarteteVersion)) {
                throw new FachFehler(Fehlercode.VERSION_KONFLIKT);
            }
            List<Startseitenanpassung.ElementStatus> behalten = new ArrayList<>();
            vorher.stream().filter(status -> !sichtbar.contains(status.element()) && !status.element().entfernt())
                    .forEach(behalten::add);
            anpassung.elemente().forEach(behalten::add);
            List<Startseitenanpassung.ElementStatus> verdichtet = positionenVerdichten(behalten, sichtbar);
            ersetzenElemente(verbindung, schema, benutzer, verdichtet);
            return lesen(benutzer);
        } catch (SQLException e) {
            throw new IllegalStateException("Startseitenanpassung nicht speicherbar", e);
        }
    }

    @Override
    public boolean zuruecksetzen(String benutzer, int erwarteteVersion) {
        benutzerPruefen(benutzer);
        transaktionPruefen();
        String schema = schema();
        String sql = "delete from " + schema + ".startseite_anpassung where benutzer = ? and version = ?";
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement befehl = verbindung.prepareStatement(sql)) {
            befehl.setString(1, benutzer);
            befehl.setInt(2, erwarteteVersion);
            int entfernt = befehl.executeUpdate();
            if (entfernt == 1) {
                return true;
            }
            return erwarteteVersion == 0 && !vorhanden(verbindung, schema, benutzer);
        } catch (SQLException e) {
            throw new IllegalStateException("Startseitenanpassung nicht zurücksetzbar", e);
        }
    }

    @Override
    public void entfernen(String benutzer) {
        benutzerPruefen(benutzer);
        transaktionPruefen();
        String sql = "delete from " + schema() + ".startseite_anpassung where benutzer = ?";
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement befehl = verbindung.prepareStatement(sql)) {
            befehl.setString(1, benutzer);
            befehl.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Persönliche Startseite nicht löschbar", e);
        }
    }

    private boolean versionErhoehen(Connection verbindung, String schema, String benutzer, int erwartet)
            throws SQLException {
        if (erwartet == 0) {
            String sql = "insert into " + schema + ".startseite_anpassung (benutzer, version) values (?, 1) "
                    + "on conflict (benutzer) do nothing";
            try (PreparedStatement befehl = verbindung.prepareStatement(sql)) {
                befehl.setString(1, benutzer);
                return befehl.executeUpdate() == 1;
            }
        }
        String sql = "update " + schema + ".startseite_anpassung "
                + "set version = version + 1, geaendert_am = clock_timestamp() where benutzer = ? and version = ?";
        try (PreparedStatement befehl = verbindung.prepareStatement(sql)) {
            befehl.setString(1, benutzer);
            befehl.setInt(2, erwartet);
            return befehl.executeUpdate() == 1;
        }
    }

    private static List<Startseitenanpassung.ElementStatus> positionenVerdichten(
            List<Startseitenanpassung.ElementStatus> elemente, Set<StartseitenElement> sichtbar) {
        Map<StartseitenElement, Startseitenanpassung.ElementStatus> einzigartige = new LinkedHashMap<>();
        elemente.forEach(status -> einzigartige.put(status.element(), status));
        List<Startseitenanpassung.ElementStatus> favoriten = einzigartige.values().stream()
                .filter(status -> status.zustand() == ElementZustand.FAVORIT)
                .sorted(Comparator.comparing((Startseitenanpassung.ElementStatus status) ->
                                !sichtbar.contains(status.element()))
                        .thenComparing(status -> status.position() == null ? Integer.MAX_VALUE : status.position()))
                .toList();
        List<Startseitenanpassung.ElementStatus> verdichtet = new ArrayList<>();
        int position = 1;
        for (Startseitenanpassung.ElementStatus favorit : favoriten) {
            verdichtet.add(new Startseitenanpassung.ElementStatus(favorit.element(), ElementZustand.FAVORIT, position++));
        }
        einzigartige.values().stream().filter(status -> status.zustand() == ElementZustand.AUSGEBLENDET)
                .forEach(verdichtet::add);
        return List.copyOf(verdichtet);
    }

    private static void ersetzenElemente(Connection verbindung, String schema, String benutzer,
                                          List<Startseitenanpassung.ElementStatus> elemente) throws SQLException {
        try (PreparedStatement loeschen = verbindung.prepareStatement(
                "delete from " + schema + ".startseite_element where benutzer = ?")) {
            loeschen.setString(1, benutzer);
            loeschen.executeUpdate();
        }
        String sql = "insert into " + schema + ".startseite_element (benutzer, element, zustand, position) "
                + "values (?, ?, ?, ?)";
        try (PreparedStatement einfuegen = verbindung.prepareStatement(sql)) {
            for (Startseitenanpassung.ElementStatus status : elemente) {
                einfuegen.setString(1, benutzer);
                einfuegen.setString(2, status.element().id());
                einfuegen.setString(3, status.zustand().name());
                if (status.position() == null) {
                    einfuegen.setNull(4, java.sql.Types.SMALLINT);
                } else {
                    einfuegen.setInt(4, status.position());
                }
                einfuegen.addBatch();
            }
            einfuegen.executeBatch();
        }
    }

    private static List<Startseitenanpassung.ElementStatus> elemente(Connection verbindung, String schema,
                                                                      String benutzer) throws SQLException {
        String sql = "select element, zustand, position from " + schema
                + ".startseite_element where benutzer = ? order by position nulls last, element";
        try (PreparedStatement abfrage = verbindung.prepareStatement(sql)) {
            abfrage.setString(1, benutzer);
            try (ResultSet zeilen = abfrage.executeQuery()) {
                List<Startseitenanpassung.ElementStatus> elemente = new ArrayList<>();
                while (zeilen.next()) {
                    StartseitenElement.ausId(zeilen.getString("element")).filter(element -> !element.entfernt())
                            .ifPresent(element -> {
                                try {
                                    int position = zeilen.getInt("position");
                                    Integer wert = zeilen.wasNull() ? null : position;
                                    elemente.add(new Startseitenanpassung.ElementStatus(element,
                                            ElementZustand.valueOf(zeilen.getString("zustand")), wert));
                                } catch (SQLException e) {
                                    throw new IllegalStateException("Startseitenelement nicht lesbar", e);
                                }
                            });
                }
                return List.copyOf(elemente);
            }
        }
    }

    private static boolean vorhanden(Connection verbindung, String schema, String benutzer) throws SQLException {
        try (PreparedStatement abfrage = verbindung.prepareStatement(
                "select 1 from " + schema + ".startseite_anpassung where benutzer = ?")) {
            abfrage.setString(1, benutzer);
            try (ResultSet zeile = abfrage.executeQuery()) {
                return zeile.next();
            }
        }
    }

    private String schema() {
        String schema = aufloesung.schema();
        if (!SCHEMA.matcher(schema).matches()) {
            throw new IllegalStateException("Startseitenanpassung ohne Mandantenschema");
        }
        return schema;
    }

    private static void transaktionPruefen() {
        if (!QuarkusTransaction.isActive()) {
            throw new IllegalStateException("Startseitenanpassung nur in einer Transaktion ändern");
        }
    }

    private static void benutzerPruefen(String benutzer) {
        if (benutzer == null || benutzer.isBlank()) {
            throw new IllegalArgumentException("Benutzerkennung ist Pflicht");
        }
    }
}
