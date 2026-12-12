# Aufgabenstand der Specs 01–13 (09.12.2026)

**Nachtrag 12.12.2026:** Die folgenden Zahlen und Statusangaben sind eine historische Momentaufnahme.
Abweichende neuere Entscheide und Termine stehen in der
[Go/No-go-Unterlage](betrieb/go-no-go-18-12.md): Stufe B am 18.12. ohne echte Belege, Restore-Probe am 16.12.
und spätere gesonderte Freigabe echter Belege.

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

## Zwingend für die Produktivsetzung

Abgeleitet aus den Taskdateien und dem Bericht `docs/sicherheit/review-2026-12.md` auf `origin/main`.
Massgeblich ist die Go/No-go-Checkliste `docs/betrieb/start-echtbelege.md`; diese Übersicht ersetzt
sie nicht. **Entscheid Fabian 11.12.2026:** Go und Stichtag der Umstellung neu 18.12.2026 (bisher Go bis
31.12.2026 und Stichtag 01.01.2027). Schreibstopp 16.12.; letzter Stufe-A-Deploy und Stufe-B-Deploy beim Wechsel
am 17.12.; Abnahme Security Review bis 15.12. Die Testdaten dürfen erst nach Ablauf aller Sperren und frühestens
24 Stunden nach dem letzten Upload gelöscht werden. Die Daten allein garantieren die Frist nicht; bei Nichteinhaltung
werden Löschung und Stufe-B-Deploy verschoben. Die Leistungsmessung 31.6 darf nach dem Start erfolgen; alle übrigen
Gates bleiben.

Stand 11.12.2026: Der Golden-Lauf zum Erfassungsprompt v7 (PR #953) ist bestanden: 18 von 20
richtig, 0 falsche Felder ab Schwelle 0.8. Aufgabe 31.3 ist gemäss Fabian am 11.12.2026
abgeschlossen: Der zweite Messlauf und die Netzprüfung stehen in `docs/spikes/stufe-a-speicher.md`;
die Prüfung der Stufe-B-Netze beim Wechsel bleibt getrennt. Die Nachprüfungen SR-B2-01, SR-B8-01 und SR-B8-04 sind im
Bericht dokumentiert. **Deploy-Stand 12.12.2026:** `7b422529a` ist auf Stufe A deployt; enthalten sind
Changeset 200, Traefik-Grenze #1219, Partner anlegen #1223 und die Jahresregel #1225. Die Infra-Änderungen
Urinet-ch/infomaniak-vps#49 und Urinet-ch/infomaniak-vps#50 sind gemergt und installiert. Grossscan-Fix #1221
ist noch nicht deployt; der Compose- und Budgetentscheid sowie Hinweise im PR bleiben offen. Dieser Stand ersetzt
keine Betriebsabnahme.

### A. Vor dem ersten echten Beleg (Spec 01, 31.8 Go/No-go)

Ohne Go/No-go kommt kein echter Beleg ins Archiv; Fabian entscheidet bei No-go über Stichtag und Massnahmen.

| Voraussetzung | Aufgabe | Stand und Beleg | Zuständig und bis wann |
|---|---|---|---|
| Stufenwerte und Repo-Prüfungen | Spec 01, 31.2 | Offen; die Compose-Datei auf `main` beschreibt weiterhin Stufe A. | Backend/Infra; Repo-Prüfungen bis 11.12., Merge und Deploy erst im Wechsel am 17.12. |
| Speichermessung und Schutzmassnahmen | Spec 01, 31.3 | Fabian bestätigte am 11.12. den zweiten Messlauf und die Netzprüfung; dokumentiert in [Messbericht](spikes/stufe-a-speicher.md). Stufe-B-Netze beim Wechsel erneut prüfen. | Fabian/Infra; erneute Netzprüfung am 17.12. |
| Sicherung und Restore-Probe | Spec 01, 31.4 | Offen. Zwei grüne Workflow-Läufe vom 06.12. sind in [Restore-Nachweisen](abnahme/restore-probe-nachweise.md) erfasst, belegen aber nicht alle geforderten Prüfungen. #1214, #1206 und #1194 sind gemergte Teilvorbereitungen. | Fabian/Infra; 16.12., zwingend vor 31.7. |
| Überwachung | Spec 01, 31.5 | Offen; #1222 ist gemergte Vorbereitung, kein Betriebsnachweis. | Fabian/Infra; bis 15.12., zwingend vor 31.7. |
| Leistungsmessung | Spec 01, 31.6 | Offen; #1172 ist Draft. Am 11.12. entschieden: darf nach dem Start erfolgen und ist kein Wechsel- oder Go-Gate. | Fabian/Infra; Termin offen, Messung bleibt geschuldet. |
| Synthetischer Probelauf | Spec 09, 29.10 | Offen; Ergebnisbericht noch leer. | Fabian/QA; vor dem Schreibstopp am 16.12. |
| Wechsel und Bereinigung | Spec 01, 31.7 | Offen. #1209 ist gemergt und liefert Stopp-/Bereinigungswerkzeuge, aber keine Ausführung oder Betriebsabnahme. | Fabian/Infra; geplant 17.12.; nur nach abgelaufenen Sperren und mindestens 24 Stunden seit dem letzten Upload. |
| Security-Abnahme Priorität 1 | Spec 13, 44.7 | Offen; Bericht und Freigabe fehlen. Richtwert: Welle 43 bis 14.12. und Welle 44 samt Abnahme bis 15.12.2026. | Review/Zweitlesung und Fabian; Abnahme bis 15.12., vor 31.7; Review nicht kürzen. |
| Go/No-go für echte Belege | Spec 01, 31.8 | Offen. #1192 ist eine gemergte Checkliste, kein Betriebsnachweis oder Go. Das geplante Go ohne echte Belege ersetzt es nicht. | Fabian/QA; gesondert nach 31.7 und 44.7. |

31.6 bleibt offen und ist nach Entscheid vom 11.12.2026 kein Wechsel- oder Go-Gate mehr. Letzter Stufe-A-Deploy,
Testdatenbereinigung und Stufe-B-Deploy lassen sich am 17.12. ordnen, wenn vor der Bereinigung alle Sperren
abgelaufen und mindestens 24 Stunden seit dem letzten Upload vergangen sind. Vorab mit Fabian den Zeitpunkt des
Schreibstopps und das verfügbare Wartungsfenster festlegen; falls die Frist nicht eingehalten ist, Bereinigung und
Stufe-B-Deploy verschieben.

Die Prüfliste Betrieb (44.3) ist erstellt; ihre Ausführung (44.4), die Angriffs-Tests (44.2), der
fertige Bericht (44.5), die Nachprüfung (44.6) und die Abnahme (44.7) bleiben offen. Die Abnahme
verlangt **keinen offenen Befund `kritisch` oder `hoch`**, jeden Befund `mittel` nachgeprüft oder
angenommen sowie die Freigabe des Berichts durch Fabian.

Die Reihenfolge am 17./18.12., Abbruchkriterien und Rückwege stehen in
[Go/No-go am 18.12.2026](betrieb/go-no-go-18-12.md). Diese Unterlage führt keine Checkboxen und ersetzt keinen
Betriebsnachweis.

**Befunde der Stufe `hoch` (Stand Bericht auf `origin/main`):**

| Kennung | Stand im Bericht | Aufgabe |
|---|---|---|
| SR-B2-01 | nachgeprüft | 46.60 |
| SR-B3-01 | nachgeprüft | PR #1053 |
| SR-B5-01 | nachgeprüft | 46.20 |
| SR-B6-01 | nachgeprüft | 46.100 |
| SR-B6-02 | nachgeprüft | 46.101 |
| SR-B8-01 | nachgeprüft | 46.41 |
| SR-B8-04 | nachgeprüft (Code; Live-Prüfung offen) | 46.40 |

PR #1184 zu SR-B2-01 und PR #1174 zur
Mandantenabbau-Folgearbeit sind gemergt; der Live-Weg beim Mandantenabbau ist laut
Nachprüfungsbericht noch nicht belegt. Ein gemergter Teil genügt nicht; Befunde der Stufe `mittel`
müssen nachgeprüft oder mit Datum angenommen sein.

### B. Vor dem Import des Bestands (Spec 09, Spec 01)

| Voraussetzung | Aufgabe | Stand |
|---|---|---|
| Startwerte der Vollständigkeitsregeln | Spec 09, 29.8a | offen |
| Synthetischer Probelauf vor Schreibstopp und Wechsel | Spec 09, 29.10 | offen; Ergebnisbericht noch leer |
| Gate Echtbelege (Probelauf mit echten Belegen) | Spec 09, 30.1 | offen |
| Restore-Probe auf Stufe B vor dem Bestandsimport (Richtwert 08.01.2027) | Spec 01, 31.9 | offen |
| Weg nach aussen, Workflow und Secrets; Scanner einrichten | Spec 09, 28.4, 28.6 | offen |
| Umstellung zum Stichtag, Import digital und Papier, Abschluss | Spec 09, 30.2–30.5 | offen |

### C. Nicht abschliessend eingeordnet

Die älteren Betriebsaufgaben von Spec 01 (5.4 Produktivbetrieb, 5.5 Sicherung, 5.6 Überwachung,
5.7 Verfahrensbeschreibung, 5.8 Übernahme Belege 2026, 5.9 Monitoring, 5.10 Notfallunterlagen) sind
offen; PR #1177 zur Verfahrensbeschreibung ist ebenfalls offen und zählt nicht als erledigt. Soweit
31.x sie ersetzt oder abdeckt, entscheidet Fabian bei der Go/No-go-Prüfung; diese Übersicht trifft
dazu keine Aussage. Nicht zwingend sind Spec 10 (frühestens Januar 2027), die optionalen Aufgaben
(Spec 01 O.8, O.11; Spec 04 O.4) und die Abnahmen der Spec 03, 06, 11, 12, soweit die Checkliste sie nicht verlangt.

## Einordnung der offenen Aufgaben

- **01:** 5.11 ist durch Welle 31 ersetzt. Offen bleiben unter anderem Sicherung und
  Restore-Probe, Überwachung, Leistungsmessung, Wechsel und Go/No-go.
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
