# Notfallunterlagen

> **Entwurf; nicht freigegeben.** Dies ist eine leere Vorlage. Personendaten, Kontaktweg, Verwahrungsort und
> Zugangswerte ausschliesslich in den geschützten Notfallunterlagen eintragen. Der Notfallkontakt übernimmt den
> Wiederaufbau ohne Verfügbarkeit des Inhabers. Diese Prüfliste belegt weder vorhandene Zugänge noch
> Betriebsbereitschaft. Sicherung mit Zweitkopie, Restore-Probe und Hash-Spiegel sind separat zu belegen.

## Kurzablauf im Ernstfall

1. Vorfall protokollieren und den vorhandenen Ist-Zustand einschliesslich beschädigter oder unvollständiger Daten
   unverändert aufbewahren. Noch nichts überschreiben oder ausdünnen.
2. Notfallkontakt informieren und neue Eingänge sowie Schreibvorgänge nach dem freigegebenen Stilllegungsverfahren
   anhalten lassen; Sicherungsstände unverändert bewahren.
3. Sicherungsstand aus dem freigegebenen Weg beziehen und Herkunft, vollständige Kette, Manifestnachweis,
   Prüfsummen sowie Registerzuordnung unabhängig prüfen. Ziel und Deploy-Übergang nur nach freigegebenem Verfahren
   vorbereiten. Fehlt ein abgeschottetes Ziel, ein unabhängiger Registerabgleich oder der produktive Sperrabgleich,
   stoppen und eskalieren; nicht improvisieren. Eine erfolgreiche Workflow-Anzeige genügt nicht. Lokale Übungen
   verwenden nur synthetische Daten und sind kein Produktionsnachweis.
4. Datenbanken und Realm immer in einem getrennten, neuen Ziel mit leeren Datenbanken wiederherstellen. Einen Dump
   ausschliesslich in eine leere Datenbank einspielen, nie in eine bestehende; bestehende Realms nicht überschreiben.
   Erst danach den Bucket behandeln: Bei intaktem Bucket diesen unverändert lassen; bei verlorenem Bucket die
   vollständige Kette mit Inventar in einem neuen, leeren Ziel mit Versionierung und Object Lock wiederherstellen,
   ohne `--kappen`. Weder Teilstände fortsetzen noch Produktionsdaten mit einer lokalen Übung oder einem regulären
   Deploy überschreiben.
5. Vor der ersten Übernahme alle Mandanten im Trockenlauf prüfen und anhand der Tagesausgaben je Mandant die
   abweichungsfreien Anfangstage bestimmen. Diese Tage für alle Mandanten mit dem normalen Manifestlauf festhalten:
   App beziehungsweise Worker dafür vorübergehend starten, den Lauf abwarten und vor der ersten Übernahme wieder
   anhalten. Eingänge und Nutzerzugriffe dabei geschlossen halten.
   Der erwartete Abbruch am ersten abweichenden Tag markiert das Ende der Anfangstage; andere Fehler sind zu klären.
   Danach für jeden Mandanten den letzten Datenbank-Manifesttag neu ermitteln; dieser aktualisierte Stand gilt für
   dessen erste Übernahme.
6. Für jeden `archiv manifest wiederherstellen`-Aufruf zuerst `--trockenlauf` ausführen und die Tagesausgabe prüfen.
   Gemeldeten Datenverlust oder Abweichungen je Tag mit Dokument-IDs, Soll und Ist im Vorfallprotokoll festhalten
   und prüfen, ob ein neuerer Sicherungsstand den Verlust vermeidet. Falls ja, nicht übernehmen, sondern mit diesem
   Stand ab Schritt 3 in einem neuen, leeren Ziel beginnen. Sonst erst weiterfahren, wenn die Ursache bekannt ist und
   der Inhaber (nicht erreichbar: der Notfallkontakt) die Übernahme im Protokoll freigegeben hat; das Programm fragt nicht nach.
   Bei Ablehnung, unvollständigem Tag, technischem Fehler oder ungeklärtem Befund stoppen und klären.
7. Nach geprüftem Trockenlauf denselben Aufruf mit `--uebernehmen` ausführen; höchstens sieben Tage je Aufruf.
   Schritte 6 und 7 je Aufruf wiederholen. Ab der ersten Übernahme für alle Teilaufrufe desselben Mandanten
   denselben ursprünglichen `--stand` verwenden und mit dem unmittelbar nächsten Tag fortfahren.
   Zwischen Teilaufrufen keinen normalen Manifestlauf starten;
   App und Worker angehalten lassen. `--neue-wiederherstellung` nur bei einem neuen Restore aus einem Dump verwenden,
   der nach einer früheren Übernahme erstellt wurde.
8. Nach allen Teilaufrufen aller Mandanten Dienste starten; bei älterer wiederhergestellter Zugangs-Version die API
   neu starten. Den vorgesehenen Prüflauf je Mandant ausführen sowie Register, Bestand, Sperren, Zeitstempel und spätere
   Löschfolgen prüfen.
9. Anmeldung, Dokumentzahlen, Beispieldokumente, Zusatzdienste, Alarmierung, Sicherung und Überwachung ebenfalls
   prüfen. Nur den freigegebenen Deploy-Workflow mit gültigem CI-Nachweis verwenden; bei Fehler oder fehlender
   Health-Prüfung Zugriffe geschlossen halten. Erst nach dokumentierter Prüfung aller Voraussetzungen und
   ausdrücklicher Freigabe Produktionszugriffe öffnen; Details stehen unter [Reihenfolge](../wiederherstellung.md#reihenfolge) und
   [Manifest-Abgleich bei intaktem Bucket](../wiederherstellung.md#manifest-abgleich-bei-intaktem-bucket).

Die [Wiederherstellungsanleitung](../wiederherstellung.md) ist für den produktiven Ablauf erst teilweise freigegeben.
Bis zum Abschluss der Wiederherstellung und Freigabe nicht in Produktion fortfahren.

## Zweck und erste Schritte

Diese Anleitung unterstützt den im Formular bezeichneten Notfallkontakt bei Ausfall, Datenverlust oder Verdacht
auf kompromittierte Zugänge. Der Treuhänder meldet den Vorfall an diesen Kontakt; Kontaktweg und Stellvertretung
stehen ausschliesslich im geschützten Formular. Der Notfallkontakt übernimmt Schlüsselverwaltung und Koordination.
Über Wiederanlauf und Betriebsfreigabe entscheidet der Inhaber; ist er nicht erreichbar, entscheidet der
Notfallkontakt (entschieden von Fabian am 29.12.2026). Der Ablauf darf nicht vom Inhaber oder dessen Geräten, Konten oder Erreichbarkeit abhängen.
Vor jedem Restore sind Sicherungsdateien und ihre Prüfsummen anhand eines gültigen Manifests zu prüfen.
Wiederherstellungen erfolgen zuerst in einer getrennten Umgebung. Der vollständige produktive Sperrabgleich
ist noch offen; eine Freigabe setzt dessen Nachweis, einen erfolgreichen Prüflauf und vollständige
Betriebsnachweise voraus. Übungen verwenden ausschliesslich synthetische Daten. (Spec 01, Req 16.2–16.3, 16.7;
[Wiederherstellungsanleitung](../wiederherstellung.md))

Bei jedem Vorfall: Datum/Zeit und betroffene Systemkomponente festhalten, den Ersatzkontakt aus dem privaten
Formular verwenden, falls der Notfallkontakt nicht erreichbar ist, und keine Schlüssel, Dokumentinhalte oder
Personendaten in Notizen oder Meldungen aufnehmen. Keine Sicherung ausdünnen und keine Daten überschreiben.
Protokoll und Übungsnachweis enthalten nur IDs und Zähler (Req 16.7).

## Szenarien

| Szenario und Erkennung | Sofortmassnahme | Wiederherstellung und Nachweis |
| --- | --- | --- |
| **Archiv/VPS nicht erreichbar:** Health-Prüfung schlägt fehl oder zuständige Person meldet Ausfall. | Vorfall dem Notfallkontakt über den privaten Kontaktweg melden; keine zweite VPS oder Instanz eigenmächtig starten. | Den Wiederaufbau nach [Wiederherstellungsanleitung](../wiederherstellung.md) eröffnen. Die Anleitung benennt offene technische Schritte; bis zu deren Klärung keine Freigabe. (Req 16.1–16.3) |
| **Datenbank verloren oder beschädigt:** Datenbank nicht verfügbar, Sicherungsalarm oder Restore-Prüfung findet Abweichungen. | Neue Schreibvorgänge nach dem freigegebenen Stilllegungsverfahren unterbinden; keine beschädigte Datenbank überschreiben. | Nur einen Snapshot verwenden, dessen SHA-256 in einem gültigen Manifest belegt ist. Der Import ist nur im dokumentierten, abgeschotteten Ziel zulässig. Fehlt dieses Ziel oder der Nachweis, stoppen. (Req 15.5, 16.2–16.3; `docs/wiederherstellung.md`) |
| **Bucket beschädigt oder unvollständig:** Prüflauf oder Manifestprüfung meldet fehlende/abweichende Dateien. | Weitere Änderungen und Löschungen am betroffenen Bestand unterlassen; Abweichung und betroffene IDs dem Notfallkontakt melden. | Inventar und vollständige Exportkette in einem neuen, leeren Ziel verwenden; Sperren nach Inventar unverändert setzen. Der dokumentierte Zweitkopie-Abruf ist mit echten Daten noch nicht geprobt; der Produktionsrestore erfordert ein freigegebenes Ziel. (Req 6.5, 15.5, 16.3, 16.27) |
| **Schlüssel verloren oder kompromittiert:** Schlüssel fehlt, wurde offengelegt oder ein Zugriff ist nicht erklärbar. | Schlüssel nicht weiterverwenden und keine Schlüsselwerte in Meldungen kopieren. Notfallkontakt veranlasst Sperrung oder Ersatz über das im privaten Formular bezeichnete Anbieter- und Ersatzverfahren. | Privaten Sicherungsschlüssel aus dem versiegelten Satz beziehen. Ohne den passenden Schlüssel keine Entschlüsselung versuchen. Ein Wechsel des Probe-Schlüssels erfordert einen neuen Vollexport; der Probe-Schlüssel gehört nicht in die Notfallunterlagen (Req 16.8, 16.12, 16.23). |
| **Zweitkopie nicht lesbar:** Sicherungs-Workflow oder Integritätsprüfung schlägt fehl oder benötigte Stände sind nicht abrufbar. | Lauf nicht ausdünnen; den Notfallkontakt informieren und keinen ungeprüften Stand verwenden. | Den Abruf nach [Wiederherstellungsanleitung, «Zweitkopie auf einem Mac abrufen»](../wiederherstellung.md#zweitkopie-auf-einem-mac-abrufen) verwenden. Der echte Abruf und der anschliessende Produktionsrestore sind noch nicht geprobt; ohne bestätigte Prüfsummen und freigegebenes Ziel stoppen. Ein grüner Workflow-Status allein belegt keinen erfolgreichen Restore. (Req 16.2–16.3) |
| **Hash-Spiegel fehlt oder weicht ab:** Lauf-Manifest oder Prüfsumme ist nicht verfügbar oder stimmt nicht überein. | Probe oder Wiederherstellung mit ungeprüftem Material nicht fortsetzen; Befund dem Notfallkontakt melden und Nachweise erhalten. | Notfallkontakt stoppt bei fehlendem Herkunfts-, Manifest- oder Prüfsummennachweis. Getrennte Rechte, Fehlerfälle und Betriebsnachweis bleiben gemäss Aufgabe 31.15 zu prüfen. |
| **Scan-Eingang gestört oder Zugang nicht vertrauenswürdig:** Übertragung an den SFTP-Eingang scheitert oder Zugang ist nicht vertrauenswürdig. | Notfallkontakt informieren; bei Verdacht den betroffenen Zugang über den vorgesehenen Anbieterweg sperren lassen. Papieroriginale behalten und keine Ersatzübertragung improvisieren. | Zugang und Übertragungsweg nach dem freigegebenen Verfahren prüfen oder ersetzen; danach Übertragung und Stapelbilanz kontrollieren. Einrichtung und produktive Aktivierung sind separat nachzuweisen. |
| **Konto gesperrt:** Ein im Formular verzeichnetes Konto ist nicht erreichbar oder die Anmeldung wird abgewiesen. | Zugangsdaten nicht umgehen oder an andere Personen weitergeben; Notfallkontakt verwendet den im privaten Formular genannten Wiederherstellungs- oder Ersatzkontakt. | Kontozugriff über den freigegebenen Anbieterweg klären. Erst nach Freigabe und Prüfung einer manifestbestätigten Sicherung fortfahren; Anbieterwechsel nicht eigenmächtig vornehmen. (Req 16.2–16.3) |
| **Zugangsbeschränkung erfordert Notfallzugang:** Tailnet-Zugang oder Passkey für die Zugangseinstellung ist nicht verfügbar. | Inhaber entscheidet, ob ein Notfall-Deploy nötig ist. Ausschliesslich den freigegebenen Deploy-Weg verwenden; keine direkte Serveränderung und keine Werte in Meldungen übernehmen. | Die [Notfallanleitung im Betriebsdrehbuch Zugangsbeschränkung](../betrieb/zugangsbeschraenkung.md#notfallanleitung) beschreibt Schritt für Schritt den Deploy aus dem Ausland ohne Tailnet, den Notaus des Schalters «nur Tailnet» und die Rückstellung (Spec 16, Req 10.4). Jeder Start mit aktivem App-Notaus wird protokolliert und alarmiert. Nach Wiederherstellung die Notfallvariablen entfernen, normal deployen und den Alarmstatus prüfen. |

Die lokale Übung `deploy/backup/restore-uebung-lokal.sh` ist ein synthetischer Test im Entwicklungsumfeld. Sie ist
kein Nachweis des Sicherungstransports, der Zweitkopie oder der wiederkehrenden Restore-Probe auf der VPS
(`deploy/backup/README.md`, Spec 01, Aufgaben 31.4 und 31.9).

Während der Restore-Probe wird die produktive API im Wartungsfenster angehalten. Der Werkzeug-Dienst gehört zum
Produktionsbetrieb, ist aber nicht Teil der Probe; die produktive API hängt von seiner Gesundheit ab. Vor und nach
dem Fenster ist der Dienststatus gemäss freigegebenem Ablauf zu prüfen. Aus dem Anhalten der API nicht ableiten,
dass der Werkzeug-Dienst ebenfalls angehalten wurde oder automatisch wieder anläuft.

## Formular für den versiegelten Satz

**Leere Vorlage:** Keine Werte, Kontonamen, Adressen, Codes oder Schlüssel in dieses Repository eintragen.
Den ausgefüllten Satz geschützt ausserhalb des Systems aufbewahren. Für jede Zeile im getrennten Satz den
geschützten Verwahrungsort oder sicheren Bezugsweg, die zuständige Person, Ersatzverfahren und Prüfdatum
eintragen. Die Tabelle ist eine Inventarliste, kein Nachweis vorhandener Zugänge.

| Feld | Eintrag im getrennten Satz |
| --- | --- |
| Verantwortlich / Stellvertretung | |
| Notfallkontakt / unabhängige Stellvertretung / Kontaktweg | |
| Fachkundige Infrastrukturhilfe / Erreichbarkeit ohne Inhaber | |
| Ort des versiegelten Satzes | |
| Lokaler Arbeitsordner / privater Datenträger / Dateipfade für Sicherung | |
| Zweitkopie-Repository / Zugriffsziel / Lauf- und Bucket-Tags | |
| Stand des letzten vollständigen Betriebsnachweises / Dokumentzahlen je Mandant | |
| Administrationszugang / Hostidentität / Compose-Verzeichnis und -Datei der Zielumgebung | |
| Siegel geprüft am / durch | |
| Letzte Vollständigkeitsprüfung / nächste Prüfung | |

| Schlüssel oder Zugang | Zweck und Verwendung | Ohne ihn | Bezug / zuständig / geprüft |
| --- | --- | --- | --- |
| Anbieter- und DNS-Verwaltung | Ersatzsystem und Namensdienst bereitstellen | Ersatzsystem und Namensänderung nicht über den vorgesehenen Weg möglich | |
| GitHub- und Deploy-Zugang einschliesslich Freigaben | Deploy-Environment, geschützte Einstellungen und freigegebenen Deploy verwalten | Bereitstellung über die vorgesehene Pipeline nicht möglich | |
| Infrastruktur- und Einrichtungszugang | Grundsystem und Plattform gemäss Infra-Repository einrichten | Plattform nicht nach dem vorgesehenen Verfahren einrichtbar | |
| App- und Keycloak-Datenbankzugänge | Datenbanken und ihre Rollen bei Betrieb und Wiederherstellung verwenden | Datenbankzugriff beziehungsweise Wiederherstellung nicht möglich | |
| Keycloak-Admin-Zugang | Anmeldung und Benutzerverwaltung administrieren | Verwaltung der Anmeldung über diesen Zugang nicht möglich | |
| TOTP-Backup-Codes | Zweiten Anmeldefaktor bei Verlust ersetzen | Anmeldung mit betroffenem Konto gegebenenfalls nicht möglich | |
| Inhaber-Zugang zum Objektspeicher | Speicherzugänge ausstellen und vorgesehene Korrekturen verwalten | Speicherzugänge und Korrekturen nicht über diesen Inhaber-Zugang verwaltbar | |
| App-Zugang zum Objektspeicher | Dokumente, Fassungen und Manifeste im Bucket lesen und ablegen | Archivablage und Zugriff über die App nicht möglich | |
| Privater Sicherungsschlüssel | Verschlüsselte Exporte für die Wiederherstellung entschlüsseln | Diese Sicherungen sind nicht für den Notfall lesbar | |
| restic-Repository-Passwort | Zweitkopie öffnen und Sicherungsstände lesen | Zugriff auf den Inhalt der Zweitkopie nicht möglich | |
| Täglicher Zugang zur Zweitkopie | Sicherungsworkflow schreibt die verschlüsselten Stände | Geplante tägliche Zweitkopie nicht möglich | |
| Zweiter Schlüssel zum Ausdünnen | Manuelles Ausdünnen der Zweitkopie nach Aufbewahrungsregeln | Ausdünnen über den vorgesehenen getrennten Zugang nicht möglich | |
| Verwaltungszugang beim Anbieter der Zweitkopie | Konto und Berechtigung der Zweitkopie verwalten | Kontoverwaltung und Wiederherstellung des Anbieterzugangs nicht möglich | |
| Privater Manifest-Signaturschlüssel | Neue Manifeste signieren; auch verschlüsselt gesichert | Bisherige Signaturidentität kann nicht für neue Manifeste verwendet werden | |
| Öffentlicher Manifest-Schlüssel | Signaturen bestehender Manifeste prüfen | Prüfung mit dem vorgesehenen öffentlichen Schlüssel nicht möglich | |
| Datenschlüssel mit Version und frühere Schlüssel mit Versionen | Geschützte Daten der Anwendung und ältere Sicherungen entschlüsseln | Ohne den zur Sicherung passenden Schlüssel sind die betroffenen Daten nicht lesbar | |
| Verwaltungszugang der Benutzerverwaltung | App verwaltet Benutzer über den Anmeldedienst | Benutzerverwaltung über die App nicht möglich | |
| Mail-Zugänge und Versandzugang | Mail-Eingänge sowie Einladungen und Benachrichtigungen | Betroffener Eingang beziehungsweise Versand nicht möglich | |
| Keycloak-Mailpasswort | Identitätsdienst versendet eigene Benachrichtigungen | Versand über den Identitätsdienst nicht möglich | |
| API-Token-Pepper | Prüfung ausgegebener API-Tokens | Bestehende Tokens können nicht verlässlich geprüft werden | |
| Google-Anmeldung: Client-ID und Client-Secret | Externe Anmeldung über den Identitätsdienst | Anmeldung über diesen Anbieter nicht möglich | |
| Salz für Namenssperren | Bestehende Namenssperren der Benutzerverwaltung prüfen | Zuordnung bestehender Namenssperren nicht zuverlässig fortführbar | |
| Zugang zum KI-Dienst | Vorschläge und weitere vorgesehene KI-Funktionen | Betroffene KI-Verarbeitung nicht möglich | |
| SFTP-Host-Identität | Scanner prüft die Identität des Scan-Eingangs | Bisherige Identität nicht nachweisbar; kontrollierter Ersatz am Scanner erforderlich | |
| Scanner-Zugang | Scanner überträgt Stapel an den SFTP-Eingang | Übertragung mit diesem Zugang nicht möglich; Ersatzverfahren erforderlich | |
| Zugänge für Sicherungs- und Restore-Probe | Sicherungstransport, Probe und deren Überwachung gemäss Infrastruktur | Betroffener automatisierter Lauf nicht möglich | |
| Zugang zur Überwachung und Alarmzustellung | Zustand und Alarme kontrollieren | Kontrolle beziehungsweise Alarmzustellung über den betroffenen Weg nicht möglich | |

Weitere im Deploy-Workflow und in der Infrastruktur benötigte Zugänge anhand der freigegebenen Konfiguration
inventarisieren; für jeden Zweck, Verwendung, Ausfallfolge und geschützten Bezugsweg ergänzen. Der Hash-Spiegel
enthält Prüfsummen und Lauf-Manifeste, keinen eigenen geheimen Schlüssel; sein Wiederaufbau und seine
Vertrauensstellung sind gesondert zu prüfen. Der private **Probe-Schlüssel gehört nicht in den Satz**; er ist
ersetzbar. Ein Wechsel erfordert einen neuen Vollexport.

Quellen: [Wiederherstellung](../wiederherstellung.md), [Schlüsselrotation](../geheimnisse-rotieren.md),
[ADR-008](../adr/ADR-008-sicherung-zweitkopie.md), `deploy/backup/README.md` und der Deploy-Workflow
`.github/workflows/infomaniak-deploy.yml`. Die tatsächliche Vollständigkeit und Offline-Verwahrung sind zu prüfen.

Ein dokumentierter grüner Workflow-Lauf ersetzt weder den Systemnachweis der Zweitkopie noch die vollständige
Restore-Probe. Vor dem ersten echten Beleg ist ein dokumentiertes Go erforderlich.

## Jährliche Übung und Nachweis

Die manuelle Übung ergänzt die vorgesehene monatliche Restore-Probe aus Req 16.3. Verantwortliche, Termin, Testumgebung und
Berichtsablage: `<…>`. Ausschliesslich synthetische Daten und für den Test vorgesehene Schlüssel verwenden.

- [ ] Notfallunterlagen vollständig, versiegelt und erreichbar; tatsächliche Geheimnisse nicht in den Bericht kopieren.
- [ ] Szenario und Zuständigkeiten bestimmen; Kontakt- und Entscheidwege mit Platzhaltern prüfen.
- [ ] Geeigneten Snapshot wählen, Prüfsummen kontrollieren und Herkunft sowie Sicherungsregister gemäss
  Wiederherstellungsanleitung nachweisen; die Manifestprüfung ersetzt diesen Abgleich nicht.
- [ ] In einem getrennten, leeren Ziel Datenbanken, Realm und Bucket wiederherstellen; Sperren nach Inventar prüfen.
- [ ] Anmeldung, Dokumentliste und Prüfsummen vergleichen; abschliessend einen grünen Prüflauf nachweisen.
- [ ] Ergebnis mit Datum, Szenario, Lauf-/Dokument-IDs, Zählern, Abweichungen und Freigabe unter `<…>` ablegen.
- [ ] Schlüssel nach der Übung wieder sicher verwahren; temporäre Testzugänge nach dem freigegebenen Verfahren entfernen.

Bis der erste vollständige Systemlauf mit Zweitkopie und Restore-Probe durchgeführt und dokumentiert ist, gelten
lokale Tests und Workflow-Status nicht als vollständiger Betriebsnachweis. Jede freigegebene Fassung dieses
Dokuments erhält «gültig ab» und wird als PDF/A im Archiv abgelegt (Req 16.6).

## Noch auszuführen

- Private Felder ausfüllen, Satz versiegeln und Erreichbarkeit ohne Mitwirkung des Inhabers prüfen.
- Wiederherstellungsablauf gegenlesen, mit synthetischen Daten üben und über die im Formular bezeichnete
  Freigaberolle bestätigen.

Vervollständigung, Versiegelung, Erreichbarkeitsprüfung und Betriebsnachweise bleiben auszuführen; diese Vorlage
behauptet nicht, dass sie bereits vorliegen.

## Quellen

- [Spec 01 – Requirements](../../.kiro/specs/01-archiv-kern/requirements.md): Req 6, 10, 15 und 16.
- [Spec 01 – Tasks](../../.kiro/specs/01-archiv-kern/tasks.md): Aufgaben 31.4, 31.7–31.9 und 31.15.
- [Wiederherstellungsanleitung](../wiederherstellung.md), `deploy/backup/README.md`, `deploy/backup/taeglich.sh`,
  `deploy/backup/restore-uebung-lokal.sh` und [Alarme](../alarme.md).
