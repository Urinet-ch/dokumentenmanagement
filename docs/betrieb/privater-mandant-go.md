# Go-Checkliste: privater Mandant

Für den geplanten Go am 18.12.2026. Platzhalter wie `<host>` und `<mandant-code>` erst im
freigegebenen Betriebsverfahren ersetzen; keine Zugangsdaten oder Betriebswerte hier eintragen.
Die Schritte erfolgen ausschliesslich über die freigegebenen Bedien- und Deploy-Wege.

## Reihenfolge

1. **Seed bereitstellen:** Das freigegebene Image mit `backend/src/main/resources/seed/fabian-aschwanden/konfiguration.json`
   deployen. Der Seed führt das Kalenderjahr (`geschaeftsjahrEnde: 12-31`), aktiviert die private
   Steuerfunktion und übernimmt die Kategorien der privaten Vorlage. Krankheits- und
   Zahnarztkosten bleiben gesperrt. Die KI-Texte sind nicht freigegeben.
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
     -f <compose-datei> run --rm --no-deps -T -l traefik.enable=false migration \
     sh -c 'exec java $JAVA_OPTS_APPEND -jar /deployments/quarkus-run.jar mandant anlegen fabian-aschwanden --name "fabianAschwanden"'
   ```

   Ohne `--geschaeftsjahr-ende` verwendet die Provisionierung den Seedwert `12-31`. Exit 0
   bedeutet Erfolg; bei anderem Exit abbrechen und Ursache prüfen. Danach Migration und Readiness
   über den freigegebenen Betriebsweg prüfen und die API unter weiter wirksamem Schreibschutz
   wieder starten. Vor dem Go zusätzlich [Mandantenbereitschaft prüfen](./mandant-pruefen.md):
   Das Kommando läuft in einem separaten Wegwerf-Container des Dienstes `api`, nicht als zweite JVM
   im laufenden Container. Seine Umgebung muss die Belegdatum-Liste aus Schritt 3 enthalten;
   nicht prüfbare Punkte sind separat nachzuweisen. Den dafür benötigten zusätzlichen Speicher
   und das Betriebsbudget vor dem Aufruf prüfen.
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
4. **Ersten Inhaber einladen:** Beide Mandanten verwenden denselben Realm und dieselben Clients.
   Ein Keycloak-Benutzer gehört mit genau einem `mandant`-Attribut zu genau einem Mandanten; für
   dieselbe Person im zweiten Mandanten ist ein separates Konto nötig. Das bestehende UriNet-Konto
   nicht verschieben, umbenennen oder mit dem privaten Konto zusammenführen.

   Im freigegebenen Bedienweg für Admin-Kommandos den ersten Inhaber des privaten Mandanten
   einladen. Das Kommando legt den Benutzer mit `mandant=fabian-aschwanden` und Rolle `inhaber`
   an und sendet die Einladung über Keycloak. Nur Platzhalter einsetzen; keine Zugangsdaten,
   Passwörter oder Einladungslinks in ein Protokoll übernehmen:

   ```sh
   archiv mandant inhaber-einladen fabian-aschwanden \
     --benutzer <benutzername> --email <adresse> \
     --vorname <vorname> --nachname <nachname> --wer <betreiberkennung>
   ```

   Die eingeladene Person bestätigt ihre Adresse, setzt ihr Passwort und richtet TOTP ein.
   TOTP ist für Passwortanmeldungen erforderlich. Ein Passkey ist ein zusätzlicher, optionaler
   Anmeldeweg und ersetzt dort Passwort plus TOTP; er ist keine Voraussetzung für die Einladung.
   Prüfen, dass das Konto nur ein Mandantenattribut mit dem Wert `fabian-aschwanden` und die
   Rolle `inhaber` hat. Danach separat anmelden und den Token-Claim `mandant` sowie die Rolle
   `inhaber` prüfen, ohne den Token zu speichern. Dieser Token-Test bestätigt nur Claim und Rolle;
   er belegt nicht die Zugriffstrennung. Die automatisierte Gegenprobe für Verwaltungszugriffe
   liefert `VerwaltungIsolationTest`; die Konten beider Mandanten im Go-Ablauf zusätzlich getrennt testen.
   Eine Google-Identität kann nicht gleichzeitig an zwei Keycloak-Konten gebunden werden.
   Vor dem Go den [Realm-Abgleich](./realm-abgleich.md) durchführen und Abweichungen klären.
5. **Scan-Eingang, nur bei privaten Scans:** Eine eindeutige Zuordnung eines eigenen
   SFTP-Benutzers zu `<mandant-code>` und der zugehörige öffentliche Schlüssel sind erforderlich.
   Die Compose-Datei enthält derzeit nur die bestehende Zuordnung in `ARCHIV_SCAN_MANDANTEN`;
   ein freigegebener Deploy-Weg zur Ergänzung ist hier nicht belegt. Private Scans bis zur
   Klärung geschlossen lassen. Danach Zuordnung, Rechte und Zielmandant vor Verwendung prüfen.
6. **Benachrichtigungen:** Den Empfänger für
   `archiv.benachrichtigung.empfaenger.<mandant-code>` konfigurieren und die Zustellung prüfen.
   Der vorhandene Deploy-Weg übergibt nur den Empfänger für `urinet`; für den privaten Mandanten
   ist kein entsprechender Weg belegt. Ohne freigegebene Ergänzung und nachgewiesene Zustellung
   diesen Prüfpunkt nicht als erfüllt markieren. Empfängerwerte nicht hier eintragen.
7. **Öffentliche Go-Probe:** Vor dem Go und nach jedem Deploy die
   [öffentliche Probe](./go-probe.md) ausführen. Liveness ersetzt die interne Readiness-Prüfung nicht.

## Nach dem Go prüfen

- [ ] Mit dem privaten Konto anmelden; die Steuerseite ist sichtbar.
- [ ] Der Anmeldetoken des privaten Inhabers enthält genau `mandant=fabian-aschwanden` und die
      Rolle `inhaber`; die Anmeldung verlangt Passwort und TOTP oder verwendet einen eingerichteten
      Passkey.
- [ ] Frühestens 2027 einen synthetischen Testbeleg mit Belegdatum 2026 erfassen und bestätigen:
      Der tatsächliche Eingang liegt 2027 und das Geschäftsjahr ist 2026. Dies setzt Schritt 3
      voraus; am 18.12.2026 kann dieser konkrete Jahreswechsel nicht als bestanden gelten.
- [ ] Mandantenisolation in beide Richtungen prüfen: Das Urinet-Konto sieht keine privaten
      Dokumente, das private Konto keine Urinet-Dokumente. Der Token-Claim allein belegt diese
      Zugriffstrennung nicht; `VerwaltungIsolationTest` ist die automatisierte Gegenprobe für Verwaltungszugriffe.
- [ ] Den ersten erfolgreichen Sicherungslauf samt Vollexport und Inventar für
      `<mandant-code>` nachweisen.
- [ ] Eine Restore-Probe mit dieser Sicherung durchführen und die Abdeckung des privaten
      Mandanten im Ergebnis nachweisen.

**Restore-Abdeckung im Code:** `RestoreProbeKommando` verlangt im Sicherungsindex alle aktiven
Mandanten des wiederhergestellten Registers und stellt jeden indizierten Mandanten samt Bucket
wieder her; es prüft Sperren, Prüflauf und Wissenszähler je Mandant. Fehlt ein aktiver Mandant,
bricht die Probe ab. Die lokale Übung `deploy/backup/restore-uebung-lokal.sh` verwendet dagegen
fest nur `urinet` und `vhf-gsk`; sie belegt den privaten Mandanten nicht. Die tatsächlich
eingesetzte Probe und ein erfolgreicher Lauf mit dem neuen Mandanten sind gesondert nachzuweisen.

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

- Sicherungsliste und Geschäftsjahr-Variable im freigegebenen Betrieb ergänzen und die
  Wirksamkeit nachweisen.
- Freigegebenen Deploy-Weg für den privaten Benachrichtigungsempfänger und, falls private Scans
  vorgesehen sind, für deren Zuordnung und Schlüsselhinterlegung klären.
- Zeitpunkt und Freigabeweg für den Jahreswechseltest klären: Der verlangte tatsächliche Eingang
  2027 liegt nach dem geplanten Go am 18.12.2026.
- Erfolgreiche produktive Restore-Probe mit dem privaten Mandanten und gegebenenfalls Anpassung
  der lokalen Übung veranlassen.
