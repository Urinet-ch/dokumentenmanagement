# Notfallunterlagen

> **Entwurf, Stand 11.12.2026; nicht freigegeben.** Platzhalter, Verwahrung und Übung stehen aus. Notfallkontakt:
> `<Name/Rolle, Kontaktweg; Fabian festlegen>`. Ort des versiegelten Satzes ausserhalb des Systems:
> `<Fabian festlegen>`, wie in der [Verfahrensbeschreibung](../verfahrensbeschreibung.md). Diese Prüfliste belegt
> keine vorhandenen Zugänge oder Betriebsbereitschaft. Stufe B ist nach dem Wechsel auf derselben VPS vorgesehen;
> der Auftrag nennt den 17.12.2026 für den Wechsel und den 18.12.2026 als Ziel für Go und Stichtag. Beides ist
> noch kein Betriebsnachweis. Sicherung mit Zweitkopie, Restore-Probe und Hash-Spiegel sind separat zu belegen.

## Zweck und erste Schritte

Diese Anleitung unterstützt die zuständige Person bei Ausfall, Datenverlust oder Verdacht auf kompromittierte
Zugänge. Der Treuhänder meldet den Vorfall an `<Kontakt/Kontaktweg>`; Wiederherstellung und Schlüsselverwaltung
übernimmt `<beauftragte Rolle; Fabian festlegen>`. Vor jedem Restore werden Sicherungsdateien und ihre Prüfsummen
anhand eines gültigen Manifests geprüft. Wiederherstellungen erfolgen zuerst in einer getrennten Testumgebung,
Sperren werden anhand des Inventars gesetzt und geprüft; die Freigabe folgt nach erfolgreichem Prüflauf.
Übungen verwenden ausschliesslich synthetische Daten. (Spec 01, Req 16.2–16.3, 16.7;
[Wiederherstellungsanleitung](../wiederherstellung.md))

Bei jedem Vorfall: Datum/Zeit und betroffene Systemkomponente festhalten, Vorgang an `<Entscheidende Rolle>` melden
und keine Schlüssel, Dokumentinhalte oder Personendaten in Notizen oder Meldungen aufnehmen. Keine Sicherung
ausdünnen und keine Daten überschreiben, bis `<Entscheidende Rolle>` das weitere Vorgehen freigibt. Protokoll und
Übungsnachweis enthalten nur IDs und Zähler (Req 16.7).

## Szenarien

| Szenario und Erkennung | Sofortmassnahme | Wiederherstellung und Nachweis |
| --- | --- | --- |
| **Archiv/VPS nicht erreichbar:** Health-Prüfung schlägt fehl oder zuständige Person meldet Ausfall. | Vorfall an `<Kontakt/Kontaktweg>` melden; keine zweite VPS oder Instanz eigenmächtig starten. | Verifizierte Sicherung auswählen und nach [Wiederherstellungsanleitung](../wiederherstellung.md) Datenbanken, Realm und Bucket in einer getrennten Umgebung wiederherstellen. Anmeldung, Dokumentliste, Prüfsummen und Prüflauf prüfen; Protokoll unter `<…>` ablegen. (Req 16.1–16.3) |
| **Datenbank verloren oder beschädigt:** Datenbank nicht verfügbar, Sicherungsalarm oder Restore-Prüfung findet Abweichungen. | Schreibvorgänge nach `<freigegebenem Verfahren>` anhalten; keine beschädigte Datenbank überschreiben. | Nur einen Snapshot verwenden, dessen SHA-256 im gültigen Manifest belegt ist. Archiv- und Keycloak-Datenbank mit `pg_restore`, Realm mit `kc.sh import` wiederherstellen; Objektbestand, Anmeldung und Prüflauf kontrollieren. (Req 15.5, 16.2–16.3; `docs/wiederherstellung.md`) |
| **Bucket beschädigt oder unvollständig:** monatlicher Prüflauf oder Manifestprüfung meldet fehlende/abweichende Dateien. | Weitere Änderungen und Löschungen am betroffenen Bestand unterlassen; Abweichung und betroffene IDs melden. | Inventar und vollständige Exportkette mit der wiederhergestellten Datenbank abgleichen; Vollexport und sämtliche Zuwächse nach der [Wiederherstellungsanleitung](../wiederherstellung.md) in ein neues, leeres Ziel einspielen. Sperren aus dem Inventar neu setzen, ohne sie zu verkürzen; danach Prüflauf ausführen. (Req 6.5, 15.5, 16.3, 16.27) |
| **Schlüssel verloren oder kompromittiert:** Schlüssel fehlt, wurde offengelegt oder ein Zugriff ist nicht erklärbar. | Schlüssel als nicht vertrauenswürdig melden; nicht in Meldungen kopieren oder weiterverwenden. `<Entscheidende Rolle>` veranlasst Sperrung/Ersatz gemäss `<freigegebenem Schlüsselverfahren>`. | Betroffene Sicherungen und verbleibende Entschlüsselungswege durch `<beauftragte Rolle>` prüfen lassen. Privaten Sicherungsschlüssel aus dem versiegelten Satz (`<Verweis/Ablageort>`) beziehen; fehlt er, Wiederherstellbarkeit und weiteres Vorgehen durch `<Entscheidende Rolle>` klären lassen. Ein Wechsel des Probe-Schlüssels erfordert einen neuen Vollexport; der Probe-Schlüssel gehört nicht in die Notfallunterlagen (Req 16.8, 16.12, 16.23). |
| **Zweitkopie nicht lesbar:** Sicherungs-Workflow oder Integritätsprüfung schlägt fehl, oder benötigte Sicherungsdaten sind nicht abrufbar. | Lauf nicht ausdünnen; Fehler an `<Kontakt/Kontaktweg>` melden und den letzten nachweislich gültigen Stand erhalten. | Ursache und Lesbarkeit durch `<beauftragte Rolle>` prüfen lassen. Das lokale Sicherungsskript erstellt verschlüsselte Läufe; Transport und Zweitkopie erfolgen über den freigegebenen Sicherungsablauf. Ein grüner Workflow-Status allein belegt nicht den erfolgreichen Restore aus der Zweitkopie. Nach erfolgreicher Bereitstellung Restore in der getrennten Umgebung und Prüflauf nachweisen. (Req 16.2–16.3; `deploy/backup/README.md`) |
| **Hash-Spiegel fehlt oder weicht ab:** Lauf-Manifest oder Prüfsumme ist nicht verfügbar oder stimmt nicht überein. | Probe bzw. Wiederherstellung nicht mit ungeprüftem Material fortsetzen; `<Kontakt/Kontaktweg>` informieren und Nachweise erhalten. | `<beauftragte Rolle>` prüft Herkunft, Lauf-Manifest, Spiegel und Sicherung nach `<freigegebenem Verfahren>`; bei fehlendem Nachweis keine Freigabe. Getrennte Rechte, Fehlerfälle und Betriebsnachweis bleiben gemäss Aufgabe 31.15 zu prüfen. |
| **Scan-Eingang gestört oder Schlüssel kompromittiert:** Übertragung an den SFTP-Eingang scheitert oder Zugang ist nicht vertrauenswürdig. | `<Kontakt/Kontaktweg>` informieren; Zugang bei Verdacht durch `<beauftragte Rolle>` sperren lassen. Papieroriginale behalten und Eingänge nach `<freigegebenem Ersatzverfahren>` erfassen. | Scanner-Zugang und Übertragungsweg nach dem freigegebenen Verfahren prüfen oder ersetzen; danach Übertragung und Stapelbilanz kontrollieren. Einrichtung und produktive Aktivierung sind separat nachzuweisen. |
| **Konto gesperrt:** `<betroffenes Konto/Anbieter>` ist nicht mehr erreichbar oder eine Anmeldung wird abgewiesen. | Keine Zugangsdaten umgehen oder an andere Personen weitergeben; `<Inhaber/Entscheidende Rolle>` über `<Kontaktweg>` informieren. | Kontozugriff über den freigegebenen Anbieterweg klären. Erst nach Freigabe und Prüfung der verfügbaren, manifestbestätigten Sicherung wiederherstellen; Anbieterwechsel nur nach `<Entscheid>` und dokumentierter Prüfung (Req 16.2–16.3). |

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
| Notfallkontakt / Kontaktweg | |
| Ort des versiegelten Satzes | |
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
| Datenschlüssel | Geschützte Daten der Anwendung entschlüsseln | Mit diesem Schlüssel geschützte Daten sind nicht lesbar | |
| Verwaltungszugang der Benutzerverwaltung | App verwaltet Benutzer über den Anmeldedienst | Benutzerverwaltung über die App nicht möglich | |
| Mail-Zugänge und Versandzugang | Mail-Eingänge sowie Einladungen und Benachrichtigungen | Betroffener Eingang beziehungsweise Versand nicht möglich | |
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
- [ ] Geeigneten Snapshot wählen und SHA-256 mit `archiv manifest pruefen <datum> [<bis-datum>]` verifizieren.
- [ ] In einem getrennten, leeren Ziel Datenbanken, Realm und Bucket wiederherstellen; Sperren nach Inventar prüfen.
- [ ] Anmeldung, Dokumentliste und Prüfsummen vergleichen; abschliessend einen grünen Prüflauf nachweisen.
- [ ] Ergebnis mit Datum, Szenario, Lauf-/Dokument-IDs, Zählern, Abweichungen und Freigabe unter `<…>` ablegen.
- [ ] Schlüssel nach der Übung wieder sicher verwahren; temporäre Testzugänge nach dem freigegebenen Verfahren entfernen.

Bis der erste vollständige Systemlauf mit Zweitkopie und Restore-Probe durchgeführt und dokumentiert ist, gelten
lokale Tests und Workflow-Status nicht als vollständiger Betriebsnachweis. Jede freigegebene Fassung dieses
Dokuments erhält «gültig ab» und wird als PDF/A im Archiv abgelegt (Req 16.6).

## Offen für Fabian

- Notfallkontakt, zuständige Rollen und Verwahrungsort bestimmen.
- Den ausgefüllten und geübten Satz prüfen und freigeben.

Vervollständigung, Versiegelung, Erreichbarkeitsprüfung und Betriebsnachweise bleiben auszuführen; diese Vorlage
behauptet nicht, dass sie bereits vorliegen.

## Quellen

- [Spec 01 – Requirements](../../.kiro/specs/01-archiv-kern/requirements.md): Req 6, 10, 15 und 16.
- [Spec 01 – Tasks](../../.kiro/specs/01-archiv-kern/tasks.md): Aufgaben 31.4, 31.7–31.9 und 31.15.
- [Wiederherstellungsanleitung](../wiederherstellung.md), `deploy/backup/README.md`, `deploy/backup/taeglich.sh`,
  `deploy/backup/restore-uebung-lokal.sh` und [Alarme](../alarme.md).
