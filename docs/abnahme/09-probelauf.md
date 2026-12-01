# Abnahme: Synthetischer Probelauf (Spec 09, Req 2.9 und 16.1)

Dieser Bericht wird nach dem manuellen Probelauf durch Fabian ausgefüllt. Er
enthält keine echten Belege, keine Betriebsadressen und keine Zugangsdaten.
Der Probestapel und die 100-Seiten-Speicherprobe werden mit
`tools/probelauf/` ausserhalb des Repositorys erzeugt.

## Ablauf

1. Generator gemäss `tools/probelauf/README.md` ausführen und `probestapel.pdf`
   sowie `erwartung.json` auf Papier im Format A4 drucken.
2. 20 Blatt beidseitig auflegen und im Testmandanten mit dem Profil «Archiv
   Stapel» einlesen. Keine echten Belege verwenden.
3. Im Stapelprotokoll den Export für diesen synthetischen Stapel erzeugen.
   Falls kein JSON-Export verfügbar ist, die Daten in das Format aus
   `tools/probelauf/README.md` übertragen.
4. Protokoll mit dem mitgelieferten Vergleichswerkzeug gegen
   `erwartung.json` prüfen. Gate nur dann als erfüllt dokumentieren, wenn die
   erwarteten Dokumente, Seiten, Arten, Ordnerhinweise und die Seitenbilanz
   übereinstimmen.
5. Für Req 2.9 die generierte `speicherprobe-100-seiten.pdf` im Testsystem
   seitenweise analysieren lassen. Maximalen Speicherverbrauch mit einem
   verfügbaren Messwerkzeug erfassen; Befehl und Messort nur generisch
   dokumentieren. Mit dem für die API geltenden Speicherbudget vergleichen.
6. Bericht ohne Beleginhalte und Betriebsdetails abschliessen.

## Ergebnis

| Prüfung | Erwartung | Ergebnis / Messwert | Nachweis |
| --- | --- | --- | --- |
| Probestapel: 20 Blatt / 40 Seiten | 20 / 40 |  |  |
| Trennblätter | 5, davon 2 mit Art |  |  |
| Ordner-Deckblatt | 1 |  |  |
| Dokumente und Seitenbereiche | gemäss `erwartung.json` |  |  |
| Seitenbilanz: gescannt | 40 |  |  |
| Seitenbilanz: übernommen | 14 |  |  |
| Seitenbilanz: verworfen | 26 |  |  |
| Knapp leere Seiten | Seite 8, genau 1 |  |  |
| Vergleichswerkzeug | Gate Probelauf erfüllt |  |  |
| 100-Seiten-Speicherprobe | innerhalb des API-Speicherbudgets |  |  |
| Gate Probelauf | erfüllt / nicht erfüllt |  |  |
| Datum |  |  |  |
| Testmandant (Kennung) | synthetischer Testmandant |  |  |
| Speichermessung (Werkzeug / Ort generisch) |  |  |  |
| Maximaler Speicherverbrauch |  |  |  |
| Abweichungen / Bemerkungen |  |  |  |
| Abgenommen durch | Fabian |  |  |
