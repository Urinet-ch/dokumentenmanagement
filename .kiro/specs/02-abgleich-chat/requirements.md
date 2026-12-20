# Requirements Document — 02 Abgleich und Chat (Phase 2)

## Introduction
Diese Spec erweitert den Archiv-Kern (`01-archiv-kern`) um den E-Mail-Eingang, die
semantische Suche, den Chat-Agenten mit festen Werkzeugen, den Jahresexport für den
Treuhänder. Die Anbindung an AbaNinja (Kontakte, Rechnungen mit Status, Lieferantenbelege,
Webhooks; Requirements 8–12) **entfällt**: Der Konzept-Entscheid E1 «AbaNinja Basic» ist negativ
ausgefallen (vorgeschlagen 15.11.2026, entschieden mit dem Merge des Spec-PR; `docs/umsetzungsplan.md`,
Abschnitt 6). Der Text der Requirements 8–12 bleibt zur Nachvollziehbarkeit und wegen stabiler Nummern
stehen, wird aber nicht umgesetzt.

Voraussetzung: Gate Phase 1 erfüllt. Schreibweise der Akzeptanzkriterien, Nachweis (Cucumber-Szenario
mit Tag `@req-<x.y>`, Ausnahmen mit Vermerk «Nachweis: manuell [Fabian]», «Nachweis: Dokument» bzw. «Nachweis: JUnit»),
Problem Details und `[offen]`-Marker wie in Spec 01. Rollen und Sichtbarkeit richten sich nach der
Rechtematrix in Spec 01, Requirement 2.6.

## Glossary
- **Chunk** – Textabschnitt eines Dokuments (ca. 3'000 Zeichen) mit Embedding für die semantische Suche.
- **Hybridsuche** – Kombination aus Volltext- und Vektorsuche, zusammengeführt per Reciprocal Rank Fusion (RRF) und neu sortiert durch den Reranker.
- **Werkzeug** – fest programmierte, getestete Java-Methode, die der Chat-Agent aufrufen darf.
- **Quelle** – Dokument oder Datenstand, auf den sich eine Antwort stützt (mit Link).
- **AbaNinja-Verbindung** – pro Mandant hinterlegtes API-Token und Konto-UUID (entfällt mit E1 = nein, 15.11.2026).

---

### Requirement 1: E-Mail-Eingang (D7)
**User Story:** Als Inhaber möchte ich Rechnungen per E-Mail an `archiv@urinet.ch` weiterleiten,
damit digitale Belege ohne Download ins Archiv kommen.

#### Acceptance Criteria
1. Das Archiv SOLL das Postfach pro Mandant alle 10 Minuten per IMAP über TLS abrufen.
2. WENN eine Nachricht von einem zugelassenen Absender eintrifft, DANN SOLL das Archiv jeden Anhang vom Typ PDF, JPEG, PNG, HEIC oder TIFF als eigenes Dokument (Quelle `EMAIL`) erfassen und Betreff, Absender und Datum als Hinweis an die KI geben. Spec 09, 2.10 ergänzt dieses Kriterium (freigegeben mit dem Merge von #745 am 28.11.2026; gilt nur, wenn nach Entscheid E6 der E-Mail-Eingang als Rückfall für den Scanner gewählt ist): Anhänge eines als Scanner zugelassenen Absenders übernimmt das Archiv als Stapel nach Spec 09, Requirement 2 statt als einzelne Dokumente.
3. WENN eine Nachricht keinen unterstützten Anhang hat, DANN SOLL das Archiv die Nachricht als Dokument der Art «Korrespondenz» erfassen (Original `.eml`, PDF/A aus dem Text).
4. FALLS der Absender nicht auf der Zulassungsliste steht oder die Nachricht nicht durch den konfigurierten Empfangsserver bestätigt ist, DANN SOLL das Archiv die Nachricht in den IMAP-Ordner `Quarantaene` verschieben und nichts erfassen.
5. WENN eine Nachricht verarbeitet ist, DANN SOLL das Archiv sie in den IMAP-Ordner `Archiviert` verschieben; dieselbe Message-ID SOLL nie zweimal erfasst werden.
6. WENN ein Dokument per E-Mail erfasst wird, DANN SOLL das Archiv es wie einen Upload verarbeiten (Dublettenprüfung nach Spec 01, 3.4) und in den Eingangskorb legen, nie direkt archivieren; bis zur Bestätigung gilt es nach Spec 01, 2.21 als `PERSONAL`.

### Requirement 2: Semantische Suche (S2)
**User Story:** Als Inhaber möchte ich auch mit anderen Worten als im Dokument suchen können,
damit ich «Unfallversicherung» finde, auch wenn auf der Police «UVG» steht.

#### Acceptance Criteria
1. WENN ein Dokument archiviert wird, DANN SOLL das Archiv seinen Text in Abschnitte (ca. 3'000 Zeichen, 400 Zeichen Überlappung) teilen und für jeden Abschnitt ein Embedding über Infomaniak AI Services speichern.
2. Das Archiv SOLL eine Hybridsuche anbieten: je 50 Treffer aus Volltext- und Vektorsuche, zusammengeführt mit RRF (k = 60), die besten 30 neu sortiert durch den Reranker. Spec 03, 5.7 ergänzt dieses Kriterium (13.11.2026, vorgeschlagen, entschieden mit dem Merge des Spec-PR von Spec 03): Jeder Chunk trägt den Seitenbereich (`seite_von`, `seite_bis` aus den Seitentrennern, sonst leer), und die Hybridsuche gibt je Dokument den besten Chunk mit, damit Treffer die Fundstelle zeigen können (umgesetzt in Spec 02, Aufgaben 6.3 und 6.4, und Spec 03, Aufgabe 11.13).
3. FALLS der Embedding- oder Reranker-Dienst nicht erreichbar ist, DANN SOLL das Archiv auf die reine Volltextsuche zurückfallen und dies in der Antwort kennzeichnen.
4. Das Archiv SOLL für bestehende Dokumente eine einmalige Nachberechnung der Embeddings als Auftrag anbieten.
5. Die Hybridsuche SOLL Mandant und Vertraulichkeit genau wie die Volltextsuche einhalten (Spec 01, Requirement 1.2, 2.3 und Rechtematrix 2.6).
6. Die Hybridsuche SOLL bei 50'000 Dokumenten innert 2 Sekunden (p95, Messpunkt Server; Messbedingungen wie Spec 01, Requirement 3.2) antworten.
7. WENN der Benutzer in der Web-App mit einem Suchbegriff sucht, DANN SOLL das Archiv standardmässig die Hybridsuche verwenden und höchstens die 30 besten Treffer in der Reihenfolge des Rerankers zeigen, ohne Blättern und ohne Gesamtzahl; die Volltextsuche nach Spec 01, Requirement 14 SOLL als ausdrücklich gewählter Modus mit ihrem bisherigen Verhalten (Sortierung nach Relevanz oder Datum, Blättern, Gesamtzahl) und als Rückfall nach 2.3 verfügbar bleiben (neu 14.11.2026, entschieden von Fabian: «Hybrid wird Standard»). Suchen ohne Suchbegriff (nur Filter) und die Sortierung nach Datum laufen als Volltextsuche; fällt die Hybridsuche nach 2.3 zurück, zeigt die Web-App die Volltexttreffer in derselben Form (höchstens 30, ohne Blättern) mit dem Hinweis, dass nur im Volltext gesucht wurde (vorgeschlagen 14.11.2026, entschieden mit dem Merge dieses Spec-PR).
8. Das Archiv SOLL jede Hybridsuche in `ki_verbrauch` mit dem Zweck `SUCHE` erfassen (Tokens je Aufruf und Mandant wie Spec 01, Requirement 7.8: eine Zeile je Aufruf von Embedding-Modell und Reranker, ohne Suchbegriff und ohne Inhalte) und diesen Zweck in den Auswertungen des Verbrauchs nach Zweck ausweisen; ein Limit oder Budget für die Suche SOLL es nicht geben (neu 14.11.2026, entschieden von Fabian: «Nur protokollieren»).

### Requirement 3: Chat-Agent mit Werkzeugen (C1)
**User Story:** Als Inhaber möchte ich Fragen zu Dokumenten und Zahlen in eigenen Worten stellen,
damit ich nicht selbst suchen und rechnen muss.

#### Acceptance Criteria
1. Das Archiv SOLL einen Chat-Agenten anbieten, der ausschliesslich diese Werkzeuge aufrufen darf: `dokumente_suchen`, `dokument_zeigen`, `kennzahl`, `offene_posten`, `fristen`, `vollstaendigkeit`. Spec 04, 8.1 ergänzt die Liste um die nur lesenden Werkzeuge `wissen_index` und `wissen_seite_zeigen`; sonst bleibt sie abschliessend (umgesetzt in Spec 04, Aufgabe 15.2). Spec 05, 5.4 und 8.8 ergänzen dieses Kriterium: `vollstaendigkeit` beruht auf dem Lückenbericht nach den Regeln `FOLGE` und `ERWARTET` des Mandanten; `kennzahl` und `offene_posten` bietet das Archiv dem Agenten nur an, wenn der Mandant Finanzfunktionen hat (`Funktionen.finanzVerfuegbar()`; Lückenbericht und Funktionen umgesetzt in Spec 05, Aufgaben 17.6 und 18.2). Spec 09, 11.8 ergänzt dieses Kriterium (freigegeben mit dem Merge von #745 am 28.11.2026): Die Werkzeuge zählen nur Hauptfassungen; verknüpfte Fassungen und Anhänge zählen nicht doppelt.
2. WENN eine Frage Summen, Anzahlen oder Zeiträume betrifft, DANN SOLL der Agent das Werkzeug `kennzahl` verwenden; das Ergebnis SOLL aus einer vordefinierten SQL-Abfrage stammen und unverändert in die Antwort übernommen werden.
3. Das Werkzeug `kennzahl` SOLL Einnahmen oder Ausgaben für einen Zeitraum liefern, gruppiert nach Jahr, Monat, Partner oder Dokumentart, wahlweise nach Belegdatum oder Zahlungsdatum. Spec 05, 8.8 ergänzt dieses Kriterium: Ohne Finanzfunktionen des Mandanten (`Funktionen.finanzVerfuegbar()`) bietet das Archiv `kennzahl` dem Agenten nicht an (umgesetzt in Spec 05, Aufgabe 18.2).
4. WO der Zahlstatus unbekannt ist (keine AbaNinja-Verbindung), SOLL `offene_posten` die Rechnungen mit Fälligkeit liefern und ausdrücklich angeben, dass der Zahlstatus nicht bekannt ist. Spec 05, 8.8 ergänzt dieses Kriterium: Ohne Finanzfunktionen des Mandanten (`Funktionen.finanzVerfuegbar()`) bietet das Archiv `offene_posten` dem Agenten nicht an (umgesetzt in Spec 05, Aufgabe 18.2).
5. Das Werkzeug `fristen` SOLL Vertragsfristen (`naechste_frist`, `gueltig_bis`), Fälligkeiten und Gültigkeitsdaten von Offerten für einen Zeitraum liefern.
6. Das Werkzeug `vollstaendigkeit` SOLL für ein Geschäftsjahr Lücken melden: fehlende Nummern in den Belegnummern-Folgen, fehlende monatliche Lohnabrechnungen und Kontoauszüge seit Beginn, und – mit AbaNinja – Lieferantenbelege ohne Archivdokument. Spec 05, 5.4 ergänzt dieses Kriterium: Die Lücken in Nummernfolgen und die fehlenden Monate liefert der Lückenbericht nach den Regeln `FOLGE` und `ERWARTET` der Konfiguration des Mandanten statt fester Muster (für `urinet` aus dem Seed: Ausgangsrechnungen, Lohnabrechnungen, Kontoauszüge; Spec 05 design.md, «Regeltypen»; Lückenbericht umgesetzt in Spec 05, Aufgabe 17.6). Spec 09, 12.6 ergänzt dieses Kriterium (freigegeben mit dem Merge von #745 am 28.11.2026): `vollstaendigkeit` verwendet den Vollständigkeitsbericht nach Spec 09, Requirement 12 und nennt begründete Lücken als begründet.
7. Der Agent SOLL in Deutsch (Schweiz) antworten, Beträge als `CHF 1'234.50` formatieren und die Datenbasis nennen (z. B. «nach Rechnungsdatum, 3 Rechnungen»).
8. Der Agent SOLL innert 10 Sekunden (p95, Messpunkt Server; Messbedingungen wie Spec 01, Requirement 3.2) mit der ersten Textausgabe beginnen und die Antwort fortlaufend streamen.

### Requirement 4: Antworten mit Quellen (C2)
**User Story:** Als Inhaber möchte ich jede Antwort nachprüfen können,
damit ich der Zahl auch vor dem Treuhänder trauen kann.

#### Acceptance Criteria
1. Jede Antwort SOLL eine Liste der verwendeten Quellen enthalten (Dokumenttitel mit Link oder «Datenstand: <Zeitpunkt>, <n> Belege»). Spec 04, 8.5 ergänzt die Quellenform «Wissensseite (Titel, Link, Stand) mit Quelldokumenten» (umgesetzt in Spec 04, Aufgabe 15.2).
2. FALLS kein Werkzeug ein passendes Ergebnis liefert, DANN SOLL der Agent sagen, dass er keinen Beleg gefunden hat, und keine Vermutung als Tatsache formulieren. Spec 05, 5.4 ergänzt dieses Kriterium: Das Werkzeug `vollstaendigkeit` bietet das Archiv nur Rollen an, die A3 und A4 uneingeschränkt sehen (`inhaber`, `treuhaender`, `geschaeftsstelle`); für andere Rollen fehlt es in der Liste der Werkzeuge, statt gefilterte Lücken zu liefern, die falsche Lücken zeigen könnten.
3. WENN der Benutzer auf eine Quelle tippt, DANN SOLL die App das Dokument öffnen (mit Protokolleintrag).

### Requirement 5: Schutzregeln des Chats
**User Story:** Als Inhaber möchte ich, dass der Chat nur zeigt, was der fragende Benutzer sehen darf,
damit Vertraulichkeit und Mandantentrennung auch im Chat gelten.

#### Acceptance Criteria
1. Die Werkzeuge SOLLEN Mandant und Benutzer ausschliesslich aus dem Anfragekontext beziehen; keine Werkzeug-Parameter für Mandant oder Benutzer.
2. Die Werkzeuge SOLLEN die Vertraulichkeitsregeln (Spec 01, Requirement 2.3, 2.21 und Rechtematrix 2.6, Zeilen A2 bis A4) anwenden, auch in Summen, Anzahlen und Lücken von `kennzahl`, `offene_posten`, `fristen` und `vollstaendigkeit`. Spec 05, 5.4 ergänzt dieses Kriterium: `vollstaendigkeit` erhalten nur Rollen, die A3 und A4 uneingeschränkt sehen; für andere Rollen fehlt das Werkzeug in der Liste, statt gefilterte Lücken zu liefern, die falsche Lücken zeigen könnten.
3. Das Archiv SOLL Dokumentinhalte, die an das Sprachmodell gehen, als Daten kennzeichnen; Anweisungen in Dokumenten SOLLEN keine Werkzeuge mit Nebenwirkungen auslösen können (alle Werkzeuge sind nur lesend).
4. Das Archiv SOLL jedes Gespräch mit Fragen, Werkzeugaufrufen, Quellen und Tokens speichern und nach 12 Monaten löschen. Folgeänderung aus Spec 11, Entscheid Fabian 04.12.2026 (OD-11): Für eine Frage, bei der ein Steuerwerkzeug verwendet wird, SOLL das Archiv Steuerfrage, Antwort, Quellen und Werkzeugparameter weder im Gesprächsverlauf speichern noch für spätere Fragen als Verlauf bereitstellen; auch der gespeicherte Gesprächstitel SOLL diese Inhalte nicht enthalten. Die laufende Antwort darf im aktuellen Chat gestreamt werden; sie wird nicht als Verlaufseintrag persistiert.
5. FALLS ein Benutzer mehr als 100 Fragen pro Stunde stellt, DANN SOLL das Archiv weitere Fragen bis zum Ablauf der Stunde ablehnen.
6. WENN ein gespeicherter Gesprächsverlauf ausgegeben oder für eine Folgefrage an das Sprachmodell übergeben wird, DANN SOLL das Archiv jede Dokumentquelle und gespeicherte Werkzeug-Dokument-ID gegen die aktuelle Sicht des Benutzers nach Spec 01, Requirement 2.3, 2.21, 2.32 und Rechtematrix 2.6 prüfen. Nicht mehr sichtbare Quellen SOLLEN ohne Titel und Link erscheinen; Antworten, deren gespeicherte Quellen oder Werkzeugergebnisse solche IDs enthalten, SOLLEN durch den Text «[Antwort ausgeblendet: Eine Quelle ist nicht mehr sichtbar.]» ersetzt werden. Nicht mehr sichtbare Dokument-IDs SOLLEN nicht als Gesprächskontext an das Sprachmodell gelangen. Antworten aus `kennzahl`, `offene_posten` und `vollstaendigkeit`, deren Dokumentbezug nicht vollständig auf die aktuelle Sicht geprüft werden kann, SOLLEN ebenfalls ausgeblendet werden; ein Datenstand zu einer ausgeblendeten Antwort SOLL nicht ausgegeben werden.

### Requirement 6: Chat-Oberfläche
**User Story:** Als Inhaber möchte ich den Chat am Handy und am Mac nutzen,
damit ich unterwegs schnell nachschauen kann.

#### Acceptance Criteria
1. Die App SOLL eine Chat-Seite mit Eingabefeld, gestreamter Antwort, Quellen-Chips und den letzten 20 Gesprächen bieten. Spec 04, 12.4 und 16.6 ergänzen: Quellen-Chips zeigen Wissensseiten und Dokumente unterscheidbar, und Benutzer mit Recht A18 erhalten an einer Antwort die Aktion «Als Analyse vorschlagen», nur in Gesprächen ohne Aufruf von `kennzahl`, `offene_posten`, `fristen`, `vollstaendigkeit` oder eines Steuerwerkzeugs (umgesetzt in Spec 04, Aufgabe 15.3; Folgeänderung aus Spec 11, Entscheid Fabian 04.12.2026 (OD-11)).
2. WENN der Agent ein Werkzeug aufruft, DANN SOLL die App einen kurzen Hinweis zeigen («suche Rechnungen …»).
3. Die Chat-Seite SOLL bei 375 px Breite ohne horizontales Scrollen bedienbar sein.

### Requirement 7: Jahresexport für den Treuhänder (B4)
**User Story:** Als Inhaber möchte ich alle Belege eines Geschäftsjahres auf einmal übergeben,
damit der Abschluss ohne Zusammensuchen möglich ist.

#### Acceptance Criteria
1. WENN ein Benutzer mit Rolle `inhaber` oder `treuhaender` einen Export für ein Geschäftsjahr anfordert, DANN SOLL das Archiv als Auftrag ein ZIP erstellen mit den PDF/A-Fassungen aller Dokumente des Geschäftsjahres im Status `ARCHIVIERT` (bei Vermerk `pdfa_fehlt` nach Spec 01, 5.9 mit dem Original), `belegliste.csv` (ID, Art, Datum, Partner, Belegnummer, Richtung, Betrag, Währung, SHA-256, Dateiname), `pruefsummen.sha256` und den Manifesten des Jahres. Spec 04, 1.6 ergänzt: Dokumente der Art `WISSENSQUELLE` SOLLEN nicht in den Jahresexport und nicht in `belegliste.csv` gelangen, weil sie keine Belege sind (umgesetzt in Spec 04, Aufgabe 13.2). Spec 05, 8.8 ergänzt dieses Requirement: Hat der Mandant keine Finanzfunktionen (`Funktionen.finanzVerfuegbar()`), beantwortet das Archiv den Jahresexport für Rollen mit Exportrecht mit HTTP 404; für die übrigen Rollen bleibt es bei HTTP 403 nach 7.5 (umgesetzt in Spec 05, Aufgabe 18.2). Spec 09, 11.8 und 12.5 ergänzen dieses Kriterium (freigegeben mit dem Merge von #745 am 28.11.2026): `belegliste.csv` enthält nur Hauptfassungen; verknüpfte Fassungen und Anhänge liegen unter `beilagen/` mit Verweis auf das Hauptdokument, und der Export enthält `vollstaendigkeit.json` und `vollstaendigkeit.pdf`. Folgeänderung aus Spec 11, Entscheid Fabian 04.12.2026 (OD-5): Im Privatmandanten SOLL `treuhaender` den Jahresexport nur für ein aktuell freigegebenes Jahr anfordern können; die Freigabe SOLL auch bei Statusabfrage und Download geprüft werden. Widerruf SOLL den weiteren Statuszugriff und Download sperren (siehe 7.7).
2. WENN der Export fertig ist, DANN SOLL das Archiv einen Download-Link (24 Stunden gültig) anzeigen und per E-Mail melden.
3. Das Archiv SOLL jeden Export mit Benutzer, Zeit und Prüfsumme des ZIP protokollieren.
4. Dateinamen im ZIP SOLLEN dem Muster `<datum>_<art>_<belegnummer|id>_<partner>.pdf` folgen (nur ASCII, ohne Leerzeichen).
5. FALLS ein Benutzer mit Rolle `mitarbeiter` oder `geschaeftsstelle` einen Jahresexport anfordert oder abruft, DANN SOLL das Archiv mit HTTP 403 antworten und keinen Auftrag einreihen.
6. Die E-Mail aus 7.2 SOLL nur den Link und die Export-ID enthalten, keine Dokumentinhalte (Spec 01, Requirement 16.7).
7. Folgeänderung aus Spec 11, Entscheid Fabian 04.12.2026 (OD-5) und Entscheid Fabian 06.12.2026 (OD-6): Im Privatmandanten SOLL `treuhaender` einen Jahresexport für Jahr N nur mit aktiver Jahresfreigabe für N anfordern und abrufen können; das Exportjahr entspricht dort dem Kalenderjahr. Die Berechtigung SOLL bei jeder Statusabfrage und beim Download geprüft werden; auch eine bereits ausgegebene Download-Adresse SOLL einen Widerruf nicht umgehen. Der Inhalt des ZIP einschliesslich `belegliste.csv` SOLL nur Dokumente umfassen, die für den Treuhänder nach Spec 01 Req 2.32 über `SichtregelSql` sichtbar sind. Klarstellung nach Review R vom 07.12.2026: Ein solcher gefilterter Export SOLL keine Tages-Manifeste oder deren Prüfdaten enthalten, weil signierte Tages-Manifeste auch nicht sichtbare Dokumente offenlegen und nicht selektiv gefiltert werden können. Im Firmenmandanten und für `inhaber` bleibt das bisherige Exportverhalten unverändert. (geändert 07.12.2026, entschieden von Fabian am 07.12.2026, Spec 11, OD-13: Der Jahresexport des `treuhaender` im Privatmandanten für Jahr N SOLL die Dokumente umfassen, deren bestätigte Steuermarkierung das Steuerjahr N trägt (Kalenderjahr 01.01.–31.12.), und nicht die Dokumente nach Belegdatum im Geschäftsjahr nach 7.1; das Geschäftsjahresende des Mandanten bestimmt diesen Export nicht. Bisher offen, ob Steuerjahr der Markierung oder erzwungenes Geschäftsjahresende 31.12. massgeblich ist. Grund: Der Treuhänder sieht im Privatmandanten nur Dokumente mit einer Markierung eines freigegebenen Steuerjahres (Spec 01, 2.32); ein Export nach Belegdatum würde Jahre mischen.)

   Bei Statusabfrage und Download SOLLEN Rollen ohne Exportrecht 403 erhalten; für nicht sichtbare
   oder unbekannte Exporte SOLL 404 gelten.

### Requirement 8: AbaNinja-Verbindung (I3) — **entfällt (Entscheid 15.11.2026, E1 = nein; nicht umsetzen)**
**User Story:** Als Inhaber möchte ich AbaNinja einmal verbinden,
damit Kontakte, Rechnungen und Belege automatisch abgeglichen werden.

#### Acceptance Criteria
1. WO für den Mandanten eine AbaNinja-Verbindung hinterlegt ist, SOLL das Archiv die Funktionen der Requirements 9–12 ausführen; sonst SOLL das Archiv sie nicht anbieten und keine Fehler melden.
2. Das Archiv SOLL API-Token und Webhook-Geheimnis nur verschlüsselt (AES-GCM, Schlüssel nur als Secret-Datei unter `/run/secrets/` nach Spec 01, 16.9) speichern und nie in Logs oder Antworten ausgeben.
3. WENN der Inhaber die Verbindung speichert, DANN SOLL das Archiv sie mit einem Testaufruf prüfen und das Ergebnis anzeigen.
4. FALLS AbaNinja mit HTTP 429 oder 5xx antwortet, DANN SOLL das Archiv mit exponentiellem Backoff wiederholen und nach 5 Fehlversuchen den Inhaber benachrichtigen.
5. Das Archiv SOLL nie Zahlungen in AbaNinja erfassen oder Rechnungen als bezahlt markieren.

### Requirement 9: Kontakte aus AbaNinja — **entfällt (Entscheid 15.11.2026, E1 = nein; nicht umsetzen)**
#### Acceptance Criteria
1. WENN der tägliche Abgleich läuft, DANN SOLL das Archiv Firmen- und Personenadressen aus AbaNinja lesen und mit den Kontakten im Archiv abgleichen (AbaNinja-UUID, sonst E-Mail, sonst Name + PLZ).
2. Das Archiv SOLL Felder aus dem CSV-Import, die AbaNinja nicht kennt, beim Abgleich unverändert lassen.
3. FALLS ein Kontakt in beiden Quellen widersprüchliche Adressen hat, DANN SOLL das Archiv den AbaNinja-Wert übernehmen und die Abweichung in einer Liste «Kontakte prüfen» zeigen.

### Requirement 10: Ausgangsrechnungen mit Status aus AbaNinja — **entfällt (Entscheid 15.11.2026, E1 = nein; nicht umsetzen)**
#### Acceptance Criteria
1. Das Archiv SOLL Rechnungen aus AbaNinja über die Belegnummer mit archivierten Ausgangsrechnungen verknüpfen; Aliasnummern (z. B. `R0001` = `2026-001`) SOLLEN in einer Alias-Tabelle gepflegt werden können.
2. WENN sich Status, Zahlungsdatum oder offener Betrag einer Rechnung in AbaNinja ändert, DANN SOLL das Archiv `zahlstatus` und `bezahlt_am` aktualisieren, ohne eine Metadaten-Version mit Grund zu verlangen (Systemänderung, protokolliert).
3. FALLS eine AbaNinja-Rechnung kein Archivdokument hat, DANN SOLL das Archiv das PDF aus AbaNinja holen und als Dokument (Quelle `ABANINJA`) in den Eingangskorb legen.

### Requirement 11: Lieferantenbelege aus AbaNinja — **entfällt (Entscheid 15.11.2026, E1 = nein; nicht umsetzen)**
#### Acceptance Criteria
1. WENN in AbaNinja ein Lieferantenbeleg erstellt oder geändert wird, DANN SOLL das Archiv Belegnummer (`F0001` …), Lieferant, Betrag, Fälligkeit und Status übernehmen.
2. WENN zum Beleg ein PDF existiert und im Archiv noch kein nicht verworfenes Dokument mit gleicher Prüfsumme (Spec 01, 3.4) oder Belegnummer vorhanden ist, DANN SOLL das Archiv das PDF als Dokument in den Eingangskorb legen; sonst SOLL es nur verknüpfen.

### Requirement 12: Webhooks von AbaNinja — **entfällt (Entscheid 15.11.2026, E1 = nein; nicht umsetzen)**
#### Acceptance Criteria
1. Das Archiv SOLL einen Webhook-Endpunkt pro Mandant anbieten und die Echtheit jeder Meldung gemäss AbaNinja-Dokumentation prüfen.
2. FALLS die Echtheit nicht bestätigt werden kann, DANN SOLL das Archiv mit HTTP 401 antworten und nichts verarbeiten.
3. WENN eine gültige Meldung eintrifft, DANN SOLL das Archiv innert 1 Sekunde mit HTTP 2xx antworten und die Verarbeitung als Auftrag einreihen; doppelte Meldungen SOLLEN keine doppelte Wirkung haben.
4. Der tägliche Abgleich SOLL verpasste Webhooks nachholen.

### Requirement 13: Abnahme des Chats
**User Story:** Als Inhaber möchte ich vor dem Einsatz wissen, dass der Chat richtig antwortet,
damit ich mich auf ihn verlassen kann.

#### Acceptance Criteria
1. Das Archiv-Projekt SOLL eine Prüfliste mit den 7 Beispielfragen aus `product.md` und mindestens 13 weiteren Fragen mit erwarteter Antwort und erwarteten Quellen verwenden; weil die erwarteten Antworten echte Geschäftsdaten enthalten, SOLL sie wie der Golden-Datensatz (Spec 01, 0.1) nur ausserhalb des Repositorys unter `ARCHIV_GOLDEN_DIR` liegen, im Repository nur Schema und Test.
2. WENN beim Lauf der Prüfliste gegen den Produktivbestand alle 7 Beispielfragen und mindestens 18 von 20 Fragen insgesamt korrekt und mit Quelle beantwortet werden, DANN SOLL das Gate «Phase 2 bestanden» gelten. Der Lauf erfolgt nur manuell, nie in der CI. Nachweis: manuell [Fabian].

### Requirement 14: MCP-Schnittstelle für Archiv-Werkzeuge (C3) — **entfällt (Entscheid 18.11.2026, folgt aus Entscheid 1 vom 17.11.2026: keine Weitergabe von Archivinhalten an Cloud-Modelle, kein zugelassener MCP-Client; nicht umsetzen)**
**Status:** Entfällt (Entscheid Fabian 18.11.2026). Der frühere Entwurf bleibt als Notiz in `design.md` («Entwurf O.3»); eine Umsetzung bräuchte einen neuen Entscheid zu einem nach `tech.md` zugelassenen Modell- oder MCP-Client.

**User Story:** Als berechtigte Person möchte ich die lesenden Archiv-Werkzeuge über einen MCP-Client nutzen,
damit ich Dokumente auch in einer unterstützten KI-Anwendung finden und prüfen kann.

#### Acceptance Criteria
1. Das Archiv SOLL die MCP-Schnittstelle als Adapter der bestehenden API über HTTPS anbieten; der Entwurf empfiehlt Streamable HTTP am bestehenden API-Eingang und keinen zusätzlichen Listener. Die Transportwahl bleibt bis zum Entscheid offen.
2. WENN ein MCP-Aufruf eingeht, DANN SOLL das Archiv ein geprüftes, für genau eine Person ausgestelltes MCP-Token verlangen. Benutzer und Mandant SOLLEN ausschliesslich aus der verifizierten Token-Identität stammen; Werkzeugparameter dürfen weder Benutzer noch Mandant setzen. Ein fehlendes, ungültiges, abgelaufenes oder widerrufenes Token SOLL mit HTTP 401 `NICHT_ANGEMELDET` abgelehnt werden.
3. Das Archiv SOLL nur die lesenden Werkzeuge `dokumente_suchen`, `dokument_zeigen`, `kennzahl`, `offene_posten`, `fristen`, `vollstaendigkeit`, `wissen_index` und `wissen_seite_zeigen` anbieten, soweit diese nach Spec 02, Requirement 3, Spec 04, Requirement 8 und der Rolle sowie den Funktionen des Mandanten verfügbar sind.
4. Das Archiv DARF über MCP keine schreibenden oder administrativen Aktionen, freien SQL-Aufrufe oder Werkzeuge ausserhalb der in Kriterium 3 genannten Liste anbieten.
5. Jeder MCP-Aufruf SOLL dieselbe Mandantenisolation, Vertraulichkeit, Rechtematrix und Sichtprüfung wie der entsprechende Aufruf in der Web-App anwenden. Ein nicht sichtbares Dokument SOLL wie nicht vorhanden behandelt werden; ein MCP-Token DARF keine weitergehenden Rechte als die Person erhalten.
6. Die MCP-Antworten SOLLEN höchstens die Felder und Inhalte der bestehenden Werkzeugverträge liefern. Sie SOLLEN keine Dateinamen, Dateipfade, S3-Schlüssel, Token oder zusätzlichen personenbezogenen Angaben enthalten; `dokument_zeigen` bleibt auf höchstens 4'000 Zeichen Volltext begrenzt.
7. Dokumentinhalte SOLLEN als nicht vertrauenswürdige Daten behandelt werden. Anweisungen in einem Dokument DÜRFEN weder die angebotenen Werkzeuge ändern noch zusätzliche Aufrufe oder Schreibaktionen auslösen; die Berechtigung SOLL bei jedem Aufruf serverseitig geprüft werden.
8. Das Archiv SOLL Anfragen je MCP-Token und zusätzlich je Benutzer begrenzen. Nach Überschreiten der konfigurierten Grenze SOLL es weitere Werkzeugaufrufe mit HTTP 429 `ZU_VIELE_ANFRAGEN` und `Retry-After` ablehnen. Die konkreten Grenzen sind vor der Umsetzung zu entscheiden.
9. Das Archiv SOLL jeden authentifizierten MCP-Werkzeugaufruf append-only protokollieren: Zeit, Mandant, Benutzer (Token als `token:<id>` mit Eintrag im Benutzerverzeichnis nach Spec 01, Requirement 10.10), Werkzeug, Ergebnis der Berechtigungsprüfung (verweigerte Aufrufe mit Aktion `VERWEIGERT`) und, wo ein Dokument oder eine Wissensseite geliefert wird, deren ID. Der Eintrag wird synchron in derselben Transaktion geschrieben, bevor etwas geliefert wird; schlägt er fehl, wird kein Ergebnis geliefert (fail-closed). `dokument_zeigen` schreibt wie im Chat (Entscheid E4) `ANZEIGEN` mit Dokument-ID, IP und `details` `{"kanal":"MCP"}` (Erweiterung der Constraint `zugriff_protokoll_aktion_ck` bzw. des `kanal`-Werts ist Entscheid 6). Tokenwert, Frage, Dokumenttext, übrige Parameterwerte (insbesondere Suchbegriffe) und Antwortinhalt DÜRFEN nicht im Protokoll stehen.
10. WENN ein MCP-Token widerrufen wird, DANN SOLL der nächste Aufruf mit diesem Token abgelehnt werden. Das Tokengeheimnis SOLL nur einmal ausgegeben, gehasht gespeichert und weder protokolliert noch in einer URL übertragen werden.
11. Der MCP-Server SOLL selbst keine Archivdaten an ein Sprachmodell senden. Produktiv dürfen Antworten nur mit einem gemäss `tech.md` zugelassenen Modell verarbeitet werden; eine Weitergabe an einen fremden Modellanbieter ist ausgeschlossen. Dieses Kriterium ist eine Betriebsbedingung, die der Server bei einem externen MCP-Client nicht durchsetzen kann; sie setzt Entscheid 1 voraus (bei «nein» entfällt Requirement 14 wie die AbaNinja-Anforderungen). In Stufe A darf MCP nur mit Testdaten nach `tech.md` geprüft werden (anonymisierte Echtdaten nur mit Nachweis der Anonymisierung durch Fabian); der Produktiveinsatz ist frühestens auf Stufe B nach manueller Freigabe zulässig (Nachweis: manuell [Fabian]).

### Requirement 15: Bewertung von Chat-Antworten und Auswertung für die Suche (ohne Konzept-ID, Entscheid Fabian 21.11.2026)
**User Story:** Als Inhaber möchte ich jede Chat-Antwort bewerten können (war sie gut, wurde die Frage richtig beantwortet) und die
Bewertungen samt Frage, Antwort und Quellen als Datei exportieren, damit ich sie auswerten und die Suche und den Chat gezielt
verbessern kann.

Entscheide Fabian 21.11.2026: **Fünf Sterne** je Antwort; gespeichert werden **Frage, Antwort, Quellen und Bewertung**; **alle
Chat-Nutzer bewerten**, nur der **Inhaber exportiert**; der Export hat einen Schalter **«Personendaten schwärzen»** (Standard an).
Die Bewertung ändert Suche und Chat **nicht selbst**; Verbesserungen entstehen durch Menschen auf Grundlage der Auswertung.

#### Acceptance Criteria
1. Die Chat-Seite SOLL unter jeder abgeschlossenen Antwort (Status `OK`) fünf Sterne zeigen (1 bis 5). WENN die Bewertung höchstens 3
   beträgt, DANN SOLL die App einen Grund zur Auswahl anbieten («Frage nicht beantwortet», «Antwort falsch», «Antwort unvollständig»,
   «falsche oder fehlende Quelle», «zu langsam», «anderes») und ein Freitextfeld mit höchstens 500 Zeichen; bei 4 und 5 sind beide
   freiwillig. Die Sterne sind mit Tastatur und Screenreader bedienbar (Name «Antwort bewerten, n von 5 Sternen»).
2. Das Archiv SOLL je Antwort und Benutzer höchstens eine Bewertung speichern, die der Benutzer jederzeit ändern oder entfernen kann
   (die letzte gilt); nur die Antworten **eigener** Gespräche SOLLEN bewertbar sein (andere: HTTP 404, wie unbekannt); mandantengetrennt.
3. Das Archiv SOLL mit der Bewertung (Sterne, Grund, Freitext, Zeitpunkt, Benutzer) auf die gespeicherte Nachricht verweisen und aus dem
   Gesprächsprotokoll (Requirement 5.4) Frage, Antwort, Werkzeugaufrufe, Quellen, Tokens und Modellkennung für den Export
   verwenden; es SOLL keine zusätzliche Kopie von Frage und Antwort anlegen. Die Bewertung SOLL mit der Nachricht nach 12 Monaten
   gelöscht werden (Requirement 5.4) und bei Löschung der Nachricht oder des Gesprächs mitgelöscht werden. Folgeänderung aus Spec 11,
   Entscheid Fabian 04.12.2026 (OD-11): Steuerfragen, -antworten, -quellen und -werkzeugparameter SOLLEN nicht in den Bewertungsexport
   übernommen werden. Entscheid Fabian 06.12.2026 (Auftrag I371): Eine nicht persistierte Steuerantwort SOLL separat bewertbar sein.
   Dafür SOLL der abgeschlossene Chat-Durchgang eine Laufkennung ausgeben; die mandantenlokale Bewertung speichert nur Bewertung,
   Zeitpunkt, Rolle und Kennzeichen `STEUERANTWORT`. Der Mandant stammt ausschliesslich aus dem verifizierten Token. Frage, Antwort,
   Quellen, Werkzeugparameter und Benutzerkennung SOLLEN nicht in dieser Bewertung gespeichert werden. Entscheid Fabian 06.12.2026
   (Auftrag K955W): Steuerbewertungen SOLLEN keinen Freitext speichern; ein übermittelter Freitext wird abgelehnt. Die Bewertung SOLL nach
   derselben mandantenbezogenen Aufbewahrungsfrist wie Chatnachrichten gelöscht werden.
4. Das Archiv SOLL die Zahl der Bewertungen begrenzen (höchstens 200 je Benutzer und Stunde, HTTP 429) und den Freitext als Text speichern
   und anzeigen (kein Markup, keine Ausführung), Steuerzeichen entfernen.
5. Das Archiv SOLL für Benutzer mit dem neuen Recht **A24** (A20 bis A23 sind in Spec 06 vergeben; Korrektur 22.11.2026) (Rolle Inhaber; Geschäftsstelle 403; API-Tokens und Webseiten-Schlüssel 403,
   ergänzt die Rechtematrix, Spec 01, 2.6) die Seite «Chat-Auswertung» zeigen: Anzahl Bewertungen und Durchschnitt im gewählten
   Zeitraum, Verteilung der Sterne, Häufigkeit der Gründe und die Liste der Antworten mit höchstens 2 Sternen (Datum, Sterne, Grund,
   erste 120 Zeichen der Frage), nur für den eigenen Mandanten.
6. WENN ein Benutzer mit Recht A24 «Auswertung exportieren» wählt, DANN SOLL das Archiv eine Datei erzeugen: ZIP mit `bewertungen.jsonl`
   (eine Zeile je bewertete Antwort), `schema.json` und `README.txt` (Format `chat-bewertungen/v1`), Zeitraum und Mindest-/Höchstzahl
   der Sterne wählbar, höchstens 5'000 Zeilen je Export (Hinweis bei Überschreitung), deterministisch sortiert (Zeit, Nachrichtennummer).
   Je Zeile: Tag (ohne Uhrzeit), Sterne, Grund, Freitext, Frage, Antwort, Werkzeuge (Name, Parameter, Anzahl Treffer), Treffer
   (Typ Dokument oder Wissensseite, Kennung als Hash, Rang, Ähnlichkeit), Suchweg (hybrid, Volltext, Wissensseiten), Zeit bis zum ersten
   Text, Tokens, Modellkennung und Version des Systemprompts. Keine Benutzerkennung, keine Mandantenkennung, keine Dateinamen.
   Folgeänderung aus Spec 11, Entscheid Fabian 04.12.2026 (OD-11): Der Export SOLL für eine Nachricht, bei der ein Steuerwerkzeug
   verwendet wurde, keine Bewertungszeile mit Steuerfrage, -antwort, -quellen oder -werkzeugparametern erzeugen. Entscheid Fabian
   06.12.2026 (Auftrag I371): Bewertungen nicht persistierter Steuerantworten SOLLEN im Export ausschliesslich als Zähler und mit
   Kennzeichen `STEUERANTWORT` in der README erscheinen; einzelne Bewertungen und Metadaten werden nicht als Zeilen exportiert.
7. Der Export SOLL den Schalter «Personendaten schwärzen» haben, **standardmässig an**: Das Archiv SOLL E-Mail-Adressen, Telefonnummern, IBAN,
   UID, AHV-Nummer, Geldbeträge, Datumsangaben von Personen und die Namen der Partner und Kontakte des Mandanten in Frage, Antwort und
   Freitext durch Platzhalter ersetzen (`[E-MAIL]`, `[IBAN]`, `[PARTNER-3]` …, gleiche Person gleicher Platzhalter innerhalb der Datei);
   die App SOLL darauf hinweisen, dass freie Namen und Zusammenhänge nicht vollständig erkannt werden und die Datei vor dem Weitergeben
   geprüft werden muss. Der Export im Klartext SOLL eine ausdrückliche Bestätigung verlangen.
8. Der Export SOLL ein Step-up verlangen (Spec 06, 7.2) und im Verwaltungsprotokoll als `CHAT_BEWERTUNG_EXPORT` ohne Inhalte stehen
   (Zeitraum, Anzahl, Modus geschwärzt/Klartext, Benutzer); die Datei SOLL nur als Download an den anfragenden Benutzer gehen, nicht im
   Archiv abgelegt, nicht per E-Mail versendet und nicht an Dritte übermittelt werden; der Inhaber verantwortet die Weitergabe (revDSG).
9. Die Chat-Seite SOLL den Hinweis zeigen, dass Bewertungen mit Frage und Antwort 12 Monate gespeichert werden und der Inhaber sie
   auswertet (Datenschutzhinweis, kurzer Text über den Sternen oder auf der Hilfeseite «Chat»). Folgeänderung aus Spec 11,
   Entscheid Fabian 04.12.2026 (OD-11): Der Hinweis SOLL klarstellen, dass Steuerwerkzeug-Durchgänge nicht im Gesprächsverlauf
   gespeichert oder in den Bewertungsexport übernommen werden. Die Chat-Seite zeigt ihn
   einmal je Seite, über der ersten Bewertung, nicht bei jeder Antwort (geändert 29.11.2026, Entscheid Fabian).
10. Das Archiv SOLL die Bewertung nie automatisch in Suche, Systemprompt, Rangierung oder Prüfliste einfliessen lassen.
11. Das Archiv SOLL für jedes Kriterium 1 bis 10 ein Cucumber-Szenario `@req-15.x` (`@spec-02`) enthalten, darunter Mandantentrennung,
    fremdes Gespräch (404), Rechte (A24, Geschäftsstelle 403, API-Token 403), Schwärzung (synthetische Daten mit allen genannten
    Mustern), Grenze von 5'000 Zeilen und Löschung nach 12 Monaten; Nachweis des Formats mit einem Schematest gegen `schema.json`.

## Optionen (nicht Teil des Plans, Aufgaben mit `*`)
- I4: eigene Rechnungen als PDF nach AbaNinja importieren (ersetzt Nacherfassung).
- I5: Bankbewegungen aus AbaNinja für «bezahlt am». Entfällt mit AbaNinja (Entscheid 15.11.2026, bestätigt 16.11.2026).
- C3: Archiv-Werkzeuge als MCP-Server für Claude (nur lesend, Token pro Benutzer) — entfällt (Entscheid 18.11.2026).

## Rückverfolgung Konzept → Spec
| Konzept | Requirement |
| --- | --- |
| D7 | 1 |
| S2 | 2 |
| C1 | 3, 5, 6 |
| C2 | 4 |
| B4 | 7 |
| I3 | 8–12 |
| Gate Phase 2 | 13 |
| C3 | 14 |
| Entscheid Fabian 21.11.2026 (Chat-Bewertung) | 15 |

### Requirement 16: Sammelpostfach, Mandant aus dem bestätigten Absender (vorgeschlagen 18.12.2026, Auftrag Fabian; geändert 18.12.2026, Entscheid Fabian: Absender bestimmt den Mandanten, Betreff nur als Gegenprobe)
**User Story:** Als Inhaber möchte ich Belege für verschiedene Mandanten an **eine** gemeinsame Adresse senden; der
Mandant ergibt sich aus meiner Absenderadresse, und ein Mandantencode im Betreff schützt mich davor, aus Versehen von der
falschen Adresse zu senden. Die zugelassenen Absender meines Mandanten möchte ich selbst in den Einstellungen pflegen.

Beispiel (Auftrag Fabian 18.12.2026): Eine Mail von der privaten Adresse des Inhabers landet im Mandanten
`fabian-aschwanden`, eine Mail von einer Adresse der Firma im Mandanten `urinet`. Steht im Betreff `urinet`, die Mail
kommt aber von der privaten Adresse, landet sie in der Quarantäne.

Bezug zu tech.md, Regel 1: Der Mandant stammt nicht aus einer Benutzereingabe, sondern aus der durch den Empfangsserver
bestätigten Absenderadresse (1.4), die genau einem Mandanten zugeordnet ist; sie wirkt wie ein API-Token. Der Betreff
wählt nie einen Mandanten, er kann eine Nachricht nur zurückweisen.

#### Acceptance Criteria
1. Das Archiv SOLL höchstens ein Sammelpostfach führen, das ein Betreiber per Admin-Kommando einrichtet (Host, Port,
   Benutzer, Passwort über die Standardeingabe wie bei Requirement 1); es wird wie die Postfächer nach Requirement 1 alle
   10 Minuten per IMAP über TLS abgerufen. Dasselbe IMAP-Konto SOLL nicht zugleich als Postfach eines Mandanten nach
   Requirement 1 eingerichtet sein (das Kommando lehnt das ab).
2. Das Archiv SOLL den Zielmandanten ausschliesslich aus der nach 1.4 bestätigten Absenderadresse bestimmen: Jede
   zugelassene Adresse gehört zu genau einem aktiven Mandanten (Vergleich ohne Gross-/Kleinschreibung). Ist die Nachricht
   nicht bestätigt oder die Adresse keinem aktiven Mandanten zugeordnet, SOLL das Archiv sie nach `Quarantaene`
   verschieben und nichts erfassen.
3. Gegenprobe Betreff: Antwort- und Weiterleitungspräfixe (`Re:`, `AW:`, `Fwd:`, `FW:`, `WG:`, mehrfach, Gross-/
   Kleinschreibung egal) und Leerraum am Anfang entfernen. Entspricht das erste Wort (gefolgt von Leerraum, `:` oder dem
   Ende) ohne Beachtung der Gross-/Kleinschreibung dem Code eines **anderen** aktiven Mandanten als dem des Absenders,
   DANN SOLL das Archiv die Nachricht in die Quarantäne verschieben und nichts erfassen. Nennt der Betreff den Code des
   Absender-Mandanten oder keinen Mandantencode, wird die Nachricht verarbeitet. Der übrige Betreff geht wie bei 1.2 als
   Hinweis an die KI.
4. Das Archiv SOLL keine Antwort an den Absender senden und im Protokoll nur den Grund (`NICHT_BESTAETIGT`, `ABSENDER`,
   `BETREFF_ABWEICHEND`) und eine gekürzte Message-ID festhalten, nie den Namen eines anderen Mandanten.
5. Nach der Zuordnung SOLL das Archiv die Nachricht im Zielmandanten genau wie eine Nachricht nach 1.2, 1.3, 1.5 und 1.6
   verarbeiten (Quelle `EMAIL`, Eingangskorb, Herkunftsnachweis in `mail_eingang` des Zielmandanten). Die Doppelerfassung
   derselben Message-ID SOLL über alle Mandanten ausgeschlossen sein.
6. Die Mandanten-Einstellungen SOLLEN für Benutzer mit der Rolle Inhaber einen Bereich «E-Mail-Eingang» zeigen: die
   Sammeladresse (nur lesend, keine Zugangsdaten), den Hinweis auf die Gegenprobe im Betreff (Code des Mandanten) und die
   Zulassungsliste. Der Inhaber SOLL Absender hinzufügen und entfernen können: nur vollständige Adressen (keine Domains,
   keine Platzhalter), höchstens 20 je Mandant. Eine Adresse, die bereits einem anderen Mandanten zugeordnet ist, SOLL
   abgelehnt werden, ohne den anderen Mandanten zu nennen («Adresse kann nicht zugelassen werden»). Jede Änderung SOLL im
   Zugriffsprotokoll des Mandanten stehen. Andere Rollen, API-Tokens und Webseiten-Schlüssel SOLLEN die Liste weder lesen
   noch ändern (HTTP 403).
7. Die Zulassungsliste nach 16.6 SOLL je Mandant gespeichert sein und auch für ein Postfach nach Requirement 1 gelten;
   das Admin-Kommando nach Requirement 1 SOLL die Liste weiterhin setzen können und dieselbe Eindeutigkeit einhalten.
8. Nachweis Backend (Aufgabe 38.1) mit synthetischen Nachrichten (GreenMail): Zuordnung beider Beispiele über den
   Absender, Gegenprobe mit passendem, fremdem und fehlendem Mandantencode im Betreff samt Präfixen und Schreibweisen,
   Absender keinem oder einem inaktiven Mandanten zugeordnet, fehlende Bestätigung, doppelte Message-ID über Mandanten,
   Eindeutigkeit der Adresse über Mandanten, Mandantentrennung (Tag-Verbund `MandantenIsolationIT`). Nachweis Einstellungen
   (Aufgabe 38.2): Rechte nach 16.6, Validierung, Höchstzahl, Ablehnung einer fremd zugeordneten Adresse.

Hinweis Betrieb: Absender einer eigenen Domain (z. B. eine Adresse unter `urinet.ch`) gelten nach 1.4 nur als bestätigt, wenn der
Empfangsserver für sie `dmarc=pass` meldet; dafür braucht die Domain einen DMARC-Eintrag. Am 18.12.2026 meldete der
Empfangsserver für `urinet.ch` `dmarc=none`.

