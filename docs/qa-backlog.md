# QA-Backlog

Offene Soll- und Kann-Punkte aus den Reviews vom 26. und 27.11.2026, abgeglichen mit
`origin/main`. Stand: 07.12.2026. Nur Punkte, die auf dem aktuellen Stand noch offen sind,
werden aufgeführt.

| PR | Datei | Vorschlag | Status |
| --- | --- | --- | --- |
| Spec 13, 43.1 | `docs/sicherheit/review-2026-12.md`, Abschnitt B1 | SR-B1-01 (`tief`, B1, ASVS V8): Abgleich von Schemaname und Mandant-Code im Mandantenregister. | In Arbeit (PR #1028) |
| Spec 13, 43.1 | `docs/sicherheit/review-2026-12.md`, Abschnitt B1 | SR-B1-02 (`Hinweis`, B1, ASVS V8): Zweite Trennschicht in Datenbank und Ablage; vor Gate Phase 3 entscheiden. | Offen (Security Review 2026-12). |
| Spec 13, 43.1 | `docs/sicherheit/review-2026-12.md`, Abschnitt B1 | SR-B1-03 (`Hinweis`, B1, ASVS V8): Architekturtest für die Herkunft des Mandanten in Eingangsadaptern. | In Arbeit (PR #1028) |
| #654 | `docs/verfahrensbeschreibung.md`; `.kiro/specs/01-archiv-kern/tasks.md` | Die Fassung vom Treuhänder gegenlesen lassen, freigeben und als PDF/A ablegen. | Von Fabian am 03.12.2026 freigegeben; Gegenlesen durch den Treuhänder und Ablage als PDF/A stehen weiterhin aus (Aufgabe 5.7). |
| #661 | `frontend/package.json`; `frontend/cucumber.mjs` | Falls ein Szenario mit `@flaky` markiert wird, den separaten Lauf automatisiert ausführen und seinen Status sichtbar machen. | Bedingt offen: `e2e:flaky` ist ein manueller Befehl; auf `origin/main` ist aktuell kein Szenario mit `@flaky` markiert. |
| Spec 13, 43.5 | `docs/sicherheit/review-2026-12.md`, Abschnitt B5 | SR-B5-04 (`tief`, B5, ASVS V2): Erkennung der Trennblätter härten. | Offen (Security Review 2026-12). |
| Spec 13, 43.5 | `docs/sicherheit/review-2026-12.md`, Abschnitt B5 | SR-B5-05 (`tief`, B5, ASVS V5): Grenzen der Stapel-Vorschau angleichen. | Offen (Security Review 2026-12). |
| Spec 13, 43.5 | `docs/sicherheit/review-2026-12.md`, Abschnitt B5 | SR-B5-06 (`Hinweis`, B5, ASVS V5): zusätzliche Härtung der Dateiauslieferung. | Offen (Security Review 2026-12). |
| Spec 13, 43.8 | `docs/sicherheit/review-2026-12.md`, Abschnitt B8 | SR-B8-05 (`tief`, B8, ASVS V11): Schlüsselwechsel des Datenschlüssels. | Offen (Security Review 2026-12). |
| Spec 13, 43.8 | `docs/sicherheit/review-2026-12.md`, Abschnitt B8 | SR-B8-06 (`Hinweis`, B8, ASVS V16): Zuordnung spät festgeschriebener Zeilen zum Manifest-Fenster. | Offen (Security Review 2026-12). |
| Spec 13, 43.8 | `docs/sicherheit/review-2026-12.md`, Abschnitt B8 | SR-B8-07 (`Hinweis`, B8, ASVS V13): Laufende Prüfung der Bucket-Konfiguration. | Offen (Security Review 2026-12). |
| Spec 13, 43.2 | `docs/sicherheit/review-2026-12.md`, Abschnitt B2 | SR-B2-03 (`tief`, B2, ASVS V10): Redirect- und Post-Logout-URIs des PWA-Clients nicht exakt. | Offen (Security Review 2026-12). |
| Spec 13, 43.2 | `docs/sicherheit/review-2026-12.md`, Abschnitt B2 | SR-B2-04 (`tief`, B2, ASVS V7): Sitzungsdauer und Leerlauf der Anmeldung. | Offen (Security Review 2026-12). |
| Spec 13, 43.2 | `docs/sicherheit/review-2026-12.md`, Abschnitt B2 | SR-B2-05 (`tief`, B2, ASVS V6): Passwort-Richtlinie ohne Liste häufiger Passwörter. | Offen (Security Review 2026-12). |
| Spec 13, 43.2 | `docs/sicherheit/review-2026-12.md`, Abschnitt B2 | SR-B2-06 (`Hinweis`, B2, ASVS V6, V16): Ereignistypen des Realms für erfolgreiche Anmeldungen. | Offen (Security Review 2026-12). |
| Spec 13, 43.2 | `docs/sicherheit/review-2026-12.md`, Abschnitt B2 | SR-B2-07 (`Hinweis`, B2, ASVS V13): Abgleich des laufenden Realms mit dem Export. | Offen (Security Review 2026-12). |
| Spec 13, 43.2 | `docs/sicherheit/review-2026-12.md`, Abschnitt B2 | SR-B2-08 (`Hinweis`, B2, ASVS V9, V10): Abweichungen nur von ASVS Level 3. | Offen (Security Review 2026-12). |
| Spec 13, 43.4 | `docs/sicherheit/review-2026-12.md`, Abschnitt B4 | SR-B4-02 (`tief`, B4, ASVS V16): Quelladresse in Protokollen ohne einheitliche Auflösung. | Offen (Security Review 2026-12). |
| Spec 13, 43.4 | `docs/sicherheit/review-2026-12.md`, Abschnitt B4 | SR-B4-03 (`tief`, B4, ASVS V13): Vertrauensnetz der Quelladresse; Punkt für die Prüfliste Betrieb (44.3). | Offen (Security Review 2026-12). |
| Spec 13, 43.4 | `docs/sicherheit/review-2026-12.md`, Abschnitt B4 | SR-B4-04 (`tief`, B4, ASVS V16): Nachvollziehbarkeit von Schlüsselereignissen. | Offen (Security Review 2026-12). |
| Spec 13, 43.4 | `docs/sicherheit/review-2026-12.md`, Abschnitt B4 | SR-B4-05 (`Hinweis`, B4, ASVS V6): Absender-Einschränkung der Webseiten-Schlüssel. | Offen (Security Review 2026-12). |
| Spec 13, 43.4 | `docs/sicherheit/review-2026-12.md`, Abschnitt B4 | SR-B4-06 (`Hinweis`, B4, ASVS V16): Spur der Prüfsummen-Abfrage des Import-Tokens. | Offen (Security Review 2026-12). |
| Spec 13, 43.6 | `docs/sicherheit/review-2026-12.md`, Abschnitt B6 | SR-B6-03 (`tief`, B6, ASVS V2): Message-ID als gemeinsamer Schlüssel der Mail-Kanäle. | Offen (Security Review 2026-12). |
| Spec 13, 43.6 | `docs/sicherheit/review-2026-12.md`, Abschnitt B6 | SR-B6-04 (`tief`, B6, ASVS V2): Mengengrenzen und Vorrang im Mail- und Scan-Eingang. | Offen (Security Review 2026-12). |
| Spec 13, 43.6 | `docs/sicherheit/review-2026-12.md`, Abschnitt B6 | SR-B6-05 (`Hinweis`, B6, ASVS V16): Verknüpfung von SFTP-Ereignis und Stapel. | Offen (Security Review 2026-12). |
| Spec 13, 43.6 | `docs/sicherheit/review-2026-12.md`, Abschnitt B6 | SR-B6-06 (`Hinweis`, B6, ASVS V16): Quelle der Uploads mit Import-Token. | Offen (Security Review 2026-12). |
| Spec 13, 43.6 | `docs/sicherheit/review-2026-12.md`, Abschnitt B6 | SR-B6-07 (`Hinweis`, B6, ASVS V13): Netzanschluss des Dienstes `sftp`; ändert Spec 01, 16.28, Entscheid Fabian. | Offen (Security Review 2026-12). |
