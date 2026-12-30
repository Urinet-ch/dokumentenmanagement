# Leistungsmessung Stufe B (31.6)

Entscheid Fabian 11.12.2026: Die Messung bleibt geschuldet, darf aber nach dem Go erfolgen und
ist kein Wechsel- oder Go-Gate. Bei einer Messung nach dem Start ruht der Archiv-Stack; nur synthetische Daten im
getrennten Messprojekt verwenden. Verfehlte Ziele bleiben Fabian vorzulegen, ohne automatischen Stopp.

Vorbereitung für Fabian, **kein Betriebsnachweis**. Die Checkbox
31.6 bleibt offen. Grundlage: Spec 01, 3.2, 5.5, 14.3, 16.16, 16.26 und 16.30,
ADR-020 sowie die weiterhin gültigen Messbedingungen von Aufgabe 5.11.
Nur synthetische Daten; keine VPS-Adressen, Schlüssel oder Rohberichte ins Repo.

**Zulässiger Foto-Messweg:** Die Vorlage verwendet die echten OCR- und
Ablageadapter, `ARCHIV_KI_STUB=false` und die unabgeschwächte Startschutzprüfung.
Im Seed bleibt die KI global nicht freigegeben; auch die synthetischen Arten
haben keinen KI-Vorschlag. Das ist keine KI-Freigabe und erfordert keinen
KI-Aufruf. Ohne freigegebene KI, lokalen Vorschlag oder reservierten KI-Probelauf
speichert `VERARBEITEN` PDF/A, OCR-Text und Vorschau und setzt das Dokument
direkt auf `EINGANGSKORB`, ohne einen `KI_VORSCHLAG`-Auftrag einzureihen
(`VerarbeitungSpeichern`, Req 5.5). Ein separater KI-Probelauf kann auch ohne
globale Freigabe einen Folgeauftrag auslösen; die Exportprüfung schliesst ihn aus.
Die Produktivcodeänderung korrigiert den URI-Filter des Mess-Histogramms: Der
Micrometer-URI-Tag ist relativ zu `quarkus.rest.path=/api/v1` und lautet
`/dokumente`; das fachliche Produktivverhalten bleibt unverändert.

Die Fotoauswertung misst ausschliesslich den serverseitigen Auftrag
`VERARBEITEN` vom Start bis zum Abschluss. Ein Export ist nur gültig, wenn
genau ein erfolgreicher Erstversuch vorliegt, die KI-Freigabe im Mandanten
weiterhin aus ist, kein `KI_VORSCHLAG`-Auftrag für das Foto existiert und das
Dokument mit `pdfa_fehlt=false`, Seitenzahl und nichtleerem OCR-Text im
`EINGANGSKORB` liegt. Das Fotowerkzeug prüft nach dem Zeitstopp zusätzlich den
Medientyp, die PNG-Signatur und den Endmarker der Vorschau der ersten Seite;
es dekodiert sie dabei nicht. KI-Schritte sind ausdrücklich
**«nicht gemessen»**; sie werden weder durch einen Dev-Stub ersetzt noch
abgezogen. Ein KI-Lauf oder Bildweg mit freigegebener KI ist ein separater,
hier nicht enthaltener Nachweis.
Für eine spätere separate KI-Messung müssen in
`seed/last/konfiguration.json` die passenden `kiVorschlag`-Werte aktiviert und
im Mandanten `last` die KI-Freigabe eingeschaltet werden; beides gehört nicht zu
diesem Foto-Messweg.

## Befehlsfolge für Fabian

Start-, Stopp- und Migrationsschritte für das Messprojekt gelten ausschliesslich
für dieses isolierte Projekt. Der Archiv-Stack ruht während der Messung;
sein Anhalten und Wiederanlauf erfolgen separat über den freigegebenen
Betriebsweg. Bei unklarer Projektzuordnung Messung abbrechen.

Die folgenden Platzhalter vor der Ausführung ausserhalb des Repos ersetzen.
Shell-Befehle laufen nur im jeweils freigegebenen Betriebsweg bzw. im internen
Lastclient; sie sind **keine** Aufforderung zu einem manuellen Deploy auf der VPS.
Das Messprojekt-Ziel ist noch nicht freigegeben. Der Workflow-Diff sperrt das
Messziel ausdrücklich vor dem Zugriff auf Geheimnisse. Die Sperre darf erst
entfernt werden, wenn getrennte `LAST_*`-Secrets und ein getesteter Betriebsweg
mit gegenseitigem Ausschluss und sicherem Stopp umgesetzt sind. Bis alle Schritte in
«Messprojekt-Ziel im Deploy-Betriebsweg freigeben» abgeschlossen und der
Messprojekt-Deploy erfolgreich geprüft sind, bei Schritt 2 stoppen. Für jede
Datei einen neuen geschützten Pfad verwenden.

1. Ausgangszustand und Budget prüfen, bevor irgendein Messdienst gestartet wird.
   Archiv-Stack und alle eigenen Hilfsprozesse einrechnen, Health der anderen
   Apps und `MemTotal` festhalten. Den einmaligen Migrationsdienst in Compose und dessen Speicherlimit prüfen; er
   erhält 1024 MiB / 0.2 CPU und läuft nicht gleichzeitig mit der API. Das Budget umfasst alle aktiven Dienste
   einschliesslich `sftp` und Werkzeug-Dienst; der Deckel beträgt 3040 MiB / 1.7 CPU:

   ```sh
   docker compose -p archiv-last -f '<mess-compose>' config --quiet
   docker compose -p archiv-last -f '<mess-compose>' config --format json \
     | python3 .github/scripts/pruefe-speicherbudget.py 3040 1.7
   ```

   Die Compose-Konfiguration muss alle aktiven Dienste einschliesslich
   `werkzeuge` und `sftp` enthalten. Fehlt ein Dienst, ist die Messung kein
   Nachweis des Budgets. Unbekannte Limits, fehlende Reserve, konkurrierende
   Archivlast oder kranke andere Apps: nicht starten. Eine Prüfung der
   Compose-Summe ersetzt weder die Messung der tatsächlichen Hostreserve noch
   die Health-Prüfung.
2. Im Wartungsfenster **alle** Dienste des bisherigen Archivprojekts über den
   freigegebenen Betriebsweg anhalten, bevor der Migrationsdienst startet.
   Während des Messfensters dürfen weder Produktions-Deploy noch Sicherung oder
   Restore-Probe starten. Mess-Bundle und Secrets gemäss
   «Isoliertes Messprojekt» bereitstellen, Freigabe des Messprojekt-Ziels
   nachweisen und darüber DB, Keycloak und Speicher starten. Danach den
   kurzlebigen Migrationsdienst mit demselben
   Artefakt ausführen und dessen erfolgreichen Abschluss abwarten; er benötigt
   `archiv_db_owner` und `archiv_db_app`. Erst danach API und Worker starten;
   beide erhalten nur `archiv_db_app` und müssen ihre vollständige
   Changeset-Prüfung vor Readiness bestehen. `archiv mandant anlegen` und
   `archiv mandant abbauen` ebenfalls im kurzlebigen Prozess mit
   Eigentümerzugang ausführen. Im laufenden API-Container prüfen,
   dass `/run/secrets/archiv_db_owner` nicht existiert; den gespeicherten
   Changeset-Stand mit dem Laufzeit-Changelog des Images abgleichen. Das Kommando
   `archiv mandant anlegen last` läuft ebenfalls als kurzlebiger Prozess mit
   Eigentümerzugang, nie als zweite JVM im API-Container.
   Nur den leeren Messmandanten und den zugehörigen separaten
   Bucket akzeptieren; sonst abbrechen. Synthetische Rollen und Token-Dateien
   bereitstellen. Details und Einschränkungen stehen im nächsten Abschnitt.
3. Vor dem ersten Suchblock den Bestand einmal erzeugen und prüfen; vor weiteren
   Suchblöcken nur die Prüfung erneut ausführen:

   ```sh
   umask 077
   python3 tools/last/bestand.py '<neuer-bestand.sql>' --mitarbeiter-sub '<synthetischer-sub>'
   docker compose -p archiv-last -f '<mess-compose>' exec -T db \
     psql -U postgres -d archiv -q < '<neuer-bestand.sql>'
   python3 tools/last/bestand.py '<neue-pruefung.sql>' --nur-pruefung
   docker compose -p archiv-last -f '<mess-compose>' exec -T db \
     psql -U postgres -d archiv -q < '<neue-pruefung.sql>'
   ```

   Das optionale `--probelauf` ist ausschliesslich für lokale Funktionsproben
   und darf für den Betriebsnachweis nicht verwendet werden.
4. Je Rolle ohne und mit unabhängig beobachtetem OCR-Lauf: Token-Dateipfad
   setzen, 20 Aufwärmsuchen ausführen, Histogramme unmittelbar vor und nach
   **jedem** Block sichern und die Fensterdauer messen:

   ```sh
   export ARCHIV_TOKEN_DATEI='<token-datei-der-rolle>'
   python3 tools/last/suche.py --url '<interne-api-url>' --modus volltext \
     --anzahl 20 --parallel 4 --json
   docker compose -p archiv-last -f '<mess-compose>' exec -T api bash -c 'exec 3<>/dev/tcp/127.0.0.1/9000; printf "GET /q/metrics HTTP/1.0\r\nHost: localhost\r\n\r\n" >&3; read -r status <&3; [[ $status == *" 200 "* ]] || exit 1; while IFS= read -r zeile <&3 && [[ $zeile != $'\''\r'\'' ]]; do :; done; cat <&3' > '<neues-vorher.prom>'
   python3 tools/last/suche.py --url '<interne-api-url>' --modus volltext \
     --anzahl 500 --parallel 4 --ohne-bestandsabfrage --json
   docker compose -p archiv-last -f '<mess-compose>' exec -T api bash -c 'exec 3<>/dev/tcp/127.0.0.1/9000; printf "GET /q/metrics HTTP/1.0\r\nHost: localhost\r\n\r\n" >&3; read -r status <&3; [[ $status == *" 200 "* ]] || exit 1; while IFS= read -r zeile <&3 && [[ $zeile != $'\''\r'\'' ]]; do :; done; cat <&3' > '<neues-nachher.prom>'
   python3 tools/last/serverauswertung.py suche '<neues-vorher.prom>' \
     '<neues-nachher.prom>' --fenster-s '<gemessene-sekunden>'
   ```

   Vorher und nachher keine fremden Suchanfragen; der erste Aufruf enthält
   zusätzlich eine Bestandsabfrage, der zweite ausdrücklich nicht. Alle sechs
   Kombinationen und Dateinamen-Treffer dokumentieren.
5. Upload-Blöcke und Fotoläufe nach «Servermessung» bzw. «Fotos» ausführen.
   Für jeden Block neue Histogramm- bzw. CSV-Dateien verwenden, Auftragsfehler
   prüfen und die Auftragszeitstempel exportieren und auswerten. Bildweg und
   Hybridsuche benötigen die dort genannten gesonderten Vorkehrungen; der
   KI-Stub belegt sie nicht.
6. Laufend Budget, OOM und Health der anderen Apps überwachen. Bei einem
   Abbruchkriterium nach unten **sofort** die Messlast über den freigegebenen
   Betriebsweg stoppen, das Archiv angehalten lassen und Fabian informieren. Ein
   verfehltes Ziel allein wird als Entscheid vorgelegt, nicht automatisch
   durch Aufrüstung oder Neustart behandelt.
7. Bericht mit der folgenden Vorlage ausfüllen. Danach ausschliesslich das
   Messprojekt im freigegebenen Betriebsweg stoppen und seine Container,
   Volumes und Netze nach geprüfter Zuordnung einzeln entfernen; kein Prune.
   Den Mess-Bucket frühestens einen Tag nach dem letzten Upload ohne Bypass
   leeren und entfernen. Mess-Secrets verwerfen, den normalen Archiv-Stack im
   Betriebsweg wieder starten und Health prüfen. Rückbau dokumentieren.

| Nachweis | Ziel | Gemessen | Entscheid nötig? |
| --- | --- | --- | --- |
| Upload klein und gross, Req 3.2 | alle innerhalb 2 s serverseitig | `<Wert je Block>` | `<ja/nein>` |
| Foto JPEG, HEIC und mit Scan, Req 5.5 | p95 höchstens 30 s ohne KI-Wartezeit | `<Wert je Block>` | `<ja/nein>` |
| Volltext je Rolle und OCR-Zustand, Req 14.3 | p95 höchstens 1 s serverseitig | `<Wert je Block>` | `<ja/nein>` |
| Hybridsuche je Rolle und OCR-Zustand, Spec 02, 2.6 | p95 höchstens 2 s serverseitig | `<Wert je Block>` | `<ja/nein>` |
| Bildweg, Budget, Health und Rückbau | Bedingungen und Beobachtungen vollständig | `<Ergebnis>` | `<ja/nein>` |

## Messprojekt-Ziel im Deploy-Betriebsweg freigeben

Diese Vorbereitung ändert weder den Produktions-Workflow noch das Infra-Repo.
`docs/betrieb/messprojekt-workflow.diff` ist ein **nicht angewendeter Vorschlag**
für den aktuellen Workflow und **nicht einsatzbereit**. Er muss im separaten
Workflow-PR vervollständigt werden. Das Messziel ist im Vorschlag absichtlich
gesperrt; getrennte `LAST_*`-Zugänge sind noch einzubinden. Auch
Stopp und gegenseitiger Ausschluss sind im bestehenden Forced Command nicht
implementiert. Der Diff darf weder als fertiger Deploy noch durch Entfernen der
Sperre verwendet werden. Das Messziel darf erst verwendet werden, nachdem
Fabian die folgenden Schritte abgeschlossen, geprüft und freigegeben hat. Keine
Adresse, kein Passwort, kein Schlüssel und kein Messbericht gehört ins Repo.

1. Workflow-Diff prüfen und separat umsetzen:
   - Den Diff auf den aktuellen Stand von `.github/workflows/infomaniak-deploy.yml`
     anwenden und die Änderungen als eigenen PR reviewen. Er ergänzt ein
     manuelles Ziel `messprojekt`; Produktions-Deploys müssen weiterhin
     ausschliesslich `deploy/infomaniak/compose.yml` und `archiv` verwenden.
     Release-Tags lösen keinen Deploy aus.
   - In GitHub Actions die bestehende Umgebung `produktion` beibehalten und
     `messprojekt` einrichten. `messprojekt` verlangt einen manuellen Reviewer; `produktion`
     erhält keine neue Freigabesperre, damit bestehende Deploys unverändert
     bleiben. Produktions-Secrets bleiben unverändert an ihrem bisherigen
     Ort; sie dürfen für das Messprojekt weder verschoben noch gelöscht werden.
     Das Messprojekt verwendet ausschliesslich eigene, getrennte Wegwerf-Secrets
     unter eigenen Namen. `INFOMANIAK_HOST` bleibt als gemeinsame Repo-Variable
     verfügbar, da der Job sie bereits vor dem Laden der Umgebung zur
     Branch-/Zielprüfung benötigt.
   - In `messprojekt` ausschliesslich eigene Messzugänge unter den Namen
     `LAST_INFOMANIAK_SSH_KEY`, `LAST_ARCHIV_DB_POSTGRES`, `LAST_ARCHIV_DB_OWNER`,
     `LAST_ARCHIV_DB_APP`, `LAST_KEYCLOAK_DB`, `LAST_KEYCLOAK_ADMIN`,
     `LAST_S3_APP_ZUGANG_ID`, `LAST_S3_APP_ZUGANG_GEHEIMNIS`,
     `LAST_ARCHIV_MANIFEST_KEY`, `LAST_ARCHIV_DATA_KEY`, `LAST_NAMENSSPERRE_SALZ`,
     `LAST_ARCHIV_API_TOKEN_PEPPER`, `LAST_KEYCLOAK_VERWALTUNG_SECRET`,
     `LAST_ARCHIV_SFTP_HOSTKEY` und `LAST_ARCHIV_SFTP_SCHLUESSEL` befüllen.
     Die Datei `archiv_data_key_vorher` ist für die Migration ebenfalls bereitzustellen; sie darf leer sein.
     Der Pepper muss den Anforderungen der Startprüfung entsprechen. Ein neues Schlüsselpaar nur
     für `archiv-last` erzeugen, den öffentlichen Teil als
     `deploy-keys/archiv-last.pub` im Infra-Repo einrichten und `einrichten.sh`
     ausführen; den privaten Teil nur als `LAST_INFOMANIAK_SSH_KEY` im
     Messprojekt hinterlegen. Ein Schlüssel ist an genau eine App gebunden.
     `LAST_KEYCLOAK_SMTP_PASSWORT` darf leer sein. Nicht benötigte Secrets
     (KI, Google-Anmeldung und Benachrichtigungen) in `messprojekt`
     leer lassen. Die S3-Zugangsdaten dürfen ausschliesslich den Mess-Bucket
     erreichen. Keine Produktions-Secrets für Messdaten wiederverwenden.
   - Die Umgebungsvariablen `INFOMANIAK_KNOWN_HOSTS` und
     `INFOMANIAK_ANDERE_APPS_HEALTH` gehören in beide Umgebungen;
     `LAST_S3_ENDPOINT` und `LAST_S3_REGION` nur in `messprojekt`. Keine
     echten Werte dieser Variablen ins Repo schreiben.
   - Beide Ziele teilen dieselbe Concurrency-Gruppe. Eine wartende
     Reviewer-Freigabe für das Messziel blockiert dadurch auch Deploys des
     Archivs; sie ersetzt keine serverseitige Sperre während des Messfensters.
     Vor der Freigabe den Ablauf für dringende Produktions-Deploys festlegen.
   - Das Mess-Compose enthält SFTP und den separaten Migrationsdienst. Seine
     gleichzeitige Spitze beträgt 3040 MiB / 1.7 CPU; Migration und API dürfen
     nicht gleichzeitig laufen. Die tatsächliche Konfiguration vor Freigabe prüfen.
   - Der Workflow muss das Werkzeug- und das SFTP-Image bauen, ins Mess-Bundle aufnehmen und
     wie die übrigen Images über die `LAST_*_IMAGE`-Variablen der Vorlage
     bereitstellen. Der Vorschlag ist dafür noch anzupassen. Die unveränderte
     Compose-Policy und der Forced Command müssen Image, `pids_limit` und
     das separate OCR-Volume akzeptieren; vor Freigabe mit dem aktuellen
     Infra-Stand prüfen.
   - Der Workflow muss die Mess-Secrets als Dateien unter `bundle/secrets/`
     bereitstellen. Zugangsdaten dürfen nicht in Compose-
     Umgebungswerten landen. Die Bundle-Erzeugung muss die benötigten SCRAM-
     Verifier für die drei Datenbankrollen wie beim bestehenden Deploy
     erstellen.
   - Der Workflow muss den separaten Migrationsdienst vor der API ausführen
     und dessen Erfolg abwarten. Die API erhält keinen Eigentümerzugang.
     Der Vorschlag setzt das noch nicht um und bleibt deshalb gesperrt.
   - Die Ausführung muss von `main` kommen, CI für genau diesen Commit
     nachweisen, vor dem Deploy den Zustand der anderen Apps prüfen und den
     freigegebenen SSH-Forced-Command benutzen. Für `messprojekt` gelten
     `archiv-last`, `deploy/last/compose.yml` und das Messbudget. Öffentliche
     Routen- und Host-Health-Prüfungen des Produktionsziels dürfen dafür nicht
     ausgeführt werden. Deploy, Status, Health, Speicherprüfung, Rollback und
     Aufräumen dürfen ausschliesslich das Messprojekt adressieren; bei einer
     fehlgeschlagenen Messprojekt-Prüfung darf kein Produktions-Rollback laufen.
   - Vor dem Merge den Diff gegen den dann aktuellen Workflow mit
     `git apply --check` prüfen. Danach den Workflow-PR mit CI und Review
     freigeben lassen; das Messziel erst nach erfolgreichem Deploy-Lauf als
     freigegeben betrachten.
2. Änderungen im Infra-Repo der VPS durch Fabian:
   - Die generische Compose-Policy nicht lockern: Die Vorlage muss sie mit
     eigenen Image-Tags, Secret-Dateien, Volumes und Netzen erfüllen; dies nach
     der Ergänzung des Messprojekts erneut prüfen. Den Forced Command
     nur um die für den sicheren Messbetrieb nötigen, eng begrenzten Funktionen
     ergänzen und testen. Keine generische Shell und keinen Zugriff des
     Messschlüssels auf das Produktionsprojekt erlauben.
   - Sicherstellen, dass `archiv-last` beim Deploy genau als Compose-
     Projektnamen verwendet wird. Die von `deploy/last/compose.yml`
     verwendeten Secret-Dateipfade (`LAST_SECRETS`) müssen auf die bereitgestellten
     Mess-Secret-Dateien zeigen. Der Server darf keine App-Secrets aus
     Umgebungsvariablen oder einem anderen Projekt übernehmen.
   - Die bestehende VPS-Netz- und Härtungspolitik unverändert einhalten:
     keine veröffentlichten Ports oder Traefik-Routen, kein geteiltes
     App-Netz, keine produktiven Volumes, keine Verbindung des Lastclients
     zu anderen Apps und keine Docker-Socket-Freigabe. Die API benötigt nur
     den vorgesehenen Ausgang zum Object Storage. Compose-Policy und
     Allowlist dürfen nur das separate Messprojekt freigeben.
   - Vor der Freigabe müssen insbesondere ein gemeinsam gesperrter, serverseitig
     erzwungener Ausschluss beider Projekte, ein Stopp bei Deploy-Fehler und OOM,
     ein sicherer Wiederanlauf sowie die notwendigen Messkommandos implementiert
     und getestet sein. Der bestehende Forced Command bietet dies nicht. Bis
     dahin **kein** Messprojekt starten und die Workflow-Sperre nicht entfernen.
     Der bestehende Deploy-Befehl enthält zudem `docker image prune`; für diesen
     Auftrag darf kein Prune ausgeführt werden. Auch das muss vor einem
     Mess-Deploy im überprüften Betriebsweg ausgeschlossen sein.
   - Den Deploy-/Status-/Rollback-Weg zunächst mit synthetischen Testdaten
     und einem kontrollierten Fehlversuch gegen ein leeres Messprojekt prüfen.
     Nachweisen, dass ein fehlgeschlagener Messprojekt-Deploy weder die
     Produktions-Container noch deren Volumes oder Konfiguration verändert.
     Die Prüfung und der Infra-Änderungs-PR bleiben bei Fabian.
3. Vor dem ersten Messlauf: beide PRs müssen gemergt und die CI grün sein; die
   Umgebung muss geschützt sein; der Forced Command muss `archiv-last`
   separat adressieren; die anderen Apps müssen gesund sein; das Budget muss
   gegen die tatsächlich freigegebene Compose-Datei geprüft sein. Dann den
   Workflow von `main` manuell mit Ziel `messprojekt` starten und die
   Freigabeanforderung bestätigen. Prüfen, dass der Lauf ausschliesslich
   `archiv-last` meldet, und bei jeder Abweichung abbrechen. Erst danach mit
   der Befehlsfolge oben fortfahren.

## Isoliertes Messprojekt

`deploy/last/compose.yml` definiert `archiv-last` ohne veröffentlichte Ports,
ohne Traefik und ohne externe oder produktive Volumes. `db` und `kc` bleiben
im projektspezifischen internen Netz, `api` und `migration` besitzen einen eigenen Ausgang
zu Infomaniak. API und Worker teilen einen Container, Parallelität 1.
Die API benötigt den getrennten Werkzeug-Dienst für OCR; beide teilen nur das
OCR-Arbeitsvolume und ein internes Netz. Limits nach Req 16.30:
API 1024 MiB/0.2 CPU, Keycloak 640 MiB/0.6 CPU,
DB 256 MiB/0.3 CPU, `werkzeuge` 1024 MiB/0.5 CPU und `sftp` 96 MiB/0.1 CPU;
zusammen höchstens 3040 MiB/1.7 CPU (Entscheid Fabian 12.12.2026). Die Migration
erhält separat 1024 MiB/0.2 CPU und läuft nacheinander statt gleichzeitig mit
der API. Es gibt kein Zusatzbudget für Hilfscontainer.

Mandant `last` wird aus `seed/last/konfiguration.json` provisioniert, Bucket
`urinet-archiv-a-last` aus `LAST_BUCKET_PRAEFIX=urinet-archiv-a-` plus Mandant
`last`. Die Anwendung konfiguriert den Präfix, nicht den vollständigen Namen;
für diese Messung diesen Wert behalten. `archiv.stufe=A`, Sperren höchstens einen Tag,
Manifest-Modus COMPLIANCE. Die Vorlage verwendet echte OCR- und S3-Adapter,
setzt `ARCHIV_KI_STUB=false` und startet ein gepacktes Artefakt ohne die
Startschutzprüfung zu umgehen oder abzuschwächen.

Vorbereitung durch Fabian im freigegebenen Betriebsweg:

1. Freigegebenen Commit und Images mit Digest festhalten. Alle Archiv-Dienste
   des bisherigen Projekts im Wartungsfenster anhalten; keine parallele
   Sicherung, Restore-Probe oder andere Last. Ausgangsspeicher und Health der
   anderen Apps prüfen. Projekte, Volumes und Bucket dürfen noch nicht bestehen.
2. Im geschützten Mess-Bundle ausserhalb des Repos Variablen setzen:
   `LAST_S3_ENDPOINT`, `LAST_S3_REGION`, `LAST_BUCKET_PRAEFIX`,
   `LAST_SECRETS` und die fünf `LAST_*_IMAGE`-Variablen mit freigegebenen
   Image-Digests.
   Secrets nur als einzelne Dateien, niemals Werte in Umgebungsvariablen.
   Eigene Mess-Zugänge, Datenbankpasswörter und SCRAM-Verifier; S3-Zugang nur
   zum Mess-Bucket. Optionale Mail-Secrets bleiben leer.
3. Bundle mit `docker compose -f deploy/last/compose.yml config --quiet`
   prüfen. Der Start auf der VPS erfolgt **nur über den Deploy-Workflow mit
   eigenem Projektziel**, nicht mit einem manuellen `compose up`.
   Der bestehende Archiv-Workflow hat noch kein Messprojekt-Ziel; dessen
   Freigabe/Einbindung ist ein Schritt für Fabian im Infra-/Pipeline-Betriebsweg,
   nicht durch diese Vorlage erledigt. Keine Produktionsroute auf das Projekt legen.
4. Der separate Migrationsdienst migriert `public` und bestehende aktive
   Mandantenschemas vor dem Start der API. `archiv mandant anlegen last`
   benötigt ein kurzlebiges Kommando mit Eigentümerzugang; keine zweite JVM im
   laufenden API-Container starten.
   Bucket und aktive Mandanten unabhängig prüfen: ausschliesslich `last` und
   `urinet-archiv-a-last`. Das Init des leeren DB-Volumes legt nur Messdatenbanken an.
5. Im eigenen Keycloak ausschliesslich synthetische Benutzer anlegen:
   `last-inhaber`, `last-mitarbeiter`, `last-treuhaender`; Token-Claim `mandant=last`,
   jeweils die entsprechende Rolle. Beim Generator den tatsächlichen Subject-
   Claim des synthetischen Mitarbeiters mit `--mitarbeiter-sub` einsetzen.
   Tokens als Dateien mit Rechten 600.
   Issuer ist `http://last-kc:8080/realms/urinet-archiv`, nicht der produktive Issuer.
6. Lastclient im internen Netz des Messprojekts mit Adresse `http://api:8080`
   ausführen, niemals im Netz einer anderen App. Das Konto und der Issuer müssen
   zusammenpassen. Hilfsprozesse in das Hostbudget einrechnen; keinen Docker-Socket
   in einen unkontrollierten Container einhängen.

Die Vorlage benutzt die vorhandenen gehärteten DB-/Keycloak-Images. Der Keycloak-
Wrapper benötigt `ARCHIV_BASIS_URL`; `https://archiv-last.invalid` ist absichtlich
nicht erreichbar, keine neue öffentliche Route. Eine Browseranmeldung ist damit
nicht vorbereitet; die Mess-Tokens stellt Fabian über den internen Testclient aus.

## 50'000 synthetische Suchdokumente

Vor Uploads und Fotos bei leerer Auftragsschlange und leerem Dokumentbestand:

```sh
umask 077
python3 tools/last/bestand.py /ausserhalb/bestand.sql --mitarbeiter-sub <synthetischer-subject>
# Nur im eindeutig identifizierten Mess-DB-Container:
docker compose -p archiv-last -f /messbundle/compose.yml exec -T db \
  psql -U postgres -d archiv -q < /ausserhalb/bestand.sql
python3 tools/last/bestand.py /ausserhalb/pruefung.sql --nur-pruefung
docker compose -p archiv-last -f /messbundle/compose.yml exec -T db \
  psql -U postgres -d archiv -q < /ausserhalb/pruefung.sql
```

Keine Betriebswerte in diese Beispielpfade einsetzen und committen. SQL bricht ab,
wenn nicht ausschliesslich der Messmandant registriert ist oder Bestand/Aufträge
bereits vorhanden sind. Es verändert keine Migration. Es erzeugt deterministische
IDs, Texte, Dateinamen, Datums- und Finanzfelder und führt `VACUUM ANALYZE` aus.
Prüfung: 50'000 Dokumente, 2500 mit 20'025 Zeichen, übrige mit 525 Zeichen,
Mittel genau 1500 Zeichen; 16'666 Finanzdatensätze (ein Drittel abgerundet).
Dateinamen enthalten «Scan», «Kassenzettel», «Fotobeleg», «Ablage» und
«Einzahlung», die nicht im Volltext stehen. Die drei Vertraulichkeitsstufen
sind verteilt; Mitarbeiter sieht NORMAL und seine eigenen PERSONAL-Dokumente.

Das ist eine **Suchfixture**, kein archivierter Dateibestand: Keine Dateien,
Manifeste oder Sperren werden für diese SQL-Dokumente vorgetäuscht. Nur Suche
darauf ausführen, keinen Prüflauf oder Export als Integritätsnachweis.
Für Foto/Upload anschliessend echte synthetische Dateien über die API senden.
**Reihenfolge:** erst die Suchblöcke auf der frischen Fixture, dann Upload- und
Fotoblöcke. Für eine erneute Suchmessung ein leeres Messprojekt neu provisionieren,
statt hunderte zusätzliche Upload-Dokumente als 50'000er-Bestand auszugeben.
Vor Suchmessungen dieselbe Prüfung erneut ausführen, bevor weitere Dateien
hinzugefügt werden; danach zusätzliche OCR-Dokumente separat dokumentieren.

## Servermessung: HTTP und Durchsatz

Die vorhandenen Micrometer-HTTP-Timer liefern Serverzeit, aber ohne feste
Ziel-Buckets keinen belastbaren p95-Nachweis aus zwei Stichproben.
`ARCHIV_LAST_HISTOGRAMME=true` aktiviert deshalb ausschliesslich für den
vorhandenen Timer `http.server.requests` mit URI-Tag `/dokumente` feste
Grenzen von 1 und 2 Sekunden. Keine neuen Labels oder Dokumentinhalte.
Standard ausserhalb des Messprojekts bleibt aus.
Das URI-Tag ist relativ zu `quarkus.rest.path=/api/v1`, nicht die vollständige
HTTP-Adresse. Vor dem Messblock prüfen, ob der Timer mit den Grenzen erscheint.

Nach dem Aufwärmen und unmittelbar nach jedem einzelnen Lastblock Kennzahlen wie oben
im API-Container speichern (neue Dateien, Rechte 600).
Zwischen den beiden Abrufen keine fremden Uploads oder Suchen. Methoden und
HTTP-Status trennt die Auswertung. Der Timer kann auch Empfang/Framework-Anteile
enthalten: Eine erfolgreiche Grenzprüfung ist konservativ; ein verfehlter Wert
ist kein Beweis, dass allein die Fachlogik zu langsam ist.

```sh
# Jeweils 20 Aufwärm-Uploads, Worker läuft mit:
python3 tools/last/upload.py --url http://api:8080 --anzahl 20 --parallel 4 \
  --groesse 200000 --json
# Jetzt vorher.prom intern speichern; Messblock ohne weiteres Aufwärmen:
python3 tools/last/upload.py --url http://api:8080 --anzahl 200 --parallel 4 \
  --groesse 200000 --json
# Jetzt nachher.prom speichern, tatsächlich beobachtete Fensterdauer einsetzen:
python3 tools/last/serverauswertung.py upload-klein /ausserhalb/vorher.prom \
  /ausserhalb/nachher.prom --fenster-s <gemessene-sekunden>
```

Zweiter Uploadblock: 20 Aufwärm-Uploads, dann 50 PDFs zu ungefähr 10'000'000 Bytes
mit zwei parallelen Uploads; Auswertemodus `upload-gross`. Ziel Req 3.2:
alle angenommenen Uploads im 2-s-Bucket (die Spec nennt hier kein p95).
Auftragsfehler nach den Uploads ebenfalls prüfen; HTTP 202 allein ist keine
erfolgreiche Verarbeitung.

Suche je Rolle einzeln und einmal ohne, einmal mit tatsächlich laufendem
OCR-Auftrag: zunächst 20 Aufwärmsuchen, dann 500 Suchen mit vier parallelen
Anfragen:

```sh
python3 tools/last/suche.py --url http://api:8080 --modus volltext \
  --anzahl 20 --parallel 4 --json
# Histogramm vorher aufnehmen:
python3 tools/last/suche.py --url http://api:8080 --modus volltext \
  --anzahl 500 --parallel 4 --ohne-bestandsabfrage --json
# Histogramm nachher aufnehmen:
python3 tools/last/serverauswertung.py suche /ausserhalb/vorher.prom \
  /ausserhalb/nachher.prom --fenster-s <gemessene-sekunden>
```

Ziel Req 14.3: mindestens 475 der 500 Antworten im 1-s-Bucket.
`serverauswertung.py` berichtet p95 als **Bucket-Obergrenze**, nicht als exakten
Messwert; Durchsatz ist Anzahl geteilt durch die beobachtete Fensterdauer,
ohne erfundenen Grenzwert. Exit 0: Ziel erfüllt, 1: verfehlt, 2: ungültiger
Nachweis (Fehlerantwort, falsche Anzahl, fehlende Buckets, Zählerreset).
Clientwerte und deren Exit-Code sind nur Begleitinformationen.
Vor jedem Rollenblock `ARCHIV_TOKEN_DATEI` auf die zugehörige geschützte Token-Datei
setzen, etwa `export ARCHIV_TOKEN_DATEI=/ausserhalb/last-inhaber.token`, danach
entsprechend auf `last-mitarbeiter.token` und `last-treuhaender.token`.
Die Umgebungsvariable enthält nur den Pfad, niemals das Token.

## Fotos, HEIC, Scan und Bildweg

Bestehende Generator-Abhängigkeiten aus `tools/golden_synth/requirements.txt`
in isolierter Python-Umgebung installieren (einschliesslich `pillow_heif`).

```sh
python3 tools/last/bilder_stufe_b.py /ausserhalb/messbilder-neu
```

Erzeugt 12-MP-JPEG, HEIC derselben Aufnahme, 20-seitigen Bildscan und
dreiseitiges farbiges Bild-PDF. Kein Upload, kein Netzwerk. Neuer Ordner
ausserhalb des Repos, Rechte 700, Dateien 600; unvollständigen Ordner nicht verwenden.
HEIC ist verlustbehaftet, hat aber dieselben Masse und denselben Bildinhalt.

Je JPEG und HEIC sowie JPEG neben einem noch nicht hochgeladenen 20-seitigen
Scan 20 Aufwärmläufe und 50 Messläufe nacheinander:

```sh
python3 tools/last/verarbeitung_foto.py --basis-url http://api:8080 \
  --foto /ausserhalb/messbilder-neu/handyfoto-12mp.jpg --anzahl 50 --aufwaermen 20 \
  --csv /ausserhalb/jpeg-client.csv --ids /ausserhalb/jpeg-ids.json
# HEIC: gleicher Aufruf mit .heic und neuen Ausgabepfaden.
# Begleitlast: zusätzlich --begleit-pdf <neuer-20-seiten-scan>.
```

Vor jedem normalen Fotolauf Auftragsschlange leer. Bei Begleitlast muss der
Scan tatsächlich in `VERARBEITUNG` beobachtet werden; das Fotowerkzeug prüft
mindestens eine Überlappung, nicht dauerhafte Überlappung aller 50 Läufe.
Für Suchlast den Scanstatus vor und während des Lastblocks unabhängig
beobachten und Zeiten dokumentieren; fehlt beobachtete OCR, Block wiederholen
mit neuem Scan. Keine künstliche Verzögerung als Nachweis echter OCR.

Serverzeit aus vorhandenen DB-Zeitstempeln: Start und Ende des einzelnen
`VERARBEITEN`-Auftrags. Weil die KI im Messmandanten nicht freigegeben ist,
gibt es keinen KI-Folgeauftrag und keine KI-Netzwartezeit; die Dauer enthält
die vollständige Verarbeitung einschliesslich PDF/A, OCR, Vorschau und
Abschlussarbeiten. Der Export kennzeichnet Datensätze mit `pdfa_fehlt` ungleich
`false`, leerer Textextraktion, fehlender Seitenzahl, KI-Freigabe oder einem
KI-Folgeauftrag als Fehler; die Auswertung lehnt sie ab. Das Merkmal allein
prüft nicht, ob die PDF/A-Datei im Speicher lesbar ist. Kein Abzug aus `ki_verbrauch`.

```sh
# Die SQL-Prüfung bestätigt KI-Freigabe aus und genau einen VERARBEITEN-Auftrag.
python3 tools/last/auftrags_export.py /ausserhalb/jpeg-ids.json \
  /ausserhalb/jpeg-export.sql
docker compose -p archiv-last -f /messbundle/compose.yml exec -T db \
  psql -U postgres -d archiv -q < /ausserhalb/jpeg-export.sql > /ausserhalb/jpeg-server.csv
python3 tools/last/auftragsauswertung.py /ausserhalb/jpeg-server.csv
```

Nur die 50 Messfoto-IDs, keine Aufwärm- oder Scan-IDs. Export und Auswertung
verlangen ausschliesslich `VERARBEITEN` ohne Fehlversuch und Status
`EINGANGSKORB`. Ziel Req 5.5: p95 höchstens 30 Sekunden. Die SQL-Ausgabe
kennzeichnet KI als `NICHT_GEMESSEN` und bricht die Auswertung ab, falls die KI
freigegeben oder ein KI-Folgeauftrag vorhanden ist. Keine direkte Änderung
der KI-Freigabe in der Datenbank.
Für isolierte OCR-/Renderzeit liefern diese DB-Werte **keinen** separaten Messpunkt.

Für den Bildweg zusätzlich drei unterschiedliche synthetische Fotos als ein
Dokument erfassen und mit echtem KI-Bildweg bei Infomaniak verarbeiten lassen.
Ein als Original hochgeladenes dreiseitiges Bild-PDF genügt dafür nicht: Der
Bildweg richtet sich nach dem Medientyp des Originals, PDF zählt nicht als Bild.
Die Vorlage hat den KI-Stub bereits deaktiviert;
für diesen separaten Lauf sind die oben genannten KI-Vorschlagswerte und die
KI-Freigabe erforderlich. Den Mess-Token als Datei einhängen. Nicht in die Foto-
oder Suchmessung mischen.
Seitenbild ja/nein, Renderdauer und `archiv.ki.render-zeitgrenze` im Bericht
festhalten. **Offen:** automatisierte Erhebung der Renderdauer/des Bildweg-
Ergebnisses und Hybridsuche mit echten Embeddings/Reranker (Spec 02, 2.6);
die reine KI-Stub-Konfiguration belegt diese nicht.

## Abbruch, Bericht und Rückbau

Vor und während jeder Phase Limits, verfügbaren Hostspeicher, Speicherabbrüche
auf der VPS und Health anderer Apps unabhängig prüfen. Überschreitung von
3040 MiB / 1.7 CPU (Entscheid Fabian 12.12.2026), nicht manuell verursachter OOM oder kranke andere App:
Req 16.18, Messlast stoppen, Archiv angehalten lassen, Fabian informieren.
Wechsel erst nach seinem Entscheid über Budget/Plattform. Manuell verursachten
OOM mit Datum dokumentieren. Ungeklärte Health/Isolation: keine weitere Last.

**Verfehltes Leistungsziel allein:** Ergebnis Fabian als Entscheid vorlegen,
kein automatischer Stopp und keine Aufrüstung (16.17, 16.26).
Werkzeuge starten/stoppen keine Archiv-Dienste. Bericht: Commit, Zeitpunkt,
VPS-Grösse, gemessenes `MemTotal`, Dienste/Limits, Datenverteilung, Rollen,
KI-Modus, Warm-up, Messfenster, OCR-Überlappung, p95/Grenzbuckets, Durchsatz,
Fehler, Abbrüche und Bildweg. Rohdaten geschützt ausserhalb des Repos.

Nach Messende im freigegebenen Betriebsweg nur `archiv-last` stoppen und seine
Container entfernen. Aufräumen der eigenen Volumes `archiv_last_daten`,
`archiv_last_arbeit`, `archiv_last_ocr_arbeit`, `archiv_last_eingang` und
projektspezifischen Netze anhand vorher geprüfter
Zuordnung; keine Wildcards, kein Docker-Prune. Mess-Bucket frühestens einen
Tag nach letztem Upload von allen Versionen leeren und löschen, ohne
Bypass-Header und ohne Verkürzen der Sperren. Mess-Secrets und Tokens sicher
verwerfen. Rückbau im Messbericht bestätigen.

Tests ohne VPS:
`python3 -m unittest discover -s tools/last -p 'test_*.py'`.
Mit `LAST_TEST_DB_IMAGE=<lokal-vorhandenes-pgvector-pg17-image>` läuft zusätzlich
der SQL-Trockenlauf: eigene PostgreSQL-Instanz ohne Netz und veröffentlichte
Ports, 50'000er-Bestand samt Prüfung und Foto-Auftragsexport. Er entfernt nur
seinen Container und das eigens benannte Datenvolume; kein Image-Pull oder Prune.
Compose wird nur normalisiert, HEIC dekodiert und das dreiseitige PDF gerendert.
Lokale Generalprobe auf Mac 2 vom 03.12.2026 (PR #876): gepacktes Artefakt mit
unveränderter Startschutzprüfung, synthetischer Mandant `last` und ein Foto mit
echtem OCR-/Ablageadapter. PDF/A, OCR-Text und PNG-Vorschau wurden geprüft;
SQL bestätigte die nicht freigegebene KI, genau einen erfolgreichen
Erstversuch `VERARBEITEN` und keinen KI-Folgeauftrag. Der Einzellauf ist kein
Leistungsnachweis und ersetzt weder den vollständigen 50-Läufe-Block noch den
freigegebenen Deploy-Betriebsweg.

`docs/betrieb/ci-last-tests.diff` ist ein **nicht angewendeter** Vorschlag:
Der bestehende CI-Schritt startet nur `test_last.py`. Der Patch lässt zusätzlich
die neuen Python-Tests samt vorhandenen Generator-Abhängigkeiten in einer eigenen
Umgebung laufen; der optionale PostgreSQL-Trockenlauf bleibt lokal.
Workflow-Dateien werden durch diese Vorbereitung nicht geändert.
