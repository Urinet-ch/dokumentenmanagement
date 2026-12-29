# Anleitung: Belege lokal auswerten (Mac)

Gilt für Spec 09, Requirement 17.8 bis 17.11 (Aufgabe 29.14). Die Auswertung läuft nur auf dem eigenen Rechner mit
einem lokalen Sprachmodell. Echte Belege werden lokal ausschliesslich mit dem gepackten JAR im Profil `werkzeug`
verarbeitet; im Profil `lokal` sowie in Dev- und Teststarts sind nur synthetische Bestände zulässig. Für die
Vorbereitung wird die exportierte Konfiguration des Mandanten in dieselbe dauerhafte lokale PostgreSQL-Datenbank
eingespielt, die das gepackte Werkzeug später für Auswertung und Klassifizierung verwendet. Das Kommando legt keine
Dokumente, Aufträge oder Verbrauchseinträge an, setzt die KI-Freigabe des Mandanten nie und ändert die Originale
nicht. Das produktive Archiv wird von `vorschlag auswerten` nicht angesprochen.

## 1. Vorbereitung

1. **Eigenes Benutzerkonto.** Echte Belege werden nur unter einem eigenen macOS-Benutzerkonto verarbeitet, das
   Entwicklungs-Agenten (Claude Code, GitHub Copilot) nicht benutzen und dessen Ordner sie nicht lesen können. Die
   Agenten laufen im normalen Entwicklerkonto.
2. **Verschlüsselter Datenträger.** FileVault muss eingeschaltet sein. Ordner mit Originalen und Vorschlägen liegen
   auf dem verschlüsselten Datenträger. Auch die temporären Arbeitsdateien der lokalen Instanz liegen darauf.
3. **Lokales Modell.** Das Sprachmodell gemäss `backend/README.md`, Abschnitt «Lokales Modell (LM Studio)», auf
   `127.0.0.1:1234` einrichten.
4. **Werkzeuge.** Java, Maven, Docker und die OCR-Werkzeuge gemäss `README.md` und `backend/README.md` installieren.
   Das Repository im eigenen Benutzerkonto auschecken.
5. **Dauerhafte lokale PostgreSQL-Datenbank.** PostgreSQL 17 mit `pgvector` und `pg_trgm` lokal installieren. Die
   Datenbank wird einmal angelegt und für Profil `lokal` zum Einrichten sowie Profil `werkzeug` zum Auswerten und
   Klassifizieren wiederverwendet. PostgreSQL lauscht ausschliesslich auf `127.0.0.1`, Port `55432`:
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
   Ein späterer Start von PostgreSQL verwendet dasselbe Datenverzeichnis und denselben Port:
   ```sh
   pg_ctl -D "$HOME/Library/Application Support/UriNet-Archiv/postgres" \
     -o "-h 127.0.0.1 -k /tmp -p 55432" start
   ```
6. **Geschützte Datenbankkonfiguration.** Verzeichnis anlegen und absichern:
   ```sh
   umask 077
   mkdir -p "$HOME/.config/urinet-archiv/datenbank"
   chmod 700 "$HOME/.config/urinet-archiv/datenbank"
   ```
   Darin mit einem lokalen Editor je Konfigurationsschlüssel eine Datei anlegen (Dateiname = Schlüssel,
   Dateiinhalt = Wert). Die fünf Dateien nach dem Anlegen auf Rechte 600 setzen:
   - `quarkus.datasource.jdbc.url` = `jdbc:postgresql://127.0.0.1:55432/archiv`
   - `quarkus.datasource.username` = `archiv_app`
   - `quarkus.datasource.password` = das beim Anlegen von `archiv_app` verdeckt gesetzte Passwort
   - `quarkus.liquibase.username` = `archiv_owner`
   - `quarkus.liquibase.password` = das beim Anlegen von `archiv_owner` verdeckt gesetzte Passwort
   ```sh
   chmod 600 "$HOME/.config/urinet-archiv/datenbank/"*
   ```

   Diese geschützte SmallRye-Konfigurationsquelle wird von den Profilen `lokal` und `werkzeug` gemeinsam verwendet.
   Zugangsdaten stehen weder in Befehlen noch in Umgebungsvariablen oder im Repository. Die explizite JDBC-Adresse
   sorgt dafür, dass PostgreSQL-Dev-Service nicht gestartet wird; MinIO-Dev-Service bleibt für die Mandantenanlage
   im Profil `lokal` verfügbar.
7. **Mandantenkonfiguration exportieren.** Das Admin-Kommando schreibt eine Datei mit Rechten 600; die Datei
   geschützt auf den Mac übertragen. Nur diese Konfiguration übernehmen, nicht Produktivdatenbank-Zugangsdaten,
   Belege oder Produktivzugänge:
   ```
   archiv mandant konfiguration exportieren "<mandant-code>" "<export-datei>"
   ```

   Die Exportdatei enthält die Mandantenkonfiguration, aber keine Dokumente, Zugangsdaten oder Datenbankverbindung.

## 2. Mandant vorbereiten

Die lokale Vorbereitung läuft im Profil `lokal`, nicht im gepackten JAR. Nur Mandantencodes mit einer
Startkonfiguration unter `backend/src/main/resources/seed/<code>/` sind zulässig; fehlt sie, bricht das Kommando mit
`SEED_FEHLT` ab. Pro Datenbank und Mandant gelingt `mandant anlegen` nur einmal: auch ein erneuter Aufruf mit
demselben Namen wird mit `MANDANT_EXISTIERT` abgelehnt. Den Mandanten mit demselben Code und **demselben Namen wie im
Archiv** in der dauerhaften PostgreSQL-Datenbank anlegen. Der Name steht im Prompt, und die exportierte Konfiguration
ersetzt ihn nicht; ein anderer Name ergäbe einen anderen Prompt als im Archiv.

Quarkus/Maven zerlegt Argumente mit Leerzeichen trotz Shell-Anführungszeichen. Deshalb die Hilfsbefehle aus `tools/`
verwenden. Im Repository-Wurzelverzeichnis ausführen; sie quotieren die Argumente für Quarkus. `JDK_JAVA_OPTIONS`
gilt dabei nur für den gestarteten Maven-Prozess und wird nicht in der aufrufenden Shell gesetzt:

```
python3 tools/mandant-lokal.py anlegen "<mandant-code>" "<mandant-name>" \
  --datenbank-konfiguration "$HOME/.config/urinet-archiv/datenbank"
```

Den Erfolg in der Ausgabe prüfen und den Dev-Modus mit Ctrl+C beenden, bevor das nächste Kommando startet.

Danach die exportierte Konfiguration (Pfad absolut angeben) in denselben lokalen Mandanten und dieselbe dauerhafte Datenbank einspielen:

```
python3 tools/mandant-lokal.py einspielen "<mandant-code>" "<export-datei>" \
  --wer "<einspielende-person>" \
  --datenbank-konfiguration "$HOME/.config/urinet-archiv/datenbank"
```

Auch danach den Erfolg prüfen und mit Ctrl+C beenden. `--wer` bezeichnet die einspielende Person, nicht den Mandanten.
`einspielen` wird hier ausschliesslich im Profil `lokal` verwendet; eine abweichende KI-Freigabe aus der Datei wird
nicht übernommen. Falls das Kommando ausdrücklich zu bestätigende Einstellungen meldet, zuerst den Befund prüfen
und nur die darin genannten Schlüssel mit `--bestaetigt <schluessel,…>` freigeben:

```
python3 tools/mandant-lokal.py einspielen "<mandant-code>" "<export-datei>" \
  --wer "<einspielende-person>" --bestaetigt "<schluessel,…>" \
  --datenbank-konfiguration "$HOME/.config/urinet-archiv/datenbank"
```

Die Einrichtung erzeugt ein lokales Mandantenschema und einen lokalen Bucket; die exportierte Konfiguration ersetzt
den Seed des neu angelegten Mandanten. Es werden keine Belege eingelesen. PostgreSQL und die geschützte Konfiguration
bleiben für alle späteren Aufrufe im Profil `werkzeug` verfügbar; es gibt keine Wegwerf-Datenbank und keinen zweiten
Provisionierungsweg.

## 3. Auswerten

**Entscheid Fabian vom 28.12.2026:** Auch für echte Belege läuft die Auswertung ausschliesslich mit dem gepackten JAR,
nicht mit `mvn quarkus:dev`. Im Verzeichnis `backend` ausführen:

```
mvn package
java -Dquarkus.profile=werkzeug \
  -Dsmallrye.config.source.file.locations="$HOME/.config/urinet-archiv/datenbank" \
  -Dquarkus.s3.endpoint-override=http://127.0.0.1:9000 \
  -jar target/quarkus-app/quarkus-run.jar \
  vorschlag auswerten "<mandant>" "<ordner>" --modell "<modellname>"
```

- Dev- und Teststarts sind nur für einen ausdrücklich synthetisch gekennzeichneten Bestand erlaubt
  (`archiv.vorschlag.datenbestand=synthetisch`); ohne diese Kennzeichnung bricht das Kommando vor der Auswertung ab.
  Sie ist im Testprofil gesetzt, in Dev standardmässig nicht. Echte Belege gehören ausschliesslich in den JAR-Aufruf
  mit Profil `werkzeug`.
- Das JAR verbindet sich ausschliesslich mit der lokalen Datenbank aus der Vorbereitung. Die geschützte
  Konfigurationsquelle enthält dafür die lokalen PostgreSQL-Verbindungswerte. Die JVM-Eigenschaft
  `quarkus.s3.endpoint-override` setzt den erforderlichen lokalen S3-Endpunkt; das Profil verwendet anonyme
  S3-Zugangsdaten, und `vorschlag auswerten` führt keine S3-Zugriffe aus. Produktive S3-Endpunkte und Zugangsdaten
  gehören nicht in die Konfiguration. Das JAR startet keine Dev Services und führt nur `vorschlag auswerten` aus.
- `<ordner>` enthält die Originale (PDF, JPEG, PNG, TIFF, HEIC). Unterordner werden nicht durchsucht.
- `<modellname>` bezeichnet das tatsächlich geladene Modell, nicht nur den Alias des Modelldienstes; dieser Name wird
  in die Vorschlagsdatei geschrieben. Erlaubt sind 1 bis 100 ASCII-Zeichen: Das erste Zeichen muss ein Buchstabe oder
  eine Ziffer sein; danach sind Buchstaben, Ziffern, Punkt, Unterstrich, Bindestrich, Schrägstrich, Doppelpunkt, `@`
  und `+` erlaubt (zum Beispiel `name:7b` oder `name@q4_k_m`). Dieselbe Regel gilt beim Lesen und Schreiben der Datei
  sowie beim Zurückschreiben ins Archiv. Andere Werte werden mit einer Meldung abgelehnt.
- Bei erfolgreicher Auswertung entsteht neben dem Original `<voller Dateiname>.vorschlag.json` (Format
  `urinet-vorschlag-v1`, höchstens 64 KiB, Rechte 600). Nicht unterstützte Dateien werden nicht ausgewertet.
- Die Ausgabe nennt je ausgewertetem Original die laufende Nummer und den Status sowie am Schluss die Zähler
  einschliesslich nicht unterstützter Dateien, nie Dateinamen oder Werte.
- «Renderfrist erreicht» zeigt an, dass QR-Code oder Seitenbild fehlen können. Zum erneuten Auswerten die betroffene
  Vorschlagsdatei nach eigener Prüfung entfernen; das Original bleibt erhalten.
- Eine vorhandene Vorschlagsdatei mit passender Prüfsumme wird übersprungen; der Lauf ist wiederholbar. Nach einem
  Abbruch genügt es, das Kommando erneut zu starten.
- Exit-Code 0: alle unterstützten Originale ausgewertet oder übersprungen. 1: mindestens ein Original ohne Ergebnis
  oder mit Fehler, oder eine Voraussetzung fehlt. 2: falscher Aufruf. 3: technischer Fehler.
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
   - Die dauerhafte lokale Datenbank und ihre geschützte Konfiguration bleiben für die lokale Erstklassifizierung
     erhalten. Nur wenn auch diese nicht mehr verwendet wird, Datenbank und Zugangsdaten kontrolliert entfernen.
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
   Eine eigene Token-Datei mit Rechten 600 ist ebenfalls zulässig. Wird `--token-datei` angegeben, wird
   ausschliesslich diese Datei gelesen; fehlt sie, ist sie unlesbar oder ungültig, bricht das Werkzeug mit einer
   Meldung ab und fragt den Schlüsselbund nicht ab. Ohne `--token-datei` liest das Werkzeug zuerst den Schlüsselbund
   und danach die Standarddatei `~/.config/urinet-archiv/klassifizieren-token`. Das Token darf nie als Argument oder
   Umgebungsvariable übergeben werden.
2. LM Studio muss unter demselben macOS-Benutzerkonto laufen wie das Klassifizierungswerkzeug. Vor jeder Abholung
   prüft das Werkzeug den Listener am Modellport mit `lsof`; es fährt nur fort, wenn der Listener dem eigenen Konto
   gehört. Ein fehlender oder fremder Listener verhindert die Abholung. Die Prüfung verwendet feste Prozessargumente,
   keine Shell-Auswertung.
3. Für diese Betriebsart dieselbe dauerhafte lokale PostgreSQL-Datenbank und die exportierte Mandantenkonfiguration
   aus den Abschnitten 1 und 2 verwenden; keine zweite Datenbank anlegen. Das gepackte JAR mit dem Profil
   `werkzeug`, der geschützten Konfigurationsquelle und dem laufenden LM Studio starten:
   ```sh
   java -Dquarkus.profile=werkzeug \
     -Dsmallrye.config.source.file.locations="$HOME/.config/urinet-archiv/datenbank" \
     -Dquarkus.s3.endpoint-override=http://127.0.0.1:9000 \
     -jar target/quarkus-app/quarkus-run.jar \
     klassifizierung lokal "<mandant>" --archiv "<tailnet-url>"
   ```
   Das Profil `werkzeug` ist nur im gepackten JAR mit `LaunchMode.NORMAL` zulässig. Entwicklungs- und Teststarts
   verweigern ein produktives Token oder eine nichtlokale Archivadresse. Das Werkzeug fragt standardmässig alle zwei
   Minuten ab; das Intervall ist über
   `archiv.klassifizierung.intervall` konfigurierbar. Vor jedem Abholen prüft das Werkzeug den Portbesitzer und,
   ausser im Trockenlauf, LM Studio mit `GET /v1/models`; bei einem Fehler holt es keine Dokumente und versucht es im
   nächsten Durchgang erneut. Bei `--einmal` oder `--trockenlauf` endet der Aufruf stattdessen mit einem Fehler.
   Die Abholgrenze pro Token beträgt standardmässig sechs Abfragen je Minute; sie zählt auch leere Antworten.
   Das Archiv liefert je Token insgesamt höchstens fünf offene Sperren gleichzeitig. Erreicht das Token
   die Abholgrenze, ist die Antwort leer.
   `--einmal` führt nur eine Abfrage aus. `--trockenlauf` holt bereitgestellte Einträge ab, ruft kein Modell auf,
   schreibt keinen Vorschlag zurück und gibt jede Sperre wieder frei. Mit aktivem `archiv.ki.stub` bricht das Werkzeug
   vor Tokenzugriff und Abholung ab.
   Die Abholung legt trotzdem Sperren an. Da das Archiv bei der Reihenfolge auch die bisherigen Sperren je Dokument
   berücksichtigt, kann ein Trockenlauf die Reihenfolge einer späteren Abholung verändern.
4. Ist das Archiv nicht erreichbar, versucht es im Dauerbetrieb nach dem Intervall erneut; mit `--einmal` oder
   `--trockenlauf` endet der Aufruf mit einem Fehler. Ist LM Studio nach erfolgreicher
   Bereitschaftsprobe während der Klassifizierung nicht mehr erreichbar, wird die aktuelle Sperre freigegeben.
   Antwortet nur ein Aufruf nicht, folgt das nächste Dokument; ist der Modellport geschlossen, gibt das Werkzeug auch die
   übrigen Sperren frei. Im Dauerbetrieb versucht es in beiden Fällen nach dem Intervall erneut; mit `--einmal` endet
   der Aufruf mit einem Fehler. Ein Modellresultat
   ohne Ergebnis gibt ebenfalls nur die aktuelle Sperre frei; danach wird das nächste Dokument bearbeitet.
   `KEIN_ZUGANG` und `KEINE_ART` beenden das Werkzeug. Bei HTTP 409 `DOKUMENT_GEAENDERT` oder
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

Das Profil `werkzeug` ist ausschliesslich für das gepackte JAR bestimmt; es startet keinen Dev-Modus und keine Dev
Services. Die gemeinsame Datenbankverbindung und die Rollen `archiv_app` und `archiv_owner` stehen in der geschützten
Konfigurationsquelle aus Abschnitt 1. Für das gepackte Profil wird der lokale S3-Endpunkt als JVM-Eigenschaft
`quarkus.s3.endpoint-override=http://127.0.0.1:9000` gesetzt; das Werkzeug verwendet anonyme S3-Zugangsdaten und greift
nicht auf den Objektspeicher zu. Produktivdatenbank-Zugangsdaten oder Produktiv-S3-Werte gehören nie in diese
Konfiguration.

Bei einer Aktualisierung Archiv und Werkzeug-JAR aus demselben freigegebenen Stand zusammen aktualisieren. Den
LaunchAgent vor dem Update anhalten und nach dem Update den manuellen Rauchtest mit `--einmal --trockenlauf`
ausführen, bevor der LaunchAgent wieder startet.

Die JDBC-Adresse muss `127.0.0.1` verwenden. App- und Liquibase-Zugangsdaten gehören nur zur lokalen Datenbank und
dürfen nicht aus der Produktivkonfiguration übernommen werden. PostgreSQL muss laufen, wenn eines der beiden
gepackten Werkzeuge gestartet wird.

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
    <string>-Dsmallrye.config.source.file.locations=GESCHUETZTER_PFAD_ZUM_DATENBANKVERZEICHNIS</string>
    <string>-Dquarkus.s3.endpoint-override=http://127.0.0.1:9000</string>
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

Im plist den Platzhalter für die Konfigurationsquelle durch den vollständigen lokalen Pfad ersetzen; launchd expandiert
`$HOME` in `ProgramArguments` nicht. Der Prozess liest das Token weiter aus dem Schlüsselbund (Schritt 1) und fragt LM Studio ausschliesslich unter
`127.0.0.1` ab; `localhost` und `[::1]` werden von der Startprüfung nicht unterstützt. Vor der Inbetriebnahme den
manuellen Rauchtest mit
`--einmal --trockenlauf` ausführen: Er prüft Archivzugriff und gibt Sperren frei, ruft kein Modell auf und schreibt
keinen Vorschlag. Danach den Prozess beenden, bevor der LaunchAgent aktiviert wird. Echte Belege werden nur auf dem
verschlüsselten Datenträger des eigenen, für Entwicklungs-Agenten nicht lesbaren Benutzerkontos verarbeitet.
