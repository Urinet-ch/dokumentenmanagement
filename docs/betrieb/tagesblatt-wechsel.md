# Tagesblatt: Wechsel auf Stufe B, 16.–18.12.2026

Arbeitsfolge für Fabian; Detailanleitungen, Betriebsnachweise und Entscheide bleiben massgeblich.
Nachweise gehören ins geschützte Wechselprotokoll. Das Go am 18.12. gilt ausschliesslich für
Stufe B ohne echte Belege; echte Eingänge bleiben bis zur gesonderten Freigabe geschlossen.

## Vorbedingungen: Wechselblocker

Vor dem Wechsel müssen die Nachweise für 31.2–31.5, 31.10, den synthetischen Probelauf 29.10,
die Security-Abnahme 44.7 und die vollständige Restore-Probe 31.4 vorliegen. Die Terminabweichung
zum geplanten Ablauf muss geklärt sein. Repo-Haken, lokale Proben und grüne CI ersetzen keine
Betriebsnachweise. Fehlt ein Pflichtnachweis oder ist er nicht prüfbar, Wechsel stoppen und
Fabian entscheidet über Massnahmen und Termin. Details: [Wechsel-Drehbuch](./wechsel-stufe-b.md),
[Go/No-go](./go-no-go-18-12.md).

## 16.12. – Probe und Schreibstopp

1. **Synthetischen Probelauf abschliessen.** Was/Wo: Probelauf 29.10 nach der
   [Anleitung](./probelauf-synthetisch.md) ausführen und im geschützten Protokoll nachweisen.
   **Gelingt:** vollständiger Sollnachweis vor dem Schreibstopp. **Abbruch:** fehlendes Gate oder
   Abweichung; nicht mit dem Schreibstopp übergehen. Details: [Produktivgang-Matrix](./produktivgang-beide-mandanten.md).

2. **Sicherung und vollständige Restore-Probe 31.4 durchführen.** Was/Wo: den freigegebenen
   isolierten Systemweg mit synthetischen Stufe-A-Daten verwenden; Zweitkopie, Restore,
   Zähl- und Integritätsprüfung, Alarm, Wiederanlauf und negative Prüfung belegen. **Gelingt:**
   gesamter Lauf einschliesslich Wiederanlauf ist grün. **Abbruch:** Systemweg fehlt, Probe oder
   Alarm ist rot oder ein Nachweis fehlt; lokale Tests und normale Workflow-Läufe sind kein Ersatz.
   Details: [Restore-Probe-Nachweise](../abnahme/restore-probe-nachweise.md),
   [Go/No-go](./go-no-go-18-12.md).

3. **Nach dem Wiederanlauf alle Schreibwege stoppen.** Was/Wo: Sender über ihren freigegebenen
   Weg pausieren und Eingänge sowie schreibende Verarbeitung mit dem Wechselwerkzeug stoppen; danach letzten
   tatsächlichen Upload samt Zeitpunkt unabhängig bestätigen und geschützt protokollieren.
   **Gelingt:** kein Eingang schreibt mehr und der letzte Upload ist eindeutig. **Abbruch:**
   Schreibschutz oder Zeitpunkt unklar, oder es folgt noch ein Upload; Frist ab dem neuen letzten
   Upload neu berechnen. **Ab dann keine Uploads.** Details: [Wechsel-Drehbuch](./wechsel-stufe-b.md),
   [Wechselprotokoll-Vorlage](../abnahme/wechsel-stufe-b-vorlage.md).

## 17.12. – Bereinigung, Deploy und beide Mandanten

1. **Letzten Stufe-A-Deploy unter Schreibschutz ausführen.** Was/Wo: freigegebenen Stand und
   Nachweise prüfen; in GitHub Actions den vorgesehenen Deploy-Workflow starten. Danach
   Schreibschutz und letzten Upload erneut bestätigen. **Gelingt:** derselbe Lauf ist erfolgreich,
   Deploy-Job nicht übersprungen, Health grün und Schreibschutz weiterhin wirksam. **Abbruch:**
   fehlendes Gate, Fehler, Health-Abweichung, neuer Upload oder ungeklärtes Ziel; nicht bereinigen.
   Details: [Wechsel-Drehbuch](./wechsel-stufe-b.md#wechsel-im-wartungsfenster).

2. **Bereinigungszeitpunkt berechnen und freigeben.** Frühestens bereinigen, wenn beides gilt:
   mindestens 24 Stunden seit dem letzten tatsächlichen Upload **und** sämtliche betroffenen
   Sperren sind abgelaufen. Rechnerisch: frühestens der spätere Zeitpunkt aus «letzter Upload +
   24 Stunden» und «Ablauf der letzten Sperre»; zusätzlich müssen letzter A-Deploy, erneuter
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
   Konto und privater Go bleiben aus. Die zuständige Person für die Kontoeinrichtung ist in den
   Quellen nicht eindeutig festgelegt. Details: [Private Go-Checkliste](./privater-mandant-go.md#reihenfolge),
   [Produktivgang-Matrix](./produktivgang-beide-mandanten.md).

8. **Beide Mandanten und Betriebsnachweise vervollständigen.** Was/Wo: tatsächliche Sicherungsliste,
   erste vollständige Sicherung samt Zweitkopie, Alarmzustellung, Monitoring, interne Readiness,
   Netz-/Secret-Prüfung und beide Zeitstempeldienste im geschützten Protokoll belegen. **Gelingt:**
   alle geforderten Betriebsnachweise liegen vor; kein prüfbarer Punkt bleibt offen. **Abbruch:**
   fehlender oder nicht prüfbarer Pflichtnachweis; nicht als bestanden markieren. Private Scan-
   Zuordnung nur einrichten, wenn private Scans vorgesehen sind; ohne vollständige Zuordnung
   bleiben diese geschlossen. Details: [Produktivgang-Matrix](./produktivgang-beide-mandanten.md),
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
- Der Zeitpunkt des privaten Vollexports und der privaten Restore-Abdeckung (vor oder nach dem
  Go) ist in den Quellen nicht entschieden; bis zur Klärung nicht als erledigt einstufen.
- Ein externer Penetrationstest ist laut Quellen nicht Teil des Go am 18.12.; spätere
  Voraussetzungen für echte Belege bleiben davon unberührt.

## Detailquellen

[Ablaufplan](./go-ablauf-18-12.md) · [Wechsel-Drehbuch](./wechsel-stufe-b.md) ·
[Produktivgang-Matrix](./produktivgang-beide-mandanten.md) ·
[Private Go-Checkliste](./privater-mandant-go.md) · [Rückweg](./rueckweg-wechsel.md) ·
[Mandantenprüfung](./mandant-pruefen.md) · [Vorflug-Prüfung](./vorflug.md) · [Go/No-go](./go-no-go-18-12.md)
