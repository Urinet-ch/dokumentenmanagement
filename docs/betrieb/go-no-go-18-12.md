# Go/No-go am 18.12.2026

Stand: 20.12.2026. Diese Seite ordnet den erfolgten Deploy und das Go am
18.12. Sie ist weder Betriebsanweisung noch Betriebsnachweis. Keine Häkchen, Betriebswerte, Zugangsdaten,
Beleginhalte oder personenbezogenen Angaben hier eintragen. Massgeblich bleiben die freigegebenen Verfahren,
die Aufgaben in den Specs und das geschützte Wechselprotokoll. Ein PR, Merge, Test oder diese Seite belegt
keinen erfolgreichen Betrieb.

**Ist-Stand 16.12.2026:** Stufe A ist seit 13:22 Uhr gestoppt; Stufe B wurde um 14:07 Uhr mit
Deploy-Lauf `49801679314` und Commit `387024b87` vor der Bereinigung ausgerollt. Beide Mandanten
sind angelegt und in der Sicherungsliste enthalten. Verwaltungsclient und Mailversand sind eingerichtet;
beide Inhaber sind eingeladen und angemeldet. `mandant pruefen` endete für beide mit Exit 0 bei leerem
Startbestand vor dem ersten Manifest. Stand 16.12.: Stufe-A-Buckets und Volumes bestehen noch;
Bereinigung frühestens am 17.12. ab 13:22 Uhr und nur nach Frist-, Sperr-, Inventar- und
Freigabeprüfung durch Fabian; die drei unbenutzten Stufe-A-Volumes
sind am 17.12. um 13:25 nach lesender Prüfung und Freigabe durch Fabian gelöscht; die restliche Bereinigung der
Stufe A erfolgt nach Plan im geschützten Wechselprotokoll, vor den ersten echten Belegen.
Auftragsalarm #1449 ist mit dem zweiten Deploy ausgerollt; die Bedingungen von 44.7 bleiben offen.
Exit 0 ersetzt keine gesonderten Nachweise für nicht prüfbare Punkte.

**Betriebsstand 17.12.2026:** Sicherungen, Manifeste und die Zustellung der Monatsberichte sind
belegt; die ausführlichen Laufdaten und Nachweisgrenzen stehen im
[Laufprotokoll](./restore-probe-lauf-2026-12.md).

Der dritte Deploy auf Stufe B und die anschliessende Restore-Probe für beide Mandanten waren
erfolgreich; beide Inhaber haben sich nach dem zweiten Deploy angemeldet und je einen Passkey
eingerichtet. Die Prüfliste Betrieb wurde am 20.12.2026 durch Fabian abgenommen;
vor echten Belegen bleiben die Abnahme 44.7 und die Freigabe des Abschlussberichts offen.

Die private KI-Freigabe wurde am 17.12. gesetzt; die zugehörige Ausnahme in Spec 05 ist mit #1488
gemergt.

**Nachweise 18./19.12.2026:** Auftragsalarm-Testmails für beide Mandanten wurden zugestellt
und von Fabian bestätigt. `mandant pruefen` nach dem Deploy vom 18.12.: Seed für beide
Mandanten OK, sonst nur erwartete Meldungen. Öffentliche Go-Probe und Rauchtest bestanden
am 19.12. vollständig am Live-Stand `d83711989`. Claude prüfte lesend Laufzeithärtung und
Grenzen aller fünf Dienste; das Budget wurde eingehalten. Ein Speicherabbruch im SFTP-Dienst
am 19.12. ist mit #1550 behoben; #1550 ist seit 19.12.2026 ausgerollt, Req 16.18 bleibt offen.
`forget` wurde mit dem täglichen Zugang abgelehnt; der Trockenlauf des Ausdünnens bestand.

**Deploy 20.12.2026:** Freigabe durch Fabian; 16:10 bis 16:26, Stand `9b7999898`,
Lauf [50641954895](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/50641954895).
Go-Probe 21/21, Rauchtest 23/23; Prüfung beider Mandanten unverändert. Lesende Betriebsprüfung:
131 OK, 0 Abweichungen; A08 und B13-P1 waren auf dem Server nicht prüfbar; sie sind gesondert belegt beziehungsweise angenommen. B13-P6 ist laut Fabian
am 20.12.2026 erledigt (Abruf einer Sicherung nur mit dem Notfall-Stick); Claude hat es nicht geprüft.

Die mit #1595 verbesserten Grenzen sind seit diesem Deploy live. Das verbleibende Restrisiko der zugehörigen Scanner-Meldung ist bis 31.03.2027 oder bis zur Korrektur angenommen (Fabian, 20.12.2026).

**Sicherung und Restore-Probe 20.12.2026:** Die Sicherung lief von 16:57 bis 17:12,
war erfolgreich und ist in der Zweitkopie enthalten. Die Restore-Probe lief von 17:18
bis 17:42, bestand für beide Mandanten aus der Zweitkopie derselben Tages-Sicherung;
je 34 Versionen, Sperrprüfung und Prüflauf mit 0 Abweichungen.

**Entscheide Fabian 19.12.2026:** Version 1.0 gilt erst mit der Freigabe echter Belege
(31.8). SR-B11-01: Beobachtung seit 19.12.2026 aktiv; Durchsetzung frühestens nach 14 Tagen.
Echte Belege dürfen während der Beobachtung beginnen; die übrigen Voraussetzungen bleiben bestehen. SR-B13-03
ist bis zur ersten Löschung echter Daten angenommen; bis das Verfahren steht, werden
weder Dokumente noch Mandanten gelöscht. Der externe Penetrationstest folgt nach dem Start
bis Ende März 2027 auf einer getrennten Testinstanz. Der Sicherheits-Workflow (#1009)
ist aktiv; der letzte Lauf auf `main` am 20.12.2026 war grün.

**Entscheid Fabian 20.12.2026 zu A13:** Die lokale Wiederaufbauprobe mit synthetischen Daten
ist bestanden und genügt für das Go (#1644; [Nachweis](../abnahme/restore-probe-nachweise.md)).
Der Weg auf eine neue VPS ist bis 31.01.2027 zu beschreiben; eine Probe auf einer echten
neuen VPS folgt bis 31.03.2027. Massgeblich bleibt die [Prüfliste Betrieb](../sicherheit/pruefliste-betrieb.md).

Upload und Mail sind ab dem gesonderten Go für echte Belege zulässig; Scan erst nach dem erfolgreich ausgewerteten
Probestapel 29.10. Der SFTP-Dienst läuft weiter; die Regel ist organisatorisch. Der Inhaber gibt die aktuelle
Verfahrensbeschreibung vor dem Go für echte Belege frei; der Treuhänder liest sie danach bis 31.01.2027 gegen.
Der Inhaber bestätigte am 19.12.2026 den Empfang der Ausfall- und Restore-Meldungen.

SR-B11-02 ist umgesetzt und ausgeliefert (19.12.2026), betriebliche Nachprüfung erfolgt.

**Entscheid Fabian vom 12.12.2026:** Geplant ist ein Go für Stufe B am 18.12. **ohne echte Belege**. Echte
Eingänge bleiben geschlossen; auch Kopien echter Belege sind ausgeschlossen. Der aktive Penetrationstest und
echte Belege folgen erst nach Behebung der hohen Befunde; der Test braucht eine getrennte Testinstanz und einen
menschlichen Prüfer. Die Prüfliste Betrieb ist am 20.12.2026 abgenommen; die Freigabe des Abschlussberichts folgt vor den ersten echten Belegen;
die passive Staging-Baseline ist dokumentiert (#1468). Der externe Test 45.4
folgt nach 44.7. Die formelle Freigabe nach 31.8 für echte Belege bleibt offen. Ein Go für Stufe B ohne echte
Belege ist keine solche Freigabe. Die übrigen geltenden Wechselvoraussetzungen bleiben bestehen. Aufgabe 31.6 darf
nach dem Start erfolgen. Die vollständige Nachweisliste für echte Belege steht in
der [Go/No-go-Checkliste](./start-echtbelege.md).

Die [Checkliste](./start-echtbelege.md) und das [Wechseldrehbuch](./wechsel-stufe-b.md) unterscheiden ebenfalls
zwischen dem Start ohne echte Belege und deren gesonderter Freigabe. Die verschobenen Nachweise stehen in der Checkliste und bleiben vor 31.8 erforderlich.
Der [Notfallleitfaden](./notfall.md) ist ein öffentlicher Entwurf und ersetzt weder die versiegelten
Notfallunterlagen noch deren Prüfung und Freigabe.

Nach einem erteilten Go begleitet die [Checkliste für die erste Woche](./hypercare-erste-woche.md) den Betrieb.
Sie ersetzt weder den Go-Entscheid noch die gesonderte Freigabe echter Belege.

**Entscheid Fabian vom 18.12.2026: Go für Stufe B ohne echte Belege.** Grundlage: Rauchtest und Trennungsprüfung
vom 17.12. am Live-Stand `c018d7366`, Restore-Probe auf Stufe B und geschütztes Wechselprotokoll. Echte Belege bleiben bis zum
gesonderten Go nach 31.8 gesperrt.

## Stand der Voraussetzungen

Die folgenden Repo-Links dokumentieren Status oder Verfahren, nicht die Durchführung auf einem Betriebssystem.
Ein Betriebsnachweis gilt erst, wenn Fabian den freigegebenen Lauf geprüft und geschützt dokumentiert hat.

| Gate | Zuständig | Termin | Nachweis / aktueller Stand | Status | Anleitung |
| --- | --- | --- | --- | --- | --- |
| 31.2 – Stufenwerte und Prüfungen für Stufe B | Fabian / Infra | nach Deploy | [Wechseldrehbuch](./wechsel-stufe-b.md); zweiter Deploy 17.12. erfolgt, übrige Prüfungen separat nachzuweisen | offen | [Wechseldrehbuch](./wechsel-stufe-b.md) |
| 31.4 – Sicherung und Restore-Probe | Fabian / Infra / QA | offene Ergänzungen vor echten Belegen | [Restore-Nachweisentwurf](../abnahme/restore-probe-nachweise.md): Sicherung 20.12.2026, 16:57–17:12 erfolgreich und in der Zweitkopie; Restore-Probe 17:18–17:42 für beide Mandanten bestanden, je 34 Versionen, Sperrprüfung und Prüflauf mit 0 Abweichungen. Ergänzende Prüfungen bleiben offen. | offen | [Restore-Nachweisentwurf](../abnahme/restore-probe-nachweise.md) |
| 31.5 – Überwachung und Alarmierung | Fabian / Infra | vor echten Belegen | Auftragsalarm-Testmails bestätigt; Empfang der Ausfall- und Restore-Meldungen am 19.12. bestätigt; übrige Nachweise offen | teilweise | [Überwachung Stufe B](./ueberwachung-stufe-b.md) |
| 29.10 – synthetischer Probelauf | Fabian / QA | vor Scan-Nutzung | [Abnahmebericht](../abnahme/09-probelauf.md): lokale Generalprobe; Gate nicht bewertet; kein Gate für Upload und Mail | lokal geprobt | [Anleitung Probelauf](./probelauf-synthetisch.md) |
| 31.7 – Wechsel und Bereinigung | Fabian / Infra | Bereinigung frühestens 17.12.2026 | Deploy 16.12. erfolgt; A-Volumes am 17.12. gelöscht, restliche Bereinigung nach Plan im geschützten Wechselprotokoll (vor echten Belegen), [Wechselprotokoll](../abnahme/wechsel-stufe-b-vorlage.md) und Bereinigungsnachweis offen | teilweise erfolgt | [Wechseldrehbuch](./wechsel-stufe-b.md) |
| 44.7 – Security-Abnahme | Review / Zweitlesung / Fabian | vor echten Belegen | Baseline dokumentiert; SR-B12-03 nachgeprüft, SR-B14-01 betrieblich nachgewiesen. SR-B11-01: Beobachtung seit 19.12.2026 aktiv; Durchsetzung frühestens nach 14 Tagen. SR-B11-02 umgesetzt und ausgeliefert, betriebliche Nachprüfung erfolgt. P-B11-06: geprüft am 20.12.2026, Teilbefund befristet angenommen (Fabian, 19.12.2026) bis 31.03.2027. SR-B13-04: behoben; Restrisiko des nicht ausgelösten Alarms angenommen (Fabian, 19.12.2026). Prüfliste am 20.12.2026 durch Fabian abgenommen; Berichtsfreigabe offen | offen | [Abschlussbericht](../sicherheit/abschlussbericht-2026-12.md) |
| Rauchtest nach dem Stufe-B-Deploy | Fabian | nach jedem weiteren Deploy wiederholen | 20.12. am Live-Stand `9b7999898`: Go-Probe 21/21 und Rauchtest 23/23 | bestanden | [Rauchtest-Anleitung](./rauchtest-go.md) |
| Trennung der beiden Mandanten im Browser | Fabian | vor dem Go | Am 17.12. durch Fabian am Live-Stand `c018d7366` mit je einem Testbeleg geprüft und als bestanden gemeldet: Eingangskorb, Suche, direkte Adresse und Jahresexport, in beide Richtungen; Chat, soweit verfügbar | bestanden, Würdigung beim Go | Meldung Fabian vom 17.12.2026 |
| 44.3/44.4 – Prüfliste Betrieb und passive ZAP-Baseline | Fabian; Infra unterstützt | vor echten Belegen und vor Abschluss 44.7 | [Prüfliste](../sicherheit/pruefliste-betrieb.md) am 20.12.2026 durch Fabian abgenommen; [Staging-Baseline](./zap-baseline-staging.md) am 16.12.2026 vollständig ausgeführt und bewertet | abgenommen | [Prüfliste Betrieb](../sicherheit/pruefliste-betrieb.md) und [ZAP-Anleitung](./zap-baseline-staging.md) |
| Sicherung und Zweitkopie | Fabian / Infra | 17.12.2026 | Sicherung und Zweitkopie belegt; die Restore-Probe auf Stufe B bestand für beide Mandanten. Details und Nachweisgrenzen: [Laufprotokoll](./restore-probe-lauf-2026-12.md). | Probe bestanden; ergänzende Prüfungen offen | [Laufprotokoll](./restore-probe-lauf-2026-12.md) |
| Alarmzustellung für Überwachung, Probe und Sicherung | Fabian / Infra | gemäss den jeweiligen Gates | Empfang der Ausfall- und Restore-Meldungen am 19.12. bestätigt; übrige Nachweise offen | teilweise | [Überwachung Stufe B](./ueberwachung-stufe-b.md) und [Restore-Nachweisentwurf](../abnahme/restore-probe-nachweise.md) |
| Go Stufe B ohne echte Belege | Fabian | 18.12.2026 | [Security-Berichtsentwurf](../sicherheit/abschlussbericht-2026-12.md) und diese Liste; **Go erteilt von Fabian am 18.12.2026** (Stufe B ohne echte Belege); Abweichungen und vor 31.8 nachzuholende Nachweise im geschützten Wechselprotokoll | Go erteilt | [Wechseldrehbuch](./wechsel-stufe-b.md) |

«Lokal geprobt» bezeichnet ausschliesslich lokale Prüfungen und ist keine Gate-Abnahme. Der Go/No-go-Entscheid für Stufe B ohne echte Belege
ist am 18.12.2026 gefallen (Go); der Entscheid vom 12.12. hatte den Start ohne echte Belege geplant. Die [Aufgabenübersicht](../aufgabenstand-2026-12-09.md) nennt ihren jeweiligen Zählstand.

## Entscheidsfolge am 17./18.12.

Verwaltungsclient, Mailversand, Einladungen und Anmeldung sind erfolgt; beide Inhaber haben nach
dem zweiten Deploy je einen Passkey eingerichtet. Die Mandantenprüfung belegt den leeren
Startbestand vor dem ersten Manifest; nicht prüfbare Punkte bleiben separat nachzuweisen.

### Vor dem Wechsel: Restore-Probe und Überwachung

Der Stufe-A-Lauf vom 15.12. genügte für den Wechsel; die Stufe-B-Restore-Probe bestand am 17.12.
für beide Mandanten aus der Zweitkopie. Ergänzende Prüfungen und Grenzen stehen im
[Laufprotokoll](./restore-probe-lauf-2026-12.md).
Die Alarme für fehlgeschlagene Aufträge 31.5 sind mit dem Deploy vom
17.12. ausgerollt; Testmails für beide Mandanten sind am 18.12. zugestellt und bestätigt. Prüfliste
Betrieb und Freigabe des Abschlussberichts aus 44.7 folgen ebenfalls vor echten Belegen; die passive
Staging-Baseline ist dokumentiert (#1468).
Die übrigen Wechselvoraussetzungen einschliesslich der übrigen Nachweise zu 31.5, 31.11–31.15 und 44.6
bleiben bestehen. 44.6: SR-B12-03 und SR-B14-01 sind nachgewiesen; SR-B13-04: behoben; Restrisiko des nicht ausgelösten Alarms angenommen (Fabian, 19.12.2026). Repo-Tests ersetzen keine Betriebsnachweise.

**Abbruch:** Fehlt ein erforderlicher Systemlauf, Alarm, Zählvergleich oder Betriebsnachweis, ist er rot
oder nicht dem freigegebenen Stand zuzuordnen, bleibt das zugehörige Gate offen; Fabian entscheidet
über Massnahmen und Termin. Der bereits erfolgte B-Deploy ersetzt keinen solchen Nachweis.

### 17.12: Ausstehende Bereinigung und Prüfungen

1. **Vorprüfung.** Fabian/Infra gleichen freigegebene Compose-Datei, Ziel, Inventar, Bereitschaft der anderen
   Anwendungen und die geltenden Wechselvoraussetzungen ab. Ein letzter Stufe-A-Deploy entfällt. Die Stufe-B-Netze
   sind gesondert zu prüfen.

   **Abbruch:** Ein Gate fehlt, das Ziel oder Inventar ist unvollständig, ein Eingang schreibt noch oder die
   Stufe-B-Konfiguration ist nicht freigegeben. **Rückweg:** vor der Bereinigung im Testbetrieb bleiben und die
   Bereinigung verschieben.

2. **Testbestand bereinigen.** Erst nach dem letzten Upload mindestens 24 Stunden warten und sicherstellen, dass
   sämtliche betroffenen Sperren abgelaufen sind. Danach nur den vollständig inventarisierten Stufe-A-Testbestand
   nach dem freigegebenen Verfahren ohne Bypass bereinigen. Zugangsdaten und Daten-/Manifest-Schlüssel bleiben;
   Test- und Scan-Eingänge, Datenbanken, Buckets und Testschlüssel sind getrennt zu prüfen. Das Wechselprotokoll
   hält nur IDs und Zähler fest.

   **Abbruch:** Die 24-Stunden-Frist oder Sperren sind nicht abgelaufen, der letzte Upload ist unklar, ein Bestand
   ist nicht vollständig inventarisiert, die Herkunft ist unklar oder es wird eine nichtsynthetische Datei
   gefunden. Keine Sperre umgehen oder verkürzen.

   **Rückweg:** Die Bereinigung ist endgültig; ein Rollback stellt gelöschte Testdaten nicht wieder her. Bei
   Teilfehlern weitere Löschungen stoppen, nichts mit Bypass erzwingen und Fabian
   entscheiden lassen. Ein identischer Rückbau auf Stufe A ist nicht belegt.

3. **Stufe B prüfen.** Der Deploy und die Anlage beider Mandanten erfolgten am 16.12. vor der
   Bereinigung. Vor Nutzung müssen der produktive Bucket, seine Sperren, der dokumentenfreie
   Startbestand und allfällige systemgenerierte Manifestobjekte,
   Anmeldung, beide Zeitstempeldienste, Netz-/Secret-Trennung und Bereitschaft der Dienste im Wechselprotokoll belegt
   sein.

   Der Worker kann Tagesmanifeste auch ohne Beleg-Upload unter `manifest/` ablegen. Diese Objekte
   sind von Belegdateien unter `eingang/` oder `archiv/` zu unterscheiden; die bestehende
   Leerheitsprüfung `produktiv-pruefen` akzeptiert auch Manifestobjekte nicht und ist auf der
   laufenden Stufe B daher kein Inhaltsnachweis.

   **Abbruch:** Deploy, Health, Netzprüfung, Anmeldung oder Zielabgleich schlägt fehl. Echte Belege bleiben
   gesperrt. Eingänge geschlossen halten, Korrektur per PR und neuen Deploy durchführen; kein Rückbau auf A.
   Ein Workflow-Rollback setzt nicht automatisch Compose-Konfiguration, Volumes oder Datenbankschema zurück.

### 18.12: Betriebsprüfung und Go/No-go

Vor dem Entscheid prüft Fabian die Nachweise der Checkliste am tatsächlich ausgerollten Stand: Health und
Überwachung nach dem Wechsel und die geltenden Wechselvoraussetzungen. Die Auftragsalarm-Testmails wurden am 18.12.
bestätigt; weitere Nachweise bleiben offen. Die Prüfliste Betrieb ist am 20.12.2026 abgenommen; die Freigabe des Abschlussberichts folgt vor echten Belegen.
Die Stufe-A-Restore-Probe nach 31.4 ersetzt nicht die spätere Stufe-B-Probe 31.9.

**Go ohne echte Belege** erteilt ausschliesslich Fabian und dokumentiert es im Wechselprotokoll, wenn die dafür
geltenden Nachweise vorliegen und kein entsprechendes No-go-Kriterium offen ist. Echte Eingänge bleiben geschlossen.
Der spätere Entscheid für echte Belege setzt die Behebung der hohen Befunde und die vollständige Security-Abnahme
44.7 voraus; die geltenden Nachweise nach 31.8 bleiben erforderlich. Der aktive Penetrationstest folgt ebenfalls
erst nach Behebung der hohen Befunde und 44.7 nach dem Start bis Ende März 2027 auf einer getrennten Testinstanz. Erst nach der gesonderten Freigabe folgt der begrenzte
Echtbeleg-Probelauf 30.1; Upload und Mail sind ab dem gesonderten Go zulässig. Scan folgt erst nach erfolgreich
ausgewertetem Probestapel 29.10; SFTP läuft weiter (organisatorische Regel). Nach dem Probelauf mit echten
Belegen und vor dem Bestandsimport bleibt 31.9 erforderlich.

**No-go:** Jeder fehlende, widersprüchliche oder nicht erfolgreiche Pflichtnachweis verhindert die zugehörige
Freigabe. Echte Belege und normale Eingänge bleiben bis zur gesonderten Freigabe gesperrt. Fabian entscheidet
über Termin und Massnahmen; ein erfolgreiches Repository- oder PR-Ergebnis ersetzt diese Entscheidung nicht.

**Rückweg:** Vor dem ersten echten Beleg bleiben Eingänge geschlossen und Korrekturen laufen ausschliesslich
über den freigegebenen Betriebsweg. Nach Eingang echter Belege nicht auf Stufe A mit verkürzten Sperren
zurückschalten und keine produktiven Dateien oder Bucket-Versionen verwerfen. Bei einem Fehler weitere Eingänge
stoppen und nach dem freigegebenen Wiederherstellungsverfahren vorgehen.

## Offen für Fabian

- Erledigt 18.12.2026: Go für Stufe B ohne echte Belege erteilt; es öffnet keine Eingänge für echte Belege.
- Das gesonderte Go nach 31.8 entscheidet Fabian anhand der dann vorliegenden Betriebsnachweise.

Die Prüfliste Betrieb ist am 20.12.2026 abgenommen; die Freigabe des Abschlussberichts bleibt vor echten
Belegen geschuldet. Die Auftragsalarm-Testmails wurden bestätigt. Die Stufe-B-Restore-Probe bestand für beide Mandanten; ergänzende Nachweise stehen im
[Laufprotokoll](./restore-probe-lauf-2026-12.md). Der aktive Penetrationstest folgt nach Behebung der hohen Befunde
und 44.7. Die Leistungsmessung 31.6 bleibt nach dem Start geschuldet, ist aber kein Wechsel- oder Go-Gate.
