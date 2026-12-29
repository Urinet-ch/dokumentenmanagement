# Notfallunterlagen: Szenarien für den Betrieb

**Entwurf, nicht freigegeben und kein Betriebsnachweis.** Dieser Leitfaden ergänzt die
[Notfallunterlagen](../notfall/notfallunterlagen.md) und ersetzt weder deren versiegelten Satz noch die
freigegebenen Verfahren. Prüfung, Ausfüllen, Versiegeln und Übung der Notfallunterlagen bleiben offen.
Das Go für Stufe B ohne echte Belege wurde am 18.12.2026 erteilt; echte Eingänge bleiben bis zur gesonderten
Freigabe geschlossen. Der [Go/No-go-Stand](./go-no-go-18-12.md) und das [Wechseldrehbuch](./wechsel-stufe-b.md)
sind massgeblich.

`<Kontaktweg>`, `<Zuständigkeit>`, `<Betriebsinventar>` und `<Verwahrungsort>` stehen ausschliesslich in den
geschützten Betriebs- und Notfallunterlagen ausserhalb des Repos. Die entscheidende Rolle ist der Inhaber;
ist er nicht erreichbar, entscheidet der im privaten Notfallformular bezeichnete Notfallkontakt
(entschieden von Fabian am 29.12.2026). Infra und die Sicherheitsverantwortlichen unterstützen über den freigegebenen Kontaktweg. Unbesetzte Rollen
oder fehlende Wege sind vor einer Freigabe zu klären, nicht zu erraten.

## Für jedes Szenario

- **Erkennung:** Ein fehlender oder unlesbarer Messwert ist kein Erfolg. Vorhandene Werkzeuge und Alarmdefinitionen
  belegen nicht, dass Überwachung oder Zustellung bereits eingerichtet und geprüft sind; siehe
  [Überwachung Stufe B](./ueberwachung-stufe-b.md) und [Alarme](../alarme.md).
- **Eskalation:** Über `<Kontaktweg>` an den Inhaber und die jeweils genannte Rolle melden. Nicht erreichbare
  Zuständige über den geschützten Ersatzweg eskalieren; fehlt auch dieser, keine Freigabe annehmen.
- **Nie:** Produktivdaten ausserhalb des freigegebenen Wegs kopieren; Geheimnisse, Zugangsdaten, Dokumentinhalte,
  Personendaten oder Betriebsangaben in Tickets, öffentliche Meldungen oder dieses Repo übernehmen. Keine Sperre
  umgehen oder verkürzen und keine Daten eigenmächtig löschen oder überschreiben.
- **Dokumentation:** Im öffentlichen Nachweis ausschliesslich Zähler festhalten, keine Einzelfalldaten. Geschützte
  Betriebsnachweise und Kontaktwege liegen unter `<Verwahrungsort>`; keine Rohprotokolle ins Repo übernehmen.
- **Wiederanlauf:** Erst nach Klärung und Freigabe durch den Inhaber oder, wenn er nicht erreichbar ist, durch den
  Notfallkontakt; das gilt für alle Szenarien unten. Prüfungen und gegebenenfalls Rauchtest
  ersetzen keine Freigabe für echte Belege.

## Archiv nicht erreichbar

**Erkennung:** Erreichbarkeitsprüfung, Dienstzustand und interne Health gemäss
[Überwachung](./ueberwachung-stufe-b.md); eine grüne App-Prüfung belegt die Anmeldung nicht
([Grenzen](./ueberwachung-erreichbarkeit.md)).

**Sofortmassnahme und Eskalation:** Eingänge nach freigegebenem Verfahren geschlossen halten und Infra sowie
Inhaber informieren. Bei unklarem Schreibschutz keinen Neustart veranlassen.

**Wiederanlauf:** Ursache und Dienstbereitschaft nach dem freigegebenen Verfahren prüfen, danach Anmeldung und
[Rauchtest](./rauchtest-go.md) getrennt prüfen. **Nie:** Aus einem einzelnen Health-Ergebnis auf vollständige
Wiederherstellung schliessen. **Dokumentation:** Anzahl fehlgeschlagener und bestandener Prüfungen.

## Speicherabbruch oder Überlast

**Erkennung:** Speicherwarnung, Dienstzustand oder Speicherabbruch gemäss
[Alarmen](../alarme.md) und [Überwachung](./ueberwachung-stufe-b.md). Der dortige Zustands-Snapshot erfasst nicht
zwingend frühere Abbrüche oder andere Anwendungen.

**Sofortmassnahme und Eskalation:** Weitere Deploys stoppen, Infra und Inhaber informieren und die unabhängigen
Überwachungsnachweise prüfen. Das Archiv in Stufe B nicht automatisch stoppen; über Massnahmen entscheidet der
Inhaber.

**Wiederanlauf:** Ursache und Auswirkungen klären; Dienste und Überwachung nach dem freigegebenen Verfahren prüfen.
**Nie:** Grenzen eigenmächtig erhöhen oder wiederholt ohne Ursachenklärung starten. **Dokumentation:** Anzahl
Abbrüche und fehlgeschlagener Prüfungen.

## Sicherungslauf rot

**Erkennung:** Fehlgeschlagener Sicherungsworkflow oder fehlender beziehungsweise veralteter Export gemäss
[Sicherung](../../deploy/backup/README.md) und [Alarmen](../alarme.md); die App-Prüfung muss aktiviert sein und
ersetzt keine Prüfung der Zweitkopie.

**Sofortmassnahme und Eskalation:** Inhaber und Infra informieren, letzten nachgewiesenen Stand erhalten und
Export, Transport und Zweitkopie über den freigegebenen Sicherungsweg prüfen.

**Wiederanlauf:** Ursache beheben und einen vollständigen Lauf gemäss Sicherungsverfahren nachweisen; die
Wiederherstellbarkeit bleibt gesondert zu prüfen. **Nie:** Unvollständige Läufe als Sicherung ausgeben oder
Sicherungen zur Fehlerbehebung ausdünnen. **Dokumentation:** Anzahl fehlgeschlagener und vollständiger Läufe.

## Restore nötig

**Erkennung:** Integritätsabweichung, Datenverlust oder fehlgeschlagene Restore-Probe gemäss
[Alarmen](../alarme.md) und [Restore-Diagnose](./restore-probe-diagnose.md).

**Sofortmassnahme und Eskalation:** Schreibvorgänge nach freigegebenem Verfahren stoppen, Sicherungsstand erhalten
und Inhaber sowie Infra informieren. Fehlender Manifest- oder Prüfsummennachweis bedeutet Abbruch.

**Wiederanlauf:** Zuerst getrennt gemäss [Wiederherstellung](../wiederherstellung.md) prüfen: manifestbestätigte
Sicherung, vollständige Exportkette, Anmeldung, Sperren und Prüflauf. Für eine echte Wiederherstellung entscheidet
der Inhaber (nicht erreichbar: der Notfallkontakt) nach Prüfung des Zielwegs; der beschriebene Neuaufbau ist noch nicht vollständig freigegeben oder
durchgespielt. Fehlende Voraussetzungen verhindern die Fortsetzung. Vor Nutzerzugriff
auch spätere Löschfolgen prüfen; das [Verfahren dazu](./loeschfolgen-nach-restore.md) ist noch ein Entwurf.
Fehlende Nachweise oder ein ungeklärter Ablauf verhindern die Freigabe. **Nie:** Ein
teilweise beschriebenes Ziel erneut verwenden oder produktive Sperren verkürzen. **Dokumentation:** Anzahl
geprüfter Objekte und Abweichungen.

## Verdacht auf Sicherheitsvorfall

**Erkennung:** Meldung oder Abweichung über den geschützten Betriebskanal; keine laufende Überwachung als
nachgewiesen voraussetzen.

**Sofortmassnahme und Eskalation:** Inhaber und Sicherheitsverantwortliche über `<Kontaktweg>` informieren;
betroffene Zugänge nicht weiterverwenden und weitere Schritte über den freigegebenen Sicherheitsweg koordinieren.
Nachweise geschützt erhalten.

**Wiederanlauf:** Erst nach Entscheid des Inhabers (nicht erreichbar: des Notfallkontakts) und Prüfung durch die Sicherheitsverantwortlichen; nötige
Schlüsselmassnahmen nach den [Notfallunterlagen](../notfall/notfallunterlagen.md). **Nie:** Verdachtsdetails,
Zugangsdaten oder Rohprotokolle öffentlich machen. **Dokumentation:** Anzahl gemeldeter und geklärter Vorgänge.

## KI-Dienst ausgefallen

**Erkennung:** Fehlgeschlagene Verarbeitung oder ausbleibende Vorschläge; Dokumentalarme und Auftragszustände
gemäss [Alarmen](../alarme.md) helfen bei der Einordnung, sind aber kein eigener Verfügbarkeitsnachweis des
KI-Dienstes.

**Sofortmassnahme und Eskalation:** Betroffene Verarbeitung nicht als erfolgreich behandeln; Infra und Inhaber
informieren. Eingänge nur im freigegebenen Umfang betreiben.

**Wiederanlauf:** Verfügbarkeit des freigegebenen Dienstes prüfen und betroffene Aufträge nach dem bestehenden
Verfahren wiederholen; Ergebnisse menschlich prüfen. **Nie:** Dokumente an einen anderen KI-Anbieter oder einen
nicht freigegebenen Ersatzdienst senden. **Dokumentation:** Anzahl betroffener und erfolgreich abgeschlossener
Aufträge.

## Zertifikat abgelaufen

**Erkennung:** Zertifikatsfehler beim Zugriff oder im [Rauchtest](./rauchtest-go.md). Eine laufende
Zertifikatsüberwachung ist gemäss [Erreichbarkeitsübersicht](./ueberwachung-erreichbarkeit.md) nicht gewählt.

**Sofortmassnahme und Eskalation:** Inhaber und Infra informieren; betroffene Zugriffe bis zur Klärung nicht
freigeben.

**Wiederanlauf:** Zertifikat über das freigegebene Infra-Verfahren erneuern lassen, anschliessend Rauchtest und
Anmeldung getrennt prüfen. **Nie:** Zertifikatsprüfung umgehen oder Zugangsdaten über eine ungeprüfte Verbindung
übermitteln. **Dokumentation:** Anzahl fehlgeschlagener und bestandener Prüfungen.

## Falscher Wechsel oder Rückweg

**Erkennung:** Abweichung bei Ziel, Inventar, Schreibschutz, Deploy oder Pflichtnachweis im
[Wechseldrehbuch](./wechsel-stufe-b.md) und im [Go/No-go](./go-no-go-18-12.md).

**Sofortmassnahme und Eskalation:** Wechsel und weitere Eingänge stoppen, keine weiteren Löschungen ausführen;
Inhaber und Infra informieren. Bei unklarem Schreibschutz keinen Deploy oder Probelauf starten.

**Wiederanlauf:** Der Inhaber (nicht erreichbar: der Notfallkontakt) entscheidet anhand des tatsächlichen Stands über Korrektur oder Wiederherstellung;
[Deploy und Rollback](./deploy-rollback.md) und die Übersicht der [Rückwege beim Wechsel](./rueckweg-wechsel.md)
beachten. Ein Rollback kann eine gespeicherte vorherige Compose-Konfiguration
wiederherstellen, sofern der Zielhost den Infra-Stand aus
Urinet-ch/infomaniak-vps#55 installiert hat; ohne gespeicherten Stand bleibt
die aktuelle Konfiguration bestehen. Ob der Zielhost diesen Stand hat, muss
vor dem Rollback bestätigt werden. Daten und Schema werden dabei nicht
zurückgesetzt. Nach Eingang echter Belege nicht
auf Stufe A mit verkürzten Sperren zurückschalten. **Nie:**
Bereits gelöschte Testdaten als wiederhergestellt annehmen oder produktive Dateien und Versionen verwerfen.
**Dokumentation:** Anzahl abgebrochener und bestandener Prüfschritte.
