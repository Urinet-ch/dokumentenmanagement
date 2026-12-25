# language: de
@spec-05 @browser
Funktionalität: Eingangskorb im privaten Mandanten ohne KI-Freigabe
  Der Browserablauf verwendet den privaten Seed und ausschliesslich synthetische Dokumente.

  @req-8.4
  Szenario: Ein Lohnausweis ohne Vorschlag wird von Hand erfasst und wiedergefunden
    Angenommen ich bin als «inhaber» im Mandanten «fabian-aschwanden» angemeldet
    Und der private Seed ist ohne KI-Freigabe
    Und ich im Menü «Erfassen» wähle
    Wenn ich die Dateien «synthetischer-lohnausweis.pdf» auswähle
    Und ich hochlade
    Dann hat das Archiv einen Upload mit «synthetischer-lohnausweis.pdf» ohne «zusammenfassen» erhalten
    Und hat das Archiv daraus je Datei ein Dokument angelegt
    Wenn das Archiv die hochgeladene Datei «synthetischer-lohnausweis.pdf» im privaten Eingangskorb bereitstellt
    Und ich als «inhaber» im Mandanten «fabian-aschwanden» den Eingangskorb auf dem Handy öffne
    Dann zeigt der private Eingangskorb für «synthetischer-lohnausweis.pdf» keine KI-Fehler und weist eine KI-Neuanforderung ohne Freigabe ab
    Und ist die Seite bei 375 und 1280 px in beiden Farbschemata ohne Überlauf und axe-Befund
    Wenn ich den privaten Beleg «synthetischer-lohnausweis.pdf» als Lohnausweis manuell erfasse
    Und ich die synthetische Archivierung von «synthetischer-lohnausweis.pdf» abschliesse
    Wenn ich die Suche über das Menü öffne
    Und ich nach «Privater Beleg ohne KI» suche
    Dann die echte Suche findet «Privater Beleg ohne KI»
    Wenn ich im Menü «Steuerübersicht» wähle
    Dann zeigt die echte Steuerübersicht für «synthetischer-lohnausweis.pdf» den bestätigten Betrag und den Beleglink
    Und ist die Seite bei 375 und 1280 px in beiden Farbschemata ohne Überlauf und axe-Befund
