# Zugangsweg für Lese-Token

## SR-B16-04: Zuordnung von Tailnet-Abrufen

Repo-Teil umgesetzt; Infra-Anteil und Nachprüfung offen. Die VPS-Policy prüft die
Tailscale-Kopfzeilen derzeit noch nicht; die entsprechende Policy-Prüfung bleibt ein offener
Infra-Punkt. Die bestehende Drossel bleibt unverändert.

Das Protokoll übernimmt das Login, sofern vorhanden. Tailscale dokumentiert, dass bei Geräten mit
Tags kein Identitäts-Header gesetzt wird; ein Gerätekennzeichen wird nicht geliefert.
Quelle: [Tailscale Serve, Identity headers](https://tailscale.com/docs/features/tailscale-serve#identity-headers).

## Repo-Stand

Die API akzeptiert Scope `lesen` nur mit dem Merkmal `X-Archiv-Zugangsweg: tailnet`.
Fehlt das Merkmal oder weicht der Wert ab, antwortet sie allgemein mit HTTP 401
`NICHT_ANGEMELDET` und protokolliert `VERWEIGERT`. Benutzer und andere Token-Scopes sind davon
nicht betroffen.

Alle öffentlichen Router zur App (API, Web-App, `/public/`, Health) verwenden die Middleware `archiv-api-oeffentlich`, die das Merkmal
entfernt. Die Middleware `archiv-api-tailnet` setzt den erforderlichen Wert.

## Tailnet-Router (Aufgabe 51.1)

`deploy/infomaniak/compose.yml` definiert genau einen Router mit dem Merkmal, `archiv-api-tailnet`:

- EntryPoint `tailnet`, Regel nur `` PathPrefix(`/api/`) ``, Service `archiv`, kein TLS und kein
  `certresolver`. Den EntryPoint veröffentlicht Traefik auf der VPS nur lokal; `tailscale serve`
  terminiert TLS mit dem Tailnet-Zertifikat und reicht per HTTP weiter. Eine Host-Regel braucht
  es nicht, weil kein anderer Router auf diesem EntryPoint liegt; der Tailnet-Name der VPS steht
  darum in keinem Repository.
- Middlewares `archiv-sts`, `archiv-api-tailnet-quelle`, `archiv-api-tailnet`, `archiv-drossel`,
  `archiv-api-gleichzeitig`. `archiv-api-tailnet-quelle` ist eine ipAllowList auf die
  Gateway-Adresse von `web-archiv`, mit der Docker die lokale Weiterleitung zustellt. Container,
  die Traefik direkt ansprechen, erhalten 403. Alle Tailnet-Clients teilen sich Drossel und
  Gleichzeitigkeit; `archiv-sts` wirkt hier nicht (Traefik sieht HTTP).
- Die Compose-Policy der VPS lässt den EntryPoint nur für diesen Router in genau dieser Form zu
  und verbietet das Merkmal auf allen anderen Routern. `ZugangswegComposeTest` prüft dasselbe
  im Repository.

## Server-Einrichtung [Infra]

EntryPoint, `tailscale serve` und Policy liegen im Infra-Repository (README «Tailnet-Zugang zur
Archiv-API»). Reihenfolge: Infra-Stand mergen und einrichten, erst danach diesen App-Stand
deployen. Die bisherige Policy lehnt den Router ab; ein früherer Deploy bricht ohne Änderung ab.
Bis die Einrichtung abgeschlossen ist, bleibt der Zugriff mit Lese-Token fail-closed. Die Abnahme
prüft den API-Zugriff über beide Zugangswege mit synthetischen Testdaten.

### Anforderungen an den Tailnet-Router
- Eigener Entrypoint, der ausschliesslich an die Tailnet-Schnittstelle gebunden ist. Eine reine
  Host-Regel auf dem öffentlichen Entrypoint genügt nicht. Umgesetzt als EntryPoint, der nur auf
  127.0.0.1 veröffentlicht ist und den nur `tailscale serve` ins Tailnet reicht.
- Nur dieser Router verwendet `archiv-api-tailnet`. Alle übrigen Router zum Dienst `api`, auch
  solche ohne explizites `service`, und jeder Router mit `service: archiv` behalten
  `archiv-api-oeffentlich`. Jede andere Middleware darf `X-Archiv-Zugangsweg` (Schreibweise egal)
  nur leeren (`""`), nie setzen; `ZugangswegComposeTest` und die Compose-Policy der VPS prüfen das.
- Abnahme zusätzlich mit Negativprobe: Anfrage über den öffentlichen Zugangsweg mit dem Host des
  Tailnet-Routers erreicht die API nicht (kein Router, 404). Anfrage über den öffentlichen
  API-Host mit Lese-Token, auch mit selbst gesetztem Merkmal, ergibt 401.
- Vertrauensgrenze: Das Merkmal gilt nur, wenn die TCP-Gegenstelle Traefik ist (unten). Dienste
  in den internen Netzen und in `web-archiv` erreichen die API direkt, ihr Merkmal wird aber
  entfernt: Ein Lese-Token erhält dort 401.

## Herkunftsprüfung (SR-B16-03)
`ZugangswegRoute` entfernt `X-Archiv-Zugangsweg` vor allen Lesern, wenn die Gegenstelle der
Verbindung nicht in `archiv.lese-token.vertrauenswuerdige-proxies` liegt (nicht aus
Weiterleitungs-Kopfzeilen). Leere Liste: nie übernommen, Lese-Tokens immer 401; der Start
warnt dann.

Produktiv steht dort fest `172.31.254.2/32` (`ARCHIV_LESE_TOKEN_VERTRAUENSWUERDIGE_PROXIES` in
`deploy/infomaniak/compose.yml`, keine Deploy-Variable): die feste Adresse von Traefik in
`web-archiv` (Entscheide Fabian 24.12.2026, «feste Adressen für alle» und «ip-range + Override»).
Die Dienste sind fest adressiert, dynamisch vergibt Docker nur aus `172.31.254.4/30`; so erhält
Traefiks Adresse kein anderer Container, auch nicht nach einem Neustart in beliebiger Reihenfolge:

| Container | Adresse in `web-archiv` |
| --- | --- |
| Gateway (Tailnet-/SFTP-Weiterleitung von Docker) | `172.31.254.1`, nie vertrauenswürdig |
| `traefik` | `172.31.254.2` (Infra-Repo `traefik/compose.yml`) |
| `api` / `kc` / `sftp` | `172.31.254.11` / `.12` / `.13` (dieses Repo) |
| Wegwerf-Container (`compose run`) | dynamisch `.4`–`.7` |

**Wegwerf-Container:** Ein `compose run` für `api` oder `kc` übernähme die feste Adresse des
laufenden Dienstes und scheiterte mit «Address already in use». Wartungsbefehle hängen darum
`-f /srv/etc/archiv-compose-run.yml` an (`ipv4_address: !reset null`, legt die Infra ab); die
tägliche Sicherung (`deploy/backup/taeglich.sh`) schreibt dieselbe Ergänzung selbst.
`tools/pruefe_betriebsverweise.py` meldet einen dokumentierten `compose run` gegen die produktive
Compose-Datei ohne diese Ergänzung.

Die Compose-Policy der VPS lässt in `web-archiv` nur diese Paare zu; `ZugangswegComposeTest`
und `tools/pruefe_compose_konsistenz.py` (`WEB_ARCHIV_ADRESSE`, `ZUGANGSWEG_PROXY`) prüfen dasselbe
im Repository. **Abhängigkeit:** Der Infra-Stand mit der festen Traefik-Adresse und der Policy
(Urinet-ch/infomaniak-vps, README «Feste Adressen in web-archiv») muss eingerichtet sein, bevor
dieser Stand deployt wird; die bisherige Policy lehnt `ipv4_address` ab, der Deploy bricht dann
ohne Änderung ab. Ändert sich die Traefik-Adresse, müssen beide Repos gemeinsam nachziehen.

## Zugangsbeschränkung (Spec 16)

Der Tailnet-Zugangsweg bleibt auch bei aktiver Länder-Sperre und im Modus «nur Tailnet» zugelassen.
Für die Länder-Sperre verwenden die öffentlichen Archiv-Router ausschliesslich den gemeinsamen
Baustein `geo-ch@file`; der Tailnet-Zugangsweg erhält keine abweichende Middleware. Der
Browserzugang über das Tailnet folgt derselben Regel wie der API-Zugang mit Lese-Token. Die
Umsetzung und Abnahme sind in Spec 16, Requirements 1 und 5, beschrieben.

### Entscheid Fabian 24.12.2026: Variante 1

Der Browserzugang über Split-DNS trifft direkt auf Traefik. Die Tailscale-Serve-Route für
Lese-Token wechselt auf den separat konfigurierten HTTPS-Port. Nach dem Cutover muss Fabian in
der lokalen Konfiguration im Feld `url` für `tools/archiv_lesen.py` und
`tools/lese_token_probe.py` den konfigurierten Port ergänzen. Beide Werkzeuge übernehmen den
expliziten Port aus der URL; die Laufzeitadresse bleibt ausserhalb des Repositories.
