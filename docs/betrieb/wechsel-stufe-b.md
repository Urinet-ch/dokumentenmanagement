# Wechsel von Stufe A auf Stufe B

Drehbuch für den Wechsel auf Stufe B (Spec 01, Aufgabe 31.7). Stufe B
ist der Produktivbetrieb auf derselben VPS, nicht eine zweite Maschine (Entscheid Fabian vom 28.11.2026, Variante B).
Dieses Dokument ist eine Arbeitsanleitung, kein Betriebsnachweis und keine Freigabe für echte Belege.
Betriebsnachweise gehören in die
[Wechselprotokoll-Vorlage](../abnahme/wechsel-stufe-b-vorlage.md), ausserhalb des Repos. Keine Betriebswerte,
Geheimnisse, Beleginhalte oder personenbezogenen Angaben hier eintragen.
Die noch fehlenden Bedienwege und zuständigen Repositories sind in
[Offene Bedienwege](./offene-bedienwege.md) nach Bedarf geordnet.
Nach dem Go ergänzt die [Checkliste für die erste Woche](./hypercare-erste-woche.md) dieses Drehbuch.

**Ist-Stand 16.12.2026:** Stufe A ist seit 13:22 Uhr gestoppt. Stufe B wurde um 14:07 Uhr mit
Deploy-Lauf `49801679314` und Commit `387024b87` ausgerollt, vor der ursprünglich vorgesehenen
Bereinigung. Beide Mandanten sind angelegt und in der Sicherungsliste enthalten. Stufe-A-Buckets und
Volumes bestehen noch; ihre Bereinigung ist frühestens am 17.12. ab 13:22 Uhr zulässig und setzt
zusätzlich nachgewiesene Frist, abgelaufene Sperren, Inventar und Freigabe voraus. Weitere Betriebs-
und Gate-Nachweise bleiben offen, soweit sie nicht unabhängig belegt sind. Die nachfolgenden
Schritte enthalten auch das ursprüngliche Verfahren; bereits erfolgte Anlage und Deploy nicht wiederholen.

## Stand und harte Voraussetzungen

**Nachweisstand:** In `tasks.md` bleiben nicht belegte Aufgaben offen; nach Entscheid vom 16.12. genügt
für 31.4 beim Wechsel der A-Lauf für `urinet`;
Zweitkopie und private Abdeckung folgen auf B vor echten Belegen. Alarme für fehlgeschlagene Aufträge 31.5 folgen nach dem Wechsel
vor echten Belegen; bis dahin täglich manuell prüfen. 31.6 darf nach dem Start folgen.
Der Deploy am 16.12. belegt für sich nicht sämtliche Einstellungen oder Betriebsprüfungen.
Das Budget beträgt nach Fabians Entscheid vom 12.12.2026 3040 MiB / 1.7 CPU. Der Deploy-Workflow auf
`main` enthält bereits Werkzeug-Image und Budget; nach dem Deploy müssen Fabian und Infra die tatsächliche
Policy, Image-Übergabe und Netzkonfiguration des Werkzeug-Dienstes sowie den Deploy-Stand nachweislich prüfen.

Die tatsächlich verwendete Compose-Kopie des Probe-Gates und ihre Quellstufe bleiben vor der
jeweiligen Probe separat zu prüfen.

Vor dem Wechsel müssen die geltenden Nachweise und Freigaben zu 31.2–31.5, 31.10 und Spec 09, 29.10 vorliegen, ausgenommen die ausdrücklich auf vor den ersten echten Belegen verschobenen Nachweise. Auf dem
hier geprüften Repo-Stand sind 31.3, 31.12 und 31.13 in `tasks.md` abgehakt; 31.2, 31.4–31.6, 31.11, 31.14 und
31.15 sind offen. Ein Aufgabenhaken ersetzt nicht den für diesen Wechsel nötigen Betriebsnachweis. Die lokale
Vorbereitungsarbeit, ein CI-Lauf, eine gelesene Compose-Datei oder ein PR-Text gelten
nicht als Betriebsnachweis.

| Voraussetzung / offene Lücke | Erwarteter Nachweis vor dem Start |
| --- | --- |
| 31.2 und Deploy | Stufe B am 16.12. ausgerollt; Einstellungen und Betriebsnachweise separat prüfen. |
| 31.3 / 1.10 | Speichermessung und Schutzprüfung auf der VPS bestanden; Netze, Ports und Secret-Zuordnung tatsächlich geprüft. |
| 31.4 | Der erfolgreiche Stufe-A-Lauf für `urinet` vom 15.12. genügt für den Wechsel; Zweitkopie und private Abdeckung auf B vor echten Belegen nachweisen. |
| 31.11–31.15 | Die übrigen Voraussetzungen und Nachweise bleiben unverändert; offene Punkte siehe [Offene Bedienwege](./offene-bedienwege.md). |
| 31.5 | Übrige Überwachung und Alarmierung vor dem Wechsel nachweisen; nur den Alarm für fehlgeschlagene Aufträge nach dem Wechsel und vor echten Belegen nachweisen, bis dahin täglich manuell prüfen. |
| 31.10 | Im Infra-Repo dokumentiertes eigenes Netz für Traefik und Archiv. Die Aufgabenliste sagt, es sei umgesetzt und ausgerollt; dieser Text hat das nicht geprüft. |
| Probe-Compose-Kopie | Die Compose-Abweichung ist mit infomaniak-vps#46 behoben und die Server-Prüfsumme bestätigt. Bei erneutem Drift abbrechen. |
| `ARCHIV_RESTORE_QUELLSTUFE` | Für eine Stufe-A-Probe muss die Quelle `A`, für die spätere B-Probe `B` sein. Tatsächlichen Wert der Gate-Kopie separat prüfen. |
| Produktive Buckets | Beide Mandanten-Buckets bestehen bereits. Nur lesend prüfen; nicht neu anlegen, löschen oder verändern. Projekt-/Zielzuordnung und Schutz bleiben separat zu belegen. |
| Zeitstempeldienste | Die Repo-Compose-Datei enthält `sgpki,freetsa`; das belegt weder Erreichbarkeit noch einen erfolgreichen produktiven RFC-3161-Stempel. Das erste produktive Manifest mit beiden Zeitstempeln ist nachzuweisen. |
| Test-/Produktivinventar | `tools/wechsel_pruefen.py` vergleicht Archiv- und Keycloak-Datenbankbestände, aber nicht Buckets, Dokumente, tatsächliche Rollenzuweisungen oder andere Identitätsquellen. Dafür sind vollständige, getrennte Nachweise nötig. |
| Ein-/Ausgangsstopp und Bereinigung | Repo-Werkzeuge unter `tools/wechsel/` bieten Trockenläufe und explizite Schalter. Vor Ausführung bleiben freigegebene Compose-Dateien, Projekt, Rechnername, Inventare, geschützte Bucket-Namen/Präfixe, Zugangsdaten-Dateien und Betriebsfreigaben ausserhalb des Repos erforderlich. Lokale Attrappen-Tests sind kein Betriebsnachweis. |

**Fehlt ein erforderlicher Nachweis, bleibt das zugehörige Gate offen.** Die Arbeitsanleitung darf nicht durch Annahmen,
einen erfolgreichen lokalen Test oder einen grünen PR-Check in einen Betriebsnachweis umgedeutet werden.

**Zeitplan (Entscheide Fabian vom 16.12.2026):** Kein letzter Stufe-A-Deploy. Dem Schreibstopp
folgte der B-Deploy bereits am 16.12.; die Bereinigung folgt nach Ablauf der Frist und sämtlicher Sperren.
Prüfliste Betrieb, passiver ZAP-Lauf und Freigabe des Abschlussberichts zu 44.7 sind vor echten Belegen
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
| 16.12. Stufe A gestoppt | Fabian / Infra | 13:22 Uhr | Letzter A-Upload nicht belegt | Keine Bereinigung; Frist und Inventar prüfen. |
| 17.12. Vorprüfung und Inventar; kein letzter A-Deploy nach Schritten 4–5 | Fabian / Infra / QA | offen; messen | Nachweis des A-Stopps, des letzten Uploads oder der freien A-Volumes fehlt | Vor Bereinigung abbrechen; bei neuer Schreibaktivität Frist neu bestimmen. |
| 17.12. Frist und Freigabe nach Schritt 6 | Fabian / Infra | mindestens 24 Stunden seit letztem Upload und bis alle Sperren abgelaufen sind; tatsächliche Dauer belegen | Frist, Sperre oder Herkunft unklar; Freigabe fehlt | Keine Löschung; Eingänge geschlossen halten und Bereinigung verschieben. |
| 17.12. Stufe-A-Test-Buckets und alte Volumes bereinigen; bestehende B-Buckets lesend prüfen, Schritte 7–8 | Fabian / Infra | frühestens 13:22 Uhr; Sperren prüfen | Teilfehler, aktive Sperre, unvollständiges Inventar oder falsches Ziel | Nach Teilfehler keine weiteren Löschungen; Fabian entscheidet über Fortsetzung nach Klärung. Produktive Ressourcen bleiben unberührt. |
| 16.12. B-Deploy und Mandantenanlage; danach Bestand und Identitäten prüfen | Fabian / Infra | Deploy 14:07 Uhr | Schutz, Anmeldung oder Zielabgleich nicht belegt | Eingänge geschlossen halten; Korrektur per PR und neuer Deploy, kein Rückbau auf A. A-Volumes nach Freigabe entfernen. |
| Nach B-Deploy Sicherung und Zeitstempel prüfen; Zweitkopie, private Restore-Abdeckung und Alarme für fehlgeschlagene Aufträge vor echten Belegen nachweisen | Fabian / Infra | offen; messen | Pflichtnachweis für den jeweiligen Entscheid fehlt | Eingänge geschlossen halten; 31.9 folgt erst nach gesondertem Echtbeleg-Go und Probelauf. Bis zu Alarmen für fehlgeschlagene Aufträge täglich manuell prüfen. |
| 18.12. [Öffentlichen Rauchtest](./rauchtest-go.md) und Go/No-go ohne echte Belege nach Schritt 13 | Fabian / Infra / QA | offen; messen | Fehlender Schutz, Rauchtestfehler oder fehlender Pflichtnachweis | No-go; Eingänge geschlossen halten, Fabian entscheidet über Korrektur und Termin. Kein automatischer Rückbau auf A. |

**Stufe A und laufende Stufe B:** Der Stufe-A-Schreibstopp wurde am 16.12. um 13:22 Uhr durchgeführt.
Für die Bereinigung sind der Zeitpunkt und der letzte A-Upload aus dem geschützten Wechselprotokoll sowie
die Bestätigung erforderlich, dass kein Container mehr an den A-Volumes hängt. Seit dem B-Deploy läuft
Stufe B. Die Werkzeuge `tools/wechsel/eingang.py` haben keine Stufen-Auswahl: Keine ihrer Aktionen
(`stoppen`, `starten`, `pruefen-gestoppt`) auf das laufende Compose-Projekt der Stufe B anwenden.
Stufe B bleibt in Betrieb; falls eine Prüfung nur durch Stoppen oder Starten möglich wäre, bleibt sie offen
und der Schritt wird nicht ausgeführt. Externe Sender bleiben bis zur gesonderten Freigabe pausiert.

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

2. **Fabian / Infra – Deploy-Stand prüfen.** Der B-Deploy ist am 16.12. erfolgt. Historischer PR-Abgleich, nur lesen:

   ```sh
   gh pr view 757 -R Urinet-ch/dokumentenmanagement --json state,isDraft,headRefName,baseRefName,mergeStateStatus,statusCheckRollup
   ```

   Den tatsächlich ausgerollten Stand und die zugehörigen Betriebsnachweise separat abgleichen;
   die Gate-Kopie muss für Stufe A beziehungsweise B separat abgestimmt werden.

3. **Fabian / Infra – synthetischen Probelauf und Stufe-A-Schreibstopp nachweisen.** Stufe A wurde am
   16.12. um 13:22 Uhr gestoppt. Den tatsächlichen letzten Upload auf Stufe A und den Stopp im geschützten
   Wechselprotokoll belegen. Vor der Bereinigung zusätzlich bestätigen, dass kein Container mehr an den
   Stufe-A-Volumes hängt. Diese Angaben nicht durch eine erneute Statusprüfung ersetzen: Seit dem B-Deploy
   läuft Stufe B, und keine Aktion von `tools/wechsel/eingang.py` darf auf dieses laufende Compose-Projekt
   angewendet werden. Externe Sender bleiben pausiert. Den Probelauf nach Spec 09, 29.10, nur gemäss dem
   freigegebenen Verfahren abschliessen. **Erwartet:** Nachweis des A-Stopps, des letzten A-Uploads und der
   Volume-Zuordnung liegt vor. **Abbruch:** eine Angabe oder die Freigabe fehlt; keine Stopp- oder
   Startaktion auf Stufe B ausführen.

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

**17.12. vor Schritt 6:** Kein letzter Stufe-A-Deploy (Entscheid Fabian 16.12.2026). Den am 16.12.
protokollierten Stufe-A-Schreibstopp und letzten A-Upload nachweisen, bestätigen, dass kein Container
mehr an A-Volumes hängt, und vor der Bereinigung sämtliche tatsächlichen Sperren prüfen. Keine
Stopp-, Start- oder Statusprüfung auf die laufende Stufe B anwenden.
Schritt 8 sowie die vorbereitenden Schritte für den bereits erfolgten B-Deploy sind historisch;
produktive Ressourcen weder neu anlegen noch löschen.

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
   bucket:urinet-archiv-fabian-aschwanden
   prefix:urinet-archiv-p-
   ```

   Weitere produktive Bucket-Namen als `bucket:`-Einträge ergänzen; niemals den allgemeinen Produktiv-Präfix
   `urinet-archiv-` als Schutzregel verwenden, da dieser auch die erlaubten Stufe-A-Test-Buckets umfasst. Die
   Prüfung verlangt beide vollständigen produktiven Buckets und den Probe-Präfix; `urinet-archiv-a-<code>` bleibt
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

   Historische Vorprüfung vor dem bereits erfolgten Deploy: die Stufe-A- und freigegebene Stufe-B-Compose-Datei auf richtige Stufen und drei getrennte,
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
   drei B-Volumes neu und fehlend, danach sind Datenbank und Arbeitsbereiche frisch; diese historischen
   Sollwerte sind separat nachzuweisen. Das Scan-Eingangs-Volume ist
   dasselbe wie in Stufe A und muss separat leer geprüft werden.
   **Abbruch:** S3 verweigert Löschen, Auflistung ist unvollständig, Sperre aktiv, ein Ziel nicht eindeutig
   identifiziert oder eine weder synthetische noch anonymisierte Datei gefunden wird. Nicht umgehen, nicht verkürzen und nicht mit
   einem Bypass fortfahren.

8. **Fabian / Infra – bestehende produktive Ablage nur lesend prüfen.** Beide Produktiv-Buckets bestehen;
   nicht anlegen, löschen oder neu konfigurieren. Die folgenden Prüfungen lesen ihre Konfiguration und den
   Bestand:

   ```sh
   python3 -m tools.wechsel.s3 produktiv-pruefen \
     --zugangsdaten-datei <credentials-datei> --endpoint-datei <endpoint-datei> --region <region> \
     --bucket urinet-archiv-urinet
   python3 -m tools.wechsel.s3 produktiv-pruefen \
     --zugangsdaten-datei <credentials-datei> --endpoint-datei <endpoint-datei> --region <region> \
     --bucket urinet-archiv-fabian-aschwanden
   ```

   `produktiv-pruefen` bestätigt Versionierung, Object Lock und Deny-Regel nur bei vollständig leerem Bucket;
   jedes Objekt, jede Version, Löschmarke oder unvollständige Multipart-Übertragung führt zum Abbruch. Das gilt
   auch für Systemobjekte und ist auf der bereits laufenden Stufe B zu erwarten: Der Worker plant nach
   Schema-Bereitschaft beim Start und täglich um 03:30 fehlende Tagesmanifeste für aktive Mandanten ein. Die
   Manifest-Erzeugung läuft auch ohne Belege und legt `manifest/<datum>.json`, `.sig` sowie je erfolgreichem
   Zeitstempeldienst `.tsr`, `.kette.pem` und `.ocsp.der` oder `.crl.der` ab. `archiv.manifest.*` bezeichnet
   Konfiguration, keine S3-Objektschlüssel. Manifestdateien liegen unter `manifest/`; Belegdateien liegen unter
   `eingang/` oder `archiv/` mit Jahr, Dokument-ID und Dateiname.

   JSON und Signatur werden vor den Zeitstempel-Anfragen abgelegt; ein fehlgeschlagener Versuch kann deshalb
   unvollständige Dateien unter `manifest/` hinterlassen. Das Präfix allein bestätigt kein gültiges Manifest:
   unvollständige oder nicht mit dem Manifestbestand bestätigte Dateien sind ein Abbruchgrund.

   Bereits laufende Stufe B kann deshalb nicht mehr mit `produktiv-pruefen` geprüft werden: Ein Abbruch wegen
   vorhandener Manifestobjekte bestätigt weder einen Konfigurationsfehler noch die Abwesenheit von Belegen.
   Manifestobjekte sind nur dann zulässiger Systembestand, wenn sie lesend als erwartete, zusammengehörige
   Manifeste bestätigt werden; Objekte unter `eingang/` oder `archiv/`, unbekannte Objektschlüssel,
   Löschmarken oder offene Multipart-Übertragungen nicht. Bei unklarer Zuordnung den Bestand erhalten und die
   Prüfung offen lassen. Im Repository gibt es keinen lesenden Ersatz, der auf einem belegten Bucket
   Manifestobjekte von Belegen unterscheidet. Die bestehende lesende Prüfung in
   [A08](./sperren-nachweis.md) bestätigt Konfiguration und effektive Rechte, aber nicht diese
   Inhaltszuordnung. Keine Produktiv-Buckets löschen, neu anlegen oder verändern. Vor einer Freigabe die
   Projekt- und Zielzuordnung gemäss dem geschützten Verfahren bestätigen. Die Prüfung belegt weder
   Objekt-Retention noch produktive Sperrfristen.

   Auch diese S3-Befehle ausschliesslich auf dem freigegebenen Operator-Arbeitsplatz aus Schritt 7 und mit
   Zugangsdaten aus der Credentials-Datei ausführen.

   **Erwartet:** korrekte Zuordnung und wirksame Sperrkonfiguration belegt; der dokumentierte Bestand enthält
   keine Belegdateien und nur separat bestätigte Manifestobjekte. `produktiv-pruefen` liefert diesen Nachweis
   nach dem Start der laufenden Stufe B nicht. **Abbruch:** Object Lock, Versionierung oder Deny-Policy fehlen;
   Ziel oder Objektbestand ist nicht eindeutig zugeordnet, ein nicht erlaubtes Objekt ist vorhanden oder die
   Manifestobjekte lassen sich nicht lesend bestätigen. Bis ein freigegebener lesender Inhaltsnachweis
   vorliegt, keine Freigabe aus `produktiv-pruefen` ableiten. Produktive Sperren niemals verkürzen.

9. **Fabian / Infra – B-Deploy und Schutz prüfen.** Der Deploy wurde am 16.12. abgeschlossen und wird
   nicht erneut ausgeführt. Die Stufe-B-Dienste bleiben in Betrieb; keine Aktion `stoppen`, `starten` oder
   `pruefen-gestoppt` aus `tools/wechsel/eingang.py` auf das laufende Compose-Projekt anwenden.
   Den A-Schreibstopp, den letzten A-Upload und die fehlende Containerbindung an A-Volumes anhand des
   geschützten Wechselprotokolls nachweisen. Externe Sender bleiben bis zum gesonderten Go pausiert.
   Grundkonfiguration, Health, Sicherung der Eingänge und übrige Betriebsnachweise separat belegen.
   **Abbruch:** ein Nachweis fehlt, ein Dienst ist nicht bereit oder ein Pflichtnachweis ist abweichend;
   Eingänge geschlossen halten und Korrekturen nur über den freigegebenen Deploy-Weg vornehmen. Kein
   Rückbau auf A und kein echter Beleg vor erneuter Prüfung und Freigabe.

10. **Fabian – produktiven Realm und Mandantenbestand prüfen.** Beide Mandanten sind am 16.12. angelegt;
    das Anlageverfahren nicht wiederholen. Den produktiven Realm und die vorhandenen Mandanten im freigegebenen
    Betriebsweg prüfen. Die Stufe-B-API bleibt in Betrieb; diesen Schritt nicht durch Stoppen oder Starten der
    API ausführen. Falls eine Prüfung einen solchen Eingriff voraussetzt, bleibt sie offen und der Go ist
    blockiert, bis ein separat freigegebener Ablauf vorliegt.
    Die Anlage ist abgeschlossen; die folgenden Fragmente dokumentieren ausschliesslich die damalige
    Secret-Übergabe und sind kein auszuführender Befehl:

    ```text
    -Darchiv.secrets.pflicht=archiv_db_app,s3_app_zugang_id,s3_app_zugang_geheimnis
    -Darchiv.kommando.api-token-aktiv=false
    -v "<secret-verzeichnis>/s3_app_zugang_id:/run/secrets/s3_app_zugang_id:ro"
    -v "<secret-verzeichnis>/s3_app_zugang_geheimnis:/run/secrets/s3_app_zugang_geheimnis:ro"
    ```

    Zuerst die [Vorlage für Verwaltungsclient und SMTP](../../deploy/infomaniak/keycloak/README.md#verwaltungsclient-und-smtp-aufgabe-193)
    gemäss Keycloak-Anleitung ausführen, dann beide Inhaber mit `mandant inhaber-einladen` einladen.
    Die Konten benötigen unterschiedliche E-Mail-Adressen. Erst danach `mandant pruefen` für beide ausführen.
    Anmeldungen, Mandantenzuordnung und Rollen prüfen; keine Testkonten oder Testschlüssel übernehmen. Für
    API-Prüfungen die bereits laufende Stufe-B-API verwenden; falls sie nicht verfügbar ist, Prüfung offenlassen
    und den Go abbrechen. Keine Aktion des Eingangs-Werkzeugs zum Starten, Stoppen oder Statusprüfen auf B
    anwenden. Externe Sender bleiben pausiert. Netz- und Secret-Prüfung gemäss freigegebenem Verfahren belegen.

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
    31.9 findet erst nach dem gesonderten Go und dem Echtbeleg-Probelauf statt und ist nicht Teil dieses
    Wechselablaufs. Keine Anweisung in diesem Schritt hält an oder startet die laufende Stufe-B-API neu.
    **Abbruch:** fehlende Kopie, veralteter Stand, Quelle A für die B-Probe oder ungeklärte Limits.

12. **Fabian / Infra – Sicherung, Überwachung und Zeitstempel belegen.** Den ersten täglichen Sicherungslauf mit
    Archiv- und Keycloak-Datenbank, Realm, Bucket und Manifest-Schlüssel prüfen; die Zweitkopie auf B vor echten
    Belegen nachweisen; den tatsächlichen
    Backup-Gate-Bericht und Alarme kontrollieren. Danach `archiv.ueberwachung.sicherung-aktiv` nur einschalten,
    wenn die tägliche Sicherung tatsächlich läuft. Zeitstempeldienste und den ersten produktiven Manifest-Eintrag
    samt beiden RFC-3161-Stempeln nachweisen. Den Health-/Netz-/Secret-Betriebsnachweis sowie den erfolgreichen
    Restore-Probelauf der Stufe A vor dem Wechsel referenzieren.

    **Voraussetzung:** Der Sicherungslauf verwendet die bereits laufende Stufe-B-API. Keine API anhalten oder
    starten, um den Sicherungslauf auszuführen. Ist der freigegebene Sicherungsweg nicht verfügbar, bleibt der
    Nachweis offen; den Wechsel beziehungsweise Go nicht als abgeschlossen erklären und keine Eingänge öffnen.
    Aufruf, Pflichtvariablen und Exit-Codes des Exports stehen in der
    [Sicherungsanleitung](../../deploy/backup/README.md#aufruf-und-fehlercodes); Transport und Zweitkopie sind
    nicht Teil von `taeglich.sh`.

    Für die A-Bereinigung stattdessen den am 16.12. protokollierten Stopp und letzten A-Upload sowie die fehlende
    Containerbindung an A-Volumes belegen. Keine Statusprüfung des laufenden B-Projekts als A-Nachweis verwenden.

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
    Priorität 1. Echte Belege und die Freigabe externer Sender sind erst nach dem gesonderten Go und bestandenen
    Prüfungen zulässig, nicht beim Start ohne echte Belege am 18.12.

    Vor dem Go/No-go am 18.12. den öffentlichen, lesenden
    [Rauchtest für den Go-live](./rauchtest-go.md#rauchtest-für-den-go-live) nach dessen Aufruf ausführen.
    Er benötigt die bereits laufende API und den Checkout des tatsächlich deployten Stands. Ist die API nicht
    verfügbar, ist dies ein No-go; weder Stufe-B-Dienste starten noch stoppen oder mit `pruefen-gestoppt`
    prüfen. Externe Sender bleiben pausiert. Ein Fehler ist ein No-go, bis die Abweichung über den freigegebenen
    Betriebsweg geklärt ist. Ein erfolgreicher
    Lauf ersetzt keinen der oben genannten Betriebsnachweise und ist keine Freigabe für echte Belege.
    `tools/traefik_rauchtest.py` prüft Router mit lokalen Attrappen; er ist kein öffentlicher Go-Rauchtest und
    ersetzt keinen Betriebsnachweis.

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
