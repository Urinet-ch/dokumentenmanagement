# Go-Checkliste: privater Mandant

Für den geplanten Go am 18.12.2026. Platzhalter wie `<host>` und `<mandant-code>` erst im
freigegebenen Betriebsverfahren ersetzen; keine Zugangsdaten oder Betriebswerte hier eintragen.
Die Schritte erfolgen ausschliesslich über die freigegebenen Bedien- und Deploy-Wege.

## Reihenfolge

1. **Seed bereitstellen:** Das freigegebene Image mit `seed/fabian-aschwanden/konfiguration.json`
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

   Im Wartungsfenster die API anhalten und den Admin-Befehl über den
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
   über den freigegebenen Betriebsweg prüfen. Vor dem Go zusätzlich
   [Mandantenbereitschaft prüfen](./mandant-pruefen.md); nicht prüfbare Punkte separat nachweisen.
3. **Geschäftsjahr nach Belegdatum:** Die Anwendungskonfiguration
   `archiv.mandant.geschaeftsjahr-folgt-belegdatum` über die GitHub-Variable
   `ARCHIV_MANDANT_GESCHAEFTSJAHR_FOLGT_BELEGDATUM` um `fabian-aschwanden` ergänzen:
   kommagetrennte Liste **ohne Leerzeichen**, zum Beispiel `urinet,fabian-aschwanden`;
   bestehende Einträge erhalten. #1335 und der Workflow-Support aus #1340 sind gemergt;
   die Variable danach setzen und deployen. Der Deploy-Workflow übergibt sie bereits an den
   API-Dienst (`.github/workflows/infomaniak-deploy.yml`). Danach prüfen, dass der Wert
   in der Umgebung des API-Dienstes angekommen ist (siehe
   [Start Echtbelege](./start-echtbelege.md#geschäftsjahr-nach-belegdatum)).
   Ohne diese Ergänzung ist der Jahreswechsel-Prüfpunkt unten nicht erfüllt.
4. **Keycloak:** Für denselben Menschen ein zweites Benutzerkonto mit Attribut
   `mandant=<mandant-code>` und Rolle `inhaber` einrichten und einen eigenen Passkey registrieren.
   Der Claim `mandant` ist einwertig; eine Google-Identität lässt sich nur an einen
   Keycloak-Benutzer binden. Die Anmeldung beider Konten getrennt prüfen. Vor dem Go den
   [Realm-Abgleich](./realm-abgleich.md) durchführen und Abweichungen klären.
5. **Scan-Eingang, nur bei privaten Scans:** `ARCHIV_SCAN_MANDANTEN` um eine eindeutige
   Zuordnung eines eigenen SFTP-Benutzers zu `<mandant-code>` ergänzen und den zugehörigen
   öffentlichen Schlüssel über den vorgesehenen Betriebsweg hinterlegen. Keine Schlüsselwerte
   hier eintragen. Zuordnung, Rechte und Zielmandant vor Verwendung prüfen.
6. **Benachrichtigungen:** Den Empfänger für
   `archiv.benachrichtigung.empfaenger.<mandant-code>` über den freigegebenen Deploy-Weg
   konfigurieren und die Zustellung prüfen. Empfängerwerte nicht hier eintragen.
7. **Öffentliche Go-Probe:** Vor dem Go und nach jedem Deploy die
   [öffentliche Probe](./go-probe.md) ausführen. Liveness ersetzt die interne Readiness-Prüfung nicht.

## Nach dem Go prüfen

- [ ] Mit dem privaten Konto anmelden; die Steuerseite ist sichtbar.
- [ ] Einen synthetischen Testbeleg mit Belegdatum 2026 und Eingang 2027 erfassen und bestätigen:
      Das Geschäftsjahr ist 2026. Dies setzt Schritt 3 voraus.
- [ ] Mandantenisolation in beide Richtungen prüfen: Das Urinet-Konto sieht keine privaten
      Dokumente, das private Konto keine Urinet-Dokumente.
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

- Merge von #1340 abwarten und die GitHub-Variable anschliessend setzen.
- Sicherungsliste, Empfänger und gegebenenfalls Scan-Zuordnung im freigegebenen Betrieb ergänzen;
  die bestehende Compose-Datei enthält nur die bisherige Scan-Zuordnung und den bisherigen
  mandantenspezifischen Empfänger.
- Erfolgreiche produktive Restore-Probe mit dem privaten Mandanten und gegebenenfalls Anpassung
  der lokalen Übung veranlassen.
