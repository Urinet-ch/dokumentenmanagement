# Deploy und Rollback

Stand: Abgleich mit Urinet-ch/infomaniak-vps#55 am 29.12.2026; kein Zugriff
auf den Zielhost. Deploys laufen über die Pipeline.

## Image-Build bei Updates prüfen

Der Build gibt für die API-, Datenbank-, Keycloak- und SFTP-Images die installierten Paketnamen (Datenbank: Debian, übrige: Ubuntu) und
Versionen im Build-Log aus. Bei einem Image-Build mit Betriebssystem-Updates die Paketliste im jeweiligen
Build-Schritt prüfen und sicherstellen, dass die erwarteten aktualisierten Versionen enthalten sind. Die Ausgabe
ist ein Log-Nachweis des gebauten Image-Inhalts, kein separater Inventar-Export. Images werden weiterhin über die
CI- und Deploy-Pipeline gebaut und ausgerollt.

## Wirkung und Grenzen

Die Wiederherstellung der vorherigen Konfiguration setzt voraus, dass auf dem
Zielhost eine Version von `/srv/bin/deploy-app.sh` mit dem Verhalten aus
Urinet-ch/infomaniak-vps#55 installiert ist. Ob dieser Stand auf einem Zielhost
installiert ist, wurde hier nicht geprüft; er muss vor dem Rollback über den
freigegebenen Betriebsweg bestätigt werden.

Mit diesem Skript prüft der Rollback einen gespeicherten vorherigen Stand
(`compose.yml`, `.env`, `secrets.env` und `secrets/`) vor jeder Änderung mit
`compose-policy.py` und der AAAA-Prüfung. Bei Ablehnung bricht es ohne Änderung
der Konfiguration oder Image-Tags ab. Nach erfolgreicher Prüfung stellt es
diesen Konfigurationsstand wieder her und setzt das Hauptimage
`<app>:current` auf `<app>:previous` sowie, soweit vorhanden, die zugehörigen
Dienstimages `<app>:<dienst>-current` auf `<app>:<dienst>-previous`.

Fehlt der gespeicherte Konfigurationsstand, bleibt die aktuelle Compose-Datei
samt Konfiguration bestehen und der Rollback setzt nur die Image-Tags zurück.
Fehlt das Haupt-Vorgängerimage, bricht der Rollback ab. Fehlt ein
Dienst-Vorgängerimage, bleibt dessen aktuelles Image bestehen und das Skript
meldet dies. Mit gespeichertem Konfigurationsstand tauscht der Rollback Images
und Konfiguration aus; ein zweiter Rollback stellt deshalb den vor dem ersten
aktiven Stand wieder her. Ohne gespeicherten Stand bleiben die
Vorgänger-Tags unverändert: Ein zweiter Rollback setzt wieder dasselbe
Vorgängerimage und führt nicht zum neueren Stand zurück; dafür ist ein Deploy
nötig.

Compose erstellt die Container mit der jeweils aktiven Compose-Datei neu.
**Wichtig: Datenbank, Schemaänderungen und Volumes werden in keinem Fall
zurückgesetzt.** Ein Datenbank-Restore ist ein separates Verfahren.

## Geplanter Rückweg auf einen früheren Stand (SR-B12-11)

Ein früherer Stand kommt nur in Frage, wenn er auf `main` liegt, sein
CI-Nachweis für den verwendeten Workflow genügt und er mit dem tatsächlichen
Datenbank- und Datenstand sowie der benötigten Konfiguration verträglich ist.
Der aktuelle Workflow startet von Hand auf `main`; er bietet keine freie
Commit-Auswahl. Ein geeigneter früherer, von `main` gestarteter Deploy-Lauf
kann wie unten beschrieben vollständig wiederholt werden, sofern GitHub dies
noch zulässt. Dabei gilt die Workflow-Datei des damaligen Commits, nicht die
heutige. Alternativ wird ein Revert per PR auf `main` gebracht und der neue
Stand regulär ausgeliefert.

Vor einem geplanten Rückweg:

1. Schreibvorgänge und laufende Arbeiten beurteilen und nötigenfalls anhalten;
   eine vollständige, passende Sicherung und ihre Wiederherstellbarkeit nach
   [Wiederherstellung](../wiederherstellung.md) nachweisen.
2. Ausgeführte oder teilweise ausgeführte Migrationen und zwischenzeitlich
   geschriebene Daten gegen die vorgesehene Vorversion prüfen. Bei unklarer
   oder fehlender Verträglichkeit keinen alten Stand ausliefern; Korrektur nach
   vorn oder ein separat geplantes Restore beurteilen.
3. Die konkrete Kombination aus Ausgangsstand und Zielstand mit synthetischen
   Daten vorproben, einschliesslich des Rückwegs; Umfang und nicht geprüfte
   Punkte festhalten. Die [Vorprobe](./deploy-vorprobe-2026-12-17.md) zeigt
   Beispiele, ist aber kein Nachweis für andere Stände.
4. Ergebnis, Datenverlust-Risiko und Vorgehen Fabian vorlegen und seine
   ausdrückliche Freigabe abwarten. Sicherung, Vorprobe und Freigabe sind
   organisatorische Voraussetzungen; der Deploy-Workflow weist sie nicht
   selbst nach.

Ein Image-Rollback setzt weder bereits ausgeführte Datenbankänderungen noch
spätere Schreibvorgänge zurück. Ein Restore ist ein eigenes Verfahren und
kann Änderungen seit der Sicherung verlieren. Der automatische Rückfall des
Workflows ist kein geplanter Rückweg: Er wird nur bei den im Workflow
festgelegten Fehlerbedingungen versucht und ersetzt die obige Prüfung nicht.
Ein konkreter produktiver Rückweg und seine Dauer bleiben bis zur jeweiligen
Probe und Betriebsprüfung offen.

Die tatsächliche Rollback-Dauer ist **nicht geprüft**. Das Skript begrenzt
`compose up` auf 600 Sekunden; das ist keine Zusage für die gesamte Dauer:
Sperrwartezeit und weitere Schritte kommen hinzu, und ein Timeout bedeutet
keinen erfolgreichen Rollback.

Die schrittweise Einordnung der Rückwege und Datenverlust-Risiken für den
Wechsel am 17./18.12. steht in [Rückweg beim Wechsel](./rueckweg-wechsel.md).

## Deploy an der Migration gescheitert

Im Deploy-Workflow auf die Fehlermeldung zum Dienst `migration` achten. Die API
startet erst, wenn der Migrationscontainer erfolgreich beendet wurde. Vor
jedem weiteren Deploy- oder Rollback-Versuch die Logs des Migrationscontainers
sichern:

```sh
docker ps -a --filter label=com.docker.compose.service=migration
docker logs <migrationscontainer-id> > <sicherer-pfad>/migration.log 2>&1
```

Ein weiterer Lauf kann den Container ersetzen und damit diese Diagnose
überschreiben. Logs ausserhalb des öffentlichen Repos sicher aufbewahren und
nicht unverändert in einen PR oder Kommentar kopieren.

## Deploy-Schritt selbst abgebrochen

Der Workflow überträgt das Bundle im Schritt «Deployen» per SSH an das
Deploy-Kommando der VPS. Durch `pipefail` wird auch ein fehlgeschlagener
SSH-Aufruf, zum Beispiel mit Exit 255, als Fehler dieses Schritts gewertet.
Das beweist jedoch nicht, ob der Zielhost das Kommando schon ausgeführt hat:
Die Verbindung kann abbrechen, während der Host noch arbeitet oder nachdem er
den neuen Stand übernommen hat.

Nach einem Fehler dieses Schritts laufen «Container gesund», «Öffentliche
Prüfung» und «Speicherabbrüche des Archivs» nicht. «Andere Apps der VPS nach
dem Deploy» wird trotzdem ausgeführt. Die Rollback-Stufe prüft danach das
Deploy-Log auf die Ausgabe eines Containerwechsels. Fehlt diese Ausgabe,
meldet der Workflow, dass vor dem Umschalten abgebrochen worden sei, und ruft
das Rollback-Kommando nicht auf. Das Log-Kriterium bestätigt den Zustand des
Zielhosts nicht. Scheitert auch die Prüfung der anderen VPS-Apps, wird die
Rollback-Stufe ebenfalls übersprungen. Ist die Ausgabe vorhanden, versucht der Workflow
`rollback archiv`; bei fehlendem Vorgänger-Image oder einem Fehler dieses
Kommandos bleibt der Rollback erfolglos. Wird ein Rollback ausgeführt, folgt
eine Statusprüfung. Ein Image-Rollback setzt weder eine begonnene
Datenbankmigration noch Datenänderungen zurück.

Auch das VPS-Kommando kann nach dem Laden der Images und dem Umschalten der
Image-Tags und Konfiguration bei einem Fehler von `compose up` mit Fehler
enden; laut Kommandoausgabe bleibt dann der neue Stand übernommen. Ein
Verbindungsabbruch oder ein roter Deploy-Schritt ist deshalb kein Nachweis,
dass der alte Stand noch aktiv oder die Anwendung erreichbar ist.

Bei einem abgebrochenen Deploy:

1. In GitHub Actions den fehlgeschlagenen Lauf und die Schritte «Deployen»,
   «Andere Apps der VPS nach dem Deploy», «Rollback» und «Zustand nach
   Rollback prüfen» ansehen. Ein Exit 255 oder eine fehlende Rollback-Ausgabe
   allein klärt den Zustand auf der VPS nicht.
2. Keine weiteren Deploy- oder Rollback-Versuche starten, solange an der VPS
   Wartungsarbeiten laufen. Nach deren ausdrücklichem Abschluss zuerst die
   Erreichbarkeit über den öffentlichen Health-Pfad gemäss [Prüfung
   danach](#prüfung-danach) prüfen und den Containerstatus über den
   freigegebenen Betriebsweg mit `status archiv` feststellen. Ist die VPS
   nicht erreichbar oder bleibt der Status unklar, den Zustand als ungeklärt
   behandeln und den VPS-Betrieb beiziehen.
3. Vor jedem manuellen Rollback in GitHub Actions prüfen, dass der Workflow
   nicht bereits erfolgreich zurückgerollt hat, und mit `status archiv`
   bestätigen, dass der neue Stand noch aktiv ist. Ist der automatische
   Rollback erfolgreich oder der neue Stand nicht mehr aktiv, keinen weiteren
   Rollback ausführen: Das Kommando ist nicht idempotent; ein zweiter Aufruf
   mit der gespeicherten Konfiguration stellt den Stand vor dem ersten
   Rollback wieder her. Bei Auslösern nach Req 16.30 auf Stufe B (OOM-Abbruch
   eines Containers oder fehlgeschlagene Health-Prüfung einer anderen
   VPS-App) Betrieb und Inhaber alarmieren und bis zu Fabians Entscheid weder
   weiter deployen noch manuell zurückrollen. Für einen Rollback, der danach
   freigegeben ist, mögliche oder teilweise ausgeführte Migrationen beurteilen
   und nur fortfahren, wenn Vorgänger-Image und Datenbankstand zusammenpassen,
   die VPS-Wartung abgeschlossen ist und der neue Stand nachweislich noch aktiv
   ist. Anschliessend Status, öffentlichen Health-Pfad und Anmeldung prüfen.
   Schlägt das Rollback fehl oder bleibt die Anwendung offline, nicht von einer
   Wiederherstellung ausgehen; den Zustand mit dem VPS-Betrieb klären. Tritt
   auf Stufe A das Abbruchkriterium nach Req 16.18 ein, gilt stattdessen:
   stoppen, kein Rollback (design.md, «Rollback»).
4. Einen neuen vollständigen Deploy-Lauf auf `main` erst starten, wenn die
   VPS-Wartung ausdrücklich beendet und der Serverzustand geklärt ist. Bei
   Auslösern nach Req 16.30 auf Stufe B zusätzlich Fabians Entscheid abwarten;
   tritt auf Stufe A das Abbruchkriterium nach Req 16.18 ein, stoppen und
   keinen weiteren Deploy starten. Ein abgebrochener Lauf darf nicht blind
   wiederholt werden. Nicht manuell `docker compose` ausführen.

Nachweis der beschriebenen Ablaufsteuerung: `.github/workflows/infomaniak-deploy.yml`,
Schritte «Deployen», «Andere Apps der VPS nach dem Deploy», «Rollback» und
«Zustand nach Rollback prüfen»; Verhalten des VPS-Kommandos
`/srv/bin/deploy-app.sh`, abgeglichen mit Urinet-ch/infomaniak-vps#55.

Nach einer Compose-Änderung hängt der Rückweg davon ab, ob der Zielhost den
Infra-Stand aus Urinet-ch/infomaniak-vps#55 installiert hat und ein vorheriger
Konfigurationsstand gespeichert ist. Mit beiden Voraussetzungen wird die
vorherige Compose-Datei vor dem Rollback geprüft und wiederhergestellt; bei
einer Ablehnung bleibt der Zustand unverändert. Fehlt eine der Voraussetzungen,
bleibt die aktuelle Compose-Datei bestehen. Sie kann dann weiterhin einen Befehl oder Dienst
verlangen, den das alte Image nicht kennt; der Rollback kann deshalb
fehlschlagen. In diesem Fall einen geeigneten erfolgreichen, von `main`
gestarteten Deploy-Lauf ermitteln und nach den obigen Voraussetzungen dessen
Commit, Workflow, CI-Nachweis und Ergebnis prüfen. Nur nach Fabians Freigabe den
ganzen Lauf erneut ausführen. So werden Images und Compose-Datei aus dem Commit
dieses Laufs erneut bereitgestellt:

```sh
gh run list --workflow infomaniak-deploy.yml --branch main --status success --limit 5
gh run view <lauf-id>
gh run rerun <lauf-id>
```

GitHub erlaubt die Wiederholung nur bis 30 Tage nach dem ursprünglichen Lauf
([GitHub-Dokumentation](https://docs.github.com/en/actions/how-tos/manage-workflow-runs/re-run-workflows-and-jobs)).
Ist diese Frist abgelaufen, kann dieser Lauf nicht mehr erneut ausgeführt werden.

Immer den ganzen Lauf wiederholen, nicht nur den Job «Deploy Produktion»: Das Artefakt mit den Images gilt nur einen Tag.
Ein Lauf wiederholt die Workflow-Datei seines Commits. Läufe vor der Trennung von Bauen und Ausliefern
(Spec 13, 42.6) lesen die Betriebswerte noch als Repo-Variablen und laufen ohne diese nicht mehr; für einen solchen
Stand stattdessen einen Revert-PR auf `main` mergen und neu deployen.

Das ist kein Datenbank-Rollback. Hat der fehlgeschlagene Lauf die Datenbank
bereits verändert oder eine Migration teilweise ausgeführt, zuerst den
tatsächlichen Datenbankstand und die Rückwärtskompatibilität der alten
Anwendung beurteilen. Bei nicht rückwärtskompatiblen oder irreversiblen
Schema- oder Datenänderungen den alten Deploy-Lauf nicht blind erneut
ausführen; eine Wiederherstellung der Datenbank ist ein separates Verfahren.

Mit Changeset `200-dokument-schutz-statuswechsel` werden auch Bestandszeilen
mit gesetztem `archiviert` und einem Status ungleich `ARCHIVIERT` vor Löschen
und Leeren geschützt. Vor dem Deploy den Bestand je Mandant auf solche Zeilen
prüfen und erforderlichen Bereinigungsbedarf vorgängig klären.

### Schema neuer als Image
Nach einem Rückfall läuft das ältere Image auf dem neueren Schema; Liquibase
lässt Changesets, die das ältere Image nicht kennt, stehen. Für
`150-quelle` (Quellenregister und Quellläufe, Spec 09, Aufgabe 27.6) heisst
das nach der ersten Nutzung:

- Tabellen `quelle` und `quelle_lauf` und die Spalte
  `dokument.quelle_lauf_id` bleiben mit ihren Daten; das ältere Image liest
  und schreibt sie nicht. Uploads in dieser Zeit erhalten keinen Quelllauf,
  und ein laufender Lauf zählt sie nicht.
- Dokumente mit `dokument.quelle` `GMAIL` oder `ORDNER` bleiben gültig; das
  ältere Image zeigt den Wert unverändert, kennt ihn aber nicht als
  Auswahlwert.
- Die Werkzeuge erhalten für `/quellen` und `/dokumente/pruefsummen` einen
  Fehler (404 oder 405), und das ältere Image übergeht die Formularfelder
  `quelle` und `quelllauf` beim Upload; Läufe deshalb vor dem Rückfall abschliessen oder danach als abgebrochen
  behandeln und neu starten.
- Das Rollback des Changesets selbst gilt nur vor der ersten Nutzung: Seine
  Wache bricht ab, sobald Läufe, Verweise, `GMAIL`/`ORDNER` oder geänderte
  Quellen bestehen, statt sie zu verwerfen. Ein Schema-Rückbau danach ist
  ein Datenbank-Restore, kein Rollback.

Kehrt das neuere Image zurück, übernimmt es den Stand wieder; Uploads aus der
Zwischenzeit bleiben ohne Quelllauf.

### Rückfall vor den Probelauf-Eingangskorb

Vor dem Image-Rollback alle Probeläufe beenden und laufende Aufrufe und
ausstehende Aufträge abarbeiten oder sicher beenden. Sicherstellen, dass keine
neuen Probevorschläge entstehen. Die benötigten Nachweise geschützt ausserhalb
des Repos sichern.
Die Ausgabe von `auswerten --json` vor dem Bereinigen sichern, da sie danach keinen gültigen Abnahmenachweis mehr liefert.
Die Bereinigung in einem Wartungsfenster ohne gleichzeitige Bestätigungen ausführen.

Mit dem aktuellen Image das folgende Betreiberkommando **für jeden betroffenen
Mandanten** ausführen. `<code>` durch dessen Mandantencode ersetzen; das
Kommando zeigt zur Kontrolle auch das zugehörige Schema `m_<code>` mit
Unterstrichen statt Bindestrichen an. Der Betriebsweg für den kurzlebigen
Dienst `api` steht im [README](../../README.md) unter «Admin-Kommandos auf der
VPS». Ohne Option zählt das Kommando nur:

```sh
archiv mandant ki-probelauf bereinigen <code>
archiv mandant ki-probelauf bereinigen <code> --ausfuehren
archiv mandant ki-probelauf bereinigen <code>
```

Die erste Ausgabe und das Schema prüfen, dann erst `--ausfuehren` aufrufen.
Die letzte Ausgabe muss für jeden Mandanten `Trockenlauf, gefunden 0
Probevorschläge` melden. Bei Fehler oder einer anderen Anzahl den Rückfall
nicht fortsetzen. Das Kommando entfernt nur `ki_vorschlag` mit dem Schlüssel
`probeLauf`; reguläre Vorschläge, Bewertungen, Laufdaten und Ereignisse bleiben.
Danach kann das Image über den Deploy-Rückfall gewechselt werden. Das Schema
bleibt dabei unverändert; ein Image-Rollback führt keinen Liquibase-Rollback aus.
Ein zusätzlicher Rollback von Changeset `229` entfernt Laufdaten und Bewertungen und gehört nicht zu diesem Ablauf;
die Annahmen aus Changeset `240` bleiben erhalten.

## Prüfung danach

Rollback-Ergebnis und Containerzustand im Deploy-Protokoll prüfen, auch
Meldungen über fehlende Dienst-Vorgängerimages. Anschliessend den öffentlichen
Health-Pfad prüfen:

```sh
curl --fail --show-error --silent https://<ziel-adresse>/q/health/live
```

Ein erfolgreicher Health-Aufruf allein beweist weder Anmeldung noch
Datenbankintegrität. Anmeldung, Lesen und Mandantenprüfung gemäss
[Mandantenbereitschaft](./mandant-pruefen.md) und die fachlich betroffenen
Funktionen separat prüfen; nicht prüfbare Punkte bleiben offen. Bei Fehlern
nicht von einem erfolgreichen Rollback ausgehen.

## Rückfall vor «Wissen je Mandant freischalten» (Spec 04, Req 22)
Der Rollback lässt die Datenbank stehen: die Spalte `public.mandant.wissen_freigeschaltet`
(Changeset `045`) und die Protokollaktionen `WISSEN_FREIGESCHALTET` und `WISSEN_ABGESCHALTET`
(Changeset `142`). Auch `liquibase rollback` baut die Bedingung der Aktionen in `142` bewusst nicht zurück,
weil das Zugriffsprotokoll unveränderlich ist; solche Einträge werden nie gelöscht.

Ein Image vor PR #751 hat folgende Folgen:
- Es kennt den Schalter nicht. Wissen ist dann für **alle** Mandanten verfügbar (Menü, Chat, Suche,
  öffentlicher Wissenschat, Ingest, Lint), auch für Mandanten, für die es abgeschaltet ist. Das Kommando
  `archiv mandant wissen` fehlt.
- Sobald ein Mandant einmal geschaltet wurde, enthält sein Zugriffsprotokoll Einträge mit den neuen Aktionen. Das
  ältere Image kann sie nicht lesen (`ProtokollResource`, `ProtokollAktion.valueOf`): `GET /api/v1/protokoll`
  antwortet mit 500, sobald die angefragte Seite einen solchen Eintrag enthält. Dadurch bricht die Seite
  «Zugriffsprotokoll». Ein Filter auf eine andere Aktion und das Schreiben neuer Einträge funktionieren weiter.

Entscheid Fabian 28.11.2026: Rückfall auf ein Image vor #751 wird nicht unterstützt; Abhilfe ist ein Deploy nach vorn. Protokolleinträge werden dafür nie gelöscht. Vor dem ersten Schalten (kein Eintrag
mit den beiden Aktionen) bleibt ein Rückfall ohne Folgen für das Protokoll; die erste Folge oben gilt dann trotzdem.

## Router und Sicherheits-Header

Die Router der Anwendung (PWA, API, öffentliche Schnittstelle und Health) in
[compose.yml](../../deploy/infomaniak/compose.yml) nutzen `archiv-sts`,
definiert beim Dienst `api`; der Router `archiv-auth`
nutzt `archiv-auth-sts`, definiert beim Dienst `kc`. Der Anmeldedienst darf
keine Middleware des API-Dienstes verwenden. Damit hängt seine Route nicht
von der Gesundheit der API ab und umgekehrt; die Zusammenhänge des Ausfalls
vom 26.11.2026 stehen im nächsten Abschnitt.

Beide HSTS-Middlewares verwenden `max-age=31536000` (ein Jahr);
`includeSubDomains` und `preload` sind ausgeschaltet.
HSTS wird am Reverse Proxy gesetzt, nicht durch die Anwendung.

Die Anwendung setzt unabhängig davon in
[`SicherheitsHeaderRoute.java`](../../backend/src/main/java/ch/urinet/archiv/gemeinsam/adapter/in/rest/SicherheitsHeaderRoute.java)
`Content-Security-Policy: frame-ancestors 'none'` und `X-Frame-Options: DENY` auf ihren Antworten sowie
`X-Content-Type-Options: nosniff`. Für `/api` und `/api/*` kommt
`Cross-Origin-Resource-Policy: same-origin` dazu. Die [lokale ZAP-Baseline](./zap-baseline-lokal.md)
prüft nur einen isolierten Teststack; die [Staging-Anleitung](./zap-baseline-staging.md)
gilt nur für ein ausdrücklich freigegebenes Ziel.

## Lehre aus dem Ausfall vom 26.11.2026

Der Router `archiv-auth` des Dienstes `kc` verwies auf eine Middleware des
Dienstes `api`. Traefik führt Router nur für gesunde Container; die API wartete
beim Start auf Keycloak über `archiv-auth`. Dadurch entstand ein Deadlock und
beide Routen antworteten mit 404. Router und ihre Middlewares werden daher am
selben Dienst definiert, damit die Route nicht von der Gesundheit eines
anderen Dienstes abhängt. Die statische Compose-Prüfung deckt diese Zuordnung ab.

## Rückfall vor der Härtung des Mandantenregisters (Changeset `047`)
Der Rollback lässt den Check-Constraint `mandant_schema_name_ck` stehen. Er ist mit älteren Images verträglich, weil
auch sie den Schemanamen immer aus dem Mandant-Code bilden. Ein älteres Image vergibt beim Start die früheren Rechte
der App-Rolle auf `public.mandant` wieder (alle Spalten); das nächste Deploy ab Changeset `047` nimmt sie beim Start
wieder zurück. Kein Eingriff in der Datenbank nötig.
