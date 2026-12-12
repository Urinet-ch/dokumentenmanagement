# language: de
# Browser-Rauchtest der Anmeldung, Erfassung, Suche und Abmeldung gegen Dev Services. Alle Inhalte sind synthetisch.
@spec-01 @browser @rauchtest
Funktionalität: Go-live-Rauchtest in der PWA

  Szenario: Die Anmeldung führt zum sichtbaren leeren Eingangskorb
    Angenommen ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich im Menü «Eingangskorb» wähle
    Dann ist der Eingangskorb leer

  Szenario: Anmelden, Dokument erfassen, suchen und abmelden
    Angenommen Keycloak kennt mich als «inhaber» im Mandanten «urinet»
    Wenn ich die Seite «/eingangskorb» öffne
    Und ich mich anmelde
    Dann sehe ich «Test inhaber» und «urinet» in der Kopfzeile
    Wenn ich im Menü «Eingangskorb» wähle
    Dann bin ich auf der Seite «/eingangskorb»

    Wenn ich im Menü «Erfassen» wähle
    Und ich die Dateien «rauchtest-pwa.pdf» auswähle
    Und ich hochlade
    Dann hat das Archiv einen Upload mit «rauchtest-pwa.pdf» ohne «zusammenfassen» erhalten
    Und hat das Archiv daraus je Datei ein Dokument angelegt
    Wenn das Archiv übernimmt «rauchtest-pwa.pdf» als Eingangskorb-Dokument «Rauchtest-Beleg» mit synthetischem Vorschlag
    Und ich im Menü «Eingangskorb» wähle
    Dann sehe ich den echten Eingangskorb-Eintrag «Rauchtest-Beleg»
    Wenn ich beim Eintrag «Rauchtest-Beleg» auf «Bestätigen» tippe
    Dann ist das echte Dokument «Rauchtest-Beleg» im Archiv im Status «ARCHIVIERUNG»

    Wenn ich im Menü «Suche» wähle
    Und ich nach «Rauchtest-Beleg» suche
    Dann hat die PWA die Suche mit diesen Parametern angefragt:
      | parameter | wert            |
      | q         | Rauchtest-Beleg |
    Und die echte Suche findet «Rauchtest-Beleg»

    Wenn ich mich unter «Mein Konto» abmelde
    Dann hat Keycloak die Abmeldung erhalten
