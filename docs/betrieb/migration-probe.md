# Migration auf gefülltem Bestand proben

`tools/migration_probe.py` baut die Anwendung des letzten Deploy-Stands und des aktuellen Worktrees, migriert eine
lokale Wegwerf-Datenbank dazwischen und prüft danach den Rückweg auf den alten Anwendungscode sowie die erneute
Migration. Es verwendet keine Serververbindung, keine produktiven Zugangsdaten und keine echten Dokumente. Die
Probe ist manuell und nicht Teil der CI.

Voraussetzungen sind Docker, Java 25, Maven und ein lokaler Checkout mit dem Basis-Ref. Der letzte erfolgreiche
Deploy-Commit muss explizit angegeben werden; der Befehl hat absichtlich keinen Standard-Basis-Ref:

```sh
python3 tools/migration_probe.py \
  --base-ref LETZTER-DEPLOY-COMMIT \
  --dokumente-je-mandant 50000 \
  --protokollzeilen-je-mandant 500000 \
  --sperren-je-mandant 5
```

`LETZTER-DEPLOY-COMMIT` ist durch den konkreten Commit des letzten erfolgreichen Deploys zu ersetzen. Die Probe
startet ausschliesslich einen kurzlebigen PostgreSQL-Container, der nur an `127.0.0.1` veröffentlicht wird. Der
Container wird nach Erfolg oder Fehler entfernt. Die Datenbank wird zuerst vom Basisstand migriert und erhält
synthetische Zeilen in zwei Mandantenschemas: standardmässig 10'000 Dokumente, 500'000 Zugriffsprotokolleinträge,
pro Mandant 1'000 Chat-Gespräche mit zusammen 100'000 Nachrichten, 100'000 Zeilen je der vier mit Changeset 262
geänderten Tabellen sowie fünf Klassifizierungssperren.
Mit `--dokumente-je-mandant`, `--protokollzeilen-je-mandant` und `--sperren-je-mandant` lassen sich Dokumente,
Protokolleinträge und Sperren anpassen; mindestens 10'000 Dokumente je Mandant sind erforderlich. Die vier
Manifesttabellen erhalten jeweils 100'000 Zeilen, soweit die vorhandenen Fremdschlüssel dies zulassen; die Probe
bricht ab, wenn diese Menge nicht erreicht wird.

Gespräche und Nachrichten enthalten ausschliesslich synthetische Texte. Sie werden mit den Pflichtfeldern aus
Changeset `027-chat` angelegt; spätere Spalten, insbesondere `wiederholung_id`, werden nicht vorausgesetzt. Die Probe
prüft die erwarteten Chat-Mengen direkt nach dem Einfügen und nimmt beide Tabellen in die Zeilenzahlen vor und nach
der Migration sowie nach dem Rückweg auf.

Klassifizierungssperren werden nach der Baseline-Migration eingefügt, wenn Changeset 253 die Tabelle bereits
angelegt hat. Fehlt die Tabelle noch, fügt die Probe sie nach der Vorwärtsmigration ein. So wird nur in bereits
vorhandenen Tabellen vor der Migration ein Bestand simuliert.

Während der Vorwärtsmigration führt ein temporärer Quarkus-Test Liquibase-Updates einzeln aus und erfasst je
Changeset die Dauer des Update-Aufrufs. Für `ALTER TABLE` wird `AccessExclusiveLock` aus dem SQL abgeleitet;
andere Sperren werden während des Aufrufs periodisch aus `pg_locks` beobachtet und sind keine Garantie, dass die
stärkste Sperre erfasst wurde. Pro Schema wird zusätzlich ein Liquibase-Aufruf ohne ausstehende Changesets als
Leerlaufwert gemessen.

Der Abgleich mit vorhandenen Mandanten-Migrationen bestätigt die Ableitung für `250-stapel-dateiname`
(Spalte und Constraint), `254-klassifizierung-ohne-ergebnis` und `255-chat-budget-alarm-schluessel` (Constraints)
sowie `262-manifest-append-only` (Spalten und Constraint). Für diese SQL-Änderungen weist der Bericht
`AccessExclusiveLock` mit `sperre_herleitung: SQL` aus; das ist eine Ableitung aus der Anweisung, keine
Laufzeit-Stichprobe. Andere Änderungstypen, etwa über Liquibase-XML beschriebene Operationen, werden während der
Migration aus `pg_locks` erfasst. Der Test `tools/tests/test_migration_probe.py` prüft die genannten vorhandenen SQL-
Changesets gegen die Ableitung.

Die JSON-Ausgabe enthält Ref-Namen, Zeilenzahlen, Laufzeiten, Sperrherleitung und Leerlaufwerte; sie enthält keine
Dokumentinhalte. Die Probe prüft ausserdem Prüfsummen gemeinsamer Spalten vor und nach Vorwärtsmigration,
Rückweg und Wiederholung. Abweichende Bestandszeilen, fehlende Zieldaten, ein fehlgeschlagener Migrationslauf
oder eine nicht idempotente erneute Migration beenden den Befehl mit Fehlercode 1.
