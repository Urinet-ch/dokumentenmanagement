# Suche und Listen mit grossem Bestand

## Messaufbau

Die Messung verwendet ausschliesslich synthetische Daten in der wegwerfbaren
PostgreSQL-Testdatenbank von Quarkus Dev Services. Der eigens dafür aktivierte
Leistungstest ist im normalen Testlauf deaktiviert. Er legt 20'000 Dokumente mit
Volltext, Klassifikationen, Partnern und Finanzdaten an, führt `ANALYZE` aus und
erhebt die Pläne mit `EXPLAIN (ANALYZE, BUFFERS)`.

Die erfassten Abfragen decken Volltextsuche und Filter, Dokumentliste,
Eingangskorb, Fristen, Datei-Dubletten und die aktive `EINDEUTIG`-Regel ab.
Die konkreten Laufzeiten, Blockzahlen und Scans stehen nach dem Messlauf in der
folgenden Tabelle.

| Abfrage | Dauer | gelesene Blöcke | Seq Scan auf grosser Tabelle |
| --- | ---: | ---: | --- |
| Messung ausstehend | — | — | — |

## Ergebnis und Änderungen

Noch nicht gemessen.

## Offen

Noch keine.
