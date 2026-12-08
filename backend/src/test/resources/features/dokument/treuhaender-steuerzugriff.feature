# language: de
@spec-01 @jahresfreigabe-testidentitaeten @infra-jahresfreigabe-testidentitaeten
Funktionalität: Steuerzugriff des Treuhänders nach Jahresfreigabe

  @req-2.30 @jahresfreigabe-zielpruefung @infra-jahresfreigabe-zielpruefung
  Szenario: Nur der Inhaber erteilt und widerruft die Jahresfreigabe im eigenen Mandanten
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Und eine synthetische Jahresfreigabe für das Jahr 2025
    Wenn «mitarbeiter-urinet» das Jahr 2025 für den synthetischen Treuhänder freigibt
    Dann antwortet die Jahresfreigabe mit HTTP 403
    Wenn «treuhaender-urinet» das Jahr 2025 für den synthetischen Treuhänder freigibt
    Dann antwortet die Jahresfreigabe mit HTTP 403
    Wenn «geschaeftsstelle-vhf-gsk» das Jahr 2025 für den synthetischen Treuhänder freigibt
    Dann antwortet die Jahresfreigabe mit HTTP 403
    Wenn «inhaber-urinet» das Jahr 2025 für den synthetischen Treuhänder freigibt
    Dann antwortet die Jahresfreigabe mit HTTP 204
    Und liegt diese Jahresfreigabe ausschliesslich im eigenen Mandantenschema
    Wenn «inhaber-vhf-gsk» das Jahr 2025 für den synthetischen Treuhänder freigibt
    Dann antwortet die Jahresfreigabe mit HTTP 400
    Und liegt diese Jahresfreigabe ausschliesslich im eigenen Mandantenschema
    Wenn «inhaber-vhf-gsk» die Jahresfreigabe für das Jahr 2024 widerruft
    Dann antwortet die Jahresfreigabe mit HTTP 204
    Und bleibt die Jahresfreigabe im Jahr 2024 je Mandant getrennt
    Wenn «inhaber-urinet» die Jahresfreigabe für das Jahr 2025 widerruft
    Dann antwortet die Jahresfreigabe mit HTTP 204
    Und Freigabe und Widerruf stehen im Zugriffsprotokoll

  @req-2.31
  Szenario: Aktive Jahresfreigabe erlaubt A32 und ein Widerruf entzieht den Zugriff
    Angenommen der Treuhänder hat eine Jahresfreigabe für das Jahr 2025
    Wenn der Treuhänder A32 für das Jahr 2025 anfordert
    Dann ist die Steueranfrage mit HTTP 200 beantwortet
    Wenn der Inhaber die Jahresfreigabe für das Jahr 2025 widerruft
    Und der Treuhänder A32 für das Jahr 2025 anfordert
    Dann ist die Steueranfrage mit HTTP 403 beantwortet

  @req-2.31
  Szenario: Die Freigabe erlaubt ausschliesslich die lesenden Steueraktionen
    Angenommen der Treuhänder hat eine Jahresfreigabe für das Jahr 2025
    Wenn der Treuhänder die Steuerrechte A30 bis A37 für das Jahr 2025 prüft
    Dann sind nur die Rechte A32 bis A35 erlaubt
