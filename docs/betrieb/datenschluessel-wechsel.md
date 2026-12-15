# Datenschlüssel wechseln

Der Wechsel betrifft verschlüsselte Zugänge in allen vorhandenen Mandantenschemas. Er verändert keine archivierten
Dateien. Ein Chiffrat ohne Kennung gehört zur Schlüsselversion 1. Neue Chiffrate tragen die Version des aktuellen
Schlüssels; der vorherige Schlüssel dient ausschliesslich zum Lesen.

**Voraussetzung:** Vor einem Deploy dieses Stands muss der
[Workflow-Patch](datenschluessel-wechsel-workflow.diff) für die zweite Secret-Datei übernommen werden.
Die Bereitstellung und der Wechsel erfolgen nicht durch diesen Auftrag.

## Format

Für den Deploy `Version:Base64` verwenden: Die Version besteht aus einer bis zehn ASCII-Ziffern und liegt zwischen
1 und 2147483647; führende Nullen sind erlaubt. Ohne Präfix gilt Version 1. Der Schlüssel besteht aus Standard-Base64
für genau 32 Bytes mit abschliessendem Padding. Gross- und Kleinschreibung sind bedeutsam und dürfen nicht verändert
werden. Umgebender Leerraum und Leerraum unmittelbar nach dem Doppelpunkt werden entfernt; Leerraum innerhalb der
Version oder des Base64-Werts, mehrere Doppelpunkte und eine leere Version sind ungültig.

Die App akzeptiert darüber hinaus auch Versionen mit mehr als zehn Ziffern durch führende Nullen, ein führendes Pluszeichen,
andere von Java erkannte Dezimalziffern sowie Base64 ohne abschliessendes Padding. Der Deploy lehnt diese Schreibweisen
ab; sie sind deshalb nicht zu verwenden. Eine leere oder nur aus Leerraum bestehende Secret-Datei gilt in der App als
fehlend; ein nicht leerer, nur aus Leerraum bestehender Deploy-Wert wird hingegen abgelehnt.

## Vorbereitung

1. Eine vollständige Sicherung erstellen und ihre Wiederherstellbarkeit prüfen. Den bisherigen Schlüssel mit seiner
   Version sicher aufbewahren; auch ältere Sicherungen benötigen den zugehörigen Schlüssel.
2. Ein Wartungsfenster wählen. Während des Wechsels dürfen keine älteren Instanzen oder anderen Schreiber mit alter
   Schlüsselkonfiguration Zugänge anlegen oder ändern. Das gilt auch für Mandanten in Provisionierung oder Abbau.
3. Einen neuen, unabhängigen Schlüssel aus 32 kryptografisch zufälligen Bytes erzeugen und sicher verwahren. Werte nie
   in Argumente, Umgebungsvariablen, Protokolle oder das Repository schreiben.
4. Jeder Schlüssel erhält eine positive, bisher nicht für einen anderen Schlüssel verwendete ganzzahlige Version.
   Die Secret-Datei enthält `Version:Base64` als eine Zeile. Der bisherige Inhalt ohne Präfix bedeutet Version 1.
   Aktuelle und vorherige Version müssen verschieden sein.

## Durchführung

1. Die bisherige Secret-Datei als `archiv_data_key_vorher` und den neuen Schlüssel als `archiv_data_key`
   bereitstellen. Beide Werte müssen in Produktion aus Secret-Dateien stammen. Konfiguration und neue Anwendung
   gemäss freigegebenem Deploy-Verfahren bereitstellen, bevor Zugänge geschrieben werden.
2. Im kurzlebigen Dienst `migration` über das freigegebene Admin-Verfahren
   `archiv datenschluessel neu-verschluesseln` ausführen. Ohne Option ist es ein Trockenlauf: Es prüft alle Zugänge
   und meldet nur Anzahlen. Ein Fehler oder ein fehlendes Mandantenschema bricht den Lauf ab.
3. Nach erfolgreicher Prüfung `archiv datenschluessel neu-verschluesseln --ausfuehren` aufrufen. Je Mandant werden
   alle Änderungen gemeinsam bestätigt oder zurückgenommen. Bereits abgeschlossene Mandanten bleiben bei einem
   späteren Fehler erhalten; nach Behebung kann das Kommando erneut gestartet werden.
4. Trockenlauf wiederholen. Erst wenn er erfolgreich endet und «zu ändern» null ist, den vorherigen Schlüssel aus der
   laufenden Konfiguration entfernen. Den Schlüssel für Sicherungen weiterhin sicher aufbewahren.

## Rückweg

Solange beide Schlüssel verfügbar sind, kann die Rotation mit vertauschten aktuellen und vorherigen Secret-Dateien
und dem gleichen Kommando zurückgeführt werden. Zuerst Trockenlauf, dann Ausführung und abschliessend erneut
Trockenlauf. Version und Schlüssel bleiben dabei jeweils zusammen.

Diese Rückrotation funktioniert nur mit einer schlüsselbewussten Anwendung und beiden Schlüsselversionen; sie ist
kein Image-Rollback. Ein älteres Anwendungsimage kennt das neue Chiffratformat nicht, auch nicht bei Version 1.
Ein Image-Rollback allein stellt die Lesbarkeit deshalb nicht wieder her. Für die Rückkehr auf ein solches Image ist
die vor dem Wechsel erstellte Sicherung samt zugehörigem Schlüssel wiederherzustellen; spätere Änderungen würden
dabei verloren gehen. Vor einem Imagewechsel den Rückweg und das Wartungsfenster ausdrücklich berücksichtigen.
Für den geplanten Stufe-B-Wechsel am 17./18.12. ist keine Datenschlüsselrotation vorgesehen; siehe
[Rückweg beim Wechsel](./rueckweg-wechsel.md).
