# language: de
@spec-16 @infra-zugang-testdaten
Funktionalität: Geschützter Dateistream im Modus «nur Tailnet»
  Die Web-App liefert Dokumentdateien im Modus «nur Tailnet» über die geschützte API statt über vorsignierte Adressen.

  Hintergrund:
    Angenommen im Mandanten «urinet» liegen diese Dokumente mit Dateien:
      | name          | vertraulichkeit | bestaetigt | erfasser       | person | status     | dateien |
      | TAILNET_DATEI | NORMAL          | ja         | inhaber-urinet |        | ARCHIVIERT | pdfa    |

  @req-6.3
  Szenario: Eine Datei wird im Modus «nur Tailnet» als geschützter Stream geliefert
    Wenn «inhaber-urinet» den Zugang mit Passkey über Tailnet einschaltet
    Und «inhaber-urinet» die Datei von «TAILNET_DATEI» mit Tailnet öffnet
    Dann liefert das Archiv den geschützten Datei-Stream ohne Object-Storage-Adresse
