# Anleitung: Belege lokal auswerten (Mac)

Gilt für Spec 09, Requirement 17.8 bis 17.11 (Aufgabe 29.14). Die Auswertung läuft nur auf dem eigenen Rechner mit
einem lokalen Sprachmodell. Der Entscheid vom 28.12.2026 gilt ausschliesslich für das Kommando `vorschlag auswerten`:
Es verarbeitet echte Belege nur mit dem gepackten JAR im Profil `werkzeug`; Dev- und Teststarts bleiben auf
synthetisch gekennzeichnete Bestände beschränkt. Für die Vorbereitung wird die exportierte Konfiguration des Mandanten
in eine lokale Instanz eingespielt; Belege und Produktivzugänge werden nicht übernommen. Das Kommando legt keine
Dokumente, Aufträge oder Verbrauchseinträge an, setzt die KI-Freigabe des Mandanten nie und ändert die Originale
nicht. Das produktive Archiv wird von `vorschlag auswerten` nicht angesprochen.

## 1. Vorbereitung

1. **Eigenes Benutzerkonto.** Echte Belege werden nur unter einem eigenen macOS-Benutzerkonto verarbeitet, das
   Entwicklungs-Agenten (Claude Code, GitHub Copilot) nicht benutzen und dessen Ordner sie nicht lesen können. Die
   Agenten laufen im normalen Entwicklerkonto.
2. **Verschlüsselter Datenträger.** FileVault muss eingeschaltet sein. Ordner mit Originalen und Vorschlägen liegen
   auf dem verschlüsselten Datenträger. Auch die temporären Arbeitsdateien der lokalen Instanz liegen darauf.
3. **Lokales Modell.** Das Sprachmodell gemäss `backend/README.md`, Abschnitt «Lokales Modell (LM Studio)», einrichten.
4. **Werkzeuge.** Java, Maven, Docker und die OCR-Werkzeuge gemäss `README.md` und `backend/README.md` installieren.
   Das Repository im eigenen Benutzerkonto auschecken.
5. **Lokale Dienste.** Die Vorbereitung nutzt die Dev Services für PostgreSQL und MinIO im Profil `lokal`. Sie laufen
   nur auf dem Entwicklerrechner; keine Zugangsdaten, Konfigurationen oder Speicherorte des Produktivbetriebs
   verwenden. Den Dienst während der Auswertung aktiv lassen.

## 2. Mandant vorbereiten

Zuerst die Konfiguration des Mandanten aus dem Archiv exportieren. Das Admin-Kommando schreibt eine neue Datei mit
Rechten 600; die Datei geschützt auf den Mac übertragen. Die Platzhalter in spitzen Klammern vor dem Aufruf ersetzen:

```
archiv mandant konfiguration exportieren "<mandant-code>" "<export-datei>"
```

Die Exportdatei enthält die Mandantenkonfiguration, keine Dokumente, Zugangsdaten oder Datenbankverbindung. Nicht die
Produktivdatenbank oder deren Zugangsdaten auf den Mac kopieren.

Die lokale Vorbereitung läuft im Profil `lokal`, nicht im gepackten JAR. Im Verzeichnis `backend` den Mandanten mit
demselben Code und einem lokalen Namen anlegen. Die Anführungszeichen sorgen dafür, dass der Name als ein
Kommandozeilenargument ankommt:

```
cd backend
mvn quarkus:dev -Dquarkus.profile=lokal \
  -Dquarkus.args='mandant anlegen "<mandant-code>" --name "Lokale Vorbereitung"'
```

Danach die exportierte Konfiguration in den lokalen Mandanten einspielen. Die Platzhalter in spitzen Klammern vor dem
Aufruf durch den passenden Wert ersetzen:

```
mvn quarkus:dev -Dquarkus.profile=lokal \
  -Dquarkus.args='mandant konfiguration einspielen "<mandant-code>" "<export-datei>" --wer "<name>" --grund "Prompt-Vorbereitung"'
```

`einspielen` wird hier ausschliesslich im Profil `lokal` verwendet; eine abweichende KI-Freigabe aus der Datei wird
nicht übernommen. Falls das Kommando ausdrücklich zu bestätigende Einstellungen meldet, zuerst den Befund prüfen
und nur die darin genannten Schlüssel mit `--bestaetigt <schluessel,…>` freigeben. Die Einrichtung erzeugt ein
lokales Mandantenschema und einen lokalen Bucket, liest aber keine Belege. Die lokale Datenbank muss für den folgenden
JAR-Aufruf erreichbar bleiben; für das Kommando `vorschlag auswerten` selbst wird der Objektspeicher nicht aufgerufen.

## 3. Auswerten

**Entscheid Fabian vom 28.12.2026:** Auch für echte Belege läuft die Auswertung ausschliesslich mit dem gepackten JAR,
nicht mit `mvn quarkus:dev`. Im Verzeichnis `backend` ausführen:

```
mvn package
java -Dquarkus.profile=werkzeug -Dsmallrye.config.source.file.locations=<GESCHUETZTES_KONFIGURATIONSVERZEICHNIS> \
  -jar target/quarkus-app/quarkus-run.jar \
  vorschlag auswerten <mandant> <ordner> --modell <modellname>
```

- Dev- und Teststarts sind nur für einen ausdrücklich synthetisch gekennzeichneten Bestand erlaubt
  (`archiv.vorschlag.datenbestand=synthetisch`); ohne diese Kennzeichnung bricht das Kommando vor der Auswertung ab.
  Sie ist im Testprofil gesetzt, in Dev standardmässig nicht. Echte Belege gehören ausschliesslich in den JAR-Aufruf
  mit Profil `werkzeug`.
- Das JAR verbindet sich ausschliesslich mit der lokalen Datenbank aus der Vorbereitung. Die geschützte
  Konfigurationsquelle enthält dafür nur die lokalen PostgreSQL-Verbindungswerte. Im Profil `werkzeug` muss
  `quarkus.s3.endpoint-override` ausdrücklich auf `http://127.0.0.1:<PORT>` zeigen; das Profil verwendet anonyme
  S3-Zugangsdaten, und `vorschlag auswerten` führt keine S3-Zugriffe aus. Produktive S3-Endpunkte und Zugangsdaten
  gehören nicht in die Konfiguration. Das JAR startet keine Dev Services und führt nur `vorschlag auswerten` aus.
- `<ordner>` enthält die Originale (PDF, JPEG, PNG, TIFF, HEIC). Unterordner werden nicht durchsucht.
- `<modellname>` bezeichnet das tatsächlich geladene Modell, nicht nur den Alias des Modelldienstes; dieser Name wird
  in die Vorschlagsdatei geschrieben. Pfade und Modellname dürfen für die obigen Aufrufe keine Leerzeichen enthalten.
- Je Original entsteht daneben `<voller Dateiname>.vorschlag.json` (Format `urinet-vorschlag-v1`, höchstens 64 KiB,
  Rechte 600).
- Die Ausgabe nennt nur laufende Nummer und Status (geschrieben, übersprungen, ohne Ergebnis, Fehler), nie Dateinamen
  oder Werte.
- «Renderfrist erreicht» zeigt an, dass QR-Code oder Seitenbild fehlen können. Zum erneuten Auswerten die betroffene
  Vorschlagsdatei nach eigener Prüfung entfernen; das Original bleibt erhalten.
- Eine vorhandene Vorschlagsdatei mit passender Prüfsumme wird übersprungen; der Lauf ist wiederholbar. Nach einem
  Abbruch genügt es, das Kommando erneut zu starten.
- Exit-Code 0: alles ausgewertet oder übersprungen. 1: mindestens ein Original ohne Ergebnis oder mit Fehler, oder
  eine Voraussetzung fehlt. 3: technischer Fehler.
- Steuervorschläge enthält die Datei nie, auch wenn der Mandant Steuerkategorien aktiv hat; nachbearbeitet wird erst
  im Archiv.

## 4. Hochladen und Aufräumen

1. Originale und Vorschlagsdateien werden in einem getrennten Schritt hochgeladen (Spec 09, 17.8, Teil Upload). Das
   Archiv prüft Format und Prüfsumme und markiert die Herkunft «lokal vorbereitet». Vor dem Start die Quelle `drive`
   im Quellenregister des Mandanten anlegen oder beim Upload mit `--quelle CODE` eine vorhandene Quelle angeben.
   Das Werkzeug legt keine Quelle automatisch an; dies gilt auch im Trockenlauf.
   Das lokale Modell kann auch bei hoher Sicherheit falsche Werte liefern. Beim Bestätigen jedes Feld prüfen.
2. **Nach dem Import** (Archiv zeigt die Dokumente im Eingangskorb, Prüfsummen stimmen) werden die lokalen Kopien
   entfernt:
   - Ordner mit Originalen und `*.vorschlag.json` löschen und den Papierkorb leeren.
   - Temporäre Dateien der lokalen Instanz und `~/.cache/urinet-archiv/arbeit` löschen.
   - Die lokale Wegwerf-Datenbank und die geschützte Dev-Service-Konfiguration entfernen, sobald sie nicht mehr
     benötigt werden.
   - Die Modellumgebung beenden (LM Studio schliessen).
3. Das Original im Archiv ist die einzige Fassung; die lokale Kopie dient nur der Vorbereitung.

## 5. Lokale Erstklassifizierung im laufenden Betrieb

Diese Betriebsart holt bereitgestellte Dokumente aus dem Archiv ab und verwendet die Konfiguration der lokalen Instanz
sowie denselben Prompt- und Schema-Code wie 29.14. Echte Belege dürfen dafür ausschliesslich mit dem
gepackten JAR in `LaunchMode.NORMAL` verarbeitet werden; `quarkus:dev` sowie Teststarts sind nur für synthetische
Daten zulässig. Das Werkzeug ruft LM Studio ausschliesslich unter `127.0.0.1` auf. Das Archiv wird
nur über die im eigenen Tailnet konfigurierte Adresse angesprochen; konkrete Adressen und Mandantencodes gehören nicht
in diese Anleitung oder ins Repository.

1. Im Archiv ein Token mit dem alleinigen Scope `klassifizieren`, gebunden an genau einen Mandanten, ausstellen.
   Das Ablaufdatum darf höchstens ein Jahr in der Zukunft liegen. Den einmal angezeigten Token in den macOS-
   Schlüsselbund legen; der Wert wird verdeckt abgefragt und steht nicht in der Befehlszeile:
   ```sh
   security add-generic-password -U -s urinet-archiv-klassifizieren -a <mandant> -w
   ```
   Ohne Schlüsselbund ist eine eigene Token-Datei mit Rechten 600 zulässig. Der Befehl liest sie über `--token-datei`;
   das Token darf nie als Argument oder Umgebungsvariable übergeben werden.
2. LM Studio muss unter demselben macOS-Benutzerkonto laufen wie das Klassifizierungswerkzeug. Vor jeder Abholung
   prüft das Werkzeug den Listener am Modellport mit `lsof`; es fährt nur fort, wenn der Listener dem eigenen Konto
   gehört. Ein fehlender oder fremder Listener verhindert die Abholung. Die Prüfung verwendet feste Prozessargumente,
   keine Shell-Auswertung.
3. Für diese Betriebsart eine separate, dauerhafte lokale Datenbank und Mandantenkonfiguration verwenden; nicht die
   Wegwerf-Datenbank aus Abschnitt 1 bis 4. Das gepackte JAR mit dem Profil
   `werkzeug`, der geschützten Konfigurationsquelle und dem laufenden LM Studio starten:
   ```sh
   java -Dquarkus.profile=werkzeug \
     -Dsmallrye.config.source.file.locations=<GESCHUETZTES_KONFIGURATIONSVERZEICHNIS> \
     -jar target/quarkus-app/quarkus-run.jar \
     klassifizierung lokal <mandant> --archiv <tailnet-url>
   ```
   Das Profil `werkzeug` ist nur im gepackten JAR mit `LaunchMode.NORMAL` zulässig. Entwicklungs- und Teststarts
   verweigern ein produktives Token oder eine nichtlokale Archivadresse. Das Werkzeug fragt standardmässig alle zwei
   Minuten ab; das Intervall ist über
   `archiv.klassifizierung.intervall` konfigurierbar. Vor jedem Abholen prüft das Werkzeug LM Studio mit
   `GET /v1/models` und prüft den Portbesitzer; bei einem Fehler holt es keine Dokumente und versucht es im nächsten
   Durchgang erneut. Die Abholgrenze pro Token beträgt standardmässig sechs Abfragen je Minute; sie zählt auch leere
   Antworten. Das Archiv liefert je Token insgesamt höchstens fünf offene Sperren gleichzeitig. Erreicht das Token
   die Abholgrenze, ist die Antwort leer.
   `--einmal` führt nur eine Abfrage aus. `--trockenlauf` holt bereitgestellte Einträge ab, ruft kein Modell auf,
   schreibt keinen Vorschlag zurück und gibt jede Sperre wieder frei. Mit aktivem `archiv.ki.stub` bricht das Werkzeug
   vor Tokenzugriff und Abholung ab.
4. Ist das Archiv nicht erreichbar, versucht es nach dem Intervall erneut. Ist LM Studio nach erfolgreicher
   Bereitschaftsprobe während der Klassifizierung nicht mehr erreichbar, wird die aktuelle Sperre freigegeben.
   Antwortet nur ein Aufruf nicht, folgt das nächste Dokument; ist der Modellport geschlossen, gibt das Werkzeug auch die
   übrigen Sperren frei. In beiden Fällen versucht es nach dem Intervall erneut. Ein Modellresultat
   ohne Ergebnis gibt ebenfalls nur die aktuelle Sperre frei; danach wird das nächste Dokument bearbeitet.
   `KEIN_ZUGANG` und `KEINE_ART` beenden den Durchgang. Bei HTTP 409 `DOKUMENT_GEAENDERT` oder
   `SPERRE_UNGUELTIG` wird die aktuelle Sperre übersprungen und das nächste Dokument bearbeitet. Reicht die
   verbleibende Sperrzeit für ein weiteres Dokument nicht mehr, gibt das Werkzeug dessen Sperre und alle übrigen noch
   nicht bearbeiteten Sperren frei, ohne das Modell aufzurufen. Bei `VERSION_ABWEICHEND` werden die Sperren
   freigegeben und das Werkzeug beendet; die lokale Instanz muss mit dem aktuellen Prompt- und Schema-Code
   aktualisiert werden.
5. Volltext, QR-Werte und gegebenenfalls gerenderte Seiten bleiben nur im Arbeitsspeicher oder im temporären
   Arbeitsverzeichnis mit Rechten 700 unter `~/.cache/urinet-archiv/arbeit`. Seitenbilder haben Rechte 600 und werden
   nach Zurückschreiben, Freigabe oder Fehler sofort entfernt. Beim Start entfernt das Werkzeug dort verbliebene
   `klassifizierung-*`-Verzeichnisse. Protokoll und Ausgabe nennen keine Inhalte, Dateinamen, Vorschlagswerte oder Token.
6. Das Kommando kann von Hand laufen. Optional kann der Inhaber im eigenen macOS-Benutzerkonto einen LaunchAgent
   einrichten, der das gepackte Werkzeug startet. LaunchAgent und manueller Aufruf dürfen nicht gleichzeitig laufen:
   pro Datenbank darf nur eine Werkzeug-Instanz aktiv sein.

### Gepacktes Werkzeug und LaunchAgent

Das Profil `werkzeug` ist ausschliesslich für das gepackte JAR bestimmt; es startet kein Dev-Modus und keine Dev Services.
Für die Erstklassifizierung eine **separate, dauerhafte lokale PostgreSQL-Datenbank auf dem Mac** verwenden, niemals
die Produktivdatenbank und nicht die Wegwerf-Datenbank aus Abschnitt 1 bis 4. Die lokale Instanz nur an `127.0.0.1`
lauschen lassen. PostgreSQL 17 mit `pgvector` installieren, dann einmalig ein dauerhaftes Datenverzeichnis, Rollen
und die Datenbank anlegen (Passwörter werden verdeckt abgefragt, nie als Argument übergeben):

```sh
PGDATA="$HOME/Library/Application Support/UriNet-Archiv/postgres"
umask 077
mkdir -p "$PGDATA"
initdb --auth-local=peer --auth-host=scram-sha-256 -D "$PGDATA"
pg_ctl -D "$PGDATA" -o "-h 127.0.0.1 -k /tmp -p 55432" -l "$PGDATA/server.log" start
createuser --host=/tmp --port=55432 --username="$(id -un)" --pwprompt \
  --no-superuser --no-createdb --no-createrole archiv_owner
createuser --host=/tmp --port=55432 --username="$(id -un)" --pwprompt \
  --no-superuser --no-createdb --no-createrole archiv_app
createdb --host=/tmp --port=55432 --username="$(id -un)" --owner=archiv_owner archiv
psql --host=/tmp --port=55432 --username="$(id -un)" --dbname=postgres -v ON_ERROR_STOP=1 \
  -c 'REVOKE ALL ON DATABASE archiv FROM PUBLIC; GRANT CONNECT ON DATABASE archiv TO archiv_app;'
psql --host=/tmp --port=55432 --username="$(id -un)" --dbname=archiv -v ON_ERROR_STOP=1 \
  -c 'CREATE EXTENSION vector; CREATE EXTENSION pg_trgm;'
```

Diese Befehle einmal für ein neues Datenverzeichnis ausführen; nach einem Neustart von PostgreSQL genügt
`pg_ctl -D "$HOME/Library/Application Support/UriNet-Archiv/postgres" -o "-h 127.0.0.1 -k /tmp -p 55432" start`.
Exportierte Mandantenkonfigurationen in dieser Instanz nur über
`archiv mandant konfiguration einspielen "<mandant-code>" "<export-datei>" --wer "<name>" --grund "<grund>"` im
Profil `lokal` übernehmen. Für das gepackte Profil `werkzeug` enthält die geschützte SmallRye-
Konfigurationsquelle die Werte für `quarkus.datasource.jdbc.url` (`jdbc:postgresql://127.0.0.1:55432/archiv`),
`quarkus.datasource.username`, `quarkus.datasource.password`, `quarkus.liquibase.username` und
`quarkus.liquibase.password` sowie den lokalen S3-Endpunkt `quarkus.s3.endpoint-override`. Das Profil setzt
S3-Zugangsdaten auf anonym; keine S3-Zugangsdaten oder Produktivwerte ergänzen.

Bei einer Aktualisierung Archiv und Werkzeug-JAR aus demselben freigegebenen Stand zusammen aktualisieren. Den
LaunchAgent vor dem Update anhalten und nach dem Update den manuellen Rauchtest mit `--einmal --trockenlauf`
ausführen, bevor der LaunchAgent wieder startet.

Die `werkzeug`-Konfiguration deaktiviert Dev Services; die Anwendung verbindet sich über ihre geschützte Konfiguration
mit dieser lokalen Datenbank. Die JDBC-Adresse muss `127.0.0.1` verwenden. App- und Liquibase-Zugangsdaten gehören nur
zur lokalen Datenbank und dürfen nicht aus der Produktivkonfiguration übernommen werden.

Die geschützte SmallRye-Konfigurationsquelle ist ein **Verzeichnis**, keine einzelne Datei. Darin liegt je
Konfigurationsschlüssel eine Datei: Der Dateiname ist der Schlüssel, der Dateiinhalt sein Wert. Das Verzeichnis hat
Rechte 700, jede Schlüsseldatei Rechte 600. Die Quelle enthält `quarkus.datasource.jdbc.url`,
`quarkus.datasource.username`, `quarkus.datasource.password`, `quarkus.liquibase.username` und
`quarkus.liquibase.password` sowie `quarkus.s3.endpoint-override`. Der S3-Endpunkt muss explizit auf einen lokalen
Dienst unter `http://127.0.0.1:<PORT>` zeigen; fehlt er oder ist er nicht lokal, bricht das Werkzeug ab. Das Werkzeug
verwendet anonyme S3-Zugangsdaten und greift nicht auf den Objektspeicher zu. Den Verzeichnispfad legt der Inhaber
lokal fest und trägt ihn nur in seine private Agent-Konfiguration ein.

Im Verzeichnis `backend` bauen:

```sh
mvn package
```

Quinoa baut dabei auch das Frontend. `-DskipTests` überspringt Java-Tests, nicht den Quinoa-Build.
Das ausführbare Artefakt ist `target/quarkus-app/quarkus-run.jar`; die übrigen Dateien im Verzeichnis
`target/quarkus-app/` müssen daneben erhalten bleiben. Das folgende plist ist ein Beispiel. Alle Platzhalter sind
lokal zu ersetzen; die plist enthält weder Token noch Zugangsdaten und wird nicht ins Repository zurückgeschrieben.

```xml
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
  <key>Label</key>
  <string>ch.urinet.archiv.klassifizierung</string>
  <key>ProgramArguments</key>
  <array>
    <string>PFAD_ZUR_JAVA_LAUFZEIT</string>
    <string>-Dquarkus.profile=werkzeug</string>
    <string>-Dsmallrye.config.source.file.locations=GESCHUETZTES_KONFIGURATIONSVERZEICHNIS</string>
    <string>-jar</string>
    <string>PFAD_ZUM_QUARKUS_APP/quarkus-run.jar</string>
    <string>klassifizierung</string>
    <string>lokal</string>
    <string>MANDANT_CODE</string>
    <string>--archiv</string>
    <string>HTTPS_ARCHIV_ADRESSE</string>
  </array>
  <key>RunAtLoad</key>
  <true/>
  <key>KeepAlive</key>
  <dict>
    <key>SuccessfulExit</key>
    <false/>
  </dict>
  <key>ThrottleInterval</key>
  <integer>120</integer>
</dict>
</plist>
```

Der Prozess liest das Token weiter aus dem Schlüsselbund (Schritt 1) und fragt LM Studio nur unter `127.0.0.1` ab;
andere Hosts und `[::1]` werden nicht unterstützt. Vor der Inbetriebnahme den manuellen Rauchtest mit
`--einmal --trockenlauf` ausführen: Er prüft Archivzugriff und gibt Sperren frei, ruft kein Modell auf und schreibt
keinen Vorschlag. Danach den Prozess beenden, bevor der LaunchAgent aktiviert wird. Echte Belege werden nur auf dem
verschlüsselten Datenträger des eigenen, für Entwicklungs-Agenten nicht lesbaren Benutzerkontos verarbeitet.
