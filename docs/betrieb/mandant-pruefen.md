# Mandantenbereitschaft prüfen

Nach der Mandantenanlage und vor dem Go das Admin-Kommando über den freigegebenen
Bedienweg für Kommandos ohne Eigentümerzugriff ausführen (siehe
[Admin-Kommandos](../../README.md#admin-kommandos-auf-der-vps)):

```sh
archiv mandant pruefen <mandant-code>
archiv mandant pruefen <mandant-code> --json
```

Die Ausgabe enthält pro Prüfpunkt `OK`, `FEHLT` oder `NICHT_PRUEFBAR`, eine Begründung
und ausschliesslich Zähler statt Dokument- oder Benutzerdaten. Exit 0 bedeutet, dass alle
Punkte `OK` sind; Exit 1 bedeutet einen fehlenden oder nicht prüfbaren Punkt, Exit 2 einen
ungültigen Aufruf und Exit 3 einen technischen Fehler. Das Kommando ändert keine Mandantendaten,
führt keine Migration aus und verwendet weder den Eigentümerzugang noch die Auftragsverarbeitung.

Geprüft werden Register und Zuordnung, Schema und Dokumentenzahl, Bucket und Zahl seiner
Versionen und Löschmarker, Seed-Version und aktuelle Konfiguration, einschliesslich der privaten
Steuervorlage und ihrer Schutzsperren, sowie die Belegdatum-Regel. Bei privaten Mandanten muss
die Belegdatum-Regel aktiv sein. Die Bucket-Zählung umfasst aktuelle und frühere Versionen
sowie Löschmarker.
Der Inhaberzähler berücksichtigt aktive Inhaber ohne offene Aktionen.

`ARCHIV_MANDANTEN` wird nur aus der Umgebung des Kommando-Prozesses gelesen. Fehlt die Variable,
ist die Sicherungsliste nicht prüfbar. Selbst wenn sie dort gesetzt ist, muss die tatsächlich
verwendete Liste in der Sicherungsumgebung gesondert bestätigt werden. Keycloak wird nur geprüft,
wenn sein Verwaltungszugang konfiguriert ist. Ein nicht erreichbarer Dienst ist nicht prüfbar.

Die Mailkennzahlen sind pro Prozess gespeichert. Das Kommando kann nur die Kennzahlen seines
eigenen Prozesses sehen, nicht die des laufenden API-Dienstes. Insbesondere wird keine
SMTP-Anmeldung ausgelöst; eine fehlende Anmeldekennzahl ist deshalb `NICHT_PRUEFBAR`. Für den
Go die Kennzahlen des laufenden Dienstes und die Zustellung über den freigegebenen Betriebsweg
gesondert nachweisen. Nicht prüfbare Punkte verhindern Exit 0 und ersetzen keinen Sicherungs-,
Restore- oder Anmeldetest.
