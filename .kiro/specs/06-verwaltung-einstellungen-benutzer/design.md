# Design Document — 06 Einstellungen, Benutzer und Berechtigungen verwalten

## Overview
Der Inhaber eines Mandanten pflegt in der Web-App (1) die Einstellungen seines Mandanten, (2) seine Benutzer und (3) deren
Rollen. Dieses Design legt fest, **wo jede Einstellung lebt** (drei Klassen), **wie die Benutzerverwaltung an Keycloak
angebunden ist** (Admin-REST-API mit eigenem, eng geschnittenem Dienstkonto; ADR-015) und **welche Regeln** verhindern, dass
daraus ein Weg für Rechteausweitung, Mandantenüberschreitung oder Kontoübernahme wird. Alles Bestehende bleibt massgebend:
Rollen und Rechtematrix (Spec 01, 2.2 und 2.6), Mandant nur aus dem Token (Regel 1), Protokolle anfügend (Regel 4),
Konfiguration je Mandant mit Versionen (Spec 05), Benutzerverzeichnis (Spec 01, 10.10).

Warum eine neue Spec und nicht eine Erweiterung von Spec 05: Spec 05 regelt die *fachliche Ordnung* eines Mandanten
(Dokumentarten, Klassifikationen, Regeln); Benutzer und Rollen sind Identität und Sicherheit, hängen an Keycloak und an
einem eigenen Bedrohungsmodell und haben keine Konfigurationsversionen. Gemeinsam ist nur die Mechanik der
Einstellungen (Abschnitt `einstellungen` der Konfiguration); die steht in Spec 05 und wird hier nur erweitert, nicht
nachgebaut. Spec 05 erhält dafür Verweise (Folgeänderungen), keinen Umbau.

## Architektur und Entscheid (ADR-015)
```mermaid
flowchart LR
  PWA[Web-App /verwaltung/…] -->|Bearer, Mandant aus Token| API[Archiv-API\nbenutzer/ + konfiguration/]
  API -->|Abschnitt einstellungen,\nVersionen, Protokoll| DB[(PostgreSQL\nSchema m_code)]
  API -->|Client-Credentials,\ninterner Alias\nZeitgrenze 5 s| KC[Keycloak\nRealm urinet-archiv]
  KC -->|Einmal-Link per E-Mail| MAIL[(SMTP)]
  BET[Betreiber\nAdmin-Kommando] -->|dasselbe Dienstkonto| KC
  USER[Eingeladene Person] -->|Link, Passwort, TOTP| KC
```
Keycloak bleibt Identitätsquelle (Benutzer, Zugangsdaten, TOTP, Rollen, Attribut `mandant`). Das Archiv ruft die
Admin-API nur über den Client `archiv-verwaltung` auf; die Mandantentrennung erzwingt das Archiv, indem es den Mandanten
aus dem Token nimmt und jeden Zielbenutzer vor jeder Aktion auf `mandant` prüft.

### Verglichene Alternativen
| Option | Vorteile | Nachteile | Entscheid |
| --- | --- | --- | --- |
| **A. Admin-REST-API mit eigenem Dienstkonto, Trennung im Archiv** | Keycloak bleibt Quelle (MFA, Passwort-Hashing, Einladung, Ereignisse); kein zweiter Identitätsspeicher; passt zum bestehenden Attribut `mandant`; kein Wegwerf-JVM mehr für Benutzer (spart bis 256 MiB Spitze auf Stufe A) | Das Dienstkonto kann technisch Benutzer **aller** Mandanten ändern; die Trennung hängt am Archiv-Code | **gewählt**, mit Härtung (Blast-Radius unten) |
| B. Keycloak «Organizations» je Mandant | eingebautes Mandantenmodell, Einladungsfluss, Anmeldung je Organisation | Admin-Rechte für Organisationen sind grob (voraussichtlich Realm-Ebene, in Aufgabe 19.1 zu prüfen); der Claim `mandant` (Regel 1) wird durch den Claim `organization` ersetzt, ein Benutzer kann in mehreren Organisationen sein (heute: genau ein Wert); Umbau von Realm, `AnmeldungMandantAdapter`, Tests und Spec 03, 2.3; zusätzliche Tabellen und Caches in Keycloak (400 MiB auf Stufe A) | abgelehnt; erneut prüfen ab drei Mandanten oder mit mandantenspezifischen Identity Providers |
| C. Gruppe je Mandant, Zugriff über feingranulare Admin-Rechte (FGAP v2) | Keycloak erzwingt die Trennung selbst, wenn ein Dienstkonto je Mandant besteht | Zweite Wahrheit neben dem Attribut `mandant` (Gruppe und Attribut können auseinanderlaufen); ein Dienstkonto je Mandant widerspricht Spec 03, 2.3 (keine mandantenspezifischen Clients) und vervielfacht Secrets; FGAP v2 ist komplex im Betrieb | abgelehnt; FGAP v2 nur als Härtung für die Rollenzuweisung (unten) |
| D. Nur Betreiber (heute: `kcadm.sh`) | kein neues Dienstkonto, kein neuer Angriffsweg | Betreiber als Engpass, Passwort im Terminal, kein Protokoll im Archiv, Fehlerrisiko von Hand | bleibt als Notfallweg und für den ersten Inhaber eines Mandanten |
| E. Admin-Konsole von Keycloak öffentlich, Inhaber als delegierter Admin | keine Eigenentwicklung | öffentliche Admin-Oberfläche (Spec 01 schliesst das aus), Inhaber erhält Realm-Rechte, kein Protokoll im Archiv, Mandantentrennung nur über FGAP | abgelehnt |
| F. Benutzerspeicher im Archiv (eigener Identity Provider) | volle Kontrolle | eigene Passwort-, MFA-, Reset-Logik; ADR-001 und Spec 01, 2.1 bleiben bei Keycloak | abgelehnt |

### Blast Radius: die Archiv-API wird kompromittiert
Wer die API übernimmt, hat die Datenbankrolle `archiv_app` (alle Mandanten-Schemas) und die S3-Schlüssel der Anwendung; die
Dokumente sind dann ohnehin lesbar. Das Dienstkonto fügt **neue** Möglichkeiten hinzu, die hier eingegrenzt werden:

| Möglichkeit mit dem Dienstkonto | Eingrenzung | Restrisiko |
| --- | --- | --- |
| Passkey unbemerkt einem fremden Gerät hinzufügen (z. B. für den Step-up der API-Tokens) | Alarm-Mail je neu eingerichtetem Passkey (6.7, Entscheid Fabian 23.12.2026), Takt der Überwachung (Standard 15 Minuten); Entfernen in der Verwaltung | Einrichtung bleibt bis zum nächsten Takt unbemerkt |
| Benutzer anlegen, auch mit Rolle `inhaber`, in jedem Mandanten | nur `manage-users`; Alarm bei jeder Vergabe von `inhaber` (6.7); täglicher Abgleich meldet jede Rolle `inhaber` ohne Vorgang im Protokoll (6.5); Keycloak-Admin-Ereignisse als zweite Spur (6.9) | Einbruch bleibt bis zum Alarm unbemerkt (höchstens Minuten bis 24 h) |
| Passwörter setzen, Zugangsdaten zurücksetzen, Benutzer übernehmen | das Archiv ruft `reset-password` nie auf (ArchUnit); technisch erlaubt `manage-users` es dennoch; Ereignisse (Admin-Ereignisse) und Abgleich erfassen Änderungen von Zugangsdaten | wie oben |
| Realm, Clients, Identity Provider, Authentifizierungsflüsse, Redirect-URIs ändern | **nicht möglich**: Dienstkonto ohne `manage-realm`, `manage-clients`, `manage-identity-providers`, `manage-authorization`, `realm-admin`; kein Zugang zum Realm `master` | keines |
| Sich selbst oder anderen Realm-Admin-Rechte geben | Rollenzuweisung (Realm-Rollen) auf die vier Archiv-Rollen begrenzen: Das Archiv sendet nur diese; Härtung mit feingranularen Admin-Rechten (FGAP v2, Recht `map-roles` nur auf diese vier Rollen), in Aufgabe 19.1 gegen Keycloak 26.8.2 zu prüfen (Ergebnis: FGAP begrenzt die Zuweisung nicht, solange `manage-users` gehalten wird, siehe «Umsetzung 19.1» und Open Points) | ohne FGAP v2: Archiv-Code ist die einzige Sperre, und das gilt derzeit auch mit FGAP v2 |
| Benutzer massenhaft löschen oder sperren (Verfügbarkeit) | Raten, Höchstzahl, Alarm (6.6, 6.7); Notfallweg Betreiber; Sicherung enthält die Keycloak-Datenbank (Spec 01, Plattform und Betrieb) | Wiederherstellung aus der Sicherung nötig |
| Geheimnis des Dienstkontos entwenden | nur Datei `/run/secrets/keycloak_verwaltung_secret`, kein Umgebungswert, nie im Log; Rotation über den definierten Weg (19.3, 21.5); Admin-API nur im internen Netz erreichbar, nicht öffentlich | wer den Container übernimmt, hat das Geheimnis |

Fazit: Der Zugewinn eines Angreifers ist begrenzt auf Persistenz und Sperren im Realm der Archiv-Benutzer. Der Betreiber
behält den Keycloak-Admin (Realm `master`, nur intern) als Notfallweg. Eine Härtung durch Signatur statt Secret
(`private_key_jwt`) bleibt eine spätere Option, solange die Secret-Datei-Konvention gilt.

### Speicherbedarf auf Stufe A
Keycloak läuft dort mit `mem_limit` 400 MiB und `-Xmx96m`. Option A belastet es nur durch einzelne Admin-Aufrufe
(Seiten von höchstens 50 Benutzern, höchstens 2 gleichzeitig). Die Anbindung im API-Container nutzt den JDK-HTTP-Client
und Jackson ohne Keycloak-Bibliothek (Heap-Zuwachs höchstens 4 MiB, Requirement 5.10). Die Wegwerf-Container mit
`kcadm.sh` (256 MiB) entfallen für Benutzer; das senkt die Spitze der VPS. Option B bräuchte zusätzliche Caches und
Tabellen in Keycloak, Option C je Mandant ein Dienstkonto samt Token-Caches; beides ohne Nutzen für zwei Mandanten.

## Inventar der Einstellungen
Stand: `application.properties` (Präfixe `archiv.*`), Umgebung und Compose, Konfiguration je Mandant (Spec 05),
`wissens_einstellung` (Spec 04), `public.mandant` und `public.mandant_budget` (Spec 01 und 03). Klassen: **(a)** im
Betrieb in der App änderbar, je Mandant, mit Versionen, Prüfung und Protokoll; **(b)** nur über Deployment oder
Konfigurationsdatei; **(c)** Geheimnis. `EinstellungsInventarTest` (Requirement 1.1) prüft die Präfixe dieser Tabelle gegen
`application.properties` und direkte `@ConfigProperty`-Injektionen im Backend; ausserdem meldet der Test
Inventareinträge ohne passenden Schlüssel im Code und nicht zugeordnete Konfigurationsverweise in `docs/` und den
Design-Dateien. Die begründeten Ausnahmen sind nicht als Backend-Einstellungen verwendete Hostnamen, Dateinamen,
Browser-Schlüssel, der separate Infomaniak-Spike und der historische TSA-Schlüssel. Testprofil-spezifische Werte bleiben
ausgenommen. Einzelne Schlüssel in Klasse (a) gehen einem allgemeineren Präfix in Klasse (b) vor.

### Klasse (a): in der App änderbar (Einstellungskatalog)
| Einstellung | Heute | Grenzen und Standard | riskant | Recht | Begründung der Klasse |
| --- | --- | --- | --- | --- | --- |
| `geschaeftsjahrEnde` | `public.mandant`, Spec 05 | gültiges Datum `MM-TT`, Standard `12-31` | ja | A20 | betrifft nur den Mandanten; wirkt auf Fristen künftiger Bestätigungen, nicht auf Sperren (Regel 2); schon Teil der Konfiguration (Spec 05, 1.1) |
| `kennungen.uid`, `kennungen.ibans` | `public.mandant`, Spec 05 | UID im Format der UID-Nummer, höchstens 20 IBAN, Standard leer | nein | A20 | prägt den KI-Prompt über Hinweise; Personenbezug minimal; im Protokoll nur «geändert» (Spec 05, 1.3) |
| `branding.name` | `archiv.branding.mandanten.<code>.name` | 1 bis 60 Zeichen, ohne Steuerzeichen und Markup, Standard der Instanz | nein | A20 | nur Darstellung; **nicht** `public.mandant.name` (geht in den Prompt, an Gate 0 gebunden, bleibt (b)) |
| `branding.primaerfarbe` | `archiv.branding.mandanten.<code>.primaerfarbe` | `#rrggbb`, Kontrast zu `#05070c` mindestens 4.5:1, Standard `#eeb111` | nein | A20 | nur Darstellung; die bestehende Branding-Prüfung (`BrandingPruefung`) bleibt |
| `chat.aufbewahrungMonate` | `archiv.chat.aufbewahrung` (`P12M`, alle Mandanten) | ganze Zahl 1 bis 60, Standard 12 | ja, wenn kürzer | A20 | Datenschutz je Mandant (Fragen im internen Chat); eigene Daten des Mandanten |
| `webseitenChat.aufbewahrungTage` | `archiv.mandant.<code>.chat-aufbewahrung-tage`, Standard `archiv.webseite.chat.aufbewahrung-tage` | ganze Zahl 1 bis 365, Standard 90 (`vhf-gsk` 30, Spec 03, 6.5) | ja, wenn kürzer | A20 | Datenschutz je Mandant; Grenzen schon in Spec 03 |
| `wissen.budgetTokens` | `wissens_einstellung`, `archiv.wissen.budget-tokens` | 10'000 bis 5'000'000, Standard 600'000 | nein | A19 | Budget je Ingest des Mandanten; Obergrenze schützt die Kosten |
| `wissen.lintBudgetTokens` | `wissens_einstellung`, `archiv.wissen.lint-budget-tokens` | 10'000 bis 1'000'000, Standard 100'000 | nein | A19 | wie oben |
| `wissen.monatsbudgetTokens` | `wissens_einstellung`, `archiv.wissen.monatsbudget-tokens` | 100'000 bis 20'000'000, Standard 1'000'000 | ja, wenn über dem Doppelten des Standards | A19 | Kosten des Betreibers; Erhöhung braucht Bestätigung |
| `wissen.lintZeitplan` | `wissens_einstellung`, `archiv.wissen.lint-zeitplan` | Wochentag und Stunde (0 bis 23), Standard Sonntag 04:00 (Europe/Zurich) | nein | A19 | Zeitpunkt, keine Last-Grenze; freier Cron-Text bleibt (b), damit kein Mandant die Instanz mit Aufträgen belegt |
| `stapel.leerSchwelleProzent` | `konfiguration_version.inhalt.einstellungen` (Spec 05) | 0.1 bis 3 Prozent, Standard 0.5 Prozent | nein | A20 | steuert je Mandant die Leerseiten-Schwelle; wirksam bei der nächsten Seitenanalyse |
| `erstklassifizierung.modus` | `konfiguration_version.inhalt.einstellungen` (Spec 05) | `online` oder `lokal-zuerst`, Standard `online` | nein | A20 | entscheidet je Mandant, ob neue Dokumente automatisch online einen Vorschlag erhalten oder lokal bereitgestellt werden (Spec 09, Req 18; OD-L1) |
| Dokumentarten, Klassifikationen, Regeln, KI-Texte | Spec 05 | wie Spec 05 | wie Spec 05 | A11 | schon eigene Mechanik in Spec 05; die Seite verweist nur dorthin |

### Klasse (b): nur über Deployment oder Konfiguration
| Einstellung (Präfix) | Wo | Begründung |
| --- | --- | --- |
| `archiv.rolle`, `archiv.stufe`, `archiv.db.*`, `archiv.secrets.*`, `quarkus.*` | `application.properties`, Compose | bestimmen die Laufart und den Start; ein Fehler legt die Instanz still |
| JVM-Optionen, `mem_limit`, `cpus`, Traefik-Labels und Raten je Quelladresse, Netze | Compose, Infra-Repo | Speicherbudget der Stufen A und B; gilt für alle Mandanten gemeinsam |
| `ARCHIV_SFTP_MAX_SITZUNGEN_PRO_STUNDE` | Compose (`sftp`) | erfolgreiche SFTP-Sitzungen je Benutzer und gleitender Stunde; Standard 60, gemeinsam für alle Mandanten |
| `archiv.ablage.*` (Bucket-Präfix, Sperrmodus, URL-Gültigkeit, Stub) | Konfiguration | Unveränderbarkeit nach GeBüV (ADR-007); darf kein Mandant lockern |
| `archiv.zugang.*` | `application.properties` | Betreiberzuordnung der globalen Zugangseinstellung; instanzweite Konfiguration |
| `archiv.ki.*` (Basis-URL, Produkt-ID, Modelle, Reranker, Chat-Runden, Temperatur, Zeitgrenzen, Stubs) | Konfiguration | Datenstandort (Regel 6), Gate 0 und Golden-Lauf (Modellwechsel braucht neuen Lauf), Kosten |
| `archiv.steuer.nachlauf.monatsbudget-tokens` | Konfiguration | Instanzweite Budgetgrenze für den KI-Nachlauf je Mandant; Standard 0 sperrt den Nachlauf |
| `archiv.steuer.mappe.*` | Konfiguration | Instanzweite Dokument-, Seiten- und Grössengrenzen der asynchronen Steuer-PDF-Mappe |
| `archiv.tsa.*`, `archiv.manifest.*`, `archiv.prueflauf.*` | Konfiguration | Nachweis nach GeBüV, gemeinsame Dienste |
| `archiv.worker.*`, `archiv.auftrag.*` (Zeitgrenzen), `archiv.stapel.trennung.*` (Zeitgrenzen der Trennung), `archiv.stapel.seitenanalyse.*` (Seiten- und Zeitgrenzen für Scan-Prüfung, Analyse und Vorschau), `archiv.ocr.*`, `archiv.arbeit.*`, `archiv.klassifizierung.*` (Abfrageintervall, temporärer Arbeitsbereich und Abholungen je Minute der lokalen Erstklassifizierung), `archiv.qr-empfaenger.*` (temporärer Arbeitsbereich des Kommandos `qr-empfaenger nachtragen`), `archiv.upload.*`, `archiv.import.*`, `archiv.restore.*`, `archiv.http.*`, `archiv.suche.*`, `archiv.export.*`, `archiv.abgleich.*`, `archiv.dokumentart.*` (Zeitgrenzen) | Konfiguration | Ressourcen und Schutz der Instanz (Speicherbudget, Zeitgrenzen); wirken auf alle Mandanten |
| `archiv.upload.grenzen.*` | `application.properties` | Upload-Anfragen und Gesamtkörper je verifizierter Identität und Mandant begrenzen; instanzweit, nicht je Mandant änderbar. `anfragen-je-fenster`: 10, `import-anfragen-je-fenster`: 200 für Scope `import`; `bytes-je-fenster`: 1024 MB, `zeitfenster`: 1 Stunde. |
| `archiv.qualitaet.*` | Konfiguration | Instanzweite Option und Schwellen der Scanqualität (Spec 09, Req 13) |
| `archiv.api-token.*` (einschliesslich eigenem HMAC-Pepper aus `archiv_api_token_pepper`, Pflicht für API und Token-Kommandos, fail-closed beim Start), `archiv.kommando.api-token-aktiv` (Token-Nutzung in Kommandos), `archiv.webseite.*` (Grenzen je Schlüssel, Streams, Absender-Datei, Rotation) und `archiv.webseite.chat.*` (Raten, Plätze je Client, Mandant und insgesamt mit `gleichzeitig-je-client`, `gleichzeitig-je-mandant` und `gleichzeitig-gesamt`, Neuberechnung der Plätze mit `plaetze-takt`, Tokenbetrag je laufender Frage mit `reservierung-tokens`, Gespräche, Fenster) | Konfiguration und Betriebsdatei | Instanzweite Prüfung und Grenzen; ein Mandant darf seine eigene Grenze nicht anheben; Webseiten-Schlüssel legt und rotiert der Betreiber (Spec 03, 12.3). Für die Passkey-Anmeldung bei der Ausstellung gilt `archiv.api-token.passkey-gueltigkeit` (Standard fünf Minuten, höchstens 15 Minuten). Lese-Tokens verwenden für Prüfung und Fehlversuche je Quelle diese bestehenden Einstellungen; für ihre einjährige Höchstdauer gibt es keine zusätzliche Einstellung (Spec 15, 2.2). Ihre Grenzen je Token stehen unter eigenen Schlüsseln `archiv.api-token.lesen.*` (`anfragen-je-sekunde`, `anfragen-spitze`, `suche-je-sekunde`, `suche-spitze`, `max-tokens`, `streams-je-token`, `streams-gesamt`, `stream-leerlauf`, `stream-zeitlimit`; Startwerte wie die Webseiten-Lese-Schlüssel, Spec 15, Aufgabe 50.5, OD-12). |
| `archiv.lese-token.vertrauenswuerdige-proxies` | Konfiguration | SR-B16-03. |
| `archiv.kommando.nur-lesen` | kurzlebiges Admin-Kommando | unterdrückt schreibende Startarbeiten beim Mandanten-Bereitschaftscheck |
| `archiv.sicherung.registerabgleich.isoliert` | kurzlebiges Admin-Kommando | markiert den abgeschotteten Lauf des lokalen Registerabgleichs |
| `archiv.chat.*` (Raten je Benutzer, Gleichzeitigkeit, Aufräumzeit) | Konfiguration | Schutz der Instanz |
| `archiv.mail.*` (Postfach, Intervall, Ordner, Grössen, `archiv.mail.max-je-abruf`, `archiv.mail.quarantaene.max-je-abruf`, `archiv.mail.quarantaene.alarm-schwelle-prozent`, `archiv.mail.quarantaene.alarm-mindestmenge`, MIME-Tiefe, Zerlegungs- und HTML-Zeitgrenze) | Konfiguration | ein Postfach und ein Abrufer je Instanz (Spec 02); Mengenbegrenzung und Alarm des Eingangs (SR-B6-04, Spec 13) |
| `archiv.scan.*` (Verzeichnisse, Zuordnung, Takt, Ruhezeit, Grössengrenze, temporäre Namen, Fehlversuche bis Alarm, `archiv.scan.fehler.aufbewahrung`, `archiv.scan.platz.warnschwelle`, `archiv.scan.platz.hartschwelle`) | Konfiguration | Betreiberzuordnung und Schutz des gemeinsamen Scan-Eingangs (Spec 09); Platzprüfung und Aufbewahrung der Fehlerablage (SR-B6-04, Spec 13) |
| `archiv.mandant.geschaeftsjahr-folgt-belegdatum` | Konfiguration | Betreiberliste der Mandanten mit Geschäftsjahr nach Belegdatum, Standard `urinet` (Spec 09, 29.11) |
| `archiv.ueberwachung.*`, `archiv.oidc.waechter.*`, `archiv.oidc.jwks-bereitschaft.enabled`, `archiv.oidc.jwks-bereitschaft.zeitgrenze`, `archiv.oidc.public-issuer`, `archiv.kennzahlen.*`, `archiv.mandant.bericht.*` | Konfiguration | Betrieb und Alarmschwellen der Instanz |
| `archiv.last.histogramme` | Konfiguration, nur Messprojekt (Spec 01, 31.6) | feste HTTP-Ziel-Buckets der Leistungsmessung, standardmässig aus; keine Mandanteneinstellung |
| `archiv.vorschlag.datenbestand` | `application.properties` | Dev/Test lassen nur den ausdrücklich synthetischen Bestand zu; Standard `unbekannt`, keine Benutzereinstellung |
| `archiv.adresse`, `archiv.integration.*` | Konfiguration | Instanzweite Adresse und Integrationsadapter; keine Mandanten-Einstellung |
| `archiv.wissen.*` | Konfiguration | Instanzweite Modelle und technische Grenzen; die oben einzeln genannten Startwerte der Klasse (a) sind ausgenommen |
| `archiv.benachrichtigung.empfaenger.<code>` | Umgebung `ARCHIV_ALARM_EMPFAENGER_<CODE>` | E-Mail-Adressen sind Personendaten und gehören nicht in unveränderliche Konfigurationsversionen; Umleiten der Alarme wäre ein Missbrauchsweg (Entscheid Fabian offen, Open Points) |
| `archiv.branding.mandanten.<code>.domain`, `…logo-url` | Konfiguration, Traefik | Domain ist DNS und Router; eine fremde Logo-URL wäre ein Tracking- und Phishing-Weg |
| `archiv.mandant.<code>.fristen.*`, `archiv.mandant.<code>.kennzahl.*`, `archiv.mandant.<code>.chat-hinweis` | Konfiguration | fachliche Werte und Hinweise; nicht Bestandteil des Einstellungskatalogs dieser Spec |
| `archiv.provisionierung.mandanten.<code>.verwaltungs-rollen` | Konfiguration | Rollensatz für einen neu angelegten Mandanten; wird vor der Provisionierung validiert und nicht über die Oberfläche geändert |
| `public.mandant.name`, `public.mandant.verwaltung_rollen`, `public.mandant_budget` (Monatsbudget öffentlicher Chat) | Datenbank, Admin-Kommando | Name geht in den Prompt (Gate 0); Rollensatz und Kostenhoheit gehören dem Betreiber; die Oberfläche zeigt Budget und Verbrauch nur lesend |
| `ki_freigegeben` | Admin-Kommando (Spec 05, 8.4) | gebunden an die Abnahme; nie über die Oberfläche |
| Rollen und Rechtematrix | Code (`Rechtematrix`) | Quelle der Wahrheit; Änderung ist ein Release mit Test |
| Realm-Konfiguration von Keycloak (Flows, TOTP, Passwort-Richtlinie, Clients, SMTP) | Realm-Export, `kcadm.sh` | Sicherheit des Zugangs; nur Betreiber |
| `archiv.verwaltung.*` (Zeitgrenzen, Raten, Gültigkeiten, Höchstzahl) | Konfiguration | Schutz vor Missbrauch der Verwaltung selbst (Tabelle unten) |

### Klasse (c): Geheimnisse (nie in der Oberfläche)
| Geheimnis | Datei unter `/run/secrets/` | Rotation |
| --- | --- | --- |
| Datenbank (`archiv_db_*`, `keycloak_db`), Keycloak-Admin (`keycloak_admin`) | siehe Spec 01 | GitHub-Secret, Deploy; Notfallunterlagen |
| S3-App-Schlüssel (`s3_app_zugang_*`) | Spec 01 | neuer Schlüssel im Projekt, GitHub-Secret, Deploy |
| KI-Token (`infomaniak_ai_token`), Zeitstempel (`tsa_zugang`) | Spec 01 | wie oben |
| Manifest-Schlüssel (`archiv_manifest_key`), Datenschlüssel (`archiv_data_key`) | Spec 01 | nur mit Plan (Schlüsselwechsel des Manifests, Neuverschlüsselung) |
| Postfach (`archiv_smtp_passwort`), SMTP von Keycloak (`keycloak_smtp_passwort`, neu) | Spec 01, diese Spec | Passwort im Postfach ändern, GitHub-Secret, Deploy |
| Google (`google_client_secret`) | Spec 01, O.8 | wie oben |
| **Dienstkonto (`keycloak_verwaltung_secret`, neu)** | diese Spec | Keycloak erzeugt ein neues Client-Secret (`kcadm.sh` im Wegwerf-Container), GitHub-Secret `KEYCLOAK_VERWALTUNG_SECRET`, Deploy; danach altes ungültig; Ablauf in `docs/` (Aufgabe 21.5); Keycloak kann zwei Secrets mit Überlappung führen (Secret-Rotation, in 19.1 prüfen) |
| API-Tokens, Webseiten-Schlüssel | nur Hash in der Datenbank; HMAC-Pepper als GitHub-Secret `ARCHIV_API_TOKEN_PEPPER`, Secret-Datei `archiv_api_token_pepper` (Spec 01, 2.5) | widerrufen und neu ausstellen (A14, Betreiber-Kommando); Pepper-Wechsel macht gespeicherte HMAC-Prüfwerte unprüfbar, alle Schlüssel neu ausstellen |
Die Oberfläche zeigt für kein Geheimnis einen Status; das Fehlen meldet nur die Startprüfung.

## Components and Interfaces
```
backend/src/main/java/ch/urinet/archiv/
  benutzer/                      (neu, hexagonal)
    domain/      Benutzer, Benutzerstatus, Vorgang, Antrag
    application/ BenutzerEinladen, BenutzerAbgleichen, VerwaltungVorgang und weitere Use Cases
    adapter/in/rest/   BenutzerResource (einschliesslich Anträgen), RollenResource
    adapter/in/kommando/ InhaberEinladenKommando, BenutzerAbgleichenKommando   (Admin-Kommando, Spec 01, 1.3)
    adapter/out/keycloak/ KeycloakAdminAdapter (Port IdentitaetsDienst)
    adapter/out/persistence/ JdbcBenutzerStatus, JdbcVerwaltungAntrag, JdbcVorgangssperre
  konfiguration/                 (Spec 05, hier erweitert)
    domain/      Einstellungskatalog, Einstellung (Typ, Grenzen, Standard, Risiko, Recht), Auswirkung
    application/ EinstellungenVerwaltung (lesen, vorschau, aendern, zuruecksetzen)
    adapter/in/rest/ MandantEinstellungenResource (erweitert)
  sicherheit/                    (Spec 01, hier erweitert)
    domain/Rechtematrix, Aktion (A20–A23), RechteUebersicht, Vergaberegeln
    adapter/in/rest/ ZugangFilter (+ Token-Widerruf, Step-up), SicherheitsHeader
    adapter/out/persistence/ JdbcTokenWiderruf
```
- `Vergaberegeln` bleibt bei `sicherheit.domain`, weil es die vorhandene Rolle und Rechtematrix direkt nutzt; so entsteht
  weder eine Abhängigkeit von `benutzer.domain` nach `sicherheit.domain` noch eine zweite Rangfolgen-Implementierung.
- **Port `IdentitaetsDienst`** (`benutzer/application`, driven): `benutzerSuchen(mandant, q, seite)`, `benutzerLesen(id)`,
  `anlegen(Benutzer, rolle)`, `aktualisieren(id, Aenderung)`, `rolleSetzen(id, rolle)`, `aktivieren(id, boolean)`,
  `einladen(id, aktionen, gueltigkeit)`, `sitzungenBeenden(id)`, `otpEntfernen(id)`, `sperreAufheben(id)`,
  `googleLoesen(id)`, `loeschen(id)`, `inhaberZaehlen(mandant)`. Ein Dev-Stub (Speicher) für Tests ohne Keycloak; der
  Adapter hat eine **Positivliste** der Aufrufe (Pfad und Methode); `KeycloakAdminPositivlisteTest` bricht ab bei jedem
  anderen Pfad, insbesondere `reset-password`, `impersonation`, `/clients`, `/identity-provider`, `/authentication`,
  `/components`, `/partial-import`, Rollen-Definitionen und `client-secret`.
- **Aufrufe an Keycloak** (Realm `urinet-archiv`): `POST /protocol/openid-connect/token` (Client-Credentials, Token bis
  30 Sekunden vor Ablauf wiederverwendet, ein Abruf gleichzeitig); `GET /admin/realms/…/users?q=mandant:<m>&max=50`,
  `GET/POST/PUT/DELETE …/users[/{id}]`, `GET/POST/DELETE …/users/{id}/role-mappings/realm`,
  `GET …/users/{id}/role-mappings/realm/available` (Zielrolle benutzerbezogen auflösen; kein Lesezugriff auf globale
  Rollendefinitionen nötig), `GET …/roles/{rolle}/users?briefRepresentation=false` (ohne den Parameter fehlen `attributes`; fehlt das Feld trotzdem, wird der Benutzer einzeln gelesen),
  `PUT …/users/{id}/execute-actions-email?lifespan=&client_id=&redirect_uri=`, `POST …/users/{id}/logout`,
  `GET/DELETE …/users/{id}/credentials[/{credId}]` (nur Typ `otp`), `GET …/users/{id}/federated-identity` (Liste, Filter auf `identityProvider = google`; unter `…/federated-identity/google` kennt Keycloak nur POST und DELETE), `DELETE …/users/{id}/federated-identity/google`,
  `GET/DELETE …/attack-detection/brute-force/users/{id}` (GET für die Anzeige und die Prüfung vor dem Entsperren;
  aus der Antwort wird nur `disabled` verwendet, keine IP protokolliert). Interne Adresse und Aussteller des Tokens sind in Aufgabe 19.1 zu
  prüfen (`KC_HOSTNAME` zeigt auf die öffentliche Adresse; für den internen Weg nötigenfalls
  `KC_HOSTNAME_BACKCHANNEL_DYNAMIC`).
- **Zeitgrenzen** (`archiv.verwaltung.keycloak.*`, Klasse (b)): Verbindung 2 s, Anfrage 5 s; zwei gleichzeitige Aufrufe
  (`Semaphore`, Wartezeit 200 ms, sonst 503 `UEBERLASTET`); Schreibaufrufe nie wiederholt; Leseaufrufe höchstens einmal nach
  200 ms; Schutzschalter nach 3 Fehlern in Folge innerhalb 30 s für 30 s (ohne Bibliothek, ein Zähler und ein Zeitstempel).
  Keine Ausnahme der Keycloak-Meldungen in Antworten oder Logs (Requirement 5.6).
  Präzisierung 13.12.2026: Bei abgelehnten 4xx-Antworten werden ausschliesslich die JSON-Textfelder `errorMessage`,
  `error_description` und `error` intern mit festen Mustern verglichen. Das Log enthält nur eine eigene Kategorie
  `REDIRECT_URI_UNGUELTIG`, `CLIENT_UNBEKANNT`, `EMAIL_FEHLT`, `MAILVERSAND_FEHLGESCHLAGEN` oder `SONSTIGE`;
  unbekanntes oder ungültiges JSON ergibt `SONSTIGE`. Kein Antworttext oder Fragment gelangt in Log oder Client-Antwort;
  die Kategorie selbst erscheint ebenfalls nicht in der Client-Antwort. Das Log nennt ausserdem Methode und
  Pfad-Schablone aus der Positivliste (nie den konkreten Pfad oder Query-Werte). Bei jedem Keycloak-Update sind die
  Positivliste, Pfad-Schablonen und bekannten Fehlermuster anhand der aktualisierten Version zu prüfen; die Version wird
  nicht protokolliert.
  Nachbesserung Review PR 348: Für den Schutzschalter zählen nur Transportfehler, Zeitüberschreitungen, 5xx und 401/403 des
  Dienstkontos; andere 4xx (400, 404, 405) zählen nicht. 409 wird als `IdentitaetsDienst.KonfliktException` weitergereicht;
  der Anlagevorgang bildet ihn nach geklärtem Fehlerabschluss neutral auf `BENUTZER_EXISTIERT` ab. Bei 401 wird der gecachte Token verworfen, ein lesender Aufruf wird genau
  einmal mit neuem Token wiederholt. Die Kompensation in `anlegen()` umgeht den Schutzschalter (Wartezeit 2 s auf einen
  Platz); bei einem Fehler nach der Anlage meldet der Adapter die Zielkennung und ob die Entfernung bestätigt wurde in
  `AnlageException`; scheitert die Kompensation, hängt er ihren Fehler als Suppressed an diese Ausnahme.
  `VerwaltungVorgang` übernimmt die gültige Zielkennung in den Fehlerabschluss; eine nicht bestätigte Entfernung oder
  ungültige Kennung bleibt `UNKLAR`, auch wenn der Aufrufer die Kompensation als geklärt meldet. Eine bestätigte
  Entfernung allein beweist noch nicht, dass keine verspätete externe Wirkung eintrifft.
  `benutzerZaehlen` zählt alle nicht gelöschten Benutzer des Mandanten, auch deaktivierte, und prüft das
  Mandantenattribut nach jeder Keycloak-Antwort; bei fehlenden Attributen liest es die Einzelangabe nach.
  `rolleSetzen` holt die Zielrolle zuerst,
  fügt sie hinzu und entfernt erst danach die übrigen Archiv-Rollen. `verbindungPruefen` erzwingt einen echten Tokenabruf.
  Pfadwerte `.` und `..` (und `%2e`) werden abgelehnt. Offen (Kann): `aktualisieren`/`aktivieren` lesen und schreiben die
  volle Darstellung (Lost Update); die Vorgangssperre (19.6) serialisiert die Aufrufer.
- **Detail-Health:** Prüfung `identitaetsdienst` (Token holbar, Dienstkonto gültig); sie beeinflusst die Readiness der API
  nicht (Requirement 5.8).

### Vorgänge und Protokoll (Absicht und Abschluss)
Ein Vorgang mit Wirkung in Keycloak lässt sich nicht in der Datenbank-Transaktion zurückrollen. Darum:
1. Anmeldung und Recht (A20 bis A23), bei geschützten Aktionen Step-up und gegebenenfalls `If-Match` prüfen.
   Formregeln und weitere Prüfungen hängen vom Vorgang ab; Ziel im Mandanten (404), Eskalationsschutz (403),
   Statusautomat und letzter Inhaber (409) werden vor der externen Wirkung geprüft.
2. Vorgangssperre des Mandanten holen (`public.verwaltung_vorgang`, ein Eintrag je Mandant, Ablauf nach 15 s); belegt:
   409 `STATUS_KONFLIKT`.
3. Unter der Sperre werden vorgangsspezifische Prüfungen vorgenommen oder wiederholt; Transaktion 1 prüft die Rate anhand des
   Protokolls und schreibt `phase=ANGEFRAGT` (mit `vorgangId`); Commit. Scheitert das Schreiben, wird Keycloak nicht
   schreibend aufgerufen (Spec 01, 10.8).
4. Aufrufe an Keycloak (mit Zeitgrenze); bei Fehler Kompensation (z. B. neu angelegten Benutzer entfernen).
5. Transaktion 2: Protokolleintrag `phase=ABGESCHLOSSEN` oder `FEHLGESCHLAGEN` (bzw. `UNKLAR`, wenn die Kompensation
   scheitert, ungewiss ist oder fehlt; `FEHLGESCHLAGEN` und `UNKLAR` tragen das `ziel` aus dem Ergebnis der Arbeit, bei
   der Anlage also den neuen Keycloak-`sub`), Benutzerverzeichnis (`ANLAGE`, `AUSTRITT`), `benutzer_status` und Antrag.
   Der Token-Widerruf wird in einer eigenen Transaktion gesetzt; der Zeitpunkt hängt vom Vorgang ab.
   Die Kompensation meldet `GEKLAERT` nur, wenn der Ausgangszustand wiederhergestellt ist und keine verspätete externe
   Wirkung mehr eintreffen kann. Nur dann wird `FEHLGESCHLAGEN` mit Freigabe der Sperre transaktional geschrieben;
   bei Ungewissheit, Fehler oder Fristablauf bleibt der Vorgang `UNKLAR` gesperrt.
6. Die Sperre nach eindeutigem Abschluss freigeben; eine vor externer Wirkung vorbereitete Sperre läuft nach 15 s ab.
   Entscheid Fabian 21.11.2026: Ein ungeklärter Vorgang (`UNKLAR`) hält die Sperre bis zum Abgleich (19.13) oder bis
   ein Admin ihn klärt; bei `UNKLAR` wird alarmiert. Das weicht von der pauschalen 15-Sekunden-Grenze in Req 4.7 ab.
   Auch ein `ANGEFRAGT` ohne Abschluss bleibt gesperrt: Eine verspätete externe Wirkung kann noch eintreffen.
   Trifft ein erfolgreicher Abschluss nach Ablauf der Frist ein, wird er nicht als eindeutig abgeschlossen
   übernommen; die Datenbanktransaktion wird zurückgerollt und der Vorgang als ungeklärt behandelt.
   Die bestehende Überwachung meldet `UNKLAR` und abgelaufene `ANGEFRAGT`-Vorgänge je Mandant mit der Vorgangs-ID;
   bei gescheitertem Mailversand versucht sie es beim nächsten Takt erneut.
Der Abgleich (täglich und, falls konfiguriert, beim Start des Workers) findet Einträge `ANGEFRAGT` ohne Abschluss nach
5 Minuten, liest die Realm-Benutzer und schreibt den Abschluss `UNKLAR` mit Alarm; er ändert nie etwas in Keycloak.

Ein `UNKLAR`-Vorgang bleibt gesperrt, bis ein Betreiber ihn explizit klärt. `archiv verwaltung vorgang pruefen
--mandant <code>` listet Sperren mit ID, Phase, Art, Ziel-Kennung und Alter ohne Personendaten. `klaeren` akzeptiert
nur `ABGESCHLOSSEN` oder `VERWORFEN` und nur einen gegenwärtig `UNKLAR`-Vorgang. Die lesende Keycloak-Prüfung
unterscheidet ein fehlendes Ziel von einem vorhandenen Ziel eines anderen Mandanten; ein fremdes oder nicht eindeutig
zugeordnetes Ziel wird nie als fehlend behandelt. Für `ANLEGEN` muss das Ziel bei `ABGESCHLOSSEN` vorhanden und bei
`VERWORFEN` nicht vorhanden sein; für `LOESCHEN` gilt es umgekehrt. Andere Vorgangsarten, insbesondere `ANTRAG`,
lassen sich aus der blosssen Existenz des Ziels nicht beweisen und verlangen eine manuelle Prüfung; die Sperre bleibt
dabei bestehen. Auch ein widersprüchlicher Zielzustand oder ein nicht erreichbarer Identitätsdienst gibt die Sperre
nicht frei. Die neue Aktion `BENUTZER_VORGANG_GEKLAERT` protokolliert den Entscheid mit der bestehenden festen
Grundkategorie. Ein `REQUIRES_NEW`-Commit schreibt den Eintrag und entfernt die Sperrzeile atomar. Eine bereits
abgeschlossene Wiederholung desselben Entscheids ist idempotent; konkurrierende Aufrufe, ein anderer Entscheid, eine
falsche Mandantenzuordnung oder Phase werden abgelehnt. Es gibt keine automatische Freigabe.

Für den Protokollgrund sind ausschliesslich die festen Kategorien `SICHERHEIT`, `AUSTRITT`, `RECHTEAENDERUNG`,
`KORREKTUR` und `SONSTIGES` zulässig. So können Namen, E-Mail-Adressen und Geheimnisse nicht durch Freitext ins
append-only Protokoll gelangen. Die Kategorie muss beim Vorgang explizit gewählt werden; Freitext wird nicht
automatisch umgedeutet. Die Verwaltungsendpunkte binden die Eingaben und Pflichtprüfung an.

Die unten erwähnten Aufgaben 19.10 und 19.11 sind umgesetzt; Step-up und Antragsbestätigung sind verfügbar.

#### Umsetzung (Aufgabe 19.6, 24.11.2026)
- Die ursprünglich offenen Anbindungen sind mit 19.7, 19.8, 20.2 und 21.1 umgesetzt: `ANLAGE` und `AUSTRITT`
  stehen in der Abschlusstransaktion, `UEBERNAHME` wird transaktional und idempotent eingetragen. Sperren,
  Deaktivieren und Löschen prüfen die feste Grundkategorie. Einstellungen und geänderte Einstellungen beim
  Dateiimport prüfen `Art.EINSTELLUNG`; unveränderte Einstellungen zählen nicht als Änderung.
- `benutzer-verwalten.feature` prüft den gleichzeitigen Rollenwechsel (`@req-4.7`), die protokollierte Anlage mit
  Verzeichniszeile (`@req-6.1`–`6.4`) und die begrenzten Einladungen (`@req-6.6`). Der Austritt wird im
  Szenario zu `@req-3.9` geprüft; die Übernahme im Szenario zu `@req-9.2` und
  `BenutzerAdminKommandoAnwendungTest`.
- `VerwaltungVorgangTest` prüft die festgeschriebene Absicht vor externer Wirkung und den Rollback bei Fehlern im
  Abschluss. `VerwaltungProtokollTest`, `JdbcVerwaltungGrenzenTest`, die HTTP-Szenarien zur Einstellungsgrenze und
  `KeinLoeschpfadTest` ergänzen die Nachweise zu Datenschutz, Raten und Append-only (6.2, 6.6, 6.8).

Bei der Anlage eines weiteren Inhabers mit mindestens zwei aktiven Inhabern entsteht zunächst ein Konto ohne
Archiv-Rolle und ein offener Antrag; die Bestätigung und Rollenvergabe folgen in 19.11. Auch dieses Konto kann seine
Einladung erneut erhalten, solange es im Status `EINGELADEN` ist. Bis 19.10 verweigert die Step-up-Schnittstelle
geschützte Aktionen; Tests ersetzen sie ausdrücklich. Eine bestätigte Entfernung nach einer unklaren Keycloak-Wirkung
genügt nicht für `GEKLAERT`; HTTP 202 gilt nicht als bestätigter Abschluss.
Bei einer E-Mail-Änderung werden für die Bestätigung an die neue und die Mitteilung an die bisherige Adresse zwei der
drei Mailplätze je Ziel reserviert. Auch angefragte Änderungen mit unklarem Ausgang zählen vorsorglich.
Eine reine Namensänderung trägt den technischen Vorgang `NAME_AENDERN`; bei einer gemeinsamen Änderung mit E-Mail
steht `EMAIL_AENDERN`. Das Protokoll nennt ausschliesslich die betroffenen Felder, nie deren Werte.

### Statusautomat
| Von \ Aktion | einladen | sperren | entsperren | deaktivieren | reaktivieren | löschen | Zugang zurücksetzen |
| --- | --- | --- | --- | --- | --- | --- | --- |
| `EINGELADEN` | erneut senden | – | – | ja | – | – | ja |
| `AKTIV` | – | ja | – | ja | – | – | ja |
| `GESPERRT` | – | – | ja | ja | – | – | ja (wird `EINGELADEN`, hebt die Sperre auf; 3.19) |
| `DEAKTIVIERT` | – | – | – | – | ja (wird `EINGELADEN`) | ja, nach Frist | – |
`AKTIV` entsteht nur, wenn der Benutzer den Ablauf der Einladung beendet hat (Keycloak: keine erforderlichen Aktionen mehr
offen). Der Status ergibt sich aus Keycloak (`enabled`, erforderliche Aktionen) und `benutzer_status`
(Art der Sperre, Grund, seit). Eine Sperre durch fehlgeschlagene Anmeldungen (Keycloak, 5 Fehlversuche) zeigt die
Verwaltung zusätzlich als «vorübergehend gesperrt»; «Entsperren» hebt sie auch bei `AKTIV` oder `EINGELADEN` auf (3.8),
ebenso «Zugang zurücksetzen» bei `GESPERRT` (3.19).

### Token-Widerruf
`public.token_widerruf(benutzer, ab)`: Das Archiv setzt `ab` = jetzt. Beim Erneuern des Zugangs setzt es den Widerruf
vor der Keycloak-Wirkung und erneut nach deren erfolgreichem Abschluss; schlägt der zweite Widerruf fehl, scheitert der
Vorgang und die Kompensation deaktiviert das Konto, beendet Sitzungen und versucht den Widerruf erneut. Bei anderen
Vorgängen hängt der Zeitpunkt vom Ablauf ab (Requirement 4.9).
`ZugangFilter` lehnt nach der Rollenprüfung jedes Access-Token einer Benutzeranmeldung mit `iat` < `ab` mit 401
`NICHT_ANGEMELDET` ab; die Abfrage ist ein Primärschlüssel-Zugriff mit Zwischenspeicher von höchstens
`archiv.verwaltung.widerruf-cache` (Standard 3 s, höchstens 5 s). Zeilen älter als 1 Tag räumt der Worker ab (die
Lebensdauer des Access-Tokens beträgt 5 Minuten, Realm). Das Archiv liest `iat` aus dem JWT; API-Tokens sind nicht betroffen.

### Step-up (Requirement 7.2)
Erforderlich für: Benutzer anlegen, Rolle ändern, entsperren, reaktivieren, Zugang zurücksetzen, E-Mail ändern,
Google-Verknüpfung lösen, löschen, Antrag bestätigen (Vier-Augen), Änderung riskanter Einstellungen (mit Bestätigung) und das
Einspielen einer Konfigurationsdatei mit riskanten Änderungen. **Nicht** erforderlich (nur schützende oder umkehrbare
Richtung): Lesen, sperren, deaktivieren, Einladung erneut senden. `StepUp` liest den Claim `auth_time` des Access-Tokens
(Protokoll-Mapper im Client `archiv-pwa`, in 19.1 zu prüfen). Ist die Anmeldung älter als
`archiv.verwaltung.step-up-gueltigkeit` (Standard `PT5M`, höchstens `PT15M`) oder fehlt der Claim, antwortet das Archiv mit
401 `STEP_UP_NOETIG` und `WWW-Authenticate: Bearer error="insufficient_user_authentication", error_description="…", max_age="300"`
(Muster RFC 9470). Die App leitet mit `max_age=0` und `prompt=login` zu Keycloak; der Browser-Flow
`browser-totp-pflicht` verlangt dann Passwort und TOTP oder einen Passkey (der Cookie-Zweig greift bei `prompt=login`
nicht; Nachweis im Test gegen echtes Keycloak).
`StepUpMitAuthTime` prüft den Claim des Benutzer-JWTs; fehlende, ungültige, zukünftige oder zu alte Werte verlangen die
erneute Anmeldung. Die Gültigkeit muss in ganzen Sekunden positiv und höchstens 15 Minuten sein. `StepUpAusstehend`
bleibt als einfacher Testadapter verfügbar; der produktive `StepUpMitAuthTime` ist der `@DefaultBean`.

#### Umsetzung (Aufgabe 19.10, 22.11.2026)
- `StepUpMitAuthTime` liest `auth_time` aus dem JWT in der aktuellen `SecurityIdentity` und verwendet standardmässig
  `PT5M`; die Startkonfiguration lehnt Null, Teilsekunden und Werte über `PT15M` ab. `StepUpNoetig` liefert die bestehende
  RFC-9470-Antwort mit der konfigurierten `max_age`. Nicht-JWT-Zugänge werden mit `NICHT_ERLAUBT` abgewiesen.
- Der echte Keycloak-Test prüft einen abgelaufenen Token (401 samt `max_age`), einen alleinigen SSO-Cookie (weiterhin
  401) und `prompt=login`: der Browser verlangt Passwort und TOTP, danach erreicht der frische Token die Eingabeprüfung.
  Cucumber weist Mitarbeiter, API-Tokens und Webseiten-Schlüssel für die Benutzerverwaltung ab (Req 7.3, 7.9).
- Entscheid Fabian 22.11.2026 (#453): Für Req 7.2 genügt das erneuerte `auth_time` nach `prompt=login&max_age=0`;
  ein `amr`-Nachweis wird nicht verlangt.

### Passkey (Requirement 10)
Entscheid Fabian 21.11.2026: zusätzlicher Anmeldeweg, ersetzt Passwort und TOTP; Passwort plus TOTP bleibt; Admin setzt zurück;
Step-up per Passkey; Google unverändert. Der Browser-Flow des Realms bietet zusätzlich die Anmeldung mit Passkey (WebAuthn
passwordless, auffindbarer Schlüssel, Benutzerverifikation «required», Attestation «none», Unterstützung der Anmeldung per
Vorschlag im Feld Benutzername); Passwort plus TOTP bleibt als Rückfall im selben Browser-Flow. Der unten dokumentierte
Spike prüft die verfügbaren Token-Claims. Die Einrichtung geschieht in
der Kontoverwaltung von Keycloak (Theme 20.8: deutsche Texte); das Archiv bekommt dafür keine eigene Oberfläche, nur Anzeige
(«Passkey eingerichtet», Anzahl) und die Admin-Aktion entfernt Passkeys als Teil von «Zugang zurücksetzen» (REST,
Step-up, Protokoll ohne Gerätedaten). Der Adapter liest die Zahl über die Admin-API (Credentials des Benutzers, Typ
`webauthn-passwordless`) und gibt keine Schlüsselkennungen weiter. Die Relying-Party-ID ist die
Domain der App und eine Betriebsangabe (Platzhalter im Export). Tests: virtueller Authenticator gegen ein Wegwerf-Keycloak
(Einrichten, Anmelden, Step-up, Entfernen, Zurücksetzen); echte Geräte bei der Inbetriebnahme (Fabian).
Das Passkey-Szenario prüft die erneuerte `auth_time` auf Token-Ebene; ein durchgängiger Passkey-Step-up bis zur
geschützten Backend-Aktion ist damit nicht belegt.
Die historische Umsetzung 24.2 ist durch Aufgabe 46.61 überholt: Der Zugang wird immer vollständig zurückgesetzt,
ohne Passkey-Option; der Endpunkt akzeptiert nur einen leeren JSON-Körper.

#### Umsetzung (Aufgabe 24.1, 21.11.2026)
- Keycloak 26.8.2 bietet Passkeys im bestehenden `auth-username-password-form` mit bedingter UI an. Der anschliessende
  bedingte OTP-Teilfluss verlangt TOTP, wenn `webauthn-passwordless` nicht tatsächlich verwendet wurde. Passwort bleibt
  auch mit vorhandenem Passkey an TOTP gebunden; Direct Grant und Google-Flows bleiben unverändert. Ein synthetischer
  Spike prüfte Passwort und TOTP, Direct Grant mit und ohne TOTP sowie die Passkey-Anmeldung.
- Die Kontoverwaltung richtet einen auffindbaren Passkey über `webauthn-register-passwordless` ein und entfernt ihn über
  `delete_credential`; die Benutzerverifikation ist verpflichtend, Attestation `none`. Die Konto-Scope-Zuordnung
  ermöglicht die erforderlichen Kontofunktionen. Der Spike prüfte Einrichtung und Entfernung.
- Ein Access-Token nach Passkey-Anmeldung enthält `auth_time`, `acr=1`, aber keinen `amr`-Claim. Bei
  `prompt=login&max_age=0` wurde `auth_time` erneuert. `acr=1` identifiziert die Anmeldeart nicht; gemäss Entscheid
  Fabian 22.11.2026 (#453) genügt das erneuerte `auth_time` für Requirement 7.2, ein `amr`-Nachweis ist nicht verlangt.
- Die RP-ID wird aus der konfigurierten App-Basisadresse abgeleitet. Weil die Keycloak-Origin eine andere Origin ist,
  liefert die App `/.well-known/webauthn` mit der konfigurierten Keycloak-Origin; die Betriebsanleitung steht in
  `docs/passkey-related-origins.md`. Ein synthetischer Chromium-Spike bestätigte die Related-Origin-Konfiguration;
  echte Geräte und Betrieb bleiben Aufgabe 24.3.
- Der End-zu-End-Nachweis des Step-up im Archiv-Backend folgt nach 19.10, der Admin-Reset nach 24.2. Browser- und
  Keycloak-Integrationstests prüfen den exportierten Realm. Die Browser-Szenarien prüfen die Rücksetzung direkt über die
  Keycloak-Admin-API; für den Passwort-Rückfall nutzen sie einen isolierten Browser-Kontext ohne aktive Passkey-Sitzung.

#### Umsetzung (Aufgabe 24.2, 24.11.2026)
- Der Adapter liest Art und Zahl der Credentials in einem Aufruf (`otp`, `webauthn-passwordless`) und löscht mit
  `passkeysEntfernen` ausschliesslich Credentials vom Typ `webauthn-passwordless`, nie Passwort, TOTP oder anderes WebAuthn;
  Kennungen und Bezeichnungen verlassen den Adapter nicht. Fehler laufen wie bei den anderen Schreibaufrufen
  (`IDENTITAETSDIENST_FEHLER`, `IDENTITAETSDIENST_NICHT_ERREICHBAR`, Konflikt).
- «Zugang zurücksetzen» nimmt im Körper optional `{"passkeys": true}` (leerer Körper und `{}` wie bisher). Die Option löscht
  zusätzlich zum bisherigen Zurücksetzen (Passwort und TOTP neu, Sitzungen beenden, Einladung) alle Passkeys; sie ist keine
  eigene Aktion «nur Passkeys» (vorsichtigere Auslegung von 10.5). Rechte (A22), Step-up, Raten, Eskalations- und Letzter-Inhaber-
  Regeln, Vorgangssperre und Absicht/Abschluss sind dieselben.
- Anzeige: `BenutzerAnsicht.passkey` und `passkeyAnzahl` (Detail und Liste, im ETag enthalten); die Liste filtert mit
  `?passkey=ja|nein` vor der Seitenbildung. Die Oberfläche zeigt die Option im Dialog nur bei vorhandenen Passkeys, standardmässig
  aus; die Fortsetzung nach Step-up merkt nur den Wahrheitswert.
- Protokoll: Der Abschluss von `ZUGANG_ZURUECKSETZEN` trägt bei gewählter Option die Zahl `passkeys` der gelöschten Passkeys, sonst
  nichts; die Absicht nennt die Option nicht. Einrichten und Entfernen in der Kontoverwaltung führt Keycloak selbst; dafür sind im
  Realm keine zusätzlichen Ereignistypen aktiviert (Entscheid Fabian, siehe `docs/passkey-inbetriebnahme-checkliste.md`).
  Nachtrag 24.11.2026: Die protokollierte Zahl ist auf 100 begrenzt; 100 bedeutet daher mindestens 100 gelöschte Passkeys.
- Anleitung: Abschnitt `erste-schritte-passkey` («Mit Passkey anmelden», alle Rollen) und Ergänzung in `verwaltung.md`.
  Aufgabe 24.3 bleibt offen (Realm Stufe A, Relying-Party-ID, Prüfung mit iPhone und Mac): `docs/passkey-inbetriebnahme-checkliste.md`.

### Abgleich
`Abgleich` liest die Benutzer des Mandanten (Seiten zu 50), gleicht mit `benutzer_status`, dem Benutzerverzeichnis und dem
Protokoll ab und meldet die Abweichungen nach Requirement 6.5 als `BENUTZER_ABWEICHUNG` (Code: `ROLLE_OHNE_VORGANG`,
`MEHRERE_ROLLEN`, `KEIN_MANDANT`, `MEHRERE_MANDANTEN`, `FREMDE_ROLLE`, `VORGANG_OFFEN`, `BENUTZER_FEHLT`). Er läuft im
Worker täglich 01:20 (`archiv.verwaltung.abgleich.zeitplan`, Europe/Zurich) und als Admin-Kommando (Requirement 9.2); er
verändert nie Keycloak.

## Einstellungen (Mechanik, Katalog, Schnittstelle)
**Eine Mechanik.** Der Abschnitt `einstellungen` des Konfigurationsabbilds (Spec 05) wächst um `branding`, `chat`,
`webseitenChat`, `wissen`, `stapel` und `erstklassifizierung`; fehlt ein Wert, gilt der Standard des Katalogs.
```json
"einstellungen": {
  "geschaeftsjahrEnde": "12-31",
  "kennungen": { "uid": null, "ibans": [] },
  "branding": { "name": null, "primaerfarbe": null },
  "chat": { "aufbewahrungMonate": null },
  "webseitenChat": { "aufbewahrungTage": null },
  "wissen": { "budgetTokens": null, "lintBudgetTokens": null, "monatsbudgetTokens": null,
              "lintZeitplan": { "wochentag": null, "stunde": null } },
  "stapel": { "leerSchwelleProzent": null },
  "erstklassifizierung": { "modus": null }
}
```
`null` heisst «Standard». Der Einstellungskatalog (`Einstellungskatalog`, Domain) ist die einzige Quelle: Er erzeugt den
Teil `einstellungen` von `konfiguration.schema.json` (`EinstellungskatalogSchemaTest` prüft, dass beide übereinstimmen),
die Prüfung in `Konfiguration.pruefen` (Pfad, Code, Meldung, wie Spec 05), die Vorschau (`Auswirkung`) und die Oberfläche.
Konfigurationsdatei, Export, Vergleich, Versionen, `If-Match`, Rundlauf und Protokoll `KONFIGURATION_AENDERN` gelten
unverändert; neu ist nur die Bestätigung riskanter Änderungen und die erweiterte Prüfung.

**Umsetzung 20.1:** Der erweiterte Abschnitt ist rückwärtskompatibel optional; fehlende Gruppen werden mit leeren
Werten gelesen. Das Abbild übernimmt die neuen Werte aus der zuletzt gespeicherten Konfiguration, auch wenn eine andere
Änderung eine Version erzeugt. Dateiimport und Seed übergeben die neuen Werte ausdrücklich. Wochentage im Abbild sind
ISO-Namen (`MONDAY` bis `SUNDAY`). Der Anzeigename folgt der bestehenden Zeichen-Positivliste des Brandings mit höchstens
60 Zeichen. Der Katalog stellt für Zahlen die Auflösung eigener Wert → bisheriger Startwert → Katalogstandard bereit.
Die Umstellung der Verbraucher und die Übernahme bisheriger Werte gehören zu 20.4; die offene Entscheidung zu
`wissens_einstellung` wird dadurch nicht vorweggenommen.

**Schnittstelle** (Erweiterung von `GET/PATCH /mandant/einstellungen`, Spec 01 und 05; die Form der bestehenden Felder
bleibt, neue Felder kommen flach dazu; die genaue Form legt Aufgabe 20.2 gegen den Stand von Spec 05, 17.3 fest):

| Methode | Pfad | Zweck | Recht |
| --- | --- | --- | --- |
| GET | `/mandant/einstellungen` | Katalog mit Werten, Block `betrieb` (nur lesen), `ETag` = Konfigurationsversion | A20 (je Gruppe A19, A11) |
| PATCH | `/mandant/einstellungen?bestaetigt=<schluessel,…>` | Änderung als JSON Merge Patch (RFC 7396, `null` = Standard); `If-Match` Pflicht; 409 `BESTAETIGUNG_NOETIG`, 412, 428, 422 `KONFIGURATION_UNGUELTIG`, 401 `STEP_UP_NOETIG` | A20 (je Gruppe A19) |
| POST | `/mandant/einstellungen/vorschau` | prüft und liefert die Auswirkung, ändert nichts | wie PATCH |
| POST | `/mandant/einstellungen/zuruecksetzen` | `{ "gruppe": … }` auf Standard oder `{ "version": n }` auf den Stand der `einstellungen.*` jener Version; neue Version, Quelle `APP` | A20 |
| GET, PUT | `/wissensbasis/einstellungen` | wie bisher (Spec 04), nach derselben Mechanik; `If-Match` mit der Konfigurationsversion | A19 |
| GET | `/konfiguration/versionen[/{n}]` | Verlauf; die Seite der Einstellungen zeigt nur `einstellungen.*`, Kennungen ohne Werte | A11 |

Spec 04 ergänzt (Spec 04, Req 22.3, 22.5 und 22.6, Entscheid Fabian 28.11.2026): Die Einstellungsgruppe der Wissensbasis
(`wissen`) erscheint in der Oberfläche nur, wenn Wissen für den Mandanten freigeschaltet ist (`wissenVerfuegbar` aus
`GET /mandant/funktionen`); ohne Freischaltung fehlen in `GET /mandant/einstellungen` die Gruppe der Wissensbasis
und im Block `betrieb` das Wissensbudget, und es antworten `/wissensbasis/einstellungen`, ein Patch mit `wissen` und das
Zurücksetzen der Gruppe `WISSEN` mit 403 `WISSEN_NICHT_FREIGESCHALTET` vor A19. Die Freischaltung selbst ist keine
Einstellung: Sie steht weder im Einstellungskatalog noch in der Konfigurationsdatei, sondern nur in `public.mandant`
und wird nur mit dem Betreiber-Kommando `archiv mandant wissen <code> [ein|aus]` geändert.

**Umsetzung (Aufgabe 20.2, 22.11.2026):** `GET /mandant/einstellungen` liefert `version`, `katalog[]` und `betrieb`;
Katalogeinträge enthalten Wert, Standard, Herkunft, Grenzen und Wirkung. Dokumentarten, Klassifikationen, Regeln und
KI-Texte bleiben bei ihren bestehenden A11-Schnittstellen. A19 wird zusätzlich beim Ändern der Wissensgruppe geprüft,
bei einer Rücksetzung auf eine historische Version vorsorglich ebenfalls. Vorschau und Änderung verwenden dieselbe
Risikoprüfung; die Vorschau verlangt keine Bestätigung und schreibt weder Version noch Protokoll. Die Bestätigung
`bestaetigt` nennt die riskanten Schlüssel kommasepariert; beim Dateiimport gelten dieselben Prüfung und Step-up,
beim Betreiberkommando dieselbe Bestätigung ohne Benutzer-Step-up. Schemafehler verdecken weder eine lesbare veraltete
Datei-Basisversion noch eine erkennbare unbestätigte riskante Einstellung. Für die Verwaltungsraten zählen
`KONFIGURATION_AENDERN`-Einträge nur, wenn mindestens ein Änderungspfad zu `einstellungen.*` gehört; Änderungen anderer
Konfigurationsbereiche verbrauchen keine Einstellungsrate.

Die 16-KiB-Grenze wird beim HTTP-Empfang auch ohne Inhaltslänge durchgesetzt. Fachliche Fehler nach erfolgreicher
Anmeldung und Mandantenprüfung tragen den aktuellen ETag; vor der Anmeldung oder Rechteprüfung sowie bei der frühen
413-Antwort wird keine Mandantenversion offengelegt. Bisherige Chat-Startwerte mit Tagen werden als ISO-Periode
angezeigt; ein bisheriger Cron-Zeitplan, der nicht einem einzelnen Wochentag und einer Stunde entspricht, wird mit
Hinweis statt eines erfundenen Katalogwerts angezeigt. Die Umstellung der Wissensschnittstelle und Verbraucher folgt in
20.3 und 20.4; bis dahin zeigt `betrieb` das bisher wirksame Wissensbudget.

**Auswirkung** (`Auswirkung`, Beispiele): kürzere Aufbewahrung: «Beim nächsten Aufräumlauf werden N Fragen gelöscht» (Zahl aus
der Datenbank, Text deutsch); `geschaeftsjahrEnde`: «Gilt für künftig bestätigte Dokumente; bereits archivierte Fristen und
Sperren bleiben»; Monatsbudget über dem Doppelten: «Mögliche Kosten bis CHF …» (Richtwert aus Spec 01, KI-Kosten). Die
Auswirkung ist reine Anzeige; die Prüfung entscheidet nie nach ihr.

**Wirkung im Betrieb.** Die Dienste lesen die Werte nicht aus `application.properties`, sondern über den Port
`MandantEinstellungen` (Spec 05) mit Zwischenspeicher nach Konfigurationsversion; der Wert aus der Eigenschaft ist der
Standard, bis die Migration ihn übernommen hat (Requirement 1.4, 1.5). Die Eigenschaften `archiv.chat.aufbewahrung`,
`archiv.mandant.<code>.chat-aufbewahrung-tage` und `archiv.branding.mandanten.<code>.{name,primaerfarbe}` bleiben als
Startwerte bestehen (kein Löschen, kein Bruch bestehender Umgebungen).

## Benutzer und Rollen (Schnittstelle)
Alle Pfade unter `/api/v1`; JSON; Fehler als Problem Details; Mandant nur aus dem Token; jeder Zielbenutzer wird auf
`mandant` geprüft (fremd oder unbekannt: 404 `NICHT_GEFUNDEN`).

| Methode | Pfad | Zweck | Recht | Step-up |
| --- | --- | --- | --- | --- |
| GET | `/rollen` | Rollen des Mandanten mit Beschreibung und Rechte-Übersicht je Rolle | A21 | nein |
| GET | `/benutzer?q=&seite=&groesse=&passkey=` | Liste des Mandanten (höchstens 50), Passkey-Filter `ja` oder `nein` | A21 | nein |
| GET | `/benutzer/{id}` | Detail mit Status, TOTP, Google, Passkey-Anzahl, `ETag` | A21 | nein |
| GET | `/benutzer/{id}/rechte` | Rechte-Übersicht aus der Rechtematrix | A21 | nein |
| POST | `/benutzer` | anlegen und einladen: `{benutzername, email, vorname, nachname, rolle}` → 201 | A22 und A23 | ja |
| PATCH | `/benutzer/{id}` | `{email, vorname, nachname}`; `If-Match` | A22 | ja bei E-Mail |
| PUT | `/benutzer/{id}/rolle` | `{rolle}`; `If-Match`; 204 oder 202 bei Antrag | A23 | ja |
| POST | `/benutzer/{id}/einladung` | Einladung erneut senden | A22 | nein |
| POST | `/benutzer/{id}/sperren` | `{grund}` | A22 | nein |
| POST | `/benutzer/{id}/entsperren` | | A22 | ja |
| POST | `/benutzer/{id}/deaktivieren` | `{grund}` | A22 | nein |
| POST | `/benutzer/{id}/reaktivieren` | | A22 | ja |
| POST | `/benutzer/{id}/zugang-zuruecksetzen` | leerer Körper; `If-Match` (3.19) | A22 | ja |
| DELETE | `/benutzer/{id}/google-verknuepfung` | WO O.8 | A22 | ja |
| GET | `/benutzer/{id}/loeschvorschau` | Zahl Protokolleinträge und Dokumente mit Verweis | A22 | nein |
| POST | `/benutzer/{id}/loeschen` | `{grund}`; 204 oder 202 bei Antrag | A22 | ja |
| GET | `/benutzer/antraege` | offene Anträge (Vier-Augen) | A21 | nein |
| POST | `/benutzer/antraege/{id}/bestaetigen`, `/ablehnen`, `/zurueckziehen` | durch einen zweiten Inhaber bzw. den Antragsteller | A23 | ja bei bestätigen |
Jede Methode trägt `@ErfordertAktion(Aktion.A2x)`; `EndpunktWaechterTest` erzwingt das und verbietet an diesen Pfaden
jeden Parameter `mandant`. Antworten tragen `Cache-Control: no-store`.

### Eskalationsschutz (`Vergaberegeln`, Domain, framework-frei)
- Vergebbar ist eine Rolle, die zum Satz des Mandanten (`verwaltung_rollen`) gehört und in der Rangfolge `inhaber`,
  `geschaeftsstelle`, `mitarbeiter`, `treuhaender` nicht über der Rolle des Akteurs steht; wer die Rolle `inhaber` hat,
  vergibt jede Rolle des Satzes. Wer keine A23 hat, vergibt nichts (A22 allein reicht nicht).
- Niemand ändert die eigene Rolle und sperrt, deaktiviert, löscht oder setzt sich selbst zurück; Passwort und TOTP pflegt jeder
  im Kontoportal.
- Die Rolle `inhaber` vergibt nur ein Inhaber, mit Step-up und Alarm-Mail; ab zwei aktiven Inhabern mit Bestätigung durch
  den zweiten (Antrag, `verwaltung_antrag`).
- Letzter Inhaber: Vor jedem Vorgang, der einen Inhaber entfernt, zählt das Archiv die aktiven Inhaber des Mandanten
  (Keycloak, gefiltert nach `mandant`) unter der Vorgangssperre.
- Rollen ausserhalb der vier und Benutzer mit solchen Rollen fasst das Archiv nicht an; es zeigt sie nicht als verwaltbar
  (Abweichung `FREMDE_ROLLE`).
- Das Attribut `mandant` setzt nur das Anlegen (aus dem Token des Akteurs) und nie wieder jemand über die Verwaltung.

### Einladung (Ablauf)
Anlegen → Rolle setzen → `execute-actions-email` mit `VERIFY_EMAIL`, `UPDATE_PASSWORD`, `CONFIGURE_TOTP`, `lifespan` 24 h,
`client_id=archiv-pwa`, Weiterleitung auf die App. Die Person erhält die E-Mail von Keycloak (Absender aus dem Realm), setzt
Passwort (Richtlinie 12 Zeichen) und richtet TOTP ein; erst danach ist sie `AKTIV`. Das Archiv sieht und speichert den Link nie.
Scheitert ein Schritt, kompensiert das Archiv (Requirement 3.7, 5.7). Ein Passwort «vergessen» gibt es nicht (Realm: kein
Zurücksetzen durch den Benutzer, `resetPasswordAllowed=false`); der Inhaber setzt den Zugang zurück (3.13).

### Löschen und Datenschutz (revDSG)
Deaktivieren ist der Standard; es entfernt keine Daten. Löschen entfernt nur den Keycloak-Benutzer (E-Mail, Namen,
Zugangsdaten, Verknüpfungen), nach Frist (30 Tage), Begründung und Step-up. Das Zugriffsprotokoll und das
Benutzerverzeichnis (Kennung, Benutzername, Rolle) bleiben, weil sie nach Art. 957 ff. OR und GeBüV Nachweis dessen sind,
wer Buchführungsbelege erfasst, geändert oder gesehen hat (Spec 01, 10.9) und nur Kennung und Benutzernamen enthalten (der
Anzeigename gelangt bewusst nicht ins Verzeichnis, Spec 01, 10.10). Verweise `erstellt_von` und `person_benutzer` bleiben.
**Pseudonymisierung** (Benutzername im Verzeichnis nach Ablauf ersetzen) wurde geprüft und ist hier **nicht** vorgesehen:
Sie widerspräche der Regel 4 (keine Pseudonymisierung vor der Löschfunktion, Spec 01, 9.9) und liesse sich nach dem Löschen
nicht mehr rückgängig machen; sie gehört zur Löschfunktion nach Ablauf der Aufbewahrung. Die Zuordnung der Rechtsgrundlagen
(Art. 6 und 32 revDSG, Aufbewahrungspflicht) ist keine juristische Prüfung; sie braucht die Bestätigung von Fabian bzw. des
Datenschutzberaters (Open Points). Ein gelöschter Benutzername wird nie wieder vergeben (Prüfung gegen das Verzeichnis), damit
ein neuer Benutzer nie als früherer erscheint.

## Realm-Änderungen (Keycloak, Betreiber)
Mit Aufgabe 19.2 (Export und Tests) und 19.3 (Stufe A, [Fabian]); bestehende Anmeldung und Benutzer bleiben unverändert:
1. Client `archiv-verwaltung`: vertraulich, Dienstkonto an, Standard-Fluss und Direct Grant aus, im Export kein Secret;
   Rollen des Dienstkontos `query-users`, `view-users`, `manage-users` (Client
   `realm-management`); keine weiteren. Härtung (FGAP v2, `map-roles` nur auf die vier Archiv-Rollen) nach dem Spike 19.1. Ergebnis des Spikes: FGAP wirkt nicht, solange `manage-users` gehalten wird (siehe «Umsetzung 19.1»; entschieden 20.11.2026: `manage-users` bleibt, Option (a)). Keycloak 26.8.2 prüft den Einwilligungswiderruf in [`UserResource.revokeConsent`](https://github.com/keycloak/keycloak/blob/26.8.2/services/src/main/java/org/keycloak/services/resources/admin/UserResource.java#L667-L679) mit `auth.users().requireManage(user)`; das bestehende `manage-users`-Recht genügt.
2. SMTP des Realms (Host, Port, Absender `archiv@urinet.ch`, Anzeigename «UriNet Archiv», Zugang als Secret
   `keycloak_smtp_passwort`); ohne SMTP kann Keycloak keine Einladung senden.
3. Passwort-Richtlinie `length(12) and notUsername and notEmail`.
4. Access-Token-Lebensdauer ausdrücklich 300 s; Lebensdauer von Aktions-Links des Admins 86'400 s
   (`actionTokenGeneratedByAdminLifespan`). Aufgabe 46.60 setzt `revokeRefreshToken=true`, `refreshTokenMaxReuse=0` und
   eine begrenzte Offline-Sitzungslaufzeit; `archiv-pwa` erhält nur die benötigten Standard-Scopes und keine optionalen
   Client-Scopes.
5. Ereignisse: `eventsEnabled`, `adminEventsEnabled` (ohne Objekt-Darstellung), Aufbewahrung 400 Tage (34'560'000 s); mit
   den Ereignissen von O.8 zusammen.
6. Anzeige: E-Mail-Texte und Theme auf Deutsch (Aufgabe 20.8); Benutzerprofil unverändert (E-Mail, Benutzername und
   `mandant` nur Admin).
7. `auth_time` im Access-Token von `archiv-pwa` (Mapper, falls nicht schon vorhanden).
8. Passkey-Anmeldeweg (Aufgabe 24.1, Requirement 10): Relying-Party-ID als Platzhalter im Export; Wert beim Einspielen (Betrieb).
9. Aufgabe 46.60: `offline_access` ist keine Standardrolle; Offline-Sitzungen werden zeitlich begrenzt. Bestehende
   PWA-Einwilligungen auf Stufe A sind bei der Nachrüstung zu widerrufen, da der Realm-Import nur bei der Erstanlage wirkt.
Auf bestehenden Instanzen (Stufe A) legt Aufgabe 19.3 diese Änderungen einmalig per `kcadm.sh` im Wegwerf-Container an (der
Realm-Import wirkt nur beim ersten Start); der Export bleibt die Quelle für Stufe B.

## Data Models
`db/public` (neue Changesets, bestehende unverändert):
```
mandant:                + verwaltung_rollen text[] not null default '{inhaber,mitarbeiter,treuhaender}'
verwaltung_vorgang(mandant text pk, vorgang_id uuid, bis timestamptz,
                   phase text)  -- Vorgangssperre (Lease); phase VORBEREITET -> ANGEFRAGT -> gelöscht oder UNKLAR (Changeset 042)
token_widerruf(benutzer text pk, ab timestamptz)                                -- Zeile mit Upsert; Aufräumen nach 1 Tag
benutzername_sperre(hash bytea pk, erstellt timestamptz not null default clock_timestamp())
benutzername_sperre_status(id integer pk check (id = 1), pruefwert bytea not null)
```
`db/mandant` je Mandant:
```
benutzer_status(benutzer text pk, art text check (art in ('GESPERRT','DEAKTIVIERT')), seit timestamptz,
                grund text check (Kategorie nach 4.4), von text)  -- Zeile entfällt beim Entsperren und Reaktivieren; Verlauf steht im Protokoll
verwaltung_antrag(id uuid pk, art text check (art in ('INHABER_ROLLE','LOESCHEN')), ziel text, rolle text null,
                  grund text, beantragt_von text, beantragt_am timestamptz, gueltig_bis timestamptz,
                  status text check (status in ('OFFEN','BESTAETIGT','ABGELEHNT','ABGELAUFEN','ZURUECKGEZOGEN')),
                  entschieden_von text null, entschieden_am timestamptz null)
benutzer_verzeichnis:   anlass erhält die Werte ANLAGE und UEBERNAHME (Check-Constraint per neuem Changeset)
zugriff_protokoll:      aktion erhält die Werte BENUTZER_ANLEGEN, BENUTZER_AENDERN, BENUTZER_LOESCHEN, ROLLE_ZUWEISEN,
                        BENUTZER_ANTRAG, BENUTZER_ABWEICHUNG (Check-Constraint per neuem Changeset, falls vorhanden)
```
Es gibt keine Tabelle mit E-Mail, Namen oder Zugangsdaten. `benutzer_status` und `verwaltung_antrag` enthalten nur
Kennungen (`sub`) und Gründe. Für neue Anträge und in `benutzer_status` sind nur die festen Kategorien zulässig;
vorhandene Anträge bleiben lesbar. Ein Verwaltungsendpunkt darf alte Freitexte nicht unmaskiert ausgeben.
Der Konfigurationsabbild-Abschnitt `einstellungen` steht oben.

## Error Handling (neue Codes)
Die Aufgabe, die einen Code einführt, trägt ihn im selben PR in die Tabelle in Spec 01 design.md («Error Handling») und ins
Enum `Fehlercode` ein (`FehlercodeSpecTest`); diese Spec ändert die Tabelle nicht selbst.

| Status | Code | Wann |
| --- | --- | --- |
| 401 | `STEP_UP_NOETIG` | Aktion mit Step-up, letzte Anmeldung zu alt oder `auth_time` fehlt (Requirement 7.2); mit `WWW-Authenticate` |
| 403 | `ESKALATION_VERBOTEN` | Rolle über der eigenen, nicht im Satz des Mandanten, eigene Rolle ändern, sich selbst sperren, deaktivieren, löschen oder zurücksetzen (Requirement 4.6) |
| 409 | `LETZTER_INHABER` | Vorgang liesse den Mandanten ohne aktiven Inhaber (Requirement 4.7) |
| 409 | `BENUTZER_EXISTIERT` | Benutzername oder E-Mail vergeben oder Benutzername je einer anderen Kennung zugeordnet; ohne Angabe des Felds (Requirement 3.4) |
| 409 | `BESTAETIGUNG_NOETIG` | riskante Einstellung ohne Bestätigung; mit `auswirkung` (Requirement 2.6, 2.10) |
| 502 | `IDENTITAETSDIENST_FEHLER` | Keycloak antwortet unerwartet (4xx, auch 401 oder 403 des Dienstkontos); löst Alarm aus (Requirement 5.6) |
| 503 | `IDENTITAETSDIENST_NICHT_ERREICHBAR` | Keycloak nicht erreichbar, Zeit überschritten, 5xx oder Schutzschalter offen; mit `Retry-After` (Requirement 5.5, 5.6) |
Bestehende Codes: 401 `NICHT_ANGEMELDET`, 403 `NICHT_ERLAUBT`, 404 `NICHT_GEFUNDEN`, 409 `STATUS_KONFLIKT`, 412
`VERSION_KONFLIKT`, 413 `DATEI_ZU_GROSS`, 415 `MEDIENTYP_FALSCH`, 422 `KONFIGURATION_UNGUELTIG`, 428 `VERSION_FEHLT`, 429
`ZU_VIELE_ANFRAGEN` (mit `grund = VERWALTUNG`), 503 `UEBERLASTET`.

## Bedrohungsmodell (Pflicht)
| Bedrohung | Szenario | Massnahme | Restrisiko | Nachweis |
| --- | --- | --- | --- | --- |
| Rechteausweitung | `mitarbeiter` oder Inhaber eines Mandanten erhöht sich oder andere über die eigene Rolle hinaus; Rolle `inhaber` unbemerkt vergeben | Rechtematrix A20 bis A23 nur `inhaber`; Eskalationsschutz (4.6); nur vier Rollen, nur Satz des Mandanten (4.3, 4.4); Alarm bei `inhaber` (6.7); Vier-Augen ab zwei Inhabern (4.11); Abgleich (6.5) | Inhaber vergibt Inhaber an Komplizen; sichtbar im Alarm und im Protokoll | `EskalationTest`, Szenarien 4.2 bis 4.7 |
| Mandantenüberschreitung | Inhaber von Mandant A sieht oder ändert Benutzer von Mandant B (ID-Raten, Suche, Einladung mit fremdem `mandant`) | `mandant` nur aus dem Token; Prüfung des Zielbenutzers vor jeder Aktion; Antwort 404; Filter nach jeder Keycloak-Antwort (5.9); Attribut `mandant` nie änderbar; UUID als ID | Namenskollision realm-weit (siehe Enumeration) | `VerwaltungIsolationIT`, `EndpunktWaechterTest` |
| Kontoübernahme über Einladungslinks | Link in fremdem Postfach, Link wiederverwendet, abgefangene Mail | Link einmal gültig, 24 h; nur an hinterlegte Adresse; Passwort und TOTP im selben Ablauf; Archiv kennt den Link nie; erneutes Senden begrenzt (3 in 24 h); Status «Einladung offen seit» | Wer das Postfach beherrscht, übernimmt den Zugang bis zum Ablauf; frühere Links bleiben bis zum Ablauf gültig | Szenario mit Mailpit, 3.2, 3.6, 7.4 |
| Übernahme über die E-Mail-Adresse | Inhaber-Sitzung gestohlen, Adresse eines Benutzers geändert, Zugang zurückgesetzt | Adresse nur durch die Verwaltung (Profil: Benutzer nicht), Step-up, Bestätigung der neuen Adresse, Mitteilung an die alte, Rate (3 Mails in 24 h), Alarm bei Häufung | gestohlene Sitzung nach Step-up (Passwort und TOTP gestohlen) | 3.13, 3.14, 7.2 |
| Fehlender zweiter Faktor | Verwaltungsaktion mit Sitzung ohne frische TOTP-Anmeldung; Benutzer ohne TOTP | TOTP für alle Anmeldungen (Spec 01, 2.1); Step-up mit `auth_time` und `prompt=login`; API-Tokens nie für die Verwaltung | `auth_time` stimmt nur, wenn Keycloak korrekt konfiguriert ist (Test gegen echtes Keycloak) | 7.2, 7.3, `ExportKeycloak` |
| Geheimnis des Dienstkontos | Secret im Log, Repository oder Umgebung | Secret-Datei, kein Umgebungswert, `SecretPruefung`, Log ohne Werte, Rotationsweg, Dienstkonto ohne Realm-Admin, interne Adresse | Container-Übernahme | 5.4, `RealmExportTest`, Rotationsprobe |
| Enumeration | Inhaber probiert Benutzernamen, um Mitglieder anderer Mandanten zu erkennen | Gleiche Antwort 404; `BENUTZER_EXISTIERT` ohne Feld und Mandant; Raten, Protokoll | Ja/Nein-Antwort für Namen im Realm bleibt für einen Inhaber ermittelbar | 7.5, 6.6 |
| Kosten und Überlast | Massenhaftes Anlegen, Mailflut, Keycloak-Aufrufe | Höchstzahl 25, 10 Anlagen je Stunde, 3 Mails je Benutzer in 24 h, 2 gleichzeitige Aufrufe, Zeitgrenzen, Schutzschalter, Body ≤ 8 KiB | begrenzt | 3.5, 5.5, 6.6, 7.6 |
| CSRF und Clickjacking | Fremde Seite löst Verwaltungsaktion aus oder blendet die Seite ein | Bearer-Token statt Cookie (kein CSRF); nur `application/json`; `frame-ancestors 'none'`, `X-Frame-Options: DENY`; `no-store` | Token im Speicher des Browsers (XSS) siehe Spec 01 | 7.7 |
| Protokollintegrität | Verwaltungsaktion ohne Spur, Protokoll nachträglich geändert | Absicht vor Wirkung (6.4); nur anfügend; Abgleich findet fehlende Abschlüsse; Rechte der DB-Rolle unverändert; Admin-Ereignisse von Keycloak als zweite Spur | Keycloak-Ereignisse liegen in einer Datenbank, die der Betreiber kontrolliert | 6.4, 6.8, `KeinLoeschpfadTest` |
| Ausfall oder Fehlverhalten von Keycloak | Zeitüberschreitung, halber Zustand, Wiederholungssturm | Zeitgrenzen, Kompensation, keine automatische Wiederholung von Schreibaufrufen, Schutzschalter, klare Fehler, Detail-Health | Vorgang `UNKLAR` bis zum Abgleich | 5.5 bis 5.8 |
| Missbrauch durch Betreiber-Kommando | Admin-Kommando umgeht Schutz | gleiche Formregeln, Protokoll `betreiber:<name>`, nur im Wegwerf-Container mit Secret-Dateien | Betreiber ist vertraut | 9.1 |

## Oberfläche (Frontend)
- Routen: `/verwaltung/einstellungen`, `/verwaltung/benutzer`, `/verwaltung/benutzer/:id`; Menüpunkte «Einstellungen» (A20 oder
  A19 oder A11, je nach Gruppe) und «Benutzer» (A21), nach Muster von Spec 01 («Die Oberfläche blendet nur aus, die API
  prüft»). Ein Benutzer ohne Recht sieht bei Direktaufruf die Standardseite «Nicht gefunden» (kein Rechte-Hinweis).
- Ordner `frontend/src/app/verwaltung/` (Einstellungen, Benutzer); Texte in `texte.de-CH.ts`; Komponenten standalone mit
  Signals und OnPush; Angular Material; 375 px, Karten statt Tabellen; Statusmeldungen als `role="status"`.
- Einstellungen: Gruppen als Abschnitte, je Feld Hilfetext im Info-Baustein (geändert 29.11.2026, Entscheid Fabian),
  Grenzen, Standard, «wirksam ab», «auf Standard»; ein Knopf
  «Vorschau» zeigt die Auswirkung (`/vorschau`); riskante Änderungen öffnen den Dialog der Auswirkung; Verlauf mit Vergleich.
- Benutzer: Liste mit Status (Text und Symbol), Karte je Benutzer; Rechte-Übersicht für Benutzer und Rollen als Tabelle
  pro Gruppe (Dokumente und Wissen lesen, Erfassen und verarbeiten, Prüfen und bestätigen, Verwalten), mit den Spalten «Recht»,
  «Ergebnis» und «Hinweis». Tabellenkopf und Zeilenkopf sind semantisch ausgezeichnet; Ergebnistext bleibt neben der
  Farbe sichtbar. Bei 375 px brechen Zellinhalte um, ohne horizontalen Seitenlauf. Aktionen je nach Status, Hinweis
  auf API-Tokens. Dialoge nach Requirement 8.4; Löschen mit Eingabe des Benutzernamens.
- Fehlermatrix nach Requirement 8.5; `STEP_UP_NOETIG`: Weiterleitung zu Keycloak mit `max_age=0` und `prompt=login`, danach genau
  eine Wiederholung. Keine Offline-Warteschlange für Verwaltungsaktionen.

## Admin-Kommando (Ergänzung zu Spec 01, 1.3)
```
archiv mandant anlegen <code> [--name <name>] [--geschaeftsjahr-ende MM-TT] [--rollen <rolle,…>]
archiv mandant inhaber-einladen <code> --benutzer <name> --email <adresse> --vorname <v> --nachname <n> --wer <name>
archiv benutzer abgleichen <code> [--pruefen] [--json]
archiv verwaltung vorgang pruefen --mandant <code>
archiv verwaltung vorgang klaeren --mandant <code> --vorgang-id <id> --entscheid <abgeschlossen|verworfen> --grund <Kategorie>
```
`mandant anlegen` bekommt nur die Option `--rollen` (Satz der vergebbaren Rollen, setzt `verwaltung_rollen`) und legt nie
einen Benutzer an. `inhaber-einladen` ruft denselben Anwendungsfall `BenutzerVerwaltung.anlegen` wie die API, mit Akteur
`betreiber:<name>` (ohne Eskalationsschutz und Step-up, mit Formregeln, Höchstzahl, Protokoll, Alarm); Ausgabe nur die
Benutzerkennung, nie ein Passwort oder Link. `abgleichen` siehe Requirement 9.2. Das Dienstkonto braucht in diesem Weg die Secret-Datei
`keycloak_verwaltung_secret` im Wegwerf-Container (Compose-Dienst `api`). Der Notweg `kcadm.sh` aus dem README bleibt bestehen,
wenn Dienstkonto oder SMTP nicht bereit sind.
`verwaltung vorgang` siehe Requirement 6.10; `--grund` nimmt ausschliesslich eine feste `Verwaltungsgrund`-Kategorie an.

## Migration und Inbetriebnahme

### Vorbereitung (Aufgabe 21.2, 24.11.2026)
`docs/benutzer-migration-entwurf.md` beschreibt Vorprüfung, kontrollierte Übernahme, Nachprüfung und Rückfall.
Der Entwurf `tools/benutzer-migration-entwurf.py` verwendet das bestehende Abgleichkommando und bricht bei
Abweichungen oder Fehlern ab; eine begonnene Übernahme kann dennoch bereits Verzeichniszeilen geschrieben haben.
Für bestehende Inhaber ohne protokollierten Rollenvorgang, insbesondere den heutigen Inhaber im Betriebsmandanten,
ist `ROLLE_OHNE_VORGANG` zu erwarten; `UEBERNAHME` allein behebt den Befund nicht. Nach Entscheid Fabian vom
24.11.2026 dokumentiert der Betreibervorgang aus 21.2a die bestehende Rolle, ohne die strenge Abgleich-Regel
zu lockern oder Keycloak zu ändern. Danach folgen Prüflauf und Schreiblauf. Nur synthetisch getestet; Ausführung
und Abnahme bleiben bei Fabian, die Checkbox bleibt offen.

### Umsetzung (Aufgabe 21.2 Vorbereitung, 26.11.2026)

`tools/benutzer_migrationsplan.py` wertet eine ausschliesslich synthetische lokale Liste aus und meldet Mandanten-,
Rollen- und Identitätskonflikte. Er führt keine Abgleiche oder Schreibvorgänge aus; die Eingabe ist keine Quelle für
den Betriebszustand. Tests: `tools/tests/test_benutzer_migrationsplan.py`. Anleitung und Abgrenzung:
`docs/betrieb/benutzer-migration.md`. Der manuelle Nachweis nach Requirement 9.4 bleibt offen.

### Umsetzung (Aufgabe 21.2a, 24.11.2026)
`archiv benutzer inhaber-uebernehmen <code> --benutzer <uuid> --wer <uuid> [--ausfuehren]` prüft standardmässig
nur. Mit `--ausfuehren` dokumentiert es eine vorhandene Inhaberrolle unter der Mandantensperre mit Absicht und
Abschluss (`ROLLE_ZUWEISEN`, Anlass `UEBERNAHME`); Keycloak wird ausschliesslich gelesen. Die Prüfung wird unter
der Sperre wiederholt, und bereits dokumentierte Inhaber erzeugen keinen weiteren Vorgang. `--wer` ist eine
pseudonyme Betreiberkennung; das Protokoll enthält Kennungen und Rollen, keine persönlichen Angaben. Die
bestehende strenge Abgleich-Regel bleibt unverändert. Das Szenario `inhaber-uebernahme.feature` belegt den Ablauf
mit anschliessender Verzeichnisübernahme (6.3, 6.5, 9.4); weitere Tests prüfen Mandantengrenze und CLI-Fehler.

1. Realm-Änderungen und Dienstkonto auf Stufe A (19.3, [Fabian]); Realm-Export für Stufe B (19.2).
2. Migration der Datenbank (Changesets); Einstellungen: Werte aus Eigenschaften und `wissens_einstellung` in die Konfiguration
   (Version, Quelle `MIGRATION`), Verhalten unverändert (Requirement 1.5).
3. Abgleich für `urinet` (`archiv benutzer abgleichen urinet`): nimmt `fabian`, Mitarbeiter und Treuhänder in das
   Benutzerverzeichnis auf (`UEBERNAHME`) und meldet Abweichungen; Keycloak bleibt unverändert (21.2, [Fabian]).
4. Neue Mandanten: `mandant anlegen` → `inhaber-einladen`; die weiteren Benutzer lädt der Inhaber in der App ein.
5. Mandantenabbau (Spec 03, 8.3): Der Betreiber-Schritt «Mandant deaktivieren» deaktiviert zusätzlich alle Keycloak-Benutzer
   des Mandanten und beendet ihre Sitzungen (`archiv mandant benutzer-sperren <code>`); `MandantVerweigert` (403) wirkt ohnehin
   sofort. Nach der Frist von 30 Tagen löscht der Abbau die Keycloak-Benutzer des Mandanten; Protokoll und Benutzerverzeichnis
   werden zusammen mit dem Schema nach Spec 03, 8.3 und Spec 01, 10.9 behandelt. Die Namenssperre überlebt den Abbau (Req 3.4, Entscheid 21.11.2026, Weg A): Tabelle `benutzername_sperre(hash bytea primary key,
   erstellt timestamptz not null)` im Schema `public`; `hash` = HMAC-SHA-256 über den kleingeschriebenen Benutzernamen mit dem Salz
   `archiv.verwaltung.namenssperre-salz` (Secret-Datei, nie im Repo). Die Anlage schreibt den Eintrag in derselben Transaktion wie `ANLAGE`;
   die Prüfung liest zuerst die Sperrliste, dann Realm und Benutzerverzeichnis; der Mandantenabbau löscht die Tabelle nicht. Bestandsnamen
   werden mit einem Changeset aus dem Benutzerverzeichnis aller Mandanten eingetragen. Die Antwort 409 `BENUTZER_EXISTIERT` bleibt
   unverändert (kein Hinweis auf Quelle oder Mandant). Der Abgleich meldet Benutzer eines inaktiven Mandanten, die noch aktiv sind.
   - Umsetzung 19.7: Das Salz sind 32 zufällige Bytes, Base64-kodiert in der Secret-Datei `namenssperre_salz`. Die
     Datei muss dauerhaft erhalten bleiben; ein Austausch macht bestehende Sperren unprüfbar. `public.benutzername_sperre_status`
     enthält nur einen HMAC-Prüfwert des Schlüssels und markiert die abgeschlossene Bestandsmigration. Fehlt das Salz,
     bleibt das Changeset für den nächsten Start ausstehend; Anlegen und Mandantenabbau sind bis zur Migration gesperrt,
     der übrige Dienst startet weiter. Vor dem Löschen sichert der Abbau zusätzlich seither ins Verzeichnis aufgenommene
     Namen. Der Rollback belässt Sperrliste und Prüfwert, damit keine dauerhafte Sperre verloren geht. Die Pflichtprüfung
     im Deploy folgt mit der Bereitstellung der Datei in 19.3.
6. Rückfall: Die Verwaltung lässt sich abschalten (`archiv.verwaltung.aktiv=false`, Klasse (b)); Endpunkte antworten 404, Betrieb wie bisher
   per `kcadm.sh`.

## Testing Strategy
- JUnit ohne Quarkus: `Vergaberegeln`, `BenutzerStatusTest` (alle Paare), `EskalationTest` (vier Rollen als Akteur × vier als
  Ziel × vier als vergebene Rolle, auch selbst), `LetzterInhaberTest` (auch parallel), `RechteUebersichtTest` (jede Zelle
  gegen `Rechtematrix`), `EinstellungskatalogTest` (Grenzen, Standard, nur Klasse (a)), `EinstellungskatalogSchemaTest`,
  `EinstellungsInventarTest`, `VerwaltungProtokollTest` (kein Klartext), `KeycloakAdminPositivlisteTest`, `RollenGrenzeTest`,
  `KeinLoeschpfadTest` (erweitert), `SicherheitsHeaderTest`, `RealmExportTest` (Client, Rollen, Richtlinien, Ereignisse, kein
  Secret).
- Szenarien (Cucumber, `@spec-06`, `@req-<x.y>`) unter `features/verwaltung/`; Keycloak-Dev-Service mit dem Test-Realm (Dienstkonto
  ergänzt) und Mailpit (Dev-Service) für die Einladung; WireMock für Ausfälle von Keycloak (Zeitüberschreitung, 5xx, 401 des
  Dienstkontos, Schutzschalter).
- `VerwaltungIsolationIT`: zwei Mandanten (`urinet`, `vhf-gsk`), vier Rollen, alle Endpunkte der Verwaltung, auch
  Direktaufruf mit fremder ID, Suche, Protokoll, Antrag und Einladung.
- `ExportKeycloak` (Testcontainers): Dienstkonto hat nur die Rollen nach 5.2; Step-up mit `prompt=login` verlangt Passwort und
  TOTP; `auth_time` im Token; Lebensdauer 300 s.
- Browser (Playwright): Seiten ab 375 px, Dialoge, Fehlermatrix, `axe`; die Einladung bis zum Link nur im Test mit Mailpit.
- Migrationstest `EinstellungenMigrationTest` mit zwei Schemas; `BenutzerMigrationTest` (neue Changesets, Rollback).

## Folgeänderungen (in diesem PR nur als Verweise, Umsetzung in den Aufgaben)
| Wo | Änderung |
| --- | --- |
| Spec 01, requirements.md 2.6 | Absatz nach der Tabelle: Zeilen A20 bis A23 stehen in Spec 06, Requirement 4.1 (Tabelle bleibt unverändert; Test mit 19.5) |
| Spec 01, design.md | mit der jeweiligen Aufgabe: Fehlercodes (Tabelle), Aktionen (Tabelle Protokoll), `anlass`, Dienstkonto in «Sicherheit», Secret `keycloak_verwaltung_secret` in «Secrets und Konfiguration» |
| Spec 03, 3.5 | Entscheid der Rechte der Geschäftsstelle umfasst A20 bis A23 (Open Point) |
| Spec 04, design.md `/wissensbasis/einstellungen` | Nachtrag: nach Spec 06, 2.13 gleiche Mechanik wie die Konfiguration (entschieden 20.11.2026: ja) |
| Spec 05, requirements.md 7.6 und design.md | Verweis: `einstellungen.*` wächst nach Spec 06; Seiten der Verwaltung unter `/verwaltung/…` ergänzt Spec 06 (18.3 bleibt) |
| `tech.md` | Tag `@spec-06`; Dienstkonto und Secret `keycloak_verwaltung_secret` im Abschnitt Secrets |
| `docs/umsetzungsplan.md` | Zeile Spec 06, Wellen 19 bis 21 |
| `docs/adr/` | ADR-015 |
| README | Hinweis zu «Benutzer in Keycloak anlegen» (Notweg) mit Aufgabe 21.5 (bewusst nicht in diesem PR: eine Änderung an `README.md` erzwingt den vollen CI-Lauf statt «nur Spec») |

## Abgelehnte Optionen
- **Einzelne Rechte statt Rollen vergeben:** abgelehnt. Die Rechtematrix ist jede Zeile ein testbares Kriterium (ADR-009);
  frei kombinierte Rechte vervielfachen die Prüffälle (A1 bis A23 × Kombinationen), erschweren die Sicht «Was darf diese
  Person?» und öffnen einen Weg, sensible Rechte unbemerkt zu verteilen. Spätere Option: ein zusätzlicher Rollenname im
  Code mit eigener Matrix-Spalte, nie ein freies Recht.
- **Passwort oder Einmalpasswort über das Archiv anzeigen:** abgelehnt (heutiges Muster mit `kcadm.sh`): ein Passwort wäre
  im Browser, im Log und im Verlauf sichtbar.
- **Alarm-Empfänger in der Oberfläche (Klasse (a)):** zurückgestellt (Open Points); E-Mail-Adressen wären Personendaten in
  unveränderlichen Versionen. Möglich später als Verweis auf Benutzer statt Adresse.
- **Lesen früherer Versionen für alle Rollen:** abgelehnt; wie Spec 05, 7.2.
- **Benutzer-Import (CSV):** abgelehnt; Kosten und Missbrauch (Requirement 7.6), zwei bis drei Benutzer je Mandant.
- **Löschen ohne Frist oder mit Pseudonymisierung der Protokolle:** abgelehnt (siehe «Löschen und Datenschutz»).
- **Selbstregistrierung und «Passwort vergessen» durch den Benutzer:** bleiben aus (Spec 01).
- **Verknüpfen von Google-Konten durch das Archiv:** abgelehnt; es bräuchte die Google-Kennung `sub`; bleibt bei O.8.

## Open Points
- [entschieden 20.11.2026, Fabian: Empfehlung übernommen] Benutzerverwaltung im Mandanten `vhf-gsk` (kein Benutzer mit Rolle `inhaber`, Spec 03, 3.5;
  Requirement 4.1, Fussnote). Empfehlung: Betreiber verwaltet `vhf-gsk` per Admin-Kommando, A20 bis A23 für `geschaeftsstelle`
  403, bis Spec 03, 3.5 entscheidet.
- [entschieden 20.11.2026, Fabian: Empfehlung übernommen; Rechtsgrundlagen revDSG und GeBüV bestätigt Fabian oder der Datenschutzberater separat] Löschfrist 30 Tage und keine Pseudonymisierung der Protokolle (Rechtsgrundlagen revDSG und GeBüV
  durch Fabian oder den Datenschutzberater bestätigen). Empfehlung: 30 Tage, Deaktivieren als Standard, Pseudonymisierung
  nur mit der Löschfunktion (Spec 01, 9.9).
- [entschieden 20.11.2026, Fabian: ja] Einstellungen der Wissensbasis (A19) in die Konfigurationsversion überführen (Requirement 2.13).
  Empfehlung: ja, solange `PUT /wissensbasis/einstellungen` noch nicht umgesetzt ist (heute liest nur der Ingest die Tabelle
  `wissens_einstellung`); sonst Aufgabe 20.3 mit Migration.
- [entschieden 20.11.2026, Fabian: ja] Alarm-Empfänger und Monatsbudget des öffentlichen Chats bleiben beim Betreiber (Klasse (b)).
  Empfehlung: ja (Personendaten, Kostenhoheit).
- [entschieden 20.11.2026, Fabian: Option (a)] Rollenzuweisung des Dienstkontos: Requirement 5.2 verlangt `manage-users`, das die FGAP-Prüfung
  umgeht (Spike 19.1). Optionen: (a) `manage-users` behalten, der Archiv-Code ist die einzige Sperre auf die vier Archiv-Rollen
  (Ist-Stand, Realm-Export weist FGAP nicht aus); (b) `manage-users` durch feingranulare Rechte (FGAP v2 mit `manage`-Scope
  auf Benutzer und `map-role` auf die vier Rollen) ersetzen und Requirement 5.2 anpassen. Empfehlung: (a), solange (b) nicht
  gegen Keycloak 26.8.2 nachgewiesen ist.
- Aufgabe 19.1 klärt gegen Keycloak 26.8.2: feingranulare Admin-Rechte (`map-roles`) für das Dienstkonto, interne Adresse und
  Aussteller des Tokens, Rotation des Client-Secrets mit Überlappung, `auth_time` im Access-Token, Verhalten von
  `prompt=login` mit dem Cookie-Zweig des Browser-Flows, Aufruf `execute-actions-email` ohne vorhandenes Passwort.
- Grenzwerte (Katalog, Raten, Gültigkeiten) sind Vorschläge; sie gelten mit dem Merge dieses PR und sind Klasse (b), also ohne
  Codeänderung, nur per Konfiguration und Deploy anpassbar (`archiv.verwaltung.*`).

## Umsetzung 19.1 — Spike Keycloak 26.8.2

Der Dev-Service-Test bestätigt, dass der Issuer aus der Discovery-Antwort mit dem `iss`-Claim des Dienstkonto-Tokens
übereinstimmt. `GET /users?q=mandant:urinet` liefert nur Testbenutzer mit diesem Attribut; `GET /roles/inhaber/users`
liefert dagegen Inhaber aus beiden Testmandanten. Der Adapter muss daher weiterhin jede Antwort nach `mandant` filtern.
Das Dienstkonto erhält ein Token mit den direkt zugewiesenen Rollen `query-users`, `view-users` und `manage-users` sowie
der erwarteten `realm-management`-Audience. Im Test-Realm ist `view-users` zusammengesetzt und bringt zusätzlich
`query-groups` in den effektiven Token-Rollen mit.

Ein Aufruf der Admin-REST-API mit diesem Token (`GET /users?max=1`) antwortete zunächst mit HTTP 401, auch mit zusätzlich
zugewiesenem `realm-admin`. Ursache (Keycloak-Log, Test `KeycloakVerwaltungSpikeTest`): Keycloak 26.8 prüft die Audience der
Admin-API («Failed to verify identity token: Expected audience not available in the token»). Das Token braucht den Client-Scope
`kc-admin-api`, der die Audience `<Basis>/admin/realms/<Realm>` einträgt und den Scope `kc-admin-api` setzt. Der Scope ist im
Realm vorhanden, aber nicht Standard-Scope eines neuen Clients. Der Test weist beides nach: Ohne den Scope als Standard-Scope des
Dienstkontos antwortet die Admin-API mit 401, mit ihm mit 200. Die Vermutung eines Issuer-Fehlers ist damit widerlegt (der Issuer
stimmt). Folge für Aufgabe 19.2: Der Client `archiv-verwaltung` im Realm-Export muss `kc-admin-api` als Standard-Scope tragen
(`defaultClientScopes`), sonst scheitert jeder Aufruf des Adapters. Die Wirkung von FGAP ist weiterhin nur aus der Dokumentation
belegt, nicht durch einen Test.

Keycloaks [Dokumentation zu FGAP v2 für Version 26.8.2](https://github.com/keycloak/keycloak/blob/26.8.2/docs/documentation/server_admin/topics/admin-console-permissions/fine-grain-v2.adoc)
beschreibt `map-role` als Scope der Rollen-Ressource. Dieselbe Dokumentation hält fest, dass administrative RBAC-Rollen wie
`manage-users` die FGAP-Prüfung umgehen. Damit kann FGAP die Zuweisung auf die vier Archiv-Rollen nicht begrenzen, solange
Requirement 5.2 zugleich `manage-users` verlangt. Diese Rechtevorgaben widersprechen sich; bis zum Entscheid darf der
Realm-Export FGAP nicht als Begrenzung der Rollenzuweisung ausweisen.

Nicht nachgewiesen wurden die interne Compose-Adresse samt Backchannel-Issuer, überlappende Secret-Rotation, `auth_time`
in einem interaktiven Benutzertoken, `prompt=login` gegen den Cookie-Zweig und `execute-actions-email` ohne Passwort mit
`VERIFY_EMAIL`, `UPDATE_PASSWORD` und `CONFIGURE_TOTP`. Der Test-Realm führt keinen Browser-Flow- und SMTP-Nachweis aus;
diese Punkte bleiben vor der Realm-Änderung offen.

Stand Aufgabe 19.1: Nachgewiesen sind Mandantensuche, Rollenmitglieder, Issuer, Token-Rollen, die Ursache des 401 und der
erfolgreiche Dienstkonto-Aufruf. Offen sind interne Adresse und Backchannel, Secret-Rotation, `auth_time`, `prompt=login` und
`execute-actions-email`; dazu der Entscheid zu FGAP gegen `manage-users` (Open Points). Die Entscheide sind am 20.11.2026 gefallen (Open Points);
Aufgabe 19.2 beginnt mit den offenen Nachweisen oben.

### Nachtrag Umsetzung (Aufgabe 19.1, 24.11.2026)

Die oben als offen beschriebenen technischen Spike-Nachweise sind inzwischen mit 19.2 und 19.10 erbracht.
`RealmExportKeycloakTest.stepUpVerlangtFrischeAuthentifizierungUndPromptLoginErneuertAuthTime` prüft gegen den
importierten Realm den Step-up-Endpunkt, den unzureichenden SSO-Cookie und die erneute Anmeldung mit Passwort und TOTP.
`StepUpMitAuthTimeTest` prüft zusätzlich die Claim- und Zeitgrenzen; `benutzer-verwalten.feature` enthält Szenarien zu
`@req-7.2`. Die konkrete interne Compose-Verbindung mit korrektem Issuer und die automatische Ablaufzeit der
Secret-Überlappung sind nicht durch den synthetischen Test belegt und bleiben Betriebsnachweise in 19.3 [Fabian].

## Umsetzung 19.2 — Realm-Export und Tests

Der Export enthält das Dienstkonto mit `kc-admin-api` und den drei vorgesehenen Rollen; der Test-Realm ergänzt SMTP
an Mailpit. Der importierte Export und der reguläre Dev Service senden eine Einladung ohne vorhandenes Passwort mit den
drei erforderlichen Aktionen. Der interaktive PWA-Test weist `auth_time` beim ersten Login und unverändert bei SSO nach;
`prompt=login` verlangt Passwort und TOTP und liefert danach eine neuere Authentifizierungszeit. Für die erneute Anmeldung
wartet der Test auf ein neues TOTP-Zeitfenster, weil Keycloak die Wiederverwendung desselben Codes ablehnt.
Ein synthetischer Test weist die Secret-Überlappung und den Widerruf sowie den internen Backchannel mit korrektem
Issuer nach; die konkrete Betriebsverdrahtung und die automatische Ablaufzeit bleiben als nachgelagerte
Betriebsnachweise für 19.3 offen (Entscheid Fabian 21.11.2026).

Redirect, Web-Origin und Logout-Redirect des PWA-Clients verwenden im Realm-Export `${ARCHIV_BASIS_URL}`. Keycloak
liest den nicht geheimen Wert beim Import aus der Umgebung; Compose reicht ihn aus der externen Bundle-Konfiguration
weiter. Der Start bricht bei fehlender oder ungültiger HTTPS-Basisadresse ab. `schreibe-env.sh` schreibt den Wert aus
`HOST_ARCHIV` in die `.env` des Bundles (Nachbesserung Review PR #385); der Workflow bleibt unverändert. Der Export
enthält kein Dienstkonto-Secret; Keycloak erzeugt beim Erstimport eines. Der Test weist nach, dass damit ein Token
bezogen werden kann. Das tatsächlich verwendete Secret wird erst in 19.3 ausserhalb des Imports gesetzt; `start.sh`
liest oder übergibt es nicht. Ein bereits importierter Realm wird durch den Startimport nicht aktualisiert;
die einmalige Aktualisierung ist in 19.3 nachgelagert (Entscheid Fabian 21.11.2026).

### Nachweisstand 19.2 (24.11.2026)

Die Szenarien `@req-4.9` in `benutzer-verwalten.feature` weisen Rollenwechsel, erneuertes Token und Sperre nach.
`realm.feature` enthält für 7.4 weiterhin nur `@teilnachweis-7.4`: Passwortregeln, TOTP und Einladungsversand
sind geprüft, nicht aber der vollständige Einladungsablauf. Insbesondere fehlt das in 7.4 geforderte Kennzeichen
«abgelaufen» beim Status `EINGELADEN`. Aufgabe 19.2 bleibt deshalb offen; die Betriebsnachweise bleiben bei 19.3.
`JdbcBenutzerAktivitaet` berücksichtigt neben Anlage und Reaktivierung auch erfolgreich abgeschlossenes erneutes
Senden. `EinladungZeitTest` weist zwei Sendeläufe und einen fehlgeschlagenen dritten nach; nur der erfolgreiche
Versand aktualisiert das Datum. `einladungOffenSeit` allein ist trotzdem kein verlässlicher Ablaufnachweis:
Das Kennzeichen darf nicht ohne die tatsächliche Link-Lebensdauer abgeleitet werden. Anzeige und vollständiger
Nachweis bleiben offen.

Nachtrag 24.11.2026: Die Keycloak-Admin-Operation `execute-actions-email` erzeugt das Ablaufdatum im signierten
Aktionslink und antwortet bei Erfolg nur mit 204, ohne Token oder Ablaufdatum. Liste und Detail zeigen darum bei
offener Einladung den letzten bekannten Versand und «Ablauf nicht bekannt»; weder die aktuelle Konfiguration noch
das Versanddatum beweisen den Ablauf des tatsächlich verschickten Links. Das geforderte Kennzeichen «abgelaufen»
und sein vollständiger Nachweis zu 7.4 bleiben offen.

## Umsetzung (Aufgabe 19.2 Ablauf, 25.11.2026)

Changeset 141 ergänzt im Mandantenschema `benutzer_einladung` mit Versandzeit und Ablaufgrenze, einer positiven
Maximaldauer von sieben Tagen und Rollback. Die Ablaufgrenze wird aus derselben `Duration` berechnet, die der
Versandpfad an `execute-actions-email` übergibt. Gespeichert wird sie erst im Abschluss nach erfolgreichem Versand;
ein Versandfehler lässt den bisherigen Eintrag unverändert. Anlage, Reaktivierung, erneutes Senden, Zugang
zurücksetzen und E-Mail-Änderung (nur mit neuer Adresse, `VERIFY_EMAIL`) verwenden denselben Pfad; `KeycloakAdminAdapter.einladen`
ist der einzige Aufrufer von `execute-actions-email`, und jeder seiner fünf Aufrufer speichert im Abschluss. Die Versandzeit wird
unmittelbar vor `einladen` gemessen und an `speichern` übergeben: die gespeicherte Grenze liegt höchstens um die Versanddauer
früher als die echte, nie später («Nicht abgelaufen» wird nie zu lange gezeigt). Eine Realm-Konfiguration wird nicht als Ersatz für die konkrete Versanddauer gelesen.

Liste und Detail liefern `einladungGueltigBis`; fehlende Einträge bleiben bei Altbeständen unbekannt. Die Grenze
fliesst in den ETag ein. Der bestehende Mandantenkontext und die Rechte der Benutzer-API bleiben unverändert.
Die Oberfläche nennt den letzten Versand «Letzter Einladungsversand» und zeigt Ablaufdatum sowie «Abgelaufen»,
«Nicht abgelaufen» oder «Ablauf nicht bekannt». `EinladungZeitTest` belegt Anlage, Reaktivierung, erneutes Senden,
fehlgeschlagenen Versand und Altbestand; `BenutzerEtagTest` prüft die Versionsänderung. Die Browser-Szenarien
`@req-7.4` prüfen die drei Zustände in Liste und Detail bei 375 und 1280 px in hell und dunkel, einschliesslich
Überlauf- und axe-Prüfung. `VerwaltungCacheHttpTest` deckt die Benutzer-API und Mandantentrennung ab.

Schlägt nach erfolgreichem Versand nur das Speichern fehl, bleibt der alte Eintrag stehen; der Vorgang endet als `UNKLAR`
(Protokoll, Fehlermeldung ohne Personendaten) und die Vorgangssperre verhindert eine blinde Wiederholung. Der alte Eintrag
liegt vor der neuen Grenze und zeigt höchstens zu früh «Abgelaufen» (sichtbar, Link bleibt gültig), nie zu spät
«Nicht abgelaufen»; deshalb wird er nicht vorab gelöscht. Scheitert nach dem Versand eine Abschlussaktion, bevor der
Einladungseintrag gespeichert wird (`mitteilung.emailGeaendert` bei der E-Mail-Änderung oder `tokenWiderruf.setzen` beim
Zurücksetzen), bleibt die Ablaufgrenze ebenfalls unverändert und der Vorgang wird konservativ als `UNKLAR` behandelt.
`EinladungVersandpfadeTest` belegt je Pfad (Zugang zurücksetzen, E-Mail-Änderung) Erfolg, Fehlversand ohne Schreiben,
Namensänderung ohne Schreiben und den Fall «Versand ok, Speichern fehlgeschlagen».

«Abgelaufen» wird im Browser mit der Geräteuhr bestimmt (`einladungAblauf`); eine falsch gehende Uhr kann den Hinweis
verfälschen. Das gilt als bekannte Einschränkung: die Anzeige ist ein Hinweis, der Server prüft die Gültigkeit des Links
nicht über diese Anzeige. Changeset 141 liegt ausserhalb der Spuren 120–129 und 130–139; die Nummer ist frei.

Die Anleitungen in `frontend/public/anleitung/verwaltung.md` und `docs/anleitung-verwaltung.md` beschreiben die
gespeicherte Ablaufgrenze und das Verhalten bei fehlgeschlagenem Versand. Betriebsnachweise aus Aufgabe 19.3
bleiben bei Fabian.

## Umsetzung 19.4 — Keycloak-Adapter

`KeycloakAdminAdapter` ist nur im Profil `prod` aktiv; Dev und Tests verwenden den speicherbasierten Stub. Der Adapter
nutzt den JDK-HTTP-Client, eine feste Positivliste aus Methode und Pfad sowie Antworten bis 1 MiB. Er cached das
Client-Credentials-Token bis 30 Sekunden vor Ablauf, begrenzt Verbindung und Anfrage gemäss Konfiguration und erlaubt
höchstens zwei gleichzeitige Aufrufe. Schreibaufrufe werden nicht wiederholt; Leseaufrufe nach Transportfehler oder 5xx
höchstens einmal nach 200 ms. Drei Fehler innerhalb 30 Sekunden öffnen den Schutzschalter für 30 Sekunden.

Die Admin-Basisadresse kommt im Profil `prod` aus `ARCHIV_KEYCLOAK_ADMIN_URL`; ohne URL oder Dienstkonto-Secret meldet
der Adapter den Dienst als nicht erreichbar, ohne einen Ersatz-Endpunkt zu verwenden. Das Dienstkonto-Secret wird nur
aus `keycloak_verwaltung_secret` gelesen und von `SecretPruefung` für `api` und `kommando` verlangt, sobald
`archiv.verwaltung.keycloak.basis-url` gesetzt ist (Hotfix 21.11.2026, Deploy-Lauf 44922011116: ohne Secret im Bundle
startete die API in Stufe A in Schleife; Secret und Adresse kommen erst mit 19.3 ins Deploy). Ohne Adresse startet die
API, die Benutzerverwaltung meldet bis 19.3 `IDENTITAETSDIENST_NICHT_ERREICHBAR`. Eine eigene
`@HealthGroup("detail")` prüft, ob ein Token geholt werden kann; sie gehört weder zur Liveness noch zur Readiness.
WireMock-Tests decken Mandantenfilter, Zeitüberschreitung, 5xx-Wiederholung, 401, Schreibaufruf ohne Wiederholung und
Schutzschalter ab.

## Umsetzung 19.9 — Token-Widerruf (22.11.2026)

Das Changeset `044-token-widerruf` ergänzt `public.token_widerruf(benutzer, ab)`. `JdbcTokenWiderruf` liest und setzt
den Zeitpunkt monoton; der Worker entfernt Einträge, die älter als einen Tag sind. Der `ZugangFilter` prüft
Benutzer-JWTs nach der Rollenprüfung anhand von `iat` und lehnt widerrufene Tokens mit 401 `NICHT_ANGEMELDET` ab.
API-Tokens und Webseiten-Schlüssel verwenden weiterhin ihre bisherigen Prüfpfade. Der lokale Cache ist standardmässig
drei Sekunden gültig und auf höchstens fünf Sekunden begrenzt.

Nach erfolgreicher Sperre, Deaktivierung, Zugangsrücksetzung und Aufhebung einer Google-Verknüpfung wird der Widerruf
gesetzt. Das synthetische Szenario prüft ein altes Token am REST-Filter; weitere Tests decken Cache-Ablauf,
monotones Upsert, Aufräumen und die Wirkung vor der Aktionsberechtigung ab.
Das Changeset legt die absichtlich beim Rollback erhaltene Tabelle mit `IF NOT EXISTS` an; ein Integrationstest prüft
Update → Rollback → Update sowie den Erhalt der Widerrufe und Constraints.

Die Anbindung nach Rollenwechsel und Löschen folgt mit 19.11 beziehungsweise 19.12, wenn diese Endpunkte umgesetzt
werden. Die Checkbox für 19.9 bleibt bis zu diesen Anbindungen offen.

## Umsetzung (Aufgabe 19.9, 24.11.2026)

Die nachgelagerten Verwaltungsaktionen aus 19.11 und 19.12 setzen den Widerruf inzwischen ebenfalls. Das
`@req-4.9`-Szenario sperrt einen Testbenutzer mit zuvor verwendetem JWT, prüft zuerst HTTP 204 für die Sperre und
weist danach das alte JWT mit 401 ab; auch nach dem Entsperren bleibt dieses Token widerrufen. Beim Rollenwechsel
weist es die alte Version zurück, widerruft das zuvor verwendete JWT und prüft nach Erneuerung die Rolle
`treuhaender` sowie den Zugriff mit dem neuen JWT. Der Testbenutzer liegt dabei im selben Keycloak-Adapter wie der
Verwaltungsendpunkt; ein isolierter Testbenutzer im Stub würde die reale Tokenbindung nicht belegen.

JWT-`iat` hat Sekundenauflösung, der persistierte Widerrufszeitpunkt höhere Präzision. Ein unmittelbar in derselben
Sekunde erneuertes Token kann darum vorsorglich ebenfalls abgewiesen werden; der Rollenwechseltest erneuert nach
der nächsten `iat`-Sekunde und verlangt dann das neue Rollen-Claim. Der bestehende Cachetest prüft die Aktualisierung
eines zwischengespeicherten Negativbefunds nach Ablauf der Test-Cachezeit; die Produktionskonfiguration bleibt auf
höchstens fünf Sekunden begrenzt.

Die einzelne historische Beobachtung `200` statt `401` im lokalen Lauf zu PR #502 liess sich im ursprünglichen
`@req-4.9`-Szenario und im vollständigen Szenarienlauf nicht reproduzieren; ihre Ursache bleibt deshalb offen.
Ein beim Ausbau des Sperrtests reproduzierter `200` hatte eine andere, festgestellte Ursache: Der Test legte den
Zielbenutzer direkt in Keycloak an, während der Verwaltungsendpunkt noch den Identitäts-Stub verwendete; die
Sperre endete mit 404 und widerrief folglich kein Token. Der korrigierte Test nutzt den Keycloak-Adapter und
assertiert den erfolgreichen Sperrabschluss vor der Tokenprüfung.

## Umsetzung (Aufgabe 19.11, 22.11.2026)

Die Rechte-Übersicht liest die bestehende Rechtematrix. Bei keiner oder mehreren Archiv-Rollen meldet sie
`STATUS_KONFLIKT`; ein Rollenkonflikt lässt nur die Zuweisung einer eindeutigen Rolle zu. Der Rollenwechsel prüft
`If-Match`, Step-up, Eskalationsschutz und den letzten aktiven Inhaber unter der Vorgangssperre. Bei einer
Inhabervergabe ab zwei aktiven Inhabern entsteht stattdessen ein befristeter Antrag; nur ein anderer aktiver Inhaber
bestätigt ihn mit Step-up. Rollenzuweisungen widerrufen bestehende Tokens. Unsichere externe Teilwirkungen bleiben
`UNKLAR` und halten die Sperre. Alte Freitextgründe werden in Antragsantworten nicht ausgegeben.

Ein internes Ereignis kennzeichnet erfolgreiche Inhabervergaben; die Alarmzustellung folgt in 19.13. Die
Löschwirkung und die Bestätigung von Löschanträgen folgen in 19.12. Die Benutzeransicht liefert den Verweis und
Hinweis zu API-Tokens; die Anzeige in der Oberfläche folgt in 20.6/20.7.

## Umsetzung (Aufgabe 19.13, 23.11.2026)

Der Worker liest für den Abgleich den Realm seitenweise und ohne Personenangaben, bevor er je aktivem Mandanten den
Verwaltungsstand prüft. Er läuft beim Worker-Start und täglich um 01:20 Uhr Europe/Zurich, nicht auf Stufe P.
Abweichungen werden protokolliert und als Befunde im betroffenen Mandanten vorgemerkt. Ein ungeklärter Vorgang bleibt
bis zur Klärung gesperrt; ein späterer Abgleich allein schliesst ihn nicht ab.

Inhabervergaben und Schwellenübergänge werden mit dem Zugriffsprotokoll in derselben Transaktion als Alarm vorgemerkt.
Die Schwellen zählen das Protokoll im gleitenden Zehn-Minuten-Fenster unter einer mandantenbezogenen Transaktionssperre.
Eine endgültige 401- oder 403-Antwort des Dienstkontos wird unabhängig vom aufrufenden Vorgang vorgemerkt; bei einem
realmweiten Aufruf ohne Mandantenkontext für alle aktiven Mandanten. Der Überwachungstakt versendet die Mails.
`120-verwaltungsalarm-anspruch` ergänzt einen befristeten Versandanspruch; nach einem Prozessabbruch ist die Zustellung
erneut möglich. Ein Abbruch zwischen SMTP-Versand und Bestätigung kann eine zweite Mail auslösen, da SMTP keine atomare
Bestätigung mit der Datenbank bietet. Noch nicht zugestellte Abgleichbefunde bleiben auch bei zwischenzeitlicher
Behebung offen. Die Eingrenzung und Betriebsfolgen stehen in `docs/alarme.md`.

Die Szenarien prüfen Abweichungen und deren Zustellung für zwei Mandanten sowie fehlende und mehrdeutige
Mandantenzuordnungen und mehrere Rollen. Im Mandanten `vhf-gsk` erzeugt ein synthetischer Inhaber zusätzlich den
Befund `FREMDE_ROLLE`, da dort nur `geschaeftsstelle` vergeben werden darf.

## Vorbereitung (Aufgabe 19.3, 23.11.2026)

Compose bindet die Secret-Datei des Verwaltungsclients in die API und die SMTP-Secret-Datei in Keycloak ein; die
Admin-Adresse wird gleichzeitig gesetzt. Der Workflow-Diff unter `docs/betrieb/` muss vor einem Deploy auf den
Deploy-Workflow angewendet werden, damit das Bundle beide Dateien liefert. Die Realm-Vorlage soll Client, Scope,
Dienstkonto-Rollen, SMTP und Passwort-Richtlinie im bestehenden Realm einrichten. Nicht enthalten sind die übrigen
Realm-Änderungen und die Betriebsnachweise von 19.3.

Die Compose- und Secret-Prüfungen sind lokal grün. Der Test gegen einen frischen Keycloak scheiterte zweimal, weil
`mktemp -d` unter macOS das eingehängte Arbeitsverzeichnis nicht verwendete. Die Vorlage nennt dieses Verzeichnis nun
ausdrücklich; der vollständige Keycloak-Test und die Wirkung der Realm-Vorlage sind damit noch nicht nachgewiesen.
Die Aufgabe bleibt offen und die Vorlage darf erst nach erfolgreicher Prüfung verwendet werden.

## Nachtrag Umsetzung (Aufgabe 20.2, 23.11.2026)

Bis zur Überführung in 20.3 zeigt der Katalog die tatsächlich wirksamen Wissenswerte aus `wissens_einstellung`,
deren Herkunft und die instanzweiten Standards; `betrieb` zeigt das bisher wirksame Wissensbudget. Die neue
Schnittstelle lehnt Wissens-Patches und Rücksetzungen der Wissensgruppe mit einem erklärenden Befund ab; Änderungen
bleiben über `/wissensbasis/einstellungen` möglich. Dateiimport und Rücksetzung auf eine historische Version werden
auch abgelehnt, wenn sie Wissenswerte ändern würden oder bestehende eigene Wissenswerte sonst als zurückgesetzt
erscheinen könnten. Vorschau, App, Dateiimport und Betreiberkommando quittieren damit keine noch unwirksame
Wissensänderung. Aufgabe 20.3 übernimmt die bestehenden Werte und hebt diese Übergangssperre mit der Umstellung der
Verbraucher auf.

## Umsetzung (Aufgabe 20.2, 23.11.2026)

Die REST-Prüfungen decken `If-Match` nun auch für Vorschau und Rücksetzung ab; eine Rücksetzung mit nicht vorhandenem
Versionsstand oder unbekanntem Feld wird über den HTTP-Vertrag geprüft. Der Test der Einstellungsgrenze verwendet eine
kleine Grenze und sendet echte PATCH-Anfragen. Der JDBC-Test erzeugt Konfigurationsprotokolle über denselben
Protokolladapter wie der Schreibweg, damit Änderungen am Protokollformat die Ratenprüfung nicht unbemerkt umgehen.

## Umsetzung (Aufgabe 20.6, 23.11.2026)

Die Benutzerseiten verwenden ausschliesslich die Lese-Endpunkte aus 19.7 und 19.11. Der Menüpunkt und beide Routen
verlangen A21; ohne Recht zeigt der Direktaufruf «Nicht gefunden». Liste und Detail verwenden Karten, die
Rechte-Übersicht zeigt die Ergebnisse und Fussnoten der API als Tabelle je Gruppe. Ein Rollenkonflikt verhindert das
Laden der Rechte. Anträge sind lesend sichtbar; die Aktionen folgen in 20.7. API-Tokens und Webseiten-Schlüssel
werden nicht über die Benutzerverwaltung ausgegeben; ein Hinweis verweist auf die separate Token-Verwaltung.

Suche und Blättern nutzen die durch den REST-Vertrag begrenzte Seitengrösse 50. Ein voller letzter Abschnitt kann
einen zusätzlichen Aufruf ergeben, weil der Vertrag keine Gesamtzahl liefert. Fehler bleiben sichtbar und sind
wiederholbar; nach einem Fehler beim Blättern wird dieselbe Seite erneut geladen. Der Browser-Nachweis nutzt
synthetische REST-Antworten; die serverseitigen Rechte und die Mandantentrennung prüfen die Tests von 19.7 und 19.11.
Der manuelle Handy-Nachweis zu 8.2 bleibt bei 21.6.

Nachweisstand 24.11.2026: Die in #505 und #514 geprüfte Benutzerliste und das Detail sind weiterhin durch
`benutzer-lesen-pwa.feature` und Angular-Tests abgedeckt; #531 ergänzt die Browser-Prüfung der eingebundenen
Benutzeraktionen. Die Browser-Szenarien verwenden synthetische Antworten und prüfen 375/1280 px, beide Farbschemata,
axe, Tastatur und den Direktzugriff ohne A21. Die manuelle Prüfung von 8.2 und 8.7 bleibt bei 21.6 [Fabian];
die Checkbox 20.6 bleibt deshalb offen.

Nachtrag (Abnahme Verwaltung, 26.11.2026): Die Rechte-Übersicht ist je Gruppe als native Tabelle mit den Spalten
«Recht», «Ergebnis» und «Hinweis» umgesetzt. `scope="col"` und `scope="row"` kennzeichnen die Tabellenköpfe; Ergebnisse
bleiben als Text sichtbar, Fussnoten stehen in der Hinweis-Spalte. Zellinhalte umbrechen bei 375 px. Der gezielte
Browser-Nachweis prüft diese Struktur sowie axe und horizontalen Überlauf bei 375 und 1280 px in beiden Farbschemata.

Die Review-Nachbesserung verwendet die globalen Bausteine für Lade-, Leer- und Rechtezustände. Fehler in Liste,
Anträgen, Rollen und Rechten bleiben mit einem gezielten Wiederholknopf sichtbar.

## Umsetzung (Aufgabe 20.5, 24.11.2026)

Die Einstellungsseite zeigt den Katalog und merkt Änderungen, Rücksetzungen einzelner Felder oder Gruppen und
Einstellungen einer früheren Version zunächst als Eingaben vor. Auch eine frühere Version wird über die gemeinsame
Vorschau und den bestätigten Merge-Patch gespeichert; andere Konfigurationsteile bleiben unverändert. Fehlt bei einer
alten Version die Einstellungsgruppe, gelten die Standards. Kennungen zeigt der Vergleich ohne Werte.

Für Step-up liegt die bestätigte Änderung vorübergehend im `sessionStorage` des Tabs, einschliesslich Eingaben und
ETag, höchstens zehn Minuten zur Wiederholung gültig. Eine zufällige Kennung bindet sie an den konkreten, erfolgreich
geprüften OIDC-Rückruf; Benutzer und Mandant müssen übereinstimmen. Vor der einmaligen Wiederholung wird sie gelöscht.
Ein Neuladen ohne erfolgreichen Rückruf löst keine Wiederholung aus. Der Server prüft Rechte, Bestätigung und ETag erneut.

## Umsetzung (Aufgabe 20.3, 23.11.2026)

Die Wissenseinstellungen werden auch bei fehlender oder vollständig leerer Tabellenzeile als Konfigurationsversion
mit Quelle `MIGRATION` übernommen; nicht gesetzte Werte bleiben geerbt. Die bisherige Tabelle
bleibt als Spiegel für bestehende Verbraucher und den Rückweg erhalten. Der bisherige PUT verwendet die gemeinsame
Version, Bestätigung und Step-up; ein unverändert zurückgesendeter effektiver Zeitplan bewahrt teilweise geerbte Werte.
Ein teilweise eigener Zeitplan übernimmt fehlende Teile aus dem instanzweiten Zeitplan, soweit dieser darstellbar ist,
sonst aus dem Katalogstandard. Der Katalog zeigt den effektiven Wert und weist auf den nicht darstellbaren Zeitplan hin.
Die Wissensroute begrenzt den Empfang wie die übrigen Einstellungsrouten auch ohne Inhaltslänge.

Entscheid Fabian vom 23.11.2026: Nicht darstellbare bestehende Werte werden auf den Katalogstandard gesetzt,
ihre alten Werte in `wissens_einstellung_migration` gesichert und die ersetzten Pfade ohne Werte im Zugriffsprotokoll
vermerkt; es gibt keinen Startabbruch.

## Umsetzung (Aufgabe 19.12, 23.11.2026)

Die Löschvorschau zählt Protokolleinträge und unterschiedliche Dokumente mit Bezug zum Benutzer im eigenen Mandanten.
Die Löschung verlangt einen deaktivierten Zugang, die abgelaufene Frist, einen kategorisierten Grund und Step-up.
Ab zwei aktiven Inhabern entsteht ein befristeter Antrag, den nur ein anderer aktiver Inhaber bestätigen kann; die
Voraussetzungen werden unter der Vorgangssperre erneut geprüft. Keycloak beendet die Sitzungen und entfernt den
Benutzer, das Archiv widerruft Tokens und entfernt den veränderlichen Status. Protokoll, Benutzerverzeichnis,
Namenssperre und Dokumentverweise bleiben bestehen. Bei unklarer externer Wirkung bleibt der Vorgang gesperrt.

Der Test der Vier-Augen-Löschung verwendet den Keycloak-Testdienst auch für die lesenden Identitätsabfragen: Der
bisherige Identitäts-Stub kannte die im Test-Keycloak angelegten Akteure nicht. `Loeschvorschau` hat einen eindeutigen
OpenAPI-Modellnamen, damit die Clientgenerierung das bestehende Wissensimport-Modell `Anzahl` nicht umbenennt.

## Umsetzung (Aufgabe 21.3, 23.11.2026)

`VerwaltungIsolationIT` prüft die Verwaltungsendpunkte mit echten Test-Realm-Tokens und einem synthetischen
Identitätsdienst in beiden Mandantenrichtungen. Fremde Ziele und Anträge bleiben unsichtbar und unverändert;
auch Suche, gefälschte Mandantenangaben und Protokolle bleiben auf den Tokenmandanten beschränkt. Ein eigener
Beispielverband wird zusätzlich mit einem Test-Realm-Benutzer geprüft. Die zwölf Kombinationen aus den drei Rollen
ohne Verwaltungsrecht und A20 bis A23 weisen HTTP 403 und einen Verweigerungseintrag nach.

Ein paralleler JUnit-Test hält eine Rollenänderung an der externen Wirkung an: Ein zweiter Aufruf erhält
`STATUS_KONFLIKT`, danach verhindert `LETZTER_INHABER` die Entfernung des letzten aktiven Inhabers. Das bestehende
Cucumber-Szenario prüft zusätzlich konkurrierende Aufrufe zweier Inhaber. `EskalationTest` deckt auch jede
Selbstzuweisung ab; Rollen-, Rechtematrix-, Endpunkt- und Keycloak-Ausfalltests ergänzen die Nachweise.

## Umsetzung (Aufgabe 20.4, 23.11.2026)

Die beiden Aufräumdienste lesen die versionierte Aufbewahrung erst innerhalb des geprüften Mandantenkontexts.
Das öffentliche Branding verwendet ausschliesslich die vom Betreiber konfigurierte Domain-Zuordnung und liest nur
Name und Farbe des zugeordneten aktiven Mandanten; unbekannte Domains bleiben neutral. Änderungen sind unmittelbar
sichtbar, Logo und Sprache bleiben Betreiberkonfiguration.

Changeset 129 übernimmt für bestehende Mandanten die darstellbaren bisherigen Eigenschaftswerte in eine neue
`MIGRATION`-Version und synchronisiert den Wissensspiegel. Bereits eigene Werte bleiben erhalten. Nicht als ganze
Katalogmonate darstellbare Chatfristen bleiben geerbt und verwenden weiterhin die unveränderte ISO-Periode; so wird
keine Frist erfunden oder verkürzt. Dasselbe gilt für nicht katalogkonforme Startwerte, die sich nicht in das Abbild
übernehmen lassen. Der Rollback lässt Version und Protokoll stehen; die bisherigen Eigenschaften bleiben verfügbar.

## Umsetzung (Aufgabe 20.7, 24.11.2026)
Einladen, Profil, Statusaktionen, Rollenwechsel und Löschen sind in Liste und Detail eingebunden und über A22/A23
begrenzt; unbekannte Rechteergebnisse blenden aus (fail closed). Verwaltungsaktionen laufen nie über die
Offline-Warteschlange; es gibt weder Passwort noch Einladungslink in der Oberfläche.

**Step-up-Fortsetzung (Req 8.5), vorsichtigere Auslegung als bei den Einstellungen (20.5).** Das Muster von 20.5
(Eingaben im `sessionStorage`) trägt hier nicht: Die Aktionen an Benutzern enthalten Namen, E-Mail-Adressen und die
Namensbestätigung des Löschens, also persönliche Daten. Darum gilt: Bei `STEP_UP_NOETIG` (401, Sitzung bleibt bestehen,
Interceptor unverändert) speichert `BenutzerFortsetzen` im Tab-`sessionStorage` Aktion, Kennung des Ziels, ETag und
Codes (Grund, Rolle) sowie Kennungen von Akteur und Mandant; für die Einladung gilt die begrenzte Ausnahme unten.
Unzulässige Inhalte lehnt die Prüfung vor dem Speichern ab. Wie bei 20.5 bindet eine zufällige Kennung die Fortsetzung
an den erfolgreich geprüften OIDC-Rückruf (`fortsetzungEntnehmen`); Akteur und Mandant müssen übereinstimmen, die
Fortsetzung gilt höchstens zehn
Minuten, wird beim Übernehmen gelöscht und löst ein Neuladen ohne Rückruf nicht aus. Rückkehr ist die Detailseite des
Ziels (beim Einladen die Liste).
- **Sperren, Entsperren, Deaktivieren, Reaktivieren, Zugang zurücksetzen, Einladung erneut senden, Google lösen,
  Rolle ändern:** Sie tragen nur Codes. Nach der frischen Anmeldung sendet die Komponente die Aktion genau einmal selbst,
  aber nur, wenn Ziel und Zustand noch passen (die Aktion ist weiterhin angeboten, bei der Rolle gilt derselbe ETag
  wie vor dem Step-up, sonst Meldung «Daten geändert» und keine Sendung). Die erste Sendung wurde laut Req 8.5 nicht
  ausgeführt. Verlangt auch die Wiederholung wieder ein Step-up, leitet die Oberfläche nicht noch einmal weiter,
  sondern meldet, dass die Aktion nicht ausgeführt wurde (keine Schleife).
- **Löschen, Profiländerung:** Eingaben (Benutzername zur Bestätigung, Namen, Adressen) werden nicht gespeichert.
  Nach der Anmeldung öffnet das Löschen die Vorschau und den Dialog neu (Benutzername und Grund werden erneut erfasst,
  bewusst auch als erneute Bestätigung einer nicht umkehrbaren Aktion); das Profil zeigt den Hinweis, dass die Eingaben
  neu erfasst werden müssen. Das Absenden ist dann die einmalige Wiederholung durch den Benutzer. Das weicht
  vom Wortlaut «sendet die Aktion danach erneut» ab, bleibt aber innerhalb von Req 8.5 und 7: Die erste Aktion wurde
  nicht ausgeführt, die zweite genau einmal.

**Nachtrag KBEINLADUNGUX, 14.12.2026 (Entscheid Fabian):** Die Einladung ist hiervon eng begrenzt ausgenommen, damit
eine frische Anmeldung nicht die bereits ausgefüllte Form verwirft. Nur die fünf geprüften Formularwerte werden zusammen
mit der Fortsetzung im Tab-`sessionStorage` gehalten, maximal zehn Minuten und 2048 UTF-8-Bytes. Sie sind an Akteur,
Mandant und die einmalige Kennung des erfolgreichen OIDC-Rückrufs gebunden. Sie werden beim Übernehmen, bei Abmeldung,
Sitzungsablauf oder ungültigem bzw. abgebrochenem OIDC-Rückruf gelöscht. Die PWA füllt die Form wieder aus, sendet aber
nicht automatisch: Die Person prüft die Angaben und löst «Einladung senden» nochmals aus. Für andere Benutzeraktionen
bleiben Namen, Adressen und Freitext vom Step-up-Speicher ausgeschlossen. Die Step-up-Prüfung und ihre Gültigkeit
bleiben unverändert.

**`BESTAETIGUNG_NOETIG` (409).** Die Benutzer-API (OpenAPI) kennt keinen Bestätigungsparameter und das Backend löst den
Code für Benutzeraktionen nicht aus; es gibt also nichts, was die Oberfläche bestätigen und erneut senden könnte. Sie
zeigt deshalb eine eigene Meldung mit den geprüften Texten der Auswirkung (höchstens fünf, je höchstens 300 Zeichen,
nur als Text) und sendet nichts erneut. Bekommt die API später einen Bestätigungsparameter, wird daraus der
Auswirkungsdialog wie bei den Einstellungen.

Nachweise: Browser-Szenarien `@req-8.4`/`@req-8.6` (Profil, Rollen, Löschen, Einladen auf 375/1280 px in hell/dunkel mit
axe und Überlaufprüfung) und `@req-8.5` (Step-up für Sperren, Rolle, Löschen, Profil; Bestätigung; Nachweis, dass nichts
Persönliches in den Browser-Speicher geschrieben wird); Einheitstests der Fortsetzung, der Fehlerbehandlung und der
Komponenten. Offen bleibt der manuelle Nachweis auf dem Handy [Fabian] (Req 8.2, Aufgabe 21.6).

Nachtrag (26.11.2026): `BenutzerLoeschen` zeigt bei `409 STATUS_KONFLIKT` die eigene Meldung aus
`benutzerAktionsfehler` als Alert, meldet keine erfolgreiche Löschung und gibt die Aktion wieder frei. Der gezielte
Angular-Test deckt diesen Löschpfad ab; die bestehende Fehlerübersetzung genügt, daher ist keine Produktänderung nötig.

## Umsetzung (Aufgabe 21.4, 24.11.2026)

Die Bestandsaufnahme ergab, dass Zeitgrenzen, Wiederholungen und Schutzschalter bereits in
`KeycloakAdminAdapterTest` geprüft werden; `ProblemAbbildungTest` deckt `Retry-After`, und die bestehenden Verwaltungs-
Szenarien prüfen Step-up, Raten, Medientyp, Protokoll und Kompensation. `VerwaltungVorgangTest` prüft den vollständigen
Betreiber-Aufruf bis zum Einmal-Link aus Mailpit. Die Einladung im Szenario trägt zusätzlich `@req-9.5`; die
Mandantenisolation und Eskalation bleiben durch die Tests aus Aufgabe 21.3 belegt.

Die Prüfung deckte fehlende Clickjacking-Header auf. `SicherheitsHeaderRoute` setzt deshalb auf allen Antworten
`Content-Security-Policy: frame-ancestors 'none'` und `X-Frame-Options: DENY`; `SicherheitsHeaderTest` prüft diese
Header sowie, dass ein Ausfall des Verwaltungs-Identitätsdienstes die API-Readiness nicht verändert und in der
Detail-Health sichtbar bleibt.
### Nachtrag (Folge aus PR #529, 24.11.2026)

`BenutzerAbgleichenKommando` beendet auch bei `IDENTITAETSDIENST_FEHLER` mit Exit-Code 3: eine Ablehnung des
Dienstkontos ist nach Requirement 9.2 ein technischer Fehler, keine Abweichung im Abgleich. Der Aufrufpfad ist mit
einem Abgleich-Fehler geprüft. Das Szenario `@req-9.1` führt nun `InhaberEinladenKommando.ausfuehren` aus und prüft
Mandantenkontext, Inhaber-Rolle, Betreiberkennung sowie die datensparsame Terminalausgabe; der tatsächliche
Einladungsfluss über Keycloak und Mailpit bleibt durch `VerwaltungVorgangTest` und `RealmExportKeycloakTest` belegt.

## Umsetzung (Aufgabe 21.5, 24.11.2026)

Die Betreiberanleitung stimmt mit dem auf `main` verfügbaren normalen Verwaltungsweg und den Benutzeraktionen aus 20.7
überein; das README behält `kcadm.sh` als Notweg. Alarmhinweise und die dokumentierten Wechselwege der Geheimnisse
verweisen auf die passenden Nachweise, ohne tatsächliche Zugangsdaten oder Verwahrorte aufzunehmen. Ungeprüfte
Rotationsdetails und die Befüllung der Notfallunterlagen bleiben als Betreiberaufgaben in 19.3 und 21.6 offen.

Nachtrag 26.11.2026: Die drei Dokumente unterscheiden den auf Stufe A belegten Erstaufbau der Secrets und die eingerichtete
Passkey-Realm samt Ereignis-Probe von der weiterhin offenen Secret-Rotation, Überlappungsdauer und bestätigten Offline-Verwahrung.
Die Anleitung verlinkt auf die Keycloak-Vorlagen unter `deploy/infomaniak/keycloak/`; `/opt/archiv-werkzeuge` ist als Ablagepfad
der Hilfsdateien festgehalten. Zugangsdaten, Hostnamen, IP-Adressen und Mail-Adressen bleiben ausserhalb des Repositorys.

## Umsetzung (Aufgabe 24.3 Vorlage, 25.11.2026)
Vorbereitung für die Inbetriebnahme auf Stufe A; Aufgabe 24.3 bleibt offen ([Fabian]: Ausführung auf der VPS, Related Origins, Gerätetest).
- **Vorlage:** `deploy/infomaniak/keycloak/passkey-einrichten-vorlage.sh` zieht die Änderungen von Aufgabe 24.1 aus `deploy/keycloak/realm-export.json`
  auf einem früher importierten Realm per `kcadm.sh` nach: Richtlinie `webAuthnPolicyPasswordless*`, Teilflow `browser-passkey-otp`
  (Bedingung `conditional-credential` mit Konfiguration `otp-nur-ohne-passkey` und TOTP-Formular) in `browser-totp-pflicht-formulare`,
  Required Actions `webauthn-register-passwordless` und `delete_credential`, Rollen `manage-account` und `view-profile` für `account-console`.
  Der Export hängt den Passkey-Weg nicht über den Realm-`browserFlow` ein, sondern ersetzt das direkte TOTP-Formular im Formular-Flow durch
  den bedingten Teilflow; die Vorlage folgt dem, lässt `browserFlow` und alle anderen Flows unberührt und legt den Teilflow vollständig an,
  bevor sie das direkte TOTP-Formular entfernt (nie ein Zustand ohne zweiten Faktor).
- **Wiederholbar und vorsichtig:** `--pruefen` liest nur (Exit 0 nichts zu tun, 10 Änderungen nötig). Bei unerwartetem Zustand (anderer
  `browserFlow`, andere Relying-Party-ID, unerwartete Ausführungen, mehrdeutige Clients) bricht sie mit Exit 1 ab. Nach dem Einrichten prüft sie sich im
  selben Lauf nach. Die Relying-Party-ID kommt aus `ARCHIV_PASSKEY_RP_ID` (nur Host, validiert, nie im Repo).
- **Auslegung Req 10.7:** Die Ereignistypen `UPDATE_CREDENTIAL` und `REMOVE_CREDENTIAL` setzt die Vorlage nur mit `--ereignisse`.
  Entscheid von Fabian (25.11.2026): Die Ereignisse werden aktiviert, der Standardaufruf auf der VPS enthält `--ereignisse`
  (`docs/passkey-inbetriebnahme-checkliste.md`). Sind die Ereignisse des Realms ausgeschaltet oder `enabledEventTypes` leer, bricht die Vorlage ab.
  Vermerk, keine Änderung der Requirements.
- **Betrieb:** `jq` fehlt im Keycloak-Image (geprüft); die Anleitung (`deploy/infomaniak/keycloak/README.md`, «Passkey-Realm nachrüsten») holt eine
  statische `jq`-Datei aus einem auf Digest festgelegten Hilfs-Image und hängt sie nur lesend ein. Das Hilfsskript `vorlage-ausfuehren.sh`
  meldet `kcadm` am Realm `master` mit dem Passwort aus der Secret-Datei `keycloak_admin` an (`KC_CLI_PASSWORD` nur im Prozess, nie im Befehl).
  Dasselbe Muster gilt für die Vorlage 19.3 (`verwaltung-einrichten-vorlage.sh`).
- **Nachweis:** Stub-Test (`test/passkey-einrichten-vorlage-test.sh`) und Echt-Test gegen ein Wegwerf-Keycloak 26.8.2 mit dem Realm vor 24.1
  (`test/passkey-einrichten-keycloak-test.sh`, optional mit Browser-Prüfung per virtuellem Authenticator); Ergebnis im PR. Nicht belegt (beim ersten Lauf auf der VPS prüfen, Prüfzeilen im README): Ausführung auf der VPS, der
  `docker compose run`-Aufruf, Lesbarkeit der Secret-Datei für Benutzer 1000, Erreichbarkeit von `ghcr.io`.

### Umsetzung (Aufgabe 24.3 Inbetriebnahme, 25.11.2026)

Fabian hat die Passkey-Inbetriebnahme auf Stufe A ausgeführt (`passkey-einrichten-vorlage.sh --ereignisse`: Prüflauf Exit 10, Einrichten
Exit 0 mit 18 Änderungen, Nachprüfung Exit 0, Wiederholung «nichts zu tun»). Auf iPhone und Mac bestätigt: Passwort-und-TOTP-Rückfall,
Related Origins (`/.well-known/webauthn`: 200, JSON, richtige Origin, keine Weiterleitung), Passkey einrichten, anmelden, Step-up und
entfernen, «Zugang zurücksetzen» mit «Passkeys löschen» sowie TOTP bei Passwortanmeldung trotz Passkey. Auf der VPS damit belegt:
Ausführung, `docker compose run`-Aufruf, Secret-Lesbarkeit für Benutzer 1000, `ghcr.io`, `jq` im Container; die Werkzeuge liegen in
`/opt/archiv-werkzeuge` (als root ist `$HOME` für Benutzer 1000 nicht durchsuchbar). Die Probe `UPDATE_CREDENTIAL` und
`REMOVE_CREDENTIAL` im Ereignisprotokoll ist ebenfalls belegt (siehe «Ereignis-Probe», «Beleg»); Req 10.7 ist auf Stufe A belegt.

## Umsetzung (Aufgabe 24.3 Ereignis-Probe, 25.11.2026)
Hilfsmittel für die Probe aus Req 10.7. Die Abnahme von 24.3 ist erfolgt (Fabian, 25.11.2026, siehe «Inbetriebnahme»); die Probe der Ereignisse ist am 25.11.2026 auf der VPS belegt (siehe «Beleg»).
- **Skript:** `deploy/infomaniak/keycloak/ereignisse-auflisten-vorlage.sh` listet im Wegwerf-Container (Muster wie `passkey-einrichten-vorlage.sh`,
  Anmeldung über `vorlage-ausfuehren.sh`) die Benutzerereignisse des Realms `urinet-archiv` per `kcadm.sh get events`. Die Admin-Konsole ist über
  Traefik nicht öffentlich. Parameter `--typ` (mehrfach, Standard `UPDATE_CREDENTIAL,REMOVE_CREDENTIAL`), `--max` (Standard 20, höchstens 200), `--seit` (Tage, Standard 1).
- **Datensparsam (Req 9):** Ausgabe nur Zeit (UTC), Typ, `userId` (UUID) und Client, dazu je Typ eine Summenzeile; nie Benutzername, E-Mail, IP-Adresse
  oder Details. Rein lesend (nur `get`). Exit 0 = Ereignis gefunden, 3 = keines, 1 = Fehler, auch bei ausgeschalteten Ereignissen oder nicht aktiviertem Typ.
- **Nachweis:** Stub-Test (`test/ereignisse-auflisten-vorlage-test.sh`) und Echt-Test gegen ein Wegwerf-Keycloak 26.8.2
  (`test/ereignisse-auflisten-keycloak-test.sh`, mit virtuellem Authenticator ein echtes `UPDATE_CREDENTIAL`). Anleitung: README, «Passkey-Ereignisse auflisten». Keine Änderung der Requirements.
- **Beleg (25.11.2026, Stufe A):** Lauf auf der VPS mit `--typ UPDATE_CREDENTIAL --typ REMOVE_CREDENTIAL` im Realm `urinet-archiv`, Exit 0. Ergebnis (eine Benutzerkennung,
  Client `account-console`, Zeiten UTC): 13:12:00Z `UPDATE_CREDENTIAL` (erste Einrichtung), 16:01:23Z `REMOVE_CREDENTIAL` (Entfernen in der Kontoverwaltung), 16:03:09Z und
  16:03:48Z `UPDATE_CREDENTIAL` (zwei neue Passkeys); Summen `UPDATE_CREDENTIAL` 3, `REMOVE_CREDENTIAL` 1. Damit ist Req 10.7 auf Stufe A belegt, auch `REMOVE_CREDENTIAL`
  im Echtbetrieb. Keine Benutzerkennung in den Dateien.

## Umsetzung (Aufgabe 24.4 Link zur Kontoverwaltung, 25.11.2026)
- **Ziel (Req 10.1):** Ein angemeldeter Benutzer findet den Einstieg zur Passkey-Einrichtung, ohne die Keycloak-Adresse zu kennen. Die
  WebAuthn-Registrierung bleibt in der Kontoverwaltung von Keycloak (`webauthn-register-passwordless`); die App baut sie nicht nach.
- **Stelle:** Kopfzeile der App (`app.html`), links neben dem Benutzer, nach «Hilfe». Sie ist auf jeder Seite sichtbar (auch in «Erfassen»,
  wo der Link wegen `target="_blank"` nie navigiert und keine Aufnahme verliert) und braucht keinen neuen Hauptmenüpunkt. Bausteine nach
  `docs/oberflaeche/README.md`: `.knopf` mit Symbol `schluessel`, auf breiten Bildschirmen mit Text, unter 600 px nur das Symbol (Name für
  Screenreader bleibt). Keine Farbe ausserhalb der Tokens, kein Hinweis oder Banner (freiwillig, kein Aufdrängen).
- **Adresse:** `kontoverwaltungUrl()` (`gemeinsam/anmeldung/kontoverwaltung.ts`) leitet `<Aussteller>/account` aus `UMGEBUNG.oidc.aussteller`
  ab, derselben Konfiguration, die die Anmeldung nutzt; kein neuer Betriebswert, kein Eintrag im Repo ausser dem bestehenden Aussteller.
- **Link:** `<a target="_blank" rel="noopener noreferrer">`; zugänglicher Name «Passkey einrichten (öffnet die Kontoverwaltung in einem
  neuen Tab)» beginnt mit dem sichtbaren Text. Sichtbar nur bei `anmeldung.angemeldet()`, für alle Rollen, ohne Anzeige von Gerätedaten.
- **Anleitung:** `erste-schritte-passkey.md` und `erste-schritte.md` nennen den Knopf statt «die Person, die Ihren Zugang eingerichtet hat».
- **Nachweis:** Komponententests (`app.spec.ts`, `kontoverwaltung.spec.ts`); Browser-Szenario `@req-10.1` in
  `features/verwaltung/passkey-einstieg-pwa.feature` (mit Attrappe, ohne echtes Keycloak: Knopf sichtbar, neuer Tab zeigt die Kontoverwaltung,
  die App-Seite bleibt, ohne Überlauf und axe-Befund bei 375/1280 px, hell/dunkel).
- **Nachtrag (Aufgabe 26.4, 28.11.2026):** Der Einstieg liegt jetzt auf «Mein Konto» («Passkeys verwalten»,
  `…/account/account-security/signing-in`), die Kopfzeile zeigt «Passkey einrichten» nicht mehr (Spec 06, Req 11.2, 11.4).
  Das Szenario `@req-10.1` prüft den Einstieg auf «Mein Konto».

## Mein Konto (Requirement 11, Entscheid Fabian 28.11.2026)
- **Route:** `/konto`, nur mit Anmeldung, ohne Recht der Rechtematrix; kein Menüpunkt in der Seitenleiste, Einstieg ist das
  Benutzerelement der Kopfzeile (Link mit `aria-current` auf der Seite). Keine neue REST-Operation: Angaben aus dem Token.
- **Aufbau:** je Abschnitt eine Karte in der Reihenfolge Angaben zur Person, Anmeldung und Sicherheit, Darstellung, Hilfe
  und Einführung, Dieses Gerät, Abmelden. Bestehende Dienste weiterverwenden: `FarbschemaService` (kennt `system`,
  `hell`, `dunkel`), `kontoverwaltungUrl()`, Einführung (Spec 07), Warteschlange (Spec 01, Requirement 4), `abmelden()`.
  Mit Mandant und Rolle bietet «Darstellung» zusätzlich «Startseite anpassen» (`/?anpassen`, Spec 12, Req 4.7).
- **Kontoverwaltung:** Die Adressen der vier Einstiege werden aus dem Aussteller abgeleitet. Welche Pfade oder Keycloak-
  Aktionen die eingesetzte Version dafür anbietet, wird gegen ein Wegwerf-Keycloak geprüft und hier festgehalten; ein
  Einstieg ohne verlässliche Adresse führt auf die Startseite der Kontoverwaltung. Einschränkungen nach 11.5 gehören in
  den Realm-Export (Benutzerprofil, Rollen der Kontoverwaltung), nicht in die App.
- **Lokale Daten:** Eine Funktion löscht genau die in 11.9 genannten Schlüssel des angemeldeten Benutzers; sie leert nie
  den ganzen Speicher des Browsers und rührt die Datenbank der Warteschlange nicht an.

### Folgeänderungen (mit der Umsetzung nachführen)
| Dokument | Änderung |
| --- | --- |
| Spec 06, 10.1 und Aufgabe 24.4 | Einstieg zum Passkey liegt auf «Mein Konto» statt in der Kopfzeile; Szenario anpassen. |
| Spec 07, design.md E3 und «Kopfzeile» | «Hilfe» steht neben dem Benutzerelement; der Farbschema-Knopf nur noch ohne Anmeldung. |
| Spec 07, 3.5 und 5.5 | «Einführung erneut zeigen» zusätzlich auf «Mein Konto». |
| `docs/anleitung/`, Hilfe-Katalog | Seite «Mein Konto» beschreiben, Texte zu Kopfzeile, Abmelden und Passkey anpassen. |

## Umsetzung (Aufgabe 26.1, 28.11.2026)
- **Kopfzeile (Req 11.1, 11.2):** Das Benutzerelement ist ein Link auf `/konto` (`aria-current="page"` auf der Seite), für
  jeden angemeldeten Benutzer, auch ohne Mandant, Rolle oder Kontoverwaltung. Zugänglicher Name ohne `aria-label`: ein nur
  für Screenreader sichtbares «Mein Konto: », danach der sichtbare Text (Name, Rolle, Mandant); so enthält der Name den
  sichtbaren Text (WCAG 2.5.3, axe `label-content-name-mismatch`). Unter 960 px bleiben die Initialen sichtbar, Name, Rolle
  und Mandant sind nur sichtbar ausgeblendet. Angemeldet entfallen Farbschema-Knopf, «Passkey einrichten» und «Abmelden»;
  ohne Anmeldung bleibt der Farbschema-Knopf, bei abgelaufener Sitzung «Abmelden».
- **Seite:** `konto/konto-seite.*`, Route mit `anmeldungGuard` (nur Anmeldung, kein Recht der Rechtematrix; ohne Anmeldung
  zur Startseite mit `ziel`), Titel «Mein Konto». Je Abschnitt eine Karte; ab 1100 px zweispaltig. Keine Anfrage an die API.
- **Angaben (11.3):** aus dem Access-Token `name`, `preferred_username`, `email`, Rolle und `mandant` (`Benutzer` um
  `benutzername` und `email` ergänzt); fehlende entfallen, `sub` und Token erscheinen nie.
- **Darstellung (11.6):** Segment «Wie das Gerät», «Hell», «Dunkel» über `FarbschemaService.waehlen()`; «Wie das Gerät»
  entfernt den Schlüssel `archiv.farbschema`, eine gespeicherte Wahl gilt weiter.
- **Hilfe und Einführung (11.7):** nur mit Mandant und Rolle, wie `/hilfe` (Spec 07, 5.5): «Einführung erneut zeigen»
  (`/?einfuehrung`, `neuBeginnen()`) und «Anleitung öffnen» (`/hilfe`).
- **Abmelden (11.10):** Dienst `Abmeldung` (Entwürfe verwerfen, `AnmeldungService.abmelden()`), derselbe für die Kopfzeile
  bei abgelaufener Sitzung.
- **Nachweis:** `konto-seite.spec.ts`, `abmeldung.spec.ts`, `app.spec.ts`; `features/verwaltung/mein-konto-pwa.feature`
  (`@req-11.1` bis `@req-11.12` ohne 11.5, axe bei 375 und 1280 px in hell und dunkel, keine schreibende API-Anfrage).

## Umsetzung (Aufgabe 26.2, 28.11.2026)
- **Geprüft** gegen ein Wegwerf-Keycloak `26.8.2-3` mit dem Realm-Export (synthetische Benutzer, keine Betriebswerte).
  Kontoverwaltung `keycloak.v3`, Routen laut `content.json` des Bundles `keycloak-account-ui-26.8.2`: `""` (Persönliche
  Angaben), `account-security/signing-in` (Anmeldung: Standardauthentifizierung = Passwort, Zwei-Faktor-Authentifizierung
  = Einmalcode, Passwortlos = Passkeys), `account-security/device-activity` (Geräteaktivität: Sitzungen ansehen und
  beenden), `account-security/linked-accounts` (nur mit aktivem Identitätsanbieter). Eine eigene Adresse je Anmeldeart gibt
  es nicht. Die tiefen Adressen überstehen die Anmeldung (Browser mit neuer Sitzung, Passwort und TOTP, die Adresse bleibt).
- **Einstiege (11.4):** `kontoverwaltungEinstiege()` leitet aus dem Aussteller ab: «Passkeys verwalten», «Passwort ändern»
  und «Einmalcode (Authenticator) verwalten» → `…/account/account-security/signing-in`, «Angemeldete Geräte» →
  `…/account/account-security/device-activity`. Application Initiated Actions (`kc_action`) sind bewusst nicht der Weg: Sie
  laufen über den Client der App mit Rücksprung, nicht als Tab der Kontoverwaltung. Offline sind die Einstiege deaktivierte
  Knöpfe mit Hinweis (`aria-describedby`); ohne Kontoverwaltung entfällt der Abschnitt.
- **Grenzen (11.5), Befund:**
  - Benutzername, E-Mail und Mandant: im Benutzerprofil schon nur für `admin` änderbar; die Account-REST-Schnittstelle
    antwortet `400 error-user-attribute-read-only`.
  - Vor- und Nachname waren für Benutzer änderbar (`["admin", "user"]`, Review PR #88). Jetzt nur noch `admin` im Export und
    in `realm-test.json` (Ansehen bleibt). Bestehende Realms: `deploy/infomaniak/keycloak/konto-einschraenken-vorlage.sh`
    (README «Kontoverwaltung einschränken»); sie entfernt nur `user` aus den Bearbeitungsrechten und erweitert strengere
    Rechte nie (Nachbesserung Review #743). Der Lauf auf Stufe A steht aus. `NameAusAnmeldung` (Spec 01) nutzt weiter den
    Benutzernamen, das bleibt richtig.
  - Rollen: Die Kontoverwaltung hat keine Schnittstelle dafür; das Token von `account-console` trägt nur `manage-account`
    und `view-profile`.
  - Google verknüpfen: Der alte Weg (`GET /account/linked-accounts/{alias}?providerId=…`) ist in 26.8 abgeschaltet (404
    «Legacy client-initiated account linking is disabled»). Der neue Weg (`kc_action=idp_link:<alias>`) braucht die
    Pflichtaktion `idp_link`; der importierte Export registriert sie nicht, ein neu angelegter Realm hätte sie aktiv. Die
    Vorlage schaltet sie ab, die Tests prüfen, dass sie nicht aktiv ist.
  - **Google lösen:** `DELETE /account/linked-accounts/{alias}` verlangt in 26.8.2 nur `manage-account` (geprüft am
    Bytecode von `LinkedAccountsResource.removeLinkedAccount`: Rolle, Verknüpfung vorhanden, nicht an eine Organisation
    gebunden, nicht der letzte Anmeldeweg); Probe: `204`, auch bei deaktiviertem Google-Anbieter. **Entscheid Fabian
    28.11.2026:** Das Lösen durch den Benutzer selbst ist erlaubt (es entzieht nur einen Anmeldeweg; Passwort plus
    Einmalcode bleiben), selbst verknüpfen bleibt ausgeschlossen; 11.5 und Spec 01, 2.27 sind angepasst. Keycloak hält das
    Lösen als Benutzerereignis `REMOVE_FEDERATED_IDENTITY` fest (im Realm aktiv, Tests prüfen es). Die Sitzungen enden dabei
    nicht von selbst; 2.27 verlangt das nur nach dem Lösen durch den Admin (Auslegung im PR).
  - Zweiter Faktor: Entfernt die Person den Einmalcode (Kontoverwaltung oder Account-REST), führt die nächste Anmeldung mit
    Passwort in die Pflichtaktion `CONFIGURE_TOTP`; ein Direct Grant ohne Code liefert kein Token. Die Pflichtaktion
    `delete_account` ist aus.
- **Nachweis:** `RealmExportKeycloakTest#kontoverwaltungAendertKeineStammdatenUndVerlangtDenZweitenFaktor` (Export),
  `RealmExportTest#benutzerprofilBehaeltSeineBerechtigungen`, `features/verwaltung/kontoverwaltung-pwa.feature`
  (`@req-11.5`, Test-Realm, mit Lösen und Ereignis), `test/konto-einschraenken-keycloak-test.sh` (auch mit strengerem
  Ausgangszustand).

## Umsetzung (Aufgabe 26.3, 28.11.2026)
- **Dieses Gerät (11.8):** Die Zahl kommt aus `WarteschlangeService.eintraege()`, derselben Menge wie die Liste in
  «Erfassen»: eigene Aufnahmen (Benutzer und Mandant) und solche ohne Benutzer, die die nächste Anmeldung mit A1 übernimmt;
  Aufnahmen anderer Benutzer oder Mandanten nie. Den Link zur Liste gibt es nur mit A1 (sonst ist «Erfassen» gesperrt).
- **Lokale Einstellungen entfernen (11.9):** Dienst `LokaleEinstellungen` nach der Rückfrage (Inline-Bestätigung wie in
  «Erfassen»): `archiv.farbschema`; der eigene Einführungsvermerk (`vermerkEntfernen`, nur die Kennung
  SHA-256 von `<mandant>:<sub>`, andere und ein unlesbarer Wert bleiben); die eigenen Entwürfe des Eingangskorbs im
  `sessionStorage` (`benutzerLoeschen`, Präfix mit der eigenen Benutzer-ID, Marker nur wenn eigener) und
  `archiv.branding.<Domain dieser Seite>` (das angezeigte Erscheinungsbild bleibt bis zum Neuladen). Nie der ganze Speicher,
  nie IndexedDB, keine Abmeldung.
- **Nachweis:** `konto-seite.spec.ts`, `einfuehrung-vermerk.spec.ts`; Szenarien `@req-11.8`, `@req-11.9` (IndexedDB zählt
  danach dieselbe Aufnahme).

## Umsetzung (Aufgabe 26.4, 28.11.2026)
- Folgeänderungen der Tabelle oben erledigt: 24.4 (Nachtrag dort, Szenario `passkey-einstieg-pwa.feature` auf «Mein
  Konto»); Spec 07 design.md E3, «Kopfzeile» und Hilfe-Katalog; Spec 07 3.5 und 5.5 (Änderung im PR ausgewiesen);
  Anleitung `erste-schritte.md`, `erste-schritte-passkey.md`, neu `erste-schritte-konto.md` («Mein Konto», Pfad `/konto`);
  `docs/oberflaeche/README.md`, `tech.md` (Farbschema), `docs/passkey-inbetriebnahme-checkliste.md`. Die Anleitung liegt
  nach Spec 07, 7.1 unter `frontend/public/anleitung/`, nicht unter `docs/anleitung/` (gibt es nicht).
- Angepasste Szenarien: Anmeldung wartet auf das Benutzerelement statt «Abmelden» (`anmeldung.mjs`,
  `einfuehrung-start.mjs`); «Abmelden» über «Mein Konto» (`anmeldung-pwa.feature`, `erfassen-handy-pwa.feature`).

## Nachbesserung Review PR #743 (28.11.2026)
- **11.5 und Spec 01, 2.27:** nach Entscheid Fabian 28.11.2026 angepasst (Lösen erlaubt, Verknüpfen nur durch den Admin);
  `kontoverwaltung-pwa.feature` trägt `@req-11.5`, 26.2 ist abgehakt.
- **Vorlage:** entfernt nur `user` aus den Bearbeitungsrechten von Vor- und Nachname; der Test beginnt mit einem strengeren
  Nachnamen (für niemanden änderbar), der unverändert bleibt.
- **Vermerk (11.9):** `vermerkEntfernen` entfernt nur Einträge mit der eigenen Kennung und lässt alle übrigen roh stehen,
  auch unlesbare und weitere Felder des Werts.
- **Zähler (11.8):** nur mit Mandant und Recht A1; der Text nennt, dass auch ohne Anmeldung aufgenommene Aufnahmen zählen.
- **Ablauf offline (11.11):** Läuft die Sitzung ab, während «Mein Konto» offline offen ist, bleibt die Seite stehen
  (`app.ts`, wie bei «Erfassen»), zeigt einen Hinweis und keine Angaben, Einstiege und Einführung mehr; Darstellung, «Dieses
  Gerät» (für den zuletzt angemeldeten Benutzer, nur im Arbeitsspeicher wie die Warteschlange) und «Abmelden» bleiben.
  Sobald das Gerät wieder online ist, geht es zur Anmeldung mit `/konto` als Ziel. Der Wächter bleibt unverändert: Nach dem
  Neuladen gibt es keine Anmeldung mehr, `/konto` führt dann zur Anmeldung. «Abmelden» braucht für Keycloak eine Verbindung
  (wie bisher in der Kopfzeile).
- **Zugänglicher Name (11.1):** «Mein Konto (<Benutzername>): » vor dem sichtbaren Text.
- **Fehler beim Entfernen (11.9):** Farbschema, Entwürfe, Erscheinungsbild und Vermerk melden Speicherfehler; die Seite
  zeigt dann einen Fehlerhinweis statt der Erfolgsmeldung.

## Umsetzung (Aufgabe 46.61, 09.12.2026)
- **Zugang erneuern:** Zurücksetzen und Reaktivieren verwenden denselben Keycloak-Ablauf: Konto zuerst deaktivieren, PWA-Sitzungen und -Einwilligung widerrufen, die Google-Verknüpfung lösen, alle Credential-Typen löschen und die Einrichtungsaktionen setzen. Keycloak stellt den Einmal-Link nur für aktive Konten aus; darum wird das Konto erst nach dem Entfernen der alten Anmeldewege aktiviert und direkt danach die Einladung ausgelöst. Schlägt ein Schritt fehl, wird die Sperre erneut gesetzt und der Fehler weitergegeben. Der Anwendungs-Token-Widerruf wird vor der Keycloak-Wirkung und nach ihrem erfolgreichen Abschluss gesetzt; scheitert der zweite Widerruf, greift die Kompensation.
- **Oberfläche und Vertrag:** Der Dialog nennt die vollständige Entfernung; es gibt keine Passkey-Option. Der Endpunkt akzeptiert nur einen leeren JSON-Körper. Protokolliert wird weiterhin ausschliesslich die Zahl entfernter Passkeys.
- **Nachweis:** `KeycloakAdminAdapterTest`, `RealmExportKeycloakTest`, `features/verwaltung/benutzer-verwalten.feature`, `features/verwaltung/benutzer-lesen-pwa.feature` und gezielte Frontend-Komponententests.

**Bekannte Eigenschaft (Review-Rest SR-B2-02):** Scheitert ein Teilschritt von «Zugang zurücksetzen», bleibt das Konto gesperrt. Sobald der unklare Vorgang geklärt ist, führt eine berechtigte Person «Zugang zurücksetzen» direkt erneut aus, ohne vorher zu entsperren (3.19, seit 28.1). Das Vorgehen ist bis zum erfolgreichen Abschluss zu wiederholen; erst dann gilt der Zugang als erneuert. Bereits versandte, noch gültige Einladungslinks werden nicht widerrufen und bleiben bis zum Ablauf gültig. Die offene Frage, ob «Zugang zurücksetzen» auch bei gesperrten Konten möglich sein soll, hat Fabian am 27.12.2026 mit Ja entschieden (Aufgabe 28.1).

## Umsetzung (Aufgabe 28.1, 27.12.2026)
Entscheid Fabian 27.12.2026: «Zugang zurücksetzen» ist auch bei `GESPERRT` möglich (3.19). Vorher ergab es 409; man musste
entsperren und liess damit für kurze Zeit die alten Zugangsdaten wieder gelten.
- **Ablauf bei `GESPERRT`:** Token-Widerruf setzen, Konto in Keycloak (erneut) deaktivieren, Sperre durch Fehlversuche aufheben,
  dann `zugangErneuern` wie bisher (Aktivierung erst nach dem Entfernen der alten Zugangsdaten). Der Sperrvermerk in
  `benutzer_status` entfällt erst in der Abschlusstransaktion, zusammen mit Einladungsablauf und Protokoll.
- **Fehler:** Die Kompensation deaktiviert zuerst das Konto, beendet dann die Sitzungen und widerruft zuletzt die Tokens, auch
  wenn erst die Abschlusstransaktion scheitert und auch das Konto vorher aktiv war. Jeder Schritt läuft auch nach einem Fehler
  des vorherigen (z. B. Datenbank aus, Keycloak erreichbar); der ursprüngliche Fehler bleibt. Jeder Kompensationsfehler wird
  zusätzlich ohne Personendaten als eigene Logzeile mit Vorgang, Schritt und Fehlerklasse festgehalten. Wo der ursprüngliche
  Fehler `suppressed` unterstützt, werden Folgefehler auch dort angehängt; bei `FachFehler` ist das deaktiviert. Ist auch
  Keycloak nicht erreichbar, kann das Konto dort aktiv bleiben, aber ohne die alten Zugangsdaten und mit Sperrvermerk.
  Der Vermerk bleibt, der Vorgang ist `UNKLAR` und sperrt wie bisher weitere Verwaltungsvorgänge des Mandanten; 27.1 klärt nur
  Anlegen und Löschen, dieser Fall braucht eine manuelle Prüfung.
- **Veraltete Ansicht:** Jedes Zurücksetzen verlangt `If-Match` mit dem `ETag` der Ansicht (Muster 3.18, der `ETag` enthält den
  Status), geprüft unter der Vorgangssperre. Eine Sperre, die ein anderer Inhaber inzwischen gesetzt hat, ergibt darum 412 statt
  einer stillen Aufhebung. Die Prüfung gilt für jeden Status, weil der Client eine neue Sperre nicht kennen kann. Eine noch
  offene ältere App-Version ohne Header erhält 428 und muss neu geladen werden.
- **Nur in Keycloak deaktiviert** (kein Vermerk, z. B. nach einem gescheiterten Zurücksetzen eines aktiven Kontos): Das Archiv
  zeigt dies als `GESPERRT` und schreibt den Vermerk (Grund `SONSTIGES`) vor der ersten Aktivierung.
- **Gleiche Regeln wie «Entsperren»:** A22 und Step-up; «Entsperren» kennt weder Grund noch Vier-Augen-Bestätigung.
  Zusätzlich gelten beim Zurücksetzen das Verbot des Selbstzugriffs und die E-Mail-Grenze je Ziel. Ein gesperrter
  Inhaber zählt nicht als aktiver Inhaber; die Prüfung 4.7 betrifft darum wie bei `SPERREN` nur aktive Konten.
- **Vorübergehende Sperre bei `AKTIV`/`EINGELADEN`:** unverändert; Zurücksetzen war dort schon möglich und lässt die
  Wartezeit von Keycloak ablaufen, «Entsperren» hebt sie sofort auf.
- **Protokoll:** Feld `vorherGesperrt: true` im Eintrag `ABGESCHLOSSEN` von `ZUGANG_ZURUECKSETZEN` (JSON, kein Changeset).
- **Oberfläche:** Knopf bei `GESPERRT`, Sperrhinweis im Dialog. Die App sendet den `ETag` des Stands, den
  der Dialog gezeigt hat; bei 412 zeigt sie einen Hinweis und lädt die Angaben neu. Nach dem Step-up setzt sie nur fort, wenn der
  gemerkte `ETag` noch stimmt.
- **Nachweis:** `BenutzerZugangZuruecksetzenTest`, `BenutzerStatusTest`, `ProtokollDetailsTest`,
  `features/verwaltung/benutzer-verwalten.feature` (`@req-3.19`), `benutzer-statusaktionen.spec.ts`, `benutzer-statusdialog.spec.ts`, `benutzer.spec.ts`.

## Umsetzung (Nachbesserung Review PR #1360)

Vor der Zielbenutzerabfrage liest `KeycloakAdminAdapter` den konfigurierten Realm und prüft, dass die Antwort ein Objekt
mit exakt passendem Realm-Namen ist. Jede nicht erfolgreiche oder unerwartet geformte Antwort bricht die Klärung ab;
erst danach wird der Zielbenutzer gelesen. Beim Abschluss einer Anlage wird zusätzlich die protokollierte Zielrolle
gegen die Realm-Rollen geprüft. Fehlende Rollenangabe oder eine Abweichung lässt Vorgang und Sperre unverändert.

Ausnahme ist die ausdrücklich rollenlose Vier-Augen-Anlage über `anlegenOhneRolle`: Ein offener Antrag
`INHABER_ROLLE` für genau dieses Ziel weist diesen Ablauf nach. Der Betreiberabschluss bestätigt dabei nur die
Benutzeranlage; die Rollenzuweisung bleibt dem separaten Vier-Augen-Antrag vorbehalten. Die Ausnahme wird weder auf
andere Vorgangstypen noch auf erledigte Anträge erweitert.
