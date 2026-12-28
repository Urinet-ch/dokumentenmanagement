Das «Zugriffsprotokoll» zeigt, wer wann was im Archiv getan hat, zum Beispiel Erfassen, Anzeigen, Herunterladen, Ändern, Bestätigen, Verwerfen und Exportieren, auch verweigerte Zugriffe. Die neuesten Einträge stehen oben. Einträge lassen sich weder ändern noch löschen.

## Einträge suchen
1. Öffnen Sie in der Seitenleiste «Zugriffsprotokoll».
2. Grenzen Sie unter «Filter» die Einträge ein: «Von (Datum)», «Bis (Datum, einschliesslich)», «Kennung», «Dokument-ID» und «Aktion». Alle Angaben sind freiwillig.
3. Wählen Sie «Anzeigen». «Filter zurücksetzen» zeigt wieder alle Einträge.
4. Mit «Zurück» und «Weiter» blättern Sie durch die Einträge.

Die Aktionen «Zugang geändert» und «Zugangsnotfall» zeigen Änderungen und Notfälle beim Zugang.

Jede Abfrage wird selbst als «Anzeigen» im Protokoll festgehalten. Der Eintrag nennt die verwendeten Filterarten und
die Trefferzahl, nicht die Filterwerte. Er erscheint erst bei einer späteren Abfrage.

Jeder Eintrag nennt Zeit, Person mit Rolle, Aktion, die IP und, falls vorhanden, Details. Betrifft er ein Dokument, öffnet «Dokument öffnen» die Dokumentansicht. Die Dokument-ID für den Filter kopieren Sie aus der Adresse der Dokumentansicht.

> **Hinweis:** «Verweigert» heisst, dass jemand etwas versucht hat, was seine Rolle nicht darf. «Sperre im Konflikt» heisst, dass eine Änderung die Aufbewahrung eines Dokuments verkürzt hätte; das Archiv hat die Frist belassen.

## Benutzerverzeichnis
Unter der Liste steht das «Benutzerverzeichnis». Es ordnet jede Kennung des Protokolls einer Person oder einem API-Token zu, mit Name, Rolle und Gültigkeit. Namen und Rollen im Protokoll gelten zur Zeit des Eintrags. Das Verzeichnis wird nur ergänzt: Eine Änderung ist eine neue Zeile.

Verlässt eine Person das Archiv, halten Sie das fest:
1. Wählen Sie bei ihrer letzten Zeile «Austritt erfassen».
2. Bestätigen Sie mit «Austritt bestätigen» oder wählen Sie «Abbrechen».

Die Zuordnung der Kennung bleibt erhalten. Meldet sich die Person wieder an, beginnt eine neue Zeile. Bei API-Tokens gibt es keinen Austritt; ein Token beenden Sie mit dem Widerruf unter [API-Tokens](/verwaltung/api-tokens).

## Häufige Meldungen
- «‹Von› liegt nach ‹Bis›. Bitte wählen Sie einen gültigen Zeitraum.»
- «Die Dokument-ID ist ungültig.»: Kopieren Sie die ID aus der Adresse der Dokumentansicht.
- «Keine Einträge für diese Filter.»: Erweitern Sie den Zeitraum oder setzen Sie die Filter zurück.
- «Der Austritt ist schon erfasst.»: Die Seite zeigt jetzt den aktuellen Stand.
