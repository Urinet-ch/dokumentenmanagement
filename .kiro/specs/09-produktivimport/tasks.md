# Implementation Plan — 09 Produktivimport

Der Start einer Aufgabe richtet sich nach ihren «Abhängig von»-Angaben, nicht nach der Wellengrenze (entschieden von
Fabian am 28.11.2026).

Voraussetzungen: Spec 09 auf `main` gemergt; Spec 01 bis Welle 4, Spec 02 Wellen 6 und 7, Spec 05 Wellen 17 und 18
umgesetzt (Bestandsaufnahme `docs/spikes/09-bestandsaufnahme.md`). Die Wellen 27 bis 30 folgen auf die Nummern
von Spec 06 (Welle 26). Wellen, Rollen und Gates wie in `docs/umsetzungsplan.md`; Arbeitsweise (ein Branch und PR je
Aufgabe) nach `CLAUDE.md`, Branch `feature/09-<aufgabe>-<stichwort>`. Rollen: **[Backend]**, **[Frontend]**,
**[Infra]**, **[QA]**, **[Fabian]** (manuell, nicht vom Agenten). Steht ein Wert noch auf «[offen: …]», wird er nicht
geraten; die Aufgabe wartet auf den Entscheid. Abhängigkeiten zu anderen Specs stehen als `Spec 0n: <Aufgabe>`.

Jede Aufgabe liefert für ihre Anforderungen Cucumber-Szenarien mit `@req-<x.y>` und `@spec-09` unter
`features/produktivimport/` (ausser bei Nachweis-Vermerk) und erfüllt die Definition of Done aus `tech.md`. Führt eine
Aufgabe einen Fehlercode, einen Auftragstyp, ein Protokoll-Ereignis oder einen Konfigurationsschlüssel ein, trägt sie
das im selben PR in Spec 01, design.md bzw. im Inventar von Spec 06, design.md nach, sonst werden
`FehlercodeSpecTest` bzw. `EinstellungsInventarTest` rot. Alle Testdaten sind synthetisch; echte Belege erst nach
dem gesonderten Go nach Spec 01, 31.8.

Kein Agent greift auf die VPS, das Infra-Repo der VPS, Secrets oder `.github/workflows/` zu und deployt nicht;
solche Schritte sind Aufgaben **[Fabian]**, vorbereitet als Patch oder Anleitung im Repo.

Zeitrahmen (Richtwert, gebunden an Entscheid #731): Welle 27 vom 01.12. bis 04.12.2026, Welle 28 vom 07.12. bis
15.12.2026, Welle 29 vom 15.12. bis 23.12.2026, synthetischer Probelauf (29.10) vom 28.12. bis 31.12.2026; Welle 30
(Stichtag, Richtwert 01.01.2027, Bestand bis 31.01.2027) beginnt erst nach Aufgabe 30.1.
**Geändert 28.11.2026 (entschieden von Fabian am 28.11.2026, Variante B):** Stichtag 01.01.2027 und Bestand bis
31.01.2027 sind entschieden (E7). Weil der Wechsel auf Stufe B (Spec 01, 31.7) nach dem synthetischen Probelauf auf
Stufe A liegt und Test-Buckets erst 1 Tag nach dem letzten Upload gelöscht werden können, ist 29.10 bis 28.12.2026
abgeschlossen (Richtwert 24.12. bis 28.12.2026, bisher «vom 28.12. bis 31.12.2026»); Spec 01, Welle 31 läuft parallel
zu den Wellen 27 bis 29.

**Geändert 11.12.2026 (Entscheid Fabian):** Go und Stichtag sind der 18.12.2026. Der synthetische Probelauf 29.10
muss vor dem Schreibstopp am 16.12.2026 abgeschlossen sein; der Wechsel folgt am 17.12.2026. Der letzte
Stufe-A-Deploy findet am 17.12. vor dem vollständigen Löschen des Testbestands statt; anschliessend erfolgt am selben
Tag der Stufe-B-Deploy. Das Löschen bleibt an mindestens 24 Stunden seit dem letzten Upload gebunden; ein
Datumseintrag allein belegt diese Frist nicht. Falls sie am 17.12. nicht erfüllt ist, werden Löschung und
Stufe-B-Deploy verschoben, nicht die Sperrregeln umgangen. Der Bestandstermin 31.01.2027 bleibt. Ab dem Stichtag
nehmen alle normalen Eingänge Belege jedes Datums an, auch ältere Belege und Nachzügler nach dem Bestandsimport;
Das Geschäftsjahr folgt dem Rechnungs- bzw. Belegdatum; das Steuerjahr wird daraus änderbar vorbelegt. Spec 01, 31.6 darf nach dem Start erfolgen; alle
übrigen Gates bleiben. (Entscheid Fabian 11.12.2026 und Nachtrag 2 vom 11.12.2026.)

**Entscheid Fabian 16.12.2026:** Der letzte Stufe-A-Deploy entfällt. Die in Spec 01,
31.4 und 31.5 sowie Spec 13, 44.7 ausdrücklich verschobenen Nachweise folgen vor
dem Go für echte Belege (Spec 01, 31.8); sie sind nicht erlassen.

**Entscheid Fabian 19.12.2026:** Abweichend von der früheren Zeitplanung ist 29.10 kein Gate für Upload und Mail
nach dem gesonderten Go für echte Belege. Der Scan-Eingang folgt erst nach erfolgreich ausgewertetem Probestapel;
SFTP läuft weiter. Dies ist eine organisatorische Regel.

## Welle 27 — Entscheide, Grundlagen und Spike
- [x] 27.1 Entscheide und Bestandsaufnahme [Fabian]
  - Erledigt 28.11.2026: Entscheide E8 bis E13 von Fabian, datiert in design.md, «Open Points» (nachgetragen mit
    Aufgabe 27.2); die Bestandsaufnahme ist mit dem Merge von #745 bestätigt. E6 folgt nach 27.4; E7 ist mit #755
    entschieden.
  - Bestandsaufnahme `docs/spikes/09-bestandsaufnahme.md` prüfen und bestätigen.
  - Entscheide E8, E9, E10 (Weg nach aussen), E11 (Budget Stufe A), E12 (Dateinamen-Regeln), E13 (verworfene
    Seiten im Stapel-Original); E6 vorläufig, endgültig nach 27.4. Ergebnisse datiert in design.md, «Open Points».
  - Werte aus der privaten Liste (Platzhalter in design.md) bereithalten, nicht ins Repo schreiben.
  - _Anforderungen: 0.1_

- [x] 27.2 Folgeänderungen und Rechte [Backend]
  - Folgeänderungen nach design.md, «Folgeänderungen», Spalte «27.1», als ein PR (Steering, Spec 01, 02, 05, 06 als
    ausgewiesene Ergänzungen mit Datum des Entscheids, nie stillschweigend).
  - Enum `Aktion` um A25 bis A29, `rechtematrix.json`, `RechtematrixSpecTest` liest Spec 09 als vierte Quelle;
    Ordner `features/produktivimport/` mit erster Feature-Datei `@spec-09`.
  - _Anforderungen: 15.1_
  - _Abhängig von: 27.1_

- [x] 27.3 Prototyp Dienst `sftp` für den Spike [Backend]
  - Maven-Modul `deploy/infomaniak/sftp/` (Java 25, Apache MINA SSHD) mit Grundfunktion nach design.md, Abschnitt 1:
    nur Schlüssel, nur SFTP, virtuelle Wurzel, Unterordner, Log als JSON; Liste älterer Verfahren konfigurierbar,
    Standard leer.
  - Dockerfile und Anleitung zum lokalen Start auf dem Mac im Heimnetz (Port nur im Heimnetz), Testschlüssel nur
    lokal erzeugt; keine Änderung an `deploy/infomaniak/compose.yml` und am Workflow.
  - JUnit mit MINA-Client: Upload, Passwort abgelehnt, Shell abgelehnt.
  - _Anforderungen: 1.2, 1.3_

- [x] 27.4 Spike SFTP mit dem Scanner [Fabian]
  - Prototyp aus 27.3 lokal starten; am Gerät Firmware prüfen, Schlüsselpaar erzeugen, Profil «Archiv Stapel» mit
    Host-Schlüssel anlegen, Testscan mit Testseiten senden (keine echten Belege).
  - Bei Fehlschlag Verfahren schrittweise erweitern (nur im Prototyp) und das Log auswerten.
  - Ergebnis in `docs/spikes/09-scanner-sftp.md` (ohne `<scanner>`, Adressen und Schlüssel): Verfahren, Dateiname beim
    Schreiben, nötige SFTP-Operationen, Dauer für 50 Blatt; Entscheid E6 endgültig, betroffene Aufgaben anpassen.
  - _Anforderungen: 0.2, 0.3, 0.4, 0.5_
  - _Abhängig von: 27.3_
  - Erledigt 30.11.2026: Bericht `docs/spikes/09-scanner-sftp.md`. Nötig ist nur `ssh-rsa`; das Gerät schreibt direkt
    unter dem Endnamen. E6 = SFTP (Fabian). Die Dauer für 50 Blatt und das Abbruchverhalten misst Fabian beim ersten
    Einsatz (28.6).

- [x] 27.5 Trennblatt-Generator [Backend] [Frontend]
  - `TrennblattService` (ZXing `QRCodeWriter`, PDFBox A4 doppelseitig, eingebettete Schrift), `POST /api/v1/trennblaetter`.
  - Seite `/trennblaetter` (Arten aus den aktiven Dokumentarten, Anzahl, Deckblatt-Titel bis 60 Zeichen), Gestaltung
    nach `docs/oberflaeche/README.md`, Anleitung und Hilfe-Katalog nachgeführt.
  - Unit-Test: QR-Inhalte inklusive URL-Kodierung von Umlauten; Szenario für `TRENNBLATT_UNGUELTIG`.
  - _Anforderungen: 6.1, 6.2, 6.3, 6.5_

- [x] 27.6 Quellenregister, Quellläufe und Prüfsummen-Abfrage [Backend]
  - Changesets `quelle`, `quelle_lauf`, Spalte `dokument.quelle_lauf_id`, `dokument_quelle_ck` mit `GMAIL` und
    `ORDNER`; Seed der allgemeinen Quellen für `urinet` (ohne Zugang, ohne Geschäftsangaben).
  - Endpunkte nach design.md, Abschnitt 5, inklusive `POST /api/v1/dokumente/pruefsummen`; Formularfelder
    `quelle` und `quelllauf` am Upload; Scope `import` für Prüfsummen und Quellläufe (Ausnahme im
    `EndpunktWaechterTest`), Rechte A27 und A28 je Rolle.
  - Zähler serverseitig, Trockenlauf ohne Anlegen; Mandantentrennung mit zwei Mandanten.
  - _Anforderungen: 10.1, 10.2, 10.3, 10.4, 10.5, 10.6, 10.9, 15.2_
  - _Abhängig von: 27.2_

## Welle 28 — Scan-Eingang und Stapelverarbeitung
- [x] 28.1 Datenmodell Stapel [Backend]
  - Changesets `stapel`, `stapel_seite`, Spalten `dokument.stapel_id`, `stapel_von`, `stapel_bis`; Auftragstypen.
  - Verbindlich (10.6): Die Prüfsummen-Abfrage aus 27.6 (`JdbcQuellenRegister.vorhandenePruefsummen`) meldet auch
    die SHA-256 nicht verworfener Stapel-Originale; für Benutzer nur Stapel, die sie sehen dürfen (Sichtregel mit
    dieser Aufgabe festlegen, Vorgabe wie bei Dokumenten), für das Import-Token alle. Szenario dazu unter `@req-10.6`.
  - 5.1 und 5.2 sind im Rundlauf 28.5/28.8 mit den vollständigen Protokollfeldern und Dokumentverweisen geprüft.
  - _Anforderungen: 5.1, 5.2, 10.6_

- [x] 28.2 Dienst `sftp` vollständig [Backend] (PR #830)
  - Umsetzung Dienst in #830; Teilnachweise 1.1/1.10 mit 28.4.
  - Ausbau des Prototyps nach dem Spike: Rechte nach 1.4 im Accessor, Sperre je Quelladresse, Sitzungs- und
    Grössengrenzen, ältere Verfahren nur nach Spike-Liste mit Begründung im README des Moduls, Secret-Dateien
    `archiv_sftp_hostkey` und `archiv_sftp_schluessel`.
  - Sicherheitstests mit MINA-Client: Passwort, Keyboard-Interactive, Shell, Exec, Weiterleitung, Löschen, `mkdir`,
    Links, `..`, Lesen fremder Dateien abgelehnt.
  - Aus Spike 27.4: ältere Verfahren nur `ssh-rsa` (Begründung im README); Host-Schlüssel des Betriebs enthält
    zusätzlich einen RSA-Schlüssel.
  - _Anforderungen: 1.2, 1.3, 1.4, 1.5, 1.7_
  - _Abhängig von: 27.4_

- [x] 28.3 Compose, Härtung und Budget [Infra] (PR #836)
  - Dienst `sftp` und Volume `archiv_eingang` in `deploy/infomaniak/compose.yml` (Limits nach E11), Einbindung des
    Volumes in `api`; `DeployHaertungTest`, `tools/pruefe_compose_konsistenz.py` und
    `.github/scripts/pruefe-speicherbudget.py` (Skript, kein Workflow) für den neuen Dienst.
  - Vorschlag für den Deploy-Workflow (Image bauen, Secret-Dateien schreiben) als Patch unter `docs/betrieb/`.
  - _Anforderungen: 1.8, 1.9_
  - _Abhängig von: 27.1, 28.2_

- [ ] 28.4 Weg nach aussen, Workflow und Secrets [Fabian]
  - Der öffentliche Eingang mit IP-Freigabe bleibt bis zum geplanten Cutover aktiv (#847, #848 und #864).
    Vorher den Relais-PR mergen, den Dienst auf dem Heimserver einrichten und aktivieren, seine Konfiguration setzen
    und den LAN-Zugang auf den Scanner begrenzen; Tailscale auf der VPS auf Bereitschaft prüfen.
  - Vor dem Umschalten Tailnet-Zugangsregeln für den VPS-Port auf das Relais einschränken und prüfen;
    den lokalen SFTP-Docker-Test im VPS-Repo und die Prüfung auf unmarkierte alte Firewall-Regeln beachten.
    Erkannte Altregeln im Wartungsfenster anhand des vollständigen Regelsatzes zuordnen und nur überflüssige
    SFTP-Regeln entfernen; fremde Freigaben nicht pauschal löschen.
  - Im Wartungsfenster den VPS-Infra-PR mergen und `einrichten.sh` mit `SFTP_MODUS=tailnet` ausführen,
    `ARCHIV_SFTP_ALLOWED_CIDRS=172.31.254.1/32` setzen und über den Deploy-Workflow übernehmen; das Scanner-Profil
    auf den Relais-Eingang mit geprüftem Host-Fingerabdruck umstellen. Den gesamten SFTP-Weg mit erlaubter und
    nicht erlaubter LAN- und Tailnet-Quelle prüfen; erst bei Erfolg den öffentlichen Cloud-Firewall-Eintrag entfernen.
  - Bei Fehlern im Wartungsfenster den öffentlichen Modus mit bisherigem Port und `SFTP_MODUS=oeffentlich`
    wiederherstellen, die Cloud-Firewall auf die bisherigen Quellbereiche beschränken, die bisherige App-Allowlist
    über den Deploy-Workflow und das bisherige Scanner-Profil zurücksetzen und den gesamten öffentlichen Scan-Weg
    erneut prüfen. Der fachliche Rückfall «kein Eingang von aussen» ersetzt diesen Rollback nicht.
  - Netz `web-archiv` und vertrauenswürdige Proxy-Netze prüfen; GitHub-Secrets für Host-Schlüssel und autorisierte
    Schlüssel bereitstellen. Deploy nur über den Workflow.
  - _Anforderungen: 1.1, 1.6, 1.10_
  - _Abhängig von: 28.3_

- [x] 28.5 Scan-Eingang im Worker [Backend]
  - `ScanEingangTakt`, `StapelEmpfang.annehmen` (Prüfungen, SHA-256 zuerst, Ablage unter `eingang/stapel/`, Löschen
    lokal, Auftrag `STAPEL_ANALYSE`), Zuordnung Verzeichnis → Mandant aus der Konfiguration, Benachrichtigung bei
    Fehlern.
  - Integrationstest mit dem vollständigen SFTP-Dienst in-process und MINA-Client; zwei Mandanten. Rundläufe mit
    Analyse und Trennung belegen die Profile und die Scan-Herkunft der erzeugten Dokumente.
  - Aus Spike 27.4: Das Gerät schreibt direkt unter dem Endnamen. Nur Dateien übernehmen, deren Schliessen der
    Dienst ohne Fehler protokolliert hat; abgebrochene Übertragungen gelten als unvollständig. Der Dienst aus 28.2
    veröffentlicht nach erfolgreichem SFTP-Schliessen atomar; der Worker liest nur abgeschlossene Profil-Dateien
    und ignoriert `.sftp-staging`.
  - _Anforderungen: 2.1, 2.2, 2.3, 2.4, 2.5, 2.6, 2.7, 2.8_
  - _Abhängig von: 28.1, 28.2_

- [ ] 28.6 Scanner einrichten und Trennblätter drucken [Fabian]
  - Feste Adresse im Heimnetz, Zeitserver, Passwort der Weboberfläche, «Hintergrundfarbe entfernen» aus.
  - Profile «Archiv Stapel» (`/stapel`, beidseitig lange Kante, Farbe 300 dpi, PDF mehrseitig), «Archiv Einzeln»
    (`/einzeln`), «Archiv Glas» (`/glas`, Vorlagenglas, einseitig); Dateiname ohne Inhaltsbezug (0.3).
  - Trennblätter je Art aus 27.5 auf farbiges Papier drucken.
  - Entscheid Fabian 19.12.2026: Für den Start mit Upload und Mail nach dem Go nicht vorausgesetzt; für den
    Probestapel 29.10 und den späteren Scan-Eingang weiterhin erforderlich.
  - _Anforderungen: 2.4, 6.3_
  - _Abhängig von: 27.5, 28.4_

- [x] 28.7 Seitenanalyse und Leerseiten [Backend]
  - `SeitenAnalyse` im Auftrag `STAPEL_ANALYSE`: Rastern mit 150 dpi seitenweise, QR mit ZXing (normal und
    invertiert, Swiss QR bleibt Inhalt), Leerseiten mit Rand 5 % und Schwelle des Mandanten (Einstellung Spec 06,
    Klasse (a)), Ergebnis in `stapel_seite`.
  - Erledigt: Kern in #811, Auftragsverdrahtung und End-to-End-Rundlauf in 28.5; die Auftragszeitgrenze umfasst
    Download und Analyse.
  - _Anforderungen: 3.1, 4.1, 4.2_
  - _Abhängig von: 28.5_

- [x] 28.8 StapelTrenner und Erzeugung der Dokumente [Backend] – umgesetzt in #813.
  - `StapelTrenner` als reine Funktion mit 21 tabellengetriebenen Fällen (design.md, Abschnitt 3).
  - `StapelDokumentErzeuger`: `importPage` verlustfrei, Erfassung über `DokumentErfassen.imKontextErfassen` mit
    Quelle `SCAN`, ohne Dateinamen, Rückrollen bei Abbruch, Grenze aus `archiv.upload.max-datei` je Auszug und
    Seitenbilanz gegen die Seitenzahl des Originals.
  - Rundlauftest mit synthetischem Stapel, gedrehten Seiten, Swiss-QR-Seite und knapp leerer Rückseite; zusätzlich
    Abbruch-, Seitenbilanz-, Auszugsgrenzen- und Stapelprotokolltests. Integrationstest mit echtem
    `DokumentErfassen` und MinIO prüft Rollback nach der zweiten Erfassung und den Erfolgsfall.
  - _Anforderungen: 2.5, 3.2, 3.3, 3.4, 3.5, 3.6, 3.7, 3.8, 4.3, 4.4, 4.5, 6.4_
  - _Abhängig von: 27.5, 28.7_

- [x] 28.9 Lebenszyklus Stapel-Original [Backend]
  - Umgesetzt in #827; `StapelAbschlussAusloesen` ist die konkrete `@ApplicationScoped`-Klasse mit
    `@Transactional(MANDATORY)`. Die Integration in den Stapeltrenner erfolgt in der Transaktion, die `GETRENNT`
    festhält und den Abschlussauftrag einreiht.
  - `StapelAbschluss`: Kopie nach `archiv/`, Prüfsummenvergleich, Sperre nach 5.4, Manifest und Prüflauf; bei «alle
    verworfen» Löschen mit Protokoll.
  - Test mit MinIO (Object Lock): archiviertes Stapel-Original nicht löschbar, Manifest enthält es.
  - _Anforderungen: 5.3, 5.4, 5.5, 5.6, 5.8_
  - _Abhängig von: 28.8_

- [x] 28.10 Stapel in der Web-App [Backend] [Frontend]
  - `StapelResource` nach design.md (A25, A26); Seite «Stapel» mit Liste, Protokoll, Seitenvorschau, Aktionen «neu
    analysieren» und «als ein Dokument übernehmen»; Hinweis auf angehaltene Stapel im Eingangskorb; im Dokument
    Link «aus Stapel …, Seiten x bis y» nur mit A25. Anleitung und Hilfe-Katalog nachgeführt.
  - Das Stapelprotokoll zeigt die Seiten mit «knapp leer» an (Entscheid Fabian, 30.11.2026).
  - Umsetzung: PR #833.
  - _Anforderungen: 3.9, 5.7, 15.2_
  - _Abhängig von: 28.8_

- [ ] 28.11 Rückfall Scan per E-Mail [Backend] — **entfällt, E6 = SFTP (Entscheid Fabian 30.11.2026)** (nicht umsetzen)
  - Nur wenn E6 den E-Mail-Eingang wählt oder als zweiten Weg will; sonst im PR von 27.4 als entfallen vermerkt.
  - Spalte `integration_mail.scanner_absender`, `MailErfassen` gibt Anhänge dieser Absender an `StapelEmpfang`.
  - _Anforderungen: 2.10_
  - _Abhängig von: 28.5_

- [x]* 28.12 Scanqualität [Backend] [Frontend]
  - Effektive Auflösung, Zeichen je Seite, `dokument_seite_vermerk`, Anzeige im Eingangskorb.
  - Umsetzung: PR #837.
  - _Anforderungen: 13.1, 13.2, 13.3_

- [x] 28.13 Sperre des Stapel-Originals nachführen [Backend]
  - Ändert sich nach dem Abschluss die Vorgabe eines archivierten Dokuments des Stapels (späteres `aufbewahren_bis`,
    unbefristet, Wechsel zu einer Art mit `gesetzliche_pflicht`, Spec 01, Req 9.7), die Sperre des archivierten
    Stapel-Originals in derselben Änderung über `AblagePort.sperreVerlaengern` mitführen (nie verkürzen) und
    `stapel.sperre_bis`, `gesetzliche_pflicht`, `aufbewahren_bis` nachtragen (Auslegung in design.md, Umsetzung 28.9).
  - Erledigt in #832.
  - _Anforderungen: 5.4_
  - _Abhängig von: 28.9_

## Welle 29 — Quellen, Dubletten und Vollständigkeit
- [x] 29.1 Quellen in Werkzeugen und Web-App [Backend] [Frontend]
  - Drive-Import (`tools/drive_import`) und `archiv_client.py` ordnen Uploads einem Quelllauf zu; Trockenlauf mit
    Prüfsummen-Abfrage; Schlussbericht als Zähler des Laufs.
  - Seite «Quellen» mit Status, Zählern und Läufen (A27), Pflege nur mit A28; Anleitung nachgeführt.
  - _Anforderungen: 10.7, 10.8_
  - _Abhängig von: 27.6_

- [x] 29.2 Mac-Eingang [Backend]
  - Unterbefehl `eingang` im Drive-Import-Werkzeug: `einrichten`, `starten`, `status`; launchd-Plist; Token aus der
    Token-Datei; Zuordnung Unterordner → Quelle.
  - Tests mit Temp-Ordner und WireMock (`NEU`, `DUBLETTE`, `ABGELEHNT`, 4xx, 429, 5xx, Netzfehler); Token nie im Log.
  - README des Werkzeugs um die Installation in fünf Schritten ergänzt.
  - _Anforderungen: 8.1, 8.2, 8.3, 8.4, 8.5, 8.6, 8.7_
  - _Abhängig von: 29.1_

- [x] 29.3 Dateinamen-Regeln, Aliasse und Nachlauf [Backend]
  - Abschnitt `dateinamenRegeln` der Konfiguration (Schema, Prüfung und Seed mit den von Fabian bestätigten
    Generatorpräfixen), Tabelle `belegnummer_alias` (A11), `DateinamenErkennung` im Erfassungsweg für Scope
    `import` (ohne passende Regel kein Treffer), `DateinamenAbgleich` nach der OCR.
  - `archiv_client.py nachlauf` mit `--trocken` und `--quelllauf`; Zuordnung über `RechnungGenJsonAdapter`
    nach dem von Fabian am 29.11.2026 bestätigten JSON-Format.
  - Anleitung zum Eingangskorb um den Prüfhinweis bei einem Widerspruch zwischen Dateiname und OCR ergänzt.
  - _Anforderungen: 9.1, 9.2, 9.3, 9.4, 9.5, 9.6_
  - _Abhängig von: 27.1, 29.1_

- [x] 29.4 Gmail-Import [Backend]
  - Quelle `GMAIL_LABEL`, Geheimnis über `Verschluesselung`, Betriebsart «nur lesend» von `ImapPostfach`, Auftrag
    `QUELLLAUF_GMAIL`, Spalte `mail_eingang.herkunft`.
  - GreenMail-Tests: Flags unverändert, zweiter Lauf ohne neue Dokumente, gemeinsame Message-IDs mit dem
    E-Mail-Eingang, Fehlermeldung bei falschem Passwort ohne Passwort im Log.
  - Erledigt 28.11.2026; Szenarien `@req-7.1` bis `@req-7.8`, Umsetzung in design.md.
  - Review-Nachtrag: Gmail-Fortschritt je Quelle mit UIDVALIDITY und höchster verarbeiteter UID; UIDVALIDITY-Wechsel
    startet kontrolliert ab dem Startdatum neu, mit Mehrlauf- und Dublettentests.
  - _Anforderungen: 7.1, 7.2, 7.3, 7.4, 7.5, 7.6, 7.7, 7.8_
  - _Abhängig von: 27.6_

- [x] 29.5 Fachliche Dubletten [Backend]
  - Changesets `dublette`, `dokument_beziehung`, Spalten `hauptfassung`, `text_simhash`; `DublettenPruefung` mit
    drei Stufen und Rang der Quellen; Entscheid-Endpunkt mit allen Aktionen (A7, A9); 409 `DUBLETTE_OFFEN` beim
    Bestätigen; Sichtbarkeit nach 11.4.
  - _Anforderungen: 11.1, 11.2, 11.3, 11.4, 11.5, 11.6, 11.7, 11.9, 11.10_
  - _Abhängig von: 29.3_
  - [x] 29.5a Volltexte nur laden, wenn der Hash fehlt (Folgearbeit vor Produktivimport; Soll 3 aus Review #776).
    - _Anforderungen: 11.2_
  - [x] 29.5b Tests für die Entscheidaktionen FASSUNG, UNTERSCHRIEBEN, ANHANG und VERWERFEN (Folgearbeit vor
    Produktivimport; Soll 4 aus Review #776).
    - _Anforderungen: 11.6_

- [x] 29.6 Dubletten im Eingangskorb [Frontend]
  - Hinweis «Dublette von …» mit Stufe, beide Dokumente nebeneinander, Vorschlag nach Rang, Aktionen mit Grund; im
    Dokument die Liste der Fassungen und Anhänge. Anleitung nachgeführt.
  - _Anforderungen: 11.4, 11.6_
  - _Abhängig von: 29.5_

- [x] 29.7 Hauptfassung in Auswertungen [Backend]
  - `kennzahl`, `offene_posten`, `fristen`, Lückenbericht, Regel `EINDEUTIG`, Zähler der Suche und Jahresexport
    (`belegliste.csv` nur Hauptfassungen, Beilagen unter `beilagen/`) filtern `hauptfassung = true`.
  - Test: derselbe Beleg aus drei Quellen zählt einmal.
  - _Anforderungen: 11.8_
  - _Abhängig von: 29.5_

- [x] 29.8 Vollständigkeitsbericht [Backend] [Frontend] – umgesetzt in #779; Startwerte FOLGE offen (Fabian)
  - `VollstaendigkeitBericht` auf dem Lückenbericht plus Prüfungen Quellen, Eingangskorb und Stapel;
    `luecke_begruendung` (A29); Endpunkte; PDF-Fassung; Einbindung in Jahresexport und Chat-Werkzeug
    `vollstaendigkeit`. Neue Regeln `FOLGE` in der Konfiguration `urinet` folgen mit den Startwerten (K11) in 29.8a.
  - Seite «Vollständigkeit» mit Geschäftsjahr, Lücken, Begründen und Zurückziehen; Anleitung nachgeführt.
  - Test mit synthetischen Lücken und Begründungen.
  - _Anforderungen: 12.1, 12.3, 12.4, 12.5, 12.6, 12.7, 15.2_
  - _Abhängig von: 27.6, 29.7_

- [x] 29.8a Startwerte für die Vollständigkeitsregeln [Fabian] [Backend]
  - Entscheid K11 (31.12.2026): Offerten und Lieferantenbelege im Seed `urinet` mit `ab: 2027-01-01`;
    Ausgangsrechnungen, Lohnabrechnungen und Bankbelege bleiben unverändert. Umsetzungsentscheid der
    Koordination (31.12.2026): Lieferanten-GESAMT beginnt bei der kleinsten Nummer eines Belegs ab `ab`, danach zählt
    jede vorhandene Nummer; Berichte vor 2027 prüfen beide Regeln nicht.
  - `FOLGE` um optionales `ab` erweitert. Bestehende Archive aktivieren die neue Konfiguration durch Export der
    aktuellen Datei mit `GET /api/v1/konfiguration`, Übernehmen der Nummernmuster von `OFFERTE` und
    `LIEFERANTENBELEG`, Zusammenführen der neuen Regeln und Einspielen mit
    `PUT /api/v1/konfiguration` mit der aktuellen `basisVersion`; das erzeugt eine neue aktive Konfigurationsversion.
    Kein Changeset und kein Rollout in dieser Aufgabe.
  - Tests: alte Lücke bleibt aus, neue Lücke erscheint, Gesamtfolge startet bei einer Nummer ungleich 1,
    Dezember-Beleg und Beleg ohne Datum schliessen eine Nummer, Bericht 2026 leer, noch kein Beleg ab 2027, Regeln ohne `ab` unverändert, Konfigurationen zweier Mandanten getrennt.
  - _Anforderungen: 12.2_
  - _Abhängig von: 29.8_

- [x] 29.9 Verfahrensbeschreibung ergänzen [Fabian] [Backend] – umgesetzt in #842, inhaltlich freigegeben durch Fabian (Merge 01.12.2026).
  - Abschnitte Scanprofile, Trennblätter, Stapelprotokoll und Seitenbilanz, Leerseiten, fachliche Dubletten, Papier,
    verworfene Seiten im Stapel-Original (E13); Anhang zum Scan-Eingang; Längengrenze nach Spec 01, 16.6.
  - _Anforderungen: 14.1, 14.2, 14.3_
  - _Abhängig von: 28.9, 29.5_

- [ ] 29.10 Synthetischer Probelauf [Fabian] [QA]
  - Probestapel nach 16.1 (synthetische Seiten, Trennblätter aus 27.5) in einem Testmandanten scannen; erwartete
    Dokumente und Seiten mit dem Stapelprotokoll vergleichen; Speichermessung nach 2.9.
  - Ergebnis in `docs/abnahme/09-probelauf.md`. **Gate Probelauf:** alle Dokumente korrekt, Bilanz stimmt.
  - Entscheid Fabian 19.12.2026: Kein Gate für das Go zu echten Belegen über Upload und Mail. Der Scan-Eingang
    wird erst nach erfolgreich ausgewertetem Probestapel genutzt; der SFTP-Dienst läuft weiter. Dies ist eine
    organisatorische Regel, keine technische Sperre.
  - Vorbereitung: PR #843 (Generator, Erwartungsdatei, Vergleichswerkzeug und Abnahmevorlage).
  - _Anforderungen: 2.9, 16.1_
  - _Abhängig von: 28.6, 28.10, 29.1_

- [x] 29.11 Geschäfts- und Steuerjahr nach Rechnungsdatum [Backend] [QA]
  - Gilt für alle in der Konfiguration genannten Mandanten, Standard urinet.
  - Vor dem Go am 18.12.2026 umsetzen und testen: Geschäftsjahr aus dem Rechnungs- bzw. Belegdatum
    bestimmen, nicht aus Eingangs- oder Importdatum; das Steuerjahr wird bei der Erfassung aus dem Datum vorbelegt
    und bleibt für eine begründete Korrektur änderbar. Vorbelegung und Änderung automatisiert prüfen.
  - Umsetzung und automatisierte Tests für Bestätigung, Generator, Metadatenänderung, Vollständigkeitsbericht,
    Jahresexport und Steuerjahr-Vorbelegung; der manuelle Steuerjahresabschluss bleibt bei Fabian offen.
  - Teilstand auf main geprüft: Bestätigung, Generator, Metadatenänderung, Vollständigkeitsbericht,
    Steuerjahr-Vorbelegung mit begründeter Korrektur sowie Dublettenentscheid sind bereits implementiert und
    automatisiert abgedeckt. Der Jahresexport ist mit einem synthetischen Eingang 2027 für einen Beleg von 2026
    ergänzt; ohne Belegdatum wird der Eingang in Schweizer Zeit weiterhin ausdrücklich als Vorbelegung kenntlich
    gemacht.
  - Regressionstests für Bestätigung, Vollständigkeitsbericht und Jahresexport; ein Beleg mit Datum 2026, der erst
    2027 eingeht oder importiert wird, muss in den Auswertungen dem Jahr 2026 zugeordnet bleiben. Steuerjahresabschluss
    vor dem Go manuell durch Fabian prüfen.
  - Eine fachliche Dublettenwarnung bleibt eine Warnung und verwirft nichts automatisch; die berechtigte Person kann
    den Beleg nach Requirement 11.6 manuell verwerfen.
  - _Anforderungen: 11.6, 12.1, 12.3, 16.5, 16.8_
  - _Abhängig von: 29.7, 29.8_

## Lokal vorbereitete Vorschläge (17.12.2026)

**Entschieden von Fabian am 17.12.2026 (#1484):** Umsetzung nach dem Go für Stufe B, mit synthetischen Belegen. Das Gate
30.1 gilt für den ersten Einsatz mit echten Belegen (29.15).

- [x] 29.12 Vorschlag beim Upload annehmen und verarbeiten [Backend, QA]
  - Formularteil `vorschlag` mit zweistufiger Prüfung, Höchstgrösse und Prüfsumme; Speicherung des Rohvorschlags;
    Verarbeitung ohne Aufruf des Sprachmodells, auch ohne KI-Freigabe (`VerarbeitungSpeichern`, `MetadatenExtraktion`);
    Rangfolge der Quellen; Nachführung von ADR-006 und der Verweise in Spec 01.
  - Korrekturquote je Herkunft; Korrekturen an lokal vorbereiteten Vorschlägen nicht als Beispiele speichern (17.7).
  - Szenarien und Tests: alle Fälle der Tabelle «Rangfolge und Gegenbeispiele» in design.md, dazu falsche Prüfsumme,
    mehrere Dateien, ohne KI-Freigabe, Wiederholung nach Fehlversuch, getrennte Quote, Ausschluss aus den Beispielen und
    zwei Mandanten; Nachweis, dass kein Modellaufruf erfolgt und ein Upload ohne Vorschlag sich wie bisher verhält.
  - _Anforderungen: 17.1, 17.2, 17.3, 17.4, 17.5, 17.7, 17.12_
  - _Abhängig von: 29.3_
- [x] 29.13 Herkunft im Eingangskorb anzeigen [Frontend, QA]
  - Kennzeichnung «lokal vorbereitet»; «bitte prüfen» nur bei Feldern unter der Schwelle; Benutzeranleitung nachführen.
  - _Anforderungen: 17.6_
  - _Abhängig von: 29.12_
- [x] 29.14 Lokal auswerten und hochladen [Backend, QA]
  - Kommando für die Vorschlagsdateien im gepackten JAR mit Profil `werkzeug` (echte Belege nur dort; Dev und Test nur
    mit ausdrücklich synthetischer Kennzeichnung). Die Vorbereitung erfolgt im Profil `lokal` mit einer dauerhaften
    PostgreSQL-Datenbank: Mandant anlegen, exportierte Mandantenkonfiguration einspielen, keine Belege importieren.
    Dieselbe Datenbank wird vom gepackten JAR zur Auswertung und Klassifizierung verwendet; kein zweiter
    Provisionierungsweg. Abbildung der Modellantwort,
    neue Betriebsart des Import-Werkzeugs und Anleitung für den Mac.
  - Tests: Trockenlauf ohne Upload, Wiederholung nach Abbruch, Quelllauf mit aufgehenden Zählern, Token-Datei mit
    falschen Rechten, Ausgaben ohne Dateinamen und Werte, fremde Modelladresse und fremder Modellport samt
    Eigentümerwechsel ab dem zweiten Dokument, gesperrte Portwiederholung nach abgeschnittener Antwort, JVM-Agent
    und weitere externe JVM-Steueroptionen über die Laufzeit-
    Argumentprüfung, synthetische Kennzeichnung in Dev/Test und Ablehnung ohne Markierung, gepacktes JAR darf
    unmarkierten Bestand auswerten, Originale und Vorschlagsdateien bleiben, temporäre Dateien verschwinden auch nach
    einem Fehler, Einspielen mit abweichender
    Freigabe oder Basisversion ausserhalb von `lokal` weiterhin abgelehnt, Datei und Modellantwort ergeben denselben
    `Rohvorschlag`; dabei fehlende und `null`-Sicherheit, Sicherheit als Text, Partnerangaben ohne eigene Sicherheit
    und ein Mandant mit aktiven Steuerkategorien.
  - Nachweis: Szenarien `@req-17.9` und `@req-17.10` in `features/produktivimport/lokaler-vorschlag.feature` und
    `features/produktivimport/quellen.feature`; Tests: `VorschlagKommandoTest`,
    `KonfigurationKommandoAusfuehrenTest`, `MetadatenExtraktionTest`, `VorschlagsdateiJsonTest`,
    `LokaleVorschlagAuswertungTest`, `VorschlaegeBefehlTest` und `docs/betrieb/lokale-vorschlaege-mac.md`.
  - _Anforderungen: 17.8, 17.9, 17.10, 17.11_
  - _Abhängig von: 29.12_
- [ ] 29.15 Vergleich und erster Einsatz [Fabian] [QA]
  - Beide Modelle mit synthetischen Belegen vergleichen, auch die falschen Werte über der Schwelle; danach ein kleiner
    echter Bestand durch Fabian mit Korrekturquote je Herkunft als Grundlage für den weiteren Einsatz.
  - _Anforderungen: 17.6, 17.7_
  - _Abhängig von: 29.13, 29.14; der Einsatz mit echten Belegen von 30.1_

## Welle 30 — Stichtag und Produktivimport (Fabian, nach den Gates aus Spec 01, Welle 31)
- [ ] 30.1 Gate Echtbelege [Fabian]
  - Geändert 28.11.2026 (entschieden von Fabian am 28.11.2026, Variante B; bisher «Entscheid #731 (Variante A, B
    oder C) liegt vor; die dann geltenden Voraussetzungen sind erfüllt (z. B. Spec 01, 5.11 Stufe B, 5.4
    Produktivbetrieb, 5.5 Sicherung, oder die Änderung von 16.15 und 16.17 durch den Entscheid)»): Das Archiv läuft
    auf Stufe B auf der bestehenden VPS (Spec 01, 16.17); die Gates aus Spec 01, Welle 31 sind mit Betriebsnachweis
    erfüllt und das Go/No-go (Spec 01, 31.8) ist «Go». Ausnahme seit Entscheid Fabian 11.12.2026: 31.6 ist kein Gate.
  - Probelauf mit wenigen echten Belegen auf Stufe B nach dem gesonderten Go für echte Belege; Messung nach 3.10 bleibt erforderlich.
  - Entscheid Fabian 19.12.2026: Upload und Mail sind ab diesem Go zulässig; Scan erst nach dem erfolgreich
    ausgewerteten Probestapel 29.10. Der SFTP-Dienst läuft weiter; die Einschränkung ist organisatorisch.
  - Ergebnis in `docs/abnahme/09-echtbelege.md` (ohne Inhalte und Nummern echter Belege).
  - _Anforderungen: 3.10, 16.2_
  - _Abhängig von: Spec 01: 31.8; für Scan zusätzlich 29.10_

- [ ] 30.2 Umstellung zum Stichtag [Fabian]
  - Stichtag 18.12.2026; die normalen Eingänge ohne Datumssperre für Belege jedes Datums aktivieren, auch für ältere
    Nachzügler nach dem Bestandsimport. Für den zeitlich gestaffelten Start gilt der Entscheid vom 19.12.2026 unten.
  - Die Prüfsummen- und fachliche Dublettenprüfung für Web-/Handy-Upload und Scan beibehalten; gleiche SHA-256 als `DUBLETTE`, fachliche Treffer als Warnung melden, nie automatisch verwerfen.
  - Geschäftsjahr nach Rechnungs- bzw. Belegdatum zuordnen und Steuerjahr daraus änderbar vorbelegen, nicht aus dem Eingangs- oder Importdatum; OD-15 bleibt zum bisherigen Termin.
  - Generatoren auf Archiv-Versand, Mac-Eingang einrichten, Weiterleitung an `<archiv-postfach>`, Scanprofile auf den
    Mandanten `urinet`.
  - Entscheid Fabian 19.12.2026: Upload und Mail sind ab dem gesonderten Go 31.8 zulässig; Scan erst nach dem
    erfolgreich ausgewerteten Probestapel 29.10. Der SFTP-Dienst läuft weiter; die Einschränkung ist organisatorisch.
  - _Anforderungen: 16.5, 16.8_
  - _Abhängig von: Spec 01: 31.8, 30.2a; für übrige Eingänge 30.1, für Scan zusätzlich 29.10_

- [x] 30.2a Jahresregel bei der Umstellung prüfen [Fabian] [QA]
  - Vor Aktivierung der normalen Eingänge den vor dem Go erbrachten Nachweis aus 29.11 prüfen: Geschäftsjahr nach Rechnungs- bzw. Belegdatum, Steuerjahr daraus vorbelegt und für begründete Korrekturen änderbar.
  - Automatisierter Nachweis: `docs/abnahme/09-jahresregel.md`; geprüft durch Fabian am 21.12.2026.
  - _Anforderungen: 16.8_
  - _Abhängig von: 29.11; Prüfung vor dem gesonderten Go 31.8_

- [ ] 30.3 Import des digitalen Bestands 2026 [Fabian] [QA]
  - Reihenfolge nach 16.3; je Quelle Trockenlauf, dann echter Lauf; Aliasse `<alias-startwerte>` vorher anlegen.
  - Eingangskorb und Dubletten abarbeiten; Quelle danach `ABGESCHLOSSEN` bzw. `LAUFEND`.
  - _Anforderungen: 16.3, 16.4_
  - _Abhängig von: 30.2, Spec 01: 31.9 (Restore-Probe auf Stufe B, ergänzt 28.11.2026)_

- [ ] 30.4 Papier 2026 scannen [Fabian]
  - Ordner für Ordner mit Deckblatt und Trennblättern; digital vorhandene Belege nur scannen, wenn unterschrieben
    oder mit Notiz; angehaltene Stapel sofort klären.
  - _Anforderungen: 16.3_
  - _Abhängig von: 30.3_

- [ ] 30.5 Abschluss [Fabian] [QA]
  - Vollständigkeitsbericht 2026: Lücken schliessen oder begründen (`<erwartete-luecken>`); Eingangskorb leer;
    Prüflauf ohne Abweichung; Jahresexport 2026 erstellen und an den Treuhänder; Spec 01, Aufgabe 5.8 im selben PR
    nachweisen.
  - Ergebnis in `docs/abnahme/09-abschluss.md`. **Gate Abschluss:** 16.6 erfüllt; danach Entscheid E5 (Papier).
  - _Anforderungen: 12.3, 16.6, 16.7_
  - _Abhängig von: 30.4_

## Ergänzung nach Entscheid Fabian vom 25.12.2026

- [x] 55.4 SFTP-Sitzungskontingent per App-Mail alarmieren [Backend]
  - Der SFTP-Dienst schreibt beim gedrosselten Alarm zusätzlich zum JSON-Ereignis atomar eine Markierung je Benutzer
    und Alarmfenster auf das gemeinsame Eingangs-Volume; sie überschreibt keine bestehende Markierung und ihr Inhalt
    umfasst nur Benutzerkennung, Zeitpunkt und Kontingent.
  - Das Backend übernimmt die Markierung im bestehenden App-Alarmweg idempotent, versendet nach Commit an den
    konfigurierten Empfänger bestehender App-Alarme und entfernt sie nach dem dauerhaften Vormerken.
    Fehlgeschlagene Mailzustellungen bleiben über den bestehenden Wiederholungsweg offen; der Alarmtyp
    `SFTP-Sitzungskontingent erreicht` und Mailtext sind neutral.
  - Tests: Markierung entsteht und wird durch die SFTP-Drosselung begrenzt; Backend erzeugt genau einen Alarm,
    wiederholt nach Versandfehler und entfernt die Markierung.
  - `docs/alarme.md:92` und `docs/betrieb/ueberwachung-stufe-b.md` (Gegenüberstellung und Zustellweg) nachführen.
  - Falls ein Liquibase-Changeset nötig ist, höchste Nummer auf `main` prüfen; Nummer 250 ist für SR-B6-05 reserviert.
  - _Anforderungen: 1.11_
- [x] 55.6 SFTP-Markierungen begrenzen und sicher verarbeiten [Backend]
  - Das Backend akzeptiert nur Markierungen aus einem Altersfenster von rund einer Stunde plus Toleranz und prüft je
    Benutzer höchstens 20 Dateien pro Takt. Verworfene Markierungen werden in einer wertefreien Warnung gezählt und
    zusammengefasst.
  - Dateizugriffe erfolgen, wo unterstützt, relativ zum geöffneten Verzeichnis; Dateien ohne `.json` werden entfernt.
  - Tests decken mehrere Vormerkstunden, die Prüfgrenze, die Warnungszählung und Dateien ohne JSON-Endung ab.
  - `docs/alarme.md:96` präzisieren; keine Changesets oder Betriebsdokumente ändern.
  - _Anforderungen: 1.11_

## Klassifizierung lokal zuerst (26.12.2026)
**Entschieden von Fabian am 26.12.2026 (Grundsätze, Requirement 18):** Erstklassifizierung für alle Eingänge auf dem
Mac mit LM Studio (Pull), kein automatischer Online-Fallback, Fallback per Knopf über die KI des Archivs bei
Infomaniak. Die Einzelheiten OD-L1 bis OD-L10 (design.md, «Klassifizierung lokal zuerst») hat Fabian am 26.12.2026
mit Aufgabe 56.1 entschieden (alle Empfehlungen übernommen); die Aufgaben 56.2 bis 56.8 warten nicht mehr darauf. Rolle **[Werkzeug]**: Code unter
`tools/` und Kommandos der lokalen Instanz (Profil `lokal`). Alle Tests mit synthetischen Belegen; echte Belege erst
nach 18.17.

- [x] 56.1 Entscheide OD-L1 bis OD-L10 [Fabian]
  - Entscheid Fabian 26.12.2026: alle Empfehlungen übernommen.
  - Entscheide in design.md eingetragen, offene Werte in requirements.md aufgelöst; Fehlercode-Namen bestätigt
    (`SPERRE_UNGUELTIG`, `DOKUMENT_GEAENDERT`, `VERSION_ABWEICHEND`), Changeset-Nummer bei Beginn von 56.3.
  - Betrifft die Kriterien 18.1, 18.3, 18.4, 18.7, 18.10, 18.12 und 18.15; umgesetzt werden sie mit 56.2 bis 56.8,
    darum ohne Anforderungszeile (sonst gälten sie mit diesem Haken als erfüllt).
- [x] 56.2 Modus je Mandant und Bereitstellung [Backend] [QA]
  - Mandanten-Einstellung nach OD-L1 (Inventar Spec 06); in «lokal zuerst» kein `KI_VORSCHLAG` nach der Verarbeitung,
    Zustand «bereitgestellt» mit Zeitpunkt, alle Eingänge (Upload, Mail, Scan samt Stapel, Gmail, Mac-Eingang,
    Import-Werkzeuge ohne Vorschlag); Requirement 17 und Generator unverändert.
  - Folgeänderungen: Spec 01, 16.7 und 16.20, ADR-012 und ADR-006 (Nachtrag 26.12.2026), `tech.md`, Regel 6.
  - Tests: je Eingang ein Szenario ohne Modellaufruf; Mandant «online» unverändert; zwei Mandanten mit verschiedenem
    Modus; Upload mit mitgeliefertem Vorschlag unverändert.
  - _Anforderungen: 18.1, 18.2, 18.19_
  - _Abhängig von: 56.1 (OD-L1, erfüllt), 29.12_
- [x] 56.3 Abholen, Sperre und Zurückschreiben [Backend] [QA]
  - Scope nach OD-L2 (Spec 01, 2.5 und Rechtematrix-Nachtrag ADR-009), Zugangsweg nach OD-L3, Endpunkte nach design.md,
    Sperrtabelle (neues Changeset, höchste Nummer auf `main` prüfen), Prüfung nach 17.2, Anwendung über
    `VorschlagNachbearbeitung`, Versionsprüfung nach OD-L6, Zugriffsprotokoll; Fehlercodes in Spec 01, design.md.
  - Tests: nur eigener Mandant, nur bereitgestellte Dokumente, Sperre läuft ab, zwei gleichzeitige Abholungen erhalten
    verschiedene Dokumente, Zurückschreiben nach Ablauf, nach Benutzeränderung und nach Bestätigung ergibt 409,
    Formatfehler 422, fremdes Token 403, Token mit anderem Scope 403, Lese-Token erreicht die Endpunkte nicht,
    Protokoll ohne Inhalte, kein Modellaufruf im Archiv.
  - _Anforderungen: 18.3, 18.4, 18.5, 18.6, 18.7, 18.10, 18.11, 18.16_
  - _Abhängig von: 56.1 (OD-L2 bis OD-L7, erfüllt), 56.2_
- [x] 56.4 «Online-Vorschlag anfordern» auch bei lokalem Vorschlag [Backend] [Frontend] [QA]
  - Erweiterung von Spec 01, 8.15 und Aufgabe 55.1: zulässig auch bei lokal vorbereitetem Vorschlag (Requirement 17
    und 18) und in «lokal zuerst»; Infomaniak über `KiPort`; ersetzt nicht bestätigte und nicht geänderte Felder,
    hebt Sperre auf, Herkunft «online», lokaler Rohvorschlag bleibt gespeichert; ohne KI-Freigabe 409
    `KI_NICHT_FREIGEGEBEN`; Beschriftung und Hilfe nachführen.
  - Tests: lokaler Vorschlag wird ersetzt, Benutzeränderung bleibt, gesperrtes Dokument danach 409 beim Zurückschreiben,
    Drossel, ohne Freigabe 409, Mandant «online» mit Vorschlag nach Requirement 17.
  - _Anforderungen: 18.13, 18.14, 18.19_
  - _Abhängig von: 56.2; Spec 01: 55.1_
- [x] 56.5 Anzeige im Eingangskorb [Frontend] [QA]
  - «wartet auf lokalen Vorschlag» mit Zeitpunkt; Herkunft «lokal vorbereitet» bzw. «online» sichtbar und für
    Screenreader angesagt; Bedienung bei 375 px; Benutzeranleitung nachführen.
  - _Anforderungen: 18.9, 18.14_
  - _Abhängig von: 56.2, 56.4_
- [x] 56.6 Werkzeug auf dem Mac [Werkzeug] [QA]
  - Neue Betriebsart der lokalen Instanz aus 29.14: abholen, lokal klassifizieren, zurückschreiben, Sperre freigeben,
    wenn LM Studio nicht bereit ist; Start als Benutzerdienst; Token aus dem Schlüsselbund (Spec 15, 9.1); Löschen der
    Daten nach OD-L8; Anleitung `docs/betrieb/lokale-vorschlaege-mac.md` ergänzen.
  - Tests: andere Modelladresse als `localhost` bricht ab, Archiv nicht erreichbar, LM Studio nicht erreichbar gibt
    Sperren frei, Ausgaben ohne Inhalte und Dateinamen, temporäre Daten nach Fehler entfernt, Datei aus 29.14 und
    Rückschreiben ergeben denselben `Rohvorschlag`.
  - _Anforderungen: 18.8, 18.12_
  - _Abhängig von: 56.3, 29.14_
- [ ] 56.7 Kennzahlen und Sicherheitsprüfung [Backend] [QA]
  - Kennzahlen nach 18.15 und OD-L10 samt geschätzten eingesparten Tokens und App-Alarm nach 24 Stunden; Prüfbereich in Spec 13 (18.18) mit Prüfbericht; Bedrohungsmodell nachführen.
  - _Anforderungen: 18.15, 18.18_
  - _Abhängig von: 56.3, 56.4_
- [ ] 56.8 Einrichtung und Abnahme [Fabian] [QA]
  - Token ausstellen, Werkzeug einrichten, Mandanten auf «lokal zuerst» umstellen; Probe mit synthetischen Belegen über
    jeden Eingang, Mac aus und wieder an, Online-Vorschlag auf Knopfdruck; danach echte Belege nach 18.17; Auswertung
    nach OD-L10. Ergebnis in `docs/abnahme/09-lokal-zuerst.md` (ohne Inhalte echter Belege).
  - _Anforderungen: 18.17_
  - _Abhängig von: 56.5, 56.6, 56.7, 29.15, 30.1_
