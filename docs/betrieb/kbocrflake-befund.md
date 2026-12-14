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
