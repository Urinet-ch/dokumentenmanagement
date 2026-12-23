# Zugangsweg für Lese-Token

## Repo-Stand

Die API akzeptiert Scope `lesen` nur mit dem Merkmal `X-Archiv-Zugangsweg: tailnet`.
Fehlt das Merkmal oder weicht der Wert ab, antwortet sie allgemein mit HTTP 401
`NICHT_ANGEMELDET` und protokolliert `VERWEIGERT`. Benutzer und andere Token-Scopes sind davon
nicht betroffen.

Alle öffentlichen Router zur App (API, Web-App, `/public/`, Health) verwenden die Middleware `archiv-api-oeffentlich`, die das Merkmal
entfernt. Die Middleware `archiv-api-tailnet` setzt den erforderlichen Wert und ist für die spätere
Router-Konfiguration vorbereitet. Dieses Repository legt keinen Tailnet-Router an.

## Server-Einrichtung [Infra] – offen

Für den betrieblichen Einsatz ist ausserhalb dieses Repositories ein separater Router einzurichten,
der ausschliesslich über den Tailnet-Zugangsweg erreichbar ist und denselben API-Service verwendet.
Dem Router ist die Middleware `archiv-api-tailnet` zuzuordnen. Der öffentliche API-Router bleibt
unverändert und verwendet `archiv-api-oeffentlich`.

Die Einrichtung und Prüfung erfolgen in der Server-Konfiguration. Bis sie abgeschlossen ist,
bleibt der Zugriff mit Lese-Token fail-closed. Die Abnahme prüft den API-Zugriff über beide
Zugangswege mit synthetischen Testdaten.

### Anforderungen an den Tailnet-Router
- Eigener Entrypoint, der ausschliesslich an die Tailnet-Schnittstelle gebunden ist. Eine reine
  Host-Regel auf dem öffentlichen Entrypoint genügt nicht.
- Nur dieser Router verwendet `archiv-api-tailnet`; alle übrigen Router behalten
  `archiv-api-oeffentlich`.
- Abnahme zusätzlich mit Negativprobe: Anfrage über den öffentlichen Zugangsweg mit dem Host des
  Tailnet-Routers ergibt für ein Lese-Token 401.
- Vertrauensgrenze: Das Merkmal schützt den Weg über Traefik. Dienste in den internen Netzen
  erreichen die API direkt; für sie gilt weiterhin, dass ein gültiges Lese-Token nötig ist.

