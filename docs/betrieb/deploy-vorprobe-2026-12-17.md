# Deploy-Vorprobe vom Stand der Stufe B auf main

Datum: 17.12.2026
Vorversion: `387024b8702acef12cda36e37a4491f3c80499a2`
Ziel: `de6c2f5a04c0c9de7490159bbf92713dc3ea9ab0`
Nur synthetische Daten; keine produktiven Systeme oder Daten verwendet.

## Ergebnis

**Bestanden; Blocker: nein.** Die Probe lief mit leerer und vorversionsmigrierter
Datenbank erfolgreich durch. Die Zielmigration dauerte 69.6 Sekunden; die API
meldete sich nach 117.7 Sekunden wieder bereit. Die API der Vorversion erreichte
nach dem Rückweg ebenfalls Readiness.

`mandant pruefen` meldete für beide Mandanten keine Abweichungen. Der Vergleich
vor und nach der Migration zeigte keine Verschlechterung; die Pflichtpunkte
wurden weiterhin geprüft. App-Rechte, Alarmtabellen sowie die Abgrenzung alter
und neuer Fehleraufträge waren ebenfalls erfolgreich. Das Sicherungskommando
lief im API-Dienst. Der Harness wurde erfolgreich beendet.

Der Deploy dieses Stands wurde am 17.12.2026 erfolgreich durchgeführt. Das ist
eine separate Tatsache und nicht Bestandteil der Vorprobe.

## Geprüft / nicht geprüft

| Prüfung | Ergebnis |
| --- | --- |
| Leere Datenbank und Migration Vorversion → Ziel | Bestanden |
| Zielmigration | Bestanden, 69.6 Sekunden |
| Unterbruch bis Readiness der Ziel-API | 117.7 Sekunden |
| Rückweg mit der Vorversion | Bestanden; Readiness erreicht |
| `mandant pruefen` vor und nach der Migration | Bestanden für beide Mandanten; keine Verschlechterung, keine Abweichungen |
| Alarmtabellen und App-Rechte | Bestanden für beide Mandanten |
| Alter Fehlerauftrag / neuer Fehlerauftrag | Bestanden: alter Auftrag ohne Alarm, neuer Auftrag mit genau einem Alarm |
| Sicherungskommando im API-Dienst | Bestanden |
| Anmeldung | Nicht geprüft |
| Lesen eines vor der Migration angelegten Dokuments | Nicht geprüft |
| Mandantentrennung auf Anwendungsebene | Nicht geprüft |
| Tatsächliche Alarmzustellung per E-Mail | Nicht geprüft; geprüft wurden Datenbankeinträge |

Die gezielten Harness-Tests bestanden: 22 bestanden, ein expliziter Docker-
Integrationstest übersprungen.

## Vorprobe mit Mail-Prüfung: Ziel `e26fd50f`

Vorversion: `387024b8702acef12cda36e37a4491f3c80499a2`
Ziel: `e26fd50f60d93643f3e6c8e40f970d5f1462a254`
Nur synthetische Daten; keine produktiven Systeme oder Daten verwendet.

**Bestanden; Blocker: nein.** Die Probe lief mit leerer und vorversionsmigrierter
Datenbank erfolgreich durch. Die Zielmigration dauerte 42.5 Sekunden; die API
meldete sich nach 87.3 Sekunden wieder bereit. Die API der Vorversion erreichte
nach dem technischen Rückweg ebenfalls Readiness. Gesamtdauer: 494.1 Sekunden.

`mandant pruefen` meldete vor und nach der Migration für beide Mandanten keine
Abweichungen und keine Verschlechterung; 13 beziehungsweise 15 Punkte waren
nicht prüfbar. Die Alarmzustellung wurde mit einem isolierten lokalen
Mail-Empfänger geprüft. Das Sicherungskommando lief im API-Dienst.

| Prüfung | Ergebnis |
| --- | --- |
| Leere Datenbank und Migration Vorversion → Ziel | Bestanden |
| Zielmigration | Bestanden, 42.5 Sekunden |
| Unterbruch bis Readiness der Ziel-API | 87.3 Sekunden |
| Technischer Rückweg mit der Vorversion | Bestanden; Readiness erreicht |
| `mandant pruefen` vor und nach der Migration | Bestanden für beide Mandanten; keine Verschlechterung, einzelne Punkte nicht prüfbar |
| Alarmtabellen und App-Rechte | Bestanden für beide Mandanten |
| Alter Fehlerauftrag / neuer Fehlerauftrag | Bestanden: alter Auftrag ohne Alarm, neuer Auftrag mit genau einem Alarm |
| Alarmzustellung per E-Mail | Bestanden für beide Mandanten mit lokalem Testempfänger |
| Sicherungskommando im API-Dienst | Bestanden |
| Anmeldung | Nicht geprüft |
| Lesen eines vor der Migration erfassten und bestätigten Dokuments | Nicht geprüft |
| Mandantentrennung auf Anwendungsebene in beide Richtungen | Nicht geprüft |
| Fachlicher Rückweg | Nicht geprüft |

## Vorprobe mit Alarmtabellen in der Vorversion: erster Lauf

Vorversion: `c018d7366`
Ziel: `83de67884`

**Gescheitert.** Die Zustellung der alten Aufträge für beide Mandanten wurde
geprüft. Die Zustellung der neuen Aufträge blieb innerhalb der Wartezeit aus:
Der Alarmtakt lässt nach der ersten Meldung eine Stunde verstreichen.
Gesamtdauer: 585.6 Sekunden. Der Rückweg wurde nicht erreicht.

## Vorprobe mit Alarmtabellen in der Vorversion: Wiederholung

Vorversion: `c018d7366`
Ziel: `83de67884`
Nur synthetische Daten; keine produktiven Systeme oder Daten verwendet.

**Bestanden.** Die Probe lief mit leerer und vorversionsmigrierter Datenbank
erfolgreich durch. Die Zielmigration dauerte 42.7 Sekunden, der Unterbruch bis
zur Readiness 114.0 Sekunden. Die Vorversions-API erreichte nach dem technischen
Rückweg Readiness. Gesamtdauer: 635.0 Sekunden.

Für beide Mandanten wurden je ein alter und ein neuer Fehlerauftrag mit genau
einer zugeordneten Mail geprüft. Zwischen den beiden Prüfungen wurde der
Alarmtakt in der synthetischen Datenbank um eine Stunde vorgestellt.
`mandant pruefen` meldete keine Abweichung oder Verschlechterung; 13
beziehungsweise 15 Punkte waren nicht prüfbar. Das Sicherungskommando lief im
API-Dienst.

Anmeldung, Lesen eines vor der Migration erfassten und bestätigten Dokuments,
Mandantentrennung auf Anwendungsebene in beide Richtungen und fachlicher Rückweg
bleiben nicht geprüft.

## Vorprobe mit Alarmtabellen: Ziel `731f8308d`

Vorversion: `c018d7366`
Ziel: `731f8308d`
Nur synthetische Daten; keine produktiven Systeme oder Daten verwendet.

**Bestanden.** Die Probe lief mit leerer und vorversionsmigrierter Datenbank
erfolgreich durch. Die Zielmigration dauerte 97.6 Sekunden, der Unterbruch bis
zur Readiness 186.4 Sekunden. Die Vorversions-API erreichte nach dem technischen
Rückweg Readiness. Gesamtdauer: 918.2 Sekunden.

Für beide Mandanten wurden je ein alter und ein neuer Fehlerauftrag mit genau
einer zugeordneten Mail geprüft. Zwischen den beiden Prüfungen wurde der
Alarmtakt in der synthetischen Datenbank um eine Stunde vorgestellt.
`mandant pruefen` meldete keine Abweichung oder Verschlechterung; 13
beziehungsweise 15 Punkte waren nicht prüfbar. Das Sicherungskommando lief im
API-Dienst.

Anmeldung, Lesen eines vor der Migration erfassten und bestätigten Dokuments,
Mandantentrennung auf Anwendungsebene in beide Richtungen und fachlicher Rückweg
bleiben nicht geprüft.

## Vorprobe nach Korrektur der Seed-Prüfung: Ziel `cd8c304e7`

Vorversion: `c018d7366`
Ziel: `cd8c304e7` (Branch `lokal/kbseedpruefen`, auf `main` `5306f1f8a`)
Nur synthetische Daten; keine produktiven Systeme oder Daten verwendet.

Anlass: Im Fall «upgrade» meldete `mandant pruefen` nach der Migration für
beide Mandanten «Seed: FEHLT». Der Vergleich mit dem bei der Anlage
gespeicherten Seed berücksichtigte später ergänzte optionale Felder
(`qrReferenzMuster`, Changeset 234) als Abweichung. Der Seed-Punkt ignoriert
jetzt fehlende und `null`-Felder sowie das Muster; ob das Muster eingespielt
ist, prüft die Konfiguration. Echte Abweichungen werden weiter erkannt
(Gegentest in `MandantPruefenKommandoTest`). Kein neues Changeset.

**Bestanden.** Leere und vorversionsmigrierte Datenbank liefen durch.
Unterbruch bis zur Readiness nach dem Upgrade: 87.8 Sekunden, Gesamtdauer
523.2 Sekunden. `mandant pruefen` meldete für `urinet` und `fabian-aschwanden`
nach der Migration «Seed: OK» und keine Abweichung; 13 beziehungsweise 15
Punkte waren nicht prüfbar.
