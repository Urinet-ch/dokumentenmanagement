# Sicherung und Überwachung mehrerer Mandanten

Die tägliche Sicherung und Restore-Probe müssen dieselbe Menge aktiver
Mandanten verarbeiten. Für den vorgesehenen Betrieb mit `urinet` und
`fabian-aschwanden` gilt die Konfiguration in diesem Dokument; sie enthält
keine Schlüssel oder Empfängeradressen.

## Mandantenliste

`ARCHIV_MANDANTEN` ist eine durch Leerzeichen getrennte Liste von
Mandantencodes, keine Komma-Liste. Für beide Mandanten lautet der Wert:

```text
urinet fabian-aschwanden
```

Die Sicherung vergleicht die Liste mit den aktiven Mandantenschemas in der
Datenbank und bricht bei Abweichungen ab. Jeder Mandant erhält eigene
Inventar- und Bucket-Artefakte sowie eine eigene Zuwachskette. Buckets werden
aus dem konfigurierten Präfix und dem Mandantencode gebildet. Vor einer
Mandantenlöschung ist der geregelte Abbau des Mandanten abzuschliessen; erst
danach darf sein Code aus der Sicherungsliste entfernt werden. Frühere
Sicherungsläufe bleiben unverändert. Eine spätere Wiederaufnahme beginnt für
diesen Mandanten mit einem Vollexport und ändert die Kette des anderen
Mandanten nicht.

Die Restore-Probe prüft, dass alle aktiven Mandanten im Sicherungsindex
vorkommen. Für jeden Mandanten werden die eigenen Artefakte und Wissenszähler
verwendet; ein fehlendes Inventar oder Bucket verhindert die Probe, bevor auf
die Probe-Buckets zugegriffen wird.

Für die Verschlüsselung der Sicherung bleiben die beiden bestehenden
laufweiten Empfänger `ARCHIV_AGE_EMPFAENGER_SICHERUNG` und
`ARCHIV_AGE_EMPFAENGER_PROBE` massgeblich. Beide müssen verschieden und
gültige öffentliche Empfänger sein. Pro Mandant getrennt sind Buckets,
Inventare und Bucket-Artefakte; der age-Empfänger wird nicht pro Mandant
aufgeteilt.

Weitere Pflichtvariablen und ihre Prüfung sind in der
[`Sicherungsanleitung`](../../deploy/backup/README.md) dokumentiert. Der erste
Lauf eines neuen Mandanten beginnt automatisch mit einem Vollexport.

## Alarm-Empfänger

Die API liest optionale Empfänger mandantenspezifisch aus:

| GitHub-Variable | API-Eigenschaft |
| --- | --- |
| `ARCHIV_ALARM_EMPFAENGER_URINET` | `archiv.benachrichtigung.empfaenger.urinet` |
| `ARCHIV_ALARM_EMPFAENGER_FABIAN_ASCHWANDEN` | `archiv.benachrichtigung.empfaenger.fabian-aschwanden` |

Empfängeradressen werden als GitHub-Variablen gepflegt, nicht als Secret. Ein
leerer Wert bedeutet, dass der Alarm nur protokolliert und keine Mail versandt
wird. Das Deploy-Skript akzeptiert pro Mandant nur eine einzelne
E-Mail-Adresse und schreibt beide Variablen in die Bundle-Umgebung; die
Ausgabe enthält die Adressen nicht.

Der Workflow muss die private Mandantenvariable in beiden Schritten führen:
in der Log-Maskierung und in der API-Umgebung des Bundles. Die Änderung ist
als Patch unter
[`sicherung-mandant2-workflow.diff`](sicherung-mandant2-workflow.diff)
beigefügt. Sie darf nur nach Prüfung und Übernahme durch die zuständige Person
in den geschützten Workflow gelangen.

Die bestehende Überwachungsvariable `ARCHIV_UEBERWACHUNG_SICHERUNG_AKTIV`
bleibt davon unabhängig. Sie schaltet die Sicherungsüberwachung für die
Anwendung ein oder aus und ersetzt weder die Mandantenliste noch die
Empfängerzuordnung. Geschäftsjahresregeln werden separat über die dafür
vorgesehene Mandantenkonfiguration gepflegt.

## Abgleich und Prüfungen

Das Spiegel-Skript im separaten Infra-Repository wurde nur lesend verglichen
und nicht geändert. Es weicht vom Skript dieses Repositories ab; die
zuständige Person muss beide Fassungen abgleichen und die freigegebene
Änderung separat übernehmen. Der Hinweis «Abgleich Sicherungsskript» ist
offen; die Infra-Kopie wurde nicht geändert. Änderungen daran sind nicht Teil
dieses Repository-Auftrags.

Die Zwei-Mandanten-Testfälle verwenden Test-Doubles und lokale Fixtures; sie
starten keine echten Dienste. Sie prüfen getrennte Inventare und
Zuwachsketten, die Unabhängigkeit beim Entfernen und Wiederaufnehmen eines
Mandanten sowie die mandantenspezifische Alarmzuordnung. Eine
Datenbankschema-Änderung ist dafür nicht nötig; Changeset 221 wird deshalb
nicht angelegt.
