# Entwurf: Nachweise zur Restore-Probe

Stand: 17.12.2026. Go-live ist am 18.12.; die Bedienwege werden bis 17.12.
benötigt. Dieser Entwurf sammelt den Nachweisstand für die Aufgaben 31.4 und
31.11–31.15. Der Systemlauf vom 15.12. belegt nur den unten beschriebenen
Umfang; er nimmt keine Gesamtaufgabe ab und setzt keine Haken in `tasks.md`.
Die früheren Workflow-Abfragen erfolgten lesend im Repository
`Urinet-ch/maintenance`; dokumentiert werden nur Lauf-IDs, Status, Zähler und
Datum.

## Systemlauf 15.12.2026

Der erste Lauf von 20:00 bis 20:27 scheiterte, weil Keycloak mit dem zu kleinen
CPU-Anteil zu langsam war. #1411 setzte den Anteil gemäss Req 16.30 auf
0.6 CPU.

Der zweite Lauf von 21:33 bis 21:52 (19 Minuten) war in der Betriebsumgebung
erfolgreich: Stufe A, Mandant `urinet`, Sicherung aus der Nacht vom
15.12.2026, sieben Artefakte. Die Wiederherstellung meldete 266 Versionen,
0 fehlend, 0 überzählig und 0 abweichend. Der Prüflauf meldete 31 Dateien,
31 Versionen, 267 Manifeste und 0 Abweichungen. Das Archiv war danach wieder
erreichbar.

Die Sperrprüfung meldete 245 Versionen ohne Sperre; die Versionen in
Quellstufe A sind gemäss Entscheid vom 06.12.2026 ungesperrt. Workflow-Lauf
`49640762636` vom 15.12.2026 stammt bereits aus der Zweitkopie. Das
Restore-Probe-Skript liest Sicherungsläufe und Artefakte aus dem
Sicherungsbestand. Zum Stand dieses Laufs waren die private Mandantenabdeckung,
eine Restore-Probe auf Stufe B und der Wiederanlauf auf einem neuen System
nicht nachgewiesen. Weitere Angaben und der lokale Stand stehen im
[Laufprotokoll](../betrieb/restore-probe-lauf-2026-12.md).

## Vollexport und erste Restore-Probe auf Stufe B, 17.12.2026

Der Vollexport beider Mandanten auf Stufe B war am 17.12.2026 um 09:27
erfolgreich; beide Sicherungsketten beginnen damit neu. Die Zweitkopie wurde
danach abgeholt (Workflow-Lauf `50012911962`). Die Probe-Buckets beider
Mandanten bestehen; Versionierung und Object Lock sind eingeschaltet.

Die erste Restore-Probe auf Stufe B scheiterte am 17.12.2026
(Workflow-Lauf `50013154544`). Bestanden waren Abruf der Zweitkopie,
Entschlüsselung, Datenbank- und Realm-Wiederherstellung, API-Start und
Anmeldung. Der Schritt «Geschützter Aufruf» scheiterte, weil der zuerst
gewählte Mandant noch kein archiviertes Dokument hatte. Bucket-Wiederherstellung,
Sperrprüfung, Prüflauf und Zählvergleich wurden nicht erreicht. Die Probe gilt
damit als gescheitert, nicht als bestanden oder teilweise bestanden; sie ist
zu wiederholen.

Die Korrektur der Wiederherstellung ist mit #1486 gemergt, aber noch nicht
deployt. Ein Deploy und eine bestandene Restore-Probe beider Mandanten bleiben
Voraussetzung für echte Belege. Die private KI-Freigabe wurde am 17.12.
gesetzt; die zugehörige Ausnahme in Spec 05 ist mit #1488 gemergt. Die
Deploy-Vorprobe mit synthetischen Daten war bestanden; sie ist in
[#1482](https://github.com/Urinet-ch/dokumentenmanagement/pull/1482)
dokumentiert und ist keine Restore-Probe.

## Vor Beginn

Fabian führt die Systemprüfungen im freigegebenen Wartungsfenster selbst aus;
dieses Dokument startet keine Verbindung zur VPS. Bis zum Wechsel ausschliesslich
synthetische Daten der Stufe A verwenden. Keine Secrets, Hashwerte, Adressen,
Pfade, Dokumentinhalte oder Personendaten ins Wechselprotokoll übernehmen.
Platzhalter stehen nie für ausgedachte Betriebswerte. Bei einem offenen
Bedienweg erst die im Infra- beziehungsweise maintenance-Repo freigegebene
Anleitung und deren Stand klären; nicht ersatzweise direkt Docker, restic oder
das Gate auf dem Produktivsystem aufrufen.

Für jeden Schritt gelten **Ort**, **Befehl**, **Erwartung** und **Abbruch**.
Die Reihenfolge ist: lokale Vorprüfung, 31.11, 31.15, 31.12/31.13, 31.14,
danach 31.4. Fehlende Systemwege stehen am Schluss; ein bestandener Teiltest
ersetzt sie nicht. Die lokalen Quellstände `maintenance` `0fd1376` und
`infomaniak-vps` `455c65e` sind nicht als aktueller oder ausgerollter Stand
bestätigt. Vor der Durchführung den freigegebenen Stand prüfen.
Beim erwarteten negativen Test ist ein Fehler nur dann ein Erfolg, wenn auch
die angegebenen Seiteneffekte geprüft sind.

### 16.12. – Ablauf und Schranke

Fabian / Infra / QA: Zuerst 29.10 und die Voraussetzungen 31.11–31.15 sowie
die Ressourcen- und Alarmprüfung freigeben, danach 31.4 mit synthetischen Daten
und Restore-Probe aus der Zweitkopie durchführen. Erst nach dokumentiertem Probe-Ende,
API-Wiederanlauf und Abschluss der Exporte den Schreibstopp im
[Wechseldrehbuch](../betrieb/wechsel-stufe-b.md#vorprüfung--vor-dem-wartungsfenster)
herstellen. Das Gate startet die API nach der Probe wieder; eine Probe nach
dem Schreibstopp ist ohne unabhängig wirksamen Schreibschutz nicht zulässig.
Der Lauf vom 15.12. belegt den oben beschriebenen Teilumfang aus der
Zweitkopie, aber nicht die weiteren offenen Prüfungen. Der freigegebene
isolierte Testweg und mehrere Negativtests bleiben offen (siehe «Fehlt noch»);
der Lauf allein ist kein Wechsel-Go.

### Lokale Vorprüfung (31.12 und 31.13)

1. **Ort: Mac, eigener App-Worktree. Befehl:** `bash deploy/backup/test/taeglich-test.sh`.
   **Erwartung:** Exit 0 und `Shell-Tests erfolgreich.` Der Test prüft unter
   anderem Lauf-Manifest, Bucket-Kette und atomare Veröffentlichung mit
   Attrappen; das echte `age` wird nur geprüft, wenn `age` und `age-keygen`
   vorhanden sind. **Abbruch:** Exit ungleich 0 oder fehlende Schlussmeldung.
   Der Test belegt weder die Zweitkopie noch den Hash-Spiegel der VPS.
2. **Ort: Mac, eigener App-Worktree. Befehl:**
   `mvn -B -ntp -f backend/pom.xml test -Dtest=DeployHaertungTest,DeployStufeTest,RestoreProbeKommandoTest -Dquarkus.quinoa=false -Dquarkus.http.test-port=18601`.
   **Erwartung:** `BUILD SUCCESS`, keine fehlgeschlagenen Tests. Diese Tests
   prüfen unter anderem Probe-Compose, Abhängigkeiten, Isolation und
   Restore-Fehlerpfade. **Abbruch:** Fehler, übersprungene oder nicht gefundene
   relevante Tests. Der Test belegt weder den tatsächlichen Deploy noch den
   Systemlauf; dessen begrenztes Ergebnis vom 15.12. steht oben.
3. **Ort: Mac, eigener App-Worktree. Befehl:**
   `docker compose -f deploy/probe/compose.yml config --services`.
   **Erwartung:** `db`, `restore-db`, `realm-import`, `kc`, `api`,
   `restore-auth`, `restore-vorbereitung`, `restore`; kein Probe-`worker`. **Abbruch:** Compose-Fehler
   oder abweichende Dienstliste. Dies liest nur die lokale Compose-Datei.

### Lokale Generalprobe 31.4 (synthetische Daten)

**Stand 15.12.2026:** `deploy/backup/restore-uebung-lokal.sh` lief erstmals vollständig
durch (Exit 0, drei synthetische Mandanten): Sicherung mit zwei Wegwerf-Schlüsseln,
Zurückweisung eines falschen Schlüssels und manipulierter Prüfsummen, Wiederherstellung von
Datenbanken und Realm, Anmeldung, Bucket-Restore mit Prüflauf und Zählvergleich je Mandant.
Davor scheiterte der Lauf zweimal: Der Übung fehlte der Schritt `restore-vorbereitung`, und
dieser Dienst hatte auch in `deploy/probe/compose.yml` kein beschreibbares
Arbeitsverzeichnis; der Systemlauf wäre an derselben Stelle gescheitert. Beides ist
korrigiert und durch `DeployHaertungTest` abgesichert. Das ist ein lokaler Nachweis, kein
Betriebsnachweis.

**Stand 12.12.2026 (überholt):** `deploy/backup/restore-uebung-lokal.sh` wurde im
Copilot-Worktree gestartet. Die Vorprüfung stoppte vor Build und vor
Containerstart, weil ein lokal benötigtes, versionsgebundenes Image fehlte.
Es wurde kein Image nachgeladen. Darum gab es keinen Restore-Roundtrip, keine
Anmeldung nach Restore und keine Messung der Wiederanlaufzeiten. Das ist kein
Betriebsnachweis.

Der zugehörige Shell-Test `deploy/backup/test/restore-uebung-lokal-test.sh`
lief erfolgreich. Er prüft mit Attrappen unter anderem einen abgebrochenen
Testlauf, die Zurückweisung eines falschen Schlüssels, Prüfsummenabweichungen
und eine vor dem Restore erkannte unvollständige Artefaktsammlung. Der
Testaufbau simuliert die Fehlerpfade; er prüft weder eine volle reale Platte
noch einen vollständigen Lauf in Docker. Die lokalen Backend-Tests prüfen die
Restore-Schrittfolge und die Zählvergleichsfehler. Ein separater
WireMock-Test belegt den geschützten Anmeldeaufruf des Restore-Kommandos mit
synthetischen Antworten; er belegt keine Anmeldung gegen wiederhergestellte
Daten.

| Wiederanlauf-Schritt | Dauer |
|---|---|
| Vorprüfung und Image-Verfügbarkeit | 235 s (15.12.2026, lokal, mit Shelltests und Build) |
| Sicherung und Integritätsprüfung | 117 s (lokal) |
| Datenbank- und Realm-Wiederherstellung | in 99 s enthalten (lokal, ein gemeinsamer Schritt) |
| Anmeldung nach Restore | in 99 s enthalten (lokal, ein gemeinsamer Schritt) |
| Bucket-Wiederherstellung und Sperrprüfung | in 99 s enthalten (lokal, ein gemeinsamer Schritt) |
| Zählvergleich je Mandant | 110 s (lokal, einschliesslich Maven-Start) |
| Wiederanlauf und Bereinigung | nicht gemessen |

Die Tabelle enthält bewusst nur Dauern; sie enthält keine Sicherungswerte,
Hashes, Zugangsdaten oder Betriebsadressen.

### Soll/Ist Req 16.25 und 16.30

«Lokal geprobt» bezeichnet ausschliesslich Repository-Tests oder den
synthetischen lokalen Versuch. «Betriebsnachweis» erfordert die freigegebene
Systemprobe und die Prüfung durch Fabian; ein lokales Ergebnis ersetzt ihn
nicht.

| Kriterium | Soll | Lokal geprobt | Betriebsnachweis |
|---|---|---|---|
| Req 16.30 – Ressourcen | Probe innerhalb 2048 MiB / 0.6 CPU, während des freigegebenen Wartungsfensters und bei angehaltener API | Compose-/Härteprüfungen grün; vollständige lokale Probe am 15.12.2026 erfolgreich, ohne Ressourcenmessung | Offen: Ist-Verbrauch und eingehaltene Limits im Wartungsfenster bestätigen |
| Req 16.30 – API-Wiederanlauf | API startet bei jedem Probe-Ende wieder und wird anschliessend gesund | Abbruchpfade sind durch Code-/Shell-Tests teilweise geprüft; vollständiger Wiederanlauf nicht lokal gemessen | Am 15.12. war das Archiv nach dem erfolgreichen Lauf wieder erreichbar; Readiness und Wiederanlauf bei jedem Probe-Ende bleiben nachzuweisen |
| Req 16.25 – fehlgeschlagene Probe | Alarm bei rotem Lauf | Kein Alarmempfang lokal geprüft | Offen: Alarmregel und Empfang einer Testbenachrichtigung bestätigen |
| Req 16.25 – veralteter Erfolg | Alarm, wenn der letzte grüne Lauf älter als 35 Tage ist | Kein aktiver Monitoring-Regeltest ausgeführt | Offen: aktive Regel und Alarmempfang bestätigen |
| Req 16.3 / 16.30 – Zählvergleich | Wiederhergestellte Zähler stimmen je Mandant mit dem Sicherungsmanifest überein | JUnit- und Shell-Tests prüfen Vergleichs- und Fehlerpfade; kompletter lokaler Roundtrip am 15.12.2026 erfolgreich | Offen: Zählvergleich im freigegebenen Probe-Lauf bestätigen |

**Offen für Fabian**

- Für weitere erforderliche Systemprüfungen das Wartungsfenster festlegen und die Freigabe bestätigen.
- Den freigegebenen Bedienweg und die dafür nötigen Zugänge im Betriebsverfahren bestätigen; keine Zugangsdaten in diesem Nachweis festhalten.
- Nachweisen, dass die Alarmbenachrichtigung bei rotem Lauf und veraltetem Erfolg tatsächlich empfangen wird.

Die Vorlage startet über `restore` nacheinander Datenbank-Restore,
Realm-Import, Probe-Keycloak und Probe-API, Anmeldeprüfung sowie Bucket-Restore,
Sperrprüfung und Prüflauf. Nur `restore` hat das Ausgangsnetz und den
Probe-S3-Zugang. Die Anmeldeprüfung ruft Metadaten ab, nicht die Datei; der
Prüflauf prüft die Dateien. Für Quellstufe A sind Sperrabweichungen nicht
zwingend ein Fehler und es gibt keine Löschstichprobe. Ein grüner A-Lauf
belegt deshalb keine strenge Sperrprüfung für B.

Zwischen Anmeldeprüfung und Bucket-Restore bereitet `restore-vorbereitung`
die Probe-Artefakte vor. Nach jedem Lauf entfernt die für das Gate zuständige
Betriebsperson das Probe-Volume `archiv_probe_restore_sammlung` zusammen mit
den übrigen Probe-Volumes über den freigegebenen Bereinigungsweg; Fabian
bestätigt diesen Weg im Betriebsverfahren.

**Werkzeug-Dienst:** Das Deploy-Compose enthält seit #1111 `werkzeuge` als
separaten Dienst; die Produktions-`api` hängt von dessen Healthcheck ab.
Die Probe-Compose enthält ihn nicht. Vor einem Wartungsfenster muss Fabian
das gleichzeitig laufende Produktions- und Probe-Budget inklusive
`werkzeuge`, der übrigen Dienste und der anderen Anwendungen prüfen und
messen. Der vollständige Mess- und Bedienweg fehlt noch, siehe unten.
**Erwartung:** Budget und Wiederanlauf aller benötigten Dienste
nachweislich eingehalten. **Abbruch:** fehlender Nachweis, Ressourcenmangel
oder nicht gesunder Dienst; insbesondere keinen Stopp von `werkzeuge` aus
dem blossen Anhalten der `api` ableiten.

## Frühere Workflow-Läufe vom 06.12.2026

| Lauf-ID | Datum | Status | Artefakte | Lauf-ID der Probe | Sammlung verworfen |
|---:|---|---|---:|---|---|
| `47686031265` | 06.12.2026 | grün | 10 | `lauf-20261206T003000Z-1940030` | nein |
| `47718663850` | 06.12.2026 | grün | 10 | `lauf-20261206T003000Z-1940030` | nein |

Beide Statusartefakte nennen dieselbe Probe-Lauf-ID und dieselben Zähler. Die
Läufe belegen nur, dass der Workflow ein grünes Statusartefakt mit zehn
registrierten Artefakten ausgegeben hat. Sie belegen keine erfolgreiche
Restore-Probe auf Stufe B, weder alle manuellen Abnahmekriterien noch die
negativen Fehlerfälle und ändern nicht den gescheiterten Systemlauf vom 17.12.

## Nachweisstand und offene Systemprüfungen

### 31.4 – Sicherung mit Zweitkopie und Restore-Probe (nach 31.11–31.15)

**Vorhanden:** Die beiden früheren grünen Workflow-Läufe oben weisen zehn
registrierte Artefakte im Workflow-Status aus, nicht eine erfolgreiche
System-Restore-Probe auf Stufe B. Der Systemlauf vom 15.12. belegt den oben
beschriebenen Stufe-A-Teilumfang mit sieben Artefakten und stammt aus der
Zweitkopie (Workflow-Lauf `49640762636`). Das Skript
`archiv-restore-probe.sh` liest Sicherungsmetadaten und Artefakte aus dem
konfigurierten Sicherungsbestand.

**Noch durch Fabian zu prüfen:** Mit synthetischen Testdaten feststellen und im
Wechselprotokoll festhalten, dass `backup`, `check` und `restore` erfolgreich
sind und dass `forget` mit dem täglichen, nur anfügenden Schlüssel scheitert.
Die beiden grünen Probe-Läufe belegen diese `forget`-Sperre nicht. Laufzeit,
Speicherverbrauch und Länge des Wartungsfensters für den ersten Lauf messen
und nach Aufgabe 31.4 protokollieren. Keine echten Belege oder Zugangsdaten in
den Nachweis übernehmen.

1. **Ort: Mac, freigegebener maintenance-Checkout.** Lokaler Transporttest
   mit installiertem `restic` und `rclone`:

   ```sh
   cd "$HOME/git/maintenance"
   ARCHIV_ECHTER_RESTIC_TEST=1 python3 -B -m unittest discover -s tests -p test_archiv_sicherung.py -v
   ```

   **Erwartung:** `OK`, insbesondere
   `test_append_only_backup_check_restore_und_forget` ohne Skip. Der Test
   verwendet synthetische Daten und einen lokalen stdio-Server, keine
   Serververbindung. `backup`, `check` und Restore gelingen; der append-only
   Server verweigert `forget` mit 403 und der Snapshot bleibt erhalten. Der
   Test prüft anschliessend die Gegenprobe ohne Append-only ausschliesslich im
   lokalen Wegwerf-Repository. **Abbruch:** fehlende Werkzeuge, Skip, Fehler,
   fehlende 403-Ablehnung oder veränderter Snapshot. Restic 0.18 kann trotz
   verweigerter Löschung Exit 0 liefern; ein Exit-Code allein genügt nicht.
   Dies belegt weder den täglichen Schlüssel noch das echte Zweitkopieziel.
2. Der Test mit dem tatsächlichen täglichen Schlüssel, die Messung und der
   sichere Gesamtlauf mit eigenem Test-Tag benötigen die unten genannten
   fehlenden Systemwege. Kein `forget` gegen den echten Bestand und kein
   `prune` als Ersatz.

### 31.11 – Gate für mehrere Artefakte und `probe starten`

**Vorhanden:** Die Statusartefakte nennen je zehn Artefakte und denselben
Probe-Lauf. Daraus geht nicht hervor, ob die Fehlerfälle des Gates geprüft
wurden.

**Noch durch Fabian zu prüfen:** Den freigegebenen Systemtest für fehlende und
überzählige Artefakte durchführen. Bei unvollständiger Sammlung muss
`probe starten` vor dem Anhalten von `api` und vor `restore` mit Fehler
enden. Auch doppelten Hash und Ablauf der Sammelfrist prüfen. Nach jedem
Abbruch muss `api` wieder laufen und es darf kein Klartext der Sammlung
zurückbleiben. Nur Lauf-IDs, Ergebnis und Zähler festhalten.

1. **Ort: Mac, freigegebener Infra-Checkout. Befehl:**

   ```sh
   cd "$HOME/git/infomaniak-vps"
   bash tests/probe-gate-test.sh
   ```

   Der Test startet einen isolierten Docker-Container und installiert darin
   Testabhängigkeiten; `--innen` niemals auf dem Host ausführen. Docker,
   Image-Zugriff und Paketnetz im Container sind nötig.
   **Erwartung:** unbekannter,
   abweichender und doppelter Hash, fehlendes und überzähliges Artefakt,
   abgelaufene Sammelfrist und unzureichender freier Platz werden abgewiesen;
   doppelter Hash und unvollständiges `probe starten` ergeben Exit 2.
   `api` wird bei unvollständiger Sammlung nie angehalten. **Abbruch:** ein
   Fall fehlt oder zeigt einen anderen Effekt. Derselbe Test prüft Restore-Fehler
   und Signal mit API-Wiederanlauf und Klartextbereinigung sowie den Ablauf
   ohne neuen Status. Er ersetzt keinen isolierten Forced-Command-Systemtest.
   **Abweichung:** Der gelesene Infra-Stand prüft freien Platz statt fester
   Grössenobergrenzen nach 31.11; vor Freigabe klären.

### 31.12 und 31.13 – Lauf-Manifest und Probe-Compose

1. **Befehl:** lokale Vorprüfung oben, Schritte 1–3. **Erwartung:** alle
   erfolgreich; das Lauf-Manifest erfasst pro Mandant die vollständige Kette
   ab Vollexport, `FERTIG` und Manifest werden gemeinsam veröffentlicht.
   **Abbruch:** ein Test schlägt fehl. Dies ersetzt nicht den Systemnachweis.
2. **Ort: Mac, eigener App-Checkout und freigegebener Infra-Checkout.**
   `APP_CHECKOUT` und `INFRA_CHECKOUT` bezeichnen die freigegebenen lokalen
   Checkout-Pfade; sie vor dem Aufruf aus dem lokalen Betriebsverfahren als
   Shell-Variablen setzen, nicht als Secret-Werte. Vor dem Vergleich den
   aktuellen, freigegebenen `origin/main`-Stand im App-Checkout sicherstellen.
   **Befehl:**

   ```sh
   (
     set -eu
     app_compose=$(mktemp)
     trap 'rm -f -- "$app_compose"' EXIT
     git -C "$APP_CHECKOUT" show origin/main:deploy/probe/compose.yml > "$app_compose"
     cd "$INFRA_CHECKOUT"
     bash tests/probe-compose-test.sh
     bin/probe-compose-check probe/compose.yml "$app_compose"
   )
   ```

   **Erwartung:** Test und Vergleich mit dem freigegebenen App-Stand enden
   mit Exit 0. **Abbruch:** Drift, Fehler oder nicht bestätigter Stand.
   Beim früheren Quellenvergleich am 11.12. unterschieden sich CPU-Grenzen
   mehrerer Probe-Dienste und eine Kommentarzeile. Die Infra-Kopie und ihre
   Prüfsumme wurden mit `infomaniak-vps` #46 nachgeführt und ausgerollt;
   die Prüfsumme auf dem Server wurde bestätigt. Ein späterer Vergleich
   bleibt bei jeder Änderung erforderlich.
3. **Ort: VPS-Terminal, lesend, durch Fabian. Befehl:**

   ```sh
   sudo /usr/local/sbin/probe-compose-check /srv/apps/archiv-probe/compose.yml
   ```

   **Erwartung:** Exit 0; die bereitgestellte Datei entspricht der im
   installierten Checker verankerten Prüfsumme. Das gilt auch, wenn dieser
   Checker hinter App-`main` liegt; Exit 0 allein belegt daher keinen
   aktuellen App-Stand. **Abbruch:** Fehler oder nicht belegter
   freigegebener Checker-Stand. Dies prüft weder Deploy-Commit noch das
   veröffentlichte Manifest mit Marker.
4. **Ort: VPS-Terminal, lesend, durch Fabian. Befehl:**

   ```sh
   sudo -u deploy /usr/bin/python3 -I /srv/bin/archiv-sicherung-pruefen.py --liste
   ```

   **Erwartung:** die gewünschte Lauf-ID erscheint. Der Prüfer liest Marker,
   Manifest und Prüfsummen, prüft die Pflichtartefakte des jeweiligen Laufs
   und deren Hashes. **Abbruch:** Fehler, leere Liste oder gewünschter Lauf
   fehlt. Ungültige Läufe werden bei `--liste` übersprungen; die Liste belegt
   weder deren Abwesenheit noch die vollständige ältere Kette in der
   Zweitkopie. Nur die Lauf-ID, keine Dateinamen oder Hashes protokollieren.

### 31.14 – maintenance-Workflow der Restore-Probe

**Vorhanden:** Die zwei dokumentierten Läufe waren manuell ausgelöst und
endeten grün. Sie belegen keine geplante Ausführung und keinen Fehlerfall mit
fehlendem Artefakt.

**Noch durch Fabian zu prüfen:** Im freigegebenen Testlauf ein erwartetes
Artefakt auslassen. Der Workflow muss rot enden, ohne `probe starten`
aufzurufen und ohne `api` anzuhalten. Zusätzlich den geplanten Rhythmus und
`workflow_dispatch`, die Abbruchbehandlung sowie den Alarm für einen roten
Lauf, eine verworfene Sammlung und einen letzten grünen Lauf älter als 35
Tage prüfen. Die gemessene Übertragungs- und Probezeit bestimmt die
Zeitgrenze; Ergebnis und Zähler, keine Inhalte, protokollieren.

1. **Ort: Mac. Befehl:**

   ```sh
   gh run list -R Urinet-ch/maintenance --workflow archiv-restore-probe.yml --limit 5 --json databaseId,status,conclusion,createdAt,updatedAt
   ```

   **Erwartung:** der gesuchte Lauf ist abgeschlossen und hat `conclusion`
   `success`; Datum und Lauf-ID festhalten. **Abbruch:** laufend,
   fehlgeschlagen oder Lauf nicht auffindbar. Die Abfrage belegt weder
   geplante Ausführung noch Inhalt der Statusartefakte oder einzelne Phasen.
2. **Ort: Mac, freigegebener maintenance-Checkout. Befehl:**

   ```sh
   cd "$HOME/git/maintenance"
   python3 -B -m unittest discover -s tests -p test_archiv_restore_probe.py -v
   ```

   **Erwartung:** `OK` ohne Skip; der vollständige synthetische Lauf überträgt
   auch ältere Zuwächse und startet erst danach. Fehlendes Chiffrat oder
   verworfene Sammlung brechen ohne Start ab. **Abbruch:** Fehler, Skip oder
   Start trotz Fehler. Die Tests ersetzen keinen Workflow-Systemtest.
3. **Ort: Mac, freigegebener maintenance-Checkout. Befehl:**

   ```sh
   cd "$HOME/git/maintenance"
   sed -n '1,18p' .github/workflows/archiv-restore-probe.yml
   ```

   **Erwartung:** monatlicher `schedule`, `workflow_dispatch`,
   `concurrency`-Gruppe `restic`, kein Abbruch laufender Gruppenmitglieder.
   **Abbruch:** Eintrag fehlt oder freigegebener Stand unklar. Dies zeigt nur
   die Repo-Konfiguration, nicht, ob der Zeitplan tatsächlich aktiv ist.
4. **Blockiert – derzeit nicht ausführen.** Der vorhandene Dispatch kann
   weder ein eigenes Test-Tag noch eine Lauf-ID wählen; der sichere
   isolierte Testweg fehlt. Der heutige Workflow verwendet konfigurierte
   Secrets und Variablen, wählt den jüngsten vollständigen Lauf und kann die
   `api` anhalten sowie den Probe-Bucket bereinigen. **Ort: GitHub Actions.**
   Erst nach Bereitstellung und Prüfung des isolierten Testwegs, Freigabe des
   Wartungsfensters und bestätigter Isolation von Quelle, Zweitkopie,
   Probe-Bucket und Zielsystem den freigegebenen Testworkflow auslösen.
   **Erwartung:** Abschluss `success`, Statusartefakt und
   Phasen einschliesslich Anmeldung, Bucket, Prüflauf und Zählvergleich
   nachvollziehbar. **Abbruch:** Isolation, eigenes Test-Tag, Budget oder
   Phase nicht nachgewiesen; keine Auslösung als Ersatz für einen Testweg.
   Das Gate nimmt Artefakte und Start erst ab Beginn des konfigurierten
   UTC-Abholfensters an; zusätzlich gilt die Sammelfrist ab dem ersten
   angenommenen Artefakt.
   Alarmtests und ausgelassenes Artefakt auf dem System: «Fehlt noch».

   Ergänzend prüft der [isolierte Regeltest](../../tools/restore-alarm-test/README.md)
   den 35-Tage-Alarm mit synthetischen Zeitreihen gegen eine übergebene
   Monitoring-Regeldatei. Er ersetzt weder die freigegebenen Alarmtests noch
   den Nachweis der aktivierten Regel und der Benachrichtigung.

### 31.15 – Probe-Schlüssel und Hash-Spiegel

**Vorhanden:** Ein grünes Probe-Statusartefakt bestätigt nicht die Ablage-,
Rechte- oder Trennungsvorgaben für Schlüssel und Spiegel.

**Noch durch Fabian zu prüfen:** Auf der VPS feststellen, dass der private
Probe-Schlüssel nur für `root` lesbar und in keinen Container eingebunden
ist; der öffentliche Schlüssel ist als Empfänger eingerichtet. Den
Hash-Schreibweg und den Spiegel so prüfen, dass nur der vorgesehene
Schreibdienst den Spiegel ändern kann und weder das Gate noch der
Probe-Schlüssel Hashes oder Lauf-Manifeste verändern kann. Den
Format-/Quellfehlerpfad und den Erhalt der Hashes prüfen, solange ein
Lauf-Manifest sie referenziert. Im Wechselprotokoll nur Namen und Prüfergebnis
festhalten, niemals Schlüssel, Hashwerte, Adressen oder Pfade.

1. **Ort: Mac, freigegebener Infra-Checkout. Befehl:**

   ```sh
   cd "$HOME/git/infomaniak-vps"
   bash tests/probe-hash-schreiber-test.sh
   ```

   **Erwartung:** Exit 0; Format- und Quellfehler werden abgelehnt, ältere
   Hashes und Manifeste erhalten. Isolierter Docker-Container mit
   Paketinstallation; `--innen` niemals auf dem Host ausführen.
   **Abbruch:** Docker-, Netz- oder Testfehler. Der Test ist kein Nachweis der
   tatsächlichen VPS-Rechte oder des Forced Commands.
2. **Ort: VPS-Terminal, lesend, durch Fabian. Befehl:**

   ```sh
   sudo systemctl is-active archiv-probe-hash-schreiber.timer
   sudo systemctl is-enabled archiv-probe-hash-schreiber.timer
   sudo systemctl show archiv-probe-hash-schreiber.service -p Result -p ExecMainStatus -p ExecMainStartTimestampMonotonic
   sudo stat -c '%U:%G %a' /srv/etc/archiv-probe-spiegel /srv/etc/archiv-probe-spiegel/hashes /srv/etc/archiv-probe-spiegel/laeufe
   ```

   **Erwartung:** Timer aktiv und aktiviert; `Result=success`,
   `ExecMainStatus=0` und ein Startzeitstempel grösser als 0 belegen einen
   erfolgreichen Dienstlauf. Spiegel-Verzeichnisse `root:root 755`, Register
   `root:root 644`. Der Einmal-Dienst darf danach inaktiv sein.
   **Abbruch:** fehlender, fehlerhafter oder nicht bestimmbarer Status oder
   abweichende Rechte. Diese Prüfung belegt weder ACLs noch Schreibrechte des
   Forced Commands, Schlüssel-Mounts oder den öffentlichen Empfänger.

## Fehlt noch

Aufwände sind grobe Schätzungen für Umsetzung und isolierte Prüfung, keine
Freigabe oder Zusage:

- **maintenance und infomaniak-vps, 1–2 Tage:** isolierter Systemtest mit
  täglichem Schlüssel und synthetischem eigenem Bestand für `backup`, `check`,
  Restore aus der tatsächlichen Zweitkopie und abgelehntes `forget` samt
  unverändertem Bestand; keine Prüfung gegen bestehende produktive Snapshots.
- **maintenance und infomaniak-vps, 1–2 Tage:** wählbarer isolierter
  synthetischer Sicherungs- und Workflowlauf mit eigenem Test-Tag, eindeutiger
  Zielprüfung und Nachweis aller Phasen und Wissenszähler. Der vorhandene
  Dispatch wählt weder Tag noch Lauf-ID.
- **infomaniak-vps, 1–2 Tage:** isolierter Forced-Command-Systemtest für
  fehlende, überzählige und doppelte Artefakte, Frist, Fehler und Signal
  einschliesslich API-Wiederanlauf und Bereinigung; feste Grössenobergrenzen
  gegenüber 31.11 klären.
- **infomaniak-vps und dokumentenmanagement, 0.5–1 Tag:** lesender Nachweis
  des ausgerollten Compose- und Checker-Stands sowie der vollständigen älteren
  Kette in der Zweitkopie ohne Ausgabe von Inhalten. Den lokalen Lauf prüft
  bereits `archiv-sicherung-pruefen.py`; das ersetzt keinen Kettennachweis.
- **infomaniak-vps, 0.5–1 Tag:** lesender Systemnachweis für Schlüsselrechte,
  Empfänger und Container-Mounts, S3-Zuordnung, ACLs und ausschliesslichen
  Schreibweg des Spiegels. Docker-Gruppenzugehörigkeit von `deploy` ist
  effektiv root-äquivalent; der Forced Command ist die relevante Grenze.
- **maintenance, infomaniak-vps und onprem-infrastructure, 1–2 Tage:**
  isolierter Workflow-Fehlertest mit ausgelassenem Artefakt und Alarmtests
  für roten Lauf, verworfene Sammlung und letzten grünen Lauf älter als
  35 Tage, ohne echten Alarmzustand zu verändern.
- **infomaniak-vps und maintenance, 0.5–1 Tag:** Mess- und Auswertungsweg
  für Übertragung, Probe, Spitzenspeicher, Wartungsfenster, Health aller
  benötigten Dienste und Wiederanlauf; daraus Sammelfrist und Workflow-Limit
  nachführen. Kein Stopp von `werkzeuge` aus dem API-Stopp ableiten.

## Abschluss

Dieser Entwurf nimmt keine der noch offenen Aufgaben ab. Fabian trägt die
Systemprüfungen und ihre Nachweise im Wechselprotokoll ein; deren Checkboxen
bleiben bis dahin offen.
