# Umsetzungsplan — 11 Steuerunterlagen

## Status und Arbeitsweise

Diese Aufgaben sind ein Vorschlag. Der Merge gibt die Nachträge aus 32.1 frei. Gemäss Entscheid
Fabian vom 04.12.2026 dürfen die Umsetzungsaufgaben der Wellen 33 bis 35 vor Abschluss von 32.2
gemergt werden; bis 32.2 abgeschlossen ist, erfolgt keine physische Löschung (OD-8). 32.2 und
32.3 bleiben offen; 32.3 schliesst nach 32.2 ab und betrifft nur noch die Regeln zu Aufbewahrung
und Löschung. Der Auftrag vom 03.12.2026 umfasst ausschliesslich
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

- [x] 32.1 Produktentscheide OD-1 bis OD-7 und OD-9 bis OD-12 festhalten [Fabian]
  - Entschieden von Fabian am 04.12.2026 (Chat).
  - Die Fragen und Empfehlungen stehen in der [Entscheidvorlage](entscheidvorlage.md).
  - Privater Mandant, Kantons-/Formularbezug, Startkategorien, Teilbeträge, Treuhänderfreigabe je
    Jahr einschliesslich Dokumenten und Jahresexport, Steuerjahr/MWST-Perioden, alle
    Artefaktgrenzen und Ablagen, KI-Nachlauf, sensible Kategorien, Chat-Ablagen und
    Steuer-Funktionsschalter festhalten.
  - Requirements, Datenmodell und Rollenentscheid in Spec 11 nachführen, ohne Kriterien
    stillschweigend umzudeuten.
  - _Anforderungen: 1.2, 1.4–1.6, 2.6, 3.4, 3.10–3.11, 5.5, 6.4, 7.5, 8.3, 8.5–8.6, 9.3, 12.3_

- [ ] 32.2 Aufbewahrung und Löschung fachlich prüfen [Fabian]
  - OD-8 mit einer Fachperson gemeinsam für Markierungshistorie, CSV/XLSX, Mappe und Sicherungen
    prüfen und das Ergebnis in Spec 08 nachführen. Bis dahin keine physische Löschung.
  - _Anforderungen: 11.1–11.3_

- [ ] 32.3 Regeln zu Aufbewahrung und Löschung freigeben [Fabian]
  - Dieser PR trägt 32.1 nach. Der Merge gibt die Nachträge aus 32.1 frei; 32.3 schliesst nach
    32.2 ab. Das Ergebnis von 32.2 und nötige Nachträge an Spec 08 und ADR-022 freigeben;
    die Folgeänderungen 33.5–33.7 wurden bereits durch den Merge von #902 freigegeben. Die
    Spezifikation bleibt ausdrücklich keine Steuerberatung oder Rechtsauskunft.
  - _Anforderungen: 1.1–1.4, 12.1–12.3_
  - _Abhängig von: 32.1, 32.2_

## Welle 33 — Konfiguration, Datenmodell und Erfassung

- [x] 33.1 Steuerkategorien in die Konfigurationsmechanik integrieren [Backend] [Frontend]
  - Spec 05 versioniertes Abbild, JSON-Schema, Validierung, Mandantenkonfiguration,
    Konfigurationshistorie und Pflege in der App erweitern; den bearbeitbaren Startkatalog und
    Mindest-Vertraulichkeit je Kategorie umsetzen, private Kategorien im Firmenmandanten sperren,
    keine Formular- oder Ziffernzuordnung anbieten und den eigenen Steuer-Funktionsschalter nur
    mit mindestens einer freigegebenen aktiven Kategorie aktivieren.
  - _Anforderungen: 1.1–1.6, 9.1_
  - Merge vor 32.2 erlaubt (Entscheid Fabian 04.12.2026); physische Löschung erst nach 32.2/32.3.
  - Folge zu #912: Privater Startkatalog als Seed-Fragment für einen künftig separat
    provisionierten Privatmandanten; Gesundheitskategorien bleiben gesperrt und schützenswert.

- [x] 33.2 Markierungen, Append-only-Historie und REST-Vertrag [Backend]
  - Mandantenschema, aktuelle Markierungsversion, Statuswechsel, Betragspräzision,
    Pflichtbegründungen für manuelle Beträge, Teilbeträge und Korrekturen, Jahreszuordnung,
    Optimistic Locking, Fehlerantworten und Audit implementieren; keine Änderungen an bestehenden
    Changesets.
  - Nachträgliches manuelles Markieren archivierter Dokumente und gemeinsame Statusmenge
    umsetzen; nach 3.8 startet die manuelle Markierung als Vorschlag, Änderungen erzeugen
    einen neuen Vorschlag. Privat gilt das Kalenderjahr, für Firmen das
    Geschäftsjahr; keine unterjährigen MWST-Perioden.
  - Review #912 / F904e umgesetzt: Entfernte Kategorien mit Markierungen bleiben als inaktiv
    nachvollziehbar; besonders schützenswerte Codes bleiben anhand der Konfigurationshistorie
    geschützt, auch wenn sie entfernt und ohne Schutz neu angelegt werden. Mit Cucumber und JUnit
    für Req 1.3 abgedeckt.
  - _Anforderungen: 1.3, 3.1–3.11, 10.1–10.3, 11.1–11.3_
  - _Abhängig von: 33.1_

- [x] 33.3 Rollen, Jahresfreigabe und Sichtfilter [Backend] [QA]
  - Bestehende Rechtematrix aus Spec 01 und Vertraulichkeit vor Listen, Summen, Quellen,
    Exporten und Downloads anwenden; widerrufbare Jahresfreigabe für A32–A35 des Treuhänders,
    ohne Schreibrechte, nur mit nötigen Dokument- und Chatrechten. `mitarbeiter` und
    `geschaeftsstelle` erhalten keine Steuerrechte.
  - Schutz besonders schützenswerter Kategorien mit der Löschprüfung aus 33.2 abstimmen; ein
    Entfernen und Neuanlegen per Konfigurationsdatei darf den Schutz nicht umgehen (Review #912).
  - Ergänzung PR #916 (Spec 02, Req 7.7; Entscheid Fabian 06.12.2026): Jahresexport des
    Treuhänders im Privatmandanten nur mit aktiver Freigabe für das Exportjahr; Inhalt nach
    `SichtregelSql`, Status und Download bei Widerruf gesperrt.
  - _Anforderungen: 8.1–8.6, 9.1–9.3_
  - _Abhängig von: 33.2, 33.5, 33.6_

- [x] 33.5 Jahresfreigabe für Dokumentzugriff im Privatmandanten in Spec 01 nachführen [Fabian]
  - Freigegeben von Fabian durch Merge von #902 am 04.12.2026
  - Die Dokumentrechte im Privatmandanten so ergänzen, dass der Treuhänder Dokumente nur für
    ausdrücklich freigegebene, nicht widerrufene Jahre lesen kann; Rechte in Spec 01 ändern,
    nicht in dieser Aufgabe vorwegnehmen.
  - Bezug in Spec 11: 8.1, 8.3, 8.5, 9.3; Umsetzung und Nachweise bleiben in 33.3 und 35.1 offen

- [x] 33.6 Jahresfreigabe für Jahresexport im Privatmandanten in Spec 02 nachführen [Fabian]
  - Freigegeben von Fabian durch Merge von #902 am 04.12.2026
  - Den Jahresexport im Privatmandanten an die ausdrücklich freigegebene, nicht widerrufene
    Jahresfreigabe binden; Spec 02 ändern, nicht in dieser Aufgabe vorwegnehmen.
  - Entscheid Fabian 06.12.2026 (OD-6): Exportjahr ist das Kalenderjahr; ZIP-Inhalt und
    `belegliste.csv` folgen der Sichtregel, und Widerruf sperrt auch ausgegebene Adressen.
    Spec 02 Req 7.7 führt den Entscheid aus; Umsetzung und Export-Szenarien in PR #916.
  - Bezug in Spec 11: 8.3, 9.3; weitere Nachweise bleiben in 35.1 offen

- [x] 33.4 KI-Schema, Prompt und Eingangskorb [Backend] [Frontend] [QA]
  - Steuerjahr, Kategorien, Betrag und Sicherheit vorschlagen; konfigurierte Werte validieren,
    Prompt-Injection-Schutz beibehalten, Vorschläge nie automatisch bestätigen; KI-Nachlauf nur
    für ausdrücklich ausgewählte archivierte Dokumente einschliesslich Bestandsimport 2026,
    gestartet durch A30/A6, mit Verbrauch nach Spec 01. Entscheid Fabian 06.12.2026: Monatsbudget
    CHF 10 / CHF 0.75 je Million Ausgabe-Tokens (Infomaniak-Preisliste 08.11.2026, exkl. MWST)
    ergibt 13.33 Mio., abgerundet auf 13'000'000 Tokens; Prüfung vor jedem Dokument und Modellaufruf,
    ein laufender Aufruf kann die Grenze überschreiten.
  - _Anforderungen: 2.1–2.6, 3.2–3.4_
  - _Abhängig von: 33.1, 33.2_

- [x] 33.7 Steuerinhalte in Chat und Wissensbasis in Spec 02/04 nachführen [Fabian]
  - Freigegeben von Fabian durch Merge von #902 am 04.12.2026
  - Folgeänderungen zu OD-11 an Spec 02/04 nachführen und freigeben: Steuerfragen, Antworten,
    Quellen und Werkzeugparameter weder im Gesprächsverlauf noch im Bewertungsexport speichern
    oder als Wissensbasis-Vorschlag zulassen.
  - Bezug in Spec 11: 7.5; Umsetzung und Nachweise bleiben in 34.4 und 35.1 offen

## Welle 34 — Übersicht, Export und Chat

- [x] 34.1 Übersicht und SQL-Summen [Backend] [Frontend]
  - Ansicht je Mandant/Jahr/Kategorie mit Datum, Partner, Betrag, Währung und Quelle; Mehrfachauswahl
    für gemeinsame Änderungen; SQL-Summen ausschliesslich aus bestätigten und sichtbaren Markierungen.
  - _Anforderungen: 3.7, 4.1–4.4_
  - _Abhängig von: 33.2, 33.3_

- [x] 34.2 CSV- und XLSX-Export [Backend] [QA]
  - Export mit identischem Sicht- und Summenvertrag zur Übersicht, direkt streamen, Schutz gegen
    Tabellenformeln und Protokolleintrag; Löschung und Aufbewahrung bleiben bis 32.2 offen.
  - _Anforderungen: 5.1–5.5_
  - _Abhängig von: 34.1_

- [ ] 34.3 Asynchrone PDF-Mappe und Betriebsgrenzen [Backend] [Frontend] [Infra] [QA]
  - Auftrag, Inhaltsverzeichnis, stabile Reihenfolge, archivierte PDF/A-Dateien,
    Mandantenschutz, Statusabfrage, Downloadberechtigung, 24-Stunden-Download, Benachrichtigung
    nur mit Link und Export-ID sowie die Grenzen 200 Dokumente, 2'000 Seiten, 100 MiB je
    Eingabedatei, je 500 MiB für Eingaben gesamt und Ausgabe. Nach 24 Stunden Download sperren,
    keine gesonderte Sicherung der Mappe; bis 32.2 keine physische Löschung.
    Keine Server- oder Workflowänderung ohne separaten Infra-PR und Freigabe.
  - Teilstand: Inhaber mit A32 und A34 können die Mappe in der Steuerübersicht anfordern, ihren
    Status über den Mail-Link oder nach der Anforderung anzeigen und sie herunterladen. Treuhänder
    erhalten dieselben A34-Wege nur mit aktiver Jahresfreigabe; das Steuerjahr und die Sichtbarkeit
    der Quelldokumente werden bei Anforderung, Status und Download erneut geprüft (33.3).
  - Ergänzt: Die fünf Betriebsgrenzen sind über `archiv.steuer.mappe.*` konfigurierbar und haben
    die beschlossenen Standardwerte. Überschreitungen brechen den Auftrag kontrolliert mit einer
    deutschen, handlungsorientierten Meldung ab; Grenzwert und knapp darüber sind geprüft.
    Inhaltsverzeichnis, stabile Reihenfolge, 24-Stunden-Sperre, Benachrichtigung ohne Inhalte und
    Mandantenschutz waren bereits umgesetzt. Die bestehende Steuerübersicht zeigt Auftragsfehler;
    deshalb keine Frontend-, Anleitung- oder Hilfeänderung.
  - Offen für Fabian (Infra): Umsetzung der festgelegten Sicherungsregel (keine gesonderte
    Sicherung der Mappe), Lebenszyklus und physische Löschung nach 32.2/32.3 sowie allfällige
    Workflow-/Betriebsgrenzen. Nicht Teil dieses Backend-/Frontend-/QA-Umfangs; nötige
    Workflowänderungen gehören in einen separaten Infra-PR.
  - _Anforderungen: 6.1–6.5_
  - _Abhängig von: 33.2, 33.3_
  - Merge vor 32.2 erlaubt (Entscheid Fabian 04.12.2026); physische Löschung erst nach 32.2/32.3.

- [x] 34.4 Lesendes Steuerwerkzeug im Chat [Backend] [QA]
  - Festes Werkzeug mit gebundenen SQL-Abfragen, Quellenlinks, Berechtigungsprüfung,
    Injection-Schutz und explizitem Leer-Ergebnis; Steuerfragen, Antworten, Quellen und
    Werkzeugparameter weder im Gesprächsverlauf noch im Bewertungsexport speichern oder als
    Wissensbasis-Vorschlag zulassen. Keine freie Text-zu-SQL-Umsetzung.
  - Erkennung ohne persistierte Nachricht: Vor Weitergabe des ersten Ereignisses von `steuer_uebersicht` wird `verlauf_vollstaendig = false` dauerhaft am Gespräch gesetzt; damit bleiben auch frühere Antworten für Analysevorschläge gesperrt (Spec 04, design.md, «Umsetzung 38.1»).
  - Der Backend-Anteil für den `inhaber` ist umgesetzt. Nach Integration von 33.3 (#916) erhält der
    `treuhaender` das Werkzeug nur mit aktiver Jahresfreigabe; beim Aufruf wird das konkrete Jahr geprüft.
    Nachweise: gebundene SQL-Parameter (JUnit), Mandantentrennung, Rollen, Injection, Leer-Ergebnis
    und Quellenlinks (Cucumber); Prompt-Injection über den produktiven Steuerwerkzeug-Adapter sowie
    Kennzeichnung der Steuerdokumenttexte als Daten (Cucumber und JUnit); Jahresfreigabe, Widerruf
    und falsches Jahr (`SteuerSichtImChatAdapterTest`, JUnit); Treuhändergespräch,
    Bewertungsexport und Verlaufssperre (Cucumber); `verlauf_vollstaendig = false` vor Ausgabe des
    ersten Ereignisses (JUnit und Cucumber).
  - _Anforderungen: 7.1–7.5_
  - _Abhängig von: 33.3, 33.7, 34.1_

## Welle 35 — Integration, Dokumentation und Gate

- [x] 35.1 Mandanten-, Rollen- und Exporttests [QA]
  - Teilstand (PR #918 und #957) durch Treuhänder-Fälle ergänzt: gültige, fehlende und widerrufene Jahresfreigabe für Übersicht, CSV/XLSX und PDF-Mappe; falsches Jahr, fremder Mandant, Schreibversuche sowie verweigerte Summen und Downloads ohne Inhaltsleck geprüft. Req 8.5 und 9.3 durch Rollen- und Isolationstests abgedeckt.
  - Zwei Mandanten, alle Rollen, `PERSONAL`, unbestätigte Dokumente, mehrere Markierungen je
    Dokument, erteilte und widerrufene Jahresfreigaben sowie unzulässige Summen/Downloads prüfen.
  - _Anforderungen: 8.1–8.6, 9.1–9.3, 10.1–10.3_
  - _Abhängig von: 34.2, 34.3, 34.4_

- [x] 35.2 Benutzeranleitung, Hilfe und Einführung nachführen [Frontend] [QA]
  - Oberfläche, Hilfe-Katalog, Benutzeranleitung und Einführung nach Spec 07 aktualisieren;
    Gestaltung und Barrierefreiheit prüfen.
  - _Anforderungen: 4.1, 5.1, 6.1, 7.1_
  - _Abhängig von: 34.1, 34.2, 34.3_

- [ ] 35.3 Abnahme und Freigabe des Steuerbereichs [Fabian] [QA]
  - Nur synthetische Tests; Gate-Bericht mit Summen, Quellen, Mandantentrennung,
    Rollenprüfung und vollständiger Mappe. Keine echten Steuerdaten in CI.
  - _Anforderungen: 4.1–4.4, 5.1–5.5, 6.1–6.5, 7.1–7.5, 12.1–12.3_
  - _Abhängig von: 35.1, 35.2_

- [x] 35.4 Bedienfläche für die Jahresfreigabe [Frontend] [QA]
  - Entscheid Fabian 01.01.2027: Umsetzung jetzt, auch wenn die Abnahme 35.3 noch aussteht; 35.3 bleibt offen.
  - Entscheid Fabian 07.12.2026 (OD-15): erst nach dem Stichtag, nach Spec 01, Welle 31 und Spec 13,
    Wellen 42 bis 44. Stichtag neu 18.12.2026 (Entscheid 11.12.2026, bisher 01.01.2027). **Nachtrag 11.12.2026:**
    Die Aufgabe wird nicht vorgezogen; die Bedienfläche bleibt frühestens ab 01.01.2027 vorgesehen.
  - Entscheid Fabian 31.12.2026: Die Steuerübersicht samt PDF-Mappe ist für Treuhänder mit Jahresfreigabe jetzt in
    der App sichtbar, nicht erst mit dieser Aufgabe (#2125). Offen bleibt hier die Bedienfläche zum Erteilen und
    Widerrufen der Freigabe.
  - Entscheid Fabian 01.01.2027: Die Karte zeigt die aktiven Freigaben je Person mit Steuerjahr und Freigabezeitpunkt.
    Dafür ist eine reine Leseabfrage des jeweils letzten Stands pro Treuhänder und Jahr im eigenen Mandanten erlaubt;
    nur Inhaber mit A37 dürfen sie abrufen. Es entsteht kein neues Recht.
  - Karte «Freigaben für den Treuhänder» unter «Verwaltung», nur für `inhaber` (A37): Erteilen nur an aktive
    Treuhänder; aktive Freigaben direkt am Jahr mit der bestehenden Rückfrage widerrufen. Nach Erteilen und Widerrufen
    werden Benutzer und Freigaben neu geladen. Aktive Freigaben bleiben auch sichtbar und widerrufbar, wenn die Person
    nicht mehr als Treuhänder geführt wird; bei unbekannter Person eine neutrale Bezeichnung zeigen.
  - Umsetzung: Die Leseabfrage liefert aktive letzte Stände und zeigt bei einem Fehler eine Meldung mit
    Wiederholungsmöglichkeit statt eines Leerzustands.
  - Treuhänder mit offener Einladung erscheinen ohne Freigabemöglichkeit mit Hinweis, dass die Freigabe nach der ersten
    Anmeldung möglich ist (OD-14).
  - Die fertige Steuermappe bleibt nach einer geänderten oder abgelehnten Markierung bis zum Ablauf (höchstens
    24 Stunden) abrufbar; beim Download gelten weiterhin die aktuelle Jahresfreigabe und Sichtbarkeit der Quelldokumente.
  - Gestaltung nach `docs/oberflaeche/README.md`, Benutzeranleitung, Hilfe-Katalog; Szenarien mit zwei Mandanten,
    allen Rollen, erneuter Freigabe, Widerruf und Person ohne Treuhänderrolle; Browserprüfung bei 320 Pixeln und per
    Tastatur. Aufgabe 35.3 bleibt offen.
  - _Anforderungen: 8.3, 8.5_
  - _Abhängig von: 33.3_
