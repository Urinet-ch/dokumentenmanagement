# Rauchtest für den Go-live

Der lesende Rauchtest prüft nach dem Deploy die öffentliche Archivadresse mit einer festen Anzahl einzelner
`GET`-Anfragen. Er liest Antwortinhalte begrenzt ein, insbesondere für die Health- und Stacktrace-Prüfung, gibt sie
aber nicht aus; geprüft werden ausserdem Statuscodes, TLS-Metadaten und Antwortköpfe. Er sendet keine Zugangsdaten, startet keinen Schreibvorgang und löst weder absichtlich eine
HTTP-429-Antwort noch eine Lastprobe aus.

Auf einem freigegebenen Rechner mit Python 3 aus der Wurzel des Checkouts ausführen. `<adresse>` durch die freigegebene öffentliche
HTTPS-Ursprungsadresse ersetzen:

```sh
python3 tools/rauchtest_go.py 'https://<adresse>'
```

Jede Teilprüfung erscheint als `OK` oder `FEHLER`. Ein Fehler oder Exit-Code `1` bedeutet: Go/No-go nicht aus
diesem Lauf ableiten; Ursache über den freigegebenen Betriebsweg prüfen und erst nach Klärung erneut ausführen.
Eine ungültige Basisadresse liefert ebenfalls Exit-Code `1`; ein Aufruffehler wie ein fehlendes Argument liefert
Exit-Code `2`. Exit-Code `0` bestätigt nur, dass die hier aufgeführten öffentlichen Leseprüfungen zum Prüfzeitpunkt bestanden
haben. Er ersetzt weder die Gates und Betriebsnachweise des [Wechseldrehbuchs](./wechsel-stufe-b.md) noch die
Security-Abnahme oder Fabians Go/No-go-Entscheid. Der Lauf ist ausdrücklich ohne echte Belege.

Die Anfragegrenze wird anhand der Rate-Limit-Konfiguration des lokalen
`deploy/infomaniak/compose.yml` geprüft, ohne Grenzwerte auszugeben oder Anfragen zu wiederholen. Dafür muss der
Checkout der tatsächlich deployten Revision entsprechen. Die Konfigurationsprüfung belegt nicht, dass diese
Einstellung auf dem Ziel aktiv ist oder unter Last korrekt durchgesetzt wird. Es werden keine schnellen
Wiederholungen und keine 429-Antwort provoziert.

Der Test verlangt: Startseite `200`; gültiges HTTPS-Zertifikat mit ausgewiesener Restlaufzeit; HTTP-Weiterleitung
auf HTTPS; HSTS, `X-Content-Type-Options: nosniff`, Content-Security-Policy und Referrer-Policy; kein
Versionshinweis im `Server`-Kopf; für `/api/v1/benutzer` ohne Anmeldung `401` oder `403`; eine minimale,
nicht angemeldete Antwort von `/q/health/live`; sowie für Readiness, weitere Health-Gruppen, Kennzahlen,
OpenAPI und Swagger UI öffentlich `401`, `403` oder `404`. Ein unbekannter Seitenpfad muss entweder `404` oder
`200` mit einer bytegleichen Kopie der bereits abgerufenen Startseite liefern. Ein unbekannter Pfad unter
`/api/v1/` muss ohne Anmeldung `401`, `403` oder `404` liefern und darf nicht die Startseite enthalten. Beide
Antworten müssen frei von Stacktrace-Hinweisen sein und dafür vollständig innerhalb der Prüflänge von 65'536 Bytes
liegen. Für den Vergleich muss auch die Startseite innerhalb dieser Grenze vollständig vorliegen.
Die Health-Antwort darf nur `status: UP` und optional eine leere `checks`-Liste enthalten.

Nur die genannten festen Leseanfragen werden gesendet. Es gibt keine Erkundung weiterer Pfade, keine Anmeldung,
keine Datenänderung und keine Ausgabe von Antworttexten. Dieser manuelle Rauchtest ist nicht in die CI
eingebunden; die Unit-Tests verwenden ausschliesslich lokale Mock-Server und synthetische Konfiguration.

**PWA und Mandantentrennung:** Dieser Lauf prüft weder die Bedienung der PWA noch die Trennung angemeldeter
Mandanten. Der [Browser-Rauchtest](../abnahme/rauchtest-go-pwa.md) beschreibt eine ergänzende automatisierte
Prüfung mit synthetischen Daten und Testhilfen. Die Prüfung der Mandantenisolation in beide Richtungen bleibt
gemäss [Go-Checkliste](./privater-mandant-go.md#nach-dem-go-für-stufe-b-prüfen) separat nachzuweisen;
der [Ablauf für den 18.12.](./trennungspruefung-18-12.md) beschreibt die Bedienprüfung.

Die Tests lokal ausführen:

```sh
python3 -m unittest tools/tests/test_rauchtest_go.py
```
