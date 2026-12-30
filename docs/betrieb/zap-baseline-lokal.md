# ZAP-Baseline im lokalen Testmodus

Die Vorbereitung prüft ausschliesslich einen wegwerfbaren Teststack mit synthetischen Daten.
Sie ersetzt **nicht** die Staging-Prüfung durch Fabian nach Spec 03, Aufgabe 12.3.

## Voraussetzungen und Aufruf

Docker, Java 25 und Maven müssen lokal verfügbar sein. Der Maven-Cache muss die
Abhängigkeiten des Backends enthalten. Das Skript arbeitet im Testcontainer offline und liest
nur `~/.m2/repository`; es verwendet leere Maven-Einstellungen und kopiert keine vorhandenen
Einstellungen oder Zugangsdaten. Vor dem Containerstart löst es bei Bedarf mit leeren
Einstellungen das Linux-Brotli-Native für die Docker-Architektur auf (`native-linux-aarch64`
oder `native-linux-x86_64`). Das ist nötig, weil die App-Abhängigkeit auf dem Mac sonst das
macOS-Native auswählt, während der Testcontainer Linux ausführt. Nur für diese Vorauflösung
wird Maven Central vom Host kontaktiert; im Testcontainer bleibt Maven offline und der
Anwendungstest ohne externes Netzwerk. Andere fehlende Maven-Artefakte meldet Maven mit ihren
Koordinaten; sie können vor einem erneuten Lauf auf dem Host mit
`mvn -Dquarkus.http.test-port=0 dependency:get -Dartifact=<Koordinaten>` im Backend-Worktree
geladen werden.

Im Worktree ein neues, leeres Ausgabeverzeichnis angeben:

```sh
tools/sicherheit/zap-baseline-lokal.sh /absoluter/pfad/zum/leeren-verzeichnis
```

Das Ausgabeverzeichnis muss ausserhalb des Repositories liegen; das Skript prüft den
kanonischen Pfad und weist auch Symlinks ins Repository zurück. Das Ziel darf neu sein,
sein übergeordnetes Verzeichnis muss bereits existieren. Berichte werden nicht im
Repository abgelegt.

Das Skript lädt das für die OpenAPI-Scans nach Plattform per Digest gepinnte
OWASP-ZAP-Image bei Bedarf sowie `ghcr.io/zaproxy/zaproxy:stable` für den
zusätzlichen `zap-baseline.py`-Lauf.
Temurin-JRE, Temurin-JDK und pgvector sind ebenfalls unveränderlich per
Multi-Arch-Digest gebunden.
Es startet PostgreSQL, ein Quarkus-Testprofil mit Ablage-, Fake-Keycloak- und
KI-Attrappen und ZAP in einem gemeinsamen Docker-Netzraum ohne externes Netzwerk.
Der Testserver lauscht ausschliesslich auf `127.0.0.1`; das Scan-Ziel wird nicht vom
Benutzer übernommen. ZAP importiert nacheinander die lokale App-OpenAPI-Beschreibung
und den separaten Webseiten-Vertrag `docs/schnittstelle/public-v1.yaml` und führt mit
`-S` nur den passiven API-Scan aus. Anschliessend führt `zap-baseline.py`
einen passiven Baseline-Lauf gegen die lokal gestartete Anwendung aus.

Zusätzlich zum unangemeldeten Scan prüft ZAP `/api/v1/*` getrennt mit je einem
synthetisch signierten Fake-Keycloak-Token für `inhaber`, `mitarbeiter`, `treuhaender`
und `geschaeftsstelle`. Jeder Testbenutzer trägt genau eine Rolle; der Testserver prüft
vor dem Scan sowohl den Zugang zu einer gemeinsamen Route als auch die Beschränkung
einer Inhaberroute. Die Testtokens gelten 45 Minuten; nach seiner Bereitschaft
wartet der Testserver höchstens 40 Minuten auf den Abschluss der Scans.
Der Webseiten-Vertrag wird zusätzlich je einmal mit einem neu erzeugten Lese-Schlüssel
der Stufen `oeffentlich`, `mitglieder` und `vorstand` geprüft. Die Tokens und Schlüssel werden nur im wegwerfbaren Teststack erstellt, in einem temporären
Arbeitsverzeichnis ausserhalb des Repositories gespeichert und vor der Ausgabe der ZAP-Berichte
aus allen Berichten und Logs entfernt. Danach prüft das Skript automatisiert sämtliche
Berichts- und Logdateien erneut auf jeden synthetischen Zugang und bricht ab, falls einer
zurückgeblieben ist.
Die temporäre ZAP-Konfiguration wird mit Rechten 600 angelegt und über die
Standardeingabe an den Scanner übergeben; auch dort wird sie mit Rechten 600
als Scannerbenutzer angelegt.
Sie werden weder ausgegeben noch in Repository-Dateien übernommen. Das Arbeitsverzeichnis
wird beim Beenden des Skripts entfernt. Die Datenbank und die zugehörigen Container werden
anschliessend entfernt.

Der Lauf ist ausschliesslich auf Loopback und das isolierte Docker-Netz beschränkt.
Proxy-Umgebungsvariablen werden im ZAP-Container geleert. Die Authentisierungs-Ersetzung ist
auf vollständige Loopback-URLs unter `/api/v1/` beziehungsweise `/public/v1/` begrenzt.
Gegenproben stellen sicher, dass weder ZAP-Steueraufrufe noch fremde Hosts erfasst werden.
Er darf nicht für VPS- oder Staging-Hosts umkonfiguriert werden und ersetzt nicht
Fabians Staging-Prüfung nach Spec 03, Aufgabe 12.3.

## Ergebnis

| Regelnummer | Schweregrad | Anzahl |
| --- | --- | ---: |
| 100000 | Informational | 397 |
| 10024 | Informational | 2 |

Der zusätzliche `zap-baseline.py`-Lauf nach Integration von #944 am 05.12.2026
endete mit Status 2: Regel 10055, Medium, 3 Instanzen. Die CSP erlaubt `'unsafe-inline'` für Styles
wegen der Angular-Komponentenstile. Dieser Befund ist nicht als Fehlalarm
eingestuft und wird nicht unterdrückt; siehe
[`docs/abnahme/03-12.3-sicherheit.md`](../abnahme/03-12.3-sicherheit.md).

## Grenzen

`testserver.log` steht im Ausgabeverzeichnis. Die Unterverzeichnisse `app`,
`webseite`, `app-inhaber`, `app-mitarbeiter`, `app-treuhaender`,
`app-geschaeftsstelle`, `webseite-oeffentlich`,
`webseite-mitglieder` und `webseite-vorstand` enthalten jeweils `bericht.json`,
`bericht.md`, `bericht.html` und `zap.log`; `zap.out` wird kopiert, falls verfügbar.
Das Unterverzeichnis `baseline-lokal` enthält die drei Baseline-Berichte und `zap.log`,
aber kein `zap.out`. Berichte können synthetische
Anfrage- und Antwortdaten enthalten und gehören nicht ins Repo. Ergebnisse ausserhalb
der Berichte nur aggregiert festhalten: ZAP-Regelnummer, Schweregrad und Anzahl der
Befunde, ohne URLs mit IDs, Request-/Response-Inhalte, Zugangsdaten oder andere
Nutzdaten.

Beim abgeschlossenen Scan bedeutet Exit-Code 0 keine Warnung, 1 mindestens ein fehlgeschlagenes Kriterium
und 2 mindestens eine Warnung ohne fehlgeschlagenes Kriterium. Ein Ausführungsfehler kann ebenfalls
Exit-Code 1 oder einen höheren Wert ergeben; die Meldung und Vollständigkeit des Laufs sind mit zu prüfen.
Eine fehlende Berichtsdatei oder ein fehlerhafter Testserver gilt ebenfalls als Fehler.

Der unangemeldete Scan prüft geschützte Funktionen nicht vollständig. Die
authentisierten passiven Scans erfassen nur die Vertragsrouten, die in den importierten
OpenAPI-Beschreibungen stehen; sie führen keine aktiven Angriffe oder vollständige
fachliche Rechteprüfung aus. Der lokale Teststack ersetzt weder die Staging-Baseline
noch die Szenarien zur Isolation. Die bestehenden API-Scan-Ausnahmen stehen in
`tools/sicherheit/zap-ausnahmen.conf`; sie blenden keine Baseline-Regeln aus.
`docs/abnahme/zap-regeln.tsv` hält bekannte Regelbewertungen und offene Punkte fest;
sie ist keine Scanner-Konfiguration. Fehlalarme werden nur nach Einzelprüfung
mit Regelnummer und Begründung dokumentiert. Ein lokales Ergebnis gilt nicht
automatisch für die Staging-Baseline.
