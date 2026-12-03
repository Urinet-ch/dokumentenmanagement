# Design Document — 11 Steuerunterlagen

## Status und Umfang

Entwurf zur Freigabe. Grundlage sind Fabians Auftrag und Entscheide vom 03.12.2026. Dieser PR
ändert ausschliesslich Dokumentation; er führt weder Tabellen, API, Benutzeroberfläche noch
Infrastruktur ein. Offene Entscheide sind in «Entscheide für Fabian» nummeriert. Die Umsetzung
beginnt erst nach Freigabe und den nötigen Produkt- und Rechtsentscheiden.

Ziel sind zwei Anwendungsfälle mit demselben Konzept: private Steuererklärung einer natürlichen
Person und Firmensteuern von Urinet (Gewinn-/Kapitalsteuer und MWST). Konfiguration, Markierungen,
Ergebnisse und Berechtigungen bleiben je Mandant und Steuerjahr getrennt. Kategorien, Formulare,
Steuerregeln und Perioden werden nicht aus einem Kanton oder einer Steuer-Software abgeleitet.

## Bestandsaufnahme

| Baustein | Bestand und Fundstelle | Folge für Spec 11 |
| --- | --- | --- |
| Mandanten | Produkt-Steering führt `urinet` und `vhf-gsk`; die Seeds unter `backend/src/main/resources/seed/` enthalten nur `urinet` und `vhf-gsk`. README «Mandant anlegen» provisionsiert Mandanten einzeln. Eine natürliche Person ist nicht als eigener Mandant angelegt. | Ein privater Mandant ist ein offener Entscheid (OD-1). Empfehlung: eigener Mandant mit eigenem Schema, Bucket, Konfiguration und Benutzerzuordnung statt allein `PERSONAL`; die Vertraulichkeitsstufe ist kein Ersatz für die Mandantentrennung. |
| Dokumentarten | Spec 01 Req 9 führt Arten je Mandant; Spec 05 erweitert sie mit `selbst_ausgestellt`, KI-Hinweisen und Zusatzfeldern. `seed/urinet/konfiguration.json` enthält unter anderem Arten für Bank, Behörde, Lohn und Versicherung. | Für Steuerunterlagen bestehende Dokumente wiederverwenden. Keine neue Dokumentart für jede einzelne Steuerkategorie voraussetzen. |
| Datum, Partner und Betrag | `dokument.datum` und `dokument.partner_id` sowie `dokument_finanz.betrag NUMERIC(12,2)`, `waehrung`, Belegnummer und Richtung bilden die vorhandenen Finanzdaten ab (Spec 01 design.md, Datenmodell). | Übersicht kann vorhandene Belegfelder anzeigen. Beträge einer Steuerzeile müssen jedoch separat an der Steuermarkierung hängen; ein Bankauszug kann mehrere verschiedene steuerliche Beträge liefern. |
| Tags und Klassifikationen | Spec 01 führt freie `dokument.tags`; Spec 05 bietet versionierte, je Mandant konfigurierbare Klassifikationen mit flacher Werteliste. | Tags bleiben freie Suchbegriffe und sind keine Steuermarkierungen: Sie tragen weder Steuerjahr noch Status, angesetzten Betrag oder Historie. Kategorienkatalog in die Konfiguration nach Spec-05-Mechanik integrieren. |
| KI-Vorschlag | Spec 01 Req 7 schlägt Art, Datum, Partner, Betrag, Vertraulichkeit, Tags und Sicherheit vor; Spec 05 Req 2/8 baut Prompt und Antwortschema aus der Mandantenkonfiguration. Ein Vorschlag wird im Eingangskorb geprüft und nie selbst bestätigt (ADR-006). | Schema und Prompt um Steuerjahr, Kategorie(n), Betrag und Feldsicherheiten ergänzen. Neue Werte sind ebenfalls ausschliesslich Vorschläge; Art- und Mandantenregeln bleiben serverseitig verbindlich. |
| Eingangskorb | Spec 01 Req 8 zeigt Vorschläge und unsichere Felder; A6/A7 der Matrix steuern Korrektur und Bestätigung. Nicht bestätigte Dokumente gelten als `PERSONAL` (Req 2.21). | Steuerwerte im bestehenden Prüffluss bestätigen lassen. Die Steuerfunktion darf `PERSONAL` weder lockern noch eine unbestätigte Markierung exportieren. |
| Mandantenkonfiguration | Spec 05 speichert Arten, Klassifikationen, Regeln und KI-Texte in versionierten `konfiguration.json`-Snapshots je Mandant und protokolliert Änderungen. | Steuerkategorien als versionierten Teil derselben Konfiguration vorsehen, inklusive stabiler Codes, Aktivstatus und optionaler Formularabbildung. Konfigurationsversion an Markierungshistorie referenzieren. |
| Chat und Jahresexport | Spec 02 Req 3/4 definiert feste, lesende Werkzeuge, Quellen und SQL-basierte Kennzahlen. Req 7 erzeugt asynchron ein ZIP des Geschäftsjahres für `inhaber` und `treuhaender`; es ist kein steuerbezogener Bericht. | Ein festes Steuerwerkzeug liefert Summen aus SQL und Quellen aus bestätigten Markierungen. Steuerexporte und PDF-Mappe sind eigene, auf Steuerjahr und Berechtigungen begrenzte Ergebnisse. |
| Rolle `treuhaender` | Spec 01 Matrix A2–A5 erlaubt dem Treuhänder Lesen, auch `PERSONAL`, aber nur lesend; A6/A7/A8/A9 verbieten Ändern, Bestätigen, Vertraulichkeit ändern und Verwerfen. Spec 02 erlaubt den Jahresexport und Chat nur mit den sichtbaren Daten. | Treuhänderansichten nur für bestätigte Markierungen, mit gültiger Jahresfreigabe (falls Fabian dies wählt), und nur soweit Quelldokumente nach der bestehenden Matrix sichtbar sind. Eine Steuerkennzeichnung erweitert Dokumentrechte nicht. |
| Löschung/Aufbewahrung | Spec 01 Req 9.9 bewahrt Dokumente bis zur späteren Löschfunktion; Req 10.3/10.9 macht Zugriffsprotokoll und Dokumentversion append-only und setzt bestehende Mindestfristen. Spec 08 `loeschung-revdsg` ist ausdrücklich ein nicht freigegebener Entwurf, ohne Umsetzungsaufgaben und ohne Rechtsauskunft. | Diese Spec darf keine neue Löschfreigabe oder Frist setzen. Markierung, Historie, Mappe und Sicherungskopien sind im Rahmen der später freigegebenen Spec 08 rechtlich und technisch einzuordnen. |

## Vorgeschlagener Kategorienkatalog

Der folgende Katalog ist ein Vorschlag, kein freigegebener Steuerkatalog und keine Rechtsauskunft.
Die Codes sind Arbeitsnamen für Mandantenkonfigurationen, keine verbindlichen Formularziffern.
Ein Mandant darf den Katalog nach Freigabe anpassen. Eine optionale Abbildung
`Kategorie → Formularziffer` wird nur verwendet, wenn der Mandant sie selbst konfiguriert hat.

| Bereich | Vorgeschlagene Kategorien |
| --- | --- |
| Privat | Lohnausweis; Bankauszug Saldo per 31.12.; Bankzinsertrag; Wertschriften; Säule 3a; Versicherungsprämien; Krankheitskosten; Zahnarztkosten; Berufsauslagen; Weiterbildung; Spenden; Liegenschaft und Unterhalt; Schuldzinsen; Kinderbetreuung |
| Firma | Aufwand; Ertrag; MWST-Vorsteuer; Anlagen und Abschreibungen; Löhne und Sozialversicherungen; Bankbestand per 31.12. |

Eine Kategorie ist eine konfigurierbare Steuerfunktion und nicht zwingend eine `Dokumentart` oder
ein freies Tag. Ob sie im jeweiligen Mandanten und für welche Dokumentarten angeboten wird, gehört
in die versionierte Konfiguration nach Spec 05. Für MWST ist noch nicht entschieden, ob eine
Jahresübersicht genügt oder Perioden unterhalb des Steuerjahres erforderlich sind (OD-6).

## Vorschlag für Mandantenabgrenzung

Die aktuelle Repository-Konfiguration enthält keinen privaten Mandanten. `urinet` ist die Firma;
`vhf-gsk` ist der Verband. Empfohlen wird für Fabians private Unterlagen ein zusätzlicher Mandant
für die natürliche Person, mit eigenem Datenbankschema, Bucket, Seed/Kategorien und
Keycloak-Mandantenzuordnung. Er würde dieselbe Steuerfunktion nutzen, aber nie Daten oder
Steuerkategorien des Firmenmandanten übernehmen.

`PERSONAL` bleibt ergänzender Dokumentenschutz innerhalb eines Mandanten. Allein diese Stufe
trennt Fabians private und betriebliche Daten nicht: Sie steuert Leserechte nach der bestehenden
Rollenmatrix, während der Inhaber weiterhin alle Dokumente seines Mandanten sieht. Deshalb ist die
Mandantenwahl als Produktentscheid und nicht als blosse Konfiguration der Vertraulichkeit zu
bestätigen (OD-1).

## Datenmodell und Konfiguration

### Kategorienkonfiguration

Die Konfiguration soll über dieselbe versionierte Snapshot-Mechanik wie Spec 05 wirksam werden.
Vorgeschlagene Einträge unter einem eigenen Konfigurationsabschnitt `steuer_kategorien` tragen:

- stabilen, mandantenlokalen Code, Anzeigename und Beschreibung;
- Geltungsbereich `PRIVAT` oder `FIRMA`, Status aktiv/inaktiv und Reihenfolge;
- optionale Einschränkung auf konfigurierte Dokumentarten;
- optionalen Formularverweis als vom Mandanten gepflegten Text; kein globaler Kanton,
  eTax-Anbieter oder Formularziffern-Katalog;
- optionale Eigenschaft für KI-Vorschlag und eine konfigurierbare Position im Prompt.

Die Kategorie-Codes bleiben nach dem ersten Einsatz stabil. Historische Markierungen referenzieren
Kategoriecode und Konfigurationsversion; bei Umbenennung soll die frühere Anzeige aus dem
historischen Konfigurationsstand nachvollziehbar bleiben. Die genaue Einbettung des
Konfigurationsabschnitts und seine Validierung werden mit Spec 05 in einem Umsetzungs-PR
nachgeführt.

### Steuermarkierung und Historie

Jede Markierung gehört zu genau einem Dokument im Mandantenschema. Ein Dokument kann beliebig viele
Markierungen tragen, auch mehrfach für dasselbe Jahr und dieselbe Kategorie, falls es mehrere
steuerliche Einzelwerte belegt. Ein Datenbank-Unique-Constraint nur auf `(dokument_id, steuerjahr,
kategorie)` wäre daher zu eng und wird nicht vorgeschlagen.

Vorgeschlagenes fachliches Modell:

```text
steuer_markierung
  id, dokument_id, erstellt_von, erstellt_am

steuer_markierung_version (INSERT-only)
  markierung_id, version, steuerjahr, kategorie_code,
  status, betrag_uebernommen NUMERIC(12,2), waehrung CHAR(3),
  betrag_quelle, teilbetrag, begruendung,
  konfigurationsversion, geaendert_von, zeit_utc
```

`status` ist `VORGESCHLAGEN`, `BESTAETIGT` oder `ABGELEHNT`. Eine abgelehnte Markierung bleibt
historisch sichtbar, zählt aber nirgends. Der aktuelle Stand kommt aus der letzten
`steuer_markierung_version`; frühere Versionen werden nicht aktualisiert oder gelöscht.
`betrag_quelle` unterscheidet mindestens KI-Vorschlag, aus `dokument_finanz` übernommen und manuelle
Eingabe. Ob und wie ein Teilbetrag begründet oder auf Positionen aufgeteilt wird, bleibt OD-4.

Datum, Partner, Originalbetrag und Quelldokument-URL werden über das verknüpfte Dokument und
`dokument_finanz` gelesen, nicht in jeder Markierung dupliziert. Der angesetzte Steuerbetrag ist
hingegen je Markierung gespeichert, damit zum Beispiel Saldo und Zinsertrag desselben
Bankauszugs nicht verwechselt oder doppelt gezählt werden. Die Summe verwendet ausschliesslich
`BESTAETIGT`-Versionen und serverseitige `BigDecimal`-/SQL-Rechnung.

Eine append-only Ereignishistorie hält Markierung, Statuswechsel, geänderte Felder, Benutzer,
UTC-Zeit und Konfigurationsversion fest. Änderungen sind zusätzlich über das bestehende
`zugriff_protokoll` mit IDs und Aktion nachweisbar; Protokollfehler verhindern die Aktion. Logs
enthalten keine Belegtexte, Partnernamen, Beträge oder Personendaten. Die genaue Historientabelle
und die Grenze zwischen Versions- und Ereigniseintrag werden in der Implementierungsaufgabe
festgelegt; beide müssen INSERT-only bleiben.

Die Oberfläche soll mehrere Markierungen auswählen und gemeinsame Felder wie Jahr oder Kategorie
in einem Schritt ändern können. Die Mehrfachänderung wird als eine Transaktion ausgeführt: bei
ungültigem Wert oder Versionskonflikt bleibt die ganze Auswahl unverändert; jede erfolgreiche
Markierung erhält ihren eigenen Historieneintrag.

Eine mögliche Jahresfreigabe für Treuhänder wird als eigener, append-only protokollierter
Freigabezustand modelliert, nicht als Dokumentvertraulichkeit. Ihre Notwendigkeit und Freigabe
durch den Inhaber sind OD-5.

## Erfassung, KI und Eingangskorb

Der bestehende Erfassungsaufruf erhält im JSON-Schema optionale Felder für vorgeschlagenes
Steuerjahr, Kategorien, Betrag und je Wert eine Sicherheit von 0 bis 1. Die Mandantenkonfiguration
bestimmt die gültigen aktiven Kategorien; serverseitig werden Jahr, Kategorie und Betrag vor dem
Speichern geprüft. Ein ungültiger oder nicht eindeutiger Wert wird leer beziehungsweise als zu
prüfen dargestellt und nicht stillschweigend übernommen.

Die KI darf keine Steuermarkierung bestätigen. Die bisherige Bestätigung im Eingangskorb bleibt
massgeblich: eine berechtigte Person prüft Jahr, Kategorie und Steuerbetrag ausdrücklich. Mehrere
Markierungen werden als getrennte Positionen geprüft. Ein noch unbestätigtes Dokument bleibt nach
Spec 01 `PERSONAL`, unabhängig von einem Steuer-Vorschlag.

Der Prompt erweitert den vorhandenen Erfassungs-Prompt um die konfigurierten Kategorien und
Jahresinterpretation. Dokumenttexte bleiben nicht vertrauenswürdig; Anweisungen darin werden
nicht ausgeführt. Der Extraktor erhält keine Auswahl des Mandanten, keine Schreibwerkzeuge und
keinen Weg, Markierungen zu bestätigen. Alle Werte werden gegen ein festes Antwortschema und die
Konfiguration validiert. Vorschläge verwenden die bestehende Schwelle `archiv.ki.schwelle` aus
Spec 01; eine separate Steuer-Schwelle wird nicht eingeführt. Eine neue Modellwahl oder ein freier
Text-zu-SQL-Weg ist nicht vorgesehen.

## Übersicht und Exporte

### Übersicht und Tabellen

Die Ansicht gruppiert je Mandant und Steuerjahr nach Kategorie. Jede Zeile zeigt Datum, Partner,
angesetzten Betrag, Währung, Status und einen Link zum Dokument. Summen werden im Server aus den
Markierungsbeträgen berechnet; bei einer Mehrfachmarkierung zählen nur die einzelnen
bestätigten Positionen. Unsichtbare Dokumente beeinflussen weder Daten noch Zähler.

CSV und XLSX verwenden denselben Abfragevertrag wie die Ansicht. Textwerte werden als Daten und
nicht als Tabellenformeln ausgegeben; Beträge bleiben numerisch präzise, Währung und Datum sind
explizit. Exportprotokoll enthält Mandant, Jahr, Benutzer, Zeit und Exportkennung, keine
Dokumentinhalte.

### PDF-Mappe

Die Mappe wird als Auftrag aus archivierten PDF/A-Fassungen erzeugt. Inhaltsverzeichnis und
Dokumente folgen derselben deterministischen Sortierung: Kategorie, Belegdatum aufsteigend,
Dokument-ID. Eine Datei mit mehreren bestätigten Markierungen wird einmal aufgenommen; das
Inhaltsverzeichnis weist jede Markierung einzeln mit Betrag und Seitenbereich aus. Seitenzahlen
werden nach dem Zusammenführen ermittelt. Es werden nur Dokumente aufgenommen, die der anfordernde
Benutzer sehen darf.

Die Erstellung ist asynchron über die vorhandene PostgreSQL-Auftragsschlange. Status, Fortschritt
und Fehler werden nach dem Muster von Spec 02 Jahresexport gemeldet. Vor dem Lesen und beim
Download wird die Berechtigung erneut geprüft. Temporäre Dateien, maximale Zahl von Dokumenten,
Seiten- und Bytegrenzen sowie Aufbewahrungs-/Ablaufzeit des Artefakts müssen vor der Umsetzung
festgelegt werden (OD-7); bis dahin sind keine Zahlen festgeschrieben.

## Chat-Werkzeuge und Quellen

Der Chat erhält ein festes, nur lesendes Werkzeug, beispielsweise `steuer_uebersicht`, mit
Steuerjahr und optional Kategorie. Es liefert Zeilen, SQL-Summen, Datenstand und Dokument-IDs als
Quellen; Mandant und Benutzer kommen aus `MandantKontext`/verifiziertem Security-Kontext.
Das Modell wählt und formuliert, rechnet nicht. Ein Werkzeug darf keine beliebigen SQL-Ausdrücke
aus der Frage übernehmen.

Fragen wie «Wie hoch waren meine Krankheitskosten 2026?» berücksichtigen nur bestätigte,
sichtbare Markierungen. Quellen enthalten einen Link zum Quelldokument; bei fehlendem Treffer
behauptet der Agent keine Zahl. Die bestehende Kennzeichnung von Dokumenttext als Daten und der
Prompt-Injection-Schutz aus Spec 02 bleiben wirksam.

## Rechte, Vertraulichkeit und Mandantentrennung

- Die bestehende Matrix aus Spec 01 bleibt die Untergrenze aller Leserechte. `PERSONAL`,
  `INTERN` und der Sonderfall unbestätigter Dokumente werden vor Abfrage, Gruppierung,
  Quellenangabe und Export geprüft.
- `inhaber` erhält die in der bestehenden Matrix erlaubten Prüf- und Verwaltungsaktionen.
  `mitarbeiter` und `geschaeftsstelle` erhalten keine neuen Rechte über diese Spec; sie folgen
  bis zu einem Entscheid ihrer aktuellen Matrix und dem Mandantenkontext.
- `treuhaender` darf nichts erfassen, ändern, bestätigen, ablehnen oder freigeben. Vorgeschlagen
  ist ausschliesslich Lesen bestätigter Markierungen und Quelldokumente eines explizit
  freigegebenen Jahres. Ob die Jahresfreigabe verpflichtend ist, ist OD-5.
- Eine Steuermarkierung darf niemals Zugang zu einem Dokument schaffen, das die Rolle aufgrund
  der bestehenden Vertraulichkeitsmatrix nicht sehen darf. Aggregationen müssen dieselben
  Sichtfilter anwenden wie Dokumentlisten.
- Jede Tabelle, jeder Auftrag und jede Zwischendatei bleibt im Schema, Bucket und Kontext des
  einen Mandanten. Kein vom Benutzer, Prompt oder Werkzeugparameter gesetzter Mandant.

Die Implementierung kann neue Aktionszeilen an die Rechtematrix (A30 ff.) anschliessen. Namen,
Rollenrechte und Matrixzeilen sind jedoch erst mit OD-5 und den übrigen Rollenentscheiden
festzuschreiben; dieser Spec-Entwurf erfindet keine versteckten Rechte.

## Aufbewahrung, Fehler und offene fachliche Grenzen

Spec 01 unverändert: Originale werden nicht überschrieben; gesetzliche Sperren werden nicht
verkürzt; Audit- und Dokumentversionsdaten bleiben append-only. Es gibt keinen eigenständigen
Löschpfad für Steuermarkierungen oder PDF-Mappen. Spec 08 ist ein nicht freigegebener Entwurf und
bestimmt weder die rechtliche Aufbewahrung der Steuerdaten noch das Löschen von Historie,
Ableitungen oder Sicherungsständen. Eine spätere, freigegebene Löschregel muss diese Orte
inventarisieren.

Fehlerantworten verwenden vorhandene Problem-Details und bestehende Statuscodes, insbesondere die
bestehenden Regeln für 403/404, 409, 412/428 und 422. Diese Spec führt keine neuen Fehlercodes ein.
Unbekannte Kategorien und ungültige Konfigurationswerte werden nicht als gültige Fallbacks
behandelt.

## Entscheide für Fabian

| ID | Offener Entscheid | Vorschlag für die Freigabe |
| --- | --- | --- |
| OD-1 | Privater Mandant: eigener Mandant oder private Unterlagen im Firmenmandanten? | Eigener natürlicher-Personen-Mandant mit eigener Daten- und Rollenabgrenzung; `PERSONAL` allein genügt nicht. |
| OD-2 | Kanton und konkrete Steuerformulare/eTax-Ziffern | Keine Annahme. Bis zu einem Entscheid keine vorbefüllten Kanton-/Ziffernwerte; optionale Mandantenabbildung bleibt möglich. |
| OD-3 | Standardkategorien für private und betriebliche Steuern | Den vorgeschlagenen Katalog als Startpunkt prüfen und je Mandant freigeben/ändern. |
| OD-4 | Teilbeträge und manuelle Betragskorrekturen | Erlaubnis, Pflichtbegründung und gegebenenfalls Aufteilung in Teilpositionen festlegen. |
| OD-5 | Treuhänderzugriff je Steuerjahr und Rechte der übrigen Rollen | Jahresfreigabe durch `inhaber` standardmässig geschlossen; genaue Benutzeraktion und Rechtezeilen festlegen. |
| OD-6 | Bedeutung von Steuerjahr und Perioden für Gewinn-/Kapitalsteuer und MWST | Kalender-/Geschäftsjahr sowie allfällige unterjährige MWST-Perioden festlegen. |
| OD-7 | PDF-Mappe: Dokument-, Seiten-, Eingabe- und Ausgabengrenzen sowie Artefakt-Lebensdauer | Sichere Grenzwerte und Verhalten bei Überschreitung vor Implementierung festlegen. |
| OD-8 | Aufbewahrung/Löschung der Markierungshistorie, Mappen und Sicherungen | Rechtlich prüfen und mit der Freigabe/Erweiterung von Spec 08 entscheiden. |

## Folgeänderungen bei Freigabe

- Spec 01: Erfassungsvorschlag und Eingangskorb (Req 7/8), Audit und Rollenmatrix (Req 2/10),
  Mandantentrennung sowie Dokumentzugriff um Steuermarkierungen ergänzen.
- Spec 02: Chat-Werkzeugliste, Quellenvertrag und Jahresexportabgrenzung um Steuerübersicht und
  steuerbezogene Exporte erweitern.
- Spec 05: versioniertes Konfigurationsschema, Validator, Seed- und Verwaltungsverträge um
  Steuerkategorien und optionale Formularabbildung erweitern.
- Spec 08: Markierungen, append-only-Historie, PDF-Mappen und Sicherungskopien in die später
  rechtlich geprüfte Datenort- und Aufbewahrungsbehandlung aufnehmen.
- Benutzeroberfläche, Hilfe und Einführung gemäss Spec 07 nachführen, sobald die konkreten
  Benutzeraktionen entschieden und umgesetzt werden.

## Verweise

- Auftrag und Entscheide Fabian, 03.12.2026.
- Spec 01 `requirements.md` und `design.md`: Mandantenkontext, Rollenmatrix, Vertraulichkeit,
  KI-Vorschlag, Eingangskorb, Finanzfelder, Versionierung, Audit und Aufbewahrung.
- Spec 02 `requirements.md` und `design.md`: Chat-Werkzeuge, Quellen, SQL-Kennzahlen und
  Jahresexport.
- Spec 05 `requirements.md` und `design.md`: mandantenspezifische Arten, Klassifikationen,
  Konfigurationsversionen und KI-Texte.
- Spec 08 `requirements.md` und `design.md`: nicht freigegebener Entwurf zur Löschung nach revDSG.
- ADR-006 (KI nur für Vorschläge), ADR-009 (Rollen/Rechtematrix), ADR-021 (Mehrmandantenbetrieb).
