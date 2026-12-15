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

## Versiegelter Satz und Verwahrung

Der Satz wird ausserhalb des Systems am Ort `<…>` versiegelt verwahrt. Die tatsächlichen Schlüssel, Codes und
Kontozugänge stehen weder hier noch im Repository. Verwahrung bzw. Bezug: `<…>`.

- Keycloak-Admin-Zugang und TOTP-Backup-Codes: `<Verweis/Ablageort>`.
- Privater Sicherungsschlüssel für die Exportentschlüsselung und restic-Schlüssel: `<Verweis/Ablageort>`.
- S3-Zugang des Inhabers (Req 6.10): `<Verweis/Ablageort>`.
- Zweiter SSH-Schlüssel für das Ausdünnen der Zweitkopie (Req 16.2): `<Verweis/Ablageort>`.
- Öffentlicher Manifest-Schlüssel: `<Verweis/Ablageort>`.
- Privater Manifest-Signaturschlüssel und Datenschlüssel: `<Verweis/Ablageort im Passwort-Manager>`.
- SFTP-Host-Schlüssel, einschliesslich vertrauenswürdiger öffentlicher Identität: `<Verweis/Ablageort>`.
- Scanner-Schlüssel für den SFTP-Zugang, sofern sicherbar, sonst Ersatzverfahren: `<Verweis/Ablageort oder Ersatzverfahren>`.
- Hash-Spiegel: `<Verweis/Ablageort und zuständige Rolle für Prüfung und Wiederaufbau>`. Der Spiegel enthält
  Prüfsummen und Lauf-Manifeste, keinen eigenen geheimen Schlüssel; seine getrennte Vertrauensstellung bleibt
  bei der Wiederherstellung zu prüfen.
- Geheimnisse der Benutzerverwaltung: Verwaltungszugang, Mail-Zugang und Salz für Namenssperren
  (nicht ungeplant wechseln): `<Verweis/Ablageort>`. Die Offline-Verwahrung ist noch nicht bestätigt (Spec 06,
  Aufgabe 21.6); zur Wiederherstellung siehe [Geheimnisse rotieren](../geheimnisse-rotieren.md).
- Probe-Schlüssel: **nicht aufnehmen**; er ist ersetzbar und sein privater Teil gehört nicht in diesen Satz (Req 16.12, 16.23).

**Stand 11.12.2026:** Die Repo-Aufgabenliste hält die Netzprüfung und den zweiten Messlauf fest; der Wechsel auf
Stufe B, die Sicherung mit Zweitkopie und der Go-Nachweis sind weiterhin offen. Ein dokumentierter grüner
Workflow-Lauf ersetzt weder den Systemnachweis der Zweitkopie noch die vollständige Restore-Probe. Nach dem
geplanten Wechsel am 17.12. ist vor dem ersten echten Beleg ein dokumentiertes Go erforderlich. Der Zeitplan dieses
Auftrags (Go/Stichtag 18.12.) weicht von den bisherigen Terminen in Spec 01 und Spec 09 ab und ist abzugleichen.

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

- Notfallkontakt, zuständige Rollen und Verwahrungsort bestimmen; Satz vervollständigen, versiegeln und Erreichbarkeit prüfen.
- Sicherung mit Zweitkopie, `backup`/`check`/`restore`, Negativtest des Ausdünnens, vollständige Restore-Probe und Alarme im freigegebenen Betrieb belegen.
- Stufe-B-Wechsel am 17.12., Go/No-go und Stichtag am 18.12. mit den Nachweisen dokumentieren; die abweichenden Termine in Spec 01/09 klären.
- Hash-Spiegel, Werkzeug-Dienst, Wiederanlauf und produktiven Scan-Übertragungsweg im Betriebsablauf nachweisen.
- Notfallunterlagen anhand des freigegebenen Ablaufs üben; bis dahin keine Freigabe als vollständig.

## Quellen

- [Spec 01 – Requirements](../../.kiro/specs/01-archiv-kern/requirements.md): Req 6, 10, 15 und 16.
- [Spec 01 – Tasks](../../.kiro/specs/01-archiv-kern/tasks.md): Aufgaben 31.4, 31.7–31.9 und 31.15.
- [Wiederherstellungsanleitung](../wiederherstellung.md), `deploy/backup/README.md`, `deploy/backup/taeglich.sh`,
  `deploy/backup/restore-uebung-lokal.sh` und [Alarme](../alarme.md).
