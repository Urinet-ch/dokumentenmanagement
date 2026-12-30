# Vorflug-Prüfung vor dem Deploy

`tools/wechsel/vorflug.sh` prüft lesend referenzierte Secret- und Variablennamen sowie ausgewählte
Variablenwerte und die Compose-Stufe. Es ändert nichts und gibt keine Secret- oder Variablenwerte
aus, nur Urteile mit festen Begründungen je Name. Es prüft nicht alle Deploy-Voraussetzungen.

```sh
tools/wechsel/vorflug.sh --repo Urinet-ch/dokumentenmanagement
```

Voraussetzung: `gh` angemeldet mit Leserecht auf Secrets und Variablen des Repos (Namen).
Die Liste der benötigten Secrets und Variablen liest das Skript aus
`.github/workflows/infomaniak-deploy.yml` anhand der dort referenzierten Namen. Welche Namen optional
sind, ist dagegen im Skript festgelegt und muss bei Workflow-Änderungen gesondert nachgeführt werden.
Ohne `--repo` gilt das aktuelle Repo; mit `--umgebung <name>` lässt sich die Umgebung wählen,
sonst gilt `produktion`.
Bei der Werteprüfung hat die gewählte Umgebung Vorrang vor dem Repo; nur wenn dort keine Variable
gesetzt ist, gilt der Repo-Wert. Ausnahme: `DEPLOY_AKTIV` wird ausschliesslich im Repo gelesen,
weil die Job-Bedingung keine Umgebungsvariablen kennt. Ist ein vorhandener Wert nicht lesbar,
meldet der Vorflug `FEHLT`; sind die Variablenlisten nicht lesbar, endet er mit Exit 2.

| Prüfung | Ergebnis |
|---|---|
| Pflicht-Secret fehlt (Repo oder Umgebung `produktion`) | `FEHLT`, Exit 1 |
| `ARCHIV_DATA_KEY_VORHER` nicht gesetzt | `HINWEIS` (nur bei Datenschlüssel-Rotation nötig) |
| Pflicht-Variable fehlt | `FEHLT`, Exit 1 |
| Optionale Variable fehlt (Scan-Zuordnung, Geschäftsjahr-Liste, Sicherungsüberwachung, Zugangsschalter) | `HINWEIS` |
| `ARCHIV_LANDSPERRE`, `ARCHIV_ANMELDUNG_NUR_TAILNET`, `ARCHIV_NUR_TAILNET_NOTAUS` hat einen nichtleeren Wert ausser `ein` oder `aus` | `FEHLT`; leer gilt als Standard |
| `ARCHIV_LANDSPERRE=aus` oder `ARCHIV_NUR_TAILNET_NOTAUS=ein` | `HINWEIS`: Notfallvariante ist gesetzt |
| `ARCHIV_TAILNET_BEREICHE` nicht gesetzt, wenn `ARCHIV_ANMELDUNG_NUR_TAILNET=ein` | `FEHLT` |
| `ARCHIV_TAILNET_BEREICHE` nicht gesetzt, wenn die Anmeldevariante nicht aktiv ist | `HINWEIS` |
| `ARCHIV_TAILNET_BEREICHE` gesetzt | `OK` |
| `DEPLOY_AKTIV` fehlt als Repo-Variable oder hat einen anderen Wert als `true` | `FEHLT` (GitHub überspringt den Deploy sonst); einen leeren Wert meldet der Vorflug nicht, der Deploy läuft auch dann nicht |
| `ARCHIV_UEBERWACHUNG_SICHERUNG_AKTIV` weder `true` noch `false` | `FEHLT` |
| `ARCHIV_MANDANT_GESCHAEFTSJAHR_FOLGT_BELEGDATUM` keine gültige kommagetrennte Mandantenliste | `FEHLT` |
| `ARCHIV_SCAN_MANDANTEN` ungültige Zuordnung | `FEHLT` (die Schlüsselzeilen je Benutzer prüft der Deploy selbst, das Secret ist nicht lesbar) |
| `ARCHIV_ALARM_EMPFAENGER_URINET`, `ARCHIV_VERTRAUENSWUERDIGE_PROXY_NETZE`, `ARCHIV_SFTP_ALLOWED_CIDRS` | `HINWEIS`: als Secret nicht lesbar, das Format prüft der Deploy vor dem Zugriff auf den Server |
| `ARCHIV_STUFE` in `deploy/infomaniak/compose.yml` | `OK` bei Stufe B; sonst oder bei fehlender Compose-Datei `FEHLT`, Exit 1 |

Exit 0: bestanden (Hinweise erlaubt), 1: mindestens ein `FEHLT`, 2: Aufruf oder Zugriff fehlerhaft.
Der Vorflug ersetzt keinen Betriebsnachweis. Vor jedem Deploy und nach Änderungen an Einstellungen ausführen.
Die Stufenprüfung vergleicht die gefundenen `ARCHIV_STUFE`-Einträge im Repo-Stand, nicht deren Dienstzuordnung.
Der Workflow übernimmt die Compose-Datei in das Bundle; `.github/scripts/schreibe-env.sh` setzt die Stufe nicht.
Die tatsächlich laufende Stufe prüft der Vorflug nicht.
Tests: `tools/tests/vorflug-test.sh` (benötigen `python3`).
