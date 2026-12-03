# Bestandsaufnahme für Spec 10 – Bereitstellung mehrerer Kunden

**Stand: 03.12.2026.** Vorläufige Bestandsaufnahme des Einrichtungsablaufs vom 02./03.12.2026. Der Quellenabgleich mit
Nachtbericht und LLM-Wiki ist im Nachreview R zu #883 dokumentiert. Dabei wurde ergänzt, dass der Erstdeploy des
SFTP-Dienstes über einen manuell gestarteten Workflow ausgelöst wird (H9); die Zuordnung wird in Aufgabe 10.1
abgenommen. Die Angaben stützen sich zudem auf das README von `infomaniak-vps`, die Specs und den Auftrag. Keine
Betriebswerte oder Kundendaten sind enthalten.

## Kurzbefund

Von 41 heutigen Handgriffen entfallen im Standardpfad 5, 11 werden automatisiert und 25 bleiben menschlich: 22 je neue
VPS und 3 je weiterem Kunden. H36 ist ein zusätzlicher bedingter Handschritt, falls ein Kunde einen mandantenspezifischen
Keycloak-Client benötigt. Die 22 VPS-Handgriffe lassen sich zu rund zehn gebündelten Handlungen zusammenfassen, was Fabian in
Aufgabe 10.1 abnimmt. Die drei menschlichen Schritte im Standardpfad je weiterem Kunden sind H6 (S3-Zugang ausstellen), H15
(kundenbezogene Secrets setzen) und H38 (SFTP-Kundenschlüssel entgegennehmen und Scanner-Profil einrichten). H39
(Kunden-IP-Liste) wird automatisiert angewendet und gehört nicht zu den drei menschlichen Schritten. Workflow-Patches
zur Zieleintragung entfallen (H16); Keycloak-Benutzer und -Gruppe werden automatisiert angelegt (H35). H36 ist im
Standardpfad entbehrlich, weil die gemeinsamen Clients mandantenneutral bleiben. Benötigt ein Kunde wegen Theme oder
Redirect-URI einen mandantenspezifischen Client, richtet der Betreiber ihn gemäss Spec 03 manuell ein; das ist ein
zusätzlicher, bedingter Handschritt je Kunde.

Die wichtigsten offenen Vorbehalte sind die Benutzergrenze im Object Storage (Spike 10.13; unklarer Befund gilt als
negativ und führt zu «Projekt je Kunde») sowie die rechtliche Prüfung gemeinsamer VPS, Zweitkopie und Löschung bis
Spec 08. Eine Kündigung löscht Sicherungen nicht sofort: Die Bucket-Stände werden nach Freigabe gemäss Spec 08 einmalig
aus der Zweitkopie herausgelöst; Datenbank-Dumps bleiben bis zum Ablauf der Aufbewahrung erhalten.

## Einrichtungsablauf vom 02./03.12.2026 – Handschritte einzeln

Jede Zeile ist ein Handgriff des heutigen Ablaufs (ohne Werte). Einordnung: **A** = wird automatisiert, **M** = bleibt
Handschritt, **E** = entfällt bei neuen VPS. Geltung: **V** = einmal je neue VPS, **K** = einmal je weiterem Kunden auf einer
bestehenden VPS (Entscheide 1–3 vom 03.12.2026: ein Object-Storage-Projekt je VPS mit Benutzer je Kunde, ein Export, ein
age-Schlüssel und ein restic-Repository je VPS). «Automatisierbar» heisst: im Bereitstellungsworkflow nachweisbar umsetzbar,
ohne breit berechtigten Anbieter-API-Token.

**Quellenabgleich:** Review R zu #883 hält den Abgleich von Nachtbericht und LLM-Wiki fest. Die dabei ergänzte manuelle
Auslösung des Erstdeploys des SFTP-Dienstes ist bei H9 vermerkt. Fabian nimmt die Zuordnung der Schritte in Aufgabe
10.1 ab und ergänzt dort allenfalls noch Fehlendes.

| Nr | Handschritt heute | Ziel | Geltung |
| --- | --- | --- | --- |
| H1 | VPS bestellen | Handschritt | je VPS |
| H2 | SSH-Schlüssel des Betreibers beim Erstellen der VPS hinterlegen | Handschritt | je VPS |
| H3 | DNS-Einträge für App- und Anmelde-Adresse setzen | Handschritt | je VPS |
| H4 | Object-Storage-Projekt bestellen | Handschritt | je VPS |
| H5 | Probe-S3-Benutzer und EC2-Credentials im Projekt anlegen | Handschritt | je VPS |
| H6 | App-S3-Zugang (OpenStack-Benutzer, EC2-Credentials) für den Kunden anlegen | Handschritt | je Kunde |
| H7 | Deploy-Schlüsselpaar erzeugen, öffentlichen Teil ins Infra-Repo legen | Handschritt | je VPS |
| H8 | Sicherungs- und Abholschlüssel (öffentliche Teile) ins Infra-Repo legen | Handschritt | je VPS |
| H9 | `einrichten.sh` mit SFTP-Port/-Modus ausführen; Erstdeploy des SFTP-Dienstes über den Workflow manuell starten | automatisiert | je VPS |
| H10 | Tailscale-Policy für die VPS anpassen | entfällt | – |
| H11 | Tailnet-Relais für SFTP und Monitoring einrichten | entfällt | – |
| H12 | UFW-Altregeln prüfen und bereinigen | entfällt | – |
| H13 | Cloud-Firewall: öffentliche Dienste und freigegebene Quellnetze eintragen | Handschritt | je VPS |
| H14 | Repo-Variablen und Secret für den Deploy setzen (Host, Fingerabdruck, SSH-Schlüssel) | Handschritt | je VPS |
| H15 | Weitere Secrets im App-Repo und im Infra-Repo setzen (S3, KI-Token, Datenschlüssel, Keycloak-Dienstkonto) | Handschritt | je Kunde |
| H16 | Workflow-Änderungen (Ziel eintragen) in `maintenance` und im App-Repo übernehmen | entfällt | – |
| H17 | `archiv-sicherung.conf` ausfüllen | automatisiert | je VPS |
| H18 | Age-Sicherungsschlüssel erzeugen, privaten Teil offline verwahren (nie im Workflow, nie auf der VPS), öffentlichen Empfänger eintragen | Handschritt | je VPS |
| H19 | Probe-Schlüssel erzeugen (entsteht als root auf der VPS, privater Teil verlässt sie nie) | automatisiert | je VPS |
| H20 | Archiv-Timer aktivieren (nach Freigabe durch Fabian) | Handschritt | je VPS |
| H21 | `probe-s3.conf` mit den vier Werten befüllen, Rechte setzen | Handschritt | je VPS |
| H22 | `probe-egress-targets` mit dem S3-Ziel befüllen | automatisiert | je VPS |
| H23 | `probe-secrets check` ausführen | automatisiert | je VPS |
| H24 | Probe-Compose auf die VPS bringen und den festgehaltenen Hash nachführen | automatisiert | je VPS |
| H25 | Zweitkopie-Ziel einrichten: eigenes Konto und Verzeichnis beim Anbieter | Handschritt | je VPS |
| H26 | `authorized_keys` mit Forced Command append-only auf dem Ziel eintragen | Handschritt | je VPS |
| H27 | restic-Passwort erzeugen und als Secret ablegen | Handschritt | je VPS |
| H28 | `restic init` über den Forced Command ausführen | automatisiert | je VPS |
| H29 | Zweiten Ausdünn-Schlüssel erzeugen und offline verwahren | Handschritt | je VPS |
| H30 | Erste Abholung der Sicherung von Hand auslösen und prüfen | Handschritt | je VPS |
| H31 | Erste Restore-Probe von Hand auslösen, Hash-Spiegel und Gruppen kontrollieren | Handschritt | je VPS |
| H32 | Monitoring- und Alarmregeln anlegen (heute am Heimserver) | automatisiert | je VPS |
| H33 | Externen Dead-man-Check und Alarm-Mailadresse einmalig anlegen | Handschritt | je VPS |
| H34 | Mandant anlegen (`archiv mandant anlegen`) | automatisiert | je Kunde |
| H35 | Erste Benutzer in Keycloak anlegen (`kcadm` im Wegwerf-Container) | automatisiert | je Kunde |
| H36 | Falls für Theme oder Redirect-URI nötig: mandantenspezifischen Keycloak-Client und -Theme in der Admin-Konsole einrichten (Spec 03, Req 2.3; gemeinsame Clients bleiben mandantenneutral) | Handschritt, bedingt | je Kunde |
| H37 | SFTP: Host-Key-Fingerabdruck prüfen und dem Kunden mitteilen | Handschritt | je VPS |
| H38 | SFTP: Kundenschlüssel entgegennehmen und Scanner-Profil beim Kunden einrichten | Handschritt | je Kunde |
| H39 | SFTP: Kunden-IP-Liste festlegen | automatisiert | je Kunde |
| H40 | Notfallunterlagen nachführen | Handschritt | je VPS |
| H41 | Abnahmebericht prüfen und Betriebsfreigabe erteilen | Handschritt | je VPS |

**Summen:** heute 41 Handschritte. Im Standardpfad entfallen 5, werden 11 automatisiert und bleiben 25 von Hand
(22 je neue VPS, 3 je weiterem Kunden). H36 ist ein zusätzlicher bedingter Handschritt je Kunde, falls ein
mandantenspezifischer Keycloak-Client für Theme oder Redirect-URI benötigt wird; dann bleiben insgesamt 26 von Hand.

**Prüfung des Ziels «rund zehn»:** Die 22 bleibenden Handschritte je neue VPS sind deutlich mehr als zehn, wenn man sie
einzeln zählt. Sie lassen sich zu etwa zehn Handlungen bündeln (Bestellung und Zugang, DNS und Firewall, Secrets, Schlüssel,
Zweitkopie-Ziel, Alarmkanal, erste Läufe und Abnahme, Notfallunterlagen), aber nur als Bündel, nicht als Einzelschritte.
Die Spec weist darum beides aus (Design, «Human-in-the-loop-Checkliste»): rund zehn **Handlungen** je neue VPS, zusätzlich
3 Einzelschritte je weiterem Kunden. Ob «rund zehn» als Bündel gilt, entscheidet Fabian mit der Abnahme in 10.1.

**Schlüssel:** Der private age-Sicherungsschlüssel und der zweite Ausdünn-Schlüssel entstehen offline beim Berechtigten, nie
im Workflow und nie auf der VPS. Der Probe-Schlüssel entsteht als root auf der VPS; sein privater Teil verlässt sie nie und
gehört nicht in die Notfallunterlagen.

## Gelesene Bausteine und Status

| Bereich | Vorhandener Stand | Folge für Spec 10 |
| --- | --- | --- |
| Archiv-App | Mandantenschema, Mandantenprovisionierung und ein Bucket je Mandant bestehen (Spec 01, ADR-002). Mehrere Kunden auf derselben VPS mit kundenspezifischer Sicherung und Restore sind nicht nachgewiesen. | Wiederverwenden, aber Kundenisolation über alle Pfade testen. |
| VPS-Setup | `infomaniak-vps` enthält `einrichten.sh`, idempotenten `bootstrap.sh`, Forced Commands, Compose-Policy, Hostfirewall und Egress-Filter. | Bootstrapping übernehmen; Kundenkonfiguration, nicht konkrete Hostwerte, als Eingabe. |
| Deploy | Archiv-Workflow liefert Bundle, wartet auf Health und versucht Image-Rollback. Der aktuelle Workflow ist auf eine Instanz/Zielkonfiguration zugeschnitten. | Fleet-Workflow mit je-Ziel-Ergebnis, beschränkten Zugangsdaten und No-op-Verhalten. |
| Sicherung | Archivexport erzeugt Chiffrate; zentraler `maintenance`-Workflow schreibt aktuell in ein festes restic-Ziel. Hostpoint-Zugang wird durch Forced Command eingegrenzt. | Zieladapter ergänzen; ein Export, ein age-Schlüssel und ein restic-Repository je VPS (Entscheid 03.12.2026); Einzel-Wiederherstellung eines Kunden über Mandant und Bucket-Präfix; kein Klartext im Runner. |
| Restore-Probe | Probe-Gate, Probe-Schlüssel auf der VPS, Hash-Spiegel, Restore-Dienst und Egress-Allowlist bestehen in verschiedenen Teilen. | Die Probe prüft je VPS alle Mandanten aus dem gemeinsamen Lauf; Nachweis je Mandant (Schema, Bucket-Präfix). |
| Monitoring | `infomaniak-vps` liefert Kennzahlen; `onprem-infrastructure` liest Teile über Tailnet und Heimserver. | Externe Health-, Alarm- und Restore-Proben ohne Heimserver bereitstellen. |
| Scan-Eingang | SFTP ist ein separater, gehärteter Dienst; der aktuelle Betriebsweg nutzt laut Spec 09 ein Heimserver-Relais/Tailnet. | Für neue Kunden öffentlicher SFTP-Zugang mit kundengerechter IP-Allowlist und ohne Relais; Urinet unverändert. |
| Kündigung | Spec 03 beschreibt Export und geplantes Entfernen; Spec 08 ist ein nicht freigegebener Entwurf. Sicherungsstände können Daten weiter enthalten. | Keine automatische Löschung vor Freigabe von Spec 08 und rechtlichem Entscheid. Danach Bucket-Stände mit `restic rewrite --forget` oder Rewrite und explizitem `forget` der Originale herauslösen, danach über den Ausdünn-Zugang mit Offline-Schlüssel `prune` und `check`; Tags der Bucket-Zuwächse erhalten. |
| Zweitkopie-Ziel | ADR-008 und Spec 01 legen Hostpoint/restic als aktuellen Urinet-Weg fest, mit cloudscale.ch als Option. | Zulässig sind Hostpoint (eigenes Konto je VPS), cloudscale.ch mit Object Lock und Kundenspeicher nur mit nachgewiesenem append-only/Object Lock in der Schweiz; Eigenschaften je Ziel werden getestet. |

## Offene Befunde und Risiken

1. **S3-Benutzergrenze:** entschieden 03.12.2026 (Benutzer je Kunde im Projekt je VPS), aber erst nach Spike 10.13
   gültig. Mit Wegwerf-Buckets beide Richtungen (A→B und B→A) prüfen: Lesen, Schreiben, Bypass-Verkürzen und -Löschen
   von GOVERNANCE-Sperren, Bucket-Policy ändern und Bucket anlegen mit möglicher Beeinträchtigung des anderen
   Kunden-Buckets. Ein unklarer Befund gilt als negativ und führt zu «Projekt je Kunde».
2. **Keycloak:** entschieden 03.12.2026: gemeinsamer Realm wie Spec 03. Risiko: ein Rollen- oder Gruppenfehler wirkt
   kundenübergreifend. Gegenmassnahme: Tests je Mandant, Isolationstests nach Spec 03, Aufgabe 12.3.
3. **Ressourcen:** ein gemeinsamer JVM-/DB-Container bietet keine harte Quote je Kunde. Entschieden 03.12.2026: keine
   harte Quote, sondern Obergrenze Kunden je VPS mit Zulassungskontrolle; bei Bedarf eigene VPS.
4. **SFTP-Allowlist:** eine Firewall-Allowlist am gemeinsamen Listener ist eine Vereinigungsmenge. Entschieden
   03.12.2026: Die kundengenaue Allowlist wird je Konto im SFTP-Dienst geprüft (direkter Port oder PROXY-Protokoll);
   bis zum Test bleibt der Eingang geschlossen.
5. **GeBüV und Datenschutz:** Manifeste und Prüfsummen beweisen Integrität, nicht Isolation. Gemeinsam genutzte
   Admin- und Host-Root-Domänen sowie Backupkopien brauchen Vertrags-, Datenschutz- und Rechtsprüfung.
6. **Löschung:** Spec 08 ist nicht freigegeben. Entschieden 03.12.2026: Kündigung bis dahin nur Export, Übergabe und
   Deaktivierung. Nach einer durch Spec 08 erlaubten Löschung werden die Bucket-Stände des Kunden einmalig mit
   `restic rewrite --forget` unter Ausschluss des Bucket-Präfixes beziehungsweise Mandantenpfads herausgelöst;
   alternativ werden nach dem Rewrite die Original-Snapshots ausdrücklich mit `forget` entfernt. Rewrite und
   Entfernen der Originale sowie `prune` und `check` laufen über den Ausdünn-Zugang mit Offline-Schlüssel.
   Die Tags der Bucket-Zuwächse bleiben an den Ersatz-Snapshots erhalten. Datenbank-Dumps bleiben bis zum Ablauf ihrer Aufbewahrung (bis zu 10
   Jahresstände); Verfahrensbeschreibung und Vertrag je Kunde legen diese Restaufbewahrung offen.
7. **Provider-Firewall:** entschieden 03.12.2026: von Hand, kein Provider-Token in GitHub.

## Quellen (nur lesend geprüft)

- `.kiro/specs/01-archiv-kern/requirements.md`, `design.md`, `tasks.md` (Req 16, Aufgaben 5.x und 31.x)
- `.kiro/specs/03-zweiter-mandant/`, `.kiro/specs/05-mandanten-konfiguration/`,
  `.kiro/specs/08-loeschung-revdsg/`, `.kiro/specs/09-produktivimport/`
- LLM-Wiki: `wiki/projekte/onprem-infrastructure.md` (Heimserver und Verwaltung über Tailscale)
- `deploy/`, `.github/workflows/infomaniak-deploy.yml`, `docs/adr/ADR-007`, `ADR-008`, `ADR-016`, `ADR-020`,
  `docs/betrieb/`, `docs/wiederherstellung.md`, `docs/notfall/`, `docs/verfahrensbeschreibung.md`
- `infomaniak-vps`: `README.md`, `einrichten.sh`, `bootstrap.sh`, `bin/`, `etc/`, `systemd/`, `probe/`,
  `tailnet/` (keine Dateien geändert)
- `maintenance`: `README.md`, `scripts/archiv-*`, `.github/workflows/backup.yml` und
  `.github/workflows/archiv-restore-probe.yml` (keine Dateien geändert)
- `onprem-infrastructure`: `README.md`, Monitoring- und SFTP-Relais-Abschnitte (keine Dateien geändert)
