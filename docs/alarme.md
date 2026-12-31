# Alarme und Kennzahlen der Überwachung

Diese Seite erklärt, welche Alarm-Mails das Archiv an den Inhaber eines Mandanten schickt, welche Kennzahlen es
bereitstellt und was man bei einem Alarm zuerst prüft. Sie beschreibt den Stand des Codes (`Ueberwachung`,
`SpeicherUeberwachung`, `SicherungUeberwachungAdapter`, `ManifestBefunde`, `JdbcDokumentUeberwachung`,
`MicrometerKennzahlen`, `MicrometerZugangKennzahlen`); Betrieb und
Einrichtung des Mailversands stehen im [README](../README.md#benachrichtigungen-per-mail-spec-01-aufgabe-56).

## Betriebsnachweis für Fabian (Aufgabe 5.6)

Diese Checkliste ist eine Vorbereitung, kein durchgeführter Nachweis und keine Freigabe für Änderungen oder
einen Plattformwechsel. Ergebnisse ohne Geheimnisse, Adressen oder Dokumentdaten festhalten.

- [ ] Mailweg und Empfänger anhand des README prüfen; mit einem freigegebenen synthetischen Test einen Alarm
  auslösen und Zustellung sowie Inhalt (nur IDs und zulässige Betriebswerte) nachweisen.
- [ ] Öffentlichen schlanken Health-Pfad und die Abschirmung von Detail-Health und Kennzahlen prüfen; intern
  Auftrags-, Dokument-, Eingangskorb-, Korrekturquoten- und Speicherkennzahlen kontrollieren.
- [ ] Nach einer allfälligen Freigabe und Aktivierung des Sicherungs-Workflows die Sicherungsüberwachung einschalten
  und fehlende bzw. zu alte Exporte sowie die Zustellung eines Alarms nachweisen. Bis dahin bleibt sie deaktiviert.
- [ ] Für die Restore-Probe den Alarm bei Fehlschlag **und** bei einem letzten grünen Lauf älter als 35 Tage
  separat im Sicherungs-Workflow und Monitoring nachweisen (Req 16.25). Die App-Überwachung kennt dieses Ergebnis
  nicht; ein Sicherungsalarm allein ist kein Nachweis dafür.
- [ ] Alarm für das Kontingent der Zweitkopie einrichten bzw. nachweisen; eine geeignete Schwelle und Zustellung
  prüfen. Eine Schwelle wird hier nicht vorgegeben.
- [ ] Nachweise mit Datum, geprüftem Stand und Ergebnis ablegen; offene Punkte dokumentieren. Aufgabe 5.6 bleibt
  bis zur Erfüllung der Infrastruktur- und Betriebsnachweise offen.

## Vorbereitung der Monitoring-Anbindung (Aufgabe 5.9)

Nur Checkliste, keine ausgeführte Anbindung. Die Überwachung für Stufe B ist separat in der
[Anleitung zur Überwachung auf Stufe B](betrieb/ueberwachung-stufe-b.md) beschrieben; diese Vorbereitung ist kein Betriebsnachweis. Keine
Betriebsadressen, Geheimnisse oder Dokumentdaten in Nachweisen ablegen. Die Tabelle «Kennzahlen unter `/q/metrics`»
enthält die vorhandenen Namen und Tags.
Die ergänzende [Anleitung für Aufgabe 31.5](betrieb/ueberwachung-stufe-b.md) umfasst alle fünf Dienste, Alarmwege und
lesende Vorprüfungen; auch sie ist kein Betriebsnachweis.

- [ ] Einen geeigneten Zugang zur lokalen Management-Schnittstelle des API-Containers für Detail-Health und
  `/q/metrics` im Monitoring einrichten; prüfen, dass beide nicht öffentlich erreichbar sind. Den öffentlichen
  Liveness-Pfad getrennt überwachen.
- [ ] Erreichbarkeit und Health von API und Worker sowie deren Ausfall mit einem freigegebenen Test nachweisen;
  Alarmweg und Empfänger prüfen.
- [ ] `archiv_auftraege{mandant,status="FEHLER"}` je aktivem Mandanten überwachen. Fehlende Messreihen und einen
  ausgefallenen Abruf separat als Ausfall behandeln, nicht als Wert null; eine Schwelle und Wartezeit festlegen.
- [ ] `archiv_ki_beispiele{mandant}` je aktivem Mandanten überwachen. Fehlt diese Reihe nach einem Zählfehler, ist das
  ein Erhebungsfehler und kein Bestand von null; die übrigen Kennzahlen des Mandanten bleiben davon unabhängig.
- [ ] Restore-Probe bei fehlgeschlagenem Lauf **und** bei einem letzten grünen Lauf älter als 35 Tage alarmieren
  (Req 16.25). Die Ergebnisse kommen aus dem Status-Artefakt der Probe, nicht aus den App-Kennzahlen; auch ein
  fehlendes oder veraltetes Artefakt darf nicht als Erfolg gelten.
- [ ] Zeilenzahl von `ki_beispiel` je Mandant erfassen. Ab 1'000 Zeilen die Dauer von
  `JdbcKiBeispiel.kandidaten` am betreffenden Bestand messen; ab 100 ms je Abfrage oder 10'000 Zeilen je Mandant
  den Rang bzw. Index prüfen (Spec 01, Design «Offen»). Die App stellt dazu `archiv_ki_beispiele{mandant}` und ab
  1'000 Zeilen `archiv_ki_beispiel_kandidaten_seconds_*{mandant}` bereit; Schwellenprüfung, Alarm und Anbindung
  bleiben offen.
- [ ] Regeln und Zuständigkeit im zuständigen Infra-Repository dokumentieren; Tests, Zeitpunkt und Ergebnis
  festhalten. Aufgabe 5.9 erst nach Anbindung und Betriebsnachweisen abschliessen.

## Grundregeln

- **Nur IDs und Status.** Betreff und Text nennen Dokument-ID, Datum, Sicherungscode oder Speicherbereich, nie
  Dateinamen, Metadaten oder Inhalte (Req 16.7). Die Speicher-Mail nennt zusätzlich die Auslastung in Prozent und MiB.
- **Einmal je offenem Befund.** Ein persistenter Befund wird in der Tabelle `alarm` festgehalten; je Schlüssel
  (Quelle, Gegenstand, Status) wird er nach bestätigter Zustellung nicht erneut gemeldet, bis er erledigt ist. Ist er
  behoben, wird der Alarm erledigt (ohne Mail). Wechselt ein Dokument den Status und steht wieder zu lange, ist das ein
  neuer Befund und damit eine neue Mail.
- **Versand und Abbruch.** Ein Versandanspruch läuft nach zehn Minuten ab. Meldet der Mailweg einen Versandfehler,
  wird der Anspruch freigegeben und der nächste Überwachungstakt versucht es erneut. Ist die Mail bereits versandt,
  aber ihre Bestätigung noch nicht gespeichert, kann sie nach Ablauf des Anspruchs nochmals verschickt werden. Ein
  verschwundener Abgleichbefund bleibt bis zur bestätigten Zustellung offen. Je Lauf bearbeitet die Überwachung
  höchstens 200 ausstehende Verwaltungsalarme pro Mandant; weitere folgen im nächsten Takt. Diese Wiederholungsregeln
  gelten für persistente Alarme, nicht pauschal für alle weiteren Mails.
- **Takt.** Die Überwachung läuft im Worker alle 15 Minuten (`archiv.ueberwachung.intervall`, `off` schaltet sie ab).
  Die Speicherprüfung läuft in jeder JVM für sich (`archiv.ueberwachung.speicher.intervall`, Standard `PT5M`).
- **Ohne Empfänger keine Mail.** Fehlt der Empfänger des Mandanten, steht nur eine Log-Zeile mit der ID im Log, und der
  nächste Lauf versucht es erneut. Ausnahme Speicher-Mail: Ohne Empfänger des Betriebs-Mandanten schreibt sie keine
  eigene Log-Zeile (es bleibt die WARN-Zeile «Speicher … knapp»), und der Versuch wiederholt sich im Takt der
  Speicherprüfung (Standard 5 Minuten).

## Zugangsalarm-Auslöser (Spec 16)

`ZUGANG_GEAENDERT` wird bei jeder wirksamen Änderung der Zugangseinstellung ausgelöst.
Die Einstellungsversion identifiziert den Alarm; die Überwachung versendet ihn erst nach dem Commit und wiederholt
fehlgeschlagene Zustellungen.
`ZUGANG_NOTFALL` wird bei jedem API-Start mit aktivem Notaus oder ausgeschalteter Länder-Sperre protokolliert.
Je gesetztem Notfallschalter wird bis zur Rückstellung höchstens eine Mail versandt; fehlgeschlagene Zustellungen
wiederholt die Überwachung. Deploys ohne aktiven Notfallschalter lösen keine neue Mail aus.

## Alarmmeldungen

| Alarm (Betreff beginnt mit «UriNet Archiv: …») | Auslöser | Schwelle und Einstellung | Mail-Inhalt | Was prüfen |
| --- | --- | --- | --- | --- |
| `Fehlgeschlagene Aufträge` | Neue endgültige Fehleraufträge je Mandant, auch `EXPORT_JAHR` nach dem letzten Fehlversuch | Höchstens eine Mail pro Stunde und Mandant; höchstens 200 Einträge pro Mail, weitere folgen nach einer Stunde | Mandant, Gesamtzahl offener Ereignisse, Auftrags-ID, Typ, Zeitpunkt und Fehler-ID | Auftragsstatus und Log anhand der Fehler-ID prüfen. Bei `EXPORT_JAHR` steuert `archiv.auftrag.zeitgrenze.EXPORT_JAHR` die Zeitgrenze. Fehlerart prüfen: `VERWAIST` = Worker hat sich nicht mehr gemeldet, `ZEITGRENZE` = Lauf hat die Zeitgrenze überschritten, `FEHLGESCHLAGEN` = anderer Fehler. Danach den Export neu anfordern |
| `Dokument <id> hängt in <STATUS>` | Dokument steht länger als die Grenze (strikt) in `VERARBEITUNG`, `FEHLER` oder `ARCHIVIERUNG_FEHLER`; je Mandant geprüft | `archiv.ueberwachung.grenze` (Standard `1h`, muss grösser als 0 sein) | Mandant, Dokument-ID, Status | Im Eingangskorb «Wiederholen» wählen; bei `VERARBEITUNG` im Log nach der Dokument-ID suchen, ob der Auftrag noch läuft oder hängt |
| `Dublettenprüfung für Dokument <id> fehlgeschlagen` | Die automatische Dublettenprüfung eines Dokuments ist fehlgeschlagen | Alarm-Mail bei der ersten und der letzten Nachholrunde; nach erfolgreicher Prüfung ist der Befund erledigt | Mandant und Dokument-ID | Die Bestätigung bleibt bis zur erfolgreichen Prüfung gesperrt. Den erneut eingereihten Auftrag abwarten; bleibt der Fehler bestehen, im Log nach der Dokument-ID suchen und den Betreiber benachrichtigen |
| `Entscheid für Stapel <id> ungültig` | Ein Entscheid zu einem abgeschlossenen Stapel ist unerwartet ungültig | Höchstens eine Alarm-Mail je Stapel in 24 Stunden. Scheitert der Versand, gibt das Archiv den Anspruch frei und versucht es im nächsten Überwachungstakt erneut; nach erfolgreichem Versand bleibt es bei einer Meldung in diesem Zeitfenster | Mandant und Stapel-ID | Die Stapelsperre wurde nicht nachgeführt. Im Log nach der Stapel-ID suchen und den Betreiber benachrichtigen |
| `Stapel <id> nicht abgeschlossen` | Alle Dokumente eines Stapels sind entschieden, aber das Stapel-Original bleibt länger als die Überwachungsgrenze unabgeschlossen | `archiv.ueberwachung.grenze` | Mandant und Stapel-ID | Das Stapel-Original liegt ungesperrt unter `eingang/`. Im Stapelprotokoll und Log nach der Stapel-ID und dem Auftrag `STAPEL_ABSCHLUSS` suchen; den Betreiber benachrichtigen |
| `Verwaltungsvorgang <id> ungeklärt` | Ein Verwaltungsvorgang ist offen oder konnte nicht abschliessend geklärt werden | Eine Alarm-Mail je offenem Vorgang | Mandant und Vorgangs-ID | Weitere Verwaltungsvorgänge sind gesperrt. Den Betreiber zur Klärung benachrichtigen |
| `Scan-Eingang <bezug> fehlgeschlagen` | Ein Scan konnte nicht in das Archiv übernommen werden | `archiv.scan.alarm-nach` (Standard 5 Fehlversuche); je Störungsphase eine Meldung | Mandant, Scan-Bezug und Status | Die Datei im Fehlerverzeichnis prüfen und nach Behebung erneut scannen |
| `API-Token ausgestellt/geändert` | Ein API-Token wurde ausgestellt oder geändert | Eine Alarm-Mail je Tokenereignis | Token-ID, Scope, Ablauf, Zeitpunkt und ausstellende Benutzer-ID | Falls die Änderung nicht veranlasst wurde, das Token in der Verwaltung widerrufen und den Betreiber benachrichtigen |
| `Lokale Klassifizierung seit 24 Stunden ohne Rückschreibung` | Eigene Alarmquelle `lokale_klassifizierung:`: Ein bereitgestelltes Dokument ist seit mehr als 24 Stunden lokal klassifizierbar; Dokumente mit ausgeschöpften Versuchen oder angefordertem Online-Vorschlag lösen diesen Alarm nicht aus. Ein Fehler dieser Abfrage lässt den bestehenden Alarm offen, ohne Dokumentalarme zu beeinflussen | 24 Stunden, strikt | Mandant und neutraler Alarmstatus | Verfügbarkeit des lokalen Klassifizierungswegs prüfen |
| `Manifest <JJJJ-MM-TT> für <mandant> <Status>` | Das erste fällige Tages-Manifest fehlt: Das Tagesende und das zuletzt erstellte Manifest liegen beide länger als die Frist zurück, oder ein Auftrag `MANIFEST` ist nach dem Fälligwerden des Tages (Tagesende plus Nachlauf) und nach dem letzten Fortschritt (letztes Manifest, ohne Manifest die Anlage des Mandanten) in `FEHLER` geendet; ein neuerer Folgeauftrag in `OFFEN` oder `LAEUFT` hebt den Befund nicht auf, erst ein neues Manifest. Höchstens ein Befund je Mandant | `archiv.ueberwachung.manifest-frist` (Standard `PT6H`, muss grösser als 0 sein) | Mandant, Datum, Befund `FEHLT`; Hinweis, dass der Nachweis für diesen und alle folgenden Tage fehlt | Erreichbarkeit der Zeitstempeldienste und des Object Storage prüfen, im Log nach dem Datum suchen, Auftrag `MANIFEST` prüfen; der nächste tägliche Lauf holt fehlende Tage nach |
| `Sicherung <code> <Status>` | Für eine Sicherungsart ist kein Export protokolliert (`FEHLT`) oder der jüngste ist älter als die Frist (`ZU_ALT`). Arten ohne Mandant: `db`, `keycloak`, `realm`, `schluessel`; je aktivem Mandant: `bucket-<mandant>`, `inventar-<mandant>` | `archiv.ueberwachung.sicherung-frist` (Standard `PT36H`), `archiv.ueberwachung.sicherung-aktiv` (Standard `false`: ohne Einschalten keine Prüfung, nur einmal eine Warnung im Log; Ausschalten erledigt offene Sicherungsalarme nicht, sie bleiben stehen); die Prüfung braucht einen aktiven Betriebs-Mandanten, sonst steht bei jedem Lauf eine Warnung im Log; Empfänger gehört dem Mandanten aus `archiv.ueberwachung.betrieb-mandant` (Standard `urinet`) | Mandant, Sicherungscode, Befund | Sicherungs-Export und Sicherungs-Workflow prüfen (Lauf, Fehlermeldung) |
| `Speicher der <API/Worker/API und Worker> knapp (<Bereich> <n> %)` | Auslastung eines Bereichs (`Metaspace`, `Compressed Class Space`, `Heap` nach der letzten Garbage Collection) erreicht die Warnschwelle. Ohne Maximum (z. B. kein `-XX:MaxMetaspaceSize`) gibt es keine Schwelle, nur eine Log-Zeile | `archiv.ueberwachung.speicher.warn-prozent` (Standard 85) und `archiv.ueberwachung.speicher.kritisch-prozent` (Standard 95); Bedingung `0 < warn < kritisch <= 100`, sonst verhindert die Startprüfung den Start | Rolle, Bereich, Prozent, benutzte und maximale MiB; Empfänger ist der Betriebs-Mandant (`archiv.ueberwachung.betrieb-mandant`) | Limit des betroffenen Bereichs in den JVM-Optionen prüfen und bei Bedarf erhöhen; läuft ein Bereich voll, beendet sich die JVM und startet neu. Messung und Einordnung: [speicherbudget.md](speicherbudget.md) |
| `Speicher der <API/Worker/API und Worker> kritisch (<Bereich> <n> %)` | Auslastung eines Bereichs (`Metaspace`, `Compressed Class Space`, `Heap` nach der letzten Garbage Collection) erreicht die kritische Schwelle | `archiv.ueberwachung.speicher.warn-prozent` (Standard 85) und `archiv.ueberwachung.speicher.kritisch-prozent` (Standard 95); Bedingung `0 < warn < kritisch <= 100`, sonst verhindert die Startprüfung den Start | Rolle, Bereich, Prozent, benutzte und maximale MiB; Empfänger ist der Betriebs-Mandant (`archiv.ueberwachung.betrieb-mandant`) | Limit des betroffenen Bereichs in den JVM-Optionen prüfen und bei Bedarf erhöhen; läuft ein Bereich voll, beendet sich die JVM und startet neu. Messung und Einordnung: [speicherbudget.md](speicherbudget.md) |
| `Quarantäne-Rate erreicht` | Der Anteil der Quarantäne-Nachrichten eines erfolgreichen Abrufs erreicht die Schwelle und der Abruf umfasst mindestens die konfigurierte Mindestmenge | `archiv.mail.quarantaene.alarm-schwelle-prozent` (Standard 50, 1 bis 100); das Quarantäne-Kontingent ist `archiv.mail.quarantaene.max-je-abruf` (Standard 10, 1 bis 50) plus der nicht verbrauchte Teil von `archiv.mail.max-je-abruf` (Standard 50). Bei den Standardwerten sind so bis zu 60 Quarantäne-Nachrichten möglich, wenn keine zugelassenen Nachrichten abgerufen werden; bei 50 zugelassenen bleiben 10. `archiv.mail.quarantaene.alarm-mindestmenge` (Standard 5, 1 bis 100) begrenzt Meldungen bei kleinen Abrufen | Mandant, Anzahl der Quarantäne-Nachrichten und Gesamtzahl des Abrufs; keine Absender- oder Nachrichtenangaben | Mail-Zulassungsliste und Herkunftsnachweis prüfen |
| `SFTP-Sitzungskontingent erreicht` | Erste abgelehnte Sitzung nach Erreichen des Kontingents im gleitenden Stundenfenster; höchstens ein Alarmereignis je Benutzer und UTC-Stunde der Vormerkzeit, auch nach einem Neustart des SFTP-Dienstes. Das Backend akzeptiert nur Markierungen aus einem Altersfenster von rund einer Stunde plus Toleranz; nach längerem Backend-Ausfall werden ältere Markierungen verworfen, das stdout-Ereignis bleibt. Je Benutzer prüft es höchstens 20 Dateien und liest höchstens 100 Einträge inklusive Unterordner pro Takt. Die wertefreie Sammelwarnung meldet verworfene Markierungen. Die Datei- und die Eintragsgrenze meldet sie je separat und nur, wenn danach weitere Einträge verbleiben | `ARCHIV_SFTP_MAX_SITZUNGEN_PRO_STUNDE` (Standard 60); das SFTP-Protokoll schreibt weiterhin `sitzungskontingent_alarm` als JSON-Zeile auf stdout und legt zusätzlich die Markierung je Benutzer und Alarmfenster auf dem gemeinsamen Eingangs-Volume ab | Der Worker übernimmt die Markierung dauerhaft in den Mandanten-Alarmweg. Nach dem Commit geht eine neutrale Mail an den Empfänger der bestehenden App-Alarme; ein Versandfehler wird im nächsten Überwachungslauf erneut versucht. Betreff: `UriNet Archiv: SFTP-Sitzungskontingent erreicht`. Weder Mail noch Alarm enthalten Quelladresse oder Pfad | Nutzung des Scan-Eingangs und den vorgesehenen Zugriff prüfen; bei wiederholter Eintragsgrenze fremde Unterordner im Markierungsverzeichnis prüfen, da sie Markierungen dauerhaft verdecken können |
| `Scan-Eingang Speicher <Stufe>` | Freier Platz des Eingangs-Volumes unterschreitet eine Schwelle; unter der harten Schwelle wird die Annahme ausgesetzt | `archiv.scan.platz.warnschwelle` und `archiv.scan.platz.hartschwelle`; Startprüfung verlangt `archiv.scan.max-groesse` höchstens so gross wie die harte Schwelle und diese kleiner als die Warnschwelle; der harte Standard entspricht der Upload-Platzreserve | Stufe und freier Platz in MiB; Empfänger ist der Betriebs-Mandant (`archiv.ueberwachung.betrieb-mandant`) | Freien Platz prüfen und erst nach Entlastung fortfahren |
| `Alarm der Benutzerverwaltung` | Jede wirksame Inhabervergabe; 10 ausgewählte Benutzer-, Rollen- oder Einstellungsvorgänge oder 5 ausgewählte Verweigerungen innerhalb von 10 Minuten; endgültiges HTTP 401 oder 403 des Keycloak-Dienstkontos | Schwellen je Mandant; ein Alarm beim Erreichen der jeweiligen Schwelle. Eine 401-Antwort, die nach Erneuerung des Tokens erfolgreich ist, löst keinen Alarm aus. Dienstkonto-Ablehnungen sind entprellt: je Status (`DIENSTKONTO_UNAUTORISIERT`, `DIENSTKONTO_VERBOTEN`) und Mandant höchstens ein offener Alarm und damit eine Mail; er bleibt nach dem Versand offen, bis eine Anfrage des Dienstkontos wieder gelingt, und öffnet sich frühestens eine Stunde nach dieser Erledigung erneut | Aktion, Anzahl, Zeit und Ereignis-ID, ohne Benutzernamen oder Eingaben | Im Verwaltungsprotokoll nach dem Vorgang suchen; bei einer Dienstkonto-Ablehnung dessen Einrichtung und das Secret `KEYCLOAK_VERWALTUNG_SECRET` prüfen ([Rotation](geheimnisse-rotieren.md)); Notweg bei Ausfall: [Anleitung, Notweg](anleitung-verwaltung.md#notweg-benutzer-per-kcadmsh) |
| `Neuer Passkey eingerichtet` | Ein Benutzer des Mandanten hat einen Passkey (Credential `webauthn-passwordless`) eingerichtet, der noch keinen Alarm hat (Entscheid Fabian 23.12.2026). Beim ersten Lauf nach der Einführung meldet die Überwachung einmal jeden schon bestehenden Passkey | Takt der Überwachung; je Passkey genau eine Mail; ein entfernter Passkey erledigt seinen Alarm ohne Mail. Nur eine vollständig gelesene Benutzerliste wird abgeglichen; bei einem Seitenfehler oder geänderter Benutzerzahl wird der Abgleich im Takt ausgelassen. Die Überwachung liest die Passkeys über das Dienstkonto der Verwaltung (`view-users`); ohne Identitätsdienst (Entwicklung) keine Prüfung | `PASSKEY_EINGERICHTET`, Benutzer-ID, nicht umkehrbare Kennung des Passkeys (SHA-256 der Credential-ID, 12 Zeichen) und Zeitpunkt der Einrichtung; nie Bezeichnung oder Gerätedaten | War die Einrichtung nicht erwartet: in der Verwaltung beim Benutzer die Passkeys entfernen oder den Zugang zurücksetzen und den Betreiber benachrichtigen; Keycloak-Ereignisse mit `ereignisse-auflisten-vorlage.sh --typ UPDATE_CREDENTIAL` prüfen |
| `Lesezugriff prüfen` | Die Zahl verschiedener Dokumente mit protokolliertem `HERUNTERLADEN` für ein Lese-Token erreicht am UTC-Kalendertag die Schwelle | `archiv.api-token.lesen.abrufe-warnung-schwelle` (Standard `100`, mindestens `1`); je Token und UTC-Tag höchstens ein Alarm | Token-Kennung und Zeitpunkt; keine Benutzerkennung oder IP | Zugriffsprotokoll des Tokens prüfen; bei unerwarteten Abrufen das Token widerrufen |
| `Abweichung in der Benutzerverwaltung` | Der Abgleich findet einen offenen Vorgang oder eine Abweichung zwischen Keycloak und Verwaltungsstand | Beim Worker-Start und täglich um 01:20 Uhr Europe/Zurich; Meldung im nächsten Überwachungstakt | `BENUTZER_ABWEICHUNG`, Anzahl, Zeit, Kennung und Abweichungscode | Verwaltungsprotokoll und Keycloak prüfen; für `VORGANG_OFFEN` `archiv verwaltung vorgang pruefen --mandant <code>` und danach bei Bedarf `archiv verwaltung vorgang klaeren --mandant <code> --vorgang-id <id> --entscheid <abgeschlossen|verworfen> --grund <Kategorie>` verwenden. Der Abgleich selbst ändert nichts ([Anleitung](anleitung-verwaltung.md#unklaren-verwaltungsvorgang-prüfen-und-klären)); andere Abweichungen mit `archiv benutzer abgleichen <code> --pruefen` untersuchen ([Anleitung](anleitung-verwaltung.md#normaler-weg-admin-kommando)) |
| `Zugangseinstellung geändert` | Jede wirksame Änderung des Zugangsschalters | Je Einstellungsversion; Zustellung nach dem Commit durch die Überwachung, fehlgeschlagene Zustellungen werden wiederholt | `ZUGANG_GEAENDERT` und Zeitpunkt; keine Adresse | Zugangseinstellung und Zugriffsprotokoll prüfen |
| `Notfallzugang gesetzt` | API-Start mit aktiviertem Deploy-Notaus oder ausgeschalteter Länder-Sperre | Eine Mail je gesetztem Notfallschalter bis zur Rückstellung; jeder API-Start wird protokolliert | `ZUGANG_NOTFALL` und Zeitpunkt; keine Adresse | Zugangszustand und Deploy-Konfiguration prüfen |
| `Budget des öffentlichen Chats` | Eine Monatsschwelle (50, 80 oder 100 Prozent) wird erreicht oder das Tageskontingent ist erschöpft | Ein Alarm je Mandant und Monatsschwelle; für das Tageskontingent höchstens einer je Mandant und Zürcher Kalendertag, mit Schlüssel im Alarmregister | Mandant sowie Monatsschwelle oder Datum; keine Fragen- oder Clientdaten | Budgetentwicklung prüfen |

Zur Stufe des Speicher-Alarms: Pro Bereich geht je eine Mail für `warn` und für `kritisch`. Erneut meldet das Archiv
erst, nachdem der Wert wieder unter die Schwelle gefallen ist; der Zustand liegt nur im Speicher, nach einem Neustart
kann dieselbe Stufe also noch einmal gemeldet werden. Springt der Wert gleich auf `kritisch`, entfällt die Mail für
`warn`.

Die Mail-Eingangs-Meldungen verwenden je eine Meldung pro Störungsphase. Bei Nachrichten zählt nur ein erneuter
tatsächlicher Verarbeitungsfehler derselben Nachricht; reine Wartetakte zählen nicht. Scheitert der Mailversand, wird
die Meldung im nächsten Abruf-Takt erneut versucht; nach erfolgreichem Versand gibt es bis zum Ende der Störung keine
zweite Meldung. Nach erfolgreicher Verarbeitung bzw. Wiederherstellung beginnt eine neue Phase. Der Ausfallzähler der
Mandantenpostfächer liegt in der Datenbank; Nachrichtenphasen und Sammelpostfachzähler liegen im Arbeitsspeicher.
Nach einem Neustart darf eine anhaltende Störung deshalb einmal erneut gemeldet werden, wie beim Speicher-Alarm. Die
beiden Meldungen des Sammelpostfachs gehen an den Empfänger des Betriebs-Mandanten aus
`archiv.ueberwachung.betrieb-mandant`; fehlt dieser Empfänger, wird nur protokolliert und der Takt läuft weiter.

Der Quarantäne-Alarm wird einmal pro Hochphasen-Zyklus gemeldet und erst nach einem erfolgreichen Abruf mit
Nachrichten unterhalb der Schwelle zurückgesetzt; ein leerer Abruf beendet die Phase nicht. Ein nicht zugestellter
Alarm wird beim nächsten erfolgreichen Abruf erneut versucht. Für den Scan-Eingang gelten dieselben Übergänge wie
für die Speicherwarnung: je Stufe eine Meldung, erneute Meldung nach Unterschreiten der Warnschwelle und ein
erneuter Ersthinweis nach einem Neustart.

Die SFTP-Kontingentmarkierung enthält nur Benutzerkennung, Zeitpunkt und Kontingent. Ihre Kennung ist je Benutzer und
UTC-Stunde stabil; ein Neustart des SFTP-Dienstes erzeugt deshalb für dieselbe Stunde keinen zweiten Mandantenalarm.
Der Worker verarbeitet je Benutzer höchstens eine gültige Markierung pro Takt. Ungültige, zu alte oder zu weit in der
Zukunft liegende Markierungen werden nach der ersten Warnung entfernt. Verwaiste temporäre Markierungen werden beim
Vorbereiten des SFTP-Eingangs bereinigt. Eine gültige Markierung wird erst nach dem dauerhaften Vormerken des Alarms
entfernt. Der Alarmweg verschickt erst nach dem Datenbank-Commit und hält einen fehlgeschlagenen Versand für den
nächsten Überwachungslauf offen.

### Weitere Mails (keine Alarme der Überwachung)

| Mail | Wann |
| --- | --- |
| `Archivierung von Dokument <id> gescheitert` | Archivierung scheitert endgültig; Dokument steht in `ARCHIVIERUNG_FEHLER` |
| `Prüflauf <id> mit <n> Abweichungen`, `Prüflauf <id> abgebrochen` oder `Prüflauf <id> abgebrochen, <n> Abweichungen bis dahin` | Ergebnis des Prüflaufs; je Lauf eine Mail, ohne Eintrag in `alarm` (ob der Prüflauf eine Quelle des Alarmmodells wird, lässt `design.md` offen) |
| `UriNet Archiv: E-Mail-Eingang für <mandant> gestört` | Sechs aufeinanderfolgende Abrufe des Postfachs scheitern |
| `UriNet Archiv: E-Mail-Eingang für <mandant>: Nachrichtenverarbeitung gestört` | Dieselbe Nachricht scheitert bei zwei tatsächlichen Verarbeitungsversuchen; ein Takt, in dem sie nur wartet, zählt nicht |
| `Sammelpostfach gestört` oder `Sammelpostfach: Nachrichtenverarbeitung gestört` | Sechs aufeinanderfolgende Abrufe des Sammelpostfachs scheitern bzw. dieselbe Nachricht scheitert bei zwei tatsächlichen Verarbeitungsversuchen |
| `Jahresexport <id> bereit` | Export fertig (nicht in Stufe P) |
| `Steuer-Mappe <id> bereit` | Steuermappe fertig (nicht in Stufe P); enthält Export-ID und Link zur Anmeldung und Statusansicht, keine Belegdaten. Fehlt der Empfänger oder scheitert der Versand, steht eine Warnung im Log; die fertige Mappe bleibt in der Steuerübersicht abrufbar, die Mail wird nicht erneut versucht. |

## Kennzahlen unter `/q/metrics`

`/q/metrics` liegt im Produktionsprofil auf der lokalen Management-Schnittstelle des API-Containers. Die Werte enthalten keine Dokumentinhalte; das Label
`mandant` enthält jedoch den Mandantencode, der einen Namen erkennen lassen kann. Die Feld-Labels sind feste
Feldbezeichnungen, keine Feldwerte. Die
Werte der Auftrags- und Dokumentkennzahlen erhebt ein eigener Takt (`archiv.kennzahlen.intervall`, Standard `1m`), nicht
der Abruf; liefert ein Mandant keinen Stand, verschwinden seine Reihen, statt einen alten Wert zu zeigen.

| Name | Art | Tags | Einheit | Bedeutung |
| --- | --- | --- | --- | --- |
| `archiv_auftraege` | Gauge | `mandant`, `status` (`OFFEN`, `LAEUFT`, `FEHLER`) | Anzahl | Offene, laufende und fehlgeschlagene Aufträge; ein dauerhaft hoher Wert für `FEHLER` oder `OFFEN` heisst, dass die Schlange nicht abgearbeitet wird |
| `archiv_dokumente` | Gauge | `mandant`, `status` (`NEU`, `VERARBEITUNG`, `EINGANGSKORB`, `ARCHIVIERUNG`, `ARCHIVIERUNG_FEHLER`, `FEHLER`) | Anzahl | Dokumente je Status ohne die Endzustände `ARCHIVIERT` und `VERWORFEN`; `FEHLER` und `ARCHIVIERUNG_FEHLER` sind die Fehler, die der Dokument-Alarm nach der Grenze meldet |
| `archiv_eingangskorb` | Gauge | `mandant` | Anzahl | Dokumente im Eingangskorb, also Status `EINGANGSKORB`, `FEHLER` und `ARCHIVIERUNG_FEHLER` zusammen |
| `archiv_zugang_verweigert_total` | Zähler | `grund` (`NUR_TAILNET`) | Anzahl | Vom Zugangsschalter abgewiesene Anfragen; ohne Adresse, Benutzer oder Pfad |
| `archiv_zugang_zustand` | Gauge | – | Binärwert | Effektiver Zustand des Zugangsschalters: `1` bei aktivem Tailnet-Zugang, sonst `0` |
| `mail_versand_konfiguriert` | Gauge | – | Binärwert | `1`, wenn das SMTP-Passwort gesetzt ist, sonst `0`; enthält keine Mail-Zugangsdaten |
| `mail_versand_anmeldung_ok` | Gauge | – | Binärwert | Letzter bekannter SMTP-Anmeldestatus: `1` bei Erfolg, `0` bei Anmeldefehler; ohne Passwort, vor dem ersten Versuch oder nach einem Verbindungsfehler des Anmeldetests fehlt die Reihe. Nicht-Auth-Fehler eines tatsächlichen Versands lassen den letzten Status unverändert |
| `mail_versand_letzter_erfolg_sekunden` | Gauge | – | Sekunden | Unix-Zeit des letzten erfolgreichen SMTP-Versuchs seit Prozessstart; fehlt bis zum ersten Erfolg |
| `archiv_jvm_speicher_prozent` | Gauge | `pool` (`Metaspace`, `Compressed Class Space`, `Heap`) | Prozent | Auslastung des Bereichs in Prozent des Maximums, gemessen im Takt der Speicherprüfung; ohne Maximum keine Reihe. Grundlage des Speicher-Alarms, siehe [speicherbudget.md](speicherbudget.md) |
| `archiv_ki_feld_bestaetigt_total`, `archiv_ki_feld_korrigiert_total` | Zähler | `feld`, `mandant` | Anzahl | Alias-Reihen der Online-Zähler `archiv_ki_online_feld_*` für rückwärtskompatible Auswertung; alle Felder entstehen beim ersten Zählen eines Mandanten mit 0 |
| `archiv_ki_feld_korrekturquote` | Gauge | `feld`, `mandant` | Verhältnis | Alias der Online-Quote `archiv_ki_online_feld_korrekturquote` seit Prozessstart (0 ohne Bestätigung); längere Zeiträume berechnet das Monitoring aus den Zählern (`increase(…[90d])`) |
| `archiv_ki_online_feld_bestaetigt_total`, `archiv_ki_online_feld_korrigiert_total` | Zähler | `feld`, `mandant` | Anzahl | Bestätigungen und Korrekturen von Online-Vorschlägen je Feld |
| `archiv_ki_online_feld_korrekturquote` | Gauge | `feld`, `mandant` | Verhältnis | Online-Korrekturquote seit Prozessstart; längere Zeiträume aus den Zählern berechnen |
| `archiv_ki_vorschlag_unvollstaendig_total` | Zähler | – | Anzahl | Erfassungsvorschläge, die auch nach einer Wiederholung an der Ausgabegrenze unvollständig bleiben; je Dokument einmal gezählt |
| `archiv_ki_lokal_feld_bestaetigt_total`, `archiv_ki_lokal_feld_korrigiert_total` | Zähler | `feld`, `mandant` | Anzahl | Bestätigungen und Korrekturen lokal vorbereiteter Vorschläge je Feld |
| `archiv_ki_lokal_feld_korrekturquote` | Gauge | `feld`, `mandant` | Verhältnis | Korrekturquote lokal vorbereiteter Vorschläge seit Prozessstart; längere Zeiträume aus den Zählern berechnen |
| `archiv_klassifizierung_lokal_vorschlaege` | Gauge | `mandant` | Anzahl | Lokal vorbereitete Vorschläge |
| `archiv_klassifizierung_online_vorschlaege` | Gauge | `mandant` | Anzahl | Bereits vorliegende Online-Vorschläge; bloss angeforderte oder laufende Online-Aufträge zählen nicht |
| `archiv_klassifizierung_online_nach_lokal` | Gauge | `mandant` | Anzahl | Online-Vorschläge nach lokalem Vorschlag |
| `archiv_klassifizierung_online_nach_lokal_anteil` | Gauge | `mandant` | Verhältnis | Anteil der lokal vorbereiteten Vorschläge, für die danach ein Online-Vorschlag vorliegt |
| `archiv_klassifizierung_gescheitert` | Gauge | `mandant` | Anzahl | Bereitgestellte Dokumente mit mindestens drei ausdrücklichen Freigaben nach `OHNE_ERGEBNIS` |
| `archiv_klassifizierung_wartend` | Gauge | `mandant` | Anzahl | Bereitgestellte Dokumente ohne lokalen oder Online-Vorschlag und ohne Bestätigung |
| `archiv_klassifizierung_aelteste_wartezeit_sekunden` | Gauge | `mandant` | Sekunden | Wartezeit des ältesten bereitgestellten Dokuments ohne Vorschlag oder Bestätigung |
| `archiv_klassifizierung_dauer_millisekunden` | Gauge | `mandant` | Millisekunden | Durchschnittliche Zeit von Bereitstellung bis lokalem Vorschlag |
| `archiv_klassifizierung_tokens_eingespart` | Gauge | `mandant` | Anzahl | Geschätzte Tokens: Zahl der lokal vorbereiteten Vorschläge ohne nachfolgenden Online-Vorschlag mal mittlere Summe aus Eingabe- und Ausgabetokens vergleichbarer Online-Erfassung; keine Messung tatsächlicher Einsparung. Fehlt, wenn Vergleichsdaten fehlen |
| `archiv_klassifizierung_grenze_erreicht_total` | Zähler | `mandant`, `grund` (`DROSSEL`, `SPERRGRENZE`) | Anzahl | Erreichte Abholungsdrossel oder maximale Zahl offener Sperren |
| `archiv_klassifizierung_zugangsprotokoll_unterdrueckt_total` | Zähler | – | Anzahl | Wegen der Protokollgrenze unterdrückte Verweigerungseinträge; ohne Kennungs-Tags |
| `archiv_ki_beispiele` | Gauge | `mandant` | Anzahl | Zeilen in `ki_beispiel` je aktivem Mandanten, erhoben im Takt von `archiv.kennzahlen.intervall`; bei Zählfehler fehlt nur diese Reihe, nicht als null interpretieren |
| `archiv_oeffentliche_fragen_ohne_beleg` | Gauge | `mandant` | Anzahl | Gespeicherte Zeilen in `oeffentliche_frage` mit leerem Quellenarray (`quellen = []`) je aktivem Mandanten; umfasst Archiv- und Wissenschat, liest keine Inhalte und folgt der Aufbewahrung; bei Zählfehler fehlt nur diese Reihe, nicht als null interpretieren |
| `archiv_ki_beispiel_kandidaten_seconds_count` | Timer | `mandant` | Anzahl | Anzahl gemessener Aufrufe von `JdbcKiBeispiel.kandidaten`; Messung nur, wenn der zuletzt erhobene Bestand mindestens 1'000 Zeilen hat |
| `archiv_ki_beispiel_kandidaten_seconds_sum`, `archiv_ki_beispiel_kandidaten_seconds_max` | Timer | `mandant` | Sekunden | Summe und Maximum der gemessenen Dauer für dieselben Aufrufe. Das Maximum gilt für das Micrometer-Zeitfenster, nicht seit Prozessstart |
| `archiv_webseite_grenze_abgelehnt_total` | Zähler | `grund` (`ANFRAGEN`, `SUCHE`, `UPLOADS`) | Anzahl | Wegen einer Webseiten-Grenze abgelehnte Anfragen; je Grund von Beginn an mit 0 angelegt |
| `archiv_anfragelimit_abgelehnt_total` | Zähler | `grund` (`STUNDENLIMIT`, `LAEUFT`, `ANFRAGEN`, `SUCHE`, `UPLOADS`, `SCHLUESSELPRUEFUNG`, `VERWALTUNG`, `CHAT_BEWERTUNGEN`, `UEBERLASTET`, `PLATZMANGEL`, `BUDGET`) | Anzahl | Wegen eines Anfragelimits, erschöpften Budgets, Überlastung oder fehlenden temporären Speicherplatzes abgelehnte Anfragen; je Antwort einmal gezählt und je Grund beim Start mit 0 angelegt |
| `archiv_schluessel_pruefung_unbekannt_total` | Zähler | – | Anzahl | Abgelehnte Prüfungen mit nicht zuordenbarer Schlüssel-ID; ohne Kennungs-Tag, beim Start mit 0 angelegt |
| `archiv_verweigerung_nicht_protokolliert_total` | Zähler | – | Anzahl | Verweigerungen, deren Protokolleintrag nicht gespeichert werden konnte; beim Start mit 0 angelegt |
| `archiv_webseite_grenze_ausgefallen_total` | Zähler | – | Anzahl | Prüfung einer Grenze je Webseiten-Schlüssel ist fehlgeschlagen; die Anfrage wurde wie vorgesehen durchgelassen |
| `archiv_lese_token_grenze_abgelehnt_total` | Zähler | `grund` (`ANFRAGEN`, `SUCHE`, `LAEUFT`) | Anzahl | Wegen einer Grenze je Lese-Token (Spec 15, Req 7.1, 7.2) abgelehnte Anfragen und Streams; je Grund von Beginn an mit 0 angelegt, nie mit Token-ID oder Halter |
| `archiv_lese_token_grenze_ausgefallen_total` | Zähler | – | Anzahl | Prüfung einer Grenze je Lese-Token ist fehlgeschlagen; die Anfrage wurde wie bei den Webseiten-Grenzen durchgelassen |
| `archiv_lese_token_verweigerungsgrenze_abgelehnt_total` | Zähler | – | Anzahl | Von der Verweigerungsgrenze abgelehnte Lese-Token-Anfragen; beim Start mit 0 angelegt |
| `archiv_oeffentlicher_chat_nutzung_schreibfehler_total` | Zähler | – | Anzahl | Tokenverbrauch oder `ki_verbrauch` des öffentlichen Chats konnte nicht geschrieben werden; die Antwort wurde trotzdem ausgegeben; beim Start mit 0 angelegt |
| `archiv_oeffentlicher_chat_plaetze_lage` | Gauge | – | Stufe | Gleichzeitige Fragen je Mandant im öffentlichen Chat: `0` eingestellte Zahl, `1` gekürzt, damit die Summe unter der Gesamtgrenze bleibt, `2` mindestens so viele Mandanten mit Lese-Schlüssel wie Plätze insgesamt; nur in der API berechnet, beim Start und je Minute |
| `archiv_oeffentliche_fragen_abgebrochen_oder_gescheitert_total` | Zähler | – | Anzahl | Öffentliche Chat- und Wissenschat-Fragen, die mit einem Fehlerereignis enden oder deren Stream abgebrochen wird; Ablehnungen vor dem Start (429, auch bei erschöpftem Budget) zählen nicht mit; beim Start mit 0 angelegt, ohne Mandant, Client, Frage oder sonstige Tags |

`UEBERLASTET` umfasst die Auslastung der Schlüsselprüfung und die Auslastung der Keycloak-Verwaltung.
Ablehnungen je Webseiten-Schlüssel stehen sowohl in `archiv_webseite_grenze_abgelehnt_total` als auch in
`archiv_anfragelimit_abgelehnt_total`; die beiden Zähler dürfen dafür nicht addiert werden. Dasselbe gilt für
Ablehnungen je Lese-Token in `archiv_lese_token_grenze_abgelehnt_total`.

`archiv_dokumente` und `archiv_eingangskorb` zeigen den Bestand nach Dokumentstatus; die `archiv_klassifizierung_*`-
Kennzahlen beschreiben Teilmengen und Abläufe der lokalen Klassifizierung. Sie sind keine Ersatzwerte und dürfen nicht
zu den Bestandskennzahlen addiert werden. Insbesondere zählt `archiv_klassifizierung_wartend` nur bereitgestellte
Dokumente ohne Vorschlag oder Bestätigung, während `archiv_eingangskorb` zusätzlich Fehlerzustände umfasst.

`archiv_oeffentliche_fragen_abgebrochen_oder_gescheitert_total` zählt Fehler und Abbrüche erst nach Beginn eines
öffentlichen Chat- oder Wissenschat-Streams. Vor dem Stream abgewiesene Fragen, insbesondere HTTP 429 bei Budget- oder
Limitgrenzen, zählen dort nicht; dafür sind die Ablehnungszähler mit ihrem festen Grund massgeblich. Diese Zähler
können dieselbe Ablehnung abbilden und dürfen nicht addiert werden.

Die Kennzahlen des Speichers sind je JVM (API und Worker getrennt), die Zähler der KI-Felder gehören dem Prozess, der
den Vorschlag bestätigt.

Der statische Abgleich `python3 tools/pruefe_kennzahlen_doku.py` prüft die Tabelle und Verweise in diesen drei
Betriebsdokumenten gegen die erkannten Java-Registrierungen. Gauge-Einheiten ohne Micrometer-`baseUnit` werden im
Prüfskript fachlich nachgeführt; sie sind nicht allein aus der Registrierung ableitbar. Neue Registrierungsformen und
Labelwerte müssen bei Änderungen zusätzlich im Code geprüft werden. Der Abgleich ersetzt keinen Abruf im Betrieb.

### Alarmvorschlag: Fehler der Webseiten-Grenzen

Vorschlag für das externe Monitoring: Alarm, wenn `increase(archiv_webseite_grenze_ausgefallen_total[5m]) > 0`.
Der Zähler meldet einen internen Fehler der Pro-Schlüssel-Prüfung; diese lässt Anfragen bewusst durch, damit ein
Limiterfehler die Webseite nicht abschaltet. Bei einem Alarm den Fehlergrund im Log prüfen und die Prüfung beheben.
Das Archiv versendet dafür keine Alarm-Mail.

### Alarmvorschlag: Nutzung des öffentlichen Chats nicht geschrieben

Vorschlag für das externe Monitoring: Alarm, wenn
`increase(archiv_oeffentlicher_chat_nutzung_schreibfehler_total[5m]) > 0`. Die Antwort bleibt bei einem Schreibfehler
fail-open, da sie bereits gestreamt sein kann; in diesem Fall ist die monatliche Budgetobergrenze nicht nachgewiesen.
Bei einem Alarm den Fehlergrund im Log prüfen und die Nutzungsbuchung wiederherstellen.

### Alarmvorschlag: Plätze des öffentlichen Chats gekürzt

Vorschlag für das externe Monitoring: Alarm, wenn `archiv_oeffentlicher_chat_plaetze_lage > 0`. Beim Wechsel steht
zusätzlich ein Fehler im Log. Bei `1` läuft der Chat weiter, je Mandant aber mit weniger gleichzeitigen Fragen; bei `2`
können Mandanten einander Plätze wegnehmen. `archiv.webseite.chat.gleichzeitig-gesamt` so erhöhen, dass es grösser ist
als die Zahl der Mandanten mit Lese-Schlüssel mal `archiv.webseite.chat.gleichzeitig-je-mandant`, oder die Zahl je
Mandant senken. Das Archiv startet in jedem Fall und versendet dafür keine Alarm-Mail.

### Alarmvorschlag: Anfragen wegen einer Grenze abgewiesen

Startwerte für das externe Monitoring; nach der betrieblichen Baseline anpassen. Für jede Zeile wird ein Alarm mit
`sum(increase(archiv_anfragelimit_abgelehnt_total{grund="<grund>"}[<fenster>])) > <anzahl>` und der angegebenen
Mindestdauer ausgelöst:

| `grund` | Fenster und Schwelle | Mindestdauer | Begründung |
| --- | --- | --- | --- |
| `PLATZMANGEL` | 5 Minuten, mehr als 0 | 1 Minute | Platzmangel früh erkennen, bevor weitere Anfragen scheitern. |
| `BUDGET` | 5 Minuten, mehr als 0 | 1 Minute | Budgetgrenzen früh prüfen, damit die Ursache vor weiteren Ablehnungen behoben werden kann. |
| `UEBERLASTET` | 5 Minuten, mehr als 0 | 2 Minuten | Anhaltende Überlastung deutet auf ein Leistungsproblem; kurze Spitzen werden toleriert. |
| `SCHLUESSELPRUEFUNG` | 5 Minuten, mehr als 10 | 5 Minuten | Einzelne gebremste Prüfungen sind erwartbar; wiederholte Häufung soll auffallen. |
| `STUNDENLIMIT` | 15 Minuten, mehr als 10 | 10 Minuten | Das Limit ist ein übliches Mengenschutzmittel; nur anhaltende Häufung alarmiert. |
| `LAEUFT` | 5 Minuten, mehr als 10 | 10 Minuten | Gleichzeitige laufende Gespräche können normal sein; dauerhaftes Wiederholen wird sichtbar. |
| `ANFRAGEN` | 5 Minuten, mehr als 20 | 10 Minuten | Übliche Anfragengrenzen lösen nicht bei einzelnen Schutzwirkungen aus. |
| `SUCHE` | 5 Minuten, mehr als 10 | 10 Minuten | Suchanfragen sind teurer; eine dauerhafte Häufung soll untersucht werden. |
| `UPLOADS` | 5 Minuten, mehr als 10 | 10 Minuten | Einzelne Upload-Ablehnungen sind erwartbar; anhaltende Häufung kann auf Fehlkonfiguration oder Missbrauch hindeuten. |
| `VERWALTUNG` | 5 Minuten, mehr als 5 | 10 Minuten | Verwaltungsaktionen sind selten; eine einzelne Ablehnung kann durch normale Parallelität entstehen. |
| `CHAT_BEWERTUNGEN` | 5 Minuten, mehr als 10 | 10 Minuten | Einzelne Ablehnungen sind erwartbare Begrenzung; anhaltende Häufung soll auffallen. |

Die festen Werte von `grund` erlauben eine Einordnung ohne weitere Dimensionen. Die Spezialzähler
`archiv_webseite_grenze_abgelehnt_total` und `archiv_lese_token_grenze_abgelehnt_total` können dieselbe Ablehnung
abbilden und dürfen nicht zum allgemeinen Zähler addiert werden.

Die Kennzahl zählt Antworten und enthält weder Mandant, Person, Adresse, Pfad noch Anfragewerte. Beim Alarm zuerst
den festen Ablehnungsgrund sowie Erreichbarkeit und Ressourcenzustand prüfen und mit erwarteter Nutzung vergleichen.
Bei Ressourcenalarmen Platz, Budget und Leistung sofort untersuchen; bei den Mengengrenzen die betroffene Grenze und
deren Fehlerursache bei anhaltender Häufung prüfen. Keine Anfrage- oder Identitätsdaten in Alarm, Dashboard oder
Nachweis übernehmen. Das Archiv versendet dafür keine Alarm-Mail.

### Alarmvorschlag: Verweigerungseintrag nicht gespeichert

Vorschlag für das externe Monitoring: Alarm, wenn
`increase(archiv_verweigerung_nicht_protokolliert_total[5m]) > 0`. Die Schwelle ist ein fehlgeschlagener Eintrag
innerhalb von fünf Minuten: Jede solche Ablehnung fehlt im Zugriffsprotokoll und ist deshalb einzeln zu melden; eine
zusätzliche Entprellung würde den Nachweisverlust verdecken. Der Zähler wird je JVM beim Start angelegt, zählt
Fehlerereignisse und hat keine Tags. Er enthält weder Mandant, Person, Adresse, Pfad noch Anfragewerte.

Bei Alarm zuerst Datenbank- und Protokollspeicher-Erreichbarkeit sowie den Zustand der API prüfen. Danach den
Protokoll-Schreibfehler beheben und mit dem vorgesehenen Betriebsnachweis sicherstellen, dass neue Verweigerungen
wieder protokolliert werden. Alarmtext und Dashboard bleiben auf Kennzahl, Zählerstand und Zeitpunkt beschränkt;
Diagnoseangaben aus Logs gehören nicht in die Alarmmeldung. Der Alarm muss über den unabhängigen
Monitoring-Alarmweg zugestellt werden; die Kennzahl richtet ihn nicht selbst ein.

## Abweichungen zwischen Spec und Code

Stand dieser Seite gegen `design.md` «Überwachung» (Spec 01) und Spec 02:

- **Manifest:** `design.md` nennt «fehlende oder ungültige Manifeste». Die Überwachung meldet nur `FEHLT`; ob ein
  vorhandenes Manifest gültig ist, prüfen Prüfwerkzeug und Prüflauf (Mail «Prüflauf … Abweichungen»).
- **Sicherung:** `design.md` nennt «das Alter des letzten Sicherungs-Exports». Der Code prüft jede Sicherungsart einzeln
  und ist ab Werk ausgeschaltet (`archiv.ueberwachung.sicherung-aktiv=false`).
- **Export:** Ein gescheiterter Jahresexport löst einen Auftragsalarm aus (Spec 02, Entscheid Fabian vom 16.12.2026); Status, Fehlerart
  und Log bleiben sichtbar.
- **Speicher-Mail:** Req 16.7 schliesst Dokumentinhalte aus; die Speicher-Mail nennt Bereich, Prozent und MiB. Es sind
  Betriebswerte ohne Bezug zu Dokumenten oder Personen, also keine Verletzung (Req 16.5 nennt Stufen und Bereich selbst).
