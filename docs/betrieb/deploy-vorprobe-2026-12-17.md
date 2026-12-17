# Deploy-Vorprobe vom Stand der Stufe B auf main

Datum: 17.12.2026
Vorversion: `387024b8702acef12cda36e37a4491f3c80499a2`
Ziel: `de6c2f5a04c0c9de7490159bbf92713dc3ea9ab0`
Nur synthetische Daten; keine produktiven Systeme oder Daten verwendet.

## Ergebnis

**Gescheitert; Blocker: ja.** Die Zielmigration lief durch. Die API wurde nach
82.9 Sekunden wieder als bereit gemeldet, und die API der Vorversion erreichte
nach dem Rückweg ebenfalls Readiness. Die Mandantenprüfung meldete jedoch bei
einem Prüflauf `Belegdatum: FEHLT`; bei beiden Prüfläufen fehlte ein expliziter
Prüfpunkt «Konfiguration». Diese Abweichungen wurden nicht übergangen.

Die Zielmigration dauerte 40.3 Sekunden. Die beiden Alarmtabellen, die
App-Rechte und das Verhalten bei alten und neuen Fehleraufträgen wurden für
beide synthetischen Mandanten geprüft. Das Sicherungskommando lief im
API-Dienst. Der Harness wurde nach diesem Ergebnis mit Status 1 beendet.

## Geprüft / nicht geprüft

| Prüfung | Ergebnis |
| --- | --- |
| Migration Vorversion → Ziel | Bestanden, 40.3 Sekunden |
| Unterbruch bis Readiness der Ziel-API | 82.9 Sekunden |
| Rückweg mit der Vorversion | Bestanden; Readiness erreicht |
| `mandant pruefen` für beide Mandanten | Nicht bestanden: ein Prüflauf meldete `Belegdatum: FEHLT`; beiden Berichten fehlte «Konfiguration» |
| Alarmtabellen und App-Rechte | Bestanden für beide Mandanten |
| Alter Fehlerauftrag / neuer Fehlerauftrag | Bestanden: alter Auftrag ohne Alarm, neuer Auftrag mit genau einem Alarm |
| Sicherungskommando im API-Dienst | Bestanden |
| Anmeldung | Nicht geprüft |
| Lesen eines vor der Migration angelegten Dokuments | Nicht geprüft |
| Mandantentrennung | Nicht geprüft |
| Tatsächliche Alarmzustellung per E-Mail | Nicht geprüft; geprüft wurden Datenbankeinträge |

Die gezielten Harness-Tests bestanden: 22 bestanden, ein expliziter Docker-
Integrationstest übersprungen. Der vollständige Probe-Lauf wurde separat
ausgeführt; sein Ergebnis ist oben ausgewiesen.
