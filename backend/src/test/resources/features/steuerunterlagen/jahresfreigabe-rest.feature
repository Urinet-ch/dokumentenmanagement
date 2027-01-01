# language: de
@spec-11 @jahresfreigabe-testidentitaeten @infra-jahresfreigabe-testidentitaeten @infra-steuermappe-testsetup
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

  @req-8.3 @jahresfreigabe-zielpruefung @infra-jahresfreigabe-zielpruefung
  Szenario: Nur ein bestehender aktiver Treuhänder des eigenen Mandanten kann freigegeben werden
    Angenommen eine unbekannte Treuhänder-Kennung
    Wenn «inhaber-urinet» das Jahr 2025 für den synthetischen Treuhänder freigibt
    Dann antwortet die Jahresfreigabe mit HTTP 400
    Angenommen die Benutzerkennung von «mitarbeiter-urinet» als Freigabeziel
    Wenn «inhaber-urinet» das Jahr 2025 für den synthetischen Treuhänder freigibt
    Dann antwortet die Jahresfreigabe mit HTTP 400
    Angenommen die Benutzerkennung von «inhaber-vhf-gsk» als Freigabeziel
    Wenn «inhaber-urinet» das Jahr 2025 für den synthetischen Treuhänder freigibt
    Dann antwortet die Jahresfreigabe mit HTTP 400

  @req-8.3 @jahresfreigabe-widerruf-export @infra-jahresfreigabe-widerruf-export-testaufraeumen
  Szenario: Eine Freigabe bleibt nach Sperrung und Widerruf auch nach Reaktivierung entzogen
    Angenommen der Mandant «urinet» ist privat konfiguriert
    Wenn «inhaber-urinet» das Jahr 2025 für den synthetischen Treuhänder freigibt
    Dann antwortet die Jahresfreigabe mit HTTP 204
    Wenn «treuhaender-urinet» den Jahresexport 2025 anfordert
    Dann antwortet das Archiv auf die Anforderung mit 202 und Status «OFFEN»
    Wenn der synthetische Treuhänder im Identitätsdienst gesperrt wird
    Und «inhaber-urinet» die Jahresfreigabe für das Jahr 2025 widerruft
    Dann antwortet die Jahresfreigabe mit HTTP 204
    Wenn der synthetische Treuhänder wieder aktiviert wird
    Und der Stand des Zugriffsprotokolls für den Export von «urinet» ist gemerkt
    Und «treuhaender-urinet» den Jahresexport 2025 anfordert
    Dann antwortet das Archiv auf die Anforderung mit 403 «NICHT_ERLAUBT»
    Und das Zugriffsprotokoll von «urinet» hat genau einen neuen Eintrag VERWEIGERT von «treuhaender-urinet»

  @req-8.3 @jahresfreigabe-zielpruefung @infra-jahresfreigabe-zielpruefung
  Szenario: Aktive Jahresfreigaben darf nur ein Inhaber des eigenen Mandanten lesen
    Wenn «inhaber-urinet» das Jahr 2025 für den synthetischen Treuhänder freigibt
    Dann antwortet die Jahresfreigabe mit HTTP 204
    Wenn «inhaber-urinet» die aktiven Jahresfreigaben abfragt
    Dann enthält die Antwort die aktive Freigabe für das Jahr 2025
    Wenn «mitarbeiter-urinet» die aktiven Jahresfreigaben abfragt
    Dann antwortet die Jahresfreigabe mit HTTP 403
    Wenn «treuhaender-urinet» die aktiven Jahresfreigaben abfragt
    Dann antwortet die Jahresfreigabe mit HTTP 403
    Wenn «geschaeftsstelle-vhf-gsk» die aktiven Jahresfreigaben abfragt
    Dann antwortet die Jahresfreigabe mit HTTP 403
    Wenn ohne Anmeldung die aktiven Jahresfreigaben abgefragt werden
    Dann antwortet die Jahresfreigabe mit HTTP 401

  @req-8.3 @jahresfreigabe-zielpruefung @infra-jahresfreigabe-zielpruefung
  Szenario: Die aktive Jahresfreigabeliste bleibt zwischen Mandanten getrennt
    Wenn «inhaber-urinet» das Jahr 2025 für den synthetischen Treuhänder freigibt
    Dann antwortet die Jahresfreigabe mit HTTP 204
    Angenommen der synthetische Treuhänder aus «vhf-gsk» ist das Freigabeziel
    Wenn «inhaber-vhf-gsk» das Jahr 2025 für den synthetischen Treuhänder freigibt
    Dann antwortet die Jahresfreigabe mit HTTP 204
    Angenommen der synthetische Treuhänder aus «urinet» ist das Freigabeziel
    Wenn «inhaber-urinet» die aktiven Jahresfreigaben abfragt
    Dann enthält die Antwort die aktive Freigabe für das Jahr 2025
    Angenommen der synthetische Treuhänder aus «vhf-gsk» ist das Freigabeziel
    Dann enthält die Antwort keine aktive Freigabe für das Jahr 2025
    Wenn «inhaber-vhf-gsk» die aktiven Jahresfreigaben abfragt
    Dann enthält die Antwort die aktive Freigabe für das Jahr 2025
    Angenommen der synthetische Treuhänder aus «urinet» ist das Freigabeziel
    Dann enthält die Antwort keine aktive Freigabe für das Jahr 2025

  @req-8.3 @jahresfreigabe-zielpruefung @infra-jahresfreigabe-zielpruefung
  Szenario: Die Liste folgt Widerruf und erneuter Freigabe
    Wenn «inhaber-urinet» das Jahr 2025 für den synthetischen Treuhänder freigibt
    Und «inhaber-urinet» die Jahresfreigabe für das Jahr 2025 widerruft
    Und «inhaber-urinet» die aktiven Jahresfreigaben abfragt
    Dann enthält die Antwort keine aktive Freigabe für das Jahr 2025
    Wenn «inhaber-urinet» das Jahr 2025 für den synthetischen Treuhänder freigibt
    Und «inhaber-urinet» die aktiven Jahresfreigaben abfragt
    Dann enthält die Antwort die aktive Freigabe für das Jahr 2025

  @req-8.3 @jahresfreigabe-zielpruefung @infra-jahresfreigabe-zielpruefung
  Szenario: Eine Freigabe bleibt nach Verlust der Treuhänderrolle sichtbar
    Wenn «inhaber-urinet» das Jahr 2025 für den synthetischen Treuhänder freigibt
    Dann antwortet die Jahresfreigabe mit HTTP 204
    Wenn der synthetische Treuhänder seine Treuhänderrolle verliert
    Und «inhaber-urinet» die aktiven Jahresfreigaben abfragt
    Dann enthält die Antwort die aktive Freigabe für das Jahr 2025
    Wenn «inhaber-urinet» die Jahresfreigabe für das Jahr 2025 widerruft
    Dann antwortet die Jahresfreigabe mit HTTP 204
    Wenn «inhaber-urinet» die aktiven Jahresfreigaben abfragt
    Dann enthält die Antwort keine aktive Freigabe für das Jahr 2025

  # Allgemeine Dokumentzugriffe im Privatmandanten werden mit der Jahresfreigabe unter Spec 01,
  # Req 2.32 geprüft; dieses Feature belegt die REST-Verwaltung und Mandantentrennung.
