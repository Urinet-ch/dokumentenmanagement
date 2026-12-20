# Flake-Bericht vom 16.12.2026

Stand: `origin/main` bei `f20748c5a2dea04cc5ffaed5d4ebab2b26e84bd1`; lokaler isolierter
Worktree, parallele Sitzungen in derselben Umgebung. Fünf aufeinanderfolgende
Backend-Läufe vom 15. bis 16.12.2026 mit `mvn verify`, ohne Änderungen an Anwendung
oder Tests. `FehlerInjektionTest` wurde auftragsgemäss ausgeschlossen; die übrige
reguläre Testauswahl einschliesslich des separaten Heap-Testlaufs blieb erhalten.

## Läufe

| Lauf | Dauer | Ergebnis | Tests inkl. übersprungene | Fehler | Übersprungen |
| --- | ---: | --- | ---: | ---: | ---: |
| 1 | 38:19 min | rot | 6901 | 1 | 9 |
| 2 | 33:44 min | rot | 6901 | 2 | 9 |
| 3 | 33:12 min | rot | 6901 | 1 | 9 |
| 4 | 34:11 min | grün | 6915 | 0 | 9 |
| 5 | 33:06 min | rot | 6901 | 1 | 9 |

Beim Start von Lauf 1 lief ein weiterer Maven-Lauf. Bei den übrigen Läufen war
jeweils zu Beginn und am Ende kein weiterer Maven-Lauf sichtbar; die Zeit
dazwischen wurde nicht durchgehend überwacht. Andere Sitzungen waren in der
Umgebung aktiv. Bei roten Läufen endete Maven nach der ersten Testphase; der
separate Heap-Testlauf und die späteren Verify-Schritte liefen dann nicht.
Lauf 4 umfasst zusätzlich 14 Heap-Tests und die Verify-Schritte.

## Rote Tests

| Test | Lauf | Meldung und Einordnung |
| --- | ---: | --- |
| `features/konfiguration/mandantenisolation.feature:18` | 1 | `VERARBEITUNG` statt `EINGANGSKORB`; zuvor Werkzeugdienst HTTP 400, `DATEI_ODER_ANFRAGE`. |
| `features/integration/mail-eingang.feature:77` | 2 | Nach 30 Sekunden noch `VERARBEITUNG`; zuvor Werkzeugdienst HTTP 400, `DATEI_ODER_ANFRAGE`. |
| `VerarbeitenOhneKiHandlerTest.ohneKiHandlerDirektInDenEingangskorb` | 2 | `VERARBEITUNG` statt `EINGANGSKORB`; zuvor Werkzeugdienst HTTP 400, `DATEI_ODER_ANFRAGE`. |
| `OcrMyPdfAdapterTest.arbeitsfassungenDerHandyErfassungWerdenSeitenEinesPdfa` | 3 | `OcrFehlgeschlagen`: Werkzeugdienst HTTP 400, `ARBEITSBEREICH_LINK`. |
| `features/produktivimport/dubletten.feature:6` | 5 | Ein Treffer erwartet, keiner vorhanden; zuvor Werkzeugdienst HTTP 400, `DATEI_ODER_ANFRAGE`. |

## Untersuchung

- **Werkzeugdienst:** In den Läufen 1 und 2 meldete der jeweilige lokale
  Testcontainer `werkzeug-dateifehler` mit `errno=EINVAL` bei der Dateiprüfung.
  Eine gezielte synthetische Fehler-Injektion an dieser Stelle ergibt dieselbe
  Diagnose und HTTP 400. Damit ist die Fehlerweitergabe im Produktcode
  nachvollzogen; wodurch das Betriebssystem `EINVAL` lieferte, ist nicht belegt.
  Die Diagnose ordnet nicht automatisch jeden gleichlautenden HTTP-Fehler
  derselben Ursache zu.
- **Gegenproben:** Ein zusätzlicher Lauf des zweiten Szenario-Shards und der
  beiden betroffenen Einzeltests war grün. Der Szenariofilter wurde dabei vom
  festen Shard-Runner ignoriert, weshalb statt der drei Szenarien der ganze Shard
  lief. Anschliessend führte der lokale Runner gezielt die drei Szenarien aus:
  Das Dubletten-Szenario war erneut rot mit HTTP 400 vor der fehlenden
  Trefferliste; die beiden anderen waren grün.
- **Reihenfolge und Zustand:** Der Fehler trat sowohl im grossen Shard als auch
  im gezielten Szenariolauf auf. Eine bestimmte frühere Testreihenfolge oder
  ein gemeinsamer Testzustand ist damit nicht als Ursache belegt.
- **Zeit und Last:** Beim Mail-Szenario lief die Wartezeit ab, nachdem der
  Verarbeitungsauftrag bereits fehlgeschlagen war. Eine zu knappe Zeitgrenze
  oder Docker-Last als alleinige Ursache ist nicht nachgewiesen; keine
  Zeitgrenze wurde angehoben.
- **Ports:** In den aufgeführten Fehlern wurde keine Bindungskollision gemeldet.
  Das allein schliesst andere Umgebungseinflüsse nicht aus.
- **Abweichende Werkzeugmeldung:** Beim OCR-Einzeltest aus Lauf 3 ist die genaue
  Ursache der Meldung `ARBEITSBEREICH_LINK` nicht nachgewiesen; der gezielte
  Einzeltest war grün.

## Offen

Die Herkunft von `EINVAL` und die abweichende Werkzeugmeldung sind weiter zu
untersuchen. Produktcode wurde auftragsgemäss nicht geändert; eine Ursache in
Tests oder Testhilfen konnte nicht belegt und daher nicht korrigiert werden.

## Nachtrag vom 18.12.2026: Histogrammtest

Im CI-Lauf 50218462905 fehlte beim Abruf des Histogramms die HTTP-Anfragemetrik;
gleichzeitig meldete die Metrik zwei aktive Anfragen. Der Test fragte die Metrik
unmittelbar nach der Antwort ab (`LastHistogrammeHttpTest`, bisher Zeilen 48–52).
Quarkus 3.40.2 erfasst die abgeschlossene Anfrage erst beim Rückruf
`VertxHttpServerMetrics.responseEnd`. Das belegt eine mögliche zeitliche Lücke;
der konkrete Ablauf wurde lokal nicht reproduziert.

Zwei isolierte Läufe und zwei Läufe der CI-Gruppe 3 waren vor der Änderung grün.
Der Test wartet nun begrenzt auf den Anstieg des passenden Anfragezählers und
prüft anschliessend weiterhin das Histogramm mit denselben Tags und derselben
Grenze. Ein isolierter Lauf und ein Lauf der Gruppe 3 waren danach ebenfalls
grün. Produktcode bleibt unverändert.
