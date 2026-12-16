# Tagesblatt: Wechsel auf Stufe B, 16.–18.12.2026

Arbeitsfolge für Fabian; Detailanleitungen, Betriebsnachweise und Entscheide bleiben massgeblich.
Nachweise gehören ins geschützte Wechselprotokoll. Das Go am 18.12. gilt ausschliesslich für
Stufe B ohne echte Belege; echte Eingänge bleiben bis zur gesonderten Freigabe geschlossen.

## Entscheide Fabian vom 16.12.2026

- **Kein letzter Stufe-A-Deploy.** Auf die laufende Stufe A folgt direkt der Stufe-B-Deploy.
- **Security-Abnahme 44.7:** Prüfliste Betrieb, passiver ZAP-Lauf und Freigabe des Abschlussberichts
  blockieren den Wechsel nicht mehr. Neue Frist: vor den ersten echten Belegen (31.8).
- **Restore-Probe 31.4:** Der Lauf vom 15.12. für `urinet` auf Stufe A genügt für den Wechsel.
  Zweitkopie und `fabian-aschwanden` werden auf Stufe B nachgewiesen, vor den ersten echten Belegen.
- **Alarm bei fehlgeschlagenen Aufträgen (31.5):** erst nach dem Wechsel, vor den ersten echten Belegen.
  Bis dahin täglich von Hand prüfen.
- **Fehlgeschlagener B-Deploy:** Eingänge bleiben zu, Korrektur über PR und neuen Deploy. Kein Rückbau auf A.
- **Privater Mandant:** Fabian richtet das Konto selbst ein. Private Scans werden vorbereitet. Chat und
  Einbettungen dürfen ohne KI-Freigabe laufen. Die Stichprobe für Erfassungsvorschläge bewertet Fabian
  später selbst.

Diese Entscheide gehen älteren Angaben in den Detailquellen vor. Echte Belege bleiben gesperrt, bis alle
verschobenen Nachweise vorliegen.

## Vorbedingungen: Wechselblocker

Vor dem Wechsel müssen Schreibstopp, abgelaufene Sperren, vollständiges Inventar, grüne CI von #757 und die
dokumentierte Freigabe vorliegen. Ein grüner Test ersetzt keinen Betriebsnachweis. Details:
[Wechsel-Drehbuch](./wechsel-stufe-b.md), [Go/No-go](./go-no-go-18-12.md).

## 16.12. – Schreibstopp und Vorbereitung

1. **`api` und `sftp` stoppen, unbedingt vor 03:30 Uhr der kommenden Nacht.** Was/Wo: auf der Konsole des
   Servers nach [Wechsel-Drehbuch, Schritt 3](./wechsel-stufe-b.md#vorprüfung--vor-dem-wartungsfenster),
   zuerst Trockenlauf, dann `--ausfuehren`, danach `pruefen-gestoppt`. Vorher alle automatischen Sender
   pausieren. **Gelingt:** beide Dienste gestoppt, Zeitpunkt des letzten Uploads notiert. **Danach nicht
   mehr starten.** Warum: Das Archiv schreibt täglich um 03:30 Uhr und, falls fällig, auch bei jedem Start
   ein Manifest mit einer Sperre von einem Tag, auch ohne neue Uploads. Läuft es nachts weiter, verschiebt
   sich die Bereinigung um einen Tag.

2. **SFTP-Secrets umziehen und privaten Scan ergänzen.** Was/Wo: GitHub, Settings → Environments →
   `produktion`. `ARCHIV_SFTP_HOSTKEY` und `ARCHIV_SFTP_SCHLUESSEL` dort anlegen; in
   `ARCHIV_SFTP_SCHLUESSEL` die bestehende Zeile behalten und eine Zeile
   `scan-fabian <öffentlicher Schlüssel>` ergänzen. Danach die Repo-Variable `ARCHIV_SCAN_MANDANTEN` um
   `scan-fabian=fabian-aschwanden` ergänzen. **Gelingt:** beide Secrets erscheinen im Environment; erst
   dann die zwei Einträge auf Repo-Ebene löschen. **Abbruch:** Hostkey liegt nicht mehr vor; dann den
   Eintrag auf Repo-Ebene behalten. Details: [Private Go-Checkliste, Schritt 5](./privater-mandant-go.md).

3. **Geschäftsjahr-Regel für den privaten Mandanten.** Was/Wo: prüfen, dass die Repo-Variable
   `ARCHIV_MANDANT_GESCHAEFTSJAHR_FOLGT_BELEGDATUM` `fabian-aschwanden` enthält. Details:
   [Private Go-Checkliste, Schritt 3](./privater-mandant-go.md).

4. **Inventar vorbereiten.** Was/Wo: [Wechsel-Drehbuch, Schritte 4–5](./wechsel-stufe-b.md). **Gelingt:**
   Bucket-Liste und Schutzdatei liegen ausserhalb des Repos bereit. **Abbruch:** Herkunft einer Ressource unklar.

## 17.12. – Bereinigung, Deploy und beide Mandanten

1. **Schreibstopp bestätigen.** Was/Wo: `pruefen-gestoppt` nach
   [Wechsel-Drehbuch, Schritt 3](./wechsel-stufe-b.md#vorprüfung--vor-dem-wartungsfenster). **Gelingt:**
   `api` und `sftp` sind seit dem 16.12. durchgehend gestoppt. **Abbruch:** ein Start oder Upload
   dazwischen; Frist neu berechnen. Ein letzter Stufe-A-Deploy entfällt.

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
   aktive Sperre, Teilfehler oder nichtsynthetische Datei; keine weiteren Löschungen und kein
   B-Deploy. Die Bereinigung ist nicht durch Image-Rollback rückgängig zu machen. Details:
   [Wechsel-Drehbuch](./wechsel-stufe-b.md#wechsel-im-wartungsfenster),
   [Rückweg](./rueckweg-wechsel.md).

4. **Stufe B und produktive Ablage bereitstellen.** Was/Wo: nach vollständiger Bereinigung zuerst
   die [Vorflug-Prüfung](./vorflug.md) im Repository ausführen; danach den freigegebenen
   produktiven Bucket prüfen und den freigegebenen B-Stand ausschliesslich über den
   GitHub-Actions-Deploy ausrollen. Schreibschutz muss auch während Start und Health-Prüfung
   wirksam bleiben. **Gelingt:** Vorflug bestanden, Deploy und Health erfolgreich; Ziel, Schutz,
   Netze, Secrets und Zeitstempeldienste sind separat nachgewiesen; Eingänge bleiben geschlossen.
   **Abbruch:** Vorflug meldet `FEHLT`, weitere Abweichung, fehlender Nachweis oder fehlgeschlagener
   Deploy; keinen automatischen Rückbau auf A annehmen. Details: [Vorflug-Prüfung](./vorflug.md),
   [Wechsel-Drehbuch](./wechsel-stufe-b.md#wechsel-im-wartungsfenster), [Rückweg](./rueckweg-wechsel.md).

5. **`urinet` frisch anlegen und prüfen.** Was/Wo: Realm und Mandant im freigegebenen
   Wartungs-/Migrationsweg nach den Seeds einrichten; mit dem lesenden Bestandsabgleich prüfen.
   **Gelingt:** frischer Sollbestand, korrekte Anmeldung und Konfiguration sind belegt; erster
   B-Sicherungslauf samt Zweitkopie ist erfolgreich. Sicherungsüberwachung erst bei laufendem
   täglichen Sicherungsweg aktivieren. **Abbruch:** Migration, Readiness, Inventar oder Sicherung
   weicht ab; keine Testidentitäten übernehmen. Details: [Wechsel-Drehbuch](./wechsel-stufe-b.md),
   [Produktivgang-Matrix](./produktivgang-beide-mandanten.md#frische-anlage-auf-stufe-b).

6. **Privaten Mandanten ergänzen und frisch anlegen.** Was/Wo: freigegebenen Seed bereitstellen;
   die Sicherungsliste im Wartungsfenster um den Mandanten ergänzen und Anlage über den vorgesehenen
   Migrationsweg abschliessen. Zwischen Listenänderung und vollständiger Anlage keinen
   Sicherungslauf starten; danach Sicherungsläufe wieder zulassen. **Gelingt:** Schema, Bucket,
   Konfiguration und Readiness vollständig; privater Start ohne KI-Freigabe. **Abbruch:**
   Teilanlage oder unvollständiger Sicherungsschutz; Sicherung nicht starten und Anlage nicht
   eigenmächtig abbauen. Details: [Private Go-Checkliste](./privater-mandant-go.md#reihenfolge),
   [Mandantenprüfung](./mandant-pruefen.md).

7. **Private Laufzeitregel und Anmeldung prüfen.** Was/Wo: die Geschäftsjahr-Regel im freigegebenen
   Deploy aktivieren und ihre Wirksamkeit in API- und Bereitschaftsprüfung bestätigen; private
   Identität getrennt einrichten und Realm-Abgleich durchführen. **Gelingt:** Regel ist wirksam und
   Anmeldung/Zuordnung sind geprüft. **Abbruch:** Regel fehlt oder ist nicht wirksam; privates
   Konto und privater Go bleiben aus. Fabian richtet das Konto ein: `archiv mandant inhaber-einladen
   fabian-aschwanden …` nach der [Anleitung Verwaltung](../anleitung-verwaltung.md), mit einem eigenen
   Benutzernamen; Keycloak schickt den Einmal-Link, danach den Passkey registrieren. Details: [Private Go-Checkliste](./privater-mandant-go.md#reihenfolge),
   [Produktivgang-Matrix](./produktivgang-beide-mandanten.md).

8. **Beide Mandanten und Betriebsnachweise vervollständigen.** Was/Wo: tatsächliche Sicherungsliste,
   erste vollständige Sicherung samt Zweitkopie, Alarmzustellung, Monitoring, interne Readiness,
   Netz-/Secret-Prüfung und beide Zeitstempeldienste im geschützten Protokoll belegen. **Gelingt:**
   alle geforderten Betriebsnachweise liegen vor; kein prüfbarer Punkt bleibt offen. **Abbruch:**
   fehlender oder nicht prüfbarer Pflichtnachweis; nicht als bestanden markieren. Private Scan-
   Zuordnung nach dem Deploy prüfen; ohne vollständige Zuordnung bleiben private Scans geschlossen. Details: [Produktivgang-Matrix](./produktivgang-beide-mandanten.md),
   [Mandantenprüfung](./mandant-pruefen.md), [Private Go-Checkliste](./privater-mandant-go.md#reihenfolge).

## 18.12. – Bereitschaft und Go/No-go

1. **Mandantenbereitschaft prüfen.** Was/Wo: das lesende Kommando
   `archiv mandant pruefen <mandant-code> --json` für beide Mandanten über den freigegebenen
   Bedienweg ausführen; jeden `NICHT_PRUEFBAR`-Punkt separat belegen. **Gelingt:** prüfbare Punkte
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
- Privater Vollexport und private Restore-Probe folgen auf Stufe B, vor den ersten echten Belegen.
- Ein externer Penetrationstest ist laut Quellen nicht Teil des Go am 18.12.; spätere
  Voraussetzungen für echte Belege bleiben davon unberührt.

## Detailquellen

[Ablaufplan](./go-ablauf-18-12.md) · [Wechsel-Drehbuch](./wechsel-stufe-b.md) ·
[Produktivgang-Matrix](./produktivgang-beide-mandanten.md) ·
[Private Go-Checkliste](./privater-mandant-go.md) · [Rückweg](./rueckweg-wechsel.md) ·
[Mandantenprüfung](./mandant-pruefen.md) · [Vorflug-Prüfung](./vorflug.md) · [Go/No-go](./go-no-go-18-12.md)
