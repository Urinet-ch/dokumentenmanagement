# Design Document: 14 QR-Rechnung

## Status und Umfang

Spec vom 17.12.2026 nach Fabians Auftrag vom selben Tag. Freigegeben mit dem Merge von #1491 durch Fabian am
17.12.2026. Die Wellen 47 und 48 setzen die Anforderungen um; E-QR1 bis E-QR6 sind entschieden (Abschnitt
«Entscheide»).

Ziel: Der Swiss QR Code wird geprüft und vollständiger ausgewertet. Was der Code sicher liefert, kommt nicht mehr aus
dem Sprachmodell; was er nicht sicher liefert, gilt nicht mehr als sicher.

## Bestandsaufnahme

| Baustein | Bestand vor Welle 47 | Stand heute |
| --- | --- | --- |
| Lesen | `ki/adapter/out/qr/ZxingQrLeser.java`: rendert Seiten (Spec 01, design.md «KI»), liest mit ZXing (`GenericMultipleBarcodeReader`, zwei Binarisierer, halbe Grösse als Rückfall) und gab den **ersten** Code mit Kopf `SPC` zurück. | Der Leser sammelt alle verschiedenen Codes in Seitenreihenfolge und wählt den ersten gültigen, sonst den ersten (Requirement 4). |
| Zerlegen | `ki/domain/QrDaten.java`: las Zeilen 3 (Konto), 5 (Name), 18 (Betrag), 19 (Währung), 27 (Referenztyp), 28 (Referenz); mindestens 31 Zeilen; Betrag mit Formatprüfung (`betragUngueltig`). Konto, Referenz, Version, Codierung und Trailer wurden nicht geprüft; Zahlungspflichtiger und Rechnungsinformationen wurden nicht gelesen. | `QrDaten.parse` nutzt `QrPruefung` für Kopf, Feldlängen, Konto, Referenz und Betrag; gültige S1-Rechnungsinformationen werden zusätzlich gelesen (Requirements 1–2). |
| Prompt | `ErfassungPrompt.qr(…)`: IBAN, Betrag, Währung, Referenz und Zahlungsempfänger einzeilig im Prompt. | Diese Werte gehen weiterhin nur bei einem gültigen Code in den Prompt; ungültige Codes werden ausgelassen (1.6). |
| Nachbearbeitung | `ki/domain/VorschlagNachbearbeitung.java`: Werte des Codes mit Sicherheit 1.0; Zahlungsempfänger nur bei fremden Belegen als Partner; Konto des Mandanten macht ihn zum Aussteller, fremdes Konto schliesst ihn aus und stuft eigene Arten nach `fremdbeleg_art` um (Grund `QR`); Regel E2 (Lieferantenbeleg ohne QR → Quittung); Regel A1 (Belegnummer ohne Muster höchstens 0.7). | S1-Werte, Zahlungspflichtiger bei eigenen Belegen, Hinweise bei ungültigen oder mehreren Codes sowie der Vergleich der QRR werden in der beschriebenen Reihenfolge verarbeitet. |
| Herkunft | `Vorschlag.herkunft` (Map Feld → Herkunft), zunächst nur `DATEINAME` (`DateinamenAbgleich`). Das Frontend zeigte die Herkunft im Eingangskorb nicht an. | `QR` und `QR_S1` kennzeichnen die Herkunft; das Frontend zeigt Herkunft und Prüfhinweise an (Requirement 6). |
| Dubletten | `dokument/application/DublettenPruefung.java`: Regeln `ART_BELEGNUMMER_PARTNER` (SICHER), `PARTNER_DATUM_BETRAG` (WAHRSCHEINLICH), `SIMHASH_5WORT_SHINGLE` (MOEGLICH). | Die Regel `QR_KONTO_REFERENZ` vergleicht gültige QRR- und SCOR-Codes derselben Dokumentart (Requirement 5). |
| Speicher Finanzdaten | `dokument_finanz.qr_referenz` und `konto` stammen beim Bestätigen aus der Eingabe. Das Konto des Codes lag im Vorschlag als `partnerIban` nur bei fremden Belegen vor. | Gültige Codewerte für die Dublettenprüfung stehen im Vorschlag unter `qrCode`; die Finanzfelder bleiben davon getrennt. |
| Testbelege | `tools/golden_synth/`: Lieferantenrechnungen mit QR (QR-IBAN mit QRR, ohne Betrag), eigene Rechnungen mit QR; erfundene Institutsnummern mit gültiger Prüfsumme. Keine Rechnungsinformationen S1. | Der optionale Prüfsatz enthält nun S1, mehrere Codes, Adresstyp `K`, eine ungültige Referenz-Prüfziffer und einen Zahlungspflichtigen bei einer eigenen Rechnung (7.5). |

## Leitentscheide und Begründung

- **Deterministisch vor KI, aber nur geprüft.** Ein Wert aus dem Code ersetzt den Wert der KI nur, wenn der Code die
  Prüfungen besteht. Ein ungültiger Code ist ein Hinweis auf einen Lesefehler oder eine Manipulation; ihn als sicher zu
  behandeln wäre schlechter als die KI.
- **Prompt und Modell bleiben.** Gate 0 hat Prompt und Modell belegt. Die Erweiterung wirkt in der Nachbearbeitung nach
  der Antwort; nur ein ungültiger Code fällt aus dem Prompt. Der Golden-Lauf in 47.11 bestätigt, dass Gate 0 hält.
- **KI rechnet nicht.** Die Fälligkeit ist Datumsrechnung in der Domain (Belegdatum plus Tage), kein Modellwert.
- **Domain ohne Framework.** Prüfziffern und Zerlegung sind reine Funktionen in `ki/domain` (tech.md, Regel 12).

## Datenstruktur des Swiss QR Codes

Zeilen ab 0 gezählt, getrennt durch `CR LF` oder `LF` (IG, Kapitel 4.2.2). Nur die Felder dieser Tabelle werden
gelesen.

| Zeile | Feld | Verwendung | Länge nach IG |
| --- | --- | --- | --- |
| 0 | QRType | muss `SPC` sein | 3 |
| 1 | Version | muss mit `02` beginnen | 4 |
| 2 | Coding | muss `1` sein | 1 |
| 3 | IBAN | Konto (1.1) | 21 |
| 4 | Adresstyp Zahlungsempfänger | `S` oder `K` (1.4) | 1 |
| 5 | Name Zahlungsempfänger | Partner bei fremden Belegen (wie heute) | 70 |
| 18 | Betrag | wie heute | 12 |
| 19 | Währung | `CHF` oder `EUR` | 3 |
| 20 | Adresstyp Zahlungspflichtiger | leer, `S` oder `K` | 1 |
| 21 | Name Zahlungspflichtiger | Partner bei eigenen Belegen (3.1) | 70 |
| 27 | Referenztyp | `QRR`, `SCOR` oder `NON` | 4 |
| 28 | Referenz | QRR 27, SCOR 5 bis 25 | 27 |
| 30 | Trailer | muss `EPD` sein | 3 |
| 31 | Rechnungsinformationen | optional, S1 (Requirement 2) | 140 (mit Zeile 29 zusammen) |

Die Zeilen 22 bis 26 (Adresse des Zahlungspflichtigen) werden nicht gelesen (3.3). Der ganze Code hat höchstens 997
Zeichen (1.5).

## Prüfungen (`QrPruefung`, `ki/domain`)

Reine Funktion `pruefen(String payload) → QrErgebnis`; `QrErgebnis` trägt die zerlegten Werte, `gueltig` und bei einem
Fehler den ersten Grund aus «Gründe».

- **Konto:** Leerzeichen entfernen, Grossbuchstaben; Land `CH` oder `LI`, 21 Zeichen; Prüfziffer nach ISO 13616 (erste
  vier Zeichen ans Ende, Buchstaben `A` = 10 bis `Z` = 35, Rest modulo 97 gleich 1).
- **QR-IBAN:** Stellen 5 bis 9 (Instituts-Identifikation) von 30000 bis 31999.
- **QRR:** 27 Ziffern; Prüfziffer Modulo 10 rekursiv mit der Tabelle `0 9 4 6 8 2 7 1 3 5`: Übertrag beginnt bei 0,
  je Ziffer `uebertrag = tabelle[(uebertrag + ziffer) % 10]`; Prüfziffer ist `(10 - uebertrag) % 10` über die ersten
  26 Ziffern und muss der 27. Ziffer entsprechen.
- **SCOR:** `RF`, zwei Prüfziffern, 1 bis 21 Zeichen `A` bis `Z` und `0` bis `9`; Prüfung wie beim Konto (ISO 11649).
- **Kombination:** QR-IBAN verlangt `QRR`; eine andere IBAN verlangt `SCOR` oder `NON`; `NON` verlangt eine leere
  Referenz.
- **Betrag:** unverändert aus `QrDaten` (Format, kein Exponent).
- **UID aus `/30/`:** 9 Ziffern; Prüfziffer nach eCH-0097 (Gewichte 5, 4, 3, 2, 7, 6, 5, 4 auf die ersten acht
  Ziffern, `11 - (Summe modulo 11)`, Ergebnis 11 wird 0, Ergebnis 10 ist ungültig). Eine ungültige UID macht nur das
  Tag ungültig (2.6), nicht den Code.

## Rechnungsinformationen S1 (`Rechnungsinformationen`, `ki/domain`)

Zerlegung nach der Syntaxdefinition von Swico, Version 1.2: Präfix `//S1`, danach Paare aus Tag `/nn/` und Wert; `\/`
und `\\` sind Maskierungen im Wert. Ein unbekanntes Tag wird übergangen.

| Tag | Inhalt | Übernahme |
| --- | --- | --- |
| `/10/` | Rechnungsnummer | Belegnummer (Sicherheit nach E-QR2) |
| `/11/` | Belegdatum `JJMMTT` (20JJ) | Belegdatum, Bezugsdatum der Konditionen |
| `/20/` | Kundenreferenz | nicht übernommen (2.5) |
| `/30/` | UID ohne `CHE`, 9 Ziffern | UID des Rechnungsstellers (2.2, 2.8) |
| `/31/` bis `/33/` | MWST-Datum, -Sätze, Einfuhrsteuer | nicht übernommen (2.5) |
| `/40/` | Konditionen `Skonto:Tage`, mehrere mit `;` | Fälligkeit = Belegdatum + Tage des Eintrags mit Skonto `0` (2.2, 2.3) |

Eine Kondition über 3650 Tage in `/40/` wird übergangen (Requirement 2.6, `Rechnungsinformationen.java`).

Beispiel aus der Syntaxdefinition: `//S1/10/10201409/11/190512/20/1400.000-53/30/106017086/31/180508/32/7.7/40/2:10;0:30`
ergibt Belegnummer `10201409`, Belegdatum 12.05.2019, UID `CHE-106.017.086` und Fälligkeit 11.06.2019.

## Ablauf im Auftrag `KI_VORSCHLAG`

1. Rendern wie heute; `ZxingQrLeser` liefert alle unterschiedlichen Payloads mit Kopf `SPC` in Seitenreihenfolge
   (4.1), innerhalb der bestehenden Frist (4.3).
2. `QrPruefung` je Payload. Der erste gültige Code ist der **massgebende Code**; gibt es keinen gültigen, ist der erste
   ungültige massgebend und nur Hinweis (1.3).
3. Prompt: Werte des massgebenden Codes nur, wenn er gültig ist (1.6); sonst «keiner gefunden» wie ohne Code.
4. Antwort des Modells, danach `VorschlagNachbearbeitung` wie heute mit dem massgebenden gültigen Code. Ist der
   massgebende Code ungültig, erhält sie ihn als eigenen Zustand «Zahlteil vorhanden, Werte nicht verwendbar», nicht als
   «kein Code»: Die Umstufungen E2 und `QR` unterbleiben, die Art ist «bitte prüfen», den Aussteller bestimmen nur die
   Kennungen im Text (1.7). Ohne diesen Zustand würde E2 eine Lieferantenrechnung ohne gelesene IBAN und Fälligkeit zur
   Quittung umstufen.
5. Neue Schritte in der Nachbearbeitung, in dieser Reihenfolge:
   - Rechnungsinformationen S1: Belegnummer, Belegdatum, UID, Fälligkeit (Requirement 2; keine Fälligkeit bei Betrag
     0.00), danach erst die bestehenden
     Muster-Regeln (2.7) und die Ausstellerprüfung mit der UID (2.8).
   - Eigener Beleg: Name des Zahlungspflichtigen als Partner (Requirement 3).
   - Mehrere unterschiedliche Codes: nach E-QR6 (4.2).
   - Ungültiger Code: Der Wert der KI bleibt; nur wo sie keinen hat, erscheint der Wert des Codes; beides mit
     Sicherheit 0. Umfang nach E-QR1 (1.3).
   - `herkunft` je übernommenem Feld `QR` (Werte des Codes) oder `QR_S1` (Rechnungsinformationen).
6. Partnerabgleich (Spec 01, 7.4) mit Name, UID und Konto wie heute.

## Datenmodell

Kein neues Changeset für die Requirements 1 bis 4 und 6: Im Vorschlag (`dokument.ki_vorschlag`, JSON) enthält `qr`
den Prüfhinweis (`gueltig`, `grund`, `anzahl`) und `qrCode` die Werte des gültigen massgebenden Codes (`konto`,
`referenztyp`, `referenz`, `betrag`, `waehrung`). Die Adresse des Zahlungspflichtigen gehört nicht dazu; nur sein
Name kann bei einem eigenen Beleg als Partner vorgeschlagen werden (3.3).

Umsetzung 47.3: Das Objekt `qr` entsteht nur bei einem ungültigen massgebenden Code und trägt `gueltig`, `grund` (Name
des ersten Mangels) und `anzahl`; ein gültiger Code lässt den Vorschlag unverändert. Konto, Referenztyp und Referenz
kommen mit 47.8 und 47.9 dazu, wo sie gebraucht werden. `QrDaten.parse` zerlegt nicht mehr selbst, sondern nutzt
`QrPruefung` (eine Zerlegung); `betragUngueltig` gilt unabhängig vom ersten Mangel.

Umsetzung 47.6: `ZxingQrLeser` liest alle Seiten und sammelt die verschiedenen Payloads in Seitenreihenfolge
(derselbe Text zählt einmal). Massgebend ist der erste gültige Code, sonst der erste; `QrDaten.anzahl` trägt die Zahl
der verschiedenen Codes. Bei `anzahl > 1` und gültigem Code setzt die Nachbearbeitung `qr` mit `gueltig=true`,
`grund=QR_MEHRERE` und `anzahl` und die Sicherheit von Betrag und QR-Referenz auf 0 («bitte prüfen»). Mit genau einem
Code bleibt der Vorschlag unverändert. Der Leser prüft die Restfrist zwischen den Seiten; bei Abbruch ist die Anzahl
eine Untergrenze. Im Bildweg mit mehreren Seiten steht ihm höchstens die Hälfte der nach dem grauen Rendern
verbleibenden Zeit zur Verfügung, damit Zeit für das Seitenbild bleibt. Eine laufende Seite wird jeweils fertig
gelesen; das Speicherverhalten bleibt.

Requirement 5 vergleicht Konto und Referenz zweier Dokumente, dazu Betrag und Währung des Codes sowie Belegdatum und
Belegnummer des Dokuments. Gleiches Konto und gleiche Referenz allein bedeuten nicht dieselbe Rechnung (5.5). Die Stufen:

| Belegdatum | Belegnummer | Betrag und Währung | Stufe |
| --- | --- | --- | --- |
| gleich | beliebig | in beiden Codes vorhanden und gleich | `SICHER` |
| auf einer Seite leer | vorhanden und gleich | in beiden Codes vorhanden und gleich | `SICHER` |
| gleich oder auf einer Seite leer | alle übrigen Fälle | alle übrigen Fälle | `WAHRSCHEINLICH` |
| verschieden | vorhanden und gleich | beliebig | `WAHRSCHEINLICH` |
| verschieden | alle übrigen Fälle | beliebig | keine Dublette über diese Regel |

Die übrigen Regeln aus Spec 09 gelten unverändert.

Umsetzung 47.8: Konto und Referenz kommen aus dem gültigen, massgebenden Code im Vorschlag (`ki_vorschlag.qrCode`), nie
aus `dokument_finanz.konto` oder `qr_referenz`; diese Felder stammen aus der Eingabe und sind an keinen geprüften Code
gebunden. Das Objekt `qrCode` entsteht nur bei einem gültigen Code und trägt `konto`, `referenztyp`, `referenz` (bei
`NON` nicht vorhanden), `betrag` (Zeichenkette) und `waehrung`; `qr` bleibt wie in 47.3 ungültigen Codes vorbehalten.
Der Vorschlag bleibt auch bei bestätigten und archivierten Dokumenten erhalten, deshalb genügt er: kein Changeset
(die Nummer 233 bleibt frei) und keine Spalte `qr_konto`. «Massgebend» ist bis 47.6 der erste gültige Code.
Dokumente ohne `qrCode` nehmen an der Regel nicht teil. `PanacheDublettenRepository` liest die Werte mit
`DublettenRepository.Dokument.qr()`; Konto und Referenz erscheinen in keinem Log und in keinem `toString`.
`qrCode` bleibt im gespeicherten Vorschlag und wird in den Vorschlagsantworten nicht ausgegeben.
Die Regel prüft zuerst `ART_BELEGNUMMER_PARTNER`; ein `SICHER`-Treffer der QR-Regel hat Vorrang vor
`PARTNER_DATUM_BETRAG`, ein übriger Treffer folgt danach und vor dem SimHash.

Requirement 8 ergänzt die Konfiguration einer Art (Spec 05) um `qr_referenz_muster`: regulärer Ausdruck über die 26
Ziffern der QRR ohne Prüfziffer, mit den benannten Gruppen `jahr` und `nr` wie `belegnummer_muster` (structure.md,
Belegnummern). Die Belegnummer wird aus `jahr` und `nr` im Format der Art gebildet.

Umsetzung 48.1 ergänzt `dokumentart.qr_referenz_muster` mit Changeset 234 (nullable, rückwärtskompatibel); bestehende
Mandanten behalten den Wert `null`. Die Konfigurationsdatei, das Seed-Schema und der Import/Export führen das Feld mit.
Nur die Art `AUSGANGSRECHNUNG` im Seed von `urinet` erhält das Muster. Der Wert für einen bestehenden Mandanten der
Stufe B wird nach dem Deploy über die Konfigurationsdatei eingespielt.

`VorschlagNachbearbeitung` prüft das Muster nur für eine als selbst ausgestellt erkannte Art, einen eigenen Beleg und
einen gültigen QRR-Code. Die Auswertung gilt der QRR ohne Prüfziffer und verwendet dieselbe CPU-Zeitgrenze wie
Belegnummer-Muster. Der Vergleich folgt auf die S1-Übernahme: Die vorgeschlagene Nummer bleibt unverändert; eine
Übereinstimmung der Gruppen `jahr` und `nr` mit einem Belegnummer-Muster der Art setzt die Sicherheit auf 1.0.
Ein Widerspruch senkt sie unter die Prüfschwelle, auch wenn S1 dieselbe
abweichende Nummer geliefert hat. Fehlendes oder nicht passendes Muster ändert den Vorschlag nicht. Das neue Feld
geht weder in den Prompt noch ins Antwortschema ein; Req 8.3 prüft, dass beide Zeichen für Zeichen unverändert
bleiben.

## Gründe

Code, Bedeutung und Text im Eingangskorb (6.2). Der Text nennt nie Konto oder Referenz.

| Grund | Text im Eingangskorb |
| --- | --- |
| `QR_KOPF` | «Der QR-Code entspricht nicht dem Aufbau einer QR-Rechnung.» |
| `QR_LAENGE` | «Der QR-Code ist zu lang oder ein Feld ist zu lang.» |
| `QR_KONTO` | «Die IBAN im QR-Code ist ungültig.» |
| `QR_WAEHRUNG` | «Die Währung im QR-Code ist weder CHF noch EUR.» |
| `QR_REFERENZTYP` | «Referenzart und Konto im QR-Code passen nicht zusammen.» |
| `QR_REFERENZ` | «Die Prüfziffer der Referenz im QR-Code stimmt nicht.» |
| `QR_BETRAG` | «Der Betrag im QR-Code hat ein ungültiges Format.» |
| `QR_MEHRERE` | «Der Beleg enthält {n} verschiedene QR-Codes.» |

Hinweistext zu jedem Grund: «Bitte die markierten Werte mit dem Beleg vergleichen.» Die Texte stehen in
`texte.de-CH.ts`; neue Fehlercodes der API gibt es nicht.

## Oberfläche

Eingangskorb, Detail eines Dokuments: Neben jedem Feld mit `herkunft` `QR` oder `QR_S1` eine Pille «aus QR-Rechnung»
(Baustein Pille, `docs/oberflaeche/README.md`), mit zugänglichem Namen. Bei einem ungültigen Code oder mehreren Codes
ein Hinweis (Baustein Hinweis) oberhalb der Felder mit dem Text aus «Gründe». Keine neue Seite, kein neues Recht.

## Sicherheit und Bedrohungsmodell

- Der Code ist fremder Inhalt (Angreifer A5 im Bedrohungsmodell). Länge des Codes und der Felder wird vor dem Zerlegen
  geprüft (1.5); Zerlegung ohne reguläre Ausdrücke mit Rückverfolgung; Werte gehen nur einzeilig und gekürzt in den
  Prompt (bestehend).
- Der zugehörige Missbrauchsfall erhält eine Nummer in `docs/sicherheit/bedrohungsmodell.md` (Aufgabe 47.3), knapp wie
  die übrigen Einträge. Kein Wert aus einem Code gelangt ohne Bestätigung durch einen Menschen ins Archiv.
- Keine neue Vertrauensgrenze, kein neuer Eingangskanal, kein neuer Empfänger von Daten.

## Datenschutz

Im KI-Vorschlag werden QR-Prüfstatus, Anzahl und die gültigen QR-Werte gespeichert. Die Adresse des
Zahlungspflichtigen und die MWST-Angaben werden nicht gespeichert. Logs nur mit Dokument-ID, Anzahl und Grund (7.1).

## Teststrategie

- JUnit ohne Quarkus: `QrPruefungTest` (Prüfziffern mit Beispielen der IG und ISO 11649; je Grund ein Gegenbeispiel;
  Adresstyp `K`; Länge), `RechnungsinformationenTest` (Beispiele der Syntaxdefinition, Maskierung, UID-Prüfziffer nach
  eCH-0097, unbekanntes Tag, fehlende Kondition 0 %), `VorschlagNachbearbeitungTest` (Reihenfolge der Schritte,
  Muster-Regeln mit `/10/`, Zahlungspflichtiger nur bei eigenen Belegen, E-QR1, E-QR2, E-QR6; ungültiger Code: Wert der
  KI vorhanden und leer, Lieferantenbeleg ohne IBAN und Fälligkeit bleibt, eigene Kennung im Text),
  `DublettenPruefungTest` (jede Zeile der Stufentabelle, zwei Monatsrechnungen mit gleicher Referenz und gleichem
  Betrag, `NON`, verschiedene Art).
- Cucumber gegen WireMock mit synthetischen Belegen aus `tools/golden_synth/`: `features/ki/qr-rechnung.feature`
  (`@spec-14`) deckt unter anderem S1, ungültige Prüfziffer, mehrere Codes, Zahlungspflichtigen und Dubletten ab;
  `features/ki/qr-rechnungsnummer.feature` prüft Requirement 8.
- Browser (Cucumber.js und Playwright), `features/ki/qr-eingangskorb-pwa.feature`: Pille und Hinweis im Eingangskorb
  (6.1, 6.2).
- Golden-Lauf manuell nach der Umsetzung (7.4); im Repo stehen nur die Zahlen des Ergebnisses.

## Nachgeführte Folgeänderungen

- Spec 01, design.md «KI» und «Umsetzung (Aufgabe 3.2)»: QR-Prüfung und mehrere Codes (`QrDaten`, `QrPruefung`,
  `ZxingQrLeser`).
- Spec 09, design.md «Fachliche Dubletten»: Regel `QR_KONTO_REFERENZ`.
- Spec 05, design.md und Konfigurationsschema: `qr_referenz_muster`.
- `docs/sicherheit/bedrohungsmodell.md`: Missbrauchsfall MF-45.
- `frontend/public/anleitung/eingangskorb.md` und Hilfe-Katalog.
- `docs/umsetzungsplan.md`: Spec-14-Eintrag.

## Abgelehnte Optionen

- **KI-Aufruf bei vollständigem Code auslassen:** Art, Titel, Vertraulichkeit und Tags liefert der Code nicht; zwei
  Wege der Erfassung würden Gate 0 und die Korrekturbeispiele aufteilen.
- **MWST aus `/32/` übernehmen:** gehört zu den Steuerunterlagen (Spec 11) und braucht dort eine eigene Prüfung.
- **SwissBERT oder ein eigener Klassifizierer:** Lizenz CC BY-NC 4.0 (SwissBERT) bzw. kein Mehrwert gegenüber dem
  deterministischen Lesen; nicht Teil dieser Spec.
- **eBill:** anderer Kanal, nicht im Auftrag.

## Entscheide

Entscheide Fabian vom 17.12.2026: E-QR1 bis E-QR4 und E-QR6 jeweils Option A; E-QR5 ist nachstehend dokumentiert.
Optionen und Empfehlungen bleiben zur Begründung stehen.

| Entscheid | Ergebnis | Nachgeführte Kriterien |
| --- | --- | --- |
| E-QR1 | A: ganzer Code unsicher | 1.3 |
| E-QR2 | A: Sicherheit 1.0 nur mit Fundstelle im Volltext | 2.4, auch für Belegdatum und Fälligkeit |
| E-QR3 | A: eigene Prüfungen in `ki/domain` | 7.3 |
| E-QR4 | A: Requirement 8 umsetzen; die Regel aus E-QR5 liegt vor | 8.1 |
| E-QR5 | Fabian, 17.12.2026: QRR-Stellen 1–19 immer `0`, Stellen 20–23 vierstelliges Jahr, 24–26 dreistellige laufende Nummer, 27 Prüfziffer; für `urinet` `^0{19}(?<jahr>20\d{2})(?<nr>\d{3})$`. An eigenen Rechnungen eines Jahres geprüft; daraus folgt keine Aussage über Rechnungen über mehrere Jahre. | 8.1–8.3 |
| E-QR6 | A: massgebender Code, Betrag und Referenz «bitte prüfen» | 4.2 |

Zusätzlich aus dem Review zu #1491 nachgeführt: 2.9 neu (Betrag 0.00), 3.1 (Name mit 70 Zeichen), 7.4 (Golden-Lauf vor
dem Deploy, frischer Prüfteil).

**E-QR1: Was gilt bei einem ungültigen Code?** (1.3)
- A: Der ganze Code gilt als unsicher; für alle seine Felder gilt 1.3 (Wert der KI zuerst, Sicherheit 0), Hinweis mit
  Grund.
- B: Nur die betroffenen Felder sind unsicher (zum Beispiel falsche Prüfziffer der Referenz: Betrag bleibt sicher).
- **Empfehlung: A.** Ein Code mit falscher Prüfziffer ist entweder falsch gelesen oder präpariert; beides spricht gegen
  jeden seiner Werte. A ist einfacher zu prüfen und zu erklären.

**E-QR2: Wie sicher ist die Belegnummer aus `/10/`?** (2.4)
- A: Sicherheit 1.0, wenn die Nummer auch im Volltext steht; sonst höchstens 0.7 wie Regel A1.
- B: Immer höchstens 0.7 (Regel A1 unverändert).
- C: Immer 1.0.
- **Empfehlung: A.** Die Nummer kommt vom Rechnungssteller; steht sie auch auf dem Beleg, ist ein Fehler sehr
  unwahrscheinlich. Ohne Fundstelle bleibt die bewährte Regel A1 aus Gate 0.

**E-QR3: Eigene Prüfungen oder Bibliothek?** (7.3)
- A: Eigene Prüfungen in `ki/domain` (rund 150 Zeilen, vollständig mit JUnit geprüft).
- B: Decoder einer Bibliothek (zum Beispiel SwissQRBill für Java), Lizenz und Abhängigkeiten vorher prüfen.
- **Empfehlung: A.** Die Regeln sind klein und genau beschrieben; die Domain bleibt ohne Abhängigkeit, und ZXing liest
  wie bisher.

**E-QR4: Requirement 8 (Rechnungsnummer in der QR-Referenz) umsetzen?**
- A: Ja, als Welle 48 nach E-QR5.
- B: Nein, Requirement 8 entfällt.
- **Empfehlung: A**, sofern `rechnung_gen.py` die Rechnungsnummer eindeutig in der QRR ablegt; sonst B.

**E-QR5: Regel für `urinet`** (8.2)
- Fabian, 17.12.2026, an eigenen Rechnungen geprüft: Stellen 1 bis 19 sind immer `0`, Stellen 20 bis 23 das
  vierstellige Jahr, Stellen 24 bis 26 die dreistellige laufende Nummer, Stelle 27 die Prüfziffer. Das Muster über die
  ersten 26 Stellen ist `^0{19}(?<jahr>20\d{2})(?<nr>\d{3})$`.
- Einschränkung: geprüft sind Rechnungen eines Jahres; die Regel ist nicht für Rechnungen über mehrere Jahre
  nachgewiesen.

**E-QR6: Was gilt bei mehreren unterschiedlichen Codes?** (4.2)
- A: Werte des massgebenden Codes vorschlagen; Betrag und Referenz «bitte prüfen», Hinweis mit Anzahl.
- B: Keinen Code übernehmen; nur Hinweis mit Anzahl.
- **Empfehlung: A.** Konto, Währung und Zahlungsempfänger sind bei mehreren Zahlteilen derselben Rechnung meist
  gleich; nur Betrag und Referenz unterscheiden sich.

## Verweise

- SIX: Schweizer Implementation Guidelines QR-Rechnung, Version 2.3 (gültig seit 22.11.2025) und 2.4 (gültig ab
  14.11.2026), mit Änderungsdokument 2.3.
- Swico: Syntaxdefinition der Rechnungsinformationen (S1) bei der QR-Rechnung, Version 1.2 vom 23.11.2018.
- ISO 13616 (IBAN), ISO 11649 (Creditor Reference), eCH-0097 (UID).
- Spec 01, Requirement 7 und design.md «KI»; Spec 05, Requirement 2; Spec 09, Requirement 11.
