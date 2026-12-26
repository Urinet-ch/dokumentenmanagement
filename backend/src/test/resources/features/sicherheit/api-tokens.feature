# language: de
@spec-01
Funktionalität: API-Tokens für Skripte
  Generator-Client und Drive-Import melden sich mit einem API-Token `ua_<id>_<geheimnis>` an. Das Token ist an einen
  Mandanten und einen Scope gebunden, wird nur als geschützter Hash gespeichert und ist widerrufbar (Req 2.5).
  Anlegen, Anzeigen und Widerrufen ist Aktion A14 und nur dem «inhaber» erlaubt (Req 2.20). Die Verwaltungsseite stellt
  Tokens mit Scope lesen oder generator aus; beide verlangen serverseitig die ausdrückliche Bestätigung des Umfangs
  (Entscheid Fabian 22.12.2026). Den Scope import bietet die Seite nicht an.
  Der Scope import erreicht den Upload «/api/v1/dokumente» (A1, Aufgabe 2.4), der Scope generator den Generator
  «/api/v1/dokumente/generator» (A1, Aufgabe 4.7); jede Anfrage sendet eine frische synthetische PDF. Der Schritt
  übernimmt «?art=» in die Metadaten des Generators (sonst PROJEKTDOKUMENT); eine Art aus dem Schema eines anderen
  Mandanten ist unbekannt (400).

  Hintergrund:
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Und alle Logeinträge werden mitgeschnitten

  @req-2.5 @req-2.20
  Szenariogrundriss: Die Ausstellung benötigt die Passkey-Stufe
    Angenommen der Stand des Zugriffsprotokolls von «urinet» ist für die Tokens gemerkt
    Wenn «inhaber-urinet» ohne Passkey-Stufe ein Token «abgelehnt» mit Scope «<scope>» anlegt
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 403 und Fehlercode «ZWEITER_FAKTOR_NOETIG»
    Und in «urinet» ist kein Token «abgelehnt» angelegt
    Und das Zugriffsprotokoll von «urinet» enthält seit dem gemerkten Stand die Passkey-Verweigerung

    Beispiele:
      | scope     |
      | lesen     |
      | generator |
      | import    |

  @req-2.5 @req-2.20
  Szenariogrundriss: Mit Passkey-Stufe werden alle drei Scopes ausgestellt
    Wenn «inhaber-urinet» ein Token «passkey» mit Scope «<scope>» und Ablaufdatum «morgen» anlegt
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 201
    Und enthält die Antwort das Token «passkey» genau dieses eine Mal, nicht zwischenspeicherbar

    Beispiele:
      | scope     |
      | lesen     |
      | generator |
      | import    |

  @req-2.5
  Szenario: Ein Token erreicht die Endpunkte seines Scopes
    Angenommen für «urinet» gibt es das Token «import» mit Scope «import»
    Und für «urinet» gibt es das Token «generator» mit Scope «generator»
    Wenn das Token «import» an «/api/v1/dokumente» sendet
    Dann liegt das zuletzt hochgeladene Dokument des Tokens «import» im Mandanten «urinet» mit Quelle «DRIVE»
    Wenn das Token «generator» an «/api/v1/dokumente/generator?art=PROJEKTDOKUMENT» sendet
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 202
    Und kein Logeintrag enthält das Geheimnis eines Tokens

  @req-1.2 @req-2.5
  Szenario: Das API-Token bleibt an seinen Mandanten gebunden
    Angenommen für «urinet» gibt es das Token «import» mit Scope «import»
    Wenn das Token «import» an «/api/v1/dokumente?mandant=vhf-gsk» sendet
    Dann liegt das zuletzt hochgeladene Dokument des Tokens «import» im Mandanten «urinet» mit Quelle «DRIVE»

  @req-2.5
  Szenariogrundriss: Ein Token ausserhalb seines Scopes erhält 403 und wird protokolliert
    Angenommen für «urinet» gibt es das Token «<token>» mit Scope «<token>»
    Wenn das Token «<token>» an «<pfad>» sendet
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 403 und Fehlercode «NICHT_ERLAUBT»
    Und das Zugriffsprotokoll von «urinet» hat für das Token «<token>» genau einen Eintrag «VERWEIGERT» ohne Rolle
    Und kein Logeintrag enthält das Geheimnis eines Tokens

    Beispiele:
      | token     | pfad                         | fall                                   |
      | import    | /api/v1/dokumente/generator  | Endpunkt des anderen Scopes            |
      | generator | /api/v1/dokumente            | Endpunkt des anderen Scopes            |
      | import    | /api/v1/probe/erfassen       | Endpunkt ohne Scope (nur für Benutzer) |

  @req-5.2 @mf-13 @req-2.5
  Szenario: Ein Token verwaltet keine Tokens
    Angenommen für «urinet» gibt es das Token «import» mit Scope «import»
    Wenn das Token «import» die Tokens auflistet
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 403 und Fehlercode «NICHT_ERLAUBT»
    Wenn das Token «import» ein Token anlegt
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 403 und Fehlercode «NICHT_ERLAUBT»
    Wenn das Token «import» das Token «import» widerruft
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 403 und Fehlercode «NICHT_ERLAUBT»
    Wenn das Token «import» an «/api/v1/dokumente» sendet
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 202

  @req-2.5
  Szenario: Ablaufdatum wird bei jeder Token-Anfrage geprüft
    Angenommen für «urinet» gibt es das Token «abgelaufen» mit Scope «generator» und Ablauf in 30 Tagen
    Und das Ablaufdatum des Tokens «abgelaufen» liegt in der Vergangenheit
    Und für «urinet» gibt es das Token «gueltig» mit Scope «generator» und Ablauf in 30 Tagen
    Und für «urinet» gibt es das Token «ohne-ablauf» mit Scope «generator»
    Wenn das Token «abgelaufen» an «/api/v1/dokumente/generator» sendet
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 401 und Fehlercode «NICHT_ANGEMELDET»
    Wenn das Token «gueltig» an «/api/v1/dokumente/generator» sendet
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 202
    Wenn das Token «ohne-ablauf» an «/api/v1/dokumente/generator» sendet
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 202
    Und kein Logeintrag enthält das Geheimnis eines Tokens

  @req-2.5
  Szenario: Ablaufdatum wird beim Anlegen und Ändern validiert
    Angenommen für «urinet» gibt es das Token «vorhanden» mit Scope «import»
    Wenn «inhaber-urinet» ein Token «vergangen» mit Scope «import» und Ablaufdatum «gestern» anlegt
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 400 und Fehlercode «ANFRAGE_UNGUELTIG»
    Wenn «inhaber-urinet» ein Token «zuweit» mit Scope «import» und Ablaufdatum «in-sechs-jahren» anlegt
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 400 und Fehlercode «ANFRAGE_UNGUELTIG»
    Wenn «inhaber-urinet» den Ablauf des Tokens «vorhanden» auf «gestern» setzt
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 400 und Fehlercode «ANFRAGE_UNGUELTIG»
    Wenn «inhaber-urinet» den Ablauf des Tokens «vorhanden» ohne Datum setzt
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 422 und Fehlercode «PFLICHTFELD_FEHLT»

  @req-2.5 @req-2.20
  Szenario: Ablaufänderungen benötigen die Passkey-Stufe (Entscheid Fabian 23.12.2026)
    Wenn «inhaber-urinet» ein Token «verlaengert» mit Scope «lesen» und Ablaufdatum «morgen» anlegt
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 201
    Angenommen der Stand des Zugriffsprotokolls von «urinet» ist für die Tokens gemerkt
    Wenn «inhaber-urinet» ohne Passkey-Stufe den Ablauf des Tokens «verlaengert» auf «in-einem-jahr» setzt
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 403 und Fehlercode «ZWEITER_FAKTOR_NOETIG»
    Und das Zugriffsprotokoll von «urinet» enthält seit dem gemerkten Stand die Passkey-Verweigerung
    Wenn «inhaber-urinet» die Tokens auflistet
    Dann hat das Token «verlaengert» in der Liste das Ablaufdatum «morgen»
    Wenn «inhaber-urinet» ohne Passkey-Stufe den Ablauf des Tokens «verlaengert» entfernt
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 403 und Fehlercode «ZWEITER_FAKTOR_NOETIG»
    Wenn «inhaber-urinet» den Ablauf des Tokens «verlaengert» auf «in-einem-jahr» setzt
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 204

  @req-2.5
  Szenario: Inhaber kann Ablauf über REST setzen und entfernen
    Wenn «inhaber-urinet» ein Token «verwaltet» mit Scope «import» und Ablaufdatum «morgen» anlegt
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 201
    Und enthält die Antwort das Ablaufdatum «morgen»
    Angenommen der Stand des Zugriffsprotokolls von «urinet» ist für Ablaufänderungen gemerkt
    Wenn «inhaber-urinet» den Ablauf des Tokens «verwaltet» auf «morgen» setzt
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 204
    Wenn «inhaber-urinet» die Tokens auflistet
    Dann hat das Token «verwaltet» in der Liste das Ablaufdatum «morgen»
    Wenn «inhaber-urinet» den Ablauf des Tokens «verwaltet» entfernt
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 204
    Wenn «inhaber-urinet» die Tokens auflistet
    Dann hat das Token «verwaltet» in der Liste kein Ablaufdatum
    Und das Zugriffsprotokoll von «urinet» enthält seit dem gemerkten Stand zwei Aktionen «AENDERN» ohne Geheimnis
    Und kein Logeintrag enthält das Geheimnis eines Tokens

  @req-2.5
  Szenario: Schlüsselereignisse protokollieren nur die Schlüssel-ID
    Wenn «inhaber-urinet» ein Token «ereignis» mit Scope «import» anlegt
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 201
    Und das Zugriffsprotokoll von «urinet» hat für das Token «ereignis» genau einen Eintrag «SCHLUESSEL_ANLEGEN» mit Schlüssel-ID ohne Geheimnis
    Wenn «inhaber-urinet» den Ablauf des Tokens «ereignis» auf «morgen» setzt
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 204
    Und das Zugriffsprotokoll von «urinet» hat für das Token «ereignis» genau einen Eintrag «SCHLUESSEL_AENDERN» mit Schlüssel-ID ohne Geheimnis
    Wenn «inhaber-urinet» das Token «ereignis» widerruft
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 204
    Und das Zugriffsprotokoll von «urinet» hat für das Token «ereignis» genau einen Eintrag «SCHLUESSEL_WIDERRUF» mit Schlüssel-ID ohne Geheimnis
    Wenn das Token «ereignis» mit falschem Geheimnis an «/api/v1/dokumente» sendet
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 401 und Fehlercode «NICHT_ANGEMELDET»
    Und das Zugriffsprotokoll von «urinet» hat für das Token «ereignis» genau einen Eintrag «SCHLUESSEL_PRUEFUNG_FEHLGESCHLAGEN» mit Schlüssel-ID ohne Geheimnis
    Und kein Logeintrag enthält das Geheimnis eines Tokens

  @req-2.5
  Szenario: Ein abgelaufenes Token wird nicht reaktiviert
    Angenommen für «urinet» gibt es das Token «abgelaufen» mit Scope «import» und Ablauf in 30 Tagen
    Und das Ablaufdatum des Tokens «abgelaufen» liegt in der Vergangenheit
    Wenn «inhaber-urinet» den Ablauf des Tokens «abgelaufen» auf «morgen» setzt
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 409 und Fehlercode «API_TOKEN_ABGELAUFEN»
    Wenn «inhaber-urinet» den Ablauf des Tokens «abgelaufen» entfernt
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 409 und Fehlercode «API_TOKEN_ABGELAUFEN»
    Wenn das Token «abgelaufen» an «/api/v1/dokumente» sendet
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 401 und Fehlercode «NICHT_ANGEMELDET»

  @req-2.5
  Szenario: Ein Token ist an seinen Mandanten gebunden
    Angenommen für «vhf-gsk» gibt es das Token «vhf» mit Scope «import»
    Und für «vhf-gsk» gibt es das Token «vhf-generator» mit Scope «generator»
    Und der Stand des Zugriffsprotokolls von «urinet» ist für die Tokens gemerkt
    Wenn das Token «vhf» an «/api/v1/dokumente» sendet
    Dann liegt das zuletzt hochgeladene Dokument des Tokens «vhf» im Mandanten «vhf-gsk» mit Quelle «DRIVE»
    Wenn das Token «vhf-generator» an «/api/v1/dokumente/generator?art=BULLETIN» sendet
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 202
    Wenn das Token «vhf-generator» an «/api/v1/dokumente/generator?art=PROJEKTDOKUMENT» sendet
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 400 und Fehlercode «ANFRAGE_UNGUELTIG»
    Und das Zugriffsprotokoll von «urinet» hat seit dem gemerkten Stand keinen Eintrag eines Tokens

  @req-2.5
  Szenario: Das Token eines inaktiven Mandanten erhält 403
    Angenommen der aktive Mandant «probe-token» steht nur im Register
    Und für «probe-token» gibt es das Token «inaktiv» mit Scope «import»
    Und der Mandant «probe-token» wird deaktiviert
    Wenn das Token «inaktiv» an «/api/v1/dokumente» sendet
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 403 und Fehlercode «MANDANT_FEHLT»

  @req-2.5
  Szenario: Das Kommando legt für einen inaktiven Mandanten kein Token an
    Angenommen der aktive Mandant «probe-token» steht nur im Register
    Und der Mandant «probe-token» wird deaktiviert
    Wenn das Kommando «token erstellen probe-token Kommando import» läuft
    Dann endet das Kommando mit Exit 1 und meldet «MANDANT_FEHLT»

  @req-2.5
  Szenario: Falsche, unbekannte und fehlerhafte Tokens erhalten 401
    Angenommen für «urinet» gibt es das Token «import» mit Scope «import»
    Wenn das Token «import» mit falschem Geheimnis an «/api/v1/dokumente» sendet
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 401
    Wenn ein Token mit unbekannter ID an «/api/v1/dokumente» sendet
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 401
    Wenn das Token «import» mit fremder ID an «/api/v1/dokumente» sendet
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 401
    Wenn ein Bearer-Token «ua_kaputt» an «/api/v1/dokumente» sendet
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 401
    Und kein Logeintrag enthält einen gesendeten Token-Wert oder das Geheimnis eines Tokens

  @req-2.5
  Szenario: Der Inhaber legt ein Token an, sieht es in der Liste und widerruft es
    Wenn «inhaber-urinet» ein Token «generator» mit Scope «generator» anlegt
    Dann enthält die Antwort das Token «generator» genau dieses eine Mal, nicht zwischenspeicherbar
    Wenn das Token «generator» an «/api/v1/dokumente/generator» sendet
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 202
    Wenn «inhaber-urinet» die Tokens auflistet
    Dann enthält die Liste das Token «generator» mit aktiv true, ohne Geheimnis und ohne Hash
    Und ist beim Token «generator» die letzte Verwendung eingetragen
    Wenn «inhaber-urinet» das Token «generator» widerruft
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 204
    Wenn das Token «generator» an «/api/v1/dokumente/generator» sendet
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 401
    Wenn «inhaber-urinet» die Tokens auflistet
    Dann enthält die Liste das Token «generator» mit aktiv false, ohne Geheimnis und ohne Hash
    Und kein Logeintrag enthält das Geheimnis eines Tokens

  @req-2.5
  Szenario: Ein widerrufenes Import-Token ist nicht mehr verwendbar
    Angenommen für «urinet» gibt es das Token «import» mit Scope «import»
    Und für «urinet» gibt es das Token «generator» mit Scope «generator»
    Wenn das Token «import» an «/api/v1/dokumente» sendet
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 202
    Wenn «inhaber-urinet» das Token «import» widerruft
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 204
    Wenn das Token «import» an «/api/v1/dokumente» sendet
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 401
    Wenn das Token «generator» an «/api/v1/dokumente/generator» sendet
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 202
    Und kein Logeintrag enthält das Geheimnis eines Tokens

  @req-2.5
  Szenario: Ein Token eines anderen Mandanten ist für den Inhaber nicht sichtbar und nicht widerrufbar
    Angenommen für «vhf-gsk» gibt es das Token «vhf» mit Scope «import»
    Wenn «inhaber-urinet» die Tokens auflistet
    Dann enthält die Liste das Token «vhf» nicht
    Wenn «inhaber-urinet» das Token «vhf» widerruft
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 404 und Fehlercode «NICHT_GEFUNDEN»
    Und ist die Token-Ablehnung wie bei einer unbekannten ID
    Wenn das Token «vhf» an «/api/v1/dokumente» sendet
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 202

  @req-2.5
  Szenario: Unbekannte und ungültige Token-IDs beim Widerruf erhalten 404
    Wenn «inhaber-urinet» ein Token mit unbekannter gültiger ID widerruft
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 404 und Fehlercode «NICHT_GEFUNDEN»
    Wenn «inhaber-urinet» ein Token mit der ID «KEINE-ID» widerruft
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 404 und Fehlercode «NICHT_GEFUNDEN»

  @req-2.5
  Szenariogrundriss: Ungültige Angaben beim Anlegen werden abgelehnt
    Wenn «inhaber-urinet» ein Token «<name>» mit Scope «<scope>» anlegt
    Dann antwortet das Archiv auf die Token-Anfrage mit Status <status> und Fehlercode «<fehlercode>»

    Beispiele:
      | name  | scope     | status | fehlercode        |
      | probe | wordpress | 400    | ANFRAGE_UNGUELTIG |
      | probe | admin     | 400    | ANFRAGE_UNGUELTIG |
      | probe | webseite-lesen | 400 | ANFRAGE_UNGUELTIG |
      | probe | webseite-erfassung | 400 | ANFRAGE_UNGUELTIG |

  @req-2.5
  Szenario: Der Inhaber stellt in der Verwaltung ein Generator-Token nach Bestätigung aus
    Wenn «inhaber-urinet» das Token «generator» mit Scope «generator», Ablauf «ohne» und Bestätigung true anlegt
    Dann enthält die Antwort das Token «generator» genau dieses eine Mal, nicht zwischenspeicherbar
    Und das Zugriffsprotokoll von «urinet» hat für das Token «generator» genau einen Eintrag «SCHLUESSEL_ANLEGEN» mit Schlüssel-ID ohne Geheimnis
    Wenn «inhaber-urinet» das Token «befristet» mit Scope «generator», Ablauf «in-fuenf-jahren» und Bestätigung true anlegt
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 201
    Und enthält die Antwort das Ablaufdatum «in-fuenf-jahren»
    Wenn das Token «generator» an «/api/v1/dokumente/generator?art=PROJEKTDOKUMENT» sendet
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 202
    Wenn das Token «generator» an «/api/v1/dokumente» sendet
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 403 und Fehlercode «NICHT_ERLAUBT»
    Wenn das Token «generator» GET «/api/v1/dokumente» mit einem leeren JSON-Objekt aufruft
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 403 und Fehlercode «NICHT_ERLAUBT»
    Wenn das Token «generator» GET «/api/v1/dokumentarten» mit einem leeren JSON-Objekt aufruft
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 403 und Fehlercode «NICHT_ERLAUBT»
    Wenn das Token «generator» die Tokens auflistet
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 403 und Fehlercode «NICHT_ERLAUBT»
    Wenn «inhaber-urinet» die Tokens auflistet
    Dann enthält die Liste das Token «generator» mit aktiv true, ohne Geheimnis und ohne Hash
    Und kein Logeintrag enthält das Geheimnis eines Tokens

  @req-2.5
  Szenariogrundriss: Ohne Bestätigung oder mit zu spätem Ablauf stellt die Verwaltung kein Generator-Token aus
    Wenn «inhaber-urinet» das Token «abgelehnt» mit Scope «<scope>», Ablauf «<ablauf>» und Bestätigung <bestaetigt> anlegt
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 400 und Fehlercode «ANFRAGE_UNGUELTIG»
    Und in «urinet» ist kein Token «abgelehnt» angelegt

    Beispiele:
      | scope     | ablauf                  | bestaetigt | fall                        |
      | generator | ohne                    | fehlt      | Bestätigung fehlt           |
      | generator | morgen                  | false      | Bestätigung verweigert      |
      | generator | fuenf-jahre-und-ein-tag | true       | Ablauf mehr als fünf Jahre  |
      | generator | in-sechs-jahren         | true       | Ablauf mehr als fünf Jahre  |

  @req-2.20
  Szenariogrundriss: Ohne Rolle «inhaber» verweigert das Archiv die Token-Verwaltung mit 403
    Angenommen für «<mandant>» gibt es das Token «vorhanden» mit Scope «import»
    Wenn «<benutzer>» ein Token «neu» mit Scope «import» anlegt
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 403 und Fehlercode «NICHT_ERLAUBT»
    Wenn «<benutzer>» die Tokens auflistet
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 403 und Fehlercode «NICHT_ERLAUBT»
    Wenn «<benutzer>» das Token «vorhanden» widerruft
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 403 und Fehlercode «NICHT_ERLAUBT»
    Wenn «<benutzer>» den Ablauf des Tokens «vorhanden» auf «morgen» setzt
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 403 und Fehlercode «NICHT_ERLAUBT»
    Wenn «<benutzer>» den Ablauf des Tokens «vorhanden» entfernt
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 403 und Fehlercode «NICHT_ERLAUBT»
    Wenn das Token «vorhanden» an «/api/v1/dokumente» sendet
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 202

    Beispiele:
      | benutzer                 | mandant |
      | mitarbeiter-urinet       | urinet  |
      | treuhaender-urinet       | urinet  |
      | geschaeftsstelle-vhf-gsk | vhf-gsk |
