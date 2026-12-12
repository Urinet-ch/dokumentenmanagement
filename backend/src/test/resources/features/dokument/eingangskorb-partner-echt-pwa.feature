# language: de
# Partneranlage aus der Eingangskorb-Karte gegen das echte Archiv im Testmodus. Dokument, Kontakt und API-Aufrufe sind
# synthetisch; der Kontakt wird erst mit der Bestätigung dem Dokument zugeordnet.
@spec-01 @browser
Funktionalität: Partner aus der Eingangskorb-Karte im echten Archiv anlegen

  Hintergrund:
    Angenommen die PWA spricht mit dem Archiv im Testmodus
    Und im echten Archiv gibt es das Eingangskorb-Dokument «Rechnung Bürobedarf»
    Und im Mandanten «urinet» gibt es die Art «Probe ohne Pflichtfelder» ohne Pflichtfelder

  @req-8.14
  Szenario: Einen Partner echt anlegen und erst beim Bestätigen dem Dokument zuordnen
    Angenommen ich als «inhaber» im Mandanten «urinet» den Eingangskorb auf dem Handy öffne
    Und ich beim Eintrag «Rechnung Bürobedarf» auf «Angaben ändern» tippe
    Wenn ich beim Eintrag «Rechnung Bürobedarf» den Partner «E2E Partner KBTESTS1» vom Typ «ORGANISATION» neu anlege und prüfe
    Und ich den neuen Partner speichere
    Dann ist der echte Partner im Kartenentwurf gewählt, aber noch nicht am Dokument gespeichert
    Wenn ich beim Eintrag «Rechnung Bürobedarf» die Art «Probe ohne Pflichtfelder» wähle
    Und ich beim Eintrag «Rechnung Bürobedarf» auf «Bestätigen» tippe
    Dann hat das echte Dokument den neu angelegten Partner erst beim Bestätigen gespeichert
