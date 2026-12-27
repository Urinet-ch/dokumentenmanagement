Unter «API-Tokens» stehen die Zugänge, mit denen Programme ohne Anmeldung das Archiv nutzen. Die Seite zeigt je Token Name, Scope, Halter, Erstellung, letzte Nutzung, Ablaufdatum und Status «Aktiv», «Abgelaufen» oder «Widerrufen».

## Passkey für die Ausstellung
Für die Ausstellung ist eine frische Bestätigung mit Passkey erforderlich (Passwort und Code aus der Authenticator-App genügen
dafür nicht). Richten Sie darum vor der ersten Ausstellung einen Passkey ein:

1. Oben rechts mit Ihrem Namen «Mein Konto» öffnen und unter «Anmeldung und Sicherheit» «Passkeys verwalten» wählen (oder im
   Ausstellen-Dialog den Link «Passkey in der Kontoverwaltung einrichten»).
2. In der Kontoverwaltung unter «Passwortlos» «Passkey einrichten» wählen; falls verlangt, zuerst mit Passwort und Code bestätigen.
3. Dem Passkey einen Namen geben und mit Fingerabdruck, Gesicht oder PIN des Geräts bestätigen.

Wählen Sie danach im Ausstellen-Dialog «Lese-Token ausstellen» beziehungsweise «Generator-Token ausstellen». Fehlt eine Passkey-Bestätigung der letzten fünf Minuten, leitet das Archiv
zur Anmeldeseite, die nur den Passkey verlangt; danach öffnet sich der Dialog mit Ihren Angaben erneut, und Sie wählen die Schaltfläche
nochmals. Ohne eingerichteten Passkey meldet die Anmeldeseite, dass die Einrichtung der Zugangsdaten erforderlich ist; kehren
Sie dann ins Archiv zurück und richten Sie zuerst den Passkey ein. Dasselbe gilt für jede Änderung des Ablaufdatums (Verlängern, Verkürzen,
Entfernen): Nach der Passkey-Bestätigung öffnet sich die Änderung mit dem gewählten Datum erneut; dann nochmals speichern.
Anzeigen und Widerrufen benötigen keinen Passkey.

## Lese-Token ausstellen
1. «API-Token ausstellen» wählen, unter «Art des Tokens» «Lese-Token» lassen und einen Namen eingeben.
2. Ein Ablaufdatum von heute bis höchstens ein Jahr in der Zukunft wählen. Der gewählte Tag gilt einschliesslich.
3. Den angezeigten Umfang prüfen und ausdrücklich bestätigen. Anschliessend «Lese-Token ausstellen» wählen.
4. Das Geheimnis sicher aufbewahren. Es wird nur jetzt angezeigt; nach dem Schliessen kann es nicht erneut angezeigt werden.

Der angemeldete Inhaber ist der Halter. Im Tailnet kann ein Lese-Token Dokumente mit derselben Sicht wie der Inhaber
lesen. Dazu gehören auch «Personal»-Dokumente und der Eingangskorb. Verworfene Dokumente gelten als nicht vorhanden.
Das Token kann keine Änderungen vornehmen und keine Tokens verwalten. Für Kontakte gibt es nur eine eingeschränkte
Suche nach aktiven Kontakten. Ausstellen, Verlängern und Widerrufen werden ohne Geheimnis protokolliert.

## Generator-Token ausstellen
Ein Generator-Token braucht ein Programm, das fertige Dokumente mit Metadaten ins Archiv einliefert, zum Beispiel ein Rechnungsgenerator.
1. «API-Token ausstellen» wählen, unter «Art des Tokens» «Generator-Token» wählen und einen Namen eingeben.
2. Optional ein Ablaufdatum von heute bis höchstens fünf Jahre in der Zukunft wählen. Der gewählte Tag gilt einschliesslich; ohne Datum gilt das Token bis zum Widerruf.
3. Den Umfang «Dokumente einliefern» prüfen und ausdrücklich bestätigen. Anschliessend «Generator-Token ausstellen» wählen.
4. Das Geheimnis sicher aufbewahren. Es wird nur jetzt angezeigt; nach dem Schliessen kann es nicht erneut angezeigt werden.

Ein Generator-Token liest keine Dokumente und verwaltet keine Tokens. Ausstellen, Ablaufänderung und Widerruf werden ohne Geheimnis protokolliert. Tokens für den Drive-Import (Scope «import») bietet die Seite nicht an.

## Webseiten-Schlüssel
Für eine Webseite gibt es getrennte Schlüssel zum Lesen und zur Erfassung. Die Person, die WordPress verwaltet, trägt sie in den Plugin-Einstellungen ein; angezeigt werden sie dort später nicht mehr. Leere Schlüsselfelder behalten den bisherigen Wert.
Zum Speichern der Plugin-Einstellungen muss JavaScript im Browser aktiviert sein.

Das Plugin darf erst eingesetzt werden, wenn der Änderungs-Feed zur sofortigen Aktualisierung zurückgezogener Dokumente eingerichtet und geprüft ist. Wenden Sie sich dafür an den Betrieb.

## Ablaufdatum setzen
1. Öffnen Sie beim Token «Aktionen» und wählen Sie «Ablaufdatum ändern».
2. Wählen Sie unter «Gültig bis einschliesslich» ein Datum, frühestens heute und höchstens fünf Jahre in der Zukunft; bei Lese-Tokens höchstens ein Jahr.
3. Wählen Sie «Ablaufdatum speichern». Bei Generator- und Import-Tokens kann das Ablaufdatum entfernt werden; bei Lese-Tokens ist es Pflicht.

Ein abgelaufenes Token lässt sich nicht verlängern. Widerrufen Sie es und stellen Sie ein neues Token aus.

## Token widerrufen
1. Öffnen Sie beim Token «Aktionen» und wählen Sie «Token widerrufen».
2. Bestätigen Sie die Frage mit «Widerruf bestätigen» oder wählen Sie «Abbrechen».

Ein widerrufenes Token kann kein Programm mehr verwenden. Das lässt sich nicht rückgängig machen.

> **Achtung:** Ist ein Token verloren gegangen oder in falsche Hände geraten, widerrufen Sie es sofort. Ein Token geben Sie nur über einen sicheren Weg weiter, zum Beispiel einen Passwort-Manager, nie per E-Mail oder Chat.

## Hinweise bei einem Token
- «Dieses Token hat kein Ablaufdatum und wurde seit mindestens einem Jahr nicht genutzt.»: Prüfen Sie, ob ein Programm es noch braucht. Sonst widerrufen Sie es.
- «Dieses Token ist abgelaufen und lässt sich nicht verlängern.»: Widerrufen Sie es und stellen Sie ein neues Token aus.
- «Das API-Token ist nicht mehr vorhanden. Die Liste wurde neu geladen.»: Die Liste zeigt jetzt den aktuellen Stand.
