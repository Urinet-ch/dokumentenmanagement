# Requirements Document: 14 QR-Rechnung

## Einleitung

Diese Spec erweitert das Auslesen des Swiss QR Codes (Spec 01, Requirement 7.11). Heute liest das Archiv den ersten
Swiss QR Code eines Belegs und übernimmt IBAN, Betrag, Währung, Referenz und Zahlungsempfänger mit Sicherheit 1.0 vor
den Werten der KI. Ob die Werte gültig sind, prüft es nicht; die Rechnungsinformationen des Rechnungsstellers
(Syntax S1 von Swico), den Zahlungspflichtigen und weitere Codes auf demselben Beleg wertet es nicht aus.

Ziel: Mehr Felder eines Belegs kommen deterministisch aus dem Code statt aus dem Sprachmodell (Belegnummer,
Belegdatum, Fälligkeit, UID, Partner bei eigenen Rechnungen), ungültige oder manipulierte Codes gelten nicht mehr als
sicher, und dieselbe Rechnung aus zwei Quellen wird über Konto, Referenz und Belegdatum als Dublette erkannt.

Grundlage ist der Auftrag von Fabian vom 17.12.2026. Fachliche Grundlagen sind die Schweizer Implementation Guidelines
QR-Rechnung (IG) Version 2.3, gültig seit 22.11.2025, und Version 2.4, gültig ab 14.11.2026, sowie die
Syntaxdefinition der Rechnungsinformationen von Swico (S1), Version 1.2. Die Entscheide E-QR1 bis E-QR6 stehen in
`design.md`, Abschnitt «Entscheide»; Fabian hat sie am 17.12.2026 entschieden.

Abgrenzung: Das Archiv markiert nie eine Rechnung als bezahlt und liest keinen Zahlstatus aus dem Code. Der KI-Aufruf
bleibt bestehen (Art, Titel, Vertraulichkeit, Tags und alle Felder ohne Code kommen weiter aus dem Modell); Prompt und
Modell von Gate 0 bleiben unverändert. Bestätigte Dokumente und bestehende Vorschläge ändert diese Spec nicht. Die
MWST-Angaben der Rechnungsinformationen übernimmt das Archiv nicht (Steuerunterlagen bleiben Spec 11). eBill ist nicht
Teil dieser Spec.

Die Kriterien folgen EARS auf Deutsch. Vorgesehene Cucumber-Szenarien liegen unter
`backend/src/test/resources/features/ki/` in eigenen Feature-Dateien mit `@spec-14` und den Kriterien-Tags `@req-x.y`;
Domain-Logik wird zusätzlich mit JUnit ohne Quarkus geprüft. Testbelege sind synthetisch (Spec 01, Req 0.10).
Ausnahmen verwenden «Nachweis: manuell [Fabian]», «Nachweis: Dokument» oder «Nachweis: JUnit» wie in Spec 01.
`[offen: …]` kennzeichnet eine ausstehende Klärung.

## Glossar

- **Swiss QR Code**: QR-Code des Zahlteils einer QR-Rechnung nach IG (Spec 01, Glossar).
- **Konto**: IBAN oder QR-IBAN des Zahlungsempfängers im Code.
- **QR-IBAN**: IBAN mit Instituts-Identifikation (Stellen 5 bis 9) von 30000 bis 31999; nur mit QR-Referenz zulässig.
- **QR-Referenz (QRR)**: 27-stellige Referenz mit Prüfziffer Modulo 10 rekursiv.
- **Creditor Reference (SCOR)**: Referenz nach ISO 11649, beginnt mit `RF`.
- **Rechnungsinformationen**: Feld «StrdBkgInf» des Codes; mit Präfix `//S1/` nach der Syntax von Swico.
- **Gültiger Code**: Swiss QR Code, der alle Prüfungen nach 1.1 besteht.
- **Eigener Beleg**: Beleg, dessen Konto zu den Kennungen des Mandanten gehört (Spec 01, 7.5; Spec 05, 2.3).

---

### Requirement 1: Swiss QR Code prüfen

**User Story:** Als Inhaber möchte ich, dass nur geprüfte Werte aus dem QR-Code als sicher gelten, damit ein falsch
gelesener oder manipulierter Code keinen Vorschlag verfälscht.

#### Acceptance Criteria

1. WENN das Archiv einen Swiss QR Code liest, DANN SOLL es prüfen: Kopf (`SPC`, Version `02xx`, Codierung `1`,
   Trailer `EPD`), Konto (Land `CH` oder `LI`, 21 Stellen, Prüfziffer nach ISO 13616), Währung (`CHF` oder `EUR`),
   Betrag (Format wie bisher nach Spec 01, 7.11) und die Referenz passend zum Konto: QR-IBAN nur mit QRR und gültiger
   Prüfziffer, sonst SCOR mit gültiger Prüfziffer nach ISO 11649 oder `NON` ohne Referenz. Nachweis: JUnit
   (`QrPruefungTest` mit gültigen und je einem verletzten Merkmal).
2. WENN ein Code alle Prüfungen besteht, DANN SOLL das Archiv seine Werte wie bisher mit Sicherheit 1.0 vor den Werten
   der KI verwenden (Spec 01, 7.11).
3. FALLS ein Code eine Prüfung nicht besteht, DANN SOLL das Archiv für jedes betroffene Feld den Wert der KI behalten
   und den Wert des Codes nur vorschlagen, wenn die KI für dieses Feld keinen Wert hat. In beiden Fällen SOLL das Feld
   Sicherheit 0 tragen und im Eingangskorb als «bitte prüfen» mit Grund markiert sein. Das Konto des Codes SOLL das
   Archiv weder für die Bestimmung des Ausstellers (Spec 01, 7.5 und 7.12), den Partnerabgleich (Spec 01, 7.4), die
   Auswahl der Korrekturbeispiele (Spec 01, 7.9) noch für Requirement 5 verwenden. Das gilt für alle Felder des Codes,
   nicht nur für das fehlerhafte (E-QR1 = A).
4. Das Archiv SOLL Codes mit Adresstyp `S` und `K` lesen; der Adresstyp `K` allein macht einen Code nicht ungültig,
   weil der Bestand Rechnungen von vor dem 22.11.2025 enthält. Nachweis: JUnit.
5. FALLS ein Code mehr als 997 Zeichen hat oder ein verwendetes Feld die Länge nach IG überschreitet, DANN SOLL das
   Archiv ihn als ungültig behandeln, ohne ihn weiter zu zerlegen. Nachweis: JUnit.
6. FALLS ein Code ungültig ist, DANN SOLL das Archiv seine Werte nicht in den Prompt geben; ein gültiger Code geht
   unverändert wie bisher in den Prompt (Spec 01, 7.1). Nachweis: JUnit (`ErfassungPromptTest`).
7. FALLS ein Beleg nur ungültige Codes trägt, DANN SOLL das Archiv den Zahlteil trotzdem als vorhanden behandeln: Die
   Umstufung einer Art ohne Zahlungsdaten (Regel E2, Spec 01, design.md «KI»; `ohne_zahlungsdaten_art`) und die
   Umstufung wegen eines fremden Kontos (Spec 01, 7.12) SOLLEN unterbleiben, und die vorgeschlagene Art SOLL als
   «bitte prüfen» markiert sein. Den Aussteller SOLLEN in diesem Fall nur die Kennungen des Mandanten im Text
   bestimmen. Nachweis: JUnit (`VorschlagNachbearbeitungTest`).

### Requirement 2: Rechnungsinformationen nach Swico S1

**User Story:** Als Inhaber möchte ich, dass Rechnungsnummer, Rechnungsdatum und Zahlungsfrist aus dem QR-Code
übernommen werden, damit ich sie im Eingangskorb nicht nachprüfen muss und offene Rechnungen eine verlässliche
Fälligkeit haben.

#### Acceptance Criteria

1. WO ein gültiger Code Rechnungsinformationen mit Präfix `//S1/` trägt, SOLL das Archiv sie nach der Syntaxdefinition
   von Swico zerlegen und dabei die Maskierungen `\/` und `\\` beachten. Nachweis: JUnit (`RechnungsinformationenTest`
   mit den Beispielen der Syntaxdefinition).
2. Das Archiv SOLL aus den Rechnungsinformationen übernehmen und vor die Werte der KI stellen: `/10/` als Belegnummer,
   `/11/` als Belegdatum, `/30/` als UID des Rechnungsstellers (`CHE-123.456.789`, nur mit gültiger Prüfziffer nach
   eCH-0097) und als Fälligkeit das Belegdatum aus `/11/` plus die Tage der Kondition mit 0 % Skonto aus `/40/`.
3. FALLS `/11/` fehlt oder kein gültiges Datum ist oder `/40/` keine Kondition mit 0 % Skonto enthält, DANN SOLL das
   Archiv keine Fälligkeit aus den Rechnungsinformationen ableiten; der Wert der KI bleibt. Nachweis: JUnit.
4. Belegnummer aus `/10/` und Belegdatum aus `/11/` SOLLEN Sicherheit 1.0 tragen, wenn der Wert auch im Volltext steht
   (beim Datum in einer der üblichen Schreibweisen), sonst höchstens 0.7 (E-QR2 = A). Die Fälligkeit SOLL die
   Sicherheit des Belegdatums tragen, aus dem sie berechnet ist. Die UID SOLL bei gültiger Prüfziffer Sicherheit 1.0
   tragen. Nachweis: JUnit.
5. Das Archiv SOLL die Tags `/20/`, `/31/`, `/32/` und `/33/` nicht übernehmen und nicht speichern. Nachweis: JUnit.
6. FALLS die Rechnungsinformationen nicht mit `//S1/` beginnen oder ein Tag ungültig ist, DANN SOLL das Archiv nur
   dieses Tag beziehungsweise den ganzen Block übergehen, ohne Fehlversuch und ohne den Code ungültig zu machen.
   Nachweis: JUnit.
7. Die Regeln zu Belegnummer-Mustern (Spec 01, 7.5 und 7.12) SOLLEN für eine Belegnummer aus `/10/` unverändert gelten;
   ein Fremdbeleg mit einer Nummer im Muster des Mandanten wird nicht umgestuft.
8. WENN die UID aus `/30/` zu den Kennungen des Mandanten gehört, DANN SOLL sie wie eine eigene UID im Briefkopf zählen
   (Spec 01, 7.5); bei fremden Belegen SOLL sie in den Partnerabgleich (Spec 01, 7.4) eingehen.
9. FALLS ein gültiger Code den Betrag 0.00 trägt (Mitteilung, nicht zur Zahlung bestimmt), DANN SOLL das Archiv den
   Betrag wie bisher übernehmen, aber keine Fälligkeit aus den Rechnungsinformationen ableiten; für Requirement 5 gilt
   der Code als Code ohne Betrag. Nachweis: JUnit.

### Requirement 3: Zahlungspflichtiger bei eigenen Rechnungen

**User Story:** Als Inhaber möchte ich, dass bei meinen eigenen Rechnungen der Kunde aus dem QR-Code als Partner
vorgeschlagen wird, damit Einnahmen sicher dem richtigen Kunden zugeordnet sind.

#### Acceptance Criteria

1. WENN ein gültiger Code zu einem eigenen Beleg gehört und einen Zahlungspflichtigen trägt, DANN SOLL das Archiv
   dessen Namen mit Sicherheit 1.0 als Partner vorschlagen und nach Spec 01, 7.4 mit den Kontakten abgleichen. Hat der
   Name genau 70 Zeichen, kann er abgeschnitten sein und SOLL höchstens Sicherheit 0.7 tragen.
2. Bei fremden Belegen SOLL das Archiv den Zahlungspflichtigen nicht als Partner verwenden. Nachweis: JUnit.
3. Das Archiv SOLL die Adresse des Zahlungspflichtigen weder speichern noch protokollieren; ausser dem Namen nach 3.1
   verlässt sie den Lesevorgang nicht. Nachweis: JUnit.

### Requirement 4: Mehrere Codes auf einem Beleg

**User Story:** Als Inhaber möchte ich bei Belegen mit mehreren Zahlteilen gewarnt werden, damit kein falscher Betrag
als sicher übernommen wird.

#### Acceptance Criteria

1. Das Archiv SOLL alle Swiss QR Codes auf den gerenderten Seiten lesen; Codes mit gleichem Inhalt zählen einmal.
   Nachweis: JUnit.
2. FALLS ein Beleg mehrere unterschiedliche Codes trägt, DANN SOLL das Archiv die Werte des massgebenden Codes
   (design.md «Ablauf») vorschlagen, Betrag und Referenz als «bitte prüfen» markieren und im Eingangskorb die Anzahl
   der Codes nennen (E-QR6 = A).
3. Die bestehende Frist für Rendern und Lesen (Spec 01, design.md «KI») SOLL weiter gelten; reicht sie nicht für alle
   Seiten, gilt, was bis dahin gelesen ist, ohne Fehlversuch. Nachweis: JUnit (`KiVorschlagHandlerFristTest`).

### Requirement 5: Fachliche Dubletten über Konto und Referenz

**User Story:** Als Inhaber möchte ich, dass dieselbe Rechnung aus E-Mail und Scan als Dublette erkannt wird, auch wenn
die Belegnummer fehlt oder unterschiedlich gelesen wurde.

Dieses Requirement ergänzt Spec 09, 11.2 um eine Regel; Spec 09, 11.4 bis 11.10 gelten unverändert.

#### Acceptance Criteria

1. WENN zwei Dokumente desselben Mandanten dieselbe Art haben und gültige Codes mit gleichem Konto und gleicher
   Referenz vom Typ QRR oder SCOR tragen und 5.5 nicht zutrifft, DANN SOLL das Archiv eine Dublette mit der Regel
   `QR_KONTO_REFERENZ` anlegen: Stufe `SICHER`, wenn beide Codes einen Betrag tragen, Betrag und Währung gleich sind
   und zusätzlich das Belegdatum oder die Belegnummer beider Dokumente vorhanden und gleich ist; sonst höchstens
   `WAHRSCHEINLICH`, insbesondere wenn ein Code keinen Betrag trägt.
2. Das Archiv SOLL Codes mit Referenztyp `NON` und ungültige Codes für diese Regel nie verwenden. Nachweis: JUnit.
3. Dokumente verschiedener Art mit gleichem Konto und gleicher Referenz (zum Beispiel Rechnung und Mahnung) SOLLEN über
   diese Regel nicht als Dublette gelten. Nachweis: JUnit.
4. Das Archiv SOLL auch über diese Regel nie selbst ein Dokument verwerfen (tech.md, Regel 13). Nachweis: Dokument.
5. FALLS beide Dokumente ein Belegdatum tragen und diese verschieden sind, DANN SOLL das Archiv über diese Regel keine
   Dublette anlegen, ausser die Belegnummern sind vorhanden und gleich (dann `WAHRSCHEINLICH`). Wiederkehrende
   Rechnungen (Miete, Abonnement, Akonto, Einzahlungsschein ohne Betrag) verwenden oft jedes Mal dieselbe Referenz;
   eine Dublette der Stufe `SICHER` würde ihre Bestätigung blockieren (Spec 09, 11.10).

### Requirement 6: Herkunft im Eingangskorb

**User Story:** Als Inhaber möchte ich sehen, welche Werte aus dem QR-Code stammen und warum ein Code nicht geprüft
werden konnte, damit ich gezielt kontrolliere.

#### Acceptance Criteria

1. Der Eingangskorb SOLL Felder, deren Wert aus einem gültigen Code oder seinen Rechnungsinformationen stammt, mit
   «aus QR-Rechnung» kennzeichnen, als Text und für Screenreader lesbar, nicht nur über Farbe.
2. WENN ein Code ungültig ist, DANN SOLL der Eingangskorb einen Hinweis mit verständlichem Grund nach design.md
   «Gründe» zeigen, ohne IBAN oder Referenz im Hinweistext zu wiederholen.
3. Die Benutzeranleitung (`frontend/public/anleitung/eingangskorb.md`) SOLL die Kennzeichnung und die Hinweise
   erklären. Nachweis: Dokument.

### Requirement 7: Grenzen, Datenschutz und Nachweis

**User Story:** Als Inhaber möchte ich, dass die Erweiterung keine Daten preisgibt und das Ergebnis von Gate 0 nicht
verschlechtert.

#### Acceptance Criteria

1. Logs und Kennzahlen SOLLEN nur Dokument-ID, Anzahl Codes und den Code des Prüfergebnisses enthalten, nie Konto,
   Betrag, Referenz, Namen oder Rechnungsinformationen. Nachweis: JUnit.
2. Werte aus dem Code SOLLEN nur in neue KI-Vorschläge eingehen; ein bestätigtes Dokument und ein bestehender
   Vorschlag bleiben unverändert, und das Archiv setzt aus dem Code nie einen Zahlstatus.
3. Die Prüfungen SOLLEN als eigene Funktionen in `ki/domain` umgesetzt sein (E-QR3 = A); ZXing bleibt die einzige Bibliothek zum Lesen der
   Codes. Nachweis: Dokument.
4. Nach der Umsetzung und vor dem Deploy SOLL ein Golden-Lauf mit frischem Prüfteil zeigen, dass Gate 0 weiter erfüllt ist (mindestens 18 von 20
   zurückgehaltenen Belegen richtig, höchstens 1 Fehler unter den sicheren Feldern). Nachweis: manuell [Fabian].
5. Der Generator für synthetische Golden-Belege (`tools/golden_synth/`) SOLL Belege mit Rechnungsinformationen S1,
   mit zwei Codes, mit Adresstyp `K` und mit ungültiger Prüfziffer erzeugen können. Nachweis: Dokument (Tests unter
   `tools/golden_synth/tests/`).

### Requirement 8: Eigene Rechnungsnummer in der QR-Referenz

**User Story:** Als Inhaber möchte ich, dass bei meinen eigenen Rechnungen die Rechnungsnummer aus der QR-Referenz
bestätigt wird, damit eine eingescannte Kopie sicher der richtigen Rechnung zugeordnet ist.

Dieses Requirement wird nach dem Entscheid E-QR5 umgesetzt (E-QR4 = A). Die geprüfte Regel gilt für Rechnungen eines
Jahres; Welle 47 hängt nicht davon ab.

#### Acceptance Criteria

1. WO für eine eigene Art in der Konfiguration des Mandanten ein `qr_referenz_muster` gesetzt ist (Spec 05), SOLL das
   Archiv bei eigenen Belegen mit gültiger QRR die ersten 26 Referenzstellen mit dem Muster auswerten und die aus den
   Gruppen `jahr` und `nr` gebildete Belegnummer mit dem Vorschlag vergleichen. Bei Übereinstimmung trägt die
   vorgeschlagene Belegnummer Sicherheit 1.0; bei Abweichung wird sie als «bitte prüfen» markiert und ihre Sicherheit
   liegt unter der Prüfschwelle. Das Archiv ersetzt die vorgeschlagene Belegnummer nie. Ein fehlendes oder nicht
   passendes Muster ändert den Vorschlag nicht. Ein Widerspruch zwischen QRR und Belegnummer aus S1 markiert die
   Belegnummer ebenfalls als «bitte prüfen».
2. Der Wert von `qr_referenz_muster` für den Mandanten `urinet` SOLL der Regel entsprechen, mit der
   `rechnung_gen.py` die QR-Referenz aus der Rechnungsnummer bildet: QRR-Stellen 1 bis 19 sind `0`, Stellen 20 bis 23
   das vierstellige Jahr, Stellen 24 bis 26 die dreistellige laufende Nummer und Stelle 27 die Prüfziffer. Das Muster
   lautet `^0{19}(?<jahr>20\d{2})(?<nr>\d{3})$`. Die Regel ist an eigenen Rechnungen eines Jahres geprüft; eine
   Rechnung über mehrere Jahre ist damit nicht belegt. Nachweis: Dokument.
3. Das Archiv SOLL `qr_referenz_muster` nur mit der Zeitgrenze `archiv.dokumentart.muster-zeitgrenze` auswerten; ein
   Muster, das sie überschreitet, gilt als «trifft nicht zu» und wird protokolliert (wie Spec 01, 7.9). Nachweis: JUnit
   (`VorschlagNachbearbeitungTest`).
