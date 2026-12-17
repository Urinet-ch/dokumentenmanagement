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
