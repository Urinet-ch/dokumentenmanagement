package ch.urinet.archiv.mandant.adapter.out.persistence;

import liquibase.Contexts;
import liquibase.Liquibase;
import liquibase.changelog.ChangeSet;
import liquibase.changelog.DatabaseChangeLog;
import liquibase.changelog.filter.ChangeSetFilter;
import liquibase.changelog.filter.ContextChangeSetFilter;
import liquibase.changelog.filter.DbmsChangeSetFilter;
import liquibase.database.Database;
import liquibase.database.DatabaseFactory;
import liquibase.database.jvm.JdbcConnection;
import liquibase.exception.PreconditionFailedException;
import liquibase.precondition.core.PreconditionContainer;
import liquibase.resource.ClassLoaderResourceAccessor;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Prüft mit der Laufzeitverbindung, ob alle Changesets des gebauten Artefakts protokolliert sind. */
final class LiquibaseChangelogPruefung {

    private static final Pattern MANDANTEN_SCHEMA = Pattern.compile("^m_[a-z0-9_]+$");

    private LiquibaseChangelogPruefung() {
    }

    static void pruefen(Connection verbindung, String schema, String changelog, String kontexte) throws SQLException {
        if (!schema.equals("public") && !MANDANTEN_SCHEMA.matcher(schema).matches()) {
            throw new IllegalArgumentException("Ungültiges Schema für Liquibase-Prüfung");
        }
        String tabelle = schema + ".databasechangelog";
        try (PreparedStatement vorhanden = verbindung.prepareStatement("select to_regclass(?)")) {
            vorhanden.setString(1, tabelle);
            try (ResultSet ergebnis = vorhanden.executeQuery()) {
                if (!ergebnis.next() || ergebnis.getString(1) == null) {
                    throw new IllegalStateException("Liquibase-Stand in Schema " + schema
                            + " fehlt; archiv datenbank migrieren ausführen");
                }
            }
        }

        try {
            Database datenbank = DatabaseFactory.getInstance()
                    .findCorrectDatabaseImplementation(new JdbcConnection(verbindung));
            datenbank.setDefaultSchemaName(schema);
            datenbank.setLiquibaseSchemaName(schema);
            DatabaseChangeLog artefakt = new Liquibase(changelog,
                    new ClassLoaderResourceAccessor(LiquibaseChangelogPruefung.class.getClassLoader()), datenbank)
                    .getDatabaseChangeLog();
            Contexts laufzeitKontexte = new Contexts(kontexte);
            ChangeSetFilter dbmsFilter = new DbmsChangeSetFilter(datenbank);
            ChangeSetFilter kontextFilter = new ContextChangeSetFilter(laufzeitKontexte);
            Map<Eintrag, ChangeSet> erwartet = new HashMap<>();
            artefakt.getChangeSets().stream()
                    .filter(aenderung -> istAusfuehrbar(aenderung, dbmsFilter, kontextFilter))
                    .forEach(aenderung -> erwartet.put(
                            new Eintrag(aenderung.getId(), aenderung.getAuthor(), aenderung.getFilePath()), aenderung));

            Set<Eintrag> ausgefuehrt = new HashSet<>();
            try (PreparedStatement abfrage = verbindung.prepareStatement(
                    "select id, author, filename from " + tabelle);
                 ResultSet zeilen = abfrage.executeQuery()) {
                while (zeilen.next()) {
                    ausgefuehrt.add(new Eintrag(zeilen.getString(1), zeilen.getString(2), zeilen.getString(3)));
                }
            }
            Set<Eintrag> fehlend = new HashSet<>(erwartet.keySet());
            fehlend.removeAll(ausgefuehrt);
            for (Eintrag eintrag : Set.copyOf(fehlend)) {
                ChangeSet aenderung = erwartet.get(eintrag);
                PreconditionContainer bedingungen = aenderung.getPreconditions();
                if (bedingungen != null && bedingungen.getOnFail() == PreconditionContainer.FailOption.CONTINUE) {
                    try {
                        bedingungen.check(datenbank, artefakt, aenderung, null);
                    } catch (PreconditionFailedException e) {
                        fehlend.remove(eintrag);
                    }
                }
            }
            if (!fehlend.isEmpty()) {
                throw new IllegalStateException("Liquibase-Stand in Schema " + schema + " ist unvollständig: "
                        + fehlend.size() + " Changeset(s) fehlen; archiv datenbank migrieren ausführen");
            }
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("Liquibase-Stand in Schema " + schema
                    + " kann nicht mit dem Laufzeit-Changelog verglichen werden", e);
        }
    }

    static boolean istAusfuehrbar(ChangeSet aenderung, ChangeSetFilter dbmsFilter, ChangeSetFilter kontextFilter) {
        return dbmsFilter.accepts(aenderung).isAccepted() && kontextFilter.accepts(aenderung).isAccepted();
    }

    private record Eintrag(String id, String autor, String datei) {
    }
}
