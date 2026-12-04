# language: de
@spec-01
Funktionalität: Jahresfreigabe in Dokumentlisten und Suchtreffern

  Hintergrund:
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt

  @req-2.32
  Szenario: Nur freigegebene Jahre innerhalb der bestehenden Dokumentensicht erscheinen in Suche und Zähler
    Angenommen für die Suche ist «urinet» als Privatmandant gesetzt
    Und im Mandanten «urinet» liegen diese Suchdokumente:
      | name            | titel                    | art     | datum      | vertraulichkeit | bestaetigt | erfasser                 | person             | status       | text                    |
      | SUCH_NORMAL_25  | Prüfvermerk Jahr 2025    | OFFERTE | 2025-03-14 | NORMAL          | ja         | inhaber-urinet           |                    | ARCHIVIERT   | Jahresprobe Prüfvermerk |
      | SUCH_NORMAL_24  | Prüfvermerk Jahr 2024    | OFFERTE | 2024-06-02 | NORMAL          | ja         | inhaber-urinet           |                    | ARCHIVIERT   | Jahresprobe Prüfvermerk |
      | SUCH_INTERN_25  | Interner Prüfvermerk     | OFFERTE | 2025-09-11 | INTERN          | ja         | inhaber-urinet           |                    | ARCHIVIERT   | Jahresprobe Prüfvermerk |
      | SUCH_PERSONAL_25 | Eigene Personalunterlage | VERTRAG | 2025-10-03 | PERSONAL        | ja         | inhaber-urinet           | mitarbeiter-urinet | ARCHIVIERT   | Jahresprobe Prüfvermerk |
      | SUCH_UNDATIERT   | Ohne Belegdatum          | OFFERTE |            | NORMAL          | ja         | inhaber-urinet           |                    | ARCHIVIERT   | Jahresprobe Prüfvermerk |
      | SUCH_OFFEN      | Offener Prüfvermerk      |         |            | NORMAL          | nein       | mitarbeiter-urinet       |                    | EINGANGSKORB | Jahresprobe Prüfvermerk |
    Und im Mandanten «vhf-gsk» liegen diese Suchdokumente:
      | name     | titel                  | art     | datum      | vertraulichkeit | bestaetigt | erfasser                 | person | status     | text                    |
      | SUCH_VHF | Vereins-Prüfvermerk    | BULLETIN | 2025-03-14 | NORMAL          | ja         | geschaeftsstelle-vhf-gsk |        | ARCHIVIERT | Jahresprobe Prüfvermerk |
    Wenn «inhaber-urinet» gibt das Jahr 2025 für «treuhaender-urinet» frei
    Dann antwortet die Jahresfreigabe mit HTTP 204
    Und finden die Benutzer mit dem Suchbegriff «Jahresprobe» diese Dokumente:
      | benutzer                 | treffer                                 | gesamt | grund                                                  |
      | treuhaender-urinet       | SUCH_NORMAL_25, SUCH_INTERN_25, SUCH_PERSONAL_25 | 3 | nur Jahr 2025 und bestehende A2–A4 Sicht               |
      | inhaber-urinet           | SUCH_NORMAL_25, SUCH_NORMAL_24, SUCH_INTERN_25, SUCH_PERSONAL_25, SUCH_UNDATIERT, SUCH_OFFEN | 6 | Inhaber-Sicht wird nicht eingeschränkt                  |
      | mitarbeiter-urinet       | SUCH_NORMAL_25, SUCH_NORMAL_24, SUCH_PERSONAL_25, SUCH_UNDATIERT, SUCH_OFFEN | 5 | bestehende A2-, A4- und Erfassersicht bleibt unverändert |
      | geschaeftsstelle-vhf-gsk | SUCH_VHF                                | 1 | eigener Mandant, kein Zugriff auf urinet                 |
