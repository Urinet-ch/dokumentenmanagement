# KBOCRFLAKE: Befund OCR-Test

## Stand 14.12.2026

Die Ursache des Fehlers in `OcrMyPdfAdapterTest.arbeitsfassungenDerHandyErfassungWerdenSeitenEinesPdfa`
ist nicht nachgewiesen. Im ersten Versuch des CI-Laufs 49293284817 scheiterte die Methode
während `ocrmypdf` an einer Prüfung des Werkzeugdienstes. Der zweite Versuch war grün.

Auf dem Stand `d145b6d92` wurden 20 vollständige Klassenläufe mit
`mvn -B -ntp -Dtest=OcrMyPdfAdapterTest test` ausgeführt: 17 waren grün, drei endeten mit
Fehlern in anderen Methoden während `ocrmypdf`. Ein Lauf überschritt sich zeitlich mit
`WerkzeugstarterTest`; diese Klasse war grün. Die ursprüngliche Meldung trat in den
20 Läufen nicht auf.

In 95 zusätzlichen, zeitweise instrumentierten Aufrufen von je zwei Testmethoden traten
zwei Fehler mit anderen Meldungen auf. Die ursprüngliche Meldung trat auch dabei nicht auf.
Eine synthetische Probe konnte eine gleichlautende Meldung durch eine Zustandsänderung
während der Prüfung erzeugen; ob dies im CI-Lauf geschah, ist offen. Die Instrumentierung
wurde entfernt; weder Produktivcode noch Assertions wurden geändert.

## Kann-Liste

- Den Zeitpunkt und den Zustand der Prüfung bei einem erneuten Auftreten ohne Inhalte
  der verarbeiteten Dateien erfassen und mit dem CI-Fehler vergleichen.
- Den Lebenszyklus kurzlebiger Arbeitsdateien während `ocrmypdf` mit deterministisch
  synchronisierten Tests untersuchen; bestehende Prüfungen beibehalten.
- Erst nach Nachweis der Ursache eine Korrektur und einen passenden Regressionstest
  ergänzen. Ein längeres Timeout allein behebt den Befund nicht.

Offen für Fabian: nichts.

## KBOCRFLAKE2, 14.12.2026

Der Zusammenhang mit dem CI-Fehler bleibt **offen**. Die weitere Untersuchung liefert
keinen Nachweis, welche Zustandsänderung im fehlgeschlagenen Lauf tatsächlich eintrat.
Deshalb werden weder Produktivcode noch bestehende Assertions geändert.

`OcrMyPdfAdapter` erstellt je Verarbeitung ein eigenes Laufverzeichnis und entfernt es
erst nach der Verwertung oder bei einem Fehler. Der Werkzeugdienst prüft dieses
Verzeichnis vor dem Werkzeugstart, während des laufenden Prozesses und nach dessen Ende.
Seine Sperre gilt pro Dienstinstanz. `OcrMyPdfAdapterTest` startet seinen eigenen Dienst;
die HEIC-Probe verwendet einen zweiten Dienst mit eigenem Verzeichnis und beendet ihn vor
dem Aufräumen. `WerkzeugstarterTest` nutzt ein anderes Verzeichnis, startet die Werkzeuge
direkt und räumt nur seinen eigenen Lauf auf. Der Testadapter verwendet feste
Klassenverzeichnisse: Mehrere gleichzeitige Ausführungen derselben Klasse teilen sie;
für eine solche Überschneidung im betroffenen CI-Lauf liegt kein Nachweis vor.

Vier lokal mit Ereignissen synchronisierte synthetische Proben (Python 3.12.16 auf macOS)
untersuchten den Ablauf. Die Synchronisation griff an den Prüfstellen ein; beim simulierten
Werkzeuglauf ersetzte ein Test-Doppel den Prozess:
Das Aufräumen eines anderen Laufverzeichnisses störte die Prüfung nicht. Eine nach der
Eingabeprüfung entfernte Datei war bei der späteren Nutzung nicht mehr vorhanden. Ein
gezielter Zustandswechsel während der Arbeitsbereichsprüfung führte zu einer Ablehnung;
dies wurde sowohl direkt als auch während eines simulierten Werkzeuglaufs ausgelöst.
Die Proben zeigen mögliche Abläufe, nicht deren Auftreten beim echten OCR-Lauf oder im
CI-Fehler. Die vorhandenen Tests `WerkzeugDienstTest` liefen lokal erfolgreich; ein
Linux-spezifischer Test wurde auf macOS übersprungen.

Eine ergänzende Untersuchung im Werkzeugcontainer war hier nicht möglich, weil der
Containerstart für die Inspektion keine Freigabe erhielt. Für einen Ursachenbeleg muss
der Zustand bei einem echten Wiederauftreten mit der CI-Meldung verglichen werden, ohne
Dateiinhalte zu protokollieren.

Offen für Fabian: nichts.
