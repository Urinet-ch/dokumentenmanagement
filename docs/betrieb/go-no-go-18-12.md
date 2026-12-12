# Go/No-go am 18.12.2026

Stand der Unterlagen: 12.12.2026. Diese Seite ordnet die Entscheide für den Wechsel am 17.12. und das Go am
18.12. Sie ist weder Betriebsanweisung noch Betriebsnachweis. Keine Häkchen, Betriebswerte, Zugangsdaten,
Beleginhalte oder personenbezogenen Angaben hier eintragen. Massgeblich bleiben die freigegebenen Verfahren,
die Aufgaben in den Specs und das geschützte Wechselprotokoll. Ein PR, Merge, Test oder diese Seite belegt
keinen erfolgreichen Betrieb.

**Entscheid Fabian vom 12.12.2026:** Geplant ist ein Go für Stufe B am 18.12. **ohne echte Belege**. Echte
Eingänge bleiben geschlossen; auch Kopien echter Belege sind ausgeschlossen. Der aktive Penetrationstest und
echte Belege folgen erst nach Behebung der hohen Befunde; der Test braucht eine getrennte Testinstanz und einen
menschlichen Prüfer. Die Security-Abnahme 44.7 bleibt vor dem Wechsel 31.7 erforderlich; der externe Test 45.4
folgt nach 44.7. Die formelle Freigabe nach 31.8 für echte Belege bleibt offen. Ein Go für Stufe B ohne echte
Belege ist keine solche Freigabe. Die übrigen geltenden Wechselvoraussetzungen bleiben bestehen. Aufgabe 31.6 darf
nach dem Start erfolgen. Die vollständige Nachweisliste für echte Belege steht in
der [Go/No-go-Checkliste](./start-echtbelege.md).

Die [Checkliste](./start-echtbelege.md) und das [Wechseldrehbuch](./wechsel-stufe-b.md) unterscheiden ebenfalls
zwischen dem Start ohne echte Belege und deren gesonderter Freigabe. Die unveränderten Spec-Abhängigkeiten
einschliesslich 44.7 vor 31.7 bleiben verbindlich.

Nach einem erteilten Go begleitet die [Checkliste für die erste Woche](./hypercare-erste-woche.md) den Betrieb.
Sie ersetzt weder den Go-Entscheid noch die gesonderte Freigabe echter Belege.

## Stand der Voraussetzungen

| Punkt | Stand am 12.12.2026 und Beleg | Zuständig und Termin |
| --- | --- | --- |
| 31.2 – Stufenwerte und Prüfungen | In `tasks.md` offen; `deploy/infomaniak/compose.yml` auf `main` beschreibt weiterhin Stufe A. | Backend/Infra; Repo-Prüfungen bis 11.12.; Merge und Deploy erst im Wechsel am 17.12. |
| 31.3 – Speicher und Schutz | Fabian bestätigte den zweiten Messlauf und die Netzprüfung; [Messbericht](../spikes/stufe-a-speicher.md). Stufe-B-Netze beim Wechsel erneut prüfen. | Fabian/Infra; Netzprüfung am 17.12. |
| 31.4 – Sicherung und Restore-Probe | Offen. Zwei grüne Workflow-Läufe vom 06.12. sind im [Nachweisentwurf](../abnahme/restore-probe-nachweise.md) erfasst, belegen aber nicht alle geforderten Systemprüfungen. #1214, #1206 und #1194 sind gemergte Teilvorbereitungen, keine Betriebsabnahme. | Fabian/Infra; Restore-Probe am 16.12. und vor 31.7. |
| 31.5 – Überwachung | Offen; #1222 ist gemergte Vorbereitung, kein Betriebsnachweis. | Fabian/Infra; bis 15.12. und vor 31.7. |
| 31.6 – Leistungsmessung | Offen; #1172 ist Draft. Repo-Vorbereitung ersetzt die Messung nicht. Sie darf nach dem Start erfolgen und ist kein Go-Gate. | Fabian/Infra; Termin noch festzulegen. |
| 29.10 – synthetischer Probelauf | Offen; Ergebnisbericht noch leer. | Fabian/QA; vor dem Schreibstopp am 16.12. |
| 31.7 – Wechsel und Bereinigung | Offen. #1209 ist gemergt und liefert Stopp-/Bereinigungswerkzeuge, aber keine Ausführung oder Betriebsabnahme. | Fabian/Infra; geplant 17.12. |
| 44.7 – Security-Abnahme Priorität 1 | Offen; Bericht und Freigabe fehlen. Spec 13 plant Welle 43 bis 14.12. und Welle 44 samt Abnahme bis 15.12.2026. Der aktive Penetrationstest folgt nach 44.7 unter den oben genannten Bedingungen. | Review/Zweitlesung und Fabian; Abnahme bis 15.12., vor 31.7; das Review nicht kürzen. |
| 31.8 – Go/No-go für echte Belege | Offen. #1192 ist eine gemergte Checkliste mit Nachweisquellen, kein Go-Nachweis. | Fabian/QA; nach 31.7 und 44.7, gesondert vom geplanten Start ohne echte Belege. |
| Repository und Deploy | Stufe-A-Stand `7b422529a` ist am 12.12. deployt; er enthält Changeset 200, Traefik-Grenze #1219, Partner anlegen #1223 und Jahresregel #1225. Infra-Änderungen Urinet-ch/infomaniak-vps#49 und Urinet-ch/infomaniak-vps#50 sind gemergt und installiert. | Stufe-A-Deploy erfolgt; Wechsel und Betriebsnachweise bleiben offen. |
| Grenzen | Die PNG-Ausgabegrenze beträgt 24 MiB (#1224). Grossscan-Fix #1221 mit 1 GiB für den Werkzeugdienst ist noch nicht deployt; der Compose- und Budgetentscheid sowie Hinweise im PR bleiben offen. | #1221 ist offen; Freigabe und Deploy stehen aus. |

Die Zustände der PRs sind Momentaufnahmen; auch gemergte PRs belegen nur den Repository-Stand. Die
[Aufgabenübersicht](../aufgabenstand-2026-12-09.md) hält den früheren Stand und die Teilnachweise fest.

## Entscheidsfolge am 17./18.12.

### Vor dem Wechsel: Restore-Probe und Überwachung

Die Sicherung samt Zweitkopie, vollständige Restore-Probe mit synthetischen Daten und Alarmprüfung aus 31.4 sowie
die Überwachung und Alarmierung aus 31.5 sind Voraussetzungen für 31.7, nicht nachgelagerte Schritte. Auch der
synthetische Probelauf 29.10 und die Security-Abnahme 44.7 müssen vor dem Wechsel nachgewiesen sein. Die
Restore-Probe ist für den 16.12. geplant.
Die Repo-Tests und die vorhandenen Workflow-Läufe sind dafür allein nicht ausreichend.

**Abbruch:** Ein Systemlauf, ein erforderlicher Alarm, ein Zählvergleich oder ein Betriebsnachweis fehlt, ist rot
oder lässt sich nicht dem freigegebenen Stand zuordnen. In diesem Fall keinen Wechsel beginnen; Fabian entscheidet
über Massnahmen und Termin. Bis dahin bleibt Stufe A auf Testdaten beschränkt.

### 17.12: Wechsel, dann Bereinigung

1. **Vorprüfung und letzter Stufe-A-Deploy.** Fabian/Infra gleichen freigegebene Compose-Datei, Ziel, Inventar,
   Bereitschaft der anderen Anwendungen und alle Gates ab. Nach dem Schreibstopp am 16.12. darf der letzte
   Stufe-A-Deploy keine neuen Schreibzugriffe eröffnen. Die Stufe-B-Netze sind gesondert zu prüfen.

   **Abbruch:** Ein Gate fehlt, das Ziel oder Inventar ist unvollständig, ein Eingang schreibt noch oder die
   Stufe-B-Konfiguration ist nicht freigegeben. **Rückweg:** vor der Bereinigung im Testbetrieb bleiben und den
   Wechsel verschieben.

2. **Testbestand bereinigen.** Erst nach dem letzten Upload mindestens 24 Stunden warten und sicherstellen, dass
   sämtliche betroffenen Sperren abgelaufen sind. Danach nur den vollständig inventarisierten Stufe-A-Testbestand
   nach dem freigegebenen Verfahren ohne Bypass bereinigen. Zugangsdaten und Daten-/Manifest-Schlüssel bleiben;
   Test- und Scan-Eingänge, Datenbanken, Buckets und Testschlüssel sind getrennt zu prüfen. Das Wechselprotokoll
   hält nur IDs und Zähler fest.

   **Abbruch:** Die 24-Stunden-Frist oder Sperren sind nicht abgelaufen, der letzte Upload ist unklar, ein Bestand
   ist nicht vollständig inventarisiert, die Herkunft ist unklar oder es wird eine nichtsynthetische Datei
   gefunden. Keine Sperre umgehen oder verkürzen.

   **Rückweg:** Die Bereinigung ist endgültig; ein Rollback stellt gelöschte Testdaten nicht wieder her. Bei
   Teilfehlern weitere Löschungen und den Stufe-B-Deploy stoppen, nichts mit Bypass erzwingen und Fabian
   entscheiden lassen. Ein identischer Rückbau auf Stufe A ist nicht belegt.

3. **Stufe B bereitstellen.** Erst nach vollständig bestätigter Bereinigung den freigegebenen Stufe-B-Stand über
   den Deploy-Workflow ausrollen. Vor Nutzung müssen der produktive Bucket, seine Sperren, der leere Start,
   Anmeldung, Zeitstempeldienst, Netz-/Secret-Trennung und Bereitschaft der Dienste im Wechselprotokoll belegt
   sein.

   **Abbruch:** Deploy, Health, Netzprüfung, Anmeldung oder Zielabgleich schlägt fehl. Echte Belege bleiben
   gesperrt. Der Workflow-Rollback setzt Images zurück, nicht automatisch Compose-Konfiguration, Volumes oder
   Datenbankschema; ein gesunder Rückweg ist daher nicht vorausgesetzt. Nur nach dem freigegebenen
   Deploy-/Rollback-Verfahren weiterarbeiten.

### 18.12: Betriebsprüfung und Go/No-go

Vor dem Entscheid prüft Fabian die Nachweise der Checkliste am tatsächlich ausgerollten Stand: Health und
Überwachung nach dem Wechsel, funktionierende Alarmierung und die geltenden Wechselvoraussetzungen einschliesslich
der vor dem Wechsel erforderlichen Security-Abnahme 44.7.
Die Stufe-A-Restore-Probe nach 31.4 ersetzt nicht die spätere Stufe-B-Probe 31.9.

**Go ohne echte Belege** erteilt ausschliesslich Fabian und dokumentiert es im Wechselprotokoll, wenn die dafür
geltenden Nachweise vorliegen und kein entsprechendes No-go-Kriterium offen ist. Echte Eingänge bleiben geschlossen.
Der spätere Entscheid für echte Belege setzt die Behebung der hohen Befunde und die vollständige Security-Abnahme
44.7 voraus; die geltenden Nachweise nach 31.8 bleiben erforderlich. Der aktive Penetrationstest folgt ebenfalls
erst nach Behebung der hohen Befunde und 44.7 unter den oben genannten Bedingungen. Erst nach der gesonderten Freigabe folgt der begrenzte
Echtbeleg-Probelauf 30.1; reguläre Eingänge nach 30.2 folgen nur gemäss deren Gate. Nach dem Probelauf mit echten
Belegen und vor dem Bestandsimport bleibt 31.9 erforderlich.

**No-go:** Jeder fehlende, widersprüchliche oder nicht erfolgreiche Pflichtnachweis verhindert die zugehörige
Freigabe. Echte Belege und normale Eingänge bleiben bis zur gesonderten Freigabe gesperrt. Fabian entscheidet
über Termin und Massnahmen; ein erfolgreiches Repository- oder PR-Ergebnis ersetzt diese Entscheidung nicht.

**Rückweg:** Vor dem ersten echten Beleg bleiben Eingänge geschlossen und Korrekturen laufen ausschliesslich
über den freigegebenen Betriebsweg. Nach Eingang echter Belege nicht auf Stufe A mit verkürzten Sperren
zurückschalten und keine produktiven Dateien oder Bucket-Versionen verwerfen. Bei einem Fehler weitere Eingänge
stoppen und nach dem freigegebenen Wiederherstellungsverfahren vorgehen.

## Offen für Fabian

- Vor dem Wechsel bleibt die vollständige Abnahme 44.7 erforderlich. Der aktive Penetrationstest folgt nach 44.7
  und Behebung der hohen Befunde, mit getrennter Testinstanz und menschlichem Prüfer. Echte Belege bleiben bis zur
  gesonderten Freigabe gesperrt. Ein gekürztes Review ist kein Ersatz.
- Vor 31.7 sind die vollständigen Betriebsnachweise für 31.2, 31.4 und 31.5 sowie der synthetische Probelauf 29.10
  vorzulegen. Für 31.4 bleiben unter anderem der vollständige Sicherungs-/Restore-Lauf, die negativen
  Berechtigungstests, die gemessene Laufzeit und der Wiederanlauf offen; für 31.5 die aktive Überwachung und
  getesteten Alarme.
- Die tatsächliche 24-Stunden-Frist seit dem letzten Upload und das Ende aller Sperren sind am Ziel zu prüfen.
  Werden beide Bedingungen am 17.12. nicht erfüllt, Bereinigung und Stufe-B-Deploy verschieben.
- Die Restore-Probe ist für den 16.12. vorgesehen; der Betriebsnachweis bleibt offen.
- 31.6 bleibt geschuldet, ist aber kein Go-Gate; Fabian/Infra legen den Termin für die Messung nach dem Start fest.
