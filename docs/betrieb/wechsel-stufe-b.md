# Wechsel von Stufe A auf Stufe B

Drehbuch für den geplanten Wechsel am 17.12.2026 (Entscheid Fabian 11.12.2026, Spec 01, Aufgabe 31.7). Stufe B
ist der Produktivbetrieb auf derselben VPS, nicht eine zweite Maschine (Entscheid Fabian vom 28.11.2026, Variante B).
Dieses Dokument ist eine Arbeitsanleitung, kein Betriebsnachweis und keine Freigabe für echte Belege.
Betriebsnachweise gehören in die
[Wechselprotokoll-Vorlage](../abnahme/wechsel-stufe-b-vorlage.md), ausserhalb des Repos. Keine Betriebswerte,
Geheimnisse, Beleginhalte oder personenbezogenen Angaben hier eintragen.
Die noch fehlenden Bedienwege und zuständigen Repositories sind in
[Offene Bedienwege](./offene-bedienwege.md) nach Bedarf geordnet.
Nach dem Go ergänzt die [Checkliste für die erste Woche](./hypercare-erste-woche.md) dieses Drehbuch.

**Terminblocker:** Der Repo-Stand und die übrigen Termine in `tasks.md` und `start-echtbelege.md` nennen weiterhin
spätere Richtwerte für mehrere Voraussetzungen und den synthetischen Probelauf. Dieser Auftrag ändert sie nicht.
Der Wechsel am 17.12. darf nur stattfinden, wenn Fabian diese Terminabweichung geklärt hat und sämtliche
Voraussetzungen tatsächlich vorliegen; andernfalls bleibt es beim No-go.

## Stand und harte Voraussetzungen

**Stand der Quellen am 10.12.2026 – nicht auf der VPS oder im Infra-Repo verifiziert.** Damals waren in `tasks.md`
31.2–31.7 offen; nach Entscheid vom 16.12. genügen für 31.4 beim Wechsel der A-Lauf für `urinet`;
Zweitkopie und private Abdeckung folgen auf B vor echten Belegen. Alarme für fehlgeschlagene Aufträge 31.5 folgen nach dem Wechsel
vor echten Belegen; bis dahin täglich manuell prüfen. 31.6 darf nach dem Start folgen. PR #757 war ein Draft und noch nicht gemergt. Sein
Diff schlägt Stufe B, den produktiven Bucket-Präfix ohne Höchstfristen, neue Daten-/Arbeits-Volumes und
`ARCHIV_RESTORE_QUELLSTUFE: B` für die spätere B-Probe vor. Das ist ein Vorschlag, kein ausgerollter Stand.
Die Haupt-Compose-Datei auf `main` beschreibt weiterhin Stufe A. #757 wird hier weder geändert noch als freigegeben
behandelt. Das Budget beträgt nach Fabians Entscheid vom 12.12.2026 3040 MiB / 1.7 CPU. Der Deploy-Workflow auf
`main` enthält bereits Werkzeug-Image und Budget; vor dem Deploy müssen Fabian und Infra die tatsächliche
Policy, Image-Übergabe und Netzkonfiguration des Werkzeug-Dienstes sowie den Deploy-Stand nachweislich prüfen.

Zusätzlich besteht ein Status-Widerspruch, der vor dem Probe-Gate geklärt werden muss: Die Beschreibung von #757
sagt, der Restore-Dienst fehle und werde in #781 ergänzt; auf `main` ist Aufgabe 31.13 jedoch abgehakt und
`deploy/probe/compose.yml` enthält bereits den Dienst `restore`. Weder dieser Repo-Stand noch ein PR-Text belegt,
welche Compose-Kopie im Infra-Gate liegt oder was dort tatsächlich ausgerollt ist.

Vor dem Wechsel müssen die geltenden Nachweise und Freigaben zu 31.2–31.5, 31.10 und Spec 09, 29.10 vorliegen, ausgenommen die ausdrücklich auf vor den ersten echten Belegen verschobenen Nachweise. Auf dem
hier geprüften Repo-Stand sind 31.3, 31.12 und 31.13 in `tasks.md` abgehakt; 31.2, 31.4–31.6, 31.11, 31.14 und
31.15 sind offen. Ein Aufgabenhaken ersetzt nicht den für diesen Wechsel nötigen Betriebsnachweis. Die lokale
Vorbereitungsarbeit, ein CI-Lauf, eine gelesene Compose-Datei oder ein PR-Text gelten
nicht als Betriebsnachweis.

| Voraussetzung / offene Lücke | Erwarteter Nachweis vor dem Start |
| --- | --- |
| 31.2 und PR #757 | Geprüfter, grüner Draft; Merge in Schritt 9. B-Konfiguration und freigegebener Leerstartweg stimmen mit dem Deploy-Bundle überein. |
| 31.3 / 1.10 | Speichermessung und Schutzprüfung auf der VPS bestanden; Netze, Ports und Secret-Zuordnung tatsächlich geprüft. |
| 31.4 | Der erfolgreiche Stufe-A-Lauf für `urinet` vom 15.12. genügt für den Wechsel; Zweitkopie und private Abdeckung auf B vor echten Belegen nachweisen. |
| 31.11–31.15 | Die übrigen Voraussetzungen und Nachweise bleiben unverändert; offene Punkte siehe [Offene Bedienwege](./offene-bedienwege.md). |
| 31.5 | Übrige Überwachung und Alarmierung vor dem Wechsel nachweisen; nur den Alarm für fehlgeschlagene Aufträge nach dem Wechsel und vor echten Belegen nachweisen, bis dahin täglich manuell prüfen. |
| 31.10 | Im Infra-Repo dokumentiertes eigenes Netz für Traefik und Archiv. Die Aufgabenliste sagt, es sei umgesetzt und ausgerollt; dieser Text hat das nicht geprüft. |
| Probe-Compose-Kopie | Die Compose-Abweichung ist mit infomaniak-vps#46 behoben und die Server-Prüfsumme bestätigt. Bei erneutem Drift abbrechen. |
| `ARCHIV_RESTORE_QUELLSTUFE` | Auf `main` steht derzeit `A`. Der PR-Diff schlägt `B` vor. Für die letzte Stufe-A-Probe muss die Quelle `A` sein; für die Probe nach dem Wechsel (31.9) muss `B` gelten. Tatsächlicher Wert in der Gate-Kopie und Wechselzeitpunkt sind nicht belegt. |
| Produktiver Bucket | `tools/wechsel/s3.py` bietet Anlage und Leseprüfung für Versionierung, Object Lock und Bucket Policy (Deny auf `s3:BypassGovernanceRetention`). Es wurde kein echter Bucket angelegt oder geprüft; Projekt-/Zielzuordnung bleibt vor Nutzung separat zu belegen. |
| Zeitstempeldienste | Die Repo-Compose-Datei enthält `sgpki,freetsa`; das belegt weder Erreichbarkeit noch einen erfolgreichen produktiven RFC-3161-Stempel. Das erste produktive Manifest mit beiden Zeitstempeln ist nachzuweisen. |
| Test-/Produktivinventar | `tools/wechsel_pruefen.py` vergleicht Archiv- und Keycloak-Datenbankbestände, aber nicht Buckets, Dokumente, tatsächliche Rollenzuweisungen oder andere Identitätsquellen. Dafür sind vollständige, getrennte Nachweise nötig. |
| Ein-/Ausgangsstopp und Bereinigung | Repo-Werkzeuge unter `tools/wechsel/` bieten Trockenläufe und explizite Schalter. Vor Ausführung bleiben freigegebene Compose-Dateien, Projekt, Rechnername, Inventare, geschützte Bucket-Namen/Präfixe, Zugangsdaten-Dateien und Betriebsfreigaben ausserhalb des Repos erforderlich. Lokale Attrappen-Tests sind kein Betriebsnachweis. |

**Fehlt ein Eintrag oder Nachweis, wird der Wechsel nicht begonnen.** Die Arbeitsanleitung darf nicht durch Annahmen,
einen erfolgreichen lokalen Test oder einen grünen PR-Check in einen Betriebsnachweis umgedeutet werden.

**Zeitplan (Entscheide Fabian vom 16.12.2026):** Kein letzter Stufe-A-Deploy. Dem Schreibstopp
folgen nach Ablauf der Frist und sämtlicher Sperren die Bereinigung und der B-Deploy. Prüfliste Betrieb, passiver ZAP-Lauf und Freigabe des Abschlussberichts zu 44.7 sind vor echten Belegen
nachzuweisen. Zweitkopie und private Restore-Abdeckung sowie der Alarm für fehlgeschlagene Aufträge 31.5 folgen ebenfalls vor den ersten echten Belegen;
bis zum Alarm für fehlgeschlagene Aufträge täglich manuell prüfen. Ein Go ohne echte Belege gibt keine Eingänge frei. Der aktive
Penetrationstest folgt nach 44.7 und Behebung der hohen Befunde; 31.6 darf nach dem Start folgen. Siehe
[Go/No-go](./go-no-go-18-12.md). Das Datum allein belegt den Ablauf der Frist und Sperren nicht.

## Reihenfolge nach Tagen

Die Dauer jedes Schritts ist vor dem Fenster von den Zuständigen festzulegen und bei der Durchführung zu messen;
es liegen hier keine belastbaren Dauern vor. Wartezeiten sind keine Freigabe. Die
[Wechselprotokoll-Vorlage](../abnahme/wechsel-stufe-b-vorlage.md#zeitlinie-und-rollback-entscheid)
hält Ist-Dauer, Ergebnis und Rollback-Entscheid je Schritt fest.

| Termin / Schritt | Zuständig | Dauer | Abbruchkriterium | Rückweg / Rollback-Entscheid |
| --- | --- | --- | --- | --- |
| 16.12. Probelauf 29.10 und Wechselvoraussetzungen prüfen | Fabian / Infra / QA | offen; messen | Geltender Pflichtnachweis fehlt oder ist rot | Kein Wechsel; A nur mit Testdaten. Der A-Lauf für `urinet` genügt für den Wechsel; Zweitkopie und privater Mandant auf B vor echten Belegen. |
| 16.12. Sender pausieren, Schreibstopp und letzten Upload nach Schritt 3 bestätigen | Fabian / Infra | offen; messen | Sender oder Eingang schreibt, Stopp oder Zeitpunkt nicht belegt | Keine Bereinigung; Stopp herstellen und Frist ab letztem Upload neu bestimmen. Rückkehr zu A-Testbetrieb nur nach Fabians Entscheid. |
| 17.12. Vorprüfung und Inventar; kein letzter A-Deploy nach Schritten 4–5 | Fabian / Infra / QA | offen; messen | Gate, vollständiges Inventar, CI oder durchgehender Schreibschutz fehlt; neuer Upload | Vor Bereinigung abbrechen; A-Testbetrieb nur nach Fabians Entscheid. Bei neuem Upload Frist neu bestimmen. |
| 17.12. Frist und Freigabe nach Schritt 6 | Fabian / Infra | mindestens 24 Stunden seit letztem Upload und bis alle Sperren abgelaufen sind; tatsächliche Dauer belegen | Frist, Sperre oder Herkunft unklar; Freigabe fehlt | Keine Löschung; Eingänge geschlossen halten und Wechsel verschieben. |
| 17.12. Test-Buckets und Eingang bereinigen, B-Volumes vorprüfen, produktiven Bucket bereitstellen, Schritte 7–8 | Fabian / Infra | offen; messen | Teilfehler, aktive Sperre, unvollständiges Inventar oder falsches Ziel | Nach Beginn der Bereinigung keine weiteren Löschungen; A ist nicht unverändert. Fabian entscheidet über synthetischen Neuaufbau oder Fortsetzung nach Klärung. |
| 17.12. B-Deploy, frischen Bestand und Identitäten prüfen, alte A-Volumes nach Schritt 9 entfernen, Schritte 9–10 | Fabian / Infra | offen; messen | Deploy, Health, Schutz, Anmeldung oder Zielabgleich fehlerhaft | Eingänge geschlossen halten; Korrektur per PR und neuer Deploy, kein Rückbau auf A. Ein Image-Rollback stellt weder Daten noch Compose wieder her. |
| Nach B-Deploy Sicherung und Zeitstempel prüfen; Zweitkopie, private Restore-Abdeckung und Alarme für fehlgeschlagene Aufträge vor echten Belegen nachweisen | Fabian / Infra | offen; messen | Pflichtnachweis für den jeweiligen Entscheid fehlt | Eingänge geschlossen halten; 31.9 folgt erst nach gesondertem Echtbeleg-Go und Probelauf. Bis zu Alarmen für fehlgeschlagene Aufträge täglich manuell prüfen. |
| 18.12. [Öffentlichen Rauchtest](./rauchtest-go.md) und Go/No-go ohne echte Belege nach Schritt 13 | Fabian / Infra / QA | offen; messen | Fehlender Schutz, Rauchtestfehler oder fehlender Pflichtnachweis | No-go; Eingänge geschlossen halten, Fabian entscheidet über Korrektur und Termin. Kein automatischer Rückbau auf A. |

Alle Befehle gelten ab dem Wurzelverzeichnis des jeweils genannten freigegebenen Checkouts. Werte in `<…>` stammen
aus freigegebenem Inventar, Betriebsverfahren oder dort genannten Variablen und Secret-Dateien; sie sind vor dem
Aufruf zu ersetzen, nie ihre geheimen Inhalte in Argumente, Ausgaben oder Protokolle übernehmen.
Das Compose-Projekt dieses Repos heisst `archiv`; die tatsächlich verwendete Compose-Datei und der unabhängig
bestätigte Rechnername stehen im geschützten Infra-Verfahren. Ein Prüfkommando ist kein Freigabebeleg.

**Schreibschutz über Deploy und Probe:** Der Deploy startet `api` und `sftp`; das Probe-Gate startet die zuvor
gestoppte API nach der Probe wieder. Ein anschliessender Stopp schliesst ein Schreibfenster nicht rückwirkend.
Vor einem A- oder B-Deploy beziehungsweise einer Probe nach dem Schreibstopp muss Infra einen unabhängig wirksamen,
freigegebenen Schutz für **alle** Eingänge und schreibenden Worker auch während Start und Health-Prüfung nachweisen.
Ein solcher vollständiger Bedienweg ist hier nicht belegt. Fehlt er, Deploy beziehungsweise Probe nicht starten.
Das Manifest läuft gemäss `archiv.manifest.zeitplan` täglich um 03:30 Uhr in `Europe/Zurich` und gemäss
`archiv.manifest.beim-start` beim API-Start, falls ein Lauf fällig ist, auch ohne Uploads. Jedes neue Stufe-A-Manifest
trägt eine eintägige Sperre: Läuft die API weiter oder wird sie gestartet, kann sich die Bereinigung
bis zum Ablauf der neuen Sperre verschieben. Deshalb API und SFTP vor 03:30 stoppen und gestoppt halten;
die tatsächlichen Sperren vor der Bereinigung prüfen.
Nach jedem erlaubten Start den Stopp gemäss Schritt 3 wiederherstellen und nachprüfen; jede neue Schreibaktivität
oder ein unklarer letzter Upload setzt die Frist für die betroffenen Buckets neu.
`tools/wechsel/eingang.py` stoppt beziehungsweise startet nur die beiden Compose-Dienste und prüft deren
Laufstatus. Es setzt keinen dauerhaften Schreibschutz, pausiert keine externen Sender und schützt nicht vor
einem späteren Neustart. Auch ein lesender Rauchtest braucht eine erreichbare API: Ein freigegebener,
unabhängig wirksamer Schutz muss bei jedem dafür nötigen Start bereits bestehen.

## Vorprüfung – vor dem Wartungsfenster

Im Repo-Checkout prüft `python3 tools/pruefe_betriebsverweise.py` die erfassten Pfade, Skriptoptionen und
Markdown-Anker dieses Drehbuchs und der drei zugehörigen Betriebsdokumente. Die Prüfung kontrolliert nur den
Repo-Stand und ersetzt weder Betriebsnachweise noch die Prüfung der tatsächlich verwendeten Infra-Kopien.

1. **Fabian / QA – Wechsel-Gates prüfen.** In `docs/betrieb/start-echtbelege.md` die für den Wechsel geltenden
   Vorbedingungen prüfen; die ausdrücklich verschobenen Nachweise bleiben vor echten Belegen offen. Für die Wechselvorbereitung zusätzlich im Repo die offenen Abhängigkeiten
   nachsehen:

   ```sh
   git status --short --branch
   ```

   **Erwartet:** keine unbeabsichtigten lokalen Änderungen; der zu deployende Stand und seine Nachweise werden
   separat festgehalten. Dieser Befehl liest nur den lokalen Checkout und beweist nichts über Betrieb, VPS oder
   Merge-Status. **Abbruch:** ein offener Gate-Nachweis, eine ungeklärte Abweichung oder ein bereits gemessenes
   verfehltes Leistungsziel ohne Fabians Entscheid. Eine noch ausstehende Messung 31.6 verhindert den Wechsel nicht.

2. **Fabian / Infra – PR #757 und den Deploy-Stand prüfen.** Nur lesen:

   ```sh
   gh pr view 757 -R Urinet-ch/dokumentenmanagement --json state,isDraft,headRefName,baseRefName,mergeStateStatus,statusCheckRollup
   ```

   **Vor dem Wartungsfenster:** den aktuellen Draft-/Head- und CI-Stand prüfen; #757 bleibt bis zum Wechsel Draft.
   Den PR erst im Wartungsfenster unmittelbar vor dem Deploy in Schritt 9 mergen. Ein früherer Merge könnte dazu
   führen, dass ein anderer Deploy Stufe B vor der Bereinigung ausrollt. Den Diff nach dem Merge nochmals gegen die
   aktuelle Compose-Datei und die dazugehörige Infra-Konfiguration abgleichen. Der PR-Diff ändert
   `deploy/probe/compose.yml`; die Gate-Kopie muss für Stufe A beziehungsweise B separat abgestimmt werden.

3. **Fabian / Infra – synthetischen Probelauf und Schreibstopp bestätigen.** Den Probelauf nach Spec 09, 29.10, mit
   dem freigegebenen Ablauf aus Spec 09 abschliessen. Alle Befehle dieses Schritts auf dem freigegebenen Zielrechner
   an dessen lokaler Konsole ausführen, in einem Checkout genau des freigegebenen Repo-Stands mit der
   dazugehörigen Compose-Datei. Niemals aus dem Copilot-Worktree auf einem anderen Rechner oder über SSH/TCP
   ausführen. Docker-Kontext muss auf den lokalen Unix-Socket zeigen; `DOCKER_HOST` und `DOCKER_CONTEXT` bleiben
   unset. Das Werkzeug liest `.env` neben der Compose-Datei ausdrücklich ein und übernimmt keine Variablen aus
   der Shell. Den Hostnamen des freigegebenen Zielrechners vorab unabhängig bestätigen und am Zielrechner
   mit `hostname` abgleichen. In den Befehlen den bestätigten Namen ausdrücklich eintragen, nicht dynamisch
   `$(hostname)` einsetzen. Erst Trockenlauf:

   ```sh
   python3 -m tools.wechsel.eingang stoppen \
     --compose-datei <freigegebene-compose-datei> --projekt archiv \
     --rechner-bestaetigen <vorab-bestaetigter-rechnername>
   ```

   Der Trockenlauf prüft Compose-Datei, lokales Ziel, Projekt und vorhandene Container für beide Eingänge. Nur bei
   passendem Projekt und lokalem Hostnamen ausdrücklich stoppen:

   ```sh
   python3 -m tools.wechsel.eingang stoppen \
     --compose-datei <freigegebene-compose-datei> --projekt archiv \
     --rechner-bestaetigen <vorab-bestaetigter-rechnername> --ausfuehren
   ```

   Das Werkzeug stoppt ausschliesslich `api` und `sftp`, prüft vorher, dass beide Compose-Dienste definiert und
   Container im angegebenen Projekt vorhanden sind, und meldet das bestätigte Ziel. Falscher Rechner, falsches
   Projekt oder fehlende Container bedeuten Fehler, nie Erfolg. Externe Upload- und Import-Sender zusätzlich über
   ihren freigegebenen Weg pausieren. Den Schreibstopp schliesslich mit `pruefen-gestoppt` am selben Rechner,
   Projekt und Compose-Stand verifizieren. Danach im Wechselprotokoll Zeitpunkt und Zähler festhalten und
   unabhängig prüfen, dass kein Upload mehr angenommen wird. **Erwartet:** letzter Upload ist bekannt, beide
   Dienste und alle externen Sender sind gestoppt, seit dem letzten Upload ist mindestens ein Tag vergangen.
   **Abbruch:** Zielprüfung, Stopp oder Nachprüfung schlägt fehl, ein Eingang schreibt noch, der Zeitpunkt ist
   unklar oder es kam nach dem Stopp ein Upload. Die Frist beginnt dann für betroffene Test-Buckets neu.

   Schreibstopp am selben freigegebenen Rechner, mit demselben Projekt und derselben Compose-Datei prüfen:

   ```sh
   python3 -m tools.wechsel.eingang pruefen-gestoppt \
     --compose-datei <freigegebene-compose-datei> --projekt archiv \
     --rechner-bestaetigen <vorab-bestaetigter-rechnername>
   ```

4. **Fabian / Infra – Zustand und Rückweg vorab festhalten.** Im Wechselprotokoll Zuständigkeiten, Wartungsfenster,
   Freigabeweg, Status der anderen Apps und das externe Infra-Verfahren für Probe-Gate und Deploy referenzieren.
   Alle Stufe-A-Daten müssen synthetisch oder anonymisiert sein; geschwärzte echte Belege sind echte Belege. Die
   Zugangsdaten sowie Daten- und Manifest-Schlüssel bleiben bestehen. Nur das Testschlüsselpaar des
   Sicherungsfunktionstests wird verworfen; Probe- und produktive Schlüssel bleiben davon getrennt.
   **Erwartet:** bestätigte Zuständigkeiten und ein konkret verfügbarer Rückweg vor dem irreversiblen Schritt.

5. **Fabian / Infra – vollständiges Inventar erstellen.** Vor jeder Bereinigung alle Mandanten und
   Stufe-A-Buckets samt Versionen und Löschmarken, Testbenutzer, Rollen, API-Tokens, Webseiten-Schlüssel, Volumes und
   Scan-Eingang erfassen. Auch deaktivierte, widerrufene, abgelaufene und nicht zuordenbare Einträge einbeziehen.
   Sollbestand ausserhalb des Repos freigeben; IDs/Zähler statt Namen, Inhalte oder Geheimnisse protokollieren.
   **Erwartet:** Vollständigkeit und Herkunft sind geklärt; keine Lücke wird durch einen leeren Teilbestand
   erschlossen. **Abbruch:** unklare Herkunft, externe Identitätsquelle, unvollständige Auflistung oder fehlende
   Leseberechtigung.

   Für den Datenbankteil stellt das Werkzeug einen lesenden Abgleich bereit. Service-Aliase und freigegebener
   Sollbestand kommen aus dem geschützten Betriebsverfahren und gehören nicht in dieses Repo:

   ```sh
   python3 tools/wechsel_pruefen.py \
     --archiv-service <freigegebener-archiv-leseservice> \
     --keycloak-service <freigegebener-keycloak-leseservice> \
     --soll <pfad-zum-freigegebenen-sollbestand>
   ```

   `0` bedeutet nur, dass die von diesem Werkzeug gelesenen Datenbankbestände dem Soll entsprechen; `1` ist eine
   Abweichung, `2` eine unvollständige Prüfung. Das Werkzeug prüft keine Buckets oder tatsächlichen
   Rollenzuweisungen und ersetzt weder das vollständige Inventar noch die manuelle Berechtigungsprüfung. Ein anderer
   Exit-Code oder ein unvollständiger Snapshot bedeutet **Abbruch**.

## Wechsel im Wartungsfenster

**17.12. vor Schritt 6:** Kein letzter Stufe-A-Deploy (Entscheid Fabian 16.12.2026). Den
Schreibstopp erneut bestätigen und vor der Bereinigung sämtliche tatsächlichen Sperren prüfen.

6. **Fabian – finale Freigabe vor Datenverlust.** Gegen Wechselprotokoll und die obige Tabelle prüfen, dass alle
   Tore grün und die letzte Stufe-A-Probe abgeschlossen sind. Vor dem Löschen kontrollieren, dass keine echten
   Belege auf Stufe A liegen. Die folgenden Werkzeuge sind Bedienhilfen, keine Freigabe: sie prüfen weder die
   Echtheit der Inventare noch die Betriebsfreigaben. **Erwartet:** Fabian erteilt die dokumentierte Freigabe für
   die Bereinigung. **Abbruch:** jeder offene Punkt, neue Schreibaktivität, nicht abgelaufene Sperre oder
   Widerspruch zwischen Inventar und Datenbank.

   > **PUNKT OHNE RÜCKKEHR – Beginn der Bereinigung.** Das erste Leeren/Löschen eines Stufe-A-Buckets oder das
   > Verwerfen der Stufe-A-Datenbanken ist endgültig. Ein Image-Rollback stellt weder Objekte noch Datenbanken,
   > Volumes oder die frühere Compose-Konfiguration wieder her. Nicht mit dem produktiven oder Probe-Bucket
   > verwechseln; nie Governance-Bypass oder Inhaber-Zugang verwenden.

7. **Fabian / Infra – Stufe-A-Testdaten bereinigen.** Nur die vollständig inventarisierten Test-Buckets verwenden.
   Die Schutzdatei ausserhalb des Repos muss geschützte Vollnamen und Präfixe explizit mit Typ enthalten (je Zeile
   `bucket:<vollständiger-bucket-name>` oder `prefix:<vollständiger-bucket-präfix>`), mindestens:

   ```text
   bucket:urinet-archiv-urinet
   prefix:urinet-archiv-p-
   ```

   Weitere produktive Bucket-Namen als `bucket:`-Einträge ergänzen; niemals den allgemeinen Produktiv-Präfix
   `urinet-archiv-` als Schutzregel verwenden, da dieser auch die erlaubten Stufe-A-Test-Buckets umfasst. Die
   Prüfung verlangt genau den vollständigen produktiven Bucket und Probe-Präfix; `urinet-archiv-a-<code>` bleibt
   bereinigbar, der Probe-Präfix ist gesperrt; das Werkzeug lehnt Schutzpräfixe ab, die Stufe-A-Test-Buckets
   einschliessen. Die freigegebene exakte Test-Bucket-Liste (ein Bucket je Zeile)
   ebenfalls ausserhalb des Repos bereitstellen. Zugangsdaten stehen ausschliesslich in
   einer AWS-Credentials-Datei mit Modus 600 und Abschnitt `[default]` (`aws_access_key_id`,
   `aws_secret_access_key`, optional `aws_session_token`); keine Schlüssel in Umgebungsvariablen oder Argumente
   kopieren. Alle S3-Befehle in diesem Schritt auf dem freigegebenen Operator-Arbeitsplatz mit AWS CLI und Zugriff
   auf die Credential-, Endpoint- und Inventardateien ausführen, nicht per SSH/TCP auf dem Zielrechner.
   Der Endpoint steht allein in einer Datei; HTTP ist nur für Loopback zulässig. Region und Endpoint kommen aus
   dem freigegebenen Verfahren. Zuerst Trockenlauf, Zähler und Zielbestand prüfen:

   ```sh
   python3 -m tools.wechsel.s3 test-buckets-leeren \
     --zugangsdaten-datei <credentials-datei> --endpoint-datei <endpoint-datei> --region <region> \
     --bucket-liste <inventar-datei> --schutzliste <schutzdatei>
   ```

   Das Werkzeug akzeptiert nur den festgelegten Stufe-A-Testpräfix, schützt die angegebenen vollständigen
   Produktivnamen und Probe-Präfixe und zeigt keine Zugangsdaten an. Erst nach Freigabe exakt derselben Dateien
   ausdrücklich löschen:

   ```sh
   python3 -m tools.wechsel.s3 test-buckets-leeren \
     --zugangsdaten-datei <credentials-datei> --endpoint-datei <endpoint-datei> --region <region> \
     --bucket-liste <inventar-datei> --schutzliste <schutzdatei> --loeschen
   ```

   Das Werkzeug zeigt für jeden Bucket Anzahl der Versionen, Löschmarken und unvollständigen Multipart-Uploads an;
   es listet diese paginiert, bricht Multipart-Uploads ab, löscht Versionen ohne Governance-Bypass-Option, prüft
   danach erneut auf verbliebene Objekte und Uploads und löscht erst dann den leeren Bucket. Ein S3-Fehler oder
   aktive Sperre kann auftreten, nachdem frühere Versionen oder Multipart-Uploads bereits gelöscht wurden. Nicht
   mit Bypass fortfahren: Uploads weiter gestoppt halten, vollständiges Inventar für betroffene Buckets erneut
   erstellen, Trockenlauf prüfen und Löschung nach Ablauf der Sperren wiederholen. Nach Teilfehlern nur noch
   existierende, inventarisierte Test-Buckets in die erneute Bucket-Liste aufnehmen; bereits gelöschte Buckets
   nicht erneut listen. Keine `--loeschen`-Option verwenden, bevor alle Sperren abgelaufen sind und der letzte
   Upload mindestens einen Tag zurückliegt.

   Vor dem Deploy die Stufe-A- und freigegebene Stufe-B-Compose-Datei auf richtige Stufen und drei getrennte,
   bislang nicht angelegte Daten-, Arbeits- und OCR-Volumes prüfen. Gemäss #757 bleibt `archiv_eingang` in A und
   B identisch; dieses Volume wird vom Werkzeug absichtlich weder als neu verlangt noch gelöscht:

   ```sh
   python3 -m tools.wechsel.volumen pruefen \
     --stufe-a-compose <stufe-a-compose> --stufe-b-compose <freigegebene-stufe-b-compose> \
     --projekt archiv --rechner-bestaetigen <vorab-bestaetigter-rechnername>
   ```

   Nur wenn beide Compose-Dateien die erwartete Stufe (`A` bzw. `B`) und alle drei frischen B-Volumes korrekt
   ausweisen, kann der freigegebene Deploy-Weg sie leer neu anlegen. Das Werkzeug akzeptiert ausschliesslich das
   Projekt `archiv`, die festgelegten A-/B-Volume-Namen und eine Rechnerbestätigung, die mit dem lokalen Hostnamen
   übereinstimmt; den bestätigten Zielrechnernamen vorher ausserhalb des Repos feststellen. Die Prüfung führt keinen
   Deploy aus.
   Eingangsdaten werden ausserhalb des Werkzeugs nach Inventar geprüft und nur über den freigegebenen Bedienweg
   geleert; das gemeinsame Eingangs-Volume bleibt bestehen. `volumen pruefen` und `alte-entfernen` auf der lokalen
   Konsole des freigegebenen Zielrechners, mit lokalem Docker-Socket und der dort freigegebenen Compose-Kopie,
   nicht auf dem Operator-Arbeitsplatz oder über SSH/TCP ausführen. **Nach Schritt 9**, nach erfolgreichem
   B-Deploy, wenn die B-Volumes existieren und die A-Volumes an keinem Container mehr hängen, den Trockenlauf
   ausführen:

   ```sh
   python3 -m tools.wechsel.volumen alte-entfernen \
     --stufe-a-compose <stufe-a-compose> --stufe-b-compose <freigegebene-stufe-b-compose> \
     --projekt archiv --rechner-bestaetigen <vorab-bestaetigter-rechnername>
   ```

   Erst nach erneutem Zielabgleich tatsächlich entfernen:

   ```sh
   python3 -m tools.wechsel.volumen alte-entfernen \
     --stufe-a-compose <stufe-a-compose> --stufe-b-compose <freigegebene-stufe-b-compose> \
     --projekt archiv --rechner-bestaetigen <vorab-bestaetigter-rechnername> --loeschen
   ```

   Dieser Teil von Schritt 7 folgt zeitlich auf Schritt 9; der frische B-Start setzt die Entfernung der alten
   A-Volumes nicht voraus. Die Bereinigung ist erst nach deren bestätigter Entfernung vollständig.
   Erfolg: `Drei A-Volumes entfernt oder bereits entfernt`; bei Fehler keine weiteren Löschungen, Ziel,
   Labels und Containerbindungen erneut prüfen. Das Werkzeug entfernt nur die drei unbenutzten
   A-Volumes, deren Projekt- und Alias-Labels stimmen; es entfernt keine Container, Secrets, das gemeinsame
   Scan-Eingangs- oder B-Volumes. Bereits entfernte A-Volumes gelten beim Wiederholungslauf als erledigt;
   verbleibende werden weiterhin anhand von Labels und Containerbindungen geprüft. Keycloak- und Archivbestand
   nach dem Deploy mit `tools/wechsel_pruefen.py` gegen den freigegebenen Sollbestand für den frischen Stufe-B-Start
   prüfen.
   Das Testschlüsselpaar des Sicherungsfunktionstests nach Req 16.19 separat über den freigegebenen Weg verwerfen;
   Zugangsdaten sowie Daten-/Manifest-Schlüssel bleiben bestehen. Produktive und Probe-Schlüssel nicht anfassen.

   **Erwartet:** sämtliche Stufe-A-Testdaten dürfen verworfen werden; nichts muss daraus erhalten oder übernommen
   werden. Nur bestätigte Testdaten sind verworfen; Zugangsdaten und Daten-/Manifest-Schlüssel
   bestehen weiter; der Sollstand der Datenbanken wird nach dem Deploy lesend bestätigt; vor dem Deploy waren die
   drei B-Volumes neu und fehlend, danach sind Datenbank und Arbeitsbereiche frisch. Das Scan-Eingangs-Volume ist
   dasselbe wie in Stufe A und muss separat leer geprüft werden.
   **Abbruch:** S3 verweigert Löschen, Auflistung ist unvollständig, Sperre aktiv, ein Ziel nicht eindeutig
   identifiziert oder eine weder synthetische noch anonymisierte Datei gefunden wird. Nicht umgehen, nicht verkürzen und nicht mit
   einem Bypass fortfahren.

8. **Fabian / Infra – produktive Ablage bereitstellen.** Nur den im freigegebenen Verfahren bestimmten Bucket
   verwenden. Zuerst Trockenlauf, danach erst mit `--anwenden` und der exakten Zielbestätigung anlegen:

   ```sh
   python3 -m tools.wechsel.s3 produktiv-anlegen \
     --zugangsdaten-datei <credentials-datei> --endpoint-datei <endpoint-datei> --region <region> \
     --bucket urinet-archiv-urinet --bucket-praefix urinet-archiv-
   python3 -m tools.wechsel.s3 produktiv-anlegen \
     --zugangsdaten-datei <credentials-datei> --endpoint-datei <endpoint-datei> --region <region> \
     --bucket urinet-archiv-urinet --bucket-praefix urinet-archiv- --anwenden \
     --ziel-bestaetigen urinet-archiv-urinet
   python3 -m tools.wechsel.s3 produktiv-pruefen \
     --zugangsdaten-datei <credentials-datei> --endpoint-datei <endpoint-datei> --region <region> \
     --bucket urinet-archiv-urinet
   ```

   `--bucket-praefix` muss exakt `urinet-archiv-` sein; Test- und Probe-Präfixe sind ausgeschlossen. Vor der Anlage
   wird die Bucket-Liste gelesen; existiert das Ziel schon oder ist die Liste unvollständig, bricht das Werkzeug ab,
   bevor es eine Policy ändern könnte. Die Erstellung aktiviert Versionierung und Object Lock und setzt die
   Bucket-Policy mit Deny auf `s3:BypassGovernanceRetention`. Es wird keine Default-Retention gesetzt.
   Der Anlage-Trockenlauf bestätigt nur die Absicht, nicht die Erreichbarkeit oder Nichtexistenz des Buckets;
   die Bucket-Liste wird erst mit `--anwenden` gelesen. `produktiv-pruefen` liest die Konfiguration, alle Versionen/Löschmarken und Multipart-Uploads erneut und
   bestätigt nur ein vollständig leeres Ziel mit passender unbedingter Deny-Regel für den ganzen Bucket.
   Vor App-Nutzung Projekt und Ziel sowie die wirksame Policy samt Provider-Berechtigungen zusätzlich unabhängig
   bestätigen. Diese Prüfung belegt weder Objekt-Retention noch produktive Sperrfristen.

   Auch diese S3-Befehle ausschliesslich auf dem freigegebenen Operator-Arbeitsplatz aus Schritt 7 und mit
   Zugangsdaten aus der Credentials-Datei ausführen.

   **Erwartet:** korrekte Zuordnung und wirksame Sperrkonfiguration belegt, Ziel leer. **Abbruch:** Object Lock,
   Versionierung oder Deny-Policy fehlen; Ziel ist nicht eindeutig leer oder nicht dem richtigen Mandanten
   zugeordnet. Produktive Sperren niemals verkürzen.

9. **Fabian / Infra – #757 mergen, deployen und Eingänge wieder stoppen.** Im Wartungsfenster den aktuellen PR-Head und
   seinen grünen CI-Nachweis prüfen, dann #757 unmittelbar vor dem Deploy mergen. Wenn das Deploy-Bundle Stufe B
   enthält und sämtliche Vorbedingungen erfüllt sind, in GitHub:
   **Repository → Actions → Infomaniak Deploy → Run workflow → Branch `main` → Run workflow**. Kein manuelles
   `docker compose up`, kein Deploy aus dem Draft-Branch und kein echter Beleg als Funktionstest.

   Der Deploy-Workflow startet `api` und `sftp` neu. Er ist nur mit dem oben geforderten durchgehenden
   Schreibschutz zulässig; sofortiges Stoppen allein genügt nicht. Sobald derselbe Workflow-Run grün ist und Deploy/Health
   bestätigt hat, auf dem freigegebenen lokalen Zielrechner den Schreibstopp aus Schritt 3 erneut ausführen und
   anschliessend `pruefen-gestoppt` verifizieren. Damit bleiben API-Uploads und Scan-Eingang während der Schritte
   10–12 geschlossen. Scheitert Stopp oder Bestätigung, ist der Wechsel blockiert; keine Test-/Produktivdaten
   eingeben und Infra muss den Schreibstopp über den freigegebenen lokalen Weg herstellen.

   **Erwartet:** derselbe Workflow-Run ist abgeschlossen und erfolgreich, der Deploy-Job ist nicht übersprungen und
   weist den grünen CI-Nachweis, Budget- und Secret-Prüfungen, erfolgreiches
   Deploy, gesunde Container, öffentliche Health-Prüfung, keine Speicherabbrüche und gesunde andere Apps aus;
   danach sind `api` und `sftp` wieder gestoppt.
   Tatsächlich muss die freigegebene Compose-Datei `ARCHIV_STUFE: B`, den produktiven Bucket-Präfix, keine
   Höchstfristen und `manifest/` mit COMPLIANCE verwenden; API und Worker bleiben zusammen. Ein Workflow-Erfolg
   allein belegt weder produktiven Bucket-Object-Lock noch Zeitstempel, Backup oder VPS-Netztrennung.
   **Abbruch:** irgendein fehlgeschlagener Job, ein unerwarteter Stufe-A-Wert, Health-Fehler, Speicherabbruch,
   kranke andere App oder abweichende Netz-/Secret-Prüfung. Bei fehlgeschlagenem B-Deploy Eingänge geschlossen
   halten, Korrektur per PR und neuen Deploy durchführen; kein Rückbau auf A (Entscheid 16.12.). Ein automatischer
   Image-Rollback setzt weder Compose-Datei, Migrationen noch Daten zurück. Kein echter Beleg vor erneuter
   Prüfung und Freigabe.

10. **Fabian – produktiven Realm und Mandant einrichten und Bestand prüfen.** Den produktiven Realm mit TOTP nach
    dem freigegebenen Ablauf aus 31.2 einrichten. Für den Mandanten auf der lokalen Konsole des freigegebenen
    Zielrechners mit der tatsächlich ausgerollten Compose-Datei und nur nach bestätigtem Leerstart, gestoppter API
    und ausreichendem Budget:

    ```sh
    sudo docker compose --project-directory <freigegebenes-compose-verzeichnis> \
      -f <freigegebene-compose-datei> run --rm --no-deps -T -l traefik.enable=false \
      -v "<secret-verzeichnis>/s3_app_zugang_id:/run/secrets/s3_app_zugang_id:ro" \
      -v "<secret-verzeichnis>/s3_app_zugang_geheimnis:/run/secrets/s3_app_zugang_geheimnis:ro" migration \
      sh -c 'exec java $JAVA_OPTS_APPEND -Darchiv.secrets.pflicht=archiv_db_app,s3_app_zugang_id,s3_app_zugang_geheimnis -Darchiv.kommando.api-token-aktiv=false -jar /deployments/quarkus-run.jar mandant anlegen <code> --name "<name>"'
    ```

    Das freigegebene Secret-Verzeichnis und die Mandantenangaben einsetzen.
    Exit `0` bedeutet angelegt, `1` fachlicher Fehler, `2` falscher Aufruf, `3` technischer Fehler; bei Fehler
    abbrechen und Ursache sowie bestehenden Bestand prüfen, nicht blind wiederholen. Danach Migration und Readiness
    gemäss freigegebenem Betriebsweg prüfen, ohne den durchgehenden Schreibschutz aufzuheben.
    Anmeldungen, Mandantenzuordnung und Rollen prüfen; keine Testkonten oder Testschlüssel übernehmen. Für
    Prüfungen, die eine laufende API benötigen, diese nur über einen freigegebenen Bedienweg und mit bereits
    nachgewiesenem unabhängig wirksamem Schreibschutz starten; externe Sender bleiben pausiert. Ohne diesen
    Bedienweg abbrechen. Danach den Stopp nach Schritt 3 wiederherstellen und prüfen. Netz- und Portprüfung nach
    16.28 sowie Geheimniszuordnung nach 16.29 dokumentieren.

    Mit den lesenden PostgreSQL-Services und dem freigegebenen produktiven Sollbestand aus Schritt 5 abgleichen:

    ```sh
    python3 tools/wechsel_pruefen.py \
      --archiv-service <freigegebener-archiv-leseservice> \
      --keycloak-service <freigegebener-keycloak-leseservice> \
      --soll <pfad-zum-freigegebenen-produktiven-sollbestand>
    ```

    Exit `0` bedeutet Übereinstimmung des geprüften Datenbankteils, `1` Abweichung, `2` unvollständige Prüfung.
    Bei Fehler abbrechen und nach Korrektur neu prüfen. Zusätzlich Inventar, Rollen, Berechtigungszuweisungen,
    Buckets und Schlüssel gegen die Vorher-Aufstellung prüfen. Auch widerrufene
    und abgelaufene Testschlüssel sowie deaktivierte oder nicht zugeordnete Benutzer zählen.
    **Erwartet:** nur der explizit freigegebene Sollbestand ist vorhanden; keine Testkonten, Test-API-Tokens,
    Test-Webseiten-Schlüssel oder Testdaten. **Abbruch:** Abweichung, unvollständige Prüfung oder unklarer Eintrag.

    **Startwerte nach frischer Anlage:** Die Stufe-B-Datenbank übernimmt weder Einstellungen noch Identitäten aus
    dem verworfenen Stufe-A-Testbestand. `urinet` startet gemäss Spec 05 mit KI-Freigabe aus Gate 0;
    `fabian-aschwanden` und andere neue Mandanten ohne Freigabe. Kennungen, Regeln, Laufzeit-Benachrichtigungen,
    Benutzer, API-Clients und gegebenenfalls Scanzugänge sind anhand der Seeds und der freigegebenen Sollwerte neu
    zu prüfen. Für die vollständige Liste samt Fundstellen siehe
    [Frische Anlage auf Stufe B](./produktivgang-beide-mandanten.md#frische-anlage-auf-stufe-b). Webseiten-Schlüssel
    sind für diese beiden Mandanten nicht vorgesehen; keine Testschlüssel übernehmen.

11. **Infra – Probe-Gate für B prüfen.** Die Compose-Abweichung ist mit infomaniak-vps#46 behoben und die
    Server-Prüfsumme bestätigt; bei erneutem Drift abbrechen. Vor dem B-Probelauf Quellstufe, Images, Netze,
    Limits und Secrets der tatsächlich verwendeten Gate-Kopie gegen den freigegebenen Repo-Stand prüfen.
    `ARCHIV_RESTORE_QUELLSTUFE` bleibt für die letzte synthetische A-Probe `A`; für die B-Probe nach dem Wechsel
    muss es `B` sein. Nicht nur das Repo prüfen, sondern den Wert der tatsächlich verwendeten Gate-Kopie.

    **Erwartet:** freigegebene Kopie und Repo-Compose stimmen überein; die spätere B-Probe nutzt Quelle B, einen
    isolierten Probe-Bucket und ausschliesslich Probe-Zugangsdaten. Dieser Schritt prüft nur die Vorbereitung;
    31.9 findet erst nach dem gesonderten Go und dem Echtbeleg-Probelauf statt. Das Gate hält bei einer Probe
    die API an und startet sie beim Ende wieder. Vor jeder Probe nach einem Schreibstopp gilt der durchgehende
    Schreibschutz oben; danach auf dem freigegebenen lokalen Zielrechner den Stopp aus Schritt 3 erneut ausführen
    und `pruefen-gestoppt` bestätigen. **Abbruch:** fehlende Kopie, veralteter Stand, Quelle A für die B-Probe,
    ungeklärte Limits, fehlender Schreibschutz, fehlerhafter Wiederanlauf oder erneut laufende Eingänge.

12. **Fabian / Infra – Sicherung, Überwachung und Zeitstempel belegen.** Den ersten täglichen Sicherungslauf mit
    Archiv- und Keycloak-Datenbank, Realm, Bucket und Manifest-Schlüssel prüfen; die Zweitkopie auf B vor echten
    Belegen nachweisen; den tatsächlichen
    Backup-Gate-Bericht und Alarme kontrollieren. Danach `archiv.ueberwachung.sicherung-aktiv` nur einschalten,
    wenn die tägliche Sicherung tatsächlich läuft. Zeitstempeldienste und den ersten produktiven Manifest-Eintrag
    samt beiden RFC-3161-Stempeln nachweisen. Den Health-/Netz-/Secret-Betriebsnachweis sowie den erfolgreichen
    Restore-Probelauf der Stufe A vor dem Wechsel referenzieren.

    **Blocker:** `deploy/backup/taeglich.sh` verlangt laufende Dienste `api`, `db` und `kc`; bei gestoppter API
    endet es mit Exit `3` und `Ein benötigter Compose-Dienst läuft nicht.` Der Ablauf «API durchgehend gestoppt
    und gleichzeitig Sicherung erfolgreich» ist daher nicht ausführbar. Ein temporärer API-Start ist nur mit dem
    oben geforderten unabhängig wirksamen Schreibschutz und freigegebenem Sicherungsweg zulässig. Solange dieser
    Weg fehlt: Sicherungsnachweis und Wechsel nicht als abgeschlossen erklären; keine Eingänge öffnen.
    Aufruf, Pflichtvariablen und Exit-Codes des Exports stehen in der
    [Sicherungsanleitung](../../deploy/backup/README.md#aufruf-und-fehlercodes); Transport und Zweitkopie sind
    nicht Teil von `taeglich.sh`.

    Nach dem Sicherungslauf auf dem freigegebenen lokalen Zielrechner den Stopp aus Schritt 3 wiederherstellen und
    prüfen:

    ```sh
    python3 -m tools.wechsel.eingang pruefen-gestoppt \
      --compose-datei <freigegebene-compose-datei> --projekt archiv \
      --rechner-bestaetigen <vorab-bestaetigter-rechnername>
    ```

    Erfolg: `Schreibstopp bestätigt`; bei Exit `2`, falschem Ziel oder laufendem Eingang abbrechen und den Stopp
    gemäss Schritt 3 erneut herstellen. Die Statusprüfung allein beweist nicht, dass während des Sicherungslaufs
    keine Schreibzugriffe stattfanden.

    **Erwartet:** nur IDs und Zähler im Protokoll; gültige Sicherung, getestete geltende Alarmierung,
    produktive Zeitstempel, Health und Netzschutz. Die vorhandenen Repo-Konfigurationen oder CI-Tests belegen diese
    Laufzeitprüfungen nicht. `tools/wechsel/s3.py` prüft die Bucket-Konfiguration, ist aber kein Nachweis für
    Objekt-Retention oder Projektzuordnung. Konkrete Bedienwege für TSA-Probe und Infra-Monitoring sind aktuell
    nicht in diesem Repo festgehalten und vor Ausführung bereitzustellen. **Abbruch:** fehlender für den jeweiligen Entscheid erforderlicher Nachweis oder unklare Zuständigkeit.
    Zweitkopie, private Restore-Abdeckung und Alarme für fehlgeschlagene Aufträge bleiben vor echten Belegen Pflicht; bis zu
    den Alarmen für fehlgeschlagene Aufträge täglich manuell prüfen.

13. **Fabian / QA – Wechsel protokollieren und Go/No-go vorbereiten.** Die
    [Checkliste für echte Belege](./start-echtbelege.md) mit Betriebsnachweisen ausfüllen und 31.8 separat
    entscheiden. Aufgabe 31.8 verlangt vor dem ersten echten Beleg auch die Abnahme des Security Reviews der
    Priorität 1. Die folgenden Befehle und die Freigabe externer Sender sind erst nach dem gesonderten Go für
    echte Belege und bestandenen Prüfungen zulässig, nicht beim Start ohne echte Belege am 18.12. Die
    Befehle auf der lokalen Konsole des freigegebenen Zielrechners, im freigegebenen Compose-Checkout aus Schritt 3,
    mit lokalem Docker-Socket ausführen:

    Vor dem Go/No-go am 18.12. den öffentlichen, lesenden
    [Rauchtest für den Go-live](./rauchtest-go.md#rauchtest-für-den-go-live) nach dessen Aufruf ausführen.
    Er benötigt die laufende API und den Checkout des tatsächlich deployten Stands. Bei gestoppter API ist ein
    Erfolg nicht zu erwarten. Vor einem für den Test nötigen Start müssen der unabhängig wirksame Schreibschutz
    für alle Eingänge und schreibenden Worker sowie der Startweg freigegeben und nachgewiesen sein; andernfalls
    No-go. Externe Sender bleiben pausiert. Nach dem Test Stopp nach Schritt 3 wiederherstellen und prüfen.
    Ein Fehler ist ein No-go, bis die Abweichung über den freigegebenen Betriebsweg geklärt ist. Ein erfolgreicher
    Lauf ersetzt keinen der oben genannten Betriebsnachweise und ist keine Freigabe für echte Belege.
    `tools/traefik_rauchtest.py` prüft Router mit lokalen Attrappen; er ist kein öffentlicher Go-Rauchtest und
    ersetzt keinen Betriebsnachweis.

    ```sh
    python3 -m tools.wechsel.eingang starten \
      --compose-datei <freigegebene-compose-datei> --projekt archiv \
      --rechner-bestaetigen <vorab-bestaetigter-rechnername>
    python3 -m tools.wechsel.eingang starten \
      --compose-datei <freigegebene-compose-datei> --projekt archiv \
      --rechner-bestaetigen <vorab-bestaetigter-rechnername> --ausfuehren
    ```

    Erfolg: Der Trockenlauf meldet `Trockenlauf`, der zweite Aufruf `Eingänge gestartet bestätigt`. Bei Exit `2`
    oder falschem Ziel abbrechen und den tatsächlichen Dienststatus klären; nicht blind wiederholen. Erst danach
    externe Upload- und Import-Sender über ihren freigegebenen Weg wieder aktivieren.
    **Erwartet:** alle Checklistenpunkte belegt und ein dokumentiertes Go. Bei No-go bleiben Eingänge geschlossen;
    Fabian entscheidet über Stichtag und Massnahmen. Der erste echte Beleg ist nicht Teil dieses Wechseldrehbuchs.

## Lesende Bestandsprüfung

`tools/wechsel_pruefen.py` vergleicht den **gesamten** Inhalt von `public.mandant` und `public.api_client` sowie
Realm-IDs, Benutzer-IDs mit Mandantenattribut und sämtliche Realm- und Client-Rollen-IDs der Keycloak-Datenbank mit
einem vom Betrieb freigegebenen Sollbestand. Auch inaktive Mandanten, deaktivierte Benutzer sowie widerrufene und
abgelaufene Clients zählen. Es prüft keine Dokumente oder Buckets: deren vollständiger Nachweis bleibt Schritt 5–7.
Es prüft weder Rollenzuweisungen noch den Zweck eines zugelassenen Kontos oder Schlüssels. Fabian prüft deshalb
Sollbestand und tatsächliche Berechtigungen gegen das Inventar; eine unerwartet zugewiesene Rolle darf nicht
freigegeben werden. Ein leeres Ergebnis oder ein erlaubter Eintrag allein beweist keine Testfreiheit.

**Fabian und Infra:** Im Wartungsfenster alle Schreibzugriffe auf beide Datenbanken und Keycloak unterbinden und bis
zum Entscheid unterbunden halten. Die beiden Transaktionen sind einzeln konsistente Snapshots, aber kein gemeinsamer
Snapshot; bei gleichzeitigen Änderungen ist das Ergebnis ungültig. Ausserdem müssen Datenbanken und Keycloak dem
richtigen Ziel und Realm zugeordnet sein; eine falsche, aber passende Datenbank erkennt das Werkzeug nicht.
Externe Benutzerföderation verhindert den Nachweis und führt zum Abbruch. Auch andere externe Identitätsquellen,
die nicht in der Keycloak-Datenbank erscheinen, sind gesondert vollständig zu prüfen.

Den Sollbestand ausserhalb des Repos erstellen und freigeben. Er enthält nur IDs und Mandanten-Codes, keine Namen
oder Geheimnisse; Benutzer-IDs können personenbezogen sein und sind geschützt zu behandeln. Alle vorhandenen
produktiv erwarteten Benutzer inklusive Dienstkonten, alle erwarteten Realm- und Client-Rollen inklusive
Keycloak-Standardrollen, **alle** Realms und alle erwarteten Clients aufführen;
leere Listen sind zulässig, ausser bei `realms` und `mandanten`. Auch Benutzer ohne Mandant müssen ausdrücklich mit
`"mandanten": []` aufgeführt werden. Ein Benutzer darf höchstens einen Mandanten haben. IDs nicht aus einem ungeprüften
Istbestand pauschal übernehmen. Beispiel für das Format (Platzhalter, kein gültiger betrieblicher Sollbestand):

```json
{
  "realms": ["<realm-id>"],
  "mandanten": ["<mandant-code>"],
  "benutzer": [{"id": "<benutzer-id>", "realm": "<realm-id>", "mandanten": []}],
  "rollen": ["<rollen-id>"],
  "clients": [{"id": "<client-id>", "mandant": "<mandant-code>", "scope": "generator"}]
}
```

Zugriff mit zwei vom Betrieb bereitgestellten PostgreSQL-Service-Einträgen für die Archiv- und die Keycloak-Datenbank
und dedizierten Rollen mit ausschliesslich `SELECT` auf den benötigten Tabellen sowie `USAGE` auf `public`.
`psql` und Python 3 sind erforderlich. Service-Konfiguration ohne Passwörter ausserhalb des Repos bereitstellen.
Passwörter ausschliesslich in einer geschützten PostgreSQL-Passwortdatei unter `/run/secrets/` bereitstellen;
`PGPASSFILE` darf nur deren Pfad enthalten, nie das Passwort selbst. Keine Zugangsdaten in Umgebungsvariablen oder
Kommandoargumenten. Keine superuser- oder schreibberechtigte Rolle verwenden. Abgefragt werden
`mandant`, `api_client` beziehungsweise `realm`, `user_entity`, `user_attribute`, `keycloak_role`, `component` und
`user_federation_provider` im Schema `public`. Fehlende Rechte oder Tabellen führen zum Abbruch.

```sh
python3 tools/wechsel_pruefen.py \
  --archiv-service <archiv-leseservice> --keycloak-service <keycloak-leseservice> \
  --soll <pfad-zum-freigegebenen-sollbestand>
```

Exit `0`: beide Bestände entsprechen dem Soll; Exit `1`: Abweichung; Exit `2`: Prüfung oder Eingabe unvollständig.
Auch bei Exit `0` sind die manuellen Prüfungen und das Go/No-go erforderlich. Das Werkzeug startet weder Quarkus
noch Migrationen und verwendet `REPEATABLE READ READ ONLY` für jede Datenbank; es lehnt aktive Zeilensicherheit
und fremde Tabellenarten ab. Ergebnis, Zeitpunkt, Soll-Freigabe und Vollständigkeit des Inventars protokollieren,
ohne Soll-Datei oder personenbezogene Daten ins Repo zu stellen. Bei jedem Fehler oder späterer Änderung erneut
prüfen.

## Abbruch und Rückweg

- **Vor der Bereinigung:** Wartungsfenster abbrechen; Stufe A darf ausschliesslich mit synthetischen oder
  anonymisierten Testdaten weiterlaufen. Nach einem neuen Upload beginnt für den betroffenen Test-Bucket die
  Wartefrist neu.
- **Nach Beginn der Bereinigung, vor dem B-Deploy:** nicht behaupten, Stufe A sei unverändert oder vollständig
  wiederhergestellt. Keine weiteren Löschungen. Fabian entscheidet, ob ein neuer, ausschliesslich synthetischer
  Stufe-A-Stand aufgebaut oder der Wechsel nach Klärung wiederholt wird. Rollback nur gemäss
  [Deploy-/Rollback-Verfahren](./deploy-rollback.md); es setzt keine Daten oder Compose-Konfiguration zurück.
- **Bei fehlgeschlagenem B-Deploy und nach produktivem Deploy, vor echten Belegen:** Eingänge geschlossen halten.
  Fehler, Head, Deploy-Lauf, Konfigurationsstand und Datenzustand ohne Geheimnisse festhalten. Korrektur per PR
  und neuer Deploy; kein Rückbau auf A. Anschliessend abhängige Gates erneut prüfen. Kein blindes Wiederholen eines fehlgeschlagenen
  Deploys oder Löschen eines teilweise beschriebenen Buckets.
- **Nach Eingang echter Belege:** nie auf Stufe A mit verkürzten Sperren zurückschalten und keine produktiven
  Daten oder Bucket-Versionen verwerfen. Weitere Eingänge stoppen und nach
  [Wiederherstellungsanleitung](../wiederherstellung.md) vorgehen; Object Lock und Aufbewahrung bleiben verbindlich.

Eine Restore-Probe auf Stufe B (31.9) erfolgt nach dem Go und dem Probelauf mit echten Belegen, vor dem
Bestandsimport. Ihre erfolgreiche Durchführung ist kein Grund, echte Belege zu löschen oder auf Stufe A
zurückzukehren.
