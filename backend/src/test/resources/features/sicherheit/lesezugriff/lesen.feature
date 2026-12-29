# language: de
@spec-15
Funktionalität: Lesen per Lese-Token (Aufgaben 50.1–50.3)
  Ein Lese-Token (Scope «lesen») erreicht nur die bestehende Suche, die Metadaten, die Datei (pdfa, original) und die
  Dokumentarten, nur mit GET. Es sieht im Mandanten des Tokens, was die Rolle «inhaber» sieht, einschliesslich PERSONAL
  und Eingangskorb; verworfene, fremde und unbekannte Dokumente sind gleich «nicht vorhanden». Dateien kommen immer als
  Stream über die API, nie als vorsignierte Adresse. Anzeigen und Herunterladen stehen wie bei Benutzern im
  Zugriffsprotokoll. Alle Dokumente, Dateien und Tokens sind synthetisch.

  Hintergrund:
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Und für «urinet» gibt es das Lese-Token «mac»
    Und im Mandanten «urinet» liegen für das Lese-Token diese Dokumente:
      | name        | vertraulichkeit | bestaetigt | erfasser           | person             | status       | dateien                      |
      | L_NORMAL    | NORMAL          | ja         | inhaber-urinet     |                    | ARCHIVIERT   | pdfa,original,arbeitsfassung |
      | L_INTERN    | INTERN          | ja         | inhaber-urinet     |                    | ARCHIVIERT   | pdfa                         |
      | L_PERSONAL  | PERSONAL        | ja         | inhaber-urinet     | mitarbeiter-urinet | ARCHIVIERT   | pdfa,original                |
      | L_EINGANG   | PERSONAL        | nein       | mitarbeiter-urinet |                    | EINGANGSKORB | original                     |
      | L_VERWORFEN | NORMAL          | ja         | inhaber-urinet     |                    | VERWORFEN    | pdfa,original                |
    Und im Mandanten «vhf-gsk» liegen für das Lese-Token diese Dokumente:
      | name    | vertraulichkeit | bestaetigt | erfasser        | person | status     | dateien |
      | V_FREMD | NORMAL          | ja         | inhaber-vhf-gsk |        | ARCHIVIERT | pdfa    |

  @req-3.1 @req-3.6 @req-4.2 @req-4.3 @req-1.5
  Szenario: Die Volltextsuche liefert dem Lese-Token die Inhaber-Sicht ohne verworfene und fremde Dokumente
    Wenn das Lese-Token «mac» die Dokumente sucht mit «»
    Dann findet die Suche genau «L_NORMAL, L_INTERN, L_PERSONAL, L_EINGANG»
    Und zeigt die Suche den Status «EINGANGSKORB» für «L_EINGANG»
    Und liefert die Suche dem Lese-Token dieselbe Antwort wie «inhaber-urinet»
    Wenn das Lese-Token «mac» die Dokumente sucht mit «q=Probebeleg»
    Dann findet die Suche genau «L_NORMAL, L_INTERN, L_PERSONAL, L_EINGANG»
    Und liefert die Suche dem Lese-Token dieselbe Antwort wie «inhaber-urinet»
    Wenn das Lese-Token «mac» die Dokumente sucht mit «q=Probebeleg&groesse=2&seite=1»
    Dann liefert die Suche dem Lese-Token dieselbe Antwort wie «inhaber-urinet»

  @req-4.3
  Szenario: Verworfene Dokumente bleiben für das Lese-Token auch mit Statusfilter verborgen
    Wenn das Lese-Token «mac» die Dokumente sucht mit «status=VERWORFEN»
    Dann findet die Suche genau «»
    Wenn das Lese-Token «mac» die Dokumente sucht mit «status=EINGANGSKORB»
    Dann findet die Suche genau «L_EINGANG»
    Und liefert die Suche dem Lese-Token dieselbe Antwort wie «inhaber-urinet»

  @req-3.2 @req-3.6 @req-4.2 @req-5.1 @teilnachweis-6.1
  Szenario: Metadaten wie für den Inhaber, auch für PERSONAL und Eingangskorb, mit Protokoll
    Wenn das Lese-Token «mac» die Metadaten von «L_PERSONAL» liest
    Dann sind die Metadaten von «L_PERSONAL» für das Lese-Token gleich wie für «inhaber-urinet»
    Wenn das Lese-Token «mac» die Metadaten von «L_EINGANG» liest
    Dann sind die Metadaten von «L_EINGANG» für das Lese-Token gleich wie für «inhaber-urinet»
    Und hat das Zugriffsprotokoll von «urinet» für das Lese-Token «mac» 1 Eintrag/Einträge «ANZEIGEN» für «L_PERSONAL»
    Und hat das Zugriffsprotokoll von «urinet» für das Lese-Token «mac» 1 Eintrag/Einträge «ANZEIGEN» für «L_EINGANG»
    Und ist jeder Eintrag des Lese-Tokens «mac» im Zugriffsprotokoll von «urinet» ohne Rolle und mit IP-Spalte

  @req-4.4 @req-4.3 @req-1.5
  Szenario: Fremde, verworfene, unbekannte und ungültige IDs sind für das Lese-Token nicht unterscheidbar
    Dann antwortet das Archiv dem Lese-Token «mac» für «V_FREMD», «L_VERWORFEN», eine unbekannte und eine ungültige ID gleich mit 404
    Und hat das Zugriffsprotokoll von «urinet» für das Lese-Token «mac» 0 Eintrag/Einträge «ANZEIGEN» für «L_VERWORFEN»
    Und hat das Zugriffsprotokoll von «urinet» für das Lese-Token «mac» 0 Eintrag/Einträge «HERUNTERLADEN» für «L_VERWORFEN»
    Und hat das Zugriffsprotokoll von «urinet» für das Lese-Token «mac» 2 Eintrag/Einträge «VERWEIGERT» für «L_VERWORFEN»

  @req-4.1
  Szenario: Der Mandant kommt nur aus dem Token, nie aus Kopfzeile oder Parameter
    Angenommen für «vhf-gsk» gibt es das Lese-Token «vhf»
    Wenn das Lese-Token «mac» die Dokumente sucht, mit Mandant «vhf-gsk» in Kopfzeile und Parameter
    Dann findet die Suche genau «L_NORMAL, L_INTERN, L_PERSONAL, L_EINGANG»
    Wenn das Lese-Token «vhf» die Dokumente sucht mit «»
    Dann findet die Suche genau «V_FREMD»
    Wenn das Lese-Token «vhf» die Metadaten von «L_NORMAL» liest
    Dann antwortet das Archiv dem Lese-Token mit Status 404 und Fehlercode «NICHT_GEFUNDEN»

  @req-3.3 @req-3.5 @teilnachweis-6.1
  Szenario: Dateien kommen als Stream über die API, nie als vorsignierte Adresse, und werden protokolliert
    Wenn das Lese-Token «mac» die Datei von «L_NORMAL» mit «» holt
    Dann erhält das Lese-Token den Datei-Stream «PDF/A L_NORMAL» ohne Object-Storage-Adresse
    Wenn das Lese-Token «mac» die Datei von «L_NORMAL» mit «variante=original» holt
    Dann erhält das Lese-Token den Datei-Stream «Original L_NORMAL» ohne Object-Storage-Adresse
    Wenn das Lese-Token «mac» die Datei von «L_NORMAL» mit «variante=pdfa&ansicht=download» holt
    Dann erhält das Lese-Token den Datei-Stream «PDF/A L_NORMAL» ohne Object-Storage-Adresse
    Wenn das Lese-Token «mac» die Datei von «L_NORMAL» als JSON verlangt
    Dann erhält das Lese-Token den Datei-Stream «PDF/A L_NORMAL» ohne Object-Storage-Adresse
    Wenn das Lese-Token «mac» die Datei von «L_EINGANG» mit «variante=original» holt
    Dann erhält das Lese-Token den Datei-Stream «Original L_EINGANG» ohne Object-Storage-Adresse
    Und hat das Zugriffsprotokoll von «urinet» für das Lese-Token «mac» 4 Eintrag/Einträge «HERUNTERLADEN» für «L_NORMAL»
    Und hat das Zugriffsprotokoll von «urinet» für das Lese-Token «mac» 1 Eintrag/Einträge «HERUNTERLADEN» für «L_EINGANG»

  @req-3.3 @req-3.5
  Szenariogrundriss: Die Datei kommt mit jedem Accept des Werkzeugs als Stream mit dem Typ der Datei
    Das Werkzeug tools/archiv_lesen.py holt Dateien mit «Accept: application/octet-stream»; die Klasse liefert sonst
    nur JSON, und die Inhaltsaushandlung wies diese Anfrage früher mit 406 ab.
    Wenn das Lese-Token «mac» mit Accept «<accept>» die Datei von «L_NORMAL» mit «variante=pdfa&ansicht=download» holt
    Dann erhält das Lese-Token den Datei-Stream «PDF/A L_NORMAL» ohne Object-Storage-Adresse
    Und hat die Datei-Antwort den Typ «application/pdf»
    Wenn das Lese-Token «mac» mit Accept «<accept>» die Datei von «L_NORMAL» mit «variante=arbeitsfassung» holt
    Dann antwortet das Archiv dem Lese-Token mit Status 400 und Fehlercode «ANFRAGE_UNGUELTIG»
    Wenn das Lese-Token «mac» mit Accept «<accept>» die Datei von «L_VERWORFEN» mit «» holt
    Dann antwortet das Archiv dem Lese-Token mit Status 404 und Fehlercode «NICHT_GEFUNDEN»

    Beispiele:
      | accept                   |
      | application/octet-stream |
      | */*                      |
      | application/pdf          |
      | image/heic               |

  @req-3.5 @req-9.3
  Szenario: Das Werkzeug archiv_lesen.py erhält die Datei mit genau seiner Anfrage
    Wenn das Lese-Token «mac» die Datei von «L_NORMAL» wie das Werkzeug archiv_lesen.py holt
    Dann erhält das Lese-Token den Datei-Stream «PDF/A L_NORMAL» ohne Object-Storage-Adresse
    Und hat die Datei-Antwort den Typ «application/pdf»

  @req-3.3 @req-3.5
  Szenariogrundriss: Weitere Originaltypen kommen mit ihrem gespeicherten Typ als Download
    Angenommen «L_NORMAL» hat ein synthetisches Original Nr. 2 mit Endung «<endung>» und Typ «<typ>»
    Wenn das Lese-Token «mac» mit Accept «<accept>» die Datei von «L_NORMAL» mit «variante=original&nr=2» holt
    Dann erhält das Lese-Token den Datei-Stream «Weiteres Original L_NORMAL» ohne Object-Storage-Adresse
    Und hat die Datei-Antwort den Typ «<typ>»

    Beispiele:
      | endung | typ            | accept                   |
      | heic   | image/heic     | application/octet-stream |
      | heic   | image/heic     | */*                      |
      | heic   | image/heic     | image/heic               |
      | heif   | image/heif     | application/octet-stream |
      | heif   | image/heif     | */*                      |
      | heic   | image/heif     | */*                      |

  @req-3.3 @req-3.5
  Szenariogrundriss: Ein Original ohne gespeicherten Typ wird als allgemeine Datei ausgeliefert
    Angenommen «L_NORMAL» hat ein synthetisches Original Nr. 2 mit Endung «<endung>» und Typ «»
    Wenn das Lese-Token «mac» mit Accept «*/*» die Datei von «L_NORMAL» mit «variante=original&nr=2» holt
    Dann erhält das Lese-Token den Datei-Stream «Weiteres Original L_NORMAL» ohne Object-Storage-Adresse
    Und hat die Datei-Antwort den Typ «<typ>»

    Beispiele:
      | endung | typ                      |
      | heic   | application/octet-stream |
      | pdf    | application/octet-stream |

  @req-3.3 @req-3.5
  Szenariogrundriss: Ein gespeicherter Typ ausserhalb der Upload-Liste wird als allgemeine Datei ausgeliefert
    Angenommen «L_NORMAL» hat ein synthetisches Original Nr. 2 mit Endung «<endung>» und Typ «<typ>»
    Wenn das Lese-Token «mac» mit Accept «<accept>» die Datei von «L_NORMAL» mit «variante=original&nr=2» holt
    Dann erhält das Lese-Token den Datei-Stream «Weiteres Original L_NORMAL» ohne Object-Storage-Adresse
    Und hat die Datei-Antwort den Typ «application/octet-stream»

    Beispiele:
      | endung | typ                            | accept                   |
      | eml    | message/rfc822                 | application/octet-stream |
      | eml    | message/rfc822                 | */*                      |
      | pdf    | text/html                      | */*                      |
      | pdf    | application/pdf; charset=UTF-8 | */*                      |

  @req-3.5
  Szenario: Ein angemeldeter Benutzer erhält mit JSON weiterhin die Download-Adresse
    Wenn der Benutzer «inhaber-urinet» die Datei von «L_NORMAL» als JSON verlangt
    Dann erhält der Benutzer die Download-Adresse als JSON

  @req-3.3
  Szenario: Arbeitsfassung und Vorschau sind für das Lese-Token ausgeschlossen
    Wenn das Lese-Token «mac» die Datei von «L_NORMAL» mit «variante=arbeitsfassung» holt
    Dann antwortet das Archiv dem Lese-Token mit Status 400 und Fehlercode «ANFRAGE_UNGUELTIG»
    Wenn das Lese-Token «mac» die Datei von «L_NORMAL» mit «ansicht=vorschau» holt
    Dann antwortet das Archiv dem Lese-Token mit Status 400 und Fehlercode «ANFRAGE_UNGUELTIG»
    Wenn das Lese-Token «mac» die Datei von «L_NORMAL» mit «variante=original&nr=2» holt
    Dann antwortet das Archiv dem Lese-Token mit Status 404 und Fehlercode «NICHT_GEFUNDEN»
    Und hat das Zugriffsprotokoll von «urinet» für das Lese-Token «mac» 0 Eintrag/Einträge «HERUNTERLADEN» für «L_NORMAL»

  @req-3.5 @req-2.3
  Szenario: Widerruf und Ablauf wirken vor dem nächsten Stream
    Angenommen für «urinet» gibt es das Lese-Token «ablauf»
    Wenn das Lese-Token «mac» die Datei von «L_NORMAL» mit «» holt
    Dann erhält das Lese-Token den Datei-Stream «PDF/A L_NORMAL» ohne Object-Storage-Adresse
    Wenn das Lese-Token «mac» widerrufen wird
    Und das Lese-Token «mac» die Datei von «L_NORMAL» mit «» holt
    Dann antwortet das Archiv dem Lese-Token mit Status 401 und Fehlercode «NICHT_ANGEMELDET»
    Wenn das Ablaufdatum des Lese-Tokens «ablauf» vorbei ist
    Und das Lese-Token «ablauf» die Datei von «L_NORMAL» mit «» holt
    Dann antwortet das Archiv dem Lese-Token mit Status 401 und Fehlercode «NICHT_ANGEMELDET»

  @req-3.4
  Szenario: Das Lese-Token liest die Dokumentarten des Mandanten
    Wenn das Lese-Token «mac» die Dokumentarten liest
    Dann sind die Dokumentarten für das Lese-Token gleich wie für «inhaber-urinet»

  @req-8.1
  Szenario: Dokumentarten stehen dem Lese-Token nur mit dem Tailnet-Zugangsweg offen
    Wenn das Lese-Token «mac» die Dokumentarten ohne Zugangsweg liest
    Dann antwortet das Archiv dem Lese-Token mit Status 401 und Fehlercode «NICHT_ANGEMELDET»
    Und enthält die Antwort keine Angaben zum Zugangsweg
    Und wird die Zugangsweg-Ablehnung des Lese-Tokens «mac» als VERWEIGERT protokolliert
    Wenn das Lese-Token «mac» die Dokumentarten mit Zugangsweg «tailnet» liest
    Dann sind die Dokumentarten für das Lese-Token gleich wie für «inhaber-urinet»
    Wenn der Benutzer «inhaber-urinet» die Dokumentarten ohne Zugangsweg liest
    Dann wird die Dokumentarten-Anfrage des Benutzers erfolgreich beantwortet
    Wenn der Benutzer «inhaber-urinet» die Dokumentarten mit Zugangsweg liest
    Dann wird die Dokumentarten-Anfrage des Benutzers erfolgreich beantwortet

  @req-8.1
  Szenariogrundriss: Ungültige Zugangsweg-Werte werden abgewiesen
    Wenn das Lese-Token «mac» die Dokumentarten mit Zugangsweg «<wert>» liest
    Dann antwortet das Archiv dem Lese-Token mit Status 401 und Fehlercode «NICHT_ANGEMELDET»
    Und enthält die Antwort keine Angaben zum Zugangsweg
    Und wird die Zugangsweg-Ablehnung des Lese-Tokens «mac» als VERWEIGERT protokolliert
    Beispiele:
      | wert         |
      | anderer-weg  |
      | Tailnet      |
      |              |

  @req-8.1
  Szenario: Ein mehrfacher Zugangsweg wird abgewiesen
    Wenn das Lese-Token «mac» die Dokumentarten mit zweifachem Zugangsweg liest
    Dann antwortet das Archiv dem Lese-Token mit Status 401 und Fehlercode «NICHT_ANGEMELDET»
    Und enthält die Antwort keine Angaben zum Zugangsweg
    Und wird die Zugangsweg-Ablehnung des Lese-Tokens «mac» als VERWEIGERT protokolliert

  @req-8.1
  Szenariogrundriss: Chat und Wissen bleiben für Lese-Tokens ausgeschlossen
    Wenn das Lese-Token «mac» den Pfad «<pfad>» ohne Zugangsweg liest
    Dann antwortet das Archiv dem Lese-Token mit Status 401 und Fehlercode «NICHT_ANGEMELDET»
    Und enthält die Antwort keine Angaben zum Zugangsweg
    Wenn das Lese-Token «mac» den Pfad «<pfad>» mit Zugangsweg «tailnet» liest
    Dann antwortet das Archiv dem Lese-Token mit Status 403 und Fehlercode «<code>»
    Beispiele:
      | pfad                    | code           |
      | /api/v1/chat/gespraeche | NICHT_ERLAUBT  |
      | /api/v1/wissen/quellen  | NICHT_ERLAUBT  |
      | /api/v1/wissensseiten   | NICHT_ERLAUBT  |

  @req-1.2 @req-1.4 @req-5.1 @req-10.1 @req-10.2
  Szenario: Ausser den Lese-Endpunkten erreicht das Lese-Token keinen Endpunkt
    Dann erreicht das Lese-Token «mac» ausser den Lese-Endpunkten keinen Endpunkt, mit Dokument «L_NORMAL»

  @req-1.3 @req-1.5
  Szenario: An den Lese-Pfaden gilt nur GET, auch nicht mit anderen Schreibweisen
    Dann lehnt das Archiv das Lese-Token «mac» an den Lese-Pfaden mit jeder anderen Methode ab, mit Dokument «L_NORMAL»
    Und lehnt das Archiv das Lese-Token «mac» bei diesen Schreibweisen ab, mit Dokument «L_NORMAL»:
      | methode | pfad                                           |
      | PATCH   | /api/v1/dokumente/{id}/                        |
      | PATCH   | /api/v1//dokumente/{id}                        |
      | POST    | /api/v1/dokumente/{id}/bestaetigen/            |
      | POST    | /api/v1/dokumente/{id}//verwerfen              |
      | POST    | /api/v1/dokumente/{id}/datei/../verwerfen      |
      | POST    | /api/v1/dokumente/{id}/%2E%2E/{id}/bestaetigen |
      | GET     | /api/v1/Eingangskorb                           |
      | GET     | /api/v1/eingangskorb/                          |
      | GET     | /api/v1/eingangskorb                           |
      | GET     | /api/v1/dokumente/{id}/vorschau                |
      | GET     | /api/v1/dokumente/{id}/datei/../vorschau       |
      | GET     | /api/v1/chat/gespraeche                        |
      | GET     | /api/v1/steuer/uebersicht                      |
      | GET     | /public/v1/dokumente                           |
      | GET     | /api/v1/api-tokens                             |

  @req-1.3 @req-4.3
  Szenario: Matrix-Parameter und Schrägstrich am Ende öffnen an den Lese-Pfaden nichts Zusätzliches
    Dann antwortet das Archiv dem Lese-Token «mac» an diesen Schreibweisen der Lese-Pfade, mit «L_NORMAL» als id und «L_VERWORFEN» als verworfen:
      | pfad                                          | status |
      | /api/v1/dokumente/{id};x=y                    | 200    |
      | /api/v1/dokumente/{id};x=y/datei              | 200    |
      | /api/v1/dokumente/{id}/datei;x=y              | 200    |
      | /api/v1/dokumente;x=y                         | 200    |
      | /api/v1/dokumentarten;x=y                     | 200    |
      | /api/v1/dokumente/{verworfen};x=y             | 404    |
      | /api/v1/dokumente/{verworfen};x=y/datei       | 404    |
      | /api/v1/dokumente/{verworfen}/datei;x=y       | 404    |
      | /api/v1/dokumente/                            | 200    |
      | /api/v1/dokumente/{id}/                       | 200    |
      | /api/v1/dokumente/{id}/datei/                 | 200    |
      | /api/v1/dokumentarten/                        | 200    |
      | /api/v1/dokumente/{verworfen}/                | 404    |
      | /api/v1/dokumente/{verworfen}/datei/          | 404    |

  @req-1.4
  Szenario: Andere Tokens nutzen die Lese-Freischaltung nicht
    Angenommen für «urinet» gibt es zum Vergleich das Token «gen» mit Scope «generator»
    Und für «urinet» gibt es zum Vergleich das Token «imp» mit Scope «import»
    Dann erreicht das Token «gen» keinen Lese-Endpunkt, mit Dokument «L_NORMAL»
    Und erreicht das Token «imp» keinen Lese-Endpunkt, mit Dokument «L_NORMAL»

  @req-5.2 @req-5.3 @infra-privat-konfiguration-testaufraeumen
  Szenario: Im Privatmandanten liest das Lese-Token auch heikle Steuerkategorien ohne Ausblendung
    Angenommen der Mandant «urinet» ist privat konfiguriert
    Und «L_PERSONAL» hat eine synthetische Steuermarkierung einer besonders schützenswerten Kategorie
    Wenn das Lese-Token «mac» die Dokumente sucht mit «»
    Dann findet die Suche genau «L_NORMAL, L_INTERN, L_PERSONAL, L_EINGANG»
    Und liefert die Suche dem Lese-Token dieselbe Antwort wie «inhaber-urinet»
    Wenn das Lese-Token «mac» die Metadaten von «L_PERSONAL» liest
    Dann sind die Metadaten von «L_PERSONAL» für das Lese-Token gleich wie für «inhaber-urinet»
    Wenn das Lese-Token «mac» die Datei von «L_PERSONAL» mit «» holt
    Dann erhält das Lese-Token den Datei-Stream «PDF/A L_PERSONAL» ohne Object-Storage-Adresse
