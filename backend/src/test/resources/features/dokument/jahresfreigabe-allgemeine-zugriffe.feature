# language: de
@spec-01 @jahresfreigabe-testidentitaeten @infra-jahresfreigabe-testidentitaeten
Funktionalität: Jahresfreigabe begrenzt allgemeine Dokumentzugriffe im Privatmandanten

  @req-2.32 @infra-jahresfreigabe-endpunkt-testaufraeumen
  Szenario: Ein gemischter Stapel bleibt bis zur vollständigen Freigabe und nach Widerruf verborgen
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Angenommen eine private Dokument-Jahresfreigabe-Prüfung mit synthetischen Daten ist vorbereitet
    Dann sieht der Treuhänder bei den allgemeinen Dokumentzugriffen:
      | zugriff        | jahr | benutzer                    | sichtbar |
      | direkt         | 2025 | synthetischer-treuhaender   | nein     |
      | liste          | 2025 | synthetischer-treuhaender   | nein     |
      | suche_zaehler  | 2025 | synthetischer-treuhaender   | nein     |
      | wissensseite   | 2025 | synthetischer-treuhaender   | nein     |
      | wissensquelle  | 2025 | synthetischer-treuhaender   | nein     |
      | datei          | 2025 | synthetischer-treuhaender   | nein     |
      | stapelseite    | 2025 | synthetischer-treuhaender   | nein     |
      | register       | 2025 | synthetischer-treuhaender   | nein     |
      | quelllaeufe    | 2025 | synthetischer-treuhaender   | nein     |
      | direkt         | 2026 | synthetischer-treuhaender   | nein     |
      | stapelseite    | 2026 | synthetischer-treuhaender   | nein     |
      | register       | 2026 | synthetischer-treuhaender   | nein     |
    Dann die A25-Stapelliste und das Protokoll bleiben verborgen, solange nicht alle Dokumente sichtbar sind
    Wenn der Inhaber das Jahr 2025 freigibt
    Dann sieht der Treuhänder bei den allgemeinen Dokumentzugriffen:
      | zugriff        | jahr | benutzer                    | sichtbar |
      | direkt         | 2025 | synthetischer-treuhaender   | ja       |
      | liste          | 2025 | synthetischer-treuhaender   | ja       |
      | suche_zaehler  | 2025 | synthetischer-treuhaender   | ja       |
      | wissensseite   | 2025 | synthetischer-treuhaender   | ja       |
      | wissensquelle  | 2025 | synthetischer-treuhaender   | ja       |
      | datei          | 2025 | synthetischer-treuhaender   | ja       |
      | stapelseite    | 2025 | synthetischer-treuhaender   | nein     |
      | register       | 2025 | synthetischer-treuhaender   | ja       |
      | quelllaeufe    | 2025 | synthetischer-treuhaender   | ja       |
      | direkt         | 2026 | synthetischer-treuhaender   | nein     |
      | stapelseite    | 2026 | synthetischer-treuhaender   | nein     |
      | register       | 2026 | synthetischer-treuhaender   | nein     |
    Dann die A25-Stapelliste und das Protokoll bleiben verborgen, solange nicht alle Dokumente sichtbar sind
    Wenn das erste Dokument zusätzlich für das Jahr 2026 bestätigt markiert wird
    Dann sieht der Treuhänder bei den allgemeinen Dokumentzugriffen:
      | zugriff        | jahr | benutzer                    | sichtbar |
      | direkt         | 2025 | synthetischer-treuhaender   | nein     |
      | stapelseite    | 2025 | synthetischer-treuhaender   | nein     |
      | register       | 2025 | synthetischer-treuhaender   | nein     |
      | quelllaeufe    | 2025 | synthetischer-treuhaender   | nein     |
    Dann die A25-Stapelliste und das Protokoll bleiben verborgen, solange nicht alle Dokumente sichtbar sind

  # Regression Testdaten-Leck. Der Tag bleibt: an @req-2.32 hängt das Aufräumen (@After) der Schrittklasse.
  @req-2.32 @infra-jahresfreigabe-endpunkt-testaufraeumen
  Szenario: Vorhandene Testfreigaben werden vor der Prüfung widerrufen
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Wenn der Inhaber das Jahr 2025 freigibt
    Und der Inhaber das Jahr 2026 freigibt
    Angenommen eine private Dokument-Jahresfreigabe-Prüfung mit synthetischen Daten ist vorbereitet
    Dann sieht der Treuhänder bei den allgemeinen Dokumentzugriffen:
      | zugriff       | jahr | benutzer                  | sichtbar |
      | suche_zaehler | 2025 | synthetischer-treuhaender | nein     |
      | direkt        | 2026 | synthetischer-treuhaender | nein     |

  @req-2.32 @infra-jahresfreigabe-endpunkt-testaufraeumen
  Szenario: Eine nicht zugeordnete Inhaltsseite sperrt auch den sonst freigegebenen Stapel
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Angenommen eine private Dokument-Jahresfreigabe-Prüfung mit synthetischen Daten ist vorbereitet
    Angenommen die letzte Inhaltsseite ist keinem Dokument zugeordnet
    Wenn der Inhaber das Jahr 2025 freigibt
    Und der Inhaber das Jahr 2026 freigibt
    Dann sieht der Treuhänder bei den allgemeinen Dokumentzugriffen:
      | zugriff     | jahr | benutzer                  | sichtbar |
      | stapelseite | 2025 | synthetischer-treuhaender | nein     |
      | stapelseite | 2026 | synthetischer-treuhaender | nein     |
    Dann die A25-Stapelliste und das Protokoll bleiben verborgen, solange nicht alle Dokumente sichtbar sind

  @req-2.32 @infra-jahresfreigabe-endpunkt-testaufraeumen
  Szenario: Ein erneuter Abruf derselben Datei wird nach dem Widerruf verweigert
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Und eine private Dokument-Jahresfreigabe-Prüfung mit synthetischen Daten ist vorbereitet
    Wenn der Inhaber das Jahr 2025 freigibt
    Dann sieht der Treuhänder bei den allgemeinen Dokumentzugriffen:
      | zugriff | jahr | benutzer                  | sichtbar |
      | datei   | 2025 | synthetischer-treuhaender | ja       |
    Wenn der Inhaber das Jahr 2025 widerruft
    Dann sieht der Treuhänder bei den allgemeinen Dokumentzugriffen:
      | zugriff | jahr | benutzer                  | sichtbar |
      | datei   | 2025 | synthetischer-treuhaender | nein     |

  @req-2.32 @infra-jahresfreigabe-endpunkt-testaufraeumen
  Szenario: Ein neu gestarteter Quelllauf bleibt für den Treuhänder verborgen
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Angenommen eine private Dokument-Jahresfreigabe-Prüfung mit synthetischen Daten ist vorbereitet
    Wenn der Inhaber das Jahr 2025 freigibt
    Und der Inhaber das Jahr 2026 freigibt
    Dann sieht der Treuhänder bei den allgemeinen Dokumentzugriffen:
      | zugriff    | jahr | benutzer                  | sichtbar |
      | quelllaeufe | 2025 | synthetischer-treuhaender | ja       |
    Wenn für die sichtbare Quelle 2025 ein neuer Quelllauf gestartet wird
    Dann sind die Quellläufe der Quelle 2025 verborgen
    Wenn der Inhaber das Jahr 2026 freigibt
    Dann sieht der Treuhänder bei den allgemeinen Dokumentzugriffen:
      | zugriff        | jahr | benutzer                    | sichtbar |
      | direkt         | 2025 | synthetischer-treuhaender   | ja       |
      | stapelseite    | 2025 | synthetischer-treuhaender   | ja       |
      | stapelseite    | 2026 | synthetischer-treuhaender   | ja       |
      | register       | 2025 | synthetischer-treuhaender   | nein     |
      | quelllaeufe    | 2025 | synthetischer-treuhaender   | nein     |
    Dann die A25-Stapelliste und das Protokoll bleiben verborgen, solange nicht alle Dokumente sichtbar sind
    Wenn der Inhaber das Jahr 2025 widerruft
    Dann sieht der Treuhänder bei den allgemeinen Dokumentzugriffen:
      | zugriff        | jahr | benutzer                    | sichtbar |
      | direkt         | 2025 | synthetischer-treuhaender   | nein     |
      | stapelseite    | 2025 | synthetischer-treuhaender   | nein     |
      | register       | 2025 | synthetischer-treuhaender   | nein     |
      | direkt         | 2026 | synthetischer-treuhaender   | ja       |
      | stapelseite    | 2026 | synthetischer-treuhaender   | nein     |
    Dann die A25-Stapelliste und das Protokoll bleiben verborgen, solange nicht alle Dokumente sichtbar sind
    Wenn der Inhaber das Jahr 2026 widerruft
    Dann sieht der Treuhänder bei den allgemeinen Dokumentzugriffen:
      | zugriff        | jahr | benutzer                    | sichtbar |
      | direkt         | 2025 | synthetischer-treuhaender   | nein     |
      | liste          | 2025 | synthetischer-treuhaender   | nein     |
      | suche_zaehler  | 2025 | synthetischer-treuhaender   | nein     |
      | wissensseite   | 2025 | synthetischer-treuhaender   | nein     |
      | wissensquelle  | 2025 | synthetischer-treuhaender   | nein     |
      | datei          | 2025 | synthetischer-treuhaender   | nein     |
      | stapelseite    | 2025 | synthetischer-treuhaender   | nein     |
      | register       | 2025 | synthetischer-treuhaender   | nein     |
      | quelllaeufe    | 2025 | synthetischer-treuhaender   | nein     |
    Dann die A25-Stapelliste und das Protokoll bleiben verborgen, solange nicht alle Dokumente sichtbar sind
