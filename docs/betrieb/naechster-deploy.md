# Nächster Deploy: Änderungen und Prüfpunkte

## Vergleichsstand

Letzter erfolgreicher Lauf «Infomaniak Deploy»: 27.12.2026, Lauf
[52082334731](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/52082334731),
Commit `0e64706c35a4e9a4baf91e311390420de8e00fe8`. Die lokale Migrationsprobe vergleicht diesen
Commit mit dem Probe-Ziel `02de2ea61d0436b6d0976602a7c30375b360434e` (ausgehend von `origin/main`
`c58958d35`). Es wurde weder ein Deploy noch eine Verbindung zum Zielsystem ausgeführt.

Die Angaben zu Änderungen und Messungen beziehen sich auf dieses Probe-Ziel, nicht automatisch
auf einen späteren Release-Commit. Seither wurden unter anderem Basisimage-Digests und das
Werkzeugprofil geändert; vor dem nächsten Deploy den gewählten Commit erneut vergleichen.

## Datenbankänderungen

Die folgenden elf Liquibase-Changesets kommen seit dem Vergleichsstand hinzu. Public-Changesets
werden einmal, Mandanten-Changesets je Mandantenschema angewendet.

| Schema / Changeset | Änderung | Rückweg und Datenbedingung | Sperrhinweis |
|---|---|---|---|
| public `250-chat-budget-tageskontingent` | Tagesdatum und Tagesverbrauch im Budgetregister | Spalten und Check-Constraint werden entfernt; gespeicherte Tageswerte gehen verloren. | DDL und Constraint auf `public.mandant_budget`; Dauer siehe lokale Messung. |
| public `251-chat-budget-plaetze` | Tabelle für laufende Fragen und Budgetreservierungen | Tabelle und Reservierungen werden entfernt. Keine laufenden Fragen zurücklassen. | Neue Tabelle und Index; keine Bestandsdaten zu scannen; Dauer siehe lokale Messung. |
| public `253-mandant-abbau-schutz` | Schützt Abbauangaben im Mandantenregister vor Änderung oder Löschung | Nur möglich, wenn keine Abbau-, Deaktivierungs- oder Exportbestätigungsangaben gespeichert sind. | Trigger-DDL auf `public.mandant`; Dauer siehe lokale Messung. |
| Mandant `254-klassifizierung-ohne-ergebnis` | Erlaubt `OHNE_ERGEBNIS` als Status einer Klassifizierungssperre | Wird verweigert, solange dieser Status gespeichert ist. | Check-Constraint auf `klassifizierung_sperre`; Bestandsprüfung, Dauer siehe lokale Messung. |
| Mandant `255-chat-budget-alarm-schluessel` | Erweitert das Muster zulässiger Alarmschlüssel | Löscht zuerst `chat_budget:`-Alarme und stellt danach das engere Muster wieder her. | Check-Constraint auf `alarm`; Bestandsprüfung, Dauer siehe lokale Messung. |
| Mandant `256-lokaler-vorschlag-zeit` | Zeitstempel des lokalen Vorschlags und View für Klassifizierungsversuche | Wird verweigert, solange ein Zeitstempel eines lokalen Vorschlags gespeichert ist. | Check-Constraint auf `dokument`; Bestandsprüfung, Dauer siehe lokale Messung. |
| Mandant `258-protokoll-bearbeiter-index` | Partieller Index auf Bearbeiter und Zeit im Zugriffsprotokoll | Index wird entfernt. | Nicht-«concurrent»-Indexbau auf `zugriff_protokoll`; Schreibblockade während des Indexbaus, Dauer siehe lokale Messung. |
| Mandant `259-klassifizierung-zeitablauf-zaehlt-nicht` | Ändert die View für fehlgeschlagene Klassifizierungsversuche: abgelaufene Sperren zählen nicht mehr. | Stellt die frühere View-Abfrage wieder her. | View-DDL; keine Tabellenbestandsprüfung. |
| Mandant `260-klassifizierung-abholungsgrenze` | Ereignistabelle und Indizes für die Abholungsdrossel | Wird verweigert, solange Abholereignisse der letzten Minute vorliegen; danach Tabelle und Ereignisse entfernt. | Neue Tabelle und Indizes ohne Bestandsdaten; Dauer siehe lokale Messung. |
| Mandant `262-manifest-append-only` | Ergänzt stabile Zeilen-IDs und Zeitstempel für Manifestbeweise und erweitert die Zuordnung append-only geführter Tabellen. | Verweigert, wenn ein Manifest oder Blatt die neuen Tabellen bereits belegt; entfernt andernfalls neue Spalten und stellt die engere Zuordnung wieder her. | Identitätsspalten und Check-Constraint; Dauer siehe lokale Messung. |
| Mandant `263-prueflauf-ergebnis-schutz` | Schützt abgeschlossene Prüfläufe und macht Abweichungen append-only | Wird verweigert, solange Prüfläufe oder Abweichungen gespeichert sind. | Trigger-DDL auf `prueflauf` und `prueflauf_abweichung`; Dauer siehe lokale Messung. |

Die einzelnen Rollback-SQLs stehen in
[`db/public/changesets`](../../backend/src/main/resources/db/public/changesets/) und
[`db/mandant/changesets`](../../backend/src/main/resources/db/mandant/changesets/).
Ein Image-Rollback führt keinen Liquibase-Rollback aus und setzt weder Schema noch Daten zurück
(siehe [Deploy und Rollback](./deploy-rollback.md)). Ein Schema-Rückbau ist nur nach Prüfung der
jeweiligen Datenbedingung zulässig; ein Datenbank-Restore ist ein separates Verfahren.

**Sperrdauer:** Lokale Messung mit synthetischen Testdaten: 50'000 Dokumente und 500'000 neu
eingefügte Protokollzeilen je Mandant (zuzüglich je zwei bereits vorhandene Zeilen), fünf offene
Klassifizierungssperren je Mandant und 100'000 Zeilen je Tabelle in
`wissensseite_version_dokument`, `steuer_nachlauf_vorschlag`, `steuer_nachlauf_korrektur` und
`dokument_beziehung`. Die Dauer umfasst den einzelnen Liquibase-Update-Aufruf; der daneben ausgewiesene
Leerlaufwert ist ein gleichartiger Aufruf ohne ausstehendes Changeset und wird nicht abgezogen. Für
`ALTER TABLE` wird `AccessExclusiveLock` aus dem SQL abgeleitet; andere Sperren sind Stichproben
und können die stärkste Sperre verfehlen. Prüfsummen für die gemeinsamen Spalten der Tabellen in
`public` und beiden Mandantenschemas blieben bei Vorwärtsmigration, Rückweg und Wiederholung
unverändert; Liquibase-Metadatentabellen sind ausgenommen. Das ist eine lokale Messung, keine
Zusage oder Laufzeitprognose für den Betrieb; Hardware, Datenverteilung und Last unterscheiden sich.

| Schema | Changeset | Dauer (ms) | Leerlauf (ms) | Sperre | Ermittlung |
|---|---|---:|---:|---|---|
| public | `250-chat-budget-tageskontingent` | 528 | 85 | `AccessExclusiveLock` | SQL |
| public | `251-chat-budget-plaetze` | 115 | 85 | `RowExclusiveLock` | Stichprobe |
| public | `253-mandant-abbau-schutz` | 91 | 85 | `AccessShareLock` | Stichprobe |
| `m_probe_a` | `254-klassifizierung-ohne-ergebnis` | 197 | 151 | `AccessExclusiveLock` | SQL |
| `m_probe_a` | `255-chat-budget-alarm-schluessel` | 179 | 151 | `AccessExclusiveLock` | SQL |
| `m_probe_a` | `256-lokaler-vorschlag-zeit` | 208 | 151 | `AccessExclusiveLock` | SQL |
| `m_probe_a` | `258-protokoll-bearbeiter-index` | 247 | 151 | `AccessExclusiveLock` | Stichprobe |
| `m_probe_a` | `259-klassifizierung-zeitablauf-zaehlt-nicht` | 167 | 151 | `AccessShareLock` | Stichprobe |
| `m_probe_a` | `260-klassifizierung-abholungsgrenze` | 159 | 151 | `AccessShareLock` | Stichprobe |
| `m_probe_a` | `262-manifest-append-only` | 470 | 151 | `AccessExclusiveLock` | SQL |
| `m_probe_a` | `263-prueflauf-ergebnis-schutz` | 178 | 151 | `AccessShareLock` | Stichprobe |
| `m_probe_b` | `254-klassifizierung-ohne-ergebnis` | 157 | 145 | `AccessExclusiveLock` | SQL |
| `m_probe_b` | `255-chat-budget-alarm-schluessel` | 152 | 145 | `AccessExclusiveLock` | SQL |
| `m_probe_b` | `256-lokaler-vorschlag-zeit` | 159 | 145 | `AccessExclusiveLock` | SQL |
| `m_probe_b` | `258-protokoll-bearbeiter-index` | 229 | 145 | `AccessExclusiveLock` | Stichprobe |
| `m_probe_b` | `259-klassifizierung-zeitablauf-zaehlt-nicht` | 156 | 145 | `AccessShareLock` | Stichprobe |
| `m_probe_b` | `260-klassifizierung-abholungsgrenze` | 147 | 145 | `RowExclusiveLock` | Stichprobe |
| `m_probe_b` | `262-manifest-append-only` | 449 | 145 | `AccessExclusiveLock` | SQL |
| `m_probe_b` | `263-prueflauf-ergebnis-schutz` | 163 | 145 | `AccessShareLock` | Stichprobe |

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
- Sobald mindestens drei Mandanten öffentlichen Chat nutzen, prüfen, dass
  `archiv.webseite.chat.gleichzeitig-gesamt` mindestens 10 beträgt.
- Lese-Token: Verweigerungen werden je Token mit 0.1/s und einer Spitze von 10 gedrosselt; die
  streambezogene Zeitgrenze steigt auf 60 Minuten.
- Lokale Klassifizierung: höchstens 6 Abholungen pro Minute je Token; höchstens fünf offene
  Klassifizierungssperren je Token gleichzeitig, je höchstens zehn Minuten.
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
3. Die Mailfilter gegen die aktuellen Betreffe der Alarm-Mails prüfen. Filter auf frühere
   Betreffe wie `Mail-Eingang für … gestört` oder
   `Mail-Eingang für …: Nachrichtenverarbeitung gestört` greifen nach der Änderung aus #1875
   nicht mehr.
4. Falls das Mac-Werkzeug eingesetzt werden soll: Token-Scope `klassifizieren` je Mandant
   vorbereiten und sicherstellen, dass dessen Konfiguration eine lokale Datenbank, ein lokales
   Arbeitsverzeichnis und LM Studio auf dem eigenen Gerät verwendet. Keine Verbindung zur
   Produktivdatenbank konfigurieren.

**Nachher**

1. Den Erfolg des Migration-Dienstes und den API-Start prüfen; bei einem Fehler die
   Migrationsdiagnose nach [Deploy und Rollback](./deploy-rollback.md) sichern, bevor ein weiterer
   Lauf sie überschreibt. Danach je Mandant den einmaligen Lauf `archiv volltext-nfc <mandant>`
   zuerst ohne `--schreiben` ausführen und das Ergebnis Fabian vorlegen; `--schreiben` für den
   jeweiligen Mandanten erst danach ausführen.
2. Nach dem ersten Manifestlauf prüfen, dass das Manifest den Altbestand der durch Changeset 262
   neu geschützten Tabellen einmalig enthält (#1866).
3. Readiness und die fachlich betroffenen Funktionen prüfen: Eingangskorb, lokale
   Klassifizierung/Online-Vorschlag, öffentlicher Chat sowie Benutzerzugang zurücksetzen. Die
   Detailkennzahlen bleiben über den internen Monitoring-Zugang zu prüfen.
4. Falls erforderlich, QR-Nachtrag nur je betroffenem Mandanten in einer ruhigen Zeit ausführen;
   nicht während Import, Sicherung oder OCR.
5. Erst nach erfolgreichem Archiv-Deploy und Funktionsprüfung das Mac-Werkzeug aktualisieren:
   LaunchAgent stoppen, den **gleichen Quellcommit wie das Archiv** auf dem Mac bauen (`mvn
   package` im Verzeichnis `backend`) und das gesamte Verzeichnis `target/quarkus-app/` ersetzen,
   nicht nur `quarkus-run.jar`. Danach lokal mit `--einmal --trockenlauf` prüfen und den LaunchAgent erst dann
   wieder starten. Manueller Aufruf und LaunchAgent dürfen nie gleichzeitig laufen. Build- und
   Startdetails stehen in der [Mac-Anleitung](./lokale-vorschlaege-mac.md).

## Offen

- Die lokale Migrationsprobe ist keine Produktionsmessung oder Laufzeitgarantie. Vor einer
  verbindlichen Zusage zum Zeitfenster sind repräsentative Datenverteilung und Last zu berücksichtigen.
- Ob der optionale QR-Nachtrag produktiv nötig ist, ist aus dem Repo nicht ersichtlich; vor einem
  Aufruf muss der Nachtragsbedarf je Mandant betrieblich festgestellt werden.
