# Dienst `sftp` – Scan-Eingang
Eingang für den Netzwerkscanner nach Spec 09, design.md Abschnitt 1 und
[ADR-016](../../../docs/adr/ADR-016-scan-eingang-sftp.md): ein kleines Java-Programm auf Basis von Apache MINA SSHD,
ohne Quarkus, ohne Root, ohne Shell. Der Scanner legt über SFTP ein PDF ab; alles Weitere (Trennen, OCR, Erfassung)
macht später der Worker des Archivs (Spec 09, Welle 28).

Der Dienst ist für den produktiven Scan-Eingang ausgelegt. Compose bindet ihn mit Aufgabe 28.3 als `sftp` ein; der
Deploy-Workflow und die Einrichtung des TCP-Eingangs von Traefik folgen in Aufgabe 28.4.
Compose verwendet für API, Keycloak und SFTP das externe Netz `web-archiv`; die Infra-Policy verbietet zugleich
`web`. Der SFTP-TCP-Router verlangt `ARCHIV_SFTP_ALLOWED_CIDRS` als Secret der Umgebung `produktion` ohne Standardwert.
Fabian richtet Netz, EntryPoint und Firewall ein und übernimmt den Workflow-Patch gemäss Aufgabe 28.4.

## Funktionen
- Anmeldung nur mit öffentlichem Schlüssel; Passwort, Keyboard-Interactive, GSS und Host-basierte Anmeldung sind aus
  (Requirement 1.2).
- Nur das Subsystem SFTP: keine Shell, kein Befehl (`exec`), keine Weiterleitung von Ports, kein Agent, kein X11
  (Requirement 1.3).
- Je konfiguriertem Benutzer `scan-<kennung>` eine eigene Wurzel `<wurzel>/scan-<kennung>` mit den Unterordnern `stapel`,
  `einzeln`, `glas`, beim Start angelegt; ein Pfad ausserhalb der Wurzel ist nicht erreichbar.
- Erlaubt sind nur Verzeichnislisten sowie neue Dateien direkt in diesen drei Unterordnern. Lesen, Überschreiben,
  Löschen, Umbenennen, Verzeichnisse, Links und Pfade mit `..` sind gesperrt.
- Neue Dateien werden zunächst in `.sftp-staging` geschrieben, das weder in SFTP-Verzeichnislisten noch in den
  Profil-Unterordnern des Workers erscheint. Erst nach erfolgreichem SFTP-Schliessen werden sie atomar und ohne
  Ersetzen einer vorhandenen Datei unter dem vom Scanner angeforderten Endnamen sichtbar. Bricht der SFTP-Kanal,
  die Sitzung oder ein Schreibvorgang ab, wird die Teildatei entfernt und als unvollständig protokolliert; Reste
  nach einem Dienstneustart werden ebenfalls entfernt.
- Fehlgeschlagene Schlüsselanmeldungen werden je Quelladresse und Benutzer begrenzt; höchstens vier SSH-Sitzungen
  sind gleichzeitig offen, auch vor der Anmeldung und global über alle Benutzer. Sitzungen haben zudem Leerlauf- und
  Gesamtdauergrenzen. Erfolgreiche Sitzungen je Benutzer sind zusätzlich je gleitender Stunde begrenzt; abgelehnte
  Anmeldungen werden mit dem neutralen Grund `sitzungskontingent` protokolliert. Die erste Ablehnung je Benutzer und
  Stunde erzeugt zusätzlich das JSON-Ereignis `sitzungskontingent_alarm` auf stdout für die Betriebsüberwachung;
  wiederholte Ablehnungen lösen innerhalb der Stunde kein weiteres Ereignis aus. Neue Dateien sind auf 200 MiB
  beschränkt.
- Eine erfolglose Sitzung mit Schlüsselversuch zählt einmal, unabhängig von der Anzahl angebotener Schlüssel.
  Eine erfolgreiche Anmeldung setzt die Fehlversuche des betroffenen Paars zurück. Ungültige und nicht konfigurierte
  Benutzernamen teilen je Quelladresse einen Zähler und eine allfällige Sperre; konfigurierte Benutzer bleiben getrennt.
  Abgelaufene Zähler werden beim nächsten Fehlversuch periodisch bereinigt. Benutzernamen im Log sind auf 64 Zeichen
  begrenzt.
- Hinter einem gemeinsamen TCP-Proxy sieht der Dienst für alle Verbindungen dieselbe Quelladresse; deshalb wird
  zusätzlich nach Benutzer getrennt. Falsche Schlüssel für andere Benutzernamen sperren `scan-urinet` nicht, aber
  falsche Schlüssel für `scan-urinet` selbst können ihn sperren; der Zugang besteht deshalb nur über das Tailnet.
- Host-Schlüssel nur aus der Datei; fehlt sie, startet der Dienst nicht (er erzeugt nie selbst einen Schlüssel).
- Log als eine JSON-Zeile je Ereignis auf stdout (Requirement 1.7): Start mit den angebotenen Verfahren, je
  Verbindung die ausgehandelten Verfahren (oder bei fehlender Einigung das Angebot des Geräts), jede Anmeldung, jede
  geschriebene Datei mit Unterordner, Dateiname und Grösse, und jede SFTP-Operation, die den Eingang verändert.
  Inhalte von Dateien und Schlüssel kommen nie ins Log. Meldungen von MINA SSHD selbst (ab Warnung) gehen auf stderr.

## Verfahren
Standard sind die Voreinstellungen von MINA SSHD (unter anderem Ed25519, ECDSA, RSA mit SHA-2, curve25519,
AES-GCM, ChaCha20) ohne die Verfahren mit SHA-1, die MINA aus Verträglichkeit noch anbietet (`ssh-rsa`, `hmac-sha1`,
`hmac-sha1-etm@openssh.com`). Für den Betrieb ist die Liste genau `ssh-rsa`: Der Scanner benötigt die RSA-Signatur
mit SHA-1 sowohl für den RSA-Host-Schlüssel als auch für seine RSA-Client-Anmeldung. Schlüsseltausch,
Verschlüsselung und MAC werden mit den vom Dienst standardmässig angebotenen Verfahren ausgehandelt. Andere alte
Verfahren wie `ssh-dss`, `diffie-hellman-group14-sha1`, CBC und `hmac-sha1` gehören nicht zur Deploy-Liste und
bleiben im Betrieb gesperrt. Die Ausnahme gilt nur für diesen Dienst; der SSH-Zugang der VPS bleibt unverändert.
Ein unbekannter oder nicht unterstützter Eintrag in
`ARCHIV_SFTP_AELTERE_VERFAHREN` bricht den Start ab.

Ergebnis des Spikes 27.4: Nötig ist nur `ssh-rsa` (RSA-Signatur mit SHA-1). Der Scanner signiert RSA ausschliesslich
so und bietet sonst nur `ssh-dss`; Schlüsseltausch (`diffie-hellman-group-exchange-sha256`), Verschlüsselung (`aes*-ctr`)
und MAC (`hmac-sha2-256`) kommen aus dem Standardangebot. Für diesen Eingang ist das vertretbar: keine bekannte
praktische Fälschung der Authentisierung, Zugang nur aus dem Heimnetz (E10), nur Schlüssel. Der Host-Schlüssel muss
deshalb auch einen RSA-Schlüssel enthalten. Alle anderen älteren Verfahren bleiben gesperrt.

## Konfiguration
Nur Pfade und Schalter als Umgebungsvariablen, nie Schlüssel (tech.md Regel 7):

| Variable | Standard | Zweck |
| --- | --- | --- |
| `ARCHIV_SFTP_PORT` | `2222` | Port im Container, muss über 1024 liegen |
| `ARCHIV_SFTP_WURZEL` | `/srv/eingang` | Wurzel des Eingangs (später Volume `archiv_eingang`) |
| `ARCHIV_SFTP_HOSTSCHLUESSEL` | `/run/secrets/archiv_sftp_hostkey` | privater Host-Schlüssel; mehrere Schlüssel (z. B. Ed25519 und RSA) hintereinander in einer Datei |
| `ARCHIV_SFTP_SCHLUESSEL` | `/run/secrets/archiv_sftp_schluessel` | autorisierte Schlüssel, je Zeile `scan-<kennung> <typ> <schlüssel> [kommentar]` |
| `ARCHIV_SFTP_AELTERE_VERFAHREN` | leer; im Betrieb `ssh-rsa` | einzige zugelassene ältere Signatur; jeder andere Name bricht den Start ab |
| `ARCHIV_SFTP_MAX_FEHLANMELDUNGEN` | `5` | Fehlversuche je Quelladresse und Benutzer |
| `ARCHIV_SFTP_FEHLANMELDE_FENSTER` | `PT10M` | Zeitfenster für Fehlversuche |
| `ARCHIV_SFTP_FEHLANMELDE_SPERRZEIT` | `PT1H` | Sperrdauer nach fünf Fehlversuchen |
| `ARCHIV_SFTP_SITZUNGS_LEERLAUF` | `PT2M` | Leerlaufgrenze |
| `ARCHIV_SFTP_SITZUNGS_MAX_DAUER` | `PT30M` | absolute Sitzungsdauer |
| `ARCHIV_SFTP_MAX_SITZUNGEN` | `4` | globale Grenze gleichzeitiger SSH-Sitzungen, einschliesslich nicht angemeldeter Verbindungen |
| `ARCHIV_SFTP_MAX_DATEIGROESSE_BYTES` | `209715200` | maximale Grösse einer Datei (200 MiB) |
| `ARCHIV_SFTP_MAX_DATEIEN_PRO_SITZUNG` | `1` | maximale Anzahl Uploads je Sitzung |
| `ARCHIV_SFTP_MAX_GESAMTGROESSE_PRO_SITZUNG_BYTES` | `209715200` | maximale übertragene Datenmenge je Sitzung (200 MiB) |
| `ARCHIV_SFTP_MAX_SITZUNGEN_PRO_STUNDE` | `60` | maximale Zahl erfolgreicher Sitzungen je Benutzer im gleitenden Stundenfenster |

Datei- und Sitzungsgrenze dürfen je höchstens 200 MiB betragen; grössere konfigurierte Werte verhindern den Start.
Der Zähler des Sitzungs-Zeitkontingents liegt im Arbeitsspeicher und beginnt nach einem Neustart neu.
Die Schlüsseldateien werden ausschliesslich als schreibgeschützte Datei-Mounts unter `/run/secrets/` bereitgestellt.
Umgebungsvariablen enthalten nur Dateipfade und Konfigurationswerte, nie Schlüssel oder deren Inhalte; Schlüssel
liegen weder im Image noch im Repository. Die absolute Sitzungsdauer ist in design.md nicht festgelegt; 30 Minuten
ist die technische Auslegung für diese Aufgabe und kann über `ARCHIV_SFTP_SITZUNGS_MAX_DAUER` angepasst werden.
Die Grenzen von einer Datei und 200 MiB je Sitzung übernehmen vorsichtig die in design.md vorgesehene Obergrenze
«eine Datei von 200 MB je Sitzung»; die Gesamtmenge zählt alle Schreibdaten der Sitzung.

## Bauen und testen
```sh
mvn -B -ntp -f deploy/infomaniak/sftp/pom.xml verify
# baut deploy/infomaniak/sftp/target/scan-eingang-sftp.jar (Java 25), führt In-process- und Container-Tests aus
docker build -t archiv-sftp:lokal deploy/infomaniak/sftp
```
Der Container-Smoke-Test baut das Dienst-Image, startet es mit einem schreibgeschützten Root-Dateisystem und einem
benannten Docker-Volume und prüft einen Upload mit dem MINA-Client. Er wird von Maven Failsafe im Schritt `verify`
ausgeführt und übersprungen, wenn Docker nicht verfügbar ist.

Die Szenarien `features/produktivimport/scan-eingang.feature` des Backends starten denselben Code in-process
(Quellen über `build-helper` wie beim Drive-Import); `ScanEingangVersionTest` hält die Version von MINA SSHD in
beiden Maven-Projekten gleich.

### Speicherlast lokal
Nach dem Bauen des Images lässt sich der längere Lasttest ausdrücklich starten:

```sh
mvn -B -ntp -f deploy/infomaniak/sftp/pom.xml -Dquarkus.quinoa=false \
  -Dquarkus.http.test-port=19131 -Dtest=SpeicherLast -Dsftp.test.image=archiv-sftp:lokal test
```

Der Test verwendet ausschliesslich synthetische Daten und temporäre Testschlüssel. Er misst Leerlauf, kurze und
abgebrochene Verbindungen sowie vier gleichzeitige Uploads zu je 200 MiB mit 96 MiB / 0.1 CPU und dem Healthcheck.
`docker stats` liefert den Container-Arbeitssatz (ohne inaktiven Dateicache), etwa einmal pro Sekunde; er darf
81 MiB nicht übersteigen. Der Test prüft ausserdem die abgeschlossenen Dateien und den Containerzustand.
Heap, Metaspace, Code-Cache, Direct Memory und Thread-Stacks sind begrenzt; der übrige native Speicher unterliegt
dem Containerlimit. Das kleinere Übertragungsfenster begrenzt die gepufferten Daten je Kanal.

## Lokal auf dem Mac im Heimnetz starten (Spike 27.4)
Nur mit Testseiten, nie mit echten Belegen (Requirement 0.4). Schlüssel und Eingang liegen in einem Ordner ausserhalb
des Repos und werden nie committet.

1. Testschlüssel erzeugen (Docker Desktop teilt den Benutzerordner mit den Containern). Der Host-Key enthält
   Ed25519 und RSA; im Betrieb wird beides in `archiv_sftp_hostkey` als Secret-Datei gemountet:
   ```sh
   mkdir -p ~/archiv-sftp-spike/eingang && cd ~/archiv-sftp-spike
   ssh-keygen -q -t ed25519 -N "" -C archiv-sftp-spike -f host-ed25519
   ssh-keygen -q -t rsa -b 3072 -N "" -C archiv-sftp-spike -f host-rsa   # falls das Gerät kein Ed25519 kann
   cat host-ed25519 host-rsa > hostkey
   ssh-keygen -lf host-ed25519.pub; ssh-keygen -lf host-rsa.pub        # Fingerabdrücke für das Profil am Gerät
   ```
2. Den öffentlichen Schlüssel des Geräts (am Scanner erzeugt und exportiert) als Zeile eintragen; für einen Test ohne
   Scanner einen eigenen Schlüssel `ssh-keygen -q -t ed25519 -N "" -f geraet` erzeugen:
   ```sh
   echo "scan-urinet $(cat geraet.pub)" > schluessel
   ```
3. Starten, Port nur an der Adresse des Macs im Heimnetz (nicht `0.0.0.0`, keine Weiterleitung im Router):
   ```sh
   docker run -d --name archiv-sftp-spike \
     -p "$(ipconfig getifaddr en0):2222:2222" \
     -v ~/archiv-sftp-spike/eingang:/srv/eingang \
     -v ~/archiv-sftp-spike/hostkey:/run/secrets/archiv_sftp_hostkey:ro \
     -v ~/archiv-sftp-spike/schluessel:/run/secrets/archiv_sftp_schluessel:ro \
     --read-only --tmpfs /tmp:size=16m --cap-drop ALL --security-opt no-new-privileges \
     --memory 96m --cpus 0.1 archiv-sftp:lokal
   docker logs -f archiv-sftp-spike
   ```
   `en0` ist das WLAN bzw. die erste Netzwerkschnittstelle; bei Ethernet über einen Adapter ggf. `en1` usw.
4. Gegenprobe vom Mac aus: `sftp -P 2222 -i geraet scan-urinet@<adresse-des-macs>`, dann `put test.pdf /stapel/`.
5. Am Scanner ein Profil «Archiv Stapel» anlegen: Ziel die Adresse des Macs, Port `2222`, Benutzer `scan-urinet`,
   Ordner `/stapel`, Host-Schlüssel bzw. Fingerabdruck aus Schritt 1. Testscan mit Testseiten senden.
6. Im Betrieb wird ausschliesslich `ARCHIV_SFTP_AELTERE_VERFAHREN=ssh-rsa` gesetzt. Weitere Verfahren aus einem
   fehlgeschlagenen lokalen Test dürfen nicht in den Deploy übernommen werden.
7. Auswerten: `docker logs archiv-sftp-spike 2>/dev/null | jq -c 'select(.ereignis=="sftp" or .ereignis=="datei")'`
   zeigt Dateiname beim Schreiben, Umbenennen und weitere Operationen; `select(.ereignis=="verfahren")` die
   ausgehandelten Verfahren.
8. Aufräumen: `docker rm -f archiv-sftp-spike`, danach `~/archiv-sftp-spike` löschen (Testschlüssel).
