# Drive-Import (Aufgabe 4.8)

Einmaliger Import eines lokalen Ordners ins UriNet Archiv (Spec 01, Requirement 12). Das Werkzeug liest Dateien
rekursiv und lädt jede über `POST /api/v1/dokumente` hoch, mit ihrem Ordnerpfad als Hinweis. Jede Datei wird einem
Quelllauf zugeordnet. Das Archiv behandelt sie wie jeden Upload: Prüfsumme, Dublettenprüfung, Verarbeitung und
Eingangskorb. Es archiviert nie direkt (Req 12.8; Spec 09, Req 10.7).

## Bauen

```sh
mvn -B -ntp -f tools/drive_import/pom.xml verify
# ergibt tools/drive_import/target/drive-import-1.0.0.jar (Java 25)
```

## Token

Der `inhaber` stellt ein API-Token mit Scope `import` aus (`POST /api/v1/api-tokens`); dafür ist eine frische
Passkey-Anmeldung erforderlich. Alternativ stellt das Betreiber-Kommando das Token ohne Step-up aus. Sowohl der echte Import als
auch der Trockenlauf brauchen das Token: Beide fragen vor dem Lauf den Archivbestand in Batches nach Prüfsummen ab
und melden den Quelllauf samt Zählern zurück. Im echten Lauf zählen vorab erkannte Dateien im Schlussbericht als
«schon vorhanden» und stehen nicht unter «Nicht übernommen»; die Abschlussmeldung des Quelllaufs berücksichtigt sie
zusätzlich. Das Werkzeug liest das Token nur aus einer Datei, nie aus einer Umgebungsvariable, und schreibt es nie
in die Ausgabe.

```sh
mkdir -p ~/.config/urinet-archiv
# Token in die Datei schreiben, dann:
chmod 600 ~/.config/urinet-archiv/token
```

Gesucht wird der Reihe nach: `--token-datei <pfad>`, dann der Pfad aus `ARCHIV_TOKEN_DATEI`, dann
`~/.config/urinet-archiv/token`. Das Werkzeug bricht ab, wenn die Datei nicht dem aktuellen Benutzer gehört, ein
symbolischer Link ist, andere Rechte als 600 oder 400 hat (auch Ausführen) oder kein gültiges Token enthält.

## Mac-Eingangsordner

Der Unterbefehl `eingang` beobachtet standardmässig `~/UriNet-Archiv-Eingang`. Eine Datei wird erst übertragen,
wenn Grösse und Änderungszeit mindestens 30 Sekunden unverändert sind. Danach wird sie in `.arbeitskopien/`
kopiert; Hash und Upload laufen von dieser Kopie. Ändert sich das Original während der Kopie, wird die Kopie
verworfen und die Wartezeit beginnt neu. Vor dem Upload prüft der Dienst den Dateiinhalt auch dann, wenn Grösse
und Änderungszeit unverändert sind. Bereits endgültig beantwortete Dateien werden bei unveränderten Metadaten
nicht bei jedem Scan neu gehasht. Nach einem Prozessabbruch entfernt der nächste Start nur eigene Arbeitskopien
aus `.arbeitskopien/`; kann eine eigene Kopie nicht entfernt werden, meldet der Dienst das und startet trotzdem.
Vor jedem erneuten Verschieben nach einer angenommenen oder abgelehnten Antwort prüft er die Prüfsumme nochmals;
eine geänderte Fassung wird erneut hochgeladen. Bei 429 bleibt die Datei bis zum Ablauf von `Retry-After` liegen; der
Hintergrunddienst plant den nächsten Versuch ohne den Prozess zu blockieren, auch wenn die Frist länger als eine
Stunde ist. Fehlt ein gültiger Header, wartet er mindestens eine Stunde. Danach prüft der nächste Scan die aktuelle
Fassung erneut und erstellt eine neue Arbeitskopie. Das Original wird erst nach
erfolgreichem Upload verschoben. Der Name des
Unterordners ist der Hinweis; der Dateiname wird separat als Multipart-Dateiname gesendet. Unterordner werden über
`~/.config/urinet-archiv/eingang.properties` einer Quelle zugeordnet; nicht aufgeführte Ordner verwenden
`mac-ordner`.

### Installation in fünf Schritten

1. Das Werkzeug bauen:
   ```sh
   mvn -B -ntp -f tools/drive_import/pom.xml verify
   ```
2. Ein API-Token mit Scope `import` in `~/.config/urinet-archiv/token` ablegen und schützen:
   ```sh
   chmod 600 ~/.config/urinet-archiv/token
   ```
3. Den Eingangsordner und den LaunchAgent einrichten:
   ```sh
   java -jar tools/drive_import/target/drive-import-1.0.0.jar eingang einrichten
   ```
4. `~/.config/urinet-archiv/eingang.properties` bearbeiten. Beispiel:
   ```properties
   stabilitaet-sekunden=30
   Rechnungen=rechnungen
   Lohn=lohn
   ```
5. Den Agenten jetzt laden und die Einrichtung prüfen; beim nächsten Anmelden startet launchd ihn automatisch:
   ```sh
   launchctl bootstrap "gui/$(id -u)" "$HOME/Library/LaunchAgents/ch.urinet.archiv-eingang.plist"
   java -jar tools/drive_import/target/drive-import-1.0.0.jar eingang status
   ```

`eingang einrichten` erstellt zusätzlich `hochgeladen/`, `fehler/` und die Standard-Konfiguration, überschreibt eine
bereits vorhandene Zuordnung aber nicht. Angenommene Dateien und Dubletten landen unter
`hochgeladen/JJJJ-MM/`. Ablehnungen kommen mit einer Datei `<name>.grund.txt` nach `fehler/`. Kann die Notiz zu einer
Ablehnung nicht geschrieben werden, nennt das Fehlerprotokoll den Ablehnungsgrund, aber keinen Dateinamen. Ein HTTP 429 mit
gültigem `Retry-After` wird abgewartet und danach mit der aktuellen Fassung fortgesetzt; auch eine Frist über einer
Stunde wird eingehalten, ohne den Hintergrunddienst zu blockieren. Fehlt die Wartezeit, bleibt die Datei mindestens
eine Stunde unverändert im Eingangsordner. Bei 5xx, Netzfehlern oder unbestätigten Antworten bleibt sie ebenfalls
liegen und wird später erneut versucht. Ein lokaler Dateifehler hält nur diese Datei zurück; die übrigen werden weiter
verarbeitet. Nach fünf fehlgeschlagenen Versuchen zeigt `eingang status` die Anzahl vorübergehend fehlgeschlagener Dateien;
der Dienst versucht sie weiter. Versteckte Dateien, `hochgeladen/`,
`fehler/` sowie Dateien mit den Endungen `.download`, `.crdownload` und `.part` werden ignoriert. Der Dienst löscht
keine Dateien und schreibt das Token weder in die launchd-Konfiguration noch in Protokolle. Bei HTTP 401 oder 403
hält der Mac-Eingang die Dateiübertragung an; die Dateien bleiben im Eingangsordner und werden nicht nach `fehler/`
verschoben. `eingang status` zeigt «läuft» und zusätzlich «angehalten» mit HTTP-Status, den nächsten Zugangsversuch
und den Hinweis, dass ein Neuladen des Dienstes sofort prüft; Token-Datei und Scope `import` prüfen. Vor jedem neuen
Zugangsversuch liest der laufende Dienst die Token-Datei erneut und prüft den Zugang auch bei leerem Eingang über
die Prüfsummen-Abfrage. Ein erfolgreicher Zugangstest allein setzt den wachsenden Abstand nach HTTP 403 beim Upload
nicht zurück; erst ein angenommenes Upload-Ergebnis oder ein geändertes Token setzt ihn zurück. Ist das Archiv im
angehaltenen Zustand kurz nicht erreichbar, wartet der Dienst eine Minute, ohne den Abstand weiter zu erhöhen.
Fehlt die Datei, ist sie leer oder ungültig, meldet der Dienst das klar und wartet weiter,
anfangs eine Minute, danach mit wachsendem Abstand bis höchstens einer Stunde. Nach dem Ersetzen durch ein gültiges
Token ist kein Neustart nötig; Zugangsdaten werden nie ausgegeben. Ein abgelehntes Token erzeugt keine
launchd-Neustartschleife. Fehlt die Tokendatei schon beim Start des Dienstes, endet er mit Code 2; launchd versucht
den Start nach 30 Sekunden erneut. Eine HTTP-413-Antwort ohne Fehlercode wird mit dem Grössenhinweis als abgelehnt
behandelt und nicht automatisch erneut hochgeladen.
Unerwartet beendete Prozesse startet launchd automatisch neu und drosselt schnelle Neustarts.
`eingang status` unterscheidet einen eingerichteten von einem laufenden Dienst.

### Bestehende Installation aktualisieren

Nach einem neuen Build denselben Einrichtungsbefehl erneut ausführen. Die vorhandene `eingang.properties` bleibt dabei
erhalten:

```sh
java -jar tools/drive_import/target/drive-import-1.0.0.jar eingang einrichten
```

Danach den geladenen Dienst entladen und mit der neu geschriebenen Plist wieder laden:

```sh
launchctl bootout "gui/$(id -u)" "$HOME/Library/LaunchAgents/ch.urinet.archiv-eingang.plist"
launchctl bootstrap "gui/$(id -u)" "$HOME/Library/LaunchAgents/ch.urinet.archiv-eingang.plist"
java -jar tools/drive_import/target/drive-import-1.0.0.jar eingang status
```

Ein abgelehnter Zugang bleibt als angehaltener Zustand sichtbar, bis der laufende Dienst nach dem erneuten Lesen der
Token-Datei den Zugang erfolgreich geprüft hat – auch wenn der Eingang leer ist. Warten bei unverändertem Token noch
Dateien, bleibt er bis zum nächsten angenommenen Upload sichtbar. Nach dem Ersetzen der Datei ist kein Neuladen nötig;
`eingang status` nennt den nächsten Prüfversuch, und ein Neuladen prüft sofort.

## Aufruf

```sh
# Trockenlauf: fragt Prüfsummen ab und zählt; überträgt keine PDFs (Req 12.3, Spec 09, Req 10.7)
java -jar tools/drive_import/target/drive-import-1.0.0.jar --trockenlauf \
  --quelle <quellcode> "PFAD_ZUM_ORDNER"

# Import
java -jar tools/drive_import/target/drive-import-1.0.0.jar \
  --quelle <quellcode> --max-wartezeit PT1H "PFAD_ZUM_ORDNER"

# Synthetisches Beispiel für VHF/GSK; Fachgebiet als Klassifikationscode übergeben
java -jar tools/drive_import/target/drive-import-1.0.0.jar --altbestand \
  --klassifikation fachgebiet=bad "$HOME/Altbestand-Synthetisch"
```

| Option | Bedeutung |
| --- | --- |
| `-n`, `--trockenlauf` | Prüfsummen abfragen, zählen und auflisten; keine PDFs übertragen |
| `--quelle CODE` | Quellcode aus dem Register (Standard: `drive`) |
| `--altbestand` | Reihenordner als Dokumentart verwenden; nur für VHF/GSK |
| `--archiv URL` | Adresse des Archivs (Standard `https://archiv.apps.urinet.ch`; `http` nur für `localhost`) |
| `--token-datei DATEI` | Datei mit dem API-Token |
| `--max-wartezeit DAUER` | Obergrenze je `Retry-After` bei erreichtem Upload-Kontingent (Standard: `PT1H`) |
| `--klassifikation CODE=WERT` | Klassifikationswert mit Code; wiederholbar, beim Import zusammen mit `--altbestand` erforderlich |
| `--art CODE` | Dokumentart für die Vorbelegung; nicht zusammen mit `--altbestand` |
| `-h`, `--hilfe` | Hilfe |

`--max-wartezeit` verwendet ISO-8601-Dauern, zum Beispiel `PT30M` oder `PT2H`. Der Standard von einer Stunde
entspricht dem rollenden Stundenfenster des Upload-Kontingents und erlaubt das vom Archiv gemeldete `Retry-After`
bis zum Fensterende. Die Obergrenze gilt je Antwort, nicht für die Gesamtdauer; wiederholte Drosselungen können den
Lauf daher länger anhalten. Für 1'000 Dateien mit durchschnittlich 5 MiB sind wegen des Limits von 200 Uploads und
1024 MiB je Stunde mindestens rund fünf Stunden reine Kontingentzeit einzuplanen. Bei grösseren Dateien bestimmt
das Bytekontingent die Dauer; Upload- und Verarbeitungszeit kommen hinzu.

Exit-Codes: `0` alles übertragen oder schon vorhanden, `1` mindestens eine Datei abgelehnt, `2` Aufruf oder
Token-Datei ungültig, `3` Lauf abgebrochen (Token abgelehnt, 401/403, auch ohne Fehlercode), `4` eine gültige
Kontingentwartezeit fehlt oder überschreitet die eingestellte Obergrenze.

Bei HTTP 429 zeigt das Werkzeug eine Fortschrittsmeldung ohne Dateinamen, wartet nach `Retry-After` und fährt mit
derselben Datei fort. Eine Unterbrechung mit Ctrl+C oder SIGTERM schliesst den Quelllauf als abgebrochen ab; die
Quelllauf-ID steht bereits in der Startausgabe. Die Quelldateien bleiben unverändert und derselbe Import kann neu
gestartet werden. Überschreitet die
gemeldete Wartezeit `--max-wartezeit` oder fehlt sie, hält das Werkzeug mit Exit-Code 4 an, ohne die Datei als
abgelehnt zu zählen. Erhöhe bei Bedarf die Obergrenze, z. B. `--max-wartezeit PT2H`, und starte den Import erneut.
Bei 5xx und Netzwerkfehlern bleiben es höchstens fünf Versuche. Ein zweiter Lauf über denselben Ordner ist
unschädlich: Das Werkzeug fragt vorhandene Prüfsummen zuerst ab, zählt Dateien, die bereits im Archiv liegen, als
«schon vorhanden» und lädt sie nicht erneut hoch (Req 12.4). Diese Dateien stehen nicht unter «Nicht übernommen».

Wurde der Prozess hart beendet (z. B. Stromausfall oder `SIGKILL`), kann er den Quelllauf nicht selbst abschliessen.
Mit einer berechtigten Archiv-Rolle die letzten Läufe der Quelle lesen und einen noch laufenden Lauf anhand seiner ID
finden:

```text
GET /api/v1/quellen/<quellcode>/laeufe
```

Den Lauf mit Scope `import` als abgebrochen schliessen, bevor derselbe Import erneut gestartet wird:

```text
POST /api/v1/quellen/laeufe/<lauf-id>/abschliessen
{"abgebrochen":true}
```

## Hinweis aus dem Ordnerpfad (Req 12.2)

Jede Datei bekommt den Hinweis `Drive-Import; Ordner: <pfad>`, dazu erkannte Muster. Die KI wertet den Hinweis aus
(ab Aufgabe 3.2); das Werkzeug setzt selbst keine Metadaten.

| Ordner | Zusatz im Hinweis |
| --- | --- |
| `Kunden/<Kunde>/Rechnungen/…` | `Partner: <Kunde>; Art: AUSGANGSRECHNUNG` |
| `…/Offerten/…` (irgendwo im Pfad) | `Art: OFFERTE` |
| `Kunden/<Kunde>/…` | `Partner: <Kunde>` |
| `Buchhaltung <Jahr>/…` | `Bereich: Buchhaltung; Jahr: <Jahr>` |

## Was nicht übertragen wird (Req 12.5, 12.6)

- Google-Formate (`.gdoc`, `.gsheet`, `.gslides` u. a.): Liste «Bitte als PDF exportieren».
- Office-Dateien (`.docx`, `.xlsx`, `.pptx`, `.odt`, `.rtf` u. a.), E-Mails (`.eml`, `.msg`) und Archive (`.zip`,
  `.7z`, `.rar` u. a.): in Phase 1 nicht übernommen.
- Versteckte Dateien und Systemdateien (`.DS_Store`, `desktop.ini`, `~$…`), alle Dateien in versteckten Ordnern
  (z. B. `.tmp.drivedownload`, `.tmp.driveupload` von Google Drive für Desktop) sowie symbolische Links; Links folgt
  das Werkzeug nie.

Alles, was nicht übertragen wurde, steht mit Pfad und Grund unter «Nicht übernommen», auch Dateien, die das Archiv
abgelehnt hat (z. B. zu gross, Dateityp unbekannt).

Jeder Aufruf startet einen Quelllauf. Beim Trockenlauf und vor einem echten Lauf berechnet das Werkzeug lokale
SHA-256-Prüfsummen und fragt das Archiv in Batches von höchstens 1'000 ab; der Trockenlauf lädt keine
Dokumentdateien hoch. Kann das Archiv den Quelllauf nicht starten, werden keine Dateien hochgeladen und es gibt
keinen Quelllauf-Zählerbericht; 401 und 403 beenden den Befehl mit Exit-Code 3, andere Ablehnungen mit Exit-Code 1.
Ändert sich eine Datei nach der Vorprüfung, fragt das Werkzeug ihre neue Prüfsumme nochmals ab. Ist sie noch nicht
im Archiv, wird der geänderte Dateiinhalt hochgeladen; ist die Prüfsumme schon vorhanden, wird die Datei
übersprungen. Scheitert die erneute Nachfrage, zählt es die Datei als abgelehnt und fährt mit den übrigen Dateien
fort. 401 und 403 brechen den gestarteten Lauf mit Exit-Code 3 ab. Der Schlussbericht enthält die Quelllauf-ID und
die vom Archiv bestätigten Zähler. Ein echter Lauf übergibt die Quelllauf-ID bei jedem Upload; der Abschluss
berücksichtigt auch Dateien, die vor dem Upload als «schon vorhanden» erkannt wurden.

## VHF/GSK-Altbestand (Aufgabe 10.5)

`--altbestand` verwendet den ersten Unterordner als Reihe und sendet den dazugehörigen Dokumentart-Code als
unbestätigte Vorbelegung. Erkannt werden `Bulletin`, `Merkblatt`, `Protokoll` und `Jahresbericht`, unabhängig von
Gross- und Kleinschreibung. Pro Datei muss genau ein Jahr von 1900 bis 2099 im Pfad oder Dateinamen vorkommen;
mehrdeutige oder fehlende Angaben sowie unbekannte Reihen werden übersprungen und begründet.

Eine Ausgabenummer erkennt das Werkzeug nur bei einem Dateinamen wie `3.pdf`, `Ausgabe-3.pdf`, `3-2026.pdf` oder
`2026-3.pdf`. Andere Namen werden weiterhin hochgeladen, aber im Bericht als «Ausgabe-Nr. nicht erkannt» gezählt.
Die Klassifikation wird mit ihrem Code übergeben, zum Beispiel `--klassifikation fachgebiet=bad`; für mehrere Werte
die Option wiederholen. `--art` ist mit `--altbestand` nicht zulässig. Im Trockenlauf ist keine Klassifikation nötig.

Der Laufbericht zählt die Dateien je Dokumentart und Jahr im Quellordner. Die Lückenprüfung ist ausdrücklich nicht
lokal nachgebildet: Massgeblich ist der serverseitige Lückenbericht. Das Import-Token darf nur `POST /dokumente`
aufrufen; die geschützte Berichtsschnittstelle verlangt eine Archiv-Rolle. Der CLI-Import gibt deshalb keine
Lückenfreiheit vor. Ein Bericht, der die Dokumente dieses konkreten Importlaufs im Eingangskorb einbezieht, bleibt
Teil der offenen Abnahme von Aufgabe 10.5.

## Schlussbericht (Req 12.7)

```
Gefunden:        7
Übertragen:      1
Schon vorhanden: 2
Übersprungen:    3
Abgelehnt:       1
Kontrolle: 7 = 1 + 2 + 3 + 1 (geht auf)
```

## Lokal vorbereitete Vorschläge (Spec 09, Req 17, Aufgabe 29.14)

Den Befehl erst nach dem Deploy von Aufgabe 29.12 verwenden.

Vor dem Start im Quellenregister des Mandanten die Quelle `drive` anlegen oder mit `--quelle CODE` eine dort
bereits vorhandene Quelle angeben. Das Werkzeug legt keine Quelle automatisch an; dies gilt auch im Trockenlauf.

```
java -jar drive-import.jar [--max-wartezeit PT1H] vorschlaege [--trockenlauf] [--quelle drive] [--archiv URL] \
    [--token-datei PFAD] [--protokoll PFAD] ORDNER
```

Lädt jedes Original im Ordner (nicht rekursiv) zusammen mit seiner Vorschlagsdatei hoch
(`POST /api/v1/dokumente`, Formularteil `vorschlag`, genau eine Datei je Anfrage). Die Vorschlagsdatei liegt
neben dem Original und heisst `<voller Dateiname des Originals>.vorschlag.json` (UTF-8, höchstens 64 KiB,
`format` `urinet-vorschlag-v1`, `sha256` = SHA-256 des Originals in Kleinbuchstaben). Vor dem Upload prüft
das Werkzeug Grösse, `format`, Hülle (`sha256`, `modell`, `felder`) und SHA-256.

- Originale ohne Vorschlagsdatei (`OHNE_VORSCHLAG`) und verwaiste Vorschlagsdateien (`VERWAIST`) werden
  gezählt und übersprungen, nie ohne Vorschlag hochgeladen. Lokal ungültige Vorschläge
  (`VORSCHLAG_UNGUELTIG` mit lokalem Code) werden nicht hochgeladen und führen zu Exit-Code 1.
- Optionen gehören nach `vorschlaege`. `--trockenlauf` liest und prüft alles, fragt nur Prüfsummen ab und lädt
  nichts hoch. Auch der echte Lauf fragt vor dem Upload die Prüfsummen ab.
- Quelllauf: Die Zähler des Archivs werden mit den lokalen verglichen (`gefunden = übertragen + schon vorhanden
  + übersprungen + abgelehnt`).
- Bei einer verlorenen Upload-Antwort kann eine Wiederholung im Archiv zusätzlich gezählt werden. Dann weichen die
  Server- und Lokalzähler ab; der Lauf meldet «Die Zähler des Archivs weichen von den lokalen Zählern ab» und endet
  mit Exit-Code 1, auch wenn keine Datei doppelt gespeichert wurde.
- Wiederholbar: Dubletten gelten als `SCHON_VORHANDEN`; ein erneuter Lauf nach Abbruch überträgt nur den Rest.
- Vorab erkannte Prüfsummen zählen in der lokalen Ausgabe als «schon vorhanden». Antwort 422
  (z. B. `VORSCHLAG_UNGUELTIG`): Eintrag abgelehnt, Lauf geht weiter. Bei 429 wartet das Werkzeug wie beim
  Drive-Import nach `Retry-After` und fährt fort; fehlt der Wert oder übersteigt er `--max-wartezeit`, hält der Lauf
  an und schliesst den Quelllauf ab (Exit-Code 4), ohne Original oder Vorschlag zu verschieben oder zu löschen.
  Bei 5xx und Netzfehlern folgen höchstens fünf Versuche, danach Abbruch (Exit-Code 3). 401 und 403 brechen sofort ab.
- Abgelehnte Dateien vor dem nächsten Lauf korrigieren oder entfernen.
- Fehlt bei einem neu angelegten Dokument die Annahmebestätigung für den Vorschlag, bricht der Lauf nach dieser
  Datei ab (Exit-Code 5). Das angelegte Dokument im Archiv prüfen.
- Geht die Antwort auf einen erfolgreichen Upload verloren, meldet die Wiederholung die gespeicherte Datei als
  Dublette; die Quelldateien bleiben unverändert und werden nicht doppelt gespeichert.
- Originale und Vorschlagsdateien werden nie gelöscht oder verschoben.
- Das lokale Modell kann auch bei hoher Sicherheit falsche Werte liefern. Beim Bestätigen jedes Feld prüfen.
- Ausgaben zeigen nur laufende Nummer, Status und Fehlercode. Die Zuordnung Nummer zu Dateiname steht nur im
  Protokoll (Standard `~/.config/urinet-archiv/vorschlaege.protokoll`, Rechte 600). Nur leere Dateien und
  Protokolle mit Kopfzeile `# Lauf` werden fortgeschrieben.

Exit-Codes: 0 in Ordnung, 1 abgelehnt/ungültig/Zähler weichen ab, 2 Aufruf, Token oder Protokoll ungültig,
3 abgebrochen oder Quelllaufabschluss fehlgeschlagen, 4 Upload-Kontingent über der Warteobergrenze, 5 Annahme nicht
bestätigt.
Scheitert der Abschluss nach Wiederholungen, nennt das Werkzeug die Quelllauf-ID. Vor einem erneuten Start den Lauf
mit dieser ID über `POST /api/v1/quellen/laeufe/{id}/abschliessen` abschliessen; dafür ist ein berechtigter
Archivzugang nötig. Für einen echten Lauf lautet der Inhalt `{"abgebrochen":true}`. Für einen Trockenlauf
werden aufgehende Zähler angegeben, zum Beispiel
`{"zaehler":{"gefunden":0,"neu":0,"dublettePruefsumme":0,"dubletteFachlich":0,"uebersprungen":0,"fehler":0}}`.
Ist der Abschluss bereits erfolgt, wird ein fehlender Zählerabgleich gemeldet (Exit-Code 1, sofern kein anderer
Abbruch vorliegt).

Die fortlaufende lokale Erstklassifizierung im laufenden Betrieb verwendet die lokale Instanz und die separaten
Pull-Endpunkte mit Token-Scope `klassifizieren`. Einrichtung, Start, Trockenlauf, Sperren und optionale Einrichtung
als macOS-Benutzerdienst sind in [Belege lokal auswerten](../../docs/betrieb/lokale-vorschlaege-mac.md#5-lokale-erstklassifizierung-im-laufenden-betrieb)
beschrieben.

## Tests

- Unit-Tests im Werkzeug: `mvn -B -ntp -f tools/drive_import/pom.xml verify`.
- Szenarien gegen das echte Archiv (Dev Services): `backend/src/test/resources/features/importe/drive-import.feature`.
  Das Backend kompiliert die Quellen des Werkzeugs dafür als Testquellen mit (`build-helper-maven-plugin`).
