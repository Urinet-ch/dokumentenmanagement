# Design Document — 09 Produktivimport

## Overview
Spec 09 ergänzt den bestehenden Archiv-Dienst (Quarkus, `api` mit Rolle `api,worker` in Stufe A) um einen neuen,
kleinen Dienst und erweitert sonst nur bestehende Module:

1. **Scan-Eingang**: eigener SFTP-Dienst `sftp` (Apache MINA SSHD, ohne Shell, ohne Root), vom Worker abgeholt (Fachbereich `stapel/`).
2. **Stapelverarbeitung**: QR-Trennblätter erkennen, Leerseiten entfernen, Stapel seitengenau in Dokumente trennen, Stapel-Original aufbewahren (`stapel/`).
3. **Quellen**: Quellenregister und Quellläufe (`importe/`, neben `import_lauf`), Gmail-Import über den bestehenden IMAP-Adapter (`integration/`), Mac-Eingang als Betriebsart des Drive-Import-Werkzeugs (`tools/drive_import`), Dateinamen-Regeln als Teil der Konfiguration (Spec 05), Nachlauf in `tools/archiv_client.py`.
4. **Qualität**: fachliche Dubletten mit Hauptfassung (`dokument/`), Vollständigkeitsbericht auf dem bestehenden Lückenbericht (`vollstaendigkeit/`), optional Scanqualität.
5. **Trennblatt-Generator** in der Web-App (`stapel/`, Seite `/trennblaetter`).

Grundsatz: Das Gerät liefert nur ein mehrseitiges PDF an ein festes Ziel. Alle Logik (Trennen, Leerseiten, OCR,
PDF/A, Erkennung) liegt im Archiv, wo sie getestet und versioniert ist. Jedes Dokument aus einem Stapel geht über
denselben Erfassungsweg wie ein Upload (`DokumentErfassen.imKontextErfassen`), damit SHA-256 zuerst, Dublettenprüfung,
Sichtbarkeit (Spec 01, 2.21), KI-Vorschlag und Eingangskorb unverändert gelten.

Neue Architekturentscheide (`docs/adr/`, Freigabe per Merge dieses Spec-PR):
- ADR-016 Scan-Eingang per SFTP in eigenem, gehärtetem Dienst auf Basis Apache MINA SSHD (E6; Rückfall E-Mail-Eingang oder Mac-Netzwerkordner).
- ADR-017 Trennung per QR-Trennblatt statt Leerseiten- oder Patch-Code-Trennung.
- ADR-018 Stapel-Original als eigenes Archivobjekt, Dokumente als seitengenaue Auszüge.
- ADR-019 Fachliche Dubletten mit Hauptfassung statt Löschen.

## Platzhalter
Das Repo ist öffentlich. Betriebs- und Geschäftsangaben stehen nur als Platzhalter; die Werte führt Fabian
ausserhalb jedes Repos. Agenten setzen keine Werte ein und raten keine; wo ein Wert gebraucht wird (Seed,
Konfiguration, Secret), liefert ihn Fabian in einer Aufgabe **[Fabian]** über die App, ein GitHub-Secret oder die
Konfiguration des Deploys.

| Platzhalter | Bedeutung | Wo gebraucht |
| --- | --- | --- |
| `<scanner>` | Modell und Firmware des Netzwerkscanners | Spike 27.3, Einrichtung 28.6, README des Dienstes `sftp` (dort nur «Netzwerkscanner») |
| `<scanner-ip>` | feste Adresse des Scanners im Heimnetz | Einrichtung 28.6 (nur am Gerät) |
| `<heim-adresse>` | öffentliche Adresse oder DNS-Name des Heimanschlusses (K6) | Freigabe im Infra-Repo (28.4) |
| `<sftp-host>`, `<sftp-port>` | Hostname und Port des Scan-Eingangs von aussen | Infra-Repo, Profil am Scanner |
| `<archiv-postfach>` | Adresse des E-Mail-Eingangs (Spec 02, Requirement 1) | Rückfall E6, Umstellung 30.2 |
| `<gmail-konto>`, `<gmail-label>` | Gmail-Konto und Label des Imports (K9) | Quelle `gmail`, Aufgabe 30.3 |
| `<quelle-bank>`, `<quelle-projekt>` | weitere Quellen (Kontoauszüge, Projektdokumente als PDF, E9) | Register, Unterordner des Mac-Eingangs |
| `<buchhaltung-downloads>` | Ordner mit den Belegen aus der Buchhaltungssoftware | Quelllauf 30.3 |
| `<alias-startwerte>` | Aliasse Altbestand-Nummer → heutige Belegnummer | Aliasse (11.3), Aufgabe 30.3 |
| `<erwartete-luecken>` | Lücken, die beim ersten Bericht zu begründen sind (K11) | Aufgabe 30.6 |
| `<papierbestand>` | Umfang des Papierbestands 2026 (K8) | Planung 30.5 |

## Bestand (Kurzfassung)
Die vollständige Bestandsaufnahme mit Pfaden steht in `docs/spikes/09-bestandsaufnahme.md` (Requirement 0.1).
Für das Design massgeblich:

| Baustein | Stand | Folge für Spec 09 |
| --- | --- | --- |
| Upload mit SHA-256, Dublette als Ergebnis `DUBLETTE` (202, kein 409) | umgesetzt | Mac-Eingang wertet `status` je Datei aus, nicht einen 409 |
| Interner Erfassungsweg `DokumentErfassen.imKontextErfassen`, `korrespondenzErfassen` | umgesetzt | Stapel, Gmail nutzen ihn; kein neuer Erfassungsweg |
| `dokument.quelle` mit `SCAN, UPLOAD, GENERATOR, DRIVE, EMAIL, ABANINJA, WEBSEITE` | umgesetzt | neu nur `GMAIL` und `ORDNER` |
| Auftragsschlange `public.auftrag`, `AuftragTyp`, 3 Versuche | umgesetzt | neue Typen, gleiche Mechanik |
| PDFBox 3.0.8, ZXing 3.5.4 (Swiss QR), Angus Mail, GreenMail, Testcontainers | umgesetzt | keine neuen Bibliotheken ausser Apache MINA SSHD |
| E-Mail-Eingang D7 (`mail_eingang`, `integration_mail`, `ImapPostfach`, `MailTakt`) | umgesetzt | Gmail nutzt Adapter und Message-IDs; Rückfall E6 ohne neuen Dienst möglich |
| Datenschlüssel AES-256-GCM (`Datenschluessel`, Secret `archiv_data_key`) | umgesetzt | App-Passwort der Quelle `gmail` |
| Jahresexport, Chat-Werkzeug `vollstaendigkeit`, Lückenbericht `GET /berichte/luecken` | umgesetzt | Vollständigkeit baut darauf auf |
| Regeln `FOLGE`, `ERWARTET` (Spec 05), Seed `urinet` mit drei Regeln | umgesetzt | nur zwei Regeln `FOLGE` ergänzen |
| Drive-Import mit Trockenlauf und Token-Datei | umgesetzt | Mac-Eingang als Betriebsart; Prüfsummen-Abfrage neu |
| Token-Scopes `generator`, `import`, `webseite-lesen`, `webseite-erfassung` | umgesetzt | kein Scope `upload`; `import` wird erweitert |
| Benachrichtigung des Inhabers `InhaberBenachrichtigung` | umgesetzt | neue Anlässe Scan-Eingang |
| `belegnummer_alias`, `dokument_beziehung`, Hauptfassung, Textähnlichkeit, Quellläufe, Stapel, SFTP | fehlt | in dieser Spec |
| Compose: Dienste `api`, `db`, `kc`; kein `ports:`; Budget beider Stufen 3040 MiB und 1.7 CPU (Entscheid Fabian 12.12.2026), API 1024 MiB nach #1202 | umgesetzt | E10 (Weg nach aussen) und E11 (Budget) vor dem Dienst `sftp`; Stufe B nach Spec 01, 16.30 |
| Testmandant | fehlt | Probelauf in einem Mandanten `probe-scan` nach Spec 03, Muster Mandant anlegen |

## Architecture

```mermaid
flowchart LR
  subgraph Heimnetz
    SC["&lt;scanner&gt;<br/>Profile Stapel, Einzeln, Glas"]
    MAC["Mac<br/>drive_import eingang, archiv_client.py"]
  end
  subgraph VPS["bestehende VPS (Stufe A, nach dem Wechsel Stufe B, Variante B)"]
    TR["Traefik<br/>TCP-Eingang (E10, Infra-Repo)"]
    SFTP["sftp<br/>MINA SSHD, nur SFTP"]
    VOL[("Volume archiv_eingang")]
    API["api (api,worker)<br/>ScanEingangTakt, Stapel, Quellläufe"]
    PG[("db")]
  end
  S3[("Object Storage")]
  GM["Gmail IMAP"]
  MB["&lt;archiv-postfach&gt;<br/>E-Mail-Eingang D7"]
  SC -- SFTP --> TR --> SFTP --> VOL --> API
  SC -. Rückfall E6 .-> MB --> API
  MAC -- HTTPS, Token import --> API
  GM -- IMAP nur lesend --> API
  API --> PG
  API --> S3
```

## Components and Interfaces

### 1. Dienst `sftp` (`deploy/infomaniak/sftp/`, ADR-016)
OpenSSH scheidet aus: `ChrootDirectory` und der Benutzerwechsel brauchen Root und `CAP_SYS_CHROOT`/`CAP_SETUID`,
die Härtung verlangt aber `cap_drop: ALL`, uid ungleich 0 und verbietet `cap_add` (`DeployHaertungTest`, Compose-Policy
der VPS). Der Dienst ist darum ein kleines Java-Programm (eigenes Maven-Modul wie `tools/drive_import`, Java 25,
Image `archiv:sftp-…` nach dem Muster von `db` und `kc`) auf Basis Apache MINA SSHD:

- `SshServer` an einem Port über 1024 im Container (ohne Root), nur `SftpSubsystemFactory`; keine `ShellFactory`, keine `CommandFactory`, `RejectAllForwardingFilter`, Agent- und X11-Weiterleitung aus.
- Anmeldung nur `PublickeyAuthenticator` gegen die autorisierten Schlüssel je Benutzer aus der Secret-Datei `archiv_sftp_schluessel` (eine Zeile `scan-<mandant> <typ> <schlüssel>`); kein `PasswordAuthenticator`, kein Keyboard-Interactive. Host-Schlüssel aus `archiv_sftp_hostkey` (nur lesen, nie erzeugen).
- Wurzel je Benutzer über `VirtualFileSystemFactory` auf `/srv/eingang/scan-<mandant>`; die Unterordner `stapel`, `einzeln`, `glas` legt der Dienst beim Start an, `fehler` schreibt nur der Worker.
- Ein `SftpFileSystemAccessor` bzw. `SftpEventListener` erlaubt Verzeichnislisten, `stat`/`lstat` sowie `open` zum Schreiben neuer Dateien, `write` und `close`; `rename` ist derzeit gesperrt und darf nur freigegeben werden, falls der Spike es verlangt, dann ausschliesslich innerhalb desselben Unterordners. `remove`, `rmdir`, `mkdir`, `symlink`, `link`, `setstat` und das Lesen von Dateien werden mit `SSH_FX_PERMISSION_DENIED` abgelehnt (Requirement 1.4).
- Verfahren: Standard sind die sicheren Voreinstellungen von MINA SSHD (Ed25519/ECDSA, curve25519, AES-GCM/ChaCha20). Ausschliesslich das vom Spike benötigte `ssh-rsa` mit SHA-1 darf über die feste Positivliste im README und in der Konfiguration des Dienstes freigeschaltet werden (Requirement 1.5); andere alte oder unbekannte Namen brechen den Start ab.
- Sperre je Quelladresse und Benutzer: ausschliesslich fehlgeschlagene Schlüsselanmeldungen zählen; nach 5 Fehlschlägen in 10 Minuten wird das betroffene Paar 1 Stunde gesperrt. Verbindungen ohne Anmeldeversuch zählen nicht; dafür gelten die Grenze von höchstens 4 globalen gleichzeitigen SSH-Sitzungen (einschliesslich nicht angemeldeter Verbindungen) und die Leerlauf-Zeitgrenze von 2 Minuten. Die Sperre wird erst nach `Event.Authenticated` für das betreffende Paar zurückgesetzt. Hinter einem gemeinsamen TCP-Proxy ist die Quelladresse für alle Verbindungen gleich; die Trennung nach Benutzer verhindert, dass Fehlversuche für einen fremden Benutzernamen `scan-urinet` sperren. Fehlversuche für `scan-urinet` selbst können das Konto weiterhin sperren; der Zugang ist nur über das Tailnet freigegeben.
- **Entscheid Fabian 25.12.2026:** Erfolgreiche SFTP-Sitzungen werden zusätzlich je konfiguriertem Benutzer in einem gleitenden Stundenfenster begrenzt. Der Standard beträgt 60 Sitzungen und ist über `ARCHIV_SFTP_MAX_SITZUNGEN_PRO_STUNDE` konfigurierbar; gezählt wird erst nach erfolgreicher Anmeldung. Eine abgelehnte Sitzung erhält einen neutralen Protokollgrund; die erste Ablehnung je Benutzer und Stunde erzeugt das gedrosselte JSON-Ereignis `sitzungskontingent_alarm` und atomar eine Markierung je Benutzer und Alarmfenster auf dem gemeinsamen Eingangs-Volume, ohne eine vorhandene Markierung zu überschreiben. Die Markierung enthält nur Benutzerkennung, Zeitpunkt und Kontingent. Das Backend übernimmt sie idempotent in den bestehenden App-Alarmweg, versendet nach Commit an den bestehenden Empfänger und entfernt die Markierung nach dem dauerhaften Vormerken; ein Versandfehler lässt den vorgemerkten Alarm für die bestehende Wiederholung bestehen. Der eigene Alarmtyp lautet `SFTP-Sitzungskontingent erreicht`; Alarmtyp und Mailtext sind neutral und enthalten keine Quelladresse oder Pfadangabe. Konfigurations- und Integrationstests decken Grenze, Benutzertrennung, Zeitablauf, Alarmdrosselung und Protokollierung ab; die Backend-Tests prüfen genau einen Alarm, Wiederholung nach Versandfehler und die entfernte Markierung.
- Eine erfolglose Sitzung mit Schlüsselversuch zählt beim Schliessen höchstens einmal, auch wenn mehrere Schlüssel
  angeboten wurden; ein späterer gültiger Schlüssel derselben Sitzung kann zur Anmeldung führen. Nicht konfigurierte
  oder ungültige Benutzernamen teilen je Quelladresse einen festen Zähler samt Sperre. So ist die Zahl der Zähler je
  Adresse auf die konfigurierten Benutzer plus einen begrenzt. Abgelaufene Einträge werden bei Fehlversuchen höchstens
  einmal pro Minute gesamthaft bereinigt; die Sperrprüfung bereinigt das betroffene Paar unmittelbar. Benutzernamen
  erscheinen im Log mit höchstens 64 Zeichen.
- Uploads erscheinen erst nach erfolgreichem SFTP-Handle-Schliessen. Ein Kanal- oder Sitzungsabbruch sowie ein Schreibfehler verwirft die Teildatei; die Veröffentlichung erzeugt atomar einen neuen Endnamen ohne eine bestehende Datei zu ersetzen.
- Log als JSON auf stdout: Anmeldung (Zeit, Benutzer, Quelladresse, Ergebnis) und je Datei Zeit, Benutzer, Unterordner, Grösse, Dateiname des Geräts (Requirement 1.7, Auslegung: der Name stammt vom Profil des Scanners und trägt nach 0.3 keinen Inhalt; der Worker loggt nur die Stapel-ID).
- Compose: Dienst `sftp`, `read_only`, `tmpfs` nur klein, `cap_drop: ALL`, `no-new-privileges`, uid/gid wie `api` (gemeinsame Gruppe für das Volume), Volume `archiv_eingang` (flüchtig wie `archiv_arbeit`, ohne Eintrag für die Sicherung: was dort liegt, ist noch nicht übernommen), Netz `web-archiv`, Healthcheck über einen Port-Test im Container. Limits: `mem_limit` 96m, Heap 48m, `cpus` 0.1 (E11, entschieden von Fabian am 28.11.2026; in Compose und Budget-Tests erst mit Aufgabe 28.3).
- **V1SFTP (19.12.2026):** Der Heap beträgt neu 20 MiB; die übrigen JVM-Speicherbereiche und das Übertragungsfenster sind ebenfalls begrenzt. Container- und Gesamtbudget bleiben unverändert. Der lokale Lasttest ist im README des Dienstes beschrieben.
- Weg nach aussen (E10, entschieden von Fabian am 01.12.2026: Variante (c)); Varianten: **(a)** öffentlicher TCP-Eingang `sftp` in Traefik mit Quell-IP-Freigabe; **(b)** `ports:` im Dienst `sftp` (braucht Ausnahmen in `DeployHaertungTest`, `tools/pruefe_compose_konsistenz.py` und der Compose-Policy); **(c, ausgewählt)** Tailnet über Heimserver-Relais: die VPS veröffentlicht `SFTP_PORT` nur an `127.0.0.1`, `tailscale serve --tcp` reicht die Verbindung ins Tailnet, und ein gehärteter systemd-Relaisdienst auf dem Heimserver leitet sie an den Tailnet-DNS-Namen der VPS weiter. Die App-Compose bleibt ohne `ports:`; `ARCHIV_SFTP_ALLOWED_CIDRS=172.31.254.1/32` erlaubt ausschliesslich das Gateway des festgelegten Netzes `web-archiv`. Der Docker-Proxy ersetzt die Quelladresse; `gw_priority` legt das Gateway fest. Schlüssel-Anmeldung und die globale Sitzungsgrenze bleiben bestehen. **(d)** kein Eingang von aussen: Rückfall E6 (Scan per E-Mail an `<archiv-postfach>` oder Netzwerkordner auf dem Mac). Die VPS- und Heimserver-Änderungen richtet Fabian in den Infra-Repos ein; kein Agent greift auf Server zu oder rollt aus.
- **Quelladress-Nachweis (02.12.2026):** Der isolierte Docker-Test im VPS-Repo verwendet dessen
  Daemon-Konfiguration und Traefik-Compose, die TCP-Allowlist und einen Client in einem zweiten Netz-Namespace.
  Ein SFTP-Upload über einen lokalen TCP-Proxy an einen synthetischen OpenSSH-Server gelingt; direkte Zugriffe
  aus beiden Traefik-Netzen werden abgewiesen. Der öffentliche Rückfall wird ebenfalls mit SFTP geprüft.
  Der Proxy simuliert nur die lokale Weitergabe von Tailscale, nicht dessen Authentisierung. Das Gateway
  unterscheidet keine Tailnet-Clients; Schutz bieten Loopback-Bindung, Tailnet-Zugangsregeln, Netztrennung und
  SSH-Schlüssel. Fabian prüft die tatsächliche Tailnet-Freigabe und den gesamten Weg im Wartungsfenster.
- Deploy-Workflow: Bau des Images und Schreiben der zwei Secret-Dateien sind in `.github/workflows/infomaniak-deploy.yml` enthalten.

Einrichtung am Scanner (Aufgabe 28.6, Fabian): Client-Schlüsselpaar am Gerät erzeugen, öffentlichen Schlüssel als
GitHub-Secret für `archiv_sftp_schluessel`, Host-Schlüssel des Dienstes im Profil hinterlegen, Ziel `<sftp-host>`,
Port `<sftp-port>`, Zielordner `/stapel`, `/einzeln`, `/glas`.

#### Umsetzung (Aufgabe 27.3, 28.11.2026)
- Modul `deploy/infomaniak/sftp/` (Artefakt `scan-eingang-sftp`, Hauptklasse `ScanEingang`): Apache MINA SSHD 2.20.1,
  BouncyCastle für Ed25519 (MINA SSHD kann Ed25519 sonst nicht lesen), `slf4j-simple` nur für Warnungen von MINA auf
  stderr; stdout gehört dem JSON-Log. Konfiguration über Umgebungsvariablen `ARCHIV_SFTP_PORT`, `ARCHIV_SFTP_WURZEL`,
  `ARCHIV_SFTP_HOSTSCHLUESSEL`, `ARCHIV_SFTP_SCHLUESSEL`, `ARCHIV_SFTP_AELTERE_VERFAHREN` (nur Pfade und Schalter,
  Standardpfade der Secret-Dateien `archiv_sftp_hostkey`, `archiv_sftp_schluessel`); Port unter 1025 und uid 0 brechen
  den Start ab. Die Datei des Host-Schlüssels darf mehrere Schlüssel enthalten (z. B. Ed25519 und RSA), falls das Gerät
  kein Ed25519 kann.
- Verfahren: Standard von MINA SSHD ohne die SHA-1-Verfahren, die MINA noch anbietet (`ssh-rsa`, `hmac-sha1`,
  `hmac-sha1-etm@openssh.com`); mit BouncyCastle kommen die hybriden Verfahren `mlkem768x25519-sha256` und
  `sntrup761x25519-sha512` dazu. Als «älter» gilt jedes Verfahren mit SHA-1, MD5, CBC, `arcfour`, `ssh-dss` sowie
  `ssh-rsa`; es kommt nur über die Liste hinzu, hinten angehängt; unbekannte Namen brechen den Start ab.
- Prototyp für den Spike: In der eigenen Wurzel sind alle SFTP-Operationen erlaubt und werden als Ereignis `sftp`
  protokolliert (Operation, Pfad in der Wurzel, Ergebnis), damit der Spike die nötigen Operationen (0.3) aus dem Log
  ablesen kann. Die Einschränkung nach 1.4 baut Aufgabe 28.2 nach dem Spike-Bericht. Weitere Ereignisse: `start` (mit
  den angebotenen Verfahren), `verfahren` (ausgehandelt oder bei fehlender Einigung das Angebot des Geräts),
  `anmeldung`, `datei` (Unterordner, Dateiname, Grösse), `stopp`. Bei abgelehnten Anmeldungen steht der Benutzer nur,
  wenn das Gerät einen Schlüssel versucht hat (MINA SSHD setzt den Namen sonst erst nach erfolgreicher Anmeldung).
- Szenarien: Das Backend übersetzt die Quellen des Moduls als Testquellen (`build-helper`, wie `tools/drive_import`)
  und startet den Dienst in `features/produktivimport/scan-eingang.feature` in-process (`ScanEingangSchritte`); MINA
  SSHD dafür im Test-Scope, `sshd-common` ausdrücklich, weil die Quarkus-BOM eine ältere Version verwaltet.
  `ScanEingangVersionTest` hält `sshd.version` in beiden Maven-Projekten gleich. Die Unit-Tests des Moduls laufen in der
  CI im Job «Build»; Dependabot berücksichtigt Maven und Docker.
- Image: Basis wie die API (Temurin 25 JRE per Digest), uid 10001, Heap 48 MiB, `-XX:+UseSerialGC`. Der bereits
  dokumentierte Richtwert von rund 56 MiB nach Anmeldung und Upload gilt nicht als Nachweis für die Compose-Volume-
  Auslegung, da der Docker-Smoke-Test in Aufgabe 28.3 nicht ausführbar war. Healthcheck und Compose kommen in 28.3,
  Workflow und Weg nach aussen in 28.4.

#### Umsetzung (Aufgabe 28.3)
- `deploy/infomaniak/compose.yml` bindet das Image `archiv:sftp-current` mit `read_only`, `cap_drop: ALL`,
  `no-new-privileges`, Benutzer `10001:10001`, kleinem `/tmp`, Healthcheck und den E11-Limits 96 MiB / 0.1 CPU ein.
  `archiv_eingang` wird nur von `api` und `sftp` unter `/srv/eingang` gemeinsam verwendet und nicht gesichert.
- Angleichung an die Infra-Policy: Das externe Netz heisst `web-archiv`; es wird in 28.4 im Infra-Repo eingerichtet.
  Weil die Policy `web` und `web-archiv` zusammen verbietet, wechseln auch `api` und `kc` dorthin. `sftp` hängt
  nur an `web-archiv`, nie an `web` oder `intern`; Traefik erreicht ihn über den TCP-Router `archiv-sftp` mit Pflicht-
  Middleware `archiv-sftp-allow`. Deren Quellbereiche kommen ohne Standard aus `ARCHIV_SFTP_ALLOWED_CIDRS`.
  Ein Host-Port wird nicht veröffentlicht. Der Netzwechsel setzt die Einrichtung in 28.4 voraus.
- Das Compose-Budget beträgt für Stufe A und Stufe B mit `sftp` und Werkzeug-Dienst je 3040 MiB / 1.7 CPU (Entscheid Fabian 12.12.2026; zuvor 2400 MiB); der API-Dienst erhält 1024 MiB. Die Budgetprüfung verlangt für `sftp` genau die E11-Limits. Die Anpassung des Workflow-Budgetwerts wurde mit #1253 übernommen.
- Die erfolgreiche Dateiübernahme protokolliert die Grösse aus dem Staging vor dem atomaren Hardlink. Dadurch bleibt
  ein Upload erfolgreich, wenn der Worker den Zielnamen unmittelbar nach der Veröffentlichung übernimmt.

### 2. Scan-Eingang im Worker (`stapel/`)
- `ScanEingangTakt` (Quarkus Scheduler, nur Rolle `worker`, Muster `MailTakt` mit `skipExecutionIf=VorMigrationUeberspringen`), alle 10 s: liest je konfiguriertem Mandanten `stapel/`, `einzeln/`, `glas/`; merkt sich je Datei Grösse und Änderungszeit; nach der Stabilitätszeit → `StapelEmpfang.annehmen(mandant, profil, pfad)`.
- Zuordnung Verzeichnis → Mandant nur aus der Konfiguration des Deploys (Requirement 2.8), nie aus dem Dateinamen.
- Umsetzung 28.5: `archiv.scan.mandanten` ordnet ausdrücklich `scan-<mandant>=<mandant>` zu; abweichende
  Zuordnungen werden abgewiesen. Ohne Zuordnung ruht der Takt. Der Worker verlässt sich darauf, dass der Dienst
  aus 28.2 den Endnamen nach fehlerfreiem Schliessen atomar veröffentlicht; er prüft zusätzlich Grösse und
  Änderungszeit über die Ruhezeit. Ein noch bestehender Hardlink im Staging verhindert die Übernahme nicht;
  Dateien ausschliesslich im Staging werden nicht gelesen.
- Der Worker beansprucht jede Datei vor der Verarbeitung mit einem atomaren Verschieben nach
  `.worker/<mandant>/<profil>/<uuid>.pdf`. Beim Start und in jedem Takt nimmt er Dateien aus diesen privaten
  Profilordnern wieder auf; die Zuordnung wird ausschliesslich aus den konfigurierten Mandanten abgeleitet.
  Scheitert die Verarbeitung und ist der ursprüngliche Name inzwischen belegt, legt er den beanspruchten Scan unter
  einem eindeutigen Namen im Profilordner zurück und setzt einen `SCAN`-Alarm. Fehler im Scan bleiben im privaten
  Ordner wiederaufnehmbar. Unveränderte Fehler erhalten exponentiellen Backoff bis fünf Minuten; nach fünf Versuchen
  wird einmal ein Alarm vorgemerkt. Eine geänderte Datei setzt den Versuchszähler zurück, erfolgreiche Verarbeitung
  entfernt ihn. `STAPEL_EMPFANGEN` wird mit einer transaktionalen Sperre je Stapel nur einmal protokolliert.
- Beim Start meldet `WARN`, wenn unter der Eingangs-Wurzel `scan-*`-Verzeichnisse ohne Zuordnung liegen.
- Folge aus dem Review von 28.5: Auch fehlgeschlagene Übernahmen nach dem Beanspruchen und private Claims ohne
  Mandantenzuordnung werden mit `WARN` gemeldet, ohne Dateinamen oder Inhalte. Bei der Wiederaufnahme prüft der
  Worker nach Erwerb der Stapelsperre erneut die beobachteten Dateiattribute, bevor er den Empfang protokolliert.
  Ein partieller Ausdrucksindex auf `zugriff_protokoll` für `STAPEL_EMPFANGEN` beschleunigt die Idempotenzprüfung;
  ein `EXPLAIN`-Test belegt die Nutzbarkeit in beiden Mandanten.
- Wegen der eindeutigen Prüfsumme in `stapel` zählen auch verworfene Stapel mit gelöschtem Original als Dublette.
  Sie werden nicht erneut erfasst; der Entscheid zum Verwerfen bleibt erhalten. Nach erfolgreicher Seitenanalyse
  werden `ANALYSIERT`, die Seiten und der Auftrag `STAPEL_TRENNEN` in derselben Transaktion gespeichert.
- `StapelEmpfang.annehmen` (Port `ScanEingang` für Dateisystem, `AblagePort` für S3):
  1. SHA-256 berechnen, danach die Datei beanspruchen und `STAPEL_EMPFANGEN` idempotent ins Zugriffsprotokoll schreiben
     (tech.md Regel 3).
  2. Gibt es im Mandanten einen `stapel` mit gleicher Prüfsumme: protokollieren, Datei löschen, fertig (2.7).
  3. Grösse und PDF-Inhalt prüfen; ein ungültiger oder zu grosser Scan geht nach `fehler/` mit einem Grundprotokoll und
     `SCAN`-Alarm.
  4. Hochladen nach `eingang/stapel/<stapelId>.pdf` (ohne Sperre), Zeile in `stapel` (Status `EMPFANGEN`), beanspruchte
     Datei löschen, Auftrag `STAPEL_ANALYSE`.
- Schlägt das Festhalten in der Datenbank nach erfolgreicher Ablage fehl, bleibt die beanspruchte Datei
  wiederaufnehmbar. Beim erneuten Versuch prüft der S3-Adapter die aktuelle Version unter dem deterministischen
  Stapelschlüssel auf Grösse und SHA-256 und verwendet sie bei Übereinstimmung wieder; bei abweichendem Inhalt bricht er
  ab, statt eine weitere Version anzulegen.
- Der Takt bereinigt Dateien in `fehler/` nach der konfigurierten Aufbewahrungsfrist `archiv.scan.fehler.aufbewahrung`
  (Standard `P30D`).
- Rückfall E-Mail (2.10): `integration_mail` erhält die Spalte `scanner_absender text[]`; `MailErfassen` gibt Anhänge dieser Absender an `StapelEmpfang.annehmen` statt an den Upload-Weg. Die Grösse begrenzt weiter `archiv.mail.max-groesse`.

### 3. Stapelverarbeitung (`stapel/`)

```mermaid
stateDiagram-v2
  [*] --> EMPFANGEN
  EMPFANGEN --> ANALYSIERT: Seiten erkannt
  ANALYSIERT --> GETRENNT: Bilanz stimmt, Dokumente erzeugt
  ANALYSIERT --> ANGEHALTEN: Bilanz stimmt nicht oder Auszug zu gross
  ANGEHALTEN --> ANALYSIERT: neu analysieren (A26)
  ANGEHALTEN --> GETRENNT: als ein Dokument übernehmen (A26)
  GETRENNT --> ABGESCHLOSSEN: alle Dokumente entschieden, Original nach archiv/
  GETRENNT --> VERWORFEN: alle Dokumente verworfen, Original gelöscht
```

**`SeitenAnalyse`** (Auftrag `STAPEL_ANALYSE`, Domain ohne I/O, Adapter mit PDFBox und ZXing):
- PDF aus S3 in eine Temp-Datei, je Seite `PDFRenderer.renderImageWithDPI(i, 150, ImageType.GRAY)`, Bild nach der Seite freigeben (Requirement 2.9).
- Der Renderer bricht bei Fehlern eines PDF-Operators ab; eine nicht dekodierbare Seite wird nie als `LEER` gewertet. JBIG2 wird mit `org.apache.pdfbox:jbig2-imageio` dekodiert. Für JPX (`JPXDecode`) wird absichtlich kein zusätzlicher Codec mitgeliefert; wenn PDFBox das Bild nicht dekodieren kann, bricht die Analyse mit einem unterscheidbaren Renderfehler ab.
- PDFBox darf Quellbilder beim Rendern subsamplen. So werden A4-Farbscans mit 300 oder 600 dpi für die 150-dpi-Analyse ohne das vollständige hochauflösende Quellraster im Worker-Heap verarbeitet.
- QR: ZXing `QRCodeMultiReader` mit `TRY_HARDER` und `POSSIBLE_FORMATS=QR_CODE`, beide Binarisierer sowie normale und invertierte Polarität. Nur Inhalte mit Präfix `URINET-TRENN;` oder `URINET-ORDNER;` werden als Trenn- oder Deckblatt eingestuft; andere erkannte QR-Codes (einschliesslich Swiss QR) bleiben Inhalt (3.1). Der bestehende `ZxingQrLeser` (Swiss QR) bleibt unverändert; beide teilen nur die Bibliothek.
- Leer: Rand je 5 % abschneiden, Anteil der Pixel mit Grauwert unter 160; unter dem Schwellwert des Mandanten → `LEER`. Seiten mit einem erkannten QR-Code sind nie `LEER`.
- Ergebnis je Seite in `stapel_seite` (Typ, QR-Inhalt, Tintenanteil und Kennzeichen `knapp_leer`).
- Entscheid Fabian vom 30.11.2026: Die Leerschwelle bleibt unverändert bei 0,5 %. Als `LEER` eingestufte Seiten mit messbarem Tintenanteil grösser als 0 und unter der Schwelle erhalten `knapp_leer=true`. Sie bleiben aus dem Dokument entfernt; das Stapelprotokoll markiert sie als knapp leer. Die Anzeige im Stapelprotokoll folgt mit Aufgabe 28.10 (#813).
- Changeset 158 ergänzt `tinte_anteil_genau` mit zwölf Nachkommastellen, damit auch einzelne dunkle Pixel nicht auf null gerundet werden; `tinte_anteil` bleibt für ältere Releases bestehen. `knapp_leer` hat den Standard `false`; bestehende messbare Leerseiten werden markiert. Ein Rollback bricht ab, falls dadurch genauere Messwerte verloren gingen.

Teilumsetzung in #811: `SeitenBildAnalyse` wertet ein bereits gerastertes Graubild aus; für QR-Codes nutzt sie
`QRCodeMultiReader` mit beiden Binarisierern und beiden Polaritäten und prüft den Inhalt mit `TrennblattCode.lesen`.
Die fachliche Einstufung verwendet die übergebene Schwelle; erkannte QR-Codes bleiben auch unter der Leerschwelle Inhalt,
sofern sie kein gültiger Trenn- oder Deckblattcode sind. Der gesamte Seitenbereich wird auf QR-Codes geprüft.
Ein gültiger Trenn- oder Deckblattcode löst die Seitentrennung nur aus, wenn der Tintenanteil im ausgewerteten
Seitenbereich (ohne den bestehenden 5-%-Rand) höchstens 10 % beträgt. Oberhalb der Grenze bleibt der erkannte Code
an der Inhaltsseite erhalten und das Stapelprotokoll erhält `SEITENINHALT_MIT_CODE`. Die Meldung bleibt auch in den
Profilen `EINZELN` und `GLAS` bestehen: Der Code wird dort ebenfalls als auffälliger Seiteninhalt ausgewiesen, auch
wenn diese Profile keine Trennung an Trennblättern vornehmen. Die vorhandene Spalte `qr_inhalt` speichert den Code
auch bei `INHALT`, eine Schemakorrektur ist nicht nötig. Invertiert gescannte Trenn- und Deckblätter gelten wegen
ihres hohen Dunkelanteils als `INHALT`, auch wenn ihr Code erkannt wird; sie trennen den Stapel nicht.

Die feste Grenze wurde mit `SeitenBildAnalyseTest` gemessen: Generator-PDFs mit 60 breiten Zeichen `WM`, einer Art
aus 40 `W` sowie Deckblättern mit 60 `WM`- bzw. 60 `ẞ`-Zeichen; Rasterung direkt bei 150, 200 und 300 dpi.
Die Störungen werden einzeln und kombiniert auf das Raster angewandt: 0,005 % zufällige dunkle Pixel, 50 dunkle
Staubpunkte, ein etwa 0,8 mm breiter grauer Falzstreifen, 1° Drehung und ein schwarzer Streifen über 3 % des linken
Rands. Die Tabelle zeigt je Variante das Maximum über die drei Blätter (Prozent, auf drei Dezimalen gerundet):

| dpi | Unverändert | Rauschen | Staub | Falz | Schief | Rand | Kombiniert |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 150 | 6,575 | 6,580 | 6,577 | 6,928 | 6,783 | 6,575 | 7,137 |
| 200 | 6,492 | 6,496 | 6,493 | 6,889 | 6,664 | 6,492 | 7,058 |
| 300 | 6,402 | 6,407 | 6,404 | 6,799 | 6,529 | 6,402 | 6,927 |

Das Maximum 7,137 % liegt 28,6 % unter der Grenze; der Rundlauftest verlangt mindestens 25 % Reserve und prüft
auch Code und Seitentyp. Eine synthetische textreiche Inhaltsseite mit aufgedrucktem Code misst 19,166 % bei 150 dpi
und bleibt Inhalt. Die Messreihe belegt nur diese erzeugten Beispiele, keine Erkennungsgarantie für beliebige Scans;
insbesondere kann stärkeres Rauschen bereits das Lesen des Codes verhindern. Im Betrieb wird jede Seite bei 150 dpi
gerastert. Für den PDF-Rundlauf werden die 200- und 300-dpi-Raster zusätzlich als Scan-PDF gespeichert, wieder
geladen und bei 150 dpi ausgewertet: Die Maxima betragen 6,153 % bzw. 6,196 % unverändert und 5,919 % bzw.
6,045 % mit kombinierten Störungen. Die Grenze bleibt fest: Eine Mandanteneinstellung würde zusätzlich Katalog,
Validierung, Verwaltung und Auftragsübergabe samt Tests betreffen und ist für die belegte Reserve nicht erforderlich.
`SeitenAnalyseSpeicher` ersetzt die Ergebnisse eines Stapels transaktional im aktuellen Mandanten und verweigert
Änderungen an bereits getrennten Stapeln oder solchen mit Dokumentverweisen. `PanacheSeitenAnalyseSpeicher` setzt den
Status dabei auf `ANALYSIERT`; der SFTP-Auftragsadapter speichert danach die Zähler und reiht `STAPEL_TRENNEN` in
derselben Transaktion ein. Er akzeptiert den bereits gesetzten Status `ANALYSIERT`, damit das wiederholte Setzen des
Status den Folgeauftrag nicht verhindert.
Die Mandanteneinstellung `stapel.leerSchwelleProzent` ist als Prozentwert von 0.1 bis 3 versioniert (Standard 0.5);
`StapelEinstellungen.leerSchwelle()` liefert den Anteil für die Seitenanalyse. Die Einstellung ist in der Verwaltung
sichtbar, wirkt aber erst mit der Auftragsverdrahtung. `PdfBoxSeitenAnalyse` implementiert `SeitenAnalysePort`: Sie
rastert jede Seite bei 150 dpi in einer eigenen JVM, mit einer Frist von 30 Sekunden je Seite. Seitenanalyse und
Vorschau teilen sich einen Prozessplatz; insgesamt läuft höchstens ein solcher Prozess gleichzeitig. Zusätzlich
begrenzt `archiv.stapel.seitenanalyse.gesamtzeitgrenze` (Standard 10 Minuten)
die gesamte Analyse eines Stapels einschliesslich Wartezeit auf den Analyseplatz. Bei Ablauf wird ein laufender
Worker beendet, die Analyse mit der Meldung «Gesamtzeitgrenze der Stapelanalyse überschritten» abgebrochen und keine
Teilergebnisliste zurückgegeben; das Original bleibt unverändert. Der Adapter gibt die Meldung als wertefreie
`IOException` an den Auftrag weiter; nach dem letzten Fehlversuch erscheint «Gesamtzeitgrenze der Stapelanalyse
überschritten» im Stapelprotokoll. Die Zeitgrenze des Auftrags `STAPEL_ANALYSE` beträgt 15 Minuten und umfasst
Download plus Seitenanalyse; sie lässt fünf Minuten Reserve gegenüber dem 10-Minuten-Analyse-Limit für S3-Download
und Abschluss, verhindert aber unbegrenztes Festhängen.
Der Worker unterscheidet
Speicher-, Render- und PDF-Fehler über Exit-Codes; Diagnoseausgaben des PDF-Inhalts
werden nicht protokolliert. Der Heap ist auf 192 MiB begrenzt. Unter Linux begrenzen `prlimit` den
Adressraum auf 2 GiB und den Datenspeicher auf 576 MiB;
auf macOS begrenzen nur die JVM-Einstellungen den Heap. PDFBox verwendet dateibasierten Scratch-Speicher im
temporären Arbeitsverzeichnis neben der Stapeldatei; nach Abschluss oder kontrolliertem Abbruch wird es entfernt.
Die gemeinsamen Grenzen kommen aus `archiv.scan.max-groesse` (200 MiB), `archiv.stapel.seitenanalyse.max-seiten`
(300 Seiten), `archiv.stapel.seitenanalyse.seitenzeitgrenze` (30 Sekunden) und
`archiv.stapel.seitenanalyse.gesamtzeitgrenze` (10 Minuten). Scan-Prüfung, Seitenanalyse und Vorschau verwenden
dieselben Dateigrössen-, Seiten- und Zeitgrenzen; die Seiten- und Zeitwerte sind Betreiberkonfiguration, keine
Mandanteneinstellungen. Die übrigen Schutzgrenzen sind 16 Millionen Pixel je gerasterter Seite und 512 MiB Scratch-
Speicher. Überschreitungen brechen die Analyse ab, statt Seiten stillschweigend auszulassen. Der spätere Auftrag muss
die Stapeldatei im Volume `archiv_arbeit` bereitstellen.
Die Auftragsverdrahtung erfolgt mit 28.5.
`features/produktivimport/seitenanalyse.feature` belegt ein gedrehtes Trennblatt, einen kleinen Swiss-QR-Code unter der
Leerschwelle und die mandantenbezogene Einstellung; Domain-, Rasterungs- und Speichertests ergänzen die Szenarien.
`PdfBoxSeitenAnalyseTest` prüft zusätzlich 300/600-dpi-Farbscans, ein synthetisches JBIG2-Bild und die Gesamtfrist
über die Prozessgrenze.

**`StapelTrenner`** (reine Funktion in `stapel/domain`, vollständig unit-getestet):
```
eingabe: profil, seiten[1..n] mit typ ∈ {INHALT, LEER, TRENN(art?), ORDNER(titel)}
ausgabe: dokumente[] mit seiten[], artHinweis?, ordnerHinweis?, ohneTrennblatt; bilanz

ordner = null; aktuell = neuesDokument(art=null, ordner=null, ohneTrennblatt = (profil == STAPEL))
fuer seite in seiten:
  wenn profil != STAPEL und seite.typ in {TRENN, ORDNER}: behandle wie INHALT, vermerke im Protokoll
  sonst wenn seite.typ == TRENN:
      schliesse(aktuell); aktuell = neuesDokument(art = seite.art, ordner = ordner, ohneTrennblatt = false)
  sonst wenn seite.typ == ORDNER:
      schliesse(aktuell); ordner = seite.titel; aktuell = neuesDokument(art = null, ordner = ordner, ohneTrennblatt = false)
  sonst wenn seite.typ == LEER: zaehle leer
  sonst: aktuell.seiten += seite
schliesse(aktuell)
schliesse(d): nur übernehmen, wenn d.seiten nicht leer
bilanz: inhalt + trenn + ordner + leer == n und jedes Dokument hat >= 1 Seite
```
- Aufeinanderfolgende Trenn- oder Deckblattseiten erzeugen so kein leeres Dokument; ein Trennblatt direkt nach einem Deckblatt übernimmt den Ordner-Hinweis und setzt die Art.
- Ein Trennblatt mit Art, die im Mandanten nicht aktiv ist: Art `null`, Meldung im Protokoll (3.4).

Umsetzung 28.8: `StapelDokumentErzeuger` lädt die per Prüfsumme und Versions-ID festgehaltene Version des
Stapel-Originals in das Arbeitsverzeichnis und liest daraus die Seitenzahl. Die Seitenbilanz wird gegen diese
Originalseitenzahl geprüft, nicht gegen die Zahl der Analysezeilen; fehlt eine Analysezeile oder stimmt eine andere
Bilanz nicht, wird der Stapel mit `SEITENBILANZ_UNGUELTIG` angehalten, bevor ein Dokument erfasst wird. Je Dokument
entstehen die Originalseiten mit PDFBox `importPage`, ohne Rasterung; Auszüge über der konfigurierten Uploadgrenze
halten den Stapel vor einer Dokumenterfassung an. Erst nach Erstellung sämtlicher Auszüge werden sie über
`DokumentErfassen.imKontextErfassen` mit Quelle `SCAN`, ohne Dateinamen und mit Art-Hinweis erfasst. Der S3-Download
und die Auszugserzeugung laufen ausserhalb der Transaktion. `StapelTrennungSpeichern` erfasst die Dokumente, speichert
Seitenbereiche und -zuordnungen sowie Bilanz, `knapp_leer`-Meldungen und Status `GETRENNT` und reiht den
`STAPEL_ABSCHLUSS` in einer Transaktion ein. Deren Zeitgrenze `archiv.stapel.trennung.transaktion-zeitgrenze`
beträgt 540 Sekunden und liegt unter der
Auftrags-Zeitgrenze von 15 Minuten; Anweisungen und Sperren sind zusätzlich auf 30 bzw. 5 Sekunden begrenzt. Ein
Fehler rollt Dokumente, Upload-Objekte, Zuordnungen, Stapelstatus und Folgeauftrag gemeinsam zurück. Ein deterministisch
abgelehnter Auszug führt nach dem Rollback direkt zu `ANGEHALTEN` mit `AUSZUG_ABGELEHNT`. Der Hinweis enthält
zusätzlich `ohneTrennblatt`, damit Seiten vor dem ersten Trennblatt entsprechend Requirement 3.6 gekennzeichnet sind.

Bei der Aktion «als ein Dokument übernehmen» werden sämtliche Originalseiten einschliesslich Trenn-, Ordner- und
Leerseiten zu einem Dokument zusammengefasst; die Seitenbilanz wird weiterhin gegen die Seitenzahl des Originals
geprüft.

**`StapelDokumentErzeuger`** (Auftrag `STAPEL_TRENNEN`):
- Je Dokument neues `PDDocument`, Seiten mit `importPage` aus dem Original (verlustfrei, keine neue Rasterung); ist ein Auszug grösser als 50 MB → Stapel `ANGEHALTEN` (3.8).
- Ermittelt die Seitenzahl aus dem Original-PDF nach dem Kopieren; `StapelTrenner` vergleicht die Analyse damit. Die Originaldatei bleibt für Auszüge und Analyse unverändert.
- Erstellt alle Auszüge ausserhalb einer Transaktion. `StapelTrennungSpeichern` erfasst sie danach über `DokumentErfassen.imKontextErfassen` mit `Erfasser(scan-<mandant>, quelle SCAN)`, ohne Dateinamen (2.5), Hinweis `{profil, artVorbelegt, ordner, stapel, seiten}`; die vorbelegte Art geht wie ein Art-Vorschlag des Uploads (Feld `art`) an den Erfassungsweg, nicht in den Prompt. Spalten `stapel_id`, `stapel_von`, `stapel_bis` am Dokument.
- Erfassung, Seitenzuordnung, `GETRENNT` und das Einreihen des Abschlussauftrags geschehen in einer Transaktion (540 s, unter der Auftragsgrenze 15 min). Der Stapel und Auftrag werden erst unmittelbar vor den Schreibvorgängen gesperrt; Abbruch rollt Dokumentzeilen und `eingang/`-Objekte zurück. Fehler beim Erstellen oder Ablehnen eines Auszugs verhindern jede Erfassung; ein deterministisch abgelehnter Auszug hält den Stapel sofort mit Seite an. Nach drei wiederholbaren Fehlversuchen wird nur ein weiterhin `ANALYSIERT`er Stapel angehalten.
- Sichtbarkeit: Der Erfasser ist das technische Konto `scan-<mandant>`; unbestätigte Dokumente sehen damit nach Spec 01, 2.21 nur Rollen mit A7.

**`StapelAbschluss`** (hört auf die Statuswechsel `ARCHIVIERT` und `VERWORFEN` der Dokumente, Auftrag `STAPEL_ABSCHLUSS`):
- Alle entschieden und mindestens eines archiviert: Kopie nach `archiv/<jahr>/stapel/<stapelId>.pdf` über `AblagePort` (wie `S3Ablage.copyObject`), Prüfsummenvergleich, Sperre GOVERNANCE nur wenn ein archiviertes Dokument eine Art mit `gesetzliche_pflicht` hat, bis zum spätesten `aufbewahren_bis` dieser Dokumente; Löschen in `eingang/`, Status `ABGESCHLOSSEN`. Das Manifest nimmt das Objekt auf (`JdbcManifestDaten.eintraege()` erweitert um archivierte Stapel), der Prüflauf prüft es mit (5.6).
- Alle verworfen: Original löschen, Protokoll mit Prüfsumme, Status `VERWORFEN`.

Umsetzung (Aufgabe 28.9, 30.11.2026):
- `StapelEntscheid` (Domain, reine Funktion): offen, solange ein Dokument weder `ARCHIVIERT` noch `VERWORFEN` ist oder
  der Stapel kein Dokument hat (dann wird nichts gelöscht, weil 5.5 «alle Dokumente verworfen» verlangt); archivieren
  mit Sperre nur bei gesetzlicher Pflicht bis zum spätesten `aufbewahren_bis` dieser Dokumente (eines unbefristet: das
  Original auch); verwerfen, wenn alle verworfen sind. Unbekannte Art gilt wie beim Archivieren der Dokumente als Pflicht.
- `StapelAbschluss` (Handler `STAPEL_ABSCHLUSS`, Zeitgrenze `archiv.auftrag.zeitgrenze.STAPEL_ABSCHLUSS` 10 min) entscheidet
  nur Stapel in `GETRENNT`. Reihenfolge wie bei `ARCHIVIEREN`: Schlüssel `archiv/<jahr>/stapel/<stapelId>.pdf` vormerken
  (`stapel.archiv_schluessel`), über `AblagePort.archivierenStapel` kopieren, SHA-256 vergleichen und sperren (dieselbe
  Kopier-, Übernahme- und Sperrlogik wie `archivieren`, im S3-Adapter gemeinsam genutzt), danach Versions-ID,
  `sperre_bis`, Vorgabe (`gesetzliche_pflicht`, `aufbewahren_bis`), Status `ABGESCHLOSSEN` und `abgeschlossen` in einer
  Transaktion mit gesichertem Anspruch festhalten, erst dann `eingang/stapel/` löschen. Bei «alle verworfen» zuerst
  Status `VERWORFEN` mit Meldung samt Prüfsumme im Stapelprotokoll (`stapel.meldungen`), dann löschen. `<jahr>` ist das
  Jahr von `empfangen` in Europe/Zurich. Eine abweichende Prüfsumme oder nicht gesetzte Sperre bricht ab und wird nach
  der Auftragsregel wiederholt; nach dem letzten Versuch steht eine Meldung mit Fehler-ID im Stapelprotokoll, der Stapel
  bleibt `GETRENNT` und das Original unter `eingang/`.
- Idempotent und serialisiert: Ein Stapel in `ABGESCHLOSSEN` oder `VERWORFEN` räumt nur `eingang/stapel/` auf; ein neuer
  Versuch übernimmt eine korrekte Kopie unter `archiv/`. Läufe desselben Stapels serialisiert dieselbe
  sitzungsgebundene Sperre wie beim Archivieren der Dokumente (mit der Stapel-ID).
- Auslösung (`StapelAbschlussAusloesen`, immer in der Transaktion des Statuswechsels, ohne Entdoppeln, weil ein
  laufender Auftrag die Dokumente vor diesem Commit gelesen haben kann): `ArchivierungSpeichern.festhalten` und
  `DokumentVerwerfen` für Dokumente mit `stapel_id`; `stapelGetrennt` ist der Aufrufpunkt für 28.8 (Status `GETRENNT`)
  und 28.10 («als ein Dokument übernehmen»).
- Übernahme der Implementierung aus #827: `StapelAbschlussAusloesen` ist die konkrete `@ApplicationScoped`-Klasse mit
  `@Transactional(MANDATORY)`. Ein separates Interface und ein Noop-Adapter werden nicht verwendet; die
  `STAPEL_TRENNEN`-Transaktion ruft die Klasse nach dem Speichern von `GETRENNT` auf.
- Manifest und Prüflauf (5.6): `JdbcManifestDaten.eintraege()` nimmt Stapel in `ABGESCHLOSSEN` mit `abgeschlossen` im
  Fenster als Eintrag `{"dokument": <stapelId>, "variante": "stapel", "nr": 1, …}` auf, `fristen()` ihr
  `aufbewahren_bis`. Der Prüflauf liest sie über `DokumentPrueflaufPort.archivierte` in derselben ID-Reihenfolge wie
  Dokumente und meldet Abweichungen mit der Stapel-ID; eine vorgemerkte, noch nicht festgehaltene Kopie
  (`DokumentPrueflaufPort.inArchivierung`) gilt nicht als fremde Version.
- Überwachung (Nachbesserung Review #827): Ein Stapel in `GETRENNT`, dessen Dokumente alle entschieden sind und dessen
  letzter Entscheid länger als `archiv.ueberwachung.grenze` zurückliegt, ist ein Befund `STAPEL_ABSCHLUSS_OFFEN` der
  bestehenden Überwachung (Quelle `DOKUMENT`, Gegenstand die Stapel-ID, eine Mail je Befund an den Inhaber), analog zu
  `ARCHIVIERUNG_FEHLER` (Spec 01, Req 6.4). Die Meldung nach dem letzten Fehlversuch steht nur im Stapelprotokoll,
  solange der Stapel `GETRENNT` ist.
- Wiederherstellung (Nachbesserung Review #827): `JdbcWiederherstellungsReferenz` schreibt auch `stapel.archiv_version`
  (über `archiv_schluessel`) und `stapel.s3_version` (über `s3_schluessel`) auf die neuen Versions-IDs um; Prüflauf und
  Restore-Probe lesen die Stapel-Originale danach mit den Versionen des Ziel-Buckets.
- Nachführen der Sperre (Aufgabe 28.13): `DokumentAendern` ruft `StapelSperreNachfuehren` vor dem Speichern der
  Dokumentmetadaten in derselben Transaktion auf. Die Anwendung lädt den Stapel im Mandantenkontext mit
  `FOR UPDATE`, ersetzt die Vorgabe des betroffenen archivierten Dokuments für die Neuberechnung und berücksichtigt
  alle archivierten Dokumente und ignoriert verworfene. Der `StapelEntscheid` bestimmt wie beim Abschluss bei
  gesetzlicher Pflicht die späteste Frist der archivierten Pflicht-Dokumente, sonst die aller archivierten Dokumente;
  ein unbefristetes Dokument der jeweiligen Gruppe macht auch diese Frist unbefristet. Die bestehende Sperre und
  Aufbewahrungsvorgabe werden nie verkürzt. Bei neu entstehender Pflicht wird
  eine fehlende Sperre über `AblagePort.sperreVerlaengern` mit der Frist der Pflicht-Dokumente gesetzt; die
  Aufbewahrungsvorgabe bleibt auch dann monoton, wenn sie vorher wegen eines anderen Dokuments länger war. Die
  Verlängerung orientiert sich am tatsächlichen Sperrende, nicht an dieser Vorgabe. Ein unerwarteter Entscheid für einen
  abgeschlossenen Stapel wird bei jedem Auftreten mit Stapel-ID als `ERROR` protokolliert; die Dokumentänderung läuft
  weiter, sofern der Alarmanspruch gespeichert werden kann. Scheitert das Speichern des Alarmanspruchs, wird die Ausnahme nach aussen weitergereicht, die Dokumentänderung zurückgerollt und kein Alarm versandt.
  Schlüssel und Versions-ID stammen aus `stapel`;
  `sperre_bis` wird aus dem S3-Ergebnis in Europe/Zurich nachgeführt. Datenbankfehler und S3-Fehler laufen wie bei der
  Dokumentänderung nach aussen und verhindern das Speichern der Metadaten; eine vor einem späteren DB-Fehler bereits
  verlängerte S3-Sperre ist sicher und ein Wiederholungsversuch idempotent. Die Datenbankabfragen haben je
  `statement_timeout` von 30 Sekunden, S3-Aufrufe die konfigurierte API-Zeitgrenze.
- Alarm beim Nachführen (PR #840): `STAPEL_ENTSCHEID_UNGUELTIG` ist ein Befund mit Quelle `DOKUMENT` und Stapel-ID,
  getrennt von `STAPEL_ABSCHLUSS_OFFEN`. `JdbcStapelAlarmSpeicher` beansprucht ihn je Mandant, Stapel und Befund atomar
  unter `stapel:<stapelId>:<STATUS>` in der Tabelle `alarm` des Mandanten. Der Anspruch wird in einer eigenen
  Transaktion gespeichert und bleibt auch bei Rollback der Dokumentänderung bestehen; der Überwachungsabgleich
  verändert ihn nicht. Der laufende Anspruch liegt zehn Minuten in `anspruch_bis`; ein Versandfehler gibt ihn sofort
  frei. Bei einem Absturz wird der abgelaufene Anspruch im nächsten Überwachungstakt erneut versucht. Nach
  erfolgreichem Versand liegt der Zeitpunkt in `gemeldet`; je Schlüssel gilt ein festes, nicht einstellbares
  24-Stunden-Fenster, danach löst erst ein neues Auftreten einen Anspruch aus. Dieser leert `gemeldet`, damit der
  Überwachungstakt auch dann einen gescheiterten Versand wiederholt. Bricht der Prozess nach einer vom
  Mailserver angenommenen Mail, aber vor der erfolgreichen Rückmeldung ab, hat die Wiederholung Vorrang und eine
  doppelte Mail ist zulässig (Entscheid Fabian 31.12.2026, PR #2115). Ein fehlender Empfänger wird wie ein
  fehlgeschlagener Versand behandelt.
- Beim Abschluss wird vor `festhalten` der Stapel in derselben Transaktion zeilengesperrt und der Entscheid aus den
  aktuellen Dokumenten erneut berechnet. Weicht er vom Entscheid der S3-Kopie ab, scheitert der Auftrag wiederholbar;
  der nächste Versuch übernimmt die Kopie und führt deren Sperre nach. Die Dokumentänderung nimmt dieselbe Zeilensperre.
- Ein vorgemerkter Archivschlüssel eines endgültig gescheiterten Abschlusses gilt im Prüflauf weiter als «in
  Archivierung», bis der Stapel abgeschlossen ist; den Fall meldet die Überwachung.
- Schema: Changeset `159-stapel-abschluss` (Spalten `archiv_schluessel`, `archiv_version`, `sperre_bis`,
  `gesetzliche_pflicht`, `aufbewahren_bis`; `ABGESCHLOSSEN` nur mit Version, Zeitpunkt und Vorgabe).
- Nachweis: `stapel-abschluss.feature` (`@req-5.3` bis `@req-5.6`, `@req-5.8`) gegen MinIO mit Object Lock,
  `StapelEntscheidTest`, `StapelAbschlussTest`, `PrueflaufHandlerTest`.

**REST** (`StapelResource`, Aktionen A25, A26):

| Methode | Pfad | Zweck | Recht |
| --- | --- | --- | --- |
| GET | `/api/v1/stapel?status=` | Liste | A25 |
| GET | `/api/v1/stapel/{id}` | Protokoll mit Seiten und Dokumenten (nur IDs der für den Benutzer sichtbaren Dokumente) | A25 |
| GET | `/api/v1/stapel/{id}/seiten/{nr}/vorschau` | PNG, 72 dpi | A25 |
| POST | `/api/v1/stapel/{id}/neu-analysieren` | nur `ANGEHALTEN`, sonst 409 `STAPEL_STATUS` | A26 |
| POST | `/api/v1/stapel/{id}/als-ein-dokument` | nur `ANGEHALTEN`, sonst 409 `STAPEL_STATUS` | A26 |

Die Aktionen reihen den Auftrag `STAPEL_TRENNEN` ein und antworten mit 202. «Als ein Dokument» bewahrt alle
Originalseiten einschliesslich Trenn- und Leerseiten; damit gehen bei dieser expliziten Rückfallaktion keine Seiten
verloren. Die Neu-Analyse erstellt die Seitenanalyse im Worker neu, bevor der Stapel getrennt wird.

Umsetzung (Aufgabe 28.10):
- `PanacheStapelWebSpeicher` liest ausschliesslich im aktuellen Mandantenschema. `StapelWeb` filtert Dokumentverweise
  mit der bestehenden `Sichtbarkeit` und entfernt unzulässige Dokument-IDs auch aus den Seitenzeilen.
- Die Vorschau kopiert das Stapel-Original temporär ins Arbeitsverzeichnis und rendert die ausgewählte Seite mit
  PDFBox in einem eigenen Prozess mit 192 MiB Heap, derselben konfigurierten PDF-Grösse, Seitenzahl und Seitenfrist wie
  die Analyse. Vorschau und Seitenanalyse teilen sich einen Prozessplatz; insgesamt läuft höchstens ein solcher
  Prozess gleichzeitig. Die Vorschau begrenzt die Ausgabe auf 16 Millionen Pixel und 24 MiB PNG. Der Prozess wird
  nach Fristablauf beendet; temporäre Dateien werden nach Erfolg, Fehler oder Abbruch entfernt.
- A26-Aktionen sperren den Stapel und den Auftragstyp innerhalb der Transaktion und reihen genau einen
  `STAPEL_TRENNEN`-Auftrag mit der passenden Aktion ein. Die Seite zeigt `knapp_leer` im Protokoll und markiert die
  Aktion nur mit A26; die Eingangskorb-Abfrage nach angehaltenen Stapeln erfolgt nur mit A25.
- `DokumentDto` führt Stapel-ID und Seitenbereich mit; die Dokumentansicht zeigt den Rücksprung zum Stapel nur mit
  A25. Cucumber deckt Rollen und Mandantentrennung ab; Frontend-Tests prüfen die A25/A26-Anzeige und knapp leere
  Seiten.

### 4. Trennblatt-Generator (`stapel/`)
- `POST /api/v1/trennblaetter` (A1) mit `{"blaetter":[{"typ":"TRENN","art":null,"anzahl":10},{"typ":"TRENN","art":"QUITTUNG","anzahl":5},{"typ":"ORDNER","titel":"Versicherungen","anzahl":1}]}` → `application/pdf`; höchstens 100 Blätter je Anfrage.
- Je Blatt zwei A4-Seiten (Vorder- und Rückseite gleich): Überschrift «TRENNBLATT» bzw. «ORDNER», Art bzw. Titel in 36 pt (bei mehr als drei Zeilen 30 bzw. 24 pt), QR-Code 60 mm mittig (ZXing `QRCodeWriter`, Fehlerkorrektur M, Ruhezone 4 Module), unten «Beidseitig auf farbiges Papier drucken. Wiederverwendbar.»
- QR-Inhalte: `URINET-TRENN;v=1`, `URINET-TRENN;v=1;art=QUITTUNG`, `URINET-ORDNER;v=1;titel=Versicherungen%202026` (URL-kodiert, UTF-8).
- Schrift: eingebettete Schrift aus dem PDFBox-Artefakt (PDFBox `PDType0Font`), damit Umlaute und Guillemets sicher sind.
- Frontend: Seite `/trennblaetter` in der Gruppe «Archiv» (Gestaltung nach `docs/oberflaeche/README.md`), Auswahl Art, Anzahl, Deckblatt-Titel; Download. Anleitung unter `frontend/public/anleitung/` (Spec 07, 7.5).

Umsetzung (Aufgabe 27.5, 28.11.2026):
- Fachbereich `stapel/`: `TrennblattCode` (Domain: QR-Inhalte, Prüfung des Titels, `lesen` für die Seitenanalyse in
  28.7), `TrennblattService` (Application: höchstens 100 Blätter, Arten nur aus den aktiven Dokumentarten des eigenen
  Mandanten über `DokumentartVerwaltung`), `PdfBoxTrennblattPdf` (Adapter mit ZXing und PDFBox), `TrennblattResource`.
- Titel: NFC, Leerraum aussen entfernt, höchstens 60 Unicode-Codepunkte. URL-Kodierung mit `URLEncoder` (UTF-8), das
  Leerzeichen als `%20` statt `+`; der Code enthält so nur ASCII, und `;`, `=`, `+` und `%` im Titel bleiben eindeutig.
  Fehlt der Titel oder ist er nach dem Kürzen leer, gilt ebenfalls 400 `TRENNBLATT_UNGUELTIG`. Alle übrigen
  Formfehler (Typ, Anzahl unter 1, mehr als 100 Blätter, unbekanntes Feld, Feld des anderen Typs, Art keine aktive
  Dokumentart des Mandanten) ergeben 400 `ANFRAGE_UNGUELTIG`. Der Körper wird streng gelesen (`StrengesJson`: keine
  doppelten Schlüssel, nichts nach dem JSON-Wert) und ist vor der Ressource auf 64 KiB begrenzt
  (`ProblemFehlerRoute`, 413 `DATEI_ZU_GROSS`); 100 Deckblätter mit je 60 als JSON-Escape geschriebenen Zeichen
  brauchen rund 39 KiB.
- `TrennblattCode.lesen` ist streng und auf 768 Zeichen begrenzt: Der Inhalt muss genau dem entsprechen, was
  `inhalt()` erzeugt; nur die feste Kennung mit Version und das zugehörige kanonische Feldschema werden erkannt.
  Andere QR-Codes, unbekannte Felder und ungültige Codes bleiben normale Seiteninhalte; ungültiges UTF-8
  (z. B. `%FF`), unkodierte Trennzeichen (`=`, `+`, Leerzeichen), Hex in Kleinbuchstaben oder nicht NFC sind kein
  Trennblatt-Code.
- Schrift: Liberation Sans aus dem PDFBox-Artefakt (`org/apache/pdfbox/resources/ttf/LiberationSans-Regular.ttf`, SIL
  Open Font License), als Teilmenge eingebettet. Das Image bringt keine Schrift mit; statt eines neuen Pakets im
  Dockerfile dient die Schrift, die PDFBox ohnehin mitliefert (gleiche Wirkung wie «aus dem Image»). Damit das Blatt
  den Titel trägt (6.2), lehnt das Archiv einen Titel mit Zeichen, die die Schrift nicht enthält (z. B. Emoji,
  chinesische Schriftzeichen), ebenfalls mit 400 `TRENNBLATT_UNGUELTIG` ab (Auslegung zu 6.5, Review PR #747). Die
  Oberfläche prüft das schon bei der Eingabe mit den Unicode-Bereichen der Schrift (`schrift-abdeckung.ts`);
  `PdfBoxTrennblattPdfTest` vergleicht diese Bereiche mit der Schrift. Nur der Name einer Art kann noch Zeichen ohne
  Glyphe enthalten; sie erscheinen als «?», darunter steht der Code der Art.
- Seite: «TRENNBLATT» bzw. «ORDNER» in 22 pt, Aufschrift (Name der Art, «Ohne Art» oder Titel) in 36 pt, bei mehr als
  drei Zeilen in 30 bzw. 24 pt, beim Trennblatt mit Art darunter «Art <CODE>»; QR-Symbol 60 mm (ohne Ruhezone), Mitte
  15 mm unter der Seitenmitte, Ruhezone mindestens 4 Module weiss. Der QR-Code ist eine Vektor-Form (XObject), die alle
  Seiten eines Satzes zeichnen: 100 Blätter (200 Seiten) bleiben unter 512 KB. Der längste Titel (60 × «€», 60 × «ẞ»)
  bleibt bei 150 dpi lesbar. Erkenntnis für 28.7: Ein einzelner ZXing-`QRCodeReader` verfehlt bei 150 dpi einzelne,
  sonst einwandfreie Codes (z. B. 20 × «ж», 60 × «ẞ»); mit `QRCodeMultiReader` und zwei Binarisierern (wie
  `ZxingQrLeser`) werden alle gelesen.
- Protokoll: Das PDF wird nicht abgelegt und berührt kein Dokument, darum kein Eintrag `ERFASSEN`; `EndpunktWaechterTest`
  nimmt `POST /trennblaetter` von der Regel «A1 verlangt `ERFASSEN`» aus.
- Frontend: Menüpunkt «Trennblätter» in der Gruppe «Archiv» nach «Chat» (A1), Route mit `rechtGuard('A1')`;
  Hilfe-Abschnitt `erfassen-trennblaetter` («Trennblätter drucken») unter «Erfassen» mit A1 und Pfad `/trennblaetter`
  (Pflegeregel Spec 07, Req 7.5).
- Tests: `TrennblattCodeTest` (QR-Inhalte, URL-Kodierung von Umlauten, Guillemets und Trennzeichen, Titelgrenzen),
  `PdfBoxTrennblattPdfTest` (Rundlauf PDF → 150 dpi → ZXing, Kante, Fehlerkorrektur, Schrift eingebettet),
  `features/produktivimport/trennblaetter.feature` (`@req-6.1`, `@req-6.2`, `@req-6.3`, `@req-6.5`, A1 je Rolle),
  `trennblaetter-pwa.feature` (Browser mit Attrappe, axe, 375 und 1280 px hell und dunkel), Vitest `trennblaetter*.spec.ts`.
  Der Rundlauf mit einem Stapel (6.4) folgt mit 28.8.

### 5. Quellenregister und Quellläufe (`importe/`)
- Quellentypen: `GENERATOR`, `DRIVE`, `ORDNER`, `MAC_EINGANG`, `GMAIL_LABEL`, `CRM_CSV`, `SCAN`.
- Seed `urinet` (nur allgemeine Quellen, 10.2): `generatoren` (GENERATOR), `drive` (DRIVE), `mac-ordner` (MAC_EINGANG), `gmail` (GMAIL_LABEL, ohne Zugang), `crm-csv` (CRM_CSV, Lauf verweist auf `import_lauf`), `papier` (SCAN). Weitere Quellen (`<quelle-bank>`, `<quelle-projekt>`, `<buchhaltung-downloads>`) legt Fabian im Register an.
- Zuordnung von Uploads: Formularfeld `quelllauf` (ID) oder `quelle` (Code; der Server ordnet dem offenen Lauf zu oder legt einen Lauf `AUTOMATISCH` je Tag an). Scan-Eingang und Gmail setzen den Lauf intern. Kein eigener Header, damit `ZugangFilter` und OpenAPI unverändert bleiben.
- Zähler werden beim Erfassen serverseitig hochgezählt, fachliche Dubletten beim Entscheid. Pro Dokument wird höchstens der erste abgeschlossene Entscheid ausser `KEIN_DUPLIKAT` im zugeordneten echten Quelllauf gezählt; die Dokumentzeile serialisiert gleichzeitige Entscheide. Entscheide nach Laufabschluss zählen ebenfalls, Trockenläufe und Dokumente ohne Quelllauf nicht. Bereits entschiedene Dubletten werden nicht rückwirkend eingerechnet. Trockenlauf: Werkzeuge rechnen SHA-256 lokal, fragen die Prüfsummen-Abfrage und melden die Zähler beim Abschluss.
- `dokument.quelle`: Mac-Eingang setzt `ORDNER` (über den Quelllauf, nicht über das Token), Gmail `GMAIL`.

| Methode | Pfad | Zweck | Recht / Scope |
| --- | --- | --- | --- |
| GET | `/api/v1/quellen` | Register mit letztem Lauf | A27 |
| PATCH | `/api/v1/quellen/{code}` | Status, Bemerkung, Konfiguration (`If-Match`) | A28 |
| PUT | `/api/v1/quellen/{code}/geheimnis` | App-Passwort setzen (verschlüsselt, nie zurückgegeben) | A28 |
| POST | `/api/v1/quellen` | Quelle anlegen | A28 |
| POST | `/api/v1/quellen/{code}/laeufe` | `{art: TROCKEN|ECHT}` → Lauf; bei `GMAIL_LABEL` startet der Worker den Lauf | A28, Scope `import` |
| POST | `/api/v1/quellen/laeufe/{id}/abschliessen` | Zähler und Meldungen (Trockenlauf), Abschluss | A28, Scope `import` |
| GET | `/api/v1/quellen/{code}/laeufe` | Läufe | A27 |
| POST | `/api/v1/dokumente/pruefsummen` | `{sha256:[…]}` (höchstens 1'000) → `{vorhanden:[…]}` ohne IDs | A1, Scope `import` |

`EndpunktWaechterTest` führt die Prüfsummen-Abfrage sowie Start und Abschluss von Quellläufen als ausdrücklich
gelistete Ausnahmen für den Scope `import` (Folgeänderung Spec 01, design.md).

#### Umsetzung (Aufgabe 27.6, 28.11.2026)
- Fachbereich `importe/` mit eigenen Unterpaketen `domain/quelle`, `application/quelle` (`QuellenVerwaltung`,
  `QuellLaufZuordnung`, Port `QuellenRegister`), `adapter/out/persistence/JdbcQuellenRegister`,
  `adapter/in/rest/QuellenResource` und `PruefsummenResource`. Changeset `150-quelle` (Nummer mit Abstand, weil
  parallel weitere Changesets entstehen): Tabellen `quelle`, `quelle_lauf`, Spalte `dokument.quelle_lauf_id`,
  `dokument_quelle_ck` mit `GMAIL` und `ORDNER`, Seed der sechs allgemeinen Quellen nur für `m_urinet`.
- Höchstens ein laufender Lauf je Quelle (eindeutiger Teilindex `status = 'LAEUFT'`); der Check
  `quelle_lauf_zaehler_ck` erzwingt `gefunden = neu + dublette_pruefsumme + uebersprungen + fehler` in der Datenbank.
  Läuft ein Trocken- oder echter Lauf, gibt der Start 409 `QUELLE_LAEUFT`; ein automatischer Lauf endet beim Start
  eines echten Laufs und am Folgetag (Europe/Zurich) beim nächsten Upload.
- Upload: `quelllauf` oder `quelle` nur mit Token (Scope `import`), sonst 400; ein Trockenlauf oder beendeter Lauf
  gibt 409 `STATUS_KONFLIKT`, eine Quelle im Trockenlauf 409 `QUELLE_LAEUFT`; nichts wird angelegt. Gezählt wird im
  selben Upload: neu, Dublette nach Prüfsumme, abgelehnt als Fehler; neue Dokumente erhalten `quelle_lauf_id` und bei
  `MAC_EINGANG` und `ORDNER` die Quelle `ORDNER`, bei `GMAIL_LABEL` `GMAIL`.
- Abschluss: Beim Trockenlauf meldet das Werkzeug alle Zähler (sie müssen aufgehen, ohne fachliche Dubletten), beim
  echten Lauf zählt der Server; das Werkzeug berücksichtigt vorab als vorhanden erkannte Prüfsummen zusätzlich in
  der Abschlussmeldung des Quelllaufs. Im lokalen Schlussbericht zählen sie als «schon vorhanden», getrennt von
  übersprungenen Dateien.
- Prüfsummen-Abfrage: A1 und Scope `import`, höchstens 1'000, nur nicht verworfene Originale nicht verworfener
  Dokumente und nicht verworfene Stapel-Originale, Antwort nur `vorhanden` ohne IDs. Ein Benutzer erfährt nur von
  Dokumenten, die er sieht (dasselbe Prädikat `SichtregelSql` wie Suche und Listen, also auch `PERSONAL` und
  unbestätigte nach Spec 01, 2.21), und nur von Stapeln, die er mit A25 sehen darf. Sonst verriete die Antwort einem
  `mitarbeiter`, dass ein vertrauliches Dokument oder Stapel-Original existiert. Das Import-Token fragt ohne
  Sichtfilter; es sieht alle Stapel-Originale.
- SR-B4-06: Erfolgreiche Abfragen mit Scope `import` erzeugen vor der Antwort einen Eintrag
  `PRUEFSUMMEN_ABFRAGEN` mit Token-ID, Anzahl angefragter Listeneinträge und Anzahl unterschiedlicher Treffer.
  Prüfsummenwerte und Dokument- oder Stapel-IDs stehen nicht im Eintrag. Ein Fehler beim Protokollieren verhindert
  die Antwort; Benutzerabfragen bleiben unverändert.
- Nebenläufigkeit: Der Upload sperrt den Lauf (`for update`) bis zu seinem Commit; der Abschluss wartet darauf und
  zählt den Upload mit, ein späterer Upload erhält 409 `STATUS_KONFLIKT`. `verbuchen` zählt zudem nur, solange der
  Lauf `LAEUFT` (Nachtrag aus dem Review, Test `QuellLaufWettlaufTest`).
- Rückfall: Das Rollback von `150-quelle` gilt nur vor der ersten Nutzung und bricht sonst über eine Wache ab; was
  ein Image vor 27.6 auf dem neueren Schema bedeutet, steht in `docs/betrieb/deploy-rollback.md`. Kein Eintrag `ERFASSEN`
  (es entsteht nichts); `EndpunktWaechterTest` führt die drei Ausnahmen des Scopes in `IMPORT_AUSNAHMEN`.
- Protokoll: Änderungen am Register und Start und Abschluss von Läufen als `KONFIGURATION_AENDERN` ohne Details;
  eigene Aktionen `QUELLE_*` bräuchten eine Änderung von `zugriff_protokoll_aktion_ck`, die parallel auch andere
  Aufgaben ändern, und folgen bei Bedarf. Neue Fehlercodes `QUELLE_LAEUFT` und `QUELLE_EXISTIERT` (409); keine neuen
  Konfigurationsschlüssel. Die Lauf-Art `GMAIL_LABEL` startet noch keinen Worker (Aufgabe 29.4, Gmail-Import).
  HTTP-Anfragen übernehmen die Quelladresse wie der bestehende Interceptor.

#### Umsetzung (Aufgabe 29.1, 28.11.2026)
- Drive-Import startet vor dem Import einen Quelllauf und übergibt dessen ID mit jedem Upload. Der Trockenlauf
  benötigt ebenfalls ein Import-Token: Er berechnet SHA-256 lokal, fragt vorhandene Prüfsummen in Batches zu höchstens
  1'000 ab, lädt keine PDF-Dateien hoch und schliesst den Lauf mit den Zählern ab. Der Bericht enthält Lauf-ID und
  serverseitig bestätigte Zähler.
- **Nachtrag vom 28.12.2026 (Wiederaufnahme):** Auch ein echter Drive-Import fragt vor dem Quelllauf die lokalen
  SHA-256-Prüfsummen über denselben Endpunkt in Batches zu höchstens 1'000 ab und überspringt Dateien, die der
  Endpunkt als vorhanden meldet. Der Endpunkt zählt nur nicht verworfene Dokumente und Stapel; darum entsteht keine
  lokale «erledigt»-Datei, die eine zwischenzeitlich verworfene Datei fälschlich auslässt. Uploads, die ein
  unterbrochener Lauf bereits angenommen hat, werden beim nächsten Lauf ohne erneuten Datei-Upload erkannt. Wird eine
  Datei während der Vorprüfung geändert, wird ihre aktuelle Prüfsumme nochmals abgefragt.
- `archiv_client.py` hat einen getrennten Aufruf `--import-quelle <quellcode> [--trocken] <pdf>` und die Funktion
  `quelle_importieren`; der bestehende Generator-Aufruf samt Scope `generator` bleibt unverändert. Auch der
  Quellen-Trockenlauf fragt die Prüfsumme ab und meldet seine Zähler an den Quelllauf.
- Die Seite `/quellen` zeigt Register, Status, Konfiguration, Geheimnis-Status, Zähler und bis zu 100 Quellläufe.
  A27 darf lesen; Pflege, Geheimnis setzen und Laufstart sind in der Oberfläche auf A28 beschränkt. Änderungen
  verwenden die Quellversion als starkes `If-Match`; Geheimnisse werden nie angezeigt. Ein echter Lauf verlangt eine
  Bestätigung. Hilfe-Katalog und Anleitung sind ergänzt.
- Nachweise: `DriveImportTest`, `test_archiv_client.py`, `rechte.spec.ts`, `quellen.spec.ts` (A27/A28 und axe),
  `quellen-pwa.feature` (A27/A28, vier Ansichten mit axe und ohne Überlauf) sowie der vollständige Frontend-Testlauf.

### 6. Gmail-Import (`integration/`, Quelllauf in `importe/`)
- Konfiguration der Quelle: `{"host":"imap.gmail.com","port":993,"benutzer":"<gmail-konto>","label":"<gmail-label>","seit":"2026-01-01","ohneAnhang":false,"maxJeLauf":500}`; App-Passwort in `quelle.geheimnis` über `Verschluesselung` (wie `integration_mail.passwort_verschluesselt`).
- `ImapPostfach` erhält eine Betriebsart nur lesend: `Folder.open(Folder.READ_ONLY)`, Inhalte über `BODY.PEEK`, kein `copy`, kein `setFlags`, kein Verschieben (7.2). Der Test prüft die Flags vorher und nachher.
- Je Nachricht: Message-ID gegen `mail_eingang` (neue Spalte `herkunft` `POSTFACH|GMAIL_LABEL`), Anhänge filtern, Erfassung über `MailErfassen` mit Quelle `GMAIL`; Absender, Betreff, Datum als Hinweis wie D7.
- Auftrag `QUELLLAUF_GMAIL` mit Zeitgrenze `archiv.auftrag.zeitgrenze.QUELLLAUF_GMAIL` (15 min) und `maxJeLauf`; Netzwerkfehler → Lauf `ABGEBROCHEN`; ein neuer Lauf setzt dank Message-ID ohne Dubletten fort.

#### Umsetzung (Aufgabe 29.4, 28.11.2026)
- `GmailLabelKonfiguration` validiert Quelle, Startdatum und Laufgrenze; `quelle.geheimnis` speichert das App-Passwort über
  `Verschluesselung` mit mandantenspezifischem Bezug. Nur der Worker entschlüsselt es; Antworten und Logs enthalten es nicht.
- Der AES-GCM-Bezug des App-Passworts bindet zusätzlich Quelle, Host, Port und Benutzer. Eine Änderung dieser
  Serverangaben löscht das gespeicherte Passwort atomar mit der Konfigurationsänderung; bei einem unpassenden Bezug
  wird es verworfen und der Lauf fail closed beendet. Damit sind vor dieser Änderung gespeicherte Passwörter nicht
  mehr verwendbar. Entscheid Fabian 08.12.2026: Bestehende Passwörter werden beim ersten Zugriff aus ihrem bisherigen
  Bezug für Mandant und Quelle entschlüsselt und an die dann gespeicherten Serverangaben gebunden; danach gelten
  unverändert die neuen Bindungsregeln. Kann das Archiv den Altbestand nicht eindeutig entschlüsseln, löscht es ihn,
  beendet den Lauf fail closed und protokolliert den Vorgang ohne Zugangsdaten oder Serverangaben. Der Eintrag
  «gespeicherter Zugang gebunden» bestätigt die erfolgreiche Übernahme; «gespeicherter Zugang nicht zuordenbar und
  verworfen» weist auf die notwendige Neueingabe hin. Eine Datenbankmigration ist nicht nötig.
- `GmailQuelllaufStarten` reiht `QUELLLAUF_GMAIL` ein. `GmailImportHandler` liest das Label über
  `ImapPostfach.abrufenNurLesend`; der Ordner ist `READ_ONLY`, Abrufe verwenden `BODY.PEEK`, das Schliessen expungiert
  nicht, und es gibt keinen Aufruf zum Anlegen, Abonnieren, Verschieben oder Markieren.
- `MailErfassen.erfassenGmail` verwendet `mail_eingang` für gemeinsame Message-ID-Deduplizierung mit dem normalen
E-Mail-Eingang. Anhänge gehen einzeln über `DokumentErfassen`, kleine Bilder werden im Quelllauf übersprungen;
Korrespondenz ohne Anhang ist optional.
- Der Trockenlauf prüft jede Datei mit denselben Grössen-, Typ-, Struktur- und Prüfsummenregeln wie die Erfassung,
  zählt Anhänge einzeln und berücksichtigt bereits bekannte Message-IDs sowie Dubletten im selben Lauf. Er legt keine
  Dokumente oder Ablehnungen an und speichert keinen Cursor; bei gleichzeitigem Archivzugang können sich die
  tatsächlichen Ergebnisse danach ändern.
- Der Gmail-Fortschritt liegt je Quelle und Label in `gmail_label_fortschritt`: Label, UIDVALIDITY und höchste erfolgreich verarbeitete
  UID. Jeder Lauf sucht weiterhin ab dem konfigurierten Startdatum, filtert aber bereits verarbeitete UIDs heraus und
  speichert den Cursor nach jeder erfolgreich verbuchten Nachricht. Ändert Gmail die UIDVALIDITY, wird der Cursor auf
  UID 0 zurückgesetzt und ab dem Startdatum neu gelesen; `mail_eingang` verhindert den erneuten Import bekannter
  Message-IDs, und SHA-256-Dubletten bleiben durch den normalen Erfassungsweg geschützt. Ein Verarbeitungsfehler
  stoppt den Lauf vor dem nächsten UID, damit kein späterer Cursor eine fehlgeschlagene Nachricht überspringt.
- Das Startdatum gilt inklusive ab 00:00 UTC, entsprechend der bisherigen UTC-Grenze im Adapter. Da IMAP `SINCE`
  serverseitig Kalendertage vergleicht, beginnt die Suche einen Tag früher; das Empfangsdatum (`INTERNALDATE`) wird
  anschliessend exakt gegen die UTC-Grenze geprüft. Fehlt es, bricht der Abruf ab, statt eine Nachricht zu übergehen.
- Wird das Startdatum vorgezogen oder das Postfach gewechselt, löscht die Konfigurationsänderung den Cursor in
  derselben Transaktion. Während ein Quelllauf läuft, wird eine Änderung der Gmail-Konfiguration abgelehnt, damit der
  laufende Import keinen veralteten Cursor nachschreiben kann.
- Im Gmail-Import führen nicht lesbare MIME-Teile und Fehler beim Lesen der Anhangsgrösse zum Abbruch der Nachricht;
  die Transaktion rollt die Message-ID zurück und der nächste Lauf kann sie erneut versuchen. Beim normalen
  Postfacheingang bleibt das bisherige Verhalten für unlesbare MIME-Teile unverändert.
- Dauerhaft abgelehnte Anhänge werden mit Position, Status `ABGELEHNT` und Fehlercode in
  `gmail_anhang_ablehnung` festgehalten. Sie zählen im bestehenden Zähler `fehler`; die Laufmeldungen weisen die
  Anzahl pro Grund separat aus. Message-ID, Ablehnungen, Dokumente und Zähler werden gemeinsam verbucht; erst danach
  darf der Cursor vorrücken. Changeset 153 schützt den Rollback, sobald Ablehnungen gespeichert wurden.
- Überschreitet die gesamte Nachricht die Mail-Grössengrenze, wird sie ohne Herunterladen ihres Inhalts mit Position 0
  und `DATEI_ZU_GROSS` abgelehnt und im Laufbericht ausgewiesen. Fehlt die Message-ID, dient ein Hash aus Postfach,
  Label, UIDVALIDITY und UID als Ersatz. Die tatsächliche Schreibgrösse wird zusätzlich begrenzt; ein Lesefehler
  bleibt wiederholbar und blockiert den Cursor. Der Trockenlauf zählt die Ablehnung, speichert sie aber nicht.
- Changeset `152-gmail-label-fortschritt` ergänzt die Tabelle rückwärtskompatibel; die Rollback-Wache verhindert das
  Entfernen bereits gespeicherter Fortschritte.
- Die Spec verlangt keinen Schadcode-Scan der Mail-Anhänge. Der Import prüft weiterhin unterstützte Dateitypen,
  Grössen und die vorhandene Dateistruktur, erkennt aber keine gültigen PDFs oder Bilder mit eingebettetem Schadcode;
  ein dedizierter Virenscan bleibt eine bekannte Grenze und ist kein Freigabekriterium dieser Aufgabe.
- Der JSON-Adapter liest die Quellkonfiguration ausserhalb der Anwendungslogik. Changeset 151 ergänzt `herkunft`
  rückwärtskompatibel mit Standard `POSTFACH`; sein Rollback wird abgebrochen, sobald Gmail-Nachrichten die Herkunft
  `GMAIL_LABEL` verwenden.
- Nachweise: `quellen.feature` (`@req-7.1` bis `@req-7.8`), `ImapPostfachTest` (GreenMail: Flags, Grenzen,
  falsches Passwort), `MailErfassenGmailTest` (Anhänge, Hinweis, Korrespondenz und Deduplizierung),
  `GmailImportHandlerTest` (sicherer Anmeldefehler und abgebrochener Trockenlauf), `JdbcQuellenRegisterTest`
  (Mandantentrennung, Herkunftsspalte sowie Übernahme, Bindung und fail-closed-Verhalten
  gespeicherter Zugänge).

### 7. Mac-Eingang (`tools/drive_import`, Betriebsart `eingang`)
- Das Drive-Import-Werkzeug hat Token-Datei (`TokenDatei`), Client mit Wiederholung bei 429/503 und Ordner-Hinweis schon; der Mac-Eingang wird ein Unterbefehl desselben Jars statt eines neuen Werkzeugs: `eingang einrichten` (Ordner anlegen, launchd-Plist schreiben), `eingang starten` (von launchd aufgerufen), `eingang status`.
- Ordner `~/UriNet-Archiv-Eingang` liegt bewusst nicht in Schreibtisch, Dokumente oder Downloads (keine Datenschutzfreigabe von macOS nötig). Unterordner → Quelle laut `~/.config/urinet-archiv/eingang.properties` (`<unterordner>=<quellcode>`, sonst `mac-ordner`).
- Ablauf je Datei: Grösse und Änderungszeit mindestens 30 Sekunden (konfigurierbar) stabil → Kopie nach `.arbeitskopien/` und Vergleich mit dem Original → SHA-256 und Upload der Kopie über `POST /api/v1/dokumente` (Teil `dateien` mit Dateiname, `hinweis` nur mit dem Unterordner, `quelle`) → bei weiterhin gleicher Originalfassung und erfolgreicher Antwort nach `hochgeladen/JJJJ-MM/` verschieben; 4xx ausser 401, 403 und 429 oder `ABGELEHNT` → `fehler/` plus `<name>.grund.txt`; 429, 5xx, Netzfehler → liegen lassen; 401, 403 → liegen lassen, Uploads anhalten und den Zugang mit wachsendem Abstand erneut prüfen (Requirement 8.4, Entscheid Fabian 29.12.2026). Ändert sich das Original während der Kopie, wird die Kopie verworfen und die Stabilitätszeit neu gestartet.
- Ausgenommen: `hochgeladen/`, `fehler/`, versteckte Dateien, `.download`, `.crdownload`, `.part`.
- launchd: `~/Library/LaunchAgents/ch.urinet.archiv-eingang.plist` mit `RunAtLoad`, `KeepAlive`, Log unter `~/Library/Logs/`; Token nur aus der Datei mit Rechten 600 (tech.md Regel 7; das Werkzeug bricht bei weiteren Rechten ab wie heute).

### 8. Dateinamen-Regeln und Nachlauf
- Regeln je Mandant als neuer Abschnitt `dateinamenRegeln` der Konfigurationsdatei (Spec 05, Requirement 6, versioniert, Prüfung in `Konfiguration.pruefen`): `{nr, muster, art, felder:{belegnummer|periode|partner|person: gruppe}}`, erste passende gewinnt, ohne Gross-/Kleinschreibung, JDK-Regex mit Zeitgrenze. Regeln für inaktive Arten werden übersprungen und gelten nach deren Reaktivierung wieder.
- Anwendung nur für Dokumente mit Token-Scope `import` (Drive-Import, Mac-Eingang), beim Erfassen; ohne passende Regel bleibt der Vorschlag unverändert. Das Ergebnis (Felder, Regel-Nr.) liegt am Dokument, damit Auftragsnutzlasten keinen Dateinamen tragen (Spec 01, 3.12). Der KI-Vorschlag übernimmt die Felder mit Sicherheit 1.0 und Herkunft `DATEINAME`; Prompt, Text und Bild bleiben unverändert.
- Beispiel-Regeln `urinet` (Präfixe von Fabian bestätigt am 29.11.2026, Nummern nach den Mustern in `structure.md`): Ausgangsrechnung `^UriNet_Rechnung_(?<belegnummer>\d{4}-\d{3})_(?<partner>.+)\.pdf$`, Offerte `^UriNet_Offerte_(?<belegnummer>O-\d{4}-\d{3})_(?<partner>.+)\.pdf$`, Lohnabrechnung `^UriNet_Lohnabrechnung_(?<periode>\d{4}-(?:0[1-9]|1[0-2]))_(?<person>.+)\.pdf$`, Lieferantenbeleg `^(?<belegnummer>F\d{4})[_ ](?<partner>.+)\.pdf$`, Altbestand `^(?<belegnummer>R\d{4})[_ ](?<partner>.+)\.pdf$` (Belegnummer über Alias), Ausgangsrechnung ohne Präfix `^(?<belegnummer>\d{4}-\d{3})[_ ](?<partner>.+)\.pdf$`.
- Partner-Hinweis: Binde- und Unterstriche werden zu Leerzeichen, danach der normale Partner-Abgleich (Spec 01, 7.4).
- `DateinamenAbgleich` nach der OCR: kommt die Belegnummer im Volltext nicht vor, Feld «bitte prüfen» (9.3).
- Aliasse: Tabelle `belegnummer_alias` (A11), Startwerte `<alias-startwerte>` pflegt Fabian.
- `archiv_client.py nachlauf --rechnungen <ordner> [--trocken] [--quelllauf <id>]`: liest die JSON-Dateien von `rechnung_gen.py`, ordnet sie den Feldern der Generator-Schnittstelle zu (genaue Zuordnung aus dem JSON-Format von `rechnung_gen.py`, das ausserhalb dieses Repos liegt; fehlt ein Feld, Abbruch mit Liste statt Raten) und sendet je PDF; 409 `BELEGNUMMER_VERGEBEN` und 200 (gleiche SHA-256) zählen als «schon vorhanden». Unterschied zu `--nachsenden`: `nachlauf` arbeitet auf dem Ausgabeordner, `--nachsenden` nur auf `archiv-ausstehend/`.
- Der Adapter `RechnungGenJsonAdapter` liest das von Fabian am 29.11.2026 bestätigte JSON-Format mit den Feldern `pdf` und `metadaten`. Fehlende oder ungültige Werte brechen vor dem ersten Upload ab. Der Trockenlauf braucht ein Token vom Scope `import` für die Prüfsummen-Abfrage; echte Generator-Uploads verwenden ein Token vom Scope `generator`.
- Ist `--quelllauf` gesetzt, übergibt der Client die ID als Formularfeld an die Generator-Schnittstelle. Diese ordnet neue Dokumente und idempotente Dubletten dem offenen Lauf der Quelle `generatoren` zu; der Quelllauf muss vorher mit Scope `import` angelegt worden sein.
- Changeset `154-dateinamen-regeln` übernimmt die sechs Seed-Regeln in bestehende `urinet`-Mandanten, sofern alle vier benötigten Arten aktiv sind, und legt dafür eine neue Konfigurationsversion an. Bei fehlenden oder inaktiven Arten bleibt die Regelliste leer; andere Mandanten bleiben unverändert. Neue Mandanten erhalten ihre Regeln über den Seed. Da dieses Changeset die Startwerte in der versionierten Konfiguration festschreibt, korrigiert Changeset 156 Regel 3 nur dann, wenn sie noch dem ursprünglichen Seed-Muster entspricht; die angehängte Konfigurationsversion bewahrt alle übrigen Einstellungen und frühere Fassungen. Das bestehende Changeset 154 bleibt wegen seiner Liquibase-Prüfsumme unverändert.
- Ausnahme von der Regel «bestehende Changesets nie ändern» (Entscheid Fabian 30.11.2026): Changeset 156 wurde nach dem Merge (#816), aber vor jedem Deploy angepasst; es war auf keiner Umgebung ausser den frischen CI-Datenbanken gelaufen. Lief die alte Fassung doch auf einer Datenbank, etwa einer lokalen mit festem Volume, bricht der Start mit einem Prüfsummenfehler ab; Abhilfe: Volume neu aufsetzen oder `update <schema>.databasechangelog set md5sum = null where id = '156-lohn-dateinamen-regel-periode'`.
- Changeset 156 kennzeichnet seine Konfigurationsversion mit einem eigenen `wer`. Sein Rollback setzt Regel 3 nur zurück, wenn diese Version noch aktuell ist und sowohl die gespeicherte Regel als auch die Version unverändert das neue Muster tragen. So bleiben spätere Änderungen und Mandanten mit dem neuen Seed unberührt.
- Der Rollback von 154 ist nur vor Nutzung durch Aliasse oder Dokumente zulässig; die Regeln selbst werden beim Entfernen ihrer Tabelle gelöscht.

### 9. Fachliche Dubletten und Hauptfassung (`dokument/`, ADR-019)
- `DublettenPruefung` als Auftrag `DUBLETTEN_PRUEFUNG` nach `KI_VORSCHLAG` bzw. nach Annahme eines Generator-Dokuments; Kandidaten nur im selben Mandanten, Status nach 11.1.
  - Die globale Auftrags-Zeitgrenze ist `archiv.auftrag.zeitgrenze.DUBLETTEN_PRUEFUNG` (Startwert 3m).
  - `SICHER`: gleiche Art und gleiche Belegnummer nach Alias-Auflösung, Partner gleich oder auf einer Seite leer.
  - `WAHRSCHEINLICH`: gleicher Partner, gleiches Belegdatum, gleicher Betrag und Währung.
  - `MOEGLICH`: SimHash (64 Bit, Shingles aus 5 Wörtern des normalisierten Volltexts, mindestens 200 Zeichen) mit Hamming-Abstand höchstens 3 (entspricht der Schwelle 90 % in 11.2), nur gegen Dokumente gleicher Art oder gleichen Partners; Spalte `text_simhash` mit Index. `pg_trgm` bleibt für Kontakte.
- Rang der Quelle: `GENERATOR` 1, `EMAIL` und `GMAIL` 2, `ABANINJA`, `UPLOAD`, `DRIVE`, `ORDNER` 3, `SCAN` 4 (`WEBSEITE` gehört zu `vhf-gsk`, Rang 3).
- Entscheid `POST /api/v1/dubletten/{id}/entscheiden` mit `{aktion, grund}`:
  - `VERWERFEN` (A9): bestehender Ablauf «Verwerfen» (nur nicht archivierte Dokumente), Beziehung `DUBLETTE_VERWORFEN` protokolliert.
  - `FASSUNG`, `UNTERSCHRIEBEN`, `ANHANG` (A7): Beziehung anlegen, `hauptfassung=false`, Metadatenversion mit Grund; das Dokument wird normal bestätigt und archiviert.
  - `KEIN_DUPLIKAT` (A7): nur Status.
  - `HAUPTFASSUNG_WECHSELN` (A7): Flags tauschen, je eine Metadatenversion mit Grund.
  - Bereits entschieden → 409 `DUBLETTE_STATUS`.
- Bestätigen im Eingangskorb prüft offene `SICHER`-Dubletten → 409 `DUBLETTE_OFFEN`.
  Solange ein Vergleichsauftrag für das Dokument noch nicht erfolgreich abgeschlossen ist (auch bei `FEHLER`),
  verweigert das Archiv die Bestätigung mit 409 `DUBLETTE_PRUEFUNG_AUSSTEHEND`. Der Auftrag und der KI-Vorschlag
  werden gemeinsam gespeichert, sodass der Eingangskorb nie ohne den zugehörigen Auftrag sichtbar wird.
  Nach dem letzten Fehlversuch reiht der Fehler-Hook höchstens zwei idempotente Folgeaufträge ein; `runde` in der
  Nutzlast zählt die Wiederholungen. Beim ersten Folgeauftrag und beim Einreihen der letzten Runde wird der
  Inhaber alarmiert. Scheitert auch die letzte Runde, bleibt das Dokument gesperrt und die letzte Mail fordert dazu
  auf, den Betreiber zu benachrichtigen; ab dann wird weder erneut eingereiht noch alarmiert. Ein ersetzter
  `FEHLER`-Auftrag bleibt erhalten, sperrt aber nicht mehr selbst. Der Folgeauftrag sperrt bis zu seinem
  erfolgreichen Abschluss; ein gescheiterter Alarm wird über die Nachbearbeitung erneut versucht.
  Changeset 046 reiht für bereits vor diesem Release endgültig gescheiterte Vergleiche ohne Folgeauftrag ebenfalls
  einen Folgeauftrag ein; diese bleiben beim Rückwechsel erhalten.
  Für unbestätigte Dokumente ergänzen KI-Vorschläge fehlende Art, Belegnummer, Datum, Betrag und Währung;
  bestätigte Werte haben Vorrang. Der Partner wird nur über den bestehenden Kontaktabgleich verglichen.
  - `GET /api/v1/dubletten?dokumentId=…` liefert bei sichtbaren Paaren zusätzlich `entscheidDokumentId` und
    `entscheidKandidatId` für die ursprünglichen Rollen des Entscheids; bei unsichtbarem Gegenstück bleiben beide leer.
    `GET /api/v1/dubletten/beziehungen?dokumentId=…` liefert die Beziehungen der zusammenhängenden Belegfamilie mit
    Typ, aber nur soweit beide Dokumente der jeweiligen Beziehung für den Benutzer sichtbar und ohne Durchgang über
    unsichtbare Dokumente erreichbar sind. Verworfene Dubletten sind keine Fassungen oder Anhänge und erscheinen nicht
    in dieser Liste.
- Bestehende Auswertungen berücksichtigen nur Hauptfassungen: `kennzahl`, `offene_posten`, `fristen` (Chat), Lückenbericht (`KonfigurierteLuecken`), Regel `EINDEUTIG` (eine verknüpfte Fassung mit gleicher Belegnummer verletzt sie nicht) und Jahresexport (`belegliste.csv` nur Hauptfassungen, Beilagen unter `beilagen/`). Die Suche zählt stattdessen sichtbare Belegfamilien und kann eine passende Nebenfassung anzeigen (siehe Umsetzung 29.7).

#### Nachtrag (Spec 14, Aufgabe 47.8)
- Regel `QR_KONTO_REFERENZ`: Zwei Dokumente derselben Art mit gleichem Konto und gleicher Referenz (QRR oder SCOR) aus
  gültigen Codes. `SICHER` nur bei gleichem Betrag und gleicher Währung beider Codes und gleichem Belegdatum oder
  gleicher Belegnummer; sonst `WAHRSCHEINLICH`; bei verschiedenem Belegdatum keine Dublette, ausser die Belegnummern
  sind gleich (`WAHRSCHEINLICH`). Die Stufentabelle steht in Spec 14, design.md «Datenmodell». Die Regel verwirft
  nie selbst. Die bisherigen Regeln und der Vergleich per SimHash bleiben unverändert; ein `SICHER`-Treffer dieser
  Regel steht vor `PARTNER_DATUM_BETRAG`.

#### Nachtrag (Aufgaben 29.5a/b)
- Der Vergleich liest den Volltext nur bei fehlendem SimHash und verwendet sonst den gespeicherten Hash. Fehlende
  Hashes werden beim nächsten Vergleich auch für Kandidaten mit sicherem oder wahrscheinlichem Treffer nachgerüstet;
  Texte ohne berechenbaren Hash bleiben unverändert. Gesperrte Dokumentzeilen werden bei der Nachrüstung mit
  `FOR NO KEY UPDATE SKIP LOCKED` übersprungen; der berechnete Hash wird dennoch für den Vergleich verwendet und
  kann bei einem späteren Vergleich gespeichert werden. So warten parallele Vergleiche bei der Nachrüstung nicht
  zyklisch aufeinander. Eine Migration ist nicht nötig.
- Alias-Ketten werden beim Anlegen und Ändern abgelehnt; eine transaktionale Sperre je Mandant und Dokumentart
  verhindert gleichzeitig angelegte Ketten.
- `dubletten.feature` prüft alle drei Verknüpfungsarten, die Metadatenversion mit Grund, erfolgreiches Verwerfen und
  die Ablehnung eines zweiten Entscheids. `DublettenVergleichIntegrationTest` prüft Mandantentrennung, bedingtes
  Laden, Nachrüstung und 2'000 synthetische Kandidaten mit einer Grenze von einem Drittel der Auftragszeitgrenze.
- Gleichzeitige Entscheide innerhalb derselben Belegfamilie und offene Treffer beim normalen Verwerfen bleiben als
  Kann-Punkte aus #776 offen; ihre korrekte Sperr- und Statuskoordination gehört nicht zur Hash-Optimierung.

#### Umsetzung (Aufgabe 29.6)
- Der Eingangskorb zeigt sichtbare Treffer mit Vorschau, Stufe und Vorschlag; Entscheide folgen A7 beziehungsweise A9.
  Unsichtbare Gegenstücke bleiben ohne Kennung. Offene Vergleiche werden alle 30 Sekunden und beim Neuladen
  aktualisiert. Die Dokumentansicht zeigt sichtbare Fassungen und Anhänge.
- Beim Neuladen nach einem Entscheid bleiben bearbeitete Karten und ihre ursprüngliche Version erhalten, auch wenn
  sie nicht mehr auf der ersten Seite stehen. Eine zwischenzeitliche Änderung wird beim Speichern als Versionskonflikt
  behandelt; ein bewusstes Neuladen nach einem Konflikt ersetzt die betroffene Karte.

#### Umsetzung (Aufgabe 29.7)
- Suchbegriffe treffen auch sichtbare Nebenfassungen. Für Treffer und Zähler fasst die Suche verbundene, für den
  Benutzer sichtbare Dokumente zu einer Familie zusammen; unsichtbare Dokumente werden dabei nicht durchlaufen. Treffen
  mehrere Fassungen, bevorzugt der Volltext einen exakten Belegnummerntreffer; sonst bevorzugt er die passende
  Hauptfassung. Die Hybridsuche führt
  Volltext und Vektortreffer je Familie zusammen; eine Fundstelle wird nur für die tatsächlich angezeigte Fassung
  ausgegeben.
- Die gefilterte Suche wählt mit und ohne Suchbegriff aus den passenden sichtbaren Fassungen je Familie einen Treffer:
  die exakt zur Belegnummer passende Fassung, falls vorhanden, sonst die Hauptfassung, falls sie passt, sonst eine
  Nebenfassung. Auch Facetten zählen diese Familien nur einmal.
- Der Jahresexport ordnet archivierte Dateien ihrem eigenen Geschäftsjahr zu; fehlt es bei einer Nebenfassung, gilt das
  Jahr der sichtbaren archivierten Hauptfassung. Ist diese nicht archiviert, nicht bestätigt oder einem anderen Jahr
  zugeordnet, liegt die archivierte Nebenfassung unter `beilagen/zuordnung-offen/`, ohne ID der Hauptfassung und ohne
  Zeile in der Belegliste. So bleibt ein Wechsel im Eingangskorb auch für den Treuhänder vollständig, ohne eine
  unbestätigte Hauptfassung offenzulegen.
### 10. Vollständigkeit (`vollstaendigkeit/`)
- Kein neuer Regeltyp: `VollstaendigkeitBericht` holt die Lücken über den bestehenden Lückenbericht (Port in `ki/application`, heute `KonfigurierteLuecken` und `LueckenberichtResource`) und ergänzt drei feste Prüfungen: Quellen (Register), Eingangskorb (leer), Stapel (keiner `ANGEHALTEN`).
- Konfiguration `urinet` (Entscheid Fabian 31.12.2026, K11): `offerte_folge` (`FOLGE`, `GESCHAEFTSJAHR`, `beginn: 1`) und `lieferantenbeleg_folge` (`FOLGE`, `GESAMT`) erhalten beide `ab: 2027-01-01`. Ältere Lücken erscheinen nicht und brauchen keine Begründung. Umsetzungsentscheid der Koordination vom 31.12.2026: Die Gesamtfolge beginnt bei der kleinsten Nummer eines Belegs mit Datum ab `ab`; ab dort zählt jede vorhandene Nummer, auch von Belegen mit älterem oder fehlendem Datum. Berichte für Geschäftsjahre vor 2027 prüfen beide Regeln nicht. Ausgangsrechnungen, Lohnabrechnungen und Bankbelege sowie andere Mandanten bleiben unverändert. Die Muster von Offerten und Lieferantenbelegen erfassen `nr`, das Offertenmuster zusätzlich `jahr`.
- Für bestehende Archive wird die angepasste Konfiguration nicht durch ein Changeset oder einen Rollout aktiviert: aktuelle Konfiguration mit `GET /api/v1/konfiguration` exportieren, die Nummernmuster von `OFFERTE` und `LIEFERANTENBELEG` sowie die beiden neuen Regeln übernehmen und die Datei mit der aktuellen `basisVersion` über `PUT /api/v1/konfiguration` einspielen. Der Import erstellt die neue aktive Konfigurationsversion; Änderungen an anderen Mandanten sind nicht Teil dieses Vorgangs.
- `luecke_begruendung` (Regel, Geschäftsjahr, Schlüssel, Text, Benutzer, Zeit, zurückgezogen); `GET /api/v1/vollstaendigkeit?geschaeftsjahr=2026`, `PUT` und `DELETE /api/v1/vollstaendigkeit/{regel}/{jahr}/luecken/{schluessel}` (A29), protokolliert. Die Lückenkennung wird aus Belegnummer bzw. `JJJJ-MM` und Gruppe abgeleitet.
- PDF-Fassung mit PDFBox (Regel, Status, Lücken, Begründungen); im Jahresexport als `vollstaendigkeit.pdf` und `vollstaendigkeit.json`; Chat-Werkzeug `vollstaendigkeit` liest denselben Dienst.

#### Umsetzung (Aufgabe 29.8)
- Changeset `157-luecke-begruendung` legt die Tabelle mandantenweise an. Ein Teilindex erlaubt pro Lücke nur eine
  aktive Begründung; zurückgezogene Begründungen bleiben erhalten. Der Rollback bricht ab, sobald Einträge bestehen.
  Ein Speicherport liest, erstellt und zieht Begründungen zurück; ein Integrationstest prüft die Mandantentrennung.
- Die IDs von Gruppen und Lücken werden mit HMAC-SHA-256 und einem zufälligen 32-Byte-Geheimnis aus dem jeweiligen
  Mandantenschema gebildet. Changeset 165 legt es bei der Migration bestehender und der Provisionierung neuer Mandanten
  einmalig an; ein vorhandener Schlüssel bleibt erhalten. Zwei kryptografisch zufällige PostgreSQL-UUIDs liefern
  zusammen 244 zufällige Bits ohne zusätzliche Erweiterung. Der Bericht liest das Geheimnis nur; fehlt es, meldet er
  einen Fehler. Die HMAC-Berechnung liegt hinter einem Anwendungsport im Adapter; der
  Datenbankadapter bezieht den `EntityManager` verzögert, damit die PWA-Auslieferung ohne Datenbank starten kann.
  Getrennte Kennungen für Gruppen und Lücken erhalten unterschiedliche Präfixe.
  Das Geheimnis liegt ausschliesslich
  in der Mandantendatenbank, nicht in der Konfiguration oder im Repository. Changeset 157 wird vor dem Merge von #779
  um die Tabelle für dieses Geheimnis ergänzt. Eine Übernahme alter IDs ist nicht nötig: Changeset 157 und seine
  Begründungstabelle sind Teil dieses noch nicht gemergten PR und wurden nicht produktiv verwendet.
- Der Bericht verbindet Lücken, Bestand und aktive Begründungen; Chat, API, PDF und Jahresexport verwenden denselben
  Dienst. Nicht vollständig einsehbare oder abgeschnittene Ergebnisse und fehlende Zuordnungen verhindern eine
  Vollständigmeldung. Die Endpunkte begründen und ziehen innerhalb derselben Transaktion zurück und protokollieren
  dies als `AENDERN` mit Vorgang und Lückenkennung, ohne Begründungstext.
- Gruppen- und Lückenkennungen sind stabile, mandantengebundene HMACs längengetrennter Schlüsselbestandteile; interne
  Gruppenschlüssel werden nicht direkt ausgegeben.
  PDF und JSON enthalten keine Dokumentinhalte. Im PDF werden nicht darstellbare Zeichen mit einem Hinweis als
  Unicode-Codepunkte und umgekehrte Schrägstriche verdoppelt ausgegeben; das JSON enthält den unveränderten Text.

### 11. Scanqualität (Option, `stapel/`)
- Effektive Auflösung je Seite: Breite des grössten Bildes in Pixeln geteilt durch Seitenbreite in Zoll; unter 290 dpi → Vermerk.
- Zeichen je Seite aus dem OCR-Ergebnis; unter 20 Zeichen auf einer nicht leeren Seite → «Seite prüfen».
- Vermerke in `dokument_seite_vermerk`, Anzeige im Eingangskorb.

**Umsetzung 28.12:** Die bestehende, je Seite isolierte Stapelanalyse merkt die Breite des grössten tatsächlich
gezeichneten Bildes und berechnet damit die Auflösung über die CropBox-Breite einschliesslich PDF-`UserUnit`. Ein
Vektor-PDF oder eine Seite ohne Bild hat keinen Auflösungswert; es wird kein dpi-Wert erfunden. Die Messwerte stehen
in `stapel_seite` und gelangen über `seite_im_dokument` zur Verarbeitung des geschnittenen Dokuments. Bei aktivierter
Option werden sie mit dem seitenweise durch `\f` getrennten, vorhandenen OCR- bzw. Textschicht-Ergebnis ausgewertet;
Leerraum und NUL zählen nicht als erkannte Zeichen. Fehlt für eine Inhaltsseite der Text, wird sie vorsichtig als
«Seite prüfen» markiert. Vermerke und Verarbeitungsergebnis werden in derselben Transaktion geschrieben. Die Anzeige
fragt Vorschaubilder nur für das bereits sichtbare Dokument ab und lässt die Bestätigung unverändert zu.
Bei «als ein Dokument übernehmen» gelten auch übernommene Trenn- und Deckblattseiten als nicht leer;
die ausdrücklich mitübernommenen Leerseiten erhalten keinen Qualitätsvermerk.
`archiv.qualitaet.aktiv` ist standardmässig `false`, `archiv.qualitaet.dpi-schwelle` ist `290` und
`archiv.qualitaet.zeichen-schwelle` ist `20` (instanzweite Konfiguration, Klasse b).

## Data Models (neu, Liquibase `db/mandant`, nur neue Changesets)
```sql
create table stapel (
  id uuid primary key, profil text not null check (profil in ('STAPEL','EINZELN','GLAS')),
  eingang text not null check (eingang in ('SFTP','EMAIL')),
  sha256 text not null unique, groesse bigint not null,
  s3_schluessel text not null, s3_version text,
  seiten int, inhalt int, trenn int, ordner int, leer int, dokumente int,
  status text not null, bilanz_ok boolean, meldungen jsonb not null default '[]',
  quelle_lauf_id uuid, empfangen timestamptz not null, dateiname text, abgeschlossen timestamptz
);  -- interne SFTP-Eingangsspur gemäss SR-B6-05 (Req 1.7), nicht Teil des Stapelprotokolls (Req 5.1);
    -- ändert die bisherige Design-Festlegung «bewusst ohne Dateinamen»; Spec 01, 3.12 bleibt eingehalten
create table stapel_seite (
  stapel_id uuid not null references stapel(id), nr int not null,
  typ text not null check (typ in ('INHALT','LEER','TRENN','ORDNER')),
  qr_inhalt text, tinte_anteil numeric(6,5),
  dokument_id uuid, seite_im_dokument int,
  primary key (stapel_id, nr)
);
alter table dokument
  add column stapel_id uuid references stapel(id),
  add column stapel_von int, add column stapel_bis int,
  add column quelle_lauf_id uuid,
  add column hauptfassung boolean not null default true,
  add column text_simhash bigint,
  add column dateiname_regel jsonb;                     -- Ergebnis der Dateinamen-Regel (Felder, Regel-Nr.)
-- dokument_quelle_ck: neues Changeset mit GMAIL und ORDNER (bestehende Werte bleiben)

create table quelle (
  id uuid primary key, code text unique not null, name text not null, typ text not null,
  konfiguration jsonb not null default '{}', geheimnis bytea,
  status text not null default 'OFFEN' check (status in ('OFFEN','LAEUFT','ABGESCHLOSSEN','LAUFEND')),
  bemerkung text, letzter_lauf uuid, version int not null default 0, geaendert timestamptz
);
create table quelle_lauf (
  id uuid primary key, quelle_id uuid not null references quelle(id),
  art text not null check (art in ('TROCKEN','ECHT','AUTOMATISCH')),
  status text not null check (status in ('LAEUFT','FERTIG','ABGEBROCHEN')),
  gefunden int not null default 0, neu int not null default 0, dublette_pruefsumme int not null default 0,
  dublette_fachlich int not null default 0, uebersprungen int not null default 0, fehler int not null default 0,
  import_lauf_id uuid,                                   -- CRM-CSV: Verweis auf import_lauf
  meldungen jsonb not null default '[]', benutzer text, gestartet timestamptz not null, beendet timestamptz
);
alter table mail_eingang add column herkunft text not null default 'POSTFACH';  -- POSTFACH | GMAIL_LABEL
alter table integration_mail add column scanner_absender text[] not null default '{}';
create table belegnummer_alias (art text not null, alias text not null, belegnummer text not null,
  erstellt_von text not null, zeit timestamptz not null, primary key (art, alias));

create table dublette (
  id uuid primary key, dokument_id uuid not null, kandidat_id uuid not null,
  stufe text not null check (stufe in ('SICHER','WAHRSCHEINLICH','MOEGLICH')),
  regel text not null, status text not null default 'OFFEN',
  entschieden_von text, aktion text, grund text, zeit timestamptz,
  unique (dokument_id, kandidat_id)
);
create table dokument_beziehung (
  id uuid primary key, von_id uuid not null, zu_id uuid not null,
  typ text not null check (typ in ('FASSUNG','UNTERSCHRIEBEN','ANHANG','DUBLETTE_VERWORFEN')),
  erstellt_von text not null, zeit timestamptz not null
);  -- nur INSERT; Aufheben als neue Zeile mit Gegenbuchung, damit die Herkunft nachvollziehbar bleibt
create table luecke_begruendung (regel_code text, geschaeftsjahr int, schluessel text, text text not null,
  benutzer text not null, zeit timestamptz not null, zurueckgezogen timestamptz,
  primary key (regel_code, geschaeftsjahr, schluessel, zeit));
create table dokument_seite_vermerk (dokument_id uuid, seite int, grund text, wert numeric,
  primary key (dokument_id, seite, grund));             -- Option Q3
```
`public.auftrag`: neue Typen `STAPEL_ANALYSE`, `STAPEL_TRENNEN`, `STAPEL_ABSCHLUSS`, `QUELLLAUF_GMAIL`,
`DUBLETTEN_PRUEFUNG` (Nutzlast nur IDs). `public.api_client.scope` bleibt unverändert. Jede Migration bleibt
rückwärtskompatibel (tech.md Regel 11); die neuen Spalten haben Standardwerte, alte Releases lesen sie nicht.

### Umsetzung (Aufgabe 28.1, 28.11.2026)
- Changeset `143-stapel-datenmodell` ergänzt `stapel`, `stapel_seite` und die Stapel-/Seitenbereich-Verweise am
  Dokument. Die Mandantentrennung folgt dem bestehenden Schema-pro-Mandant-Modell.
- Die Prüfsummen-Abfrage bezieht nicht verworfene Stapel-Originale ein. App-Benutzer sehen deren Prüfsummen nur mit
  Recht A25; das Import-Token sieht alle. Der Rollback bricht ab, sobald Stapel, Seiten oder Dokumentverweise existieren.
- Die Auftragsnamen `STAPEL_ANALYSE`, `STAPEL_TRENNEN` und `STAPEL_ABSCHLUSS` sind als typisierte Auftragskonstanten
  zentral definiert.
- Diese Aufgabe liefert nur das Datenmodell und den Auftragstyp-Vertrag. Rechte A25/A26 und ihre Einträge in der
  Rechtematrix wurden in der Folgearbeit 27.2 (#749) umgesetzt; diese Aufgabe ändert keine Rechte.
- Die Szenarien zu 5.1 und 5.2 sind Teilnachweise, weil sie das Schema direkt statt den späteren Erfassungs- und
  Zuordnungsweg prüfen. 10.6 wird mit sichtbaren, verworfenen und nicht sichtbaren Stapel-Prüfsummen belegt.

## Konfiguration (neu, Klasse (b) nach Spec 06, ausser Leer-Schwelle)
Die Tabelle nennt die aktuell im Code verwendeten Einstellungen ohne das Präfix «archiv». Der
`EinstellungsInventarTest` prüft die in `docs/` und `design.md` aufgeführten Schlüssel gegen den Code.

| Schlüssel (ohne Präfix) | Standard | Zweck |
| --- | --- | --- |
| scan.mandanten | leer | Zuordnung Benutzerverzeichnis → Mandant, z. B. scan-urinet=urinet |
| scan.verzeichnis | /srv/eingang | Wurzel im Volume archiv_eingang |
| scan.takt | 10s | Takt des ScanEingangTakt (off in Tests) |
| scan.stabil | 30s | Stabilitätszeit (2.1) |
| scan.max-groesse | 200 MiB | Grenze je Stapel (2.6) |
| scan.ignorieren | `(?i).*[.](tmp|part)$` | temporäre Namen; Namen mit führendem Punkt werden zusätzlich immer ignoriert (2.2) |
| scan.alarm-nach | 5 | Fehlversuche einer unveränderten Datei bis zum `SCAN`-Alarm |
| scan.fehler.aufbewahrung | P30D | Aufbewahrung fehlgeschlagener Scan-Dateien |
| scan.platz.warnschwelle | 4 GiB | Warnschwelle für freien Platz im Scan-Eingang |
| scan.platz.hartschwelle | 3 GiB | Harte Schwelle für freien Platz im Scan-Eingang |
| stapel.seitenanalyse.max-seiten | 300 | Gemeinsame Seitengrenze für Scan-Prüfung, Analyse und Vorschau |
| stapel.seitenanalyse.seitenzeitgrenze | 30s | Zeitgrenze je analysierte Seite |
| stapel.seitenanalyse.gesamtzeitgrenze | 10m | Gesamtzeitgrenze der Seitenanalyse |
| stapel.trennung.transaktion-zeitgrenze | 540s | Zeitgrenze der Trenntransaktion |
| stapel.trennung.anweisung-zeitgrenze | 30s | Zeitgrenze je Datenbankanweisung der Trennung |
| stapel.trennung.sperre-wartezeit | 5s | Wartezeit auf die Sperre bei der Trennung |
| auftrag.zeitgrenze.QUELLLAUF_GMAIL | 15m | Zeitgrenze eines Gmail-Quelllaufs |
| qualitaet.aktiv | false | Option Q3 |
| qualitaet.dpi-schwelle | 290 | DPI-Schwelle der optionalen Scanqualitätsprüfung |
| qualitaet.zeichen-schwelle | 20 | Zeichenschwelle der optionalen Scanqualitätsprüfung |
| klassifizierung.intervall | PT2M | Abfrageintervall des lokalen Klassifizierungswerkzeugs |
| klassifizierung.abholungen-pro-minute | 6 | Höchstzahl der Abholungen je Token und Minute; mindestens 1 |
| klassifizierung.arbeitsverzeichnis | `${user.home}/.cache/urinet-archiv/arbeit` | Arbeitsverzeichnis des Klassifizierungswerkzeugs |

Die Rasterung der Seitenanalyse ist im Code auf 150 DPI festgelegt; die Leerseitenprüfung lässt
einen Rand von 5 % aus. Die Leerseitenschwelle ist die mandantenweite Einstellung
`stapel.leerSchwelleProzent` mit einem Standard von 0.5 %. Der maximale SimHash-Abstand 3 für
`MOEGLICH` ist ebenfalls im Code festgelegt und keine Konfiguration.

Dienst `sftp` (eigene Konfiguration, nicht im Backend): Port im Container, Benutzerwurzel, Sperre je Quelladresse und Benutzer,
Liste älterer Verfahren (leer).

Abhängigkeiten (Maven): neu nur Apache MINA SSHD (`org.apache.sshd:sshd-core`, `sshd-sftp`) im Modul des Dienstes
`sftp` und im Test des Backends (SFTP-Client); PDFBox, ZXing, Angus Mail und GreenMail bestehen.

## Error Handling (neue Codes, mit der Umsetzung in Spec 01, design.md, «Error Handling» nachgeführt)
| Code | HTTP | Wann |
| --- | --- | --- |
| `STAPEL_STATUS` | 409 | Aktion passt nicht zum Status des Stapels |
| `DUBLETTE_OFFEN` | 409 | Bestätigen bei offener Dublette `SICHER` |
| `DUBLETTE_PRUEFUNG_AUSSTEHEND` | 409 | Bestätigen vor erfolgreichem Abschluss der Dublettenprüfung |
| `DUBLETTE_STATUS` | 409 | Dublette ist schon entschieden |
| `QUELLE_LAEUFT` | 409 | Lauf startet, während ein Lauf der Quelle läuft |
| `QUELLE_ANMELDUNG` | 502 | Anmeldung bei Gmail scheitert |
| `TRENNBLATT_UNGUELTIG` | 400 | Titel zu lang oder mit Zeichen nach Spec 01, 3.10 |
Zu viele Prüfsummen (über 1'000) → bestehender Code `ANFRAGE_UNGUELTIG`.

- Scan-Eingang: defekte Datei → `fehler/` plus Grund, Benachrichtigung; der Takt läuft weiter.
- Stapelanalyse: Ausnahme → Auftrag bis dreimal wiederholen, danach `ANGEHALTEN` mit Meldung; Original bleibt unverändert.
- Gmail: Netzwerkfehler → Lauf `ABGEBROCHEN`; neuer Lauf ohne Dubletten (Message-ID).
- Mac-Eingang: nie Dateien löschen.
- Texte für Benutzer in Deutsch (Schweiz), mit Handlungsanweisung, ohne Stacktrace (product.md).

## Bedrohungsmodell (Scan-Eingang)
| Bedrohung | Massnahme |
| --- | --- |
| Anmeldeversuche aus dem Internet | Variante (c): nur Zugang aus dem Tailnet, Schlüssel-Anmeldung, Sperre je Quelladresse und Benutzer (hinter Traefik ist die Quelladresse gemeinsam), `MaxSessions` 4, Leerlauf 2 min; Docker-Gateway-Allowlist unterscheidet keine Tailnet-Clients |
| Ausbruch aus dem Eingang (Shell, Weiterleitung, Pfade) | keine Shell- und Command-Factory, Forwarding abgelehnt, virtuelle Wurzel je Benutzer, Accessor lehnt `..`, Links und fremde Dateien ab |
| Übernahme des Dienstes | Java-Prozess ohne Root, `cap_drop: ALL`, `read_only`, keine Secrets der API, nur Volume `archiv_eingang` und Netz `archiv_intern`; Ressourcengrenzen |
| Gestohlener Schlüssel des Scanners | kann nur Dateien in `stapel/`, `einzeln/`, `glas/` des eigenen Mandanten ablegen; jedes Dokument landet im Eingangskorb, nichts wird ohne Bestätigung archiviert; Schlüssel per Secret austauschbar |
| Bösartiges PDF (Zip-Bombe, sehr viele Seiten) | Grösse 200 MB, höchstens 300 Seiten je Stapel, Analyse seitenweise mit Temp-Dateien, Zeitgrenze des Auftrags; Verarbeitung im bestehenden Worker wie jeder Upload |
| Ältere SSH-Verfahren | nur im Dienst `sftp`, nur die Liste aus dem Spike, begründet; SSH der VPS unverändert |
| Fremder Mandant | Mandant nur aus der Zuordnung Verzeichnis → Mandant des Deploys (tech.md Regel 1) |

## Testing Strategy
| Ebene | Schwerpunkt |
| --- | --- |
| Unit | `StapelTrenner` tabellengetrieben (mindestens 15 Fälle: ohne Trennblatt, Trennblatt am Anfang, doppelseitige Trennblätter, Deckblatt plus Trennblatt, nur Leerseiten, Profil EINZELN mit versehentlichem Trennblatt, Bilanzfehler, inaktive Art); QR-Inhalte parsen; Leerseiten-Schwelle; Dateinamen-Regeln; SimHash; Rang der Quellen |
| Rundlauf | Trennblatt-Generator erzeugt PDF → Seiten in synthetischen Stapel mischen (PDFBox, auch gedreht und mit Swiss-QR-Seite) → Analyse erkennt alle Trennblätter und Arten |
| Integration | Dienst `sftp` im Test gestartet (MINA SSHD in-process bzw. Testcontainer mit dem Image) und Upload per MINA-Client → Takt übernimmt, Stapel getrennt, Dokumente im Eingangskorb; zwei Mandanten zur Trennung; GreenMail-IMAP: Nachrichten bleiben ungelesen, Gmail-Cursor setzt Läufe über `maxJeLauf` fort und setzt bei geänderter UIDVALIDITY ab dem Startdatum neu an; WireMock für KI |
| Sicherheit | SFTP: Passwort und Keyboard-Interactive abgelehnt, Shell und Exec abgelehnt, Weiterleitung abgelehnt, Löschen, `mkdir`, Links, Lesen fremder Dateien und `..` abgelehnt; Härtung in `DeployHaertungTest`; Scope `import` erreicht nur die erlaubten Endpunkte; A25 bis A29 je Rolle |
| Dubletten | derselbe Beleg aus Gmail, Download und Scan: eine Hauptfassung, `kennzahl` und Lückenbericht zählen einmal, `EINDEUTIG` meldet nichts |
| Mac-Eingang | Temp-Ordner und WireMock: wachsende Datei wartet erneut, Änderung während der Kopie verwirft die Kopie und wartet erneut, stabile Datei wird kopiert/hochgeladen und erst danach verschoben; `ABGELEHNT` und 4xx ausser 401, 403 und 429 nach `fehler/`; 401, 403, 429 und 5xx bleiben liegen, Token nie im Log |
| Abnahme | Probestapel nach 16.1 (synthetisch, mit generierten Trennblättern; als Fixture im Repo) und Probelauf am Gerät mit synthetischen Seiten |

Entscheid Fabian 19.12.2026: Upload und Mail dürfen nach dem gesonderten Go für echte Belege beginnen; der
Scan-Eingang erst nach dem erfolgreich ausgewerteten Probestapel 29.10. Der SFTP-Dienst läuft weiter; die
Einschränkung ist organisatorisch und keine technische Sperre.

Alle Fixtures sind synthetisch (wie `tools/golden_synth`); keine echten Belege, Namen oder Nummern.

## Folgeänderungen (in diesem PR nur als Verweise, Umsetzung in den Aufgaben)
| Wo | Änderung | Aufgabe |
| --- | --- | --- |
| Spec 01, requirements.md 2.5 | Scope `import` erlaubt zusätzlich Prüfsummen-Abfrage und Quellläufe (Spec 09, 10.9) | 27.1, umgesetzt in 29.1 |
| Spec 01, requirements.md 2.6 | Absatz nach der Tabelle: Zeilen A25 bis A29 stehen in Spec 09, Requirement 15.1 | 27.1 |
| Spec 01, requirements.md 3.11 und 3.12 | Verweis auf Dateinamen-Regeln (Spec 09, 9.1, 9.2) nach Entscheid E12 | 27.1 |
| Spec 01, requirements.md 15.1 | archivierte Stapel-Originale im Manifest (Spec 09, 5.6) | 27.1 |
| Spec 01, design.md | Fehlercodes (Tabelle), Auftragstypen, Protokoll-Ereignisse `STAPEL_*`, `DUBLETTE_*`, `QUELLE_*`, `LUECKE_*`, Ausnahme im `EndpunktWaechterTest` für Quellläufe, Secret-Dateien `archiv_sftp_hostkey`, `archiv_sftp_schluessel` | mit der jeweiligen Aufgabe |
| Spec 01, tasks.md 5.8 | Übernahme der Belege 2026 läuft über Spec 09, Welle 30 (16.7) | 27.1 |
| Spec 02, requirements.md 1.2 | Anhänge eines Scanner-Absenders als Stapel (Spec 09, 2.10), nur bei Rückfall E6 | 27.1 |
| Spec 02, requirements.md 3.1 und 3.6, 7.1 | nur Hauptfassungen; `vollstaendigkeit` nutzt den Vollständigkeitsbericht; Export mit `vollstaendigkeit.*` und `beilagen/` | 27.1 |
| Spec 05, requirements.md 5.1 und 5.4, 6 | `EINDEUTIG` und Lückenbericht nur über Hauptfassungen; Abschnitt `dateinamenRegeln` im Schema der Konfigurationsdatei | 27.1 |
| Spec 06, design.md «Inventar der Einstellungen» | neue Schlüssel, Leer-Schwelle als Klasse (a) | mit der jeweiligen Aufgabe |
| Spec 06, requirements.md 4.1 | Verweis auf A25 bis A29 | 27.1 |
| `RechtematrixSpecTest`, `rechtematrix.json`, Enum `Aktion` | Spec 09 als vierte Quelle | 27.2 |
| `tech.md` | Tag `@spec-09`; Dienst `sftp` unter «Plattform und Betrieb» (Erreichbarkeit, Netz, Compose-Policy nach E10, Budget nach E11); Regel «Das Archiv verwirft Dubletten nie selbständig» | 27.1 |
| `structure.md` | Ordner `.kiro/specs/09-produktivimport/`, Fachbereiche `stapel/`, `vollstaendigkeit/`, Modul `deploy/infomaniak/sftp/`, Feature-Ordner `features/produktivimport/`, Scope `import` | 27.1 |
| `product.md` | Phase «Produktivimport» mit Gates Probelauf und Abschluss | 27.1 |
| `docs/umsetzungsplan.md` | Zeile Spec 09, Wellen 27 bis 30 | dieser PR |
| `docs/adr/` | ADR-016 bis ADR-019 | dieser PR |
| `DeployHaertungTest`, `tools/pruefe_compose_konsistenz.py`, `.github/scripts/pruefe-speicherbudget.py` | Dienst `sftp`; Budget nach E11; bei E10 (b) Ausnahme für den Port | 28.3 |
| `.github/workflows/infomaniak-deploy.yml` | Image `sftp`, Secret-Dateien; nur Fabian, Vorschlag als Patch unter `docs/betrieb/` | 28.4 |
| Infra-Repo der VPS | TCP-Eingang, Compose-Policy, ufw, Cloud-Firewall (E10); Fremd-Image entfällt, eigenes Image `archiv:sftp-…` | 28.4 (Fabian) |
| Benutzeranleitung `frontend/public/anleitung/`, Hilfe-Katalog | Trennblätter, Stapel, Quellen, Dubletten, Vollständigkeit (Spec 07, 7.5) | mit der jeweiligen Oberflächen-Aufgabe |

### Umsetzung (Aufgabe 27.2, 28.11.2026)
- Die Zeilen mit Spalte «27.1» sind nachgeführt, jede als «Spec 09 ergänzt …» mit dem Merge von #745 bzw. dem
  Entscheid vom 28.11.2026 (E10 bis E12) und ohne Umnummerierung: Steering (`tech.md` Regel 13, Tag `@spec-09`,
  Netz, Erreichbarkeit, Compose-Policy und Budget Stufe A; `structure.md`; `product.md` Phase 5), Spec 01 (2.5, Absatz
  nach der Matrix, 3.11, 3.12, 15.1, Aufgabe 5.8), Spec 02 (1.2, 3.1, 3.6, 7.1), Spec 05 (5.1, 5.4, 6.6), Spec 06 (4.1).
  Das Budget nach E11 und der Dienst `sftp` in Compose und Tests bleiben bei Aufgabe 28.3.
- E10 Variante (a) heisst: Traefik erreicht den Dienst `sftp` nur über ein gemeinsames Netz. Das ist nicht das
  geteilte Netz «web», sondern das eigene Netz nur für Traefik und das Archiv (Spec 01, 16.28, Entscheid Fabian
  28.11.2026); `tech.md` und ADR-016 nennen es für den TCP-Router (ab 28.3). Requirement 1.1 deckt das («am für E10
  bestimmten Eingang»). Spec 01, 16.28 nimmt `sftp` dafür ausdrücklich aus (entschieden von Fabian am 28.11.2026):
  am internen Netz des Archivs und zusätzlich am eigenen Netz von Traefik und Archiv, von aussen nur über den
  TCP-Router mit IP-Freigabe.
- Die `[offen]`-Marker in 1.6 (E10), 1.9 (E11), 5.8 (E13) und 9.1 (E12) tragen jetzt den Entscheid mit Datum.
- Rechte: Enum `Aktion` um A25 bis A29, `Rechtematrix` (Fussnote ¹ für `geschaeftsstelle` auch bei A28 und A29),
  `rechtematrix.json` mit Quelle «Spec 09, Req 15.1», `RechtematrixSpecTest` liest diese Spec als vierte Quelle und
  verlangt genau A25 bis A29. Die Rechte-Übersicht (Spec 06) zeigt die neuen Zeilen; in der Web-App gehören A25 und
  A27 zur Gruppe «lesen», A26 zu «erfassen», A28 und A29 zu «verwalten». Endpunkte mit diesen Rechten kommen mit
  27.6 (A27, A28) und Welle 28 und 29 (A25, A26, A29).
- Den Ordner `features/produktivimport/` mit der ersten Feature-Datei `@spec-09` legt Aufgabe 27.3 an
  (`scan-eingang.feature`); `SzenarienRest2Test` erfasst ihn (Shard 4, `@spec-09`; seit 25.12.2026, vorher `SzenarienRestTest`).

## Abgelehnte Optionen
- **OpenSSH mit `ChrootDirectory`:** braucht Root und Capabilities, verletzt die Härtung und die Compose-Policy (siehe Abschnitt 1).
- **Fremd-Image SFTPGo:** läuft ohne Root, bringt aber Weboberfläche, Datenbank und viele Funktionen, die abgeschaltet und geprüft werden müssten; zusätzlich Eintrag im Infra-Repo. Ein kleiner eigener Dienst mit MINA SSHD ist im Java-Stack testbar und wird von Dependabot gepflegt.
- **Neuer Token-Scope `upload`:** der Scope `import` deckt genau `POST /dokumente`; eine zweite Rolle mit fast gleichen Rechten vergrössert `EndpunktWaechterTest` und die Verwaltung ohne Gewinn.
- **Token im macOS-Schlüsselbund:** widerspricht tech.md Regel 7 (Token-Datei mit Rechten 600); bleibt eine spätere Option per eigenem Entscheid.
- **Eigene Regeltypen `NUMMERNFOLGE`, `MONATLICH` für die Vollständigkeit:** `FOLGE` und `ERWARTET` aus Spec 05 decken sie ab; ein zweites Regelsystem würde auseinanderlaufen.
- **Eigene Tabelle `mail_import`:** `mail_eingang` hält die Message-IDs schon; eine Spalte `herkunft` genügt.
- **Header `X-Archiv-Quelle`:** Formularfelder genügen und ändern weder Filter noch CORS.

## Open Points
- E6 (entschieden von Fabian am 30.11.2026 nach dem Spike 27.4): SFTP. Nötig ist nur das ältere Verfahren `ssh-rsa`; Bericht `docs/spikes/09-scanner-sftp.md`. Der Rückfall über den E-Mail-Eingang (28.11) entfällt.
- E7: **entschieden von Fabian am 28.11.2026** mit Variante B: Stichtag 01.01.2027, Bestand 2026 bis 31.01.2027 importiert. **Geändert 11.12.2026:** Stichtag und Go neu 18.12.2026; Bestandstermin unverändert. **Nachtrag 11.12.2026:** Ab dem 18.12. nehmen alle normalen Eingänge Belege jedes Datums an, auch ältere Belege und Nachzügler nach dem Bestandsimport; es gibt keine Datumssperre. Rechnungs- bzw. Belegdatum bestimmt das Geschäftsjahr; das Steuerjahr wird daraus vorbelegt und bleibt für begründete Korrekturen änderbar (Req 16.8). Die Abgrenzung gegenüber dem Bestand und die Behandlung am Jahreswechsel sind damit entschieden; OD-15 wird nicht vorgezogen.
- E8 (entschieden von Fabian am 28.11.2026): ja, private Zahlungsquittungen kommen als Anhang zum Beleg (Aktion `ANHANG`, Requirement 11.6).
- E9 (entschieden von Fabian am 28.11.2026): ja, Projektdokumente nur als freigegebene PDF (Quelle `<quelle-projekt>`).
- E10 (entschieden von Fabian am 01.12.2026): Variante (c), Tailnet über Heimserver-Relais. Die VPS veröffentlicht `SFTP_PORT` nur auf `127.0.0.1`; `tailscale serve --tcp` macht den Eingang im Tailnet erreichbar. Der Heimserver leitet über einen gehärteten systemd-Dienst an den als Variable konfigurierten Tailnet-DNS-Namen der VPS weiter. Nach dem Cutover entfällt die ufw- und nach erfolgreicher Prüfung die Cloud-Firewall-Regel für `SFTP_PORT`; die Compose-Policy erlaubt im Tailnet-Modus ausschliesslich `172.31.254.1/32` (Docker-Gateway, Nachweis oben). Die App-Compose bleibt ohne `ports:`; der Compose-Vertrag #848 und Workflow #864 liegen auf `main`. Der öffentliche Eingang bleibt bis zum Cutover bestehen; Reihenfolge und operativer Rollback stehen in Aufgabe 28.4. Die Quelladress-Sperre im SFTP-Dienst unterscheidet hinter Traefik keine Clients mehr; Schlüssel-Anmeldung und die globale Sitzungsgrenze bleiben Pflicht.
- E11 (entschieden von Fabian am 28.11.2026): Budget Stufe A +96 MiB und +0.1 CPU für den Dienst `sftp` (`mem_limit` 96m, Heap 48m, `cpus` 0.1), umgesetzt mit Aufgabe 28.3. Seit dem Entscheid Fabian vom 12.12.2026 gilt für beide Stufen ein Gesamtbudget von je 3040 MiB / 1.7 CPU inklusive Werkzeug-Dienst; der API-Dienst erhält 1024 MiB. Die Compose-Prüfung umfasst alle aktiven Dienste.
- E12 (entschieden von Fabian am 28.11.2026): ja, Dateinamen-Regeln dürfen Vorschlagsfelder mit Sicherheit 1.0 vorsetzen; der Mensch bestätigt wie bisher im Eingangskorb, ein Widerspruch zur OCR ergibt einen Hinweis (9.3); der Dateiname bleibt aus dem Prompt (Ergänzung zu Spec 01, 3.11 und 3.12).
- E13 (entschieden von Fabian am 28.11.2026): Seiten verworfener Dokumente bleiben im gesperrten Stapel-Original (ADR-018); die Alternative (Original nach der Entscheidung durch die Auszüge ersetzen) entfällt.
- Entscheid #731: Start mit Echtbelegen (Varianten A, B, C); bestimmt, wann und wo Welle 30 laufen darf. **Entschieden von Fabian am 28.11.2026: Variante B** – Welle 30 läuft auf der bestehenden VPS (Stufe B), nach den Gates aus Spec 01, Welle 31 (ADR-020; Leistungsmessung 31.6 ist seit Entscheid Fabian vom 11.12.2026 kein Gate mehr). Für beide Stufen gilt gemäss dem Entscheid vom 12.12.2026 ein Budget von 3040 MiB / 1.7 CPU inklusive Werkzeug-Dienst; der API-Dienst erhält 1024 MiB. Für Stufe B gilt zusätzlich Spec 01, 16.30.
- K6 feste Adresse oder DNS-Name; K7 Verfahren des Geräts (Spike 27.3); K8 `<papierbestand>`; K9 Gmail-Zugang; K11 Begründungen `<erwartete-luecken>` (Aufgabe 30.6). K10 ist mit der Bestandsaufnahme erledigt.

## Lokal vorbereitete Vorschläge (17.12.2026)

**Status: umgesetzt (Aufgaben 29.12 bis 29.14).** Der erste Einsatz mit echten Belegen bleibt Aufgabe 29.15 und
dem Gate 30.1 vorbehalten. Dieser Abschnitt gehört zu Requirement 17.

**Entscheide Fabian vom 17.12.2026 (#1484):**

| Frage | Entscheid |
| --- | --- |
| Umsetzen oder zuerst messen | Gleich umsetzen, nach dem Go für Stufe B; die Kostenmessung ist keine Voraussetzung. |
| Lokal erzeugter Vorschlag im produktiven Archiv | Ja; ADR-012, Nachtrag 17.12.2026. |
| «Bitte prüfen» | Nur unsichere Felder, mit derselben Schwelle wie beim Vorschlag des Archivs (17.6). |
| Mandanten | Technisch alle; genutzt wird der Weg nur mit einem Token vom Scope `import`. |

Echte Belege gehen auch auf diesem Weg erst nach dem Gate 30.1 ins Archiv. Entwicklung und Tests verwenden
synthetische Belege und warten nicht darauf.

**Entscheid Fabian, 28.12.2026 (Aufgabe 29.14):** Die lokale Vorschlagsauswertung verarbeitet echte Belege nur mit dem
gepackten Quarkus-Artefakt (`LaunchMode.NORMAL`, Profil `werkzeug`), mit verpflichtender externer Datenbankkonfiguration
und ohne Dev Services. Im Dev- und Testmodus lässt sie nur Bestände mit der ausdrücklichen Kennzeichnung
`archiv.vorschlag.datenbestand=synthetisch` zu; der Standard ist nicht gekennzeichnet und wird vor dem Zugriff auf
Dokumente abgelehnt. Die Entscheidung folgt dem Betriebsweg der lokalen Erstklassifizierung; das lokale Modell wird
für beide Werkzeuge ausschliesslich unter `127.0.0.1` angesprochen. Die Start- und Modellport-Prüfungen werden gemeinsam
genutzt. Der Modellport muss dem ausführenden Benutzer gehören; externe JVM-Steueroptionen blockieren beide Werkzeuge,
darunter Agenten, Debugging, Fehleraktionen, Attach/JMX und Klassenpfad- oder Modul-Patching. Golden-Lauf und Prompttexte
bleiben unverändert.

**Nachtrag Review #1881 (geändert 28.12.2026, entschieden von Fabian):** Die Vorbereitung ist kein gepackter Lauf:
Profil `lokal` richtet eine dauerhafte lokale PostgreSQL-Datenbank ein und legt darin den Mandanten an. Danach wird
die exportierte Konfiguration dieses Mandanten eingespielt; Belege werden nicht in die Vorbereitung übernommen.
Dieselbe Datenbank und Konfiguration verwenden die gepackten Werkzeuge im Profil `werkzeug` zum Auswerten und
Klassifizieren. PostgreSQL-Dev-Service wird durch die explizite JDBC-Adresse nicht gestartet; MinIO-Dev-Service wird
für die Mandantenanlage verwendet. Die geschützte lokale SmallRye-Konfigurationsquelle enthält die Zugangsdaten der
lokalen Datenbank. Es gibt keine Wegwerf-Datenbank und keinen zweiten Provisionierungsweg. `VorschlagKommando` prüft
den Modellport vor jeder Datei erneut und beendet den Lauf beim Eigentümerwechsel, bevor eine weitere Datei an das
Modell geht. Die gemeinsame JVM-Prüfung umfasst Agenten, Debugging, externe JVM-Fehleraktionen, Attach/JMX sowie
Klassenpfad- und Modul-Patching. Das Profil `werkzeug` setzt für OCR den lokalen Homebrew-Suchpfad.

**Upload-Kontingent (Entscheid Fabian 17.12.2026):** Für geprüfte Tokens mit Scope `import` gelten
standardmässig 200 Upload-Anfragen je Stunde statt 10. Das Bytekontingent von 1024 MB je Stunde,
die Mandantentrennung und die Webseiten-Sonderregel bleiben unverändert.

**Ausgangslage:** Beim Upload ruft `KiVorschlagHandler` nach der Verarbeitung das Modell einmal auf, höchstens mit einer
Nachfrage. Ohne KI-Freigabe des Mandanten reiht
`VerarbeitungSpeichern` keinen Auftrag `KI_VORSCHLAG` ein und das Dokument kommt ohne Vorschlag in den Eingangskorb. `POST /dokumente` nimmt
`hinweis`, `art` und `klassifikationen` an, aber keine Feldwerte. Der Weg ohne KI ist heute die Generator-Schnittstelle
(Spec 01, Requirement 11); sie archiviert direkt und passt darum nicht für ausgelesene Belege.

**Ablauf:**
1. Der Inhaber exportiert die Konfigurationsdatei seines Mandanten und spielt sie in die lokale Instanz ein (siehe
   «Lokale Instanz»).
2. Das gepackte JAR im Profil `werkzeug` liest den Ordner mit OCR und LM Studio aus, mit denselben Klassen für Text,
   Swiss QR Code, Prompt und Antwortschema wie im Betrieb. Echte Belege sind nur in diesem gepackten Profil zulässig;
   Profil `lokal` und Dev-/Teststarts bleiben synthetischen Daten vorbehalten. Ein eigener Extraktor wird nicht gebaut.
   Das Kommando legt lokal keine Dokumente an.
3. Es schreibt je Original eine Vorschlagsdatei daneben. Sie enthält den **Rohvorschlag**, also die Antwort des Modells
   nach der Schemaprüfung und vor der Nachbearbeitung, im Format unten.
4. Das Import-Werkzeug (`tools/drive_import`, neue Betriebsart) lädt Original und Vorschlag hoch. Auswertung und Upload
   sind getrennt, damit Fabian das Ergebnis vorher ansehen kann.
5. Das Archiv verarbeitet das Original vollständig selbst, bearbeitet den Rohvorschlag einmal nach und legt das Dokument
   in den Eingangskorb.

**Lokale Instanz:** Der Mandant wird lokal mit dem bestehenden Kommando angelegt. `konfiguration einspielen` lehnt heute
eine Datei ab, deren `kiFreigegeben` (Spec 05, 6.6) oder deren Basisversion (Spec 05, 6.4) vom Stand der Instanz abweicht.
Beides trifft auf einen neu angelegten lokalen Mandanten zu. Im Profil `lokal`, und nur dort, nimmt das Admin-Kommando
eine Datei mit beliebiger Basisversion an, lässt die Freigabe der Instanz unverändert und nennt beides in der Ausgabe;
eine neue lokale Version entsteht nur, wenn sich der Inhalt ändert (Rundlauf nach Spec 05, 6.5). Alle übrigen Prüfungen
bleiben. Die API und alle
anderen Profile lehnen wie bisher ab. Diese gelockerte Annahme gilt nur im Profil `lokal`; im Betrieb prüft `konfiguration einspielen` streng.
`vorschlag auswerten` läuft ausschliesslich im gepackten JAR mit Profil `werkzeug` und `LaunchMode.NORMAL`. Es läuft für
freigegebene und nicht freigegebene Mandanten gleich, weil es nur Dateien schreibt. Eine Abnahme oder ein Verweis
darauf entsteht dabei nie, und `ki-freigeben` gehört nicht zum Ablauf. Korrekturbeispiele (Spec 01, 7.9) werden nicht
exportiert; die lokale Auswertung läuft ohne sie. Im Profil `lokal` werden
neben der exportierten Konfiguration ausschliesslich synthetische Belege verarbeitet.

**Format:** Formularteil `vorschlag` (JSON, höchstens 64 KiB) mit `format` = `urinet-vorschlag-v1`, `sha256`, `modell`
(nur Anzeige, begrenzte Länge) und `felder` als Zuordnung Feldname zu `wert` und `sicherheit`. Die Prüfung hat
zwei Stufen:

| Stufe | Geprüft wird | Bei einem Verstoss |
| --- | --- | --- |
| Festes Format beim Upload, unabhängig vom Mandanten | Eigenschaften der Hülle; feste Feldnamen des Antwortschemas sowie `zusatz.<code>` und `klassifikationen.<code>` nach Namensmuster; Datentyp der festen Felder; Sicherheit 0 bis 1; Längen und Anzahl | 422 `VORSCHLAG_UNGUELTIG`, nichts angelegt |
| Konfiguration bei der Nachbearbeitung, mit dem Stand zu diesem Zeitpunkt | Art, Zusatzfeld, Klassifikation und Werte sind aktiv und für die KI vorgesehen, der Typ des Zusatzfelds passt | nur dieses Feld ist «kein Vorschlag» |

So scheitert ein Upload nicht, wenn ein Feld zwischen Export und Import entfernt oder deaktiviert wurde. `wert` und
`sicherheit` dürfen fehlen oder `null` sein; eine fehlende Sicherheit gilt als 0 (wie in `Rohvorschlag`). Vertraulichkeit
übernimmt das Archiv wie heute nie vom Modell, sondern aus der Art.

**Abbildung der Modellantwort auf das Format:**

| Modellantwort | Vorschlagsdatei |
| --- | --- |
| Feld und gleichnamiger Eintrag in `sicherheit` | `wert` und `sicherheit` unter demselben Feldnamen |
| `partnerUid`, `partnerIban`, `partnerEmail`, `qrReferenz`, `tags` | nur `wert`; eine `sicherheit` ist ein Formatfehler |
| Zusatzfelder und Klassifikationen | `zusatz.<code>` und `klassifikationen.<code>` mit `wert` und `sicherheit` |
| `steuerVorschlaege` | entfällt; das Kommando verwendet dieselbe Schemabildung wie das Archiv, übergibt ihr aber immer eine leere Liste von Steuerkategorien (bewusste Abweichung, 17.8), das Modell liefert sie also nicht |
| Wert `null` | Feld mit `wert` = `null` oder weggelassen, gleichbedeutend |
| `sicherheit` als Text, auch als leerer Text | Formatfehler |

Andere Verluste gibt es nicht: Aus der Datei entsteht im Archiv derselbe `Rohvorschlag` wie aus der Modellantwort. Ein
Test vergleicht beide, auch für einen Mandanten mit aktiven Steuerkategorien.

**Verarbeitung:** Der geprüfte Vorschlag wird mit dem Dokument in den Spalten `lokaler_vorschlag` und `lokales_modell`
gespeichert (Changeset 232), nie in der Nutzlast eines Auftrags. `KiVorschlagHandler` liest Text und Swiss QR Code wie
heute und wendet den Rohvorschlag über `MetadatenExtraktion.lokalVorschlagen` und `VorschlagNachbearbeitung` ohne
`KiPort` an; danach folgt der `DateinamenAbgleich`. `ki_verbrauch` erhält keinen Eintrag. `VerarbeitungSpeichern` reiht
bei einem mitgelieferten Vorschlag den Auftrag auch ohne KI-Freigabe ein; ohne mitgelieferten Vorschlag bleibt das
bisherige Verhalten unverändert.

**Fehler und Wiederholung:** Status- und Versionsschutz des `KiVorschlagHandler` gelten unverändert: Hat ein Benutzer das
Dokument inzwischen geändert oder bestätigt, trägt der Handler nichts ein. Ein Fehlversuch verwendet beim nächsten Versuch
denselben gespeicherten Rohvorschlag. Nach dem letzten Fehlversuch geht das Dokument wie heute ohne Vorschlag in den
Eingangskorb, auch mit `pdfa_fehlt`; der Rohvorschlag bleibt gespeichert, wird aber nicht von selbst nochmals angewendet.
Scheitert schon die Verarbeitung davor, steht das Dokument auf `FEHLER`; nach einer erneuten Verarbeitung wird der
gespeicherte Rohvorschlag verwendet.

**Partner:** Heute behält `DateinamenAbgleich` UID, IBAN und E-Mail der KI, auch wenn der Name aus dem Dateinamen kommt,
und `KiVorschlagSpeichern` gleicht alle vier Angaben ab. Bei einem mitgelieferten Vorschlag stammen die vier Angaben
zusammen aus einer Quelle (17.5); Angaben der tieferen Quellen fallen weg. Ohne mitgelieferten Vorschlag bleibt es wie heute.

**Herkunft:** Am Dokument steht, dass der Vorschlag lokal vorbereitet ist, samt Modellname; darauf beruhen Anzeige und
getrennte Korrekturquote (17.6, 17.7). Je Feld trägt `herkunft` den Wert `LOKAL`, wenn der Wert aus dem Rohvorschlag
stammt, und `DATEINAME` wie heute. Für Werte aus dem Swiss QR Code trägt `herkunft` heute nichts ein; `QR` kommt mit
Spec 14. Wird vorher umgesetzt, bleibt das Feld ohne Angabe, nie mit `LOKAL`. Massgebend ist der tatsächlich übernommene
Wert.

**Rangfolge und Gegenbeispiele für die Tests:**

| Fall | Ergebnis |
| --- | --- |
| Partner im Dateinamen, im QR-Code und im Vorschlag verschieden | Name aus dem Dateinamen, `herkunft` `DATEINAME`; UID, IBAN und E-Mail aus QR-Code und Vorschlag entfallen, der Abgleich verknüpft keinen anderen Kontakt |
| Partner im QR-Code und im Vorschlag verschieden | Name und IBAN aus dem QR-Code, UID und E-Mail des Vorschlags entfallen |
| Betrag im QR-Code und im Vorschlag verschieden | Betrag aus dem QR-Code, Sicherheit 1.0 |
| Art seit dem Export deaktiviert | keine Art, Sicherheit 0; Zusatzfelder und Klassifikationen entfallen, übrige Felder bleiben |
| Zusatzfeld seit dem Export entfernt | dieses Feld fehlt, Upload angenommen |
| Unbekannte Eigenschaft in der Hülle | Upload abgelehnt, nichts angelegt |
| Sicherheit fehlt | Feld «bitte prüfen» |
| Datei schon vorhanden | `DUBLETTE`, Vorschlag verfällt, bestehendes Dokument unverändert |
| PDF ohne PDF/A-Fassung | Eingangskorb mit `pdfa_fehlt` und Vorschlag, ohne QR-Werte |
| Verarbeitung endgültig gescheitert | `FEHLER`, Vorschlag bleibt für die erneute Verarbeitung |
| Übernahme des Vorschlags endgültig gescheitert, mit und ohne `pdfa_fehlt` | Eingangskorb ohne Vorschlag |
| Benutzer ändert das Dokument vor der Übernahme | Änderung bleibt, Vorschlag wird nicht eingetragen |
| Mandant mit aktiven Steuerkategorien | Vorschlag ohne Steuervorschläge, übrige Felder vollständig |

**Ausgaben des Werkzeugs:** Der Bericht des bestehenden Drive-Imports nennt Pfade. Die neue Betriebsart nennt nur
laufende Nummer, Status und Fehlercode; die Zuordnung der Nummer zur Datei steht in einer lokalen Protokolldatei mit
Rechten 600.

**Vertrauen:** Der Vorschlag ist eine Eingabe von aussen. Das Token vom Scope `import` erhält damit kein neues Recht:
Es kann weder bestätigen noch archivieren, und die Werte erscheinen nur als Vorschlag. Texte werden wie andere
Eingaben begrenzt und nur als Text dargestellt.

**Qualität:** Auf den Macs steht Gemma 4 26B zur Verfügung, im Betrieb läuft Gemma 4 31B. Die Abnahme nach Spec 01
gilt nur für den Betriebsstand und darf nicht auf das lokale Modell übertragen werden. Markiert werden nur Felder unter
der Schwelle (17.6); ein falscher Wert mit hoher Sicherheit fällt darum nur durch die Herkunft «lokal vorbereitet» und
die Durchsicht beim Bestätigen auf. Darum vergleicht Aufgabe 29.15 vor dem ersten echten Einsatz beide Modelle mit
synthetischen Belegen aus `tools/golden_synth` und zählt dabei die falschen Werte über der Schwelle; der
zurückgehaltene Teil des Golden-Datensatzes bleibt ausgeschlossen (ADR-012).

**Was weiter Kosten verursacht:** Einbettungen für die Suche, Chat, Wissensbasis und der Steuer-Nachlauf laufen
unverändert über Infomaniak. Steuervorschläge sind im Format v1 nicht enthalten.

**Nutzen, vorläufig geschätzt:** Mit CHF 0.75 je Million Ausgabe-Tokens (Preisliste 08.11.2026, exkl. MWST) für alle
Tokens und angenommenen 5'000 bis 10'000 Tokens je Beleg kosten 1'000 Belege CHF 3.75 bis 7.50. Gemessen ist das nicht.
Die Tokens je Aufruf und Mandant speichert das Archiv bereits (Spec 01, 7.8); damit lässt sich der Nutzen später
belegen.

**Folgeänderungen mit der Umsetzung (29.12, 29.13):** ADR-006 (dritter Weg neben
Vorschlag des Archivs und Generatoren), Spec 01, 2.5, 7.1 und 7.7, OpenAPI-Beschreibung, Benutzeranleitung und
Bedrohungsmodell.

**Abgelehnte Alternativen:**
- **Generator-Schnittstelle mit ausgelesenen Werten:** archiviert ohne Bestätigung; ein Lesefehler wäre bis zum Ende
  der Aufbewahrungsfrist gesperrt.
- **Archiv ruft ein Modell auf dem Mac auf:** das Archiv hinge von einem privaten Gerät ab und bräuchte einen Weg ins
  Heimnetz.
- **PDF/A und Volltext lokal erzeugen und mitliefern:** das Archiv könnte die Fassung nicht mehr selbst verantworten.

## Klassifizierung lokal zuerst (26.12.2026)
**Status: teilweise umgesetzt.** Die Aufgaben 56.2 bis 56.6 sind erledigt. Kennzahlen und 24-Stunden-Alarm sind im Code
vorhanden; der vollständige Nachweis von Aufgabe 56.7 und die Abnahme von Aufgabe 56.8 sind noch offen.
Mandantenmodus, Bereitstellung, Werkzeug und Kern der Klassifizierungs-API sind im Code vorhanden. Dieser Abschnitt
gehört zu Requirement 18. Die Werte unten folgen den Entscheiden OD-L1 bis OD-L10 (Aufgabe 56.1, alle Empfehlungen
übernommen).

**Entscheide Fabian vom 26.12.2026:**

| Frage | Entscheid |
| --- | --- |
| Wo läuft die Erstklassifizierung | Für alle Eingänge auf Fabians Mac mit LM Studio |
| Wer baut die Verbindung auf | Der Mac holt ab (Pull) und schreibt zurück; das Archiv ruft LM Studio nie auf (ADR-012) |
| Mac aus oder nicht erreichbar | Dokument bleibt ohne Vorschlag im Eingangskorb; kein automatischer Online-Fallback |
| Online-Fallback | Bestehende KI des Archivs bei Infomaniak (Spec 01, 16.7), kein anderer Anbieter |
| Auslösung | Knopf «Online-Vorschlag anfordern» im Eingangskorb, auch bei lokalem Vorschlag; nur bei KI-Freigabe |
| Ergebnis | Online-Vorschlag ersetzt den lokalen; Herkunft sichtbar; Bestätigung durch einen Menschen unverändert |

**Warum ein neues Requirement statt einer Erweiterung von Requirement 17:** Requirement 17 beschreibt einen Upload mit
mitgeliefertem Vorschlag aus einem Ordner auf dem Mac, ausgelöst von Hand, mit Token vom Scope `import`. Requirement 18
ändert dagegen das Standardverhalten des Archivs für Dokumente, die bereits im Archiv liegen: Das Archiv hält den
Modellaufruf zurück, stellt Dokumente bereit, sperrt sie und nimmt einen Vorschlag nachträglich an. Das braucht eigene
Endpunkte, ein eigenes Token-Recht, eine Sperre und einen Mandanten-Schalter. Gemeinsam sind nur Format, Prüfung,
Nachbearbeitung und Anzeige; diese übernimmt Requirement 18 durch Verweis auf 17.1 bis 17.7, damit es eine einzige
Definition gibt. Requirement 17 bleibt daneben für den Bestandsimport nutzbar.

**Ausgangslage:** `VerarbeitungSpeichern` reiht nach der Verarbeitung `KI_VORSCHLAG` ein, sofern die KI freigegeben
ist; `KiVorschlagHandler` ruft `KiPort` auf. Mit Requirement 17 kann ein Rohvorschlag am Dokument gespeichert und von
`VorschlagNachbearbeitung` ohne Modellaufruf angewendet werden. «KI-Vorschlag neu anfordern» (Spec 01, 8.15,
Aufgabe 55.1) steht nur ohne oder mit unvollständigem Vorschlag zur Verfügung.

**Ablauf (Mandant mit «lokal zuerst»):**
1. Ein Eingang legt ein Dokument an; die Verarbeitung (Prüfsumme, Dublette, PDF/A, Volltext, Vorschau, Swiss QR Code,
   Dateinamen-Regel) läuft unverändert.
2. `VerarbeitungSpeichern` reiht statt `KI_VORSCHLAG` nichts ein und setzt am Dokument den Zustand «bereitgestellt
   für lokale Klassifizierung» mit Zeitpunkt. Das Dokument erscheint im Eingangskorb mit «wartet auf lokalen
   Vorschlag».
3. Das Werkzeug auf dem Mac fragt das Archiv im festen Intervall (Standard 2 Minuten, konfigurierbar; OD-L4) nach
   bereitgestellten Dokumenten und erhält für höchstens 5 Dokumente je Abholung je eine Sperre mit Kennung und Ablauf
   nach 10 Minuten (OD-L5), als Eingaben für den Prompt den Volltext und die Werte des Swiss QR Code des Archivs,
   Seitenbilder nur beim Bildweg und nie das Original (OD-L7), sowie die Kennung von Prompt-Version, Schemaversion und
   Konfigurationsstand.
4. Die lokale Instanz (Profil `lokal`, ADR-012) baut daraus mit denselben Klassen wie das Archiv Prompt und
   Antwortschema (wie 17.8) und ruft LM Studio unter `127.0.0.1` auf.
5. Das Werkzeug schreibt den Rohvorschlag im Format `urinet-vorschlag-v1` (Abschnitt «Lokal vorbereitete Vorschläge»)
   mit Sperrkennung zurück und löscht die abgeholten Daten sofort, auch nach einem Fehler (OD-L8).
6. Das Archiv prüft Sperre, Zustand und Format, speichert den Rohvorschlag am Dokument und reiht einen Auftrag ein,
   der ihn wie bei Requirement 17 über `VorschlagNachbearbeitung` anwendet. Kontakt-ID und Partnername werden dabei
   nur gemeinsam ersetzt, wenn der bisherige Kontakt aus einem KI-Vorschlag stammt oder beide Felder noch leer sind.
   Danach zeigt der Eingangskorb den Vorschlag mit Herkunft «lokal vorbereitet».
7. Ein Mensch bestätigt, korrigiert oder fordert mit «Online-Vorschlag anfordern» einen Vorschlag der KI des Archivs
   an.

**Endpunkte:**

| Methode | Pfad | Zweck | Antworten |
| --- | --- | --- | --- |
| POST | `/api/v1/klassifizierung/abholen` | bis zu 5 bereitgestellte Dokumente sperren und mit Eingaben liefern | 200 (auch leer), 400 `ANFRAGE_UNGUELTIG`, 401, 403, 413, 429 `ZU_VIELE_ANFRAGEN` |
| GET | `/api/v1/klassifizierung/{sperre}/seiten/{nr}` | gerenderte Seite für den Bildweg, nur mit gültiger Sperre und nur beim Bildweg (OD-L7), höchstens bis `archiv.ki.render-seiten-max`; `letzte` liefert bei längeren Dokumenten zusätzlich die letzte Seite, wie beim Online-Weg | 200, 400 `ANFRAGE_UNGUELTIG`, 401, 403, 404 `NICHT_GEFUNDEN`, 409 `SPERRE_UNGUELTIG`, 413, 429 `ZU_VIELE_ANFRAGEN` |
| PUT | `/api/v1/klassifizierung/{sperre}/vorschlag` | Rohvorschlag zurückschreiben | 202, 400 `ANFRAGE_UNGUELTIG`, 401, 403, 409 `SPERRE_UNGUELTIG` / `DOKUMENT_GEAENDERT` / `VERSION_ABWEICHEND`, 413, 422 `VORSCHLAG_UNGUELTIG`, 429 `ZU_VIELE_ANFRAGEN` |
| DELETE | `/api/v1/klassifizierung/{sperre}` | Sperre freigeben, z. B. wenn LM Studio nicht antwortet; `?ohneErgebnis=true` kennzeichnet ein erfolgloses Modellresultat für OD-L5 | 204, 401, 403, 404 `NICHT_GEFUNDEN`, 413, 429 `ZU_VIELE_ANFRAGEN` |
| POST | `/api/v1/eingangskorb/{id}/lokale-klassifizierung-zuruecksetzen` | Klassifizierung im Zustand `OHNE_ERGEBNIS` mit A10 zurücksetzen; bei offenem oder laufendem Online-Auftrag ausgeschlossen; protokolliert als `WIEDERHOLEN` | 204, 403, 404 |

Je Klassifizierungstoken gelten gleichzeitig höchstens fünf offene Sperren, auch über mehrere Abholungen hinweg.
Abholungen werden pro Token auf sechs je Minute begrenzt; das Limit zählt auch leere Antworten. Der Standard liegt über
dem üblichen Takt von einer Abholung alle zwei Minuten und erlaubt einzelne Wiederholungen, begrenzt aber schnelle
Serien. Der konfigurierte Instanzwert `archiv.klassifizierung.abholungen-pro-minute` darf nicht kleiner als 1 sein.
Das Archiv speichert nur Zeitpunkte der letzten Minute zur Durchsetzung; die Tabellenzeilen enthalten keine
Dokumentdaten. Wird die Grenze erreicht, antwortet der Abhol-Endpunkt mit einer leeren Liste.

Zurücksetzen ist nur für ein Dokument mit mindestens drei Freigaben nach `OHNE_ERGEBNIS` zulässig und setzt diese
Freigaben zurück, damit es erneut abgeholt werden kann. Abgelaufene Sperren zählen nicht. Eine laufende Online-
Anforderung schliesst Zurücksetzen aus. Das Dokument muss im aktuellen Mandanten und weiterhin im Eingangskorb liegen;
sonst antwortet das Archiv mit 404. Die Aktion verlangt A10, prüft zuerst die Sichtbarkeit und protokolliert nur
Kennung und Dokument-ID.

**Nachtrag (B18, Entscheid Fabian am 27.12.2026):** Ein Zeitüberschreiten des lokalen Modells gibt die Sperre mit
`ohneErgebnis=false` frei und zählt nicht zur Grenze von drei Fehlversuchen. Auch eine nicht mehr rechtzeitig
freigegebene und deshalb abgelaufene Sperre zählt nicht; nur eine ausdrückliche Freigabe mit `OHNE_ERGEBNIS` wird
gezählt. Vor jeder Klassifizierung prüft das Werkzeug, ob die verbleibende Zeit für die konfigurierte Modell- und
Renderfrist ausreicht; andernfalls gibt es diese und alle übrigen Sperren frei, ohne das Modell aufzurufen. Die Abholung
sortiert nach der Anzahl früherer Sperren/Abholungen aufsteigend, bei Gleichstand nach Bereitstellungszeit. Nach einem
Ablauf oder einer vom Archiv als `SPERRE_UNGUELTIG` abgelehnten Sperre fährt das Werkzeug mit dem nächsten Dokument
fort.

Die Abholung verlangt `X-Archiv-Erwarteter-Mandant`. Das Archiv vergleicht diesen blossen Abgleichswert mit dem
Mandanten aus dem verifizierten Token; er bestimmt nie den Mandanten. Bei Abweichung wird vor der Abholung mit 403
abgebrochen und die Ablehnung getrennt von der Anfrage-Transaktion mit Tokenkennung und Fehlercode protokolliert.
Abgewiesene Rückschreibungen sowie abgelaufene Sperren werden ebenso nur mit Kennungen und Fehlercode protokolliert.
Der Tailnet-Routenfilter protokolliert verweigerte Zugriffe mit festen Ereignis- und Grundkennungen, ohne Pfad,
Anfrage-Header oder Inhalte.
Die Antwort begrenzt den Volltext mit derselben `ErfassungPrompt.gekuerzt`-Funktion und damit derselben Grenze von
12'000 Zeichen wie den Modellprompt. Der Pfadfilter lässt nur die definierten Klassifizierungsrouten durch.

Neue Fehlercodes: 409 `SPERRE_UNGUELTIG` (abgelaufen, aufgehoben, fremdes Token), 409 `DOKUMENT_GEAENDERT` (Zustand
nach 18.6), 409 `VERSION_ABWEICHEND` (abweichende Prompt- oder Schemaversion, OD-L6). Sie kommen mit Aufgabe 56.3
in Spec 01, design.md, «Error Handling».

Der bestehende Endpunkt `POST /api/v1/dokumente/{id}/ki-vorschlag` (Spec 01, 8.15) bleibt der Weg für den
Online-Vorschlag. Neu ist er auch bei einem lokal vorbereiteten Vorschlag zulässig; die Anzeige im Eingangskorb heisst
«Online-Vorschlag anfordern». Der Auftrag `KI_VORSCHLAG` ruft dann `KiPort` (Infomaniak) auf, auch in einem Mandanten
mit «lokal zuerst», hebt eine offene Sperre auf und überschreibt nur Felder, die kein Benutzer bestätigt oder geändert
hat. Die Herkunft wechselt auf «online»; der lokale Rohvorschlag bleibt für Auswertungen gespeichert.
Die Gesamt-Herkunft liegt separat unter `vorschlagHerkunft`; Leser erkennen für bestehende Einträge weiterhin auch
`herkunft.vorschlag`. Feldbezogene Herkünfte bleiben in `herkunft`.
Anforderung und Aufhebung offener Klassifizierungssperren erfolgen in derselben Transaktion; solange der
Online-Auftrag offen ist oder läuft, wird das Dokument nicht erneut zur lokalen Klassifizierung abgeholt.
Eine Benutzeränderung, während der Online-Auftrag wartet oder läuft, verwirft den Online-Vorschlag nicht (18.14,
Entscheid Fabian 27.12.2026): Der Auftrag trägt `dokumentVersion`, bindet sich aber nicht daran. Weicht die Version
vor dem Aufruf ab, ruft `KiVorschlagHandler` Infomaniak trotzdem auf und speichert mit der geladenen Version; weicht
sie erst beim Speichern ab, lädt er das Dokument neu und speichert einmal mit dessen Version, solange es nicht
bestätigt ist. Der Feldschutz bleibt die Grenze, wie beim lokalen Vorschlag (18.3). Andere Aufträge mit
`dokumentVersion` (Spec 01, 8.15) verwerfen den Vorschlag weiterhin.

**Datenmodell:** Changeset 251 ergänzt den Zeitpunkt der Bereitstellung, 252 die QR-Daten, 253 die Sperrtabelle und 254
den Sperrstatus `OHNE_ERGEBNIS`. Changeset 256 ergänzt den Zeitpunkt des lokalen Vorschlags und die Versuchsstand-View;
259 ändert diese View so, dass abgelaufene Sperren nicht als erfolglose Versuche zählen. Changeset 260 ergänzt die
Abholungszeitpunkte je Token für die konfigurierte Abholgrenze pro Minute (Standard: sechs). Die Tabelle
`klassifizierung_sperre` bindet Sperren an Dokument und Token, speichert Kennung, Ablauf und Status und erzwingt
höchstens eine offene Sperre je Dokument. Der Mandantenmodus «Erstklassifizierung» (`online` / `lokal-zuerst`,
Standard `online`, umschaltbar nur durch `inhaber`; OD-L1) ist eine Mandanten-Einstellung im Inventar von Spec 06,
design.md.

**Umsetzung Aufgabe 56.2 (Changeset 251):** `dokument.lokal_bereitgestellt_am` belegt den Zeitpunkt, ab dem ein
verarbeitetes Dokument im Mandantenmodus «lokal zuerst» ohne mitgelieferten Vorschlag bereitsteht. Der Status bleibt
`EINGANGSKORB`; ein eigener Statuswert wird dafür nicht eingeführt. Der Modus liegt als versionierte
Mandanten-Einstellung `erstklassifizierung.modus` vor; ein fehlender Wert wirkt wie `online`. Bei «lokal zuerst» wird
für Dokumente ohne Vorschlag kein Auftrag `KI_VORSCHLAG` eingereiht. Der Online-Pfad, Generator-Dokumente und Uploads
mit mitgeliefertem Vorschlag bleiben unverändert. Der Worker liest in diesem Pfad den Swiss QR Code direkt aus der
PDF/A und ohne Modellaufruf; die normalisierten Felder `qr` und `qrCode` werden im bestehenden Format in
`dokument.qr_daten` (Changeset 252) gespeichert. So stehen sie für 18.3 bereit, ohne einen KI-Vorschlag vorzutäuschen.

**Entscheid Fabian vom 27.12.2026 (Folge 56.6):** `dokument.qr_daten` mit Zahlungsempfänger bleibt gespeichert.
Bestehende Dokumente, deren gespeicherte QR-Daten noch keinen Zahlungsempfänger enthalten, werden einmalig und
wiederholbar aus ihrer gespeicherten PDF/A nachberechnet. Das Kommando `archiv qr-empfaenger nachtragen <mandant>`
liest die PDF/A erneut, prüft ihre SHA-256-Prüfsumme und ergänzt die QR-Daten nur, wenn Version und fehlender
Empfänger unverändert sind. Es ruft kein Sprachmodell auf; Ausgabe und Fehlertexte enthalten keine QR-Werte. Ein einzelnes
defektes Dokument (Schlüssel unbekannt oder abweichend, Prüfsumme abweichend, PDF/A fehlt, Darstellung scheitert
an Werkzeug, Zeit oder Grenzen) wird übersprungen, als «nicht lesbar» gezählt und lässt den Lauf mit Exit 1 enden.
Störungen der Instanz (Platte, Netz, Objektspeicher, Werkzeugdienst nicht erreichbar) brechen mit Exit 3 ab.
Dokumente mit offenem oder laufendem `KI_VORSCHLAG`-Auftrag oder offener `klassifizierung_sperre` bleiben aussen vor. Das Arbeitsverzeichnis ist `archiv.qr-empfaenger.arbeitsverzeichnis`
(Standard `${archiv.arbeit.verzeichnis}/qr-empfaenger`, im Container das Volume «arbeit»); Bedienung in
[docs/betrieb/qr-empfaenger-nachtragen.md](../../../docs/betrieb/qr-empfaenger-nachtragen.md).

**Zustände eines Dokuments im Eingangskorb (nur «lokal zuerst»):**

| Zustand | Übergang |
| --- | --- |
| bereitgestellt, ohne Vorschlag | → gesperrt (Abholen); → online (Knopf); → bestätigt oder verworfen |
| gesperrt | → bereitgestellt (Ablauf oder Freigabe der Sperre); → lokaler Vorschlag (Zurückschreiben); → online (Knopf, Sperre aufgehoben) |
| lokaler Vorschlag | → online (Knopf); → bestätigt oder verworfen |
| online | → bestätigt oder verworfen; erneutes Anfordern wie Spec 01, 8.15 gedrosselt |

Eine Sperre wird nicht verlängert. Nach insgesamt drei ausdrücklichen Freigaben nach `OHNE_ERGEBNIS` stellt das Archiv
das Dokument nicht mehr bereit; abgelaufene Sperren und Zeitüberschreitungen zählen nicht. Es bleibt im Status
`EINGANGSKORB` und wird in der Karte als «lokal ohne Ergebnis – Online-Vorschlag möglich» gekennzeichnet.
«Online-Vorschlag anfordern», Bestätigen und Verwerfen bleiben möglich (OD-L5). Inhaber und Geschäftsstelle können
mit A10 zurücksetzen, sofern kein Online-Auftrag offen oder laufend ist.

Das gepackte Werkzeug läuft im eigenen Profil `werkzeug` und nur in `LaunchMode.NORMAL`; Dev-Modus und alle anderen
Profile bleiben für die lokale Klassifizierung gesperrt. Der Prozess läuft als `archiv`-Kommando ohne HTTP-Server,
OIDC oder Scheduler. Datenbankadresse und Zugangsdaten kommen aus einer geschützten externen Konfigurationsquelle;
LM Studio bleibt auf `127.0.0.1`. In `DEVELOPMENT` und `TEST` wird ein produktives Token oder eine nichtlokale
Archivadresse abgewiesen. Vor jeder Abholung prüft das Werkzeug mit `lsof`, dass der Listener am Modellport dem
angemeldeten Benutzerkonto gehört; bei fehlender oder fremder Zuordnung fragt es nichts ab und meldet nur den Fehler,
ohne Adressen oder andere Werte auszugeben.

**Sicherheitsfolgen:**
- **Neuer Datenabfluss.** Bisher verliessen Dokumentdaten das Archiv nur zu Infomaniak (Schweiz) und als verschlüsselte
  Sicherung. Neu gehen Volltext, Werte des Swiss QR Code und beim Bildweg Seitenbilder aller neuen Belege auf einen Mac, nie das
  Original. Spec 01, 16.7 und 16.20,
  ADR-012 und `tech.md`, Regel 6, erhalten mit Aufgabe 56.2 eine weitere Ausnahme: Daten eines Mandanten mit «lokal
  zuerst» dürfen zur Klassifizierung auf das Gerät des Inhabers abgeholt werden. Das Gerät darf auch ausserhalb der
  Schweiz sein (Spec 16, Tailnet-Weg ist standortunabhängig), weil die Daten nur auf dem eigenen verschlüsselten Gerät
  verarbeitet werden und über das Tailnet gehen; das wird in der Verfahrensbeschreibung festgehalten (OD-L9).
- **Token-Diebstahl.** Ein entwendetes Token erlaubt das Lesen aller neuen, unbestätigten Belege des Mandanten, auch
  der Stufe `PERSONAL` (Spec 01, 2.21), und das Einschleusen falscher Vorschläge. Gegenmittel: eigener Scope ohne
  weitere Rechte `klassifizieren` (OD-L2), nur über das Tailnet, öffentlich 401 (OD-L3), Ablaufdatum Pflicht
  (höchstens ein Jahr), Ausstellung nur durch `inhaber` mit Passkey-Step-up wie bei Spec 15, Zugriffsprotokoll (18.11),
  höchstens 5 Dokumente pro Abholung (OD-L5). Ein falscher Vorschlag bleibt ein Vorschlag (18.16).
- **Prompt-Injection.** Der Belegtext ist Eingabe für das lokale Modell wie für das Online-Modell; das Antwortschema und
  die Prüfung nach 17.2 begrenzen die Wirkung auf Feldwerte. Der Mensch bestätigt.
- **Mandantentrennung.** Das Token ist an einen Mandanten gebunden; Abholen, Seiten und Zurückschreiben prüfen den
  Mandanten der Sperre. Für jeden Mandanten braucht das Werkzeug ein eigenes Token.
- **Keine Verbindung zum Mac.** Das Archiv kennt keine Adresse des Macs, und es gibt keinen Weg ins Heimnetz; die
  abgelehnte Alternative «Archiv ruft ein Modell auf dem Mac auf» (Requirement 17) bleibt abgelehnt.
- **Liegenbleiben.** Ohne Mac bleibt der Eingangskorb voll, aber nichts geht verloren; die Kennzahl «älteste
  Wartezeit» (18.15) macht das sichtbar. Ist das älteste wartende Dokument älter als 24 Stunden, löst das Archiv einen
  App-Alarm aus (OD-L10).

**Werkzeug auf dem Mac:** Neue Betriebsart des Kommandos aus Aufgabe 29.14 in der lokalen Instanz, gestartet als
Benutzerdienst (launchd) unter dem eigenen Benutzerkonto nach 17.11. Es nutzt die Konfiguration des Mandanten wie
29.14 (Export und Einspielen im Profil `lokal`). Weicht deren Stand vom Archiv ab, nimmt das Archiv den Vorschlag
trotzdem an und bearbeitet ihn mit dem aktuellen Stand nach wie 17.2; weicht die Prompt- oder Schemaversion (Code) ab,
antwortet es mit 409 `VERSION_ABWEICHEND`, und das Werkzeug muss aktualisiert werden (OD-L6). Abgeholte Daten hält das
Werkzeug nur im Arbeitsspeicher bzw. in einem temporären Verzeichnis mit Rechten 700 im verschlüsselten, für Agenten
nicht lesbaren Benutzerkonto (17.11) und löscht sie sofort nach dem Zurückschreiben oder Freigeben, auch nach einem
Fehler; das Protokoll enthält keine Inhalte (OD-L8). LM Studio wird nur unter `127.0.0.1` angesprochen. Ist LM Studio nicht bereit, gibt das Werkzeug die Sperren frei und
versucht es beim nächsten Durchgang wieder.

**Hinweis für Aufgabe 56.3:** Der Abhol-Endpunkt prüft den aktuellen Mandantenmodus bei jeder Abholung und liefert
nichts, solange `erstklassifizierung.modus` nicht `lokal-zuerst` ist. QR-Werte kommen aus `dokument.qr_daten`; sie
werden nicht aus einem KI-Vorschlag abgeleitet.

Wird der Modus nach einer Abholung auf `online` umgestellt, bleiben bereits ausgestellte Sperren bis zum Ablauf oder
bis zur Freigabe durch das Werkzeug gültig; ein Zurückschreiben wird für diese Sperren weiterhin angenommen. Es werden
bei `online` keine weiteren Dokumente für die lokale Klassifizierung abgeholt.

**Folge-Review PR #1769:**
- *Benutzeränderung nach dem Zurückschreiben.* Der Auftrag `KI_VORSCHLAG` aus dem Zurückschreiben trägt keine
  Dokumentversion. Ändert ein Mensch das Dokument, bevor der Worker den Auftrag abarbeitet, entsteht der Vorschlag
  trotzdem. Die einzige Grenze ist der Feldschutz der Nachbearbeitung (18.3): Gespeichert wird nur `ki_vorschlag`,
  der Partner nur, wenn noch keiner gesetzt ist, und ein bestätigtes Dokument oder eines mit Vorschlag bleibt
  unverändert. Ändert sich die Version während der Nachbearbeitung, speichert der Handler den lokalen Vorschlag einmal
  mit der neu geladenen Version. Ohne diese Regel hätte das Dokument einen lokalen Rohvorschlag, aber keinen
  Vorschlag; es würde weder erneut abgeholt noch mit dem Zustand `OHNE_ERGEBNIS` angezeigt.
- *Gleichzeitige Abholungen.* Sperrt eine zweite Abholung dasselbe Dokument erst nach dem Schnappschuss der ersten,
  überspringt die erste es (`on conflict do nothing` am Teilindex `klassifizierung_sperre_offen_ux`) und liefert die
  übrigen oder eine leere Liste statt eines Fehlers.
- *409 `DOKUMENT_GEAENDERT`.* Das Werkzeug (56.6) gibt die Sperre nach einer Antwort 409 mit `DELETE` frei. Sonst
  bleibt sie bis zum Ablauf offen und verhindert vorübergehend eine erneute Abholung. Der Ablauf zählt nicht als Versuch
  (OD-L5). Das Archiv selbst kann die Sperre beim 409 nicht freigeben, weil die Transaktion mit dem Fehler
  zurückgerollt wird.

**Abgelehnte Alternativen:**
- **Automatischer Online-Fallback nach einer Wartezeit:** von Fabian am 26.12.2026 ausgeschlossen; er hätte die
  Kostenersparnis bei jedem ausgeschalteten Mac aufgehoben.
- **Claude oder ein anderer Anbieter als Fallback:** widerspricht Spec 01, 16.7 (nur Schweizer Rechenzentren, KI nur
  über Infomaniak gemäss AVV).
- **Archiv ruft LM Studio auf dem Mac auf:** wie bei Requirement 17 abgelehnt (Weg ins Heimnetz, Abhängigkeit vom
  privaten Gerät, ADR-012).
- **Lese-Token nach Spec 15 für das Abholen:** kann nicht schreiben, erreicht `GET /eingangskorb` bewusst nicht (Spec
  15, 1.5) und hätte mit dem Zurückschreiben ein Schreibrecht erhalten, das Spec 15 ausschliesst.
- **Abholen nur von einer Quelladresse in der Schweiz:** aufwendiger, und Spec 16 verzichtet bewusst auf eine
  Standortprüfung (OD-L9).
- **Ereignisse statt Abfrage im Intervall (z. B. Long-Polling):** erst, wenn die Wartezeit stört (OD-L4).

### Entscheide OD-L1 bis OD-L10 (Fabian, 26.12.2026)

| Nr. | Frage | Entscheid |
| --- | --- | --- |
| OD-L1 | Schalter je Mandant: Gibt es ihn, welcher Standard, wer schaltet? | Mandanten-Einstellung «Erstklassifizierung» mit `online` / `lokal-zuerst`, nur durch `inhaber` in der Verwaltung umschaltbar; Standard `online` für neue und fremde Mandanten, `lokal-zuerst` für die Mandanten von Fabian nach der Abnahme 56.8. |
| OD-L2 | Token und Scope für Abholen und Zurückschreiben | Neuer Scope `klassifizieren`, gebunden an einen Mandanten, nur die Endpunkte unter `/api/v1/klassifizierung/`, Ablaufdatum Pflicht (höchstens ein Jahr), Ausstellung nur durch `inhaber` mit Passkey-Step-up wie Spec 15. Lese-Token und `import` reichen nicht bzw. wären zu breit. |
| OD-L3 | Zugangsweg | Nur über das Tailnet wie Spec 15, 8.1; öffentlich 401. |
| OD-L4 | Wie erfährt der Mac von neuen Dokumenten? | Abfrage im festen Intervall (Standard 2 Minuten, konfigurierbar), weil sie ohne eingehende Verbindung und ohne neuen Dienst auskommt; Ereignisse (z. B. Long-Polling) erst, wenn die Wartezeit stört. |
| OD-L5 | Sperre gegen doppelte Bearbeitung | Sperre je Dokument 10 Minuten, höchstens 5 Dokumente je Abholung, keine Verlängerung; nach Ablauf wieder bereitgestellt; nur drei ausdrückliche Freigaben nach `OHNE_ERGEBNIS` zählen. Reiner Zeitablauf und Zeitüberschreitungen zählen nicht; danach bleibt es «wartet» mit Hinweis «lokal ohne Ergebnis – Online-Vorschlag möglich» (Entscheide Fabian am 27.12.2026). |
| OD-L6 | Prompt-/Schemaversion oder Konfigurationsstand ungleich | Abweichende Prompt- oder Schemaversion (Code) ablehnen mit 409 `VERSION_ABWEICHEND`, damit das Werkzeug aktualisiert wird; abweichender Konfigurationsstand annehmen und mit dem aktuellen Stand nachbearbeiten wie 17.2. |
| OD-L7 | Was holt der Mac ab? | Volltext und Werte des Swiss QR Code des Archivs, Seitenbilder nur beim Bildweg, nie das Original; so sieht das lokale Modell dieselbe Eingabe wie das Online-Modell und es liegt weniger auf dem Mac. |
| OD-L8 | Datenhaltung auf dem Mac | Abgeholte Daten nur im Arbeitsspeicher bzw. in einem temporären Verzeichnis mit Rechten 700 im verschlüsselten, für Agenten nicht lesbaren Benutzerkonto (17.11), sofort nach dem Zurückschreiben oder Freigeben gelöscht, auch nach einem Fehler; Protokoll ohne Inhalte. |
| OD-L9 | Mac ausserhalb der Schweiz | Zulässig, weil die Daten nur auf dem eigenen verschlüsselten Gerät verarbeitet werden und über das Tailnet gehen; in der Verfahrensbeschreibung festhalten. Die Alternative mit Standortprüfung ist abgelehnt (siehe oben). |
| OD-L10 | Kosten- und Zeitvergleich, Alarm | Kennzahlen nach 18.15 plus geschätzte eingesparte Tokens (Tokens vergleichbarer Online-Aufrufe nach Spec 01, 7.8); Auswertung nach vier Wochen Betrieb durch Fabian; App-Alarm, wenn das älteste wartende Dokument älter als 24 Stunden ist. |

**Folgeänderungen mit der Umsetzung:** Spec 01, 16.7 und 16.20 (Ausnahme Datenabfluss, 56.2), Spec 01, 8.15 und
design.md (Endpunkt, Anzeige, Fehlercodes, 56.3 und 56.4), Spec 01, 2.5 (neuer Scope, 56.3), ADR-006 und ADR-012
(Nachtrag 26.12.2026), `tech.md`, Regel 6, Spec 06 Einstellungsinventar (Schalter), Spec 13 Prüfbereich (18.18),
OpenAPI-Beschreibung, Benutzeranleitung, Hilfe und Bedrohungsmodell.
