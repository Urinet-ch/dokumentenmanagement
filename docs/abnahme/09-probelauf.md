# Abnahme: Synthetischer Probelauf (Spec 09, Req 2.9 und 16.1)

Dieser Bericht wird nach dem manuellen Probelauf durch Fabian ausgefüllt. Er
enthält keine echten Belege, keine Betriebsadressen und keine Zugangsdaten.
Der Probestapel und die 100-Seiten-Speicherprobe werden mit
`tools/probelauf/` ausserhalb des Repositorys erzeugt.
Die Schritt-für-Schritt-Anleitung steht in
`docs/betrieb/probelauf-synthetisch.md`.

## Ablauf

1. Generator gemäss `tools/probelauf/README.md` ausführen und `probestapel.pdf`
   auf A4 drucken. Die nachgebildeten Trennblatt- und Deckblattpaare an den
   erwarteten Seitenpositionen durch die Originalblätter aus `/trennblaetter`
   auf farbigem Papier ersetzen; diese Originale beidseitig verwenden.
2. Vor dem Scan sicherstellen, dass im Testmandanten die Dokumentart
   `QUITTUNG` aktiv ist. Den 20-Blatt-Stapel beidseitig mit dem Profil «Archiv
   Stapel» einlesen. Keine echten Belege verwenden.
3. Solange der Stapel noch den Status `GETRENNT` hat, das JSON des
   Stapelprotokolls mit `GET <API-BASIS-URL>/api/v1/stapel/<STAPEL-ID>`
   abrufen und als `stapelprotokoll.json` sichern; einen Export-Knopf gibt es
   nicht. Das API-Token aus der Datei
   `~/.config/urinet-archiv/token` (Rechte 600) lesen, nicht als
   Kommandozeilenargument oder Umgebungsvariable übergeben. `ARCHIV_TOKEN_DATEI`
   enthält nach Repo-Muster höchstens den Pfad zur Token-Datei. Ein Beispiel
   zum Abruf steht in `tools/probelauf/README.md`. Erst danach über Dokumente
   entscheiden.
4. Protokoll mit dem mitgelieferten Vergleichswerkzeug gegen
   `erwartung.json` prüfen. Da das Stapelprotokoll keine Art- und
   Ordnerhinweise enthält, im Eingangskorb zusätzlich alle 7 Dokumente öffnen
   und Art-Vorschlag sowie Ordner-Hinweis mit den Einträgen in
   `erwartung.json` vergleichen. Gate nur dann als erfüllt dokumentieren, wenn
   Dokumente, Seiten, diese Sichtprüfung und die Seitenbilanz übereinstimmen.
   Seite 8 muss als knapp leer gemeldet sein; zusätzliche knapp-leere erwartete
   Leerseiten werden als Bemerkung festgehalten.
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
| Dokumente und Seitenbereiche | 7; gemäss `erwartung.json` |  |  |
| Seitenbilanz: gescannt | 40 |  |  |
| Seitenbilanz: übernommen | 14 |  |  |
| Seitenbilanz: verworfen | 26 |  |  |
| Knapp leere Seiten | Seite 8; weitere nur auf erwarteten Leerseiten |  |  |
| Vergleichswerkzeug | Gate Probelauf erfüllt |  |  |
| Sichtprüfung Art und Ordnerhinweis (7 Dokumente) | gemäss `erwartung.json` |  |  |
| 100-Seiten-Speicherprobe | innerhalb des API-Speicherbudgets |  |  |
| Scanzeit für 50 physische Blätter | manuell gemessen |  |  |
| Gate Probelauf | erfüllt / nicht erfüllt |  |  |
| Datum |  |  |  |
| Testmandant (Kennung) | synthetischer Testmandant |  |  |
| Speichermessung (Werkzeug / Ort generisch) |  |  |  |
| Maximaler Speicherverbrauch |  |  |  |
| Abweichungen / Bemerkungen |  |  |  |
| Abgenommen durch | Fabian |  |  |
