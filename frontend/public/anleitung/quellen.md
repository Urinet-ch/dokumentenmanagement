Die Seite «Quellen» zeigt das Quellenregister und die bisherigen Quellläufe. Inhaber, Treuhänder und Geschäftsstelle können Quellen und Zähler ansehen. Nur der Inhaber darf Quellen pflegen und Läufe starten.

## Quellen und Zähler
Jede Quelle zeigt ihren Code, Typ und Status. Falls ein Lauf vorhanden ist, sehen Sie seine Zähler: gefunden, neu, Dublette nach Prüfsumme, fachliche Dublette, übersprungen und Fehler. Unter «Quellläufe» stehen die bisherigen Läufe mit Laufart, Status, Zählern und Meldungen.

Ein Trockenlauf ermittelt Zähler, ohne Dokumente anzulegen. Ein echter Lauf ist für das passende Importwerkzeug vorgesehen. Starten Sie ihn erst, wenn dieses Werkzeug bereit ist; vor dem Start müssen Sie den Hinweis bestätigen.

Im Privatmandanten sehen Treuhänder nur Quellen, deren abgeschlossene echte Läufe vollständig sichtbaren und freigegebenen Dokumenten zugeordnet sind. Quellen mit Trockenläufen, offenen Läufen oder nicht eindeutig zuordenbaren Zählern und Meldungen bleiben verborgen; nach einem Widerruf können weitere Quellen verschwinden.

Beim Gmail-Import zählen dauerhaft abgelehnte Anhänge zu den Fehlern. Die Laufmeldungen nennen ihre Anzahl und den Grund; prüfen Sie die Nachrichten im Gmail-Label. Bei einem vorübergehenden Lesefehler können Sie einen neuen Lauf starten.

## Quelle pflegen
Nur der Inhaber sieht die Pflegeaktionen. Über «Quelle bearbeiten» können Sie Status, Bemerkung und Konfiguration ändern. Die Konfiguration muss ein gültiges JSON-Objekt sein. Hat sich die Quelle seit dem Laden geändert, laden Sie die Seite neu und prüfen Sie die Angaben erneut.

Die Gmail-Konfiguration lässt sich während eines laufenden Quelllaufs nicht ändern. Wird das Startdatum vorgezogen, sucht der nächste Lauf erneut ab diesem Datum.

«Quelle hinzufügen» legt eine weitere Quelle mit Code, Name, Typ, Konfiguration und Bemerkung an. Der Code muss eindeutig sein.

## Geheimnis speichern
Ein Geheimnis wird nie angezeigt. Die Seite zeigt nur, ob bereits eines gespeichert ist. Wählen Sie «Geheimnis ändern …», geben Sie unter «Geheimnis» einen neuen Wert ein und wählen Sie «Geheimnis speichern», um es verschlüsselt zu ersetzen. «Geheimnisänderung abbrechen» schliesst das Feld ohne zu speichern.

## Häufige Meldungen
- «Für diese Aktion fehlt Ihnen das Recht.»: Nur der Inhaber darf Quellen ändern, Geheimnisse speichern und Läufe starten.
- «Für diese Quelle läuft bereits ein Quelllauf.»: Warten Sie, bis dieser abgeschlossen ist, und versuchen Sie es danach erneut.
- «Die Quelle wurde inzwischen geändert.»: Laden Sie die Seite neu und prüfen Sie den aktuellen Stand, bevor Sie erneut speichern.
