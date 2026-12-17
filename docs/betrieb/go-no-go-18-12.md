# Go/No-go am 18.12.2026

Stand: 17.12.2026. Diese Seite ordnet den erfolgten Deploy und das Go am
18.12. Sie ist weder Betriebsanweisung noch Betriebsnachweis. Keine Häkchen, Betriebswerte, Zugangsdaten,
Beleginhalte oder personenbezogenen Angaben hier eintragen. Massgeblich bleiben die freigegebenen Verfahren,
die Aufgaben in den Specs und das geschützte Wechselprotokoll. Ein PR, Merge, Test oder diese Seite belegt
keinen erfolgreichen Betrieb.

**Ist-Stand 16.12.2026:** Stufe A ist seit 13:22 Uhr gestoppt; Stufe B wurde um 14:07 Uhr mit
Deploy-Lauf `49801679314` und Commit `387024b87` vor der Bereinigung ausgerollt. Beide Mandanten
sind angelegt und in der Sicherungsliste enthalten. Verwaltungsclient und Mailversand sind eingerichtet;
beide Inhaber sind eingeladen und angemeldet. `mandant pruefen` endete für beide mit Exit 0 bei leerem
Startbestand vor dem ersten Manifest. Stufe-A-Buckets und Volumes bestehen noch;
Bereinigung frühestens am 17.12. ab 13:22 Uhr und nur nach Frist-, Sperr-, Inventar- und
Freigabeprüfung durch Fabian; die Bereinigung ist nicht erfolgt. Auftragsalarm #1449 ist auf `main`,
aber nicht deployt; die Bedingungen von 44.7 bleiben offen.
Exit 0 ersetzt keine gesonderten Nachweise für nicht prüfbare Punkte.

**Nach der ersten Nacht, 17.12.2026:** Die erste tägliche Sicherung mit beiden Mandanten war erfolgreich.
Das erste Tagesmanifest vom 16.12. wurde je Mandant erzeugt, signiert und mit zwei Zeitstempeln und
Sperrfrist versehen; die Prüfläufe ergaben keine Abweichung. Laut Fabian sind die Monatsbericht-Mails
beider Mandanten angekommen; Versandweg und Empfänger dieser Mails sind damit belegt. Auftragsalarm
#1449 war zu diesem Stand noch nicht deployt; der Alarm bei fehlender Sicherung, Restore auf Stufe B
und Passkeys blieben unbelegt. Die Mailzustellung ersetzt keinen Alarmnachweis.

**Zweiter Deploy am 17.12.2026:** Commit `de6c2f5a0` wurde mit Lauf `50005349350` erfolgreich auf Stufe B
deployt. Die Migration mit Changeset 230 verursachte einen Unterbruch von rund vier Minuten. Bei der
lesenden Nachprüfung waren die Dienste gesund, die App-Rechte auf beiden Alarmtabellen wie vorgesehen,
`Cache-Control: no-cache` auf den Seiten der Web-App und keine Fehler im Log festgestellt. Die Anmeldung
beider Inhaber nach diesem Deploy sowie die Zustellung einer Auftragsalarm-Mail sind noch offen.

Am 17.12. um 09:27 war der Vollexport beider Mandanten auf Stufe B erfolgreich; beide Ketten
beginnen damit neu. Die Zweitkopie wurde danach abgeholt (Workflow-Lauf `50012911962`); beide
Probe-Buckets bestehen mit eingeschalteter Versionierung und Object Lock. Die erste Restore-Probe
auf Stufe B (Workflow-Lauf `50013154544`) scheiterte. Bestanden waren Abruf der Zweitkopie,
Entschlüsselung, Datenbank, Realm, API-Start und Anmeldung. «Geschützter Aufruf» scheiterte, weil
der zuerst gewählte Mandant noch kein archiviertes Dokument hatte. Bucket-Wiederherstellung,
Sperrprüfung, Prüflauf und Zählvergleich wurden nicht erreicht. Die Probe ist zu wiederholen und
gilt nicht als bestanden oder teilweise bestanden. Die Korrektur #1486 ist gemergt, aber noch
nicht deployt. Deploy und bestandene Restore-Probe beider Mandanten bleiben Voraussetzung für
echte Belege.

Die private KI-Freigabe wurde am 17.12. gesetzt; die zugehörige Ausnahme in Spec 05 ist mit #1488
gemergt.

**Entscheid Fabian vom 12.12.2026:** Geplant ist ein Go für Stufe B am 18.12. **ohne echte Belege**. Echte
Eingänge bleiben geschlossen; auch Kopien echter Belege sind ausgeschlossen. Der aktive Penetrationstest und
echte Belege folgen erst nach Behebung der hohen Befunde; der Test braucht eine getrennte Testinstanz und einen
menschlichen Prüfer. Prüfliste Betrieb und Freigabe des Abschlussberichts folgen vor den ersten echten Belegen;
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

## Stand der Voraussetzungen

Die folgenden Repo-Links dokumentieren Status oder Verfahren, nicht die Durchführung auf einem Betriebssystem.
Ein Betriebsnachweis gilt erst, wenn Fabian den freigegebenen Lauf geprüft und geschützt dokumentiert hat.

| Gate | Zuständig | Termin | Nachweis / aktueller Stand | Status | Anleitung |
| --- | --- | --- | --- | --- | --- |
| 31.2 – Stufenwerte und Prüfungen für Stufe B | Fabian / Infra | nach Deploy | [Wechseldrehbuch](./wechsel-stufe-b.md); zweiter Deploy 17.12. erfolgt, übrige Prüfungen separat nachzuweisen | offen | [Wechseldrehbuch](./wechsel-stufe-b.md) |
| 31.4 – Sicherung und Restore-Probe | Fabian / Infra / QA | offene Ergänzungen vor echten Belegen | [Laufnachweis](./restore-probe-lauf-2026-12.md): A-Lauf für `urinet` genügt für den Wechsel; erster B-Lauf am 17.12. gescheitert. Export und Zweitkopie sind erfolgt; Probe beider Mandanten muss nach Deploy der Korrektur wiederholt werden. | offen; kein Teilerfolg der Probe | [Restore-Nachweisentwurf](../abnahme/restore-probe-nachweise.md) |
| 31.5 – Überwachung und Alarmierung | Fabian / Infra | Alarme für fehlgeschlagene Aufträge nach Wechsel, vor echten Belegen | [Überwachung](./ueberwachung-stufe-b.md); Auftragsalarm mit Deploy vom 17.12. ausgerollt; Mailzustellung und übrige Nachweise offen | offen | [Überwachung Stufe B](./ueberwachung-stufe-b.md) |
| 29.10 – synthetischer Probelauf | Fabian / QA | vor Schreibstopp am 16.12.2026 | [Abnahmebericht](../abnahme/09-probelauf.md): lokale Generalprobe; Gate nicht bewertet | lokal geprobt | [Anleitung Probelauf](./probelauf-synthetisch.md) |
| 31.7 – Wechsel und Bereinigung | Fabian / Infra | Bereinigung frühestens 17.12.2026 | Deploy 16.12. erfolgt; A-Buckets und Volumes bestehen, [Wechselprotokoll](../abnahme/wechsel-stufe-b-vorlage.md) und Bereinigungsnachweis offen | teilweise erfolgt | [Wechseldrehbuch](./wechsel-stufe-b.md) |
| 44.7 – Security-Abnahme | Review / Zweitlesung / Fabian | vor echten Belegen | Fabian erteilte am 15.12.2026 das Go für die Security-Abnahme; Staging-Baseline dokumentiert (#1468); Prüfliste Betrieb, Nachprüfung SR-B12-03, Alarmnachweis SR-B13-04, Betriebsnachweis SR-B14-01 und Freigabe des Abschlussberichts bleiben offen; Wechsel nicht blockiert (Entscheid 16.12.) | offen | [Abschlussbericht](../sicherheit/abschlussbericht-2026-12.md) |
| Rauchtest nach dem Stufe-B-Deploy | Fabian | 18.12.2026 | [Rauchtest-Anleitung](./rauchtest-go.md): kein Laufnachweis vorhanden | offen | [Rauchtest-Anleitung](./rauchtest-go.md) |
| 44.3/44.4 – Prüfliste Betrieb und passive ZAP-Baseline | Fabian; Infra unterstützt | vor echten Belegen und vor Abschluss 44.7 | [Prüfliste](../sicherheit/pruefliste-betrieb.md) erstellt, Ausführung offen; [Staging-Baseline](./zap-baseline-staging.md) am 16.12.2026 gelaufen, 0 FAIL; [Abschlussbericht](../sicherheit/abschlussbericht-2026-12.md) | offen | [Prüfliste Betrieb](../sicherheit/pruefliste-betrieb.md) und [ZAP-Anleitung](./zap-baseline-staging.md) |
| Sicherung und Zweitkopie | Fabian / Infra | 17.12.2026 | Vollexport beider Mandanten um 09:27 erfolgreich, beide Ketten beginnen neu; Zweitkopie danach abgeholt (Lauf `50012911962`). Probe-Buckets beider Mandanten bestehen, Versionierung und Object Lock sind eingeschaltet. Die erste Restore-Probe scheiterte; dies ist kein Teilerfolg der Probe. | Export und Zweitkopie belegt; Restore-Probe gescheitert | [Laufnachweis](./restore-probe-lauf-2026-12.md) |
| Alarmzustellung für Überwachung, Probe und Sicherung | Fabian / Infra | 15.–17.12.2026 gemäss den jeweiligen Gates | [Überwachungsstatus](./ueberwachung-stufe-b.md) und [Restore-Nachweisentwurf](../abnahme/restore-probe-nachweise.md): Zustellung nicht geprüft | offen | [Überwachung Stufe B](./ueberwachung-stufe-b.md) und [Restore-Nachweisentwurf](../abnahme/restore-probe-nachweise.md) |
| Go Stufe B ohne echte Belege | Fabian | 18.12.2026 | [Security-Berichtsentwurf](../sicherheit/abschlussbericht-2026-12.md) und diese Liste; Entscheid am Go-Termin noch ausstehend | Entscheid Fabian | [Wechseldrehbuch](./wechsel-stufe-b.md) |

«Lokal geprobt» bezeichnet ausschliesslich lokale Prüfungen und ist keine Gate-Abnahme. «Entscheid Fabian» bezeichnet
den noch ausstehenden Go/No-go-Entscheid am 18.12.; der Entscheid vom 12.12. legt nur den geplanten Start ohne echte
Belege fest. Die [Aufgabenübersicht](../aufgabenstand-2026-12-09.md) nennt ihren jeweiligen Zählstand.

## Entscheidsfolge am 17./18.12.

Verwaltungsclient, Mailversand, Einladungen und Anmeldung sind erfolgt; die Mandantenprüfung
belegt den leeren Startbestand vor dem ersten Manifest. Passkeys und die unabhängig zu
belegenden Punkte der Prüfung bleiben offen.

### Vor dem Wechsel: Restore-Probe und Überwachung

Der erfolgreiche Stufe-A-Restore-Lauf für `urinet` vom 15.12. genügt für den Wechsel (Entscheid Fabian
16.12.2026) und stammt aus der Zweitkopie. Der erste Stufe-B-Lauf am 17.12. scheiterte; die
Wiederholung und bestandene Abdeckung beider Mandanten sind vor echten Belegen erforderlich.
Die Alarme für fehlgeschlagene Aufträge 31.5 sind mit dem Deploy vom
17.12. ausgerollt; die Zustellung einer Auftragsalarm-Mail bleibt offen. Prüfliste
Betrieb und Freigabe des Abschlussberichts aus 44.7 folgen ebenfalls vor echten Belegen; die passive
Staging-Baseline ist dokumentiert (#1468).
Die übrigen Wechselvoraussetzungen einschliesslich der übrigen Nachweise zu 31.5, 31.11–31.15 und 44.6
bleiben bestehen. 44.6: SR-B12-03, SR-B13-04 und SR-B14-01 sind offen. Repo-Tests ersetzen keine Betriebsnachweise.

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
Überwachung nach dem Wechsel und die geltenden Wechselvoraussetzungen. Die Alarme für fehlgeschlagene Aufträge folgen vor echten
Belegen; bis dahin täglich manuell prüfen. Prüfliste Betrieb und Freigabe des Abschlussberichts folgen ebenfalls vor echten Belegen.
Die Stufe-A-Restore-Probe nach 31.4 ersetzt nicht die spätere Stufe-B-Probe 31.9.

**Go ohne echte Belege** erteilt ausschliesslich Fabian und dokumentiert es im Wechselprotokoll, wenn die dafür
geltenden Nachweise vorliegen und kein entsprechendes No-go-Kriterium offen ist. Echte Eingänge bleiben geschlossen.
Der spätere Entscheid für echte Belege setzt die Behebung der hohen Befunde und die vollständige Security-Abnahme
44.7 voraus; die geltenden Nachweise nach 31.8 bleiben erforderlich. Der aktive Penetrationstest folgt ebenfalls
erst nach Behebung der hohen Befunde und 44.7 unter den oben genannten Bedingungen. Erst nach der gesonderten Freigabe folgt der begrenzte
Echtbeleg-Probelauf 30.1; reguläre Eingänge nach 30.2 folgen nur gemäss deren Gate. Nach dem Probelauf mit echten
Belegen und vor dem Bestandsimport bleibt 31.9 erforderlich.

**No-go:** Jeder fehlende, widersprüchliche oder nicht erfolgreiche Pflichtnachweis verhindert die zugehörige
Freigabe. Echte Belege und normale Eingänge bleiben bis zur gesonderten Freigabe gesperrt. Fabian entscheidet
über Termin und Massnahmen; ein erfolgreiches Repository- oder PR-Ergebnis ersetzt diese Entscheidung nicht.

**Rückweg:** Vor dem ersten echten Beleg bleiben Eingänge geschlossen und Korrekturen laufen ausschliesslich
über den freigegebenen Betriebsweg. Nach Eingang echter Belege nicht auf Stufe A mit verkürzten Sperren
zurückschalten und keine produktiven Dateien oder Bucket-Versionen verwerfen. Bei einem Fehler weitere Eingänge
stoppen und nach dem freigegebenen Wiederherstellungsverfahren vorgehen.

## Offen für Fabian

- Fabian trifft den tatsächlichen Go/No-go-Entscheid am 18.12. ausschliesslich anhand der dann vorliegenden
  Betriebsnachweise. Das geplante Go gilt ohne echte Belege und öffnet keine Eingänge.
- Falls ein Pflichtnachweis fehlt oder die Wartefrist beziehungsweise Sperren am 17.12. nicht eingehalten sind,
  die Bereinigung verschieben; Fabian entscheidet dann über den Folgetermin.

Prüfliste Betrieb, Freigabe des Abschlussberichts, Wiederholung der gescheiterten Restore-Probe
auf Stufe B mit bestandener Abdeckung beider Mandanten und Zustellung der Auftragsalarm-Mail bleiben vor echten Belegen
geschuldet, nicht bereits erfüllte Nachweise. Der aktive Penetrationstest folgt nach Behebung der hohen Befunde
und 44.7. Die Leistungsmessung 31.6 bleibt nach dem Start geschuldet, ist aber kein Wechsel- oder Go-Gate.
