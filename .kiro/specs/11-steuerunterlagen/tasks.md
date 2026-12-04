# Umsetzungsplan — 11 Steuerunterlagen

## Status und Arbeitsweise

Diese Aufgaben sind ein Vorschlag; der Merge gibt das Zielbild von Spec 11 und ADR-022 frei,
die Umsetzung bleibt bis zur Freigabe der Entscheid-Nachträge in Welle 32 gesperrt. Der Auftrag
vom 03.12.2026 umfasst ausschliesslich
Bestandsaufnahme und Spec, keine Code-, Datenbank-, Seed-, UI-, Infrastruktur- oder
Workflow-Änderung.

Wellen 32–35 schliessen an Spec 01, Welle 31 an und sind nach den tatsächlichen Abhängigkeiten zu
starten. Pro Aufgabe gilt ein eigener Branch und PR gemäss `CLAUDE.md`. Anforderungen werden als
`@req-x.y` mit dem Spec-Tag `@spec-11` in `features/steuerunterlagen/` abgedeckt, ausser das
Requirement nennt einen Dokument- oder manuellen Nachweis. Alle Testdaten sind synthetisch. Keine
echten Steuerunterlagen in CI, Logs, Tickets oder Repository.

Rollen: **[Backend]**, **[Frontend]**, **[Infra]**, **[QA]**, **[Fabian]** (Entscheide, rechtliche
Prüfung und Gates). **[Infra]** bezeichnet hier künftige Planung und Prüfung; es erlaubt keinen
Agentenzugriff auf Server, Secrets oder VPS.

## Welle 32 — Entscheide und Freigabe

- [ ] 32.1 Offene Produktentscheide OD-1 bis OD-7 und OD-9 bis OD-12 klären [Fabian]
  - Die Fragen und Empfehlungen stehen in der [Entscheidvorlage](entscheidvorlage.md).
  - Privater Mandant, Kantons-/Formularbezug, Startkategorien, Teilbeträge, Treuhänderfreigabe je
    Jahr einschliesslich Dokumenten und Jahresexport, Steuerjahr/MWST-Perioden, alle
    Artefaktgrenzen und Ablagen, KI-Nachlauf, sensible Kategorien, Chat-Ablagen und
    Steuer-Funktionsschalter festhalten.
  - Requirements, Datenmodell und Rollenentscheid in Spec 11 nachführen, ohne Kriterien
    stillschweigend umzudeuten.
  - _Anforderungen: 1.2, 1.4–1.6, 2.6, 3.4, 3.10–3.11, 5.5, 6.4, 7.5, 8.3, 8.5–8.6, 9.3, 12.3_

- [ ] 32.2 Aufbewahrung und Löschung fachlich prüfen [Fabian]
  - OD-8 mit einer Fachperson prüfen; Umgang mit Markierungshistorie, CSV/XLSX, Mappe und Sicherungen in
    Spec 08 nachführen, falls dafür ein Entscheid vorliegt.
  - _Anforderungen: 11.1–11.3_

- [ ] 32.3 Entscheid-Nachträge freigeben [Fabian]
  - Die Nachträge aus 32.1 und 32.2 sowie erforderliche Folgeänderungen an Specs und ADR-022
    per Merge freigeben; das Zielbild ist bereits durch den Merge von Spec 11 freigegeben.
    Die Spezifikation bleibt ausdrücklich keine Steuerberatung oder Rechtsauskunft.
  - _Anforderungen: 1.1–1.4, 12.1–12.3_
  - _Abhängig von: 32.1, 32.2_

## Welle 33 — Konfiguration, Datenmodell und Erfassung

- [ ] 33.1 Steuerkategorien in die Konfigurationsmechanik integrieren [Backend] [Frontend]
  - Spec 05 versioniertes Abbild, JSON-Schema, Validierung, Mandantenkonfiguration,
    Konfigurationshistorie und Pflege in der App erweitern; Kategorienamen und gegebenenfalls
    Formularabbildung nur aus dem jeweiligen Mandantenstand lesen.
  - _Anforderungen: 1.1–1.6, 9.1_
  - _Abhängig von: 32.3_

- [ ] 33.2 Markierungen, Append-only-Historie und REST-Vertrag [Backend]
  - Mandantenschema, aktuelle Markierungsversion, Statuswechsel, Betragspräzision,
    Optimistic Locking, Fehlerantworten und Audit implementieren; keine Änderungen an bestehenden
    Changesets.
  - Nachträgliches manuelles Markieren archivierter Dokumente und gemeinsame Statusmenge
    umsetzen; Status bei manuellem Anlegen und eine allfällige Rücksetzung bei Änderung einer
    bestätigten Markierung nach 3.8 festlegen.
  - _Anforderungen: 3.1–3.11, 10.1–10.3, 11.1–11.3_
  - _Abhängig von: 33.1_

- [ ] 33.3 Rollen, Jahresfreigabe und Sichtfilter [Backend] [QA]
  - Bestehende Rechtematrix aus Spec 01 und Vertraulichkeit vor Listen, Summen, Quellen,
    Exporten und Downloads anwenden; Jahresfreigabe nur gemäss Entscheid 32.1.
  - _Anforderungen: 8.1–8.6, 9.1–9.3_
  - _Abhängig von: 33.2_

- [ ] 33.4 KI-Schema, Prompt und Eingangskorb [Backend] [Frontend] [QA]
  - Steuerjahr, Kategorien, Betrag und Sicherheit vorschlagen; konfigurierte Werte validieren,
    Prompt-Injection-Schutz beibehalten, Vorschläge nie automatisch bestätigen; KI-Nachlauf
    nur falls und soweit OD-9 dies erlaubt.
  - _Anforderungen: 2.1–2.6, 3.2–3.4_
  - _Abhängig von: 33.1, 33.2_

## Welle 34 — Übersicht, Export und Chat

- [x] 34.1 Übersicht und SQL-Summen [Backend] [Frontend]
  - Ansicht je Mandant/Jahr/Kategorie mit Datum, Partner, Betrag, Währung und Quelle; Mehrfachauswahl
    für gemeinsame Änderungen; SQL-Summen ausschliesslich aus bestätigten und sichtbaren Markierungen.
  - _Anforderungen: 3.7, 4.1–4.4_
  - _Abhängig von: 33.2, 33.3_

- [ ] 34.2 CSV- und XLSX-Export [Backend] [QA]
  - Export mit identischem Sicht- und Summenvertrag zur Übersicht, Schutz gegen
    Tabellenformeln und Protokolleintrag; Ablage, Ablauf, Löschung und Benachrichtigung
    nach OD-7/OD-8.
  - _Anforderungen: 5.1–5.5_
  - _Abhängig von: 34.1_

- [ ] 34.3 Asynchrone PDF-Mappe und Betriebsgrenzen [Backend] [Infra] [QA]
  - Auftrag, Inhaltsverzeichnis, stabile Reihenfolge, archivierte PDF/A-Dateien,
    Mandantenschutz, Statusabfrage, Downloadberechtigung und beschlossene Dokument-/Seiten-/
    Bytegrenzen; keine Server- oder Workflowänderung ohne separaten Infra-PR und Freigabe.
  - _Anforderungen: 6.1–6.5_
  - _Abhängig von: 32.1, 33.2, 33.3_

- [ ] 34.4 Lesendes Steuerwerkzeug im Chat [Backend] [QA]
  - Festes Werkzeug mit gebundenen SQL-Abfragen, Quellenlinks, Berechtigungsprüfung,
    Injection-Schutz, Schutz der Chat-Ablagen nach OD-11 und explizitem Leer-Ergebnis;
    keine freie Text-zu-SQL-Umsetzung.
  - _Anforderungen: 7.1–7.5_
  - _Abhängig von: 33.3, 34.1_

## Welle 35 — Integration, Dokumentation und Gate

- [x] 35.1 Mandanten-, Rollen- und Exporttests [QA]
  - Zwei Mandanten, alle Rollen, `PERSONAL`, unbestätigte Dokumente, mehrere Markierungen je
    Dokument, eine widerrufene Jahresfreigabe (sofern beschlossen) und unzulässige
    Summen/Downloads prüfen.
  - _Anforderungen: 8.1–8.6, 9.1–9.3, 10.1–10.3_
  - _Abhängig von: 34.2, 34.3, 34.4_

- [ ] 35.2 Benutzeranleitung, Hilfe und Einführung nachführen [Frontend] [QA]
  - Oberfläche, Hilfe-Katalog, Benutzeranleitung und Einführung nach Spec 07 aktualisieren;
    Gestaltung und Barrierefreiheit prüfen.
  - _Anforderungen: 4.1, 5.1, 6.1, 7.1_
  - _Abhängig von: 34.1, 34.2, 34.3_

- [ ] 35.3 Abnahme und Freigabe des Steuerbereichs [Fabian] [QA]
  - Nur synthetische Tests; Gate-Bericht mit Summen, Quellen, Mandantentrennung,
    Rollenprüfung und vollständiger Mappe. Keine echten Steuerdaten in CI.
  - _Anforderungen: 4.1–4.4, 5.1–5.5, 6.1–6.5, 7.1–7.5, 12.1–12.3_
  - _Abhängig von: 35.1, 35.2_
