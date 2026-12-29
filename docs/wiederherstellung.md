# Wiederherstellung

## Reihenfolge im Ernstfall

1. Vorfall protokollieren und den vorhandenen Ist-Zustand einschliesslich beschädigter oder unvollständiger Daten
   unverändert aufbewahren. Noch nichts überschreiben oder ausdünnen.
2. Notfallkontakt informieren und neue Eingänge sowie Schreibvorgänge nach dem freigegebenen Stilllegungsverfahren
   anhalten lassen; Sicherungsstände unverändert bewahren.
3. Sicherungsstand aus dem freigegebenen Weg beziehen und Herkunft, vollständige Kette, Manifestnachweis,
   Prüfsummen sowie Registerzuordnung unabhängig prüfen. Ziel und Deploy-Übergang nur nach freigegebenem Verfahren
   vorbereiten. Fehlt ein abgeschottetes Ziel, ein unabhängiger Registerabgleich oder der produktive Sperrabgleich,
   stoppen und eskalieren; nicht improvisieren. Eine erfolgreiche Workflow-Anzeige genügt nicht. Lokale Übungen
   verwenden nur synthetische Daten und sind kein Produktionsnachweis.
4. Datenbanken und Realm immer in einem getrennten, neuen Ziel mit leeren Datenbanken wiederherstellen. Einen Dump
   ausschliesslich in eine leere Datenbank einspielen, nie in eine bestehende; bestehende Realms nicht überschreiben.
   Erst danach den Bucket behandeln: Bei intaktem Bucket diesen unverändert lassen; bei verlorenem Bucket die
   vollständige Kette mit Inventar in einem neuen, leeren Ziel mit Versionierung und Object Lock wiederherstellen,
   ohne `--kappen`. Weder Teilstände fortsetzen noch Produktionsdaten mit einer lokalen Übung oder einem regulären
   Deploy überschreiben.
5. Vor der ersten Übernahme alle Mandanten im Trockenlauf prüfen und anhand der Tagesausgaben je Mandant die
   abweichungsfreien Anfangstage bestimmen. Diese Tage für alle Mandanten mit dem normalen Manifestlauf festhalten:
   App beziehungsweise Worker dafür vorübergehend starten, den Lauf abwarten und vor der ersten Übernahme wieder
   anhalten. Eingänge und Nutzerzugriffe dabei geschlossen halten.
   Der erwartete Abbruch am ersten abweichenden Tag markiert das Ende der Anfangstage; andere Fehler sind zu klären.
   Danach für jeden Mandanten den letzten Datenbank-Manifesttag neu ermitteln; dieser aktualisierte Stand gilt für
   dessen erste Übernahme.
6. Für jeden `archiv manifest wiederherstellen`-Aufruf zuerst `--trockenlauf` ausführen und die Tagesausgabe prüfen.
   Gemeldeten Datenverlust oder Abweichungen je Tag mit Dokument-IDs, Soll und Ist im Vorfallprotokoll festhalten
   und prüfen, ob ein neuerer Sicherungsstand den Verlust vermeidet. Falls ja, nicht übernehmen, sondern mit diesem
   Stand ab Schritt 3 in einem neuen, leeren Ziel beginnen. Sonst erst weiterfahren, wenn die Ursache bekannt ist und
   der Inhaber (nicht erreichbar: der Notfallkontakt) die Übernahme im Protokoll freigegeben hat; das Programm fragt nicht nach.
   Bei Ablehnung, unvollständigem Tag, technischem Fehler oder ungeklärtem Befund stoppen und klären.
7. Nach geprüftem Trockenlauf denselben Aufruf mit `--uebernehmen` ausführen; höchstens sieben Tage je Aufruf.
   Schritte 6 und 7 je Aufruf wiederholen. Ab der ersten Übernahme für alle Teilaufrufe desselben Mandanten
   denselben ursprünglichen `--stand` verwenden und mit dem unmittelbar nächsten Tag fortfahren.
   Zwischen Teilaufrufen keinen normalen Manifestlauf starten;
   App und Worker angehalten lassen. `--neue-wiederherstellung` nur bei einem neuen Restore aus einem Dump verwenden,
   der nach einer früheren Übernahme erstellt wurde.
8. Nach allen Teilaufrufen aller Mandanten Dienste starten; bei älterer wiederhergestellter Zugangs-Version die API
   neu starten. Den vorgesehenen Prüflauf je Mandant ausführen sowie Register, Bestand, Sperren, Zeitstempel und spätere
   Löschfolgen prüfen.
9. Anmeldung, Dokumentzahlen, Beispieldokumente, Zusatzdienste, Alarmierung, Sicherung und Überwachung ebenfalls
   prüfen. Nur den freigegebenen Deploy-Workflow mit gültigem CI-Nachweis verwenden; bei Fehler oder fehlender
   Health-Prüfung Zugriffe geschlossen halten. Erst nach dokumentierter Prüfung aller Voraussetzungen und
   ausdrücklicher Freigabe Produktionszugriffe öffnen; Details stehen unter [Reihenfolge](#reihenfolge) und
   [Manifest-Abgleich bei intaktem Bucket](#manifest-abgleich-bei-intaktem-bucket).

Diese Anleitung ist für den produktiven Ablauf erst teilweise freigegeben.
Bis zum Abschluss der Wiederherstellung und Freigabe nicht in Produktion fortfahren.

## Welcher Fall?

| Fall | Abschnitt | Wer |
| --- | --- | --- |
| Der Server muss ersetzt werden | [Wiederaufbau auf einer neuen VPS](#wiederaufbau-auf-einer-neuen-vps) | Notfallkontakt mit Infrastrukturhilfe |
| Sicherung aus der Zweitkopie holen | [Zweitkopie auf einem Mac abrufen](#zweitkopie-auf-einem-mac-abrufen) | Notfallkontakt mit fachkundiger Hilfe |
| Daten und Dateien einspielen | [Reihenfolge](#reihenfolge) | Fachkundige Betriebshilfe |
| Nach der Wiederherstellung prüfen | [Prüflauf von Hand](betrieb/prueflauf-von-hand.md) | Fachkundige Betriebshilfe, je Mandant |
| Eine getrennte Restore-Probe prüfen | [Sperrprüfung](#sperrprüfung-der-restore-probe) und [Prüflauf der Restore-Probe](#prüflauf-der-restore-probe) | Betrieb |

Eine VPS ist ein gemieteter Server. Ein Bucket ist der Speicher für die Dateien; ein Snapshot ist ein
gesicherter Stand. Ein Manifest hält Prüfsummen und Nachweise fest, ein Dump ist eine Sicherung der
Datenbank. Eine Prüfsumme ist ein digitaler Fingerabdruck einer Datei; der Prüflauf vergleicht die
gespeicherten Dateien mit ihren Nachweisen. Ein Mandant ist ein getrennter Datenbereich. «Restore» bedeutet
Wiederherstellung; ein Exit-Code zeigt an, ob ein Befehl erfolgreich war. Bei unklaren Schritten die
bezeichnete Hilfe beiziehen und nicht improvisieren.

Stufe B ist der Produktivbetrieb auf derselben VPS wie Stufe A; die Restore-Probe läuft getrennt auf dieser VPS.
Das Go für echte Belege vom 21.12.2026 ist kein Nachweis eines Wiederaufbaus auf einer neuen VPS.
Diese Anleitung beschreibt den Weg; ein vollständiger durchgespielter Wiederaufbau ist damit nicht belegt.

## Voraussetzungen

Wiederherstellungen erfolgen zuerst in einer getrennten Testumgebung. Die benötigten Schlüssel werden aus den
Notfallunterlagen bezogen und geschützt bereitgestellt; Geheimnisse gehören weder in Befehle noch in Protokolle.
Das Sicherungsmaterial wird nur über den freigegebenen Sicherungsweg bereitgestellt.

In Stufe A sind ausschliesslich synthetische oder anonymisierte Testdaten zulässig. Die Sicherung dient dort nur als
Funktionstest; die Aufbewahrung nach Req 16.2 gilt erst ab Stufe B (Req 16.19).

## Wiederaufbau auf einer neuen VPS

**Anlass und Verantwortung:** Der im privaten Notfallformular bezeichnete Notfallkontakt übernimmt den Ablauf,
verwendet den dort verwahrten Notfallsatz und führt die Schritte aus. Über Wiederanlauf und Betriebsfreigabe
entscheidet der Inhaber; ist er nicht erreichbar, entscheidet der Notfallkontakt (entschieden von Fabian am 29.12.2026).
Das gilt für jede Freigabe in dieser Anleitung. Der Ablauf setzt die Erreichbarkeit des Inhabers nicht voraus;
im Protokoll festhalten, wer entschieden hat und wie der Inhaber zu erreichen versucht wurde.
Die Zielzeit beträgt **einen Arbeitstag** ab Entscheid bis Health UP mit den Daten der letzten Sicherung
(Spec 01, Req 16.31); sie ist ein Ziel, kein gemessener Nachweis. Die neue VPS ist ein Ersatz im Notfall, keine
Änderung des regulären Plattformentscheids
([ADR-020](adr/ADR-020-produktiv-auf-bestehender-vps.md)).

Die Schritte sind für den Notfallkontakt geschrieben. Bezeichnungen, Adressen, Konten und Zugangswerte kommen
ausschliesslich aus den Feldern des privaten [Notfallformulars](notfall/notfallunterlagen.md) und den dort
bezeichneten Anbieteroberflächen; sie werden nicht in dieses Repository übertragen. Befehle mit `<…>` sind
Vorlagen: vor dem Ausführen die Platzhalter durch Werte aus diesen privaten Unterlagen ersetzen. Ausgabe,
Exit-Code und Ergebnis mit Datum und Lauf-ID protokollieren, nie mit Werten oder Dokumentinhalten.

**Nachweisstand und Fristen:** Fabian entschied am 20.12.2026, dass die lokale Probe für das Go genügt;
der Weg für echte Daten auf eine neue VPS ist bis 31.01.2027 zu beschreiben und die Probe auf einer
echten neuen VPS bis 31.03.2027 durchzuführen. Die
[lokale Generalprobe](abnahme/restore-probe-nachweise.md#lokale-generalprobe-314-synthetische-daten)
vom 20.12. belegt mit synthetischen Daten und Probe-Einstellungen Export, isoliertes Einspielen von
Datenbanken, Realm und Bucket-Ketten, Manifestprüfung, Anmeldung und Dokumentöffnung. Sie belegt weder
den hier beschriebenen Abruf echter Daten noch produktive Sperren, neue VPS, Workflow-Deploy oder Zielzeit.
Die gesondert dokumentierte Restore-Probe aus der Zweitkopie am 20.12. fand nicht auf einer neuen VPS statt.
Die noch ausstehende neue-VPS-Probe muss insbesondere diese Übergänge und die Dauer ab Entscheid bis
Health UP mit dem gewählten Sicherungsstand belegen; Health allein ist keine Betriebsfreigabe.

**Sperren:** Für einen produktiven Restore fehlen ein freigegebener Einstieg für ein abgeschottetes
Wiederherstellungsziel samt Übergang zum Deploy, ein freigegebener vollständiger produktiver
Sperrabgleich und ein geprüftes Werkzeug für den unabhängigen Registerabgleich mit einem späteren
Datenbankstand. Die Aufgaben sind in
[Spec 01, 31.16 und 31.17](../.kiro/specs/01-archiv-kern/tasks.md) vorgeschlagen.
Die folgenden Schritte beschreiben auch das Vorgehen nach deren Bereitstellung, sind aber keine
Behauptung, dass diese Werkzeuge bereits existieren. Fehlt eine Voraussetzung, stoppen; nicht
improvisieren und nicht freigeben.

1. **Notfall eröffnen und Zugang prüfen – Notfallkontakt.** Nichts am Bestand ändern und neue Eingänge
   anhalten lassen. Das Formular mit der Inventarliste öffnen und sicherstellen, dass der versiegelte Satz,
   ein benannter Ersatzkontakt und die Zugänge für Infrastruktur, Deploy, Speicher und Zweitkopie verfügbar
   sind. **Befehl:** keiner; das ist eine physische Übergabe. **Danach:** alle benötigten Felder sind auffindbar
   und die Identität des Notfallkontakts ist geklärt. **Abweichung:** Bei fehlendem oder nur über eine nicht
   erreichbare Person erhältlichem Zugang stoppen; über den im privaten Formular bezeichneten Ersatzkontakt
   eskalieren. Keine Schlüssel oder Zugangswerte in ein Ticket kopieren.
2. **VPS und Grundsystem – Notfallkontakt mit Infrastrukturhilfe.** Im vorgesehenen Anbieterportal eine
   Ersatz-VPS bereitstellen und das private Infra-Repository gemäss dessen README «Einrichten» verwenden.
   Die dort dokumentierten `bootstrap.sh` und `einrichten.sh` sind Infrastrukturwerkzeuge, keine
   App-Repository-Befehle. **Befehl:** exakt nach der freigegebenen privaten Infrastruktur-Anleitung; hier
   bewusst nicht wiederholt, weil sie Zugangswerte und Serverbetrieb betrifft. **Danach:** Infrastruktur-
   Anleitung meldet Erfolg; deren dokumentierte Prüfungen zu Grundsystem, Proxy, Firewall, Deploy-Zugang,
   Netz und Ressourcen bestehen. **Abweichung:** Nicht auf gut Glück nochmals ausführen und keine eigenen
   Serverbefehle ableiten; am letzten dokumentierten Prüfschritt stoppen und die bezeichnete
   Infrastrukturhilfe beiziehen. Ein vollständiger Laienablauf ist hier nicht belegt.
3. **DNS und Zertifikate – Notfallkontakt mit Infrastrukturhilfe.** DNS-Einträge im geschützten
   Anbieterportal gemäss privater Infrastruktur-Anleitung auf den Ersatz richten. **Befehl:** keiner für das
   Anbieterportal; es ist keine repo-eigene DNS- oder Zertifikats-CLI dokumentiert. **Danach:** die
   dokumentierte Infra-Prüfung bestätigt die vorgesehenen DNS-Ziele und der Proxy weist gültige Zertifikate
   für App und Anmeldung aus. **Abweichung:** Einträge nicht raten oder weitere Namen hinzufügen; DNS- und
   Zertifikatsfreigabe zurückstellen und Infrastrukturhilfe einschalten. Das tatsächlich eingerichtete
   Archiv-Proxy-Netz vor Freigabe mit `ARCHIV_VERTRAUENSWUERDIGE_PROXY_NETZE` im Deploy vergleichen. Auf
   der Ziel-VPS nach Anmeldung über den im privaten Formular festgehaltenen Admin-Zugang:

   ```sh
   sudo docker network inspect --format '{{range .IPAM.Config}}{{println .Subnet}}{{end}}' web-archiv
   ```

   **Danach:** Exit `0` und das angezeigte Netz entspricht exakt der Deploy-Einstellung.
   **Abweichung:** Bei fehlendem Netz, mehreren nicht erklärten Netzen oder Abweichung stoppen; Netzwerte
   nur im privaten Formular und der Deploy-Einstellung führen. Quelle: `deploy/infomaniak/compose.yml`,
   [Vorflug](betrieb/vorflug.md).
4. **Deploy-Voraussetzungen – Notfallkontakt.** Deploy-Ziel und vertrauenswürdige Identität anhand der
   privaten Notfallunterlagen in der vorgesehenen GitHub-Umgebung eintragen; bestehende Schlüssel nicht
   rotieren und keine neuen Ersatzschlüssel für vorhandene verschlüsselte Daten verwenden.
   Stammt der Sicherungsstand aus der Zeit vor einem Wechsel des Datenschlüssels, gilt der damalige Schlüssel mit
   seiner Version. Bei einem unterbrochenen Wechsel können zwei Schlüsselversionen erforderlich sein.
   Voraussetzung auf dem Mac: ein lokaler Klon dieses Repos mit freigegebenem Stand, `git`, `python3` und
   `gh`, angemeldet mit Rechten zum Lesen der Secret-Namen und Variablen des Repos und seiner Deploy-Umgebung.
   Im Klon ausführen:

   ```sh
   tools/wechsel/vorflug.sh --repo Urinet-ch/dokumentenmanagement
   ```

   **Danach:** Exit `0`; alle Pflichtfelder sind `OK`, optionale Hinweise sind verstanden.
   **Abweichung:** Bei Exit `1` oder `2`, einem `FEHLT` oder nicht verstandenen Hinweis nicht deployen;
   zuerst den bezeichneten Zugang beziehungsweise das Feld korrigieren. Geheimnisse bleiben in der
   vorgesehenen Secret-Verwaltung. Der Vorflug prüft weder die Richtigkeit des neuen Deploy-Ziels noch der
   Host-Identität und kann auch bei alten Werten Exit `0` liefern. Diese sowie das tatsächlich eingerichtete
   Proxy-Netz separat mit den privaten Angaben und der neuen VPS vergleichen. Quellen: [Vorflug](betrieb/vorflug.md),
   [Deploy-Environment](betrieb/deploy-environment.md) und
   [Schlüsselrotation](geheimnisse-rotieren.md).
5. **Abgeschottetes Ziel lokal üben – fachkundige Hilfe.** Die folgenden Befehle laufen ausschliesslich
   auf einem Mac mit synthetischen Daten. Sie stellen Datenbanken, Realm und Buckets in einem eigenen
   isolierten Übungsprojekt wieder her und prüfen die gestartete Übungs-API. Das Ziel verwendet
   `deploy/backup/restore-uebung-ziel.yml`, Wegwerf-Zugänge und Probe-Einstellungen; es ist kein
   produktiver Zielstand. Voraussetzungen und Grenzen stehen in der
   [lokalen Wiederherstellungsübung](betrieb/restore-uebung.md).

   1. **Vorbereiten:** Docker, Compose, Maven, Java, Python 3, OpenSSL, `age`, `age-keygen`, `curl`, `tar`
      und `jq` sowie die lokal vorhandenen
      Images gemäss Übungsanleitung prüfen. Einen neuen geschützten Ordner und darin `tmp` anlegen;
      `DATEN` auf dessen absoluten Pfad setzen. Einen neuen Projektnamen und zwei bisher nicht belegte
      Image-Tags wählen:

      ```sh
      DATEN='<absoluter Pfad zu einem neuen Ordner>'
      test ! -e "$DATEN" && mkdir -p "$DATEN/tmp"
      ```

      **Prüfpunkt:** Alle Voraussetzungen sind vorhanden; fehlt ein Image, als Vorbedingungslücke
      festhalten und nicht fortfahren.
   2. **Synthetische Sicherung erzeugen:** Im Repository die Werte in spitzen Klammern durch den neuen
      Projektnamen und die beiden neuen Image-Tags ersetzen und ausführen:

      ```sh
      ARCHIV_RESTORE_MANDANTEN='urinet vhf-gsk' \
      TMPDIR="$DATEN/tmp" \
      ARCHIV_RESTORE_PROBE_EXPORT_DIR="$DATEN/quelle" \
      ARCHIV_RESTORE_UEBUNG_PROJEKT='<projektname>' \
      ARCHIV_RESTORE_PROBE_API_IMAGE='<neues-api-image-tag>' \
      ARCHIV_RESTORE_PROBE_KEYCLOAK_IMAGE='<neues-keycloak-image-tag>' \
      bash deploy/backup/restore-uebung-lokal.sh
      ```

      **Prüfpunkt:** Exit `0` und «Fixture-Erzeugung für den lokalen Ende-zu-Ende-Lauf abgeschlossen»;
      `quelle/lauf`, `quelle/klartext` und `quelle/images` sind vorhanden. Bei Fehler nicht fortfahren.
   3. **Ziel vorbereiten:** Denselben Projektnamen einsetzen; das Arbeitsverzeichnis ist noch nicht
      vorhanden.

      ```sh
      PROJEKT='<projektname>'
      ARBEIT="$DATEN/arbeit"
      ARCHIV_RESTORE_UEBUNG_PROJEKT="$PROJEKT" bash tools/restore_uebung.sh vorbereiten "$ARBEIT" "$DATEN/quelle/lauf" "$DATEN/quelle/klartext" A
      ```

      **Prüfpunkt:** Exit `0` und «Vorbereitung abgeschlossen.»; das Skript prüft Sammlung, Images und
      Abschottung. Bei Fehler nicht einspielen.
   4. **Einspielen:**

      ```sh
      ARCHIV_RESTORE_UEBUNG_PROJEKT="$PROJEKT" bash tools/restore_uebung.sh einspielen "$ARBEIT"
      ```

      **Prüfpunkt:** Exit `0` und «Einspielen abgeschlossen; die gesonderte Prüfung steht noch aus.»
      Bei Fehler nicht prüfen, sondern gemäss Übungsanleitung aufräumen und die Ursache klären.
   5. **Prüfen und aufräumen:** Am selben Tag prüfen; nur bei Exit `0` und `BESTANDEN` ist die lokale
      Übung bestanden. Nach erfolgreicher Vorbereitung das eigene Projekt aufräumen, auch wenn Einspielen
      oder Prüfung fehlschlägt:

      ```sh
      ARCHIV_RESTORE_UEBUNG_PROJEKT="$PROJEKT" bash tools/restore_uebung.sh pruefen "$ARBEIT"
      ARCHIV_RESTORE_UEBUNG_PROJEKT="$PROJEKT" bash tools/restore_uebung.sh aufraeumen "$ARBEIT"
      ```

      **Prüfpunkt:** Die Prüfung meldet `BESTANDEN`; das Aufräumen meldet «Übungsdaten entfernt.»
      Ein Fehler oder eine unterbrochene Vorbereitung wird nach der Übungsanleitung behandelt.

   **Grenze:** Der Abruf aus der Zweitkopie, die Einrichtung und Abschottung auf einer neuen VPS, der
   produktive Restore und der Übergang zum freigegebenen Workflow-Deploy sind damit nicht geprobt.
   Es gibt keinen freigegebenen Workflow-Eingang für diesen Übergang. Für Produktivdaten hier stoppen
   und fachkundige Hilfe beiziehen; weder den regulären Deploy als Restore-Ersatz auslösen noch Compose
   von Hand auf einer VPS starten. Nach Bereitstellung des freigegebenen Produktionswegs folgen die
   weiteren Schritte; bis dahin keine Freigabe zur Fortsetzung. Ergebnis der lokalen Übung:
   [Restore-Nachweise](abnahme/restore-probe-nachweise.md).
6. **Sicherungsstand beziehen – Notfallkontakt, abhängig vom Ausfallort.** Ist die ursprüngliche VPS noch
   verfügbar, kann der archivierte VPS-Abrufweg die dort vollständigen Läufe auflisten und ein Laufarchiv
   ausgeben. **Befehle** (privaten Abholschlüssel, Ziel und Lauf-ID ausschliesslich aus dem privaten
   Formular einsetzen):

   ```sh
   ssh -i <privater-Abholschluessel> -o StrictHostKeyChecking=yes \
     -o UserKnownHostsFile=<Datei-mit-vertrauter-Hostidentitaet> <Abhol-Ziel> archiv liste
   ssh -i <privater-Abholschluessel> -o StrictHostKeyChecking=yes \
     -o UserKnownHostsFile=<Datei-mit-vertrauter-Hostidentitaet> <Abhol-Ziel> archiv <lauf-id> > <geschuetztes-laufarchiv>
   ```

   **Danach:** `archiv liste` enthält den vollständigen Lauf; der Abruf endet mit Exit `0` und liefert das
   Laufarchiv. **Abweichung:** leere Liste, nicht vollständiger Lauf oder anderer Exit-Code bedeutet
   abbrechen. Vor dem Abholfenster verweigert das Gate die Abfrage. Ist der jüngste vollständige Lauf
   nicht vom aktuellen Tag, liefert die Liste auch bei älteren vorhandenen Läufen leer und Exit `0`; ein
   Abruf älterer Läufe wird dann ebenfalls abgelehnt. Das ist ein Abruf vom ursprünglichen VPS, keine
   Zweitkopie. Falls er nicht möglich ist, den unten beschriebenen Zweitkopie-Abruf verwenden. Die
   Host-Identität stammt aus dem Feld im privaten Formular; unbekannte Identitäten nicht bestätigen.
   Quelle: Infra-Sicherungsgate und Maintenance-Repository, Verzeichnis `scripts`, Datei `lib.sh`.
7. **Lauf nachweisen und Chiffrate prüfen – nur bei vorhandenem Laufarchiv.** Im geschützten
   Arbeitsverzeichnis das vollständige Archiv entpacken; das Ziel darf nicht öffentlich zugänglich sein.
   **Befehle:**

   ```sh
   mkdir -m 700 <geschuetztes-laufverzeichnis>
   tar -tzf <geschuetztes-laufarchiv>
   tar -xzf <geschuetztes-laufarchiv> -C <geschuetztes-laufverzeichnis> --no-same-owner
   cd <geschuetztes-laufverzeichnis>/<lauf-id>
   sha256sum --strict --check SHA256SUMS
   ```

   Vor dem Entpacken die Dateiliste prüfen; bei unerwarteten Pfaden oder Dateien stoppen. Danach das Archiv
   ausschliesslich in das neu erstellte geschützte Verzeichnis entpacken. Der `cd`-Pfad ist das extrahierte
   Unterverzeichnis mit der Lauf-ID. Falls `sha256sum` fehlt, lautet
   die im Restore-Skript unterstützte Alternative `shasum -a 256 --strict -c SHA256SUMS`. **Danach:**
   Archiv enthält `FERTIG`, `LAUF-MANIFEST` und `SHA256SUMS`; alle Summen enden mit `OK`. Das
   Lauf-Manifest nennt alle benötigten Chiffrat-Summen. Frühere Bucket-Zuwächse sind im aktuellen
   Laufverzeichnis normalerweise nicht enthalten: Sie müssen aus ihren eigenen Läufen oder aus der Zweitkopie
   geholt und nach «Prüfsummen prüfen und Artefakte entschlüsseln» unten zugeordnet werden. Die lokale
   Aufbewahrung der VPS ist konfigurierbar und beträgt standardmässig drei Tage; die vollständige Kette
   kann darum nur in der Zweitkopie vorliegen. **Abweichung:** bei fehlender Datei des aktuellen Laufs,
   fehlendem `FERTIG`, unklarer Zuordnung oder einer
   falschen Prüfsumme sofort stoppen; nicht entschlüsseln und keine Sicherung freigeben. Die in dieser
   Anleitung beschriebenen Prüfsummen belegen noch nicht unabhängig die Signatur der Manifeste.
8. **Bucket-Zustand feststellen und Manifest prüfen – fachkundige Hilfe.** Voraussetzung: Lauf und
   vollständige Kette sind nach Schritt 7 und gegebenenfalls «Zweitkopie auf einem Mac abrufen» geprüft;
   ein unabhängig bereitgestelltes, signiertes Manifest deckt die zu prüfenden Chiffrate ab. Bei
   intaktem, erreichbarem Bucket diesen unverändert lassen und die Manifeste wie unten prüfen. Bei
   verlorenem Bucket die unabhängig gesicherte Manifestquelle verwenden; ein neues Ziel ersetzt diesen
   Herkunftsnachweis nicht. Fehlt eine solche Quelle oder der freigegebene Prüfweg, stoppen: Eine
   Prüfsumme allein genügt nicht.

   Das App-Kommando unterstützt
   ausdrücklich den Betrieb ohne Datenbank und benötigt dann einen Mandantencode. Auf einem freigegebenen,
   abgeschotteten Ziel, per Admin-SSH auf der Ziel-VPS, mit dem gewählten Compose-Stand und den geschützten
   Schlüsseln aus dem privaten Formular ([Admin-Kommandos](../README.md#admin-kommandos-auf-der-vps)):

   ```sh
   sudo docker compose --project-directory <compose-verzeichnis> -f <bereitgestellte-compose-datei> -f /srv/etc/archiv-compose-run.yml run --rm --no-deps -T \
     -l traefik.enable=false api sh -c \
     'exec java ${JAVA_OPTS_APPEND:-} -jar /deployments/quarkus-run.jar "$@"' \
     archiv manifest pruefen <datum-JJJJ-MM-TT> --mandant <code> --ohne-datenbank
   ```

   Für einen Zeitraum kann unmittelbar nach dem Startdatum ein Enddatum ergänzt werden. **Danach:** Exit
   `0`, `Ergebnis: gültig` und für jeden geprüften Tag ein Manifest ohne Fehler. **Abweichung:** Exit `1`,
   `2` oder `3`, fehlende Tage oder ein nicht verstandener Befund sperren die Wiederherstellung.
   `--ohne-datenbank` prüft Signatur und Zeitstempel aus der Ablage, nicht gegen die im Dump
   festgehaltenen Datenbankmanifeste. Der Befehl ist im App-Quelltext und in
   [Manifest-Schlüssel](manifest-schluessel.md) belegt. Ältere Manifeste ohne die später ergänzten Protokollwurzeln
   bleiben signaturprüfbar. Bei der Wiederherstellung fehlender Datenbankeinträge werden für ein solches altes
   Manifest nur die vier bisherigen Protokolltabellen abgeglichen. Zeilen der neu abgedeckten Tabellen im alten
   Fenster werden weder geprüft noch in der Tagesausgabe oder im Wiederherstellungsprotokoll genannt; sie führen
   nicht zur Ablehnung. Das nächste Manifest mit den erweiterten Wurzeln nimmt die dann vorhandenen Zeilen auf.
   Für die Beurteilung der Wiederherstellung belegt ein altes Manifest damit weder die Leere noch die Vollständigkeit
   dieser Tabellen für das alte Fenster. Die Übergänge zwischen altem und erweitertem Manifestinhalt sind mit
   synthetischen Daten in `ManifestWiederherstellungTest` geprüft. Die Ausführung mit einer
   aus der Zweitkopie
   bereitgestellten Ablage ist nicht als produktiver Ablauf getestet.
9. **Registerabgleich und getrenntes Ziel – fachkundige Hilfe.** Voraussetzung: Schritt 8 und ein
   unabhängig nachgewiesener späterer Datenbankstand mit den Registereinträgen des gewählten Laufs.
   Der konkrete Abgleich einschliesslich Vorbereitung des späteren Stands steht in
   [Reihenfolge, Schritt 3](#reihenfolge). **Werkzeug:** Manifestprüfung, `age`, `pg_restore` und
   lesende SQL-Abfrage; für die sichere Orchestrierung fehlt das Werkzeug aus Aufgabe 31.17.
   **Prüfung:** Jeder benötigte Chiffrat-Hash stimmt mit gültigem Manifest und passendem
   Registereintrag überein; alle Mandanten und Kettenpositionen sind zugeordnet.
   **Abbruch:** Bei fehlendem späterem Stand, fehlender isolierter Prüfumgebung, fehlendem Eintrag
   oder Abweichung keine Produktionsdaten einspielen.
10. **Datenbanken und Realm einspielen – fachkundige Hilfe.** Voraussetzung: Schritte 1–9 bestanden;
    vollständige Artefakte sind nach [Reihenfolge, Schritt 4](#reihenfolge) entschlüsselt, ein neues,
    abgeschottetes Ziel mit leeren Datenbanken, passenden Rollen, Erweiterungen und geschützten
    Zugangsdaten ist über den freigegebenen Wiederherstellungsweg bereitgestellt. Reguläre API, Worker,
    Keycloak und Eingänge bleiben angehalten. **Werkzeug:** `pg_restore` und bei gestopptem Keycloak
    `kc.sh import` wie in [Reihenfolge, Schritt 5](#reihenfolge). Realm-Import nur in diesem Ziel;
    bestehende Realms nicht überschreiben. **Prüfung:** Beide Dumps und der Realm-Import enden mit
    Exit `0`; Eigentümer und freier Liquibase-Lock stimmen. App-Rechte nach dem kontrollierten Start
    vor der Freigabe prüfen, da die Anwendung sie dabei vergibt. **Abbruch:** Bei Fehler,
    unklarem Ziel oder fehlendem freigegebenem Einstieg stoppen; Teilstände nicht freigeben oder
    blind erneut befüllen. Die Probe-Compose-Datei ist kein Produktions-Deploy.
11. **Bucket und Manifeste abgleichen – fachkundige Hilfe.** Voraussetzung: Schritt 10 bestanden;
    Inventar und vollständige Kette gehören zum gewählten Lauf. Bei intaktem Bucket diesen unverändert
    lassen und den [Manifest-Abgleich](#manifest-abgleich-bei-intaktem-bucket) durchführen; neuere
    Dateien und spätere Löschfolgen gesondert prüfen, nicht löschen oder überschreiben. Bei verlorenem
    Bucket ein neues leeres Ziel mit Versionierung und Object Lock bereitstellen und
    `archiv sicherung wiederherstellen` mit Inventar und allen `--strom`-Argumenten in Reihenfolge
    gemäss [Reihenfolge, Schritt 6](#reihenfolge) ausführen, ohne `--kappen`.
    **Prüfung:** Exit `0`, keine ungeklärten Abweichungen; Bestand und Sperren gegen Inventar und
    Datenbank, Manifeste und Zeitstempel prüfen. Für den vollständigen produktiven Sperrabgleich fehlt
    ein freigegebener Prüfweg (Vorschlag 31.16); `sperren-pruefen` ist nur für Probe-Buckets zulässig.
    **Abbruch:** Bei fehlendem Prüfweg, fehlender Kette, Abweichung,
    ungeklärten Löschfolgen oder Fehler stoppen. Ein teilbefüllter Bucket ist nicht fortsetzbar;
    für einen erneuten Versuch ein anderes leeres Ziel verwenden.
12. **Deploy und Betriebsprüfung – Notfallkontakt mit Infrastrukturhilfe.** Voraussetzung: Schritte
    1–11 bestanden, Zielidentität und geschützte Deploy-Einstellungen aus den Notfallunterlagen
    unabhängig geprüft; ein freigegebener Übergang von den wiederhergestellten Daten zum Deploy liegt vor.
    **Werkzeug:** GitHub-Actions-Workflow `Infomaniak Deploy` (`.github/workflows/infomaniak-deploy.yml`)
    über `workflow_dispatch` auf freigegebenem `main` mit gültigem CI-Nachweis. Dieser Workflow
    stellt die Anwendung bereit, importiert aber keine Sicherung. Er darf den Restore nicht ersetzen.
    **Prüfung:** Workflow erfolgreich, Health UP mit dem wiederhergestellten Stand, Dienste und
    Überwachung gemäss Infrastruktur-Anleitung gesund. **Abbruch:** Fehlender Übergang, fehlgeschlagener
    Workflow, Rollback oder Health nicht UP: Eingänge und Nutzerzugriff geschlossen halten, Ursache
    klären; kein manueller Compose-Start als Ersatz.
13. **Abschluss und Freigabe – Inhaber, sonst Notfallkontakt.** Voraussetzung: Schritt 12 bestanden und alle
    Zusatzdienste gemäss folgendem Absatz geprüft. Die Anmeldung für jede benötigte Rolle und jeden Mandanten
    mit den im privaten Formular bezeichneten Testzugängen im Browser prüfen. Dokumentzahl mit dem gesicherten
    Nachweis vergleichen und je Mandant ausgewählte Dokumente öffnen und auf Lesbarkeit prüfen. Fehlende
    Vergleichswerte sind kein Nullbestand. **Befehl:** keiner für diese Handprüfung. **Danach:** Anmeldung
    gelingt, die Anzahl stimmt und alle ausgewählten Dokumente sind lesbar. Den regulären produktiven
    Prüflauf der Anwendung für jeden Mandanten gemäss [Prüflauf von Hand](betrieb/prueflauf-von-hand.md)
    durchführen und sein Ergebnis gesondert nachweisen. Stufe B dafür nicht auf P ändern: Dasselbe
    Kommando führt in Stufe P den Prüflauf der isolierten Probe aus.
    `archiv mandant pruefen` ist eine Go-Prüfung für leere Mandanten und kein Restore-Nachweis: Bei
    vorhandenem Bestand melden `Dokumente` und `Bucket-Inhalt` erwartungsgemäss `FEHLT`,
    `Keycloak-Anmeldung` bleibt `NICHT_PRUEFBAR`. **Abweichung:** bei
   einem Fehler oder fehlendem Nachweis keine Nutzerzugriffe oder Eingänge öffnen. Der Notfallkontakt hält
   die Nichtfreigabe fest und lässt die Ursache über die im privaten Formular bezeichnete Unterstützung
   klären; Freigabe erst nach vollständiger Prüfung. Health-UP allein reicht nicht.

Die folgenden Zusatzdienste bleiben ebenfalls Voraussetzung für die Betriebsfreigabe: SFTP- und
Mail-Eingänge sowie Alarmierung, Sicherung und Überwachung anhand der privaten Infrastruktur-Anleitung
wieder einrichten und prüfen. **Voraussetzung:** Der Deploy-Übergang ist freigegeben, Eingänge sind noch
geschlossen. **Werkzeug:** freigegebene Infrastruktur- und Anbieteranleitungen sowie
`archiv alarm testen` für den Alarmweg. **Prüfung:** kontrollierte Übertragung beziehungsweise
Mail-Eingang, Alarmzustellung, ein erfolgreicher verschlüsselter Sicherungslauf mit Zweitkopie und
gesunde Überwachung sind einzeln nachgewiesen. **Abbruch:** Bei fehlendem Verfahren, gescheiterter
Prüfung oder ungeklärtem Ergebnis keine Eingänge öffnen und nicht freigeben. Für die Neueinrichtung
gibt es in diesem App-Repository keine selbständigen Shell-Befehle samt erwarteter Ausgabe; kein
Ersatzkommando raten. Prüfung und Nachweis des gesamten Übergangs gehören zum Vorschlag 31.16.

## Zweitkopie auf einem Mac abrufen

**Mit echten Daten noch nicht geprobt.** Die Befehle leiten sich im privaten Maintenance-Repo auf
`origin/main` aus dem Verzeichnis `scripts` und den Dateien `lib.sh`, `archiv-backup.sh` und
`archiv-restore-probe.sh` ab. Sie laden Lauf- und Bucket-Snapshots getrennt; die Probe selbst und ihre
Probe-Schlüssel sind hierfür nicht erforderlich. Dieser Abruf ist kein Einspielen in eine VPS.
Nur auf einem dafür zugelassenen, vertrauenswürdigen Mac in der Schweiz mit `age`, `restic`, `ssh`,
`python3` und `nano` ausführen; Klartext nicht über einen Cloud- oder CI-Runner übertragen.
Der Mac benötigt genug freien, verschlüsselten Speicher für die heruntergeladenen Snapshots und Klartexte.
Die privaten Unterlagen enthalten die Werte für Repository, Zugriffsziel, Tags und Dateipfade;
sie werden nicht im Repository oder im Protokoll festgehalten. Bei jeder Fehlermeldung stoppen.

1. **Schlüsseldateien kopieren.** Den verschlüsselten Datenträger entsperren. In einem Terminal einen
   neuen lokalen Ordner ohne Leerzeichen anlegen; für `<absoluter-pfad-ohne-leerzeichen>` den vollständigen
   Pfad ab dem Wurzelverzeichnis einsetzen, nicht `~`. Die Platzhalter zu Schlüsseln und Hostidentität
   bezeichnen einzelne Dateien im privaten Formular. Die Quelldateien auf dem Datenträger bleiben unverändert.

   ```sh
   umask 077
   ARBEIT="<absoluter-pfad-ohne-leerzeichen>"
   mkdir -m 700 "$ARBEIT" &&
   cp "<Datentraeger-Feld-SSH-Schluessel>" "$ARBEIT/ssh-key" &&
   cp "<Datentraeger-Feld-Hostidentitaet>" "$ARBEIT/known-hosts" &&
   cp "<Datentraeger-Feld-restic-Passwortdatei>" "$ARBEIT/restic-passwort" &&
   cp "<Datentraeger-Feld-age-Schluessel>" "$ARBEIT/age-key" &&
   chmod 600 "$ARBEIT/ssh-key" "$ARBEIT/known-hosts" "$ARBEIT/restic-passwort" "$ARBEIT/age-key"
   ```

   **Danach:** Jeder Befehl endet erfolgreich; Ordner und Dateien sind nur für das eigene Konto zugänglich.
   **Abweichung:** Bei fehlender Datei, bestehendem Ordner, Kopierfehler oder ungeklärten Rechten anhalten.
   Einen anderen Ordner nur nach Klärung verwenden; keine Werte in Meldungen kopieren.

   Die folgenden vier Formularfelder sind einzelne Werte, keine Dateien: Repository → `repository`,
   Zugriffsziel → `ziel`, Lauf-Tag → `lauf-tag`, Bucket-Tag → `bucket-tag`. Leere Dateien mit eingeschränkten
   Rechten anlegen und jede einzeln im macOS-Editor öffnen. Den Wert aus dem jeweiligen privaten Formularfeld
   eintragen und speichern; weder Werte in Befehle einsetzen noch in die Terminalausgabe kopieren.

   ```sh
   umask 077
   : > "$ARBEIT/repository" && chmod 600 "$ARBEIT/repository" &&
   : > "$ARBEIT/ziel" && chmod 600 "$ARBEIT/ziel" &&
   : > "$ARBEIT/lauf-tag" && chmod 600 "$ARBEIT/lauf-tag" &&
   : > "$ARBEIT/bucket-tag" && chmod 600 "$ARBEIT/bucket-tag" &&
   nano "$ARBEIT/repository"
   nano "$ARBEIT/ziel"
   nano "$ARBEIT/lauf-tag"
   nano "$ARBEIT/bucket-tag"
   chmod 600 "$ARBEIT/repository" "$ARBEIT/ziel" "$ARBEIT/lauf-tag" "$ARBEIT/bucket-tag" &&
   test -s "$ARBEIT/repository" && test -s "$ARBEIT/ziel" &&
     test -s "$ARBEIT/lauf-tag" && test -s "$ARBEIT/bucket-tag"
   ```

   **Danach:** Alle vier Dateien sind nicht leer und nur für das eigene Konto zugänglich. **Abweichung:**
   Bei einem Fehler anhalten, keine Werte ausgeben und die Dateien im Editor korrigieren.
2. **Lesezugriff vorbereiten.** In demselben Terminal ausführen; `set +x` verhindert die Ausgabe von
   Befehlsauswertungen. Die folgenden Variablen bleiben nur in diesem Terminal.

   ```sh
   set +x
   unset RESTIC_REPOSITORY RESTIC_PASSWORD RESTIC_PASSWORD_COMMAND
   export RESTIC_PASSWORD_FILE="$ARBEIT/restic-passwort"
   export RESTIC_REPOSITORY_FILE="$ARBEIT/repository"
   ZIEL="$(cat "$ARBEIT/ziel")"
   LAUF_TAG="$(cat "$ARBEIT/lauf-tag")"
   BUCKET_TAG="$(cat "$ARBEIT/bucket-tag")"
   restic_archiv() {
     command restic -o "rclone.program=ssh -i $ARBEIT/ssh-key -o BatchMode=yes -o IdentitiesOnly=yes -o StrictHostKeyChecking=yes -o UserKnownHostsFile=$ARBEIT/known-hosts -o ConnectTimeout=20 $ZIEL rclone" \
       -o "rclone.args=serve restic --stdio --append-only" "$@"
   }
   restic_archiv snapshots --json --tag "$LAUF_TAG" > "$ARBEIT/lauf-snapshots.json" &&
   restic_archiv snapshots --json --tag "$BUCKET_TAG" > "$ARBEIT/bucket-snapshots.json"
   ```

   **Danach:** Beide Befehle enden mit Exit `0` und erzeugen je eine JSON-Datei. **Abweichung:** Bei
   fehlendem Zugang, unbekannter Hostidentität, leerer Liste oder anderem Exit stoppen; unbekannte
   Hostidentität nicht bestätigen. Der Transport entspricht `lib.sh` im Maintenance-Repo; Zugriffsziel und
   Repository stammen aus den privaten Unterlagen, nicht aus dieser Vorlage.
3. **Snapshots herunterladen.** Zuerst höchstens die zwei jüngsten Lauf-Snapshots, aber alle Bucket-Snapshots
   laden. Die Zeitstempel ordnen die Snapshots; die Laufmarker und Manifeste werden im nächsten Schritt
   geprüft. Ältere Lauf-Snapshots werden nur bei Bedarf einzeln nachgeladen.

   ```sh
   snapshots_abrufen() {
     art="$1"
     mkdir -m 700 "$ARBEIT/$art" || return 1
     python3 -c 'import datetime,json,re,sys; a=json.load(open(sys.argv[1])); assert a and all(re.fullmatch(r"[0-9a-f]{64}", x["id"]) for x in a); a=sorted(a,key=lambda x:datetime.datetime.fromisoformat(re.sub(r"\.\d+","",x["time"]).replace("Z","+00:00")),reverse=True)[:2] if sys.argv[2]=="lauf-snapshots" else a; [print(x["id"]) for x in a]' \
       "$ARBEIT/$art.json" "$art" > "$ARBEIT/$art.ids" || return 1
     test -s "$ARBEIT/$art.ids" || return 1
     while IFS= read -r id; do
       restic_archiv restore "$id" --target "$ARBEIT/$art/$id" || return 1
     done < "$ARBEIT/$art.ids"
   }
   snapshots_abrufen lauf-snapshots &&
   snapshots_abrufen bucket-snapshots

   naechsten_lauf_snapshot_abrufen() {
     id="$(python3 - "$ARBEIT/lauf-snapshots.json" "$ARBEIT/lauf-snapshots.ids" <<'PY'
   import datetime, json, pathlib, re, sys
   snapshots = json.loads(pathlib.Path(sys.argv[1]).read_text())
   geladen = set(pathlib.Path(sys.argv[2]).read_text().splitlines())
   assert all(re.fullmatch(r"[0-9a-f]{64}", s["id"]) for s in snapshots)
   snapshots.sort(key=lambda s: datetime.datetime.fromisoformat(re.sub(r"\.\d+", "", s["time"]).replace("Z", "+00:00")), reverse=True)
   naechster = next((s["id"] for s in snapshots if s["id"] not in geladen), None)
   if naechster is None:
       sys.exit("Kein älterer Lauf-Snapshot vorhanden.")
   print(naechster)
   PY
     )" || return 1
     restic_archiv restore "$id" --target "$ARBEIT/lauf-snapshots/$id" || return 1
     printf '%s\n' "$id" >> "$ARBEIT/lauf-snapshots.ids"
   }
   ```

   **Danach:** Beide Aufrufe enden mit Exit `0`; für höchstens die zwei jüngsten Lauf-Snapshots und alle Bucket-Snapshots
   liegt je ein eigener Unterordner vor. **Abweichung:** Bei leerer Liste, Platzmangel oder Exit ungleich `0`
   abbrechen; nicht mit einer Teilmenge fortfahren. `rclone` wird nicht lokal benötigt; es wird über den
   SSH-Transport auf der Gegenseite aufgerufen.
4. **Lauf auswählen und Prüfsummen kontrollieren.** Die vollständigen Läufe anzeigen und anhand ihrer
   Lauf-IDs zeitlich ordnen:

   ```sh
   find "$ARBEIT/lauf-snapshots" -type f -name LAUF-MANIFEST -print
   ```

   Mindestens einen vollständigen Lauf zurückgehen. Der jüngste Lauf ist nach seinem eigenen Dump noch nicht
   in dessen Sicherungsregister eingetragen und wird erst durch ein späteres Tagesmanifest belegt. Wenn der
   nächste ältere Lauf noch nicht unabhängig durch Manifest und Register belegt ist, mit
   `naechsten_lauf_snapshot_abrufen` genau einen älteren Snapshot laden und erneut prüfen. So weit
   zurückgehen, bis ein vollständiger, belegter Lauf vorliegt; fehlt ein solcher, stoppen. Den Datenverlust
   seit dem ausgewählten Lauf im Vorfallprotokoll festhalten. Keine Ausnahme für den jüngsten Lauf. Der Wert
   von `AUSWAHL` ist der lokale Ordner mit dessen `LAUF-MANIFEST`:

   ```sh
   AUSWAHL="<lokaler-ordner-des-ausgewaehlten-laufs>"
   test -s "$AUSWAHL/FERTIG" && test -f "$AUSWAHL/LAUF-MANIFEST" && \
     (cd "$AUSWAHL" && shasum -a 256 --strict -c SHA256SUMS)
   ```

   **Danach:** Exit `0`, alle aufgeführten Dateien `OK`. **Abweichung:** Bei fehlendem Marker,
   Manifest, Artefakt oder Prüfsummenfehler stoppen. Dies ist noch keine Signaturprüfung.

5. **Bucket-Kette zusammenstellen.** Der folgende Abgleich verwendet für jeden Eintrag im ausgewählten
   Lauf-Manifest einen Bucket-Snapshot mit passender Chiffrat-SHA-256, eigenem vollständigem Laufmarker
   und passendem Eintrag in dessen `SHA256SUMS`. Er prüft auch die Zuordnung der Pflichtartefakte des
   ausgewählten Laufs und schreibt nur einen geschützten Index, keine Klartexte:

   ```sh
   python3 - "$AUSWAHL" "$ARBEIT/bucket-snapshots" "$ARBEIT/kette.tsv" <<'PY'
   import hashlib, pathlib, re, sys
   lauf, quelle, index = map(pathlib.Path, sys.argv[1:])
   zeilen = (lauf / "LAUF-MANIFEST").read_text().splitlines()
   if not zeilen or zeilen[0].split("\t") != ["urinet-probe-lauf-v1", lauf.name]:
       sys.exit("STOP: Lauf-Manifest-Kopf ungültig.")
   summen = (lauf / "SHA256SUMS").read_text().splitlines()
   gefunden, positionen, pflicht, inventare, aktuell = [], {}, {}, set(), {}
   namen = {"db": "archiv.dump.age", "keycloak": "keycloak.dump.age",
            "realm": "keycloak-realm.tar.age", "schluessel": "manifest.key.age"}
   for zeile in zeilen[1:]:
       art, mandant, pos, soll = zeile.split("\t")
       if not re.fullmatch(r"[0-9a-f]{64}", soll):
           sys.exit("STOP: Ungültiger Manifest-Hash.")
       if art in namen:
           if art in pflicht or soll + "  " + namen[art] not in summen:
               sys.exit("STOP: Pflichtartefakt fehlt oder ist doppelt.")
           pflicht[art] = soll
           continue
       if art == "inventar":
           if not re.fullmatch(r"[a-z][a-z0-9-]*", mandant) or mandant in inventare:
               sys.exit("STOP: Inventar-Zuordnung ungültig.")
           if soll + "  inventar-" + mandant + ".jsonl.age" not in summen:
               sys.exit("STOP: Inventar fehlt.")
           inventare.add(mandant)
           continue
       if art != "bucket":
           sys.exit("STOP: Unbekannte Artefaktart.")
       if not re.fullmatch(r"[a-z][a-z0-9-]*", mandant) or not re.fullmatch(r"0|[1-9][0-9]*", pos):
           sys.exit("STOP: Ungültiger Manifest-Eintrag.")
       positionen.setdefault(mandant, []).append(int(pos))
       if mandant not in aktuell or int(pos) > aktuell[mandant][0]:
           aktuell[mandant] = (int(pos), soll)
       kandidaten = quelle.rglob("bucket-" + mandant + ".bin.age")
       for datei in kandidaten:
           ordner = datei.parent
           marker, manifest, referenz_summen = (ordner / n for n in ("FERTIG", "LAUF-MANIFEST", "SHA256SUMS"))
           if not (marker.is_file() and marker.stat().st_size and manifest.is_file() and referenz_summen.is_file()):
               continue
           if soll + "  " + datei.name not in referenz_summen.read_text().splitlines():
               continue
           digest = hashlib.sha256()
           with datei.open("rb") as f:
               for block in iter(lambda: f.read(65536), b""):
                   digest.update(block)
           if digest.hexdigest() == soll:
               gefunden.append((mandant, int(pos), str(datei)))
               break
       else:
           sys.exit("STOP: Bucket-Kette unvollständig oder Prüfsumme falsch.")
   if set(pflicht) != set(namen) or inventare != set(positionen):
       sys.exit("STOP: Pflichtartefakte oder Inventare fehlen.")
   if not positionen or any(sorted(p) != list(range(len(p))) for p in positionen.values()):
       sys.exit("STOP: Bucket-Positionen fehlen oder sind doppelt.")
   if any(h + "  bucket-" + m + ".bin.age" not in summen for m, (_, h) in aktuell.items()):
       sys.exit("STOP: Aktueller Bucket-Zuwachs fehlt im ausgewählten Lauf.")
   index.write_text("".join(f"{m}\t{p}\t{d}\n" for m, p, d in sorted(gefunden)))
   print("Bucket-Kette vollständig geprüft.")
   PY
   ```

   **Danach:** Exit `0` und `Bucket-Kette vollständig geprüft.`; `kette.tsv` enthält je Mandant die
   Positionen ab null. **Abweichung:** Bei `STOP`, Python-Fehler, fehlendem Snapshot oder
   Prüfsummenabweichung abbrechen; keine fehlenden Teile überspringen.
6. **Entschlüsseln.** Erst nach der unabhängigen Prüfung von Manifesten und Sicherungsregister gemäss
   [Reihenfolge](#reihenfolge), Schritte 3 und 4, ausführen. Solange dieser Nachweis fehlt, stoppen.
   Der private Sicherungsschlüssel ist ausschliesslich die lokale Kopie aus dem Formular, nicht der Probe-Schlüssel.

   ```sh
   entschluesseln() {
     mkdir -m 700 "$ARBEIT/klartext" "$ARBEIT/klartext/kette" || return 1
     for datei in "$AUSWAHL"/*.age; do
       age --decrypt --identity "$ARBEIT/age-key" \
         --output "$ARBEIT/klartext/$(basename "$datei" .age)" "$datei" || return 1
     done
     while IFS="$(printf '\t')" read -r mandant position datei; do
       age --decrypt --identity "$ARBEIT/age-key" \
         --output "$ARBEIT/klartext/kette/$mandant-$position.bin" "$datei" || return 1
     done < "$ARBEIT/kette.tsv"
   }
   entschluesseln
   ```

   **Danach:** Exit `0`; Klartexte liegen geschützt im Arbeitsordner, Bucket-Ströme mit Position je
   Mandant getrennt. **Abweichung:** Bei falschem Schlüssel, fehlender Datei oder anderem Fehler stoppen;
   vorhandene Teil-Klartexte nicht als vollständigen Restore verwenden. Den Arbeitsordner nach dem Vorfall
   nach dem privaten Verfahren sicher verwahren oder entfernen. Die Manifestprüfung und der
   Sicherungsregister-Abgleich bleiben Voraussetzung für die Freigabe.

## Reihenfolge

1. **Schlüssel bereitstellen.** Den privaten Entschlüsselungsschlüssel und den Manifest-Schlüssel aus den
   Notfallunterlagen beziehen. Den öffentlichen Manifest-Schlüssel aus dem Repository zur Prüfung verwenden.
   Die zum ausgewählten Sicherungsstand gehörenden Datenschlüssel mit ihren Versionen bereitstellen; die Versionen
   stehen in den Notfallunterlagen. Nach einem unterbrochenen Wechsel können zwei Versionen nötig sein.
   Mit einem anderen Schlüssel sind die gespeicherten Postfach- und Quellenzugänge nicht lesbar. Danach gemäss
   [Datenschlüssel wechseln](betrieb/datenschluessel-wechsel.md#nach-einer-wiederherstellung) die Zugänge prüfen
   und bei Bedarf auf die aktuelle Version umstellen, bevor Eingänge geöffnet werden.
2. **Läufe aus der Zweitkopie abrufen.** Im Ablauf «Zweitkopie auf einem Mac abrufen» oben die Schritte 1
   bis 5 verwenden; der echte Abruf ist noch nicht geprobt. Die Bucket-Zuwächse liegen in eigenen Snapshots
   und umfassen auch Chiffrate aus früheren Läufen. Bei fehlendem oder nicht eindeutig nachgewiesenem Artefakt
   abbrechen. Schritt 6 dort erst nach den folgenden Nachweisen zur Entschlüsselung ausführen.
3. **Snapshots auswählen und prüfen.** Einen vollständigen Lauf vor dem jüngsten Lauf auswählen und den
   Datenverlust seit diesem Lauf protokollieren; eine Ausnahme für den jüngsten Lauf ist nicht vorgesehen.
   Seine Summen können im eigenen Datenbank-Dump noch fehlen und das spätere Tagesmanifest steht nicht
   unmittelbar bereit. Nur Snapshots verwenden, deren SHA-256 in einem gültigen Manifest im Feld
   `sicherung` belegt ist. `archiv manifest pruefen <datum> [<bis-datum>]` prüft die Manifeste; mit aktiver Datenbank
   vergleicht das Kommando sie zusätzlich mit den dort gespeicherten Manifesten. Es gleicht die Export-Hashes nicht
   automatisch mit `sicherung_export` ab. Das Kommando läuft im Dienst `api` und benötigt keine
   Eigentümerverbindung. Die Export-Einträge müssen separat nachgesehen und verglichen werden:

   ```sql
   SELECT art, mandant, sha256, erstellt
   FROM public.sicherung_export
   WHERE mandant IS NULL OR mandant = '<mandant-code>'
   ORDER BY erstellt, id;
   ```

   **Getrennter Registerabgleich:** Der eigene Dump enthält seine eigenen Export-Einträge noch nicht.
   Ein späterer Dump dient deshalb ausschliesslich als Prüfquelle, nie als produktives Restore-Ziel:

   1. Einen späteren vollständigen Lauf aus der Zweitkopie auswählen, dessen Archiv-Dump die
      Einträge des gewählten Laufs zeitlich enthalten kann. `FERTIG`, `SHA256SUMS` und das
      Lauf-Manifest dieses späteren Laufs prüfen. Dessen Dump-Chiffrat muss zusätzlich im Feld
      `sicherung` eines unabhängig verfügbaren, mit `archiv manifest pruefen --ohne-datenbank`
      gültig geprüften späteren Tagesmanifests stehen. Bei fehlendem Manifest, unklarem Zeitbezug
      oder abweichendem Hash stoppen. Auch bei verlorenem Bucket braucht es eine unabhängig
      bereitgestellte Manifestquelle; den ungeprüften Ziel-Bucket nicht als eigene Bestätigung verwenden.
   2. Nur dieses geprüfte Dump-Chiffrat mit `age --decrypt --identity <private-schluessel-datei>
      --output <geschuetzter-pruefordner>/archiv.dump <spaeterer-lauf>/archiv.dump.age`
      entschlüsseln. Exit `0` und eine geschützte Ausgabedatei sind erforderlich; sonst stoppen.
      Den Dump mit `pg_restore` wie in Schritt 5 in eine **andere**, neue, abgeschottete leere
      Prüfdatenbank mit passenden Rollen und Erweiterungen einspielen. Sie darf weder die
      Produktionsdatenbank noch den wiederherzustellenden Bucket verändern. Exit `0`, korrekte
      Eigentümerschaft und ausschliesslich lesender Prüfzugang sind Voraussetzung.
   3. In dieser Prüfdatenbank die SQL-Abfrage oben je Mandant mit lesendem Zugang ausführen.
      Globalen Einträgen `mandant IS NULL` und jedem Mandantenartefakt die Art und den
      Chiffrat-Hash aus dem gewählten Lauf-Manifest beziehungsweise dessen vollständiger
      Bucket-Kette zuordnen. Jeden Hash zusätzlich mit dem Feld `sicherung` eines gültig
      geprüften Tagesmanifests für den zugehörigen Export vergleichen. Alle Pflichtartefakte,
      Inventare und Kettenpositionen müssen eindeutig abgedeckt sein. Fehlende, mehrdeutige oder
      abweichende Einträge bedeuten Stopp; Ergebnisse nur geschützt auswerten, nicht veröffentlichen.
   4. Prüfergebnis und Bezug der geprüften Stände ohne Hashwerte im geschützten Vorfallprotokoll
      festhalten; Prüfdatenbank und Klartext nach dem freigegebenen Verfahren sichern oder
      beseitigen. Erst danach den gewählten Lauf nach Schritt 4 entschlüsseln.

   **Werkzeug (31.17, Prüfschritt):** Der lokale Befehl
   `archiv sicherung register-abgleichen <pruefordner> <lauf-id> <spaeterer-lauf-id>` prüft die
   Laufdateien und Manifeste und gleicht die Artefakte des ausgewählten Laufs mit dem Registerexport ab.
   Vom späteren Lauf prüft er nur, dass dessen Datenbank-Sicherung im Register und in genau einem
   Manifest je Mandant steht. Dass `register.tsv` aus genau diesem Dump stammt, belegt der Befehl nicht:
   `register.tsv` ist unsigniert und muss nach dem freigegebenen Verfahren aus dem isoliert
   eingespielten Dump erzeugt werden. Der Prüfordner enthält `index`,
   `register.tsv`, `laeufe/<lauf-id>/` für beide IDs und die vollständigen Manifestketten unter
   `manifeste/<mandant>/`; Format und JSON-Ausgabe sind im Entwurf zu Spec 01 beschrieben. Der Befehl
   verweigert die Ausführung ausserhalb von Stufe P (Konfigurationsprüfung, kein Nachweis der Abschottung), nutzt ausschliesslich lokale
   Dateien, setzt `archiv.kommando.nur-lesen=true` und anonyme S3-Zugangsdaten, deaktiviert Datasource,
   Liquibase und Scheduler, schreibt keine Dateien und gibt keine Hashwerte aus. Die Read-only-Einstellung
   überspringt auch die übliche Arbeitsverzeichnis-Probe und -Bereinigung. Nur Exit `0` bestätigt den Abgleich;
   jeder andere Exit bedeutet Stopp. Der Werkzeugpfad ist mit synthetischen Daten geprüft; die unabhängige
   Bereitstellung des späteren Dumps bleibt bis zum Nachweis offen. Ohne diesen Nachweis oder eine
   gültige Manifestquelle nicht fortfahren.
   Exit `2` bezeichnet einen falschen Aufruf, `3` einen technischen Fehler. Fachliche Stopps:
   `10` fehlt, `11` mehrdeutig, `12` unpassend, `13` verändert, `14` ungültiger Index,
   `15` überzählig, `16` keine isolierte Prüfumgebung, `17` ungültiges Manifest, `18` ungültiger Nachweis.
4. **Prüfsummen prüfen und Artefakte entschlüsseln.** Das Laufverzeichnis des ausgewählten Laufs muss `FERTIG`,
   `LAUF-MANIFEST` und `SHA256SUMS` enthalten. Das `LAUF-MANIFEST` nennt keine Dateinamen und steht selbst nicht in
   `SHA256SUMS`; deshalb wird jede dort aufgeführte SHA-256 über die `SHA256SUMS`-Datei des Laufs, der das
   Chiffrat enthält, eindeutig der passenden Datei zugeordnet. Jede dieser SHA-256 muss ausserdem im Feld
   `sicherung` eines geprüften Manifests und im passenden Eintrag in `public.sicherung_export` stehen. Dazu
   gegebenenfalls auch die Manifeste und Registereinträge früherer Läufe prüfen. Fehlt ein Nachweis oder stimmt
   ein Hash nicht überein, wird abgebrochen. Für jedes verwendete Laufverzeichnis werden zuerst
   `FERTIG` und dann dessen Prüfsummen geprüft. Das Arbeitsverzeichnis des folgenden Prüfsummenbefehls ist jeweils das
   Laufverzeichnis, das die dazugehörige `SHA256SUMS` enthält:

   ```sh
   sha256sum --strict --check SHA256SUMS
   ```

   Auf Systemen ohne `sha256sum` verwendet die lokale Restore-Übung `shasum -a 256 --strict -c SHA256SUMS`.
   Erst wenn alle Manifest-Hashes eindeutig zugeordnet und nachgewiesen sowie die Prüfsummen aller verwendeten
   Läufe gültig sind, werden die benötigten Artefakte mit dem geschützten privaten Schlüssel entschlüsselt.
   Für jeden Lauf einen eigenen geschützten Ausgabeordner verwenden: Bucket-Ströme desselben Mandanten heissen
   in jedem Lauf gleich. Für relative Eingabepfade ist das Arbeitsverzeichnis jeweils das Laufverzeichnis der
   Chiffratdatei. Die Werte sind Platzhalter:

   ```sh
   age --decrypt --identity <private-schluessel-datei> \
     --output <geschuetzter-ordner-des-laufs>/<entschluesseltes-artefakt> <verschluesseltes-artefakt>
   ```

   Das Kommando ist aus `deploy/backup/restore-uebung-lokal.sh` belegt; es ist kein Abruf aus der Zweitkopie.
   Schlüsselinhalt und entschlüsselte Dateien bleiben geschützt.
5. **Datenbanken und Realm wiederherstellen. Rollen prüfen:** Die Initialisierung legt `archiv_owner`,
   `archiv_app` und `keycloak` an. Die leere Archivdatenbank und ihr Schema `public` gehören `archiv_owner`;
   die leere Keycloak-Datenbank gehört `keycloak`. Vor dem Einspielen Rollen, Eigentümerschaft und
   Berechtigungen der Zielumgebung prüfen. `vector` und `pg_trgm` werden in der Archivdatenbank bei der
   Initialisierung privilegiert angelegt; Dumps nicht als Superuser einspielen.

   Wie in der Probe zuerst die Inhaltslisten erzeugen und Erweiterungen samt ihren Kommentaren daraus entfernen.
   Die folgenden Befehle setzen bereitgestellte, entschlüsselte Dumps und eine geschützte Passwortdatei voraus:

   ```sh
   pg_restore --list archiv.dump > datenbank.list
   sed -E '/ (EXTENSION -|COMMENT - EXTENSION )/d' datenbank.list > archiv-gefiltert.list
   pg_restore --exit-on-error --single-transaction --no-owner --no-acl \
     --username=archiv_owner --role=archiv_owner --dbname=archiv \
     --use-list=archiv-gefiltert.list < archiv.dump

   pg_restore --list keycloak.dump > keycloak.list
   sed -E '/ (EXTENSION -|COMMENT - EXTENSION )/d' keycloak.list > keycloak-gefiltert.list
   pg_restore --exit-on-error --single-transaction --no-owner --no-acl \
     --username=keycloak --role=keycloak --dbname=keycloak \
     --use-list=keycloak-gefiltert.list < keycloak.dump
   ```

   Die Rollen besitzen die von ihnen wiederhergestellten Objekte; `archiv_app` ist nicht Eigentümerin.
   `--no-acl` übernimmt keine Berechtigungen aus dem Dump. Die Anwendung vergibt die vorgesehenen App-Rechte
   beim Start mit Eigentümerverbindung erneut; anschliessend Rollen und Rechte prüfen. Wie die Probe die
   Eigentümerschaft und den freien Liquibase-Lock prüft, steht in `deploy/probe/compose.yml` bei `restore-db`.

   Den Realm aus dem entschlüsselten Realm-Archiv bei gestopptem Keycloak entnehmen und in der für Keycloak
   vorbereiteten Umgebung einspielen. Der Import überschreibt den vorhandenen Realm:

   ```sh
   tar -xOf keycloak-realm.tar realm/urinet-archiv-realm.json > realm-export.json
   kc.sh import --optimized --file realm-export.json --override true
   ```
6. **Bucket und Sperren wiederherstellen.** Als Ziel zuerst einen neuen, leeren Bucket des Mandanten anlegen, mit
   aktivierter Versionierung und aktiviertem Object Lock (keine Versionen, keine Löschmarken). Vollexport und sämtliche
   Zuwächse mit wiederholtem `--strom` in aufsteigender Reihenfolge der Spalte `position` im `LAUF-MANIFEST`
   aufführen (Position 0 zuerst); als `--inventar` das Inventar des ausgewählten Laufs
   verwenden. Inventar und jeder Stromabschnitt müssen V2 sein und denselben Mandantenbezug tragen; die Lauf-ID des
   letzten Stromabschnitts muss der Lauf-ID des Inventars entsprechen. So werden unpassende Kombinationen vor dem
   Schreiben abgewiesen. V1-Sicherungen lassen sich weiterhin als Vorinventar für einen neuen Export verwenden, aber
   nicht wiederherstellen, da ihnen dieser Bezug fehlt; Restore endet dafür mit Exit 3. Ein Zusammenkopieren ist nicht
   nötig; eine bereits zusammengefügte Datei ist weiterhin zulässig. V1-Inventare lösen beim ersten Sicherungslauf
   mit diesem Stand automatisch einen Vollexport «Format-Wechsel» aus; der folgende Lauf verwendet wieder V2-Zuwächse.
   Dafür einen neuen V2-Vollexport erzeugen (`ARCHIV_VOLLEXPORT=1`) und dessen Inventar sowie Bucket-Strom verwenden.
   Massgeblich ist das Inventar des ausgewählten Laufs: Versionen aus älteren Strömen, die dort fehlen, werden nicht
   geschrieben oder gesperrt und als `seitherGeloescht` gezählt. Überzählige Versionen im letzten Stromabschnitt
   (dessen Lauf-ID mit der des Inventars übereinstimmt) bleiben ein Fehler: Inventar und Strom werden nacheinander
   gelesen und können dadurch voneinander abweichen. Fehlt dagegen eine nicht gelöschte Inventarversion in der ganzen
   Kette, ist die Kette unvollständig.
   Das Kommando `archiv sicherung wiederherstellen` läuft im kurzlebigen Dienst `api`. Die Artefakte des Sicherungslaufs
   und das Lauf-Manifest sind in der
   [Sicherungsdokumentation](../deploy/backup/README.md#lauf-manifest) beschrieben.

   ```sh
   archiv sicherung wiederherstellen --mandant <code> --inventar <ausgewaehlter-lauf>/inventar-<code>.jsonl \
     --strom <lauf-position-0>/bucket-<code>.bin --strom <lauf-position-1>/bucket-<code>.bin
   ```

   Exit-Codes: `0` Erfolg. `2` Ziel ungeeignet (Bucket fehlt, Versionierung oder Object Lock aus), Ziel nicht leer,
   Kappung ausserhalb des Probe-Präfixes `urinet-archiv-p-` oder Ablage-Stub (`archiv.ablage.stub`) aktiv; in all
   diesen Fällen wurde nichts geschrieben. `3` Format-, Zuordnungs-, Prüfsummen- oder technischer
   Schreibfehler. `4` Eine nicht gelöschte Inventarversion fehlt in der Kette oder der letzte Stromabschnitt enthält
   eine nicht im Inventar aufgeführte Version (vor dem ersten Schreibzugriff erkannt; das Ziel bleibt leer). Ältere
   Stromabschnitte dürfen solche Versionen enthalten; sie werden als `seitherGeloescht` gezählt und nicht
   wiederhergestellt. Fehlende Zuwächse ergänzen und erneut starten.
   Das JSON-Ergebnis enthält die Zähler `versionen`, `ohneSperre`, `gekappt`, `abweichend`, `fehlendInKette`,
   `ueberzaehlig`, `seitherGeloescht` und `seitherGeloeschtArchiv`; die Restore-Probe gibt sie in ihrem Bericht weiter.
   `seitherGeloeschtArchiv` zählt davon die Versionen unter `archiv/` und `manifest/`. Ist der Wert grösser als null,
   gibt das Kommando eine Warnung mit Anzahl und Mandant aus; der Exit-Code bleibt unverändert. Ein Bucketwechsel oder
   eine abgelaufene Aufbewahrung kann dies erklären. In der Restore-Probe Bestand und Sperren mit `sperren-pruefen`
   gegen die wiederhergestellte Datenbank abgleichen; bei einer echten Wiederherstellung den Bestand und die Sperren
   gegen die Datenbank prüfen. Abweichungen vor der Freigabe klären.
   Die bestehenden Zähler,
   insbesondere `ueberzaehlig`, bleiben für die vorhandene Diagnoseausgabe erhalten.

   **Abbruch und Wiederaufnahme.** Es gibt keine Fortsetzung in einem teilweise befüllten Ziel. Nach Exit 3 oder einem
   Abbruch mitten im Lauf (zum Beispiel Netzausfall) ist das Ziel nicht mehr leer, und bereits geschriebene Versionen
   sind bis `retainUntil` gesperrt und lassen sich nicht löschen. Ein zweiter Lauf im selben Bucket endet deshalb mit
   Exit 2. Die Wiederholung erfolgt immer in einem frischen, leeren Bucket (anderer Name, gleiche Voraussetzungen); den
   Teilstand bis zum Ablauf der Sperren liegen lassen.

   `--kappen` ist ausschliesslich für die Restore-Probe zulässig. Bei einer echten Wiederherstellung werden Modus und
   `retainUntil` aus dem Inventar ohne Kappung neu gesetzt. Die Prüfung der Sperren gegen die Sollwerte aus der
   wiederhergestellten Datenbank ist Aufgabe der Restore-Probe.

   S3 vergibt beim Schreiben neue Versions-IDs. Das Wiederherstellungskommando aktualisiert deshalb nach erfolgreichem
   Schreiben und Sperren die passenden Referenzen der Dokumentdateien unter `archiv/` und `eingang/` in der
   wiederhergestellten Datenbank. Die unveränderlichen Manifest-Dateien unter `manifest/` werden nicht umgeschrieben.
   Die Datenbankzeilen `manifest.s3_version`, `manifest.sig_s3_version` und `manifest_zeitstempel.s3_version` bleiben
   ebenfalls unverändert: Die Tabellen sind per Trigger nur einfügbar (Req 15), ein Umschreiben würde die Beweiskette
   verletzen. Nach einer Wiederherstellung zeigen diese drei Spalten deshalb auf Versions-IDs der alten Quelle, die
   im neuen Bucket nicht existieren. Manifestdateien werden für Prüfung und Export über Schlüssel und SHA-256
   aufgelöst (Aufgabe 5.12); die alten Versions-IDs sind dafür nicht massgeblich.
7. **Prüfen und Löschfolgen abgleichen.** Die Anzahl wiederhergestellter Objekte mit den Datenbankeinträgen
   abgleichen und Manifeste prüfen. Bei intaktem Bucket den [Manifest-Abgleich](#manifest-abgleich-bei-intaktem-bucket)
   durchführen und danach den [Prüflauf von Hand](betrieb/prueflauf-von-hand.md) erfolgreich abschliessen.
   Vor erneutem Nutzerzugriff müssen auch spätere Löschungen und Mandantenabbauten berücksichtigt werden. Der
   [Verfahrensentwurf zu Löschfolgen](betrieb/loeschfolgen-nach-restore.md) ist noch nicht freigegeben; fehlende
   Nachweise oder ein ungeklärter Ablauf verhindern die Freigabe. Abweichungen sind vor der Freigabe zu klären.

## Manifest-Abgleich bei intaktem Bucket

Erst Datenbank und Realm wie unter [Reihenfolge](#reihenfolge) wiederherstellen; den intakten Bucket
unverändert lassen. Den regulären App-Dienst angehalten lassen und die folgenden Kommandos als kurzlebigen
`api`-Lauf nach dem oben gezeigten `docker compose run`-Muster ausführen.
Nach dem Restore je Mandant den letzten in der Datenbank festgehaltenen
Manifesttag ermitteln. `--stand` ist genau dieser Manifesttag unmittelbar nach dem Restore, nicht das
Datum des Datenbank-Dumps: Ein Dump vom Tag D kann als letztes Manifest den Vortag D−1 enthalten.
Ist noch kein Manifest in der Datenbank, gilt als `--stand` der Tag vor der Anlage des Mandanten.
Zum Ermitteln denselben beliebigen Tag zweimal einsetzen:

   ```sh
   archiv manifest wiederherstellen <datum> --mandant <code> --stand <datum> --wer <name> --trockenlauf
   ```

Der Aufruf wird abgelehnt und nennt den letzten Datenbankmanifesttag oder den Tag vor der
Mandantenanlage. Den unmittelbar nach dem Restore ermittelten Stand und die ausführende Person
im Vorfallprotokoll notieren. Spätere Datenbankstände ändern ihn nicht, ausser wenn vor der ersten
Übernahme abweichungsfreie Anfangstage regulär manifestiert werden; dann den Stand neu ermitteln.
Einen Stand aus einem früheren Wiederherstellungsfall nie wiederverwenden. Die Datenbank allein kann
den ursprünglichen Stand nach zwischenzeitlichen Manifestläufen nicht sicher nachweisen.
Zuerst für die fehlenden Tage direkt nach dem letzten Datenbankmanifest einen Trockenlauf ausführen
(höchstens sieben Tage je Aufruf):

   ```sh
   archiv manifest wiederherstellen <erster-tag> <letzter-tag> --mandant <code> \
     --stand <letzter-manifesttag> --wer <name> --trockenlauf
   ```

Bei fehlenden Einträgen nennt die Ausgabe «Datenverlust seit …»; bei Abweichungen ohne gemeldeten
Verlust «Datenabweichung seit …». Je Tag erscheinen fehlende und überzählige Dateieinträge sowie
Soll/Ist der Protokolltabellen. Betroffene Dokument-IDs und Varianten werden ausgegeben; ein
Zusatz in der Datenbank, der im Manifest fehlt, ist ebenfalls eine Abweichung. Wenn Anzahl oder Hash
einer Protokolltabelle abweichen, zeigen Soll/Ist nicht, welche einzelnen Zeilen fehlen oder zusätzlich
sind; eine kleinere Ist-Anzahl beweist nicht, dass alle Ist-Zeilen im Soll enthalten sind. Fehlende
Zeitstempeldienste nennt die Ausgabe ebenfalls. Mindestens ein gültiger Zeitstempel genügt; ein Tag
ohne gültigen Zeitstempel wird abgelehnt. Diese Angaben im Vorfallprotokoll festhalten. Vor der ersten
Übernahme irgendeines Mandanten alle Mandanten im Trockenlauf prüfen und aus der Tagesausgabe je
Mandant die abweichungsfreien Anfangstage bestimmen. Die Zusammenfassung kann einen späteren Verlust
nennen, obwohl bereits früher eine Abweichung vorliegt; massgeblich ist daher die Tagesausgabe.
Beim Start kann die App Manifestläufe für mehrere Mandanten auslösen. Diese ruhigen Anfangstage deshalb
für alle Mandanten mit dem normalen Manifestlauf festhalten, bevor irgendeine Übernahme erfolgt.
Dazu die App beziehungsweise den Worker vorübergehend starten, den Lauf abschliessen lassen und danach
wieder anhalten. Den letzten Datenbankmanifesttag für jeden Mandanten neu ermitteln und diesen
aktualisierten Stand für die erste Übernahme verwenden. Der normale Lauf kann am ersten Tag mit
gemeldetem Datenverlust oder gemeldeter Datenabweichung erwartungsgemäss abbrechen; dieser Abbruch
markiert das Ende der abweichungsfreien Anfangstage.
Andere Fehler des normalen Laufs sind zu klären. Sobald die erste Übernahme für irgendeinen
Mandanten erfolgt ist, bis zum Abschluss aller Teilaufrufe keinen normalen Manifestlauf starten;
App und Worker bleiben angehalten.
Bei gemeldetem Datenverlust oder gemeldeter Datenabweichung zuerst einen neueren Sicherungsstand prüfen und die
Freigabe des Inhabers (nicht erreichbar: des Notfallkontakts) einholen, siehe Schritt 6 unter [Reihenfolge im Ernstfall](#reihenfolge-im-ernstfall).
Bei einer anderen Ablehnung oder einem technischen Fehler stoppen und klären. Nur nach Prüfung des
Trockenlaufs denselben Aufruf mit `--uebernehmen` statt `--trockenlauf` ausführen. Für weitere Tage
wieder mit dem unmittelbar nächsten Tag und einem Trockenlauf beginnen; je Aufruf höchstens sieben Tage
und immer denselben ursprünglichen `--stand` angeben. Jeder Tag danach muss durch einen Protokolleintrag
`WIEDERHERSTELLUNG` desselben Stands belegt sein. Abweichungsfreie Tage nach einer ersten
Übernahme dürfen mit demselben `--stand` übernommen werden, wenn der Trockenlauf keine Abweichung
zeigt; das Kommando protokolliert auch diese Tage als `WIEDERHERSTELLUNG`. Ein abweichungsfreier
Bereich vor der ersten Übernahme wird dagegen nicht übernommen, sondern regulär manifestiert.
Ein normaler Manifestlauf zwischen Teilaufrufen ist nicht zulässig; der alte Stand wird dann abgelehnt
und ein neuer Stand wäre kein Teilaufruf desselben Wiederherstellungsfalls. Der Bucket wird dabei nicht
überschrieben.

Stammt ein neuer Restore aus einem Dump, der nach einer früheren Übernahme erstellt wurde, kann der
neue Stand selbst ein früher übernommener Tag sein. Dann bei jedem Trockenlauf und jeder Übernahme
dieses neuen Vorfalls zusätzlich `--neue-wiederherstellung` angeben und den neuen Stand im
Vorfallprotokoll festhalten. Beim ersten Aufruf muss dieser Stand der aktuelle letzte
Datenbankmanifesttag sein; für alle Folgeaufrufe bleibt er unverändert. Die Ablehnung ohne Schalter
nennt den Stand, unter dem der Tag bereits übernommen wurde, und weist darauf hin, dass der Schalter
nur nach einem neuen Restore gilt, nie für Folgeaufrufe desselben Vorfalls. Sie nennt auch den letzten
Datenbankmanifesttag oder, falls kein Datenbankmanifest existiert, den Tag vor der Mandantenanlage.
Diese Meldung ist kein Grund, den Schalter bei einem vermuteten Eingabefehler zu setzen: erst den
tatsächlich wiederhergestellten Datenbankstand klären.

Ein Folgetag ausserhalb des angeforderten Bereichs wird nur auf kanonische Form, Mandant, Datum,
Signatur und die Verweise auf den Vortag geprüft; seine Zeitstempel müssen dafür nicht vollständig sein.
Fehlt dem Folgemanifest die Signatur, wird auch der Vortag abgelehnt: stoppen und klären. Bei einem
unvollständigen letzten Tag können gültige Tage bis zu dessen Vortag übernommen werden. Für den
unvollständigen Tag selbst stoppen und klären; er darf nicht übersprungen werden.
Wenn die wiederhergestellte Zugangs-Version älter ist als der im laufenden API-Prozess zwischengespeicherte Stand,
muss die API neu gestartet werden: Der Cache übernimmt nur dieselbe oder eine neuere Version und springt nicht zurück.
Nach Abschluss aller Teilaufrufe für alle Mandanten die App wieder starten und unmittelbar danach
je Mandant den [Prüflauf von Hand](betrieb/prueflauf-von-hand.md) durchführen und seine Abweichungen prüfen.
Der Prüflauf erfolgt nicht zwischen Teilaufrufen; bis zum erfolgreichen Nachweis keine Freigabe erteilen.
Eine ältere App-Version kennt die Protokollaktion `WIEDERHERSTELLUNG` möglicherweise nicht;
vor einem Rückwechsel berücksichtigen.

## Sperrprüfung der Restore-Probe

Nach der Wiederherstellung von Datenbank und Bucket prüft dieses Kommando die Objektversionen unabhängig vom
Dokument-Prüflauf. Die automatisierte Probe führt diese Prüfung im Dienst `restore` aus;
der entsprechende Kommandoaufruf lautet:

```sh
archiv sicherung sperren-pruefen --mandant <code> [--stichprobe <0..50>]
```

Die Stichprobe ist gleichmässig über `archiv/` und `manifest/` verteilt; Standard sind fünf Versionen, null deaktiviert
die Löschprobe. Das konfigurierte Bucketpräfix muss mit `urinet-archiv-p-` beginnen. Das Kommando prüft dies vor dem
Zugriff auf das Mandantenregister oder den Bucket und ist ausschliesslich in der isolierten Restore-Probe auszuführen.
Die geprüften Objekte werden mit den wiederhergestellten Datenbankeinträgen abgeglichen: Objektbestand, aktive Sperre,
Modus und `retainUntil` gegen den Sollwert. Erwartete Sperren werden in Stufe P höchstens einen Tag angesetzt. Ist die Frist so gekappt, genügt eine aktive Sperre (die Prüfung kennt den Zeitpunkt der Wiederherstellung nicht); Fristen unter einem Tag werden voll verglichen.

Für jede Stichprobenversion versucht die Probe, genau diese Version ohne Bypass-Header zu löschen. Bei einer fehlenden
Sperre kann S3 die Version tatsächlich löschen; die Probe meldet dies als Abweichung und endet fehlerhaft. Das ist nur
im wegwerfbaren Probe-Bucket zulässig.

Das Kommando gibt JSON mit Zählern und betroffenen Dokument-IDs beziehungsweise Manifest-Daten aus, keine
Objektschlüssel oder Dateinamen. Abweichungen: `SPERRE_FEHLT` (keine aktive Soll-Sperre), `MODUS_ABWEICHEND`,
`SPERRE_ZU_KURZ`, `OBJEKT_FEHLT` (Datenbankeintrag ohne Bucket-Version), `OBJEKT_UEBERZAEHLIG` (Bucket-Version ohne
Datenbankeintrag) und `LOESCHEN_MOEGLICH`. Beim Abgleich der ursprünglichen Sperren in der automatisierten Probe
kommen `ORIGINAL_OHNE_SPERRE`, `ORIGINAL_ZU_KURZ` und `ORIGINAL_MODUS_ABWEICHEND` hinzu. `SPERRE_FEHLT` bedeutet,
dass ein Objekt mit Sperrpflicht keine aktive Sperre hat. Exit-Codes: `0` keine Abweichung, `1` Abweichung gefunden,
`2` ungültiger Aufruf, unbekannter/inaktiver
Mandant oder falsches Bucketpräfix, `3` Zugriffsfehler auf Datenbank oder Bucket beziehungsweise sonstiger technischer
Fehler.

## Prüflauf der Restore-Probe

Nach der Sperrprüfung führt die Probe je Mandant den Prüflauf ohne Worker im Dienst `restore` aus.
Der entsprechende Kommandoaufruf lautet:

```sh
archiv sicherung prueflauf --mandant <code>
```

In Stufe P verlängert der Prüflauf keine Sperren. Das Kommando gibt eine Lauf-ID und Zähler als JSON aus.
Exit `0` bedeutet keine Abweichung, `1` eine Abweichung und `3` einen technischen Fehler; ein ungültiger Aufruf
endet mit `2`. Ausserhalb der Probe verwendet derselbe Aufruf den manuellen Prüflauf mit Bericht und
gegebenenfalls Sperrverlängerung; dafür gilt der [manuelle Bedienweg](./betrieb/prueflauf-von-hand.md).
Der Repo-Stand enthält inzwischen einen maintenance-Workflow und dokumentierte grüne Workflow-Statusläufe. Diese
Läufe belegen für sich weder den geplanten Rhythmus noch Backup, `check` und Restore aus der Zweitkopie oder alle
Fehlerfälle. Der vollständige Betriebsnachweis und die regelmässige Ausführung bleiben offen.

Der Produktions-Compose enthält zusätzlich den Werkzeug-Dienst; die Restore-Probe hat keinen entsprechenden
Probe-Dienst. Die produktive API hängt von der Gesundheit des Werkzeug-Dienstes ab. Vor und nach einem
Probe-Wartungsfenster ist deshalb der freigegebene Dienststatus zu prüfen; aus dem Anhalten der API darf nicht
abgeleitet werden, dass der Werkzeug-Dienst ebenfalls angehalten oder wieder gestartet wurde.

## Aufbewahrung und Rückfall

`forget` und `prune` werden nur von Hand mit dem zweiten Schlüssel aus den Notfallunterlagen ausgeführt. Vor dem
Ausdünnen sicherstellen, dass die Zuwächse des Buckets mit ihrem eigenen Tag erhalten bleiben. Beispiel für die
Aufbewahrung von Datenbank- und Realm-Ständen:

```sh
restic forget --keep-daily 30 --keep-monthly 12 --keep-yearly 10 --keep-tag <zuwachs-tag> --prune
```

Wird Hostpoint als Zweitkopie abgelehnt, ist cloudscale.ch der vorgesehene Rückfall. Die Auswahl der Zweitkopie ändert
nichts daran, dass ein Snapshot nur mit passendem Manifestnachweis verwendet werden darf.

## Status

Für die Diagnose der betrieblichen Restore-Probe siehe [Restore-Probe: Diagnose](betrieb/restore-probe-diagnose.md).

Die lokale synthetische Teilprobe steht unter `deploy/backup/restore-uebung-lokal.sh`. Sie prüft den
Sicherungs-Shellablauf mit Attrappen sowie S3-Restore und Dateireferenzen mit lokalen Dev Services. Beim
Datenbank-Restore vergleicht sie je Mandant die Zahlen für Wissensseiten, Versionen, Quelleneinträge, Dokumente,
Webfreigaben, öffentliche Fragen und Benutzereinladungen mit dem vor der Sicherung erfassten Stand. Die vollständige
lokale synthetische Wiederherstellung einschliesslich Datenbank-Dumps und Keycloak-Realm wurde am 28.11.2026
durchgespielt. Der Quell-Keycloak lief dabei mit den `read_only`-, tmpfs- und uid/gid-Vorgaben der Produktion. Der
Realm-Export lag während des Containerlaufs in einem eigenen, zugriffsbeschränkten Volume; dessen Entfernung wird auch
in Fehlerfällen geprüft. Die wiederkehrende betriebliche Probe bleibt offen. Ihr Ablauf mit mehreren Artefakten je
Sicherungslauf (`probe archiv <sha256>` je Artefakt, danach `probe starten <lauf-id>`) und die Netze der Probe stehen in
`.kiro/specs/01-archiv-kern/design.md` («Sicherung und Wiederherstellung»), die Umsetzung in den Aufgaben 31.11 bis
31.15 (Entscheid vom 29.11.2026).

| Lauf | Dauer (s) | Exit-Code |
| --- | ---: | ---: |
| 28.11.2026, lokal, synthetisch | 282 | 0 |
