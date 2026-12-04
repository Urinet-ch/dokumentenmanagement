# Design Document — 11 Steuerunterlagen

## Status und Umfang

Entwurf zur Freigabe. Grundlage sind Fabians Auftrag und Entscheide vom 03.12.2026. Dieser PR
ändert ausschliesslich Dokumentation; er führt weder Tabellen, API, Benutzeroberfläche noch
Infrastruktur ein. Der Merge gibt das Zielbild frei; die Umsetzung bleibt bis zum Abschluss der
Entscheid-Nachträge in Welle 32 gesperrt. Offene Entscheide sind in «Entscheide für Fabian»
nummeriert.

Ziel sind zwei Anwendungsfälle mit demselben Konzept: private Steuererklärung einer natürlichen
Person und Firmensteuern von Urinet (Gewinn-/Kapitalsteuer und MWST). Konfiguration, Markierungen,
Ergebnisse und Berechtigungen bleiben je Mandant und Steuerjahr getrennt. Kategorien, Formulare,
Steuerregeln und Perioden werden nicht aus einem Kanton oder einer Steuer-Software abgeleitet.

## Bestandsaufnahme

| Baustein | Bestand und Fundstelle | Folge für Spec 11 |
| --- | --- | --- |
| Mandanten | Produkt-Steering führt `urinet` und `vhf-gsk`; die Seeds unter `backend/src/main/resources/seed/` enthalten nur `urinet` und `vhf-gsk`. README «Mandant anlegen» provisionsiert Mandanten einzeln. Eine natürliche Person ist nicht als eigener Mandant angelegt. | Ein privater Mandant ist ein offener Entscheid (OD-1). Empfehlung: eigener Mandant mit eigenem Schema, Bucket, Konfiguration und Benutzerzuordnung statt allein `PERSONAL`; die Vertraulichkeitsstufe ist kein Ersatz für die Mandantentrennung. |
| Dokumentarten | Spec 01 Req 9 führt Arten je Mandant; Spec 05 erweitert sie mit `selbst_ausgestellt`, KI-Hinweisen und Zusatzfeldern. `seed/urinet/konfiguration.json` enthält unter anderem Arten für Bank, Behörde, Lohn und Versicherung. | Für Steuerunterlagen bestehende Dokumente wiederverwenden. Keine neue Dokumentart für jede einzelne Steuerkategorie voraussetzen. |
| Datum, Partner und Betrag | `dokument.datum` und `dokument.partner_id` sowie `dokument_finanz.betrag NUMERIC(12,2)`, `waehrung`, Belegnummer und Richtung bilden vorhandene Finanzdaten ab (Spec 01 design.md); nach Spec 05, 8.8 nur für Arten der Gruppe `finanz`. | Übersicht kann Belegfelder anzeigen; ohne `finanz` ist kein Dokumentbetrag vorausgesetzt. Steuerbeträge hängen separat an Markierungen; manuelle Eingaben sind OD-4. |
| Tags und Klassifikationen | Spec 01 führt freie `dokument.tags`; Spec 05 bietet versionierte, je Mandant konfigurierbare Klassifikationen mit flacher Werteliste. | Tags bleiben freie Suchbegriffe und sind keine Steuermarkierungen: Sie tragen weder Steuerjahr noch Status, angesetzten Betrag oder Historie. Kategorienkatalog in die Konfiguration nach Spec-05-Mechanik integrieren. |
| KI-Vorschlag | Spec 01 Req 7 schlägt Art, Datum, Partner, Betrag, Vertraulichkeit, Tags und Sicherheit vor; Spec 05 Req 2/8 baut Prompt und Antwortschema aus der Mandantenkonfiguration. Ein Vorschlag wird im Eingangskorb geprüft und nie selbst bestätigt (ADR-006). | Schema und Prompt um Steuerjahr, Kategorie(n), Betrag und Feldsicherheiten ergänzen. Neue Werte sind ebenfalls ausschliesslich Vorschläge; Art- und Mandantenregeln bleiben serverseitig verbindlich. |
| Eingangskorb | Spec 01 Req 8 zeigt Vorschläge und unsichere Felder; A6/A7 der Matrix steuern Korrektur und Bestätigung. Nicht bestätigte Dokumente gelten als `PERSONAL` (Req 2.21). | Steuerwerte im bestehenden Prüffluss bestätigen lassen. Die Steuerfunktion darf `PERSONAL` weder lockern noch eine unbestätigte Markierung exportieren. |
| Mandantenkonfiguration | Spec 05 speichert Arten, Klassifikationen, Regeln und KI-Texte in versionierten `konfiguration.json`-Snapshots je Mandant und protokolliert Änderungen; `Funktionen.finanzVerfuegbar()` steuert Finanzfunktionen. | Steuerkategorien und gegebenenfalls Formularabbildung versionieren (OD-2); ein eigener mandantenbezogener Steuer-Funktionsschalter ist OD-12, nicht gleichbedeutend mit `finanzVerfuegbar()`. Konfigurationsversion an Markierungshistorie referenzieren. |
| Chat und Jahresexport | Spec 02 Req 3/4 definiert feste, lesende Werkzeuge, Quellen und SQL-basierte Kennzahlen. Req 7 erzeugt asynchron ein ZIP des Geschäftsjahres für `inhaber` und `treuhaender`; es ist kein steuerbezogener Bericht. | Ein festes Steuerwerkzeug liefert Summen aus SQL und Quellen aus bestätigten Markierungen. Steuerexporte und PDF-Mappe sind eigene, auf Steuerjahr und Berechtigungen begrenzte Ergebnisse. |
| Rolle `treuhaender` | Spec 01 Matrix A2–A5 erlaubt dem Treuhänder Lesen, auch `PERSONAL`, aber nur lesend; A6/A7/A8/A9 verbieten Ändern, Bestätigen, Vertraulichkeit ändern und Verwerfen. Spec 02 erlaubt den Jahresexport und Chat nur mit den sichtbaren Daten. | Treuhänderansichten nur für bestätigte Markierungen, mit gültiger Jahresfreigabe (falls Fabian dies wählt), und nur soweit Quelldokumente nach der bestehenden Matrix sichtbar sind. Eine Steuerkennzeichnung erweitert Dokumentrechte nicht. |
| Löschung/Aufbewahrung | Spec 01 Req 9.9 bewahrt Dokumente bis zur späteren Löschfunktion; Req 10.3/10.9 macht Zugriffsprotokoll und Dokumentversion append-only und setzt bestehende Mindestfristen. Spec 08 `loeschung-revdsg` ist ausdrücklich ein nicht freigegebener Entwurf, ohne Umsetzungsaufgaben und ohne Rechtsauskunft. | Diese Spec darf keine neue Löschfreigabe oder Frist setzen. Markierung, Historie, CSV/XLSX, Mappe und Sicherungskopien sind im Rahmen der später freigegebenen Spec 08 rechtlich und technisch einzuordnen. |

## Vorgeschlagener Kategorienkatalog

Der folgende Katalog ist ein Vorschlag, kein freigegebener Steuerkatalog und keine Rechtsauskunft.
Die Codes sind Arbeitsnamen für Mandantenkonfigurationen, keine verbindlichen Formularziffern.
Ein Mandant darf den Katalog nach Freigabe anpassen. Ob eine optionale Abbildung
`Kategorie → Formularziffer` angeboten wird, bleibt OD-2.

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
Bei einem neuen Mandanten sind zudem die KI-Freigabe durch Stichprobe nach Spec 05, 8.4/9,
und die mandantenspezifischen Aufbewahrungsregeln nach Spec 05, Req 4 zu berücksichtigen.

## Datenmodell und Konfiguration

### Kategorienkonfiguration

Die Konfiguration soll über dieselbe versionierte Snapshot-Mechanik wie Spec 05 wirksam werden.
Vorgeschlagene Einträge unter einem eigenen Konfigurationsabschnitt `steuer_kategorien` tragen:

- stabilen, mandantenlokalen Code, Anzeigename und Beschreibung;
- Geltungsbereich `PRIVAT` oder `FIRMA`, Status aktiv/inaktiv und Reihenfolge;
- optionale Einschränkung auf konfigurierte Dokumentarten;
- ein mögliches Schutzbedarfsattribut je Kategorie nur nach Entscheid OD-10;
- einen möglichen Formularverweis nur nach OD-2; kein vorausgesetzter globaler Kanton,
  eTax-Anbieter oder Formularziffern-Katalog;
- optionale Eigenschaft für KI-Vorschlag und eine konfigurierbare Position im Prompt.

Die Kategorie-Codes bleiben nach dem ersten Einsatz stabil. Historische Markierungen referenzieren
Kategoriecode und Konfigurationsversion; bei Umbenennung soll die frühere Anzeige aus dem
historischen Konfigurationsstand nachvollziehbar bleiben. Die genaue Einbettung des
Konfigurationsabschnitts und seine Validierung werden mit Spec 05 in einem Umsetzungs-PR
nachgeführt.
Der Steuer-Funktionsschalter ist mandantenbezogen, bis OD-12 fail-closed; ein nicht leerer
Katalog als Aktivierungsregel ist ein Vorschlag, kein Entscheid. Er ist von
`Funktionen.finanzVerfuegbar()` zu unterscheiden, damit auch Mandanten ohne Finanzarten
einbezogen werden können, falls OD-4 und OD-12 dies erlauben.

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
`BESTAETIGT`-Versionen von Dokumenten im Status `ARCHIVIERT` und serverseitige
`BigDecimal`-/SQL-Rechnung. Diese Statusmenge gilt gleichermassen für Übersicht, CSV/XLSX,
Mappe und Chat. `BESTAETIGT` ist nur mit oder nach Dokumentbestätigung zulässig; solange
Archivierung läuft oder fehlgeschlagen ist, zählt die Markierung nicht.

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
massgeblich; bei archivierten Dokumenten erfolgt die Prüfung ausserhalb des Eingangskorbs.
Eine berechtigte Person prüft Jahr, Kategorie und Steuerbetrag ausdrücklich. Mehrere
Markierungen werden als getrennte Positionen geprüft. Ein noch unbestätigtes Dokument bleibt nach
Spec 01 `PERSONAL`, unabhängig von einem Steuer-Vorschlag.

Auch bereits archivierte Dokumente können mit A30 und A6 manuell markiert und Markierungen
geändert werden; jede Erstellung und Änderung erzeugt Historie und Audit. Das ist für den
Bestandsimport 2026 nach Spec 09, Welle 30, und für Generator-Dokumente nötig, die ohne KI
direkt in `ARCHIVIERUNG` gelangen. OD-9 entscheidet, ob ein KI-Nachlauf über welchen Bestand
zugelassen wird und wie Kosten, `ki_verbrauch` und allfälliges Budget nach Spec 01 berücksichtigt
werden. Ohne Entscheid kein Nachlauf; auch danach keine automatische Bestätigung.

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
bestätigten Positionen archivierter Dokumente. Rollen ohne uneingeschränktes A3/A4 für den
ausgewerteten Bereich erhalten keine Steuerübersicht oder Summen, statt irreführend gefilterter
Gesamtsummen; unsichtbare Dokumente beeinflussen weder Daten noch Zähler.

CSV und XLSX verwenden denselben Abfragevertrag wie die Ansicht. Textwerte werden als Daten und
nicht als Tabellenformeln ausgegeben; Beträge bleiben numerisch präzise, Währung und Datum sind
explizit. Exportprotokoll enthält Mandant, Jahr, Benutzer, Zeit und Exportkennung, keine
Dokumentinhalte.
Ob CSV und XLSX gestreamt oder gespeichert werden, deren Ablage, Ablauf, Löschung und Sicherung
sowie Benachrichtigung und Downloadfrist aller Steuer-Artefakte sind OD-7; die rechtliche
Lösch- und Sicherungsbehandlung ist OD-8. Als Vorlage dienen Spec 02, 7.2/7.6: 24-Stunden-Link,
E-Mail nur mit Link und Export-ID; diese Werte sind für Steuer-Artefakte noch nicht beschlossen.

### PDF-Mappe

Die Mappe wird als Auftrag aus archivierten PDF/A-Fassungen erzeugt. Inhaltsverzeichnis und
Dokumente folgen derselben deterministischen Sortierung: Kategorie, Belegdatum aufsteigend,
Dokument-ID. Eine Datei mit mehreren bestätigten Markierungen wird einmal aufgenommen; das
Inhaltsverzeichnis weist jede Markierung einzeln mit Betrag und Seitenbereich aus. Seitenzahlen
werden nach dem Zusammenführen ermittelt. Es werden nur Dokumente aufgenommen, die der anfordernde
Benutzer sehen darf.

Die Erstellung ist asynchron über die vorhandene PostgreSQL-Auftragsschlange. Status, Fortschritt
und Fehler werden nach dem Muster von Spec 02 Jahresexport gemeldet. Beim Anfordern, bei jeder
Statusabfrage und beim Download wird der Steuer-Sichtfilter aufgerufen. Der Worker liest im
Mandantenkontext nur bestätigte Markierungen archivierter PDF/A-Fassungen; eine Datei mit mehreren
Markierungen wird einmal eingefügt. Die Ablage liegt im Mandanten-Bucket unter einem eigenen
Präfix. Nach 24 Stunden ist der Download gesperrt; es gibt keine gesonderte Sicherung der Mappe
und bis Aufgabe 32.2 keine physische Löschung.

**OD-7 A, beschlossen am 04.12.2026 für Aufgabe 34.3:** höchstens 200 Dokumente, 2'000 Seiten,
100 MiB je Eingabedatei, 500 MiB für alle Eingaben und 500 MiB für die Ausgabe. Die Grenzen werden
vor dem Lesen bzw. Schreiben geprüft, soweit die benötigten Angaben verfügbar sind; eine
Überschreitung beendet den Auftrag kontrolliert. Die Mappe ist 24 Stunden abrufbar. Die
Benachrichtigung enthält nur Export-ID und Statuslink.

Temporäre PDF-Verarbeitung benötigt im Betrieb begrenzten Arbeitsspeicher und Scratch-Speicher.
Die Ablage braucht einen separat freizugebenden Lebenszyklus für `steuer-mappen/`; Worker-
Ressourcen und Lebenszyklusregel sind Gegenstück Infra und werden nicht in dieser Aufgabe
konfiguriert. Bis zum Entscheid 32.2 gelten für physische Löschung und Sicherung keine zusätzlichen
Regeln.

## Chat-Werkzeuge und Quellen

Der Chat erhält ein festes, nur lesendes Werkzeug, beispielsweise `steuer_uebersicht`, mit
Steuerjahr und optional Kategorie. Es liefert Zeilen, SQL-Summen, Datenstand und Dokument-IDs als
Quellen; Mandant und Benutzer kommen aus `MandantKontext`/verifiziertem Security-Kontext.
Das Modell wählt und formuliert, rechnet nicht. Ein Werkzeug darf keine beliebigen SQL-Ausdrücke
aus der Frage übernehmen.

Fragen wie «Wie hoch waren meine Krankheitskosten 2026?» berücksichtigen nur bestätigte,
sichtbare Markierungen archivierter Dokumente. Das Werkzeug wird wie in Spec 02, 4.2/5.2 nur
Rollen mit uneingeschränktem A3/A4 im ausgewerteten Bereich und A35 angeboten; keine gefilterte
Teilsumme als Gesamtsumme. Quellen enthalten einen Link zum Quelldokument; bei fehlendem Treffer
behauptet der Agent keine Zahl. Die bestehende Kennzeichnung von Dokumenttext als Daten und der
Prompt-Injection-Schutz aus Spec 02 bleiben wirksam.

Steuerfragen und -antworten können im Gesprächsverlauf (Spec 02, 5.4: 12 Monate), im
Bewertungsexport des Inhabers mit Frage, Antwort und Werkzeugparametern aller Chat-Nutzer
(Spec 02, Req 15) sowie über «Als Analyse vorschlagen» (Spec 02, 6.1; Spec 04) in die
Wissensbasis gelangen. OD-11 entscheidet Speicher-, Export-, Lösch- und Sichtbarkeitsregeln
für diese Wege, insbesondere Treuhändergespräche. Bis dahin bleibt der Wissensvorschlag für
Gespräche mit Steuerwerkzeug gesperrt; das Steuerwerkzeug wird erst nach Abschluss von Welle 32
eingeführt. Die Entscheidungen erfordern Folgeänderungen an Spec 02 und 04.

## Rechte, Vertraulichkeit und Mandantentrennung

- Die bestehende Matrix aus Spec 01 bleibt die Untergrenze aller Leserechte. `PERSONAL`,
  `INTERN` und der Sonderfall unbestätigter Dokumente werden vor Abfrage, Gruppierung,
  Quellenangabe und Export geprüft.
- Bis OD-5 darf ausschliesslich `inhaber` Steueraktionen A30–A37 ausführen; bestehende
  Dokumentrechte anderer Rollen bleiben unverändert. `treuhaender` erhält keine Schreibrechte.
- Eine Steuermarkierung darf niemals Zugang zu einem Dokument schaffen, das die Rolle aufgrund
  der bestehenden Vertraulichkeitsmatrix nicht sehen darf. Aggregationen dürfen nur angeboten
  werden, wenn A3/A4 für den gesamten ausgewerteten Bereich uneingeschränkt gelten; eine blosse
  Filterung könnte unvollständige Summen vortäuschen.
- Jede Tabelle, jeder Auftrag und jede Zwischendatei bleibt im Schema, Bucket und Kontext des
  einen Mandanten. Kein vom Benutzer, Prompt oder Werkzeugparameter gesetzter Mandant.

Für die Folgeänderung der Matrix in Spec 01 sind folgende Zeilen vorgesehen; sie sind neue
Steuerrechte und ersetzen die zusätzlich nötigen Dokumentrechte nicht:

| Zeile | Aktion |
| --- | --- |
| A30 | Markierung manuell anlegen und ändern, Mehrfachänderung und freigegebenen KI-Nachlauf auslösen; zusätzlich A6 |
| A31 | Markierung bestätigen oder ablehnen; zusätzlich A7 |
| A32 | Steuerübersicht und Summen lesen; zusätzlich A2–A4 und volle Sicht nach 4.3 |
| A33 | CSV/XLSX anfordern und herunterladen; zusätzlich A32 |
| A34 | Mappe anfordern, Status lesen und herunterladen; zusätzlich A32 |
| A35 | Steuerwerkzeug im Chat nutzen; zusätzlich A32 und Chat-Zugang |
| A36 | Steuerkategorien konfigurieren |
| A37 | Jahresfreigabe erteilen oder widerrufen, falls OD-5 dies vorsieht |

Bis zum Entscheid sind A30–A37 ausschliesslich für `inhaber` vorgesehen. Die endgültige
Rollenzuordnung und eine allfällige Jahresfreigabe entscheidet OD-5. Die Zeilennummern sind
bei der Folgeänderung gegen parallel vergebene Nummern zu prüfen.

OD-10 betrifft auch die Information, die Kategorie und Betrag selbst offenbaren: Mindeststufe
je Kategorie, private Kategorien im Firmenmandanten und Sichtbarkeit für Dokumentleser. Bis zum
Entscheid keine Freigabe besonders schützenswerter Kategorien. Eine Steuerkennzeichnung darf
auch danach keine Dokumentrechte erweitern.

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
| OD-1 | Privater Mandant: eigener Mandant oder private Unterlagen im Firmenmandanten? | Eigener natürlicher-Personen-Mandant mit eigener Daten- und Rollenabgrenzung; `PERSONAL` allein genügt nicht. KI-Stichprobe und Aufbewahrung nach Spec 05 beachten. |
| OD-2 | Kanton und konkrete Steuerformulare/eTax-Ziffern | Keine Annahme. Ob und wie eine optionale Mandantenabbildung angeboten wird, ist offen. |
| OD-3 | Standardkategorien für private und betriebliche Steuern | Den vorgeschlagenen Katalog als Startpunkt prüfen und je Mandant freigeben/ändern. |
| OD-4 | Teilbeträge und manuelle Betragskorrekturen | Erlaubnis, Pflichtbegründung und gegebenenfalls Aufteilung in Teilpositionen festlegen. |
| OD-5 | Treuhänderzugriff je Steuerjahr und Rechte der übrigen Rollen; im Privatmandanten auch Zugriff auf Dokumente und Jahresexport | Jahresfreigabe durch `inhaber` oder volle bestehende Matrix? A2–A4 erlauben dem Treuhänder heute alle bestätigten Dokumente inkl. `PERSONAL`; Spec 02, 7.1 erlaubt den Jahresexport. Eine reine Steuerfreigabe schützt diese Wege nicht. Bei Einschränkung braucht es Folgeänderungen an Spec 01/02. Bis zum Entscheid nur `inhaber` für Steueraktionen, bestehende Dokumentrechte unverändert. |
| OD-6 | Bedeutung von Steuerjahr und Perioden für Gewinn-/Kapitalsteuer und MWST | Kalender-/Geschäftsjahr sowie allfällige unterjährige MWST-Perioden festlegen. |
| OD-7 | Alle Steuer-Artefakte CSV/XLSX/Mappe: Streaming oder Ablage, Speicherort, Ablauf, Löschung, Sicherung, Downloadfrist und Benachrichtigung; für Mappen auch Dokument-, Seiten- und Bytegrenzen | Muster Spec 02, 7.2/7.6 prüfen; Grenzwerte und Überschreitungsverhalten festlegen, mit OD-8 abstimmen. |
| OD-8 | Aufbewahrung/Löschung der Markierungshistorie, aller Steuer-Artefakte und Sicherungen | Rechtlich prüfen und mit der Freigabe/Erweiterung von Spec 08 entscheiden. |
| OD-9 | KI-Nachlauf über archivierten Bestand: ja/nein, Auswahl und Umfang einschliesslich Import 2026, Kosten-/Budgetbezug Spec 01 | Kein Nachlauf bis Entscheid; Verbrauch und allfällige Grenzen festlegen, Vorschläge bleiben unbestätigt. |
| OD-10 | Besonders schützenswerte Kategorien: Mindest-Vertraulichkeit, private Kategorien im Firmenmandanten, Sichtbarkeit von Kategorie und Betrag | Bis zum Entscheid solche Kategorien nicht freigeben; Schutz auch für Dokumentleser prüfen. |
| OD-11 | Steuerfragen/-antworten im Chatverlauf, Bewertungsexport und Wissensbasis-Vorschlag: Schutz, Zugriff, Fristen und Löschung | Bis zum Entscheid keinen Wissensvorschlag aus Gesprächen mit Steuerwerkzeug; Spec 02/04 anpassen. |
| OD-12 | Steuer-Funktionsschalter je Mandant und Verhältnis zu `finanzVerfuegbar()` | Eigener Schalter; Aktivierung etwa über nicht leeren Katalog als Vorschlag, bis zum Entscheid geschlossen. |

## Folgeänderungen bei Freigabe

- Spec 01: Erfassungsvorschlag und Eingangskorb (Req 7/8), Audit und Rollenmatrix (Req 2/10),
  Mandantentrennung sowie Dokumentzugriff um Steuermarkierungen ergänzen.
- Spec 02: Chat-Werkzeugliste und Quellenvertrag, Verlauf 5.4, Bewertungsexport, Ausschlussliste
  6.1 sowie gegebenenfalls Dokument- und Jahresexportzugriff im Privatmandanten nach OD-5/OD-11
  erweitern; Benachrichtigung und Artefaktablauf nach OD-7 berücksichtigen.
- Spec 04: «Als Analyse vorschlagen», Ingest und Schutz von Steuerantworten gemäss OD-11
  nachführen; bis dahin Gespräche mit Steuerwerkzeug ausschliessen.
- Spec 05: versioniertes Konfigurationsschema, Validator, Seed- und Verwaltungsverträge um
  Steuerkategorien und gegebenenfalls Formularabbildung erweitern.
- Spec 08: Markierungen, append-only-Historie, CSV/XLSX, PDF-Mappen und Sicherungskopien in die später
  rechtlich geprüfte Datenort- und Aufbewahrungsbehandlung aufnehmen.
- Benutzeroberfläche, Hilfe und Einführung gemäss Spec 07 nachführen, sobald die konkreten
  Benutzeraktionen entschieden und umgesetzt werden.

## Umsetzung Aufgabe 34.1

- Die Übersicht bildet die Summen je Kategorie und Währung sowie je Jahr und Währung in SQL.
  Sie gibt Dezimalbeträge als Zeichenketten aus; unterschiedliche Währungen werden nicht addiert.
- Bis zur Integration von 33.1 und 33.3 bleiben Katalog und Funktionsschalter geschlossen und
  der Sichtfilter lässt nur `inhaber` zu. Die vorläufigen REST- und Oberflächenprüfungen mit A11
  sind bei der Integration durch A30/A32, Dokumentrechte und Jahresfreigabe zu ersetzen.
- Der Hilfe-Katalog ergänzt den Abschnitt `steuer` nach `vollstaendigkeit`, mit Pfad `/steuer`
  und vorläufiger Bedingung A11; die Anleitung beschreibt die tatsächlich angebotenen Aktionen.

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
