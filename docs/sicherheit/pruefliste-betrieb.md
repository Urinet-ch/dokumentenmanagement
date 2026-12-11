# Prüfliste Betrieb

Diese Liste ist für die Prüfung auf der VPS, im Infra-Repo und gegen Staging bestimmt. Für
jeden Punkt sind Vorgehen und erwartetes Ergebnis festgehalten. Betriebswerte, Adressen,
Schlüssel, Zugangsdaten, Mailinhalte und personenbezogene Angaben gehören weder in dieses
Repository noch in öffentliche Nachweise. Belege mit solchen Angaben bleiben geschützt
ausserhalb davon; hier nur Datum und ein knappes Ergebnis ohne Betriebswerte eintragen.

Ein Punkt gilt erst als erledigt, wenn das erwartete Ergebnis geprüft und der Nachweis
geschützt festgehalten ist. Abweichungen nicht als bestanden markieren, sondern im
Security-Review-Bericht als Befund behandeln.

## VPS und Infra-Repo

### Netze, Ports und Erreichbarkeit

- [ ] **Prüfschritt:** Die laufenden Container, Netzzuordnungen und veröffentlichten Ports auf
  der VPS mit der freigegebenen Compose-Konfiguration und den Netzwerkregeln im Infra-Repo
  vergleichen. Prüfen, dass `api` und `kc` nur am internen Archivnetz und am eigenen Netz
  von Traefik und Archiv hängen; `sftp` zusätzlich am vorgesehenen Traefik-Netz, aber nie am
  geteilten Netz anderer Apps; Datenbank, Sicherung und Restore-Probe nur an ihren
  vorgesehenen internen Netzen. Kontrollieren, dass kein Dienst einen nicht freigegebenen
  Host-Port veröffentlicht und keine fremde App an einem internen Archivnetz hängt.
- **Prüfmittel:** VPS: Docker-Ansicht der laufenden Container, Netze und Portbindungen;
  Infra-Repo: Compose- und Firewall-Konfiguration. Keine Werte oder vollständigen
  Inspektionsausgaben in dieses Repository kopieren.
- **Erwartetes Ergebnis:** Die Laufzeit entspricht Spec 01, Requirement 16.28; `api` und
  `kc` sind für andere Apps nicht an Traefik vorbei erreichbar. Nur die ausdrücklich
  freigegebenen Eingänge sind erreichbar.
- **Datum:** ____________________  **Ergebnis:** ____________________

### SFTP-Eingang von aussen

- [x] **Prüfschritt:** Von einem nicht freigegebenen externen Zugang prüfen, ob der
  SFTP-Eingang erreichbar ist. Die Prüfung auf den freigegebenen Eingang beschränken; keine
  anderen Systeme oder Ports testen.
- **Prüfmittel:** Kontrollierter Verbindungsversuch von ausserhalb der zugelassenen
  Quelladresse; Freigabeweg im Infra-Repo gegenprüfen.
- **Erwartetes Ergebnis:** Ohne Freigabe ist der SFTP-Eingang nicht erreichbar; die
  freigegebene Verbindung erfolgt ausschliesslich über den vorgesehenen Weg.
- **Datum:** von Fabian geprüft am 10.12.2026
  **Ergebnis:** SFTP von aussen nicht erreichbar.

### Container-Härtung, Ressourcen und Images

- [ ] **Prüfschritt:** Die Laufzeitkonfiguration jedes Archiv-Dienstes mit der freigegebenen
  Compose-Datei prüfen. Benutzerkennung, Linux-Capabilities, Privilegien, Schreibschutz,
  Mounts und Ressourcenbegrenzungen kontrollieren; für Images die freigegebene Quelle und
  den Digest vergleichen.
- **Prüfmittel:** Compose-Datei im Infra-Repo und schreibgeschützte Docker-Ansicht der
  laufenden Dienste; die vorhandenen Deploy-Härtungsprüfungen und das Budget-Prüfskript
  heranziehen. Keine vollständige Konfiguration oder Ressourcenwerte veröffentlichen.
- **Erwartetes Ergebnis:** Kein Dienst läuft als root; unnötige Capabilities sind entfernt,
  `no-new-privileges` und die vorgesehenen Schreib- und Ressourcenbegrenzungen gelten.
  Eingesetzte Images entsprechen den freigegebenen Digests oder dem freigegebenen Build.
- **Datum:** ____________________  **Ergebnis:** ____________________

- [ ] **Prüfschritt:** Das Ressourcenbudget gegen die freigegebene Konfiguration und die
  Überwachung nach dem letzten Deploy prüfen. Alarmregeln für einen speicherbedingten
  Container-Abbruch und eine fehlgeschlagene Health-Prüfung einer anderen App kontrollieren.
- **Prüfmittel:** Budget-Prüfskript, Mess- und Deploy-Protokoll sowie Monitoring- und
  Alarmansicht; die betriebliche Prüfung nach Deploy anhand der freigegebenen Anleitung
  nachvollziehen.
- **Erwartetes Ergebnis:** Das Budget wird eingehalten. Bei einem Speicherabbruch oder
  einer kranken anderen App wird Fabian alarmiert; bis zu seinem Entscheid wird nicht
  weiter deployt.
- **Datum:** ____________________  **Ergebnis:** ____________________

### Datenbankrollen und Secrets

- [x] **Prüfschritt:** Die Laufzeitkonfiguration von `api` und die Datenbankberechtigungen
  prüfen, ohne Secret-Werte auszulesen oder auszugeben.
- **Prüfmittel:** Secret-Zuweisungen und Mounts im Infra-Repo prüfen; in der geschützten
  VPS-Administration nur Rollenname und Berechtigungsumfang ansehen.
- **Erwartetes Ergebnis:** `api` verwendet die vorgesehene Laufzeitrolle; `archiv_db_owner`
  ist im Container `api` nicht vorhanden.
- **Datum:** von Fabian geprüft am 10.12.2026
  **Ergebnis:** Kein `archiv_db_owner` im Container `api`.

- [ ] **Prüfschritt:** Prüfen, welche Secret-Dateien an welche Dienste übergeben werden und
  ob sie ausschliesslich den Archivdiensten gehören, die sie benötigen. Dabei nur
  Dateinamen und Zuweisungen prüfen, nie Inhalte anzeigen.
- **Prüfmittel:** Compose- und Secret-Zuweisungen im Infra-Repo; geschützte Ansicht der
  Mounts auf der VPS.
- **Erwartetes Ergebnis:** Secrets liegen als Dateien unter `/run/secrets/`, sind auf die
  benötigten Archivdienste beschränkt und werden weder als Umgebungsvariablen noch mit
  anderen Apps geteilt. Produktionszugänge werden nicht mit anderen Apps geteilt; nicht
  mehr benötigte Testbenutzer, Test-API-Tokens und Test-Webseiten-Schlüssel sind entfernt.
  Ausgabe und Nachweis enthalten keine Secret-Werte.
- **Datum:** ____________________  **Ergebnis:** ____________________

- [ ] **Prüfschritt:** Für jeden Mandanten die Bucket-Policy und die Rechte des
  Anwendungsschlüssels prüfen. Sicherstellen, dass die Policy das Umgehen einer
  Governance-Sperre ausdrücklich verweigert und dass die Anwendung keinen Bypass-Header
  verwendet. Schlüsselwerte nie auslesen oder dokumentieren.
- **Prüfmittel:** Geschützte Object-Storage-Konfigurationsansicht und freigegebene
  Anwendungskonfiguration; nur Policy und Berechtigungsumfang ansehen.
- **Erwartetes Ergebnis:** Die Policy schützt vor dem Umgehen von Governance-Sperren; der
  Anwendungsschlüssel ist nur für den vorgesehenen Archivzugriff berechtigt. Es werden
  weder Schlüsselwerte noch Objektadressen in Nachweise übernommen.
- **Datum:** ____________________  **Ergebnis:** ____________________

### Restore-Probe und Probe-Schlüssel

- [ ] **Prüfschritt:** Probe-Compose, Netzzuordnungen und die eng begrenzte sudo-Regel mit
  der freigegebenen Konfiguration vergleichen. Die Verwahrung und Berechtigungen des
  privaten Probe-Schlüssels prüfen, ohne den Schlüssel zu lesen. Bei einem Probe-Lauf
  kontrollieren, dass die API während des Wartungsfensters angehalten und anschliessend
  wieder gesund ist.
- **Prüfmittel:** Probe-Compose und Infra-Konfiguration; auf der VPS Dateiberechtigungen
  und sudo-Regel nur anzeigen, nicht den Schlüsselinhalt. Probe-Protokoll und Health-Status
  prüfen.
- **Erwartetes Ergebnis:** Probe-API, Datenbank und Keycloak sind nur im internen Netz und
  haben keine Traefik-Route. Der einmalige Wiederherstellungsdienst verwendet nur sein
  vorgesehenes separates Netz und den Probe-Bucket. Der private Probe-Schlüssel ist nur
  root-lesbar, in keinem Container oder Runner und nicht Teil der Notfallunterlagen. Die
  Probe erhält keine Produktions-Secrets; die API startet nach dem Wartungsfenster wieder
  gesund.
- **Datum:** ____________________  **Ergebnis:** ____________________

## Sicherung und Notfallvorsorge

### Sicherung und Zweitkopie

- [ ] **Prüfschritt:** Den letzten vollständigen Sicherungslauf samt Gate-Ergebnis prüfen.
  Verifizieren, dass Archiv- und Keycloak-Datenbank, Realm sowie Bucket-Inhalte und
  -Zuwächse abgedeckt sind, die Prüfsummen durch ein gültiges Manifest belegt sind und die
  Verschlüsselung serverseitig erfolgt, bevor Daten den Sicherungs-Runner erreichen. Die
  tägliche Berechtigung der Zweitkopie und die getrennte Berechtigung zum Ausdünnen prüfen.
- **Prüfmittel:** Sicherungs-Workflow und geschützte Laufprotokolle; Konfiguration im
  Infra-Repo und `deploy/backup/`. Nur Laufstatus und nötige Metadaten ansehen, keine
  Chiffrate, Zugangsdaten oder Betriebswerte veröffentlichen.
- **Erwartetes Ergebnis:** Der Runner erhält nur verschlüsselte Daten. Der tägliche Zugang
  zur Zweitkopie kann nur anhängen; Ausdünnen erfolgt getrennt und nur nach dem
  freigegebenen Verfahren. Bucket-Zuwächse bleiben von der automatischen Ausdünnung
  ausgenommen.
- **Datum:** ____________________  **Ergebnis:** ____________________

### Restore-Nachweis und Alarm

- [ ] **Prüfschritt:** Status und Alter des letzten vollständigen Restore-Probelaufs,
  Prüflauf-Ergebnis sowie die Alarmierung bei fehlgeschlagenem oder überfälligem Lauf
  prüfen. Sicherstellen, dass der Test in der isolierten Probe-Umgebung mit synthetischen
  Daten erfolgt und die Sperrprüfung Teil des Nachweises ist.
- **Prüfmittel:** Probe-Protokoll, Monitoring- und Alarmansicht sowie
  `docs/wiederherstellung.md` und `docs/betrieb/restore-probe-diagnose.md`.
- **Erwartetes Ergebnis:** Der jüngste Lauf ist vollständig und grün; Abweichungen werden
  gemeldet. Die Probe prüft Datenbank und Dateien einschliesslich Objektbestand, Sperrmodus
  und Sperrfrist gegen das Inventar; die Löschprobe bleibt auf den wegwerfbaren Probe-Bucket
  beschränkt. Sie endet mit einem erfolgreichen Prüflauf. Ergebnisse und Alarme enthalten
  nur IDs und Zähler.
- **Datum:** ____________________  **Ergebnis:** ____________________

### Integrität des Restore-Index

- [ ] **Prüfschritt:** Im freigegebenen Restore-Ablauf prüfen, wie der Index für die
  Wiederherstellung aus Export und Inventar aufgebaut, geschützt und vor dem Schreiben
  verwendet wird. Die Prüfung umfasst einen vollständigen Lauf in der isolierten Probe,
  nicht eine Änderung an produktiven Sicherungsdaten.
- **Prüfmittel:** Freigegebene Restore-Implementierung, Probe-Konfiguration und
  geschütztes Probe-Protokoll; keine Indexinhalte oder Objektadressen veröffentlichen.
- **Erwartetes Ergebnis:** Der Index beruht auf den geprüften Sicherungsartefakten, ist
  während des Laufs vor unbefugter Änderung geschützt und Abweichungen werden vor dem
  Schreiben erkannt. Falls dies nicht belegt werden kann, den Punkt als Befund melden.
- **Datum:** ____________________  **Ergebnis:** ____________________

### Wiederaufbau auf neuer VPS

- [ ] **Prüfschritt:** Die Wiederherstellungsanleitung darauf prüfen, ob sie den
  Wiederaufbau auf einer neuen VPS, den Deploy ausschliesslich über den freigegebenen
  Workflow und die Wiederherstellung aus Bucket und Zweitkopie beschreibt. Den
  dokumentierten Zielzeitraum und den letzten Übungsnachweis gegen die Vorgabe prüfen.
- **Prüfmittel:** `docs/wiederherstellung.md` und geschütztes Restore- beziehungsweise
  Übungsprotokoll; keine Zugangsdaten oder Betriebswerte übernehmen.
- **Erwartetes Ergebnis:** Die Anleitung deckt den vollständigen Wiederaufbau einschliesslich
  der Sperren ab und weist den festgelegten Zielzeitraum aus. Der Nachweis enthält keine
  Betriebswerte oder echten Dokumentdaten.
- **Datum:** ____________________  **Ergebnis:** ____________________

### Notfallunterlagen

- [ ] **Prüfschritt:** Die versiegelten Notfallunterlagen ausserhalb des Systems anhand der
  freigegebenen Liste auf Vollständigkeit und Erreichbarkeit prüfen. Keine Zugangsdaten
  öffnen, kopieren oder in ein Protokoll übernehmen. Bestätigen, dass der private
  Probe-Schlüssel nicht darin liegt.
- **Prüfmittel:** Geschützte Prüfung des versiegelten Satzes gegen
  `docs/notfall/notfallunterlagen.md`; nur das Ergebnis und eine geschützte Belegreferenz
  festhalten.
- **Erwartetes Ergebnis:** Der vorgesehene Satz ist vollständig, versiegelt und erreichbar;
  Geheimnisse stehen weder im Repository noch im Prüfprotokoll. Der ersetzbare private
  Probe-Schlüssel ist ausgeschlossen.
- **Datum:** ____________________  **Ergebnis:** ____________________

## Staging

### Öffentliche Pfade und passive Baseline

- [ ] **Prüfschritt:** Die freigegebenen öffentlichen Routen gegen die Konfiguration prüfen
  und die passive ZAP-Baseline für Staging nach
  `docs/betrieb/zap-baseline-staging.md` im genehmigten Wartungsfenster ausführen.
  Keine Zugangsdaten verwenden und keinen aktiven Scan starten.
- **Prüfmittel:** Traefik-Routen und freigegebene Staging-Ansicht; Anleitung zur
  ZAP-Baseline. Berichte und Logs geschützt ausserhalb aller Repositorys ablegen.
- **Erwartetes Ergebnis:** Öffentlich erreichbar sind nur die vorgesehenen App- und
  Anmeldepfade sowie der schlanke Health-Pfad; Admin-Konsole, Detail-Health und Kennzahlen
  sind nicht öffentlich. Die Antworten tragen die freigegebenen Sicherheitsheader und
  Fehlerseiten enthalten keine internen Details. Der passive Lauf ist vollständig; Befunde werden nach dem
  Security-Review-Verfahren aufgenommen. Im Repository nur aggregierte Zähler, keine
  Zieladresse, IDs, Antworten oder Zugangsdaten festhalten.
- **Datum:** ____________________  **Ergebnis:** ____________________

## E-Mail-Eingang

### Zulassungsliste

- [ ] **Prüfschritt:** Die Zulassungsliste des E-Mail-Eingangs prüfen und für jede
  eingetragene Adresse belegen, dass ihre Domain dem eigenen Unternehmen gehört.
- **Prüfmittel:** Geschützte Konfigurationsansicht und geeigneter Nachweis der
  Domainzugehörigkeit. Adressen und Nachweise nicht in dieses Repository übernehmen.
- **Erwartetes Ergebnis:** Die Liste enthält ausschliesslich Adressen eigener Domains. Der
  Nachweis belegt die Domainzugehörigkeit, nicht die Identität einer Person oder die
  Echtheit einer einzelnen Nachricht.
- **Datum:** ____________________  **Ergebnis:** ____________________

### DMARC-Kopf vor Aktivierung

- [ ] **Prüfschritt:** Vor dem Setzen von `archiv.mail.authserv-id` eine kontrollierte
  Testmail anhand ihrer vollständigen Kopfzeilen und der Konfiguration des eigenen
  Mailservers prüfen. Keine Mailinhalte oder Kopfzeilen im Repository festhalten.
- **Prüfmittel:** Geschützte Ansicht der Testmail und Konfigurationsansicht des eigenen
  Mailservers.
- **Erwartetes Ergebnis:** Der eigene Mailserver schreibt im obersten
  `Authentication-Results`-Kopf ein eigenes DMARC-Ergebnis mit einer festen ID. Es ist
  belegt, dass die ID und das Ergebnis vom eigenen Mailserver stammen und nicht aus einem
  tiefer liegenden, mitgelieferten Kopf übernommen werden. Erst danach wird die
  `authserv-id` gesetzt.
- **Datum:** ____________________  **Ergebnis:** ____________________

### Anbieterformat und Quarantäne

- [ ] **Prüfschritt:** Das tatsächlich verwendete Format des obersten
  `Authentication-Results`-Kopfs mit dem vom Archiv unterstützten Format vergleichen.
  Kontrolliert prüfen, wie der Mail-Eingang auf einen fehlenden, fremden, mehrdeutigen oder
  nicht lesbaren Kopf reagiert.
- **Prüfmittel:** Geschützte Ansicht der Testmail, dokumentierte Parser-Konfiguration und
  kontrollierter Verarbeitungslauf mit synthetischem Inhalt.
- **Erwartetes Ergebnis:** Das Archiv wertet nur das Ergebnis des eigenen Mailservers aus.
  Kann es den Kopf nicht sicher lesen oder fehlt er, wird die Nachricht in Quarantäne
  verschoben und nicht als zugelassen verarbeitet.
- **Datum:** ____________________  **Ergebnis:** ____________________

### Herkunftsnachweis in `mail_eingang`

- [ ] **Prüfschritt:** Bei einer kontrollierten Testmail prüfen, dass der Herkunftsnachweis
  in `mail_eingang` gespeichert wird und bei einer späteren Statusänderung nicht
  überschrieben wird. Nur Vorhandensein und erlaubte Ergebnis-Kategorie prüfen, keine
  Absenderadresse oder vollständigen Kopfzeilen ausgeben.
- **Prüfmittel:** Geschützte, lesende Ansicht des Eintrags und kontrollierter Quarantäne-
  beziehungsweise Verarbeitungslauf; technische Grundlage in
  `.kiro/specs/02-abgleich-chat/design.md`.
- **Erwartetes Ergebnis:** `absender_bestaetigt`, `absender_pruefung_grund`, `authserv_id`
  und `dmarc_ergebnis` sind vorhanden und diese Prüfdaten bleiben unverändert. Logs und
  Nachweise enthalten keine Absender, Betreffzeilen oder Inhalte.
- **Datum:** ____________________  **Ergebnis:** ____________________
