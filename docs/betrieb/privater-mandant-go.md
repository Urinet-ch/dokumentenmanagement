# Go-Checkliste: privater Mandant

Für den geplanten Go am 18.12.2026. Platzhalter wie `<host>` und `<mandant-code>` erst im
freigegebenen Betriebsverfahren ersetzen; keine Zugangsdaten oder Betriebswerte hier eintragen.
Die Schritte erfolgen ausschliesslich über die freigegebenen Bedien- und Deploy-Wege.

**Stand 16.12.2026:** Beide Mandanten sind angelegt und stehen in der Sicherungsliste.
Der erste Sicherungslauf und die nachfolgenden Prüfungen sind damit nicht belegt.
Die Anlage nicht wiederholen.

## Reihenfolge

1. **Seed bereitstellen:** Das freigegebene Image mit `backend/src/main/resources/seed/fabian-aschwanden/konfiguration.json`
   deployen. Der Seed führt das Kalenderjahr (`geschaeftsjahrEnde: 12-31`), aktiviert die private
   Steuerfunktion und übernimmt die Kategorien der privaten Vorlage. Krankheits- und
   Zahnarztkosten bleiben gesperrt. Die KI-Freigabe bleibt aus; der private Mandant startet ohne
   KI-Metadatenvorschläge. Die Freigabe wird weder durch den Seed noch durch eine Einstellung in der
   Inhaber-Oberfläche gesetzt. Siehe [KI-Freigabe und Stichprobe](#ki-freigabe-und-stichprobe).
2. **Sicherung und Mandantenanlage:** Im Wartungsfenster vor oder gleichzeitig mit der
   Mandantenanlage `ARCHIV_MANDANTEN` der Sicherung um `fabian-aschwanden` ergänzen;
   diese Liste ist **leerzeichengetrennt**, zum Beispiel `urinet fabian-aschwanden`.
   Bestehende Einträge erhalten. Zwischen Listenänderung und abgeschlossener Anlage darf kein
   Sicherungslauf starten: Ein noch fehlendes Schema verhindert den Export; umgekehrt bricht
   `deploy/backup/taeglich.sh` mit Exit 2 ab, wenn das neue Schema nicht in der Liste steht.
   Erst nach erfolgreicher Anlage und Prüfung Sicherungsläufe wieder zulassen. Der erste Lauf
   erstellt für den neuen Mandanten bewusst einen vollständigen Bucket-Export
   (`deploy/backup/README.md`).

   Im Wartungsfenster die API anhalten, die Bereitschaft der Datenbank und den durchgehenden
   Schreibschutz bestätigen und den Admin-Befehl über den
   kurzlebigen Dienst `migration` mit dem API-Image und Eigentümerzugang ausführen. Ein Kommando
   im laufenden API-Container ist für die Anlage nicht der unterstützte Weg: Es braucht die
   Eigentümerverbindung. Beispiel nach «Admin-Kommandos auf der VPS» in `README.md`:

   ```sh
   sudo docker compose --project-directory <compose-verzeichnis> \
     -f <compose-datei> run --rm --no-deps -T -l traefik.enable=false \
     -v "<secret-verzeichnis>/s3_app_zugang_id:/run/secrets/s3_app_zugang_id:ro" \
     -v "<secret-verzeichnis>/s3_app_zugang_geheimnis:/run/secrets/s3_app_zugang_geheimnis:ro" migration \
     sh -c 'exec java $JAVA_OPTS_APPEND -Darchiv.secrets.pflicht=archiv_db_app,s3_app_zugang_id,s3_app_zugang_geheimnis -Darchiv.kommando.api-token-aktiv=false -jar /deployments/quarkus-run.jar mandant anlegen <code> --name "<name>"'
   ```

   Das freigegebene Secret-Verzeichnis einsetzen; die Mandantenangaben sind
   `urinet` mit Name «UriNet Aschwanden» und `fabian-aschwanden` mit Name «fabianAschwanden».
   Ohne `--geschaeftsjahr-ende` verwendet die Provisionierung den Seedwert `12-31`. Exit 0
   bedeutet Erfolg; bei anderem Exit abbrechen und Ursache prüfen. Danach Migration und Readiness
   über den freigegebenen Betriebsweg prüfen und die API unter weiter wirksamem Schreibschutz
   wieder starten. Die Mandantenbereitschaft erst nach Verwaltungsclient und Inhaber-Konten
   gemäss Schritt 4 prüfen.
3. **Geschäftsjahr nach Belegdatum:** Die Anwendungskonfiguration
   `archiv.mandant.geschaeftsjahr-folgt-belegdatum` über die GitHub-Variable
   `ARCHIV_MANDANT_GESCHAEFTSJAHR_FOLGT_BELEGDATUM` um `fabian-aschwanden` ergänzen:
   kommagetrennte Liste **ohne Leerzeichen**, zum Beispiel `urinet,fabian-aschwanden`;
   bestehende Einträge erhalten. Die Workflow-Ergänzung ist im Repository übernommen
   ([Patchübersicht](./workflow-patches-stand.md)); den freigegebenen Deploy-Stand prüfen,
   die Variable setzen und anschliessend unter durchgehendem Schreibschutz deployen. Danach prüfen, dass der Wert
   in der Umgebung des API-Dienstes angekommen ist (siehe
   [Start Echtbelege](./start-echtbelege.md#geschäftsjahr-nach-belegdatum)).
   Ohne diese Ergänzung ist der Jahreswechsel-Prüfpunkt unten nicht erfüllt.
4. **Keycloak und Mandantenprüfung – offen:** Zuerst
   [`verwaltung-einrichten-vorlage.sh`](../../deploy/infomaniak/keycloak/README.md#verwaltungsclient-und-smtp-aufgabe-193)
   für Verwaltungsclient und Mailversand im freigegebenen Verfahren ausführen; Secret-Dateien
   allein richten den frischen Realm nicht ein. Danach beide Inhaber mit `mandant inhaber-einladen`
   einladen. Die Konten benötigen zwei unterschiedliche E-Mail-Adressen.
   Fabian richtet das private Konto selbst ein (Entscheid 16.12.2026). Für denselben Menschen ein zweites Benutzerkonto mit Attribut
   `mandant=<mandant-code>` und Rolle `inhaber` einrichten und einen eigenen Passkey registrieren.
   Der Claim `mandant` ist einwertig; eine Google-Identität lässt sich nur an einen
   Keycloak-Benutzer binden. Die Anmeldung beider Konten getrennt prüfen und den Token-Claim
   `mandant` sowie die Rolle `inhaber` kontrollieren, ohne den Token zu speichern. Dieser Token-Test
   bestätigt nur Claim und Rolle, nicht die Zugriffstrennung; die automatisierte Gegenprobe für
   Verwaltungszugriffe liefert `VerwaltungIsolationTest`. Vor dem Go den
   [Realm-Abgleich](./realm-abgleich.md) durchführen und Abweichungen klären. Erst anschliessend
   [Mandantenbereitschaft prüfen](./mandant-pruefen.md): Das Kommando läuft in einem separaten
   Wegwerf-Container des Dienstes `api`; seine Umgebung muss die Belegdatum-Liste aus Schritt 3
   enthalten. Nicht prüfbare Punkte separat nachweisen; zusätzlichen Speicher und Betriebsbudget
   vor dem Aufruf prüfen.
5. **Scan-Eingang für private Scans vorbereiten:** Vor dem Deploy die Repo-Variable
   `ARCHIV_SCAN_MANDANTEN` (Settings → Secrets and variables → Actions → Variables) auf
   `scan-urinet=urinet,scan-fabian=fabian-aschwanden` setzen. Bestehende weitere Zuordnungen
   erhalten. Die Deploy-Workflow-Ergänzung ist auf `origin/main` enthalten; den
   [Patch](./privater-mandant-workflow.diff) nicht erneut anwenden.
   Den dazu passenden öffentlichen Scanner-Schlüssel als eigene Zeile mit demselben Benutzernamen
   im GitHub-Secret `ARCHIV_SFTP_SCHLUESSEL` hinterlegen; den bestehenden Schlüssel nicht ersetzen.
   Der Deploy schreibt die Zuordnung aus der Variable in die `.env`; Compose gibt sie an die API
   weiter. Das Secret wird als Datei nur an den SFTP-Dienst gereicht, der für jeden darin
   aufgeführten Benutzer ein separates Eingangsverzeichnis anlegt. Die Workflow-Prüfung verlangt,
   dass jeder zugeordnete Benutzer auch in der Schlüsselliste vorkommt. Ohne beide Ergänzungen
   bleiben private Scans geschlossen. Danach Benutzer, Schlüsselzuordnung und Zielmandant vor
   Verwendung prüfen. Mehrere Benutzer je Mandant sind erlaubt; weicht ein Benutzername von
   `scan-<mandant>` ab, warnt der Deploy ohne Werte. Einen Alias nur bewusst setzen und die
   Zuordnung prüfen; eine Warnung verhindert den Deploy nicht.
6. **Benachrichtigungen:** Es gibt einen gemeinsamen Alarm-Empfänger für alle Mandanten
   (Entscheid Fabian 15.12.2026): Die Repo-Variable `ARCHIV_ALARM_EMPFAENGER_URINET` gilt auch für
   `fabian-aschwanden` (Prod-Konfiguration `archiv.benachrichtigung.empfaenger.fabian-aschwanden`
   liest dieselbe Variable). Eine eigene Variable und ein eigener Workflow-Patch entfallen. Leer
   heisst weiter nur Log. Zustellung separat prüfen und Empfängerwerte
   nicht hier eintragen.
7. **Öffentliche Go-Probe:** Vor dem Go und nach jedem Deploy die
   [öffentliche Probe](./go-probe.md) ausführen. Liveness ersetzt die interne Readiness-Prüfung nicht.

## KI-Freigabe und Stichprobe

`fabian-aschwanden` startet ohne KI-Freigabe; `urinet` startet nach Gate 0 mit Freigabe. Die Freigabe ist
mandantenbezogen und kann nur der Betreiber mit dem Admin-Kommando
`archiv mandant konfiguration ki-freigeben <code> --wer <name> --abnahme <verweis>` setzen. Eine spätere
Freigabe ist erst nach der Abnahme gemäss [Spec 05, Req 8.9](../../.kiro/specs/05-mandanten-konfiguration/requirements.md)
zulässig. Details zur Startkonfiguration und zu den separat neu zu setzenden Einstellungen stehen in der
[Produktivgang-Matrix](./produktivgang-beide-mandanten.md#frische-anlage-auf-stufe-b).

Ohne Freigabe werden bei normalen Erfassungen weiterhin Texterkennung und PDF/A-Verarbeitung ausgeführt, aber kein
KI-Metadatenvorschlag erzeugt; Dokumente kommen ohne Modellvorschlag in den Eingangskorb. Eine regelbasierte
Dateinamen-Vorauswahl kann davon unabhängig bestehen; Generator-Dokumente folgen ihrem eigenen KI-freien
Verarbeitungsweg. Chat und Einbettungen sind nicht an diese Freigabe gekoppelt und unterliegen ihren eigenen
Einstellungen und Berechtigungen. Eine spätere Freigabe verarbeitet bereits abgelegte oder verarbeitete Dokumente
nicht automatisch erneut.

Im Repository ist kein eigener Golden-Datensatz für den privaten Mandanten belegt. Falls auch ausserhalb des Repos
kein solcher Datensatz besteht, verlangt Req 8.9 eine Stichprobe mit 20 bis 30 echten, repräsentativen Dokumenten
und die dort festgelegten Grenzwerte je vorgeschlagenem Feld. Req 8.9 benennt die Geschäftsstelle als prüfende Rolle;
für den privaten Mandanten ist keine Geschäftsstelle vorgesehen. Zudem ist im Design der Probelauf vor der Freigabe
offen, weil ohne Freigabe keine KI-Vorschläge erzeugt werden.

**Entscheid Fabian 16.12.2026:** Fabian bewertet die Stichprobe für Erfassungsvorschläge später selbst. Offen bleiben
der allfällige private Golden-Datensatz und der freigegebene Weg zur Erzeugung der Stichprobenvorschläge vor der
Freigabe. Bis zur Klärung keine private KI-Freigabe setzen; Chat und Einbettungen sind davon nicht abhängig.

## Nach dem Go prüfen

Vollexport und Restore-Abdeckung des privaten Mandanten sind auf B vor den ersten echten Belegen nachzuweisen
(Entscheid Fabian 16.12.2026). Die spätere Restore-Probe 31.9 nach dem Echtbeleg-Probelauf ist getrennt.

- [ ] Mit dem privaten Konto anmelden; die Steuerseite ist sichtbar.
- [ ] Für den Go am 18.12.2026 gilt der automatisierte Jahreswechseltest als Ersatznachweis
      (Entscheid Fabian vom 14.12.2026). Die Testmatrix prüft beide gelisteten Mandanten
      (`urinet` und `fabian-aschwanden`) sowie einen nicht gelisteten Mandanten, den Eingang am
      31.12. um 23:59 und am 01.01. um 00:00 in `Europe/Zurich`, ein Belegdatum im Vorjahr, den
      Schalttag und ein fehlendes Belegdatum anhand vorgegebener Eingangszeitpunkte. Ein zusätzlicher
      Test führt die Bestätigung mit festgelegter Uhr und vorgegebenem Eingang durch und prüft
      gelistete und nicht gelistete Mandanten samt abweichendem Geschäftsjahresende. Damit werden
      Codepfade geprüft, nicht die wirksame Konfiguration eines deployten Dienstes, der tatsächliche
      Upload oder eine reale Mandantenanlage.
- [ ] Im Januar 2027 den echten Jahreswechseltest mit einem synthetischen Beleg ausführen:
      Belegdatum 2026, tatsächlicher Eingang 2027, Geschäftsjahr 2026. Dieser Nachtrag ersetzt
      nicht die separate Freigabe echter Belege; aus dem Go am 18.12.2026 folgt keine solche
      Freigabe.
- [ ] Mandantenisolation in beide Richtungen prüfen: Das Urinet-Konto sieht keine privaten
      Dokumente, das private Konto keine Urinet-Dokumente. Der Token-Claim allein belegt diese
      Zugriffstrennung nicht; `VerwaltungIsolationTest` ist die automatisierte Gegenprobe für Verwaltungszugriffe.
- [ ] Den ersten erfolgreichen Sicherungslauf samt Vollexport und Inventar für
      `<mandant-code>` nachweisen.
- [ ] Vor der ersten Restore-Probe mit dem neuen Mandanten den Ziel-Bucket
      `urinet-archiv-p-<mandant-code>` im bestehenden Public-Cloud-Projekt anlegen, mit Object Lock
      (schaltet die Versionierung ein) und ohne Standard-Aufbewahrung. Die Probe legt ihn nicht selbst
      an; fehlt er, endet sie in der Phase «Probe-Bucket bereinigen» mit
      `WiederherstellungsZielNichtGeeignet`.
- [ ] Eine Restore-Probe mit dieser Sicherung durchführen und die Abdeckung des privaten
      Mandanten im Ergebnis nachweisen.

**Restore-Abdeckung im Code:** `RestoreProbeKommando` verlangt im Sicherungsindex alle aktiven
Mandanten des wiederhergestellten Registers und stellt jeden indizierten Mandanten samt Bucket
wieder her; es prüft Sperren, Prüflauf und Wissenszähler je Mandant. Fehlt ein aktiver Mandant,
bricht die Probe ab. Die lokale Übung `deploy/backup/restore-uebung-lokal.sh` verwendet die
fest verdrahtete Liste `urinet fabian-aschwanden vhf-gsk` und prüft diese Mandanten mit synthetischen
Fixtures. Die tatsächlich eingesetzte Probe und ein erfolgreicher Lauf mit dem neuen Mandanten
sind trotzdem gesondert nachzuweisen.

## Rückwege

- **Anlage fehlgeschlagen:** Ursache beheben und die Anlage mit denselben Angaben wiederholen;
  eine unterbrochene Provisionierung wird fortgesetzt. Bis Schema und Bucket vollständig
  eingerichtet sind, keinen Sicherungslauf starten. Soll der Mandant stattdessen abgebaut werden,
  zuerst die Anlage abschliessen und dann den [Mandantenabbau](./mandantenabbau.md) mit
  geprüftem Vollexport, Trockenlauf und Wartefrist durchführen; bei nicht abschliessbarer Anlage
  den freigegebenen Betriebsweg zur Bereinigung klären, keine Ressourcen eigenmächtig löschen.
- **Konto entfernen:** Das private Keycloak-Konto über die Administration entfernen; das
  bestehende Urinet-Konto und die gemeinsamen Clients bleiben bestehen.
- **Sicherungsliste zurücknehmen:** Den privaten Code erst entfernen, nachdem das Schema
  tatsächlich abgebaut ist; solange es besteht, muss es gesichert werden. Dabei alle übrigen
  Einträge erhalten und den nächsten Sicherungslauf prüfen. Bei abgebrochener Anlage ohne Schema
  die Listenänderung vor dem nächsten Sicherungslauf zurücknehmen.

## Offen für Fabian

- Geschäftsjahr-Variable im freigegebenen Betrieb prüfen und ihre Wirksamkeit nachweisen;
  die Sicherungsliste enthält seit 16.12. beide Mandanten.
- Der Workflow-Patch `privater-mandant-workflow.diff` ist laut Patchübersicht übernommen;
  die Repo-Variablen vor dem Deploy setzen. Anschliessend private Alarmzustellung und die vorbereitete private Scan-
  Zuordnung samt Schlüsselliste im Betrieb prüfen.
- Erfolgreiche produktive Restore-Probe mit dem privaten Mandanten und gegebenenfalls Anpassung
  der lokalen Übung veranlassen.
