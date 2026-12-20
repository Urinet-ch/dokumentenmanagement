package ch.urinet.archiv.benutzer.adapter.out.persistence;

import ch.urinet.archiv.benutzer.application.VerwaltungsvorgangKlaerung;
import ch.urinet.archiv.benutzer.application.VerwaltungsvorgangKlaerung.Entscheid;
import ch.urinet.archiv.benutzer.application.VerwaltungsvorgangKlaerung.Vorgang;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantVerzeichnis;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.application.ZugriffProtokoll;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.protokoll.domain.ProtokollDetails;
import ch.urinet.archiv.protokoll.domain.ZugriffEintrag;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import io.agroal.api.AgroalDataSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

@ApplicationScoped
public class JdbcVerwaltungsvorgangKlaerung implements VerwaltungsvorgangKlaerung.Speicher {

    private static final Pattern SCHEMA = Pattern.compile("^m_[a-z0-9_]+$");
    private static final String AKTION = "BENUTZER_VORGANG_GEKLAERT";
    private static final String BETREIBER = "betreiber:verwaltung-vorgang-klaerung";
    private static final String VORGAENGE = "'BENUTZER_ANLEGEN', 'BENUTZER_AENDERN', 'BENUTZER_LOESCHEN', "
            + "'ROLLE_ZUWEISEN', 'BENUTZER_ANTRAG'";

    private final Instance<AgroalDataSource> datenquelle;
    private final MandantKontext kontext;
    private final MandantVerzeichnis mandanten;
    private final ZugriffProtokoll protokoll;

    @Inject
    public JdbcVerwaltungsvorgangKlaerung(Instance<AgroalDataSource> datenquelle, MandantKontext kontext,
                                           MandantVerzeichnis mandanten, ZugriffProtokoll protokoll) {
        this.datenquelle = datenquelle;
        this.kontext = kontext;
        this.mandanten = mandanten;
        this.protokoll = protokoll;
    }

    @Override
    public List<Vorgang> offeneLesen(MandantCode mandant) {
        String schema = schema(mandant);
        String sql = "select v.vorgang_id, v.phase, "
                + "coalesce((select min(zeit) from " + schema + ".zugriff_protokoll "
                + "where details->>'vorgangId' = v.vorgang_id::text "
                + "and details->>'phase' in ('ANGEFRAGT', 'UNKLAR') and aktion in (" + VORGAENGE + ")), "
                + "v.bis - interval '15 seconds') as seit, "
                + "p.details->>'vorgang' as art, p.details->>'ziel' as ziel, "
                + "p.details->>'rolleNeu' as rolle, "
                + "exists(select 1 from " + schema + ".verwaltung_antrag a "
                + "where a.art = 'INHABER_ROLLE' and a.rolle = 'inhaber' and a.status = 'OFFEN' "
                + "and a.ziel = p.details->>'ziel') as vier_augen_antrag "
                + "from public.verwaltung_vorgang v left join lateral (select zeit, details from " + schema
                + ".zugriff_protokoll where details->>'vorgangId' = v.vorgang_id::text "
                + "and details->>'phase' in ('ANGEFRAGT', 'UNKLAR') and aktion in (" + VORGAENGE + ") "
                + "order by zeit desc, id desc limit 1) p on true where v.mandant = ? order by seit, v.vorgang_id";
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(sql)) {
            abfrage.setString(1, mandant.wert());
            try (ResultSet zeilen = abfrage.executeQuery()) {
                List<Vorgang> ergebnis = new ArrayList<>();
                while (zeilen.next()) {
                    ergebnis.add(vorgang(zeilen));
                }
                return List.copyOf(ergebnis);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Offene Verwaltungsvorgänge nicht lesbar", e);
        }
    }

    @Override
    public Optional<Vorgang> lesen(MandantCode mandant, UUID vorgangId) {
        String schema = schema(mandant);
        String sql = "select v.vorgang_id, v.phase, "
                + "coalesce((select min(zeit) from " + schema + ".zugriff_protokoll "
                + "where details->>'vorgangId' = v.vorgang_id::text "
                + "and details->>'phase' in ('ANGEFRAGT', 'UNKLAR') and aktion in (" + VORGAENGE + ")), "
                + "v.bis - interval '15 seconds') as seit, "
                + "p.details->>'vorgang' as art, p.details->>'ziel' as ziel, "
                + "p.details->>'rolleNeu' as rolle, "
                + "exists(select 1 from " + schema + ".verwaltung_antrag a "
                + "where a.art = 'INHABER_ROLLE' and a.rolle = 'inhaber' and a.status = 'OFFEN' "
                + "and a.ziel = p.details->>'ziel') as vier_augen_antrag "
                + "from public.verwaltung_vorgang v left join lateral (select zeit, details from " + schema
                + ".zugriff_protokoll where details->>'vorgangId' = v.vorgang_id::text "
                + "and details->>'phase' in ('ANGEFRAGT', 'UNKLAR') and aktion in (" + VORGAENGE + ") "
                + "order by zeit desc, id desc limit 1) p on true "
                + "where v.mandant = ? and v.vorgang_id = ?";
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(sql)) {
            abfrage.setString(1, mandant.wert());
            abfrage.setObject(2, vorgangId);
            try (ResultSet zeilen = abfrage.executeQuery()) {
                return zeilen.next() ? Optional.of(vorgang(zeilen)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Verwaltungsvorgang nicht lesbar", e);
        }
    }

    @Override
    public Optional<Entscheid> entscheidLesen(MandantCode mandant, UUID vorgangId) {
        String schema = schema(mandant);
        try (Connection verbindung = datenquelle.get().getConnection()) {
            return entscheidLesen(verbindung, schema, vorgangId);
        } catch (SQLException e) {
            throw new IllegalStateException("Klärungsprotokoll nicht lesbar", e);
        }
    }

    @Override
    public void klaeren(MandantCode mandant, Vorgang vorgang, Entscheid entscheid,
                        ProtokollDetails.Verwaltungsgrund grund) {
        kontext.mit(mandant, () -> {
            try {
                QuarkusTransaction.requiringNew().call(() -> {
                    klaerenInTransaktion(mandant, vorgang, entscheid, grund);
                    return null;
                });
                return null;
            } catch (RuntimeException e) {
                throw e;
            } catch (Exception e) {
                throw new IllegalStateException("Verwaltungsvorgang nicht geklärt", e);
            }
        });
    }

    private void klaerenInTransaktion(MandantCode mandant, Vorgang vorgang, Entscheid entscheid,
                                      ProtokollDetails.Verwaltungsgrund grund) {
        String schema = schema(mandant);
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement sperre = verbindung.prepareStatement(
                     "select phase from public.verwaltung_vorgang "
                             + "where mandant = ? and vorgang_id = ? for update")) {
            sperre.setString(1, mandant.wert());
            sperre.setObject(2, vorgang.id());
            try (ResultSet zeile = sperre.executeQuery()) {
                if (!zeile.next()) {
                    throw new FachFehler(Fehlercode.STATUS_KONFLIKT);
                }
                if (!"UNKLAR".equals(zeile.getString(1))) {
                    throw new FachFehler(Fehlercode.STATUS_KONFLIKT);
                }
            }

            if (!protokolliertesZiel(verbindung, schema, vorgang)) {
                throw new IllegalStateException("Unklarer Vorgang ohne passendes Protokollziel");
            }

            ProtokollDetails.Verwaltungsphase phase = entscheid == Entscheid.ABGESCHLOSSEN
                    ? ProtokollDetails.Verwaltungsphase.ABGESCHLOSSEN
                    : ProtokollDetails.Verwaltungsphase.FEHLGESCHLAGEN;
            var details = new ProtokollDetails.Verwaltung(vorgang.id(), phase, vorgang.ziel().orElseThrow(),
                    ProtokollDetails.Verwaltungsvorgang.KLAEREN, null, null, List.of(), grund);
            var eintrag = new ZugriffEintrag(Optional.of(BETREIBER), Optional.empty(),
                    ProtokollAktion.BENUTZER_VORGANG_GEKLAERT, Optional.empty(), Optional.empty(),
                    ProtokollDetails.verwaltung(details));
            protokoll.schreiben(mandant, eintrag);

            try (PreparedStatement entfernen = verbindung.prepareStatement(
                    "delete from public.verwaltung_vorgang "
                            + "where mandant = ? and vorgang_id = ? and phase = 'UNKLAR'")) {
                entfernen.setString(1, mandant.wert());
                entfernen.setObject(2, vorgang.id());
                if (entfernen.executeUpdate() != 1) {
                    throw new FachFehler(Fehlercode.STATUS_KONFLIKT);
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Verwaltungsvorgang nicht geklärt", e);
        }
    }

    private static boolean protokolliertesZiel(Connection verbindung, String schema, Vorgang vorgang)
            throws SQLException {
        String sql = "select 1 from " + schema + ".zugriff_protokoll where details->>'vorgangId' = ? "
                + "and details->>'phase' = 'UNKLAR' and details->>'ziel' = ? "
                + "and aktion in (" + VORGAENGE + ") limit 1";
        try (PreparedStatement abfrage = verbindung.prepareStatement(sql)) {
            abfrage.setString(1, vorgang.id().toString());
            abfrage.setString(2, vorgang.ziel().orElseThrow().toString());
            try (ResultSet zeile = abfrage.executeQuery()) {
                return zeile.next();
            }
        }
    }

    private static Optional<Entscheid> entscheidLesen(Connection verbindung, String schema, UUID vorgangId)
            throws SQLException {
        String sql = "select details->>'phase' from " + schema + ".zugriff_protokoll "
                + "where aktion = ? and details->>'vorgangId' = ? order by id desc limit 1";
        try (PreparedStatement abfrage = verbindung.prepareStatement(sql)) {
            abfrage.setString(1, AKTION);
            abfrage.setString(2, vorgangId.toString());
            try (ResultSet zeile = abfrage.executeQuery()) {
                if (!zeile.next()) {
                    return Optional.empty();
                }
                return Optional.of(switch (zeile.getString(1)) {
                    case "ABGESCHLOSSEN" -> Entscheid.ABGESCHLOSSEN;
                    case "FEHLGESCHLAGEN" -> Entscheid.VERWORFEN;
                    default -> throw new IllegalStateException("Ungültiger protokollierter Klärungsentscheid");
                });
            }
        }
    }

    private static Vorgang vorgang(ResultSet zeile) throws SQLException {
        String art = zeile.getString("art");
        String ziel = zeile.getString("ziel");
        String rolle = zeile.getString("rolle");
        Optional<Rolle> rolleNeu;
        try {
            rolleNeu = rolle == null ? Optional.empty()
                    : Optional.of(Rolle.valueOf(rolle.toUpperCase(java.util.Locale.ROOT)));
        } catch (IllegalArgumentException e) {
            rolleNeu = Optional.empty();
        }
        return new Vorgang(zeile.getObject("vorgang_id", UUID.class), zeile.getString("phase"),
                verwaltungsvorgang(art),
                ziel == null ? Optional.empty() : Optional.of(UUID.fromString(ziel)),
                rolleNeu,
                zeile.getBoolean("vier_augen_antrag"),
                Optional.ofNullable(zeile.getTimestamp("seit")).map(Timestamp::toInstant)
                        .orElseThrow(() -> new IllegalStateException("Vorgangszeit fehlt")));
    }

    private static Optional<ProtokollDetails.Verwaltungsvorgang> verwaltungsvorgang(String art) {
        if (art == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(ProtokollDetails.Verwaltungsvorgang.valueOf(art));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    private String schema(MandantCode mandant) {
        String schema = mandanten.aktivesSchema(mandant).filter(mandant.schema()::equals)
                .orElseThrow(() -> new FachFehler(Fehlercode.MANDANT_FEHLT));
        if (!SCHEMA.matcher(schema).matches()) {
            throw new IllegalStateException("Mandantenschema ungültig");
        }
        return schema;
    }
}
