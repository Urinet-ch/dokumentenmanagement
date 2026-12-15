# Mandantenbereitschaft prüfen

Nach der Mandantenanlage und vor dem Go das Admin-Kommando über den freigegebenen
Bedienweg für Kommandos ohne Eigentümerzugriff ausführen (siehe
[Admin-Kommandos](../../README.md#admin-kommandos-auf-der-vps)):

```sh
archiv mandant pruefen <mandant-code>
archiv mandant pruefen <mandant-code> --json
```

Die Ausgabe enthält pro Prüfpunkt `OK`, `FEHLT` oder `NICHT_PRUEFBAR`, eine Begründung
und ausschliesslich Zähler statt Dokument- oder Benutzerdaten. Das JSON-Format bleibt
`pruefpunkte` mit je `name`, `status` und `begruendung` sowie `nichtPruefbar`; neue Prüfpunkte
werden additiv ergänzt. `NICHT_PRUEFBAR` ist ausdrücklich ein Informationsstatus: Er wird im
Bericht ausgewiesen, verhindert aber keinen Exit 0. Exit 0 bedeutet, dass kein prüfbarer Punkt
`FEHLT`; Exit 1 bedeutet mindestens einen fehlenden Punkt, Exit 2 einen ungültigen Aufruf und
Exit 3 einen technischen Fehler. Exit-Codes bleiben unverändert. Exit 0 ersetzt keinen
separaten Nachweis für nicht prüfbare Punkte. Bei Exit 0 nennt die Textausgabe abschliessend
die Anzahl nicht prüfbarer Punkte; die JSON-Ausgabe enthält dieselbe Anzahl im Feld
`nichtPruefbar`. Das Kommando ändert keine Mandantendaten, führt keine Migration aus und
verwendet weder den Eigentümerzugang noch die Auftragsverarbeitung.

Das Kommando ist eine einmalige Go-Prüfung vor der Produktivnutzung, keine laufende
Produktionsüberwachung. Nach dem Go sind Dokumente und Bucket-Inhalt erwartungsgemäss nicht
mehr leer; die Prüfpunkte `Dokumente` und `Bucket-Inhalt` melden dann weiterhin `FEHLT` und
bewirken Exit 1. Diese beiden Ergebnisse sind nach dem Go kein Hinweis auf einen Betriebsfehler
und dürfen nicht als laufendes Go-Kriterium gelesen werden.

## Go-Prüfumfang

| Voraussetzung | Ergebnis des Kommandos |
|---|---|
| Aktiver Registereintrag, Schema-/Bucket-Zuordnung und vorhandenes Schema | `Mandant`, `Registerzuordnung`, `Schema` |
| Leerer Startbestand (nur vor Go) | `Dokumente` muss null Dokumente und `Bucket-Inhalt` null aktuelle/frühere Versionen und Löschmarker melden; andernfalls `FEHLT` |
| Bucket-Grundschutz | `Bucket-Versionierung`, `Bucket-Object-Lock` (aktiv, ohne Standard-Aufbewahrung) und `Bucket-Policy` (Deny für `s3:BypassGovernanceRetention`) |
| Seed und Konfiguration | `Seed` vergleicht die gespeicherten Seed-Bestandteile mit dem im Kommando-Image enthaltenen Seed. Fehlt eine Konfigurationsversion, heisst der Fehlerpunkt `Konfiguration` (nicht `Seed`). Dokumentarten, Klassifikationen, Regeln, private Steuervorlage und deren Schutzsperren sowie die übrigen ausgewiesenen Konfigurationspunkte werden zusätzlich geprüft. |
| Geschäftsjahr nach Belegdatum | `Belegdatum` prüft die Konfiguration des Kommando-Prozesses; für einen privaten Mandanten muss die Regel aktiv sein. |
| Inhaberrolle | `Inhaber` zählt aktive Inhaber ohne offene erforderliche Aktionen, sofern der Keycloak-Verwaltungszugang konfiguriert und erreichbar ist. |
| Sicherungszuordnung | `Sicherung` prüft, ob der Mandant in `ARCHIV_MANDANTEN` der Kommando-Umgebung steht. |
| Alarmempfänger | `Alarmempfänger` prüft nur, ob die Empfänger-Konfiguration für den Mandanten im Kommando-Prozess vorhanden und nicht leer ist; der Empfängerwert wird nie ausgegeben. |
| Mail-Kennzahlen | `Mailversand` und `Mailanmeldung` beziehen sich nur auf den Kommando-Prozess. Sie belegen keine Mail-Konfiguration oder Anmeldung des laufenden API-Dienstes. |

Die folgenden Voraussetzungen aus [Go/No-go](./go-no-go-18-12.md) und der
[Go-Checkliste für den privaten Mandanten](./privater-mandant-go.md) kann dieses Kommando
nicht belegen; es weist sie als `NICHT_PRUEFBAR` aus:

| Nicht prüfbar | Separater Nachweis bleibt erforderlich |
|---|---|
| Tatsächliche Sicherungsumgebung, erfolgreicher Sicherungslauf, Vollexport und Inventar | Betriebsnachweis der tatsächlich eingesetzten Sicherung für jeden Mandanten |
| Vollständige Sicherungs-/Restore-Probe und private Mandantenabdeckung | Laufnachweis mit dem freigegebenen Sicherungsstand |
| Alarmzustellung, Überwachung und Alarmreaktion | Zustell- und Betriebsnachweis gemäss den jeweiligen Gates |
| Erfolgreiche Keycloak-Anmeldung, getrennte private Identität und Passkey | Getrennte Anmeldung sowie Einrichtung des vorgesehenen Kontos nachweisen |
| Mandantenisolation in beide Richtungen | Isolationstest mit beiden Mandanten |
| Private SFTP-Zuordnung, sofern private Scans vorgesehen sind | Ohne freigegebenen Zuordnungsweg geschlossen lassen; vor Nutzung separat prüfen |
| Deploy-Stand, interne Readiness, öffentliche Probe, Sicherheitsabnahme, Wechsel und Go-Entscheid | Freigegebene Betriebs- und Entscheidungsnachweise |
| Jahreswechselprüfung mit Eingang im Folgejahr | Erst zum möglichen Zeitpunkt mit synthetischen Daten prüfen; am 18.12.2026 nicht bestanden erklären |

`ARCHIV_MANDANTEN` wird nur aus der Umgebung des Kommando-Prozesses gelesen. Fehlt die Variable,
ist `Sicherung` nicht prüfbar. Selbst wenn sie dort gesetzt ist, muss die tatsächlich verwendete
Liste in der Sicherungsumgebung gesondert bestätigt werden. Keycloak wird nur geprüft, wenn sein
Verwaltungszugang konfiguriert ist. Ein nicht erreichbarer Dienst ist nicht prüfbar.

Die Belegdatum-Regel liest ebenfalls die Konfiguration des Kommando-Prozesses. Damit die Prüfung
für einen privaten Mandanten aussagekräftig ist, muss die Liste `ARCHIV_MANDANT_GESCHAEFTSJAHR_FOLGT_BELEGDATUM`
in dessen Prozessumgebung den Mandantencode enthalten. Ein entsprechender Wert nur in der
API-Umgebung wird vom separaten Kommando-Prozess nicht übernommen.

Auch die Alarmempfänger-Prüfung liest nur die Konfiguration des Kommando-Prozesses. Ein leerer
oder fehlender Empfänger ist `FEHLT`; ein gesetzter Empfänger belegt keine Zustellung. Die
Mailkennzahlen sind pro Prozess gespeichert. Mailversand ist `NICHT_PRUEFBAR`, wenn die
SMTP-Passwortprüfung im Kommando-Prozess nicht aktiviert ist oder dort kein Secret konfiguriert
ist; ein fehlendes Secret im Kommando-Prozess ist kein Nachweis für einen Fehler des laufenden
Dienstes. Mailanmeldung ist immer `NICHT_PRUEFBAR`, weil das Kommando keine SMTP-Anmeldung
auslöst. `NICHT_PRUEFBAR` ersetzt keinen Sicherungs-, Restore-, Alarm- oder Anmeldetest.
