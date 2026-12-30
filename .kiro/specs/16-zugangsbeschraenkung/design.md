# Design Document — 16 Zugangsbeschränkung: nur Schweiz, optional nur Tailnet
## Status und Umfang
Entwurf vom 24.12.2026 auf Auftrag von Fabian. Umgesetzt sind 54.1 (Datenmodell, Verwaltungs-API und
Filter), 54.2 (Protokoll und Alarm), 54.3 (Oberfläche) und 53.5 (Geo-Middleware-Labels und geprüfte
Compose-Varianten für den Notfallzugang und die Tailnet-Beschränkung des Anmeldezugangs). Die
Workflow-Arbeit 53.7 (Variablenauswahl und Deploy-Warnung) ist offen. E1 bis E3 sowie OD-1 bis OD-10
hat Fabian am 24.12.2026 entschieden (Aufgabe 52.1).

Ziel: Das Archiv antwortet über HTTP nur Quellen aus der Schweiz und Geräten im Tailnet. Ein
Schalter in der Verwaltung beschränkt es zusätzlich sofort auf das Tailnet. Die Länder-Sperre ist ein
gemeinsamer Baustein der VPS; das Archiv nutzt ihn und baut nur den Schalter selbst.

## Entscheide (24.12.2026)
| Nr. | Entscheid Fabian |
| --- | --- |
| E1 Umfang | Alles Archiv-HTTP (Web-App, Anmelde-Host, API, Webseiten-Schnittstelle). Ausgenommen: SSH/Deploy, Let's-Encrypt-Validierung, Tailnet-Weg (standortunabhängig). |
| E2 Geo-Daten | Freie Länderliste, monatlich in GitHub Actions bezogen, plausibilisiert, als Artefakt mit dem Deploy ausgeliefert; der Server lädt nichts selbst. |
| E3 «nur Tailnet» | Globaler Schalter in der Verwaltung, nur Inhaber, Passkey-Step-up, sofort wirksam für Web-App und API, Webseiten-Schnittstelle wahlweise ausgenommen, protokolliert, Alarm-Mail. |
| Ergänzung | Länder-Sperre als gemeinsamer Infra-Baustein `geo-ch@file` (auch für die Smarthome-App, dort Spec 17 am Router `smarthome-remote`); keine Tailscale-Posture. |

## Bestandsaufnahme
| Baustein | Bestand und Fundstelle | Folge für Spec 16 |
| --- | --- | --- |
| Öffentliche Router | `deploy/infomaniak/compose.yml`: Router `archiv` (Web-App), `archiv-api`, `archiv-public`, `archiv-public-suche`, `archiv-health` (nur `/q/health/live`) am Dienst `api`, `archiv-auth` am Dienst `kc`; alle auf EntryPoint `websecure`, Resolver `le`. Liste der erlaubten Regeln in `deploy/infomaniak/oeffentliche-routen.json`. | Jeder dieser Router erhält `geo-ch@file` als erste Middleware; Ausnahme Liveness nach OD-4. |
| Tailnet-Router | `archiv-api-tailnet` auf EntryPoint `tailnet` (nur lokal veröffentlicht, `tailscale serve` davor), Quellsperre `archiv-api-tailnet-quelle` auf das Gateway von `web-archiv`, Merkmal `X-Archiv-Zugangsweg: tailnet` (Spec 15, `docs/betrieb/zugangsweg-tailnet.md`). | Bleibt unverändert und ohne Länder-Sperre (nicht öffentlich). Gilt als Tailnet-Weg für den Schalter. |
| Traefik der VPS | Infra-Repository `traefik/traefik.yml`: EntryPoints `web` (Weiterleitung auf `websecure`), `websecure`, `sftp`, `metrics`, `tailnet`; nur Docker-Provider; ACME mit `httpChallenge` auf `web`; Zugriffslog eingeschaltet. | Neu: File-Provider mit einem festen Verzeichnis für gemeinsame Middlewares, darin `geo-ch` (Infra-Anteil). |
| Compose-Policy | `bin/compose-policy.py`: feste Liste der Middleware-Typen (`ipallowlist` erlaubt, `forwardauth`, `errors`, `chain`, `plugin` verboten), ipAllowList für SFTP mit Grössengrenze und nur öffentlichen Unicast-Bereichen, Tailnet-Quellsperre nur in fester Form. | Neu: Verweis `geo-ch@file` für alle Apps zulassen, jede Definition einer Middleware `geo-ch` durch eine App und jeden anderen `@file`-Verweis ablehnen; Pflicht des Verweises an Archiv-Routern. |
| Quelladresse im Backend | `archiv.api-token.vertrauenswuerdige-proxies`: `X-Real-Ip` zählt nur von Peers in diesen Netzen; SR-B16-03 (PR #1713) bindet das an die feste Adresse von Traefik (Entscheid Fabian: feste Adressen für alle Dienste im gemeinsamen Netz). | Voraussetzung für die Tailnet-Erkennung des Schalters. |
| Step-up | Spec 15, Entscheid 22.12.2026: frische Passkey-Anmeldung, sonst 403 `ZWEITER_FAKTOR_NOETIG`. | Gleich für den Schalter. |
| Alarm-Mail | Spec 06, 6.7 (Auslöser-Liste, z.B. `PASSKEY_EINGERICHTET`). | Neuer Auslöser `ZUGANG_GEAENDERT` und `ZUGANG_NOTFALL`. |
| Webseiten-Plugin | `wordpress/urinet-archiv-plugin/includes/class-client.php`: alle Aufrufe an `/public/v1` serverseitig (`wp_remote_*`, Download per `curl` gestreamt); der Chatbot im Browser ruft die WordPress-REST-Route, nicht das Archiv; Dateien teils per Weiterleitung auf eine vorsignierte Adresse des Object Storage. | Besucher im Ausland sind nicht betroffen; massgebend ist die Ausgangsadresse des Webhostings (Schweiz). |
| Vorsignierte Adressen | Spec 01, 14.6: Downloads der Web-App standardmässig über vorsignierte Adressen (höchstens 5 Minuten) direkt beim Object Storage, nicht über Traefik. | Ausserhalb der Sperre; Restrisiko OD-8. |
| Deploy-Prüfungen | `.github/workflows/infomaniak-deploy.yml`, Schritt «Öffentliche Prüfung»: der Runner ruft Liveness, OIDC-Discovery und Negativ-Pfade beider Hosts von aussen auf. | Runner stehen in der Regel nicht in der Schweiz; Anpassung nach OD-4 (Workflow-Änderung nur durch Fabian). |
| Überwachung | `docs/betrieb/ueberwachung-erreichbarkeit.md`: externe Prüfung des Anwendungs-Hosts ausserhalb der VPS, Standort nicht festgelegt. | OD-4. |
| IPv6 | Die Archiv-Hosts veröffentlichen heute keine IPv6-Adresse (geprüft 24.12.2026). | Zuerst nur IPv4 (OD-8). |

## Architektur
```
Client ──HTTPS──▶ Traefik websecure ── Router des Archivs
                      │  1. geo-ch@file (ipAllowList: Länderliste CH + Tailnet-Bereiche + Zusatzbereiche)
                      │     sonst 403 neutral, Dienst nie erreicht
                      │  2. bestehende Middlewares (STS, Merkmal leeren, Drossel, Gleichzeitigkeit)
                      ▼
        api (Quarkus): ZugangRouteFilter (Vert.x, vor JAX-RS und statischen Dateien)
                      │  Schalter «nur Tailnet» aus? ─▶ weiter
                      │  ein: Tailnet-Weg? (X-Archiv-Zugangsweg: tailnet vom vertrauenswürdigen Proxy)
                      │       ─▶ weiter, sonst 403 neutral
                      │  Ausnahmen: /q/health/live und ausdrücklich definierte Betriebspfade,
                      │             /public/ wenn Ausnahme gesetzt
                      ▼
                 Anmeldung, Rechte, Sichtbarkeit unverändert

GitHub Actions (Infra-Repo, monatlich) ─▶ Länderliste beziehen, plausibilisieren ─▶ PR mit Artefakt
      ─▶ Infra-Deploy ─▶ File-Provider-Verzeichnis ─▶ Traefik lädt geo-ch neu (ohne Neustart)
```

### Durchsetzungsort (Bewertung)
| Variante | Vorteile | Nachteile |
| --- | --- | --- |
| A: nur Traefik (ipAllowList), «nur Tailnet» per Deploy-Variable | Fremde Anfragen erreichen keinen Dienst; deckt Anmelde-Host ab; kein App-Code. | Schalter wirkt nur mit Deploy, widerspricht E3 (sofort, in der Verwaltung). |
| B: nur Backend-Filter (Länderliste und Schalter in Quarkus) | Laufzeitwirkung, eigene Tests, Liste im Speicher als Präfixbaum. | Anmelde-Host nicht abgedeckt; fremder Verkehr erreicht die App; jede App bräuchte eine eigene Liste. |
| C: Traefik für das Land, Backend für den Schalter | Land früh und für alle Apps gleich; Schalter sofort ohne Traefik-Eingriff; Anmelde-Host durch das Land geschützt. | Zwei Stellen; Anmelde-Host im Modus «nur Tailnet» nur über das Land geschützt (OD-5). |
| D: wie C, dazu `forwardAuth` vom Anmelde-Host zum Backend | Schalter wirkt auch auf den Anmelde-Host. | `forwardAuth` ist in der Compose-Policy bewusst verboten (Traefik ruft eine Adresse auf); koppelt die Anmeldung an die Verfügbarkeit der API; mehr Last. |
| E: Paketfilter auf der VPS (Adressmengen für Port 443) | Sehr früh. | Trifft alle Apps auf 443 gleich, keine Unterscheidung nach Host; ausserhalb von Compose und Policy. |
| F: Traefik-Plugin für Geo-IP | Fertig. | Lädt Code und Daten aus dem Internet; Lieferkette; Policy verbietet `plugin`. |

**Empfehlung C** (bestätigt mit den Entscheiden vom 24.12.2026). Die Länder-Sperre sitzt in Traefik als gemeinsamer Baustein, der Schalter im
Backend. Ein Schalter über dynamische Traefik-Konfiguration (die App schreibt Dateien für Traefik)
scheidet aus, weil die App dann Schreibrechte in die Konfiguration des gemeinsamen Proxys bräuchte.
Das Backend prüft die Länderliste nicht ein zweites Mal: Es kennt sie nicht (der Baustein liegt im
Infra-Repository), und die Verbindungsadresse prüft Traefik verlässlicher als jede spätere Stufe.

### Gemeinsamer Baustein `geo-ch@file` (Infra-Anteil, nur beschrieben)
- Traefik erhält zusätzlich den File-Provider mit einem festen, beobachteten Verzeichnis. Darin
  definiert ausschliesslich das Infra-Repository die Middleware `geo-ch` (Typ `ipAllowList`,
  `sourceRange` = Länderliste Schweiz + Tailnet-Bereiche + Zusatzbereiche der VPS), ohne `ipStrategy`.
  Apps verweisen nur darauf, per Router-Label `…middlewares: geo-ch@file,…`.
- Name und Mechanik sind fest und mit der Smarthome-App (Spec 17 dort, Router `smarthome-remote`)
  abgestimmt; eine Änderung nur in Absprache zwischen beiden Specs und dem Infra-Repository.
- `bin/compose-policy.py`: erlaubt den Verweis `geo-ch@file` für alle Apps; lehnt jede Definition
  `traefik.http.middlewares.geo-ch.*` durch eine App, jeden anderen `@file`-Verweis und eine
  Schreibweise mit anderem Namen ab; verlangt für die Router des Archivs den Verweis an erster Stelle
  (ausser mit Notfallvariable nach Requirement 10.1 und dem Liveness-Router nach OD-4). Tests in
  `tests/compose-policy-test.sh` für jeden dieser Fälle. `ZugangComposeTest` im Archiv spiegelt die
  Archiv-seitigen Regeln.
- Grösse: Die Lite-Liste vom Dezember 2026 ergibt für die Schweiz rund 5 600 IPv4-Netze (rund 23 Mio.
  Adressen) und rund 51 000 IPv6-Netze nach Zusammenfassung. Für Labels ist das zu gross, im
  File-Provider unproblematisch. Die Prüfung je Anfrage ist im Quellcode von Traefik zu bestätigen
  (vermutlich linear über die Netze) und unter Last zu messen (Aufgabe 53.6); IPv6 erst nach OD-8.
- Fail-closed: Fehlt die Datei oder ist sie ungültig, kennt Traefik `geo-ch@file` nicht; Router mit
  diesem Verweis gelten als fehlerhaft und leiten nichts an den Dienst weiter. Der Infra-Deploy prüft
  die Datei vor dem Ersetzen (gleiche Plausibilisierung wie unten) und ersetzt sie atomar.
- Tailnet-Bereiche: der IPv4-Bereich, aus dem Tailscale Geräteadressen vergibt, und der zugehörige
  IPv6-Bereich (Werte aus der Tailscale-Dokumentation, im Infra-Repository festgehalten). Keine
  Standortprüfung der Geräte (Tailscale-Posture wird nicht verwendet): Ein Gerät im Tailnet gilt
  überall auf der Welt als zugelassen (E1).

### Länderliste (Infra-Anteil, nur beschrieben)
- Quelle: DB-IP «IP to Country Lite», CSV, monatlich neu, Lizenz CC BY 4.0 (geprüft 24.12.2026 auf der
  Download-Seite des Lieferanten). Bedingung: Namensnennung von DB-IP; bei Web-Anwendungen ein Verweis
  auf den Lieferanten auf Seiten, die Ergebnisse der Datenbank verwenden. Umsetzung nach OD-9.
  Alternative ohne Namensnennung: die Delegationsdateien der Regionalregister (Land der Registrierung
  statt Nutzung, gröber); nicht empfohlen, weil Netze mit Nutzung in der Schweiz und Registrierung im
  Ausland fehlen würden.
- Workflow (Infra-Repository, `schedule` monatlich und `workflow_dispatch`): Download über HTTPS von
  der festen Adresse des Lieferanten, Prüfwert festhalten, nur Zeilen mit Land `CH`, Bereiche in
  minimale CIDR umrechnen, sortieren, Kopf mit Stand, Quelle, Lizenz, Prüfwert der Rohdatei.
- Plausibilisierung (Startwerte, im Infra-Repository konfigurierbar): CSV mit drei Spalten und
  gültigen Adressen; mindestens 3 000 IPv4-Netze; Adressanzahl IPv4 zwischen 15 und 40 Mio.; Änderung
  gegenüber der letzten guten Liste höchstens 10 % der Adressen; nur öffentliche Unicast-Bereiche,
  keine privaten, CGNAT-, Tailnet-, Loopback-, Multicast- oder Dokumentationsnetze; kein Netz grösser
  als /8 bzw. /19 (IPv6). Scheitert eine Prüfung, entsteht kein PR und der Lauf ist rot.
- Auslieferung: PR im Infra-Repository mit der erzeugten Datei und einer Zusammenfassung (Netze und
  Adressen dazu und weg); Merge nach OD-10; der Infra-Deploy legt sie in das File-Provider-Verzeichnis.
  Traefik lädt sie ohne Neustart. Der Server lädt nichts selbst.
- Alter: Der Kopf trägt den Stand. Der Infra-Deploy und eine tägliche Prüfung auf der VPS melden eine
  Warnung, wenn die aktive Liste älter als 45 Tage ist; sie bleibt aktiv (OD-2).

### Let's Encrypt
Die Validierung läuft heute als HTTP-01 auf dem EntryPoint `web`. Traefik beantwortet
`/.well-known/acme-challenge/` dort selbst, vor der Weiterleitung auf `websecure` und vor jedem Router
der Apps; `geo-ch@file` hängt nur an Routern auf `websecure` und nie am EntryPoint. Damit braucht die
Länderliste keine Ausnahme. Eine Sperre am EntryPoint (gilt für alle Apps) ist ausgeschlossen. Würde
später auf TLS-ALPN-01 gewechselt, gilt dasselbe, weil die Prüfung im TLS-Handshake vor jeder
HTTP-Middleware läuft. Nachweis: Infra-Test (Challenge-Pfad aus nicht zugelassener Quelle erreichbar,
Router der App gesperrt) und Beobachtung der nächsten Erneuerung.

### Quelladresse und Vertrauensgrenze
- Traefik prüft `geo-ch` auf der Verbindungsadresse (ohne `ipStrategy`, die Policy verbietet sie wie
  bei der Tailnet-Quellsperre). Der Docker-Port auf 80/443 muss die Quelladresse erhalten. Für IPv4
  mit Docker-NAT ist das der Fall; für IPv6 ohne IPv6 in Docker würde der Userland-Proxy die Adresse
  durch ein Gateway ersetzen. Weil das Gateway in keiner Liste steht, wäre das fail-closed; die Policy
  verbietet darum private Bereiche in Zusatzbereichen ausdrücklich. Nachweis als Probe von aussen.
- Bedingung IPv4-only (OD-8): Solange `geo-ch` nur IPv4 enthält, darf die Middleware nur an Routern
  von Hosts ohne AAAA-Eintrag hängen. Heute haben die beiden Archiv-Hosts keinen AAAA-Eintrag, die
  übergeordnete Domain hat einen; ein AAAA-Eintrag für einen Archiv-Host kann also leicht nachträglich
  entstehen. Mit AAAA, aber ohne IPv6-Liste würden alle Clients mit IPv6 gesperrt (keine IPv6-Bereiche
  in der Liste, bzw. Gateway-Adresse statt Quelle): zwar fail-closed, aber ein Ausfall für Nutzer in
  der Schweiz, und der Nachweis nach 4.2 fehlte. Darum ein Prüfschritt im Infra-Anteil
  (im bestehenden Prüfskript des Tailnet-Zugangs, in einem eigenen geo-Prüfskript oder in der
  Compose-Policy; Wahl in 53.8): Er liest die Host-Regeln aller Router mit `geo-ch@file`, fragt deren
  AAAA-Einträge ab und warnt, wenn einer besteht, solange die aktive Liste keine IPv6-Bereiche
  enthält. Regel im Infra-README: vor jedem AAAA-Eintrag eines solchen Hosts die IPv6-Liste
  mitliefern und 4.2 nachweisen. Keine Adressen und Hostnamen im Repository; der Prüfschritt liest
  die Hosts aus den Labels zur Laufzeit.
- `X-Real-Ip`: Traefik setzt den Header aus der Verbindungsadresse. Ob es einen vom Client gesendeten
  Wert immer ersetzt, ist mit der eingesetzten Version im Infra-Test zu belegen (Anfrage mit
  gefälschtem Header, Ausgabe im Testdienst), nicht anzunehmen.
- Backend: `X-Real-Ip` gilt nur vom Peer mit der festen Adresse von Traefik (SR-B16-03, PR #1713).
  Ohne diese Bindung könnte jeder Container im gemeinsamen Netz eine Tailnet-Adresse vortäuschen.
- Tailnet-Quellen nur über die Tailnet-Schnittstelle: Eine gefälschte Quelle aus dem Tailnet-Bereich
  aus dem Internet scheitert am TCP-Handshake (die Antwort geht ins Tailnet). Zusätzlich verwirft der
  Paketfilter der VPS (Kette vor Docker) Pakete mit Tailnet-Quelle, die nicht über die
  Tailnet-Schnittstelle kommen. Nachweis im Infra-Test.

### Tailnet-Weg für den Browser (OD-6)
- Entschieden 24.12.2026 (Fabian, OD-6): gleiche Hostnamen. Geräte im Tailnet lösen die Archiv-Hosts auf die Tailnet-Adresse der
  VPS auf (Split-DNS im Tailnet mit eigenem Resolver, Hosts-Eintrag nur als Rückfall auf dem Mac).
  Die Anfrage trifft auf `websecure` mit Tailnet-Quelle; `geo-ch` lässt sie zu, `X-Real-Ip` trägt die
  Tailnet-Adresse. Passkeys (RP-ID), Anmelde-Rücksprünge und Zertifikate bleiben gleich.
- Alternative: eigener Tailnet-Name über `tailscale serve` für Web-App und Anmeldung. Verworfen: neue
  Ursprünge für Passkeys, Rücksprünge und Cookies; der Tailnet-Name müsste in Realm oder
  `.well-known` öffentlich werden.
- Alternative für die Länder-Sperre allein: Exit-Node in der Schweiz. Wirkt ohne Änderung am Archiv,
  zählt aber nicht als Tailnet-Weg für den Schalter.
- Tailscale-ACL begrenzt, welche Geräte die VPS auf 443 erreichen (Infra-Anteil).

### Schalter «nur Tailnet»
- Datenmodell: `public.zugang_einstellung` (eine Zeile: `nur_tailnet`, `ausnahme_webseiten`, `version`,
  `geaendert_von`, `geaendert_am`) und `public.zugang_einstellung_verlauf` (nur Anhängen). Die Version
  wird als starkes ETag verwendet. Changeset im öffentlichen Schema, weil der Schalter
  mandantenübergreifend wirkt.
- API: `GET /api/v1/verwaltung/zugang` (Stand), `PUT /api/v1/verwaltung/zugang` mit `nurTailnet`,
  `ausnahmeWebseiten`, `bestaetigt: true` und `If-Match`. Recht: Inhaber des Betreiber-Mandanten
  (Konfiguration `archiv.zugang.betreiber-mandant`, OD-7). Step-up wie Spec 15 (403
  `ZWEITER_FAKTOR_NOETIG`); ohne Bestätigung 400 `ANFRAGE_UNGUELTIG`; Einschalten nicht über den
  Tailnet-Weg 409 `ZUGANG_NICHT_TAILNET`. Fehlendes `If-Match` ergibt 428 `VERSION_FEHLT`, eine
  abweichende Version 412 `VERSION_KONFLIKT`; bei einem Speicherfehler folgt 503
  `SPEICHER_NICHT_ERREICHBAR`. Lesen und Ändern liefern bei Erfolg 200 mit starkem ETag. Ausschalten
  ist von überall zulässig, wo die Anfrage durchkommt.
- Wirkung: `ZugangRouteFilter` als Vert.x-Routenfilter vor JAX-RS und vor den statischen Dateien der
  PWA, damit auch die Web-App-Hülle gesperrt ist. Er liest den Zustand aus einem Speicherwert, den
  eine Änderung sofort setzt und ein Abgleich mit der Datenbank alle 5 Sekunden nachführt (Wirkfrist
  höchstens 5 Sekunden, auch bei einer zweiten Instanz). Bis zum ersten erfolgreichen Lesen gilt
  «nur Tailnet» als eingeschaltet (fail-closed); bei einem späteren vorübergehenden Lesefehler bleibt
  der letzte gültige Zustand aktiv und eine Warnung wird protokolliert.
- Tailnet-Weg im Filter: genau ein `X-Archiv-Zugangsweg: tailnet`-Merkmal, nur vom Peer mit der festen
  Traefik-Adresse. Der Schalter leitet den Tailnet-Weg nicht aus `X-Real-Ip` ab.
- Ausnahmen: `/q/health/live` und die ausdrücklich definierten Betriebspfade; `/public/`, solange
  `ausnahme_webseiten` gesetzt ist. Auch direkte Verbindungen aus anderen Containern werden im Modus
  «nur Tailnet» gesperrt, sofern sie nicht über den Tailnet-Weg oder eine dieser Pfadausnahmen kommen.
  Entscheid Fabian 26.12.2026: Die Ausnahme für Verbindungen ausserhalb der Traefik-Adresse entfällt,
  weil Container im gemeinsamen Netz sonst die Tailnet-Sperre umgehen könnten. Die Anmeldung und
  Rechte laufen nach dem Filter unverändert.
- Der Filter nimmt als Betriebspfade `/q/health/live`, `/q/health/ready`, `/q/metrics`,
  `/q/openapi` sowie `/q/swagger-ui` und dessen Unterpfade aus. Der öffentliche Liveness-Router
  beantwortet ausschliesslich `/q/health/live`. Die übrigen Betriebspfade gehören zur lokalen
  Quarkus-Management-Schnittstelle und werden nicht über öffentliche Router veröffentlicht; diese
  Schnittstelle bleibt an Loopback gebunden. Im Produktionsprofil sind OpenAPI und Swagger UI
  deaktiviert; das OpenAPI-Dokument für den Client wird beim Build erzeugt. Pfade mit
  Segmentparametern gelten nicht als Ausnahmen.
- Oberfläche: Bereich «Zugang» in der Verwaltung, nur für Berechtigte sichtbar; Bestätigungsdialog
  mit den Folgen (alle Benutzer aller Mandanten ausserhalb des Tailnets ausgesperrt; Ausnahme
  Webseiten). Nach dem Step-up öffnet die PWA den Dialog wieder (Muster Spec 15).
- Produktionskonfiguration: `archiv.api-token.vertrauenswuerdige-proxies` muss im Profil `prod`
  nicht leer sein. Fehlt `ARCHIV_VERTRAUENSWUERDIGE_PROXY_NETZE`, bricht die Startprüfung mit einer
  klaren Meldung ab. Isolierte Stacks ohne Proxy konfigurieren Loopback-Netze; der Produktions-Stack
  bezieht das Proxy-Netz verpflichtend aus seiner Deploy-Konfiguration.
- Protokoll: neue Aktion `ZUGANG_GEAENDERT` im Zugriffsprotokoll des Betreiber-Mandanten mit
  Benutzer, altem und neuem Zustand, Ausnahme; nie Adressen. Alarm-Mail `ZUGANG_GEAENDERT` nach
  Spec 06, 6.7. Der Alarm wird mit der Einstellungsversion im selben Commit vorgemerkt und nach
  dessen Abschluss durch die Überwachung zugestellt; fehlgeschlagene Zustellungen werden wiederholt.

### Wiederherstellung des Schalterzustands
Die Zeile `public.zugang_einstellung` wird mit dem Datenbankstand wiederhergestellt. Das
Wiederherstellen und gegebenenfalls gezielte Vorbereiten dieses Zustands ist ausschliesslich in
einem isolierten Probe- oder Testprojekt zulässig und erfolgt mit der Datenbank-Eigentümerrolle
`archiv_owner`, bevor die API gestartet wird. So liest der Start den wiederhergestellten Zustand
ein, bevor der Laufzeit-Cache aktiv ist. Dieser Probeweg ändert weder den produktiven
Ernstfall-Restore noch dessen bestehende Freigaben und Ablauf.

### Anmelde-Host (OD-5)
- Entschieden 24.12.2026 (Fabian, OD-5): Der Anmelde-Host trägt `geo-ch@file`, aber nicht den Schalter. Eine Anmeldung von
  ausserhalb des Tailnets (aus der Schweiz) bleibt möglich, bringt aber keinen Zugriff, weil Web-App
  und API sperren. Begrenzt durch Drossel, Schutz gegen Durchprobieren, Passkey und TOTP im Realm.
- Harte Variante: Deploy-Variable `ARCHIV_ANMELDUNG_NUR_TAILNET` ersetzt am Router `archiv-auth`
  `geo-ch@file` durch eine Quellsperre auf die Tailnet-Bereiche (feste Form in der Policy).
  Die Compose-Variante dafür ist vorhanden; ihre Auswahl im Deploy bleibt Teil der offenen Aufgabe
  53.7. Voraussetzung für den Anmelde-Host ist erfüllt: Im Produktionsprofil bezieht das Backend
  die OIDC-Schlüssel intern bei deaktivierter Discovery; der öffentliche Issuer bleibt zur
  Tokenprüfung konfiguriert. Die Erreichbarkeit des internen Wegs auf der VPS bleibt in Aufgabe 53.4
  nachzuweisen.

### Webseiten-Schnittstelle
Das Plugin ruft das Archiv nur serverseitig aus dem Webhosting auf, auch für den Chatbot und für
Downloads; Besucher im Ausland bleiben darum unberührt. Massgebend ist, dass die Ausgangsadresse des
Webhostings in der Länderliste liegt. Ordnet der Lieferant sie falsch zu, fällt die Website aus; dafür
gibt es die Zusatzbereiche der VPS und eine Website-Probe nach jedem Listenwechsel. Im Modus «nur
Tailnet» bleibt `/public/` mit Ausnahme erreichbar (OD-1); die Webseiten-Schlüssel schützen ihn wie
bisher.

### Vorsignierte Adressen (OD-8)
Downloads der Web-App laufen über vorsignierte Adressen direkt beim Object Storage, an Traefik vorbei.
Eine solche Adresse entsteht nur nach angemeldeter, zugelassener Anfrage, gilt höchstens 5 Minuten
und wäre in dieser Zeit auch aus dem Ausland nutzbar. Lese-Token und Treuhänder im Privatmandanten
erhalten unabhängig davon einen geschützten Stream. Entschieden 24.12.2026 (Fabian, OD-8):
Restrisiko annehmen und im Modus «nur Tailnet» die Ausgabe auf den geschützten Stream umstellen,
damit der Modus auch die Dateien umfasst. Ob der Object Storage Bedingungen auf Quelladressen kennt,
ist nicht Teil dieser Spec.

### Antwort an gesperrte Clients (OD-3)
Traefik antwortet bei `ipAllowList` mit 403 und dem Text `Forbidden` (Klartext). Eine eigene Seite
bräuchte die Middleware `errors`, die die Policy verbietet. Der `ZugangRouteFilter` antwortet darum
genau gleich (403, `text/plain`, `Forbidden`, `Cache-Control: no-store`, ohne Cookie), damit Land und
Modus nicht unterscheidbar sind. Kein Problem-Details-Code, kein Hinweis auf Schweiz oder Tailnet.

### Protokoll und Kennzahlen
- Traefik zählt Anfragen je Router und Status bereits (Prometheus, lokal); 403 am Archiv-Router ist
  die Kennzahl der Länder-Sperre. Keine Adressen als Tag.
- Backend: `archiv_zugang_verweigert_total` mit `grund` (`NUR_TAILNET`); `archiv_zugang_zustand` (0/1).
  Kein Eintrag im Zugriffsprotokoll je gesperrter Anfrage.
- Das Zugriffslog von Traefik enthält gesperrte Anfragen mit Adresse; Aufbewahrung im Infra-Anteil
  festhalten (B14); Stand und offene Punkte in `docs/betrieb/zugangsbeschraenkung.md`
  «Protokolle und Aufbewahrung».

### Überwachung und Deploy-Prüfungen (OD-4)
- Entschieden 24.12.2026 (Fabian, OD-4): Der Liveness-Router `archiv-health` bleibt ohne `geo-ch@file`; er beantwortet nur
  `/q/health/live` gedrosselt und verrät nichts. Externe Überwachung und die Liveness-Prüfung des
  Runners funktionieren dann unverändert.
- Die übrigen Prüfungen des Runners (OIDC-Discovery, 401/404-Erwartungen) erreichen das Archiv aus
  dem Ausland nicht mehr. Sie wandern in eine Prüfung auf der VPS über das Deploy-Kommando
  (Infra-Anteil). Der Runner prüft dafür, dass ein Archiv-Pfad 403 liefert, nur als Hinweis und nicht
  als Fehler, weil ein Runner auch in der Schweiz stehen kann.
- Welche Quelladresse Traefik bei einer Prüfung von der VPS selbst sieht, ist zu messen; bei Bedarf
  wird die eigene Adresse der VPS als Zusatzbereich geführt.
- Beauftragte Prüfungen von aussen (externer Penetrationstest, Spec 13, Requirement 9) erhalten
  befristete Zusatzbereiche.
- Workflow-Änderungen in `.github/workflows/` mergt nur Fabian.

### Mail-Eingang und SFTP
Kein HTTP, ausserhalb dieser Spec. SFTP behält seine eigene Freigabe; der Mail-Eingang holt Nachrichten
ab und nimmt keine HTTP-Anfragen von aussen an.

### Notfallzugang
- Tailnet fällt aus, Fabian im Ausland: Deploy-Variable `ARCHIV_LANDSPERRE=aus` (GitHub Environment)
  und Deploy per `workflow_dispatch` vom Telefon; die Router des Archivs laufen dann ohne
  `geo-ch@file`. Die Policy lässt das nur mit dieser Variable zu; Deploy-Warnung und Alarm-Mail
  `ZUGANG_NOTFALL`. Entscheid Fabian 25.12.2026: Nur die API verarbeitet den Wert beim Start;
  ungültige Werte verhindern den Start. Jeder API-Start wird protokolliert; je gesetztem Schalter wird
  bis zur Rückstellung höchstens eine Mail ausgelöst. Ein weiterer Deploy mit unverändert gesetztem
  Schalter löst keine neue Mail aus. Der bestehende Alarmspeicher hält fehlgeschlagene Zustellungen
  offen, damit die Überwachung sie wiederholen kann. Rückstellen mit dem nächsten Deploy ohne Variable.
- Umsetzung 53.5: Die Standarddatei behält die Länder-Sperre. `compose.land-sperre-aus.yml` ist
  der dafür vorgesehene Override. `compose.anmeldung-nur-tailnet.yml` ersetzt beim Anmelde-Router
  die Länder-Sperre durch die freigegebene Tailnet-Quellbereichsliste. Die Auswahl der Overrides
  und die Deploy-Warnung sind Teil der noch offenen Aufgabe 53.7; Quellbereiche bleiben ausserhalb
  des Repositorys.
- Modus «nur Tailnet» ohne Tailnet: `ARCHIV_NUR_TAILNET_NOTAUS=ein` übersteuert den Schalter beim
  Start; jeder API-Start mit aktivem Schalter wird protokolliert. Je Schalter wird bis zur
  Rückstellung höchstens eine Mail ausgelöst; ein weiterer Deploy löst keine neue Mail aus.
- Beide in `docs/notfall/notfallunterlagen.md` und `docs/betrieb/deploy-environment.md`; Ablauf,
  Rückstellung, Alarme, Zusatzbereiche und Aufbewahrung in `docs/betrieb/zugangsbeschraenkung.md`
  (Aufgabe 54.4).

## Sicherheitsfolgen
- Die Länder-Sperre ist keine Authentisierung. VPN, Proxys und gemietete Server mit Ausgang in der
  Schweiz umgehen sie; sie senkt vor allem breit gestreute Angriffe und Rauschen.
- Fehlzuordnungen der Lite-Liste sperren einzelne Nutzer in der Schweiz aus oder lassen ausländische
  Netze zu. Gegenmittel: Zusatzbereiche, Website-Probe, monatliche Aktualisierung.
- Der Modus «nur Tailnet» sperrt alle Benutzer aller Mandanten ausserhalb des Tailnets aus (Joel,
  Treuhänder, Geschäftsstelle). Wer die Inhaber-Sitzung übernimmt, kann ihn ausschalten; Gegenmittel
  sind Step-up, Protokoll und Alarm-Mail.
- Jedes Gerät im Tailnet gilt standortunabhängig als zugelassen; ein entwendetes Gerät im Tailnet
  umgeht beide Sperren. Gegenmittel: Tailscale-ACL, Geräte entziehen.
- Die Notfallvariablen öffnen das Archiv wieder breit; sie sind nur über GitHub mit Fabians Konto
  setzbar und lösen Alarm aus.

## Entscheide OD-1 bis OD-10
Alle entschieden 24.12.2026 (Fabian) wie empfohlen.

| OD | Frage | Optionen | Entscheid |
| --- | --- | --- | --- |
| OD-1 | Webseiten-Schnittstelle im Modus «nur Tailnet» | A: Ausnahme standardmässig gesetzt; B: standardmässig mitgesperrt | entschieden 24.12.2026 (Fabian): A, sonst fallen die Mandanten-Websites beim Einschalten aus |
| OD-2 | Veraltete Liste | A: letzte gute Liste weiter, Warnung ab 45 Tagen; B: nach 90 Tagen fail-closed | entschieden 24.12.2026 (Fabian): A; eine alte Liste ist fast gleich gut, ein Aussperren aller wäre schlimmer |
| OD-3 | Antwort an Gesperrte | A: neutral 403 `Forbidden` wie Traefik; B: Hinweis «nur aus der Schweiz bzw. über das Tailnet» | entschieden 24.12.2026 (Fabian): A |
| OD-4 | Überwachung und Deploy-Prüfung | A: Liveness-Router ausnehmen, übrige Prüfungen auf die VPS; B: Überwachung nur aus der Schweiz, Liveness gesperrt | entschieden 24.12.2026 (Fabian): A |
| OD-5 | Anmelde-Host im Modus «nur Tailnet» | A: nur Länder-Sperre, harte Variante per Deploy-Variable; B: `forwardAuth` zum Backend (Policy-Ausnahme) | entschieden 24.12.2026 (Fabian): A |
| OD-6 | Browser-Zugang über das Tailnet | A: gleiche Hostnamen über Split-DNS; B: eigener Tailnet-Name; C: nur Exit-Node in der Schweiz | entschieden 24.12.2026 (Fabian): A |
| OD-7 | Wer schaltet «nur Tailnet» | A: nur Inhaber des Betreiber-Mandanten (`urinet`); B: jeder Inhaber | entschieden 24.12.2026 (Fabian): A, weil der Schalter alle Mandanten trifft |
| OD-8 | IPv6 und vorsignierte Adressen | A: vorerst nur IPv4; im Modus «nur Tailnet» Stream statt vorsignierter Adresse; B: Restrisiko ohne Stream | entschieden 24.12.2026 (Fabian): A |
| OD-9 | Namensnennung DB-IP | A: in Hilfe und Impressum der Web-App plus Infra-README; B: zusätzlich auf der 403-Antwort | entschieden 24.12.2026 (Fabian): A; B widerspräche OD-3 |
| OD-10 | Merge der monatlichen Liste | A: Agent merged nach grüner Plausibilisierung, Fabian sieht die Zusammenfassung; B: Fabian merged jede Liste | entschieden 24.12.2026 (Fabian): A |

## Folgeänderungen an bestehenden Dokumenten (Aufgabe 52.2)
| Dokument | Änderung |
| --- | --- |
| Spec 01, Requirement 16 (Betrieb) | Hinweis: öffentliche Router tragen `geo-ch@file` (Spec 16). |
| Spec 06, 6.7 | Auslöser `ZUGANG_GEAENDERT`, `ZUGANG_NOTFALL`. |
| Spec 13, Req 3 und design.md | Neuer Prüfbereich B17; Glossar «16 Bereiche» auf 17. |
| Spec 15, design.md «Erreichbarkeit» | Hinweis: Tailnet-Weg gilt auch im Modus «nur Tailnet». |
| `docs/betrieb/zugangsweg-tailnet.md` | Verhältnis zur Länder-Sperre und zum Schalter. |
| `docs/betrieb/deploy-environment.md`, `docs/notfall/notfallunterlagen.md` | Notfallvariablen, Zusatzbereiche. |
| `docs/betrieb/ueberwachung-erreichbarkeit.md`, `docs/alarme.md` | Liveness-Ausnahme, Alarme. |
| `docs/umsetzungsplan.md` | Zeile für Spec 16 (mit diesem PR). |

## Entscheid Fabian 25.12.2026
**K1721C – Proxy- und Zustandskonfiguration; Stufe: technische Korrektur; Status: umgesetzt.**
Der Produktionsstart verlangt eine nicht leere Proxy-Netz-Konfiguration. Der Abgleich des Schalters
behält nach einem erfolgreichen Lesen bei vorübergehenden Lesefehlern den zuletzt gültigen Wert; bis
zum ersten erfolgreichen Lesen bleibt der Zustand fail-closed.

## Prüfbereich B17 für Spec 13 (Leitfragen)
- Trägt jeder öffentliche Router des Archivs `geo-ch@file` an erster Stelle, auch der Anmelde-Host?
  Gibt es Wege an Traefik vorbei (veröffentlichte Ports, Nachbar-Router, Pfade ohne Router)?
- Prüft die Sperre die echte Verbindungsadresse für IPv4 und IPv6? Lassen sich `X-Forwarded-For` oder
  `X-Real-Ip` nutzen? Ist die Bindung an die feste Traefik-Adresse (SR-B16-03) wirksam?
- Lässt sich eine Tailnet-Quelle von aussen vortäuschen? Gilt der Tailnet-Weg nur für Geräte des
  eigenen Tailnets, und begrenzt die ACL die erreichbaren Ports?
- Kann eine App `geo-ch` selbst definieren oder überschreiben, oder einen anderen `@file`-Verweis
  nutzen? Ist das Weglassen nur mit Notfallvariable möglich?
- Wird die Länderliste vollständig plausibilisiert, und bleibt das System bei fehlender oder
  kaputter Liste geschlossen?
- Schalter: Step-up, Recht, Bestätigung, Selbstaussperrschutz, Wirkfrist, fail-closed bei
  unlesbarem Zustand, Abdeckung der PWA-Hülle und aller API-Pfade, Ausnahmen genau wie beschrieben?
- Verraten Antworten Land, Modus oder Produkt? Unterscheiden sich die Antworten von Traefik und
  Backend?
- Was bleibt erreichbar: vorsignierte Adressen, Liveness, Anmelde-Host, ACME-Pfad?
- Notfallvariablen: Wer kann sie setzen, und wird jede Nutzung gemeldet?
- Rückwirkungen auf B4 (Quelladresse der Prüfgrenzen), B11 (Netze, Labels, Policy) und B16 (Merkmal).

## Teststrategie
- Cucumber unter `features/sicherheit/zugang/` mit `@spec-16`: Schalter (Recht, Step-up, Bestätigung,
  409 ausserhalb des Tailnets, Wirkfrist, Ausnahme Webseiten an/aus, Liveness), Tailnet-Erkennung mit
  simulierten Quellen (Peer = feste Traefik-Adresse bzw. anderer Peer, `X-Real-Ip` in und ausserhalb
  der Tailnet-Bereiche, Merkmal `X-Archiv-Zugangsweg`), neutrale Antwort, Protokoll und Alarm,
  Notaus. Testadressen nur aus Dokumentationsnetzen und dem Tailnet-Bereich.
- JUnit: `ZugangRouteFilter` (Reihenfolge, statische Dateien), Abgleich des Zustands, Kennzahlen;
  `ZugangComposeTest` für die Labels des Archivs (Verweis an erster Stelle, Ausnahme Liveness,
  Notfallvariable, keine Definition von `geo-ch`).
- Infra-Tests im Infra-Repository: Compose-Policy für alle Fälle des Verweises; Traefik-Probe in
  Docker mit einer Test-Liste, in der ein Testnetz als «Schweiz» gilt und ein zweites nicht (Muster
  des bestehenden SFTP-Quelladressen-Tests), mit gefälschten Headern, fehlender und kaputter Datei,
  ACME-Pfad; `unittest` des Listen-Erzeugers mit synthetischen CSV-Dateien je Plausibilitätsprüfung.
- Abnahme [Fabian]: Probe von aussen (Ausland ohne Tailnet 403, Schweiz 200, Ausland mit Tailnet 200),
  Website-Probe, Zertifikatserneuerung beobachtet.
