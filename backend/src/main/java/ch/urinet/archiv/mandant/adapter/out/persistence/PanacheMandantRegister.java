package ch.urinet.archiv.mandant.adapter.out.persistence;

import ch.urinet.archiv.mandant.application.MandantAbbauRegister;
import ch.urinet.archiv.mandant.application.MandantFehler;
import ch.urinet.archiv.mandant.application.MandantRegister;
import ch.urinet.archiv.mandant.domain.Geschaeftsjahresende;
import ch.urinet.archiv.mandant.domain.Mandant;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.mandant.domain.MandantVerwaltungsrollen;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.control.ActivateRequestContext;
import jakarta.transaction.Transactional;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Register in {@code public.mandant}; auch beim Start und im Admin-Kommando, darum mit eigenem Request-Kontext
 * (Tenant-Resolver). Gelesen wird über Hibernate mit der App-Rolle; Eintragen, Aktivieren und Abbau schreiben über die
 * Eigentümer-Verbindung, weil die App-Rolle im Register nur Einstellungen ändern darf (Changeset 047, design.md
 * «Mandant»).
 */
@ApplicationScoped
@ActivateRequestContext
public class PanacheMandantRegister implements MandantRegister, MandantAbbauRegister {

    private final EigentuemerVerbindung eigentuemer;

    public PanacheMandantRegister(EigentuemerVerbindung eigentuemer) {
        this.eigentuemer = eigentuemer;
    }

    @Override
    @Transactional
    public boolean existiert(MandantCode code) {
        return MandantEintrag.findById(code.wert()) != null;
    }

    @Override
    public void eintragen(Mandant mandant) {
        try (Connection verbindung = eigentuemer.oeffnen(); PreparedStatement einfuegen = verbindung.prepareStatement(
                "insert into public.mandant (code, name, schema_name, bucket, geschaeftsjahr_ende, verwaltung_rollen, "
                        + "aktiv) values (?, ?, ?, ?, ?, ?, ?)")) {
            einfuegen.setString(1, mandant.code().wert());
            einfuegen.setString(2, mandant.name());
            einfuegen.setString(3, mandant.schema());
            einfuegen.setString(4, mandant.bucket());
            einfuegen.setString(5, mandant.geschaeftsjahresende().wert());
            einfuegen.setArray(6, verbindung.createArrayOf("text", mandant.verwaltungsrollen().alsArray()));
            einfuegen.setBoolean(7, mandant.aktiv());
            einfuegen.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Mandant " + mandant.code().wert() + " nicht eingetragen", e);
        }
    }

    @Override
    @Transactional
    public List<Mandant> aktive() {
        return MandantEintrag.<MandantEintrag>list("aktiv = true order by code").stream()
                .map(PanacheMandantRegister::ausEintrag)
                .toList();
    }

    @Override
    @Transactional
    public List<ManifestMandant> fuerManifestplanung() {
        return MandantEintrag.<MandantEintrag>list("aktiv = true or (deaktiviertAm is not null "
                        + "and vollexportBestaetigt is not null and abbauAbgeschlossen = false) order by code").stream()
                .map(e -> new ManifestMandant(ausEintrag(e),
                        Optional.ofNullable(e.deaktiviertAm).map(OffsetDateTime::toInstant)))
                .toList();
    }

    @Override
    @Transactional
    public Optional<Mandant> inProvisionierung(MandantCode code) {
        MandantEintrag eintrag = MandantEintrag.findById(code.wert());
        if (eintrag == null || !inProvisionierung(eintrag)) {
            return Optional.empty();
        }
        return Optional.of(ausEintrag(eintrag));
    }

    @Override
    public void aktivieren(MandantCode code) {
        if (aendern("update public.mandant set aktiv = true where code = ? and not aktiv and deaktiviert_am is null "
                + "and vollexport_bestaetigt is null and not abbau_abgeschlossen", code) != 1) {
            throw new IllegalStateException("Mandant nicht in Provisionierung: " + code.wert());
        }
    }

    private static boolean inProvisionierung(MandantEintrag eintrag) {
        return !eintrag.aktiv && eintrag.deaktiviertAm == null && eintrag.vollexportBestaetigt == null
                && !eintrag.abbauAbgeschlossen;
    }

    static Mandant ausEintrag(MandantEintrag eintrag) {
        MandantCode code = new MandantCode(eintrag.code);
        if (!code.schema().equals(eintrag.schemaName)) {
            throw new MandantFehler(MandantFehler.Grund.SCHEMA_ABWEICHUNG,
                    "Schema im Register stimmt nicht mit dem Mandant-Code überein; Start abgebrochen (Mandant "
                            + code.wert() + ")");
        }
        return new Mandant(code, eintrag.name, eintrag.schemaName, eintrag.bucket,
                new Geschaeftsjahresende(eintrag.geschaeftsjahrEnde), eintrag.aktiv,
                new MandantVerwaltungsrollen(List.of(eintrag.verwaltungRollen)));
    }

    @Override
    @Transactional
    public Optional<Instant> erstellt(MandantCode code) {
        MandantEintrag eintrag = MandantEintrag.findById(code.wert());
        return eintrag == null ? Optional.empty() : Optional.of(eintrag.erstellt.toInstant());
    }

    @Override
    @Transactional
    public Optional<MandantAbbauRegister.Status> status(MandantCode code) {
        MandantEintrag eintrag = MandantEintrag.findById(code.wert());
        if (eintrag == null) {
            return Optional.empty();
        }
        Mandant mandant = ausEintrag(eintrag);
        return Optional.of(new MandantAbbauRegister.Status(mandant,
                Optional.ofNullable(eintrag.deaktiviertAm).map(OffsetDateTime::toInstant),
                Optional.ofNullable(eintrag.vollexportBestaetigt), eintrag.abbauAbgeschlossen));
    }

    /**
     * Deaktiviert einen aktiven Mandanten in einer Anweisung; ist er schon inaktiv, gilt das als Erfolg, wenn derselbe
     * Vollexport bestätigt ist (Wiederholung des Abbaus).
     */
    @Override
    public boolean deaktivieren(MandantCode code, UUID vollexportId, Instant jetzt, String wer, String grund) {
        try (Connection verbindung = eigentuemer.oeffnen();
             PreparedStatement aendern = verbindung.prepareStatement("update public.mandant set aktiv = false, "
                     + "deaktiviert_am = ?, vollexport_bestaetigt = ?, abbau_wer = ?, abbau_grund = ? "
                     + "where code = ? and aktiv");
             PreparedStatement lesen = verbindung.prepareStatement(
                     "select vollexport_bestaetigt from public.mandant where code = ?")) {
            aendern.setObject(1, OffsetDateTime.ofInstant(jetzt, ZoneOffset.UTC));
            aendern.setObject(2, vollexportId);
            aendern.setString(3, wer);
            aendern.setString(4, grund);
            aendern.setString(5, code.wert());
            if (aendern.executeUpdate() == 1) {
                return true;
            }
            lesen.setString(1, code.wert());
            try (ResultSet zeile = lesen.executeQuery()) {
                return zeile.next() && vollexportId.equals(zeile.getObject(1, UUID.class));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Mandant " + code.wert() + " nicht deaktiviert", e);
        }
    }

    @Override
    public boolean abschliessen(MandantCode code) {
        return aendern("update public.mandant set abbau_abgeschlossen = true where code = ? and not aktiv "
                + "and deaktiviert_am is not null and vollexport_bestaetigt is not null", code) == 1;
    }

    private int aendern(String sql, MandantCode code) {
        try (Connection verbindung = eigentuemer.oeffnen(); PreparedStatement aendern = verbindung.prepareStatement(sql)) {
            aendern.setString(1, code.wert());
            return aendern.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Register für Mandant " + code.wert() + " nicht geändert", e);
        }
    }
}
