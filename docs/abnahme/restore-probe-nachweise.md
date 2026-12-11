# Entwurf: Nachweise zur Restore-Probe

Stand: 11.12.2026. Dieser Entwurf sammelt den derzeit sichtbaren Workflow-Stand
für die Aufgaben 31.4 und 31.11–31.15. Er ist kein Betriebsnachweis,
setzt keine Haken in `tasks.md` und ersetzt keine Prüfung durch Fabian auf dem
System. Die Workflow-Abfragen erfolgten lesend im Repository
`Urinet-ch/maintenance`; dokumentiert werden nur Lauf-IDs, Status, Zähler und
Datum.

## Vor Beginn

Fabian führt die Systemprüfungen im freigegebenen Wartungsfenster selbst aus;
dieses Dokument startet keine Verbindung zur VPS. Bis zum Wechsel ausschliesslich
synthetische Daten der Stufe A verwenden. Keine Secrets, Hashwerte, Adressen,
Pfade, Dokumentinhalte oder Personendaten ins Wechselprotokoll übernehmen.
Platzhalter stehen nie für ausgedachte Betriebswerte. Bei einem offenen
Bedienweg erst die im Infra- beziehungsweise maintenance-Repo freigegebene
Anleitung und deren Stand klären; nicht ersatzweise direkt Docker, restic oder
das Gate auf dem Produktivsystem aufrufen.

Für jeden Schritt gelten **Befehl**, **Erwartung** und **Abbruch**. Ein mit
«offen» bezeichneter Befehl ist noch nicht ausführbar und der zugehörige
Nachweis bleibt offen. Lokale Tests laufen im eigenen Worktree; sie belegen
keinen Systemzustand. Beim erwarteten negativen Test ist ein Fehler nur dann
ein Erfolg, wenn auch die angegebenen Seiteneffekte geprüft sind.
Die Zuständigkeiten und Reihenfolge der verbleibenden Wege stehen in
[Offene Bedienwege](../betrieb/offene-bedienwege.md).

### Lokale Vorprüfung (31.12 und 31.13)

1. **Befehl** im Repository: `bash deploy/backup/test/taeglich-test.sh`.
   **Erwartung:** Exit 0 und `Shell-Tests erfolgreich.` Der Test prüft unter
   anderem Lauf-Manifest, Bucket-Kette und atomare Veröffentlichung mit
   Attrappen; das echte `age` wird nur geprüft, wenn `age` und `age-keygen`
   vorhanden sind. **Abbruch:** Exit ungleich 0 oder fehlende Schlussmeldung.
   Der Test belegt weder die Zweitkopie noch den Hash-Spiegel der VPS.
2. **Befehl** im Repository:
   `mvn -B -ntp -f backend/pom.xml test -Dtest=DeployHaertungTest,DeployStufeTest,RestoreProbeKommandoTest -Dquarkus.quinoa=false`.
   **Erwartung:** `BUILD SUCCESS`, keine fehlgeschlagenen Tests. Diese Tests
   prüfen unter anderem Probe-Compose, Abhängigkeiten, Isolation und
   Restore-Fehlerpfade. **Abbruch:** Fehler, übersprungene oder nicht gefundene
   relevante Tests. Der tatsächliche Deploy und der Systemlauf bleiben separat
   nachzuweisen.
3. **Befehl** im Repository:
   `docker compose -f deploy/probe/compose.yml config --services`.
   **Erwartung:** `db`, `restore-db`, `realm-import`, `kc`, `api`,
   `restore-auth`, `restore`; kein Probe-`worker`. **Abbruch:** Compose-Fehler
   oder abweichende Dienstliste. Dies liest nur die lokale Compose-Datei.

Die Vorlage startet über `restore` nacheinander Datenbank-Restore,
Realm-Import, Probe-Keycloak und Probe-API, Anmeldeprüfung sowie Bucket-Restore,
Sperrprüfung und Prüflauf. Nur `restore` hat das Ausgangsnetz und den
Probe-S3-Zugang. Die Anmeldeprüfung ruft Metadaten ab, nicht die Datei; der
Prüflauf prüft die Dateien. Für Quellstufe A sind Sperrabweichungen nicht
zwingend ein Fehler und es gibt keine Löschstichprobe. Ein grüner A-Lauf
belegt deshalb keine strenge Sperrprüfung für B.

**Werkzeug-Dienst:** Das Deploy-Compose enthält seit #1111 `werkzeuge` als
separaten Dienst; die Produktions-`api` hängt von dessen Healthcheck ab.
Die Probe-Compose enthält ihn nicht. Vor einem Wartungsfenster muss Fabian
das gleichzeitig laufende Produktions- und Probe-Budget inklusive
`werkzeuge`, der übrigen Dienste und der anderen Anwendungen prüfen und
messen. **Befehl:** der freigegebene Mess- und Bedienweg im Infra-Repo ist
hier offen. **Erwartung:** Budget und Wiederanlauf aller benötigten Dienste
nachweislich eingehalten. **Abbruch:** fehlender Nachweis, Ressourcenmangel
oder nicht gesunder Dienst; insbesondere keinen Stopp von `werkzeuge` aus
dem blossen Anhalten der `api` ableiten.

## Vorhandene Workflow-Läufe

| Lauf-ID | Datum | Status | Artefakte | Lauf-ID der Probe | Sammlung verworfen |
|---:|---|---|---:|---|---|
| `47686031265` | 06.12.2026 | grün | 10 | `lauf-20261206T003000Z-1940030` | nein |
| `47718663850` | 06.12.2026 | grün | 10 | `lauf-20261206T003000Z-1940030` | nein |

Beide Statusartefakte nennen dieselbe Probe-Lauf-ID und dieselben Zähler. Die
Läufe belegen, dass der Workflow für diese Probe ein grünes Statusartefakt mit
zehn registrierten Artefakten ausgegeben hat. Sie belegen für sich allein
weder alle manuellen Abnahmekriterien noch die negativen Fehlerfälle.

## Nachweisstand und offene Systemprüfungen

### 31.4 – Sicherung mit Zweitkopie und Restore-Probe

**Vorhanden:** Die beiden grünen Workflow-Läufe oben weisen eine erfolgreiche
Restore-Probe mit zehn Artefakten aus.

**Noch durch Fabian zu prüfen:** Mit synthetischen Testdaten feststellen und im
Wechselprotokoll festhalten, dass `backup`, `check` und `restore` erfolgreich
sind und dass `forget` mit dem täglichen, nur anfügenden Schlüssel scheitert.
Die beiden grünen Probe-Läufe belegen diese `forget`-Sperre nicht. Laufzeit,
Speicherverbrauch und Länge des Wartungsfensters für den ersten Lauf messen
und nach Aufgabe 31.4 protokollieren. Keine echten Belege oder Zugangsdaten in
den Nachweis übernehmen.

1. **Befehl:** offen – freigegebener Testweg im maintenance-/Infra-Repo für
   `backup`, `check` und `restore` mit dem täglichen Schlüssel und isolierten
   synthetischen Testdaten. **Erwartung:** alle drei erfolgreich, Restore aus
   der Zweitkopie vollständig. **Abbruch:** fehlendes Artefakt, Prüffehler,
   Fehlercode oder nicht belegte Herkunft des Restores aus der Zweitkopie.
2. **Befehl:** offen – freigegebener Negativtest für `forget` mit demselben
   täglichen Schlüssel und ausschliesslich isoliertem Testbestand. **Erwartung:**
   nicht null und nachgewiesene Ablehnung wegen Append-only; vorher und nachher
   derselbe Testbestand. **Abbruch:** `forget` gelingt, Ursache der Ablehnung
   unklar oder Bestand verändert. Niemals den zweiten Schlüssel oder `prune`
   für diesen Test verwenden.
3. **Befehl:** offen – freigegebener Start des vollständigen
   maintenance-Workflows mit synthetischem Sicherungslauf und eigenem Test-Tag;
   nicht unmittelbar `compose run` starten. **Erwartung:** vollständige
   Sammlung, grüner Restore inklusive Anmeldung, Bucket und Prüflauf sowie
   Wissenszählvergleich je Mandant. **Abbruch:** fehlender Zählvergleich,
   Abweichung, fehlende Phase oder nicht grüner Lauf. Status allein beweist
   die einzelnen Phasen nicht.
4. **Befehl:** offen – freigegebene Messung von Übertragungszeit, Probezeit,
   Spitzenverbrauch und Wartungsfenster inklusive Wiederanlauf. **Erwartung:**
   Messwerte und Zeitfenster im Wechselprotokoll, Budget eingehalten; daraus
   Sammelfrist und Workflow-Zeitgrenze nach den freigegebenen Bedienwegen
   nachführen. **Abbruch:** Messung unvollständig, Budget überschritten oder
   benötigter Dienst nach dem Lauf nicht gesund.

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

1. **Befehl** im freigegebenen Infra-Checkout: `tests/probe-gate-test.sh`.
   Der vorhandene Test startet einen isolierten Docker-Container mit Attrappen
   für `docker`, `sudo` und `age`; niemals `--innen` auf dem Host aufrufen.
   Er ist kein Systemnachweis. **Erwartung:** unbekannter,
   abweichender und doppelter Hash, fehlendes und überzähliges Artefakt,
   abgelaufene Sammelfrist und unzureichender freier Platz werden abgewiesen;
   doppelter Hash und unvollständiges `probe starten` ergeben Exit 2.
   `api` wird bei unvollständiger Sammlung nie angehalten. **Abbruch:** ein
   Fall fehlt oder zeigt einen anderen Effekt. Der lokal bekannte Infra-Stand
   beschreibt eine freie-Platz-Prüfung statt fester Grössenobergrenzen; diese
   Abweichung zur Aufgabe 31.11 muss vor der Freigabe geklärt werden.
2. **Befehl:** offen – dieselben Tests für fehlgeschlagenes `restore` und
   Signalabbruch sowie den freigegebenen isolierten Systemtest ausführen.
   **Erwartung:** nach jedem Ende läuft `api` wieder und kein Klartext der
   Sammlung bleibt zurück. Bei abgelaufener Sammlung wird kein neues
   Status-JSON eines Probe-Laufs erzeugt. **Abbruch:** Wiederanlauf oder
   Bereinigung nicht belegt; den Fehler nach Infra-Anleitung behandeln.
3. **Befehl:** offen – im isolierten Systemtest `probe archiv <sha256>` je
   synthetischem Chiffrat und erst nach vollständiger Sammlung
   `probe starten <lauf-id>` über den freigegebenen Forced-Command-Weg.
   **Erwartung:** beim Sammeln läuft `api` weiter und `restore` startet nicht;
   erst beim vollständigen Start folgt der synchrone Restore, danach
   Wiederanlauf und Bereinigung. **Abbruch:** vorzeitiger Stopp oder Start,
   fehlender Status oder unerwarteter Exit. Die Platzhalter nicht mit
   Hashwerten oder Verbindungsdaten im Protokoll festhalten.

### 31.12 und 31.13 – Lauf-Manifest und Probe-Compose

1. **Befehl:** lokale Vorprüfung oben, Schritte 1–3. **Erwartung:** alle
   erfolgreich; das Lauf-Manifest erfasst pro Mandant die vollständige Kette
   ab Vollexport, `FERTIG` und Manifest werden gemeinsam veröffentlicht.
   **Abbruch:** ein Test schlägt fehl. Dies ersetzt nicht den Systemnachweis.
2. **Befehl** im freigegebenen Infra-Checkout: `tests/probe-compose-test.sh`.
   Dieser Test prüft die Compose-Prüfsumme und Drift mit lokalen Dateien.
   Für den im Infra-README beschriebenen Abgleich mit dem lokal bekannten
   App-`origin/main`:

   ```sh
   git -C /pfad/zum/dokumentenmanagement show origin/main:deploy/probe/compose.yml > /tmp/archiv-probe-compose.yml
   bin/probe-compose-check probe/compose.yml /tmp/archiv-probe-compose.yml
   ```

   Der Vergleich der tatsächlich bereitgestellten Compose-Fassung und des
   veröffentlichten Sicherungslaufs bleibt offen; ein lokales `origin/main`
   muss zuvor auf Aktualität geprüft sein. **Erwartung:** passender
   freigegebener Stand, vollständiges Manifest und
   zugehöriger Marker; verwendete Fassung und Ergebnis ohne Inhalte
   protokollieren. **Abbruch:** Stand oder Vollständigkeit nicht belegbar.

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

1. **Befehl** für eine bekannte Workflow-Lauf-ID:
   `gh run view <workflow-lauf-id> -R Urinet-ch/maintenance --json status,conclusion,createdAt,updatedAt`.
   **Erwartung:** abgeschlossener Lauf mit `conclusion` `success`; Datum und
   Lauf-ID festhalten. **Abbruch:** laufend, fehlgeschlagen oder Lauf nicht
   auffindbar. Die Abfrage belegt weder geplante Ausführung noch Inhalt der
   Statusartefakte oder einzelne Restore-Phasen.
2. **Befehl** im freigegebenen maintenance-Checkout:
   `python3 -m unittest discover -s tests -v`. Der dokumentierte Testlauf
   umfasst `tests/test_archiv_restore_probe.py` mit synthetischen Fällen.
   Die Prüfung des eingerichteten Cron, von `workflow_dispatch`, Gruppe
   `restic`, Abbruchbehandlung und Auswahl der vollständigen Kette
   einschliesslich älterer Zuwächse bleibt offen. **Erwartung:** ein
   Aufruf `probe archiv` je Artefakt, `probe starten` nur nach erfolgreicher
   vollständiger Übertragung. **Abbruch:** Konfiguration oder Testweg fehlt
   oder ein Fehler führt dennoch zum Start.
3. **Befehl:** offen – freigegebener isolierter Workflow-Test mit einem
   ausgelassenen Artefakt. **Erwartung:** Workflow rot, kein `probe starten`,
   `api` nie angehalten; verbliebene Sammlung verfällt und wird bereinigt.
   **Abbruch:** Start erfolgt, API wird angehalten oder Ablauf/Bereinigung
   ist nicht belegt.
4. **Befehl:** offen – freigegebene Alarmtests für roten Lauf, verworfene
   Sammlung und letzten grünen Lauf älter als 35 Tage. **Erwartung:** je
   Fehlerfall der vorgesehene Alarm; Status und Zähler ohne Inhalte.
   **Abbruch:** Alarm fehlt oder der Test verändert den echten Alarmzustand
   ohne freigegebenen Rückweg.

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

1. **Befehl:** offen – freigegebene Rechte- und Mount-Prüfung im Infra-Repo.
   **Erwartung:** privater Probe-Schlüssel nur für root lesbar und in keinem
   Container; öffentlicher Teil als Empfänger eingerichtet. Probe-S3-Schlüssel
   nur bei `restore`, nicht bei den anderen Probe-Diensten. **Abbruch:**
   Rechte, Empfänger oder Mount-Zuordnung nicht belegbar. Keine
   Schlüsseldateien ausgeben.
2. **Befehl** im freigegebenen Infra-Checkout:
   `tests/probe-hash-schreiber-test.sh`. Der vorhandene Test läuft isoliert
   im Docker-Container; niemals `--innen` auf dem Host aufrufen. Der
   Systemnachweis für den root-eigenen Spiegel bleibt offen.
   **Erwartung:** nur der
   begrenzte Schreibweg ändert den Spiegel; ungültiges Format und falsche
   Quelle werden abgelehnt, Gate-Benutzer und Probe-Key können weder Hashes
   noch Lauf-Manifeste ändern; referenzierte Hashes bleiben erhalten.
   **Abbruch:** fehlender Testfall, unerlaubter Schreibzugriff oder Verlust
   eines referenzierten Hashes.

## Abschluss

Dieser Entwurf nimmt keine der noch offenen Aufgaben ab. Fabian trägt die
Systemprüfungen und ihre Nachweise im Wechselprotokoll ein; deren Checkboxen
bleiben bis dahin offen.
