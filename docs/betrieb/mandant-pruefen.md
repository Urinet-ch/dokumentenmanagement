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
Produktionsüberwachung. Der Worker kann Tagesmanifeste auch ohne Beleg-Upload beim Start und
täglich erzeugen. Der Prüfpunkt `Bucket-Inhalt` zählt alle Objektversionen und Löschmarker
unabhängig vom Präfix; ein Manifest unter `manifest/` lässt ihn daher ebenfalls `FEHLT` melden.
Das Kommando unterscheidet Manifestobjekte nicht von Belegdateien unter `eingang/` oder `archiv/`.
Auf der laufenden Stufe B kann `Bucket-Inhalt` somit schon vor dem ersten Beleg `FEHLT` melden;
dies ist kein Beleg dafür, dass ein Dokument hochgeladen wurde. `Dokumente` und `Bucket-Inhalt`
bleiben einmalige Prüfungen und dürfen nicht als laufendes Go-Kriterium gelesen werden.

## Erwartung direkt nach der Anlage

Nach einer erfolgreichen Anlage müssen `Mandant`, `Registerzuordnung`, `Schema`, `Dokumente`,
`Bucket`, `Bucket-Inhalt`, `Bucket-Versionierung`, `Bucket-Object-Lock`, `Bucket-Policy`,
`Konfiguration`, `Seed`, `Dokumentarten`, `Klassifikationen`, `Regeln` und `KI-Freigabe` `OK`
sein. `Dokumente` und `Bucket-Inhalt` bestätigen dabei den leeren Startbestand; diese Aussage
gilt nur vor dem Start des Workers beziehungsweise bevor dieser Tagesmanifeste abgelegt hat.
Nach Manifest-Erzeugung kann `Bucket-Inhalt` wegen der Manifestobjekte `FEHLT` melden, obwohl
keine Belegdatei vorhanden ist.

`Seed` vergleicht die Felder `arten` (ohne `qrReferenzMuster`), `klassifikationen`, `regeln`,
`kiTexte` (ohne `kiFreigegeben`), `dateinamenRegeln` und `steuer` der ersten Konfigurationsversion mit Quelle
`SEED` mit dem Seed im Kommando-Image. Entwicklungs- und Produktionslauf verwenden dafür denselben
Klassenpfad-Seed. Die KI-Freigabe stammt nie aus dem Seed, sondern aus `ki_texte` (Spec 05,
Req 6.6 und 8.4): Nach der Anlage ist nur `urinet` freigegeben (Gate 0), alle anderen Mandanten
nicht. `KI-Freigabe` prüft genau diesen Stand. Daher müssen `Seed` und `KI-Freigabe` unmittelbar
nach der Anlage `OK` sein.

Beim privaten Mandanten müssen zusätzlich `Mandantenart`, `Steuerkategorien`,
`Schutzkategorien` und `Belegdatum` `OK` sein. `Belegdatum` setzt voraus, dass die Liste
`ARCHIV_MANDANT_GESCHAEFTSJAHR_FOLGT_BELEGDATUM` im Kommando-Prozess den privaten Mandanten
enthält. `Alarmempfänger` muss ebenfalls `OK` sein; die Konfiguration belegt jedoch keine
Zustellung. Ein `FEHLT` bei einem dieser erwarteten Punkte verhindert Exit 0 und muss vor dem
Go geklärt werden.

## Nicht prüfbare Punkte

Die folgenden Punkte dürfen `NICHT_PRUEFBAR` sein, weil das Kommando den Nachweis nicht selbst
ausführt: `Sicherungsbetrieb`, `Restore-Probe`, `Alarmzustellung`, `Keycloak-Anmeldung`,
`Mandantenisolation` und `Betriebsfreigaben`. Beim privaten Mandanten kommen `Private
Scan-Zuordnung` und `Jahreswechseltest` hinzu. Dazu bleibt jeweils der separate Nachweis aus
der Go-Checkliste erforderlich.

Abhängig von der Kommando-Umgebung können auch `Sicherung` (Liste fehlt), `Inhaber`
(Verwaltungszugang fehlt oder ist nicht erreichbar) und `Mailversand` (SMTP-Prüfung ist nicht
aktiviert oder die Kennzahl fehlt beziehungsweise ist null) `NICHT_PRUEFBAR` sein.
`Mailanmeldung` ist immer `NICHT_PRUEFBAR`. Ist die Sicherungsliste gesetzt, aber der Mandant
fehlt darin, ist `Sicherung` `FEHLT`. Ist der Identitätsdienst erreichbar, aber es gibt keinen
aktiven Inhaber, ist `Inhaber` `FEHLT`. Ein von null und eins abweichender Mailversand-Messwert
ist `FEHLT`. Diese Status ersetzen keine Betriebsnachweise; bei einem Go-Lauf sind die für den
konkreten Betrieb vorgesehenen Konfigurations- und Nachweiseinstellungen zu verwenden.

## Go-Prüfumfang

| Voraussetzung | Ergebnis des Kommandos |
|---|---|
| Aktiver Registereintrag, Schema-/Bucket-Zuordnung und vorhandenes Schema | `Mandant`, `Registerzuordnung`, `Schema` |
| Leerer Startbestand (nur vor Start der Manifest-Erzeugung) | `Dokumente` muss null Dokumente und `Bucket-Inhalt` null aktuelle/frühere Versionen und Löschmarker melden; andernfalls `FEHLT`. Der Bucket-Prüfpunkt unterscheidet Manifestobjekte unter `manifest/` nicht von Belegdateien und ist nach deren Erzeugung kein Inhaltsnachweis. |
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
