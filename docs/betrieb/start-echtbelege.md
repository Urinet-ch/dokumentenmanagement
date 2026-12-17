# Start mit echten Belegen: Go/No-go

Diese Checkliste war die Entscheidungshilfe für den Start mit echten Belegen (PR #731). Seit dem Entscheid vom
28.11.2026 ist sie die Go/No-go-Liste für Variante B (Spec 01, Aufgabe 31.8). Eine Kopie eines echten Belegs bleibt
ein echter Beleg, auch wenn das Original anderswo führend ist. Ein Häkchen ist erst gesetzt, wenn der verlinkte
Betriebsnachweis vorliegt; eine Spec, ein Test oder diese Checkliste allein belegt keinen erfolgreichen Betrieb.
Betriebswerte (Hostnamen, Adressen, Kapazitäten) gehören nicht in diese Datei.

**Entscheid Fabian 12.12.2026:** Stufe B soll am 18.12. ohne echte Belege starten; echte Eingänge bleiben
geschlossen. Aktiver Penetrationstest und echte Belege folgen erst nach Behebung der hohen Befunde; der Test
benötigt eine getrennte Testinstanz und einen menschlichen Prüfer. Prüfliste Betrieb, passiver ZAP-Lauf und Freigabe des Abschlussberichts folgen vor den ersten echten Belegen; der externe Test 45.4 folgt nach 44.7.
Diese Checkliste bleibt Voraussetzung für die gesonderte Freigabe echter Belege. Der Stufe-A-Lauf für `urinet`
genügte für den Wechsel. Zweitkopie und private Restore-Abdeckung sind durch die Stufe-B-Probe vom 17.12. für beide
Mandanten belegt; Umfang und Grenzen stehen im [Laufprotokoll](./restore-probe-lauf-2026-12.md). Leistungsmessung
31.6 darf nach dem Start erfolgen. Siehe
[Go/No-go-Unterlage](./go-no-go-18-12.md).

## Entscheid 28.11.2026: Variante B

Entschieden von Fabian am 28.11.2026: **Variante B – die bestehende VPS wird produktiv.** Eine zweite VPS (bisher
«Stufe B» als eigene Maschine) wird nicht bestellt. **Entscheid Fabian 11.12.2026:** Go und Stichtag sind neu
18.12.2026 (bisher Go bis 31.12.2026 und Stichtag 01.01.2027); nach der gesonderten Freigabe echter Belege laufen
alle normalen Eingänge ohne
Datumssperre, auch für ältere Belege und Nachzügler nach dem Bestandsimport. Rechnungs- bzw. Belegdatum bestimmt
das Geschäftsjahr und belegt das änderbare Steuerjahr vor; Belege mit Datum 2026 gehören ins Geschäftsjahr 2026,
auch wenn sie erst 2027 eingehen. Der Bestand
2026 ist bis 31.01.2027 importiert (Spec 09, E7). OD-15 bleibt zum bisherigen Termin. Grundlage:
[ADR-020](../adr/ADR-020-produktiv-auf-bestehender-vps.md), Nachtrag 28.11.2026 in
[ADR-010](../adr/ADR-010-plattform-zwei-stufen.md).

Geänderte und neue Kriterien in [Spec 01](../../.kiro/specs/01-archiv-kern/requirements.md):

- Req 16.1, 16.3, 16.15, 16.17, 16.18 und 16.26 geändert: Stufe B ist der Produktivbetrieb auf derselben VPS; der
  Wechsel verwirft die Testdaten der Stufe A und setzt die Stufenwerte der Stufe B, statt eine neue VPS einzurichten.
- Req 16.28 bis 16.31 neu: Netze und Ports, Geheimnisse nur im Archiv, Limits und Alarm, Wiederaufbau auf einer
  neuen VPS.
- Gates als [Aufgaben 31.1 bis 31.10](../../.kiro/specs/01-archiv-kern/tasks.md); Aufgabe 5.11 ist dadurch ersetzt,
  5.4, 5.5, 5.8 und 5.9 sind ergänzt.
- [Spec 09](../../.kiro/specs/09-produktivimport/requirements.md): Req 16.2 und Aufgabe 30.1 verweisen auf diese
  Gates; E7 ist entschieden.

| Variante | Stand |
| --- | --- |
| **A – Pilot mit Kopien, Original führend anderswo** | Nicht gewählt. |
| **B – Bestehende VPS wird produktiv** | **Gewählt am 28.11.2026.** Zulässig nach den geänderten Kriterien, erst nach den Gates unten. |
| **C – Stufe B auf eigener VPS nach Spec** | Nicht gewählt. |

Der laufende Deploy beschreibt bis zum Wechsel Stufe A (`ARCHIV_STUFE: A`); die für 31.7 vorbereitete
Compose-Datei auf dem Branch 31.2 beschreibt Stufe B und darf erst beim Wechsel gemergt und deployt werden.
`ARCHIV_ABLAGE_MAX_SPERRFRIST: P1D` und `ARCHIV_ABLAGE_MANIFEST_MAX_SPERRFRIST: P1D` begrenzen dort die Sperren der
Test-Buckets, damit diese beim Wechsel aufgeräumt werden können. Für Stufe B gelten die produktiven Sperrregeln
(Req 6.11, 15.4): Stufe `B`, Präfix `urinet-archiv-`, keine Höchstfristen, `manifest/` im Modus COMPLIANCE. Die
Werte aus Aufgabe 31.2 sind noch nicht auf `main` und werden erst im Wechsel (31.7) deployt.

### Geschäftsjahr nach Belegdatum

**Stand 16.12.2026:** Die Regel ist für den privaten Mandanten wirksam;
`mandant pruefen` meldete `Belegdatum` `OK`. Der tatsächliche Jahreswechseltest bleibt offen.
Die folgenden Schritte gelten bei künftigen Konfigurationsänderungen.

Standardmässig gilt die Regel nur für `urinet`. Vor dem Deploy die GitHub-Variable
`ARCHIV_MANDANT_GESCHAEFTSJAHR_FOLGT_BELEGDATUM` auf eine kommagetrennte Liste ohne Leerzeichen setzen,
zum Beispiel `urinet,<privat-code>`; den Platzhalter durch den tatsächlichen Mandanten-Code ersetzen.
Bestehende Einträge müssen erhalten bleiben. Der Deploy-Workflow übergibt die Variable bereits ins
Bundle und an den API-Dienst (`.github/workflows/infomaniak-deploy.yml`; PR #1340). Der Patch
[`geschaeftsjahr-deploy-workflow.diff`](./geschaeftsjahr-deploy-workflow.diff) ist damit überholt und
nicht erneut anzuwenden. Nach dem Deploy über den freigegebenen Betriebsweg prüfen, dass die Variable
mit der vollständigen Mandantenliste in der Umgebung des API-Dienstes angekommen ist.
Ungültige Codes verhindern den Start; die Einstellung vor dem Deploy prüfen. Die Konfiguration ändert
keine bereits gespeicherten Geschäftsjahre. Der Jahresexport setzt weiterhin mindestens eine aktive
Dokumentart mit der Gruppe `finanz` voraus.

## Go/No-go-Checkliste

Die Punkte bis einschliesslich Aufgabe 31.8 müssen vor dem ersten echten Beleg (Spec 09, Aufgabe 30.1) mit dem
genannten Beleg nachgewiesen sein. Die Punkte danach folgen zu den jeweils genannten Zeitpunkten. Die Checkboxen
bleiben offen, bis Fabian den Betriebsnachweis geprüft hat. Vorgehen und offene Bedienwege stehen im
[Wechseldrehbuch](./wechsel-stufe-b.md); vor dem Wechsel sind dessen Voraussetzungen zu prüfen, der endgültige
Go/No-go folgt erst nach dem Wechsel. Die ausgefüllte
[Wechselprotokoll-Vorlage](../abnahme/wechsel-stufe-b-vorlage.md) und geschützte Einzelprotokolle tragen die
Betriebsnachweise. Vorlagen, Anleitungen und Repo-Tests allein sind keine Betriebsnachweise.

### Stand am 17.12.2026: Nachweise, Zuständigkeit und Termin

| Punkt | Stand und Beleg | Zuständig und Termin |
| --- | --- | --- |
| 31.2 – Stufenwerte und Prüfungen | Offen: Der Deploy ist dokumentiert, aber die übrigen tatsächlichen Stufenwerte und Prüfungen sind hier nicht als abgeschlossen belegt. | Fabian/Infra; Ist-Stand gegen freigegebene Konfiguration prüfen und im Wechselprotokoll belegen. |
| 31.3 – Speicher und Schutz | Teilweise erledigt: Der zweite Stufe-A-Messlauf und die Netzprüfung sind im [Messbericht](../spikes/stufe-a-speicher.md) dokumentiert. Offen: tatsächliche Stufe-B-Netze und übrige Schutzprüfungen. | Fabian/Infra; tatsächliche Konfiguration prüfen und im Wechselprotokoll belegen. |
| 31.4 – Sicherung und Restore-Probe | Teilweise erledigt: Die Zweitkopie und Restore-Abdeckung beider Mandanten sind durch die Stufe-B-Probe vom 17.12. belegt. Umfang und Grenzen: [Laufprotokoll](./restore-probe-lauf-2026-12.md). Offen bleiben die dort genannten Ergänzungen; insbesondere 31.9 ist ein späteres, separates Gate. | Fabian/Infra/QA; nur die offenen Prüfpunkte gemäss Laufprotokoll und Spec 01 nachweisen. |
| 31.5 – Überwachung | Offen: Die Zustellung der Auftragsalarm-Mail sowie die übrigen noch nicht belegten Überwachungsprüfungen. | Fabian/Infra; Alarmzustellung und Betriebsprüfungen aus [Überwachung Stufe B](./ueberwachung-stufe-b.md) im Betriebsnachweis festhalten; bis dahin täglich manuell prüfen. |
| 31.6 – Leistungsmessung | Offen; nach Entscheid vom 11.12. darf die Messung nach dem Start erfolgen und ist kein Wechsel- oder Go-Gate. | Fabian/Infra; freigegebenes Messprojekt und Messbericht nach [Vorbereitung Stufe B](./leistungsmessung-stufe-b.md). |
| 29.10 – synthetischer Probelauf | Offen als Gate-Abnahme; der dokumentierte lokale Probelauf ist kein Betriebsnachweis. | Fabian/QA; freigegebenen Probelauf und Ergebnis im Abnahmeprotokoll nachweisen. |
| 31.7 – Wechsel und Bereinigung | Teilweise erfolgt: Das [Go/No-go-Dokument](./go-no-go-18-12.md) hält die Bereinigung der A-Volumes und den noch bestehenden A-Test-Bucket fest. Ein vollständiges Inventar, alle nötigen Freigaben und der geschützte Betriebsnachweis sind hier nicht belegt. | Fabian/Infra; verbleibenden Bestand und Freigaben im Wechselprotokoll nachweisen. |
| 44.7 – Security-Abnahme | Offen: Prüfliste Betrieb, passive Baseline und Freigabe des Abschlussberichts; sie sind vor echten Belegen erforderlich. | Review/Zweitlesung und Fabian; Nachweise und Freigabe im Abschlussbericht dokumentieren. |
| 31.8 – Go/No-go für echte Belege | Offen: Ein geplanter Entscheid oder eine Checkliste ist keine Go-Freigabe. | Fabian/QA; erst nach Prüfung der geltenden Gates im Wechselprotokoll ausdrücklich entscheiden. |

### Einzelvoraussetzungen: Status, Zuständigkeit und Nachweis

«Offen» bedeutet, dass auf `main` kein ausreichender Betriebsnachweis vorliegt; Repo-Tests, Anleitungen und
geplante Schritte ersetzen ihn nicht. «Teilweise» grenzt belegte Teilschritte ausdrücklich von offenen
Voraussetzungen ab. Der Betriebsnachweis gehört ins geschützte Wechselprotokoll; hier stehen nur Status und
Verweis.

| Voraussetzung | Status auf `main` und Beleg | Zuständig; offener Nachweis |
| --- | --- | --- |
| Req 16.1 – Stufe-B-Deploy und Plattform | Teilweise: Der Deploy ist im [Go/No-go](./go-no-go-18-12.md) und [Laufprotokoll](./restore-probe-lauf-2026-12.md) dokumentiert. Die vollständige Prüfung der Laufzeitbedingungen ist damit nicht belegt. | Fabian/Infra; tatsächlichen Stand und Health nach freigegebenem Verfahren prüfen und im Wechselprotokoll belegen. |
| Req 6.11, 15.4 – produktive Sperren und Bucket-Schutz | Offen: Der Laufbericht nennt Probe-Buckets; daraus folgt kein Nachweis der produktiven Bucket-Zuordnung und Schutzkonfiguration. | Fabian/Infra; produktives Ziel und wirksame Sperren nach [Wechseldrehbuch](./wechsel-stufe-b.md) und [Prüfliste Betrieb](../sicherheit/pruefliste-betrieb.md) prüfen und protokollieren. |
| Req 15.3 – produktive Zeitstempel | Offen: Die Probe-Manifeste belegen nicht den ersten produktiven Manifest-Eintrag samt beiden Zeitstempeln. | Fabian/Infra; TSA-Probe und ersten produktiven Manifest-Nachweis nach [Wechseldrehbuch](./wechsel-stufe-b.md) dokumentieren. |
| Req 16.7–16.10 – Datenstandort, Schlüssel und Deploy | Offen: Die dafür nötigen Gesamtnachweise sind nicht im [Laufprotokoll](./restore-probe-lauf-2026-12.md) enthalten. | Fabian/Infra; freigegebene Konfiguration, Deploy- und Gate-Nachweise nach [Prüfliste Betrieb](../sicherheit/pruefliste-betrieb.md) und Wechselprotokoll belegen. |
| Req 16.11–16.14 – Migrationen, Architektur, CI und Abdeckung | Offen: Der Wiederherstellungslauf ist kein vollständiger CI-Nachweis für den deployten Commit. | Backend/QA; vollständigen CI-Nachweis des deployten Commits und die erforderlichen Prüfergebnisse zuordnen. |
| Req 16.18, 16.28–16.31 – Ressourcen, Schutz und Wiederaufbau | Offen: Der Laufbericht belegt keine vollständige Stufe-B-Ressourcenmessung, Schutzprüfung oder Wiederaufbauübung auf einem neuen Server. | Fabian/Infra; Messung, Betriebsprüfungen und Wiederaufbau gemäss [Prüfliste Betrieb](../sicherheit/pruefliste-betrieb.md) nachweisen. |
| Req 16.2, 16.8 – Sicherung und Zweitkopie | Teilweise: Restore aus der Zweitkopie und Abdeckung beider Mandanten sind am 17.12. belegt ([Laufprotokoll](./restore-probe-lauf-2026-12.md)). Die vollständige Sicherungskette, Aufbewahrung und der negative `forget`-Test sind damit nicht erledigt. | Fabian/Infra; offene Sicherungsprüfungen nach [Offene Bedienwege](./offene-bedienwege.md) und Spec 01 im Betriebsnachweis festhalten. |
| Req 16.3, 16.23–16.25, 16.27 – Restore-Probe und Alarm | Teilweise: Die B-Probe aus der Zweitkopie deckt beide Mandanten ab. Grenzen und nicht belegte Fälle stehen im [Laufprotokoll](./restore-probe-lauf-2026-12.md). | Fabian/Infra/QA; ergänzende erforderliche Prüfungen und Alarmierung nach Spec 01 nachweisen; 31.9 bleibt ein späteres Gate. |
| Req 16.4–16.5, 31.5 – Überwachung und Alarmierung | Offen: Die Zustellung der Auftragsalarm-Mail und übrige noch nicht belegte Betriebsprüfungen sind offen ([Go/No-go](./go-no-go-18-12.md)). | Fabian/Infra; Zustellung und Betriebsalarmierung im Überwachungsnachweis belegen; bis dahin täglich manuell prüfen. |
| Öffentliche Go-Probe | Offen: In den vorliegenden Unterlagen ist kein Laufnachweis ausgewiesen. | Fabian/QA; Probe nach [Go-Probe](./go-probe.md) vor Go und nach Deploy durchführen und protokollieren. |
| Req 16.6, 16.12 – Verfahren und Notfallunterlagen | Offen: Prüfung, Freigabe und Versiegelung sind nicht nachgewiesen. | Fabian; Dokumente gemäss [Prüfliste Betrieb](../sicherheit/pruefliste-betrieb.md) prüfen und Abschluss dokumentieren. |
| Req 16.15, 16.17, 16.19 – Testdaten und Bereinigung | Teilweise: Das [Go/No-go](./go-no-go-18-12.md) hält fest, dass A-Volumes gelöscht sind und der A-Test-Bucket noch besteht. Ein vollständiges Inventar und der abgeschlossene Bereinigungsnachweis fehlen. | Fabian/Infra; verbleibenden Testbestand und alle Bereinigungsnachweise im Wechselprotokoll prüfen und freigeben. |
| Spec 09 – Geschäftsjahr und Steuerjahr | Teilweise: Die Regel ist für den privaten Mandanten wirksam; der tatsächliche Jahreswechseltest bleibt offen (siehe Abschnitt «Geschäftsjahr nach Belegdatum»). | Fabian/QA; Jahreswechsel und fachliche Kriterien prüfen und im Abnahmeprotokoll nachweisen. |
| Spec 13, Req 8.2 – Security-Abnahme 44.7 | Offen: Die Prüfliste Betrieb, die Abnahme und Freigabe des Abschlussberichts bleiben gemäss [Go/No-go](./go-no-go-18-12.md) ausstehend. | Review/Zweitlesung/Fabian; erforderliche Nachprüfung und Freigabe im Abschlussbericht dokumentieren. |
| Aufgabe 31.8 – Go für echte Belege | Offen: Der Entscheid ist nicht erteilt; ein Go ohne echte Belege öffnet keine Eingänge. | Fabian/QA; nach Prüfung aller Pflichtnachweise gesondert im Wechselprotokoll entscheiden. |
| Req 16.16, 16.26 – Leistungsmessung 31.6 | Offen und nach dem Start zulässig; kein Wechsel- oder Go-Gate (Entscheid 11.12.2026). | Fabian/Infra; freigegebenes Messprojekt durchführen und Messbericht gemäss [Vorbereitung Stufe B](./leistungsmessung-stufe-b.md) ablegen. |
| Aufgabe 31.9 – spätere Restore-Probe | Offen: Die Probe erfolgt nach dem Echtbeleg-Probelauf und vor dem Bestandsimport; sie ist nicht die am 17.12. bestandene Probe. | Fabian/Infra/QA; freigegebene Gate-Kopie und Quellstufe prüfen und die Probe gemäss [Laufprotokoll](./restore-probe-lauf-2026-12.md) und Spec 01 nachweisen. |
| Aufgabe 5.8 – Übernahme und Abnahme | Offen: Die Abnahme nach Spec 09 ist nicht belegt. | Fabian/QA; Realitätsprüfung, Auffindbarkeit, Prüflauf und Mandantentrennung im Abnahmeprotokoll belegen. |

Der [Laufnachweis](./restore-probe-lauf-2026-12.md) beschreibt den erfolgreichen Stufe-A-Lauf vom 15.12. sowie
die Stufe-B-Probe vom 17.12. und deren Grenzen. Der zweite Lauf belegt die Zweitkopie und die Restore-Abdeckung
beider Mandanten; er belegt weder alle ergänzenden 31.4-Prüfungen noch die spätere Probe 31.9.

Die Reihenfolge samt Abbruchkriterien und Rückwegen ist in
[Go/No-go am 18.12.2026](./go-no-go-18-12.md) festgehalten. Sie ersetzt weder die Aufgabenliste noch den
Betriebsnachweis. Bei einem offenen oder nicht belegten Gate bleibt es beim No-go; die Checkboxen werden dadurch
nicht vorab abgehakt.

**16.12., Fabian / Infra / QA:** Nach den übrigen Wechselvoraussetzungen Schreibstopp und letzten Upload
protokollieren. Kein letzter Stufe-A-Deploy. Der Stufe-A-Lauf für `urinet` genügt für den Wechsel;
seine offenen Ergänzungen folgen auf B vor echten Belegen.

**17.12., Fabian / Infra:** Den am 16.12. um 13:22 Uhr protokollierten Stufe-A-Stopp, den letzten A-Upload
und die fehlende Containerbindung an A-Volumes nachweisen. Danach erst nach Ablauf aller Sperren und
mindestens 24 Stunden seit dem letzten tatsächlichen Upload Inventar freigeben und Testdaten bereinigen.
Keine Stopp-, Start- oder Statusprüfung auf die laufende Stufe B anwenden. Bei fehlendem Nachweis oder
unklarem Zeitablauf verschieben. Bei einer Abweichung Eingänge geschlossen halten, Korrektur per PR und
freigegebenem Deploy-Weg; kein Rückbau auf A. Siehe
[Wechseldrehbuch](./wechsel-stufe-b.md#reihenfolge-nach-tagen).

### Verschobene Nachweise vor 31.8

Die folgenden Punkte sind vor der gesonderten Freigabe für echte Belege zu belegen; sie sind nicht durch
den Wechsel oder das Go ohne echte Belege erfüllt (Entscheide Fabian 16.12.2026):

- **44.7:** Prüfliste Betrieb, passiver ZAP-Lauf und Freigabe des Abschlussberichts.
- **31.4:** Zweitkopie und Restore-Abdeckung beider Mandanten auf B sind am 17.12. belegt
  ([Laufprotokoll](./restore-probe-lauf-2026-12.md)); offene Ergänzungen bleiben gemäss diesem Protokoll und
  Spec 01 vor echten Belegen erforderlich.
- **31.5:** Alarm für fehlgeschlagene Aufträge einrichten und seine Zustellung nachweisen; bis dahin täglich manuell prüfen. Die übrigen Überwachungsnachweise bleiben vor dem Wechsel erforderlich.

Weitere offene Pflichtnachweise dieser Checkliste bleiben geschuldet. Die spätere Restore-Probe 31.9
nach dem Echtbeleg-Probelauf und vor dem Bestandsimport ist davon getrennt.

### Entscheide

- [ ] **Aufgabe 31.1 – Entscheide:** Am 28.11.2026 entschieden von Fabian: verfehlte Leistungsziele als Entscheid an
  Fabian (16.17, 16.26); eigenes Netz für Traefik und das Archiv (16.28);
  Zugangsdaten und Schlüssel der Stufe A bleiben (16.29); Restore-Probe mit angehaltener API im Wartungsfenster
  (16.30); Spec 09, E11. Zielzeit für den Wiederanlauf: ein Arbeitstag (16.31, 30.11.2026). Beleg:
  [Aufgabe 31.1](../../.kiro/specs/01-archiv-kern/tasks.md) und datierte Einträge in den
  [Requirements](../../.kiro/specs/01-archiv-kern/requirements.md). Entscheid Fabian 11.12.2026: Die
  Leistungsmessung darf nach dem Start erfolgen und ist kein Wechsel- oder Go-Gate.

### Plattform, Daten und Deploy

- [ ] **Req 16.1 – Plattform:** Stufe B läuft auf der bestehenden VPS vollständig aus der freigegebenen
  Compose-Konfiguration hinter Traefik; API und Keycloak sind unter den vorgesehenen Domains erreichbar. Beleg:
  Deploy-Protokoll; [Wechseldrehbuch, Schritte 9–10](./wechsel-stufe-b.md) und
  [Aufgaben 31.2 und 31.7](../../.kiro/specs/01-archiv-kern/tasks.md).
- [ ] **Req 6.11, 15.4 – produktive Sperren:** Stufe `B`, Präfix `urinet-archiv-`, keine Höchstfristen; produktiver
  Bucket mit Versionierung, Object Lock und Bucket Policy (Deny auf `s3:BypassGovernanceRetention`). Beleg:
  Deploy- und Konfigurationsprotokoll; [Wechseldrehbuch, Schritte 8–9](./wechsel-stufe-b.md) und
  [Prüfliste Betrieb](../sicherheit/pruefliste-betrieb.md). **Offen:** freigegebener Bedienweg für Anlage und Prüfung
  der Zielzuordnung und der wirksamen Provider-Berechtigungen; die Anlage- und Prüfbefehle stehen im Drehbuch,
  Schritt 8. [Aufgabe 31.7](../../.kiro/specs/01-archiv-kern/tasks.md).
- [ ] **Req 15.3 – Zeitstempeldienst angebunden:** vor dem ersten produktiven Archivieren. Beleg: erstes Manifest mit
  Zeitstempeln; [Wechseldrehbuch, Schritt 12](./wechsel-stufe-b.md). **Offen:** konkreter Bedienweg für die
  TSA-Probe. [Aufgabe 31.7](../../.kiro/specs/01-archiv-kern/tasks.md).
- [ ] **Req 16.7–16.10 – Datenstandort, Schlüssel und Deploy:** Speicher, Datenbank und KI liegen bei Infomaniak;
  CI-Logs enthalten keine Dokumentinhalte; der Sicherungslauf transportiert nur serverseitig verschlüsselte Daten;
  Secrets liegen nur als Dateien unter `/run/secrets/`; der Deploy erfolgt ausschliesslich über den geprüften
  GitHub-Actions-Workflow. Beleg: freigegebene Konfiguration und Deploy-Lauf;
  [Wechseldrehbuch](./wechsel-stufe-b.md), [Prüfliste Betrieb](../sicherheit/pruefliste-betrieb.md),
  [tech.md, Regeln 6–7](../../.kiro/steering/tech.md), [ADR-008](../adr/ADR-008-sicherung-zweitkopie.md).
- [ ] **Req 16.11, 16.13–16.14 – Migrationen, Architektur und Tests:** Migrationen bleiben mit dem Vorgänger
  kompatibel; die ArchUnit- und Req-Szenarien laufen in der CI grün. Beleg: CI für den deployten Commit;
  [Wechseldrehbuch, Schritt 9](./wechsel-stufe-b.md).

### Schutzmassnahmen der geteilten VPS

- [ ] **Req 16.28 – Netze und Ports:** Auf Stufe A hängen am Netz «web» nur `api` und `kc`; in den internen Netzen des Archivs
  hängen nur Container des Archivs; kein veröffentlichter Port ausser dem nach Spec 09, 1.6 freigegebenen Eingang;
  ab Stufe B hängen `api` und `kc` nur am internen Netz und am eigenen Netz von Traefik und Archiv (Aufgabe 31.10), an dem
  keine andere App hängt; `sftp` (Spec 09) hängt am internen Netz und am eigenen Netz von Traefik und Archiv, nie
  am Netz «web»; kein Container einer anderen App erreicht einen Dienst des Archivs an Traefik vorbei. Beleg:
  Netzprüfung auf der VPS im Wechselprotokoll; [Prüfliste Betrieb](../sicherheit/pruefliste-betrieb.md),
  [Wechseldrehbuch, Schritt 10](./wechsel-stufe-b.md) und
  [Aufgaben 31.3 und 31.10](../../.kiro/specs/01-archiv-kern/tasks.md).
  Die Netzprüfung aus 31.3 ist am 11.12.2026 bestanden
  ([Messbericht](../spikes/stufe-a-speicher.md)); die Stufe-B-Netze sind beim Wechsel zu prüfen.
- [ ] **Req 16.29 – Geheimnisse nur im Archiv:** Secret-Dateien nur in den Diensten des Archivs, die sie brauchen;
  keine geteilten Zugänge mit anderen Apps; Zugangsdaten, Daten- und Manifest-Schlüssel der Stufe A bleiben (Entscheid 28.11.2026), darum keine Testbenutzer,
  Test-API-Tokens oder Test-Webseiten-Schlüssel übrig; privater
  Probe-Schlüssel nur root-lesbar. Beleg: Wechselprotokoll (nur Namen); Test der Compose-Datei aus 31.2;
  [Prüfliste Betrieb](../sicherheit/pruefliste-betrieb.md) und
  [Wechseldrehbuch, Schritte 5 und 10–11](./wechsel-stufe-b.md).
- [ ] **Req 16.18, 16.30 – Ressourcen:** Speichermessung aus 1.10 mit 3040 MiB / 1.7 CPU inklusive `sftp` und Werkzeug-Dienst abgeschlossen
  (Entscheid Fabian 12.12.2026; zuvor 2400 MiB / 1.7 CPU), ohne Speicherabbruch und ohne kranke andere App; Budget eingehalten; Alarm bei
  Speicherabbruch oder kranker anderer App eingerichtet. Beleg: Messbericht und Alarmprotokoll;
  [Messanleitung Stufe A](./speichermessung-stufe-a.md), [Prüfliste Betrieb](../sicherheit/pruefliste-betrieb.md),
  [Aufgaben 31.3 und 31.5](../../.kiro/specs/01-archiv-kern/tasks.md).
  Stufe A und Stufe B haben je ein Budget von 3040 MiB / 1.7 CPU inklusive `sftp` und Werkzeug-Dienst (Entscheid Fabian 12.12.2026); der API-Dienst
  erhält 1024 MiB (#1202; Req 16.18, 16.30). Der zweite Messlauf mit Werkzeug-Dienst ist am 11.12.2026 bestanden,
  er erfasste nur die Lastphase ([Messbericht](../spikes/stufe-a-speicher.md)). **Offen:** Nachweis des
  Stufe-B-Budgets und Alarm; siehe
  [Restore-Nachweise, Werkzeug-Dienst](../abnahme/restore-probe-nachweise.md).
- [ ] **Req 16.31 – Wiederaufbau:** Die Anleitung beschreibt den Wiederaufbau auf einer neuen VPS. Beleg:
  [docs/wiederherstellung.md](../wiederherstellung.md) und [Prüfliste Betrieb](../sicherheit/pruefliste-betrieb.md).
  **Offen:** Die Wiederherstellungsanleitung beschreibt die Datenwiederherstellung, aber noch keinen vollständigen
  konkreten Ablauf für den Wiederaufbau auf einer neuen VPS.

### Sicherung, Wiederherstellung und Betrieb

- [ ] **Req 16.2, 16.8 – Sicherung:** Der tägliche Export umfasst Archiv- und Keycloak-Datenbank, Realm,
  Bucket-Zuwachs und Manifest-Schlüssel; Chiffrate werden an die vorgesehenen Empfänger verschlüsselt und mit restic
  auf die Zweitkopie geschrieben; der tägliche Zugang kann nur anhängen. Die Aufbewahrung (30 Tages-, 12 Monats-
  und 10 Jahresstände, Bucket-Zuwächse vom Ausdünnen ausgenommen) gilt ab dem Wechsel. Beleg: Sicherungsprotokoll,
  Gate-Bericht; [Sicherungsanleitung](../../deploy/backup/README.md),
  [Restore-Nachweise zu 31.4](../abnahme/restore-probe-nachweise.md) und
  [Aufgabe 31.4](../../.kiro/specs/01-archiv-kern/tasks.md),
  [ADR-008](../adr/ADR-008-sicherung-zweitkopie.md). **Erledigt:** Die Wiederherstellung aus der Zweitkopie
  einschliesslich der privaten Restore-Abdeckung ist für die Probe vom 17.12. im
  [Laufprotokoll](./restore-probe-lauf-2026-12.md) belegt. **Offen:** der negative `forget`-Test und weitere
  nicht durch diesen Lauf belegte Sicherungsprüfungen; siehe [Offene Bedienwege](./offene-bedienwege.md).
- [ ] **Req 16.3, 16.23–16.25, 16.27 – Restore-Probe:** Die Wiederherstellung ist in einer Testumgebung vollständig
  durchgespielt, einschliesslich Zählvergleich nach Spec 04, 13.7 und Alarm bei rotem oder zu altem Lauf.
  Der Stufe-A-Lauf für `urinet` genügte für den Wechsel (Entscheid 16.12.). **Erledigt:** Die Stufe-B-Probe vom
  17.12. aus der Zweitkopie belegt die Restore-Abdeckung beider Mandanten; Umfang und Grenzen siehe
  [Laufprotokoll](./restore-probe-lauf-2026-12.md). Beleg: Restore-Protokoll und
  [docs/wiederherstellung.md](../wiederherstellung.md),
  [Restore-Nachweise und offene Systemprüfungen](../abnahme/restore-probe-nachweise.md),
  [Restore-Diagnose](./restore-probe-diagnose.md) und [Aufgabe 31.4](../../.kiro/specs/01-archiv-kern/tasks.md).
  Für die Probe gilt nach Req 16.30 der Entscheid vom 05.12.2026: 2048 MiB / 0.6 CPU bei angehaltener API;
  gleichzeitig weiterlaufende Dienste einschliesslich `werkzeuge` sind zusätzlich zu berücksichtigen.
  **Offen:** ergänzende Nachweise zu Fehlerfällen und weiteren Grenzen gemäss Laufprotokoll sowie der jeweils
  geforderte Betriebsnachweis zur verwendeten Probe-Konfiguration. Der Lauf vom 17.12. belegt nicht die
  Wiederherstellung seither gelöschter Versionen, grosse Bestände, einen Wiederanlauf auf einem neuen Server oder
  Aufgabe 31.9. Die Stufe-A-Probe belegt keine strenge Sperrprüfung für Stufe B.
- [ ] **Req 16.4–16.5 – Health, Kennzahlen und Alarme:** Interne Health und Kennzahlen sowie Alarme für lang
  verarbeitete oder fehlerhafte Aufträge, fehlgeschlagene Sicherungen, fehlende Manifeste, endgültig gescheiterte
  Prüfläufe und JVM-Speicherschwellen sind angebunden und geprüft. Bekannte Lücke nach Entscheid 28.11.2026: keine
  eigene externe Prüfung des Anmelde-Hosts. Beleg: Monitoring- und Alarmprotokoll;
  [Aufgaben 5.6, 5.9 und 31.5](../../.kiro/specs/01-archiv-kern/tasks.md), [docs/alarme.md](../alarme.md),
  [Überwachung der Erreichbarkeit](./ueberwachung-erreichbarkeit.md) und
  [Prüfliste Betrieb](../sicherheit/pruefliste-betrieb.md). **Offen:** konkreter Bedienweg für die Prüfung des
  Infra-Monitorings; siehe [Wechseldrehbuch, Schritt 12](./wechsel-stufe-b.md).
- [ ] **Öffentliche Go-Probe:** Vor dem Go und nach jedem Deploy die [Probe](./go-probe.md) ausführen.
  Sie prüft Liveness und die öffentliche Sperre der Readiness; die interne Readiness bleibt separat nachzuweisen.
- [ ] **Req 16.6, 16.12 – Verfahren und Notfallunterlagen:** Die freigegebene Verfahrensbeschreibung und
  versiegelte Notfallunterlagen sind vorhanden; keine Zugangsdaten stehen im Repository. Beleg: freigegebene
  Dokumente und dokumentierte Prüfung; [Verfahrensbeschreibung](../verfahrensbeschreibung.md),
  [Notfallunterlagen](../notfall/notfallunterlagen.md), [Prüfliste Betrieb](../sicherheit/pruefliste-betrieb.md)
  und [Aufgaben 5.7 und 5.10](../../.kiro/specs/01-archiv-kern/tasks.md). Prüfung und Freigabe der Entwürfe sowie
  das Ausfüllen und Versiegeln der Notfallunterlagen sind offen.
### Wechsel und Übernahme

- [ ] **Req 16.15, 16.17, 16.19 – Testdaten verworfen:** Test-Buckets der Stufe A nach Ablauf aller Sperren und frühestens
  24 Stunden nach dem letzten Upload vollständig geleert und gelöscht, Archiv- und Keycloak-Datenbank leer neu (Testbenutzer weg), Testschlüsselpaar
  verworfen; bestätigen, dass Stufe A nur synthetische oder anonymisierte Daten enthielt. Keine Testdatensätze müssen
  erhalten oder übernommen werden. Beleg: Wechselprotokoll;
  [Wechseldrehbuch, Schritte 3–7 und 10](./wechsel-stufe-b.md),
  [synthetischer Probelauf](./probelauf-synthetisch.md) und
  [Aufgabe 31.7](../../.kiro/specs/01-archiv-kern/tasks.md). **Offen:** durchgehender Schreibschutz bei Deploy
  und Sicherung sowie freigegebener Leerstart der Datenbanken; die Werkzeuge im Drehbuch decken Stopp und
  Bucket-Bereinigung ab, das lesende Werkzeug nur einen Teil des Inventars.
- [ ] **Spec 09, Req 16.8 – Geschäfts- und Steuerjahr:** Die Zuordnung nach Rechnungs- bzw. Belegdatum ist umgesetzt
  und automatisiert für Bestätigung, Vollständigkeitsbericht und Jahresexport geprüft; das Steuerjahr wird aus dem
  Datum vorbelegt und bleibt für begründete Korrekturen änderbar. Eine fachliche Dublettenwarnung verwirft nichts
  automatisch; eine berechtigte Person kann nach Req 11.6 manuell verwerfen. Fabian prüft den Steuerjahresabschluss
  vor dem Go. Beleg: grüner CI-Lauf und fachlicher Nachweis; [Aufgabe 29.11](../../.kiro/specs/09-produktivimport/tasks.md).
- [ ] **Spec 13, Req 8.2 – Security Review der Priorität 1 abgenommen:** jeder Bereich der Priorität 1 mit
  Abdeckungsnotiz, Prüfliste Betrieb ausgefüllt, kein Befund «kritisch» oder «hoch» offen, jeder Befund «mittel»
  nachgeprüft oder von Fabian angenommen (Entscheid Fabian 07.12.2026, E2). Beleg: freigegebener Bericht;
  [Prüfliste Betrieb](../sicherheit/pruefliste-betrieb.md) und
  [Spec 13, Aufgaben 44.4–44.7](../../.kiro/specs/13-security-review/tasks.md).
- [ ] **Aufgabe 31.8 – Go:** alle Punkte oben abgehakt; Ergebnis im Wechselprotokoll;
  [Wechseldrehbuch, Schritt 13](./wechsel-stufe-b.md). Bei No-go kein echter Beleg; Fabian entscheidet über
  Stichtag und Massnahmen.

### Nach dem Go

- [ ] **Req 16.16, 16.26 – Leistungsziele:** Messung 31.6 bleibt geschuldet, darf aber nach dem Start erfolgen
  (Entscheid Fabian 11.12.2026); ein verfehltes Ziel ist Fabian als Entscheid vorzulegen. Beleg: Messbericht;
  [Messvorbereitung Stufe B](./leistungsmessung-stufe-b.md). **Offen:** Termin, freigegebenes Messprojekt-Ziel und
  Hybrid-Nachweis; die Anleitung berücksichtigt Werkzeug-Dienst und Budget noch nicht vollständig.
- [ ] **Aufgabe 31.9 – Restore-Probe auf Stufe B:** nach dem Probelauf mit echten Belegen und vor dem Import des
  Bestands grün. Beleg: Restore-Protokoll; [Restore-Nachweise](../abnahme/restore-probe-nachweise.md) und
  [Wechseldrehbuch, Schritt 11](./wechsel-stufe-b.md). **Offen:** freigegebener Weg zur Gate-Compose-Kopie und
  Umstellung der Quellstufe auf B.
- [ ] **Aufgabe 5.8 – Übernahme und Abnahme:** über Spec 09, Welle 30; Realitätsprüfung erneut gelaufen, Stichprobe
  auffindbar, Prüflauf grün, Mandantentrennung geprüft. Beleg: Abnahmeprotokoll;
  [Spec 09, Aufgabe 30.5](../../.kiro/specs/09-produktivimport/tasks.md).

## Zeitplan (Richtwerte, rückwärts vom Stichtag)

| Bis | Schritt |
| --- | --- |
| 02.12.2026 | 31.1 Zielzeit für den Wiederanlauf – erledigt: ein Arbeitstag (entschieden 30.11.2026) |
| 09.12.2026 | 31.10 eigenes Netz für Traefik und das Archiv (Infra-Repo) |
| vor echten Belegen | Prüfliste Betrieb, passiver ZAP-Lauf und Freigabe des Abschlussberichts zu 44.7 nachweisen |
| nach dem Wechsel, vor echten Belegen | Die Zweitkopie und private Restore-Abdeckung sind am 17.12. belegt; verbleibende 31.4-Ergänzungen und Alarmzustellung 31.5 gemäss Laufprotokoll und Überwachungsnachweis abschliessen; bis zum Alarm täglich manuell prüfen |
| vor dem Wechsel | Übrige Wechselvoraussetzungen einschliesslich synthetischem Probelauf 29.10 abschliessen |
| 16.12.2026 | Schreibstopp Stufe A; ab Schreibstopp keine Uploads mehr. Der Lauf 31.4 für `urinet` vom 15.12. genügt für den Wechsel |
| 17.12.2026 | Ohne weiteren A-Deploy nach Ablauf aller Sperren und frühestens 24 Stunden seit dem letzten Upload Testbestand bereinigen, anschliessend B deployen |
| 18.12.2026 | Geplantes Go/No-go Stufe B ohne echte Belege; echte Eingänge bleiben geschlossen |
| Termin offen | Nach 44.7 und Behebung der hohen Befunde: aktiver Penetrationstest mit getrennter Testinstanz und menschlichem Prüfer sowie gesondertes Go 31.8 für echte Belege |
| nach gesondertem Go, vor Bestandsimport | Echtbeleg-Probelauf 30.1, danach 31.9 Restore-Probe auf Stufe B; reguläre Eingänge gemäss 30.2 |
| Termin offen, auch nach Start | 31.6 Leistungsmessung |
| 31.01.2027 | Bestand 2026 importiert (Spec 09, 30.3, 30.4) |

**Fristprüfung:** Das Datum allein garantiert die Frist nicht. Schreibstopp und letzten Upload
protokollieren; sind 24 Stunden oder Sperren noch nicht abgelaufen, Bereinigung und B-Deploy verschieben.
Keine Sperre umgehen oder verkürzen. Ein tägliches oder beim Start erzeugtes Manifest kann die Frist verlängern.

## Nicht oder nur mit Aufwand umkehrbar

- Echte Belege auf der VPS lassen sich nicht dadurch «zurücknehmen», dass das Original anderswo führend bleibt.
- Object Lock verhindert das vorzeitige Löschen bzw. Verkürzen aktiver Sperren im produktiven Bucket. Eine spätere
  Entscheidung für einen anderen Umgang hebt bestehende Sperren nicht auf; die Zweitkopie kann Daten zusätzlich
  aufbewahren. Siehe [ADR-007](../adr/ADR-007-unveraenderbarkeit-governance.md) und
  [ADR-008](../adr/ADR-008-sicherung-zweitkopie.md).
- Das Verwerfen der Testdaten der Stufe A (Buckets, Datenbanken) ist endgültig; es betrifft nur Testdaten.
- Ein späterer Umzug auf eine eigene VPS bleibt möglich (Wiederaufbau nach Req 16.31), ist aber ein eigener Entscheid.
- Die Angaben zu einer eigenen Stufe-B-VPS (4/4/80, 4/8/160) in älteren Spec-Stellen sind seit dem Entscheid vom
  28.11.2026 historisch.
