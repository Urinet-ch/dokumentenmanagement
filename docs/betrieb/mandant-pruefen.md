# Mandantenbereitschaft prüfen

Nach der Mandantenanlage und vor dem Go das Admin-Kommando über den freigegebenen
Bedienweg für Kommandos ohne Eigentümerzugriff ausführen (siehe
[Admin-Kommandos](../../README.md#admin-kommandos-auf-der-vps)):

```sh
archiv mandant pruefen <mandant-code>
archiv mandant pruefen <mandant-code> --json
```

Die Ausgabe enthält pro Prüfpunkt `OK`, `FEHLT` oder `NICHT_PRUEFBAR`, eine Begründung
und ausschliesslich Zähler statt Dokument- oder Benutzerdaten. `NICHT_PRUEFBAR` ist ausdrücklich
ein Informationsstatus: Er wird im Bericht ausgewiesen, verhindert aber keinen Exit 0. Exit 0
bedeutet, dass kein prüfbarer Punkt `FEHLT`; Exit 1 bedeutet mindestens einen fehlenden Punkt,
Exit 2 einen ungültigen Aufruf und Exit 3 einen technischen Fehler. Exit 0 ersetzt keinen
separaten Nachweis für nicht prüfbare Punkte. Bei Exit 0 nennt die Textausgabe abschliessend
die Anzahl nicht prüfbarer Punkte; die JSON-Ausgabe enthält dieselbe Anzahl im Feld
`nichtPruefbar`. Das Kommando ändert keine Mandantendaten, führt
keine Migration aus und verwendet weder den Eigentümerzugang noch die Auftragsverarbeitung.

Geprüft werden Register und Zuordnung, Schema und Dokumentenzahl, Bucket-Versionierung, Bucket
und Zahl seiner Versionen und Löschmarker, Seed-Version und aktuelle Konfiguration, einschliesslich
der privaten Steuervorlage und ihrer Schutzsperren, sowie die Belegdatum-Regel. Bei privaten
Mandanten muss die Belegdatum-Regel aktiv sein. Die Bucket-Prüfungen sind lesend; die
Bucket-Zählung umfasst aktuelle und frühere Versionen sowie Löschmarker.
Der Inhaberzähler berücksichtigt aktive Inhaber ohne offene Aktionen.

`ARCHIV_MANDANTEN` wird nur aus der Umgebung des Kommando-Prozesses gelesen. Fehlt die Variable,
ist die Sicherungsliste nicht prüfbar. Selbst wenn sie dort gesetzt ist, muss die tatsächlich
verwendete Liste in der Sicherungsumgebung gesondert bestätigt werden. Keycloak wird nur geprüft,
wenn sein Verwaltungszugang konfiguriert ist. Ein nicht erreichbarer Dienst ist nicht prüfbar.

Die Belegdatum-Regel liest ebenfalls die Konfiguration des Kommando-Prozesses. Standardmässig
enthält `ARCHIV_MANDANT_GESCHAEFTSJAHR_FOLGT_BELEGDATUM` nur `urinet`. Damit die Prüfung für
einen privaten Mandanten aussagekräftig ist, muss diese Variable in der Umgebung des
Kommando-Prozesses als kommagetrennte Liste ohne Leerzeichen gesetzt sein und den geprüften
Mandantencode enthalten, zum Beispiel `urinet,<mandant-code>`. Ein entsprechender Wert nur in
der API-Umgebung wird vom separaten Kommando-Prozess nicht übernommen.

Die Mailkennzahlen sind pro Prozess gespeichert. Das Kommando kann nur die Kennzahlen seines
eigenen Prozesses sehen, nicht die des laufenden API-Dienstes. Mailversand ist `NICHT_PRUEFBAR`,
wenn die SMTP-Passwortprüfung im Kommando-Prozess nicht aktiviert ist oder dort kein Secret
konfiguriert ist; ein fehlendes Secret im Kommando-Prozess ist kein Nachweis für einen Fehler des
laufenden Dienstes. Mailanmeldung ist immer `NICHT_PRUEFBAR`, weil das Kommando keine SMTP-Anmeldung
auslöst. Für den Go die Mailkennzahlen
des laufenden Dienstes und die Zustellung über den freigegebenen Betriebsweg gesondert nachweisen.
`NICHT_PRUEFBAR` ersetzt keinen Sicherungs-, Restore- oder Anmeldetest.
