# language: de
@spec-12 @infra-startseite-testaufraeumen
Funktionalität: Persönliche Startseite
  Die Schnellansicht wird je Benutzer im Schema seines Mandanten angepasst. Die Rechte der Kacheln bleiben massgeblich.
  Der geräteübergreifende Nachweis ergänzt diese REST-Szenarien in startseite-ui.feature.

  Hintergrund:
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt

  @req-5.4
  Szenariogrundriss: Jede Archiv-Rolle darf die eigene Startseite lesen
    Wenn «<benutzer>» die Startseite abfragt
    Dann ist die Startseitenantwort HTTP 200 mit ETag «0»

    Beispiele:
      | benutzer                 |
      | inhaber-urinet           |
      | mitarbeiter-urinet       |
      | treuhaender-urinet       |
      | geschaeftsstelle-vhf-gsk |

  @req-6.1 @req-5.4 @req-10.3
  Szenariogrundriss: Jede Rolle speichert und liest ihre Anpassung im eigenen Mandanten
    Wenn «<benutzer>» das Element «suche» als Favorit an Position 1 mit ETag «0» speichert
    Dann ist die Startseitenantwort HTTP 200 mit ETag «1»
    Wenn «<benutzer>» die Startseite abfragt
    Dann enthält die Startseitenantwort das Element «suche» als «FAVORIT» an Position 1
    Wenn «<benutzer>» die Startseite mit ETag «1» zurücksetzt
    Dann ist die Startseitenantwort HTTP 204
    Wenn «<benutzer>» die Startseite abfragt
    Dann ist die Startseitenantwort HTTP 200 mit ETag «0»

    Beispiele:
      | benutzer                 |
      | inhaber-urinet           |
      | mitarbeiter-urinet       |
      | treuhaender-urinet       |
      | inhaber-vhf-gsk          |
      | geschaeftsstelle-vhf-gsk |

  @req-5.4
  Szenario: Benutzer ohne gültigen Mandanten dürfen die Startseite nicht lesen
    Wenn «ohne-mandant» die Startseite abfragt
    Dann ist die Startseitenantwort HTTP 403 mit Fehlercode «MANDANT_FEHLT»

  @teilnachweis-6.1 @req-6.2 @req-6.3
  Szenario: Anpassungen bleiben je Benutzer und Mandant getrennt
    Wenn «inhaber-urinet» die Startseite abfragt
    Dann ist die Startseitenantwort HTTP 200 mit ETag «0»
    Wenn «inhaber-urinet» das Element «suche» als Favorit an Position 1 mit ETag «0» speichert
    Dann ist die Startseitenantwort HTTP 200 mit ETag «1»
    Wenn «inhaber-urinet» die Startseite abfragt
    Dann enthält die Startseitenantwort das Element «suche» als «FAVORIT» an Position 1
    Wenn «mitarbeiter-urinet» die Startseite abfragt
    Dann ist die Startseitenantwort HTTP 200 mit ETag «0»
    Wenn «inhaber-vhf-gsk» die Startseite abfragt
    Dann ist die Startseitenantwort HTTP 200 mit ETag «0»

  @req-5.2 @req-10.3
  Szenariogrundriss: Ein Element ohne Rollenrecht lässt sich nicht speichern
    Wenn «<benutzer>» das Element «verwaltung-benutzer» als Favorit an Position 1 mit ETag «0» speichert
    Dann ist die Startseitenantwort HTTP 403 mit Fehlercode «NICHT_ERLAUBT»
    Wenn «<benutzer>» die Startseite abfragt
    Dann ist die Startseitenantwort HTTP 200 mit ETag «0»

    Beispiele:
      | benutzer                 |
      | mitarbeiter-urinet       |
      | treuhaender-urinet       |
      | geschaeftsstelle-vhf-gsk |

  @req-6.3
  Szenario: Fehlendes und veraltetes If-Match werden abgelehnt
    Wenn «inhaber-urinet» das Element «suche» als Favorit an Position 1 mit ETag «0» speichert
    Dann ist die Startseitenantwort HTTP 200 mit ETag «1»
    Wenn «inhaber-urinet» das Element «chat» als Favorit an Position 1 ohne If-Match speichert
    Dann ist die Startseitenantwort HTTP 428 mit Fehlercode «VERSION_FEHLT»
    Wenn «inhaber-urinet» das Element «chat» als Favorit an Position 1 mit ETag «0» speichert
    Dann ist die Startseitenantwort HTTP 412 mit Fehlercode «VERSION_KONFLIKT»
    Wenn «inhaber-urinet» die Startseite ohne If-Match zurücksetzt
    Dann ist die Startseitenantwort HTTP 428 mit Fehlercode «VERSION_FEHLT»
    Wenn «inhaber-urinet» die Startseite mit ETag «0» zurücksetzt
    Dann ist die Startseitenantwort HTTP 412 mit Fehlercode «VERSION_KONFLIKT»
    Wenn «inhaber-urinet» die Startseite abfragt
    Dann enthält die Startseitenantwort das Element «suche» als «FAVORIT» an Position 1

  @req-4.5
  Szenario: Ein veralteter Stand kann eine zwischenzeitliche Änderung nicht überschreiben
    Wenn «inhaber-urinet» das Element «suche» als Favorit an Position 1 mit ETag «0» speichert
    Dann ist die Startseitenantwort HTTP 200 mit ETag «1»
    Wenn «inhaber-urinet» das Element «chat» als Favorit an Position 1 mit ETag «0» speichert
    Dann ist die Startseitenantwort HTTP 412 mit Fehlercode «VERSION_KONFLIKT»
    Wenn «inhaber-urinet» die Startseite abfragt
    Dann enthält die Startseitenantwort das Element «suche» als «FAVORIT» an Position 1

  @req-5.4 @req-10.3
  Szenario: API-Tokens dürfen die persönliche Startseite nicht lesen oder ändern
    Angenommen für «urinet» gibt es das Token «startseite» mit Scope «import»
    Wenn das Token «startseite» GET «/api/v1/ich/startseite» mit einem leeren JSON-Objekt aufruft
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 403 und Fehlercode «NICHT_ERLAUBT»
    Wenn das Token «startseite» PUT «/api/v1/ich/startseite» mit einem leeren JSON-Objekt aufruft
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 403 und Fehlercode «NICHT_ERLAUBT»
    Wenn das Token «startseite» DELETE «/api/v1/ich/startseite» mit einem leeren JSON-Objekt aufruft
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 403 und Fehlercode «NICHT_ERLAUBT»

  @req-5.2 @req-10.3 @wissen-freischaltung @infra-wissen-freischaltung-testaufraeumen
  Szenario: Ausgeschaltetes Wissen bleibt aus dem Startseitenkatalog und kann nicht favorisiert werden
    Angenommen Wissen ist für «vhf-gsk» abgeschaltet
    Wenn «inhaber-vhf-gsk» die Startseite abfragt
    Dann enthält der Startseitenkatalog die Elemente «wissen» und «wissen-entwuerfe» nicht
    Wenn «inhaber-vhf-gsk» das Element «wissen» als Favorit an Position 1 mit ETag «0» speichert
    Dann ist die Startseitenantwort HTTP 403 mit Fehlercode «NICHT_ERLAUBT»

  @req-4.4
  Szenario: Zurücksetzen löscht die Anpassung mit passender Version
    Wenn «inhaber-urinet» das Element «suche» als Favorit an Position 1 mit ETag «0» speichert
    Dann ist die Startseitenantwort HTTP 200 mit ETag «1»
    Wenn «inhaber-urinet» die Startseite mit ETag «1» zurücksetzt
    Dann ist die Startseitenantwort HTTP 204
    Wenn «inhaber-urinet» die Startseite abfragt
    Dann ist die Startseitenantwort HTTP 200 mit ETag «0»

  @req-8.2 @benutzer-verwaltung @infra-benutzer-verwaltung-testdaten
  Szenario: Deaktivieren und Reaktivieren behalten die persönliche Anpassung
    Angenommen die frische Anmeldung ist für den Test bestätigt
    Und ein synthetischer aktiver Mitarbeiter besteht
    Und der Mitarbeiter hat eine gespeicherte Startseitenanpassung
    Wenn der Inhaber den Mitarbeiter deaktiviert und wieder reaktiviert und die Anpassung prüft
    Dann bleibt die Startseitenanpassung erhalten

  @req-8.2 @benutzer-verwaltung @infra-benutzer-verwaltung-testdaten
  Szenario: Die Benutzerlöschung entfernt die persönliche Anpassung samt Elementen
    Angenommen die frische Anmeldung ist für den Test bestätigt
    Und ein synthetischer aktiver Mitarbeiter besteht
    Und der Mitarbeiter hat eine gespeicherte Startseitenanpassung
    Wenn der Inhaber den Mitarbeiter nach Deaktivierung und Ablauf der Frist löscht
    Dann sind die Startseitenanpassung und ihre Elemente gelöscht
