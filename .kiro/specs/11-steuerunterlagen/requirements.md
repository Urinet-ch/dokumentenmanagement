# Requirements Document — 11 Steuerunterlagen

## Einleitung

Diese Spec beschreibt, wie bestätigte Belege im Archiv je Mandant und Steuerjahr für die private
Steuererklärung natürlicher Personen sowie für Gewinn-/Kapitalsteuer und MWST einer Firma
gekennzeichnet und als Arbeitsgrundlage ausgewertet werden. Ein Beleg kann mehrere Steuermarkierungen
tragen, zum Beispiel einen Bankauszug mit Saldo und Zinsertrag.

Grundlage sind Fabians Auftrag vom 03.12.2026 und seine Entscheide vom 04.12.2026. Die Entscheide
OD-1 bis OD-7 und OD-9 bis OD-12 sind in 32.1 getroffen; OD-8 bleibt bis zur fachlichen Prüfung
in 32.2 offen. Der Merge gibt die Nachträge aus 32.1 frei. Gemäss Entscheid Fabian vom 04.12.2026
dürfen die Umsetzungsaufgaben der Wellen 33 bis 35 vor Abschluss von 32.2 gemergt werden; bis
32.2 abgeschlossen ist, erfolgt keine physische Löschung (OD-8). 32.2 und 32.3 bleiben offen;
32.3 schliesst nach 32.2 ab und betrifft nur noch die Regeln zu Aufbewahrung und Löschung. Die
Bestandsaufnahme und die Folgeänderungen an bestehenden Specs stehen in `design.md`.

Das Archiv liefert eine geordnete Arbeitsgrundlage mit Belegen und nachvollziehbaren Summen. Es
erteilt keine Steuerberatung, berechnet keine Steuer und übermittelt nichts an eine Steuerverwaltung.
Das Archiv markiert nie eine Rechnung als bezahlt.

Die Kriterien folgen EARS auf Deutsch. Jedes Kriterium nennt seinen Nachweis. Vorgesehene
Cucumber-Szenarien liegen unter `backend/src/test/resources/features/steuerunterlagen/`, tragen
`@spec-11` und die Kriterien-Tags `@req-x.y`; Domain-Logik wird zusätzlich mit JUnit geprüft.
Ausnahmen verwenden «Nachweis: manuell [Fabian]», «Nachweis: Dokument» oder «Nachweis: JUnit» wie
in Spec 01. `[offen: …]` kennzeichnet eine ausstehende Klärung, etwa die fachliche Prüfung der
Aufbewahrung und Löschung in 32.2 oder die Festlegung in 33.2. Die Kriterien erweitern bestehende
Specs; die Folgeänderungen werden in einem späteren Umsetzungs-PR mit den zugehörigen Aufgaben
nachgeführt, nicht stillschweigend mit diesem Spec-Entwurf.

## Glossar

- **Steuerjahr** – das Jahr, dem eine Steuermarkierung zugeordnet ist: Kalenderjahr im
  Privatmandanten, Geschäftsjahr im Firmenmandanten; unterjährige MWST-Perioden werden nicht geführt.
- **Steuermarkierung** – Verknüpfung eines Dokuments mit Steuerjahr, konfigurierbarer Kategorie,
  Bearbeitungsstatus und dem für diese Kategorie angesetzten Betrag.
- **Steuerkategorie** – je Mandant konfigurierbare Einordnung, etwa «Krankheitskosten» oder
  «MWST-Vorsteuer».
- **Übernommener Betrag** – Betrag, der in der Steuerübersicht zählt. Er kann dem Finanzbetrag des
  Dokuments entsprechen oder nach einer Bestätigung manuell als Teilbetrag erfasst werden.
- **Jahresfreigabe** – widerrufbare Freigabe des Inhabers, die dem Treuhänder den Zugriff auf
  bestätigte Markierungen eines bestimmten Steuerjahres erlaubt.

---

### Requirement 1: Mandantenkonfiguration der Steuerkategorien

**User Story:** Als Inhaber möchte ich Kategorien je Mandant pflegen, damit private und betriebliche
Steuerunterlagen in ihrer jeweiligen Ordnung ausgewertet werden können.

#### Acceptance Criteria

1. Das Archiv SOLL die Steuerkategorien je Mandant in dessen versionierter Konfiguration nach der
   Mechanik von Spec 05 führen; Kategorien eines Mandanten SOLLEN nicht in einem anderen Mandanten
   wirksam sein. Nachweis: JUnit (Konfigurationsisolation) und Cucumber (`@req-1.1`, zwei Mandanten).
2. Eine Steuerkategorie SOLL mindestens einen stabilen Code, Namen, Beschreibung, Geltungsbereich
   (privat oder Firma), Aktiv-Status und eine Reihenfolge tragen. Eine Formular- oder
   Ziffernzuordnung SOLL nicht angeboten werden. Für jede Kategorie SOLL eine Mindest-Vertraulichkeit
   festgelegt und durchgesetzt werden; private Kategorien SOLLEN im Firmenmandanten nicht zulässig
   sein. Kategorie und Betrag SOLLEN nur mit Steuerrecht und den erforderlichen Dokumentrechten
   sichtbar sein. Nachweis: JUnit (Schema- und Konfigurationsprüfung) und Dokument.
3. WENN eine Kategorie deaktiviert oder aus der aktuellen Konfiguration entfernt wird, DANN SOLL das
   Archiv bestehende Markierungen und ihre historischen Kategoriebezeichnungen weiterhin
   nachvollziehbar darstellen und SOLL eine Kategorie mit bestehenden Markierungen nicht
   stillschweigend löschen. Nachweis: Cucumber (`@req-1.3`) und JUnit (Konfigurationsversion).
4. Das Archiv SOLL Kategorienamen oder Codes nicht aus einem Kanton, eTax-Produkt oder Formular
   ableiten und SOLL keine Formular- oder Ziffernzuordnung anbieten. Nachweis: Dokument.
5. Das Archiv SOLL den vorgeschlagenen privaten und betrieblichen Katalog als bearbeitbaren
   mandantenspezifischen Startpunkt verwenden. Besonders schützenswerte Kategorien SOLLEN bis zur
   Umsetzung des Schutzes je Kategorie gesperrt bleiben. Nachweis: Dokument.
6. WENN eine Steuerfunktion für einen Mandanten verfügbar gemacht wird, DANN SOLL das Archiv
   dies anhand eines eigenen mandantenspezifischen Funktionsschalters prüfen; der Schalter SOLL nur
   aktiviert werden können, wenn mindestens eine freigegebene aktive Kategorie vorhanden ist.
   Der Schalter SOLL unabhängig von `finanzVerfuegbar()` sein. Nachweis: JUnit (Mandanten und
   deaktivierte Funktion) und Dokument.

### Requirement 2: KI-Vorschlag bei der Erfassung

**User Story:** Als Erfasser möchte ich einen Vorschlag für Steuerjahr und Kategorie erhalten, damit
ich Belege im Eingangskorb effizient einordnen kann.

#### Acceptance Criteria

1. WENN die KI einen Beleg verarbeitet, DANN SOLL sie, soweit die vorhandenen Angaben dafür
   ausreichen, Steuerjahr und eine oder mehrere aktive Steuerkategorien des aktuellen Mandanten
   vorschlagen können. Der Vorschlag SOLL zusammen mit den übrigen Erfassungsvorschlägen im
   Eingangskorb erscheinen. Nachweis: Cucumber (`@req-2.1`, synthetische Belege).
2. Ein KI-Vorschlag SOLL je Steuerjahr, Kategorie und Betrag eine Sicherheit von 0 bis 1 enthalten;
   nicht vorgeschlagene oder ungültige Werte SOLLEN als fehlend behandelt und im Eingangskorb als
   prüfbedürftig kenntlich gemacht werden. Nachweis: JUnit (Antwortschema und ungültige Werte) und
   Cucumber (`@req-2.2`).
3. WENN ein Steuerjahr oder eine Kategorie die geltende Sicherheitsschwelle unterschreitet oder
   nicht eindeutig ist, DANN SOLL das Archiv den Wert zur Prüfung markieren und SOLL keinen
   bestätigten Steuereintrag erzeugen. Es SOLL dafür die bestehende Schwelle
   `archiv.ki.schwelle` aus Spec 01 gelten; eine eigene Steuer-Schwelle wird nicht eingeführt.
   Nachweis: JUnit (Schwellenrandfälle).
4. Das Archiv SOLL einen KI-Vorschlag nie automatisch bestätigen oder in eine Steuerübersicht,
   einen Export oder ein Chat-Ergebnis als bestätigte Markierung aufnehmen. Nachweis: Cucumber
   (`@req-2.4`).
5. Dokumenttexte SOLLEN für den KI-Aufruf als nicht vertrauenswürdige Daten behandelt werden.
   Anweisungen in einem Beleg SOLLEN weder die Systemregeln, den Mandantenkontext, die erlaubten
   Kategorien noch die verfügbaren Werkzeuge ändern können. Nachweis: JUnit und Cucumber
   (`@req-2.5`, synthetischer Prompt-Injection-Beleg).
6. WENN ein Benutzer mit A30 und A6 ausdrücklich archivierte Bestandsdokumente einschliesslich
   Dokumente aus dem Bestandsimport 2026 für einen KI-Nachlauf auswählt und startet, DANN SOLL das
   Archiv den Nachlauf nur für diese Auswahl ausführen und den Verbrauch nach Spec 01 behandeln.
   Für den Nachlauf gilt ein Monatsbudget von CHF 10 (Entscheid Fabian 06.12.2026), umgesetzt
   als Grenze von 13'000'000 Tokens bei CHF 0.75 je Million Ausgabe-Tokens exkl. MWST.
   Die Grenze wird vor jedem Dokument und Modellaufruf geprüft; ein bereits gestarteter Aufruf kann
   sie überschreiten.
   Ergebnisse SOLLEN ausschliesslich Vorschläge bleiben und nach 3.8, 3.9 und 10.1
   geprüft und protokolliert werden. Nachweis: Dokument und Cucumber (`@req-2.6`,
   synthetischer Bestand, Kosten- und Berechtigungsgrenzen).

### Requirement 3: Bestätigen, ablehnen und ändern

**User Story:** Als berechtigte Person möchte ich Steuermarkierungen prüfen und korrigieren können,
damit nur von Menschen bestätigte Zuordnungen in Auswertungen einfliessen.

#### Acceptance Criteria

1. Eine Steuermarkierung SOLL genau ein Dokument referenzieren und mindestens Steuerjahr, Kategorie,
   Status (`VORGESCHLAGEN`, `BESTAETIGT` oder `ABGELEHNT`) sowie den angesetzten Betrag mit Währung
   führen. Ein Dokument SOLL mehrere Markierungen für dasselbe oder verschiedene Steuerjahre
   tragen können. Nachweis: JUnit (Domain-Invarianten und Datenmodell).
2. WENN ein Benutzer mit dem Steuerrecht A31 und dem bestehenden Dokumentrecht A7 eine Markierung
   prüft, DANN SOLL er sie bestätigen oder ablehnen sowie Steuerjahr, Kategorie und angesetzten Betrag kontrollieren
   können. Nur `BESTAETIGT` SOLL in Steuerübersicht, Export, Mappe und Steuerwerkzeugen zählen.
   Nachweis: Cucumber (`@req-3.2`).
3. WENN ein Beleg mehrere eigenständige steuerliche Werte enthält, DANN SOLL das Archiv mehrere
   Markierungen mit je eigenem Betrag zulassen; ein Bankauszug kann beispielsweise eine Markierung
   für den Saldo und eine für den Zinsertrag tragen. Das Archiv SOLL den Gesamtbetrag des Dokuments
   nicht automatisch für jede Markierung übernehmen. Nachweis: Cucumber (`@req-3.3`) und JUnit
   (Summenbildung).
4. Der angesetzte Betrag SOLL als `NUMERIC(12,2)` beziehungsweise `BigDecimal` mit Währung
   gespeichert werden. Eine Markierung SOLL festhalten, ob der Betrag aus dem Dokument übernommen
   oder manuell erfasst wurde. Manuelle Beträge, Teilbeträge und Korrekturen SOLLEN mit einer
   Pflichtbegründung erfasst und nachvollziehbar sein. Nachweis: JUnit (Betragspräzision) und
   Dokument.
5. WENN eine bestätigte Markierung geändert oder abgelehnt wird, DANN SOLL das Archiv den
   vorherigen und neuen Status sowie die geänderten Werte mit Benutzer und UTC-Zeit historisieren;
   es SOLL keinen bisherigen Stand überschreiben oder aus der Historie entfernen. Nachweis: JUnit
   (Append-only) und Cucumber (`@req-3.5`).
6. WENN eine Änderung eine Markierung betrifft, DANN SOLL sie dieselbe Optimistic-Locking-Regel
   wie andere änderbare Ressourcen anwenden (`If-Match`/`ETag`); bei fehlendem oder veraltetem
   Stand SOLL das Archiv nach den bestehenden Regeln antworten und nichts ändern. Nachweis:
   Cucumber (`@req-3.6`).
7. WENN eine berechtigte Person mehrere Markierungen auswählt und gemeinsame Felder wie Steuerjahr
   oder Kategorie ändert, DANN SOLL die Oberfläche die Mehrfachänderung anbieten und das Archiv
   SOLL jede betroffene Markierung separat historisieren. Scheitert eine Änderung an ungültigen
   Werten oder einem Versionskonflikt, SOLL keine der ausgewählten Markierungen geändert werden.
   Nachweis: Cucumber (`@req-3.7`) und JUnit (atomare Mehrfachänderung).
8. WENN ein Benutzer mit Steuerrecht A30 und Dokumentrecht A6 ein bereits `ARCHIVIERT`es
   Dokument markieren oder eine bestehende Markierung ändern will, DANN SOLL das Archiv das
   manuelle Anlegen und Ändern ermöglichen, ohne die archivierte Datei zu verändern; jede
   Erstellung und Änderung SOLL mit Werten, Benutzer und UTC-Zeit append-only historisiert und
   nach 10.1 protokolliert werden. Manuell angelegte Markierungen beginnen als `VORGESCHLAGEN`;
   Änderungen erzeugen einen neuen Vorschlag, auch wenn der bisherige Stand bestätigt oder abgelehnt war.
   Nachweis: Cucumber (`@req-3.8`, archivierter Bestand und
   unberechtigte Rolle) und JUnit (Historie und Audit).
9. WENN eine Markierung bestätigt wird, DANN SOLL die Dokumentbestätigung spätestens in
   derselben Transaktion erfolgen oder bereits erfolgt sein; Übersicht, Tabellenexport, Mappe
   und Chat SOLLEN nur `BESTAETIGT`e Markierungen zu Dokumenten im Status `ARCHIVIERT`
   berücksichtigen. Nachweis: Cucumber (`@req-3.9`, Eingangskorb, Archivierung, Fehler und
   archiviertes Dokument) und JUnit (gemeinsame Statusmenge).
10. Das Archiv SOLL Markierungen im Privatmandanten einem Kalenderjahr und im Firmenmandanten
    einem Geschäftsjahr zuordnen und diese Jahreszuordnung prüfen. Unterjährige MWST-Perioden
    SOLLEN nicht geführt werden. Nachweis: Dokument und JUnit (Jahresabgrenzung).
11. WENN eine Dokumentart nicht zur Gruppe `finanz` gehört, DANN SOLL das Archiv keinen
    Dokumentfinanzbetrag voraussetzen oder erfinden; die Erfassung eines Steuerbetrags SOLL
    nur gemäss der Regel zu manuellen Beträgen in 3.4 erfolgen. Nachweis: Dokument und Cucumber
    (`@req-3.11`, Dokumentarten mit und ohne `finanz`).

### Requirement 4: Steuerübersicht

**User Story:** Als Inhaber möchte ich bestätigte Belege nach Steuerjahr und Kategorie überblicken,
damit ich die benötigten Angaben ohne manuelles Zusammensuchen vorbereiten kann.

#### Acceptance Criteria

1. Das Archiv SOLL eine Übersicht je Mandant, Steuerjahr und Kategorie anbieten, die für jede
   bestätigte Markierung mindestens Belegdatum, Partner, angesetzten Betrag, Währung und Link zum
   Quelldokument ausweist. Nachweis: Cucumber (`@req-4.1`).
2. Die Übersicht SOLL Summen je Kategorie und für das gewählte Steuerjahr serverseitig aus den
   bestätigten Markierungsbeträgen berechnen; sie SOLL weder Dokumentbeträge ungeprüft wiederholen
   noch das Sprachmodell rechnen lassen. Nachweis: JUnit (Summen, Teilbeträge, Mehrfachmarkierungen)
   und Cucumber (`@req-4.2`).
3. SOLANGE eine Markierung nicht bestätigt ist oder abgelehnt wurde, SOLL sie in keiner Summe
   erscheinen. Steuerübersicht und Summen SOLLEN nur Rollen mit A32 und uneingeschränktem A3/A4
   für den gesamten ausgewerteten Bereich angeboten werden, statt unvollständige Summen als
   vollständig auszugeben; unsichtbare Dokumente SOLLEN nicht erkennbar sein. Nachweis: Cucumber
   (`@req-4.3`, Status- und Sichtbarkeitsfälle).
4. Eine Markierung SOLL die im Dokument erfassten Felder Datum und Partner verwenden und SOLL
   Änderungen dieser Felder am Dokument konsistent anzeigen, ohne die historische
   Steuermarkierungs-Historie zu verlieren. Nachweis: Cucumber (`@req-4.4`).

### Requirement 5: Tabellenexport

**User Story:** Als Inhaber möchte ich eine Steuerübersicht als Tabelle exportieren, damit ich ihre
Werte in einem Tabellenprogramm weiterverwenden kann.

#### Acceptance Criteria

1. WENN ein berechtigter Benutzer eine Übersicht exportiert, DANN SOLL das Archiv dieselben
   sichtbaren bestätigten Markierungen wie die Bildschirmübersicht als CSV oder XLSX ausgeben,
   gruppiert nach Steuerjahr und Kategorie und mit Datum, Partner, angesetztem Betrag, Währung,
   Status und Dokumentreferenz. Nachweis: Cucumber (`@req-5.1`) und JUnit (Exportinhalte).
2. Summen im Tabellenexport SOLLEN aus derselben serverseitigen Abfrage wie in Requirement 4
   stammen; die exportierten Zeilen SOLLEN eine Summe nachvollziehbar machen. Nachweis: JUnit
   (Übereinstimmung Übersicht/Export).
3. Der CSV- und XLSX-Export SOLL Dokument- und Partnertexte als Daten behandeln und vor
   Tabellenformel-Ausführung schützen. Nachweis: JUnit (Formelpräfixe und Sonderzeichen).
4. Ein Export SOLL Benutzer, Zeitpunkt, Mandant, Steuerjahr und Ergebnis im Zugriffsprotokoll
   festhalten, ohne Belegtexte oder Beträge in Anwendungslogs zu schreiben. Nachweis: Cucumber
   (`@req-5.4`) und JUnit (Protokollierung).
5. Das Archiv SOLL CSV- und XLSX-Exporte direkt streamen. Eine PDF-Mappe SOLL asynchron erzeugt
   und während 24 Stunden zum Download bereitgestellt werden; danach SOLL das Archiv den Download
   sperren. Die Mappe SOLL nicht gesondert gesichert werden. Eine Benachrichtigung SOLL nur Link
   und Export-ID, keine Inhalte enthalten. Löschung und Aufbewahrung SOLLEN bis zur fachlichen
   Prüfung in 32.2 gemäss Spec 08 offenbleiben; bis dahin SOLL keine physische Löschung erfolgen.
   Nachweis: Dokument und Cucumber (`@req-5.5`, Ablauf, Berechtigung und Benachrichtigung).

### Requirement 6: PDF-Steuermappe

**User Story:** Als Inhaber möchte ich für ein Steuerjahr eine PDF-Mappe erzeugen, damit die
zugehörigen Belege geordnet vorliegen.

#### Acceptance Criteria

1. WENN ein berechtigter Benutzer eine PDF-Mappe für ein Steuerjahr anfordert, DANN SOLL das Archiv
   einen asynchronen Auftrag einreihen und die Mappe aus den sichtbaren, bestätigten Markierungen
   und den zugehörigen archivierten Dokumentfassungen erstellen. Nachweis: Cucumber (`@req-6.1`)
   und JUnit (Auftrag).
2. Die Mappe SOLL ein Inhaltsverzeichnis mit Kategorie, Datum, Partner, angesetztem Betrag und
   Seitenangabe enthalten; jedes enthaltene Dokument SOLL im Verzeichnis auffindbar sein. Die
   Reihenfolge SOLL deterministisch sein: Kategorie, Datum aufsteigend, Dokument-ID als
   Gleichstandsauflösung. Nachweis: JUnit (Reihenfolge und Seitenverweise).
3. Die Mappe SOLL ausschliesslich `ARCHIVIERT`-Dokumentfassungen aufnehmen. Ein Dokument mit
   mehreren bestätigten Markierungen SOLL nicht mehrfach als Datei eingefügt werden; seine
   einzelnen Markierungen SOLLEN im Inhaltsverzeichnis getrennt erkennbar bleiben. Nachweis:
   Cucumber (`@req-6.3`) und JUnit (Deduplizierung).
4. Der Auftrag SOLL Fortschritt und Fehler ohne Erfolgsvortäuschung ausweisen; bei Überschreitung
   von 200 Dokumenten, 2'000 Seiten, 100 MiB je Eingabedatei, 500 MiB Gesamteingaben oder 500 MiB
   Ausgabe SOLL das Archiv die Erstellung kontrolliert abbrechen und handlungsorientiert melden.
   Nachweis: JUnit (Grenzen und Fehlerpfad).
5. Das Archiv SOLL die fertige Mappe nur für berechtigte Benutzer bereitstellen, deren Berechtigung
   bei jeder Statusabfrage und beim Download erneut geprüft wird. Bei der Statusabfrage anhand der
   Mappen-ID erhalten Rollen ohne Mappenrecht 403, sonst ergibt eine nicht sichtbare oder unbekannte
   Mappe 404. Nachweis: Cucumber (`@req-6.5`,
   Mandanten- und Rollenwechsel).

### Requirement 7: Steuerfragen im Chat

**User Story:** Als berechtigte Person möchte ich Fragen zu bestätigten Steuerunterlagen stellen,
damit ich Werte mit den zugrunde liegenden Belegen prüfen kann.

#### Acceptance Criteria

1. Das Archiv SOLL dem Chat-Agenten ein festes, nur lesendes Steuerwerkzeug anbieten, das bestätigte
   Markierungen nach Steuerjahr und optionaler Kategorie auflistet oder summiert. Mandant und
   Benutzer SOLLEN ausschliesslich aus dem verifizierten Anfragekontext stammen, nicht aus
   Werkzeugparametern oder der Frage. Nachweis: Cucumber (`@req-7.1`, zwei Mandanten) und JUnit
   (gebundene SQL-Parameter).
2. WENN eine Chat-Frage Summen oder Anzahlen verlangt, DANN SOLL das Werkzeug das Ergebnis aus
   vordefinierten SQL-Abfragen liefern; das Sprachmodell SOLL Zahlen unverändert übernehmen und
   nicht selbst berechnen. Nachweis: Cucumber (`@req-7.2`) und JUnit (SQL-Ergebnisse).
3. Jede Antwort zu Steuerunterlagen SOLL ihre Quelldokumente als klickbare Quellen mit Titel und
   Link nennen; bei fehlender Quelle oder leerem Ergebnis SOLL der Agent dies ausdrücklich sagen
   und keine Vermutung ergänzen. Nachweis: Cucumber (`@req-7.3`).
4. Chat-Werkzeuge SOLLEN nur bestätigte Markierungen und Dokumente liefern, die der fragende
   Benutzer nach Rechtematrix und Vertraulichkeit sehen darf; das Steuerwerkzeug SOLL nur mit A35
   und uneingeschränktem A3/A4 für den gesamten ausgewerteten Bereich angeboten werden (analog
   Spec 02, 4.2 und 5.2). Dokumenttexte SOLLEN als nicht
   vertrauenswürdige Daten gekennzeichnet bleiben. Nachweis: Cucumber (`@req-7.4`) und
   Prompt-Injection-Test.
5. WENN ein Gespräch das Steuerwerkzeug verwendet, DANN SOLL das Archiv Steuerfragen, Antworten,
   Quellen und Werkzeugparameter weder im Gesprächsverlauf noch im Bewertungsexport speichern
   oder als Wissensbasis-Vorschlag zulassen. Nachweis: Dokument und Cucumber
   (`@req-7.5`, Treuhändergespräch und Export).

### Requirement 8: Rollen und Vertraulichkeit

**User Story:** Als Inhaber möchte ich, dass Steuerunterlagen dieselben Vertraulichkeits- und
Mandantengrenzen wie andere Archivbelege einhalten, damit keine Steuerdaten unbeabsichtigt sichtbar
werden.

#### Acceptance Criteria

1. Das Archiv SOLL beim Lesen, Suchen, Summieren, Exportieren und Erstellen einer PDF-Mappe die
   bestehende Rollenmatrix und die Vertraulichkeitsregeln `NORMAL`, `INTERN` und `PERSONAL`
   anwenden; die Markierung SOLL keine Sichtbarkeit des Quelldokuments erweitern. Nachweis:
   Cucumber (`@req-8.1`, alle Rollen und zwei Mandanten).
2. SOLANGE die Dokumentart nicht bestätigt ist, SOLL das Dokument gemäss Spec 01 als `PERSONAL`
   gelten; seine Steuermarkierung SOLL diesen Schutz nicht aufheben. Nachweis: Cucumber
   (`@req-8.2`).
3. WENN ein Benutzer mit Rolle `treuhaender` eine Steuerübersicht, Mappe oder Quellen aus dem
   Steuerwerkzeug anfordert, DANN SOLL das Archiv dies nur für ein vom Inhaber freigegebenes und
   nicht widerrufenes Jahr sowie mit den erforderlichen Dokument- und Chatrechten erlauben.
   Die Freigabe SOLL keine Schreibrechte verleihen. Im Privatmandanten SOLLEN Dokumentzugriff und
   Jahresexport ebenfalls nur nach gesondert geregelter Jahresfreigabe möglich sein; die dafür
   nötigen Folgeänderungen an Spec 01/02 sind Aufgaben in Spec 11. Nachweis: Dokument und Cucumber
   (`@req-8.3`).
4. Der Zugriff auf eine nicht sichtbare Markierung oder ein nicht sichtbares Quelldokument SOLL
   sich wie ein nicht vorhandenes Objekt verhalten und SOLL keine Summen oder Trefferzahlen
   offenlegen. Nachweis: Cucumber (`@req-8.4`).
5. Das Archiv SOLL dem `inhaber` A30–A37 erlauben; der `treuhaender` SOLL ausschliesslich A32–A35
   mit gültiger Jahresfreigabe und den erforderlichen bestehenden Dokument- und Chatrechten
   erhalten, nie Schreibrechte. `mitarbeiter` und `geschaeftsstelle` SOLLEN keine Steuerrechte
   erhalten. Nachweis: Dokument und Cucumber (`@req-8.5`, alle Rollen).
6. WENN eine Kategorie besonders schützenswerte Personendaten offenbaren kann, DANN SOLL das
   Archiv ihre festgelegte Mindest-Vertraulichkeit durchsetzen; private Kategorien SOLLEN im
   Firmenmandanten nicht zulässig sein. Kategorie und Betrag SOLLEN nur mit Steuerrecht und den
   erforderlichen Dokumentrechten sichtbar sein. Bis zur Umsetzung dieses Schutzes SOLLEN solche
   Kategorien gesperrt bleiben. Nachweis: Dokument und Cucumber (`@req-8.6`, NORMAL, PERSONAL und
   Firmenmandant).

### Requirement 9: Mandantentrennung

**User Story:** Als Betreiber möchte ich Steuerkonfigurationen, Markierungen und Exporte je Mandant
trennen, damit private, betriebliche und weitere Mandantendaten nicht vermischt werden.

#### Acceptance Criteria

1. Jede Steuermarkierung, Kategorie, Jahresfreigabe, Chat-Abfrage und Exportdatei SOLL genau einem
   Mandantenkontext zugeordnet sein; der Kontext SOLL aus dem verifizierten Token oder dem
   mandantengebundenen API-Kontext stammen. Nachweis: Cucumber (`@req-9.1`, zwei Mandanten).
2. Das Archiv SOLL beim Zugriff auf eine Markierung aus einem anderen Mandanten keine Daten liefern
   und sich wie bei einem nicht vorhandenen Objekt verhalten. Nachweis: Cucumber (`@req-9.2`).
3. Private Unterlagen SOLLEN einem eigenen Mandanten mit eigener Schema-, Bucket-, Konfigurations-
   und Benutzerzuordnung zugeordnet werden; ein bestehender Mandant SOLL nicht umgedeutet werden.
   KI-Freigabe durch Stichprobe (Spec 05, 8.4/9) und Aufbewahrungsregeln je Mandant
   (Spec 05, Req 4) SOLLEN berücksichtigt werden. Nachweis: Dokument und Cucumber (`@req-9.3`).

### Requirement 10: Historie, Audit und Protokoll

**User Story:** Als Inhaber möchte ich nachvollziehen können, wer Steuermarkierungen bestätigt oder
ändert, damit steuerliche Arbeitsstände prüfbar bleiben.

#### Acceptance Criteria

1. Das Archiv SOLL jede Erstellung, Bestätigung, Ablehnung, Änderung, Freigabe, Übersichtsanfrage,
   Tabellenexport, Mappenauftrag und Download mit Benutzer, UTC-Zeit, Aktion und den betroffenen
   Markierungs- oder Dokument-IDs protokollieren. Nachweis: JUnit und Cucumber (`@req-10.1`).
2. Historien- und Protokolleinträge SOLLEN nur angefügt und weder geändert noch gelöscht werden;
   ein Protokollfehler SOLL die zugehörige Aktion verhindern. Nachweis: JUnit (Datenbankrechte und
   Transaktion).
3. Anwendungs- und KI-Logs SOLLEN keine Dokumenttexte, Partnernamen, Beträge oder Personendaten
   enthalten. Nachweis: JUnit (Log-Inhalt mit synthetischen Testdaten).

### Requirement 11: Aufbewahrung und Löschung

**User Story:** Als Inhaber möchte ich, dass die Steuermarkierungen im Einklang mit den später
freigegebenen Lösch- und Aufbewahrungsregeln behandelt werden, damit die Steuerfunktion keine
eigenständige oder unkontrollierte Löschung einführt.

#### Acceptance Criteria

1. Das Archiv SOLL die bestehende Unveränderbarkeit, gesetzlichen Sperren und Protokollfristen aus
   Spec 01 unverändert anwenden; eine Steuermarkierung SOLL keine Datei überschreiben, Sperre
   verkürzen oder Dokumentlöschung auslösen. Nachweis: JUnit (Integritäts- und Sperrregeln).
2. WENN ein später nach Spec 08 freigegebener Löschvorgang ein Quelldokument betrifft, DANN SOLL
   dessen Steuermarkierungen und exportbezogene Ableitungen im dort festgelegten Umfang geprüft
   werden; diese Spec SOLL weder eine eigenständige Löschfreigabe noch eine Aufbewahrungsfrist für
   Steuerdaten festlegen. `[offen: 32.2 – Fachliche Prüfung von Markierungshistorie, CSV/XLSX,
   PDF-Mappe und Sicherungskopien sowie Nachführung des Ergebnisses in Spec 08.]` Nachweis: Dokument.
3. SOLANGE Spec 08 nicht freigegeben ist, SOLL das Archiv keine Steuermarkierung aufgrund einer
   Frist oder eines Löschbegehrens physisch löschen. Nachweis: JUnit (kein vorgezogener Löschpfad).

### Requirement 12: Umfang und Abgrenzung

**User Story:** Als Inhaber möchte ich eine verlässliche Belegsammlung erhalten, ohne das Archiv mit
Steuerberatung oder Steuererklärung zu verwechseln.

#### Acceptance Criteria

1. Das Archiv SOLL Dokumente nach Steuerjahr und Kategorie auffindbar machen und Summen der
   bestätigten Markierungsbeträge anzeigen, SOLL aber keine steuerliche Bemessungsgrundlage,
   Abzüge, Steuerlast oder geschuldete Steuer berechnen. Nachweis: Dokument und JUnit
   (Werkzeugvertrag).
2. Das Archiv SOLL keine Steuererklärung ausfüllen oder an eine Steuerverwaltung übermitteln und
   keine Aussage als Steuerberatung darstellen. Nachweis: Dokument.
3. Das Archiv SOLL keine Abbildung einer Kategorie auf Formular, Ziffer oder Kanton anbieten.
   Nachweis: JUnit (Konfigurationsprüfung) und Dokument.
