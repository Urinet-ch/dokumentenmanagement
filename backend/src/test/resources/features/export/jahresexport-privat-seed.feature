# language: de
@spec-02 @kbexportprivat @infra-jahresfreigabe-privat-export
Funktionalität: Jahresexport mit dem privaten Seed

  @req-7.1 @req-7.7
  Szenario: Inhaber und Treuhänder exportieren nach ihren jeweiligen Jahresregeln
    Angenommen der Privatmandant mit dem unveränderten Seed ist angelegt
    Und im Mandanten «fabian-aschwanden» liegen diese Belege:
      | name | art | datum | jahr | status | partner | belegnummer | richtung | betrag | vertraulichkeit | pdfa_fehlt |
      | P_ALT | QUITTUNG | 2024-12-31 | 2024 | ARCHIVIERT | Beispiel | | | | NORMAL | nein |
      | P_JAHR | QUITTUNG | 2025-03-01 | 2025 | ARCHIVIERT | Beispiel | | | | NORMAL | nein |
      | P_ANDERES | QUITTUNG | 2025-04-01 | 2025 | ARCHIVIERT | Beispiel | | | | NORMAL | nein |
    Und «P_ALT» hat eine bestätigte private Steuermarkierung für das Jahr 2025
    Und «P_ANDERES» hat eine bestätigte private Steuermarkierung für das Jahr 2024
    Und «P_JAHR» hat eine private Steuermarkierung im Status «VORGESCHLAGEN» für das Jahr 2025
    Wenn «inhaber-kbexport-test» fragt die Funktionen des Mandanten ab
    Dann sind die Finanzfunktionen nicht verfügbar
    Und ist der Steuerjahr-Export in den Funktionen verfügbar
    Wenn «treuhaender-kbexport-test» das Element «jahresexport» als Favorit an Position 1 mit ETag «0» speichert
    Dann enthält die Startseitenantwort das Element «jahresexport» als «FAVORIT» an Position 1
    Wenn «treuhaender-kbexport-test» die Startseite mit ETag «1» zurücksetzt
    Dann ist die Startseitenantwort HTTP 204
    Wenn «inhaber-kbexport-test» den Jahresexport 2024 anfordert
    Dann antwortet das Archiv auf die Anforderung mit 202 und Status «OFFEN»
    Wenn der Worker die Aufträge abarbeitet
    Dann «inhaber-kbexport-test» lädt das ZIP mit «P_ALT» und ohne «P_JAHR» und «P_ANDERES» herunter
    Wenn «treuhaender-kbexport-test» den Jahresexport 2025 anfordert
    Dann antwortet das Archiv auf die Anforderung mit 403 «NICHT_ERLAUBT»
    Angenommen der Inhaber gibt dem privaten Testtreuhänder das Jahr 2025 frei
    Wenn «treuhaender-kbexport-test» den Jahresexport 2024 anfordert
    Dann antwortet das Archiv auf die Anforderung mit 403 «NICHT_ERLAUBT»
    Wenn «treuhaender-kbexport-test» den Jahresexport 2025 anfordert
    Dann antwortet das Archiv auf die Anforderung mit 202 und Status «OFFEN»
    Wenn der Worker die Aufträge abarbeitet
    Dann «treuhaender-kbexport-test» lädt das ZIP mit «P_ALT» und ohne «P_ANDERES» und «P_JAHR» herunter
