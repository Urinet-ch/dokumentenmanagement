package ch.urinet.archiv.sicherheit.adapter.out.persistence;

import ch.urinet.archiv.importe.application.quelle.QuellenBezug;
import ch.urinet.archiv.integration.application.mail.GmailLabelKonfigurationLeser;
import ch.urinet.archiv.integration.application.mail.MailEingang;
import ch.urinet.archiv.integration.application.mail.SammelpostfachEinrichten;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.adapter.out.krypto.DatenschluesselVerschluesselung;
import io.agroal.api.AgroalDataSource;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.transaction.Transactional;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Datenbankarbeit des Schlüsselwechsels; Sammelpostfach und jeder Mandant haben je eine eigene Transaktion. */
@ApplicationScoped
public class DatenschluesselWechsel {

    public record Ergebnis(int geprueft, int zuAendern) {
        public Ergebnis plus(Ergebnis anderes) {
            return new Ergebnis(geprueft + anderes.geprueft, zuAendern + anderes.zuAendern);
        }
    }

    public record MandantenErgebnis(Ergebnis postfach, Ergebnis quellen) {
    }

    private final Instance<AgroalDataSource> datenquelle;
    private final DatenschluesselVerschluesselung krypto;
    private final GmailLabelKonfigurationLeser gmail;

    public DatenschluesselWechsel(Instance<AgroalDataSource> datenquelle, DatenschluesselVerschluesselung krypto,
                                  GmailLabelKonfigurationLeser gmail) {
        this.datenquelle = datenquelle;
        this.krypto = krypto;
        this.gmail = gmail;
    }

    /** Auch deaktivierte Mandanten werden erfasst, solange ihr Schema existiert. */
    public List<MandantCode> mandanten() {
        String sql = "select code, schema_name, to_regnamespace(schema_name) is not null, abbau_abgeschlossen "
                + "from public.mandant order by code";
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(sql);
             ResultSet zeilen = abfrage.executeQuery()) {
            List<MandantCode> ergebnis = new ArrayList<>();
            while (zeilen.next()) {
                MandantCode code = new MandantCode(zeilen.getString(1));
                if (!code.schema().equals(zeilen.getString(2))) {
                    throw new IllegalStateException("Mandantenschema stimmt nicht mit dem Register überein");
                }
                if (zeilen.getBoolean(3)) {
                    ergebnis.add(code);
                } else if (!zeilen.getBoolean(4)) {
                    throw new IllegalStateException("Mandantenschema fehlt");
                }
            }
            return List.copyOf(ergebnis);
        } catch (SQLException e) {
            throw datenbankfehler(e);
        }
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public MandantenErgebnis rotieren(MandantCode mandant, boolean ausfuehren) {
        if (!krypto.verfuegbar()) {
            throw new IllegalStateException("Datenschlüssel fehlt");
        }
        try (Connection verbindung = datenquelle.get().getConnection()) {
            return new MandantenErgebnis(mail(verbindung, mandant, ausfuehren),
                    quellen(verbindung, mandant, ausfuehren));
        } catch (SQLException e) {
            throw datenbankfehler(e);
        }
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public Ergebnis sammelpostfach(boolean ausfuehren) {
        if (!krypto.verfuegbar()) {
            throw new IllegalStateException("Datenschlüssel fehlt");
        }
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement lesen = verbindung.prepareStatement(
                     "select passwort_verschluesselt from public.sammelpostfach where id = 1 for update");
             ResultSet zeile = lesen.executeQuery()) {
            if (!zeile.next()) {
                return new Ergebnis(0, 0);
            }
            Optional<byte[]> neu = krypto.neuVerschluesseln(zeile.getBytes(1), SammelpostfachEinrichten.BEZUG);
            if (ausfuehren && neu.isPresent()) {
                try (PreparedStatement schreiben = verbindung.prepareStatement(
                        "update public.sammelpostfach set passwort_verschluesselt = ? where id = 1")) {
                    schreiben.setBytes(1, neu.orElseThrow());
                    if (schreiben.executeUpdate() != 1) {
                        throw new IllegalStateException("Sammelpostfachzugang nicht aktualisiert");
                    }
                }
            }
            return new Ergebnis(1, neu.isPresent() ? 1 : 0);
        } catch (SQLException e) {
            throw datenbankfehler(e);
        }
    }

    private Ergebnis mail(Connection verbindung, MandantCode mandant, boolean ausfuehren) throws SQLException {
        String tabelle = mandant.schema() + ".integration_mail";
        try (PreparedStatement lesen = verbindung.prepareStatement(
                "select passwort_verschluesselt from " + tabelle + " where id = 1 for update");
             ResultSet zeile = lesen.executeQuery()) {
            if (!zeile.next()) {
                return new Ergebnis(0, 0);
            }
            Optional<byte[]> neu = krypto.neuVerschluesseln(zeile.getBytes(1), MailEingang.bezug(mandant));
            if (ausfuehren && neu.isPresent()) {
                try (PreparedStatement schreiben = verbindung.prepareStatement(
                        "update " + tabelle + " set passwort_verschluesselt = ? where id = 1")) {
                    schreiben.setBytes(1, neu.orElseThrow());
                    if (schreiben.executeUpdate() != 1) {
                        throw new IllegalStateException("Postfachzugang nicht aktualisiert");
                    }
                }
            }
            return new Ergebnis(1, neu.isPresent() ? 1 : 0);
        }
    }

    private Ergebnis quellen(Connection verbindung, MandantCode mandant, boolean ausfuehren) throws SQLException {
        String schema = mandant.schema();
        String tabelle = schema + ".quelle";
        int geprueft = 0;
        int zuAendern = 0;
        try (PreparedStatement lesen = verbindung.prepareStatement(
                "select code, typ, konfiguration::text, geheimnis from " + tabelle
                        + " where geheimnis is not null order by code for update");
             ResultSet zeilen = lesen.executeQuery();
             PreparedStatement schreiben = verbindung.prepareStatement(
                     "update " + tabelle + " set geheimnis = ? where code = ?")) {
            while (zeilen.next()) {
                String code = zeilen.getString(1);
                String allgemein = QuellenBezug.allgemein(schema, code);
                byte[] chiffrat = zeilen.getBytes(4);
                Optional<byte[]> neu;
                if ("GMAIL_LABEL".equals(zeilen.getString(2))) {
                    String bezug = QuellenBezug.gmail(schema, code, gmail.lesen(zeilen.getString(3)));
                    try {
                        neu = krypto.neuVerschluesseln(chiffrat, bezug);
                    } catch (IllegalArgumentException e) {
                        neu = krypto.neuVerschluesseln(chiffrat, allgemein);
                    }
                } else {
                    neu = krypto.neuVerschluesseln(chiffrat, allgemein);
                }
                geprueft++;
                if (neu.isPresent()) {
                    zuAendern++;
                    if (ausfuehren) {
                        schreiben.setBytes(1, neu.orElseThrow());
                        schreiben.setString(2, code);
                        if (schreiben.executeUpdate() != 1) {
                            throw new IllegalStateException("Quellenzugang nicht aktualisiert");
                        }
                    }
                }
            }
        }
        return new Ergebnis(geprueft, zuAendern);
    }

    private static IllegalStateException datenbankfehler(SQLException e) {
        return new IllegalStateException("Schlüsselwechsel in der Datenbank fehlgeschlagen (SQLState "
                + e.getSQLState() + ")");
    }
}
