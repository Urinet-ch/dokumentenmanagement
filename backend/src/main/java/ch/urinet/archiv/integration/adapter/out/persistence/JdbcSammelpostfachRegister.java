package ch.urinet.archiv.integration.adapter.out.persistence;

import ch.urinet.archiv.integration.application.mail.PostfachPort;
import ch.urinet.archiv.integration.application.mail.MailAbsenderRegister;
import ch.urinet.archiv.integration.application.mail.SammelpostfachRegister;
import ch.urinet.archiv.integration.domain.mail.Postfach;
import ch.urinet.archiv.integration.domain.mail.Zulassungsliste;
import ch.urinet.archiv.mandant.domain.MandantCode;
import io.agroal.api.AgroalDataSource;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/** JDBC-Zugriff auf die globale Sammelpostfach-Konfiguration. */
@ApplicationScoped
public class JdbcSammelpostfachRegister implements SammelpostfachRegister, MailAbsenderRegister {

    private static final Pattern SCHEMA = Pattern.compile("^m_[a-z0-9_]+$");

    private final Instance<AgroalDataSource> datenquelle;

    public JdbcSammelpostfachRegister(Instance<AgroalDataSource> datenquelle) {
        this.datenquelle = datenquelle;
    }

    @Override
    public Optional<Einstellung> laden() {
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select host, port, benutzer, passwort_verschluesselt, aktiv, geaendert "
                             + "from public.sammelpostfach where id = 1");
             ResultSet zeile = abfrage.executeQuery()) {
            if (!zeile.next()) {
                return Optional.empty();
            }
            return Optional.of(new Einstellung(new Postfach(zeile.getString(1), zeile.getInt(2), zeile.getString(3)),
                    zeile.getBytes(4), zeile.getBoolean(5), zeile.getTimestamp(6).toInstant()));
        } catch (SQLException e) {
            throw fehler("Sammelpostfach nicht gelesen", e);
        }
    }

    @Override
    public void kontoSperren(Postfach postfach) {
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement sperre = verbindung.prepareStatement(
                     "select pg_advisory_xact_lock(hashtextextended("
                             + "'mail-postfach:' || lower(?) || ':' || ? || ':' || lower(?), 0))")) {
            sperre.setString(1, postfach.host());
            sperre.setInt(2, postfach.port());
            sperre.setString(3, postfach.benutzer());
            sperre.execute();
        } catch (SQLException e) {
            throw fehler("IMAP-Konto nicht gesperrt", e);
        }
    }

    @Override
    public boolean alsMandantenpostfachEingerichtet(Postfach postfach) {
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement mandanten = verbindung.prepareStatement("select schema_name from public.mandant");
             ResultSet schemas = mandanten.executeQuery()) {
            while (schemas.next()) {
                String schema = schemas.getString(1);
                if (!SCHEMA.matcher(schema).matches()) {
                    throw new IllegalStateException("Mandantenschema für Mail-Kontoprüfung ungültig");
                }
                if (postfachPasst(verbindung, schema, postfach)) {
                    return true;
                }
            }
            return false;
        } catch (SQLException e) {
            throw fehler("Mandantenpostfächer nicht geprüft", e);
        }
    }

    private static boolean postfachPasst(Connection verbindung, String schema, Postfach postfach)
            throws SQLException {
        try (PreparedStatement vorhanden = verbindung.prepareStatement("select to_regclass(?)")) {
            vorhanden.setString(1, schema + ".integration_mail");
            try (ResultSet zeile = vorhanden.executeQuery()) {
                if (!zeile.next() || zeile.getString(1) == null) {
                    return false;
                }
            }
        }
        try (PreparedStatement abfrage = verbindung.prepareStatement(
                "select exists (select 1 from " + schema + ".integration_mail where aktiv and lower(host) = lower(?) "
                        + "and port = ? and lower(benutzer) = lower(?))")) {
            abfrage.setString(1, postfach.host());
            abfrage.setInt(2, postfach.port());
            abfrage.setString(3, postfach.benutzer());
            try (ResultSet zeile = abfrage.executeQuery()) {
                return zeile.next() && zeile.getBoolean(1);
            }
        }
    }

    @Override
    public boolean alsSammelpostfachEingerichtet(Postfach postfach) {
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select exists (select 1 from public.sammelpostfach where aktiv and lower(host) = lower(?) "
                             + "and port = ? and lower(benutzer) = lower(?))")) {
            abfrage.setString(1, postfach.host());
            abfrage.setInt(2, postfach.port());
            abfrage.setString(3, postfach.benutzer());
            try (ResultSet zeile = abfrage.executeQuery()) {
                return zeile.next() && zeile.getBoolean(1);
            }
        } catch (SQLException e) {
            throw fehler("Sammelpostfach-Konto nicht geprüft", e);
        }
    }

    @Override
    public boolean absenderSpeichern(MandantCode mandant, Zulassungsliste zulassung) {
        sperren(mandant);
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement sperre = verbindung.prepareStatement(
                     "select pg_advisory_xact_lock(hashtextextended('mail-absender:' || ?, 0))");
             PreparedStatement vorhanden = verbindung.prepareStatement(
                     "select exists (select 1 from public.mail_absender "
                             + "where adresse = ? and mandant_code <> ?)");
             PreparedStatement loeschen = verbindung.prepareStatement(
                     "delete from public.mail_absender where mandant_code = ?");
             PreparedStatement einfuegen = verbindung.prepareStatement(
                     "insert into public.mail_absender (adresse, mandant_code) values (?, ?)")) {
            for (String adresse : zulassung.adressen().stream().sorted().toList()) {
                sperre.setString(1, adresse);
                sperre.execute();
            }

            for (String adresse : zulassung.adressen()) {
                vorhanden.setString(1, adresse);
                vorhanden.setString(2, mandant.wert());
                try (ResultSet zeile = vorhanden.executeQuery()) {
                    if (zeile.next() && zeile.getBoolean(1)) {
                        return false;
                    }
                }
            }
            loeschen.setString(1, mandant.wert());
            loeschen.executeUpdate();
            for (String adresse : zulassung.adressen()) {
                einfuegen.setString(1, adresse);
                einfuegen.setString(2, mandant.wert());
                einfuegen.addBatch();
            }
            einfuegen.executeBatch();
            return true;
        } catch (SQLException e) {
            throw fehler("Mandanten-Absender nicht gespeichert", e);
        }
    }

    @Override
    public void sperren(MandantCode mandant) {
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement sperre = verbindung.prepareStatement(
                     "select pg_advisory_xact_lock(hashtextextended(?, 0))")) {
            sperre.setString(1, mandant.wert());
            sperre.execute();
        } catch (SQLException e) {
            throw fehler("Zulassungsliste nicht gesperrt", e);
        }
    }

    @Override
    public List<String> lesen(MandantCode mandant) {
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select adresse from public.mail_absender where mandant_code = ? order by adresse")) {
            abfrage.setString(1, mandant.wert());
            try (ResultSet zeilen = abfrage.executeQuery()) {
                List<String> adressen = new ArrayList<>();
                while (zeilen.next()) {
                    adressen.add(zeilen.getString(1));
                }
                return List.copyOf(adressen);
            }
        } catch (SQLException e) {
            throw fehler("Zulassungsliste nicht gelesen", e);
        }
    }

    @Override
    public boolean hinzufuegen(MandantCode mandant, String adresse) {
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement einfuegen = verbindung.prepareStatement(
                     "insert into public.mail_absender (adresse, mandant_code) values (?, ?) on conflict do nothing")) {
            einfuegen.setString(1, adresse);
            einfuegen.setString(2, mandant.wert());
            return einfuegen.executeUpdate() == 1;
        } catch (SQLException e) {
            throw fehler("Absender nicht gespeichert", e);
        }
    }

    @Override
    public void entfernen(MandantCode mandant, String adresse) {
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement loeschen = verbindung.prepareStatement(
                     "delete from public.mail_absender where mandant_code = ? and adresse = ?")) {
            loeschen.setString(1, mandant.wert());
            loeschen.setString(2, adresse);
            loeschen.executeUpdate();
        } catch (SQLException e) {
            throw fehler("Absender nicht entfernt", e);
        }
    }

    @Override
    public Optional<MandantCode> mandantFuerAbsender(String adresse) {
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select a.mandant_code from public.mail_absender a "
                             + "join public.mandant m on m.code = a.mandant_code "
                             + "where a.adresse = lower(btrim(?)) and m.aktiv")) {
            abfrage.setString(1, adresse);
            try (ResultSet zeile = abfrage.executeQuery()) {
                return zeile.next() ? Optional.of(new MandantCode(zeile.getString(1))) : Optional.empty();
            }
        } catch (SQLException e) {
            throw fehler("Absenderzuordnung nicht gelesen", e);
        }
    }

    @Override
    public Optional<MailEintrag> mailEintrag(String messageIdSha256) {
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select absender, mandant_code, ziel from public.mail_message_id where message_id_sha256 = ?")) {
            abfrage.setString(1, messageIdSha256);
            try (ResultSet zeile = abfrage.executeQuery()) {
                if (!zeile.next()) {
                    return Optional.empty();
                }
                String ziel = zeile.getString(3);
                return Optional.of(new MailEintrag(zeile.getString(1), new MandantCode(zeile.getString(2)),
                        ziel == null ? null : PostfachPort.Ziel.valueOf(ziel)));
            } catch (IllegalArgumentException e) {
                throw new IllegalStateException("Ungültiges Sammelpostfach-Verarbeitungsziel");
            }
        } catch (SQLException e) {
            throw fehler("Message-ID nicht gelesen", e);
        }
    }

    @Override
    public boolean mailMessageEintragen(String messageIdSha256, String absender, MandantCode mandant) {
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement einfuegen = verbindung.prepareStatement(
                     "insert into public.mail_message_id (message_id_sha256, absender, mandant_code) "
                             + "values (?, ?, ?) on conflict do nothing")) {
            einfuegen.setString(1, messageIdSha256);
            einfuegen.setString(2, absender);
            einfuegen.setString(3, mandant.wert());
            return einfuegen.executeUpdate() == 1;
        } catch (SQLException e) {
            throw fehler("Message-ID nicht eingetragen", e);
        }
    }

    @Override
    public void mailZielSetzen(String messageIdSha256, PostfachPort.Ziel ziel) {
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement aendern = verbindung.prepareStatement(
                     "update public.mail_message_id set ziel = ? "
                             + "where message_id_sha256 = ? and ziel is null")) {
            aendern.setString(1, ziel.name());
            aendern.setString(2, messageIdSha256);
            if (aendern.executeUpdate() != 1) {
                throw new IllegalStateException("Message-ID-Verarbeitungsziel nicht gesetzt");
            }

        } catch (SQLException e) {
            throw fehler("Message-ID-Verarbeitungsziel nicht gespeichert", e);
        }
    }

    @Override
    public void mailMessageLoeschen(String messageIdSha256) {
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement loeschen = verbindung.prepareStatement(
                     "delete from public.mail_message_id where message_id_sha256 = ? and ziel is null")) {
            loeschen.setString(1, messageIdSha256);
            if (loeschen.executeUpdate() != 1) {
                throw new IllegalStateException("Message-ID-Reservierung nicht entfernt");
            }
        } catch (SQLException e) {
            throw fehler("Message-ID-Reservierung nicht entfernt", e);
        }
    }

    @Override
    public void speichern(Postfach postfach, byte[] passwortVerschluesselt) {
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement aendern = verbindung.prepareStatement(
                     "insert into public.sammelpostfach "
                             + "(id, host, port, benutzer, passwort_verschluesselt, aktiv, geaendert) "
                             + "values (1, ?, ?, ?, ?, true, clock_timestamp()) on conflict (id) do update set "
                             + "host = excluded.host, port = excluded.port, benutzer = excluded.benutzer, "
                             + "passwort_verschluesselt = excluded.passwort_verschluesselt, aktiv = true, "
                             + "geaendert = excluded.geaendert")) {
            aendern.setString(1, postfach.host());
            aendern.setInt(2, postfach.port());
            aendern.setString(3, postfach.benutzer());
            aendern.setBytes(4, passwortVerschluesselt);
            aendern.executeUpdate();
        } catch (SQLException e) {
            throw fehler("Sammelpostfach nicht gespeichert", e);
        }
    }

    @Override
    public boolean abschalten() {
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement aendern = verbindung.prepareStatement(
                     "update public.sammelpostfach set aktiv = false, geaendert = clock_timestamp() where id = 1")) {
            return aendern.executeUpdate() == 1;
        } catch (SQLException e) {
            throw fehler("Sammelpostfach nicht abgeschaltet", e);
        }
    }

    private static IllegalStateException fehler(String was, SQLException e) {
        return new IllegalStateException(was + " (SQLState " + e.getSQLState() + ")",
                new SQLException((String) null, e.getSQLState()));
    }
}
