# language: de
@spec-01
Funktionalität: Steuerzugriff des Treuhänders nach Jahresfreigabe

  @req-2.31
  Szenario: Aktive Jahresfreigabe erlaubt A32 und ein Widerruf entzieht den Zugriff
    Angenommen der Treuhänder hat eine Jahresfreigabe für das Jahr 2025
    Wenn der Treuhänder A32 für das Jahr 2025 anfordert
    Dann ist die Steueranfrage mit HTTP 200 beantwortet
    Wenn der Inhaber die Jahresfreigabe für das Jahr 2025 widerruft
    Und der Treuhänder A32 für das Jahr 2025 anfordert
    Dann ist die Steueranfrage mit HTTP 403 beantwortet
