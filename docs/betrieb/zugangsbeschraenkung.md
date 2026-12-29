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

## Notfallanleitung
Dieser Abschnitt erfüllt Spec 16, Requirement 10.4; die [Notfallunterlagen](../notfall/notfallunterlagen.md)
verweisen hierher. Er beschreibt den vorgesehenen Ablauf, er belegt keinen geübten Notfall-Deploy
(Probe «Notaus trocken geübt» unter Aufgabe 54.7).

### Notfallvariablen
Die Schalter sind Variablen der GitHub-Umgebung `produktion`; die Quellbereiche werden dort als
Secret hinterlegt. Hier stehen nur Namen und Zweck; Werte, Quellbereiche und Betriebswerte stehen
nie im Repository.

| Variable | Zulässig | Zweck |
| --- | --- | --- |
| `ARCHIV_LANDSPERRE` | leer oder `ein` (Standard), `aus` | `aus` wählt die Compose-Variante ohne `geo-ch@file` an den Archiv-Routern. Der Deploy-Lauf zeigt eine Warnung; die API protokolliert jeden Start und alarmiert mit `ZUGANG_NOTFALL`. Andere Werte brechen den Deploy ab. |
| `ARCHIV_NUR_TAILNET_NOTAUS` | `aus` (Standard), `ein` | `ein` übersteuert beim API-Start den App-Schalter «nur Tailnet»; die Länder-Sperre bleibt davon unberührt. Jeder Start wird protokolliert und mit `ZUGANG_NOTFALL` alarmiert. Andere Werte verhindern den API-Start. |
| `ARCHIV_ANMELDUNG_NUR_TAILNET` | leer oder `aus` (Standard), `ein` | Kein Notfallschalter: beschränkt den Anmelde-Host auf den Tailnet-Weg. Im Notfall nicht setzen; ein gesetzter Wert sperrt die Anmeldung von ausserhalb des Tailnets. |
| `ARCHIV_TAILNET_BEREICHE` | Betriebswert | Quellbereiche der Anmeldevariante; nur zusammen mit `ARCHIV_ANMELDUNG_NUR_TAILNET=ein` wirksam. |

[offen: Der Deploy-Workflow übergibt `ARCHIV_NUR_TAILNET_NOTAUS` noch nicht an das Bundle; die
Compose-Datei liest die Variable, «Bundle schnüren» schreibt sie aber nicht in die `.env`. Bis die
Übergabe als Workflow-Änderung (Fabian, Aufgabe 53.7) gemergt ist, wirkt der App-Notaus über den
Deploy-Weg nicht.]

### Fall A: im Ausland, Tailnet nicht verfügbar
Voraussetzung: Der App-Schalter «nur Tailnet» ist aus. Ist er ein, zusätzlich Fall B anwenden.

1. Entscheid: Nur der Inhaber löst den Notfall-Deploy aus. Anlass und Zeitpunkt notieren, ohne
   Adressen.
2. Auf GitHub (auch vom Telefon) in der Umgebung `produktion` die Variable `ARCHIV_LANDSPERRE`
   auf `aus` setzen.
3. Den Deploy-Workflow per `workflow_dispatch` auf `main` starten. Der Lauf zeigt die Warnung zur
   Notfallvariante; fehlt sie, wurde die Variable nicht übernommen.
4. Nach dem Lauf: Die öffentliche Prüfung erwartet ohne Sperre wieder die Antworten wie vor Spec 16.
   Die Mail «Notfallzugang gesetzt» (`ZUGANG_NOTFALL`) muss eintreffen.
5. Archiv aufrufen und anmelden. Der Anmelde-Host läuft in der Notfallvariante ebenfalls ohne
   Länder-Sperre, solange `ARCHIV_ANMELDUNG_NUR_TAILNET` nicht gesetzt ist.

Folge: Während der Übersteuerung ist das Archiv aus dem ganzen Internet erreichbar; Anmeldung,
Rechte und Token-Prüfung bleiben unverändert wirksam. Die Übersteuerung so kurz wie möglich halten.

### Fall B: Modus «nur Tailnet» aktiv, Tailnet oder Passkey nicht verfügbar
1. In der Umgebung `produktion` `ARCHIV_NUR_TAILNET_NOTAUS` auf `ein` setzen; im Ausland zusätzlich
   Fall A, Schritt 2, im selben Deploy.
2. Deploy per `workflow_dispatch` auf `main` starten; danach die Mail `ZUGANG_NOTFALL` prüfen. Je
   gesetztem Schalter kommt bis zur Rückstellung höchstens eine Mail; ein weiterer Deploy mit
   unverändertem Schalter löst keine neue aus.
3. Den App-Schalter nicht durch eine direkte Serveränderung oder in der Datenbank zurücksetzen. Soll
   er dauerhaft aus sein, ihn in der Verwaltung mit Passkey-Step-up ausschalten (Abschnitt «Schalter
   in der Verwaltung»), bevor der Notaus zurückgestellt wird.

### Rückstellung
1. Sobald der reguläre Zugang wieder möglich ist, `ARCHIV_LANDSPERRE` und
   `ARCHIV_NUR_TAILNET_NOTAUS` in der Umgebung `produktion` löschen (leer gilt als Standard).
2. Normal per `workflow_dispatch` auf `main` deployen. Der Lauf darf keine Warnung zur
   Notfallvariante mehr zeigen; ein Runner ausserhalb der Schweiz erhält an den gesperrten Pfaden
   wieder 403, was der Lauf als Hinweis meldet.
3. Mit dem ersten Start ohne Notfallschalter erledigt die API den offenen `ZUGANG_NOTFALL`-Alarm
   ohne weitere Mail. Danach Zugangszustand in der Verwaltung, Zugriffsprotokoll und Alarmstatus
   prüfen.
4. War der App-Schalter vor dem Notfall ein und ist er es noch, wirkt er nach der Rückstellung
   wieder; Zugang über das Tailnet prüfen.

Keine anderen Werte ausprobieren und keine direkte Serveränderung vornehmen. Ein Passkey-Ausfall
verhindert das Umschalten in der Verwaltung; die Deploy-Übersteuerung ist dann der einzige
vorgesehene Notweg. [offen: Die Spec legt keine Höchstdauer für eine Übersteuerung und keine
Nachkontrolle nach dem Notfall fest.]

## Alarme
Die Zugangsalarme gehen an den Alarm-Empfänger des Betreiber-Mandanten
(`archiv.zugang.betreiber-mandant`, Standard `urinet`; Empfänger wie die übrigen App-Alarme). Ist der
Betreiber-Mandant nicht aktiv, protokolliert die API den Notfallzustand nicht und versendet keine
Mail; der Start läuft trotzdem weiter (Aufgabe 54.8). Die Mails enthalten Aktion und Zeitpunkt, nie
Adressen, Benutzer oder Pfade. Details und Kennzahlen: [Alarme](../alarme.md).

| Meldung | Auslöser | Wer reagiert | Vorgehen |
| --- | --- | --- | --- |
| Mail «Zugangseinstellung geändert» (`ZUGANG_GEAENDERT`) | Jede wirksame Änderung des App-Schalters oder der Webseiten-Ausnahme; je Einstellungsversion eine Mail nach dem Commit | Inhaber | Zustand und Webseiten-Ausnahme mit der eigenen Änderung vergleichen. War sie nicht erwartet: Zugriffsprotokoll prüfen, Passkeys der Inhaber-Konten kontrollieren, Zustand mit Step-up zurückstellen. |
| Mail «Notfallzugang gesetzt» (`ZUGANG_NOTFALL`) | API-Start mit `ARCHIV_NUR_TAILNET_NOTAUS=ein` oder `ARCHIV_LANDSPERRE=aus`; eine Mail je Schalter bis zur Rückstellung | Inhaber | Erwarteten Notfall-Deploy und gesetzte Variable bestätigen. War er nicht erwartet: Deploy-Läufe und Änderungen an der Umgebung `produktion` prüfen, Variable entfernen und nach «Rückstellung» deployen. |
| Warnung im Deploy-Lauf zur Notfallvariante | Deploy mit `ARCHIV_LANDSPERRE=aus` | Wer den Deploy auslöst | Nur im Notfall hinnehmen; sonst Lauf prüfen und Variable entfernen. |
| Hinweis «von der Sperre beantwortet» im Deploy-Lauf | Runner ausserhalb der Schweiz erhält 403 | keine | Erwartet bei aktiver Sperre (OD-4), kein Fehler. |
| Warnung der Altersprüfung der Länderliste | Aktive Liste älter als 45 Tage (OD-2) | Betreiber | Abschnitt «Monatliche Länderliste». [offen: Zustellweg und Empfänger dieser Warnung legt der Infra-Anteil fest.] |

Kennzahlen ohne Alarm: `archiv_zugang_verweigert_total` mit `grund` (`NUR_TAILNET`) und
`archiv_zugang_zustand` (0/1); die Länder-Sperre selbst zählt Traefik je Router und Status.
[offen: Die Spec legt keine Schwelle fest, ab der viele Abweisungen alarmiert werden.]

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

## Zusatzbereiche und Geltungsbereich der Middleware
`geo-ch@file` lässt die Länderliste der Schweiz, die Tailnet-Bereiche und die Zusatzbereiche zu. Im
Archiv tragen sie alle öffentlichen HTTP-Router am öffentlichen EntryPoint, jeweils an erster Stelle
der Middleware-Kette:

- Web-App (alle Pfade ausser API, Betriebspfaden und Webseiten-Schnittstelle);
- API;
- Webseiten-Schnittstelle der Mandanten-Websites einschliesslich Suche;
- Anmelde-Host mit den Realm- und Ressourcenpfaden (in der Anmeldevariante ersetzt durch die
  Tailnet-Quellsperre).

Ohne `geo-ch@file` bleiben: der Liveness-Router (nur `/q/health/live`, gedrosselt, OD-4), die Router
am Tailnet-EntryPoint, die SFTP-Freigabe (eigene Quellsperre) und der Mail-Eingang (kein HTTP von
aussen, Requirement 11.4). Die ACME-Validierung und SSH für den Deploy liegen ausserhalb der
App-Router. Der Baustein ist VPS-weit; andere Apps nutzen ihn über dieselben Labels.

Zusatzbereiche werden ausschliesslich in der vorgesehenen Infra-Deploy-Konfiguration gepflegt. Sie
gelten für jeden Router mit `geo-ch@file`, nicht nur für das Archiv. Vorgesehene Anlässe: beauftragte
Prüfungen von aussen (befristet, Spec 13, Requirement 9), die eigene Adresse der VPS, falls eine
Prüfung von der VPS sonst gesperrt würde, und belegte Fehlzuordnungen der Länderliste. Sie müssen
öffentliche Unicast-Bereiche begrenzter Grösse sein (Requirement 11.3). Ihre Werte gehören weder in
dieses Repository noch in Protokolle oder öffentliche Nachweise; Deploy-Logs halten nur die Anzahl
fest. Der Name und die Mechanik von `geo-ch@file` werden nicht app-seitig geändert.
[offen: Die Spec nennt weder die Höchstgrösse noch das Verfahren für Befristung und Entfernung; beides
regelt der Infra-Anteil.]

## Protokolle und Aufbewahrung
Was wo festgehalten wird:

- **Traefik-Zugriffslog (Infra):** jede HTTP-Anfrage an Traefik, auch die von der Länder-Sperre
  abgewiesenen, mit Quelladresse. Es ist das einzige Protokoll mit Adressen gesperrter Anfragen.
  [offen: Felder, Ablageort und Zugriffsrechte des Logs legt der Infra-Anteil fest.]
- **Traefik-Kennzahlen:** Anfragen je Router und Status ohne Adressen; 403 am Archiv-Router ist die
  Kennzahl der Länder-Sperre.
- **App-Kennzahlen:** `archiv_zugang_verweigert_total` (Tag `grund`) und `archiv_zugang_zustand`;
  ohne Adresse, Benutzer oder Pfad.
- **Zugriffsprotokoll der App:** kein Eintrag je gesperrter Anfrage (Requirement 9.2); Einträge nur für
  das Umschalten (`ZUGANG_GEAENDERT`) und für jeden API-Start mit gesetztem Notfallschalter
  (`ZUGANG_NOTFALL`).

Aufbewahrung des Traefik-Zugriffslogs: [offen: Spec 16 legt keine Dauer fest; Requirement 9.3
verlangt nur, dass sie dokumentiert ist, und weist sie dem Infra-Anteil zu (Spec 13, B14). Dauer
festlegen und vor dem produktiven Einsatz hier nachtragen.] Das App-Repo übernimmt keine Kopie
dieses Logs. Öffentliche Nachweise und Pull-Requests enthalten keine Logzeilen oder Einzeladressen.
