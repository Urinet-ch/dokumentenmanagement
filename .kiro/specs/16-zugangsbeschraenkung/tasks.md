# Implementation Plan — 16 Zugangsbeschränkung: nur Schweiz, optional nur Tailnet
## Status und Arbeitsweise
Aufgaben vom 24.12.2026, Entwurf. E1 bis E3 sowie OD-1 bis OD-10 sind am 24.12.2026 entschieden
(Aufgabe 52.1). Die Umsetzung beginnt nach dem Merge dieser Spec. Der Start einer Aufgabe richtet sich nach
ihren «Abhängig von»-Angaben, nicht nach der Wellengrenze.

Pro Aufgabe ein eigener Branch `feature/16-<aufgabe>-<stichwort>` und PR nach `CLAUDE.md`. Jede
Aufgabe liefert für ihre Anforderungen Cucumber-Szenarien mit `@req-<x.y>` und `@spec-16` unter
`features/sicherheit/zugang/` (ausser bei Nachweis-Vermerk) und erfüllt die Definition of Done aus
`tech.md`. Alle Testdaten sind synthetisch; keine echten Adressen, Hostnamen oder Betriebswerte in
Tests, Logs, PR-Texten oder CI.

Rollen: **[Backend]**, **[Frontend]**, **[Infra]**, **[QA]**, **[Review]**, **[Fabian]** (Entscheide,
Workflow-Merges, Abnahme). **[Infra]** bezeichnet Arbeit im Infra-Repository und Planung; es erlaubt
keinen Agentenzugriff auf Server, Secrets oder VPS. Der gemeinsame Baustein `geo-ch@file` wird mit
der Smarthome-App (dort Spec 17) abgestimmt; Name und Mechanik ändern sich nur in Absprache.

## Welle 52 — Entscheide und Grundlagen
- [x] 52.1 Entscheide OD-1 bis OD-10 festhalten [Fabian]
  - Entschieden von Fabian am 24.12.2026, alle wie empfohlen; Fragen, Optionen und Entscheide in
    design.md «Entscheide OD-1 bis OD-10». Kriterien und Design im Spec-Entwurf vor dem Merge
    nachgeführt (noch nicht umgesetzt): Kriterien 1.1, 1.6, 2.5, 2.6, 3.3, 4.5, 5.2, 6.1, 6.4, 7.1,
    8.1, 11.1, 11.2.

- [x] 52.2 Folgeänderungen an bestehenden Dokumenten [Backend]
  - Gemäss design.md «Folgeänderungen»: Spec 01, Spec 06 (6.7), Spec 13 (Prüfbereich B17 in
    Requirement 3 und design.md), Spec 15, Betriebs- und Notfalldokumente.
  - Dokumentarisch erledigt; B17 bleibt bis zur dokumentierten Abnahme offen.
  - Nachweis: Spec 01, Requirement 16; Spec 06, Requirement 6.7; Spec 13, Requirement 3 und design.md;
    Spec 15, design.md; `docs/alarme.md`, `docs/betrieb/deploy-environment.md`,
    `docs/betrieb/ueberwachung-erreichbarkeit.md`, `docs/betrieb/zugangsweg-tailnet.md`,
    `docs/notfall/notfallunterlagen.md` und `docs/umsetzungsplan.md`.
  - _Anforderungen: 6.7, 10.4, 12.1_
  - _Abhängig von: 52.1_

- [x] 52.3 Feste Adresse von Traefik als Vertrauensanker [Backend] [Infra]
  - SR-B16-03 mit #1713 und Infra #69 am 24.12.2026 gemergt und ausgerollt.
  - Offen bei Fabian: Deploy-Variable und Workflow-Anpassung.
  - Nachweis: PR #1713, Urinet-ch/infomaniak-vps#69 und Tailnet-Prüfung
    `tools/lese_token_probe.py`.
  - _Anforderungen: 4.3_
  - _Abhängig von: –_

## Welle 53 — Gemeinsamer Baustein und Nutzung durch das Archiv
- [ ] 53.1 Länderliste im Infra-Repository [Infra]
  - Erzeuger (nur Standardbibliothek) mit Plausibilisierung nach design.md «Länderliste»,
    `unittest` je Prüfung mit synthetischen CSV-Dateien; geplanter Workflow monatlich und auf Abruf,
    PR mit Zusammenfassung; Lizenz und Namensnennung im README.
  - Workflow-Dateien mergt nur Fabian.
  - _Anforderungen: 2.1, 2.2, 2.3, 2.5, 2.6, 3.2_
  - _Abhängig von: 52.1 (OD-2, OD-9, OD-10)_

- [ ] 53.2 File-Provider und Middleware `geo-ch` [Infra]
  - Traefik: File-Provider mit festem Verzeichnis; `geo-ch` (ipAllowList ohne `ipStrategy`) aus
    Länderliste, Tailnet-Bereichen und Zusatzbereichen der VPS; atomarer Austausch mit Prüfung;
    tägliche Altersprüfung mit Warnung.
  - Traefik-Probe in Docker mit simulierten Quellen: zugelassen/gesperrt, gefälschte Header,
    `X-Real-Ip` ersetzt, fehlende und kaputte Datei (fail-closed), ACME-Pfad erreichbar.
  - _Anforderungen: 1.1, 1.4, 2.3, 3.1–3.3, 4.1, 4.4_
  - _Abhängig von: 53.1_

- [ ] 53.3 Compose-Policy für `geo-ch@file` [Infra]
  - `bin/compose-policy.py`: Verweis `geo-ch@file` für alle Apps erlaubt; Definition `geo-ch` durch
    Apps, andere `@file`-Verweise und abweichende Namen abgelehnt; für Archiv-Router Pflicht an erster
    Stelle, ausser Liveness (OD-4) und Notfallvariable; Zusatzbereiche nur öffentlich, begrenzt.
  - Tests in `tests/compose-policy-test.sh` je Fall; gemeinsam mit der Smarthome-App (Router
    `smarthome-remote`) abgenommen.
  - _Anforderungen: 1.5, 1.6, 2.4, 10.1, 11.3_
  - _Abhängig von: 53.2_

- [ ] 53.4 Quelladresse und Tailnet-Weg auf der VPS [Infra]
  - Nachweis, dass Traefik auf 443 die echte Quelle sieht (IPv4; IPv6 erst nach OD-8); Paketfilter
    gegen Tailnet-Quellen ausserhalb der Tailnet-Schnittstelle; Tailscale-ACL; Browser-Zugang über
    gleiche Hostnamen nach OD-6 (Split-DNS); keine Tailscale-Posture.
  - Messen, wie das Backend Discovery und Schlüssel des Realms bezieht und welche Quelle Traefik bei
    Prüfungen von der VPS selbst sieht.
  - _Anforderungen: 4.2, 5.1, 5.2, 5.4, 7.2_
  - _Abhängig von: 52.1 (OD-6, OD-8), 52.3_
  - Entscheid Fabian 24.12.2026: Variante 1; Browserzugang direkt über Traefik, Lese-Token-Serve
    auf separatem konfiguriertem HTTPS-Port. Die lokale `url`-Angabe für beide Lese-Token-Werkzeuge
    muss diesen Port enthalten; Laufzeitwerte bleiben ausserhalb des Repositories.

- [x] 53.5 Archiv-Labels mit `geo-ch@file` [Backend] — Router fertig, Notfall-Meldung offen (53.7/54.2)
  - `deploy/infomaniak/compose.yml`: alle öffentlichen Router (Web-App, API, `/public/`,
    Anmelde-Host) mit `geo-ch@file` an erster Stelle; Liveness nach OD-4; Notfallvariable
    `ARCHIV_LANDSPERRE`; harte Variante `ARCHIV_ANMELDUNG_NUR_TAILNET` (OD-5).
  - `ZugangComposeTest`; `oeffentliche-routen.json` nachführen, falls nötig.
  - Deploy-Vorbedingung: nicht vor Urinet-ch/infomaniak-vps#73 und #77 + einrichten.sh deployen.
  - _Anforderungen: 1.1–1.3, 1.6, 7.2, 10.1_
  - _Abhängig von: 53.3_

- [ ] 53.6 Last der Länderliste [QA] [Infra]
  - Prüfaufwand je Anfrage in Traefik mit voller Liste messen (Startseite, Suche, Download); Ergebnis
    in die Leistungsbasis.
  - _Anforderungen: 1.1_
  - _Abhängig von: 53.2_

- [ ] 53.7 Deploy-Prüfungen und Überwachung [Infra] [Fabian]
  - Prüfungen des Runners nach OD-4 anpassen (Liveness bleibt, übrige Prüfungen über das
    Deploy-Kommando auf der VPS); externe Überwachung prüfen. Workflow-Änderung, Variablenübergabe,
    Warnung und Alarm bleiben bei Fabian; der konkrete Änderungsvorschlag steht im PR-Text.
  - Repo-Teil vorbereitet (Workflow, Review und Merge Fabian): Schritt «Zugangsvarianten» mit Prüfung und
    Warnung, Overrides und `.env` im Bundle, öffentliche Prüfung mit 403 als Hinweis;
    `tools/tests/test_deploy_zugangsvarianten.py`. Offen: Alarm-Mail `ZUGANG_NOTFALL` (54.2), Prüfung
    der übrigen Pfade auf der VPS (Infra), Policy-Form der Anmeldevariante (Infra), externe Überwachung.
  - _Anforderungen: 11.1, 11.2_
  - _Abhängig von: 53.5_

- [ ] 53.8 Prüfschritt AAAA für Hosts mit `geo-ch@file` [Infra]
  - Prüfschritt (bestehendes Prüfskript des Tailnet-Zugangs, eigenes geo-Prüfskript oder
    Compose-Policy) liest die Hosts aller Router mit `geo-ch@file` aus den Labels und warnt bei einem
    AAAA-Eintrag, solange die aktive Liste keine IPv6-Bereiche enthält; Test mit synthetischen
    DNS-Antworten. README: vor jedem AAAA-Eintrag IPv6-Liste mitliefern und 53.4 für IPv6 nachweisen.
  - Keine Adressen oder Hostnamen im Repository.
  - _Anforderungen: 4.5, 4.6_
  - _Abhängig von: 53.2, 53.3_

## Welle 54 — Schalter «nur Tailnet», Prüfung und Abnahme
- [x] 54.1 Schalter: Datenmodell, API und Filter [Backend]
  - Changeset `public.zugang_einstellung` und Verlauf; `GET`/`PUT /api/v1/verwaltung/zugang` mit
    Recht nach OD-7, Step-up, Bestätigung, `If-Match`, 409 `ZUGANG_NICHT_TAILNET`.
  - `ZugangRouteFilter` (Vert.x) vor JAX-RS und statischen Dateien; Tailnet-Erkennung nur vom Peer mit
    fester Traefik-Adresse; Ausnahmen Liveness und ausdrücklich definierte Betriebspfade
    (gemäss Betriebspfadliste in design.md) sowie `/public/` nach OD-1; auch direkte Verbindungen
    aus anderen Containern unterliegen dem Schalter;
    Wirkfrist
    5 Sekunden; bis zum ersten erfolgreichen Lesen fail-closed, danach letzten gültigen Zustand bei
    vorübergehendem Lesefehler behalten; neutrale Antwort wie Traefik.
  - Im Modus «nur Tailnet» Dateien als Stream statt vorsignierter Adresse (OD-8).
  - _Anforderungen: 4.3, 5.1, 5.3, 6.1–6.5, 6.8, 7.1, 8.1–8.3_
  - _Abhängig von: 52.1, 52.3_
  - Entscheid Fabian 25.12.2026 (K1721C): Proxy-Netze sind im Profil `prod` Pflicht; die isolierten
    Compose-Stacks setzen Loopback-Netze explizit.
  - Entscheid Fabian 26.12.2026: Die Ausnahme für Verbindungen ausserhalb der Traefik-Adresse entfällt,
    weil Container im gemeinsamen Netz sonst die Tailnet-Sperre umgehen könnten.

- [x] 54.2 Protokoll, Alarm, Kennzahlen und Notaus [Backend]
  - Aktion `ZUGANG_GEAENDERT`, Alarm-Mails `ZUGANG_GEAENDERT` und `ZUGANG_NOTFALL` (Spec 06, 6.7);
    `archiv_zugang_verweigert_total`, `archiv_zugang_zustand`; Deploy-Variable
    `ARCHIV_NUR_TAILNET_NOTAUS` mit Protokoll bei jedem API-Start und einer Alarm-Mail je Notfallschalter bis zur
    Rückstellung.
  - Entscheid Fabian 25.12.2026: `ARCHIV_LANDSPERRE` an die API weitergeben und beim Start
    protokollieren und alarmieren, wenn die Länder-Sperre ausgeschaltet ist; ungültige Werte ablehnen.
    Wiederholungen werden über den bestehenden Alarmweg gedrosselt.
  - _Anforderungen: 6.7, 9.1, 9.2, 10.1, 10.2, 10.3_
  - _Abhängig von: 54.1_

- [x] 54.3 Verwaltung «Zugang» und Namensnennung [Frontend]
  - Bereich «Zugang» mit Zustand, Schalter, Ausnahme Webseiten, Bestätigungsdialog mit Folgen,
    Step-up und Wiederöffnen nach der Anmeldung; Namensnennung der Länderliste nach OD-9.
  - Browser-Szenario.
  - _Anforderungen: 2.5, 6.2, 6.6_
  - _Abhängig von: 54.1_

- [x] 54.4 Betriebs- und Notfalldokumente [Backend] [Infra]
  - Notfallanleitung (Deploy aus dem Ausland ohne Tailnet, Rückstellung), Deploy-Variablen,
    Zusatzbereiche, Aufbewahrung des Traefik-Zugriffslogs, Alarme.
  - Umgesetzt in `docs/betrieb/zugangsbeschraenkung.md` («Notfallanleitung», «Alarme»,
    «Zusatzbereiche und Geltungsbereich der Middleware», «Protokolle und Aufbewahrung») mit Verweisen aus
    `docs/betrieb/deploy-environment.md` und `docs/notfall/notfallunterlagen.md`. Offen markiert:
    Aufbewahrungsdauer des Traefik-Zugriffslogs (Infra), Übergabe von `ARCHIV_NUR_TAILNET_NOTAUS` im
    Deploy-Workflow (53.7, Fabian).
  - _Anforderungen: 9.3, 10.4, 11.3, 11.4_
  - _Abhängig von: 53.5, 54.2_

- [x] 54.5 Angriffs-Tests [QA]
  - Missbrauchsfälle nach design.md «Prüfbereich B17»: gefälschte Header und Tailnet-Quellen,
    Container im gemeinsamen Netz als Peer, Pfade an der Sperre vorbei, Schalter ohne Step-up oder
    Recht, Selbstaussperrung, Wirkfrist, unterscheidbare Antworten. Direkte Verbindungen aus anderen
    Containern unterliegen ebenfalls dem Schalter; die Restore-Probe setzt den Zustand nur im
    Wegwerf-Stack nach dem Restore zurück.
  - JUnit- und Cucumber-Nachweise nutzen synthetische Testquellen; die simulierten Peer- und Pfadtests
    belegen keine Live-Netztrennung oder Traefik-Antwort.
  - Entscheid Fabian 26.12.2026: Die Ausnahme für Verbindungen ausserhalb der Traefik-Adresse entfällt,
    weil Container im gemeinsamen Netz sonst die Tailnet-Sperre umgehen könnten.
  - _Anforderungen: 4.1, 4.3, 5.3, 6.1–6.5, 8.1, 8.2_
  - _Abhängig von: 53.2, 53.5, 54.1_

- [ ] 54.6 Security Review B17 [Review]
  - Prüfbereich B17 nach Spec 13 mit Bericht und Befunden; B4, B11 und B16 auf Rückwirkungen prüfen.
  - _Anforderungen: 12.1_
  - _Abhängig von: 52.2, 53.4, 53.8, 54.5_

- [ ] 54.7 Abnahme [Fabian]
  - Probe von aussen (Ausland ohne Tailnet gesperrt, Schweiz offen, Ausland mit Tailnet offen),
    Website-Probe beider Mandanten, Schalter ein und aus über das Tailnet mit Alarm-Mail, Notaus
    trocken geübt, Zertifikatserneuerung beobachtet; B17 ohne offenen Befund `hoch` oder `kritisch`.
  - Live-Probe nach Deploy unter 54.7 [Fabian]: echte Quellpfade einschliesslich eines Peers aus dem
    gemeinsamen Netz, clientseitige Header-Manipulation sowie Vergleich der neutralen Antworten von
    Länder-Sperre und Backend prüfen; kein Live-Nachweis wird durch die automatisierten Tests
    vorweggenommen.
  - _Anforderungen: 1.3, 4.2, 5.2, 11.1, 11.2, 12.2_
  - _Abhängig von: 53.7, 54.3, 54.4, 54.6_

- [x] 54.8 Review R: Kann-Punkte K1–K5 [Backend]
  - Den Altzustand aus der gesperrten Zeile übernehmen, No-op ohne Protokoll/Alarm lassen und
    Zustandsveröffentlichung sowie Notfall-Mail an den erfolgreichen Commit binden.
  - Notfall-Protokollierung ohne aktiven Betreiber-Mandanten auslassen und den Start dennoch fortsetzen.
  - Die `zugang:`-Sonderbehandlung benennen und den API-Start mit offenem `ZUGANG_GEAENDERT` testen.
  - Nachweis: `ZugangEinstellungVerwaltungTest`, `ZugangZustandStartTest`,
    `JdbcVerwaltungsalarmZustellungTest`.
  - _Anforderungen: 6.7, 9.2, 10.3_
  - _Abhängig von: 54.2_
