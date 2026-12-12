# Testlücken Spec 01/09 – Stand 12.12.2026 (Auftrag KBTESTLUECKE)

## Prüfumfang

`python3 tools/pruefe_regressionstest_zuordnung.py` wurde ausgeführt und meldet, dass
alle dokumentierten Regressionstest-Methoden vorhanden sind.

`ReqAbdeckungTest` wurde mit `-Dquarkus.http.test-port=18977` ausgeführt: 18 Tests,
keine Fehler. Er meldet keine Lücken unter den Kriterien aus abgehakten Backend-Aufgaben;
dies umfasst Spec 01 und Spec 09. Das ist kein vollständiger Abgleich aller Anforderungen:
Die Prüfung wächst mit den abgehakten Aufgaben. Sie vergleicht Feature-Tags nur innerhalb
derselben Spec. Dateien mit `@attrappe` belegen nur die Oberfläche, nicht den Aufruf des
echten Archivs.

## Nicht automatisierbare Nachweise

| Kriterium | Status |
| --------- | ------ |
| `01-0.2`  | Gate-0-Nachweis; kein CI-Ersatz |
| `01-0.7`  | Gate-0-Nachweis; kein CI-Ersatz |
| `01-5.5`  | Leistungsnachweis auf Stufe B; kein CI-Ersatz |

Die Kriterien `01-0.2`, `01-0.7` und `01-5.5` benötigen die vorgesehenen Gate- beziehungsweise
manuellen Nachweise. Es wird dafür kein synthetischer Test als Ersatz ausgegeben. Die
Kriterien `01-8.4` und `01-8.13` sind mit echten Browser-Szenarien nachgewiesen und darum
nicht mehr als Lücken aufgeführt.

## Regressionstest-Zuordnung

| Kennung | Neutraler Titel | Nachweis | Status |
| ------- | --------------- | -------- | ------ |
| `01-6.1` | Upload-Prüfung | `@req-6.1`, `dokument/upload.feature` | Abgedeckt |
| `01-3.4/2.3` | Dublettenprüfung A | `@req-3.4 @req-2.3`, `dokument/upload.feature` | Abgedeckt |
| `01-3.4/1.4` | Dublettenprüfung B | `@req-3.4 @req-1.4`, `dokument/upload.feature` | Abgedeckt |
| `01-2.13` | Rollenprüfung | `@req-2.13`, `dokument/bestaetigen.feature` | Abgedeckt |
| `01-8.8` | Versionsprüfung | `@req-8.8`, `dokument/bestaetigen.feature` | Abgedeckt |
| `01-8.9` | Belegnummernprüfung | `@req-8.9`, `dokument/bestaetigen.feature` | Abgedeckt |
| `01-8.10` | Dublettenstatus | `@req-8.10`, `dokument/bestaetigen.feature` | Abgedeckt |
| `01-9.7` | Aufbewahrungsprüfung | `@req-9.7`, `dokument/aendern.feature` | Abgedeckt |
| `01-8.2/6.3/10.2` | Archivierungsprüfung | `@req-8.2 @req-6.3 @req-10.2`, `dokument/bestaetigen.feature` | Abgedeckt |
| `01-8.14` | PWA-Integration | `@req-8.14`, `dokument/eingangskorb-partner-echt-pwa.feature` | Abgedeckt |
| `09` | Produktivimport-Abdeckung | `ReqAbdeckungTest`, `features/produktivimport/` | Abgedeckt für abgehakte Aufgaben |

## Grenzen

Die bisherigen Attrappe-Szenarien für `01-8.4` und `01-8.13` bleiben als Oberflächentests
erhalten; echte Browser-Szenarien belegen zusätzlich die Integration mit dem Archiv im
Testmodus. Für `01-0.2`, `01-0.7` und `01-5.5` bleibt der externe Gate-/Messnachweis offen
und wird nicht durch diese Testprüfung freigegeben.
