# Deploy-Vorprobe vom Stand der Stufe B auf main

Stand: 17.12.2026. Geplanter Vergleich: `387024b87` zu `origin/main`
(lokal aufgelöst als `b23d22936`). Ausschliesslich synthetische Daten; kein
Zugriff auf Betriebssysteme oder produktive Dienste.

## Ergebnis

**Nicht ausgeführt.** Docker antwortete, aber während der Wartezeit liefen
fortlaufend nicht zu dieser Vorprobe gehörende lokale Testläufe; es kamen
weitere hinzu. Um diese Läufe nicht zu beeinträchtigen, wurden weder Images
gebaut noch Migration, Dienste oder Maven-Tests gestartet. Docker wurde nicht
angehalten oder bereinigt. Es gibt daher keine Messwerte zur Migrationsdauer
oder zum Unterbruch.

Der lokale Probe-Harness wurde erweitert, um beide Mandanten anzulegen, einen
synthetischen Vorversionsfehler zu erzeugen, die Migration und Readiness zu
messen, die App-Rechte und das neue Alarmereignis zu prüfen und den Start der
Vorversion auf dem migrierten Schema zu versuchen. Die gezielten
Python-Tests bestanden (17 bestanden, 1 Docker-Integrationstest übersprungen).
Das bestätigt nur den Harness, nicht den Upgrade-Ablauf.

## Offen

- **KBVORPROBE-01 – Upgrade-Lauf, Stufe offen, Status offen:** Nach Ende der
  übrigen Docker-Läufe erneut ausführen und Migration, Unterbruch,
  `mandant pruefen`, App-Rechte, Alarm-Mail und Rückweg protokollieren.
- Anmeldung, Dokumente, Mandantentrennung und Mailzustellung auf der migrierten
  Datenbank sind ebenfalls nicht nachgewiesen. Es wurde kein Rückschluss aus
  einem Test auf frischer Datenbank gezogen.
