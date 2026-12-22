# Requirements Document — 15 Lesezugriff per API-Token
## Einleitung
Diese Spec beschreibt einen lesenden Zugriff auf das Archiv per API-Token, damit Fabian von seinem Mac
aus ohne Browser-Anmeldung Dokumente suchen, ihre Metadaten lesen und ihre Dateien abrufen kann.
Grundlage ist Fabians Auftrag vom 22.12.2026. Heute kennt das Archiv API-Tokens nur mit den Scopes
`generator` und `import` (Spec 01, 2.5) sowie die Webseiten-Schlüssel `webseite-lesen` und
`webseite-erfassung` (Spec 03, 12.1; ADR-014). Lesen ist bisher nur angemeldet über die Web-App
möglich (Keycloak, Spec 01, 2.1).

**Status:** Entwurf. Die offenen Entscheide OD-1 bis OD-12 stehen in der
[Entscheidvorlage](entscheidvorlage.md) und werden in Aufgabe 49.1 festgehalten. Bis dahin sind
alle Kriterien, die einen Entscheid voraussetzen, mit `[offen: OD-n]` markiert und gelten mit der
Empfehlung der Vorlage nur als Vorschlag. Dieser Entwurf ändert weder Code noch bestehende Specs;
die Folgeänderungen an Spec 01, Spec 13, ADR-009, ADR-014, `tech.md` und
`docs/geheimnisse-rotieren.md` stehen in `design.md` und werden mit Aufgabe 49.2 nachgeführt.

Leitplanken: Der Lesezugriff ist kein neuer Parallelweg. Er verwendet die bestehenden Endpunkte,
Services, Sichtbarkeitsregeln (Spec 01, 2.3 und 2.6), das Zugriffsprotokoll (Spec 01, Requirement
10) und die Token-Prüfung (Spec 01, 2.5). Ein Lese-Token kann nichts ändern, nichts erfassen und
nichts auslösen, was Kosten beim Sprachmodell verursacht.

Die Kriterien folgen EARS auf Deutsch. Jedes Kriterium nennt seinen Nachweis. Vorgesehene
Cucumber-Szenarien liegen unter `backend/src/test/resources/features/sicherheit/lesezugriff/`,
tragen `@spec-15` und die Kriterien-Tags `@req-x.y`. Ausnahmen verwenden «Nachweis: JUnit»,
«Nachweis: Dokument» oder «Nachweis: manuell [Fabian]» wie in Spec 01. Alle Testdaten sind
synthetisch.

## Glossar
- **Lese-Token** – API-Token mit Scope `lesen`, gebunden an genau einen Mandanten.
- **Lesestufe** – höchste Vertraulichkeit (`NORMAL`, `INTERN` oder `PERSONAL`), die ein Lese-Token
  sehen darf; bei der Ausstellung festgelegt ([offen: OD-2]).
- **Halter** – die Person, auf die ein Lese-Token ausgestellt ist; sie steht im Benutzerverzeichnis
  (Spec 01, 10.10) zur Kennung `token:<id>`.
- **Abfrage-Skript** – lokales Skript auf dem Mac, das das Token aus dem Schlüsselbund liest und die
  Lese-Endpunkte aufruft.

---

### Requirement 1: Scope `lesen`
**User Story:** Als Inhaber möchte ich ein Token, das nur lesen kann, damit ein Verlust höchstens
Einsicht, aber keine Änderung am Archiv erlaubt.

#### Acceptance Criteria
1. Das Archiv SOLL einen Scope `lesen` für API-Tokens nach Spec 01, 2.5 kennen: gebunden an einen
   Mandanten, gespeichert nur als HMAC-SHA-256 mit dem bestehenden Pepper, widerrufbar. Nachweis:
   JUnit (`ApiTokenScope`, Prüfwert) und Cucumber (`@req-1.1`).
2. Ein Lese-Token SOLL ausschliesslich die in Requirement 3 genannten lesenden Endpunkte erreichen;
   an jedem anderen Endpunkt SOLL das Archiv mit HTTP 403 antworten und den Versuch als `VERWEIGERT`
   protokollieren (Spec 01, 10.7). Nachweis: `EndpunktWaechterTest` (Liste der zugelassenen
   Endpunkte) und Cucumber (`@req-1.2`, je ein schreibender Endpunkt aus A1, A6–A10).
3. Ein Lese-Token SOLL keine HTTP-Methode ausser `GET` und `HEAD` verwenden können, auch nicht an
   einem zugelassenen Pfad. Nachweis: `EndpunktWaechterTest`.
4. Ein Lese-Token SOLL nie die Webseiten-Schnittstelle `/public/` und nie die Endpunkte der Scopes
   `generator`, `import`, `webseite-lesen` oder `webseite-erfassung` erreichen; umgekehrt SOLL
   kein anderes Token die Freischaltung für `lesen` nutzen. Nachweis: Cucumber (`@req-1.4`).
5. Ein Lese-Token SOLL kein Recht aus der Rechtematrix A5 bis A37 erhalten, ausser A2 bis A4 im
   Rahmen seiner Lesestufe (Requirement 4). Nachweis: Dokument (Nachtrag ADR-009) und Cucumber
   (`@req-1.5`).

### Requirement 2: Ausstellung, Ablauf und Widerruf
**User Story:** Als Inhaber möchte ich Lese-Tokens kontrolliert ausstellen und jederzeit sperren
können, damit ein verlorenes Gerät nicht dauerhaft Zugriff behält.

#### Acceptance Criteria
1. Das Archiv SOLL ein Lese-Token nur über das Betreiber-Kommando
   `archiv token erstellen <mandant> <name> lesen` mit Ablaufdatum, Lesestufe und Halter ausstellen;
   die Verwaltung der App (A14) SOLL den Scope `lesen` beim Erstellen ablehnen
   ([offen: OD-11]). Nachweis: JUnit (`TokenKommando`) und Cucumber (`@req-2.1`, A14 lehnt ab).
2. Ein Lese-Token SOLL immer ein Ablaufdatum `gueltig_bis` tragen; ein Aufruf ohne Ablaufdatum oder
   mit einem Ablauf über der Höchstdauer ([offen: OD-6]) SOLL mit Exit 1 enden und nichts anlegen.
   Nachweis: JUnit (`TokenKommando`).
3. WENN ein Lese-Token nach seinem Ablauf oder nach dem Widerruf verwendet wird, DANN SOLL das
   Archiv mit HTTP 401 `NICHT_ANGEMELDET` ohne Details antworten, ab der nächsten Anfrage und ohne
   Prüf-Cache (Spec 01, 2.5). Nachweis: Cucumber (`@req-2.3`).
4. Das Archiv SOLL den Klartext eines Lese-Tokens nur einmal bei der Ausstellung ausgeben und ihn nie
   speichern, loggen, in Fehlermeldungen, Protokolle, Metriken oder Antworten aufnehmen. Nachweis:
   JUnit (Logprüfung) und Dokument (Spec 13, Prüfbereich B16).
5. Der Inhaber SOLL Lese-Tokens mit Name, Halter, Lesestufe, Ablauf und letzter Verwendung sehen und
   widerrufen können (A14); das Verlängern des Ablaufs SOLL die Höchstdauer einhalten. Nachweis:
   Cucumber (`@req-2.5`).
6. WENN der Token-Pepper rotiert wird, DANN SOLLEN Lese-Tokens wie alle API-Tokens ungültig werden
   und neu ausgestellt werden müssen. Nachweis: Dokument (`docs/geheimnisse-rotieren.md`).

### Requirement 3: Lesende Endpunkte
**User Story:** Als Fabian möchte ich vom Mac aus suchen, Metadaten lesen und Dateien abrufen,
damit ich Belege ohne Browser finde und weiterverarbeiten kann.

#### Acceptance Criteria
1. Das Archiv SOLL einem Lese-Token die bestehende Suche `GET /api/v1/dokumente` im Modus Volltext
   mit allen Filtern aus Spec 01, 14.2 öffnen; der Modus `hybrid` SOLL mit HTTP 400
   `ANFRAGE_UNGUELTIG` abgelehnt werden ([offen: OD-4]). Nachweis: Cucumber (`@req-3.1`).
2. Das Archiv SOLL einem Lese-Token `GET /api/v1/dokumente/{id}` (Metadaten) öffnen. Nachweis:
   Cucumber (`@req-3.2`).
3. Das Archiv SOLL einem Lese-Token `GET /api/v1/dokumente/{id}/datei` mit den Varianten `pdfa` und
   `original` öffnen; `arbeitsfassung` und `ansicht=vorschau` SOLLEN mit HTTP 400 abgelehnt werden
   ([offen: OD-3]). Nachweis: Cucumber (`@req-3.3`).
4. Das Archiv SOLL einem Lese-Token das Lesen der Dokumentarten (`GET /api/v1/dokumentarten`) öffnen,
   damit Filter nach Art möglich sind. Nachweis: Cucumber (`@req-3.4`).
5. Das Archiv SOLL einem Lese-Token die Datei als Stream über die API ausliefern, nie als
   vorsignierte Adresse des Object Storage, und die Prüfung von Token, Ablauf und Sichtbarkeit vor
   jedem Stream durchführen ([offen: OD-5]). Nachweis: Cucumber (`@req-3.5`, kein `Location`-Header).
6. Antworten an ein Lese-Token SOLLEN dieselben Felder liefern wie an einen Benutzer mit gleicher
   Sicht, ausgenommen Steuermarkierungen und Felder nach Requirement 5. Nachweis: Cucumber
   (`@req-3.6`).

### Requirement 4: Sichtbarkeit und Mandantentrennung
**User Story:** Als Inhaber möchte ich, dass ein Lese-Token nie mehr sieht als vorgesehen, damit ein
Verlust begrenzt bleibt.

#### Acceptance Criteria
1. Das Archiv SOLL den Mandanten eines Lese-Tokens nur aus dem Token ableiten (Spec 01, 1.2; ADR-002);
   ein Mandant aus Header, Pfad oder Parameter SOLL ignoriert werden. Nachweis: Cucumber (`@req-4.1`,
   zwei Mandanten).
2. Das Archiv SOLL einem Lese-Token nur Dokumente bis zu seiner Lesestufe zeigen; Dokumente darüber
   SOLLEN wie nach Spec 01, 2.3 weder in Listen noch in Suchtreffern, Zählern oder Facetten erscheinen,
   und ein Direktzugriff SOLL mit HTTP 404 enden ([offen: OD-2]). Nachweis: Cucumber (`@req-4.2`,
   je Stufe).
3. Das Archiv SOLL einem Lese-Token nur archivierte Dokumente zeigen; Dokumente in `NEU`,
   `VERARBEITUNG`, `EINGANGSKORB`, `FEHLER` und verworfene Dokumente SOLLEN als nicht vorhanden gelten
   ([offen: OD-8]). Nachweis: Cucumber (`@req-4.3`).
4. Fremde, unbekannte, verworfene und nach Requirement 5 ausgeschlossene IDs SOLLEN für ein
   Lese-Token ununterscheidbar mit HTTP 404 `NICHT_GEFUNDEN` beantwortet werden. Nachweis: Cucumber
   (`@req-4.4`).

### Requirement 5: Schutzkategorien, Löschung und Privatmandant
**User Story:** Als Inhaber möchte ich besonders geschützte Unterlagen vom Token-Zugriff ausnehmen
können, damit ein verlorenes Token keine heiklen Daten offenlegt.

#### Acceptance Criteria
1. Das Archiv SOLL Steuermarkierungen (Spec 11) und Steuerfunktionen A30 bis A37 nie über ein
   Lese-Token liefern. Nachweis: Cucumber (`@req-5.1`).
2. Das Archiv SOLL Dokumente mit einer Steuerkategorie, die nach Spec 11, 8.6 besonders
   schützenswerte Personendaten offenbaren kann, für ein Lese-Token als nicht vorhanden behandeln
   ([offen: OD-9]). Nachweis: Cucumber (`@req-5.2`).
3. WO der Mandant der Privatmandant nach Spec 11 (OD-1 dort) ist, SOLL ein Lese-Token nur ausgestellt
   werden, wenn das in Aufgabe 49.1 ausdrücklich so entschieden ist ([offen: OD-9]). Nachweis: JUnit
   (`TokenKommando`).
4. Sobald Spec 08 einen Löschvorgang, eine Löschsperre oder gelöschte Dokumente einführt, SOLL ein
   Lese-Token dieselbe Sicht wie ein Benutzer erhalten: gelöschte Dokumente als nicht vorhanden, keine
   zusätzlichen Angaben zum Löschstand. Bis dahin gilt Spec 01 unverändert. Nachweis: Dokument
   (Folgeänderung in Spec 08 mit deren Umsetzung).
5. Eine unveränderbare Sperre nach Spec 01, Requirement 6 (Object Lock) SOLL den Lesezugriff nicht
   einschränken; sie betrifft nur Änderung und Löschung. Nachweis: Dokument.

### Requirement 6: Zugriffsprotokoll
**User Story:** Als Inhaber möchte ich jeden Abruf per Token wie einen Benutzerzugriff nachvollziehen,
damit das Archiv einer Prüfung standhält.

#### Acceptance Criteria
1. Das Archiv SOLL jedes Anzeigen und Herunterladen über ein Lese-Token wie bei Benutzern nach
   Spec 01, 10.2 mit Benutzer `token:<id>`, Aktion, Dokument-ID und IP synchron protokollieren; kann
   der Eintrag nicht geschrieben werden, SOLL die Antwort unterbleiben (Spec 01, 10.8). Nachweis:
   Cucumber (`@req-6.1`).
2. Das Archiv SOLL je Suche über ein Lese-Token einen Eintrag ohne Dokument-ID und ohne Suchbegriff mit
   der Zahl der gelieferten Treffer schreiben ([offen: OD-7]). Nachweis: Cucumber (`@req-6.2`).
3. Das Benutzerverzeichnis (Spec 01, 10.10) SOLL jede Kennung `token:<id>` eines Lese-Tokens dem
   Halter zuordnen. Nachweis: Cucumber (`@req-6.3`).
4. Der Inhaber SOLL im Zugriffsprotokoll nach Lese-Token filtern können (Spec 01, 10.5). Nachweis:
   Cucumber (`@req-6.4`).

### Requirement 7: Grenzen
**User Story:** Als Inhaber möchte ich, dass ein entwendetes Token das Archiv nicht in kurzer Zeit
vollständig abziehen kann.

#### Acceptance Criteria
1. Das Archiv SOLL Anfragen je Lese-Token nach dem Muster von Spec 03, 11.11 (Token-Bucket je
   Schlüssel) begrenzen, mit getrennten Grenzen für Suche und Dateiabruf; bei Überschreitung SOLL es
   mit HTTP 429 `ZU_VIELE_ANFRAGEN` und `Retry-After` antworten ([offen: OD-12]). Nachweis:
   Cucumber (`@req-7.1`).
2. Das Archiv SOLL je Lese-Token höchstens eine feste Zahl gleichzeitiger Datei-Streams zulassen und
   Dateien in Blöcken übertragen, nie ganz im Heap (ADR-010). Nachweis: JUnit und Cucumber
   (`@req-7.2`).
3. Das Archiv SOLL je Suchseite höchstens die bestehende Obergrenze von 100 Treffern liefern und das
   Blättern über eine feste Gesamtzahl von Treffern je Suche hinaus mit HTTP 400 ablehnen
   ([offen: OD-12]). Nachweis: Cucumber (`@req-7.3`).
4. Fehlgeschlagene Token-Prüfungen SOLLEN je Quelle gezählt und gedrosselt werden wie bei den
   Webseiten-Schlüsseln (ADR-014, Folgen). Nachweis: Cucumber (`@req-7.4`).

### Requirement 8: Erreichbarkeit
**User Story:** Als Inhaber möchte ich festlegen, von wo ein Lese-Token wirkt, damit ein entwendetes
Token ausserhalb meines Netzes wertlos ist.

#### Acceptance Criteria
1. Das Archiv SOLL Lese-Tokens nur über den in OD-1 entschiedenen Zugangsweg annehmen und an jedem
   anderen Zugangsweg mit HTTP 401 `NICHT_ANGEMELDET` antworten ([offen: OD-1]). Nachweis: Dokument
   (Betriebsprüfung) und manuell [Fabian].
2. Das Archiv SOLL Lese-Tokens nur über HTTPS annehmen und keinem Client eine Weiterleitung mit Token
   anbieten; CORS SOLL für Token-Anfragen nicht gelten. Nachweis: Cucumber (`@req-8.2`) und Dokument.

### Requirement 9: Ablage und Abfrage auf dem Mac
**User Story:** Als Fabian möchte ich das Token sicher auf dem Mac ablegen und mit einem kleinen
Skript nutzen, damit ich es nie kopieren oder anzeigen muss.

#### Acceptance Criteria
1. Das Abfrage-Skript SOLL das Token aus dem macOS-Schlüsselbund lesen; die Ablage nach `tech.md`,
   Regel 7 (Datei mit Rechten 600) SOLL als Rückfall zulässig bleiben, nie aber eine
   Umgebungsvariable oder ein Befehlsargument. Nachweis: JUnit bzw. `unittest` des Skripts und
   Dokument (Nachtrag `tech.md`, Regel 7).
2. Das Abfrage-Skript SOLL das Token nie ausgeben, loggen, in Fehlermeldungen oder Dateien schreiben
   und keiner Weiterleitung folgen; `http://` SOLL nur für lokale Adressen zulässig sein (wie
   `tools/archiv_client.py`). Nachweis: `unittest`.
3. Das Abfrage-Skript SOLL mindestens Suchen, Metadaten anzeigen und Datei herunterladen anbieten und
   nur die Python-Standardbibliothek verwenden. Nachweis: `unittest` und manuell [Fabian].
4. Die Anleitung SOLL die Ablage im Schlüsselbund so beschreiben, dass der Wert weder in der
   Shell-Historie noch im Chat, im Repository oder in Logs landet. Nachweis: Dokument.

### Requirement 10: Ausschlüsse
**User Story:** Als Inhaber möchte ich den Token-Zugriff klein halten, damit er wenig Angriffsfläche
und keine Kosten erzeugt.

#### Acceptance Criteria
1. Ein Lese-Token SOLL weder den Chat (Spec 02), die Wissensbasis (Spec 04), Exporte (Spec 02,
   Requirement 7), Steuerexporte (Spec 11) noch einen Aufruf des Sprachmodells, von Embeddings oder
   des Rerankers auslösen ([offen: OD-10]). Nachweis: `EndpunktWaechterTest` und Cucumber
   (`@req-10.1`).
2. Ein Lese-Token SOLL weder Kontakte ändern noch Konfiguration, Benutzer, Protokoll, Stapel,
   Quellenregister oder Verwaltung lesen. Nachweis: `EndpunktWaechterTest`.

### Requirement 11: Security Review
**User Story:** Als Fabian möchte ich den neuen Zugang geprüft haben, bevor ich ein Token ausstelle.

#### Acceptance Criteria
1. Spec 13 SOLL einen Prüfbereich B16 «Lesezugriff per API-Token» erhalten, der Scope-Bindung,
   Sichtbarkeit, Protokoll, Grenzen, Erreichbarkeit und Ablage auf dem Mac prüft. Nachweis: Dokument
   (Nachtrag Spec 13, Requirement 3).
2. Ein Lese-Token SOLL erst ausgestellt werden, wenn B16 ohne offenen Befund der Stufe `hoch` oder
   `kritisch` abgenommen ist. Nachweis: manuell [Fabian].
