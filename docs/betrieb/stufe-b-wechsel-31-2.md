# Vorbereitung des Wechsels zu Stufe B

Dieses Dokument beschreibt die historische Vorbereitung für Wechsel 31.7; der Stufe-B-Deploy ist am
16.12. erfolgt. `web-archiv` wird nicht durch Compose angelegt. Fabian prüft in 31.10, dass nur Traefik
und Archivdienste angeschlossen sind. Keine Anweisung hier darf die laufende Stufe B stoppen oder starten.
Das Netz ist im Infra-Repo angelegt (Urinet-ch/infomaniak-vps#7; Werte nur dort, README «Netze»). Das Secret der Umgebung `produktion`
`ARCHIV_VERTRAUENSWUERDIGE_PROXY_NETZE` erhält dessen CIDR-Bereich; Fabian vergleicht ihn vor Freigabe mit dem
tatsächlich angelegten Netz; ein leerer Wert verhindert die Compose-Interpolation. Die Netz-Policy erlaubt `web-archiv` nur für `archiv`, nie
zugleich mit `web`; Compose setzt bei `api` und `kc` das Label `traefik.docker.network: web-archiv`.
Die Übergabe der GitHub-Variable im Deploy-Workflow wurde durch #762 übernommen.

## Leerstart

Die Compose-Datei verwendet neue Volumes `archiv_daten_b`, `archiv_arbeit_b` und `archiv_ocr_arbeit_b`. Dadurch werden weder Archiv- noch
Keycloak-Datenbank oder flüchtige Arbeitsdateien der Stufe A übernommen. Fabian prüft vor dem Wechsel, dass diese
Namen nicht bereits belegt sind. Erst nach erfolgreichem Wechsel und Prüfung nach 31.7 entfernt Fabian die alten
Volumes `archiv_daten`, `archiv_arbeit` und `archiv_ocr_arbeit` nach Inventar und Zielabgleich gezielt; das ist endgültig. Der Scan-Eingang `archiv_eingang` wird
weiterverwendet. Der Stufe-A-Stopp vom 16.12. ist im geschützten Wechselprotokoll nachzuweisen; vor dem Entfernen
alter A-Volumes bestätigen, dass kein Container mehr daran hängt. Das Eingangs-Volume und bestehende produktive
Ressourcen bleiben unberührt. Bei unklarer Herkunft den Schritt offenlassen. Test-Buckets und Testschlüsselpaar
separat in 31.7 behandeln. `deploy/backup/taeglich.sh` verwendet die über `ARCHIV_COMPOSE_FILE` angegebene deployte
Compose-Datei und sichert Archiv- und Keycloak-Datenbank über `pg_dump` im laufenden Dienst `db`. Dieser Dienst
hängt gemäss Compose `archiv_daten_b` ein; ein Volume-Eintrag in `backup-apps` ist dafür nicht vorgesehen.
Beim Wechsel die Anbindung des Sicherungslaufs an die deployte Compose-Datei und die Sicherung beider Datenbanken
prüfen. Das Arbeits-Volume bleibt von der Sicherung ausgenommen. Schlüssel und Zugangsdaten bleiben bestehen.

## Abbruch und Rückfall

Bei fehlendem Nachweis den Wechsel offenlassen, keine echten Belege erfassen und den
Stand im Wechselprotokoll festhalten. Mit dem Infra-Stand aus
Urinet-ch/infomaniak-vps#55 stellt der automatische Rollback die gespeicherte
vorherige Compose-Konfiguration wieder her, sofern der Zielhost diesen Stand
installiert hat und ein vorheriger Konfigurationsstand vorhanden ist; die
installierte Version ist vor dem Rückweg zu bestätigen. Fehlt der gespeicherte
Stand, bleiben Compose-Datei und Konfiguration aktuell und nur die Image-Tags
werden zurückgesetzt. Datenbank, Schemaänderungen und Volumes werden in keinem
Fall zurückgesetzt ([Deploy und Rollback](deploy-rollback.md)).
Ein Rollback stellt daher die Stufe-A-Daten nicht wieder her. Fabian und Infra prüfen Deploy-Ergebnis,
Konfiguration, Netz, Volumes und Health; Korrekturen erfolgen über einen freigegebenen Deploy-Workflow.

Vor der Bereinigung kann Stufe A weiterhin nur mit Testdaten laufen; nach neuen Uploads beginnt die Wartefrist der
betroffenen Test-Buckets erneut. Nach dem Verwerfen der Test-Buckets in 31.7 sind deren Daten endgültig weg, auch
wenn die alten Datenbank-Volumes noch vorhanden sind; sie ergeben keinen vollständigen Stufe-A-Stand. Fabian
entscheidet über die Wiederholung des Wechsels oder eine neu eingerichtete, ausschliesslich synthetische Stufe A.
Nach Eingang echter Belege nicht auf Stufe A mit verkürzten Sperren zurückschalten und keine produktiven Daten
verwerfen; Eingänge geschlossen halten und nach [Wiederherstellung](../wiederherstellung.md) vorgehen. Die ausführliche
Reihenfolge steht in [Wechsel von Stufe A auf Stufe B](wechsel-stufe-b.md#abbruch-und-rückweg).

## Restore-Probe

Die spätere Restore-Probe 31.9 ist nicht Teil der abgeschlossenen Wechselvorbereitung. Dieses Dokument
ermächtigt nicht dazu, die laufende Stufe-B-API anzuhalten oder neu zu starten; 31.9 bleibt bis zu einem
separat freigegebenen Ablauf offen. Für die Probe gelten deren freigegebene Ziel- und Budgetvorgaben.

## SFTP-Eingang

TCP-EntryPoint und Policy-Ausnahme für den Traefik-TCP-Router wurden mit Urinet-ch/infomaniak-vps#9 übernommen
und ausgerollt. Die Cloud-Firewall-Freigabe für SFTP bleibt Sache von Fabian.
Der Zugang von aussen erfolgt nach Req 16.28 ausschliesslich über den Router mit
IP-Freigabe; ein direkt veröffentlichter Host-Port in Compose ist nicht zulässig.
