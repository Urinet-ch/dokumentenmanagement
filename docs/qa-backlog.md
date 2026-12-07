# QA-Backlog

Offene Soll- und Kann-Punkte aus den Reviews vom 26. und 27.11.2026, abgeglichen mit
`origin/main`. Stand: 07.12.2026. Nur Punkte, die auf dem aktuellen Stand noch offen sind,
werden aufgeführt.

| PR | Datei | Vorschlag | Status |
| --- | --- | --- | --- |
| #654 | `docs/verfahrensbeschreibung.md`; `.kiro/specs/01-archiv-kern/tasks.md` | Die Fassung vom Treuhänder gegenlesen lassen, freigeben und als PDF/A ablegen. | Von Fabian am 03.12.2026 freigegeben; Gegenlesen durch den Treuhänder und Ablage als PDF/A stehen weiterhin aus (Aufgabe 5.7). |
| #661 | `frontend/package.json`; `frontend/cucumber.mjs` | Falls ein Szenario mit `@flaky` markiert wird, den separaten Lauf automatisiert ausführen und seinen Status sichtbar machen. | Bedingt offen: `e2e:flaky` ist ein manueller Befehl; auf `origin/main` ist aktuell kein Szenario mit `@flaky` markiert. |
| Spec 13, 43.2 | `docs/sicherheit/review-2026-12.md`, Abschnitt B2 | SR-B2-03 (`tief`, B2, ASVS V10): Redirect- und Post-Logout-URIs des PWA-Clients nicht exakt. | Offen (Security Review 2026-12). |
| Spec 13, 43.2 | `docs/sicherheit/review-2026-12.md`, Abschnitt B2 | SR-B2-04 (`tief`, B2, ASVS V7): Sitzungsdauer und Leerlauf der Anmeldung. | Offen (Security Review 2026-12). |
| Spec 13, 43.2 | `docs/sicherheit/review-2026-12.md`, Abschnitt B2 | SR-B2-05 (`tief`, B2, ASVS V6): Passwort-Richtlinie ohne Liste häufiger Passwörter. | Offen (Security Review 2026-12). |
| Spec 13, 43.2 | `docs/sicherheit/review-2026-12.md`, Abschnitt B2 | SR-B2-06 (`Hinweis`, B2, ASVS V6, V16): Ereignistypen des Realms für erfolgreiche Anmeldungen. | Offen (Security Review 2026-12). |
| Spec 13, 43.2 | `docs/sicherheit/review-2026-12.md`, Abschnitt B2 | SR-B2-07 (`Hinweis`, B2, ASVS V13): Abgleich des laufenden Realms mit dem Export. | Offen (Security Review 2026-12). |
| Spec 13, 43.2 | `docs/sicherheit/review-2026-12.md`, Abschnitt B2 | SR-B2-08 (`Hinweis`, B2, ASVS V9, V10): Abweichungen nur von ASVS Level 3. | Offen (Security Review 2026-12). |
