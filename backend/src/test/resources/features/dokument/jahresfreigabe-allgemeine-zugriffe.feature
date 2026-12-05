# language: de
@spec-01
Funktionalität: Jahresfreigabe begrenzt allgemeine Dokumentzugriffe im Privatmandanten

  @req-2.32
  Szenario: Jede allgemeine Zugriffssicht verlangt eine aktive Jahresfreigabe
    Angenommen eine private Dokument-Jahresfreigabe-Prüfung mit synthetischen Daten ist vorbereitet
    Dann sieht der Treuhänder bei den allgemeinen Dokumentzugriffen:
      | zugriff        | jahr | benutzer                    | sichtbar |
      | direkt         | 2025 | synthetischer-treuhaender   | nein     |
      | liste          | 2025 | synthetischer-treuhaender   | nein     |
      | suche_zaehler  | 2025 | synthetischer-treuhaender   | nein     |
      | wissensquelle  | 2025 | synthetischer-treuhaender   | nein     |
      | datei          | 2025 | synthetischer-treuhaender   | nein     |
      | direkt         | 2026 | synthetischer-treuhaender   | nein     |
    Wenn der Inhaber das Jahr 2025 freigibt
    Dann sieht der Treuhänder bei den allgemeinen Dokumentzugriffen:
      | zugriff        | jahr | benutzer                    | sichtbar |
      | direkt         | 2025 | synthetischer-treuhaender   | ja       |
      | liste          | 2025 | synthetischer-treuhaender   | ja       |
      | suche_zaehler  | 2025 | synthetischer-treuhaender   | ja       |
      | wissensquelle  | 2025 | synthetischer-treuhaender   | ja       |
      | datei          | 2025 | synthetischer-treuhaender   | ja       |
      | direkt         | 2026 | synthetischer-treuhaender   | nein     |
      | direkt         | 2025 | anderer-synthetischer-treuhaender | nein |
    Wenn der Inhaber das Jahr 2025 widerruft
    Dann sieht der Treuhänder bei den allgemeinen Dokumentzugriffen:
      | zugriff        | jahr | benutzer                    | sichtbar |
      | direkt         | 2025 | synthetischer-treuhaender   | nein     |
      | liste          | 2025 | synthetischer-treuhaender   | nein     |
      | suche_zaehler  | 2025 | synthetischer-treuhaender   | nein     |
      | wissensquelle  | 2025 | synthetischer-treuhaender   | nein     |
      | datei          | 2025 | synthetischer-treuhaender   | nein     |
