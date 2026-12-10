# language: de
@spec-09
Funktionalität: Scanqualität von Inhaltsseiten
  Die Messung verwendet synthetische Seiten und den bereits vorliegenden erkannten Text.

  @req-13.1 @req-13.2
  Szenario: Niedrige Auflösung und wenig Text werden nur bei Inhaltsseiten markiert
    Angenommen ein synthetischer Stapel enthält Inhaltsseiten mit 150 und 300 dpi sowie eine leere Seite
    Wenn die aktive Scanqualitätsprüfung den vorhandenen Seitentext auswertet
    Dann ist nur die erste Inhaltsseite wegen Auflösung und weniger als 20 Zeichen markiert

  @req-13.3
  Szenario: Ein markiertes Dokument kann mit Vorschau bestätigt werden
    Angenommen die Archivierung ist bereit
    Und im Mandanten «urinet» liegt das Dokument «Q» im Status «EINGANGSKORB», erfasst von «inhaber-urinet»
    Und für das Dokument «Q» liegt ein Vorschaubild der Seite 1
    Und für das Dokument «Q» ist Seite 1 wegen geringer Auflösung markiert
    Wenn «inhaber-urinet» den Eingangskorb mit Warnungen abruft
    Dann zeigt der Eingangskorb beim Dokument «Q» den Scanvermerk für Seite 1
    Wenn «inhaber-urinet» die Vorschau der Seite 1 von «Q» abruft
    Dann liefert das Archiv das Vorschaubild von «Q» als PNG, nicht im Cache gespeichert
    Wenn «inhaber-urinet» das Dokument «Q» so bestätigt:
      | art      | QUITTUNG   |
      | titel    | Quittung   |
      | datum    | 2026-03-10 |
      | richtung | AUSGABE    |
      | betrag   | 12.00      |
      | waehrung | CHF        |
    Dann meldet das Archiv Status 202
