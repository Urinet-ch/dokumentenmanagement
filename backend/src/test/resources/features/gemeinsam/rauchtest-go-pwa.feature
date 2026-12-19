# language: de
# Browser-Rauchtest der Anmeldung, Erfassung, Original-Download und Mandantentrennung gegen Dev Services.
# Die Belege sind synthetisch; der private Mandant wird mit seinem Produktiv-Seed provisioniert.
@spec-01 @browser @rauchtest
Funktionalität: Go-live-Rauchtest in der PWA

  Szenario: Die Anmeldung führt zum sichtbaren leeren Eingangskorb
    Angenommen ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich im Menü «Eingangskorb» wähle
    Dann ist der Eingangskorb leer

  Szenario: Beide Inhaber erfassen, suchen und laden nur eigene Belege herunter
    Angenommen Keycloak kennt mich als «inhaber» im Mandanten «urinet»
    Wenn ich die Seite «/eingangskorb» öffne
    Und ich mich anmelde
    Dann sehe ich «Test inhaber» und «urinet» in der Kopfzeile
    Wenn ich im Menü «Eingangskorb» wähle
    Dann bin ich auf der Seite «/eingangskorb»

    Wenn ich im Menü «Erfassen» wähle
    Und ich die Dateien «rauchtest-urinet.pdf» auswähle
    Und ich hochlade
    Dann hat das Archiv einen Upload mit «rauchtest-urinet.pdf» ohne «zusammenfassen» erhalten
    Und hat das Archiv daraus je Datei ein Dokument angelegt
    Wenn das Archiv übernimmt «rauchtest-urinet.pdf» als Eingangskorb-Dokument «Rauchtest Urinet» mit synthetischem Vorschlag «QUITTUNG» ohne PDF/A
    Und ich im Menü «Eingangskorb» wähle
    Dann sehe ich den echten Eingangskorb-Eintrag «Rauchtest Urinet»
    Wenn ich beim Eintrag «Rauchtest Urinet» auf «Bestätigen» tippe
    Dann ist das echte Dokument «Rauchtest Urinet» im Archiv im Status «ARCHIVIERUNG»

    Wenn ich im Menü «Suche» wähle
    Und ich nach «Rauchtest Urinet» suche
    Dann hat die PWA die Suche mit diesen Parametern angefragt:
      | parameter | wert            |
      | q         | Rauchtest Urinet |
    Und die echte Suche findet «Rauchtest Urinet»
    Wenn ich die Dokumentansicht von «Rauchtest Urinet» öffne
    Dann lädt die PWA das Original «rauchtest-urinet.pdf» herunter und vergleicht es mit dem Upload

    Wenn ich mich unter «Mein Konto» abmelde
    Und Keycloak kennt mich als «inhaber» im Mandanten «fabian-aschwanden»
    Und ich mich anmelde
    Dann sehe ich «Test inhaber» und «fabian-aschwanden» in der Kopfzeile

    Wenn ich im Menü «Erfassen» wähle
    Und ich die Dateien «rauchtest-privat.pdf» auswähle
    Und ich hochlade
    Dann hat das Archiv einen Upload mit «rauchtest-privat.pdf» ohne «zusammenfassen» erhalten
    Und hat das Archiv daraus je Datei ein Dokument angelegt
    Wenn das Archiv übernimmt «rauchtest-privat.pdf» als Eingangskorb-Dokument «Rauchtest privat» mit synthetischem Vorschlag «VERTRAG» ohne PDF/A
    Und ich im Menü «Eingangskorb» wähle
    Dann sehe ich den echten Eingangskorb-Eintrag «Rauchtest privat»
    Wenn ich beim Eintrag «Rauchtest privat» auf «Bestätigen» tippe
    Dann ist das echte Dokument «Rauchtest privat» im Archiv im Status «ARCHIVIERUNG»

    Wenn ich im Menü «Suche» wähle
    Und ich nach «Rauchtest privat» suche
    Dann hat die PWA die Suche mit diesen Parametern angefragt:
      | parameter | wert           |
      | q         | Rauchtest privat |
    Und die echte Suche findet «Rauchtest privat»
    Wenn ich die Dokumentansicht von «Rauchtest privat» öffne
    Dann lädt die PWA das Original «rauchtest-privat.pdf» herunter und vergleicht es mit dem Upload

    Wenn ich im Menü «Suche» wähle
    Und ich nach «Rauchtest Urinet» suche
    Dann sehe ich genau die Treffer «»

    Wenn ich mich unter «Mein Konto» abmelde
    Und Keycloak kennt mich als «inhaber» im Mandanten «urinet»
    Und ich mich anmelde
    Wenn ich im Menü «Suche» wähle
    Und ich nach «Rauchtest privat» suche
    Dann sehe ich genau die Treffer «»

    Wenn ich mich unter «Mein Konto» abmelde
    Dann hat Keycloak 3 Abmeldungen erhalten
