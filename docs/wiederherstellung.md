# Wiederherstellung

Stufe B ist der Produktivbetrieb auf derselben VPS wie Stufe A; die Restore-Probe läuft getrennt auf dieser VPS.
Ein früher geplanter Wechsel und Go sind kein Nachweis des erfolgten Betriebs. Diese Anleitung ergänzt die
Datenwiederherstellung um den Wiederaufbau einer VPS; ein vollständiger durchgespielter Wiederaufbau ist damit
nicht belegt.

## Voraussetzungen

Wiederherstellungen erfolgen zuerst in einer getrennten Testumgebung. Die benötigten Schlüssel werden aus den
Notfallunterlagen bezogen und geschützt bereitgestellt; Geheimnisse gehören weder in Befehle noch in Protokolle.
Das Sicherungsmaterial wird nur über den freigegebenen Sicherungsweg bereitgestellt.

In Stufe A sind ausschliesslich synthetische oder anonymisierte Testdaten zulässig. Die Sicherung dient dort nur als
Funktionstest; die Aufbewahrung nach Req 16.2 gilt erst ab Stufe B (Req 16.19).

## Wiederaufbau auf einer neuen VPS

**Anlass und Verantwortung:** Fabian entscheidet über den Neuaufbau, koordiniert Betreiber und Inhaber-Zugänge
und gibt den Betrieb nach den Prüfungen frei. Die Zielzeit beträgt **einen Arbeitstag** ab Entscheid bis Health UP
mit den Daten der letzten Sicherung (Spec 01, Req 16.31); sie ist ein Ziel, kein gemessener Nachweis. Die neue VPS
ist ein Ersatz im Notfall, keine Änderung des regulären Plattformentscheids
([ADR-020](adr/ADR-020-produktiv-auf-bestehender-vps.md)).

Die folgenden Schritte sind in Reihenfolge auszuführen. «Infra» bezeichnet das private Repository
`infomaniak-vps`; seine Einzelheiten und Betriebswerte bleiben dort. Fehlen Zugänge, ein belegter Arbeitsschritt
oder ein Prüfnachweis, nicht improvisieren: Vorgang offen halten und Fabian informieren. Bis zur Freigabe keine
Nutzerzugriffe oder neuen Eingänge zulassen.

1. **Ausfall und Grundlage – Fabian/Betreiber.** Ausfall und Entscheid festhalten; Notfallunterlagen und letzte
   geeignete Sicherung verfügbar machen. Neue VPS beim vorgesehenen Anbieter bereitstellen und die Infrastruktur
   nach Infra-README «Einrichten», `bootstrap.sh` und `einrichten.sh` aufbauen: Grundsystem, Containerplattform,
   Firewall, Deploy-Zugang, Proxy, Archivnetz und Plattformregeln. Ressourcen und Schutzmassnahmen der gewählten
   Plattform vor dem Einsatz abgleichen. Quellen: Infra-README «Einrichten» und «Netze»;
   [Notfallunterlagen](notfall/notfallunterlagen.md), [ADR-020](adr/ADR-020-produktiv-auf-bestehender-vps.md).
2. **Namensdienst und Zertifikate – Betreiber.** DNS auf das Ersatzsystem umstellen und Auflösung prüfen;
   Proxy und automatische Zertifikatsausstellung einrichten und gültige Zertifikate für App und Anmeldung prüfen.
   Änderungen koordiniert vor Freigabe vornehmen. Quelle: Infra-README «Einrichten» und Proxy-Einrichtung.
3. **Zugänge und Einstellungen – Fabian/Betreiber.** Deploy-Ziel und dessen vertrauenswürdige Identität im
   vorgesehenen GitHub-Environment einstellen; benötigte Secrets aus geschützter Quelle dort bereitstellen,
   Einstellungen anhand des Deploy-Workflows und des Vorflugs prüfen. Geheimnisse bleiben aus Repository und
   Protokoll heraus und werden der Anwendung als Secret-Dateien zugeführt. Manifest- und Datenschlüssel sowie
   alle für den bisherigen Bestand erforderlichen Zugänge unverändert bereitstellen; nicht ersatzweise neue
   Schlüssel für bestehende Daten verwenden. Quellen: [Deploy-Environment](betrieb/deploy-environment.md),
   [Vorflug](betrieb/vorflug.md), [Notfallunterlagen](notfall/notfallunterlagen.md) und
   [Schlüsselwechsel](geheimnisse-rotieren.md).
4. **Zielumgebung und Deploy – Betreiber.** Den passenden freigegebenen Anwendungsstand ausschliesslich über
   den Deploy-Workflow bereitstellen; Datenbankinitialisierung, Dienste und Werkzeug-Dienst prüfen. Für den
   Datenimport Anwendungsschreibzugriffe und Eingänge gesperrt halten; Keycloak für den Realm-Import anhalten.
   Schema und Versionen müssen zum gewählten Sicherungsstand passen. Quellen: Deploy-Workflow
   `.github/workflows/infomaniak-deploy.yml`, `deploy/infomaniak/compose.yml` und
   [Deploy-Rückweg](betrieb/deploy-rollback.md). **Offen:** Ein vollständig belegter Ablauf, der einen
   frischen Deploy bis zum abgeschotteten Restore-Zustand führt, ist hier nicht nachgewiesen.
5. **Sicherung und Datenbanken – Betreiber.** Vollständigen, zusammengehörigen Sicherungsstand aus der
   Zweitkopie bereitstellen, Herkunft und Prüfsummen nach «Reihenfolge» unten prüfen und geschützt entschlüsseln.
   Archiv- und Keycloak-Datenbank sowie Realm nach dieser Reihenfolge in vorbereitete Ziele einspielen;
   Rollen, Rechte und Anmeldestand prüfen. Ein bestehender intakter Bestand wird nicht überschrieben.
   Quellen: [Sicherung](../deploy/backup/README.md), Infra-README «Tägliche Archiv-Sicherung und Abholung»
   und «Reihenfolge» unten. **Offen:** Der vollständige Abruf aus der Zweitkopie und die unabhängige
   Manifestprüfung bei noch nicht verfügbarer Datenbank sind für den Notfall nicht durchgängig belegt.
   Ohne ausreichenden Nachweis keine Freigabe.
6. **Bucket – Betreiber/Inhaber.** Den bestehenden Bucket und den vorgesehenen App-Zugang prüfen. Nur falls der
   Bestand nicht verfügbar ist, einen neuen leeren Bucket vorbereiten und die vollständige Exportkette nach
   «Reihenfolge» unten wiederherstellen. Versionierung, Object Lock, Bestand und Sperren prüfen; produktive
   Sperren nie verkürzen. Einen intakten Bucket nicht überschreiben. Quellen:
   [ADR-008](adr/ADR-008-sicherung-zweitkopie.md), [Sicherung](../deploy/backup/README.md) und «Reihenfolge» unten.
7. **Eingänge und Dienste – Betreiber.** Anmeldung und Rechte, Postfach- und Scanner-Zuordnung sowie den
   SFTP-Eingang anhand der freigegebenen Einstellungen wiederherstellen und mit synthetischen Daten prüfen.
   SFTP-Freigaben und vertrauenswürdige Identität nach Infra-README «SFTP von aussen» prüfen; Scanner-Identität
   bei Ersatz kontrolliert aktualisieren. Quellen: [Scan-Eingang](verfahren/scan-eingang.md),
   [Sammelpostfach](betrieb/sammelpostfach.md), Infra-README «SFTP von aussen».
8. **Zweitkopie und Überwachung – Betreiber.** Sicherung und geschützte Abholung nach Infrastruktur-Vorgaben
   wieder einrichten, vollständigen Sicherungslauf und Lesbarkeit der Zweitkopie nachweisen; anschliessend
   Restore-Probe, Hash-Spiegel, Alarmierung und Überwachung einschliesslich Werkzeug-Dienst prüfen. Den
   täglichen Zugang und den zweiten Schlüssel zum manuellen Ausdünnen getrennt halten; Bucket-Zuwächse nicht
   ausdünnen. Quellen: Infra-README «Tägliche Archiv-Sicherung und Abholung», «Restore-Probe» und «Monitoring»;
   [Alarme](alarme.md), [ADR-008](adr/ADR-008-sicherung-zweitkopie.md).
   **Offen:** Wiederkehrender vollständiger Betriebsnachweis von Zweitkopie und Restore-Probe.
9. **Abschluss – Fabian/Betreiber.** Health und Zertifikate, Anmeldung je Rolle und Mandant, Eingänge,
   Dokumentbestand und Stichproben, Prüfsummen, Sperren, Manifestkette und Zeitstempel prüfen. Prüflauf und
   Sicherungs- sowie Alarmnachweise dokumentieren; spätere Löschfolgen vor Nutzerzugriff abgleichen. Erst nach
   geklärten Abweichungen und dokumentierter Freigabe Eingänge und Nutzerzugriff öffnen. Quellen:
   [Mandant prüfen](betrieb/mandant-pruefen.md), [Alarme](alarme.md), «Reihenfolge» unten und
   [Löschfolgen nach Restore](betrieb/loeschfolgen-nach-restore.md).

## Reihenfolge

1. **Schlüssel bereitstellen.** Den privaten Entschlüsselungsschlüssel und den Manifest-Schlüssel aus den
   Notfallunterlagen beziehen. Den öffentlichen Manifest-Schlüssel aus dem Repository zur Prüfung verwenden.
2. **Snapshots auswählen und prüfen.** Nur Snapshots verwenden, deren SHA-256 in einem gültigen Manifest im Feld
   `sicherung` belegt ist. `archiv manifest pruefen <datum> [<bis-datum>]` prüft die Manifeste; mit aktiver Datenbank
   vergleicht das Kommando sie zusätzlich mit den festgehaltenen Exporten. Es läuft als kurzlebiges Kommando im Dienst
   `api` und benötigt keine Eigentümerverbindung. Die zugehörigen Einträge lassen sich so nachsehen:

   ```sql
   SELECT art, mandant, sha256, erstellt
   FROM public.sicherung_export
   WHERE mandant IS NULL OR mandant = '<mandant-code>'
   ORDER BY erstellt, id;
   ```

   Die SHA-256 muss exakt einem Hash im Feld `sicherung` eines geprüften Manifests und dem passenden `sha256`-Eintrag
   in `public.sicherung_export` entsprechen. Ein «neuester» Snapshot ohne Manifestnachweis wird nicht eingespielt.
3. **Läufe aus der Zweitkopie abrufen.** Dieses Repository enthält keinen Befehl und keinen ausführbaren Ablauf,
   um einen ausgewählten Sicherungslauf aus der Zweitkopie abzurufen. `deploy/backup/README.md` hält fest, dass
   Abruf und Transport der Läufe zum Infra-Repository gehören. Den vollständigen Lauf und alle weiteren vollständigen
   Läufe, die im `LAUF-MANIFEST` aufgeführte Chiffrate enthalten, mit dem dort freigegebenen Verfahren in ein
   geschütztes Verzeichnis bereitstellen. Das betrifft auch Chiffrate aus früheren Läufen. Ist dieses Verfahren nicht
   verfügbar oder kann ein Chiffrat nicht eindeutig zugeordnet werden, hier abbrechen; keinen Abrufbefehl ableiten.
4. **Prüfsummen prüfen und Artefakte entschlüsseln.** Das Laufverzeichnis des ausgewählten Laufs muss `FERTIG`,
   `LAUF-MANIFEST` und `SHA256SUMS` enthalten. Das `LAUF-MANIFEST` nennt keine Dateinamen und steht selbst nicht in
   `SHA256SUMS`; deshalb wird jede dort aufgeführte SHA-256 über die `SHA256SUMS`-Datei des Laufs, der das
   Chiffrat enthält, eindeutig der passenden Datei zugeordnet. Jede dieser SHA-256 muss ausserdem im Feld
   `sicherung` eines geprüften Manifests und im passenden Eintrag in `public.sicherung_export` stehen. Dazu
   gegebenenfalls auch die Manifeste und Registereinträge früherer Läufe prüfen. Fehlt ein Nachweis oder stimmt
   ein Hash nicht überein, wird abgebrochen. Für jedes verwendete Laufverzeichnis werden zuerst
   `FERTIG` und dann dessen Prüfsummen geprüft. Das Arbeitsverzeichnis des folgenden Prüfsummenbefehls ist jeweils das
   Laufverzeichnis, das die dazugehörige `SHA256SUMS` enthält:

   ```sh
   sha256sum --strict --check SHA256SUMS
   ```

   Auf Systemen ohne `sha256sum` verwendet die lokale Restore-Übung `shasum -a 256 --strict -c SHA256SUMS`.
   Erst wenn alle Manifest-Hashes eindeutig zugeordnet und nachgewiesen sowie die Prüfsummen aller verwendeten
   Läufe gültig sind, werden die benötigten Artefakte mit dem geschützten privaten Schlüssel entschlüsselt.
   Für jeden Lauf einen eigenen geschützten Ausgabeordner verwenden: Bucket-Ströme desselben Mandanten heissen
   in jedem Lauf gleich. Für relative Eingabepfade ist das Arbeitsverzeichnis jeweils das Laufverzeichnis der
   Chiffratdatei. Die Werte sind Platzhalter:

   ```sh
   age --decrypt --identity <private-schluessel-datei> \
     --output <geschuetzter-ordner-des-laufs>/<entschluesseltes-artefakt> <verschluesseltes-artefakt>
   ```

   Das Kommando ist aus `deploy/backup/restore-uebung-lokal.sh` belegt; es ist kein Abruf aus der Zweitkopie.
   Schlüsselinhalt und entschlüsselte Dateien bleiben geschützt.
5. **Datenbanken und Realm wiederherstellen. Rollen prüfen:** Die Initialisierung legt `archiv_owner`,
   `archiv_app` und `keycloak` an. Die leere Archivdatenbank und ihr Schema `public` gehören `archiv_owner`;
   die leere Keycloak-Datenbank gehört `keycloak`. Vor dem Einspielen Rollen, Eigentümerschaft und
   Berechtigungen der Zielumgebung prüfen. `vector` und `pg_trgm` werden in der Archivdatenbank bei der
   Initialisierung privilegiert angelegt; Dumps nicht als Superuser einspielen.

   Wie in der Probe zuerst die Inhaltslisten erzeugen und Erweiterungen samt ihren Kommentaren daraus entfernen.
   Die folgenden Befehle setzen bereitgestellte, entschlüsselte Dumps und eine geschützte Passwortdatei voraus:

   ```sh
   pg_restore --list archiv.dump > datenbank.list
   sed -E '/ (EXTENSION -|COMMENT - EXTENSION )/d' datenbank.list > archiv-gefiltert.list
   pg_restore --exit-on-error --single-transaction --no-owner --no-acl \
     --username=archiv_owner --role=archiv_owner --dbname=archiv \
     --use-list=archiv-gefiltert.list < archiv.dump

   pg_restore --list keycloak.dump > keycloak.list
   sed -E '/ (EXTENSION -|COMMENT - EXTENSION )/d' keycloak.list > keycloak-gefiltert.list
   pg_restore --exit-on-error --single-transaction --no-owner --no-acl \
     --username=keycloak --role=keycloak --dbname=keycloak \
     --use-list=keycloak-gefiltert.list < keycloak.dump
   ```

   Die Rollen besitzen die von ihnen wiederhergestellten Objekte; `archiv_app` ist nicht Eigentümerin.
   `--no-acl` übernimmt keine Berechtigungen aus dem Dump. Die Anwendung vergibt die vorgesehenen App-Rechte
   beim Start mit Eigentümerverbindung erneut; anschliessend Rollen und Rechte prüfen. Wie die Probe die
   Eigentümerschaft und den freien Liquibase-Lock prüft, steht in `deploy/probe/compose.yml` bei `restore-db`.

   Den Realm aus dem entschlüsselten Realm-Archiv bei gestopptem Keycloak entnehmen und in der für Keycloak
   vorbereiteten Umgebung einspielen. Der Import überschreibt den vorhandenen Realm:

   ```sh
   tar -xOf keycloak-realm.tar realm/urinet-archiv-realm.json > realm-export.json
   kc.sh import --optimized --file realm-export.json --override true
   ```
6. **Bucket und Sperren wiederherstellen.** Als Ziel zuerst einen neuen, leeren Bucket des Mandanten anlegen, mit
   aktivierter Versionierung und aktiviertem Object Lock (keine Versionen, keine Löschmarken). Vollexport und sämtliche
   Zuwächse mit wiederholtem `--strom` in aufsteigender Reihenfolge der Spalte `position` im `LAUF-MANIFEST`
   aufführen (Position 0 zuerst); als `--inventar` das Inventar des ausgewählten Laufs
   verwenden. Inventar und jeder Stromabschnitt müssen V2 sein und denselben Mandantenbezug tragen; die Lauf-ID des
   letzten Stromabschnitts muss der Lauf-ID des Inventars entsprechen. So werden unpassende Kombinationen vor dem
   Schreiben abgewiesen. V1-Sicherungen lassen sich weiterhin als Vorinventar für einen neuen Export verwenden, aber
   nicht wiederherstellen, da ihnen dieser Bezug fehlt; Restore endet dafür mit Exit 3. Ein Zusammenkopieren ist nicht
   nötig; eine bereits zusammengefügte Datei ist weiterhin zulässig. V1-Inventare können als Vorinventar gelesen
   werden, lösen beim ersten Sicherungslauf mit diesem Stand aber automatisch einen Vollexport «Format-Wechsel» aus;
   der folgende Lauf verwendet wieder V2-Zuwächse. V1-Inventare oder -Ströme lassen sich nicht wiederherstellen.
   Dafür einen neuen V2-Vollexport erzeugen (`ARCHIV_VOLLEXPORT=1`) und dessen Inventar sowie Bucket-Strom verwenden.
   Massgeblich ist das Inventar des ausgewählten Laufs: Versionen aus älteren Strömen, die dort fehlen, werden nicht
   geschrieben oder gesperrt und als `seitherGeloescht` gezählt. Überzählige Versionen im letzten Stromabschnitt
   (dessen Lauf-ID mit der des Inventars übereinstimmt) bleiben ein Fehler: Inventar und Strom werden nacheinander
   gelesen und können dadurch voneinander abweichen. Fehlt dagegen eine nicht gelöschte Inventarversion in der ganzen
   Kette, ist die Kette unvollständig.
   Das Kommando `archiv sicherung wiederherstellen` läuft im kurzlebigen Dienst `api`. Die Artefakte des Sicherungslaufs
   und das Lauf-Manifest sind in der
   [Sicherungsdokumentation](../deploy/backup/README.md#lauf-manifest) beschrieben.

   ```sh
   archiv sicherung wiederherstellen --mandant <code> --inventar <ausgewaehlter-lauf>/inventar-<code>.jsonl \
     --strom <lauf-position-0>/bucket-<code>.bin --strom <lauf-position-1>/bucket-<code>.bin
   ```

   Exit-Codes: `0` Erfolg. `2` Ziel ungeeignet (Bucket fehlt, Versionierung oder Object Lock aus), Ziel nicht leer,
   Kappung ausserhalb des Probe-Präfixes `urinet-archiv-p-` oder Ablage-Stub (`archiv.ablage.stub`) aktiv; in all
   diesen Fällen wurde nichts geschrieben. `3` Format-, Zuordnungs-, Prüfsummen- oder technischer
   Schreibfehler. `4` Eine nicht gelöschte Inventarversion fehlt in der Kette oder der letzte Stromabschnitt enthält
   eine nicht im Inventar aufgeführte Version (vor dem ersten Schreibzugriff erkannt; das Ziel bleibt leer). Ältere
   Stromabschnitte dürfen solche Versionen enthalten; sie werden als `seitherGeloescht` gezählt und nicht
   wiederhergestellt. Fehlende Zuwächse ergänzen und erneut starten.
   Das JSON-Ergebnis enthält die Zähler `versionen`, `ohneSperre`, `gekappt`, `abweichend`, `fehlendInKette`,
   `ueberzaehlig`, `seitherGeloescht` und `seitherGeloeschtArchiv`; die Restore-Probe gibt sie in ihrem Bericht weiter.
   `seitherGeloeschtArchiv` zählt davon die Versionen unter `archiv/` und `manifest/`. Ist der Wert grösser als null,
   gibt das Kommando eine Warnung mit Anzahl und Mandant aus; der Exit-Code bleibt unverändert. Ein Bucketwechsel oder
   eine abgelaufene Aufbewahrung kann dies erklären. In der Restore-Probe Bestand und Sperren mit `sperren-pruefen`
   gegen die wiederhergestellte Datenbank abgleichen; bei einer echten Wiederherstellung den Bestand und die Sperren
   gegen die Datenbank prüfen. Abweichungen vor der Freigabe klären.
   Die bestehenden Zähler,
   insbesondere `ueberzaehlig`, bleiben für die vorhandene Diagnoseausgabe erhalten.

   **Abbruch und Wiederaufnahme.** Es gibt keine Fortsetzung in einem teilweise befüllten Ziel. Nach Exit 3 oder einem
   Abbruch mitten im Lauf (zum Beispiel Netzausfall) ist das Ziel nicht mehr leer, und bereits geschriebene Versionen
   sind bis `retainUntil` gesperrt und lassen sich nicht löschen. Ein zweiter Lauf im selben Bucket endet deshalb mit
   Exit 2. Die Wiederholung erfolgt immer in einem frischen, leeren Bucket (anderer Name, gleiche Voraussetzungen); den
   Teilstand bis zum Ablauf der Sperren liegen lassen.

   `--kappen` ist ausschliesslich für die Restore-Probe zulässig. Bei einer echten Wiederherstellung werden Modus und
   `retainUntil` aus dem Inventar ohne Kappung neu gesetzt. Die Prüfung der Sperren gegen die Sollwerte aus der
   wiederhergestellten Datenbank ist Aufgabe der Restore-Probe.

   S3 vergibt beim Schreiben neue Versions-IDs. Das Wiederherstellungskommando aktualisiert deshalb nach erfolgreichem
   Schreiben und Sperren die passenden Referenzen der Dokumentdateien unter `archiv/` und `eingang/` in der
   wiederhergestellten Datenbank. Die unveränderlichen Manifest-Dateien unter `manifest/` werden nicht umgeschrieben.
   Die Datenbankzeilen `manifest.s3_version`, `manifest.sig_s3_version` und `manifest_zeitstempel.s3_version` bleiben
   ebenfalls unverändert: Die Tabellen sind per Trigger nur einfügbar (Req 15), ein Umschreiben würde die Beweiskette
   verletzen. Nach einer Wiederherstellung zeigen diese drei Spalten deshalb auf Versions-IDs der alten Quelle, die
   im neuen Bucket nicht existieren. Manifestdateien werden für Prüfung und Export über Schlüssel und SHA-256
   aufgelöst (Aufgabe 5.12); die alten Versions-IDs sind dafür nicht massgeblich.
7. **Prüfen und Löschfolgen abgleichen.** Die Anzahl wiederhergestellter Objekte mit den Datenbankeinträgen
   abgleichen, Manifeste prüfen und den vorgesehenen Prüflauf erfolgreich abschliessen. Vor erneutem Nutzerzugriff
   müssen auch spätere Löschungen und Mandantenabbauten berücksichtigt werden. Der
   [Verfahrensentwurf zu Löschfolgen](betrieb/loeschfolgen-nach-restore.md) ist noch nicht freigegeben; fehlende
   Nachweise oder ein ungeklärter Ablauf verhindern die Freigabe. Abweichungen sind vor der Freigabe zu klären.

## Sperrprüfung der Restore-Probe

Nach der Wiederherstellung von Datenbank und Bucket prüft dieses Kommando die Objektversionen unabhängig vom
Dokument-Prüflauf. `archiv sicherung sperren-pruefen` läuft im kurzlebigen Dienst `api`:

```sh
archiv sicherung sperren-pruefen --mandant <code> [--stichprobe <0..50>]
```

Die Stichprobe ist gleichmässig über `archiv/` und `manifest/` verteilt; Standard sind fünf Versionen, null deaktiviert
die Löschprobe. Das konfigurierte Bucketpräfix muss mit `urinet-archiv-p-` beginnen. Das Kommando prüft dies vor dem
Zugriff auf das Mandantenregister oder den Bucket und ist ausschliesslich in der isolierten Restore-Probe auszuführen.
Die geprüften Objekte werden mit den wiederhergestellten Datenbankeinträgen abgeglichen: Objektbestand, aktive Sperre,
Modus und `retainUntil` gegen den Sollwert. Erwartete Sperren werden in Stufe P höchstens einen Tag angesetzt. Ist die Frist so gekappt, genügt eine aktive Sperre (die Prüfung kennt den Zeitpunkt der Wiederherstellung nicht); Fristen unter einem Tag werden voll verglichen.

Für jede Stichprobenversion versucht die Probe, genau diese Version ohne Bypass-Header zu löschen. Bei einer fehlenden
Sperre kann S3 die Version tatsächlich löschen; die Probe meldet dies als Abweichung und endet fehlerhaft. Das ist nur
im wegwerfbaren Probe-Bucket zulässig.

Das Kommando gibt JSON mit Zählern und betroffenen Dokument-IDs beziehungsweise Manifest-Daten aus, keine
Objektschlüssel oder Dateinamen. Abweichungen: `SPERRE_FEHLT` (keine aktive Soll-Sperre), `MODUS_ABWEICHEND`,
`SPERRE_ZU_KURZ`, `OBJEKT_FEHLT` (Datenbankeintrag ohne Bucket-Version), `OBJEKT_UEBERZAEHLIG` (Bucket-Version ohne
Datenbankeintrag) und `LOESCHEN_MOEGLICH`. `SPERRE_FEHLT` bedeutet, dass ein Objekt mit Sperrpflicht keine aktive
Sperre hat. Exit-Codes: `0` keine Abweichung, `1` Abweichung gefunden, `2` ungültiger Aufruf, unbekannter/inaktiver
Mandant oder falsches Bucketpräfix, `3` Zugriffsfehler auf Datenbank oder Bucket beziehungsweise sonstiger technischer
Fehler.

## Prüflauf der Restore-Probe

Nach der Sperrprüfung führt die Probe je Mandant den Prüflauf ohne Worker im kurzlebigen Dienst `api` aus:

```sh
archiv sicherung prueflauf --mandant <code>
```

Das Kommando ist nur in Stufe P zulässig und verlängert keine Sperren. Es gibt eine Lauf-ID und Zähler als JSON aus.
Exit `0` bedeutet keine Abweichung, `1` eine Abweichung und `3` einen technischen Fehler; ein ungültiger Aufruf
endet mit `2`. Der Repo-Stand enthält inzwischen einen maintenance-Workflow und dokumentierte grüne Workflow-Statusläufe. Diese
Läufe belegen für sich weder den geplanten Rhythmus noch Backup, `check` und Restore aus der Zweitkopie oder alle
Fehlerfälle. Der vollständige Betriebsnachweis und die regelmässige Ausführung bleiben offen.

Der Produktions-Compose enthält zusätzlich den Werkzeug-Dienst; die Restore-Probe hat keinen entsprechenden
Probe-Dienst. Die produktive API hängt von der Gesundheit des Werkzeug-Dienstes ab. Vor und nach einem
Probe-Wartungsfenster ist deshalb der freigegebene Dienststatus zu prüfen; aus dem Anhalten der API darf nicht
abgeleitet werden, dass der Werkzeug-Dienst ebenfalls angehalten oder wieder gestartet wurde.

## Aufbewahrung und Rückfall

`forget` und `prune` werden nur von Hand mit dem zweiten Schlüssel aus den Notfallunterlagen ausgeführt. Vor dem
Ausdünnen sicherstellen, dass die Zuwächse des Buckets mit ihrem eigenen Tag erhalten bleiben. Beispiel für die
Aufbewahrung von Datenbank- und Realm-Ständen:

```sh
restic forget --keep-daily 30 --keep-monthly 12 --keep-yearly 10 --keep-tag <zuwachs-tag> --prune
```

Wird Hostpoint als Zweitkopie abgelehnt, ist cloudscale.ch der vorgesehene Rückfall. Die Auswahl der Zweitkopie ändert
nichts daran, dass ein Snapshot nur mit passendem Manifestnachweis verwendet werden darf.

## Status

Für die Diagnose der betrieblichen Restore-Probe siehe [Restore-Probe: Diagnose](betrieb/restore-probe-diagnose.md).

Die lokale synthetische Teilprobe steht unter `deploy/backup/restore-uebung-lokal.sh`. Sie prüft den
Sicherungs-Shellablauf mit Attrappen sowie S3-Restore und Dateireferenzen mit lokalen Dev Services. Beim
Datenbank-Restore vergleicht sie je Mandant die Zahlen für Wissensseiten, Versionen, Quelleneinträge, Dokumente,
Webfreigaben, öffentliche Fragen und Benutzereinladungen mit dem vor der Sicherung erfassten Stand. Die vollständige
lokale synthetische Wiederherstellung einschliesslich Datenbank-Dumps und Keycloak-Realm wurde am 28.11.2026
durchgespielt. Der Quell-Keycloak lief dabei mit den `read_only`-, tmpfs- und uid/gid-Vorgaben der Produktion. Der
Realm-Export lag während des Containerlaufs in einem eigenen, zugriffsbeschränkten Volume; dessen Entfernung wird auch
in Fehlerfällen geprüft. Die wiederkehrende betriebliche Probe bleibt offen. Ihr Ablauf mit mehreren Artefakten je
Sicherungslauf (`probe archiv <sha256>` je Artefakt, danach `probe starten <lauf-id>`) und die Netze der Probe stehen in
`.kiro/specs/01-archiv-kern/design.md` («Sicherung und Wiederherstellung»), die Umsetzung in den Aufgaben 31.11 bis
31.15 (Entscheid Fabian vom 29.11.2026).

| Lauf | Dauer (s) | Exit-Code |
| --- | ---: | ---: |
| 28.11.2026, lokal, synthetisch | 282 | 0 |
