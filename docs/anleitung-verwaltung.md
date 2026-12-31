# Anleitung für Inhaber: Einstellungen, Benutzer und Rollen

> **Stand:** Die Benutzerverwaltung und Einstellungen sind in der App umgesetzt. Die Anleitung in der App ist die aktuelle
> Bedienhilfe; diese Datei ergänzt sie mit ausführlicheren Erläuterungen und den Themen, die nicht zur Bedienung in der App gehören.
> Betreiberwege, Notweg, Alarme und Geheimnisse bleiben hier dokumentiert.
>
> **Bedienung in der App:** Mit «Zum Inhalt springen» am Seitenanfang gelangen Sie direkt zum Hauptinhalt. «Hilfe» in der
> Kopfzeile oder `/hilfe` zeigt die für Ihre Rolle sichtbaren Abschnitte.
> Benutzer, Rollen, Einstellungen, Dokumentarten, Zugriffsprotokoll und API-Tokens stehen unter `/hilfe#verwaltung`;
> Ihr Konto und Passkeys unter `/hilfe#erste-schritte-konto` und `/hilfe#erste-schritte-passkey`.
> Die nur für Inhaber sichtbare «Chat-Auswertung» ist unter `/hilfe#chat-auswertung` beschrieben, die «Steuerübersicht»
> für Inhaber und Treuhänder mit aktiver Jahresfreigabe unter `/hilfe#steuer`. Für «Stapel» und «Wissen» gelten `/hilfe#stapel` und `/hilfe#wissen` (Wissen nur,
> wenn es für den Mandanten freigeschaltet ist). Die Ausführung und Bestätigung von Rotationen sowie tatsächliche
> Verwahrorte bleiben Betreiberaufgaben (siehe [Geheimnisse rotieren](geheimnisse-rotieren.md)).

Die Verwaltung finden Sie nur als **Inhaber** unter «Verwaltung». Alle Änderungen gelten nur für Ihren Mandanten und stehen im
Zugriffsprotokoll (`/verwaltung/protokoll`), ohne E-Mail-Adressen und Namen.

## Normaler Weg für Benutzer
Benutzer und Rollen pflegt der Inhaber in der Verwaltungsoberfläche. Den ersten Inhaber eines neuen Mandanten lädt der
Betreiber mit `archiv mandant inhaber-einladen` ein; Keycloak verschickt den einmaligen Link, ohne dass Passwort oder Link
im Terminal erscheinen. Der Betreiber kann mit `archiv benutzer abgleichen <code> [--pruefen]` bestehende Zugänge prüfen
und sie bei Bedarf in das Benutzerverzeichnis übernehmen, ohne Keycloak zu ändern. Beim Mandantenabbau deaktiviert
`archiv mandant benutzer-sperren <code>` die Zugänge und beendet deren Sitzungen; nach 30 Tagen löscht ein erneuter Aufruf
die Keycloak-Benutzer.

## Benutzer einladen
1. «Benutzer» → «Person einladen». Benutzername (nur `a–z`, `0–9`, `.`, `_`, `-`), E-Mail, Vorname, Nachname und **Rolle** wählen.
2. Sie bestätigen mit Passwort und TOTP (frische Anmeldung, höchstens 5 Minuten alt).
3. Die Person erhält eine E-Mail von «UriNet Archiv» mit einem einmaligen Link. Seine Gültigkeit entspricht der beim
   Versand verwendeten Dauer. Darüber bestätigt sie die E-Mail-Adresse, setzt ein Passwort und richtet TOTP ein.
   **Sie sehen weder Passwort noch Link.**
4. Liste und Detail zeigen «Letzter Einladungsversand» sowie «Einladung läuft ab» mit Datum und Status «Abgelaufen»
   oder «Nicht abgelaufen». Bei älteren Einladungen ohne gespeicherte Ablaufgrenze steht «Ablauf nicht bekannt».
   Erst nach erfolgreichem Versand werden Versandzeit und Ablaufgrenze aktualisiert; bei einem Fehler bleibt der
   bisherige Stand bestehen. Ist der Link abgelaufen oder verloren: «Einladung erneut senden» (höchstens 3 Mal in
   24 Stunden).

## Rollen und was sie dürfen
Sie vergeben **Rollen**, keine einzelnen Rechte. Unter «Rechte» sehen Sie je Person, was sie darf («Dokumente lesen»,
«erfassen», «bestätigen», «verwalten»); die Übersicht stammt direkt aus der Rechtematrix.
- `inhaber`: alles im Mandanten. `mitarbeiter`: erfassen, nur `NORMAL` und eigene `PERSONAL`-Dokumente lesen.
  `treuhaender`: nur lesen. `geschaeftsstelle`: nur im Mandanten `vhf-gsk`.
- Sie ändern nie Ihre **eigene** Rolle, und es muss immer **mindestens ein aktiver Inhaber** bleiben. Bei zwei Inhabern bestätigt der
  zweite die Vergabe der Rolle `inhaber`.
- Eine Rollenänderung gilt spätestens nach 5 Minuten; die Person meldet sich bei Bedarf neu an.

## Sperren, Austritt, Zugang zurücksetzen
- **Sperren** (vorübergehend, z. B. verlorenes Gerät): sofort, die laufenden Sitzungen enden. «Entsperren» hebt es auf.
- **Deaktivieren** (Person scheidet aus): wie Sperren, aber als Austritt; ihre Dokumente und Einträge bleiben. «Reaktivieren» lädt
  die Person neu ein.
- **Zugang zurücksetzen** (Passwort oder TOTP-Gerät verloren): Die Person erhält einen neuen Link und richtet Passwort und TOTP
  neu ein. Ein «Passwort vergessen» gibt es nicht.
- **E-Mail-Adresse ändern:** nur durch Sie; die neue Adresse muss bestätigt werden, die alte erhält eine Mitteilung.
- **Löschen:** erst 30 Tage nach dem Deaktivieren, mit Begründung. Es entfernt E-Mail, Namen und Zugangsdaten aus dem Anmeldesystem;
  Protokoll und Zuordnung der Kennung bleiben (Aufbewahrungspflicht). Vorschau und Eingabe des Benutzernamens vorher.
- API-Tokens und Webseiten-Schlüssel bleiben gültig; prüfen Sie «API-Tokens» beim Austritt.

## Verlorenes oder gestohlenes Gerät
Mitarbeitende melden den Verlust sofort der Inhaberin oder dem Inhaber ihres Mandanten. Der Inhaber sperrt das Benutzerkonto;
dadurch enden die laufenden Sitzungen. Die Sperre löscht **keine Daten auf dem Gerät**. Dort können noch nicht hochgeladene
Aufnahmen der Handy-Erfassung und zwischengespeicherte Browserinhalte liegen. Für das Archiv sind nicht hochgeladene Aufnahmen
verloren; sie lassen sich dort nicht wiederherstellen.

Auch Abmelden löscht nicht automatisch alle Gerätedaten: Wartende Aufnahmen bleiben auf dem Gerät, wenn beim Abmelden
«Behalten» gewählt wird. Zwischengespeicherte Browserinhalte können nach dem Abmelden weiterhin vorhanden sein.

Für die Handy-Erfassung ist eine Gerätesperre (z. B. PIN, Passwort oder Biometrie) Voraussetzung. Erfassen Sie Dokumente nur
auf Ihrem eigenen, gesperrten Gerät; bis zum Upload liegen Original und Arbeitsfassung darauf.

**So gehen Sie vor:**
1. **Sofort «Sperren».** Damit kommt niemand mehr mit diesem Konto ins Archiv, auch nicht mit einem Passkey auf dem Gerät.
2. **E-Mail sichern.** Der Link für den neuen Zugang geht an die E-Mail-Adresse der Person. War das Postfach auf dem Gerät
   eingerichtet, sichert die Person zuerst ihr E-Mail-Konto (Passwort ändern, Gerät dort abmelden).
3. **«Zugang zurücksetzen».** Führen Sie die Aktion direkt beim gesperrten Konto aus; vorheriges Entsperren ist nicht nötig.
   Die Sperre bleibt bestehen, bis alle bisherigen Anmeldewege entfernt sind. Das Zurücksetzen beendet alle Sitzungen und
   entfernt Passkeys und eine verknüpfte Google-Anmeldung; die Person richtet Passwort und TOTP über den neuen Link ein.
4. **«API-Tokens» prüfen.** Tokens bleiben beim Sperren und Zurücksetzen gültig. Lag eines auf dem Gerät, widerrufen Sie es.

Den **letzten aktiven Inhaber** kann die App nicht sperren, und niemand setzt den eigenen Zugang selbst zurück. Betrifft der Verlust
diese Person, wenden Sie sich sofort an den Betreiber.

## Einstellungen ändern
«Einstellungen» zeigt Gruppen mit **Grenzen**, **Standardwert** und «wirksam ab». Mit «Änderungen prüfen» sehen Sie vor dem
Speichern, was geschieht (z. B. «N Fragen werden gelöscht»). Riskante Änderungen (kürzere Aufbewahrung, Geschäftsjahr-Ende,
hohes Budget) verlangen eine Bestätigung. «Auf Standard setzen» übernimmt den Standardwert. Der Verlauf zeigt jede Version
mit Vergleich; mit «Frühere Version vormerken» übernehmen Sie deren Einstellungen als Entwurf. Prüfen und bestätigen Sie die
Auswirkungen, bevor Sie den Entwurf speichern. Ändert jemand gleichzeitig, meldet die App «Die Daten haben sich geändert».
Nicht hier änderbar: Alarm-Empfänger, Budget des öffentlichen Chats, Modelle, Limits und Geheimnisse (Betreiber).

## Wenn etwas nicht geht
| Meldung | Bedeutung |
| --- | --- |
| «Bitte erneut anmelden» | Die letzte Anmeldung ist zu alt; nach Passwort und TOTP läuft die Aktion einmal erneut. |
| «Letzter Inhaber» | Es muss ein aktiver Inhaber bleiben. |
| «Zu viele Anfragen» | Grenze erreicht (z. B. 10 Einladungen je Stunde); später wieder. |
| «Anmeldedienst nicht erreichbar» | Keycloak antwortet nicht; Dokumente und Einstellungen funktionieren weiter. Später erneut versuchen. |

## Für den Betreiber

### Öffentlicher Chat auf der Webseite
Auf einer WordPress-Seite mit eingebautem Archiv-Chat erscheint das Feld «Frage zum Archiv» und die Schaltfläche
«Fragen». Besuchende können eine Frage mit höchstens 500 Zeichen eingeben. Verfügbare Dokumentquellen erscheinen als
Links. Der öffentliche Chat hat keine Modusauswahl. Im angemeldeten Chat der App wählen Sie für ein neues Gespräch
«Archiv durchsuchen» oder «Wissen befragen».

### Öffentlicher Wissenschat
Der öffentliche Wissenschat ist je Mandant über `archiv.mandant.<code>.oeffentlich.wissenschat` geschaltet; `<code>` ist ein
Platzhalter für den Mandantencode. Der Standard ist ausgeschaltet. Der Schalter ersetzt weder die Webseitenfreigabe der
einzelnen Wissensseite noch die Quellenbedingungen aus Spec 04, Requirement 21.6.
Er wirkt nur, wenn Wissen für den Mandanten freigeschaltet ist (nächster Abschnitt).

### Wissen freischalten
Der Bereich Wissen ist eine Zusatzleistung und je Mandant ein- oder ausgeschaltet; ein neuer Mandant hat ihn nicht.
Geschaltet wird nur mit dem Admin-Kommando `mandant wissen <code> [ein|aus]` (Aufruf, Wirkung und Exit-Codes im README
unter [«Wissen je Mandant freischalten»](../README.md#wissen-je-mandant-freischalten)); der Inhaber kann es in der App
nicht selbst einschalten. Ausgeschaltet sieht der Mandant den Bereich nicht, und die Wissensbasis verursacht keine
KI-Kosten; gelöscht wird nichts. Die Änderung wirkt nach spätestens 60 Sekunden, auch in einer offenen App ohne
Seitenwechsel; fragt die App vorher eine gesperrte Funktion an, sofort.

### Normaler Weg: Admin-Kommando

Für Go-Vorbereitungen sind auch das lesende Kommando
[«Mandantenbereitschaft prüfen»](betrieb/mandant-pruefen.md) (PR #1357) und der
[lesende Realm-Abgleich](betrieb/realm-abgleich.md) (PR #1361) dokumentiert.
Beide ersetzen keine Betriebsabnahme.

Die Kommandos laufen im Wegwerf-Container des Dienstes `api` ohne Eigentümerzugriff wie im README unter
«Admin-Kommandos auf der VPS» beschrieben, nie als zweite JVM in einem laufenden Dienst. Mandantenanlage und -abbau
brauchen Eigentümerrechte und laufen stattdessen im Dienst `migration`. Jeder Aufruf steht im Protokoll als
`betreiber:<name>` (`--wer`). Aufruf und Platzhalter stehen im README unter
[«Benutzerverwaltung: normaler Weg»](../README.md#benutzerverwaltung-normaler-weg); hier die Bedeutung:

### Datenbankmigration und Eigentümerzugang
Der Dienst `migration` im Produktions-Compose verwendet dasselbe Artefakt wie API und Worker und führt
`archiv datenbank migrieren` aus. Er migriert `public` sowie alle aktiven Mandantenschemas. API und Worker hängen von
seinem erfolgreichen Abschluss ab (`depends_on: service_completed_successfully`); bei Fehler oder Abbruch bleiben beide
gestoppt. Danach prüfen sie vor ihrer Readiness sämtliche Changesets des Artefakts, führen aber keine Migration aus.
Der Migrationsdienst und die Laufzeitdienste verwenden je ihre erforderlichen Secret-Dateien; vertrauliche Werte stehen
nicht in Compose-Umgebungsvariablen.

Für den Deploy-Ablauf: Datenbank gesund abwarten, Migrationsdienst mit dem neuen Artefakt erfolgreich beenden lassen,
danach API und Worker starten und deren Readiness prüfen. Bei fehlgeschlagener Migration den Deploy abbrechen; API und
Worker dürfen nicht gestartet werden. Der bisherige API-Container muss vor dem Migrationslauf angehalten sein; sonst
laufen alter API-Prozess und Migration gleichzeitig. Im laufenden API-Container darf
`/run/secrets/archiv_db_owner` nicht vorhanden sein. Nach erfolgreicher Migration normalen Anwendungsablauf und
vollständigen Changeset-Stand des Images prüfen. Vorhandenen Stack beibehalten und keine manuelle Rückmigration ausführen.

Die isolierten Compose-Stacks für Messung, Restore-Test und Restore-Probe setzen ausdrücklich
`ARCHIV_DB_MIGRATION_SEPARAT=false`: Dort darf die API die jeweilige Test- oder wiederhergestellte Datenbank vor der
Readiness selbst migrieren. Diese Ausnahme gilt nicht für den Produktions-Stack.

Benötigte GitHub-Secrets: `ARCHIV_DB_OWNER`, `ARCHIV_DB_APP`, `S3_APP_ZUGANG_ID`,
`S3_APP_ZUGANG_GEHEIMNIS`, `INFOMANIAK_AI_TOKEN` und `ARCHIV_MANIFEST_KEY`; die Compose-Dateien heissen
`archiv_db_owner`, `archiv_db_app`, `s3_app_zugang_id`, `s3_app_zugang_geheimnis`, `infomaniak_ai_token` und
`archiv_manifest_key`. Nur der Migrationsdienst erhält `ARCHIV_DB_OWNER` beziehungsweise `archiv_db_owner`; API und
Worker erhalten als Datenbankzugang nur `archiv_db_app`. Nur Datenbankmigration, Mandantenanlage und Mandantenabbau benötigen die Eigentümerverbindung und verwenden den
kurzlebigen Migrationsdienst. Alle in der Tabelle genannten Kommandos laufen im Dienst `api` ohne
Eigentümerzugriff; nie eine zweite JVM im laufenden API-/Worker-Container starten.

| Kommando | Wirkung |
| --- | --- |
| `mandant inhaber-einladen <code> --benutzer <name> --email <adresse> --vorname <v> --nachname <n> --wer <betreiber>` | Legt den ersten Inhaber des Mandanten über das Dienstkonto an; Keycloak versendet den Einmal-Link. Passwort und Link erscheinen nie im Terminal. `mandant anlegen` legt keine Benutzer an. |
| `benutzer abgleichen <code> [--pruefen] [--json]` | Liest die Benutzer des Mandanten in Keycloak und gibt Abweichungen aus. Ohne `--pruefen` schreibt es die fehlenden Zeilen ins Benutzerverzeichnis (Übernahme); mit `--pruefen` ändert es nichts. Keycloak ändert es nie. |
| `benutzer inhaber-uebernehmen <code> --benutzer <uuid> --wer <uuid> [--ausfuehren]` | Dokumentiert eine bereits bestehende Inhaberrolle einmalig als Betreibervorgang mit Anlass `UEBERNAHME`; Keycloak bleibt unverändert. Ohne `--ausfuehren` nur prüfen. `--wer` ist eine geschützte, stabile pseudonyme Betreiberkennung, kein Name. |
| `mandant benutzer-sperren <code> [--json]` | Mandantenabbau: deaktiviert alle Keycloak-Benutzer des Mandanten und beendet ihre Sitzungen; ab 30 Tagen nach der Deaktivierung löscht ein erneuter Aufruf die Keycloak-Benutzer. Zugriffsprotokoll und Benutzerverzeichnis bleiben bis zum Mandantenabbau. |
| `mandant wissen <code> [ein\|aus]` | Schaltet den Bereich Wissen für den Mandanten ein oder aus; ohne `ein`/`aus` nur den Zustand ausgeben. Protokolliert als Betreiber ohne `--wer` (Aktion `WISSEN_FREIGESCHALTET` bzw. `WISSEN_ABGESCHALTET`). Löscht nichts. |

Exit-Codes von `benutzer abgleichen`: 0 keine Abweichung, 1 mindestens eine Abweichung, 2 falscher Aufruf, 3 technischer Fehler.
Abweichungscodes: `MEHRERE_ROLLEN` (keine oder mehrere Archiv-Rollen), `KEIN_MANDANT`, `MEHRERE_MANDANTEN` (Attribut `mandant`
fehlt oder ist mehrwertig), `FREMDE_ROLLE` (Rolle ausserhalb der vier), `BENUTZER_FEHLT`, `ROLLE_OHNE_VORGANG`, `VORGANG_OFFEN`.
**[offen:** Die genaue Bedeutung von `ROLLE_OHNE_VORGANG`, `BENUTZER_FEHLT` und `VORGANG_OFFEN` und das Vorgehen je Code
legt die Spec nicht fest; im Verwaltungsprotokoll und in Keycloak prüfen.**]** Die Migration der heutigen Benutzer
(`archiv benutzer abgleichen urinet --pruefen`, danach ohne `--pruefen`) ist Aufgabe 21.2 und liegt beim Betreiber;
das Ergebnis wird als geschützter Betriebsnachweis ausserhalb des Repositorys festgehalten.
Ein nicht ausgeführter [Entwurf für Vorbereitung, Prüflauf und Rückfall](benutzer-migration-entwurf.md) unterstützt
den Betreiber bei 21.2; er ersetzt weder die Freigabe noch den manuellen Betriebsnachweis.

Vor der Migration eines bestehenden Inhabers ohne dokumentierten Rollenvorgang meldet der Abgleich
`ROLLE_OHNE_VORGANG`. Der Betreiber prüft die Mandantenzugehörigkeit und Inhaberrolle geschützt, führt das neue
Kommando zuerst ohne, nach Prüfung mit `--ausfuehren` aus und wiederholt danach den Abgleich. `GEPLANT` bedeutet
Trockenlauf, `DOKUMENTIERT` einen abgeschlossenen Vorgang und `BEREITS_DOKUMENTIERT` eine idempotente Wiederholung.
Das Kommando akzeptiert nur eine Person mit genau der Archiv-Rolle `inhaber` im angegebenen Mandanten; es ändert
weder Rolle noch Zugang. Es schreibt pro erfolgreichem Vorgang Absicht und Abschluss, ohne Name oder Adresse.
Exit-Codes: 0 erfolgreich, 1 fachlicher Fehler, 2 falscher Aufruf, 3 technischer Fehler oder Identitätsdienstfehler.
Die Zuordnung der pseudonymen Betreiberkennung zur verantwortlichen Person wird ausserhalb des Repositorys geschützt
verwahrt. Die eigentliche Verzeichnisübernahme und ihre Betriebsabnahme bleiben bei 21.2 [Fabian].

Bei einem Abbruch des Betreibervorgangs können Absicht oder ein Abschluss `UNKLAR` bestehen bleiben. Vor einer
Wiederholung den Vorgang und die Mandantensperre geschützt prüfen und unklare Vorgänge durch den Betreiber klären;
nicht von einer sicheren automatischen Wiederholung ausgehen. Eine `UNKLAR`-Sperre wird nie automatisch freigegeben.

#### Unklaren Verwaltungsvorgang prüfen und klären

Ein Eintrag `UNKLAR` hält alle Verwaltungsaktionen des Mandanten gesperrt, bis ein Betreiber den konkreten Vorgang
geprüft und geklärt hat. Die Prüfung ist lesend:

```text
archiv verwaltung vorgang pruefen --mandant <code>
```

Die Ausgabe nennt Vorgangs-ID, Phase, Art, Ziel-Kennung und Alter, aber keine Namen oder E-Mail-Adressen. Prüfen Sie
anschliessend im Verwaltungsprotokoll die Absicht und den letzten protokollierten Abschluss für genau diese ID.
`rolle=UNBEKANNT` bedeutet, dass für den Vorgang keine gültige Zielrolle gespeichert ist.
Lesen Sie das Ziel in Keycloak nur lesend und vergewissern Sie sich, dass es zum angegebenen Mandanten und zum
protokollierten Vorgang gehört. Für `ANLEGEN` muss das Ziel bei `abgeschlossen` vorhanden und bei `verworfen` nicht
vorhanden sein. Für `LOESCHEN` muss es bei `abgeschlossen` fehlen und bei `verworfen` vorhanden sein. Ein vorhandener
Benutzer eines anderen Mandanten gilt nicht als fehlendes Ziel; in diesem Fall wird das Klären abgelehnt. Bei anderen
Vorgangsarten, etwa `ANTRAG`, lässt sich die Wirkung nicht allein aus der Existenz des Keycloak-Benutzers ableiten.
Das Kommando lehnt solche Fälle sowie widersprüchliche Zustände ab; prüfen Sie sie anhand des Protokolls und in
Keycloak manuell und lassen Sie die Sperre bestehen. Ist Keycloak nicht erreichbar oder der Zustand nicht eindeutig,
brechen Sie ab und lassen Sie die Sperre bestehen.

Bei `ANLEGEN` mit Entscheid `abgeschlossen` gilt die Ausnahme für eine Inhaberrolle nur, wenn der offene
Vier-Augen-Antrag bereits angelegt ist. Ist der Prozess vor dem Anlegen des Antrags abgestürzt, greift die Ausnahme
nicht: Ohne nachweisbare Zielrolle bleibt die Klärung bei der manuellen Prüfung und die Sperre bestehen (fail-closed).
Ohne Antrag prüft das Kommando die Zielrolle zusätzlich in Keycloak; diese Zustandsabfrage verursacht einen
zusätzlichen Realm-GET.

Nach der Prüfung lösen Sie nur diesen Vorgang auf:

```text
archiv verwaltung vorgang klaeren --mandant <code> --vorgang-id <id> \
  --entscheid <abgeschlossen|verworfen> --grund <SICHERHEIT|AUSTRITT|RECHTEAENDERUNG|KORREKTUR|SONSTIGES>
```

`--grund` akzeptiert nur die bestehenden festen Protokollkategorien, keinen Freitext. Das Kommando prüft die Phase
erneut, liest den Keycloak-Zustand ohne ihn zu ändern und schreibt Entscheid und Sperrfreigabe atomar ins
append-only Verwaltungsprotokoll. Eine Wiederholung desselben bereits abgeschlossenen Entscheids ist idempotent;
konkurrierende Aufrufe und ein Gegenentscheid werden abgelehnt. Eine unbekannte Vorgangs-ID, ein anderer Mandant oder
eine Phase ausser `UNKLAR` wird abgelehnt. Die Sperre wird durch keinen Worker-Lauf und keinen Abgleich automatisch
aufgehoben. Das Kommando nimmt keine ausführende Betreiberkennung entgegen; das Protokoll enthält darum keine
personenbezogene Kennung für diesen Aufruf.

Auch deaktivierte oder noch nicht aktivierte Benutzer mit der bestehenden Inhaberrolle können dokumentiert werden;
das Kommando aktiviert keinen Zugang.

### Notweg: Benutzer per `kcadm.sh`
Nur wenn das Dienstkonto oder der Mailversand von Keycloak nicht bereit ist (zum Beispiel bei einem Ausfall von Keycloak oder
einem fehlenden Dienstkonto-Secret), legt der Betreiber Benutzer und Rollen mit `kcadm.sh` an: README,
[«Notfallweg: Benutzer in Keycloak per kcadm.sh anlegen»](../README.md#notfallweg-benutzer-in-keycloak-per-kcadmsh-anlegen).
Das ist nicht der normale Weg; Benutzer, die so entstehen, nimmt `benutzer abgleichen` danach ins Benutzerverzeichnis auf.
Bei «Anmeldedienst nicht erreichbar» in der Verwaltung funktionieren Dokumente und Einstellungen weiter; die Verwaltung der
Benutzer wartet, bis Keycloak wieder antwortet.

### Alarme der Benutzerverwaltung
Die Mails «Alarm der Benutzerverwaltung» und «Abweichung in der Benutzerverwaltung» und ihre Schwellen stehen in
[alarme.md](alarme.md). Die Mail nennt nur Aktion, Anzahl, Zeit und IDs.

### Geheimnisse
`NAMENSSPERRE_SALZ`, `KEYCLOAK_VERWALTUNG_SECRET`, `KEYCLOAK_SMTP_PASSWORT` und die übrigen Geheimnisse wechselt nur der Betreiber,
nach [Geheimnisse rotieren](geheimnisse-rotieren.md). **Datenschlüssel und Salz der Namenssperre nie ungeplant wechseln.**

Die drei Secrets der Benutzerverwaltung sind auf Stufe A eingerichtet; der Dienstkonto-Zugriff und der Keycloak-Mailversand
wurden geprüft. Das ist kein Nachweis einer Rotation oder der geschützten Offline-Verwahrung. Die Passkey-Realm-Vorlage und
die separate, nur lesende Ereignis-Probe sind in der [Keycloak-Betriebsanleitung](../deploy/infomaniak/keycloak/README.md)
dokumentiert. Die Hilfsdateien liegen auf Stufe A unter `/opt/archiv-werkzeuge`; Zugangsdaten und konkrete Betriebsadressen
gehören nicht in diese Anleitung.
