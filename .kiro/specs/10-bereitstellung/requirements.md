# Requirements Document — 10 Bereitstellung per Knopfdruck

## Einleitung

Diese Spec beschreibt die Einrichtung und den Betrieb neuer Archiv-Plattformen für weitere Kunden. Eine neue VPS kann
einen oder mehrere Mandanten tragen. Die bestehende Urinet-VPS bleibt unverändert; eine Migration dorthin oder von dort
weg ist nicht Teil dieses Auftrags.

Grundlage ist der Auftrag von Fabian vom 03.12.2026 und seine an diesem Tag festgehaltenen Entscheide. Diese Spec
beschreibt ausschliesslich Zielbild und Umsetzungsvorbereitung. Es erfolgen keine Code- oder Infrastrukturänderungen;
mit der Umsetzung wird frühestens im Januar 2027 begonnen.

Die Kriterien folgen EARS auf Deutsch. Jedes Kriterium nennt seinen Nachweis; wo keine automatisierte Prüfung möglich
ist, steht «Nachweis: Dokument» oder «Nachweis: manuell [Fabian]». Werte, die nicht entschieden sind, bleiben
`[offen: …]`. Betriebs- und Kundendaten in dieser Spec stehen nur als Platzhalter `<…>`.

Die Spec baut auf Spec 01 (Mandantenkontext, Ablage, Deploy, Sicherung und Restore-Probe), Spec 03
(Mandanten-Lebenszyklus), Spec 05 (Konfiguration je Mandant), Spec 08 (Löschung nach revDSG, zurzeit nicht
freigegeben) und Spec 09 (Scan-Eingang) sowie ADR-007, ADR-008, ADR-016 und ADR-020 auf. Bei einem Widerspruch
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
- **Zweitkopie-Ziel** – gewählter Speicher für die verschlüsselte Sicherung, je nach Konfiguration pro Kunde oder pro
  VPS.
- **Forced Command** – auf einen eng festgelegten Befehl eingeschränkter SSH-Zugang, wie in ADR-008 und im
  Infrastruktur-Repository verwendet.

## Requirement 1: Versionierte Kundenkonfiguration

**User Story:** Als Betreiber möchte ich eine geprüfte Konfiguration pro Kunde pflegen, damit Bereitstellung und
Änderungen nachvollziehbar und wiederholbar sind.

### Acceptance Criteria

1. Das Archiv SOLL für jeden Kunden genau eine versionierte Konfigurationsdatei als Sollzustand verwenden, die
   mindestens Kundenkennung, zugeordnete Mandanten, Ziel-VPS-Kennung, Authentisierungsvariante, Object-Storage-
   Zuordnung, Sicherungsziel, Restore-Probe, Scan-Eingang, Ressourcenanteile und Meldewege beschreibt. Beispielwerte
   SOLLEN Platzhalter `<…>` sein. Nachweis: Dokument (Schema und Beispielkonfiguration).
2. Die Kundenkonfiguration SOLL keine Zugangsdaten, privaten Schlüssel, Tokens, Passwörter oder sonstigen Secret-Werte
   enthalten; sie DARF nur auf deren Secret-Namen oder Bereitstellungswege verweisen. Nachweis: JUnit
   (Konfigurationsprüfung) und Dokument.
3. WENN eine Kundenkonfiguration geprüft oder geändert wird, DANN SOLL der Workflow Schema, Referenzen, Pflichtfelder,
   Ressourcenobergrenzen, eindeutige Kunden- und Mandantenzuordnungen sowie unterstützte Anbieteroptionen vor jeder
   Änderung an einem Ziel prüfen und ungültige Konfigurationen ohne Nebenwirkung ablehnen. Nachweis: JUnit und
   Dokument.
4. WENN eine bestehende Konfiguration ohne fachliche Änderung erneut eingereicht wird, DANN SOLL der Workflow den
   Zustand als unverändert ausweisen und keine Ressourcen, Schlüssel, Zugänge oder Daten neu erzeugen. Nachweis:
   JUnit (Wiederholungstest).

## Requirement 2: Bereitstellen einer neuen Archiv-VPS

**User Story:** Als Betreiber möchte ich eine neue Archiv-VPS aus einer Kundenkonfiguration bereitstellen, damit neue
Kunden ohne manuelle Einzelkonfiguration starten können.

### Acceptance Criteria

1. WENN eine gültige Kundenkonfiguration und die erforderlichen menschlichen Vorbedingungen vorliegen, DANN SOLL ein
   einzelner freigegebener Workflow oder ein einzelnes Skript die Bereitstellung in dokumentierten Phasen ausführen:
   Konfiguration prüfen, Host-Grundlage einrichten, Härtung und Netzregeln anwenden, Archiv-Dienste bereitstellen,
   Kunden und Mandanten provisionieren, Sicherheitsprüfungen ausführen und Health sowie Wiederherstellbarkeit
   bestätigen. Nachweis: Dokument (Ablaufbeschreibung und Testprotokoll).
2. Der Workflow SOLL alles automatisieren, was ohne weitreichende Anbieter-API-Tokens möglich ist; er SOLL nicht
   verlangen, dass ein Mensch dieselben technischen Einstellungen auf mehreren Oberflächen wiederholt. Verbleibende
   Schritte SOLLEN in einer kurzen, nummerierten Checkliste zusammengefasst sein und insgesamt höchstens rund zehn
   manuelle Schritte umfassen. Nachweis: Dokument (gezählte Checkliste und manuelle Abnahme [Fabian]).
3. WENN ein Schritt fehlschlägt, DANN SOLL der Workflow mit Phase, Zielkennung und handlungsorientierter Meldung
   abbrechen, Teilerfolge und bereits angelegte Ressourcen ausweisen und weder eine gesunde bestehende Kundenumgebung
   ändern noch einen Erfolg melden. Geheimnisse und Dokumentinhalte SOLLEN nicht in Protokollen erscheinen.
   Nachweis: JUnit (Fehler- und Wiederholungstests) und Dokument.
4. Der Workflow SOLL keine weitreichenden Zugangstokens für VPS-, DNS-, Object-Storage- oder Sicherungsanbieter
   voraussetzen. Automatische Schritte SOLLEN über eng beschränkte Forced Commands, lokale Konfiguration oder
   einmalige, überprüfte Bereitstellungsaktionen erfolgen. Nachweis: Dokument (Rechte- und Secret-Inventar).
5. Eine neue Archiv-VPS SOLL ohne Verbindung zum Heimserver von Fabian bereitgestellt und betrieben werden können.
   Nachweis: Dokument (Netzplan und unabhängiger Funktionstest).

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
   Sperren oder nicht freigegebene Löschregeln SOLLEN einen nachweisbaren Abschluss der Löschung verhindern.
   Nachweis: JUnit (Abbruch bei offener Freigabe oder aktiver Sperre) und Dokument.
4. WENN eine Löschung zulässig und ausgeführt ist, DANN SOLL das Archiv einen prüfbaren Löschbericht über alle
   betroffenen Primär-, Ableitungs- und Sicherungsorte erzeugen; der Bericht SOLL noch vorhandene, gesperrte oder
   nur nach Ablauf einer Sicherungsfrist löschbare Daten ausdrücklich aufführen. Nachweis: Dokument und manuelle
   Abnahme [Fabian].
5. Die Zuordnung von Kunde zu Mandanten SOLL unabhängig vom Domainnamen, Dateinamen und Benutzereingaben aus der
   geprüften Konfiguration beziehungsweise dem verifizierten Token stammen. Nachweis: JUnit (Konfigurations- und
   Mandantentrennungstest).

## Requirement 4: Trennung und Ressourcen auf einer gemeinsamen VPS

**User Story:** Als Kunde möchte ich, dass Daten und Betriebszugänge meines Mandanten von anderen Kunden getrennt
bleiben, auch wenn sie dieselbe VPS nutzen.

### Acceptance Criteria

1. Das Archiv SOLL Datenbanken, Object-Storage-Buckets, Identitäten und Rollen, Sicherungen, Wiederherstellungsdaten,
   Schlüssel und Betriebsprotokolle je Kunde beziehungsweise Mandant getrennt zuordnen und Zugriffe nach dem
   Minimalprinzip beschränken. Nachweis: automatisierter Isolationstest mit zwei Kunden sowie Dokument
   (Datenfluss- und Rechteübersicht).
2. WENN ein Benutzer, Token, Mandantenclaim, Schlüssel oder Sicherungsartefakt eines Kunden verwendet wird, DANN SOLL
   kein Weg den Zugriff auf Daten oder Verwaltung eines anderen Kunden ermöglichen. Der Mandant SOLL weiterhin nur
   aus einem verifizierten Token oder einer konfigurierten Maschinenidentität bestimmt werden. Nachweis:
   automatisierter Isolationstest für API, Datenbank, Object Storage, Keycloak, Sicherung und Restore-Probe.
3. Das Archiv SOLL je Kunde einen versionierten Ressourcenanteil und je VPS ein Gesamtbudget prüfen; eine neue
   Zuordnung, welche das Hostbudget überschreitet, SOLL vor dem Deploy abgelehnt werden. Nachweis: JUnit
   (Budgetgrenzen) und Dokument (gemessene Kapazitätsplanung).
4. Eine Kundenkonfiguration SOLL keine stärkere Isolation behaupten, als Datenbank, Keycloak, Object Storage,
   Sicherungsziel und Restore-Probe tatsächlich durchsetzen. Geteilte Kontroll- oder Speicherkomponenten und deren
   Auswirkung auf andere Kunden SOLLEN explizit dokumentiert sein. Nachweis: Dokument (Bedrohungsmodell und
   Isolationstest).

## Requirement 5: Wählbares Sicherungsziel

**User Story:** Als Betreiber möchte ich das Ziel der verschlüsselten Zweitkopie pro Kunde oder pro VPS wählen
können, damit der Sicherungsweg zu Vertrag und Betrieb passt.

### Acceptance Criteria

1. WENN eine gültige Kundenkonfiguration ein Sicherungsziel auswählt, DANN SOLL der Sicherungsworkflow das
   konfigurierte Ziel pro Kunde oder pro VPS verwenden und unzulässige oder nicht unterstützte Kombinationen vor dem
   Export ablehnen. Unterstützte Zielarten SOLLEN Hostpoint (restic über SSH, append-only), cloudscale.ch Object
   Storage mit Object Lock und einen vom Kunden bereitgestellten Speicher umfassen; der Speicherort muss in der
   Schweiz liegen. Nachweis: JUnit
   (Zielauswahl und Ablehnung) sowie Dokument.
2. Jedes Sicherungsartefakt SOLL vor dem Verlassen der Schweiz nach dem freigegebenen Sicherungsverfahren
   asymmetrisch verschlüsselt werden; der Sicherungsworkflow SOLL ausschliesslich Chiffrat verarbeiten. Nachweis:
   JUnit (Chiffrat-Gate) und manuelle Prüfung [Fabian].
3. Der private age-Sicherungsschlüssel SOLL ausserhalb der VPS und des Workflows offline verwahrt werden. Sein
   öffentlicher Empfänger DARF in der Kundenkonfiguration stehen. Der Probe-Schlüssel SOLL davon getrennt sein und
   ausschliesslich auf der zugeordneten Archiv-VPS liegen. Nachweis: Dokument (Schlüssel-Inventar) und manuelle
   Prüfung [Fabian].
4. WENN das Sicherungsziel einen append-only-Zugang oder Object Lock unterstützt, DANN SOLL der Workflow diese
   Eigenschaft nutzen und automatisiert prüfen; bei einem Ziel ohne gleichwertigen Schutz SOLL das verbleibende
   Risiko vor dem produktiven Einsatz ausgewiesen und von Fabian freigegeben werden. Nachweis: JUnit
   (Zieladapter-Vertrag) und Dokument.
5. Der tägliche Sicherungszugang SOLL durch einen Forced Command auf die nötige Sicherungsoperation beschränkt sein;
   Ausdünnen oder Löschen von Sicherungsständen SOLL einen gesonderten Freigabeweg und einen getrennten Schlüssel
   verlangen. Nachweis: JUnit (Forced-Command-Prüfungen) und manuelle Prüfung [Fabian].

## Requirement 6: Restore-Probe je Kunde

**User Story:** Als Betreiber möchte ich die Wiederherstellbarkeit jedes Kunden getrennt nachweisen, damit ein
Sicherungsfehler nicht erst im Notfall auffällt.

### Acceptance Criteria

1. WENN eine Restore-Probe für einen Kunden startet, DANN SOLL sie ausschliesslich dessen verifizierte Sicherung,
   Probe-Schlüssel, Ziel-Bucket und Mandantenressourcen verwenden und mit Prüfsummen, Objektbestand, Sperren,
   Anmeldung und Archiv-Prüflauf enden. Nachweis: automatisierter Restore-Test mit mindestens zwei Kunden.
2. Der private Probe-Schlüssel SOLL root-lesbar auf der zugeordneten VPS bleiben und nur dem eng begrenzten
   Einmal-Dienst für die Probe zugänglich sein. Der restic-Schlüssel und der private age-Sicherungsschlüssel SOLLEN
   nie auf der VPS liegen. Nachweis: JUnit (Compose- und Secret-Prüfung) sowie Dokument.
3. Die Restore-Probe SOLL ihre Netzausgänge auf die ausdrücklich benötigten Ziele begrenzen und SOLL weder
   Produktivressourcen anderer Kunden verändern noch deren Schlüssel erhalten. Nachweis: JUnit (Egress- und
   Secret-Prüfung) sowie manuelle Prüfung [Fabian].
4. WENN ein Artefakt fehlt, ein Hash abweicht oder ein Prüfschritt fehlschlägt, DANN SOLL die Probe fehlschlagen,
   den Kundenlauf als rot markieren und darf keinen erfolgreichen Restore-Nachweis erzeugen. Nachweis: JUnit
   (Fehlerfälle) und Dokument.

## Requirement 7: Überwachung und Alarme ohne Heimserver

**User Story:** Als Betreiber und Kunde möchte ich Ausfälle und fehlgeschlagene Sicherungen ohne Heimserver erkennen,
damit der Betrieb auch bei Ausfall oder Trennung des Heimnetzes überwacht bleibt.

### Acceptance Criteria

1. Eine neue Archiv-VPS SOLL externe Erreichbarkeit, App-Health, Sicherung, Restore-Probe, Ressourcenbudget und
   Update-Ergebnis ohne Tailnet oder Heimserver überwachen lassen. Nachweis: Dokument (Überwachungsplan) und
   manuelle Prüfung [Fabian].
2. WENN ein konfigurierter Alarm ausgelöst wird, DANN SOLL er über einen vom Kunden oder Betreiber konfigurierten,
   von der VPS unabhängigen Mail- oder Healthchecks-Meldeweg zugestellt und der Zustellstatus nachvollziehbar
   festgehalten werden. Nachweis: manuelle Prüfung [Fabian] (End-to-End-Alarmtest).
3. Alarm- und Monitoringdaten SOLLEN nur notwendige Statuswerte, IDs und Zähler enthalten, nie Dokumentinhalte,
   Zugangsdaten oder unnötige Personendaten. Nachweis: JUnit (Log- und Nutzlastprüfung) und Dokument.
4. Die bestehende Urinet-VPS SOLL bis zu einem ausdrücklichen, separaten Entscheid ihr bestehendes Monitoring und
   ihre bestehende Verbindung zum Heimserver behalten; neue Archiv-VPS SOLLEN nicht von diesem Relais abhängen.
   Nachweis: Dokument und manuelle Prüfung [Fabian].

## Requirement 8: Scan-Eingang ohne Relais

**User Story:** Als Kunde möchte ich Scans direkt und sicher an meine Archiv-VPS senden, ohne dass ein Heimserver als
Relais laufen muss.

### Acceptance Criteria

1. Ein neuer Scan-Eingang SOLL ohne Tailnet und ohne Heimserver-Relais erreichbar sein. WENN ein Kunde SFTP nutzt,
   DANN SOLL der Eingang einen eigenen, nur für diesen Kunden gültigen Zugang und eine Kunden-IP-Allowlist
   erzwingen. Nachweis: JUnit (Konten- und Allowlist-Isolation) sowie manuelle Prüfung [Fabian].
2. Der SFTP-Dienst SOLL nur Dateiübertragung erlauben, keine Shell, Befehle, Weiterleitungen oder Zugriffe ausserhalb
   des konfigurierten Eingangs zulassen und gehärtet nach Compose-Policy betrieben werden. Nachweis: JUnit
   (SFTP-Berechtigungen) und Dokument.
3. FALLS der Scan-Eingang oder seine Kunden-IP-Allowlist nicht sicher eingerichtet ist, DANN SOLL der produktive
   Scan-Zugang geschlossen bleiben und der Workflow den fehlenden Schritt melden. Nachweis: JUnit
   (Konfigurationsprüfung) und manuelle Prüfung [Fabian].
4. Die bestehende Urinet-VPS DARF ihr Scan-Relais nach dem bestehenden Verfahren weiterverwenden; diese Spec
   verlangt keine Änderung an diesem Zugang. Nachweis: Dokument.

## Requirement 9: Updates und Rollback auf allen Archiv-VPS

**User Story:** Als Betreiber möchte ich alle Archiv-VPS auf einen freigegebenen Stand bringen, damit Sicherheits-
und Softwareupdates nachvollziehbar und einheitlich ausgerollt werden.

### Acceptance Criteria

1. WENN ein freigegebener Release bereitgestellt wird, DANN SOLL der Fleet-Workflow alle konfigurierten neuen
   Archiv-VPS aus demselben geprüften Artefakt und derselben Konfigurationsversion aktualisieren und je Ziel Health,
   Version und Ergebnis gesondert ausweisen. Nachweis: JUnit (Workflowvertrag) und Dokument (Testlauf).
2. WENN ein einzelnes Ziel vor oder nach dem Deploy fehlschlägt, DANN SOLL der Workflow dieses Ziel als fehlgeschlagen
   markieren, den Vorgängerstand nach dem unterstützten Rollback-Verfahren wiederherstellen und andere Ziele nicht
   fälschlich als erfolgreich melden. Datenbankmigrationen SOLLEN rückwärtskompatibel bleiben; der Rollback DARF
   keine automatische Datenbank-Rücknahme behaupten. Nachweis: JUnit (Fehler- und Rollbacktests) sowie Dokument.
3. Ein Deploy SOLL nur über den freigegebenen Workflow mit SSH-Zugängen unter Forced Command erfolgen. Ein
   Deployment-Schlüssel DARF weder eine allgemeine Shell noch Zugriff auf andere VPS oder Kundenressourcen
   ermöglichen. Nachweis: JUnit (Forced-Command- und Zielzuordnungstest).
4. Eine erneute Ausführung desselben Releases und derselben Kundenkonfiguration SOLL idempotent sein und vorhandene
   Schlüssel, Buckets, Daten oder Volumes weder ersetzen noch löschen. Nachweis: JUnit (zweifacher Deploy mit
   Zustandsvergleich).

## Requirement 10: Verfahrensbeschreibung und Notfallunterlagen

**User Story:** Als Kunde möchte ich wissen, wie mein Archiv betrieben, wiederhergestellt und beendet wird, damit
Verantwortlichkeiten und Nachweise geklärt sind.

### Acceptance Criteria

1. Für jeden Kunden SOLL eine versionierte Verfahrensbeschreibung mit Eingängen, Rollen, Speicherorten,
   Sicherungsziel, Restore-Probe, Monitoring, Eskalationsweg und Kündigungsablauf bestehen; Betriebswerte und
   tatsächliche Zugangsdaten SOLLEN in den Dokumenten nur als `<…>` stehen. Nachweis: Dokument.
2. Für jeden Kunden SOLLEN versiegelte Notfallunterlagen ausserhalb des Systems die zugehörigen Offline-Schlüssel,
   Wiederherstellungszugänge, Zuständigkeiten und Aufbewahrungsorte aufführen; der private Probe-Schlüssel SOLL nicht
   in den Notfallunterlagen stehen. Nachweis: manuelle Prüfung [Fabian] (Vollständigkeits- und Wiederherstellungstest).
3. WENN Kundenunterlagen aktualisiert werden, DANN SOLL die freigegebene Fassung einer Kundenkonfiguration und
   ihrer Sicherungs- und Schlüsselzuordnung entsprechen; veraltete Fassungen SOLLEN erkennbar bleiben. Nachweis:
   Dokument (Abgleichsprotokoll).

## Offene Entscheide

- `[offen: Object-Storage-Projekt je Kunde oder je VPS; Folgen für Reichweite eines projektweiten S3-Schlüssels und
  für die Zahl manueller Bestellschritte]`
- `[offen: Keycloak-Realm je Kunde oder gemeinsamer Realm mit Gruppen; insbesondere Rechte der
  Benutzerverwaltung, OIDC-Issuer-Zuordnung und isolierter Restore]`
- `[offen: Welcher Ressourcenanteil je Kunde wird hart durchgesetzt und wie wird verhindert, dass ein Mandant die
  gemeinsame JVM, Datenbank oder den Speicher der anderen Kunden überlastet?]`
- `[offen: Welche der unterstützten Zweitkopie-Ziele erfüllt Append-only/Object-Lock, Schweizer Datenstandort,
  Restore-Probe und Aufbewahrung je Kunde verbindlich?]`
- `[offen: Wie ist die verbindliche Datenlöschung und der Umgang mit unveränderbaren Sicherungsständen geregelt,
  bis Spec 08 freigegeben ist?]`
- `[offen: Welche Anbieter-API-Berechtigungen sind minimal genug, um Netzwerk- und Cloud-Firewall-Regeln
  bereitzustellen, oder bleiben solche Regeln ein manueller Schritt?]`
- `[offen: Wie werden SFTP-Quell-IP-Allowlists je Kundenkonto am gemeinsamen öffentlichen Eingang durchgesetzt,
  wenn mehrere Kunden dieselbe VPS und denselben Port nutzen?]`
- `[offen: Welche Alarmkanäle, Zustellnachweise und Aufbewahrungsfristen gelten je Kunde?]`
- `[offen: Bleibt die Urinet-VPS dauerhaft separat, oder wird eine spätere Migration auf eine neue Archiv-VPS
  überhaupt erwogen? Diese Spec löst das nicht aus.]`
