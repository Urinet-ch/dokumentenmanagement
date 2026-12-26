# Zugangsbeschränkung: Betriebsablauf

Diese Anleitung ergänzt die [Deploy-Konfiguration](deploy-environment.md), die
[Alarmübersicht](../alarme.md) und die [Notfallunterlagen](../notfall/notfallunterlagen.md).
Sie beschreibt den vorgesehenen Ablauf; sie belegt weder eine Einrichtung noch einen Deploy.
Notfallvariablen dürfen erst verwendet werden, wenn ihre Übergabe im freigegebenen Deploy-Weg
eingerichtet ist.

## Einführungs- und Rollout-Reihenfolge

1. Die Infrastrukturaufgaben 53.1 bis 53.4 müssen abgeschlossen sein. Insbesondere wird der
   Tailnet-Zugangsweg eingerichtet und geprüft, bevor der gemeinsame File-Provider erstmals
   aktiviert wird. Die erstmalige Einrichtung mit `einrichten.sh` folgt dem Infra-README.
2. Die Infrastruktur stellt die gemeinsame Middleware `geo-ch@file` und die Compose-Policy
   bereit. Die Infra-Policy und die App-Router werden unmittelbar aufeinander abgestimmt
   ausgerollt; dazwischen keine Archiv-Deploys oder Rückstellungen auf einen älteren Routerstand
   ausführen. Die AAAA-Prüfung aus Aufgabe 53.8 gehört zur Infra-Einrichtung.
3. Die App-Aufgaben 53.5 und 54.1 bis 54.3 werden mit ihren jeweiligen Prüfungen freigegeben.
   Die normale App-Compose-Datei verwendet `geo-ch@file`; die Standardvariante behält die
   Länder-Sperre. Der App-Schalter «nur Tailnet» wird erst dann als Schutzmassnahme betrachtet,
   wenn der Prüfbereich B17 ohne offenen Befund der Stufe «hoch» oder «kritisch» abgenommen ist.
4. Vor der Aktivierung von `ARCHIV_ANMELDUNG_NUR_TAILNET=ein` muss der interne Bezug der
   Anmeldedienst-Metadaten nach Aufgabe 53.4 bestätigt sein. Die Zugangseinstellung in der App
   und die Deploy-Variante für den Anmeldezugang sind voneinander getrennte Einstellungen.
5. Nach einem freigegebenen Rollout die vorgesehenen Erreichbarkeits-, Website- und
   Anmeldung-Prüfungen sowie den Liveness-Pfad prüfen. Die Länderliste wird nicht vom Server
   heruntergeladen. Mail-Eingang und SFTP bleiben ausserhalb dieser HTTP-Zugangsbeschränkung;
   ihre bestehenden Betriebsverfahren ändern sich dadurch nicht.

## Schalter in der Verwaltung

In der Verwaltung den Bereich «Zugang» öffnen und den angezeigten Zustand prüfen. Für jede
Änderung ist eine frische Passkey-Anmeldung erforderlich. Zum Einschalten muss die Änderung über
das Tailnet erfolgen; die App weist vor der Bestätigung darauf hin, dass alle Benutzer aller
Mandanten ausserhalb des Tailnets den Zugang zu Web-App und API verlieren. Im Dialog wählen und
bestätigen, ob die Webseiten-Schnittstelle ausgenommen bleibt. Die Ausnahme ist standardmässig
aktiv. Die Änderung wirkt ohne Deploy innerhalb der vorgesehenen Wirkfrist von fünf Sekunden.

Nach dem Umschalten den neuen Zustand und die Alarm-Mail `ZUGANG_GEAENDERT` prüfen. Wird die
Verwaltung wegen der Einstellung nicht mehr erreicht, den separaten Notfallablauf unten verwenden;
den App-Schalter nicht durch eine direkte Serveränderung zurücksetzen.

## Anmeldezugang nur über Tailnet

`ARCHIV_ANMELDUNG_NUR_TAILNET=ein` ist eine separate Deploy-Einstellung, nicht der App-Schalter.
Sie darf erst nach bestätigter interner Realm-Schlüsselbeziehung gemäss Aufgabe 53.4 aktiviert
werden. Über den freigegebenen Deploy-Weg setzen und danach Anmeldung über das Tailnet sowie
Website- und App-Zugang prüfen. Diese Einstellung beschränkt den Anmelde-Host; sie ersetzt weder
die Länder-Sperre noch den App-Schalter.

## Notfallvariablen und Rückstellung

Die folgenden Variablen werden erst über den freigegebenen Deploy-Weg wirksam. Die Auswahl,
Übergabe und Warnungen der Workflow-Variablen sind eine separate Deploy-Aufgabe; bis diese
freigegeben und eingerichtet ist, darf niemand eine Wirkung voraussetzen.

| Variable | Wirkung |
| --- | --- |
| `ARCHIV_LANDSPERRE=aus` | Wählt die Compose-Variante ohne die Länder-Sperre. |
| `ARCHIV_NUR_TAILNET_NOTAUS=ein` | Übersteuert beim Start den App-Schalter «nur Tailnet»; die Länder-Sperre bleibt davon unberührt. Bei aktivem Schalter wird jeder API-Start protokolliert; bis zur Rückstellung wird höchstens eine Alarm-Mail ausgelöst. |
| `ARCHIV_ANMELDUNG_NUR_TAILNET=ein` | Wählt die gesonderte Compose-Variante, welche den Anmeldezugang auf die bereitgestellten Tailnet-Bereiche beschränkt; keine Notfall-Rückstellung. |
| Zusatzbereiche | Ausschliesslich über die vorgesehene Infra-Deploy-Konfiguration; Name und Werte gehören nicht ins Repository. |

Wenn der Tailnet-Zugang fehlt und der Zugang von ausserhalb der Schweiz wiederhergestellt werden
muss, braucht es `ARCHIV_LANDSPERRE=aus`. Ist zusätzlich der App-Schalter «nur Tailnet» aktiv,
muss für denselben freigegebenen Notfall-Deploy auch `ARCHIV_NUR_TAILNET_NOTAUS=ein` gesetzt
werden. Ein Passkey-Ausfall verhindert das Umschalten in der Verwaltung; die genehmigte
Deploy-Übersteuerung ist der vorgesehene Notweg. `ARCHIV_ANMELDUNG_NUR_TAILNET=ein` schränkt
dagegen den Anmeldezugang ein und ist dafür nicht zu verwenden.

Sobald die Workflow-Unterstützung freigegeben und eingerichtet ist, die erforderlichen Variablen
im vorgesehenen GitHub-Environment setzen und den freigegebenen Deploy mit
`workflow_dispatch` auslösen (auch vom Telefon möglich). Die Länder-Sperren-Übersteuerung wird
als Warnung und Alarm gemeldet. Bei aktivem Notfallschalter protokolliert jeder API-Start den
Zustand; je Schalter wird bis zur Rückstellung höchstens eine `ZUGANG_NOTFALL`-Mail ausgelöst.
Ein weiterer Deploy mit unverändert gesetztem Schalter löst keine neue Mail aus.
Nach Wiederherstellung des regulären Zugangs die Übersteuerungen entfernen und über denselben
freigegebenen Weg normal deployen. Danach Zugang, App-Schalter und Alarmstatus prüfen. Keine
direkte Serveränderung und keine anderen Werte ausprobieren.

## Zugangsalarm prüfen

- Bei `ZUGANG_GEAENDERT` den aktuellen Zustand und die Webseiten-Ausnahme mit dem erwarteten
  Änderungsauftrag vergleichen. Die wirksame Änderung und das Zugriffsprotokoll prüfen.
- Bei `ZUGANG_NOTFALL` den freigegebenen Deploy, die gesetzte Notfallvariable und den Zustand
  nach dem Start prüfen. Bei gesetzter Variable wird jeder API-Start protokolliert; die Mail wird
  je Schalter nur einmal bis zur Rückstellung ausgelöst. Nach dem Notfall die Variable entfernen,
  normal deployen und den Zugangszustand bestätigen.
- Für eine Länder-Sperren-Übersteuerung zusätzlich die Deploy-Warnung und den zugehörigen
  Notfallalarm kontrollieren. Die vollständigen Ereignisse und Kennzahlen stehen in
  [Alarme](../alarme.md).

## Monatliche Länderliste

Nach Einrichtung des Infra-Workflows wird die Liste monatlich aus der DB-IP-Lite-Quelle
erzeugt. Der GitHub-Actions-Workflow läuft monatlich; ein manueller Lauf erfolgt
ausschliesslich über `workflow_dispatch`. Der Lauf plausibilisiert die Eingabe und öffnet bei
einer Änderung einen Pull Request mit Stand, Prüfsumme und einer Zusammenfassung der Änderungen.
Ein fehlgeschlagener Lauf oder eine ungültige Liste wird nicht übernommen; die letzte gültige
Liste bleibt aktiv.

Vor dem Merge des Listen-Pull-Requests prüfen:

- Quelle, Stand, Prüfsumme und Lizenzhinweis;
- erfolgreiche Plausibilisierung und die Zusammenfassung der Bereiche, die hinzukommen oder
  entfallen;
- dass die Änderung als normale, nachvollziehbare Repository-Änderung vorliegt.

Die Quelle ist DB-IP Lite von DB-IP.com unter CC BY 4.0. Nach erfolgreicher Plausibilisierung,
Prüfung und grüner CI darf der Agent den Listen-Pull-Request mergen; Fabian erhält die
Zusammenfassung der Änderung.
Anschliessend wird die aktualisierte Liste über den freigegebenen Infra-Weg bereitgestellt.
Die erstmalige Aktivierung der gemeinsamen Middleware erfolgt mit `einrichten.sh`; für spätere
Listenänderungen gilt der im Infra-README beschriebene Aktualisierungsweg. Danach den aktiven
Listenstand und die Website-Prüfung kontrollieren. Die tägliche Altersprüfung warnt ab
45 Tagen; bei einer Warnung die Quelle, den Workflow und den letzten Listen-Pull-Request
prüfen. Die letzte gültige Liste bleibt währenddessen aktiv.

## Zusatzbereiche

Zusatzbereiche werden ausschliesslich in der vorgesehenen Infra-Deploy-Konfiguration gepflegt.
Sie müssen die dort festgelegten Grenzen für öffentliche Unicast-Bereiche einhalten. Ihre Werte
gehören weder in dieses Repository noch in Protokolle oder öffentliche Nachweise; Deploy-Logs
halten nur die Anzahl fest. Der Name und die Mechanik von `geo-ch@file` werden nicht app-seitig
geändert.

## Protokolle und Aufbewahrung

Das Traefik-Zugriffslog umfasst auch abgewiesene HTTP-Anfragen und enthält Quelladressen. Der
Zugriff darauf und seine Aufbewahrung werden durch den Infra-Betrieb geregelt; das App-Repo
übernimmt keine Kopie dieses Logs. Die konkrete Aufbewahrungsfrist ist in der
Infra-Betriebsdokumentation festzuhalten und vor dem produktiven Einsatz zu prüfen. Öffentliche
Nachweise und Pull-Requests enthalten keine Logzeilen oder Einzeladressen.

Gesperrte Anfragen werden in der App nicht je Anfrage ins Zugriffsprotokoll geschrieben. Für
Zugangsschalter und Notfallzugang sind die Ereignisse und die Alarmreaktion in
[Alarme](../alarme.md) beschrieben.
