# Design Document — 05 Konfiguration je Mandant

## Overview
Kein neuer Dienst. Der Archiv-Dienst erhält das Modul `konfiguration/` (hexagonal wie die anderen Module,
ADR-011) und erweitert `dokumentart/`. Die Konfiguration liegt wie die Dokumentarten heute im Schema des Mandanten
(`m_<code>`, ADR-002); nur `geschaeftsjahr_ende` und `kennungen` bleiben in `public.mandant` und werden nur über die
Zeile des aktuellen Mandanten gelesen (Port `MandantEinstellungen`). Gelesen oder geschrieben wird nur der Mandant,
für den eine Anfrage, ein Auftrag oder ein Admin-Kommando läuft (`MandantKontext`, `MandantTenantResolver`).

Cache: API und Worker halten je Prozess einen Cache, geschlüsselt nach `(mandant, konfigurationsversion)`. Jede
Transaktion, die Konfiguration braucht, liest zuerst die aktuelle Versionsnummer des Mandanten (eine Zeile) und
nimmt nur einen Eintrag mit genau dieser Nummer; so sehen API und Worker ohne Benachrichtigung denselben Stand, und
ein Eintrag eines Mandanten kann nie für einen anderen gelten.

Leitgedanke: Was je Mandant fachlich verschieden ist (Kategorien, Felder, Wertelisten, Fristen, Prüfregeln,
Nummernmuster, KI-Texte), ist Konfiguration. Was Rechte, Sichtbarkeit, die öffentliche Schnittstelle, bestehende
Sperren oder die Datenbankstruktur trägt, bleibt Code und gilt für alle Mandanten gleich. Für künftige Dokumente
bleiben Standard-Vertraulichkeit, Frist und `gesetzliche_pflicht` je Art änderbar (Spec 01, 9.10, protokolliert);
keine Konfiguration kann die Rechtematrix, den öffentlichen Filter oder eine bestehende Sperre aufweichen. So bleibt
`db/mandant` ein Changelog für alle Schemas (`MandantMigration`).

## Abgrenzung (bleibt global, mit Begründung)
| Bleibt fest | Warum |
| --- | --- |
| Vertraulichkeit `NORMAL`, `INTERN`, `PERSONAL` und Rechtematrix A1–A19 | Trägt Sichtbarkeit und Rechte (ADR-009) bis in Summen, Chat und Wissensbasis; eine Stufe je Mandant hiesse Rechte je Mandant konfigurieren. Je Art bleibt die Standard-Vertraulichkeit konfigurierbar. |
| Gruppen `finanz`, `vertrag`, `frei` und ihre Spalten | Echte Spalten (`dokument_finanz`, `dokument_vertrag`) gehören in den gemeinsamen Changelog; Mandantenfelder sind Zusatzfelder (`zusatz`, JSON Schema). |
| Reservierte Felder `zugriff` und `veroeffentlicht` (Spec 03, 3.3–3.4, 5.3) | Sie entscheiden, was öffentlich wird. Ihre Definition steht fest in Spec 03 design.md (Tabelle «Reservierte Felder»; seit 13.11.2026 drei Stufen `oeffentlich`, `mitglieder`, `vorstand`, Spec 03, 3.7); `Konfiguration.pruefen` lehnt jede Abweichung ab (Req 2.7), und der Filter der öffentlichen Schnittstelle bleibt Code. |
| Feste Eigenschaften von `WISSENSQUELLE` | Entscheid 09.11.2026 (Spec 04, 1.1 und 1.5); Req 2.6. |
| Sperrlogik, Modus, Stufen, Manifest (Spec 01, 6 und 15) | GeBüV und ADR-004/007; je Art konfigurierbar bleibt nur `gesetzliche_pflicht` und die Frist. |
| Löschung am Fristende | Spec 01, 9.9: eigene, spätere Spec. |
| KI-Modell, Schwellen `archiv.ki.*`, Aufbau des Prompts | Abnahme über Gate 0; konfigurierbar sind nur die Texte und Listen nach Req 8.1/8.2, ihre Stelle im Prompt ist fest. |
| Seitentypen der Wissensbasis | Entscheid 09.11.2026 (Spec 04, 2.3); diese Spec ändert ihn nicht. |

Der Eintrag zu `WISSENSQUELLE` hält den Entscheid vom 09.11.2026 fest; die Dokumentart wurde später durch Spec 04,
Req 20.8–20.9 entfernt und wird vom aktuellen Code abgelehnt.

## Components and Interfaces

### Modul `konfiguration/`
- `domain/Konfiguration` – unveränderliches Abbild: `arten`, `klassifikationen`, `regeln`, `kiTexte`,
  `einstellungen`, `version`. `Konfiguration.pruefen()` liefert alle Befunde (Pfad, Code, Meldung), nicht nur den
  ersten; dieselbe Prüfung gilt für die App, die API, die Datei und den Seed.
- `domain/Klassifikation`, `KlassifikationWert`, `ArtKlassifikation(klassifikation, pflicht, standardWert)`.
- `domain/Regel` – versiegelte Typen `PflichtWenn`, `Eindeutig`, `Folge`, `Erwartet`; je Typ ein Record mit seinen
  Parametern (keine Ausdruckssprache, Req 5.7).
- `application/KonfigurationVerwaltung` – aktuelle Konfiguration und Versionen sowie
  Versionsänderungen und Cache. `application/KonfigurationsdateiVerwaltung` übernimmt `exportieren()`,
  `pruefen(datei)`, `vergleichen(datei)` und `einspielen(datei, wer, grund, bestaetigt)`; die Diff-Einträge
  sind dort als `DiffEintrag` modelliert. Einspielen: Prüfen → Vergleichen →
  (kein Unterschied: Ende ohne Version, Req 1.3, 6.5) → Anwenden in **einer** Transaktion → Version anfügen →
  Protokoll; ein Fehler in einem Schritt rollt alles zurück (Req 1.3, 6.3).
- `application/RegelPruefung` – `pruefen(art, werte, vorher, dokumentId)` → `List<Warnung>`; verletzte
  `FEHLER`-Regeln werfen `RegelVerletzt`, und der Leseweg liefert Verstösse als Warnungen. Der Schreibweg prüft
  `PFLICHT_WENN` und `EINDEUTIG`; mit `vorher` erkennt er, ob eine Änderung Regelfelder berührt (Req 5.3).
  Direkt aufgerufen von `DokumentBestaetigen`, `DokumentAendern`, `DokumentGenerator` und `DokumentLesen` (Warnungen
  im Leseweg). Der Drive-Import (Aufgabe 4.8) lädt über `POST /api/v1/dokumente` hoch und ruft `RegelPruefung` nicht
  direkt auf. `EINDEUTIG` fragt über `RegelDatenPort` mit vorbereiteter Abfrage (Feldnamen aus der
  geprüften Konfiguration, Werte als Parameter) nach bestätigten Dokumenten mit denselben Werten; die Meldung nennt
  nie eine Dokument-ID (wie Spec 01, Requirement 3.4).
- `ki/application/chat/Lueckenbericht` – Driving Port für den Lückenbericht. `ki/adapter/out/chat/KonfigurierteLuecken`
  ermittelt mit den konfigurierten Regeln `FOLGE` und `ERWARTET` je Art und Zeitraum fehlende Nummern bzw.
  Zeiträume ohne Dokument. Recht nach Req 5.4. Nutzer: Spec 02 `vollstaendigkeit`, Spec 03 Altbestandsbericht (4.2).
- `application/Funktionen` – `finanzVerfuegbar()`, `steuerVerfuegbar()` und `steuerjahrExportVerfuegbar()`;
  Spec 02 und der Jahresexport fragen die Finanzfunktion hier ab.
- REST-Adapter: `KonfigurationsdateiResource`, `KonfigurationVersionResource`, `MandantEinstellungenResource`,
  `KlassifikationResource`, `ArtKlassifikationResource`, `RegelResource` und `FunktionenResource`.
- `adapter/in/kommando/KonfigurationKommando` – Admin-Kommando über `ArchivMain` wie `mandant anlegen` (ohne
  HTTP-Server); im Betrieb auf demselben Weg ausgelöst wie `archiv mandant anlegen` (Spec 03, 1.1).
- `adapter/out/persistence/…` – Panache-Repositories im Mandanten-Schema (`@Table` ohne Schema, wie
  `DokumentartEintrag`).

### Erweiterungen bestehender Module
- `dokumentart/domain/Dokumentart` erhält die Attribute nach Req 2.1, darunter nullable `qr_referenz_muster`
  (Changeset 234); bestehende Mandanten behalten zunächst `null`. `AufbewahrungAb` erhält `BELEGDATUM` und
  `FELD`; `Aufbewahrungsregel` erhält `feld` (nur bei `FELD`). `Aufbewahrung.berechne` bekommt das Bezugsdatum über
  eine kleine Schnittstelle `Fristbezug.datum(dokument)` statt fester Parameter je Fall; Req 4.4 (leeres Feld) ergibt
  «unbefristet».
- `mandant/` – `MandantProvisionierung` liest `seed/<code>/konfiguration.json` über den Port `KonfigurationSeed`
  und spielt den vollständigen Mandantenseed als Version mit Quelle `SEED` ein, die auf Version 1
  (Quelle `MIGRATION`) folgt (Req 1.6; Reihenfolge der Provisionierung siehe Spec 01 design.md «Mandant»).
  Spec 04, Req 20.8–20.9, hat den gemeinsamen Seed für `WISSENSQUELLE` und die Dokumentart entfernt;
  `SeedPruefung` ruft `Konfiguration.pruefen()` auf. Port `MandantEinstellungen` liefert
  `geschaeftsjahr_ende` und `kennungen` des aktuellen Mandanten (heute fehlt er, siehe Spec 01 `Aufbewahrung`).
- `ki/` (Spec 01, Aufgabe 3.2) – `PromptBauer` setzt den festen Aufbau aus Spec 01 design.md zusammen und füllt ihn
  aus der Konfiguration: Rolle und Feldregeln aus den KI-Texten, Liste der Arten (`ki_vorschlag = ja`) mit
  Beschreibung, Standard-Vertraulichkeit, `ki_hinweise` und der Markierung der Arten mit `selbst_ausgestellt`, die
  `ki_felder` und die Klassifikationen nach Req 8.1.
  `AntwortSchemaBauer` bildet je Mandant das JSON-Schema (Enum der Art-Codes, Werte der Klassifikationen, Typen der
  `ki_felder`). Die Nachbearbeitung bildet die heutigen Regeln auf Art-Attribute ab:

  | Heute (Spec 01 design.md, Abschnitt «KI (`ki`)», Nachbearbeitung und Erkenntnisse aus dem Golden-Lauf) | Künftig |
  | --- | --- |
  | `eigene_arten`, «Mandant ist Aussteller» | `selbst_ausgestellt` und `kennungen` |
  | Belegnummer-Muster aus structure.md, Regel A1 (Sicherheit ≤ 0.7) | `belegnummer_muster`, `selbst_ausgestellt`, `kennungen` |
  | Fremder QR-Zahlungsempfänger: `AUSGANGSRECHNUNG`/`OFFERTE` → `LIEFERANTENBELEG`, `LOHNABRECHNUNG` nie | `fremdbeleg_art` (bei `LOHNABRECHNUNG` leer) |
  | Regel E2: `LIEFERANTENBELEG` → `QUITTUNG` ohne Zahlungsdaten | `ohne_zahlungsdaten_art` bei `LIEFERANTENBELEG` |
  | Rechnungsnummer aus der QRR einer eigenen Rechnung | `qr_referenz_muster` der Art; Vergleich nach S1, ohne Ersetzen der vorgeschlagenen Nummer |
  | Feldregeln im Prompt (Sozialversicherungen, Policen, Mahnungen, Perioden …) | KI-Text `feldregeln` des Mandanten |

  `qr_referenz_muster` wird weder in den Prompt noch ins Antwortschema aufgenommen. Der Snapshot-Test (Req 8.3)
  vergleicht die Prompt- und Antwortschema-Zeichenketten Zeichen für Zeichen sowie eine Liste von
  Nachbearbeitungsfällen vor und nach dem
  Umstellen. Grenzen gegen zu lange Prompts: KI-Texte je höchstens 8'000 Zeichen, `ki_hinweise` je Art 1'000,
  Summe aller Texte und Beschreibungen im Prompt höchstens 24'000 Zeichen (Prüfung in `Konfiguration.pruefen`).
  Für das Basisschema ohne dynamische KI-Felder oder Klassifikationen bleibt die Gate-0-Darstellung für die
  Prompt-Kennung erhalten; Art-Codes bleiben dabei dynamisch. An das Modell geht weiterhin das dynamische, strikt
  validierte Schema. Sobald KI-Felder oder Klassifikationen das Schema erweitern, wird diese Darstellung auch für die
  Kennung verwendet.
  Ohne Abnahme nach Req 8.4 (Schalter `ki_freigegeben` in den KI-Texten, setzt nur der Betreiber mit Verweis auf die
  Abnahme) erzeugt der Worker für den Mandanten keinen Auftrag `KI_VORSCHLAG`; `urinet` startet mit `true`. Der
  Probelauf nach 8.10–8.13 ist die eng begrenzte Ausnahme, nicht die Freigabe.
  Abnahme eines Mandanten ohne Golden-Datensatz (Req 8.9): 20 bis 30 echte, repräsentative Dokumente; bewertet durch
  die Geschäftsstelle des Verbands, bei privaten Mandanten durch den Inhaber selbst (Entscheid Fabian 16.12.2026).
  Je Feld gilt: unverändert bestätigt plus korrigiert mindestens 20 und korrigiert / (unverändert bestätigt plus
  korrigiert) höchstens 10 %. Nicht beurteilte Felder benötigen die ausdrückliche Annahme nach 8.9
  (Entscheid Fabian 19.12.2026); eine Freigabe je Feld ist nicht vorgesehen.
- `dokument/` – `dokument_version` (Spec 01, Aufgabe 3.5) enthält zusätzlich `klassifikationen: {<code>: [<wert>…]}`
  und `konfigurationVersion`; `PATCH /dokumente/{id}` versioniert Änderungen der Klassifikationen (Req 3.7).
- `suche/` – Filter `klassifikation.<code>=<wert>` (Req 8.5) und Facetten je Wert über `dokument_klassifikation`, im
  selben Sichtbarkeitsfilter wie Spec 01, 14.5; die Namen der zugeordneten Werte gehen mit Gewicht C in den
  `tsvector` (Neuberechnung bei Zuordnung und bei Namensänderung des Werts). Klassifikations-Codes kommen nur aus der
  geprüften Konfiguration, nie als SQL-Bezeichner aus der Anfrage.
  Review-Nacharbeit zu Aufgabe 18.2 (20.11.2026): Im Modus `hybrid` zählen die Facetten dieselben höchstens
  30 gelieferten Dokumente wie `gesamt`, auch beim Rückfall; keine Volltextbedingung schliesst semantische Treffer
  nachträglich aus. Sicht und sämtliche Filter werden bei der Zählung erneut geprüft. Im Modus `volltext` bleibt
  die bisherige Zählung über alle Treffer mit Auslassen des eigenen Klassifikationsfilters unverändert.
  Der Rollback des Changesets 055 stellt unter PostgreSQL 17 die generierte
  `volltext_tsv`-Spalte und beide GIN-Indizes neu her; ausschliesslich abgeleitete Suchdaten werden ersetzt.
  Die Vorwärtsmigration und ihre Prüfsumme bleiben unverändert. Ein Liquibase-Test prüft Bestand, zwei Schemas,
  den Rollback und anschliessendes erneutes Migrieren.
- `integration/webseite/` (bisher `integration/wordpress/`; Spec 03, Folgeänderung; umgesetzt in Spec 03, Aufgaben
  11.2 und 11.5) – Parameter der öffentlichen Liste: zusätzlich die Codes der Klassifikationen
  mit `oeffentlich_filter`, z. B. `?fachgebiet=bad`; der feste Sicherheitsfilter aus Spec 03 design.md bleibt
  unverändert davor. Feste Parameter, die kein Klassifikations-Code sein dürfen (Req 8.6): `q`, `reihe`, `jahr`,
  `ausgabe`, `seite`, `pro_seite`, `id`, `sortierung`, `gespraech_id`, `zugriff`, `veroeffentlicht`, `seit`, `max`,
  `referenz`, `groesse`, `status`, `url`. Ausgegeben werden nur Klassifikationen mit `oeffentlich_filter`.
  Spec 03 ergänzt (Spec 03, Req 5.10, 10.3, 10.13, 11.1, 14.3; 13.11.2026): Das Paket heisst `integration/webseite/`,
  weil die Schnittstelle für jede Webseite gilt; die letzten sechs festen Parameter der Liste oben kommen hinzu, weil
  Änderungs-Feed, Umleitung und Erfassung sie im selben Vertrag nutzen.

### Stichprobe vor der KI-Freigabe (Entscheid Fabian 16.12.2026)

**Stand im Code:** `VerarbeitungSpeichern.ergebnisSpeichern` reiht `KI_VORSCHLAG` nur mit vorhandenem Handler und
`konfiguration.aktuell().kiTexte().kiFreigegeben()` ein. `MetadatenExtraktion.vorschlagen` prüft die Freigabe
nochmals vor dem Modellaufruf; ohne sie liefert die Methode höchstens einen regelbasierten Dateinamen-Vorschlag.
Beide Stellen müssen die Ausnahme prüfen; ein bloss eingereihter Auftrag reicht nicht. `KiVorschlagHandler` prüft
Dokumentversion und Status und wiederholt fehlgeschlagene Aufträge.

`DokumentBestaetigen` ruft `KorrekturLernen` bei vorhandenem Lernstand auf. `Korrektur.ermitteln` zählt ein Feld als
`bestaetigt`, sobald Vorschlag oder Ergebnis einen Wert hat; unterschiedliche Werte zählen **zusätzlich** als
`korrigiert`. Beide leer zählen nicht; Finanzfelder nur bei bestätigter Finanzart. Partner, Beträge und Tags haben
besondere Vergleichsregeln. `KorrekturLernen` zählt nach erfolgreichem Commit und kann ein Korrekturbeispiel
speichern. `MicrometerKorrekturZaehler` hält die Zähler je Mandant und Feld im Prozess; seine Gauge ist
`korrigiert / bestaetigt`. Hier enthält `bestaetigt` bereits die Korrekturen: Die Summe beider Zähler wäre ein
falscher Nenner. Die Zähler umfassen andere Bestätigungen, sind nicht lauf- oder dokumentbezogen und gehen beim
Prozessneustart verloren. Zudem umfasst der feste Katalog `Feld` keine dynamischen Zusatzfelder oder
Klassifikationen. Sie reichen deshalb für die Abnahme nach 8.9 nicht aus.

| Weg | Änderungen | Datenschutz und Protokoll | Rückweg | Aufwand |
| --- | --- | --- | --- | --- |
| **Befristeter Probelauf je Mandant (empfohlen)** | Admin-Kommando, Lauf und Dokumentzuordnung, beide Freigabeprüfungen, getrennte Bewertung und Anzeige «Probe»; `kiFreigegeben` bleibt `false`. | Nur vorhandener zulässiger KI-Dienst und bestehende Rechte; Laufgrenzen und Ereignisse ohne Inhalte protokollieren. | Lauf schliessen, ausstehende Aufrufe stoppen; Vorschläge und Bewertungen bleiben gekennzeichnet und nachvollziehbar. | Mittel bis hoch: Transaktionen, Oberfläche, Auswertung und Migration. |
| Vorübergehend regulär freigeben | Admin-Kommando und Freigabeablauf um befristeten Rückruf erweitern, dazu Anzeige und isolierte Auswertung. | Gleicher KI-Dienst; alle Dokumente des Mandanten wären bis zum Rückruf betroffen. Freigabe und Rückruf protokollieren. | Freigabe widerrufen, ausstehende Aufträge behandeln; zwischenzeitliche reguläre Vorschläge bleiben. | Mittel bis hoch; vermischt Probe und Abnahme und widerspricht ohne weitere Änderungen 8.4. |
| Externer manueller Test | Eigenes Werkzeug für Aufruf, Vorschläge und Bewertung sowie ein Import bzw. manuelle Abnahme. | Echter Dokumentinhalt müsste das Archiv kontrolliert verlassen; Datenstandort, Zugriff und Protokoll des Werkzeugs wären gesondert nachzuweisen. | Werkzeug stilllegen; Aufzeichnungen nach geregelter Aufbewahrung behandeln. | Hoch; anderer Ablauf als im Eingangskorb und zusätzlicher Datenschutz-Nachweis. |

**Empfohlener Ablauf:** Der Betreiber startet nur bei `kiFreigegeben = false` einen mandantengebundenen Lauf mit
Betreiber, Höchstzahl 20–30 und ausdrücklichem Ablaufzeitpunkt; Start und Abbruch nur per Admin-Kommando, nicht per
API oder Konfigurationsdatei. Pro Mandant höchstens ein aktiver Lauf (`OFFEN` oder `GRENZE_ERREICHT`); ein partieller
Unique-Index schützt diese Invariante auch bei parallelen Starts. Beim Start werden abgelaufene Läufe als
`ABGELAUFEN` und Läufe mit erreichter Dokumentgrenze als `ABGESCHLOSSEN` protokolliert. Erfasst wird eine Lauf-ID,
die Grenzen und der Status. Der Lauf ist keine Konfigurationsfreigabe und ändert weder `kiFreigegeben` noch dessen
Exportwert.

Geeignete Dokumente werden dem Lauf vor dem KI-Aufruf eindeutig zugeordnet; eine transaktionale Reservierung je
Lauf und Dokument begrenzt die Anzahl unterschiedlicher Dokumente auch bei parallelen Workern. Wiederholungen
verwenden dieselbe Reservierung. Ist die Höchstzahl reserviert, werden keine weiteren Dokumente aufgenommen, aber
bereits reservierte dürfen bis zur Frist bearbeitet werden. Vor jedem Modellaufruf, einschliesslich Wiederholungen
und Nachfrage, werden Lauf, Mandant, Dokumentzuordnung, Abbruch und Frist erneut geprüft. Bei Ablauf oder Abbruch
beginnt kein neuer Aufruf; bereits laufende Aufrufe dürfen enden und bleiben als Probe gekennzeichnet.
Nicht ausgeführte oder erfolglose Dokumente gehen ohne KI-Vorschlag in den Eingangskorb; sie zählen nicht als
bewertet. Die bestehenden Rechte, Verarbeitungsschranken und der zulässige KI-Dienst bleiben unverändert.

Der Probe-Marker und die Laufzuordnung werden mit dem Vorschlag gespeichert und über die bestehenden
Dokumentantworten an den Eingangskorb geliefert. Der Marker bleibt auch nach Laufende und Freigabe sichtbar.
Im Probe-Fall werden keine Vorschlagswerte automatisch vorbelegt oder bestätigt, auch nicht bei hoher Sicherheit;
die berechtigte Person prüft jedes Feld ausdrücklich. Bestätigung und Archivierung der Dokumente bleiben getrennte
Handlungen nach den bestehenden Regeln. Nicht-KI-Vorschläge dürfen nicht als KI-Ergebnis bewertet werden.

Für den Abnahmenachweis werden Bewertungen je Lauf, Dokument und Feld dauerhaft transaktional gespeichert, ohne
Dokumentwerte im Protokoll. Ein Feld hat pro Dokument höchstens eine wirksame Bewertung «unverändert» oder
«korrigiert»; unbewertet und nicht anwendbar sind keine positiven Bewertungen. Die Auswertung umfasst auch
dynamische KI-Zusatzfelder und Klassifikationen, nicht nur den bisherigen Katalog. Sie nennt für jedes im Lauf
vorgesehene Feld beide disjunkten Anzahlen, den Nenner und die Quote nach 8.9 sowie fehlende Bewertungen.
Finanzfelder werden nur für Arten der Gruppe `finanz` erwartet und ausgewertet. Ein fehlendes Ergebnis, eine
fehlende Bewertung oder weniger als 20 Bewertungen eines beurteilten Feldes verhindert den Abnahmenachweis.
Felder ohne Beurteilung und ohne fehlende Bewertungen erscheinen als «nicht beurteilt», mit dem Grund
«kein Dokument beurteilbar» oder «ausschliesslich nicht anwendbar». Annehmbar sind sie nur, wenn die KI im
ganzen Lauf keinen Wert für das Feld vorgeschlagen hat. Die Auswertung nennt die Zahl der als nicht anwendbar
bewerteten Felder mit Vorschlag und ihren Grund. Mindestens ein beurteiltes Feld muss bestanden sein; für die
Freigabe zählt nur der neueste Lauf. Bei gleichem Startzeitpunkt mehrerer neuester Läufe ist keiner davon
abnahmefähig (enge Auslegung des Entscheids Fabian vom 19.12.2026). Der Betreiber übergibt bei der
Freigabe die vollständige aktuelle Feldliste mit `--angenommen`; Prüfung und Protokollierung mit Person und
Zeitpunkt erfolgen in derselben Transaktion wie die Freigabe. Eine abweichende Liste wird abgelehnt. Mindestens
20 Dokumente müssen dem Lauf zugeordnet sein. Changesets 240 und 241 bewahren die Annahmen und ihren Schutz auch
beim Rückfall; ein erneutes Anwenden übernimmt die bestehende Tabelle. Änderungen am
Prompt, an Arten oder Feldern während eines Laufs machen dessen Abnahme unzulässig; für den Vergleich ist eine neue
Stichprobe mit festgehaltenem Konfigurationsstand erforderlich. Der Betreiber verweist bei der späteren Freigabe
auf diese Auswertung; der Probelauf setzt die Freigabe niemals selbst.

Beginn, Grenzen, Erreichen der Höchstzahl, Ablauf und Abbruch werden mit Lauf-ID und Betreiber bzw. Systemaktion
protokolliert, ohne Dokumentinhalte oder Feldwerte. Bewertungen und Vorschläge unterliegen den bestehenden
Mandanten- und Dokumentrechten. Die Migration ist additiv und rückwärtskompatibel; Changeset **229**
(`ki-probelauf`) setzt den Lauf um. Vor einem Rollback auf eine Version ohne Probelauf zuerst
den Lauf beenden und laufende Aufrufe und Probe-Aufträge abarbeiten bzw. sicher beenden; danach erzeugt die alte
Version bei weiterhin `kiFreigegeben = false` keine weiteren KI-Vorschläge. Das Betreiberkommando
`archiv mandant ki-probelauf bereinigen <code>` zählt markierte Vorschläge je Mandant und setzt sie nur mit
`--ausfuehren` auf `null`; Zuordnungen, Bewertungen und Ereignisse bleiben erhalten. Bei offenen Läufen bricht die
Ausführung ab; der Trockenlauf meldet deren Zahl. Der vollständige Ablauf mit Kontrolle steht in
`docs/betrieb/deploy-rollback.md`. Changeset 240 bewahrt die Annahmen beim Liquibase-Rollback auch dann, wenn
Changeset 229 anschliessend zurückgerollt wird. Die Zuordnung zum Lauf wird beim Protokollieren geprüft.
Eine alte Oberfläche darf Probevorschläge nicht als normale Vorschläge zur automatischen
Übernahme anbieten.

## REST-Schnittstelle (Ergänzung zu Spec 01 design.md)
| Methode | Pfad | Zweck | Recht |
| --- | --- | --- | --- |
| GET | `/klassifikationen` | aktive und inaktive Klassifikationen und Werte mit `aktiv` (Req 7.2) | alle Rollen |
| POST, PATCH, DELETE | `/klassifikationen[/{code}]`, `/klassifikationen/{code}/werte[/{wert}]` | anlegen, ändern, deaktivieren, löschen; 409 `KONFIGURATION_IN_GEBRAUCH`, 422 `KONFIGURATION_UNGUELTIG`, 412, 428 | A11 |
| GET, POST, PATCH, DELETE | `/dokumentarten/{art}/klassifikationen[/{code}]` | Klassifikationen einer Art zuordnen mit `pflicht` und `standardWert` (Req 3.4); GET alle Rollen, Schreiben A11 (`inhaber`); `If-Match` Pflicht; 404 `NICHT_GEFUNDEN`, 422 `KONFIGURATION_UNGUELTIG` (u. a. inaktive Klassifikation als Pflicht oder mit Standardwert), 412, 428 | alle Rollen (GET), A11 |
| GET | `/regeln` | aktive und inaktive Regeln des Mandanten; `ETag` = Konfigurationsversion (Req 7.2: Regeln nur mit A11) | A11 |
| POST, PATCH | `/regeln`, `/regeln/{code}` | anlegen, ändern, aktivieren oder deaktivieren; `If-Match` Pflicht; Schreibrecht A11; POST und relevante PATCH-Antworten melden `betroffeneDokumente` (Req 5.6); 412, 428 | A11 |
| DELETE | `/regeln/{code}` | löschen (Req 7.1) in einer neuen Konfigurationsversion (Quelle APP, Protokoll `KONFIGURATION_AENDERN`), Dokumente bleiben unverändert; `If-Match` Pflicht; 204 mit neuem `ETag`, 404, 412, 428; umgesetzt in Aufgabe 17.7, Teil b | A11 |
| GET, PATCH | `/konfiguration/ki-texte` | Rolle, Feldregeln, `ki_freigegeben` (nur lesen; setzt das Admin-Kommando) | A11 |
| GET | `/konfiguration` | Export der aktuellen Konfiguration als Konfigurationsdatei; `ETag` = Version | A11 |
| GET | `/konfiguration/versionen`, `/konfiguration/versionen/{n}` | Liste (Version, Zeit, Wer, Quelle, SHA-256) bzw. Abbild | A11 |
| POST | `/konfiguration/pruefen`, `/konfiguration/vergleichen` | Datei im Body; Befunde bzw. Diff; ändert nichts | A11 |
| PUT | `/konfiguration` | Datei einspielen; 200 mit neuer Version und Diff (bzw. ohne Version bei keinem Unterschied); 409 `KONFIGURATION_VERALTET`, 422 | A11 |
| GET | `/berichte/luecken?geschaeftsjahr=` | Lückenbericht nach `FOLGE`/`ERWARTET`, Antwortform `VollstaendigkeitAbfrage.Antwort` (wie das Werkzeug `vollstaendigkeit`; bisher geplant `?art=&jahr=`: Parameter heisst wie beim Werkzeug, ohne Filter `art`, jede Kategorie nennt ihre Art); nur Rollen mit uneingeschränkter Sicht (Req 5.4); `@RolesAllowed` nennt alle Rollen (`@AlleArchivRollen`), der Endpunkt prüft die Sicht und meldet die Verweigerung (403 `NICHT_ERLAUBT`) ins Zugriffsprotokoll (Spec 01, Req 10.7) | `inhaber`, `treuhaender`, `geschaeftsstelle` |
| GET | `/mandant/funktionen` | `{finanzVerfuegbar: bool, wissenVerfuegbar: bool, steuerVerfuegbar: bool, steuerjahrExportVerfuegbar: bool, betreiberMandant: bool}` (`wissenVerfuegbar` ergänzt Spec 04, Req 22.4, Aufgabe 25.1; Steuerfunktionen und Betreiberkennzeichen gemäss aktuellem Endpunkt) | alle Rollen |

Alle Änderungen einzelner Elemente verlangen `If-Match` mit der Konfigurationsversion (Req 7.6); jede Antwort trägt
die neue Version als `ETag`. Bestehende Endpunkte: `POST/PATCH/DELETE /dokumentarten` nehmen die neuen Attribute an
und verlangen ab dieser Spec ebenfalls `If-Match` (Folgeänderung Spec 01); `PATCH /dokumente/{id}`,
`POST /dokumente/{id}/bestaetigen` und der Generator nehmen `klassifikationen: {<code>: [<wert>…]}` an und können
zusätzlich 422 `KLASSIFIKATION_UNGUELTIG` und 422 `REGEL_VERLETZT` liefern; Warnungen erscheinen in `warnungen[]` wie
`BELEGNUMMER_BEKANNT`. `GET/PATCH /mandant/einstellungen` verliert `eigene_arten` (Req 2.2).

## Verwaltungsseiten (Aufgabe 18.3)
Die Angular-Seite liegt unter `/verwaltung/dokumentarten` und nutzt den generierten API-Client. Der Route-Guard lässt
nur Benutzer mit A11 auf die Seite; ohne A11 führt er auf eine neutrale 404-Seite, ohne den gemeinsamen Rechte-Guard
zu verändern. Die Eingaben für einzelne Änderungen senden als `If-Match` den Konfigurations-`ETag` des angezeigten
Stands. Diesen setzen nur zwei Stellen: das gemeinsame Laden von Arten, Klassifikationen und Regeln (nur wenn alle drei
Listen denselben `ETag` liefern, sonst bleibt er leer und Speichern verlangt erst ein Neuladen) und die Antwort eines
eigenen Schreibaufrufs. Lesezugriffe auf Zuordnungen und Versionen übernehmen ihn nicht; ein neuerer Stand dort zeigt
die Konfliktmeldung, und Speichern endet mit dem alten `ETag` in 412 statt in einem verlorenen Update. Neuladen und
Einspielen einer Datei setzen offene Formulare bestehender Einträge auf den geladenen Stand. Nach jedem Schreibaufruf
lädt die Seite die Versionsliste neu. Bei 412 bleibt das Formular unverändert; die Meldung enthält keine
Serverdetails. Ein Änderungsgrund für die Datei mit Zeichen ausserhalb von Latin-1 wird vor dem Senden abgewiesen,
weil er als Header geht (Nachbesserung Review PR #323).

Der Feld-Editor bildet nur die unterstützten Schemaformen ab. Nicht darstellbare Zusatz-Schemas erscheinen
ausschliesslich im JSON-Editor; dort pflegt das Textfeld der Pflichtfelder auch die Einträge `zusatz.<code>`. Im
Feld-Editor wirkt «Pflicht» nur auf `pflichtfelder` (`zusatz.<code>`, geprüft beim Bestätigen); ein im Schema schon
vorhandenes `required` (geprüft schon beim Erfassen) bleibt erhalten, ein neues schreibt der Editor nicht. Die
Reihenfolge der Pflichtfelder bleibt, neue kommen ans Ende. Konfigurationsversionen zeigen Zeitstempel in
`Europe/Zurich`; der Vergleich zeigt Listen mit `code` je Eintrag, und Differenzen unter `kennungen`, `iban` oder
`uid` (auch in einem ganz neuen oder entfernten Teilbaum) zeigen keine Werte. Eine Konfigurationsdatei lässt sich erst nach erfolgreicher Prüfung
und Vergleich mit passender Basisversion einspielen. Bei 409 `KONFIGURATION_VERALTET` bleiben Datei und Grund erhalten,
die Vorschau wird verworfen und muss neu erstellt werden. Das Einspielen verlangt einen Änderungsgrund im Header
`X-Aenderungsgrund`; Auswirkungen auf Dokumente zeigt die Vorschau aus `/konfiguration/vergleichen`.

Das Backend verlangt die Gruppe `frei`, sobald ein Pflichtfeld `zusatz.*` steht; die Seite setzt sie dann beim Speichern
selbst (Checkbox sichtbar, Hinweis unter den Gruppen). Antworten von Prüfen und Vergleichen einer früher gewählten Datei
und von Zuordnungen einer früher gewählten Art werden verworfen; die Dateiauswahl ist während einer Anfrage gesperrt.
Ein 403 vom Backend zeigt bewusst die gemeinsame Meldung «nicht berechtigt» (Guard und Rechte entscheidet das Backend);
eine Weiterleitung auf die 404-Seite gibt es nur über den Guard (Nachbesserung Review PR #323).

## Eingangskorb und Artwechsel (Aufgabe 18.4)
Bei einem Wechsel einer bereits gesetzten Art sendet der Eingangskorb vor der Bestätigung ein PATCH mit der neuen Art
und den Klassifikationen der neuen Art, auch wenn sonst keine Werte geändert wurden. Das ersetzt Auslegungspunkt 4
aus PR #332; die Bestätigung verwendet die vom PATCH gelieferte Version. Nicht zugeordnete Klassifikationen bleiben
im Formular sichtbar. Ein ersetzendes Klassifikations-PATCH enthält nur Zuordnungen der gewählten Art: Nicht
zugeordnete Werte entfallen dabei, auch wenn die Art nicht gewechselt hat. Ohne Änderung wird kein solches PATCH
gesendet; die Prüfung bei der Bestätigung bleibt Aufgabe des Backends (Req 3.5).

Abweichung von Spec 01 design.md «Metadaten bearbeiten»: Zusatzwerte ausserhalb der neuen Art werden im Formular
separat angezeigt und bei einem Artwechsel nicht mitgesendet; sie bleiben nicht auf dem Dokument erhalten.

## Admin-Kommando
```
archiv mandant konfiguration exportieren <code> [<datei>]
archiv mandant konfiguration pruefen     <code> <datei>
archiv mandant konfiguration vergleichen <code> <datei>
archiv mandant konfiguration einspielen  <code> <datei> --wer <name> --grund <text> [--bestaetigt <schluessel,…>]
archiv mandant konfiguration ki-freigeben <code> --wer <name> --abnahme <verweis> [--angenommen <feld,...>]
```
Nur für den Betreiber (Weg wie `archiv mandant anlegen`, kein HTTP). Exit-Code 0 nur bei Erfolg; `pruefen` und
`vergleichen` ändern nie etwas. Ausgabe als Text, mit `--json` maschinenlesbar. Der Mandant kommt nur aus `<code>`.
Version und Protokoll tragen `wer = 'betreiber:<name>'` und den Grund.
Gespeicherte Annahmen werden derzeit von keinem Kommando ausgegeben. Bei bereits freigegebener KI oder für den
von der Stichprobe ausgenommenen privaten Mandanten wird `--angenommen` abgelehnt.

## Konfigurationsdatei
Schema `backend/src/main/resources/konfiguration/konfiguration.schema.json` (JSON Schema 2020-12). Felder mit `_`
am Anfang sind Kommentare; das Archiv ignoriert sie beim Einspielen und exportiert sie nicht (Req 6.5). Unbekannte
Felder sind ungültig. Beim Export setzt das Archiv `basisVersion` auf die aktuelle Version; der Seed hat keine.
`kiFreigegeben` stammt aus der Live-Tabelle `ki_texte` und wird in den aktuellen Versions-Snapshot und Export
übernommen. Beim Einspielen wird der Wert nur geprüft; weicht er vom Live-Wert ab, lehnt das Archiv die Datei ab und
bewahrt beim Speichern den Live-Wert (Req 6.6). Nur der Seed und `ki-freigeben` setzen ihn. Weder der
Mandantenseed noch die aktuelle Konfigurationsversion enthält `WISSENSQUELLE` (Changeset 070; ältere Versionen
bleiben unverändert); eine eingespielte Datei mit dieser Art wird mit `DOKUMENTART_ENTFALLEN` abgelehnt (Spec 04,
Req 20.8–20.9).
Die optionale Art-Eigenschaft `qr_referenz_muster` heisst in der Konfigurationsdatei `qrReferenzMuster`; sie wird wie
`belegnummer_muster` importiert, exportiert und geprüft. Sie ist kein Prompt- oder Antwortschemafeld (Spec 14, Req 8.3).

Beispiel (nur das Format; die Werte für `vhf-gsk` legt Spec 03 fest):
```json
{
  "format": 1,
  "basisVersion": 7,
  "einstellungen": { "geschaeftsjahrEnde": "12-31", "kennungen": { "uid": null, "ibans": [] } },
  "kiTexte": { "rolle": "Archivassistent für einen Schweizer Verband", "feldregeln": "", "kiFreigegeben": false },
  "klassifikationen": [
    { "code": "fachgebiet", "name": "Fachgebiet", "mehrfach": true, "kiVorschlag": true,
      "suchfilter": true, "oeffentlichFilter": true,
      "werte": [ { "code": "bad", "name": "Bad" }, { "code": "eis", "name": "Eis" } ] }
  ],
  "arten": [
    { "code": "PROTOKOLL", "name": "Protokoll", "gruppen": ["frei"],
      "pflichtfelder": ["titel", "zusatz.sitzung"], "vertraulichkeit": "INTERN",
      "aufbewahrung": { "jahre": 10, "ab": "FELD", "feld": "sitzung" }, "gesetzlichePflicht": false,
      "selbstAusgestellt": true, "kiVorschlag": true, "kiFelder": ["sitzung"],
      "zusatzSchema": { "type": "object", "properties": { "sitzung": { "type": "string", "format": "date" } },
                        "additionalProperties": false },
      "klassifikationen": [ { "code": "fachgebiet", "pflicht": false } ] },
    { "code": "BULLETIN", "name": "Bulletin", "gruppen": ["frei"],
      "pflichtfelder": ["titel", "zusatz.ausgabe", "zusatz.jahr"], "vertraulichkeit": "NORMAL",
      "aufbewahrung": { "jahre": null }, "gesetzlichePflicht": false, "selbstAusgestellt": true,
      "zusatzSchema": { "type": "object", "properties": { "ausgabe": { "type": "integer", "minimum": 1 },
                        "jahr": { "type": "integer", "minimum": 1900, "maximum": 2999 } },
                        "additionalProperties": false } }
  ],
  "regeln": [
    { "code": "ausgabe_eindeutig", "art": "BULLETIN", "typ": "EINDEUTIG", "schwere": "FEHLER",
      "parameter": { "felder": ["zusatz.ausgabe", "zusatz.jahr"] }, "meldung": "Diese Ausgabe gibt es schon" },
    { "code": "ausgabe_folge", "art": "BULLETIN", "typ": "FOLGE", "schwere": "WARNUNG",
      "parameter": { "feld": "zusatz.ausgabe", "zeitraum": { "feld": "zusatz.jahr" } }, "meldung": "Ausgabe fehlt" }
  ]
}
```

### Prüfungen in `Konfiguration.pruefen` (Auszug)
- Codes nach Muster (Arten `^[A-Z][A-Z0-9_]{1,39}$` wie heute, Klassifikationen, Werte und Feldnamen Req 3.2 und
  5.5), eindeutig, unveränderlich.
- Jede Referenz löst auf: Klassifikation einer Art, Standardwert (aktiv), Art und Felder einer Regel (Req 5.5),
  Fristfeld (Req 4.2), `fremdbeleg_art` und `ohne_zahlungsdaten_art` (Req 2.8), `ki_felder` (Felder des
  Zusatz-Schemas).
- Zusatz-Schemas und Pflichtfelder wie Spec 01, 9.5 (`ZusatzSchemaPruefer`), Muster nach Req 2.4, reservierte Felder
  nach Req 2.7, Parameternamen nach Req 8.6. Eine Konfigurationsdatei mit der entfernten Art `WISSENSQUELLE` wird
  mit Befund `DOKUMENTART_ENTFALLEN` abgelehnt (Spec 04, Req 20.9).
- Die Zusatzfeldnamen `herkunft` und `bittePruefen` sind für KI-Vorschlagsmetadaten reserviert und dürfen nicht als
  Zusatzfelder einer Dokumentart definiert werden. Die Prüfung umfasst auch an der Wurzel wirkende Kombinatoren,
  Verweise und passende `patternProperties`; Felder innerhalb verschachtelter Objekte sind nicht betroffen.
  Verwaltung und Konfigurationsdatei lehnen die reservierten Namen mit HTTP 422 `KONFIGURATION_UNGUELTIG` ab
  (geändert 30.11.2026, Entscheid Fabian).
- Mit Bestand: Gruppen einer Art und `mehrfach` einer Klassifikation sind nicht mehr änderbar, wenn das bestehende
  Werte ungültig machen würde (z. B. `mehrfach` → einfach bei Dokumenten mit zwei Werten). Ein geändertes
  Zusatz-Schema SOLL bestehende Werte (archiviert und im Eingangskorb) gültig lassen; sonst Ablehnung mit Pfad und
  Zahl der betroffenen Dokumente (Felder lassen sich ergänzen, optional machen oder über eine neue Art ablösen).
  Fristregel und `gesetzliche_pflicht` bleiben nach Spec 01, 9.10 änderbar.
- Grenzen (für Datei und jeden App-Aufruf gleich): höchstens 200 Arten, 50 Klassifikationen, 500 Werte je
  Klassifikation, 200 Regeln, 20 Belegnummer-Muster je Art, ein `qr_referenz_muster` je Art, Datei 1 MiB;
  `name` ≤ 100, `beschreibung` ≤ 1'000,
  `meldung` ≤ 300 Zeichen; KI-Texte nach «Erweiterungen» (`ki/`).

Umsetzung 17.7a (Review PR #310): `PUT /konfiguration` wertet kein `If-Match` aus; massgeblich ist nur die
`basisVersion` der Datei (Req 7.6), fehlt sie, kommt 422 mit Befund `/basisVersion` (`BASISVERSION_FEHLT`).
422 `KONFIGURATION_UNGUELTIG` trägt `befunde[]` mit `pfad`, `code`, `meldung`: Schemafehler der Datei als
JSON-Pointer (`/arten/0/code`, Code = Schlüsselwort des JSON Schemas, unbekannte Namen als `*`), Befunde der
Prüfungen gepunktet (`arten.<code>.feld`). Die Zuordnung einer Klassifikation heisst in der Datei `code`, im Domain-Modell
`klassifikation`. Eine in der Datei fehlende Klassifikation bleibt nur erhalten (inaktiv), wenn Dokumente sie tragen;
Zuordnungen von Arten aus dem Bestand auf solche Klassifikationen werden weder Pflicht noch vorbelegt. Neue Arten
werden zuerst ohne Artverweise angelegt, wegfallende Arten lösen ihre Verweise vor dem Löschen. `ki_texte.ki_freigegeben`
startet nur im Schema `m_urinet` mit `true` (Req 8.4), sonst mit `false`.

Nachbesserung 17.7a (Review PR #310, Kopf 9885408b): Abbilder ohne `kiTexte` (Versionen vor 048, Seed älterer
Releases) erhalten beim Lesen die KI-Texte aus `ki_texte` (`Konfiguration.ohneKiTexte`); Abbilder mit `kiTexte`
bleiben unverändert, damit ein späteres Ändern der Freigabe eine neue Version erzeugt. Beim Einspielen und im Diff kommt
`kiFreigegeben` immer aus `ki_texte`, nie aus der Datei (Req 8.4: nur das Admin-Kommando ändert die Freigabe).
Der Seed (`SEED`) enthält `kiTexte`; der changeSet `048-ki-texte-version` hängt bei bestehenden Mandanten mit Arten
eine Version `MIGRATION` mit den KI-Texten an, wenn das letzte Abbild keine hat. Die Summe von 24'000 Zeichen zählt
`rolle`, `feldregeln` sowie Name, Beschreibung und `kiHinweise` aller Arten mit `kiVorschlag` und Name und Beschreibung
aller Klassifikationen mit `kiVorschlag` samt Werten (auch inaktive, strenger als der tatsächliche Prompt); Befund
`kiTexte` mit Code `TEXTE_ZU_LANG`. Vor dem Löschen wegfallender Werte oder Klassifikationen setzt das Einspielen
Standardwerte, die auf sie zeigen, auf `null`; danach schreibt es die Zuordnungen der Datei. Export und `ETag` stammen
aus demselben Stand. Bei einer KI-Textänderung wird das Vorher-Abbild vor dem Schreiben gesichert und für Version,
Diff und Zugriffsprotokoll verwendet; das gilt für `PATCH /konfiguration/ki-texte` und das Einspielen einer Datei,
auch wenn die letzte gespeicherte Version noch kein `kiTexte` enthält. Der Patch antwortet bei zu langen Texten oder
fehlendem Grund mit 422 `KONFIGURATION_UNGUELTIG` samt `befunde[]`.

## Regeltypen
| Typ | Parameter | Prüfung | Wann |
| --- | --- | --- | --- |
| `PFLICHT_WENN` | `wenn: {feld, gleich}`, `dann: [feld…]` | Hat `wenn.feld` den Wert `gleich` (bei Klassifikationen: enthält), müssen alle `dann`-Felder gesetzt sein | Bestätigen, Generator, Import, Änderung |
| `EINDEUTIG` | `felder: [feld…]`, optional `ueberAlleArten` | Kein zweites bestätigtes Dokument mit gleichen Werten in allen Feldern (Req 5.1) | wie oben |
| `FOLGE` | `feld` (ganzzahlig) oder `muster: true` (Gruppe `nr` des Belegnummer-Musters), `zeitraum`: `GESCHAEFTSJAHR`, `{feld}` (ganzzahliges Jahresfeld) oder `GESAMT`, `beginn` (Standard 1), optional `ab` (Belegdatum) | Fehlende Nummern zwischen `beginn` und dem Höchstwert je Zeitraum. Mit `ab` prüft die Regel erst ab dem Geschäftsjahr von `ab`; bei `GESAMT` beginnt die Folge dann bei der kleinsten Nummer eines Belegs mit Datum ab `ab` | Lückenbericht |
| `ERWARTET` | `je: MONAT` oder `JAHR`, `datum`: `BELEGDATUM` oder ein Datumsfeld, optional `ab` (sonst ab dem ersten bestätigten Dokument der Art), `nurMonat`: `zusatz.<feld>` im Format `JJJJ-MM`, optional `gruppe` (nur `je: MONAT`): `PARTNER` oder `zusatz.<feld>` | Zeiträume bis zum letzten abgeschlossenen ohne Dokument der Art (bei `gruppe` je Gruppe) | Lückenbericht |

Grundmenge von `FOLGE` und `ERWARTET` sind die bestätigten Dokumente; der Bericht im Importlauf nach Spec 03, 4.2
zählt serverseitig zusätzlich die Dokumente dieses Laufs im Eingangskorb. Bei `FOLGE` mit `ab`
(Umsetzungsentscheid der Koordination, 31.12.2026) bestimmt das Belegdatum bei `GESAMT` nur, bei welcher Nummer die
Folge beginnt; `beginn` gilt dort nur ohne `ab`. Ab dieser Nummer zählt jede vorhandene, auch von Belegen mit älterem
oder fehlendem Datum: Ein Beleg vom Dezember, der erst im Januar eine Nummer erhält, ist keine Lücke. Gibt es noch
keinen Beleg ab `ab`, meldet die Regel nichts. Für Geschäftsjahre vor jenem von `ab` prüft sie bei jedem Zeitraum
nichts, sonst stünde eine neue Lücke auch in allen früheren Berichten. Ohne `ab` bleibt alles wie bisher.
Die `FOLGE`-Auswertung verarbeitet insgesamt höchstens 10'000 Belegnummern pro Bericht und prüft je Regel innerhalb
von `archiv.dokumentart.muster-zeitgrenze`; Belegnummern über 64 Zeichen gelten als ausserhalb des Musters. Bei
überschrittener Grenze bricht das Werkzeug ab, statt einen unvollständigen Bericht als vollständig auszugeben.

`nurMonat` schliesst Dokumente aus, deren Zusatzfeld nicht dem Format `JJJJ-MM` entspricht. Ohne `gruppe` gibt es eine
Monatsreihe je Dokumentart; mit `gruppe` eine Reihe je Partner bzw. je Wert des Zusatzfelds (Gross-/Kleinschreibung und
Leerzeichen am Rand gleich), jede ab ihrem ersten Dokument, wie in Spec 02 design.md (Aufgabe 7.1, Teil c) für den Übergang
festgelegt (Umsetzung 17.6, Nachbesserung Review PR #304: ohne `gruppe` gingen Lücken einer Person oder eines Kontos
unter, sobald eine andere den Monat abdeckte). Den Bericht sehen nur Rollen, die A3 und A4 voll sehen (Req 5.4).
`ab` setzt den Beginn auch dann, wenn schon frühere Dokumente vorliegen. `je: JAHR` ordnet die Dokumente nach dem Tag
des Bezugs dem Geschäftsjahr zu (Geschäftsjahresende der Einstellungen) und prüft nur abgeschlossene Geschäftsjahre.

Für `urinet` schreibt der Seed die Lücken aus Spec 02 design.md (`vollstaendigkeit`) als Regeln: `FOLGE` mit
`muster: true` auf `AUSGANGSRECHNUNG` (Muster `^(?<jahr>\d{4})-(?<nr>\d{3})$`, Zeitraum `GESCHAEFTSJAHR`) sowie
`ERWARTET` je Monat ohne `ab` für `LOHNABRECHNUNG` (`datum: BELEGDATUM`, `nurMonat: zusatz.periode`,
`gruppe: zusatz.person`) und `BANK` (`datum: zusatz.periode_bis`, `gruppe: PARTNER`). Spec 09, Req 12.2 ergänzt
`offerte_folge` (`OFFERTE`, `GESCHAEFTSJAHR`, `beginn: 1`, `ab: 2027-01-01`) und `lieferantenbeleg_folge`
(`LIEFERANTENBELEG`, `GESAMT`, `ab: 2027-01-01`). Für die Gesamtfolge ist keine Nummer als `beginn` festgelegt:
die kleinste Nummer eines Belegs mit Datum ab `ab` bildet den Anfang. Die bestehenden Ausgangsrechnungs-, Lohnabrechnungs- und
Bankbelegregeln bleiben unverändert. Die Muster von Offerten und Lieferantenbelegen erfassen `nr`, das Offertenmuster
zusätzlich `jahr`, wie es `FOLGE` voraussetzt. Die Belegnummer-Eindeutigkeit eigener Arten bleibt die Tabelle
`belegnummer_eigen` (Spec 01, 8.9), jetzt über `selbst_ausgestellt`.

Umsetzung 17.6 (Nachbesserung Review PR #304):
- Grundmenge von `EINDEUTIG`: Dokumente mit `bestaetigt` im Status `ARCHIVIERUNG`, `ARCHIVIERUNG_FEHLER` oder
  `ARCHIVIERT`, dazu Generator-Dokumente (`quelle = GENERATOR`) schon in `NEU`, `VERARBEITUNG` und `FEHLER`. Der
  Generator setzt `bestaetigt` bei der Annahme, archiviert aber erst im Worker; ohne diese Erweiterung kämen zwei
  gleiche Aufrufe vor dem Worker beide durch (auch «Wiederholen» kann ein Dokument in `FEHLER` noch archivieren).
  Die Erweiterung geht über die Statusliste in Req 5.1 hinaus (im PR unter «Offen für Fabian»).
- Schreibpfade (Bestätigen, Ändern, Generator, Drive-Import) nehmen je Mandant, Art, Feldern und Werten eine
  Advisory-Sperre der Transaktion, damit zwei gleichzeitige Vorgänge nicht beide durchkommen. Der Lesepfad
  (Warnungen im Eingangskorb und in der Einzelansicht) prüft ohne Sperre und lädt die Regeln einmal je Seite.
- Im Eingangskorb bündelt die Prüfung die Schlüssel aktiver `EINDEUTIG`-Regeln je Seite und ordnet die Treffer wieder
  den Dokumenten zu. Die Einzelansicht bleibt bei der bisherigen Einzelprüfung.
- Vor der Prüfung setzt das Archiv dieselben Standardwerte wie beim Speichern (Vertraulichkeit der Art, Währung `CHF`
  bei Finanzarten), damit `PFLICHT_WENN` auf diese Felder nicht am fehlenden Wert scheitert.
- `PFLICHT_WENN` vergleicht Zahlen nach Wert (`1` = `1.0`); ein leeres `dann` ist ungültig. Mehrfachwerte (`tags`,
  Klassifikationen) werden nach Codepoints sortiert verglichen, wie `collate "C"` in der Datenbank.
- Eine `EINDEUTIG`-Warnung im Lesepfad zeigt ohne ID und Werte, dass ein weiteres bestätigtes Dokument mit gleichen
  Werten existiert, auch wenn der Leser es nicht sieht. Das ist bewusst so und entspricht dem Schreibpfad (HTTP 422
  nennt dieselbe Tatsache) und Spec 01, 2.3 bei `BELEGNUMMER_BEKANNT`; Req 5.2 verlangt nur, keine IDs und Werte zu
  nennen.
- `FOLGE` mit `muster: true` nimmt das erste Belegnummer-Muster der Art mit einer Gruppe `nr`.
- Rollback auf das Vorgänger-Release: Es kennt `regeln` in der Konfigurationsversion nicht und schreibt bei einer
  Konfigurationsänderung eine Version ohne Regeln. Nach dem erneuten Wechsel gelten die Regeln erst wieder mit der
  nächsten Konfigurationsänderung (das Abbild liest sie aus der Tabelle `regel`, die erhalten bleibt); es gehen keine
  Daten verloren, und die Seed-Regeln von `urinet` haben nur Schwere `WARNUNG`.

## Data Models (`db/mandant`)
Die Tabellen und Änderungen liegen in den Changesets 037 (`konfiguration_version` und Versionsbezug),
038 (Protokollaktion), 040 (Dokumentart-Konfiguration), 042 (Fristbezüge), 045 (Klassifikationen),
046 (Regeln), 048 (KI-Texte) und 234 (`dokumentart.qr_referenz_muster`).
```
-- Changeset 040 dokumentart-konfiguration
alter table dokumentart add selbst_ausgestellt boolean not null default false,
                        add belegnummer_muster text[] not null default '{}',
                        add fremdbeleg_art text null references dokumentart(code),
                        add ohne_zahlungsdaten_art text null references dokumentart(code),
                        add ki_vorschlag boolean not null default true,
                        add ki_felder text[] not null default '{}',
                        add ki_hinweise text null,
                        add reihenfolge int not null default 0,
                        add aufbewahrung_feld text null;
-- Changeset 234: add qr_referenz_muster text null; bestehende Mandanten und Arten bleiben unverändert.
-- neuer Check für aufbewahrung_ab mit BELEGDATUM und FELD (alter Check entfernt);
-- (aufbewahrung_ab = 'FELD') = (aufbewahrung_feld is not null)
-- Changeset 048-ki-texte
ki_texte(id int pk check (id = 1), rolle text not null, feldregeln text not null, ki_freigegeben boolean not null)

-- Changeset 045-klassifikation
klassifikation(code text pk, name text not null, beschreibung text null, mehrfach boolean not null,
               ki_vorschlag boolean not null, suchfilter boolean not null, oeffentlich_filter boolean not null,
               aktiv boolean not null default true)
klassifikation_wert(klassifikation text references klassifikation(code), code text, name text not null,
                    beschreibung text null, reihenfolge int not null default 0, aktiv boolean not null default true,
                    primary key (klassifikation, code))
dokumentart_klassifikation(art text references dokumentart(code), klassifikation text references klassifikation(code),
                           pflicht boolean not null, standard_wert text null,
                           primary key (art, klassifikation),
                           foreign key (klassifikation, standard_wert) references klassifikation_wert)
dokument_klassifikation(dokument_id uuid references dokument(id), klassifikation text, wert text,
                        primary key (dokument_id, klassifikation, wert),
                        foreign key (klassifikation, wert) references klassifikation_wert)
-- Index (klassifikation, wert) für Filter und Facetten

-- Changeset 046-regel
regel(code text pk, art text null references dokumentart(code), typ text not null
      check (typ in ('PFLICHT_WENN','EINDEUTIG','FOLGE','ERWARTET')), parameter jsonb not null,
      schwere text not null check (schwere in ('FEHLER','WARNUNG')), meldung text not null,
      aktiv boolean not null default true)

-- Changeset 037-konfiguration-version
konfiguration_version(version int pk, zeit timestamptz not null, wer text not null, grund text null,
                      quelle text not null check (quelle in ('APP','DATEI','SEED','KOMMANDO','MIGRATION')),
                      inhalt jsonb not null, sha256 char(64) not null)
-- nur Einfügen: Trigger BEFORE UPDATE OR DELETE (je Zeile) und BEFORE TRUNCATE (je Anweisung), gilt auch für
-- archiv_owner; Tabelle in LiquibaseMandantDatenbank.NUR_EINFUEGEN aufnehmen (wie das Zugriffsprotokoll)
alter table dokument add konfiguration_version int null references konfiguration_version(version);

-- Changeset 038-protokoll-konfiguration
-- Check der Protokollaktionen neu mit zusätzlich KONFIGURATION_AENDERN (wie 004-protokoll-regel-aendern)
```
Die Migration (Req 9.1) weist bestehenden Dokumenten und Dokumentversionen Version 1 zu und legt den Snapshot aus
Dokumentarten und Mandanteneinstellungen an (Quelle `MIGRATION`). Soweit ein Eintrag im öffentlichen Mandantenregister
besteht, übernimmt sie daraus die Einstellungen. Bei der Erstprovisionierung ist der Mandant während der
Schema-Migration noch nicht im öffentlichen Register; Version 1 verwendet dann die dokumentierten Standardwerte.
BEFORE-INSERT-Trigger setzen bei neuen Dokumenten die aktuelle Konfigurationsversion und übernehmen sie bei einer
Dokumentversion vom Dokument. Die Trigger qualifizieren die Tabellen über das Schema der betroffenen Zeile.
Changeset 046 (`046-regel`) ergänzt die Regeln von `urinet` und legt dafür eine weitere Version mit Quelle
`MIGRATION` an.
`public.mandant.eigene_arten` bleibt als Spalte bestehen (bestehende Changesets bleiben unverändert), wird aber nicht
mehr gelesen; ein späteres Changeset kann sie entfernen.

Umsetzung 17.2 (Review PR #251): Das Abbild enthält `einstellungen` und `arten`; `zusatzSchema` steht im Abbild als
kanonischer JSON-Text (Schlüssel sortiert, kompakt), damit Migration (jsonb), Client-Text und Vergleich dieselbe Form
haben. Das Abbild der Migration und das der App sind gleich aufgebaut (Arten nach Code in Byte-Reihenfolge, leere
Listen statt `null`, `ohne Schema = {"type":"object","properties":{},"additionalProperties":false}`). Ein neuer
Mandant erhält Version 1 vom Changeset; spätere Changesets, die das Abbild ergänzen (u. a. KI-Texte), können weitere
Versionen mit Quelle `MIGRATION` anfügen. Nach dem Seed kommt die nächste Version mit Quelle `SEED`.
Änderungen an `PATCH /mandant/einstellungen` erzeugen bis 17.7 keine eigene Version; sie gehen in die nächste Version
ein (die Bindung an `If-Match` kommt mit 17.7). `basisSicherstellen()` legt für Schemas ohne Version 1 diese beim
ersten Zugriff an (Quelle `MIGRATION`). Das Zugriffsprotokoll trägt je Änderung die geänderten Pfade mit alt und neu.
Die Module `dokumentart` und `konfiguration` hängen über ihre `application`-Schichten gegenseitig voneinander ab
(bewusste Ausnahme bis 17.3, danach über einen Port für das Arten-Abbild aufzulösen).

Umsetzung 17.3: Changeset 040 ergänzt die Dokumentart-Spalten und übernimmt bei bestehenden `urinet`-Arten die
Ausstellerliste, Nummern-Muster und Umstufungsziele in das Konfigurationsabbild mit Quelle `MIGRATION`. Die
Übergangs-Seeds `dokumentarten.json` enthalten dieselben Spec-05-Attribute, damit neu provisionierte Mandanten bis
zur Ablösung des Seed-Formats in 17.7 keine abweichenden Standardwerte erhalten. Danach stammen selbst ausgestellte
Arten ausschliesslich aus `DokumentartRepository`; `public.mandant.eigene_arten` wird nur noch durch Changeset 040
gelesen. Belegnummer-Muster werden als JDK-RegEx mit höchstens 1'000 Zeichen geprüft; die Auswertungs-Zeitgrenze gilt
bei der späteren Laufzeitnutzung in 18.1 (dort mit ReDoS-Test, siehe tasks.md). Weitere Grenzen der Prüfung
(technische Obergrenzen, nicht aus den Anforderungen): höchstens 200 Arten je Konfiguration (`ANZAHL_UNGUELTIG`) und
höchstens 20 Belegnummer-Muster je Art (`MUSTER_UNGUELTIG`). Das Changeset heisst 040, weil 039 mit
`039-webseite-erfassung` (PR #253) schon vergeben ist; der Fremdbezug (`fremdbeleg_art`, `ohne_zahlungsdaten_art`)
wird in `DokumentartVerwaltung` vorab geprüft: unbekannte Zielart 422 `KONFIGURATION_UNGUELTIG`, Löschen einer Art,
auf die eine andere verweist, 409 `DOKUMENTART_IN_GEBRAUCH`. Reservierte Felder (Req 2.7): Die Prüfung liegt im Port
`ZusatzSchemaPruefer.reservierteFelderGueltig` und läuft über `DokumentartPruefung` für jeden Pfad, der Arten
speichert (Verwaltung, Seed); `Konfiguration.pruefen` bleibt rein fachlich ohne Schema-Bibliothek. `zugriff` und
`veroeffentlicht` müssen direkt unter `properties` der Wurzel stehen (nicht über patternProperties, Kombinatoren
oder `$ref`); der Standard wird typgenau geprüft (`veroeffentlicht`: JSON-`false`; `zugriff`: Text `mitglieder`
oder `vorstand`, nie `oeffentlich`). `vorstand` als Standard ist ohne Art-Code zulässig, für jede Art (Req 2.7,
Entscheid Fabian 18.11.2026, PR #290, Punkt 3); wegen Req 2.9 bindet die Prüfung den Startwert von
`VORSTANDSPROTOKOLL` im Seed `vhf-gsk` (Aufgabe 10.4, Entscheid Fabian 17.11.2026) nicht an einen Art-Code. Die
Vorbelegung der Auswahl im Eingangskorb mit dem Standard der Art belegt `eingangskorb-karte.spec.ts` (PR #301).

Umsetzung 17.4: Changeset 042 ergänzt `aufbewahrung_feld` und erweitert den Check für den Fristbezug, ohne bestehende
Arten, Dokumentfristen oder Sperren umzuschreiben. `BELEGDATUM` rechnet taggenau; ohne Belegdatum gilt der Eingangstag
in `Europe/Zurich`, auch beim Jahreswechsel und während der Sommerzeit. Alle taggenauen Bezüge verwenden
`LocalDate.plusYears`: Der 29. Februar wird im Nicht-Schaltjahr zum 28. Februar (wie bisher bei `GUELTIG_BIS`).
`Fristbezug` liefert das benannte Zusatzdatum ohne JSON-Abhängigkeit in der Domain. Das Feld steht ohne Präfix
`zusatz.` in `aufbewahrungFeld` (API) bzw. `aufbewahrung_feld` (Datenbank und Übergangs-Seed); es muss direkt unter
`properties` als `string` mit `format: date` definiert und in `pflichtfelder` als `zusatz.<feld>` enthalten sein.
Schema- und Seed-Prüfung nutzen dafür denselben Port `ZusatzSchemaPruefer`; `Konfiguration.pruefen` prüft die
fachliche Pflichtfeld-Zuordnung.

Fehlend, `null` oder leer bedeutet bei vorhandenen Dokumenten unbefristet, nicht ein Ersatzdatum. Der Eingangskorb
und die Dokumentantwort führen dann `FRISTBEZUG_FEHLT` ohne Dokumentverweis, auch nach Bestätigung oder einem
Artwechsel; andere Pflichtfelder bleiben unverändert verpflichtend. Der Generator verlangt bei neuen Dokumenten
weiter sämtliche Pflichtfelder. Ungültige, nicht leere Datumswerte ergeben `ZUSATZ_UNGUELTIG`, keinen stillen
Rückfall. Ein Wechsel der Art darf das Fristfeld leer lassen; das Entfernen eines bereits vorhandenen Pflichtwerts
derselben Art bleibt nach Spec 01, 8.3 verboten. Eine Änderung des Zusatzdatums löst dieselbe Neuberechnung wie das
Belegdatum aus: bei Pflicht oder bestehender Sperre früheres Ergebnis nur als Konflikt protokollieren, ohne beides
übernehmen. Änderungen anderer Zusatzfelder lösen keine Fristneuberechnung aus. Die bestehende Sperrpflege bleibt
unverändert; insbesondere bleiben nicht pflichtige Dokumente ohne vorhandene Sperre ungesperrt. Konfigurationsabbild
und Regelprotokoll enthalten auch den Feldnamen, nie dessen Dokumentwert.

Umsetzung 17.5 (Review PR #289): `klassifikationenUngueltig` bedeutet in Eingangskorb und Einzelabruf dasselbe: die
Klassifikationen, an denen die nächste Speicherung nach der gültigen Version scheitern würde (Req 1.7). Unbestätigt
gilt die Prüfung der Bestätigung (inaktive, gelöschte, der Art nicht zugeordnete Werte, mehrere Werte bei einer
einfachen Klassifikation); fehlende Pflicht-Werte zählen nicht, sie kommen mit der Bestätigung. Bestätigt gilt die
Prüfung der Änderung (behaltene inaktive Werte erlaubt, fehlende Pflicht-Werte zählen). Das Protokoll nennt Name und
Beschreibung einer Klassifikation mit altem und neuem Wert im Klartext; Zuordnungs-Standardwerte und Klassifikationswerte
bleiben wertefrei (Req 1.3). Werte an Dokumenten stehen nie darin. Eine Zuordnung zu einer unbekannten Art ergibt 404
`NICHT_GEFUNDEN`. Namen von Klassifikationen und Werten enthalten keine Steuerzeichen, Beschreibungen nur
Zeilenumbruch und Tabulator.

Protokoll: `KONFIGURATION_AENDERN` mit `{version, aenderungen: [{pfad, alt, neu}]}` für jede wirksame
Konfigurationsänderung, **zusätzlich** zu `REGEL_AENDERN`: Ändern sich Jahre, «ab» oder `gesetzliche_pflicht` einer Art,
schreibt das Archiv weiter `REGEL_AENDERN` nach Spec 01, 9.10 (Entscheid 10.11.2026), mit Verweis auf die Version.
Alte und neue Werte erscheinen nur für ausdrücklich freigegebene, nicht vertrauliche Pfade:
`einstellungen.geschaeftsjahrEnde`, `einstellungen.branding.primaerfarbe`,
`einstellungen.chat.aufbewahrungMonate`, `einstellungen.webseitenChat.aufbewahrungTage`,
`einstellungen.wissen.budgetTokens`, `einstellungen.wissen.lintBudgetTokens`,
`einstellungen.wissen.monatsbudgetTokens`, `einstellungen.wissen.lintZeitplan.wochentag`,
`einstellungen.wissen.lintZeitplan.stunde`, `einstellungen.stapel.leerSchwelleProzent`,
`arten.<Code>.name`, `arten.<Code>.beschreibung`, `arten.<Code>.aufbewahrung.jahre`,
`arten.<Code>.gesetzlichePflicht`, `klassifikationen.<Code>.name` und `klassifikationen.<Code>.beschreibung`.
Die Codes werden aus den geänderten Konfigurationsobjekten abgeleitet; Einstellungsnamen stammen aus dem
`Einstellungskatalog`. Jeder andere Pfad wird nur als `{pfad, aenderung: "geändert"}` protokolliert. Dazu gehören
insbesondere UID, IBANs, `einstellungen.branding.name`, KI-Texte, Klassifikationswerte, Regeln und Steuerkategorien.
Die Positivliste liegt in `Konfiguration.Aenderung.ohneWerte()`; `ZugriffKonfigurationAenderungsProtokoll` übergibt das
Merkmal an `ProtokollDetails.Aenderung`, die alte und neue Werte vor jeder Serialisierung entfernt. Unbekannte Pfade
bleiben damit ebenfalls wertefrei. `toString()` gibt Werte für nicht freigegebene Pfade nicht aus. (Entscheid Fabian
24.12.2026, Grund SR-B14-09.)

Ein Einspielen ohne fachliche Änderung erzeugt bewusst weder eine neue Version noch einen
`KONFIGURATION_AENDERN`-Eintrag; es ist keine wirksame Änderung (Req 1.3, 6.5). Eine Änderung der zugelassenen
Mail-Absender wird als `KONFIGURATION_AENDERN` protokolliert; die Aktionsangabe der Annotation und der Eintrag stimmen
überein. Protokolleinträge aus HTTP-Anfragen übernehmen die Quelladresse wie der bestehende Interceptor.

Altzeilen aus früheren Releases bleiben unverändert, weil das Zugriffsprotokoll nur anfügend ist (Aufbewahrung nach
Spec 01, 10.9). Das unveränderliche Konfigurationsabbild enthält die vollständigen Einstellungen weiterhin; dort lässt
sich die Änderung mit der protokollierten Version nachvollziehen.

Nachweise der Nachverfolgung: `KonfigurationMigrationTest` migriert zwei getrennte synthetische Mandantenschemas
mit allen echten Changesets bis 036, legt Bestand an und führt erst dann 037 aus. Dokumente, Fassungen und
Einstellungen bleiben erhalten, ihre Version verweist auf das mit gültigem SHA-256 lesbare Migrationsabbild.
Der Dokumentarten-Seed ist bereits eine JDBC-Transaktion einschliesslich des nachgelagerten Referenz-Batches;
`DokumentartSeedIdempotenzTest` belegt jetzt Abbruch nach der ersten Art sowie Abbruch im Referenz-Batch, vollständigen
Rollback, erfolgreiche Wiederholung und Unverändertheit eines zweiten Mandanten. Keine Änderung alter Changesets
und keine zusätzliche Transaktionslogik für einen bereits atomaren Schritt.

## Error Handling (neue Codes)
| Status | Code | Wann |
| --- | --- | --- |
| 422 | `KONFIGURATION_UNGUELTIG` | Datei oder Element verletzt Schema oder Prüfungen; `befunde[]` mit `pfad`, `code`, `meldung` |
| 409 | `KONFIGURATION_IN_GEBRAUCH` | Löschen eines Elements mit Dokumenten |
| 409 | `KONFIGURATION_VERALTET` | `basisVersion` ≠ aktuelle Version |
| 422 | `KLASSIFIKATION_UNGUELTIG` | Werte am Dokument passen nicht zur Art (Req 3.5) |
| 422 | `REGEL_VERLETZT` | Regel mit Schwere `FEHLER` verletzt; `regeln[]` mit `code`, `meldung` |

`FehlercodeSpecTest` vergleicht das Enum `Fehlercode` mit der Tabelle in Spec 01 design.md. Darum trägt die
Aufgabe, die einen Code einführt, ihn im selben PR in diese Tabelle ein (mit Verweis «Spec 05, Req x.y»).
Ebenso trägt die Aufgabe, die das Recht A11 erweitert, das in Spec 01, 2.6 und 2.17 im selben PR nach
(`RechtematrixSpecTest`); die Bezeichnung der Zeile A11 bleibt.

## Testing Strategy
- JUnit: `Konfiguration.pruefen` (jede Prüfung ein Fall), `RegelPruefung` für `PFLICHT_WENN` und `EINDEUTIG`,
  `RegelbasierteLueckenTest` für `FOLGE` und `ERWARTET`, `VollstaendigkeitAbfrageTest`,
  `KonfigurationsVergleich`, `Aufbewahrung` mit `BELEGDATUM` und `FELD`, `KonfigurationSeedTest` (Req 6.7),
  Rundlauf Export → Einspielen ergibt keine Version (Req 6.5), Zeichenvergleich von Prompt und Antwortschema mit und
  ohne `qr_referenz_muster` sowie Snapshot-Test der Nachbearbeitung für `urinet` (Req 8.3), Append-only der Versionen
  (Req 1.5), Quelltext-Test ohne Art-Codes von
  `urinet` (Req 2.9), Zeitgrenze der Muster zur Laufzeit (Req 2.4).
- Cucumber unter `features/konfiguration/` (`@spec-05`) mit einem synthetischen Test-Mandanten `probe-verband`
  (`src/test/resources/seed/probe-verband/konfiguration.json`, ohne Art von `urinet`), Req 9.4. Test-Seeds unter
  `src/test/resources/seed/` prüft `KonfigurationSeedTest` gegen Schema und Prüfungen, aber nicht gegen eine
  Stammdaten-Tabelle.
- Isolation: `MandantenIsolationIT` mit den Wegen nach Req 9.3.
- Umsetzung 18.5: `MandantenIsolationIT` in `MandantenIsolationTest` prüft Abbild, Versionsinhalt,
  Admin-Export, API, Suchfilter, KI-Anfragen und Lückenbericht mit getrennten Mandanten. Die Browser-Szenarien
  `mandantenisolation-pwa.feature` prüfen die sichtbaren Verwaltungslisten gegen die echte Test-API.
  `mandantenisolation.feature` ergänzt vollständige API-Abbilder und KI-Texte sowie den Ablauf des
  synthetischen `probe-verband` mit Klassifikation, EINDEUTIG-Regel, Archivierung und Fristbezug `FELD`.
  Der Multipart-Import prüft zusätzlich unbekannte und inaktive Arten, fremde Klassifikationen und
  mehrere Werte einer einfachen Klassifikation: Dokumente, Dateien, Aufträge und Ablage bleiben
  nach der Ablehnung in beiden Mandanten unverändert.
  Die Testfixture bezieht Datenquelle und OIDC-URL erst bei der Szenarioausführung; sie erzwingt
  keine Datenbank oder Anmeldung beim Start anderer Testprofile oder Kommando-Tests.
- Migration: Test mit einem Schema im Stand vor Spec 05 (Arten von `urinet` und ein Dokument mit Sperre) → nach der
  Migration gleiche Arten, Frist und Sperre, Version 1 (Req 9.1, 9.2).

## Folgeänderungen
Die Folgeänderungen bündelt Aufgabe 17.1 in einem eigenen PR. Ausnahmen, die wegen der Tests im selben PR wie der
Code kommen: Fehlercodes und A11 (siehe oben) sowie die Stammdaten-Tabelle (Aufgabe 17.7).
- **Spec 01 requirements.md:** 1.5 und 9.2 (`konfiguration.json` statt `dokumentarten.json`, Test für jeden Seed),
  2.6 und 2.17 (Umfang A11, Bezeichnung bleibt), 7.1, 7.2, 7.5, 7.9, 7.12 (Konfiguration statt fester Codes und
  Muster), 8.9 und 11.3 (`selbst_ausgestellt`), 9.1, 9.3, 9.7 (neue Attribute und Fristbezüge), Requirement 11 und
  12 (Generator und Drive-Import übergeben `klassifikationen` mit Code), 14.1 und 14.2 (Klassifikationen).
- **Spec 01 design.md:** Datenmodell `dokumentart`, `mandant.eigene_arten` (nicht mehr gelesen), Endpunkt-Tabelle
  (`If-Match` für `/dokumentarten` und `PATCH /mandant/einstellungen`, neue Endpunkte), Abschnitt «KI (`ki`)» (Texte
  und Nachbearbeitung aus der Konfiguration, Tabelle oben), Error Handling (neue Codes), Protokollaktionen
  (`KONFIGURATION_AENDERN` neben `REGEL_AENDERN`). Im selben PR wie Aufgabe 17.7: Absatz «Stammdaten der
  Dokumentarten» (massgeblich `seed/urinet/konfiguration.json`; `KonfigurationSeedTest` ersetzt `DokumentartSeedTest`,
  `StammdatenTabelle` liest die neuen Spalten) und die Stammdaten-Tabelle um die Spalten `selbst_ausgestellt`,
  `belegnummer_muster`, `fremdbeleg_art`, `ohne_zahlungsdaten_art`, `ki_vorschlag`, `ki_felder`, `reihenfolge`,
  Fristfeld und Klassifikationen; `zusatz_schema` und `ki_hinweise` stehen wie heute `zusatz_schema` nur im Seed.
  Spec 01, Aufgabe 3.2 wird ohne diese Spec umgesetzt; das Umstellen übernimmt Aufgabe 18.1 mit dem Snapshot-Test,
  damit 3.2 nicht wartet.
- **Spec 02:** 3.1 und 3.6 (`vollstaendigkeit` aus dem Lückenbericht), 4.2 und 5.2 (`vollstaendigkeit` bietet das
  Archiv nur Rollen an, die A3 und A4 uneingeschränkt sehen, Spec 05, Req 5.4; für andere Rollen fehlt das Werkzeug
  in der Liste, statt gefilterte Lücken zu liefern, die falsche Lücken zeigen könnten), 3.3, 3.4 und Requirement 7
  (über `Funktionen.finanzVerfuegbar()`), design.md `vollstaendigkeit` (Regeln statt fester Muster).
- **Spec 03:** 1.1 (`seed/vhf-gsk/konfiguration.json`), 1.2 (Fachgebiet als Klassifikation `fachgebiet`, mehrfach,
  `oeffentlich_filter`; die Reihe ist die Dokumentart, das Zusatzfeld `reihe` entfällt; Ausgabe-Nr. und Jahr bleiben
  Zusatzfelder mit Regeln `EINDEUTIG` und `FOLGE`; `zugriff` und `veroeffentlicht` als reservierte Felder), 1.3 (über
  Req 8.8), 3.2 (Ausgabe-Nr. und Jahr als `ki_felder`, Fachgebiet als Klassifikation mit KI-Vorschlag; erst nach
  Abnahme nach Req 8.4 und 8.9), 4.1 (Reihe aus dem Ordnernamen = Dokumentart, Fachgebiet als Klassifikation),
  4.2 (Lückenbericht aus `FOLGE` je Reihe und Jahr, serverseitig im Importlauf), 5.1 und 7.2 (Filter nach
  Klassifikationen mit `oeffentlich_filter`, Req 8.6), 8.2 (der Vollexport enthält je Dokument die Klassifikationen
  mit Code und Name und die Konfigurationsversion sowie die aktuelle Konfigurationsdatei und alle Versionen);
  design.md: Stammdaten-Tabelle für `vhf-gsk` analog Spec 01, öffentlicher Filter unverändert; Aufgaben 10.2
  (Seed), 10.4 (Felder je Art aus Aufgabe 18.4), 11.2 und 11.5 (Filter nach Klassifikationen), 12.2 (Vollexport),
  12.3 (`MandantenIsolationIT`).
- **Spec 04:** Req 20.8–20.9 entfernt `WISSENSQUELLE` als Dokumentart und den gemeinsamen Seed; Konfigurationen, die
  die Art noch enthalten, werden mit `DOKUMENTART_ENTFALLEN` abgelehnt. Die bisherigen Kriterien 1.1–1.6 und 5.1
  gelten gemäss Req 20.8 für markierte Dokumente statt für eine Dokumentart; Aufgabe 13.2.
- **Steering:** structure.md «Belegnummern» (Werte von `urinet`, gepflegt in der Konfiguration; Ausgangsrechnung
  als `^(?<jahr>\d{4})-(?<nr>\d{3})$`), Modul
  `konfiguration/`, `seed/<code>/konfiguration.json`, `features/konfiguration/`; tech.md Spec-Tags `@spec-01` bis
  `@spec-05`; product.md ohne Änderung.
- **docs/umsetzungsplan.md:** Zeile für Spec 05 (Wellen 17–18, nach Gate Phase 1, spätestens vor Welle 10;
  im PR dieser Spec nachgetragen).

## Open Points
- Entschieden (Fabian, 16.12.2026): Der begrenzte Probelauf nach 8.10–8.13 gilt als Ausnahme vor der KI-Freigabe, mit
  Admin-Kommando, 20–30 Dokumenten, Frist und getrenntem Abnahmenachweis wie oben.
- Rechte der Geschäftsstelle für A11 bleiben der Entscheid aus Spec 03, 3.5.
- Nachtrag Spec 06 (18.11.2026): Der Abschnitt `einstellungen` des Abbilds wächst um weitere Einstellungen je Mandant (`branding`, `chat`, `webseitenChat`, `wissen`), mit Katalog, Grenzen, Bestätigung riskanter Änderungen und `GET/PATCH /mandant/einstellungen` nach Spec 06, Requirement 1 und 2; Versionen, `If-Match`, Konfigurationsdatei und Protokoll bleiben die Mechanik dieser Spec (keine zweite). Benutzer und Rollen gehören nicht zur Konfiguration (Spec 06, Requirement 3 und 4).
