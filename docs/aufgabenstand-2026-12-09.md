# Aufgabenstand der Specs 01–13 (09.12.2026)

Grundlage: `origin/main` bei Commit `1c3f502e708cf31f85c385d6b345500ac728e901`
(Commitzeit 09.12.2026, 14:05 Uhr, Schweiz). Gezählt sind die Checkboxen in den Taskdateien
dieses Stands, einschliesslich optionaler Aufgaben und offener Punkte. Offene PRs und
Teilumsetzungen gelten nicht als abgehakt. Die Übersicht ist keine Abnahme.

## Übersicht

| Spec | Erledigte Checkboxen | Offene Checkboxen | Einordnung |
|---|---:|---:|---|
| 01 Archiv-Kern | 56 | 25 | Davon 5.11 durch Welle 31 ersetzt; Betriebs- und Sicherungsnachweise offen |
| 02 Abgleich und Chat | 14 | 11 | Davon 9 entfallen; Postfach und Chat-Prüfliste offen |
| 03 Zweiter Mandant | 16 | 8 | Einführung, Isolation, Sicherung und Abnahme offen |
| 04 Wissensbasis | 39 | 8 | Davon O.5 übernommen und O.6 entfallen; O.4 optional |
| 05 Mandantenkonfiguration | 13 | 0 | Alle Checkboxen abgehakt |
| 06 Verwaltung und Einstellungen | 35 | 2 | Abnahmen Verwaltung und «Mein Konto» offen |
| 07 Einführung und Hilfe | 13 | 0 | Alle Checkboxen abgehakt |
| 08 Löschung nach revDSG | – | – | Entwurf ohne Taskdatei und ohne Umsetzungsaufgaben |
| 09 Produktivimport | 27 | 10 | Davon 28.11 entfallen; Probelauf und Bestandsübernahme offen |
| 10 Bereitstellung | 0 | 14 | Spätere Planung; Umsetzung frühestens Januar 2027 |
| 11 Steuerunterlagen | 13 | 5 | Aufbewahrung, Löschung, PDF-Mappe und Abnahme offen |
| 12 Startseite personalisieren | 13 | 1 | Geräteabnahme offen |
| 13 Security Review | 16 | 35 | Review, Nachprüfung, Abnahmen und Befundbehebungen offen |
| **Total** | **255** | **119** | 12 Taskdateien; Spec 08 ohne Aufgabenplan |

Von den 119 offenen Checkboxen sind **11 entfallen** und **2 ersetzt oder übernommen**.
Damit verbleiben **106 offene Einträge** einschliesslich der optionalen Aufgabe 04 O.4 und
der 14 Aufgaben der später geplanten Spec 10. Das ist keine Aussage, dass alle sofort begonnen
werden dürfen; Abhängigkeiten, Freigaben und manuelle Nachweise bleiben massgeblich.

## Einordnung der offenen Aufgaben

- **01:** 5.11 ist durch Welle 31 ersetzt. Offen bleiben unter anderem Speichermessung,
  Sicherung und Restore-Probe, Überwachung, Leistungsmessung, Wechsel und Go/No-go.
- **02:** 8.1–8.6 sowie O.1–O.3 entfallen. Offen sind 6.2 (Postfach) und 9.1 (Chat-Prüfliste).
- **03:** Vertrag und Domain, Mandant, Branding, Altbestand, Sicherung, Schlüsselgrenzen,
  Isolation und Abnahme bleiben offen.
- **04:** Restore-Zählvergleich, Gate, erneuter Test-Ingest und Schalterabnahme bleiben
  unter anderem offen. O.4 wird nach dem Stichtag neu beurteilt; O.5 ist in 15.6–15.8
  übernommen, O.6 entfällt.
- **06:** 21.6 und 26.5 sind Abnahmen; gesetzte Haken der übrigen Aufgaben ersetzen sie nicht.
- **09:** Neben Scanner-Einrichtung und Startwerten stehen synthetischer Probelauf, Gate
  Echtbelege, Umstellung, digitaler und Papierimport sowie Abschluss aus. 28.11 entfällt.
- **10:** Alle 14 Checkboxen sind offen; die Taskdatei sieht die Umsetzung frühestens ab
  Januar 2027 und nach den genannten Freigaben und dem Spike vor.
- **11:** Offen sind 32.2, 32.3, 34.3, 35.3 und 35.4. Bis zum Abschluss von 32.2 erfolgt
  keine physische Löschung; andere Umsetzungsaufgaben dürfen gemäss Taskdatei vorher
  gemergt werden.
- **12:** 41.4, die Abnahme auf iPhone und Computer, bleibt offen.
- **13:** Unter den offenen Checkboxen stehen noch Review- und Betriebstests, Abnahmen und
  Aufgaben zu Befunden. Ein gemergter Teil einer Behebung ersetzt weder einen Haken noch die
  geforderte Nachprüfung.

Die genauen Aufgaben, Abhängigkeiten und allfälligen Teilnachweise stehen in den jeweiligen
`tasks.md` unter [Specs](../.kiro/specs/). Für Spec 08 ist der Status im
[Design](../.kiro/specs/08-loeschung-revdsg/design.md) festgehalten.
