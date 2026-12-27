# Aufgabenstand zum Go 31.8 (27.12.2026)

**Abgleichbasis:** `origin/main` bei `687fb2b91923edd4cb6355fc121a1e89654887cd` (27.12.2026).
Der Dateiname bleibt für bestehende Links erhalten. Die 15 Taskdateien der Specs 01–07 und 09–16
enthalten 367 erledigte, 99 offene und 13 entfallene oder ersetzte Checkboxen; Spec 08 hat keine
Taskdatei. Gezählt sind alle Aufgaben-Checkboxen einschliesslich optionaler Aufgaben: `[x]` ist
erledigt, `[ ]` offen, ausser ausdrücklich entfallene oder ersetzte Aufgaben, die als entfallen
gezählt sind. Rollenlabels wie `[Fabian]` sind keine Checkboxen. Ein Repository-Test ersetzt keinen
Betriebsnachweis und diese Übersicht keine Abnahme. Massgeblich bleiben die verlinkten Aufgaben und
ihre Abhängigkeiten.

SR-B3-06, Einheitliche Antworten bei ID-Abfragen, Stufe `tief`: nachgeprüft am 19.12.2026 (Claude), bestanden.
[Bericht](sicherheit/abschlussbericht-2026-12.md)

Fabian hat das gesonderte Go für echte Belege (01, 31.8) am 21.12.2026 erteilt; damit beginnt Version 1.0.
Das Go für Stufe B ohne echte Belege war bereits am 18.12. erteilt. Upload und Mail sind ab dem Go zulässig.
Scan folgt erst nach dem erfolgreich ausgewerteten Probestapel 29.10 und der Messung 31.6 am 27.12.2026.
Grundlage:
[Go/No-go](betrieb/go-no-go-18-12.md) und [Startcheckliste](betrieb/start-echtbelege.md).

Die Zuordnung unten nennt bei zusammengesetzten Aufgaben den für die Einordnung massgeblichen
offenen Anteil. «Später» umfasst auch optionale oder noch nicht terminierte Arbeiten, die
nicht als Voraussetzung für das Go zu echten Belegen ausgewiesen sind. Ihre eigenen Gates
und Abhängigkeiten gelten weiter.

## a) Erledigt und belegt

| Aufgabe | Stand und Beleg |
|---|---|
| [14: 47.11](../.kiro/specs/14-qr-rechnung/tasks.md) | [Lauf](spikes/golden-ergebnis.md#lauf-4711-nach-qr-rechnung-18122026) erfüllt Req 0.3 und 0.9; abgenommen durch Fabian am 19.12.2026. |
| [01: 31.8](../.kiro/specs/01-archiv-kern/tasks.md) | Go für echte Belege durch Fabian am 21.12.2026 erteilt; Upload und Mail zulässig, Scan nach 29.10 und 31.6. [Go/No-go](betrieb/go-no-go-18-12.md) |
| [01: 31.5, 31.7](../.kiro/specs/01-archiv-kern/tasks.md) | Checkboxen erledigt. Alarmweg und Meldungen belegt; Testdaten bereinigt und Stufe B gestartet. [Überwachungsstatus](betrieb/ueberwachung-stufe-b.md), [Startcheckliste](betrieb/start-echtbelege.md) |
| [09: 30.2a](../.kiro/specs/09-produktivimport/tasks.md) | Jahresregel durch Fabian am 21.12.2026 geprüft. [Abnahme](abnahme/09-jahresregel.md) |
| [09: 56.1–56.6](../.kiro/specs/09-produktivimport/tasks.md) | Alle sechs Checkboxen erledigt; Entscheid, Modus, lokale Klassifizierung und Anzeige umgesetzt. #1758, #1768, #1769, #1796, #1807 |
| [13: 42.5, 42.6](../.kiro/specs/13-security-review/tasks.md) | Automatische Analyse und erste Auswertung sind erledigt und im [Review-Bericht](sicherheit/review-2026-12.md) dokumentiert. |
| [13: 44.2, 44.4–44.7](../.kiro/specs/13-security-review/tasks.md) | Testnachweise und Betriebsprüfung abgeschlossen; [Abschlussbericht](sicherheit/abschlussbericht-2026-12.md) am 21.12.2026 durch Fabian freigegeben, Security-Abnahme erteilt. #1575, #1651, #1652 |
| [15: 49.1–50.5, 51.2, 55.3](../.kiro/specs/15-lesezugriff-api-token/tasks.md) | Diese zehn Checkboxen sind erledigt; Lesezugriff, Protokollierung, Grenzen, Mac-Skript und Kontakte-Endpunkt sind im Repo umgesetzt. #1663, #1664, #1681, #1683, #1685, #1739 |
| [16: 52.1–52.3, 53.5, 54.1–54.5, 54.8](../.kiro/specs/16-zugangsbeschraenkung/tasks.md) | Diese zehn Checkboxen sind erledigt; Repo-Umsetzung, Angriffs-Tests und Betriebsdokumente sind gemergt. #1715, #1720–#1728, #1749, #1752 |

| Kennung | Neutraler Titel | Stufe | Status |
|---|---|---|---|
| SR-B2-01 | Sitzung und Token-Widerruf | hoch | Nachgeprüft und ausgeliefert. [Bericht](sicherheit/abschlussbericht-2026-12.md) |
| SR-B6-01 | Absenderprüfung des E-Mail-Eingangs | hoch | Nachgeprüft und ausgeliefert. [Bericht](sicherheit/abschlussbericht-2026-12.md) |
| SR-B8-05 | Schlüsselwechsel des Datenschlüssels | tief | Nachgeprüft am 19.12.2026, bestanden. [Bericht](sicherheit/abschlussbericht-2026-12.md) |
| SR-B13-04 | Konfiguration der Sicherungsüberwachung | mittel | Nachgeprüft, bestanden mit Rest; Restrisiko angenommen. [Bericht](sicherheit/abschlussbericht-2026-12.md) |

## b) Umsetzung vorhanden, Nachweis oder Abnahme offen

| Aufgabe | Stand und Beleg |
|---|---|
| [01: 0.7, 0.8, 1.10](../.kiro/specs/01-archiv-kern/tasks.md) | Frühere Betriebs- und Gate-Nachweise sind nicht vollständig nachvollzogen; Messungen und Teilnachweise stehen in den Aufgaben und im [Messbericht](spikes/stufe-a-speicher.md). |
| [01: 2.6, 3.7](../.kiro/specs/01-archiv-kern/tasks.md) | Umsetzung und Tests vorhanden; Leistungsnachweis beziehungsweise Geräteabnahme fehlen. 2.6: #46, #54, #57, #93; 3.7: #123 und #472. |
| [02: 6.2](../.kiro/specs/02-abgleich-chat/tasks.md) | Mit dem Sammelpostfach umgesetzt und im Betrieb getestet (18./19.12.2026); Abhaken durch Fabian offen. #1533, #1547 |
| [02: 9.1](../.kiro/specs/02-abgleich-chat/tasks.md) | [Chat-Prüfliste](abnahme/chat.md) vorbereitet, nicht ausgeführt. |
| [03: 10.5, 11.11, 12.3](../.kiro/specs/03-zweiter-mandant/tasks.md) | Repo-Teile und Tests vorhanden; tatsächliche Übernahme, Live-Messung beziehungsweise vollständige Abnahme fehlen. Nachweise #624 und #1532 sowie [Abnahme 12.3](abnahme/03-12.3-sicherheit.md). |
| [04: 13.7, 16.2, 19.6, 25.6](../.kiro/specs/04-wissensbasis/tasks.md) | Restore-Zählvergleich, Gate, Ingest-Wiederholung und Betriebsabnahme benötigen die jeweils genannten manuellen Nachweise; Repo-Zählvergleich mit `WissenszaehlvergleichTest` belegt. |
| [05: 18.7](../.kiro/specs/05-mandanten-konfiguration/tasks.md) | Probe umgesetzt (#1546, #1553); tatsächliche Stichprobe und Abnahme fehlen. |
| [06: 21.6, 26.5](../.kiro/specs/06-verwaltung-einstellungen-benutzer/tasks.md) | Abnahmen von [Verwaltung](abnahme/06-21.6-verwaltung.md) und [Mein Konto](abnahme/06-26.5-mein-konto.md) offen. |
| [11: 35.3](../.kiro/specs/11-steuerunterlagen/tasks.md) | Umsetzung in Wellen 33–35 vorhanden; fachliche Abnahme und Freigabe offen. |
| [12: 41.4](../.kiro/specs/12-startseite-personalisierung/tasks.md) | Geräteabnahme offen. |
| [13: 45.1, 45.2](../.kiro/specs/13-security-review/tasks.md) | B10 und B7 sind erstmals kurz geprüft und im Abgleich nachgeführt; die Aufgaben und die weitere Abnahme bleiben offen. #1798, #1810, #1812 |
| [15: 51.1, 51.3–51.5](../.kiro/specs/15-lesezugriff-api-token/tasks.md) | Repo-Teile und erste Angriffstests sind vorhanden; Zugangsweg, vollständige Tests, Security Review B16 und Abnahme sind offen. #1687–#1689, #1701, #1710–#1714, #1719 |
| [16: 53.1–53.4, 53.6–53.8, 54.6–54.7](../.kiro/specs/16-zugangsbeschraenkung/tasks.md) | Repo-Teile sind erledigt; Infrastruktur, Deploy-Prüfungen, Security Review B17 und Abnahme bleiben offen. #1723, #1726, #1728 |
| [09: 56.7, 56.8](../.kiro/specs/09-produktivimport/tasks.md) | Kennzahlen, Sicherheitsprüfung und Einrichtung/Abnahme der lokalen Klassifizierung bleiben offen; B18 ist noch nicht abgenommen. #1758, #1769, #1796, #1811, #1813 |

## c) Go 31.8 erteilt: Nachweise und offene Folgearbeiten

Die Tabelle hält fest, welche Voraussetzungen vor dem Go belegt oder durch Entscheid gedeckt wurden und welche
Folgearbeiten offen bleiben. Ein Teilnachweis schliesst nicht zwingend die gesamte Aufgabe ab.

| Aufgabe | Status und Beleg |
|---|---|
| [01: 5.4, 5.5](../.kiro/specs/01-archiv-kern/tasks.md) | Sicherung und Restore-Probe für beide Mandanten bestanden; ergänzende Gate- und Betriebsaufgaben 31.11, 31.14 und 31.15 bleiben offen. [Startcheckliste](betrieb/start-echtbelege.md) |
| [01: 5.6, 5.9](../.kiro/specs/01-archiv-kern/tasks.md) | Alarmweg und Zustellung vor dem Go belegt; nicht eigens ausgelöste Alarmfälle aus 31.5 sind bis 31.03.2027 als Restrisiko angenommen. [Überwachungsstatus](betrieb/ueberwachung-stufe-b.md) |
| [01: 5.7, 5.10](../.kiro/specs/01-archiv-kern/tasks.md) | Aktuelle Verfahrensbeschreibung am 20.12.2026 durch Fabian freigegeben; Notfallunterlagen laut Fabian bereitgestellt, versiegelt und versorgt, ohne privaten Probe-Schlüssel, nicht durch Claude geprüft. Gegenlesen folgt nach dem Go bis 31.01.2027; Ablage als PDF/A offen. [Startcheckliste](betrieb/start-echtbelege.md) |
| [01: 31.2](../.kiro/specs/01-archiv-kern/tasks.md) | Stufenwerte und lesende Prüfungen vor dem Go am 21.12.2026 ohne Abweichung; Aufgabe bleibt gemäss Spec offen. [Startcheckliste](betrieb/start-echtbelege.md) |
| [01: 31.4](../.kiro/specs/01-archiv-kern/tasks.md) | Sicherung und Restore-Probe für beide Mandanten am 20.12.2026 bestanden; nicht ausgelöste Alarmfälle bis 31.03.2027 als Restrisiko angenommen. Ergänzende Aufgaben 31.11, 31.14 und 31.15 bleiben offen. [Laufprotokoll](betrieb/restore-probe-lauf-2026-12.md) |
| [01: 31.11, 31.14, 31.15](../.kiro/specs/01-archiv-kern/tasks.md) | Verbleibende technische Teilaufgaben sind in Spec 01 ausgewiesen. |

## d) Nach dem Start, optional oder noch ohne Termin

| Aufgabe | Stand und Beleg |
|---|---|
| [01: 5.8, 31.9](../.kiro/specs/01-archiv-kern/tasks.md) | Bestandsübernahme und spätere Restore-Probe folgen dem Echtbeleg-Go; 31.9 vor dem Bestandsimport. |
| [01: 31.6](../.kiro/specs/01-archiv-kern/tasks.md) | Leistungsmessung am 27.12.2026; nach dem Start zulässig, vor Öffnung des Scan-Eingangs erforderlich, kein Go-Gate. |
| [01: O.8, O.11](../.kiro/specs/01-archiv-kern/tasks.md) | Optionen; Voraussetzungen und Entscheide stehen in den Aufgaben. |
| [03: 10.1, 10.2, 10.3, 10.6, 12.4](../.kiro/specs/03-zweiter-mandant/tasks.md) | Vertrags- und Einführungsarbeiten, Seed-Reste und Betriebsarbeiten für VHF/GSK; 10.2 weist konkrete Seed- und Nachweislücken aus (#868). |
| [04: 13.1, O.4](../.kiro/specs/04-wissensbasis/tasks.md) | Entscheid zur Löschung beziehungsweise spätere Beurteilung der Option offen. |
| [09: 28.4, 28.6, 29.10](../.kiro/specs/09-produktivimport/tasks.md) | Vor Nutzung des Scan-Eingangs; der [Probelauf](abnahme/09-probelauf.md) ist lokal vorbereitet, nicht abgenommen. |
| [09: 29.8a, 29.15](../.kiro/specs/09-produktivimport/tasks.md) | Startwerte vor ihrer produktiven Anwendung; Vergleich und erster Einsatz nach den Aufgabenabhängigkeiten. |
| [09: 30.1, 30.2, 30.3, 30.4, 30.5](../.kiro/specs/09-produktivimport/tasks.md) | Echtbeleg-Probelauf, Umstellung, Import und Abschluss folgen dem Go; Scan zusätzlich nach 29.10 und Messung 31.6. |
| [10: 10.1–10.14](../.kiro/specs/10-bereitstellung/tasks.md) | Alle 14 offenen Aufgaben zur späteren Bereitstellung; Beginn frühestens Januar 2027. 10.12 nur nach separatem Entscheid. |
| [11: 32.2, 32.3, 34.3, 35.4](../.kiro/specs/11-steuerunterlagen/tasks.md) | Fachliche Prüfung und Freigabe, offene Betriebsanteile der Mappe und spätere Bedienfläche. Bis 32.2/32.3 keine physische Löschung. |

| Kennung | Neutraler Titel | Stufe | Status |
|---|---|---|---|
| 13-45.1 | Prüfung B10 | – | Offen; nach 44.7. |
| 13-45.2 | Prüfung B7 | – | Offen. |
| 13-45.3 | Abnahme Priorität 2 | – | Offen; vor Gate Phase 3. |
| 13-45.4 | Externer Test | – | Nach dem Start bis Ende März 2027. |
| 13-45.5 | Prüfung B15 | – | Offen; nach 45.3. |
| 13-45.6 | Weitere Testnachweise | – | Nach dem Start bis 31.03.2027; nur Nachweise über den Go-Massstab hinaus. |
| SR-B11-01 | Netzwerkzugriff und Dienstgrenzen | mittel | Beobachtung aktiv; Go währenddessen zulässig. |
| SR-B13-03 | Löschfolgen in Sicherungskopien | mittel | Bis zur ersten Löschung echter Daten angenommen; Verfahren vorher erforderlich. |

## e) Entfallen oder ersetzt

| Aufgabe | Entscheid |
|---|---|
| [01: 5.11](../.kiro/specs/01-archiv-kern/tasks.md) | Durch Welle 31 ersetzt (Variante B, Entscheid 28.11.2026); die weitergeltenden Nachweise stehen dort. |
| [02: 8.1–8.6, O.1, O.2](../.kiro/specs/02-abgleich-chat/tasks.md) | AbaNinja-Anbindung entfällt (Entscheid 15.11.2026; O.2 bestätigt 16.11.2026). |
| [02: O.3](../.kiro/specs/02-abgleich-chat/tasks.md) | Entfällt (Entscheid 18.11.2026). |
| [04: O.5](../.kiro/specs/04-wissensbasis/tasks.md) | In 15.6–15.8 übernommen (Entscheid 18.11.2026), nicht nochmals als Option umsetzen. |
| [04: O.6](../.kiro/specs/04-wissensbasis/tasks.md) | Entfällt infolge 02 O.3 (Entscheid 18.11.2026). |
| [09: 28.11](../.kiro/specs/09-produktivimport/tasks.md) | Entfällt (E6, Entscheid 30.11.2026). |
