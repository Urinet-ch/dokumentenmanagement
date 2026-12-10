# ADR-022: Steuerunterlagen je Mandant und Steuerjahr

**Status:** Entscheid-Nachtrag 32.1 vom 04.12.2026 eingearbeitet. Der Merge gibt die Nachträge aus
32.1 frei. Gemäss Entscheid Fabian vom 04.12.2026 dürfen die Umsetzungsaufgaben der Wellen 33 bis
35 vor Abschluss von 32.2 gemergt werden; bis 32.2 abgeschlossen ist, erfolgt keine physische
Löschung (OD-8). 32.2 und 32.3 bleiben offen; 32.3 schliesst nach 32.2 ab und betrifft nur noch
die Regeln zu Aufbewahrung und Löschung.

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

## Entscheide Fabian (04.12.2026) – OD-1 bis OD-12

1. **OD-1 A:** Private Unterlagen erhalten einen eigenen Mandanten.
2. **OD-12 A:** Eigener Steuer-Funktionsschalter je Mandant, aktivierbar nur mit mindestens einer
   freigegebenen aktiven Kategorie.
3. **OD-2 A:** Keine Formular- oder Ziffernzuordnung.
4. **OD-3 A:** Vorgeschlagener Katalog als bearbeitbarer Startpunkt; besonders schützenswerte
   Kategorien bleiben bis zur Umsetzung des Schutzes nach OD-10 gesperrt.
5. **OD-10 A:** Schutz je Kategorie mit Mindest-Vertraulichkeit; keine privaten Kategorien im
   Firmenmandanten; Kategorie und Betrag nur mit Steuer- und Dokumentrechten.
6. **OD-4 A:** Manuelle Beträge, Teilbeträge und Korrekturen sind mit Pflichtbegründung zulässig.
7. **OD-6 A:** Nur Jahreszuordnung: Kalenderjahr privat, Geschäftsjahr Firma; keine
   unterjährigen MWST-Perioden.
8. **OD-5 A:** Treuhänderzugriff nur mit widerrufbarer Jahresfreigabe und nie mit Schreibrechten;
   `mitarbeiter` und `geschaeftsstelle` erhalten keine Steuerrechte. Im Privatmandanten benötigen
   auch Dokumentzugriff und Jahresexport eine Jahresfreigabe; Folgeänderungen an Spec 01/02 sind
   Aufgaben in Spec 11.
9. **OD-9 B:** KI-Nachlauf für ausdrücklich ausgewählte archivierte Dokumente einschliesslich
   Bestandsimport 2026, gestartet durch A30/A6; Verbrauch und Budget nach Spec 01; Ergebnisse
   bleiben Vorschläge.
10. **OD-7 A:** CSV/XLSX direkt streamen; PDF-Mappe asynchron mit 24 Stunden Downloadfrist,
    danach Download sperren und keine gesonderte Sicherung der Mappe. Benachrichtigung nur mit
    Link und Export-ID; Startgrenzen 200 Dokumente, 2'000 Seiten,
    100 MiB je Eingabedatei sowie je 500 MiB für Eingaben gesamt und Ausgabe.
11. **OD-8 A:** Gesamte fachliche Prüfung von Historie, CSV/XLSX, Mappe und Sicherungen vor
    Freigabe; Ergebnis in Spec 08 (32.2). Bis dahin keine physische Löschung.
12. **OD-11 A:** Steuerfragen, Antworten, Quellen und Werkzeugparameter weder im Gesprächsverlauf
    noch im Bewertungsexport noch als Wissensbasis-Vorschlag.

**Merge-Sperre (04.12.2026):** Die Umsetzungsaufgaben der Wellen 33 bis 35 dürfen vor Abschluss
von 32.2 gemergt werden. Bis zum Abschluss von 32.2 erfolgt keine physische Löschung (OD-8).
32.2 und 32.3 bleiben offen; 32.3 schliesst nach 32.2 ab und betrifft nur noch die Regeln zu
Aufbewahrung und Löschung.

## Leitlinien

- Ein Dokument kann mehrere Steuerpositionen enthalten. Übersicht und Summen beruhen auf
  bestätigten Markierungsbeträgen, nicht auf einem pauschal wiederholten Dokumentbetrag.
- Private Unterlagen erhalten einen eigenen Mandanten. Der vorgeschlagene private und betriebliche
  Kategorienkatalog ist ein bearbeitbarer Startpunkt je Mandant; besonders schützenswerte
  Kategorien bleiben bis zur Umsetzung des Kategorie-Schutzes gesperrt.
- Es gibt keine Formular- oder Ziffernzuordnung. Steuerjahre sind im Privatmandanten Kalenderjahre
  und im Firmenmandanten Geschäftsjahre; unterjährige MWST-Perioden werden nicht geführt.
- Manuelle Beträge, Teilbeträge und Korrekturen benötigen eine Pflichtbegründung.
- Der eigene Steuer-Funktionsschalter je Mandant ist nur mit mindestens einer freigegebenen aktiven
  Kategorie aktivierbar und unabhängig von `finanzVerfuegbar()`.
- KI-Vorschläge werden nie automatisch bestätigt. Dokumenttexte bleiben nicht vertrauenswürdige
  Daten; keine KI-Bestätigung, keine Nebenwirkungen und kein freies Text-zu-SQL.
- Markierungen und ihre Historie gehören in den Mandantenspeicher und bleiben append-only
  nachvollziehbar. Summen kommen aus festgelegten SQL-Abfragen, Beträge bleiben `BigDecimal`.
- Der Dokumentzugriff wird vor Liste, Summierung, Export, Quellenangabe und Download nach der
  bestehenden Rechtematrix und Vertraulichkeit geprüft. Zusätzlich gelten die Jahresfreigabe und
  Schutzregeln je Kategorie; private Kategorien sind im Firmenmandanten nicht zulässig.
- CSV/XLSX werden direkt gestreamt; die PDF-Mappe wird asynchron mit den beschlossenen
  Startgrenzen erzeugt und während 24 Stunden bereitgestellt, danach wird der Download gesperrt.
  Die Mappe wird nicht gesondert gesichert. Benachrichtigungen enthalten nur Link und Export-ID.
  Die fachliche Aufbewahrungs- und Löschbehandlung bleibt bis 32.2 offen.
- Der KI-Nachlauf läuft nur für ausdrücklich ausgewählte archivierte Dokumente, einschliesslich
  Bestandsimport 2026, nach A30/A6 und gemäss Verbrauchs- und Budgetregel von Spec 01.
- Steuerfragen, Antworten, Quellen und Werkzeugparameter werden weder im Chatverlauf noch im
  Bewertungsexport gespeichert und nicht als Wissensbasis-Vorschlag übernommen.
- Die Steuerfunktion ist keine Steuerberatung, berechnet keine Steuer und übermittelt keine
  Erklärung an eine Steuerverwaltung.

## Offen: OD-8 / Aufgabe 32.2

OD-8 ist mit einer Fachperson für Markierungshistorie, CSV/XLSX, PDF-Mappe und Sicherungskopien
gemeinsam zu prüfen. Das Ergebnis wird in Spec 08 nachgeführt. Bis dahin werden keine
Aufbewahrungsfristen oder physische Löschung für Steuerdaten festgelegt; 32.2 und 32.3 bleiben
offen.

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
- **`PERSONAL` als Ersatz für einen privaten Mandanten:** abgelehnt; diese Stufe beschränkt
  einzelne Leser, bietet aber keine getrennte Mandantendomäne.
- **Formular- oder Ziffernzuordnung:** abgelehnt; die Steuerkategorien bleiben
  formularunabhängig.

## Folgen

- Neue mandantenspezifische Konfiguration und ein Markierungs-/Historienmodell werden nötig.
- Spec 01, 02, 04, 05 und 08 benötigen bei Umsetzung die in Spec 11, `design.md`,
  «Folgeänderungen bei Freigabe» beschriebenen Ergänzungen.
- Proben, Akzeptanztests und CI bleiben synthetisch; echte Steuerdaten sind nicht im Repository.
- 32.2 (fachliche Prüfung der Aufbewahrung/Löschung) und 32.3 (Freigabe der Regeln zu
  Aufbewahrung und Löschung) bleiben offen und sperren den Merge der Umsetzung nicht.

## Verweise

- Spec 11: `.kiro/specs/11-steuerunterlagen/requirements.md`, `design.md`, `tasks.md`
- Spec 01: Erfassung, KI-Vorschläge, Rollen, Dokumentfelder und Audit
- Spec 02: Chat-Werkzeuge, Quellen und Jahresexport
- Spec 05: Mandantenkonfiguration und versionierte Snapshots
- Spec 08: Löschung nach revDSG, Entwurf ohne Freigabe
- ADR-006: KI nur für Vorschläge
- ADR-009: Rollen und Rechtematrix
