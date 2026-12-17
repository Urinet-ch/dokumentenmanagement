# Produktivgang-Matrix für beide Mandanten

Arbeitsmatrix für den geplanten Weg vom 15. bis 18.12.2026 und die erste
Betriebswoche. Sie führt die Aufgaben aus der [Aufgabenübersicht](../aufgabenstand-2026-12-09.md),
dem [Ablaufplan](./go-ablauf-18-12.md), der [Go/No-go-Unterlage](./go-no-go-18-12.md),
der [Checkliste für den privaten Mandanten](./privater-mandant-go.md), dem
[Rauchtest](./rauchtest-go.md), der [Hypercare-Anleitung](./hypercare-erste-woche.md)
und der [Mandantenprüfung](./mandant-pruefen.md) zusammen.
Die quellengeprüften Go-Abläufe aus [KBGOTAG, PR #1381](https://github.com/Urinet-ch/dokumentenmanagement/pull/1381)
sind die Ausgangsbasis; diese Matrix ergänzt die mandantenübergreifende Reihenfolge und die Hypercare-Prüfungen.

**Ist-Stand 16.12.2026:** Stufe A ist seit 13:22 Uhr gestoppt; Stufe B wurde um 14:07 Uhr mit
Deploy-Lauf `49801679314` und Commit `387024b87` vor der Bereinigung ausgerollt. Beide Mandanten
sind angelegt und in der Sicherungsliste enthalten. Verwaltungsclient und Mailversand sind eingerichtet;
beide Inhaber sind eingeladen und angemeldet. `mandant pruefen` endete für beide mit Exit 0 bei leerem
Startbestand vor dem ersten Manifest. Stufe-A-Buckets und Volumes bestehen noch;
Bereinigung frühestens am 17.12. ab 13:22 Uhr, nach Prüfung von Frist, Sperren, Inventar und
Freigabe durch Fabian; die Bereinigung ist nicht erfolgt. Die Bedingungen von 44.7 bleiben offen.
Auftragsalarm #1449 ist auf `main`, aber nicht deployt. Exit 0
ersetzt keine unabhängigen Nachweise nicht prüfbarer Punkte.

**Nach der ersten Nacht, 17.12.2026:** Die erste tägliche Sicherung mit beiden Mandanten war erfolgreich.
Das erste Tagesmanifest vom 16.12. wurde je Mandant erzeugt, signiert und mit zwei Zeitstempeln und
Sperrfrist versehen; die Prüfläufe ergaben keine Abweichung. Laut Fabian sind die Monatsbericht-Mails
beider Mandanten angekommen; Versandweg und Empfänger dieser Mails sind belegt. Auftragsalarm #1449
war zu diesem Stand noch nicht deployt; der Alarm bei fehlender Sicherung, Restore auf Stufe B und
Passkeys blieben unbelegt.
Die Monatsbericht-Mails ersetzen keine Alarmnachweise.

**Zweiter Deploy am 17.12.2026:** Commit `de6c2f5a0` wurde mit Lauf `50005349350` erfolgreich auf Stufe B
deployt. Die Migration mit Changeset 230 verursachte einen Unterbruch von rund vier Minuten. Bei der
lesenden Nachprüfung waren die Dienste gesund, die App-Rechte auf beiden Alarmtabellen wie vorgesehen,
`Cache-Control: no-cache` auf den Seiten der Web-App und keine Fehler im Log festgestellt. Die Anmeldung
beider Inhaber nach diesem Deploy sowie die Zustellung einer Auftragsalarm-Mail sind noch offen.

Die Deploy-Vorprobe mit synthetischen Daten war bestanden; sie ist in
[#1482](https://github.com/Urinet-ch/dokumentenmanagement/pull/1482) dokumentiert und ist keine
Restore-Probe. Am 17.12. um 09:27 war der Vollexport beider Mandanten auf Stufe B erfolgreich;
beide Ketten beginnen damit neu. Die Zweitkopie wurde danach abgeholt (Workflow-Lauf
`50012911962`). Beide Probe-Buckets bestehen mit
eingeschalteter Versionierung und Object Lock. Die erste Restore-Probe auf Stufe B (Workflow-Lauf
`50013154544`) scheiterte: Abruf der Zweitkopie, Entschlüsselung, Datenbank, Realm, API-Start und
Anmeldung bestanden; «Geschützter Aufruf» scheiterte, weil der zuerst gewählte Mandant noch kein
archiviertes Dokument hatte. Bucket-Wiederherstellung, Sperrprüfung, Prüflauf und Zählvergleich
wurden nicht erreicht. Die Probe ist zu wiederholen und gilt nicht als bestanden oder teilweise
bestanden. #1486 ist gemergt, aber noch nicht deployt. Deploy und bestandene Probe beider Mandanten
bleiben Voraussetzung für echte Belege.

**Stand des Deploys:** `de6c2f5a0` (17.12.2026).
«Repo umgesetzt» bezeichnet nur Code, Anleitung oder einen gemergten PR. Es
belegt keine Ausführung, Betriebsfreigabe oder erfolgreiche Zustellung. Alle
Betriebsnachweise gehören ins geschützte Wechsel- beziehungsweise Tagesprotokoll,
nicht in dieses öffentliche Repository. «Später» bezeichnet Schritte ausserhalb
des Go ohne echte Belege am 18.12.; sie bleiben gesperrt, bis ihr eigenes Gate
und ein gesonderter Entscheid erfüllt sind.

| Schritt | Mandant (urinet / fabian-aschwanden / beide) | Wer (Fabian / Claude-Repo / Infra-Repo / Betreiberkommando) | Werkzeug oder Dokument (Link) | Nachweis (was belegt es) | Stand im Repo (umgesetzt mit PR-Nr. / offen) | Reihenfolge-Abhängigkeit |
|---|---|---|---|---|---|---|
| **Betriebs- und Security-Voraussetzungen, teilweise vor Echtbelegen** |||||||
| 31.5 Überwachung und Alarmierung einrichten; einschliesslich App-Health, Fehleraufträge, Restore-Status, fehlende Messungen, VPS-Ereignisse und Zustellung | beide | Fabian / Infra-Repo | [Aufgabe 31.5](../../.kiro/specs/01-archiv-kern/tasks.md); [Überwachung Stufe B](./ueberwachung-stufe-b.md); [`ueberwachung_pruefen.py`](../../tools/ueberwachung_pruefen.py) | Externes Monitoring, Regeln und erfolgreicher Zustelltest im geschützten Nachweis; das Repo-Skript ist nur eine Momentaufnahme | Auftragsalarm mit Deploy vom 17.12. ausgerollt; Mailzustellung und übrige Nachweise zu 31.5 offen | Übrige Nachweise vor 31.7; Zustellung der Auftragsalarm-Mail vor echten Belegen, bis dahin täglich manuell prüfen |
| Speichermessung und Schutzmassnahmen aus 31.3 als erledigt führen; die getrennte Prüfung beim Wechsel bleibt erforderlich | beide | Fabian / Infra-Repo | [Aufgabe 31.3](../../.kiro/specs/01-archiv-kern/tasks.md); [Messbericht](../spikes/stufe-a-speicher.md) | Zweiter Messlauf und Schutzmassnahmen laut Aufgabenstand erledigt; Stufe-B-Netzprüfung weiterhin im Wechselprotokoll nachweisen | 31.3 erledigt, Repo-Nachweis im Messbericht, Umsetzung #1207; Wechselprüfung offen | Vor 31.7; kein Ersatz für die Prüfung der Stufe-B-Netze |
| Prüfliste Betrieb erstellen (44.3) | beide | Claude-Repo / Infra-Repo | [Prüfliste](../sicherheit/pruefliste-betrieb.md); [Aufgabe 44.3](../../.kiro/specs/13-security-review/tasks.md) | Prüfpunkte aus Review und Stufe-B-Anforderungen in der Prüfliste | Erledigt; Erstellung #1175, Folgeanpassungen #1264 | Voraussetzung für 44.4 |
| Prüfliste Betrieb ausführen und passive Staging-Baseline erstellen (44.4) | beide | Fabian / Infra-Repo / Betreiberkommando | [Prüfliste](../sicherheit/pruefliste-betrieb.md); [ZAP-Anleitung](./zap-baseline-staging.md); [Aufgabe 44.4](../../.kiro/specs/13-security-review/tasks.md) | Ausgefüllte Prüfliste und Baseline-Ergebnis im geschützten Abnahmenachweis; Abweichungen werden im Bericht erfasst | Staging-Baseline dokumentiert (#1468); Ausführung der Prüfliste offen | Nach 44.3; vor 44.5 und 44.7 |
| Bericht vervollständigen und Nachprüfung der Behebungen abschliessen (44.5–44.6) | beide | Claude-Repo / Fabian | [Security-Bericht](../sicherheit/abschlussbericht-2026-12.md); [Aufgaben 44.5–44.6](../../.kiro/specs/13-security-review/tasks.md) | Bericht mit geprüftem Quellstand und dokumentierten Nachprüfungen; offene Punkte dürfen nicht als erledigt gelten | Bericht ist Entwurf; Aufgaben offen | Nach den Review-Prüfungen und 44.4; Voraussetzung für 44.7 |
| **Vor Schreibstopp am 16.12. – synthetischer Probelauf** |||||||
| Scannerweg einrichten und synthetischen Teststapel durchführen (28.4, 28.6, 29.10) | urinet | Fabian / Betreiberkommando / Infra-Repo | [Aufgaben 28.4, 28.6 und 29.10](../../.kiro/specs/09-produktivimport/tasks.md); [Probelauf-Anleitung](./probelauf-synthetisch.md); [Abnahmebericht](../abnahme/09-probelauf.md) | Tatsächlicher synthetischer Lauf, heruntergeladenes Stapelprotokoll, Vergleich und Speichermessung gemäss Aufgabe; keine echten Belege | Vorbereitungswerkzeuge #843; lokale Generalprobe #1262; Stage-A-Gate und Einrichtung offen | Scanner und Weg nach aussen vor dem Scan; Lauf vor Schreibstopp und vor 31.7 |
| **Monitoring und Abnahme: geltende Fristen beachten** |||||||
| Nachweise zu Überwachung und Alarmzustellung final prüfen (31.5) | beide | Fabian / Infra-Repo | [Überwachung Stufe B](./ueberwachung-stufe-b.md); [Aufgabe 31.5](../../.kiro/specs/01-archiv-kern/tasks.md) | Vollständige, zugestellte Betriebsalarme und dokumentierte Abdeckung der vorgesehenen Messpunkte | Offen; keine betriebliche Einrichtung oder Zustellung belegt | Übrige Nachweise vor 31.7; Alarm für fehlgeschlagene Aufträge nach Wechsel vor echten Belegen, bis dahin täglich manuell prüfen |
| Security-Abnahme und Eintrag im Go/No-go abschliessen (44.7) | beide | Fabian / Claude-Repo | [Go/No-go](./go-no-go-18-12.md); [Prüfliste Betrieb](../sicherheit/pruefliste-betrieb.md); [Aufgabe 44.7](../../.kiro/specs/13-security-review/tasks.md) | Fabians Entscheid und freigegebener Bericht im geschützten Nachweis | Offen; Staging-Baseline dokumentiert | Prüfliste Betrieb und Berichtfreigabe vor ersten echten Belegen; übrige Voraussetzungen unverändert |
| **16.12. – Restore-Probe und Schreibstopp** |||||||
| Restore-Probe 31.4 und Ergänzungen | beide | Fabian / Infra-Repo | [Restore-Laufstand](./restore-probe-lauf-2026-12.md) | A-Lauf `urinet` vom 15.12. genügt für Wechsel; Export beider Mandanten und Zweitkopie am 17.12. belegt | Erste Stufe-B-Probe am 17.12. gescheitert; keine Teilabnahme. #1486 gemergt, noch nicht deployt; Probe beider Mandanten nach Deploy wiederholen | Vor ersten echten Belegen; Deploy und bestandene Probe beider Mandanten erforderlich; 31.9 separat nach Echtbeleg-Probelauf |
| Schreibstopp Stufe A und letzten Upload bestätigen | beide | Fabian / Infra-Repo | [Wechselprotokoll-Vorlage](../abnahme/wechsel-stufe-b-vorlage.md); [Ablaufplan](./go-ablauf-18-12.md) | Geschützter Nachweis der Schreibwege und des letzten Uploads | Stufe A seit 16.12., 13:22 Uhr gestoppt; Einzelprüfung offen | Vor Bereinigung; kein letzter A-Deploy |
| **17.12. – Wechsel auf Stufe B** |||||||
| Stufen-B-Konfiguration und zugehörige Prüfungen abgleichen (31.2) | beide | Claude-Repo / Infra-Repo / Fabian | [Aufgabe 31.2](../../.kiro/specs/01-archiv-kern/tasks.md); [Compose-Konfiguration](../../deploy/infomaniak/compose.yml); [Speicherbudget-Prüfung](../../.github/scripts/pruefe-speicherbudget.py) | Freigegebene Änderung, Repo-Prüfungen und Abgleich mit dem tatsächlich ausgerollten Stand | Deploy 16.12. erfolgt; 31.2 insgesamt offen | Abhängig von 31.10; verbleibende Nachweise prüfen |
| Schreibstopp Stufe A und Inventar bestätigen; kein letzter A-Deploy | beide | Fabian / Infra-Repo | [Wechseldrehbuch](./wechsel-stufe-b.md) | Stopp und letzter Upload im geschützten Protokoll | Stopp seit 16.12., 13:22 Uhr; Bestätigung und Inventar offen | Vor Frist-/Sperrprüfung und Bereinigung |
| Testbestand vollständig inventarisieren, Freigabe prüfen und gemäss Verfahren bereinigen; Zugänge und bestehende Schlüssel nicht ändern | beide | Fabian / Infra-Repo / Betreiberkommando | [Aufgabe 31.7](../../.kiro/specs/01-archiv-kern/tasks.md); [Wechseldrehbuch](./wechsel-stufe-b.md); [Wechselprotokoll-Vorlage](../abnahme/wechsel-stufe-b-vorlage.md) | Vollständiges Inventar, bestätigte Freigabe und Bereinigungsnachweis ohne Inhalte oder Betriebswerte | Verfahren dokumentiert; Bereinigung nicht erfolgt | Frühestens 17.12. ab 13:22 Uhr; nur nach bestätigtem Schreibstopp, Fristablauf, Sperrennachweis, Inventar und Freigabe durch Fabian |
| Stufe B deployen und Grundkonfiguration prüfen; Eingänge bleiben geschlossen | beide | Fabian / Infra-Repo / Betreiberkommando | [Deploy-Workflow](../../.github/workflows/infomaniak-deploy.yml); [Aufgabe 31.7](../../.kiro/specs/01-archiv-kern/tasks.md); [Wechselprotokoll-Vorlage](../abnahme/wechsel-stufe-b-vorlage.md) | Deploy- und Health-Ergebnis sowie die getrennten Betriebsprüfungen; geschütztes Protokoll | Erster Deploy 16.12., zweiter Deploy 17.12. erfolgreich; lesende Nachprüfungen gemäss [Ablaufplan](./go-ablauf-18-12.md); Anmeldung nach dem zweiten Deploy und Alarm-Mail-Zustellung offen | Eingänge geschlossen halten; keine erneute Mandantenanlage |
| Ersten B-Sicherungslauf für beide prüfen; Zweitkopie vor echten Belegen nachweisen | beide | Fabian / Infra-Repo / Betreiberkommando | [`deploy/backup/README.md`](../../deploy/backup/README.md); [Restore-Laufstand](./restore-probe-lauf-2026-12.md) | Erfolgreicher Lauf und Zweitkopie; Restore-Probe liest aus der Zweitkopie | Sicherung beider Mandanten in der Nacht auf den 17.12. fehlerfrei; Zweitkopie wird täglich abgeholt; Lauf vom 15.12. stammt daraus. Private Restore-Abdeckung offen | Nach Anlage beider Mandanten |
| Seeds für beide frischen Mandanten | urinet / fabian-aschwanden | Claude-Repo / Infra-Repo | Seeds `backend/src/main/resources/seed/<code>/konfiguration.json`; [Go-Checkliste privat](./privater-mandant-go.md) | KI-Startstatus je Mandant separat prüfen | Beide Mandanten am 16.12. angelegt; Laufzeitprüfung offen | Keine erneute Anlage |
| KI-Verhalten und Freigabeweg je Mandant prüfen | beide | Fabian / Betreiberkommando | [Spec 05, Req 8.4 und 8.9](../../.kiro/specs/05-mandanten-konfiguration/requirements.md); [Admin-Kommando](../../.kiro/specs/05-mandanten-konfiguration/design.md#admin-kommando); [offene Punkte](../../.kiro/specs/05-mandanten-konfiguration/design.md#open-points); [Betriebsinventar unten](#frische-anlage-auf-stufe-b) | Je Mandant ist der Startstatus belegt; die gesetzte private KI-Freigabe und zugehörige Ausnahme sind am 17.12. mit #1488 dokumentiert. | Umsetzung der Aufgaben 18.6 und 18.7 bleibt gemäss Taskdatei offen; keine weiteren Angaben zum privaten Mandanten hier | Gemäss den freigegebenen Gates |
| Sicherungsliste und Anlage beider Mandanten | beide | Fabian / Infra-Repo / Betreiberkommando | [Go-Checkliste privat](./privater-mandant-go.md); [`taeglich.sh`](../../deploy/backup/taeglich.sh) | Anlage, Liste und erster täglicher Lauf erfolgt; Schema/Bucket und Readiness separat prüfen | Beide angelegt und erste tägliche Sicherung erfolgreich | Anlage und Liste vor dem ersten Sicherungslauf erfolgt |
| Belegdatum-Regel für den privaten Mandanten prüfen | fabian-aschwanden | Fabian / Infra-Repo / Betreiberkommando | [Go-Checkliste privat](./privater-mandant-go.md); [Geschäftsjahr-Prüfung](./start-echtbelege.md#geschäftsjahr-nach-belegdatum); [Patchübersicht](./workflow-patches-stand.md) | Wirksame Regel; Bereitschaftsprüfung mit `Belegdatum` `OK` | Am 16.12. wirksam; `mandant pruefen` meldete `Belegdatum` `OK` | Bei späteren Änderungen erneut prüfen |
| Verwaltungsclient und SMTP im frischen Realm einrichten | beide | Fabian / Betreiberkommando | [Keycloak-Anleitung](../../deploy/infomaniak/keycloak/README.md#verwaltungsclient-und-smtp-aufgabe-193) | Einrichtung und Mailversand | Am 16.12. eingerichtet | Vor Einladungen erfolgt |
| Beide Inhaber-Konten einrichten, getrennte Anmeldung und Realm-Abgleich prüfen | beide | Fabian / Betreiberkommando | [Go-Checkliste privat](./privater-mandant-go.md); [Realm-Abgleich](./realm-abgleich.md); [Anleitung Verwaltung](../anleitung-verwaltung.md) | Beide Konten melden sich getrennt mit korrekter Zuordnung an | Vor dem zweiten Deploy eingeladen und angemeldet; Anmeldung nach dem zweiten Deploy, Passkeys, Zuordnung und Realm-Abgleich offen | Verbleibende Prüfungen vor Go |
| Gemeinsamen Alarmempfänger für beide Mandanten konfigurieren und Zustellung prüfen | beide | Fabian / Infra-Repo | [Go-Checkliste privat](./privater-mandant-go.md); [Deploy-Umgebung](../../.github/scripts/schreibe-env.sh); [Compose](../../deploy/infomaniak/compose.yml) | Gemeinsame Konfiguration und erfolgreiche Alarmzustellung im geschützten Nachweis | Monatsberichte laut Fabian angekommen; Zustellung einer Auftragsalarm-Mail offen | Nach B-Deploy und Anlage beider Mandanten; vor Go |
| Private Scan-Zuordnung vorbereiten und prüfen | fabian-aschwanden | Fabian / Infra-Repo / Betreiberkommando | [Go-Checkliste privat](./privater-mandant-go.md); [Compose](../../deploy/infomaniak/compose.yml); [SFTP-Anleitung](../../deploy/infomaniak/sftp/README.md) | Zugeordneter Zugang, Schlüssel, Rechte und Zielmandant geprüft | Workflow und Compose unterstützen Mandantenzuordnung und passende Schlüssel; konkrete Konfiguration und Betrieb nicht belegt | Vorbereiten; vor Freigabe privater Scans prüfen |
| **18.12. – Bereitschaft, Rauchtest und Go/No-go** |||||||
| Öffentliche Go-Probe für den ausgerollten Stand ausführen | beide | Betreiberkommando / Fabian | [Go-Probe-Anleitung](./go-probe.md); [`go-probe.sh`](../../tools/go-probe.sh); [lokaler Test](../../tools/tests/go-probe-test.sh) | Alle öffentlichen Leseprüfungen bestanden; dies ersetzt weder interne Readiness noch die Gates | Werkzeug und lokaler Test im Repo vorhanden; Betriebslauf offen | Nach jedem Deploy; vor Go |
| Mandantenbereitschaft für beide Mandanten prüfen; `NICHT_PRUEFBAR` gesondert nachweisen | beide | Fabian / Betreiberkommando | [Mandantenprüfung](./mandant-pruefen.md); [Kommando-Implementierung](../../backend/src/main/java/ch/urinet/archiv/mandant/adapter/in/kommando/MandantPruefenKommando.java); [Aufgabe 31.8](../../.kiro/specs/01-archiv-kern/tasks.md) | Bericht pro Mandant; unabhängige Nachweise für nicht prüfbare Punkte; die getrennte Kommando-Umgebung muss die Belegdatum-Regel enthalten | Beide am 16.12. mit Exit 0 und leerem Startbestand vor dem ersten Manifest geprüft; Ergänzungen offen | Nicht prüfbare Punkte und geltende Voraussetzungen vor Go belegen |
| Öffentlichen Rauchtest nach Deploy ausführen | beide | Betreiberkommando / Fabian | [`rauchtest_go.py`](../../tools/rauchtest_go.py); [Anleitung](./rauchtest-go.md); [lokale Tests](../../tools/test_rauchtest_go.py) | Alle festgelegten öffentlichen Leseprüfungen bestanden; kein erfolgreicher App-Start oder Security-Gate dadurch ersetzt | Werkzeug und Tests vorhanden; Laufnachweis offen | Nach Deploy und vor Go; nur lesende Prüfung |
| Interne Readiness, Mailzustellung, tatsächliche Sicherungsliste und Betriebsnachweise zusammenführen | beide | Fabian / Infra-Repo / Betreiberkommando | [Mandantenprüfung](./mandant-pruefen.md); [Überwachung Stufe B](./ueberwachung-stufe-b.md); [Wechselprotokoll-Vorlage](../abnahme/wechsel-stufe-b-vorlage.md) | Geprüfte Nachweise für nicht prüfbare Kommando-Punkte, tatsächlichen Mailweg und interne Dienste | Erste Sicherung und Monatsbericht-Mails belegt; übrige Betriebsnachweise offen | Nach B-Deploy und beiden Mandantenanlagen; vor Entscheidung |
| Mit privatem Konto anmelden und ausschliesslich synthetische Prüfung durchführen | fabian-aschwanden | Fabian / Betreiberkommando | [Go-Checkliste privat](./privater-mandant-go.md); [Wechselprotokoll-Vorlage](../abnahme/wechsel-stufe-b-vorlage.md) | Getrennte Anmeldung und Sichtbarkeit der vorgesehenen Oberfläche; keine echten Eingänge | Anmeldung erfolgt; Sichtbarkeit und synthetische Prüfung bleiben offen | Verbleibende Prüfungen vor Go |
| Go/No-go für Stufe B ohne echte Belege dokumentieren; reale Eingänge geschlossen lassen | beide | Fabian | [Go/No-go](./go-no-go-18-12.md); [Aufgabe 31.8](../../.kiro/specs/01-archiv-kern/tasks.md); [Wechselprotokoll-Vorlage](../abnahme/wechsel-stufe-b-vorlage.md) | Fabians ausdrücklicher Entscheid auf Basis aller Pflichtnachweise | Offen bis zum Go-Termin; Planung ist keine Freigabe | Nach Wechsel und erfolgreicher Prüfung; kein Go bei fehlendem Pflichtnachweis |
| **Nach dem Go – private Mandantenabdeckung und spätere Echtbeleg-Gates** |||||||
| Mandantenisolation in beide Richtungen prüfen | beide | Fabian / Betreiberkommando | [Go-Checkliste privat](./privater-mandant-go.md); [Mandantenbereitschaft](./mandant-pruefen.md) | Gegenseitiger Zugriffsausschluss im geschützten Nachweis | Test-/Prüfwerkzeuge im Repo; betriebliche Abnahme offen | Nach Go; vor Freigabe echter Belege |
| Vollexport und Restore-Abdeckung beider Mandanten | beide | Fabian / Infra-Repo / Betreiberkommando | [Go-Checkliste privat](./privater-mandant-go.md); [Restore-Nachweise](../abnahme/restore-probe-nachweise.md); [`restore-uebung-lokal.sh`](../../deploy/backup/restore-uebung-lokal.sh) | Vollexport und Zweitkopie am 17.12. belegt; beide Probe-Buckets bestehen mit Versionierung und Object Lock | Erste B-Probe gescheitert; #1486 gemergt, noch nicht deployt. Deploy und bestandene Probe beider Mandanten ausstehend; kein Teilerfolg | Vor den ersten echten Belegen; Deploy und bestandene Probe beider Mandanten erforderlich |
| Synthetischen Jahreswechseltest mit Eingang im Folgejahr ausführen | fabian-aschwanden | Fabian / Betreiberkommando | [Go-Checkliste privat](./privater-mandant-go.md); [Aufgabe 29.11](../../.kiro/specs/09-produktivimport/tasks.md) | Synthetischer Nachweis, dass Zuordnung dem Belegdatum folgt und begründete Korrektur möglich ist | Implementierung und automatisierte Tests in #1335; tatsächlicher Folgejahr-Eingang erst 2027 möglich | Nach Go; vor späterer Freigabe echter Belege, Zeitpunkt und Gatewirkung offen |
| Startwerte der Vollständigkeitsregeln vor produktiver Anwendung festlegen (29.8a) | urinet | Fabian / Claude-Repo | [Aufgabe 29.8a](../../.kiro/specs/09-produktivimport/tasks.md) | Freigegebene Konfigurationsversion mit bestätigten Startwerten | Offen; fachlicher Entscheid und Konfigurationsversion fehlen | Nach 29.8; vor Berichten und Importen, die diese Regeln voraussetzen |
| Gate für echte Belege separat entscheiden und begrenzten Probelauf durchführen (30.1) | urinet | Fabian / Betreiberkommando | [Aufgabe 30.1](../../.kiro/specs/09-produktivimport/tasks.md); [Go/No-go](./go-no-go-18-12.md) | Gesondertes Go und dokumentierter Probelauf; keine echte Eingabe am 18.12. aus dem Stufe-B-Go ableiten | Offen; echter Beleg-Gate nicht Teil des geplanten Go ohne echte Belege | Nach Behebung der dafür geltenden Voraussetzungen und 31.8; 31.6 ist kein Go-Gate |
| Normale Eingänge und Jahresregel vor der Umstellung prüfen (30.2, 30.2a) | urinet | Fabian / Infra-Repo / Betreiberkommando | [Aufgaben 30.2 und 30.2a](../../.kiro/specs/09-produktivimport/tasks.md); [Aufgabe 29.11](../../.kiro/specs/09-produktivimport/tasks.md) | Geprüfte Eingangskonfiguration, Prüfsummen-/Dublettenverhalten und Jahreszuordnung vor Aktivierung | Offen; keine Aktivierung durch Go ohne echte Belege | Nach gesondertem Echtbeleg-Go und 30.1 |
| Restore-Probe auf Stufe B vor dem Bestandsimport (31.9) | urinet | Fabian / Infra-Repo / Betreiberkommando | [Aufgabe 31.9](../../.kiro/specs/01-archiv-kern/tasks.md); [Aufgabe 30.3](../../.kiro/specs/09-produktivimport/tasks.md) | Grüne Probe auf dem festgelegten Sicherungsstand, mit IDs und Zählern | Offen; 31.4 ersetzt 31.9 nicht | Nach 31.8 und 30.1; vor 30.3 |
| Digitalen Bestand übernehmen (30.3) | urinet | Fabian / Betreiberkommando | [Aufgabe 30.3](../../.kiro/specs/09-produktivimport/tasks.md); [Sicherungsanleitung](../../deploy/backup/README.md) | Trockenlauf, Import- und Quelllaufnachweise sowie Eingangskorb-/Dublettenbearbeitung | Offen | Nach 30.2 und erfolgreicher 31.9-Probe |
| Papierbestand erfassen (30.4) | urinet | Fabian / Betreiberkommando | [Aufgabe 30.4](../../.kiro/specs/09-produktivimport/tasks.md); [Probelauf-Anleitung](./probelauf-synthetisch.md) | Stapel- und Eingangsprotokolle sowie geklärte angehaltene Stapel | Offen | Nach digitalem Bestand 30.3 |
| Abschluss des Bestandsimports (30.5) | urinet | Fabian / Betreiberkommando | [Aufgabe 30.5](../../.kiro/specs/09-produktivimport/tasks.md) | Vollständigkeitsbericht, geklärter Eingangskorb, Prüflauf und Jahresexport | Offen; ein vorgesehener Abnahmebericht fehlt im Repo | Nach 30.4 |
| Externen Penetrationstest durchführen | beide | Fabian / Infra-Repo | [Aufgabe 45.4](../../.kiro/specs/13-security-review/tasks.md); [Go/No-go](./go-no-go-18-12.md) | Prüfung durch menschlichen externen Tester auf getrennter Testinstanz; Ergebnis im dafür vorgesehenen geschützten Prozess | Offen; kein Teil des Go am 18.12. | Nach Behebung der hohen Befunde und 44.7; vor späterer Freigabe echter Belege gemäss Entscheid |
| **Hypercare täglich vom 18.–24.12.** |||||||
| Sicherung und Zweitkopie auf erfolgreiche vollständige Läufe prüfen | beide | Fabian / Infra-Repo / Betreiberkommando | [`deploy/backup/README.md`](../../deploy/backup/README.md#ablauf); [Hypercare](./hypercare-erste-woche.md) | Aggregierte Anzahl erwarteter, erfolgreicher und fehlender Läufe im geschützten Tagesprotokoll | Sicherungswerkzeuge vorhanden; tägliche Betriebsprüfung offen | Täglich nach Go; fehlender Lauf ist ungeprüft, nicht erfolgreich |
| Jüngsten Restore-Nachweis und Zählvergleich prüfen | beide | Fabian / Infra-Repo | [Restore-Diagnose](./restore-probe-diagnose.md#ablauf-der-probe); [Zählvergleich](../../deploy/backup/README.md#vorschlag-für-den-betrieblichen-zählvergleich); [Hypercare](./hypercare-erste-woche.md) | Alter der letzten Probe, verglichene/abweichende Zähler und fehlende Nachweise, aggregiert | Code und Anleitung im Repo; Monitoring und betrieblicher Nachweis offen | Täglich; keine Probe ausserhalb des freigegebenen Verfahrens starten |
| Monitoring, Alarmstatus und tatsächliche Zustellung prüfen | beide | Fabian / Infra-Repo | [Überwachung Stufe B](./ueberwachung-stufe-b.md#messpunkte-und-alarme); [Hypercare](./hypercare-erste-woche.md) | Aggregierte aktive/neue/ungeklärte Alarme, Messlücken und zugestellte Testmeldung | Repo-Anleitung vorhanden; Alarmweg und Zustellung offen | Täglich; Meldung allein beweist keine Zustellung |
| Health, Ressourcenbudget und Verbrauch prüfen | beide | Fabian / Infra-Repo / Betreiberkommando | [`ueberwachung_pruefen.py`](../../tools/ueberwachung_pruefen.py); [Überwachung Stufe B](./ueberwachung-stufe-b.md); [Hypercare](./hypercare-erste-woche.md) | Skriptstatus, Dienste, Messlücken und aggregierte Abweichungen; zusätzlich tatsächliche Nutzung im unabhängigen Monitoring | Skript PR #1207; Betriebsmessung und kontinuierliches Monitoring offen | Täglich; Kommando ist Snapshot, kein kontinuierlicher Nachweis |
| Fehleraufträge je aktivem Mandanten und fehlende Messreihen prüfen | beide | Fabian / Infra-Repo | [Alarme](../alarme.md#kennzahlen-unter-qmetrics); [Hypercare](./hypercare-erste-woche.md) | Aggregierte Fehler-/Fehlmessungszahlen; betriebliche Schwelle und Eskalation dokumentiert | Kennzahlen vorhanden; Alarmregel und betriebliche Schwellen offen | Täglich; keine Reihe ist nicht gleich null |
| VPS-Ereignisse und Health anderer Anwendungen im unabhängigen Monitoring prüfen | beide | Fabian / Infra-Repo | [Überwachung Stufe B](./ueberwachung-stufe-b.md#messpunkte-und-alarme); [Hypercare](./hypercare-erste-woche.md) | Aggregierte Ereignis- und Health-Abweichungen ohne fremde Anwendungsnamen | Nur unabhängiges Infra-Monitoring kann Historie/andere Anwendungen belegen; Einrichtung offen | Täglich; bei Abweichung keine weiteren Deploys bis Fabians Entscheid |
| Rauchtest und Zertifikatsprüfung ausführen | beide | Betreiberkommando / Fabian | [`rauchtest_go.py`](../../tools/rauchtest_go.py); [Rauchtest-Anleitung](./rauchtest-go.md); [Hypercare](./hypercare-erste-woche.md) | Aggregierte fehlgeschlagene Prüfungen und dokumentierter Zertifikatsstatus; keine Antwortinhalte | Werkzeug und Tests vorhanden; tägliche Läufe offen | Täglich mit Checkout des ausgerollten Stands |
| KI-Verbrauch und verfügbare Fehlerkennzahlen prüfen | beide | Fabian / Infra-Repo | [Alarme](../alarme.md#kennzahlen-unter-qmetrics); [Hypercare](./hypercare-erste-woche.md) | Verfügbare aggregierte Zähler sowie explizite Markierung fehlender Datenquellen | Monatsbericht/Anwendungskennzahlen vorhanden; tägliche Kosten- und vollständige KI-Fehlerquelle offen | Täglich; keine zusätzlichen KI-Aufrufe zur Erzeugung von Messwerten |
| Rückmeldungen über den freigegebenen Kanal aufnehmen und zuordnen | beide | Fabian / Infra-Repo | [Offene Bedienwege](./offene-bedienwege.md); [Hypercare](./hypercare-erste-woche.md) | Aggregierte neue, erledigte und offene Rückmeldungen im geschützten Tagesprotokoll | Anleitung vorhanden; Betriebskanal und tägliche Bearbeitung extern | Täglich; keine Inhalte oder Personendaten ins Protokoll |
| **Einmalig in der ersten Woche** |||||||
| Leistungsmessung 31.6 terminieren und durchführen; sie ist kein Wechsel- oder Go-Gate | beide | Fabian / Infra-Repo / Betreiberkommando | [Aufgabe 31.6](../../.kiro/specs/01-archiv-kern/tasks.md); [Messanleitung](./leistungsmessung-stufe-b.md); [Hypercare](./hypercare-erste-woche.md) | Geschützter Messbericht und Abbruch-/Ergebnisstatus nach freigegebenem Verfahren | Repo-Vorbereitung #876; Messziel und vollständiger Betriebsnachweis offen | Nach Go; Archivbetrieb ruht gemäss Anleitung; Termin noch festzulegen |
| Tagesprotokoll und offene Punkte zum Wochenabschluss abstimmen | beide | Fabian / Infra-Repo | [Hypercare](./hypercare-erste-woche.md); [Go/No-go](./go-no-go-18-12.md) | Vollständige Tageszeilen, zugeordnete Abweichungen/ungeprüfte Punkte und unveränderte Sperre echter Eingänge | Vorlage im Repo; Abschluss offen | Nach täglichen Prüfungen der ersten Woche |

## Frische Anlage auf Stufe B

**Keycloak nach frischem Import:** Die [Realm-Datei](../../deploy/keycloak/realm-export.json) enthält
Passkey-Richtlinie und -Flows, Kontoverwaltungsrechte und Einschränkungen sowie den deaktivierten
Google-Provider. Die Vorlagen für Passkey und Kontoeinschränkung dienen älteren Realms und sind bei
unverändert frischem Import nicht nötig; Google bleibt deaktiviert und seine Nachrüstvorlage ist für
den Start nicht nötig. Einstellungen und Importstand trotzdem prüfen. Der Export enthält keinen
betriebsbereiten Mailversand und kein eingerichtetes Verwaltungsclient-Geheimnis: dafür war vor Einladungen
die [Verwaltungsvorlage](../../deploy/infomaniak/keycloak/README.md#verwaltungsclient-und-smtp-aufgabe-193)
auszuführen; die Einrichtung ist am 16.12. erfolgt. Fundstellen: [Passkey und Google](../../deploy/infomaniak/keycloak/README.md#passkey-realm-nachrüsten-aufgabe-243),
[Kontoverwaltung](../../deploy/infomaniak/keycloak/README.md#kontoverwaltung-einschränken-aufgabe-262) und
[Google-IdP](../../deploy/infomaniak/keycloak/README.md#google-idp). Der Export setzt
`duplicateEmailsAllowed: false`; beide Inhaber-Konten benötigen unterschiedliche E-Mail-Adressen.

Stufe B beginnt mit leeren Archiv- und Keycloak-Datenbanken. Stufe-A-Testbestand ist keine Quelle für produktive
Benutzer, API-Clients oder Schlüssel. Die Mandantenkonfiguration wird aus dem zum Deploy gehörenden Seed angelegt;
Laufzeitwerte ausserhalb dieses Seeds müssen separat geprüft und gesetzt werden. Die [Wechselanleitung](./wechsel-stufe-b.md),
die [private Go-Checkliste](./privater-mandant-go.md) und der [Ablaufplan](./go-ablauf-18-12.md) verweisen auf diese
Prüfpunkte, damit nicht stillschweigend vom Testbestand ausgegangen wird.

| Prüfpunkt | Startwert / Handlung nach frischer Anlage | Fundstelle |
| --- | --- | --- |
| KI-Freigabe | `urinet` startet nach Gate 0 mit Freigabe; `fabian-aschwanden` und neu angelegte Mandanten starten ohne. Obwohl auch der `urinet`-Seed `kiFreigegeben: false` enthält, initialisiert Changeset 048 die Live-Tabelle nur für `m_urinet` mit `true`; das Einspielen des Seeds erhält diesen Live-Wert. `ki_freigegeben` wird nicht über eine Seeddatei oder Oberfläche geändert. Nur das Betreiberkommando `archiv mandant konfiguration ki-freigeben <code> --wer <name> --abnahme <verweis>` setzt später eine Freigabe. | Spec 05, Req 8.4; `backend/src/main/resources/db/mandant/changesets/048-ki-texte.xml`; `backend/src/main/java/ch/urinet/archiv/konfiguration/application/KonfigurationsdateiVerwaltung.java`; [Schritt «Seeds» und Stichprobe](./privater-mandant-go.md#ki-freigabe-und-stichprobe) |
| Kennungen | Der private Seed beginnt mit leerer UID und IBAN-Liste; nur Werte aus einer freigegebenen Quelle ergänzen, falls benötigt. Bei `urinet` den Seed als Quelle verwenden und keine Werte aus dem verworfenen Testbestand übernehmen oder in diesem Repo wiederholen. | `backend/src/main/resources/seed/fabian-aschwanden/konfiguration.json`; `backend/src/main/resources/seed/urinet/konfiguration.json`; Spec 05, Req 1.6 und 6.1 |
| Regeln | Der private Seed enthält keine Regeln. `urinet` erhält seine Seed-Regeln; Vollständigkeits-Startwerte aus Spec 09 sind ein eigener offener Schritt und nicht aus Testdaten abzuleiten. Regeln nur nach der freigegebenen Konfiguration ergänzen. | `backend/src/main/resources/seed/<code>/konfiguration.json`; Spec 05, Req 5.1–5.7; Spec 09, Aufgabe 29.8a |
| Geschäftsjahr | Der private Seed setzt das Jahresende; die Regel «Geschäftsjahr folgt Belegdatum» ist für den privaten Mandanten wirksam. `mandant pruefen` meldete am 16.12. `Belegdatum` `OK`. | [Private Go-Checkliste, Schritte 1 und 3](./privater-mandant-go.md#reihenfolge); `docs/betrieb/start-echtbelege.md` |
| Benachrichtigungen | Der Empfänger ist eine Laufzeitvariable, nicht Bestandteil der Mandantendatenbank. Die gemeinsame Variable gilt gemäss Entscheid vom 15.12.2026 für beide Mandanten; nach frischem Deploy Zustellung separat nachweisen, ohne Empfängerwerte hier einzutragen. | [Private Go-Checkliste, Schritt 6](./privater-mandant-go.md#reihenfolge); [Ablaufplan, Alarmmeldungen](./go-ablauf-18-12.md) |
| Benutzer und Rollen | Die frische Realm-Datenbank übernimmt keine Testbenutzer. Nur die freigegebenen produktiven Identitäten mit passender Mandantenzuordnung und Rolle neu einrichten; Seed-Konfigurationen enthalten keine Benutzer. | [Wechselanleitung, Schritt 10](./wechsel-stufe-b.md#wechsel-im-wartungsfenster); `backend/src/main/resources/seed/<code>/konfiguration.json` |
| API-Tokens | Test-API-Clients werden verworfen. Nach der Anlage nur die für tatsächlich freigegebene Integrationen benötigten Clients und Scopes neu bereitstellen; Geheimnisse nicht in dieser Anleitung festhalten. | [Wechselanleitung, Inventar und Schritt 10](./wechsel-stufe-b.md#lesende-bestandsprüfung); `backend/src/main/resources/db/public/` |
| Webseiten-Schlüssel | Die Website-Schnittstelle gehört zum Mandanten `vhf-gsk`; für `urinet` und den privaten Mandanten ist derzeit kein Webseiten-Schlüssel vorgesehen. Keine Testschlüssel übernehmen oder ohne freigegebene Integration neu erzeugen. | [Produkt-Steering, Mandanten](../../.kiro/steering/product.md#mandanten); Spec 03, Requirement 12 |
| Private Scan-Zuordnung | Für die vorbereiteten privaten Scans die Zuordnung und den passenden Zugang gemäss privater Checkliste frisch ergänzen; bestehende Einträge erhalten. Das ist vom Webseiten-Schlüssel getrennt. | [Private Go-Checkliste, Schritt 5](./privater-mandant-go.md#reihenfolge); [Ablaufplan, private Scans](./go-ablauf-18-12.md) |

### Verhalten ohne KI-Freigabe

Bei normalen Erfassungen eines nicht freigegebenen Mandanten führt der Verarbeitungsauftrag weiterhin OCR, PDF/A-Erzeugung und
Textextraktion aus. Der Worker reiht jedoch keinen `KI_VORSCHLAG` ein; das Dokument landet ohne Modellvorschlag im
Eingangskorb. Eine regelbasierte Dateinamen-Vorauswahl kann davon unabhängig bestehen; Generator-Dokumente folgen ihrem
eigenen, ebenfalls KI-freien Verarbeitungsweg. Chat ist nicht an
`ki_freigegeben` gekoppelt; seine eigenen Einstellungen, Berechtigungen und verfügbaren Daten gelten weiterhin.
Embeddings werden nach erfolgreicher Archivierung separat eingereiht und ebenfalls nicht durch diese Freigabe
gesteuert.

Eine spätere Freigabe reiht für bereits verarbeitete Dokumente keine Vorschläge nachträglich ein. Das Kommando ändert
den Freigabestatus und erzeugt eine Konfigurationsversion; es gibt dabei keine automatische Rückverarbeitung.
Ob und über welchen freigegebenen Weg solche Dokumente erneut verarbeitet werden können, ist nicht festgelegt.

**Codebelege:** [MetadatenExtraktion](../../backend/src/main/java/ch/urinet/archiv/ki/application/MetadatenExtraktion.java)
gibt ohne Freigabe höchstens eine Dateinamen-Vorauswahl zurück;
[VerarbeitungSpeichern](../../backend/src/main/java/ch/urinet/archiv/verarbeitung/application/VerarbeitungSpeichern.java)
reiht dann keinen `KI_VORSCHLAG` ein und setzt den Eingangskorb-Status.
[VerarbeitenHandler](../../backend/src/main/java/ch/urinet/archiv/verarbeitung/application/VerarbeitenHandler.java)
ruft die OCR-Verarbeitung unabhängig davon auf.
[ArchivierungSpeichern](../../backend/src/main/java/ch/urinet/archiv/verarbeitung/application/ArchivierungSpeichern.java)
reiht Embeddings nach erfolgreicher Archivierung ein.
[WerkzeugAuswahl](../../backend/src/main/java/ch/urinet/archiv/ki/application/chat/WerkzeugAuswahl.java)
steuert Chat-Werkzeuge über deren eigene Voraussetzungen, nicht über `ki_freigegeben`.
[KonfigurationsdateiVerwaltung](../../backend/src/main/java/ch/urinet/archiv/konfiguration/application/KonfigurationsdateiVerwaltung.java)
setzt bei der Freigabe nur den Konfigurationsstatus und protokolliert die Version; sie reiht keine Vorschläge für
vorherige Dokumente ein.

### Abnahme ohne eigenen Golden-Datensatz

Spec 05, Req 8.9 verlangt bei fehlendem mandanteneigenem Golden-Datensatz vor der Freigabe eine Stichprobe mit 20 bis
30 echten, repräsentativen Dokumenten. Für jedes vorgeschlagene Feld sind mindestens 20 Bewertungen erforderlich,
der Korrekturanteil darf je Feld höchstens 10 Prozent betragen. Im Repository ist für `fabian-aschwanden` kein eigener
Golden-Datensatz belegt; die externen Gate-Daten werden nicht eingesehen. Sofern Fabian keinen ausserhalb des Repos
geführten Datensatz bestätigt, fällt der private Mandant unter Req 8.9.

**Offen für Fabian:**

- Bestätigen, ob ein eigener Golden-Datensatz für den privaten Mandanten ausserhalb des Repos existiert. Ohne einen
  solchen Datensatz gilt die Stichprobenabnahme nach Req 8.9.
- Fabian bewertet die Stichprobe für den privaten Mandanten später selbst (Entscheid 16.12.2026); der Nachweis bleibt offen.

- Der Probelauf zur Erzeugung von Vorschlägen vor Freigabe ist entschieden, seine Umsetzung in
  18.6 und 18.7 bleibt bis nach dem Go offen; die Stichprobe und ihre Abnahme folgen danach.
- Klären, ob bereits verarbeitete Dokumente nach einer späteren Freigabe erneut vorgeschlagen werden sollen und,
  falls ja, welcher unterstützte Verarbeitungsweg dafür gilt. Die Freigabe löst keine automatische Nachbearbeitung aus.

## Lücken

- **Abnahmebericht 30.5:** Der in Aufgabe 30.5 vorgesehene Abnahmebericht fehlt im getrackten Repo. **Vorschlag:** Abnahmevorlage vor Abschlussaufgabe anlegen oder den von Fabian freigegebenen Ergebnisort benennen.
- **Restore-Probe 31.4:** Der A-Lauf für `urinet` genügt für den Wechsel (Entscheid 16.12.); Zweitkopie und private Restore-Abdeckung sind auf B vor echten Belegen nachzuweisen.
- **Private Benachrichtigungen und Scans:** Monatsbericht zugestellt; Alarmzustellung und Scan-Zuordnung bleiben nachzuweisen. Private Scans vorbereiten; bis zur geprüften Zuordnung und gesonderten Freigabe echter Eingänge geschlossen halten.
- **Privates Inhaber-Konto:** Einladung und Anmeldung sind erfolgt; Passkey und weitere Kontoprüfungen bleiben offen.
- **Rückweg beim Wechsel:** Bei fehlgeschlagenem B-Deploy Eingänge geschlossen halten, Korrektur per PR und neuen Deploy durchführen; kein Rückbau auf A (Entscheid 16.12.).
- **Mandantenprüfung mit `NICHT_PRUEFBAR`:** Das Kommando kann Sicherungsliste, Keycloak oder Mailzustellung nicht vollständig verifizieren; Exit 0 ersetzt deren gesonderte Prüfung nicht. **Vorschlag:** für beide Mandanten je nicht prüfbaren Punkt die externe Quelle, zuständige Rolle und den geschützten Nachweis vorab festhalten.
- **Restore-Probe:** Vollexport beider Mandanten und Probe-Buckets sind am 17.12. belegt. Die erste Stufe-B-Probe scheiterte; nach Deploy der Korrektur #1486 die Probe beider Mandanten wiederholen und vor echten Belegen erfolgreich abschliessen. 31.9 bleibt separat nach dem Echtbeleg-Probelauf erforderlich.
- **Geschäftsjahr-Jahreswechsel:** Der tatsächliche Test mit Eingang im Folgejahr ist am 18.12. nicht ausführbar. **Vorschlag:** Zeitpunkt und Gatewirkung für spätere echte Belege festlegen; bis zu einem gültigen Nachweis nicht als bestanden markieren.
- **Getrennte Go-Entscheide:** Quellen unterscheiden den Stufe-B-Start ohne echte Belege vom Go vor dem ersten echten Beleg, nennen 31.8 aber auch im zweiten Sinn. **Vorschlag:** Wechselprotokoll und Matrix müssen zwei getrennte Entscheide festhalten; kein Stufe-B-Go öffnet normale Eingänge.
- **31.6-Messprojekt:** Die Vorbereitung ist vorhanden, aber Messziel und Termin bleiben offen. **Vorschlag:** Fabian/Infra legen nach dem Go den Termin und den freigegebenen Betriebsweg fest; dies ist kein 18.12.-Gate.
- **Hypercare-Schwellen und Meldeweg:** Die Quellen lassen einzelne Schwellen, Eskalationsfristen und den unabhängigen Alarmweg offen. **Vorschlag:** Fabian legt diese im geschützten Betriebsverfahren fest; diese öffentliche Matrix enthält bewusst keine Betriebswerte.

**Offen für Fabian:** die oben genannten Produktiv- und Freigabeentscheide sowie
die Zuständigkeiten und Nachweiswege klären. Die Matrix behauptet keine
Betriebsausführung und gibt keine echten Belege frei.
