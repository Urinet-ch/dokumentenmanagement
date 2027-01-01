# Design Document — 11 Steuerunterlagen

## Status und Umfang

Grundlage sind Fabians Auftrag vom 03.12.2026 und seine Entscheide vom 04.12.2026. Dieser PR
ändert ausschliesslich Dokumentation; er führt weder Tabellen, API, Benutzeroberfläche noch
Infrastruktur ein. OD-1 bis OD-7 und OD-9 bis OD-12 sind mit 32.1 entschieden; OD-8 bleibt für
die fachliche Prüfung in 32.2 offen. Der Merge gibt die Nachträge aus 32.1 frei. Gemäss Entscheid
Fabian vom 04.12.2026 dürfen die Umsetzungsaufgaben der Wellen 33 bis 35 vor Abschluss von 32.2
gemergt werden; bis 32.2 abgeschlossen ist, erfolgt keine physische Löschung (OD-8). 32.2 und
32.3 bleiben offen; 32.3 schliesst nach 32.2 ab und betrifft nur noch die Regeln zu Aufbewahrung
und Löschung.

Ziel sind zwei Anwendungsfälle mit demselben Konzept: private Steuererklärung einer natürlichen
Person und Firmensteuern von Urinet (Gewinn-/Kapitalsteuer und MWST). Konfiguration, Markierungen,
Ergebnisse und Berechtigungen bleiben je Mandant und Steuerjahr getrennt. Kategorien, Formulare,
Steuerregeln und Perioden werden nicht aus einem Kanton oder einer Steuer-Software abgeleitet.

## Bestandsaufnahme

| Baustein | Bestand und Fundstelle | Folge für Spec 11 |
| --- | --- | --- |
| Mandanten | Produkt-Steering führt `urinet` und `vhf-gsk`; das Repository enthält zusätzlich einen vollständigen privaten Seed sowie `seed/vorlagen/steuer-privat.json`. Mandanten werden einzeln provisioniert; ein Seed allein trägt keinen Mandanten ins Laufzeitregister ein. | Private Unterlagen erhalten einen eigenen Mandanten mit eigener Schema-, Bucket-, Konfigurations- und Benutzerzuordnung; KI-Freigabe durch Stichprobe und Aufbewahrungsregeln nach Spec 05 berücksichtigen. |
| Dokumentarten | Spec 01 Req 9 führt Arten je Mandant; Spec 05 erweitert sie mit `selbst_ausgestellt`, KI-Hinweisen und Zusatzfeldern. `seed/urinet/konfiguration.json` enthält unter anderem Arten für Bank, Behörde, Lohn und Versicherung. | Für Steuerunterlagen bestehende Dokumente wiederverwenden. Keine neue Dokumentart für jede einzelne Steuerkategorie voraussetzen. |
| Datum, Partner und Betrag | `dokument.datum` und `dokument.partner_id` sowie `dokument_finanz.betrag NUMERIC(12,2)`, `waehrung`, Belegnummer und Richtung bilden vorhandene Finanzdaten ab (Spec 01 design.md); nach Spec 05, 8.8 nur für Arten der Gruppe `finanz`. | Übersicht kann Belegfelder anzeigen; ohne `finanz` ist kein Dokumentbetrag vorausgesetzt. Manuelle Beträge, Teilbeträge und Korrekturen sind mit Pflichtbegründung zulässig. |
| Tags und Klassifikationen | Spec 01 führt freie `dokument.tags`; Spec 05 bietet versionierte, je Mandant konfigurierbare Klassifikationen mit flacher Werteliste. | Tags bleiben freie Suchbegriffe und sind keine Steuermarkierungen: Sie tragen weder Steuerjahr noch Status, angesetzten Betrag oder Historie. Kategorienkatalog in die Konfiguration nach Spec-05-Mechanik integrieren. |
| KI-Vorschlag | Spec 01 Req 7 schlägt Art, Datum, Partner, Betrag, Vertraulichkeit, Tags und Sicherheit vor; Spec 05 Req 2/8 baut Prompt und Antwortschema aus der Mandantenkonfiguration. Ein Vorschlag wird im Eingangskorb geprüft und nie selbst bestätigt (ADR-006). | Schema und Prompt um Steuerjahr, Kategorie(n), Betrag und Feldsicherheiten ergänzen. Neue Werte sind ebenfalls ausschliesslich Vorschläge; Art- und Mandantenregeln bleiben serverseitig verbindlich. |
| Eingangskorb | Spec 01 Req 8 zeigt Vorschläge und unsichere Felder; A6/A7 der Matrix steuern Korrektur und Bestätigung. Nicht bestätigte Dokumente gelten als `PERSONAL` (Req 2.21). | Steuerwerte im bestehenden Prüffluss bestätigen lassen. Die Steuerfunktion darf `PERSONAL` weder lockern noch eine unbestätigte Markierung exportieren. |
| Mandantenkonfiguration | Spec 05 speichert Arten, Klassifikationen, Regeln und KI-Texte in versionierten `konfiguration.json`-Snapshots je Mandant und protokolliert Änderungen; `Funktionen.finanzVerfuegbar()` steuert Finanzfunktionen. | Steuerkategorien ohne Formular- oder Ziffernzuordnung versionieren; eigener Steuer-Funktionsschalter je Mandant, aktivierbar nur mit mindestens einer freigegebenen aktiven Kategorie und unabhängig von `finanzVerfuegbar()`. Konfigurationsversion an Markierungshistorie referenzieren. |
| Chat und Jahresexport | Spec 02 Req 3/4 definiert feste, lesende Werkzeuge, Quellen und SQL-basierte Kennzahlen. Req 7 erzeugt asynchron ein ZIP des Geschäftsjahres für `inhaber` und `treuhaender`; es ist kein steuerbezogener Bericht. | Ein festes Steuerwerkzeug liefert Summen aus SQL und Quellen aus bestätigten Markierungen. Steuerexporte und PDF-Mappe sind eigene, auf Steuerjahr und Berechtigungen begrenzte Ergebnisse. |
| Rolle `treuhaender` | Spec 01 Matrix A2–A5 erlaubt dem Treuhänder Lesen, auch `PERSONAL`, aber nur lesend; A6/A7/A8/A9 verbieten Ändern, Bestätigen, Vertraulichkeit ändern und Verwerfen. Spec 02 erlaubt den Jahresexport und Chat nur mit den sichtbaren Daten. | Treuhänder erhält A32–A35 ausschliesslich für ein freigegebenes Jahr, nie Schreibrechte, und nur soweit Quelldokumente nach der bestehenden Matrix sichtbar sind. Im Privatmandanten brauchen Dokumentzugriff und Jahresexport ebenfalls eine Jahresfreigabe; die Folgeänderungen sind in Spec 01/02 nachgeführt. |
| Löschung/Aufbewahrung | Spec 01 Req 9.9 bewahrt Dokumente bis zur späteren Löschfunktion; Req 10.3/10.9 macht Zugriffsprotokoll und Dokumentversion append-only und setzt bestehende Mindestfristen. Spec 08 `loeschung-revdsg` ist ausdrücklich ein nicht freigegebener Entwurf, ohne Umsetzungsaufgaben und ohne Rechtsauskunft. | Diese Spec darf keine neue Löschfreigabe oder Frist setzen. Markierung, Historie, CSV/XLSX, Mappe und Sicherungskopien sind im Rahmen der später freigegebenen Spec 08 rechtlich und technisch einzuordnen. |

## Kategorienkatalog als Startpunkt

Der folgende Katalog ist ein bearbeitbarer Startpunkt je Mandant, keine Rechtsauskunft.
Die Codes sind Arbeitsnamen für Mandantenkonfigurationen, keine Formularziffern. Ein Mandant darf
den Katalog anpassen. Besonders schützenswerte Kategorien sind aktuell geschützt und gesperrt; die
Konfigurationsbearbeitung kann diesen Schutz nicht entfernen.

| Bereich | Kategorien des Startkatalogs |
| --- | --- |
| Privat | Lohnausweis; Bankauszug Saldo per 31.12.; Bankzinsertrag; Wertschriften; Säule 3a; Versicherungsprämien; Krankheitskosten; Zahnarztkosten; Berufsauslagen; Weiterbildung; Spenden; Liegenschaft und Unterhalt; Schuldzinsen; Kinderbetreuung |
| Firma | Aufwand; Ertrag; MWST-Vorsteuer; Anlagen und Abschreibungen; Löhne und Sozialversicherungen; Bankbestand per 31.12. |

Eine Kategorie ist eine konfigurierbare Steuerfunktion und nicht zwingend eine `Dokumentart` oder
ein freies Tag. Ob sie im jeweiligen Mandanten und für welche Dokumentarten angeboten wird, gehört
in die versionierte Konfiguration nach Spec 05. Es gilt die Jahreszuordnung: Kalenderjahr privat,
Geschäftsjahr Firma; unterjährige MWST-Perioden werden nicht geführt.

## Mandantenabgrenzung

`urinet` ist die Firma; `vhf-gsk` ist der Verband. Für private Unterlagen enthält das Repository
bereits einen vollständigen Mandantenseed und zusätzlich ein bearbeitbares Fragment für den
privaten Steuerkatalog. Der allgemeine Provisionierungsablauf legt den Mandanten mit eigenem
Datenbankschema, Bucket und Seed an; das Seed allein legt keinen Laufzeitmandanten an. Die
Keycloak-Mandantenzuordnung bleibt separat. Der Privatmandant nutzt dieselbe Steuerfunktion,
übernimmt aber nie Daten oder Steuerkategorien des Firmenmandanten.

`PERSONAL` bleibt ergänzender Dokumentenschutz innerhalb eines Mandanten. Allein diese Stufe
trennt Fabians private und betriebliche Daten nicht: Sie steuert Leserechte nach der bestehenden
Rollenmatrix, während der Inhaber weiterhin alle Dokumente seines Mandanten sieht. Deshalb ersetzt
`PERSONAL` keinen eigenen privaten Mandanten. Bei einem neuen Mandanten sind zudem die
KI-Freigabe durch Stichprobe nach Spec 05, 8.4/9 und die mandantenspezifischen Aufbewahrungsregeln
nach Spec 05, Req 4 zu berücksichtigen.

## Datenmodell und Konfiguration

### Kategorienkonfiguration

Die Steuerkonfiguration liegt unter `steuer` im versionierten Mandantensnapshot. Sie enthält
`mandantenart`, den mandantenbezogenen Schalter `funktionAktiv` und einen mandanteneigenen
Kategorienkatalog; einen global wirksamen Katalog gibt es nicht. Der Firmenkatalog steht im Seed
des Mandanten `urinet`. Der private Katalog liegt als bearbeitbares Fragment
`backend/src/main/resources/seed/vorlagen/steuer-privat.json` und im vollständigen privaten Seed
unter `seed/fabian-aschwanden/konfiguration.json` vor. Die Fragmentvorlage wird nicht automatisch
in Seeds kopiert und legt keinen Mandanten an; der allgemeine Seedleser lädt
`seed/<code>/konfiguration.json`. Krankheits- und Zahnarztkosten sind besonders schützenswert,
`PERSONAL` und gesperrt. Weitere Mandanten führen ihren eigenen Stand.

Eine Kategorie hat einen stabilen mandantenlokalen Code, Name, Beschreibung, Geltungsbereich
`PRIVAT` oder `FIRMA`, Status, Mindest-Vertraulichkeit, Schutzbedarfskennzeichen, Reihenfolge und
optional eingeschränkte Dokumentarten. Eine private Kategorie ist im Firmenmandanten unzulässig.
Formular- und Ziffernzuordnungen sowie ein global vorausgesetzter Kanton, eTax-Anbieter oder
Formularziffern-Katalog sind nicht Teil des Modells (OD-2). Besonders schützenswerte Kategorien
sind gesperrt; ihre Konfiguration kann den Schutz nicht entfernen (OD-10). Für KI-Vorschläge
werden die aktiven Mandantenkategorien in den Erfassungsprompt aufgenommen.

Der Schalter kann nur aktiviert werden, wenn mindestens eine freigegebene aktive, nicht gesperrte
Kategorie vorhanden ist. Er ist unabhängig von `Funktionen.finanzVerfuegbar()` (OD-12). Historische
Markierungen referenzieren Kategoriecode und Konfigurationsversion, damit frühere Anzeigen nach
einer Umbenennung nachvollziehbar bleiben.

Für Req 1.3 bleiben Konfigurationsversionen unverändert in der Historie. Wird eine Kategorie mit
bestehenden Markierungen aus dem aktuellen Abbild entfernt, übernimmt das Archiv ihren letzten
historischen Stand als inaktive Kategorie; sie wird nicht stillschweigend gelöscht. Ein Code, der
historisch als besonders schützenswert markiert war, bleibt geschützt, auch wenn er zwischenzeitlich
entfernt und später neu angelegt wird. Bei einer erhaltenen Kategorie werden Einschränkungen auf
Dokumentarten geleert, falls eine dieser Arten im Zielstand fehlt oder inaktiv ist; die Prüfung
meldet dafür `DOKUMENTART_UNGUELTIG` mit einem Hinweis, die Kategorie zu prüfen und die Datei erneut
einzuspielen. So bleibt die erhaltene Kategorie nachvollziehbar, ohne eine veraltete
Dokumentart-Referenz zu übernehmen. Die Prüfung liest für diese Regeln nur die historischen
Steuerkategorie-Einträge aus der Konfigurationshistorie, nicht die vollständigen Versionsabbilder.

Steuerdaten verwenden die bestehende Snapshot-, Hash- und Historienmechanik. Changeset 176
ergänzt bei bestehenden Mandanten einmalig einen nicht leeren Steuerabschnitt aus dem jeweiligen
Mandantenseed als neue Version; ältere Abbilder bleiben unverändert. Ein leerer Steuerabschnitt
erzeugt keine neue Version. Neue Mandanten erhalten den Abschnitt
bei der Provisionierung. Bestehende Mandanten ohne Seed behalten ihre Konfiguration unverändert
und damit eine leere Steuerfunktion, ohne globalen Ersatzkatalog. Dateien ohne den Abschnitt
`steuer` bleiben mit älteren Exporten kompatibel und bewahren beim Einspielen die aktuelle
Steuerkonfiguration.
`mandantenart` lässt sich über einen Konfigurationsimport nicht ändern.

Der Urinet-Seed aktiviert den Firmenkatalog. Changeset 204 aktiviert die Steuerfunktion auch im
Urinet-Bestand, sofern dessen Steuerkonfiguration seit der Übernahme durch Changeset 176
unverändert blieb und mindestens eine freigegebene Kategorie aktiv ist. Es schreibt eine neue
Konfigurationsversion und einen Protokolleintrag. Individuell geänderte oder später ausdrücklich
deaktivierte Steuerkonfigurationen bleiben unverändert und können in den Einstellungen geprüft
und aktiviert werden. Andere Mandanten bleiben unberührt. Die Aktivierung schaltet die Seite
`/steuer` frei, ermöglicht das KI-Feld `steuerVorschlaege` und das lesende Chat-Werkzeug
`steuer_uebersicht`. Der Rückweg ist das Ausschalten des Schalters in den Einstellungen; dies
erzeugt eine neue Konfigurationsversion, nicht ein Liquibase-Rollback.

### Steuermarkierung und Historie

Jede Markierung gehört zu genau einem Dokument im Mandantenschema. Ein Dokument kann beliebig viele
Markierungen tragen, auch mehrfach für dasselbe Jahr und dieselbe Kategorie, falls es mehrere
steuerliche Einzelwerte belegt. Ein Datenbank-Unique-Constraint nur auf `(dokument_id, steuerjahr,
kategorie)` wäre daher zu eng und wird nicht vorgeschlagen.

Fachliches Modell:

```text
steuer_markierung
  id, dokument_id, erstellt_von, erstellt_am

steuer_markierung_version (INSERT-only)
  markierung_id, version, steuerjahr, kategorie_code, kategorie_name,
  kategorie_bereich, status, status_vorher,
  betrag_uebernommen NUMERIC(12,2), waehrung CHAR(3),
  betrag_quelle, teilbetrag, begruendung,
  konfigurationsversion, geaendert_von, zeit_utc
```

`status` ist `VORGESCHLAGEN`, `BESTAETIGT` oder `ABGELEHNT`. Eine abgelehnte Markierung bleibt
historisch sichtbar, zählt aber nirgends. Der aktuelle Stand kommt aus der letzten
`steuer_markierung_version`; frühere Versionen werden nicht aktualisiert oder gelöscht.
Manuell angelegte Markierungen beginnen als Vorschlag; jede Änderung erzeugt einen neuen Vorschlag,
auch nach Bestätigung oder Ablehnung. Bestätigung erfolgt nie automatisch.
`betrag_quelle` unterscheidet mindestens KI-Vorschlag, aus `dokument_finanz` übernommen und manuelle
Eingabe. Die Quelle `DOKUMENT` ist nur bei gleichem Betrag und gleicher Währung in `dokument_finanz`
zulässig. Manuelle Beträge, Teilbeträge und Korrekturen einschliesslich Mehrfachänderungen benötigen
eine neue Pflichtbegründung.

Das Steuerjahr ist eine Jahreszahl von 1 bis 9999; im Privatmandanten bezeichnet sie ein
Kalenderjahr, im Firmenmandanten ein Geschäftsjahr. Im Eingangskorb wird es aus dem Belegdatum
vorbelegt; fehlt das Belegdatum, gilt das Jahr des Eingangszeitpunkts in `Europe/Zurich`. Diese
Vorbelegung ist änderbar und erzwingt keine Gleichheit mit Belegdatum oder Geschäftsjahr des
Dokuments (Entscheid Fabian 11.12.2026).

Datum, Partner, Originalbetrag und Quelldokument-URL werden über das verknüpfte Dokument und
`dokument_finanz` gelesen, nicht in jeder Markierung dupliziert. Der angesetzte Steuerbetrag ist
hingegen je Markierung gespeichert, damit zum Beispiel Saldo und Zinsertrag desselben
Bankauszugs nicht verwechselt oder doppelt gezählt werden. Die Summe verwendet ausschliesslich
`BESTAETIGT`-Versionen von Dokumenten im Status `ARCHIVIERT` und serverseitige
`BigDecimal`-/SQL-Rechnung. Diese Statusmenge gilt gleichermassen für Übersicht, CSV/XLSX,
Mappe und Chat. `BESTAETIGT` ist nur mit oder nach Dokumentbestätigung zulässig; solange
Archivierung läuft oder fehlgeschlagen ist, zählt die Markierung nicht.

Die append-only Historie liegt in `steuer_markierung_version`; sie hält jeden Stand mit
`status_vorher`, geänderten Feldern, Benutzer, UTC-Zeit und Konfigurationsversion fest. Änderungen
sind zusätzlich über das bestehende `zugriff_protokoll` mit IDs und Aktion nachweisbar;
Protokollfehler verhindern die Aktion. Beide Tabellen sind INSERT-only. Logs enthalten keine
Belegtexte, Partnernamen, Beträge oder Personendaten.

Die Oberfläche kann mehrere Markierungen auswählen und gemeinsame Felder wie Jahr oder Kategorie
in einem Schritt ändern. Die Mehrfachänderung wird als eine Transaktion ausgeführt: bei
ungültigem Wert oder Versionskonflikt bleibt die ganze Auswahl unverändert; jede erfolgreiche
Markierung erhält ihren eigenen Historieneintrag.

Die widerrufbare Jahresfreigabe für Treuhänder wird als eigener, append-only protokollierter
Freigabezustand modelliert, nicht als Dokumentvertraulichkeit. Im Privatmandanten benötigen auch
Dokumentzugriff und Jahresexport eine Jahresfreigabe; die Folgeänderungen sind in den Aufgaben
33.5 und 33.6 in Spec 01/02 nachgeführt.

Die Erteilung prüft den Zielbenutzer im Mandanten auf Status `AKTIV`, Rolle `treuhaender` und
fehlenden Rollenkonflikt. Der Widerruf prüft dagegen nur den Inhaber, Mandant, Jahr und Kennungsformat:
Auch ein gesperrter, deaktivierter, gelöschter oder anders gerollter Benutzer muss widerrufen werden
können. Jeder Widerruf schreibt eine neue, bereits widerrufene Zeile. Fehlt ein früherer Stand,
füllt die Zeile die obligatorischen Freigabefelder mit Akteur und Zeitpunkt des Widerrufs; sie
bezeichnet damit keinen früheren aktiven Freigabezustand.

Für Übersicht und Tabellenexport implementiert der Adapter zur Jahresfreigabe den gemeinsamen
`SteuerSichtfilter`-Jahresvertrag. Als CDI-Decorator ergänzt er den
fail-closed Platzhalter von 34.2. Vor der Aggregation prüft er sämtliche passenden bestätigten
Markierungen gegen Jahresfreigabe, Dokumentrechte und Mindest-Vertraulichkeit. Tabellensperren
auf den Steuertabellen halten Markierungen und Jahresfreigaben bis zum Ende der Transaktion stabil,
ohne Uploads oder Verarbeitung über die Dokumenttabelle zu blockieren. Der Sichtfilter setzt
während dieser Prüfung ein Statement-Timeout von 30 Sekunden und stellt danach die vorherige
Transaktionsgrenze wieder her. Jahresabfragen desselben Mandanten laufen nacheinander, damit
gleichzeitige Mehrfachänderungen keine Sperren hochstufen und sich dabei gegenseitig blockieren.

## Erfassung, KI und Eingangskorb

Der bestehende Erfassungsaufruf enthält im JSON-Schema optionale Felder für vorgeschlagenes
Steuerjahr, Kategorien, Betrag und je Wert eine Sicherheit von 0 bis 1. Die Mandantenkonfiguration
bestimmt die gültigen aktiven Kategorien; serverseitig werden Jahr, Kategorie und Betrag vor dem
Speichern geprüft. Ein ungültiger oder nicht eindeutiger Wert wird leer beziehungsweise als zu
prüfen dargestellt und nicht stillschweigend übernommen.
Das Antwortschema erlaubt für einzelne Steuerwerte `null`. Fehlende oder schemawidrige Steuerwerte
werden vor der Prüfung der übrigen Antwort einzeln geleert; unbekannte Eigenschaften, fehlerhafte
Strukturen und Schemafehler ausserhalb der Steuerwerte bleiben Schemafehler.
Eine KI-Antwort darf höchstens 100 Steuervorschläge je Dokument enthalten; eine grössere Antwort
ist ein Schemafehler und wird nicht abgeschnitten. Dies begrenzt nur die KI-Antwort, nicht die
Anzahl manuell erfasster Markierungen. Weitere Positionen sind gegebenenfalls manuell zu erfassen.
Ein vollständiger KI-Vorschlag wird unabhängig vom Beleg- oder Geschäftsjahr des Dokuments
als unbestätigte Markierung abgelegt; das Steuerjahr muss im gültigen Bereich 1 bis 9999 liegen.
Bei einer manuellen Korrektur im Eingangskorb wird das Steuerjahr zunächst aus dem Belegdatum
vorbelegt; fehlt dieses, wird das Jahr des Eingangszeitpunkts in `Europe/Zurich` verwendet.
Die berechtigte Person kann dieses Jahr vor dem Speichern ändern. Das gespeicherte Steuerjahr
bleibt ein Vorschlag, bis es ausdrücklich bestätigt wird.

Die KI darf keine Steuermarkierung bestätigen. Die bisherige Bestätigung im Eingangskorb bleibt
massgeblich; bei archivierten Dokumenten erfolgt die Prüfung ausserhalb des Eingangskorbs.
Eine berechtigte Person prüft Jahr, Kategorie und Steuerbetrag ausdrücklich. Mehrere
Markierungen werden als getrennte Positionen geprüft. Ein noch unbestätigtes Dokument bleibt nach
Spec 01 `PERSONAL`, unabhängig von einem Steuer-Vorschlag.

Auch bereits archivierte Dokumente können mit A30 und A6 manuell markiert und Markierungen
geändert werden; jede Erstellung und Änderung erzeugt Historie und Audit. Das ist für den
Bestandsimport 2026 nach Spec 09, Welle 30, und für Generator-Dokumente nötig, die ohne KI
direkt in `ARCHIVIERUNG` gelangen. Ein KI-Nachlauf ist für ausdrücklich ausgewählte archivierte
Dokumente einschliesslich des Bestandsimports 2026 zulässig; A30 und A6 lösen ihn aus. Verbrauch
erfasst das Archiv nach Spec 01. Das Monatsbudget beträgt CHF 10 (Entscheid Fabian 06.12.2026):
`archiv.steuer.nachlauf.monatsbudget-tokens=13000000` rundet CHF 10 / CHF 0.75 je Million
Ausgabe-Tokens (Infomaniak-Preisliste 08.11.2026, exkl. MWST) von 13.33 Mio. auf 13 Mio. ab
und entspricht konservativ CHF 9.75. Die Summe aus Eingabe- und Ausgabe-Tokens wird
vor jedem Dokument und vor jedem Modellaufruf einschliesslich Schema-Nachfrage geprüft; ein begonnener Aufruf kann
die Grenze überschreiten, sie ist keine harte Kostengarantie. Ergebnisse bleiben Vorschläge und werden
nie automatisch bestätigt. Bei ausgeschöpftem Budget endet
ein angefangener Nachlauf als Fehler ohne automatischen Neustart; bereits gespeicherte Vorschläge
bleiben unbestätigt. Die Fortschrittsmaske in der Auftragsnutzlast wird zusammen mit den Vorschlägen
je ausgewähltem Dokument atomar gespeichert. Unvollständige oder ungültige Positionen liegen
unveränderbar im Mandantenschema und erscheinen in der Dokumentansicht; eine begründete Korrektur
erzeugt genau eine unbestätigte Markierung und eine unveränderbare Verknüpfung zur Position.
Erst eine ausdrückliche Prüfung bestätigt oder verwirft die Markierung. Der Statuspfad zeigt nur Auftragstatus und Zähler, keine
Dokument-IDs oder Inhalte; die Inhaberin oder der Inhaber kann ausschliesslich einen
`budget_erschoepft`-Auftrag explizit fortsetzen. Die Wiederaufnahme setzt den Auftrag auf `OFFEN`,
erhält die Fortschrittsmaske und überspringt bereits erledigte Dokumente.
Eine Fortsetzung setzt die weiterhin freigeschaltete Steuerfunktion voraus. Der Worker prüft sie
auch vor jedem Modellaufruf einschliesslich einer Schema-Nachfrage und erneut beim Speichern.
Ist sie deaktiviert, endet der Auftrag ohne automatische Wiederholung als `DEAKTIVIERT`;
bereits gespeicherte Ergebnisse bleiben erhalten.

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
Dokumentinhalte. CSV und XLSX werden direkt gestreamt. Die PDF-Mappe wird asynchron erstellt; ihr
Download ist 24 Stunden verfügbar und wird danach gesperrt. Die Mappe wird nicht gesondert
gesichert. Benachrichtigungen enthalten nur Link und Export-ID. Die fachliche Aufbewahrungs- und
Löschbehandlung aller Artefakte bleibt OD-8 und wird in 32.2 mit Spec 08 geprüft; bis dahin erfolgt
keine physische Löschung.

Die JDBC-Abfrage setzt je Transaktion ein `statement_timeout` von 30 Sekunden. Die Übersicht
liefert die Zeilen seitenweise und die vollständigen SQL-Summen für alle Kategorien und Währungen
des Jahres. Die Mehrfachänderung prüft die gewählten Markierungen unabhängig von der Seite.
Für den Tabellenexport wird ein optionaler Kategoriefilter vor der Grenze angewandt. Erst wenn die
gefilterte Menge 5'000 Zeilen übersteigt, wird der Export vor der Ausgabe mit HTTP 413
`STEUER_UEBERSICHT_ZU_GROSS` abgelehnt.

Der XLSX-Export erzeugt das OOXML-Paket selbst mit `ZipOutputStream` und `XMLStreamWriter` direkt
im Antwortstrom. Zellen mit Formelpräfix erhalten einen eigenen Zellstil mit `quotePrefix=1`.
Beträge bleiben numerische Zellen mit `BigDecimal`-Textwerten, ohne temporäre Arbeitsmappe.

### PDF-Mappe

Die Mappe wird als Auftrag aus archivierten PDF/A-Fassungen erzeugt. Inhaltsverzeichnis und
Dokumente folgen einer deterministischen Sortierung: Kategorie, Belegdatum aufsteigend,
Dokument-ID. Eine Datei mit mehreren bestätigten Markierungen wird nach ihrer ersten Kategorie
einmal aufgenommen; das Inhaltsverzeichnis sortiert dagegen jede Markierung einzeln nach Kategorie,
Datum und Dokument-ID und weist Betrag und Seitenbereich aus. Seitenzahlen werden nach dem
Zusammenführen ermittelt. Es werden nur Dokumente aufgenommen, die der anfordernde Benutzer sehen
darf.

Die Erstellung ist asynchron über die vorhandene PostgreSQL-Auftragsschlange. Status, Fortschritt
und Fehler werden nach dem Muster von Spec 02 Jahresexport gemeldet. Beim Anfordern, bei jeder
Statusabfrage und beim Download wird der Steuer-Sichtfilter aufgerufen. Der Worker liest im
Mandantenkontext nur bestätigte Markierungen archivierter PDF/A-Fassungen; eine Datei mit mehreren
Markierungen wird einmal eingefügt. Die Ablage liegt im Mandanten-Bucket unter einem eigenen
Präfix. Nach 24 Stunden ist der Download gesperrt; es gibt keine gesonderte Sicherung der Mappe
und bis Aufgabe 32.2 keine physische Löschung.

Der Mappenauftrag wird beim Anfordern protokolliert. Der Worker hält beim Abschluss die tatsächlich
verwendeten Dokument- und Markierungs-IDs zusammen mit dem Auftrag im Protokoll und in
`steuer_mappe_quelle` fest; beim Download werden genau diese Quellen protokolliert. Fehlt bei einer
älteren Mappe mit Dokumenten die Quellenliste, schlägt ihr Download geschlossen fehl; eine neue
Mappe kann angefordert werden. Nach Umsetzung von 33.3 erhält ein Treuhänder A34 nur mit aktiver
Jahresfreigabe. Anforderung, Status und Download prüfen den Sichtfilter erneut; beim fertigen
Download wird zusätzlich die aktuelle Sichtbarkeit aller gespeicherten Quellen geprüft.

**OD-7 A, beschlossen am 04.12.2026 für Aufgabe 34.3:** höchstens 200 Dokumente, 2'000 Seiten,
100 MiB je Eingabedatei, 500 MiB für alle Eingaben und 500 MiB für die Ausgabe. Die Grenzen werden
vor dem Lesen bzw. Schreiben geprüft, soweit die benötigten Angaben verfügbar sind; eine
Überschreitung beendet den Auftrag kontrolliert. Die Mappe ist 24 Stunden abrufbar. Die
Benachrichtigung enthält nur Export-ID und Statuslink.
Die Grenzen sind über `archiv.steuer.mappe.max-dokumente`, `max-seiten`, `max-eingabedatei`,
`max-eingaben` und `max-ausgabe` konfigurierbar; die Startwerte stehen in
`backend/src/main/resources/application.properties`. Dateigrössen verwenden `MiB` als Binäreinheit:
`100MiB` bzw. `500MiB` entsprechen jeweils der angegebenen Anzahl von 1'048'576 Byte.

Die Steuerübersicht bietet Inhabern mit A32 und A34 sowie Treuhändern mit aktiver Jahresfreigabe
für das konkrete Jahr Anforderung, Status und Download (Requirements 8.3 und 8.5, OD-5 vom
04.12.2026; in der App sichtbar seit Entscheid Fabian vom 31.12.2026, siehe OD-15). Der Mail-Link
`/steuer?mappe=<id>` öffnet die Ansicht nach der Anmeldung. Ein jahrunabhängiger Statusabruf ermittelt
das Jahr aus der mandantengebundenen Mappe und prüft den Steuer-Sichtfilter; der Download verwendet
den bestehenden jahresgebundenen Endpunkt. Solange die Mappe offen ist, wird der Status alle fünf
Sekunden höchstens 60-mal aktualisiert; bei Endstatus, Fehler, Seitenwechsel oder neuer Mappe
endet das Polling. Der Status kann jederzeit manuell aktualisiert werden.
Nicht darstellbare Zeichen im Inhaltsverzeichnis werden als Unicode-Codepunkte dargestellt.
Wörtliche eckige Klammern und Rückstriche werden sichtbar mit Rückstrich maskiert, damit sie nicht
mit Ersatzdarstellungen verwechselt werden; der bereinigte und formatierte Text jeder betroffenen
Zeile steht zusätzlich als PDF-Marked-Content mit `/ActualText` bereit. Darin sind Steuerzeichen
und Zeilen- bzw. Absatztrenner durch Leerzeichen ersetzt und Formatzeichen entfernt. Datum und
Betrag erscheinen im Inhaltsverzeichnis als `dd.MM.yyyy` beziehungsweise mit Tausenderapostroph und
zwei Dezimalstellen. Überlange Wörter werden an Graphemgrenzen innerhalb der Satzbreite
umgebrochen; Originaldaten bleiben unverändert.

Temporäre PDF-Verarbeitung benötigt im Betrieb begrenzten Arbeitsspeicher und Scratch-Speicher.
Die Ablage braucht einen separat freizugebenden Lebenszyklus für `steuer-mappen/`; Worker-
Ressourcen und Lebenszyklusregel sind Gegenstück Infra und werden nicht in dieser Aufgabe
konfiguriert. Bis zum Entscheid 32.2 gelten für physische Löschung und Sicherung keine zusätzlichen
Regeln.

## Chat-Werkzeuge und Quellen

Der Chat verwendet das feste, nur lesende Werkzeug `steuer_uebersicht` mit Steuerjahr und
optionaler Kategorie. Es liefert Zeilen, SQL-Summen, Datenstand und Dokument-IDs als Quellen;
Mandant und Benutzer kommen aus `MandantKontext`/verifiziertem Security-Kontext.
Das Modell wählt und formuliert, rechnet nicht. Ein Werkzeug darf keine beliebigen SQL-Ausdrücke
aus der Frage übernehmen.

Fragen wie «Wie hoch waren meine Krankheitskosten 2026?» berücksichtigen nur bestätigte,
sichtbare Markierungen archivierter Dokumente. Das Werkzeug wird wie in Spec 02, 4.2/5.2 nur
Rollen mit uneingeschränktem A3/A4 im ausgewerteten Bereich und A35 angeboten; keine gefilterte
Teilsumme als Gesamtsumme. Quellen enthalten einen Link zum Quelldokument; bei fehlendem Treffer
behauptet der Agent keine Zahl. Die bestehende Kennzeichnung von Dokumenttext als Daten und der
Prompt-Injection-Schutz aus Spec 02 bleiben wirksam.

Steuerfragen, Antworten, Quellen und Werkzeugparameter werden weder im Gesprächsverlauf noch im
Bewertungsexport gespeichert und gelangen nicht als Wissensbasis-Vorschlag in Spec 04. Das
Steuerwerkzeug ist in Aufgabe 34.4 umgesetzt; die Folgeänderungen an Spec 02/04 sind in Aufgabe
33.7 nachgeführt.

## Rechte, Vertraulichkeit und Mandantentrennung

- Die bestehende Matrix aus Spec 01 bleibt die Untergrenze aller Leserechte. `PERSONAL`,
  `INTERN` und der Sonderfall unbestätigter Dokumente werden vor Abfrage, Gruppierung,
  Quellenangabe und Export geprüft.
- `inhaber` erhält A30–A37. `treuhaender` erhält A32–A35 ausschliesslich für ein freigegebenes,
  nicht widerrufenes Jahr, mit allen nötigen Dokument- und Chatrechten und nie Schreibrechte.
  `mitarbeiter` und `geschaeftsstelle` erhalten keine Steuerrechte.
- Im Privatmandanten benötigen der Dokumentzugriff und Jahresexport des Treuhänders ebenfalls
  eine Jahresfreigabe. Die Folgeänderungen sind in den Aufgaben 33.5 und 33.6 in Spec 01/02
  nachgeführt.
- Eine Steuermarkierung darf niemals Zugang zu einem Dokument schaffen, das die Rolle aufgrund
  der bestehenden Vertraulichkeitsmatrix nicht sehen darf. Aggregationen dürfen nur angeboten
  werden, wenn A3/A4 für den gesamten ausgewerteten Bereich uneingeschränkt gelten; eine blosse
  Filterung könnte unvollständige Summen vortäuschen.
- Jede Tabelle, jeder Auftrag und jede Zwischendatei bleibt im Schema, Bucket und Kontext des
  einen Mandanten. Kein vom Benutzer, Prompt oder Werkzeugparameter gesetzter Mandant.

Die folgende restriktive Übergangsmatrix dokumentiert den Stand vor Umsetzung der Jahresfreigabe
in 33.3; sie ist nicht die aktuelle Berechtigungsmatrix. Der Treuhänder erhält A32–A35
ausschliesslich für freigegebene Jahre, wie oben entschieden.
Die Steuerrechte ersetzen die zusätzlich nötigen Dokumentrechte nicht:

| Nr. | Aktion | `inhaber` | `mitarbeiter` | `treuhaender` | `geschaeftsstelle` ¹ |
| --- | --- | --- | --- | --- | --- |
| A30 | Steuermarkierungen anlegen, ändern und freigegebenen KI-Nachlauf auslösen | erlaubt | 403 | 403 | 403 |
| A31 | Steuermarkierungen bestätigen oder ablehnen | erlaubt | 403 | 403 | 403 |
| A32 | Steuerübersicht und Summen lesen | erlaubt | 403 | 403 | 403 |
| A33 | Steuer-Tabellenexport anfordern und herunterladen | erlaubt | 403 | 403 | 403 |
| A34 | Steuermappe anfordern, Status lesen und herunterladen | erlaubt | 403 | 403 | 403 |
| A35 | Steuerwerkzeug im Chat nutzen | erlaubt | 403 | 403 | 403 |
| A36 | Steuerkategorien konfigurieren | erlaubt | 403 | 403 | 403 |
| A37 | Jahresfreigabe erteilen oder widerrufen | erlaubt | 403 | 403 | 403 |

| Zeile | Aktion |
| --- | --- |
| A31 | Markierung bestätigen oder ablehnen; zusätzlich A7 |
| A32 | Steuerübersicht und Summen lesen; zusätzlich A2–A4 und volle Sicht nach 4.3 |
| A33 | CSV/XLSX anfordern und herunterladen; zusätzlich A32 |
| A34 | Mappe anfordern, Status lesen und herunterladen; zusätzlich A32 |
| A35 | Steuerwerkzeug im Chat nutzen; zusätzlich A32 und Chat-Zugang |
| A36 | Steuerkategorien konfigurieren |
| A37 | Jahresfreigabe erteilen oder widerrufen |

Die aktuelle Rollenzuordnung ist in `Rechtematrix` abgebildet: A32–A35 sind für den Treuhänder nur
mit Jahresfreigabe zulässig; A30, A31, A36 und A37 bleiben ihm verboten.

Für jede Kategorie wird eine Mindest-Vertraulichkeit festgelegt und durchgesetzt. Private
Kategorien sind im Firmenmandanten unzulässig; Kategorie und Betrag sind nur mit Steuerrecht und
den erforderlichen Dokumentrechten sichtbar. Besonders schützenswerte Kategorien sind aktuell
gesperrt. Eine Steuerkennzeichnung erweitert keine Dokumentrechte.

## Lesendes Steuerwerkzeug im Chat (34.4)

`steuer_uebersicht` nimmt nur Steuerjahr und optional eine Kategorie entgegen. Es prüft den
`SteuerSichtfilter` und die vollständige Dokumentensicht, bevor es bestätigte neueste Markierungen
archivierter Dokumente im aktuellen Mandantenschema mit gebundenen Parametern abfragt. Summen
werden je Kategorie und Währung in SQL gebildet; Quellen und Datenstand begleiten das Ergebnis.
Unbestätigte Dokumente ohne entsprechende Sicht führen zur Verweigerung statt zu einer unvollständigen
Summe. Dokumenttitel, Partner und Kategorien sind nicht vertrauenswürdige Modelldaten.

Der CDI-Decorator ergänzt den fail-closed Platzhalter um die Jahresfreigabe und die vollständige
Dokumentsicht; Treuhänder werden damit für A35 nur im freigegebenen Jahr zugelassen. Die
Konfigurationsprüfung bleibt geschlossen, bis die Steuerfunktion aktiv ist und mindestens eine
zulässige aktive Kategorie besteht. Der Chat ruft `SteuerSichtfilter.pruefen(SteuerAktion, int)`
mit A35 auf. Sein Werkzeug-Thread hat keinen Anfragekontext; der Adapter stellt für die Prüfung
eine auf Benutzer-ID, Rolle und den aus der Anmeldung ermittelten Mandanten begrenzte Identität
bereit und stellt den vorherigen Kontext danach wieder her.

Der Chat speichert erst nach einem gewöhnlichen Durchgang Frage und Antwort atomar. Vor jedem
Steuerwerkzeug-Aufruf wird das Gespräch dauerhaft für Analysevorschläge gesperrt; schlägt dies fehl,
wird das Werkzeug nicht ausgeführt und der Durchgang nicht gespeichert. Beim Steuerdurchgang
entfällt jede Speicherung von Frage, Antwort, Quellen und Werkzeugparametern und die Antwort hat
keine bewertbare Nachrichten-ID. Inhaltsfreie Metadaten setzen weiterhin das Fragenlimit durch.
Vorsichtigste Auslegung von Spec 04: Ein Gespräch bleibt für Analysevorschläge ausgeschlossen,
sobald darin je das Steuerwerkzeug aufgerufen wurde; auch ältere Antworten sind betroffen.

## Aufbewahrung, Fehler und offene fachliche Grenzen

Spec 01 unverändert: Originale werden nicht überschrieben; gesetzliche Sperren werden nicht
verkürzt; Audit- und Dokumentversionsdaten bleiben append-only. Es gibt keinen eigenständigen
Löschpfad für Steuermarkierungen oder PDF-Mappen. Spec 08 ist ein nicht freigegebener Entwurf und
bestimmt weder die rechtliche Aufbewahrung der Steuerdaten noch das Löschen von Historie,
Ableitungen oder Sicherungsständen. Eine spätere, freigegebene Löschregel muss diese Orte
inventarisieren.

Fehlerantworten verwenden vorhandene Problem-Details und bestehende Statuscodes, insbesondere die
Regeln für 403/404, 409, 412/428 und 422. Für einen Tabellenexport über 5'000 Zeilen gilt
`STEUER_UEBERSICHT_ZU_GROSS` mit HTTP 413. Unbekannte Kategorien und ungültige
Konfigurationswerte werden nicht als gültige Fallbacks behandelt.

## Entscheide Fabian (04.12.2026)

| ID | Entscheid |
| --- | --- |
| OD-1 | A – Eigener Mandant für private Unterlagen. |
| OD-2 | A – Keine Formular- oder Ziffernzuordnung. |
| OD-3 | A – Vorgeschlagener Katalog als bearbeitbarer Startpunkt; besonders schützenswerte Kategorien bleiben bis zur Umsetzung von OD-10 gesperrt. |
| OD-4 | A – Manuelle Beträge, Teilbeträge und Korrekturen mit Pflichtbegründung. |
| OD-5 | A – Widerrufbare Jahresfreigabe für Treuhänder, nie Schreibrechte; Mitarbeiter und Geschäftsstelle ohne Steuerrechte; im Privatmandanten auch Dokumentzugriff und Jahresexport nur mit Jahresfreigabe. |
| OD-6 | A – Nur Jahreszuordnung: privat Kalenderjahr, Firma Geschäftsjahr; keine MWST-Perioden. |
| OD-7 | A – CSV/XLSX direkt streamen; PDF-Mappe asynchron mit 24 Stunden Downloadfrist, Benachrichtigung nur mit Link und Export-ID; Grenzen 200 Dokumente, 2'000 Seiten, 100 MiB je Eingabedatei sowie je 500 MiB für Eingaben gesamt und Ausgabe. |
| OD-8 | A – Gesamte fachliche Prüfung von Historie, CSV/XLSX, Mappe und Sicherungen vor Freigabe; Ergebnis in Spec 08 (32.2); bis dahin keine physische Löschung. |
| OD-9 | B – KI-Nachlauf für ausdrücklich ausgewählte archivierte Dokumente einschliesslich Bestandsimport 2026, ausgelöst durch A30/A6; Verbrauch nach Spec 01, Budget CHF 10 pro Monat (Entscheid Fabian 06.12.2026, Umsetzung siehe oben); Ergebnisse bleiben Vorschläge. |
| OD-10 | A – Schutz je Kategorie: Mindest-Vertraulichkeit, keine privaten Kategorien im Firmenmandanten, Kategorie und Betrag nur mit Steuer- und Dokumentrechten. |
| OD-11 | A – Steuerfragen, Antworten, Quellen und Werkzeugparameter weder im Gesprächsverlauf noch im Bewertungsexport noch als Wissensbasis-Vorschlag. |
| OD-12 | A – Eigener Schalter je Mandant, nur mit mindestens einer freigegebenen aktiven Kategorie. |

## Entscheide Fabian (07.12.2026)

| ID | Entscheid |
| --- | --- |
| OD-13 | A – Jahresexport des Treuhänders im Privatmandanten nach dem Steuerjahr der bestätigten Markierung, Zeitraum 01.01.–31.12.; kein erzwungenes Geschäftsjahresende 31.12. Umgesetzt in Spec 02, Req 7.7 (geändert) und Aufgabe 37.1. |
| OD-14 | Eine Jahresfreigabe ist nur für einen Treuhänder möglich, der sich angemeldet hat und im eigenen Mandanten mit Rolle `treuhaender` auflösbar ist (Stand PR #992). Für eine offene Einladung gibt es keine Freigabe; das Verhalten bleibt, keine Änderung an Spec 01. |
| OD-15 | Bedienfläche für Erteilen und Widerrufen der Jahresfreigabe (A37) in der App, nach dem Stichtag; bis dahin nur über die API. Aufgabe 35.4. Der Stichtag ist seit Entscheid Fabian vom 11.12.2026 der 18.12.2026 statt 01.01.2027. **Nachtrag 11.12.2026:** Die Jahresfreigabe-Bedienfläche wird nicht vorgezogen; der bisherige Termin ab 01.01.2027 bleibt. **Nachtrag 31.12.2026 (Entscheid Fabian):** Die Steuerübersicht samt PDF-Mappe ist für Treuhänder mit Jahresfreigabe jetzt in der App sichtbar, nicht erst mit 35.4. Die Bedienfläche zum Erteilen und Widerrufen bleibt in 35.4 offen; bis dahin nur über die API. **Nachtrag 01.01.2027 (Entscheid Fabian):** Die Karte zeigt aktive Freigaben einschliesslich Treuhänder-ID, Steuerjahr und Freigabezeitpunkt. Dafür ist eine reine Leseabfrage der letzten Stände je Treuhänder und Jahr im eigenen Mandanten zulässig; sie ist nur für Inhaber mit A37 verfügbar. Das Erteilen und Widerrufen bleiben unverändert, ein neues Recht entsteht nicht. Aktive Freigaben bleiben auch bei Personen ohne aktuelle Treuhänderrolle sichtbar und widerrufbar. |

**Entscheid Fabian (01.01.2027):** Eine fertige Steuermappe ist eine Momentaufnahme. Eine geänderte oder abgelehnte Markierung macht sie bis zu ihrem Ablauf nicht unabrufbar; der Ablauf liegt spätestens 24 Stunden nach Fertigstellung. Beim Status und Download bleiben die bestehenden Prüfungen der aktuellen Jahresfreigabe und der aktuellen Sichtbarkeit aller gespeicherten Quelldokumente bestehen.

OD-8 bleibt bis zum Abschluss der Fachprüfung 32.2 offen; weder Fristen noch physische Löschung
werden vor deren Ergebnis festgelegt.

## Folgeänderungen bei Freigabe

Die Folgeänderungen an Spec 01/02/04/05 sind in den freigegebenen Aufgaben 33.1 und 33.5–33.7
nachgeführt. Die Umsetzung der Jahresfreigabe und der Steuerwerkzeuge ist in den zugehörigen
Aufgaben 33.3 und 34.4 abgebildet. Spec 08 bleibt bis zum Abschluss der fachlichen Prüfung 32.2
offen; die rechtliche Aufbewahrungs- und Löschbehandlung von Markierungen, Exporten und
Sicherungskopien ist daher weiterhin nicht festgelegt. Benutzeroberfläche, Hilfe und Einführung
wurden für die umgesetzten Aktionen in Aufgabe 35.2 nachgeführt.

## Verweise

- Auftrag Fabian, 03.12.2026; Entscheide OD-1 bis OD-12, 04.12.2026; OD-13 bis OD-15, 07.12.2026.
- Spec 01 `requirements.md` und `design.md`: Mandantenkontext, Rollenmatrix, Vertraulichkeit,
  KI-Vorschlag, Eingangskorb, Finanzfelder, Versionierung, Audit und Aufbewahrung.
- Spec 02 `requirements.md` und `design.md`: Chat-Werkzeuge, Quellen, SQL-Kennzahlen und
  Jahresexport.
- Spec 05 `requirements.md` und `design.md`: mandantenspezifische Arten, Klassifikationen,
  Konfigurationsversionen und KI-Texte.
- Spec 08 `requirements.md` und `design.md`: nicht freigegebener Entwurf zur Löschung nach revDSG.
- ADR-006 (KI nur für Vorschläge), ADR-009 (Rollen/Rechtematrix), ADR-021 (Mehrmandantenbetrieb).

## Umsetzung Aufgabe 34.1

- Die Übersicht bildet die Summen je Kategorie und Währung sowie je Jahr und Währung in SQL.
  Sie gibt Dezimalbeträge als Zeichenketten aus; unterschiedliche Währungen werden nicht addiert.
- Der Katalog und Funktionsschalter stammen aus 33.1. Bis zur Integration von 33.3 lässt der
  gemeinsame Sichtfilter von Übersicht und Export nur `inhaber` zu. REST prüft für die Übersicht
  A32 und A2–A4, für die Mehrfachänderung zusätzlich A30 und A6; Jahresfreigabe und vollständige
  Sichtprüfung sind in 33.3 durchgängig anzuschliessen.
- Der Hilfe-Katalog ergänzt den Abschnitt `steuer` nach `vollstaendigkeit`, mit Pfad `/steuer`
  und Bedingung A32; die Anleitung beschreibt die tatsächlich angebotenen Aktionen.
