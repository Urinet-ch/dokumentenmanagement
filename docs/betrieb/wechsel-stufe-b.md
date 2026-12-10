# Wechsel von Stufe A auf Stufe B

Drehbuch für den geplanten Wechsel am 29./30.12.2026 (Spec 01, Aufgabe 31.7). Stufe B ist der Produktivbetrieb auf
derselben VPS, nicht eine zweite Maschine (Entscheid Fabian vom 28.11.2026, Variante B). Dieses Dokument ist eine
Arbeitsanleitung, kein Betriebsnachweis und keine Freigabe für echte Belege. Betriebsnachweise gehören in die
[Wechselprotokoll-Vorlage](../abnahme/wechsel-stufe-b-vorlage.md), ausserhalb des Repos. Keine Betriebswerte,
Geheimnisse, Beleginhalte oder personenbezogenen Angaben hier eintragen.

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
| 31.2 und PR #757 | Gemergter, grüner Stand; B-Konfiguration und freigegebener Leerstartweg stimmen mit dem Deploy-Bundle überein. |
| 31.3 / 1.10 | Speichermessung und Schutzprüfung auf der VPS bestanden; Netze, Ports und Secret-Zuordnung tatsächlich geprüft. |
| 31.4 / 31.11–31.15 | Sicherung, Zweitkopie, vollständiger grüner Restore-Probelauf auf Stufe A sowie Wiederanlauf der API und Alarme belegt. |
| 31.5 | Monitoring und Alarmierung eingerichtet und geprüft; Wartungsfenster der Restore-Probe korrekt berücksichtigt. |
| 31.6 | Leistungsmessung auf der VPS abgeschlossen; allfälliges verfehltes Ziel Fabian als Entscheid vorgelegt. |
| 31.10 | Im Infra-Repo dokumentiertes eigenes Netz für Traefik und Archiv. Die Aufgabenliste sagt, es sei umgesetzt und ausgerollt; dieser Text hat das nicht geprüft. |
| Probe-Compose-Kopie | Im Infra-Repo ist nicht dokumentiert, wo die vom Gate verwendete Kopie von `deploy/probe/compose.yml` liegt und wie sie freigegeben und ausgerollt wird. Pfad, Commit und Übereinstimmung fehlen als Nachweis. |
| `ARCHIV_RESTORE_QUELLSTUFE` | Auf `main` steht derzeit `A`. Der PR-Diff schlägt `B` vor. Für die letzte Stufe-A-Probe muss die Quelle `A` sein; für die Probe nach dem Wechsel (31.9) muss `B` gelten. Tatsächlicher Wert in der Gate-Kopie und Wechselzeitpunkt sind nicht belegt. |
| Produktiver Bucket | Es fehlt hier ein freigegebener, nachvollziehbarer Klickweg oder Befehl für Anlage und Prüfung des Produktiv-Buckets. Versionierung, Object Lock und Bucket Policy (Deny auf `s3:BypassGovernanceRetention`) müssen vor Nutzung am echten Ziel belegt sein. |
| Zeitstempeldienste | Die Repo-Compose-Datei enthält `sgpki,freetsa`; das belegt weder Erreichbarkeit noch einen erfolgreichen produktiven RFC-3161-Stempel. Das erste produktive Manifest mit beiden Zeitstempeln ist nachzuweisen. |
| Test-/Produktivinventar | `tools/wechsel_pruefen.py` vergleicht Archiv- und Keycloak-Datenbankbestände, aber nicht Buckets, Dokumente, tatsächliche Rollenzuweisungen oder andere Identitätsquellen. Dafür sind vollständige, getrennte Nachweise nötig. |
| Ein-/Ausgangsstopp und Bereinigung | Im Repo fehlt ein freigegebener konkreter Stopp-/Wiederanlaufweg für Eingänge sowie ein geprüfter Bedienweg zum Leeren der S3-Versionen und Löschmarken ohne Bypass. Vorhandene Befehle/Clickpaths aus dem Infra-/Betriebsverfahren sind beizulegen; nicht improvisieren. |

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
   gh pr view 757 -R Urinet-ch/dokumentenmanagement --json state,isDraft,headRefName,baseRefName,mergeStateStatus
   ```

   **Erwartet, bevor es weitergeht:** PR gemergt, Ziel-Branch `main`, aktueller Stand grün und in `main` geprüft.
   Am Stand dieses Dokuments ist #757 Draft; darum kein Merge, kein Deploy und kein Wechsel. Den Diff danach nochmals
   gegen die aktuelle Compose-Datei und die dazugehörige Infra-Konfiguration abgleichen. Der PR-Diff ändert
   `deploy/probe/compose.yml`; die Gate-Kopie muss für Stufe A beziehungsweise B separat abgestimmt werden.

3. **Fabian – synthetischen Probelauf und Schreibstopp bestätigen.** Den Probelauf nach Spec 09, 29.10, mit dem
   freigegebenen Ablauf aus Spec 09 abschliessen. Danach sämtliche Uploads und automatisierten Eingänge der Stufe A
   nach dem freigegebenen Infra-Bedienweg stoppen. Im Wechselprotokoll nur Zeitpunkt und Zähler festhalten.
   **Erwartet:** letzter Upload ist bekannt, alle Eingänge sind gestoppt, seit dem letzten Upload ist mindestens ein
   Tag vergangen. **Abbruch:** es gibt keinen dokumentierten Stoppweg, ein Eingang schreibt noch, der Zeitpunkt ist
   unklar oder es kam nach dem Stopp ein Upload. Die Frist beginnt dann für betroffene Test-Buckets neu.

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
   Belege auf Stufe A liegen. **Erwartet:** Fabian erteilt die dokumentierte Freigabe für die Bereinigung.
   **Abbruch:** jeder offene Punkt, neue Schreibaktivität, nicht abgelaufene Sperre oder Widerspruch zwischen
   Inventar und Datenbank. Die Löschwege für Buckets, Datenbanken, Volumes und Scan-Eingang sind in den verfügbaren
   Repo-Dokumenten nicht vollständig als sichere, ausführbare Befehle beschrieben; bis Infra den freigegebenen
   Ablauf und Zielabgleich vorlegt, ist keine Bereinigung auszuführen.

   > **PUNKT OHNE RÜCKKEHR – Beginn der Bereinigung.** Das erste Leeren/Löschen eines Stufe-A-Buckets oder das
   > Verwerfen der Stufe-A-Datenbanken ist endgültig. Ein Image-Rollback stellt weder Objekte noch Datenbanken,
   > Volumes oder die frühere Compose-Konfiguration wieder her. Nicht mit dem produktiven oder Probe-Bucket
   > verwechseln; nie Governance-Bypass oder Inhaber-Zugang verwenden.

7. **Fabian / Infra – Stufe-A-Testdaten bereinigen.** Nur die zuvor inventarisierten Stufe-A-Test-Buckets und
   Versionen einschliesslich `manifest/` bereinigen, nach Ablauf sämtlicher Sperren und mit dem App-Schlüssel ohne
   Bypass-Header. Anschliessend vollständig nachprüfen, dass weder Buckets noch Versionen oder Löschmarken
   übrigbleiben. Archiv- und Keycloak-Datenbanken nach dem in #757 freizugebenden Leerstartweg leer neu bereitstellen;
   Test- und Scan-Eingangsdaten gezielt prüfen und entfernen. Stufe-A-Volumes erst nach eindeutigem Zielabgleich
   entfernen. Produktive Datenbanken, Test-/Probe-Buckets mit anderem Zweck und produktive oder Probe-Schlüssel
   nicht anfassen.

   **Erwartet:** nur die bestätigten Stufe-A-Testdaten sind verworfen; Zugangsdaten und Daten-/Manifest-Schlüssel
   bestehen weiter; Datenbanken sind leer; Eingang und neue Volumes sind leer. **Abbruch:** S3 verweigert Löschen,
   Auflistung ist unvollständig, Sperre aktiv, ein Ziel nicht eindeutig identifiziert oder eine nichtsynthetische
   Datei gefunden wird. Nicht umgehen, nicht verkürzen und nicht mit einem Bypass fortfahren.

8. **Fabian – sauberen Bestand prüfen.** Realm und Mandant erst nach dem Leerstart gemäss freigegebenem Ablauf
   anlegen. `tools/wechsel_pruefen.py` mit dem freigegebenen produktiven Sollbestand ausführen und zusätzlich
   Inventar, Rollen, Berechtigungszuweisungen, Buckets und Schlüssel gegen die Vorher-Aufstellung prüfen. Auch
   widerrufene und abgelaufene Testschlüssel sowie deaktivierte oder nicht zugeordnete Benutzer zählen.
   **Erwartet:** nur der explizit freigegebene Sollbestand ist vorhanden; keine Testkonten, Test-API-Tokens,
   Test-Webseiten-Schlüssel oder Testdaten. **Abbruch:** Abweichung, unvollständige Prüfung oder unklarer Eintrag.

9. **Fabian / Infra – produktive Ablage bereitstellen.** Den im gemergten 31.2-Stand und im Betriebsverfahren
   bezeichneten produktiven Bucket anlegen. Vor jeder App-Nutzung Versionierung, Object Lock und die Bucket Policy
   mit Deny auf `s3:BypassGovernanceRetention` am richtigen Projekt und Bucket nachweisen. Nur das erwartete leere
   Ziel freigeben. Ein konkret geprüfter Infomaniak-Klickweg oder ein freigegebener Provisionierungsbefehl fehlt
   derzeit in dieser Anleitung: diesen Weg samt Bestätigung des tatsächlich ausgewählten Buckets vor dem
   Wartungsfenster ergänzen, nicht im Fenster erraten.

   **Erwartet:** korrekte Zuordnung und wirksame Sperrkonfiguration belegt, Ziel leer. **Abbruch:** Object Lock,
   Versionierung oder Deny-Policy fehlen; Ziel ist nicht eindeutig leer oder nicht dem richtigen Mandanten
   zugeordnet. Produktive Sperren niemals verkürzen.

10. **Fabian – geprüften Stufe-B-Stand deployen.** Nur wenn #757 gemergt ist, sein CI-Nachweis am aktuellen
    `main`-Head grün ist, das Deploy-Bundle Stufe B enthält und sämtliche Vorbedingungen erfüllt sind, in GitHub:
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
    Laufzeitprüfungen nicht. Konkrete Bedienwege für Object-Storage-Prüfung, TSA-Probe und Infra-Monitoring sind
    aktuell nicht in diesem Repo festgehalten und vor Ausführung bereitzustellen. **Abbruch:** fehlende Sicherung,
    Restore-Nachweis, Alarmierung, Zeitstempel oder unklare Zuständigkeit.

13. **Fabian / QA – Wechsel protokollieren und Go/No-go vorbereiten.** Die
    [Checkliste für echte Belege](./start-echtbelege.md) mit Betriebsnachweisen ausfüllen und 31.8 separat
    entscheiden. Aufgabe 31.8 verlangt vor dem ersten echten Beleg auch die Abnahme des Security Reviews der
    Priorität 1. **Erwartet:** alle Checklistenpunkte belegt und ein dokumentiertes Go. Bei No-go bleiben Eingänge
    für echte Belege geschlossen; Fabian entscheidet über Stichtag und Massnahmen. Der erste echte Beleg ist nicht
    Teil dieses Wechseldrehbuchs.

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
