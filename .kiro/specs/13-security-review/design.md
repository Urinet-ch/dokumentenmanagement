# Design Document — 13 Security Review

## Status und Umfang
Spec vom 07.12.2026 nach Fabians Auftrag vom selben Tag und dem Konzept «UriNet Archiv — Konzept Security Review»
(https://claude.ai/artifact/1rsV29XrnusHmAu5pZabjv). Dieser PR ändert nur Dokumentation. Die Entscheide E1 bis E7
(Abschnitt «Entscheide») hat Fabian am 07.12.2026 nach Empfehlung getroffen (Aufgabe 42.1 erledigt); freigegeben ist die
Spec mit dem Merge.

Ziel: ein belegtes Urteil, ob das Archiv echte Belege, Lohn- und Personaldaten aufnehmen darf, und eine Liste der
Schwachstellen mit Stufe und Behebung. Das Review führt kein Produktverhalten ein; es liefert Dokumente unter
`docs/sicherheit/`, Tests, ein Inventar und einen geplanten CI-Lauf.

## Bestandsaufnahme
Stand `origin/main` am 07.12.2026 (`f2d0a5a3`).

| Baustein | Bestand und Fundstelle | Folge für Spec 13 |
| --- | --- | --- |
| Verbindliche Regeln | 13 nicht verhandelbare Regeln in `.kiro/steering/tech.md` (Mandant nur aus dem Token, unveränderbare Dateien, Secrets nur als Dateien, Daten in der Schweiz …). | Jede Regel ist ein Prüfpunkt; ein Verstoss ist mindestens Stufe `hoch`. |
| Umfang des Codes | Backend rund 1'385 Java-Dateien, 54 REST-Ressourcen (`*/adapter/in/rest/*Resource.java`); Frontend rund 565 TypeScript-Dateien; dazu `deploy/infomaniak/sftp/`, `wordpress/urinet-archiv-plugin/`, `tools/`. | Review nach Bereichen, nicht nach Dateien; Abdeckungsnotiz je Bereich (3.16). |
| Endpunkt-Wächter | `backend/src/test/java/ch/urinet/archiv/sicherheit/EndpunktWaechterTest.java` verlangt an Endpunkten eine Rechte-Markierung (z. B. `@AlleArchivRollen`). | Das Inventar (Requirement 2) baut darauf auf, statt eine zweite Prüfung daneben zu stellen. |
| Sicherheits-Szenarien | `backend/src/test/resources/features/sicherheit/`: `anmeldung`, `anmeldung-pwa`, `api-tokens`, `api-tokens-pwa`, `google-anmeldung`, `mandanten-isolation`, `mandantenkontext`, `webseiten-schluessel`. Mandantentrennung in jedem Repository-Test mit zwei Mandanten (tech.md). | Angriffs-Tests (5.2) ergänzen diese Dateien bzw. die Features des betroffenen Fachbereichs. |
| Härtung per Test | `gemeinsam/DeployHaertungTest.java`, `.github/scripts/pruefe-container.py`, `tools/pruefe_compose_konsistenz.py`, `.github/scripts/pruefe-speicherbudget.py`. | B11 prüft, was diese Tests nicht sehen (Infra-Repo, VPS) über die Prüfliste Betrieb. |
| Sicherheits-Header | `benutzer/adapter/in/rest/SicherheitsHeaderTest.java`, `SicherheitsHeaderRouteTest`; CSP mit `script-src 'self'`, `frame-ancestors 'none'`. Angenommenes Restrisiko vom 05.12.2026: `'unsafe-inline'` für Styles (`docs/abnahme/03-12.3-sicherheit.md`). | Wird als bereits angenommenes Restrisiko in den Bericht übernommen, nicht neu bewertet, ausser B9 findet einen Angriffsweg darüber. |
| Secret-Scan | `.github/workflows/secret-scan.yml`: gitleaks 8.30.1 mit Prüfsumme auf jedem Branch; `.githooks/pre-commit`, `pre-push`. | Muster für 4.4 (feste Version, Prüfsumme). |
| Statische Analyse | SpotBugs, Schwelle «High», in `backend/pom.xml`, ohne FindSecBugs. | 4.1 ergänzt Sicherheitsregeln. |
| Abhängigkeiten | `npm audit` für Laufzeit-Abhängigkeiten im Job «Frontend»; Dependabot für `github-actions`, `docker`, `docker-compose`, `npm`, `maven`. Nicht abgedeckt: `wordpress/urinet-archiv-plugin/composer.json`, `tools/golden_synth/requirements.txt`, `tools/probelauf/requirements.txt`. Kein Scan der Images, keine SBOM. | 4.2, 4.6. |
| Workflows | Actions per Commit-SHA fixiert; `ci.yml`, `infomaniak-deploy.yml`, `secret-scan.yml`, `ci-fehler.yml` (rotes `main` wird ein Issue), `ceph.yml`. Regeln für `main`: `docs/betrieb/deploy-environment.md` (SR-B12-10). | B12; der geplante Lauf (4.3) wird in `ci-fehler.yml` unter «workflows» eingetragen (4.5). |
| Webseiten-Schnittstelle | `docs/abnahme/owasp-api-top10.md` (OWASP API Top 10, Quellstand 17.11.2026, Folgeaufgaben F1 bis F4 erledigt), `docs/abnahme/03-12.3-sicherheit.md`. | B10 führt nach, statt neu zu beginnen. |
| ZAP | Lokal: `tools/sicherheit/zap-baseline-lokal.sh`, `zap-ausnahmen.conf`, `docs/betrieb/zap-baseline-lokal.md`. Staging: `docs/betrieb/zap-baseline-staging.md`, Lauf offen. | 5.1 erweitert das lokale Skript um den angemeldeten Scan; 5.3 holt Staging nach. |
| KI | Offener PR #953 «Erfassungsprompt: Belegtext als Daten abgrenzen (Golden-Lauf nötig)». | B7 berücksichtigt den Stand von #953 und bewertet ihn, ohne ihn vorwegzunehmen. |
| Go/No-go | `docs/betrieb/start-echtbelege.md`, Spec 01, Requirement 16.17 und Aufgabe 31.8 (Go am 18.12.2026; Security-Abnahme bis 15.12.2026). | E2: neuer Punkt der Checkliste, Nachtrag an 16.17 und 31.8 (dieser PR). |
| Spec-Prüfungen | `ReqAbdeckung` (Aufgabenformat, `_Anforderungen: …_`, Nachweis-Vermerke), `NurSpecTest`. | Alle Kriterien tragen einen Nachweis-Vermerk; keine Feature-Datei mit `@spec-13`. |

**Lücken, die das Review schliesst:** kein Bedrohungsmodell; kein Inventar «Endpunkt × Recht × Vertraulichkeit × Test»
für die interne API; keine statische Analyse mit Sicherheitsregeln, kein Image-Scan, keine SBOM; ZAP gegen Staging
offen; Datei-Verarbeitung, KI-Angriffe, PWA-Speicher auf dem Gerät und die Lieferkette mit zwei Agenten nie als Ganzes
geprüft.

## Leitentscheide und Begründung
- **Eigene Spec statt Aufgaben in Spec 01 (E1).** Das Review betrifft alle Specs; Befunde brauchen einen Ort für ihre
  Aufgaben (Welle 46), der nicht an Welle 31 hängt.
- **Bereiche statt Checkliste.** Ein Bereich folgt einem Datenfluss über Vertrauensgrenzen; die ASVS-Kapitel werden
  den Bereichen zugeordnet, nicht umgekehrt. So findet das Review auch, was kein Standard nennt (z. B. Mandantenwechsel
  im Worker).
- **Level 2, Level 3 nur für B1 und B8 (E3).** Mandantentrennung und Beweiswert sind die beiden Eigenschaften, deren
  Bruch nicht reparierbar ist; Level 3 für alles wäre für zwei Mandanten und einen Betreiber unverhältnismässig.
- **Geplanter Lauf statt Job je PR (E4).** Die CI-Laufzeit bleibt; neue Schwachstellen in unveränderten Abhängigkeiten
  tauchen ohnehin unabhängig von PRs auf.
- **Test vor Behebung.** Ein Befund ohne Nachweis ist eine Vermutung; der Test verhindert auch die Rückkehr.
- **Zwei Lesungen für die Kernbereiche.** Beide Agenten haben am Code mitgeschrieben; die unabhängige Zweitlesung
  (3.17) und der externe Test (E7) sind die Antwort auf diese blinden Flecken.

## Bedrohungsmodell
Startpunkt für `docs/sicherheit/bedrohungsmodell.md` (1.1); dort je Vertrauensgrenze nach STRIDE ausgearbeitet.

### Schutzgüter
| Schutzgut | Schutzziel | Schlimmster Fall |
| --- | --- | --- |
| Dokumente und Metadaten, besonders `PERSONAL` und `INTERN` | Vertraulichkeit | Mitarbeiter, fremder Mandant oder Internet liest Lohn- oder Geschäftsdaten |
| Archivierte Dateien, Manifeste, Zeitstempel | Integrität, Beweiswert nach GeBüV | Beleg verändert oder gelöscht, ohne dass der Prüflauf es merkt |
| Protokolle (`zugriff_protokoll`, `dokument_version`, `benutzer_verzeichnis`) | Vollständigkeit, nur Anhängen | Zugriff oder Änderung ohne Spur |
| Mandantentrennung `urinet` / `vhf-gsk` | Vertraulichkeit, Integrität | Daten oder Aufträge laufen im falschen Schema |
| Schlüssel und Zugänge (Datenschlüssel, Manifest-Schlüssel, S3, Keycloak-Dienstkonto, API-Tokens, KI-Token, Deploy-SSH) | Vertraulichkeit | Schlüssel in Log, Image, Repo oder Umgebungsvariable |
| Sicherung und Zweitkopie | Vertraulichkeit, Wiederherstellbarkeit | Klartext beim Runner, Sicherung löschbar |
| Betrieb auf der geteilten VPS | Verfügbarkeit, Abschottung | Nachbar-App erreicht Datenbank oder Volumes; Archiv legt andere Apps lahm |

### Angreifer
1. Anonym aus dem Internet: API, PWA, Keycloak, öffentlicher Chat, Health-Pfad, TCP-Eingang des Scan-Eingangs.
2. Angemeldeter Benutzer mit wenig Rechten (`mitarbeiter`, `treuhaender`), der mehr lesen oder ändern will.
3. Benutzer oder Schlüssel eines anderen Mandanten.
4. Besitzer eines gestohlenen API-Tokens oder Webseiten-Schlüssels; übernommene WordPress-Seite.
5. Absender eines präparierten Dokuments (PDF, Bild, E-Mail, CSV, ZIP): Angriff auf Parser und OCR-Werkzeuge oder per
   Text auf das Sprachmodell.
6. Übernommene Nachbar-App auf derselben VPS.
7. Lieferkette: bösartige Abhängigkeit, Action oder Basis-Image; übernommenes GitHub-Konto; ein Agent, der präparierten
   Text aus Repo, PR oder Issue als Auftrag ausführt.
8. Finder eines verlorenen Handys mit installierter PWA.

Nicht betrachtet: Infomaniak, Hostpoint und die Zeitstempeldienste als böswillige Betreiber; physischer Zugriff auf die
VPS.

### Vertrauensgrenzen
| Vertrauensgrenze | Was sie überquert | Bereiche |
| --- | --- | --- |
| Internet → Traefik → `archiv-api` | REST, PWA, `X-Real-Ip` | B2, B3, B4, B9, B11 |
| Internet → `archiv-keycloak` | Anmeldung, Token, Einladung | B2 |
| Webseite → `/public/v<n>` | Webseiten-Schlüssel, gemeldete Zugriffsstufe | B4, B10 |
| Heimanschluss → `sftp` → Volume `archiv_eingang` | Scans vom Gerät | B6 |
| Datei → Worker (OCRmyPDF, Tesseract, img2pdf, libheif, Tika) | fremde Bytes | B5 |
| Dokumenttext → Sprachmodell → Werkzeuge, Vorschläge, Wissensseiten | fremder Text | B7 |
| API/Worker → PostgreSQL (Schema je Mandant, `public.auftrag`) | Mandantenkontext | B1 |
| API/Worker → S3, Zeitstempeldienst, Infomaniak AI | Schlüssel, Inhalte, Hashes | B7, B8 |
| GitHub Actions → VPS (Deploy, Sicherung, Probe) | Bundle, Secrets, Chiffrat | B12, B13 |
| Agenten und Entwicklerrechner → Repo | Code, Merges | B12 |

## Prüfbereiche
Leitfragen sind Mindestumfang. «Einstieg» nennt, wo die Lesung beginnt; die genauen Fundstellen stehen danach in der
Abdeckungsnotiz.

| Nr. | Bereich | Prio | Leitfragen | Einstieg |
| --- | --- | --- | --- | --- |
| B1 | Mandantentrennung | 1 | Kann irgendein Pfad den Mandanten anders als aus dem Token setzen? Wechselt der Worker den Mandanten je Auftrag sauber (Threads, Caches, Verbindungen)? Sind native SQL-Abfragen, Suche, Embeddings, Export und S3-Präfixe an den Mandanten gebunden? Was passiert bei fehlendem oder unbekanntem Mandanten? | `mandant/` (`MandantAufloesung`, `MandantTenantResolver`), `verarbeitung/`, alle `adapter/out/persistence/` mit nativem SQL |
| B2 | Anmeldung und Sitzung | 1 | Realm: PKCE, TOTP, Passkeys, Google-Anmeldung, Redirect-URIs, Token-Laufzeiten, Schutz gegen Durchprobieren, Einladung. Wie hält die PWA Tokens? Rechte des Dienstkontos `archiv-verwaltung`? Admin-Konsole nicht öffentlich? | `deploy/keycloak/realm-export.json`, `sicherheit/`, `benutzer/`, `frontend/src/app/gemeinsam/` (Auth), Traefik-Labels in `deploy/infomaniak/compose.yml` |
| B3 | Berechtigung | 1 | Erzwingt jeder Endpunkt des Inventars die Rechtematrix serverseitig? Gilt die Vertraulichkeit überall, wo Inhalte austreten? Sind fremde und unbekannte IDs ununterscheidbar? Prüft `PATCH` `If-Match`? | Inventar (Requirement 2), `sicherheit/application/`, `suche/`, `dokument/`, `ki/`, `wissen/`, `export/`, `steuer/`, `startseite/`, `protokoll/` |
| B4 | API-Tokens und Webseiten-Schlüssel | 1 | Erzeugung, Argon2-Prüfung, Scopes, Widerruf, Drosselung, Vertrauen in `X-Real-Ip`, Ablage bei den Clients (Datei mit Rechten 600). | `sicherheit/adapter/in/auth/`, `ApiTokenResource`, `integration/…/webseite/`, `tools/archiv_client.py` |
| B5 | Datei-Eingang und Verarbeitung | 1 | Grössen- und Typgrenzen; Argumente, Zeit- und Speichergrenzen und Arbeitsverzeichnis der Werkzeug-Aufrufe; präparierte PDFs, Bilder, Office-Dateien; XXE; ZIP-Bomben und Pfade in Wissenspaket und Konfigurationsdatei; CSV-Import; Formeln in exportierten CSV. Wird eine Datei so ausgeliefert, dass der Browser sie nie als Seite ausführt? | `DokumentUploadResource`, `DokumentVorschauResource`, `verarbeitung/adapter/`, `wissen/` (Import), `konfiguration/` (Konfigurationsdatei), `importe/`, `export/`, Worker-Dockerfile |
| B6 | Eingangskanäle | 1 | Dienst `sftp` (nur Schlüssel, nur SFTP, IP-Freigabe, kein Ausbruch aus dem Volume), E-Mail-Eingang, Gmail-Import, Mac-Eingang, Drive-Import, QR-Trennblätter: Wer kann einem Mandanten Dokumente unterschieben, und wird die Herkunft protokolliert? | `deploy/infomaniak/sftp/`, `stapel/`, `integration/` (`mail/`), `importe/`, `tools/drive_import/` |
| B7 | KI | 1 (öffentlicher Chat: 2) | Kann Dokumenttext Vorschläge, Chat-Antworten oder Wissensseiten steuern? Prüfen die Chat-Werkzeuge Rechte und Vertraulichkeit selbst? Bleibt es bei «kein freies Text-zu-SQL»? Gehen Aufrufe nur an Infomaniak (Startprüfung)? Wird Modellausgabe sicher dargestellt? Öffentlicher Chat: Budget, Stufen, Missbrauch. | `ki/`, `wissen/` (Ingest), `OeffentlicherChatResource`, `OeffentlicherWissenschatResource`, `frontend/src/app/chat/` |
| B8 | Unveränderbarkeit und Nachweis | 1 | Object Lock und Modi je Präfix, nie ein Bypass-Header, Bucket Policy, Signatur und Zeitstempel der Manifeste, AES-GCM in der Datenbank (Nonce, Schlüsselwechsel), Trigger gegen `UPDATE`/`DELETE` und die Rechte der Datenbankrolle, Vollständigkeit des Zugriffsprotokolls. | `ablage/`, `protokoll/`, `sicherheit/` (Verschlüsselung), `db/public/`, `db/mandant/`, `docs/manifest-schluessel.md` |
| B9 | Frontend und PWA | 1 | XSS über Markdown (Anleitung, Wissensseiten, Chat), CSP, Service-Worker-Cache, Inhalte der Offline-Warteschlange in IndexedDB, Aufräumen beim Abmelden, verlorenes Gerät, Passkey-Ursprünge. | `frontend/src/app/` (`hilfe/`, `wissen/`, `chat/`, `erfassen/`, `gemeinsam/`), `ngsw-config.json`, `docs/passkey-related-origins.md` |
| B10 | Webseiten-Schnittstelle und WordPress-Plugin | 2 | `owasp-api-top10.md` auf den Stand von `main`; Plugin: Nonces, Capabilities, Escaping, Ablage des Schlüssels, ausgehende Aufrufe. | `integration/…/webseite/`, `docs/schnittstelle/`, `wordpress/urinet-archiv-plugin/` |
| B11 | Plattform und Deploy | 1 | Limits, `cap_drop`, uid, Volumes; Netze nach Spec 01, 16.28 bis 16.31; Traefik-Labels; öffentliche Pfade; Secrets nur als Dateien; Images per Digest; sudo-Regel der Probe; Abschottung gegen Nachbar-Apps. | `deploy/infomaniak/`, `deploy/probe/`, `backend/src/main/docker/`, `docs/betrieb/` |
| B12 | Lieferkette und CI | 1 | Rechte, Auslöser und Secrets der Workflows; Deploy-Weg per SSH; Abhängigkeiten und Basis-Images; Merge-Rechte und Tokens der Agenten; Verhalten bei präpariertem Text in PRs; fehlender Branch-Schutz. | `.github/workflows/`, `.github/scripts/`, `.github/dependabot.yml`, `CLAUDE.md`, `AGENTS.md`, `.githooks/` |
| B13 | Sicherung und Wiederherstellung | 1 | Verschlüsselung vor dem Runner, Trennung der Schlüssel, Anhängen-only bei Hostpoint, Probe-Schlüssel und Probe-Netz, Vollständigkeit der Notfallunterlagen. | `deploy/backup/`, `deploy/probe/`, `sicherung/`, `docs/wiederherstellung.md`, `docs/notfall/notfallunterlagen.md` |
| B14 | Protokollierung, Fehler, Datenschutz | 1 | Keine Inhalte, Beträge oder Personendaten in Logs und CI-Ausgaben; Problem Details ohne interne Angaben; Alarme für sicherheitsrelevante Ereignisse. | `gemeinsam/` (Fehler), Log-Aufrufe im Backend, `docs/alarme.md` |
| B15 | Lokale Werkzeuge | 3 | Token-Datei, TLS-Prüfung, Pfade, Ausgabe nur ausserhalb des Repos. | `tools/` |
| B16 | Lesezugriff per API-Token | vor Ausstellung | Scope und Methoden, Inhaber-Sicht und Mandantentrennung, Dokumentstatus, Ablauf und Widerruf auch bei Streams; Ausstellung und Bestätigung, einmalige Anzeige, Protokollierung und Verhalten bei Protokollausfall; Grenzen, Last und Kosten einschliesslich hybrider Suche; Tailnet-Zugangsweg; Token-Ablage und Ausgaben auf dem Mac. Siehe Leitfragen unten. | Spec 15, Requirements und Design; `sicherheit/`, `suche/`, `dokument/`, `protokoll/`, Verwaltung und Abfrage-Skript |
| B17 | Zugangsbeschränkung | vor der Anerkennung als Schutzmassnahme | Umsetzung und Betrieb gemäss Spec 16 sowie Rückwirkungen auf B4, B11 und B16. Status: offen bis zur dokumentierten Abnahme. | Spec 16, Requirements und Design; Betriebsdokumentation |
| B18 | Lokale Klassifizierung und Kennzahlen | vor der Verarbeitung echter Belege über lokal zuerst | Tokenbindung und Sperren, Mandantentrennung, ausschliesslich erforderliche Daten auf dem Mac und deren Löschung; aggregierte Kennzahlen ohne Dokumentdaten; einmaliger Ausfallalarm und Rückstellung. | Spec 09, Requirement 18.18; `verarbeitung/`, `dokument/`, `sicherheit/`, internes Monitoring und App-Alarmweg |

Für B4 und B15 sind die Rückwirkungen von B16 zu prüfen.

### B16: Leitfragen (Spec 15, Entscheid Fabian 22.12.2026)
- Entsprechen Endpunkte, Methoden und Rechte der Scope-Freischaltung nach Spec 15, auch bei
  unterschiedlichen Pfadschreibweisen?
- Gilt die Sichtbarkeit im eigenen Mandanten und für alle Status in Treffern, Zählern, Facetten,
  Auszügen und Dateinamen?
- Wirken Ablauf und Widerruf wie vorgesehen, auch bei laufenden Streams?
- Sind die serverseitige Bestätigung, einmalige Anzeige, Browser-Cache, Service Worker und Logs sowie
  die Protokollierung jeder Ausstellung gemäss Spec 15 geprüft? Ist der Umfang einer
  Inhaber-Sitzung berücksichtigt?
- Sind Grenzen, Last, Kosten der hybriden Suche, Dauer eines vollständigen Abrufs und dessen
  Nachvollziehbarkeit im Protokoll geprüft?
- Werden Abrufe protokolliert und bleibt die Antwort bei Ausfall des Protokolls aus?
- Wird der Tailnet-Zugangsweg anhand des vorgesehenen, vom Zugangsweg gesetzten Merkmals durchgesetzt?
- Bleibt das Token aus Logs, Fehlermeldungen, Metriken, Shell-Historie und Skriptausgaben fern?

### B17: Zugangsbeschränkung (Spec 16)
Prüfumfang und Abnahme richten sich nach Spec 16, Requirement 12. Das Ergebnis wird im Bericht mit Kennung,
Prüfbereich, Stufe und Status dokumentiert.

### B18: Lokale Klassifizierung und Kennzahlen (Spec 09, Requirement 18.18)
- Sind Abholung und Rückschreiben an Mandant und Scope gebunden, und verhindern die Sperren eine parallele oder
  veraltete Bearbeitung?
- Bleiben Originaldateien und Dokumentinhalte aus Metriken, Logs und Alarmen heraus?
- Sind Kennzahlen mandantenspezifisch, aggregiert und auf Werte beschränkt, die für Auswertung nach Requirement 18.15
  nötig sind?
- Wird der 24-Stunden-Alarm nur bei tatsächlich wartenden, ältesten Dokumenten ausgelöst, genau einmal je Ausfall und
  nach Behebung zurückgesetzt?
- Werden die lokal abgeholten Daten nach erfolgreichem Rückschreiben oder Freigeben auch bei Fehlern gelöscht?

## Methoden und Werkzeuge
| Methode | Inhalt | Bereiche |
| --- | --- | --- |
| Bedrohungsmodell | Datenflüsse und Vertrauensgrenzen, je Grenze STRIDE, daraus Prüffragen und Missbrauchsfälle | alle |
| Inventar | Aus JAX-RS-Annotationen und Rechte-Markierungen erzeugt; gegen die Rechtematrix geprüft | B1, B3, B4 |
| Manueller Code-Review | Je Bereich die Pfade von der Eingabe bis zur Wirkung lesen; Checkliste aus ASVS; Zweitlesung für B1, B3, B5, B8 | alle |
| Statische Analyse | SpotBugs mit FindSecBugs; Semgrep mit eigenen Regeln im Repository und Sicherheitsregeln aus einem auf Commit fixierten Regelwerk (Java, TypeScript, JavaScript, PHP, Python) | B3, B5, B7, B9, B10, B15 |
| Abhängigkeiten und Images | OSV-Scanner für Maven, npm, Composer, Python und die gebauten Images; SBOM im Format CycloneDX | B12 |
| Konfigurations-Review | `realm-export.json`, Compose-Dateien, Dockerfiles, Workflows, Liquibase-Rechte und Trigger, `application.properties` je Profil | B2, B8, B11, B12, B13 |
| Dynamische Prüfung lokal | ZAP-Baseline und angemeldeter API-Scan je Rolle gegen den isolierten Teststack; Angriffs-Tests | B1 bis B7, B9 |
| Prüfung im Betrieb | Prüfliste Betrieb, passive ZAP-Baseline gegen Staging | B10, B11, B13 |

### Workflow (4.3 bis 4.5)
Der eigene Workflow `.github/workflows/sicherheit.yml` läuft täglich, manuell über `workflow_dispatch` und bei
Änderungen an Abhängigkeiten oder Dockerfiles auf `main`. Pull Requests lösen ihn nur bei Änderungen unter
`tools/sicherheit/` oder an der Workflow-Datei selbst aus; Abhängigkeits-Pull-Requests bleiben bei der CI.
`permissions: contents: read`. Werkzeuge sind mit fester Version und Prüfsumme, Digest oder Commit fixiert;
Schwachstellen-Daten und das Regelwerk dürfen geladen werden, Code und Befunde verlassen den Runner nicht. Als Artefakt
wird nur die SBOM abgelegt. Der Lauf ist kein Teil von `ci.yml` und zählt nicht zum Deploy-Nachweis. `ci-fehler.yml`
überwacht ihn unter «workflows».
Der Lauf wird rot bei Abhängigkeiten der Stufe «hoch» oder «kritisch» oder bei fehlenden Ergebnissen; bei Images nur
bei «hoch» oder «kritisch» mit Korrektur in derselben Version des Ökosystems. Auch eigene Semgrep-Regeln mit
Schweregrad ERROR, SpotBugs-Rang 1–4, ungültige Ausnahmen und leere oder unvollständige Ergebnisse lassen ihn rot
enden.
Bei den Images zählt dafür nur eine Lücke, für die es in derselben Version des Ökosystems eine Korrektur gibt
(`fixed` in einem Eintrag `affected` mit gleichem Paket und gleichem Ökosystem, z. B. «Debian:13», «Ubuntu:24.04»; die
Datensätze nennen auch Korrekturen anderer Versionen wie Debian 12 und 14, Ubuntu 26.04 oder Ubuntu Pro, die nicht zählen,
und schreiben Ubuntu mit dem Zusatz «:LTS»). Nennt ein Datensatz nur andere Versionen derselben Distribution, gibt es
keine Korrektur; nennt er gar keine, gilt die Lücke als korrigierbar, damit nichts still grün bleibt. Python-Pakete unter
`/usr/lib/python3/dist-packages/` stammen aus dem Betriebssystem (apt), das sie nachbessert, ohne die Version anzuheben;
der Vergleich mit PyPI macht den Lauf nicht rot, sie werden getrennt gezählt. Lücken ohne Korrektur werden je Stufe
gezählt (Req 4.5, geändert 07.12.2026, Entscheid Fabian). Die Dockerfiles spielen die Sicherheitsupdates des
Betriebssystems beim Bau ein (PR #1022), der Image-Job baut darum wie der Deploy ohne Cache.
Erkenntnis aus dem ersten Lauf: Ohne diese Regel war der Lauf allein wegen Paketen des Betriebssystems ohne Korrektur
rot; mit ihr zeigt er, wo ein neueres Basis-Image oder ein Paket-Update hilft.
Geprüft werden alle Images des Deploys (`api`, `api-werkzeuge`, `sftp`, `db`, `kc`).
**Entscheid Fabian 20.12.2026:** Angenommene Meldungen stehen ausschliesslich in der privaten Liste, je mit Datum,
Begründung und Überprüfung spätestens am 31.03.2027, nicht in einer Datei des öffentlichen Repos. Die Annahme filtert
keine Meldung aus dem Lauf: «hoch» und «kritisch» mit verfügbarer Korrektur machen ihn weiterhin rot; die bestehende
Regel für Abhängigkeiten bleibt unverändert.

Die statische Analyse mit FindSecBugs und Semgrep läuft im selben Workflow; `mvn verify` der PR-CI bleibt unverändert,
damit kein PR an einer neuen Regel scheitert, bevor der Bestand bewertet ist.

## Inventar der Endpunkte
Ein JUnit-Test liest die Ressourcen (Pfad, Methode, Rechte-Markierung, Scope) und schreibt bzw. vergleicht
`docs/sicherheit/endpunkt-inventar.md`. Spalten: Pfad, Methode, Ressource, Rechteprüfung (Zeile A-Nummer, Markierung
oder Scope), Vertraulichkeit je Operation (`geprüft in <Laufzeittest>`, `keine Dokumentinhalte` oder
`Lücke: kein Laufzeittest`), Test (Laufzeittest der konkreten Operation oder `Lücke`). Ein Laufzeittest steht nur bei
der Methode und dem Pfad, die er tatsächlich aufruft; statische Filter- und Wächtertests zählen nicht. Wo eine
Operation Dokumentinhalte, Metadaten, Gespräche, Auswertungen oder Exporte betrifft, aber kein solcher Test zugeordnet
ist, weisen beide Spalten die Lücke aus. Ein fehlender Zuordnungsschlüssel oder eine im Inventar fehlende/abweichende
Endpunktzeile bricht den Test ab (2.2); eine ausdrücklich als `Lücke` bezeichnete Zuordnung bleibt sichtbar und wird
in 43.3 geprüft. Endpunkte ohne HTTP-Verb oder Umsetzung sowie öffentliche Pfade ausserhalb `/public/v<n>` führen
ebenfalls zum Abbruch, statt stillschweigend ausgelassen zu werden. Die Ermittlung nutzt dieselben
Methoden-Erkennungshilfen wie `EndpunktWaechterTest`, dessen Prüfung die Ressourcen unabhängig validiert. Weil der Test
eine Datei unter `docs/` liest, kommt er in die Liste von `NurSpecTest`. Der allgemeine Lauf, der unangemeldete
Aufrufe gegen alle Endpunkte prüft, belegt nur die Authentifizierungsmarkierung und wird keinem Endpunkt als
Laufzeitnachweis zugeordnet. Gleiches gilt für Browser-Attrappen, die keine Produktionsoperation aufrufen. Der
Inventartest prüft, dass zugeordnete Testreferenzen existieren und die angegebenen `@req`-Tags in den Feature-Dateien
vorkommen; fehlende Zuordnungen bleiben als Lücke sichtbar.

## Befunde
### Stufen
| Stufe | Bedeutung | Beispiel | Frist |
| --- | --- | --- | --- |
| `kritisch` | Ohne besondere Rechte: Zugriff über Mandanten hinweg, Lesen von `PERSONAL`, Verändern archivierter Dateien, Abfluss eines Schlüssels | Endpunkt liefert Dokumente eines fremden Mandanten | sofort; sperrt 31.8 |
| `hoch` | Dasselbe mit gültigem Konto oder Schlüssel; Umgehen von Protokoll oder Sperre; Codeausführung im Worker | `mitarbeiter` liest `INTERN` über die Suche | vor 31.8 |
| `mittel` | Nur unter Zusatzbedingungen ausnutzbar, begrenzter Schaden | fehlende Drosselung an einem angemeldeten Endpunkt | nachgeprüft oder angenommen vor 31.8 |
| `tief` | Härtung, geringe Wirkung | zu ausführliche Fehlermeldung | `docs/qa-backlog.md` |
| `Hinweis` | Kein Risiko, Verbesserung | fehlender Test zu einer vorhandenen Prüfung | Bericht |

### Weg eines Befunds
Das Repo `Urinet-ch/dokumentenmanagement` ist öffentlich. Darum gilt für die Ablage (Entscheid Fabian 07.12.2026, E8):
Der Klartext eines Befunds (Beschreibung, betroffene Stellen, Angriffsweg, Reproduktion, Nachweis, Empfehlung) steht nur
in der privaten Befundliste im Repo `Urinet-ch/ai-entwicklung`, `sicherheit/urinet-archiv/review-2026-12-befunde.md`.
Der Bericht `docs/sicherheit/review-2026-12.md` führt je Befund nur die Kurzform: Kennung, Prüfbereich, Stufe, Status,
ASVS-Kapitel; eine Beschreibung ohne Angriffsdetails erst nach der Behebung. Aufgaben in Welle 46, Behebungs-PRs,
Commits und `docs/qa-backlog.md` nennen die Kennung, nicht den Angriffsweg.

1. Befund in der privaten Befundliste erfassen, Kurzform im Bericht (Status `offen`); Nachweis als fehlschlagender Test,
   der bis zur Behebung nicht in das öffentliche Repo gepusht wird.
2. Aufgabe `46.<n>` mit Kennung und neutralem Titel in `tasks.md` anlegen, Draft-PR als Reservierung, noch ohne den
   Test (`CLAUDE.md`, «Zwei Agenten parallel»).
3. Test und Behebung zusammen pushen, Test grün, PR nennt die Kennung (Status `behoben`); danach Beschreibung ohne
   Angriffsdetails im Bericht.
4. Nachprüfung durch den anderen Agenten (Status `nachgeprüft`), oder Annahme durch Fabian (Status `angenommen`).

Ein Befund `kritisch`, der die laufende Stufe A betrifft, wird Fabian sofort gemeldet, nicht erst mit dem Bericht.
Dasselbe gilt für Angriffs-Tests (5.2), die fehlschlagen: Sie sind Befunde und kommen erst mit der Behebung in das
öffentliche Repo.

## Ablage
```
docs/sicherheit/
├── bedrohungsmodell.md       Requirement 1.1
├── endpunkt-inventar.md      Requirement 2 (erzeugt)
├── pruefliste-betrieb.md     Requirement 6
├── review-2026-12.md         Bericht, Requirement 8.1 (Befunde nur in Kurzform)
├── abschlussbericht-2026-12.md        freigegebener Abschlussbericht
├── abnahme-44-7-entscheidungsblatt.md Entscheidungsblatt zur Abnahme
├── mittel-entscheid-2026-12.md        Entscheidvorlage zu Befunden «mittel»
└── regressionstests-2026-12.md        Zuordnung der Regressionstests
```
Privat, nicht in diesem Repo (E8): `Urinet-ch/ai-entwicklung`, `sicherheit/urinet-archiv/review-2026-12-befunde.md`
mit dem Klartext der Befunde.
`docs/abnahme/owasp-api-top10.md` bleibt an seinem Ort und wird in B10 nachgeführt. `structure.md` erhält den Ordner
`docs/sicherheit/` mit der Aufgabe, die ihn anlegt (42.2).

## Rollen
- **Claude Code** führt das Review, schreibt Bedrohungsmodell und Bericht, liest die Bereiche in erster Lesung und
  entscheidet technische Auslegungen.
- **Copilot** richtet Inventar und Werkzeuge ein und schreibt Angriffs-Tests.
- **Ein unabhängiger Claude-Agent ohne Zugriff auf die erste Lesung** macht die Zweitlesung von B1, B3, B5 und B8. Er
  erhält den Auftrag ohne die Befunde der ersten Lesung und liest weder deren Abschnitte im Bericht noch die private
  Befundliste. Grund (Entscheid Fabian 08.12.2026): Der Anbieter von Copilot lehnt Inhalte von Security-Reviews ab.
- **Fabian** führt die Prüfliste Betrieb und die ZAP-Baseline gegen Staging aus, nimmt Restrisiken an, wählt den
  externen Anbieter und gibt den Bericht frei.
- Wo erkennbar ist, welcher Agent einen Teil geschrieben hat, liest ihn zuerst der andere.

## Folgeänderungen
In diesem PR (Entscheid Fabian 07.12.2026, E2):
- Spec 01, Requirement 16.17: Nachtrag, dass die Abnahme nach Spec 13, 8.2 zum Wechsel gehört.
- Spec 01, Aufgabe 31.8: zusätzlich abhängig von Spec 13, 44.7.
- `docs/betrieb/start-echtbelege.md`: neuer Punkt der Go/No-go-Checkliste.
- `docs/umsetzungsplan.md`: Zeile für Spec 13.

In den Aufgaben, nicht in diesem PR: `structure.md` (Ordner `docs/sicherheit/`, 42.2), `tech.md` «Tests und Qualität»
(geplanter Lauf, 42.5), `.github/dependabot.yml` (42.5), `ci-fehler.yml` (42.5), `NurSpecTest` (42.3).

## Risiken des Vorgehens
| Risiko | Gegenmassnahme |
| --- | --- |
| Die Abnahme 44.7 bis 15.12.2026 ist knapp vor dem Go am 18.12. | Reihenfolge B1, B3, B5, B8 zuerst; Wellen 42 und 43 parallel; verfehlt das Review den Richtwert, bleibt das Go gesperrt, bis Fabian die Abnahme erteilt; das Review wird nicht gekürzt (8.2). |
| Agenten prüfen eigenen Code. | Zweitlesung (3.17), Gegenlesen nach Urheber, externer Test (E7). |
| Viele Meldungen der neuen Werkzeuge. | Einmalige Bewertung (4.1); angenommene Meldungen mit Datum, Begründung und Überprüfung spätestens am 31.03.2027 nur in der privaten Liste; PR-CI unverändert. |
| Angriffs-Tests verlängern die CI. | Tests in bestehende Runner und Startgruppen einordnen (`StartGruppenTest`), keine neuen Quarkus-Starts ohne Grund. |
| Das Repo ist öffentlich; Befunde wären vor der Behebung lesbar. | Klartext nur in der privaten Befundliste, Tests erst mit der Behebung (E8). |
| Befunde verändern laufende Aufgaben anderer Wellen. | Behebung als eigene Aufgabe; Überschneidungen mit offenen PRs vor Beginn prüfen (`CLAUDE.md`). |

## Abgelehnte Optionen
- **Aufgaben in Spec 01, Welle 31.** Vermischt Betriebs-Gates mit einer Prüfung über alle Specs (E1).
- **ASVS Level 3 durchgehend.** Aufwand ohne entsprechenden Nutzen für diese Grösse (E3).
- **Sicherheits-Scans in jedem PR.** Verlängert die CI und blockiert PRs wegen fremder Schwachstellen (E4).
- **Aktive Scans gegen Stufe A.** Die VPS ist mit anderen Apps geteilt (E5).
- **Lesezugriff eines Agenten auf das Infra-Repo.** Weicht die Regel «kein Zugriff auf Server oder Secrets» auf (E6).
- **Nur externer Penetrationstest, kein internes Review.** Ein Black-Box-Test sieht Mandantenwechsel im Worker,
  Schlüsselverwaltung und Lieferkette kaum; teurer und später (E7).

## Entscheide
E1 bis E7 am 07.12.2026 von Fabian nach Empfehlung entschieden, E8 am selben Tag auf den Hinweis aus Aufgabe 42.2.

| Nr. | Frage | Entscheid |
| --- | --- | --- |
| E1 | Rahmen: eigene Spec oder Aufgaben in Spec 01, Welle 31? | Eigene Spec `13-security-review` mit einer Aufgabe je Bereich. |
| E2 | Wird das Review der Priorität 1 Bedingung für das Go/No-go (31.8)? | Ja; Nachtrag an Spec 01, Requirement 16.17, und Punkt in der Checkliste. |
| E3 | Massstab? | OWASP ASVS 5.0 Level 2; Level 3 nur für B1 und B8. |
| E4 | Neue Werkzeuge in der CI? | Ja (FindSecBugs, Semgrep, OSV-Scanner oder Trivy, SBOM), als täglicher geplanter Lauf und bei Änderungen an Abhängigkeiten, nicht in jedem PR. |
| E5 | Dynamische Prüfung gegen Stufe A bzw. Staging? | Nur Fabian, passive ZAP-Baseline im Wartungsfenster; aktive Scans nur lokal. |
| E6 | Prüfung von VPS und Infra-Repo? | Prüfliste für Fabian; kein Zugriff eines Agenten. |
| E7 | Externer Penetrationstest? | Ja, nach dem internen Review und vor dem Gate Phase 3; Anbieter und Kosten offen (9.1). |
| E8 | Ablage der Befunde, da das Repo öffentlich ist (Hinweis aus 42.2)? | Klartext nur privat in `Urinet-ch/ai-entwicklung`, `sicherheit/urinet-archiv/review-2026-12-befunde.md`; im Bericht je Befund nur Kurzform, Beschreibung ohne Angriffsdetails erst nach der Behebung; Behebungs-PRs nennen die Kennung, nicht den Angriffsweg (Entscheid Fabian 07.12.2026). |

## Verweise
- Konzept «UriNet Archiv — Konzept Security Review», 07.12.2026: https://claude.ai/artifact/1rsV29XrnusHmAu5pZabjv
- OWASP ASVS 5.0, OWASP API Security Top 10 (2023), OWASP Top 10 für LLM-Anwendungen (2025), CIS Docker Benchmark
- `docs/abnahme/owasp-api-top10.md`, `docs/abnahme/03-12.3-sicherheit.md`, `docs/betrieb/zap-baseline-lokal.md`,
  `docs/betrieb/zap-baseline-staging.md`, `docs/betrieb/start-echtbelege.md`
- Spec 01, Requirement 2.6 (Rechtematrix), 16.17, 16.28 bis 16.31; `tech.md`, «Nicht verhandelbare Regeln»
