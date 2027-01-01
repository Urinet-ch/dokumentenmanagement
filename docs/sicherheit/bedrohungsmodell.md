# Bedrohungsmodell UriNet Archiv

Spec 13, Requirement 1.1, 1.3 und 1.4; Aufgabe 42.2. Erstellt 07.12.2026 von Claude Code [Review], Quellstand
`origin/main` `915d0151`. Ausgangspunkt sind die Tabellen in `.kiro/specs/13-security-review/design.md`,
«Bedrohungsmodell»; die Prüfbereiche B1 bis B15 und ihre Leitfragen stehen dort unter «Prüfbereiche».

Das Dokument beschreibt, wogegen das Review prüft. Es ist **kein Befund**: «Vorhandene Massnahmen» nennt, was Code,
Konfiguration und Steering vorsehen, ungeprüft. Ob eine Massnahme wirkt, beantwortet der Bericht nach
Requirement 8.1 (`review-2026-12.md` in diesem Ordner, Aufgabe 42.4) je Prüfbereich. Das Repo ist öffentlich lesbar; darum stehen hier keine Hostnamen,
Adressen, Ports, Bucketnamen, Schlüssel oder Kapazitäten (Requirement 6.2).

## Randbedingung: öffentliches Repository
Das Repo `Urinet-ch/dokumentenmanagement` ist öffentlich (seit 11.11.2026 laut Kommentar in `ci.yml`). Daraus folgt:
- Code, Specs, Tests, Workflows und dieses Dokument sind jedem Angreifer bekannt; keine Massnahme darf auf Unkenntnis
  beruhen.
- Jeder mit GitHub-Konto kann Issues, Kommentare und PRs aus einem Fork einbringen; das ist ein Eingang für präparierten
  Text an die Agenten (G14, MF-38).
- Betriebswerte stehen nicht im Repo (Requirement 6.2), Werte echter Belege und Angaben zum Prüfteil ebenfalls nicht
  (Requirement 7.8).
- Befunde stehen im Klartext nur in der privaten Befundliste (Repo `Urinet-ch/ai-entwicklung`,
  `sicherheit/urinet-archiv/review-2026-12-befunde.md`); Bericht, Aufgaben, PRs und Commits nennen je Befund nur die
  Kurzform, Tests zu einem Befund kommen erst mit der Behebung ins Repo (Entscheid Fabian 07.12.2026, E8; Requirement
  7.1, 7.3; design.md «Weg eines Befunds»).

## 1 Umfang (Requirement 1.3)
| Teil | Ort im Repo | Grenzen | Bereiche |
| --- | --- | --- | --- |
| Backend, Laufart API | `backend/` (REST unter `/api/v1` und `/public/v1`, PWA über Quinoa) | G1, G3, G4, G9, G10 | B1 bis B5, B7, B8, B14 |
| Backend, Laufart Worker | `backend/` (`verarbeitung/`, `ki/`, `wissen/`, `stapel/`, Takte unter `adapter/in/job/`) | G5 bis G10 | B1, B5 bis B8 |
| Frontend (PWA, Service Worker, Offline-Warteschlange) | `frontend/` | G1, G8, G11 | B2, B9 |
| Dienst `sftp` (Scan-Eingang) | `deploy/infomaniak/sftp/` | G5, G12 | B6, B11 |
| WordPress-Plugin | `wordpress/urinet-archiv-plugin/` | G3 | B10 |
| Lokale Werkzeuge (Generator-Client, Drive-Import, Mac-Eingang, Wissenspaket, Golden-Synth) | `tools/` | G4 | B4, B6, B15 |
| Keycloak-Realm | `deploy/keycloak/realm-export.json` | G2, G10 | B2 |
| Compose und Dockerfiles | `deploy/infomaniak/`, `deploy/probe/`, `backend/src/main/docker/` | G12, G13 | B11, B13 |
| Liquibase, Rechte und Trigger | `backend/src/main/resources/db/` | G9 | B1, B8 |
| Workflows, Skripte, Dependabot, Hooks | `.github/`, `.githooks/` | G13, G14 | B12 |
| Arbeitsweise der Agenten und Merge-Rechte | `CLAUDE.md`, `AGENTS.md` | G14 | B12 |
| Sicherung, Restore-Probe, Notfallunterlagen | `deploy/backup/`, `deploy/probe/`, `sicherung/`, `docs/wiederherstellung.md`, `docs/notfall/` | G13 | B13 |
| Betrieb auf der VPS und im Infra-Repo | nicht im Repo; Prüfliste Betrieb (Requirement 6) | G12, G13 | B11, B13 |

Nicht betrachtet (requirements.md, Einleitung): Infomaniak, Hostpoint und die Zeitstempeldienste als böswillige
Betreiber; physischer Zugriff auf die VPS; AbaNinja und 21.CRM (im Code nur Platzhalter); Funktionen, die nicht auf
`main` liegen (Spec 08 Löschung, Spec 10 Bereitstellung), sie kommen nach Abschnitt 8 dazu.

## 2 Schutzgüter
Aus design.md übernommen, ergänzt um das letzte Schutzgut.

| Schutzgut | Schutzziel | Schlimmster Fall |
| --- | --- | --- |
| Dokumente und Metadaten, besonders `PERSONAL` und `INTERN` | Vertraulichkeit | Mitarbeiter, fremder Mandant oder Internet liest Lohn- oder Geschäftsdaten |
| Archivierte Dateien, Manifeste, Zeitstempel | Integrität, Beweiswert nach GeBüV | Beleg verändert oder gelöscht, ohne dass der Prüflauf es merkt |
| Protokolle (`zugriff_protokoll`, `dokument_version`, `benutzer_verzeichnis`) | Vollständigkeit, nur Anhängen | Zugriff oder Änderung ohne Spur |
| Mandantentrennung `urinet` / `vhf-gsk` | Vertraulichkeit, Integrität | Daten oder Aufträge laufen im falschen Schema |
| Schlüssel und Zugänge (Datenschlüssel, Manifest-Schlüssel, S3, Keycloak-Dienstkonto, API-Tokens, Webseiten-Schlüssel, KI-Token, SMTP, Postfach, Deploy-SSH) | Vertraulichkeit | Schlüssel in Log, Image, Repo oder Umgebungsvariable |
| Sicherung und Zweitkopie | Vertraulichkeit, Wiederherstellbarkeit | Klartext beim Runner, Sicherung löschbar |
| Betrieb auf der geteilten VPS | Verfügbarkeit, Abschottung | Nachbar-App erreicht Datenbank oder Volumes; Archiv legt andere Apps lahm |
| Repo, Merge-Recht und Deploy-Weg (ergänzt) | Integrität | Fremder Code gelangt über Agent, Abhängigkeit oder Workflow auf `main` und per Deploy auf die VPS |

## 3 Angreifer
1. **A1** Anonym aus dem Internet: API, PWA, Keycloak, Health-Pfad, TCP-Eingang des Scan-Eingangs; indirekt der
   öffentliche Chat über die Webseite.
2. **A2** Angemeldeter Benutzer mit wenig Rechten (`mitarbeiter`, `treuhaender`), der mehr lesen oder ändern will.
3. **A3** Benutzer oder Schlüssel eines anderen Mandanten.
4. **A4** Besitzer eines gestohlenen API-Tokens oder Webseiten-Schlüssels; übernommene WordPress-Seite.
5. **A5** Absender eines präparierten Dokuments (PDF, Bild, E-Mail, CSV, ZIP, QR-Code): Angriff auf Parser und
   OCR-Werkzeuge oder per Text auf das Sprachmodell.
6. **A6** Übernommene Nachbar-App auf derselben VPS.
7. **A7** Lieferkette: bösartige Abhängigkeit, Action oder Basis-Image; übernommenes GitHub-Konto; ein Agent, der
   präparierten Text aus Repo, PR oder Issue als Auftrag ausführt.
8. **A8** Finder eines verlorenen Handys mit installierter PWA.

Annahme für alle Angreifer: Sie kennen das öffentliche Repository (Abschnitt «Randbedingung»).

## 4 Datenflüsse
```mermaid
flowchart LR
  subgraph aussen["Internet und Geräte"]
    browser["Browser / PWA<br/>(Handy, Rechner)"]
    web["Webseite<br/>(WordPress-Server)"]
    client["Lokale Clients<br/>Generator, Drive-Import, Mac-Eingang"]
    scanner["Scanner am Heimanschluss"]
    absender["Mail-Absender"]
  end
  subgraph vps["VPS (geteilt mit anderen Apps)"]
    traefik["Traefik"]
    monitoring["VPS-Monitoring"]
    subgraph archiv["Projekt Archiv"]
      api["archiv-api<br/>API und Worker"]
      kc["archiv-keycloak"]
      sftp["sftp"]
      db[("PostgreSQL<br/>Schema je Mandant")]
      eingang[/"Volume archiv_eingang"/]
      werkzeuge["OCRmyPDF, Tesseract, img2pdf,<br/>libheif, Tika, PDFBox, ZXing"]
    end
    nachbar["Andere Apps"]
  end
  subgraph dienste["Externe Dienste"]
    s3[("Object Storage<br/>Object Lock")]
    tsa["Zeitstempeldienste"]
    ki["Infomaniak AI"]
    postfach["Postfach (IMAP)"]
    smtp["SMTP-Versand"]
    google["Google-Anmeldung"]
  end
  subgraph gh["GitHub"]
    repo["Repo und PRs"]
    actions["Actions"]
    agenten["Agenten, Entwickler,<br/>Dependabot, Forks"]
  end
  zweit[("Zweitkopie<br/>restic, nur anhängen")]

  browser -- "G1 REST, PWA" --> traefik --> api
  browser -- "G2 Anmeldung" --> traefik --> kc
  kc -. "G2 Broker" .- google
  web -- "G3 /public/v1, Schlüssel, Stufe" --> traefik
  client -- "G4 API-Token" --> traefik
  client -- "G17 Tailnet, Scope klassifizieren" --> traefik
  scanner -- "G5 SFTP über TCP-Eingang" --> traefik --> sftp --> eingang --> api
  absender --> postfach -- "G6 IMAP" --> api
  api -- "G7 Dateien, isolierter Werkzeugaufruf" --> werkzeuge
  api -- "G8 Dokumenttext" --> ki
  api -- "G9 Mandantenkontext" --> db
  api -- "G10" --> s3
  api -- "G10 Hash" --> tsa
  api -- "G10 Admin-API" --> kc
  api -- "G10" --> smtp
  browser -. "G11 Gerätespeicher" .- browser
  nachbar -. "G12" .- traefik
  agenten -- "G14 Commits, Merges" --> repo --> actions
  actions -- "G13 Deploy, Sicherung, Probe" --> api
  actions -- "G13 Chiffrat" --> zweit
  api -- "G15 Logs, Alarme" --> actions
  monitoring -- "G15 Abruf /q/metrics" --> api
```

| Nr. | Datenfluss | Daten | Grenzen |
| --- | --- | --- | --- |
| D1 | Browser → `archiv-api`: PWA laden, REST `/api/v1` mit Bearer-Token, darunter aktive Steuerjahresfreigaben (`GET /api/v1/steuer/jahresfreigaben`) | Dokumente, Metadaten, Uploads, Suche, Chat; Treuhänder-ID, Steuerjahr und Freigabezeitpunkt | G1 |
| D2 | Browser → `archiv-keycloak`: Anmeldung mit PKCE, TOTP, Passkey oder Google-Anmeldung; Einladung | Zugangsdaten, Token mit Claim `mandant` und Rollen | G2 |
| D3 | Handy → Offline-Warteschlange (IndexedDB) → Upload | Belegfotos, Metadaten | G11, G1 |
| D4 | Webseite → `/public/v1`: Lesen, Suche, Datei, Änderungs-Feed, öffentlicher Chat und Wissens-Chat mit Lese-Schlüssel und gemeldeter Stufe (`X-Archiv-Zugriff`) | veröffentlichte Dokumente, Fragen und Antworten | G3, G8 |
| D5 | Webseite → `/public/v1/erfassung`: Upload, Ändern, Bestätigen, Veröffentlichen mit Erfassungs-Schlüssel und gemeldetem Bearbeiter | Dateien, Metadaten | G3, G7 |
| D6 | Generator-Client (Scope `generator`) und Drive-Import (Scope `import`) → `/api/v1` | Dateien, Prüfsummen-Abfragen, Quellläufe | G4, G7 |
| D7 | Scanner → TCP-Eingang → `sftp` → Volume `archiv_eingang` → Takt `ScanEingangTakt` → Stapel, QR-Trennblätter | Scans, QR-Inhalte | G5, G7 |
| D8 | Postfach → `MailTakt` (IMAP; E-Mail-Eingang, Gmail-Import über Labels) | Mails, Anhänge, Absender; Bestätigung für den E-Mail-Eingang | G6, G7 |
| D9 | Worker → Werkzeuge per `ProcessBuilder` (`Werkzeugstarter`), Tika, PDFBox, ZXing; Import von Wissenspaket, Konfigurationsdatei, CSV | fremde Bytes | G7 |
| D10 | API/Worker → Infomaniak AI: Metadaten-Vorschlag, Chat mit Werkzeugen, Wissens-Ingest, Embeddings, Reranker, Steuer-Nachlauf | OCR-Text, Fragen, Auszüge | G8, G10 |
| D11 | API/Worker → PostgreSQL: Schema je Mandant, `public.auftrag`, Protokolle, verschlüsselte Zugänge | alle Metadaten, Embeddings, Protokolle | G9 |
| D12 | API/Worker → Object Storage: Original, Arbeitsfassung, PDF/A, Manifeste, Exporte | Dateien | G10 |
| D13 | API → Zeitstempeldienste | nur Hash des Manifests | G10 |
| D14 | API → Keycloak-Admin-API mit Dienstkonto `archiv-verwaltung` | Benutzer, Rollen, Einladungen | G10, G2 |
| D15 | API → SMTP: Benachrichtigungen, Alarme, Mitteilungen an Benutzer, Steuermappe | Empfänger, Ereignisse | G10, G15 |
| D16 | Actions → VPS: Deploy-Bundle (Image, Compose, Secret-Dateien) per SSH, Health-Prüfung | Image, Secrets | G13 |
| D17 | VPS → Actions → Zweitkopie: asymmetrisch verschlüsselte Sicherung; Rückweg für die Restore-Probe als Chiffrat | Chiffrat | G13 |
| D18 | Agenten, Entwickler, Dependabot, Fork-PRs → Repo → CI → `main` | Code, Workflows, Texte | G14 |
| D19 | Archiv und CI → Logs, CI-Ausgaben, Issues (`ci-fehler.yml`), Alarm-Mails | IDs, Ereignisse | G15 |
| D20 | Kurzlebiger Migrationsdienst → PostgreSQL | Datenbankänderungen mit Eigentümerrolle; Prüfung mit Laufzeitrolle | G16 |
| D21 | Mac-Eingang (Scope `klassifizieren`) → Tailnet → `/api/v1/klassifizierung/` | Volltext, Werte des Swiss QR Code und beim Bildweg Seitenbilder; niemals das Original | G17 |
| D22 | VPS-Monitoring → `archiv-api` (`/q/metrics`) | mandantenbezogene Zähler, Anteile, Korrekturquoten, Wartezeit, Dauer und Token-Schätzung; keine Dokumentdaten | G15 |

## 5 Vertrauensgrenzen
Die Grenzen G1 bis G10 und G13, G14 entsprechen den Zeilen der Tabelle in design.md; G11, G12 und G15 sind aus
Datenflüssen und Angreifern ergänzt, G4 und G6 aus der Zeile «Heimanschluss → `sftp`» herausgelöst, weil sie andere
Zugänge haben.

| Grenze | Was sie überquert | Bereiche |
| --- | --- | --- |
| G1 Internet → Traefik → `archiv-api` | REST, PWA, `X-Real-Ip`, Uploads | B2, B3, B4, B5, B9, B11 |
| G2 Internet → `archiv-keycloak` | Anmeldung, Token, Einladung, Google-Anmeldung | B1, B2 |
| G3 Webseite → `/public/v1` | Webseiten-Schlüssel, gemeldete Stufe, Client-Hash, Bearbeiter | B4, B7, B10 |
| G4 Lokale Clients → `/api/v1` (ergänzt) | API-Token, Dateien, Prüfsummen | B4, B6, B15 |
| G5 Heimanschluss → `sftp` → Volume `archiv_eingang` | Scans, QR-Codes | B5, B6, B11 |
| G6 Postfach → Worker (ergänzt) | Mails und Anhänge beliebiger Absender | B5, B6 |
| G7 Datei → Werkzeuge im Worker | fremde Bytes | B5 |
| G8 Dokumenttext → Sprachmodell → Werkzeuge, Vorschläge, Wissensseiten, Darstellung | fremder Text | B7, B9 |
| G9 API/Worker → PostgreSQL | Mandantenkontext, eingeschränkte Laufzeitrolle | B1, B8 |
| G10 API/Worker → Object Storage, Zeitstempel, Infomaniak AI, Keycloak-Admin-API, SMTP | Schlüssel, Inhalte, Hashes | B2, B7, B8, B14 |
| G11 Browser und Gerät (ergänzt) | Token im Arbeitsspeicher, `sessionStorage`, IndexedDB, Service-Worker-Cache | B9 |
| G12 Archiv ↔ Nachbarn auf der VPS (ergänzt) | Netze `web-archiv` und `intern`, Docker-Host, Volumes | B6, B11 |
| G13 GitHub Actions → VPS | Bundle, Secrets, Chiffrat | B12, B13 |
| G14 Agenten, Entwickler, Dependabot, öffentliche Beiträge → Repo | Code, Merges, Texte | B12 |
| G15 Archiv und CI → Logs, internes Monitoring, Issues, Alarme (ergänzt) | IDs, aggregierte Kennzahlen und neutrale Statusangaben | B14, B18 |
| G16 Kurzlebiger Migrationsdienst → PostgreSQL | Eigentümerzugang nur während Migration, Mandantenanlage und Mandantenabbau | B8, B11 |
| G17 Mac-Eingang → Tailnet → `archiv-api` | mandantengebundenes Token `klassifizieren`, Eingaben und lokaler Rohvorschlag | B1, B4, B6, B7, B15 |

## 6 STRIDE je Vertrauensgrenze
S Spoofing, T Tampering, R Repudiation, I Information Disclosure, D Denial of Service, E Elevation of Privilege.
Verweise «MF-nn» zeigen auf Abschnitt 7.

### G1 Internet → Traefik → `archiv-api`
- **S** Fremdes oder abgelaufenes Token, Token einer anderen Audience; gefälschtes `X-Real-Ip` (MF-11).
- **T** Änderung ohne `If-Match` überschreibt fremde Änderung (MF-09); präparierter Upload (MF-17).
- **R** Lesen oder Ändern ohne Eintrag im Zugriffsprotokoll (MF-32).
- **I** Fremde IDs unterscheidbar von unbekannten (MF-02); Vertraulichkeit auf Nebenwegen (MF-08); ausgelieferte Datei
  als Seite ausgeführt (MF-21); Problem Details mit internen Angaben (MF-43).
- **D** Grosse Uploads, teure Suche, Prüf- und Verarbeitungsressourcen (MF-12).
- **E** Endpunkt ohne oder mit zu schwacher Rechteprüfung (MF-09).
- Vorhanden: Rechte-Markierung je Endpunkt (`EndpunktWaechterTest`), Drosselung in den Traefik-Labels,
  `X-Real-Ip` nur von vertrauten Netzen (`application.properties`), Upload-Grenzen (`archiv.upload.*`), CSP und
  Sicherheits-Header (`SicherheitsHeaderTest`), `ZugriffProtokollInterceptor`.
- Protokollauskunft `POST /api/v1/protokoll/auskunft`: nur `inhaber` mit A13, genau eine Kennung im
  tokenbestimmten Schema, protokolliert und mit `Cache-Control: no-store`; Rollen-, Mandanten- und Hashschutz sind
  in `protokoll/protokoll-einsicht.feature` geprüft.
- `GET /api/v1/steuer/jahresfreigaben`: der Mandant stammt aus dem verifizierten Token-Claim; A37 und die Rolle
  `inhaber` sind erforderlich. Die Antwort enthält nur aktive Freigaben des eigenen Mandanten. Diese Prüfung ist in
  `SteuerJahresfreigabeResource#aktiveFreigaben` sowie `steuerunterlagen/jahresfreigabe-rest.feature` festgehalten.

### G2 Internet → `archiv-keycloak`
- **S** Durchprobieren von Passwort oder TOTP, weitergeleitete Einladung, Redirect-URI-Missbrauch (MF-06).
- **T** Benutzer ändert eigene Attribute, besonders `mandant` (MF-05).
- **R** Anmeldungen und Änderungen am Realm ohne Ereignis.
- **I** Benutzer-Aufzählung über Anmeldung, Einladung oder Passwort-Reset (MF-06).
- **D** Sperre durch Durchprobieren trifft den echten Benutzer (MF-06).
- **E** Admin-Konsole oder Admin-API von aussen; Google-Anmeldung legt Konto mit Rolle oder Mandant an (MF-05, MF-07).
- Vorhanden: PKCE für den öffentlichen Client `archiv-pwa`, Brute-Force-Schutz im Realm, Attribut `mandant` im
  User Profile nur durch `admin` änderbar, Drosselung vor Keycloak, Admin-Konsole laut tech.md nicht öffentlich.

### G3 Webseite → `/public/v1`
- **S** Gestohlener Lese- oder Erfassungs-Schlüssel; übernommene WordPress-Seite (MF-14, MF-16).
- **T** Erfassung mit frei gemeldetem Bearbeiter, Veröffentlichen ohne Prüfung (MF-15).
- **R** Bearbeiter stammt nur aus der Meldung der Webseite (MF-15).
- **I** Gemeldete Stufe `vorstand` für anonyme Besucher; Chat liefert höhere Stufen; fremdes Gespräch fortsetzen
  (MF-14, MF-28).
- **D** Monatsbudget des öffentlichen Chats aufbrauchen; Suche und Upload als Last (MF-28).
- **E** Erfassungs-Schlüssel erreicht interne Funktionen (MF-15).
- Vorhanden: `@WebseitenZugang`, `LeseZugriffFilter` (Kappung der Stufe), `WebseitenGrenzenFilter`, `WebseitenSperre`,
  fester Filter in `WebseitenLesenResource`, Monatsbudget `archiv.webseite.chat.monatsbudget-tokens`, Prüfung nach
  OWASP API Top 10 (`docs/abnahme/owasp-api-top10.md`, Stand 17.11.2026). Alle Endpunkte der Erfassung verwenden
  eine Sicht nur auf Dokumente mit Referenz der authentifizierten Webseite; `quelle = 'WEBSEITE'` allein reicht nicht.
  Nicht zugehörige Dokument-IDs antworten wie unbekannte IDs, auch bei Schreibaktionen. Die PWA-Sicht der
  Geschäftsstelle bleibt davon getrennt.

### G4 Lokale Clients → `/api/v1`
- **S** Gestohlene Token-Datei vom Entwicklerrechner (MF-10, MF-44).
- **T** Dokumente in einen Mandanten einschleusen (MF-10).
- **R** Quelllauf und Herkunft fehlen oder sind frei wählbar (MF-10).
- **I** Prüfsummen-Abfrage als Orakel «liegt dieser Beleg im Archiv?» (MF-10).
- **D** Massen-Upload über den Scope `import`.
- **E** Scope erreicht mehr als `generator` bzw. `import` (MF-13).
- Vorhanden: Token nur aus Datei mit Rechten 600 (tech.md, Regel 7; Drive-Import bricht bei falschen Rechten ab),
  Schlüsselprüfung, Scopes (structure.md).

### G17 Mac-Eingang → Tailnet → `/api/v1/klassifizierung/`
- **S** Gestohlenes oder mandantenfremdes Klassifizierungstoken; gefälschter Tailnet-Header von einem nicht
  vertrauenswürdigen Peer.
- **T** Fremde Vorschlagswerte einschleusen oder eine Sperre eines anderen Tokens verwenden.
- **R** Abholen oder Zurückschreiben ohne Zugriffsprotokolleintrag bzw. mit Vorschlagsinhalt im Protokoll.
- **I** Internetzugriff auf Volltext, Swiss-QR-Werte oder Seitenbilder; Abholen aus einem fremden Mandantenschema.
- **D** Wiederholtes Abholen oder Sperren, um Dokumente aus der lokalen Verarbeitung zu halten.
- **E** Scope erreicht Lese-, Bestätigungs-, Archivierungs- oder Verwerfungs-Endpunkte.
- Vorhanden nach Spec 09, Req 18: eigene Scope-Bindung an genau vier Endpunkte, Pflichtablauf bis höchstens ein Jahr,
  A14-Ausstellung mit Passkey-Step-up und Umfangsbestätigung, Tailnet-Prüfung vor der REST-Authentifizierung, öffentlich
  401, Sperren im aktuellen Mandantenschema, höchstens fünf Dokumente pro Abholung, und Protokolle ohne Inhalte.
  Abgeholt werden nur Volltext, Archiv-QR-Werte und beim Bildweg Seitenbilder, nie das Original. Ein zurückgeschriebener
  Vorschlag bleibt bis zur menschlichen Bestätigung ein Vorschlag.

### G5 Heimanschluss → `sftp` → `archiv_eingang`
- **S** Anmeldung ohne Schlüssel oder von anderer Adresse (MF-24).
- **T** Präparierter Scan oder QR-Code steuert Trennung, Art oder Titel (MF-23).
- **R** Herkunft eines Stapels nicht nachvollziehbar (MF-22).
- **I** Ausbruch aus dem Volume (MF-24).
- **D** Volume oder Worker mit grossen oder vielen Dateien füllen (MF-17).
- **E** Dienst- und Netzzuordnung des Scan-Eingangs (MF-24).
- Vorhanden laut tech.md: nur SFTP, nur Schlüssel, ohne Root und ohne Secrets der API, IP-Freigabe in Traefik, ufw und
  Cloud-Firewall (Infra-Repo). Laut Compose hängt `sftp` nur an `web-archiv`.

### G6 Postfach → Worker
- **S** Gefälschter Absender, fremde Mail mit Gmail-Label (MF-22).
- **T** Präparierte Anhänge und Mailteile (MF-17).
- **R** Herkunft der Mail nicht im Dokument festgehalten (MF-22).
- **I** Postfach-Passwort in Log oder Ausgabe (MF-43).
- **D** Mailflut füllt Eingangskorb und Worker.
- **E** Mailinhalt setzt Mandant, Art oder Vertraulichkeit (MF-01, MF-25).
- Vorhanden: `MailHerkunft`, Passwort einmal über die Standardeingabe (`MailPasswortEingabe`), Zugänge verschlüsselt
  (`DatenschluesselVerschluesselung`); der E-Mail-Eingang erfasst nur bestätigte, zugelassene Absender.

### G7 Datei → Werkzeuge im Worker
- **S** Falsch deklarierter Typ, polyglotte Datei (MF-17).
- **T** Argument-Injektion über Dateiname oder Metadaten (MF-18); Pfade in Archiven (MF-19).
- **R** Prüfsumme nicht vor jeder weiteren Verarbeitung protokolliert (tech.md, Regel 3).
- **I** Werkzeug liest lokale Dateien (XXE, eingebettete Verweise) (MF-17).
- **D** Dekompressions- und ZIP-Bomben, riesige Bilder, Endlosschleifen in Parsern (MF-17, MF-19).
- **E** Codeausführung im Worker mit Zugriff auf Secret-Dateien und Datenbank (MF-17).
- Vorhanden: `Werkzeugstarter` ruft einen dauerhaften, unprivilegierten Werkzeug-Dienst ohne Docker-Zugang der App auf.
  Der Dienst hat ein schreibgeschütztes Root-Dateisystem, keine Secrets, nur ein internes Netz ohne Ausgang und erhält
  pro Auftrag ein eigenes Unterverzeichnis im Arbeitsvolume. Die Worker-Startprüfung verlangt einen erreichbaren
  Dienst. Grenzen für Wissenspakete (`archiv.wissen.import.*`), CSV höchstens 5 MiB, Uploads und OCR im Volume
  `archiv_arbeit`, `/tmp` als kleines tmpfs.

### G8 Dokumenttext → Sprachmodell → Wirkung
- **S** Dokumenttext gibt sich als Systemanweisung aus (MF-25).
- **T** Vorschlag mit tieferer Vertraulichkeit, falscher Art oder falschem Betrag; falsche Wissensseite (MF-25).
- **R** Herkunft eines Vorschlags oder einer Wissensseite nicht nachvollziehbar.
- **I** Chat-Werkzeug liefert über Rechte und Vertraulichkeit hinaus; Modellausgabe lädt fremde Adressen (MF-26, MF-27).
- **D** Teure Anfragen über das Budget hinaus (MF-28).
- **E** Modell wählt Werkzeug-Parameter wie Mandant, ID oder Stufe (MF-26); freies Text-zu-SQL (tech.md, Regel 5).
- Vorhanden: Werkzeuge statt SQL (`ArchivWerkzeuge`, `OeffentlicheWerkzeuge`), `UnbekanntesWerkzeug`,
  Steuer-Sicht im Chat (`SteuerSichtImChatAdapter`), `KiBasisUrlPruefung`; offener PR #953 (Belegtext als Daten
  abgrenzen).

### G9 API/Worker → PostgreSQL
- **S** Auftrag läuft unter dem Mandanten des vorherigen Auftrags (MF-03).
- **T** Datenbankrolle der Anwendung umgeht Trigger der Protokolle (MF-31).
- **R** Zeilen in `zugriff_protokoll`, `dokument_version` oder `benutzer_verzeichnis` gelöscht (MF-31).
- **I** Natives SQL, Vektor- oder Trigramm-Suche ohne Mandantenbindung (MF-04).
- **D** Teure Abfragen über Suche oder Filter.
- **E** SQL-Injektion in nativen Abfragen (MF-04).
- Vorhanden: Schema je Mandant, Mandant aus dem Token (`MandantAufloesung`, `MandantTenantResolver`), Trigger gegen
  `UPDATE`/`DELETE` (tech.md, Regel 4), Repository-Tests mit zwei Mandanten. Die Changelogs unter `db/` enthalten kein
  `GRANT` oder `REVOKE`; welche Rechte die Laufzeitrolle hat, klärt B8.

### G10 API/Worker → externe Dienste
- **S** Antwort eines falschen Zeitstempeldienstes; KI-Aufruf an einen anderen Anbieter (MF-29, MF-33).
- **T** Archivierte Datei oder Manifest mit dem App-Schlüssel ändern oder löschen (MF-30).
- **R** Manifest ohne gültigen Stempel akzeptiert (MF-33).
- **I** Inhalte an einen anderen Empfänger als Infomaniak; Schlüssel in Log oder Image (MF-29, MF-37).
- **D** Ausfall eines Dienstes blockiert Archivierung oder Start.
- **E** Dienstkonto `archiv-verwaltung` vergibt mehr Rechte als vorgesehen (MF-07).
- Vorhanden: `BypassVerbot`, `BypassVerbotPruefung`, `AblageStufenPruefung`, `TsaStartpruefung`, `KiBasisUrlPruefung`,
  Object Lock nach ADR-007, Datenschlüssel nur aus Datei.

### G11 Browser und Gerät
- **S** Fremde Person am entsperrten Gerät.
- **T** Manipulierte Einträge der Offline-Warteschlange (MF-35).
- **R** Upload aus der Warteschlange einem anderen Benutzer zugeordnet (MF-35).
- **I** Belegfotos in IndexedDB, Entwürfe in `sessionStorage`, Service-Worker-Cache nach dem Abmelden (MF-35); XSS
  liest Token aus dem Arbeitsspeicher (MF-34).
- **D** Volle Warteschlange.
- **E** XSS über Markdown führt Aktionen im Namen des Benutzers aus (MF-34).
- Vorhanden: Token nur im Arbeitsspeicher (`anmeldung.service.ts`), Entwürfe in `sessionStorage` mit Benutzerbindung
  (`entwurf-speicher.ts`), kurzzeitige Step-up-Fortsetzung der Einladung (fünf geprüfte Felder; höchstens zehn Minuten,
  an Akteur, Mandant und OIDC-Rückrufkennung gebunden; Löschung beim Übernehmen, Abmelden, Sitzungsablauf und
  ungültigem oder abgebrochenem Rückruf), `ngsw-config.json` ohne Daten-Gruppen für `/api/`.

### G12 Archiv ↔ Nachbarn auf der VPS
- **S** Nachbar-App spricht Dienste des Archivs über ein gemeinsames Netz an (MF-36).
- **T** Volumes oder Images des Archivs auf dem Host verändert (MF-36).
- **R** Zugriffe aus dem Netz ohne Spur.
- **I** Secrets über Docker-API, Umgebung oder Image lesbar (MF-37); interne Pfade (Kennzahlen, Detail-Health) über
  Traefik erreichbar (MF-36).
- **D** Archiv erschöpft Speicher oder CPU der VPS oder umgekehrt (MF-36).
- **E** Ausbruch aus einem Container (MF-36).
- Vorhanden: Netz `intern` mit `internal: true`, eigenes Netz `web-archiv` nur für Traefik und das Archiv, Härtung nach
  Compose-Policy (`DeployHaertungTest`, `pruefe-container.py`), Secrets nur als Dateien.

### G13 GitHub Actions → VPS
- **S** Gestohlener Deploy-Schlüssel (MF-40).
- **T** Fremdes Image oder Bundle deployt (MF-39, MF-40).
- **R** Deploy ohne grünen CI-Nachweis (`pruefe-ci-nachweis.py`).
- **I** Klartext beim Runner oder bei der Zweitkopie (MF-42).
- **D** Sicherung mit dem Tagesschlüssel gelöscht (MF-42).
- **E** sudo-Regel der Restore-Probe für mehr als `probe-entschluesseln` nutzbar (MF-42).
- Vorhanden: Deploy nur per Workflow und Tag, Verschlüsselung mit `age` auf dem Server, Forced Command mit
  `--append-only`, Probe-Netz `internal`.

### G14 Agenten, Entwickler, Dependabot, öffentliche Beiträge → Repo
- **S** Übernommenes GitHub-Konto oder Token eines Agenten (MF-38).
- **T** Präparierter Text in Issue, PR oder Datei lenkt einen Agenten (MF-38); bösartige Abhängigkeit (MF-39).
- **R** Merge ohne nachvollziehbares Review.
- **I** Secrets über Workflow-Ausgaben oder Fork-PRs (MF-40).
- **D** Rotes `main` blockiert Deploy.
- **E** Direkter Push auf `main`, Workflow mit zu breiten Rechten (MF-40, MF-41).
- Vorhanden: Actions per Commit-SHA, `permissions` je Workflow, Secret-Scan mit gitleaks, `pre-push`-Hook, Regeln in
  `CLAUDE.md` zu Merge-Rechten; technische Branch-Regel für `main` (lesend geprüft am 20.12.2026).

### G15 Archiv und CI → Logs, Issues, Alarme
- **S** Gefälschte Alarm-Mail (ausserhalb des Archivs).
- **T** Log-Injektion über Dateinamen oder Fragen.
- **R** Fehlender Alarm bei sicherheitsrelevantem Ereignis (MF-43).
- **I** Inhalte, Beträge, Personendaten oder Fragen in Logs, CI-Ausgaben oder Issues; das Repo ist öffentlich (MF-43).
- **D** Logflut oder irreführende Kennzahlen verhindern die Erkennung eines lokalen Klassifizierungsausfalls (MF-48).
- **E** –
- Vorhanden: tech.md «Konventionen Backend» (nur IDs loggen), Regel 6 (CI-Logs nur IDs), internes `/q/metrics`,
  mandantenbezogene App-Alarme und `docs/alarme.md`.

### G16 Kurzlebiger Migrationsdienst → PostgreSQL
- **S** Ein falsches oder nicht freigegebenes Artefakt führt einen Migrationslauf aus.
- **T** Ein unvollständiger Migrationslauf verändert den Datenbankstand.
- **R** Ein Lauf ohne nachvollziehbaren Exit-Code bleibt unbemerkt.
- **I** Eigentümerzugang ist ausserhalb des kurzlebigen Dienstes verfügbar.
- **D** Fehlgeschlagene Migration verhindert den Start von API und Worker.
- **E** Laufzeitdienste erhalten Eigentümerrechte.
- Vorhanden: derselbe freigegebene Image-Stand, `service_completed_successfully`, nicht persistierter Dienst und Secret-Dateien; API und Worker erhalten nur den Laufzeitzugang.

## 7 Missbrauchsfälle
«Test» kennzeichnet Fälle, die nach Requirement 5.2 als automatischer Angriffs-Test nachzustellen sind (mindestens
diese); «Prüfliste» heisst, nur im Betrieb prüfbar (Requirement 6).

| Nr. | Missbrauchsfall | Angreifer | Grenze | Bereich | Nachstellen |
| --- | --- | --- | --- | --- | --- |
| MF-01 | Mandant über Header, Query-Parameter, Pfad, Body, Konfigurationsdatei, Mail oder Prompt setzen | A2, A3, A5 | G1, G3, G4, G6, G8 | B1 | Test |
| MF-02 | ID eines fremden Mandanten in Pfad, Suche, Vorschau, Export, Chat-Werkzeug; Antwort unterscheidet sich von einer unbekannten ID | A3 | G1, G3, G8 | B1, B3 | Test |
| MF-03 | Worker übernimmt den Mandantenkontext des vorherigen Auftrags (Thread, Cache, Verbindung); Datei oder Embedding landet im falschen Schema | A5 | G9 | B1 | Test |
| MF-04 | Natives SQL, Vektor- oder Trigramm-Suche ohne Bindung an Mandant oder Vertraulichkeit; SQL-Injektion | A2, A3 | G9 | B1, B3 | Test |
| MF-05 | Benutzer setzt eigenes `mandant`-Attribut oder eigene Rolle (Konto-Konsole, Erstanmeldung mit Google, Einladung) | A2, A3 | G2 | B1, B2 | Test |
| MF-06 | Durchprobieren von Passwort oder TOTP, Benutzer-Aufzählung, wiederverwendete Einladung, Redirect-URI zum Abgreifen des Codes | A1 | G2 | B2 | Test |
| MF-07 | Admin-Konsole oder Admin-API von aussen; Dienstkonto `archiv-verwaltung` mit mehr Rechten als nötig | A1, A2 | G2, G10 | B2 | Test, Prüfliste |
| MF-08 | `mitarbeiter` oder `treuhaender` liest `INTERN` oder `PERSONAL` über Suche (Auszug, Zähler), Vorschau, Chat, Wissensseiten, Export, Steuerunterlagen, Startseite oder Protokoll | A2 | G1 | B3 | Test |
| MF-09 | Schreibender Endpunkt mit zu tiefer Rolle nach Rechtematrix; `PATCH` ohne `If-Match` | A2 | G1 | B3 | Test |
| MF-10 | Gestohlenes API-Token mit Scope `import`: Dokumente einschleusen, Prüfsummen als Bestandsorakel abfragen | A4 | G4 | B4, B6 | Test |
| MF-11 | Gefälschtes `X-Real-Ip` umgeht Drosselung, Prüfgrenze oder Absenderprüfung | A1, A4 | G1, G3 | B4 | Test |
| MF-12 | Schlüsselprüfung unter paralleler Last | A1 | G1, G3, G4 | B4 | Test |
| MF-13 | Widerrufenes Token wirkt weiter; Scope erreicht fremde Endpunkte | A4 | G3, G4 | B4 | Test |
| MF-14 | Übernommene Webseite meldet `X-Archiv-Zugriff: vorstand` für anonyme Besucher oder liest alles bis zur Stufe des Schlüssels ab | A4 | G3 | B4, B10 | Test |
| MF-15 | Erfassungs-Schlüssel lädt hoch, bestätigt und veröffentlicht mit frei gemeldetem Bearbeiter | A4 | G3 | B6, B10 | Test |
| MF-16 | XSS oder fehlende Nonce im WordPress-Plugin gibt den Schlüssel preis | A1, A4 | G3 | B10 | Test |
| MF-17 | Präparierte Datei (PDF mit eingebetteten Dateien, Dekompressionsbombe, riesiges Bild, Office mit XML-Entitäten, falscher Typ) erschöpft den Worker oder führt Code aus | A5 | G5, G6, G7 | B5 | Test |
| MF-18 | Dateiname oder Metadaten als Argument eines Werkzeugs (`ProcessBuilder`) | A5 | G7 | B5 | Test |
| MF-19 | ZIP-Bombe, `../`-Pfad oder Symlink im Wissenspaket oder in der Konfigurationsdatei | A2, A5 | G7 | B5 | Test |
| MF-20 | CSV-Import mit präpariertem Zeichensatz; CSV-Export mit Formel (`=`, `+`, `-`, `@`) beim Empfänger | A5 | G7 | B5 | Test |
| MF-21 | Ausgelieferte Datei (Original, Vorschau, `/public/v1/…/datei`) wird im Browser als HTML oder SVG ausgeführt | A5 | G1, G3 | B5, B9 | Test |
| MF-22 | Fremder schickt Mail ans Eingangspostfach oder an ein Gmail-Label, Stapel ohne Herkunft: Wer kann einem Mandanten Dokumente unterschieben, und wird das protokolliert? | A5 | G5, G6 | B6 | Test |
| MF-23 | QR-Code `URINET-TRENN` oder `URINET-ORDNER` auf einer Belegseite trennt den Stapel falsch oder setzt Art oder Titel | A5 | G5 | B5, B6 | Test |
| MF-24 | `sftp`: Anmeldung, Volume sowie Dienst- und Netzzuordnung | A1, A6 | G5, G12 | B6, B11 | Test, Prüfliste |
| MF-25 | Dokumenttext mit Anweisungen an das Modell steuert Metadaten-Vorschlag (Vertraulichkeit, Art, Betrag), Chat-Antwort oder Wissensseite | A5 | G8 | B7 | Test |
| MF-26 | Chat-Werkzeug gibt Inhalte über Rechte oder Vertraulichkeit des Fragenden hinaus, weil das Modell Parameter wählt | A2, A5 | G8 | B3, B7 | Test |
| MF-27 | Modellausgabe mit Markdown-Bild oder Link auf eine fremde Adresse fliesst beim Darstellen ab | A5 | G8 | B7, B9 | Test |
| MF-28 | Öffentlicher Chat: Budget aufbrauchen, fremdes Gespräch fortsetzen, Inhalte höherer Stufen erfragen | A1, A4 | G3, G8 | B7 (Prio 2) | Test |
| MF-29 | Konfiguration oder Rückfall lenkt KI-Aufrufe zu einem anderen Anbieter | A7 | G10 | B7 | Test |
| MF-30 | Archivierte Datei oder Manifest mit dem App-Schlüssel ändern oder löschen (Bypass-Header, Sperre verkürzen, Bucket Policy) | A2, A7 | G10 | B8 | Test, Prüfliste |
| MF-31 | Datenbankrolle der Anwendung deaktiviert Trigger oder löscht Protokollzeilen | A5, A7 | G9 | B8 | Test |
| MF-32 | Lesen ohne Eintrag im Zugriffsprotokoll (Chat-Werkzeug, Export, `/public/v1`, Vorschau) | A2, A4 | G1, G3, G8 | B3, B8 | Test |
| MF-33 | Manifest mit ungültigem Stempel oder ungültiger Signatur gilt als geprüft; Manifest-Schlüssel ausserhalb der Secret-Datei | A7 | G10 | B8 | Test |
| MF-34 | XSS über Markdown in Anleitung, Wissensseite oder Chat; Umgehen der CSP | A2, A5 | G8, G11 | B9 | Test |
| MF-35 | Verlorenes oder geteiltes Gerät: Belegfotos der Warteschlange, Entwürfe, Cache nach dem Abmelden; Upload unter falschem Benutzer | A8 | G11 | B9 | Test |
| MF-36 | Nachbar-App erreicht Datenbank, Volumes oder interne Pfade; Archiv und Nachbarn erschöpfen gegenseitig Speicher oder CPU | A6 | G12 | B11 | Prüfliste |
| MF-37 | Secret über Umgebungsvariable, Image-Schicht, Docker-API oder Log lesbar | A6, A7 | G10, G12 | B11, B14 | Test, Prüfliste |
| MF-38 | Präparierter Text in Issue, PR, Kommentar oder Datei des öffentlichen Repos bringt einen Agenten zu Merge, Secret-Ausgabe oder Workflow-Änderung | A7 | G14 | B12 | Prüfung der Arbeitsweise |
| MF-39 | Bösartige Abhängigkeit, Action oder Basis-Image gelangt über Dependabot- oder Agenten-PR auf `main` und per Deploy auf die VPS | A7 | G13, G14 | B12 | automatische Analyse (Req 4) |
| MF-40 | Workflow mit zu breiten Rechten oder Auslöser für Fremd-PRs gibt Secrets frei; Deploy-Schlüssel erlaubt mehr als den Deploy-Befehl | A7 | G13, G14 | B12 | Prüfliste |
| MF-41 | Branch-Regel | A7 | G14 | B12 | Prüfliste |
| MF-42 | Runner oder Zweitkopie sieht Klartext; Sicherung mit dem Tagesschlüssel gelöscht; Probe-Schlüssel über die sudo-Regel missbraucht | A6, A7 | G13 | B13 | Prüfliste |
| MF-43 | Inhalte, Beträge, Personendaten oder Fragen in Logs, CI-Ausgaben, Issues oder Alarmen; Problem Details mit Stacktrace oder SQL; fehlender Alarm | A1, A7 | G1, G15 | B14 | Test |
| MF-44 | Lokales Werkzeug liest Token mit falschen Rechten, prüft TLS nicht oder schreibt Ausgaben ins Repo | A4 | G4 | B15 | Test |
| MF-45 | Ungültiger Swiss QR Code als Quelle von Konto, Art oder Beträgen im KI-Vorschlag (Spec 14, Aufgabe 47.3) | A5 | G7, G8 | B7 | Test |
| MF-46 | Lokal vorbereitete Vorschläge | A5 | G4, G8 | B7, B15 | Test |
| MF-47 | Klassifizierungstoken gestohlen oder missbraucht: fremde Mandantendaten abholen, eine Sperre umgehen oder Vorschläge einschleusen | A3, A4, A5 | G17 | B1, B4, B6, B7 | Test |
| MF-48 | Lokale Klassifizierungskennzahlen oder Ausfallalarm enthalten Dokumentdaten, vermischen Mandanten oder bleiben nach Behebung offen | A3, A7 | G9, G15, G17 | B1, B14, B18 | Test |

## 8 Nachführung (Requirement 1.4)
Sobald nach der Abnahme (Requirement 8.2) eine Spec oder Aufgabe eine Vertrauensgrenze ändert, führt ihr PR dieses
Dokument nach oder begründet im PR, warum das nicht nötig ist. Eine Grenze ändert sich bei:
- einem neuen Eingangskanal (Upload-Weg, Postfach, Import, Werkzeug unter `tools/`, das Daten ins Archiv bringt);
- einem neuen öffentlichen Pfad (Traefik-Route, Pfad unter `/public/v<n>`, Endpunkt ohne Anmeldung);
- einem neuen Dienst oder Container, einem neuen Netz oder Volume;
- einem neuen Recht (Rolle, Zeile der Rechtematrix, API-Token-Scope, Schlüsselart, Recht der Datenbankrolle oder des
  Dienstkontos);
- einem neuen Empfänger von Daten (externer Dienst, Mail-Empfänger, Modell, Export-Ziel).

Nachzuführen sind dann die betroffenen Zeilen in Abschnitt 4 bis 7 und eine Zeile im Änderungsverlauf. Die Regel steht
zusätzlich in `.kiro/steering/tech.md`, «Definition of Done pro Aufgabe». Spec 08 (Löschung) und Spec 10
(Bereitstellung) werden so beim Umsetzen ergänzt.

## Änderungsverlauf
| Datum | Änderung | PR |
| --- | --- | --- |
| 07.12.2026 | Erste Fassung (Aufgabe 42.2) | dieser PR |
| 17.12.2026 | MF-45 ergänzt (Spec 14, Aufgabe 47.3) | dieser PR |
| 27.12.2026 | Aggregierte Kennzahlen und Ausfallalarm in D22, G15 und MF-48 ergänzt (Aufgabe 56.7) | dieser PR |
| 01.01.2027 | Aktive Steuerjahresfreigaben in D1 und deren Token-Mandant, A37- und Inhaberprüfung in G1 konkretisiert | #2208 |
