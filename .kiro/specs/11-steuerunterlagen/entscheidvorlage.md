# Entscheidvorlage: Steuerunterlagen (OD-1 bis OD-12)

**Für Fabian:** Je Frage A oder B wählen oder eine Abweichung auf der Antwortzeile notieren.
Die Reihenfolge priorisiert die Grundlagen für Welle 33; danach folgen Bestand, Exporte und Chat.
Die Empfehlungen sind Vorschläge, keine Entscheide. Aufwand und Datenschutzfolgen sind qualitativ
geschätzt. Die Anforderungen beziehen sich auf Spec 11, sofern keine andere Spec genannt ist.

Die Vorlage ist weder Steuerberatung noch Rechtsauskunft. Die Entscheide OD-1 bis OD-7 und
OD-9 bis OD-12 sind in requirements.md, design.md und ADR-022 nachgeführt. OD-8 bleibt bis zur
fachlichen Prüfung in 32.2 offen. Gemäss Entscheid Fabian vom 04.12.2026 dürfen die
Umsetzungsaufgaben der Wellen 33 bis 35 vor Abschluss von 32.2 gemergt werden; bis dahin erfolgt
keine physische Löschung. 32.3 schliesst nach 32.2 ab und betrifft nur noch die Regeln zu
Aufbewahrung und Löschung.

## 1. OD-1 – Privater Mandant

**Frage:** Sollen private Unterlagen in einen eigenen Mandanten oder in den Firmenmandanten?

**Bezug beider Optionen:** Req 9.3; Aufgaben 32.1, 33.1 und 33.3; Spec 05, 8.4/9 und Req 4.

- **A – Eigener Mandant:** Eigenes Schema, Bucket, Konfiguration und Benutzerzuordnung; höherer
  Einrichtungsaufwand einschliesslich KI-Stichprobe und Aufbewahrungsregeln, dafür klare Trennung
  von privaten und Firmendaten.
- **B – Firmenmandant:** Private Unterlagen bleiben dort mit der bestehenden Vertraulichkeit;
  weniger Einrichtungsaufwand, aber keine eigene Datengrenze und weiterhin Zugriff nach der
  bestehenden Dokumentmatrix; die in ADR-022 festgehaltene Trennung privater und betrieblicher
  Unterlagen je Mandant müsste ausdrücklich geändert werden.

**Empfehlung:** A, weil `PERSONAL` die privaten Daten nicht vom übrigen Mandantenbestand trennt.

Entscheid Fabian (04.12.2026): A – Eigener Mandant für private Unterlagen.

## 2. OD-12 – Steuerfunktion einschalten

**Frage:** Wie soll die Steuerfunktion je Mandant aktiviert werden?

**Bezug beider Optionen:** Req 1.6 und 3.11; Aufgaben 32.1, 33.1 und 33.4; Spec 05.

- **A – Eigener Schalter und freigegebener Katalog:** Der Inhaber aktiviert die Funktion je
  Mandant ausdrücklich, nur mit mindestens einer freigegebenen aktiven Kategorie; mittlerer
  Konfigurationsaufwand, klare Freigabe und unabhängige Nutzung auch ohne Finanzarten gemäss OD-4.
- **B – Eigener Schalter ohne Katalog-Voraussetzung:** Der Inhaber aktiviert ausdrücklich;
  etwas weniger Validierung, aber eine aktivierte Funktion kann zunächst ohne nutzbare Kategorien
  erscheinen und muss bei leeren Katalogen sicher bleiben.

**Empfehlung:** A, weil die Funktion gezielt je Mandant freigegeben wird und ein leerer Katalog
keine einsatzbereite Steuerfunktion vorgibt.

**Abhängigkeit:** OD-3 bestimmt den Katalog, OD-4 den Umgang mit Dokumenten ohne Finanzbetrag;
keine der Optionen setzt `finanzVerfuegbar()` mit dem Steuerschalter gleich.

Entscheid Fabian (04.12.2026): A – Eigener Schalter je Mandant, nur mit mindestens einer freigegebenen aktiven Kategorie.

## 3. OD-2 – Kanton und Formular

**Frage:** Soll eine Kategorie einem Formular oder einer Ziffer zugeordnet werden können?

**Bezug beider Optionen:** Req 1.2, 1.4 und 12.3; Aufgaben 32.1 und 33.1; Spec 05.

- **A – Keine Formularabbildung:** Kategorien bleiben formular- und kantonsunabhängig; geringerer
  Pflegeaufwand und weniger gespeicherte Zuordnungen, aber die Übertragung bleibt manuell.
- **B – Optionale Abbildung je Mandant:** Der Inhaber pflegt und gibt Formularbezug und Ziffer
  ausdrücklich versioniert frei; höherer Pflege- und Prüfaufwand, zusätzliche Kontextdaten,
  aber eine gezieltere Orientierung ohne automatische Ableitung.

**Empfehlung:** A, weil die Arbeitsgrundlage ohne vorweggenommene Formularbindung einfacher und
unabhängig bleibt.

**Abhängigkeit:** OD-10 anschliessend auch für eine allfällige Formularzuordnung prüfen; OD-3
kann den Katalog danach passend festlegen.

Entscheid Fabian (04.12.2026): A – Keine Formular- oder Ziffernzuordnung.

## 4. OD-3 – Startkategorien

**Frage:** Soll der vorgeschlagene private und betriebliche Katalog als Startpunkt freigegeben werden?

**Bezug beider Optionen:** Req 1.1–1.5 und 8.6; Aufgaben 32.1, 33.1 und 33.4.

- **A – Vorschlag übernehmen:** Den vollständigen Katalog in
  [design.md, «Vorgeschlagener Kategorienkatalog»](design.md#vorgeschlagener-kategorienkatalog)
  je Mandant als Startpunkt freigeben; geringerer Entwurfsaufwand, aber mehr Kategorien mit
  möglicherweise sensiblen Aussagen und entsprechendem Prüfbedarf.
- **B – Katalog vor Freigabe einschränken oder ändern:** Gewünschte private und betriebliche
  Kategorien auf der Antwortzeile nennen; höherer Abstimmungsaufwand, dafür weniger unnötige
  Kategorien und Daten, bis weitere ausdrücklich ergänzt werden.

**Empfehlung:** A als bearbeitbaren Startpunkt, weil die vorhandene Liste beide Anwendungsfälle
abdeckt und je Mandant angepasst werden kann.

**Abhängigkeit:** OD-1, OD-2 und OD-10 bestimmen Zuordnung und Schutz; besonders schützenswerte
Kategorien bleiben bis zum Schutzentscheid gesperrt, auch wenn A gewählt wird.

Entscheid Fabian (04.12.2026): A – Vorgeschlagener Katalog als bearbeitbarer Startpunkt; besonders schützenswerte Kategorien bleiben bis zur Umsetzung von OD-10 gesperrt.

## 5. OD-10 – Schutz sensibler Kategorien

**Frage:** Wie sollen sensible Kategorien und ihre Beträge gegenüber Dokumentlesern geschützt werden?

**Bezug beider Optionen:** Req 1.2, 8.1 und 8.6; Aufgaben 32.1, 33.1 und 33.3; Spec 01/05.

- **A – Schutz je Kategorie:** Mindest-Vertraulichkeit je Kategorie festlegen und durchsetzen,
  private Kategorien im Firmenmandanten nicht zulassen sowie Kategorie, Betrag und allfällige
  Formularzuordnung nur bei Steuer- und ausreichenden Dokumentrechten anzeigen; höherer
  Konfigurations- und Prüfaufwand, geringere unbeabsichtigte Offenlegung.
- **B – Nur entsprechend geschützte Dokumente:** Sensible Kategorien ausschliesslich bei
  `PERSONAL`-Dokumenten freigeben, private Kategorien im Firmenmandanten nicht zulassen und
  Kategorie, Betrag und allfällige Formularzuordnung nur mit Steuer- und Dokumentrechten anzeigen;
  weniger Abstufungen, aber gröbere Beschränkung und weiterhin Schutzprüfung nötig.

**Empfehlung:** A, weil der Schutz passend zur Kategorie festgelegt und unabhängig vom blossen
Dokumentleserecht durchgesetzt werden kann.

**Abhängigkeit:** Nach OD-2 und zusammen mit OD-1, OD-3 und OD-5 festlegen; bis dahin keine
besonders schützenswerte Kategorie freigeben und nie Dokumentrechte erweitern.

Entscheid Fabian (04.12.2026): A – Schutz je Kategorie: Mindest-Vertraulichkeit, keine privaten Kategorien im Firmenmandanten, Kategorie und Betrag nur mit Steuer- und Dokumentrechten.

## 6. OD-4 – Manuelle Beträge und Teilbeträge

**Frage:** Dürfen Beträge manuell erfasst oder gegenüber dem Dokumentbetrag angepasst werden?

**Bezug beider Optionen:** Req 3.3–3.4 und 3.11; Aufgaben 32.1, 33.2 und 33.4.

- **A – Zulassen mit Begründung:** Manuelle Beträge und Abweichungen als Teilbetrag oder Korrektur
  mit Pflichtbegründung und eigener Markierung je eigenständigem Wert erfassen; höherer
  Prüfaufwand und zusätzliche gespeicherte Angaben, aber auch Dokumente ohne Finanzbetrag und
  mehrere Werte sind nutzbar.
- **B – Nur Dokumentfinanzbetrag übernehmen:** Weniger Eingabe- und Prüfaufwand und weniger
  Zusatzangaben, aber keine Steuerbeträge für Dokumentarten ohne Finanzbetrag und keine freien
  Teilbeträge oder Korrekturen; Req 3.3 zur Erfassung mehrerer eigenständiger Werte müsste
  ausdrücklich angepasst werden.

**Empfehlung:** A, weil unabhängige Werte und Dokumente ohne Finanzbetrag sonst nicht sinnvoll
markiert werden können.

**Abhängigkeit:** OD-12 berücksichtigt die Nutzung ohne Finanzarten; die vorhandene Historie und
Bestätigungspflicht gelten bei beiden Optionen.

Entscheid Fabian (04.12.2026): A – Manuelle Beträge, Teilbeträge und Korrekturen mit Pflichtbegründung.

## 7. OD-6 – Steuerjahr und Perioden

**Frage:** Sollen betriebliche Markierungen nur einem Jahr oder zusätzlich kürzeren MWST-Perioden zugeordnet werden?

**Bezug beider Optionen:** Req 3.10; Aufgaben 32.1, 33.2 und 33.4 sowie 34.1.

- **A – Jahreszuordnung:** Privat Kalenderjahr, Firma konfiguriertes Geschäftsjahr; keine
  unterjährigen MWST-Perioden; geringerer Modell- und Prüfaufwand sowie weniger Periodenangaben,
  aber keine Auswertung nach kürzeren MWST-Perioden.
- **B – Zusätzlich MWST-Perioden:** Wie A, ergänzt um je Mandant konfigurierte unterjährige
  MWST-Perioden; höherer Aufwand für Abgrenzung, Oberfläche und Tests sowie zusätzliche
  Periodenangaben, dafür feinere Auswertungen.

**Empfehlung:** A für den Einstieg, weil die Jahresarbeitsgrundlage ohne zusätzliche
Periodenlogik nutzbar bleibt.

**Abhängigkeit:** Die gewählte Periodenregel muss vor Datenmodell und KI-Vorschlag in 33.2/33.4
freigegeben sein; sie trifft keine Aussage über rechtliche Fristen.

Entscheid Fabian (04.12.2026): A – Nur Jahreszuordnung: privat Kalenderjahr, Firma Geschäftsjahr; keine MWST-Perioden.

## 8. OD-5 – Treuhänder und übrige Rollen

**Frage:** Welche Steuerrechte und welche Zugänge zu privaten Dokumenten und Jahresexporten sollen gelten?

**Bezug beider Optionen:** Req 8.3 und 8.5; Aufgaben 32.1, 33.3 und 35.1; Spec 01/02.

- **A – Jahresfreigabe:** `inhaber` erhält A30–A37; `treuhaender` erhält A32–A35 nur für ein
  freigegebenes Jahr und mit allen nötigen Dokument- und Chatrechten, nie Schreibrechte;
  `mitarbeiter` und `geschaeftsstelle` erhalten keine Steuerrechte. Im Privatmandanten sollen
  Dokumentzugriff und Jahresexport ebenfalls nur nach gesondert geregelter Jahresfreigabe
  zugänglich sein. Höherer Aufwand für Freigabe, Widerruf und Folgeänderungen, dafür engere
  Sichtbarkeit.
- **B – Automatisches Lesen:** Gleiche Steuerrechte für `inhaber`, `mitarbeiter` und
  `geschaeftsstelle` wie bei A; `treuhaender` erhält A32–A35 ohne Jahresfreigabe, soweit
  bestehende Dokument- und Chatrechte reichen. Im Privatmandanten bleiben Dokumentzugriff und
  Jahresexport nach der bestehenden Matrix; weniger Freigabeaufwand, aber breiterer Zugriff.

**Empfehlung:** A, weil der Inhaber den privaten Zugriff je Jahr steuern und widerrufen kann.

**Abhängigkeit:** OD-1 und OD-10 zuerst berücksichtigen; eine Steuerfreigabe allein beschränkt
den bestehenden Dokumentzugriff und Jahresexport **nicht**, dafür braucht A ausdrückliche
Folgeänderungen an Spec 01/02. Bis zum Entscheid bleiben bestehende Dokumentrechte unverändert.

Entscheid Fabian (04.12.2026): A – Treuhänder nur mit widerrufbarer Jahresfreigabe, nie Schreibrechte; Mitarbeiter und Geschäftsstelle ohne Steuerrechte; Dokumentzugriff und Jahresexport im Privatmandanten ebenfalls nur mit Jahresfreigabe.

## 9. OD-9 – KI-Nachlauf für den Bestand

**Frage:** Soll die KI archivierte Bestandsdokumente nachträglich für Steuermarkierungen vorschlagen?

**Bezug beider Optionen:** Req 2.6, 3.8–3.9 und 10.1; Aufgaben 32.1, 33.2 und 33.4; Spec 01/09.

- **A – Kein Nachlauf:** Auch der importierte Bestand 2026 wird manuell markiert; geringer
  technischer und KI-Kostenaufwand, keine zusätzliche KI-Verarbeitung, aber mehr Handarbeit.
- **B – Ausgewählter Bestand:** A30 und A6 wählen archivierte Dokumente einschliesslich
  Bestandsimport 2026 ausdrücklich aus und starten den Nachlauf; Verbrauch und Budget gelten nach
  Spec 01, Ergebnisse bleiben Vorschläge. Höherer Entwicklungs- und KI-Aufwand sowie erneute
  Verarbeitung der ausgewählten Inhalte, dafür weniger Handarbeit.

**Empfehlung:** A zum Einstieg, weil der Bestand ohne zusätzliche KI-Verarbeitung bearbeitet
werden kann.

**Abhängigkeit:** OD-3, OD-4 und OD-6 bestimmen gültige Vorschläge; ohne Freigabe kein Nachlauf.

Entscheid Fabian (04.12.2026): B – KI-Nachlauf für ausdrücklich ausgewählte archivierte Dokumente einschliesslich Bestandsimport 2026, gestartet durch A30/A6; Verbrauch und Budget nach Spec 01, Ergebnisse bleiben Vorschläge.

## 10. OD-7 – Steuer-Artefakte und Grenzen

**Frage:** Wie sollen Tabellen und PDF-Mappen bereitgestellt und begrenzt werden?

**Bezug beider Optionen:** Req 5.5 und 6.1–6.5; Aufgaben 32.1, 34.2 und 34.3; Spec 02, 7.2/7.6.

- **A – Tabellen streamen, Mappe befristet bereitstellen:** CSV/XLSX direkt ausliefern, die
  asynchrone Mappe geschützt und mandantengebunden als Download bereitstellen; Vorschlag:
  24 Stunden Downloadfrist, Benachrichtigung nur mit Link und Export-ID, keine gesonderte
  Sicherung der Ableitung; danach Download sperren und Löschung gemäss OD-8 behandeln.
  Für die Mappe als zu bestätigende Startgrenzen: 200 Dokumente,
  2'000 Seiten, 100 MiB je Eingabedatei sowie je 500 MiB für gesamte Eingaben und Ausgabe;
  bei Überschreitung kontrolliert abbrechen. Mittlerer Aufwand und begrenzte zusätzliche
  Speicherung, aber möglicherweise erneute Erstellung nach Ablauf.
- **B – Alle Artefakte befristet bereitstellen:** CSV/XLSX und Mappe geschützt und
  mandantengebunden speichern, mit denselben vorgeschlagenen Fristen, Benachrichtigung und
  Mappengrenzen wie A; höherer Speicher- und Berechtigungsaufwand sowie mehr gespeicherte
  Steuerdaten, dafür wiederholbarer Download aller Formate.

**Empfehlung:** A, weil Tabellen keine zusätzliche Ablage benötigen und die Mappe trotzdem
asynchron bereitgestellt werden kann.

**Abhängigkeit:** OD-8 muss Ablauf, Löschbehandlung und Sicherung rechtlich und fachlich
abstimmen; die Zahlen sind Vorschläge, keine gemessenen Kapazitäten. Abweichende Grenzen oder
Fristen bitte auf der Antwortzeile festhalten.

Entscheid Fabian (04.12.2026): A – CSV/XLSX direkt streamen; PDF-Mappe asynchron mit 24 Stunden Downloadfrist, Benachrichtigung nur mit Link und Export-ID; Startgrenzen: 200 Dokumente, 2'000 Seiten, 100 MiB je Eingabedatei sowie je 500 MiB für Eingaben gesamt und Ausgabe.

## 11. OD-8 – Aufbewahrung und Löschung

**Frage:** Wie soll die Behandlung von Markierungshistorie, Steuer-Artefakten und Sicherungen fachlich geklärt werden?

**Bezug beider Optionen:** Req 5.5 und 11.1–11.3; Aufgaben 32.2 und 32.3 sowie 34.2/34.3;
Spec 08 ist noch nicht freigegeben.

- **A – Gesamte Prüfung vor Freigabe:** Fachperson prüft Historie, CSV/XLSX, Mappe und
  Sicherungskopien gemeinsam; Ergebnisse und nötige Regeln in Spec 08 nachführen und mit 32.3
  freigeben. Höherer Abstimmungsaufwand vor Umsetzung, dafür konsistenter Umgang mit allen
  Kopien und Fristen.
- **B – Gestufte Prüfung:** Fachperson prüft zuerst Historie und Artefakte, anschliessend
  Sicherungskopien; mehr einzelne Abstimmungen, frühere Teilresultate, aber Gefahr einer
  längeren Unklarheit über verbleibende Kopien. Auch hier bleibt 32.3 bis zum vollständigen
  Entscheid-Nachtrag offen.

**Empfehlung:** A, weil die Behandlung aller Datenorte zusammen geprüft werden muss und keine
Frist oder Löschfreigabe erfunden werden soll.

**Abhängigkeit:** Mit OD-7 und OD-11 abstimmen; bestehende Sperren und Append-only-Regeln gelten
weiter, und vor Freigabe von Spec 08 werden Steuermarkierungen nicht aufgrund einer Frist oder
eines Löschbegehrens physisch gelöscht.

Entscheid Fabian (04.12.2026): A – Gesamte fachliche Prüfung von Historie, CSV/XLSX, Mappe und Sicherungen vor Freigabe; Ergebnis in Spec 08 (32.2); bis dahin keine physische Löschung.

## 12. OD-11 – Steuerfragen im Chat

**Frage:** Wie sollen Steuerfragen, Antworten, Quellen und Werkzeugparameter in Chat-Ablagen behandelt werden?

**Bezug beider Optionen:** Req 7.5; Aufgaben 32.1, 34.4 und 35.1; Spec 02, 5.4/6.1/Req 15
und Spec 04.

- **A – Steuerinhalte aus Folgewegen ausschliessen:** Steuerfragen, Antworten, Quellen und
  Werkzeugparameter nicht im Gesprächsverlauf oder Bewertungsexport speichern und keinen
  Wissensbasis-Vorschlag daraus zulassen; höherer Anpassungsaufwand an Spec 02/04, geringere
  Weiterverbreitung, aber kein späteres Nachschlagen dieser Gespräche.
- **B – Geschützte Ablage:** Im Gesprächsverlauf nur für den fragenden Benutzer sichtbar
  speichern, mit der bestehenden 12-Monats-Frist als Vorschlag; Bewertungsexport und
  Wissensbasis-Vorschlag für Gespräche mit Steuerwerkzeug ausschliessen. Höherer Aufwand für
  Zugriff und Löschbehandlung nach OD-8 und länger vorhandene Steuerinhalte, dafür wieder auffindbare
  eigene Gespräche; Treuhändergespräche sind nicht für den Inhaber exportierbar.

**Empfehlung:** A, weil Steuerinhalte so nicht über Verlauf, Bewertung oder Wissensbasis
zusätzlich verbreitet werden.

**Abhängigkeit:** OD-5 und OD-10 für Sichtbarkeit, OD-8 für Löschung und Sicherungen
berücksichtigen; Folgeänderungen an Spec 02/04 und deren Freigabe sind nötig, bevor
Steuerinhalte gespeichert oder exportiert werden.

Entscheid Fabian (04.12.2026): A – Steuerfragen, Antworten, Quellen und Werkzeugparameter weder im Gesprächsverlauf noch im Bewertungsexport noch als Wissensbasis-Vorschlag.
