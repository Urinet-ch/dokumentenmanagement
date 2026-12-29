# UriNet Archiv: WordPress-Plugin

Plugin für die serverseitige Webseiten-Schnittstelle, ab WordPress 6.2 und PHP 8.2. Für die verschlüsselte Speicherung der
Webseiten-Schlüssel muss die Betreiberin oder der Betreiber `URINET_ARCHIV_KEY` in der
WordPress-Konfiguration als Base64-kodierten, zufällig erzeugten Schlüssel aus 32 Bytes setzen.
Dieser Schlüssel und die Webseiten-Schlüssel gehören nicht ins Repository. Geht der
Verschlüsselungsschlüssel verloren, müssen die Webseiten-Schlüssel erneut eingetragen werden.
WordPress 6.2 wird unter anderem für den Tabellenplatzhalter `%i` in
[`wpdb::prepare()`](https://developer.wordpress.org/reference/classes/wpdb/prepare/) benötigt.

Der Einsatz ist bis zum Nachweis der nachfolgenden Empfangsgrenzen und zum Test auf einer echten
WordPress-Seite gesperrt. Diese Nachweise sind nachgelagert [Fabian].

Unter «Einstellungen → UriNet Archiv» werden HTTPS-Archiv-URL, Lese-Schlüssel, optional
Erfassungs-Schlüssel, Cache-Dauer und Rollen eingestellt. Ein leeres Schlüsselfeld behält den
bisherigen Wert. Eine Änderung der Archiv-URL verwirft beide gespeicherten Schlüssel; bisher
verwendete Schlüssel müssen für die neue Adresse erneut eingegeben werden. Der Erfassungs-
Schlüssel bleibt optional. Mitglieder- und Vorstandsrolle bestimmen serverseitig die höchste
Zugriffsstufe.
Die Geschäftsstelle-Rolle wird erst mit der Erfassung verwendet (Aufgabe 11.12).
Das Speichern benötigt JavaScript und sendet ein JSON mit festem Feldschema an
`wp-admin/admin-post.php?action=urinet_archiv_speichern`. Der Endpunkt liest höchstens
8'193 Bytes und verwirft Anfragen über 8'192 Bytes, auch ohne `Content-Length`. Die Erfassung
sendet Dateien bis 50 MiB an `wp-admin/admin.php?page=urinet-archiv-erfassung`; sie werden nicht
in der Mediathek abgelegt.

## Besucherkennung hinter einem Proxy

Standardmässig verwendet das Plugin nur `REMOTE_ADDR`; Proxy-Header werden nicht ausgewertet.
Falls das Hosting einen vertrauenswürdigen Reverse-Proxy verwendet, können die Betreiber die
exakten Proxy-Adressen mit dem Filter `urinet_archiv_vertrauenswuerdige_proxies` und den Namen
des vom Proxy gesetzten `HTTP_...`-Felds mit `urinet_archiv_client_ip_header` konfigurieren.
Die Liste enthält einzelne IP-Adressen, keine Netze oder Platzhalter. Der Wert des Headers muss
eine einzelne IP-Adresse sein. Fehlt der Header oder enthält er eine Kette, wie bei
`X-Forwarded-For`, oder einen ungültigen Wert, zählt die Adresse des Proxys. Der Proxy muss den
Header bei jeder Anfrage selbst überschreiben und darf keinen Clientwert durchreichen. Jede
vorgeschaltete Proxy-Kette und insbesondere der direkt verbundene Proxy müssen vertrauenswürdig
und entsprechend eingerichtet sein; das Plugin prüft nur die direkte Gegenstelle.
Ohne beide Einstellungen bleibt die direkte Verbindungsadresse massgeblich. Die Liste ist
standardmässig leer und opt-in; beim vorgesehenen Betrieb nimmt das Plugin Webseitenanfragen
direkt entgegen und braucht sie nicht (Entscheid Fabian, 27.12.2026). IPv6-Adressen werden für
die Besucherkennung auf ihr /64-Netz zusammengefasst; mehrere Besucher können sich dadurch eine
Grenze teilen.

## Grenzen je Besucher

Alle Besucher teilen den Lese-Schlüssel und damit dessen Grenzen im Archiv. Das Plugin begrenzt
deshalb jede Besucherkennung auf zwei gleichzeitige Downloads, davon getrennt auf zwei
gleichzeitige übrige Lesezugriffe, und je Minute auf 6 Suchen sowie 60 übrige Lesezugriffe (Liste, Filter, Details, Dateien, Umleitungen). Eine Seite mit der Liste
braucht zwei Lesezugriffe; Antworten aus dem Zwischenspeicher zählen mit. Darüber antwortet das
Plugin ohne Archivaufruf mit einer Meldung, auf eigenen Routen mit HTTP 429 und `Retry-After`.
Besucher hinter demselben Anschluss teilen sich die Grenze. Der Filter
`urinet_archiv_rategrenzen` passt die Werte an, zum Beispiel
`array( 'suche' => 10, 'lesen' => 60 )`; ungültige Werte fallen auf den Standard zurück. Die
Werte sollen unter den Grenzen des Archivs je Schlüssel bleiben (Standard: 2 Suchen und
20 Lesezugriffe pro Sekunde). Der Chat hat eigene Grenzen im Archiv.

Ein Platz wird am Ende der Anfrage frei, auch wenn die Verbindung vorher abbricht. Beendet der
Server den PHP-Prozess hart, läuft der Platz nach 20 Minuten ab.

Die Zähler liegen in der Options-Tabelle unter einer täglich wechselnden, gehashten Kennung, nie
mit der IP-Adresse. Neue Zähler räumen abgelaufene auf; die Deinstallation entfernt alle Zähler
und Sperren. Die Einstellungen bleiben dabei bestehen.

## Grenzen beim Hochladen

Für den gemeinsamen Erfassungs-Schlüssel gelten im Archiv standardmässig 120 Uploads pro Stunde,
gleichmässig aufgefüllt, mit einer Spitze von 120. Zusätzlich sind je gleitender Stunde 1 GiB
Anfragekörper möglich; dazu zählen auch die Formulardaten. Mehrere Personen, die denselben
Schlüssel verwenden, teilen diese Grenzen. Auch bei einem späteren Fehler bleibt die
Byte-Reservierung während des Zeitfensters bestehen. Die Grenzwerte sind konfigurierbar.

Ist ein Kontingent erschöpft, weist das Archiv den Upload mit HTTP 429 ab; später erneut
versuchen. Bei vorübergehend knappem Speicherplatz nimmt das Archiv den Upload ebenfalls nicht
an und antwortet mit HTTP 503; auch dann später erneut versuchen. Bleibt das Problem bestehen,
die für den Archivbetrieb zuständige Person kontaktieren.

## Einbindung in Seiten

Die Shortcodes `[urinet_archiv_liste]`, `[urinet_archiv_suche]` und
`[urinet_chatbot]` liefern Liste, Suche und den Chatbot. Die gleichen Funktionen
stehen als dynamische Gutenberg-Blöcke `urinet-archiv/liste`,
`urinet-archiv/suche` und `urinet-archiv/chatbot` zur Verfügung. Dokumente
verwenden die interne Seite `/urinet-archiv/dokument/{id}`; Dateien laufen über
die serverseitige Route `/urinet-archiv-datei/{id}` und werden nie in der
WordPress-Mediathek gespeichert. Alte Pfade können über
`/urinet-archiv-umleitung?url=...` mit einer 301-Umleitung aufgelöst werden.
Die Liste lädt ihre Reihen und öffentlich filterbaren Klassifikationen über
`/public/v1/filter`. Besucher können nach Reihe, Jahr, Ausgabe und den
freigegebenen Klassifikationen filtern, die Seitengrösse wählen und durch die
Ergebnisse blättern; pro Seite sind höchstens 100 Einträge möglich.

Die vorsignierte Download-URL wird standardmässig auf HTTPS, fehlende
Zugangsdaten und fehlendes Fragment geprüft. Zusätzlich können Betreiber die
Zielhosts optional mit der Konstante `URINET_ARCHIV_DOWNLOAD_ERLAUBTE_HOSTS`
in `wp-config.php` oder über den Filter
`urinet_archiv_download_erlaubte_hosts` einschränken. Die Liste enthält
Hostnamen, die exakt verglichen werden; Platzhalter sind nicht zulässig. Ohne
eine gesetzte Liste bleibt das bisherige Verhalten erhalten.

Der Chat wird über `/wp-json/urinet-archiv/v1/chat` serverseitig abgerufen und
mit `Content-Type: text/event-stream` bereitgestellt. Der Schlüssel bleibt auf
dem Server. Die WordPress-HTTP-API liest die Archivantwort vor der Ausgabe ein;
eine fortlaufende Übertragung während der Modellantwort ist damit nicht
zugesichert. Die Seite muss `wp_enqueue_scripts` ausführen; das Plugin lädt
`assets/chatbot.js` auf Seiten mit dem Chatbot-Shortcode oder -Block. Einen vom
Archiv im Ereignis `fertig`
gelieferten `hinweis` zeigt das Plugin nach der Antwort an; den Wortlaut
bestimmt die API.

Für Mitglieder- und Vorstandsstufe setzen Liste und Suche `DONOTCACHEPAGE` und, solange noch
möglich, No-Cache-Header. Ein Seiten-Cache (Plugin, Webserver oder CDN) muss die Konstante beachten
oder angemeldete Personen ganz ausnehmen; vor dem Einsatz auf der echten Installation prüfen.

## Pflicht vor dem Einsatz: Empfang begrenzen

PHP liest formkodierte Anfragen bereits vor WordPress und seinen Hooks ein. Die Begrenzung des
Plugin-Endpunkts allein schützt deshalb **nicht** vor grossen Anfragen beim Empfang. Der Betrieb
muss am äussersten Webserver oder Reverse Proxy vor PHP für alle Zugriffe auf
`/wp-admin/admin-post.php` (auch alternative Pfade und Query-Strings) eine Grenze von höchstens
8'192 Bytes durchsetzen, auch bei `Transfer-Encoding: chunked` und ohne `Content-Length`. Für
`/wp-admin/admin.php` muss der äusserste Webserver oder Reverse Proxy zusätzlich die Anfragen auf
höchstens 50 MiB plus 64 KiB begrenzen. Auch diese Grenze muss ohne `Content-Length` und bei
`Transfer-Encoding: chunked` gelten. PHP darf nicht direkt am Proxy vorbei erreichbar sein. Bei
einer WordPress-Installation in einem Unterverzeichnis sind die Pfade entsprechend anzupassen.

Mögliche Einstellungen in der bestehenden Serverkonfiguration: Apache `LimitRequestBody 8192`
und mit `mod_reqtimeout` `RequestReadTimeout body=10,MinRate=1024` für `admin-post.php`;
nginx `client_max_body_size 8k`, `client_body_timeout 10s` und `proxy_request_buffering on` bzw.
`fastcgi_request_buffering on` in dessen Location. Für `admin.php` gelten separat Apache
`LimitRequestBody 52494336` und `RequestReadTimeout body=120,MinRate=1024` oder nginx
`client_max_body_size 52494336`, `client_body_timeout 120s` und vollständige Request-Pufferung. **Diese
Beispiele allein sind kein Nachweis:**
Bei einem lokalen Apache-Reverse-Proxy-Test erreichte eine zu grosse Anfrage den Upstream
trotz `LimitRequestBody`. Die vorgeschaltete Grenze und vollständige Pufferung vor PHP müssen
für die tatsächliche Proxy-Kette nachgewiesen werden. Die PHP-Konfiguration setzt zusätzlich `upload_max_filesize=50M`, `post_max_size=51M` und
`max_input_vars=200` oder strengere Werte, die den Upload weiterhin ermöglichen. Diese PHP-Werte
ersetzen keine der vorgeschalteten Grenzen. Die Grenze für `admin-post.php` gilt
auch für andere Plugins; deren Verträglichkeit ist vor dem Einrichten zu prüfen. Der Betrieb
prüft auf dem tatsächlichen Hosting mit und ohne `Content-Length`, insbesondere mit einer zu
grossen Chunked-Anfrage, dass der Server vor PHP mit HTTP 413 ablehnt.

Lokale Entwicklung: `npm ci`, `composer install`, `npm run wp-env -- start`, `npm test`,
`npm run test:cucumber` und anschliessend `npm run wp-env -- stop`. `vendor/bin/phpcs` prüft
die WordPress-Regeln; ausgenommen sind vorgeschriebene Dateinamen und reine Kommentarvorgaben.
`npm run build` erstellt ein Paket ausschliesslich mit den freigegebenen Laufzeitdateien
(PHP und benötigte Skripte) und prüft dessen Inhalt.
`npm run test:cucumber` installiert Chromium für Playwright und führt die Browser-Szenarien gegen
wp-env mit einer synthetischen Test-API aus.
Nur synthetische Testdaten verwenden. Installation auf einer echten WordPress-Seite und
Gerätetests bleiben nachgelagert.
