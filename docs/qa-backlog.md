# QA-Backlog

Offene Soll- und Kann-Punkte aus den Reviews vom 26. und 27.11.2026, abgeglichen mit
`origin/main`. Stand: 07.12.2026. Nur Punkte, die auf dem aktuellen Stand noch offen sind,
werden aufgeführt.

| PR | Datei | Vorschlag | Status |
| --- | --- | --- | --- |
| #654 | `docs/verfahrensbeschreibung.md`; `.kiro/specs/01-archiv-kern/tasks.md` | Die Fassung vom Treuhänder gegenlesen lassen, freigeben und als PDF/A ablegen. | Von Fabian am 03.12.2026 freigegeben; Gegenlesen durch den Treuhänder und Ablage als PDF/A stehen weiterhin aus (Aufgabe 5.7). |
| #661 | `frontend/package.json`; `frontend/cucumber.mjs` | Falls ein Szenario mit `@flaky` markiert wird, den separaten Lauf automatisiert ausführen und seinen Status sichtbar machen. | Bedingt offen: `e2e:flaky` ist ein manueller Befehl; auf `origin/main` ist aktuell kein Szenario mit `@flaky` markiert. |
