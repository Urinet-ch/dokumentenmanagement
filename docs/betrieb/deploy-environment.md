# Deploy-Environment (SR-B12-03)

**Status:** Angewendet am 13.12.2026 (`environment: produktion` im Deploy-Job); die
Environment-Secrets hatte Fabian am 13.12.2026 eingetragen. Die Repository-Secrets
sollten bis zu einem erfolgreichen Deploy mit Environment bestehen bleiben.
Lesende Nachprüfung am 20.12.2026 (Claude): `produktion` lässt nur den Branch `main` zu,
keine Tags. Alle Deploy-Secrets des Archivs liegen in der Umgebung, auf Repo-Ebene keine mehr;
der Deploy vom 20.12. lief damit. MF-38: nachgeprüft, bestanden.

1. In den Repository-Einstellungen das Environment `produktion` anlegen. Die für den
   Deploy-Job verwendeten Secrets anhand des Workflows vollständig als Environment-Secrets
   hinterlegen; Werte aus der dafür vorgesehenen sicheren Quelle übernehmen, nicht in
   Dateien, Protokolle oder Kommentare schreiben. GitHub zeigt vorhandene Secret-Werte
   nicht erneut an.
2. Schutzregel nur für `main` setzen (keine Tags, Entscheid Fabian 20.12.2026) und, soweit im
   GitHub-Tarif verfügbar, erforderliche Freigaben durch berechtigte Personen aktivieren.
   Verfügbarkeit und Wirkung der Regeln vor der Anwendung prüfen; nicht verfügbare
   Regeln als offen festhalten. Die bestehenden Repository-Variablen bleiben erhalten:
   Die Job-Bedingung wird vor der Zuweisung zum Environment ausgewertet.
3. Vor dem Entfernen von Repository-Secrets prüfen, welche anderen Workflows sie ebenfalls
   benötigen, und deren Versorgung separat sicherstellen. Gleichnamige Environment-Secrets
   haben im Job Vorrang; fehlende Environment-Secrets können aber durch gleichnamige
   Repository-Secrets verdeckt werden. Erst nach vollständiger Übernahme und Prüfung
   nicht mehr benötigte Repository-Secrets entfernen.
4. **Erledigt:** Der Deploy-Job verwendet seit #1322 `environment: produktion`.
   Änderungen an dieser Zuordnung werden über einen PR geprüft. Vor einer späteren
   Freigabe eines Deploy-Laufs prüfen, dass das Environment und die Schutzregeln im
   Lauf angezeigt werden und alle benötigten Secrets vorhanden sind.

## Zugangsbeschränkung (Spec 16; Workflow-Arbeit 53.7 offen)

Diese Tabelle dokumentiert die vorgesehenen Schalter, nicht ihre Aktivierung. Werte gehören
ausschliesslich in die dafür vorgesehene Deploy-Konfiguration; keine Werte oder Adressbereiche
in dieses Repository übernehmen.

Die Standard-Compose-Datei behält die Länder-Sperre bei. `ARCHIV_LANDSPERRE=aus` wählt die
separate Notfall-Variante ohne Länder-Sperre; ein solcher Deploy muss sichtbar gewarnt und als
Notfall gemeldet werden. `ARCHIV_ANMELDUNG_NUR_TAILNET=ein` wählt die separate Variante, welche
den Anmeldezugang auf die in der Deploy-Konfiguration freigegebenen Tailnet-Bereiche begrenzt.
Der Deploy-Workflow (Schritt «Zugangsvarianten», Aufgabe 53.7) lässt für alle drei Schalter nur `ein`
oder `aus` zu; leer gilt als Standard (Länder-Sperre ein, Anmeldevariante und Notaus aus), jeder andere Wert
bricht den Deploy ab. Die Schalter sind Variablen der Umgebung `produktion`, die Quellbereiche der
Anmeldevariante ein Geheimnis derselben Umgebung (Betriebswert). Mit Variante führt «Bundle schnüren»
die Overrides zur `compose.yml` des Bundles zusammen und schreibt `ARCHIV_LANDSPERRE=aus`
beziehungsweise die geprüften Quellbereiche in die `.env` des Bundles; die Compose-Policy der VPS
prüft das Ergebnis. Die Notfallvariante erscheint im Lauf als Warnung; Aufgabe 53.7 insgesamt
bleibt offen. Die
Alarmierung `ZUGANG_NOTFALL` ist mit 54.2 umgesetzt: Bei aktivem Notfallschalter protokolliert jeder
API-Start den Zustand; je Schalter wird bis zur Rückstellung höchstens eine Mail ausgelöst. Ein
weiterer Deploy mit unverändert gesetztem Schalter löst keine neue Mail aus. Die Anmeldevariante
setzt zusätzlich voraus, dass der interne Bezug der Anmeldedienst-Metadaten nach Aufgabe 53.4
bestätigt ist und die Compose-Policy der VPS die feste Form der Tailnet-Quellsperre am
Anmelde-Router zulässt.

| Einstellung | Zweck |
| --- | --- |
| `ARCHIV_LANDSPERRE` | Notfallübersteuerung der Länder-Sperre für einen freigegebenen Deploy. |
| `ARCHIV_ANMELDUNG_NUR_TAILNET` | Option, den Anmeldezugang auf das Tailnet zu beschränken. |
| `ARCHIV_TAILNET_BEREICHE` | Deploy-Konfiguration für die Quellbereiche der Anmeldevariante; nur Teilnetze des IPv4-Tailnet-Bereichs (wie die Compose-Policy auf der VPS). |
| `ARCHIV_NUR_TAILNET_NOTAUS` | Notfallübersteuerung des App-Schalters beim Start (`ein`/`aus`). Bei `ein` schreibt «Bundle schnüren» sie in die `.env` des Bundles und der Lauf zeigt eine Warnung; leer gilt als `aus`, andere Werte brechen den Deploy ab. |
| Zusatzbereiche | Werden ausschliesslich über den vorgesehenen Infra-Deploy verwaltet; Namen und Werte hier nicht festhalten. |

Ablauf im Notfall, Rückstellung, Alarme und Geltungsbereich der Middleware:
[Zugangsbeschränkung, Notfallanleitung](zugangsbeschraenkung.md#notfallanleitung).

Der gemeinsame Middleware-Verweis lautet ausschliesslich `geo-ch@file`. Zusätzliche Bereiche
werden dort geprüft und im Deploy-Protokoll nur gezählt. Deploy-Variablen und die dazugehörige
Workflow-Anpassung aus Aufgabe 52.3 bleiben bei Fabian; bis dahin sind die Schalter nicht als
aktiviert vorauszusetzen.

Für den Deploy mit den Archiv-Routern aus Aufgabe 53.5 gilt: nicht vor
Urinet-ch/infomaniak-vps#73 und #77 + einrichten.sh deployen. Erst danach ist `geo-ch@file` auf der VPS
verfügbar.

## Rückweg

Falls die Umstellung zurückgenommen werden muss, zuerst die Versorgung aller betroffenen
Workflows mit den benötigten Repository-Secrets aus der sicheren Quelle wiederherstellen.
Anschliessend `environment: produktion` im Job `deploy` über einen PR entfernen. Die
Umgebungsregel «nur main» bleibt bestehen. Das Environment erst entfernen, wenn keine
Jobs es mehr benötigen; Secret-Werte bleiben dabei ausserhalb des Repositories und der
Protokolle.

## Soll-Regeln und lesende Prüfung (SR-B12-10)

Für `main` gilt: Änderungen kommen per Pull Request mit grüner CI einschliesslich
Secret-Scan; gemergt wird nur per Squash. Direkte Änderungen, erzwungenes
Überschreiben und Löschen des Branches sollen ausgeschlossen sein. Die
unabhängige Freigabe ist gemäss dem dokumentierten Entscheid nicht vorausgesetzt
([Entscheidungsblatt](../sicherheit/abnahme-44-7-entscheidungsblatt.md)).

Für `produktion` ist ausschliesslich der Branch `main` zugelassen, keine Tags.
Der Deploy wird seit #1617 von Hand auf `main` gestartet; der Workflow prüft
zusätzlich den Commit und den CI-Nachweis. Allfällige Freigaberegeln der
Umgebung sind nach Verfügbarkeit und den geltenden Entscheiden zu prüfen.

Fabian prüft den **Ist-Stand**, einschliesslich aktiver Rulesets, klassischem
Branch-Schutz, Ausnahmen und Umgebungsregeln, lesend mit:

```sh
gh api 'repos/Urinet-ch/dokumentenmanagement/rules/branches/main'
gh api 'repos/Urinet-ch/dokumentenmanagement/branches/main/protection'
gh api 'repos/Urinet-ch/dokumentenmanagement/rulesets?includes_parents=true'
gh api 'repos/Urinet-ch/dokumentenmanagement/environments/produktion'
gh api 'repos/Urinet-ch/dokumentenmanagement/environments/produktion/deployment-branch-policies'
```

Ruleset-Details und deren Geltungsbereich bei Bedarf ebenfalls lesend abrufen.
Die Ergebnisse mit den Soll-Regeln vergleichen; Verfügbarkeit und
Berechtigungen berücksichtigen. Ein Fehler oder eine leere Antwort ist kein
Nachweis einer wirksamen Regel. Abweichungen und nicht prüfbare Punkte bleiben
offen; die Umgebungsnachprüfung MF-38 wurde davon unabhängig am 20.12.2026 bestanden.
