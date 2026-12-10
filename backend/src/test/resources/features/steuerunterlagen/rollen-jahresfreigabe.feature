# language: de
@spec-11 @infra-steuermappe-testsetup
Funktionalität: Steuerrechte, Jahresfreigabe und Sichtfilter

  @req-8.3
  Szenario: Treuhänder ohne Jahresfreigabe erhält keinen Steuerzugriff
    Angenommen ein Treuhänder ohne Jahresfreigabe
    Wenn der Treuhänder A32 für das Jahr 2025 anfordert
    Dann wird die Anfrage mit HTTP 403 verweigert

  @req-8.3
  Szenario: Eine Jahresfreigabe gilt nur für das freigegebene Jahr
    Angenommen der Treuhänder hat eine Jahresfreigabe für das Jahr 2025
    Wenn der Treuhänder A32 für die Jahre 2025 und 2026 anfordert
    Dann ist nur das Jahr 2025 erlaubt

  @req-8.3 @req-8.5
  Szenario: Jahresfreigabe erlaubt dem Treuhänder nur lesende Aktionen A32 bis A35
    Angenommen der Treuhänder hat eine Jahresfreigabe für das Jahr 2025
    Wenn der Treuhänder die Steuerrechte A30 bis A37 für das Jahr 2025 prüft
    Dann sind nur die Rechte A32 bis A35 erlaubt

  @req-8.3
  Szenario: Widerruf entzieht den Steuerzugriff sofort
    Angenommen der Treuhänder hat eine Jahresfreigabe für das Jahr 2025
    Wenn der Inhaber die Jahresfreigabe für das Jahr 2025 widerruft
    Und der Treuhänder A32 für das Jahr 2025 anfordert
    Dann wird die Anfrage mit HTTP 403 verweigert

  @req-8.5
  Szenario: Mitarbeiter haben keine Steuerrechte
    Angenommen ein Mitarbeiter ohne Steuerrechte
    Wenn der Mitarbeiter A32 für das Jahr 2025 anfordert
    Dann wird die Anfrage mit HTTP 403 verweigert

  @req-8.5
  Szenario: Der Inhaber hat alle Steuerrechte A30 bis A37
    Angenommen ein Inhaber ohne bestehende Jahresfreigabe
    Wenn der Inhaber die Steuerrechte A30 bis A37 für das Jahr 2025 prüft
    Dann sind alle Rechte A30 bis A37 erlaubt

  @req-8.5
  Szenario: Mitarbeiter können keine Jahresfreigabe erteilen
    Angenommen ein Mitarbeiter ohne Steuerrechte
    Wenn der Mitarbeiter versucht, eine Jahresfreigabe für das Jahr 2025 zu erteilen
    Dann wird die Anfrage mit HTTP 403 verweigert

  @req-8.1 @req-8.6 @infra-mandant-bericht-planung-testaufraeumen
  Szenario: Steuerdaten eines nicht sichtbaren Quelldokuments bleiben verborgen
    Angenommen ein Inhaber mit einer Markierung auf ein nicht sichtbares Dokument
    Wenn der Inhaber die Sichtbarkeit der Markierung prüft
    Dann ist die Steuerkategorie nicht sichtbar

  @req-8.1 @infra-mandant-bericht-planung-testaufraeumen
  Szenario: Eine Jahresfreigabe erweitert nicht die Dokumentrechte des Treuhänders
    Angenommen der Treuhänder hat eine Jahresfreigabe für das Jahr 2025 und ein nicht sichtbares Quelldokument
    Wenn der Treuhänder die Sichtbarkeit der Markierung prüft
    Dann ist die Steuerkategorie nicht sichtbar

  @req-8.1 @req-8.5 @infra-mandant-bericht-planung-testaufraeumen
  Szenario: Die Geschäftsstelle erhält im UriNet-Mandanten keine Steuerrechte
    Angenommen eine Geschäftsstelle ohne Steuerrechte
    Wenn die Geschäftsstelle A32 für das Jahr 2025 anfordert
    Dann wird die Anfrage mit HTTP 403 verweigert

  @req-8.2
  Szenario: Eine Markierung hebt den Schutz eines unbestätigten Dokuments nicht auf
    Angenommen ein unbestätigtes Dokument mit einer Steuerkategorie
    Wenn der Inhaber die Sichtbarkeit der Steuerkategorie prüft
    Dann ist die Steuerkategorie nicht sichtbar

  @req-8.4
  Szenario: Ein nicht sichtbares Dokument verhindert eine vollständige Auswertung
    Angenommen ein Inhaber mit einer Markierung auf ein nicht sichtbares Dokument
    Wenn der Inhaber die Vollständigkeit des Steuerbereichs prüft
    Dann wird die Anfrage mit HTTP 403 verweigert

  @req-8.6
  Szenario: Die Mindest-Vertraulichkeit der Kategorie begrenzt die Sichtbarkeit
    Angenommen ein bestätigtes Dokument mit Vertraulichkeit «NORMAL» und Mindest-Vertraulichkeit «PERSONAL»
    Wenn der Inhaber die Sichtbarkeit der Steuerkategorie prüft
    Dann ist die Steuerkategorie nicht sichtbar

  @req-8.6
  Szenario: Die Kategorie ist sichtbar, wenn Dokument und Mindest-Vertraulichkeit erfüllt sind
    Angenommen ein bestätigtes Dokument mit Vertraulichkeit «PERSONAL» und Mindest-Vertraulichkeit «PERSONAL»
    Wenn der Inhaber die Sichtbarkeit der Steuerkategorie prüft
    Dann ist die Steuerkategorie sichtbar
