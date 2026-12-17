# Tagesblatt: Wechsel auf Stufe B, 16.–18.12.2026

Arbeitsfolge für Fabian; Detailanleitungen, Betriebsnachweise und Entscheide bleiben massgeblich.
Nachweise gehören ins geschützte Wechselprotokoll. Das Go am 18.12. gilt ausschliesslich für
Stufe B ohne echte Belege; echte Eingänge bleiben bis zur gesonderten Freigabe geschlossen.

**Ist-Stand 16.12.2026:** Stufe A ist seit 13:22 Uhr gestoppt; ihre Buckets und Volumes bestehen
noch. Stufe B wurde um 14:07 Uhr mit Deploy-Lauf `49801679314` und Commit `387024b87` ausgerollt,
abweichend von der geplanten Reihenfolge vor der Bereinigung. Beide Mandanten sind angelegt und
in der Sicherungsliste enthalten. Verwaltungsclient und Mailversand sind eingerichtet; beide Inhaber
sind eingeladen und angemeldet. `mandant pruefen` endete für beide mit Exit 0 bei leerem Startbestand
vor dem ersten Manifest; nicht prüfbare Punkte bleiben separat nachzuweisen. Die Bedingungen
von 44.7 bleiben offen. Auftragsalarm #1449 ist auf `main`, aber nicht deployt. Bereinigung frühestens am
17.12. ab 13:22 Uhr und nur nach Frist-, Sperr-,
Inventar- und Freigabeprüfung durch Fabian; die tatsächliche letzte Schreibaktivität bleibt zu prüfen.
Die Bereinigung ist nicht erfolgt.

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

Der Vollexport beider Mandanten auf Stufe B war am 17.12. um 09:27 erfolgreich; beide Ketten beginnen
damit neu. Die Zweitkopie wurde danach abgeholt (Workflow-Lauf `50012911962`); beide Probe-Buckets
bestehen mit eingeschalteter Versionierung und Object Lock. Die erste Restore-Probe auf Stufe B
(Workflow-Lauf `50013154544`) scheiterte beim Schritt «Geschützter Aufruf», weil der zuerst gewählte
Mandant noch kein archiviertes Dokument hatte. Abruf der Zweitkopie, Entschlüsselung, Datenbank,
Realm, API-Start und Anmeldung bestanden; Bucket-Wiederherstellung, Sperrprüfung, Prüflauf und
Zählvergleich wurden nicht erreicht. Die Probe ist zu wiederholen und gilt nicht als bestanden oder
teilweise bestanden. Die Korrektur #1486 ist gemergt, aber noch nicht deployt. Deploy und bestandene
Probe beider Mandanten bleiben Voraussetzung für echte Belege.

Die private KI-Freigabe wurde am 17.12. gesetzt; die zugehörige Ausnahme in Spec 05 ist mit #1488
gemergt.

## Entscheide Fabian vom 16.12.2026

- **Kein letzter Stufe-A-Deploy.** Auf die laufende Stufe A folgt direkt der Stufe-B-Deploy.
- **Security-Abnahme 44.7:** Prüfliste Betrieb, passiver ZAP-Lauf und Freigabe des Abschlussberichts
  blockieren den Wechsel nicht mehr. Neue Frist: vor den ersten echten Belegen (31.8).
- **Restore-Probe 31.4:** Der Lauf vom 15.12. für `urinet` auf Stufe A genügt für den Wechsel.
  Der erste Stufe-B-Lauf am 17.12. scheiterte; er ist nach Deploy der Korrektur zu wiederholen.
  Eine bestandene Probe beider Mandanten bleibt vor den ersten echten Belegen erforderlich.
- **Alarm bei fehlgeschlagenen Aufträgen (31.5):** erst nach dem Wechsel, vor den ersten echten Belegen.
  Bis dahin täglich von Hand prüfen.
- **Fehlgeschlagener B-Deploy:** Eingänge bleiben zu, Korrektur über PR und neuen Deploy. Kein Rückbau auf A.
- **Privater Mandant:** Fabian richtet das Konto selbst ein. Private Scans werden vorbereitet. Chat und
  Einbettungen dürfen ohne KI-Freigabe laufen. Die Stichprobe für Erfassungsvorschläge bewertet Fabian
  später selbst.

Diese Entscheide gehen älteren Angaben in den Detailquellen vor. Echte Belege bleiben gesperrt, bis alle
verschobenen Nachweise vorliegen.

## Voraussetzungen für die ausstehende Bereinigung

Vor der Bereinigung müssen Schreibstopp, abgelaufene Sperren, vollständiges Inventar und die
dokumentierte Freigabe vorliegen. Ein grüner Test ersetzt keinen Betriebsnachweis. Details:
[Wechsel-Drehbuch](./wechsel-stufe-b.md), [Go/No-go](./go-no-go-18-12.md).

## 16.12. – Schreibstopp und Vorbereitung

Schritt 1 ist am 16.12. um 13:22 Uhr für Stufe A erfolgt; weitere Einzelheiten und die Schritte 2–4
sind, soweit nicht separat belegt, offen. Einrichtung, Einladungen und Anmeldung sind später am
16.12. erfolgt (siehe Schritte 5–6 unten).

1. **Stufe-A-Schreibstopp – erledigt.** Stufe A wurde am 16.12. um 13:22 Uhr gestoppt. Den Zeitpunkt und
   den letzten Upload auf Stufe A im geschützten Wechselprotokoll nachweisen; vor der Bereinigung zusätzlich
   bestätigen, dass kein Container mehr an den Stufe-A-Volumes hängt. Keine Stopp-, Start- oder
   Statusprüfung auf die laufende Stufe B anwenden. Externe Sender bleiben pausiert.

2. **SFTP-Secrets umziehen und privaten Scan ergänzen.** Was/Wo: GitHub, Settings → Environments →
   `produktion`. `ARCHIV_SFTP_HOSTKEY` und `ARCHIV_SFTP_SCHLUESSEL` dort anlegen; in
   `ARCHIV_SFTP_SCHLUESSEL` die bestehende Zeile behalten und eine Zeile
   `scan-fabian <öffentlicher Schlüssel>` ergänzen. Danach die Repo-Variable `ARCHIV_SCAN_MANDANTEN` um
   `scan-fabian=fabian-aschwanden` ergänzen. **Gelingt:** beide Secrets erscheinen im Environment; erst
   dann die zwei Einträge auf Repo-Ebene löschen. **Abbruch:** Hostkey liegt nicht mehr vor; dann den
   Eintrag auf Repo-Ebene behalten. Details: [Private Go-Checkliste, Schritt 5](./privater-mandant-go.md).

3. **Geschäftsjahr-Regel für den privaten Mandanten – am 16.12. geprüft.** `mandant pruefen`
   meldete `Belegdatum` mit `OK`; die Regel ist wirksam. Details:
   [Private Go-Checkliste, Schritt 3](./privater-mandant-go.md).

4. **Inventar vorbereiten.** Was/Wo: [Wechsel-Drehbuch, Schritte 4–5](./wechsel-stufe-b.md). **Gelingt:**
   Bucket-Liste und Schutzdatei liegen ausserhalb des Repos bereit. **Abbruch:** Herkunft einer Ressource unklar.

## 17.12. – Bereinigung und Einrichtung

1. **Stufe-A-Schreibstopp nachweisen.** Was/Wo: im geschützten Wechselprotokoll den Stopp vom 16.12.,
   13:22 Uhr, und den letzten Upload auf Stufe A belegen; vor der Bereinigung bestätigen, dass kein Container
   mehr an den Stufe-A-Volumes hängt. `pruefen-gestoppt` nicht auf die laufende Stufe B anwenden.
   **Gelingt:** Stoppzeit und letzter Upload sind belegt, kein Container hängt an A-Volumes.
   **Abbruch:** Nachweis oder Containerprüfung fehlt oder eine spätere Schreibaktivität ist nicht geklärt;
   Frist neu berechnen.

2. **Bereinigungszeitpunkt berechnen und freigeben.** Frühestens bereinigen, wenn beides gilt:
   mindestens 24 Stunden seit dem letzten tatsächlichen Upload **und** sämtliche betroffenen
   Sperren sind abgelaufen. Rechnerisch: frühestens der spätere Zeitpunkt aus «letzter Upload +
   24 Stunden» und «Ablauf der letzten Sperre»; zusätzlich müssen bestätigter
   Schreibstopp, vollständiges Inventar und dokumentierte Freigabe vorliegen. **Gelingt:**
   Zeit- und Sperrprüfung sind belegt. **Abbruch:** Frist, Sperre, Herkunft oder Inventar unklar;
   Datumseintrag allein reicht nicht. Keine Sperre umgehen oder verkürzen. Details:
   [Wechsel-Drehbuch](./wechsel-stufe-b.md), [Rückweg](./rueckweg-wechsel.md).

3. **Nur den vollständig inventarisierten Stufe-A-Testbestand bereinigen.** Was/Wo: nach
   bestätigter Freigabe die freigegebenen Werkzeuge und das Betriebsverfahren verwenden; Testdaten,
   Testidentitäten und Testschlüssel getrennt abgleichen. Zugangsdaten sowie Daten- und
   Manifest-Schlüssel bleiben bestehen. **Gelingt:** Inventar und Bereinigungsnachweis stimmen;
   keine Testressource bleibt unbeurteilt. **Abbruch:** nicht eindeutig zuordenbare Ressource,
   aktive Sperre, Teilfehler oder nichtsynthetische Datei; keine weiteren Löschungen.
   Die Bereinigung ist nicht durch Image-Rollback rückgängig zu machen. Details:
   [Wechsel-Drehbuch](./wechsel-stufe-b.md#wechsel-im-wartungsfenster),
   [Rückweg](./rueckweg-wechsel.md).

4. **Stufe B und Mandanten – teilweise erfolgt.** Deploy und Anlage beider Mandanten sowie
   Aufnahme in die Sicherungsliste erfolgten am 16.12. Der zweite Deploy erfolgte am 17.12.
   erfolgreich; lesend geprüft wurden Health, Rechte auf beiden Alarmtabellen, Cache-Control und
   Logs. Die Anmeldung beider Inhaber nach dem zweiten Deploy und die Zustellung einer
   Auftragsalarm-Mail bleiben offen. Schutz, Netz und Konfiguration bleiben separat nachzuweisen.
   Keine erneute Anlage ausführen.

5. **Verwaltungsclient und Mailversand – am 16.12. eingerichtet.**
   [Vorlage für Verwaltungsclient und SMTP](../../deploy/infomaniak/keycloak/README.md#verwaltungsclient-und-smtp-aufgabe-193).

6. **Laufzeitregel und Inhaber-Konten – teilweise erfolgt.** Beide Inhaber sind eingeladen und
   angemeldet; `mandant pruefen` endete für beide vor dem ersten Manifest mit Exit 0 und leerem
   Startbestand; für den privaten Mandanten meldete `Belegdatum` `OK`. Zuordnung und Passkeys bleiben
   separat zu prüfen.
   Details: [Private Go-Checkliste](./privater-mandant-go.md#reihenfolge),
   [Produktivgang-Matrix](./produktivgang-beide-mandanten.md).

7. **Beide Mandanten und Betriebsnachweise vervollständigen.** Was/Wo: private Restore-Abdeckung,
   verbleibende Alarmzustellung, Monitoring, interne Readiness und Netz-/Secret-Prüfung im geschützten
   Protokoll belegen; Sicherung und Tagesmanifeste sind wie oben festgehalten erfolgt. **Gelingt:**
   alle geforderten Betriebsnachweise liegen vor; kein prüfbarer Punkt bleibt offen. **Abbruch:**
   fehlender oder nicht prüfbarer Pflichtnachweis; nicht als bestanden markieren. Private Scan-
   Zuordnung nach dem Deploy prüfen; ohne vollständige Zuordnung bleiben private Scans geschlossen. Details: [Produktivgang-Matrix](./produktivgang-beide-mandanten.md),
   [Mandantenprüfung](./mandant-pruefen.md), [Private Go-Checkliste](./privater-mandant-go.md#reihenfolge).

## 18.12. – Bereitschaft und Go/No-go

1. **Mandantenbereitschaft vervollständigen.** Das lesende Kommando endete am 16.12. für beide
   Mandanten mit Exit 0 bei leerem Startbestand vor dem ersten Manifest. Jeden
   `NICHT_PRUEFBAR`-Punkt separat belegen und die Nachweise für den Go abgleichen. **Gelingt:** prüfbare Punkte
   sind `OK` und nicht prüfbare Punkte haben unabhängige Nachweise. **Abbruch:** Exit ungleich null,
   erwartetes `FEHLT` oder unbelegtes `NICHT_PRUEFBAR`. Exit 0 allein ist kein vollständiger
   Betriebsnachweis. Details: [Mandantenprüfung](./mandant-pruefen.md),
   [Private Go-Checkliste](./privater-mandant-go.md).

2. **Öffentliche Probe und Rauchtest ausführen.** Was/Wo: freigegebene Go-Probe und lesenden
   Rauchtest gegen den tatsächlich ausgerollten Stand ausführen; nötigen API-Start nur bei
   unabhängig nachgewiesenem Schreibschutz. **Gelingt:** beide Prüfungen erfolgreich und
   Schreibschutz danach wieder bestätigt. **Abbruch:** Prüfungsfehler oder fehlender Schutz;
   kein Go. Diese Prüfungen ersetzen weder interne Readiness noch andere Gates. Details:
   [Go/No-go](./go-no-go-18-12.md), [Produktivgang-Matrix](./produktivgang-beide-mandanten.md).

3. **Go/No-go dokumentieren.** Was/Wo: Fabian prüft alle Pflichtnachweise und protokolliert den
   Entscheid im geschützten Wechselprotokoll. **Gelingt:** ausdrücklich erteiltes Go für Stufe B
   ohne echte Belege; echte Eingänge bleiben geschlossen. **Abbruch:** jeder fehlende,
   widersprüchliche oder nicht erfolgreiche Pflichtnachweis bedeutet No-go; Fabian entscheidet
   über Termin und Massnahmen. Details: [Go/No-go](./go-no-go-18-12.md),
   [Rückweg](./rueckweg-wechsel.md).

## Nicht Teil dieses Go / noch zu klären

- Die Leistungsmessung 31.6 darf nach dem Start erfolgen und ist kein Wechsel- oder Go-Gate.
- Echte Belege, normale Eingänge, Bestandsimport und die spätere B-Restore-Probe 31.9 brauchen
  ihre jeweils gesonderten Gates und Freigaben; das Go am 18.12. erteilt sie nicht.
- Der Vollexport beider Mandanten und die Probe-Buckets sind am 17.12. nachgewiesen. Die erste
  Restore-Probe auf Stufe B scheiterte; Deploy und eine bestandene Probe beider Mandanten bleiben
  Voraussetzung für echte Belege.
- Ein externer Penetrationstest ist laut Quellen nicht Teil des Go am 18.12.; spätere
  Voraussetzungen für echte Belege bleiben davon unberührt.

## Detailquellen

[Ablaufplan](./go-ablauf-18-12.md) · [Wechsel-Drehbuch](./wechsel-stufe-b.md) ·
[Produktivgang-Matrix](./produktivgang-beide-mandanten.md) ·
[Private Go-Checkliste](./privater-mandant-go.md) · [Rückweg](./rueckweg-wechsel.md) ·
[Mandantenprüfung](./mandant-pruefen.md) · [Vorflug-Prüfung](./vorflug.md) · [Go/No-go](./go-no-go-18-12.md)
