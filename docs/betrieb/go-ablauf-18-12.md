# Ablauf und Status: Wechsel und Go Stufe B am 18.12.2026

Diese Übersicht hält den Schreibstopp und Deploy am 16.12., die Bereinigung und das Go für Stufe B am
18.12. fest. Fabian erteilte das gesonderte Go 31.8 für echte Belege am 21.12.2026. Upload und Mail sind
ab diesem Go zulässig; Scan erst nach dem erfolgreich ausgewerteten Probestapel 29.10 und der Messung 31.6.
Die Tabelle ist eine Statusübersicht, kein Betriebsnachweis.
Alle Nachweise gehören ins geschützte Wechselprotokoll; hier keine Betriebswerte, Zugangsdaten, Schlüssel,
Personendaten oder Dokumentinhalte eintragen.

**Ist-Stand 16.12.2026:** Stufe A ist seit 13:22 Uhr gestoppt. Stufe B wurde um 14:07 Uhr mit
Deploy-Lauf `49801679314` und Commit `387024b87` vor der Bereinigung ausgerollt. Beide Mandanten
sind angelegt und in der Sicherungsliste enthalten. Stand 16.12.: Stufe-A-Buckets und Volumes bestehen noch;
Bereinigung frühestens am 17.12. ab 13:22 Uhr, nach Prüfung von Frist, Sperren, Inventar und
Freigabe durch Fabian; die drei unbenutzten Stufe-A-Volumes sind am 17.12. um 13:25 nach lesender Prüfung und
Freigabe durch Fabian gelöscht. Der Stufe-A-Test-Bucket wurde am 18.12.2026 gelöscht.

**Betriebsstand 17.12.2026:** Sicherungen, Manifeste und die Zustellung der Monatsberichte sind
belegt; ausführliche Sicherungs- und Restore-Laufdaten stehen im
[Laufprotokoll](./restore-probe-lauf-2026-12.md).

Der dritte Deploy auf Stufe B war erfolgreich; beide Inhaber haben sich nach dem zweiten Deploy
angemeldet und je einen Passkey eingerichtet. Die Restore-Probe auf Stufe B bestand für beide
Mandanten aus der Zweitkopie; Details und Nachweisgrenzen stehen im
[Laufprotokoll](./restore-probe-lauf-2026-12.md).

**Sicherung und Restore-Probe 20.12.2026:** Die Sicherung lief von 16:57 bis 17:12,
war erfolgreich und ist in der Zweitkopie enthalten. Die Restore-Probe lief von 17:18
bis 17:42, bestand für beide Mandanten aus der Zweitkopie derselben Tages-Sicherung;
je 34 Versionen, Sperrprüfung und Prüflauf mit 0 Abweichungen. Der
[Restore-Nachweis](../abnahme/restore-probe-nachweise.md) führt die Zahlen.

Den aktuellen Stand der Workflow-Patches zeigt das [Patchinventar](./workflow-patches.md).
Die vollständige, quellengeprüfte Reihenfolge für beide Mandanten steht in der
[Produktivgang-Matrix](./produktivgang-beide-mandanten.md).
Die Rückwege und Punkte ohne Wiederkehr je Wechsel- und Go-Schritt stehen in
[Rückweg beim Wechsel](./rueckweg-wechsel.md); sie ersetzen keinen Betriebsnachweis oder die Freigabe durch Fabian.

| Zeitpunkt | Schritt | Wer | Nachweis/Prüfbefehl | Rückweg |
| --- | --- | --- | --- | --- |
| 21.12.2026 | Abschlussbericht freigegeben, Security-Abnahme 44.7 und Go 31.8 für echte Belege erteilt. | Fabian / Review | [Abschlussbericht](../sicherheit/abschlussbericht-2026-12.md) und [Echtbeleg-Checkliste](./start-echtbelege.md). | Upload und Mail ab Go; Scan nach 29.10 und Messung 31.6. |
| Bis 31.03.2027 | Entscheid Fabian 20.12.2026 zu A13: Die bestandene lokale Wiederaufbauprobe mit synthetischen Daten genügt für das Go; der Weg auf eine neue VPS ist bis 31.01.2027 zu beschreiben, eine Probe auf einer echten neuen VPS folgt bis 31.03.2027. | Fabian / Infra | [Prüfliste Betrieb](../sicherheit/pruefliste-betrieb.md) und [Restore-Nachweis](../abnahme/restore-probe-nachweise.md). | A13 ist für das Go gedeckt. |
| Nach Wechsel | Auftragsalarm-Testmails sowie Ausfall-, Neustart- und Restore-Meldungen bestätigt; nicht eigens ausgelöste Alarmfälle sind als Restrisiko bis 31.03.2027 angenommen. 31.6 bleibt geschuldet, kein Go-Gate. | Fabian / Infra | [Überwachung](./ueberwachung-stufe-b.md) und geschützter Nachweis. | 31.6 am 27.12.2026 vor Öffnung des Scan-Eingangs. |
| Vor Scan-Nutzung | Synthetischen Probelauf 29.10 erfolgreich auswerten. Entscheid Fabian 19.12.2026: kein Gate für Upload und Mail nach dem gesonderten Go; SFTP läuft weiter, die Scan-Regel ist organisatorisch. | Fabian / QA | Protokoll zum [Probelauf](../abnahme/09-probelauf.md) und [Spec 09, Aufgabe 29.10](../../.kiro/specs/09-produktivimport/tasks.md). | Bei fehlendem oder abweichendem Nachweis keine echten Belege scannen. |
| Vor dem Go | Sicherung und Restore-Probe vom 20.12. für beide Mandanten bestanden; nicht eigens ausgelöste Alarmfälle aus 31.4 sind bis 31.03.2027 als Restrisiko angenommen. Ergänzende Aufgaben 31.11, 31.14 und 31.15 bleiben offen. | Fabian / Infra / QA | [Laufprotokoll](./restore-probe-lauf-2026-12.md) und geschütztes Protokoll. | 31.9 bleibt vor dem Bestandsimport erforderlich. |
| 16.12., 13:22 | Stufe A gestoppt; Sender, Schreibwege und letzten tatsächlichen Upload separat bestätigen. | Fabian / Infra | Geschützter Nachweis in der [Wechselprotokoll-Vorlage](../abnahme/wechsel-stufe-b-vorlage.md). | Bei unklarem Schreibschutz oder letztem Upload keine Testdaten löschen. |
| 17.12., zuerst | Den am 16.12. protokollierten Stufe-A-Stopp und letzten A-Upload nachweisen; bestätigen, dass kein Container mehr an A-Volumes hängt. Kein letzter A-Deploy. | Fabian / Infra | [Wechseldrehbuch](./wechsel-stufe-b.md), geschütztes Wechselprotokoll. Keine Stopp-, Start- oder Statusprüfung auf die laufende Stufe B anwenden. | Bei fehlendem Nachweis oder offener Sperre Bereinigung verschieben. |
| 17.12., frühestens 13:22 Uhr | Testbestand nur nach mindestens 24 Stunden seit dem letzten tatsächlichen Upload und nach Ablauf sämtlicher Sperren freigeben. Ein Datumseintrag allein genügt nicht. | Fabian / Infra | Zeit- und Sperrprüfung sowie Freigabe im [Wechselprotokoll](../abnahme/wechsel-stufe-b-vorlage.md), nach [Spec 01, Aufgabe 31.7](../../.kiro/specs/01-archiv-kern/tasks.md). | Wenn Frist oder Sperren offen sind, Bereinigung verschieben. Keine Sperre umgehen oder verkürzen. |
| 17.–18.12. | Stufe-A-Testbestand bereinigt; Test-Bucket am 18.12. gelöscht. Je zwei bekannte Testbelege pro Mandant bleiben gekennzeichnet. Lesende Prüfungen vom 17. und 20.12. ersetzen `wechsel_pruefen.py`. | Fabian / Infra | Geschütztes Wechselprotokoll; [Spec 01, Aufgabe 31.7](../../.kiro/specs/01-archiv-kern/tasks.md). | Vor dem Go lesend ohne Abweichung geprüft. |
| 16.12., 14:07 Uhr | Stufe B ausgerollt, beide Mandanten angelegt und Sicherungsliste ergänzt. Erste tägliche Sicherung und Tagesmanifeste sind belegt; Grundkonfiguration, Schutz und Health bleiben separat zu prüfen. | Fabian / Infra | Deploy-Lauf `49801679314`, Commit `387024b87`; weitere Nachweise im [Wechselprotokoll](../abnahme/wechsel-stufe-b-vorlage.md). | Bei Abweichung Eingänge geschlossen halten; kein Rückbau auf A. |
| 17.12. | Dritter Deploy auf Stufe B erfolgreich; beide Inhaber haben sich nach dem zweiten Deploy angemeldet und je einen Passkey eingerichtet. | Fabian / Infra | Deploy und Restore-Probe im [Laufprotokoll](./restore-probe-lauf-2026-12.md); Vorprobe #1482 gemergt, Folge-PR #1492. | Stand 17.12.: übrige Nachweise vor dem gesonderten Go noch offen; Go 31.8 wurde am 21.12. erteilt. |
| Nach Anlage beider Mandanten | Produktive Startwerte aus den Seeds und separate Laufzeitwerte prüfen; keinen Stufe-A-Testbestand als Quelle verwenden. Die [Einstellungsübersicht](./produktivgang-beide-mandanten.md#frische-anlage-auf-stufe-b) nennt Fundstellen und offene Einrichtungsbedarfe. | Fabian / Infra | Seed-Konfiguration, Realm-/Client-Sollbestand und wirksame Laufzeitwerte im geschützten Nachweis; keine Geheimnisse oder Werte echter Belege hier festhalten. | Fehlende oder ungeklärte produktive Werte vor dem betreffenden Funktions-Go klären; nicht aus Testdaten übernehmen. |
| Vor einer späteren KI-Freigabe für `fabian-aschwanden` oder einen anderen nicht freigegebenen Mandanten | Req 8.9 prüfen und Stichprobenweg klären. Die Freigabe erfolgt ausschliesslich über `archiv mandant konfiguration ki-freigeben <code> --wer <name> --abnahme <verweis>` nach dokumentierter Abnahme; nicht über die Inhaber-Oberfläche. | Fabian / Betreiberkommando | [Spec 05, Req 8.4 und 8.9](../../.kiro/specs/05-mandanten-konfiguration/requirements.md); [Offene Entscheide](./produktivgang-beide-mandanten.md#abnahme-ohne-eigenen-golden-datensatz). | Fabian bewertet die Stichprobe später selbst; ohne geklärten Stichprobenweg keine spätere Freigabe ausführen. Chat und Einbettungen sind nicht an diese Freigabe gekoppelt. |
| 16.12., nach Mandantenanlage | Geschäftsjahr-Regel für den privaten Mandanten geprüft: `mandant pruefen` meldete `Belegdatum` `OK`; die Regel ist wirksam. Der tatsächliche Jahreswechseltest bleibt offen. | Fabian / Infra | [Go-Checkliste privater Mandant](./privater-mandant-go.md) sowie [Start mit echten Belegen: Geschäftsjahr nach Belegdatum](./start-echtbelege.md). | Bei späteren Änderungen Wirksamkeit erneut prüfen; bei Abweichung Ursache beheben. |
| Vor Inhaber-Einladungen | Verwaltungsclient und Mailversand mit `verwaltung-einrichten-vorlage.sh` einrichten und prüfen. | Fabian | [Keycloak-Anleitung](../../deploy/infomaniak/keycloak/README.md#verwaltungsclient-und-smtp-aufgabe-193). | Bei Fehler keine Einladungen; Ursache klären. |
| Nach Verwaltungsclient und aktiver Belegdatum-Regel, vor `mandant pruefen` | Beide Inhaber mit `mandant inhaber-einladen` einladen; getrennte Anmeldung und Passkeys prüfen. Zwei unterschiedliche E-Mail-Adressen verwenden. | Fabian | [Go-Checkliste privater Mandant](./privater-mandant-go.md) und [Anleitung Verwaltung](../anleitung-verwaltung.md). | Bei Problemen keine echten Eingänge öffnen. |
| Vor dem Deploy, private Scans vorbereiten | Repo-Variable `ARCHIV_SCAN_MANDANTEN` um `scan-fabian=fabian-aschwanden` ergänzen und die bestehende Zuordnung erhalten. In `ARCHIV_SFTP_SCHLUESSEL` eine Zeile für denselben Benutzernamen ergänzen; den bestehenden öffentlichen Schlüssel beibehalten. Die Workflow-Ergänzung ist auf `origin/main` enthalten; den Patch nicht erneut anwenden. | Fabian | Der Deploy schreibt die Zuordnung in die Bundle-`.env`; Compose reicht sie an die API. Der Schlüssel wird als Secret-Datei an den SFTP-Dienst gereicht und erzeugt dort ein eigenes Benutzerverzeichnis. Zuordnung, Schlüsselname und Mandant nach Deploy prüfen; Details in der [Go-Checkliste privater Mandant](./privater-mandant-go.md). | Ohne passende Variable und Schlüssel private Scans geschlossen lassen. |
| Vor dem Deploy, Empfänger für Alarmmeldungen | Das Secret `ARCHIV_ALARM_EMPFAENGER_URINET` der Umgebung `produktion` gilt für beide Mandanten (Entscheid Fabian 15.12.2026); kein eigenes Secret für `fabian-aschwanden`. | Fabian | Der Deploy schreibt den validierten Wert in die Bundle-`.env`; Compose reicht ihn an die API-Konfiguration beider Mandanten. Zustellung über den freigegebenen Betriebsweg prüfen; keine Empfängerwerte im Ablaufplan festhalten. Details in der [Go-Checkliste privater Mandant](./privater-mandant-go.md). | Ohne Secret bricht der Deploy ab. Bei fehlender Zustellung den privaten Go-Prüfpunkt offen lassen. |
| 18.12., vor Go | Mandantenbereitschaft mit `archiv mandant pruefen <mandant-code> --json` prüfen; `NICHT_PRUEFBAR` ist kein Erfolg. Öffentliche Go-Probe und Rauchtest wurden anschliessend am 19.12. vollständig bestanden. | Fabian / Infra / QA | `archiv mandant pruefen <mandant-code> --json` gemäss [Mandantenbereitschaft prüfen](./mandant-pruefen.md); spätere öffentliche Prüfung gemäss [Go-Probe](./go-probe.md) und [Rauchtest](./rauchtest-go.md). | Weitere nicht prüfbare Punkte und Betriebsnachweise bleiben vor der Freigabe echter Belege separat nachzuweisen. |
| 18.12., Go/No-go | Go für Stufe B ohne echte Belege dokumentiert. | Fabian / Infra / QA | Entscheid im [Go/No-go](./go-no-go-18-12.md). | Gesondertes Go 31.8 folgte am 21.12.2026. |
| Nach Go, vor echten Belegen | Sicherung und Restore-Probe vom 20.12.2026 sind im Nachweis dokumentiert; nicht eigens ausgelöste Alarmfälle sind als Restrisiko angenommen. Ergänzende Teilaufgaben 31.11, 31.14 und 31.15 bleiben offen. | Fabian / QA; Restore: Fabian / Infra | [Restore-Nachweis](../abnahme/restore-probe-nachweise.md) und geschütztes Protokoll. | 31.9 bleibt vor dem Bestandsimport erforderlich; 44.7 und Go 31.8 sind erteilt. |
| Ab 21.12.2026 | Upload und Mail sind zulässig. Scan erst nach dem erfolgreich ausgewerteten Probestapel 29.10 und der Messung 31.6; danach Probelauf mit wenigen echten Belegen, Restore-Probe auf Stufe B gemäss 31.9 und erst dann Bestandsimport. | Fabian / QA; Restore: Fabian / Infra | [Spec 09, Aufgaben 30.1 und 30.3](../../.kiro/specs/09-produktivimport/tasks.md), [Spec 01, Aufgaben 31.6 und 31.9](../../.kiro/specs/01-archiv-kern/tasks.md) und [Go/No-go-Checkliste](./start-echtbelege.md). | Ohne grüne 31.9-Probe kein Bestandsimport. |
| Vor dem Go für echte Belege / danach bis 31.01.2027 | Fabian hat die aktuelle Verfahrensbeschreibung am 20.12.2026 freigegeben; der Treuhänder liest sie nach dem Go bis Ende Januar gegen. | Fabian / Treuhänder | [Verfahrensbeschreibung](../verfahrensbeschreibung.md). | Gegenlesen und Ablage als PDF/A bleiben offen. |

## Nach dem Go

- **31.6:** Leistungsmessung am 27.12.2026, vor Öffnung des Scan-Eingangs.
- **Workflow-Ergänzung und Repo-Variablen:** Die Ergänzung ist laut [Patchinventar](./workflow-patches.md) übernommen; die nötigen Repo-Variablen (optional, leer = Standard) müssen vor dem Deploy gesetzt sein. Die Übernahme belegt weder die spätere Einstellung der Variablen noch die Zustellung oder den Scan-Betrieb. Quelle: [Go-Checkliste privater Mandant](./privater-mandant-go.md).
- **Scan-Eingang:** Probestapel 29.10 erfolgreich auswerten, bevor echte Belege gescannt werden.
- **Schlüssel:** Daten- und Manifest-Schlüssel blieben beim Wechsel am 16.12. unverändert; eine Rotation war nicht Teil des Ablaufs. Einen späteren Schlüsselwechsel separat nach dem dokumentierten Verfahren durchführen. Quellen: [Spec 01, Aufgabe 31.7](../../.kiro/specs/01-archiv-kern/tasks.md), [Datenschlüssel wechseln](./datenschluessel-wechsel.md).
- **Rollen:** In den Betriebsquellen ist kein Schritt Claude zugewiesen. Keine Zuständigkeit an Claude übertragen, ohne eine Quelle oder Fabians Bestätigung.
