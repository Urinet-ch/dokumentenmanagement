# Prüfliste Betrieb

**Abgenommen durch Fabian am 20.12.2026.**

Diese Liste ist für die Prüfung auf der VPS, im Infra-Repo und gegen Staging bestimmt. Für
jeden Punkt sind Vorgehen und erwartetes Ergebnis festgehalten. Betriebswerte, Adressen,
Schlüssel, Zugangsdaten, Mailinhalte und personenbezogene Angaben gehören weder in dieses
Repository noch in öffentliche Nachweise. Belege mit solchen Angaben bleiben geschützt
ausserhalb davon; hier nur Datum und ein knappes Ergebnis ohne Betriebswerte eintragen.

Ein Punkt gilt erst als erledigt, wenn das erwartete Ergebnis geprüft und der Nachweis
geschützt festgehalten ist. Abweichungen nicht als bestanden markieren, sondern im
Security-Review-Bericht als Befund behandeln.

**Lesende Betriebsprüfung 20.12.2026:** Live-Stand `9b7999898`, 131 OK, 0 Abweichungen.
A08 und B13-P1 waren auf dem Server nicht prüfbar; sie sind gesondert belegt beziehungsweise angenommen. A09, A11 und A12: Restore-Probe vom 20.12.2026,
17:18 bis 17:42, für beide Mandanten bestanden; je 34 Versionen, Sperrprüfung und
Prüflauf mit 0 Abweichungen; Quelle war die Zweitkopie der Sicherung vom selben Tag.
A10: Sicherung vom 20.12.2026, 16:57 bis 17:12, erfolgreich; die Zweitkopie enthält sie.
A13: lokale Probe mit synthetischen Daten bestanden (#1644; Nachweis in
`docs/abnahme/restore-probe-nachweise.md`). Entscheid Fabian 20.12.2026: genügt für das Go.
Der Weg auf eine neue VPS ist bis 31.01.2027 zu beschreiben; eine Probe auf einer echten
neuen VPS folgt bis 31.03.2027. B13-P6: Abruf einer Sicherung nur mit dem Notfall-Stick laut
Fabian am 20.12.2026 erledigt; nicht durch Claude geprüft.

## Prüfbarkeit

Die Tabelle ordnet jeden Prüfschritt ein. «Automatisch» bezeichnet nur die ausdrücklich
genannte Zusatzprüfung; sie ersetzt keine manuellen Teile des jeweiligen Prüfpunkts und
setzt kein Häkchen. `tools/pruefliste_betrieb.py` gibt für die Zusatzprüfungen und alle
übrigen Prüfpunkte einen Status aus, ändert diese Liste aber nicht.
Auf dem Server im freigegebenen Checkout mit
`python3 tools/pruefliste_betrieb.py --sicherungsverzeichnis '<freigegebenes Verzeichnis>'`
ausführen. Ohne Verzeichnis bleibt B13-P9 nicht prüfbar. Exit-Code 0 bedeutet nur, dass
die ausführbaren Zusatzprüfungen keine Abweichung meldeten; 1 bedeutet Abweichung, 2 eine
unvollständige Prüfung. Alle «VON HAND»-Teile bleiben offen. Das Werkzeug startet keine
Container und öffnet keine Secret-Dateien. Es zeigt keine Container-Umgebung, Adressen oder
Pfade, sondern Status, Dienst- und Secret-Namen, Dateieigentümer, Rechte und Zähler.
Eigentümer und Rechte sind mit dem geschützten Sollstand von Hand zu vergleichen.
Für B13-P9 werden Arbeitsverzeichnisse und ihre Dateien gezählt und das höchste Alter in
ganzen Stunden angezeigt; Laufstatus, Frist und weitere Artefakte sind von Hand zu prüfen.
Fehlende Rechte oder Angaben sind «NICHT PRÜFBAR». Der Compose-Vergleich unterstützt die
im freigegebenen Checkout verwendeten einfachen Formen; andere Formen bleiben offen.
Für S01 vergleicht die Zusatzprüfung die HTTP-Routenlabels laufender Container des
Archiv-Projekts mit `deploy/infomaniak/oeffentliche-routen.json`. Sie zeigt je Dienst nur
Status und Soll-/Ist-Anzahl der Regeln sowie den Soll-/Ist-Zähler unterschiedlicher Hosts;
Host-Werte werden nicht ausgegeben. TCP- und UDP-Router werden nicht geprüft.
Fehlende Container, Labels oder nicht unterstützte Regeln bleiben «NICHT PRÜFBAR». Der
Vergleich prüft weder andere Traefik-Anbieter noch die Erreichbarkeit und ersetzt die geschützte
Ansicht und die passive Baseline nicht.

| Kennung | Prüfpunkt | Prüfbarkeit |
| --- | --- | --- |
| A01 | Mail-Versand | Von Hand |
| A02 | Netze, Ports und Erreichbarkeit | Teilweise automatisch, Rest von Hand |
| A03 | SFTP-Eingang | Von Hand |
| A04 | Container-Härtung, Ressourcen und Images | Teilweise automatisch, Rest von Hand |
| A05 | Budget und Alarmierung | Teilweise automatisch, Rest von Hand |
| A06 | Datenbankrollen | Von Hand |
| A07 | Secret-Zuweisungen | Teilweise automatisch, Rest von Hand |
| A08 | Object-Storage-Berechtigungen | Von Hand |
| A09 | Restore-Probe und Probe-Schlüssel | Von Hand |
| A10 | Sicherung und Zweitkopie | Von Hand |
| A11 | Restore-Nachweis und Alarm | Von Hand |
| A12 | Integrität des Restore-Index | Von Hand |
| A13 | Wiederaufbau | Von Hand |
| A14 | Notfallunterlagen | Von Hand |
| A15 | Realm-Ereignisse | Von Hand |
| P-B11-01 | Proxy und Transport | Von Hand |
| P-B11-02 | Öffentliche Pfade | Von Hand |
| P-B11-03 | Host- und Containergrundschutz | Teilweise automatisch, Rest von Hand |
| P-B11-04 | Netzwerkgrenzen | Teilweise automatisch, Rest von Hand |
| P-B11-05 | Geheimnisdateien | Dateieigenschaften lesend, Bewertung von Hand |
| P-B11-06 | Identitätsverwaltung | Von Hand |
| P-B11-07 | Deploy-Zugang | Teilweise automatisch, Rest von Hand |
| P-B11-08 | Namens- und Zertifikatsverwaltung | Von Hand |
| P-B11-09 | Speicherbelegung und Alarmweg | Von Hand |
| P-B11-10 | Probe des geplanten Rückwegs | Von Hand |
| B13-P1 | Zweitkopie-Zugang | Von Hand |
| B13-P2 | Sicherungsskript | Von Hand |
| B13-P3 | Artefakt- und Prüfsummenabgleich | Von Hand |
| B13-P4 | Abbau von Arbeitsdaten | Von Hand |
| B13-P5 | Zugangsumfang der Probe | Von Hand |
| B13-P6 | Unabhängige Nachweise | Von Hand |
| B13-P7 | Sicherungsüberwachung und Alarme | Von Hand |
| B13-P8 | Löschungen und Aufbewahrung | Von Hand |
| B13-P9 | Temporäre Sicherungsartefakte | Anzahl und Alter lesend, Bewertung von Hand |
| S01 | Staging-Routen und passive Baseline | Routenlabels teilweise automatisch, Rest von Hand |
| B10-Z5 | Schweizer Ausgangsadresse des Webseiten-Hostings (Geo-Sperre) | Von Hand |
| E01 | Zulassungsliste | Von Hand |
| E02 | DMARC-Kopf | Von Hand |
| E03 | Anbieterformat und Quarantäne | Von Hand |
| E04 | Herkunftsnachweis | Von Hand |
| A05-SERVER | Laufstatus, Gesundheit und Dienstlimits als Teil von A05 | Automatisch lesend auf dem Server |
| P-B11-07-GITHUB | Vorhandensein der Deploy-Voraussetzungen als Teil von P-B11-07 | Automatisch lesend über GitHub |

## Anwendung

**Fabian** führt die Prüfung aus; **Infra** stellt die freigegebenen Ansichten und den
Sollstand bereit und unterstützt, wo genannt. Nur Fabian prüft Staging. Es werden keine
Änderungen, Deploys, Wiederherstellungen oder Scans ausserhalb des eigens freigegebenen
Verfahrens ausgelöst. Die Restore-Probe am 16.12. ist ein eigener Vorgang; ein grüner
Workflow allein belegt sie nicht. Die Leistungsmessung 31.6 folgt nach dem Start und ist
nicht Gegenstand dieser Liste.

1. Fabian beschafft den freigegebenen Stand von Compose, Infra-Konfiguration, Deploy- und
   Überwachungsansicht sowie die geschützten Laufnachweise. Betriebswerte kommen aus diesen
   Quellen oder den bezeichneten Variablen und Secrets, nie aus Beispielen. In Befehlen
   `<…>` einschliesslich der spitzen Klammern durch den jeweiligen Wert ersetzen; keine
   Secret-Inhalte in Befehle einsetzen.
2. Jeden Punkt anhand der genannten **Ansicht** oder des Befehls prüfen und Soll und Ist
   vergleichen. Ansichten dürfen Betriebswerte enthalten: nicht kopieren oder veröffentlichen.
   Eine nicht verfügbare Ansicht, ein fehlender Nachweis, ein nicht freigegebener Bedienweg
   oder ein Fehler bedeutet **offen**, nicht bestanden.
3. In das jeweilige Ergebnisfeld nur Datum, prüfende Rolle, `bestanden`, `Abweichung` oder
   `offen`, gegebenenfalls Namen geprüfter Komponenten und aggregierte Zähler eintragen.
   Keine Werte, IDs, Adressen, Ports, Zugangsdaten, Hashes, Inhalte oder Freitext aus Logs
   eintragen. Das Häkchen erst bei vollständig belegtem Ergebnis setzen. Bestehende Häkchen
   dokumentieren nur den jeweils genannten früheren Teilnachweis, nicht automatisch eine
   erneute Prüfung aller hier ergänzten Schritte.
4. Bei Abweichung die betroffene Prüfung abbrechen und Fabian informieren; keine Sperren
   umgehen, keinen Ersatzlauf starten und nichts eigenmächtig ändern. Details und
   Belegreferenz bleiben in der geschützten privaten Befundliste. Im öffentlichen
   `docs/sicherheit/review-2026-12.md`, Abschnitt «Prüfung im Betrieb» und beim betroffenen
   Bereich, nur Kennung, neutralen Titel, Stufe und Status nach Requirement 7 eintragen.
   Fabian entscheidet über Annahme eines Restrisikos. Unbelegte Punkte bleiben offen.

### Schweizer Ausgangsadresse des Webseiten-Hostings (B10-Z5)

- [ ] **B10-Z5:** Schweizer Ausgangsadresse des Webseiten-Hostings bestätigen und mit der Geo-Sperre abgleichen.

**Zuständig:** Fabian; der Hosting-Anbieter stellt die bestätigte ausgehende Adresse bereit.
**Ansicht / Ablauf:** Von der tatsächlichen WordPress-Installation eine harmlose, lesende
Plugin-Anfrage an das Archiv auslösen. Die vom Hosting-Anbieter bestätigte Ausgangsadresse
mit der Geo-Sperre und der geschützten Archiv-Ansicht abgleichen. Keine Adresse oder
Betriebswerte in dieses Repository übernehmen.
**Erwartet:** Die tatsächliche Ausgangsadresse des Hostings ist als schweizerisch bestätigt
und die Geo-Sperre lässt die Plugin-Anfrage zu. Fehlt einer der beiden Nachweise, bleibt
B10-Z5 offen.

### Mail-Versand

**Zuständig:** Fabian; Infra stellt die interne Monitoring-Ansicht und den geschützten
Mail-Empfang bereit. **Ansicht / Ablauf:** Die interne Kennzahl
`mail_versand_konfiguriert` prüfen und eine kontrollierte Testmail über einen Alarm oder
die Steuer-Mappe auslösen. Den Empfang in der geschützten Mail-Ansicht verifizieren;
keine Konfiguration oder Mailinhalte ins Repository übernehmen.
**Nachweis:** Datum, Ergebnis und Mailweg; keine Werte, Empfänger oder Inhalte.

- [x] **Prüfschritt A01:** Mail-Versand konfiguriert und Testmail zugestellt.
- **Prüfmittel:** Interne `/q/metrics`-Ansicht sowie geschützte Empfangsansicht für eine
  kontrollierte Alarmmail oder Steuer-Mappe-Mail.
- **Erwartetes Ergebnis:** Die Kennzahl meldet «konfiguriert» und die synthetische
  Testmail ist zugestellt. Zugangsdaten, Empfänger und Mailinhalte bleiben geschützt.
- **Ergebnis:** Bestanden, 20.12.2026: Kennzahl lesend geprüft (Claude); Testmails beider
  Mandanten am 18.12.2026 zugestellt, Empfang laut Fabian bestätigt.

### Lesende Docker-Ansichten

Nur Fabian oder Infra auf der VPS: `<container-name>` und `<netz-name>` aus der
geschützten Docker- bzw. Infra-Ansicht einsetzen. Die folgenden Befehle ändern nichts;
Ausgaben nur am geschützten Bildschirm vergleichen und nicht ins Repo kopieren.

```sh
sudo docker ps -a --format '{{.Names}}'
sudo docker inspect --format '{{range $name, $_ := .NetworkSettings.Networks}}{{println $name}}{{end}}' '<container-name>'
sudo docker network inspect --format '{{range .Containers}}{{println .Name}}{{end}}' '<netz-name>'
sudo docker port '<container-name>'
sudo docker inspect --format 'user={{.Config.User}} readonly={{.HostConfig.ReadonlyRootfs}} cap_drop={{.HostConfig.CapDrop}} security={{.HostConfig.SecurityOpt}}' '<container-name>'
sudo docker inspect --format '{{range .Mounts}}{{println .Destination}}{{end}}' '<container-name>'
```

In dieser Reihenfolge zeigen sie Containernamen, Netzzuordnung, Netzmitglieder,
veröffentlichte Bindungen, Härtungsfelder und Mount-Ziele. **Erfolg:** Der jeweilige
Befehl endet ohne Fehler; die Angaben entsprechen dem freigegebenen Soll. Eine leere
Portausgabe bedeutet keine veröffentlichten Bindungen dieses Containers. **Fehler:**
Fehlermeldung, nicht gefundener Container oder Netzname, fehlende Berechtigung oder
Abweichung: Prüfung abbrechen und als offen beziehungsweise Abweichung eintragen.
Die Ansichten ersetzen weder Firewallprüfung noch Rechteprüfung beim Anbieter.

## VPS und Infra-Repo

### Netze, Ports und Erreichbarkeit

**Zuständig:** Fabian, Infra. **Anforderung:** Spec 01, 16.28; Spec 13, 6.1.
**Ansicht / Ablauf:** Infra öffnet im freigegebenen Infra-Checkout die Netz- und
Firewall-Konfiguration und in der Docker-Verwaltung die Netzzuordnung jedes laufenden
Archivdienstes und die Mitglieder jedes Archivnetzes. Fabian vergleicht Dienst für Dienst
mit `deploy/infomaniak/compose.yml` und den Regeln der jeweiligen Stufe; bei einem
abgeschlossenen Einmaldienst dessen freigegebene Konfiguration statt eines laufenden
Containers prüfen. Die Befehle unter «Lesende Docker-Ansichten» liefern die Namen.
Danach in der Portansicht veröffentlichte Bindungen mit den
freigegebenen Eingängen vergleichen. Bei unklarer Netz- oder Portzuordnung abbrechen.
**Nachweis:** Namen der geprüften Dienste und Anzahl Abweichungen im Ergebnisfeld.

- [x] **Prüfschritt A02:** Die laufenden Container, Netzzuordnungen und veröffentlichten Ports auf
  der VPS mit der freigegebenen Compose-Konfiguration und den Netzwerkregeln im Infra-Repo
  vergleichen. Prüfen, dass `api` und `kc` nur am internen Archivnetz und am eigenen Netz
  von Traefik und Archiv hängen; `sftp` zusätzlich am vorgesehenen Traefik-Netz, aber nie am
  geteilten Netz anderer Apps; Datenbank, Sicherung und Restore-Probe nur an ihren
  vorgesehenen internen Netzen. Kontrollieren, dass kein Dienst einen nicht freigegebenen
  Host-Port veröffentlicht und keine fremde App an einem internen Archivnetz hängt.
- **Prüfmittel:** VPS: Docker-Ansicht der laufenden Container, Netze und Portbindungen;
  Infra-Repo: Compose- und Firewall-Konfiguration. Keine Werte oder vollständigen
  Inspektionsausgaben in dieses Repository kopieren.
- **Erwartetes Ergebnis:** Die Laufzeit entspricht Spec 01, Requirement 16.28; `api` und
  `kc` sind für andere Apps nicht an Traefik vorbei erreichbar. Nur die ausdrücklich
  freigegebenen Eingänge sind erreichbar.
- **Ergebnis:** geprüft 19.12.2026, ohne Abweichung

### SFTP-Eingang von aussen

**Zuständig:** Fabian, Infra. **Anforderung:** Spec 01, 16.28; Spec 09, 1.6.
**Ansicht / Ablauf:** Infra zeigt die drei Freigabestellen (Traefik, Host- und
Cloud-Firewall) und bestätigt Quelle und Ziel aus der geschützten Freigabe. Fabian prüft
den vorhandenen Nachweis eines einzelnen Verbindungsversuchs von einer nicht zugelassenen
Quelle sowie den getrennten Nachweis des freigegebenen Wegs. Nur falls ein neuer Versuch
ausdrücklich freigegeben ist, führt ihn Fabian nach dem freigegebenen Infra-Verfahren
für genau diesen Eingang aus; kein Portscan. Ein Timeout allein beweist weder die Ursache
noch den freigegebenen Zugang. Fehlt einer der Nachweise, bleibt der vollständige Punkt
offen. **Nachweis:** Anzahl geprüfter Freigabestellen und Ergebnis je Versuch.

- [x] **Prüfschritt A03:** Von einem nicht freigegebenen externen Zugang prüfen, ob der
  SFTP-Eingang erreichbar ist. Die Prüfung auf den freigegebenen Eingang beschränken; keine
  anderen Systeme oder Ports testen.
- **Prüfmittel:** Kontrollierter Verbindungsversuch von ausserhalb der zugelassenen
  Quelladresse; Freigabeweg im Infra-Repo gegenprüfen.
- **Erwartetes Ergebnis:** Ohne Freigabe ist der SFTP-Eingang nicht erreichbar; die
  freigegebene Verbindung erfolgt ausschliesslich über den vorgesehenen Weg.
- **Datum:** von Fabian geprüft am 10.12.2026
  **Ergebnis:** SFTP von aussen nicht erreichbar.

### Container-Härtung, Ressourcen und Images

**Zuständig:** Fabian, Infra. **Anforderung:** Spec 01, 16.10, 16.18, 16.30;
Spec 13, 3.11.
**Ansicht / Ablauf für Härtung und Images:** Infra öffnet die freigegebene
`deploy/infomaniak/compose.yml`, das Image-Build-/Deploy-Protokoll und die
schreibgeschützte Container-Konfigurationsansicht. Fabian vergleicht je Dienst Benutzer,
Capabilities, `no-new-privileges`, Schreibschutz, Mounts, Limits und Image-Identität.
Die Befehle unter «Lesende Docker-Ansichten» zeigen einen Teil dieser Felder; Limits und
Image-Identität zusätzlich in der geschützten Container- und Build-Ansicht vergleichen.
Auch den nur zeitweise laufenden Migrationsdienst anhand seines Deploy-Nachweises prüfen.
Fehlender Sollstand oder nicht vergleichbare Image-Identität: offen.
**Nachweis:** Dienstnamen und Anzahl geprüfter Dienste und Abweichungen.

- [x] **Prüfschritt A04:** Die Laufzeitkonfiguration jedes Archiv-Dienstes mit der freigegebenen
  Compose-Datei prüfen. Benutzerkennung, Linux-Capabilities, Privilegien, Schreibschutz,
  Mounts und Ressourcenbegrenzungen kontrollieren; für Images die freigegebene Quelle und
  den Digest vergleichen.
- **Prüfmittel:** Compose-Datei im Infra-Repo und schreibgeschützte Docker-Ansicht der
  laufenden Dienste; die vorhandenen Deploy-Härtungsprüfungen und das Budget-Prüfskript
  heranziehen. Keine vollständige Konfiguration oder Ressourcenwerte veröffentlichen.
- **Erwartetes Ergebnis:** Kein Dienst läuft als root; unnötige Capabilities sind entfernt,
  `no-new-privileges` und die vorgesehenen Schreib- und Ressourcenbegrenzungen gelten.
  Eingesetzte Images entsprechen den freigegebenen Digests oder dem freigegebenen Build.
- **Ergebnis:** geprüft 19.12.2026, ohne Abweichung

**Teilnachweis 19.12.2026:** Claude prüfte lesend Laufzeithärtung und Grenzen aller fünf
Dienste am Live-Stand `d83711989`; ergänzt durch die vollständige Prüfung vom 19.12.2026.

**Zuständig:** Fabian, Infra. **Anforderung:** Spec 01, 16.18, 16.30.
**Ansicht / Ablauf für Budget und Alarm:** Im freigegebenen Deploy-Lauf den Schritt zur
Budgetprüfung und sein Ergebnis öffnen; Sollgrenzen aus der gültigen Spec 01, nicht aus
älteren Steering-Ständen übernehmen. Anschliessend im Mess- und Monitoring-Nachweis die
gleichzeitige Spitze und die Alarmierung für Speicherabbruch und kranke Nachbar-App
vergleichen. Der Prüfer `.github/scripts/pruefe-speicherbudget.py` wertet die gerenderte
Compose-Konfiguration und die ihm übergebenen Grenzen aus; er misst nicht die Laufzeit
und belegt keinen Alarm. Ein veraltetes Deploy-Gate oder ein fehlender Alarmnachweis ist
offen. **Nachweis:** Namen der beiden Alarmarten und Anzahl Abweichungen.

- [x] **Prüfschritt A05:** Das Ressourcenbudget gegen die freigegebene Konfiguration und die
  Überwachung nach dem letzten Deploy prüfen. Alarmregeln für einen speicherbedingten
  Container-Abbruch und eine fehlgeschlagene Health-Prüfung einer anderen App kontrollieren.
- **Prüfmittel:** Budget-Prüfskript, Mess- und Deploy-Protokoll sowie Monitoring- und
  Alarmansicht; die betriebliche Prüfung nach Deploy anhand der freigegebenen Anleitung
  nachvollziehen.
- **Erwartetes Ergebnis:** Das Budget wird eingehalten. Bei einem Speicherabbruch oder
  einer kranken anderen App wird Fabian alarmiert; bis zu seinem Entscheid wird nicht
  weiter deployt.
- **Ergebnis:** Bestanden, 20.12.2026: Budget eingehalten, keine Speicherabbrüche seit dem
  letzten Start, alle Apps gesund; Alarmregeln vorhanden, Empfang einer Neustart- und einer
  Ausfallmeldung laut Fabian bestätigt. Die Leistungsmessung 31.6 folgt nach dem Start.
  #1550 ist seit 19.12.2026 ausgerollt.

### Datenbankrollen und Secrets

**Zuständig:** Fabian, Infra. **Anforderung:** Spec 01, 1.7, 16.9.
**Ansicht / Ablauf:** In der geschützten Datenbankverwaltung die effektive Laufzeitrolle
und deren Rechte ansehen; in der Container-Mountansicht des Dienstes `api` nur Zielnamen
der Secret-Dateien ansehen. Mit dem freigegebenen Rollenkonzept und
`deploy/infomaniak/compose.yml` vergleichen; Migration und `api` nicht verwechseln.
Fehlt der Berechtigungsnachweis, bleibt dieser Teil offen.
**Nachweis:** Rollen- und Dienstnamen, Anzahl Abweichungen.

- [x] **Prüfschritt A06:** Die Laufzeitkonfiguration von `api` und die Datenbankberechtigungen
  prüfen, ohne Secret-Werte auszulesen oder auszugeben.
- **Prüfmittel:** Secret-Zuweisungen und Mounts im Infra-Repo prüfen; in der geschützten
  VPS-Administration nur Rollenname und Berechtigungsumfang ansehen.
- **Erwartetes Ergebnis:** `api` verwendet die vorgesehene Laufzeitrolle; `archiv_db_owner`
  ist im Container `api` nicht vorhanden.
- **Datum:** von Fabian geprüft am 10.12.2026
  **Ergebnis:** Kein `archiv_db_owner` im Container `api`.

**Zuständig:** Fabian, Infra. **Anforderung:** Spec 01, 16.9, 16.29.
**Ansicht / Ablauf:** Pro Dienst in Compose die Liste `secrets` mit den Zielnamen in der
geschützten Mountansicht vergleichen (Befehl unter «Lesende Docker-Ansichten»);
auch die Zuweisung an andere Apps kontrollieren.
In den geschützten Benutzer- und Schlüsselverwaltungen nur Status und Anzahl der
Testzugänge prüfen. Keine Secret-Datei öffnen und keine vollständige
Container-Inspektion oder Umgebungswerte ausgeben. Die Entfernung von Testzugängen ist
erst beim vorgesehenen Wechsel zu belegen. **Nachweis:** Dienst- und Secret-Namen sowie
Anzahl verbliebener Testzugänge und Abweichungen.

- [x] **Prüfschritt A07:** Prüfen, welche Secret-Dateien an welche Dienste übergeben werden und
  ob sie ausschliesslich den Archivdiensten gehören, die sie benötigen. Dabei nur
  Dateinamen und Zuweisungen prüfen, nie Inhalte anzeigen.
- **Prüfmittel:** Compose- und Secret-Zuweisungen im Infra-Repo; geschützte Ansicht der
  Mounts auf der VPS.
- **Erwartetes Ergebnis:** Secrets liegen als Dateien unter `/run/secrets/`, sind auf die
  benötigten Archivdienste beschränkt und werden weder als Umgebungsvariablen noch mit
  anderen Apps geteilt. Produktionszugänge werden nicht mit anderen Apps geteilt; nicht
  mehr benötigte Testbenutzer, Test-API-Tokens und Test-Webseiten-Schlüssel sind entfernt.
  Ausgabe und Nachweis enthalten keine Secret-Werte.
- **Ergebnis:** Bestanden, 20.12.2026: Secret-Zuordnung aller fünf Dienste wie freigegeben,
  keine Geheimnisse in Umgebungsvariablen, kein Zugriff anderer Apps; Testbenutzer am
  17.12.2026 als entfernt geprüft.

**Zuständig:** Fabian, Infra. **Anforderung:** Spec 01, 6.10, 16.29.
**Ansicht / Ablauf:** In der geschützten Object-Storage-Verwaltung jeden vorgesehenen
Mandanten auswählen; Policy und effektiven Berechtigungsumfang des App-Zugangs mit der
freigegebenen Sollkonfiguration vergleichen. Im freigegebenen Code- bzw. Prüfbericht
den Nachweis zum Bypass-Header ansehen; weder Schlüssel noch Objektadressen ausgeben.
Fehlt der Nachweis der wirksamen Provider-Rechte, nicht aus einer Soll-Policy auf die
Ist-Rechte schliessen. Ablauf, Abbruchregeln und Grenzen der ergänzenden Testbucket-Probe:
[Nachweis der Object-Storage-Sperren](../betrieb/sperren-nachweis.md).
**Nachweis:** Anzahl geprüfter Mandanten und Abweichungen.

- [x] **Prüfschritt A08:** Für jeden Mandanten die Bucket-Policy und die Rechte des
  Anwendungsschlüssels prüfen. Sicherstellen, dass die Policy das Umgehen einer
  Governance-Sperre ausdrücklich verweigert und dass die Anwendung keinen Bypass-Header
  verwendet. Schlüsselwerte nie auslesen oder dokumentieren.
  Restrisiko befristet angenommen (Fabian, 19.12.2026) bis 31.03.2027; Anbieter-Auskunft folgt nach dem Start.
- **Prüfmittel:** Geschützte Object-Storage-Konfigurationsansicht und freigegebene
  Anwendungskonfiguration; nur Policy und Berechtigungsumfang ansehen.
- **Erwartetes Ergebnis:** Die Policy schützt vor dem Umgehen von Governance-Sperren; der
  Anwendungsschlüssel ist nur für den vorgesehenen Archivzugriff berechtigt. Es werden
  weder Schlüsselwerte noch Objektadressen in Nachweise übernommen.
- **Ergebnis:** Durch Entscheid: Policy laut Fabian am 18.12.2026 geprüft und am 20.12.2026
  lesend bestätigt; Auskunft des Anbieters ausstehend, Restrisiko angenommen bis 31.03.2027
  (Fabian, 19.12.2026).

### Restore-Probe und Probe-Schlüssel

**Zuständig:** Fabian, Infra. **Anforderung:** Spec 01, 16.23, 16.24, 16.30.
**Ansicht / Ablauf:** Infra zeigt `deploy/probe/compose.yml`, die tatsächlich verwendete
Probe-Netz- und sudo-Konfiguration und die Dateieigenschaften des Probe-Schlüssels ohne
Inhalt. Fabian vergleicht Netz, Traefik-Routen, Secret-Zuordnung, Eigentümer und
Leserechte. Im geschützten Probe-Protokoll den API-Stopp und den gesunden Wiederanlauf
einschliesslich Werkzeug-Dienst prüfen. Die Probe nicht aus dieser Prüfliste starten:
`docs/betrieb/restore-probe-diagnose.md` benennt den fehlenden freigegebenen isolierten
Systemweg und die Schranke. **Nachweis:** Dienstnamen und Anzahl Abweichungen.

- [x] **Prüfschritt A09:** Probe-Compose, Netzzuordnungen und die eng begrenzte sudo-Regel mit
  der freigegebenen Konfiguration vergleichen. Die Verwahrung und Berechtigungen des
  privaten Probe-Schlüssels prüfen, ohne den Schlüssel zu lesen. Bei einem Probe-Lauf
  kontrollieren, dass die API während des Wartungsfensters angehalten und anschliessend
  wieder gesund ist.
- **Prüfmittel:** Probe-Compose und Infra-Konfiguration; auf der VPS Dateiberechtigungen
  und sudo-Regel nur anzeigen, nicht den Schlüsselinhalt. Probe-Protokoll und Health-Status
  prüfen.
- **Erwartetes Ergebnis:** Probe-API, Datenbank und Keycloak sind nur im internen Netz und
  haben keine Traefik-Route. Der einmalige Wiederherstellungsdienst verwendet nur sein
  vorgesehenes separates Netz und den Probe-Bucket. Der private Probe-Schlüssel ist nur
  root-lesbar, in keinem Container oder Runner und nicht Teil der Notfallunterlagen. Die
  Probe erhält keine Produktions-Secrets; die API startet nach dem Wartungsfenster wieder
  gesund.
- **Ergebnis:** Bestanden, 20.12.2026: Restore-Probe und lesende Prüfung von Netz,
  Berechtigungen und sudo-Regeln ohne Abweichung; Probe-Schlüssel laut Fabian nicht Teil der Notfallunterlagen.

## Sicherung und Notfallvorsorge

### Sicherung und Zweitkopie

**Zuständig:** Fabian, Infra. **Anforderung:** Spec 01, 16.2, 16.8, 16.19.
**Ansicht / Ablauf:** Im geschützten Sicherungs- und Transportprotokoll den letzten
vollständigen Lauf auswählen. Anhand der Artefaktarten im Lauf-Manifest in
`deploy/backup/README.md` Vollständigkeit je Mandant, Marker und registrierte
Prüfsummen kontrollieren; anschliessend den Nachweis der Verschlüsselung vor dem Runner,
der Zweitkopie und der getrennten Rechte prüfen. Keinen Export oder `forget`/`prune`
starten. In Stufe A ist dies ein Funktionstest, kein Aufbewahrungsnachweis für Stufe B.
**Nachweis:** Artefaktarten und Anzahl geprüfter Mandanten und Abweichungen.

- [x] **Prüfschritt A10:** Den letzten vollständigen Sicherungslauf samt Gate-Ergebnis prüfen.
  Verifizieren, dass Archiv- und Keycloak-Datenbank, Realm sowie Bucket-Inhalte und
  -Zuwächse abgedeckt sind, die Prüfsummen durch ein gültiges Manifest belegt sind und die
  Verschlüsselung serverseitig erfolgt, bevor Daten den Sicherungs-Runner erreichen. Die
  tägliche Berechtigung der Zweitkopie und die getrennte Berechtigung zum Ausdünnen prüfen.
- **Prüfmittel:** Sicherungs-Workflow und geschützte Laufprotokolle; Konfiguration im
  Infra-Repo und `deploy/backup/`. Nur Laufstatus und nötige Metadaten ansehen, keine
  Chiffrate, Zugangsdaten oder Betriebswerte veröffentlichen.
- **Erwartetes Ergebnis:** Der Runner erhält nur verschlüsselte Daten. Der tägliche Zugang
  zur Zweitkopie kann nur anhängen; Ausdünnen erfolgt getrennt und nur nach dem
  freigegebenen Verfahren. Bucket-Zuwächse bleiben von der automatischen Ausdünnung
  ausgenommen.
- **Ergebnis:** Bestanden, 20.12.2026: Sicherung 16:57 bis 17:12 für beide Mandanten,
  Zweitkopie enthält sie; Artefakte verschlüsselt; Löschen mit dem täglichen Zugang am
  18.12.2026 abgelehnt.

**Teilnachweis 18.12.2026:** `forget` wurde mit dem täglichen Zugang abgelehnt; der
Trockenlauf des Ausdünnens bestand; ergänzt durch die vollständige Prüfung vom 19.12.2026.

### Restore-Nachweis und Alarm

**Zuständig:** Fabian, Infra. **Anforderung:** Spec 01, 16.3, 16.23, 16.25, 16.27.
**Ansicht / Ablauf:** Im geschützten Protokoll den letzten vollständigen Lauf öffnen
und Zeitpunkt, Quelle, Datenbank-, Realm-, Bucket-, Anmelde-, Sperr- und
Prüflaufergebnis sowie den Alarmnachweis vergleichen. Die Bedingungen und Einschränkungen
der Quellstufe aus `docs/wiederherstellung.md` beachten. Fehlender Lauf oder fehlender
Teilnachweis bleibt offen; den bestehenden Dispatch nicht ersatzweise auslösen.
**Nachweis:** Namen der geprüften Teilprüfungen und Anzahl Abweichungen.

- [x] **Prüfschritt A11:** Status und Alter des letzten vollständigen Restore-Probelaufs,
  Prüflauf-Ergebnis sowie die Alarmierung bei fehlgeschlagenem oder überfälligem Lauf
  prüfen. Sicherstellen, dass der Test in der isolierten Probe-Umgebung mit synthetischen
  Daten erfolgt und die Sperrprüfung Teil des Nachweises ist.
- **Prüfmittel:** Probe-Protokoll, Monitoring- und Alarmansicht sowie
  `docs/wiederherstellung.md` und `docs/betrieb/restore-probe-diagnose.md`.
- **Erwartetes Ergebnis:** Der jüngste Lauf ist vollständig und grün; Abweichungen werden
  gemeldet. Die Probe prüft Datenbank und Dateien einschliesslich Objektbestand, Sperrmodus
  und Sperrfrist gegen das Inventar; die Löschprobe bleibt auf den wegwerfbaren Probe-Bucket
  beschränkt. Sie endet mit einem erfolgreichen Prüflauf. Ergebnisse und Alarme enthalten
  nur IDs und Zähler.
- **Ergebnis:** bestanden, 20.12.2026, 17:18 bis 17:42; beide Mandanten, je 34 Versionen,
  Sperrprüfung und Prüflauf mit 0 Abweichungen; Quelle: Zweitkopie der Sicherung vom selben Tag.
  Empfang von Fehlermeldungen früherer Läufe laut Fabian bestätigt; der Alarm für überfällige
  Läufe ist eingerichtet, aber nicht ausgelöst worden.

### Integrität des Restore-Index

**Zuständig:** Fabian, Infra. **Anforderung:** Spec 01, 16.3; Spec 13, 3.13, 6.1.
**Ansicht / Ablauf:** Im geschützten vollständigen Probe-Protokoll die Prüfung von
Exportkette und Inventar vor dem Schreiben sowie den Schutz des daraus aufgebauten Index
nachvollziehen; mit der Implementierung und dem freigegebenen Ablauf abgleichen. Reicht
der Nachweis nicht für alle drei Schritte, offen lassen und als Befund behandeln.
**Nachweis:** Namen der geprüften Schritte und Anzahl Abweichungen.

- [x] **Prüfschritt A12:** Im freigegebenen Restore-Ablauf prüfen, wie der Index für die
  Wiederherstellung aus Export und Inventar aufgebaut, geschützt und vor dem Schreiben
  verwendet wird. Die Prüfung umfasst einen vollständigen Lauf in der isolierten Probe,
  nicht eine Änderung an produktiven Sicherungsdaten.
- **Prüfmittel:** Freigegebene Restore-Implementierung, Probe-Konfiguration und
  geschütztes Probe-Protokoll; keine Indexinhalte oder Objektadressen veröffentlichen.
- **Erwartetes Ergebnis:** Der Index beruht auf den geprüften Sicherungsartefakten, ist
  während des Laufs vor unbefugter Änderung geschützt und Abweichungen werden vor dem
  Schreiben erkannt. Falls dies nicht belegt werden kann, den Punkt als Befund melden.
- **Ergebnis:** Bestanden, 20.12.2026: Aufbau des Index aus geprüften Artefakten, Schreibschutz
  und Abbruch bei Abweichungen durch Code und Tests belegt; vollständiger Lauf ohne Abweichung.

### Wiederaufbau auf neuer VPS

**Zuständig:** Fabian, Infra. **Anforderung:** Spec 01, 16.3, 16.31.
**Ansicht / Ablauf:** `docs/wiederherstellung.md` und das geschützte Übungsprotokoll
öffnen. Die Anleitung und den Übungsnachweis einzeln prüfen. **Entscheid Fabian
20.12.2026:** Für das Go genügt eine lokale Probe mit synthetischen Daten; die Probe auf
einer echten neuen VPS folgt bis 31.03.2027. Der Weg auf eine neue VPS ist bis 31.01.2027
zu beschreiben.
**Nachweis:** Namen der geprüften Schritte und Anzahl fehlender Nachweise.

- [x] **Prüfschritt A13:** Die Wiederherstellungsanleitung darauf prüfen, ob sie den
  Wiederaufbau auf einer neuen VPS, den Deploy ausschliesslich über den freigegebenen
  Workflow und die Wiederherstellung aus Bucket und Zweitkopie beschreibt. Den
  dokumentierten Zielzeitraum und den Übungsnachweis gegen die Vorgabe prüfen. Für das Go
  die lokale Probe mit synthetischen Daten nachweisen; die Probe auf einer echten neuen
  VPS folgt bis 31.03.2027.
- **Prüfmittel:** `docs/wiederherstellung.md` und geschütztes Restore- beziehungsweise
  Übungsprotokoll; keine Zugangsdaten oder Betriebswerte übernehmen.
- **Erwartetes Ergebnis:** Die Anleitung deckt den vollständigen Wiederaufbau einschliesslich
  der Sperren ab und weist den festgelegten Zielzeitraum aus. Der Nachweis enthält keine
  Betriebswerte oder echten Dokumentdaten.
- **Ergebnis:** lokale Probe mit synthetischen Daten bestanden, 20.12.2026; Nachweisart:
  #1644 und `docs/abnahme/restore-probe-nachweise.md`. Entscheid Fabian: genügt für das Go.
  Weg auf eine neue VPS bis 31.01.2027 beschreiben; Probe auf einer echten neuen VPS bis 31.03.2027.

### Notfallunterlagen

**Zuständig:** Fabian; Infra unterstützt bei der Inventarliste. **Anforderung:** Spec 01,
16.12; Spec 13, 3.13.
**Ansicht / Ablauf:** Fabian prüft den versiegelten Satz am geschützten Aufbewahrungsort
gegen die Liste in `docs/notfall/notfallunterlagen.md`, ohne Zugangsdaten zu öffnen.
Die Anleitung ist als Entwurf gekennzeichnet; Freigabe, Verwahrung und Vollständigkeit
müssen gesondert nachgewiesen sein. Den ausgeschlossenen Probe-Schlüssel gesondert
kontrollieren. **Nachweis:** Namen der geprüften Kategorien und Anzahl fehlender Kategorien.

- [x] **Prüfschritt A14:** Die versiegelten Notfallunterlagen ausserhalb des Systems anhand der
  freigegebenen Liste auf Vollständigkeit und Erreichbarkeit prüfen. Keine Zugangsdaten
  öffnen, kopieren oder in ein Protokoll übernehmen. Bestätigen, dass der private
  Probe-Schlüssel nicht darin liegt.
- **Prüfmittel:** Geschützte Prüfung des versiegelten Satzes gegen
  `docs/notfall/notfallunterlagen.md`; nur das Ergebnis und eine geschützte Belegreferenz
  festhalten.
- **Erwartetes Ergebnis:** Der vorgesehene Satz ist vollständig, versiegelt und erreichbar;
  Geheimnisse stehen weder im Repository noch im Prüfprotokoll. Der ersetzbare private
  Probe-Schlüssel ist ausgeschlossen.
- **Ergebnis:** Laut Fabian am 20.12.2026 bereitgestellt, versiegelt und versorgt, ohne
  privaten Probe-Schlüssel; nicht durch Claude geprüft.

### Realm-Ereignisse für Zugangsdaten-Änderungen

**Zuständig:** Fabian; Infra stellt den freigegebenen, lesenden Prüfweg bereit.
**Anforderung:** Spec 13, 3.14; SR-B14-01.
**Ansicht / Ablauf:** Im freigegebenen Keycloak-Verfahren prüfen, dass Realm-Ereignisse
aktiv sind und die vorgesehenen Zugangsdaten-Änderungstypen aktiviert sind. Die
lesende Vorlage `deploy/infomaniak/keycloak/ereignisse-auflisten-vorlage.sh` unterstützt
diese Prüfung und bricht ab, wenn Ereignisse oder angeforderte Typen deaktiviert sind.
Exit-Code `0` bedeutet, dass Ereignisse gefunden wurden; `3` bedeutet, dass keine
gefunden wurden, obwohl Ereignisse und angeforderte Typen aktiviert sind. Exit-Code
`1` bedeutet einen Fehler, `2` einen ungültigen Aufruf.
Keine Ereignisdaten oder Benutzerkennungen veröffentlichen.
**Nachweis:** Datum, Ergebnis und Anzahl geprüfter Ereignistypen; keine Ereigniszeilen.

- [x] **Prüfschritt A15:** Ereignisse für Zugangsdaten-Änderungen im Realm aktiv.
- **Prüfmittel:** Freigegebener lesender Keycloak-Prüfweg; `deploy/infomaniak/keycloak/ereignisse-auflisten-vorlage.sh`.
- **Erwartetes Ergebnis:** Realm-Ereignisse sind aktiv und die vorgesehenen Zugangsdaten-Änderungstypen sind aktiviert.
- **Ergebnis:** Bestanden, 20.12.2026: Realm-Ereignisse und die vorgesehenen Typen für
  Zugangsdaten-Änderungen sind aktiv (lesend geprüft, Claude).

### Ergänzende Prüfpunkte aus B11 und B13

#### Plattform und Deploy (B11)

- [x] **P-B11-01:** Proxy-, Transport- und Protokollierungskonfiguration mit dem freigegebenen Sollstand vergleichen.
  - **Ergebnis:** Geprüft 20.12.2026, ohne Abweichung (lesend, Claude); ein tiefer Befund ist bis zum nächsten Wartungsfenster angenommen (Fabian, 20.12.2026).
- [x] **P-B11-02:** Öffentliche Antworten und Zugangsbeschränkungen für freigegebene und nicht öffentliche Pfade passiv prüfen.
  - **Ergebnis:** Geprüft 20.12.2026 am Live-Stand: Go-Probe 21/21 und Rauchtest 23/23, nicht öffentliche Pfade gesperrt.
- [x] **P-B11-03:** Host- und Containergrundschutz, Zugriffsrechte, Ressourcenüberwachung und Wartungsstand prüfen.
  - **Ergebnis:** Geprüft 20.12.2026, ohne Abweichung (lesend, Claude).
- [x] **P-B11-04:** Netzwerkgrenzen der Dienste mit dem freigegebenen Sollstand vergleichen.
  - **Ergebnis:** Geprüft 20.12.2026, ohne Abweichung; Beobachtung ausgehender Verbindungen aktiv, Durchsetzung frühestens nach 14 Tagen (Entscheid Fabian, 19.12.2026).
- [x] **P-B11-05:** Ablage, Berechtigungen, Verschlüsselung und Bereinigung von Geheimnisdateien prüfen; Inhalte nicht öffnen.
  - **Ergebnis:** Ablage, Berechtigungen und Bereinigung geprüft 20.12.2026, ohne Abweichung; Verschlüsselung des Datenträgers nicht belegt, Restrisiko angenommen bis 31.03.2027 (Fabian, 20.12.2026).
- [x] **P-B11-06:** Administrationsbereich der Identitätsverwaltung auf Schutz, Rollen, zusätzliche Faktoren und sichere Einbindung prüfen.
  - **Ergebnis:** Bestanden, 20.12.2026: Schutz gegen Durchprobieren im Verwaltungs-Realm mit der Vorlage aus #1648 eingeschaltet und nachgeprüft (Claude, Entscheid Fabian 20.12.2026); Sperren nur vorübergehend. Zweiter Faktor für das Verwaltungskonto befristet angenommen bis 31.03.2027 (Fabian, 19.12.2026).
- [x] **P-B11-07:** Deploy-Zugang und Protokollumfang gegen den freigegebenen Sollstand prüfen.
  Ergebnis: geprüft 19.12.2026, ohne Abweichung.
- [x] **P-B11-08:** Namens- und Zertifikatsverwaltung sowie Ablaufüberwachung mit dem freigegebenen Sollstand abgleichen.
  - **Ergebnis:** Geprüft 20.12.2026, ohne Abweichung: Namenszuordnung wie vorgesehen, Zertifikate gültig, Ablaufalarm eingerichtet.
- [x] **P-B11-09:** Belegung der Volumes `arbeit`, `ocr_arbeit`, `eingang` und `daten` sowie des gemeinsamen Dateisystems beobachten; Alarm bei mehr als 80 % Belegung und den Alarmweg prüfen. Benannte lokale Volumes erhalten hier keine unbelegten Quoten. Die belegten Arbeitsgrenzen gelten je Vorgang, nicht als Volumenquote: Upload bis 500 MB je Anfrage/50 MB je Datei, Scan bis 200 MiB (`archiv.scan.max-groesse`), Werkzeugdatei bis 1 GiB und insgesamt bis 4 GiB je Auftrag. `daten` wächst mit dem Archivbestand; vor festen Grössenquoten sind Volumenverbrauch und verfügbares Dateisystem zu messen. Bei der Prüfung 35-MP- und 100-Seiten-Läufe berücksichtigen; keine Daten automatisch löschen. Protokolle (Docker-Logs) wachsen auf demselben Dateisystem; Log-Rotation und Schlüssel `ulimits` lässt die Infra-Compose-Policy derzeit nicht zu (Docker-Daemon-Standard der VPS gilt), Prozessgrenzen `pids_limit` setzt die App nur für db, sftp und werkzeuge, bis die Thread-Spitze von api und kc unter Scan-Last gemessen ist.
  - **Ergebnis:** Belegung geprüft 20.12.2026, deutlich unter 80 %; Alarmschwelle 80 % im Monitoring aktiv.
- [ ] **P-B11-10:** Vor grösseren Releases mit Auswirkungen auf den Rückweg und mindestens halbjährlich den Rückweg auf einen geeigneten vorherigen Stand tatsächlich erproben. Die Prüfung folgt dem Abschnitt «Geplanter Rückweg auf einen früheren Stand» im [Rollback-Konzept](../betrieb/deploy-rollback.md) und erfolgt kontrolliert mit synthetischen Daten; der automatische Fehler-Rollback allein gilt nicht als Probe. Fehlen kompatible Stände, Voraussetzungen oder eine Freigabe, bleibt die Prüfung offen; keinen Rückweg improvisieren.
  - **Zuständig:** Fabian führt die Prüfung durch und verantwortet sie; Infra unterstützt mit Sollstand und Betriebsansichten.
  - **Erwartetes Ergebnis:** Der geplante Rückweg ist vollständig ausgeführt; die Zustands- und Funktionsprüfungen nach dem Rollback-Konzept sind erfolgreich. Abweichungen bleiben offen und werden als Befund behandelt.
  - **Nachweis:** Geschütztes Protokoll mit Datum, geprüfter Standkombination, Ergebnis der Vorbedingungen und Nachprüfungen, Abweichungen und Verantwortung; hier nur Datum und Ergebnis, keine Betriebswerte.

#### Sicherung und Wiederherstellung (B13)

- [x] **B13-P1 (P1):** Trennung des Zweitkopie-Zugangs sowie die zugehörigen Rechte und Alarme prüfen.
  - **Ergebnis:** Geprüft 18. und 20.12.2026: Löschen mit dem täglichen Zugang abgelehnt, Ausdünnen getrennt, Abholalarme eingerichtet; Schutz des Ausdünn-Zugangs laut Fabian erledigt.
- [x] **B13-P2 (P2):** Herkunft, Freigabe und Ausführungsberechtigungen des Sicherungsskripts prüfen.
  - **Ergebnis:** Geprüft 20.12.2026, ohne Abweichung: Herkunft aus dem freigegebenen Stand, Berechtigungen wie vorgesehen.
- [x] **B13-P3 (P3):** Abgleich von Artefaktart, Mandant und Prüfsumme mit unabhängigen Nachweisen prüfen.
  - **Ergebnis:** Geprüft 20.12.2026, ohne Abweichung: Prüfsummen gegen Lauf-Manifest und unabhängigen Spiegel; Zuordnung je Mandant durch die Restore-Probe bestätigt.
- [x] **B13-P4 (P4):** Nach einem Prüflauf und bei Abbruch den definierten Abbau von Arbeitsdaten und Testressourcen kontrollieren.
  - **Ergebnis:** Geprüft 17. und 20.12.2026: nach bestandenem und nach gescheitertem Lauf keine Reste.
- [x] **B13-P5 (P5):** Zugangsumfang der Probe gegen den freigegebenen Sollstand prüfen.
  - **Ergebnis:** Durch Entscheid: geprüft 20.12.2026; Zugangsumfang gemäss Entscheid Fabian vom 03.12.2026 (ADR-008), Restrisiko dort angenommen.
- [x] **B13-P6 (P6):** Unabhängige Nachweisquellen und Wiederherstellbarkeit bei Ausfall der primären Umgebung überprüfen.
  - **Ergebnis:** laut Fabian am 20.12.2026 erledigt; Nachweisart: Abruf einer Sicherung nur mit dem Notfall-Stick. Nicht durch Claude geprüft.
- [x] **B13-P7 (P7):** Aktivierung der Sicherungsüberwachung sowie Empfang und Vollständigkeit der Alarme prüfen.
  - **Ergebnis:** Durch Entscheid: Überwachung aktiv (geprüft 20.12.2026), Empfang der Meldungen zu gescheiterten Restore-Proben laut Fabian bestätigt; Sicherungsalarm nicht eigens ausgelöst, Restrisiko angenommen (Fabian, 19.12.2026).
- [x] **B13-P8 (P8):** Dokumentiertes Vorgehen für Löschungen nach Wiederherstellung und Aufbewahrung prüfen.
  - **Ergebnis:** Durch Entscheid: Verfahrensentwurf liegt vor (#1291); angenommen bis zur ersten Löschung echter Daten, bis dahin keine Löschung (Fabian, 19.12.2026).
- [x] **B13-P9 (P9):** Aufbewahrung temporärer Sicherungsartefakte kontrollieren.
  - **Ergebnis:** Geprüft 20.12.2026, ohne Abweichung: keine liegen gebliebenen Arbeitsverzeichnisse, keine unverschlüsselten oder nicht vorgesehenen Dateien im letzten Lauf.

## Staging

### Öffentliche Pfade und passive Baseline

**Zuständig:** Fabian; Infra liefert die freigegebene Routenliste. **Anforderung:**
Spec 13, 5.3, 6.1; Spec 01, 16.4, 16.28.
**Ansicht / Ablauf:** Die Zusatzprüfung ausführen und ihren Status und die Zähler auswerten.
Anschliessend die Routenliste in der geschützten Traefik-Ansicht mit den
freigegebenen Routen und dem Nachweis der nicht öffentlichen Pfade vergleichen. Fabian
führt danach im genehmigten Wartungsfenster die Schritte in
`docs/betrieb/zap-baseline-staging.md` selbst aus; dort stehen Vorbereitung, Aufruf,
Abbruch und Auswertung. Fehlende Freigabe, fehlender Bericht oder nicht abschliessend
bewertete Meldungen bedeuten offen. **Nachweis:** Anzahl geprüfter Routen und
aggregierte ZAP-Zähler; Befunde nur in der oben genannten Kurzform.

- [x] **Prüfschritt S01:** Die freigegebenen öffentlichen Routen gegen die Konfiguration prüfen
  und die passive ZAP-Baseline für Staging nach
  `docs/betrieb/zap-baseline-staging.md` im genehmigten Wartungsfenster ausführen.
  Keine Zugangsdaten verwenden und keinen aktiven Scan starten.
- **Prüfmittel:** Traefik-Routen und freigegebene Staging-Ansicht; Anleitung zur
  ZAP-Baseline und Nachweisdatei `docs/abnahme/zap-regeln.tsv`. Berichte und Logs
  geschützt ausserhalb aller Repositorys ablegen.
- **Erwartetes Ergebnis:** Öffentlich erreichbar sind nur die vorgesehenen App- und
  Anmeldepfade sowie der schlanke Health-Pfad; Admin-Konsole, Detail-Health und Kennzahlen
  sind nicht öffentlich. Die Antworten tragen die freigegebenen Sicherheitsheader und
  Fehlerseiten enthalten keine internen Details. Der passive Lauf ist vollständig; Befunde werden nach dem
  Security-Review-Verfahren aufgenommen. Im Repository nur aggregierte Zähler, keine
  Zieladresse, IDs, Antworten oder Zugangsdaten festhalten.
- **Teilergebnis 16.12.2026 (Claude im ausdrücklichen Einzelauftrag von Fabian):** Passive
  Baseline vollständig, Status 2: 63 Regeln bestanden, 0 FAIL, 5 WARN. Meldungen und Bewertung im
  [Review-Bericht](review-2026-12.md#dynamische-prüfung). Geprüft wurde nur die App-Adresse, unangemeldet.
  Zusätzlich 15 Pfade von App und Anmeldedienst ohne Anmeldung abgefragt: 2 öffentlich wie vorgesehen,
  13 mit 401 oder 404, darunter Admin-Konsole, Detail-Health und Kennzahlen.
  Der damals noch offene Vergleich der Routenliste und die Prüfung der Sicherheitsheader am
  Anmeldedienst wurden am 20.12.2026 abgeschlossen.
- **Ergebnis:** Bestanden, 20.12.2026: Wortlaut der Routen gleich der freigegebenen Liste,
  Sicherheitsheader am Anmeldedienst vorhanden; passive Baseline vom 16.12.2026 vollständig und bewertet.

## E-Mail-Eingang

### Zulassungsliste

**Zuständig:** Fabian, Infra für die Mailserver-Ansicht. **Anforderung:** Spec 02, 1.2,
1.4; Spec 13, 6.1.
**Ansicht / Ablauf:** In der geschützten Mandantenkonfiguration die Zulassungsliste
öffnen, alle Einträge zählen und einzeln gegen den geschützten Eigentumsnachweis der
jeweiligen Domain vergleichen. Keine Adresse kopieren. Fehlt ein Nachweis, bleibt der
Eintrag offen. **Nachweis:** Anzahl Einträge und Anzahl ohne Nachweis.

- [x] **Prüfschritt E01:** Die Zulassungsliste des E-Mail-Eingangs prüfen und für jede
  eingetragene Adresse belegen, dass ihre Domain dem eigenen Unternehmen gehört.
- **Prüfmittel:** Geschützte Konfigurationsansicht und geeigneter Nachweis der
  Domainzugehörigkeit. Adressen und Nachweise nicht in dieses Repository übernehmen.
- **Erwartetes Ergebnis:** Die Liste enthält ausschliesslich Adressen eigener Domains. Der
  Nachweis belegt die Domainzugehörigkeit, nicht die Identität einer Person oder die
  Echtheit einer einzelnen Nachricht.
- **Ergebnis:** Geprüft 20.12.2026: nur eigene Domains, mit einer von Fabian am 19.12.2026 angenommenen Ausnahme.

### DMARC-Kopf vor Aktivierung

**Zuständig:** Fabian, Infra für den eigenen Mailserver. **Anforderung:** Spec 02, 1.4.
**Ansicht / Ablauf:** Infra zeigt in der geschützten Mailserver-Konfiguration, wo der
Server den obersten Authentisierungskopf ergänzt. Fabian öffnet die vollständigen
Kopfzeilen einer kontrollierten synthetischen Testmail in der geschützten Ansicht,
vergleicht ausschliesslich den obersten Kopf mit der Serverkonfiguration und prüft dessen
Herkunft. Bei fehlendem Herkunftsnachweis `archiv.mail.authserv-id` nicht setzen.
**Nachweis:** Anzahl geprüfter Testmails und Abweichungen.

- [x] **Prüfschritt E02:** Vor dem Setzen von `archiv.mail.authserv-id` eine kontrollierte
  Testmail anhand ihrer vollständigen Kopfzeilen und der Konfiguration des eigenen
  Mailservers prüfen. Keine Mailinhalte oder Kopfzeilen im Repository festhalten.
- **Prüfmittel:** Geschützte Ansicht der Testmail und Konfigurationsansicht des eigenen
  Mailservers.
- **Erwartetes Ergebnis:** Der eigene Mailserver schreibt im obersten
  `Authentication-Results`-Kopf ein eigenes DMARC-Ergebnis mit einer festen ID. Es ist
  belegt, dass die ID und das Ergebnis vom eigenen Mailserver stammen und nicht aus einem
  tiefer liegenden, mitgelieferten Kopf übernommen werden. Erst danach wird die
  `authserv-id` gesetzt.
- **Ergebnis:** Bestanden 18.12.2026 (Testmail); Kennung des eigenen Mailservers gesetzt, geprüft 20.12.2026.

### Anbieterformat und Quarantäne

**Zuständig:** Fabian, Infra. **Anforderung:** Spec 02, 1.4.
**Ansicht / Ablauf:** Anbieterformat und unterstützten Parser anhand der geschützten
Konfiguration und `.kiro/specs/02-abgleich-chat/design.md` vergleichen. Nur in einer
freigegebenen Testumgebung mit synthetischen Nachrichten die vier genannten Fälle
kontrolliert zustellen und danach Quarantäne und fehlende Erfassung in den geschützten
Ansichten prüfen. Existiert kein freigegebener Testweg, offen lassen; keine produktiven
Mails verändern. **Nachweis:** Anzahl geprüfter Fälle und Abweichungen.

- [x] **Prüfschritt E03:** Das tatsächlich verwendete Format des obersten
  `Authentication-Results`-Kopfs mit dem vom Archiv unterstützten Format vergleichen.
  Kontrolliert prüfen, wie der Mail-Eingang auf einen fehlenden, fremden, mehrdeutigen oder
  nicht lesbaren Kopf reagiert.
- **Prüfmittel:** Geschützte Ansicht der Testmail, dokumentierte Parser-Konfiguration und
  kontrollierter Verarbeitungslauf mit synthetischem Inhalt.
- **Erwartetes Ergebnis:** Das Archiv wertet nur das Ergebnis des eigenen Mailservers aus.
  Kann es den Kopf nicht sicher lesen oder fehlt er, wird die Nachricht in Quarantäne
  verschoben und nicht als zugelassen verarbeitet.
- **Ergebnis:** Bestanden: vier Fehlerfälle durch automatische Tests, echtes Format durch Testmails vom 18.12.2026 belegt.

### Herkunftsnachweis in `mail_eingang`

**Zuständig:** Fabian, Infra. **Anforderung:** Spec 02, 1.4; Spec 13, 6.1.
**Ansicht / Ablauf:** In einer freigegebenen Testumgebung eine synthetische Nachricht
prüfen; die vier genannten Felder vor und nach einer kontrollierten Statusänderung in
einer geschützten Nur-Lese-Ansicht vergleichen. Keine Werte oder vollständigen Zeilen
ausgeben. Ohne freigegebenen Testweg oder Vorher-Nachher-Nachweis offen lassen.
**Nachweis:** Anzahl verglichener Felder und Abweichungen.

- [x] **Prüfschritt E04:** Bei einer kontrollierten Testmail prüfen, dass der Herkunftsnachweis
  in `mail_eingang` gespeichert wird und bei einer späteren Statusänderung nicht
  überschrieben wird. Nur Vorhandensein und erlaubte Ergebnis-Kategorie prüfen, keine
  Absenderadresse oder vollständigen Kopfzeilen ausgeben.
- **Prüfmittel:** Geschützte, lesende Ansicht des Eintrags und kontrollierter Quarantäne-
  beziehungsweise Verarbeitungslauf; technische Grundlage in
  `.kiro/specs/02-abgleich-chat/design.md`.
- **Erwartetes Ergebnis:** `absender_bestaetigt`, `absender_pruefung_grund`, `authserv_id`
  und `dmarc_ergebnis` sind vorhanden und diese Prüfdaten bleiben unverändert. Logs und
  Nachweise enthalten keine Absender, Betreffzeilen oder Inhalte.
- **Ergebnis:** Bestanden 20.12.2026: Prüfdaten gespeichert, Änderungsschutz in beiden Mandanten aktiv und durch Test belegt; kein Vorher-Nachher-Vergleich an einer echten Mail.
