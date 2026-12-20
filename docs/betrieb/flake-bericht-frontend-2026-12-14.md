# Flake-Bericht Frontend vom 14.12.2026

## Durchführung

Fünf aufeinanderfolgende Durchgänge auf `origin/main` bei
`45b288cf39588850e1f6d740bbc6561c24186f52`, lokal auf macOS mit Node 22.23.1
und npm 10.9.8. Die CI läuft auf Linux; die lokalen Ergebnisse ersetzen keinen
CI-Lauf. Nach `npm ci` wurden je Durchgang im Ordner `frontend` ausgeführt:

- `npx ng test --watch=false`
- `npm run pruefe:gestaltung`
- `npm run pruefe:build-info`

| Durchgang | Angular | Gestaltung | Build-Info | Rote Tests (Datei · Test · Meldung) |
| --- | --- | --- | --- | --- |
| 1 | 1'675 bestanden | 9 bestanden | 10 bestanden | Keine |
| 2 | 1'675 bestanden | 9 bestanden | 10 bestanden | Keine |
| 3 | 1'675 bestanden | 9 bestanden | 10 bestanden | Keine |
| 4 | 1'675 bestanden | 9 bestanden | 10 bestanden | Keine |
| 5 | 1'675 bestanden | 9 bestanden | 10 bestanden | Keine |

Alle Angular-Läufe umfassten 143 Testdateien. In jedem Lauf meldete jsdom, dass
`HTMLCanvasElement.getContext()` ohne zusätzliches Canvas-Paket nicht
implementiert sei; die Tests blieben grün.

## Rote Tests

| Test | rot in x/5 | Vermutete Ursache (Zeit, Reihenfolge, gemeinsamer Zustand, Timer) |
| --- | --- | --- |
| Keine | 0/5 | Keine Ursache für einen fehlgeschlagenen Test feststellbar |

## Kann-Liste

Keine: Es ist kein Test fehlgeschlagen, für den eine Behebung vorgeschlagen
werden könnte.

ERGEBNIS: Fünf Durchgänge abgeschlossen, keine roten Tests; kein Flake beobachtet.
