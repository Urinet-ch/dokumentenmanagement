# Go/No-go am 18.12.2026

Stand der Unterlagen: 11.12.2026. Diese Seite ordnet die Entscheide für den Wechsel am 17.12. und das Go am
18.12. Sie ist weder Betriebsanweisung noch Betriebsnachweis. Keine Häkchen, Betriebswerte, Zugangsdaten,
Beleginhalte oder personenbezogenen Angaben hier eintragen. Massgeblich bleiben die freigegebenen Verfahren,
die Aufgaben in den Specs und das geschützte Wechselprotokoll. Ein PR, Merge, Test oder diese Seite belegt
keinen erfolgreichen Betrieb.

Der Entscheid vom 11.12.2026 setzt Go und Stichtag auf den 18.12.2026. Aufgabe 31.6 darf nach dem Start erfolgen;
alle übrigen Gates bleiben. Bis zum Go bleiben echte Eingänge geschlossen. Die vollständige Nachweisliste steht in
der [Go/No-go-Checkliste](./start-echtbelege.md).

## Stand der Voraussetzungen

| Punkt | Stand am 11.12.2026 und Beleg | Zuständig und Termin |
| --- | --- | --- |
| 31.2 – Stufenwerte und Prüfungen | In `tasks.md` offen; `deploy/infomaniak/compose.yml` auf `main` beschreibt weiterhin Stufe A. | Backend/Infra; Repo-Prüfungen bis 11.12.; Merge und Deploy erst im Wechsel am 17.12. |
| 31.3 – Speicher und Schutz | Fabian bestätigte den zweiten Messlauf und die Netzprüfung; [Messbericht](../spikes/stufe-a-speicher.md). Stufe-B-Netze beim Wechsel erneut prüfen. | Fabian/Infra; Netzprüfung am 17.12. |
| 31.4 – Sicherung und Restore-Probe | Offen. Zwei grüne Workflow-Läufe vom 06.12. sind im [Nachweisentwurf](../abnahme/restore-probe-nachweise.md) erfasst, belegen aber nicht alle geforderten Systemprüfungen. #1214, #1206 und #1194 sind offene Teilvorbereitungen. | Fabian/Infra; bis 15.12. und vor 31.7. |
| 31.5 – Überwachung | Offen; #1222 ist Draft, kein Betriebsnachweis. | Fabian/Infra; bis 15.12. und vor 31.7. |
| 31.6 – Leistungsmessung | Offen; #1172 ist Draft. Repo-Vorbereitung ersetzt die Messung nicht. Sie darf nach dem Start erfolgen und ist kein Go-Gate. | Fabian/Infra; Termin noch festzulegen. |
| 29.10 – synthetischer Probelauf | Offen; Ergebnisbericht noch leer. | Fabian/QA; vor dem Schreibstopp am 16.12. |
| 31.7 – Wechsel und Bereinigung | Offen. #1209 ist gemergt und liefert Stopp-/Bereinigungswerkzeuge, aber keine Ausführung oder Betriebsabnahme. | Fabian/Infra; geplant 17.12. |
| 44.7 – Security-Abnahme Priorität 1 | Offen; Bericht und Freigabe fehlen. Spec 13 plant Welle 43 bis 14.12. und Welle 44 samt Abnahme bis 15.12.2026. | Review/Zweitlesung und Fabian; Abnahme bis 15.12., vor dem Go am 18.12.; das Review nicht kürzen. |
| 31.8 – Go/No-go | Offen. #1192 ist eine gemergte Checkliste mit Nachweisquellen, kein Go-Nachweis. | Fabian/QA; 18.12., nach 31.7 und 44.7. |

Die Zustände der PRs sind Momentaufnahmen; auch gemergte PRs belegen nur den Repository-Stand. Die
[Aufgabenübersicht](../aufgabenstand-2026-12-09.md) führt die Termine und Teilnachweise weiter.

## Entscheidsfolge am 17./18.12.

### Vor dem Wechsel: Restore-Probe und Überwachung

Die Sicherung samt Zweitkopie, vollständige Restore-Probe mit synthetischen Daten und Alarmprüfung aus 31.4 sowie
die Überwachung und Alarmierung aus 31.5 sind Voraussetzungen für 31.7, nicht nachgelagerte Schritte. Auch der
synthetische Probelauf 29.10 und die Abnahme 44.7 müssen vor dem Wechsel beziehungsweise Go nachgewiesen sein.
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
Überwachung nach dem Wechsel, funktionierende Alarmierung, Security-Abnahme 44.7 sowie alle übrigen
Voraussetzungen. Die Stufe-A-Restore-Probe nach 31.4 ersetzt nicht die spätere Stufe-B-Probe 31.9.

**Go** erteilt ausschliesslich Fabian und dokumentiert es im Wechselprotokoll, wenn alle vor dem Start geforderten
Nachweise vorliegen und kein No-go-Kriterium offen ist. Erst danach folgt der begrenzte Echtbeleg-Probelauf 30.1;
die regulären Eingänge nach 30.2 folgen nur gemäss deren Gate. Nach dem Probelauf mit echten Belegen und vor dem
Bestandsimport bleibt 31.9 erforderlich.

**No-go:** Jeder fehlende, widersprüchliche oder nicht erfolgreiche Pflichtnachweis bedeutet: keine echten Belege,
keine Freigabe der normalen Eingänge. Fabian entscheidet über Stichtag und Massnahmen; ein erfolgreiches
Repository- oder PR-Ergebnis ersetzt diese Entscheidung nicht.

**Rückweg:** Vor dem ersten echten Beleg bleiben Eingänge geschlossen und Korrekturen laufen ausschliesslich
über den freigegebenen Betriebsweg. Nach Eingang echter Belege nicht auf Stufe A mit verkürzten Sperren
zurückschalten und keine produktiven Dateien oder Bucket-Versionen verwerfen. Bei einem Fehler weitere Eingänge
stoppen und nach dem freigegebenen Wiederherstellungsverfahren vorgehen.

## Offen für Fabian

- Die Abnahme 44.7 muss vor dem Go liegen; der derzeit dokumentierte Richtwert der Spec 13 liegt danach.
  Termin und vollständiger Review-Umfang sind zu klären. Ein gekürztes Review ist kein Ersatz.
- Vor 31.7 sind die vollständigen Betriebsnachweise für 31.2, 31.4 und 31.5 sowie der synthetische Probelauf 29.10
  vorzulegen. Für 31.4 bleiben unter anderem der vollständige Sicherungs-/Restore-Lauf, die negativen
  Berechtigungstests, die gemessene Laufzeit und der Wiederanlauf offen; für 31.5 die aktive Überwachung und
  getesteten Alarme.
- Die tatsächliche 24-Stunden-Frist seit dem letzten Upload und das Ende aller Sperren sind am Ziel zu prüfen.
  Werden beide Bedingungen am 17.12. nicht erfüllt, Bereinigung und Stufe-B-Deploy verschieben.
- Vor dem ersten Probe-Lauf den abweichenden Stand der Probe-Ressourcenangaben in Spec 01, `tech.md` und den
  Nachweisunterlagen mit dem freigegebenen Betriebskonzept abgleichen; keine lokale Annahme als Laufzeitvorgabe
  verwenden.
- 31.6 bleibt geschuldet, ist aber kein Go-Gate; Fabian/Infra legen den Termin für die Messung nach dem Start fest.
