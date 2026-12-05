package ch.urinet.archiv.ki.adapter.out.persistence;

import ch.urinet.archiv.dokument.application.DokumentVerarbeitungPort;
import ch.urinet.archiv.dokument.domain.DokumentStatus;
import ch.urinet.archiv.ki.application.SteuerNachlaufPort;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.Auftrag;
import ch.urinet.archiv.verarbeitung.application.SteuerKiNachlaufHandler;
import ch.urinet.archiv.verarbeitung.domain.AuftragFehler;
import io.agroal.api.AgroalDataSource;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Liest ausdrücklich gewählte archivierte Belege im aktuellen Mandantenschema, einschliesslich Bestandsimporten. */
@ApplicationScoped
public class PanacheSteuerNachlaufPort implements SteuerNachlaufPort {

    private final DokumentVerarbeitungPort dokumente;
    private final Instance<AgroalDataSource> datenquelle;

    @Inject
    public PanacheSteuerNachlaufPort(DokumentVerarbeitungPort dokumente, Instance<AgroalDataSource> datenquelle) {
        this.dokumente = dokumente;
        this.datenquelle = datenquelle;
    }

    PanacheSteuerNachlaufPort(DokumentVerarbeitungPort dokumente) {
        this(dokumente, null);
    }

    @Override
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
                boolean budget = AuftragFehler.lesen(zeile.getString("fehler"))
                        .map(fehler -> fehler.art().equals("budget_erschoepft")).orElse(false);
                String status = budget ? "BUDGET_ERSCHOEPFT" : zeile.getString("status");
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
