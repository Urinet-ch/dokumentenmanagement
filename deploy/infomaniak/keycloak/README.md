# Keycloak

## Theme und Benachrichtigung

Der Realm-Export wählt das Login- und E-Mail-Theme `urinet-archiv`; der Client für VHF/GSK kann sein eigenes
Login-Theme weiter wählen. Ein bestehender Realm wird beim Import nicht aktualisiert: Die Umstellung seiner
Theme-Einstellungen und der Versand an ein echtes Postfach sind Betriebsnachweise.
Der Test-Realm der Dev Services verwendet weiterhin das eingebaute Theme, da das Dev-Services-Image keine
Projekt-Themes enthält; `RealmExportKeycloakTest` prüft das ausgelieferte Theme mit einem eigenen Keycloak.

Die Mitteilung an die bisherige Adresse versendet das Archiv, nicht Keycloak (Spec 06, 3.14). Vorgesehener Text
für die noch ausstehende Anbindung:

> **UriNet Archiv: E-Mail-Adresse geändert**
>
> Die E-Mail-Adresse für Ihren Zugang zum UriNet Archiv wurde geändert. Falls Sie diese Änderung nicht erwartet
> haben, wenden Sie sich umgehend an die Verwaltung.

## Verwaltungsclient und SMTP (Aufgabe 19.3)

Der bestehende Realm wird nicht erneut importiert. Die Vorlage
[`verwaltung-einrichten-vorlage.sh`](./verwaltung-einrichten-vorlage.sh) richtet den Verwaltungsclient und seine drei
Rollen, den Scope `kc-admin-api` und SMTP ein. Eine vorhandene Passwort-Richtlinie bleibt erhalten; wenn keine
gesetzt ist, richtet die Vorlage die bisherige Grundrichtlinie ein. Sie läuft in einem Wegwerf-Container mit
`jq` und bereits für den Realm authentifiziertem `kcadm.sh` (vollständiger Aufruf für die VPS im Abschnitt
«Passkey-Realm nachrüsten», dort auch zu `jq`). Die Secret-Dateien
`/run/secrets/keycloak_verwaltung_secret` und `/run/secrets/keycloak_smtp_passwort` werden dort eingehängt; die
SMTP-Angaben `SMTP_HOST`, `SMTP_PORT`, `SMTP_BENUTZER` und `SMTP_ABSENDER` kommen vom Betreiber. Die Vorlage verwendet
SMTP mit Authentifizierung und STARTTLS und legt temporäre JSON-Dateien ausschliesslich mit Rechten 600 an. Bestehende
unerwartete direkte Rollen des Dienstkontos führen zum Abbruch, statt sie stillschweigend zu verändern.

Die Vorlage überträgt das SMTP-Passwort in die Realm-Konfiguration; der Secret-Mount allein aktualisiert den Realm
nicht. Bei einem Wechsel des Passworts ist die Vorlage erneut auszuführen. Die übrigen Realm-Änderungen und die
Betriebsnachweise von 19.3 bleiben Aufgabe des Betreibers.

**Vor dem Deploy:** Der Workflow ist ergänzt; Fabian muss die
beiden GitHub-Secrets hinterlegen. Erst dann liefert das Bundle die beiden Dateien, die Compose voraussetzt. Die
Admin-Adresse und das Dienstkonto-Secret werden gemeinsam aktiviert; Realm und Dienstkonto müssen zuvor eingerichtet
sein. Die Aufgabe bleibt offen, bis die
Betriebsnachweise erbracht sind.

Der lokale Test verwendet ausschliesslich synthetische Werte und zwei eigene Wegwerf-Container:

```bash
bash deploy/infomaniak/keycloak/test/verwaltung-einrichten-keycloak-test.sh
```

Die Vorlage für die Übernahme der eingeschränkten Rollen-Scopes eines bestehenden Realms und der Rückweg stehen im
[Übernahmeprotokoll](../../../docs/betrieb/keycloak-full-scope.md). Die Einrichtungsvorlage legt neue
Verwaltungsclients mit eingeschränktem Scope an; bestehende Clients schaltet sie nicht selbständig um.
Die beiden Vorlagen lassen sich ohne Keycloak mit `bash deploy/infomaniak/keycloak/test/verwaltung-einrichten-vorlage-test.sh`
und `bash deploy/infomaniak/keycloak/test/full-scope-abschalten-vorlage-test.sh` prüfen.

## Google-IdP

Der Realm-Export enthält den deaktivierten Provider `google`, beide Anmeldeflows und die Ereignistypen. `start.sh` kann
`google_client_id` und `google_client_secret` aus `/run/secrets/` lesen und die Werte beim erstmaligen Import als
`GOOGLE_CLIENT_ID` und `GOOGLE_CLIENT_SECRET` bereitstellen, wenn beide nicht leer sind. Fehlt einer, werden beide beim
Realm-Import leer übergeben; der Provider im Export bleibt deaktiviert. Das Produktions-Compose-File bindet die Dateien
noch nicht ein: Der Deploy-Workflow muss sie erst nach dem Entscheid zu OAuth-Client und GitHub-Secrets
(`GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`) bereitstellen.

`--import-realm` überspringt einen Realm, der bereits in der Datenbank vorhanden ist. Die Vorlage
[`google-idp-einrichten-vorlage.sh`](./google-idp-einrichten-vorlage.sh) bildet darum die einmalige Nachrüstung ab. Sie
ist für einen Wegwerf-Container mit authentifiziertem `kcadm.sh`, `jq` und Secret-Dateien unter
`/run/secrets/google_client_id` und `/run/secrets/google_client_secret` gedacht. Die Vorlage wurde mit einem
`kcadm.sh`-Stub und synthetischen Testwerten geprüft, aber nicht gegen einen bestehenden Realm oder einen Betriebsserver
ausgeführt. Sie legt den Provider absichtlich deaktiviert an.

Zum Verknüpfen eines Kontos ausschliesslich als Administrator:

```bash
kcadm.sh create "users/$KC_USER_ID/federated-identity/google" -r urinet-archiv \
  -s identityProvider=google -s "userId=$GOOGLE_SUB" -s "userName=$GOOGLE_SUB"
```

Zum Lösen der Verknüpfung und Beenden aller Benutzersitzungen:

```bash
kcadm.sh delete "users/$KC_USER_ID/federated-identity/google" -r urinet-archiv
kcadm.sh create "users/$KC_USER_ID/logout" -r urinet-archiv
```

Die Shell- und Stub-Prüfung läuft mit:

```bash
bash -n deploy/infomaniak/keycloak/google-idp-einrichten-vorlage.sh
bash deploy/infomaniak/keycloak/test/google-idp-einrichten-vorlage-test.sh
bash -n deploy/infomaniak/keycloak/start.sh
bash deploy/infomaniak/keycloak/test/start-test.sh
```
`start-test.sh` belegt nur, dass leere oder nur aus Leerraum bestehende Werte als leere Umgebung ankommen; der Provider bleibt, weil der Export ihn fest mit `enabled: false` führt. Der Test läuft nicht in der CI.

## Passkey-Realm nachrüsten (Aufgabe 24.3)

Der Realm-Import wirkt nur beim ersten Start. Auf einem früher importierten Realm (Stufe A) zieht die Vorlage
[`passkey-einrichten-vorlage.sh`](./passkey-einrichten-vorlage.sh) die Änderungen aus Aufgabe 24.1 per `kcadm.sh` nach; die
Quelle ist [`deploy/keycloak/realm-export.json`](../../keycloak/realm-export.json). Sie ändert, nur wenn etwas abweicht:

- Richtlinie «WebAuthn Passwordless»: Name «UriNet Archiv», Relying-Party-ID aus `ARCHIV_PASSKEY_RP_ID`, Attestation `none`,
  auffindbarer Schlüssel und Benutzerverifikation `required`, `passkeysEnabled`, Mediation `conditional`.
- Flow: In `browser-totp-pflicht-formulare` ersetzt der Teilflow `browser-passkey-otp` (CONDITIONAL, Priorität 20) das direkte
  TOTP-Formular; er enthält `conditional-credential` (Konfiguration `otp-nur-ohne-passkey`: `webauthn-passwordless`,
  `included=false`) und das TOTP-Formular. Ohne Passkey-Anmeldung bleibt TOTP also Pflicht. Der Realm-`browserFlow`
  `browser-totp-pflicht` und alle anderen Flows bleiben unberührt. Zuerst entsteht der vollständige Teilflow, erst danach
  entfällt das direkte TOTP-Formular: Zu keinem Zeitpunkt gibt es eine Anmeldung ohne zweiten Faktor.
- Required Actions `webauthn-register-passwordless` (Priorität 60) und `delete_credential` (70): aktiv, nicht Standard.
- Kontoverwaltung: Der Client `account-console` darf die Rollen `manage-account` und `view-profile` des Clients `account`
  verwenden (sonst fehlt der Bereich «Anmelden»).
- Nur mit `--ereignisse`: Die Ereignistypen `UPDATE_CREDENTIAL` und `REMOVE_CREDENTIAL` kommen zu `enabledEventTypes` hinzu
  (Req 10.7). **Entscheid von Fabian (25.11.2026): Die Ereignisse werden aktiviert; der Standardaufruf auf der VPS enthält
  `--ereignisse`.** Ohne die Option bleiben sie unverändert. Sind die Ereignisse des Realms ausgeschaltet oder ist
  `enabledEventTypes` leer, bricht die Vorlage ab (Meldung, Exit 1), statt zu raten.

Die Vorlage bricht mit einer Meldung ab (Exit 1), statt zu raten, wenn der Zustand nicht zum Export passt: anderer `browserFlow`,
bereits eine andere Relying-Party-ID (bestehende Passkeys würden ungültig), unerwartete Ausführungen im Formular-Flow oder
Teilflow, mehrdeutige Clients. Beim Einrichten (ohne `--pruefen`) läuft zuerst ein Probelauf ohne Änderung; bricht er ab, ist nichts
verändert. Nach dem Einrichten prüft sich die Vorlage im selben Lauf selbst nach.

```text
passkey-einrichten-vorlage.sh [--pruefen] [--ereignisse]
  --pruefen     nur lesen: Exit 0 = nichts zu tun, Exit 10 = Änderungen nötig, Exit 1 = Fehler oder unerwarteter Zustand
  --ereignisse  zusätzlich die Ereignistypen aktivieren (Entscheid 25.11.2026: im Standardaufruf auf der VPS enthalten)
Umgebung: ARCHIV_PASSKEY_RP_ID (Pflicht: nur der Host, ohne Schema, Port und Pfad), KC_REALM (urinet-archiv), KCADM
```

Die Relying-Party-ID ist der Host der App-Basisadresse ohne Port, abgeleitet wie in [`start.sh`](./start.sh). Das Hilfsskript
`vorlage-ausfuehren.sh` leitet sie im Wegwerf-Container aus `ARCHIV_BASIS_URL` ab; der Wert steht nie im Repo.

### Ausführung auf der VPS (Wegwerf-Container)

Nie per `docker exec` im laufenden Keycloak (zweite JVM, `mem_limit`; siehe
[Haupt-README, «Admin-Kommandos auf der VPS»](../../../README.md#admin-kommandos-auf-der-vps)). Der Wegwerf-Container
nutzt das Image `archiv:kc-current` und die Einstellungen des Dienstes `kc` (Netz `intern`, nicht-root,
schreibgeschützt, `mem_limit`, Secret `keycloak_admin`), startet aber nur `bash` und nicht Keycloak.

**`jq` fehlt im Keycloak-Image.** Geprüft an einem aus `deploy/infomaniak/keycloak/Dockerfile` gebauten Image: Sicher belegt ist `bash`;
`jq`, `curl` und `awk` fehlen. Die Vorlagen (Passkey und 19.3) brauchen `jq`. Einmalig wird eine statische `jq`-Datei aus dem
offiziellen Hilfs-Image `ghcr.io/jqlang/jq` (mehrarchitektur, auf Digest festgelegt) geholt und nur lesend eingehängt; das
Keycloak-Image bleibt unverändert:

```sh
sudo mkdir -p /opt/archiv-werkzeuge/keycloak
sudo docker rm -f urinet-jq-holen 2>/dev/null
sudo docker create --platform linux/amd64 --name urinet-jq-holen \
  ghcr.io/jqlang/jq:1.7.1@sha256:096b83865ad59b5b02841f103f83f45c51318394331bf1995e187ea3be937432
sudo docker cp urinet-jq-holen:/jq /opt/archiv-werkzeuge/jq
sudo docker rm urinet-jq-holen
echo "5942c9b0934e510ee61eb3e30273f1b3fe2590df93933a93d7c58b81d19c8ff5  /opt/archiv-werkzeuge/jq" | sha256sum -c -
```
`sha256sum -c` muss `OK` melden; sonst die Datei löschen und nicht verwenden. Die Prüfsumme gilt für die Datei `jq` der
Plattform `linux/amd64` (die VPS ist x86-64); sie wurde aus genau dem oben mit Digest festgelegten Image entnommen (`docker create`,
`docker cp`, `sha256sum`; ELF x86-64, statisch). Der Digest allein sichert den Inhalt des Images; die Prüfsumme der entnommenen Datei
schliesst zusätzlich eine Verwechslung der Plattform oder eine beschädigte Übertragung aus. Eine Signatur- oder
Provenance-Prüfung des Images gibt es nicht. Wird das Image oder die Plattform gewechselt, die Prüfsumme neu aus dem lokal
gezogenen Image ermitteln und hier zusammen mit dem Digest ändern (der Digest steht auch im Echt-Test). Erreicht die VPS `ghcr.io`
nicht, die Datei auf einem anderen Rechner mit `--platform linux/amd64` auf dieselbe Weise holen, dieselbe Prüfsumme prüfen und per
`scp` übertragen. Die Skripte stammen aus dem gemergten Stand des Repos (Prüfsumme oder Commit notieren) und kommen auf demselben
Weg auf die VPS (`<vps>` ist der Zugang des Betreibers):

```sh
scp deploy/infomaniak/keycloak/{passkey-einrichten-vorlage.sh,verwaltung-einrichten-vorlage.sh,vorlage-ausfuehren.sh} \
  <vps>:/opt/archiv-werkzeuge/keycloak/
```
**Rechte für den Container.** Der Wegwerf-Container läuft als Benutzer 1000:1000 und hängt `jq` und das Verzeichnis `keycloak` nur
lesend ein. Bei einer `umask` von 077 auf der VPS (und beim `scp`) wären beide für ihn unlesbar. Darum auf der VPS nach dem
Ablegen (die Secret-Dateien sind davon **nicht** betroffen und werden nie geöffnet):

```sh
sudo chmod -R a+rX /opt/archiv-werkzeuge
sudo chmod a+rx /opt/archiv-werkzeuge/jq
ls -l "/opt/archiv-werkzeuge/jq" "/opt/archiv-werkzeuge/keycloak"
```
Meldet der Lauf später `Permission denied` oder `jq: not found`, ist fast immer dies die Ursache. Die Werkzeuge liegen in `/opt/archiv-werkzeuge`, nicht im Heimverzeichnis: Als root ist `$HOME` gleich `/root`, und das ist für Benutzer 1000
nicht durchsuchbar. Die Befehle stehen bewusst ohne Shell-Variable für den Pfad (eine eingefügte erste Zeile wurde abgeschnitten).


**Passkey-Vorlage, zuerst nur prüfen** (Exit 10 heisst: Änderungen nötig; `echo $?` zeigt den Exit-Code):

```sh
sudo docker compose --project-directory /srv/apps/archiv -f /srv/apps/archiv/compose.yml -f /srv/etc/archiv-compose-run.yml \
  run --rm --no-deps -T -l traefik.enable=false \
  -e KC_OPTS="-Duser.home=/tmp -XX:+UseSerialGC -Xmx96m -XX:TieredStopAtLevel=1 -Xss512k" \
  -v "/opt/archiv-werkzeuge/jq:/usr/local/bin/jq:ro" -v "/opt/archiv-werkzeuge/keycloak:/arbeit:ro" \
  --entrypoint bash kc \
  /arbeit/vorlage-ausfuehren.sh /arbeit/passkey-einrichten-vorlage.sh --pruefen
echo "Exit: $?"
```

**Standardaufruf auf der VPS** (Entscheid Fabian 25.11.2026, Req 10.7): Danach dasselbe ohne `--pruefen`, aber mit `--ereignisse`
(einrichten und nachprüfen), das heisst `… /arbeit/passkey-einrichten-vorlage.sh --ereignisse`; anschliessend noch einmal
`--pruefen --ereignisse` (erwartet Exit 0). Auch das erste `--pruefen` darf `--ereignisse` tragen, dann zählen die Ereignisse als
Abweichung mit. Probe: Nach einer Passkey-Einrichtung in der Kontoverwaltung erscheint `UPDATE_CREDENTIAL` im Ereignisprotokoll des
Realms. Die Admin-Konsole ist über Traefik nicht öffentlich; die Ereignisse werden über `kcadm` im Wegwerf-Container gelesen
(Hilfsskript `ereignisse-auflisten-vorlage.sh`, siehe «Passkey-Ereignisse auflisten»; Probe am 25.11.2026 belegt).

**Beim ersten Lauf auf der VPS (25.11.2026, Fabian) belegt:** Ausführung auf der VPS selbst, der `docker compose run`-Aufruf,
Lesbarkeit der Secret-Datei für Benutzer 1000, Erreichbarkeit von `ghcr.io` und `jq` im Container. Der Lauf mit `--ereignisse`
endete so: Prüflauf Exit 10, Einrichten Exit 0 (18 Änderungen), Nachprüfung Exit 0; ein weiterer Lauf meldet «nichts zu tun».
Lokal belegt waren zuvor die Vorlage selbst (Stub-Test und Echt-Test gegen Keycloak 26.8.2, mit `docker run`).

**Ereignis-Probe belegt (25.11.2026):** `UPDATE_CREDENTIAL` und `REMOVE_CREDENTIAL` stehen im Ereignisprotokoll, siehe «Passkey-Ereignisse auflisten».

Ist die Secret-Datei für den Benutzer 1000 nicht lesbar, meldet `vorlage-ausfuehren.sh` «Die Secret-Datei des Keycloak-Admins fehlt
oder ist leer». Die Rechte der Secrets nicht pauschal öffnen, sondern nur so anpassen, wie es der Dienst `kc` braucht.

**Verwaltungsclient und SMTP (Aufgabe 19.3)** laufen im selben Muster; zuerst, weil die Passkey-Vorlage einen funktionierenden
Realm voraussetzt. Die SMTP-Angaben sind Betriebsangaben (hier Platzhalter); `keycloak_smtp_passwort` hängt der Dienst `kc` schon
ein, `keycloak_verwaltung_secret` kommt aus der Secret-Datei des Projektverzeichnisses (Compose löst `./secrets/…` relativ dazu
auf) und muss für den Benutzer 1000 lesbar sein:

```sh
sudo docker compose --project-directory /srv/apps/archiv -f /srv/apps/archiv/compose.yml -f /srv/etc/archiv-compose-run.yml \
  run --rm --no-deps -T -l traefik.enable=false \
  -e KC_OPTS="-Duser.home=/tmp -XX:+UseSerialGC -Xmx96m -XX:TieredStopAtLevel=1 -Xss512k" \
  -e SMTP_HOST=<smtp-host> -e SMTP_PORT=<587> -e SMTP_BENUTZER=<smtp-benutzer> -e SMTP_ABSENDER=<absender-adresse> \
  -v "/opt/archiv-werkzeuge/jq:/usr/local/bin/jq:ro" -v "/opt/archiv-werkzeuge/keycloak:/arbeit:ro" \
  -v /srv/apps/archiv/secrets/keycloak_verwaltung_secret:/run/secrets/keycloak_verwaltung_secret:ro \
  --entrypoint bash kc \
  /arbeit/vorlage-ausfuehren.sh /arbeit/verwaltung-einrichten-vorlage.sh
```

Was dieses Muster leistet:

- **Anmeldung ohne Passwort im Terminal.** `vorlage-ausfuehren.sh` liest `/run/secrets/keycloak_admin` (Secret des Dienstes `kc`)
  und übergibt den Wert als `KC_CLI_PASSWORD` nur dem einen `kcadm.sh config credentials`-Prozess. Es steht weder im Befehl (Terminal,
  Verlauf, Prozessliste des Hosts) noch in der Compose-Definition noch in `docker inspect`. `kcadm.sh` verlangt ohne Terminal sonst
  `--password` im Argument; die Eingabe über Standardeingabe funktionierte in 26.8.2 ohne Terminal nicht. Anmeldung: Realm
  `master`, Benutzer `archiv-admin`, Server `http://kc-intern:8080` (intern).
- **`-Duser.home=/tmp`:** Das Dateisystem ist schreibgeschützt; die `kcadm`-Konfiguration (mit Token) liegt im tmpfs `/tmp` und
  verschwindet mit dem Container. `$HOME` genügt nicht, `kcadm` nimmt `user.home` der JVM.
- **Speicher:** Der Container erbt `mem_limit: 640m` des Dienstes `kc` zusätzlich zum laufenden Keycloak. `KC_OPTS` (nur `kcadm.sh`
  liest `KC_OPTS`, nicht `JAVA_OPTS`) hält den Heap bei 96 MiB. Jeder `kcadm`-Aufruf startet eine JVM: Lokal dauerten alle Läufe des Echt-Tests (rund ein Dutzend)
  zusammen rund eineinhalb Minuten, auf der VPS (`cpus: 0.6`) länger; nicht gleichzeitig mit einer Speichermessung (Aufgabe 1.10) oder einem Deploy starten.
- **Keine Geheimnisse in der Ausgabe.** Die Vorlagen schreiben nur Meldungen über Flows, Rollen und Einstellungen; temporäre Dateien
  liegen mit `umask 077` in einem `mktemp`-Verzeichnis, das beim Ende entfernt wird.
- **Voraussetzungen:** Der Dienst `kc` läuft und ist gesund (Namensauflösung `kc-intern` im Netz `intern`); `ARCHIV_BASIS_URL` kommt wie für
  `kc` aus der `.env` des Projekts. Das Admin-Passwort in `keycloak_admin` muss noch das des Benutzers `archiv-admin` sein.

Nach dem Lauf: `docker ps -a` zeigt keinen übriggebliebenen Container (`--rm`); bei einem Abbruch mit `docker rm -f <name>` nur den
eigenen Wegwerf-Container entfernen.

Tests (lokal, ausschliesslich synthetische Werte):

```bash
bash -n deploy/infomaniak/keycloak/passkey-einrichten-vorlage.sh
bash deploy/infomaniak/keycloak/test/passkey-einrichten-vorlage-test.sh          # kcadm-Stub, kein Docker
bash deploy/infomaniak/keycloak/test/passkey-einrichten-keycloak-test.sh         # Wegwerf-Keycloak mit dem Realm VOR 24.1
```

Der zweite Test importiert den Realm-Export vor Aufgabe 24.1 (`git show`), führt die Vorlage im Muster oben aus (nicht-root,
schreibgeschützt, `jq` eingehängt, `KC_OPTS`), prüft Richtlinie, Flow, Required Actions und Kontoverwaltung, die Wiederholung
(`--pruefen` Exit 0, kein Eingriff), `--ereignisse` und den Abbruch bei unerwartetem Zustand und führt auch die Vorlage 19.3 aus.
Mit `PASSKEY_PLAYWRIGHT_VERZEICHNIS=<Verzeichnis mit node_modules/playwright>` richtet zusätzlich ein virtueller Authenticator
(Chromium) in der Kontoverwaltung einen Passkey ein und meldet sich damit ohne Passwort und TOTP an. Mit `URINET_TEST_TMP` (unter
macOS mit Colima im Home-Verzeichnis) und `KEYCLOAK_CLIENT_IMAGE` (z. B. ein aus dem Dockerfile gebautes Image) anpassbar. Beide
Tests laufen nicht in der CI.

## Passkey-Step-up für API-Tokens nachrüsten (Spec 01, Req 2.5, A14)
Entscheid Fabian 22.12.2026: Die Ausstellung eines API-Tokens (`POST /api/v1/api-tokens`, Scopes `lesen`, `generator`, `import`)
verlangt eine frische Bestätigung mit Passkey. Der Realm-Export führt dafür im Browser-Flow `browser-totp-pflicht` zwei Stufen
(«Conditional – Level of Authentication»): Stufe 1 ist die bisherige Anmeldung (`browser-totp-pflicht-formulare` unverändert,
Konfiguration `api-token-loa-1`, Höchstdauer 36000 s), Stufe 2 verlangt `webauthn-authenticator-passwordless` (Konfiguration
`api-token-loa-2`, Höchstdauer 0, also bei jeder Anforderung neu). Der Client `archiv-pwa` meldet Stufe 2 mit `acr.loa.map`
`{"2":2}` als `acr` `2`. Stufe 2 läuft nur, wenn die PWA sie mit `acr_values=2` anfordert; die gewöhnliche Anmeldung, die
Anmeldung mit Passkey und SSO bleiben unverändert (belegt durch die `@passkey`-Szenarien gegen den Export und gegen einen
nachgerüsteten Realm).

Der Realm-Import wirkt nur beim ersten Start; der Deploy ändert den bestehenden Realm **nicht**. Auf der VPS zieht
[`passkey-step-up-vorlage.sh`](./passkey-step-up-vorlage.sh) den Step-up nach, einmalig von Hand im Wegwerf-Container wie die
anderen Vorlagen (Ablegen, `jq`, Rechte und `vorlage-ausfuehren.sh` wie im Abschnitt «Passkey-Realm nachrüsten»). Voraussetzung
ist der Stand nach `passkey-einrichten-vorlage.sh`. Die Vorlage baut den neuen Browser-Flow vollständig unter dem Hilfsnamen
`browser-totp-pflicht-neu` auf, bindet ihn mit einer einzigen Änderung des Realms, entfernt danach den alten Flow und benennt die
Hilfsnamen auf die Namen des Exports um; zu keinem Zeitpunkt gilt eine Anmeldung ohne zweiten Faktor. Ein abgebrochener Lauf
setzt beim nächsten Aufruf am erkannten Zustand fort. Dazu setzt sie `acr.loa.map` bei `archiv-pwa` und prüft den Standard-Scope
`acr` und die Required Action `webauthn-register-passwordless`. Unerwartete Zustände (anderer `browserFlow`, andere Form des
Flows, direkte Bindung des Flows an einen Client oder Identity Provider) führen zum Abbruch ohne Änderung.

```text
passkey-step-up-vorlage.sh [--pruefen]
  --pruefen  nur lesen: Exit 0 = nichts zu tun, Exit 10 = Änderungen nötig, Exit 1 = Fehler oder unerwarteter Zustand
Umgebung: KC_REALM (urinet-archiv), KCADM
```
Zeitpunkt: vor oder nach dem Deploy des Backends. Die Stufen wirken nur auf Anforderung und ändern die Anmeldung nicht; bis
die Vorlage gelaufen ist, verweigert das neue Backend jede Ausstellung über die API (403 `ZWEITER_FAKTOR_NOETIG`, das
Admin-Kommando bleibt ohne Step-up). Die Vorlage wie die anderen per `scp` nach `/opt/archiv-werkzeuge/keycloak/` legen
(`chmod -R a+rX /opt/archiv-werkzeuge`), zuerst `--pruefen` (erwartet Exit 10), dann ohne Option (einrichten und nachprüfen),
dann noch einmal `--pruefen` (erwartet Exit 0):

```sh
sudo docker compose --project-directory /srv/apps/archiv -f /srv/apps/archiv/compose.yml -f /srv/etc/archiv-compose-run.yml \
  run --rm --no-deps -T -l traefik.enable=false \
  -e KC_OPTS="-Duser.home=/tmp -XX:+UseSerialGC -Xmx96m -XX:TieredStopAtLevel=1 -Xss512k" \
  -v "/opt/archiv-werkzeuge/jq:/usr/local/bin/jq:ro" -v "/opt/archiv-werkzeuge/keycloak:/arbeit:ro" \
  --entrypoint bash kc \
  /arbeit/vorlage-ausfuehren.sh /arbeit/passkey-step-up-vorlage.sh --pruefen
echo "Exit: $?"
```
Rückweg: Der alte Flow ist nach dem Lauf entfernt; ein Rückbau heisst, `browserFlow` auf einen Flow ohne Stufen zu setzen. Das ist
nicht nötig, solange keine Anforderung mit `acr_values` kommt, denn ohne sie läuft nur Stufe 1.

**Passkey für den Inhaber registrieren** (nach dem Nachrüsten): Im Archiv «Mein Konto», «Passkeys verwalten»; in der
Kontoverwaltung unter «Passwortlos» «Passkey einrichten», nach Aufforderung mit Passwort und TOTP bestätigen, Namen vergeben und
am Gerät bestätigen. Danach in der Verwaltung «API-Tokens» ausstellen: Die Anmeldeseite verlangt nur den Passkey. Ohne
eingerichteten Passkey meldet sie «Einrichtung der Zugangsdaten erforderlich» und stellt nichts aus.

Tests (lokal, synthetische Werte, nicht in der CI):

```sh
bash -n deploy/infomaniak/keycloak/passkey-step-up-vorlage.sh
bash deploy/infomaniak/keycloak/test/passkey-step-up-keycloak-test.sh   # Wegwerf-Keycloak mit dem Realm vor dem Step-up
```
Der Echt-Test importiert den Export vor dem Step-up, führt die Vorlage aus (auch nach einem simulierten Abbruch vor und nach der
Bindung) und vergleicht Flow, Konfigurationen und `archiv-pwa` mit dem aktuellen Export, der als zweiter Realm importiert wird.

## Passkey-Ereignisse auflisten (Aufgabe 24.3, Ereignis-Probe)
Die Admin-Konsole ist über Traefik nicht öffentlich. Für die Probe aus Req 10.7 (`UPDATE_CREDENTIAL` nach dem Einrichten,
`REMOVE_CREDENTIAL` nach dem Entfernen eines Passkeys) listet
[`ereignisse-auflisten-vorlage.sh`](./ereignisse-auflisten-vorlage.sh) die Benutzerereignisse des Realms per `kcadm.sh get events`
im selben Wegwerf-Container wie die anderen Vorlagen. Das Skript liest nur (nur `get`), keine Änderung am Realm.

```text
ereignisse-auflisten-vorlage.sh [--typ <TYP>]… [--max <n>] [--seit <Tage>]
  --typ    Ereignistyp, mehrfach oder kommagetrennt (Standard UPDATE_CREDENTIAL,REMOVE_CREDENTIAL); nur A-Z, 0-9, Unterstrich
  --max    höchstens so viele Zeilen (Standard 20, höchstens 200), neueste zuerst
  --seit   Ereignisse der letzten Tage (Standard 1, höchstens 365)
Exit: 0 = mindestens ein Ereignis, 3 = keines gefunden, 1 = Fehler, 2 = Aufruf falsch
```
Die Ausgabe ist datensparsam (Req 9): Zeit (UTC), Typ, Benutzerkennung (`userId`, die UUID) und Client, dazu je Typ eine Summenzeile. Nie
Benutzername, E-Mail, IP-Adresse oder Details. Die `userId` ordnet das Ereignis dem Testbenutzer zu (in der Admin-Konsole oder über den
Benutzer-Eintrag der App). Exit 1 mit Meldung gibt es, wenn die Ereignisse des Realms ausgeschaltet sind (`eventsEnabled` false) oder
`enabledEventTypes` einen der Typen nicht enthält (dann zuerst `passkey-einrichten-vorlage.sh --ereignisse`; frühere Vorgänge fehlen).
Exit 3 heisst: nichts im Zeitraum (`--seit` erhöhen) oder der Vorgang hat kein Ereignis ausgelöst.

**Ablegen auf der VPS** (als root; die Werkzeuge liegen in `/opt/archiv-werkzeuge`, `jq` und `vorlage-ausfuehren.sh` sind dort schon). `<commit>` ist
die Commit-ID des gemergten Stands auf `main`; die Prüfsumme steht im Hinweis des PR-Textes (erst nach dem Merge verbindlich):

```sh
curl -fsSL -o /opt/archiv-werkzeuge/keycloak/ereignisse-auflisten-vorlage.sh \
  https://raw.githubusercontent.com/Urinet-ch/dokumentenmanagement/<commit>/deploy/infomaniak/keycloak/ereignisse-auflisten-vorlage.sh
echo "<sha256 aus dem PR-Text>  /opt/archiv-werkzeuge/keycloak/ereignisse-auflisten-vorlage.sh" | sha256sum -c -
chmod -R a+rX /opt/archiv-werkzeuge
```
`sha256sum -c` muss `OK` melden; sonst die Datei löschen und nicht verwenden. `chmod` ist nötig, weil der Container als Benutzer 1000 liest.

**Aufruf** (nach der Passkey-Einrichtung beziehungsweise -Entfernung in der Kontoverwaltung; `echo "Exit: $?"` zeigt 0, 3 oder 1):

```sh
docker compose --project-directory /srv/apps/archiv -f /srv/apps/archiv/compose.yml -f /srv/etc/archiv-compose-run.yml \
  run --rm --no-deps -T -l traefik.enable=false \
  -e KC_OPTS="-Duser.home=/tmp -XX:+UseSerialGC -Xmx96m -XX:TieredStopAtLevel=1 -Xss512k" \
  -v /opt/archiv-werkzeuge/jq:/usr/local/bin/jq:ro -v /opt/archiv-werkzeuge/keycloak:/arbeit:ro \
  --entrypoint bash kc \
  /arbeit/vorlage-ausfuehren.sh /arbeit/ereignisse-auflisten-vorlage.sh --typ UPDATE_CREDENTIAL --typ REMOVE_CREDENTIAL
echo "Exit: $?"
```
Die Anmeldung läuft wie bei den anderen Vorlagen über `vorlage-ausfuehren.sh` (Passwort nie im Terminal). Die Tests:
`bash deploy/infomaniak/keycloak/test/ereignisse-auflisten-vorlage-test.sh` (kcadm-Stub, kein Docker) und
`test/ereignisse-auflisten-keycloak-test.sh` (Wegwerf-Keycloak; mit `PASSKEY_PLAYWRIGHT_VERZEICHNIS` richtet ein virtueller
Authenticator einen Passkey ein und das echte `UPDATE_CREDENTIAL` wird gelistet). Beide laufen nicht in der CI. Der Lauf auf der VPS ist belegt (25.11.2026, Exit 0), auch
`REMOVE_CREDENTIAL` im Echtbetrieb (Entfernen eines Passkeys in der Kontoverwaltung); der Echt-Test gegen das Wegwerf-Keycloak entfernt selbst keinen Passkey.

**Beispielausgabe** (Echtlauf vom 25.11.2026, Benutzerkennung durch Platzhalter ersetzt; alle Ereignisse einer Benutzerkennung, Client `account-console`):

```text
13:12:00Z  UPDATE_CREDENTIAL  <benutzer-uuid>  account-console
16:01:23Z  REMOVE_CREDENTIAL  <benutzer-uuid>  account-console
16:03:09Z  UPDATE_CREDENTIAL  <benutzer-uuid>  account-console
16:03:48Z  UPDATE_CREDENTIAL  <benutzer-uuid>  account-console
Summe UPDATE_CREDENTIAL: 3
Summe REMOVE_CREDENTIAL: 1
```
Die Zeilen sind sinngemäss wiedergegeben (Zeit, Typ, Benutzerkennung, Client); das genaue Format gibt das Skript vor.

## SR-B2-05: Passwortliste

Der Realm-Export ergänzt die bestehende Richtlinie um `passwordBlacklist(haeufige-passwoerter.txt)`.
Das Keycloak-Image enthält die Liste im Datenverzeichnis. Auch die Dev Services verwenden dieselbe Datei.
Die Prüfung gilt bei Passwortvergabe und Passwortänderung; bestehende Passwörter werden nicht nachträglich geprüft.
Die Liste enthält 10'000 unterschiedliche Einträge mit mindestens zwölf Zeichen aus Kleinbuchstaben und Ziffern;
sie ist keine vollständige Liste aller häufigen Passwörter. Herkunft, Auswahl und MIT-Lizenz stehen in
[`passwortliste-lizenz.txt`](./passwortliste-lizenz.txt).

Ein bestehender Realm wird nicht erneut importiert. Die Liste muss zuerst im laufenden Keycloak-Image verfügbar
sein. Danach ergänzt [`sr-b2-05-passwortliste-vorlage.sh`](./sr-b2-05-passwortliste-vorlage.sh) die Richtlinie,
ohne andere Regeln zu ersetzen. Eine andere oder mehrdeutige Passwortliste führt zum Abbruch und muss vor einer
Änderung manuell geprüft werden. Der Aufruf erfolgt über `vorlage-ausfuehren.sh` wie bei den übrigen Vorlagen:

```text
sr-b2-05-passwortliste-vorlage.sh [--pruefen]
  --pruefen: Exit 0 = aktuell, Exit 10 = Anpassungen nötig, Exit 1 = Fehler
```

Nach dem Anwenden erneut mit `--pruefen` kontrollieren; Wiederholungen ändern nichts. Lokal prüft
`bash deploy/infomaniak/keycloak/test/sr-b2-05-passwortliste-vorlage-test.sh` die Vorlage mit synthetischen Daten.

## SR-B2-06: Realm-Ereignisse nachrüsten

Der Realm-Export aktiviert `LOGIN`, `LOGIN_ERROR`, `LOGOUT`, `CODE_TO_TOKEN`, `REFRESH_TOKEN_ERROR`,
`UPDATE_CREDENTIAL`, `REMOVE_CREDENTIAL`, `UPDATE_TOTP` und `REMOVE_TOTP`; bestehende IdP-Ereignistypen bleiben
erhalten. Benutzer- und Admin-Ereignisse werden gemäss Spec 06 Req 9 400 Tage aufbewahrt;
eine längere bestehende Aufbewahrung der Benutzerereignisse bleibt erhalten. Die Repräsentation der Admin-Ereignisse ist ausgeschaltet.
Zusätzliche Ereignis-Listener werden nicht aktiviert.

Der Import wirkt nur bei einer neuen Realm-Anlage. Für einen bestehenden Realm gleicht
[`sr-b2-06-ereignisse-vorlage.sh`](./sr-b2-06-ereignisse-vorlage.sh) nur die Ereigniseinstellungen aus. Die Vorlage
ergänzt die erforderlichen Typen, behält vorhandene Typen bei und ist wiederholbar:

```text
sr-b2-06-ereignisse-vorlage.sh [--pruefen]
  --pruefen: Exit 0 = aktuell, Exit 10 = Anpassungen nötig, Exit 1 = Fehler
```

Aufruf mit einem bereits für den Realm angemeldeten `kcadm.sh` und `jq`:

```sh
bash sr-b2-06-ereignisse-vorlage.sh --pruefen
bash sr-b2-06-ereignisse-vorlage.sh
```

Der lokale Stub-Test verwendet synthetische Einstellungen und benötigt keinen Keycloak:
`bash deploy/infomaniak/keycloak/test/sr-b2-06-ereignisse-vorlage-test.sh`.

## SR-B2-01: Realm auf Stufe A nachrüsten

Der Realm-Import wirkt nur bei der Erstanlage. Auf einer bestehenden Stufe A die folgenden Einstellungen anhand von
[`realm-export.json`](../../keycloak/realm-export.json) angleichen:

1. In den Realm-Einstellungen Refresh-Token-Widerruf und Rotation aktivieren sowie die dort festgelegten maximalen und
   Leerlauf-Laufzeiten der Offline-Sitzungen setzen.
2. Aus der zusammengesetzten Standardrolle `default-roles-urinet-archiv` die Rolle `offline_access` entfernen.
3. Beim Client `archiv-pwa` die Standard-Scopes mit dem Export abgleichen und alle optionalen Scopes entfernen.
4. Keine zusätzliche Rolle zuweisen: Das bestehende `manage-users`-Recht von `realm-management` deckt auch den
   benutzerspezifischen Widerruf von Einwilligungen über die Admin-API ab.
5. Bestehende Einwilligungen und Offline-Sitzungen des Clients `archiv-pwa` widerrufen. Den Abschluss erst bestätigen,
   wenn keine solche Sitzung mehr besteht.

Danach die wirksamen Realm-Einstellungen, Scope-Zuordnungen und den Widerruf einer vorhandenen Einwilligung prüfen.
Keine anderen Clients oder Benutzersitzungen ändern. Der Nachweis `RealmExportKeycloakTest` prüft den Export gegen einen
frisch importierten Keycloak; er ersetzt die Prüfung der bestehenden Stufe A nicht.

Die Vorlage [`sr-b2-01-nachruesten-vorlage.sh`](./sr-b2-01-nachruesten-vorlage.sh) wird wie die anderen Vorlagen im
Wegwerf-Container zuerst mit `bash <vorlagenpfad>/vorlage-ausfuehren.sh <vorlagenpfad>/sr-b2-01-nachruesten-vorlage.sh --pruefen` aufgerufen
(Exit 0: nichts zu tun; Exit 10: Änderungen nötig), dann mit
`bash <vorlagenpfad>/vorlage-ausfuehren.sh <vorlagenpfad>/sr-b2-01-nachruesten-vorlage.sh` zum Angleichen und
Nachprüfen. Ein weiterer Prüflauf muss Exit 0 ergeben; `<vorlagenpfad>` bezeichnet das im Container eingehängte Verzeichnis.
Stufe A wurde am 08.12.2026 nachgerüstet. Der lokale Nachweis:
`bash deploy/infomaniak/keycloak/test/sr-b2-01-nachruesten-keycloak-test.sh` (Wegwerf-Keycloak, nicht in der CI).
Fehler bei Abfragen prüft `bash deploy/infomaniak/keycloak/test/sr-b2-01-nachruesten-vorlage-test.sh`
(kcadm-Attrappe, kein Docker).

## SR-B2-03: PWA-Rücksprungadressen

Der Client `archiv-pwa` verwendet für Anmeldung und Step-up den Rückruf `/anmeldung`, für die Abmeldung die
App-Wurzel `/`. Die Basisadresse stammt aus `ARCHIV_BASIS_URL`.

Die Vorlage [`sr-b2-03-redirect-uris-vorlage.sh`](./sr-b2-03-redirect-uris-vorlage.sh) gleicht bei einem bestehenden
Realm nur `redirectUris` und `attributes.post.logout.redirect.uris` dieses Clients ab. `--pruefen` liest nur
(Exit 0: aktuell; Exit 10: Anpassung nötig; Exit 1: Fehler). Ohne Option passt die Vorlage die Werte an und prüft
anschliessend nach. Sie ist wiederholbar; andere Client-Einstellungen bleiben unverändert.

Mit bereits angemeldetem `kcadm.sh`, `jq` und der bestehenden Konfiguration:

```sh
bash sr-b2-03-redirect-uris-vorlage.sh --pruefen
bash sr-b2-03-redirect-uris-vorlage.sh
```

Der lokale Stub-Test arbeitet mit synthetischen Client-Daten und benötigt keinen Keycloak:
`bash deploy/infomaniak/keycloak/test/sr-b2-03-redirect-uris-vorlage-test.sh`.

## Anmeldeschutz im Verwaltungs-Realm (P-B11-06)

[`verwaltung-anmeldeschutz-vorlage.sh`](./verwaltung-anmeldeschutz-vorlage.sh) gleicht im Realm `master` fünf
Einstellungen für vorübergehende Anmeldesperren an: `bruteForceProtected=true`, `failureFactor=5`,
`maxFailureWaitSeconds=900`, `waitIncrementSeconds=60` und `permanentLockout=false`.
`--pruefen` liest nur (Exit 0: nichts zu tun, 10: Änderung nötig, 1: Fehler).
Ohne Option gleicht die Vorlage ab und prüft nach; `--zurueck` schaltet ausschliesslich
`bruteForceProtected` aus und prüft nach.

Aufruf über den Wegwerf-Container wie im Abschnitt «Kontoverwaltung einschränken», mit
`/arbeit/vorlage-ausfuehren.sh /arbeit/verwaltung-anmeldeschutz-vorlage.sh --pruefen` als Container-Befehl.
Zum Angleichen `--pruefen` weglassen; für den Rückweg durch `--zurueck` ersetzen.
`vorlage-ausfuehren.sh` gibt die Ursache einer fehlgeschlagenen Anmeldung nicht aus; nach dieser Meldung nicht mehrfach
wiederholen, sondern bis zu 15 Minuten warten.

Tests: `bash deploy/infomaniak/keycloak/test/verwaltung-anmeldeschutz-vorlage-test.sh` (kcadm-Attrappe)
und `bash deploy/infomaniak/keycloak/test/verwaltung-anmeldeschutz-keycloak-test.sh` (Wegwerf-Keycloak).

## Kontoverwaltung einschränken (Aufgabe 26.2)
Spec 06, Req 11.5: In der Kontoverwaltung ändert ein Benutzer weder Benutzername, Name, E-Mail noch Mandant und verknüpft kein
Google-Konto (eine bestehende Verknüpfung darf er lösen, entschieden von Fabian am 28.11.2026). Der Realm-Export regelt das seit 26.2 selbst (Vor- und Nachname nur für `admin` änderbar; die Pflichtaktion
`idp_link` fehlt im Export). Ein früher importierter Realm zieht es mit
[`konto-einschraenken-vorlage.sh`](./konto-einschraenken-vorlage.sh) nach: Sie entfernt im Benutzerprofil bei `firstName` und
`lastName` nur `user` aus den Bearbeitungsrechten (übrige und strengere Rechte sowie Ansehen bleiben) und schaltet `idp_link`
ab, falls aktiv. Sind Benutzername, E-Mail oder Mandant für `user` änderbar oder fehlt ein Attribut, bricht sie ab (Exit 1),
statt mehr zu ändern.
`--pruefen` liest nur (Exit 0 nichts zu tun, 10 Änderungen nötig). Nach dem Einrichten prüft sie sich im selben Lauf nach.

Ablegen und Aufruf wie bei den anderen Vorlagen (Prüfsumme aus dem PR-Text, `chmod -R a+rX /opt/archiv-werkzeuge`), zuerst mit
`--pruefen`, dann ohne:

```sh
docker compose --project-directory /srv/apps/archiv -f /srv/apps/archiv/compose.yml -f /srv/etc/archiv-compose-run.yml \
  run --rm --no-deps -T -l traefik.enable=false \
  -e KC_OPTS="-Duser.home=/tmp -XX:+UseSerialGC -Xmx96m -XX:TieredStopAtLevel=1 -Xss512k" \
  -v /opt/archiv-werkzeuge/jq:/usr/local/bin/jq:ro -v /opt/archiv-werkzeuge/keycloak:/arbeit:ro \
  --entrypoint bash kc \
  /arbeit/vorlage-ausfuehren.sh /arbeit/konto-einschraenken-vorlage.sh --pruefen
echo "Exit: $?"
```
Test: `bash deploy/infomaniak/keycloak/test/konto-einschraenken-keycloak-test.sh` (Wegwerf-Keycloak, nicht in der CI). Die Wirkung
in der Kontoverwaltung belegt `RealmExportKeycloakTest` gegen den Export (Abschnitt «Umsetzung (Aufgabe 26.2 …)» in Spec 06,
design.md). Das Lösen einer bestehenden Google-Verknüpfung erlaubt Keycloak 26.8 jedem Benutzer mit `manage-account`; das ist
so gewollt (Spec 01, 2.27, entschieden von Fabian am 28.11.2026) und erscheint als `REMOVE_FEDERATED_IDENTITY` im Ereignisprotokoll.

## Nachbesserung Review (PR #334)

- Die Vorlage ist wiederholbar: Flows, Ausführungen und Provider werden vor dem Anlegen geprüft, ein vorhandener Provider
  wird aktualisiert. Die Rollensperre `manage-account-links` steht am Anfang.
- «Verknüpfung nur durch den Administrator» ist eine vorläufige Voreinstellung bis zum Entscheid zu Req 2.27 (O.8).
- Verknüpfen und Lösen durch den Administrator erscheinen im Admin-Ereignisprotokoll (`adminEventsEnabled`), nicht als
  Benutzerereignisse `FEDERATED_IDENTITY_LINK` und `REMOVE_FEDERATED_IDENTITY`. Fehlversuche des zweiten Faktors stehen
  als `LOGIN_ERROR` im Protokoll.
- Ein dedizierter Cucumber-Runner prüft unbekannte Konten, eine nicht automatisch verknüpfte gleiche E-Mail-Adresse,
  TOTP nach einer bestehenden Verknüpfung sowie Admin-Ereignisse und Sitzungsende nach dem Lösen gegen einen lokalen
  `oidc`-Test-IdP.
- `eventsListeners` ist in Realm-Export und Vorlage gleich (`[]`, Ereignisse nur in der Datenbank); `eventsExpiration` und das
  Realm-Attribut `adminEventsExpiration` stehen in Export und Vorlage auf 400 Tage (34'560'000 s, Spec 06 Req 9).
- `start.sh` setzt fehlende `google_client_id` und `google_client_secret` auf leer; das gilt nur bei deaktiviertem Provider.
  Mit der Freigabe werden die Dateien Pflicht (offen für Fabian, Workflow-Prüfung). Der Start-Stub-Test prüft beide leeren
  Fälle und beide synthetischen Werte; er läuft nicht in der CI (Workflow-Änderung liegt bei Fabian).
- Der Stub-Test der Vorlage läuft nicht in der CI und wird von Hand gestartet.
