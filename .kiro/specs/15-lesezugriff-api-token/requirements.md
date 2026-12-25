# Requirements Document — 15 Lesezugriff per API-Token
## Einleitung
Diese Spec beschreibt einen lesenden Zugriff auf das Archiv per API-Token, damit Fabian von seinem Mac
aus ohne Browser-Anmeldung Dokumente suchen, ihre Metadaten lesen und ihre Dateien abrufen kann.
Grundlage ist Fabians Auftrag vom 22.12.2026. Heute kennt das Archiv API-Tokens nur mit den Scopes
`generator` und `import` (Spec 01, 2.5) sowie die Webseiten-Schlüssel `webseite-lesen` und
`webseite-erfassung` (Spec 03, 12.1; ADR-014). Lesen ist bisher nur angemeldet über die Web-App
möglich (Keycloak, Spec 01, 2.1).

**Status:** Entwurf. Die Entscheide OD-1 bis OD-12 sind von Fabian am 22.12.2026 getroffen
(Aufgabe 49.1) und in der [Entscheidvorlage](entscheidvorlage.md) festgehalten; die Kriterien
unten sind danach nachgeführt. Die Folgeänderungen an Spec 01, Spec 13, ADR-009, ADR-014, `tech.md`
und `docs/geheimnisse-rotieren.md` nach `design.md` sind mit Aufgabe 49.2 nachgeführt; die technische
Umsetzung folgt in den weiteren Aufgaben.

Leitplanken: Der Lesezugriff ist kein neuer Parallelweg. Er verwendet die bestehenden Endpunkte,
Services, Sichtbarkeitsregeln (Spec 01, 2.3 und 2.6), das Zugriffsprotokoll (Spec 01, Requirement
10) und die Token-Prüfung (Spec 01, 2.5). Ein Lese-Token kann nichts ändern und nichts erfassen.
Kosten beim Sprachmodell entstehen nur durch die hybride Suche (OD-4), nie durch Chat oder
Wissensbasis (OD-10).

Die Kriterien folgen EARS auf Deutsch. Jedes Kriterium nennt seinen Nachweis. Vorgesehene
Cucumber-Szenarien liegen unter `backend/src/test/resources/features/sicherheit/lesezugriff/`,
tragen `@spec-15` und die Kriterien-Tags `@req-x.y`. Ausnahmen verwenden «Nachweis: JUnit»,
«Nachweis: Dokument» oder «Nachweis: manuell [Fabian]» wie in Spec 01. Alle Testdaten sind
synthetisch.

## Glossar
- **Lese-Token** – API-Token mit Scope `lesen`, gebunden an genau einen Mandanten.
- **Inhaber-Sicht** – die Dokumente, die ein Benutzer mit Rolle `inhaber` im Mandanten nach
  Spec 01, 2.3 und A2 bis A4 sehen darf, einschliesslich `PERSONAL` (OD-2).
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
3. Ein Lese-Token SOLL keine HTTP-Methode ausser `GET` verwenden können, auch nicht an einem
   zugelassenen Pfad; auch `HEAD` ergibt HTTP 403 (geändert 22.12.2026 nach Review PR #1681, bisher
   «ausser `GET` und `HEAD`»: Umgesetzt ist nur `GET`, das ist enger; OD-3 bleibt gewahrt).
   Nachweis: `EndpunktWaechterTest` und Cucumber (`@req-1.3`).
4. Ein Lese-Token SOLL nie die Webseiten-Schnittstelle `/public/` und nie die Endpunkte der Scopes
   `generator`, `import`, `webseite-lesen` oder `webseite-erfassung` erreichen; umgekehrt SOLL
   kein anderes Token die Freischaltung für `lesen` nutzen. Nachweis: Cucumber (`@req-1.4`).
5. Ein Lese-Token SOLL die Leserechte A2 bis A4 mit der Inhaber-Sicht erhalten (OD-2) und kein
   weiteres Recht der Rechtematrix A5 bis A37; Dokumente im Eingangskorb erreicht es nur über die
   Endpunkte nach Requirement 3 (OD-8), nicht über `GET /eingangskorb`. Nachweis: Dokument
   (Nachtrag ADR-009) und Cucumber (`@req-1.5`).

### Requirement 2: Ausstellung, Ablauf und Widerruf
**User Story:** Als Inhaber möchte ich Lese-Tokens kontrolliert ausstellen und jederzeit sperren
können, damit ein verlorenes Gerät nicht dauerhaft Zugriff behält.

#### Acceptance Criteria
1. Das Archiv SOLL ein Lese-Token über das Betreiber-Kommando
   `archiv token erstellen <mandant> <name> lesen` mit Ablaufdatum und Halter ausstellen und
   zusätzlich dem Inhaber in der Verwaltung (A14) das Ausstellen erlauben (OD-11). Nachweis: JUnit
   (`TokenKommando`) und Cucumber (`@req-2.1`, Kommando und A14).
2. Ein Lese-Token SOLL immer ein Ablaufdatum `gueltig_bis` tragen, höchstens ein Jahr nach der
   Ausstellung (OD-6; der gewählte Tag in Europe/Zurich gilt noch); ein Aufruf ohne Ablaufdatum oder
   mit späterem Ablauf SOLL im Kommando mit Exit 1 und in A14 mit HTTP 400 `ANFRAGE_UNGUELTIG` enden
   und nichts anlegen. Nachweis: JUnit (`TokenKommando`) und Cucumber (`@req-2.2`).
3. WENN ein Lese-Token nach seinem Ablauf oder nach dem Widerruf verwendet wird, DANN SOLL das
   Archiv mit HTTP 401 `NICHT_ANGEMELDET` ohne Details antworten, ab der nächsten Anfrage und ohne
   Prüf-Cache (Spec 01, 2.5). Nachweis: Cucumber (`@req-2.3`).
4. Das Archiv SOLL den Klartext eines Lese-Tokens nur einmal bei der Ausstellung ausgeben (Konsole des
   Kommandos bzw. einmalige Anzeige in der Verwaltung) und ihn nie speichern, loggen, erneut anzeigen
   oder in Fehlermeldungen, Protokolle, Metriken oder spätere Antworten aufnehmen. Nachweis: JUnit
   (Logprüfung), Cucumber (`@req-2.4`, Liste ohne Geheimnis) und Dokument (Spec 13, Prüfbereich B16).
5. Der Inhaber SOLL Lese-Tokens mit Name, Halter, Ablauf und letzter Verwendung sehen und widerrufen
   können (A14); das Verlängern des Ablaufs SOLL die Höchstdauer nach 2.2 ab dem Tag der Verlängerung
   einhalten. Nachweis: Cucumber (`@req-2.5`).
6. WENN der Token-Pepper rotiert wird, DANN SOLLEN Lese-Tokens wie alle API-Tokens ungültig werden
   und neu ausgestellt werden müssen. Nachweis: Dokument (`docs/geheimnisse-rotieren.md`).
7. WENN der Inhaber in der Verwaltung ein Lese-Token ausstellen will, DANN SOLL die App vor dem
   Anlegen eine ausdrückliche Bestätigung verlangen, die den Umfang nennt (alle Dokumente des
   Mandanten wie der Inhaber, auch `PERSONAL` und Eingangskorb, Ablaufdatum); ohne Bestätigung SOLL
   nichts angelegt werden. Halter ist der angemeldete Inhaber. Nachweis: Cucumber (`@req-2.7`) und
   Browser-Szenario.
8. Das Archiv SOLL Ausstellen, Verlängern und Widerrufen eines Lese-Tokens, ob per Kommando oder in
   der Verwaltung, im Zugriffsprotokoll mit Benutzer, Token-ID, Halter und Ablauf festhalten, nie mit
   dem Geheimnis. Nachweis: Cucumber (`@req-2.8`).

**Entscheid Fabian 22.12.2026:** Die Ausstellung eines Lese-Tokens in der Verwaltung oder über die
API verlangt zusätzlich eine frische Passkey-Anmeldung nach Spec 01, 2.5. Das Betreiber-Kommando
bleibt davon ausgenommen.
**Entscheid Fabian 23.12.2026:** Jede Änderung des Ablaufdatums (`PUT` und `DELETE` `/api/v1/api-tokens/{id}/gueltig-bis`, also Verlängern, Verkürzen und Entfernen) verlangt dieselbe Passkey-Prüfung wie die Ausstellung (403 `ZWEITER_FAKTOR_NOETIG`, nichts geändert, `VERWEIGERT`); die PWA öffnet die Änderung nach der Anmeldung wieder. Anzeigen und Widerrufen benötigen keinen Step-up.

### Requirement 3: Lesende Endpunkte
**User Story:** Als Fabian möchte ich vom Mac aus suchen, Metadaten lesen und Dateien abrufen,
damit ich Belege ohne Browser finde und weiterverarbeiten kann.

#### Acceptance Criteria
1. Das Archiv SOLL einem Lese-Token die bestehende Suche `GET /api/v1/dokumente` mit allen Filtern aus
   Spec 01, 14.2 öffnen, im Modus Volltext und im Modus `hybrid` (OD-4). Die hybride Suche SOLL
   Embedding und Reranker wie bei Benutzern mit Zweck `SUCHE` in `ki_verbrauch` verbuchen.
   Nachweis: Cucumber (`@req-3.1`, beide Modi).
2. Das Archiv SOLL einem Lese-Token `GET /api/v1/dokumente/{id}` (Metadaten) öffnen. Nachweis:
   Cucumber (`@req-3.2`).
3. Das Archiv SOLL einem Lese-Token `GET /api/v1/dokumente/{id}/datei` mit den Varianten `pdfa` und
   `original` öffnen; `arbeitsfassung` und `ansicht=vorschau` SOLLEN mit HTTP 400 abgelehnt werden
   (OD-3). Nachweis: Cucumber (`@req-3.3`).
4. Das Archiv SOLL einem Lese-Token das Lesen der Dokumentarten (`GET /api/v1/dokumentarten`) öffnen,
   damit Filter nach Art möglich sind. Nachweis: Cucumber (`@req-3.4`).
5. Das Archiv SOLL einem Lese-Token die Datei als Stream über die API ausliefern, nie als
   vorsignierte Adresse des Object Storage, und die Prüfung von Token, Ablauf und Sichtbarkeit vor
   jedem Stream durchführen (OD-5). Nachweis: Cucumber (`@req-3.5`, kein `Location`-Header).
6. Antworten an ein Lese-Token SOLLEN dieselben Felder liefern wie an einen Benutzer mit Rolle
   `inhaber`. Nachweis: Cucumber (`@req-3.6`).

### Requirement 4: Sichtbarkeit und Mandantentrennung
**User Story:** Als Inhaber möchte ich, dass ein Lese-Token genau die Sicht des Inhabers im eigenen
Mandanten hat und nie mehr.

#### Acceptance Criteria
1. Das Archiv SOLL den Mandanten eines Lese-Tokens nur aus dem Token ableiten (Spec 01, 1.2; ADR-002);
   ein Mandant aus Header, Pfad oder Parameter SOLL ignoriert werden. Nachweis: Cucumber (`@req-4.1`,
   zwei Mandanten).
2. Das Archiv SOLL einem Lese-Token die Inhaber-Sicht geben, einschliesslich `PERSONAL` (OD-2), und
   nie Dokumente eines anderen Mandanten. Nachweis: Cucumber (`@req-4.2`, je Vertraulichkeit).
3. Das Archiv SOLL einem Lese-Token neben archivierten Dokumenten auch Dokumente im Status
   `EINGANGSKORB` zeigen (OD-8); verworfene Dokumente SOLLEN als nicht vorhanden gelten. Die Antwort
   SOLL den Status liefern, damit ungeprüfte KI-Vorschläge als solche erkennbar sind. Nachweis:
   Cucumber (`@req-4.3`).
4. Fremde, unbekannte und verworfene IDs SOLLEN für ein Lese-Token ununterscheidbar mit HTTP 404
   `NICHT_GEFUNDEN` beantwortet werden. Nachweis: Cucumber (`@req-4.4`).

### Requirement 5: Schutzkategorien, Löschung und Privatmandant
**User Story:** Als Inhaber möchte ich auch meine privaten Unterlagen per Token lesen können.

#### Acceptance Criteria
1. Die Steuerfunktionen A30 bis A37 (Markierungs-Endpunkte, Steuerübersicht, Exporte, Mappe,
   Steuerwerkzeug) SOLLEN einem Lese-Token nicht offenstehen, weil sie nicht zum Umfang nach OD-3
   gehören; Felder, welche die Metadaten-Antwort dem Inhaber liefert, SOLLEN auch dem Token geliefert
   werden. Nachweis: `EndpunktWaechterTest` und Cucumber (`@req-5.1`).
2. Das Archiv SOLL Dokumente mit einer Steuerkategorie, die nach Spec 11, 8.6 besonders
   schützenswerte Personendaten offenbaren kann, einem Lese-Token wie dem Inhaber zeigen, ohne
   Ausblendung (OD-9). Nachweis: Cucumber (`@req-5.2`).
3. Das Archiv SOLL Lese-Tokens auch für den Privatmandanten nach Spec 11 (OD-1 dort) ausstellen, mit
   voller Inhaber-Sicht (OD-9). Nachweis: JUnit (`TokenKommando`) und Cucumber (`@req-5.3`).
4. Sobald Spec 08 einen Löschvorgang, eine Löschsperre oder gelöschte Dokumente einführt, SOLL ein
   Lese-Token dieselbe Sicht wie der Inhaber erhalten: gelöschte Dokumente als nicht vorhanden, keine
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
2. Das Archiv SOLL je Suche über ein Lese-Token, in beiden Modi, einen Eintrag `SUCHEN` ohne
   Dokument-ID, ohne Suchbegriff und ohne Filterwerte, mit Modus und Zahl der gelieferten Treffer
   schreiben (OD-7). Nachweis: Cucumber (`@req-6.2`).
3. Das Benutzerverzeichnis (Spec 01, 10.10) SOLL jede Kennung `token:<id>` eines Lese-Tokens dem
   Halter zuordnen. Nachweis: Cucumber (`@req-6.3`).
4. Der Inhaber SOLL im Zugriffsprotokoll nach Lese-Token filtern können (Spec 01, 10.5). Nachweis:
   Cucumber (`@req-6.4`).

### Requirement 7: Grenzen
**User Story:** Als Inhaber möchte ich, dass ein Token das Archiv nicht überlastet und keine
unbegrenzten Kosten erzeugt.

#### Acceptance Criteria
1. Das Archiv SOLL Anfragen je Lese-Token mit denselben Grenzen und Startwerten begrenzen wie die
   Lese-Schlüssel der Webseiten-Schnittstelle (Spec 03 design.md «Grenzen»: Anfragen je
   Lese-Schlüssel, zusätzlich die strengere Grenze der Suche); bei Überschreitung SOLL es mit HTTP 429
   `ZU_VIELE_ANFRAGEN` und `Retry-After` antworten (OD-12). Nachweis: Cucumber (`@req-7.1`).
2. Das Archiv SOLL je Lese-Token höchstens so viele gleichzeitige Datei-Streams zulassen wie je
   Webseiten-Schlüssel (Spec 03 design.md «Grenzen») und Dateien in Blöcken übertragen, nie ganz im
   Heap (ADR-010). Nachweis: JUnit und Cucumber (`@req-7.2`).
3. Das Archiv SOLL je Suchseite höchstens die bestehenden Obergrenzen liefern (Volltext 100 Treffer
   je Seite, hybrid 30 Treffer ohne Blättern). Nachweis: Cucumber (`@req-7.3`).
4. Fehlgeschlagene Token-Prüfungen SOLLEN je Quelle gezählt und gedrosselt werden wie bei den
   Webseiten-Schlüsseln (ADR-014, Folgen). Nachweis: Cucumber (`@req-7.4`).
5. Das Archiv SOLL die Zahl verschiedener Dokumente, die ein Lese-Token pro UTC-Kalendertag
   herunterlädt, überwachen und ab der konfigurierten Schwelle einmal täglich eine
   Inhaber-Benachrichtigung vormerken. Nachweis: Cucumber (`@req-7.5`).

### Requirement 8: Erreichbarkeit
**User Story:** Als Inhaber möchte ich, dass ein Lese-Token nur aus meinem Tailnet wirkt, damit ein
entwendetes Token ausserhalb davon wertlos ist.

#### Acceptance Criteria
1. Das Archiv SOLL Lese-Tokens nur über einen Zugangsweg annehmen, der ausschliesslich im Tailnet
   erreichbar ist, und auf dem öffentlichen Zugangsweg mit HTTP 401 `NICHT_ANGEMELDET` antworten
   (OD-1). Nachweis: Dokument (Betriebsprüfung) und manuell [Fabian].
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
   `tools/archiv_client.py`). Nachweis: JUnit bzw. `unittest` (`tools/tests/test_archiv_lesen.py`).
3. Das Abfrage-Skript SOLL mindestens Suchen (Volltext und hybrid), Metadaten anzeigen und Datei
   herunterladen anbieten und nur die Python-Standardbibliothek verwenden. Nachweis: JUnit bzw.
   `unittest` (`tools/tests/test_archiv_lesen.py`) und manuell [Fabian].
4. Die Anleitung SOLL die Ablage im Schlüsselbund so beschreiben, dass der Wert weder in der
   Shell-Historie noch im Chat, im Repository oder in Logs landet. Nachweis: Dokument.

### Requirement 10: Ausschlüsse
**User Story:** Als Inhaber möchte ich den Token-Zugriff klein halten, damit er wenig Angriffsfläche
bietet.

#### Acceptance Criteria
1. Ein Lese-Token SOLL weder den Chat (Spec 02), die Wissensbasis (Spec 04), Exporte (Spec 02,
   Requirement 7) noch Steuerexporte (Spec 11) erreichen und keinen Aufruf des Sprachmodells auslösen;
   Embedding und Reranker der hybriden Suche nach 3.1 sind die einzige Ausnahme (OD-4, OD-10).
   Nachweis: `EndpunktWaechterTest` und Cucumber (`@req-10.1`).
2. Ein Lese-Token SOLL weder Kontakte ändern noch Konfiguration, Benutzer, Protokoll, Stapel,
   Quellenregister oder Verwaltung lesen; die ausschliesslich lesende, feldbeschränkte Kontaktabfrage
   nach Requirement 12 ist ausgenommen. Nachweis: `EndpunktWaechterTest`.

### Requirement 11: Security Review
**User Story:** Als Fabian möchte ich den neuen Zugang geprüft haben, bevor ich ein Token ausstelle.

#### Acceptance Criteria
1. Spec 13 SOLL einen Prüfbereich B16 «Lesezugriff per API-Token» erhalten, der Scope-Bindung,
   Sichtbarkeit, Ausstellung in der Verwaltung, Protokoll, Grenzen und Kosten, Erreichbarkeit und
   Ablage auf dem Mac prüft. Nachweis: Dokument (Nachtrag Spec 13, Requirement 3).
2. Ein Lese-Token SOLL erst ausgestellt werden, wenn B16 ohne offenen Befund der Stufe `hoch` oder
   `kritisch` abgenommen ist. Nachweis: manuell [Fabian].

### Requirement 12: Kontaktabfrage
**User Story:** Als Inhaber möchte ich Kontakte über das Lese-Token finden, damit der Generator einen bestehenden
Partner auch ohne CRM-ID zuordnen kann, ohne vertrauliche Kontaktangaben offenzulegen.

#### Acceptance Criteria
1. **Entscheid Fabian 25.12.2026:** Das Archiv SOLL `GET /api/v1/kontakte?suche=<text>` für ein Token mit Scope
   `lesen` und für angemeldete Benutzer mit dem bestehenden Recht A6 anbieten. Die Antwort enthält je Kontakt nur
   `id`, `name`, `vorname`, `uid`, `ort` und `kategorie`; sie enthält keine E-Mail, Telefonnummer, IBAN oder Adresse.
   Nur aktive, nicht zusammengeführte Kontakte des Mandanten werden zurückgegeben, höchstens 25 Treffer.
   Nachweis: Cucumber (`@req-12.1`).
2. Die Kontaktabfrage SOLL die Such- und Anfragengrenzen sowie den ausschliesslich im Tailnet verfügbaren
   Zugangsweg wie die übrigen Lese-Endpunkte aus Requirement 7 und 8 einhalten. Nachweis: Cucumber (`@req-12.2`).
3. Jede Abfrage SOLL synchron als `SUCHEN` ohne Suchbegriff und ohne Filterwerte, mit der Zahl der gelieferten
   Kontakte, protokolliert werden. Kann der Protokolleintrag nicht geschrieben werden, SOLL die Antwort unterbleiben.
   Nachweis: Cucumber (`@req-12.3`).
4. Die Mandantentrennung SOLL auch für die Kontaktabfrage gelten: Kontakte eines anderen Mandanten werden weder
   zurückgegeben noch in Trefferzahlen oder Protokolldetails offengelegt. Nachweis: Cucumber (`@req-12.4`, mit
   Gegenprobe über zwei Mandanten).

**Entscheid Fabian 25.12.2026:** Die bisherige Ausschlussregel in Requirement 10.2 wird für diesen einen
feldbeschränkten Lese-Endpunkt aufgehoben. Kontaktänderungen und alle übrigen Verwaltungs- und Kontakte-Endpunkte
bleiben für Lese-Tokens gesperrt.
