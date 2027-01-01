# language: de
@spec-01
Funktionalität: Wiederholungsschutz beim CRM-Import
  Hintergrund:
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt

  @req-17.18
  Szenario: Gleiche Uploads werden nur einmal angelegt
    Wenn «inhaber-urinet» im Mandanten «urinet» die CSV-Probe «gueltig» mit Schlüssel «00000000-0000-4000-8000-000000000201» hochlädt
    Und «inhaber-urinet» im Mandanten «urinet» die CSV-Probe «gueltig» mit Schlüssel «00000000-0000-4000-8000-000000000201» hochlädt
    Dann liefern die letzten beiden CSV-Proben denselben Lauf mit Zuordnungsvorschlag
    Und im Mandanten «urinet» besteht genau ein CSV-Probelauf

  @req-17.18
  Szenario: Gleichzeitige Uploads werden nur einmal angelegt
    Wenn «inhaber-urinet» im Mandanten «urinet» die CSV-Probe gleichzeitig mit Schlüssel «00000000-0000-4000-8000-000000000202» hochlädt
    Dann liefern die letzten beiden CSV-Proben denselben Lauf mit Zuordnungsvorschlag
    Und im Mandanten «urinet» besteht genau ein CSV-Probelauf

  @req-17.18
  Szenario: Anderer Dateiinhalt mit demselben Schlüssel ist ein Konflikt
    Wenn «inhaber-urinet» im Mandanten «urinet» die CSV-Probe «gueltig» mit Schlüssel «00000000-0000-4000-8000-000000000203» hochlädt
    Und «inhaber-urinet» im Mandanten «urinet» die CSV-Probe «anders» mit Schlüssel «00000000-0000-4000-8000-000000000203» hochlädt
    Dann lehnt der CSV-Import mit Status 409 und Fehlercode «STATUS_KONFLIKT» ab
    Und im Mandanten «urinet» besteht genau ein CSV-Probelauf

  @req-17.18
  Szenario: Der Schlüssel gilt getrennt je Person
    Wenn «inhaber-urinet» im Mandanten «urinet» die CSV-Probe «gueltig» mit Schlüssel «00000000-0000-4000-8000-000000000204» hochlädt
    Und «zwei-rollen-urinet» im Mandanten «urinet» die CSV-Probe «gueltig» mit Schlüssel «00000000-0000-4000-8000-000000000204» hochlädt
    Dann liefern die letzten beiden CSV-Proben verschiedene Läufe

  @req-17.18
  Szenario: Der Schlüssel gilt getrennt je Mandant
    Wenn «inhaber-urinet» im Mandanten «urinet» die CSV-Probe «gueltig» mit Schlüssel «00000000-0000-4000-8000-000000000205» hochlädt
    Und «inhaber-vhf-gsk» im Mandanten «vhf-gsk» die CSV-Probe «gueltig» mit Schlüssel «00000000-0000-4000-8000-000000000205» hochlädt
    Dann liefern die letzten beiden CSV-Proben verschiedene Läufe

  @req-17.18
  Szenariogrundriss: Abgelehnte Dateien hinterlassen keinen Schlüssel
    Wenn «inhaber-urinet» im Mandanten «urinet» die CSV-Probe «<probe>» mit Schlüssel «00000000-0000-4000-8000-000000000206» hochlädt
    Dann lehnt der CSV-Import mit Status <status> und Fehlercode «<fehler>» ab
    Wenn «inhaber-urinet» im Mandanten «urinet» die CSV-Probe «gueltig» mit Schlüssel «00000000-0000-4000-8000-000000000206» hochlädt
    Dann die letzte CSV-Probe antwortet mit Status 200
    Und im Mandanten «urinet» besteht genau ein CSV-Probelauf

    Beispiele:
      | probe     | status | fehler          |
      | leer      | 422    | CSV_LEER        |
      | ungueltig | 422    | CSV_UNGUELTIG   |
      | gross     | 413    | DATEI_ZU_GROSS  |

  @req-17.18
  Szenario: Neue Schlüssel erlauben bewusst zwei gleiche Importe
    Wenn «inhaber-urinet» im Mandanten «urinet» die CSV-Probe «gueltig» mit Schlüssel «00000000-0000-4000-8000-000000000207» hochlädt
    Und «inhaber-urinet» im Mandanten «urinet» die CSV-Probe «gueltig» mit Schlüssel «00000000-0000-4000-8000-000000000208» hochlädt
    Dann liefern die letzten beiden CSV-Proben verschiedene Läufe

  @req-17.18
  Szenario: Der Schlüssel muss eine UUID sein
    Wenn «inhaber-urinet» im Mandanten «urinet» die CSV-Probe «gueltig» mit Schlüssel «ungueltig» hochlädt
    Dann lehnt der CSV-Import mit Status 400 und Fehlercode «ANFRAGE_UNGUELTIG» ab

  @req-17.18
  Szenario: Ohne Importrecht ist auch ein wiederholter Schlüssel nicht benutzbar
    Wenn «inhaber-urinet» im Mandanten «urinet» die CSV-Probe «gueltig» mit Schlüssel «00000000-0000-4000-8000-000000000209» hochlädt
    Und «mitarbeiter-urinet» im Mandanten «urinet» die CSV-Probe «gueltig» mit Schlüssel «00000000-0000-4000-8000-000000000209» hochlädt
    Dann die letzte CSV-Probe antwortet mit Status 403
    Und im Mandanten «urinet» besteht genau ein CSV-Probelauf
