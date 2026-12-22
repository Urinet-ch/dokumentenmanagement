# Implementation Plan — 15 Lesezugriff per API-Token
## Status und Arbeitsweise
Aufgaben vom 22.12.2026, Entwurf. Die Umsetzung beginnt nach dem Merge dieser Spec und nach
Aufgabe 49.1 (Entscheide OD-1 bis OD-12). Der Start einer Aufgabe richtet sich nach ihren «Abhängig
von»-Angaben, nicht nach der Wellengrenze.

Pro Aufgabe ein eigener Branch `feature/15-<aufgabe>-<stichwort>` und PR nach `CLAUDE.md`. Jede
Aufgabe liefert für ihre Anforderungen Cucumber-Szenarien mit `@req-<x.y>` und `@spec-15` unter
`features/sicherheit/lesezugriff/` (ausser bei Nachweis-Vermerk) und erfüllt die Definition of Done
aus `tech.md`. Alle Testdaten sind synthetisch; kein echtes Token in Tests, Logs, PR-Texten oder CI.

Rollen: **[Backend]**, **[Infra]**, **[QA]**, **[Review]**, **[Fabian]** (Entscheide, Ausstellung
und Abnahme). **[Infra]** bezeichnet Planung und Prüfung; es erlaubt keinen Agentenzugriff auf
Server, Secrets oder VPS.

## Welle 49 — Entscheide und Grundlagen
- [ ] 49.1 Entscheide OD-1 bis OD-12 festhalten [Fabian]
  - Fragen, Optionen und Empfehlungen in der [Entscheidvorlage](entscheidvorlage.md).
  - Entscheide mit Datum in der Vorlage eintragen; `[offen: OD-n]` in requirements.md durch den
    Entscheid ersetzen und betroffene Kriterien ausdrücklich nachführen (Kriterium, alt, neu, Grund).
  - _Anforderungen: 2.1, 2.2, 3.1, 3.3, 3.5, 4.2, 4.3, 5.2, 5.3, 6.2, 7.1, 7.3, 8.1, 10.1_

- [ ] 49.2 Folgeänderungen an bestehenden Dokumenten [Backend]
  - Gemäss design.md «Folgeänderungen»: Spec 01 (2.5, 2.6, 10.2), ADR-009, ADR-014, Spec 13
    (Prüfbereich B16 in Requirement 3 und design.md), `tech.md` Regel 7,
    `docs/geheimnisse-rotieren.md`.
  - _Anforderungen: 1.5, 2.6, 9.1, 11.1_
  - _Abhängig von: 49.1_

- [ ] 49.3 Scope `lesen`, Datenmodell und Kommando [Backend]
  - `ApiTokenScope.LESEN` mit Rolle `api-token:lesen`; neues Changeset für `public.api_client`
    (Lesestufe, Halter, `gueltig_bis` Pflicht für `lesen`).
  - `TokenKommando`: Pflicht-Ablauf, Höchstdauer, Lesestufe, Halter, Regel zum Privatmandanten;
    Klartext nur einmal auf der Konsole. Halter im Benutzerverzeichnis.
  - A14 (`ApiTokenResource`): `lesen` beim Erstellen ablehnen, Anzeigen, Verlängern und Widerruf
    zulassen.
  - _Anforderungen: 1.1, 2.1–2.5, 5.3, 6.3_
  - _Abhängig von: 49.1_

## Welle 50 — Lesende Endpunkte
- [ ] 50.1 Freischaltung der Lese-Endpunkte [Backend]
  - Suche, Metadaten, Datei und Dokumentarten für `lesen` freischalten; Mehrfach-Scope oder eigene
    Annotation; nur `GET`/`HEAD`.
  - `EndpunktWaechterTest` um die vollständige Liste erweitern; alle übrigen Endpunkte 403.
  - _Anforderungen: 1.2–1.4, 3.1–3.4, 10.1, 10.2_
  - _Abhängig von: 49.3_

- [ ] 50.2 Sichtbarkeit für Lese-Tokens [Backend]
  - Leser-Typ «Lese-Token mit Lesestufe» in der bestehenden Sichtbarkeitsprüfung; nur archivierte
    Dokumente; Ausschlüsse nach Requirement 5; 404 ununterscheidbar; Mandant nur aus dem Token.
  - Steuermarkierungen aus den Antworten entfernen.
  - _Anforderungen: 1.5, 3.6, 4.1–4.4, 5.1, 5.2, 5.5_
  - _Abhängig von: 50.1_

- [ ] 50.3 Datei als Stream [Backend]
  - Immer Stream in Blöcken (Weg des Treuhänders im Privatmandanten), nur `pdfa` und `original`,
    nur `ansicht=download`; Prüfung vor jedem Stream.
  - _Anforderungen: 3.3, 3.5, 7.2_
  - _Abhängig von: 50.2_

- [ ] 50.4 Zugriffsprotokoll für Lese-Tokens [Backend]
  - `ANZEIGEN`, `HERUNTERLADEN`, `VERWEIGERT` mit `token:<id>`; neue Aktion `SUCHEN` ohne Suchbegriff
    mit Trefferzahl; Filter nach Token im Protokoll.
  - _Anforderungen: 6.1–6.4_
  - _Abhängig von: 50.1_

- [ ] 50.5 Grenzen je Lese-Token [Backend]
  - Token-Bucket für Suche und Dateiabruf, gleichzeitige Streams, Obergrenze fürs Blättern,
    Fehlversuche je Quelle; Startwerte messen und in design.md «Grenzen» festhalten.
  - _Anforderungen: 7.1–7.4_
  - _Abhängig von: 50.1_

## Welle 51 — Zugangsweg, Mac und Prüfung
- [ ] 51.1 Zugangsweg nach OD-1 [Infra] [Backend]
  - Merkmal des Zugangswegs im Reverse-Proxy setzen und in der API prüfen; öffentlicher Weg lehnt
    Lese-Tokens ab (bei OD-1 = B). Einrichtung in der Betriebsdokumentation, ohne Hostnamen und
    Adressen im Repository.
  - _Anforderungen: 8.1, 8.2_
  - _Abhängig von: 49.1, 50.1_

- [ ] 51.2 Abfrage-Skript für den Mac [Backend]
  - `tools/archiv_lesen.py` (nur Standardbibliothek): Token aus dem Schlüsselbund, Rückfall Datei
    600; `suchen`, `zeigen`, `holen`; keine Weiterleitungen, nur `https://` ausser localhost.
  - `unittest` mit lokalem Testserver und Attrappe für den Schlüsselbund; Anleitung zur Ablage
    ohne Wert in der Shell-Historie.
  - _Anforderungen: 9.1–9.4_
  - _Abhängig von: 50.3_

- [ ] 51.3 Angriffs-Tests [QA]
  - Missbrauchsfälle nach design.md «Prüfbereich B16»: andere Methoden und Pfade, fremde Mandanten,
    Lesestufen, Ablauf und Widerruf während eines Streams, Grenzen, Token in Logs.
  - _Anforderungen: 1.2–1.4, 2.3, 2.4, 4.1–4.4, 7.1–7.4_
  - _Abhängig von: 50.1–50.5, 51.1_

- [ ] 51.4 Security Review B16 [Review]
  - Prüfbereich B16 nach Spec 13 mit Bericht und Befunden; B4 und B15 auf Rückwirkungen prüfen.
  - _Anforderungen: 11.1_
  - _Abhängig von: 49.2, 51.1–51.3_

- [ ] 51.5 Abnahme, Ausstellung und Ablage [Fabian]
  - B16 ohne offenen Befund `hoch` oder `kritisch` abnehmen.
  - Token per Kommando ausstellen, direkt im Schlüsselbund ablegen (nie in Chat, Repository oder
    Logs), Abfrage-Skript ausprobieren, Protokolleinträge im Zugriffsprotokoll prüfen.
  - _Anforderungen: 8.1, 9.3, 11.2_
  - _Abhängig von: 51.2, 51.4_
