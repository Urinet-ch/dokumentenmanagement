# Überwachung auf Stufe B

Betriebsdokumentation zu Aufgabe 31.5. **Stand 19.12.2026:** Auftragsalarm-Testmails und der Empfang der Ausfall-
und Restore-Meldungen sind bestätigt; weitere Überwachungsnachweise bleiben offen. Fabian dokumentiert Zustellung
und Ergebnisse ausserhalb des Repos. Keine Zugangsdaten, Betriebsadressen, Dokumentinhalte, Personendaten oder Namen
anderer Apps ins Repo übernehmen. Diese Anleitung ändert weder den Server noch die Monitoring-Konfiguration.

## Gegenüberstellung zu 31.5

«Im Repo belegt» bezeichnet eine vorhandene Funktion oder lokale Prüfung, **keinen**
Betriebsnachweis; «nur Infra» bezeichnet eine extern einzurichtende oder nachzuweisende Überwachung, nicht deren
bereits bestätigten Betrieb. «Fehlt» bezeichnet eine nicht vorhandene Funktion. Anforderungen:
`.kiro/specs/01-archiv-kern/requirements.md:451–452,472,477`; Auftrag:
`.kiro/specs/01-archiv-kern/tasks.md:683–686`.

| Anforderung / Prüfung | Fundstelle | Status |
| --- | --- | --- |
| 16.4: interne Health und schlanke öffentliche Liveness | `docs/betrieb/ueberwachung-erreichbarkeit.md:10–19`, `tools/ueberwachung_pruefen.py:37–63` | im Repo belegt: lokale Containerprüfung; nur Infra: unabhängige laufende Prüfung und Alarm |
| 16.4: Aufträge, Eingangskorb und Dokumente | `backend/src/main/java/ch/urinet/archiv/verarbeitung/adapter/in/kennzahlen/MicrometerKennzahlen.java:18–26,47–65`, `docs/alarme.md:100–110` | im Repo belegt: Kennzahlen; nur Infra: Abruf und Überwachung |
| 16.4: Korrekturquote und JVM-Bereiche | `backend/src/main/java/ch/urinet/archiv/ki/adapter/out/kennzahlen/MicrometerKorrekturZaehler.java:15–28`, `backend/src/main/java/ch/urinet/archiv/verarbeitung/adapter/out/kennzahlen/MicrometerSpeicherKennzahl.java:13–19` | im Repo belegt: Kennzahlen; nur Infra: Abruf und Überwachung |
| 31.5: Fehleraufträge und fehlende Messung | `features/verarbeitung/auftrag-alarm.feature`, `.kiro/specs/01-archiv-kern/tasks.md:601,683–684` | im Repo belegt: Fehler-Gauge und gebündelte App-Mail je Mandant; nur Infra: fehlende Reihe und Betriebsnachweis |
| 16.5: Dokument, Manifest, Sicherung, Prüflauf und JVM-Mail | `docs/alarme.md:73–81,90–95` | im Repo belegt: App-Meldungen; nur Infra: Einrichtung und zugestellte Test-Mail. Sicherungsexport ist kein Restore-Nachweis |
| 1.11: SFTP-Sitzungskontingent | `deploy/infomaniak/sftp/src/main/java/ch/urinet/archiv/sftp/SitzungskontingentMarkierung.java:23–66`, `backend/src/main/java/ch/urinet/archiv/stapel/adapter/in/job/SftpSitzungskontingentMarkierungen.java:52–168`, `docs/alarme.md:96,125–131` | im Repo belegt: atomare Markierung, Begrenzung und Prüfung pro Benutzer, dauerhaft vorgemerkter Mandanten-Alarm und Mail nach Commit mit Wiederholung bei Versandfehler; ein Betriebsnachweis zur Zustellung bleibt separat |
| 16.25: fehlgeschlagene Probe und letzter grüner Lauf älter als 35 Tage | `.kiro/specs/01-archiv-kern/requirements.md:472`, `docs/betrieb/restore-probe-diagnose.md:8–20` | nur Infra: Workflow-Ergebnis, Altersregel, fehlender Status und Zustellung; App kennt das Gesamtergebnis nicht |
| 16.30: Speicherabbruch und Health anderer Apps | `.kiro/specs/01-archiv-kern/requirements.md:477`, `tools/ueberwachung_pruefen.py:60–63` | im Repo belegt: aktueller Containerzustand; nur Infra: VPS-weite Ereignisse, andere Apps und Alarm |
| 16.30: erwartete Ausfälle im Restore-Fenster und Wiederanlauf danach | `.kiro/specs/01-archiv-kern/tasks.md:685`, `docs/betrieb/restore-probe-diagnose.md:20–22` | nur Infra: Fenster und unabhängiger Alarm nach Fensterende; Ablaufbeschreibung ist kein Zustellnachweis |
| 16.30: gleichzeitiger Betrieb von API und Migration | `tools/ueberwachung_pruefen.py:37–73`, `deploy/infomaniak/compose.yml:21–34,77–103` | im Repo belegt: lesende Momentaufnahme; nur Infra: kontinuierliche Überwachung und Alarm |
| 31.5: externe Einzelprüfung des Anmelde-Hosts | `docs/betrieb/ueberwachung-erreichbarkeit.md:4–7,15–16`, `.kiro/specs/01-archiv-kern/tasks.md:686` | fehlt: bewusst nicht gewählt; kein eigener externer Alarm |
| Postfachquote | Mail-Postfächer beim jeweiligen Anbieter | nur Betrieb: Quote und Alarmweg je eingerichtetem Postfach prüfen; Schwellen und Zustellung festlegen |
| Prüfung des Werkzeugs in der CI | `tools/test_ueberwachung_pruefen.py`, `.github/workflows/ci.yml` | im Repo belegt: synthetische Tests laufen in der CI; das ist kein Betriebsnachweis |

**Auftragsalarm:** Die App bündelt neue endgültige Fehler je aktivem Mandanten und versendet höchstens eine Mail pro
Stunde. Bei Versandfehlern bleibt die Meldung offen; nach einem Abbruch oder unklaren Versandfehler sind Wiederholungen
möglich. Bestehende Fehler beim Einspielen werden nicht nachträglich gemeldet. Die Testzustellung wurde bestätigt;
die laufende Überwachung der Kennzahlen und fehlender Reihen bleibt Aufgabe von Infra.

**Entscheid Fabian 16.12.2026:** Alarme für fehlgeschlagene Aufträge 31.5 werden nach dem Wechsel und vor den ersten echten
Belegen eingerichtet und geprüft. Die Testzustellung ist inzwischen bestätigt; die übrigen Nachweise zu 31.5 bleiben
offen. Die App-Mail ersetzt keinen unabhängigen Alarm für fehlgeschlagene Aufträge. Alle weiteren für echte Belege
geltenden Überwachungsnachweise bleiben offen.

## Messpunkte und Alarme

Die Sollwerte stammen aus `deploy/infomaniak/compose.yml`. Je Dienst genau einen laufenden, gesunden Container
überwachen; `starting`, `unhealthy`, fehlender Container und fehlende Messung sind kein gesunder Zustand.
`api` enthält auch den Worker. `migration` ist ein Einmaldienst und darf nach erfolgreichem Abschluss beendet sein;
Fehlschlag oder Überschneidung mit `api` alarmieren. Das Monitoring muss auch seinen eigenen Ausfall melden.

| Dienst | Speicherlimit | CPU-Limit | Messpunkt und Alarm |
| --- | ---: | ---: | --- |
| `api` | 1024 MiB | 0.2 | Container-Health, interne Readiness und Liveness; Ausfall, fehlende Messung, OOM, Neustart und Limitabweichung melden. Aufträge und JVM zusätzlich unten. |
| `db` | 256 MiB | 0.3 | Container-Health (`pg_isready`), Ausfall, OOM, Neustart und Limitabweichung melden. |
| `kc` | 640 MiB | 0.6 | Container-Health (interne Readiness), Ausfall, OOM, Neustart und Limitabweichung melden. |
| `sftp` | 96 MiB | 0.1 | Container-Health (lokaler TCP-Eingang), Ausfall, OOM, Neustart und Limitabweichung melden; zusätzlich `sitzungskontingent_alarm` aus dem JSON-Protokoll als Alarm übernehmen (höchstens einmal je Benutzer und Stunde). Health beweist keinen erfolgreichen SFTP-Login. |
| `werkzeuge` | 1024 MiB | 0.5 | Container-Health (`/health`), Ausfall, OOM, Neustart und Limitabweichung melden. |

Zusammen **3040 MiB / 1.7 CPU** (Entscheid Fabian 12.12.2026). `migration` hat 1024 MiB / 0.2 CPU statt `api`, nicht zusätzlich; das Budget
setzt voraus, dass beide nicht gleichzeitig laufen. Docker-Limits sind Obergrenzen, nicht der gemessene Verbrauch.
Verbrauch und CPU laufend je Dienst erfassen; Auslastung und verfügbare Host- und Plattenkapazität im Monitoring
beobachten. Zusätzliche Warnschwellen und Verzögerungen für Containerverbrauch und Fehleraufträge sind betrieblich
festzulegen; weder ein erfundener Wert noch ein fehlender Messpunkt darf als eingerichtet gelten.

**Upload-Platzmangel:** Steigt `archiv_anfragelimit_abgelehnt_total` mit `grund="PLATZMANGEL"`,
wurden Uploads wegen fehlendem Arbeitsbereich abgelehnt. Freien Platz des Upload-Arbeitsbereichs und
noch laufende oder hängende Uploads prüfen; laufende Uploads belegen zusätzlich reservierten Platz.
Bleibt die Ablehnung bestehen, Ursache über den freigegebenen Betriebsweg beheben und einen Neustart
des API-Dienstes prüfen. Danach freien Platz und Upload-Funktion erneut prüfen; der Neustart setzt
die im Prozess gehaltenen Reservierungen und Kontingentzähler zurück.

| Messpunkt | Regel und Alarmweg |
| --- | --- |
| Öffentliche Erreichbarkeit | Unabhängig von der VPS `/q/health/live` des Anwendungs-Hosts prüfen, Fehler und fehlende Messungen alarmieren. Der Anmelde-Host wird bewusst nicht extern geprüft; ein alleiniger Ausfall bleibt dort eine bekannte Lücke. Container-Health und interne Readiness ergänzen, ersetzen aber keine externe Anmeldeprüfung. |
| Interne Detail-Health und `/q/metrics` | Im Produktionsprofil auf der lokalen Management-Schnittstelle des API-Containers; einen geeigneten Zugang für das freigegebene Monitoring einrichten. Abruffehler und fehlende Reihen je aktivem Mandanten alarmieren, niemals als null interpretieren. Öffentlich darf nur die schlanke Liveness erreichbar sein. |
| Aufträge und Eingangskorb | `archiv_auftraege{mandant,status="FEHLER"}`, `OFFEN`, `LAEUFT`, `archiv_dokumente` und `archiv_eingangskorb` je Mandant beobachten. Die App meldet neue endgültig fehlgeschlagene Aufträge gebündelt je Mandant; die Zustellung ist betrieblich nachzuweisen. |
| Korrekturquote | `archiv_ki_feld_bestaetigt_total`, `archiv_ki_feld_korrigiert_total` und `archiv_ki_feld_korrekturquote` je Mandant/Feld erfassen; Gauge gilt seit Prozessstart, 90-Tage-Quote aus den Zählern berechnen. Lokale Vorschläge getrennt über `archiv_ki_lokal_feld_bestaetigt_total`, `archiv_ki_lokal_feld_korrigiert_total` und `archiv_ki_lokal_feld_korrekturquote` erfassen. |
| JVM-Speicher | `archiv_jvm_speicher_prozent` je Pool: Warnung ab 85 %, kritisch ab 95 %; Heap nach letzter GC. Die App mailt je Bereich und Stufe. Fehlendes Maximum ergibt keine Reihe und muss separat geklärt werden. |
| SMTP-Anmeldung | `mail_versand_konfiguriert` und `mail_versand_anmeldung_ok` unabhängig vom Mailweg beobachten. Bei `0` der Anmeldung das Passwort des Postfachs prüfen, das GitHub-Secret `ARCHIV_SMTP_PASSWORT` neu setzen und über die Pipeline deployen. Fehlt die Anmeldung trotz konfiguriertem Passwort nach dem Start, ist das ein eigener Alarm, kein Erfolg. `mail_versand_letzter_erfolg_sekunden` zeigt die Unix-Zeit des letzten Erfolgs seit Prozessstart; vor einem Erfolg fehlt sie. |
| Fachliche Alarme | App-Mail bei Dokument > 1 h in `VERARBEITUNG`, `FEHLER` oder `ARCHIVIERUNG_FEHLER`, fehlendem Manifest, gescheitertem Prüflauf und fehlendem/zu altem Sicherungsexport. Sicherungsprüfung ist standardmässig aus und nach 31.7 erst bei laufender täglicher Sicherung einzuschalten (`archiv.ueberwachung.sicherung-aktiv`). Einzelheiten und Grenzen: [Alarme](../alarme.md). |
| Sicherung und Restore-Probe | Fehlschlag des Sicherungs- bzw. Probe-Workflows unabhängig von der App melden. **Zusätzlich** im Monitoring fehlgeschlagenen Probe-Lauf und letzten grünen Lauf **älter als 35 Tage** alarmieren; fehlender, unlesbarer, zukünftiger oder veralteter Status ist ein eigener Alarm, kein Erfolg. Statusquelle und Zeitstempel im Infra-Verfahren nachweisen; Exportalter der App ist kein Restore-Nachweis. |
| Gesamte VPS | Jeden OOM-Abbruch auf der VPS und jede fehlgeschlagene Health einer anderen App unabhängig überwachen; nur Anzahl und Zeitpunkt dokumentieren, keine fremden Namen. In Stufe B Fabian alarmieren und nicht weiter deployen, bis er entschieden hat; das Archiv nicht automatisch stoppen. Req 16.18 vor der Freigabe echter Belege nachweisen. |

**Alarmweg:** Monitoring und Sicherungs-/Probe-Workflow müssen unabhängig von der Archiv-App den Inhaber über den
freigegebenen Betriebskanal erreichen; die App versendet ihre fachlichen Alarme zusätzlich per SMTP. Empfänger,
Kanal, Zuständigkeit, Wiederholungen und Eskalation legt Fabian ausserhalb des Repos fest. Ein Erfolg im Log ist kein
Zustellungsnachweis. Fehlt bei der App Empfänger oder SMTP-Passwort, startet sie trotzdem und eine Mail kann ausbleiben
([Einrichtung](../../README.md#benachrichtigungen-per-mail-spec-01-aufgabe-56)). Auch einen Ausfall dieses Mailwegs
unabhängig erkennen und einen zugestellten synthetischen Test belegen.
Die App prüft die Anmeldung nach dem Start und danach alle sechs Stunden ohne Mailversand, mit einer Zeitgrenze von
zehn Sekunden. Daneben zählt jeder tatsächliche Versandversuch. Bei Zeitüberschreitung oder anderem Verbindungsfehler
fehlt der Anmeldestatus bis zum nächsten Ergebnis; die letzte Erfolgszeit bleibt erhalten. Die Prüfung belegt keine
Zustellung. In der Restore-Probe und ohne Passwort findet keine Anmeldung statt.

Vorschlag für einen Alarm bei fehlendem oder zu altem Versand-Erfolg: Prometheus prüft den fehlenden Zeitstempel bei
konfiguriertem Mailversand, einen Zeitstempel älter als 24 Stunden und eine fehlgeschlagene SMTP-Anmeldung gemeinsam.
Die 24-Stunden-Schwelle ist ein Vorschlag; Fabian legt sie fest:

```promql
(time() - mail_versand_letzter_erfolg_sekunden > 86400)
or
(mail_versand_konfiguriert == 1 unless mail_versand_letzter_erfolg_sekunden)
or mail_versand_anmeldung_ok == 0
```

Ein fehlender Erfolgszeitstempel ist damit kein Erfolg und löst den Alarm aus, sobald der Versand konfiguriert ist.
Die Prometheus-Alarmregel braucht zusätzlich eine Wartezeit mit `for:` (zum Beispiel `for: 5m`), damit ein nur
kurzzeitig fehlender oder fehlerhafter Status nach einem Neustart nicht sofort alarmiert. Die konkrete Wartezeit ist
betrieblich festzulegen.

**Sicherungsprüfung einschalten:** `ARCHIV_UEBERWACHUNG_SICHERUNG_AKTIV` bleibt ohne Einstellung `false`. Erst nach
nachgewiesenem erstem Sicherungslauf und bei laufender täglicher Sicherung setzt Fabian die GitHub-Variable auf `true`
und übernimmt sie über den freigegebenen Deploy-Weg. Die Workflow-Unterstützung ist bereits enthalten (siehe
[Workflow-Patches](./workflow-patches.md)). Danach meldet die App je Sicherungsart
`FEHLT` bei fehlendem Export beziehungsweise `ZU_ALT` bei einem Export älter als die Frist (standardmässig 36 Stunden).
Dies ersetzt weder den unabhängigen Alarm bei Workflow-Fehlschlag noch den Restore-Nachweis. Ausschalten erledigt
offene Sicherungsalarme nicht.

**Restore-Wartungsfenster:** Nur Erreichbarkeits- und Health-Ausfallalarme des Archivs während des ausdrücklich
hinterlegten Fensters unterdrücken. Probe-Fehlschlag, fehlendes Ergebnis, OOM und andere Apps bleiben alarmiert. Nach
Fensterende sofort wieder prüfen und alarmieren, wenn `api` nicht gesund ist. Fensterende darf nicht von einem
erfolgreichen Probe-Lauf abhängen. Vorgesehene Dauer aus 31.4 messen, nicht raten.

## Lesende Vorprüfung für Fabian

Die folgenden Befehle auf dem freigegebenen Ziel in einem Checkout des freigegebenen Repo-Stands aus der
Repository-Wurzel ausführen; Docker muss den unabhängig bestätigten lokalen Daemon verwenden. Die Docker-Berechtigung
ist praktisch Host-Administratorzugriff, darum nur einem vertrauenswürdigen Betreiber geben. Befehle sind lesend,
richten keine Alarme ein und ersetzen keine unabhängige Prüfung der laufenden Alarmsysteme.

1. Konfigurations- und Health-Snapshot der fünf Dienste:

   ```sh
   python3 tools/ueberwachung_pruefen.py
   ```

   Erwartet: fünf Zeilen `OK`, keine Migrationsmeldung, Exit 0. Exit 1 bedeutet Abweichung, Exit 2 unvollständige
   Prüfung. Das Skript sucht ausschliesslich Projekt `archiv`, prüft Zustand, Docker-Health und Limits der fünf
   Dienste sowie aktive Migrationscontainer. Eine aktive Migration ist bei dieser Betriebsprüfung eine Abweichung;
   während eines geplanten Migrationsfensters ist das Ergebnis entsprechend einzuordnen. Die Abfragen erfolgen
   nacheinander und belegen keine lückenlose Gleichzeitigkeit. `OOMKilled` betrifft nur den aktuellen Containerzustand;
   nach Neustart kann ein früherer OOM unsichtbar sein. Ereignishistorie, gescheiterte abgeschlossene Migrationen,
   Host-OOM und andere Apps prüft das Skript nicht. Dafür ist unabhängiges Monitoring erforderlich.

2. Öffentliche Liveness:

   ```sh
   curl --fail --silent --show-error --max-time 10 https://archiv.apps.urinet.ch/q/health/live
   ```

   Erwartet: HTTP 200 und JSON mit `"status":"UP"`; ein Fehler oder Timeout ist ein Alarm. Der Test vom Zielrechner
   ersetzt nicht die unabhängige externe Prüfung.

3. Interne Readiness und Kennzahlen direkt innerhalb des API-Containers lesen:

   ```sh
   docker exec "$(docker ps -q --filter label=com.docker.compose.project=archiv --filter label=com.docker.compose.service=api)" bash -c 'exec 3<>/dev/tcp/127.0.0.1/9000; printf "GET /q/health/ready HTTP/1.0\r\nHost: localhost\r\n\r\n" >&3; cat <&3'
   ```

   Erwartet: HTTP 200 und JSON mit Status `UP`; bei Fehler, fehlendem Container oder mehreren Treffern ist die
   Prüfung fehlgeschlagen. Die Antwort kann interne Details enthalten und gehört nicht ins Repo.

   ```sh
   docker exec "$(docker ps -q --filter label=com.docker.compose.project=archiv --filter label=com.docker.compose.service=api)" bash -c 'exec 3<>/dev/tcp/127.0.0.1/9000; printf "GET /q/metrics HTTP/1.0\r\nHost: localhost\r\n\r\n" >&3; cat <&3' | grep -E '^HTTP/|^archiv_(auftraege|dokumente|eingangskorb|jvm_speicher_prozent|ki_(feld_|lokal_feld_))|^mail_versand_(konfiguriert|anmeldung_ok|letzter_erfolg_sekunden)'
   ```

   Erwartet: HTTP 200 und nach dem Erhebungstakt Reihen für jeden aktiven Mandanten und die JVM-Pools mit Maximum.
   KI-Feldreihen entstehen je Herkunft erst beim ersten Zählen; fehlen sie danach, Erhebung prüfen. Ein Teilresultat
   oder HTTP 200 allein beweist weder Vollständigkeit noch Abrufbarkeit durch das Monitoring.

4. Öffentliche Abschirmung getrennt prüfen:

   ```sh
   curl --silent --show-error --max-time 10 --output /dev/null --write-out 'HTTP %{http_code}\n' https://archiv.apps.urinet.ch/q/metrics
   ```

   ```sh
   curl --silent --show-error --max-time 10 --output /dev/null --write-out 'HTTP %{http_code}\n' https://archiv.apps.urinet.ch/q/health/ready
   ```

   Erwartet: kein HTTP 200 und keine Weiterleitung auf eine öffentlich erreichbare Detailantwort; Netzwerkfehler ist
   kein Nachweis der Abschirmung. Internen Monitoring-Zugriff getrennt nachweisen, ohne Pfade öffentlich freizugeben.

## Zu installieren, Nachweis, wie prüfen

Die folgenden Punkte liegen bei Fabian/Infra; eine Repo-Änderung richtet sie nicht ein. Tests nur über freigegebene,
isolierte Verfahren mit synthetischen Daten durchführen und keine produktiven Daten verändern.

1. **Erreichbarkeit und Health.** Zu installieren: unabhängige externe Anwendungsprüfung, interne Dienst-Health
   und Alarm bei Ausfall oder fehlender Messung. Nachweis: Regel, Zustellung und Wiederherstellung. Wie prüfen:
   Ausfall und fehlende Messung getrennt simulieren und den unabhängigen Alarmweg kontrollieren.
2. **Interne Kennzahlen und Fehleraufträge.** Zu installieren: Abruf über einen geeigneten Zugang zur lokalen Management-Schnittstelle, Fehlerauftragsalarm je aktivem
   Mandanten, Alarm für fehlende Reihen sowie die übrigen Kennzahlen und JVM-Schwellen. Nachweis: Regel, Schwelle,
   Wartezeit und Zustellung. Wie prüfen: synthetischen Fehlerauftrag und fehlende Messreihe getrennt prüfen; Alarme für fehlgeschlagene Aufträge nach dem Wechsel und vor echten Belegen nachweisen; bis dahin täglich manuell prüfen.
3. **App-Mail und Sicherung.** Zu installieren: Empfänger und Secret-Datei über den freigegebenen Deploy-Weg;
   Sicherungsprüfung nach nachgewiesenem erstem Sicherungslauf und bei laufender täglicher Sicherung einschalten und Workflow-Fehler unabhängig melden. Nachweis:
   zugestellte Test-Mail und unabhängiger Sicherungsalarm. Wie prüfen: synthetischen App-Alarm und fehlgeschlagenen
   Sicherungslauf getrennt auslösen; keine Secret-Werte ausgeben.
4. **Restore-Ergebnis.** Zu installieren: Workflow-Fehler und Monitoring-Regeln für fehlgeschlagenen Lauf, letzten
   grünen Lauf über 35 Tage und fehlenden, unlesbaren, zukünftigen oder veralteten Status. Nachweis: Quelle, Regeln
   und Zustellung für jeden Fall. Wie prüfen: synthetische Statusfälle getrennt einspeisen; den echten Probe-Ablauf
   nur über einen freigegebenen Testweg nachweisen (`docs/betrieb/restore-probe-diagnose.md:8–12`).
5. **Restore-Wartungsfenster.** Zu installieren: zeitlich begrenztes Fenster ausschliesslich für erwartete
   Erreichbarkeits- und Health-Ausfälle des Archivs, unabhängiges Ende und Wiederanlaufalarm. Nachweis: Fenster,
   nicht unterdrückte Probe- und Fremdalarme, Alarm nach Ende und Rückkehr zu gesund. Wie prüfen: im synthetischen
   Fenster Ausfall und gescheiterte Probe, danach eine weiterhin ungesunde API und ihre Erholung getrennt prüfen.
6. **VPS und Budget.** Zu installieren: VPS-weite Speicherabbruch-Ereignisse, Health anderer Apps, aktive Migration
   parallel zur API und Ausfall der Messquelle. Nachweis: Regeln, Zustellung und Deploy-Sperre bis zu Fabians
   Entscheid. Wie prüfen: Ereignisse und ausgefallene Messung synthetisch einspielen; keine fremden Namen festhalten.
7. **Abschluss.** Zu installieren: unabhängiger Alarmweg mit Verantwortlichkeit und Eskalation. Nachweis: Zeitpunkt,
   geprüfter Commit, Zustellung, Ergebnisse und Verweis auf Betriebsnachweise ausserhalb des Repos. Wie prüfen:
   alle obigen Fälle sowie Rückkehr zum Normalzustand durchgehen.
8. **Postfachquote.** Zu prüfen: Quote und verfügbaren Speicher jedes eingerichteten Mail-Postfachs beim Anbieter;
   Schwellen, Empfänger und Alarmweg festlegen. Nachweis: synthetische Prüfung der Schwellen und Zustellung.
   Eine fehlende Quote oder Zustellungsbestätigung gilt nicht als geprüft.

**Stand 21.12.2026:** 31.5 ist für das Go erfüllt; nicht eigens ausgelöste Alarmfälle sind als Restrisiko bis 31.03.2027
angenommen (Fabian, 21.12.2026; `.kiro/specs/01-archiv-kern/tasks.md`, 31.5). Ein oben fehlender Nachweis gilt damit
nicht als erbracht.

## Testmail für die Auftragsüberwachung

Im freigegebenen Wegwerf-Container des Dienstes `api` wie bei
[`mandant pruefen`](./mandant-pruefen.md) ausführen; die Platzhalter ersetzen und vorher ausreichend
Speicher für den zweiten API-Container sicherstellen:

```sh
sudo docker compose --project-directory <compose-verzeichnis> -f <compose-datei> -f /srv/etc/archiv-compose-run.yml \
  run --rm --no-deps -T -l traefik.enable=false api \
  sh -c 'exec java $JAVA_OPTS_APPEND -jar /deployments/quarkus-run.jar alarm testen <mandant-code>'
```

Exit 0 bestätigt die Annahme durch SMTP, nicht die Zustellung. Exit 1 bedeutet: aktiven Mandanten,
Alarmempfänger und SMTP-Passwort prüfen; Exit 2 bezeichnet einen falschen Aufruf, Exit 3 einen technischen
Fehler. Die als Test gekennzeichnete Mail enthält nur Zeitpunkt und Mandantencode. Empfang unabhängig
bestätigen und den Nachweis geschützt ausserhalb des Repos festhalten. Es entstehen keine Aufträge oder
Alarmeinträge. Der Test ersetzt weder die Prüfung der Fehlerauftrags-Regel noch des unabhängigen Alarmwegs.
