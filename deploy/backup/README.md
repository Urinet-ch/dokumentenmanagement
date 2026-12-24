# Täglicher Export

## Voraussetzung und Reihenfolge bei der Einführung

Der Realm-Export schreibt im Keycloak-Container nach
`/opt/keycloak/data/archiv-export`. Dieses Verzeichnis ist im Keycloak-Image ab PR #729
vorbereitet, damit der Export auch mit `read_only: true` funktioniert. Bei der Einführung
oder Aktualisierung deshalb zuerst das neue Keycloak-Image deployen und erst danach die
geänderte `taeglich.sh` einsetzen. Mit dem alten Image bricht das Skript beim Export
sichtbar ab; es erstellt keinen erfolgreichen Sicherungslauf.

`taeglich.sh` erzeugt einen Lauf unter `ARCHIV_SICHERUNGSVERZEICHNIS/laeufe/`.
Erst wenn Exporte, Prüfsummen, `LAUF-MANIFEST` und `FERTIG` bereitstehen, wird das Verzeichnis
mit einem einzigen atomaren Rename veröffentlicht. Ein Abbruch davor lässt kein Manifest im
Laufverzeichnis zurück. Nur vollständige Läufe mit `FERTIG` sind für die Abholung bereit. Sie
enthalten Chiffrate, `SHA256SUMS`, Lauf-Manifest und Marker; die SHA-256 jedes Chiffrats wird zusätzlich mit
`archiv sicherung festhalten` registriert. Das Shell-Skript implementiert weder einen eigenen
Download noch einen Transport fertiger Läufe. Der Bucket-Strom wird ausschliesslich durch den
vorhandenen `archiv sicherung zuwachs`-Befehl aus dem konfigurierten Object Storage gelesen;
Abruf der Läufe und restic gehören ins Infra-Repository.

## Konfiguration

Die Werte werden der Umgebung des Einstiegsskripts übergeben. Compose-Datei, Dienste,
Datenbanknamen und Speicherort sind konfigurierbar; die Dienstnamen unten sind die
Vorgaben der Compose-Datei dieses Repositories.

| Variable | Pflicht | Bedeutung |
| --- | --- | --- |
| `ARCHIV_COMPOSE_FILE` | ja | Compose-Datei |
| `ARCHIV_SICHERUNGSVERZEICHNIS` | ja | Eigenes Verzeichnis für Läufe und lokalen Zustand |
| `ARCHIV_MANDANTEN` | ja | Leerzeichengetrennte Mandantencodes |
| `ARCHIV_AGE_EMPFAENGER_SICHERUNG` | ja | Öffentlicher `age`-Empfänger des Sicherungsschlüssels (`age1…`, 62 Zeichen) |
| `ARCHIV_AGE_EMPFAENGER_PROBE` | ja | Öffentlicher `age`-Empfänger des Probe-Schlüssels, muss vom Sicherungsschlüssel verschieden sein |
| `ARCHIV_API_SERVICE` | nein | API-Dienst, Standard `api` |
| `ARCHIV_DB_SERVICE` | nein | Datenbankdienst, Standard `db` |
| `ARCHIV_KEYCLOAK_SERVICE` | nein | Keycloak-Dienst, Standard `kc` |
| `ARCHIV_DB_NAME` | nein | Archiv-Datenbank, Standard `archiv` |
| `ARCHIV_KEYCLOAK_DB_NAME` | nein | Keycloak-Datenbank, Standard `keycloak` |
| `ARCHIV_VOLLEXPORT` | nein | `1` erzwingt für diesen Lauf einen vollständigen Bucket-Export, Standard `0` |
| `ARCHIV_AUFBEWAHRUNG_TAGE` | nein | Aufbewahrung alter Läufe, Standard `3`, zulässig `1` bis `3650` |
| `ARCHIV_DOCKER_BIN` | nein | Docker-Programm, Standard `docker` |
| `ARCHIV_AGE_BIN` | nein | `age`-Programm, Standard `age` |

Die beiden Empfängerwerte sind öffentliche Schlüssel, keine Geheimnisse. Private Schlüssel
werden vom Server nicht benötigt oder gelesen. Die Zugangsdaten für die Datenbank und der
Manifest-Schlüssel bleiben Secret-Dateien in den Compose-Diensten; das Skript gibt ihre Inhalte
weder als Argument noch in Logs aus. Der Manifest-Schlüssel wird nur als Datei aus dem API-
Container kopiert und sofort verschlüsselt.

Für die Sicherung beider Mandanten muss `ARCHIV_MANDANTEN` die Codes `urinet` und `fabian-aschwanden`
enthalten; `taeglich.sh` gleicht dazu vor dem Export alle Mandantenschemas `m_*` der Datenbank mit der Liste ab
und bricht mit Exit 2 ab, wenn ein Mandant fehlt (kein stilles Überspringen). `taeglich.sh` erstellt Inventar und Bucket-Export je Mandant; die lokale Restore-Übung
stellt und prüft drei synthetische Testmandanten. Ihre Liste ist bewusst fest verdrahtet und bildet
nicht die Konfiguration des Betriebs ab. Transport der Läufe, Zweitkopie und `backup-gate.sh` gehören
zum Infra-Repository und sind nicht Teil dieser Skripte.

Der Ordner `.zustand/` ausserhalb von `laeufe/` enthält das letzte Inventar unverschlüsselt,
mit restriktiven Dateirechten. Es wird ausschliesslich als Vorinventar für den nächsten
`zuwachs`-Aufruf benötigt und gehört nicht zu den Dateien, die das Infra-Repository abholt.
Bei einem neuen Mandanten wird einmal bewusst ein vollständiger Bucket-Export erstellt.
Dasselbe gilt nach einem Wechsel des Probe-Schlüssels (Req 16.23): Der Zustand speichert die Prüfsumme des
Probe-Empfängers, bei Abweichung oder fehlendem Eintrag folgt ein Vollexport für alle Mandanten, sonst bliebe der
Zuwachs der Tage vor dem Wechsel nur für den alten Probe-Schlüssel lesbar. Von Hand erzwingt man ihn mit
`ARCHIV_VOLLEXPORT=1`. Das Vorinventar enthält Objektschlüssel, Versionen und Sperrfristen und liegt bewusst nur
mit Rechten 600/700 vor, nicht verschlüsselt: Zur Laufzeit gibt es keinen privaten Schlüssel zum Entschlüsseln.
Nach dem Wechsel auf das V2-Format erkennt `taeglich.sh` ein Vorinventar ohne V2-Provenienz und erstellt automatisch
einen Vollexport («Format-Wechsel»); erst der nächste Lauf fährt mit V2-Zuwächsen fort. V1-Artefakte sind nicht
wiederherstellbar. Falls der neue Zustand fehlt oder zurückgesetzt wird, vor dem nächsten Lauf vorsorglich
`ARCHIV_VOLLEXPORT=1` setzen.
Nach einem Bucketwechsel ebenfalls vor dem nächsten Lauf `ARCHIV_VOLLEXPORT=1` setzen. So beginnt die neue
Sicherungskette im neuen Bucket, statt Zuwächse mit einem Inventar aus dem bisherigen Bucket zu vergleichen.

## Ablauf

1. `pg_dump` sichert die Archiv-Datenbank. Ein exportierter PostgreSQL-Snapshot hält gleichzeitig die Anzahl
   Wissensseiten und Versionen je Mandant fest, damit die Zähler exakt zum Dump passen.
2. Der Keycloak-Dienst wird für den konsistenten Realm-Export kurz angehalten. Das Skript
   exportiert Realm und Keycloak-Datenbank in einem Wegwerf-Container und startet den Dienst
   auch nach einem Fehler erneut. Währenddessen ist die Anmeldung vorübergehend nicht verfügbar.
3. Für jeden Mandanten liest `archiv sicherung inventar` zuerst alle Versionen und Sperren.
   Inventar und Strom verwenden V2 und tragen denselben Mandanten- und Laufbezug. Danach erzeugt
   `archiv sicherung zuwachs` den Bucket-Strom anhand des Inventars des letzten erfolgreichen
   Laufs. Beim ersten Lauf für einen Mandanten wird bewusst der Vollexport verwendet. Ein
   fehlerhafter oder unvollständiger Export wird verworfen.
   V1-Inventare bleiben als Vorinventar für einen neuen Export lesbar; beim ersten Lauf mit einem solchen Inventar
   erzwingt das Skript automatisch einen Vollexport, damit die neue Kette ausschliesslich V2-Artefakte enthält.
   Eine Wiederherstellung akzeptiert ausschliesslich V2-Inventare und -Ströme. V1-Artefakte zuerst durch einen
   Vollexport mit `ARCHIV_VOLLEXPORT=1` ersetzen.
4. Die Dumps, der Realm-Export, der Manifest-Schlüssel, jedes Inventar und jeder Bucket-Strom
   werden mit `age` an beide Empfänger verschlüsselt. SHA-256 wird je Chiffrat berechnet.
5. Die verschlüsselten Dateien und `SHA256SUMS` werden atomar unter
   `laeufe/lauf-<UTC-Zeit>-<Prozess-ID>/` veröffentlicht; ihre SHA-256-Werte werden im Register festgehalten.
   Nach erfolgreichem Registereintrag und vor `FERTIG` entsteht das Lauf-Manifest (unten). Erst dann
   entsteht `FERTIG` und wird das Vorinventar für den nächsten Lauf aktualisiert. Alte Läufe werden erst danach innerhalb des konfigurierten
   Sicherungsverzeichnisses aufgeräumt.

Das Realm-TAR enthält neben dem Realm die Datei `wissenszaehler.tsv` (Formatkennung
`urinet-wissenszaehler-v2`, danach je Mandant Code, Wissensseiten, Seitenversionen und Dokumente,
tabulatorgetrennt). Restore-Proben lesen auch das ältere Format `urinet-wissenszaehler-v1` weiter; dabei werden
Dokumentenzahlen nur verglichen, wenn sie im Sicherungslauf enthalten sind. Zusätzlich bricht die Probe ab, wenn ein
aktiver Mandant der wiederhergestellten Datenbank im Sicherungsindex fehlt.
Der Chiffrat-Hash bindet sie an den Sicherungslauf; das äussere Lauf-Manifest bleibt unverändert.
Die Restore-Probe bricht bei fehlenden oder ungültigen Soll-Zahlen mit Hinweis und Exit 3 ab, auch bei alten
Sicherungen; abweichende Zahlen ergeben Exit 1. Für die Einführung muss zuerst die Probe-Anwendung mit
Zählvergleich bereitstehen und danach die Sicherung aktualisiert und ein neuer Sicherungslauf erstellt werden.
Bis zum ersten neuen Lauf bleibt die Probe alter Sicherungen rot; das verhindert stilles Grün.

Die Quarkus-Adminbefehle (`inventar`, `zuwachs`, `festhalten`) laufen wie in der README des Repositories unter
«Admin-Kommandos auf der VPS» in einem Wegwerf-Container (`docker compose run --rm --no-deps -T -l
traefik.enable=false api …`), nie per `exec` im laufenden API-Container: Eine zweite JVM sprengt dessen `mem_limit`.
Jeder `compose run` trägt eine Ergänzung ohne feste Adresse in `web-archiv` (`compose-run.yml` im Arbeitsverzeichnis,
`ipv4_address: !reset null` für `api` und `kc`, SR-B16-03): Die feste Adresse hält der laufende Dienst, sonst scheiterte
der Wegwerf-Container mit «Address already in use».
Auf der VPS muss dafür kurz Platz für einen zweiten API-Container sein. Der Manifest-Schlüssel wird mit `compose cp`
als Datei aus dem laufenden Container kopiert; dabei startet keine JVM. Für den konsistenten Realm-Export wird
Keycloak kurz angehalten und ein Wegwerf-Container verwendet. Der Export schreibt in ein eigenes, zugriffsbeschränktes
Docker-Volume, weil `/tmp` des Dienstes ein 32-MiB-tmpfs ist, das mit dem Container verschwindet. Ab Keycloak 26.8
bricht `kc.sh export` ab, wenn `KC_BOOTSTRAP_ADMIN_USERNAME` ohne Passwort gesetzt ist; der Wegwerf-Container entfernt
die Variable darum vor dem Export. Der Realm-Export läuft in der lokalen Restore-Übung echt; der Lauf gegen die
Compose-Umgebung der VPS ist Teil der Inbetriebnahme (Infra). Die Shell-Skripte transportieren keine
Exporte an einen Backup-Anbieter.

## Lauf-Manifest

Jeder fertige Lauf enthält die Datei `LAUF-MANIFEST` (Format `urinet-probe-lauf-v1`, design.md «Lauf mit mehreren
Artefakten»): Sie nennt die Artefakte, die eine Wiederherstellung dieses Laufs braucht. Die erste Zeile ist
`urinet-probe-lauf-v1`, Tabulator, Lauf-ID (Name des Laufverzeichnisses). Danach folgt je Artefakt eine Zeile
`art<TAB>mandant<TAB>position<TAB>sha256`: `art` ist `db`, `keycloak`, `realm`, `schluessel`, `inventar` oder `bucket`,
`mandant` der Mandantencode oder `-`, `position` bei `bucket` die Stelle in der Kette (0 ist der Vollexport), sonst `-`,
`sha256` die Prüfsumme des Chiffrats. Es stehen keine Dateinamen, Objektschlüssel oder Inhalte darin. Je Mandant
nennt es sein Inventar dieses Laufs und die ganze Kette der Bucket-Zuwächse seit dem letzten Vollexport.

Die Kette liegt als `kette-<mandant>.tsv` (Position, SHA-256) im Sicherungszustand des Laufs und wächst von Lauf zu Lauf.
Sie beginnt bei jedem Vollexport des Mandanten neu: erster Export, neuer Mandant, Wechsel des Probe-Schlüssels,
`ARCHIV_VOLLEXPORT=1`. Fehlt die Kette des Vorlaufs oder ist sie ungültig, macht das Skript für diesen Mandanten
einen Vollexport, statt eine Kette mit Lücke fortzuschreiben. Das Lauf-Manifest entsteht erst nach der Registrierung
und vor `FERTIG`; ein abgebrochener Lauf hinterlässt keines. Es steht nicht in `SHA256SUMS`, seine Artefakte schon.

## Aufruf und Fehlercodes

Der freigegebene Betriebsdienst stellt die Pflichtvariablen aus seiner geschützten Konfiguration bereit und führt
im zugehörigen Checkout ohne Positionsargumente aus:

```sh
bash deploy/backup/taeglich.sh
```

Dies ist der Export, nicht der Aufruf des Transport- oder Zweitkopie-Gates; nicht ausserhalb des freigegebenen
Betriebswegs als Ersatz starten. `api`, `db` und `kc` müssen laufen. Ist die API für den Wechsel gestoppt, bricht
der Export mit Exit `3` ab; ein sicherer zeitweiliger Start braucht den unabhängig wirksamen Schreibschutz aus dem
[Wechseldrehbuch](../../docs/betrieb/wechsel-stufe-b.md#reihenfolge-nach-tagen).
Der Dienst konfiguriert `ARCHIV_COMPOSE_FILE`, `ARCHIV_SICHERUNGSVERZEICHNIS`, `ARCHIV_MANDANTEN` und beide
`ARCHIV_AGE_EMPFAENGER_*` gemäss Tabelle oben; private Schlüssel und Passwörter nie in Argumente einsetzen.
Keycloak wird während des Exports kurz gestoppt und wieder gestartet.

Fehlende oder ungültige Konfiguration führt zu
Exit-Code `2`; technische Fehler, ein belegter Lauf oder ein fehlgeschlagener Export führen zu
Exit-Code `3`; ein vollständig abgeschlossener Lauf endet mit `0`. Abbruch durch `SIGINT` und
`SIGTERM` liefert `130` beziehungsweise `143`. Fehler werden auf stderr gemeldet. Vor dem
erfolgreichen Registereintrag fehlt `FERTIG`; solche Läufe sind nicht zur Abholung freigegeben.
Bei einem Fehler in diesem Schritt bleibt das zuletzt erfolgreiche Vorinventar unverändert.

## Abbruch, Sperre und Aufräumen
Die Sperre ist das Verzeichnis `.taeglich.lock` mit der Prozess-ID des Laufs. Nach `SIGKILL`, OOM-Kill oder Neustart
läuft der Aufräum-Trap nicht. Der nächste Lauf erkennt eine Sperre, deren Prozess nicht mehr existiert, übernimmt sie
und meldet `Hinweis: Veraltete Sperre …`. Er startet dann Keycloak (falls der Abbruch zwischen Anhalten und Start
lag) und entfernt verwaiste `.arbeit.*`-Verzeichnisse, die Klartext enthalten können. Gehört die Prozess-ID einem
lebenden Prozess, bricht der Lauf mit Exit-Code `3` ab. Nach einem Neustart kann eine alte ID von einem fremden Prozess
belegt sein; dann hilft nur, `.taeglich.lock` von Hand zu entfernen, nachdem man geprüft hat, dass kein Lauf aktiv ist.
Jedes neue `.arbeit.*`-Verzeichnis enthält zusätzlich die PID seines Erzeugers. Nach Übernahme der Sperre entfernt der
nächste Lauf auch bei zuvor manuell entfernter Sperre nur solche markierten Arbeitsverzeichnisse, deren Prozess nicht
mehr lebt; aktive Verzeichnisse bleiben unangetastet. Ältere, unmarkierte Arbeitsverzeichnisse werden weiterhin nur
beim Übernehmen einer veralteten Sperre entfernt.
Unter derselben Sperre prüft der nächste Lauf auch Volumes mit dem eindeutigen Skript-Namensformat
`archiv-realm-export-<UTC-Zeitstempel>-<PID>`. Verwaiste Volumes dieses Präfixes werden entfernt. Ist ein solches Volume
noch an einen Container gebunden, bricht das Skript mit Exit-Code `3` und einer Meldung ab; es entfernt weder das
Volume noch einen laufenden Container.

## Zeitsteuerung
Die tägliche Ausführung (Timer oder Cron auf der VPS, vor dem Abholfenster des Infra-Repositorys) ist nicht Teil dieses
Skripts und gehört zum Infra-Teil von Aufgabe 5.5.

Shell-Tests mit Attrappen für Docker und `age` sowie, wenn `age` und `age-keygen` installiert sind, einem Lauf mit
echtem `age` und zwei Wegwerf-Identitäten:

```sh
bash deploy/backup/test/taeglich-test.sh
```

Für diese Shell-Tests gibt es derzeit keinen CI-Job; sie müssen lokal ausgeführt werden.

## Lokale Restore-Übung

Der lokale Prüflauf erstellt keine Verbindung zu einem Sicherungsanbieter und verwendet keine Produktions-Secrets:

```sh
deploy/backup/restore-uebung-lokal.sh
```

Voraussetzungen sind Docker, Maven, `age`, `age-keygen`, OpenSSL, `curl` und die lokal vorhandenen Images. Das Skript
liest die erwarteten Images aus `compose config --images` und den Dockerfiles unter `deploy/infomaniak/` (PostgreSQL
per Digest wie im Deploy); fehlt eines, bricht es mit Exit-Code `2` und dem passenden `docker pull` ab. Es erzeugt eigene
Wegwerf-Schlüssel und synthetische Zugangsdaten und führt den echten `taeglich.sh`-Export aus.

Der Compose-Stack (`deploy/backup/test/restore-compose.yml`) hat zwei Netze. Quell- und Ziel-Keycloak sowie APIs
hängen nur am Netz `intern` (`internal: true`) und veröffentlichen keine Ports; interne HTTP-Prüfungen laufen zwischen
den Containern. PostgreSQL und MinIO hängen zusätzlich am Netz `hostzugang` und sind an `127.0.0.1` veröffentlicht,
weil Maven-Tests vom Host aus auf sie zugreifen. Die Daten von PostgreSQL und MinIO liegen in tmpfs. Für den Realm-Export erstellt
`taeglich.sh` ein eigenes, zugriffsbeschränktes Docker-Volume, kopiert den Export daraus und entfernt das Volume auch
bei Fehlern. Keycloak und die API haben ein `mem_limit` von 768 MiB, Keycloak dazu eine Heap-Grenze; ohne sie beendet
der OOM-Killer einer knappen Docker-VM Keycloak.

Das temporäre Verzeichnis entsteht unter `${TMPDIR:-/tmp}`. Läuft Docker in einer VM, die nur das Home-Verzeichnis
einbindet (z. B. Colima unter macOS), muss `TMPDIR` auf ein Verzeichnis darunter zeigen:

```sh
TMPDIR="$HOME/tmp" deploy/backup/restore-uebung-lokal.sh
```

Der Lauf sichert zuerst vollständig und anschliessend einen Zuwachs. Zwischen den Sicherungen werden synthetische
Eingangsdokumente archiviert beziehungsweise verworfen und neue Eingangsdokumente erfasst. Der Wiederherstellungsbericht
muss für die Kette zwei seither gelöschte Versionen und keine fehlenden oder überzähligen Versionen ausweisen; für die
übrigen Mandanten sind keine gelöschten Versionen zu erwarten. Auch Sperrprüfung, Prüflauf und Dokumentzahlen werden
geprüft. Eine Abweichung beendet die Übung mit einem Fehler.

Der Lauf prüft `SHA256SUMS` (`--strict`, jede Datei genau einmal),
weist einen falschen Schlüssel und eine manipulierte Prüfsumme zurück und entschlüsselt das Paket mit beiden
Wegwerf-Schlüsseln.

Der lokale Prüflauf startet den gesamten Restore über denselben einzelnen Einstieg wie die Probe:
`docker compose run --rm restore`. Abhängigkeiten spielen die Archiv- und Keycloak-Dumps als `archiv_owner` bzw.
`keycloak` in neue Datenbanken ein, importieren danach den Realm-Export mit `kc.sh import` und starten Keycloak sowie
die wiederhergestellte API. `restore_auth` erzeugt je Lauf einen synthetischen Benutzer mit zufälligem Passwort
und zufälligem TOTP-Geheimnis,
legt einen nur für diesen Lauf aktivierten Direct-Grant-Client im wiederhergestellten Realm an und sendet Passwort
und aktuellen TOTP-Code an den bestehenden MFA-Flow. Der Client und der Benutzer werden anschliessend gelöscht;
Realm-Vorlage und dauerhafte Clients bleiben unverändert. Danach ruft der Schritt einen geschützten
Dokument-Endpunkt auf; geprüft werden Dokumentmetadaten, es wird keine Datei heruntergeladen. Passwort, OTP-Geheimnis
und Token werden weder als Prozessargument noch in der Ausgabe geführt. Fehlermeldungen nennen die Phase,
HTTP-Status beziehungsweise Exit-Code und ausschliesslich einen geprüften Fehlercode, nie Antwortinhalte.
Erst danach spielt `restore` den Bucket-Strom ein, prüft die Sperren und führt den Prüflauf aus. Eine absichtlich
unvollständige Inventarliste ohne Manifest wird vorher zurückgewiesen. Die
Quarkus-Testanwendung startet anschliessend gegen die wiederhergestellte Archivdatenbank und vergleicht je Mandant die
vor der Sicherung erfassten Zahlen für Dokumente, Wissensseiten, Seitenversionen und Quelleneinträge mit dem Restore. Sie
prüft zusätzlich IDs, SHA-256 und Lesbarkeit der Dateien. Zudem prüft
sie, dass weder das Dokument noch Versionen oder Löschmarken seines Originals und PDF/A aus einem anderen Mandanten
im jeweiligen Ziel vorhanden sind. Dies wird für alle Mandanten geprüft.
`archiv manifest pruefen` validiert danach das signierte
Manifest im Ziel-Bucket anhand der Schlüssel und SHA-256, nicht anhand der alten S3-Versions-IDs, und gleicht es mit
dem in der Datenbank festgehaltenen Hash ab; eine zusätzliche, veränderte Fassung im Ziel-Bucket lässt die Prüfung
scheitern. Die
Zeitstempelprüfung verwendet eine synthetische TSA-Attrappe ohne Netzaufruf.

Alle Daten liegen in einem temporären Verzeichnis. Beim Beenden entfernt das Skript nur den Compose-Stack und die
Testimage-Tags mit seinem eindeutigen Projektnamen sowie das temporäre Verzeichnis; es verwendet weder `down -v`
noch `prune`. Generierte OpenAPI-Dateien werden ebenfalls im temporären Verzeichnis statt im Arbeitsbaum abgelegt.
Die Übung ist ein
lokaler Funktionstest mit synthetischen Daten und ersetzt nicht die Restore-Probe auf der VPS im Infra-Repository.

Die Orchestrierung lässt sich ohne Docker und Maven mit Attrappen prüfen:

```sh
bash deploy/backup/test/restore-uebung-lokal-test.sh
```

Der lokale Lauf prüft die Sicherungs-Shell und den Restore-Kern gemeinsam, ersetzt aber nicht die spätere Restore-Probe
auf der VPS im Infra-Repository.

## Vorschlag für den betrieblichen Zählvergleich

`docs/betrieb/restore-zaehlvergleich-workflow.diff` bleibt ein offener Vorschlag
für das Wartungs-Repository. Lesend geprüft am 20.12.2026 (Claude): Der
Vorwärtscheck gegen dessen `main` bestand.
Er vergleicht pro Mandant die Zahlen für `seiten`, `versionen` und `dokumente` und bricht bei fehlenden, ungültigen
oder abweichenden Daten ab. Erwartet werden zwei JSON-Objekte der Form
`{"mandant": {"seiten": 1, "versionen": 2, "dokumente": 3}}` unter `out/archiv-quelle.json` und
`out/archiv-restore.json`.

Der bestehende Infra-Workflow stellt noch kein Archiv wieder her und erzeugt diese Dateien nicht. Vor der Integration
muss eine separate Archiv-Restore-Probe die Quellzahlen aus dem Sicherungszeitpunkt und die Zielzahlen aus der
unabhängig wiederhergestellten Datenbank liefern; zwei Dateien allein beweisen diese Herkunft nicht. Der Vorschlag ist
deshalb zunächst nur über die manuelle Option aktivierbar und schlägt ohne diese Voraussetzung fehl. Für den
wiederkehrenden Betrieb müssen Probe, Zählquellen und Zeitsteuerung ergänzt und auf Stufe B nachgewiesen werden;
Spec 04, Aufgabe 13.7 bleibt offen.
