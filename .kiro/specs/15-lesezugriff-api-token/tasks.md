# Implementation Plan — 15 Lesezugriff per API-Token
## Status und Arbeitsweise
Aufgaben vom 22.12.2026, Entwurf. Die Entscheide OD-1 bis OD-12 sind am 22.12.2026 getroffen
(Aufgabe 49.1); die Umsetzung beginnt nach dem Merge dieser Spec. Der Start einer Aufgabe richtet sich nach ihren «Abhängig
von»-Angaben, nicht nach der Wellengrenze.

Pro Aufgabe ein eigener Branch `feature/15-<aufgabe>-<stichwort>` und PR nach `CLAUDE.md`. Jede
Aufgabe liefert für ihre Anforderungen Cucumber-Szenarien mit `@req-<x.y>` und `@spec-15` unter
`features/sicherheit/lesezugriff/` (ausser bei Nachweis-Vermerk) und erfüllt die Definition of Done
aus `tech.md`. Alle Testdaten sind synthetisch; kein echtes Token in Tests, Logs, PR-Texten oder CI.

Rollen: **[Backend]**, **[Infra]**, **[QA]**, **[Review]**, **[Fabian]** (Entscheide, Ausstellung
und Abnahme). **[Infra]** bezeichnet Planung und Prüfung; es erlaubt keinen Agentenzugriff auf
Server, Secrets oder VPS.

## Welle 49 — Entscheide und Grundlagen
- [x] 49.1 Entscheide OD-1 bis OD-12 festhalten [Fabian]
  - Entschieden von Fabian am 22.12.2026; Fragen, Optionen, Empfehlungen und Entscheide in der
    [Entscheidvorlage](entscheidvorlage.md).
  - Abweichend von der Empfehlung: OD-2 (Inhaber-Sicht), OD-4 (auch hybrid), OD-8 (auch
    Eingangskorb), OD-9 (Privatmandant voll lesbar), OD-11 (auch Verwaltung), OD-12 (Grenzen wie
    Webseiten-Schlüssel); Folgen in design.md «Sicherheitsfolgen der Entscheide».
  - Nachgeführt im Spec-Entwurf vor dem Merge (noch nicht umgesetzt): Kriterien 1.5, 2.1, 2.2,
    2.4, 2.5, 2.7, 2.8, 3.1, 3.3, 3.5, 3.6, 4.2–4.4, 5.1–5.3, 6.2, 7.1–7.3, 8.1, 9.3, 10.1, 11.1.

- [x] 49.2 Folgeänderungen an bestehenden Dokumenten [Backend]
  - Gemäss design.md «Folgeänderungen»: Spec 01 (2.5, 2.6, 10.2), ADR-009, ADR-014, Spec 13
    (Prüfbereich B16 in Requirement 3 und design.md), `tech.md` Regel 7,
    `docs/geheimnisse-rotieren.md`.
  - _Anforderungen: 1.5, 2.6, 9.1, 11.1_
  - _Abhängig von: 49.1_

- [x] 49.3 Scope `lesen`, Datenmodell und Kommando [Backend]
  - `ApiTokenScope.LESEN` mit Rolle `api-token:lesen`; neues Changeset für `public.api_client`
    (Halter, `gueltig_bis` Pflicht für `lesen`).
  - `TokenKommando`: Pflicht-Ablauf, höchstens 1 Jahr, Halter, auch für den Privatmandanten;
    Klartext nur einmal auf der Konsole. Halter im Benutzerverzeichnis.
  - A14 (`ApiTokenResource` und Verwaltung der App): Ausstellen von `lesen` durch den Inhaber mit
    serverseitig erzwungener Bestätigung, Pflicht-Ablauf, einmaliger Anzeige des Geheimnisses;
    Anzeigen, Verlängern und Widerruf. Protokoll von Ausstellen, Verlängern und Widerrufen.
  - _Anforderungen: 1.1, 2.1–2.8, 5.3, 6.3_
  - _Abhängig von: 49.1_

## Welle 50 — Lesende Endpunkte
- [x] 50.1 Freischaltung der Lese-Endpunkte [Backend]
  - Suche, Metadaten, Datei und Dokumentarten für `lesen` freischalten; Mehrfach-Scope oder eigene
    Annotation; nur `GET` (auch `HEAD` → 403; Req 1.3 geändert 22.12.2026 nach Review PR #1681).
  - `EndpunktWaechterTest` um die vollständige Liste erweitern; alle übrigen Endpunkte 403.
  - _Anforderungen: 1.2–1.4, 3.1–3.4, 10.1, 10.2_
  - _Abhängig von: 49.3_

- [x] 50.2 Sichtbarkeit für Lese-Tokens [Backend]
  - Identität `api-token:lesen` in der bestehenden Sichtbarkeitsprüfung wie `inhaber` für A2–A4,
    einschliesslich `PERSONAL`; archivierte Dokumente und Eingangskorb, verworfene nie; 404
    ununterscheidbar; Mandant nur aus dem Token; keine Ausblendung im Privatmandanten.
  - _Anforderungen: 1.5, 3.6, 4.1–4.4, 5.1–5.3, 5.5_
  - _Abhängig von: 50.1_

- [x] 50.3 Datei als Stream [Backend]
  - Immer Stream in Blöcken (Weg des Treuhänders im Privatmandanten), nur `pdfa` und `original`,
    nur `ansicht=download`; Prüfung vor jedem Stream.
  - Stand 22.12.2026: Stream, Varianten, Ansicht und Prüfung vor dem Stream umgesetzt (`lesen.feature`,
    `@req-3.3`, `@req-3.5`). Die Zahl gleichzeitiger Streams je Token (Req 7.2) kam mit 50.5
    (`protokoll-grenzen.feature`, `@req-7.2`; `LeseTokenGrenzenTest`); seither in Blöcken von 64 KiB.
  - _Anforderungen: 3.3, 3.5, 7.2_
  - _Abhängig von: 50.2_

- [x] 50.4 Zugriffsprotokoll für Lese-Tokens [Backend]
  - `ANZEIGEN`, `HERUNTERLADEN`, `VERWEIGERT` mit `token:<id>`; neue Aktion `SUCHEN` ohne Suchbegriff
    mit Trefferzahl; Filter nach Token im Protokoll.
  - Stand 22.12.2026: `SUCHEN` mit Modus, Seite und Trefferzahl (Changeset `mandant/243`), synchron vor der
    Antwort, ohne Eintrag 500 statt Treffer; Filter über den bestehenden Parameter `benutzer=token:<id>`
    (`protokoll-grenzen.feature`, `hybrid.feature`; `SuchenProtokollTest`).
  - _Anforderungen: 6.1–6.4_
  - _Abhängig von: 50.1_

- [x] 50.5 Grenzen je Lese-Token [Backend]
  - Grenzen der Lese-Schlüssel der Webseiten-Schnittstelle je Lese-Token übernehmen (Anfragen,
    strengere Suchgrenze, Streams; Startwerte aus Spec 03 design.md «Grenzen») unter eigenen
    Konfigurationsschlüsseln; Fehlversuche je Quelle. Keine eigene Messung (OD-12).
  - Hybride Suche über das Token verbucht Embedding und Reranker mit Zweck `SUCHE`.
  - Stand 22.12.2026: `archiv.api-token.lesen.*` (design.md «Umsetzung 50.4 und 50.5»), `LeseTokenGrenzen`
    und `LeseTokenGrenzenFilter`; Fehlversuche je Quelle über die bestehende Prüfgrenze aller API-Tokens.
  - _Anforderungen: 3.1, 7.1–7.4_
  - _Abhängig von: 50.1_

## Welle 51 — Zugangsweg, Mac und Prüfung
- [ ] 51.1 Zugangsweg nach OD-1 [Infra] [Backend]
  - Merkmal des Zugangswegs im Reverse-Proxy setzen und in der API prüfen; öffentlicher Weg lehnt
    Lese-Tokens ab (bei OD-1 = B). Einrichtung in der Betriebsdokumentation, ohne Hostnamen und
    Adressen im Repository.
  - Stand 22.12.2026: Repo-Teil umgesetzt; Server-Einrichtung [Infra] bleibt offen. Aufgabe bleibt
    teilweise erledigt und nicht abgehakt.
  - Stand 23.12.2026: Router `archiv-api-tailnet` vorbereitet (EntryPoint `tailnet`, nur `/api/`,
    Quellsperre, Merkmal); Gegenstück im Infra-Repo (EntryPoint, `tailscale serve`, Compose-Policy)
    als eigener PR. Server-Einrichtung (Infra-Merge, Einrichtung, App-Deploy, Abnahme mit
    Negativprobe) durch den Koordinator; erst danach abhaken.
  - Folgepunkte erledigt: Reihenfolge der Prüfung, Protokollgrund `ZUGANGSWEG` und zusätzliche Negativfälle.
  - _Anforderungen: 8.1, 8.2_
  - _Abhängig von: 49.1, 50.1_

- [x] 51.2 Abfrage-Skript für den Mac [Backend]
  - `tools/archiv_lesen.py` (nur Standardbibliothek): Token aus dem Schlüsselbund, Rückfall Datei
    600; `suchen`, `zeigen`, `holen`; keine Weiterleitungen, nur `https://` ausser localhost.
  - `unittest` mit lokalem Testserver und Attrappe für den Schlüsselbund; Anleitung zur Ablage
    ohne Wert in der Shell-Historie.
  - Stand 22.12.2026: `tools/archiv_lesen.py`, Tests `tools/tests/test_archiv_lesen.py` (läuft in der CI im Schritt
    «Workflow- und Betriebsskripte»), Anleitung `tools/README.md` «Lesezugriff vom Mac». Manueller Nachweis 9.3
    mit echtem Token in 51.5 [Fabian].
  - _Anforderungen: 9.1–9.4_
  - _Abhängig von: 50.3_

- [ ] 51.3 Angriffs-Tests [QA]
  - Missbrauchsfälle nach design.md «Prüfbereich B16»: andere Methoden und Pfade, fremde Mandanten,
    weitere Inhaber-Rechte über die Inhaber-Sicht, Ablauf und Widerruf während eines Streams,
    Ausstellung in der Verwaltung ohne Bestätigung, Grenzen und hybride Suche, Token in Logs.
  - Stand 23.12.2026: `tools/lese_token_probe.py` und lokale Tests für ausgewählte Abnahme-Proben
    vorbereitet; Ausführung und übrige Nachweise bleiben offen.
  - Stand 23.12.2026 (später): automatisierte Nachweise je Leitfrage von B16 erledigt: neue Szenarien in
    `features/sicherheit/lesezugriff/angriffe.feature` (rohe Pfadschreibweisen, HEAD und OPTIONS an allen übrigen
    Endpunkten, Inhaber-Rechte mit Zustandsprüfung, Widerruf und Ablauf neben offenem Stream, Zugangsweg an allen
    Lese-Endpunkten, Log und Kennzahlen ohne Token), in `hybrid.feature` (verborgene Dokumente in Treffern,
    Facetten, Auszügen und beim Reranker; Suchgrenze, Kosten und Protokoll der hybriden Suche; Protokollausfall) und
    in `ausstellung.feature` (Protokolleinsicht ohne Geheimnis); übrige Leitfragen über die bestehenden Szenarien.
    Offen: Live-Probe [Fabian] nach `docs/betrieb/lese-token-probe.md`. Aufgabe bleibt nicht abgehakt.
  - _Anforderungen: 1.2–1.5, 2.3, 2.4, 2.7, 4.1–4.4, 7.1–7.4_
  - _Abhängig von: 50.1–50.5, 51.1_

- [ ] 51.4 Security Review B16 [Review]
  - Prüfbereich B16 nach Spec 13 mit Bericht und Befunden; B4 und B15 auf Rückwirkungen prüfen.
  - SR-B16-01 Einheitliche Antwort des öffentlichen Zugangswegs (`tief`): Antwortgleichheit umgesetzt; Restpunkt der Empfehlung von Fabian am 24.12.2026 angenommen.
  - Stand 24.12.2026: erste Lesung erledigt, kein Befund hoch/kritisch; Behebung SR-B16-01/02/03/04/06 beauftragt.
  - SR-B16-06, Benachrichtigung bei Ausstellung eines Lese-Tokens, Stufe `tief`: umgesetzt; Nachprüfung offen.
  - SR-B16-04 (`tief`), Zuordnung von Tailnet-Abrufen: Repo-Teil umgesetzt; Infra-Anteil und Nachprüfung offen.
  - SR-B16-03 (`tief`): Repo-Teil umgesetzt; Infrastruktur und Nachprüfung offen.
  - SR-B16-02 (`mittel`): umgesetzt (Downloads, Schwelle 100 verschiedene Dokumente je UTC-Tag; Suche/Anzeigen nicht gezählt, Entscheid Fabian 24.12.2026).
  - _Anforderungen: 11.1_
  - _Abhängig von: 49.2, 51.1–51.3_

- [ ] 51.5 Abnahme, Ausstellung und Ablage [Fabian]
  - B16 ohne offenen Befund `hoch` oder `kritisch` abnehmen.
  - Token per Kommando oder in der Verwaltung ausstellen, direkt im Schlüsselbund ablegen (nie in Chat, Repository oder
    Logs), Abfrage-Skript ausprobieren, Protokolleinträge im Zugriffsprotokoll prüfen.
  - Stand 23.12.2026: Ausstellung in der Verwaltung mit Passkey, Ablage im Schlüsselbund, suchen/zeigen/holen über
    Tailnet, Gegenprobe ohne Tailnet, Protokolleinträge SUCHEN und HERUNTERLADEN durch Fabian bestätigt; offen:
    B16-Abnahme nach 51.4.
  - _Anforderungen: 8.1, 9.3, 11.2_
  - _Abhängig von: 51.2, 51.4_

## Welle 52 — Kontaktabfrage
- [ ] 52.1 Feldbeschränkter Lese-Endpunkt für Kontakte [Backend]
  - `GET /api/v1/kontakte?suche=<text>` für Scope `lesen` und angemeldete Benutzer mit A6; nur aktive Kontakte und höchstens 25 Treffer
  - Eigener Antworttyp mit ausschliesslich `id`, `name`, `vorname`, `uid`, `ort`, `kategorie`; keine Kontaktänderungen oder andere Kontakte-Endpunkte für Lese-Tokens freischalten
  - Grenzen, Tailnet-Zugangsweg, synchrones `SUCHEN`-Protokoll und Mandantentrennung mit Gegenprobe nachweisen; Endpunktwächter, OpenAPI und Client `partner --json` ergänzen
  - _Anforderungen: 10.2, 12.1–12.4_
  - _Abhängig von: 50.1, 50.4, 50.5, 51.1_
