# Requirements Document — 10 Bereitstellung per Knopfdruck

## Einleitung

Diese Spec beschreibt die Einrichtung und den Betrieb neuer Archiv-Plattformen für weitere Kunden. Eine neue VPS kann
einen oder mehrere Mandanten tragen. Die bestehende Urinet-VPS bleibt unverändert; eine Migration dorthin oder von dort
weg ist nicht Teil dieses Auftrags.

Grundlage ist der Auftrag von Fabian vom 03.12.2026 und seine an diesem Tag festgehaltenen Entscheide. Diese Spec
beschreibt ausschliesslich Zielbild und Umsetzungsvorbereitung. Es erfolgen keine Code- oder Infrastrukturänderungen;
mit der Umsetzung wird frühestens im Januar 2027 begonnen.

Entschieden von Fabian am 03.12.2026 (Zusammenfassung, Einzelheiten in den Kriterien und in ADR-021): ein
Object-Storage-Projekt je VPS mit eigenem OpenStack-Benutzer und eigenen S3-Zugangsdaten je Kunde, bedingt durch den
Spike 10.13 (sonst Projekt je Kunde); gemeinsamer Keycloak-Realm wie Spec 03; ein Export, ein age-Sicherungsschlüssel
und ein restic-Repository je VPS; Obergrenze Kunden je VPS statt harter Ressourcenquote; Kündigung bis Spec 08 nur
Export, Übergabe und Deaktivierung. Nach einer durch Spec 08 erlaubten Löschung werden die Bucket-Daten des Kunden
einmalig per `restic rewrite --forget` (oder Rewrite mit anschliessendem `forget` der Original-Snapshots) über den
Ausdünn-Zugang mit dem Offline-Schlüssel herausgelöst; danach folgen `prune` und `check` über denselben Zugang. Die
Tags der Bucket-Zuwächse bleiben an den Ersatz-Snapshots erhalten.
Datenbank-Dumps bleiben bis zum Ablauf ihrer Aufbewahrung erhalten (bis zu 10 Jahresstände). Die verbleibende
Aufbewahrung wird je Kunde in Verfahrensbeschreibung und Vertrag offengelegt.

**Nachweisarten.** «Infra-Test» ist ein Shell- oder Python-Test im Infrastruktur-Repository `<archiv-infrastruktur>`
(wo nötig mit Docker-in-Docker), kein JUnit-Test; JUnit gilt nur für Backend und SFTP-Dienst im Archiv-Repository.

Die Kriterien folgen EARS auf Deutsch. Jedes Kriterium nennt seinen Nachweis; wo keine automatisierte Prüfung möglich
ist, steht «Nachweis: Dokument» oder «Nachweis: manuell [Fabian]». Werte, die nicht entschieden sind, bleiben
`[offen: …]`; entschiedene Punkte tragen «entschieden 03.12.2026». Betriebs- und Kundendaten in dieser Spec stehen nur als Platzhalter `<…>`.

Die Spec baut auf Spec 01 (Mandantenkontext, Ablage, Deploy, Sicherung und Restore-Probe), Spec 03
(Mandanten-Lebenszyklus), Spec 05 (Konfiguration je Mandant), Spec 08 (Löschung nach revDSG, zurzeit nicht
freigegeben) und Spec 09 (Scan-Eingang) sowie ADR-007, ADR-008, ADR-016, ADR-020 und ADR-021 auf. Bei einem Widerspruch
zwischen einer bestehenden Betriebsentscheidung und dieser Spec gilt die ausdrücklich von Fabian am 03.12.2026
getroffene Entscheidung nur für neue Archiv-VPS; die Urinet-VPS bleibt nach ADR-020 bestehen.

## Glossar

- **Archiv-VPS** – eine neu bestellte VPS, auf der ein oder mehrere Archiv-Mandanten betrieben werden.
- **Kundenkonfiguration** – versionierte, geheimnisfreie Datei mit dem Sollzustand eines Kunden und seinen
  Mandantenzuordnungen; sie enthält nur Verweise auf Secrets, nie deren Werte.
- **Bereitstellungs-Workflow** – ein freigegebener Workflow oder ein Skript mit menschlicher Checkliste, der aus einer
  geprüften Kundenkonfiguration eine neue Plattform einrichtet oder eine bestehende ergänzt.
- **Kunde** – Vertragspartner des Archivs. Ein Kunde kann einen oder mehrere Mandanten betreiben; eine Zuordnung von
  Kunde zu Mandanten ist in der Kundenkonfiguration festgehalten.
- **Zweitkopie-Ziel** – gewählter Speicher für die verschlüsselte Sicherung; je VPS ein Ziel für alle Kunden dieser VPS
  (entschieden 03.12.2026).
- **Forced Command** – auf einen eng festgelegten Befehl eingeschränkter SSH-Zugang, wie in ADR-008 und im
  Infrastruktur-Repository verwendet.

## Requirement 1: Versionierte Kundenkonfiguration

**User Story:** Als Betreiber möchte ich eine geprüfte Konfiguration pro Kunde pflegen, damit Bereitstellung und
Änderungen nachvollziehbar und wiederholbar sind.

### Acceptance Criteria

1. Das Archiv SOLL für jeden Kunden genau eine versionierte Konfigurationsdatei als Sollzustand verwenden, die
   mindestens Kundenkennung, zugeordnete Mandanten, Ziel-VPS-Kennung, Authentisierungsvariante, Object-Storage-
   Zuordnung (Benutzer und Bucket je Kunde), Sicherungsziel der VPS, Restore-Probe, Scan-Eingang, Ressourcenrichtwerte
   und Meldewege beschreibt. Beispielwerte
   SOLLEN Platzhalter `<…>` sein. Nachweis: Dokument (Schema und Beispielkonfiguration).
2. Die Kundenkonfiguration SOLL keine Zugangsdaten, privaten Schlüssel, Tokens, Passwörter oder sonstigen Secret-Werte
   enthalten; sie DARF nur auf deren Secret-Namen oder Bereitstellungswege verweisen. Nachweis: Infra-Test
   (Konfigurationsprüfung) und Dokument.
3. WENN eine Kundenkonfiguration geprüft oder geändert wird, DANN SOLL der Workflow Schema, Referenzen, Pflichtfelder,
   Ressourcenobergrenzen, eindeutige Kunden- und Mandantenzuordnungen sowie unterstützte Anbieteroptionen vor jeder
   Änderung an einem Ziel prüfen und ungültige Konfigurationen ohne Nebenwirkung ablehnen. Nachweis: Infra-Test und
   Dokument.
4. WENN eine bestehende Konfiguration ohne fachliche Änderung erneut eingereicht wird, DANN SOLL der Workflow den
   Zustand als unverändert ausweisen und keine Ressourcen, Schlüssel, Zugänge oder Daten neu erzeugen. Nachweis:
   Infra-Test (Wiederholungstest).

## Requirement 2: Bereitstellen einer neuen Archiv-VPS

**User Story:** Als Betreiber möchte ich eine neue Archiv-VPS aus einer Kundenkonfiguration bereitstellen, damit neue
Kunden ohne manuelle Einzelkonfiguration starten können.

### Acceptance Criteria

1. WENN eine gültige Kundenkonfiguration und die erforderlichen menschlichen Vorbedingungen vorliegen, DANN SOLL ein
   einzelner freigegebener Workflow oder ein einzelnes Skript die Bereitstellung in dokumentierten Phasen ausführen:
   Konfiguration prüfen, Host-Grundlage einrichten, Härtung und Netzregeln anwenden, Archiv-Dienste bereitstellen
   sowie Kunden und Mandanten provisionieren. Nachweis: Dokument (Ablaufbeschreibung und Testprotokoll).
2. Der Workflow SOLL alles automatisieren, was ohne weitreichende Anbieter-API-Tokens möglich ist; er SOLL nicht
   verlangen, dass ein Mensch dieselben technischen Einstellungen auf mehreren Oberflächen wiederholt. Verbleibende
   Schritte SOLLEN in einer kurzen, nummerierten Checkliste stehen, die getrennt ausweist: (a) rund zehn Handlungen je
   neue VPS (gebündelt; die Einzelschritte stehen in der Bestandsaufnahme) und (b) die Einzelschritte je weiterem Kunden
   auf einer bestehenden VPS. Nachweis: Dokument (gezählte Checkliste, `docs/spikes/10-bestandsaufnahme.md`) und
   manuelle Abnahme [Fabian].
3. WENN ein Schritt fehlschlägt, DANN SOLL der Workflow mit Phase, Zielkennung und handlungsorientierter Meldung
   abbrechen, Teilerfolge und bereits angelegte Ressourcen ausweisen und weder eine gesunde bestehende Kundenumgebung
   ändern noch einen Erfolg melden. Geheimnisse und Dokumentinhalte SOLLEN nicht in Protokollen erscheinen.
   Nachweis: Infra-Test (Fehler- und Wiederholungstests) und Dokument.
4. Der Workflow SOLL keine weitreichenden Zugangstokens für VPS-, DNS-, Object-Storage- oder Sicherungsanbieter
   voraussetzen. Automatische Schritte SOLLEN über eng beschränkte Forced Commands, lokale Konfiguration oder
   einmalige, überprüfte Bereitstellungsaktionen erfolgen. Die Anbieter-Firewall wird von Hand gepflegt; es gibt kein
   Provider-Token in GitHub (entschieden 03.12.2026). Nachweis: Dokument (Rechte- und Secret-Inventar).
5. Eine neue Archiv-VPS SOLL ohne Verbindung zum Heimserver von Fabian bereitgestellt und betrieben werden können.
   Nachweis: Dokument (Netzplan und unabhängiger Funktionstest).
6. Der Workflow SOLL nach der Bereitstellung Sicherheitsprüfungen (Compose-Policy, Netzregeln, Egress, Zugriffe),
   Health und Wiederherstellbarkeit ausführen und die Plattform erst nach allen grünen Pflichtprüfungen als
   betriebsbereit melden. Nachweis: Infra-Test (Prüfphase) und Dokument (Testprotokoll).

## Requirement 3: Kunden und Mandanten hinzufügen oder entfernen

**User Story:** Als Betreiber möchte ich Kunden auf einer bestehenden Archiv-VPS hinzufügen oder geordnet entfernen,
damit mehrere Kunden auf einer Plattform verwaltet werden können, ohne andere Mandanten zu beeinträchtigen.

### Acceptance Criteria

1. WENN ein Kunde zu einer bestehenden Archiv-VPS hinzugefügt wird, DANN SOLL der Workflow ausschliesslich dessen
   konfigurierte Mandantenressourcen provisionieren und prüfen; bereits betriebene Kunden SOLLEN ohne Änderung ihrer
   Daten, Schlüssel, Zugangsdaten oder Betriebszustände bestehen bleiben. Nachweis: automatisierter Isolationstest
   mit mindestens zwei Kunden und Dokument.
2. WENN ein Kunde oder Mandant gekündigt wird, DANN SOLL das Archiv vor jeder Entfernung einen vollständigen Export
   bereitstellen, dessen Übergabe bestätigen lassen und einen Abbauplan mit Datenorten, Sicherungsständen,
   Sperrfristen und offenen Abhängigkeiten ausgeben. Nachweis: Dokument und manuelle Abnahme [Fabian].
3. Das Archiv SOLL Kundendaten erst löschen, wenn der Export bestätigt ist, eine zuständige Person die Löschung
   freigegeben hat und die dann freigegebene Spec 08 das Löschen dieses Datenbestands erlaubt. Aktive Object-Lock-
   Sperren oder nicht freigegebene Löschregeln SOLLEN einen nachweisbaren Abschluss der Löschung verhindern. Bis zur
   Freigabe von Spec 08 beschränkt sich die Kündigung auf Export, Übergabe und Deaktivierung (entschieden 03.12.2026).
   Nachweis: Infra-Test (Abbruch bei offener Freigabe oder aktiver Sperre) und Dokument.
4. WENN eine Löschung zulässig und ausgeführt ist, DANN SOLL das Archiv einen prüfbaren Löschbericht über alle
   betroffenen Primär-, Ableitungs- und Sicherungsorte erzeugen; der Bericht SOLL noch vorhandene, gesperrte oder
   nur nach Ablauf einer Sicherungsfrist löschbare Daten ausdrücklich aufführen. Nach einer von Spec 08 erlaubten
   Löschung SOLL das Archiv die Bucket-Stände des Kunden einmalig mit `restic rewrite --forget` unter Ausschluss des
   konfigurierten Bucket-Präfixes beziehungsweise Mandantenpfads neu schreiben. Falls Rewrite ohne `--forget`
   ausgeführt wird, SOLL es die Original-Snapshots danach ausdrücklich mit `forget` entfernen, sonst bleiben sie im
   Repository stehen. Rewrite, Entfernen der Originale sowie anschliessendes `prune` und `check` SOLLEN über den
   Ausdünn-Zugang mit dem Offline-Schlüssel erfolgen. Die Tags der Bucket-Zuwächse SOLLEN an den Ersatz-Snapshots
   erhalten bleiben. Datenbank-Dumps bleiben bis zum Ablauf ihrer Aufbewahrung in der Zweitkopie und
   altern gemäss
   Aufbewahrungsregel aus (bis zu 10 Jahresstände); der Löschbericht nennt diese Restdaten und Fristen. Die
   Verfahrensbeschreibung und der Vertrag je Kunde SOLLEN offenlegen, dass Sicherungen bis zum Fristablauf verbleiben.
   Nachweis: Dokument und manuelle Abnahme [Fabian].
5. Die Zuordnung von Kunde zu Mandanten SOLL unabhängig vom Domainnamen, Dateinamen und Benutzereingaben aus der
   geprüften Konfiguration beziehungsweise dem verifizierten Token stammen. Nachweis: Infra-Test (Konfigurations- und
   Mandantentrennungstest).

## Requirement 4: Trennung und Ressourcen auf einer gemeinsamen VPS

**User Story:** Als Kunde möchte ich, dass Daten und Betriebszugänge meines Mandanten von anderen Kunden getrennt
bleiben, auch wenn sie dieselbe VPS nutzen.

### Acceptance Criteria

1. Das Archiv SOLL Datenbank-Schemas, Object-Storage-Buckets, Identitäten und Rollen sowie Betriebsprotokolle je Kunde
   beziehungsweise Mandant getrennt zuordnen und Zugriffe nach dem Minimalprinzip beschränken. Sicherung,
   Wiederherstellungsdaten und Sicherungsschlüssel gelten je VPS gemeinsam (Req 5.1), bleiben aber je Mandant
   (Schema, Bucket-Präfix) nachvollziehbar. Nachweis: automatisierter Isolationstest mit zwei Kunden sowie Dokument
   (Datenfluss- und Rechteübersicht).
2. WENN ein Benutzer, Token, Mandantenclaim oder Schlüssel eines Kunden verwendet wird, DANN SOLL
   kein Weg den Zugriff auf Daten oder Verwaltung eines anderen Kunden ermöglichen. Der Mandant SOLL weiterhin nur
   aus einem verifizierten Token oder einer konfigurierten Maschinenidentität bestimmt werden. Nachweis:
   automatisierter Isolationstest für API, Datenbank, Object Storage und Keycloak.
3. Das Archiv SOLL je VPS eine versionierte Obergrenze für die Zahl der Kunden und ein Gesamtbudget prüfen
   (Zulassungskontrolle); eine neue Zuordnung, welche Obergrenze oder Hostbudget überschreitet, SOLL vor dem Deploy
   abgelehnt werden. Eine harte Ressourcenquote je Kunde in der gemeinsamen JVM und Datenbank wird nicht versprochen;
   bei Bedarf erhält ein Kunde eine eigene VPS (entschieden 03.12.2026). Grössenordnung: Das Archiv belegt heute rund
   2 GiB auf einer VPS mit 2 vCPU und 4 GB für einen Mandanten; die Obergrenze folgt aus der Messung in Aufgabe 10.8.
   Nachweis: Infra-Test (Budgetgrenzen) und Dokument (gemessene Kapazitätsplanung).
4. Eine Kundenkonfiguration SOLL keine stärkere Isolation behaupten, als Datenbank, Keycloak, Object Storage,
   Sicherungsziel und Restore-Probe tatsächlich durchsetzen. Geteilte Kontroll- oder Speicherkomponenten und deren
   Auswirkung auf andere Kunden SOLLEN explizit dokumentiert sein. Nachweis: Dokument (Bedrohungsmodell und
   Isolationstest).
5. Das Archiv SOLL den Object Storage je VPS in einem gemeinsamen Public-Cloud-Projekt führen, mit eigenem
   OpenStack-Benutzer und eigenen S3-Zugangsdaten je Kunde (entschieden 03.12.2026), aber nur, wenn Spike 10.13 mit
   Wegwerf-Buckets beide Richtungen (A→B und B→A) prüft und belegt, dass ein Benutzer die Buckets des anderen weder
   lesen noch beschreiben, eine GOVERNANCE-Sperre des anderen mit dem Bypass-Header verkürzen oder löschen, dessen
   Bucket-Policy ändern oder eine Bucket-Anlage auslösen kann, die dessen zugeordneten Bucket beeinträchtigt. Ein
   unklarer oder nicht belegbarer Befund gilt als negativ; dann gilt der Rückfall «Projekt je Kunde». Hinweis, kein
   Beweis: Der Probe-Benutzer erhielt am 03.12.2026 auf den Stufe-A-Bucket 403 (`head-bucket`). Nachweis: Spike-Bericht
   (manuell [Fabian][Infra]).
6. Das Archiv SOLL einen gemeinsamen Keycloak-Realm wie in Spec 03, Requirement 8.3 verwenden (entschieden
   03.12.2026; Trennung über Mandanten-Claim und Gruppen). Das Risiko, dass ein Rollen- oder Gruppenfehler
   kundenübergreifend wirkt, SOLL im Bedrohungsmodell stehen; Gegenmassnahme sind Tests je Mandant und die
   Isolationstests nach Spec 03, Aufgabe 12.3. Nachweis: Dokument und automatisierter Isolationstest mit zwei Kunden.

## Requirement 5: Wählbares Sicherungsziel

**User Story:** Als Betreiber möchte ich das Ziel der verschlüsselten Zweitkopie je VPS wählen
können, damit der Sicherungsweg zu Vertrag und Betrieb passt.

### Acceptance Criteria

1. WENN eine gültige VPS-Konfiguration ein Sicherungsziel auswählt, DANN SOLL der Sicherungsworkflow je VPS einen
   Export, einen age-Sicherungsschlüssel und ein restic-Repository für alle Kunden dieser VPS verwenden und
   unzulässige oder nicht unterstützte Kombinationen vor dem Export ablehnen. Zulässige Zielarten sind Hostpoint (restic
   über SSH, append-only, eigenes Konto je VPS, nicht im Webhosting der Urinet), cloudscale.ch Object Storage mit
   Object Lock und ein vom Kunden bereitgestellter Speicher nur mit nachgewiesenem append-only oder Object Lock; der
   Speicherort muss in der Schweiz liegen (entschieden 03.12.2026). Nachweis: Infra-Test
   (Zielauswahl und Ablehnung) sowie Dokument.
2. Jedes Sicherungsartefakt SOLL auf der Archiv-VPS, bevor es die VPS verlässt, nach dem freigegebenen
   Sicherungsverfahren (ADR-008, Punkt 2) asymmetrisch verschlüsselt werden; die VPS hält nur den öffentlichen
   Schlüssel. Der Sicherungsworkflow und jeder Zieladapter SOLLEN ausschliesslich Chiffrat erhalten. Nachweis:
   Infra-Test (Chiffrat-Gate) und manuelle Prüfung [Fabian].
3. Der private age-Sicherungsschlüssel SOLL ausserhalb der VPS und des Workflows offline verwahrt werden. Sein
   öffentlicher Empfänger DARF in der VPS- und Kundenkonfiguration stehen. Der Probe-Schlüssel SOLL davon getrennt sein und
   ausschliesslich auf der zugeordneten Archiv-VPS liegen. Nachweis: Dokument (Schlüssel-Inventar) und manuelle
   Prüfung [Fabian].
4. Das Sicherungsziel SOLL append-only-Zugang oder Object Lock zwingend bieten; der Workflow SOLL diese Eigenschaft
   nutzen und automatisiert prüfen und ein Ziel ohne diesen Schutz vor dem Export ablehnen (keine Ausnahme ohne
   neuen Entscheid von Fabian). Nachweis: Infra-Test
   (Zieladapter-Vertrag) und Dokument.
5. Der tägliche Sicherungszugang SOLL durch einen Forced Command auf die nötige Sicherungsoperation beschränkt sein;
   Ausdünnen oder Löschen von Sicherungsständen SOLL einen gesonderten Freigabeweg und einen getrennten Schlüssel
   verlangen. Nachweis: Infra-Test (Forced-Command-Prüfungen) und manuelle Prüfung [Fabian].
6. Das Archiv SOLL die Wiederherstellung eines einzelnen Kunden aus dem gemeinsamen Lauf beschreiben und testen
   (Schema des Mandanten, Bucket beziehungsweise Bucket-Präfix, Mandanteneinträge im Realm-Export), ohne Daten
   anderer Kunden herauszugeben. Nachweis: Infra-Test mit zwei Kunden und Dokument (Runbook).

## Requirement 6: Restore-Probe je VPS für alle Mandanten

**User Story:** Als Betreiber möchte ich die Wiederherstellbarkeit aller Mandanten einer VPS je Mandant nachweisen, damit ein
Sicherungsfehler nicht erst im Notfall auffällt.

### Acceptance Criteria

1. WENN eine Restore-Probe einer VPS startet, DANN SOLL sie ausschliesslich die verifizierte Sicherung dieser VPS,
   deren Probe-Schlüssel und den Probe-Bucket verwenden und alle Mandanten der VPS wiederherstellen. Nachweis: automatisierter Restore-Test mit mindestens zwei Kunden.
2. Der private Probe-Schlüssel SOLL root-lesbar auf der zugeordneten VPS bleiben und nur dem eng begrenzten
   Einmal-Dienst für die Probe zugänglich sein. Der restic-Schlüssel und der private age-Sicherungsschlüssel SOLLEN
   nie auf der VPS liegen. Nachweis: Infra-Test (Compose- und Secret-Prüfung) sowie Dokument.
3. Die Restore-Probe SOLL ihre Netzausgänge auf die ausdrücklich benötigten Ziele begrenzen und SOLL weder
   Produktivressourcen noch Schlüssel anderer VPS erhalten oder verändern. Nachweis: Infra-Test (Egress- und
   Secret-Prüfung) sowie manuelle Prüfung [Fabian].
4. WENN ein Artefakt fehlt, ein Hash abweicht oder ein Prüfschritt fehlschlägt, DANN SOLL die Probe fehlschlagen,
   den Lauf als rot markieren und darf keinen erfolgreichen Restore-Nachweis erzeugen. Nachweis: Infra-Test
   (Fehlerfälle) und Dokument.
5. Die Restore-Probe SOLL für jeden Mandanten getrennt mit Prüfsummen, Objektbestand, Sperren, Anmeldung und
   Archiv-Prüflauf enden und das Ergebnis je Mandant ausweisen; ein roter Mandant macht den Lauf der VPS rot.
   Nachweis: automatisierter Restore-Test mit mindestens zwei Kunden.

## Requirement 7: Überwachung und Alarme ohne Heimserver

**User Story:** Als Betreiber und Kunde möchte ich Ausfälle und fehlgeschlagene Sicherungen ohne Heimserver erkennen,
damit der Betrieb auch bei Ausfall oder Trennung des Heimnetzes überwacht bleibt.

### Acceptance Criteria

1. Eine neue Archiv-VPS SOLL externe Erreichbarkeit, App-Health, Sicherung, Restore-Probe, Ressourcenbudget und
   Update-Ergebnis ohne Tailnet oder Heimserver überwachen lassen. Nachweis: Dokument (Überwachungsplan) und
   manuelle Prüfung [Fabian].
2. WENN ein konfigurierter Alarm ausgelöst wird, DANN SOLL das Alarmsignal über einen vom Kunden oder Betreiber
   konfigurierten, von der VPS unabhängigen Meldeweg zugestellt werden: per Mail an den Betreiber und über einen
   externen Dead-man-Check je VPS. Der Kunde erhält nur Statusmeldungen ohne Inhalte (entschieden 03.12.2026).
   Der Zustellstatus SOLL nachvollziehbar festgehalten werden. Nachweis: manuelle Prüfung [Fabian]
   (End-to-End-Alarmtest).
3. Alarm- und Monitoringdaten SOLLEN nur notwendige Statuswerte, IDs und Zähler enthalten, nie Dokumentinhalte,
   Zugangsdaten oder unnötige Personendaten. Nachweis: Infra-Test (Log- und Nutzlastprüfung) und Dokument.
4. Die bestehende Urinet-VPS SOLL bis zu einem ausdrücklichen, separaten Entscheid ihr bestehendes Monitoring und
   ihre bestehende Verbindung zum Heimserver behalten; neue Archiv-VPS SOLLEN nicht von diesem Relais abhängen.
   Nachweis: Dokument und manuelle Prüfung [Fabian].

## Requirement 8: Scan-Eingang ohne Relais

**User Story:** Als Kunde möchte ich Scans direkt und sicher an meine Archiv-VPS senden, ohne dass ein Heimserver als
Relais laufen muss.

### Acceptance Criteria

1. Ein neuer Scan-Eingang SOLL ohne Tailnet und ohne Heimserver-Relais erreichbar sein. WENN ein Kunde SFTP nutzt,
   DANN SOLL der Eingang einen eigenen, nur für diesen Kunden gültigen Zugang erzwingen und die Kunden-IP-Allowlist
   je Konto im SFTP-Dienst prüfen; dafür SOLL die Quelladresse des Clients im Dienst ankommen (direkt veröffentlichter
   Port oder PROXY-Protokoll, entschieden 03.12.2026). Die äussere Firewall ist nur die Vereinigungsmenge. Nachweis: Infra-Test (Konten- und Allowlist-Isolation) sowie manuelle Prüfung [Fabian].
2. Der SFTP-Dienst SOLL nur Dateiübertragung erlauben, keine Shell, Befehle, Weiterleitungen oder Zugriffe ausserhalb
   des konfigurierten Eingangs zulassen und gehärtet nach Compose-Policy betrieben werden. Nachweis: Infra-Test
   (SFTP-Berechtigungen) und Dokument.
3. FALLS der Scan-Eingang oder seine Kunden-IP-Allowlist nicht sicher eingerichtet ist, DANN SOLL der produktive
   Scan-Zugang geschlossen bleiben und der Workflow den fehlenden Schritt melden; das gilt auch, bis die Allowlist je
   Konto getestet ist. Nachweis: Infra-Test
   (Konfigurationsprüfung) und manuelle Prüfung [Fabian].
4. Die bestehende Urinet-VPS DARF ihr Scan-Relais nach dem bestehenden Verfahren weiterverwenden; diese Spec
   verlangt keine Änderung an diesem Zugang. Nachweis: Dokument.

## Requirement 9: Updates und Rollback auf allen Archiv-VPS

**User Story:** Als Betreiber möchte ich alle Archiv-VPS auf einen freigegebenen Stand bringen, damit Sicherheits-
und Softwareupdates nachvollziehbar und einheitlich ausgerollt werden.

### Acceptance Criteria

1. WENN ein freigegebener Release bereitgestellt wird, DANN SOLL der Fleet-Workflow alle konfigurierten neuen
   Archiv-VPS aus demselben geprüften Artefakt und derselben Konfigurationsversion aktualisieren und je Ziel Health,
   Version und Ergebnis gesondert ausweisen. Nachweis: Infra-Test (Workflowvertrag) und Dokument (Testlauf).
2. WENN ein einzelnes Ziel vor oder nach dem Deploy fehlschlägt, DANN SOLL der Workflow dieses Ziel als fehlgeschlagen
   markieren, den Vorgängerstand nach dem unterstützten Rollback-Verfahren wiederherstellen und andere Ziele nicht
   fälschlich als erfolgreich melden. Datenbankmigrationen SOLLEN rückwärtskompatibel bleiben; der Rollback DARF
   keine automatische Datenbank-Rücknahme behaupten. Nachweis: Infra-Test (Fehler- und Rollbacktests) sowie Dokument.
3. Ein Deploy SOLL nur über den freigegebenen Workflow mit SSH-Zugängen unter Forced Command erfolgen. Ein
   Deployment-Schlüssel DARF weder eine allgemeine Shell noch Zugriff auf andere VPS oder Kundenressourcen
   ermöglichen. Nachweis: Infra-Test (Forced-Command- und Zielzuordnungstest).
4. Eine erneute Ausführung desselben Releases und derselben Kundenkonfiguration SOLL idempotent sein und vorhandene
   Schlüssel, Buckets, Daten oder Volumes weder ersetzen noch löschen. Nachweis: Infra-Test (zweifacher Deploy mit
   Zustandsvergleich).

## Requirement 10: Verfahrensbeschreibung und Notfallunterlagen

**User Story:** Als Kunde möchte ich wissen, wie mein Archiv betrieben, wiederhergestellt und beendet wird, damit
Verantwortlichkeiten und Nachweise geklärt sind.

### Acceptance Criteria

1. Für jeden Kunden SOLL eine versionierte Verfahrensbeschreibung mit Eingängen, Rollen, Speicherorten,
   Sicherungsziel, Restore-Probe, Monitoring, Eskalationsweg und Kündigungsablauf bestehen; Betriebswerte und
   tatsächliche Zugangsdaten SOLLEN in den Dokumenten nur als `<…>` stehen. Nachweis: Dokument.
2. Für jede VPS SOLLEN versiegelte Notfallunterlagen ausserhalb des Systems die Offline-Schlüssel der VPS
   (Sicherungsschlüssel, Ausdünn-Schlüssel), Wiederherstellungszugänge und Aufbewahrungsorte aufführen, für jeden
   Kunden zusätzlich Zuständigkeiten und Kundenzugänge; ein Kunde erhält keine Schlüssel, die Daten anderer Kunden öffnen; der private Probe-Schlüssel SOLL nicht
   in den Notfallunterlagen stehen. Nachweis: manuelle Prüfung [Fabian] (Vollständigkeits- und Wiederherstellungstest).
3. WENN Kundenunterlagen aktualisiert werden, DANN SOLL die freigegebene Fassung einer Kundenkonfiguration und
   ihrer Sicherungs- und Schlüsselzuordnung entsprechen; veraltete Fassungen SOLLEN erkennbar bleiben. Nachweis:
   Dokument (Abgleichsprotokoll).

## Entscheide und offene Punkte

Entschieden von Fabian am 03.12.2026:

- Object Storage: gemeinsames Projekt je VPS, eigener OpenStack-Benutzer und eigene S3-Zugangsdaten je Kunde, bedingt
  durch Spike 10.13; sonst Projekt je Kunde (Req 4.5).
- Keycloak: gemeinsamer Realm wie Spec 03 (Req 4.6).
- Sicherung: ein Export, ein age-Schlüssel, ein restic-Repository je VPS; Restore-Probe je VPS über alle Mandanten
  (Req 5.1, 5.6, 6.1, 6.5).
- Zweitkopie-Ziele: Hostpoint (eigenes Konto je VPS), cloudscale.ch mit Object Lock, Kundenspeicher nur mit
  nachgewiesenem append-only oder Object Lock in der Schweiz (Req 5.1, 5.4).
- Ressourcen: keine harte Quote, Obergrenze Kunden je VPS mit Zulassungskontrolle (Req 4.3).
- Kündigung bis Spec 08: nur Export, Übergabe, Deaktivierung (Req 3.3).
- Anbieter-Firewall von Hand, kein Provider-Token (Req 2.4); SFTP-Allowlist je Konto im Dienst (Req 8.1); Alarme per Mail
  plus Dead-man-Check je VPS (Req 7.2); Bootstrap in Shell, Neubewertung nach dem Pilot; keine Migration der Urinet-VPS
  vorerst.

Offen:

- `[offen: Ergebnis des Spikes 10.13 zur Benutzergrenze im Object Storage (Durchführung Fabian/Infra, nur Wegwerf-Buckets)]`
- `[offen: rechtliche Prüfung von gemeinsamer VPS, Zweitkopie fremder Kunden und Löschung bis Spec 08]`
