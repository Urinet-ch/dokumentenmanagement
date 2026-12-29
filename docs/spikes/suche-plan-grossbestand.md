# Suche und Listen mit grossem Bestand

## Messaufbau

Die Messung verwendet ausschliesslich synthetische Daten in der wegwerfbaren
PostgreSQL-Testdatenbank von Quarkus Dev Services. Der eigens dafür aktivierte
Leistungstest ist im normalen Testlauf deaktiviert. Er legt 20'000 Dokumente mit
Volltext, Klassifikationen, Partnern und Finanzdaten an, führt `ANALYZE` aus und
erhebt die Pläne mit `EXPLAIN (ANALYZE, BUFFERS)`.

Die erfassten Abfragen decken Volltextsuche und Filter, Dokumentliste,
Eingangskorb, Fristen, Datei-Dubletten und die aktive `EINDEUTIG`-Regel ab.
Für «Dubletten-Kandidaten» wird das SQL aus `PanacheDublettenRepository`
verwendet.
Die Tabelle zeigt die gemessene Dauer und PostgreSQL-Shared-Blöcke
(Treffer/Reads); Scans nennen Sequential Scans auf den grossen Tabellen.
Ausgeführt wurde:

```sh
mvn -Dtest=SuchePlanLeistungTest -Dsuche-plan=true \
  -Dquarkus.datasource.devservices.db-name=archiv_suche_plan test
```

| Abfrage | Dauer (ms) | Blöcke (Hit/Read) | Seq Scan auf grosser Tabelle |
| --- | ---: | ---: | --- |
| Volltextsuche | 1.612 | 938/0 | — |
| Filterkombination | 0.147 | 24/0 | — |
| Dokumentliste | 18.041 | 3236/0 | `dokument` |
| Eingangskorb, Seite | 1.294 | 2314/0 | — |
| Eingangskorb, Anzahl | 0.863 | 2314/0 | — |
| Offene Fristen | 3.761 | 3314/0 | `dokument` |
| Offene Fristen, temporärer Probeindex | 3.140 | 3116/9 | `dokument` |
| Datei-Dublette | 0.011 | 4/0 | — |
| Dubletten-Kandidaten | 5.395 | 3305/0 | `dokument_finanz`, `dokument` |
| `EINDEUTIG`-Regel, Seite | 2.444 | 3086/0 | — |

## Ergebnis und Änderungen

Die ungefilterte Volltextsuche las vorher alle Zeilen aus `dokument_finanz`
und hatte einen Sequential Scan auf dieser grossen Tabelle (2.887 ms,
1164/0 Blöcke). Die Suchabfrage berechnet die exakte Belegnummer-Relevanz nun
mit einer korrelierten `EXISTS`-Abfrage und schliesst den Finanz-Join im
Treffer-CTE aus, solange kein Finanzfilter ihn benötigt. Der abschliessende
Join für die sichtbaren Treffer bleibt bestehen; bei Betrags-, Richtungs- oder
Belegnummernfiltern wird der bisherige Join im Treffer-CTE beibehalten.

Im neuen Plan entfällt der Sequential Scan auf `dokument_finanz`; die Messung
ging auf 1.612 ms und 938/0 Blöcke zurück. Die Ergebnisprüfung für eine exakte
Belegnummer und die bestehenden Suchtests bleiben grün. Die übrigen
Abfragepläne rechtfertigten keine sichere reine SQL-Umschreibung. Die Scans
auf `dokument` bei ungefilterter Dokumentliste und Fristen bleiben bestehen.
Auch die Suche nach Dubletten-Kandidaten behält Sequential Scans auf
`dokument_finanz` und `dokument` (5.395 ms, 3305/0 Blöcke).
Der Nutzen der Abfrageänderung hängt stark vom Suchbegriff ab; im Review lag
er bei 20'000 Dokumenten zwischen 0 und 8 Prozent. Die einzelne Planmessung
ist keine allgemeine Beschleunigungszusage.

## Offen

Ein nur in der wegwerfbaren Testdatenbank angelegter Index
`dokument_finanz(faelligkeit, dokument_id)` senkte den Fristenplan von
3.761 ms und 3314/0 auf 3.140 ms und 3116/9 Blöcke. Der Sequential Scan auf
`dokument` blieb. Das ist ein kleiner, einmalig gemessener Vorteil; vor einem
Schemaentscheid müsste er mit wiederholten Läufen und repräsentativer
Produktionsverteilung bestätigt werden. Es wurde kein produktiver Index und
kein Changeset angelegt.
