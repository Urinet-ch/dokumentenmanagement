# Aufgabenstand der Specs (29.11.2026)

## Umfang und Ergebnis

Abgleich gegen `origin/main` bei `ecbb4aafb` und die gemergten PRs seit dem 27.11.2026. In den acht
Taskdateien stehen 78 offene Checkboxen: Spec 01 22, Spec 02 11, Spec 03 8, Spec 04 8,
Spec 06 2 und Spec 09 27. Spec 05 und Spec 07 haben keine offenen Checkboxen. Spec 08
enthält keine Taskdatei und bleibt ausdrücklich ein nicht freigegebener Entwurf (#728).
Keine Checkbox wurde geändert. Ein gemergter Teil-PR allein gilt nicht als Abschluss,
wenn noch Abnahme, Betrieb, Messung oder Folgearbeiten offen sind.

**Keine zusätzliche Checkbox schliessbar:** Keine der 78 offenen Aufgaben ist anhand
der Taskdateien, der PR-Belege und der Abnahmeprotokolle vollständig abgeschlossen.
Die neuen bereits gesetzten Haken sind unten mit Belegen aufgeführt; erkennbare
Restpunkte bleiben ausdrücklich sichtbar. Entfallen, ersetzt und übernommen sind
keine erledigten Umsetzungen.

## Einzelabgleich

### Spec 01 – Archiv-Kern (22 offen)

| Aufgabe | Stand auf `main` / Beleg | Zuständig bzw. nächster Schritt |
|---|---|---|
| 0.7 | PR #18 belegt die Zugangsvorbereitung, nicht den Abschluss der gesamten Stufe A. | Fabian / Infra |
| 1.10 | Messbericht #462 hält ein erreichtes Abbruchkriterium fest; #695 ergänzt statische Prüfungen. Messvorbereitung #699, Budgetnachzug #710, Generator #727, lokaler Werkzeug-Trockenlauf #730 und Werkzeugtests #769 sind gemergt, aber kein Mess-, Health- oder OOM-Nachweis. | Fabian / Infra; erneute Messung und Nachweis, zugleich Voraussetzung von 31.3 |
| 2.6 | Teilumsetzungen in #46, #54, #266, #568, #638 sowie den am 25.11. gemergten #644 und #645; Stufe-B-Leistungsnachweis fehlt. | Backend / Infra |
| 3.7 | PWA und Eingabegrenzen in #123 und #472; die Abnahme bleibt ausstehend. | Fabian / Frontend |
| 5.4 | Kein vollständiger Produktiv- und Stufe-B-Nachweis in den geprüften Belegen. Nachtrag 28.11.2026 (Variante B): Produktion auf der bestehenden VPS, Schritte in 31.7. | Fabian / Infra; abhängig von 31.7 (bisher 5.11) |
| 5.5 | Export-, Restore- und lokale Probe-Teile in #169, #174, #194, #200, #209, #219, #222 und #542; #729 ergänzt die lokale synthetische Restore-Übung. #752 verbessert das Aufräumen der Realm-Export-Volumes. Sicherungsworkflow und vollständige Betriebsprobe bleiben offen; #755 verschiebt den Rest nach 31.4. | Infra / Backend / Fabian |
| 5.6 | App-Alarme und Kennzahlen in #91, #114, #191, #566 und #639; Aktivierung und Betriebsnachweise bleiben offen. | Backend / Infra |
| 5.7 | Entwurf #283 ist keine Freigabe; Gegenlesen und Freigabe sind laut Taskdatei offen. | Fabian |
| 5.8 | Abnahme-Gate und Belegübernahme offen; Voraussetzungen aus 5.9 und 5.11 fehlen. Nachtrag 28.11.2026: Voraussetzung ist Welle 31 statt 5.11, Übernahme über Spec 09, Welle 30. | Fabian / QA; blockiert bis 31.8 |
| 5.9 | Die externe Erreichbarkeitsprüfung des Anwendungs-Hosts und die Meldung bei fehlgeschlagenem Deploy aus #724 sind im Infra-Repo umgesetzt. Fabian entschied am 28.11.2026, auf eine eigene externe Prüfung des Anmelde-Hosts zu verzichten, da die Prüfung des Anwendungs-Hosts genügt; die separate Prüfung wurde entfernt. Fällt nur der Anmeldedienst aus, bleibt die Health der App grün. Kein Betriebsnachweis für den Anmelde-Host offen; die übrigen Schritte laufen in 31.5. | Fabian / Infra; übrige Schritte |
| 5.10 | Entwurf #284 ist keine geprüfte Notfallunterlage. | Fabian |
| 5.11 | Kein vollständiger Wechsel- und Betriebsnachweis im geprüften Stand. Nachtrag 28.11.2026: ersetzt durch Welle 31 (Variante B, keine eigene VPS). | Fabian / Infra; ersetzt durch 31.1–31.10 |
| O.8 | Repo-Umsetzung #334 und Anmeldetests #341 sind belegt; #743 führt den Entscheid zu Spec 01, 2.27 nach. Laut Taskdatei bleiben unter anderem Workflow-Pflichtprüfung, CI-Anbindung des Starttests und die Abgrenzung des Sitzungsendes nach dem Lösen offen. | Fabian / Infra / Backend; kein vollständiger Abschluss |

Welle 31 ist mit #755 hinzugekommen. Nur 31.10 ist mit Betriebsbestätigung abgehakt;
die übrigen neun Aufgaben bleiben offen.

| Aufgabe | Stand auf `main` / Beleg | Zuständig bzw. nächster Schritt |
|---|---|---|
| 31.1 | #755 dokumentiert den Entscheid Variante B; die Zielzeit für den Wiederanlauf bleibt ausdrücklich offen. | Fabian; Entscheid nach Req 16.31 |
| 31.2 | Workflow-Teil #762 ist gemergt, laut PR ohne Wirkung bis zum Merge von #757. Die Stufenwerte und übrigen Prüfungen in #757 sind noch offen. | Backend / Infra; #757, Merge und Deploy erst im Wechsel 31.7 |
| 31.3 | #699, #727 und #730 bereiten die Messung vor; #766 belegt das eigene Netz, nicht die Prüfung des gesamten laufenden Archivs. | Fabian / Infra / QA; Speicher-, Health- und Schutzmassnahmen nachweisen |
| 31.4 | Die Repo-Teile aus 5.5 und lokale Zählvergleiche #688 sind vorhanden; kein vollständiger Nachweis für Zweitkopie und wiederkehrende Restore-Probe. #781 ist offen und zählt nicht als Beleg. | Infra / Fabian; betriebliche Probe mit Zählvergleich, Laufzeit und Speicher |
| 31.5 | #724 belegt gewählte Monitoring-Teile; #755 übernimmt die übrigen Schritte aus 5.9. Kein vollständiger Betriebsnachweis. | Infra / Fabian; interne Kennzahlen, Alarme und Wartungsfenster |
| 31.6 | #758 liefert Messprojekt, Generatoren und Auswertung; #769 ergänzt Werkzeugtests. Projektziel im freigegebenen Betriebsweg, Bildweg-/Hybrid-Nachweis und Durchführung bleiben offen. | Fabian / Infra; Leistungsmessung und Ergebnisentscheid |
| 31.7 | #759 liefert Wechselanleitung und Prüfung des leeren Starts; #768 ergänzt einen Test-Timeout. Keine Bereinigung, Produktiv-Einrichtung oder Durchführung belegt. | Fabian / Infra; nach den Voraussetzungen und Spec 09, 29.10 |
| 31.8 | #755 legt Go/No-go fest; noch kein abgehaktes Gate mit Betriebsnachweisen. | Fabian / QA; erst nach 31.7 |
| 31.9 | #755 legt die Restore-Probe nach dem echten Probelauf fest; kein Lauf belegt. | Infra / Fabian; nach Spec 09, 30.1, vor 30.3 |
| 31.10 | **Abgehakt:** #766 bestätigt Umsetzung und Ausrollen durch Fabian am 28.11.2026. Der Wechsel des Archivs bleibt 31.7 und #757; kein Gesamtabschluss der Umstellung. | Kein Rest dieser Netzvorbereitung; Archivwechsel gesondert |

### Spec 02 – Abgleich-Chat (11 offen)

| Aufgabe | Stand auf `main` / Beleg | Zuständig bzw. nächster Schritt |
|---|---|---|
| 6.2 | Postfach laut Taskdatei angelegt; Ordner, Zulassungsliste und Hinterlegen der Zugangsdaten bleiben offen. Kein vollständiger Einrichtungsnachweis. | Fabian |
| 8.1–8.6 | Alle sechs sind mit Entscheid vom 15.11.2026 ausdrücklich als **entfallen** markiert; laut Welle 8 nicht umsetzen und nicht abhaken. | Kein Umsetzungsauftrag |
| 9.1 | PR #156 liefert Gerüst und Schema, nicht die manuelle Abnahme mit echtem Modell. | Fabian / QA |
| O.1–O.2 | Mit Entscheid vom 15./16.11.2026 ausdrücklich **entfallen**. | Kein Umsetzungsauftrag |
| O.3 | Mit Entscheid vom 18.11.2026 ausdrücklich **entfallen**; nicht umsetzen. | Kein Umsetzungsauftrag |

### Spec 03 – Zweiter Mandant (8 offen)

| Aufgabe | Stand auf `main` / Beleg | Zuständig bzw. nächster Schritt |
|---|---|---|
| 10.1 | #260 liefert einen ausdrücklich ungeprüften Vertragsentwurf; rechtliche Prüfung, Abstimmung, Unterzeichnung und Domain bleiben offen. | Fabian |
| 10.2 | Seeds und Testumstellung sind gemäss #615 nachgeführt; Produktiv-Provisionierung mit Object Lock/Bucket Policy und manuelle Keycloak-Einrichtung bleiben offen. S3-Isolation gehört zu 12.3. | Fabian / Infra |
| 10.3 | Branding-Teile in #228, #498, #541 und Betriebscheckliste #567; kein vollständiger Abschlussnachweis. | Frontend / Infra; parallele Arbeit nicht duplizieren |
| 10.5 | Importwerkzeug #504, CSV-Teil #252 und Berichts-/Lückennachweis #624 sind vorhanden. Keine abgeschlossene Übernahme und Abnahme der Altbestände belegt. | Backend / Fabian |
| 10.6 | Repo-Teile in #331 und #497; vollständiger Backup-Nachweis für Mandant 2 bleibt offen. | Infra |
| 11.11 | #495 belegt Repo-Umsetzung und Tests; laut Taskdatei fehlen Messung der Startwerte am Livegang und deren Nachweis. | Backend; Messung beim Livegang |
| 12.3 | Lokaler ZAP-Lauf #719 mit sechs erfolgreichen Scans; HSTS-Reihenfolge #722 und lokaler Router-Rauchtest #723 sind gemergt. Die Staging-Baseline bleibt ausstehend; deshalb bleibt die Checkbox offen. | QA / Fabian / Infra |
| 12.4 | Abnahme nicht belegt. | Fabian |

### Spec 04 – Wissensbasis (8 offen)

| Aufgabe | Stand auf `main` / Beleg | Zuständig bzw. nächster Schritt |
|---|---|---|
| 13.1 | Folgeänderungen #16 und die bisherigen Entscheide sind belegt. Offen bleibt der Umgang mit Seitenversionen gelöschter Dokumente; der gemergte Entwurf #728 entscheidet ihn ausdrücklich nicht. | Fabian; Spec zur Löschfunktion |
| 13.7 | #688 ergänzt den lokalen synthetischen Restore-Zählvergleich je Mandant; die wiederkehrende betriebliche Restore-Probe ist damit nicht nachgewiesen. | Infra |
| 16.2 | #703 und #709 bereiten das Gate vor; Prüfliste, Lauf und Gate bleiben nicht abgenommen. | Fabian / QA |
| 19.6 | #702 enthält die Checkliste, #706 präzisiert den Modellhinweis; Test-Ingest und Auswertung bleiben offen. Voraussetzungen 19.1–19.5 einschliesslich #739 und #744 sind umgesetzt. | QA / Fabian |
| 25.6 | #751 setzt 25.1–25.5 um und lässt die Abnahme auf Stufe A ausdrücklich offen. | QA / Fabian; ein- und ausschalten prüfen |
| O.4 | Keine Umsetzung belegt. | Backend |
| O.5 | Laut Taskdatei in 15.6–15.8 übernommen; nicht doppelt umsetzen. | In den übernommenen Aufgaben nachverfolgen |
| O.6 | Mit Entscheid vom 18.11.2026 ausdrücklich **entfallen**. | Kein Umsetzungsauftrag |

Neu bzw. seit dem vorigen Abgleich geschlossen:

| Aufgabe | Stand auf `main` / Beleg | Grenze |
|---|---|---|
| 18.3 | **Abgehakt:** #753 schliesst nach dem Entscheid vom 28.11.2026 die Belegmatrix, Datenschutzabgrenzung und Ablaufbereinigung; Grundlage #576, Nacharbeit #605. | Plugin bleibt ein Hinweis; Freischaltung nach Req 22.8 ist mit 25.2 / #751 umgesetzt |
| 25.1 | **Abgehakt:** #751; Zustand, Betreiber-Kommando und Funktionsabfrage, Migration mit zwei Mandanten. | Manuelle Abnahme bleibt 25.6 |
| 25.2 | **Abgehakt:** #751; Sperre in API, Chat, Suche und öffentlicher Schnittstelle. | Manuelle Abnahme bleibt 25.6 |
| 25.3 | **Abgehakt:** #751; keine neuen KI-Läufe bei Abschaltung, Daten bleiben erhalten. | Manuelle Abnahme bleibt 25.6 |
| 25.4 | **Abgehakt:** #751; Oberfläche, Einführung und Hilfe samt Browser-/axe-Nachweisen. | Manuelle Abnahme bleibt 25.6 |
| 25.5 | **Abgehakt:** #751; Folgeänderungen und Betriebsanleitung. | Anleitung ist kein Betriebsnachweis für 25.6 |

### Spec 05 – Mandanten-Konfiguration (0 offene Checkboxen)

Alle Haken sind gesetzt. 18.1 / #326 nennt trotzdem die offene
Probelauf-Betriebsart und die noch nicht konfigurierbare Ableitung der Mail-Art.
18.2 lässt die Übergangskonfiguration für Kennzahlen nach dem Entscheid vom
20.11.2026 bewusst bestehen; deren Ablösung ist eine spätere eigene Aufgabe.
Diese Grenzen werden nicht als erledigte Folgearbeiten gewertet.

### Spec 06 – Verwaltung, Einstellungen, Benutzer (2 offen)

| Aufgabe | Stand auf `main` / Beleg | Zuständig bzw. nächster Schritt |
|---|---|---|
| 21.6 | #684 dokumentiert den Zwischenstand, #686 belegt weitere manuelle Prüfungen. `docs/abnahme/verwaltung.md` bleibt ausdrücklich «noch nicht abgenommen»: Speichermessung offen; der positive Löschfall nach Frist ist nicht einzeln bestätigt. | Fabian; Abschlussnachweis |
| 26.5 | #743 setzt 26.1–26.4 um, lässt Abnahme auf iPhone und Mac ausdrücklich offen. | QA / Fabian |

Welle 26 ist mit #741 hinzugekommen; #743 liefert die Umsetzung:

| Aufgabe | Stand auf `main` / Beleg | Grenze |
|---|---|---|
| 26.1 | **Abgehakt:** #743; «Mein Konto» und Kopfzeile, Komponenten- und Browsernachweise. | Geräteabnahme bleibt 26.5 |
| 26.2 | **Repo-Teil abgehakt:** #743; Einstiege und Einschränkungen gegen Wegwerf-Keycloak geprüft. | Lauf der Realm-Vorlage auf Stufe A offen; unter «Auslegungen» im Abgleich-PR aufgeführt |
| 26.3 | **Abgehakt:** #743; eigene lokale Einstellungen und Aufnahmen, Unit- und Browsernachweise. | Geräteabnahme bleibt 26.5 |
| 26.4 | **Abgehakt:** #743; Folgeänderungen und Anleitung. | Geräteabnahme bleibt 26.5 |

### Spec 07 – Einführung und Hilfe (0 offene Checkboxen)

Alle Aufgaben einschliesslich 23.6 / #683 sind abgehakt. Die Abnahme vom
26.11.2026 steht in `docs/abnahme/hilfe.md`; fehlende Einzelergebnisse wurden
dort ausdrücklich als Grenze der Abnahme festgehalten. Die Folgeänderungen
für Wissensfreischaltung und «Mein Konto» sind mit #751 und #743 gemergt.

### Spec 09 – Produktivimport (27 offen)

Die Spec ist mit #745 hinzugekommen; #749 trägt die Entscheide und Rechte nach,
#755 den Start mit Echtbelegen. Wellen 27–29 sind kein Nachweis für den
Produktivimport in Welle 30.

| Aufgabe | Stand auf `main` / Beleg | Zuständig bzw. nächster Schritt |
|---|---|---|
| 27.1 | **Abgehakt:** Bestandsaufnahme #745, Entscheide E8–E13 #749 und E7 #755. E6 bleibt bis zum Scanner-Spike vorläufig. | Endgültiger Scanner-/Rückfallentscheid in 27.4 |
| 27.2 | **Abgehakt:** #749; Folgeänderungen und Rechte A25–A29, JUnit-Nachweise. Feature-Ordner mit #748 vorhanden. | Kein offener Teilpunkt belegt |
| 27.3 | **Prototyp abgehakt:** #748; SFTP-Prototyp, MINA-Client-Tests und Backend-Szenarien. | Scanner-Spike 27.4 und vollständiger Dienst 28.2 offen; Übernahme des CI-/Dependabot-Vorschlags laut PR offen |
| 27.4 | Kein Scanner-Spike oder endgültiger Entscheid E6 belegt; #748 ist nur der Prototyp. | Fabian |
| 27.5 | **Abgehakt:** #747; Trennblatt-Generator, Oberfläche, Anleitung und synthetische PDF-/QR-Nachweise. | Rundlauf mit Stapel gehört zu 28.8, nicht zum Abschluss von 27.5 |
| 27.6 | **Abgehakt:** #750; Quellenregister, Quellläufe und Prüfsummen-Abfrage mit Rechten und Mandantentrennung. Stapel-Prüfsummen mit #761 ergänzt. | Werkzeuge und Oberfläche in 29.1, Stapel-Integration in 28.5/28.8 |
| 28.1 | #761 liefert Datenmodell, Auftragstypen und Stapel-Prüfsummen. Req 5.1/5.2 bleiben ausdrücklich Teilnachweise; daher keine Checkbox schliessbar. | Backend; Erfassung und Zuordnung in 28.5/28.8 |
| 28.2 | Kein vollständiger Dienst belegt; Prototyp #748 ersetzt weder Scanner-Spike noch Rechte-/Grenzen-Ausbau. | Backend; abhängig von 27.4 |
| 28.3 | Kein vollständiger Compose-, Härtungs- und Budgetnachweis belegt. | Infra; abhängig von 28.2 |
| 28.4 | Kein Einrichtungs- oder Deploy-Nachweis belegt. | Fabian; nach 28.3 |
| 28.5 | Kein Scan-Eingang im Worker samt Integrationsnachweis belegt. | Backend; nach 28.1/28.2 |
| 28.6 | Keine Scanner-Einrichtung oder Druckabnahme belegt. | Fabian; nach 27.5/28.4 |
| 28.7 | Keine Seitenanalyse oder Leerseiten-Umsetzung belegt. | Backend; nach 28.5 |
| 28.8 | Kein Trennungs-/Dokument-Rundlauf belegt. | Backend; nach 27.5/28.7 |
| 28.9 | Kein vollständiger Lebenszyklus des Stapel-Originals belegt. | Backend; nach 28.8 |
| 28.10 | Keine Stapel-Oberfläche samt Aktionsnachweisen belegt. | Backend / Frontend; nach 28.8 |
| 28.11 | Rückfall nach E6 noch nicht endgültig entschieden; weder umgesetzt noch als entfallen belegt. | Backend / Fabian; Entscheid in 27.4 |
| 28.12 | **Abgehakt:** #837; Scanqualität, Seitenvermerke und Anzeige im Eingangskorb. Review-Folgen für Schwellenprüfung, gebündelte Vermerke und Rollback-Wachen im Folge-PR. | Kein offener Teilpunkt belegt |
| 29.1 | **Abgehakt:** #765; Drive-/Python-Client, Quellläufe, Trockenlauf, Quellen-Seite und Anleitung; vollständige CI im PR belegt. | Mac-Eingang bleibt die eigene Aufgabe 29.2 |
| 29.2 | #775 offen; kein Merge-Nachweis für Mac-Eingang. | Backend |
| 29.3 | #774 offen; kein Merge-Nachweis für Dateinamen-Regeln, Aliasse und Nachlauf. Formatbestätigung und Startwerte nicht vorwegnehmen. | Backend / Fabian |
| 29.4 | #767 offen; kein Merge-Nachweis für Gmail-Import. | Backend |
| 29.5 | #776 offen; kein Merge-Nachweis für fachliche Dubletten. | Backend |
| 29.6 | #777 offen; kein Merge-Nachweis für Dubletten-Oberfläche. | Frontend |
| 29.7 | #778 offen; kein Merge-Nachweis für Hauptfassungen in Auswertungen. | Backend |
| 29.8 | #779 offen; kein Merge-Nachweis für Vollständigkeitsbericht; Startwerte bleiben bei Fabian. | Backend / Frontend / Fabian |
| 29.9 | Keine freigegebene Ergänzung der Verfahrensbeschreibung belegt. | Fabian / Backend; nach 28.9/29.5 |
| 29.10 | Kein synthetischer Probelauf oder Messnachweis belegt. | Fabian / QA; Gate vor Spec 01, 31.7 |
| 30.1 | Gate Echtbelege und echter Probelauf nicht belegt; #755 legt nur die Voraussetzungen fest. | Fabian; nach 29.10 und Spec 01, 31.8 |
| 30.2 | Keine Umstellung zum Stichtag belegt. | Fabian; nach 30.1 |
| 30.3 | Kein digitaler Bestandsimport belegt. | Fabian / QA; nach 30.2 und Spec 01, 31.9 |
| 30.4 | Kein Papierimport belegt. | Fabian; nach 30.3 |
| 30.5 | Kein Abschluss-Gate belegt; liefert später zugleich den Nachweis für Spec 01, 5.8. | Fabian / QA; nach 30.4 |

## Gemergte PRs seit dem 27.11.2026

Aufgabenbezogene Änderungen sind oben zugeordnet: insbesondere #740/#751 (Welle 25),
#741/#743 (Welle 26), #745/#749/#748/#747/#750/#761/#765 (Wellen 27–29),
#755/#762/#758/#759/#766 (Welle 31) und #753 (Abschluss 18.3).
#739 und #744 ergänzen die bereits geschlossenen Aufgaben 19.4 und 19.5 der Spec 04.

Weitere Merges ergänzen QA und Vorbereitung, etwa #674/#725/#732/#733/#735
(Prüfnachweise), #719/#722/#723 (lokale öffentliche Schnittstelle),
#729/#752 (lokale Restore-Übung und Aufräumen) sowie #768/#769
(Werkzeugtests). Sie ersetzen keine offenen Betriebsabnahmen. #728 liefert
nur den Entwurf der Spec 08. Offene PRs zählen nicht als Belege auf `main`.

## Bereits im bisherigen Bericht erfasste Abschlüsse

- Spec 02 10.4 (#602); Spec 03 11.4 (#616) und 11.6 (#594); Spec 04 18.4 (#605).
- Spec 06 19.2 (Betriebsnachweise bleiben bei 19.3), 21.5 (#595 und #641) und 24.3
  (Abnahme und Ereignisnachweis belegt, #627 und #637).
- Spec 06 19.3, 20.6 und 21.2 (#686; 20.6 mit Nachtrag #685); Spec 07 23.6 (#683, Abnahme vom 26.11.).
- Spec 04 19.2 (#687, Tabellen und Seitenbilder).
- Spec 04 19.3 (#682, Fragen, Optionen und Bedingungen), 19.4 (#707, Abschnittsbefunde) und
  19.5 (#714, Tabellen-Gruppierung und Vertraulichkeitsvermerk); 19.6 bleibt offen.

## Grenzen des Abgleichs

- Offene aufgabenbezogene PRs: #757, #767, #774, #775, #776, #777, #778, #779 und #781;
  der Abgleich selbst ist #782. #731 ist geschlossen, nicht gemergt; der Entscheid
  Variante B ist mit #755 belegt.
- Alle acht Taskdateien wurden geprüft. Keine offene Checkbox erfüllt die Voraussetzungen
  für einen neuen Haken. Bereits abgehakte Aufgaben mit erkennbaren Restpunkten werden
  nicht zurückgesetzt; sie stehen unter «Auslegungen» in #782.
- Historische Zwischenstände mit «offen» sind nicht allein massgebend: zum Beispiel
  schliesst `docs/abnahme/verwaltung.md` 19.3 und 21.2, lässt aber 21.6 offen;
  `docs/abnahme/hilfe.md` bestätigt 23.6 ausdrücklich trotz fehlender Einzelergebnisse.
- Der Stand der Taskdateien und PRs ist eine Momentaufnahme, keine neue Abnahme.
- Dieser Bericht enthält keine Betriebsdetails oder Zugangsdaten.
