# ADR-022: Steuerunterlagen je Mandant und Steuerjahr

**Status:** Vorgeschlagen – der Merge von Spec 11 gibt das Zielbild frei; die Umsetzung bleibt
bis zum Abschluss der Entscheid-Nachträge in Welle 32 gesperrt. Offene Entscheide gemäss
`.kiro/specs/11-steuerunterlagen/design.md`.

**Datum:** 03.12.2026

## Kontext

Der Auftrag vom 03.12.2026 verlangt, Belege als Arbeitsgrundlage für die private Steuererklärung
und für Urinet (Gewinn-/Kapitalsteuer und MWST) zu markieren. Die Markierung soll bei der Erfassung
als KI-Vorschlag beginnen, von einem Menschen bestätigt werden und später änderbar sein. Daraus
sollen eine Übersicht und Tabellenexporte, eine PDF-Mappe mit Inhaltsverzeichnis und
Chat-Antworten mit Quellen entstehen. Der Treuhänder soll Steuerunterlagen eines Jahres nur lesen
können.

Das Archiv hat bereits Finanzfelder, freie Tags, Klassifikationen, KI-Vorschläge, Eingangskorb,
Mandantenkonfiguration, Chat-Werkzeuge, Jahresexport und die Rolle `treuhaender`. Diese Bausteine
tragen aber allein keine Mehrfachbeträge je Dokument, Steuerjahr, Status oder
Steuermarkierungshistorie. Die Bestandsaufnahme ist in Spec 11, `design.md`, dokumentiert.

## Entscheide Fabian (03.12.2026)

1. Der Anwendungsbereich umfasst private Steuererklärung und Firmensteuern (Gewinn-/Kapitalsteuer,
   MWST). Beide nutzen dasselbe Grundkonzept, jedoch getrennt je Mandant und Steuerjahr.
2. KI darf Steuerjahr und Kategorien vorschlagen. Ein Mensch bestätigt im Eingangskorb, bei
   archivierten Dokumenten ausserhalb des Eingangskorbs; bestätigte Markierungen bleiben
   nachträglich änderbar.
3. Ergebnisse umfassen Übersicht mit Datum, Partner, Betrag und Summen, CSV/XLSX, PDF-Mappe mit
   Inhaltsverzeichnis und Chat mit Quellenangabe.
4. `treuhaender` erhält nur lesenden Zugriff auf bestätigte Steuerunterlagen eines Jahres; die
   vorhandene Vertraulichkeit und Dokumentberechtigungen bleiben massgeblich.

## Vorgeschlagene Leitlinien

- Ein Dokument kann mehrere Steuerpositionen enthalten. Übersicht und Summen beruhen auf
  bestätigten Markierungsbeträgen, nicht auf einem pauschal wiederholten Dokumentbetrag.
- Kanton und konkrete Formularziffern (z. B. eTax) werden nicht angenommen. Eine optionale
  mandantenspezifische Formularabbildung ist ein Vorschlag; ob und wie sie angeboten wird,
  bleibt OD-2.
- Kategorienkatalog für private und betriebliche Bereiche ist ein Vorschlag und wird je Mandant
  durch die versionierte Konfiguration nach Spec 05 gepflegt.
- KI-Vorschläge werden nie automatisch bestätigt. Dokumenttexte bleiben nicht vertrauenswürdige
  Daten; keine KI-Bestätigung, keine Nebenwirkungen und kein freies Text-zu-SQL.
- Markierungen und ihre Historie gehören in den Mandantenspeicher und bleiben append-only
  nachvollziehbar. Summen kommen aus festgelegten SQL-Abfragen, Beträge bleiben `BigDecimal`.
- Der Dokumentzugriff wird vor Liste, Summierung, Export, Quellenangabe und Download nach der
  bestehenden Rechtematrix und Vertraulichkeit geprüft.
- Die Steuerfunktion ist keine Steuerberatung, berechnet keine Steuer und übermittelt keine
  Erklärung an eine Steuerverwaltung.

## Offen für Fabian

Die folgenden Punkte ändern Produktverhalten oder Berechtigungen und brauchen einen Entscheid vor
der Umsetzung:

1. **Privater Mandant:** eigener Mandant für private Unterlagen oder anderer Zuschnitt? Empfehlung:
   eigener natürlicher-Personen-Mandant mit eigenem Schema, Bucket und Rollen; `PERSONAL` allein
   trennt die Daten des Inhabers nicht von den übrigen Daten seines Firmenmandanten. KI-Freigabe
   durch Stichprobe (Spec 05, 8.4/9) und Aufbewahrungsregeln je Mandant (Spec 05, Req 4) beachten.
2. **Kanton/Formular:** Kanton, eTax-Produkt und konkrete Ziffern nicht voraussetzen. Festlegen,
   ob und wie ein Inhaber Kategorie-zu-Formular-Zuordnungen pflegt.
3. **Kategorien:** den vorgeschlagenen privaten und Firmenkatalog bestätigen oder ändern.
4. **Teilbeträge:** manuelle Teilbeträge und Korrekturen zulassen? Falls ja, welche Begründung und
   Aufteilung ist Pflicht?
5. **Treuhänderzugriff:** Jahresfreigabe oder automatisch lesbar? Im Privatmandanten auch
   bestehende Rechte für Dokumente und Jahresexport einbeziehen; Rechte übriger Rollen festlegen.
6. **Jahr/Perioden:** Kalenderjahr oder Geschäftsjahr, insbesondere für MWST Perioden kleiner als
   ein Jahr?
7. **Steuer-Artefakte:** CSV/XLSX/Mappe: Ablage oder Streaming, Ablauf, Löschung, Sicherung,
   Downloadfrist und Benachrichtigung; für die Mappe zusätzlich Grenzen und Überschreitung.
8. **Aufbewahrung/Löschung:** rechtliche Einordnung und Behandlung von Historie, allen
   Steuer-Artefakten und Sicherungskopien in Abstimmung mit Spec 08 festlegen.
9. **KI-Nachlauf:** ja/nein, Umfang des archivierten Bestands einschliesslich Import 2026,
   Verbrauch, Kosten und Budgetbezug zu Spec 01.
10. **Sensible Kategorien:** Mindest-Vertraulichkeit, private Kategorien im Firmenmandanten
    und Sichtbarkeit von Kategorie und Betrag für Dokumentleser.
11. **Chat-Ablagen:** Schutz, Zugriff, Fristen und Löschung für Verlauf, Bewertungsexport und
    Wissensbasis-Vorschlag; Folgeänderungen an Spec 02 und 04.
12. **Funktionsschalter:** Aktivierung der Steuerfunktion je Mandant und Verhältnis zu
    `finanzVerfuegbar()`; Aktivierung über einen nicht leeren Katalog als Vorschlag, bis zum
    Entscheid geschlossen.

## Betrachtete Alternativen

- **Nur freies Tag am Dokument:** abgelehnt als ausreichendes Datenmodell; ein Tag bildet weder
  Steuerjahr und Status noch mehrere unabhängige Beträge mit Historie ab.
- **Ein einzelner Betrag je Dokument:** abgelehnt; ein Dokument wie ein Bankauszug kann mehrere
  steuerliche Positionen belegen.
- **Alle Dokumente eines Jahres über den bestehenden Jahresexport bereitstellen:** nicht
  ausreichend; der Export ist nicht steuerkategoriespezifisch und ersetzt weder Übersicht noch
  bestätigte Positionen.
- **KI bestätigt oder summiert selbst:** abgelehnt; es widerspricht ADR-006 und der Regel, dass
  Summen aus SQL stammen.
- **`PERSONAL` als Ersatz für einen privaten Mandanten:** nicht entschieden und nicht empfohlen;
  diese Stufe beschränkt einzelne Leser, bietet aber keine getrennte Mandantendomäne.
- **Kanton/Formularziffern fest im Code:** abgelehnt; diese Werte sind nicht entschieden und
  mandantenspezifisch, falls später freigegeben.

## Folgen

- Neue mandantenspezifische Konfiguration und ein Markierungs-/Historienmodell werden nötig.
- Spec 01, 02, 04, 05 und 08 benötigen bei Umsetzung die in Spec 11, `design.md`,
  «Folgeänderungen bei Freigabe» beschriebenen Ergänzungen.
- Proben, Akzeptanztests und CI bleiben synthetisch; echte Steuerdaten sind nicht im Repository.
- Vor der Umsetzung müssen die offenen Entscheide und die rechtliche Aufbewahrungsbehandlung
  geklärt sein.

## Verweise

- Spec 11: `.kiro/specs/11-steuerunterlagen/requirements.md`, `design.md`, `tasks.md`
- Spec 01: Erfassung, KI-Vorschläge, Rollen, Dokumentfelder und Audit
- Spec 02: Chat-Werkzeuge, Quellen und Jahresexport
- Spec 05: Mandantenkonfiguration und versionierte Snapshots
- Spec 08: Löschung nach revDSG, Entwurf ohne Freigabe
- ADR-006: KI nur für Vorschläge
- ADR-009: Rollen und Rechtematrix
