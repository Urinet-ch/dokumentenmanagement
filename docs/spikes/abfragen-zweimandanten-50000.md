# Leseabfragen mit 50'000 synthetischen Dokumenten

## Aufbau und Grenzen

Am 31.12.2026 auf Stand `271da82320529bce419ce033cce67eebea7df9c4` gemessen:
PostgreSQL 17.12 aus `pgvector/pgvector:0.8.7-pg17-trixie` in einem isolierten
Docker-Container auf einem Apple M5 Max; Docker meldete 12 CPUs und rund 31.3 GiB
Speicher. Keine parallele Last wurde gezielt erzeugt. Die Messdatenbank und ihr
anonymes Volume wurden anschliessend entfernt.

Zwei Mandanten enthielten je 25'000 Dokumente, 500 Kontakte, 25'000 Originaldatei-
und rund 25'000 Protokolleinträge sowie 100 synthetische Quellen mit je einem
Lauf. Ein Mandant hatte zusätzlich sechs vorhandene Seed-Quellen. Der Bestand
folgte dem Generator `tools/last/bestand.py`: durchschnittlich 1'500 Zeichen
Volltext, 5 % mit über 20'000 Zeichen, ein Drittel mit Finanzdaten. Je 3'750
Dokumente lagen in einem der drei Eingangskorb-Status. Dokumente im Eingangskorb
waren in dieser künstlichen Verteilung bereits bestätigt; die Verteilung und
leere Nebentabellen bilden nicht alle Produktionsfälle ab. Die beiden Mandanten
wurden über die Anwendung provisioniert; die Bucketerstellung war für diese
reine Datenbankmessung durch einen Stub ersetzt. Nach dem Befüllen erfolgte
`VACUUM ANALYZE` der betroffenen Tabellen.

Gegenüber dem Generator wurde dessen einzelner 50'000er-Bestand auf zwei
Mandanten mit je 25'000 Dokumenten verteilt. Der Generator erzeugt nur
Dokumente und Finanzdaten; für diese Messung kamen Kontakte, Originaldateien,
Protokolleinträge und Quellen mit je einem Lauf hinzu, bei einem Mandanten auch
die Seed-Quellen. Zudem wurden die Dokumente auf drei Eingangskorb-Status
verteilt statt alle als `ARCHIVIERT` anzulegen.

Gemessen wurde jeweils ein Aufwärmlauf und danach dreimal
`EXPLAIN (ANALYZE, BUFFERS)` ohne parallele Anfragen und mit abgeschaltetem
JIT. Die Werte sind PostgreSQL-Ausführungszeiten, keine HTTP-Antwortzeiten.
Suche und Liste nutzten das von `PanacheDokumentSuche.sql` erzeugte SQL für
einen Inhaber, Seite 0 mit 20 Treffern; der Begriff «Rechnung» traf je 1'786
Dokumente im Suchindex. Die übrigen SQL-Abfragen entsprechen den jeweiligen
Lesewegen; die Eingangskorb-Seite enthält Dokumentzeilen, nicht die separat
geladenen Finanz- und Vertragsdaten. Startseite und Quellenregister messen die
Konfigurations- beziehungsweise Registerabfrage, nicht sämtliche weiteren
Anfragen der Oberfläche. Das Protokoll misst Seite und Zählung ohne Filter.
Vollständigkeit umfasst die drei einzelnen Zählungen des Bestands.

## Ergebnisse

Die drei Werte je Zelle sind die aufeinanderfolgenden Messungen in Millisekunden,
nicht ein Mittelwert. `U` und `V` bezeichnen die beiden Mandanten; die
Planangaben sind verkürzt. Die Buffer-Spalte zeigt Treffer/gelesene Shared-Blöcke
des jeweils dritten Laufs für U und V.

| Abfrage | U: drei Läufe (ms) | V: drei Läufe (ms) | Plan in Kurzform | Shared-Blöcke U; V |
| --- | --- | --- | --- | --- |
| Liste | 34.622 / 31.804 / 32.468 | 24.320 / 23.791 / 23.849 | Seq Scan `dokument`, Sortierung und PK-Zugriffe | 3546/6671; 7094/0 |
| Volltext «Rechnung» | 4.110 / 3.866 / 3.791 | 3.623 / 3.529 / 3.645 | Bitmap Scan über `dokument_volltext_ix`, PK- und Finanzindex | 1909/0; 1928/0 |
| Eingangskorb: Seite | 4.634 / 4.146 / 4.174 | 5.154 / 4.856 / 5.145 | Index Scan `dokument_status_ix`, Sortierung | 3766/0; 3759/0 |
| Eingangskorb: Anzahl | 0.261 / 0.264 / 0.254 | 0.258 / 0.266 / 0.260 | Index Only Scan `dokument_status_ix` | 11/0; 11/0 |
| Startseite: Anpassung | 0.025 / 0.024 / 0.024 | 0.022 / 0.026 / 0.021 | Index Scan `startseite_anpassung_pk` | 2/0; 2/0 |
| Startseite: Elemente | 0.032 / 0.034 / 0.030 | 0.032 / 0.031 / 0.033 | Bitmap Scan `startseite_element_pk`; keine Elemente angelegt | 8/0; 8/0 |
| Quellenregister | 0.278 / 0.268 / 0.281 | 0.267 / 0.263 / 0.278 | Seq Scans `quelle` und `quelle_lauf`, Index für Ablehnungen | 210/0; 208/0 |
| Protokoll: Seite | 0.149 / 0.143 / 0.152 | 0.145 / 0.161 / 0.435 | Index Scan `zugriff_protokoll_zeit_ix`, lateraler Verzeichniszugriff | 117/0; 117/0 |
| Protokoll: Anzahl | 1.446 / 1.411 / 1.677 | 1.422 / 1.458 / 1.394 | Seq Scan `zugriff_protokoll` | 309/0; 309/0 |
| Vollständigkeit: Quellen | 0.031 / 0.032 / 0.032 | 0.037 / 0.034 / 0.031 | Seq Scan `quelle` | 5/0; 3/0 |
| Vollständigkeit: Stapel | 0.030 / 0.026 / 0.024 | 0.024 / 0.027 / 0.024 | Index Only Scan `stapel_status_ix`; kein Stapel angelegt | 2/0; 2/0 |
| Vollständigkeit: Eingang | 0.258 / 0.243 / 0.243 | 0.271 / 0.280 / 0.266 | Index Only Scan `dokument_status_ix` | 11/0; 11/0 |

Die Liste las bei U auch nach dem Aufwärmen viele Shared-Blöcke erneut, bei V
nicht. Ein Shared Read belegt nicht zwingend einen physischen Plattenzugriff,
weil der Betriebssystem-Cache mitwirken kann. Unterschiede zwischen den
Mandanten sind deshalb nicht ohne Weiteres auf die Mandantenkonfiguration
zurückzuführen.

## Einordnung und Vergleich

Spec 01, 14.3 verlangt für die Volltextsuche unter anderem 50'000 Dokumente
**pro Mandant**, 500 Suchen mit Parallelität je Rolle, einen Lauf mit OCR und
die Messung auf Stufe B. Hier sind es 25'000 pro Mandant und drei einzelne
SQL-Läufe auf einem anderen Rechner. Die niedrigen SQL-Zeiten sind daher weder
ein p95 noch ein Nachweis oder eine Widerlegung des Ziels von einer Sekunde.
Auch die Hybrid-Suche nach Spec 02, 2.6 und vollständige Oberflächenaufrufe
wurden nicht gemessen.

Der Bericht zu #1907 (`suche-plan-grossbestand.md`) nennt bei 20'000 Dokumenten
in einem Mandanten 18.041 ms für die Liste, 1.612 ms für Volltext sowie
1.294/0.863 ms für Eingangskorb-Seite/-Anzahl. Das waren einzelne Messungen
mit anderer Datenverteilung und anderem Suchbegriff; insbesondere sind die
Zeiten nicht direkt als Skalierungsfaktoren oder Vorher/Nachher-Nachweis
vergleichbar. Für Startseite, Quellenregister, Protokoll und Vollständigkeit
enthält #1907 keine entsprechenden Werte.

Die Messung begründet keine sichere reine SQL-Umformulierung. Es wurde weder ein
Index noch ein Changeset angelegt. Die Scans der Liste und der Protokollzählung
sind mögliche Ansatzpunkte für eine spätere Untersuchung mit repräsentativer
Last; aus diesen Einzelmessungen folgt kein Schemaentscheid.
