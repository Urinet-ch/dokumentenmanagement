# Abnahme: Synthetischer Probelauf (Spec 09, Req 2.9 und 16.1)

> **LOKALER ENTWURF – lokale Generalprobe, kein Betriebsnachweis.**
> Dieser Eintrag belegt weder einen Scan auf Stufe A noch das Gate «Probelauf».
> Er enthält ausschliesslich synthetische Ergebnisse.

Die Anleitung für den echten Lauf im Stage-A-Testmandanten steht in
[`docs/betrieb/probelauf-synthetisch.md`](../betrieb/probelauf-synthetisch.md).

## Lokale Generalprobe

Stand: 12.12.2026. Der lokale Testlauf verwendete frische Dev Services und die
synthetischen Testmandanten des Test-Realm. Es wurden keine Betriebszugänge,
echten Belege oder Personendaten verwendet.

| Prüfung | Lokales Ergebnis | Aussage |
| --- | --- | --- |
| Generator | Bestanden: 20 Blatt / 40 Seiten und die separate 100-Seiten-Datei erzeugt. | Synthetische Dateien; nicht gedruckt oder als Stapel importiert. |
| Erwartungsdatei | 7 erwartete Dokumente; Bilanz 40 gescannt = 14 Inhalt + 10 Trenn + 2 Ordner + 14 leer; 14 übernommen + 26 verworfen; Seite 8 knapp leer. | Sollwerte der Fixture, kein Scan-Ergebnis. |
| Vergleichswerkzeug | Exit-Code 0 gegen die vorhandene synthetische Stapelprotokoll-Fixture. | Kein aus der App heruntergeladenes Protokoll. |
| Werkzeugtests | 24 bestanden. | Generator, Schema, Vergleich und Abweichungsfälle. |
| Backend-Parser-Tests | 23 bestanden: 16 PDF-Seitenanalysen und 7 Seitenbildanalysen. | Die bestehende QR-/Trennblatt-Erkennung einschliesslich der 10-%-Grenze bleibt in den synthetischen Testfällen grün. |
| Lokale Stapel-Szenarien | 18 bestanden im frischen Dev-Services-Testlauf. | Stapeltrennung und Protokollzugriff im Test-Realm; kein Import des generierten 40-seitigen Python-PDFs. |
| Speichermessung nach Req 2.9 | Nicht ausgeführt. | Für den Stage-A-Abnahmelauf offen. |
| Scanzeit für 50 physische Blätter | Nicht ausgeführt. | Separater Nachweis nach Aufgabe 28.6; kein lokaler Scannerlauf. |

### Abweichungen und offene Nachweise

- Die generierte 20-Blatt-Datei wurde lokal erzeugt, aber nicht mit
  Original-Trennblättern aus Aufgabe 27.5 auf Papier zusammengestellt und
  gescannt. Es liegt daher kein tatsächliches 40-seitiges Stapelprotokoll aus
  dem Archiv vor.
- Der Comparator hat die synthetische Referenz-Fixture bestanden. Das bestätigt
  nicht, dass die App einen echten Stapel korrekt getrennt hat.
- Die Backend-Szenarien verarbeiten eigene synthetische QR-PDFs; sie importieren
  nicht die vom Python-Generator erzeugte 20-Blatt-Datei.
- Kein Werkzeug- oder Datenfehler wurde in diesen lokalen Prüfungen gefunden;
  eine Änderung am Code oder an Erwartungsdaten war nicht nötig.

## Ergebnis des Gates

**Gate «Probelauf»: nicht bewertet.** Für eine Abnahme fehlen der echte
Stage-A-Scan mit den Originalblättern aus Aufgabe 27.5, der Vergleich des
heruntergeladenen Stapelprotokolls, die Sichtprüfung der 7 Dokumente und die
Bilanz aus dem tatsächlichen Lauf. Der offene Lauf muss vor dem Schreibstopp
durchgeführt werden; Abweichungen sind zu dokumentieren und durch einen
erfolgreichen Wiederholungslauf zu schliessen.

Die Speichermessung nach Requirement 2.9 ist separat im Stage-A-Testmandanten
durchzuführen und mit dem geltenden API-Budget abzugleichen. Hier wird kein
Speicherwert behauptet. Falls die Scanzeit nach Aufgabe 28.6 aufgenommen wird,
ist sie separat zu dokumentieren und ersetzt das Gate nicht.

## Abnahmevorlage für den Stage-A-Lauf

| Prüfung | Erwartung | Ergebnis / Messwert | Nachweis |
| --- | --- | --- | --- |
| Probestapel | 20 Blatt / 40 Seiten |  |  |
| Trennblätter | 5 Paare, davon 2 mit `QUITTUNG` |  |  |
| Ordner-Deckblatt | 1 Paar |  |  |
| Dokumente und Seitenbereiche | 7; gemäss `erwartung.json` |  |  |
| Seitenbilanz: gescannt | 40 |  |  |
| Seitenbilanz: übernommen | 14 |  |  |
| Seitenbilanz: verworfen | 26 |  |  |
| Knapp leere Seiten | Seite 8; weitere nur auf erwarteten Leerseiten |  |  |
| Vergleichswerkzeug | Exit-Code 0 gegen das heruntergeladene Protokoll |  |  |
| Sichtprüfung Art und Ordnerhinweis | alle 7 Dokumente gemäss `erwartung.json` |  |  |
| Gate Probelauf | alle Dokumente korrekt, Bilanz stimmt |  |  |
| Req 2.9: Speichermessung | innerhalb des geltenden API-Budgets |  |  |
| Aufgabe 28.6: Scanzeit, separat | manuell gemessen oder nicht durchgeführt |  |  |
| Datum / Testmandant |  |  |  |
| Messwerkzeug / Messort | generisch, ohne Betriebskennungen |  |  |
| Abweichungen / Bemerkungen |  |  |  |
| Abnahme | bleibt offen bis zum tatsächlichen Stage-A-Lauf |  |  |
