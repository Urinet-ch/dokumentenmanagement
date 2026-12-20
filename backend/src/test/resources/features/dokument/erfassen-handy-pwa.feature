# language: de
# Handy-Erfassung der PWA (Aufgabe 3.7): Chromium als Handy (390 × 844, Touch) mit Fake-Kamera; sie filmt ein
# synthetisches Testbild (frontend/e2e/hilfen/testbild.mjs). Der Scanner (OpenCV.js und jscanify im Web Worker) läuft
# echt. Angenommene Uploads leitet Playwright an das Archiv im Testmodus weiter (wie upload-pwa.feature); Dublette, 5xx,
# 4xx und 401 beantwortet es selbst. Req 4.1 (Installation und Test auf echten Geräten) weist Fabian manuell nach.
@spec-01 @browser
Funktionalität: Handy-Erfassung

  @req-4.2 @req-4.3
  Szenario: Mehrere Seiten mit der Rückkamera aufnehmen, Kanten werden erkannt
    Angenommen ein Handy, dessen Rückkamera «ein Blatt» filmt
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich im Menü «Erfassen» wähle
    Dann hat die aktuelle Seite keine kritischen oder schweren axe-Befunde
    Dann hat die App die Rückkamera geöffnet
    Wenn ich 2 Seiten aufnehme
    Dann zeigt Seite 1 «Kanten erkannt, zugeschnitten und entzerrt.»
    Und zeigt Seite 2 «Kanten erkannt, zugeschnitten und entzerrt.»

  @req-4.3
  Szenario: Ohne erkannte Kanten verwendet die App das ganze Bild
    Angenommen ein Handy, dessen Rückkamera «eine leere Fläche» filmt
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich im Menü «Erfassen» wähle
    Und ich 1 Seite aufnehme
    Dann zeigt Seite 1 «Keine Kanten erkannt, das ganze Bild wird verwendet.»

  @req-4.3
  Szenario: Den vorgeschlagenen Zuschnitt anpassen und eine Seite verwerfen
    Angenommen ein Handy, dessen Rückkamera «ein Blatt» filmt
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich im Menü «Erfassen» wähle
    Und ich 2 Seiten aufnehme
    Und zeigt Seite 1 «Kanten erkannt, zugeschnitten und entzerrt.»
    Und ich die Ecke oben links von Seite 1 nach rechts schiebe
    Dann zeigt Seite 1 «Zuschnitt angepasst.»
    Wenn ich Seite 2 verwerfe
    Dann sehe ich 1 Seite

  @req-4.3
  Szenario: Ohne Kamera ein Foto wählen; die App schneidet es ebenfalls zu
    Angenommen ein Handy ohne Kamera
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich im Menü «Erfassen» wähle
    Dann sehe ich die Meldung «Die Kamera ist nicht verfügbar. Sie können stattdessen ein Foto aufnehmen oder auswählen.»
    Wenn ich das Foto «blatt.png» wähle
    Und ich das Foto «leer.png» wähle
    Dann zeigt Seite 1 «Kanten erkannt, zugeschnitten und entzerrt.»
    Und zeigt Seite 2 «Keine Kanten erkannt, das ganze Bild wird verwendet.»

  @req-4.3 @req-4.5
  Szenario: Grosse Bildköpfe und WebP-Chunks bleiben beim Erfassen und Offline-Upload lesbar
    Angenommen ein Handy ohne Kamera
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Und das Archiv meldet den nächsten Upload als Dublette
    Wenn ich im Menü «Erfassen» wähle
    Und das Handy offline ist
    Und ich ein JPEG mit grossen Metadaten und ein grosses WebP wähle
    Und die beiden gewählten Bilder zugeschnitten sind
    Und ich die Erfassung abschliesse
    Dann zeigt der Zähler «Wartet auf Upload: 1»
    Wenn das Handy wieder online ist
    Dann hat das Archiv einen Upload-Versuch erhalten
    Und zeigt der Zähler «Wartet auf Upload: 0»

  @req-4.4
  Szenario: Offline und ohne Anmeldung erfassen; die Aufnahmen bleiben auf dem Gerät
    Angenommen ein Handy mit installierter PWA, dessen Rückkamera «ein Blatt» filmt
    Und ich schalte das Handy nach der PWA-Installation offline
    Wenn ich die Startseite öffne
    Und ich auf den Link «Ohne Verbindung erfassen» tippe
    Dann bin ich auf der Seite «/erfassen»
    Und sehe ich die Meldung «Sie sind nicht angemeldet. Aufnahmen bleiben auf diesem Gerät. Nach der Anmeldung fragt die App, ob Sie sie übernehmen oder ablehnen möchten.»
    Wenn ich 2 Seiten aufnehme
    Und zeigt Seite 2 «Kanten erkannt, zugeschnitten und entzerrt.»
    Und ich die Erfassung abschliesse
    Dann zeigt der Zähler «Wartet auf Upload: 1»
    Wenn ich die Seite neu lade
    Dann zeigt der Zähler «Wartet auf Upload: 1»

  @req-4.10
  Szenario: Nach der Anmeldung übernehme ich wartende Aufnahmen ohne Zuordnung ausdrücklich
    Angenommen ein Handy mit installierter PWA, dessen Rückkamera «ein Blatt» filmt
    Und ich schalte das Handy nach der PWA-Installation offline
    Wenn ich die Startseite öffne
    Und ich auf den Link «Ohne Verbindung erfassen» tippe
    Und ich 1 Seite aufnehme
    Und ich die Erfassung abschliesse
    Dann liegen 1 Erfassung im lokalen Speicher
    Wenn das Handy wieder online ist
    Angenommen Keycloak kennt mich als «inhaber» im Mandanten «urinet»
    Wenn ich mich anmelde
    Dann bin ich auf der Seite «/erfassen»
    Dann fragt die App nach Aufnahmen ohne Zuordnung: «wartet 1 Aufnahme ohne Zuordnung»
    Und ist die Frage nach Aufnahmen ohne Zuordnung bei 375 und 1280 px in beiden Farbschemata barrierefrei
    Und hat das Archiv keinen Upload-Versuch erhalten
    Wenn ich die Aufnahmen übernehme
    Dann hat das Archiv einen Upload-Versuch erhalten
    Und liegen 0 Erfassungen im lokalen Speicher

  @req-4.10
  Szenario: Nach der Anmeldung lehne ich wartende Aufnahmen ohne Zuordnung ab
    Angenommen ein Handy mit installierter PWA, dessen Rückkamera «ein Blatt» filmt
    Und ich schalte das Handy nach der PWA-Installation offline
    Wenn ich die Startseite öffne
    Und ich auf den Link «Ohne Verbindung erfassen» tippe
    Und ich 1 Seite aufnehme
    Und ich die Erfassung abschliesse
    Dann liegen 1 Erfassung im lokalen Speicher
    Wenn das Handy wieder online ist
    Angenommen Keycloak kennt mich als «inhaber» im Mandanten «urinet»
    Wenn ich mich anmelde
    Dann bin ich auf der Seite «/erfassen»
    Dann fragt die App nach Aufnahmen ohne Zuordnung: «wartet 1 Aufnahme ohne Zuordnung»
    Und hat das Archiv keinen Upload-Versuch erhalten
    Wenn ich die Aufnahmen ablehne
    Dann liegen 0 Erfassungen im lokalen Speicher
    Und hat das Archiv keinen Upload-Versuch erhalten

  @req-4.10
  Szenario: Auch nach Anmeldung auf der Startseite erscheint die Frage zu Aufnahmen ohne Zuordnung
    Angenommen ein Handy mit installierter PWA, dessen Rückkamera «ein Blatt» filmt
    Und ich schalte das Handy nach der PWA-Installation offline
    Wenn ich die Startseite öffne
    Und ich auf den Link «Ohne Verbindung erfassen» tippe
    Und ich 1 Seite aufnehme
    Und ich die Erfassung abschliesse
    Dann liegen 1 Erfassung im lokalen Speicher
    Wenn das Handy wieder online ist
    Und ich die Startseite öffne
    Angenommen Keycloak kennt mich als «inhaber» im Mandanten «urinet»
    Wenn ich mich anmelde
    Dann bin ich auf der Seite «/»
    Und fragt die App nach Aufnahmen ohne Zuordnung: «wartet 1 Aufnahme ohne Zuordnung»
    Und hat das Archiv keinen Upload-Versuch erhalten
    Wenn ich die Aufnahmen ablehne
    Dann liegen 0 Erfassungen im lokalen Speicher
    Und hat das Archiv keinen Upload-Versuch erhalten

  @req-4.4
  Szenario: Beim Abmelden entscheide ich bewusst über meine nicht hochgeladene Aufnahme
    Angenommen ein Handy, dessen Rückkamera «ein Blatt» filmt
    Und das Browserfenster ist 375 Pixel breit
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Und das Archiv antwortet auf den nächsten Upload mit Status 503
    Wenn ich im Menü «Erfassen» wähle
    Und ich 1 Seite aufnehme
    Und ich die Erfassung abschliesse
    Dann hat das Archiv einen Upload-Versuch erhalten
    Und enthält der lokale Speicher 1 wartende und 0 fehlerhafte eigene Aufnahmen sowie 0 fremde Aufnahmen
    Wenn ich mich unter «Mein Konto» abmelde
    Dann fragt die App vor dem Abmelden nach den eigenen Aufnahmen
    Und ist die aktuelle Ansicht ohne Überlauf und axe-Befund
    Wenn ich meine Aufnahmen «Behalten und abmelden» wähle
    Dann hat Keycloak die Abmeldung erhalten
    Und liegen 1 Erfassung im lokalen Speicher
    Und sind die gemerkten eigenen und fremden Aufnahmen mit ihren Blobs unverändert

  @req-4.4
  Szenario: Beim Abmelden lösche ich meine wartenden und fehlerhaften Aufnahmen, nicht aber fremde
    Angenommen ein Handy, dessen Rückkamera «ein Blatt» filmt
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Und das Archiv antwortet auf den nächsten Upload mit Status 503
    Wenn ich im Menü «Erfassen» wähle
    Und ich 1 Seite aufnehme
    Und ich die Erfassung abschliesse
    Dann hat das Archiv einen Upload-Versuch erhalten
    Wenn ich mich unter «Mein Konto» abmelde und «Behalten und abmelden» wähle
    Dann hat Keycloak die Abmeldung erhalten
    Angenommen Keycloak kennt mich als «mitarbeiter» im Mandanten «urinet»
    Wenn ich mich anmelde
    Und ich im Menü «Erfassen» wähle
    Und ich auf «Behalten» klicke
    Und das Archiv lehnt den nächsten Upload mit Status 400 und der Meldung «Die Anfrage ist ungültig.» ab
    Und ich 1 Seite aufnehme
    Und ich die Erfassung abschliesse
    Dann sehe ich die Erfassung unter «Nicht hochgeladen» mit der Meldung «Die Anfrage ist ungültig.»
    Wenn das Archiv antwortet auf den nächsten Upload mit Status 503
    Und ich 1 Seite aufnehme
    Und ich die Erfassung abschliesse
    Dann hat das Archiv 3 Upload-Versuche erhalten
    Und enthält der lokale Speicher 1 wartende und 1 fehlerhafte eigene Aufnahmen sowie 1 fremde Aufnahmen
    Wenn ich mich unter «Mein Konto» abmelde
    Dann fragt die App vor dem Abmelden nach den eigenen Aufnahmen
    Wenn ich meine Aufnahmen «Löschen und abmelden» wähle
    Dann hat Keycloak 2 Abmeldungen erhalten
    Und liegen 1 Erfassung im lokalen Speicher
    Und sind die gemerkten eigenen Aufnahmen samt Blobs gelöscht und die fremden unverändert

  @req-4.4 @req-4.5 @req-4.7 @req-4.9
  Szenario: Offline erfasste Seiten lädt die App hoch, sobald die Verbindung besteht
    Angenommen ein Handy, dessen Rückkamera «ein Blatt» filmt
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich im Menü «Erfassen» wähle
    Dann hat die App die Rückkamera geöffnet
    Wenn das Handy offline ist
    Und ich 2 Seiten aufnehme
    Und zeigt Seite 2 «Kanten erkannt, zugeschnitten und entzerrt.»
    Und ich die Erfassung abschliesse
    Dann zeigt der Zähler «Wartet auf Upload: 1»
    Und hat das Archiv keinen Upload-Versuch erhalten
    Wenn das Handy wieder online ist
    Dann hat das Archiv eine Erfassung mit 2 Seiten als ein Dokument angelegt
    Und zeigt der Zähler «Wartet auf Upload: 0»
    Und tragen die Originale den Namen «Aufnahme TT.MM.JJJJ HH:MM» der ersten Aufnahme
    Und sind die Originale die unbearbeiteten Aufnahmen
    Und sind die Arbeitsfassungen zugeschnittene JPEG mit 2480 Pixeln an der langen Kante

  @req-4.9
  Szenario: Der Dateiname nennt die erste Aufnahme in Ortszeit Zürich, auch beim Upload am Folgetag
    Angenommen ein Handy in der Zeitzone «Asia/Tokyo», dessen Rückkamera «ein Blatt» filmt
    Und die Uhr des Handys steht auf dem 13.11.2026 um 23:59 Uhr in Zürich
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich im Menü «Erfassen» wähle
    Dann hat die App die Rückkamera geöffnet
    Wenn das Handy offline ist
    Und ich 1 Seite aufnehme
    Und ich die Erfassung abschliesse
    Und die Uhr des Handys 2 Minuten vorrückt
    Und das Handy wieder online ist
    Dann hat das Archiv eine Erfassung mit 1 Seite als ein Dokument angelegt
    Und speichert das Archiv den Dateinamen «Aufnahme 13.11.2026 23:59»

  @req-4.5
  Szenario: Meldet das Archiv eine Dublette, gilt die Erfassung als übertragen
    Angenommen ein Handy, dessen Rückkamera «ein Blatt» filmt
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Und das Archiv meldet den nächsten Upload als Dublette
    Wenn ich im Menü «Erfassen» wähle
    Und ich 1 Seite aufnehme
    Und ich die Erfassung abschliesse
    Dann hat das Archiv einen Upload-Versuch erhalten
    Und zeigt der Zähler «Wartet auf Upload: 0»
    Und sehe ich nichts unter «Nicht hochgeladen»

  @req-4.6
  Szenario: Nach drei Fehlversuchen mit HTTP 5xx ist die Erfassung fehlerhaft und lässt sich wiederholen
    Angenommen ein Handy, dessen Rückkamera «ein Blatt» filmt
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Und die Uhr des Handys lässt sich vorstellen
    Und das Archiv antwortet auf die nächsten 3 Uploads mit Status 503
    Wenn ich im Menü «Erfassen» wähle
    Und ich 1 Seite aufnehme
    Und ich die Erfassung abschliesse
    Dann hat das Archiv einen Upload-Versuch erhalten
    Und zeigt der Zähler «Wartet auf Upload: 1»
    Wenn die Wartezeit bis zum nächsten Versuch verstrichen ist
    Und die Wartezeit bis zum nächsten Versuch verstrichen ist
    Dann sehe ich die Erfassung unter «Nicht hochgeladen» mit der Meldung «Der Upload ist dreimal fehlgeschlagen (Verbindung oder Archiv). Bitte später erneut versuchen.»
    Und hat das Archiv 3 Upload-Versuche erhalten
    Wenn ich auf «Erneut versuchen» klicke
    Dann hat das Archiv eine Erfassung mit 1 Seite als ein Dokument angelegt
    Und sehe ich nichts unter «Nicht hochgeladen»

  @req-4.8
  Szenario: Lehnt das Archiv mit HTTP 4xx ab, ist die Erfassung sofort fehlerhaft mit der Meldung des Archivs
    Angenommen ein Handy, dessen Rückkamera «ein Blatt» filmt
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Und das Archiv lehnt den nächsten Upload mit Status 400 und der Meldung «Die Anfrage ist ungültig.» ab
    Wenn ich im Menü «Erfassen» wähle
    Und ich 1 Seite aufnehme
    Und ich die Erfassung abschliesse
    Dann sehe ich die Erfassung unter «Nicht hochgeladen» mit der Meldung «Die Anfrage ist ungültig.»
    Und hat das Archiv einen Upload-Versuch erhalten
    Und zeigt der Zähler «Wartet auf Upload: 0»

  @req-4.8
  Szenario: Bei HTTP 401 meldet man sich neu an; danach lädt die App die Erfassung hoch
    Angenommen ein Handy, dessen Rückkamera «ein Blatt» filmt
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Und das Archiv antwortet auf den nächsten Upload mit Status 401
    Wenn ich im Menü «Erfassen» wähle
    Und ich 1 Seite aufnehme
    Und ich die Erfassung abschliesse
    Dann sehe ich die Meldung «Ihre Sitzung ist abgelaufen. Bitte melden Sie sich erneut an.»
    Und zeigt der Zähler «Wartet auf Upload: 1»
    Wenn ich mich anmelde
    Dann hat das Archiv eine Erfassung mit 1 Seite als ein Dokument angelegt
    Und zeigt der Zähler «Wartet auf Upload: 0»

  # Aufgabe 3.9 (Req 4.10, 4.11): Das Gerät behält die Aufnahme eines anderen Inhabers (Archiv antwortet 503, sie wartet),
  # bis der neue Benutzer entscheidet. Die Prüfung der Aufnahmen liest IndexedDB direkt (Anzahl, nie Inhalte).
  @req-4.10
  Szenario: Eine wartende Aufnahme wird beim Wechsel in einen anderen Mandanten nicht übertragen
    Angenommen ein Handy, dessen Rückkamera «ein Blatt» filmt
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Und das Archiv antwortet auf den nächsten Upload mit Status 503
    Wenn ich im Menü «Erfassen» wähle
    Und ich 1 Seite aufnehme
    Und ich die Erfassung abschliesse
    Dann hat das Archiv einen Upload-Versuch erhalten
    Wenn ich mich unter «Mein Konto» abmelde und «Behalten und abmelden» wähle
    Dann hat Keycloak die Abmeldung erhalten
    Angenommen Keycloak kennt mich als «geschaeftsstelle» im Mandanten «vhf-gsk»
    Wenn ich mich anmelde
    Und ich im Menü «Erfassen» wähle
    Dann zeigt der Zähler «Wartet auf Upload: 0»
    Und liegen 1 Erfassung im lokalen Speicher
    Und hat das Archiv einen Upload-Versuch erhalten

  @req-4.10
  Szenario: Beim Wechsel des Benutzers fragt die App nach den Aufnahmen des Vorgängers; «Behalten» ändert nichts
    Angenommen ein Handy, dessen Rückkamera «ein Blatt» filmt
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Und das Archiv antwortet auf den nächsten Upload mit Status 503
    Wenn ich im Menü «Erfassen» wähle
    Und ich 1 Seite aufnehme
    Und ich die Erfassung abschliesse
    Dann hat das Archiv einen Upload-Versuch erhalten
    Und zeigt der Zähler «Wartet auf Upload: 1»
    Wenn ich mich unter «Mein Konto» abmelde und «Behalten und abmelden» wähle
    Dann hat Keycloak die Abmeldung erhalten
    Und liegen 1 Erfassung im lokalen Speicher
    Angenommen Keycloak kennt mich als «mitarbeiter» im Mandanten «urinet»
    Wenn ich mich anmelde
    Und ich im Menü «Erfassen» wähle
    Dann fragt die App nach den Aufnahmen anderer Benutzer: «wartet 1 Aufnahme»
    Und zeigt der Zähler «Wartet auf Upload: 0»
    Wenn ich auf «Behalten» klicke
    Dann fragt die App nicht nach Aufnahmen anderer Benutzer
    Und liegen 1 Erfassung im lokalen Speicher
    Und hat das Archiv einen Upload-Versuch erhalten

  @req-4.10
  Szenario: «Löschen» der Aufnahmen des Vorgängers verlangt eine zweite Bestätigung
    Angenommen ein Handy, dessen Rückkamera «ein Blatt» filmt
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Und das Archiv antwortet auf den nächsten Upload mit Status 503
    Wenn ich im Menü «Erfassen» wähle
    Und ich 1 Seite aufnehme
    Und ich die Erfassung abschliesse
    Dann hat das Archiv einen Upload-Versuch erhalten
    Wenn ich mich unter «Mein Konto» abmelde und «Behalten und abmelden» wähle
    Dann hat Keycloak die Abmeldung erhalten
    Angenommen Keycloak kennt mich als «mitarbeiter» im Mandanten «urinet»
    Wenn ich mich anmelde
    Und ich im Menü «Erfassen» wähle
    Dann fragt die App nach den Aufnahmen anderer Benutzer: «wartet 1 Aufnahme»
    Wenn ich auf «Löschen …» klicke
    Dann sehe ich die Rückfrage «1 Aufnahme endgültig von diesem Gerät löschen? Sie wurden nicht hochgeladen und lassen sich nicht wiederherstellen.»
    Und liegen 1 Erfassung im lokalen Speicher
    Wenn ich auf «Abbrechen» klicke
    Dann liegen 1 Erfassung im lokalen Speicher
    Wenn ich auf «Löschen …» klicke
    Und ich auf «Endgültig löschen» klicke
    Dann fragt die App nicht nach Aufnahmen anderer Benutzer
    Und liegen 0 Erfassungen im lokalen Speicher
    Und sehe ich die Meldung «Die Aufnahmen wurden gelöscht.»

  @req-4.10 @req-4.11
  Szenario: Eine fehlerhafte Erfassung bleibt beim Wechsel des Benutzers, ohne Frage und ohne Anzeige
    Angenommen ein Handy, dessen Rückkamera «ein Blatt» filmt
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Und das Archiv lehnt den nächsten Upload mit Status 400 und der Meldung «Die Anfrage ist ungültig.» ab
    Wenn ich im Menü «Erfassen» wähle
    Und ich 1 Seite aufnehme
    Und ich die Erfassung abschliesse
    Dann sehe ich die Erfassung unter «Nicht hochgeladen» mit der Meldung «Die Anfrage ist ungültig.»
    Wenn ich mich unter «Mein Konto» abmelde und «Behalten und abmelden» wähle
    Dann hat Keycloak die Abmeldung erhalten
    Angenommen Keycloak kennt mich als «mitarbeiter» im Mandanten «urinet»
    Wenn ich mich anmelde
    Und ich im Menü «Erfassen» wähle
    Dann fragt die App nicht nach Aufnahmen anderer Benutzer
    Und sehe ich nichts unter «Nicht hochgeladen»
    Und liegen 1 Erfassung im lokalen Speicher

  @req-4.11
  Szenario: Eine fehlerhafte Erfassung löscht ihr Inhaber erst nach der zweiten Bestätigung
    Angenommen ein Handy, dessen Rückkamera «ein Blatt» filmt
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Und das Archiv lehnt den nächsten Upload mit Status 400 und der Meldung «Die Anfrage ist ungültig.» ab
    Wenn ich im Menü «Erfassen» wähle
    Und ich 1 Seite aufnehme
    Und ich die Erfassung abschliesse
    Dann sehe ich die Erfassung unter «Nicht hochgeladen» mit der Meldung «Die Anfrage ist ungültig.»
    Wenn ich auf «Löschen» klicke
    Dann sehe ich die Rückfrage «Diese Erfassung endgültig von diesem Gerät löschen? Sie wurde nicht hochgeladen und lässt sich nicht wiederherstellen.»
    Und liegen 1 Erfassung im lokalen Speicher
    Wenn ich auf «Abbrechen» klicke
    Dann sehe ich die Erfassung unter «Nicht hochgeladen» mit der Meldung «Die Anfrage ist ungültig.»
    Wenn ich auf «Löschen» klicke
    Und ich auf «Endgültig löschen» klicke
    Dann sehe ich nichts unter «Nicht hochgeladen»
    Und liegen 0 Erfassungen im lokalen Speicher
    Und sehe ich die Meldung «Erfassung gelöscht.»

  @req-4.4
  Szenario: Lokale Aufnahmen und Entwürfe nach dem Abmelden
    Angenommen ein Handy, dessen Rückkamera «ein Blatt» filmt
    Und der Eingangskorb enthält:
      | titel         | art      |
      | Beispielbeleg | QUITTUNG |
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Und das Archiv antwortet auf den nächsten Upload mit Status 503
    Wenn ich im Menü «Erfassen» wähle
    Und ich 1 Seite aufnehme
    Und ich die Erfassung abschliesse
    Dann enthält der lokale Speicher 1 wartende und 0 fehlerhafte eigene Aufnahmen sowie 0 fremde Aufnahmen
    Wenn ich im Menü «Eingangskorb» wähle
    Und ich beim Eintrag «Beispielbeleg» auf «Angaben ändern» tippe
    Und ich beim Eintrag «Beispielbeleg» in «Titel» «Lokaler Entwurf» eingebe
    Und ein Entwurf liegt im Gerätespeicher
    Dann liegt der Entwurf im Gerätespeicher
    Wenn ich im Menü «Erfassen» wähle
    Und ich im Menü «Eingangskorb» wähle
    Dann ist der lokale Entwurf wiederhergestellt
    Wenn ich mich unter «Mein Konto» abmelde
    Und ich meine Aufnahmen «Löschen und abmelden» wähle
    Dann hat Keycloak die Abmeldung erhalten
    Und liegen 0 Erfassungen im lokalen Speicher
    Und sind keine Eingangskorb-Entwürfe im Gerätespeicher
    Angenommen Keycloak kennt mich als «mitarbeiter» im Mandanten «urinet»
    Wenn ich mich anmelde
    Und ich im Menü «Eingangskorb» wähle
    Dann sieht der zweite Benutzer keinen lokalen Entwurf
    Und liegen 0 Erfassungen im lokalen Speicher
    Und sind keine Eingangskorb-Entwürfe im Gerätespeicher
    Wenn ich im Menü «Erfassen» wähle
    Dann zeigt der Zähler «Wartet auf Upload: 0»
