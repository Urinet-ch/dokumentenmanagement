# Go/No-go am 18.12.2026

Stand der Unterlagen: 12.12.2026, abends. Diese Seite ordnet die Entscheide für den Wechsel am 17.12. und das Go am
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
Der [Notfallleitfaden](./notfall.md) ist ein öffentlicher Entwurf und ersetzt weder die versiegelten
Notfallunterlagen noch deren Prüfung und Freigabe.

Nach einem erteilten Go begleitet die [Checkliste für die erste Woche](./hypercare-erste-woche.md) den Betrieb.
Sie ersetzt weder den Go-Entscheid noch die gesonderte Freigabe echter Belege.

## Stand der Voraussetzungen

Die folgenden Repo-Links dokumentieren Status oder Verfahren, nicht die Durchführung auf einem Betriebssystem.
Ein Betriebsnachweis gilt erst, wenn Fabian den freigegebenen Lauf geprüft und geschützt dokumentiert hat.

| Gate | Zuständig | Termin | Nachweis / aktueller Stand | Status | Anleitung |
| --- | --- | --- | --- | --- | --- |
| 31.2 – Stufenwerte und Prüfungen für Stufe B | Fabian / Infra | 17.12.2026 | [Wechseldrehbuch](./wechsel-stufe-b.md); Repo- und Deploy-Prüfung nicht als Betriebsnachweis belegt | offen | [Wechseldrehbuch](./wechsel-stufe-b.md) |
| 31.4 – Sicherung und vollständige Restore-Probe mit synthetischen Daten | Fabian / Infra / QA | 16.12.2026 | [Restore-Nachweisentwurf](../abnahme/restore-probe-nachweise.md): lokale Prüfungen, kein vollständiger Lauf | offen | [Restore-Nachweisentwurf](../abnahme/restore-probe-nachweise.md) |
| 31.5 – Überwachung und Alarmierung | Fabian / Infra | 15.12.2026 | [Überwachungsstatus](./ueberwachung-stufe-b.md): nicht eingerichtet, kein Betriebsnachweis | offen | [Überwachung Stufe B](./ueberwachung-stufe-b.md) |
| 29.10 – synthetischer Probelauf | Fabian / QA | vor Schreibstopp am 16.12.2026 | [Abnahmebericht](../abnahme/09-probelauf.md): lokale Generalprobe; Gate nicht bewertet | lokal geprobt | [Anleitung Probelauf](./probelauf-synthetisch.md) |
| 31.7 – Wechsel und Bereinigung | Fabian / Infra | 17.12.2026 | [Wechselprotokoll-Vorlage](../abnahme/wechsel-stufe-b-vorlage.md): unausgefüllt, keine Ausführung belegt | offen | [Wechseldrehbuch](./wechsel-stufe-b.md) |
| 44.7 – Security-Abnahme | Review / Zweitlesung / Fabian | bis 15.12.2026, vor 31.7 | [Entscheidungsblatt 44.7](../sicherheit/abnahme-44-7-entscheidungsblatt.md); [Abschlussbericht](../sicherheit/abschlussbericht-2026-12.md): Entwurf, keine Abnahme | **Go von Fabian am 15.12.2026** (Abnahme 44.7 erteilt, Chat-Entscheid); die im [Entscheidungsblatt](../sicherheit/abnahme-44-7-entscheidungsblatt.md) genannten Bedingungen sind damit nicht nachgewiesen. Offen: SR-B8-03 (in Arbeit, Rest offen), Behandlung von SR-B12-02, offene Nachweise zu SR-B12-03, SR-B13-04 und SR-B14-01, Prüfliste Betrieb, passive ZAP-Baseline, Freigabe des Abschlussberichts | [Prüfliste Betrieb](../sicherheit/pruefliste-betrieb.md) |
| Rauchtest nach dem Stufe-B-Deploy | Fabian | 18.12.2026 | [Rauchtest-Anleitung](./rauchtest-go.md): kein Laufnachweis vorhanden | offen | [Rauchtest-Anleitung](./rauchtest-go.md) |
| 44.3/44.4 – Prüfliste Betrieb und passive ZAP-Baseline | Fabian; Infra unterstützt | vor 44.7 am 15.12.2026 | [Prüfliste](../sicherheit/pruefliste-betrieb.md) erstellt, Ausführung und [Staging-Baseline](./zap-baseline-staging.md) offen; [Abschlussbericht](../sicherheit/abschlussbericht-2026-12.md) | offen | [Prüfliste Betrieb](../sicherheit/pruefliste-betrieb.md) und [ZAP-Anleitung](./zap-baseline-staging.md) |
| Erster Sicherungslauf auf Stufe B | Fabian / Infra | 17.12.2026 | [Sicherungsanleitung](../../deploy/backup/README.md): Lauf und Prüfung nicht belegt | offen | [Sicherungsanleitung](../../deploy/backup/README.md) |
| Alarmzustellung für Überwachung, Probe und Sicherung | Fabian / Infra | 15.–17.12.2026 gemäss den jeweiligen Gates | [Überwachungsstatus](./ueberwachung-stufe-b.md) und [Restore-Nachweisentwurf](../abnahme/restore-probe-nachweise.md): Zustellung nicht geprüft | offen | [Überwachung Stufe B](./ueberwachung-stufe-b.md) und [Restore-Nachweisentwurf](../abnahme/restore-probe-nachweise.md) |
| Go Stufe B ohne echte Belege | Fabian | 18.12.2026 | [Security-Berichtsentwurf](../sicherheit/abschlussbericht-2026-12.md) und diese Liste; Entscheid am Go-Termin noch ausstehend | Entscheid Fabian | [Wechseldrehbuch](./wechsel-stufe-b.md) |

«Lokal geprobt» bezeichnet ausschliesslich lokale Prüfungen und ist keine Gate-Abnahme. «Entscheid Fabian» bezeichnet
den noch ausstehenden Go/No-go-Entscheid am 18.12.; der Entscheid vom 12.12. legt nur den geplanten Start ohne echte
Belege fest. Die [Aufgabenübersicht](../aufgabenstand-2026-12-09.md) ist eine historische Momentaufnahme.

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
   den Deploy-Workflow ausrollen und `urinet` anlegen. Vor Nutzung müssen der produktive Bucket, seine Sperren, der leere Start,
   Anmeldung, beide Zeitstempeldienste, Netz-/Secret-Trennung und Bereitschaft der Dienste im Wechselprotokoll belegt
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

- Fabian trifft den tatsächlichen Go/No-go-Entscheid am 18.12. ausschliesslich anhand der dann vorliegenden
  Betriebsnachweise. Das geplante Go gilt ohne echte Belege und öffnet keine Eingänge.
- Falls ein Pflichtnachweis fehlt oder die Wartefrist beziehungsweise Sperren am 17.12. nicht eingehalten sind,
  Wechsel und Bereinigung verschieben; Fabian entscheidet dann über den Folgetermin.

Die Security-Abnahme bis 15.12., die Restore-Probe am 16.12., der synthetische Probelauf vor dem Schreibstopp und
die übrigen offenen Nachweise bleiben Voraussetzungen, keine bereits getroffenen Freigaben. Der aktive
Penetrationstest und echte Dokumente folgen erst nach Behebung der hohen Befunde; der Test erfolgt auf einer
getrennten Testinstanz durch einen menschlichen Prüfer. Die Leistungsmessung 31.6 bleibt nach dem Start geschuldet,
ist aber kein Wechsel- oder Go-Gate.
