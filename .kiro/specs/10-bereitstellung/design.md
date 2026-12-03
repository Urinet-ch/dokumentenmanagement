# Design Document — 10 Bereitstellung per Knopfdruck

## Status und Geltungsbereich

Zielbild für neue Archiv-VPS mit einem oder mehreren Kunden, entschieden von Fabian am 03.12.2026. Diese Spec ändert
weder Code noch Infrastruktur. Die Umsetzung beginnt frühestens im Januar 2027. Die bestehende Urinet-VPS und ihre
anderen Apps bleiben unverändert; insbesondere erfolgt keine implizite Migration, kein DNS-Wechsel und kein
Umbau des bestehenden Heimserver-Relais.

Die Zielsetzung «per Knopfdruck» bedeutet einen freigegebenen Workflow oder ein Skript mit einer kurzen
Checkliste. Providerbestellungen, DNS, das Offline-Verwahren privater Schlüssel und das Setzen notwendiger Secrets
bleiben menschliche Schritte. Automatisiert wird der Rest, soweit dafür keine weitreichenden Anbieter-API-Tokens
erforderlich sind. Zielgrösse sind rund zehn manuelle Schritte; eine genaue Zählung folgt in Aufgabe 10.1 anhand der
Bestandsaufnahme.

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
  SFTP-Dienst ohne Shell (ADR-007, ADR-008, ADR-016, ADR-020).

Die bestehende Deployment-Pipeline ist auf eine Plattform zugeschnitten und ein gemeinsamer Sicherungskonfigurations-
und Probeweg bedient aktuell mehrere Mandanten gemeinsam. Das ist keine ausreichende Isolation für unabhängige
Kunden-Restore-Proben oder wählbare Sicherungsziele; die neuen Adapter und Kundenkonfigurationen sind daher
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
   Berechtigungen, DNS, Secret-Dateien sowie Offline-Verwahrung bestätigen. Kein Schritt wird als erledigt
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

Auf Grundlage des Einrichtungsablaufs vom 02./03.12.2026 wird die lange Einzelabfolge auf wenige gruppierte
Vorbedingungen reduziert. Ziel sind höchstens rund zehn nummerierte Handlungen:

1. VPS und erforderliche Kapazität bestellen.
2. Object-Storage-Projekt(e) bestellen und kontrollierte Zugangsdaten ausstellen lassen.
3. Kunden-/VPS-Zuordnung und Anbieterwahl in der versionierten, geheimnisfreien Konfiguration freigeben.
4. Age-Sicherungsschlüssel erzeugen und privaten Schlüssel offline verwahren.
5. Kunden- und Plattform-Secrets sowie Alarm-Zugangsdaten über den freigegebenen Secret-Weg setzen.
6. DNS-Einträge auf den bereitgestellten Dienst zeigen lassen.
7. Anbieter-Firewall für die freigegebenen öffentlichen Dienste und Scan-Quellnetze bestätigen.
8. Den initialen Workflow ausführen und die menschenpflichtigen Bestätigungen protokollieren.
9. Den generierten Notfall- und Verfahrenssatz übernehmen und ausserhalb des Systems verwahren.
10. Den Abnahmebericht prüfen und die Betriebsfreigabe erteilen.

Die Einzelhandlungen `archiv-sicherung.conf` ausfüllen, `restic init` manuell über den Forced Command ausführen,
Tailscale-Policy ändern und alte UFW-Regeln von Hand bearbeiten werden nicht als eigenständige Handlungen
fortgeführt: die Sicherungskonfiguration wird aus geprüfter Konfiguration generiert, das Repo-Initialisieren wird
durch ein enges und idempotentes Gate kontrolliert, neue Kunden haben kein Tailnet-Relais und ein frischer Host
erhält seine Firewallregeln aus dem Bootstrap. Änderungen an Cloud-Firewall und DNS bleiben menschlich, solange
dafür kein eng begrenzter API-Zugang freigegeben ist.

Die Checkliste ist ein Zielbild. Der Ist-Abgleich, die Zuordnung aller am 02./03.12. genannten Einzelschritte und
die genaue Zählung stehen im Spike-Bericht; die Liste darf erst nach Fabians Prüfung als verbindliche Betriebsfolge
freigegeben werden.

## Mandantentrennung und gemeinsame Ressourcen

### Geteilte Laufzeit und Datenbank

**Empfehlung:** eine Archiv-Installation je VPS mit Schema pro Mandant, entsprechend ADR-002, und ohne
Mandantenspalte als alleinige Zugriffsschranke. Jede Anfrage bleibt an den verifizierten Mandantenclaim beziehungsweise
das API-Token gebunden. Der Workflow validiert eine eindeutige Zuordnung von Benutzeridentität und Issuer zu genau
einem konfigurierten Kunden/Mandanten.

Eine gemeinsame PostgreSQL-Instanz und ein gemeinsames Quarkus-Verfahren reduzieren die Betriebsfläche. Sie sind
jedoch eine gemeinsame Fehler- und Ressourcen-Domäne: ein PostgreSQL-Administrator, Host-root, Datenbank-Superuser
oder Fehler in einem Schema-Suchpfad kann mehr als einen Kunden betreffen. Backups der gemeinsamen Datenbank
enthalten zunächst Daten mehrerer Kunden. Ein per-Kunde-Export für die Restore-Probe muss deshalb nachweisen, dass
keine anderen Mandantendaten in Probe-Dumps, Logs oder Artefakten verbleiben. Jedes per-Mandantenschema wird
weiterhin über Liquibase provisioniert; bestehende Changesets werden nicht geändert.

**Ressourcen:** das VPS-Gesamtbudget umfasst Betriebssystem, Proxy, Monitoring, Datenbank, Keycloak, API/Worker,
SFTP und Probe. Je Kunde sind Admission-Budget, Speicherwachstum, Dokumentmenge, Auftragsmenge und Sicherungsvolumen
als messbare Quoten zu konfigurieren. Ein einzelnes Quarkus- oder PostgreSQL-Containerlimit ist keine harte
Mandantenquota; bis zu einer technischen Durchsetzung schützt die Konfiguration nur durch konservative
Kapazitätsplanung und Ablehnung einer Überbelegung. Die Umsetzung muss diese Grenze offen ausweisen.

### Object Storage und Object-Lock-Risiko

**Wichtiger Befund aus ADR-007 und seinem Nachtrag vom 03.12.2026:** beim verwendeten Infomaniak-Object-Storage ist
ein S3-Schlüssel projektweit wirksam. Alle Schlüssel des Projekts können `s3:BypassGovernanceRetention` verwenden
und eine Bucket Policy ändern oder entfernen; ein Bucket pro Mandant und eine Deny-Policy sind daher keine
Sicherheitsgrenze zwischen Kunden. `archiv/` im Modus GOVERNANCE kann mit einem kompromittierten Schlüssel
verändert oder gelöscht werden. Nur COMPLIANCE-gesperrte Manifeste verhindern die Verkürzung der eigenen Sperre;
das zeitgestempelte Manifest deckt Veränderungen auf, verhindert sie aber nicht.

**Empfehlung, vorbehaltlich eines Entscheids:** ein eigenes Object-Storage-Projekt und eigene Credentials pro Kunde,
damit ein kompromittierter Projektschlüssel nicht alle Kunden desselben VPS umfasst. Das erzeugt zusätzliche
Bestell- und Secret-Schritte. Ein gemeinsames Projekt pro VPS vereinfacht das Setup, verbindet aber alle Kunden
durch den projektweiten Schlüssel und erhöht das Risiko bei Governance-Bypass, Bucket-Policy-Änderung und
Probe-Zugriff. Die tatsächliche Projektgrenze ist `[offen: Object-Storage-Projekt je Kunde oder je VPS]`; bis zu
ihrem Entscheid darf die Spec nicht von Isolation durch einzelne Buckets oder Schlüssel im selben Projekt sprechen.

### Keycloak

Varianten:

- **Ein Realm je Kunde (Empfehlung):** Rollen, Clients, Einladungen und Realm-Export sind je Kunde getrennt und
  werden aus Kundenkonfiguration provisioniert. Ein gemeinsamer Keycloak-Prozess und eine gemeinsame Datenbank
  bleiben eine Host- und Administrationsgrenze. Die Anwendung muss für jeden konfigurierten Issuer eine explizite
  Zuordnung zu einem Kunden und Mandanten prüfen; ein Claim allein darf keine beliebige Mandantenauswahl bewirken.
- **Gemeinsamer Realm mit kundenspezifischen Gruppen:** weniger Instanzen und einfacher zentraler Login, aber
  gemeinsame Realm-Rollen, Benutzerverwaltung, Client-Konfiguration und Realm-Admin-Fläche. Fehler bei
  Gruppenzuordnung oder Adminrechten können mehrere Kunden betreffen.
- **Keycloak-Instanz je Kunde:** stärkere Laufzeit- und Datenbanktrennung, aber mehr Container, CPU/RAM, Updates und
  Restore-Aufwand pro Kunde; dies kann dem Ziel einer gemeinsamen, kostengünstigen VPS widersprechen.

Offen sind der Entscheid Realm/Gruppen/Instanz, die sichere Issuer-Zuordnung im Quarkus-OIDC-Betrieb und der
nachweisbare Export bzw. Restore eines einzelnen Kunden ohne Benutzer- oder Realm-Daten anderer Kunden.

### Schlüssel und Admin-Zugänge

Mindestens getrennte Schlüsselrollen: age-Sicherungsschlüssel (privater Teil offline), Probe-Schlüssel (privater Teil
nur root-lesbar auf der zugeordneten VPS), App-/S3-Schlüssel (nur für den erforderlichen Archivdienst), täglicher
append-only-Sicherungszugang und gesonderter Ausdünnungsschlüssel. Schlüssel werden nicht zwischen Kunden
wiederverwendet, ausser die nachgewiesene Providerfunktion erlaubt keine getrennten Rollen; eine solche
Einschränkung wird als offene Sicherheitslücke ausgewiesen.

Der Probe-Schlüssel bleibt je Kunde auf der VPS und wird nur dem Einmal-Dienst der passenden Restore-Probe
zugänglich. Weil host-root alle Dateien auf dieser VPS erreichen kann, schützt diese Aufteilung gegen Fehler und
gewöhnliche Containerkompromittierung, nicht gegen einen Host-root-Einbruch. Die Root-Trust-Domäne der
gemeinsamen VPS ist eine verbleibende gemeinsame Ausfallgrenze.

## Sicherungsziele und Restore-Probe

Die Kunden- oder VPS-Konfiguration wählt einen Zieladapter aus:

| Zieltyp | Vorgesehener Zugriff | Unveränderbarkeit / offene Prüfung |
| --- | --- | --- |
| Hostpoint | restic über SSH mit Forced Command und append-only | append-only begrenzt den täglichen Schlüssel; Kontokompromittierung kann das Ziel weiterhin betreffen. Vertrag, Speicherort und Wiederherstellung je Kunde prüfen. |
| cloudscale.ch Object Storage | S3-kompatibler Adapter und eigener Zugang | Object Lock und Retention technisch nachweisen; Provider- und Konto-Isolation gegenüber dem Primärspeicher prüfen. |
| Kundenspeicher | nur über einen geprüften, dokumentierten Adapter | Kunde muss Standort, Rechte, append-only/Object Lock, Kontinuität und Restore-Verfügbarkeit nachweisen. |

Die Auswahl ist pro Kunde oder pro VPS möglich, jedoch nicht pro freiem Laufparameter. Ein Zieladapter muss
validieren: Schweizer Speicherort, Verschlüsselung vor Transport, Hash-Register, vollständige Artefaktkette,
Restic/Object-Lock-Eigenschaften, Fristen, Löschweg und erfolgreiche Wiederherstellung. Unbekannte oder nicht
verifizierte Backends werden abgelehnt.

Sicherungsinhalte werden vor dem Verlassen des Servers mit age an getrennte Empfänger verschlüsselt. Der
Sicherungsworkflow liest und transportiert nur Chiffrat. Sein SSH-Zugang bleibt auf Forced Commands beschränkt;
der tägliche Schlüssel ist append-only, und Ausdünnen erfordert einen zweiten Offline-Schlüssel. Der private
age-Schlüssel bleibt offline. Der private Probe-Schlüssel ist separat und nur auf der VPS; restic-Zugangsdaten
werden nie zur VPS übertragen.

Die Restore-Probe ist je Kunde auswählbar und liefert ein kundengebundenes Ergebnis. Sie verwendet einen
wegwerfbaren Wiederherstellungsbereich, Lauf-IDs, Hash-Manifest und eine eingeschränkte Egress-Allowlist. Der
Probe-Eingang nimmt ausschliesslich erwartete Chiffrate mit übereinstimmenden Hashes an. Kein Erfolg wird
ausgewiesen, solange Inventar, DB-Schemas, Realm-/Identitätsdaten, Dateien, Object-Lock-Status, Anmeldung und
Prüflauf nicht übereinstimmen.

Offen bleibt, ob die gemeinsame PostgreSQL- und Keycloak-Datenbank einen wirklich kundenisolierten Restore erlaubt
oder ob deren Exporte nach Kunde partitioniert beziehungsweise zusätzliche Datenbank-/Keycloak-Instanzen je Kunde
erforderlich sind. Diese Frage ist ein Freigabegate, nicht eine Implementierungsannahme.

## Netzwerk, Scan-Eingang und Betrieb

### Kein Tailnet für neue Archiv-VPS

Neue Archiv-VPS erhalten keine Tailscale-Abhängigkeit, keinen Heimserver als Relais und keine Abhängigkeit von
Home-Grafana. Externe Health-Prüfung, E-Mail- oder Healthchecks-Alarme müssen ohne Heimserver funktionieren.
Der Betrieb kann interne Kennzahlen auf der VPS sammeln und nur erforderliche Statuswerte nach aussen melden.
Die Urinet-VPS und deren Tailnet-Monitoring/Relais bleiben unberührt.

### Scan-Eingang

Für neue Kunden wird ein direkter, öffentlicher SFTP-Eingang mit kundenspezifischem Schlüssel, virtueller Wurzel,
Zugriff nur auf Schreiben, ohne Shell/Exec/Weiterleitung und mit Sitzungs-, Mengen- und Fehlversuchsgrenzen
vorgesehen. Die vom Kunden konfigurierte IP-Allowlist ist Bestandteil der versionierten Konfiguration. Eine
äussere Firewall kann bei gemeinsamer VPS nur die Vereinigung der freigegebenen Quellnetze am gemeinsamen Eingang
filtern; die Zuordnung und Prüfung je SFTP-Konto muss zusätzlich im Dienst oder in einer nachweislich
kundenspezifischen Netzwerkgrenze erfolgen. Quelladressen hinter TCP-Proxy/NAT dürfen nicht als eindeutige
Kundenidentität angenommen werden.

Offen ist die konkrete Durchsetzung je SFTP-Konto bei gemeinsamem Listener und die Frage, ob eigene Listener oder
Ports je Kunde nötig sind. Ohne einen nachgewiesenen, kundengenauen Filter bleibt der Eingang geschlossen und ein
alternativer Scanweg ist ausdrücklich zu entscheiden. Der bestehende Urinet-Weg über das Tailnet-Relais wird
dadurch nicht verändert.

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

**Vorläufige Empfehlung:** Shell-Bootstrap für den kleinen, einmaligen Host-Footprint, weil das bestehende VPS-Repo
bereits einen idempotenten Bootstrap mit Tests und Forced-Command-Deploy besitzt. Kunden- und VPS-Zielzustände
bleiben deklarativ in Dateien; jede Phase bekommt Syntax-/Policy-Prüfung, Probe im Wegwerfhost, Wiederholungstests
und eine sichere Abbruchbehandlung. Ansible bleibt eine Alternative, falls der Pilot zeigt, dass eine
Shell-Lösung für mehrere VPS schlechter prüf- oder wartbar ist. `[offen: Shell oder Ansible nach Pilot]`.

Keine Variante darf eine volle VPS-Admin-Shell oder einen weitreichenden Cloud-API-Token in GitHub voraussetzen.
Falls der Provider nur mit einem solchen Token erreichbar ist, bleibt die notwendige Provideraktion manuell.

## Updates und Rollback

Ein Fleet-Workflow wählt eine bereits geprüfte Release-Version und Konfigurationsversion und deployt diese je
Archiv-VPS mit beschränktem SSH-Schlüssel/Forced Command. Ziele laufen seriell oder mit expliziter Obergrenze;
jedes Ziel erhält ein eigenes Ergebnis. Ein Fehlschlag auf einem Ziel darf weder den Erfolg eines anderen vortäuschen
noch unbeteiligte Umgebungen ändern. Health, Authentisierung, Containerzustand, Ressourcen und Compose-Policy
werden nach dem Deploy geprüft. Bei Fehlern wird das Vorgänger-Image wiederhergestellt, sofern das Datenbankschema
kompatibel ist. Rollback stellt weder Compose-Datei noch Schema, Buckets oder Sperren automatisch zurück.

Ein Deploy desselben unveränderten Release- und Konfigurationspaars ist ein No-op. Konfigurationsänderungen sind
sichtbar, Geheimnisrotationen nur auf ausdrückliche Anforderung und nie als Nebeneffekt eines wiederholten Deploys.
Anwendungsänderungen, die mehrere OIDC-Issuer, kundenbezogene Sicherungen oder Kundenlöschung betreffen, benötigen
vorherige Backend-Aufgaben und ihre Tests; dieses Design allein ändert keine aktuelle API.

## Kündigung und GeBüV / Datenschutz

Der Export und die geordnete Deaktivierung bauen auf Spec 03, Requirement 8.3 und 8.5 auf. Spec 08 ist zurzeit ein
nicht freigegebener Entwurf und entscheidet weder Berechtigung noch Aufbewahrung und Löschung. Bis zu ihrer Freigabe
ist automatische Kundenlöschung gesperrt. Selbst nach Freigabe dürfen Object-Lock-Sperren nie verkürzt werden;
ein Exportbericht muss ausstehende Primärdaten, abgeleitete Daten, Sicherungskopien und deren Fristen nennen.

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
  SFTP-Benutzer, Sicherungsziel und Restore-Probe geprüft; Cross-tenant-Lese-, Schreib- und Delete-Versuche scheitern.
- Bootstrap: frischer Testhost, Wiederholung, Abbruch nach jeder Phase, verwaiste Teilressourcen, Netzfilter und
  Rollback testen.
- Sicherung: je Zieltyp `backup`, Integritätsprüfung und vollständiger Restore; append-only verweigert Löschen,
  Lock-Modus und Sperrfrist werden separat geprüft.
- Fleet-Deploy: erfolgreiche und fehlschlagende Ziele, gemischte Versionen, Rollback mit und ohne kompatibles Schema,
  Health und Protokollierung.
- Monitoring/SFTP: Tests ohne Heimserver; IP-Allowlist wird mit zwei Kunden und kollidierenden/überlappenden
  Quellnetzen geprüft.
- Produktive Freigabe erst nach Review der offenen Sicherheitsfragen in `requirements.md`, Restore-Protokoll,
  manueller Checkliste und rechtlicher Prüfung von Vertragsende und GeBüV.

## Offene Punkte

- `[offen: Object-Storage-Projektgrenze je Kunde oder je VPS und Auswirkung der projektweiten Bypass-Rechte]`
- `[offen: Keycloak-Isolationsmodell und kundenisolierter Realm-/DB-Restore]`
- `[offen: Durchsetzung harter Ressourcenquoten je Mandant innerhalb gemeinsamer Dienste]`
- `[offen: Per-Kunde-Backup und Restore, wenn Primär- und Keycloak-Datenbank physisch geteilt sind]`
- `[offen: Zieladapter-Eigenschaften und Zulassung der drei Zweitkopie-Zielarten]`
- `[offen: SFTP-IP-Allowlist je Kundenkonto am gemeinsamen öffentlichen Listener]`
- `[offen: Anbieter-Firewall-API oder manuelle Freigabe; minimal zulässige Tokens]`
- `[offen: Kündigungs- und Löschverfahren bis zur Freigabe von Spec 08]`
- `[offen: Alarmkanäle, Zustellnachweis, Verantwortlichkeit und Aufbewahrung]`
- `[offen: Shell-Bootstrap oder Ansible nach Pilot]`
- `[offen: spätere Migration der bestehenden Urinet-VPS; in dieser Spec nicht beauftragt]`
