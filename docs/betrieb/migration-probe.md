# Migration auf gefülltem Bestand proben

`tools/migration_probe.py` baut die Anwendung des letzten Deploy-Stands und des aktuellen Worktrees, migriert eine
lokale Wegwerf-Datenbank dazwischen und prüft danach den Rückweg auf den alten Anwendungscode sowie die erneute
Migration. Es verwendet keine Serververbindung, keine produktiven Zugangsdaten und keine echten Dokumente. Die
Probe ist manuell und nicht Teil der CI.

Voraussetzungen sind Docker, Java 25, Maven und ein lokaler Checkout mit dem Basis-Ref. Start im Repository:

```sh
python3 tools/migration_probe.py
```

Der Standard-Basis-Ref ist `v1.0.0`; mit `--base-ref <ref>` lässt sich ein anderer ausgelieferter Stand angeben.
Die Probe startet ausschliesslich einen kurzlebigen PostgreSQL-Container, der nur an `127.0.0.1` veröffentlicht wird.
Der Container wird nach Erfolg oder Fehler entfernt. Die Datenbank wird zuerst vom Basisstand migriert und erhält
synthetische Zeilen in zwei Mandantenschemas: standardmässig 10'000 Dokumente je Mandant, Protokolleinträge,
Stapel und KI-Verbrauch. Die Dokumentzahl je Mandant lässt sich mit `--dokumente-je-mandant` erhöhen, aber nicht
unter 10'000 setzen.

Während der Vorwärtsmigration führt ein temporärer Quarkus-Test Liquibase-Updates einzeln aus und erfasst je
Changeset die Laufzeit des Update-Aufrufs. Eine gleichzeitige Stichprobenmessung zählt erteilte und wartende
PostgreSQL-Sperren sowie gesperrte Relationen. Bei Changesets, die kürzer als das Messintervall laufen, kann es
keine Stichprobe geben; das bedeutet nicht, dass keine Sperre auftrat.

Die Tabelle `klassifizierung_sperre` wird erst mit Changeset 253 angelegt. Daher kann die Probe deren Beispieldaten
nicht vor dieser ersten Migration einfügen. Sie legt nach der Vorwärtsmigration synthetische Sperren an und prüft,
dass der Basisstand und die erneute Migration den Bestand unverändert lassen. Das ersetzt keine Probe eines späteren
Changesets, das bestehende Sperren verändert.

Die JSON-Ausgabe enthält die Ref-Namen, Zeilenzahlen, Laufzeiten und Sperren-Stichproben; sie enthält keine
Dokumentinhalte. Abweichungen zwischen den Zeilenzahlen, ein fehlgeschlagener Migrationslauf oder eine nicht
idempotente erneute Migration beenden den Befehl mit Fehlercode 1.
