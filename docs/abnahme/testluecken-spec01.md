# Testlücken Spec 01 – Stand 12.12.2026 (Auftrag KBTESTS1 vom 11.12.2026)

## Prüfumfang

`ReqAbdeckungTest` wurde ausgeführt; er meldet keine Lücken unter den Kriterien aus
abgehakten Backend-Aufgaben. Das ist kein vollständiger Abgleich aller Anforderungen:
Die Prüfung wächst mit den abgehakten Aufgaben. Zusätzlich wurden die nummerierten
Kriterien von Spec 01 mit den Feature-Tags derselben Spec und den Nachweis-Vermerken
abgeglichen. Tags aus anderen Specs zählen nicht. Dateien mit `@attrappe` belegen nur
die Oberfläche, nicht den Aufruf des echten Archivs.

## Anforderungen ohne automatischen Tag- oder echten Integrationsnachweis

| Kriterium | Befund                                                                       | Einordnung                                                                                                                                                            |
| --------- | ---------------------------------------------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `0.2`     | Kein passendes `@req`-Szenario                                               | Gate-0-Prototypvergleich und Golden-Nachweis; Golden-Daten bleiben ausserhalb des Repos.                                                                              |
| `0.7`     | Kein passendes `@req`-Szenario                                               | Gate-0-Vergleichsregeln; nicht durch synthetische CI-Daten als Golden-Nachweis ersetzbar.                                                                             |
| `5.5`     | Kein passendes Spec-01-`@req`-Szenario                                       | p95-Leistungsnachweis mit der festgelegten Stufe-B-Messumgebung; ein Unit- oder CI-Test wäre kein Ersatz.                                                             |
| `8.4`     | Browser-Szenarien nur in `dokument/eingangskorb-pwa.feature` mit `@attrappe` | Backend-Bestätigung ist separat getestet; die PWA-Integration mit dem echten Archiv bleibt offen.                                                                     |
| `8.13`    | Browser-Szenarien nur in `dokument/eingangskorb-pwa.feature` mit `@attrappe` | Die Erhaltung des Entwurfs nach der Grossansicht ist nicht gegen die echte API geprüft.                                                                               |
| `8.14`    | Vor diesem Bericht nur `@attrappe`                                           | Durch `dokument/eingangskorb-partner-echt-pwa.feature` ergänzt: echte Kontaktanlage, Entwurf ohne Dokumentzuordnung und Zuordnung erst bei erfolgreicher Bestätigung. |

Die Kriterien `0.2`, `0.7` und `5.5` benötigen die vorgesehenen Gate- beziehungsweise
manuellen Nachweise. Es wird dafür kein synthetischer Test als Ersatz ausgegeben.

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
erhalten. Sie sind nicht als echte Backend-Integration ausgewiesen. Für `0.2`, `0.7` und
`5.5` bleibt der externe Gate-/Messnachweis offen und wird nicht durch diese Testprüfung
freigegeben.
