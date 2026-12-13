# Go-Checkliste: privater Mandant

Für den geplanten Go am 18.12.2026. Platzhalter wie `<host>` und `<mandant-code>` erst im
freigegebenen Betriebsverfahren ersetzen; keine Zugangsdaten oder Betriebswerte hier eintragen.
Die Schritte erfolgen ausschliesslich über die freigegebenen Bedien- und Deploy-Wege.

## Reihenfolge

1. **Seed bereitstellen:** Das freigegebene Image mit `seed/fabian-aschwanden/konfiguration.json`
   deployen. Der Seed führt das Kalenderjahr (`geschaeftsjahrEnde: 12-31`), aktiviert die private
   Steuerfunktion und übernimmt die Kategorien der privaten Vorlage. Krankheits- und
   Zahnarztkosten bleiben gesperrt. Die KI-Texte sind nicht freigegeben.
2. **Mandant anlegen:** Im Wartungsfenster die API anhalten und den Admin-Befehl über den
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
   über den freigegebenen Betriebsweg prüfen. `ARCHIV_MANDANTEN` der Sicherung um
   `<mandant-code>` ergänzen: Beim ersten Lauf für den neuen Mandanten wird bewusst ein
   vollständiger Bucket-Export angelegt (`deploy/backup/README.md`).
3. **Keycloak:** Für denselben Menschen ein zweites Benutzerkonto mit Attribut
   `mandant=<mandant-code>` und Rolle `inhaber` einrichten und einen eigenen Passkey registrieren.
   Der Claim `mandant` ist einwertig; eine Google-Identität lässt sich nur an einen
   Keycloak-Benutzer binden. Die Anmeldung beider Konten getrennt prüfen.
4. **Geschäftsjahr nach Belegdatum:** Nach Übernahme von kbgjprivat die dort implementierte
   Konfiguration `archiv.mandant.geschaeftsjahr-folgt-belegdatum` um `<mandant-code>` ergänzen;
   den tatsächlichen Variablennamen und den Deploy-Weg erst aus dem gemergten Stand übernehmen.
   Der bisherige Stand behandelt nur `urinet` entsprechend. Ohne diese Ergänzung ist der
   Jahreswechsel-Prüfpunkt unten nicht erfüllt.
5. **Scan-Eingang, nur bei privaten Scans:** `ARCHIV_SCAN_MANDANTEN` um eine eindeutige
   Zuordnung eines eigenen SFTP-Benutzers zu `<mandant-code>` ergänzen und den zugehörigen
   öffentlichen Schlüssel über den vorgesehenen Betriebsweg hinterlegen. Keine Schlüsselwerte
   hier eintragen. Zuordnung, Rechte und Zielmandant vor Verwendung prüfen.
6. **Benachrichtigungen:** Den Empfänger für
   `archiv.benachrichtigung.empfaenger.<mandant-code>` über den freigegebenen Deploy-Weg
   konfigurieren und die Zustellung prüfen. Empfängerwerte nicht hier eintragen.

## Nach dem Go prüfen

- [ ] Mit dem privaten Konto anmelden; die Steuerseite ist sichtbar.
- [ ] Einen synthetischen Testbeleg mit Belegdatum 2026 und Eingang 2027 erfassen und bestätigen:
      Das Geschäftsjahr ist 2026. Dies setzt Schritt 4 voraus.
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

## Offen für Fabian

- Übernahme und Deploy-Einstellung von kbgjprivat sowie tatsächlichen Variablennamen bestätigen.
- Sicherungsliste, Empfänger und gegebenenfalls Scan-Zuordnung im freigegebenen Betrieb ergänzen;
  die bestehende Compose-Datei enthält nur die bisherige Scan-Zuordnung und den bisherigen
  mandantenspezifischen Empfänger.
- Erfolgreiche produktive Restore-Probe mit dem privaten Mandanten und gegebenenfalls Anpassung
  der lokalen Übung veranlassen.
