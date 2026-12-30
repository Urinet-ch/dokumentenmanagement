# Design Document — 10 Bereitstellung per Knopfdruck

## Status und Geltungsbereich

Zielbild für neue Archiv-VPS mit einem oder mehreren Kunden, entschieden von Fabian am 03.12.2026. Diese Spec ändert
weder Code noch Infrastruktur. Die Umsetzung beginnt frühestens im Januar 2027. Die bestehende Urinet-VPS und ihre
anderen Apps bleiben unverändert; insbesondere erfolgt keine implizite Migration, kein DNS-Wechsel und kein
Umbau des bestehenden Heimserver-Relais.
Die Abschnitte zum Zielbild beschreiben den geplanten Zustand und sind keine Aussage, dass eine Bereitstellung für
mehrere Archiv-VPS bereits implementiert ist.

Die Zielsetzung «per Knopfdruck» bedeutet einen freigegebenen Workflow oder ein Skript mit einer kurzen
Checkliste. Providerbestellungen, DNS, das Offline-Verwahren privater Schlüssel und das Setzen notwendiger Secrets
bleiben menschliche Schritte. Automatisiert wird der Rest, soweit dafür keine weitreichenden Anbieter-API-Tokens
erforderlich sind. Zielgrösse sind rund zehn gebündelte Handlungen je neue VPS; die Bestandsaufnahme zählt die Einzelschritte (heute 41,
nach Automatisierung 25 von Hand: 22 je neue VPS, 3 je weiterem Kunden) und die Abnahme erfolgt in Aufgabe 10.1.
Die Entscheide vom 03.12.2026 sind im ADR-021 festgehalten.

## Bestandsaufnahme und Wiederverwendung

Die konkrete Inventarliste und die Einordnung jedes manuellen Schritts stehen in
[`docs/spikes/10-bestandsaufnahme.md`](../../../docs/spikes/10-bestandsaufnahme.md). Massgebliche vorhandene Muster:

- `infomaniak-vps`: idempotenter `einrichten.sh`-/`bootstrap.sh`-Ablauf, gehärtete Hostgrundlage, Compose-Policy,
  Forced Commands, egress-Filter sowie getrennte Sicherungs- und Probewege. Der aktuelle Betrieb umfasst
  Tailnet-Abhängigkeiten, die für neue Archiv-VPS nicht übernommen werden.
- `maintenance`: zentraler GitHub-Actions-Sicherungsworkflow, SSH-Gates, append-only-Sicherung und
  Restore-Probe. Neue Kunden-VPS dürfen nicht von diesem Heimserver-Monitoring abhängen.
- `onprem-infrastructure`: Home-Grafana und Heimserver-Relais für die bestehende UriNet-Umgebung; diese Funktionen
  bleiben für Urinet bestehen, sind aber kein Bestandteil des neuen Standard-Betriebswegs.
- Archiv-Repository: Schema pro Mandant (ADR-002), Provisionierungsbefehl und Buckets pro Mandant, Compose-Policy,
  Workflow-Deploy und Rollback, verschlüsselte Sicherung, Probe-Schlüssel auf der VPS, Probe-Egress-Filter und
  SFTP-Dienst ohne Shell (ADR-002, ADR-007, ADR-008, ADR-016, ADR-020).

Die bestehende Deployment-Pipeline ist auf eine Plattform zugeschnitten und ein gemeinsamer Sicherungskonfigurations-
und Probeweg bedient aktuell mehrere Mandanten gemeinsam. Für neue VPS gilt ein Export, ein Schlüssel und ein Repository je VPS (entschieden 03.12.2026); wählbare Sicherungsziele
verlangen aber neue Adapter; die neuen Adapter und Kundenkonfigurationen sind daher
eigenständige Liefergegenstände.

## Zielbild

### Repository und Versionierung

Empfehlung: ein privates, dediziertes Archiv-Infrastruktur-Repository (Arbeitsname `<archiv-infrastruktur>`) für
Kundenkonfigurationen, Provisionierungslogik, freigegebene Compose-Vorlagen, Prüfungen und Runbooks. Es wird vom
Quellcode-Repository getrennt, damit Produktreleases und Kundenbetrieb unabhängig versioniert und berechtigt werden.
Die bestehende `infomaniak-vps` bleibt Eigentümerin der Konfiguration der Urinet-VPS und der gemeinsam genutzten Apps;
neue Kunden-VPS werden nicht als zusätzliche Kunden in deren bestehende Betriebswerte eingetragen.

Vorgeschlagene Struktur:

```text
<archiv-infrastruktur>/
├── kunden/
│   └── <kundenkennung>.yaml
├── vps/
│   └── <vps-kennung>.yaml
├── schema/
│   └── kundenkonfiguration.schema.json
├── bootstrap/
├── compose/
├── sicherung/
│   └── adapter/
├── pruefungen/
├── runbooks/
└── .github/workflows/
```

Diese Struktur ist ein Vorschlag, kein bereits angelegtes Repository. Kundenkonfigurationen sind versioniert,
geprüft und geheimnisfrei. Secret-Werte liegen ausschliesslich in freigegebenen Secret-Dateien auf dem Ziel oder im
geeigneten GitHub-Secret-Kontext. Protokolle enthalten keine Secret-Inhalte. Betriebswerte in Beispielen bleiben
`<…>`; tatsächliche Adressen, Anbieter-Kennungen und Zugangsdaten gehören nicht in dieses Repository.

Die Kundenkonfiguration beschreibt den Anbieter und die Zuordnung zu einem Secret-Namen, nie das Secret selbst.
Änderungen erzeugen eine nachvollziehbare Git-Version und einen Prüfbericht. Ein Workflow nimmt nur einen
Kunden- bzw. VPS-Bezeichner und eine geprüfte Konfigurationsversion an; er akzeptiert keine frei eingegebenen
Mandanten- oder Netzwerkparameter, die die versionierte Zuordnung umgehen.

### Bereitstellungs-Workflow

Ein einzelner manuell gestarteter, serialisierter Workflow/Skriptlauf arbeitet die folgenden Phasen ab. Jede Phase
hat einen Vorabtest, eine eindeutige Ergebnisdatei mit IDs und Zählern und einen klaren Abbruchzustand:

1. **Eingabe prüfen:** Kunden- und VPS-Konfiguration gegen Schema, Versionsstand, Abhängigkeiten und feste
   Sicherheitsregeln validieren; Diffs und Ressourcenbudget anzeigen.
2. **Menschliche Vorbedingungen bestätigen:** Bestellung und Zugang zur VPS, Object-Storage-Projekt und
   Berechtigungen (Benutzer je Kunde), DNS, Secret-Dateien sowie Offline-Verwahrung bestätigen. Kein Schritt wird als erledigt
   angenommen, nur weil ein Secret-Name gesetzt ist.
3. **Host bootstrap:** Betriebssystem-Grundlage, Benutzer, SSH-Härtung, Firewall, Egress-Filter, Docker und
   Compose-Policy aus dem versionierten Stand idempotent installieren. Nur ausdrücklich erlaubte Eingänge werden
   geöffnet. Keine Konfiguration wird aus dem Heimserver bezogen.
4. **Plattform prüfen:** Ressourcenbudget, Compose-Policy, Containerhärtung, Zielnetze, Datenvolumes,
   Secret-Mounts und gesperrte Default-Routen validieren; unzulässige Ports, Privilegien oder Dienste brechen den
   Lauf ab.
5. **Kunden provisionieren:** erforderliche Mandanten, Datenbankschemas, Object-Storage-Zuordnungen,
   Keycloak-Konfiguration, eindeutige Secret-Mounts und Kunden-SFTP-Zugänge gemäss freigegebenem Modell erzeugen.
   Keine Bestandsressource anderer Kunden wird überschrieben.
6. **Dienste deployen:** dieselben signierten/geprüften Archiv-Images und Compose-Vorlagen wie in der
   freigegebenen Release-Version verwenden; Konfiguration und Secrets nur an die Dienste mounten, die sie benötigen.
7. **Nachweis ausführen:** Health, Anmeldung, Mandantentrennung, Upload, Sicherungsgate, Restore-Probe,
   Egress-Filter, IP-Allowlist, Monitoring und Zustellung eines synthetischen Alarms prüfen.
8. **Freigeben:** Ziel erst nach allen grünen Pflichtprüfungen als betriebsbereit melden; manuelle
   Kundenzustimmung und Rechtsfreigaben bleiben nicht automatisierbar.

Fehler führen nicht zu einem Erfolgssignal oder einem impliziten Teil-Deploy. Ein Lauf darf idempotent fortgesetzt
werden, wenn seine letzte abgeschlossene Phase und ihre Ergebnisse geprüft sind. Rollback betrifft Images und
versionierte Konfiguration, nicht automatisch Datenbankmigrationen oder Object-Lock-Objekte.

### Human-in-the-loop-Checkliste

Auf Grundlage des Einrichtungsablaufs vom 02./03.12.2026 sind die Einzelschritte in der Bestandsaufnahme (H1–H41)
aufgezählt. Ehrlich gezählt bleiben nach der Automatisierung 25 Einzelschritte von Hand: 22 je neue VPS und 3 je
weiterem Kunden auf einer bestehenden VPS. Als gebündelte Handlungen je neue VPS (Ziel: rund zehn):

1. VPS bestellen; Object-Storage-Projekt der VPS bestellen und den OpenStack-Benutzer sowie S3-Zugang des ersten
   Kunden ausstellen lassen.
2. VPS- und Kundenkonfiguration freigeben (geheimnisfrei, inklusive Zweitkopie-Ziel und Obergrenze Kunden je VPS).
3. Age-Sicherungsschlüssel und Ausdünn-Schlüssel erzeugen und offline verwahren (je VPS).
4. Zweitkopie-Ziel einrichten (Hostpoint: eigenes Konto je VPS mit `authorized_keys` und `restic init`; cloudscale:
   Bucket mit Object Lock) und Zugang eintragen.
5. Plattform- und Kunden-Secrets sowie Alarm-Zugangsdaten über den freigegebenen Secret-Weg setzen; externen
   Dead-man-Check je VPS anlegen.
6. DNS-Einträge setzen und Anbieter-Firewall von Hand für die freigegebenen Dienste und Scan-Quellnetze pflegen.
7. Initialen Lauf starten und den Probe-Schlüssel entstehen lassen (als root auf der VPS); Workflow-Patches zur
   Eintragung eines Zieles sind durch den versionierten Workflow überflüssig.
8. Erste Läufe von Hand abnehmen (Abholung, Restore-Probe, Alarmtest); Archiv-Timer aktivieren.
9. SFTP-Host-Key-Fingerabdruck prüfen und mitteilen (H37), den Kundenschlüssel entgegennehmen und das Scanner-Profil
   für den ersten Kunden einrichten (H38); Keycloak-Benutzer und -Gruppe werden vom Workflow provisioniert. Falls ein
   Kunde wegen Theme oder Redirect-URI einen mandantenspezifischen Keycloak-Client benötigt, richtet der Betreiber
   diesen gemäss Spec 03 manuell ein (H36).
10. Notfall- und Verfahrenssatz je VPS übernehmen, Abnahmebericht prüfen und Betriebsfreigabe erteilen.

Je weiterem Kunden auf einer bestehenden VPS bleiben im Standardpfad drei menschliche Einzelschritte (H6, H15, H38): den
Object-Storage-Benutzer und S3-Zugang ausstellen, die kundenbezogenen Secrets gemäss H15 über den freigegebenen
Secret-Weg setzen sowie den SFTP-Kundenschlüssel entgegennehmen und das Scanner-Profil einrichten. Die Kunden-IP-Liste (H39)
kommt aus der geprüften Konfiguration und wird automatisiert angewendet und geprüft. Keycloak-Benutzer und -Gruppe
werden je Kunde automatisiert provisioniert (H35); gemeinsame Clients bleiben mandantenneutral. Ein zusätzlicher
Handschritt (H36) ist nur nötig, wenn ein Kunde wegen Theme oder Redirect-URI einen mandantenspezifischen Client
benötigt; das Archiv legt solche Clients nicht selbst an (Spec 03, Requirement 2.3, Entscheid 17.11.2026).
Workflow-Patches zur Eintragung eines Zieles (H16) entfallen durch den versionierten Workflow.

Die Einzelhandlungen `archiv-sicherung.conf` ausfüllen, `restic init` manuell über den Forced Command ausführen,
Tailscale-Policy ändern und alte UFW-Regeln von Hand bearbeiten werden nicht als eigenständige Handlungen
fortgeführt: die Sicherungskonfiguration wird aus geprüfter Konfiguration generiert, das Repo-Initialisieren wird
durch ein enges und idempotentes Gate kontrolliert, neue Kunden haben kein Tailnet-Relais und ein frischer Host
erhält seine Firewallregeln aus dem Bootstrap. Cloud-Firewall und DNS bleiben von Hand; es gibt kein Provider-Token
(entschieden 03.12.2026).

Die Checkliste ist ein Zielbild. Die genaue Zuordnung steht im Spike-Bericht; die Liste wird erst nach Fabians
Abnahme in Aufgabe 10.1 verbindliche Betriebsfolge. Der Quellenabgleich mit Nachtbericht und LLM-Wiki ist im
Nachreview R dokumentiert; dabei wurde ergänzt, dass der Erstdeploy des SFTP-Dienstes über einen manuell gestarteten
Workflow ausgelöst wird (H9).

## Mandantentrennung und gemeinsame Ressourcen

### Geteilte Laufzeit und Datenbank

**Empfehlung:** eine Archiv-Installation je VPS mit Schema pro Mandant, entsprechend ADR-002, und ohne
Mandantenspalte als alleinige Zugriffsschranke. Jede Anfrage bleibt an den verifizierten Mandantenclaim beziehungsweise
das API-Token gebunden. Der Workflow validiert eine eindeutige Zuordnung von Benutzeridentität und Issuer zu genau
einem konfigurierten Kunden/Mandanten.

Eine gemeinsame PostgreSQL-Instanz und ein gemeinsames Quarkus-Verfahren reduzieren die Betriebsfläche. Sie sind
jedoch eine gemeinsame Fehler- und Ressourcen-Domäne: ein PostgreSQL-Administrator, Host-root, Datenbank-Superuser
oder Fehler in einem Schema-Suchpfad kann mehr als einen Kunden betreffen. Sicherungen enthalten je VPS die Daten aller Kunden dieser VPS (entschieden 03.12.2026, siehe «Sicherungsziele»);
für die Einzel-Wiederherstellung eines Kunden gilt dort beschriebene Schema- bzw. Präfix-Auswahl. Jedes per-Mandantenschema wird
weiterhin über Liquibase provisioniert; bestehende Changesets werden nicht geändert.

**Ressourcen (entschieden 03.12.2026):** das VPS-Gesamtbudget umfasst Betriebssystem, Proxy, Monitoring, Datenbank,
Keycloak, API/Worker, SFTP und Probe. Es gibt keine harte Ressourcenquote je Kunde; ein Quarkus- oder
PostgreSQL-Containerlimit ist keine Mandantenquota. Stattdessen gilt je VPS eine versionierte Obergrenze für die Zahl
der Kunden mit Zulassungskontrolle (Req 4.3): Speicherwachstum, Dokument- und Auftragsmenge und Sicherungsvolumen werden
gemessen (Aufgabe 10.8), eine Überbelegung wird vor dem Deploy abgelehnt, bei Bedarf erhält ein Kunde eine eigene VPS.
Grössenordnung: Das Archiv belegt heute rund 2 GiB auf einer VPS mit 2 vCPU und 4 GB für einen Mandanten. Die Umsetzung
weist diese Grenze offen aus.

### Object Storage und Object-Lock-Risiko

**Befund aus ADR-008 (Nachtrag vom 03.12.2026) und ADR-007:** beim verwendeten Infomaniak-Object-Storage hat der
S3-Schlüssel das Bypass-Recht; für Schlüssel desselben Benutzers ist nachgewiesen, dass eine Bucket Policy mit Deny auf
`s3:BypassGovernanceRetention` das Versehen verhindert, nicht aber einen Schlüsselinhaber, der die Policy ändern kann.
`archiv/` im Modus GOVERNANCE kann mit einem kompromittierten Schlüssel verändert oder gelöscht werden. Nur
COMPLIANCE-gesperrte Manifeste verhindern die Verkürzung der eigenen Sperre; das zeitgestempelte Manifest deckt
Veränderungen auf, verhindert sie aber nicht. Über Benutzergrenzen hinweg ist nichts nachgewiesen. Hinweis, kein
Beweis: Ein Probe-Benutzer erhielt am 03.12.2026 auf den Stufe-A-Bucket 403 (`head-bucket`).

**Entscheid 03.12.2026:** ein gemeinsames Public-Cloud-Projekt je VPS, mit eigenem OpenStack-Benutzer und eigenen
S3-Zugangsdaten je Kunde. Bedingung ist der Spike 10.13 ([Fabian][Infra], nur Wegwerf-Buckets): Er muss beide
Richtungen (A→B und B→A) prüfen und belegen, dass Benutzer nicht auf Buckets des anderen lesen oder schreiben, dessen
GOVERNANCE-Sperre mit dem Bypass-Header verkürzen oder löschen, dessen Bucket-Policy ändern oder über Bucket-Anlage
dessen zugeordneten Bucket beeinträchtigen kann. Jeder unklare oder nicht belegbare Befund gilt als negativ und führt
zum Rückfall «Projekt je Kunde» (mehr Bestellschritte, stärkere Trennung). Der Spike ist vor Aufgabe 10.3
abzuschliessen; bis dahin darf die Umsetzung nicht von Isolation durch Benutzer im selben Projekt sprechen.
`[offen: Ergebnis Spike 10.13]`

### Keycloak

**Entscheid 03.12.2026:** gemeinsamer Realm wie in Spec 03, Requirement 8.3 (Entscheid 17.11.2026); die Trennung
erfolgt über Mandanten-Claims und Gruppen. Das passt zur bestehenden Anwendung (Mandant aus dem Token-Claim) und
erfordert keine Backend-Änderung für mehrere Issuer. Die Alternativen (Realm oder Instanz je Kunde) entfallen vorerst.

**Risiko:** gemeinsame Realm-Rollen, Benutzerverwaltung, Client-Konfiguration und Realm-Admin-Fläche; ein Rollen-,
Gruppen- oder Adminfehler wirkt kundenübergreifend, ebenso ein gemeinsamer Keycloak-Prozess und seine Datenbank.
**Gegenmassnahme:** Tests je Mandant, die Isolationstests nach Spec 03, Aufgabe 12.3 (Anmeldung, Rollen, Gruppen,
Cross-Tenant-Zugriffe) mit zwei Kunden und die Bedrohungsmodell-Einträge nach Req 4.4. Der Realm-Export enthält alle
Mandanten der VPS; die Einzel-Wiederherstellung eines Kunden beschreibt der Abschnitt «Sicherungsziele».

### Schlüssel und Admin-Zugänge

Mindestens getrennte Schlüsselrollen: age-Sicherungsschlüssel (privater Teil offline), Probe-Schlüssel (privater Teil
nur root-lesbar auf der zugeordneten VPS), App-/S3-Schlüssel (nur für den erforderlichen Archivdienst), täglicher
append-only-Sicherungszugang und gesonderter Ausdünnungsschlüssel. Sicherungs-, Ausdünn- und Probe-Schlüssel gelten je VPS (entschieden 03.12.2026), App- und S3-Schlüssel je Kunde
(S3-Zugang je OpenStack-Benutzer, vorbehaltlich Spike 10.13). Ein Kunde erhält nie einen Schlüssel, der Daten anderer
Kunden öffnet.

Die API und der Exportprozess auf der VPS erhalten Zugriff auf die S3-Zugangsdaten aller Kunden dieser VPS. Der Export
liest jeden Kunden-Bucket mit dessen eigener, zugeordneter S3-Identität und nicht mit einem gemeinsamen
projektweiten Admin-Schlüssel. Die Trennung der Provider-Identitäten beschränkt einzelne Zugangsdaten, aber sie
isoliert Kunden nicht gegeneinander, wenn der gemeinsame API- oder Exportprozess kompromittiert wird: Ein solcher
Prozess kann die auf der VPS verfügbaren Identitäten aller Kunden verwenden. Host-root kann dieselben Zugangsdaten
erreichen; dies bleibt eine gemeinsame Vertrauens- und Ausfallgrenze auch bei bestandenem Spike 10.13.

Der Probe-Schlüssel bleibt je VPS auf der VPS und wird nur dem Einmal-Dienst der Restore-Probe zugänglich. Weil host-root alle Dateien auf dieser VPS erreichen kann, schützt diese Aufteilung gegen Fehler und
gewöhnliche Containerkompromittierung, nicht gegen einen Host-root-Einbruch. Die Root-Trust-Domäne der
gemeinsamen VPS ist eine verbleibende gemeinsame Ausfallgrenze.

## Sicherungsziele und Restore-Probe

Die VPS-Konfiguration wählt einen Zieladapter aus; je VPS gibt es einen Export, einen age-Sicherungsschlüssel und ein
restic-Repository für alle Kunden der VPS (entschieden 03.12.2026). Abgewogen wurde «Sicherung je Kunde» (saubere
Löschung und Einzelwiederherstellung, aber je Kunde Schlüssel, Repository und Zweitkopie-Konto) gegen «je VPS»
(weniger Handschritte, ein Lauf); gewählt ist «je VPS».

| Zieltyp | Vorgesehener Zugriff | Unveränderbarkeit / offene Prüfung |
| --- | --- | --- |
| Hostpoint | restic über SSH mit Forced Command und append-only; eigenes Konto je VPS, nicht im Webhosting der Urinet | append-only begrenzt den täglichen Schlüssel; Kontokompromittierung kann das Ziel weiterhin betreffen. Speicherort und Wiederherstellung prüfen. |
| cloudscale.ch Object Storage | S3-kompatibler Adapter und eigener Zugang, mit Object Lock | Object Lock und Retention technisch nachweisen; Provider- und Konto-Isolation gegenüber dem Primärspeicher prüfen. |
| Kundenspeicher | nur über einen geprüften, dokumentierten Adapter | nur mit nachgewiesenem append-only oder Object Lock in der Schweiz; sonst abgelehnt. |

Append-only oder Object Lock ist zwingend (Req 5.4). Ein Zieladapter muss validieren: Schweizer Speicherort,
Verschlüsselung vor Transport, Hash-Register, vollständige Artefaktkette, Restic/Object-Lock-Eigenschaften, Fristen,
Löschweg und erfolgreiche Wiederherstellung. Unbekannte oder nicht verifizierte Backends werden abgelehnt.

**Folgen des gemeinsamen Repositorys (ehrlich festgehalten):** Bis eine Löschung nach Spec 08 freigegeben und
ausgeführt ist, bleiben Kundendaten in der Zweitkopie. Danach werden die Bucket-Stände des Kunden einmalig durch
`restic rewrite --forget` mit Ausschluss des konfigurierten Bucket-Präfixes beziehungsweise Mandantenpfads
herausgelöst; alternativ werden nach erfolgreichem Rewrite die Original-Snapshots ausdrücklich mit `forget`
entfernt. Rewrite, Entfernen der Originale sowie anschliessendes `prune` und `check` laufen über den Ausdünn-Zugang
mit dem Offline-Schlüssel. Die Tags der Bucket-Zuwächse bleiben an den Ersatz-Snapshots erhalten. Datenbank-Dumps bleiben
bis zum Ablauf ihrer Aufbewahrung erhalten und altern gemäss Aufbewahrungsregel aus (bis zu 10 Jahresstände). Die Verfahrensbeschreibung
und der Vertrag je Kunde legen offen, dass Sicherungen bis zum Fristablauf verbleiben; Löschbericht und Prüfung nennen
die Restdaten. Die Notfallunterlagen sind je VPS, Zuständigkeiten je Kunde.

**Einzel-Wiederherstellung eines Kunden** aus dem gemeinsamen Lauf: Wiederherstellung in den Wegwerfbereich der
Restore-Probe, dann nur das Schema des Mandanten, den Bucket beziehungsweise Bucket-Präfix des Kunden und die
Mandanteneinträge des Realm-Exports übernehmen; Daten anderer Kunden werden nicht herausgegeben (Req 5.6). Das Runbook
und ein Test mit zwei Kunden gehören zu Aufgabe 10.7.

Sicherungsinhalte werden auf dem Server, vor jedem Transport, mit age an getrennte Empfänger verschlüsselt. Der
Sicherungsworkflow liest und transportiert nur Chiffrat. Sein SSH-Zugang bleibt auf Forced Commands beschränkt;
der tägliche Schlüssel ist append-only, und Ausdünnen erfordert einen zweiten Offline-Schlüssel. Der private
age-Schlüssel bleibt offline. Der private Probe-Schlüssel ist separat und nur auf der VPS; restic-Zugangsdaten
werden nie zur VPS übertragen.

Die Restore-Probe läuft je VPS, stellt alle Mandanten der VPS wieder her und weist das Ergebnis je Mandant aus; ein
roter Mandant macht den Lauf rot (Req 6). Sie verwendet einen wegwerfbaren Wiederherstellungsbereich, Lauf-IDs,
Hash-Manifest und eine eingeschränkte Egress-Allowlist. Der Probe-Eingang nimmt ausschliesslich erwartete Chiffrate mit
übereinstimmenden Hashes an. Kein Erfolg wird ausgewiesen, solange Inventar, DB-Schemas, Realm-/Identitätsdaten,
Dateien, Object-Lock-Status, Anmeldung und Prüflauf je Mandant nicht übereinstimmen.

## Netzwerk, Scan-Eingang und Betrieb

### Kein Tailnet für neue Archiv-VPS

Neue Archiv-VPS erhalten keine Tailscale-Abhängigkeit, keinen Heimserver als Relais und keine Abhängigkeit von
Home-Grafana. Externe Health-Prüfung und Alarme per Mail plus ein externer Dead-man-Check je VPS müssen ohne Heimserver funktionieren
(entschieden 03.12.2026).
Der Betrieb kann interne Kennzahlen auf der VPS sammeln und nur erforderliche Statuswerte nach aussen melden.
Die Urinet-VPS und deren Tailnet-Monitoring/Relais bleiben unberührt.

### Scan-Eingang

Für neue Kunden wird ein direkter, öffentlicher SFTP-Eingang mit kundenspezifischem Schlüssel, virtueller Wurzel,
Zugriff nur auf Schreiben, ohne Shell/Exec/Weiterleitung und mit Sitzungs-, Mengen- und Fehlversuchsgrenzen
vorgesehen. Die vom Kunden konfigurierte IP-Allowlist ist Bestandteil der versionierten Konfiguration.

**Entscheid 03.12.2026:** Die Allowlist wird je Konto im SFTP-Dienst durchgesetzt; die äussere Firewall filtert nur die
Vereinigung der Quellnetze. Dafür muss die Quelladresse im Dienst ankommen: entweder wird der Port direkt veröffentlicht
oder ein Proxy übergibt sie per PROXY-Protokoll (Req 8.1). Quelladressen hinter TCP-Proxy/NAT ohne PROXY-Protokoll
gelten nicht als Kundenidentität. Der Eingang bleibt geschlossen, bis die Prüfung je Konto mit zwei Kunden und
überlappenden Netzen getestet ist (Aufgabe 10.9). Das ändert ADR-016 für neue VPS (siehe ADR-021); der bestehende
Urinet-Weg bleibt unverändert.

### Compose- und Egress-Policy

Die neuen Plattformen übernehmen die Sicherheitsprinzipien der bestehenden Compose-Policy: numerische Nicht-Root-
UID, `cap_drop: ALL`, `no-new-privileges`, read-only Root-Dateisystem, Ressourcenlimits, benannte Volumes,
keine veröffentlichen Containerports ausser den freigegebenen Diensten, keine Secret-Umgebungsvariablen und
explizite Netzzuteilung. Compose-Policy bleibt fail-closed und wird gegen den tatsächlichen Deploy-Bundle-Stand
geprüft. SFTP-, App-, Probe- und Datenbanknetze bleiben getrennt.

Egress-Filter werden vor Docker aktiviert und lassen nur die für die jeweiligen Dienste notwendigen Zielsysteme
zu. Restore erhält keinen allgemeinen Internetzugang. Ziele werden aus geprüfter Konfiguration geladen; DNS-
Auflösung darf die Filterung nicht umgehen. Änderungen an Firewallregeln müssen idempotent, geprüft und
zurückrollbar sein.

## Bootstrap: Shell oder Ansible

| Variante | Vorteile | Risiken |
| --- | --- | --- |
| Versionierter Shell-Bootstrap | passt zu `einrichten.sh`/`bootstrap.sh`, kein zusätzliches Laufzeit- oder Controller-System, kann über bestehenden engen Forced-Command-Zugang ausgeliefert werden | Idempotenz, Wiederaufnahme und Tests müssen konsequent selbst umgesetzt werden; Shell-Fehler können teilweise Hoständerungen hinterlassen. |
| Ansible | deklarative Ressourcen, gute Wiederholbarkeit, Check-/Diff-Modus und Rollen für Host, Firewall und Dienste | zusätzliche Laufzeit und Abhängigkeit; SSH-Zugriff und Privilegien müssen ebenso eng begrenzt bleiben; Facts oder Module können unerwartete Hoständerungen vornehmen. |

**Entscheid 03.12.2026:** Shell-Bootstrap für den kleinen, einmaligen Host-Footprint, weil das bestehende VPS-Repo
bereits einen idempotenten Bootstrap mit Tests und Forced-Command-Deploy besitzt. Kunden- und VPS-Zielzustände
bleiben deklarativ in Dateien; jede Phase bekommt Syntax-/Policy-Prüfung, Probe im Wegwerfhost, Wiederholungstests
und eine sichere Abbruchbehandlung. Ansible bleibt eine Alternative, falls der Pilot zeigt, dass eine
Shell-Lösung für mehrere VPS schlechter prüf- oder wartbar ist. Entschieden 03.12.2026: Shell; nach dem Pilot neu bewerten.

Keine Variante darf eine volle VPS-Admin-Shell oder einen weitreichenden Cloud-API-Token in GitHub voraussetzen.
Die Anbieter-Firewall wird von Hand gepflegt; es gibt kein Provider-Token (entschieden 03.12.2026).

## Updates und Rollback

Ein Fleet-Workflow wählt eine bereits geprüfte Release-Version und Konfigurationsversion und deployt diese je
Archiv-VPS mit beschränktem SSH-Schlüssel/Forced Command. Ziele laufen seriell oder mit expliziter Obergrenze;
jedes Ziel erhält ein eigenes Ergebnis. Ein Fehlschlag auf einem Ziel darf weder den Erfolg eines anderen vortäuschen
noch unbeteiligte Umgebungen ändern. Health, Authentisierung, Containerzustand, Ressourcen und Compose-Policy
werden nach dem Deploy geprüft. Bei Fehlern wird das Vorgänger-Image wiederhergestellt, sofern das Datenbankschema
kompatibel ist. Rollback stellt weder Compose-Datei noch Schema, Buckets oder Sperren automatisch zurück.

Ein Deploy desselben unveränderten Release- und Konfigurationspaars ist ein No-op. Konfigurationsänderungen sind
sichtbar, Geheimnisrotationen nur auf ausdrückliche Anforderung und nie als Nebeneffekt eines wiederholten Deploys.
Anwendungsänderungen, die kundenbezogene Sicherungen oder Kundenlöschung betreffen, benötigen vorherige Backend-Aufgaben
und ihre Tests; mehrere OIDC-Issuer sind mit dem gemeinsamen Realm nicht nötig. Dieses Design allein ändert keine
aktuelle API.

## Kündigung und GeBüV / Datenschutz

Der Export und die geordnete Deaktivierung bauen auf Spec 03, Requirement 8.3 und 8.5 auf. Spec 08 ist zurzeit ein
nicht freigegebener Entwurf und entscheidet weder Berechtigung noch Aufbewahrung und Löschung. Bis zu ihrer Freigabe
ist automatische Kundenlöschung gesperrt; die Kündigung beschränkt sich auf Export, Übergabe und Deaktivierung
(entschieden 03.12.2026). Nach einer zulässigen Löschung werden Bucket-Stände einmalig mit `restic rewrite --forget`
(oder Rewrite mit anschliessendem `forget` der Original-Snapshots) über den Ausdünn-Zugang mit Offline-Schlüssel
herausgelöst; Rewrite, ein nötiges `forget`, `prune` und `check` laufen über diesen Zugang. Die Tags der
Bucket-Zuwächse bleiben an den Ersatz-Snapshots erhalten. Datenbank-Dumps bleiben bis zum Ablauf
ihrer Aufbewahrungsfrist (bis zu 10 Jahresstände). Diese Aufbewahrung ist je Kunde in Verfahrensbeschreibung und
Vertrag offenzulegen und im Löschbericht auszuweisen. Selbst nach Freigabe dürfen Object-Lock-Sperren nie verkürzt
werden; ein Exportbericht muss ausstehende Primärdaten, abgeleitete Daten, Sicherungskopien und deren Fristen nennen.

Die gemeinsame VPS teilt Host-root, Kernel, Containerdaemon und Ressourcen. Ein Root- oder Hostkompromiss kann
mehrere Kunden treffen. Datenbank-Schemas, Buckets und Keycloak-Realm allein sind keine physische Trennung. Die
GeBüV-Nachweise (SHA-256, unveränderbare Dateien nach der geltenden Dokumentart, Manifest, Signatur,
Zeitstempel, Prüflauf) bleiben je Mandant erhalten, belegen aber für sich allein keine Kundenisolation. Der
Hostpoint-/Restic-Zweitstand ist keine GeBüV-unveränderbare Ablage; bei cloudscale muss die konkrete Object-Lock-
Funktion validiert werden. Kundenvertrag, Datenschutzrollen, gemeinsame Kontrollkomponenten und Aufbewahrung bei
Kündigung brauchen eine fachliche/rechtliche Prüfung vor dem Produktiveinsatz.

## Tests und Freigabekriterien

- Konfigurationsschema: fehlende Felder, unbekannte Zielart, Doppelzuordnung, ungültige Ressourcensumme und
  Secret-Wert im Klartext werden vor jedem Hostzugriff abgelehnt.
- Idempotenz: zwei gleiche Deploys erzeugen keine geänderten Kundenressourcen und rotieren keine Schlüssel.
- Isolation: zwei synthetische Kunden werden über Datenbank, Keycloak/OIDC, API, Object Storage,
  SFTP-Benutzer und die Einzel-Wiederherstellung aus dem gemeinsamen Lauf geprüft; die Restore-Probe prüft beide Mandanten; Cross-tenant-Lese-, Schreib- und Delete-Versuche scheitern.
- Bootstrap: frischer Testhost, Wiederholung, Abbruch nach jeder Phase, verwaiste Teilressourcen, Netzfilter und
  Rollback testen.
- Sicherung: je Zieltyp `backup`, Integritätsprüfung und vollständiger Restore; append-only verweigert Löschen,
  Lock-Modus und Sperrfrist werden separat geprüft.
- Fleet-Deploy: erfolgreiche und fehlschlagende Ziele, gemischte Versionen, Rollback mit und ohne kompatibles Schema,
  Health und Protokollierung.
- Monitoring/SFTP: Tests ohne Heimserver; IP-Allowlist wird mit zwei Kunden und kollidierenden/überlappenden
  Quellnetzen geprüft.
- Spike 10.13 (Benutzergrenze im Object Storage) vor Aufgabe 10.3: Wegwerf-Buckets, beide Richtungen (A→B und B→A),
  Lesen, Schreiben, Bypass-Verkürzen und -Löschen von GOVERNANCE-Sperren, Policy-Änderung und Bucket-Anlage prüfen;
  ein unklarer Befund gilt als negativ und führt zu «Projekt je Kunde». Nachweisart der Infra-Kriterien ist ein
  Infra-Test (Shell/Python) im `<archiv-infrastruktur>`-Repository, nicht JUnit.
- Produktive Freigabe erst nach Review der offenen Sicherheitsfragen in `requirements.md`, Restore-Protokoll,
  manueller Checkliste und rechtlicher Prüfung von Vertragsende und GeBüV.

## Offene Punkte

Entschieden 03.12.2026 (siehe Requirements, «Entscheide und offene Punkte»): Keycloak gemeinsamer Realm, Sicherung je VPS,
Zweitkopie-Ziele, keine harte Quote, Kündigung nur Export/Übergabe/Deaktivierung, Firewall von Hand, SFTP-Allowlist im
Dienst, Alarme, Shell-Bootstrap, keine Migration der Urinet-VPS vorerst.

Offen:

- `[offen: Ergebnis Spike 10.13; bei negativem Ergebnis Rückfall «Projekt je Kunde»]`
- `[offen: rechtliche Prüfung von gemeinsamer VPS, Zweitkopie fremder Kunden und Löschung bis Spec 08]`
