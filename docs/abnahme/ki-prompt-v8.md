# Entscheid: KI-Erfassungsprompt v8

**Stand:** 16.12.2026
**Entscheid Fabian vom 16.12.2026:** v8 wird mit einem neuen Golden-Lauf abgenommen, vor dem ersten echten Beleg. **Abnahme Fabian vom 16.12.2026:** v8 ist auf Grundlage des Gate-Laufs desselben Tags abgenommen. Der Go für Stufe B am 18.12.2026 ohne echte Belege ist davon nicht betroffen.

## Kurzbefund

Gate 0 belegt für `urinet` Prompt `v6-7a39224f2f5e`, Nachbearbeitung `nb-2026-11-12` und Schwelle `0.8`. Das Backend erzeugt inzwischen `v8-56069190cb30`; der Gate-Lauf mit v8 vom 16.12.2026 erfüllt beide Kriterien (18/20 Belege, 0 falsche Felder ab Schwelle 0.8; `docs/spikes/golden-ergebnis.md`, «Lauf mit Prompt v8»). Fabian hat v8 am selben Tag abgenommen.

Dazwischen liegt ein Gate-Lauf mit v7: Fabian hat am 10.12.2026 Prompt `v7-34d1317f6ec5` laufen lassen (`docs/spikes/golden-ergebnis.md`, «Lauf mit Prompt v7 (10.12.2026)»): 18/20 Belege richtig, 0 falsche Felder ab Schwelle 0.8, zwei Belege ohne Vorschlag. Einschränkung: v7 und v6 liefen auf demselben Prüfteil. Der Lauf zeigt den Stand von v7 und ersetzt keinen v8-Nachweis; `GATE_KENNUNG` im Backend bleibt unverändert.

Der Golden-Spike steht seit PR #1453 auf v8; Prompt, QR-Aufbereitung und Nachrichten werden im `PromptParityTest` mit dem Backend verglichen, alle 96 Offline-Tests sind grün. Der Ablauf steht in `spikes/golden-lauf/README.md`, «Lauf mit Prompt v8».

## Änderungen seit dem Gate v6

| PR | Änderung und Grund | Mögliche Auswirkung |
| --- | --- | --- |
| [#93](https://github.com/Urinet-ch/dokumentenmanagement/pull/93) | v6-Prompt, Antwortschema und Nachbearbeitung aus dem Golden-Spike in die Backend-Erfassung übernommen. | Referenzimplementierung des Gate-Stands, keine eigene neue Abnahme. |
| [#109](https://github.com/Urinet-ch/dokumentenmanagement/pull/109) | Optionale Korrekturbeispiele aus bestätigten Vorschlägen ergänzt; standardmässig ausgeschaltet. Die Nachbearbeitung berücksichtigt nur für passende Felder einen Sicherheitswert. | Kann bei Aktivierung alle vorgeschlagenen Felder beeinflussen. Nicht Teil des Gate-Laufs. |
| [#229](https://github.com/Urinet-ch/dokumentenmanagement/pull/229) | Zusätzliche Einordnungshinweise nur für `vhf-gsk`; damit hat `urinet` keine Promptänderung erhalten. | Keine für `urinet`. |
| [#326](https://github.com/Urinet-ch/dokumentenmanagement/pull/326) | Prompt, Schema und Nachbearbeitung aus der Mandantenkonfiguration abgeleitet: KI-Hinweise, Felder und Klassifikationen sowie Art-Attribute für Ausstellerkennung, Umstufung und Belegnummern. Req 8.3 verlangt für `urinet` den Snapshotvergleich mit dem bisherigen Stand. | Schema und Feldregeln können bei Konfigurationsänderungen variieren; der Abgleich nach Req 8.3 ist kein neuer Golden-Nachweis. |
| [#906](https://github.com/Urinet-ch/dokumentenmanagement/pull/906) | Aktive Steuerkategorien und bedingte Steuer-Vorschläge im Prompt-/Schema-Pfad ergänzt und an die Steuerverarbeitung übergeben. | Je nach aktiven Kategorien zusätzliche Felder und Vorschläge; getrennt vom ursprünglichen v6-Gate zu betrachten. |
| [#953](https://github.com/Urinet-ch/dokumentenmanagement/pull/953) | v7: Eingabe und Prompttext für den OCR-Belegtext vereinheitlicht (Req 7.1); der PR nennt einen nötigen Golden-Lauf. | Potenziell alle Felder, weil sich der dem Modell übergebene Text und die Anweisung ändern. |
| [#1161](https://github.com/Urinet-ch/dokumentenmanagement/pull/1161) | Golden-Spike an v7 angeglichen. | Keine Abnahme; der Spike wurde nicht auf v8 aktualisiert. |
| [#1261](https://github.com/Urinet-ch/dokumentenmanagement/pull/1261) | v8: QR-Daten werden wie der OCR-Text formatiert; die Anweisung umfasst nun beide Eingaben. QR-Werte werden zudem geprüft, vereinheitlicht und begrenzt. | Besonders `partnerName`, `partnerIban`, `betrag`, `waehrung` und `qrReferenz`; mittelbar auch Art und weitere Felder. |
| [#1417](https://github.com/Urinet-ch/dokumentenmanagement/pull/1417), [#1422](https://github.com/Urinet-ch/dokumentenmanagement/pull/1422) | Korrekturbeispiele einheitlich serialisiert; entfernte Beispielwerte werden als fehlend dargestellt. Die Funktion bleibt standardmässig aus. | Bei Aktivierung zusätzliche Eingaben; nicht vom v6-Gate abgedeckt und nicht durch die v8-Kennung allein erfasst. |

Das feste Kernantwortschema `MetadatenVorschlag` und die Nachbearbeitungskennung `nb-2026-11-12` wurden in PR #1261 nicht geändert. Die konfigurationsabhängigen Schema-Erweiterungen aus #326 und #906 können dennoch zusätzliche Felder enthalten. Für v8 gibt es keinen Nachweis, dass die geänderte QR-Aufbereitung keine messbare Auswirkung hat.

## Was die Specs verlangen

- **Spec 01, Req 0.3 und 0.9:** Prompt, Modell, Regeln und Schwelle werden nur am Abstimmungsteil festgelegt und vor dem Gate eingefroren. Nach einer Änderung ist vor der Übernahme ein neuer Lauf erforderlich. Gate: mindestens 18 von 20 zurückgehaltenen Belegen mit Art, Datum, Partner und Betrag richtig und höchstens ein Fehler unter den Feldern mit Sicherheit ab der Schwelle. Für `urinet` ist die Gate-Schwelle `0.8`. Für denselben Prüfteil dürfen die Werte nach dem Gate nicht geändert und die zurückgehaltenen Fälle nicht zum Abstimmen verwendet werden. Req 0.10 erlaubt synthetische Belege.
- **Durchführung:** Die Aufgaben zu Gate 0 und die Akzeptanzkriterien nennen den Golden-Lauf als manuellen Nachweis durch Fabian. Er führt den Abstimmungslauf und danach den Gate-Lauf aus; die 30 Abstimmungsfälle und die 20 zurückgehaltenen Fälle bleiben strikt getrennt.
- **Spec 05, Req 8.3–8.4:** Der Snapshotvergleich belegt, dass die Konfigurationsumstellung für `urinet` den bisherigen Prompt, das Schema und die Nachbearbeitung bewahrt hat. Er ersetzt keine Abnahme einer später geänderten Anweisung. `urinet` ist bisher über Gate 0 freigegeben.
- **Spec 05, Req 8.9:** Für Mandanten ohne eigenen Golden-Datensatz gilt stattdessen eine Stichprobe von 20–30 repräsentativen Dokumenten: für jedes KI-Feld mindestens 20 bewertete Dokumente und höchstens 10 % Korrekturen. Das ist der alternative Weg, nicht der Nachweis für `urinet`.

## Optionen und Aufwand

| Option | Aufwand / Folge |
| --- | --- |
| **v8 neu abnehmen (empfohlen)** | Zuerst Spike auf v8 aktualisieren und Offline-Parität für Prompt, Schema und Nachbearbeitung herstellen; Schätzung 0.5–1 Arbeitstag Entwicklung. Danach Abstimmung und Gate durch Fabian. Aufrufkosten für v8 sind nicht belegt. |
| **Auf v6 zurück** | Ganze v6-Eingabe und -Anweisung wiederherstellen, nicht bloss die Versionskonstante. Schätzung 0.5–1 Arbeitstag Entwicklung und Tests. Das v6-Gate ist dokumentiert; neue Funktionen wie Korrekturbeispiele müssen ausgeschaltet bleiben. |
| **KI bis zur Abnahme ausschalten** | Aktuell gibt es kein unterstütztes Kommando, um `ki_freigegeben` zu widerrufen: `ki-freigeben` setzt nur frei, Konfigurationseinspielen erhält den Live-Wert. Dafür wäre zuerst eine getestete, reversible Betreiberfunktion nötig; Schätzung 0.5–1 Arbeitstag Entwicklung. Bis sie bereit und geprüft ist, dürfen keine echten Belege verarbeitet werden. |

**Empfehlung:** v8 als neue Fassung abnehmen, bevor echte Belege verarbeitet werden. Bis dahin entweder v6 vollständig wiederherstellen oder den Start verschieben; die bestehende Freigabe und eine Log-Warnung sind kein Ersatz für den fehlenden v8-Nachweis.

## Schritte für Fabian

1. Erledigt am 16.12.2026: Entscheid, v8 neu abzunehmen.
2. Für v8 eine Änderung am Golden-Spike beauftragen: Prompt, QR-Aufbereitung, Schema und Nachbearbeitung auf den Backend-Stand bringen; Prompt-Parität und alle Offline-Tests müssen grün sein. Korrekturbeispiele ausgeschaltet lassen.
3. Vor jedem KI-Aufruf den synthetischen Generator in ein neues, separates Verzeichnis ausserhalb des Repositories ausführen und dort nur synthetische Dateien behalten. Dem Golden-Werkzeug genau dieses isolierte Verzeichnis zuweisen; sein Abstimmungslauf liest auch eine optionale Erwartungsdatei auf oberster Ebene ein. Nie das übliche Golden-Verzeichnis für den synthetischen Probelauf verwenden.
   Für die Abnahme einen frischen Prüfteil mit neuem Seed erzeugen: Nach Spec 01, Req 0.9 dürfen Prompt und Regeln nach einem Gate-Lauf für denselben Prüfteil nicht mehr geändert werden. Die 20 Belege des v6-Gates zählen für v8 darum nicht, ebenso wenig die des v7-Laufs (derselbe Prüfteil). Den Prüfteil mit dem Schalter `--varianten` erzeugen, damit Partner und Beträge neu sind (`spikes/golden-lauf/README.md`).
4. Nach bestandenem Offline-Test zuerst mit synthetischen Belegen und begrenztem Umfang den v8-Ablauf prüfen. Dieser Schritt benötigt einen echten KI-Aufruf; er wurde in dieser Prüfung ausdrücklich nicht ausgeführt.
5. Für die Abnahme den v8-Prompt, das Modell `google/gemma-4-31B-it`, die Schwelle `0.8`, den Bildweg und die Nachbearbeitungsfassung vor dem Gate dokumentieren und einfrieren. Nur Fabian führt den Abstimmungslauf auf den 30 dafür vorgesehenen Fällen und anschliessend den Gate-Lauf auf den 20 zurückgehaltenen Fällen durch. Sind beide Req-0.3/0.9-Schwellen erfüllt, Kennung und aggregierte Kennzahlen dokumentieren, ohne Beleginhalte oder Zuordnungen ins Repo zu übernehmen.
6. Erst nach dieser Entscheidung den Gate-Verweis festhalten und die Betreiberfreigabe nach Spec 05 setzen. Bei nicht bestandenem Gate bleibt v8 ungefreigegeben; dann v6 wiederherstellen oder den Produktivstart verschieben.

## Ausstehend

- Der Golden-Spike ist für 47.11 an den Backend-Stand angeglichen.
- `GATE_KENNUNG` steht im Backend auf `v8-56069190cb30`; wirksam nach dem nächsten Deploy. Bis dahin warnt das Log weiter.
- Auflage A2 aus Gate 0 bleibt: Realitätsprüfung mit echten Belegen vor der Übernahme (Spec 01, Req 0.10).
- Zeitüberschreitungen des KI-Dienstes im Betrieb beobachten: Im Gate-Lauf blieben deswegen zwei Belege ohne Vorschlag.
- Für ein vorübergehendes Ausschalten der KI fehlt weiterhin eine reversible Betreiberfunktion.
