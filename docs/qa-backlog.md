# QA-Backlog

Offene Soll- und Kann-Punkte aus den Reviews vom 26. und 27.11.2026, abgeglichen mit
`origin/main`. Nur Punkte, die auf dem aktuellen Stand noch offen sind, werden aufgeführt.

| PR | Datei | Vorschlag | Status |
| --- | --- | --- | --- |
| Spec 13, 43.1 | `docs/sicherheit/review-2026-12.md`, Abschnitt B1 | SR-B1-01 (`tief`, B1, ASVS V8): Abgleich von Schemaname und Mandant-Code im Mandantenregister. | Offen (Security Review 2026-12). |
| Spec 13, 43.1 | `docs/sicherheit/review-2026-12.md`, Abschnitt B1 | SR-B1-02 (`Hinweis`, B1, ASVS V8): Zweite Trennschicht in Datenbank und Ablage; vor Gate Phase 3 entscheiden. | Offen (Security Review 2026-12). |
| Spec 13, 43.1 | `docs/sicherheit/review-2026-12.md`, Abschnitt B1 | SR-B1-03 (`Hinweis`, B1, ASVS V8): Architekturtest für die Herkunft des Mandanten in Eingangsadaptern. | Offen (Security Review 2026-12). |
| #654 | `docs/verfahrensbeschreibung.md`; `.kiro/specs/01-archiv-kern/tasks.md` | Die Fassung vom Treuhänder gegenlesen lassen, freigeben und als PDF/A ablegen. | Offen gemäss Aufgabe 5.7; die Entwürfe wurden am Zielpfad zusammengeführt, Prüfung, Freigabe und PDF/A-Nachweis fehlen weiterhin. |
| #656 | `.kiro/specs/07-einfuehrung-hilfe/design.md` | Die Einführungs-Matrix an die umgesetzten Rechte angleichen: «Ihre erfassten Dokumente» nur A1 ohne A7; für A5 nur sichtbare, bestätigte Dokumente beschreiben. | Teilweise erledigt durch #658 und #721; die Einführungs-Matrix auf `origin/main` nennt weiterhin A5 bei den eigenen Dokumenten und spricht beim Treuhänder pauschal von wartenden Dokumenten. |
| #661 | `frontend/package.json`; `frontend/cucumber.mjs` | Falls ein Szenario mit `@flaky` markiert wird, den separaten Lauf automatisiert ausführen und seinen Status sichtbar machen. | Bedingt offen: `e2e:flaky` ist ein manueller Befehl; auf `origin/main` ist aktuell kein Szenario mit `@flaky` markiert. |
