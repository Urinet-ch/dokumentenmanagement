# Bestandsaufnahme für Spec 10 «Bereitstellung per Knopfdruck»

**Stand:** 03.12.2026. Diese Bestandsaufnahme stützt sich auf den Auftrag und die Einrichtungs-Erfahrungen vom
02./03.12.2026 sowie auf die in der Spec genannten, nur lesend geprüften Repositories. Sie enthält keine
Betriebswerte, Adressen, Kontonamen, Projektkennungen, Ports, Hostnamen oder Secrets. Wo Beispiele nötig sind,
stehen Platzhalter `<…>`.

## Kurzbefund

- **Vorhanden und wiederverwendbar:** idempotenter Host-Bootstrap, Compose-Policy, Forced Commands für Deploy,
  Sicherung und Probe, getrennte age-Schlüssel, append-only-Sicherungsweg, Restore-Probe, Probe-Egress-Filter,
  Containerhärtung und Archiv-Deploy mit Health-/Rollback-Prüfung.
- **Zu konsolidieren:** Kundenkonfiguration, Einrichtungsworkflow, Geheimnisfreie Zustandsbeschreibung,
  Sicherungsziel-Adapter, unabhängiges Monitoring und Auswertung je Kunde liegen noch nicht als ein einfacher,
  wiederholbarer Bereitstellungsweg vor.
- **Nicht als Vorbild für neue VPS übernehmen:** Tailnet-Relais zum Heimserver, Heimserver als alleiniger
  Monitoring-Endpunkt und feste Bindung an ein Zweitkopie-Ziel.
- **Sicherheitsgrenze:** Ein S3-Schlüssel ist bei einem projektweiten Infomaniak-Zugang nicht auf einen einzelnen
  Bucket beschränkt. Bucket und Deny-Policy sind daher keine Kundengrenze, wenn mehrere Kunden dasselbe
  Object-Storage-Projekt teilen. Siehe ADR-007, Nachtrag 03.12.2026.

## Einrichtungsablauf vom 02./03.12.2026

Die Tabelle inventarisiert die im Auftrag genannten Handgriffe und ordnet sie dem Zielbild zu. «Automatisierbar»
heisst: im Bereitstellungsworkflow nachweisbar umsetzbar, ohne breit berechtigten Anbieter-API-Token. Die
Kunden-/VPS-Aufteilung von Ressourcen und die Zahl der nötigen Konten kann die manuelle Handlungsliste verändern;
die finale Zählung ist Aufgabe 10.1.

| Heutiger Handgriff | Einordnung für neue Archiv-VPS | Begründung / Folge |
| --- | --- | --- |
| VPS bestellen und initialen Zugang bereitstellen | **Bleibt manuell** | Providervertrag und Bereitstellung sind menschliche Handlungen; danach übernimmt Bootstrap. |
| Object-Storage-Projekt bestellen | **Bleibt manuell** | Projektanlage und Provider-Rechte werden nicht mit breit berechtigtem API-Token automatisiert. Ob Projekt je Kunde oder je VPS: `[offen: Projektgrenze]`. |
| DNS-Einträge setzen | **Bleibt manuell** | DNS bleibt in der Checkliste, solange kein eng begrenzter DNS-API-Zugang freigegeben ist. Nur `<…>` in Dokumentation. |
| Secrets einrichten | **Bleibt manuell** | Secret-Werte werden über den freigegebenen Secret-Weg gesetzt; keine Werte in Konfiguration, Logs oder Git. |
| `archiv-sicherung.conf` pflegen | **Wird automatisiert** | Generierung aus validierter, versionierter Kunden-/VPS-Konfiguration; Secret-Inhalte werden nicht übernommen. |
| Age-Schlüssel erzeugen und verwahren | **Teilweise** | Generierung und Public-Key-Zuordnung können geprüft/automatisiert werden; privater Sicherungsschlüssel bleibt offline beim Berechtigten. |
| `restic init` über den Forced Command ausführen | **Wird automatisiert** | Ein eng begrenztes Gate initialisiert nur ein nachweislich neues Ziel; wiederholte Ausführung darf es nicht überschreiben. |
| Probe-S3-Benutzer und EC2-Credentials anlegen | **Bleibt manuell, bis ein eng begrenzter Weg besteht** | Provider-Identität und Credentials hängen an der noch offenen Object-Storage-Projektgrenze; Werte bleiben Secrets. |
| Tailscale-Policy für die VPS anpassen | **Entfällt für neue Archiv-VPS** | Neue Plattformen hängen nicht am Heimserver. Urinet behält ihr bestehendes Relais. |
| UFW-Altregeln prüfen und bereinigen | **Wird beim Neubau automatisiert** | Ein frischer Host erhält Sollregeln aus dem Bootstrap; keine pauschale Löschung fremder Regeln. Bestandsmigration wäre eigener Auftrag. |
| Cloud-Firewall konfigurieren | **Bleibt manuell, bis ein minimaler Providerzugang freigegeben ist** | Inbound-Regeln und Kunden-IP-Allowlists müssen bestätigt werden; keine weitreichenden Provider-Tokens voraussetzen. |
| Restliche Hosthärtung, Compose-Policy und Dienstkonfiguration | **Wird automatisiert** | Bestehende idempotente Bootstrap- und Policy-Prüfungen bilden die Basis. |
| Sicherung, Hash-Gate, Restore-Probe und Egress-Filter installieren | **Wird automatisiert** | Vorhandene Forced-Command- und Probe-Muster übernehmen, Zieladapter je Kunde/VPS konfigurieren. |
| Monitoring und Alarmweg an den Heimserver binden | **Entfällt für neue Archiv-VPS** | Externe Erreichbarkeit, Mail oder Healthchecks ersetzen die Heimserver-Abhängigkeit. UriNet bleibt separat. |
| Kunden-/Mandanteninstanz und isolierte Ressourcen bereitstellen | **Wird automatisiert, sobald offene Isolationsentscheide freigegeben sind** | API- und Providergrenzen sind zuerst durch S3-/Keycloak-/Restore-Tests nachzuweisen. |

## Gelesene Bausteine und Status

| Bereich | Vorhandener Stand | Folge für Spec 10 |
| --- | --- | --- |
| Archiv-App | Mandantenschema, Mandantenprovisionierung und ein Bucket je Mandant bestehen (Spec 01, ADR-002). Mehrere Kunden auf derselben VPS mit kundenspezifischer Sicherung und Restore sind nicht nachgewiesen. | Wiederverwenden, aber Kundenisolation über alle Pfade testen. |
| VPS-Setup | `infomaniak-vps` enthält `einrichten.sh`, idempotenten `bootstrap.sh`, Forced Commands, Compose-Policy, Hostfirewall und Egress-Filter. | Bootstrapping übernehmen; Kundenkonfiguration, nicht konkrete Hostwerte, als Eingabe. |
| Deploy | Archiv-Workflow liefert Bundle, wartet auf Health und versucht Image-Rollback. Der aktuelle Workflow ist auf eine Instanz/Zielkonfiguration zugeschnitten. | Fleet-Workflow mit je-Ziel-Ergebnis, beschränkten Zugangsdaten und No-op-Verhalten. |
| Sicherung | Archivexport erzeugt Chiffrate; zentraler `maintenance`-Workflow schreibt aktuell in ein festes restic-Ziel. Hostpoint-Zugang wird durch Forced Command eingegrenzt. | Zieladapter und Isolierung pro Kunde/VPS ergänzen; kein Klartext im Runner. |
| Restore-Probe | Probe-Gate, Probe-Schlüssel auf der VPS, Hash-Spiegel, Restore-Dienst und Egress-Allowlist bestehen in verschiedenen Teilen. | Kundenbezogene Artefakt- und Schlüsselauswahl nachweisen; gemeinsame Dumps/Realm-Exports prüfen. |
| Monitoring | `infomaniak-vps` liefert Kennzahlen; `onprem-infrastructure` liest Teile über Tailnet und Heimserver. | Externe Health-, Alarm- und Restore-Proben ohne Heimserver bereitstellen. |
| Scan-Eingang | SFTP ist ein separater, gehärteter Dienst; der aktuelle Betriebsweg nutzt laut Spec 09 ein Heimserver-Relais/Tailnet. | Für neue Kunden öffentlicher SFTP-Zugang mit kundengerechter IP-Allowlist und ohne Relais; Urinet unverändert. |
| Kündigung | Spec 03 beschreibt Export und geplantes Entfernen; Spec 08 ist ein nicht freigegebener Entwurf. Sicherungsstände können Daten weiter enthalten. | Keine automatische Löschung vor Freigabe von Spec 08 und rechtlichem Entscheid. |
| Zweitkopie-Ziel | ADR-008 und Spec 01 legen Hostpoint/restic als aktuellen Urinet-Weg fest, mit cloudscale.ch als Option. | Neue Kundenkonfiguration kann zwischen den beschlossenen Zielarten wählen; Eigenschaften je Ziel müssen getestet werden. |

## Offene Befunde und Risiken

1. **S3-Projekt und Bypass:** projektweite Rechte können mehrere Mandanten gleichzeitig treffen. Getrennte Buckets allein
   reduzieren den Blast Radius nicht. Projekt je Kunde oder je VPS muss vor dem Pilot entschieden werden.
2. **Keycloak:** gemeinsamer Realm mit Gruppen ist einfach, aber Realm-Admin und Benutzerverwaltung sind geteilt.
   Einzelne Realms verbessern die fachliche Trennung, bleiben aber in gemeinsamer Keycloak-DB und auf gemeinsamer
   VPS. Ein einzelner Kunden-Restore muss ohne Daten anderer Kunden funktionieren.
3. **Ressourcen:** ein gemeinsamer JVM-/DB-Container bietet keine automatisch harte CPU-/Speicherquote pro Kunde.
   Kapazitätsbudgets und Admission-Control reichen nicht als Isolationsnachweis bei einem Kunden mit hoher Last.
4. **SFTP-Allowlist:** eine Firewall-Allowlist am gemeinsamen Listener ist eine Vereinigungsmenge. Kundengenaue
   Durchsetzung muss zusätzlich im SFTP-Dienst oder in separaten, getesteten Netzwerkgrenzen stattfinden.
5. **GeBüV und Datenschutz:** Manifeste und Prüfsummen beweisen Integrität, nicht Isolation. Gemeinsam genutzte
   Admin- und Host-Root-Domänen sowie Backupkopien brauchen Vertrags-, Datenschutz- und Rechtsprüfung.
6. **Löschung:** Spec 08 ist nicht freigegeben; aktive Object-Lock-Fristen und append-only Sicherungen können einem
   sofortigen Löschen entgegenstehen.
7. **Provider-Firewall:** Ohne eng berechtigten Anbieterzugang bleibt die Cloud-Firewall ein manueller Schritt.
   Ein minimaler API-Scope ist noch nicht geprüft.

## Quellen (nur lesend geprüft)

- `.kiro/specs/01-archiv-kern/requirements.md`, `design.md`, `tasks.md` (Req 16, Aufgaben 5.x und 31.x)
- `.kiro/specs/03-zweiter-mandant/`, `.kiro/specs/05-mandanten-konfiguration/`,
  `.kiro/specs/08-loeschung-revdsg/`, `.kiro/specs/09-produktivimport/`
- `deploy/`, `.github/workflows/infomaniak-deploy.yml`, `docs/adr/ADR-007`, `ADR-008`, `ADR-016`, `ADR-020`,
  `docs/betrieb/`, `docs/wiederherstellung.md`, `docs/notfall/`, `docs/verfahrensbeschreibung.md`
- `infomaniak-vps`: `README.md`, `einrichten.sh`, `bootstrap.sh`, `bin/`, `etc/`, `systemd/`, `probe/`,
  `tailnet/` (keine Dateien geändert)
- `maintenance`: `README.md`, `scripts/archiv-*`, `.github/workflows/backup.yml` und
  `.github/workflows/archiv-restore-probe.yml` (keine Dateien geändert)
- `onprem-infrastructure`: `README.md`, Monitoring- und SFTP-Relais-Abschnitte (keine Dateien geändert)
