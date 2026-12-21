# Aufgabenstand vor Version 1.0 (19.12.2026)

**Abgleichbasis:** `origin/main` bei `1ef13fe77`. Der Dateiname bleibt für bestehende Links
erhalten. Einschliesslich der nachträglich abgenommenen Aufgabe 47.11 enthalten die 13 Taskdateien
der Specs 01–14 auf dieser Basis 316 erledigte und 106 offene Checkboxen; Spec 08 hat keine
Taskdatei. Ein Repository-Test ersetzt keinen Betriebsnachweis und diese
Übersicht keine Abnahme. Massgeblich bleiben die verlinkten Aufgaben und ihre Abhängigkeiten.

SR-B3-06, Einheitliche Antworten bei ID-Abfragen, Stufe `tief`: nachgeprüft am 19.12.2026 (Claude), bestanden.

Version 1.0 beginnt mit dem separaten Go für echte Belege (01, 31.8). Das Go für Stufe B
ohne echte Belege ist bereits erteilt. Scan folgt erst nach dem synthetischen Probelauf;
Upload und Mail sind ab dem gesonderten Go zulässig. Grundlage:
[Go/No-go](betrieb/go-no-go-18-12.md) und [Startcheckliste](betrieb/start-echtbelege.md).

Die Zuordnung unten nennt bei zusammengesetzten Aufgaben den für die Einordnung massgeblichen
offenen Anteil. «Später» umfasst auch optionale oder noch nicht terminierte Arbeiten, die
nicht als Voraussetzung für das Go zu echten Belegen ausgewiesen sind. Ihre eigenen Gates
und Abhängigkeiten gelten weiter.

## a) Erledigt und belegt

| Aufgabe | Stand und Beleg |
|---|---|
| [14: 47.11](../.kiro/specs/14-qr-rechnung/tasks.md) | [Lauf](spikes/golden-ergebnis.md#lauf-4711-nach-qr-rechnung-18122026) erfüllt Req 0.3 und 0.9; abgenommen durch Fabian am 19.12.2026. |
| [13: 44.5, 44.7](../.kiro/specs/13-security-review/tasks.md) | [Abschlussbericht](sicherheit/abschlussbericht-2026-12.md) am 21.12.2026 durch Fabian freigegeben; Security-Abnahme erteilt. Das gesonderte Go 31.8 bleibt offen. |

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

| Kennung | Neutraler Titel | Stufe | Status |
|---|---|---|---|
| 13-46.155 / SR-B13-04 | Konfiguration der Sicherungsüberwachung | mittel | Behoben, Restrisiko angenommen; Checkbox offen. [Bericht](sicherheit/abschlussbericht-2026-12.md) |

## c) Vor dem Go für echte Belege

Die Tabelle nennt auch offene Teilnachweise und ausdrücklich aufgeführte Abhängigkeiten;
ein Teilnachweis schliesst nicht zwingend die gesamte Aufgabe ab.

| Aufgabe | Offener Anteil und Beleg |
|---|---|
| [01: 5.4, 5.5](../.kiro/specs/01-archiv-kern/tasks.md) | Produktivbetrieb, Sicherung und Wiederherstellung: verbleibende Betriebsnachweise aus 31.4 und 31.7. [Startcheckliste](betrieb/start-echtbelege.md) |
| [01: 5.6, 5.9](../.kiro/specs/01-archiv-kern/tasks.md) | Für das Go erforderliche Überwachungs- und Alarmnachweise aus 31.5; weitere Kennzahlen können später folgen. [Überwachungsstatus](betrieb/ueberwachung-stufe-b.md) |
| [01: 5.7, 5.10](../.kiro/specs/01-archiv-kern/tasks.md) | Aktuelle Verfahrensbeschreibung am 20.12.2026 durch Fabian freigegeben; Notfallunterlagen laut Fabian bereitgestellt, versiegelt und versorgt, ohne privaten Probe-Schlüssel, nicht durch Claude geprüft. Gegenlesen folgt nach dem Go bis 31.01.2027; Ablage als PDF/A offen. [Startcheckliste](betrieb/start-echtbelege.md) |
| [01: 31.2](../.kiro/specs/01-archiv-kern/tasks.md) | Tatsächliche Stufenwerte und verbleibende Prüfungen belegen. |
| [01: 31.4](../.kiro/specs/01-archiv-kern/tasks.md) | Ergänzende Sicherungs- und Restore-Nachweise; der Lauf für beide Mandanten ist ein Teilnachweis. [Laufprotokoll](betrieb/restore-probe-lauf-2026-12.md) |
| [01: 31.5](../.kiro/specs/01-archiv-kern/tasks.md) | Übrige Überwachungs- und Alarmnachweise. |
| [01: 31.7](../.kiro/specs/01-archiv-kern/tasks.md) | Ausstehende Bereinigung und Wechselnachweise. |
| [01: 31.8](../.kiro/specs/01-archiv-kern/tasks.md) | Gesonderter Go/No-go-Entscheid nach Prüfung der Pflichtnachweise. |
| [01: 31.11, 31.14, 31.15](../.kiro/specs/01-archiv-kern/tasks.md) | Offene Abhängigkeiten und Betriebsnachweise der Restore-Probe 31.4. |
| [09: 30.2a](../.kiro/specs/09-produktivimport/tasks.md) | Jahresregel gemäss Aufgabe vor 31.8 prüfen. |

| Kennung | Neutraler Titel | Stufe | Status |
|---|---|---|---|
| 13-42.5 | Sicherheitsprüfung | – | Offen; Abhängigkeit von 42.6. |
| 13-42.6 | Erste Auswertung | – | Offen; Abhängigkeit von 44.5. |
| 13-44.2 | Testnachweise | – | [Abgleich](sicherheit/review-2026-12.md#liste-der-angriffs-tests) abgeschlossen: 46 von 46 nach dem Go-Massstab belegt; weitere Nachweise in 45.6. |
| 13-44.4 | Betriebsprüfung | – | Prüfliste am 20.12.2026 durch Fabian abgenommen. |
| 13-44.6 | Nachprüfung | – | Abgeschlossen; Nachweise in [Spec 13](../.kiro/specs/13-security-review/tasks.md). |
| 13-46.44 / SR-B8-05 | Schlüsselwechsel des Datenschlüssels | tief | nachgeprüft am 19.12.2026 (Claude), bestanden. |
| 13-46.60 / SR-B2-01 | Befund B2-01 | hoch | Nachprüfung bestanden; Gesamtaufgabe offen. |
| 13-46.100 / SR-B6-01 | Befund B6-01 | hoch | Teilnachweise vorhanden; Betriebsprüfung offen. |

Quelle für diese Aufgaben: [Spec 13](../.kiro/specs/13-security-review/tasks.md) und
[Entscheidungsblatt](sicherheit/abnahme-44-7-entscheidungsblatt.md).

## d) Nach dem Start, optional oder noch ohne Termin

| Aufgabe | Stand und Beleg |
|---|---|
| [01: 5.8, 31.9](../.kiro/specs/01-archiv-kern/tasks.md) | Bestandsübernahme und spätere Restore-Probe folgen dem Echtbeleg-Go; 31.9 vor dem Bestandsimport. |
| [01: 31.6](../.kiro/specs/01-archiv-kern/tasks.md) | Leistungsmessung darf nach dem Start erfolgen; kein Go-Gate (Entscheid 11.12.2026). |
| [01: O.8, O.11](../.kiro/specs/01-archiv-kern/tasks.md) | Optionen; Voraussetzungen und Entscheide stehen in den Aufgaben. |
| [03: 10.1, 10.2, 10.3, 10.6, 12.4](../.kiro/specs/03-zweiter-mandant/tasks.md) | Vertrags- und Einführungsarbeiten, Seed-Reste und Betriebsarbeiten für VHF/GSK; 10.2 weist konkrete Seed- und Nachweislücken aus (#868). |
| [04: 13.1, O.4](../.kiro/specs/04-wissensbasis/tasks.md) | Entscheid zur Löschung beziehungsweise spätere Beurteilung der Option offen. |
| [09: 28.4, 28.6, 29.10](../.kiro/specs/09-produktivimport/tasks.md) | Vor Nutzung des Scan-Eingangs; der [Probelauf](abnahme/09-probelauf.md) ist lokal vorbereitet, nicht abgenommen. |
| [09: 29.8a, 29.15](../.kiro/specs/09-produktivimport/tasks.md) | Startwerte vor ihrer produktiven Anwendung; Vergleich und erster Einsatz nach den Aufgabenabhängigkeiten. |
| [09: 30.1, 30.2, 30.3, 30.4, 30.5](../.kiro/specs/09-produktivimport/tasks.md) | Echtbeleg-Probelauf, Umstellung, Import und Abschluss folgen dem Go; Scan zusätzlich nach 29.10. |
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
| 13-46.124 / SR-B3-06 | Einheitliche Antworten bei ID-Abfragen | tief | Nachgeprüft am 19.12.2026 (Claude), bestanden. |
| 13-46.150 / SR-B11-01 | Befund B11-01 | mittel | Beobachtung aktiv; Go währenddessen zulässig. |
| 13-46.154 / SR-B13-03 | Befund B13-03 | mittel | Bis zur ersten Löschung echter Daten angenommen; Verfahren vorher erforderlich. |

## e) Entfallen oder ersetzt

| Aufgabe | Entscheid |
|---|---|
| [01: 5.11](../.kiro/specs/01-archiv-kern/tasks.md) | Durch Welle 31 ersetzt (Variante B, Entscheid 28.11.2026); die weitergeltenden Nachweise stehen dort. |
| [02: 8.1–8.6, O.1, O.2](../.kiro/specs/02-abgleich-chat/tasks.md) | AbaNinja-Anbindung entfällt (Entscheid 15.11.2026; O.2 bestätigt 16.11.2026). |
| [02: O.3](../.kiro/specs/02-abgleich-chat/tasks.md) | Entfällt (Entscheid 18.11.2026). |
| [04: O.5](../.kiro/specs/04-wissensbasis/tasks.md) | In 15.6–15.8 übernommen (Entscheid 18.11.2026), nicht nochmals als Option umsetzen. |
| [04: O.6](../.kiro/specs/04-wissensbasis/tasks.md) | Entfällt infolge 02 O.3 (Entscheid 18.11.2026). |
| [09: 28.11](../.kiro/specs/09-produktivimport/tasks.md) | Entfällt (E6, Entscheid 30.11.2026). |
