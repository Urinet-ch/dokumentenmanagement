# Requirements Document — 16 Zugangsbeschränkung: nur Schweiz, optional nur Tailnet
## Einleitung
Diese Spec beschränkt den Zugang zum Archiv über HTTP auf Quelladressen aus der Schweiz und gibt dem
Inhaber zusätzlich einen Schalter, mit dem das Archiv nur noch über das Tailnet erreichbar ist.
Grundlage ist Fabians Auftrag vom 24.12.2026 («Zugriffe nur aus der Schweiz, als Option nur über das
Tailnet») mit den Entscheiden E1 bis E3 vom selben Tag. Heute ist das Archiv über Traefik aus dem
ganzen Internet erreichbar; nur der Zugangsweg für Lese-Tokens (Spec 15, Requirement 8) und die
SFTP-Freigabe (Spec 13, B6) sind auf bestimmte Quellen beschränkt.

Die Länder-Sperre ist ein **gemeinsamer Baustein der VPS** (Infra-Repository): eine feste
Traefik-Middleware `geo-ch@file` mit der Länderliste, die jede App per Router-Label nutzt, weil
dieselbe Einschränkung auch für weitere Apps auf der VPS vorgesehen ist (Auftrag vom 24.12.2026).
Diese Spec beschreibt die Anforderungen des Archivs an den Baustein, seine Nutzung durch das Archiv
und den app-seitigen Schalter «nur Tailnet». Bau und Pflege des Bausteins gehören ins Infra-Repository.

**Status:** Entwurf vom 24.12.2026. E1 bis E3 sind entschieden (unten). Die Entscheide OD-1 bis
OD-10 hat Fabian am 24.12.2026 wie empfohlen getroffen (Aufgabe 52.1, `design.md` «Entscheide
OD-1 bis OD-10»); die Kriterien unten sind danach nachgeführt. Die technische Umsetzung folgt in den
Aufgaben.

**Entscheide Fabian 24.12.2026:**
- **E1 Umfang:** Die Schweiz-Sperre gilt für alles Archiv-HTTP: Web-App, Anmeldung (Anmelde-Host),
  API einschliesslich der Webseiten-Schnittstelle der Mandanten-Websites. Ausgenommen sind SSH für
  den Deploy (Runner von GitHub Actions im Ausland), die Validierung von Let's Encrypt (Prüfstellen im
  Ausland) und der Tailnet-Weg, der unabhängig vom Standort des Geräts immer gilt.
- **E2 Geo-Daten:** Eine freie Länderliste (zum Beispiel DB-IP Lite Country, CC BY 4.0) wird monatlich
  in GitHub Actions bezogen, plausibilisiert und als Artefakt mit dem Deploy ausgeliefert. Der Server
  lädt nichts selbst aus dem Internet.
- **E3 Option «nur Tailnet»:** globaler Schalter in der Verwaltung, nur für den Inhaber, mit
  Passkey-Step-up (wie Spec 15, A14); wirkt sofort für Web-App und API; die Webseiten-Schnittstelle
  kann wahlweise ausgenommen bleiben; das Umschalten wird protokolliert und löst eine Alarm-Mail aus.
- **Ergänzung 24.12.2026:** Die Länder-Sperre wird als gemeinsamer Infra-Baustein gebaut
  (`geo-ch@file`, Liste über den Infra-Weg). Tailscale-Posture (Standortprüfung der Geräte) wird nicht
  verwendet; der Tailnet-Weg gilt standortunabhängig.

Leitplanken: Die Länder-Sperre verkleinert die Angriffsfläche, sie ist keine Anmeldung. Sie ersetzt
keine Prüfung von Token, Sitzung oder Rechten; Anfragen über Proxys oder VPN mit Ausgang in der
Schweiz bleiben möglich (design.md «Sicherheitsfolgen»). Hostnamen, Adressen und Betriebswerte stehen
nicht im Repository.

Die Kriterien folgen EARS auf Deutsch. Jedes Kriterium nennt seinen Nachweis. Vorgesehene
Cucumber-Szenarien liegen unter `backend/src/test/resources/features/sicherheit/zugang/`, tragen
`@spec-16` und die Kriterien-Tags `@req-x.y`. «Nachweis: Infra-Test» bezeichnet Tests im
Infra-Repository (Compose-Policy, Traefik-Probe mit simulierten Quelladressen). Ausnahmen verwenden
«Nachweis: JUnit», «Nachweis: Dokument» oder «Nachweis: manuell [Fabian]» wie in Spec 01. Alle
Testdaten und Testadressen sind synthetisch (Dokumentationsnetze nach RFC 5737 und RFC 3849).

## Glossar
- **Länderliste** – Liste der IP-Bereiche, die der Datenlieferant der Schweiz zuordnet, als CIDR, mit
  Stand und Quelle; Teil des Infra-Bausteins.
- **`geo-ch@file`** – gemeinsame Traefik-Middleware (ipAllowList) der VPS mit Länderliste und
  Tailnet-Bereichen; einzige zulässige Form der Länder-Sperre in den Router-Labels.
- **Öffentlicher Router** – jeder Traefik-Router des Archivs auf dem öffentlichen EntryPoint: Web-App,
  API, Webseiten-Schnittstelle, Liveness und Anmelde-Host.
- **Tailnet-Weg** – jeder Zugang, dessen Quelle Traefik als Gerät im Tailnet erkennt: der
  Lese-Token-Weg nach Spec 15 und der Browser-Zugang nach design.md «Tailnet-Weg für den Browser».
- **Modus «nur Tailnet»** – Zustand des globalen Schalters, in dem das Archiv ausserhalb des
  Tailnet-Wegs keine Anfrage an Web-App und API beantwortet.
- **Zusatzbereiche** – Bereiche, die über eine Deploy-Variable zusätzlich zur Länderliste zugelassen
  werden (zum Beispiel ein beauftragter Penetrationstest); nie im Repository.

---

### Requirement 1: Länder-Sperre im Archiv
**User Story:** Als Inhaber möchte ich, dass das Archiv nur aus der Schweiz erreichbar ist, damit
automatisierte Angriffe aus dem Ausland gar nicht erst bis zur Anmeldung oder API gelangen.

#### Acceptance Criteria
1. Jeder öffentliche Router des Archivs ausser dem Liveness-Router nach 1.6 SOLL die Middleware
   `geo-ch@file` als erste Middleware führen;
   eine Anfrage, deren Quelladresse weder in der Länderliste noch in einem Tailnet-Bereich noch in den
   Zusatzbereichen liegt, SOLL mit HTTP 403 enden, bevor sie einen Dienst erreicht (E1). Nachweis: JUnit
   (`ZugangComposeTest`) und Infra-Test (simulierte Quellen).
2. Die Länder-Sperre SOLL den Anmelde-Host einschliessen (E1). Nachweis: JUnit
   (Anmelde-Host-Router in `ZugangComposeTest`) und Infra-Test.
3. Die Länder-Sperre SOLL die Webseiten-Schnittstelle `/public/` einschliessen; die Mandanten-Websites
   SOLLEN weiter funktionieren, solange sie serverseitig aus der Schweiz aufrufen (design.md
   «Webseiten-Schnittstelle»). Nachweis: manuell [Fabian] (Website-Probe nach Deploy) und Infra-Test.
4. Die Länder-Sperre SOLL die Validierung von Let's Encrypt nicht behindern; Ausstellung und
   Erneuerung der Zertifikate SOLLEN ohne Ausnahme in der Länderliste gelingen (E1). Nachweis: Dokument
   (design.md «Let's Encrypt») und Infra-Test.
5. Die Länder-Sperre SOLL den Deploy per SSH und Nachbar-Apps, die `geo-ch@file` nicht nutzen, nicht
   betreffen. Nachweis: Infra-Test (Compose-Policy).
6. Der nach OD-4 (entschieden 24.12.2026) ausgenommene Liveness-Router SOLL ausschliesslich `/q/health/live`
   beantworten und keine weitere Angabe liefern. Nachweis: JUnit (`ZugangComposeTest`) und Infra-Test.

### Requirement 2: Anforderungen an den Infra-Baustein
**User Story:** Als Betreiber möchte ich eine gemeinsame, nachvollziehbare und freie Länderliste,
damit alle Apps der VPS dieselbe Sperre ohne Laufzeit-Download nutzen.

#### Acceptance Criteria
1. Der Infra-Baustein SOLL die Länderliste monatlich in GitHub Actions beim Datenlieferanten beziehen,
   nur die Bereiche der Schweiz übernehmen, sie zu minimalen CIDR zusammenfassen und mit Stand, Quelle
   und Prüfwert als Artefakt über den Infra-Weg ausliefern (E2). Nachweis: Infra-Test und Dokument
   (Infra-README).
2. Der Baustein SOLL die Liste vor jeder Übernahme plausibilisieren (Format, Mindestzahl der Netze,
   Bandbreite der Adressanzahl, höchstzulässige Änderung gegenüber der letzten guten Liste, nur
   öffentliche Unicast-Bereiche); scheitert eine Prüfung, SOLL er nichts übernehmen und rot melden.
   Nachweis: Infra-Test (je Prüfung ein Fall).
3. Der Server SOLL die Länderliste nie selbst aus dem Internet laden (E2, Invariante des
   Infomaniak-Blueprints). Nachweis: Dokument und Infra-Test.
4. Die Compose-Policy SOLL für die Länder-Sperre nur den Verweis auf die feste Middleware `geo-ch@file`
   zulassen, keine app-eigenen Länderlisten in Labels und keine anderen `@file`-Verweise. Nachweis:
   Infra-Test und `ZugangComposeTest` (Spiegel im Archiv-Repository).
5. Die Lizenz der Länderliste SOLL festgehalten und eingehalten werden; bei DB-IP Lite (CC BY 4.0) SOLL
   die Namensnennung mit Verweis auf den Lieferanten im Archiv in Hilfe und Impressum der
   Web-App stehen (OD-9, entschieden 24.12.2026).
   Nachweis: Dokument und Browser-Szenario.
6. Jede neue Liste SOLL als nachvollziehbare Änderung (Netze und Adressen dazu und weg) im
   Infra-Repository landen, nie unbemerkt; ein Agent merged sie nach grüner Plausibilisierung (OD-10,
   entschieden 24.12.2026). Nachweis: Dokument.

### Requirement 3: Veraltete, fehlende oder ungültige Liste
**User Story:** Als Inhaber möchte ich, dass eine kaputte Liste nie das Archiv öffnet und eine alte
Liste mich nicht ohne Vorwarnung aussperrt.

#### Acceptance Criteria
1. WENN die Middleware `geo-ch@file` fehlt oder Traefik sie nicht laden kann, DANN SOLLEN die
   öffentlichen Router des Archivs keine Anfrage an die Dienste weitergeben (fail-closed). Nachweis:
   Infra-Test.
2. WENN eine neue Liste die Plausibilisierung nicht besteht, DANN SOLL die letzte gute Liste aktiv
   bleiben. Nachweis: Infra-Test.
3. WENN die aktive Liste älter als die Warnfrist ist, DANN SOLL sie weiter gelten und der Baustein eine
   Warnung melden (OD-2, entschieden 24.12.2026). Nachweis: Infra-Test und Dokument (`docs/alarme.md`).

### Requirement 4: Quelladresse und Vertrauensgrenze
**User Story:** Als Inhaber möchte ich, dass die Sperre auf der echten Quelladresse beruht und sich
nicht durch selbst gesetzte Header umgehen lässt.

#### Acceptance Criteria
1. Die Länder-Sperre SOLL auf der Verbindungsadresse prüfen, die Traefik sieht, nie auf
   `X-Forwarded-For`, `X-Real-Ip` oder einem anderen Header des Clients. Nachweis: Infra-Test
   (gefälschte Header) und `ZugangComposeTest` (keine `ipStrategy`).
2. Der Infra-Anteil SOLL nachweisen, dass Traefik für IPv4 und, sobald angeboten, für IPv6 die echte
   Quelladresse sieht und nicht die Adresse eines Docker-Gateways oder Proxys. Nachweis: Infra-Test und
   manuell [Fabian] (Probe von aussen nach Deploy).
3. Das Backend SOLL `X-Real-Ip` nur auswerten, wenn der unmittelbare Peer die feste Adresse von Traefik
   ist (SR-B16-03, PR #1713); sonst gilt die Anfrage für den Schalter nach Requirement 6 als nicht aus
   dem Tailnet. Nachweis: Cucumber (`@req-4.3`) und JUnit (`QuellAdresseHttpTest`).
   Nachweis: Dokument (Folgeänderung 52.3: PR #1713, Urinet-ch/infomaniak-vps#69 und
   `tools/lese_token_probe.py`); Cucumber und JUnit bleiben für die Funktionsumsetzung erforderlich.
4. Ein vom Client gesendetes `X-Real-Ip` SOLL auf allen öffentlichen Routern durch die
   Verbindungsadresse ersetzt sein, bevor die Anfrage das Backend erreicht. Nachweis: Infra-Test.
5. Solange die Archiv-Hosts keine IPv6-Adresse veröffentlichen, genügt eine IPv4-Liste; eine
   IPv6-Veröffentlichung SOLL erst mit IPv6-Liste und bestandenem Nachweis nach 4.2 erfolgen (OD-8,
   entschieden 24.12.2026). Nachweis: Dokument.
6. Solange `geo-ch@file` nur IPv4-Bereiche enthält, SOLL die Middleware nur an Routern von Hosts ohne
   AAAA-Eintrag hängen; ein Prüfschritt im Infra-Anteil SOLL warnen, sobald ein Host mit
   `geo-ch@file` einen AAAA-Eintrag hat. Vor jedem neuen AAAA-Eintrag eines solchen Hosts SOLL die
   IPv6-Liste mitgeliefert sein. Nachweis: Infra-Test und Dokument (Infra-README).

### Requirement 5: Tailnet-Weg
**User Story:** Als Fabian möchte ich auch aus dem Ausland über das Tailnet arbeiten können, mit
Web-App, Anmeldung und API.

#### Acceptance Criteria
1. Eine Anfrage über den Tailnet-Weg SOLL unabhängig vom Standort des Geräts weder der Länder-Sperre
   noch dem Modus «nur Tailnet» unterliegen (E1); eine Standortprüfung der Geräte (Tailscale-Posture)
   SOLL nicht verwendet werden. Nachweis: Infra-Test, Cucumber (`@req-5.1`) und Dokument.
2. Der Browser-Zugang über das Tailnet SOLL dieselben Hostnamen wie der öffentliche Zugang verwenden,
   damit Passkeys, Anmelde-Rücksprünge und Zertifikate unverändert gelten (OD-6, entschieden 24.12.2026).
   Nachweis: manuell [Fabian].
3. Das Archiv SOLL den Tailnet-Weg nur aus einem Merkmal ableiten, das Traefik setzt, oder aus der
   Verbindungsadresse, die Traefik weitergibt, nie aus einem Header des Clients; der Lese-Token-Weg nach
   Spec 15 bleibt unverändert. Nachweis: Cucumber (`@req-5.3`) und Infra-Test.
4. Der Infra-Anteil SOLL sicherstellen, dass Tailnet-Quelladressen nur über die Tailnet-Schnittstelle
   eintreffen können. Nachweis: Infra-Test und Dokument.

### Requirement 6: Schalter «nur Tailnet»
**User Story:** Als Inhaber möchte ich das Archiv bei Bedarf sofort auf das Tailnet beschränken, ohne
Deploy, damit ich bei einem Verdacht schnell reagieren kann.

#### Acceptance Criteria
1. Das Archiv SOLL einen globalen Schalter «nur Tailnet» führen, den nur der Inhaber des
   Betreiber-Mandanten (OD-7, entschieden 24.12.2026) in der Verwaltung ändern darf; jeder andere Aufruf SOLL mit
   HTTP 403 enden und `VERWEIGERT` protokollieren. Nachweis: Cucumber (`@req-6.1`).
2. Jede Änderung des Schalters SOLL eine frische Passkey-Anmeldung verlangen wie die Ausstellung eines
   Lese-Tokens (Spec 15, Requirement 2, Entscheid 22.12.2026); ohne Nachweis SOLL das Archiv mit HTTP 403
   `ZWEITER_FAKTOR_NOETIG` antworten und nichts ändern (E3). Nachweis: Cucumber (`@req-6.2`).
3. WENN der Schalter eingeschaltet ist, DANN SOLL das Archiv jede Anfrage an Web-App und API, die nicht
   über den Tailnet-Weg kommt, mit HTTP 403 nach Requirement 8 beantworten, spätestens nach der
   Wirkfrist aus design.md und ohne Deploy oder Neustart (E3). Nachweis: Cucumber (`@req-6.3`).
4. Die Webseiten-Schnittstelle `/public/` SOLL im Modus «nur Tailnet» erreichbar bleiben, solange die
   Ausnahme gesetzt ist; die Ausnahme ist Teil des Schalters und standardmässig gesetzt (OD-1,
   entschieden 24.12.2026). Nachweis: Cucumber (`@req-6.4`, beide Zustände).
5. WENN die Anfrage zum Einschalten selbst nicht über den Tailnet-Weg kommt, DANN SOLL das Archiv mit
   HTTP 409 `ZUGANG_NICHT_TAILNET` antworten und nichts ändern, damit sich der Inhaber nicht selbst
   aussperrt. Nachweis: Cucumber (`@req-6.5`).
6. Vor dem Einschalten SOLL die App eine ausdrückliche Bestätigung verlangen, die die Folgen nennt: alle
   Benutzer aller Mandanten ausserhalb des Tailnets verlieren den Zugang, Ausnahme der
   Webseiten-Schnittstelle ja oder nein; ohne Bestätigung SOLL nichts geändert werden. Nachweis:
   Browser-Szenario und Cucumber (`@req-6.6`).
7. Das Archiv SOLL jedes Umschalten mit Benutzer, Zeitpunkt, altem und neuem Zustand und Ausnahme im
   Zugriffsprotokoll festhalten und eine Alarm-Mail nach Spec 06, 6.7 auslösen (E3). Nachweis: Cucumber
   (`@req-6.7`).
   Nachweis: Dokument (Folgeänderung 52.2: Spec 06, Requirement 6.7, Spec 13, Requirement 3 und
   design.md, Spec 15, design.md sowie die Betriebs- und Notfalldokumente); Cucumber bleibt für die
   Funktionsumsetzung erforderlich.
8. Die Liveness `/q/health/live` und interne Betriebspfade SOLLEN vom Schalter nicht betroffen sein.
   Nachweis: Cucumber (`@req-6.8`).

### Requirement 7: Anmelde-Host im Modus «nur Tailnet»
**User Story:** Als Inhaber möchte ich wissen, was im Modus «nur Tailnet» mit der Anmeldung geschieht.

#### Acceptance Criteria
1. Im Modus «nur Tailnet» SOLL der Anmelde-Host der Länder-Sperre unterliegen, aber nicht dem Schalter;
   eine erfolgreiche Anmeldung ausserhalb des Tailnets SOLL keinen Zugriff auf Web-App oder API geben
   (OD-5, entschieden 24.12.2026). Nachweis: Cucumber (`@req-7.1`) und Dokument.
2. Das Archiv SOLL über eine Deploy-Variable auch den Anmelde-Host fest auf den Tailnet-Weg beschränken
   können; das Backend SOLL dafür die Schlüssel des Anmeldedienstes nicht über den öffentlichen
   Anmelde-Host beziehen müssen. Nachweis: Dokument (`docs/betrieb/deploy-environment.md`) und Infra-Test.

### Requirement 8: Antwort an gesperrte Clients
**User Story:** Als Inhaber möchte ich, dass ein gesperrter Client nichts über das Archiv, die Sperre
oder den Modus erfährt.

#### Acceptance Criteria
1. Gesperrte Anfragen SOLLEN HTTP 403 mit einem neutralen Text ohne Hinweis auf Land, Tailnet, Modus,
   Produkt oder Version erhalten (OD-3, entschieden 24.12.2026). Nachweis: Infra-Test und Cucumber (`@req-8.1`).
2. Die Antwort der Länder-Sperre und die Antwort des Schalters SOLLEN für den Client nicht
   unterscheidbar sein (Status, Medientyp, Text). Nachweis: Infra-Test und Cucumber (`@req-8.2`).
3. Die Antworten des Schalters SOLLEN keine Cookies setzen und `Cache-Control: no-store` tragen.
   Nachweis: Cucumber (`@req-8.3`).

### Requirement 9: Protokoll und Kennzahlen
**User Story:** Als Inhaber möchte ich sehen, wie viel gesperrt wird, ohne dass jede gesperrte Anfrage
Personendaten ablegt.

#### Acceptance Criteria
1. Das Archiv SOLL gesperrte Anfragen nur als Zähler ohne Adresse, Benutzer oder Pfad erfassen: an der
   Länder-Sperre über die bestehenden Kennzahlen von Traefik je Router und Status, am Schalter als
   `archiv_zugang_verweigert_total` mit Tag `grund`. Nachweis: Infra-Test und JUnit.
2. Gesperrte Anfragen SOLLEN keinen Eintrag im Zugriffsprotokoll erzeugen; Umschalten (6.7) und
   Notfallschalter (10.3) SOLLEN dort stehen. Nachweis: Cucumber (`@req-9.2`).
3. Die Aufbewahrung des Zugriffslogs von Traefik, das auch gesperrte Anfragen mit Adresse enthält,
   SOLL dokumentiert sein. Nachweis: Dokument (Infra-Anteil, Spec 13 B14; App-Seite
   `docs/betrieb/zugangsbeschraenkung.md`).

### Requirement 10: Notfallzugang
**User Story:** Als Fabian möchte ich auch dann ins Archiv kommen, wenn das Tailnet ausfällt und ich im
Ausland bin.

#### Acceptance Criteria
1. Das Archiv SOLL die Länder-Sperre für seine Router über eine Deploy-Variable abschalten können; die
   Compose-Policy SOLL das Weglassen von `geo-ch@file` nur mit dieser Variable zulassen, und der Deploy
   SOLL es als Warnung ausgeben und eine Alarm-Mail auslösen. Nachweis: Dokument
   (`docs/betrieb/deploy-environment.md`) und Infra-Test.
2. Das Archiv SOLL den Modus «nur Tailnet» über eine Deploy-Variable übersteuern können (Notaus), ohne
   Zugriff auf die Verwaltung. Nachweis: Cucumber (`@req-10.2`) und Dokument.
3. Jeder gesetzte Notfallschalter SOLL beim Start im Zugriffsprotokoll und als Alarm stehen. Nachweis:
   Cucumber (`@req-10.3`).
4. Die Notfallanleitung SOLL beschreiben, wie Fabian aus dem Ausland ohne Tailnet einen Deploy mit
   Notfallschalter auslöst und danach zurückstellt. Nachweis: Dokument
   (`docs/notfall/notfallunterlagen.md`, Ablauf in `docs/betrieb/zugangsbeschraenkung.md`).

### Requirement 11: Betrieb, Prüfungen und Ausnahmen
**User Story:** Als Betreiber möchte ich, dass Deploy, Überwachung und beauftragte Prüfungen weiter
funktionieren.

#### Acceptance Criteria
1. Die Prüfungen des Deploys SOLLEN mit der Sperre funktionieren, ohne dass ein Runner im Ausland
   Zugriff auf Web-App, API oder Anmeldung erhält (OD-4, entschieden 24.12.2026). Nachweis: Dokument und
   erfolgreicher Deploy [Fabian].
2. Die externe Erreichbarkeitsprüfung SOLL weiter einen Ausfall des Anwendungs-Hosts erkennen (OD-4,
   entschieden 24.12.2026). Nachweis: manuell [Fabian].
3. Zusatzbereiche SOLLEN nur über eine Deploy-Variable gesetzt, im Deploy-Log ohne Werte gezählt und
   nur als öffentliche Unicast-Bereiche begrenzter Grösse zugelassen werden. Nachweis: Dokument
   (`docs/betrieb/zugangsbeschraenkung.md`, «Zusatzbereiche und Geltungsbereich der Middleware») und Infra-Test.
4. Mail-Eingang und SFTP gehören nicht zum Umfang; ihre bestehenden Grenzen bleiben unverändert.
   Nachweis: Dokument.

### Requirement 12: Security Review
**User Story:** Als Fabian möchte ich die Sperre geprüft haben, bevor ich mich darauf verlasse.

#### Acceptance Criteria
1. Spec 13 SOLL einen Prüfbereich B17 «Zugangsbeschränkung» erhalten, der Durchsetzung, Quelladresse,
   Tailnet-Weg, Schalter, Länderliste, Notfallzugang und Rückwirkungen auf B4, B11 und B16 prüft.
   Nachweis: Dokument (Nachtrag Spec 13, Requirement 3).
2. Der Modus «nur Tailnet» SOLL erst als Schutzmassnahme gelten, wenn B17 ohne offenen Befund der Stufe
   `hoch` oder `kritisch` abgenommen ist. Nachweis: manuell [Fabian].
