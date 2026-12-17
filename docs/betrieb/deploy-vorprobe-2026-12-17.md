# Deploy-Vorprobe vom Stand der Stufe B auf main

Datum: 17.12.2026
Vorversion: `387024b8702acef12cda36e37a4491f3c80499a2`
Ziel: `e26fd50f60d93643f3e6c8e40f970d5f1462a254`
Nur synthetische Daten; keine produktiven Systeme oder Daten verwendet.

## Ergebnis

**Bestanden; Blocker: nein.** Die Probe lief mit leerer und vorversionsmigrierter
Datenbank erfolgreich durch. Die Zielmigration dauerte 42.5 Sekunden; die API
meldete sich nach 87.3 Sekunden wieder bereit. Die API der Vorversion erreichte
nach dem technischen Rückweg ebenfalls Readiness. Gesamtdauer: 494.1 Sekunden.

`mandant pruefen` meldete vor und nach der Migration für beide Mandanten keine
Abweichungen und keine Verschlechterung; 13 beziehungsweise 15 Punkte waren
nicht prüfbar. Die Alarmzustellung wurde mit einem isolierten lokalen
Mail-Empfänger geprüft. Das Sicherungskommando lief im API-Dienst.

Der Deploy eines früheren Stands wurde am 17.12.2026 durchgeführt. Das ist
eine separate Tatsache und nicht Bestandteil dieser Vorprobe.

## Geprüft / nicht geprüft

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
