# Überwachung vor dem Wechsel auf Stufe B

Vorbereitung für Aufgabe 31.5, Stand 11.12.2026. **Nicht eingerichtet und kein Betriebsnachweis.** Fabian richtet
Monitoring und Alarmweg über das freigegebene Infra-Verfahren ein und hält Zustellung und Ergebnisse ausserhalb des
Repos fest. Keine Zugangsdaten, Betriebsadressen, Dokumentinhalte, Personendaten oder Namen anderer Apps ins Repo
übernehmen. Diese Anleitung ändert weder den Server noch die Monitoring-Konfiguration.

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
| `sftp` | 96 MiB | 0.1 | Container-Health (lokaler TCP-Eingang), Ausfall, OOM, Neustart und Limitabweichung melden; dies beweist keinen erfolgreichen SFTP-Login. |
| `werkzeuge` | 1024 MiB | 0.5 | Container-Health (`/health`), Ausfall, OOM, Neustart und Limitabweichung melden. |

Zusammen **3040 MiB / 1.7 CPU** (Entscheid Fabian 12.12.2026). `migration` hat 1024 MiB / 0.2 CPU statt `api`, nicht zusätzlich; das Budget
setzt voraus, dass beide nicht gleichzeitig laufen. Docker-Limits sind Obergrenzen, nicht der gemessene Verbrauch.
Verbrauch und CPU laufend je Dienst erfassen; Auslastung und verfügbare Host- und Plattenkapazität im Monitoring
beobachten. Zusätzliche Warnschwellen und Verzögerungen für Containerverbrauch und Fehleraufträge sind betrieblich
festzulegen; weder ein erfundener Wert noch ein fehlender Messpunkt darf als eingerichtet gelten.

| Messpunkt | Regel und Alarmweg |
| --- | --- |
| Öffentliche Erreichbarkeit | Unabhängig von der VPS `/q/health/live` des Anwendungs-Hosts prüfen, Fehler und fehlende Messungen alarmieren. Der Anmelde-Host wird bewusst nicht extern geprüft; ein alleiniger Ausfall bleibt dort eine bekannte Lücke. Container-Health und interne Readiness ergänzen, ersetzen aber keine externe Anmeldeprüfung. |
| Interne Detail-Health und `/q/metrics` | Nur intern vom freigegebenen Monitoring aus abrufen; Abruffehler und fehlende Reihen je aktivem Mandanten alarmieren, niemals als null interpretieren. Öffentlich darf nur die schlanke Liveness erreichbar sein. |
| Aufträge und Eingangskorb | `archiv_auftraege{mandant,status="FEHLER"}`, `OFFEN`, `LAEUFT`, `archiv_dokumente` und `archiv_eingangskorb` je Mandant beobachten. Fehleraufträge nach betrieblich festgelegter Schwelle und Wartezeit melden. Der Dokumentalarm nach > 1 h ist **kein** Ersatz für einen Fehlerauftragsalarm. |
| Korrekturquote | `archiv_ki_feld_bestaetigt_total`, `archiv_ki_feld_korrigiert_total` und `archiv_ki_feld_korrekturquote` je Mandant/Feld erfassen; Gauge gilt seit Prozessstart, 90-Tage-Quote aus den Zählern berechnen. |
| JVM-Speicher | `archiv_jvm_speicher_prozent` je Pool: Warnung ab 85 %, kritisch ab 95 %; Heap nach letzter GC. Die App mailt je Bereich und Stufe. Fehlendes Maximum ergibt keine Reihe und muss separat geklärt werden. |
| Fachliche Alarme | App-Mail bei Dokument > 1 h in `VERARBEITUNG`, `FEHLER` oder `ARCHIVIERUNG_FEHLER`, fehlendem Manifest, gescheitertem Prüflauf und fehlendem/zu altem Sicherungsexport. Sicherungsprüfung ist standardmässig aus und nach 31.7 erst bei laufender täglicher Sicherung einzuschalten (`archiv.ueberwachung.sicherung-aktiv`). Einzelheiten und Grenzen: [Alarme](../alarme.md). |
| Sicherung und Restore-Probe | Fehlschlag des Sicherungs- bzw. Probe-Workflows unabhängig von der App melden. **Zusätzlich** im Monitoring fehlgeschlagenen Probe-Lauf und letzten grünen Lauf **älter als 35 Tage** alarmieren; fehlender, unlesbarer, zukünftiger oder veralteter Status ist ein eigener Alarm, kein Erfolg. Statusquelle und Zeitstempel im Infra-Verfahren nachweisen; Exportalter der App ist kein Restore-Nachweis. |
| Gesamte VPS | Jeden OOM-Abbruch auf der VPS und jede fehlgeschlagene Health einer anderen App unabhängig überwachen; nur Anzahl und Zeitpunkt dokumentieren, keine fremden Namen. In Stufe B Fabian alarmieren und nicht weiter deployen, bis er entschieden hat; das Archiv nicht automatisch stoppen. Vor dem Wechsel gilt 16.18. |

**Alarmweg:** Monitoring und Sicherungs-/Probe-Workflow müssen unabhängig von der Archiv-App den Inhaber über den
freigegebenen Betriebskanal erreichen; die App versendet ihre fachlichen Alarme zusätzlich per SMTP. Empfänger,
Kanal, Zuständigkeit, Wiederholungen und Eskalation legt Fabian ausserhalb des Repos fest. Ein Erfolg im Log ist kein
Zustellungsnachweis. Fehlt bei der App Empfänger oder SMTP-Passwort, startet sie trotzdem und eine Mail kann ausbleiben
([Einrichtung](../../README.md#benachrichtigungen-per-mail-spec-01-aufgabe-56)). Auch einen Ausfall dieses Mailwegs
unabhängig erkennen und einen zugestellten synthetischen Test belegen.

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

   Erwartet: fünf Zeilen `OK`, Exit 0. Exit 1 bedeutet Abweichung, Exit 2 unvollständige Prüfung. Das Skript sucht
   ausschliesslich Projekt `archiv` und die fünf Dienst-Labels, prüft Zustand, Docker-Health und Limits. Es meldet
   `OOMKilled` des aktuellen Containerzustands; nach Neustart kann ein früherer OOM unsichtbar sein. Es prüft weder
   Ereignishistorie, tatsächliche Migration noch Host-OOM und keine anderen Apps. Für diese Punkte ist das
   unabhängige Monitoring erforderlich.

2. Öffentliche Liveness:

   ```sh
   curl --fail --silent --show-error --max-time 10 https://archiv.apps.urinet.ch/q/health/live
   ```

   Erwartet: HTTP 200 und JSON mit `"status":"UP"`; ein Fehler oder Timeout ist ein Alarm. Der Test vom Zielrechner
   ersetzt nicht die unabhängige externe Prüfung.

3. Interne Readiness und Kennzahlen direkt innerhalb des API-Containers lesen:

   ```sh
   docker exec "$(docker ps -q --filter label=com.docker.compose.project=archiv --filter label=com.docker.compose.service=api)" bash -c 'exec 3<>/dev/tcp/127.0.0.1/8080; printf "GET /q/health/ready HTTP/1.0\r\nHost: localhost\r\n\r\n" >&3; cat <&3'
   ```

   Erwartet: HTTP 200 und JSON mit Status `UP`; bei Fehler, fehlendem Container oder mehreren Treffern ist die
   Prüfung fehlgeschlagen. Die Antwort kann interne Details enthalten und gehört nicht ins Repo.

   ```sh
   docker exec "$(docker ps -q --filter label=com.docker.compose.project=archiv --filter label=com.docker.compose.service=api)" bash -c 'exec 3<>/dev/tcp/127.0.0.1/8080; printf "GET /q/metrics HTTP/1.0\r\nHost: localhost\r\n\r\n" >&3; cat <&3' | grep -E '^HTTP/|^archiv_(auftraege|dokumente|eingangskorb|jvm_speicher_prozent|ki_feld_)'
   ```

   Erwartet: HTTP 200 und nach dem Erhebungstakt Reihen für jeden aktiven Mandanten und die JVM-Pools mit Maximum.
   KI-Feldreihen entstehen erst beim ersten Zählen; fehlen sie danach, Erhebung prüfen. Ein Teilresultat oder HTTP 200
   allein beweist weder Vollständigkeit noch Abrufbarkeit durch das Monitoring.

4. Öffentliche Abschirmung getrennt prüfen:

   ```sh
   curl --silent --show-error --max-time 10 --output /dev/null --write-out 'HTTP %{http_code}\n' https://archiv.apps.urinet.ch/q/metrics
   ```

   ```sh
   curl --silent --show-error --max-time 10 --output /dev/null --write-out 'HTTP %{http_code}\n' https://archiv.apps.urinet.ch/q/health/ready
   ```

   Erwartet: kein HTTP 200 und keine Weiterleitung auf eine öffentlich erreichbare Detailantwort; Netzwerkfehler ist
   kein Nachweis der Abschirmung. Internen Monitoring-Zugriff getrennt nachweisen, ohne Pfade öffentlich freizugeben.

## Einrichtung und Nachweis durch Fabian

- [ ] Monitoring-Quelle intern mit den obigen Messpunkten verbinden; alle fünf Dienst-Labels, Limits, Health und
  Ausfall der Messquelle prüfen. Migration, Host-OOM und Health anderer Apps unabhängig einbeziehen.
- [ ] Alarme einschliesslich Fehleraufträgen, JVM-Pools, Backup, Probe-Fehlschlag, fehlendem Status und > 35 Tagen
  sowie Wartungsfenster und Wiederanlaufregel im zuständigen Infra-Verfahren konfigurieren.
- [ ] App-Empfänger und SMTP-Secret-Datei über den freigegebenen Deploy-Weg setzen; Sicherungsprüfung erst mit
  laufender Sicherung aktivieren. Keine Secret-Werte ausgeben.
- [ ] Mit freigegebenen synthetischen Tests getrennt Ausfall, Fehlerauftrag, Mailzustellung, Probe-Fehlschlag,
  fehlenden/alten Probe-Status und fehlgeschlagenen Wiederanlauf nach Fensterende prüfen. Auch den unabhängigen
  Alarmweg und die Rückkehr zum Normalzustand nachweisen; keine produktiven Daten verändern.
- [ ] Zeitpunkt, geprüften Commit, Resultate und Verweis auf die Betriebsnachweise ausserhalb des Repos festhalten.
  Erst nach allen Nachweisen darf Fabian Aufgabe 31.5 abhaken.

Solange Einrichtung oder Nachweise fehlen, bleibt 31.5 offen und der Wechsel ist nicht freigegeben.
