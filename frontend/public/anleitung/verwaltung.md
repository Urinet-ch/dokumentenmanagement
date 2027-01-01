In der Gruppe «Verwaltung» der Seitenleiste richten Sie das Archiv für Ihren Mandanten ein und behalten den Überblick, wer was im Archiv getan hat. Die meisten Änderungen gelten nur für Ihren Mandanten. «Zugang» ist eine Ausnahme: Diese Einstellung wirkt auf alle Mandanten und ist dem Inhaber des Betreiber-Mandanten vorbehalten.

Die folgenden Teile beschreiben die Seiten der Verwaltung, die Ihre Rolle nutzen darf.

Unter «Einstellungen» sehen Sie die Einstellungen Ihres Mandanten nach Gruppen. Zu jedem Eintrag zeigt die Seite den
aktuellen Wert, den Standard sowie vorhandene Grenzen und Hinweise zur Wirksamkeit. Die Beschreibung öffnen Sie
über das Info-Symbol neben dem Namen. Sie können einen neuen Wert
eingeben, eine einzelne Einstellung oder eine ganze Gruppe auf Standard setzen und mit «Änderungen prüfen» die Auswirkungen ansehen. Anschliessend
speichern Sie die Änderungen; bei Rücksetzungen und folgenreichen Änderungen verlangt das Archiv eine Bestätigung
und gegebenenfalls eine erneute Anmeldung. Wechseln Sie zu «Verlauf der Einstellungen», um zwei Versionen zu vergleichen;
Kennungen werden dabei ohne Werte angezeigt. Mit «Frühere Version vormerken» übernehmen Sie deren Einstellungen
als Entwurf. Prüfen und bestätigen Sie die Auswirkungen, bevor Sie sie speichern.

Der Bereich «Zugang» steht dem Inhaber des Betreiber-Mandanten zur Verfügung. Dort sehen Sie den globalen Zustand
«Nur über das Tailnet erreichbar» und können ihn sowie die Ausnahme für die Webseiten-Schnittstelle ändern.

Im Bereich «E-Mail-Eingang» pflegen Inhaberinnen und Inhaber die zugelassenen Absender für das Sammelpostfach.

Im Reiter «Steuerkategorien» pflegen Sie als Inhaberin oder Inhaber den Kategorienkatalog und den separaten
Steuerschalter dieses Mandanten. Jede Änderung wird als neue Konfigurationsversion gespeichert. Vergeben Sie je
Kategorie einen stabilen Code, Namen, Geltungsbereich, Status, Reihenfolge und die Mindest-Vertraulichkeit.
Private Kategorien sind im Firmenmandanten nicht zulässig. Kategorien, die als besonders schützenswert markiert
sind, bleiben bis zur Umsetzung des Schutzes in Aufgabe 33.3 gesperrt. Eine neu gesetzte Schutzmarkierung kann
vor dem Speichern zurückgenommen werden; nach dem Speichern lässt sie sich nicht mehr entfernen oder entsperren.
Der Steuerschalter kann nur mit mindestens einer freigegebenen aktiven Kategorie eingeschaltet werden.
Deaktivieren Sie nicht mehr benötigte Kategorien, statt sie zu entfernen.

Unter «Stapelverarbeitung» legen Sie die Leerseiten-Schwelle zwischen 0.1 und 3 Prozent fest; der Standard ist
0.5 Prozent. Die Einstellung wirkt, sobald die Stapelverarbeitung verfügbar ist.

Unter «Benutzer» sehen Sie die Benutzer Ihres Mandanten als Karten. Über die Suche finden Sie einen Benutzer nach
Name, Benutzername oder E-Mail; mit «Nächste Seite» und «Vorherige Seite» wechseln Sie die Ergebnisse. Öffnen Sie
einen Benutzer, um Status, Anmeldeverfahren und seine Rechte zu sehen. Bei einem Rollenkonflikt ist die
Rechte-Übersicht nicht verfügbar.

Auf derselben Seite verwalten Sie unter «Freigaben für den Treuhänder» den Zugriff auf Steuerjahre. Wählen Sie beim
aktiven Treuhänder ein Steuerjahr und erteilen oder widerrufen Sie die Freigabe. Die Rückfrage nennt die Person,
das Jahr und die Folgen. Die Karte zeigt aktive Freigaben mit Steuerjahr und Zeitpunkt. Sie können jede davon direkt
am Jahr widerrufen. Aktive Freigaben bleiben auch dann sichtbar, wenn eine Person nicht mehr als Treuhänder geführt
wird; bei unbekannten Personen steht «Nicht mehr zugeordnete Person». Eine Einladung, die noch nicht angenommen
wurde, erscheint ohne Freigabemöglichkeit; die Freigabe ist nach der ersten Anmeldung möglich. Bei einem gesperrten
oder deaktivierten Treuhänder können Sie neue Freigaben nicht erteilen, bestehende aber widerrufen.

Bei offenen Einladungen zeigen Liste und Detail «Letzter Einladungsversand» sowie das gespeicherte Ablaufdatum und
den Status «Abgelaufen» oder «Nicht abgelaufen». Das Ablaufdatum wird aus der beim Versand verwendeten Gültigkeit
berechnet und nur nach erfolgreichem Versand gespeichert. Bei älteren Einladungen ohne gespeicherte Ablaufgrenze
steht «Ablauf nicht bekannt»; weder das Versanddatum noch die aktuelle Konfiguration ersetzen diese Information.
Ein fehlgeschlagener Versand ändert den zuvor gespeicherten Ablauf nicht.

Auf der Benutzerseite finden Sie auch offene Anträge und die Rechte je Rolle. Die Rechte sind in Gruppen geordnet;
Hinweise erläutern Einschränkungen. API-Tokens und Webseiten-Schlüssel bleiben beim Sperren oder Deaktivieren eines
Benutzers gültig. API-Tokens verwalten Sie auf der separaten Seite «API-Tokens».

Als Inhaberin oder Inhaber können Sie Benutzer einladen und auf der Detailseite Angaben ändern, den Zugang verwalten,
Rollen ändern und Benutzer löschen. Eine Einladung verschickt Keycloak per E-Mail; das Archiv zeigt weder Passwort noch
Einladungslink. Falls Ihre Sitzung für eine Änderung nicht mehr frisch genug ist, fragt das Archiv erneut nach Ihrer
Anmeldung. Sperren, Entsperren, Deaktivieren, Reaktivieren, Zugang zurücksetzen und Rollenänderungen sendet das Archiv
danach genau einmal selbst, sofern sich der Benutzer in der Zwischenzeit nicht geändert hat. Beim Löschen und bei
Änderungen der Benutzerangaben müssen Sie Ihre Eingaben nach der Anmeldung neu erfassen. Beim Einladen bleiben
Benutzername, E-Mail, Vorname, Nachname und Rolle ausnahmsweise höchstens zehn Minuten im Tab-Speicher erhalten, damit
Sie die Angaben nach der erneuten Anmeldung prüfen und die Einladung nochmals senden können. Die Angaben werden beim
Abmelden, bei abgelaufener Sitzung oder abgebrochenem Anmelderückruf gelöscht. Verlangt eine Aktion
eine ausdrückliche Bestätigung, die die Benutzerverwaltung nicht vorsieht, führt das Archiv sie nicht aus und nennt die
Auswirkung. Nach einer Änderung sehen Sie eine Bestätigung oder bei Vorgängen mit
Vier-Augen-Freigabe einen offenen Antrag.

Zum Einladen öffnen Sie «Benutzer» und füllen unter «Benutzer einladen» Benutzername, E-Mail-Adresse, Vorname,
Nachname und Rolle aus. Wählen Sie «Einladung senden». Die eingeladene Person richtet ihr Passwort und die
Zwei-Faktor-Anmeldung selbst ein. Eine Inhaberrolle kann die Bestätigung durch eine zweite Person benötigen; erst danach
geht die Einladung per E-Mail hinaus.

Auf der Benutzerseite und in der Liste sehen Sie, ob ein Benutzer einen Passkey eingerichtet hat, und wie viele; Gerätenamen oder
andere Gerätedaten sehen Sie nicht. In der Liste filtern Sie nach «Mit Passkey» und «Ohne Passkey». «Zugang zurücksetzen» und
«Reaktivieren» beenden alle Sitzungen, widerrufen die PWA-Einwilligung und entfernen alle bisherigen Anmeldewege: Passwort,
Einmalcode, Passkeys und die Google-Verknüpfung. Danach erhält die Person eine neue Einladung und richtet den Zugang neu ein. Das Zugriffsprotokoll
nennt nur die Zahl der entfernten Passkeys.
Schlägt ein Teilschritt von «Zugang zurücksetzen» fehl, bleibt das Konto gesperrt. Führen Sie die Aktion direkt erneut aus,
ohne das Konto vorher zu entsperren. Wiederholen Sie das Vorgehen bis zum erfolgreichen Abschluss; erst dann gilt der Zugang
als erneuert. Bereits versandte, noch gültige Einladungslinks werden dabei nicht widerrufen und bleiben bis zu ihrem Ablauf
gültig.

Sperren, Deaktivieren und Rollenänderungen verlangen eine Bestätigung vor dem Ausführen. Beim Löschen zeigt das Archiv
zuerst die Zahl der zugehörigen Dokumente und Protokolleinträge. Sie müssen den Benutzernamen exakt eingeben und einen
Grund auswählen. Protokolleinträge und dokumentierte Verweise bleiben erhalten.

Ein Benutzer kann nur gelöscht werden, wenn sein Zugang deaktiviert ist, die für das Archiv geltende Löschfrist
abgelaufen ist (standardmässig 30 Tage) und ihm genau eine Archiv-Rolle zugewiesen ist. Bei einem Rollenkonflikt
weisen Sie zuerst eine eindeutige Rolle zu. Sie können weder Ihr eigenes Konto noch den letzten aktiven Inhaber löschen.
