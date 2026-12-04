# language: de
@spec-11
Funktionalität: Jahresfreigaben im eigenen Mandantenschema verwalten

  Hintergrund:
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Und eine synthetische Jahresfreigabe für das Jahr 2025

  @req-8.3 @req-8.5 @teilnachweis-10.1
  Szenario: Nur der Inhaber darf eine Jahresfreigabe erteilen und widerrufen
    Wenn «mitarbeiter-urinet» das Jahr 2025 für den synthetischen Treuhänder freigibt
    Dann antwortet die Jahresfreigabe mit HTTP 403
    Wenn «inhaber-urinet» das Jahr 2025 für den synthetischen Treuhänder freigibt
    Dann antwortet die Jahresfreigabe mit HTTP 204
    Wenn «inhaber-urinet» die Jahresfreigabe für das Jahr 2025 widerruft
    Dann antwortet die Jahresfreigabe mit HTTP 204
    Und Freigabe und Widerruf stehen im Zugriffsprotokoll

  @req-9.1 @req-9.2 @teilnachweis-9.3
  Szenario: Freigabe bleibt im Mandantenschema aus dem Inhaber-Token
    Wenn «inhaber-urinet» das Jahr 2025 für den synthetischen Treuhänder freigibt
    Dann liegt diese Jahresfreigabe ausschliesslich im eigenen Mandantenschema

  # Die Jahresfreigabe ändert die bestehende Dokumentmatrix nicht. Privatmandant-Zugriff und
  # Jahresexport werden mit den Folgeänderungen zu Spec 01/02 eingeschränkt; OD-1 prüft den
  # eigenen Privatmandanten. Dieses Szenario belegt nur die getrennte Jahresfreigabe.
