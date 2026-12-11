# Wechsel von Stufe A auf Stufe B

Drehbuch für den im Auftrag vom 11.12.2026 genannten Wechsel am 17.12.2026 (Spec 01, Aufgabe 31.7). Stufe B
ist der Produktivbetrieb auf derselben VPS, nicht eine zweite Maschine (Entscheid Fabian vom 28.11.2026, Variante B).
Dieses Dokument ist eine Arbeitsanleitung, kein Betriebsnachweis und keine Freigabe für echte Belege.
Betriebsnachweise gehören in die
[Wechselprotokoll-Vorlage](../abnahme/wechsel-stufe-b-vorlage.md), ausserhalb des Repos. Keine Betriebswerte,
Geheimnisse, Beleginhalte oder personenbezogenen Angaben hier eintragen.

**Terminblocker:** Der Repo-Stand und die übrigen Termine in `tasks.md` und `start-echtbelege.md` nennen weiterhin
spätere Richtwerte für mehrere Voraussetzungen und den synthetischen Probelauf. Dieser Auftrag ändert sie nicht.
Der Wechsel am 17.12. darf nur stattfinden, wenn Fabian diese Terminabweichung geklärt hat und sämtliche
Voraussetzungen tatsächlich vorliegen; andernfalls bleibt es beim No-go.

## Stand und harte Voraussetzungen

**Stand der Quellen am 10.12.2026 – nicht auf der VPS oder im Infra-Repo verifiziert.** In `tasks.md` sind 31.2–31.7
offen; 31.3–31.6 sind ausdrückliche Voraussetzungen für 31.7. PR #757 ist ein Draft und noch nicht gemergt. Sein
Diff schlägt Stufe B, den produktiven Bucket-Präfix ohne Höchstfristen, neue Daten-/Arbeits-Volumes und
`ARCHIV_RESTORE_QUELLSTUFE: B` für die spätere B-Probe vor. Das ist ein Vorschlag, kein ausgerollter Stand.
Die Haupt-Compose-Datei auf `main` beschreibt weiterhin Stufe A. #757 wird hier weder geändert noch als freigegeben
behandelt.

Zusätzlich besteht ein Status-Widerspruch, der vor dem Probe-Gate geklärt werden muss: Die Beschreibung von #757
sagt, der Restore-Dienst fehle und werde in #781 ergänzt; auf `main` ist Aufgabe 31.13 jedoch abgehakt und
`deploy/probe/compose.yml` enthält bereits den Dienst `restore`. Weder dieser Repo-Stand noch ein PR-Text belegt,
welche Compose-Kopie im Infra-Gate liegt oder was dort tatsächlich ausgerollt ist.

Vor dem Wechsel müssen die Nachweise und Freigaben zu 31.2–31.6, 31.10 und Spec 09, 29.10 vorliegen. Laut
`tasks.md` sind 31.2–31.6 am Stichtag dieses Dokuments noch offen; 31.11, 31.14 und 31.15 zur Restore-Probe sind
ebenfalls offen. Die lokale Vorbereitungsarbeit, ein CI-Lauf, eine gelesene Compose-Datei oder ein PR-Text gelten
nicht als Betriebsnachweis.

| Voraussetzung / offene Lücke | Erwarteter Nachweis vor dem Start |
| --- | --- |
| 31.2 und PR #757 | Geprüfter, grüner Draft; Merge in Schritt 9. B-Konfiguration und freigegebener Leerstartweg stimmen mit dem Deploy-Bundle überein. |
| 31.3 / 1.10 | Speichermessung und Schutzprüfung auf der VPS bestanden; Netze, Ports und Secret-Zuordnung tatsächlich geprüft. |
| 31.4 / 31.11–31.15 | Sicherung, Zweitkopie, vollständiger grüner Restore-Probelauf auf Stufe A sowie Wiederanlauf der API und Alarme belegt. |
| 31.5 | Monitoring und Alarmierung eingerichtet und geprüft; Wartungsfenster der Restore-Probe korrekt berücksichtigt. |
| 31.6 | Leistungsmessung auf der VPS abgeschlossen; allfälliges verfehltes Ziel Fabian als Entscheid vorgelegt. |
| 31.10 | Im Infra-Repo dokumentiertes eigenes Netz für Traefik und Archiv. Die Aufgabenliste sagt, es sei umgesetzt und ausgerollt; dieser Text hat das nicht geprüft. |
| Probe-Compose-Kopie | Im Infra-Repo ist nicht dokumentiert, wo die vom Gate verwendete Kopie von `deploy/probe/compose.yml` liegt und wie sie freigegeben und ausgerollt wird. Pfad, Commit und Übereinstimmung fehlen als Nachweis. |
| `ARCHIV_RESTORE_QUELLSTUFE` | Auf `main` steht derzeit `A`. Der PR-Diff schlägt `B` vor. Für die letzte Stufe-A-Probe muss die Quelle `A` sein; für die Probe nach dem Wechsel (31.9) muss `B` gelten. Tatsächlicher Wert in der Gate-Kopie und Wechselzeitpunkt sind nicht belegt. |
| Produktiver Bucket | `tools/wechsel/s3.py` bietet Anlage und Leseprüfung für Versionierung, Object Lock und Bucket Policy (Deny auf `s3:BypassGovernanceRetention`). Es wurde kein echter Bucket angelegt oder geprüft; Projekt-/Zielzuordnung bleibt vor Nutzung separat zu belegen. |
| Zeitstempeldienste | Die Repo-Compose-Datei enthält `sgpki,freetsa`; das belegt weder Erreichbarkeit noch einen erfolgreichen produktiven RFC-3161-Stempel. Das erste produktive Manifest mit beiden Zeitstempeln ist nachzuweisen. |
| Test-/Produktivinventar | `tools/wechsel_pruefen.py` vergleicht Archiv- und Keycloak-Datenbankbestände, aber nicht Buckets, Dokumente, tatsächliche Rollenzuweisungen oder andere Identitätsquellen. Dafür sind vollständige, getrennte Nachweise nötig. |
| Ein-/Ausgangsstopp und Bereinigung | Repo-Werkzeuge unter `tools/wechsel/` bieten Trockenläufe und explizite Schalter. Vor Ausführung bleiben freigegebene Compose-Dateien, Projekt, Inventare, Produktiv-Präfixe, Zugangsdaten-Dateien und Betriebsfreigaben ausserhalb des Repos erforderlich. Lokale Attrappen-Tests sind kein Betriebsnachweis. |

**Fehlt ein Eintrag oder Nachweis, wird der Wechsel nicht begonnen.** Die Arbeitsanleitung darf nicht durch Annahmen,
einen erfolgreichen lokalen Test oder einen grünen PR-Check in einen Betriebsnachweis umgedeutet werden.

## Vorprüfung – vor dem Wartungsfenster

1. **Fabian / QA – Gates abhaken.** In `docs/betrieb/start-echtbelege.md` alle Vorbedingungen einschliesslich
   Security Review der Priorität 1 prüfen. Für die Wechselvorbereitung zusätzlich im Repo die offenen Abhängigkeiten
   nachsehen:

   ```sh
   git status --short --branch
   ```

   **Erwartet:** keine unbeabsichtigten lokalen Änderungen; der zu deployende Stand und seine Nachweise werden
   separat festgehalten. Dieser Befehl liest nur den lokalen Checkout und beweist nichts über Betrieb, VPS oder
   Merge-Status. **Abbruch:** ein offener Gate-Nachweis, eine ungeklärte Abweichung oder ein Leistungsziel ohne
   Fabians Entscheid.

2. **Fabian / Infra – PR #757 und den Deploy-Stand prüfen.** Nur lesen:

   ```sh
   gh pr view 757 -R Urinet-ch/dokumentenmanagement --json state,isDraft,headRefName,baseRefName,mergeStateStatus,statusCheckRollup
   ```

   **Vor dem Wartungsfenster:** den aktuellen Draft-/Head- und CI-Stand prüfen; #757 bleibt bis zum Wechsel Draft.
   Den PR erst im Wartungsfenster unmittelbar vor dem Deploy in Schritt 9 mergen. Ein früherer Merge könnte dazu
   führen, dass ein anderer Deploy Stufe B vor der Bereinigung ausrollt. Den Diff nach dem Merge nochmals gegen die
   aktuelle Compose-Datei und die dazugehörige Infra-Konfiguration abgleichen. Der PR-Diff ändert
   `deploy/probe/compose.yml`; die Gate-Kopie muss für Stufe A beziehungsweise B separat abgestimmt werden.

3. **Fabian – synthetischen Probelauf und Schreibstopp bestätigen.** Den Probelauf nach Spec 09, 29.10, mit dem
   freigegebenen Ablauf aus Spec 09 abschliessen. Mit dem freigegebenen Compose-Bundle und lokalen Docker-Kontext
   zuerst den Trockenlauf, dann ausdrücklich den Stopp ausführen:

   ```sh
   python3 -m tools.wechsel.eingang stoppen \
     --compose-datei <freigegebene-compose-datei> --projekt <compose-projekt>
   python3 -m tools.wechsel.eingang stoppen \
     --compose-datei <freigegebene-compose-datei> --projekt <compose-projekt> --ausfuehren
   ```

   Das Werkzeug stoppt ausschliesslich `api` und `sftp` und verweigert Docker-Endpunkte über TCP oder SSH sowie
   gesetzte `DOCKER_HOST`-/`DOCKER_CONTEXT`-Overrides. Externe Upload- und Import-Sender zusätzlich über ihren
   freigegebenen Weg pausieren. Danach im Wechselprotokoll Zeitpunkt und Zähler festhalten und unabhängig prüfen,
   dass kein Upload mehr angenommen wird. **Erwartet:** letzter Upload ist bekannt, beide Dienste und alle externen
   Sender sind gestoppt, seit dem letzten Upload ist mindestens ein Tag vergangen. **Abbruch:** ein Dienst läuft
   weiter, ein Eingang schreibt noch, der Zeitpunkt ist unklar oder es kam nach dem Stopp ein Upload. Die Frist
   beginnt dann für betroffene Test-Buckets neu.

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
   Die produktiven Bucket-Präfixe als nichtleere, externe Datei (ein Präfix je Zeile) und die freigegebene exakte
   Bucket-Liste (ein Bucket je Zeile) ausserhalb des Repos bereitstellen. Zugangsdaten stehen ausschliesslich in
   einer AWS-Credentials-Datei mit Modus 600 und Abschnitt `[default]` (`aws_access_key_id`,
   `aws_secret_access_key`, optional `aws_session_token`); keine Schlüssel in Umgebungsvariablen oder Argumente
   kopieren. Der Endpoint steht allein in einer Datei; HTTP ist nur für Loopback zulässig. Region und Endpoint
   kommen aus dem freigegebenen Verfahren. Zuerst Trockenlauf, Zähler und Zielbestand prüfen:

   ```sh
   python3 -m tools.wechsel.s3 test-buckets-leeren \
     --zugangsdaten-datei <credentials-datei> --endpoint-datei <endpoint-datei> --region <region> \
     --bucket-liste <inventar-datei> --produktive-praefixe-datei <schutzdatei>
   ```

   Das Werkzeug akzeptiert nur den festgelegten Stufe-A-Testpräfix, sperrt jede Überschneidung mit den extern
   eingetragenen Produktiv-Präfixen und zeigt keine Zugangsdaten an. Erst nach Freigabe exakt derselben Dateien
   ausdrücklich löschen:

   ```sh
   python3 -m tools.wechsel.s3 test-buckets-leeren \
     --zugangsdaten-datei <credentials-datei> --endpoint-datei <endpoint-datei> --region <region> \
     --bucket-liste <inventar-datei> --produktive-praefixe-datei <schutzdatei> --loeschen
   ```

   Das Werkzeug listet Versionen und Löschmarken paginiert, löscht ohne Governance-Bypass-Option, prüft danach
   nochmals auf verbliebene Einträge und löscht erst dann den leeren Bucket. Ein S3-Fehler, eine aktive Sperre,
   ein geändertes Inventar oder ein verbliebener Eintrag bricht ab; keinen Bypass setzen und nicht blind
   wiederholen. Keine `--loeschen`-Option verwenden, bevor alle Sperren abgelaufen sind und der letzte Upload
   mindestens einen Tag zurückliegt.

   Vor dem Deploy die Stufe-A- und freigegebene Stufe-B-Compose-Datei auf getrennte, bislang nicht angelegte
   Daten-, Arbeits-, OCR- und Scan-Eingangs-Volumes prüfen:

   ```sh
   python3 -m tools.wechsel.volumen pruefen \
     --stufe-a-compose <stufe-a-compose> --stufe-b-compose <freigegebene-stufe-b-compose> \
     --projekt <compose-projekt>
   ```

   Nur wenn alle vier Volumes verschieden und die B-Volumes noch nicht vorhanden sind, kann der freigegebene
   Deploy-Weg sie leer neu anlegen. Die Prüfung führt keinen Deploy aus. Nach erfolgreichem B-Deploy, wenn die
   neuen Volumes existieren und die alten A-Volumes an keinem Container mehr hängen, den Trockenlauf ausführen
   und Inventar/Labels prüfen:

   ```sh
   python3 -m tools.wechsel.volumen alte-entfernen \
     --stufe-a-compose <stufe-a-compose> --stufe-b-compose <freigegebene-stufe-b-compose> \
     --projekt <compose-projekt>
   ```

   Erst nach erneutem Zielabgleich mit `--loeschen` ergänzen. Das Werkzeug entfernt nur die vier Compose-Volumes,
   deren Projekt- und Alias-Labels stimmen; es entfernt keine Container, Secrets oder B-Volumes. Keycloak- und
   Archivbestand nach dem Deploy mit `tools/wechsel_pruefen.py` gegen den freigegebenen Sollbestand für den frischen
   Stufe-B-Start prüfen.
   Das Testschlüsselpaar des Sicherungsfunktionstests nach Req 16.19 separat über den freigegebenen Weg verwerfen;
   Zugangsdaten sowie Daten-/Manifest-Schlüssel bleiben bestehen. Produktive und Probe-Schlüssel nicht anfassen.

   **Erwartet:** nur die bestätigten Stufe-A-Testdaten sind verworfen; Zugangsdaten und Daten-/Manifest-Schlüssel
   bestehen weiter; der Sollstand der Datenbanken wird nach dem Deploy lesend bestätigt; vor dem Deploy waren alle
   B-Volumes neu und fehlend, danach sind Datenbank, Arbeitsbereiche und Scan-Eingang auf diesen Volumes frisch.
   **Abbruch:** S3 verweigert Löschen, Auflistung ist unvollständig, Sperre aktiv, ein Ziel nicht eindeutig
   identifiziert oder eine nichtsynthetische Datei gefunden wird. Nicht umgehen, nicht verkürzen und nicht mit
   einem Bypass fortfahren.

8. **Fabian / Infra – produktive Ablage bereitstellen.** Nur den im freigegebenen Verfahren bestimmten Bucket und
   Projektwert einsetzen. Zuerst Trockenlauf, danach erst mit `--anwenden` und der exakten Zielbestätigung anlegen:

   ```sh
   python3 -m tools.wechsel.s3 produktiv-anlegen \
     --zugangsdaten-datei <credentials-datei> --endpoint-datei <endpoint-datei> --region <region> \
     --bucket <freigegebener-produktiv-bucket>
   python3 -m tools.wechsel.s3 produktiv-anlegen \
     --zugangsdaten-datei <credentials-datei> --endpoint-datei <endpoint-datei> --region <region> \
     --bucket <freigegebener-produktiv-bucket> --anwenden \
     --ziel-bestaetigen <freigegebener-produktiv-bucket>
   python3 -m tools.wechsel.s3 produktiv-pruefen \
     --zugangsdaten-datei <credentials-datei> --endpoint-datei <endpoint-datei> --region <region> \
     --bucket <freigegebener-produktiv-bucket>
   ```

   Die Erstellung aktiviert Versionierung und Object Lock und setzt die Bucket-Policy mit Deny auf
   `s3:BypassGovernanceRetention`. Es wird keine Default-Retention gesetzt. `produktiv-pruefen` liest die
   Bucket-Konfiguration erneut; vor App-Nutzung zusätzlich Projekt und Ziel unabhängig abgleichen. Diese Prüfung
   belegt weder Objekt-Retention noch produktive Sperrfristen.

   **Erwartet:** korrekte Zuordnung und wirksame Sperrkonfiguration belegt, Ziel leer. **Abbruch:** Object Lock,
   Versionierung oder Deny-Policy fehlen; Ziel ist nicht eindeutig leer oder nicht dem richtigen Mandanten
   zugeordnet. Produktive Sperren niemals verkürzen.

9. **Fabian – #757 mergen und den geprüften Stufe-B-Stand deployen.** Im Wartungsfenster den aktuellen PR-Head und
   seinen grünen CI-Nachweis prüfen, dann #757 unmittelbar vor dem Deploy mergen. Wenn das Deploy-Bundle Stufe B
   enthält und sämtliche Vorbedingungen erfüllt sind, in GitHub:
   **Repository → Actions → Infomaniak Deploy → Run workflow → Branch `main` → Run workflow**. Kein manuelles
   `docker compose up`, kein Deploy aus dem Draft-Branch und kein echter Beleg als Funktionstest.

   **Erwartet:** derselbe Workflow-Run weist den grünen CI-Nachweis, Budget- und Secret-Prüfungen, erfolgreiches
   Deploy, gesunde Container, öffentliche Health-Prüfung, keine Speicherabbrüche und gesunde andere Apps aus.
   Tatsächlich muss die freigegebene Compose-Datei `ARCHIV_STUFE: B`, den produktiven Bucket-Präfix, keine
   Höchstfristen und `manifest/` mit COMPLIANCE verwenden; API und Worker bleiben zusammen. Ein Workflow-Erfolg
   allein belegt weder produktiven Bucket-Object-Lock noch Zeitstempel, Backup oder VPS-Netztrennung.
   **Abbruch:** irgendein fehlgeschlagener Job, ein unerwarteter Stufe-A-Wert, Health-Fehler, Speicherabbruch,
   kranke andere App oder abweichende Netz-/Secret-Prüfung. Bei Rollback gilt
   [Deploy und Rollback](./deploy-rollback.md): Images werden zurückgesetzt, Compose-Datei, Migrationen,
   Datenbanken, Volumes und Object-Storage nicht. Kein echter Beleg vor erneuter Prüfung und Freigabe.

10. **Fabian – produktiven Realm und Mandant einrichten und Bestand prüfen.** Den produktiven Realm mit TOTP
    einrichten und Mandant `urinet` im Wegwerf-Container anlegen; den freigegebenen Ablauf aus 31.2 verwenden.
    Anmeldungen, Mandantenzuordnung und Rollen prüfen; keine Testkonten oder Testschlüssel übernehmen. Netz- und
    Portprüfung nach 16.28 sowie Geheimniszuordnung nach 16.29 dokumentieren.

    `tools/wechsel_pruefen.py` mit dem freigegebenen produktiven Sollbestand ausführen und zusätzlich Inventar,
    Rollen, Berechtigungszuweisungen, Buckets und Schlüssel gegen die Vorher-Aufstellung prüfen. Auch widerrufene
    und abgelaufene Testschlüssel sowie deaktivierte oder nicht zugeordnete Benutzer zählen.
    **Erwartet:** nur der explizit freigegebene Sollbestand ist vorhanden; keine Testkonten, Test-API-Tokens,
    Test-Webseiten-Schlüssel oder Testdaten. **Abbruch:** Abweichung, unvollständige Prüfung oder unklarer Eintrag.

11. **Infra – Probe-Gate für B vorbereiten.** Vor dem nächsten Sicherungs-/Probe-Lauf die exakt freigegebene
    `deploy/probe/compose.yml` aus dem gemergten Stand in die vom Gate verwendete Kopie übernehmen, den freigegebenen
    Infra-Deployweg benutzen und Quellstufe, Images, Netze, Limits und Secrets gegen den Repo-Stand prüfen. Die
    genaue Kopie, ihr Pfad, ihr Freigabe-/Deployweg und ihr ausgerollter Commit sind derzeit nicht dokumentiert;
    dies ist ein harter Blocker, bis Infra die Angaben und den Nachweis ausserhalb des Repos bereitstellt.
    `ARCHIV_RESTORE_QUELLSTUFE` bleibt für die letzte synthetische A-Probe `A`; für die B-Probe nach dem Wechsel
    muss es `B` sein. Nicht nur das Repo prüfen, sondern den Wert der tatsächlich verwendeten Gate-Kopie.

    **Erwartet:** freigegebene Kopie und Repo-Compose stimmen überein; B-Probe nutzt Quelle B, einen isolierten
    Probe-Bucket und ausschliesslich Probe-Zugangsdaten. Die API wird während der Probe nach dem Gate-Verfahren
    angehalten und bei jedem Ende wieder gestartet. **Abbruch:** fehlende Kopie, veralteter Stand, Quelle A für die
    B-Probe, ungeklärte Limits oder fehlerhafter Wiederanlauf.

12. **Fabian / Infra – Sicherung, Überwachung und Zeitstempel belegen.** Den ersten täglichen Sicherungslauf mit
    Archiv- und Keycloak-Datenbank, Realm, Bucket und Manifest-Schlüssel samt Zweitkopie prüfen; den tatsächlichen
    Backup-Gate-Bericht und Alarme kontrollieren. Danach `archiv.ueberwachung.sicherung-aktiv` nur einschalten,
    wenn die tägliche Sicherung tatsächlich läuft. Zeitstempeldienste und den ersten produktiven Manifest-Eintrag
    samt beiden RFC-3161-Stempeln nachweisen. Den Health-/Netz-/Secret-Betriebsnachweis sowie den erfolgreichen
    Restore-Probelauf der Stufe A vor dem Wechsel referenzieren.

    **Erwartet:** nur IDs und Zähler im Protokoll; gültige Sicherung und Zweitkopie, getestete Alarmierung,
    produktive Zeitstempel, Health und Netzschutz. Die vorhandenen Repo-Konfigurationen oder CI-Tests belegen diese
    Laufzeitprüfungen nicht. `tools/wechsel/s3.py` prüft die Bucket-Konfiguration, ist aber kein Nachweis für
    Objekt-Retention oder Projektzuordnung. Konkrete Bedienwege für TSA-Probe und Infra-Monitoring sind aktuell
    nicht in diesem Repo festgehalten und vor Ausführung bereitzustellen. **Abbruch:** fehlende Sicherung,
    Restore-Nachweis, Alarmierung, Zeitstempel oder unklare Zuständigkeit.

13. **Fabian / QA – Wechsel protokollieren und Go/No-go vorbereiten.** Die
    [Checkliste für echte Belege](./start-echtbelege.md) mit Betriebsnachweisen ausfüllen und 31.8 separat
    entscheiden. Aufgabe 31.8 verlangt vor dem ersten echten Beleg auch die Abnahme des Security Reviews der
    Priorität 1. Nur nach dokumentiertem Go und bestandenen Prüfungen Eingänge ausdrücklich wieder öffnen:

    ```sh
    python3 -m tools.wechsel.eingang starten \
      --compose-datei <freigegebene-compose-datei> --projekt <compose-projekt>
    python3 -m tools.wechsel.eingang starten \
      --compose-datei <freigegebene-compose-datei> --projekt <compose-projekt> --ausfuehren
    ```

    Erst danach externe Upload- und Import-Sender über ihren freigegebenen Weg wieder aktivieren.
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
- **Nach Beginn der Bereinigung, vor echten Belegen:** nicht behaupten, Stufe A sei unverändert oder vollständig
  wiederhergestellt. Keine weiteren Löschungen. Fabian entscheidet, ob ein neuer, ausschliesslich synthetischer
  Stufe-A-Stand aufgebaut oder der Wechsel nach Klärung wiederholt wird. Rollback nur gemäss
  [Deploy-/Rollback-Verfahren](./deploy-rollback.md); es setzt keine Daten oder Compose-Konfiguration zurück.
- **Nach produktivem Deploy, vor echten Belegen:** Eingänge geschlossen halten. Fehler, Head, Deploy-Lauf,
  Konfigurationsstand und Datenzustand ohne Geheimnisse festhalten. Korrektur nur über einen freigegebenen
  Deploy-/Infra-Weg und nach erneuter Prüfung aller abhängigen Gates. Kein blindes Wiederholen eines fehlgeschlagenen
  Deploys oder Löschen eines teilweise beschriebenen Buckets.
- **Nach Eingang echter Belege:** nie auf Stufe A mit verkürzten Sperren zurückschalten und keine produktiven
  Daten oder Bucket-Versionen verwerfen. Weitere Eingänge stoppen und nach
  [Wiederherstellungsanleitung](../wiederherstellung.md) vorgehen; Object Lock und Aufbewahrung bleiben verbindlich.

Eine Restore-Probe auf Stufe B (31.9) erfolgt nach dem Go und dem Probelauf mit echten Belegen, vor dem
Bestandsimport. Ihre erfolgreiche Durchführung ist kein Grund, echte Belege zu löschen oder auf Stufe A
zurückzukehren.
