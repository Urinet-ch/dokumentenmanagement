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
genügt für den Wechsel; Zweitkopie und privater Mandant folgen auf B vor echten Belegen. Leistungsmessung 31.6 nach dem Start. Siehe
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

### Stand am 12.12.2026: Nachweise, Zuständigkeit und Termin

| Punkt | Stand und Beleg | Zuständig und Termin |
| --- | --- | --- |
| 31.2 – Stufenwerte und Prüfungen | In `tasks.md` offen; die Compose-Datei auf `main` beschreibt weiterhin Stufe A. Der Repo-Stand ersetzt weder Merge noch Deploy. | Backend/Infra; Repo-Prüfungen bis 11.12., Merge und Deploy erst im Wechsel am 17.12. |
| 31.3 – Speicher und Schutz | Fabian bestätigte am 11.12. den zweiten Messlauf und die Netzprüfung; dokumentiert in [Messbericht](../spikes/stufe-a-speicher.md). Die Prüfung der Stufe-B-Netze bleibt beim Wechsel offen. | Fabian/Infra; erneute Netzprüfung beim Wechsel am 17.12. |
| 31.4 – Sicherung und Restore-Probe | Der erfolgreiche Stufe-A-Lauf für `urinet` vom 15.12. genügt für den Wechsel (Entscheid 16.12.); Zweitkopie und private Abdeckung sind offen. [Laufnachweis](./restore-probe-lauf-2026-12.md). | Fabian/Infra; offene Nachweise auf B vor echten Belegen. |
| 31.5 – Überwachung | Offen; #1222 ist Vorbereitung, kein Betriebsnachweis. Alarme für fehlgeschlagene Aufträge nach dem Wechsel einrichten und bis dahin täglich manuell prüfen. | Fabian/Infra; Alarme für fehlgeschlagene Aufträge vor echten Belegen. |
| 31.6 – Leistungsmessung | Offen; PR #1172 ist Draft. Nach Entscheid vom 11.12. darf die Messung nach dem Start erfolgen und ist kein Wechsel- oder Go-Gate. | Fabian/Infra; Termin noch festzulegen, Messung bleibt geschuldet. |
| 29.10 – synthetischer Probelauf | Offen; das Ergebnisprotokoll ist noch kein Betriebsnachweis. | Fabian/QA; vor dem Schreibstopp am 16.12. |
| 31.7 – Wechsel und Bereinigung | Offen. PR #1209 ist gemergt und liefert Stopp-/Bereinigungswerkzeuge; die Ausführung, das vollständige Inventar und das Wechselprotokoll fehlen weiterhin. | Fabian/Infra; geplant 17.12., nur nach Ablauf aller Sperren und mindestens 24 Stunden seit dem letzten Upload. |
| 44.7 – Security-Abnahme | Prüfliste Betrieb, passiver ZAP-Lauf und Freigabe des Abschlussberichts sind offen; sie blockieren den Wechsel nicht. Aktiver Penetrationstest nach 44.7 und Behebung der hohen Befunde. | Review/Zweitlesung und Fabian; offene Nachweise vor echten Belegen. |
| 31.8 – Go/No-go für echte Belege | Offen. PR #1192 ist eine gemergte Checkliste mit Nachweisquellen, kein Go-Nachweis. | Fabian/QA; gesondert nach 31.7 und der Security-Abnahme. |

**Nachtrag 15.12.2026:** Ein Systemlauf war für `urinet` auf Stufe A erfolgreich.
Der [Laufnachweis](./restore-probe-lauf-2026-12.md) hält auch die Grenzen fest;
Der Lauf genügt für den Wechsel; Zweitkopie und private Abdeckung bleiben offen und sind auf B vor echten Belegen nachzuweisen (Entscheid Fabian 16.12.2026).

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
- **31.4:** Zweitkopie sowie Sicherung und Restore-Probe mit Abdeckung des privaten Mandanten auf B.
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
  [ADR-008](../adr/ADR-008-sicherung-zweitkopie.md). **Offen:** freigegebene Bedienwege für den Zweitkopie-Test
  einschliesslich des negativen `forget`-Tests.
- [ ] **Req 16.3, 16.23–16.25, 16.27 – Restore-Probe:** Die Wiederherstellung ist in einer Testumgebung vollständig
  durchgespielt, einschliesslich Zählvergleich nach Spec 04, 13.7 und Alarm bei rotem oder zu altem Lauf.
  Der Stufe-A-Lauf für `urinet` genügt für den Wechsel (Entscheid 16.12.); die offenen Nachweise für Zweitkopie
  und privaten Mandanten folgen auf B vor echten Belegen. Beleg: Restore-Protokoll und
  [docs/wiederherstellung.md](../wiederherstellung.md),
  [Restore-Nachweise und offene Systemprüfungen](../abnahme/restore-probe-nachweise.md),
  [Restore-Diagnose](./restore-probe-diagnose.md) und [Aufgabe 31.4](../../.kiro/specs/01-archiv-kern/tasks.md).
  Für die Probe gilt nach Req 16.30 der Entscheid vom 05.12.2026: 2048 MiB / 0.6 CPU bei angehaltener API;
  gleichzeitig weiterlaufende Dienste einschliesslich `werkzeuge` sind zusätzlich zu berücksichtigen.
  **Stand 15.12.:** Ein Stufe-A-Systemlauf war für `urinet` erfolgreich.
  **Offen:** vollständiger Nachweis einschliesslich Zweitkopie, Messung und Fehlerfälle sowie die tatsächlich vom
  Gate verwendete Probe-Compose-Kopie. Die Stufe-A-Probe belegt keine strenge Sperrprüfung für Stufe B.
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
| nach dem Wechsel, vor echten Belegen | Zweitkopie und private Restore-Abdeckung sowie Alarm für fehlgeschlagene Aufträge 31.5 nachweisen; bis dahin täglich manuell prüfen |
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
