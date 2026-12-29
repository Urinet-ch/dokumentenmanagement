package ch.urinet.archiv.dokument.adapter.out.persistence;

import ch.urinet.archiv.ki.application.KiVerbrauchPort;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.DokumentUeberwachung;
import ch.urinet.archiv.verarbeitung.domain.Befund;
import io.agroal.api.AgroalDataSource;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalLong;

/**
 * Überwachung der Dokumente per JDBC im Schema {@code m_<code>}, Schema immer qualifiziert (läuft im Scheduler ohne
 * Mandant der Anfrage). Liest nur ID und Status; {@code status_seit} setzt ein Trigger bei jedem Statuswechsel
 * (Changeset 012).
 */
@ApplicationScoped
public class JdbcDokumentUeberwachung implements DokumentUeberwachung {

    private final Instance<AgroalDataSource> datenquelle;

    public JdbcDokumentUeberwachung(Instance<AgroalDataSource> datenquelle) {
        this.datenquelle = datenquelle;
    }

    @Override
    public List<Befund> laengerAls(MandantCode mandant, Duration grenze) {
        try (Connection verbindung = datenquelle.get().getConnection(); PreparedStatement suchen =
                verbindung.prepareStatement("select id, status from " + mandant.schema() + ".dokument "
                        + "where status = any(?::text[]) and status_seit < clock_timestamp() - ? * interval '1 ms' "
                        + "order by status_seit, id")) {
            suchen.setArray(1, verbindung.createArrayOf("text", UEBERWACHTE_STATUS.toArray()));
            suchen.setLong(2, grenze.toMillis());
            List<Befund> befunde = new ArrayList<>();
            try (ResultSet zeilen = suchen.executeQuery()) {
                while (zeilen.next()) {
                    befunde.add(new Befund(Befund.Quelle.DOKUMENT, zeilen.getString(1), zeilen.getString(2)));
                }
            }
            befunde.addAll(stapelAbschlussOffen(verbindung, mandant, grenze));
            return befunde;
        } catch (SQLException e) {
            throw fehler("Dokumente nicht überwacht", e);
        }
    }

    /** Stapel in {@code GETRENNT} mit mindestens einem Dokument, alle entschieden, letzter Entscheid älter als die Grenze. */
    private static List<Befund> stapelAbschlussOffen(Connection verbindung, MandantCode mandant, Duration grenze)
            throws SQLException {
        String schema = mandant.schema();
        try (PreparedStatement suchen = verbindung.prepareStatement("select t.id from " + schema + ".stapel t "
                + "join " + schema + ".dokument d on d.stapel_id = t.id where t.status = 'GETRENNT' group by t.id "
                + "having bool_and(d.status in ('ARCHIVIERT', 'VERWORFEN')) "
                + "and max(d.status_seit) < clock_timestamp() - ? * interval '1 ms' order by max(d.status_seit), t.id")) {
            suchen.setLong(1, grenze.toMillis());
            List<Befund> befunde = new ArrayList<>();
            try (ResultSet zeilen = suchen.executeQuery()) {
                while (zeilen.next()) {
                    befunde.add(new Befund(Befund.Quelle.DOKUMENT, zeilen.getString(1), Befund.STAPEL_ABSCHLUSS_OFFEN));
                }
            }
            return befunde;
        }
    }

    @Override
    public Map<String, Long> anzahlJeStatus(MandantCode mandant) {
        try (Connection verbindung = datenquelle.get().getConnection(); PreparedStatement zaehlen =
                verbindung.prepareStatement("select status, count(*) from " + mandant.schema() + ".dokument "
                        + "where status not in ('ARCHIVIERT', 'VERWORFEN') group by status")) {
            Map<String, Long> anzahl = new HashMap<>();
            try (ResultSet zeilen = zaehlen.executeQuery()) {
                while (zeilen.next()) {
                    anzahl.put(zeilen.getString(1), zeilen.getLong(2));
                }
            }
            return anzahl;
        } catch (SQLException e) {
            throw fehler("Dokumente nicht gezählt", e);
        }
    }

    @Override
    public Optional<KlassifizierungsKennzahlen> klassifizierungsKennzahlen(MandantCode mandant) {
        String schema = mandant.schema();
        String sql = """
                with verbrauch as (
                    select avg(tokens_ein::numeric + tokens_aus::numeric) mittel
                    from %s.ki_verbrauch
                    where zweck = ? and (tokens_ein > 0 or tokens_aus > 0)
                ), bereitgestellt as (
                    select d.*,
                        coalesce(d.ki_vorschlag->>'vorschlagHerkunft',
                            d.ki_vorschlag->'herkunft'->>'vorschlag') vorschlag_herkunft
                    from %s.dokument d
                    where d.lokal_bereitgestellt_am is not null
                )
                select
                    count(*) filter (where d.lokaler_vorschlag is not null) lokal,
                    count(*) filter (where d.vorschlag_herkunft = 'ONLINE') online,
                    count(*) filter (where d.lokaler_vorschlag is not null
                        and d.vorschlag_herkunft = 'ONLINE') online_nach_lokal,
                    coalesce(
                        count(*) filter (where d.lokaler_vorschlag is not null
                            and d.vorschlag_herkunft = 'ONLINE')::double precision
                        / nullif(count(*) filter (where d.lokaler_vorschlag is not null), 0),
                        0.0) online_nach_lokal_anteil,
                    count(*) filter (where d.status = 'EINGANGSKORB' and d.lokal_bereitgestellt_am is not null
                        and d.bestaetigt is null and d.ki_vorschlag is null and d.lokaler_vorschlag is null
                        and coalesce(v.gescheiterte_versuche, 0) >= 3) gescheitert,
                    count(*) filter (where d.status = 'EINGANGSKORB' and d.lokal_bereitgestellt_am is not null
                        and d.bestaetigt is null and d.ki_vorschlag is null and d.lokaler_vorschlag is null) wartend,
                    coalesce(floor(extract(epoch from (clock_timestamp() - min(d.lokal_bereitgestellt_am)
                        filter (where d.status = 'EINGANGSKORB' and d.lokal_bereitgestellt_am is not null
                            and d.bestaetigt is null and d.ki_vorschlag is null and d.lokaler_vorschlag is null)))),
                        0)::bigint aelteste_wartezeit,
                    avg(extract(epoch from (d.lokaler_vorschlag_am - d.lokal_bereitgestellt_am)))
                        filter (where d.lokaler_vorschlag_am is not null and d.lokal_bereitgestellt_am is not null)
                        dauer,
                    case
                        when count(*) filter (where d.lokaler_vorschlag is not null
                            and d.vorschlag_herkunft is distinct from 'ONLINE') = 0 then 0::bigint
                        when max(verbrauch.mittel) is null then null
                        else least(round(count(*) filter (where d.lokaler_vorschlag is not null
                            and d.vorschlag_herkunft is distinct from 'ONLINE')
                            * max(verbrauch.mittel)), 9223372036854775807)::bigint
                    end tokens_eingespart
                from bereitgestellt d
                left join %s.klassifizierung_versuchsstand v on v.dokument_id = d.id
                cross join verbrauch
                """.formatted(schema, schema, schema);
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(sql)) {
            abfrage.setQueryTimeout(5);
            abfrage.setString(1, KiVerbrauchPort.ERFASSUNG);
            try (ResultSet zeile = abfrage.executeQuery()) {
                if (!zeile.next()) {
                    throw new IllegalStateException("Klassifizierungskennzahlen ohne Ergebnis");
                }
                long lokal = zeile.getLong("lokal");
                long online = zeile.getLong("online");
                long onlineNachLokal = zeile.getLong("online_nach_lokal");
                double onlineNachLokalAnteil = zeile.getDouble("online_nach_lokal_anteil");
                long gescheitert = zeile.getLong("gescheitert");
                long wartend = zeile.getLong("wartend");
                long aeltesteWartezeit = zeile.getLong("aelteste_wartezeit");
                double dauer = zeile.getDouble("dauer");
                OptionalDouble dauerSekunden = zeile.wasNull() ? OptionalDouble.empty()
                        : OptionalDouble.of(dauer);
                long tokens = zeile.getLong("tokens_eingespart");
                OptionalLong tokensEingespart = zeile.wasNull() ? OptionalLong.empty() : OptionalLong.of(tokens);
                return Optional.of(new KlassifizierungsKennzahlen(lokal, online, onlineNachLokal,
                        onlineNachLokalAnteil, gescheitert, wartend, aeltesteWartezeit, dauerSekunden,
                        tokensEingespart));
            }
        } catch (SQLException e) {
            throw fehler("Klassifizierungskennzahlen nicht erhoben", e);
        }
    }

    @Override
    public Optional<Befund> lokaleKlassifizierungAusfall(MandantCode mandant) {
        String schema = mandant.schema();
        String sql = """
                select exists (
                    select 1
                    from %s.dokument d
                    left join %s.klassifizierung_versuchsstand v on v.dokument_id = d.id
                    where d.status = 'EINGANGSKORB' and d.lokal_bereitgestellt_am is not null
                        and d.bestaetigt is null and d.ki_vorschlag is null and d.lokaler_vorschlag is null
                        and exists (select 1 from %s.dokument_datei f
                            where f.dokument_id = d.id and f.rolle = 'ORIGINAL'
                                and f.status = 'AKTIV' and f.sha256 is not null)
                        and not exists (select 1 from %s.klassifizierung_sperre s
                            where s.dokument_id = d.id and s.status = 'OFFEN'
                                and s.ablauf > clock_timestamp())
                        and coalesce(v.gescheiterte_versuche, 0) < 3
                        and not exists (select 1 from public.auftrag a
                            join public.mandant m on m.code = a.mandant
                            where m.schema_name = ?
                                and a.typ = 'KI_VORSCHLAG' and a.status in ('OFFEN', 'LAEUFT')
                                and a.nutzlast->>'dokumentId' = d.id::text
                                and a.nutzlast->>'onlineVorschlagAnfordern' = 'true')
                        and d.lokal_bereitgestellt_am < clock_timestamp() - interval '24 hours'
                )
                    """.formatted(schema, schema, schema, schema);
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(sql)) {
            abfrage.setQueryTimeout(5);
            abfrage.setString(1, schema);
            try (ResultSet zeile = abfrage.executeQuery()) {
                if (!zeile.next()) {
                    throw new IllegalStateException("Klassifizierungsalarm ohne Ergebnis");
                }
                return zeile.getBoolean(1)
                        ? Optional.of(new Befund(Befund.Quelle.LOKALE_KLASSIFIZIERUNG, "lokale-klassifizierung",
                                Befund.LOKALER_VORSCHLAG_AUSSTEHEND))
                        : Optional.empty();
            }
        } catch (SQLException e) {
            throw fehler("Lokaler Klassifizierungsausfall nicht geprüft", e);
        }
    }

    // nur der SQLState: Die Meldung von PostgreSQL kann Werte der Zeile enthalten (Req 16.7)
    private static IllegalStateException fehler(String was, SQLException e) {
        return new IllegalStateException(was + " (SQLState " + e.getSQLState() + ")",
                new SQLException((String) null, e.getSQLState()));
    }
}
