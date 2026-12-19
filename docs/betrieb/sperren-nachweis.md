# A08: Nachweis der Object-Storage-Sperren

**Status:** Anleitung; der Betriebsnachweis für jeden produktiven Mandanten steht aus. Die übrige Prüfung
erfolgt vor den ersten echten Belegen durch Fabian und Infra. Dieser Text veranlasst keinen Zugriff
auf den Objektspeicher. Ergebnisse gehören in den geschützten Abnahmenachweis, nicht ins Repository.
Für A08 ist das Restrisiko befristet angenommen (Fabian, 19.12.2026) bis 31.03.2027; die Anbieter-Auskunft folgt nach dem Start.

## Vorhandene Nachweise

| Prüfmittel | Aussage und Grenze |
| --- | --- |
| `tools/wechsel/s3.py bestand-zaehlen` | Zählt Versionen, Löschmarken und offene Uploads je Präfix und prüft Versionierung, Object Lock und Deny-Regel. Der letzte Zeitpunkt ist bei Uploads deren Beginn. Die Auflistungen sind keine atomare Momentaufnahme. Exit 0 bestätigt weder gültige Manifeste noch effektive Rechte oder einzelne Sperren. |
| `tools/wechsel/s3.py produktiv-pruefen` | Liest Versionierung, Object Lock und Bucket-Policy und bestätigt eine passende unbedingte Deny-Regel nur bei vollständig leerem Bucket ohne offene Multipart-Uploads. Es bricht auch bei erwarteten Tagesmanifesten unter `manifest/` ab; auf der laufenden Stufe B ist das kein Nachweis eines Konfigurationsfehlers. Das Werkzeug belegt weder die wirksamen Provider-Rechte noch eine Objektsperre. Siehe [Wechselanleitung](wechsel-stufe-b.md#reihenfolge-nach-tagen). |
| `S3MandantBucket` | Richtet Object Lock, Versionierung und die Deny-Policy ein; der Quelltext allein bestätigt nicht deren aktuellen Zustand oder Wirkung beim Anbieter. |
| `archiv sicherung sperren-pruefen` | Vergleicht Sperren und versucht stichprobenweise, eine bestimmte Version **ohne** Bypass-Header zu löschen. Das Kommando ist auf das Präfix der Restore-Probe beschränkt; es ist kein Test des produktiven Buckets und kein Test mit Bypass-Header. Siehe [Wiederherstellung](../wiederherstellung.md). |
| [Restore-Diagnose](restore-probe-diagnose.md) und [lokale Generalprobe](generalprobe-beide-mandanten-2026-12-16.md) | Die lokalen Läufe verwenden MinIO; der Zugang der Generalprobe ist ein Administratorkonto. Sie belegen nicht die Wirksamkeit der produktiven Policy für den App-Zugang. |
| [Spike 0.2](../spikes/s3-object-lock.md) | Frühere Versuche beim Anbieter mit kurz gesperrten Wegwerfobjekten dokumentieren auch die Prüfung mit Bypass-Header und Deny-Policy. Sie belegen nicht den heutigen Zustand des produktiven Buckets oder des heutigen App-Zugangs. |

## Wahl des Prüfwegs

**Empfehlung:** Für A08 den produktiven Bucket und den tatsächlichen App-Zugang ausschliesslich
lesend prüfen und die Wirkung beim Anbieter unabhängig bestätigen lassen. So entstehen keine
Objekte, Versionen oder Löschmarken. Eine reine Ansicht der Policy ist nur ein
Konfigurationsnachweis: Ohne unabhängige Bestätigung der effektiven Auswertung für genau diesen
Bucket und Zugang bleibt A08 offen. Auch eine solche Bestätigung ist kein tatsächlich ausgeführter
Löschversuch und belegt weder einzelne Objektfristen noch zukünftige Konfigurationsstände.

Kann der Anbieter keine Auskunft zu den effektiven Rechten geben, ist die Testbucket-Probe der
praktikable Nachweis des beobachteten Verhaltens beim Anbieter; sie belegt weiterhin nicht die
Berechtigungen oder den Zustand des produktiven Buckets.

Auf der laufenden Stufe B kann der Worker auch ohne Beleg-Upload Tagesmanifeste unter `manifest/`
erzeugen. Diese Systemobjekte unterscheiden sich von Belegdateien unter `eingang/` oder `archiv/`
(jeweils Jahr, Dokument-ID und Dateiname); `archiv.manifest.*` sind Konfigurationsschlüssel und
keine Objektschlüssel. JSON und Signatur werden vor den Zeitstempel-Anfragen abgelegt; ein
fehlgeschlagener Versuch kann unvollständige Dateien unter `manifest/` hinterlassen. Das Präfix
allein bestätigt deshalb kein gültiges Manifest. `bestand-zaehlen` ordnet den Bestand lesend nach
Präfix zu; erwartete Manifestobjekte sind separat mit dem Manifestbestand abzugleichen. Die
Bucket-Inhaltsprüfung bleibt bis zum tatsächlichen Nachweis offen.

Eine **ergänzende Testbucket-Probe** kann das Verhalten beim Anbieter mit demselben App-Zugang und
einer entsprechend angepassten Policy praktisch zeigen. Sie hinterlässt keine langlebigen Reste im
produktiven Bucket, erzeugt aber vorübergehend einen eigenen Bucket und Versionen. Sie beweist
nicht die effektiven Berechtigungen oder den aktuellen Zustand eines anderen Buckets. Beide Wege
ergänzen sich; die Testbucket-Probe ersetzt die Prüfung jedes produktiven Buckets nicht.

Ein neues Löschwerkzeug wird nicht bereitgestellt: Die vorhandene Löschprobe ist absichtlich auf
die Restore-Probe begrenzt, und eine automatisierte Testbucket-Probe wäre für den lesenden
Nachweis nicht erforderlich. **Keine Löschprobe und kein Testobjekt im produktiven Bucket.**

## Lesender Ablauf für Fabian und Infra

1. Für jeden Mandanten den vorgesehenen produktiven Bucket und den tatsächlich verwendeten
   App-Zugang in der geschützten Anbieteransicht eindeutig zuordnen. Nur Kennung und Zuordnung
   prüfen; Zugangsdaten nicht anzeigen. Die Prüfung zu einem Zeitpunkt mit unveränderter
   Konfiguration durchführen.
2. Versionierung und Object Lock prüfen. Die aktuelle vollständige Bucket-Policy mit der
   freigegebenen Sollkonfiguration vergleichen: Das unbedingte `Deny` für
   `s3:BypassGovernanceRetention` muss für alle Prinzipale und alle Objekte des betreffenden
   Buckets gelten. Zusätzlich den tatsächlichen Berechtigungsumfang des App-Zugangs prüfen. Diese
   Prüfung um `bestand-zaehlen` nach [Schritt 8](wechsel-stufe-b.md#reihenfolge-nach-tagen)
   ergänzen und den Manifestbestand separat bestätigen.
3. Die wirksame Auswertung dieser Policy und der übrigen einschlägigen Berechtigungen für genau
   diesen Bucket und App-Zugang durch eine autoritative Anbieter-Auskunft oder eine vom Anbieter
   bereitgestellte Prüfung der **effektiven** Rechte bestätigen lassen. Die Bestätigung muss die
   Verweigerung des Löschens einer aktiv GOVERNANCE-gesperrten Version mit Bypass-Header
   ausdrücklich umfassen. Nur die Soll-Policy oder eine generische Dokumentation reicht nicht.
4. Den Nachweis, dass die Anwendung keinen Bypass-Header setzt, im freigegebenen Code und den
   zugehörigen Tests gemäss Spec 01, 6.5 prüfen. Dies ist ein separater Anwendungsnachweis und
   ersetzt die Prüfung der Provider-Rechte nicht.
5. Im geschützten Nachweis Datum, geprüften Stand, Anzahl Mandanten, Ergebnis je Prüfschritt,
   Herkunft und Geltungsbereich der Anbieter-Bestätigung sowie Abweichungen festhalten. Keine
   Zugangsdaten, Objektadressen oder Betriebswerte übernehmen. A08 erst bei vollständigem,
   positivem Nachweis für alle Mandanten ausfüllen.

**Erwartet:** Versionierung und Object Lock aktiv; passende Policy vorhanden; der App-Zugang hat
den vorgesehenen Umfang; die unabhängige Bestätigung deckt die effektive Verweigerung mit
Bypass-Header ab; der Anwendungsnachweis ist vorhanden. **Abbruch:** Zuordnung, Rechte,
Policy oder deren wirksame Auswertung sind unklar, unvollständig oder abweichend, oder die
Anbieter-Bestätigung fehlt. Nichts ändern oder ersatzweise im produktiven Bucket ausprobieren;
A08 offen lassen und die Abweichung im geschützten Nachweis festhalten.

## Ergänzende Testbucket-Probe

Nur Fabian und Infra führen eine solche Probe mit einem dafür freigegebenen Werkzeug durch. Vorher
Identität des Anbieters, des App-Zugangs und des neu angelegten, ausschliesslich für diese Probe
bestimmten Buckets unabhängig prüfen. Der Testbucket muss eindeutig von allen produktiven und
Restore-Buckets getrennt sein. Eine aktuelle Liste der geschützten Bucket-Namen und Präfixe
verwenden; bei Überschneidung oder unvollständiger Liste abbrechen. Zugangsdaten ausschliesslich
aus einer geschützten Datei lesen, nie als Argument oder in Ausgaben übergeben. Kein Objektinhalt,
keine Zugangsdaten und keine Objektadressen im Nachweis.

1. Den leeren Testbucket mit Versionierung und Object Lock anlegen. Die produktive Deny-Policy
   sinngemäss mit dem Testbucket als Ressource setzen und anschliessend vollständig lesend
   vergleichen. Keine Standard-Aufbewahrung setzen.
2. Mit dem tatsächlichen App-Zugang ein synthetisches Kontrollobjekt ohne Sperre anlegen und
   dessen **bestimmte Version** lesen und löschen. Erfolg bestätigt den Zugang und die
   Löschberechtigung für dieses Kontrollobjekt; bei Fehler abbrechen.
3. Ein weiteres synthetisches Objekt in GOVERNANCE mit höchstens einem Tag Sperrfrist anlegen.
   Die zurückgegebene Versions-ID, Modus und aktive Frist lesend bestätigen. Liegt die Frist
   ausserhalb der Grenze oder ist die Version nicht eindeutig, abbrechen und nicht bereinigen,
   bevor der Zustand geklärt ist.
4. Mit demselben App-Zugang die Löschung **dieser Version** zuerst ohne, dann mit
   Bypass-Header versuchen. Beide müssen vom Anbieter verweigert werden. Nach jedem Versuch
   dieselbe Version und ihre weiterhin aktive Sperre lesend bestätigen. Eine Löschung ohne
   Versions-ID genügt nicht als Nachweis. Technische Fehler, fehlende Berechtigung oder
   unklare Antworten zählen nicht als bestätigte Sperrwirkung.
5. Nach regulärem Ablauf der Sperre ohne Bypass die Testversion löschen; Versionen,
   Löschmarken und offene Multipart-Uploads vollständig prüfen und ausschliesslich den
   eindeutig zugeordneten Testbucket entfernen. Bei aktiver Sperre oder Legal Hold nicht
   umgehen oder verkürzen; Bereinigung als offen festhalten und später erneut prüfen.

**Abbruch:** Ziel oder Identität unklar, unerwartete Policy oder Frist, unvollständiges Inventar,
unerwarteter Erfolg oder technische Fehlermeldung. Keine weiteren Versuche, keine Änderung an
Policy oder Sperre und keine Bereinigung fremder Buckets. Das Ergebnis und gegebenenfalls den
offenen Bereinigungsbedarf geschützt festhalten. Ein erfolgreicher Lauf belegt ausschliesslich
die beobachteten Aufrufe im Testbucket zum Prüfzeitpunkt.
