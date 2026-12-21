# Start mit echten Belegen: Go/No-go

Diese Checkliste war die Entscheidungshilfe für den Start mit echten Belegen (PR #731). Seit dem Entscheid vom
28.11.2026 ist sie die Go/No-go-Liste für Variante B; Aufgabe 31.8 dokumentiert das gesonderte Go für echte Belege.
Eine Kopie eines echten Belegs bleibt
ein echter Beleg, auch wenn das Original anderswo führend ist. Ein Häkchen ist erst gesetzt, wenn der verlinkte
Betriebsnachweis vorliegt; eine Spec, ein Test oder diese Checkliste allein belegt keinen erfolgreichen Betrieb.
Betriebswerte (Hostnamen, Adressen, Kapazitäten) gehören nicht in diese Datei.

**Stand 21.12.2026:** Fabian hat am 18.12. das Go für Stufe B ohne echte Belege und am 21.12.2026 das gesonderte
Go 31.8 für echte Belege erteilt. Die passive Staging-Baseline ist dokumentiert (#1468); alle Punkte der Prüfliste
Betrieb sind belegt oder durch Entscheid gedeckt. Fabian hat die Prüfliste am 20.12.2026 abgenommen und den
Abschlussbericht am 21.12.2026 freigegeben; die Security-Abnahme 44.7 ist erteilt. **Entscheid Fabian 19.12.2026:**
Version 1.0 gilt mit der Freigabe für echte Belege (31.8).
Upload und Mail sind ab dem Go zulässig; der Scan-Eingang erst nach dem erfolgreich ausgewerteten Probestapel
29.10. Der SFTP-Dienst läuft weiter; dies ist eine organisatorische Regel, keine technische Sperre.
Fabian hat die aktuelle Verfahrensbeschreibung am 20.12.2026 freigegeben; der Treuhänder liest sie nach dem Go bis
spätestens 31.01.2027 gegen. Das Gegenlesen bleibt offen.
Diese Checkliste dokumentiert die gesonderte Freigabe echter Belege. Der Stufe-A-Lauf für `urinet`
genügte für den Wechsel. Die Sicherung vom 20.12.2026 war von 16:57 bis 17:12 erfolgreich und ist in der
Zweitkopie enthalten. Die Restore-Probe vom selben Tag, 17:18 bis 17:42, bestand für beide Mandanten aus dieser
Zweitkopie; je 34 Versionen, Sperrprüfung und Prüflauf mit 0 Abweichungen. Siehe
[Restore-Nachweis](../abnahme/restore-probe-nachweise.md). Die Messung 31.6 ist auf den 27.12.2026 terminiert und
folgt nach dem Start, vor Öffnung des Scan-Eingangs. Siehe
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

Die Punkte bis einschliesslich Aufgabe 31.8 wurden vor dem ersten echten Beleg (Spec 09, Aufgabe 30.1) mit dem
genannten Beleg nachgewiesen oder durch Entscheide gedeckt. Die Punkte danach folgen zu den jeweils genannten
Zeitpunkten. Vorgehen und offene Bedienwege stehen im
[Wechseldrehbuch](./wechsel-stufe-b.md); vor dem Wechsel sind dessen Voraussetzungen zu prüfen, der endgültige
Go/No-go folgt erst nach dem Wechsel. Die ausgefüllte
[Wechselprotokoll-Vorlage](../abnahme/wechsel-stufe-b-vorlage.md) und geschützte Einzelprotokolle tragen die
Betriebsnachweise. Vorlagen, Anleitungen und Repo-Tests allein sind keine Betriebsnachweise.

### Stand am 21.12.2026: Nachweise, Zuständigkeit und Termin

Der Stand zu 31.4, 31.5, 31.6, 44.7 und 31.8 steht bei den
[Einzelvoraussetzungen](#einzelvoraussetzungen-status-zuständigkeit-und-nachweis).

| Punkt | Stand und Beleg | Zuständig und Termin |
| --- | --- | --- |
| 31.2 – Stufenwerte und Prüfungen | Bestanden, 20.12.2026: Stufe B läuft am ausgelieferten Stand aus der freigegebenen Konfiguration, alle Dienste gesund, API und Anmeldung über die vorgesehenen Domains erreichbar. | Fabian/Infra; lesende Kontrolle vor dem Go am 21.12.2026 ohne Abweichung. |
| 31.3 – Speicher und Schutz | Bestanden, 20.12.2026: Budget eingehalten; Speicherabbruch vom 19.12.2026 mit #1550 behoben und Betrieb sowie Deploy bestätigt. Messung mit den aktuellen Grenzen folgt mit 31.6 am 27.12.2026. | Fabian/Infra; Messung nach dem Start und vor Öffnung des Scan-Eingangs. |
| 31.4 – Sicherung und Restore-Probe | Teilweise: Sicherung und Restore-Probe beider Mandanten vom 20.12.2026 bestanden; nicht eigens ausgelöste Alarmfälle sind bis 31.03.2027 als Restrisiko angenommen. Ergänzende Gate- und Betriebsaufgaben bleiben offen (31.11, 31.14, 31.15). | Fabian/Infra; gemäss Spec 01, Welle 31. |
| 31.5 – Überwachung | Für das Go erfüllt: Alarmweg und Ausfall-, Neustart- und Restore-Meldungen bestätigt; nicht eigens ausgelöste Alarmfälle bis 31.03.2027 als Restrisiko angenommen. | Fabian/Infra; spätere Kennzahlen gemäss Aufgabenliste. |
| 29.10 – synthetischer Probelauf | Offen als Gate-Abnahme; der dokumentierte lokale Probelauf ist kein Betriebsnachweis. Kein Gate für Upload und Mail. | Fabian/QA; vor Nutzung des Scan-Eingangs Probelauf erfolgreich auswerten und im Abnahmeprotokoll nachweisen. |
| 31.7 – Wechsel und Bereinigung | Erledigt: Stufe-A-Test-Bucket am 18.12.2026 gelöscht; die lesenden Prüfungen vom 17. und 20.12.2026 ersetzen `wechsel_pruefen.py`. Je zwei bekannte Testbelege pro Mandant bleiben gekennzeichnet. | Fabian; lesende Kontrolle vor dem Go am 21.12.2026 ohne Abweichung. |

### Einzelvoraussetzungen: Status, Zuständigkeit und Nachweis

«Offen» bedeutet, dass auf `main` kein ausreichender Betriebsnachweis vorliegt; Repo-Tests, Anleitungen und
geplante Schritte ersetzen ihn nicht. «Teilweise» grenzt belegte Teilschritte ausdrücklich von offenen
Voraussetzungen ab. Der Betriebsnachweis gehört ins geschützte Wechselprotokoll; hier stehen nur Status und
Verweis.

| Voraussetzung | Status auf `main` und Beleg | Zuständig; offener Nachweis |
| --- | --- | --- |
| Req 16.1 – Stufe-B-Deploy und Plattform | Bestanden, 20.12.2026: Stufe B läuft am ausgelieferten Stand aus der freigegebenen Konfiguration, alle Dienste sind gesund, API und Anmeldung über die vorgesehenen Domains erreichbar. | Geschützter Wechselprotokoll-Nachweis. |
| Req 6.11, 15.4 – produktive Sperren und Bucket-Schutz | Bestanden, 20.12.2026: beide produktiven Buckets mit Versionierung, Object Lock und Deny-Policy geprüft; die befristete Bestätigung des Anbieters zu den Schlüsselrechten bis 31.03.2027 ist von Fabian am 19.12.2026 angenommen. | Geschützter Wechselprotokoll-Nachweis. |
| Req 15.3 – produktive Zeitstempel | Bestanden: Seit 17.12.2026 tragen die täglichen produktiven Manifeste beider Mandanten Signatur und zwei Zeitstempel; Prüfläufe und Restore-Probe vom 20.12.2026 ohne Abweichung. | Geschützter Nachweis und produktive Dienstkonfiguration. |
| Req 16.7–16.10 – Datenstandort, Schlüssel und Deploy | Bestanden, 20.12.2026: Daten- und KI-Zugriff nur beim vorgesehenen Anbieter; Sicherungsartefakte verschlüsselt, Geheimnisse nur als Secret-Dateien und Deploy nur über den geprüften Workflow von `main`. | Geschützter Wechselprotokoll-Nachweis; Prüfliste Betrieb. |
| Req 16.11–16.14 – Migrationen, Architektur, CI und Abdeckung | Bestanden: Vollständiger CI-Lauf für `9b7999898` grün, einschliesslich Architektur-, Migrations- und Req-Szenarien. | Alle 17 CI-Jobs erfolgreich; Deploy-Lauf 50641954895 mit Vorprobe. |
| Req 16.18, 16.28–16.31 – Ressourcen, Schutz und Wiederaufbau | Bestanden, 20.12.2026: Budget eingehalten und seit der Korrektur vom 19.12.2026 kein Speicherabbruch; der Alarm zum einzelnen Abbruch kam laut Fabian an. Die Messung mit den aktuellen Grenzen folgt mit 31.6 am 27.12.2026 vor Öffnung des Scan-Eingangs. Netze und Ports ohne Abweichung; lokale Wiederaufbauprobe bestanden, neue VPS folgt gemäss Entscheid. | Geschützter Wechselprotokoll-Nachweis; Entscheid Fabian 20.12.2026. |
| Req 16.2, 16.8 – Sicherung und Zweitkopie | Bestanden, 20.12.2026: Sicherung beider Mandanten erfolgreich und in der Zweitkopie; Löschen mit dem täglichen Zugang abgelehnt (18.12.2026); Ausdünnen im Trockenlauf geprüft. | Geschützter Wechselprotokoll-Nachweis. |
| Req 16.3, 16.23–16.25, 16.27 – Restore-Probe und Alarm | Bestanden, 20.12.2026: Restore-Probe aus der Zweitkopie für beide Mandanten mit Zählvergleich, Sperrprüfung und Prüflauf ohne Abweichung; Meldungen gescheiterter Proben laut Fabian zugestellt. Nicht ausgelöste Alarmfälle sind als Restrisiko bis 31.03.2027 angenommen (Fabian, 21.12.2026). | Geschützter Restore-Nachweis. |
| Req 16.4–16.5, 31.5 – Überwachung und Alarmierung | Durch Entscheid gedeckt: Alarmweg beider Mandanten sowie Ausfall-, Neustart- und Restore-Meldungen zugestellt; nicht eigens ausgelöste Alarmfälle sind durch Tests belegt und als Restrisiko bis 31.03.2027 angenommen (Fabian, 21.12.2026). | Geschützter Wechselprotokoll-Nachweis; Überwachung Stufe B. |
| Öffentliche Go-Probe und Rauchtest | Bestanden am 20.12.2026 am Live-Stand `9b7999898`; seither kein Deploy. | Geschützter Wechselprotokoll-Nachweis; Deploy-Workflow. |
| Req 16.6, 16.12 – Verfahren und Notfallunterlagen | Bestanden: Verfahrensbeschreibung am 20.12.2026 freigegeben; Notfallunterlagen laut Fabian vollständig, versiegelt und verwahrt. PDF/A-Ablage und Gegenlesen durch Treuhänder bis 31.01.2027 folgen nach dem Go. | Geschützter Wechselprotokoll-Nachweis; Secret-Scan auf `main` grün. |
| Req 16.15, 16.17, 16.19 – Testdaten und Bereinigung | Bestanden: Stufe-A-Testdaten verworfen (Volumes am 17.12., Test-Bucket am 18.12.2026 ohne Bypass gelöscht); Datenbanken leer neu gestartet und Testschlüsselpaar verworfen. Je zwei bekannte Testbelege pro Mandant bleiben gekennzeichnet; die Stufe A enthielt nur synthetische Daten. Der fehlende Schreibschutz-Nachweis ist als Abweichung angenommen (Fabian, 17.12.2026). | Geschützter Wechselprotokoll-Nachweis; lesende Kontrollen vom 17. und 20.12.2026 ersetzen `wechsel_pruefen.py`. |
| Spec 09 – Geschäftsjahr und Steuerjahr | Geprüft durch Fabian am 21.12.2026: Jahresregel nach Belegdatum für beide Mandanten aktiv und automatisiert nachgewiesen; tatsächlicher Jahreswechsel wird im Januar 2027 geprüft. | Jahresregel-Nachweis und produktive Prüfung. |
| Spec 13, Req 8.2 – Security-Abnahme 44.7 | Erfüllt am 21.12.2026: Fabian hat den [Abschlussbericht](../sicherheit/abschlussbericht-2026-12.md) freigegeben und die Security-Abnahme erteilt. | Fabian; Folgearbeiten sind unter «Nach dem Go» aufgeführt. |
| Aufgabe 31.8 – Go für echte Belege | Go erteilt durch Fabian am 21.12.2026; Ergebnis im Wechselprotokoll. | Geschützter Wechselprotokoll-Nachweis; lesende Kontrolle am 21.12.2026 ohne Abweichung. |
| Req 16.16, 16.26 – Leistungsmessung 31.6 | Offen, aber nach dem Start zulässig und kein Go-Gate; Termin 27.12.2026. | Fabian/Infra; Messbericht gemäss [Vorbereitung Stufe B](./leistungsmessung-stufe-b.md). |
| Aufgabe 31.9 – spätere Restore-Probe | Offen: Die Probe erfolgt nach dem Echtbeleg-Probelauf und vor dem Bestandsimport; sie ist nicht die am 20.12. bestandene Probe. | Fabian/Infra/QA; freigegebene Gate-Kopie und Quellstufe prüfen und die Probe gemäss [Laufprotokoll](./restore-probe-lauf-2026-12.md) und Spec 01 nachweisen. |
| Aufgabe 5.8 – Übernahme und Abnahme | Offen: Die Abnahme nach Spec 09 ist nicht belegt. | Fabian/QA; Realitätsprüfung, Auffindbarkeit, Prüflauf und Mandantentrennung im Abnahmeprotokoll belegen. |

Der [Restore-Nachweis](../abnahme/restore-probe-nachweise.md) führt die Sicherung und Probe vom 20.12.2026 auf.
Nicht eigens ausgelöste Alarmfälle aus 31.4/31.5 sind als Restrisiko bis 31.03.2027 angenommen; 31.9 bleibt
eine spätere Probe.

Die Reihenfolge samt Abbruchkriterien und Rückwegen ist in
[Go/No-go am 18.12.2026](./go-no-go-18-12.md) festgehalten. Sie ersetzt weder die Aufgabenliste noch den
Betriebsnachweis. Bei einem offenen oder nicht belegten Gate bleibt es beim No-go; die Checkboxen werden dadurch
nicht vorab abgehakt.

**16.12., Fabian / Infra / QA:** Nach den übrigen Wechselvoraussetzungen Schreibstopp und letzten Upload
protokollieren. Kein letzter Stufe-A-Deploy. Der Stufe-A-Lauf für `urinet` genügt für den Wechsel;
ergänzende Gate- und Betriebsaufgaben 31.11, 31.14 und 31.15 bleiben nach dem Go als Teilaufgaben offen.
Die nicht eigens ausgelösten Alarmfälle aus 31.4/31.5 sind bis 31.03.2027 als Restrisiko angenommen.

**17.12., Fabian / Infra:** Den am 16.12. um 13:22 Uhr protokollierten Stufe-A-Stopp, den letzten A-Upload
und die fehlende Containerbindung an A-Volumes nachweisen. Danach erst nach Ablauf aller Sperren und
mindestens 24 Stunden seit dem letzten tatsächlichen Upload Inventar freigeben und Testdaten bereinigen.
Keine Stopp-, Start- oder Statusprüfung auf die laufende Stufe B anwenden. Bei fehlendem Nachweis oder
unklarem Zeitablauf verschieben. Bei einer Abweichung Eingänge geschlossen halten, Korrektur per PR und
freigegebenem Deploy-Weg; kein Rückbau auf A. Siehe
[Wechseldrehbuch](./wechsel-stufe-b.md#reihenfolge-nach-tagen).

### Entscheid und Restrisiken

Fabian erteilte das Go 31.8 am 21.12.2026. Die nicht eigens ausgelösten Alarmfälle aus 31.4/31.5 sind bis
31.03.2027 als Restrisiko angenommen. Die spätere Restore-Probe 31.9 bleibt vor dem Bestandsimport erforderlich.

### Entscheide

- [x] **Aufgabe 31.1 – Entscheide:** Erledigt: Alle Entscheide zu Variante B sind von Fabian getroffen und in
  Spec 01 eingetragen. Am 28.11.2026 entschieden von Fabian: verfehlte Leistungsziele als Entscheid an
  Fabian (16.17, 16.26); eigenes Netz für Traefik und das Archiv (16.28);
  Zugangsdaten und Schlüssel der Stufe A bleiben (16.29); Restore-Probe mit angehaltener API im Wartungsfenster
  (16.30); Spec 09, E11. Zielzeit für den Wiederanlauf: ein Arbeitstag (16.31, 30.11.2026). Beleg:
  [Aufgabe 31.1](../../.kiro/specs/01-archiv-kern/tasks.md) und datierte Einträge in den
  [Requirements](../../.kiro/specs/01-archiv-kern/requirements.md). Entscheid Fabian 11.12.2026: Die
  Leistungsmessung darf nach dem Start erfolgen und ist kein Wechsel- oder Go-Gate.

### Plattform, Daten und Deploy

- [x] **Req 16.1 – Plattform:** Bestanden, 20.12.2026: Stufe B läuft am ausgelieferten Stand aus der freigegebenen
  Konfiguration, alle Dienste sind gesund, API und Anmeldung sind über die vorgesehenen Domains erreichbar.
- [x] **Req 6.11, 15.4 – produktive Sperren:** Bestanden, 20.12.2026: beide produktiven Buckets mit Versionierung,
  Object Lock und Deny-Policy geprüft; die Bestätigung des Anbieters zu den Schlüsselrechten bis 31.03.2027 ist
  befristet angenommen (Fabian, 19.12.2026).
- [x] **Req 15.3 – Zeitstempeldienst angebunden:** Bestanden: Seit dem 17.12.2026 tragen die täglichen produktiven
  Manifeste beider Mandanten Signatur und zwei Zeitstempel; Prüfläufe und Restore-Probe vom 20.12.2026 ohne
  Abweichung. Der frühere Bedienweg TSA-Probe ist durch produktive Manifeste überholt.
- [x] **Req 16.7–16.10 – Datenstandort, Schlüssel und Deploy:** Bestanden, 20.12.2026: Daten- und KI-Zugriff
  gemäss freigegebener Konfiguration nur beim vorgesehenen Anbieter; Sicherungsartefakte verschlüsselt,
  Geheimnisse nur als Secret-Dateien; Deploy nur über den geprüften Workflow von `main`.
- [x] **Req 16.11, 16.13–16.14 – Migrationen, Architektur und Tests:** Bestanden: vollständiger CI-Lauf für den
  ausgelieferten Stand `9b7999898` grün, einschliesslich Architektur-, Migrations- und Req-Szenarien.

### Schutzmassnahmen der geteilten VPS

- [x] **Req 16.28 – Netze und Ports:** Bestanden, 20.12.2026: Netze und Ports wie freigegeben; kein Archivdienst
  am geteilten Netz, keine fremden Container in den Archivnetzen, keine veröffentlichten Ports.
- [x] **Req 16.29 – Geheimnisse nur im Archiv:** Bestanden, 20.12.2026: Secret-Dateien nur in den vorgesehenen
  Archivdiensten; keine Test-Zugänge oder Test-Webseiten-Schlüssel übrig; Probe-Schlüssel nur für root lesbar;
  die Stufe-A-Schlüssel sind laut Fabian unverändert.
- [x] **Req 16.18, 16.30 – Ressourcen:** Durch Entscheid gedeckt (Fabian, 21.12.2026): Budget eingehalten und seit der Korrektur vom
  19.12.2026 ohne Speicherabbruch; der Alarm zum einzelnen Abbruch kam laut Fabian an. Die Messung mit den
  aktuellen Grenzen folgt mit 31.6 am 27.12.2026 nach dem Start und vor Öffnung des Scan-Eingangs.
- [x] **Req 16.31 – Wiederaufbau:** Durch Entscheid gedeckt: lokale Wiederaufbauprobe mit synthetischen Daten am
  20.12.2026 bestanden; Beschreibung für eine neue VPS bis 31.01.2027, Probe dort bis 31.03.2027.

### Sicherung, Wiederherstellung und Betrieb

- [x] **Req 16.2, 16.8 – Sicherung:** Bestanden, 20.12.2026: Sicherung beider Mandanten erfolgreich und in der
  Zweitkopie; Löschen mit dem täglichen Zugang abgelehnt (18.12.2026); Ausdünnen im Trockenlauf geprüft.
- [x] **Req 16.3, 16.23–16.25, 16.27 – Restore-Probe:** Bestanden, 20.12.2026: Restore-Probe aus der Zweitkopie
  für beide Mandanten mit Zählvergleich, Sperrprüfung und Prüflauf ohne Abweichung; Meldungen gescheiterter
  Proben laut Fabian zugestellt. Nicht ausgelöste Alarmfälle sind als Restrisiko bis 31.03.2027 angenommen
  (Fabian, 21.12.2026).
- [x] **Req 16.4–16.5 – Health, Kennzahlen und Alarme:** Durch Entscheid gedeckt: Alarmweg beider Mandanten sowie
  Ausfall-, Neustart- und Restore-Meldungen zugestellt (laut Fabian, 18./19.12.2026); nicht eigens ausgelöste
  Alarmfälle sind durch Tests belegt und bis 31.03.2027 als Restrisiko angenommen (Fabian, 21.12.2026).
- [x] **Öffentliche Go-Probe:** Bestanden am 20.12.2026 am ausgelieferten Stand `9b7999898`; ebenso der Rauchtest.
  Seither kein Deploy.
- [x] **Req 16.6, 16.12 – Verfahren und Notfallunterlagen:** Verfahrensbeschreibung am 20.12.2026 freigegeben;
  Notfallunterlagen laut Fabian vollständig, versiegelt und verwahrt. PDF/A-Ablage und Gegenlesen durch den
  Treuhänder bis 31.01.2027 folgen nach dem Go.
### Wechsel und Übernahme

- [x] **Req 16.15, 16.17, 16.19 – Testdaten verworfen:** Bestanden: Stufe-A-Testdaten verworfen (Volumes am
  17.12., Test-Bucket am 18.12.2026 ohne Bypass gelöscht); Datenbanken leer neu gestartet und Testschlüsselpaar
  verworfen. Je zwei bekannte Testbelege pro Mandant bleiben gekennzeichnet; die Stufe A enthielt nur synthetische
  Daten. Der fehlende Schreibschutz-Nachweis ist als Abweichung angenommen (Fabian, 17.12.2026). Die lesenden
  Prüfungen vom 17. und 20.12.2026 ersetzen `wechsel_pruefen.py`.
- [x] **Spec 09, Req 16.8 – Geschäfts- und Steuerjahr:** Geprüft durch Fabian am 21.12.2026: Jahresregel nach
  Belegdatum für beide Mandanten aktiv und automatisiert nachgewiesen; tatsächlicher Jahreswechsel wird im
  Januar 2027 geprüft.
- [x] **Spec 13, Req 8.2 – Security Review der Priorität 1 abgenommen:** jeder Bereich der Priorität 1 mit
  Abdeckungsnotiz, Prüfliste Betrieb ausgefüllt, kein Befund «kritisch» oder «hoch» offen, jeder Befund «mittel»
  nachgeprüft oder von Fabian angenommen (Entscheid Fabian 07.12.2026, E2). Beleg: freigegebener Bericht;
  [Prüfliste Betrieb](../sicherheit/pruefliste-betrieb.md) und
  [Spec 13, Aufgaben 44.4–44.7](../../.kiro/specs/13-security-review/tasks.md);
  [Abschlussbericht](../sicherheit/abschlussbericht-2026-12.md), freigegeben durch Fabian am 21.12.2026.
- [x] **Aufgabe 31.8 – Go:** Go durch Fabian am 21.12.2026; Ergebnis im Wechselprotokoll.
  [Wechseldrehbuch, Schritt 13](./wechsel-stufe-b.md). Upload und Mail ab Go zulässig; Scan erst nach dem
  erfolgreich ausgewerteten Probestapel 29.10 und der Messung 31.6 am 27.12.2026.

**Löschung:** SR-B13-03 ist bis zur ersten Löschung echter Daten angenommen (Fabian, 19.12.2026).
Bis das Verfahren steht, werden weder Dokumente noch Mandanten gelöscht.

### Nach dem Go

- [ ] **Verfahrensbeschreibung:** Treuhänder liest die vom Inhaber freigegebene Fassung bis 31.01.2027 gegen.
- [ ] **Scan-Eingang:** Probestapel 29.10 erfolgreich auswerten und Messung 31.6 am 27.12.2026 abschliessen,
  bevor echte Belege gescannt werden. Der SFTP-Dienst läuft weiter; die Einschränkung ist organisatorisch.
- [ ] **Req 16.16, 16.26 – Leistungsziele:** Messung 31.6 bleibt geschuldet, darf nach dem Start erfolgen
  (Entscheid Fabian 11.12.2026); Termin 27.12.2026, vor Öffnung des Scan-Eingangs. Ein verfehltes Ziel ist Fabian
  als Entscheid vorzulegen. Beleg: Messbericht; [Messvorbereitung Stufe B](./leistungsmessung-stufe-b.md).
  **Offen:** freigegebenes Messprojekt-Ziel und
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
| 21.12.2026 | Go 31.8 für echte Belege durch Fabian erteilt; Upload und Mail zulässig |
| nach dem Go | Sicherung und Restore-Probe vom 20.12.2026 bestanden; nicht eigens ausgelöste Alarmfälle sind angenommen. 31.11, 31.14 und 31.15 bleiben als ergänzende Teilaufgaben offen; 31.9 bleibt vor dem Bestandsimport erforderlich. |
| 27.12.2026 | Leistungsmessung 31.6 nach dem Go und vor Öffnung des Scan-Eingangs |
| vor Scan-Nutzung | Synthetischen Probelauf 29.10 erfolgreich auswerten; Scan erst danach zulässig |
| 16.12.2026 | Schreibstopp Stufe A; ab Schreibstopp keine Uploads mehr. Der Lauf 31.4 für `urinet` vom 15.12. genügt für den Wechsel |
| 17.12.2026 | Stufe B ausgerollt; Testbestand und verbleibende Bereinigungsnachweise gemäss Wechselprotokoll prüfen |
| 18.12.2026 | Go Stufe B ohne echte Belege erteilt; echte Eingänge bleiben geschlossen |
| 21.12.2026 | Gesondertes Go 31.8 für echte Belege erteilt |
| nach dem Go, vor Bestandsimport | Upload und Mail zulässig; Echtbeleg-Probelauf 30.1, danach 31.9 Restore-Probe auf Stufe B |
| nach dem Go, bis 31.01.2027 | Gegenlesen der freigegebenen Verfahrensbeschreibung durch den Treuhänder |
| nach dem Start, bis Ende März 2027 | Externer Penetrationstest auf getrennter Testinstanz (Entscheid Fabian 19.12.2026) |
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
