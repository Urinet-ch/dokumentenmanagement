# Entscheidvorlage für Fabian: Spec 08 «Löschung nach revDSG»

**Status:** Entscheidvorlage zum Entwurf vom 27.11.2026. Keine Rechtsauskunft und keine Änderung der Spec. Die Empfehlungen sind vorsichtige technische Zwischenstände; rechtliche Zulässigkeit, Fristen und Ausnahmen sind mit einer Fachperson zu klären.

Bitte die Punkte einzeln beantworten. Eine Auswahl gibt die Spec nicht automatisch frei: nötige Änderungen an bestehenden Requirements oder Entscheiden werden ausdrücklich nachgeführt.

## Rechtlicher Rahmen dieser Vorlage

Spec 08 bezeichnet revDSG als Rahmen, nennt aber keine einzelne Bestimmung daraus. Spec 01 nennt Art. 958f OR für die Aufbewahrung und Art. 9 GeBüV für den Nachweis der Integrität. Daraus wird hier keine Aussage abgeleitet, welche Pflicht im Einzelfall Vorrang hat oder welche Frist für einen Datenort gilt. Wo diese Einordnung eine Variante verändert, steht «mit Fachperson klären».

## Entscheide

### 1. Auslöser des Löschvorgangs

**Frage:** Sollen Fristablauf, ein geprüftes Löschbegehren oder beide Ereignisse einen Löschvorgang auslösen?

- **A — Nur Fristablauf.** **Recht:** Ändert keine bestehende Frist; die Behandlung eines Begehrens bleibt offen und ist mit Fachperson zu klären. **Betrieb:** Kandidaten werden periodisch geprüft, Begehren starten keinen eigenen Lauf. **Aufwand:** gering.
- **B — Nur geprüftes Begehren.** **Recht:** Verlangt eine fachliche Prüfung, bevor eine Löschung freigegeben wird; Anspruch und Frist sind mit Fachperson zu klären. **Betrieb:** Abgelaufene Bestände bleiben ohne Begehren liegen. **Aufwand:** mittel.
- **C — Beide, mit gemeinsamer Prüfung (Empfehlung).** **Recht:** Fristablauf oder Begehren ist nur ein Auslöser, nie die rechtliche Freigabe; Vorrang und Fristberechnung bleiben fachlich zu klären. **Betrieb:** Ein Prüf- und Ausführungsweg für beide Fälle. **Aufwand:** mittel.

**Empfehlung:** C. Es trennt das Erkennen eines möglichen Falls von der Freigabe und entspricht dem im Entwurf vorgesehenen Kandidaten- und Prüfprozess.

**Betroffene Kriterien:** Spec 08, Requirements 1.1–1.3; design.md «Vorgeschlagener Ablauf», Schritt 1, und «Varianten und Entscheide», Punkt 1.

### 2. Zuständigkeit für Prüfung und Freigabe

**Frage:** Welche Rolle darf Identität und Umfang eines Begehrens prüfen und die Ausführung freigeben?

- **A — Inhaber prüft und gibt frei.** **Recht:** Keine Aussage zur gesetzlichen Vertretungs- oder Prüfpflicht; mit Fachperson klären. **Betrieb:** Ein bestehender Mandantenverantwortlicher, ohne neue Rolle. **Aufwand:** gering.
- **B — Inhaber gibt frei, zweite berechtigte Person prüft mit.** **Recht:** Trennung der Aufgaben ist eine Prozessentscheidung, keine rechtliche Bestätigung; Zugriffsrechte auf Personendaten sind mit Fachperson zu klären. **Betrieb:** Vier-Augen-Prüfung mit möglichem Wartepunkt. **Aufwand:** mittel bis hoch.
- **C — Inhaber gibt frei; eine Fachperson wird bei Rechts- oder Fristfragen beigezogen (Empfehlung).** **Recht:** Unklare Einordnungen werden nicht technisch entschieden; die Fachperson ersetzt nicht die interne Freigabe. **Betrieb:** Eskalation nur bei definierten Zweifeln. **Aufwand:** mittel.

**Empfehlung:** C als Prozessentwurf. Die bestehende Rolle `inhaber` bleibt für die Freigabe zuständig; wer beigezogen werden muss und welche Fälle darunterfallen, ist mit Fachperson zu bestimmen.

**Betroffene Kriterien:** Spec 08, Requirement 1.4 und Requirement 3.3; design.md «Vorgeschlagener Ablauf», Schritte 2 und 4, sowie die offene Rollenfrage in «Varianten und Entscheide», Punkt 1.

### 3. Fristen und Ausnahmen je Datenart

**Frage:** Wie soll die Spec mit einer Datenart umgehen, deren anwendbare Aufbewahrungsfrist oder Ausnahme noch nicht geklärt ist?

- **A — Bestehende Regeln vorläufig anwenden und strittige Fälle zurückstellen (Empfehlung).** **Recht:** Behauptet nicht, die bestehende Regel löse jeden revDSG-Fall; Vorrang von revDSG, OR und GeBüV ist mit Fachperson zu klären. **Betrieb:** Unsichere Fälle bleiben sichtbar offen. **Aufwand:** mittel.
- **B — Eine zentrale Fristentabelle erst nach fachlicher Prüfung festlegen.** **Recht:** Jede Frist erhält eine dokumentierte Grundlage; die Grundlage muss eine Fachperson bestätigen. **Betrieb:** Einheitliche Prüfung nach Eintrag der Regeln. **Aufwand:** hoch, da Datenarten und Ausnahmen erfasst werden müssen.
- **C — Ungeklärte Datenarten bis zu einem späteren Entscheid generell behalten.** **Recht:** Vermeidet eine voreilige Löschung, entscheidet aber nicht, ob oder wie lange die Aufbewahrung erforderlich ist; mit Fachperson klären. **Betrieb:** Rückstand und Datenbestand können wachsen. **Aufwand:** kurzfristig gering, langfristig hoch.

**Empfehlung:** A als Übergang, ohne daraus eine abschliessende Fristenregel abzuleiten. Fristen und Ausnahmen für jeden Datenort müssen vor der Umsetzung fachlich geprüft werden.

**Betroffene Kriterien:** Spec 08, Requirements 1.3, 2.1–2.7 und 3.1; design.md «Vorgeschlagener Ablauf», Schritt 3, und «Noch zu klären», erster Punkt.

### 4. Historische Wissensseiten-Versionen

**Frage:** Wie sind frühere Seitenversionen zu behandeln, wenn sie Inhalte oder Bezüge zu einem gelöschten Quelldokument enthalten?

- **A — Alte Versionen unverändert behalten und nur die aktuelle Fassung prüfen.** **Recht:** Die alte Fassung bleibt abrufbar; dies darf nicht als vollständige Löschung dargestellt werden und ist mit Fachperson zu klären. **Betrieb:** Geringer Eingriff in Versionierung und Nachweise. **Aufwand:** gering.
- **B — Betroffene alte Versionen nach Freigabe physisch entfernen.** **Recht:** Ob und unter welchen Bedingungen das zulässig oder nötig ist, ist mit Fachperson zu klären. **Betrieb:** Konflikt mit der bisherigen INSERT-only-Regel und bereits gebundenen Manifest-Hashes. **Aufwand:** hoch, samt Migration und Nachweisfolgen.
- **C — Neue Versionen so speichern, dass ihr Inhalt später gezielt unlesbar gemacht werden kann; alte Versionen separat behandeln.** **Recht:** Ob Schlüsselvernichtung als Löschung genügt, ist mit Fachperson zu klären. **Betrieb:** Erfordert Schlüsselverwaltung; löst den Altbestand nicht rückwirkend. **Aufwand:** sehr hoch.

**Empfehlung:** C nur als Option für neue Versionen untersuchen. Für bestehende Versionen keine Löschung versprechen, bis eine fachlich geprüfte Behandlung samt Manifestfolgen entschieden ist.

**Betroffene Kriterien:** Spec 08, Requirement 2.2; Spec 04, Requirement 15.5; design.md «Dateninventar», «Varianten und Entscheide», Punkt 2, und die Referenz auf Spec 04.

### 5. Korrekturbeispiele `ki_beispiel`

**Frage:** Welche Korrekturbeispiele sind zu entfernen oder aufzubewahren, wenn sie sowohl die betroffene Quelle als auch weitere Personen oder Partner betreffen?

- **A — Nur Beispiele mit direkter `dokument_id`-Verknüpfung entfernen.** **Recht:** Personen- oder Drittpersonenbezug über weitere Merkmale kann verbleiben; Zulässigkeit ist mit Fachperson zu klären. **Betrieb:** Einfach anhand der Quelle auffindbar. **Aufwand:** gering.
- **B — Beispiele mit betroffener `dokument_id` und `partner_id` einbeziehen.** **Recht:** Weitergehende Entfernung kann Datensätze mit Bezug zu Dritten treffen; Umfang und Ausnahme sind mit Fachperson zu klären. **Betrieb:** Breiterer Such- und Prüfbereich. **Aufwand:** mittel.
- **C — Personenmerkmale gezielt entfernen und übrige Korrekturwerte behalten.** **Recht:** Ob die verbleibenden Werte ausreichend anonym sind, darf nicht angenommen werden; mit Fachperson klären. **Betrieb:** Erfordert Herkunft pro Feld und Prüfung der Ableitbarkeit. **Aufwand:** hoch.

**Empfehlung:** B als Prüf- und Auskunftsumfang, nicht als automatische Löschregel. Das entspricht dem offenen Hinweis in Spec 01; eine Ausweitung auf weitere Beispiele braucht eine fachliche Prüfung.

**Betroffene Kriterien:** Spec 08, Requirement 2.3; Spec 01, Requirements 7.7 und 7.9 sowie design.md «Open Points»; Spec 08, design.md «Varianten und Entscheide», Punkt 3.

### 6. Gespräche vor Ablauf der zwölf Monate

**Frage:** Darf oder muss ein freigegebenes Begehren Gesprächsdaten vor dem bestehenden Löschziel von zwölf Monaten entfernen?

- **A — Zwölf Monate unverändert anwenden.** **Recht:** Ob das bei einem konkreten Begehren genügt, ist mit Fachperson zu klären. **Betrieb:** Keine Änderung am bestehenden Ablauf. **Aufwand:** gering.
- **B — Gespräch und zugehörige Inhalte bei Freigabe vollständig früher löschen.** **Recht:** Zulässigkeit, Ausnahmen und Nachweis sind mit Fachperson zu klären. **Betrieb:** Alle Nachrichten, Quellen und Tokenangaben müssen zusammen behandelt werden. **Aufwand:** mittel bis hoch; Spec 02 müsste angepasst werden.
- **C — Inhalte früher entfernen, einen inhaltsarmen Nachweis separat behandeln.** **Recht:** Welche Kennungen im Nachweis bleiben dürfen und wie lange, ist mit Fachperson zu klären. **Betrieb:** Benötigt getrennte Lebenszyklen für Gespräch und Nachweis. **Aufwand:** hoch.

**Empfehlung:** A bis zu einem ausdrücklichen Entscheid; C als mögliche spätere Richtung prüfen. Keine frühere Löschung implementieren, ohne Spec 02 und den Nachweisumfang abzustimmen.

**Betroffene Kriterien:** Spec 08, Requirements 2.4 und 3.4; Spec 02, Requirement 3.4; design.md «Varianten und Entscheide», Punkt 4.

### 7. Protokoll- und Versionsdaten nach Fristende

**Frage:** Welche Protokoll- und Versionsdaten dürfen nach ihrer Frist gelöscht oder minimiert werden?

- **A — Bestehende Aufbewahrung und INSERT-only-Regeln unverändert anwenden (Empfehlung als Zwischenstand).** **Recht:** Ob eine weitere Aufbewahrung erforderlich oder zulässig ist, bleibt mit Fachperson zu klären. **Betrieb:** Keine Änderung an Manifest- und Protokollabläufen. **Aufwand:** gering.
- **B — Personenbezüge nach Ablauf der bestätigten Frist entfernen oder minimieren.** **Recht:** Erfordert die fachliche Klärung, ob dies mit den Aufbewahrungspflichten vereinbar ist. **Betrieb:** Änderungen an Datenbankregeln und Beweisführung; historische Hashes dürfen nicht stillschweigend umgeschrieben werden. **Aufwand:** hoch.
- **C — Personenbezüge verschlüsseln und nach Frist den Schlüssel verwerfen.** **Recht:** Ob dies eine rechtlich ausreichende Behandlung ist, ist mit Fachperson zu klären. **Betrieb:** Schlüssel und Sicherungen müssen getrennt verwaltet werden. **Aufwand:** sehr hoch.

**Empfehlung:** A bis zu einer ausdrücklich freigegebenen Änderung. B oder C nur mit datiertem Entscheid zu Spec 01 und geklärten Folgen für bereits manifestierte Daten.

**Betroffene Kriterien:** Spec 08, Requirements 2.5 und 3.4; Spec 01, Requirements 10.3, 10.9 und 15.1; design.md «Varianten und Entscheide», Punkt 5.

### 8. Sicherungen mit bereits gelöschten Inhalten

**Frage:** Wie und wann sollen bestehende Sicherungsstände ersetzt oder ausgedünnt werden, wenn sie Daten enthalten, die im Produktivbestand gelöscht wurden?

- **A — Reguläres Ende der Sicherungsstände abwarten.** **Recht:** Ob eine Löschung bis dahin als abgeschlossen gelten darf, ist mit Fachperson zu klären. **Betrieb:** Betroffene Inhalte bleiben in Wiederherstellungsständen verfügbar. **Aufwand:** kurzfristig gering.
- **B — Bereinigten Sicherungsstand erstellen, Wiederherstellung prüfen und ältere betroffene Stände danach kontrolliert ausdünnen.** **Recht:** Zeitpunkt und Nachweis der Ausdünnung sind mit Fachperson zu klären. **Betrieb:** Benötigt einen geprüften Ablauf und darf nicht zu einer unvollständigen Wiederherstellung führen. **Aufwand:** hoch.
- **C — Daten je Objekt verschlüsseln und den passenden Schlüssel verwerfen.** **Recht:** Ob dies als Löschung zählt, ist mit Fachperson zu klären. **Betrieb:** Jede Sicherung und Wiederherstellung muss die Schlüsseltrennung erhalten. **Aufwand:** sehr hoch und architektonisch umfassend.

**Empfehlung:** B als zu prüfende Zielvariante, da sie die Wiederherstellbarkeit ausdrücklich einbezieht. Bis der Ablauf festgelegt und geprüft ist, darf ein Vorgang nicht allein aufgrund der Löschung im Produktivbestand als vollständig gelten.

**Betroffene Kriterien:** Spec 08, Requirement 2.6; Spec 01, Requirement 16.2; design.md «Dateninventar», «Varianten und Entscheide», Punkt 6.

### 9. `benutzer_verzeichnis` und Keycloak-Identitäten

**Frage:** Sollen `benutzer_verzeichnis` und das zugehörige Keycloak-Konto im selben Löschlauf gelöscht werden oder getrennten Lebenszyklen folgen?

- **A — Beide Datenorte im selben Lauf löschen.** **Recht:** Konflikt mit den bestehenden Append-only- und Aufbewahrungsvorgaben für `benutzer_verzeichnis`; Zulässigkeit ist mit Fachperson zu klären. **Betrieb:** Einheitlicher Löschlauf, aber Änderungen an bestehenden Regeln nötig. **Aufwand:** hoch.
- **B — Beide in Prüfung und Auskunft aufnehmen, bestehende Lebenszyklen vorläufig getrennt lassen (Empfehlung).** **Recht:** Keine Aussage darüber, ob die jeweilige Aufbewahrung rechtlich genügt; mit Fachperson klären. **Betrieb:** Das Verzeichnis und das Konto werden unabhängig nach ihren bisherigen Regeln behandelt. **Aufwand:** gering bis mittel.
- **C — Keycloak-Konto separat behandeln und einen möglichen späteren Umgang mit dem Verzeichniseintrag nach Ablauf prüfen.** **Recht:** Frist, Minimierung und Auskunft brauchen fachliche Klärung. **Betrieb:** Zwei gekoppelte, aber getrennt nachweisbare Prozesse. **Aufwand:** hoch.

**Empfehlung:** B als Zwischenstand, wie im Entwurf vorgesehen. Keine automatische Löschung oder Minimierung, bevor Spec 01, Spec 06 und die rechtliche Einordnung abgestimmt sind.

**Betroffene Kriterien:** Spec 08, Requirements 2.7 und 4.4; Spec 01, Requirement 10.10; Spec 06, Requirements zum Benutzerlebenszyklus; design.md «Dateninventar» und «Varianten und Entscheide», Punkt 8.

### 10. Kennungen und Aufbewahrung des Löschbelegs

**Frage:** Welche personenbezogenen Kennungen darf der Löschbeleg enthalten und wie lange darf er aufbewahrt werden?

- **A — Nur Vorgangskennung, Datenkategorien, Ergebnis und nicht rückführbare Referenzen.** **Recht:** Ob diese Angaben als ausreichender Nachweis gelten und ob sie wirklich nicht rückführbar sind, ist mit Fachperson zu klären. **Betrieb:** Wenig personenbezogener Inhalt. **Aufwand:** mittel, falls Referenzen getrennt verwaltet werden.
- **B — Erforderliche Personenkennung befristet mitführen, Dauer nach bestätigter Regel.** **Recht:** Erforderlichkeit und Frist sind mit Fachperson zu klären. **Betrieb:** Nachweis bleibt einem Fall zuordenbar. **Aufwand:** mittel.
- **C — Umfangreiche Identifikatoren dauerhaft zur späteren Prüfung speichern.** **Recht:** Dauer und Erforderlichkeit sind ungeklärt und mit Fachperson zu klären. **Betrieb:** Einfachere spätere Zuordnung, aber mehr personenbezogene Daten im Bestand. **Aufwand:** kurzfristig gering, langfristig höher.

**Empfehlung:** A als Gestaltungsziel für einen inhaltsarmen Beleg; ob dies genügt und welche Frist gilt, muss eine Fachperson festlegen. Keine gelöschten Inhalte in den Beleg kopieren.

**Betroffene Kriterien:** Spec 08, Requirements 3.3 und 3.4; Spec 01, Requirements 10.9 und 15.1; design.md «Varianten und Entscheide», Punkt 5.

### 11. Identitätsprüfung und Auskunft über Drittdaten

**Frage:** Wie sollen Identität, Frist, Form und mögliche Schwärzungen einer Auskunft geprüft und freigegeben werden?

- **A — Vollständig manuelle Prüfung und Zusammenstellung.** **Recht:** Frist, Form und Umfang bleiben durch eine Fachperson zu klären. **Betrieb:** Einzelfallkontrolle, mehr Bearbeitungszeit. **Aufwand:** mittel.
- **B — Archiv erstellt einen Datenkategorien-Bericht, eine berechtigte Person prüft und gibt ihn frei (Empfehlung).** **Recht:** Keine automatisierte Rechtsentscheidung; Schwärzungen und Fristen sind mit Fachperson zu klären. **Betrieb:** Wiederholbarer Ablauf mit menschlicher Kontrolle. **Aufwand:** mittel bis hoch.
- **C — Vollständige Rohdaten automatisiert ausgeben.** **Recht:** Risiko einer Offenlegung von Daten Dritter; Zulässigkeit ist mit Fachperson zu klären. **Betrieb:** Schnell, aber kaum Einzelfallkontrolle. **Aufwand:** technisch mittel, fachlich riskant.

**Empfehlung:** B. Keine automatische, unredigierte Herausgabe; die rechtlichen Prüfschritte, Fristen und Schwärzungsregeln vor Umsetzung mit Fachperson festlegen.

**Betroffene Kriterien:** Spec 08, Requirements 4.1–4.3; design.md «Varianten und Entscheide», Punkt 7.

### 12. Identitätsattribute in der Auskunft

**Frage:** Welche Einzelwerte des Archiv-Benutzerverzeichnisses und des Keycloak-Kontos gehören in die Auskunft, und welche Sicherheitsdaten müssen ausgeschlossen bleiben?

- **A — Nur Datenkategorien, Herkunft und Status nennen.** **Recht:** Ob eine Auskunft ohne Einzelwerte genügt, ist mit Fachperson zu klären. **Betrieb:** Geringes Offenlegungsrisiko. **Aufwand:** gering.
- **B — Für den bestätigten Datensatz grundlegende Identitätsattribute ausweisen und Sicherheitsdaten ausschliessen (Empfehlung).** **Recht:** Welche Attribute auszugeben sind, ist mit Fachperson zu klären; die Spec nennt vorhandene Identitätsattribute, entscheidet aber nicht über Sicherheitsdaten. **Betrieb:** Benötigt eine geprüfte Feldliste. **Aufwand:** mittel.
- **C — Alle vorhandenen Identitätsattribute aus beiden Datenorten ausgeben.** **Recht:** Umfang und Drittdatenrisiko sind mit Fachperson zu klären. **Betrieb:** Höchste Vollständigkeit, aber mögliche Ausgabe nicht benötigter Werte. **Aufwand:** mittel.

**Empfehlung:** B als Entwurfsrichtung; vorab eine Feldliste festlegen und mit Fachperson bestätigen. Sicherheits- und Anmeldedaten nicht pauschal als Auskunftsfelder behandeln.

**Betroffene Kriterien:** Spec 08, Requirements 2.7 und 4.4; design.md «Dateninventar» und «Varianten und Entscheide», Punkt 8.

### 13. Weitere interne Datenorte im Inventar

**Frage:** Welche zusätzlichen persistenten oder temporären Datenorte innerhalb des Archivs müssen verbindlich geprüft werden?

- **A — Nur die bereits aufgelisteten Datenorte berücksichtigen.** **Recht:** Nicht erfasste Kopien könnten im Löschumfang fehlen; Vollständigkeit ist mit Fachperson zu klären. **Betrieb:** Einfaches Inventar, aber abhängig von der Aktualität der Liste. **Aufwand:** gering.
- **B — Auch Caches, temporäre Dateien, Analyse- und Exportdateien sowie materialisierte Ableitungen erfassen (Empfehlung).** **Recht:** Keine Löschung behaupten, solange ein bekannter Datenort ungeprüft ist; die erforderliche Reichweite ist mit Fachperson zu bestätigen. **Betrieb:** Datenorte müssen je Vorgang geprüft und nachweisbar bereinigt werden. **Aufwand:** mittel bis hoch.
- **C — Datenorte nur im Einzelfall suchen und dokumentieren.** **Recht:** Vollständigkeit hängt von der jeweiligen Prüfung ab; mit Fachperson zu klären. **Betrieb:** Kein dauerhaft gepflegtes Inventar. **Aufwand:** zunächst gering, je Fall hoch.

**Empfehlung:** B mit einem versionierten Inventar der Datenorte und einer Prüfung seiner Vollständigkeit vor Abschluss jedes Laufs.

**Betroffene Kriterien:** Spec 08, Requirements 2.1, 2.2 und 3.1; design.md «Dateninventar» und «Noch zu klären», erster Punkt.

### 14. Datenorte und Kopien ausserhalb des aufgelisteten Archivs

**Frage:** Welche externen Systeme, Empfänger oder Kopien müssen in Inventar, Auskunft und Löschbeleg aufgenommen werden?

- **A — Nur im Archiv selbst gespeicherte Datenorte einschliessen.** **Recht:** Reichweite für Empfänger und Kopien ist mit Fachperson zu klären. **Betrieb:** Enger Umfang, externe Kopien bleiben separat. **Aufwand:** gering.
- **B — Bekannte externe Empfänger und Kopien als eigene Datenorte erfassen und deren Behandlung nachhalten (Empfehlung).** **Recht:** Verantwortlichkeit und erforderliche Schritte je Empfänger sind mit Fachperson zu klären. **Betrieb:** Abhängigkeiten und Rückmeldungen müssen im Vorgang sichtbar bleiben. **Aufwand:** mittel bis hoch.
- **C — Externe Datenorte fallweise ergänzen.** **Recht:** Eine fallweise Prüfung kann Lücken lassen; Kriterien sind mit Fachperson zu definieren. **Betrieb:** Keine vollständige Grundliste, dafür Einzelfallarbeit. **Aufwand:** pro Fall mittel bis hoch.

**Empfehlung:** B für alle bekannten Datenorte; die genaue Grenze des Auftrags und die Behandlung weiterer Empfänger mit Fachperson klären. Keine unbekannten Systeme oder Pflichten voraussetzen.

**Betroffene Kriterien:** Spec 08, Requirements 2.6, 4.1 und 3.3; design.md «Noch zu klären», letzter Punkt.

### 15. Rückmeldung bei Bearbeitung, Ablehnung oder Zurückstellung

**Frage:** Wie soll die betroffene Person über Eingang, Ergebnis, Zurückstellung und Auskunft informiert werden?

- **A — Manuelle Rückmeldung ohne festgelegte Status- oder Textbausteine.** **Recht:** Inhalt, Form und Frist sind mit Fachperson zu klären. **Betrieb:** Flexibel, aber uneinheitlich und schwer nachzuverfolgen. **Aufwand:** kurzfristig gering.
- **B — Geprüfte Textbausteine nennen Status, Ergebnis, Grund einer Zurückstellung und nächsten Schritt (Empfehlung).** **Recht:** Vorgeschriebene Formulierungen und Fristen sind mit Fachperson zu bestätigen. **Betrieb:** Einheitliche Kommunikation, ohne eine Rechtsentscheidung zu automatisieren. **Aufwand:** mittel.
- **C — Automatische Rückmeldung mit vollständiger Begründung aus dem Vorgang.** **Recht:** Risiko, ungeprüfte oder fremde Personendaten offenzulegen; mit Fachperson zu klären. **Betrieb:** Schnell, aber abhängig von korrekten und freigegebenen Daten. **Aufwand:** mittel bis hoch.

**Empfehlung:** B mit menschlicher Freigabe, bis die nötigen Fristen, Form und Inhalte fachlich geklärt sind.

**Betroffene Kriterien:** Spec 08, Requirements 3.1–3.4 und 4.1–4.3; design.md «Vorgeschlagener Ablauf», Schritte 1, 4, 6 und 7, sowie «Noch zu klären», zweiter Punkt.

## Verweise

- [Spec 08 – Requirements](../../.kiro/specs/08-loeschung-revdsg/requirements.md) und [Design](../../.kiro/specs/08-loeschung-revdsg/design.md)
- [Spec 01 – Requirements](../../.kiro/specs/01-archiv-kern/requirements.md) und [Design](../../.kiro/specs/01-archiv-kern/design.md)
- [Spec 02 – Requirements](../../.kiro/specs/02-abgleich-chat/requirements.md)
- [Spec 04 – Requirements](../../.kiro/specs/04-wissensbasis/requirements.md)
- [Spec 06 – Requirements](../../.kiro/specs/06-verwaltung-einstellungen-benutzer/requirements.md)
