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

## Zehn priorisierte Risiken und vorhandene echte Tests

Die ersten neun Punkte sind bereits durch Szenarien gegen das echte Backend belegt. Der
zehnte Punkt war nur Attrappe-abgedeckt und erhält mit diesem Änderungsstand einen echten
Browser-zu-API-Test. Damit werden keine redundanten Varianten ohne zusätzliche
Risikoreduktion ergänzt.

| Rang | Risiko                                                                                     | Bestehender oder ergänzter Nachweis                           |
| ---- | ------------------------------------------------------------------------------------------ | ------------------------------------------------------------- |
| 1    | Unvollständige Prüfsummen-/Ergebnisprotokollierung bei Upload, Ablehnung oder Dublette     | `@req-6.1`, `dokument/upload.feature`                         |
| 2    | Offenlegung der ID einer für den Benutzer unsichtbaren Dublette                            | `@req-3.4 @req-2.3`, `dokument/upload.feature`                |
| 3    | Mandantenübergreifende Dublettenerkennung                                                  | `@req-3.4 @req-1.4`, `dokument/upload.feature`                |
| 4    | Bestätigung durch unberechtigte Rollen                                                     | `@req-2.13`, `dokument/bestaetigen.feature`                   |
| 5    | Veraltete oder fehlende Version ändert ein Dokument bei der Bestätigung                    | `@req-8.8`, `dokument/bestaetigen.feature`                    |
| 6    | Doppelte eigene Belegnummer wird archiviert                                                | `@req-8.9`, `dokument/bestaetigen.feature`                    |
| 7    | Fremdbeleg-Dublette wird automatisch verworfen oder ohne Warnung bestätigt                 | `@req-8.10`, `dokument/bestaetigen.feature`                   |
| 8    | Korrektur verkürzt eine bestehende Aufbewahrung oder Sperre                                | `@req-9.7`, `dokument/aendern.feature`                        |
| 9    | Bestätigung umgeht Archivierung und Sperrpflicht                                           | `@req-8.2 @req-6.3 @req-10.2`, `dokument/bestaetigen.feature` |
| 10   | Aus der PWA angelegter Partner fehlt im echten Archiv oder wird vor Bestätigung zugeordnet | `@req-8.14`, `dokument/eingangskorb-partner-echt-pwa.feature` |

## Grenzen

Die bisherigen Attrappe-Szenarien für `8.4` und `8.13` bleiben als Oberflächentests
erhalten; die neuen Szenarien belegen zusätzlich die Integration mit dem Archiv im
Testmodus. Für `0.2`, `0.7` und `5.5` bleibt der externe Gate-/Messnachweis offen und
wird nicht durch diese Testprüfung freigegeben.
