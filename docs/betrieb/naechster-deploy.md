# Nächster Deploy: Änderungen und Prüfpunkte

## Vergleichsstand

Letzter erfolgreicher Lauf «Infomaniak Deploy»: 27.12.2026, Lauf
[52082334731](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/52082334731),
Commit `0e64706c35a4e9a4baf91e311390420de8e00fe8`. Verglichen wird dieser Commit mit
`origin/main` auf `e151ddc477d088048aaadd5f8c5994707a652888` (28.12.2026). Es wurde
weder ein Deploy noch eine Verbindung zum Zielsystem ausgeführt.

## Datenbankänderungen

Die folgenden neun Liquibase-Changesets kommen seit dem Vergleichsstand hinzu. Public-Changesets
werden einmal, Mandanten-Changesets je Mandantenschema angewendet.

| Schema / Changeset | Änderung | Rückweg und Datenbedingung | Sperrhinweis |
|---|---|---|---|
| public `250-chat-budget-tageskontingent` | Tagesdatum und Tagesverbrauch im Budgetregister | Spalten und Check-Constraint werden entfernt; gespeicherte Tageswerte gehen verloren. | DDL und Constraint auf `public.mandant_budget`; Dauer nicht gemessen. |
| public `251-chat-budget-plaetze` | Tabelle für laufende Fragen und Budgetreservierungen | Tabelle und Reservierungen werden entfernt. Keine laufenden Fragen zurücklassen. | Neue Tabelle und Index; keine Bestandsdaten zu scannen. Dauer nicht gemessen. |
| public `253-mandant-abbau-schutz` | Schützt Abbauangaben im Mandantenregister vor Änderung oder Löschung | Nur möglich, wenn keine Abbau-, Deaktivierungs- oder Exportbestätigungsangaben gespeichert sind. | Trigger-DDL auf `public.mandant`; Dauer nicht gemessen. |
| Mandant `254-klassifizierung-ohne-ergebnis` | Erlaubt `OHNE_ERGEBNIS` als Status einer Klassifizierungssperre | Wird verweigert, solange dieser Status gespeichert ist. | Check-Constraint auf `klassifizierung_sperre`; Bestandsprüfung, Dauer nicht gemessen. |
| Mandant `255-chat-budget-alarm-schluessel` | Erweitert das Muster zulässiger Alarmschlüssel | Löscht zuerst `chat_budget:`-Alarme und stellt danach das engere Muster wieder her. | Check-Constraint auf `alarm`; Bestandsprüfung, Dauer nicht gemessen. |
| Mandant `256-lokaler-vorschlag-zeit` | Zeitstempel des lokalen Vorschlags und View für Klassifizierungsversuche | Wird verweigert, solange ein Zeitstempel eines lokalen Vorschlags gespeichert ist. | Check-Constraint auf `dokument`; Bestandsprüfung, Dauer nicht gemessen. |
| Mandant `258-protokoll-bearbeiter-index` | Partieller Index auf Bearbeiter und Zeit im Zugriffsprotokoll | Index wird entfernt. | Nicht-«concurrent»-Indexbau auf `zugriff_protokoll`; Schreibblockade während des Indexbaus, Dauer nicht gemessen. |
| Mandant `260-klassifizierung-abholungsgrenze` | Ereignistabelle und Indizes für die Abholungsdrossel | Wird verweigert, solange Abholereignisse der letzten Minute vorliegen; danach Tabelle und Ereignisse entfernt. | Neue Tabelle und Indizes ohne Bestandsdaten; Dauer nicht gemessen. |
| Mandant `263-prueflauf-ergebnis-schutz` | Schützt abgeschlossene Prüfläufe und macht Abweichungen append-only | Wird verweigert, solange Prüfläufe oder Abweichungen gespeichert sind. | Trigger-DDL auf `prueflauf` und `prueflauf_abweichung`; Dauer nicht gemessen. |

Die einzelnen Rollback-SQLs stehen in
[`db/public/changesets`](../../backend/src/main/resources/db/public/changesets/) und
[`db/mandant/changesets`](../../backend/src/main/resources/db/mandant/changesets/).
Ein Image-Rollback führt keinen Liquibase-Rollback aus und setzt weder Schema noch Daten zurück
(siehe [Deploy und Rollback](./deploy-rollback.md)). Ein Schema-Rückbau ist nur nach Prüfung der
jeweiligen Datenbedingung zulässig; ein Datenbank-Restore ist ein separates Verfahren.

**Sperrdauer:** Die Changesets geben keine Dauer an; es gibt dafür keine Messung am tatsächlichen
Bestand. Liquibase hält während der Ausführung den Changelog-Lock; die DDL benötigt zusätzlich
Sperren auf den genannten Tabellen. Besonders `254`–`256` prüfen vorhandene Zeilen und `258` baut
einen Index auf dem bestehenden Zugriffsprotokoll. Deren Laufzeit und mögliche Schreibblockade
hängen unter anderem von Tabellenumfang und Last ab. Ein Zeitfenster und eine Laufzeitprognose
bleiben offen, bis diese Schritte mit repräsentativer Datenmenge gemessen sind.

## Einstellungen, Secrets und Images

Neue oder geänderte produktive Konfigurationsschlüssel in `application.properties`:

- Öffentlicher Chat: `archiv.webseite.chat.gleichzeitig-je-mandant`,
  `archiv.webseite.chat.gleichzeitig-gesamt` (4 → 8), `archiv.webseite.chat.plaetze-takt`,
  `archiv.webseite.chat.durchgang-zeitgrenze`, `archiv.webseite.chat.tagesbudget-anteil` und
  `archiv.webseite.chat.reservierung-tokens`.
- Lese-Token: `archiv.api-token.lesen.verweigerungen-je-sekunde`,
  `archiv.api-token.lesen.verweigerungen-spitze` und
  `archiv.api-token.lesen.stream-zeitlimit` (15 → 60 Minuten).
- Lokale Klassifizierung: `archiv.klassifizierung.intervall`,
  `archiv.klassifizierung.abholungen-pro-minute` und
  `archiv.klassifizierung.arbeitsverzeichnis`.
- QR-Nachtrag: `archiv.qr-empfaenger.arbeitsverzeichnis`.
- Für das gepackte Mac-Werkzeug neu ist das Profil `werkzeug` mit `archiv.rolle`,
  `archiv.db.url-pflicht`, `archiv.arbeit.verzeichnis`,
  `archiv.klassifizierung.arbeitsverzeichnis`, `quarkus.http.host-enabled`,
  `quarkus.oidc.tenant-enabled`, `quarkus.scheduler.enabled`,
  `quarkus.datasource.devservices.enabled`, `archiv.ki.basis-url`,
  `archiv.ki.chat-modell`, `archiv.ki.erfassung-modell`,
  `archiv.ki.embedding-stub`, `archiv.ki.reranker-stub` und `archiv.ki.reranker-url`.
  Die Datenbankadresse und Zugangsdaten kommen lokal aus einer geschützten
  SmallRye-Konfigurationsquelle; keine davon gehört in die Produktivdatenbank.

Für das Profil `werkzeug` ist eine lokale PostgreSQL-Datenbank vorgeschrieben; die
SmallRye-Konfiguration ist ein Verzeichnis mit Einzeldateien, Verzeichnisrechte 700 und
Dateirechte 600. Sie enthält lokale Datenbank- und Liquibase-Zugangsdaten. Das Token des
Klassifizierungswerkzeugs gehört in den macOS-Schlüsselbund oder ersatzweise in eine Datei mit
Rechten 600, nicht in Argumente oder Umgebungsvariablen. Siehe
[Mac-Anleitung](./lokale-vorschlaege-mac.md).

Im Repo-Diff sind keine neuen oder geänderten Produktions-Secret-Namen oder Secret-Referenzen in
der Compose-Datei enthalten. Secret-Werte und der Bestand der GitHub-Secrets wurden nicht geprüft.
Test- und Lokalprofiländerungen (unter anderem der Testport und Loopback-Adressen) sind keine
Produktionswerte.

Das Keycloak-Basisimage wechselt von `26.8.4-1` auf `26.8.4-2` mit neuem Digest; Dev Services
verwenden ebenfalls `26.8.4-2`. PostgreSQL- und SFTP-Image-Referenzen sowie die Produktions-
Compose-Datei sind in diesem Vergleich unverändert. API- und Werkzeugdienst-Images werden aus
dem neuen Quellstand gebaut; ihre Image-Namen oder Compose-Ressourcen wurden nicht geändert.
Nur für Entwicklung und Tests änderte sich der MinIO-Digest in `backend/compose-devservices.yml`
und der Restore-Test-Compose; das OCRmyPDF-Image der Golden-Lauf-Spike wechselte von `17.13.0` auf
`17.15.1`. Diese beiden Änderungen betreffen keine Produktions-Images. Die API-Abhängigkeit ZXing
wechselt von `3.5.4` auf `3.6.0`.

## Neue Grenzen, Kennzahlen und Alarme

- Öffentlicher Chat: höchstens 3 gleichzeitige Fragen je Mandant, insgesamt 8 Plätze; Neuberechnung
  jede Minute. Pro Durchgang gilt eine Zeitgrenze von 25 Sekunden. Das Tagesbudget beträgt
  standardmässig rund ein Dreissigstel des Monatsbudgets; je laufender Frage werden 15'000 Tokens
  reserviert. Bei Platzmangel oder Budgetgrenzen können Fragen abgewiesen werden. Die Aufteilung
  kann gekürzt werden, wenn die Mandanten nicht in die Gesamtgrenze passen.
- Lese-Token: Verweigerungen werden je Token mit 0.1/s und einer Spitze von 10 gedrosselt; die
  streambezogene Zeitgrenze steigt auf 60 Minuten.
- Lokale Klassifizierung: höchstens 6 Abholungen pro Minute je Token; höchstens fünf offene
  Klassifizierungssperren gleichzeitig, je höchstens zehn Minuten.
- Neue Kennzahlen umfassen `archiv_oeffentlicher_chat_plaetze_lage`,
  `archiv_oeffentliche_fragen_abgebrochen_oder_gescheitert_total`,
  `archiv_lese_token_grenze_abgelehnt_total`,
  `archiv_lese_token_verweigerungsgrenze_abgelehnt_total` und
  `archiv_klassifizierung_grenze_erreicht_total`. Für lokale Vorschläge kommen Kennzahlen zu
  Wartestand, fehlgeschlagenen Versuchen, Wartezeit, Vorschlägen und Korrekturquote hinzu.
- Neu dokumentierte Alarmfälle sind ein erschöpftes Tagesbudget des öffentlichen Chats und
  bereitgestellte lokale Klassifizierungen, die länger als 24 Stunden warten. Alarm- und
  Kennzahlendetails stehen in [`docs/alarme.md`](../alarme.md).

## Verhalten für Benutzerinnen und Benutzer

- Der Eingangskorb zeigt den Wartezustand für lokale Klassifizierung. Ein Inhaber kann für
  geeignete Dokumente einen Online-Vorschlag anfordern; der lokale Vorschlag wird dadurch nicht
  automatisch bestätigt.
- Das Mac-Werkzeug kann bereitgestellte Dokumente mit dem Scope `klassifizieren` abholen, lokal
  klassifizieren und den Vorschlag ans Archiv zurückschreiben. Es überträgt kein Original und
  setzt eine Version voraus, die zum Archiv passt.
- Der öffentliche Chat teilt Plätze fairer zwischen Mandanten und kann bei erschöpftem Budget,
  fehlendem Platz oder nach der Zeitgrenze eine Antwort ablehnen bzw. abbrechen.
- Upload-Wiederaufnahme vermeidet eine doppelte S3-Version. Die Inhaber-Verwaltung kann den Zugang
  auch für gesperrte Konten zurücksetzen; der Kompensationsschritt wird sichtbar angezeigt.
- Das Kommando `archiv qr-empfaenger nachtragen <mandant>` kann fehlende QR-Zahlungsempfänger aus
  gespeicherten PDF/A-Dateien ergänzen. Es ist kein allgemeiner Deploy-Schritt: nur bei bekanntem
  Nachtragsbedarf je Mandant ausführen. Voraussetzungen, Laufverhalten und Ausgabe sind in
  [QR-Empfänger nachtragen](./qr-empfaenger-nachtragen.md) beschrieben.

## Prüfpunkte vor und nach dem Deploy

**Vorher**

1. Für den gewählten Release-Commit CI und den vorgesehenen Deploy-Nachweis prüfen. Die Tabelle
   oben mit dem aktuellen Changeset-Stand abgleichen.
2. Keine manuelle SQL-Änderung und keine Secret-Rotation ist aus dem Repo-Diff erforderlich.
   Änderungen laufen über die normale Liquibase-Migration vor dem Start der neuen API.
3. Vor dem Wartungsfenster die offene Sperrdauerfrage klären: insbesondere Indexbau `258` und
   Constraint-Prüfungen `254`–`256` mit repräsentativem Umfang vorproben. Laufzeiten hier nicht
   schätzen.
4. Falls das Mac-Werkzeug eingesetzt werden soll: Token-Scope `klassifizieren` je Mandant
   vorbereiten und sicherstellen, dass dessen Konfiguration eine lokale Datenbank, ein lokales
   Arbeitsverzeichnis und LM Studio auf dem eigenen Gerät verwendet. Keine Verbindung zur
   Produktivdatenbank konfigurieren.

**Nachher**

1. Den Erfolg des Migration-Dienstes und den API-Start prüfen; bei einem Fehler die
   Migrationsdiagnose nach [Deploy und Rollback](./deploy-rollback.md) sichern, bevor ein weiterer
   Lauf sie überschreibt.
2. Readiness und die fachlich betroffenen Funktionen prüfen: Eingangskorb, lokale
   Klassifizierung/Online-Vorschlag, öffentlicher Chat sowie Benutzerzugang zurücksetzen. Die
   Detailkennzahlen bleiben über den internen Monitoring-Zugang zu prüfen.
3. Falls erforderlich, QR-Nachtrag nur je betroffenem Mandanten in einer ruhigen Zeit ausführen;
   nicht während Import, Sicherung oder OCR.
4. Erst nach erfolgreichem Archiv-Deploy und Funktionsprüfung das Mac-Werkzeug aktualisieren:
   LaunchAgent stoppen, den **gleichen Quellcommit wie das Archiv** auf dem Mac bauen (`mvn
   package` im Verzeichnis `backend`) und das gesamte Verzeichnis `target/quarkus-app/` ersetzen,
   nicht nur `quarkus-run.jar`. Danach lokal mit `--einmal` prüfen und den LaunchAgent erst dann
   wieder starten. Manueller Aufruf und LaunchAgent dürfen nie gleichzeitig laufen. Build- und
   Startdetails stehen in der [Mac-Anleitung](./lokale-vorschlaege-mac.md).

## Offen

- Die erwartete Sperr- und Laufzeit der Datenbankmigrationen ist nicht gemessen; für `254`–`256`
  und besonders den Indexbau `258` braucht es einen repräsentativen Vorlauf, bevor ein Zeitfenster
  zugesagt werden kann.
- Ob der optionale QR-Nachtrag produktiv nötig ist, ist aus dem Repo nicht ersichtlich; vor einem
  Aufruf muss der Nachtragsbedarf je Mandant betrieblich festgestellt werden.
