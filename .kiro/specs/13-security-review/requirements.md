# Requirements Document — 13 Security Review

## Einleitung
Auftrag Fabian vom 07.12.2026: «Erstelle ein Konzept für ein umfassendes Security Review der
Dokumentenverwaltungs-Applikation», danach «E1 bis E7 wie empfohlen, erstelle die Spec 13». Grundlage ist das Konzept
«UriNet Archiv — Konzept Security Review» vom 07.12.2026 (https://claude.ai/artifact/1rsV29XrnusHmAu5pZabjv). Das Konzept
ist für Agenten-Sitzungen nicht zuverlässig erreichbar; massgeblich ist diese Spec.

Bisher ist nur die Webseiten-Schnittstelle systematisch geprüft (`docs/abnahme/owasp-api-top10.md`, Stand 17.11.2026).
Für die interne API, die Datei-Verarbeitung, die KI-Funktionen, die Plattform und die Lieferkette fehlt eine
Gesamtprüfung. Diese Spec beschreibt ein Review des ganzen Archivs in 18 Prüfbereichen, die Behandlung der Befunde und
die Abnahme. Bestandsaufnahme mit Fundstellen in `design.md`.

Leitgedanken (Begründung in `design.md`):
- **Erst prüfen, dann echte Belege.** Die Bereiche mit Priorität 1 sind geprüft und ohne offenen Befund «kritisch» oder
  «hoch», bevor der erste echte Beleg ins Archiv kommt (Entscheid Fabian 07.12.2026, E2).
- **«Kein Befund» heisst geprüft.** Jeder Bereich endet mit einer Abdeckungsnotiz: was gelesen und getestet wurde, was
  nicht, und warum.
- **Jeder Befund wird nachgestellt.** Ein bestätigter Befund bekommt einen Test, bevor er behoben wird; der Test bleibt.
- **Das Review ändert kein Produktverhalten.** Behebungen sind eigene Aufgaben mit Branch und PR.
- **Nichts verlässt die Schweiz, nichts trifft den Server.** Werkzeuge laufen lokal oder in der CI mit synthetischen
  Daten; auf der VPS prüft nur Fabian.

Nicht Teil dieser Spec: Infomaniak, Hostpoint und die Zeitstempeldienste als Betreiber (vertrauenswürdig nach AVV);
AbaNinja und 21.CRM; eine rechtliche Prüfung nach GeBüV oder revDSG (das Review liefert dafür nur technische Befunde);
Lasttests (Verfügbarkeit nur als Angriffsfläche: Ressourcengrenzen, Drosselung); Funktionen, die bei Beginn einer
Review-Aufgabe nicht auf `main` liegen (z. B. Spec 08 Löschung, Spec 10 Bereitstellung), sie werden beim Umsetzen nach
Requirement 1.4 geprüft.

Einordnung: Wellen 42 bis 46. Welle 42 bis 44 (Priorität 1) vor Spec 01, Aufgabe 31.8 (Go/No-go am 18.12.2026);
Welle 43 endet am 14.12.2026, Welle 44 und die Abnahme 44.7 am 15.12.2026. Welle 45 (Priorität 2 und 3, externer
Penetrationstest) vor dem Gate Phase 3; Welle 46 nimmt die Behebungen auf.
Schreibweise der Akzeptanzkriterien und Nachweis-Vermerke («Nachweis: manuell [Fabian]», «Nachweis: Dokument»,
«Nachweis: JUnit») wie in Spec 01. Diese Spec hat keine eigenen Feature-Dateien und keinen Tag `@spec-13`: Ihre
Kriterien beschreiben Prüfungen und Dokumente. Regressionstests zu Befunden gehören zur Spec, deren Anforderung der
Befund verletzt, und tragen deren `@spec-NN` und `@req-<x.y>` (Requirement 7.3). Die Entscheide E1 bis E7 hat Fabian am
07.12.2026 nach Empfehlung getroffen (`design.md`, «Entscheide»); die Kriterien verweisen darauf mit «(Entscheid Fabian
07.12.2026, En)».

## Glossar
- **Review** – die Prüfung nach dieser Spec: Bedrohungsmodell, automatische Analyse, manueller Code-Review, dynamische
  Prüfung, Prüfung im Betrieb, Bericht.
- **Prüfbereich** – einer der 18 Bereiche B1 bis B18 aus Requirement 3 mit seinem Prüfumfang (`design.md`,
  «Prüfbereiche»).
- **Priorität** – 1: vor dem ersten echten Beleg geprüft; 2: vor dem Gate Phase 3 (VHF/GSK-Archiv online); 3: danach.
- **Befund** – eine bestätigte oder vermutete Schwachstelle mit Kennung `SR-<Bereich>-<Nr.>`, Stufe und Status
  (Requirement 7).
- **Stufe** – `kritisch`, `hoch`, `mittel`, `tief` oder `Hinweis` nach Requirement 7.2.
- **Abdeckungsnotiz** – Abschnitt je Prüfbereich im Bericht: gelesene Pakete und Dateien, ausgeführte Tests und
  Werkzeuge, bewusst Ausgelassenes mit Grund.
- **Zweitlesung** – unabhängiger zweiter Review eines Bereichs durch einen unabhängigen Claude-Agenten ohne Zugriff auf
  die erste Lesung, ohne Kenntnis ihrer Befunde (Entscheid Fabian 08.12.2026: statt Copilot, weil dessen Anbieter
  Security-Review-Inhalte ablehnt).
- **Bericht** – `docs/sicherheit/review-2026-12.md` mit Befundliste, Abdeckungsnotizen, ASVS-Zuordnung und Restrisiken.
- **Inventar** – die aus dem Code erzeugte Tabelle «Endpunkt × Methode × Recht × Vertraulichkeit × Test»
  (`docs/sicherheit/endpunkt-inventar.md`).
- **Prüfliste Betrieb** – `docs/sicherheit/pruefliste-betrieb.md`: Prüfpunkte für VPS, Infra-Repo und Staging, die
  Fabian ausführt.
- **Private Befundliste** – Klartext der Befunde ausserhalb des öffentlichen Repos: Repo `Urinet-ch/ai-entwicklung`,
  `sicherheit/urinet-archiv/review-2026-12-befunde.md` (Entscheid Fabian 07.12.2026, E8).
- **Restrisiko** – ein Befund, den Fabian mit Datum und Begründung annimmt, statt ihn zu beheben.

---

### Requirement 1: Massstab, Umfang und Bedrohungsmodell
**User Story:** Als Fabian möchte ich wissen, wogegen und woran das Archiv gemessen wird, damit das Ergebnis des Reviews
nachvollziehbar ist.

#### Acceptance Criteria
1. Das Repository SOLL unter `docs/sicherheit/bedrohungsmodell.md` ein Bedrohungsmodell enthalten mit Schutzgütern,
   Angreifern, Datenflüssen, Vertrauensgrenzen, einer STRIDE-Betrachtung je Vertrauensgrenze und den daraus abgeleiteten
   Missbrauchsfällen; Ausgangspunkt sind die Tabellen in `design.md`, «Bedrohungsmodell». Nachweis: Dokument
   (`docs/sicherheit/bedrohungsmodell.md`, Abschnitte 2 bis 7).
2. Das Review SOLL das Archiv an OWASP ASVS 5.0 Level 2 messen und für die Prüfbereiche B1 (Mandantentrennung) und B8
   (Unveränderbarkeit und Nachweis) zusätzlich an den Level-3-Anforderungen der betreffenden Kapitel; dazu an OWASP API
   Security Top 10 (2023) für `/public/v<n>`, an OWASP Top 10 für LLM-Anwendungen (2025) für B7 und am CIS Docker
   Benchmark für B11 (Entscheid Fabian 07.12.2026, E3). Der Bericht ordnet jedem geprüften ASVS-Kapitel ein Ergebnis zu
   (erfüllt, Befund, nicht anwendbar mit Grund). Nachweis: Dokument.
3. Das Review SOLL umfassen: Backend (API und Worker), Frontend (PWA mit Service Worker und Offline-Warteschlange),
   Dienst `sftp`, WordPress-Plugin, Werkzeuge unter `tools/`, Keycloak-Realm, Compose-Dateien und Dockerfiles unter
   `deploy/`, Liquibase-Rechte und Trigger, GitHub-Actions-Workflows und Skripte, Dependabot, die Arbeitsweise der
   Agenten mit ihren Merge-Rechten, Sicherung, Restore-Probe und Notfallunterlagen, soweit im Repo beschrieben, sowie
   den Betrieb auf der VPS über die Prüfliste Betrieb (Requirement 6). Nachweis: Dokument (Umfang:
   `docs/sicherheit/bedrohungsmodell.md`, Abschnitt 1; Abdeckungsnotizen im Bericht).
4. SOBALD nach der Abnahme (8.2) eine Spec oder Aufgabe eine Vertrauensgrenze ändert (neuer Eingangskanal, neuer
   öffentlicher Pfad, neuer Dienst, neues Recht, neuer Empfänger von Daten), SOLL ihr PR das Bedrohungsmodell nachführen
   oder begründen, warum das nicht nötig ist. Nachweis: Dokument (`docs/sicherheit/bedrohungsmodell.md`, Abschnitt 8;
   `tech.md`, «Definition of Done pro Aufgabe»).

### Requirement 2: Inventar der Endpunkte
**User Story:** Als Reviewer möchte ich für jeden Endpunkt sehen, welches Recht ihn schützt und welcher Test das belegt,
damit kein Endpunkt ungeprüft bleibt.

#### Acceptance Criteria
1. Das Repository SOLL ein Inventar aller REST-Endpunkte unter `/api/v1` und `/public/v<n>` enthalten mit Pfad, Methode,
   Rechteprüfung (Zeile der Rechtematrix, Markierung wie `@AlleArchivRollen` oder API-Token-Scope), Behandlung der
   Vertraulichkeit und mindestens einem Test, der die Rechteprüfung belegt; das Inventar wird aus dem Code erzeugt,
   nicht von Hand geschrieben. Nachweis: JUnit `NurSpecTest.endpunktInventarStimmtMitRessourcenUeberein`.
2. FALLS ein Endpunkt keine Rechteprüfung trägt, im Inventar fehlt oder das abgelegte Inventar nicht dem Code
   entspricht, DANN SOLL der Build abbrechen. Nachweis: JUnit `NurSpecTest.endpunktInventarStimmtMitRessourcenUeberein`.
3. Das Review SOLL das Inventar Zeile für Zeile gegen die Rechtematrix (Spec 01, Requirement 2.6, mit den Ergänzungen
   der übrigen Specs) prüfen; jede Abweichung ist ein Befund.
   Nachweis: Dokument (`docs/sicherheit/review-2026-12.md`, Abschnitt B3 Berechtigung).

### Requirement 3: Review der Prüfbereiche
**User Story:** Als Fabian möchte ich jeden Teil des Archivs von der Eingabe bis zur Wirkung geprüft haben, damit ich
weiss, wo es Schwachstellen gibt und wo nicht.

Die Leitfragen je Bereich stehen in `design.md`, «Prüfbereiche»; sie sind Mindestumfang, nicht Grenze.

#### Acceptance Criteria
1. Das Review SOLL B1 Mandantentrennung prüfen (Priorität 1): Herkunft des Mandanten nur aus Token bzw. API-Token,
   Mandantenwechsel des Workers je Auftrag, native SQL-Abfragen, Suche, Embeddings, Export, Caches und S3-Präfixe.
   Nachweis: Dokument (`docs/sicherheit/review-2026-12.md`, Abschnitt B1 Mandantentrennung).
2. Das Review SOLL B2 Anmeldung und Sitzung prüfen (Priorität 1): Keycloak-Realm (PKCE, TOTP, Passkeys,
   Google-Anmeldung, Redirect-URIs, Token-Laufzeiten, Schutz gegen Durchprobieren), Token-Haltung der PWA, Rechte des
   Dienstkontos `archiv-verwaltung`, Erreichbarkeit der Admin-Konsole.
   Nachweis: Dokument (`docs/sicherheit/review-2026-12.md`, Abschnitt B2 Anmeldung und Sitzung).
3. Das Review SOLL B3 Berechtigung prüfen (Priorität 1): serverseitige Durchsetzung der Rechtematrix an jedem Endpunkt
   des Inventars, Vertraulichkeit überall, wo Inhalte austreten (Suche, Vorschau, Chat, Wissensbasis, Export,
   Steuerunterlagen, Startseite, Protokoll), Ununterscheidbarkeit fremder und unbekannter IDs, optimistisches Locking.
   Nachweis: Dokument (`docs/sicherheit/review-2026-12.md`, Abschnitt B3 Berechtigung).
4. Das Review SOLL B4 API-Tokens und Webseiten-Schlüssel prüfen (Priorität 1): Erzeugung, Prüfung, Scopes, Widerruf,
   Drosselung, Vertrauen in `X-Real-Ip`, Ablage bei den Clients.
   Nachweis: Dokument (`docs/sicherheit/review-2026-12.md`, Abschnitt B4 API-Tokens und Webseiten-Schlüssel).
5. Das Review SOLL B5 Datei-Eingang und Verarbeitung prüfen (Priorität 1): Grössen- und Typgrenzen, Aufruf der
   Werkzeuge per `ProcessBuilder`, präparierte PDFs, Bilder und Office-Dateien, XML-Verarbeitung, Archive
   (Wissenspaket, Konfigurationsdatei), CSV-Import und CSV-Export, Auslieferung von Dateien an den Browser.
   Nachweis: Dokument (`docs/sicherheit/review-2026-12.md`, Abschnitt B5 Datei-Eingang und Verarbeitung).
6. Das Review SOLL B6 Eingangskanäle prüfen (Priorität 1): Dienst `sftp`, E-Mail-Eingang, Gmail-Import, Mac-Eingang,
   Drive-Import und QR-Trennblätter, je mit der Frage, wer einem Mandanten Dokumente unterschieben kann und ob die
   Herkunft protokolliert wird.
   Nachweis: Dokument (`docs/sicherheit/review-2026-12.md`, Abschnitt B6 Eingangskanäle).
7. Das Review SOLL B7 KI prüfen: Steuerung von Vorschlägen, Chat-Antworten und Wissensseiten durch Dokumenttext (Prompt
   Injection), Rechte- und Vertraulichkeitsprüfung in den Chat-Werkzeugen unabhängig vom Modell, kein freies
   Text-zu-SQL, Aufrufe nur an Infomaniak, sichere Darstellung der Modellausgabe (Priorität 1); öffentlicher Chat mit
   Budget, Stufen und Missbrauch (Priorität 2). Nachweis: Dokument.
8. Das Review SOLL B8 Unveränderbarkeit und Nachweis prüfen (Priorität 1): Object Lock und Modi je Präfix, kein
   Bypass-Header, Bucket Policy, Signatur und Zeitstempel der Manifeste, Verschlüsselung in der Datenbank, Trigger gegen
   `UPDATE` und `DELETE` samt den Rechten der Datenbankrolle, Vollständigkeit des Zugriffsprotokolls.
   Nachweis: Dokument (`docs/sicherheit/review-2026-12.md`, Abschnitt B8 Unveränderbarkeit und Nachweis).
9. Das Review SOLL B9 Frontend und PWA prüfen (Priorität 1): XSS über Markdown (Anleitung, Wissensseiten, Chat), CSP,
   Service-Worker-Cache, Inhalte der Offline-Warteschlange, Aufräumen beim Abmelden, verlorenes Gerät,
   Passkey-Ursprünge.
   Nachweis: Dokument (`docs/sicherheit/review-2026-12.md`, Abschnitt B9 Frontend und PWA).
10. Das Review SOLL B10 Webseiten-Schnittstelle und WordPress-Plugin prüfen (Priorität 2): `docs/abnahme/owasp-api-top10.md`
    auf den Stand von `main` bringen; im Plugin Nonces, Capabilities, Escaping, Ablage des Schlüssels und ausgehende
    Aufrufe. Nachweis: Dokument.
11. Das Review SOLL B11 Plattform und Deploy prüfen (Priorität 1): Härtung in Compose, Netze nach Spec 01, Requirement
    16.28 bis 16.31, Traefik-Labels, öffentliche Pfade, Secrets nur als Dateien, Images per Digest, sudo-Regel der
    Restore-Probe, Abschottung gegen andere Apps der VPS; was nur auf der VPS oder im Infra-Repo prüfbar ist, kommt in
    die Prüfliste Betrieb. Nachweis: Dokument.
12. Das Review SOLL B12 Lieferkette und CI prüfen (Priorität 1): Rechte, Auslöser und Secrets der Workflows, Deploy-Weg,
    Abhängigkeiten (Maven, npm, Composer, Python), Basis-Images, Arbeitsweise der Agenten (Merge-Rechte, Tokens,
    Verhalten bei präpariertem Text in Repo, PR oder Issue) und der fehlende technische Schutz von `main`.
    Nachweis: Dokument.
13. Das Review SOLL B13 Sicherung und Wiederherstellung prüfen (Priorität 1): Verschlüsselung vor dem Runner, Trennung
    der Schlüssel, Anhängen-only bei der Zweitkopie, Probe-Schlüssel und Probe-Netz, Vollständigkeit der
    Notfallunterlagen laut `docs/notfall/notfallunterlagen.md`. Nachweis: Dokument.
14. Das Review SOLL B14 Protokollierung, Fehler und Datenschutz prüfen (Priorität 1): keine Inhalte, Beträge oder
    Personendaten in Logs und CI-Ausgaben, Problem Details ohne interne Angaben, Alarme für sicherheitsrelevante
    Ereignisse. Nachweis: Dokument.
15. Das Review SOLL B15 lokale Werkzeuge prüfen (Priorität 3): `tools/archiv_client.py`, `tools/drive_import/`,
    `tools/wissen_paket/`, `tools/golden_synth/` und die übrigen Werkzeuge unter `tools/` auf Token-Datei, TLS-Prüfung,
    Pfade und Ausgabeorte. Nachweis: Dokument.
16. Der Bericht SOLL je Prüfbereich eine Abdeckungsnotiz enthalten: gelesene Pakete und Dateien, ausgeführte Tests und
    Werkzeuge, bewusst Ausgelassenes mit Grund, Quellstand (Commit). Nachweis: Dokument.
17. Die Bereiche B1, B3, B5 und B8 SOLLEN eine Zweitlesung durch einen unabhängigen Claude-Agenten ohne Zugriff auf die
    erste Lesung erhalten, der deren Befunde dabei nicht kennt; die Ergebnisse beider Lesungen stehen im Bericht.
    Nachweis: Dokument.
18. Das Review SOLL B16 «Lesezugriff per API-Token» vor Ausstellung eines Lese-Tokens prüfen: Scope-Bindung,
    Sichtbarkeit, Ausstellung in der Verwaltung, Protokoll, Grenzen und Kosten, Erreichbarkeit und Ablage auf dem Mac;
    Rückwirkungen auf B4 und B15. B16 ist ohne offenen Befund der Stufe `hoch` oder `kritisch` abzunehmen
    (Spec 15, Requirements 11.1 und 11.2; entschieden von Fabian am 22.12.2026). Nachweis: Dokument (Bericht B16).
19. Das Review SOLL B17 «Zugangsbeschränkung» gemäss Spec 16 prüfen und die Rückwirkungen auf B4, B11 und B16
    berücksichtigen. B17 ist ohne offenen Befund der Stufe `hoch` oder `kritisch` abzunehmen, bevor der Modus
    «nur Tailnet» als Schutzmassnahme gilt (Spec 16, Requirement 12.2). Nachweis: Dokument (Bericht B17).
20. Das Review SOLL B18 «Lokale Klassifizierung und Kennzahlen» gemäss Spec 09, Requirement 18.18 prüfen:
    Tokenbindung, Sperre und Mandantentrennung, Verarbeitung und Löschung auf dem Mac sowie Vertraulichkeit und
    Verfügbarkeit der aggregierten Kennzahlen und des 24-Stunden-Alarms (Spec 09, Requirement 18.15). Nachweis:
    Dokument (Bericht B18).

### Requirement 4: Automatische Analyse
**User Story:** Als Fabian möchte ich bekannte Schwachstellen in Code, Abhängigkeiten und Images automatisch und
laufend finden, ohne dass jeder PR länger dauert.

#### Acceptance Criteria
1. Das Review SOLL den Code einmal mit Sicherheitsregeln statisch prüfen (SpotBugs mit FindSecBugs für Java; Semgrep
   mit lokal abgelegten Regeln für Java, TypeScript, PHP und Python) und jede Meldung als Befund oder als begründeten
   Fehlalarm bewerten. Nachweis: Dokument.
   **Geändert 20.12.2026 (Entscheid Fabian):** Angenommene Meldungen der automatischen Analyse stehen ausschliesslich
   in der privaten Liste, je mit Datum, Begründung und Überprüfung spätestens am 31.03.2027, nicht in einer Datei des
   öffentlichen Repos.
2. Das Repository SOLL die Abhängigkeiten (Maven, npm, Composer, Python) und die gebauten Images auf bekannte
   Schwachstellen prüfen und je Lauf eine SBOM im Format CycloneDX als Artefakt ablegen. Nachweis: Dokument (verlinkter
   Lauf).
3. Die Prüfungen nach 4.1 und 4.2 SOLLEN als eigener, geplanter Workflow täglich laufen und zusätzlich bei Änderungen an
   Abhängigkeitsdateien und Dockerfiles, nicht in jedem PR (Entscheid Fabian 07.12.2026, E4). Nachweis: Dokument
   (verlinkter Lauf).
4. Jedes Werkzeug SOLL lokal oder im Runner laufen, ohne Code oder Befunde an einen Cloud-Dienst des Werkzeugs zu
   senden; Werkzeuge werden in fester Version mit Prüfsumme oder Digest geladen, wie gitleaks in `secret-scan.yml`.
   Nachweis: Dokument.
5. FALLS der geplante Lauf auf `main` eine Schwachstelle der Stufe «hoch» oder «kritisch» meldet, DANN SOLL er rot enden
   und über `ci-fehler.yml` ein Issue erzeugen; das Issue nennt Paket, Version und Kennung der Schwachstelle, keine
   Inhalte. Nachweis: Dokument (verlinkter Lauf).
   **Geändert 07.12.2026 (Entscheid Fabian, PR #1009):** Für die gebauten Images gilt das nur für Schwachstellen, für
   die es in derselben Version des Ökosystems (z. B. «Debian:13») eine Korrektur gibt. Schwachstellen ohne Korrektur
   zählt der Lauf je Stufe, ohne rot zu enden; sie werden im Befundprozess (Requirement 7) bewertet. Für die
   Abhängigkeiten bleibt es bei «hoch» oder «kritisch». Das Issue nennt, weil das Repository öffentlich ist, nur die
   Zählungen und den Lauf; Paket, Version und Kennung stehen nur in der privaten Befundliste (E8, Entscheid Fabian
   07.12.2026).
   **Entscheid Fabian 20.12.2026:** Die private Annahme einer Meldung filtert sie nicht aus dem Lauf. «Hoch» und
   «kritisch» mit verfügbarer Korrektur machen den Lauf weiterhin rot; die bestehende Regel für Abhängigkeiten bleibt
   unverändert.
6. Dependabot SOLL zusätzlich Composer (`wordpress/urinet-archiv-plugin/`) und die Python-Abhängigkeiten unter `tools/`
   abdecken. Nachweis: Dokument.

### Requirement 5: Dynamische Prüfung
**User Story:** Als Fabian möchte ich das laufende Archiv angegriffen sehen, ohne dass die VPS oder fremde Dienste
Schaden nehmen.

#### Acceptance Criteria
1. Das Review SOLL das Archiv im isolierten lokalen Teststack mit einer ZAP-Baseline und einem angemeldeten Scan der API
   je Rolle prüfen; aktive Scans laufen ausschliesslich lokal (Entscheid Fabian 07.12.2026, E5). Nachweis: Dokument
   (`docs/sicherheit/review-2026-12.md`, Abschnitt «Dynamische Prüfung»).
2. Das Review SOLL die Missbrauchsfälle aus dem Bedrohungsmodell als automatische Tests nachstellen, mindestens: fremde
   und unbekannte IDs je Mandant und Rolle, Zugriff mit zu tiefer Rolle oder Vertraulichkeit, präparierte Dateien
   (übergrosse, verschachtelte, falsch deklarierte), Dokumenttext mit Anweisungen an das Sprachmodell. Die Liste der
   Tests steht im Bericht. Nachweis: Dokument.
3. Gegen Stufe A bzw. Staging SOLL nur Fabian prüfen, mit einer passiven ZAP-Baseline nach
   `docs/betrieb/zap-baseline-staging.md` in einem Wartungsfenster (Entscheid Fabian 07.12.2026, E5). Nachweis: manuell
   [Fabian].
4. Prüfungen der KI-Funktionen SOLLEN gegen WireMock laufen und, wo das Verhalten des echten Modells zählt, gegen
   Infomaniak mit synthetischen Belegen; nie gegen andere Anbieter und nie mit dem lokalen Modell als Nachweis (tech.md,
   Regel 6). Nachweis: Dokument.

### Requirement 6: Prüfung im Betrieb
**User Story:** Als Fabian möchte ich eine Liste, mit der ich VPS und Infra-Repo selbst prüfe, weil kein Agent dort
Zugriff hat.

#### Acceptance Criteria
1. Das Repository SOLL unter `docs/sicherheit/pruefliste-betrieb.md` eine Prüfliste enthalten mit je Punkt: was zu prüfen
   ist, womit (Befehl oder Ansicht), erwartetes Ergebnis und Feld für das Resultat; Fabian führt sie auf der VPS, im
   Infra-Repo und gegen Staging aus (Entscheid Fabian 07.12.2026, E6). Nachweis: manuell [Fabian] (ausgefüllte
   Prüfliste).
2. Die Prüfliste und der Bericht SOLLEN keine Betriebswerte (Hostnamen, Adressen, Schlüssel, Kapazitäten) enthalten; aus
   einer Agenten-Sitzung erfolgt kein Zugriff auf Server oder Secrets. Nachweis: Dokument.

### Requirement 7: Befunde
**User Story:** Als Fabian möchte ich jeden Befund einheitlich bewertet, nachgestellt, behoben und nachgeprüft haben.

#### Acceptance Criteria
1. Jeder Befund SOLL in der privaten Befundliste stehen mit Kennung `SR-<Bereich>-<Nr.>`, Titel, Stufe, betroffener
   Stelle (Datei und Methode), Angriffsweg, Nachweis (Test oder Schritte), Empfehlung und Status (`offen`, `in Arbeit`,
   `behoben`, `nachgeprüft`, `angenommen`); Bericht, Aufgaben, PRs, Commits und `docs/qa-backlog.md` im öffentlichen
   Repo führen je Befund nur Kennung, Prüfbereich, Stufe, Status und ASVS-Kapitel, eine Beschreibung ohne
   Angriffsdetails erst nach der Behebung (Entscheid Fabian 07.12.2026, E8). Nachweis: Dokument
   (`docs/sicherheit/review-2026-12.md`, Abschnitte «Vorlage eines Befunds» und «Befundliste»).
2. Die Stufe SOLL sich nach Wirkung und Ausnutzbarkeit richten: `kritisch` (ohne besondere Rechte Zugriff über Mandanten
   hinweg, Lesen von `PERSONAL`, Verändern archivierter Dateien oder Abfluss eines Schlüssels), `hoch` (dasselbe mit
   einem gültigen Konto oder Schlüssel; Umgehen von Protokoll oder Sperre; Codeausführung im Worker), `mittel` (nur
   unter Zusatzbedingungen ausnutzbar, begrenzter Schaden), `tief` (Härtung, geringe Wirkung), `Hinweis` (kein Risiko).
   Im Zweifel gilt die höhere Stufe; senken kann sie nur Fabian mit Begründung. Nachweis: Dokument
   (`docs/sicherheit/review-2026-12.md`, Abschnitt «Stufen»).
3. Zu jedem bestätigten Befund ab Stufe `mittel` SOLL ein automatischer Test den Befund nachstellen, bevor er behoben
   wird, und danach als Regressionstest im Repo bleiben; in das öffentliche Repo kommt er erst zusammen mit der
   Behebung (Entscheid Fabian 07.12.2026, E8); der Test gehört zur Spec, deren Anforderung verletzt ist, und
   trägt deren Tags. Ist kein automatischer Test möglich, nennt der Befund den Grund und die manuellen Schritte.
   Nachweis: Dokument (Verweis je Befund).
4. Jede Behebung SOLL eine eigene Aufgabe in Welle 46 dieser Spec mit eigenem Branch und PR sein; der PR nennt die
   Kennung des Befunds. Nachweis: Dokument (`docs/sicherheit/review-2026-12.md`, Abschnitt «Weg eines Befunds»; Aufgaben
   in Welle 46).
5. Jede Behebung ab Stufe `mittel` SOLL der Agent nachprüfen, der sie nicht geschrieben hat; erst danach wechselt der
   Status auf `nachgeprüft`. Nachweis: Dokument.
6. Ein Befund SOLL nur durch Fabian als Restrisiko angenommen werden, mit Datum und Begründung im Bericht.
   Nachweis: manuell [Fabian].
7. FALLS eine Behebung eine Anforderung, Rechte oder Produktverhalten ändert, DANN SOLL der PR die Änderung ausdrücklich
   ausweisen und unter «Offen für Fabian» führen. Nachweis: Dokument (`docs/sicherheit/review-2026-12.md`,
   Abschnitt «Weg eines Befunds»; PR-Text der Behebung).
8. Befunde, Tests und PR-Texte SOLLEN keine Werte echter Belege und keine Angaben zum Prüfteil des Golden-Datensatzes
   enthalten; präparierte Testdateien sind selbst erzeugt. Nachweis: Dokument (`docs/sicherheit/review-2026-12.md`,
   Abschnitt «Leitplanken»).
9. Befunde der Stufe `tief` und Hinweise, die nicht sofort behoben werden, SOLLEN in `docs/qa-backlog.md` stehen.
   Nachweis: Dokument (`docs/sicherheit/review-2026-12.md`, Abschnitt «Weg eines Befunds»; `docs/qa-backlog.md`).

### Requirement 8: Bericht, Abnahme und Gate
**User Story:** Als Fabian möchte ich ein klares Ergebnis, das über den Start mit echten Belegen mitentscheidet.

#### Acceptance Criteria
1. Das Repository SOLL unter `docs/sicherheit/review-2026-12.md` den Bericht enthalten mit Zusammenfassung, Quellstand,
   Befundliste, Abdeckungsnotizen, ASVS-Zuordnung, Liste der Angriffs-Tests, angenommenen Restrisiken und einer
   Empfehlung für das Go/No-go. Nachweis: Dokument.
2. Das Review der Priorität 1 SOLL als abgenommen gelten, wenn jeder Bereich der Priorität 1 eine Abdeckungsnotiz hat,
   die Prüfliste Betrieb ausgefüllt ist, kein Befund `kritisch` oder `hoch` offen ist, jeder Befund `mittel` nachgeprüft
   oder angenommen ist und Fabian den Bericht freigibt. Nachweis: manuell [Fabian].
3. Der erste echte Beleg SOLL erst nach der Abnahme nach 8.2 ins Archiv kommen; die Abnahme ist ein Punkt der
   Go/No-go-Checkliste `docs/betrieb/start-echtbelege.md` (Spec 01, Requirement 16.17, Aufgabe 31.8; Entscheid Fabian
   07.12.2026, E2). Nachweis: manuell [Fabian].
4. Die Bereiche der Priorität 2 (B10, öffentlicher Chat aus B7) SOLLEN vor dem Gate Phase 3 nach demselben Muster
   geprüft und abgenommen sein, B15 danach. Nachweis: manuell [Fabian].

### Requirement 9: Externer Penetrationstest
**User Story:** Als Fabian möchte ich vor dem öffentlichen Betrieb einen fremden Blick auf das Archiv, weil die Agenten
Code prüfen, den sie selbst geschrieben haben.

#### Acceptance Criteria
1. Vor dem Gate Phase 3 und nach der Abnahme nach 8.2 SOLL ein externer Penetrationstest stattfinden (Entscheid Fabian
   07.12.2026, E7). Anbieter, Umfang, Zielumgebung und Kosten: `[offen: Fabian wählt Anbieter und Umfang, Aufgabe
   45.4]`. Nachweis: manuell [Fabian].
2. Befunde des externen Tests SOLLEN nach Requirement 7 behandelt und im Bericht nachgetragen werden. Nachweis:
   Dokument.

### Requirement 10: Leitplanken des Reviews
**User Story:** Als Fabian möchte ich, dass das Review selbst kein Risiko für Daten, Server oder Dritte ist.

#### Acceptance Criteria
1. Die Review-Aufgaben der Wellen 42 bis 45 SOLLEN nur Dokumente, Tests, das Inventar und CI-Prüfungen ändern, kein
   Produktverhalten; Behebungen laufen nach 7.4. Nachweis: Dokument (`docs/sicherheit/review-2026-12.md`,
   Abschnitt «Leitplanken»).
2. Das Review SOLL keine Dienste Dritter angreifen (Infomaniak, Hostpoint, Zeitstempeldienste, GitHub).
   Nachweis: Dokument (`docs/sicherheit/review-2026-12.md`, Abschnitt «Leitplanken»).
3. Das Review SOLL nur synthetische Daten verwenden. Nachweis: Dokument (`docs/sicherheit/review-2026-12.md`, Abschnitt
   «Leitplanken»).
4. Das Review SOLL die Git-Historie nicht nach Golden-Daten durchsuchen (`CLAUDE.md`, Arbeitsweise, Punkt 9); der
   Secret-Scan mit gitleaks läuft unverändert. Nachweis: Dokument (`docs/sicherheit/review-2026-12.md`, Abschnitt
   «Leitplanken»).

## Rückverfolgung Auftrag → Spec
| Konzept vom 07.12.2026 und Entscheide | Requirement |
| --- | --- |
| Ziel, Umfang, Abgrenzung; Bedrohungsmodell | 1 |
| Inventar «Endpunkt × Recht × Vertraulichkeit × Test» | 2 |
| 18 Prüfbereiche mit Priorität, Abdeckungsnotiz, Zweitlesung | 3 |
| Methoden: statische Analyse, Abhängigkeiten, Images, SBOM (E4) | 4 |
| Dynamische Prüfung lokal und gegen Staging (E5) | 5 |
| Prüfung von VPS und Infra-Repo per Prüfliste (E6) | 6 |
| Befunde: Stufen, Form, Weg | 7 |
| Lieferobjekte, Abnahme, Bedingung für das Go/No-go (E2) | 8 |
| Externer Penetrationstest (E7) | 9 |
| Leitplanken | 10 |
| Eigene Spec (E1), Massstab ASVS 5.0 Level 2 (E3) | diese Spec; 1.2 |
