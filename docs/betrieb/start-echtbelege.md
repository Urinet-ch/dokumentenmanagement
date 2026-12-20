# Start mit echten Belegen: Go/No-go

Diese Checkliste war die Entscheidungshilfe für den Start mit echten Belegen (PR #731). Seit dem Entscheid vom
28.11.2026 ist sie die Go/No-go-Liste für Variante B (Spec 01, Aufgabe 31.8). Eine Kopie eines echten Belegs bleibt
ein echter Beleg, auch wenn das Original anderswo führend ist. Ein Häkchen ist erst gesetzt, wenn der verlinkte
Betriebsnachweis vorliegt; eine Spec, ein Test oder diese Checkliste allein belegt keinen erfolgreichen Betrieb.
Betriebswerte (Hostnamen, Adressen, Kapazitäten) gehören nicht in diese Datei.

**Stand 20.12.2026:** Fabian hat am 18.12. das Go für Stufe B ohne echte Belege erteilt; echte Eingänge bleiben
geschlossen. Die passive Staging-Baseline ist dokumentiert (#1468); alle Punkte der Prüfliste Betrieb sind belegt
oder durch Entscheid gedeckt. Fabians Abnahme der Prüfliste und die Freigabe des Abschlussberichts bleiben vor den
ersten echten Belegen offen. **Entscheid Fabian 19.12.2026:** Version 1.0
gilt erst mit der Freigabe für echte Belege (31.8). Der aktive externe Penetrationstest folgt nach dem Start,
bis Ende März 2027, auf einer getrennten Testinstanz.
Upload und Mail sind ab dem gesonderten Go zulässig; der Scan-Eingang erst nach dem erfolgreich ausgewerteten
Probestapel 29.10. Der SFTP-Dienst läuft weiter; dies ist eine organisatorische Regel, keine technische Sperre.
Fabian hat die aktuelle Verfahrensbeschreibung am 20.12.2026 freigegeben; der Treuhänder liest sie nach dem Go bis
spätestens 31.01.2027 gegen. Das Gegenlesen bleibt offen.
Diese Checkliste bleibt Voraussetzung für die gesonderte Freigabe echter Belege. Der Stufe-A-Lauf für `urinet`
genügte für den Wechsel. Die Sicherung vom 20.12.2026 war von 16:57 bis 17:12 erfolgreich und ist in der
Zweitkopie enthalten. Die Restore-Probe vom selben Tag, 17:18 bis 17:42, bestand für beide Mandanten aus dieser
Zweitkopie; je 34 Versionen, Sperrprüfung und Prüflauf mit 0 Abweichungen. Siehe
[Restore-Nachweis](../abnahme/restore-probe-nachweise.md). Leistungsmessung 31.6 darf nach dem Start erfolgen. Siehe
[Go/No-go-Unterlage](./go-no-go-18-12.md).

## Entscheid 28.11.2026: Variante B

Entschieden von Fabian am 28.11.2026: **Variante B – die bestehende VPS wird produktiv.** Eine zweite VPS (bisher
«Stufe B» als eigene Maschine) wird nicht bestellt. **Entscheid Fabian 11.12.2026:** Go und Stichtag sind neu
18.12.2026 (bisher Go bis 31.12.2026 und Stichtag 01.01.2027); nach der gesonderten Freigabe echter Belege laufen
die freigegebenen Eingänge ohne Datumssperre, auch für ältere Belege und Nachzügler nach dem Bestandsimport.
Scan bleibt bis zum erfolgreich ausgewerteten Probestapel ausgesetzt (Entscheid 19.12.2026). Rechnungs- bzw. Belegdatum bestimmt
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

Stufe B ist ausgerollt; die vollständigen Stufenwerte und Schutzprüfungen bleiben nach
den Einzelvoraussetzungen und dem geschützten Wechselprotokoll nachzuweisen.

### Geschäftsjahr nach Belegdatum

**Stand 16.12.2026:** Die Regel ist für den privaten Mandanten wirksam;
`mandant pruefen` meldete `Belegdatum` `OK`. Der tatsächliche Jahreswechseltest bleibt offen.
Die folgenden Schritte gelten bei künftigen Konfigurationsänderungen.

Standardmässig gilt die Regel nur für `urinet`. Vor dem Deploy die GitHub-Variable
`ARCHIV_MANDANT_GESCHAEFTSJAHR_FOLGT_BELEGDATUM` auf eine kommagetrennte Liste ohne Leerzeichen setzen,
zum Beispiel `urinet,<privat-code>`; den Platzhalter durch den tatsächlichen Mandanten-Code ersetzen.
Bestehende Einträge müssen erhalten bleiben. Der Deploy-Workflow übergibt die Variable bereits ins
Bundle und an den API-Dienst (`.github/workflows/infomaniak-deploy.yml`; PR #1340).
Nach dem Deploy über den freigegebenen Betriebsweg prüfen, dass die Variable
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

### Stand am 20.12.2026: Nachweise, Zuständigkeit und Termin

Der Stand zu 31.4, 31.5, 31.6, 44.7 und 31.8 steht bei den
[Einzelvoraussetzungen](#einzelvoraussetzungen-status-zuständigkeit-und-nachweis).

| Punkt | Stand und Beleg | Zuständig und Termin |
| --- | --- | --- |
| 31.2 – Stufenwerte und Prüfungen | Offen: Der Deploy ist dokumentiert, aber die übrigen tatsächlichen Stufenwerte und Prüfungen sind hier nicht als abgeschlossen belegt. | Fabian/Infra; Ist-Stand gegen freigegebene Konfiguration prüfen und im Wechselprotokoll belegen. |
| 31.3 – Speicher und Schutz | Teilweise erledigt: Der zweite Stufe-A-Messlauf und die Netzprüfung sind im [Messbericht](../spikes/stufe-a-speicher.md) dokumentiert. Offen: tatsächliche Stufe-B-Netze und übrige Schutzprüfungen. | Fabian/Infra; tatsächliche Konfiguration prüfen und im Wechselprotokoll belegen. |
| 29.10 – synthetischer Probelauf | Offen als Gate-Abnahme; der dokumentierte lokale Probelauf ist kein Betriebsnachweis. Kein Gate für Upload und Mail. | Fabian/QA; vor Nutzung des Scan-Eingangs Probelauf erfolgreich auswerten und im Abnahmeprotokoll nachweisen. |
| 31.7 – Wechsel und Bereinigung | Teilweise erfolgt: Das [Go/No-go-Dokument](./go-no-go-18-12.md) hält die Bereinigung der A-Volumes und den noch bestehenden A-Test-Bucket fest. Ein vollständiges Inventar, alle nötigen Freigaben und der geschützte Betriebsnachweis sind hier nicht belegt. | Fabian/Infra; verbleibenden Bestand und Freigaben im Wechselprotokoll nachweisen. |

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
| Req 16.18, 16.28–16.31 – Ressourcen, Schutz und Wiederaufbau | Teilweise: Laufzeithärtung und Grenzen aller fünf Dienste geprüft, Budget eingehalten; #1550 ist seit 19.12.2026 ausgerollt. Req 16.18 bleibt offen; weitere Schutz- und Wiederaufbauprüfungen fehlen. | Fabian/Infra; verbleibende Betriebsnachweise gemäss [Prüfliste Betrieb](../sicherheit/pruefliste-betrieb.md) abschliessen. |
| Req 16.2, 16.8 – Sicherung und Zweitkopie | Teilweise: Sicherung vom 20.12.2026, 16:57–17:12, erfolgreich und in der Zweitkopie enthalten. Restore-Probe vom selben Tag, 17:18–17:42, für beide Mandanten bestanden, je 34 Versionen; Sperrprüfung und Prüflauf mit 0 Abweichungen ([Restore-Nachweis](../abnahme/restore-probe-nachweise.md)). Der negative `forget`-Test ist am 18.12.2026 bestanden (siehe Checkliste unten). Die vollständige Sicherungskette und Aufbewahrung sind damit nicht erledigt. | Fabian/Infra; offene Sicherungsprüfungen nach [Offene Bedienwege](./offene-bedienwege.md) und Spec 01 im Betriebsnachweis festhalten. |
| Req 16.3, 16.23–16.25, 16.27 – Restore-Probe und Alarm | Teilweise: Die Restore-Probe vom 20.12.2026 aus der Zweitkopie deckte beide Mandanten ab; je 34 Versionen, Sperrprüfung und Prüflauf mit 0 Abweichungen. Grenzen und nicht belegte Fälle stehen im [Laufprotokoll](./restore-probe-lauf-2026-12.md). | Fabian/Infra/QA; ergänzende erforderliche Prüfungen und Alarmierung nach Spec 01 nachweisen; 31.9 bleibt ein späteres Gate. |
| Req 16.4–16.5, 31.5 – Überwachung und Alarmierung | Teilweise: Auftragsalarm-Testmails für beide Mandanten am 18.12. zugestellt; der Inhaber bestätigte am 19.12. den Empfang der Ausfall- und Restore-Meldungen. Weitere Betriebsprüfungen bleiben offen. | Fabian/Infra; übrige Betriebsalarmierung im [Überwachungsnachweis](./ueberwachung-stufe-b.md) belegen. |
| Öffentliche Go-Probe und Rauchtest | Am 20.12. am Live-Stand `9b7999898`: Go-Probe 21/21 und Rauchtest 23/23; gilt nur bis zum nächsten Deploy. | Fabian/QA; nach jedem weiteren Deploy gemäss [Go-Probe](./go-probe.md) und [Rauchtest-Anleitung](./rauchtest-go.md) wiederholen. |
| Req 16.6, 16.12 – Verfahren und Notfallunterlagen | Teilweise: Fabian hat die aktuelle Verfahrensbeschreibung am 20.12.2026 freigegeben. Die Notfallunterlagen sind laut Fabian am 20.12.2026 bereitgestellt, versiegelt und versorgt, ohne privaten Probe-Schlüssel; nicht durch Claude geprüft. Offen sind das Gegenlesen durch den Treuhänder nach dem Go bis 31.01.2027 und die Ablage als PDF/A. | Fabian; Gegenlesen und Ablage nachholen. |
| Req 16.15, 16.17, 16.19 – Testdaten und Bereinigung | Teilweise: Das [Go/No-go](./go-no-go-18-12.md) hält fest, dass A-Volumes gelöscht sind und der A-Test-Bucket noch besteht. Ein vollständiges Inventar und der abgeschlossene Bereinigungsnachweis fehlen. | Fabian/Infra; verbleibenden Testbestand und alle Bereinigungsnachweise im Wechselprotokoll prüfen und freigeben. |
| Spec 09 – Geschäftsjahr und Steuerjahr | Teilweise: Die Regel ist für den privaten Mandanten wirksam; der tatsächliche Jahreswechseltest bleibt offen (siehe Abschnitt «Geschäftsjahr nach Belegdatum»). | Fabian/QA; Jahreswechsel und fachliche Kriterien prüfen und im Abnahmeprotokoll nachweisen. |
| Spec 13, Req 8.2 – Security-Abnahme 44.7 | Teilweise: Baseline dokumentiert; SR-B12-03 nachgeprüft, SR-B14-01 betrieblich nachgewiesen. SR-B11-01: Beobachtung seit 19.12.2026 aktiv; Durchsetzung frühestens nach 14 Tagen. Echte Belege dürfen während der Beobachtung beginnen (Entscheid Fabian 19.12.2026). SR-B11-02: umgesetzt und ausgeliefert (19.12.2026), betriebliche Nachprüfung erfolgt. P-B11-06: bestanden am 20.12.2026; zweiter Faktor befristet angenommen bis 31.03.2027 (Fabian, 19.12.2026). SR-B13-04: behoben; Restrisiko des nicht ausgelösten Alarms angenommen (Fabian, 19.12.2026). Alle Punkte der Prüfliste sind belegt oder durch Entscheid gedeckt; Fabians Abnahme der Prüfliste und die Berichtsfreigabe bleiben offen. | Review/Zweitlesung/Fabian; erforderliche Nachweise und Freigabe im [Abschlussbericht](../sicherheit/abschlussbericht-2026-12.md) dokumentieren. |
| Aufgabe 31.8 – Go für echte Belege | Offen: Der Entscheid für echte Belege ist nicht erteilt; das Go für Stufe B ohne echte Belege öffnet keine Eingänge. | Fabian/QA; nach Prüfung aller Pflichtnachweise gesondert im Wechselprotokoll entscheiden. |
| Req 16.16, 16.26 – Leistungsmessung 31.6 | Offen und nach dem Start zulässig; kein Wechsel- oder Go-Gate (Entscheid 11.12.2026). | Fabian/Infra; freigegebenes Messprojekt durchführen und Messbericht gemäss [Vorbereitung Stufe B](./leistungsmessung-stufe-b.md) ablegen. |
| Aufgabe 31.9 – spätere Restore-Probe | Offen: Die Probe erfolgt nach dem Echtbeleg-Probelauf und vor dem Bestandsimport; sie ist nicht die am 20.12. bestandene Probe. | Fabian/Infra/QA; freigegebene Gate-Kopie und Quellstufe prüfen und die Probe gemäss [Laufprotokoll](./restore-probe-lauf-2026-12.md) und Spec 01 nachweisen. |
| Aufgabe 5.8 – Übernahme und Abnahme | Offen: Die Abnahme nach Spec 09 ist nicht belegt. | Fabian/QA; Realitätsprüfung, Auffindbarkeit, Prüflauf und Mandantentrennung im Abnahmeprotokoll belegen. |

Der [Restore-Nachweis](../abnahme/restore-probe-nachweise.md) führt die Sicherung und Probe vom 20.12.2026 auf.
Sie belegen nicht alle ergänzenden 31.4-Prüfungen oder die spätere Probe 31.9.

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

- **44.7:** Siehe [Einzelvoraussetzungen](#einzelvoraussetzungen-status-zuständigkeit-und-nachweis); die passive Staging-Baseline ist dokumentiert (#1468).
- **31.4:** Sicherung und Restore-Probe beider Mandanten vom 20.12.2026 sind belegt
  ([Restore-Nachweis](../abnahme/restore-probe-nachweise.md)); offene Ergänzungen bleiben gemäss diesem Nachweis und
  Spec 01 vor echten Belegen erforderlich.
- **31.5:** Siehe [Einzelvoraussetzungen](#einzelvoraussetzungen-status-zuständigkeit-und-nachweis).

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
  ab Stufe B hängen `api` und `kc` am internen Netz und am eigenen Netz von Traefik und Archiv (Aufgabe 31.10), an dem
  keine andere App hängt; `sftp` (Spec 09) hängt nur am eigenen Netz von Traefik und Archiv, nie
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
  Der zweite Messlauf mit Werkzeug-Dienst ist am 11.12.2026 bestanden,
  er erfasste nur die Lastphase ([Messbericht](../spikes/stufe-a-speicher.md)). Das Budget war bei der lesenden
  Prüfung am 19.12. eingehalten; ein Speicherabbruch im SFTP-Dienst trat auf. #1550 ist seit 19.12.2026
  ausgerollt; Req 16.18 und der Alarmnachweis bleiben offen. Siehe
  [Restore-Nachweise, Werkzeug-Dienst](../abnahme/restore-probe-nachweise.md).
- [ ] **Req 16.31 – Wiederaufbau:** Die Anleitung beschreibt den Wiederaufbau auf einer neuen VPS. Beleg:
  [docs/wiederherstellung.md](../wiederherstellung.md) und [Prüfliste Betrieb](../sicherheit/pruefliste-betrieb.md).
  **Entscheid Fabian 20.12.2026:** Für das Go genügt die lokale Probe mit synthetischen Daten; die Probe auf einer
  echten neuen VPS folgt bis 31.03.2027. Die lokale Probe ist noch nicht als bestanden ausgewiesen.

### Sicherung, Wiederherstellung und Betrieb

- [ ] **Req 16.2, 16.8 – Sicherung:** Der tägliche Export umfasst Archiv- und Keycloak-Datenbank, Realm,
  Bucket-Zuwachs und Manifest-Schlüssel; Chiffrate werden an die vorgesehenen Empfänger verschlüsselt und mit restic
  auf die Zweitkopie geschrieben; der tägliche Zugang kann nur anhängen. Die Aufbewahrung (30 Tages-, 12 Monats-
  und 10 Jahresstände, Bucket-Zuwächse vom Ausdünnen ausgenommen) gilt ab dem Wechsel. Beleg: Sicherungsprotokoll,
  Gate-Bericht; [Sicherungsanleitung](../../deploy/backup/README.md),
  [Restore-Nachweise zu 31.4](../abnahme/restore-probe-nachweise.md) und
  [Aufgabe 31.4](../../.kiro/specs/01-archiv-kern/tasks.md),
  [ADR-008](../adr/ADR-008-sicherung-zweitkopie.md). **Erledigt:** Die Sicherung vom 20.12.2026 war von 16:57
  bis 17:12 erfolgreich und ist in der Zweitkopie enthalten. Die Restore-Probe vom selben Tag, 17:18 bis
  17:42, bestand für beide Mandanten aus dieser Zweitkopie; je 34 Versionen, Sperrprüfung und Prüflauf mit
  0 Abweichungen. **Nachtrag 18.12.2026:** negativer `forget`-Test mit dem täglichen Zugang auf
  einem synthetischen Snapshot bestanden (Löschen verweigert, Bestand unverändert; Workflow «Archiv Negativtest forget»
  im maintenance-Repo). Der Trockenlauf des Ausdünnens bestand. **Offen:** weitere nicht durch diese Läufe belegte Sicherungsprüfungen; siehe [Offene Bedienwege](./offene-bedienwege.md).
- [ ] **Req 16.3, 16.23–16.25, 16.27 – Restore-Probe:** Die Wiederherstellung ist in einer Testumgebung vollständig
  durchgespielt, einschliesslich Zählvergleich nach Spec 04, 13.7 und Alarm bei rotem oder zu altem Lauf.
  Der Stufe-A-Lauf für `urinet` genügte für den Wechsel (Entscheid 16.12.). **Erledigt:** Die Stufe-B-Probe vom
  20.12. aus der Zweitkopie belegt die Restore-Abdeckung beider Mandanten; je 34 Versionen, Sperrprüfung und
  Prüflauf mit 0 Abweichungen. Beleg: [Restore-Nachweis](../abnahme/restore-probe-nachweise.md) und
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
  Infra-Monitorings; siehe [Wechseldrehbuch, Schritt 12](./wechsel-stufe-b.md). Der Inhaber bestätigte am
  19.12.2026 den Empfang der Ausfall- und Restore-Meldungen; dies erledigt nicht alle übrigen Nachweise.
- [ ] **Öffentliche Go-Probe:** Vor dem Go für echte Belege und nach jedem Deploy die [Probe](./go-probe.md) ausführen.
  Am 20.12. am Live-Stand `9b7999898` bestanden (21/21), ebenso der Rauchtest (23/23).
  Die interne Readiness bleibt separat nachzuweisen.
- [ ] **Req 16.6, 16.12 – Verfahren und Notfallunterlagen:** Die freigegebene Verfahrensbeschreibung und
  versiegelte Notfallunterlagen sind vorhanden; keine Zugangsdaten stehen im Repository. Beleg: freigegebene
  Dokumente und dokumentierte Prüfung; [Verfahrensbeschreibung](../verfahrensbeschreibung.md),
  [Notfallunterlagen](../notfall/notfallunterlagen.md), [Prüfliste Betrieb](../sicherheit/pruefliste-betrieb.md)
  und [Aufgaben 5.7 und 5.10](../../.kiro/specs/01-archiv-kern/tasks.md). Fabian hat die aktuelle Fassung am
  20.12.2026 freigegeben. Die Notfallunterlagen sind laut Fabian am 20.12.2026 bereitgestellt, versiegelt und
  versorgt, ohne privaten Probe-Schlüssel; nicht durch Claude geprüft. Offen bleiben die Ablage als PDF/A und
  das Gegenlesen durch den Treuhänder nach dem Go bis 31.01.2027 (Entscheid Fabian 19.12.2026).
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
  Stichtag und Massnahmen. Version 1.0 gilt erst mit dieser Freigabe (Entscheid Fabian 19.12.2026).

**Löschung:** SR-B13-03 ist bis zur ersten Löschung echter Daten angenommen (Fabian, 19.12.2026).
Bis das Verfahren steht, werden weder Dokumente noch Mandanten gelöscht.

### Nach dem Go

- [ ] **Verfahrensbeschreibung:** Treuhänder liest die vom Inhaber freigegebene Fassung bis 31.01.2027 gegen.
- [ ] **Scan-Eingang:** Probestapel 29.10 erfolgreich auswerten, bevor echte Belege gescannt werden. Der
  SFTP-Dienst läuft weiter; die Einschränkung ist organisatorisch.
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
| vor echten Belegen | Offene Nachweise zu 44.7 gemäss [Einzelvoraussetzungen](#einzelvoraussetzungen-status-zuständigkeit-und-nachweis) erbringen; die passive Staging-Baseline ist dokumentiert (#1468) |
| vor echten Belegen | Sicherung vom 20.12.2026, 16:57–17:12, erfolgreich und in der Zweitkopie; Restore-Probe 17:18–17:42 für beide Mandanten bestanden, je 34 Versionen, Sperrprüfung und Prüflauf mit 0 Abweichungen. Verbleibende Nachweise zu 31.4 und 31.5 abschliessen. |
| vor Scan-Nutzung | Synthetischen Probelauf 29.10 erfolgreich auswerten; kein Gate für Upload und Mail |
| 16.12.2026 | Schreibstopp Stufe A; ab Schreibstopp keine Uploads mehr. Der Lauf 31.4 für `urinet` vom 15.12. genügt für den Wechsel |
| 17.12.2026 | Stufe B ausgerollt; Testbestand und verbleibende Bereinigungsnachweise gemäss Wechselprotokoll prüfen |
| 18.12.2026 | Go Stufe B ohne echte Belege erteilt; echte Eingänge bleiben geschlossen |
| Termin offen | Gesondertes Go 31.8 für echte Belege nach Erfüllung der Voraussetzungen |
| nach gesondertem Go, vor Bestandsimport | Upload und Mail zulässig; Echtbeleg-Probelauf 30.1, danach 31.9 Restore-Probe auf Stufe B; Scan erst nach Probestapel 29.10 |
| nach dem Go, bis 31.01.2027 | Gegenlesen der freigegebenen Verfahrensbeschreibung durch den Treuhänder |
| nach dem Start, bis Ende März 2027 | Externer Penetrationstest auf getrennter Testinstanz (Entscheid Fabian 19.12.2026) |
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
