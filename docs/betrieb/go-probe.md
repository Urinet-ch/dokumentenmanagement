# Öffentliche Go-Probe

Vor dem Go für echte Belege und nach jedem Deploy auf dem eigenen Rechner aus der Wurzel des Checkouts ausführen. Die Probe liest nur öffentliche
Antworten; sie verwendet weder Anmeldung noch Cookies oder Secrets. Benötigt werden Bash, `curl`,
`openssl` und `jq`. Beide Adressen müssen HTTPS-Ursprünge ohne Pfad oder Zugangsdaten sein und werden
aus dem freigegebenen Betriebsverfahren übernommen:

```sh
export ARCHIV_BASIS_URL='<Archiv-Basis-URL>'
export ARCHIV_AUTH_URL='<Anmelde-Basis-URL>'
tools/go-probe.sh
```

Alternativ `tools/go-probe.sh --json --zeitgrenze 10` für JSON-Ausgabe ausführen; jeder Aufruf startet
eine eigene Probe. `--zeitgrenze` setzt die Zeitgrenze je HTTPS-Anfrage in Sekunden (Standard: 8,
zulässig: 1 bis 9999). `--json` liefert
ein Array mit `name`, `status` und `begruendung`. Exit 0 bedeutet ausschliesslich, dass alle
aufgeführten Prüfungen bestanden sind; Exit 1 meldet mindestens eine Abweichung, Exit 2 einen
Bedienungs- oder Werkzeugfehler. Weiterleitungen werden nicht verfolgt.

| Zeile | Bedeutung |
| --- | --- |
| Startseite | HTTPS-Anfrage liefert 200. |
| Zertifikat | TLS-Prüfung bestanden und Zertifikat mindestens 14 Tage gültig. |
| Strict-Transport-Security, X-Content-Type-Options, Content-Security-Policy, Referrer-Policy | Header der Startseite vorhanden; HSTS hat eine positive `max-age`, X-Content-Type-Options den Wert `nosniff`. HSTS setzt Traefik, die übrigen setzt die Anwendung. |
| Liveness, Liveness-Inhalt | Der öffentliche Endpunkt `/q/health/live` liefert 200 und Status `UP`. **Liveness belegt keine Readiness.** |
| Admin-Konsole, Realm master | Öffentliche Anfrage wird mit 403 oder 404 abgewiesen. |
| OIDC-Discovery, OIDC-Discovery-Inhalt | Discovery des Archiv-Realms liefert 200 und den erwarteten Issuer. |
| Metriken nicht öffentlich, Readiness nicht öffentlich | `/q/metrics` und `/q/health/ready` liefern 403 oder 404. Dies prüft nur die öffentliche Sperre, nicht den Readiness-Zustand. |
| API ohne Anmeldung | Die drei fest gewählten GET-Pfade aus der OpenAPI liefern ohne Anmeldung 401. |
| Server-Header | Keine der für Status und Header abgerufenen Antworten nennt dort eine Version; die separaten Inhalts- und Zertifikatsabfragen werden dafür nicht ausgewertet. |

Bei **FEHLT** Go beziehungsweise Abnahme des Deploys nicht allein anhand dieser Probe freigeben.
URLs und lokale Netzverbindung prüfen, die Probe wiederholen und den zuständigen Betrieb über den
freigegebenen Weg zur Prüfung der betroffenen Route, Header oder Zertifikatskette beiziehen.
Keine Antwortinhalte oder Zugangsdaten weitergeben. Interne Readiness, Monitoring, Sicherung und
weitere Go-Nachweise sind separat über die freigegebenen Betriebswege zu prüfen.

Der lokale Test `tools/tests/go-probe-test.sh` verwendet einen synthetischen HTTPS-Stub und braucht
zusätzlich Python 3; er kontaktiert keine produktiven Dienste und läuft nicht automatisch in der CI.
