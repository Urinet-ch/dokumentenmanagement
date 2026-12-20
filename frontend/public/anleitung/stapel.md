Der Scan-Eingang folgt später und ist beim Start noch nicht in Gebrauch.

Die Seite «Stapel» zeigt Stapel, die im Scan-Eingang eingetroffen sind. Inhaberinnen und Inhaber sowie die Geschäftsstelle können sie einsehen. Treuhänder können sie nur lesen; im Privatmandanten benötigen sie für alle zugeordneten Dokumente eine aktive Jahresfreigabe. Wählen Sie einen Stapel, um das Stapelprotokoll, die Seitenbilanz und die Vorschau der Originalseiten zu öffnen.

## Stapelprotokoll

Das Protokoll nennt Empfangszeit, Profil, Prüfsumme, Seitenzahl, Seitenbilanz, Status und Meldungen. Bei jeder Seite sehen Sie den Typ und, falls bereits getrennte Dokumente daraus entstanden sind, den Verweis und die Position im Dokument. Inhalte und Dateinamen stehen nicht im Stapelprotokoll.

Mit «Stapelprotokoll als JSON herunterladen» speichern Sie das angezeigte Protokoll als `stapelprotokoll.json`. Dafür genügt die Anmeldung in der Web-App mit einem berechtigten Benutzerkonto; ein API-Token oder ein kopiertes Sitzungstoken ist nicht nötig.

Die Seitenvorschau wird als PNG mit höchstens 24 MiB bereitgestellt. Kann sie wegen dieser Grenze oder aus einem anderen Grund nicht geladen werden, erscheint «Die Seitenvorschau konnte nicht geladen werden.» Das Stapel-Original bleibt erhalten.

Seiten mit dem Hinweis «Knapp leer» wurden als leer erkannt, enthalten aber noch messbare Bildpunkte. Bei der normalen Trennung bleiben sie im Stapel-Original erhalten und werden nicht in ein Dokument übernommen. Bei «Als ein Dokument übernehmen» werden dagegen alle Originalseiten übernommen, auch knapp leere Seiten.

Eine Seite mit Trennblatt-Code und zusätzlichem Seiteninhalt wird als Inhaltsseite übernommen. Auch invertiert gescannte Trennblätter (weisse Schrift auf dunklem Grund) gelten als Inhalt und trennen den Stapel nicht. Das Stapelprotokoll zeigt bei erkanntem Code eine Meldung; prüfen Sie dort die Seitenfolge und die Dokumentgrenzen.

Im Privatmandanten können Treuhänder eine Originalseite nur ansehen, wenn sie einem sichtbaren Dokument mit aktueller Jahresfreigabe zugeordnet ist. Nicht zugeordnete Seiten bleiben gesperrt; nach einem Widerruf ist die Vorschau nicht mehr verfügbar.

## Angehaltene Stapel

Ein angehaltener Stapel konnte nicht sicher getrennt werden. Inhaberinnen und Inhaber sowie die Geschäftsstelle können «Neu analysieren» oder «Als ein Dokument übernehmen» wählen. Beide Aktionen starten einen Auftrag; die Seite zeigt nach dem Laden den aktualisierten Status und das neue Protokoll. Die Übernahme als ein Dokument enthält alle Originalseiten.

Der Eingangskorb weist auf angehaltene Stapel hin. Im Dokument führt der Stapelverweis zurück zum zugehörigen Protokoll, sofern Sie den Stapel einsehen dürfen.

## Häufige Meldungen

- «Es sind keine Stapel vorhanden.» Im gewählten Mandanten ist noch kein Stapel eingetroffen.
- «Die Seitenvorschau konnte nicht geladen werden.» Laden Sie die Seite neu oder versuchen Sie es später erneut.
