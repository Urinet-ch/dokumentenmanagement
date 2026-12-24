# Zugangsweg für Lese-Token

## SR-B16-04: Zuordnung von Tailnet-Abrufen

Repo-Teil umgesetzt; Infra-Anteil und Nachprüfung offen. Die Compose-Policy erlaubt die vier
Kopfzeilen `Tailscale-User-Login`, `Tailscale-User-Name`, `Tailscale-User-Profile-Pic` und
`Tailscale-App-Capabilities` als leere Werte in `archiv-api-oeffentlich`; der Tailnet-Router
übernimmt sie unverändert. Die Policy verlangt die Middleware auf allen öffentlichen App-Routern
und lässt für diese Kopfzeilen in keiner Middleware einen nichtleeren Wert zu. Die bestehende
Drossel bleibt unverändert.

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
- Vertrauensgrenze: Das Merkmal schützt den Weg über Traefik. Dienste in den internen Netzen
  erreichen die API direkt; für sie gilt weiterhin, dass ein gültiges Lese-Token nötig ist.
