# Oberfläche vereinfachen (Auftrag Fabian 29.11.2026)

Auftrag: Die Oberfläche zeigt zu viel auf einmal. Nur zeigen, was nötig ist; Hilfetexte hinter ein Info-Symbol;
Varianten bündeln (Segmente, «Weitere», Menü), statt alles auf der Seite auszubreiten. Die Funktion ändert sich nicht.

Stand der Aufnahme: `origin/main` vom 29.11.2026 (cb2a1c3), aus den Templates, `texte.de-CH.ts`, den Specs, den
Browser-Szenarien und Bildschirmfotos der Szenarien (Attrappen, nur synthetische Daten).

## Regeln für die Umsetzung

1. **Sichtbar bleibt**, was eine Anforderung sichtbar verlangt, dazu Pflichthinweise, Fehlermeldungen, Rückfragen
   vor dem Löschen oder einer gefährlichen Aktion und Hinweise zum Rechtsstatus (Aufbewahrung, Vertraulichkeit,
   Personendaten, Cloud-Regel). Zustandsangaben («noch keinem Kontakt zugeordnet», «n Treffer») sind keine Hilfetexte.
2. **Hinter das Info-Symbol** (`app-info`, Baustein «Info» in `docs/oberflaeche/README.md`) kommen nur reine
   Bedienhilfen: Formatangaben, Erklärungen, was ein Feld oder Abschnitt tut. Der Text bleibt im DOM, das Feld
   verweist weiter mit `aria-describedby` darauf.
3. **`app-info` steht nie in einem `<label>`**, sonst gehört der Knopf zum Namen des Felds.
4. **Tests werden nicht abgeschwächt.** Ein Szenario, das einen Hilfetext prüft, öffnet zuerst das Info-Symbol.
   Bereiche, die nur umgeschaltet werden (Segment), bleiben im DOM (`hidden`), damit Negativprüfungen nicht
   falsch grün werden; Schritte wählen zuerst den Bereich.
5. **Anleitung** (`frontend/public/anleitung/`) wird im selben PR nachgeführt, wenn sich ein Bedienweg ändert
   (Spec 07, 7.5).
6. Berührt eine Vereinfachung eine Anforderung, wird sie nicht umgesetzt und steht unten unter «Noch offen», bis
   Fabian entscheidet.
7. **Bestehende Prüfungen gehen vor.** Zählt ein Test die Knöpfe einer Karte oder verlangt er sie alle deaktiviert,
   kommt dort kein Info-Symbol hin; der Text bleibt sichtbar.

## Bestandsaufnahme je Seite

Spalte «PR»: Bereich des PRs «[Claude] UI <Bereich> vereinfachen»; «–» heisst bewusst unverändert, «später» heisst
Vorschlag ohne PR in dieser Runde.

PRs dieser Runde (29.11.2026): Basis #788 (Baustein «Info», diese Aufnahme), Suche #792, Dokument #793,
Mein Konto #794, Dokumentarten #791, Chat #795, Bestand #797, Kontakte und Benutzer #799, Wissen (Zeitplan-Hinweis).
Die Bereichs-PRs bauen auf #788 auf.

### Rahmen und Start

| Seite | Ist | Vorschlag | Begründung | PR |
| --- | --- | --- | --- | --- |
| Kopfzeile, Seitenleiste (`app.html`) | Suche, «Hilfe», Benutzerelement; Menü in drei Gruppen mit Zählern | unverändert | Schon knapp; durch Spec 06, 11.2 und den Leitfaden («Seiten ändern den Rahmen nicht») festgelegt | – |
| Übersicht (`start/`) | Gruss, Untertitel, Kacheln mit Beschreibung je Bereich | unverändert | Die Kacheltexte stützen die Einführung (Spec 07, 1.2, 2.1) | – |
| Hilfe (`hilfe/`) | Seite, Leiste, Anleitungstext | unverändert | Vollständig durch Spec 07 festgelegt | – |

### Archiv

| Seite | Ist | Vorschlag | Begründung | PR |
| --- | --- | --- | --- | --- |
| Eingangskorb, Liste | Seitenkopf mit Einleitung, Zähler, Karten | unverändert | Kurz; Zähler ist Zustand | – |
| Eingangskorb, Karte | Vorschlag als Kacheln, bis zu 7 Warnhinweise, 4 Aktionen, Formular mit bis zu 15 Feldern; Hilfetexte nur «Name oder Ort eingeben …» (Partnersuche) und «Pflicht, höchstens 1000 Zeichen» (Verwerfen) | nur den Hilfetext der Partnersuche hinter das Info-Symbol; Warnungen, Rückfragen und Aktionen bleiben | Warnungen sind Pflicht (PDF/A, Frist, Belegnummer, Regeln: Spec 01, 9.8; Spec 05, 5.2). Der Vermerk beim Grund ist der einzige Pflichtvermerk des Felds. #777 (Dubletten im Eingangskorb) ändert Karte, Komponente und Tests: darum erst nach dessen Merge, eine Zeile im Template und der Import von `Info` | später (nach #777) |
| Erfassen, Dateien | Einleitung, Ablagefläche, Liste, Haken «als ein Dokument» mit Hinweis | unverändert | Haken und Hinweis verlangt Spec 01, 3.5; die Einleitung ist ein Satz | – |
| Erfassen, Handy | Kamera, Warteschlange mit Zählern und Zusatz «wird auch offline gehalten», Rückfrage zu fremden Aufnahmen | unverändert | Zähler, «wartet», «Nicht hochgeladen» und die Rückfrage sind Pflicht (Spec 01, 4.4, 4.10, 4.11); der Zusatz ist vier Wörter lang, ein Info-Symbol dafür vereinfacht nichts | – |
| Suche | Suchfeld mit Hinweis, Umschalter «Volltext» mit zwei Sätzen, 11 Filter (unter 960 px eingeklappt) mit zwei Formathinweisen, Karte «Wissen», Treffer | vier Hilfetexte hinter das Info-Symbol; Hinweise aus den `<label>` nehmen | Die Hinweise erklären nur Umfang und Format (Spec 01, 14.1, 14.7 verlangen das Verhalten, nicht den Satz). «Nur im Volltext gesucht», «Die besten Treffer», Auszug und Vertraulichkeit bleiben (Spec 02, 2.7; Spec 01, 14.4, 14.5) | Suche |
| Dokument | Kopf mit Status und bis zu 3 Aktionen, Vorschau mit Download-Hinweis, Metadaten, Aufbewahrung, Versionen mit Hinweis, Wissen | Download- und Versionenhinweis hinter das Info-Symbol; im Bearbeiten-Formular der Tags-Hinweis; Wissensquelle-Aktion im Menü «Weitere» | Aufbewahrung, Sperre, Frist-Warnung und Regelwarnungen sind Rechtsstatus (Spec 01, 9.8; Spec 05, 5.2). Die Wissensquelle-Aktion bleibt erhalten (Spec 04, 20.1; Entscheid Fabian 29.11.2026) | Dokument |
| Chat | Einleitung, Gesprächsliste, Modus-Segment, Verlauf mit Quellen und Bewertung, Eingabe mit Tastenhinweis | Tastenhinweis hinter das Info-Symbol | Quellen, Modus und Bewertung sind Pflicht (Spec 02, 4.1, 15.1; Spec 04, 21.4). Der Datenschutzsatz der Bewertung bleibt (Spec 02, 15.9) | Chat |
| Chat-Auswertung | Filter, Kennzahlen, Verteilung, schlechte Antworten, Export mit Schwärzungshinweis | unverändert | Schwärzung, Klartext-Warnung und Step-up sind Pflicht (Spec 02, 15.7, 15.8) | – |
| Trennblätter | Einleitung, Tabelle der Arten mit Hinweis, Ordner-Deckblätter mit Hinweis, Summenhinweis, Druckhinweis | Hinweise zu Trennblättern, Ordnern und Summe hinter das Info-Symbol; Einleitung ohne die Doppelung | Spec 09, 6.3 verlangt den Farbpapier-Hinweis im PDF, nicht auf der Seite; kein Szenario prüft die Texte. Der Druckhinweis bleibt sichtbar (wie gedruckt wird, entscheidet über die Erkennung) | Bestand |

### Bestand

| Seite | Ist | Vorschlag | Begründung | PR |
| --- | --- | --- | --- | --- |
| Kontakte, Liste | Einleitung, Suche mit Hinweis, Segment, Filter (eingeklappt), Tabelle mit 6 Spalten | Suchhinweis hinter das Info-Symbol, ebenso der Hinweis zur Zielsuche im Dialog «Zusammenführen» | Segment und Filter verlangt Spec 01, 17.2; Kennzeichen und Herkunft 17.3 | Kontakte und Benutzer |
| Kontakt, Detail | Stammdaten, höchstens 3 Aktionen, Dokumente, Dialoge | unverändert; kein Menü | Drei Aktionen brauchen kein Menü; die Dialogtexte sind Pflicht (Spec 01, 17.8, 17.9, 17.17) | – |
| Wissen, Übersicht | Einleitung, Filter, Karte «Wissensquellen» zwischen Filter und Treffern, Seitenliste | unverändert; Segment «Seiten / Wissensquellen» abgelehnt (Entscheid Fabian 29.11.2026) | Die Liste der Wissensquellen verlangt Spec 04, 20.10 in der Wissensbasis. Die Einleitung der Karte bleibt sichtbar: Ein Test verlangt, dass die Karte ohne Recht A16 keinen Knopf enthält (Regel 7) | – |
| Wissen, Seite | Angaben, Text, Verweise, Versionen | unverändert | Alle Angaben zählt Spec 04, 16.2 auf | – |
| Wissensentwürfe | je Änderung sechs Abschnitte, auch leere («Keine») | siehe «Noch offen» | Spec 04, 16.3 verlangt alle Teile je Änderung | – |
| Wissen, Import und Einstellungen | Cloud-Hinweis, Budgets, Zeitplan mit Formathinweis, Export | Formathinweis zum Zeitplan hinter das Info-Symbol | Der Cloud-Hinweis ist Pflicht und steht vor dem Exportknopf (Spec 04, 19.24, 19.25, 19.28); «Leer lassen für den konfigurierten Startwert.» gilt für alle Felder und bleibt | Wissen |
| Importe | Einleitung mit Formatangaben, Grenze 5 MiB, Vollexport-Haken mit Hinweis, Läufe; Lauf mit Zuordnung, Zählern, Vorschau, Rückfrage | Grenze und Profilhinweis hinter das Info-Symbol | Zähler und Rückfrage sind Pflicht (Spec 01, 13.3, 13.6, 13.7); der Vollexport-Hinweis warnt vor Datenverlust und bleibt | Bestand |
| Jahresexport | lange Einleitung, Jahr mit Hinweis, Block «Inhalt des ZIP», Liste der Exporte | Jahreshinweis hinter das Info-Symbol; «Inhalt des ZIP» einklappen | «Download bis …» und Fehlerart bleiben (Spec 02, 7.2); der Inhalt des ZIP steht auch in der Anleitung | Bestand |

### Verwaltung

| Seite | Ist | Vorschlag | Begründung | PR |
| --- | --- | --- | --- | --- |
| Dokumentarten | eine Seite mit fünf Abschnitten untereinander (Dokumentarten, Klassifikationen, Regeln, Versionen, Konfigurationsdatei) und Sprungmarken; Formular der Dokumentart mit rund 25 Feldern und 5 Formathinweisen | Segment statt Sprungmarken: ein Abschnitt sichtbar; Formathinweise und Abschnittseinleitungen hinter das Info-Symbol | Grösster Gewinn: Die Seite schrumpft von fünf Bildschirmen auf einen. Aufbewahrung, «GeBüV» und der Hinweis zu freien Gruppen bleiben (Spec 05, 7.3; design «Gruppen») | Dokumentarten |
| Einstellungen | Hinweis «nur lesen», Gruppen mit Karten je Wert (Beschreibung, aktueller Wert, Standard, Grenzen), Verlauf unter allem | Beschreibung je Wert hinter das Info-Symbol; Segment «Einstellungen / Verlauf» (Entscheid Fabian 29.11.2026) | Werte, Grenzen und «Wirksam ab» bleiben sichtbar (Spec 06, 8.7); Spec 06 (Design) nennt den Hilfetext im Info-Baustein | Einstellungen (#804) |
| Benutzer | Einladeformular dauerhaft offen, Liste, Anträge, Rechte je Rolle; Detail mit drei Aktionskarten | Suchhinweis hinter das Info-Symbol; Rest siehe «Noch offen» | Token-Hinweis, Rollenkonflikt und alle Dialogtexte sind Pflicht (Spec 06, 4.5, 4.13, 8.4). Der Profilhinweis bleibt sichtbar: Er nennt eine Folge des Speicherns (Bestätigung an die neue, Nachricht an die alte Adresse) | Kontakte und Benutzer |
| API-Tokens | Tabelle mit 7 Spalten, Ablaufdatum-Feld bei jedem Token | «Ablaufdatum ändern» und «Widerrufen» im Zeilenmenü (Entscheid Fabian 29.11.2026) | Warnhinweise bleiben sichtbar (Spec 01, design «API-Tokens»); die zwei Szenarien öffnen das Menü, die Rechte-Negativprüfung verlangt, dass Menü und Einträge fehlen | API-Tokens (#805) |
| Zugriffsprotokoll | Filter, Tabelle, darunter Benutzerverzeichnis | unverändert; Segment «Einträge / Benutzerverzeichnis» abgelehnt (Entscheid Fabian 29.11.2026) | Filter nach Zeitraum, Benutzer und Dokument verlangt Spec 01, 10.5; das Verzeichnis 10.10 | – |
| Quellen | je Quelle Karte mit Zählern, «Bearbeiten», Geheimnisfeld mit Hinweis, zwei Laufknöpfen, Tabelle der Läufe mit 10 Spalten | Hinweis zum Geheimnis hinter das Info-Symbol; Geheimnisfeld erst nach «Geheimnis ändern …» (Entscheid Fabian 29.11.2026) | Status, Zähler, «Geheimnis gesetzt» und die Warnung vor dem echten Lauf sind Pflicht (Spec 09, 10.8); «Bearbeiten» und die Laufknöpfe bleiben sichtbar (Rechte-Szenario) | Bestand, Quellen (#807) |
| Mein Konto | sechs Karten, je mit Erklärsatz | Erklärsätze zu Darstellung und Hilfe hinter das Info-Symbol | Der Satz zu den Angaben, der Offline-Hinweis, die Zahl der Aufnahmen und die Rückfrage sind Pflicht (Spec 06, 11.3, 11.4, 11.8, 11.9); alle Abschnitte bleiben nebeneinander (11.11). «Anmeldung und Sicherheit» bleibt unverändert: Die Karte enthält offline nur die vier deaktivierten Einstiege (Prüfungen zu 11.4), und der Satz kündigt den neuen Tab an | Mein Konto |

## Entscheide Fabian (29.11.2026)

Umgesetzt in den Bereichs-PRs, mit Anpassung der Anforderung, wo nötig:

1. **Suche (#792):** Betrag, Richtung, Geschäftsjahr und Belegnummer stehen unter «Weitere Filter». Ein gesetzter
   Filter bleibt immer sichtbar; der Bereich öffnet sich dann von selbst. Spec 01, 14.2 und 14.7 präzisiert.
2. **Dokumentart (#791):** Belegnummer-Muster, Zielarten für Fremdbelege, KI-Felder und KI-Hinweise sowie die
   Reihenfolge stehen unter «Weitere»; ist dort ein Wert gesetzt, ist der Bereich offen. Aufbewahrung und gesetzliche
   Pflicht bleiben sichtbar.
3. **Dokument (#793):** Die Aktion zur Wissensquelle steht im Menü «Weitere» neben «Metadaten bearbeiten».
   Spec 04, 20.1: «eine Aktion» statt «einen Knopf».
4. **Chat (#795):** Der Datenschutzsatz der Bewertung erscheint einmal je Seite, über der ersten Bewertung.
   Spec 02, 15.9 geändert.

Technischer Hinweis aus dem Zweitreview zu #793: Das Menü «Weitere» schliesst bei Fokusverlust; auf Safari und iOS kann
ein Tippen daneben ohne Fokuswechsel es offen lassen. Ein `pointerdown`-Listener ausserhalb wurde als mögliche
Verbesserung genannt und ist nicht Teil dieses Dokumentationsnachtrags.

## Noch offen

Diese Vorschläge berühren eine Anforderung oder den Bedienweg eines Szenarios und sind nicht umgesetzt.
Abgelehnte Vorschläge sind als solche gekennzeichnet.

1. **Einstellungen: Beschreibung je Wert hinter das Info-Symbol, Verlauf als eigenes Segment.** Spec 06 (Design)
   nennt «je Feld Hilfetext»; ob ein Tooltip dafür genügt, ist ein Entscheid. Vorschlag: Beschreibung in den
   Tooltip, Werte und Grenzen sichtbar, «Einstellungen / Verlauf» als Segment.
   Umgesetzt in #804 (Entscheid Fabian 29.11.2026).
2. **Benutzer: Einladeformular einklappen und Segment «Benutzer / Offene Anträge / Rollen und Rechte».**
   Abgelehnt (Entscheid Fabian 29.11.2026). Aktionen im Detail als Menü bleiben ein offener Vorschlag;
   er ändert den Bedienweg mehrerer Szenarien (Spec 06, 4.11, 8.6, 8.7).
3. **Wissensentwürfe: leere Abschnitte je Änderung weglassen.** Abgelehnt (Entscheid Fabian 29.11.2026).
   Spec 04, 16.3 verlangt alle Teile «je Änderung».
   Vorschlag: Abschnitte ohne Inhalt als eine Zeile «Keine Befunde, Hinweise oder Widersprüche».
4. **Quellen: «Bearbeiten», Geheimnis und echten Lauf in ein Menü «Weitere».** Das Szenario zu den Rechten prüft
   die Knöpfe ohne Klick; ein Menü würde die Negativprüfung falsch grün machen. Vorschlag: nur das Geheimnisfeld
   erst nach «Geheimnis ändern …» zeigen. Entscheid Fabian 29.11.2026: umgesetzt in #807; «Bearbeiten» und
   «Echten Lauf starten» bleiben sichtbar.
5. **API-Tokens: Ablaufdatum und Widerruf in ein Zeilenmenü.** Betrifft zwei Szenarien am echten Archiv.
   Umgesetzt in #805 (Entscheid Fabian 29.11.2026).
6. **Seitenkopf: Einleitungssätze kürzen oder streichen** (Kontakte, Importe, Jahresexport, Chat). Der Leitfaden
   sieht den Untertitel vor; die Texte sind Wortlaut, kein Kriterium verlangt sie. Entscheid Fabian 29.11.2026:
   Kontakte, Importe und Jahresexport in #810; Chat in #795.
7. **Wissen: Segment «Seiten / Wissensquellen».** Abgelehnt (Entscheid Fabian 29.11.2026).
8. **Zugriffsprotokoll: Segment «Einträge / Benutzerverzeichnis».** Abgelehnt (Entscheid Fabian 29.11.2026).

## Noch nicht umgesetzt («später»)

Eingangskorb: Hilfetext der Partnersuche nach #777.
